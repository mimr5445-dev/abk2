#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""ABKDIFF1 delta generator.

Builds a compact binary patch that reconstructs `new` from `old`.
Used to publish *updates only*: users download the small patch instead of
the full APK, and the patch is applied on top of the currently installed APK.

Format (little-endian):
    offset   0 : magic  "ABKDIFF1"            (8 bytes)
    offset   8 : new_size                     (u64)
    offset  16 : sha256(new)                  (32 bytes)
    offset  48 : op_count                     (u32)
    offset  52 : zlib-deflate stream of op_count records:
                   INSERT: 0x00, u32 length, <length> raw bytes
                   COPY:   0x01, u64 old_offset, u32 length
"""

import hashlib
import struct
import sys
import zlib

MAGIC = b"ABKDIFF1"
HEADER_SIZE = 52

ANCHOR = 16          # bytes matched at a candidate position before extending
STRIDE = 8           # index stride over `old`
MIN_MATCH = 24       # minimum COPY length to be worth an op
MAX_CANDS = 3        # candidate positions kept per anchor key


def build_index(old: bytes) -> dict:
    idx = {}
    limit = len(old) - ANCHOR + 1
    for i in range(0, max(limit, 0), STRIDE):
        key = old[i:i + ANCHOR]
        lst = idx.get(key)
        if lst is None:
            idx[key] = [i]
        elif len(lst) < MAX_CANDS:
            lst.append(i)
    return idx


def extend_forward(old: bytes, oi: int, new: bytes, p: int) -> int:
    """Length of the common prefix of old[oi:] and new[p:] (fast chunked scan)."""
    limit = min(len(old) - oi, len(new) - p)
    l = 0
    while l + 64 <= limit and old[oi + l:oi + l + 64] == new[p + l:p + l + 64]:
        l += 64
    while l < limit and old[oi + l] == new[p + l]:
        l += 1
    return l


def make_ops(old: bytes, new: bytes):
    """Greedy matcher -> list of ops: ('insert', bytes) | ('copy', off, len)."""
    idx = build_index(old)
    ops = []
    pending = bytearray()
    p = 0
    n = len(new)
    while p < n:
        best_off = -1
        best_len = 0
        if p + ANCHOR <= n:
            for cand in idx.get(new[p:p + ANCHOR], ()):
                l = extend_forward(old, cand, new, p)
                if l > best_len:
                    best_len = l
                    best_off = cand
                    if l >= 1 << 16:
                        break
        if best_len >= MIN_MATCH:
            if pending:
                ops.append(("insert", bytes(pending)))
                pending.clear()
            ops.append(("copy", best_off, best_len))
            p += best_len
        else:
            pending.append(new[p])
            p += 1
    if pending:
        ops.append(("insert", bytes(pending)))
    return ops


def encode_patch(new: bytes, ops) -> bytes:
    comp = zlib.compressobj(9)
    parts = []
    for op in ops:
        if op[0] == "insert":
            data = op[1]
            raw = struct.pack("<BI", 0, len(data)) + data
        else:
            raw = struct.pack("<BQI", 1, op[1], op[2])
        parts.append(comp.compress(raw))
    parts.append(comp.flush())
    payload = b"".join(parts)
    header = (
        MAGIC
        + struct.pack("<Q", len(new))
        + hashlib.sha256(new).digest()
        + struct.pack("<I", len(ops))
    )
    return header + payload


def make_delta(old_path: str, new_path: str, out_path: str) -> dict:
    with open(old_path, "rb") as f:
        old = f.read()
    with open(new_path, "rb") as f:
        new = f.read()
    ops = make_ops(old, new)
    patch = encode_patch(new, ops)
    with open(out_path, "wb") as f:
        f.write(patch)
    return {
        "old_size": len(old),
        "new_size": len(new),
        "patch_size": len(patch),
        "op_count": len(ops),
    }


def main(argv):
    if len(argv) != 4:
        print("usage: make_delta.py <old_file> <new_file> <out_patch>", file=sys.stderr)
        return 2
    stats = make_delta(argv[1], argv[2], argv[3])
    saved = 0.0
    if stats["new_size"]:
        saved = 100.0 * (1.0 - stats["patch_size"] / stats["new_size"])
    print(
        "delta: {old_size} -> {new_size} bytes, patch {patch_size} bytes "
        "({ops} ops), saved {saved:.1f}%".format(ops=stats["op_count"], saved=saved, **stats)
    )
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
