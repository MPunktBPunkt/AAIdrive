#!/usr/bin/env python3
"""Summarize AAIdrive labdbg music/AM/AV signals in remoting-journal.jsonl."""
from __future__ import annotations

import argparse
import json
import sys
from collections import Counter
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


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("journal", type=Path, help="remoting-journal.jsonl path")
    parser.add_argument("--since", help="Only events with ts prefix, e.g. 2026-12-22")
    args = parser.parse_args()
    if not args.journal.is_file():
        print(f"missing: {args.journal}", file=sys.stderr)
        return 1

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