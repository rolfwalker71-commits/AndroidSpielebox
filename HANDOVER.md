# AndroidSpielebox – Übergabe

Stand: 05.12.2026 15:37

## Ziel
Android-Fassung der iOS-App Spielebox (Repo `rolfwalker71-commits/Spielebox`), möglichst 1:1 portiert, für Android-Handys und -Tablets mit angepasstem Layout. Repo: https://github.com/rolfwalker71-commits/AndroidSpielebox (öffentlich), Branch `main`. Befehle und Architektur: `CLAUDE.md`.

## Erledigter Stand (Version 0.3.0 / versionCode 2026120502)
- **Neu am 05.12.2026: Update aus den GitHub-Releases** (`app/.../update/`, Muster AndroidTravelbuddy), Release v0.3.0 mit `Spielebox-0.3.0-2026120502.apk` und `icon.png`.
  - Geprüft im Emulator: Test-Release über lokalen Server gefunden, geladen, installiert (R8-Build); eine ältere Testnummer findet und lädt das echte v0.3.0 von GitHub (Installation dort am Play-Protect-Dialog abgebrochen).
  - **Nicht geprüft:** echte Geräte.
- **Neu am 05.12.2026: Online-Spiel über GameHub** (**veröffentlicht als Release v0.2.0 am 05.12.2026**, APK und `icon.png` auf `main` und am Release; Update von 0.1.0 und Start im Emulator geprüft): Vier gewinnt, Schiffe versenken und Puzzle-Wettlauf mit Raumcode über `wss://gamehub.rolfwalker.ch/ws`, auch gegen iPhones. Vertrag: `docs/ONLINE.md`.
  - Geprüft: 106 Tests grün, `assembleRelease` baut; Emulator gegen iPhone-Simulator über einen **lokalen** GameHub (Debug-Build): alle drei Spiele, Netzunterbruch mit Wiederaufnahme.
  - **Nicht geprüft:** der echte Server, echte Geräte, Mobilfunk, Revanche.
  - Neues Nachrichtenformat auch im WLAN: **nicht kompatibel mit 0.1.0**, beide Geräte brauchen den neuen Stand.
- Alle acht Spiele portiert (Kotlin, Jetpack Compose), mit Startseite, Weiterspielen, Statistik, Spielregeln, Tönen, Haptik, Hell/Dunkel.
- **Tagesrätsel identisch mit iOS:** Zufall Swift-genau nachgebaut; Sudoku, Killer, Nonogramm, Binairo, Solitaire-Austeilung und Tagespuzzle per Test gegen Werte aus kompiliertem Swift-Code geprüft.
- Zu zweit (Vier gewinnt, Schiffe versenken, Puzzle-Wettlauf) über lokales WLAN: NSD + TCP statt MultipeerConnectivity. Game Center und Live Activity entfallen.
- Widgets mit Glance (Tagesrätsel, Weiterspielen, Schnellstart), Erinnerung 18:30 (AlarmManager, plant 7 Tage, nach Neustart neu).
- Layout für Handy hoch/quer und Tablet (zwei Spalten wie auf dem iPad).
- 108 Unit-Tests grün (05.12.2026).
- Signierte Release-APK `Spielebox.apk` (R8) und `icon.png` liegen im Repo. Release-APK im Tablet-Emulator gestartet: alle Spiele öffnen ohne Absturz, Spielstände überstehen das Beenden der App.
- Release-Schlüssel: `/Volumes/INT_SSD_VOL2/DEVELOPMENT/spielebox-android-release.jks`, Passwort in `keystore.properties` im Projektordner (nicht im Repo). **Beides sichern.**
- Emulatoren: `spielebox_phone` (Pixel 8) und `spielebox_tablet` (Pixel Tablet), Android 16.

## Offene Punkte
- Versionen bis 0.2.0 haben keinen Updater: 0.3.0 einmal von Hand installieren.
- Play Protect kann beim Update «App scan recommended» zeigen; dann entscheidet der Benutzer (scannen oder nicht installieren).
- **Auf echten Geräten ungetestet:** Gesten (Puzzle, Solitaire-Ziehen, Nonogramm-Wischen), Töne, Zwei-Geräte-Spiele (NSD funktioniert nicht in jedem WLAN, z. B. bei Gäste-WLAN mit Client-Isolation), Widgets auf dem Startbildschirm, Erinnerung tatsächlich ausgelöst.
- Spiel in der Nähe nur Android mit Android und unverschlüsselt (lokales WLAN); mit iPhones nur online.
- Puzzle-Wettlauf: Geht der Mitspieler verloren und man wählt «Weiterspielen», bleibt die Uhr stehen (wie iOS); Zeit und Punkte sind zu gut.
- `targetSdk` 36. Bei Umstieg auf 37 braucht die WLAN-Verbindung die neue Laufzeit-Berechtigung `ACCESS_LOCAL_NETWORK`.
- Siegesanzeige (`WinView`) ist in mehreren Spielmodulen kopiert; könnte nach `:core` wandern.
- Tagespuzzle: Karte sagt «48 Teile», das Raster ergibt je nach Bildformat z. B. 40 Teile (gleich wie iOS).

## Nächste Schritte
1. APK auf Rolfs Handy und Tablet installieren und durchspielen, Rückmeldungen sammeln.
2. Zwei Geräte im selben WLAN verbinden (Vier gewinnt, Schiffe, Puzzle-Wettlauf).
3. Widgets auf dem Startbildschirm platzieren, Erinnerung einschalten und prüfen.
4. Ein Spiel über den echten Server testen. Nächstes Release: `sh scripts/release.sh <versionCode> <versionName>` baut, testet, committet und pusht die APK und erstellt das GitHub-Release `v<versionName>`.

## Entscheidungen
- Kotlin + Jetpack Compose, ein Gradle-Modul je Spiel; keine Google Play Services, Fremdbibliotheken nur AndroidX/Glance/kotlinx und OkHttp (WebSocket für GameHub).
- In der Nähe über lokales WLAN (NSD + TCP) statt Bluetooth/Nearby, damit keine Play Services nötig sind; übers Internet über den eigenen GameHub (05.12.2026).
- Eigener Release-Schlüssel statt Debug-Schlüssel, damit Updates ohne Datenverlust installierbar sind.
- APK und `icon.png` werden auf `main` eingecheckt und zusätzlich als GitHub-Release veröffentlicht (Wunsch Rolf). Erstes Release: v0.1.0 am 01.12.2026, aktuell v0.3.0 vom 05.12.2026.
