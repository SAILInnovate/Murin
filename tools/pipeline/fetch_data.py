#!/usr/bin/env python3
"""Download the free Great Britain source data for the map pack.

Everything comes from official open-data sources:
  * Ordnance Survey OpenData (Open Government Licence) via the OS Downloads API (no key needed)
  * OpenStreetMap extract from Geofabrik (ODbL)
  * OSTN15 transformation grid from the PROJ CDN (derived from Ordnance Survey's OSTN15)

Each product goes in its own directory under $OSMAPS_DATA (default ~/osmaps-data).
Downloads resume if interrupted, and OS files are checked against the MD5 the API publishes.
Usage:  fetch_data.py [name ...]     (no names = everything)
"""
import hashlib, json, os, subprocess, sys, urllib.request

DATA = os.environ.get("OSMAPS_DATA", os.path.expanduser("~/osmaps-data"))
API = "https://api.os.uk/downloads/v1/products"

# name -> (OS product id, file name inside that product)
OS_FILES = {
    "zoomstack": ("OpenZoomstack", "OS_Open_Zoomstack.mbtiles"),
    "names": ("OpenNames", "opname_csv_gb.zip"),
    "codepoint": ("CodePointOpen", "codepo_gb.zip"),
    "terrain50": ("Terrain50", "terr50_gagg_gb.zip"),
}
OTHER = {
    "osm": ("https://download.geofabrik.de/europe/great-britain-latest.osm.pbf", "great-britain-latest.osm.pbf"),
    "ostn15": ("https://cdn.proj.org/uk_os_OSTN15_NTv2_OSGBtoETRS.tif", "uk_os_OSTN15_NTv2_OSGBtoETRS.tif"),
}


def md5(path):
    h = hashlib.md5()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def curl(url, dest):
    # -C - resumes a partial file; -f fails on HTTP errors; -L follows redirects
    subprocess.run(["curl", "-fL", "-C", "-", "--retry", "5", "--retry-delay", "5", "-o", dest, url], check=True)


def fetch_os(name):
    pid, fname = OS_FILES[name]
    with urllib.request.urlopen(f"{API}/{pid}/downloads", timeout=60) as r:
        entries = json.load(r)
    e = next(x for x in entries if x["fileName"] == fname)
    if not e["url"].startswith("https://api.os.uk/"):
        sys.exit(f"unexpected download host for {name}: {e['url']}")
    d = os.path.join(DATA, name)
    os.makedirs(d, exist_ok=True)
    dest = os.path.join(d, fname)
    if os.path.exists(dest) and os.path.getsize(dest) == e["size"] and md5(dest) == e["md5"]:
        print(f"[{name}] already downloaded and verified")
        return
    print(f"[{name}] downloading {fname} ({e['size'] / 1e6:.0f} MB)")
    curl(e["url"], dest)
    if os.path.getsize(dest) != e["size"] or md5(dest) != e["md5"]:
        sys.exit(f"[{name}] checksum mismatch, delete {dest} and retry")
    print(f"[{name}] ok")


def fetch_other(name):
    url, fname = OTHER[name]
    d = os.path.join(DATA, name)
    os.makedirs(d, exist_ok=True)
    dest = os.path.join(d, fname)
    print(f"[{name}] downloading {url}")
    curl(url, dest)
    print(f"[{name}] ok ({os.path.getsize(dest) / 1e6:.0f} MB)")


if __name__ == "__main__":
    names = sys.argv[1:] or list(OS_FILES) + list(OTHER)
    for n in names:
        (fetch_os if n in OS_FILES else fetch_other)(n)
