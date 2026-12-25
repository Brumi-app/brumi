#!/usr/bin/env bash
# Installeert Brumi zo dat Android Auto hem in een echte auto toelaat (issue #28).
#
# Android Auto accepteert alleen apps die door een vertrouwde bron zijn geïnstalleerd en kijkt daarvoor naar
# de "installer of record". Via adb mag de shell die zelf opgeven: met de Play Store als installer laat
# Android Auto Brumi door. Er gaat niets naar Google en er is geen ontwikkelaarsaccount voor nodig.
#
# Gebruik (telefoon via USB of draadloos aan adb gekoppeld):
#   scripts/installeer-voor-android-auto.sh                 nieuwste release van GitHub
#   scripts/installeer-voor-android-auto.sh Brumi-0.1.8.apk  een APK die je al hebt
#   scripts/installeer-voor-android-auto.sh --debug          de lokale debug-build (eerst ./gradlew assembleDebug)
#
# Een update via de app zelf of via de browser maakt Android Auto weer wantrouwig: werk Brumi daarom bij met
# dit script zolang hij niet in Google Play staat.
set -euo pipefail

ADB="${ADB:-adb}"
REPO="Brumi-app/brumi"

if [ "${1:-}" = "--debug" ]; then
  apk="$(ls app-phone/build/outputs/apk/debug/*.apk | head -1)"
elif [ -n "${1:-}" ]; then
  apk="$1"
else
  url="$(curl -fsSL "https://api.github.com/repos/$REPO/releases/latest" \
    | grep -o '"browser_download_url": *"[^"]*\.apk"' | head -1 | sed 's/.*"\(https[^"]*\)"/\1/')"
  if [ -z "$url" ]; then
    echo "Geen APK gevonden in de laatste release van $REPO." >&2
    exit 1
  fi
  apk="$(mktemp -d)/$(basename "$url")"
  echo "Downloaden: $url"
  curl -fsSL -o "$apk" "$url"
fi

echo "Installeren met de Play Store als installer: $apk"
"$ADB" install -r -i com.android.vending "$apk"

# Android Auto bouwt zijn lijst met apps opnieuw op na een herstart.
"$ADB" shell am force-stop com.google.android.projection.gearhead || true
echo "Klaar. Verbind de telefoon opnieuw met de auto; Brumi staat dan in Android Auto."
