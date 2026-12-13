package com.dualview.camera;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.os.SystemClock;
import android.os.Bundle;
import android.util.Base64;
import android.view.*;
import android.view.inspector.WindowInspector;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.*;
import java.util.concurrent.atomic.*;
import static org.junit.Assert.*;

/** Synthetic cameras verify real discovery, independent feed selection and capture navigation. */
@RunWith(AndroidJUnit4.class)
public class DashboardSelectionIntegrationTest {
    interface Check { boolean ok() throws Exception; }
    private void await(Check check) throws Exception {
        long end = System.currentTimeMillis() + 18000;
        while (System.currentTimeMillis() < end) { if (check.ok()) return; Thread.sleep(100); }
        fail("Timed out waiting for selected camera dashboard");
    }
    @Test public void selectBothFeedsRenameScrollAndExcludeOtherCameras() throws Exception {
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation(); Context context = instrumentation.getTargetContext();
        Set<String> original = ViewerCatalog.selected(context);
        int originalRows = ViewerCatalog.prefs(context).getInt("visibleRows", 0), originalColumns = ViewerCatalog.prefs(context).getInt("visibleColumns", 0);
        SharedPreferences pairing = context.getSharedPreferences("dualview_pairing", Context.MODE_PRIVATE);
        boolean wanted = CameraSharingService.sharingWanted(context);
        MultiDeviceIntegrationTest.Fixture a = new MultiDeviceIntegrationTest.Fixture("Selection A", Color.RED, Color.GREEN);
        MultiDeviceIntegrationTest.Fixture b = new MultiDeviceIntegrationTest.Fixture("Selection B", Color.BLUE, Color.YELLOW);
        MultiDeviceIntegrationTest.Fixture c = new MultiDeviceIntegrationTest.Fixture("Selection C", Color.MAGENTA, Color.CYAN);
        ActivityScenario<MultiViewerActivity> screen = null; CameraSelectionActivity picker = null; ExpandedViewerActivity expanded = null;
        Instrumentation.ActivityMonitor pickMonitor = instrumentation.addMonitor(CameraSelectionActivity.class.getName(), null, false);
        Instrumentation.ActivityMonitor fullMonitor = instrumentation.addMonitor(ExpandedViewerActivity.class.getName(), null, false);
        try {
            for (MultiDeviceIntegrationTest.Fixture fixture : new MultiDeviceIntegrationTest.Fixture[] {a, b, c}) {
                pairing.edit().putString("peer_" + fixture.id, Base64.encodeToString(fixture.key, Base64.NO_WRAP)).commit();
                fixture.start(); fixture.advertise(context);
                ViewerCatalog.remember(context, fixture.id, fixture.name, "127.0.0.1", fixture.port());
            }
            ViewerCatalog.select(context, Collections.emptySet());
            ViewerCatalog.prefs(context).edit().putInt("visibleRows", 0).putInt("visibleColumns", 0).commit();
            screen = ActivityScenario.launch(MultiViewerActivity.class); ActivityScenario<MultiViewerActivity> dashboard = screen;
            dashboard.onActivity(activity -> { assertEquals(0, previewCount(activity.findViewById(android.R.id.content))); button(activity.findViewById(android.R.id.content), "Connect / Select cameras").performClick(); });
            Activity opened = instrumentation.waitForMonitorWithTimeout(pickMonitor, 6000); assertTrue(opened instanceof CameraSelectionActivity); picker = (CameraSelectionActivity) opened;
            await(() -> a.connections.get() == 1 && b.connections.get() == 1 && c.connections.get() == 1);
            CameraSelectionActivity selection = picker;
            instrumentation.runOnMainSync(() -> {
                ViewGroup first = row(selection, a.name), second = row(selection, b.name);
                check(first, "Rear").setChecked(true); check(first, "Front").setChecked(true); check(second, "Rear").setChecked(true);
                button((View) check(first, "Rear").getParent(), "Rename").performClick();
            });
            instrumentation.runOnMainSync(() -> {
                View dialog = dialogWithInput(); assertNotNull("Rename must open an editable dialog", dialog);
                edit(dialog).setText("North entrance"); button(dialog, "Save").performClick();
                buttonPrefix(selection.findViewById(android.R.id.content), "Show selected cameras").performClick();
            });
            picker = null;
            assertEquals("Done must save the three checked feeds", 3, ViewerCatalog.selected(context).size());
            try {
                await(() -> dashboard.getState() == Lifecycle.State.RESUMED && matches(dashboard, a.name, "Rear", Color.RED) && matches(dashboard, a.name, "Front", Color.GREEN) && matches(dashboard, b.name, "Rear", Color.BLUE));
            } catch (AssertionError error) {
                throw new AssertionError("Dashboard state=" + dashboard.getState() + " connections=" + a.connections.get() + "," + b.connections.get() + "," + c.connections.get() + " modes=" + a.mode.get() + "," + b.mode.get(), error);
            }
            assertEquals("Only a single connection serves both feeds from A", 2, a.connections.get()); assertEquals(2, b.connections.get()); assertEquals(1, c.connections.get());
            assertFalse("Viewer must not run its own camera service", CameraSharingService.running);
            dashboard.onActivity(activity -> { assertEquals(3, previewCount(activity.findViewById(android.R.id.content))); assertNotNull(text(activity.findViewById(android.R.id.content), "North entrance")); });
            int connectionsA = a.connections.get(), connectionsB = b.connections.get();
            setSeek(dashboard, "Camera columns", 3); await(() -> columns(dashboard) == 3);
            dashboard.onActivity(activity -> assertEquals("One actual row is needed for three columns", 0, seek(activity.findViewById(android.R.id.content), "Rows on screen").getMax()));
            setSeek(dashboard, "Camera columns", 1); setSeek(dashboard, "Rows on screen", 1);
            assertEquals(1, columns(dashboard));
            await(() -> {
                AtomicBoolean scrolls = new AtomicBoolean();
                dashboard.onActivity(activity -> scrolls.set(((ScrollView) grid(activity.findViewById(android.R.id.content)).getParent()).canScrollVertically(1)));
                return scrolls.get();
            });
            assertEquals("Dragging the grid controls must preserve source sessions", connectionsA, a.connections.get()); assertEquals(connectionsB, b.connections.get());
            dashboard.recreate(); await(() -> matches(dashboard, a.name, "Front", Color.GREEN)); assertEquals(1, columns(dashboard));
            dashboard.onActivity(activity -> activity.getOnBackPressedDispatcher().onBackPressed());
            instrumentation.runOnMainSync(() -> {
                View dialog = dialogWithText("Exit app?"); assertNotNull("Main-menu Back must ask before exiting", dialog); button(dialog, "Keep watching").performClick();
            });
            dashboard.onActivity(activity -> ((View) preview(activity.findViewById(android.R.id.content), a.name, "Front").getParent()).performClick());
            opened = instrumentation.waitForMonitorWithTimeout(fullMonitor, 6000); assertTrue(opened instanceof ExpandedViewerActivity); expanded = (ExpandedViewerActivity) opened;
            ExpandedViewerActivity front = expanded;
            await(() -> a.mode.get() == 1 && photoReady(front));
            instrumentation.runOnMainSync(front::finish); expanded = null;
            await(() -> dashboard.getState() == Lifecycle.State.RESUMED && a.mode.get() == 2 && matches(dashboard, a.name, "Front", Color.GREEN));
            instrumentation.addMonitor(fullMonitor);
            dashboard.onActivity(activity -> ((View) preview(activity.findViewById(android.R.id.content), a.name, "Rear").getParent()).performClick());
            opened = instrumentation.waitForMonitorWithTimeout(fullMonitor, 6000); assertTrue(opened instanceof ExpandedViewerActivity); expanded = (ExpandedViewerActivity) opened; ExpandedViewerActivity rear = expanded;
            await(() -> a.mode.get() == 0 && photoReady(rear));
            instrumentation.runOnMainSync(() -> { assertNotNull(text(rear.findViewById(android.R.id.content), "North entrance")); rear.finish(); }); expanded = null;
            await(() -> dashboard.getState() == Lifecycle.State.RESUMED && matches(dashboard, a.name, "Front", Color.GREEN));
            instrumentation.addMonitor(pickMonitor);
            dashboard.onActivity(activity -> button(activity.findViewById(android.R.id.content), "Connect / Select cameras").performClick());
            picker = (CameraSelectionActivity) instrumentation.waitForMonitorWithTimeout(pickMonitor, 6000); CameraSelectionActivity fewer = picker;
            await(() -> { AtomicBoolean found = new AtomicBoolean(); instrumentation.runOnMainSync(() -> found.set(textPrefix(fewer.findViewById(android.R.id.content), a.name + "  ·") != null)); return found.get(); });
            instrumentation.runOnMainSync(() -> {
                assertTrue(check(row(fewer, a.name), "Rear").isChecked()); assertTrue(check(row(fewer, a.name), "Front").isChecked());
                check(row(fewer, a.name), "Front").setChecked(false); buttonPrefix(fewer.findViewById(android.R.id.content), "Show selected cameras").performClick();
            }); picker = null;
            await(() -> dashboard.getState() == Lifecycle.State.RESUMED && a.mode.get() == 0 && matches(dashboard, a.name, "Rear", Color.RED));
            dashboard.onActivity(activity -> { assertEquals(2, previewCount(activity.findViewById(android.R.id.content))); assertNull(preview(activity.findViewById(android.R.id.content), a.name, "Front")); });
            int unselectedConnections = c.connections.get(), beforeRefresh = a.connections.get();
            pullToRefresh(dashboard);
            await(() -> a.connections.get() > beforeRefresh && matches(dashboard, b.name, "Rear", Color.BLUE));
            assertEquals("Unselected cameras must not reconnect into the grid", unselectedConnections, c.connections.get());
            dashboard.onActivity(activity -> activity.getOnBackPressedDispatcher().onBackPressed());
            instrumentation.runOnMainSync(() -> button(dialogWithText("Exit app?"), "Exit").performClick());
            await(() -> dashboard.getState() == Lifecycle.State.DESTROYED);
        } finally {
            if (expanded != null) { ExpandedViewerActivity activity = expanded; instrumentation.runOnMainSync(activity::finish); }
            if (picker != null) { CameraSelectionActivity activity = picker; instrumentation.runOnMainSync(activity::finish); }
            if (screen != null) screen.close(); instrumentation.removeMonitor(pickMonitor); instrumentation.removeMonitor(fullMonitor);
            for (MultiDeviceIntegrationTest.Fixture fixture : new MultiDeviceIntegrationTest.Fixture[] {a, b, c}) {
                fixture.close(); pairing.edit().remove("peer_" + fixture.id).commit();
                SharedPreferences prefs = ViewerCatalog.prefs(context); Set<String> ids = new HashSet<>(prefs.getStringSet("devices", Collections.emptySet())); ids.remove(fixture.id);
                SharedPreferences.Editor cleanup = prefs.edit().putStringSet("devices", ids);
                for (String suffix : new String[] {".name", ".ip", ".port", ".mode", ".primary", ".mirror0", ".mirror1", "#0.label", "#1.label"}) cleanup.remove(fixture.id + suffix); cleanup.commit();
            }
            ViewerCatalog.select(context, original); ViewerCatalog.prefs(context).edit().putInt("visibleRows", originalRows).putInt("visibleColumns", originalColumns).commit(); CameraSharingService.setSharingWanted(context, wanted);
        }
    }
    private boolean matches(ActivityScenario<MultiViewerActivity> screen, String device, String facing, int expected) {
        if (screen.getState() != Lifecycle.State.RESUMED) return false; AtomicBoolean result = new AtomicBoolean();
        screen.onActivity(activity -> {
            ImageView view = preview(activity.findViewById(android.R.id.content), device, facing);
            if (view != null) {
                View tile = (View) view.getParent(); GridLayout grid = (GridLayout) tile.getParent();
                ((ScrollView) grid.getParent()).scrollTo(0, tile.getTop());
            }
            if (view != null && view.getDrawable() instanceof BitmapDrawable) {
                Bitmap bitmap = ((BitmapDrawable) view.getDrawable()).getBitmap(); int color = bitmap.getPixel(0, 0);
                result.set(Math.abs(Color.red(color) - Color.red(expected)) < 30 && Math.abs(Color.green(color) - Color.green(expected)) < 30 && Math.abs(Color.blue(color) - Color.blue(expected)) < 30);
            }
        }); return result.get();
    }
    private int columns(ActivityScenario<MultiViewerActivity> screen) { AtomicInteger value = new AtomicInteger(); screen.onActivity(activity -> value.set(grid(activity.findViewById(android.R.id.content)).getColumnCount())); return value.get(); }
    private boolean photoReady(Activity activity) { AtomicBoolean ready = new AtomicBoolean(); InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> { Button button = button(activity.findViewById(android.R.id.content), "Take photo"); ready.set(button != null && button.isEnabled()); }); return ready.get(); }
    private ViewGroup row(Activity activity, String device) { TextView title = textPrefix(activity.findViewById(android.R.id.content), device + "  ·"); assertNotNull(title); return (ViewGroup) title.getParent(); }
    private CheckBox check(View view, String value) { if (view instanceof CheckBox && ((CheckBox) view).getText().toString().equals(value)) return (CheckBox) view; if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) { CheckBox found = check(((ViewGroup) view).getChildAt(i), value); if (found != null) return found; } return null; }
    private Button button(View view, String value) { return buttonPrefix(view, value, true); }
    private Button buttonPrefix(View view, String value) { return buttonPrefix(view, value, false); }
    private Button buttonPrefix(View view, String value, boolean exact) { if (view instanceof Button && (exact ? ((Button) view).getText().toString().equals(value) : ((Button) view).getText().toString().startsWith(value))) return (Button) view; if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) { Button found = buttonPrefix(((ViewGroup) view).getChildAt(i), value, exact); if (found != null) return found; } return null; }
    private TextView text(View view, String value) { if (view instanceof TextView && ((TextView) view).getText().toString().equals(value)) return (TextView) view; if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) { TextView found = text(((ViewGroup) view).getChildAt(i), value); if (found != null) return found; } return null; }
    private TextView textPrefix(View view, String value) { if (view instanceof TextView && ((TextView) view).getText().toString().startsWith(value)) return (TextView) view; if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) { TextView found = textPrefix(((ViewGroup) view).getChildAt(i), value); if (found != null) return found; } return null; }
    private ImageView preview(View view, String device, String facing) { if (view instanceof ImageView && view.getContentDescription() != null && (device + " · " + facing + " live preview").contentEquals(view.getContentDescription())) return (ImageView) view; if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) { ImageView found = preview(((ViewGroup) view).getChildAt(i), device, facing); if (found != null) return found; } return null; }
    private int previewCount(View view) { int count = view instanceof ImageView && view.getContentDescription() != null && view.getContentDescription().toString().endsWith(" live preview") ? 1 : 0; if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) count += previewCount(((ViewGroup) view).getChildAt(i)); return count; }
    private GridLayout grid(View view) { if (view instanceof GridLayout) return (GridLayout) view; if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) { GridLayout found = grid(((ViewGroup) view).getChildAt(i)); if (found != null) return found; } return null; }
    private EditText edit(View view) { if (view instanceof EditText) return (EditText) view; if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) { EditText found = edit(((ViewGroup) view).getChildAt(i)); if (found != null) return found; } return null; }
    private View dialogWithInput() { for (View view : WindowInspector.getGlobalWindowViews()) if (edit(view) != null) return view; return null; }
    private View dialogWithText(String value) { for (View view : WindowInspector.getGlobalWindowViews()) if (text(view, value) != null) return view; return null; }
    private SeekBar seek(View view, String description) { if (view instanceof SeekBar && description.contentEquals(view.getContentDescription())) return (SeekBar) view; if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) { SeekBar found = seek(((ViewGroup) view).getChildAt(i), description); if (found != null) return found; } return null; }
    private void setSeek(ActivityScenario<MultiViewerActivity> screen, String description, int value) {
        screen.onActivity(activity -> {
            SeekBar bar = seek(activity.findViewById(android.R.id.content), description); assertNotNull(bar);
            if (bar.getProgress() == value - 1) return;
            Bundle action = new Bundle(); action.putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, value - 1);
            assertTrue("Seek control must accept the user's value", bar.performAccessibilityAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId(), action));
        });
    }
    private void pullToRefresh(ActivityScenario<MultiViewerActivity> screen) throws Exception {
        int[] point = new int[2]; screen.onActivity(activity -> {
            GridLayout grid = grid(activity.findViewById(android.R.id.content)); ScrollView scroll = (ScrollView) grid.getParent(); scroll.scrollTo(0, 0);
            int[] location = new int[2]; scroll.getLocationOnScreen(location); point[0] = location[0] + scroll.getWidth() / 2; point[1] = location[1] + 20;
        });
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation(); long down = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, point[0], point[1], 0); instrumentation.sendPointerSync(event); event.recycle();
        for (int i = 1; i <= 12; i++) { Thread.sleep(25); event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, point[0], point[1] + i * 40, 0); instrumentation.sendPointerSync(event); event.recycle(); }
        event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, point[0], point[1] + 480, 0); instrumentation.sendPointerSync(event); event.recycle();
    }
}
