package com.saferoute.safety;

import com.saferoute.safety.dto.PbfCoverageDto;
import com.saferoute.safety.dto.PbfIngestRequest;
import com.saferoute.safety.dto.SafetyImportRunDto;
import com.saferoute.safety.entity.SafetyFactorObservation;
import com.saferoute.safety.entity.SafetyImportRun;
import com.saferoute.safety.entity.VerificationStatus;
import com.saferoute.safety.repository.SafetyFactorObservationRepository;
import com.saferoute.safety.repository.SafetyImportRunRepository;
import com.saferoute.safety.service.LocalOsmPbfSafetyImporter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.Deflater;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalOsmPbfSafetyImporterTest {

    @TempDir
    Path tempDir;

    @Test
    void parsesNodesDenseNodesAndWayCentroidsWithPendingStatusAndMissingTagNeutrality() throws Exception {
        Path pbf = tempDir.resolve("sample-india-extract.osm.pbf");
        Files.write(pbf, buildSyntheticPbf(true));

        InMemoryState state = new InMemoryState();
        LocalOsmPbfSafetyImporter importer = new LocalOsmPbfSafetyImporter(
                obsRepoProxy(state), runRepoProxy(state), noOpTxManager(), pbf, 2);

        PbfCoverageDto cov = importer.getCoverage();
        assertTrue(cov.available());
        assertEquals("sample-india-extract.osm.pbf", cov.datasetName());
        assertTrue(cov.coverageDisclaimer().contains("not a complete India-wide dataset"));

        UUID adminId = UUID.randomUUID();
        SafetyImportRunDto run = importer.runSyncImport(adminId, null);
        assertEquals("COMPLETED", run.status());
        assertEquals(3, run.observationsInserted());
        assertEquals(0, run.duplicatesSkipped());
        assertEquals(2, run.batchesCommitted());

        SafetyFactorObservation lamp = state.obsBySourceId("node/101");
        assertNotNull(lamp);
        assertEquals(VerificationStatus.PENDING, lamp.getVerificationStatus());
        assertEquals(LocalOsmPbfSafetyImporter.PROVENANCE_PBF, lamp.getProvenance());
        assertEquals("sample-india-extract.osm.pbf", lamp.getDatasetName());
        assertEquals(25.0, lamp.getLightingScore());
        assertNull(lamp.getCctvScore());
        assertNull(lamp.getPublicActivityScore());

        SafetyFactorObservation police = state.obsBySourceId("node/201");
        assertNotNull(police);
        assertFalse(police.isPoliceVerified());
        assertFalse(police.isPoliceOperational24x7());
        assertFalse(police.isPolicePublicAccessible());
        assertNull(police.getLightingScore());

        SafetyFactorObservation hospitalWay = state.obsBySourceId("way/301");
        assertNotNull(hospitalWay);
        assertEquals(12.975, hospitalWay.getLatitude(), 0.0005);
        assertEquals(77.595, hospitalWay.getLongitude(), 0.0005);
        assertFalse(hospitalWay.isHospitalVerified());
        assertFalse(hospitalWay.isHospitalOperational24x7());
        assertFalse(hospitalWay.isHospitalPublicAccessible());

        // Repeat import must skip all 3 duplicates
        SafetyImportRunDto repeat = importer.runSyncImport(adminId, null);
        assertEquals("COMPLETED", repeat.status());
        assertEquals(0, repeat.observationsInserted());
        assertEquals(3, repeat.duplicatesSkipped());
    }

    @Test
    void handlesMalformedPbfAndSupportsBatchFailureResumeWithoutDuplicates() throws Exception {
        Path badPbf = tempDir.resolve("corrupt.osm.pbf");
        Files.write(badPbf, new byte[]{0x00, 0x00, 0x00, 0x05, 0x7F, 0x7F, 0x7F, 0x7F, 0x7F});
        InMemoryState badState = new InMemoryState();
        LocalOsmPbfSafetyImporter badImporter = new LocalOsmPbfSafetyImporter(
                obsRepoProxy(badState), runRepoProxy(badState), noOpTxManager(), badPbf, 10);
        SafetyImportRunDto failedRun = badImporter.runSyncImport(UUID.randomUUID(), null);
        assertEquals("FAILED", failedRun.status());
        assertEquals(0, failedRun.observationsInserted());

        // Batch failure on 2nd batch followed by resume
        Path pbf = tempDir.resolve("resume-test.osm.pbf");
        Files.write(pbf, buildSyntheticPbf(true));
        InMemoryState state = new InMemoryState();
        state.failOnSaveAllCall = 2;
        LocalOsmPbfSafetyImporter importer = new LocalOsmPbfSafetyImporter(
                obsRepoProxy(state), runRepoProxy(state), noOpTxManager(), pbf, 1);

        UUID adminId = UUID.randomUUID();
        SafetyImportRunDto failed = importer.runSyncImport(adminId, null);
        assertEquals("FAILED", failed.status());
        assertEquals(1, failed.observationsInserted());
        assertEquals(1, failed.batchesCommitted());

        // Clear failure and resume
        state.failOnSaveAllCall = -1;
        SafetyImportRunDto resumed = importer.runSyncImport(adminId, new PbfIngestRequest(null, null, null, null, failed.id()));
        assertEquals("COMPLETED", resumed.status());
        assertEquals(3, state.obsStore.size());
    }

    // --- Minimal In-Memory OSM PBF Builder ---

    private static byte[] buildSyntheticPbf(boolean includeWay) throws IOException {
        ByteArrayOutputStream fileOut = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(fileOut);

        // HeaderBlock with BBox
        byte[] bbox = concat(
                pbSint64(1, 77_000_000_000L),
                pbSint64(2, 78_000_000_000L),
                pbSint64(3, 13_500_000_000L),
                pbSint64(4, 12_500_000_000L)
        );
        byte[] headerBlock = concat(
                pbBytes(1, bbox),
                pbBytes(4, "OsmSchema-V0.6".getBytes(StandardCharsets.UTF_8)),
                pbBytes(4, "DenseNodes".getBytes(StandardCharsets.UTF_8))
        );
        writeBlob(dos, "OSMHeader", headerBlock);

        // Block 1: StringTable + Node(101) + DenseNodes(201, 202, 203)
        List<String> strs = List.of("", "highway", "street_lamp", "amenity", "police", "hospital", "name", "Cubbon PS", "St Martha");
        byte[] stBytes = buildStringTable(strs);
        byte[] node101 = concat(
                pbVarint(1, 101),
                pbBytes(2, pbVarintRaw(1)), // key: highway
                pbBytes(3, pbVarintRaw(2)), // val: street_lamp
                pbSint64(8, 129_716_000L), // 12.9716 * 1e7 (granularity=100 -> *100=1.29716e10? Wait: 1e-9 * 100 * val -> val = deg * 1e7)
                pbSint64(9, 775_946_000L)
        );
        // DenseNodes: 201 (police), 202 (way corner 12.970, 77.590), 203 (way corner 12.980, 77.600)
        byte[] dnIds = concat(pbSint64Raw(201), pbSint64Raw(1), pbSint64Raw(1));
        byte[] dnLats = concat(pbSint64Raw(129_720_000L), pbSint64Raw(-20_000L), pbSint64Raw(100_000L));
        byte[] dnLons = concat(pbSint64Raw(775_950_000L), pbSint64Raw(-50_000L), pbSint64Raw(100_000L));
        byte[] dnKv = concat(
                pbVarintRaw(3), pbVarintRaw(4), pbVarintRaw(6), pbVarintRaw(7), pbVarintRaw(0), // node 201: amenity=police, name=Cubbon PS
                pbVarintRaw(0), // node 202: no tags
                pbVarintRaw(0)  // node 203: no tags
        );
        byte[] denseNodes = concat(pbBytes(1, dnIds), pbBytes(8, dnLats), pbBytes(9, dnLons), pbBytes(10, dnKv));
        byte[] group1 = concat(pbBytes(1, node101), pbBytes(2, denseNodes));
        writeBlob(dos, "OSMData", concat(pbBytes(1, stBytes), pbBytes(2, group1)));

        // Block 2: Way(301) referencing 202 and 203
        if (includeWay) {
            byte[] refs = concat(pbSint64Raw(202), pbSint64Raw(1)); // delta: 202, 203
            byte[] way301 = concat(
                    pbVarint(1, 301),
                    pbBytes(2, concat(pbVarintRaw(3), pbVarintRaw(6))),
                    pbBytes(3, concat(pbVarintRaw(5), pbVarintRaw(8))),
                    pbBytes(8, refs)
            );
            byte[] group2 = pbBytes(3, way301);
            writeBlob(dos, "OSMData", concat(pbBytes(1, stBytes), pbBytes(2, group2)));
        }

        dos.flush();
        return fileOut.toByteArray();
    }

    private static void writeBlob(DataOutputStream dos, String type, byte[] raw) throws IOException {
        Deflater def = new Deflater();
        def.setInput(raw);
        def.finish();
        byte[] tmp = new byte[raw.length + 64];
        int compLen = def.deflate(tmp);
        def.end();
        byte[] comp = new byte[compLen];
        System.arraycopy(tmp, 0, comp, 0, compLen);

        byte[] blob = concat(pbVarint(2, raw.length), pbBytes(3, comp));
        byte[] hdr = concat(pbBytes(1, type.getBytes(StandardCharsets.UTF_8)), pbVarint(3, blob.length));
        dos.writeInt(hdr.length);
        dos.write(hdr);
        dos.write(blob);
    }

    private static byte[] buildStringTable(List<String> strs) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (String s : strs) out.write(pbBytes(1, s.getBytes(StandardCharsets.UTF_8)));
        return out.toByteArray();
    }

    private static byte[] pbBytes(int fn, byte[] val) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(pbVarintRaw((fn << 3) | 2));
        out.write(pbVarintRaw(val.length));
        out.write(val);
        return out.toByteArray();
    }

    private static byte[] pbVarint(int fn, long val) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(pbVarintRaw((fn << 3)));
        out.write(pbVarintRaw(val));
        return out.toByteArray();
    }

    private static byte[] pbSint64(int fn, long val) throws IOException {
        return pbVarint(fn, (val << 1) ^ (val >> 63));
    }

    private static byte[] pbSint64Raw(long val) {
        return pbVarintRaw((val << 1) ^ (val >> 63));
    }

    private static byte[] pbVarintRaw(long v) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        while (true) {
            if ((v & ~0x7FL) == 0) { out.write((int) v); return out.toByteArray(); }
            out.write(((int) v & 0x7F) | 0x80);
            v >>>= 7;
        }
    }

    private static byte[] concat(byte[]... parts) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] p : parts) out.write(p);
        return out.toByteArray();
    }

    private static final class InMemoryState {
        final Map<UUID, SafetyFactorObservation> obsStore = new HashMap<>();
        final Map<UUID, SafetyImportRun> runStore = new HashMap<>();
        int saveAllCalls = 0;
        int failOnSaveAllCall = -1;

        SafetyFactorObservation obsBySourceId(String sid) {
            return obsStore.values().stream().filter(o -> sid.equals(o.getSourceOsmId())).findFirst().orElse(null);
        }
    }

    private static SafetyFactorObservationRepository obsRepoProxy(InMemoryState state) {
        return (SafetyFactorObservationRepository) Proxy.newProxyInstance(
                SafetyFactorObservationRepository.class.getClassLoader(),
                new Class<?>[]{SafetyFactorObservationRepository.class},
                (p, m, a) -> switch (m.getName()) {
                    case "findByProvenanceAndSourceOsmIdIn" -> {
                        String prov = (String) a[0];
                        @SuppressWarnings("unchecked")
                        List<String> ids = (List<String>) a[1];
                        yield state.obsStore.values().stream()
                                .filter(o -> prov.equals(o.getProvenance()) && ids.contains(o.getSourceOsmId()))
                                .toList();
                    }
                    case "saveAll" -> {
                        state.saveAllCalls++;
                        if (state.saveAllCalls == state.failOnSaveAllCall) {
                            throw new RuntimeException("Simulated batch DB write failure");
                        }
                        Iterable<?> items = (Iterable<?>) a[0];
                        List<SafetyFactorObservation> res = new ArrayList<>();
                        for (Object o : items) {
                            SafetyFactorObservation obs = (SafetyFactorObservation) o;
                            if (obs.getId() == null) obs.setId(UUID.randomUUID());
                            state.obsStore.put(obs.getId(), obs);
                            res.add(obs);
                        }
                        yield res;
                    }
                    default -> throw new UnsupportedOperationException(m.getName());
                });
    }

    private static SafetyImportRunRepository runRepoProxy(InMemoryState state) {
        return (SafetyImportRunRepository) Proxy.newProxyInstance(
                SafetyImportRunRepository.class.getClassLoader(),
                new Class<?>[]{SafetyImportRunRepository.class},
                (p, m, a) -> switch (m.getName()) {
                    case "save" -> {
                        SafetyImportRun run = (SafetyImportRun) a[0];
                        if (run.getId() == null) run.setId(UUID.randomUUID());
                        state.runStore.put(run.getId(), run);
                        yield run;
                    }
                    case "findById" -> Optional.ofNullable(state.runStore.get((UUID) a[0]));
                    case "findTop20ByOrderByStartedAtDesc" -> new ArrayList<>(state.runStore.values());
                    default -> throw new UnsupportedOperationException(m.getName());
                });
    }

    private static PlatformTransactionManager noOpTxManager() {
        return new PlatformTransactionManager() {
            @Override public TransactionStatus getTransaction(TransactionDefinition d) { return new SimpleTransactionStatus(); }
            @Override public void commit(TransactionStatus s) {}
            @Override public void rollback(TransactionStatus s) {}
        };
    }
}
