#!/usr/bin/env python3
"""Write manifest.json for a finished pack folder.

The manifest records each file's exact size so the app can tell an interrupted copy (USB, MTP, cloud drive)
from a complete one, which matters when the basemap alone is ~2.6 GB.

Usage: make_manifest.py <pack-dir> "<title>" [minlon,minlat,maxlon,maxlat]
"""
import datetime, json, os, sys

pack, title = sys.argv[1], sys.argv[2]
bbox = [float(x) for x in sys.argv[3].split(",")] if len(sys.argv) > 3 else [-8.7, 49.8, 1.9, 60.9]
names = ["basemap.pmtiles", "paths.pmtiles", "places.db", "dem.bin", "routing.bin"]
files = {n: os.path.getsize(os.path.join(pack, n)) for n in names if os.path.isfile(os.path.join(pack, n))}
manifest = {
    "name": title,
    "builtAt": datetime.date.today().isoformat(),
    "bbox": bbox,
    "files": files,
    "attribution": ("Contains OS data © Crown copyright and database right %d. © OpenStreetMap contributors. "
                    "Contains Royal Mail data © Royal Mail copyright and database right %d. "
                    "Contains National Statistics data © Crown copyright and database right %d.") % ((datetime.date.today().year,) * 3),
}
with open(os.path.join(pack, "manifest.json"), "w") as f:
    json.dump(manifest, f, indent=2)
print(f"{pack}/manifest.json: {len(files)} files, {sum(files.values()) / 1e9:.2f} GB")
