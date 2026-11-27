# OS Maps clone for Android — research and build plan

Written 27 Nov 2026. Working title only: do not call it "OS Maps" or use OS's logo/branding (see section 9).

## Build status (updated 27 Nov 2026, after the first build session)

The app in `android/` and the data pipeline in `tools/pipeline/` now exist and run. See `README.md` for how to build
and install. What is and isn't done, against the phases below:

| Phase | Status | Notes |
|---|---|---|
| 1 Data spike | **Done** | GB basemap (2.6 GB), footpaths (423 MB), search DB (69 MB), elevation (104 MB) all built |
| 2 Map skeleton | **Done** | pan/zoom/rotate, scale bar, compass, location, style switch, offline pack manager, attribution |
| 3 Search & grid refs | **Done** | places, postcodes, grid refs, lat/lon; OSTN15 verified against PROJ (worst error 8 mm) |
| 4 Recording & GPX | **Done** | foreground service, crash recovery, GPX export/import (import tested by unit tests, not yet by opening a file on a device) |
| 5 Route planning | **Done** | snap-to-path graph, profile, Naismith time, save/edit/reverse/loop |
| 6 Follow a route | **Done** | off-route warning + vibration, arrival; tested on an emulator with simulated GPS |
| 7 Polish | **Partly** | 4 styles, units, grid precision, intro animation and icon; **not** done: hillshade, saved pins |
| 8 3D fly-through | **Not started** | still blocked on upstream MapLibre Native terrain support |
| 9 Release | **Partly** | release APK built (R8-minified, 30 MB, `dist/waymark-0.1.0.apk`) and run on an emulator with the full 4.2 GB GB pack in airplane mode; **not** tested on a real phone; Play Store needs a private signing key |

**Things that turned out differently from what this plan first said**

1. **The look.** Summary point 3 below said the map "will not look like an OS paper map". It looks much closer than expected:
   OS publishes the *Outdoor* style it uses inside OS Maps for Zoomstack, under the OGL, with fonts and sprites. The app uses it.
   Contours carry height labels, woods/water/buildings are OS-quality. It is still not the licensed 1:25k Explorer raster.
2. **Footpaths** are confirmed absent from all free OS data (checked the Zoomstack schema). OpenStreetMap supplies them.
3. **Routing** uses our own walking graph (built from OSM, memory-mapped, A*), not BRouter: BRouter's Android app can't be
   embedded as a library, and a small purpose-built graph was less risky than vendoring 25k lines.
4. **Grid references** use the NTv2 form of OSTN15 from the PROJ project (the OS text file URL I guessed was wrong).
5. **Single Gradle module** instead of several; same package structure.
6. **Offline is enforced, not just intended:** the `INTERNET` permission is removed from the manifest, and this was
   verified on an emulator in airplane mode.
7. **Bugs found only by running it** (all fixed, with tests): a stale first GPS fix poisoning a whole recording;
   a route-slicing bug that drew a spur at the end of snapped routes; routes saved with 0 m ascent when saved-then-followed.

**How to read the tags in this document**

- ✅ = checked during this research (source link in section 11).
- ⚠️ = from my background knowledge. I did not check it, so verify before relying on it.
- ❓ = I looked and could not confirm it.

---

## 0. Summary

1. **OS Maps** is Ordnance Survey's (Great Britain's national mapping agency) walking/cycling app. It is essentially digital Explorer (1:25k) and Landranger (1:50k) paper maps plus route planning, recording, offline downloads and a 3D fly-through. ✅
2. **A full-feature clone is possible with free data**, and the contours the friend wants are free (10 m interval, 50 m index lines) in OS Open Zoomstack. ✅
3. **The big caveat: it will not look like an OS paper map.** The 1:25k / 1:50k raster maps are licensed products, not open data. Free data gives a good modern topo map (OS-quality roads, woods, water, contours, buildings, names, plus OpenStreetMap footpaths), but not the exact Explorer cartography. The friend should see a mock-up before you commit. ✅ (the products exist in OS's catalogue as paid/premium downloads; I did not check exact licence terms)
4. **Footpaths are not in any free OS dataset.** Zoomstack's Roads layer is "metalled way for vehicles". ✅ Footpaths and bridleways have to come from OpenStreetMap (ODbL licence). There is no single national open rights-of-way dataset for England; councils publish their own. ✅
5. **Recommended stack:** Kotlin + Jetpack Compose, MapLibre Native Android for the map, local PMTiles files for offline, Room/SQLite for data, a foreground service for recording, BRouter-style routing for "snap to path". 
6. **Hardest/riskiest part: the 3D fly-through.** Upstream MapLibre Native Android does not have 3D terrain yet (as of the 2026 newsletters I found). ✅ Plan it last, as a stretch goal.
7. **Cost of data: £0.** Cost of the OS Maps subscription she's presumably paying now: about £35.99/yr ✅ (one BMC offer page; older sources say £34.99; I couldn't confirm the current shop price).

---

## 1. What OS Maps actually is

Ordnance Survey (OS) is Britain's national mapping agency. OS Maps is its consumer app (Android, iOS, web).

Feature set, from the OS shop / App Store text I found ✅ unless tagged:

| Area | What it does |
|---|---|
| Maps | Digital access to 607 OS Explorer and OS Landranger maps covering all of Great Britain |
| Route planning | Draw your own routes, with automatic "snap to path" |
| Offline | Save maps offline (Premium only; free tier can only download maps you've already bought) |
| 3D | "Aerial 3D" layer and route fly-throughs (Premium; the App Store text says this is on desktop) |
| Tiers | Free tier + Premium. 3-month pass £19.99; 14-day free trial; annual ≈ £35.99 |
| Recording, grid refs, GPX, search, sharing | ⚠️ standard in the app, matches your list, but I did not verify each one against OS's pages |

User reviews mention login/sync problems and offline maps failing when OS's servers had issues. That's a real selling point for an app that is fully offline by design.

**Great Britain only.** OS covers England, Scotland and Wales. Northern Ireland is a different agency (OSNI). ⚠️ Ask where the farm is.

---

## 2. Feature list for the clone, and how each is built

| # | Feature | Data / tech | Difficulty |
|---|---|---|---|
| 1 | Map view: pan, zoom, rotate, scale bar, compass | MapLibre Native Android (scale bar/compass are small custom widgets) | S |
| 2 | Contour lines | Zoomstack vector tiles ✅ (10 m, index every 50 m). Better in her local area: LiDAR-derived (section 3.3) | S–M |
| 3 | Offline maps | Local PMTiles files. MapLibre Android supports `pmtiles://` + `file://` since 11.7.0 ✅ | M |
| 4 | Place search (names) | OS Open Names ✅ (CSV 103 MB / GeoPackage 210 MB) → SQLite FTS5 ⚠️ | M |
| 5 | Postcode search | Code-Point Open ✅ (CSV 14.5 MB) → easting/northing. Needs extra Royal Mail + National Statistics attribution ✅ | S |
| 6 | Grid reference search + display | Own OSGB36 conversion. Use OSTN15 for accuracy ✅ (no Kotlin/Java library found, so port one) | M |
| 7 | Route drawing, tap-tap | UI on the map + route model | M |
| 8 | Snap to path | Offline routing on a path graph (BRouter ✅ MIT, or own graph from OSM) | L |
| 9 | Elevation profile, distance, time estimate | Elevation sampled from DEM (Terrain 50 ASCII grid 162 MB ✅ or LiDAR) | M |
| 10 | Follow a route (nav) | Location + off-route detection + progress UI | M |
| 11 | Record an activity | Foreground service, type `location` ✅; store points in Room | M |
| 12 | GPX import / export | GPX 1.1 parse/write; Android share/open intents ⚠️ | S |
| 13 | 3D fly-through | See section 8, risk 1 | XL |

S = days, M = 1–2 weeks, L = 2–4 weeks, XL = open-ended. These are rough guesses, not measured.

---

## 3. Data inventory (all sizes read from OS's own Downloads API on 27 Nov 2026 ✅)

### 3.1 OS OpenData (Open Government Licence, no key needed to download) ✅

| Product | Format used | Size | Use in the app |
|---|---|---|---|
| **OS Open Zoomstack** | Vector tiles (MBTiles) | **2.85 GB** (GeoPackage 4.30 GB) | **Main basemap.** Layers: contours, buildings, greenspace, names, national parks, rail, roads, sites, surface water, urban areas, waterlines, woodland, etc. |
| **OS Terrain 50** | Vector tiles 1.07 GB; GeoPackage 1.23 GB; ASCII grid 162 MB | | Alternative contours source; the 50 m grid gives elevation for profiles |
| **OS OpenMap – Local** | GeoPackage | 3.48 GB (raster GeoTIFF 15.4 GB) | More detailed vector basemap if Zoomstack isn't enough |
| **OS VectorMap District** | GeoPackage 3.36 GB; raster GeoTIFF 5.4 GB | | OS-styled free mapping, still listed. ⚠️ Worth looking at the raster to judge how close it is to the paper look |
| **OS Open Names** | CSV / GPKG | 103 MB / 210 MB | Place-name search |
| **Code-Point Open** | CSV / GPKG | 14.5 MB / 55 MB | Postcode search |
| **OS Open Roads** | GPKG / MBTiles | 1.01 GB / 1.35 GB | Road graph, if needed for road routing |
| **OS Open Rivers** | MBTiles | 133 MB | Water detail |
| **OS Open Greenspace** | MBTiles | 86.5 MB | Parks/greenspace |
| **Boundary-Line** | MBTiles | 369 MB | Admin boundaries (optional) |
| **OS Open Built Up Areas** | GPKG | 44 MB | Optional |

Not free (and not needed): OS MasterMap Topography (premium ✅; that it contains field boundaries is ⚠️ from my own knowledge), the 1:25k and 1:50k colour rasters (OS docs list them as download products; they are licensed, not in the open list) ✅.

**Download API** (no key): `https://api.os.uk/downloads/v1/products` lists products; `/products/<id>/downloads` lists files with sizes and URLs. ✅

### 3.2 Footpaths and rights of way

- **OpenStreetMap** (ODbL licence ⚠️): the only practical national source of footpaths/bridleways/tracks. GB extract from Geofabrik is **~2.0 GB** (.osm.pbf); England ~1.4–1.5 GB, Scotland ~280–300 MB, Wales ~125–133 MB ✅. Updated daily ⚠️.
- **Local council definitive-map datasets** ✅: published per council (some via WFS/OGC API). No national England dataset found. Useful for checking accuracy around the farm.
- **Natural England CRoW Act Access Land** ✅: open-access land layer, Open Government Licence, downloadable as shapefile/GeoJSON/GeoPackage. Nice optional overlay.
- **romaps.com** ❓: I searched and found nothing by that name. Search returned `footpathmap.co.uk` (UK footpath/bridleway/byway map) and the Ramblers' Scottish Paths Map, which may be what was meant. I could not tell what licence either one's data is under, so don't assume it's reusable. Ask where that name came from.

### 3.3 Elevation (for better contours, hillshade and profiles)

- **Environment Agency LiDAR composite DTM, England**: 1 m and 2 m resolution, ~95–99% coverage, Open Government Licence, attribution "© Environment Agency copyright and/or database right 2022" ✅. Scotland and Wales have separate portals ⚠️.
- **Terrarium elevation tiles** on AWS Open Data (`elevation-tiles-prod`, free, no key) ✅ but a source warns the long-term free availability is uncertain ✅.
- **Mapterhorn** (open terrain tiles in PMTiles, up to z12 global) ✅ listed in one index; check it before relying on it.

**Why LiDAR matters for a farm:** Zoomstack's 10 m contours come from a 50 m grid ⚠️. On gently rolling farmland that gives very few lines. For her own area, 1 m LiDAR can give 1–5 m contours. ⚠️ (my reasoning; confirm by looking at her area)

---

## 4. Architecture

```
 ┌───────────────────────────── desktop (build time) ─────────────────────────────┐
 │ download → convert → merge → package                                            │
 │  Zoomstack MBTiles ─┐                                                           │
 │  OSM GB .pbf ───────┼─► region PMTiles (basemap + paths + contours)            │
 │  LiDAR DTM (opt.) ──┘                                                           │
 │  Open Names + Code-Point ─► places.sqlite (FTS)                                 │
 │  OSM paths ─► routing graph / BRouter segments                                  │
 │  DEM ─► elevation tiles                                                         │
 └──────────────────────────────┬──────────────────────────────────────────────────┘
                                │ region pack (files on phone)
 ┌──────────────────────────────▼───── Android app (Kotlin) ───────────────────────┐
 │ UI: Jetpack Compose  ·  Map: MapLibre Native (local PMTiles + own style JSON)   │
 │ Search: SQLite FTS  ·  Grid refs: OSTN15 port  ·  Routing: BRouter core/own     │
 │ Recording: foreground service → Room  ·  GPX: import/export                      │
 └──────────────────────────────────────────────────────────────────────────────────┘
```

Key decisions and why:

1. **Map engine: MapLibre Native Android.** Open source, vector tiles, PMTiles from local files ✅, hillshade supported ✅, active project. Alternatives: **Mapsforge** (OpenAndroMaps style, good hiking theme, separate render engine, doesn't use OS data ✅) or **OsmAnd** (GPL ⚠️, so copying code would make the app GPL).
2. **Offline format: PMTiles.** MapLibre Android supports `pmtiles://` with local `file://` ✅. Caveat ✅: PMTiles sources don't support MapLibre's built-in offline-pack download/caching, so the app manages the files itself (fine for a pre-built pack). MBTiles via `mbtiles://` ❓: only community write-ups; Zoomstack ships as MBTiles, so convert to PMTiles (`pmtiles convert` ⚠️).
3. **Contours: pre-baked vector tiles.** On-device contouring from DEM (maplibre-contour) is a GL JS plugin ✅ and there is no native Android equivalent (a contour PR for MapLibre Native was closed in May 2026 ✅). So use Zoomstack's contour layer, plus optional LiDAR contours cut with GDAL ⚠️ into the same PMTiles.
4. **Routing: BRouter** (MIT ✅, offline, configurable hiking profiles; routing data in 5°×5° segment files ✅). Caveat ✅: its Android app expects OsmAnd/Locus/OruxMaps as a front end, it isn't a drop-in library. Embedding its Java routing core is probably feasible ⚠️ but needs a spike. Fallback: build a simple path graph from OSM in the data pipeline and run A* on-device (walking distances are short). GraphHopper on Android ✅ exists but is described as heavy and its Android guide as old/unmaintained.
5. **Distribution of the data to the phone.** MVP: one region pack (her county plus margin) built on a laptop, copied to the phone over USB/adb. This avoids hosting and works on a farm with bad signal. Later: in-app download from static hosting.

Suggested modules:

```
app/                    Compose UI, navigation
core/map/               MapLibre wrapper, style, layers, scale bar, compass
core/data/              Room (routes, tracks, points, packs), repositories
core/geo/               OSGB/OSTN15, units, distance, elevation profile
feature/search/         names, postcodes, grid refs
feature/record/         foreground service, live stats
feature/routes/         planner, snap-to-path, route list, follow mode
feature/packs/          pack manager (list, import, delete, storage)
tools/pipeline/         scripts that build packs (not shipped in the app)
```

---

## 5. Data pipeline detail (desktop tooling)

1. `fetch-os.sh`: call the OS Downloads API, download Zoomstack MBTiles, Open Names, Code-Point Open (and Terrain 50 if needed). ✅ API works with no key.
2. `fetch-osm.sh`: Geofabrik GB `.pbf` (2.0 GB ✅).
3. `build-basemap`: Zoomstack MBTiles → PMTiles. ⚠️ tools: `pmtiles`, `tippecanoe`, `tile-join`.
4. `build-paths`: OSM `.pbf` → extract ways tagged `highway=footway/path/track/bridleway/steps/…` and `designation=public_footpath/bridleway/byway…` ⚠️ → vector tiles layer "paths" (Planetiler, tilemaker or osmium + tippecanoe ⚠️) → merge into the basemap PMTiles.
5. `build-contours` (optional, for her area): LiDAR DTM tiles → mosaic → `gdal_contour` ⚠️ → tippecanoe → merged layer "contours_lidar".
6. `build-places`: Open Names + Code-Point CSV → `places.sqlite` with FTS5 ⚠️ and a postcode table (easting/northing converted to WGS84 with OSTN15 at build time).
7. `build-routing`: OSM → BRouter segment files (or own graph) for the region.
8. `build-elevation`: DEM → small tile set for the elevation profile.
9. `package`: bundle into a region pack with a `manifest.json` (version, bbox, build date, data licences, attribution strings).

Pack sizing is unknown until built. Whole-GB Zoomstack is 2.85 GB ✅, so a county pack will be a small fraction of that. Measure with a real extract (`pmtiles extract --bbox` ⚠️).

---

## 6. Build phases

Each phase ends with something you can install and try on a phone.

**Phase 0: decisions (about 1 day)**
- Answer the open questions in section 10.
- Create the Android project: Kotlin, Compose, Gradle version catalog, minSdk ~26 ⚠️ (choose from her phone), Git repo.

**Phase 1: data spike (about 1 week)**
- Download Zoomstack, convert to PMTiles, cut her area.
- Make the OSM paths layer and merge it.
- Write a style JSON (roads, woods, water, buildings, contours with index lines labelled, footpaths as dashed lines, access land).
- Check it in a desktop viewer (MapLibre GL JS / Maputnik ⚠️) and **show her a screenshot before building the app.** This is the look-and-feel decision.

**Phase 2: map app skeleton (1–2 weeks)**
- MapLibre in Compose; load the local PMTiles + style.
- Pan, zoom, rotate, compass, scale bar, "my location" dot, attribution text.
- Pack manager: import a pack file from storage; show storage used.
- ✔ Milestone: works in aeroplane mode with contours on screen.

**Phase 3: search and grid refs (1–2 weeks)**
- `places.sqlite` search UI; postcodes; grid reference parse/format (e.g. `SU 12345 67890`).
- Port OSTN15 and test against the OS test data ⚠️ (OS publishes sample points). Show grid ref of map centre/current position.

**Phase 4: recording and GPX (1–2 weeks)**
- Foreground service with type `location`, `FOREGROUND_SERVICE_LOCATION` permission (Android 14+) ✅, notification with stop button.
- Live stats (distance, time, elevation), pause/resume, save to Room.
- GPX export (share sheet) and import (open `.gpx` from Files/email) ⚠️.
- Test with real walks; test with screen off and battery saver on.

**Phase 5: route planning (2–4 weeks)**
- Tap-to-add points, drag to edit, undo; distance and elevation profile.
- Snap to path: spike BRouter core vs own graph (time-box 3 days), pick one.
- Time estimate (Naismith's rule ⚠️).
- Save routes, import GPX as routes, export.

**Phase 6: follow a route (1–2 weeks)**
- Show route on map, progress, distance remaining, off-route warning, optional keep-screen-on.

**Phase 7: polish (1–2 weeks)**
- Layer toggles (access land, rights of way styling), hillshade (MapLibre supports it ✅), dark mode, settings, units, onboarding, app icon/name, crash handling.

**Phase 8: 3D fly-through (stretch, open-ended)**
- See risk 1. Do not start until phases 2–7 are solid.

**Phase 9: release**
- Sideload APK to her phone, or Play internal-testing track. Publishing publicly needs a Play developer account (one-time fee ⚠️) and a background-location declaration ✅ (Google reviews it, no guaranteed approval ✅).

---

## 7. Testing plan

- Unit tests: OSTN15 against OS's sample points ⚠️; GPX round-trips; distance/elevation maths; search ranking.
- Instrumented tests: recording service survives screen off/doze; permission flows.
- Field tests on the farm: no signal, cold, glove use, battery over a 3 h walk, GPS accuracy under trees.
- Compare contours and paths against paper OS Explorer for her area.

---

## 8. Risks

1. **3D terrain/fly-through.** Upstream MapLibre Native Android has no terrain yet. Newsletters from Dec 2025 and Mar 2026 call it one of the most-requested features and ask for funding ✅. A third-party fork (Siro) adds `setTerrain` ✅ but it's not upstream. Options: (a) wait; (b) use that fork (maintenance risk); (c) a WebView with MapLibre GL JS (which supports terrain ⚠️) reading local files; (d) custom OpenGL renderer from DEM (very large). Recommendation: ship without 3D, then try (c).
2. **"It doesn't look like OS Maps."** See summary point 3. Mitigation: mock-up first.
3. **Snap-to-path quality.** OSM path data in rural areas can be incomplete. Mitigation: use local council definitive-map data to check the farm's own paths ✅ (data exists per council).
4. **Background location on Android.** Battery optimisations kill recorders. Mitigation: foreground service, test on her real phone brand.
5. **Large offline files.** Phone storage, copy time. Mitigation: county-sized packs.
6. **Scope.** This is a big project. A full OS-Maps-parity app is a multi-month effort for one person ⚠️ (estimate). Ship phases 2–4 first.
7. **Data drift.** OS refreshes products on a schedule and the OSM data changes daily ⚠️. Version the packs.

---

## 9. Licensing and legal checklist

- **OS OpenData:** Open Government Licence. Required attribution: "Contains OS data © Crown copyright and database right 2026" (year of the data) ✅. Code-Point Open also needs "Contains Royal Mail data © Crown copyright and database right …" and "Contains National Statistics data © Crown copyright and database right …" ✅.
- **OpenStreetMap:** "© OpenStreetMap contributors", ODbL ⚠️. Do not bulk-download tiles from OSM's public tile servers ⚠️; build packs from the Geofabrik extract instead.
- **Environment Agency LiDAR / Natural England:** OGL + their copyright lines ✅.
- **Attribution must be visible in the app** (an About/Credits screen at minimum, plus map corner text) ⚠️.
- **Don't scrape OS Maps or reuse its tiles or app content.** Also don't use the "OS Maps" name or the OS logo; OS has a third-party style guide ✅ (exists). Pick your own name.
- **OS Data Hub API (alternative, not recommended for offline):** Premium plan gives £1,000/month free API transactions across OS Maps API, Vector Tile API and Features API ✅. I did not find rules on caching tiles for offline use ❓, so don't assume offline caching is allowed without reading the terms (docs.os.uk terms and conditions page).
- **OsmAnd code is GPL** ⚠️; if you copy it, your app must be GPL too. Reading it for ideas is fine.
- If it's ever sold or distributed publicly, re-check everything above. It's fine as a personal gift app.

---

## 10. Open questions for you and your friend

1. **Where is the farm?** England/Scotland/Wales (NI isn't covered). This decides LiDAR source and which council paths data to check.
2. **What phone** (model, Android version, free storage)? Decides minSdk and pack size limits.
3. **Does she need the OS paper look**, or is a clean modern topo map fine? (Show the Phase 1 mock-up.)
4. **Which features matter most?** If she'd mainly use contours + offline + recording, phases 2–4 cover most of it. Is 3D really wanted, or was it from OS's feature list?
5. **Does she want farm-specific things** (field boundaries, gates)? Field boundaries are probably not in the free OS data (MasterMap Topography is premium ✅ and is where I believe they live ⚠️); OSM may have some.
6. **Delivery:** sideload APK, Play Store, or F-Droid? Sideload is easiest.
7. **Who maintains it** after you hand it over (map updates each year)?
8. **Where did "romaps.com" come from?** I couldn't find it; could be a mis-hearing of another site.

---

## 11. Sources

OS Maps
- OS Maps App Store listing: https://apps.apple.com/app/os-maps/id978307846
- OS shop 3-month pass (£19.99): https://shop.ordnancesurvey.co.uk/os-maps-subscription-3-months.html
- OS shop 12-month page: https://shop.ordnancesurvey.co.uk/os-maps-subscription-12-months.html
- BMC member offer (mentions £35.99/yr): https://thebmc.co.uk/cy/bmc-members-get-60-day-free-trial-on-digital-os-maps-subscription

OS data
- Downloads API (sizes in section 3 came from here): https://api.os.uk/downloads/v1/products
- OS Open Zoomstack docs: https://docs.os.uk/os-downloads/products/maps-and-imagery-portfolio/os-open-zoomstack
- Zoomstack layer list (no footpaths): https://docs.os.uk/os-downloads/products/maps-and-imagery-portfolio/os-open-zoomstack/os-open-zoomstack-technical-specification/list-of-layers
- OS Terrain 50: https://docs.os.uk/os-downloads/products/land-and-terrain-portfolio/os-terrain-50
- OS Data Hub overview and plans: https://www.ordnancesurvey.co.uk/developers/os-data-hub
- Attribution guidance: https://www.ordnancesurvey.co.uk/opendata
- OS terms and conditions: https://docs.os.uk/os-downloads/resources/terms-and-conditions
- OS OSTN15 / coordinates: https://www.ordnancesurvey.co.uk/products/os-net/coordinates

Other data
- Geofabrik Great Britain: https://download.geofabrik.de/europe/great-britain.html
- Environment Agency LiDAR (OSM wiki overview): https://wiki.openstreetmap.org/wiki/UK_Environment_Agency_LIDAR
- Natural England CRoW Access Layer: https://ckan.publishing.service.gov.uk/dataset/05fa192a-06ba-4b2b-b98c-5b6bec5ff638
- OpenAndroMaps: https://wiki.openstreetmap.org/wiki/OpenAndroMaps
- footpathmap.co.uk: https://footpathmap.co.uk/

Tech
- MapLibre Android PMTiles docs: https://maplibre.org/maplibre-native/android/examples/data/PMTiles/
- MapLibre newsletters (terrain status): https://maplibre.org/news/2026-04-01-maplibre-newsletter-march-2026/
- maplibre-contour: https://github.com/onthegomap/maplibre-contour
- BRouter: https://github.com/abrensch/brouter and https://brouter.de/brouter/offline.html
- Android background location: https://developer.android.com/develop/sensors-and-location/location/permissions
- Play background location policy: https://support.google.com/googleplay/android-developer/answer/9799150

Verification note: sections marked ⚠️ come from my own knowledge, not from this research, and should be checked before you build on them. The sizes in section 3 were read live from the OS API on 27 Nov 2026; OS refreshes products, so they will drift.
