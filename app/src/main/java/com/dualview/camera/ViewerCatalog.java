package com.dualview.camera;

import android.app.*;
import android.content.*;
import android.text.InputFilter;
import android.widget.EditText;
import java.util.*;

/** Saved remote camera choices and per-feed position names for this display. */
final class ViewerCatalog {
    static SharedPreferences prefs(Context context) { return context.getSharedPreferences("dualview_viewer", Context.MODE_PRIVATE); }
    static String ownId(Context context) {
        SharedPreferences prefs = context.getSharedPreferences("dualview_pairing", Context.MODE_PRIVATE);
        String id = prefs.getString("deviceId", null);
        if (id == null) { id = UUID.randomUUID().toString(); prefs.edit().putString("deviceId", id).commit(); }
        return id;
    }
    static String feed(String id, int camera) { return id + "#" + camera; }
    static String device(String feed) { int split = feed.lastIndexOf('#'); return split < 0 ? "" : feed.substring(0, split); }
    static int camera(String feed) { return feed.endsWith("#1") ? 1 : 0; }
    static boolean valid(String feed) { return feed != null && feed.matches("[a-zA-Z0-9-]{1,64}#[01]"); }
    static Set<String> selected(Context context) {
        SharedPreferences prefs = prefs(context); String own = ownId(context);
        if (!prefs.getBoolean("selectionInitialized", false)) {
            Set<String> migration = new HashSet<>();
            for (String id : prefs.getStringSet("devices", Collections.emptySet())) {
                if (id.equals(own) || !id.matches("[a-zA-Z0-9-]{1,64}")) continue;
                int mode = prefs.getInt(id + ".mode", 0);
                migration.add(feed(id, mode == 1 ? 1 : 0)); if (mode == 2) migration.add(feed(id, 1));
            }
            select(context, migration);
        }
        Set<String> result = new HashSet<>();
        for (String feed : prefs.getStringSet("dashboardFeeds", Collections.emptySet()))
            if (valid(feed) && !device(feed).equals(own)) result.add(feed);
        return result;
    }
    static void select(Context context, Set<String> feeds) {
        Set<String> valid = new HashSet<>(); String own = ownId(context);
        for (String feed : feeds) if (valid(feed) && !device(feed).equals(own)) valid.add(feed);
        prefs(context).edit().putBoolean("selectionInitialized", true).putStringSet("dashboardFeeds", valid).commit();
    }
    static void remember(Context context, String id, String name, String ip, int port) {
        if (id.equals(ownId(context))) return;
        SharedPreferences prefs = prefs(context); Set<String> ids = new HashSet<>(prefs.getStringSet("devices", Collections.emptySet())); ids.add(id);
        prefs.edit().putStringSet("devices", ids).putString(id + ".name", name).putString(id + ".ip", ip).putInt(id + ".port", port).apply();
    }
    static String deviceName(Context context, String id) { return prefs(context).getString(id + ".name", "Camera device"); }
    static String facing(int camera) { return camera == 0 ? "Rear" : "Front"; }
    static String label(Context context, String feed) {
        String custom = prefs(context).getString(feed + ".label", "").trim();
        return custom.isEmpty() ? deviceName(context, device(feed)) + " · " + facing(camera(feed)) : custom;
    }
    static void rename(Activity activity, String feed, Runnable changed) {
        EditText input = new EditText(activity); input.setSingleLine(true); input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(60)});
        input.setHint("Tent entrance, North, Car side…"); input.setText(prefs(activity).getString(feed + ".label", ""));
        new AlertDialog.Builder(activity).setTitle("Name this camera")
            .setMessage(deviceName(activity, device(feed)) + " · " + facing(camera(feed)) + "\nThis name is saved on this display phone.")
            .setView(input).setNegativeButton("Cancel", null).setNeutralButton("Reset name", (d, w) -> {
                prefs(activity).edit().remove(feed + ".label").apply(); changed.run();
            }).setPositiveButton("Save", (d, w) -> {
                prefs(activity).edit().putString(feed + ".label", input.getText().toString().trim()).apply(); changed.run();
            }).show();
    }
}
