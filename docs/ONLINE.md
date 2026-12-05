# Spielebox: Online-Spiel über GameHub

Vertrag zwischen iOS- und Android-App. Dieselbe Datei liegt in beiden Repos; Änderungen immer in beiden.
Serverprotokoll: `docs/PROTOCOL.md` im Repo `rolfwalker71-commits/gameserver` (Version 1).

## Verbindung

- URL `wss://gamehub.rolfwalker.ch/ws`. Für Tests überschreibbar (iOS: UserDefaults `hubURL`, z. B. Startargument
  `-hubURL ws://127.0.0.1:5467/ws`; Android: Gradle-Property `-PhubUrl=ws://10.0.2.2:5467/ws`).
- Kein App-Schlüssel (Server ist offen).
- `game`: `spielebox-vier`, `spielebox-schiffe`, `spielebox-puzzle`. `gameVersion`: `"1"`. `maxPeers`: 2.
- Gastgeber = Peer 0 (`create`), Gast tritt mit dem 6-stelligen Code bei (`join`).
- `name`: vom Spieler in der Lobby eingegeben (Einstellung `onlineName`), höchstens 20 Zeichen, nie leer (sonst «Mitspieler»).
- Gastgeber sendet `meta` mit `status` `lobby` / `playing` / `finished`; sobald der Gast da ist `playing` und `locked: true`.
- `ping` alle 25 s.
- Verlassen: erst die Spielnachricht `leave`, dann Hub-Nachricht `leave`.

## Umschlag (`d` in der Hub-Nachricht `send`)

Der Hub speichert Nachrichten an abwesende Mitspieler nicht. Darum sichert die App selbst ab:

| Form | Bedeutung |
|---|---|
| `{"s": 1, "g": {…}}` | zuverlässige Spielnachricht mit fortlaufender Nummer ab 1 je Richtung |
| `{"a": 7}` | Quittung: alles bis Nummer 7 ist angekommen |
| `{"u": {…}}` | unzuverlässige Spielnachricht (nur Puzzle `drag`), nie wiederholt |

- Sender behält jede Nachricht, bis sie quittiert ist.
- Empfänger verarbeitet nur `s == zuletzt + 1`; kleinere (Doppel) und grössere (Lücke) verwirft er. In jedem Fall
  antwortet er mit `{"a": zuletzt}`.
- Alle unquittierten Nachrichten werden der Reihe nach erneut gesendet, wenn der Mitspieler zurück ist
  (`peer` `back`) und wenn die eigene Verbindung wieder steht (`resumed`; nur wenn der Mitspieler laut `peers` verbunden ist).
- Eigener Verbindungsabbruch: mit wachsendem Abstand (1, 2, 4, 8 s) neu verbinden und `resume` mit `code` und `token`.
  Solange nicht im Raum, wird nur gepuffert.
- Mitspieler `away` oder eigene Verbindung weg: Spiel zeigt «Verbindung unterbrochen …», bleibt aber offen.
  Endgültig verloren erst bei `peer` `left`, `closed` oder `error` `no-room` / `bad-token`.

## Spielnachrichten

JSON-Objekte mit dem Feld `m`. Dasselbe Format auch für das Spiel in der Nähe (iOS MultipeerConnectivity, Android WLAN).
Unbekannte Felder und unbekannte `m` werden ignoriert. Zellen sind Indizes ab 0.

### Vier gewinnt
- `{"m":"move","col":3}`
- `{"m":"rematch"}`
- `{"m":"leave"}`

### Schiffe versenken
- `{"m":"ready","extraTurn":true}`
- `{"m":"shot","cell":42}`
- `{"m":"result","cell":42,"outcome":"miss","lost":false}` – `outcome`: `miss`, `hit`, `sunk`;
  bei `sunk` zusätzlich `"type":2,"cells":[40,41,42]`
- `{"m":"fleet","ships":[{"type":0,"cell":0,"horizontal":true}]}`
- `{"m":"rematch"}`, `{"m":"leave"}`

### Puzzle-Wettlauf
- `{"m":"setup","layout":{"rows":6,"cols":8,"seed":"13588389937348115630","hEdges":[1,-1],"vEdges":[1]},"pieces":48,"motif":"…"}`
  – `seed` ist eine **Zeichenkette** (UInt64 passt nicht verlustfrei in JSON-Zahlen, der Hub würde sie verfälschen).
- `{"m":"image","i":0,"n":5,"data":"<Base64>"}` – JPEG in Stücken, `data` höchstens 60 000 Zeichen; die Stücke von
  Base64 der ganzen Datei der Reihe nach, am Ende zusammensetzen und dekodieren. Auch in der Nähe so.
- `{"m":"ready"}`, `{"m":"go"}`
- `{"m":"placed","index":5,"count":12}`
- `{"m":"drag","piece":5,"x":0.42,"y":0.73}` – `piece` `null` = losgelassen. `x`/`y` relativ zum Brett (0 bis 1).
- `{"m":"finished","time":83.2,"score":4650}`
- `{"m":"leave"}`

Reihenfolge Puzzle: Gast verbunden → Gastgeber sendet `setup`, dann alle `image`-Stücke → Gast baut das Puzzle und
sendet `ready` → Gastgeber sendet `go` → beide zählen herunter.
