#!/usr/bin/env python3
"""Make the small synthetic road network the router's unit tests run against.

It is a 4x4 grid of paths 300 m apart near Keswick, plus:
  * row 0 is a secondary road (costs more to walk than the paths beside it)
  * a diagonal path (0,0)->(3,3) with kinks, shorter than any grid route
  * a motorway and a foot=no path along the other diagonal (must never be used)
  * an island path 5 km east that connects to nothing
Output: android/app/src/test/resources/test-graph.bin
"""
import importlib.util, json, math, os, sys

here = os.path.dirname(os.path.abspath(__file__))
spec = importlib.util.spec_from_file_location("build_routing", os.path.join(here, "build_routing.py"))
br = importlib.util.module_from_spec(spec); spec.loader.exec_module(br)

LAT0, LON0 = 54.40, -3.20
def pt(x_m, y_m):
    return [round(LON0 + x_m / (111320.0 * math.cos(math.radians(LAT0))), 7), round(LAT0 + y_m / 110540.0, 7)]

S = 300.0
ways = []
def way(coords, **props): ways.append({"type": "Feature", "properties": props, "geometry": {"type": "LineString", "coordinates": coords}})

for j in range(4):
    way([pt(i * S, j * S) for i in range(4)], highway="secondary" if j == 0 else "path")
for i in range(4):
    way([pt(i * S, j * S) for j in range(4)], highway="path")
way([pt(0, 0), pt(300 + 20, 300 - 20), pt(600 - 20, 600 + 20), pt(900, 900)], highway="path")          # diagonal D
way([pt(0, 900), pt(900, 0)], highway="motorway")
way([pt(0, 900), pt(450, 450), pt(900, 0)], highway="path", foot="no")
way([pt(5000, 0), pt(5000, 500), pt(5400, 500)], highway="path")                                       # island

out = os.path.join(here, "..", "..", "android", "app", "src", "test", "resources", "test-graph.bin")
os.makedirs(os.path.dirname(out), exist_ok=True)
coords, counts, classes = br.read_ways(json.dumps(w) for w in ways)
br.build(coords, counts, classes, out)
print("excluded (motorway, foot=no) were dropped:", len(ways) - len(counts), "ways")
