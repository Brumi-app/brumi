# Navigatie-app (Android + Android Auto)

Dit project is een Android-navigatieapp met thema's, live verkeer, snelheidslimieten, flitsers en meldingen, voor telefoon en Android Auto. Regio v1: Nederland, België, Luxemburg en Duitsland.

De opdrachtgever communiceert in het Nederlands. Antwoord en schrijf documentatie in het Nederlands; code, identifiers en commitberichten mogen Engels zijn.

## Referenties in deze repository

- `docs/overdracht.md` — actuele stand, open werk, bouwen, uitbrengen, server en valkuilen. **Begin hier** als je het project niet kent.
- `docs/ontwikkelplan.md` — het volledige ontwikkelplan: scope, benodigdheden, architectuur, thema-engine, fasen 0 t/m 9 met taken en acceptatiecriteria, Android Auto-regels, testen en publicatie, overige thema's, risico's. **Dit is leidend.**
- `prototypes/telefoon.html` — klikbaar prototype van de telefoon-app (open in een browser). Functionele en visuele referentie voor schermindeling, flows (melden, omleiding, rijstroken, matrixborden, aankomst, vrije kaart) en alle thema's.
- `prototypes/android-auto.html` — klikbaar prototype voor Android Auto (800 × 480).
- `ontwerpen/*.dc.html` — losse ontwerpen per thema (staand, liggend, Android Auto). Gebruik ze als visuele referentie voor kleuren, vormen en iconen.

## Werkwijze

1. Volg `docs/ontwikkelplan.md`. Bouw door zonder per fase om bevestiging te vragen (afspraak van 7 december 2026); stop alleen voor wat echt alleen de opdrachtgever kan regelen of moet goedkeuren.
2. Vink taken af in `docs/ontwikkelplan.md` (`- [x]`) zodra ze klaar zijn, en zet bij elke wijziging onderaan een korte logboeksectie met datum, wat er af is en waarom.
3. Alle thema's zitten al in de app (afwijking van het plan, op verzoek van de opdrachtgever). Een nieuwe functie moet dus in elk thema werken.
4. Vraag de opdrachtgever om alles wat alleen hij kan regelen: Play Console-account, serverhuur, domein, API-sleutels (Mapillary, Firebase), testers, juridische toetsing. Ga niet uit van sleutels die er nog niet zijn.
5. Stel bij twijfel over een ontwerpkeuze eerst een vraag, of kies de variant uit het prototype.

## Afspraken met de opdrachtgever

- **Vraag vooraf toestemming** voor samenvoegen naar `main`, een release en elke serverupdate. Een eerdere toestemming geldt niet voor de volgende keer.
- Werk op een branch met een merge request; commit niet rechtstreeks op `main`.
- Zet geen `Co-Authored-By`, sessielinks of "Generated with"-regels in commits en merge requests.
- Installeer na elke wijziging een testbuild op de telefoon van de opdrachtgever, niet tijdens een rit (zie `docs/overdracht.md`).
- Maak geen schermafbeeldingen van die telefoon en noem geen inhoud van meldingen; gebruik de emulator.
- Zet geen persoonlijke gegevens (e-mail, thuis- of werkadres, ritten) in de repository, issues of verzoeken aan externe diensten. De repository is openbaar: ook interne adressen en beveiligingszwakheden horen er niet in.
- Draai geen twee zware Gradle-runs tegelijk en stop de daemons daarna (`./gradlew --stop`).
- Meld eerlijk wat niet getest is.

## Harde regels

- **Thema's:** geen hardgecodeerde kleuren, vormen, iconen of lettertypes in schermcode. Alles komt uit `ThemeSpec` (tokens, kaartstijl, assets, slots). Een thema moet hele onderdelen kunnen vervangen (tooltip, voertuig, instructiekaart, matrixbord, knoppen).
- **Gedrag hoort niet in een thema.** Thema's bepalen hoe iets eruitziet, nooit wanneer het verschijnt.
- **Elk thema heeft een dag- en nachtkaart** (eis van Android Auto) en haalt de contrasteisen.
- **Duitsland:** flitsers en politiecontroles worden daar niet getoond en kunnen niet gemeld worden (StVO § 23 lid 1c).
- **Geen geheimen in de repository.** Sleutels via `local.properties`, omgevingsvariabelen of CI-secrets; `.gitignore` vanaf de eerste commit.
- **Privacy:** geen herleidbare ritgeschiedenis op de server.
- Elke fase eindigt met een build die op een echte telefoon draait; CI bouwt en test elke merge request (lint, unit tests, screenshottests per thema).

## Techniek (zie het plan voor de onderbouwing)

Kotlin, Jetpack Compose, Hilt, Room, DataStore, Kotlin Flow · Android for Cars App Library (navigatie-categorie) · MapLibre Native Android · eigen navigatie-engine (`core-navigation`; Ferrostar uit het plan is niet gebruikt) · Valhalla, GraphHopper en Photon zelf gehost · backend Kotlin (Ktor) met PostgreSQL/PostGIS · `minSdk` 26, `targetSdk` 36.
