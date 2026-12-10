#!/usr/bin/env bash
set -euo pipefail

# Reproducible Indian OpenStreetMap (.osm.pbf) download, checksum verification,
# disk-space check, and GraphHopper graph cache build.
# Attribution: Map data © OpenStreetMap contributors (ODbL).

OSM_PBF_URL="${OSM_PBF_URL:-https://download.geofabrik.de/asia/india/southern-zone-latest.osm.pbf}"
OSM_MD5_URL="${OSM_MD5_URL:-${OSM_PBF_URL}.md5}"
DATA_DIR="${GRAPHHOPPER_DATA_DIR:-./infrastructure/graphhopper/data}"
PBF_FILE="$DATA_DIR/osm/india-region.osm.pbf"
MIN_FREE_KB="${MIN_FREE_KB:-4194304}" # 4 GB default minimum free space

mkdir -p "$DATA_DIR/osm" "$DATA_DIR/graph-cache"

AVAIL_KB=$(df -Pk "$DATA_DIR" | awk 'NR==2 {print $4}')
if [ "${AVAIL_KB:-0}" -lt "$MIN_FREE_KB" ]; then
  echo "[osm-import] ERROR: Insufficient disk space (${AVAIL_KB} KB available, ${MIN_FREE_KB} KB required)." >&2
  exit 1
fi

echo "[osm-import] Downloading OSM extract from: $OSM_PBF_URL"
curl -fL --retry 3 -o "${PBF_FILE}.tmp" "$OSM_PBF_URL"
mv "${PBF_FILE}.tmp" "$PBF_FILE"

if [ -n "${OSM_SHA256:-}" ]; then
  echo "${OSM_SHA256}  ${PBF_FILE}" | shasum -a 256 -c -
elif curl -fsL -o "${PBF_FILE}.md5" "$OSM_MD5_URL"; then
  EXPECTED_MD5=$(awk '{print $1}' "${PBF_FILE}.md5")
  ACTUAL_MD5=$(md5 -q "$PBF_FILE" 2>/dev/null || md5sum "$PBF_FILE" | awk '{print $1}')
  if [ "$EXPECTED_MD5" != "$ACTUAL_MD5" ]; then
    echo "[osm-import] ERROR: MD5 checksum mismatch (expected=$EXPECTED_MD5 actual=$ACTUAL_MD5)" >&2
    exit 1
  fi
  echo "[osm-import] MD5 checksum verified."
else
  echo "[osm-import] WARNING: No checksum available; proceeding with downloaded extract."
fi

echo "[osm-import] Building GraphHopper graph cache via container..."
docker run --rm \
  -v "$(pwd)/infrastructure/graphhopper/config.yml:/graphhopper/config.yml:ro" \
  -v "$(cd "$DATA_DIR" && pwd):/data" \
  israelhikingmap/graphhopper:9.1 \
  import --config /graphhopper/config.yml

if [ ! -f "$DATA_DIR/graph-cache/nodes" ]; then
  echo "[osm-import] ERROR: GraphHopper graph cache build incomplete." >&2
  exit 1
fi
echo "[osm-import] GraphHopper graph cache built successfully."
