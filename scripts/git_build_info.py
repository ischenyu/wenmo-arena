#!/usr/bin/env python3
"""Print git metadata as Go -ldflags values for buildinfo."""
from __future__ import annotations

import argparse
import base64
import json
import subprocess

FIELDS = "\x1f"
RECORDS = "\x1e"


def git(*args: str) -> str:
    return subprocess.check_output(["git", *args], text=True, stderr=subprocess.DEVNULL).strip()


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--format", choices=["ldflags", "json", "releases-b64"], default="ldflags")
    args = parser.parse_args()
    commit = git("rev-parse", "HEAD")
    short = git("rev-parse", "--short", "HEAD")
    date = git("show", "-s", "--format=%cI", "HEAD")
    raw = git("log", "-n", "20", f"--pretty=format:%H{FIELDS}%h{FIELDS}%cI{FIELDS}%s{FIELDS}%b{RECORDS}")
    releases = []
    for record in raw.split(RECORDS):
        record = record.strip()
        if not record:
            continue
        parts = record.split(FIELDS)
        if len(parts) < 4:
            continue
        releases.append({
            "hash": parts[0].strip(),
            "short": parts[1].strip(),
            "date": parts[2].strip(),
            "subject": parts[3].strip(),
            "body": parts[4].strip() if len(parts) > 4 else "",
        })
    releases_b64 = base64.b64encode(
        json.dumps(releases, ensure_ascii=False, separators=(",", ":")).encode()
    ).decode()
    if args.format == "json":
        print(json.dumps({"commit": commit, "short": short, "date": date, "releases": releases}, ensure_ascii=False, indent=2))
        return
    if args.format == "releases-b64":
        print(releases_b64)
        return
    print(
        f"-X wenmo-arena/internal/buildinfo.Commit={commit} "
        f"-X wenmo-arena/internal/buildinfo.CommitShort={short} "
        f"-X wenmo-arena/internal/buildinfo.CommitDate={date} "
        f"-X wenmo-arena/internal/buildinfo.ReleasesBase64={releases_b64}"
    )


if __name__ == "__main__":
    main()
