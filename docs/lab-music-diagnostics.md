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

## Log-Tiefe (labdbg)

Alles landet in `files/lab/remoting-journal.jsonl` (SFTP-Upload mit **Lab-Diagnose senden**), plus RHMI-Blobs unter `rhmi/`, SAS unter `sas-wire/`.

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
| **rpc_out** | Manuelle Logs (Musik-RHMI, AM, AV) + **Server-Proxy** für Library-Calls (`rhmi_checkResource`, `rhmi_setResource`, `sas_*` pro Session, …). `rhmi_setData` ausgelassen (zu häufig; Hintergrund-RHMI loggt Samples). |
| **rpc_in** | HU-Callbacks: `rhmi_onActionEvent`, `am_onAppEvent`, `av_connectionGranted` / `Denied`, `av_requestPlayerState`, … |

### Auswertung auf dem Host

```bash
python3 scripts/analyze-lab-music-journal.py \
  ~/idrive-lab/inbox/aaidrive-lab-*/remoting-journal.jsonl \
  --since 2026-12-22
```

**Interpretation:** `environment.notificationListenerGranted=false` → Block-Icon in der Musikkliste. `am_sync.amRegisterCount=0` bei `validCount>0` → ID5-Filter oder AM-Fehler. `am_registerApp` in `rpc_out` bestätigt HU-Registrierung. `av_requestConnection` ohne `av_connectionGranted` → AV-Context blockiert.

**iDriveLab-Kontext (F20 22.12.):** Tagesauswertung und Dist-Hinweise im Repo **iDriveLab** —
`docs/lab-results/lab-results-20261222-aaidrive-labdbg-music-diagnostics.md` und
`docs/lab-results/lab-results-20261222-f20-basic-tagesauswertung.md` (Abschnitt 3).