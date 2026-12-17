#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Round-trip test for the ABKDIFF1 delta pipeline."""

import hashlib
import os
import random
import sys
import tempfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from apply_delta import apply_patch  # noqa: E402
from make_delta import make_delta  # noqa: E402


def build_pair(seed: int, size: int):
    rnd = random.Random(seed)
    old = bytes(rnd.getrandbits(8) for _ in range(size))
    new = bytearray(old)
    # simulate app updates: patches, inserts and deletions scattered around
    for _ in range(size // 2000 + 1):
        if len(new) < 64:
            break
        op = rnd.randrange(3)
        pos = rnd.randrange(len(new) - 1)
        if op == 0:  # overwrite a block
            n = rnd.randrange(8, 512)
            new[pos:pos + n] = os.urandom(n)
        elif op == 1:  # insert
            n = rnd.randrange(4, 256)
            new[pos:pos] = os.urandom(n)
        elif op == 2 and len(new) > 1024:  # delete
            n = rnd.randrange(4, 128)
            del new[pos:pos + n]
    return old, bytes(new)


def main():
    tmp = tempfile.mkdtemp(prefix="abkdiff-")
    failures = 0
    cases = [(1, 1 << 16), (2, 1 << 18), (3, 1 << 20), (4, 0), (5, 23)]
    for seed, size in cases:
        old, new = build_pair(seed, size)
        old_p = os.path.join(tmp, "old.bin")
        new_p = os.path.join(tmp, "new.bin")
        patch_p = os.path.join(tmp, "u.patch")
        out_p = os.path.join(tmp, "out.bin")
        with open(old_p, "wb") as f:
            f.write(old)
        with open(new_p, "wb") as f:
            f.write(new)
        stats = make_delta(old_p, new_p, patch_p)
        apply_patch(old_p, patch_p, out_p)
        with open(out_p, "rb") as f:
            got = f.read()
        ok = got == new and hashlib.sha256(got).digest() == hashlib.sha256(new).digest()
        ratio = (100.0 * stats["patch_size"] / stats["new_size"]) if stats["new_size"] else 0
        print("case seed=%d size=%d -> patch=%d (%.1f%% of new): %s"
              % (seed, size, stats["patch_size"], ratio, "OK" if ok else "FAIL"))
        if not ok:
            failures += 1

    # tamper test: a corrupt patch must be rejected
    old, new = build_pair(9, 4096)
    old_p = os.path.join(tmp, "old.bin")
    new_p = os.path.join(tmp, "new.bin")
    patch_p = os.path.join(tmp, "u.patch")
    out_p = os.path.join(tmp, "out.bin")
    with open(old_p, "wb") as f:
        f.write(old)
    with open(new_p, "wb") as f:
        f.write(new)
    make_delta(old_p, new_p, patch_p)
    with open(patch_p, "r+b") as f:
        f.seek(60)
        b = f.read(1)
        f.seek(60)
        f.write(bytes([b[0] ^ 0xFF]))
    try:
        apply_patch(old_p, patch_p, out_p)
        print("tamper test: FAIL (corrupt patch accepted)")
        failures += 1
    except Exception:
        print("tamper test: OK (corrupt patch rejected)")

    if failures:
        print("FAILED: %d case(s)" % failures)
        return 1
    print("All delta tests passed.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
