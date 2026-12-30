#!/usr/bin/env python3
"""Summarize AAIdrive labdbg music/AM/AV signals in remoting-journal.jsonl."""
from __future__ import annotations

import argparse
import json
import sys
from collections import Counter, defaultdict
from pathlib import Path


def iter_events(path: Path):
    with path.open(encoding="utf-8") as fh:
        for line in fh:
            line = line.strip()
            if not line:
                continue
            try:
                yield json.loads(line)
            except json.JSONDecodeError:
                continue


def setdata_stats(events: list[dict]) -> None:
    by_source: Counter[str] = Counter()
    by_kind: Counter[str] = Counter()
    bytes_rows: list[tuple[int, int]] = []
    for ev in events:
        if ev.get("type") != "rpc_out" or ev.get("method") != "rhmi_setData":
            continue
        by_source[ev.get("source", "?")] += 1
        detail = ev.get("detail") or {}
        kind = detail.get("valueKind")
        if kind == "dataTable":
            by_kind["dataTable"] += 1
            continue
        if not kind and "value" in detail:
            val = str(detail.get("value", ""))
            if val.startswith("bytes:"):
                kind = "bytes"
                by_kind[kind] += 1
                try:
                    bytes_rows.append((int(detail.get("modelId", -1)), int(val.split(":", 1)[1])))
                except ValueError:
                    pass
                continue
        if not kind:
            kind = "legacy"
        by_kind[kind] += 1
        if kind == "bytes":
            bytes_rows.append(
                (int(detail.get("modelId", -1)), int(detail.get("byteLength", 0))),
            )
    print("\n## rhmi_setData by source")
    for name, count in sorted(by_source.items()):
        print(f"  {name}: {count}")
    print("\n## rhmi_setData by valueKind")
    for name, count in sorted(by_kind.items()):
        print(f"  {name}: {count}")
    if bytes_rows:
        print("\n## rhmi_setData bytes (modelId, byteLength)")
        for model_id, length in bytes_rows[:40]:
            print(f"  modelId={model_id} byteLength={length}")
        if len(bytes_rows) > 40:
            print(f"  ... +{len(bytes_rows) - 40} more")


def check_resource_table(events: list[dict]) -> None:
    requests: list[dict] = []
    results: dict[tuple, dict] = {}
    set_outcomes: list[dict] = []
    for ev in events:
        method = ev.get("method")
        detail = ev.get("detail") or {}
        if method == "rhmi_checkResource" and ev.get("type") == "rpc_out":
            requests.append({"ts": ev.get("ts"), **detail})
        elif method == "rhmi_checkResource" and ev.get("type") == "rpc_in":
            key = (detail.get("handle"), detail.get("resourceType"))
            results[key] = detail
        elif method == "rhmi_setResource" and ev.get("type") == "rpc_in":
            set_outcomes.append(detail)
    if not requests:
        return
    print("\n## rhmi_checkResource")
    print("ts | type | byteLength | md5Prefix | result | elapsedMs | setResource follow-up")
    for req in requests:
        key = (req.get("handle"), req.get("resourceType"))
        res = results.get(key, {})
        after = any(
            o.get("resourceType") == req.get("resourceType") and o.get("handle") == req.get("handle")
            for o in set_outcomes
        )
        print(
            f"  {req.get('ts')} | {req.get('resourceType')} | {req.get('byteLength')} | "
            f"{req.get('md5Prefix', '')} | {res.get('result', '?')} | {res.get('elapsedMs', '?')} | "
            f"{'yes' if after else 'no'}"
        )


def action_table(events: list[dict]) -> None:
    on_events: dict[tuple, dict] = {}
    acks: list[dict] = []
    for ev in events:
        if ev.get("type") == "rpc_in" and ev.get("method") == "rhmi_onActionEvent":
            d = ev.get("detail") or {}
            key = (d.get("handle"), d.get("actionId"))
            on_events[key] = d
        elif ev.get("type") == "rpc_out" and ev.get("method") == "rhmi_ackActionEvent":
            acks.append(ev.get("detail") or {})
    if not on_events and not acks:
        return
    print("\n## rhmi actions (onActionEvent → ack)")
    for ack in acks[:60]:
        key = (ack.get("handle"), ack.get("actionId"))
        on_ev = on_events.get(key, {})
        print(
            f"  actionId={ack.get('actionId')} actionKey={ack.get('actionKey', on_ev.get('actionKey', '?'))} "
            f"success={ack.get('success')} elapsedMs={ack.get('elapsedMs', '?')}"
        )


def manifest_warnings(manifest_path: Path, events: list[dict]) -> None:
    if not manifest_path.is_file():
        return
    try:
        manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError):
        return
    captured = str(manifest.get("capturedAt", ""))
    version = manifest.get("versionName")
    first_ts = min((str(e.get("ts", "")) for e in events if e.get("ts")), default="")
    print("\n## manifest")
    print(f"  versionName={version!r} capturedAt={captured!r} journalRotated={manifest.get('journalRotated')}")
    if not version:
        print("  ⚠ versionName missing")
    if captured and first_ts and captured < first_ts:
        print(f"  ⚠ capturedAt older than first journal event ({first_ts})")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("journal", type=Path, help="remoting-journal.jsonl path")
    parser.add_argument("--since", help="Only events with ts prefix, e.g. 2026-12-22")
    parser.add_argument("--manifest", type=Path, help="Optional manifest.json beside upload")
    args = parser.parse_args()
    if not args.journal.is_file():
        print(f"missing: {args.journal}", file=sys.stderr)
        return 1

    filtered = []
    music_events: Counter[str] = Counter()
    rpc_out: Counter[str] = Counter()
    rpc_in: Counter[str] = Counter()
    last_am_sync = None
    last_env = None
    spotify_fails = 0

    for ev in iter_events(args.journal):
        ts = ev.get("ts", "")
        if args.since and not str(ts).startswith(args.since):
            continue
        filtered.append(ev)
        typ = ev.get("type", "")
        if typ == "music_discovery":
            name = ev.get("event", "?")
            music_events[name] += 1
            if name == "am_sync":
                last_am_sync = ev.get("detail")
            elif name == "environment":
                last_env = ev.get("detail")
            elif name == "spotify_connect_failed":
                spotify_fails += 1
        elif typ == "rpc_out":
            rpc_out[ev.get("method", "?")] += 1
        elif typ == "rpc_in":
            rpc_in[ev.get("method", "?")] += 1

    print(f"# {args.journal}")
    if args.since:
        print(f"since: {args.since}")
    print("\n## music_discovery events")
    for name, count in sorted(music_events.items()):
        print(f"  {name}: {count}")
    print("\n## rpc_out (top 20)")
    for method, count in rpc_out.most_common(20):
        print(f"  {method}: {count}")
    print("\n## rpc_in / HU callbacks (top 15)")
    for method, count in rpc_in.most_common(15):
        print(f"  {method}: {count}")

    setdata_stats(filtered)
    check_resource_table(filtered)
    action_table(filtered)

    manifest_path = args.manifest or args.journal.parent / "manifest.json"
    manifest_warnings(manifest_path, filtered)

    if last_env:
        print("\n## last environment snapshot")
        print(json.dumps(last_env, indent=2, sort_keys=True))
    if last_am_sync:
        print("\n## last am_sync")
        print(json.dumps(last_am_sync, indent=2, sort_keys=True))
    if spotify_fails:
        print(f"\nspotify_connect_failed: {spotify_fails}")
    am_reg = rpc_out.get("am_registerApp", 0)
    if am_reg == 0 and music_events.get("am_sync", 0) > 0:
        print("\n⚠ am_registerApp count 0 but am_sync logged — check validApps / notification access")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())