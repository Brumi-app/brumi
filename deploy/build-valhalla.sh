#!/bin/sh
# First build of the own Valhalla (routing) from the extracts already on the machine, with a live traffic
# file, and then the switch: the app routes on it (ROUTING_URL leaves .env) and gets live traffic in its routes.
# GraphHopper stops during the build to stay within memory (curvy routes are away for a few hours), so run
# it at night. When anything fails the app keeps the outside routing server.
set -eu
cd "$(dirname "$0")"
COMPOSE="docker-compose"
command -v docker-compose >/dev/null 2>&1 || COMPOSE="docker compose"
SERVER_UID=10001
TILES=valhalla/custom_files

restore() {
  echo "$(date -Is) routing: $1; keeping the outside routing server" >&2
  $COMPOSE up -d --no-deps graphhopper
  exit 1
}

echo "$(date -Is) routing: build"
$COMPOSE stop graphhopper
docker run --rm -v "$PWD/$TILES:/custom_files" \
  -e serve_tiles=False -e build_admins=True -e build_time_zones=True -e build_elevation=False \
  -e build_transit=False -e traffic_name=traffic -e server_threads=4 \
  ghcr.io/valhalla/valhalla-scripted:latest || restore "build failed"
[ -f "$TILES/valhalla_tiles.tar" ] && [ -f "$TILES/traffic.tar" ] || restore "no tiles after the build"
chown "$SERVER_UID" "$TILES/traffic.tar"
$COMPOSE up -d --no-deps graphhopper

echo "$(date -Is) routing: start"
$COMPOSE up -d --no-deps valhalla
ok=0
for _ in $(seq 1 60); do
  if curl -sf http://localhost/valhalla/status >/dev/null; then ok=1; break; fi
  sleep 10
done
[ $ok = 1 ] || restore "Valhalla does not answer"
# One route in the Netherlands and one in Germany: both extracts must be in.
for q in '{"locations":[{"lat":52.3676,"lon":4.9041},{"lat":52.0907,"lon":5.1214}],"costing":"auto"}' \
  '{"locations":[{"lat":50.9375,"lon":6.9603},{"lat":50.7374,"lon":7.0982}],"costing":"auto"}'; do
  curl -sf -H 'Content-Type: application/json' -d "$q" http://localhost/valhalla/route | grep -q '"summary"' ||
    restore "test route failed"
done

echo "$(date -Is) routing: switch the app over"
mkdir -p server-data
chown "$SERVER_UID" server-data
sed -i '/^ROUTING_URL=/d' .env
$COMPOSE up -d --no-deps server
echo "$(date -Is) routing: done, the app routes on the own Valhalla with live traffic"
