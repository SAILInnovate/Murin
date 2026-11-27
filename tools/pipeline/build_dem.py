#!/usr/bin/env python3
"""Build dem.bin, the elevation grid the app uses for elevation profiles and ascent/descent.

Input : OS Terrain 50 ASCII grid zip (terr50_gagg_gb.zip), 10 km tiles of 200x200 cells at 50 m.
Output: dem.bin

Layout (little endian):
  char[4] "WMDM" | int32 version=1 | int32 tilesX | int32 tilesY | int32 tileCells | float32 cellSize
  then tilesX*tilesY index entries { uint32 offset; uint32 length }  (length 0 = no data / all sea)
  then tile payloads, each zlib-compressed.
Tile (tx, ty) covers easting tx*10000.., northing ty*10000.. ; index is row-major: ty*tilesX + tx.
A payload inflates to tileCells*tileCells int16 values in decimetres, rows north-to-south, each row
stored as the first value then differences to the previous value (a delta predictor, which makes
terrain compress well).  Cell values are the height at the cell centre.

Usage: build_dem.py <terr50_gagg_gb.zip> <out.bin> [minE minN maxE maxN]
"""
import io, re, struct, sys, zipfile, zlib
import numpy as np

src, dst = sys.argv[1], sys.argv[2]
bbox = [float(x) for x in sys.argv[3:7]] if len(sys.argv) >= 7 else None
TX, TY, CELLS, SIZE = 70, 130, 200, 50.0

tiles = {}
with zipfile.ZipFile(src) as outer:
    for name in outer.namelist():
        if not name.endswith(".zip"):
            continue
        with zipfile.ZipFile(io.BytesIO(outer.read(name))) as inner:
            asc = next(n for n in inner.namelist() if n.endswith(".asc"))
            text = inner.read(asc).decode("ascii").split("\n")
        hdr = {}
        body = 0
        while text[body].split()[0][0].isalpha():
            k, v = text[body].split()
            hdr[k.lower()] = float(v)
            body += 1
        e0, n0 = hdr["xllcorner"], hdr["yllcorner"]
        assert hdr["ncols"] == CELLS and hdr["nrows"] == CELLS and hdr["cellsize"] == SIZE, name
        if bbox and not (e0 + 10000 >= bbox[0] and e0 <= bbox[2] and n0 + 10000 >= bbox[1] and n0 <= bbox[3]):
            continue
        nodata = hdr.get("nodata_value")
        grid = np.array([r.split() for r in text[body:body + CELLS]], dtype=np.float64)
        if nodata is not None:
            grid[grid == nodata] = 0.0  # sea / no data reads as 0 m
        dm = np.round(grid * 10).astype(np.int32)
        assert dm.min() > -32000 and dm.max() < 32000
        delta = dm.copy()
        delta[:, 1:] = dm[:, 1:] - dm[:, :-1]
        tx, ty = int(e0 // 10000), int(n0 // 10000)
        tiles[(tx, ty)] = zlib.compress(delta.astype("<i2").tobytes(), 9)

index = [(0, 0)] * (TX * TY)
header_len = 4 + 4 * 4 + 4 + TX * TY * 8
offset = header_len
payload = io.BytesIO()
for (tx, ty), blob in sorted(tiles.items(), key=lambda kv: (kv[0][1], kv[0][0])):
    index[ty * TX + tx] = (offset, len(blob))
    payload.write(blob)
    offset += len(blob)
with open(dst, "wb") as f:
    f.write(b"WMDM" + struct.pack("<iiii", 1, TX, TY, CELLS) + struct.pack("<f", SIZE))
    for o, l in index:
        f.write(struct.pack("<II", o, l))
    f.write(payload.getvalue())
print(f"{len(tiles)} tiles -> {dst} ({offset / 1e6:.1f} MB)")
