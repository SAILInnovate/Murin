#!/usr/bin/env python3
"""Turn OS's published Zoomstack Mapbox GL styles into fully offline MapLibre styles for the app.

Source styles: https://github.com/OrdnanceSurvey/OS-Open-Zoomstack-Stylesheets (Open Government Licence v3.0)

What this does to each style:
  * replaces the placeholder `composite` source with two local PMTiles sources
      zoomstack  - OS Open Zoomstack vector tiles
      paths      - OpenStreetMap footpaths/bridleways/tracks (built by build_paths.sh)
    The URLs contain @ZOOMSTACK@ / @PATHS@ which the app fills in with real file paths at runtime.
  * points fonts and sprites at the app's bundled assets (asset://...) so nothing is fetched online
  * keeps only one font per text-font stack (the style named an "Arial Unicode MS" fallback we don't ship)
  * drops the style's own camera (the app owns the camera)
  * inserts the rights-of-way layers above the roads, using Explorer-style green/red dashes

Usage: build_style.py <style-repo-dir> <assets-dir>
"""
import json, os, sys

src_dir, assets = sys.argv[1], sys.argv[2]
FONTS = {
    "Source Sans Pro Regular": "SourceSansPro-Regular",
    "Source Sans Pro Bold": "SourceSansPro-Bold",
    "Source Sans Pro Italic": "SourceSansPro-Italic",
    "Source Sans Pro SemiBold": "SourceSansPro-SemiBold",
}
OS_ATTR = "Contains OS data © Crown copyright and database right 2026"

def paths_layers(night):
    foot = "#7bd389" if night else "#1f8a3b"
    bridle = "#5fbf72" if night else "#0f6b2a"
    byway = "#ff8a80" if night else "#c0392b"
    perm = "#ffb74d" if night else "#e67e22"
    track = "#b8a88f" if night else "#6b5b45"
    cycle = "#82b1ff" if night else "#1f5fbf"
    width = lambda lo, hi: ["interpolate", ["linear"], ["zoom"], 11, lo, 14, hi, 17, hi * 2]
    op = ["interpolate", ["linear"], ["zoom"], 11, 0.0, 12, 0.85, 13, 1]
    des = ["get", "designation"]
    hw = ["get", "highway"]
    has_des = ["has", "designation"]
    foot_des = ["in", des, ["literal", ["public_footpath", "footpath", "core_path"]]]
    bridle_des = ["in", des, ["literal", ["public_bridleway", "bridleway"]]]
    byway_des = ["in", des, ["literal", ["restricted_byway", "byway_open_to_all_traffic", "public_byway", "unclassified_county_road"]]]
    perm_des = ["in", des, ["literal", ["permissive_footpath", "permissive_bridleway", "permissive_path", "permissive"]]]

    def L(id_, flt, color, w, dash=None, minzoom=11):
        paint = {"line-color": color, "line-width": w, "line-opacity": op}
        if dash:
            paint["line-dasharray"] = dash
        return {"id": id_, "type": "line", "source": "paths", "source-layer": "paths", "minzoom": minzoom,
                "filter": flt, "layout": {"line-cap": "butt", "line-join": "round"}, "paint": paint}
    return [
        L("paths track", ["all", ["==", hw, "track"], ["!", byway_des], ["!", foot_des], ["!", bridle_des], ["!", perm_des]], track, width(0.5, 1.2), [6, 2], 12),
        L("paths cycleway", ["all", ["==", hw, "cycleway"], ["!", has_des]], cycle, width(0.7, 1.4), [3, 2], 12),
        L("paths permissive", perm_des, perm, width(0.9, 1.8), [2, 1.5]),
        # designated rights of way show from z11; ordinary undesignated paths only once zoomed in, thinner and fainter,
        # so town centres full of alleys and cut-throughs don't turn into a green rash
        L("paths path", ["all", ["!", has_des], ["in", hw, ["literal", ["footway", "path", "pedestrian", "steps"]]]], foot,
          ["interpolate", ["linear"], ["zoom"], 13, 0.5, 15, 1.0, 17, 1.8], [2, 1.5], 13),
        L("paths footpath", foot_des, foot, width(0.9, 1.8), [2, 1.5]),
        L("paths bridleway", ["any", bridle_des, ["all", ["!", has_des], ["==", hw, "bridleway"]]], bridle, width(1.0, 2.0), [5, 2]),
        L("paths byway", byway_des, byway, width(1.1, 2.2), [5, 1.5, 1, 1.5]),
    ]

def convert(name, night):
    d = json.load(open(os.path.join(src_dir, f"OS_Open_Zoomstack_-_{name}.json")))
    for k in ("center", "zoom", "bearing", "pitch", "metadata", "created", "modified", "id", "owner", "visibility", "draft"):
        d.pop(k, None)
    d["name"] = f"Waymark {name}"
    d["sources"] = {
        "zoomstack": {"type": "vector", "url": "pmtiles://@ZOOMSTACK@", "minzoom": 0, "maxzoom": 14, "attribution": OS_ATTR},
        "paths": {"type": "vector", "url": "pmtiles://@PATHS@", "minzoom": 11, "maxzoom": 15, "attribution": "© OpenStreetMap contributors"},
    }
    d["glyphs"] = "asset://glyphs/{fontstack}/{range}.pbf"
    d["sprite"] = "asset://sprites/os"
    for l in d["layers"]:
        if "source" in l:
            l["source"] = "zoomstack"
        tf = l.get("layout", {}).get("text-font")
        if tf:
            l["layout"]["text-font"] = [FONTS[tf[0]]]
        # the style's `metadata` per layer is Mapbox Studio bookkeeping
        l.pop("metadata", None)
    # slot the footpaths in just above 'rail tunnel' (so over roads/water, under 3D buildings and all labels)
    idx = next(i for i, l in enumerate(d["layers"]) if l["id"] == "rail tunnel") + 1
    d["layers"][idx:idx] = paths_layers(night)
    out = os.path.join(assets, "styles", f"{name.lower()}.json")
    os.makedirs(os.path.dirname(out), exist_ok=True)
    json.dump(d, open(out, "w"), separators=(",", ":"))
    print(f"{out}: {len(d['layers'])} layers, {os.path.getsize(out) / 1024:.0f} KB")

for nm, night in (("Outdoor", False), ("Night", True), ("Road", False), ("Light", False)):
    convert(nm, night)
