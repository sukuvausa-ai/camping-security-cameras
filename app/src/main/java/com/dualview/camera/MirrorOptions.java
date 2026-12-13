package com.dualview.camera;

import android.content.SharedPreferences;

final class MirrorOptions {
    static boolean get(SharedPreferences prefs, String id, int camera) {
        return prefs.getBoolean(id + ".mirror" + camera, camera == 0);
    }
    static void set(SharedPreferences prefs, String id, int camera, boolean enabled) {
        prefs.edit().putBoolean(id + ".mirror" + camera, enabled).apply();
    }
}
