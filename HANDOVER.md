# AndroidSpielebox – Übergabe

Stand: 01.12.2026 19:45

## Ziel
Android-Fassung der iOS-App Spielebox (Repo `rolfwalker71-commits/Spielebox`), möglichst 1:1 portiert, für Android-Handys und -Tablets mit angepasstem Layout. Repo: https://github.com/rolfwalker71-commits/AndroidSpielebox (öffentlich), Branch `main`. Befehle und Architektur: `CLAUDE.md`.

## Erledigter Stand (Version 0.1.0 / versionCode 2026120101)
- Alle acht Spiele portiert (Kotlin, Jetpack Compose), mit Startseite, Weiterspielen, Statistik, Spielregeln, Tönen, Haptik, Hell/Dunkel.
- **Tagesrätsel identisch mit iOS:** Zufall Swift-genau nachgebaut; Sudoku, Killer, Nonogramm, Binairo, Solitaire-Austeilung und Tagespuzzle per Test gegen Werte aus kompiliertem Swift-Code geprüft.
- Zu zweit (Vier gewinnt, Schiffe versenken, Puzzle-Wettlauf) über lokales WLAN: NSD + TCP statt MultipeerConnectivity. Game Center und Live Activity entfallen.
- Widgets mit Glance (Tagesrätsel, Weiterspielen, Schnellstart), Erinnerung 18:30 (AlarmManager, plant 7 Tage, nach Neustart neu).
- Layout für Handy hoch/quer und Tablet (zwei Spalten wie auf dem iPad).
- 88 Unit-Tests grün (01.12.2026).
- Signierte Release-APK `Spielebox.apk` (R8) und `icon.png` liegen im Repo. Release-APK im Tablet-Emulator gestartet: alle Spiele öffnen ohne Absturz, Spielstände überstehen das Beenden der App.
- Release-Schlüssel: `/Volumes/INT_SSD_VOL2/DEVELOPMENT/spielebox-android-release.jks`, Passwort in `keystore.properties` im Projektordner (nicht im Repo). **Beides sichern.**
- Emulatoren: `spielebox_phone` (Pixel 8) und `spielebox_tablet` (Pixel Tablet), Android 16.

## Offene Punkte
- **Auf echten Geräten ungetestet:** Gesten (Puzzle, Solitaire-Ziehen, Nonogramm-Wischen), Töne, Zwei-Geräte-Spiele (NSD funktioniert nicht in jedem WLAN, z. B. bei Gäste-WLAN mit Client-Isolation), Widgets auf dem Startbildschirm, Erinnerung tatsächlich ausgelöst.
- Zwei-Geräte-Spiele nur Android mit Android, nicht mit iPhones; Verbindung unverschlüsselt (lokales WLAN).
- `targetSdk` 36. Bei Umstieg auf 37 braucht die WLAN-Verbindung die neue Laufzeit-Berechtigung `ACCESS_LOCAL_NETWORK`.
- Siegesanzeige (`WinView`) ist in mehreren Spielmodulen kopiert; könnte nach `:core` wandern.
- Tagespuzzle: Karte sagt «48 Teile», das Raster ergibt je nach Bildformat z. B. 40 Teile (gleich wie iOS).

## Nächste Schritte
1. APK auf Rolfs Handy und Tablet installieren und durchspielen, Rückmeldungen sammeln.
2. Zwei Geräte im selben WLAN verbinden (Vier gewinnt, Schiffe, Puzzle-Wettlauf).
3. Widgets auf dem Startbildschirm platzieren, Erinnerung einschalten und prüfen.
4. Neues Release: `sh scripts/release.sh <versionCode> <versionName>` baut, testet, committet und pusht die APK und erstellt das GitHub-Release `v<versionName>`.

## Entscheidungen
- Kotlin + Jetpack Compose, ein Gradle-Modul je Spiel; keine Google Play Services, keine Fremdbibliotheken ausser AndroidX/Glance/kotlinx.
- Zu zweit über lokales WLAN (NSD + TCP) statt Bluetooth/Nearby, damit keine Play Services nötig sind.
- Eigener Release-Schlüssel statt Debug-Schlüssel, damit Updates ohne Datenverlust installierbar sind.
- APK und `icon.png` werden auf `main` eingecheckt und zusätzlich als GitHub-Release veröffentlicht (Wunsch Rolf). Erstes Release: v0.1.0 am 01.12.2026.
