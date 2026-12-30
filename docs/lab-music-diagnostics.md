# labdbg: Musikdienste am F20 — Ursachen & Diagnose

## Warum der 22.12.-Lauf keine AM-Musik-Apps zeigte

1. **Kein `probeApps` an der Fahrzeugverbindung**  
   `MusicAppDiscovery.probeApps()` lief bisher nur über die Telefon-UI (`MusicAppDiscoveryThread`).  
   Ohne Probe bleiben viele Apps `connectable=false` → `validApps` leer → `AMAppList.setApps` registriert nichts.

2. **Spotify API Key `unset`** (`gradle.properties`)  
   `SpotifyAppController.hasSupport()` ist false → kein Spotify-OAuth unter **Musik → Berechtigungen**, Probe für Spotify schlägt fehl.

3. **ID5-Modus (F20)**  
   Mit `supportsId5Playback()` kommt das **Spotify-RHMI-Layout** (`CarAppAssetResources("spotify")`).  
   Spotify wird absichtlich **nicht** per `am_registerApp` gelistet (nur RHMI-Kachel).  
   Tipp auf Aktion **336** ruft `av_requestContext(spotifyApp)` nur auf, wenn `spotifyApp` in `validApps` — sonst leerer HU-Kontext (`GFXIDENTIFIER_INVALID`).

4. **Benachrichtigungszugriff**  
   MediaSession-Apps brauchen **Benachrichtigungszugriff** für `me.hufman.androidautoidrive.labdbg`.

## Fixes (ab labdbg-Stand mit `probeApps` am Car-Handler)

- Beim Car-Start: `discoverApps()` + `probeApps(false)` in `MusicApp`.
- Journal-Einträge `type=music_discovery` (`environment`, `probe_finished`, `valid_apps`).
- AV/RHMI: `av_create`, `av_requestConnection`, `av_playerStateChanged`, `rhmi_ackActionEvent` im `remoting-journal.jsonl`.

## Build mit Spotify

```bash
cp docs/lab-music-build.example.properties ~/idrive-lab/secrets/aaidrive-gradle.properties
# Client-ID eintragen, dann:
./scripts/build-lab-apk.sh
```

Optional `FLAVOR=gmapNonalyticsFull` + Maps-Key für `screen-mirror-journal.jsonl`.

## Feld-Check nach Install

1. **Einstellungen → Benachrichtigungszugriff** für AAIdrive Lab.  
2. **Musik → Berechtigungen** (sichtbar nur mit gültigem Spotify-Key).  
3. Fahrzeug verbinden → **Lab-Diagnose senden** → Journal prüfen auf `music_discovery` / `am_registerApp` / `av_requestConnection`.

## Feldablauf (F20, datensparsam)

1. **labdbg-APK** bauen/installieren (`./scripts/build-lab-apk.sh`).
2. **Eine Fahrt** — myBMW verbinden, Musik/Cover nutzen.
3. **Genau eine** **Lab-Diagnose senden** **nach Fahrtende** (Journals rotieren danach).
4. Mehrfach-Senden während der Fahrt nur für Rotations-Tests; sonst gehen `rhmi_setData`-Zeilen in `upload-archive/` und Tagesfilter werden unübersichtlich.

## Research Capture (empfohlen für Feld-Forschung)

Vollständige Wire-Evidence mit START/STOP: siehe [AAIDRIVE-RESEARCH-CAPTURE.md](lab/AAIDRIVE-RESEARCH-CAPTURE.md). Legacy `remoting-journal.jsonl` bleibt für ältere Auswerter; während eines aktiven Captures geht der Fokus auf `files/lab/captures/<captureId>/capture.jsonl`.

## Log-Tiefe (labdbg)

Alles landet in `files/lab/remoting-journal.jsonl` (SFTP-Upload mit **Lab-Diagnose senden**), plus RHMI-Blobs unter `rhmi/`, SAS unter `sas-wire/`, optional `screen-mirror-journal.jsonl` (nur **gmap**-Flavor mit MapApp — `nomap` loggt Karten-Frames nicht, PiDrive-/RHMI-JPEG-Spiegelung nutzt weiterhin `rhmi_setData` mit `valueKind=bytes`).

### Dynamische RHMI-Inhalte (Browse, Cover, Listen)

| Signal | Journal | Hinweis |
|--------|---------|---------|
| Listen-Zeilen / Tabellen | `rhmi_setData`, `valueKind=dataTable` | `tableFromRow`, `tableNumRows`, `tableTotalRows`, Spalten — **keine Zelltexte** |
| Cover / Icons | `rhmi_setData`, `valueKind=bytes` | nur `byteLength` |
| Spaltenbreite / Selection | `rhmi_setProperty` | seit labdbg-Etch-Fix |
| Fokus / State-Wechsel | `rhmi_triggerEvent`, strukturiertes `rhmi_onActionEvent` / `rhmi_onHmiEvent` | `actionKey` aus DESCRIPTION |
| Fahrzeug-CDS | `cds_onPropertyChangedEvent` | GPS/Zähler etc. **unterdrückt**, `hmi.graphicalContext` bleibt |

**Bug (bis Fix `LabRhmiEtch`):** Der Journal-`BMWRemotingServer`-Proxy war **kein** `RemoteBMWRemotingServer` → Musik nutzte synchrones Etch **ohne** `rhmi_bg`-`setData`-Zeilen trotz sichtbarer HU-Updates. Feld-Journale ab ~15.12. mit **0** `rhmi_setData` im live-Journal, obwohl Aktionen liefen — nach **Lab-Update** kurz blättern und `grep rhmi_setData` auf dem Gerät prüfen.

**Screen mirroring:** `LabScreenMirrorLog` in `FrameUpdater` / `MapAppService` (gmap) → `screen-mirror-journal.jsonl` (`frame_sent`, Abmessungen, `compressedBytes`). RHMI-Spiegelung ohne Maps-Flavor: über `rhmi_setData`-Bytes auf Map-/Mirror-Modellen im **remoting**-Journal.

**Datenschutz (Journal):** Keine Cover-/JPEG-Bytes, kein Base64, keine Titel/Suchstrings, keine SAS-PKCS#7-Rohbytes, keine CDS-Werte. Erlaubt: Längen, SHA-/MD5-Präfixe, Modell-IDs, Aktions-IDs, `actionKey` aus DESCRIPTION (ohne UI-Text).

### `type=music_discovery` (`event`)

| Event | Bedeutung |
|--------|-----------|
| `environment` | Spotify-Key, Spotify installiert, Notification-Listener, ID5 (beim Car-Start und beim Öffnen der Musikkliste) |
| `probe_batch_start` | Wie viele MediaBrowser-Apps probiert werden |
| `probe_no_controller` | Connector konnte keinen Controller erzeugen (typisch Spotify ohne Key/OAuth) |
| `probe_timeout` | 2 s Wartezeit ohne Abschluss |
| `probe_finished` | connectable/browseable/searchable pro App |
| `media_sessions` | Aktive MediaSessions + Notification-Zugriff |
| `am_sync` | `validCount`, `amRegisterCount`, ID5/Spotify-AM-Filter, `registered[]` mit `amAppId` |
| `spotify_connect_failed` | App-Remote-Fehlerklasse + Kurztext |

### Etch-RPC

| Richtung | Abdeckung |
|----------|-----------|
| **rpc_out** | Manuelle Logs (Musik-RHMI, AM, AV) + **Server-Proxy** für Library-Calls. |
| **rpc_in** | HU-Callbacks: `rhmi_onActionEvent` (strukturiert), `rhmi_checkResource` (Ergebnis), `rhmi_setResource` (Outcome), `am_onAppEvent`, `av_*`, … |

### `rhmi_setData` (`type=rpc_out`, `method=rhmi_setData`)

| Feld | Bedeutung |
|------|-----------|
| `source` | `rhmi_bg` (async `_begin_rhmi_setData`), `rhmi_sync` (synchroner Server-Proxy), ggf. `music`/`carprober` |
| `detail.handle` | RHMI-Handle |
| `detail.modelId` | Modell-ID |
| `detail.valueKind` | `int` \| `bool` \| `string` \| `bytes` \| `resourceId` \| `dataTable` \| `other` |
| `detail.table*` | bei `dataTable`: Fenster in virtuellen Listen (`fromRow`, `numRows`, `totalRows`, …) |
| `detail.byteLength` | nur bei `bytes` (Cover-JPEG → Länge, **kein Inhalt**) |
| `detail.stringLength` | nur bei `string` (**kein Klartext**) |
| `detail.resourceId` / `detail.intValue` / `detail.boolValue` | skalare Werte |
| `detail.outcome` | optional bei Fehler: `exception` |
| `detail.value` | Legacy-Kurzform (`bytes:4096`, …) für alte Auswerter |

### `rhmi_checkResource` / `rhmi_setResource`

| Schritt | Felder |
|---------|--------|
| Anfrage (`rpc_out`) | `handle`, `resourceType`, `byteLength`, `md5Prefix` (8 Hex), `name` |
| Antwort check (`rpc_in`) | `result` `true`/`false`/`missing`, `elapsedMs`, optional `exceptionText` (≤160 Zeichen) |
| `rhmi_setResource` (`rpc_out`) | wie Anfrage + `afterCheck` / `priorCheckResult` wenn auf false ein Set folgte |
| Outcome set (`rpc_in`) | `outcome` `ok`/`HU_EXCEPTION`, `elapsedMs` |

### `rhmi_onActionEvent` / `rhmi_ackActionEvent`

| Feld | Bedeutung |
|------|-----------|
| `actionId` | HU-Aktionsnummer (z. B. 336) |
| `actionKey` | technische Zuordnung aus geladener DESCRIPTION (`targetState=…`, `targetModel=…`) oder `UNKNOWN` |
| `ident` | RHMI-App-Ident (z. B. `me.hufman.androidautoidrive.music`) |
| `ack.success` | `true`/`false` |
| `ack.elapsedMs` | Zeit seit `onActionEvent`, wenn zuordenbar |

### `manifest.json` (pro Upload neu)

| Feld | Bedeutung |
|------|-----------|
| `versionName` / `versionCode` | **Installierte** labdbg-APK (nicht 14.12.-Installationszeit) |
| `capturedAt` | UTC-Zeitpunkt **dieses** Uploads |
| `artifacts` | tatsächlich hochgeladene Dateien |
| `journalRotated` | ob Journals nach Upload geleert/archiviert wurden |
| `previousUploadAt` | vorheriges `capturedAt`, falls vorhanden |
| `flavor` | z. B. `nomapNonalyticsFull` |

### Auswertung auf dem Host

```bash
python3 scripts/analyze-lab-music-journal.py \
  ~/idrive-lab/inbox/aaidrive-lab-*/remoting-journal.jsonl \
  --since 2026-12-22 \
  --manifest ~/idrive-lab/inbox/aaidrive-lab-*/manifest.json
```

Ausgabe enthält u. a. `rhmi_setData` nach `source`/`valueKind`, eine `rhmi_checkResource`-Tabelle und `actionId`→`actionKey`/`ack`-Zeiten. Warnung, wenn `manifest.capturedAt` älter als das erste Journal-Event ist.

**Interpretation:** `environment.notificationListenerGranted=false` → Block-Icon in der Musikkliste. `am_sync.amRegisterCount=0` bei `validCount>0` → ID5-Filter oder AM-Fehler. `am_registerApp` in `rpc_out` bestätigt HU-Registrierung. `av_requestConnection` ohne `av_connectionGranted` → AV-Context blockiert.

**iDriveLab-Kontext (F20 22.12.):** Tagesauswertung und Dist-Hinweise im Repo **iDriveLab** —
`docs/lab-results/lab-results-20261222-aaidrive-labdbg-music-diagnostics.md` und
`docs/lab-results/lab-results-20261222-f20-basic-tagesauswertung.md` (Abschnitt 3).