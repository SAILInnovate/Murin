#!/usr/bin/env python3
"""Prepare a Murin map pack folder for GitHub Releases (every asset strictly under 2 GB).

Splits any file larger than MAX_PART_BYTES (default 1.40 GB) into `.part1`, `.part2`, ...
and writes `gb-release.json` which the Murin Android app reads when the user taps
"Download Great Britain".

Usage:
    ./prepare_release.py ~/osmaps-data/packs/gb ~/osmaps-data/release-gb
"""
import json
import os
import shutil
import sys

MAX_PART_BYTES = 1_400_000_000  # 1.40 GB — safely below GitHub Releases' 2 GiB cap
FILE_ORDER = ["manifest.json", "places.db", "dem.bin", "paths.pmtiles", "routing.bin", "basemap.pmtiles"]


def split_file(src: str, out_dir: str, name: str) -> list[dict]:
    size = os.path.getsize(src)
    if size <= MAX_PART_BYTES:
        dst = os.path.join(out_dir, name)
        if os.path.exists(dst):
            os.remove(dst)
        try:
            os.link(src, dst)
        except OSError:
            shutil.copy2(src, dst)
        return [{"asset": name, "size": size}]

    parts = []
    idx = 1
    written_total = 0
    with open(src, "rb") as fin:
        while written_total < size:
            chunk_goal = min(MAX_PART_BYTES, size - written_total)
            part_name = f"{name}.part{idx}"
            part_path = os.path.join(out_dir, part_name)
            rem = chunk_goal
            with open(part_path, "wb") as fout:
                while rem > 0:
                    buf = fin.read(min(8 * 1024 * 1024, rem))
                    if not buf:
                        break
                    fout.write(buf)
                    rem -= len(buf)
            actual = os.path.getsize(part_path)
            assert actual == chunk_goal, f"Short write for {part_name}: {actual} != {chunk_goal}"
            parts.append({"asset": part_name, "size": actual})
            written_total += actual
            idx += 1
    assert written_total == size
    return parts


def main() -> None:
    if len(sys.argv) != 3:
        sys.exit("Usage: prepare_release.py <pack-dir> <out-release-dir>")
    pack_dir, out_dir = os.path.abspath(sys.argv[1]), os.path.abspath(sys.argv[2])
    os.makedirs(out_dir, exist_ok=True)

    manifest_path = os.path.join(pack_dir, "manifest.json")
    with open(manifest_path, "r", encoding="utf-8") as f:
        manifest = json.load(f)

    files_entry = []
    total_bytes = 0
    for name in FILE_ORDER:
        src = os.path.join(pack_dir, name)
        if not os.path.isfile(src):
            continue
        size = os.path.getsize(src)
        parts = split_file(src, out_dir, name)
        files_entry.append({"target": name, "size": size, "parts": parts})
        total_bytes += size
        print(f"  {name:18s} {size / 1e6:7.1f} MB -> {', '.join(p['asset'] for p in parts)}")

    catalog = {
        "id": "gb",
        "name": manifest.get("name", "Great Britain"),
        "builtAt": manifest.get("builtAt"),
        "totalBytes": total_bytes,
        "files": files_entry,
    }
    catalog_path = os.path.join(out_dir, "gb-release.json")
    with open(catalog_path, "w", encoding="utf-8") as f:
        json.dump(catalog, f, indent=2)
    print(f"\nReady to upload to GitHub Release tag `maps-gb`: {out_dir}")
    print(f"Total map pack size: {total_bytes / 1e9:.2f} GB ({len(os.listdir(out_dir))} assets)")


if __name__ == "__main__":
    main()
