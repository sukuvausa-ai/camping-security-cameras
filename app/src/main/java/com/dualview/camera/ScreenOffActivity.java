package com.dualview.camera;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.*;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;

/** Visible start/stop controls; ongoing camera status stays in the system notification. */
public class ScreenOffActivity extends ComponentActivity {
    private TextView status;
    private Button startStop;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean autoStart;
    private final ActivityResultLauncher<String> camera = registerForActivityResult(new ActivityResultContracts.RequestPermission(),
        granted -> { if (granted) startSharing(); else status.setText("Allow Camera access to start sharing."); });
    private final ActivityResultLauncher<String> notifications = registerForActivityResult(new ActivityResultContracts.RequestPermission(),
        granted -> { if (granted) startSharing(); else status.setText("Allow notifications to keep sharing visible and stoppable while the screen is off."); });

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        autoStart = getIntent().getBooleanExtra("autostart", false) && state == null;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(48, 96, 48, 96);
        root.setBackgroundColor(0xFF10130F);
        TextView title = new TextView(this);
        title.setText("Camera mode");
        title.setTextSize(27);
        title.setTextColor(0xFFB8F36E);
        root.addView(title);
        TextView explanation = new TextView(this);
        explanation.setText(DeviceIdentity.name(this) + "\n\nStart sharing, then lock this phone or use another app. Your viewer chooses the rear camera, front camera, or both.\n\nSharing resumes when you reopen this screen unless you tap Stop sharing.\n\nAndroid shows Camera sharing active with a Stop sharing button. Camera privacy indicators remain enabled.");
        explanation.setTextSize(16);
        explanation.setTextColor(0xFFFFFFFF);
        explanation.setPadding(0, 32, 0, 32);
        root.addView(explanation);
        status = new TextView(this);
        status.setTextSize(15);
        status.setTextColor(0xFFCCD4C7);
        root.addView(status);
        startStop = Ui.button(this, "Start sharing", true);
        startStop.setAllCaps(false);
        startStop.setOnClickListener(v -> {
            if (CameraSharingService.running) {
                CameraSharingService.setSharingWanted(this, false);
                stopService(new Intent(this, CameraSharingService.class));
                CameraSharingService.message = "Sharing stopped. Tap Start sharing to resume.";
            } else startSharing();
        });
        root.addView(startStop, new LinearLayout.LayoutParams(-1, -2));
        Button home = Ui.button(this, "Continue in background", false);
        home.setAllCaps(false);
        home.setText("Continue in background");
        home.setOnClickListener(v -> moveTaskToBack(true));
        root.addView(home, new LinearLayout.LayoutParams(-1, -2));
        Button twoViews = Ui.button(this, "Change mode", false);
        twoViews.setText("Change mode");
        twoViews.setAllCaps(false);
        twoViews.setOnClickListener(v -> {
            CameraSharingService.setSharingWanted(this, false);
            stopService(new Intent(this, CameraSharingService.class));
            HomeActivity.chooseMode(this);
        });
        root.addView(twoViews, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
    }

    @Override protected void onResume() {
        super.onResume();
        handler.post(update);
        // Android may restore this existing activity instead of relaunching HomeActivity.
        // Resume the user's enabled sharing only while this screen is visible.
        boolean permissionsReady = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED && CameraSharingService.notificationsAllowed(this);
        boolean shouldStart = autoStart || (CameraSharingService.sharingWanted(this) && permissionsReady);
        autoStart = false;
        if (shouldStart && !CameraSharingService.running) startSharing();
    }
    private void startSharing() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            camera.launch(Manifest.permission.CAMERA);
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            if (getPreferences(MODE_PRIVATE).getBoolean("notificationAsked", false)
                    && !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
                startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
            } else {
                getPreferences(MODE_PRIVATE).edit().putBoolean("notificationAsked", true).apply();
                notifications.launch(Manifest.permission.POST_NOTIFICATIONS);
            }
            return;
        }
        if (!CameraSharingService.notificationsAllowed(this)) {
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
            return;
        }
        getSharedPreferences("dualview_pairing", MODE_PRIVATE).edit().putBoolean("backgroundSharing", true).putString("role", "sender").apply();
        try {
            ContextCompat.startForegroundService(this, new Intent(this, CameraSharingService.class));
        } catch (RuntimeException e) { status.setText("Could not start sharing. Keep this screen open and try again."); }
    }
    private final Runnable update = new Runnable() {
        @Override public void run() {
            status.setText(CameraSharingService.message);
            startStop.setText(CameraSharingService.running ? "Stop sharing" : "Start sharing");
            Ui.updateIcon(startStop);
            handler.postDelayed(this, 1000);
        }
    };
    @Override protected void onPause() { handler.removeCallbacks(update); super.onPause(); }
}
