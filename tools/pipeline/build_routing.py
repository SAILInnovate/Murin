#!/usr/bin/env python3
"""Build routing.bin: the walking graph the app uses for "snap to paths" route planning.

Input : OpenStreetMap ways a person can walk on (paths, tracks, rights of way, minor roads, ...)
Output: routing.bin, flat arrays the app memory-maps, so a whole-of-Great-Britain graph needs almost no RAM.

Usage:
  build_routing.py --pbf  <great-britain.osm.pbf> <out.bin> [minlon,minlat,maxlon,maxlat]
  build_routing.py --geojsonseq <ways.geojsonseq> <out.bin>          (used by the tests)

How the graph is made
  * Every way is classified by how pleasant/allowed it is to walk (class codes below); motorways and
    ways marked foot=no are dropped; private ways are kept but cost more.
  * Nodes are the places where ways meet (a coordinate used by two ways) and the ends of ways. OSM node ids
    aren't needed: ways that share a node share exactly the same coordinate.
  * An edge is the stretch of one way between two nodes; its in-between points are kept as geometry.
  * A grid index maps map cells to the edges passing through them, so a tapped point can be snapped
    to the nearest path quickly.

File layout (little endian). Header, then sections at the byte offsets given in the header:
  char[4] "WMRG" | int32 version=1 | int32 nNodes | int32 nEdges | int32 nGeom | int32 cols | int32 rows
  float64 lat0 | float64 lon0 | float64 cellLat | float64 cellLon     (grid origin = south-west corner)
  int64 offsets: nodes, adjIndex, adjList, edges, geom, gridIndex, gridEdges, end
  nodes     : nNodes  x { int32 lat, int32 lon }                       degrees * 1e7
  adjIndex  : nNodes+1 x int32                                         offsets into adjList
  adjList   : int32 edge ids touching each node
  edges     : nEdges  x { int32 u, int32 v, float32 lengthM, int32 geomOff, uint16 geomN, uint8 class, uint8 0 }
  geom      : nGeom   x { int32 lat, int32 lon }                       interior points, u -> v order
  gridIndex : cols*rows+1 x int32                                      offsets into gridEdges
  gridEdges : int32 edge ids per cell (cell = row*cols + col, row counted northwards from lat0)
"""
import itertools, json, math, struct, subprocess, sys, tempfile, os
from array import array
import numpy as np

# class codes (the app turns these into walking-cost multipliers; keep in sync with GraphRouter.kt)
C_PROW, C_PATH, C_STEPS, C_TRACK, C_MINOR, C_TERTIARY, C_SECONDARY, C_PRIMARY, C_TRUNK, C_PRIVATE = 1, 2, 3, 4, 5, 6, 7, 8, 9, 10
HIGHWAY_CLASS = {
    "footway": C_PATH, "path": C_PATH, "bridleway": C_PATH, "pedestrian": C_PATH, "cycleway": C_PATH, "byway": C_TRACK,
    "steps": C_STEPS, "track": C_TRACK,
    "living_street": C_MINOR, "residential": C_MINOR, "service": C_MINOR, "unclassified": C_MINOR, "road": C_MINOR,
    "tertiary": C_TERTIARY, "tertiary_link": C_TERTIARY,
    "secondary": C_SECONDARY, "secondary_link": C_SECONDARY,
    "primary": C_PRIMARY, "primary_link": C_PRIMARY,
    "trunk": C_TRUNK, "trunk_link": C_TRUNK,
}
PROW = {"public_footpath", "public_bridleway", "restricted_byway", "byway_open_to_all_traffic", "footpath", "bridleway",
        "core_path", "permissive_footpath", "permissive_bridleway", "permissive_path"}
WALK_HIGHWAYS = ",".join(HIGHWAY_CLASS)

GRID_LAT, GRID_LON = 0.004, 0.0065      # ~445 m cells in Britain
LAT_M, LON_M_AT_EQ = 110_540.0, 111_320.0


def classify(p):
    hw = p.get("highway"); des = p.get("designation"); foot = p.get("foot"); acc = p.get("access")
    if hw in ("motorway", "motorway_link"):
        return 0
    prow = des in PROW
    if foot in ("no", "use_sidepath") and not prow:
        return 0
    base = C_PROW if prow else HIGHWAY_CLASS.get(hw, 0)
    if not base:
        return 0
    if acc in ("no", "private") and foot not in ("yes", "designated", "permissive") and not prow:
        return C_PRIVATE
    return base


def read_ways(lines):
    """Returns flat coordinate array (lon, lat pairs), per-way counts and classes."""
    flat = array("d"); counts = array("i"); classes = array("B")
    for line in lines:
        line = line.strip().lstrip("\x1e")
        if not line:
            continue
        f = json.loads(line)
        g = f.get("geometry") or {}
        if g.get("type") != "LineString":
            continue
        c = g["coordinates"]
        if len(c) < 2:
            continue
        cls = classify(f.get("properties") or {})
        if not cls:
            continue
        flat.extend(itertools.chain.from_iterable(c))
        counts.append(len(c)); classes.append(cls)
    return np.frombuffer(flat, dtype=np.float64).reshape(-1, 2), np.frombuffer(counts, dtype=np.int32), np.frombuffer(classes, dtype=np.uint8)


def ranges(starts, counts):
    """Concatenation of [start, start+count) for each pair, vectorised."""
    total = int(counts.sum())
    if total == 0:
        return np.zeros(0, dtype=np.int64)
    offs = np.cumsum(counts) - counts
    return np.arange(total, dtype=np.int64) - np.repeat(offs, counts) + np.repeat(starts, counts)


def build(coords, counts, classes, out):
    W = len(counts)
    if W == 0:
        sys.exit("no walkable ways in the input")
    lon, lat = coords[:, 0], coords[:, 1]
    lat_i = np.rint(lat * 1e7).astype(np.int64)
    lon_i = np.rint(lon * 1e7).astype(np.int64)
    key = lat_i * (1 << 27) + (lon_i + 100_000_000)
    N = len(key)
    way_of = np.repeat(np.arange(W, dtype=np.int32), counts)
    starts = np.cumsum(counts) - counts
    ends = starts + counts - 1

    uniq, inv, cnt = np.unique(key, return_inverse=True, return_counts=True)
    inv = inv.astype(np.int64)
    is_node = cnt[inv] >= 2
    is_node[starts] = True; is_node[ends] = True
    idx = np.flatnonzero(is_node)

    # edges join consecutive node positions inside one way
    a, b = idx[:-1], idx[1:]
    same = way_of[a] == way_of[b]
    a, b = a[same], b[same]
    E = len(a)

    # compact node ids, then renumber spatially for cache-friendly memory-mapped access
    node_global, node_inv = np.unique(inv[idx], return_inverse=True)
    node_inv = node_inv.astype(np.int64)
    # position -> node id lookup (only for node positions)
    pos_to_node = np.full(N, -1, dtype=np.int64); pos_to_node[idx] = node_inv
    u = pos_to_node[a]; v = pos_to_node[b]
    nkeys = uniq[node_global]
    n_lat = nkeys >> 27
    n_lon = (nkeys & ((1 << 27) - 1)) - 100_000_000
    NN = len(node_global)

    lat0 = float(n_lat.min()) / 1e7; lon0 = float(n_lon.min()) / 1e7
    lat_max = float(n_lat.max()) / 1e7; lon_max = float(n_lon.max()) / 1e7
    rows = int(math.floor((lat_max - lat0) / GRID_LAT)) + 1
    cols = int(math.floor((lon_max - lon0) / GRID_LON)) + 1

    def cell_of(la_i, lo_i):
        r = np.floor((la_i / 1e7 - lat0) / GRID_LAT).astype(np.int64)
        c = np.floor((lo_i / 1e7 - lon0) / GRID_LON).astype(np.int64)
        return np.clip(r, 0, rows - 1) * cols + np.clip(c, 0, cols - 1)

    order = np.argsort(cell_of(n_lat, n_lon), kind="stable")
    new_id = np.empty(NN, dtype=np.int64); new_id[order] = np.arange(NN)
    n_lat = n_lat[order]; n_lon = n_lon[order]
    u = new_id[u]; v = new_id[v]

    # edge lengths (equirectangular is accurate to well under 1% at these scales)
    cosl = np.cos(np.radians(lat))
    dy = np.zeros(N); dx = np.zeros(N)
    dy[1:] = (lat[1:] - lat[:-1]) * LAT_M
    dx[1:] = (lon[1:] - lon[:-1]) * LON_M_AT_EQ * cosl[1:]
    cum = np.cumsum(np.hypot(dx, dy))
    length = (cum[b] - cum[a]).astype(np.float32)
    ecls = classes[way_of[a]]

    geom_n = (b - a - 1).astype(np.int64)
    assert geom_n.max(initial=0) < 65535
    geom_off = np.cumsum(geom_n) - geom_n
    gidx = ranges(a + 1, geom_n)
    geom = np.stack([lat_i[gidx], lon_i[gidx]], axis=1).astype("<i4") if len(gidx) else np.zeros((0, 2), "<i4")

    # adjacency (both directions; a self-loop is listed once)
    nl = u != v
    src = np.concatenate([u, v[nl]]); eid = np.concatenate([np.arange(E), np.arange(E)[nl]])
    o = np.argsort(src, kind="stable")
    adj_list = eid[o].astype("<i4")
    adj_index = np.zeros(NN + 1, dtype="<i4"); adj_index[1:] = np.cumsum(np.bincount(src, minlength=NN))

    # grid index: every cell an edge passes through, sampled at least every 150 m
    pairs = []
    B = 400_000
    for s in range(0, E, B):
        ea = a[s:s + B]; eb = b[s:s + B]
        nseg = (eb - ea)
        seg0 = ranges(ea, nseg)
        eids = np.repeat(np.arange(s, s + len(ea), dtype=np.int64), nseg)
        la0, lo0 = lat_i[seg0], lon_i[seg0]
        la1, lo1 = lat_i[seg0 + 1], lon_i[seg0 + 1]
        seglen = np.hypot((la1 - la0) / 1e7 * LAT_M, (lo1 - lo0) / 1e7 * LON_M_AT_EQ * np.cos(np.radians(la0 / 1e7)))
        ns = np.maximum(1, np.ceil(seglen / 150.0)).astype(np.int64)
        e2 = np.repeat(eids, ns); t = (ranges(np.zeros(len(ns), dtype=np.int64), ns) / np.repeat(ns, ns)).astype(np.float64)
        sla = np.repeat(la0, ns) + (np.repeat(la1 - la0, ns) * t); slo = np.repeat(lo0, ns) + (np.repeat(lo1 - lo0, ns) * t)
        c = cell_of(np.rint(sla).astype(np.int64), np.rint(slo).astype(np.int64))
        pairs.append(np.unique(c * (1 << 24) + e2))
        cl = cell_of(lat_i[eb], lon_i[eb])   # the far end of every edge too
        pairs.append(np.unique(cl * (1 << 24) + np.arange(s, s + len(ea), dtype=np.int64)))
    allp = np.unique(np.concatenate(pairs))
    g_cell = (allp >> 24); g_edge = (allp & ((1 << 24) - 1)).astype("<i4")
    grid_index = np.zeros(rows * cols + 1, dtype="<i4"); grid_index[1:] = np.cumsum(np.bincount(g_cell, minlength=rows * cols))
    assert E < (1 << 24), "too many edges for the grid index packing"

    nodes_arr = np.stack([n_lat, n_lon], axis=1).astype("<i4")
    edges = np.zeros(E, dtype=[("u", "<i4"), ("v", "<i4"), ("len", "<f4"), ("goff", "<i4"), ("gn", "<u2"), ("cls", "u1"), ("pad", "u1")])
    edges["u"] = u; edges["v"] = v; edges["len"] = length; edges["goff"] = geom_off; edges["gn"] = geom_n; edges["cls"] = ecls

    header_len = 4 + 4 + 5 * 4 + 4 * 8 + 8 * 8   # magic, version, 5 ints, 4 doubles, 8 offsets
    secs = [nodes_arr.tobytes(), adj_index.tobytes(), adj_list.tobytes(), edges.tobytes(), geom.tobytes(), grid_index.tobytes(), g_edge.tobytes()]
    offs = []; pos = header_len
    for sdata in secs:
        offs.append(pos); pos += len(sdata)
    offs.append(pos)
    with open(out, "wb") as f:
        f.write(b"WMRG" + struct.pack("<i", 1) + struct.pack("<iiiii", NN, E, len(geom), cols, rows))
        f.write(struct.pack("<dddd", lat0, lon0, GRID_LAT, GRID_LON))
        f.write(struct.pack("<8q", *offs))
        assert f.tell() == header_len, f.tell()
        for sdata in secs:
            f.write(sdata)
    print(f"{out}: {NN:,} nodes, {E:,} edges, {len(geom):,} geometry points, grid {cols}x{rows}, {pos / 1e6:.1f} MB")


def main():
    if len(sys.argv) < 4 or sys.argv[1] not in ("--pbf", "--geojsonseq"):
        sys.exit(__doc__)
    mode, src, out = sys.argv[1:4]
    if mode == "--geojsonseq":
        with open(src) as fh:
            coords, counts, classes = read_ways(fh)
    else:
        bbox = sys.argv[4] if len(sys.argv) > 4 else None
        work = tempfile.mkdtemp(prefix="routing.", dir=os.environ.get("OSMAPS_TMPDIR") or None)
        pbf = src
        if bbox:
            pbf = os.path.join(work, "region.osm.pbf")
            subprocess.run(["osmium", "extract", "--bbox", bbox, "--strategy=simple", src, "-o", pbf, "--overwrite"], check=True)
        walk = os.path.join(work, "walk.osm.pbf")
        subprocess.run(["osmium", "tags-filter", pbf, f"w/highway={WALK_HIGHWAYS}", "-o", walk, "--overwrite"], check=True)
        cfg = os.path.join(work, "export.json")
        json.dump({"attributes": {"type": False, "id": False, "version": False, "changeset": False, "timestamp": False, "uid": False, "user": False, "way_nodes": False},
                   "linear_tags": True, "include_tags": ["highway", "foot", "access", "designation"]}, open(cfg, "w"))
        p = subprocess.Popen(["osmium", "export", walk, "-c", cfg, "-f", "geojsonseq", "-x", "print_record_separator=false",
                              "--geometry-types=linestring", "--overwrite", "-o", "-"], stdout=subprocess.PIPE, text=True, bufsize=1 << 20)
        coords, counts, classes = read_ways(p.stdout)
        p.wait()
        if p.returncode:
            sys.exit(f"osmium export failed ({p.returncode})")
        for fn in os.listdir(work):
            os.remove(os.path.join(work, fn))
        os.rmdir(work)
    build(coords, counts, classes, out)


if __name__ == "__main__":
    main()
