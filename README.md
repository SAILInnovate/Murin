# Murin — Offline Maps for Great Britain

**Made for Murin.**

Murin is a walking and cycling map app for Android, built for places with little or no mobile signal. Once the map files are on your phone, **everything works completely offline** — no signal needed, no account or login, no subscription, and nothing is ever sent over the internet.

---

## What you can do with it

- **Detailed topographic maps** — contour lines with heights, woods, rivers, lakes, buildings, roads, and place names across Great Britain (with 4 map styles: *Outdoor*, *Road*, *Light*, and *Night*).
- **Footpaths & bridleways** — public footpaths, bridleways, byways, and tracks drawn clearly on the map. Tap any path to see what kind it is.
- **Search offline** — look up villages, hills, postcodes, OS grid references, or coordinates with no signal.
- **OS Grid References** — always shown on screen (tap to copy) and matches a paper OS map.
- **Plan a walk** — tap points on the map and let the route snap along footpaths automatically, with total distance, climb, elevation graph, and estimated walking time.
- **Follow a route** — see how far is left, percentage done, estimated time remaining, and get a buzz if you drift off-route.
- **Record your walks** — keeps tracking even when your screen is locked, and saves your route, distance, time, and climb.
- **Save pins** — press and hold anywhere on the map (or tap **Mark** while recording) to save places like gates, car parks, viewpoints, or hazards.
- **Share & open GPX files** — open a `.gpx` file sent by email or WhatsApp to load a route, or export your saved walks, routes, and pins.

---

## How to install Murin on your phone

> **Note:** Murin is for **Android phones** (it doesn't work on iPhones).

### Step 1: Install the app

1. On your phone, tap here to download Murin:
   **[Download Murin (`murin-0.3.0.apk`)](https://github.com/SAILInnovate/Murin/releases/latest/download/murin-0.3.0.apk)**
   *(Or open the [Releases page](https://github.com/SAILInnovate/Murin/releases) and tap `murin-0.3.0.apk`.)*
2. Once it finishes downloading, tap the downloaded file (or find it in your phone's **Files** / **Downloads** app).
3. Android will say your browser or Files app isn't allowed to install apps yet — tap **Settings**, switch on **Allow from this source**, then go back and tap **Install**.
4. If Google Play Protect pops up saying it doesn't recognise the app, tap **More details → Install anyway**. *(This is completely normal for a private app that isn't on the Play Store.)*

### Step 2: Add your offline map pack

The app itself doesn't come with the map files built in (they are large), so you add them once:

1. Download or copy the map pack files sent to you (`basemap.pmtiles`, `paths.pmtiles`, `places.db`, `dem.bin`, `routing.bin`, and `manifest.json`) onto your phone (for example into your **Downloads** folder).
2. Open **Murin** and tap **Add a map pack** (or tap the menu **☰ → Map packs & settings**).
3. Tap **Add pack files…**, select those map files, and wait while Murin copies them in.
4. Once copied, tap the back arrow — your map is ready to use anywhere, even in airplane mode.

*(You can delete the extra copies from your Downloads folder afterwards to free up space.)*

---

## Quick tips for using Murin

- **Drop & save a pin:** Press and hold anywhere on the map, then tap the bookmark icon to name and save it.
- **Check a path:** Tap any green or red dashed path to see whether it's a footpath, bridleway, or track.
- **Copy your grid reference:** Tap the **GRID** box near the bottom of the map.
- **Change map look or units (miles/km):** Open **☰ → Map packs & settings**.
- **Find your saved walks, routes & pins:** Tap **Saved** at the bottom of the map.

---

## Data licences & credits

- Contains OS data © Crown copyright and database right 2026 — Open Government Licence v3.0
- Footpaths and bridleways © OpenStreetMap contributors — Open Database Licence
- Contains Royal Mail data © Royal Mail copyright and database right 2026
- Contains National Statistics data © Crown copyright and database right 2026
- Fonts: Source Sans Pro (SIL Open Font Licence) · Map engine: MapLibre Native (BSD-2)
- *OpenStreetMap shows where paths are mapped; the local council's Definitive Map is the legal record of public rights of way.*
- *Murin is a personal project and is not made by, or endorsed by, Ordnance Survey.*

---

<details>
<summary><strong>For developers: building the app &amp; map packs</strong></summary>

### Repository layout

```text
android/            Android app (Kotlin, Jetpack Compose, MapLibre Native, Room)
tools/pipeline/     Scripts that build offline map packs from open data (Python, bash)
dist/               Pre-built sideloadable APKs (latest: dist/murin-0.3.0.apk)
PLAN.md             Original research and architecture notes
```

### Build the Android app

Requires JDK 17+ and the Android SDK (`compileSdk 36`).

```bash
cd android
./gradlew :app:testDebugUnitTest      # run unit tests
./gradlew :app:assembleRelease        # release APK (R8-minified, debug-signed for sideloading)
```

### Build a map pack (on a computer)

Requires `brew install pmtiles tippecanoe osmium-tool`, Python 3 (`numpy`, `tifffile`, `imagecodecs`, `pyproj`), ~15 GB free disk, and 8+ GB RAM for all of Great Britain.

```bash
cd tools/pipeline
./build_all.sh gb                                 # whole of Great Britain (~4.2 GB pack)
./build_all.sh lakes -3.45,54.35,-2.95,54.65      # small regional test pack
```

Or copy a built pack directly over USB with `adb`:

```bash
adb install dist/murin-0.3.0.apk
adb push ~/osmaps-data/packs/gb /sdcard/Android/data/app.murin.gb/files/packs/gb
```

</details>
