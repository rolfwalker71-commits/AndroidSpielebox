#!/bin/bash
# Signierte Release-APK bauen und mit icon.png ins Repo-Wurzelverzeichnis legen.
# Mit versionName wird danach ein GitHub-Release v<versionName> mit APK und icon.png erstellt
# (committet und pusht vorher selbst; NO_GH_RELEASE=1 überspringt Commit und Release).
# Aufruf: sh scripts/release.sh [versionCode] [versionName]
#   z. B. sh scripts/release.sh 2026120102 0.1.1
# Braucht keystore.properties (nicht im Repo) mit storeFile/storePassword/keyAlias/keyPassword.
set -euo pipefail
cd "$(dirname "$0")/.."
[ -f keystore.properties ] || { echo "keystore.properties fehlt (Release-Schlüssel)"; exit 1; }
if [ $# -ge 1 ]; then sed -i '' -E "s/versionCode = [0-9]+/versionCode = $1/" app/build.gradle.kts; fi
if [ $# -ge 2 ]; then sed -i '' -E "s/versionName = \"[^\"]+\"/versionName = \"$2\"/" app/build.gradle.kts; fi
./gradlew --quiet testDebugUnitTest assembleRelease
cp app/build/outputs/apk/release/app-release.apk Spielebox.apk
sips -z 1024 1024 art/icon-1024.png --out icon.png >/dev/null 2>&1 || true
"${ANDROID_HOME:-$HOME/Library/Android/sdk}"/build-tools/36.1.0/apksigner verify Spielebox.apk
echo "Fertig: Spielebox.apk ($(du -h Spielebox.apk | cut -f1)), icon.png"

# GitHub-Release v<versionName> mit APK und icon.png (nur wenn versionName angegeben).
# Vorher werden Version, APK und icon.png committet und gepusht, damit das Tag auf diesem Stand liegt.
if [ $# -ge 2 ] && [ "${NO_GH_RELEASE:-}" = "" ]; then
  git add app/build.gradle.kts Spielebox.apk icon.png
  git commit -m "Release $2 ($1)" || true
  git push
  # Der versionCode im Dateinamen ist nötig: daran erkennt die App ein Update (update/Release.kt).
  code=$(sed -nE 's/.*versionCode = ([0-9]+).*/\1/p' app/build.gradle.kts)
  tmp=$(mktemp -d); cp Spielebox.apk "$tmp/Spielebox-$2-$code.apk"
  gh release create "v$2" --target main --title "Spielebox $2" --generate-notes "$tmp/Spielebox-$2-$code.apk" icon.png
fi
