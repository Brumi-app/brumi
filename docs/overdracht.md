# Overdracht

Startpunt voor wie het project overneemt. Stand: 24 december 2026, versie 0.3.1. Werk dit document bij als de stand of een werkwijze verandert.

**Leesvolgorde:** `CLAUDE.md` (regels en afspraken) → dit document → `docs/ontwikkelplan.md` (scope en logboek; het logboek onderaan vertelt waarom iets is zoals het is) → `deploy/README.md` en `server/README.md` als je aan de server werkt.

Deze repository is **openbaar**. Adressen, toegang en plaatsen van sleutels staan daarom niet hier, maar in `docs/overdracht-prive.md`. Dat bestand staat alleen op de computer van de opdrachtgever (Git negeert het). Vraag erom.

## Stand van zaken

- Uitgebracht: [v0.3.1](https://github.com/Brumi-app/brumi/releases). De app wordt als APK geïnstalleerd en staat niet in Google Play. Er is één vaste gebruiker en tester: de opdrachtgever, die er dagelijks mee rijdt.
- De fasen 0 t/m 9 zijn gebouwd voor zover dat zonder accounts van derden kan. Open vakjes in het plan zijn vooral publicatie, monitoring en testers.

### Open pull requests

Ze staan op elkaar; voeg ze samen van onder naar boven. Zet de volgende PR eerst op `main` (`gh pr edit <nr> --base main`) voordat je een onderliggende branch verwijdert.

| PR | Inhoud | Stand |
|---|---|---|
| #77 → `main` | Navigatiemelding bovenaan met knoppen, scherm feller bij een instructie | Controles groen, wacht op akkoord |
| #78 → #77 | Aankomsttijd op eigen tempo, meldingen alleen op de eigen rijbaan, "is weg" bij NDW-meldingen | Controles groen, wacht op akkoord; **het serverdeel is nog niet geplaatst** |
| #79 → #78 | Repository verhuisd, deze overdracht | Wacht op akkoord |

De opdrachtgever heeft voor deze drie nog geen toestemming gegeven om samen te voegen of uit te brengen. Volgende versie: 0.3.2.

### Wacht op de opdrachtgever

- **Tagregel:** de ruleset "Allow tags only by JerVoo" heeft na de verhuizing een lege bypass-lijst. Niemand kan nu een versietag maken, dus er kan geen release uit. De opdrachtgever moet de uitzondering herstellen of goedkeuren dat jij dat doet.
- **Serverupdate** voor PR #78.
- **Navigatiemelding op Android 17:** staat ze bovenaan en is de afstand in de statusbalk te zien? Zo niet, dan kan de paarse achtergrond terug. Die is weggehaald omdat Android een melding met eigen achtergrondkleur geen live-plek geeft.
- **Aankomsttijd:** of het eigen tempo op de weg klopt. In de simulatie is het niet te zien, want die volgt de planning.

### Nog niet getest

- PR #78 is alleen met automatische tests gecontroleerd: niet in de emulator, niet op de weg en niet tegen een draaiende server.
- Het installatiescript voor Android Auto (issue #28) is in een echte auto niet aantoonbaar bevestigd.

### Besloten, niet opnieuw voorstellen

- Reistijd corrigeren met vaste snelheden per tijdstip in steden of met gemeten snelheden boven 70 km/h: niet gewenst (24 december 2026). De aankomsttijd mag liever iets te ruim zijn dan te krap.
- Heel Europa (#9) en meerdere talen (#5): uitgesteld; op de huidige server is geen ruimte voor meer landen. #70 (routes op de telefoon) en #71 (servercapaciteit) onderzoeken dat.

## Hoe de code in elkaar zit

De modules staan in de README. De hoofdlijn van een rit:

1. `core-data` haalt routes op (`routing/Router.kt` voor Valhalla, `GraphHopperRouter.kt` voor bochtige wegen, `RoutePlanner.kt` voor de keuzes) en praat met de Brumi-server (`road/BrumiServer.kt`).
2. `app-phone/.../trip/NavigationSession.kt` houdt de ene lopende rit vast. Telefoon en Android Auto kijken naar dezelfde rit; `PhoneCarBridge.kt` verbindt de auto ermee.
3. `app-phone/.../ui/navigation/NavigationRun.kt` stuurt de rit: posities, herberekenen, meldingen, stem en vragen. Dit is het drukste bestand.
4. `core-navigation` bevat de logica zonder Android-schermen: `NavigationEngine.kt` (plek op de route, instructies, aankomsttijd), `DrivingPace.kt`, `RoadAhead.kt` (borden en meldingen vooruit), `VoiceGuide.kt`, `HazardAlerts.kt`.
5. `core-map` tekent: `BrumiMap.kt`, `MapStyle.kt` (kaartstijl uit het thema), `LaneLayers.kt` (rijstroken), `MapPainter.kt`.
6. `core-theme` laadt de themapakketten (`packages/ThemePackageLoader.kt`) en levert de slots (`slots/ThemeSlots.kt`). `app-car` tekent met dezelfde thema's op het autoscherm (`CarMapRenderer.kt`).

De server (`server/`) is een aparte Gradle-build. `traffic/` verwerkt NDW, `reports/` meldingen en flitsers, `limits/` de snelheidslimieten, `places/` laadpalen en tankstations; de routes staan in `Application.kt`.

Het plan noemt Ferrostar; dat is nooit ingebouwd. De navigatie is eigen code.

## Bouwen en controleren

Nodig: JDK 21 en de Android SDK. Voor de PostGIS-tests van de server ook Docker (anders worden ze overgeslagen).

```sh
./gradlew ktlintFormat
./gradlew recordRoborazziDebug      # alleen als het uiterlijk bedoeld verandert; bekijk de verschillen
./gradlew ktlintCheck lintDebug testDebugUnitTest checkThemeUsage verifyRoborazziDebug
./gradlew -p server test installDist
./gradlew --stop && ./gradlew -p server --stop
```

- De volledige controle duurt lokaal ongeveer 8 minuten. Draai er nooit twee tegelijk en wijzig intussen geen bestanden. Stop daarna de daemons: de computer van de opdrachtgever liep eerder vol.
- `local.properties` is nodig voor een eigen server en voor een ondertekende build; de sleutels staan in de README. Zonder dat bestand werkt de debug-build met openbare diensten, zonder meldingen en verkeer.
- `ksp.incremental=false` staat bewust uit: op Windows raakt de cache anders beschadigd.

### Emulator

De debug-build heet `app.brumi.debug` en staat naast de echte app. Een rit simuleren:

```sh
adb shell am start -a android.intent.action.VIEW -d 'geo:52.37,4.9' -p app.brumi.debug
```

Daarna "Route kiezen" en "Simuleer rit". Maak schermafbeeldingen alleen in de emulator, nooit van de telefoon van de opdrachtgever.

### Testbuild op de telefoon

Na elke wijziging wil de opdrachtgever een testbuild op de telefoon:

```sh
BRUMI_VERSION_CODE=<hoger dan geïnstalleerd> BRUMI_VERSION_NAME=0.3.2-test3 ./gradlew :app-phone:assembleRelease
adb install -r -i com.android.vending app-phone/build/outputs/apk/release/<apk>
```

- `-i com.android.vending` is nodig, anders weigert Android Auto de app (issue #28).
- Kijk eerst of er geen rit loopt: `adb shell dumpsys activity services app.brumi | grep NavigationService`. Installeren stopt de app.
- De laatst geïnstalleerde testversie heeft code 215; 216 is gebouwd en als bestand gegeven. De code van een release is het aantal commits (`git rev-list --count HEAD`) en moet hoger zijn dan de testversie op de telefoon. Controleer dat vóór een release.
- Alleen een APK met dezelfde ondertekeningssleutel kan over de bestaande app heen.

## Uitbrengen

Alleen als de opdrachtgever erom vraagt.

1. Zet een kop "Release x.y.z: …" in het logboek en in de PR-titel.
2. Wacht op groene controles en voeg samen met een merge-commit (`gh pr merge <nr> --merge`).
3. De CI-taak "tag" faalt door de tagregel; dat is bekend. Zet zelf een geannoteerde tag op de merge-commit en push die: `git tag -a vX.Y.Z -m "Brumi X.Y.Z" <commit> && git push origin vX.Y.Z`. Dat kan pas als de tagregel hersteld is (zie boven).
4. `release.yml` bouwt en publiceert de APK. Vervang daarna de tekst van de release (`gh release edit vX.Y.Z --notes-file …`) door korte regels in gewoon Nederlands, elk beginnend met `* `. **De app toont deze regels aan de gebruiker.**
5. Installeer de release op de telefoon.

De ondertekeningssleutel en het serveradres zitten in de GitHub-secrets (`BRUMI_KEYSTORE_BASE64`, `BRUMI_KEYSTORE_PASSWORD`, `BRUMI_KEY_ALIAS`, `BRUMI_KEY_PASSWORD`, `BRUMI_SERVER_URL`). Secrets zijn niet terug te lezen; het origineel ligt bij de opdrachtgever. Raakt die sleutel kwijt, dan is de app op bestaande telefoons niet meer bij te werken.

Bestaande versies zoeken updates op het oude adres `JerVoo/brumi`; GitHub stuurt dat door. Er mag daar dus geen nieuwe repository met die naam komen.

## Server

Installeren en bijwerken: `deploy/README.md`. **Vraag voor elke update vooraf toestemming.** De bestanden uit `deploy/` op de server waren op 24 december gelijk aan die in de repository. De servercode daar is van 23 december, zonder PR #78.

Valkuilen:

- Maak vóór een update een terugvalpunt: geef het huidige image een extra tag en hernoem de oude map `server/build/install/brumi-server` in plaats van haar te verwijderen.
- Kopieer bestanden uit `git archive`; vanaf Windows krijgen scripts anders verkeerde regeleinden.
- De beheer-API van Caddy staat uit, dus `caddy reload` werkt niet: gebruik `docker compose restart proxy`. Overschrijf de `Caddyfile` ter plekke; vervang het bestand niet, want het is los aangekoppeld.
- GraphHopper-instellingen horen bij één graaf. Na een wijziging in `config.yml` of `curvy.json` eerst `rebuild-curvy.sh` draaien (1,5 tot 2,5 uur).
- `valhalla/custom_files/traffic.tar` en `server-data/` moeten van gebruiker 10001 zijn.
- De limieten van Rijkswaterstaat opnieuw koppelen: server stoppen, `updatedAt` op 0 zetten in `server-data/official-limits.json`, server starten (ongeveer 8 minuten).
- Woensdagnacht om 02:00 ververst de server alle kaartgegevens; bochtige routes zijn dan tijdelijk weg.
- Er is geen monitoring en geen automatische back-up van de database (open taak in fase 8).

## Thema's

- Een thema is een JSON-pakket in `core-theme/src/main/assets/brumi-themes`, plus code voor slots die echt anders tekenen.
- **Draai `tools/gen_themes.py` niet over de bestaande pakketten.** Het maakte de eerste versies uit het prototype. Bijna alle pakketten zijn daarna met de hand bijgewerkt (onder andere geluid, iconen, leesbaarheid) en dat werk zou verloren gaan.
- `tools/app-icons.py` hoort wel na elke wijziging in een `appIcon`-blok te draaien. Verwijder nooit een icoon-alias die in een release zat: dan verdwijnt het app-icoon bij wie het gekozen heeft.
- Ontwerpreferentie: `prototypes/` en `ontwerpen/`.

## Eigenaardigheden

- **NDW-incidenten** hebben een rijrichting (`bearing`; 0 betekent onbekend). De andere rijbaan ligt op 9 tot 29 m, binnen de zoekbreedte van 40 m, dus zonder richting verschijnen meldingen van de overkant.
- **Geluid uit** betekent helemaal stil, ook voor matrixborden en de jingle.
- **Wegnummers:** toon het lokale nummer (A28), niet het E-nummer.
- `tools/route-bench/` vergelijkt route-instellingen van Valhalla op 16 ritten; gebruik het vóór je die instellingen wijzigt.
- Lokale branches met een eigen, oudere geschiedenis (ook `main` op de computer van de opdrachtgever) zijn overblijfselen van een herschreven geschiedenis. Werk vanaf `origin/main`. Er staat geen werk dat alleen lokaal bestaat.
