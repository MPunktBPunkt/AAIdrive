# AAIdrive labdbg — Research Capture

Zentrale Evidence-Schicht für BMW-RHMI-Forschung auf dem Telefon. Ergänzt die Legacy-Pfade unter `files/lab/` (remoting-journal, sas-wire, Lab-Diagnose senden).

## Leitgedanke

1. **START** (Kommentar / optionale Capture-ID)
2. Definierte Aktion am Fahrzeug / in der App
3. Optional **Beobachtung** (HU-Sicht, `HUMAN_OBSERVED`)
4. **STOP** → Bundle unter `files/lab/captures/<captureId>/`
5. **Capture zum Research-Host senden** → `~/idrive-lab/inbox/aaidrive-captures/<captureId>/`

`SAS_WIRE_DEBUG` (labdbg-APK) schaltet die Lab-Instrumentierung frei; **volle Aufzeichnung** nur bei laufendem Capture (`START` … `STOP`).

## UI

**Einstellungen → Research-Host (SSH)** (labdbg): Bereich **Research Capture** mit START / STOP / Beobachtung / SFTP-Upload.

### ADB (labdbg, ohne UI-Taps)

```bash
PKG=me.hufman.androidautoidrive.labdbg
adb shell am start -a me.hufman.androidautoidrive.lab.action.CAPTURE_START \
  -n $PKG/me.hufman.androidautoidrive.lab.LabCaptureCommandActivity \
  --es comment "AM register probe" --es captureId "CAP-20261230-AM-001"
# … Menü / Musik am Handy nutzen …
adb shell am start -a me.hufman.androidautoidrive.lab.action.CAPTURE_STOP_SEND \
  -n $PKG/me.hufman.androidautoidrive.lab.LabCaptureCommandActivity
adb shell run-as $PKG cat files/lab/capture-cmd-last.txt
```

## Architektur

```
Car Apps (Music, Notification, Map, …)
        │
        ▼
LabEtch + LabRemotingServerProxy + LabRemotingProxy
        │
        ▼
ResearchCapture (runtime gate)
        │
        ├── capture.jsonl      (typisierte Events)
        ├── observations.jsonl
        ├── metadata.json / summary.json
        └── resources/, descriptions/, mirror/frames/, cds/, audio/
```

- **ASYNC_BG** — `RHMIApplicationEtchBackground` (`source=rhmi_bg`)
- **APP** — `LabRhmiApplicationTrace` (Sync-Fallback, korreliert mit Proxy)
- **PROXY_SYNC** — JDK-Proxy auf `BMWRemotingServer` (`rhmi_sync`)
- **HU_CALLBACK** — `LabRemotingProxy` auf `BMWRemotingClient`

`LabRhmiEtch.unwrapServer` stellt sicher, dass der Journal-Proxy `RemoteBMWRemotingServer` nicht maskiert (Acceptance: Musik-Browse liefert wieder `rhmi_bg`-`setData`).

## Event-Typen (`capture.jsonl`)

| type | Bedeutung |
|------|-----------|
| `CAPTURE_START` / `CAPTURE_STOP` | Session-Grenzen |
| `CONNECTION` | Etch-Host/Port |
| `RHMI_CALL` / `RHMI_DATA` / `RHMI_EVENT` | Phone↔HU RHMI |
| `RHMI_ACK_PHASE` | ACK-Lebenszyklus-Fakten (ohne HU-Inferenz) |
| `AM_CALL` / `AV_CALL` | App Manager / Audio Video |
| `CDS_EVENT` | CDS (gefiltert wie `LabRemotingCdsFilter`, Werte im Capture-Modus vollständiger) |
| `RESOURCE` | RHMI-Ressourcen + Artefakte |
| `MIRROR_FRAME` | Screen-Mirror inkl. optionaler JPEG-Artefakte |
| `HUMAN_OBSERVATION` | Operator-Sicht (`HUMAN_OBSERVED`) |
| `ERROR` | Fehler während Capture |

Felder: `sequenceId`, `captureId`, `correlationId`, `layer`, `source`, `method`, `detail`, `result`, `exception`.

## Payloads

Forschungsmodus auf dem eigenen Lab-Telefon:

- RHMI-**Strings**, **DataTables** (Zellen), **IMAGEDATA** als Binär-Artefakte + SHA-256
- **DESCRIPTION** als XML + `descriptions/parsed-*.json`
- Mirror-Frames unter `mirror/frames/` (Policy default **ALL**, sampler in `ResearchCaptureMirrorPolicy`)

**Nicht** exportieren: private Schlüssel, Keystore-Material. SAS/Zertifikate wie bestehende Lab-Regeln.

## ACK-Phasen

Getrennte Fakten: `ACTION_RECEIVED`, `TARGET_RESOLVED`, `TARGET_DATA_SENT`, `ACK_SENT`. Kein automatisches `ACK_ACCEPTED` oder `VISIBLE`.

## Auswertung

Bundle auf dem Host entpacken; `capture.jsonl` zeitlich mit `observations.jsonl` korrelieren. Keine automatische Protokoll-Interpretation im Capture — Klassifikation MEASURED / INFERRED erfolgt in Research Engine / Audit.

## Build

```bash
./scripts/build-lab-apk.sh
# → ~/idrive-lab/dist/AAIdrive-labdbg-debug.apk
```

`metadata.json` enthält `LAB_GIT_COMMIT` (Gradle), `versionName`, `schemaVersion`.

## Grenzen (bekannte UNKNOWNs)

- `rhmi_setState` — nur erfasst, wenn die Etch-Methode auf dem Server existiert und aufgerufen wird (feldabhängig).
- Bluetooth/A2DP-Telemetrie — nur soweit über vorhandene AV/MediaSession-Pfade sichtbar; zeitliche Nähe ≠ Kausalität.
- Async-Fehler bei `setProperty`/`triggerEvent` — Mailbox-Exceptions teils nur in Logcat, nicht immer als HU-Rückgabe belegbar.

## Tests

`./gradlew :app:testNomapNonalyticsFullDebugUnitTest` — u. a. `ResearchCaptureTest`, `LabRhmiEtchTest`, `LabRemotingJournalFormatTest`.