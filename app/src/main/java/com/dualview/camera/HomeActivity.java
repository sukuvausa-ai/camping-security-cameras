package com.dualview.camera;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputFilter;
import android.view.Gravity;
import android.widget.*;
import androidx.activity.ComponentActivity;

/** The same installed APK can be a viewer or a camera source on any phone. */
public class HomeActivity extends ComponentActivity {
    private TextView deviceName;
    static void chooseMode(Activity activity) {
        activity.startActivity(new Intent(activity, HomeActivity.class).putExtra("choose", true).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
        activity.finish();
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (!getIntent().getBooleanExtra("choose", false)) {
            String role = getSharedPreferences("dualview_pairing", MODE_PRIVATE).getString("appRole", "");
            if (role.equals("viewer") || role.equals("camera")) { openRole(role, false); return; }
        }
        LinearLayout root = Ui.root(this);
        root.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this); logo.setImageResource(R.drawable.ic_camping); logo.setContentDescription(getString(R.string.app_name) + " logo");
        root.addView(logo, new LinearLayout.LayoutParams(Ui.dp(this, 80), Ui.dp(this, 80)));
        root.addView(Ui.text(this, getString(R.string.app_name), 30, 0xFFFFFFFF));
        TextView subtitle = Ui.text(this, "Place cameras around camp. Watch from one phone.", 16, Ui.MUTED);
        subtitle.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 32)); root.addView(subtitle);
        deviceName = Ui.text(this, DeviceIdentity.name(this), 18, Ui.ACCENT);
        root.addView(deviceName);
        Button rename = Ui.button(this, "Edit device name", false);
        rename.setOnClickListener(v -> {
            EditText input = new EditText(this); input.setSingleLine(true); input.setText(DeviceIdentity.name(this));
            input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(40)});
            new AlertDialog.Builder(this).setTitle("Device name shown on previews").setView(input)
                .setNegativeButton("Cancel", null).setPositiveButton("Save", (d, w) -> {
                    String name = input.getText().toString().trim();
                    getSharedPreferences("dualview_pairing", MODE_PRIVATE).edit().putString("displayName", name).apply();
                    stopService(new Intent(this, CameraSharingService.class));
                    deviceName.setText(DeviceIdentity.name(this));
                }).show();
        });
        LinearLayout.LayoutParams renameParams = new LinearLayout.LayoutParams(-1, Ui.dp(this, 48));
        renameParams.setMargins(0, Ui.dp(this, 12), 0, Ui.dp(this, 24)); root.addView(rename, renameParams);
        Button viewer = Ui.button(this, "Viewer — watch camera devices", true);
        viewer.setOnClickListener(v -> openRole("viewer", true));
        root.addView(viewer, new LinearLayout.LayoutParams(-1, Ui.dp(this, 64)));
        Button camera = Ui.button(this, "Camera — share this device", false);
        camera.setOnClickListener(v -> openRole("camera", true));
        LinearLayout.LayoutParams cameraParams = new LinearLayout.LayoutParams(-1, Ui.dp(this, 64));
        cameraParams.topMargin = Ui.dp(this, 12); root.addView(camera, cameraParams);
        TextView hint = Ui.text(this, "Turn on a mobile hotspot and connect every camera phone to it, or use the same Wi-Fi. Choose Viewer on your display phone. Pair each camera once; it reconnects automatically. Name cameras by position, such as Tent, Entrance or Car.", 14, Ui.MUTED);
        hint.setPadding(0, Ui.dp(this, 24), 0, 0); root.addView(hint);
        TextView credit = Ui.text(this, "Developed by " + getString(R.string.developer_name), 12, Ui.MUTED);
        credit.setPadding(0, Ui.dp(this, 16), 0, 0); root.addView(credit);
        Button info = Ui.button(this, "Info · Developer contact", false); info.setOnClickListener(v -> AppInfo.show(this));
        LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(-1, Ui.dp(this, 48)); infoParams.topMargin = Ui.dp(this, 12); root.addView(info, infoParams);
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true); scroll.addView(root); setContentView(scroll);
    }
    private void openRole(String role, boolean selected) {
        getSharedPreferences("dualview_pairing", MODE_PRIVATE).edit().putString("appRole", role).apply();
        if (role.equals("viewer")) {
            CameraSharingService.setSharingWanted(this, false);
            stopService(new Intent(this, CameraSharingService.class));
        } else {
            if (selected) CameraSharingService.setSharingWanted(this, true);
        }
        startActivity(new Intent(this, role.equals("viewer") ? MultiViewerActivity.class : ScreenOffActivity.class).putExtra("autostart", selected));
        finish();
    }
}
