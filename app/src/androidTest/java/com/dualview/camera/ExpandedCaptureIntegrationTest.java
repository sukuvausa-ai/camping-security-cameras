package com.dualview.camera;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.*;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.*;
import java.util.concurrent.atomic.*;
import static org.junit.Assert.*;

/** Only synthetic frames are captured; fixture media is removed after verification. */
@RunWith(AndroidJUnit4.class)
public class ExpandedCaptureIntegrationTest {
    interface Check { boolean ok() throws Exception; }
    private void await(Check check) throws Exception {
        long deadline = System.currentTimeMillis() + 15000;
        while (System.currentTimeMillis() < deadline) { if (check.ok()) return; Thread.sleep(100); }
        fail("Timed out waiting for fullscreen capture");
    }

    @Test public void expandPhotoVideoDualCaptureAndReturnToList() throws Exception {
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        Context context = instrumentation.getTargetContext();
        String sourceName = "CaptureFixture_" + UUID.randomUUID().toString().substring(0, 6);
        MultiDeviceIntegrationTest.Fixture fixture = new MultiDeviceIntegrationTest.Fixture(sourceName, Color.RED, Color.GREEN);
        fixture.jpeg[0] = splitJpeg(Color.RED, Color.BLUE);
        fixture.jpeg[1] = splitJpeg(Color.GREEN, Color.YELLOW);
        SharedPreferences pairing = context.getSharedPreferences("dualview_pairing", Context.MODE_PRIVATE);
        SharedPreferences viewer = context.getSharedPreferences("dualview_viewer", Context.MODE_PRIVATE);
        Set<String> originalFeeds = ViewerCatalog.selected(context);
        pairing.edit().putString("peer_" + fixture.id, Base64.encodeToString(fixture.key, Base64.NO_WRAP)).commit();
        ActivityScenario<MultiViewerActivity> list = null; ExpandedViewerActivity expanded = null;
        Instrumentation.ActivityMonitor monitor = instrumentation.addMonitor(ExpandedViewerActivity.class.getName(), null, false);
        try {
            fixture.start(); fixture.advertise(context);
            ViewerCatalog.remember(context, fixture.id, sourceName, "127.0.0.1", fixture.port());
            ViewerCatalog.select(context, new HashSet<>(Collections.singletonList(ViewerCatalog.feed(fixture.id, 0))));
            list = ActivityScenario.launch(MultiViewerActivity.class); ActivityScenario<MultiViewerActivity> screen = list;
            await(() -> fixture.connections.get() >= 1 && fixture.sent.get() > 3);
            screen.onActivity(activity -> {
                ImageView rear = findPreview(activity.findViewById(android.R.id.content), "Rear"); assertNotNull(rear); assertEquals(-1f, rear.getScaleX(), 0f);
                View card = (View) rear.getParent();
                Button mirror = findButton(card, ""); assertNotNull(mirror); mirror.performClick();
                assertEquals(1f, rear.getScaleX(), 0f);
                card.performClick();
            });
            Activity opened = instrumentation.waitForMonitorWithTimeout(monitor, 6000); assertTrue(opened instanceof ExpandedViewerActivity);
            expanded = (ExpandedViewerActivity) opened; ExpandedViewerActivity full = expanded;
            await(() -> enabled(full, "Take photo"));
            instrumentation.runOnMainSync(() -> assertEquals(1f, findPreview(full.findViewById(android.R.id.content), "Rear").getScaleX(), 0f));
            clickMirror(full, "Rear", false); clickMirror(full, "Rear", true);

            click(full, "Take photo");
            await(() -> full.lastSavedUri != null && "image/jpeg".equals(context.getContentResolver().getType(full.lastSavedUri)));
            Uri singlePhoto = full.lastSavedUri;
            assertPhoto(context, singlePhoto, false); assertLocation(context, singlePhoto, "Pictures/Camping Security Cameras/");

            click(full, "Record video"); Thread.sleep(1600); click(full, "Stop recording");
            await(() -> full.lastSavedUri != null && !full.lastSavedUri.equals(singlePhoto) && "video/mp4".equals(context.getContentResolver().getType(full.lastSavedUri)));
            Uri singleVideo = full.lastSavedUri; assertVideo(context, singleVideo, false); assertLocation(context, singleVideo, "Movies/Camping Security Cameras/");

            click(full, "Both views"); await(() -> fixture.mode.get() == 2 && enabled(full, "Take photo"));
            clickMirror(full, "Front", false);
            instrumentation.runOnMainSync(() -> {
                assertEquals(1f, findPreview(full.findViewById(android.R.id.content), "Rear").getScaleX(), 0f);
                assertEquals(-1f, findPreview(full.findViewById(android.R.id.content), "Front").getScaleX(), 0f);
                ImageView rear = findPreview(full.findViewById(android.R.id.content), "Rear");
                ImageView front = findPreview(full.findViewById(android.R.id.content), "Front");
                int[] rearPosition = new int[2], frontPosition = new int[2];
                rear.getLocationOnScreen(rearPosition); front.getLocationOnScreen(frontPosition);
                assertEquals("Expanded cameras must have equal width", rear.getWidth(), front.getWidth());
                assertTrue("Front must be below rear in expanded view", frontPosition[1] >= rearPosition[1] + rear.getHeight());
            });
            click(full, "Take photo");
            await(() -> full.lastSavedUri != null && !full.lastSavedUri.equals(singleVideo) && "image/jpeg".equals(context.getContentResolver().getType(full.lastSavedUri)));
            Uri dualPhoto = full.lastSavedUri; assertPhoto(context, dualPhoto, true);

            click(full, "Record video"); Thread.sleep(1400); click(full, "Grid");
            await(() -> full.lastSavedUri != null && !full.lastSavedUri.equals(dualPhoto) && "video/mp4".equals(context.getContentResolver().getType(full.lastSavedUri)));
            assertVideo(context, full.lastSavedUri, true);
            await(() -> {
                AtomicBoolean returned = new AtomicBoolean(); screen.onActivity(activity -> returned.set(findTitle(activity.findViewById(android.R.id.content), sourceName) != null)); return returned.get();
            });
            assertTrue("Returning to the list must reconnect the selected source", fixture.connections.get() >= 2);
            screen.onActivity(activity -> {
                View content = activity.findViewById(android.R.id.content);
                assertEquals(1f, findPreview(content, "Rear").getScaleX(), 0f);
                assertNull("Fullscreen Both must not add an unselected grid camera", findPreview(content, "Front"));
                assertTrue(MirrorOptions.get(viewer, fixture.id, 1));
            });
        } finally {
            if (expanded != null) { ExpandedViewerActivity full = expanded; instrumentation.runOnMainSync(full::finish); }
            if (list != null) list.close(); instrumentation.removeMonitor(monitor); fixture.close();
            ViewerCatalog.select(context, originalFeeds);
            pairing.edit().remove("peer_" + fixture.id).commit();
            Set<String> ids = new HashSet<>(viewer.getStringSet("devices", Collections.emptySet())); ids.remove(fixture.id);
            SharedPreferences.Editor cleanup = viewer.edit().putStringSet("devices", ids);
            for (String suffix : new String[] {".name", ".ip", ".port", ".mode", ".primary", ".mirror0", ".mirror1"}) cleanup.remove(fixture.id + suffix);
            cleanup.commit(); removeFixtureMedia(context, sourceName);
        }
    }

    private static byte[] splitJpeg(int left, int right) {
        Bitmap image = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888); Canvas canvas = new Canvas(image);
        canvas.drawColor(left); Paint paint = new Paint(); paint.setColor(right); canvas.drawRect(32, 0, 64, 48, paint);
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream(); image.compress(Bitmap.CompressFormat.JPEG, 95, bytes); image.recycle(); return bytes.toByteArray();
    }
    private void clickMirror(Activity activity, String facing, boolean enabled) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            ImageView preview = findPreview(activity.findViewById(android.R.id.content), facing); assertNotNull(preview);
            Button button = findButton((View) preview.getParent(), enabled ? "Mirror: On" : "Mirror: Off"); assertNotNull(button); button.performClick();
            assertEquals(enabled ? 1f : -1f, preview.getScaleX(), 0f);
        });
    }
    private static ImageView findPreview(View root, String facing) {
        if (root instanceof ImageView && root.getContentDescription() != null && root.getContentDescription().toString().contains(facing)) return (ImageView) root;
        if (root instanceof ViewGroup) for (int index = 0; index < ((ViewGroup) root).getChildCount(); index++) {
            ImageView found = findPreview(((ViewGroup) root).getChildAt(index), facing); if (found != null) return found;
        }
        return null;
    }

    private boolean enabled(Activity activity, String label) {
        AtomicBoolean enabled = new AtomicBoolean(); InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            Button button = findButton(activity.findViewById(android.R.id.content), label); enabled.set(button != null && button.isEnabled());
        }); return enabled.get();
    }
    private void click(Activity activity, String label) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            Button button = findButton(activity.findViewById(android.R.id.content), label); assertNotNull("Missing " + label, button); assertTrue("Disabled " + label, button.isEnabled()); button.performClick();
        });
    }
    private static Button findButton(View root, String text) {
        if (root instanceof Button && ((Button) root).getText().toString().equals(text)) return (Button) root;
        if (root instanceof ViewGroup) for (int index = 0; index < ((ViewGroup) root).getChildCount(); index++) { Button found = findButton(((ViewGroup) root).getChildAt(index), text); if (found != null) return found; }
        return null;
    }
    private static TextView findTitle(View root, String name) {
        if (root instanceof TextView && ((TextView) root).getText().toString().startsWith(name + " ·")) return (TextView) root;
        if (root instanceof ViewGroup) for (int index = 0; index < ((ViewGroup) root).getChildCount(); index++) { TextView found = findTitle(((ViewGroup) root).getChildAt(index), name); if (found != null) return found; }
        return null;
    }
    private static void assertPhoto(Context context, Uri uri, boolean dual) throws Exception {
        Bitmap photo;
        try (java.io.InputStream in = context.getContentResolver().openInputStream(uri)) { photo = BitmapFactory.decodeStream(in); }
        assertNotNull(photo); assertEquals(64, photo.getWidth()); assertEquals(dual ? 96 : 48, photo.getHeight());
        int left = photo.getPixel(16, 24); assertTrue(Color.red(left) > 200 && Color.green(left) < 40);
        int blue = photo.getPixel(48, 24); assertTrue(Color.blue(blue) > 200 && Color.red(blue) < 40);
        if (dual) {
            int yellow = photo.getPixel(16, 72); assertTrue(Color.green(yellow) > 200 && Color.red(yellow) > 200);
            int green = photo.getPixel(48, 72); assertTrue(Color.green(green) > 200 && Color.red(green) < 40);
        }
        photo.recycle();
    }
    private static void assertVideo(Context context, Uri uri, boolean dual) throws Exception {
        MediaMetadataRetriever metadata = new MediaMetadataRetriever();
        try {
            metadata.setDataSource(context, uri);
            assertTrue(Long.parseLong(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)) >= 500);
            assertTrue(Integer.parseInt(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)) >= 64);
            Bitmap frame = metadata.getFrameAtTime(200000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC); assertNotNull("MP4 must be decodable", frame);
            int left = frame.getPixel(frame.getWidth() / 4, frame.getHeight() / (dual ? 4 : 2));
            assertTrue("Recorded rear frame must retain red pixels", Color.red(left) > 160 && Color.green(left) < 80);
            if (dual) {
                assertTrue("Dual video must be vertically stacked", frame.getHeight() > frame.getWidth());
                int yellow = frame.getPixel(frame.getWidth() / 4, frame.getHeight() * 3 / 4);
                assertTrue("Mirrored front must retain yellow on its left", Color.green(yellow) > 160 && Color.red(yellow) > 160);
                int right = frame.getPixel(frame.getWidth() * 3 / 4, frame.getHeight() * 3 / 4);
                assertTrue("Recorded front frame must retain green pixels", Color.green(right) > 160 && Color.red(right) < 80);
            }
            frame.recycle();
            assertNotEquals("yes", metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO));
        } finally { metadata.release(); }
    }
    private static void assertLocation(Context context, Uri uri, String path) {
        try (Cursor row = context.getContentResolver().query(uri, new String[] {MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.IS_PENDING}, null, null, null)) {
            assertNotNull(row); assertTrue(row.moveToFirst()); assertEquals(path, row.getString(0)); assertEquals(0, row.getInt(1));
        }
    }
    private static void removeFixtureMedia(Context context, String sourceName) {
        for (Uri collection : new Uri[] {MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)}) {
            List<Uri> remove = new ArrayList<>();
            try (Cursor rows = context.getContentResolver().query(collection, new String[] {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.OWNER_PACKAGE_NAME},
                    MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ?", new String[] {GalleryStore.prefix(sourceName) + "%"}, null)) {
                if (rows != null) while (rows.moveToNext()) if (rows.getString(1).startsWith(GalleryStore.prefix(sourceName)) && context.getPackageName().equals(rows.getString(2))) remove.add(ContentUris.withAppendedId(collection, rows.getLong(0)));
            }
            for (Uri uri : remove) GalleryStore.remove(context, uri);
        }
    }
}
