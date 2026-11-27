#!/usr/bin/env bash
# Build a complete Waymark map pack from scratch.
#
#   ./build_all.sh gb                                  the whole of Great Britain  (~3.7 GB, ~30 min, 8+ GB RAM)
#   ./build_all.sh lakes -3.45,54.35,-2.95,54.65       a small region for testing  (~25 MB, ~1 min)
#
# Output: $OSMAPS_DATA/packs/<name>/   (default ~/osmaps-data/packs/<name>/)
# Needs:  brew install pmtiles tippecanoe osmium-tool;  python3 with numpy tifffile imagecodecs
#         (set PY to a python that has them if the default python3 doesn't)
set -euo pipefail

NAME="${1:?usage: build_all.sh <pack-name> [minlon,minlat,maxlon,maxlat]}"
BBOX="${2:-}"
HERE="$(cd "$(dirname "$0")" && pwd)"
DATA="${OSMAPS_DATA:-$HOME/osmaps-data}"
PY="${PY:-python3}"
OUT="$DATA/packs/$NAME"
export OSMAPS_DATA="$DATA" OSMAPS_TMP="${OSMAPS_TMP:-$DATA/tmp-parent/job}" OSMAPS_TMPDIR="${OSMAPS_TMPDIR:-$DATA/tmp-parent}"
mkdir -p "$OUT" "$DATA/tmp-parent"

echo "== 1/7 download source data (skips what is already there and verified)"
"$PY" "$HERE/fetch_data.py"

echo "== 2/7 basemap (OS Open Zoomstack)"
MB="$DATA/zoomstack/OS_Open_Zoomstack.mbtiles"
if [ -n "$BBOX" ]; then
  pmtiles convert "$MB" "$DATA/tmp-parent/full-basemap.pmtiles" --force
  pmtiles extract "$DATA/tmp-parent/full-basemap.pmtiles" "$OUT/basemap.pmtiles" --bbox="$BBOX"
  rm -f "$DATA/tmp-parent/full-basemap.pmtiles"
else
  pmtiles convert "$MB" "$OUT/basemap.pmtiles" --force
fi

echo "== 3/7 footpaths and bridleways (OpenStreetMap)"
"$HERE/build_paths.sh" "$DATA/osm/great-britain-latest.osm.pbf" "$OUT/paths.pmtiles" ${BBOX:+"$BBOX"}

echo "== 4/7 search database (places and postcodes)"
if [ -n "$BBOX" ]; then
  EN=$("$PY" -I - "$BBOX" <<'EOF'
import sys
from pyproj import Transformer
x0, y0, x1, y1 = [float(v) for v in sys.argv[1].split(",")]
t = Transformer.from_crs("EPSG:4326", "EPSG:27700", always_xy=True)
a = t.transform(x0 - 0.15, y0 - 0.05); b = t.transform(x1 + 0.15, y1 + 0.05)
print(int(min(a[0], b[0])), int(min(a[1], b[1])), int(max(a[0], b[0])), int(max(a[1], b[1])))
EOF
)
  # shellcheck disable=SC2086
  "$PY" "$HERE/build_places.py" "$DATA/names/opname_csv_gb.zip" "$DATA/codepoint/codepo_gb.zip" "$OUT/places.db" $EN
else
  "$PY" "$HERE/build_places.py" "$DATA/names/opname_csv_gb.zip" "$DATA/codepoint/codepo_gb.zip" "$OUT/places.db"
fi

echo "== 5/7 elevation grid (OS Terrain 50)"
if [ -n "$BBOX" ]; then
  echo "   (using the whole-GB grid: it is only ~100 MB)"
fi
"$PY" "$HERE/build_dem.py" "$DATA/terrain50/terr50_gagg_gb.zip" "$OUT/dem.bin"

echo "== 6/7 walking graph for snap-to-path"
"$PY" "$HERE/build_routing.py" --pbf "$DATA/osm/great-britain-latest.osm.pbf" "$OUT/routing.bin" ${BBOX:+"$BBOX"}

echo "== 7/7 manifest (records file sizes so the app can spot an interrupted copy)"
"$PY" "$HERE/make_manifest.py" "$OUT" "${NAME}" ${BBOX:+"$BBOX"}

echo
echo "Done: $OUT"
echo "Copy it to the phone:  adb push \"$OUT\" /sdcard/Android/data/app.waymark.gb/files/packs/"
