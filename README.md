<img src="docs/media/logo.svg" alt="Camping Security Cameras logo" width="96" />

# Camping Security Cameras

## Give your unused Android phones a new job

Have spare Android phones sitting in a drawer? Turn them into campsite cameras and watch them from one phone. Put a phone near your tent, another by the entrance, and another facing your parking area. Connect them to the same Wi-Fi or mobile hotspot, choose the views you want, and keep your campsite in view.

**Reuse the phones you already own. One app. Multiple cameras. One display.**

No separate camera hardware is needed for this setup. Compatible phones, power and a shared local network are enough to get started. You can view locally without an internet connection.

**Developed by Suresh Kumar Varadachari** · [sukuva.usa@gmail.com](mailto:sukuva.usa@gmail.com)

**[Download Android APK v4.1](https://github.com/sukuvausa-ai/camping-security-cameras/releases/download/v4.1/Camping-Security-Cameras-4.1.apk)** · [All downloads and checksums](https://github.com/sukuvausa-ai/camping-security-cameras/releases/latest) · [User guide](docs/USER_GUIDE.md)

Android 11 or newer. One APK includes both **Viewer** and **Camera** modes. This download is a universal debug-signed build for direct installation; it is not a Play Store release.

## Around the campsite

![Illustrative forest campsite with tents and a picnic table](docs/media/campsite-tents.png)

*AI-generated campsite illustration. The app screenshots below show the real v4.1 interface receiving simulated feeds made from two generated scenes, reused across four camera tiles. They are demonstrations, not field recordings.*

## Screenshots

| Selected-camera dashboard | Expanded camera and capture controls |
| --- | --- |
| ![Actual app dashboard with four simulated campsite feeds](docs/media/dashboard-campsite-demo.png) | ![Actual fullscreen app view with simulated campsite entrance feed](docs/media/fullscreen-campsite-demo.png) |

| Splash screen | Developer information |
| --- | --- |
| ![Camping Security Cameras splash screen](docs/media/splash.png) | ![App information with developer name and email](docs/media/developer-info.png) |

[Screenshot details and reproduction](docs/SCREENSHOTS.md) · [Media provenance](docs/media/README.md)

## What you can do

- **Use one phone as the display and several as cameras.** Viewer mode receives remote feeds without opening its own cameras.
- **Choose individual lenses.** Select Rear, Front, or both per source device, with a checkbox for each camera.
- **Name positions.** Label feeds Tent entrance, North trail or Parking area. Names stay with the device/lens on that viewer.
- **Arrange a scrolling grid.** Rows and Columns sliders adapt to the selected cameras and screen size. Tap a tile to expand that lens.
- **Capture on the display phone.** Save JPEG photos and silent H.264 videos from fullscreen. Dual views stack rear above front; each lens has a mirror control.
- **Reconnect remembered sources.** Pair each device once, then reconnect automatically when sharing is active. Pull down to refresh connections or discover sources.
- **Share with the camera phone's screen off.** Start sharing while the app is visible, then use another app or switch off the display. Android's camera notification, Stop action and privacy indicators remain enabled.

## Get started

### A simple setup with spare phones

Use your everyday phone as the **Viewer**. Give each unused compatible Android phone the **Camera** role. Rename its feed to match where you place it, such as Tent entrance or Parking area, then select those feeds for your dashboard.

1. Download the APK from [Releases](https://github.com/sukuvausa-ai/camping-security-cameras/releases/latest) and install it on every phone. Android may ask you to allow installation from the app opening the APK.
2. Enable a mobile hotspot on the display phone, or connect all phones to the same Wi-Fi. Internet access is not needed for local streaming.
3. On each source phone, choose **Camera**, allow camera/notification access and start sharing.
4. On the display phone, choose **Viewer**, then **Connect / Select cameras**. Pair each new source with its six-digit code.
5. Check the desired Rear and Front cameras, rename their positions, then tap **Show selected cameras**.
6. Adjust the grid or tap a tile for **Take photo**, **Record video**, **Switch camera**, **Both views** and **Mirror** controls.

Photos are saved to `Pictures/Camping Security Cameras` and videos to `Movies/Camping Security Cameras` on the **viewing phone**. Recordings have no audio. Leaving fullscreen or losing the stream ends and saves the recording.

## Compatibility and limits

Concurrent front/rear capture depends on the **source phone's** public Android camera capabilities. Pixel 9a and Galaxy S23 were verified with both lenses. The tested Galaxy Z Fold6 firmware did not report concurrent front/rear support; it works as a viewer, or as a single-lens source. Unsupported sources show the limitation in the app.

Each source currently serves one active viewer. One viewer can receive several sources. Requested streams are 640 × 480 at up to 10 fps per lens; actual range, device count and frame rate depend on the phones and network. Feeds are not synchronized. Dense multi-phone setups and long unattended recordings have not been validated. Wi-Fi client isolation can prevent local connections.

After reboot, force-stop or process termination, open Camera mode once to resume sharing. The app does not start cameras at boot. A previous explicit Stop remains stopped until sharing is started again.

## Local connections and pairing

The app uses DNS-SD and bounded UDP discovery on the local network. Pairing uses a six-digit code with PBKDF2/HMAC verification; remembered peers use private random trust keys. Stream frames and control messages use AES-GCM authentication and encryption. No cloud account or cloud relay is required. See the [user guide](docs/USER_GUIDE.md#network-and-security) for protocol details.

## Build from source

Open the repository in Android Studio with Android SDK 36 and JDK 17 or newer, or run:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`. The application ID remains `com.dualview.camera` for upgrade compatibility. A locally rebuilt APK uses your local debug signing key, which may differ from the downloadable build.

[Verification history](TESTING.md) covers 34 unit checks, physical-device checks, synthetic network sessions and photo/video capture validation. [Release notes](docs/RELEASE_NOTES.md) describe v4.1.

## Developer

**Suresh Kumar Varadachari**<br>
Email: [sukuva.usa@gmail.com](mailto:sukuva.usa@gmail.com)<br>
LinkedIn: [Suresh Kumar Varadachari](https://www.linkedin.com/in/suresh-kumar-varadachari-0a9b9129/)

The same developer credit and contact details appear inside the app.
