#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""ABKDIFF1 patch applier (reference implementation, used by tests and tooling).

The Android app ships an identical Kotlin implementation
(app/src/main/java/com/example/update/DeltaPatcher.kt).
"""

import hashlib
import struct
import sys
import zlib

MAGIC = b"ABKDIFF1"
HEADER_SIZE = 52


class PatchError(Exception):
    pass


def apply_patch(old_path: str, patch_path: str, out_path: str) -> dict:
    with open(patch_path, "rb") as f:
        patch = f.read()
    if len(patch) < HEADER_SIZE or patch[:8] != MAGIC:
        raise PatchError("bad magic / truncated patch")
    new_size, = struct.unpack_from("<Q", patch, 8)
    new_sha = patch[16:48]
    op_count, = struct.unpack_from("<I", patch, 48)

    try:
        stream = zlib.decompress(patch[HEADER_SIZE:])
    except zlib.error as exc:
        raise PatchError("corrupt payload: %s" % exc)

    with open(old_path, "rb") as f:
        old = f.read()

    out = bytearray()
    pos = 0
    try:
        for _ in range(op_count):
            code = stream[pos]
            pos += 1
            if code == 0:  # INSERT
                ln, = struct.unpack_from("<I", stream, pos)
                pos += 4
                out += stream[pos:pos + ln]
                pos += ln
            elif code == 1:  # COPY
                off, ln = struct.unpack_from("<QI", stream, pos)
                pos += 12
                if off + ln > len(old):
                    raise PatchError("copy range outside old file")
                out += old[off:off + ln]
            else:
                raise PatchError("unknown op %d" % code)
    except (IndexError, struct.error) as exc:
        raise PatchError("truncated op stream: %s" % exc)

    if len(out) != new_size:
        raise PatchError("size mismatch: got %d expected %d" % (len(out), new_size))
    if hashlib.sha256(out).digest() != new_sha:
        raise PatchError("sha256 mismatch after patching")

    with open(out_path, "wb") as f:
        f.write(out)
    return {"new_size": new_size, "op_count": op_count}


def main(argv):
    if len(argv) != 4:
        print("usage: apply_delta.py <old_file> <patch> <out_file>", file=sys.stderr)
        return 2
    stats = apply_patch(argv[1], argv[2], argv[3])
    print("applied: %d bytes (%d ops)" % (stats["new_size"], stats["op_count"]))
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main(sys.argv))
    except PatchError as exc:
        print("patch failed: %s" % exc, file=sys.stderr)
        sys.exit(1)
