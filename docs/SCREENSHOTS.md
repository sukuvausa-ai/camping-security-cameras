# Campsite demonstration screenshots

The public images show the actual Camping Security Cameras v4.1 interface on a Galaxy Z Fold6. Camera tiles receive repeated JPEG frames from two authenticated loopback fixtures. Two AI-generated campsite images are reused across four simulated lens feeds. They are not live field recordings.

The fixture opens no real local cameras, creates no photo/video captures, and does not advertise to other devices. It temporarily replaces viewer choices and adds random test pairing keys. Its `finally` block restores the original viewer preferences and removes those keys. Running instrumentation temporarily closes the viewer's normal connections. Use a dedicated test viewer if you are actively watching cameras.

## Reproduce on Windows

1. Install a debug build of the app on an Android 11+ test phone with USB debugging enabled. The app and test APK must have the same signing key. A downloadable APK signed by another debug key may need to be replaced on a dedicated test device.
2. Set `JAVA_HOME` and `ANDROID_HOME` as described in the root README. Build/install your local app using `gradlew.bat :app:assembleDebug` and `adb -s YOUR_SERIAL install -r app/build/outputs/apk/debug/app-debug.apk`.
3. Run `./tools/capture-promo-screenshots.ps1 -ViewerSerial YOUR_SERIAL` from PowerShell. It builds the test APK, stages the supplied demo images, runs the opt-in screenshot test, and pulls three PNGs into `docs/media`. It then removes staged images/screenshots and the test package from the phone, and reopens the app.
4. Inspect every PNG before publishing. Device status/navigation bars are included; ensure no private notification content is visible.

`PromotionScreenshotTest` is skipped during ordinary test runs unless `-e promo true` is explicitly supplied. It requires `-e sceneDir /data/user/0/com.dualview.camera/files/promo-scenes` with the supplied images staged there. Screenshot readiness checks require four decoded previews and the dashboard's four-live status, followed by an enabled fullscreen photo control.

The splash image was captured separately from the branded launch screen. See [media provenance](media/README.md) for every published asset.
