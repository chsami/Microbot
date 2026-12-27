#!/usr/bin/env python3
"""Convert Skretzo/shortest-path's collision-map.zip to the format Microbot ships.

Upstream stores four bits per tile (north open, east open, north wall, east wall) and adds
sea/ and sailing/ entries. Both planners here read two bits per tile (north open, east open)
and parse every entry name as X_Y, so an upstream zip cannot be copied in unconverted.

Usage: scripts/import-collision-map.py <upstream collision-map.zip> [output zip]
"""
import re
import sys
import zipfile
from pathlib import Path

DEFAULT_OUTPUT = Path(__file__).resolve().parent.parent / "runelite-client/src/main/resources/collision-map.zip"
REGION_NAME = re.compile(r"\d+_\d+")
UPSTREAM_PLANE_BYTES = 64 * 64 * 4 // 8
MAX_PLANES = 4

# Upstream byte (two tiles, four bits each) to a nibble (two tiles, two bits each).
NIBBLE = bytes((b & 0b11) | ((b >> 4 & 0b11) << 2) for b in range(256))


def convert(region: bytes) -> bytes:
    """Drop the wall flags; like BitSet.toByteArray(), leave out trailing zero bytes."""
    nibbles = region.translate(NIBBLE)
    if len(nibbles) % 2:
        nibbles += b"\0"
    return bytes(lo | hi << 4 for lo, hi in zip(nibbles[::2], nibbles[1::2])).rstrip(b"\0")


def main() -> None:
    if len(sys.argv) not in (2, 3):
        sys.exit(__doc__)
    output = Path(sys.argv[2]) if len(sys.argv) == 3 else DEFAULT_OUTPUT

    with zipfile.ZipFile(sys.argv[1]) as source:
        regions = {name: source.read(name) for name in source.namelist() if REGION_NAME.fullmatch(name)}
    if not regions:
        sys.exit("No region entries found")

    # A two-bit map never fills more than half of the four-bit size, so this catches a zip that
    # is already converted (or an older upstream one) before its flags are scrambled.
    longest = max(map(len, regions.values()))
    if not UPSTREAM_PLANE_BYTES * MAX_PLANES // 2 < longest <= UPSTREAM_PLANE_BYTES * MAX_PLANES:
        sys.exit(f"Longest region is {longest} bytes: not upstream's four-bits-per-tile format")

    written = 0
    with zipfile.ZipFile(output, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as target:
        for name in sorted(regions):
            data = convert(regions[name])
            if not data:
                continue
            # A fixed timestamp makes the same input give the same zip.
            target.writestr(zipfile.ZipInfo(name, (1980, 1, 1, 0, 0, 0)), data, zipfile.ZIP_DEFLATED, 9)
            written += 1
    print(f"Wrote {written} regions to {output}")


if __name__ == "__main__":
    main()
