# Navigatie-app · ontwikkelplan Android

Dec 3, 2026 · @Jeroen

## Samenvatting

Versie 1 is een Android-navigatieapp voor telefoon en Android Auto, gebouwd op open kaartdata (OpenStreetMap), met live verkeer uit NDW-open data, snelheidslimieten, flitsers en meldingen van gebruikers. In v1 zitten alleen de drie klassieke thema's (licht, donker, nacht). De overige thema's volgen in de laatste fase. De thema-engine wordt vanaf dag één zo gebouwd dat een thema later niet alleen kleuren, maar ook vormen, iconen, het eigen voertuig, kaartdecoraties en hele schermonderdelen kan vervangen.

**Scope v1**

- Platform: Android-telefoon (staand en liggend) en Android Auto. Geen iOS, geen Android Automotive OS (in de auto ingebouwd).
- Regio: Nederland eerst. Daarna België, Luxemburg en Duitsland, allemaal binnen v1. Per land zijn eigen bronnen nodig voor verkeer en snelheden (fase 6 en 7), en in Duitsland gaat de flitserfunctie uit (zie juridisch).
- Functies: vrije kaart, zoeken en geschiedenis, routeplanning met routekeuze, turn-by-turn navigatie met gesproken instructies, rijstrookbegeleiding, snelheidslimieten en huidige snelheid, live verkeer (files, werkzaamheden, matrixborden), omleidingsadvies, meldingen (flitser, file, ongeluk, politie, gevaar, stilstaand voertuig, slecht wegdek en meer), tussenstops en een aankomstscherm.
- Buiten scope v1: openbaar vervoer, fiets- en looproutes, offline kaarten, accounts met profielen, stoplichtfases (iVRI/Talking Traffic is geen open data).

**Uitgangspunten voor de ontwikkelaar**

- De twee klikbare prototypes zijn de functionele en visuele referentie: [telefoon](https://claude.ai/artifact/6wTD5Edi48WqyeFCF9qcMG) en [Android Auto](https://claude.ai/artifact/9cw8fXV9xkTfRife9WRWXP). Alle thema-ontwerpen staan op het [ontwerpcanvas](https://claude.ai/artifact/FMg3JZ7952a5afZHScnXb6).
- Kotlin, Jetpack Compose voor de telefoon, Android for Cars App Library voor Android Auto.
- Open bronnen waar het kan, zodat er geen kosten per kaartweergave of route zijn en de kaart volledig zelf te stylen is (een voorwaarde voor de thema's).
- Elke fase levert een werkende, testbare build op. Een fase is pas klaar als de acceptatiecriteria gehaald zijn.

## Benodigdheden vooraf

Voor de start zijn een Google Play-ontwikkelaarsaccount, een server voor routering en zoeken, en een paar gratis accounts voor databronnen nodig. Bijna alle data is open en kosteloos; de vaste kosten zitten vooral in hosting.

### Accounts en toegang

| Wat | Waarvoor | Kosten | Nodig vanaf |
| --- | --- | --- | --- |
| [Google Play Console](https://support.google.com/googleplay/android-developer/answer/14151465) | Publiceren, testtracks, Android Auto-review | $25 eenmalig | Fase 0 |
| GitHub (of GitLab) | Code, issues, CI met GitHub Actions | Gratis voor een klein team | Fase 0 |
| Firebase | Crashrapportage (Crashlytics) en optioneel analytics | Gratis tier | Fase 1 |
| [Mapillary](https://www.mapillary.com/developer/api-documentation) | Verkeersborden (snelheidsborden) als aanvulling op limieten | Gratis, account met client token | Fase 6 |
| [NDW Open Data](https://docs.ndw.nu/en/) | Files, werkzaamheden, incidenten, matrixborden | Gratis, geen account voor de open feeds | Fase 7 |
| [RWS maximumsnelheden](https://data.overheid.nl/dataset/67549-maximum-snelhedenkaart---wegvakken--rws-) | Snelheidslimieten per wegvak in NL | Gratis download | Fase 6 |
| Server (bijv. Hetzner of een andere EU-host) | Valhalla (routes), Photon (zoeken), eigen backend, kaarttegels | Ongeveer €50–€120 per maand (schatting; Duitsland maakt routegraaf en zoekindex flink groter) | Fase 2 |
| Domeinnaam en e-mail | Privacyverklaring, supportadres, API-domein | Ongeveer €15 per jaar (schatting) | Fase 0 |

**Play Console: persoonlijk of organisatie.** Een nieuw persoonlijk account moet eerst een gesloten test draaien met minstens 12 testers die 14 dagen achter elkaar meedoen, voordat publicatie naar productie mag. Een organisatieaccount heeft die eis niet, maar vraagt een D-U-N-S-nummer en bedrijfsverificatie. Beslis dit in fase 0, want omzetten kan niet: je moet dan opnieuw registreren.

### Hardware en software

- Android Studio (laatste stabiele versie) en JDK 17 of hoger.
- Minimaal twee testtelefoons: één recent toestel en één middenklasse-toestel van een paar jaar oud (prestaties van de kaart).
- Android Auto testen: de Desktop Head Unit (DHU) uit de Android SDK voor dagelijks werk, plus minimaal één echte auto of los aftermarket-scherm met Android Auto voor rijtesten.
- Een tweede ontwikkelaarsaccount op de telefoon met Android Auto in ontwikkelaarsmodus (onbekende bronnen toestaan) om eigen builds in de auto te tonen.

### Juridisch en privacy

- **Privacy (AVG):** de app verwerkt locatiegegevens. Nodig: een privacyverklaring, het formulier Data safety in Play Console, minimale opslag van ritten op de server (geen herleidbare ritgeschiedenis) en een verwerkersovereenkomst met de hostingpartij.
- **Bronvermelding:** OpenStreetMap (ODbL) en Mapillary vragen naamsvermelding in de app. Laat vooraf toetsen of het combineren van eigen meldingen met OSM-data een afgeleide database onder de ODbL oplevert.
- **Flitsers:** in Nederland zijn flitsmeldingen in apps gangbaar (Flitsmeister, Waze). In Duitsland verbiedt § 23 lid 1c StVO bestuurders om tijdens het rijden een app met flitserwaarschuwingen te gebruiken, ook via de telefoon van een passagier (zie Bronnen). De app schakelt daarom in Duitsland flitsers en politiecontroles automatisch uit op basis van de locatie. Laat de regels voor België en Luxemburg vóór lancering toetsen.
- **Straatbeeld bij aankomst:** de voorwaarden van Google Maps Platform voor de EER verbieden Street View Static-beelden in combinatie met welke kaart dan ook ([bron](https://developers.google.com/maps/comms/eea/street-view-static)). Voor v1 daarom Mapillary-beelden of een neutrale illustratie gebruiken, of het aankomstbeeld laten vallen.
- **Aansprakelijkheid:** een disclaimer bij eerste start (“blijf zelf op verkeersborden letten”) en in de gebruiksvoorwaarden.

## Architectuur en techniekkeuzes

De app bestaat uit een gedeelde kern (kaart, navigatie, data, thema's) met twee schermlagen erbovenop: Compose voor de telefoon en de Car App Library voor Android Auto. De servers draaien zelf gehost op open software, zodat er geen kosten per gebruik zijn.

*Architectuur (diagram in het origineel):* telefoon-app (Compose) en Android Auto (Car App Library) → gedeelde kern (thema-engine, kaart/MapLibre, navigatie/Ferrostar, data-repositories) → via HTTPS eigen servers in de EU (Valhalla, Photon, backend + PostGIS, kaarttegels) ← import en updates uit open bronnen (OpenStreetMap, NDW, Rijkswaterstaat, Mapillary, plus bronnen voor BE/LU/DE).

De telefoon en Android Auto praten met dezelfde kern; alleen de schermlaag verschilt. De thema-engine is gemarkeerd omdat elke andere module erop leunt.

### Techniekkeuzes

| Onderdeel | Keuze | Waarom |
| --- | --- | --- |
| Taal en UI telefoon | Kotlin, Jetpack Compose, Material 3 als basis | Standaard voor nieuwe Android-apps; thema's via eigen tokens bovenop Material |
| Android Auto | [Android for Cars App Library](https://developer.android.com/jetpack/androidx/releases/car-app) 1.7 (stabiel) | Verplicht voor navigatie-apps in Android Auto; NavigationTemplate met eigen kaart |
| Kaartweergave | MapLibre Native Android | Open source, vector-tegels, stijl volledig per thema aan te passen; werkt ook op het Android Auto-oppervlak |
| Kaarttegels | Start: [OpenFreeMap](https://github.com/hyperknot/openfreemap) (geen sleutel, geen limiet). Later: eigen tegels (Planetiler naar PMTiles) op eigen opslag | Gratis starten, later onafhankelijk en met eigen lagen |
| Navigatie-engine | [Ferrostar](https://github.com/stadiamaps/ferrostar) (open source, Android-SDK, Valhalla-ondersteuning) | Toestandsmachine voor navigatie, snappen aan route, herberekenen, gesproken instructies |
| Routering | Valhalla, zelf gehost met OSM-extracten van Benelux en Duitsland | Rijstrookinformatie uit OSM (turn:lanes), verkeer mee te wegen, gratis |
| Zoeken (geocoding) | [Photon](https://github.com/komoot/photon), zelf gehost | Zoeken terwijl je typt, typfouten, voorkeur voor locatie in de buurt |
| Backend | Kotlin (Ktor) of TypeScript (Node), PostgreSQL met PostGIS, Redis | Meldingen, flitsers, verkeersdata samenvoegen en serveren aan de app |
| Opslag op toestel | Room (geschiedenis, favorieten), DataStore (instellingen) | Standaard Jetpack |
| Architectuur in de app | MVVM met Kotlin Flow, Hilt voor dependency injection, multi-module Gradle | Telefoon en Auto delen dezelfde viewmodels en datalaag |

### Modules

- `:app-phone`: schermen en navigatie op de telefoon (Compose).
- `:app-car`: `CarAppService`, sessies en schermen voor Android Auto.
- `:core-theme`: thema-engine, tokens, slots, themacatalogus (zie hieronder).
- `:core-map`: MapLibre-wrapper, kaartstijlen per thema, lagen voor route, meldingen, voertuig en decoraties.
- `:core-navigation`: Ferrostar-integratie, routestatus, instructies, rijstroken, stem.
- Repositories per bron (routing, zoeken, verkeer, meldingen, snelheden) staan in `:core-data`, elk in een eigen package. (De lege modules `:data-*` uit de eerste opzet zijn op 2026-12-18 verwijderd.)
- `:backend`: aparte repository of map met server, importjobs en deployscripts.

### Thema-engine: ontworpen voor vergaande aanpassingen

Een thema is meer dan een kleurenset. Uit de prototypes blijkt dat thema's ook de vorm van panelen (schuine hoeken, pixelranden), iconen, het eigen voertuig (slee, vuurpijl, pompoen), decoraties op de kaart, matrixborden en hele onderdelen zoals tooltips anders tekenen. Daarom geldt vanaf fase 1:

1. **Geen enkel scherm gebruikt hardgecodeerde kleuren, vormen of iconen.** Alles komt uit een `ThemeSpec` die via een CompositionLocal (telefoon) en een eigen provider (Auto) beschikbaar is.
2. **Een `ThemeSpec` heeft vier lagen:**
   1. *Tokens:* kleuren, typografie (eigen lettertypes), randdikte, hoekvorm (rond, recht, schuin afgesneden), schaduw of gloed, textuur.
   2. *Kaartstijl:* een MapLibre-stijl (JSON) per thema, altijd in een dag- én een nachtvariant. Android Auto verplicht een lichte of donkere kaart als het systeem daarom vraagt ([bron](https://developer.android.com/design/ui/cars/guides/app-types/navigation-apps?hl=en)).
   3. *Assets:* iconenset per meldingstype, voertuig (statisch of geanimeerd), snelheidsbord, matrixbordstijl, decoratielaag, geluiden.
   4. *Slots:* vervangbare tekenfuncties voor onderdelen, met een standaardversie. Voorbeelden: `ReportTooltip`, `SpeedSign`, `CurrentSpeed`, `InstructionCompact`, `InstructionBanner`, `LaneGuidance`, `MatrixBoard`, `EtaCard`, `RerouteAdvice`, `Toast`, `ActionButton`, `ReportTile`, `Vehicle`. Een thema mag elk slot overschrijven.
3. **Gedrag ligt niet in het thema.** Thema's bepalen hoe iets eruitziet, nooit wanneer het verschijnt. Wanneer een rijstrook- of omleidingsblok zichtbaar is, beslist de navigatielaag.
4. **Thema's zijn data waar het kan.** Tokens, kaartstijl en assets staan in een themapakket (map met JSON en vectorbestanden). Alleen slots die echt anders tekenen zijn code. Zo kunnen later thema's als los downloadpakket (Play Asset Delivery) worden toegevoegd.
5. **Testthema in fase 1.** Naast de drie klassieke thema's komt een intern testthema dat bewust extreem is (pixelvormen, ander voertuig, andere tooltips). Dat thema wordt niet uitgebracht, maar bewijst dat de slots werken voordat de rest van de app wordt gebouwd.
6. **Screenshottests per thema.** Elk scherm wordt automatisch in elk thema gerenderd (Paparazzi of Roborazzi), zodat een nieuw thema geen scherm ongemerkt breekt.

## Fasering

De bouw loopt in tien fasen (0 t/m 9), gevolgd door testen en publicatie en als laatste de overige thema's. Elke fase eindigt met een build die op een echte telefoon draait en een korte demo aan de opdrachtgever. Android Auto staat als aparte fase, maar de datalaag en viewmodels worden vanaf fase 1 zo opgezet dat Auto ze direct kan hergebruiken.

*Roadmap (grove schatting, in weken):*

| Fase | Start (wk) | Duur | Go/no-go |
| --- | --- | --- | --- |
| 0 Voorbereiding | 0 | 1 | |
| 1 Thema-engine | 1 | 3 | ja: thema-engine bewezen |
| 2 Kaart | 4 | 2 | |
| 3 Zoeken | 6 | 2 | |
| 4 Routes | 8 | 2 | |
| 5 Navigatie | 10 | 5 | ja: eerste volledige rit |
| 6 Snelheid | 15 | 3 | |
| 7 Live verkeer | 18 | 6 | |
| 8 Meldingen | 24 | 3 | |
| 9 Android Auto | 27 | 4 | ja: Auto klaar |
| Test en publicatie | 31 | 4 | ja: live in Play |

De overige thema's starten pas na de publicatie en staan daarom niet in deze tijdlijn. Fase 5 (navigatie) en 7 (live verkeer) zijn het grootst; daar zit ook het meeste risico.

### Fase 0 · Voorbereiding

Doel: alles staat klaar om te bouwen, zonder dat er later op accounts of toestemmingen gewacht hoeft te worden.

**Taken**

- [ ] Kiezen tussen persoonlijk en organisatieaccount voor Play Console en dat account registreren en verifiëren.
- [x] App-naam en package name vastleggen (bijv. `nl.<naam>.navigatie`); package name kan na publicatie niet meer wijzigen.
- [x] Repository aanmaken met branch-strategie (main + feature branches, pull requests met review).
- [x] CI opzetten: build, lint (ktlint/detekt), unit tests en screenshottests bij elke pull request; ondertekende release-build bij een tag.
- [ ] Upload-sleutel en Play App Signing instellen; sleutels in een kluis (bijv. 1Password of GitHub Secrets), nooit in de repository.
- [ ] Projectbord met de fasen uit dit document als epics.
- [ ] Server huren in de EU, domein registreren, DNS en TLS (Let's Encrypt) instellen.
- [ ] Firebase-project aanmaken (Crashlytics).
- [ ] Mapillary-account en client token aanvragen.
- [ ] Testgroep werven: minimaal 12 vaste testers met een Android-telefoon, van wie een paar met Android Auto in de auto (nodig voor de gesloten test bij een persoonlijk account).
- [ ] Juridische punten uit “Benodigdheden vooraf” uitzetten (privacyverklaring, ODbL-toets).

**Oplevering:** lege app die via CI gebouwd wordt en via de interne testtrack in Play Console op een telefoon te installeren is.

**Klaar als:** een pull request automatisch gebouwd en getest wordt, en een tag automatisch een ondertekende build in de interne testtrack zet.

### Fase 1 · Fundament en thema-engine

Doel: de skeletstructuur van de app en een thema-engine die elk later thema aankan, met de drie klassieke thema's als eerste invulling.

**Taken**

- [x] Multi-module Gradle-project opzetten volgens de moduleindeling hierboven; `minSdk` 26, `targetSdk` 36 (vereist voor nieuwe apps sinds 31 augustus 2026, [bron](https://developer.android.com/google/play/requirements/target-sdk?hl=en)).
- [x] Hilt, Room, DataStore, Kotlin Flow en navigatie tussen schermen (Compose Navigation) inrichten.
- [x] `ThemeSpec` uitwerken met de vier lagen (tokens, kaartstijl, assets, slots) en een `ThemeRegistry` die thema's per id levert.
- [x] Alle slots uit de lijst hierboven definiëren met een standaardimplementatie; schermen gebruiken alleen slots en tokens.
- [x] Vormensysteem bouwen dat naast ronde hoeken ook rechte, schuin afgesneden en getrapte (pixel) randen ondersteunt, plus rand, schaduw en gloed als tokens.
- [x] Klassiek licht, klassiek donker en klassiek nacht invullen volgens het ontwerpcanvas, inclusief iconenset voor alle meldingstypen (flitser, file, ongeluk, werk, politie, gevaar, traject, stilstaand voertuig, slecht wegdek, weg dicht, pech).
- [x] Intern testthema bouwen dat minimaal vier slots overschrijft (tooltip, voertuig, instructiekaart, knop) en een eigen textuur heeft.
- [x] Automatisch wisselen tussen dag en nacht (zonsopkomst/-ondergang of systeemmodus), handmatig te overschrijven.
- [x] Instellingenscherm met themakeuze en kleine voorbeeldweergave per thema, zoals in het prototype.
- [x] Screenshottests: elk scherm in elk thema, in staand en liggend formaat.
- [x] Toestemmingenflow voor locatie (precies, tijdens gebruik) en meldingen, met uitleg waarom.

**Oplevering:** app met lege schermen (startscherm, navigatiescherm, menu) die in elk thema correct worden opgebouwd, inclusief het testthema.

**Klaar als:** het testthema zonder aanpassing aan schermcode werkt, de screenshottests in CI draaien, en een codereview bevestigt dat er geen hardgecodeerde kleuren of vormen in schermcode zitten.

### Fase 2 · Kaart en vrije kaart

Doel: het startscherm uit het prototype werkt: een vrij te bedienen kaart in het gekozen thema, zonder meebewegen en zonder waarschuwingen.

**Taken**

- [x] MapLibre Native integreren in `:core-map` met één `MapController` die zowel een Compose-weergave (telefoon) als een `Surface` (Android Auto, fase 9) kan bedienen.
- [x] Kaartstijl per thema maken (dag en nacht) op basis van het OpenMapTiles-schema: snelweg, hoofdweg en overige wegen duidelijk onderscheiden, zoals op het canvas.
- [x] Tegelbron instelbaar maken (eerst OpenFreeMap, later eigen PMTiles) zonder appwijziging, via een configuratie-endpoint.
- [x] Eigen locatie tonen met het themavoertuig uit het slot `Vehicle`, inclusief richting (bearing).
- [x] Gebaren: slepen, knijpen, draaien, kantelen; knoppen voor in- en uitzoomen en terug naar eigen locatie.
- [x] Startscherm opbouwen: zoekbalk, snelkeuzes (Thuis, Werk, Tanken, Laden, Parkeren), recente bestemmingen, knoppen rechts (menu, verkeer aan/uit, zoom, locatie).
- [x] Lang drukken op de kaart plaatst een speld met kaartje “Gekozen locatie” en de knoppen Wissen en Route.
- [x] Verkeerslaag aan/uit (vult zich in fase 7).
- [x] Bronvermelding OpenStreetMap op de kaart.
- [ ] Prestatiebudget vastleggen: kaart moet op het middenklassetoestel vloeiend (rond 60 fps) bewegen.

**Oplevering:** startscherm met werkende kaart in alle klassieke thema's en het testthema.

**Klaar als:** de kaart in licht, donker en nacht overeenkomt met het canvas, themawissel zonder herstart werkt, en geheugen en framerate binnen het budget blijven.

### Fase 3 · Zoeken, plaatsen en geschiedenis

Doel: een bestemming vinden gaat snel, met typen op de telefoon en met spraak in de auto.

**Taken**

- [x] Photon op de server installeren met een index voor Nederland, België, Luxemburg en Duitsland (meertalig: Nederlands, Frans, Duits), met dagelijkse of wekelijkse update uit OSM.
- [x] Zoekscherm “Waarheen?”: zoeken terwijl je typt, resultaten gesorteerd op afstand tot de eigen locatie, afstand per resultaat.
- [x] Categorieën: tanken, laden, parkeren (P+R), met resultaten langs de route zodra er genavigeerd wordt (nodig voor tussenstops in fase 5).
- [x] Thuis en Werk instellen en wijzigen.
- [x] Geschiedenis lokaal opslaan in Room (bestemming, tijdstip, afstand), tonen op het startscherm (laatste twee) en als volledige lijst met “wissen”.
- [x] Spraakinvoer via de Android-spraakherkenning, met dezelfde zoeklogica.
- [x] Omgekeerd geocoderen voor een gekozen punt op de kaart (“Stationsweg 12”).
- [x] Gedeelde links en intents ontvangen (`geo:` en Google Maps-links), zodat andere apps een adres naar deze app kunnen sturen.

**Oplevering:** zoeken, snelkeuzes en geschiedenis werken van startscherm tot gekozen bestemming.

**Klaar als:** 20 vooraf vastgelegde testadressen (stad, dorp, straat met huisnummer, bedrijf, tankstation) in de top 3 verschijnen en de eerste resultaten binnen 300 ms na een toetsaanslag zichtbaar zijn op 4G.

### Fase 4 · Routeplanning en routekeuze

Doel: van bestemming naar gekozen route, met een vergelijking van de opties zoals in het scherm “Naar Werk” van het prototype.

**Taken**

- [x] Valhalla op de server installeren met OSM-extracten van Nederland, België, Luxemburg en Duitsland (Geofabrik), automatische herbouw van de routegraaf minstens wekelijks.
- [x] Routes opvragen met alternatieven (minimaal 3): snelste, zonder snelweg, zuinigste. Per route: reistijd, afstand, aantal flitsers en werkvakken op de route (vult zich in fase 7 en 8).
- [x] Routekeuzescherm: kaart met alle routes in themakleuren, lijst met de opties, knop “Start navigatie”.
- [x] Routevoorkeuren in instellingen: tol vermijden, snelweg vermijden, veerboten vermijden.
- [x] Route-overzicht tijdens navigatie (tik op de reistijd): hele route op de kaart, resterende tijd en afstand, aankomsttijd.
- [x] Tussenstop toevoegen: zoeken of categorie (tanken, laden, parkeren) langs de route; route opnieuw berekenen met de stop; stop verwijderen.
- [x] Fallback als de eigen server niet bereikbaar is: duidelijke melding, opnieuw proberen. Optioneel een betaalde Valhalla-provider als reserve.

**Oplevering:** van zoekresultaat via routekeuze naar een route-object dat fase 5 kan navigeren.

**Klaar als:** 30 testritten (20 in Nederland, 10 in België en Duitsland, inclusief grensovergangen) een route opleveren die een ervaren bestuurder logisch vindt, en een route binnen 2 seconden berekend is.

### Fase 5 · Navigatie

Doel: de kern van de app. Turn-by-turn navigatie met de schermindeling uit het telefoonprototype, gesproken instructies, rijstrookbegeleiding en een aankomstscherm.

**Taken: navigatie-engine**

- [ ] Ferrostar integreren met de Valhalla-routes uit fase 4; locatie via de Fused Location Provider, met een foreground service zodat navigatie doorloopt als het scherm uit is.
- [x] Snappen aan de route, afwijking detecteren en automatisch herberekenen (met korte melding onderin).
- [x] Gesproken instructies via Android Text-to-Speech in het Nederlands; volume en dempen via de knop Geluid; audiofocus netjes afhandelen (muziek zachter tijdens een instructie).
- [x] Simulatiemodus voor ontwikkelaars: een route afspelen met instelbare snelheid, plus het afspelen van opgenomen GPS-sporen (nodig voor tests en voor de Android Auto-review).

**Taken: scherm (volgens prototype)**

- [x] Kaart volgt de auto in rijrichting, met een ruim overzicht op de snelweg en automatisch inzoomen op de rijstroken alleen vlak voor een afslag.
- [x] Kaart en eigen voertuig schuiven omhoog als onderaan een groter blok verschijnt (grote instructie, rijstroken, omleidingsadvies), zodat de auto altijd zichtbaar blijft.
- [x] Ingeklapte instructie linksonder naast snelheid; grote instructie boven de reistijd als er een actie nodig is (afslag, afrit). Tikken op de compacte instructie klapt hem uit.
- [x] Rijstrookbegeleiding uit de `turn:lanes`-gegevens van Valhalla: alleen tonen als er een actie nodig is. Telefoon: naast de snelheid. Auto (fase 9): eigen blok onderin het midden.
- [x] Reistijdkaart: resterende minuten, afstand, aankomsttijd; tik opent het route-overzicht.
- [x] Knoppen rechts: Melden, Tussenstop, Geluid, Menu. Stoppen zit in het menu.
- [x] Korte meldingen (toasts) klein en onderin, zoals “Route naar Werk gestart”.
- [x] Aankomstscherm: adres, aankomsttijd, afstand, rijtijd, aantal meldingen onderweg, parkeersuggestie in de buurt, beoordeling met sterren, knoppen Klaar en Waarheen nu? Beeld bovenaan volgens het besluit over straatbeelden (zie juridisch).
- [x] Navigatie stoppen en hervatten.

**Oplevering:** volledige rit van start tot aankomst op de telefoon, inclusief tussenstop en herberekenen.

**Klaar als:** 10 echte ritten (snelweg, provinciale weg, stad, rotondes, turborotonde) zonder gemiste instructie verlopen, de instructies op tijd worden uitgesproken (circa 2 km, 500 m en bij de afslag op de snelweg) en het accugebruik binnen 10% per uur blijft bij scherm aan.

### Fase 6 · Snelheid en snelheidslimieten

Doel: de bestuurder ziet altijd de geldende limiet en de eigen snelheid, en ziet een komende snelheidsverandering op de kaart.

**Bronnen, in volgorde van voorrang**

1. Dynamische limiet van een matrixbord boven de rijstrook (NDW, fase 7).
2. [RWS maximumsnelhedenkaart](https://data.overheid.nl/dataset/67549-maximum-snelhedenkaart---wegvakken--rws-) op het Nationaal Wegenbestand (CC-0, maandelijkse mutaties, inclusief tijdvensters zoals 100 overdag en 130 's avonds). Alleen Nederland; in België, Luxemburg en Duitsland leunt de limiet op OSM en Mapillary, met extra steekproeven daar.
3. `maxspeed` uit OpenStreetMap.
4. Mapillary-verkeersborden als controle en aanvulling waar 2 en 3 ontbreken of elkaar tegenspreken.

**Taken**

- [x] Importjob op de server: RWS-limieten koppelen aan de OSM-wegen die Valhalla gebruikt (map matching van NWB-wegvakken op OSM), maandelijks verversen.
- [x] Limieten meesturen met de route (per segment), zodat de app ook zonder netwerk de limiet onderweg kent.
- [x] Huidige snelheid uit GPS tonen (`CurrentSpeed`-slot), rood of themawaarschuwing bij meer dan 2 km/u boven de limiet; optioneel geluidssignaal.
- [x] Komende limietwijziging als klein bord op de kaart, op de plek waar de wijziging ingaat, zonder tekst erbij.
- [x] Tijdsafhankelijke limieten correct toepassen op basis van de huidige tijd.
- [x] Instelling: snelheidsmarge en waarschuwingsgeluid aan/uit.

**Oplevering:** limiet en snelheid in beeld tijdens navigatie en tijdens vrij rijden.

**Klaar als:** op 100 steekproefpunten (snelweg, N-weg, 30-zone, bebouwde kom) de getoonde limiet overeenkomt met het bord ter plaatse, met een doel van minimaal 95% correct.

### Fase 7 · Live verkeer, matrixborden en omleidingsadvies

Doel: files, werkzaamheden, incidenten en matrixborden staan op de kaart en op de route, en de app stelt een snellere route voor als de file te lang wordt.

**Bronnen (NDW, open data)**

- *Matrixsignaalinformatie:* de stand van alle matrixborden, elke minuut ververst, plus een maandelijks bestand met de coördinaten van de borden ([bron](https://docs.ndw.nu/en/faq/beeldstanden/)).
- *DATEX II v3-feeds:* actueel beeld, veiligheidsgerelateerde berichten (SRTI) en de planningsfeed voor werkzaamheden en evenementen. Sommige feeds, zoals rijstrooksignalering, zijn niet voor iedereen beschikbaar ([bron](https://docs.ndw.nu/en/handleidingen/NCIS/WebportaalD2v3/)).
- *Actuele snelheden en reistijden* van meetlussen op het hoofdwegennet, om files zelf te detecteren.
- Eigen bron vanaf fase 8: anonieme, geaggregeerde snelheden van gebruikers en meldingen.

**Bronnen buiten Nederland**

- *België:* de DATEX II-feed van het [Verkeerscentrum Vlaanderen](https://www.vlaanderen.be/datavindplaats/catalogus/datex2-feed-verkeerscentrum-vlaanderen-full-version) met verkeersdrukte, incidenten, werkzaamheden en evenementen op de Vlaamse snelwegen. Wallonië en Brussel: bron nog uitzoeken.
- *Duitsland:* de open [Autobahn-API](https://freepublicapis.com/autobahn-api-de) (werkzaamheden, afsluitingen, waarschuwingen; geen sleutel nodig) en DATEX II-feeds via de [Mobilithek](https://bayerninfo.de/en/about-bayerninfo-1/data-offer/private-transport-data), het nationale toegangspunt, waaronder standen van verkeerssignalering (dynamische limieten, omleidingsadviezen) die elke minuut worden bijgewerkt.
- *Luxemburg:* bron nog uitzoeken.
- *Overal:* eigen anonieme snelheden van gebruikers vullen de gaten.

**Taken: server**

- [x] Importservice die de NDW-feeds ophaalt (elke minuut voor matrixborden en actueel beeld), DATEX II parseert en de locaties koppelt aan de OSM-wegen.
- [x] Filedetectie: segmenten met snelheid ver onder de vrije snelheid markeren als druk of file, met lengte en vertraging.
- [ ] Verkeersdata serveren als compacte vector-tegels (voor de kaartlaag) en als lijst langs een route (voor waarschuwingen en vertraging).
- [x] Verkeer meewegen in Valhalla (live snelheden) zodat reistijden en alternatieven kloppen.

**Taken: app**

- [x] Verkeerslaag op de kaart: druk en file in themakleuren, ook op het startscherm als de verkeersknop aan staat.
- [x] Waarschuwingen bovenaan over de volle breedte, met thema-icoon en korte tekst (werkvak, schoolzone, file).
- [x] Matrixborden: bovenaan als digitale LED-weergave (rood kruis, pijlen, limieten) met advies eronder, en op de kaart op de plek van de portaal boven de weg.
- [x] Tooltips op de kaart voor naderende situaties (slot `ReportTooltip`), met lijntje naar het punt op de weg.
- [x] Omleidingsadvies: als een alternatief minstens een instelbare drempel sneller is (bijv. 4 minuten), vervangt het advies de reistijdkaart op de telefoon (onderin het midden op Android Auto) met Blijven of Kies route; zonder reactie verdwijnt het na een time-out.
- [x] Trajectcontrole: balk met gemiddelde snelheid, maximum en resterende afstand zolang je in het traject rijdt.
- [x] Vertraging meerekenen in de aankomsttijd en die tijdens de rit bijwerken.

**Oplevering:** live verkeer op kaart en route, matrixborden, trajectcontrole en omleidingsadvies.

**Klaar als:** een vergelijking op 10 drukke spitsmomenten met NDW-verkeersinformatie of de ANWB laat zien dat de getoonde files binnen 2 minuten na de bron verschijnen, en matrixbordstanden overeenkomen met wat er boven de weg staat.

### Fase 8 · Meldingen, flitsers en backend

Doel: gebruikers kunnen tijdens het rijden met één tik iets melden, en iedereen ziet die meldingen en de vaste flitsers op de kaart.

**Bronnen voor flitsers**

- Vaste flitspalen en trajectcontroles: OpenStreetMap (`highway=speed_camera`, `enforcement=average_speed`) als startset, aangevuld en gecontroleerd door gebruikers. Het OM breidt het aantal handhaaflocaties uit van ongeveer 650 naar minstens 1.450 ([bron](https://www.om.nl/actueel/nieuws/2026/05/20/veel-meer-flitspalen-geautomatiseerde-handhaving-verdubbelt)), dus de dataset vraagt actief onderhoud.
- Mobiele flitsers en politiecontroles: alleen via meldingen van gebruikers.

**Taken: backend**

- [x] Datamodel in PostGIS: melding (type, subtype, locatie, rijrichting, tijd, bevestigingen, verlopen), flitspaal (type, richting, limiet, bron).
- [x] API: meldingen in een gebied of langs een route opvragen; melding plaatsen; bevestigen (“staat er nog”) of ontkrachten (“niet meer gezien”); intrekken binnen een korte tijd.
- [x] Levensduur per type (bijv. mobiele flitser 2 uur, pech 1 uur, werkvak tot einddatum) en automatisch verlopen; vaker bevestigd betekent langer zichtbaar.
- [x] Misbruikbescherming: anonieme apparaat-id met rate limiting, betrouwbaarheidsscore per apparaat, geen accounts nodig in v1.
- [x] Realtime bijwerken naar de app (server-sent events of polling elke 30–60 seconden tijdens navigatie).
- [x] Beheerpagina (eenvoudig) om meldingen en flitspalen te bekijken en te corrigeren.
- [ ] Monitoring en logging (bijv. Grafana en Prometheus of Uptime Kuma) voor alle services; dagelijkse back-up van de database.

**Taken: app**

- [x] Meldscherm met grote gekleurde tegels in de iconen van het thema, één tik is genoeg: flitser, file, politie, ongeluk, gevaar, werk, stilstaand voertuig, slecht wegdek, weg dicht, pech.
- [x] Na de tik direct verzonden; daarna optioneel een subtype kiezen (bijv. flitser: mobiel, vast, trajectcontrole) met aftelbalk; scherm sluit vanzelf na 6 seconden, of na 10 seconden zonder interactie.
- [x] Melding ongedaan maken via de korte melding onderin.
- [x] Waarschuwingen tijdens de rit: tooltip op de kaart, bovenbalk bij nadering, geluid volgens instelling. In Duitsland worden flitsers en politiecontroles niet getoond en kunnen ze niet gemeld worden (landbepaling op de GPS-positie, ook direct na een grensovergang).
- [x] Vragen aan de bestuurder bij een melding op de route (“Staat de flitser er nog?”) met twee grote knoppen, alleen als het veilig kan (niet vlak voor een afslag).
- [x] Aantal meldingen onderweg tonen op het aankomstscherm.

**Oplevering:** werkende meldingenketen van tik tot zichtbaar bij andere gebruikers.

**Klaar als:** een melding op toestel A binnen 60 seconden zichtbaar is op toestel B in de buurt, en een melding zonder bevestiging na de ingestelde tijd verdwijnt.

### Fase 9 · Android Auto

Doel: dezelfde rit en functies op het autoscherm, volgens het Android Auto-prototype, binnen de regels van Google (zie de volgende sectie).

**Taken**

- [x] `CarAppService` met categorie `androidx.car.app.category.NAVIGATION` en de permissie `androidx.car.app.NAVIGATION_TEMPLATES` in het manifest ([bron](https://developer.android.com/training/cars/apps/navigation?hl=en)).
- [x] Kaart tekenen op het `Surface` via de `MapController` uit fase 2, met dezelfde themastijl; dag- of nachtkaart volgen als de auto daarom vraagt.
- [x] Startscherm: `MapWithContentTemplate` (of `PlaceListNavigationTemplate`) met snelkeuzes en recente bestemmingen; kaart verschuiven en zoomen via de kaartknoppen van het systeem.
- [x] Zoeken met spraak (`SearchTemplate` met spraakinvoer); toetsenbord alleen als de auto stilstaat.
- [x] Routekeuze: `RoutePreviewNavigationTemplate` met de alternatieven uit fase 4.
- [x] Navigatie: `NavigationTemplate` met routingkaart (manoeuvre, afstand, rijstrookpijlen), reistijdschatting en actiestrook (Melden, Tussenstop, Geluid, Menu). Trip-informatie doorgeven aan `NavigationManager` zodat instructies ook in het instrumentenpaneel en als melding buiten de app verschijnen.
- [x] Op het kaartoppervlak, in de themastijl: eigen voertuig, route, verkeer, meldingstooltips, snelheidsborden, matrixborden op de portaal, en waar toegestaan de huidige snelheid en limiet.
- [x] Meldingen: een `GridTemplate` met de tien meldtypes als grote tegels; na een tik terug naar navigatie met een korte bevestiging.
- [x] Waarschuwingen en omleidingsadvies via navigatie-alerts (`Alert`) met de knoppen Blijven en Kies route en een time-out.
- [x] Aankomst: melding van aankomst en een korte samenvatting; beoordelen alleen op de telefoon.
- [x] Telefoon en auto delen één navigatiesessie: starten op de telefoon en daarna de auto aansluiten (of andersom) laat de rit doorlopen.
- [x] Navigatie-intents afhandelen (adres of coördinaten vanuit andere apps of de Google Assistent).
- [ ] Testen met de Desktop Head Unit en in minstens twee echte auto's met verschillende schermformaten.

**Oplevering:** volledige rit op Android Auto van spraakopdracht tot aankomst.

**Klaar als:** de app aan alle Car App Quality-eisen voor navigatie voldoet (eigen checklist vóór indienen) en een interne testrit van een uur zonder crash of storende vertraging verloopt.

## Android Auto: regels en grenzen voor thema's

Op Android Auto tekent de app alleen de kaart zelf; kaarten, knoppen en lijsten tekent het systeem. Het prototype laat zien hoe alles eruitziet als het hele scherm meegaat met het thema. In de echte app gaat de kaartlaag volledig mee, maar de systeemonderdelen maar beperkt.

**Wat Google eist (selectie)**

- Op het kaartoppervlak mag alleen kaartinhoud en informatie die met rijden te maken heeft staan.
- Alles wat op de kaart staat (zoals snelheidsinformatie) moet aan de contrasteisen voldoen.
- De app moet een lichte of donkere kaart tonen als het systeem daarom vraagt. Elk thema heeft daarom een dag- en nachtvariant nodig.
- Tekst op de kaart bij voorkeur 24 dp of groter en iconen minimaal 36 × 36 dp.
- Tijdens navigatie buiten het navigatiescherm moeten turn-by-turn-meldingen getoond worden; navigatie-alerts mogen gebruikt worden voor bijvoorbeeld verkeer verderop.
- Taken mogen maximaal 5 stappen lang zijn ([bron](https://developers.google.com/cars/design/create-apps/ux-requirements/templated-apps)).

Bronnen: [eisen voor navigatie-apps](https://developer.android.com/design/ui/cars/guides/app-types/navigation-apps?hl=en), [Car app quality](https://developer.android.com/distribute/essentials/quality/auto).

**Van prototype naar Android Auto**

| Onderdeel in het prototype | In de echte app | Themastijl mogelijk |
| --- | --- | --- |
| Kaart, wegen, route, verkeer | Eigen tekening op het oppervlak | Volledig |
| Eigen voertuig (incl. slee, vuurpijl, pompoen) | Eigen tekening op het oppervlak | Volledig |
| Tooltips van meldingen, snelheidsborden op de kaart | Eigen tekening op het oppervlak | Volledig, binnen contrast- en maateisen |
| Matrixborden op de portaal | Eigen tekening op het oppervlak | Volledig |
| Maximumsnelheid en huidige snelheid linksonder | Eigen tekening op het oppervlak, vrij van de systeemkaarten; vooraf laten toetsen in de review | Grotendeels |
| Instructie (compact en groot) | Routingkaart van het systeem | Beperkt: eigen manoeuvre-iconen, systeemopmaak |
| Rijstrookpijlen | Onderdeel van de routingkaart | Beperkt: eigen pijlafbeeldingen |
| Reistijd en aankomst | Reistijdkaart van het systeem | Nauwelijks |
| Knoppen rechts | Actiestrook en kaartknoppen van het systeem | Alleen eigen iconen |
| Waarschuwingen bovenaan, omleidingsadvies | Navigatie-alert van het systeem | Beperkt: eigen icoon en tekst |
| Meldscherm met tegels | Grid-template | Beperkt: eigen iconen per tegel |
| Korte meldingen onderin | Systeemmelding (toast) | Nee |
| Systeembalk links | Android Auto zelf | Nee |

**Gevolgen voor de bouw**

- Elke themakleur die op de kaart in de auto komt, wordt automatisch getoetst op contrast (unit test per thema, dag en nacht).
- Iconen voor manoeuvres, rijstroken, meldingen en actieknoppen zitten in het themapakket, zodat ze ook in de systeemonderdelen in themastijl verschijnen.
- Tijdens de review controleert Google de app in de auto. Als de navigatie-app niet in de Verenigde Staten beschikbaar is, moet de app een nep-GPS-app toestaan zodat de reviewer kan testen ([bron](https://developer.android.com/training/cars/distribute?authuser=0)). De simulatiemodus uit fase 5 helpt hierbij.

## Testen, beta en publicatie

Na fase 9 volgt een testperiode met echte bestuurders, daarna de publicatie in Google Play met Android Auto-ondersteuning.

**Doorlopend tijdens alle fasen**

- Unit tests voor logica (limieten kiezen, meldingen laten verlopen, omleidingsdrempel), screenshottests per thema, en instrumentatietests voor de belangrijkste flows (zoeken → route → navigatie → aankomst).
- Opgenomen GPS-sporen van echte ritten als vaste testset; elke release speelt ze af in de simulatiemodus.
- Crashrapporten via Crashlytics; doel: minimaal 99,5% van de sessies zonder crash.

**Testfase vóór publicatie**

- [ ] Interne test (ontwikkelaar en opdrachtgever) via de interne testtrack.
- [ ] Gesloten test met minimaal 12 testers, 14 dagen achter elkaar ingeschreven. Bij een nieuw persoonlijk account is dit verplicht vóór productietoegang; houd testers actief met een korte opdracht per week.
- [ ] Android Auto als vormfactor toevoegen in Play Console (Geavanceerde instellingen, Vormfactoren) en een build met Android Auto-ondersteuning in een testtrack zetten ([bron](https://developer.android.com/training/cars/distribute)). De Auto-review is niet blokkerend bij gesloten testen, wel bij open testen en productie.
- [ ] Store-vermelding: naam, beschrijving, screenshots van telefoon én Android Auto, feature graphic, privacyverklaring, contentrating, Data safety-formulier, uitleg over locatie op de achtergrond (foreground service tijdens navigatie).
- [ ] Productietoegang aanvragen en vragen over het testen beantwoorden.
- [ ] Gefaseerde uitrol (bijv. 10%, 50%, 100%) met monitoring op crashes en serverbelasting.

**Na publicatie**

- Jaarlijkse update van `targetSdk`: Google eist dat nieuwe apps en updates een API-niveau van hoogstens een jaar oud targeten.
- Maandelijks: OSM-, Photon- en Valhalla-data verversen (of vaker), RWS-limieten bijwerken, flitspalenlijst nalopen.
- Car App Library bijwerken bij nieuwe stabiele versies (beveiligingsfixes).

## Laatste fase: overige thema's

Als de app met de klassieke thema's stabiel in Google Play staat, komen de overige thema's erbij in vier batches, van weinig naar veel maatwerk. Door de thema-engine uit fase 1 is dit vooral ontwerp- en assetwerk; schermcode hoort niet te veranderen.

**Batches**

1. *Alleen tokens, kaartstijl en iconen:* E-ink, Film noir, Golden hour, Denim, Bauhaus, Brutalisme, Art deco, Art nouveau, Kalligrafie, Solarpunk, Winterwonderland, Lente, Zomer, Herfst.
2. *Textuur en eigen vormen:* Krijtbord, Stoepkrijt, Potloodschets, Borduurgaren, Origami, Klei, Scrapbook, Tattoo, Graffiti, Memphis, Snoep, Schatkaart, Marsrover.
3. *Eigen slots (andere tooltips, panelen, borden):* Cyberpunk (schuine hoeken, tooltips in de kleur van de melding), Stripboek, Steampunk, Pinball, Modelspoorbaan, Bouwsteentjes, Bordspel.
4. *Eigen voertuig, decoraties en animaties:* Retro arcade, Pixel-RPG, Kerst (arreslee, decoraties), Oud en nieuw (vuurpijl, vuurwerk), Halloween (pompoen, spookjes en vleermuizen).

**Werkwijze per thema**

- [ ] Ontwerp vanaf het canvas uitwerken tot een compleet themapakket: tokens, kaartstijl dag én nacht, iconenset, voertuig, eventuele decoraties en slots.
- [ ] Contrast-test op de kaart (Android Auto-eis) in dag en nacht.
- [ ] Screenshottests van alle schermen; visuele review met het prototype ernaast.
- [ ] Rit in de simulatiemodus, en voor batch 3 en 4 een echte rit, om leesbaarheid tijdens het rijden te controleren.
- [ ] Prestatiecheck op het middenklassetoestel (texturen en animaties mogen de kaart niet laten haperen).

**Uitlevering**

- Thema's als downloadbaar pakket (Play Asset Delivery of eigen download), zodat de app klein blijft en nieuwe thema's zonder app-update kunnen verschijnen; alleen thema's met nieuwe slots vragen een app-update.
- Seizoensthema's kunnen automatisch voorgesteld worden in de juiste periode (bijv. Kerst in december), altijd met een knop om terug te gaan.
- Optioneel later: sommige thema's als betaalde extra (in-app aankoop via Google Play Billing). Dat vraagt een betaalprofiel in Play Console.

## Risico's, open beslissingen en planning

### Planning (grove schatting)

Uitgaande van één ervaren Android-ontwikkelaar voltijds plus een backend-ontwikkelaar voor ongeveer de helft van de tijd, kost v1 met de klassieke thema's ongeveer 35 weken, ruwweg 8 tot 9 maanden. Daarvan komen ongeveer 3 weken door België, Luxemburg en Duitsland, vooral in fase 6 en 7 (extra bronnen per land). De roadmap bovenaan de fasering toont de verdeling. Een tweede Android-ontwikkelaar kan fase 6 t/m 9 deels parallel doen en de doorlooptijd met ongeveer een kwart verkorten. Laat de ontwikkelaar deze schatting na fase 1 herzien.

### Risico's

| Risico | Gevolg | Maatregel |
| --- | --- | --- |
| Android Auto-review keurt themaonderdelen op het kaartoppervlak af | Vertraging bij publicatie, ontwerp aanpassen | Vroeg (al in fase 9) een build in de gesloten testtrack zetten; snelheid en limiet desnoods alleen in de systeemkaart |
| Rijstrookdata in OSM onvolledig | Geen rijstrookpijlen op sommige afritten | Alleen tonen bij volledige data; ontbrekende plekken in OSM laten aanvullen |
| NDW-feeds veranderen of zijn niet open | Verkeer valt (deels) weg | Importservice los en goed gemonitord; contact opnemen met NDW over een Data & Services-overeenkomst |
| Gratis tegeldienst stopt of wordt traag | Geen kaart | Tegelbron configureerbaar (fase 2); eigen PMTiles klaar als reserve |
| Te weinig gebruikers voor betrouwbare meldingen | Weinig of oude meldingen | Startset uit OSM, levensduur per type, bevestigingsvragen |
| Locatiegegevens en AVG | Boetes, reputatieschade | Geen ritgeschiedenis op de server, privacy by design, verwerkersovereenkomsten |
| Thema's tasten leesbaarheid aan tijdens het rijden | Onveilig, slechte reviews | Contrast-tests, rijtests per batch, waarschuwingskleuren nooit volledig vrij per thema |

### Open beslissingen

- [ ] Play Console: persoonlijk account of organisatieaccount.
- [ ] Verdienmodel: gratis, eenmalig betaald, abonnement of betaalde thema's.
- [ ] Aankomstbeeld: Mapillary-foto, illustratie of weglaten.
- [ ] Accounts in v1 of later (nu: anoniem met apparaat-id).
- [ ] Volgorde van uitrol binnen Benelux en Duitsland (alles tegelijk of Nederland eerst live).

### Bijlagen

- [Klikbaar prototype telefoon](https://claude.ai/artifact/6wTD5Edi48WqyeFCF9qcMG)
- [Klikbaar prototype Android Auto](https://claude.ai/artifact/9cw8fXV9xkTfRife9WRWXP)
- [Ontwerpcanvas met alle thema's](https://claude.ai/artifact/FMg3JZ7952a5afZHScnXb6)

### Bronnen

- [Google Play: testvereisten nieuwe persoonlijke accounts](https://support.google.com/googleplay/android-developer/answer/14151465)
- [Google Play: target API-niveau](https://developer.android.com/google/play/requirements/target-sdk?hl=en)
- [Android for Cars: navigatie-app bouwen](https://developer.android.com/training/cars/apps/navigation?hl=en)
- [Android for Cars: eisen voor navigatie-apps](https://developer.android.com/design/ui/cars/guides/app-types/navigation-apps?hl=en)
- [Android for Cars: distributie en review](https://developer.android.com/training/cars/distribute)
- [Car App Library releases](https://developer.android.com/jetpack/androidx/releases/car-app)
- [Ferrostar](https://github.com/stadiamaps/ferrostar) · [OpenFreeMap](https://github.com/hyperknot/openfreemap) · [Photon](https://github.com/komoot/photon)
- [NDW Docs](https://docs.ndw.nu/en/) · [NDW matrixborden](https://docs.ndw.nu/en/faq/beeldstanden/) · [NDW DATEX II v3-feeds](https://docs.ndw.nu/en/handleidingen/NCIS/WebportaalD2v3/)
- [RWS maximumsnelhedenkaart](https://data.overheid.nl/dataset/67549-maximum-snelhedenkaart---wegvakken--rws-)
- [Mapillary API](https://www.mapillary.com/developer/api-documentation)
- [Google Street View Static API, EER-voorwaarden](https://developers.google.com/maps/comms/eea/street-view-static)
- [OM: uitbreiding flitslocaties](https://www.om.nl/actueel/nieuws/2026/05/20/veel-meer-flitspalen-geautomatiseerde-handhaving-verdubbelt)

* [Stiftung Warentest: Blitzer-Apps in Duitsland](https://www.test.de/Blitzer-App-Ist-die-Warnung-vor-Radarfallen-legal-4417419-0/)
* [DATEX II-feed Verkeerscentrum Vlaanderen](https://www.vlaanderen.be/datavindplaats/catalogus/datex2-feed-verkeerscentrum-vlaanderen-full-version)
* [Autobahn-API](https://freepublicapis.com/autobahn-api-de) · [Mobilithek-data via BayernInfo](https://bayerninfo.de/en/about-bayerninfo-1/data-offer/private-transport-data)

## Afwijkingen van het plan (in overleg)

- **Play Console** wordt voorlopig overgeslagen: de app is eerst voor persoonlijk gebruik en wordt als APK geïnstalleerd (sideload). Testen gebeurt op een emulator tot er een telefoon beschikbaar is.
- **Thema's in v1:** op verzoek van de opdrachtgever zitten naast de klassieke thema's ook vroege versies van **Pixel RPG, Retro Arcade, Steampunk en Cyberpunk** in de app (wijkt af van werkwijze punt 3 in CLAUDE.md).
- **Klassieke dag/nacht-varianten** volgen de ontwerpen: Klassiek licht gebruikt 's nachts het donkere palet, Klassiek donker is altijd donker, Klassiek nacht is altijd het oranje nachtpalet.
- **Bouwomgeving:** JDK 21, `compileSdk` 37.1 (`targetSdk` blijft 36), aparte modules voor model, thema, kaart, navigatie en data.

## Logboek

- **2026-12-06** — Fase 0 en 1 gebouwd: projectstructuur met convention plugins, thema-engine met themapakketten (JSON), dag/nacht-varianten, contrasttests, screenshottests per thema (staand en liggend), onboarding, startscherm, navigatiescherm met demostappen (matrixborden, flitser + omleiding, afrit met rijstroken, afslaan in de stad), meldscherm en menu.
- **2026-12-06** — Thema's opnieuw afgestemd op de ontwerpen in `ontwerpen/`: Klassiek licht, donker en nacht gecorrigeerd. Pixel RPG, Retro Arcade, Steampunk en Cyberpunk toegevoegd, met eigen lettertypes (OFL), kaartdecoratie en vervangen onderdelen (hele navigatie-indeling bij Pixel RPG en Retro Arcade). Elk scherm is in elk thema vergeleken met de ontwerprenders.
- **2026-12-07** — Klassiek licht kreeg een eigen nachtvariant (nachtblauw), zodat het 's nachts niet meer gelijk is aan Klassiek donker; een test bewaakt dat zichtbare thema's onderling verschillen.
- **2026-12-07** — Echte kaart, zoeken, routeren en navigeren zonder sleutels: MapLibre met OpenFreeMap-tegels en een kaartstijl die per thema (dag en nacht) uit het kaartpalet wordt gegenereerd; zoeken via Photon en routes via Valhalla (voorlopig de openbare servers, instelbaar via `local.properties`); eigen navigatiemotor (snappen aan de route, volgende instructie, aankomsttijd, afwijken en herberekenen, aankomst) met een ritsimulator voor de emulator. Nog open in deze fasen: `MapController` voor Android Auto, routealternatieven, gesproken instructies, Ferrostar.
- **2026-12-07** — Repository gekoppeld aan GitHub (`JerVoo/navigation-app`, later hernoemd naar `JerVoo/brumi`), eerste pull request geopend. CI-workflow (GitHub Actions) bouwt en test elke pull request: ktlint, lint, unit tests, screenshottests per thema en de controle op thema-gebruik; de debug-APK komt als artefact mee. Ondertekende release-build bij een tag volgt zodra de upload-sleutel er is.
- **2026-12-07** — Gesproken instructies in het Nederlands (Android Text-to-Speech, audiofocus met dempen van muziek, knop Geluid). Per afslag hooguit drie meldingen (vroeg, dichtbij, nu); korte opeenvolgende afslagen worden samengevoegd ("en daarna …"). Route-overzicht tijdens de rit via een tik op de reistijd: hele route op de kaart en de afslagen die nog komen. Vermijd-instellingen (snelweg, tol, veerboot) en de rijrichting gaan mee naar de routeplanner. Datums bij recente bestemmingen in het Nederlands ("vandaag 07:40"). Navigeren op GPS begint direct met de laatst bekende positie.
- **2026-12-07** — Routekeuze in het routevoorbeeld: snelste route, een route zonder snelweg en (als de server die geeft) een alternatief, zonder dubbele routes. Recente bestemmingen komen nog maar één keer in de lijst.
- **2026-12-07** — Navigatie loopt door met het scherm uit of een andere app ervoor: voorgronddienst (type locatie) met een stille melding die de volgende instructie en de aankomsttijd toont; tikken opent de app.
- **2026-12-07** — Duitsland-regel (StVO § 23 lid 1c) in de app: op en binnen 5 km van de (vereenvoudigde) Duitse grens verdwijnen de tegels Flitser, Politie en Trajectcontrole uit het meldscherm en worden flitserwaarschuwingen niet getoond. Landbepaling op de GPS-positie bij elke update, dus ook direct na de grens. De marge betekent dat ook vlak aan de Nederlandse kant van de grens (bijv. Venlo, Kerkrade) geen flitsers worden getoond; bewust aan de veilige kant.
- **2026-12-07** — Snelheidslimieten tijdens de rit: bij het starten haalt de app eenmalig de limiet per wegvak langs de hele route op (OSM `maxspeed` via Valhalla `trace_attributes`), zodat het bord onderweg ook zonder netwerk klopt. Huidige snelheid uit GPS, rood boven limiet plus marge. RWS-limieten, tijdsafhankelijke limieten en het bord voor een komende wijziging volgen met de eigen server (fase 6). Nog niet bij vrij rijden zonder route.
- **2026-12-07** — Zoeken en plaatsen af (fase 3, behalve de eigen Photon-server): Thuis en Werk instellen en wijzigen (snelkeuze of menu), categorieën Tanken, Laden en Parkeren in de buurt, volledige geschiedenis met verwijderen per bestemming en alles wissen, spraakinvoer via de Android-spraakherkenning, lang drukken op de kaart voor een speld met adres (omgekeerd geocoderen) en de knoppen Wissen en Route. Adressen van andere apps komen binnen via `geo:`, `google.navigation:`, Google Maps-links (ook korte links) en gedeelde tekst. Menu: tol en veerboten vermijden, snelheidsmarge en waarschuwingsgeluid.
- **2026-12-07** — Navigatie (fase 5): rijstrookpijlen uit de `turn:lanes`-gegevens van Valhalla, alleen vlak voor een afslag waar je moet kiezen; kaart zoomt in vlak voor een afslag en schuift omhoog als er onderin een groter blok staat; aankomstscherm met aankomsttijd, afstand, rijtijd, meldingen onderweg, parkeren in de buurt, sterren en de knoppen Klaar en Waarheen nu?; een gestopte rit kan vanaf het startscherm worden hervat; simulatie met instelbare snelheid en het afspelen van opgenomen GPS-sporen (GPX) voor ontwikkelaars. Beoordelingen blijven op het toestel. Afwijking: de instructie blijft bovenaan zoals in de ontwerpen (niet ingeklapt linksonder).
- **2026-12-07** — Routes (fase 4): derde keuze "Kortste" (kleinste afstand, meestal ook het zuinigst; Valhalla kent geen echte zuinigste route), alle routes tegelijk op de kaart in de themakleuren. Tussenstop toevoegen tijdens de rit via het menu: zoeken, of tanken, laden en parkeren langs de route vooruit; de route wordt direct opnieuw berekend; stop verwijderen kan ook. Bij een onbereikbare server een duidelijke melding met Opnieuw. Afwijkingen: de knop Tussenstop zit in het menu in plaats van als losse knop rechts (zo blijven de themaknoppen ongewijzigd); flitsers en werkvakken per route volgen met fase 7 en 8.

**2026-12-07 (vervolg) — backend en live verkeer, meldingen**
- Nieuwe map `server/`: Ktor-server (aparte Gradle-build) met PostgreSQL/PostGIS (Flyway-migratie), Dockerfile en docker-compose. 37 tests, waarvan 12 tegen echte PostGIS via Testcontainers; CI heeft een eigen serverjob.
- Meldingen-API: plaatsen, bevestigen/ontkennen, intrekken binnen 5 min, per gebied en langs een route. Levensduur per type, bevestiging verlengt, wegstemmen haalt weg. Rate limit 10/uur en vertrouwensscore per toestel; toestel-id alleen als HMAC-hash, verdwijnt een dag na het verlopen. Duitsland: handhaving geweigerd en nooit verstuurd.
- NDW-import elke minuut (actueel beeld: ~720 situaties; matrixborden: 18.293 borden met positie uit het shapebestand; snelheden van ~4.900 meetpunten) en dagelijks de tabellen. Files uit meetlussen (onder 70 km/u druk, onder 35 km/u file) met vertraging. Beheerpagina op `/admin`.
- App: client voor de server (debug: `http://10.0.2.2:8080`; release alleen met `BRUMI_SERVER_URL`, anders staan melden en verkeer uit). `RoadAhead` bepaalt per positie waarschuwing, matrixbord met advies, vraag "nog aanwezig?" en vertraging; de vertraging zit in de aankomsttijd. Verkeerslaag tijdens navigatie in themakleuren. Omleidingsadvies als een alternatief met eigen live vertraging minstens 3 minuten scheelt. Melding wordt direct verstuurd, ongedaan maken trekt hem in op de server. De vraag komt niet binnen 500 m voor een afslag.
- Op de emulator getest met de lokale server: waarschuwing "Flitser · Mobiel over 1,8 km", vraag na passeren, "Staat er nog" komt aan (bevestigingen 1), melden en ongedaan maken in de database gecontroleerd.
- Afwijking: verkeer gaat als GeoJSON en lijst langs de route, nog niet als vectortegels; NDW-locaties zijn WGS84-lijnen en worden direct op de route geprojecteerd in plaats van eerst aan OSM-wegen gekoppeld. Valhalla rekent nog niet met live snelheden; het omleidingsadvies telt daarom per alternatief de live vertraging op.
- Flitspalen en trajectcontroles uit OpenStreetMap (NL, BE, LU; Duitsland bewust niet), dagelijks via Overpass met terugval bij drukte: ~2.570 vaste flitsers met richting en limiet, trajecten als begin- en eindpunt. Trajecten tellen alleen als de route ze van begin tot eind rijdt.
- Trajectcontrolebalk (nieuw slot `sectionCheck`, zoals in het prototype): lengte, lopend gemiddelde (rood boven het maximum), maximum, resterende afstand en voortgangsbalk. Geschikt gemaakt voor alle thema's; screenshots `navigatie-trajectcontrole` en `navigatie-vraag` toegevoegd.
- Na het melden opent een paneel zoals in het prototype ("Flitser gemeld · Hier · jouw rijrichting"): subtypes (eerste voorgekozen), Ongedaan en Klaar, aftelbalk van 6 seconden die bij elke keuze opnieuw begint; het meldscherm sluit na 10 seconden zonder tik. De server neemt het subtype aan van de melder binnen 5 minuten. Screenshot `melden-subtype`.
- OSM-flitsers opgeschoond: een camera per portaal (OSM heeft vaak een knoop per rijstrook) en geen losse flitsers op begin of eind van een traject. Na import: 2.570 knopen, 220 trajecten.

- Verkeerslaag ook op het startscherm zolang de verkeersknop aan staat (gebied rond de eigen positie, elke minuut ververst). Omleidingsadvies verdwijnt na 20 seconden zonder antwoord; de bestuurder blijft dan op de route.
- Kaartmarkeringen op de echte kaart: meldingen, NDW-situaties en matrixportalen (verkleind `matrixBoard`-slot, voet op de weg) op hun eigen plek, tot 3 km vooruit; de dichtstbijzijnde krijgt een tooltip met lijntje naar het punt (nieuw slot `reportTooltip`). Flitsers en politie in Duitsland worden ook hier niet getoond. Screenshot `kaart-markeringen`; op de emulator gecontroleerd met een NDW-melding op de A10.
- Komende limietwijziging (binnen 1 km) als klein bord van 30 dp op de kaart, op de plek waar de nieuwe limiet ingaat, met het `speedSign`-slot van het thema en zonder tekst.
- Fase 9 · Android Auto gebouwd in `:app-car` (navigatiecategorie, `CarAppService` met host-validatie: debug alle hosts, release de lijst van Google):
  - Eén gedeelde rit: de navigatielogica zit nu in `NavigationSession` (app-breed) in plaats van in de ViewModel van de telefoon. Telefoon en auto haken aan; stoppen op een van beide stopt overal, en een rit die op de telefoon loopt opent direct op het autoscherm.
  - Kaart op het `Surface` via een virtueel scherm met dezelfde `ThemedMap`, voertuig, route, verkeer, meldingen met tooltip, matrixportalen en snelheid/limiet uit de themaslots; dag of nacht volgt de auto (`isDarkMode`). Afwijking: geen aparte `MapController` uit fase 2; het virtuele scherm hergebruikt de bestaande Compose-kaart volledig.
  - Templates: startscherm (`PlaceListNavigationTemplate`: Thuis, Werk, recent met afstand), zoeken met spraak (`SearchTemplate`, toetsenbord niet standaard), routekeuze (`RoutePreviewNavigationTemplate`, alternatieven op de kaart), navigatie (`NavigationTemplate` met manoeuvre-icoon uit het thema, afstand, rijstrookpijlen als afbeelding, aankomsttijd, Melden/Geluid/Stop), melden (`GridTemplate` met de themategels, in Duitsland zonder flitser/politie), vragen en omleidingsadvies als navigatie-alert (Blijven / Kies route, time-out 20 s), aankomstbericht. Stappen en aankomsttijd gaan via `NavigationManager` naar het instrumentenpaneel.
  - Navigatie-intents met coördinaten (`geo:lat,lon`) openen de routekeuze; alleen een zoekterm (`geo:0,0?q=`) nog niet.
  - Getest met de Car App testing library (Robolectric, 6 tests: startscherm, navigatie, rijstroken, meldraster Duitsland, zoeken, stoppen elders). **Nog niet getest in de Desktop Head Unit**: de DHU staat klaar in de SDK, maar Android Auto op de emulator is een stub; daarvoor moet op de emulator met een Google-account de echte Android Auto uit de Play Store komen (of een echte telefoon). Echte auto's volgen na de interne test.
- Tegelbron, lettertypen, routering en zoeken instelbaar via `/v1/config` van de Brumi-server: de app haalt de adressen op de achtergrond op en gebruikt ze vanaf de volgende start (alleen https; zonder server blijven de ingebouwde adressen). De server geeft nu `tilesUrl` en `glyphsUrl` in plaats van een stijl-URL, omdat de app de kaartstijl per thema zelf bouwt (`TILES_URL`, `GLYPHS_URL`).
- Routekeuze toont per alternatief het aantal flitsers (niet waar ze niet getoond mogen worden) en werkvakken, zodra de Brumi-server antwoordt. Afwijking: de alternatieven zijn snelste, kortste en zonder snelweg; "zuinigste" kan Valhalla niet zonder eigen kostenmodel.
- Knop Tussenstop (pin met plus) in de kaartknoppen rechts tijdens navigatie; opent zoeken in tussenstopmodus. Thema's met eigen knoppen (stijlslots) houden de tussenstop in het menu. Afwijking: de Stop-knop blijft ook op de reistijdkaart staan, zoals in de ontwerpen.
- Tijdsafhankelijke limieten: Valhalla kent alleen de gewone `maxspeed` (getest: A15 geeft altijd 100, ook na 19:00). De server haalt dagelijks alle wegen met `maxspeed:conditional` in NL, BE, LU en DE uit OSM (Overpass), leest dagen en tijden (bijv. `130 @ (19:00-06:00)`, `30 @ (Mo-Fr 07:00-09:00,16:00-18:00)`, `none @ (Sa,Su)`; nat weer, gewicht, feestdagen en maanden worden overgeslagen) en geeft één tabel voor iedereen via `/v1/limits/conditional`. De app vraagt Valhalla om de OSM-weg-id's langs de route en past de regel toe die nu geldt; om 19:00 springt het bord onderweg vanzelf om. Er gaat geen route naar de server. Richtingsgebonden varianten (`maxspeed:forward:conditional`) nog niet.
- Ingeklapte instructie: zolang de volgende actie ver weg is (snelweg meer dan 2 km, elders meer dan 500 m) staat de instructie klein linksonder naast de snelheid (nieuw slot `compactInstruction`); tikken klapt hem uit, nog eens tikken weer in, en dichtbij een afslag of afrit is hij altijd groot. Wanneer hij inklapt bepaalt de app, niet het thema. Afwijking van het prototype: de grote instructie blijft bovenaan staan zoals in de ontwerpen (`ontwerpen/`), niet boven de reistijd; liggend blijft hij altijd groot in het zijpaneel.
- Afgevinkt na controle: categorieën tanken, laden en parkeren werkten al (ook langs de route bij een tussenstop, in rijvolgorde; P+R valt onder parkeren). MapLibre-integratie afgevinkt met de eerder genoemde afwijking: geen aparte `MapController`, telefoon en auto delen dezelfde Compose-kaart (`ThemedMap`); de auto tekent die via een virtueel scherm op zijn `Surface`.
- Server comprimeert antwoorden (gzip vanaf 1 kB). Lokale test van de limietentabel: 33.358 wegen met tijdsafhankelijke limiet in 408 groepen, 357 kB ongecomprimeerd; de app haalt hem hooguit twee keer per dag op.
- CI compleet: naast de controles bij elke pull request bouwt `.github/workflows/release.yml` bij een tag `v*` een ondertekende App Bundle en APK (met mapping-bestand) als artefact. De upload-sleutel komt uit GitHub Secrets (`BRUMI_KEYSTORE_BASE64`, `BRUMI_KEYSTORE_PASSWORD`, `BRUMI_KEY_ALIAS`, `BRUMI_KEY_PASSWORD`, optioneel `BRUMI_SERVER_URL`) en wordt na de build gewist. Die secrets moet de opdrachtgever nog aanmaken (taak "Upload-sleutel"); zonder sleutel stopt de job met een duidelijke melding.

**2026-12-09** — Android Auto volledig in thema (getest in de Desktop Head Unit 2.1 met een echte telefoon):
- Navigatie: de instructie, rijstroken, waarschuwingen, snelheid, reistijd en knoppen tekent het thema zelf op de kaart (het `navigationHud`-slot, liggend), in het vaste deel van het scherm dat de host vrijlaat. Tikken op de kaart (car API 5+) gaan naar de knop van het thema die daar staat. Het instrumentenpaneel en de melding krijgen de stap nog wel via `NavigationManager`.
- Recente bestemmingen, zoeken (categorieën in de buurt of langs de route, zoekresultaten), routekeuze, menu, thema kiezen (met pagina's), tussenstop en melden (met de `reportTile`-tegels van het thema) zijn panelen van het thema op de kaart. Zoom-, centreer-, zoek-, menu- en simuleerknoppen komen uit het `actionButton`-slot.
- Wat de host blijft tekenen, omdat Android Auto dat eist: één eigen knop (alleen kort zichtbaar na aanraken; zoeken, terug of menu), de pan-knop (nodig om te slepen en te knijpen) en het toetsenbord om een adres te typen of in te spreken. Hosts onder car API 5 geven geen tikken door; daar verschijnen automatisch de standaardlijsten. Met alleen een draaiknop zijn de panelen van het thema niet te bedienen.
- De auto blijft bij slepen op zijn plek op de kaart staan in plaats van midden in beeld.

**2026-12-09** — Huisstijl Brumi in de klassieke thema's: licht kreeg violet `#5B3DF5` als accent en route, inkt `#17142B` voor tekst en papier `#F7F6FB` als achtergrond; het voertuig is violet met een limoen pijl (`#C6F432`), zoals in het logo. Donker en licht-'s nachts gebruiken de donkere tinten van het icoon (`#1E1B2E`) met een lichtere violet route en een limoen voertuig. Nachtmodus volgt het nachticoon (`#120E0C`, `#E0663A`, `#C9A27A`). Alle contrasttests slagen; schermafbeeldingen opnieuw vastgelegd.

**2026-12-09** — Alle overige thema's uit het prototype toegevoegd (36 nieuw, 43 zichtbaar in totaal), in de groepen van het prototype: Games en speels, Kunst en stijl, Materiaal en sfeer, Wereld en licht, Seizoenen en feestdagen. `tools/gen_themes.py` maakt de themapakketten uit de themagegevens in `prototypes/telefoon.html`: kleuren van kaart en panelen, lettertypes, hoeken, randen, schaduw of gloed en een lichte textuur. Een nachtvariant is per thema afgeleid (donkere vlakken, lichte inkt, kleuren helder genoeg), behalve voor thema's die al donker zijn. Kleuren worden zo nodig bijgesteld tot ze de contrasteisen halen; de contrasttest slaagt voor alle thema's dag en nacht. 41 extra lettertypes (Google Fonts, OFL/Apache, licenties in `assets/licenses/fonts`) zijn ingekort tot Latijnse tekens (5,2 MB). Gloeiende thema's (Neonbuizen, Pinball, Graffiti, Halloween, Oud en nieuw) gebruiken de neononderdelen van Cyberpunk. Schermafbeeldingen per nieuw thema: start, navigatie en melden, dag en nacht. Nog niet: eigen iconensets per thema (nu klassiek), eigen voertuigen en decoraties voor Kerst (slee), Oud en nieuw (vuurpijl) en Halloween (pompoen), en eigen onderdelen voor Stripboek, Bordspel, Bouwsteentjes en Modelspoorbaan (batch 3 en 4).

**2026-12-09** — Intern testthema (`test-pixel`) verwijderd; een opgeslagen keuze valt terug op Klassiek licht. Engelstalige `README.md` met schermafbeeldingen (uit de screenshottests, `docs/images/`), functies, techniek en bouwinstructies. Deelbare release-APK gebouwd (`dist/`, niet in git): geminificeerd, getekend met de debugsleutel zolang er geen uploadsleutel is.

**2026-12-09** — Bugs #8 en #10 opgelost. #10: een nieuwe kaart (na een themawissel, een ander scherm of een herstart) begint waar de vorige kaart was, met dezelfde zoom, en het voertuig blijft zichtbaar. #8: overlays (borden, voertuig, pin, meldingen) worden bij een camerabeweging alleen verplaatst in plaats van opnieuw opgebouwd, en de kaart tekent in texture-modus in hetzelfde beeld als de overlays; ze lopen daardoor niet meer achter bij snel slepen. Repository hernoemd naar `JerVoo/brumi`.

**2026-12-09** — Issue #11: APK's in de pipeline. Na elke merge naar `main` (als de checks slagen) bouwt CI een APK, als artefact en als pre-release "Laatste build (main)" (tag `main-latest`, wordt elke keer vervangen). Een tag `v*` bouwt de ondertekende productie-APK en -bundle en maakt een GitHub-release met de APK. Versiecode = aantal commits (stijgt altijd), versienaam = tag of `<versie>-main.<commit>`. Zonder upload-sleutel in de secrets publiceert de main-build de debugversie (met waarschuwing) en stopt de tag-build met een melding.

**2026-12-09** — Alle verwijzingen naar de oude werknaam vervangen door Brumi: packages en applicatie-id `app.brumi` (debug `app.brumi.debug`), klassen (`BrumiTheme`, `BrumiServer`, `BrumiMap`, `BrumiDatabase` …), Gradle-plugins (`brumi.android.*`), themamap `assets/brumi-themes`, configuratiesleutels en secrets `BRUMI_*`, server (`app.brumi.server`, `brumi-server`, database en gebruiker `brumi`) en documentatie. Het nieuwe applicatie-id is voor Android een andere app: de oude versie moet eraf, instellingen en geschiedenis beginnen opnieuw.

**2026-12-09** — Automatische releases. Na elke merge naar `main` waarvan de checks slagen, maakt CI de volgende versietag (patch +1; label `release:minor` of `release:major` op de PR verhoogt dat deel) en bouwt daaruit de ondertekende release met APK. De pre-release "Laatste build (main)" en de build van elke commit op `main` zijn vervallen. Een handmatig gepushte tag `v*` werkt nog steeds.

**2026-12-09** — Issue #16: updatecontrole. Releasebuilds vragen bij het opstarten de laatste GitHub-release op (`api.github.com`, zonder identificatie of geïnstalleerde versie). Is die nieuwer, dan toont de app alleen het scherm "Nieuwe versie beschikbaar" met een downloadknop voor de APK; verder gaan kan pas na installeren. Tijdens een rit wacht de melding tot de rit voorbij is. Lukt de controle niet (offline, limiet), dan werkt de app gewoon. Debugbuilds controleren niet.
Ook: zoeken werkte niet in v0.1.4 omdat de CI-secret `BRUMI_SERVER_URL` ontbrak (de app viel terug op de publieke Photon, die niet meer reageert). De release-workflow stopt nu met een melding als die secret ontbreekt.

**2026-12-09** — Issue #18: de automatische tag na een merge faalde omdat de runner geen git-identiteit heeft voor een annotated tag. De job zet nu `github-actions[bot]` als tagger. `v0.1.5` is met de hand getagd.

**2026-12-09** — GPS tijdens echte ritten:
- De positie versprong doordat GPS-, netwerk- en fused-posities ongefilterd door elkaar liepen, en doordat één afwijkende positie de auto al naast de route zette.
- Nu luistert de app naar GPS en fused, en alleen naar het netwerk als die er niet zijn. Een `FixFilter` laat geen oudere, veel onnauwkeurigere of onmogelijke posities door (bij een echte sprong, zoals na een tunnel, volgt hij na drie posities).
- Onnauwkeurige posities tellen niet mee voor "van de route af", en de auto blijft op de route tot hij er echt af is.
- De kaart beweegt vloeiend: lineaire animaties die even lang duren als de tijd tussen twee posities, en een rijrichting die 30 m vooruit op de route kijkt.

**2026-12-09** — Eigen positie vloeiend: tijdens het volgen bleef de voertuigindicator niet op zijn plek. Hij werd direct op de nieuwe positie getekend terwijl de kaart er nog naartoe gleed, en sprong zo elke seconde vooruit. Nu staat hij vast op het ankerpunt en beweegt de kaart eronder. Alleen als de bestuurder de kaart verschuift, staat hij op zijn plek op de kaart.

**2026-12-10** — Opritten en dynamische limieten:
- Valhalla noemt de oprit naar een snelweg een "afslag" als het knooppunt een nummer heeft ("Neem afslag 26 naar A28"). Een afslag vanaf een gewone weg wordt nu verteld als afslaan de snelweg op: "Sla rechtsaf de A28 richting Assen / Groningen op", zonder afritnummer.
- De tijdafhankelijke limieten (100 overdag, 130 's avonds en 's nachts) bleken correct: de A28 geeft overdag 100.
- Wat ontbrak, was de dynamische limiet op de matrixborden. De rode-ringlimiet van het laatst gepasseerde portaal geldt nu als limiet tot het volgende portaal of 2,5 km daarna. Een leeg portaal of een advies zonder rode ring laat weer de gewone limiet gelden.

**2026-12-10** — Knooppunten en aankondigingen:
- Valhalla's "houd links/rechts aan" (type 23/24, bijvoorbeeld op de A28 bij Assen) werd als "neem afrit" verteld. Dat is nu "houd links aan richting Groningen".
- Het invoegen direct na een oprit krijgt geen eigen instructie meer.
- Rijstroken ontbraken op bijna elke route: de rijstrookaanvraag stuurde 12 punten, en de routeserver accepteert er maximaal 10 (fout 400). Nu zijn het er 10. Bij Assen staan de twee aanbevolen rijstroken vanaf ongeveer 1,1 km in beeld.
- Aankondigingen op de snelweg: na een lang stuk zonder instructies op 5 km, daarna op 2 km, 1 km en 300 m, met ronde afstanden. Een instructie die snel na de vorige volgt, krijgt eerst de werkelijke afstand. In de stad blijft het 1 km, 200 m en "nu".

**2026-12-10** — Rotondes en de 100-regel:
- Rotonde: Valhalla geeft "rotonde op" en "rotonde af" als twee stappen, en het afslagnummer las de app niet. Daardoor klonk "Ga nu de rotonde op, en daarna ga de rotonde op". Nu is het één instructie: "neem op de rotonde de eerste afslag naar Schutstraat". De kaart toont "Rotonde · 1e afslag · Schutstraat", en Android Auto krijgt het afslagnummer mee.
- Nederlandse snelwegen: van 6:00 tot 19:00 maximaal 100, ook waar OpenStreetMap alleen 130 heeft. De app vraagt per wegdeel het land en het wegtype op. Waar de limiet lager is, blijft die gelden.
**2026-12-10** — Updates in de app: het updatescherm toont de wijzigingen van elke release sinds de geïnstalleerde versie, uit de GitHub-releaseteksten ("Wat is er nieuw"). "Installeren" downloadt de APK in de app en geeft hem aan Android's PackageInstaller. Android vraagt altijd om bevestiging, en de eerste keer om installeren vanuit Brumi toe te staan. Daarvoor is de permissie `REQUEST_INSTALL_PACKAGES` nodig. Voor Google Play moet die er later uit (of in een aparte variant), want Play staat zelf-updaten niet toe. Heeft een release geen APK, dan opent de knop de releasepagina.

**2026-12-10** — Android Auto in de auto (issue #28): de weigering ("Package DENIED") komt van Android Auto zelf. Dat laat in een echte auto alleen apps toe met een vertrouwde installer of record; "Onbekende bronnen" geldt alleen nog voor de Desktop Head Unit. Zonder Google Play werkt het met `scripts/installeer-voor-android-auto.sh` (`adb install -i com.android.vending`). De updater herkent zo'n installatie: hij installeert dan niet zelf, want dan weigert Android Auto weer. Hij toont wel de wijzigingen en een knop "Nu niet".
**2026-12-10** — Files van NDW: in de ochtendspits zag de server voor heel Nederland maar 16 trage meetpunten. Er waren twee oorzaken:
- Wegnummers werden alleen herkend in namen als "A12 …". Rijkswaterstaat noemt zijn meetpunten ook "0028hrr0123ra", "1 HRR_van_…" of "RWS04_…_A27_…", waardoor ongeveer 80.000 van de 88.600 meetpunten geen weg hadden.
- Snelheden zonder het attribuut `numberOfInputValuesUsed` (de meeste RWS-metingen) werden weggegooid. Nu tellen ze mee, behalve 0 km/u zonder telling.

Nu leest de server ongeveer 17.000 meetpunten in plaats van 4.200, en zag hij om 08:02 610 file- en 1.522 drukke punten. NDW-filemeldingen ("file") tellen voortaan ook mee voor de vertraging (25 km/u), op plaatsen waar geen meetpunt de file al laat zien. De server is meteen bijgewerkt.
**2026-12-10** — Kaart tijdens het rijden:
- Het voertuig staat hoger in beeld (60 % van de hoogte, 52 % met rijstroken, liggend 70 %). Het verdwijnt niet meer achter de ingeklapte instructie, zoals bij Cyberpunk.
- De zoom volgt de snelheid: 17 tot 30 km/u, en geleidelijk uit tot ongeveer 15,1 bij 130 km/u. Vlak voor een afslag zoomt de kaart nog steeds in.
- Terug uit de achtergrond: het positiefilter begint opnieuw, de app vraagt meteen een verse positie op, en de kaart springt daar direct heen in plaats van erheen te glijden.
**2026-12-10** — Waarschuwingen naast de weg, zoals in de ontwerpen: meldingen, incidenten en snelheidswijzigingen staan niet meer op de weg. Ze staan ernaast als kaartje met het thema-icoon (of snelheidsbord) en een label, met een lijntje naar een stip op de exacte plek. Dit gebeurt via het nieuwe slot `mapCallout`, zodat thema's het kunnen vervangen. Het kaartje staat rechts van de weg, behalve als de plek links van het voertuig ligt.
**2026-12-10** — Themavoertuigen en kaartdecoraties volgens het prototype (`carSvg()` / `deco()`):
- Voertuigen: arrenslee met rendier (Kerst), vuurpijl (Oud en nieuw), pompoen (Halloween), pion (Bordspel) en blokje (Bouwsteentjes).
- Kaartdecoraties via het nieuwe slot `mapDecoration`: kerstbomen, cadeaus en sneeuwpoppen; vuurwerk; pompoenen, grafstenen, spookjes en vleermuizen.
- De decoraties staan op vaste plekken in een raster over de wereld, dus ze bewegen met de kaart mee. Een plek op een weg, de route, water of een label blijft leeg.
- De kleuren komen uit de extras van de dag- en nachtvariant.

**2026-12-10** — Wisselende screenshotfout opgelost: Robolectric tekende soms tekst in het lettertype van een ander thema, omdat Compose en Android geladen lettertypes onthouden terwijl Robolectric zijn lettertypetabel per test vernieuwt. De screenshottests legen nu voor elke opname de lettertypecaches. Wijkt een opname af, dan volgt nog één opname met verse lettertypes; een echte wijziging faalt dan nog steeds.

**2026-12-10** — Meldingsgeluiden onderweg:
- Elk soort melding heeft een eigen kort geluid (in code gemaakt): flitser, trajectcontrole, politie, ongeluk, gevaar/stilstaand voertuig, werk, file, weg dicht, overig.
- Ernstige meldingen (ongeluk, gevaar, stilstaand voertuig, file, weg dicht) krijgen daarna een gesproken zin.
- Flitsers en trajectcontroles worden altijd uitgesproken, ook als gesproken instructies uit staan, met de maximumsnelheid. Voorbeelden: "Flitser, rood licht en snelheid. Maximum snelheid 80 kilometer per uur". Alleen bij een flitser volgt bij te hard rijden "Je rijdt te hard."; elders blijft te hard rijden de gewone waarschuwingstoon.
- In een trajectcontrole klinkt een waarschuwingstoon zodra het gemiddelde boven de limiet komt (instelling snelheidswaarschuwing).
- De server herkent roodlichtcamera's uit OSM (`enforcement=traffic_signals`).
- Duitsland blijft ongemoeid: daar komen geen flitsers binnen.

**2026-12-10** — Thema "Satelliet": de schermen van Klassiek op luchtfoto's (hybride). Wegen staan er half doorzichtig op, met straatnamen, plaatsnamen en de route erboven.
- Bronnen, allemaal open overheidsdata zonder sleutel: PDOK luchtfoto (NL), Digitaal Vlaanderen en SPW Wallonië (BE), geoportail.lu (LU), Geobasis NRW en LGLN Niedersachsen (DE). Daaronder overal Sentinel-2 cloudless van EOX.
- 's Nachts zijn de foto's gedimd. De bronvermelding staat op het startscherm.
- In de kaartkleuren van een thema zet `imagery` de luchtfoto's aan, en `imageryBrightness` regelt de helderheid per dag- en nachtvariant.
- Let op: EOX Sentinel-2 cloudless 2023 heeft licentie CC BY-NC-SA. Dat is prima zolang Brumi gratis en niet-commercieel blijft.
### 2026-12-10 — Laadpalen en tankstations op de kaart

- De server haalt elke 5 minuten de Nederlandse laadlocaties op bij NDW (nationaal toegangspunt onder AFIR, OCPI). Per locatie: vrije punten, totaal aantal punten, snelste aansluiting (kW) en het laagste ad-hoctarief per kWh. Tarieven worden elke 6 uur ververst.
- Tankstations komen dagelijks uit OpenStreetMap (hele regio), met hun merk. Er worden geen brandstofprijzen getoond.
- `GET /v1/places?bbox=…` geeft wat in beeld is. De app stuurt alleen het kaartgebied, afgerond op blokken van 0,05°, en dus geen ritgegevens.
- De app toont ze vanaf zoomniveau 12,5. Vanaf 15,5 verschijnt een kaartje met de naam en "3/8 vrij · 300 kW · € 0,59/kWh". Het themaslot heet `mapPlace`.
- Zichtbaar op het startscherm en tijdens navigatie. Schakelaars "Laadpalen tonen" en "Tankstations tonen" staan in het menu, onder Kaart; standaard staan ze uit.
- Zoeken op "Laden" toont direct de vrije punten, de laadsnelheid en het tarief bij elk resultaat dat met een NDW-locatie overeenkomt (binnen 80 m).
- Nog niet gedaan:
  - Laadgegevens voor België, Duitsland en Luxemburg (daarvoor zijn accounts bij Transport Data Belgium en Mobilithek nodig).
  - Merklogo's: die zijn beschermd als merk en zijn niet vrij te gebruiken.
  - Android Auto.

### 2026-12-10 — Actieradius en laad-/tankstops

- In Android Auto leest Brumi uit de auto: accu- of tankniveau, de verwachte actieradius en de stekkertypes (car API 3+, toestemming `CAR_FUEL`; er wordt één keer om gevraagd).
- Geeft de auto die gegevens niet (oudere host, geen toestemming of waarden "onbekend"), dan toont Brumi geen actieradius en plant het niets. Zonder bekend percentage geldt alleen de 80 %-regel; zonder bekende stekkers telt het snelste laadpunt.
- Routeoverzicht (telefoon en auto) toont bijvoorbeeld "Actieradius 312 km · bij aankomst nog 34 %". Er is een stop nodig als de rit langer is dan 80 % van de actieradius, of als er bij aankomst niet meer dan 10 % over zou zijn. In dat geval verschijnt de knop "Laadstop inplannen" of "Tankstop inplannen".
- Een stop ligt binnen het bruikbare bereik, maar niet vóór de helft daarvan. Laadpunten moeten een passende stekker hebben. Volgorde van belang bij de keuze: vermogen, dan prijs, dan of er een plek vrij is. Een stop wordt alleen voorgesteld als de omweg volgens Valhalla hooguit 10 minuten is.
- Tijdens de rit wordt elke 5 minuten (de eerste keer na 1 minuut) gecontroleerd:
  - Een geplande stop die buiten bereik raakt, wordt verplaatst.
  - Een stop die niet meer nodig is, vervalt.
  - Is er geen stop gepland en blijkt die nodig, dan vraagt Brumi de bestuurder of er een stop ingepland moet worden.
- Server: `POST /v1/places/along` zoekt laadpunten of tankstations binnen 4 km langs de route en slaat de route niet op. Laadpunten krijgen hun stekkertypes met het vermogen per type.
- Ontwikkelaarsinstelling "Test-actieradius" (een denkbeeldige elektrische auto), om dit zonder auto te proberen.
### 2026-12-10 — Laadpalen en tankstations in Android Auto

- De kaart in de auto toont laadpalen en tankstations, net als de telefoon en met dezelfde schakelaars uit het menu: tijdens het rondkijken, in het routeoverzicht en tijdens navigatie.
- De auto vraagt de plaatsen op voor zijn eigen kaartbeeld, los van de telefoon.
### 2026-12-10 — Waarschuwingstoon bij matrixborden

- Nieuwe toon (`AlertSound.MATRIX`: twee korte hoge tonen en één langere) als het volgende matrixbord (binnen 1,2 km) een andere snelheid toont dan de limiet die nu geldt (die van de weg, of van het laatste bord).
- De toon klinkt ook als een bord tijdens het naderen een ander getal gaat tonen (NDW ververst elke minuut).
- Borden die de geldende limiet herhalen, blijven stil. Elk bord klinkt één keer per getoond getal.

### 2026-12-10 — Laadpunten: info direct op de kaart, details bij tikken

- Laadpunten op de kaart tonen altijd vrije plekken, vermogen en prijs ("3/8 · 300 kW · € 0,59"). Bij ver inzoomen komt de beheerder erbij. Tankstations tonen hun merk bij ver inzoomen.
- Tik op een laadpunt of tankstation voor de details: adres, beschikbaarheid, laadsnelheid, stekkers met vermogen per type, en het tarief. De knop is "Route" op het startscherm en "Tussenstop" tijdens het rijden.
- De server geeft nu ook het adres mee (NDW voor laadpunten, OSM voor tankstations).
### 2026-12-10 — Verkeer als gekleurde weg, met vertraging

- Langzame stukken snelweg worden een doorlopende lijn over de weg, net als in andere verkeerskaarten: geel bij druk (onder 70 km/u), rood bij file (onder 35 km/u), in de kleuren van het thema. Dit vervangt de losse puntjes.
- De server koppelt elk NDW-meetpunt aan het volgende meetpunt op dezelfde weg en rijbaan (`FlowLinks`). Het stuk daartussen volgt de echte weg: die vorm vraagt de server één keer op bij de routeplanner (`SegmentShapes`, één verzoek per seconde) en onthoudt hem. Tot die vorm er is, is het een rechte lijn.
- Bij elke aaneengesloten file of drukte staat de vertraging ten opzichte van 100 km/u, bijvoorbeeld "+6 min".
### 2026-12-10 — Rijstroken bij kruisingen, aankomst op parkeerterrein

- Rijstrookpijlen staan nu ook in beeld als je rechtdoor over een kruising met voorsorteervakken rijdt. Ze verschijnen vanaf 250 m ervoor, niet op de snelweg. Tot nu toe kwamen ze alleen vlak voor een afslag.
- Pijlen van een kruising die je al gepasseerd bent verdwijnen. Pijlen die niet bij de afslag passen, zoals rechts aanbevolen terwijl je linksaf moet, worden niet getoond.
- Getest met echte routes door Zwolle en Utrecht.
- Eindigt de route op een parkeerterrein (OSM `parking_aisle`, hoogstens 400 m), dan geldt het oprijden van het terrein als aankomst. Dit komt mee met de bestaande `trace_attributes`-aanvraag (`edge.use`).
- "Je hebt je bestemming bereikt" wordt niet meer afgekapt bij het sluiten van de rit.
### 2026-12-10 — Matrixbord-piep alleen bij een ander bord

- Een nieuw matrixbord wordt nu vergeleken met wat het vorige bord toonde, niet meer met de limiet van de weg. Een rij portalen met steeds 90 piept daardoor één keer.
- Is het vorige bord leeg, of langer dan 3 minuten geleden gezien, dan telt weer de limiet van de weg.
- Een bord dat verspringt terwijl je ernaartoe rijdt, piept nog steeds.
- Matrixborden: per plek alleen de borden boven je eigen rijbaan. Van portalen binnen 80 m van elkaar (hoofdrijbaan, parallelbaan, verbindingsweg) blijft het portaal het dichtst bij de route staan.
- Staat er binnen 150 m van een matrixbord een nieuwe snelheidslimiet, dan vervalt het losse limietbord. Zo loopt er geen streep meer door de matrixborden.
- Vertraging: bij het begin van elke file op de route staat een label met de vertraging, bijvoorbeeld "Vertraging +7 min". Komt de file dichtbij, dan verschijnt hij ook als waarschuwing.
- Alternatief: de app zoekt eerder naar een andere route.
  - Dat gebeurt zodra er 3 minuten of meer vertraging is (was 5), en opnieuw zodra die met 2 minuten groeit.
  - Naast de alternatieven van de routeplanner vraagt de app een route aan die om de files verderop heen gaat (Valhalla `exclude_polygons`).
- Knooppunten: "Houd links/rechts aan" vervalt waar je op hetzelfde wegnummer blijft. Een genummerde afrit of een parallelbaan houdt de instructie wel.
### 2026-12-10 — Centreren: aanwijzer beweegt mee met de kaart

- Na het verschuiven van de kaart en tikken op centreren sprong de aanwijzer direct naar zijn vaste plek in beeld, terwijl de kaart er los achteraan schoof.
- Nu blijft de aanwijzer op zijn plek op de kaart staan en schuift hij met de kaart mee tot de camera terug is; daarna volgt hij weer zoals gewoonlijk.
### 2026-12-10 — Menu opgedeeld, pagina "Over Brumi"

- Het menu was één lange lijst. Nu staat op de hoofdpagina alleen: de rit (tussenstop, navigatie stoppen), gesproken instructies en geluid bij te hard rijden, Thuis en Werk, en per groep instellingen één regel met de huidige keuze eronder.
- Onderpagina's: Weergave (dag/nacht als vier knoppen, thema's), Route, Kaart, Waarschuwingen (marge, geluid, meldingen bevestigen) en in testbuilds Ontwikkelaar. Terug-knop en de terugtoets gaan naar de hoofdpagina.
- Nieuwe pagina "Over Brumi": wat de app is, versie, privacy en de gebruikte bronnen (OpenStreetMap, OpenFreeMap, Valhalla, Photon, NDW, luchtfoto's, MapLibre).
- Screenshottests: `menu`, `menu-weergave`, `menu-over`.
### 2026-12-10 — Laadpunten: info direct op de kaart, details bij tikken

- Laadpunten op de kaart tonen altijd vrije plekken, vermogen en prijs ("3/8 · 300 kW · € 0,59"). Bij ver inzoomen komt de beheerder erbij. Tankstations tonen hun merk bij ver inzoomen.
- Tik op een laadpunt of tankstation voor de details: adres, beschikbaarheid, laadsnelheid, stekkers met vermogen per type, en het tarief. De knop is "Route" op het startscherm en "Tussenstop" tijdens het rijden.
- De server geeft nu ook het adres mee (NDW voor laadpunten, OSM voor tankstations).

### 2026-12-11 — Voertuigen, Mijn plaatsen, routekeuze, afsluitingen en thema's

- Voertuigen (omschrijving, kenteken, soort, brandstof, stekkers) filteren de laad- en tankstations op de kaart. Tikken op een station opent een volledige pagina met alle tarieven (per kWh, start, laadtijd, blokkeren) en stekkers met iconen.
- Mijn plaatsen: Thuis, Werk en eigen plaatsen tot 10, met naam, een van 20 iconen en volgorde. In de zoekbalk staan ze meteen als suggestie, meest bezocht eerst (alleen op de telefoon geteld). Snelknop "Mijn plaatsen" op het startscherm.
- Routekeuze: altijd Snelste, Kortste en Eco, plus "Zonder snelweg" en één alternatief als ze anders lopen. Standaard route instelbaar in het menu. Files ("+N min"), afsluitingen en werkzaamheden staan op de kaart van de gekozen route.
- Afsluitingen en werkzaamheden van NDW staan altijd op de kaart, met "tot …" als NDW het einde weet. Verkeer: alleen hoofdrijbanen, echte snelwegnamen, minimaal 3 voertuigen en twee minuten traag.
- Thema's: Brumi (licht overdag, donker 's nachts) en Brumi nacht in de huisstijlkleuren; satelliet is een knop op de kaart in plaats van een thema.
- Kaart: noordknop, satellietknop, vrije plekken bij half inzoomen, schuivende overgangen zonder fades.

### 2026-12-11 — Release 0.2.0, gesproken instructies en eigen Brumi-stijl

- Release v0.2.0 gepubliceerd (PR #40 t/m #47). Android Auto werkt in de emulator; in de auto weigert Android Auto een app die niet via Google Play is geïnstalleerd, dus daarvoor is een interne test in de Play Console nodig.
- Liggend scherm: ver van de afslag vouwt de instructie in tot het kleine blokje naast de snelheid, net als staand.
- Gesproken instructies: buiten de snelweg hangen de momenten af van de snelheid (in de stad geen "over 900 meter" meer) en afstanden worden afgerond op 100 meter. Keuze tussen kort, normaal en uitgebreid in het menu, met voorbeelden; uitgebreid noemt ook rijstroken, richting en wat erna komt.
- Mijn plaatsen: knop "Plaats toevoegen" onder de suggesties in de zoekbalk.
- Brumi-thema in de stijl van de website: Unbounded en Figtree, donkere randen met een harde schaduw, panelen met één scherpe hoek en limoengroen voor de hoofdknop. Nieuwe themavelden: `highlight`, `onHighlight`, `highlightBorder`, `accentBorder` en vorm `tab`.

### 2026-12-11 — Waarschuwingen per soort, routekeuzes en bochtige wegen

- Gesproken instructies ook als "Alleen meldingen". Liggend scherm zonder zijpaneel: alleen de aankomsttijd linksonder, de grote instructie als die uitgeklapt is, matrixborden midden boven de weg (alle thema's).
- Waarschuwingen per soort: op de kaart of niet, en geen geluid, alleen geluid of geluid met gesproken tekst. De standaard is hetzelfde als eerst.
- Routekeuze: gelijke routes worden één keuze ("Snelste · kortste · eco"). Nieuw: Toeristisch (Valhalla, zo min mogelijk snelweg) en Bochtig (issue #4): GraphHopper met profiel `curvy` op de server, achter `/graphhopper`, adres via `/v1/config` (`curvyRoutingUrl`). Zonder GraphHopper wordt een bochtige route de toeristische.
- Zoeken toont de afstand over de weg (Valhalla `sources_to_targets`, één verzoek voor alle resultaten).
- Startscherm liggend zonder overlappende panelen; laad- en tankstations als paneel onderin; voertuigsoort en stekkers als tegels; Mijn plaatsen sorteren door te slepen; paginatitels krimpen in plaats van af te breken.
- Aankomst: bij een elektrisch voertuig ook laadpunten in de buurt met een passende stekker.

### 2026-12-11 — Release 0.2.1: bochtige wegen in vier niveaus, geluidsknop met standen, melding in de statusbalk

- Bochtig is een eigen tab in de routekeuze en verschijnt alleen als de bochtige route echt anders loopt: minstens 20% over andere wegen (monsters om de 100 m, verder dan 60 m van de snelste) of 15% langer. Vier niveaus (licht, bochtig, zeer en extreem bochtig) als GraphHopper-`custom_model`: `distance_influence` plus lagere prioriteit voor grote wegen en hogere voor bochten. Het niveau wordt onthouden en omleiden houdt routetype en niveau aan.
- Bochtigheidsgetal: graden bocht per kilometer (om de 50 m, een afslag telt hoogstens 90°), getoond als "2,4× zo bochtig" ten opzichte van de snelste route.
- Android Auto: de bochtige route staat bij de routekeuze als hij anders loopt, met een knop "Niveau" om het niveau te kiezen. Gekozen routetypes gelden ook daar bij omleiden.
- Melding in de statusbalk met de volgende instructie en het pijltje, altijd in Brumi-paars.
- Geluidsknop wisselt tussen uit, alleen meldingen, kort, normaal en uitgebreid, met een tooltip naast de knop. Rijstrookbegeleiding aan/uit in het menu; met rijstroken in beeld zoomt de kaart verder in.
- Snapping: op een heen-en-terugweg springt het voertuig niet meer naar de andere rijrichting.
- Kleiner: zoeken op naam van een eigen plaats met kopjes "Mijn plaatsen" en "Zoekresultaten", rijstrookpijlen met één stam, cijfers in het titellettertype van Brumi, groter aankomstscherm en een compact recent-blok met "Meer".

### 2026-12-12 — Release 0.2.2: trajectcontrole met gemiddelde, controles vermijden, duidelijkere rijstrookpijlen

- Terug (knop of gebaar) schuift het scherm weg zoals de andere overgangen, in plaats van het te laten krimpen (de standaard voorspellende-terug-animatie van de navigatiebibliotheek).
- Menu Kaart en elke soort waarschuwing tonen een voorbeeld: een stukje kaart in het thema met de laadpaal, het tankstation of de melding zoals de kaart ze tekent (dezelfde themaslots). Uitgezet blijft de kaart leeg.
- Routekeuze opent altijd op een gewone route; Bochtig opent alleen via de tab. Bochtig is geen standaardroute meer in het menu; een eerder opgeslagen bochtige standaard telt als snelste.
- Geluidsvoorbeelden: elk niveau van gesproken instructies heeft een knop "Beluister …" die de voorbeeldzinnen uitspreekt; elke soort waarschuwing laat de gekozen toon horen, met de gesproken zin als die erbij hoort (dezelfde toon en zin als onderweg, via `HazardAlerts` en `VoiceSpeaker`).
- Voorbeelden kloppen met de kaart: dezelfde teksten als de echte kaart ("Vertraging +8 min", "Werkzaamheden · 1,2 km" met "tot vr 18:00"), markers op vaste plekken binnen het kaartje zodat ze ook op een smalle telefoon zichtbaar zijn. In de instellingen heet "Werk" voluit "Werkzaamheden" (de meldtegel houdt "Werk", daar past het niet).
- Werkvakken en afsluitingen als traject op de kaart: van begin tot eind over de weg in de waarschuwingskleur van het thema (gestreept, met een stip aan beide kanten), in de routekeuze en onderweg, met de lengte in het label. Nieuw `MapMark.Stretch` met eigen kaartlaag; volgt de instelling "Op de kaart tonen" per soort.
- Trajectcontrole: het traject staat als lijn op de kaart met een eigen melding "Einde trajectcontrole" aan het eind (zichtbaar tot je het einde voorbij bent); het begin toont de lengte ("Trajectcontrole · 4,2 km"). Ook in het voorbeeld in de instellingen.
- "Pech" heet in de instellingen, op de kaart en gesproken voluit "Voertuig met pech" (de meldtegel houdt "Pech").
- Waarschuwingstonen ronder en vriendelijker: lager register, elke noot zwelt zacht aan (S-curve van 22 ms, geen tik), een warme klank van twee licht ontstemde tonen met een zachte octaaf, en de noten klinken uit in elkaar in plaats van af te breken. Test: geen tik aan het begin, stil aan het eind.
- Menu: elke keuze met geluid (waarschuwingen, spraakinstructies, geluid bij te hard rijden) heeft rechts een luidsprekerknop om het vooraf te horen; een nieuw voorbeeld stopt het lopende. Terug naar de vorige menupagina komt uit waar je was, een nieuwe pagina begint bovenaan. "Klaar" staat onderaan, buiten het scrollende deel.
- Menu-opmaak: paginatitel groter met een kleinere terugknop; tussenkoppen in het titellettertype met meer ruimte erboven; uitlegtekst een maat groter.
- Rijstrookbegeleiding toont in het menu de instructiekaart van het thema met (of zonder) rijstroken. De instructiekeuze verdwijnt als gesproken instructies uit staan.
- Geluid bij te hard rijden gebruikt nu dezelfde ronde toon als de waarschuwingen in plaats van de systeempiep.
- Startscherm: kop "Recent" boven de laatste bestemming.
- Bochtige route: bochtigheid telt alleen nog de bochten van de weg zelf, niet het afslaan op kruisingen (ook niet als een hoek over twee meetpunten valt). Een bochtige route wordt alleen aangeboden als hij minstens 1,3× zo slingerend is als de snelste; een omweg door zijstraten van een bedrijventerrein (Hollandscheveld–Hoogeveen: 0,38×) is geen optie meer. Getoetst: Arnhem–Doetinchem 1,92×, Assen–Emmen 1,60×, Valkenburg–Vaals 1,64×.
- GraphHopper (nieuwe graaf nodig, `deploy/rebuild-curvy.sh`, ingepland 12-12 04:00): `urban_density` erbij; kleine straten in de bebouwde kom en lus- of U-vormige kleine straten (curvature < 0,6) zijn onaantrekkelijk voor bochtige routes. Getest op een NL-testgraaf: de lussen door Nobelstraat/Pascalstraat (Hoogeveen) verdwijnen; Arnhem–Doetinchem, Valkenburg–Vaals, Assen–Emmen en Nijmegen–Groesbeek blijven gelijk.
- Rijstrookpijlen: een rijstrook met meer richtingen is één pijl met een gedeelde steel en een aftakking per richting (klassiek en pixel), in plaats van losse pijlen over elkaar; ook in Android Auto. Losse pixelpijlen opnieuw getekend in dezelfde stijl; rijstrookvakjes krimpen mee in een smalle kolom (Pixel-RPG).
- Einde trajectcontrole: afsluitende toon (G5–E5–C5), bij spraak "Einde trajectcontrole. Je reed gemiddeld 97 kilometer per uur." en een samenvatting in beeld ("Einde trajectcontrole · gemiddeld 97 km/u (max 100)"); volgt de instelling van de trajectcontrole, te beluisteren op die instellingspagina. Alleen als het traject tot het einde gereden is.
- Gevaar-toon: rustig herhaalde dalende kleine terts (A5–F5, tweemaal) in plaats van een heldere kwart.
- Korte instructies: "Rechts afslaan" / "Links afslaan" zonder "nu"; ook rechtdoor, aanhouden en omkeren zonder "nu". Afritten houden "Nu afrit 12".
- Lijst met waarschuwingen: luidsprekerknop per soort voor de huidige instelling.
- Menu: teruggaan wacht tot de pagina volledig is opgebouwd voordat de scrollpositie wordt hersteld (de pagina groeit tijdens de animatie).
- Routeoverzicht: satellietknop rechtsboven; flitsers, politie en trajectcontroles (met lijn en einde) op de kaart, behalve in Duitsland en behalve soorten die niet op de kaart mogen.
- Nieuwe instelling "Flitsers en controles vermijden" (Route > Vermijden): de router sluit gevonden flitsers en controles op de route uit en plant opnieuw (hooguit vier rondes), hoe ver het omrijden ook is; geldt ook bij omleiden tijdens de rit. Nooit met Duitse gegevens. Bochtige routes (GraphHopper) houden er nog geen rekening mee.

### 2026-12-12 — Eigen Valhalla, live verkeer in de routes, officiële limieten, wekelijkse verversing

- Eigen Valhalla (NL, BE, LU, DE) in plaats van de openbare server van FOSSGIS: `deploy/build-valhalla.sh` bouwt de routegraaf met een bestand voor live verkeer, test een route in Nederland en Duitsland en zet de app daarna over (`ROUTING_URL` uit `.env`). Ingepland in de nacht van 12 op 13 december (01:00); mislukt het, dan blijft de openbare server in gebruik.
- Live verkeer in de routes: de server koppelt elk NDW-meetpunt op de snelweg (met het stuk weg tot het volgende meetpunt) aan de wegdelen van Valhalla en schrijft de gemeten snelheid in Valhalla's verkeersbestand (`traffic.tar`, in place) zolang het daar druk of file is (onder 70 km/u). De app vraagt routes met vertrektijd "nu" (`date_time` type 0), dus Valhalla rijdt om files heen en de reistijd bevat ze al. Getest op een Luxemburgse testgraaf: een snelweg op 10 km/u maakt de route 4 km korter via een andere weg; zonder `date_time` negeert Valhalla het verkeer.
- Geen dubbele vertraging: files die in Valhalla's verkeer zitten krijgen `routed` mee. De app telt voor een route met live verkeer alleen de vertraging bovenop wat de route al bevatte (stand bij het eerste verkeersbericht), ook bij omleidingsadvies en in het routeoverzicht.
- Officiële limieten van Rijkswaterstaat (WKD "Maximum snelheden", maandelijks, CC0): de server leest de rijks- en provinciale wegen uit de shapefile (73.102 wegvakdelen, 17.460 km), rekent RD om naar WGS84, koppelt ze via de eigen Valhalla aan OSM-wegen (meerderheid van de gekoppelde lengte, minstens 60%) en zet ze in de bestaande limiettabel (`/v1/limits/conditional`) als regels voor de hele dag ("100 van 6 tot 19, anders 130" wordt twee regels). Waar RWS een weg kent, vervangt het OSM. De app laat de vaste NL-dagregel weg waar RWS-regels gelden. Ook oudere apps krijgen zo de officiële limieten.
- Wekelijkse verversing (`update-data.sh`, systemd-timer woensdagnacht 02:00): nieuwe OSM-extracten, Valhalla (met verkeersbestand), GraphHopper en Photon worden naast de huidige gebouwd en daarna gewisseld. GraphHopper staat tijdens de run stil om binnen het geheugen te blijven.

### 2026-12-13 — Release 0.2.3: eigen Valhalla met live verkeer, routes en snelheden naar maat voor vrachtwagen, bus, camper en aanhanger

- Op verzoek van de opdrachtgever (buiten de oorspronkelijke v1-scope). Bij een voertuig in het menu vul je nu hoogte, breedte, lengte en gewicht in (bij een aanhanger of caravan van de hele combinatie); voor vrachtwagen en bus ook de asdruk, voor een vrachtwagen gevaarlijke stoffen (ADR). Alles is optioneel en blijft op de telefoon.
- Routes voor het voertuig dat je nu rijdt: een vrachtwagen rijdt met Valhalla's `truck`-kosten (vrachtverkeerverboden, maxheight/maxwidth/maxlength/maxweight/maxaxleload, ADR-beperkingen); onbekende maten tellen als de grootste Europese vrachtwagen (4 m, 2,55 m, 18,75 m, 40 t, 11,5 t asdruk). Een bus rijdt als bus; auto, bestelbus en camper blijven `auto`, met alleen de ingevulde maten (Valhalla houdt ook bij auto's rekening met hoogte, breedte, lengte en gewicht). Een camper of vrachtwagen valt dus niet onder "vrachtverkeer verboden".
- Reistijd op het tempo van het voertuig (`top_speed`): vrachtwagen en alles boven 3,5 t 80 km/u, bus 100, auto met aanhanger of caravan 90.
- Naar de routeserver gaan alleen soort en maten, nooit omschrijving of kenteken. Een gewone auto zonder maten stuurt niets mee.
- Bochtige routes (GraphHopper) kennen geen maten: met zo'n voertuig verschijnt het tabblad Bochtig niet en valt een bochtige omleiding terug op de toeristische route van Valhalla.
- Het routeoverzicht noemt het voertuig ("Voor DAF XF · 4 m hoog · 32 t"). Getest op de eigen Valhalla: Amsterdam–Utrecht als vrachtwagen 45 km / 57 min (auto 52 km / 51 min); een voertuig van 4,9 m hoog krijgt in Amsterdam en Utrecht een andere route.
- Snelheid per voertuig: onderweg geldt de laagste van de weglimiet en de wettelijke maximumsnelheid van het voertuig in dat land, op dat soort weg (snelweg, autoweg/2×2, overige wegen). Ook de snelheidswaarschuwing en het bord van de volgende limiet gebruiken die. Op de Autobahn zonder limiet ziet een vrachtwagen dus 80. Waarden (snelweg/autoweg/overig): NL aanhanger 90/90/80, boven 3,5 t 80, bus 80 (met Tempo 100: 100/100/80); DE aanhanger 80 (met Tempo 100: 100 op de snelweg), 3,5–7,5 t 80 (camper 100 op de Autobahn), boven 7,5 t of zwaar met aanhanger 80/80/60, bus 80 (met Tempo 100: 100/100/80); BE lichte combinatie als auto, 3,5–7,5 t 90, boven 7,5 t 90/90/60, bus 100/90/75; LU aanhanger, boven 3,5 t en bus 90/90/75. Duitsland bevestigd uit de StVO-tekst (§ 3 en § 18); de overige uit samenvattingen (Your Europe, ANWB) en nog te toetsen aan RVV art. 21, Wegcode art. 11 en Code de la route art. 139. Bestelbussen en campers tot 3,5 t tellen als auto, daarboven als voertuig boven 3,5 t (bevestigd door de opdrachtgever). Vinkje "Tempo 100" bij aanhanger of caravan (Duitsland 100 op de Autobahn) en bij een bus (100 km/u-keuring: NL en DE 100, BE 100 op de snelweg); zonder het vinkje 80 (BE 90).
- Het gewicht in het voertuig is het toegestane totaalgewicht (kentekenbewijs): daar gaan de snelheidsklassen naar, en voor gewichtsborden is het de veilige kant. Een vrachtwagen zonder gewicht telt als zwaarder dan 7,5 t.
- Gewicht en hoogte per rit voor vrachtwagens: het routeoverzicht toont "Deze rit: 27,5 t · 4 m hoog" met "Wijzig". Het werkelijke gewicht en de hoogte met lading gaan dan naar de route (gewichts- en hoogtebeperkingen) en blijven bewaard voor de volgende rit; de snelheidsklasse blijft het toegestane totaalgewicht volgen.

### 2026-12-13 — Tussenstops prettiger

- Aanleiding: feedback dat tussenstops toevoegen "een beetje onprettig" werkt. Gevonden en verbeterd:
- Een nieuwe tussenstop komt op zijn plek langs de route in plaats van altijd achteraan (geen heen-en-weer meer naar een latere stop).
- Plannen in twee stappen. Stap 1 "waarheen": bestemming, tussenstops (meteen in de lijst te sorteren door te slepen, weg te halen en toe te voegen) een regel "Voertuig · Wissel" om voor deze rit een ander voertuig (of geen) te kiezen, en bij een vrachtwagen "Deze rit"; de drie routes zijn al berekend en staan op de kaart, met "3 routes · 48–55 min · aankomst vanaf 09:18". Knop "Route kiezen". Zolang er gerekend wordt staat er "Routes berekenen…" met een lopende balk (`Busy`; stil in schermafdruktests, anders wordt de test nooit rustig). Stap 2 "welke weg": Snelste/Eco/Kortste, de tab Bochtig, actieradius en Start; terug brengt je naar stap 1. Bochtig opent alle vier de niveaus tegelijk en zet ze alle vier op de kaart. Tijdens de rit staan de stops in Menu → Tussenstops (gedeeld `StopsEditor`, slepen via `ReorderableRows`, ook gebruikt bij Mijn plaatsen).
- Een nieuwe stop of een geplande laad- of tankstop wordt ingevoegd waar de route hem passeert, zonder de eigen volgorde om te gooien.
- Kortste en Eco krijgen alleen een eigen keuze als ze minstens 5% korter zijn dan de snelste (`RoutePlanner.MIN_SAVING`); anders doet de snelste het. Aanleiding: een vrachtwagen Hoogeveen–Groningen kreeg als kortste een route dwars door Assen om 0,7 km op 61 km te winnen, en Eco werd voor de vrachtwagen 75 km en 91 min (Valhalla's truck-kosten met `use_distance` ≥ 0,25 geven een langere én tragere route). De A28 zelf was niet afgesloten voor deze vrachtwagen.
- Geen `top_speed` meer naar Valhalla. Vanaf een adres in Hoogeveen (niet vanaf het centrum) koos Valhalla met `top_speed` 80 voor auto én vrachtwagen 74 km via de N34 (85 min) in plaats van de A28 (62 km); zonder `top_speed` gewoon de A28. De snelheidsgrens van het voertuig (en 100 km/u voor Eco) gaat nu in de tijden: elk stuk dat sneller geteld was, duurt zo lang als die snelheid toelaat (`Route.capSpeed`). Dat raakte ook auto's met aanhanger en caravan. Geen Eco-route meer voor vrachtwagens.
- Basisroutes afgesteld met een testbank (`tools/route-bench`): 16 ritten in NL, BE, LU en DE, auto en vrachtwagen (40 t), ruim 1.900 routes. Per route gemeten via Valhalla's `trace_attributes`: afstand, tijd inclusief stops (stoplicht: helft stopt, 15 s gemiddeld; voorrang geven aan een grotere weg; afslagen; rotondes), aantal stops en brandstof (verbruik per snelheid plus de energie om na elke stop weer op te trekken: ½·m·v² / rendement). Uitkomst, t.o.v. Valhalla's snelste:
  - Snelste: Valhalla's eigen route blijft het best; ook met stops meegeteld won een alternatief in 1 van 32 ritten (12 s). Hogere afslagstraf maakte hem alleen trager.
  - Kortste: `use_distance` 0,9 + `maneuver_penalty` 30 in plaats van `shortest`: 8% korter dan de snelste en 6% trager, tegen `shortest` 10% korter maar 31% trager met 70% meer stops (slechtste rit 1,64× zo lang onderweg).
  - Eco: `use_distance` 0,6 (was 0,4), vrachtwagen ook `maneuver_penalty` 30: auto 3% minder brandstof, 2% trager. Eco is terug voor vrachtwagens (de eerdere rare routes kwamen door `top_speed`). Kortste en Eco tellen alleen als ze minstens 5% korter zijn.
  - Toeristisch: `use_highways` 0,2 + `maneuver_penalty` 30 (was 0,05): 14% snelweg in plaats van 1%, 49% in plaats van 64% langer onderweg, minder stops (16 in plaats van 18 per 10 km).
- Bevestiging na de nieuwe route: "Via Shell Breukelen · 6 min langer" of "… van de route gehaald · 4 min korter".
- Tussenstops staan met een speld op de kaart (telefoon en Android Auto).
- Bug: een tussenstop die werd toegevoegd terwijl er al een nieuwe route berekend werd, ging verloren; nu volgt er direct daarna nog een berekening.

### 2026-12-17 — Kaart: spelden, meldingen in de buurt en wegnummers (issues #53, #54, #55)

- Spelden voor vertrek, tussenstops en bestemming (#53), bij het plannen en onderweg: groen met een stip voor het vertrek, in de accentkleur met het volgnummer voor een tussenstop, rood met een vlag voor de bestemming. Nieuw themaslot `mapPin` (`MapPinParams`), zodat een thema de speld helemaal kan vervangen; `MapMark.Stop` is `MapMark.Pin` geworden en `tripPins()` maakt de rij spelden. Onderweg staat het vertrek op het begin van de oorspronkelijke route.
- Meldingen op wegen in de buurt (#54): alleen nog het icoon, zonder tekstkaartje (dat blijft voor meldingen op de eigen route), in de kleur van de soort: afsluiting rood, werkzaamheden oranje, file in de filekleur van de kaart. Naast afsluitingen en werkzaamheden komen nu ook files en ongelukken mee: de app vraagt `/v1/traffic/closures?…&jams=1`; oudere app-versies krijgen zonder `jams=1` hetzelfde als eerst (anders zouden ze files als groot kaartje tonen). Pech blijft van de kaart.
- Wegnummers in het schild van hun land (#55), met het Europese nummer (groen) ernaast: NL A rood, N geel; BE A, B en R wit, N blauw; LU A en B blauw, N rood, CR geel ("N 12", "CR 101"); DE Autobahn blauw, Bundesstraße geel. Het soort weg komt uit de routerelaties in de OpenMapTiles-kaart (`route_N_network`), Duitse wegen hebben die daar vaak niet en gaan op hun nummer ("A 4", "B 56"). Afritnummers op snelwegen (nummer zonder netwerk) krijgen geen schild. Kleuren zijn tokens (`MapPalette.roadShields`) met de kleuren van de echte borden als standaard; de schildvorm is een rekbaar afgerond plaatje dat de app bij het laden van de stijl toevoegt.

### 2026-12-17 — Liggend en Android Auto: volgende stap en snelheid links (issues #56, #57)

- Volgt een tweede instructie kort op de eerste, dan staat die in liggende stand en op Android Auto als eigen stap onder de instructie (#56): eigen pijl, "Daarna links" en "na 300 m · N410". Staand blijft het de smalle regel. Nieuw: `Instruction.thenDistanceMeters` (de afstand tussen beide instructies) en `InstructionParams.prominentThen`; het standaard- en het nachtthema tonen hem, andere thema's mogen hem negeren.
- Maximumsnelheid, huidige snelheid en de ingeklapte instructie staan liggend en op Android Auto links, direct boven de aankomsttijd (#57); rijstroken en meldingen staan ernaast. Alles houdt zijn vaste plek: laten een instructie en een waarschuwing samen te weinig ruimte, dan valt eerst het vervolg van de instructie weg (`InstructionParams.showNext`) en daarna de aankomsttijd (wens opdrachtgever: liever iets weglaten dan elementen laten verspringen).
- Nachtthema: de aankomstkaart in liggende stand had de tijden en knoppen naast elkaar en brak "+2 min" letter voor letter af; nu de tijden boven en de knoppen eronder.

### 2026-12-17 — Aankomsttijd, straatnaam, gesproken aankomst en 3D-kaart (issues #58, #59, #60, #61)

- Resterende tijd (#58): uit de geplande tijd per stuk route dat nog komt (plus het deel van het huidige stuk) in plaats van het aandeel van de afstand maal de totale tijd. Daardoor tellen de langzame straten aan het eind als langzaam; eerder stond de laatste minuten in de stad "0 min" in beeld. Afgerond naar boven: zolang je rijdt nooit 0 min. Per update herberekend.
- Huidige weg onderin (#59): nummer en naam van de weg waarop je rijdt ("N371 · Hoogeveenseweg", "A28", "Stationsweg"), uit de straatnamen van Valhalla en GraphHopper (`RouteManeuver.streetNames`, `roadLabel`); afrit- en richtingborden tellen niet als weg. Staand gecentreerd boven de aankomstkaart, liggend en op Android Auto naast de aankomstkaart. Nieuw themaslot `roadName`.
- Gesproken aankomst (#60): "Je nadert je bestemming" in plaats van "Je bestemming ligt voor je", "…, daarna bereik je je bestemming" in plaats van "…, daarna je bestemming". Met de kant van de weg als Valhalla die weet (`RouteManeuver.side`, manoeuvretypes 5 en 6): "Je nadert je bestemming, aan de linkerkant" en "Je hebt je bestemming bereikt. Je bestemming ligt aan de linkerkant."
- 3D-kaart (#61): Menu → Kaart → "Gebouwen in 3D". Gebouwen staan op hun echte hoogte (OpenMapTiles `render_height`) in de gebouwkleur van het thema, dag en nacht, boven de wegen en onder de route; tijdens het rijden kantelt de kaart iets verder (55° in plaats van 45°), en ook de vrije kaart (start, aankomst, auto zonder rit) kantelt dan 45°: recht van boven zie je geen 3D. Gebouwen staan vanaf zoom 14 op volle hoogte (eerst 15,5, waardoor ze op de snelweg plat bleven). Werkt ook op Android Auto. `MapPalette.buildings3d` en `ThemeSpec.with3d()`, net als de satellietkaart.

### 2026-12-17 — Release 0.2.4: plannen in twee stappen, spelden, wegnummers, meldingen in de buurt, 3D-kaart

- Bevat de vier secties hierboven sinds 0.2.3: tussenstops en plannen in twee stappen met betere basisroutes (PR #52), kaartspelden, meldingen in de buurt en wegnummers (#62, issues #53–#55), liggend en Android Auto (#63, issues #56–#57), aankomsttijd, straatnaam, gesproken aankomst en 3D-kaart (#64, issues #58–#61). Server: `/v1/traffic/closures` geeft met `jams=1` ook files en ongelukken (al uitgerold).

### 2026-12-18 — Themaronde: alle functies in elk thema, leesbaarheid, werkzaamheden aantikken, meldingsgeluiden per thema

- Elk thema toont nu de volgende stap ("Daarna rechts · N201") onder de instructie, ook nacht, steampunk, neon en pixel; retro arcade heeft een afslagpijl op het notitiebriefje. Nacht, steampunk en cyberpunk hebben de knoppen geluid, centreren, tussenstop, parkeren en laden; pixel-RPG en retro arcade kunnen de instructie inklappen en tonen de huidige weg, met dezelfde extra acties (RPG in het commandomenu).
- Kaartmarkeringen per thema tonen het icoon en de kleur van het soort melding (werkzaamheden, file, afsluiting, flitser) in plaats van overal een flitser; de dubbele tekst "FLITSER Flitser" in de neonthema's is weg.
- Iconen in themastijl: per thema lijndikte, lijnuiteinden en hoeken (`iconStyle`), schetsiconen voor potloodschets, krijtbord, stoepkrijt, scrapbook en schatkaart, en stiklijnen voor borduurgaren en denim.
- Voorbeeld in Menu → Instructies: de afslag met daarna de volgende stap.
- Leesbaarheid: in alle thema's minstens 4,5:1 voor instructietekst, de "daarna"-regel, de stopknop en grijze tekst (de test eist dat nu). Waar de route op de weg wegviel krijgt hij een eigen rand (`routeCasing`). Afstanden en snelheden in een leesbaar cijferlettertype bij art nouveau, kalligrafie, halloween, zomer en tattoo.
- Werkzaamheden en afsluitingen op de vrije kaart zijn aan te tikken: een blad met weg, gevolg, lengte, sinds, tot en afstand. De server geeft daarvoor `start` en `lengthMeters` mee (nog uit te rollen).
- Meldingsgeluiden opnieuw opgebouwd, met lagen, ruimte en echo en gelijke luidheid. Elk thema heeft een eigen klankkleur (`sound`): chiptune voor pixel-RPG, arcade voor retro arcade, kerstballen en sleebelletjes voor kerst, theremin voor halloween, stoomfluit voor steampunk, synthwave voor de neonthema's, vuurwerk voor oud en nieuw, scheepsbel voor schatkaart, enzovoort (22 klankkleuren).

### 2026-12-18 — Bevindingen van de testronde opgelost

- Heel Duitsland hoort bij de regio (tot de Alpen, 47,2° NB): in München, Stuttgart en Freiburg werd eerst vanuit Utrecht gepland.
- Android Auto: na aankomst stapelden de aankomstschermen zich op bij elke verkeersupdate; nu één. Het instrumentenpaneel toont de weg waarop je rijdt in plaats van de weg na de afslag. Auto's zonder meldingen (Car API onder 5) krijgen omleidingsadvies en vragen als scherm met twee knoppen.
- Route plannen: een oudere berekening kan een nieuwere niet meer overschrijven (snel stops wijzigen); flitsers en vertraging horen altijd bij de juiste route. Bochtig toont bij een fout "Geen bochtige route gevonden" in plaats van eeuwig te laden. Andere routes zijn op de kaart aan te tikken.
- Startpunt: een systeempositie ouder dan 10 minuten geldt als oud; komt de eerste echte positie meer dan 300 m verderop binnen, dan worden de routes opnieuw gepland.
- Zonder netwerk: één melding dat een nieuwe route nu niet lukt, daarna stil opnieuw proberen na 20, 40 en 60 s. Naast de route worden de afslagen van de oude route niet meer uitgesproken.
- Een rit die Android op de achtergrond afsluit, is na het openen te hervatten (alleen de bestemming, alleen op het toestel).
- Een tussenstop waar je langs reed: "Tussenstop … overslaan?" met Overslaan of Erheen.
- Omleidingsadvies rekent met de tijd per stuk route (zoals de aankomsttijd) en staat op de plek van de aankomstkaart, zodat snelheid en huidige weg op hun plek blijven. Pixel-RPG: daar vervangt het de ritkaart; retro arcade: midden in beeld.
- Geen vraag over laden of tanken vlak voor een afslag. Twee recente bestemmingen op het startscherm. Pixel-RPG: het commandomenu is ingeklapt ("► Acties"). De knoppen van het omleidingskaartje breken niet meer midden in een woord (onder elkaar in een smalle kaart).
- Server uitgerold: afsluitingen en werkzaamheden met `start` en `lengthMeters`.

### 2026-12-18 — Zoekdienst, spraakzoeken en rotondes

- Zoeken gaf een 502: na de data-update van 16 december kwam Photon niet terug (`docker compose start` deed niets). Weer gestart; `update-data.sh` gebruikt nu `up -d` en brengt zoeken en bochtige routes aan het eind altijd omhoog. Op de server gezet.
- Spraakzoeken: vindt het zoeken na het inspreken precies één plaats (Mijn plaatsen meegeteld), dan wordt die meteen gekozen.
- Rotonde: de instructie "neem de 2e afslag" bleef alleen staan tot de ingang van de rotonde. Nu blijft hij staan tot de afslag genomen is (Valhalla: het punt van "verlaat de rotonde"; GraphHopper: het eind van het rotonde-interval), met de afstand tot de afslag.
- Gesproken afstanden in vijftigtallen onder 500 m en honderdtallen daarboven ("over 150 meter"), en de melding begint net vóór die afstand (1,5 s rijden), zodat de genoemde afstand klopt. Eerder kwam "over 200 meter" pas bij 160 m.
- Aankomst bij normaal en uitgebreid: "Je bent gearriveerd bij <naam of adres>. Je bestemming bevindt zich aan de linkerkant." Kort houdt de korte zin.
- Straatnaam onder de kaart: na een rotonde of een oprit staat de weg waar je op uitkomt er, niet de (naamloze) rotonde of oprit.

### 2026-12-18 — Coderonde: stabiliteit, lekken en grootte

- **Grootte:** de release-APK gaat van 56,5 naar 28,3 MB. De release bevat alleen nog ARM-code (de x86-bibliotheken van MapLibre zijn alleen voor emulators; de debugbuild houdt ze). Het ongebruikte lettertype Inter (876 kB) is weg en de overige lettertypen zijn ingekort (7,8 → 5,4 MB).
- **Lettertypen:** elk lettertype in `core-theme/src/main/res/font` is ingekort tot Latijnse letters (ook Duits, Frans), leestekens, pijlen en symbolen, zonder hinting, met `python tools/subset-fonts.py <bronmap> <doelmap>` (fontTools). Een nieuw lettertype eerst zo inkorten.
- **Netwerk:** verzoeken zijn echt af te breken: een zoekopdracht die door de volgende letter wordt vervangen, of een scherm dat sluit, laat het oude verzoek niet meer doorlopen.
- **Vangnet:** de rit, de auto-koppeling, de melding en het ophalen van de instellingen bij de start vangen een onverwachte fout op en loggen die, in plaats van de app tijdens het rijden te laten crashen.
- **Instellingen:** een beschadigd of onleesbaar instellingenbestand geeft de standaardinstellingen in plaats van een crash bij elke start; dezelfde instellingen worden niet dubbel verwerkt.
- **Lekken en geheugen:** de updatedownload sluit altijd zijn verbinding en ruimt een mislukte installatie op; een half aangemaakt geluidsspoor wordt vrijgegeven; alleen de geluiden van het actieve thema blijven in het geheugen (eerder tot ca. 1 MB per ooit gehoorde stijl); het ophalen van limieten en rijstroken voor een vervangen route stopt; de meldingsdienst start nooit twee keer dezelfde updates.
- **Spraak:** start de tekst-naar-spraak niet, dan probeert de app het bij de volgende zin opnieuw in plaats van voorgoed stil te blijven.
- **Kaart:** de lijnen van trajecten worden alleen opnieuw naar de kaart gestuurd als ze echt veranderen, niet bij elke positie.
- **Privacy:** de ritgeschiedenis op het toestel houdt hooguit de laatste 200 bestemmingen (zoveel als het geschiedenisscherm toont).

### 2026-12-18 — Release 0.2.5: thema's overal compleet, testbevindingen, coderonde (APK 56 → 14 MB), Retro-pc

- **Menu:** terug uit een subpagina (bijvoorbeeld "Over") staat het menu meteen op de plek waar je was, zonder eerst bovenaan te beginnen en te verspringen. Elke menupagina houdt zijn eigen scrollpositie; een pagina die je opnieuw opent begint bovenaan.
- **Opgeruimd:** de lege modules `data-routing`, `data-search`, `data-traffic`, `data-reports` en `data-speed` zijn weg.
- **Material 3 eruit:** de app gebruikte er alleen nog tekst, een voortgangsbalk en de drukrimpeling van; die staan nu in `core-theme` (`components/Basics.kt`). Kleiner en geen tweede themasysteem naast `ThemeSpec`.
- **ProGuard:** de regel die alle companion-objecten van de app bewaarde is weg; alleen wat kotlinx.serialization nodig heeft blijft.
- **Grote bestanden gesplitst:** het menu in pagina's (`MenuDisplay`, `MenuVehicles`, `MenuPlaces`, `MenuWarnings`, `MenuOtherPages`, `MenuParts`), de standaardonderdelen in `DefaultHud`, `DefaultMapParts` en `DefaultNotices`, de ritlogica uit `LiveNavigation.kt` naar `NavigationRun.kt` en de routeplanning naar `RoutePreviewViewModel.kt`.
- **Gedeelde hulpjes in `core-model`:** `GeoPoint.offset`, `GeoPoint.fractionAlong` en `GeoPoint.METERS_PER_DEGREE` vervangen vijf eigen berekeningen met twee verschillende constanten; `String.capitalized()` vervangt vijftien kopieën.
- **Instellingen** worden één keer gelezen en gedeeld met alle schermen en diensten in plaats van per luisteraar opnieuw.
- **Eén HTTP-client** voor de hele app (ook het openen van gedeelde links), met één verbindingspool.
- **Auto:** de routekeuze wordt teruggevonden op de route zelf in plaats van door twee routes punt voor punt te vergelijken.
- **Native bibliotheken gecomprimeerd** in de APK: de download is kleiner, de geïnstalleerde app iets groter (Android pakt ze bij installeren uit).
- **Screenshottests:** bij opnemen wordt een referentie pas bewaard als twee tekeningen met verse lettertypen gelijk zijn, zodat een verdwaald lettertype van Robolectric geen referentie meer wordt.
- **Thema Retro-pc** vervangt Neon-glasbuizen (dat slecht leesbaar was: donkere tekst op fel roze met scanlijnen). Dag: grijze vensters, zwarte randen met harde schaduw, marineblauwe titelbalken en petrol bureaublad. Nacht: DOS-scherm, zwart met groene tekst en amber voor wat actief is. Pixelify voor koppen, DotGothic voor tekst, VT323 voor cijfers, pixel-iconen. Wie Neon-glasbuizen gekozen had, krijgt Retro-pc. `tools/gen_themes.py` slaat Neonbuizen over.

### 2026-12-19 — Retro-pc: geluiden van de pc-speaker

- Nieuwe klankkleur `pcspeaker` ("Pc-speaker") voor het thema Retro-pc: een harde blokgolf zonder galm of echo, korte stiltes tussen de tonen (de speaker kon maar één toon tegelijk), een snelle triller een kwint hoger bij de helderste meldingen (flitser, ongeluk, te hard in een traject) en de dunne klank van het kleine luidsprekertje (geen bas). Elke melding houdt haar eigen motief. Alleen de allereerste toon zwelt in een paar milliseconden aan, zodat de autoluidsprekers niet tikken.
### 2026-12-19 — Parkeren bij winkels, zoeken op de dichtstbijzijnde

- **Parkeren voor de deur:** een rit naar een winkel, restaurant, kantoor of andere plek om naar binnen te lopen eindigt op een parkeerterrein binnen 250 m, niet meer op de dienstweg achter of onder het pand (de Jumbo in Hoogeveen: de route eindigde op de bevoorradingsweg in de Tamboerpassage, nu op parkeerplaats Markt Zuid, 70 m verderop). De speld en de bestemming blijven de winkel; de route stopt op het parkeerterrein. Een parkeerterrein met de naam van de winkel gaat voor, daarna het dichtstbijzijnde; terreinen voor personeel, bewoners of klanten van een andere zaak niet. Zonder parkeerterrein in de buurt, of als zoeken mislukt, gaat de route naar de winkel zelf, zoals eerst.
- Of een bestemming zo'n plek is, vraagt de app bij het plannen aan de zoekserver (het object precies op dat punt: winkel, horeca, kantoor, zorg; geen tankstation, laadpaal, parkeerterrein of adres). Dat werkt dus ook voor recente bestemmingen, mijn plekken en gedeelde links. Bij omrijden blijft het hetzelfde parkeerterrein.
- Instructie bij aankomst: "Parkeren: Markt Zuid"; gesproken "Je nadert de parkeerplaats" en "Je bent bij parkeerplaats Markt Zuid. Jumbo ligt op 70 meter lopen."
- **Zoeken:** twee zoekopdrachten tegelijk, een landelijke (vindt steden en bekende plekken) en een rond je eigen locatie (ongeveer 20 km, vindt de filialen om de hoek). De resultaten staan op hoe goed de naam overeenkomt en daarbinnen op afstand vanaf je locatie: "Jumbo" geeft eerst de Jumbo in Hoogeveen, dan Zuidwolde, Slagharen, Beilen; "Utrecht" geeft nog steeds eerst de stad, niet de Utrechtselaan in Stadskanaal. Tot 15 resultaten in plaats van 10.

### 2026-12-21 — Rijbevindingen: scherm aan, vloeiend volgen, zoom, rijstroken bij knooppunten

- **Scherm blijft aan** zolang de rit op de telefoon in beeld is; het ging tijdens het rijden uit (de app hield het scherm nergens aan).
- **Vloeiend volgen na centreren:** na het verschuiven van de kaart en "centreren" bleef de kaart in de inhaalstand hangen, omdat elke nieuwe positie de lopende camerabeweging afbrak en alleen een afgemaakte beweging die stand beëindigde. Het voertuig sprong daardoor van positie naar positie. Nu eindigt het inhalen ook als de volgende positie de beweging overneemt.
- **Zoom op snelheid, verder uit op de snelweg:** van 17 in de stad naar 14,6 bij 130 km/u (was 15,1), op de snelweg nog 0,4 verder uit (14,2 bij 130). Vlak voor een afslag (250 m, op de snelweg 600 m in plaats van 800 m) iets dichterbij.
- **Geen inzoomen meer voor rijstroken:** de kaart tekent geen rijstroken, dus het inzoomen tot 18,2 zodra de rijstrookaanwijzing verscheen liet alleen minder van de weg zien.
- **Rijstroken bij knooppunten:** ligt er vóór de afslag nog een andere splitsing met rijstrookgegevens, dan toont de aanwijzing eerst de stroken voor die splitsing en pas daarna die van de afslag. Bij knooppunt Heerenveen (vanaf Wolvega naar de A7 richting Joure, klaverblad zonder weefvakken) stond 1500 m vooraf al "rechterstrook" voor de lus naar Joure, terwijl 675 m eerder de rechterstrook de uitvoeger naar Groningen is. Nu: eerst "blijf op de linker twee stroken", na de uitvoeger naar Groningen "rechterstrook".

### 2026-12-22 — Rijstroken op de kaart

- **Eigen rijstrookweergave:** de kaarttegels kennen geen rijstroken (elke weg is één lijn), dus inzoomen alleen liet nooit stroken zien. Nu tekent Brumi bij een rijstrookaanwijzing de weg voor de splitsing zelf als stroken naast elkaar: wegdek, kantstrepen, onderbroken strookstrepen, de te nemen stroken oplichtend in de routekleur, en de routelijn die vanuit het midden naar de strook schuift die hij volgt (bij een afslag rechts de rechtste aanbevolen strook, links de linkse, anders de middelste). Alles in meters op de grond (3,5 m per strook), dus het groeit mee met de zoom als de weg; pas vanaf zoom 15 zichtbaar. Kleuren uit het kaartpalet van het thema (`LaneLayers` in `core-map`).
- Het stuk weg met stroken loopt vanaf 120 m (snelweg 300 m) vóór de splitsing, nooit achter de auto, tot 25 m erna. De routelijn ligt op de hartlijn van de rijbaan; op snelwegen (aparte rijbanen) klopt dat met de stroken, op een weg met verkeer in beide richtingen op één rijbaan liggen de getekende stroken iets te veel naar links.
- **Inzoomen voor rijstroken weer terug, maar later:** pas als de splitsing dichtbij is (stad 150 m, snelweg 350 m) tot zoom 18 (snelweg 17,4, meer weg vooruit), geleidelijk vanaf het dubbele van die afstand in plaats van in één sprong.

### 2026-12-22 — Rijstroken netjes aansluitend, wegnummers, alternatieven onderweg, Pixel-RPG en Retro-arcade

- **Rijstroken op de kaart sluiten aan:** de weg werd ineens breder en de routelijn smaller, en het stuk met stroken kromp mee met de auto ("de weg opeten"). Nu groeit het wegdek vanuit de gewone wegbreedte in 50 m geleidelijk uit tot alle stroken en loopt het na de splitsing weer in tot de routelijn; de routelijn houdt overal dezelfde breedte en schuift in 80 m naar zijn strook en na de splitsing terug. Het stuk weg ligt vast (vanaf 120 m, snelweg 300 m vóór de splitsing) en blijft na de splitsing staan tot het ver achter de auto en uit beeld is (stad 150 m, snelweg 350 m). Wegdek en stroken zijn vlakken in plaats van brede lijnen.
- **Verder inzoomen bij rijstroken:** tot zoom 18,6 in de stad en 18 op de snelweg (was 18 en 17,4); na de splitsing even geleidelijk weer uit.
- **Wegnummers:** één schildje per weg in plaats van een nationaal en een Europees naast elkaar, met het nummer dat ter plekke gebruikt wordt: in Nederland, Duitsland en Luxemburg het nationale (A28, A 4), in België het E-nummer (E40). Op Nederlandse snelwegen ontbreekt in de kaartdata vaak de A-relatie (alleen het E-nummer of niets); het nummer komt dan uit de `ref` ("A28", "N33"). Schildjes staan verder uit elkaar (van 300 px ver uitgezoomd tot 1400 px dichtbij, was overal 320).
- **Alternatieve routes onderweg:** naast het omrijadvies bij file kijkt de app nu elke 5 minuten (niet vlak voor een afslag, en alleen met nog meer dan 5 km te gaan) of er een duidelijk betere route is: minstens 3 minuten en 5 % sneller, of minstens 3 km en 10 % korter zonder meer dan een minuut langzamer. Een route die grotendeels de huidige is, telt niet; als de routeserver die teruggeeft, is zijn tijd de maatstaf, zodat beide met dezelfde server en hetzelfde verkeer vergeleken worden. Het advies toont "4 min sneller via N33", "6 km korter via N33" of allebei, en de andere route staat op de kaart zolang het advies er is. Afgewezen: 5 minuten niet opnieuw. Werkt ook zonder verkeersdienst (`AlternativeAdvice` in `core-navigation`).
- **Pixel-RPG:** het opvouwbare actiemenu ("► ACTIES") is vervangen door knoppen met iconen zoals in de andere thema's (melden, tussenstop, parkeren/laden, geluid, centreren, menu) in de pixelstijl, met Stop eronder.
- **Retro-arcade:** de minikaart linksonder is weg; liggend staat de straatnaam daar in plaats van midden in beeld. De gekozen geluidsinstelling verschijnt naast de geluidsknop in plaats van eronder, zodat de knoppen niet meer verspringen.

### 2026-12-22 — Minder dataverkeer en serverbelasting (issue #71)

- **Compressie van server naar app:** de proxy (`deploy/Caddyfile`) comprimeert nu ook de antwoorden van Valhalla, GraphHopper en Photon met gzip. Gemeten op de server: een route van 150 km gaat van 145 kB naar 29 kB, de wegdeelgegevens voor snelheidslimieten van 538 kB naar 34 kB. De Brumi-server deed dit al. Werkt pas na uitrol op de server.
- **Compressie van app naar server:** routes die de app naar de Brumi-server stuurt (verkeer, meldingen, laadpunten langs de route) gaan gzipped als ze groter zijn dan 1 kB; 7,4 kB wordt 5,3 kB. De huidige server begrijpt dat al. Valhalla weigert gecomprimeerde verzoeken (getest: fout 400), dus die blijven zoals ze zijn.
- **Live verkeer elke 5 minuten** in plaats van elke minuut: files, matrixborden, afsluitingen en de verkeerslaag. Bij een nieuwe route meteen, na een mislukt verzoek na een minuut opnieuw. Meldingen van gebruikers (flitsers, gevaar) blijven elke minuut. Matrixborden op de eerstvolgende 10 km komen wel elke minuut, met een eigen licht verzoek (`POST /v1/traffic/signs`, werkt na uitrol op de server). NDW ververst de borden zelf ook één keer per minuut, dus een open verbinding (websocket) zou weinig sneller zijn. Zonder dat verzoek (oudere server) zijn ze hooguit ongeveer 6 minuten oud.
- **Alternatieven elke 10 minuten, voor het hele stuk vooruit:** de app plant vanaf de huidige plek en vanaf de plekken waar de auto over 5 en 10 minuten is (tot de volgende tussenstop), elk met twee alternatieven. Alle routes die echt helpen worden bewaard met de plek waar ze de route verlaten (één per knooppunt, de beste) en elk apart aangeboden, 3 minuten (minstens 2 km) tot 40 seconden (minstens 500 m) ervoor. Een aangeboden route komt op dezelfde plek niet terug. Het verkeer wordt alleen opgevraagd voor routes die zonder file al beter zouden zijn. Bij een nieuwe of groeiende file zoekt de app meteen, anders ook hooguit elke 10 minuten.
- `Route.part` en `Route.joined` (`core-model`) knippen een route af en plakken een later beginnende route eraan; `AlternativesAhead` (`core-navigation`) houdt bij wat wanneer aangeboden wordt.
- **Verkeer langs de route zuiniger op de server:** meldingen buiten het gebied van de route worden overgeslagen, en de dichtstbijzijnde plek op de route wordt eerst op een platte kaart gezocht en alleen daar precies gemeten. Zelfde uitkomst (test met een kronkelende route). Werkt pas na uitrol op de server.

### 2026-12-22 — Zelf kiezen wat er op de kaart staat

- **Menu → Kaart** heeft nu voor elk onderdeel een schakelaar: laadpalen, tankstations, files en drukte, meldingen op de route, wegwerk en afsluitingen naast de route, matrixborden, nieuwe snelheidslimieten, rijstroken op de weg, wegnummers, straatnamen, plaatsnamen, strepen op de weg, gebouwen (en of ze in 3D staan) en versieringen van het thema. "Alles weer tonen" zet alles terug.
- Route, eigen voertuig en vertrek, tussenstops en bestemming blijven altijd staan.
- Het gaat alleen over de kaart: waarschuwingen in beeld en geluid blijven, en zijn per soort in te stellen bij Waarschuwingen. Wat daar "niet op de kaart" is, blijft ook van de kaart.
- Geldt op elk scherm met een kaart, op de telefoon en in Android Auto (`MapItem` in `core-model`, `LocalMapHidden` in `core-map`). Een thema bepaalt hier niets over.

### 2026-12-22 — Serverupdate geplaatst

- Compressie van routes en zoekresultaten, het lichte verzoek voor matrixborden en het zuinigere verkeersverzoek staan op de server. Gemeten daarna: een route met twee alternatieven gaat van 75 kB naar 18 kB, en verkeer langs een route van ruim 100 km kost 0,1 tot 0,2 seconde (was ongeveer 2,4).

### 2026-12-22 — Release 0.3.0: rijstroken op de kaart, alternatieven onderweg, zelf kiezen wat er op de kaart staat

- Bevat de secties hierboven sinds 0.2.5 (PR #69). De app is verder gelijk aan testversie 0.2.6-test6; de server is al bijgewerkt. Daarbij de pc-speakergeluiden voor Retro-pc (PR #68); die zijn dezelfde dag alsnog aan 0.3.0 toegevoegd, met een nieuwe build onder hetzelfde versienummer.

### 2026-12-22 — Matrixborden van de weg ernaast

- Bevinding op de Waterloolaan in Groningen: bij vertrek stond het matrixbord van de N7 in beeld ("max 80"). De route loopt eerst over de Maximaweg, naast de N7, en borden binnen 30 m van de route telden mee.
- **Server:** borden tellen alleen binnen 12 m van de route (`SIGN_CORRIDOR`). Gemeten op negen lange routes: borden boven de eigen snelweg liggen op enkele meters (mediaan onder 1 m), alles boven 12 m hoorde bij een weg of rijbaan ernaast. Werkt pas na uitrol, dan ook voor bestaande apps.
- **App:** borden tellen alleen waar de route over een snelweg, autoweg of op- of afrit gaat (`SpeedProfile.signsAt`). Op een gewone straat komt er geen bord, toon of limiet van een matrixbord in beeld, ook niet kort na het verlaten van de snelweg.

### 2026-12-22 — Geluid uit is echt stil

- Bevinding: met het geluid uit klonk toch de toon van een matrixbord. "Uit" betrof alleen de gesproken instructies; tonen, de te-hard-pieptoon en gesproken flitsmeldingen gingen door.
- Met het geluid uit (knop op de kaart of schakelaar in het menu) maakt een rit nu geen enkel geluid meer. Waarschuwingen in beeld blijven. Wie alleen waarschuwingen wil horen kiest "Alleen meldingen".
- De knop meldt nu "Geluid uit" in plaats van "Geen gesproken instructies"; de schakelaar in het menu heet "Geluid en gesproken instructies".
- De krappere marge voor matrixborden (sectie hierboven) staat op de server; nagemeten: de borden van de N7 zijn weg van de route uit de bevinding, die op de snelwegen staan er nog.

### 2026-12-22 — Bevindingen A28: snelheidslimiet, roodlichtflitser en matrixbord

- **Snelheidslimiet bij knooppunt Lankhorst:** 's avonds stond er vanaf het knooppunt ruim 1,8 km 100 en pas daarna 120. De gegevens van Rijkswaterstaat geven daar een vaste 100 zonder tijden, met een eigen betrouwbaarheid van 50 %. De import las dat veld niet en liet de waarde winnen van OpenStreetMap, dat wel 120 van 19:00 tot 6:00 heeft. Limieten waar Rijkswaterstaat zelf niet zeker van is, vervallen nu; daar geldt OpenStreetMap. Het gaat landelijk om ongeveer 170 km rijksweg met een vaste 100. Werkt pas na uitrol en opnieuw koppelen op de server, dan ook voor bestaande apps.
- **Roodlichtflitser op de snelweg:** de flitser op de oprit bij afslag 22 staat 31 m van de A28 en telde mee (marge 40 m). Een roodlichtflitser telt nu tot 20 m van de route (server; 99 % staat binnen 15 m van de eigen weg), en de app laat hem weg waar de route over een doorgaande snelweg loopt.
- **Tekst onder het matrixbord:** "Voeg rechts in" is vervangen door welke strook dichtgaat: "Linkerrijstrook gesloten" of "Rechterrijstrook gesloten", bij een kruis en ook al bij de pijl ervoor. Een maximumsnelheid staat er nog steeds bij.

### 2026-12-22 — Rijstroken en zoom bij knooppunt Hattemerbroek

- Bevinding, van de A28 uit Zwolle naar de A50 richting Apeldoorn: de rijstroken op de kaart versprongen en de kaart zoomde vreemd in en uit.
- **Rijstroken:** de kaartgegevens herhalen de rijstroken van een splitsing op de weg ernaartoe (hier 1,0 km en 800 m ervoor). De app zag dat als aparte knooppunten en tekende ze drie keer, telkens verderop. Ze staan nu alleen bij de splitsing zelf (`LanePoint.junction`). Volgt kort daarna een tweede splitsing (hier na 760 m), dan blijven de eerste rijstroken staan tot de tweede dichterbij is.
- **Zoom:** de routeserver rekent een verbindingsweg niet als snelweg, dus halverwege het knooppunt gold de zoom voor in de stad. Van snelweg naar snelweg telt de verbindingsweg nu als snelweg, en tussen twee splitsingen kort na elkaar telt de dichtstbijzijnde.

### 2026-12-23 — Plekken op de kaart en ringwegen

- **Plekken op de kaart:** Menu → Kaart → "Andere plekken" heeft een schakelaar per soort: bezienswaardigheden, parkeerterreinen en garages, eten en drinken, hotels en campings, winkels, sport en vrije tijd, stations en haltes, zorg, bank/post/politie/gemeente en toiletten. Bezienswaardigheden en parkeren staan standaard aan, de rest uit. Laadpalen en tankstations houden hun eigen schakelaar.
- Ze komen uit de kaartdata zelf (OpenFreeMap, geen serverwijziging) en zijn er vanaf zoomniveau 14; kleinere plekken volgen op 15 en 16. Met naam als die bekend is en er ruimte voor is. De meeste parkeerterreinen hebben geen naam en krijgen dichtbij alleen het icoon. De kaartdata zegt niet of een parkeerterrein openbaar is.
- Ze liggen onder de route en wijken voor straatnamen, plaatsnamen en wegnummers. Icoon en kleuren komen uit het thema (`PoiKind` in `core-model`, `PoiLayers` in `core-map`); nieuwe iconen `sights`, `services` en `toilet` in beide iconensets. Geldt ook in Android Auto.
- **Ringwegen:** het wegnummer toont nu ook de ring, zoals op de borden: "RING" op een wit bord met het rode of gele nummer erin (RING A10, RING N7, in Eindhoven Randweg N2), en voor een ring binnen de stad "RING" in het witte spoelvormige veld van de stadsroutes, los (Leeuwarden) of naast een nummer (Zwolle, N35). Bron voor de vorm: Richtlijnen Bewegwijzering van Rijkswaterstaat. Belgische ringen hebben al een eigen nummer (R0). Een ringweg gaat voor op zijn op- en afritten, die in de kaartdata alleen het nummer hebben.

### 2026-12-23 — App-icoon in de stijl van het thema

- Elk thema heeft een eigen app-icoon: de b van Brumi met de pijl, in de kleuren en stijl van het thema (pixels, stiksel, neon, krijt, stripboek enzovoort). Het icoon op het startscherm volgt het gekozen thema. Uit te zetten bij Menu → Weergave → Thema; dan blijft het standaardicoon staan.
- Het icoon wisselt zodra de app uit beeld gaat, niet tijdens een rit: Android sluit een scherm dat met het verdwijnende icoon geopend was. Na een wissel staat de app daarom één keer niet in de lijst met recente apps.
- **Techniek:** Android wil elk icoon als vast onderdeel van de app. Het ontwerp staat als `appIcon` in het themapakket; `python tools/app-icons.py` tekent daaruit de iconen en de regels in het manifest. Een nieuw thema heeft dus een `appIcon` nodig (`AppIconTest` controleert dat). Een icoonregel die in een release zat, niet meer verwijderen.
- Het echte scherm heet nu `BrumiActivity`; `MainActivity` is de naam van het standaardicoon, zodat een snelkoppeling op het startscherm de update overleeft. Getest op de emulator (Android 16, Pixel-launcher): het icoon blijft op zijn plek en wisselt ter plekke. Andere launchers kunnen het icoon verplaatsen.
- Met "thema-iconen" van Android aan bepaalt Android de kleur en is het icoon voor elk thema gelijk. Het icoon in Android Auto, de app-info en de melding blijft het standaardicoon.

### 2026-12-23 — Thema's nagelopen met de opdrachtgever

- **Kaart beter leesbaar** in Golden hour, Pinball, Bauhaus, Kalligrafie en Denim: wegen, snelwegen, water en groen hebben nu elk een eigen kleur. Oorzaak bij de meeste: zonder randkleur kreeg een weg een rand in zijn eigen kleur, en viel hij weg tegen het land. Potloodschets, Tattoo, Stoepkrijt, Origami, Kerst, Winterwonderland, E-ink en Retro-arcade hadden hetzelfde in lichtere mate en zijn meteen aangepast. Een nieuwe test in `ThemePackageTest` bewaakt voor elk thema dat wegen en water afsteken en dat snelweg en water verschillen.
- **Stripboek:** inktlijnen om wegen, water, parken en gebouwen, rasterpunten op de kaart (`areaOutline`, `landDots`, `parkDots`, `waterDots` in de kaartkleuren), een wit instructiekader ("300 M: LINKS!"), scheve gele waarschuwingen, stervormige meldingen en een verteltekst boven de ritinformatie (slotstijl `comic`).
- **Memphis en Brutalisme:** geen stippen meer achter de tekst.
- **Modelspoorbaan en Denim:** het pijltje van de eigen positie steekt af tegen zijn schijf (ook getest voor alle thema's).
- **Cyberpunk:** gewone wegen zijn gedempt paars in plaats van felroze; felroze blijft voor files en gevaar.
- **Winterwonderland:** sneeuw op panelen en knoppen. **Kerst:** een slinger met kerstballen op brede panelen en een kerstbal op knoppen. Beide met het nieuwe thema-onderdeel `topping`; het blijft binnen de rand, dus nooit over tekst.
- **Oud en nieuw:** bewegend vuurwerk op willekeurige plekken (slot `mapOverlay`), niet rond het voertuig en de weg vlak ervoor. Stil in Android Auto en als animaties in Android uit staan; uit te zetten met "Versieringen" bij Menu → Kaart.
- **Halloween:** de geluiden zijn een spookhuis met meerdere lagen: theremin, valse speeldoos, kerkorgel en wind, met per melding iets eigens (gillende violen bij een flitser, een wolf bij politie, donder bij een ongeluk, een krakende deur bij een afsluiting, een uil bij een melding, hartslag bij te hard rijden). Ze duren hooguit 1,5 seconde (was 1,15).
- **Kerst en Winterwonderland, geluid:** ook in lagen. Kerst: handbellen, glazen ballen en een voorbijdravende arrenslee, met per melding iets eigens (celesta, koor, buisklokken, kerkklok bij een ongeluk, hamertjes bij wegwerk, "ho ho ho" bij een file, rendierhoeven bij te hard rijden). Winterwonderland heeft een eigen klank `winter` in plaats van de speeldoos: een ijzige speeldoos met glasklank, gierende wind en bellen in de verte, met ijspegels, krakend ijs, voetstappen in de sneeuw en schaatsen.
- **Winterwonderland, vervolg:** de sneeuw op het blok met recente bestemmingen werd bovenaan afgesneden door het scrollvak; opgelost (ook voor de slinger van Kerst). Op de kaart valt nu af en toe een sneeuwbui van ongeveer een halve minuut, met een tot twee minuten droog ertussen (`mapOverlay`, stijl `winter`). Niet in Android Auto en niet als animaties uit staan; uit te zetten met "Versieringen van het thema".

### 2026-12-23 — Release 0.3.1: opstartscherm met jingle, plekken op de kaart, app-icoon per thema, themaronde

- Bij het openen van de app verschijnt het witte logo op Brumi-paars, met de jingle van de opdrachtgever (2,5 s, `res/raw/brumi_jingle.wav`). De kaart laadt er intussen achter; een tik slaat het scherm over.
- **Per thema een eigen variant:** het logo, de kleuren en het patroon van het app-icoon van dat thema, uitgewerkt voor het hele scherm (sterren, golven, heuvels, sneeuw enzovoort). Brumi zelf houdt wit op paars. De jingle is overal gelijk. Bron is hetzelfde blok `appIcon` in het themapakket (`StartLook`, `StartBackdrop`); na een wijziging `python tools/app-icons.py` draaien.
- Het sluit aan op het startvenster dat Android 12 en later zelf tonen: dat krijgt dezelfde kleur en hetzelfde logo, ook per thema, en daarna komt het patroon op. Direct na een update is dat venster één keer nog paars. Op Android 8 tot en met 11 blijft het effen paars.
- Geen jingle met "Geluid uit" in Brumi, met de telefoon op stil of trillen, of tijdens een gesprek; het scherm duurt dan 1,2 s. Muziek wordt tijdens de jingle zachter.
- Het scherm blijft weg tijdens een rit, als een andere app een adres doorgeeft, en als de app nog open stond en alleen weer naar voren komt.

### 2026-12-24 — Navigatiemelding bovenaan met knoppen, scherm feller bij een instructie

- **Plek:** de melding stond tussen de stille meldingen onderaan. Ze heeft nu een eigen kanaal met normale prioriteit (`trip`), nog steeds zonder geluid of trilling, en vraagt op Android 16 en later om de plek voor live-updates, met de afstand tot de volgende afslag als label in de statusbalk. Of de melding die plek krijgt, bepaalt Android. Daarvoor mag ze daar geen eigen achtergrondkleur hebben; de pijl staat nu in een paars rondje.
- **Knoppen:** "Melden" opent de rit met het meldpaneel, ook als het menu open stond of de rit in de auto gestart is. "Stoppen" stopt de rit overal; het beginscherm biedt dan "Rit hervatten?" aan.
- Eindigt de rit terwijl het menu of een zoekscherm eroverheen ligt (via de melding of de auto), dan gaat de app naar het beginscherm. Eerst bleef het ritmenu staan.
- **Hapering bij het plannen:** het vergelijken van de bochtige route met de snelste gebeurde op de hoofddraad en kon het scherm even laten haperen. Dat gebeurt nu op de achtergrond, ook voor de auto.
- **Scherm feller bij een instructie:** zolang de instructie groot in beeld staat (vanaf 500 m voor de afslag, op de snelweg 2 km, of opengetikt) is het scherm een stap feller; daarna gaat het terug naar de helderheid van de telefoon. In het donker is de stap klein, en een scherm dat al fel is blijft zoals het is. Uit te zetten bij Menu → Weergave → Dag en nacht. Alleen op de telefoon, niet in Android Auto.

### 2026-12-24 — Aankomsttijd op eigen tempo, voertuig aan de overkant, "is weg" bij NDW-meldingen

- **Aankomsttijd (bevinding rit Hoogeveen–Groningen, 5 minuten ruimer dan Waze):** de resterende tijd beweegt mee met het eigen tempo op deze rit (`DrivingPace`), apart voor snelweg en overige wegen. Bewust aan de voorzichtige kant (wens opdrachtgever: liever iets eerder aankomen dan later): tijdverlies telt helemaal mee, tijdwinst voor 60%, met grenzen van 15% sneller en 30% langzamer. Het plan blijft meewegen, zodat de tijd niet verspringt. Files die al als vertraging tellen, stilstand na anderhalve minuut en gaten in de positie tellen niet. Alleen op de telefoon; er gaat niets naar de server. De simulator houdt zich aan het plan. Stadssnelheden per tijdstip en gemeten snelheden boven 70 km/u: niet gewenst.
- **Voertuig aan de overkant:** NDW geeft bij een voertuig, obstakel of ongeluk de rijrichting mee, maar de server gebruikte die niet. De andere rijbaan ligt vaak binnen de 40 m waarin een melding bij de route hoort, dus zo'n melding verscheen in beide richtingen. Nu alleen in de eigen richting; zonder opgegeven richting blijft hij aan beide kanten staan.
- **"Is weg" bij NDW-meldingen:** na het passeren van een stilstaand voertuig, pechgeval, obstakel of ongeluk vraagt Brumi "Stilstaand voertuig nog aanwezig?", net als bij meldingen van bestuurders. Eén keer "Weg" verbergt de melding voor iedereen, bij een ongeluk twee keer; "Staat er nog" heft dat op. Na een uur komt hij terug als NDW hem dan nog meldt. Stemmen staan alleen in het geheugen van de server, met de versleutelde toestelsleutel, en verdwijnen samen met de melding (`EventVotes`, `POST /v1/traffic/events/vote`). Wegwerkzaamheden, afsluitingen en files zijn niet weg te stemmen. Zonder bijgewerkte server stelt de app de vraag niet.

### 2026-12-24 — Repository verhuisd naar `Brumi-app/brumi`

- De repository staat nu onder de GitHub-organisatie `Brumi-app`. De updatecontrole in de app, het installatiescript voor Android Auto, de README en de tests wijzen naar het nieuwe adres. Al geïnstalleerde versies vragen nog het oude adres op; GitHub stuurt die door, zolang er onder `JerVoo` geen nieuwe repository met de naam `brumi` wordt gemaakt.

### 2026-12-24 — Overdracht voorbereid

- `docs/overdracht.md` beschrijft de stand, open werk, bouwen, uitbrengen, de server en valkuilen. Afspraken die alleen mondeling golden staan nu in `CLAUDE.md`; `AGENTS.md` verwijst andere agents daarheen. README's bijgewerkt waar ze niet meer klopten (aantal thema's, release-uitleg, satellietknop, Android Auto, serverinstellingen).
- Het interne serveradres is uit `deploy/README.md` gehaald. Toegang en plaatsen van sleutels staan in `docs/overdracht-prive.md`, dat Git negeert.

### 2026-12-25 — Serverupdate geplaatst

- De server draait nu met PR #78: incidenten alleen op de eigen rijbaan en "is weg" bij NDW-meldingen. Gecontroleerd op tien proefroutes tussen steden: alle verzoeken slagen, het verkeer wordt elke minuut ververst en het logboek toont geen fouten. De knop zelf werkt pas in een app-versie met PR #78.
