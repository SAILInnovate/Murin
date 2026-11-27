#!/usr/bin/env python3
"""Regenerate the PROJ oracle used by GeoTest.kt.

Needs `pip install pyproj` and network access so PROJ can fetch the OSTN15 grid
(PROJ_NETWORK=ON). Prints Kotlin `Oracle(lat, lon, easting, northing)` lines.
"""
import random
from pyproj import Transformer, network
network.set_network_enabled(True)
t = Transformer.from_crs("EPSG:4326", "EPSG:27700", always_xy=True)
random.seed(7)
boxes = [(50.1,-5.6,51.3,1.3),(51.3,-4.5,53.0,0.5),(53.0,-4.8,54.8,-0.5),(54.8,-5.5,56.2,-2.2),
         (56.2,-6.0,58.5,-3.0),(58.5,-6.5,58.9,-3.1),(60.0,-1.4,60.6,-0.9),(57.5,-7.2,57.9,-6.2)]
pts = [(round(random.uniform(b[0], b[2]), 5), round(random.uniform(b[1], b[3]), 5)) for b in boxes for _ in range(5)]
pts += [(56.79685,-5.00379),(54.45420,-3.21160),(53.06850,-4.07630),(50.06632,-5.71484),(58.64389,-3.06861)]
for la, lo in pts:
    e, n = t.transform(lo, la)
    print(f"Oracle({la}, {lo}, {e:.3f}, {n:.3f}),")
