#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Prepare release assets: full APK copy, delta update patch, and update.json.

The published `update.json` is what the Android app reads to discover updates.
It always points to the full APK, and — when a previous release APK is given —
also to a tiny delta patch ("update only") that the app applies on top of the
currently installed APK before installing.

update.json schema:
{
  "schema": 1,
  "versionCode": 2,
  "versionName": "1.0.1",
  "tag": "v1.0.1",
  "apk":    {"name": "...", "url": "...", "sha256": "...", "size": 123},
  "patch":  {"name": "...", "url": "...", "sha256": "...", "size": 45,
             "baseSha256": "...", "fromVersionCode": 1, "fromVersionName": "1.0.0"}
}
`patch` is omitted for the first release (nothing to update on top of).
"""

import argparse
import hashlib
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from make_delta import make_delta  # noqa: E402


def sha256_of(path: str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def asset_url(repo: str, tag: str, name: str) -> str:
    return "https://github.com/%s/releases/download/%s/%s" % (repo, tag, name)


def main():
    ap = argparse.ArgumentParser(description="Build release assets + update.json")
    ap.add_argument("--repo", required=True, help="owner/repo")
    ap.add_argument("--tag", required=True, help="release tag, e.g. v1.0.1")
    ap.add_argument("--version-code", required=True, type=int)
    ap.add_argument("--version-name", required=True)
    ap.add_argument("--new", required=True, help="path to the freshly built APK")
    ap.add_argument("--old", help="APK of the previous release (enables delta patch)")
    ap.add_argument("--old-tag", help="tag of the previous release (for patch naming)")
    ap.add_argument("--old-version-code", type=int, help="versionCode of the previous release")
    ap.add_argument("--out", default="dist", help="output directory")
    args = ap.parse_args()

    if args.version_code < 1:
        print("version-code must be >= 1", file=sys.stderr)
        return 2
    if args.old and not args.old_tag:
        print("--old requires --old-tag", file=sys.stderr)
        return 2

    os.makedirs(args.out, exist_ok=True)
    vname = args.version_name
    apk_asset = "EnginePreview-v%s.apk" % vname
    apk_out = os.path.join(args.out, apk_asset)
    with open(args.new, "rb") as src, open(apk_out, "wb") as dst:
        dst.write(src.read())

    manifest = {
        "schema": 1,
        "versionCode": args.version_code,
        "versionName": vname,
        "tag": args.tag,
        "apk": {
            "name": apk_asset,
            "url": asset_url(args.repo, args.tag, apk_asset),
            "sha256": sha256_of(apk_out),
            "size": os.path.getsize(apk_out),
        },
    }

    if args.old:
        old_tag = args.old_tag.lstrip("v")
        patch_asset = "update-from-v%s-to-v%s.patch" % (old_tag, vname)
        patch_out = os.path.join(args.out, patch_asset)
        stats = make_delta(args.old, apk_out, patch_out)
        saved = 100.0 * (1.0 - stats["patch_size"] / max(stats["new_size"], 1))
        print("delta patch: %d bytes (saved %.1f%% vs full APK)"
              % (stats["patch_size"], saved))
        manifest["patch"] = {
            "name": patch_asset,
            "url": asset_url(args.repo, args.tag, patch_asset),
            "sha256": sha256_of(patch_out),
            "size": os.path.getsize(patch_out),
            "baseSha256": sha256_of(args.old),
            "fromVersionName": old_tag,
        }
        if args.old_version_code is not None:
            manifest["patch"]["fromVersionCode"] = args.old_version_code

    manifest_path = os.path.join(args.out, "update.json")
    with open(manifest_path, "w", encoding="utf-8") as f:
        json.dump(manifest, f, ensure_ascii=False, indent=2)
        f.write("\n")

    # checksums.txt lets users verify their download is complete and intact
    # ("package invalid" on install is almost always a truncated download).
    checksum_path = os.path.join(args.out, "checksums.txt")
    with open(checksum_path, "w", encoding="utf-8") as f:
        f.write("# SHA-256 checksums for EnginePreview %s (%s)\n" % (args.tag, args.version_name))
        f.write("# verify download:  sha256sum <file>   must print the same hash\n")
        for name in sorted(os.listdir(args.out)):
            p = os.path.join(args.out, name)
            if os.path.isfile(p) and name != "checksums.txt":
                f.write("%s  %10d  %s\n" % (sha256_of(p), os.path.getsize(p), name))

    print("wrote:")
    for name in sorted(os.listdir(args.out)):
        print("  %s (%d bytes)" % (name, os.path.getsize(os.path.join(args.out, name))))
    return 0


if __name__ == "__main__":
    sys.exit(main())
