# WatchBeam v2.1.1

All-in-one Android phone app to **design, load & edit, compile, sign, and wirelessly sideload** custom Wear OS Watch Face Format (WFF v2) watch faces and APKs/split bundles onto Wear OS 5/6 watches (built for **Samsung Galaxy Watch8**).

## Direct Downloads

- **[Download WatchBeam-v2.1.1.apk (5.9 MB — Latest)](https://github.com/shellyai2026/watchbeam/raw/main/dist/WatchBeam-v2.1.1.apk)**
  - **Fixed in v2.1.1**:
    - **Stale Green `Connected` Banner & Drop Recovery:** Immediately probes the Watch8 ADB socket on app resume (`onStart`) and on every heartbeat/action, clearing the green banner and restarting auto-reconnect discovery whenever the watch drops Wi-Fi while idle.
    - **Resilient `Apps` Tab Package Listing:** Multi-command fallback (`pm list packages -3 -f` → `cmd package list packages -3 -f` → `pm list packages -3`) with real diagnostic errors if the watch returns non-package output.
    - **Studio Non-Watch-Face Guard:** Warns and disables Visual Studio Remix when loading regular Wear OS companion apps (like `TerraNav Compass`) so they aren't accidentally remixed into blank watch faces.
  - Includes **Load & Edit Watch Face APKs** in Studio, Edge-to-Edge status bar fix, Samsung My Files APK picker fix, Auto-Reconnect, Share-to-WatchBeam, Split Bundles, Batch Queue, Watch Apps + APK Backup, Watch Screenshots, Wi-Fi File Push & Mini ADB Shell.
  - SHA-256: `126f7c064faf94817a70e9f049c8a34f2ace11c3c53557cb388f2afbad1efb6e`
- **[Download TerraNavPro-WatchFace-v1.1.0.apk (290 KB — Digital Cockpit, Compass, GPS Weather, Steps, km & Speed)](https://github.com/shellyai2026/watchbeam/raw/main/dist/TerraNavPro-WatchFace-v1.1.0.apk)**
  - Tactical digital WFF v2 watch face featuring **Time + Live Seconds + Date**, **360° rotating precision compass bezel**, **Gyro Spirit Level**, **GPS Weather & 3-Hour Forecast**, **Steps (`[STEP_COUNT]`)**, **Distance in kilometres (`km`)**, **Live GPS Speed (`km/h`)**, **Battery Life (`%` + bar)**, **Pulsing Heart Rate (`BPM`)**, 4 tactical themes & AOD.
  - SHA-256: `e0bf71a73051bf9bd0cad8577eb017d319138a544604d643d4d079cb97b930b6`
- **[Download TerraNavPro-CompassGPS-v1.1.0.apk (1.1 MB — Companion Compass, Speed & GPS Weather Engine)](https://github.com/shellyai2026/watchbeam/raw/main/dist/TerraNavPro-CompassGPS-v1.1.0.apk)**
  - Companion Wear OS 6 app + 3 Complication Providers feeding live **9-axis magnetometer headings (True North)**, **Live GPS Speed (`km/h`) & Satellite Trip Distance (`km`)**, **Watch8 GPS coordinates/altitude/barometer**, and **Open-Meteo live GPS weather** directly to TerraNav Pro!
  - SHA-256: `e2c3e25193df8148dffbd6cf95c089229328127183a6c6f6ed32b92f0cb08a5f`
- **[Download ChronoTourbillon-Watch8-v1.0.0.apk (759 KB — Intricate Mechanical Watch Face)](https://github.com/shellyai2026/watchbeam/raw/main/dist/ChronoTourbillon-Watch8-v1.0.0.apk)**
  - Skeletonized Swiss-inspired mechanical tourbillon with **11 mathematically interlocking spinning gears**, 4-layer animated 6 o'clock flying tourbillon (escape wheel, breathing blued hairspring, 2.5 Hz oscillating balance wheel, 60s rotating cage + floating rhodium bridge), 24-hour rotating Day/Night celestial disc, live Power Reserve & Step Chrono needles, pulsing Heart Rate ruby, sweeping second hand, Gyro sapphire tilt glare, 4 on-watch themes & AOD mode.
  - SHA-256: `4505d0a283cb59884c44fc2ff1c5d1d571412a02fed51786b405eeb0487a1e65`
- **[Download SolarDigital-Watch8-v1.0.1.apk (190 KB, standalone watch face)](https://github.com/shellyai2026/watchbeam/raw/main/dist/SolarDigital-Watch8-v1.0.1.apk)**
  - SHA-256: `a89a244d8e5752d61537fbabd5dadc3aa1469d4bd310a847a6b8b1929a010c54`
