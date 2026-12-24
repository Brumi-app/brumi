# Brumi-server

Backend voor meldingen (fase 8) en live verkeer (fase 7). Kotlin + Ktor, PostgreSQL met PostGIS.

## Wat het doet

- **Meldingen** (`/v1/reports`): melden, bevestigen ("staat er nog"), ontkennen ("weg"), intrekken binnen 5 minuten,
  opvragen per gebied of langs een route. Levensduur per type (file 30 min, flitser 2 uur, slecht wegdek 7 dagen…);
  elke bevestiging verlengt met de helft. Twee keer vaker "weg" dan "staat er nog" haalt een melding weg.
- **Misbruik**: maximaal 10 meldingen per uur per toestel, een vertrouwensscore per toestel (bevestigd +1,
  weggestemd −1; vanaf −5 worden meldingen geweigerd). Dezelfde situatie binnen 150 m telt als bevestiging.
- **Duitsland**: flitsers, politie en trajectcontroles worden daar geweigerd en nooit verstuurd (StVO § 23 lid 1c).
- **Verkeer** (`/v1/traffic`): NDW open data, elke minuut ververst: incidenten, werk en afsluitingen
  (actueel beeld), matrixborden met posities uit het MSI-shapebestand, en snelheden van meetlussen voor files
  en vertraging. `POST /v1/traffic/along` geeft alles langs een route; `GET /v1/traffic/area` GeoJSON voor de kaart.
  `POST /v1/traffic/events/vote` meldt dat een NDW-incident weg is; stemmen staan alleen in het geheugen.
- **Plekken** (`/v1/places`): laadpalen en tankstations in een gebied of langs een route.
- **Limieten** (`/v1/limits/conditional`): tijdsafhankelijke snelheidslimieten uit OpenStreetMap.
- **Config** (`/v1/config`): kaart-, routeer- en zoekadressen voor de app.
- **Beheer** (`/admin`): lijst met meldingen, "verloop nu" en "verwijder". Basic auth, gebruiker `admin`.

## Privacy

Er worden geen ritten, routes of posities van bestuurders opgeslagen. Een route wordt alleen gebruikt om te
kijken wat erlangs ligt. Het toestel-id van de app (willekeurig, per installatie) wordt alleen als HMAC-hash
bewaard, bij de melding zelf; een dag na het verlopen worden melding, stemmen en hash verwijderd.

## Draaien

```
../gradlew -p . test            # tests (PostGIS-tests via Docker, anders overgeslagen)
../gradlew -p . installDist     # build/install/brumi-server
docker compose up --build       # met database; zet eerst een .env (zie docker-compose.yml)
```

Instellingen via omgevingsvariabelen, nooit in git: `DATABASE_URL`, `DATABASE_USER`, `DATABASE_PASSWORD`,
`DEVICE_SECRET` (verplicht in productie), `ADMIN_PASSWORD`, `PORT`, `IMPORT_TRAFFIC`, `TILES_URL`, `GLYPHS_URL`, `IMPORT_LIMITS`,
`ROUTING_URL`, `SEARCH_URL`, `CURVY_ROUTING_URL`, `VALHALLA_URL`, `TRAFFIC_TAR`, `DATA_DIR`, `IMPORT_CAMERAS`, `IMPORT_PLACES`. Zonder `DATABASE_URL` blijven meldingen alleen in het geheugen.

De debug-app praat met `http://10.0.2.2:8080` (de computer achter de emulator); een release-build alleen met
`BRUMI_SERVER_URL` uit `local.properties` of de omgeving. Zonder server staan melden en live verkeer uit.

## Bronnen

NDW open data (opendata.ndw.nu), licentie CC0. Voor België (Verkeerscentrum Vlaanderen, Wallonië),
Luxemburg (CITA) en Duitsland (Autobahn GmbH) komen eigen importers.
