# Camping Security Cameras 4.1

Developed by **Suresh Kumar Varadachari**. One Android APK provides **Viewer** and **Camera** modes. Install `Camping-Security-Cameras-4.1.apk` on each phone. It updates the existing app and preserves pairing identities.

## Campsite setup

1. Turn on Mobile Hotspot in the display phone's Android settings, or use an existing Wi-Fi network.
2. Connect every source phone to that hotspot/network and choose **Camera** in the app. Allow Camera and notification access, then start sharing while the phone is unlocked.
3. Choose **Viewer** on the display phone. It shows remote cameras only and never opens the display phone's cameras.
4. Tap **Connect / Select cameras**. New devices appear automatically; pair each source once using the six-digit code on that source phone.
5. Check **Rear**, **Front**, or both under each device. Use **Rename** to label each feed by its position or direction, such as Tent entrance, North, or Car side.
6. Tap **Show selected cameras**. Only the checked feeds appear on the main dashboard. Saved choices reconnect automatically on later launches.

Internet access is not needed for local viewing. Keep source phones within hotspot range. The app does not change hotspot credentials or system settings. Its campsite splash screen retains the developer credit, then opens the remembered role.

## App identity and developer info

The app icon, splash screen, role chooser and main menu use the campsite/camera logo and **Camping Security Cameras** name. The main menu also shows **Developed by Suresh Kumar Varadachari**. Tap **Info** to view the developer's name, email and LinkedIn profile.

- Email: sukuva.usa@gmail.com
- LinkedIn: https://www.linkedin.com/in/suresh-kumar-varadachari-0a9b9129/

The email button opens an email composer; the LinkedIn button opens the profile. Neither action runs until tapped. Contact values are defined in `app/src/main/res/values/strings.xml`.

## Selection and dashboard

- The camera list is on its own screen. All discovered/remembered remote devices have separate Rear and Front checkboxes and Rename buttons. Unchecked feeds do not appear on the dashboard.
- A selected rear camera and front camera from the same device become **two separate grid tiles**, using one authenticated connection to that source.
- Both lenses require the source's concurrent front/rear support. A source without that support permits one lens at a time and explains the limitation. The viewing phone's own concurrent-camera support is irrelevant because Viewer does not capture locally.
- Position names are saved independently per device/lens on this display. They appear on the tile, fullscreen heading, preview label and capture filename. Device names and lens facing remain visible underneath. **Reset name** restores the default name. Long-pressing a dashboard tile also opens Rename.
- The dashboard rearranges live as you drag the **Rows** and **Columns** sliders. Rows controls how many rows fit on screen; Columns controls how many cameras fit across. Maximum values adapt to the selected camera count, available screen space and current column count. For example, 3 visible rows and 5 columns are available when there are enough selected feeds and screen space. Additional rows scroll. Your choices are remembered and clamped safely after rotation or camera-selection changes. The larger full-width **Connect / Select cameras** button remains.
- Navigation, pairing, naming, camera selection, photo/video, mirroring, sharing and contact controls use matching vector icons. Small grid cells simplify secondary labels and keep the full controls available after expanding a camera.
- Android Back on the main dashboard opens an **Exit app?** confirmation. **Keep watching** cancels; **Exit** closes the viewer and its connections. Camera phones keep their own background sharing enabled. Back from selection or fullscreen returns to the dashboard normally.
- Tap a tile to expand that exact lens. The mirror icon mirrors the tile; independent rear/front choices persist into fullscreen and saved captures.
- Pull down at the top to reconnect selected sources. Pull down in the selection screen to discover new cameras. New/unselected sources stay out of the main grid until chosen.
- On upgrade, previously remembered remote choices are migrated to the dashboard. The old **This device** preview is removed.

## Fullscreen photo and video

Tap any tile to open that camera fullscreen. **Take photo** saves a JPEG in `Pictures/Camping Security Cameras`; **Record video** / **Stop recording** saves a silent H.264 MP4 in `Movies/Camping Security Cameras`, both on the viewing phone.

Fullscreen retains **Switch camera**, **Both views** (when supported), and independent **Mirror: On / Off** controls. Dual fullscreen previews and captures place rear above front. These fullscreen changes do not change which feeds are checked for the main grid. **Grid** or Android Back returns to the dashboard and restores its chosen feed combination.

Captures use live stream resolution and up to 10 fps for video. Recording starts only when requested. Leaving fullscreen, backgrounding the app, or losing the stream ends and saves a recording. Tap the saved-file message to open it in a Gallery/player app. Failed incomplete files are removed. No microphone, storage-library or screen-recording permission is needed.

## Background camera sharing

Camera mode uses an Android camera foreground service with an ongoing **Camera sharing active** notification and **Stop sharing** action. A source may run another app or turn its display off after sharing starts. Camera privacy indicators remain enabled.

Enabled sharing resumes when Camera mode is reopened, including restored screens. An explicit Stop in the app or notification stays stopped until Start sharing or an explicit Camera-role selection. After a reboot, force-stop or process termination, open the app once to resume sharing; the app does not launch cameras at boot or from the background. Camera mode never reconnects former peers as a viewer.

## Network and security

DNS-SD and bounded UDP identity announcements discover sources. A hotspot-host viewer can connect through its downstream local interface without having a Wi-Fi client Network. TCP port 52741 carries the authenticated live stream; UDP port 52742 carries public discovery metadata only.

Each source is paired separately. Initial pairing uses a six-digit code, PBKDF2-SHA256 and HMAC-SHA256 challenge verification. A private random 256-bit trust key enables future reconnects. Frames, commands and capability acknowledgements use authenticated AES-256-GCM. Discovery never transmits pairing keys or images. Credentials are excluded from backup and device transfer.

Each source currently serves one active display. A valid code pairing may move it to another display; a former display's automatic reconnect cannot take the active session back. One viewer can receive multiple independent sources. Offscreen tiles skip bitmap decoding, and disconnected previews expire after 2.5 seconds. Practical source counts, range and frame rates depend on hardware and the network. Streams are not synchronized.

Android 11+ is required. Sources request 640×480 JPEG streams at up to 10 fps per active camera. Some networks isolate clients and prevent local connections.

## Build and verification

Open the source folder in Android Studio, or build with JDK 17+ and Android SDK 36:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`. The exported APK is a copy of this same universal debug build.

Instrumentation builds with `assembleDebugAndroidTest`. `DashboardSelectionIntegrationTest` exercises per-lens selection, names, scrolling, correct-lens expansion, deselection and reconnect using synthetic sources. `ExpandedCaptureIntegrationTest` verifies mirrored JPEG/MP4 pixels, Gallery paths and save-on-back. Additional tests cover pairing, authenticated handoff, sharing resume, and UDP discovery on a hotspot host. Fixture credentials and captured synthetic media are removed afterward. See [TESTING.md](../TESTING.md) for device results and limits.
