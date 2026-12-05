# Spielebox für Android

Offline spielbare Spielesammlung für Android-Handys und -Tablets, die Android-Fassung der iOS-App Spielebox:
Sudoku, Killer-Sudoku, Binairo, Nonogramm, Solitaire, Puzzle, Vier gewinnt und Schiffe versenken.
Dazu Tagesrätsel (gleich wie auf dem iPhone), Statistik, Widgets und eine Erinnerung um 18:30.
Zu zweit (Vier gewinnt, Schiffe versenken, Puzzle-Wettlauf) geht über das lokale WLAN ohne Internet
oder übers Internet mit einem Raumcode, auch gegen iPhones (ab Version 0.2.0).

## Installieren

`Spielebox.apk` aus diesem Repo herunterladen und auf dem Gerät öffnen (Installation aus unbekannten Quellen erlauben).
Ab Android 8.0. Ab Version 0.3.0 meldet die App neue Versionen selbst (Karte auf der Startseite, oder unten
«Nach Updates suchen»), lädt sie aus den GitHub-Releases und installiert sie nach Rückfrage.
Ältere Versionen einmal von Hand aktualisieren.

## Entwickeln

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
sh scripts/release.sh <versionCode> <versionName>
```

Details: `CLAUDE.md`, Stand: `HANDOVER.md`. Fotos: Wikimedia Commons, freie Lizenzen, Nachweis in der App und in `puzzle/src/main/assets/photos/foto-credits.json`.
