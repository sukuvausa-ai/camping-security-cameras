# Device verification

## Version 4.1: main-menu header alignment

- Info and Mode now share a 96 × 48 dp action size and align along the same left and right edges. This gives the Mode icon and label enough width.
- Split the developer credit into a smaller Developed by label and a separate, larger name. The credit aligns with the app title's text inset, uses natural line wrapping and centers vertically with Mode without baseline/padding offsets.
- Build and Android lint passed. Physical Fold6 layout inspection confirmed identical Info/Mode horizontal bounds and heights, the full developer name, and matching title/credit text insets. This is a reversible presentation change; no new tests were added.
- Installed on both connected phones. Camera selections, stream controls, grid settings and contact details are unchanged.

## Version 4.0: adaptive grid seek bars, control icons and confirmed exit

- Added Rows and Columns seek bars. Changes rearrange existing camera tiles without replacing source sessions. Defaults balance selected feeds; limits account for source count, screen dimensions and readable cell sizes. Rows controls visible row height; extra rows scroll. Changing columns recalculates the maximum rows, and preferences survive recreation and selection changes.
- Added vector icons for connection, selection, layout dimensions, back/navigation, role switching, naming, photo/video, mirroring, sharing, email and external links. Compact cells reduce secondary labels and hide the small-cell mirror button; fullscreen mirroring remains available.
- Main-menu Android Back now asks Exit app? Keep watching preserves the viewer; Exit finishes it. Fullscreen/selection Back continues to return to the dashboard without an exit prompt.
- Build, Android lint and all 34 unit checks passed. Six sizing checks include a 3-visible-row/5-column plan with scrolling overflow, small-screen bounds, empty/unmeasured screens, feed-count limits, balanced defaults and dependent row maxima.
- Fold6 dashboard instrumentation passed real seek-bar accessibility actions, dependent maxima, unchanged connection counts while resizing, scroll overflow, saved layout after recreation, exit cancellation and confirmed exit, plus the existing selection/naming/deselection/reconnection checks. Pixel synthetic JPEG/MP4 capture and save-on-back checks passed with the new control icons. Test artifacts and test APKs were removed afterward.
- Installed on the connected Pixel and Fold6. Physical Fold6 inspection confirmed live remote feeds and the row/column controls; the displayed maxima matched the current two selected feeds. No personal camera images were saved for verification.

## Version 3.9: simpler scrolling menu and developer info

- Removed the layout selector and made the dashboard a single scrollable list of full-width camera tiles. Connect / Select cameras now spans the screen, is 64 dp tall, and uses 18 sp text.
- Main menu now shows the full Camping Security Cameras name, campsite/camera logo, Developed by Suresh Kumar Varadachari credit, and an Info button with an information icon. The app icon, splash and role chooser share the branding. Role chooser content can scroll on smaller screens.
- Info displays the provided sukuva.usa@gmail.com address and the LinkedIn author profile found under the matching full name: https://www.linkedin.com/in/suresh-kumar-varadachari-0a9b9129/. Email and profile links open only when tapped; verification opened neither external app and sent no messages.
- Build, Android lint and all 28 unit checks passed. The existing dashboard integration check passed after adapting it to the single scrolling layout: selection, aliases, visible scrolling to individual feeds, recreation, exact lens expansion, deselection and reconnect. Physical Fold6 verification confirmed the full app name, logo, main-menu credit, full-width Connect button and all Info contact fields. Test APK removed afterward.

## Version 3.8: Camping Security Cameras, remote-only selected-feed dashboard

- Renamed the installed app and splash to **Camping Security Cameras**, retaining **Developed by Suresh Kumar Varadachari**. Viewer and fullscreen no longer start local camera capture. Previous source pairings remain compatible.
- Added **Connect / Select cameras** as a separate discovery/pairing screen with independent Rear and Front checkboxes and per-lens Rename/Reset actions. Applied choices and position names persist; remembered selected cameras reconnect automatically. A selected front and rear from one device use one source connection and render separate grid tiles.
- Main dashboard supports scrollable List, 2-column and 3-column layouts, per-tile mirroring, and tap-to-expand for the specific lens. Fullscreen switch/Both controls do not change the checked dashboard feeds. Position names carry into expanded headings and capture filenames. Removed the own-device preview and its lifecycle code.
- Build, Android lint and all 28 unit checks passed. Fold6 dashboard instrumentation passed selecting both feeds from one synthetic source plus another device's rear feed; excluding a third source; renaming one camera to North entrance through the real dialog; all layouts without connection replacement; state recreation; exact front/rear expansion; alias persistence; deselection; and pull-to-refresh without adding unselected sources. This also covered a fast selection-screen return that requires updating the resumed dashboard even if it never stopped.
- Pixel fullscreen capture instrumentation passed mirrored single and vertical-dual JPEGs, decodable MP4s, save-on-back, renamed Gallery paths and returning to only the checked dashboard feeds. Tests saved synthetic pixels only and removed their media, bookmarks and keys. Test APKs were removed.
- Installed the final build on Pixel and Fold6. Physical Fold6 dashboard showed **4 live / 4 cameras / 2 devices**: Pixel front/rear and S23 front/rear over the hotspot. No CameraSharingService was running on the display phone. The Pixel was restored to Camera mode and background sharing.
- The dashboard test explicitly verified vertical scrolling when List mode placed cameras below the screen. The main grid uses ScrollView in every layout, and live text updates avoid issuing repeated unchanged accessibility/text events while scrolling.

## Version 3.7: unsupported dual-camera controls

- The Fold6's camera service reports **Concurrent ID combinations: None**. Both views previously fell back to rear capture and hid the explanation behind the returning live status.
- Sources now send their concurrent front/rear capability in an optional encrypted status extension. Older source messages and older viewers remain compatible. Unsupported sources show a disabled **Both unavailable** button plus a persistent explanation in the list and fullscreen. Front/rear switching remains available.
- Build, Android lint and all 28 unit checks passed, including legacy status compatibility, both capability values, and malformed capability rejection. Fold6 instrumentation passed individual rear/front previews, persistent unsupported-state controls in the list and expanded view, photo readiness, back navigation and background camera release/resume. Test APK removed afterward; no real camera media saved.
- Installed 3.7 on the connected Fold6 and Pixel. The Fold6's front preview was live with the limitation message visible. This change makes unsupported behavior explicit; it does not enable concurrent cameras on the Fold6.
- Physical regression check confirmed the Pixel's **Both views** button remained available and produced **LIVE · Both cameras** on the Fold6 alongside 3 live devices. The Pixel was returned to background sharing with its display off.

## Version 3.6: Camping Surveillance, credited splash and hotspot hosting

- Renamed the app to Camping Surveillance, with a campsite icon, a branded launch screen, and **Developed by Suresh Kumar Varadachari**. Observed the splash on the Fold6. Existing package, pairings and selected roles remain compatible with prior releases. New Gallery media uses Pictures/Camping Surveillance and Movies/Camping Surveillance.
- Added bounded UDP source announcements alongside DNS-SD and a local-interface connection path for a viewer that provides the hotspot itself. The app does not require a TRANSPORT_WIFI client Network on the hotspot host or change system hotspot settings. Source announcements include only public identity/name/port metadata; the encrypted authenticated stream is unchanged.
- Build, Android lint and 25 unit checks passed, including malformed/truncated announcement rejection and hotspot subnet matching. Two Fold6 discovery instrumentation checks passed: an isolated UDP fixture and a real Pixel announcement received across Wi-Fi at the Fold6's hotspot gateway without DNS-SD.
- Both multi-source discovery/reconnect tests passed on the Pixel. The fullscreen synthetic capture test also passed: mirrored single/dual JPEGs and decodable MP4s saved to the renamed Gallery folders. Fixture media and the test APKs were removed after verification.
- Physical verification used the Fold6 as hotspot host with the Pixel connected over Wi-Fi. The viewer showed 3 live devices: its own camera, Pixel, and the compatible existing S23 source. The Pixel continued sharing with its display off. The app's own hotspot server connection was tested without a Wi-Fi client interface on the Fold6.

## Version 3.5: CameraLink, local viewer camera and sharing resume

- Renamed the installed app to CameraLink without changing its package, protocol or existing pairing identities. New captures use Pictures/CameraLink and Movies/CameraLink.
- Added the viewing phone's own camera as the first named **This device** card, with the same selection, mirror, expansion and capture controls. Its encrypted connection binds only to loopback and is not advertised over Wi-Fi. Local capture ends after the viewer goes into the background and resumes on return.
- Enabled Camera-mode sharing resumes when an existing screen is restored, without an extra Start sharing tap. App and notification Stop actions persist. Camera mode no longer attempts outgoing connections to peers saved from its former Viewer role; this was reproduced by the Pixel's saved pairing and covered with a regression check.
- Build, lint and all 14 unit checks passed. Pixel instrumentation passed sharing resume/explicit Stop, both production listener handoff checks, both multi-source discovery/reconnect checks, and fullscreen synthetic JPEG/MP4 capture with the new Gallery paths. Fold6 instrumentation passed own rear/front switching, Both selection, full-screen capture readiness, back navigation, camera release on background and automatic restart on return. No personal camera media was saved.
- Installed the updated APK on the connected Pixel and Fold6. The S23 can continue streaming with the compatible previous version; install the new universal APK on it to update its app name too.

## Version 3.4: pairing a new display while the old display is connected

- Diagnosed the S23 listener waiting inside its old Pixel session, which prevented the Fold6's pairing handshake from being served.
- The listener now accepts bounded concurrent handshakes. Only a valid code pairing can replace a different active display; an old display's trusted reconnect cannot take the active session back. Socket cleanup and commands are scoped to the owning session.
- Build, lint and all 14 unit checks passed. Fold6 instrumentation passed the production-listener handoff test (wrong-code isolation, correct-code takeover, old-viewer reconnect rejection, new-viewer trusted reconnect) and both existing multi-device pairing/reconnect tests. Synthetic trust entries and the test APK were removed.
- Installed 3.4 on the Fold6 and S23. Paired the physical S23 successfully while the Pixel remained live on the Fold6. Selected Both views for both sources and confirmed 2 live devices / four cameras, including with the S23 display dozing. No personal camera captures were saved.

## Version 3.3: vertical expanded dual view

- Fullscreen Both views places the rear camera above the front camera. The list's compact dual layout is unchanged.
- Build, lint and 14 unit checks passed. Pixel instrumentation verified equal-width fullscreen previews with front below rear, preserved independent mirror settings, top/bottom JPEG pixels and dimensions, and decoded top/bottom MP4 pixels.
- Installed on both phones and confirmed that the S23's two live expanded previews were vertically stacked on the Pixel. Dual photos and videos use the same rear-above-front composition. Test captures used only synthetic frames and were removed afterward.

## Version 3.2: mirror controls

- Added independent **Mirror: On / Off** buttons inside each rear/front preview in the list and fullscreen viewer. Preferences are saved per device and camera and shared between both views.
- Build, Android lint, and 14 unit checks passed.
- Pixel instrumentation used asymmetric red/blue rear and green/yellow front frames. It verified toggling from the list, persistence into fullscreen, independent front/rear toggles, and persistence back into the device list. JPEG and decoded MP4 pixels matched the selected mirror settings in both single and dual view. Fixture media and preferences were removed afterward.
- Installed the same final APK on both phones. The S23 was returned to background sharing. Mirroring is applied on the viewer and does not restart the source's cameras.

## Version 3.1: universal roles, multi-device list, fullscreen and capture

- One APK provides Viewer and Camera modes on both phones. The original launcher component remains compatible with existing shortcuts. Camera features are optional for installation; Viewer mode opens none of the viewing phone's cameras.
- On the Pixel 9a, the scrollable viewer discovered the S23 by its device name and reused its existing pairing. Names and facing labels appeared on its preview.
- Physical checks on the S23 verified rear-only, front-only, both cameras, and return to single-camera capture. Android's camera service showed exactly the requested camera IDs open. The named preview remained live after the S23 entered the background and locked its display.
- Build and Android lint passed. All 14 unit checks passed (8 framing/encryption checks and 6 camera-control checks).
- Both multi-device instrumentation checks passed on the Pixel: first PIN pairing followed by trusted reconnect; and multiple independently discovered, encrypted synthetic sources with separate selections, distinct decoded preview colors, scrolling, and isolated reconnection. A real pull-down gesture reconnected the existing two sources and discovered a third source added after refresh.
- The fullscreen capture instrumentation check passed on the Pixel. Expand opened the selected source, and returning to the list restored the picker. Single and dual JPEGs had the expected dimensions and red/green test pixels. Single and dual H.264 MP4s were decodable, retained the expected colors, had valid durations and no audio track, and were published in `Movies/DualView`. Photos were published in `Pictures/DualView`. A clip was also saved successfully when navigating back during recording.
- The final APK was installed on both physical phones. The S23's named feed opened fullscreen on the Pixel with live camera-selection, photo, and recording controls enabled. Returning through **‹ Devices** restored the live device list. The S23 was left sharing in the background with its display dozing. Physical live camera images were viewed but were not captured for this check.
- Capture verification used only synthetic colored frames. Its Gallery files, temporary trust keys/bookmarks, and discovery advertisements were removed after testing. No personal live camera images were saved for verification.

Physical devices include Pixel 9a and Galaxy S23 (SM-S911W) as simultaneous camera sources, with Galaxy Z Fold6 (SM-F956U) as the viewer. Larger source counts were verified with synthetic sources; long-duration recordings were not tested. Practical source count and frame rate depend on the network, source hardware, and viewer performance.

## Version 2.2: background / screen-off S23 sender

- Build, Android lint, and all eight existing unit checks passed.
- Installed on both phones. The user granted notification permission through Android's normal prompt.
- The S23 handed its cameras to a camera-type foreground service using two ImageAnalysis streams and its existing encrypted pairing. Android reported `isForeground=true`, camera service type `0x40`, an ongoing camera-sharing notification, and one Stop action.
- Both S23 camera IDs remained open after Home and screen lock; logs confirmed continuing frames from both cameras. The Pixel showed **4 / 4 LIVE** with four live panel indicators.
- A 30-second locked/dozing interval was verified with the S23's charging stay-awake option disabled. After the interval, Android still reported `mWakefulness=Dozing`, frame counters from both cameras had advanced, and the Pixel still showed **4 / 4 LIVE**. Stay awake while charging was left disabled at completion so the S23 display could remain off as requested.
- The current service process logged no fatal exception during these checks. Both cameras continued sharing for several minutes in the background. No camera frames were saved.

The app screen does not need to remain open on the S23. The ongoing notification, Stop action, app icon, and Android camera privacy indicators remain available. Long unattended sessions, OEM battery restrictions, and process termination recovery were not verified. A stopped or killed service must be started from the visible app again.

## Version 2.1: discovery and remembered pairing

- Build and Android lint passed; eight unit tests passed, with zero failures.
- Android DNS-SD discovered the S23 automatically. The first-pair test verified that its address was filled in, entered only its six-digit code, and reached **4 / 4 LIVE**.
- Both app processes were stopped and relaunched through their launcher activity. Each restored its previous role. The Pixel authenticated the remembered phone and returned to **4 / 4 LIVE** without opening a dialog or entering any text. The S23 showed **2 / 2 LIVE** in sharing mode.
- Logs confirmed `DNS-SD found ... paired=true` and `Authenticated remembered phone` after restart.
- The final build corrects concurrent-camera cleanup to use `unbindAll()` only while this activity's session remains bound. CameraX disallows individual-use-case unbinding in concurrent mode.
- After installing that final build on both phones, `tools/test-auto-reconnect.ps1 -TestWifiInterruption` passed all three physical checks without entering text: restart both processes, send the viewer to the background and return, and disable/re-enable the S23's Wi-Fi. Each check restored **4 / 4 LIVE** automatically. The background check verified that the app process survived; neither current app process logged a fatal exception.
- Wi-Fi was re-enabled, both apps were left open, and all four feeds were live on the Pixel at completion.

Pairing credentials remain in private app storage and are excluded from cloud backup and device transfer. No camera frames were saved during testing.

## Version 2.0: four views over Wi-Fi

Tested December 12, 2026 with Pixel 9a as viewer and Galaxy S23 (SM-S911W) as sender, both Android 16 (API 36).

- Both physical phones opened their front and rear cameras concurrently.
- S23 bound Preview + ImageAnalysis for both cameras. The two analysis streams produced 640×480 frames.
- The Pixel connected to the S23's local Wi-Fi address. A deliberately wrong pairing code was rejected, and the Pixel remained at **2 / 4 LIVE**, with remote panels waiting.
- The correct pairing code authenticated successfully. The Pixel showed **4 / 4 LIVE** and all four panel indicators showed **LIVE**.
- Sender/receiver logs confirmed hundreds of encoded, encrypted, transmitted, decrypted, and displayed frames. Camera frames were not saved as test artifacts.
- The Pixel remained at **4 / 4 LIVE** after rotating to landscape. Its original portrait rotation lock was restored.
- Sending the Pixel to the background released its two local cameras, closed the receiving socket, and caused the S23 to return to waiting for a viewer.
- Unit checks cover fragmented multiplexed frames, oversized packet rejection, truncated frames, encrypted frame round trips, modified ciphertext rejection, and different pairing proofs for wrong codes.
- Final build, Android lint, and all six unit tests passed. After installing the final APK on both phones, `tools/connect-test-devices.ps1` paired the devices through the normal app UI and verified **4 / 4 LIVE**, with all four panel indicators live. The phones were left in this connected state.

The remote feed rate is capped at 10 fps per camera and is not synchronized to local capture. Only this device pair and this Wi-Fi network were physically tested.

## Version 1.1: two views

Tested December 12, 2026 on the connected Google Pixel 9a, Android 16 (API 36).

## Build

`gradlew.bat :app:assembleDebug :app:lintDebug` completed successfully for version 1.1. Lint has no errors; remaining warnings concern English strings, dependency update suggestions, and backup configuration.

## Observed results

- Installed and launched successfully; camera permission was granted through Android's normal permission dialog.
- User confirmed that both camera views were visible.
- Both CameraX previews reported `STREAMING` simultaneously. Android camera service listed camera IDs `0` and `1` open for `com.dualview.camera`.
- Swap changed panel order; Layout changed stacked panels to side-by-side panels. Both live indicators remained active.
- Pause changed the UI to `PAUSED`, hid the preview views, and left the camera service with no active camera clients. Resume restored both streams.
- Sending the app to the background released both cameras after the activity transition. Returning restored both streams.
- Rotation to landscape and back recreated the activity successfully and restored both streams. Original system rotation lock was restored to portrait after the test.
- Version 1.1 reverses both images relative to version 1.0 by default (`rearMirrored=true`, `frontMirrored=false`). Independent mirror buttons changed each view's horizontal scale and corresponding UI state without rebinding the cameras.
- Mirror preferences survived landscape/portrait rotation and a full app stop/relaunch. Final state is rear mirror on, front mirror off, both previews streaming.
- No `AndroidRuntime` crash appeared during these checks. Camera image frames were not saved as test artifacts.

The subjective left/right movement preference is adjustable using the Mirror buttons. Unsupported-device behavior and Android 11/12 compatibility were not tested on physical hardware. This app provides live preview only.
