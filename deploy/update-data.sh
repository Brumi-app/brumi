#!/bin/sh
# Weekly refresh of routing (Valhalla, GraphHopper) and search (Photon) data from OpenStreetMap.
# Each is built next to the live data and swapped in afterwards; Valhalla and Photon keep answering during
# their builds. GraphHopper (curvy routes) is stopped for the whole run to stay within memory, so run this
# at night (brumi-update-data.timer). A failed build keeps the old data.
set -eu
cd "$(dirname "$0")"
COMPOSE="docker-compose"
command -v docker-compose >/dev/null 2>&1 || COMPOSE="docker compose"
SERVER_UID=10001

echo "$(date -Is) routing: download"
rm -rf valhalla/next && mkdir -p valhalla/next
for c in netherlands belgium luxembourg germany; do
  curl -sSfL -o "valhalla/next/$c-latest.osm.pbf" "https://download.geofabrik.de/europe/$c-latest.osm.pbf"
done
$COMPOSE stop graphhopper

echo "$(date -Is) routing: build"
docker run --rm -v "$PWD/valhalla/next:/custom_files" \
  -e serve_tiles=False -e build_admins=True -e build_time_zones=True -e build_elevation=False \
  -e build_transit=False -e traffic_name=traffic -e server_threads=4 \
  ghcr.io/valhalla/valhalla-scripted:latest || true
if [ -f valhalla/next/valhalla_tiles.tar ] && [ -f valhalla/next/traffic.tar ]; then
  chown "$SERVER_UID" valhalla/next/traffic.tar
  $COMPOSE stop valhalla
  rm -rf valhalla/old && mv valhalla/custom_files valhalla/old && mv valhalla/next valhalla/custom_files
  # Recreated, so its folder is the new one. The server sees the new traffic file by itself.
  $COMPOSE up -d --no-deps --force-recreate valhalla
  rm -rf valhalla/old
  echo "$(date -Is) routing: swapped"
else
  rm -rf valhalla/next
  echo "$(date -Is) routing: build failed, keeping the old tiles" >&2
fi

echo "$(date -Is) curvy routes: build"
# From the (new) extracts in valhalla/custom_files, in graphhopper/data/next, then swapped in.
rm -rf graphhopper/data/next
if $COMPOSE run --rm --no-deps -e GH_DATA=/data/next -e BUILD_ONLY=1 graphhopper &&
  [ -f graphhopper/data/next/graph-cache/landmarks_curvy ]; then
  rm -rf graphhopper/data/graph-cache graphhopper/data/region.osm.pbf
  mv graphhopper/data/next/region.osm.pbf graphhopper/data/next/graph-cache graphhopper/data/
  echo "$(date -Is) curvy routes: swapped"
else
  echo "$(date -Is) curvy routes: build failed, keeping the old graph" >&2
fi
rm -rf graphhopper/data/next

echo "$(date -Is) search: build"
rm -rf photon/next
if $COMPOSE run --rm --no-deps -e PHOTON_HOME=/photon/next -e BUILD_ONLY=1 photon &&
  [ -d photon/next/photon_data ]; then
  $COMPOSE stop photon
  rm -rf photon/old_data && mv photon/photon_data photon/old_data && mv photon/next/photon_data photon/photon_data
  # "start" left the stopped container down on 2026-12-16 (search gave 502 for two days): use "up".
  $COMPOSE up -d --no-deps photon
  rm -rf photon/old_data
  echo "$(date -Is) search: swapped"
else
  echo "$(date -Is) search: build failed, keeping the old index" >&2
fi
rm -rf photon/next

# Whatever happened above, search and curvy routes must be running when the update ends.
$COMPOSE up -d --no-deps photon graphhopper
echo "$(date -Is) done"
