#!/usr/bin/env python3
"""Convert the PROJ OSTN15 NTv2 GeoTIFF into the compact binary the app bundles.

Input : uk_os_OSTN15_NTv2_OSGBtoETRS.tif  (OSGB36 geodetic -> ETRS89 geodetic shifts, arc-seconds)
Output: app/src/main/assets/ostn15.bin

Layout (little endian):
  char[4] "WMOS" | int32 version=1 | int32 width | int32 height
  float64 lon0 | float64 lat0 | float64 dLon | float64 dLat(negative: rows run north to south)
  float32 scale (arc-seconds per int16 unit)
  int16[height*width] latitude offset | int16[height*width] longitude offset (positive east)
Shifts are stored to 0.0005" (about 1.5 cm) so the quantisation error is under 1 cm.
"""
import struct, sys
import numpy as np
import tifffile

src, dst = sys.argv[1], sys.argv[2]
t = tifffile.TiffFile(src)
page = t.pages[0]
a = page.asarray()  # (bands, height, width)
lat_off, lon_off = a[0], a[1]
h, w = lat_off.shape
scale_tag = page.tags["ModelPixelScaleTag"].value
tie = page.tags["ModelTiepointTag"].value
d_lon, d_lat = scale_tag[0], -scale_tag[1]
lon0, lat0 = tie[3], tie[4]
assert not np.isnan(a[:2]).any(), "unexpected NaN in grid"
SCALE = 0.0005
q = lambda x: np.round(x / SCALE)
assert np.abs(q(lat_off)).max() < 32767 and np.abs(q(lon_off)).max() < 32767
with open(dst, "wb") as f:
    f.write(b"WMOS" + struct.pack("<iii", 1, w, h))
    f.write(struct.pack("<dddd", lon0, lat0, d_lon, d_lat))
    f.write(struct.pack("<f", SCALE))
    f.write(q(lat_off).astype("<i2").tobytes())
    f.write(q(lon_off).astype("<i2").tobytes())
print(f"wrote {dst}: {w}x{h}, lon0={lon0}, lat0={lat0}, dLon={d_lon:.6f}, dLat={d_lat:.6f}")
