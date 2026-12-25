# Brumi-server installeren

Alles op één Linux-machine met Docker: de Brumi-server (meldingen, verkeer, config) met PostgreSQL/PostGIS,
Valhalla (routes), GraphHopper (bochtige routes) en Photon (zoeken) voor Nederland, België, Luxemburg en Duitsland. Een kleine proxy (Caddy) zet
alles onder één hostnaam:

| Pad | Dienst |
|---|---|
| `/v1/…`, `/admin` | Brumi-server |
| `/valhalla/…` | Valhalla (`/route`, `/trace_attributes`, `/sources_to_targets`) |
| `/graphhopper/…` | GraphHopper (`/route`, profiel `curvy`: bochtige wegen) |
| `/photon/…` | Photon (`/api`, `/reverse`) |

HTTPS regelt een reverse proxy ervoor (bijvoorbeeld Nginx Proxy Manager). De server geeft via `/v1/config` de
adressen van routering en zoeken door aan de app, dus de app hoeft alleen het adres van de server te kennen
(`BRUMI_SERVER_URL`).

## Benodigd

- 8 kernen, 16 GB geheugen, 150 GB schijf (SSD). Het opbouwen van de routegraaf van Duitsland kost het meeste
  geheugen; de zoekindex is ongeveer 25 GB.
- Docker met Compose.

## Installeren

```
cd /opt/brumi                      # kopie van deze map
mkdir server && cp -r ../server/Dockerfile ../server/build/install server/   # na: ./gradlew -p server installDist
cp .env.example .env               # vul BRUMI_DOMAIN en de geheimen in (openssl rand -hex 32)
./fetch-data.sh                    # OSM-extracten voor de routes (~6 GB)
docker compose up -d --build
```

De eerste start duurt lang: Valhalla bouwt de routegraaf (ongeveer een uur) en Photon bouwt de zoekindex uit de
landendumps van GraphHopper (ook ongeveer een uur). GraphHopper voegt de OSM-extracten samen en bouwt daarna
zijn eigen graaf voor bochtige routes (een tot twee uur, ±6 GB geheugen). Volgen met `docker compose logs -f valhalla photon`.

Valhalla krijgt een bestand voor live verkeer (`valhalla/custom_files/traffic.tar`). De server schrijft daar
elke halve minuut de gemeten snelheden van NDW in (alleen trage stukken snelweg), zodat routes om files heen
gaan en hun reistijd de file al bevat. Het bestand moet van gebruiker 10001 zijn (de server in de container).
De server zet ook de maximumsnelheden van Rijkswaterstaat (WKD, maandelijks) om naar OSM-wegen via de eigen
Valhalla en bewaart het resultaat in `server-data/` (ook van 10001).

`build-valhalla.sh` doet de eerste bouw van Valhalla met verkeersbestand op een bestaande installatie, test
twee routes en zet de app daarna over (haalt `ROUTING_URL` uit `.env`). GraphHopper staat tijdens de bouw stil.

## Bijwerken

`update-data.sh` haalt nieuwe OSM-gegevens op, bouwt routegraaf, bochtige graaf en zoekindex naast de huidige
en wisselt ze daarna om, dus routes en zoeken blijven werken (bochtige routes zijn tijdens de run weg). Eens
per week via systemd (woensdagnacht 02:00):

```
sudo cp systemd/brumi-update-data.* /etc/systemd/system/
sudo systemctl daemon-reload && sudo systemctl enable --now brumi-update-data.timer
```

Een nieuwe versie van de server: `./gradlew -p server installDist`, `build/install` en `Dockerfile` naar
`server/` kopiëren en `docker compose up -d --build server`.

## Privacy

De proxy houdt geen toegangslog bij en de diensten slaan geen routes of zoekvragen op. Zet in de reverse proxy
ervoor ook het toegangslog uit (`access_log off;`), anders staan routes en zoekvragen daar alsnog in. Het
beheerscherm `/admin` hoort alleen vanaf het eigen netwerk bereikbaar te zijn.

## Huidige installatie

Een eigen server van de opdrachtgever, achter Nginx Proxy Manager. Adres en toegang staan niet in deze openbare repository; zie `docs/overdracht.md`. De app krijgt het adres via `BRUMI_SERVER_URL`.
