package com.dualview.camera;

import android.content.Context;
import android.os.Build;
import android.provider.Settings;

final class DeviceIdentity {
    static String name(Context context) {
        String custom = context.getSharedPreferences("dualview_pairing", Context.MODE_PRIVATE).getString("displayName", "");
        if (!custom.trim().isEmpty()) return custom;
        try {
            String system = Settings.Global.getString(context.getContentResolver(), "device_name");
            if (system != null && !system.trim().isEmpty()) return system;
        } catch (RuntimeException ignored) { }
        return Build.MODEL;
    }
}
