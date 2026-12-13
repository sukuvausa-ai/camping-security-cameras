package com.dualview.camera;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.os.Bundle;
import android.util.Base64;
import android.view.*;
import android.view.inspector.WindowInspector;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

/** Opt-in real UI screenshots. All frames come from supplied demo images, never cameras. */
@RunWith(AndroidJUnit4.class)
public class PromotionScreenshotTest {
    interface Check { boolean ok() throws Exception; }
    private void await(Check check) throws Exception {
        long end = System.currentTimeMillis() + 15000;
        while (System.currentTimeMillis() < end) { if (check.ok()) return; Thread.sleep(100); }
        fail("Demo views did not become ready");
    }
    @Test public void captureDocumentedSimulatedCampsiteScreens() throws Exception {
        Bundle args = InstrumentationRegistry.getArguments(); assumeTrue("true".equals(args.getString("promo")));
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation(); Context context = instrumentation.getTargetContext();
        SharedPreferences viewer = ViewerCatalog.prefs(context), pairing = context.getSharedPreferences("dualview_pairing", Context.MODE_PRIVATE);
        Map<String, ?> original = new HashMap<>(viewer.getAll());
        MultiDeviceIntegrationTest.Fixture tents = new MultiDeviceIntegrationTest.Fixture("Demo - Tent camera", Color.DKGRAY, Color.GRAY);
        MultiDeviceIntegrationTest.Fixture entrance = new MultiDeviceIntegrationTest.Fixture("Demo - Entrance camera", Color.DKGRAY, Color.GRAY);
        ActivityScenario<MultiViewerActivity> screen = null; ExpandedViewerActivity expanded = null;
        Instrumentation.ActivityMonitor monitor = instrumentation.addMonitor(ExpandedViewerActivity.class.getName(), null, false);
        File output = new File(context.getExternalFilesDir(null), "promo-screenshots"); assertTrue(output.isDirectory() || output.mkdirs());
        try {
            String directory = args.getString("sceneDir", new File(context.getExternalFilesDir(null), "promo-scenes").getAbsolutePath());
            byte[] tentImage = jpeg(new File(directory, "campsite-tents.png"));
            byte[] entranceImage = jpeg(new File(directory, "campsite-entrance.png"));
            tents.jpeg[0] = tentImage; tents.jpeg[1] = entranceImage;
            entrance.jpeg[0] = entranceImage; entrance.jpeg[1] = tentImage;
            viewer.edit().clear().putBoolean("selectionInitialized", true).putInt("visibleRows", 2).putInt("visibleColumns", 2).commit();
            for (MultiDeviceIntegrationTest.Fixture source : new MultiDeviceIntegrationTest.Fixture[] {tents, entrance}) {
                pairing.edit().putString("peer_" + source.id, Base64.encodeToString(source.key, Base64.NO_WRAP)).commit();
                source.start(); ViewerCatalog.remember(context, source.id, source.name, "127.0.0.1", source.port());
                MirrorOptions.set(viewer, source.id, 0, false); MirrorOptions.set(viewer, source.id, 1, false);
            }
            viewer.edit().putString(ViewerCatalog.feed(tents.id, 0) + ".label", "Tent area")
                .putString(ViewerCatalog.feed(tents.id, 1) + ".label", "North trail")
                .putString(ViewerCatalog.feed(entrance.id, 0) + ".label", "Camp entrance")
                .putString(ViewerCatalog.feed(entrance.id, 1) + ".label", "Camp clearing").commit();
            ViewerCatalog.select(context, new HashSet<>(Arrays.asList(ViewerCatalog.feed(tents.id, 0), ViewerCatalog.feed(tents.id, 1), ViewerCatalog.feed(entrance.id, 0), ViewerCatalog.feed(entrance.id, 1))));
            screen = ActivityScenario.launch(MultiViewerActivity.class); ActivityScenario<MultiViewerActivity> dashboard = screen;
            await(() -> {
                AtomicBoolean ready = new AtomicBoolean(); dashboard.onActivity(activity -> ready.set(previews(activity.findViewById(android.R.id.content)) == 4 && hasText(activity.findViewById(android.R.id.content), "4 live / 4 cameras"))); return ready.get();
            });
            assertFalse("Screenshot viewer must not use a real local camera", CameraSharingService.running);
            screenshot(instrumentation, new File(output, "dashboard-campsite-demo.png"));
            dashboard.onActivity(activity -> {
                ImageView image = preview(activity.findViewById(android.R.id.content), entrance.name + " · Rear live preview");
                assertNotNull(image); ((View) image.getParent()).performClick();
            });
            Activity opened = instrumentation.waitForMonitorWithTimeout(monitor, 6000); assertTrue(opened instanceof ExpandedViewerActivity); expanded = (ExpandedViewerActivity) opened;
            ExpandedViewerActivity full = expanded;
            await(() -> { AtomicBoolean ready = new AtomicBoolean(); instrumentation.runOnMainSync(() -> { Button photo = button(full.findViewById(android.R.id.content), "Take photo"); ready.set(photo != null && photo.isEnabled()); }); return ready.get(); });
            screenshot(instrumentation, new File(output, "fullscreen-campsite-demo.png"));
            instrumentation.runOnMainSync(full::finish); expanded = null;
            await(() -> { AtomicBoolean ready = new AtomicBoolean(); dashboard.onActivity(activity -> ready.set(previews(activity.findViewById(android.R.id.content)) == 4 && hasText(activity.findViewById(android.R.id.content), "4 live / 4 cameras"))); return ready.get(); });
            dashboard.onActivity(activity -> button(activity.findViewById(android.R.id.content), "Info").performClick());
            screenshot(instrumentation, new File(output, "developer-info.png"));
            instrumentation.runOnMainSync(() -> { for (View view : WindowInspector.getGlobalWindowViews()) { Button close = button(view, "Close"); if (close != null) { close.performClick(); break; } } });
        } finally {
            if (expanded != null) { ExpandedViewerActivity activity = expanded; instrumentation.runOnMainSync(activity::finish); }
            if (screen != null) screen.close(); instrumentation.removeMonitor(monitor); tents.close(); entrance.close();
            pairing.edit().remove("peer_" + tents.id).remove("peer_" + entrance.id).commit(); restore(viewer, original);
        }
    }
    private static byte[] jpeg(File source) throws IOException {
        Bitmap image = BitmapFactory.decodeFile(source.getAbsolutePath()); if (image == null) throw new IOException("Supply the demo scene files first");
        Bitmap sized = Bitmap.createScaledBitmap(image, 640, 480, true); ByteArrayOutputStream bytes = new ByteArrayOutputStream(); sized.compress(Bitmap.CompressFormat.JPEG, 85, bytes);
        if (sized != image) sized.recycle(); image.recycle(); return bytes.toByteArray();
    }
    private static void screenshot(Instrumentation instrumentation, File file) throws Exception {
        Thread.sleep(350); Bitmap image = instrumentation.getUiAutomation().takeScreenshot(); assertNotNull(image);
        try (FileOutputStream output = new FileOutputStream(file)) { assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, output)); } finally { image.recycle(); }
    }
    private static void restore(SharedPreferences prefs, Map<String, ?> original) {
        SharedPreferences.Editor editor = prefs.edit().clear();
        for (Map.Entry<String, ?> item : original.entrySet()) {
            Object value = item.getValue(); String key = item.getKey();
            if (value instanceof String) editor.putString(key, (String) value);
            else if (value instanceof Boolean) editor.putBoolean(key, (Boolean) value);
            else if (value instanceof Integer) editor.putInt(key, (Integer) value);
            else if (value instanceof Long) editor.putLong(key, (Long) value);
            else if (value instanceof Float) editor.putFloat(key, (Float) value);
            else if (value instanceof Set) editor.putStringSet(key, new HashSet<>((Set<String>) value));
        }
        editor.commit();
    }
    private boolean hasText(View view, String text) { if (view instanceof TextView && ((TextView) view).getText().toString().contains(text)) return true; if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) if (hasText(((ViewGroup) view).getChildAt(i), text)) return true; return false; }
    private int previews(View view) {
        int count = view instanceof ImageView && view.getContentDescription() != null && view.getContentDescription().toString().endsWith(" live preview") && ((ImageView) view).getDrawable() instanceof BitmapDrawable ? 1 : 0;
        if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) count += previews(((ViewGroup) view).getChildAt(i)); return count;
    }
    private ImageView preview(View view, String description) { if (view instanceof ImageView && view.getContentDescription() != null && description.contentEquals(view.getContentDescription())) return (ImageView) view; if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) { ImageView found = preview(((ViewGroup) view).getChildAt(i), description); if (found != null) return found; } return null; }
    private Button button(View view, String label) { if (view instanceof Button && ((Button) view).getText().toString().equalsIgnoreCase(label)) return (Button) view; if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) { Button found = button(((ViewGroup) view).getChildAt(i), label); if (found != null) return found; } return null; }
}
