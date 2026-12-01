# CLAUDE.md

Diese Datei gibt Claude Code Hinweise für die Arbeit mit dem Code in diesem Repository.

AndroidSpielebox ist die Android-Fassung der iOS-App **Spielebox** (Repo `rolfwalker71-commits/Spielebox`, lokal `/Volumes/INT_SSD_VOL2/DEVELOPMENT/iOS/Spielebox`), möglichst 1:1 portiert: Offline-Spielesammlung für Android-Handys und -Tablets (Kotlin, Jetpack Compose, minSdk 26) mit Sudoku, Killer-Sudoku, Binairo, Nonogramm, Solitaire, Puzzle, Vier gewinnt und Schiffe versenken, dazu Widgets (Glance), Tagesrätsel und Erinnerung um 18:30. Spiele zu zweit laufen über das lokale WLAN (NSD + TCP), nur Android mit Android.

**Aktueller Stand und offene Punkte: `HANDOVER.md`.**

## Befehle

```bash
./gradlew assembleDebug                      # Debug-APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest                  # alle Unit-Tests (alle Module)
./gradlew :sudoku:testDebugUnitTest          # Tests eines Moduls
sh scripts/release.sh [versionCode] [versionName]   # signierte Release-APK → Spielebox.apk + icon.png im Repo
~/Library/Android/sdk/platform-tools/adb install -r Spielebox.apk
~/Library/Android/sdk/emulator/emulator -avd spielebox_phone    # bzw. spielebox_tablet
```

## Architektur

- Gradle-Module (`settings.gradle.kts`): `:app` (Startseite, Navigation, Deep Links, Widgets, Erinnerungen), `:core` (Gemeinsames) und je Spiel ein Bibliotheksmodul `:sudoku` (inkl. Killer), `:nonogram`, `:binairo`, `:solitaire`, `:puzzle`, `:viergewinnt`, `:schiffe`. Spielmodule hängen nur von `:core` ab.
- Jedes Spielmodul: Engine (reine Logik) / Game (Zustand, `@Serializable`) / Screen. Öffentlich: `XxxSaves` (Spielstand laden/speichern, `resumeEntry`) und `XxxScreen(..., onClose)`.
- `:core`: `SeededRandom` (SplitMix64 plus Swift-genaue `nextInt`/`nextDouble`/`shuffleSwift`/`randomElement` → **Tagesrätsel identisch mit iOS**, Test `SeededRandomTest`), `Theme`/`GameKind`, `Store` (JSON-Dateien in `filesDir/spielebox`, ein Platz je Spiel, Statistik, Tagesrätsel, Bestenliste), `Prefs`/`Haptics`, `SoundFX` (Klänge aus Wellenformen), `Rules` (Spielregeln-Seiten), `PeerLink`/`LinkLobby` (NSD-Dienst `_spielebox._tcp`, Attribut `game`).
- Deep Links `spielebox://daily|resume|new/<spiel>` (auch von den Widgets).
- Puzzle-Fotos in `puzzle/src/main/assets/photos/` mit `foto-credits.json`.

## Konventionen

- Version in `app/build.gradle.kts`: `versionName` von Hand, `versionCode` als Datum + Laufnummer (`yyyymmddNN`), muss bei jedem Release steigen.
- Signierung: Release-Schlüssel `/Volumes/INT_SSD_VOL2/DEVELOPMENT/spielebox-android-release.jks`, Zugangsdaten in `keystore.properties` (beides **nicht** im Repo). Ohne diesen Schlüssel lassen sich keine Updates mehr installieren.
- Verteilung: `Spielebox.apk` und `icon.png` liegen im Repo auf `main` und zusätzlich als Assets am GitHub-Release `v<versionName>` (`scripts/release.sh` erzeugt beides).
- Generatoren müssen dieselben Zufallszahlen in derselben Reihenfolge ziehen wie der Swift-Code; Referenzwerte stammen aus kompiliertem Swift (`swiftc`) und stehen in den Tests.
- Release-Build läuft mit R8: neue Reflection-Nutzer brauchen Regeln in `app/proguard-rules.pro`. Release-APK nach Änderungen kurz im Emulator starten.
- Layout: Handy hoch/quer und Tablet; `BoxWithConstraints` + `widthClass`/`isLandscape` aus `:core`, Systemleisten per `safeDrawingPadding`.
- UI-Sprache Deutsch, Schweizer Rechtschreibung (kein Eszett), Datum dd.mm.yyyy, Zahlen nach de-CH.
- Keine Fremdbibliotheken ausser AndroidX/Compose/Glance und kotlinx (Serialization, Coroutines); kein Netzwerkcode ausser der lokalen WLAN-Verbindung.
