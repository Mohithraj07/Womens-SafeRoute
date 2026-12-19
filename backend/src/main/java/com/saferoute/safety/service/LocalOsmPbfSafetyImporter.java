package com.saferoute.safety.service;

import com.saferoute.common.exception.ResourceNotFoundException;
import com.saferoute.common.exception.ServiceUnavailableException;
import com.saferoute.safety.dto.PbfCoverageDto;
import com.saferoute.safety.dto.PbfIngestRequest;
import com.saferoute.safety.dto.SafetyImportRunDto;
import com.saferoute.safety.entity.SafetyFactorObservation;
import com.saferoute.safety.entity.SafetyImportRun;
import com.saferoute.safety.entity.VerificationStatus;
import com.saferoute.safety.repository.SafetyFactorObservationRepository;
import com.saferoute.safety.repository.SafetyImportRunRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Pure Java 21 streaming OSM PBF importer for safety-relevant features.
 * Reads the configured local PBF dataset read-only without modifying GraphHopper
 * caches or routing data. Supports Nodes, DenseNodes, and Ways (with bounded-memory
 * 2-pass centroid resolution). Relations and non-zlib compression are unsupported
 * and handled explicitly.
 */
@Service
public class LocalOsmPbfSafetyImporter {

    private static final Logger log = LoggerFactory.getLogger(LocalOsmPbfSafetyImporter.class);
    public static final String PROVENANCE_PBF = "OSM_PBF_LOCAL";
    public static final int DEFAULT_BATCH_SIZE = 200;
    public static final int DEFAULT_TTL_DAYS = 90;
    private static final int MAX_HEADER_SIZE = 64 * 1024;
    private static final int MAX_BLOB_SIZE = 32 * 1024 * 1024;
    private static final String COVERAGE_DISCLAIMER =
            "Partial regional extract (not a complete India-wide dataset). PBF header bbox covers Lat 5.94°–19.92°, Lng 70.00°–95.56° (ways crossing the extract boundary extend GraphHopper's routed bounds to Lat 6.76°–22.20°, Lng 72.17°–93.95°). Imported features remain PENDING until admin review.";

    private final SafetyFactorObservationRepository observationRepository;
    private final SafetyImportRunRepository importRunRepository;
    private final TransactionTemplate txTemplate;
    private final Path pbfPath;
    private final int batchSize;

    @Autowired
    public LocalOsmPbfSafetyImporter(
            SafetyFactorObservationRepository observationRepository,
            SafetyImportRunRepository importRunRepository,
            PlatformTransactionManager txManager,
            @Value("${saferoute.safety.osm-pbf-path:infrastructure/graphhopper/osm/india-region.osm.pbf}") String pbfPathStr) {
        this(observationRepository, importRunRepository, txManager, Path.of(pbfPathStr), DEFAULT_BATCH_SIZE);
    }

    public LocalOsmPbfSafetyImporter(
            SafetyFactorObservationRepository observationRepository,
            SafetyImportRunRepository importRunRepository,
            PlatformTransactionManager txManager,
            Path pbfPath,
            int batchSize) {
        this.observationRepository = observationRepository;
        this.importRunRepository = importRunRepository;
        this.txTemplate = new TransactionTemplate(txManager);
        this.pbfPath = pbfPath;
        this.batchSize = Math.max(1, batchSize);
    }

    public String getDatasetName() {
        Path fn = pbfPath.getFileName();
        return fn != null ? fn.toString() : "india-region.osm.pbf";
    }

    public PbfCoverageDto getCoverage() {
        if (!Files.isRegularFile(pbfPath) || !Files.isReadable(pbfPath)) {
            return new PbfCoverageDto(getDatasetName(), false, 0L, null, null, null, null, COVERAGE_DISCLAIMER);
        }
        try {
            long size = Files.size(pbfPath);
            double[] bbox = readHeaderBbox(pbfPath);
            return new PbfCoverageDto(
                    getDatasetName(),
                    true,
                    size,
                    bbox != null ? bbox[0] : null,
                    bbox != null ? bbox[1] : null,
                    bbox != null ? bbox[2] : null,
                    bbox != null ? bbox[3] : null,
                    COVERAGE_DISCLAIMER
            );
        } catch (IOException ex) {
            log.warn("Failed to inspect PBF header: {}", ex.getClass().getSimpleName());
            return new PbfCoverageDto(getDatasetName(), false, 0L, null, null, null, null, COVERAGE_DISCLAIMER);
        }
    }

    public List<SafetyImportRunDto> listImportRuns() {
        return importRunRepository.findTop20ByOrderByStartedAtDesc().stream()
                .map(SafetyImportRunDto::fromEntity)
                .toList();
    }

    public SafetyImportRunDto startAsyncImport(UUID adminUserId, PbfIngestRequest req) {
        SafetyImportRun run = prepareImportRun(adminUserId, req);
        CompletableFuture.runAsync(() -> executeImportRun(run.getId()));
        return SafetyImportRunDto.fromEntity(run);
    }

    public SafetyImportRunDto runSyncImport(UUID adminUserId, PbfIngestRequest req) {
        SafetyImportRun run = prepareImportRun(adminUserId, req);
        return executeImportRun(run.getId());
    }

    SafetyImportRun prepareImportRun(UUID adminUserId, PbfIngestRequest req) {
        if (adminUserId == null) {
            throw new IllegalArgumentException("Admin user ID is required");
        }
        if (!Files.isRegularFile(pbfPath) || !Files.isReadable(pbfPath)) {
            throw new ServiceUnavailableException("Local OSM PBF dataset is not available");
        }
        if (req != null && req.resumeRunId() != null) {
            SafetyImportRun existing = importRunRepository.findById(req.resumeRunId())
                    .orElseThrow(() -> new ResourceNotFoundException("Import run not found: " + req.resumeRunId()));
            if ("RUNNING".equals(existing.getStatus())) {
                throw new IllegalArgumentException("Import run is already RUNNING");
            }
            existing.setStatus("RUNNING");
            existing.setErrorMessage(null);
            return importRunRepository.save(existing);
        }

        boolean hasBbox = req != null && (req.south() != null || req.west() != null || req.north() != null || req.east() != null);
        if (hasBbox) {
            if (req.south() == null || req.west() == null || req.north() == null || req.east() == null) {
                throw new IllegalArgumentException("All four bbox coordinates (south, west, north, east) are required for bounded import");
            }
            validateBbox(req.south(), req.west(), req.north(), req.east());
        }

        SafetyImportRun run = new SafetyImportRun();
        run.setInitiatedByUserId(adminUserId);
        run.setDatasetName(getDatasetName());
        run.setImportMode(hasBbox ? "BOUNDED_BBOX" : "FULL_DATASET");
        if (hasBbox) {
            run.setBboxSouth(req.south());
            run.setBboxWest(req.west());
            run.setBboxNorth(req.north());
            run.setBboxEast(req.east());
        }
        run.setStatus("RUNNING");
        run.setStartedAt(OffsetDateTime.now(ZoneOffset.UTC));
        return importRunRepository.save(run);
    }

    public SafetyImportRunDto executeImportRun(UUID runId) {
        SafetyImportRun run = importRunRepository.findById(runId)
                .orElseThrow(() -> new ResourceNotFoundException("Import run not found: " + runId));
        try {
            boolean bounded = "BOUNDED_BBOX".equals(run.getImportMode());
            double south = bounded ? run.getBboxSouth() : -90.0;
            double west = bounded ? run.getBboxWest() : -180.0;
            double north = bounded ? run.getBboxNorth() : 90.0;
            double east = bounded ? run.getBboxEast() : 180.0;
            int resumeAfterBlock = run.getLastProcessedBlock();

            List<WayCandidate> wayCandidates = new ArrayList<>();
            Set<Long> neededNodeIds = new HashSet<>();
            List<SafetyFactorObservation> pendingBatch = new ArrayList<>(batchSize);
            int blockIdx = 0;

            try (DataInputStream dis = new DataInputStream(new BufferedInputStream(Files.newInputStream(pbfPath), 65536))) {
                PbfBlob blob;
                while ((blob = readNextBlob(dis)) != null) {
                    if ("OSMHeader".equals(blob.type())) {
                        validateHeaderBlock(blob.raw());
                        continue;
                    }
                    if (!"OSMData".equals(blob.type())) {
                        continue;
                    }
                    blockIdx++;
                    if (blockIdx <= resumeAfterBlock) {
                        continue;
                    }

                    PrimitiveBlockData parsed = parsePrimitiveBlock(blob.raw());
                    for (NodeFeature nf : parsed.nodes()) {
                        if (!inBbox(nf.lat(), nf.lon(), south, west, north, east)) {
                            continue;
                        }
                        SafetyFactorObservation obs = mapTagsToObservation(
                                "node/" + nf.id(), nf.lat(), nf.lon(), nf.tags(), run.getInitiatedByUserId());
                        if (obs != null) {
                            run.setFeaturesExtracted(run.getFeaturesExtracted() + 1);
                            pendingBatch.add(obs);
                            if (pendingBatch.size() >= batchSize) {
                                flushBatch(run, pendingBatch, Math.max(0, blockIdx - 1));
                                pendingBatch.clear();
                            }
                        }
                    }
                    for (WayCandidate wc : parsed.ways()) {
                        if (isRelevantSafetyTags(wc.tags())) {
                            wayCandidates.add(wc);
                            neededNodeIds.addAll(wc.refNodeIds());
                        }
                    }
                }
            }

            if (!pendingBatch.isEmpty()) {
                flushBatch(run, pendingBatch, blockIdx);
                pendingBatch.clear();
            } else {
                run.setLastProcessedBlock(blockIdx);
                importRunRepository.save(run);
            }

            // Pass 2: Resolve referenced node coordinates for tagged Ways (e.g. hospital/police polygons)
            if (!wayCandidates.isEmpty() && !neededNodeIds.isEmpty()) {
                Map<Long, double[]> resolvedCoords = resolveNodeCoordinates(neededNodeIds);
                for (WayCandidate wc : wayCandidates) {
                    double sumLat = 0.0;
                    double sumLng = 0.0;
                    int count = 0;
                    for (long nid : wc.refNodeIds()) {
                        double[] pt = resolvedCoords.get(nid);
                        if (pt != null) {
                            sumLat += pt[0];
                            sumLng += pt[1];
                            count++;
                        }
                    }
                    if (count == 0) {
                        continue;
                    }
                    double cLat = sumLat / count;
                    double cLng = sumLng / count;
                    if (!inBbox(cLat, cLng, south, west, north, east)) {
                        continue;
                    }
                    SafetyFactorObservation obs = mapTagsToObservation(
                            "way/" + wc.id(), cLat, cLng, wc.tags(), run.getInitiatedByUserId());
                    if (obs != null) {
                        run.setFeaturesExtracted(run.getFeaturesExtracted() + 1);
                        pendingBatch.add(obs);
                        if (pendingBatch.size() >= batchSize) {
                            flushBatch(run, pendingBatch, blockIdx);
                            pendingBatch.clear();
                        }
                    }
                }
                if (!pendingBatch.isEmpty()) {
                    flushBatch(run, pendingBatch, blockIdx);
                    pendingBatch.clear();
                }
            }

            run.setTotalBlocksScanned(blockIdx);
            run.setLastProcessedBlock(blockIdx);
            run.setStatus("COMPLETED");
            run.setCompletedAt(OffsetDateTime.now(ZoneOffset.UTC));
            SafetyImportRun savedRun = importRunRepository.save(run);
            return SafetyImportRunDto.fromEntity(savedRun);
        } catch (Exception ex) {
            log.warn("Local PBF import runId={} failed: {}", runId, ex.getClass().getSimpleName());
            run.setStatus("FAILED");
            run.setErrorMessage(truncateError(ex.getMessage(), ex.getClass().getSimpleName()));
            run.setCompletedAt(OffsetDateTime.now(ZoneOffset.UTC));
            SafetyImportRun savedRun = importRunRepository.save(run);
            return SafetyImportRunDto.fromEntity(savedRun);
        }
    }

    private void flushBatch(SafetyImportRun run, List<SafetyFactorObservation> batch, int safeResumeBlock) {
        int[] counts = txTemplate.execute(status -> {
            List<String> sourceIds = batch.stream().map(SafetyFactorObservation::getSourceOsmId).toList();
            Set<String> existingIds = new HashSet<>();
            for (SafetyFactorObservation existing : observationRepository.findByProvenanceAndSourceOsmIdIn(PROVENANCE_PBF, sourceIds)) {
                if (existing.getSourceOsmId() != null) {
                    existingIds.add(existing.getSourceOsmId());
                }
            }
            List<SafetyFactorObservation> toSave = new ArrayList<>();
            int skipped = 0;
            for (SafetyFactorObservation obs : batch) {
                if (existingIds.contains(obs.getSourceOsmId())) {
                    skipped++;
                } else {
                    existingIds.add(obs.getSourceOsmId());
                    toSave.add(obs);
                }
            }
            if (!toSave.isEmpty()) {
                observationRepository.saveAll(toSave);
            }
            return new int[]{toSave.size(), skipped};
        });
        int inserted = counts != null ? counts[0] : 0;
        int skipped = counts != null ? counts[1] : 0;
        run.setObservationsInserted(run.getObservationsInserted() + inserted);
        run.setDuplicatesSkipped(run.getDuplicatesSkipped() + skipped);
        run.setBatchesCommitted(run.getBatchesCommitted() + 1);
        run.setLastProcessedBlock(safeResumeBlock);
        importRunRepository.save(run);
    }

    private Map<Long, double[]> resolveNodeCoordinates(Set<Long> neededNodeIds) throws IOException {
        Map<Long, double[]> coords = new HashMap<>(Math.min(neededNodeIds.size(), 65536));
        try (DataInputStream dis = new DataInputStream(new BufferedInputStream(Files.newInputStream(pbfPath), 65536))) {
            PbfBlob blob;
            while ((blob = readNextBlob(dis)) != null) {
                if (!"OSMData".equals(blob.type())) {
                    continue;
                }
                extractNeededNodeCoords(blob.raw(), neededNodeIds, coords);
                if (coords.size() >= neededNodeIds.size()) {
                    break;
                }
            }
        }
        return coords;
    }

    private SafetyFactorObservation mapTagsToObservation(
            String sourceOsmId,
            double lat,
            double lng,
            Map<String, String> tags,
            UUID adminUserId) {
        if (!isRelevantSafetyTags(tags)) {
            return null;
        }
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        SafetyFactorObservation obs = new SafetyFactorObservation();
        obs.setSegmentGeohash(String.format(Locale.ROOT, "%.3f,%.3f", lat, lng));
        obs.setLatitude(lat);
        obs.setLongitude(lng);
        obs.setSourceOsmId(sourceOsmId);
        obs.setDatasetName(getDatasetName());
        obs.setProvenance(PROVENANCE_PBF);
        obs.setSourceType(PROVENANCE_PBF);
        obs.setVerificationStatus(VerificationStatus.PENDING);
        obs.setObservedAt(now);
        obs.setExpiresAt(now.plusDays(DEFAULT_TTL_DAYS));
        obs.setSubmittedByUserId(adminUserId);

        String name = tags.get("name");
        if (name != null && !name.isBlank()) {
            obs.setAreaName(name.length() > 150 ? name.substring(0, 150) : name);
        }

        if ("street_lamp".equals(tags.get("highway"))) {
            obs.setLightingScore(25.0);
        } else if ("yes".equalsIgnoreCase(tags.get("lit"))) {
            obs.setLightingScore(70.0);
        } else if ("no".equalsIgnoreCase(tags.get("lit"))) {
            obs.setLightingScore(15.0);
        }

        if ("surveillance".equals(tags.get("man_made"))) {
            obs.setCctvScore(35.0);
        }

        // Never mark police/hospital as verified, operational24x7, or publicAccessible automatically
        obs.setPoliceVerified(false);
        obs.setPoliceOperational24x7(false);
        obs.setPolicePublicAccessible(false);
        obs.setHospitalVerified(false);
        obs.setHospitalOperational24x7(false);
        obs.setHospitalPublicAccessible(false);

        StringBuilder note = new StringBuilder();
        note.append(sourceOsmId).append(" [").append(getDatasetName()).append("]");
        if ("police".equals(tags.get("amenity"))) {
            note.append(" amenity=police");
        }
        if ("hospital".equals(tags.get("amenity"))) {
            note.append(" amenity=hospital");
        }
        if ("street_lamp".equals(tags.get("highway"))) {
            note.append(" highway=street_lamp");
        }
        if (tags.containsKey("lit")) {
            note.append(" lit=").append(tags.get("lit"));
        }
        if ("surveillance".equals(tags.get("man_made"))) {
            note.append(" man_made=surveillance");
        }
        if (tags.containsKey("opening_hours")) {
            note.append(" opening_hours=").append(tags.get("opening_hours"));
        }
        String noteStr = note.toString();
        obs.setEvidenceNote(noteStr.length() > 500 ? noteStr.substring(0, 500) : noteStr);
        return obs;
    }

    private static boolean isRelevantSafetyTags(Map<String, String> tags) {
        if (tags == null || tags.isEmpty()) {
            return false;
        }
        return "street_lamp".equals(tags.get("highway"))
                || "yes".equalsIgnoreCase(tags.get("lit"))
                || "no".equalsIgnoreCase(tags.get("lit"))
                || "police".equals(tags.get("amenity"))
                || "hospital".equals(tags.get("amenity"))
                || "surveillance".equals(tags.get("man_made"));
    }

    private static boolean inBbox(double lat, double lng, double south, double west, double north, double east) {
        return Double.isFinite(lat) && Double.isFinite(lng)
                && lat >= south && lat <= north && lng >= west && lng <= east;
    }

    private static void validateBbox(double south, double west, double north, double east) {
        if (!Double.isFinite(south) || !Double.isFinite(west) || !Double.isFinite(north) || !Double.isFinite(east)
                || south < -90.0 || north > 90.0 || west < -180.0 || east > 180.0
                || south >= north || west >= east) {
            throw new IllegalArgumentException("Invalid bounding box coordinates");
        }
    }

    private static String truncateError(String msg, String fallback) {
        String s = (msg != null && !msg.isBlank()) ? msg : fallback;
        return s.length() > 480 ? s.substring(0, 480) : s;
    }

    // --- Pure Java 21 OSM PBF Wire-Format Reader ---

    private record PbfBlob(String type, byte[] raw) {}
    private record NodeFeature(long id, double lat, double lon, Map<String, String> tags) {}
    private record WayCandidate(long id, Map<String, String> tags, List<Long> refNodeIds) {}
    private record PrimitiveBlockData(List<NodeFeature> nodes, List<WayCandidate> ways) {}

    private static double[] readHeaderBbox(Path path) throws IOException {
        try (DataInputStream dis = new DataInputStream(new BufferedInputStream(Files.newInputStream(path), 8192))) {
            PbfBlob blob = readNextBlob(dis);
            if (blob == null || !"OSMHeader".equals(blob.type())) {
                throw new IOException("Missing OSMHeader block");
            }
            validateHeaderBlock(blob.raw());
            ProtoReader r = new ProtoReader(blob.raw());
            while (r.hasNext()) {
                int tag = r.readVarint32();
                int fn = tag >>> 3;
                int wt = tag & 7;
                if (fn == 1 && wt == 2) {
                    byte[] bboxBytes = r.readBytes();
                    ProtoReader br = new ProtoReader(bboxBytes);
                    double left = -180, right = 180, top = 90, bottom = -90;
                    while (br.hasNext()) {
                        int bt = br.readVarint32();
                        int bfn = bt >>> 3;
                        if (bfn == 1) left = decodeZigZag64(br.readVarint64()) * 1e-9;
                        else if (bfn == 2) right = decodeZigZag64(br.readVarint64()) * 1e-9;
                        else if (bfn == 3) top = decodeZigZag64(br.readVarint64()) * 1e-9;
                        else if (bfn == 4) bottom = decodeZigZag64(br.readVarint64()) * 1e-9;
                        else br.skip(bt & 7);
                    }
                    return new double[]{bottom, left, top, right};
                } else {
                    r.skip(wt);
                }
            }
            return null;
        }
    }

    private static void validateHeaderBlock(byte[] raw) throws IOException {
        ProtoReader r = new ProtoReader(raw);
        while (r.hasNext()) {
            int tag = r.readVarint32();
            int fn = tag >>> 3;
            int wt = tag & 7;
            if (fn == 4 && wt == 2) {
                String feat = new String(r.readBytes(), StandardCharsets.UTF_8);
                if (!"OsmSchema-V0.6".equals(feat) && !"DenseNodes".equals(feat)) {
                    throw new IOException("Unsupported OSM PBF required feature: " + feat);
                }
            } else {
                r.skip(wt);
            }
        }
    }

    private static PbfBlob readNextBlob(DataInputStream dis) throws IOException {
        int hdrLen;
        try {
            hdrLen = dis.readInt();
        } catch (EOFException eof) {
            return null;
        }
        if (hdrLen <= 0 || hdrLen > MAX_HEADER_SIZE) {
            throw new IOException("Invalid OSM PBF BlobHeader length: " + hdrLen);
        }
        byte[] hdrBytes = dis.readNBytes(hdrLen);
        if (hdrBytes.length != hdrLen) {
            throw new IOException("Truncated OSM PBF BlobHeader");
        }
        String type = "";
        int dataSize = -1;
        ProtoReader hr = new ProtoReader(hdrBytes);
        while (hr.hasNext()) {
            int tag = hr.readVarint32();
            int fn = tag >>> 3;
            int wt = tag & 7;
            if (fn == 1 && wt == 2) type = new String(hr.readBytes(), StandardCharsets.UTF_8);
            else if (fn == 3 && wt == 0) dataSize = hr.readVarint32();
            else hr.skip(wt);
        }
        if (dataSize <= 0 || dataSize > MAX_BLOB_SIZE) {
            throw new IOException("Invalid OSM PBF Blob size: " + dataSize);
        }
        byte[] blobBytes = dis.readNBytes(dataSize);
        if (blobBytes.length != dataSize) {
            throw new IOException("Truncated OSM PBF Blob");
        }

        byte[] raw = null;
        byte[] zlib = null;
        int rawSize = -1;
        ProtoReader br = new ProtoReader(blobBytes);
        while (br.hasNext()) {
            int tag = br.readVarint32();
            int fn = tag >>> 3;
            int wt = tag & 7;
            if (fn == 1 && wt == 2) raw = br.readBytes();
            else if (fn == 2 && wt == 0) rawSize = br.readVarint32();
            else if (fn == 3 && wt == 2) zlib = br.readBytes();
            else if (fn >= 4 && fn <= 7) {
                throw new IOException("Unsupported OSM PBF Blob compression (field " + fn + ")");
            } else br.skip(wt);
        }
        if (raw != null) {
            return new PbfBlob(type, raw);
        }
        if (zlib != null) {
            if (rawSize <= 0 || rawSize > MAX_BLOB_SIZE) {
                throw new IOException("Invalid zlib raw_size: " + rawSize);
            }
            byte[] out = new byte[rawSize];
            Inflater inflater = new Inflater();
            try {
                inflater.setInput(zlib);
                int n = inflater.inflate(out);
                if (n != rawSize) {
                    throw new IOException("Decompressed size mismatch");
                }
                return new PbfBlob(type, out);
            } catch (DataFormatException dfe) {
                throw new IOException("Corrupt zlib Blob", dfe);
            } finally {
                inflater.end();
            }
        }
        throw new IOException("Empty OSM PBF Blob");
    }

    private static PrimitiveBlockData parsePrimitiveBlock(byte[] raw) throws IOException {
        List<String> strings = List.of();
        int granularity = 100;
        long latOffset = 0;
        long lonOffset = 0;
        List<byte[]> groups = new ArrayList<>();

        ProtoReader r = new ProtoReader(raw);
        while (r.hasNext()) {
            int tag = r.readVarint32();
            int fn = tag >>> 3;
            int wt = tag & 7;
            if (fn == 1 && wt == 2) strings = parseStringTable(r.readBytes());
            else if (fn == 2 && wt == 2) groups.add(r.readBytes());
            else if (fn == 17 && wt == 0) granularity = r.readVarint32();
            else if (fn == 19 && wt == 0) latOffset = r.readVarint64();
            else if (fn == 20 && wt == 0) lonOffset = r.readVarint64();
            else r.skip(wt);
        }

        List<NodeFeature> nodes = new ArrayList<>();
        List<WayCandidate> ways = new ArrayList<>();
        for (byte[] grp : groups) {
            ProtoReader gr = new ProtoReader(grp);
            while (gr.hasNext()) {
                int tag = gr.readVarint32();
                int fn = tag >>> 3;
                int wt = tag & 7;
                if (fn == 1 && wt == 2) {
                    NodeFeature nf = parseSingleNode(gr.readBytes(), strings, granularity, latOffset, lonOffset);
                    if (nf != null) nodes.add(nf);
                } else if (fn == 2 && wt == 2) {
                    parseDenseNodes(gr.readBytes(), strings, granularity, latOffset, lonOffset, nodes);
                } else if (fn == 3 && wt == 2) {
                    WayCandidate wc = parseWay(gr.readBytes(), strings);
                    if (wc != null) ways.add(wc);
                } else {
                    gr.skip(wt);
                }
            }
        }
        return new PrimitiveBlockData(nodes, ways);
    }

    private static void extractNeededNodeCoords(byte[] raw, Set<Long> neededIds, Map<Long, double[]> out) throws IOException {
        int granularity = 100;
        long latOffset = 0;
        long lonOffset = 0;
        List<byte[]> groups = new ArrayList<>();
        ProtoReader r = new ProtoReader(raw);
        while (r.hasNext()) {
            int tag = r.readVarint32();
            int fn = tag >>> 3;
            int wt = tag & 7;
            if (fn == 2 && wt == 2) groups.add(r.readBytes());
            else if (fn == 17 && wt == 0) granularity = r.readVarint32();
            else if (fn == 19 && wt == 0) latOffset = r.readVarint64();
            else if (fn == 20 && wt == 0) lonOffset = r.readVarint64();
            else r.skip(wt);
        }
        for (byte[] grp : groups) {
            ProtoReader gr = new ProtoReader(grp);
            while (gr.hasNext()) {
                int tag = gr.readVarint32();
                int fn = tag >>> 3;
                int wt = tag & 7;
                if (fn == 1 && wt == 2) {
                    parseSingleNodeCoordsOnly(gr.readBytes(), granularity, latOffset, lonOffset, neededIds, out);
                } else if (fn == 2 && wt == 2) {
                    parseDenseNodeCoordsOnly(gr.readBytes(), granularity, latOffset, lonOffset, neededIds, out);
                } else {
                    gr.skip(wt);
                }
            }
        }
    }

    private static List<String> parseStringTable(byte[] bytes) throws IOException {
        List<String> list = new ArrayList<>();
        ProtoReader r = new ProtoReader(bytes);
        while (r.hasNext()) {
            int tag = r.readVarint32();
            int fn = tag >>> 3;
            int wt = tag & 7;
            if (fn == 1 && wt == 2) list.add(new String(r.readBytes(), StandardCharsets.UTF_8));
            else r.skip(wt);
        }
        return list;
    }

    private static NodeFeature parseSingleNode(
            byte[] bytes, List<String> strings, int granularity, long latOffset, long lonOffset) throws IOException {
        long id = 0;
        long rawLat = 0;
        long rawLon = 0;
        List<Integer> keys = new ArrayList<>();
        List<Integer> vals = new ArrayList<>();
        ProtoReader r = new ProtoReader(bytes);
        while (r.hasNext()) {
            int tag = r.readVarint32();
            int fn = tag >>> 3;
            int wt = tag & 7;
            if (fn == 1 && wt == 0) id = r.readVarint64();
            else if (fn == 2) readPackedOrSingleUint32(r, wt, keys);
            else if (fn == 3) readPackedOrSingleUint32(r, wt, vals);
            else if (fn == 8 && wt == 0) rawLat = decodeZigZag64(r.readVarint64());
            else if (fn == 9 && wt == 0) rawLon = decodeZigZag64(r.readVarint64());
            else r.skip(wt);
        }
        if (keys.isEmpty() || keys.size() != vals.size()) return null;
        Map<String, String> tags = new LinkedHashMap<>();
        for (int i = 0; i < keys.size(); i++) {
            int k = keys.get(i), v = vals.get(i);
            if (k >= 0 && k < strings.size() && v >= 0 && v < strings.size()) {
                tags.put(strings.get(k), strings.get(v));
            }
        }
        if (!isRelevantSafetyTags(tags)) return null;
        double lat = 1e-9 * (latOffset + ((long) granularity * rawLat));
        double lon = 1e-9 * (lonOffset + ((long) granularity * rawLon));
        return new NodeFeature(id, lat, lon, tags);
    }

    private static void parseSingleNodeCoordsOnly(
            byte[] bytes, int granularity, long latOffset, long lonOffset,
            Set<Long> neededIds, Map<Long, double[]> out) throws IOException {
        long id = 0;
        long rawLat = 0;
        long rawLon = 0;
        ProtoReader r = new ProtoReader(bytes);
        while (r.hasNext()) {
            int tag = r.readVarint32();
            int fn = tag >>> 3;
            int wt = tag & 7;
            if (fn == 1 && wt == 0) id = r.readVarint64();
            else if (fn == 8 && wt == 0) rawLat = decodeZigZag64(r.readVarint64());
            else if (fn == 9 && wt == 0) rawLon = decodeZigZag64(r.readVarint64());
            else r.skip(wt);
        }
        if (neededIds.contains(id)) {
            double lat = 1e-9 * (latOffset + ((long) granularity * rawLat));
            double lon = 1e-9 * (lonOffset + ((long) granularity * rawLon));
            out.put(id, new double[]{lat, lon});
        }
    }

    private static void parseDenseNodes(
            byte[] bytes, List<String> strings, int granularity, long latOffset, long lonOffset,
            List<NodeFeature> out) throws IOException {
        byte[] idBytes = null, latBytes = null, lonBytes = null, kvBytes = null;
        ProtoReader r = new ProtoReader(bytes);
        while (r.hasNext()) {
            int tag = r.readVarint32();
            int fn = tag >>> 3;
            int wt = tag & 7;
            if (fn == 1 && wt == 2) idBytes = r.readBytes();
            else if (fn == 8 && wt == 2) latBytes = r.readBytes();
            else if (fn == 9 && wt == 2) lonBytes = r.readBytes();
            else if (fn == 10 && wt == 2) kvBytes = r.readBytes();
            else r.skip(wt);
        }
        if (idBytes == null || latBytes == null || lonBytes == null) return;
        ProtoReader ir = new ProtoReader(idBytes);
        ProtoReader latR = new ProtoReader(latBytes);
        ProtoReader lonR = new ProtoReader(lonBytes);
        ProtoReader kvR = kvBytes != null ? new ProtoReader(kvBytes) : null;

        long curId = 0, curLat = 0, curLon = 0;
        while (ir.hasNext() && latR.hasNext() && lonR.hasNext()) {
            curId += decodeZigZag64(ir.readVarint64());
            curLat += decodeZigZag64(latR.readVarint64());
            curLon += decodeZigZag64(lonR.readVarint64());

            Map<String, String> tags = null;
            if (kvR != null && kvR.hasNext()) {
                while (kvR.hasNext()) {
                    int k = kvR.readVarint32();
                    if (k == 0) break;
                    if (!kvR.hasNext()) break;
                    int v = kvR.readVarint32();
                    if (k > 0 && k < strings.size() && v >= 0 && v < strings.size()) {
                        if (tags == null) tags = new LinkedHashMap<>();
                        tags.put(strings.get(k), strings.get(v));
                    }
                }
            }
            if (tags != null && isRelevantSafetyTags(tags)) {
                double lat = 1e-9 * (latOffset + ((long) granularity * curLat));
                double lon = 1e-9 * (lonOffset + ((long) granularity * curLon));
                out.add(new NodeFeature(curId, lat, lon, tags));
            }
        }
    }

    private static void parseDenseNodeCoordsOnly(
            byte[] bytes, int granularity, long latOffset, long lonOffset,
            Set<Long> neededIds, Map<Long, double[]> out) throws IOException {
        byte[] idBytes = null, latBytes = null, lonBytes = null;
        ProtoReader r = new ProtoReader(bytes);
        while (r.hasNext()) {
            int tag = r.readVarint32();
            int fn = tag >>> 3;
            int wt = tag & 7;
            if (fn == 1 && wt == 2) idBytes = r.readBytes();
            else if (fn == 8 && wt == 2) latBytes = r.readBytes();
            else if (fn == 9 && wt == 2) lonBytes = r.readBytes();
            else r.skip(wt);
        }
        if (idBytes == null || latBytes == null || lonBytes == null) return;
        ProtoReader ir = new ProtoReader(idBytes);
        ProtoReader latR = new ProtoReader(latBytes);
        ProtoReader lonR = new ProtoReader(lonBytes);
        long curId = 0, curLat = 0, curLon = 0;
        while (ir.hasNext() && latR.hasNext() && lonR.hasNext()) {
            curId += decodeZigZag64(ir.readVarint64());
            curLat += decodeZigZag64(latR.readVarint64());
            curLon += decodeZigZag64(lonR.readVarint64());
            if (neededIds.contains(curId)) {
                double lat = 1e-9 * (latOffset + ((long) granularity * curLat));
                double lon = 1e-9 * (lonOffset + ((long) granularity * curLon));
                out.put(curId, new double[]{lat, lon});
            }
        }
    }

    private static WayCandidate parseWay(byte[] bytes, List<String> strings) throws IOException {
        long id = 0;
        List<Integer> keys = new ArrayList<>();
        List<Integer> vals = new ArrayList<>();
        byte[] refsBytes = null;
        ProtoReader r = new ProtoReader(bytes);
        while (r.hasNext()) {
            int tag = r.readVarint32();
            int fn = tag >>> 3;
            int wt = tag & 7;
            if (fn == 1 && wt == 0) id = r.readVarint64();
            else if (fn == 2) readPackedOrSingleUint32(r, wt, keys);
            else if (fn == 3) readPackedOrSingleUint32(r, wt, vals);
            else if (fn == 8 && wt == 2) refsBytes = r.readBytes();
            else r.skip(wt);
        }
        if (keys.isEmpty() || keys.size() != vals.size() || refsBytes == null) return null;
        Map<String, String> tags = new LinkedHashMap<>();
        for (int i = 0; i < keys.size(); i++) {
            int k = keys.get(i), v = vals.get(i);
            if (k >= 0 && k < strings.size() && v >= 0 && v < strings.size()) {
                tags.put(strings.get(k), strings.get(v));
            }
        }
        if (!isRelevantSafetyTags(tags)) return null;
        List<Long> refs = new ArrayList<>();
        ProtoReader rr = new ProtoReader(refsBytes);
        long curRef = 0;
        while (rr.hasNext()) {
            curRef += decodeZigZag64(rr.readVarint64());
            refs.add(curRef);
        }
        return refs.isEmpty() ? null : new WayCandidate(id, tags, refs);
    }

    private static void readPackedOrSingleUint32(ProtoReader r, int wt, List<Integer> out) throws IOException {
        if (wt == 2) {
            ProtoReader pr = new ProtoReader(r.readBytes());
            while (pr.hasNext()) out.add(pr.readVarint32());
        } else if (wt == 0) {
            out.add(r.readVarint32());
        } else {
            r.skip(wt);
        }
    }

    private static long decodeZigZag64(long n) {
        return (n >>> 1) ^ -(n & 1L);
    }

    private static final class ProtoReader {
        private final byte[] buf;
        private int pos;

        ProtoReader(byte[] buf) {
            this.buf = buf;
        }

        boolean hasNext() {
            return pos < buf.length;
        }

        int readVarint32() throws IOException {
            return (int) readVarint64();
        }

        long readVarint64() throws IOException {
            long result = 0;
            int shift = 0;
            while (pos < buf.length) {
                byte b = buf[pos++];
                result |= (long) (b & 0x7F) << shift;
                if ((b & 0x80) == 0) return result;
                shift += 7;
                if (shift >= 70) throw new IOException("Malformed varint");
            }
            throw new IOException("Truncated varint");
        }

        byte[] readBytes() throws IOException {
            int len = readVarint32();
            if (len < 0 || pos + len > buf.length) throw new IOException("Invalid length-delimited field");
            byte[] out = new byte[len];
            System.arraycopy(buf, pos, out, 0, len);
            pos += len;
            return out;
        }

        void skip(int wireType) throws IOException {
            switch (wireType) {
                case 0 -> readVarint64();
                case 1 -> { if (pos + 8 > buf.length) throw new IOException("Truncated 64-bit"); pos += 8; }
                case 2 -> { int len = readVarint32(); if (len < 0 || pos + len > buf.length) throw new IOException("Truncated bytes"); pos += len; }
                case 5 -> { if (pos + 4 > buf.length) throw new IOException("Truncated 32-bit"); pos += 4; }
                default -> throw new IOException("Unsupported protobuf wire type: " + wireType);
            }
        }
    }
}
