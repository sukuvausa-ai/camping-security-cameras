# Version 4.1

Camping Security Cameras is a single Android APK with Camera and Viewer roles for a shared Wi-Fi or hotspot network.

- Select individual front/rear feeds from multiple phones; rename them by campsite position.
- Watch a scrolling grid with adaptive Rows and Columns sliders.
- Expand a camera, mirror its view, take a photo or record silent video on the viewer.
- Use background camera sharing with an ongoing Android notification and Stop action.
- Pair each source once and reconnect remembered sources while sharing is active.
- Includes the campsite logo, splash screen and developer information for Suresh Kumar Varadachari, sukuva.usa@gmail.com.
- Version 4.1 aligns the main-menu Mode/Info buttons and developer credit.

## Downloads

`Camping-Security-Cameras-4.1.apk` is the universal debug-signed Android 11+ build. `Camping-Security-Cameras-Source-4.1.zip` contains the source and documentation. `SHA256SUMS.txt` provides file checksums. Local SDK paths, signing keys, pairing data and build caches are excluded from source.

Concurrent dual-lens capture depends on the source hardware/firmware. Each source serves one active viewer; multiple sources can feed that viewer. See the README and user guide for setup and limits.

## Verification

The production v4.1 build and Android lint passed. The preceding adaptive-grid implementation passed all 34 unit checks and dashboard/capture device instrumentation. The v4.1 menu alignment was physically inspected on a Fold6. The public screenshot fixture additionally exercises authenticated simulated streams, dashboard expansion and the Info dialog without opening real cameras. See [TESTING.md](../TESTING.md) for the detailed history.
