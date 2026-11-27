#!/usr/bin/env python3
"""Build places.db: the offline search database shipped with a map pack.

Inputs (from fetch_data.py):
  OS Open Names (CSV zip)  -> settlements, hills, valleys, woods, water, coast, stations
  Code-Point Open (CSV zip) -> every postcode with its easting/northing

Output: SQLite with
  places(id, name, name2, kind, local_type, sub, e, n, rank)   names with a National Grid position
  places_fts                                                     FTS4 prefix index over name + name2
  postcodes(pc, e, n)                                            WITHOUT ROWID, pc = "AB101AA" (no space)
  pc_districts(od, e, n)                                         centre of each outward code ("AB10")
  meta(key, value)

Positions are stored as National Grid metres (1 m ints). The app converts to lat/lon with OSTN15 when it
shows a result, so this file does not depend on any datum transform.

Usage: build_places.py <opname_csv_gb.zip> <codepo_gb.zip> <out.db> [minE minN maxE maxN]
"""
import csv, io, os, sqlite3, sys, zipfile

opnames, codepo, out = sys.argv[1:4]
bbox = tuple(float(x) for x in sys.argv[4:8]) if len(sys.argv) >= 8 else None


def inside(e, n):
    return bbox is None or (bbox[0] <= e <= bbox[2] and bbox[1] <= n <= bbox[3])


# kind: 0 settlement, 1 hill, 2 water, 3 wood, 4 coast, 5 transport, 6 landform/other
# rank: lower sorts first in results
KINDS = {
    ("populatedPlace", "City"): (0, 0), ("populatedPlace", "Town"): (0, 1),
    ("populatedPlace", "Village"): (0, 2), ("populatedPlace", "Hamlet"): (0, 3),
    ("populatedPlace", "Suburban Area"): (0, 3), ("populatedPlace", "Other Settlement"): (0, 4),
    ("landform", "Hill Or Mountain"): (1, 2), ("landform", "Island"): (6, 3),
    ("landform", "Valley"): (6, 4), ("landform", "Cirque Or Hollow"): (6, 4),
    ("landform", "Cliff Or Slope"): (6, 5), ("landform", "Other Landform"): (6, 5),
    ("landform", "Coastal Headland"): (4, 4), ("landform", "Other Coastal Landform"): (4, 5),
    ("hydrography", "Inland Water"): (2, 3), ("hydrography", "Waterfall"): (2, 4),
    ("hydrography", "Bay"): (4, 4), ("hydrography", "Tidal Water"): (4, 5), ("hydrography", "Channel"): (4, 5),
    ("landcover", "Woodland Or Forest"): (3, 5), ("landcover", "Wetland"): (3, 5),
    ("landcover", "Beach"): (4, 5), ("landcover", "Other Landcover"): (3, 6),
    ("transportNetwork", "Railway Station"): (5, 3), ("transportNetwork", "Bus Station"): (5, 5),
}

if os.path.exists(out):
    os.remove(out)
db = sqlite3.connect(out)
db.executescript("""
PRAGMA journal_mode=OFF; PRAGMA synchronous=OFF;
CREATE TABLE places(id INTEGER PRIMARY KEY, name TEXT NOT NULL, name2 TEXT, kind INTEGER NOT NULL,
                    local_type TEXT, sub TEXT, e INTEGER NOT NULL, n INTEGER NOT NULL, rank INTEGER NOT NULL);
CREATE TABLE postcodes(pc TEXT PRIMARY KEY, e INTEGER NOT NULL, n INTEGER NOT NULL) WITHOUT ROWID;
CREATE TABLE pc_districts(od TEXT PRIMARY KEY, e INTEGER NOT NULL, n INTEGER NOT NULL) WITHOUT ROWID;
CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT);
""")

# ---- Open Names -------------------------------------------------------------------------------
cols = None
rows = []
with zipfile.ZipFile(opnames) as z:
    header = z.read("Doc/OS_Open_Names_Header.csv").decode("utf-8-sig").strip().split(",")
    ix = {c: i for i, c in enumerate(header)}
    for name in z.namelist():
        if not (name.startswith("Data/") and name.endswith(".csv")):
            continue
        for r in csv.reader(io.TextIOWrapper(z.open(name), encoding="utf-8")):
            k = KINDS.get((r[ix["TYPE"]], r[ix["LOCAL_TYPE"]]))
            if not k or not r[ix["NAME1"]]:
                continue
            try:
                e, n = round(float(r[ix["GEOMETRY_X"]])), round(float(r[ix["GEOMETRY_Y"]]))
            except ValueError:
                continue
            if not inside(e, n):
                continue
            sub = r[ix["COUNTY_UNITARY"]] or r[ix["DISTRICT_BOROUGH"]] or r[ix["REGION"]]
            if r[ix["COUNTRY"]] and r[ix["COUNTRY"]] not in sub:
                sub = f"{sub}, {r[ix['COUNTRY']]}" if sub else r[ix["COUNTRY"]]
            rows.append((r[ix["NAME1"]], r[ix["NAME2"]] or None, k[0], r[ix["LOCAL_TYPE"]], sub or None, e, n, k[1]))
db.executemany("INSERT INTO places(name,name2,kind,local_type,sub,e,n,rank) VALUES (?,?,?,?,?,?,?,?)", rows)
print(f"places: {len(rows)}")

# FTS4 (available on every Android release; unicode61 folds case and common diacritics, so 'wrexham' finds 'Wrecsam')
db.executescript("""
CREATE VIRTUAL TABLE places_fts USING fts4(content="places", name, name2, tokenize=unicode61, prefix="2,3,4");
INSERT INTO places_fts(docid, name, name2) SELECT id, name, coalesce(name2,'') FROM places;
INSERT INTO places_fts(places_fts) VALUES('optimize');
CREATE INDEX places_rank ON places(rank);
""")

# ---- Code-Point Open --------------------------------------------------------------------------
pcs = []
od_sum = {}
with zipfile.ZipFile(codepo) as z:
    for name in z.namelist():
        if not (name.startswith("Data/CSV/") and name.endswith(".csv")):
            continue
        for r in csv.reader(io.TextIOWrapper(z.open(name), encoding="utf-8")):
            pc = r[0].replace(" ", "").upper()
            try:
                e, n = int(r[2]), int(r[3])
            except ValueError:
                continue  # a few have 0 / blank positions (e.g. non-geographic)
            if e == 0 or n == 0 or not inside(e, n):
                continue
            pcs.append((pc, e, n))
            od = pc[:-3]
            s = od_sum.setdefault(od, [0, 0, 0])
            s[0] += e; s[1] += n; s[2] += 1
db.executemany("INSERT INTO postcodes VALUES (?,?,?)", pcs)
db.executemany("INSERT INTO pc_districts VALUES (?,?,?)", [(k, round(v[0] / v[2]), round(v[1] / v[2])) for k, v in od_sum.items()])
print(f"postcodes: {len(pcs)}, districts: {len(od_sum)}")

db.executemany("INSERT INTO meta VALUES (?,?)", [
    ("built_from", "OS Open Names + Code-Point Open"),
    ("attribution", "Contains OS data © Crown copyright and database right 2026. "
                    "Contains Royal Mail data © Royal Mail copyright and database right 2026. "
                    "Contains National Statistics data © Crown copyright and database right 2026."),
])
db.commit()
db.execute("VACUUM")
db.close()
print(f"wrote {out} ({os.path.getsize(out) / 1e6:.1f} MB)")
