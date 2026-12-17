#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Bump the app version in version.properties.

Every release MUST use a higher versionCode so Android accepts it as an
update that installs on top of the previous install.

usage: prepare_release.py <versionName> [versionCode]
    e.g.  prepare_release.py 1.0.1        # auto-increments versionCode
          prepare_release.py 1.0.1 2
"""

import os
import re
import sys

PROPS = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "version.properties")


def main():
    if len(sys.argv) not in (2, 3):
        print(__doc__, file=sys.stderr)
        return 2
    name = sys.argv[1].strip()
    if not re.fullmatch(r"\d+\.\d+(\.\d+)?([-+][0-9A-Za-z.\-+]+)?", name):
        print("versionName must look like 1.0.1", file=sys.stderr)
        return 2

    cur_code, cur_name = 1, "0.0"
    if os.path.exists(PROPS):
        with open(PROPS, encoding="utf-8") as f:
            for line in f:
                m = re.match(r"VERSION_CODE=(\d+)", line)
                if m:
                    cur_code = int(m.group(1))
                m = re.match(r"VERSION_NAME=(\S+)", line)
                if m:
                    cur_name = m.group(1)

    code = int(sys.argv[2]) if len(sys.argv) == 3 else cur_code + 1
    if code <= cur_code:
        print("versionCode %d must be greater than current %d" % (code, cur_code), file=sys.stderr)
        return 2

    with open(PROPS, "w", encoding="utf-8") as f:
        f.write("VERSION_CODE=%d\nVERSION_NAME=%s\n" % (code, name))
    print("version.properties -> VERSION_CODE=%d VERSION_NAME=%s" % (code, name))
    return 0


if __name__ == "__main__":
    sys.exit(main())
