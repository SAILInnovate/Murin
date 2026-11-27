#!/usr/bin/env bash
# Build paths.pmtiles: footpaths, bridleways, byways, tracks and cycleways from OpenStreetMap.
#
# Free OS data has no footpaths (Zoomstack's roads layer is vehicle roads only), so this layer is
# what makes the map useful for walking. Rights-of-way status comes from the OSM `designation` tag
# (public_footpath, public_bridleway, restricted_byway, byway_open_to_all_traffic, ...).
#
# Usage: build_paths.sh <input.osm.pbf> <out.pmtiles> [minlon,minlat,maxlon,maxlat]
# Needs: osmium-tool, tippecanoe, pmtiles   (brew install osmium-tool tippecanoe pmtiles)
set -euo pipefail

IN="$1"; OUT="$2"; BBOX="${3:-}"
WORK="$(mktemp -d "${OSMAPS_TMP:-$HOME/osmaps-data/tmp}.XXXXXX")"
trap 'rm -rf "$WORK"' EXIT

if [ -n "$BBOX" ]; then
  echo "== cutting region $BBOX"
  osmium extract --bbox "$BBOX" --strategy=simple "$IN" -o "$WORK/region.osm.pbf" --overwrite
  IN="$WORK/region.osm.pbf"
fi

echo "== selecting walkable ways"
# Anything routable on foot that is not a road (roads are in Zoomstack), plus any way carrying a designation.
osmium tags-filter "$IN" \
  w/highway=footway,path,bridleway,track,steps,cycleway,pedestrian,byway \
  w/designation \
  -o "$WORK/walk.osm.pbf" --overwrite
# Drop town pavements and crossings: they are drawn by the road casing and would swamp the map.
osmium tags-filter -i "$WORK/walk.osm.pbf" \
  w/footway=sidewalk,crossing,traffic_island,link \
  -o "$WORK/paths.osm.pbf" --overwrite

cat > "$WORK/export.json" <<'JSON'
{
  "attributes": { "type": false, "id": false, "version": false, "changeset": false, "timestamp": false, "uid": false, "user": false, "way_nodes": false },
  "linear_tags": true,
  "include_tags": ["highway", "designation", "name", "ref", "access", "foot", "bicycle", "horse", "surface", "trail_visibility", "sac_scale", "bridge", "tunnel"]
}
JSON

echo "== tiling"
osmium export "$WORK/paths.osm.pbf" -c "$WORK/export.json" -f geojsonseq -x print_record_separator=false \
  --geometry-types=linestring --overwrite -o - \
  | tippecanoe -o "$WORK/paths.mbtiles" --force --quiet \
      -l paths -Z11 -z15 \
      --drop-densest-as-needed --extend-zooms-if-still-dropping \
      --no-tile-size-limit \
      --temporary-directory "$WORK" \
      -y highway -y designation -y name -y ref -y access -y foot -y bicycle -y horse \
      -y surface -y trail_visibility -y sac_scale -y bridge -y tunnel \
      --attribution "© OpenStreetMap contributors"

pmtiles convert "$WORK/paths.mbtiles" "$OUT"
ls -la "$OUT"
