<p align="center"><img src="docs/images/icon.png" width="96" alt="Brumi icon"></p>

<h1 align="center">Brumi</h1>

<p align="center">
  A themeable turn-by-turn navigation app for Android and Android Auto, covering the Netherlands, Belgium,
  Luxembourg and Germany.
</p>

<p align="center"><img src="docs/images/feature-graphic.png" width="720" alt="Brumi"></p>

Brumi looks the way you like. You can pick a quiet map, a pixel-art adventure, an arcade cabinet or a chalkboard.
Under the theme it is a complete navigation app: live traffic, lane guidance, speed limits, matrix signs,
speed cameras and community reports. It runs on your phone and in your car through Android Auto.

> **Status:** beta, not yet on Google Play. The app is in Dutch.

## Download

- **Releases:** signed APKs are under [Releases](https://github.com/Brumi-app/brumi/releases). A pushed version tag
  (`v0.3.1`) builds and publishes one; see [`docs/overdracht.md`](docs/overdracht.md) for the steps (Dutch).

Allow installing from unknown sources on your phone to install an APK.

**Android Auto in a real car** only accepts apps from a trusted installer (issue #28). Until Brumi is on Google
Play, install it with adb and the Play Store as installer of record; nothing is sent to Google:

```
scripts/installeer-voor-android-auto.sh            # latest release
scripts/installeer-voor-android-auto.sh my.apk     # a given APK
```

Update the same way: an update through the app or a browser makes Android Auto refuse Brumi again.

## Screenshots

<p align="center"><img src="docs/images/phone.png" alt="Home, search, route options, lane guidance, matrix signs and reporting"></p>

<p align="center"><img src="docs/images/classic.png" alt="Classic light, dark and night themes, arrival and a hazard with a reroute"></p>

### 42 themes

Every theme has its own colours, fonts, shapes and map style. Many also replace whole parts of the screen, such as
the instruction card, the vehicle, the buttons or the report pop-ups. Each theme has a day and a night version.

A **satellite** button puts aerial photos under any theme, with roads, names and the route on top. The photos are open government data: PDOK (Netherlands), Digitaal Vlaanderen and SPW (Belgium), geoportail.lu
(Luxembourg), Geobasis NRW and LGLN (Germany), and Sentinel-2 cloudless by EOX elsewhere.

<p align="center"><img src="docs/images/themes.png" alt="A selection of themes"></p>

<p align="center"><img src="docs/images/themes-night.png" alt="Themes at night"></p>

<p align="center"><img src="docs/images/landscape.png" alt="Landscape navigation"></p>

## Features

### Navigation
- **Search** addresses, places and categories (fuel, charging, parking, food), with home, work and recent
  destinations.
- **Route options:** alternative routes with travel time, distance and arrival time.
- **Turn-by-turn guidance** with voice instructions, the next turn after that, and an overview of upcoming steps.
- **Lane guidance** at junctions and motorway exits.
- **Matrix signs:** speed limits, arrows and lane closures from Dutch motorway signs, shown as they appear above
  the road.
- **Stops along the way:** add a stop for fuel, charging or a break without leaving navigation.
- **Free map:** browse the map, tap a place and navigate there.
- **Arrival:** a trip summary and parking nearby.

### Speed
- **Speed limits** from OpenStreetMap, including time-dependent and conditional limits.
- **Current speed**, with a warning when you go over the limit.
- **Average speed checks** (trajectcontrole) with your average speed over the section.

### Traffic and safety
- **Live traffic** from NDW open data: jams, incidents, roadworks and closures, refreshed every minute.
- **Rerouting** when a faster route appears, with a clear question before anything changes.
- **Speed cameras and hazards** reported by drivers. Reports can be confirmed ("still there") or dismissed ("gone").
- **Reporting** in two taps while driving: camera, police, jam, accident, hazard, roadworks, stopped vehicle, poor
  road surface, road closed or breakdown.
- **Germany:** speed cameras and police checks are never shown there and cannot be reported, as German law
  requires (StVO § 23 (1c)).

### Android Auto
- Full navigation on the car screen, in the same theme as the phone. This covers the home screen, route
  choice, the navigation display, menus, the theme picker and reporting.
- Day and night maps follow the car's light sensor.
- Questions about reports and reroute advice appear as car navigation alerts that disappear on their own.

### Themes
- **Classic:** light, dark and night, in the Brumi colours.
- **Games and play:** Pixel RPG, Retro Arcade, Pinball, Board game, Retro PC, Building blocks, Comic book, Candy, Clay.
- **Art and style:** Bauhaus, Memphis, Art Deco, Art Nouveau, Brutalism, Origami, Calligraphy, Tattoo, Graffiti,
  Film Noir.
- **Materials and mood:** Treasure map, Pencil sketch, Chalkboard, Sidewalk chalk, Embroidery, Denim, Scrapbook,
  Model railway, E-ink, Steampunk.
- **World and light:** Winter wonderland, Golden hour, Solarpunk, Mars rover, Cyberpunk.
- **Seasons and holidays:** Christmas, New Year's Eve, Spring, Summer, Autumn, Halloween.

### Privacy
- Your trips stay on your phone. The server never stores routes, positions or trip history.
- Reports are linked to a random per-install ID that is stored only as a hash and deleted a day after the report
  expires.
- Location is used only while the app is in use or navigating.

## How it works

| Part | Technology |
|---|---|
| App | Kotlin, Jetpack Compose, Hilt, Room, DataStore, Kotlin Flow |
| Car | Android for Cars App Library (navigation category); the themed UI is drawn on the map surface |
| Map | MapLibre Native with vector tiles (OpenFreeMap / OpenStreetMap) |
| Routing | [Valhalla](https://github.com/valhalla/valhalla), self-hosted |
| Search | [Photon](https://github.com/komoot/photon), self-hosted |
| Backend | Kotlin + Ktor, PostgreSQL with PostGIS (reports, live traffic, config) |
| Traffic | NDW open data (incidents, roadworks, matrix signs, loop detector speeds) |

### Theme engine

A theme is data, not code. Each theme in
[`core-theme/src/main/assets/brumi-themes`](core-theme/src/main/assets/brumi-themes) is a JSON package. It sets:
- design tokens: colours, fonts, shapes, borders, shadows and textures
- a map style
- icons
- slots: named UI components, such as the instruction banner, vehicle, map markers or the whole navigation HUD,
  that a theme can swap for its own version

Screen code never hard-codes a colour, shape, icon or font. A Gradle check (`checkThemeUsage`) enforces this.

Themes decide only how things look, never when they appear. Every theme must pass contrast checks (WCAG 4.5:1 for
text, 3:1 for graphics) by day and by night. Every theme is also rendered in screenshot tests on every pull request.

Most themes started as output of [`tools/gen_themes.py`](tools/gen_themes.py), from the design data in the prototype,
and were then refined by hand. Do not run the script over the existing packages: it would undo that work.

### Modules

```
app-phone        phone app (Compose UI, screens, view models)
app-car          Android Auto (car app service, screens, themed surface renderer)
core-model       shared models (places, routes, hazards, matrix signs)
core-theme       theme engine, theme packages, fonts and icons
core-map         MapLibre map, map styles and themed map decorations
core-navigation  navigation engine, voice guidance, route simulation
core-data        routing, search, history, speed limits, lanes, server client
server/          backend (Ktor): reports, traffic, config, admin
deploy/          Docker Compose setup for the server, Valhalla and Photon
```

## Building

Requirements: JDK 21 and the Android SDK (`compileSdk` 37, `minSdk` 26).

```sh
./gradlew :app-phone:installDebug          # install on a connected phone
./gradlew ktlintCheck lintDebug testDebugUnitTest checkThemeUsage verifyRoborazziDebug   # everything CI runs
./gradlew recordRoborazziDebug             # update the screenshot references
```

Configuration goes in `local.properties` or environment variables, never in the repository:

| Key | Purpose |
|---|---|
| `BRUMI_SERVER_URL` | Brumi server (reports, traffic, routing and search addresses) |
| `BRUMI_TILES_URL`, `BRUMI_GLYPHS_URL` | Map tiles and fonts (default: OpenFreeMap) |
| `BRUMI_PHOTON_URL`, `BRUMI_VALHALLA_URL` | Search and routing fallbacks before the server's config arrives |
| `BRUMI_KEYSTORE_PATH`, `BRUMI_KEYSTORE_PASSWORD`, `BRUMI_KEY_ALIAS`, `BRUMI_KEY_PASSWORD` | Release signing |

To test Android Auto, use the [Desktop Head Unit](https://developer.android.com/training/cars/testing/dhu). Turn
on developer mode in Android Auto and start the head unit server.

The server and its data services have their own instructions: [`server/README.md`](server/README.md) and
[`deploy/README.md`](deploy/README.md) (both in Dutch).

## Project documents

- [`docs/overdracht.md`](docs/overdracht.md) — handover: current state, open work, building, releasing, pitfalls (Dutch).
- [`CLAUDE.md`](CLAUDE.md) — rules and agreements for anyone working on the code (Dutch).
- [`docs/ontwikkelplan.md`](docs/ontwikkelplan.md) — development plan: scope, architecture, phases and log (Dutch).
- [`prototypes/telefoon.html`](prototypes/telefoon.html) and
  [`prototypes/android-auto.html`](prototypes/android-auto.html) — clickable prototypes, open them in a browser.
- [`ontwerpen/`](ontwerpen) — design per theme.

## Credits

- Map data © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors; tiles by
  [OpenFreeMap](https://openfreemap.org).
- Traffic data: [NDW](https://www.ndw.nu) open data.
- Fonts from [Google Fonts](https://fonts.google.com), under the SIL Open Font License or Apache License 2.0. The
  licence texts are in [`core-theme/src/main/assets/licenses/fonts`](core-theme/src/main/assets/licenses/fonts).
