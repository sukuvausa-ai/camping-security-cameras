package com.dualview.camera;

import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** A single selected device fills the viewer, with local Gallery capture controls. */
public class ExpandedViewerActivity extends ComponentActivity implements NetworkCameraLink.Listener {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService photos = Executors.newSingleThreadExecutor();
    private final AtomicBoolean[] decoding = {new AtomicBoolean(), new AtomicBoolean()};
    private final Bitmap[] latest = new Bitmap[2];
    private final long[] lastFrame = new long[2];
    private final ImageView[] previews = new ImageView[2];
    private final FrameLayout[] panels = new FrameLayout[2];
    private final TextView[] labels = new TextView[2];
    private final Button[] mirrors = new Button[2];
    private final boolean[] mirrored = new boolean[2];
    private String id, name, sourceName, ip;
    private int port, mode, primary;
    private volatile boolean active;
    private volatile int selected;
    private NetworkCameraLink connection;
    private LinearLayout images;
    private TextView heading, status, saved, capability;
    private Boolean bothSupported;
    private Button switchCamera, both, photo, record;
    private SharedPreferences prefs;
    private ViewerVideoRecorder recorder;
    private boolean recording, saving;
    private long recordingStarted, lastOffered;
    volatile Uri lastSavedUri;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        id = getIntent().getStringExtra("id"); name = getIntent().getStringExtra("name"); ip = getIntent().getStringExtra("ip");
        if (id == null || ip == null) { finish(); return; }
        if (name == null) name = "Camera device";
        sourceName = name;
        port = getIntent().getIntExtra("port", NetworkCameraLink.PORT);
        prefs = getSharedPreferences("dualview_viewer", MODE_PRIVATE);
        mode = prefs.getInt(id + ".mode", getIntent().getIntExtra("mode", 0)); if (mode < 0 || mode > 2) mode = 0;
        if (getIntent().hasExtra("camera")) mode = getIntent().getIntExtra("camera", 0) == 1 ? 1 : 0;
        primary = prefs.getInt(id + ".primary", getIntent().getIntExtra("primary", 0)); if (primary != 1) primary = 0; selected = mode;
        LinearLayout root = Ui.root(this);
        WindowInsetsControllerCompat insets = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        insets.hide(WindowInsetsCompat.Type.systemBars()); insets.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        Button back = Ui.button(this, "Grid", false); back.setOnClickListener(v -> finish());
        top.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 92), Ui.dp(this, 48)));
        heading = Ui.text(this, name, 20, 0xFFFFFFFF); heading.setPadding(Ui.dp(this, 12), 0, 0, 0);
        top.addView(heading, new LinearLayout.LayoutParams(0, -2, 1)); root.addView(top);
        status = Ui.text(this, "Connecting…", 13, Ui.ACCENT); status.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8)); root.addView(status);
        capability = Ui.text(this, "Front and rear cannot run together on this phone. Use Switch camera.", 12, Ui.MUTED);
        capability.setPadding(0, 0, 0, Ui.dp(this, 8)); capability.setVisibility(View.GONE); root.addView(capability);
        images = new LinearLayout(this); images.setOrientation(LinearLayout.VERTICAL);
        for (int camera = 0; camera < 2; camera++) {
            panels[camera] = new FrameLayout(this); panels[camera].setBackgroundColor(0xFF000000);
            mirrored[camera] = MirrorOptions.get(prefs, id, camera);
            previews[camera] = new ImageView(this); previews[camera].setScaleType(ImageView.ScaleType.FIT_CENTER); previews[camera].setScaleX(mirrored[camera] ? -1f : 1f);
            panels[camera].addView(previews[camera], new FrameLayout.LayoutParams(-1, -1));
            labels[camera] = Ui.text(this, name + " · " + (camera == 0 ? "Rear" : "Front"), 12, 0xFFFFFFFF);
            labels[camera].setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
            labels[camera].setBackground(Ui.rounded(this, 0xB310130F, 8));
            FrameLayout.LayoutParams labelParams = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP); panels[camera].addView(labels[camera], labelParams);
            previews[camera].setContentDescription((camera == 0 ? "Rear" : "Front") + " expanded live preview");
            final int facing = camera;
            mirrors[camera] = Ui.button(this, "", false); mirrors[camera].setTextSize(12);
            mirrors[camera].setOnClickListener(v -> {
                mirrored[facing] = !mirrored[facing]; MirrorOptions.set(prefs, id, facing, mirrored[facing]); applyMirror(facing);
            });
            FrameLayout.LayoutParams mirrorParams = new FrameLayout.LayoutParams(Ui.dp(this, 100), Ui.dp(this, 48), Gravity.BOTTOM | Gravity.START);
            mirrorParams.setMargins(Ui.dp(this, 8), 0, Ui.dp(this, 8), Ui.dp(this, 8)); panels[camera].addView(mirrors[camera], mirrorParams); applyMirror(camera);
        }
        root.addView(images, new LinearLayout.LayoutParams(-1, 0, 1));
        saved = Ui.text(this, "Captures save on this viewing phone.", 12, Ui.MUTED); saved.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8)); root.addView(saved);
        saved.setOnClickListener(v -> {
            if (lastSavedUri == null) return;
            String type = getContentResolver().getType(lastSavedUri);
            try { startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(lastSavedUri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); }
            catch (ActivityNotFoundException error) { Toast.makeText(this, "Saved in your Gallery's Camping Security Cameras folder", Toast.LENGTH_SHORT).show(); }
        });
        LinearLayout selectors = new LinearLayout(this);
        switchCamera = Ui.button(this, "Switch camera", false); switchCamera.setOnClickListener(v -> { primary = primary == 0 ? 1 : 0; setMode(primary); });
        both = Ui.button(this, "Both views", false); both.setOnClickListener(v -> setMode(mode == 2 ? primary : 2));
        selectors.addView(switchCamera, new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1));
        LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1); right.setMarginStart(Ui.dp(this, 8)); selectors.addView(both, right); root.addView(selectors);
        LinearLayout capture = new LinearLayout(this);
        photo = Ui.button(this, "Take photo", true); photo.setOnClickListener(v -> takePhoto());
        record = Ui.button(this, "Record video", false); record.setOnClickListener(v -> { if (recording) stopRecording(); else startRecording(); });
        capture.addView(photo, new LinearLayout.LayoutParams(0, Ui.dp(this, 56), 1));
        LinearLayout.LayoutParams recordParams = new LinearLayout.LayoutParams(0, Ui.dp(this, 56), 1); recordParams.setMarginStart(Ui.dp(this, 8)); capture.addView(record, recordParams);
        LinearLayout.LayoutParams captureParams = new LinearLayout.LayoutParams(-1, -2); captureParams.topMargin = Ui.dp(this, 8); root.addView(capture, captureParams);
        updateLabels(); arrange(); setContentView(root);
    }

    @Override protected void onStart() {
        super.onStart(); if (id == null) return; active = true;
        stopService(new Intent(this, CameraSharingService.class));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        connection = new NetworkCameraLink(this, false, this); connection.startReceivingPeer(id, ip, port, mode); handler.post(tick);
    }
    private void arrange() {
        images.removeAllViews();
        if (mode == 2) for (int camera = 0; camera < 2; camera++) images.addView(panels[camera], new LinearLayout.LayoutParams(-1, 0, 1));
        else images.addView(panels[mode], new LinearLayout.LayoutParams(-1, -1));
        both.setText(mode == 2 ? "Single view" : "Both views"); updateControls();
    }
    private void applyMirror(int camera) {
        previews[camera].setScaleX(mirrored[camera] ? -1f : 1f);
        mirrors[camera].setText(mirrored[camera] ? "Mirror: On" : "Mirror: Off");
        Ui.updateIcon(mirrors[camera]);
        mirrors[camera].setContentDescription("Mirror " + (camera == 0 ? "rear" : "front") + " camera " + (mirrored[camera] ? "on" : "off"));
    }
    private void setMode(int value) {
        if (recording || saving) return;
        mode = value; selected = value; clearFrames(); updateLabels(); saveSelection(); arrange(); connection.selectCamera(value);
    }
    private void saveSelection() {
        prefs.edit().putInt(id + ".mode", mode).putInt(id + ".primary", primary).putString(id + ".name", sourceName).putString(id + ".ip", ip).putInt(id + ".port", port).apply();
    }
    private void updateLabels() {
        name = mode == 2 ? sourceName + " · Both cameras" : ViewerCatalog.label(this, ViewerCatalog.feed(id, mode));
        heading.setText(name);
        for (int camera = 0; camera < 2; camera++) labels[camera].setText(ViewerCatalog.label(this, ViewerCatalog.feed(id, camera)) + "\n" + sourceName + " · " + ViewerCatalog.facing(camera));
    }
    private boolean fresh() {
        long now = SystemClock.elapsedRealtime();
        return connection != null && connection.isConnected() && (mode == 2
            ? latest[0] != null && latest[1] != null && now - lastFrame[0] < 2500 && now - lastFrame[1] < 2500
            : latest[mode] != null && now - lastFrame[mode] < 2500);
    }
    private void updateControls() {
        if (record == null) return;
        boolean live = fresh(); photo.setEnabled(live); record.setEnabled(recording || (!saving && live));
        record.setText(recording ? "Stop recording" : saving ? "Saving…" : "Record video");
        Ui.updateIcon(record);
        switchCamera.setEnabled(connection != null && connection.isConnected() && !recording && !saving);
        both.setEnabled(switchCamera.isEnabled() && !Boolean.FALSE.equals(bothSupported));
        both.setText(Boolean.FALSE.equals(bothSupported) ? "Both unavailable" : mode == StreamControl.BOTH ? "Single view" : "Both views");
        Ui.updateIcon(both);
        capability.setVisibility(Boolean.FALSE.equals(bothSupported) ? View.VISIBLE : View.GONE);
        if (recording) {
            long seconds = (SystemClock.elapsedRealtime() - recordingStarted) / 1000;
            status.setText(String.format(Locale.US, "● REC  %02d:%02d  ·  %s", seconds / 60, seconds % 60, StreamControl.label(mode)));
            status.setTextColor(0xFFFF7575);
        } else if (live) { status.setText("● LIVE · " + StreamControl.label(mode)); status.setTextColor(Ui.ACCENT); }
    }
    private void takePhoto() {
        if (!fresh()) return;
        Bitmap snapshot = CaptureFrames.compose(mode, latest[0], latest[1], mirrored[0], mirrored[1]); saved.setText("Saving photo…");
        photos.execute(() -> {
            try {
                Uri uri = GalleryStore.photo(getApplicationContext(), name, snapshot);
                handler.post(() -> { lastSavedUri = uri; saved.setText("Photo saved on this phone · Tap to open"); });
            } catch (Exception error) { handler.post(() -> saved.setText("Could not save photo. Check free storage and try again.")); }
            finally { snapshot.recycle(); }
        });
    }
    private void startRecording() {
        if (!fresh() || saving || recording) return;
        Bitmap initial = CaptureFrames.compose(mode, latest[0], latest[1], mirrored[0], mirrored[1]);
        recording = true; recordingStarted = SystemClock.elapsedRealtime(); lastOffered = recordingStarted;
        saved.setText("Recording video on this phone · No audio");
        recorder = new ViewerVideoRecorder(this, name, initial.getWidth(), initial.getHeight(), new ViewerVideoRecorder.Listener() {
            @Override public void onSaved(Uri uri) { handler.post(() -> {
                lastSavedUri = uri; recording = false; saving = false; recorder = null;
                saved.setText("Video saved on this phone · Tap to open"); updateControls();
                if (!active) Toast.makeText(getApplicationContext(), "Video saved in Gallery / Camping Security Cameras", Toast.LENGTH_SHORT).show();
            }); }
            @Override public void onError(String message) { handler.post(() -> {
                recording = false; saving = false; recorder = null; saved.setText("Could not save video: " + message); updateControls();
            }); }
        });
        recorder.offer(initial); updateControls();
    }
    private void stopRecording() {
        if (recorder == null || !recording) return;
        recording = false; saving = true; saved.setText("Saving video…"); recorder.stop(); updateControls();
    }
    private void clearFrames() {
        for (int camera = 0; camera < 2; camera++) { latest[camera] = null; lastFrame[camera] = 0; previews[camera].setImageDrawable(null); }
    }
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!active) return;
            if (!fresh()) {
                if (recording) stopRecording();
                long now = SystemClock.elapsedRealtime();
                for (int camera = 0; camera < 2; camera++) if (now - lastFrame[camera] >= 2500) { latest[camera] = null; previews[camera].setImageDrawable(null); }
            }
            updateControls(); handler.postDelayed(this, 500);
        }
    };
    @Override public void onStatus(String message, boolean connected) {
        handler.post(() -> { if (!active) return; if (!connected) { stopRecording(); clearFrames(); } status.setText(message); updateControls(); });
    }
    @Override public void onIdentity(String sourceId, String sourceName) {
        handler.post(() -> {
            if (!active) return; this.sourceName = sourceName; ViewerCatalog.remember(this, id, sourceName, ip, port); updateLabels(); saveSelection();
        });
    }
    @Override public void onSelectionChanged(int value, String message) {
        handler.post(() -> { if (!active) return; if (mode != value) { stopRecording(); mode = value; selected = value; clearFrames(); updateLabels(); saveSelection(); arrange(); } updateControls(); });
    }
    @Override public void onCapabilities(boolean supported) {
        handler.post(() -> { if (active) { bothSupported = supported; updateControls(); } });
    }
    @Override public void onFrame(FrameProtocol.Frame frame) {
        int camera = frame.camera;
        if (!active || (selected != 2 && selected != camera) || !decoding[camera].compareAndSet(false, true)) return;
        try {
            BitmapFactory.Options dimensions = new BitmapFactory.Options(); dimensions.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(frame.jpeg, 0, frame.jpeg.length, dimensions);
            if (dimensions.outWidth < 1 || dimensions.outHeight < 1 || dimensions.outWidth > 2048 || dimensions.outHeight > 2048) { decoding[camera].set(false); return; }
            Bitmap image = BitmapFactory.decodeByteArray(frame.jpeg, 0, frame.jpeg.length);
            if (image == null) { decoding[camera].set(false); return; }
            if (frame.rotation != 0) {
                Matrix matrix = new Matrix(); matrix.postRotate(frame.rotation);
                Bitmap rotated = Bitmap.createBitmap(image, 0, 0, image.getWidth(), image.getHeight(), matrix, true);
                if (rotated != image) image.recycle(); image = rotated;
            }
            Bitmap display = image;
            handler.post(() -> {
                try {
                    if (!active || (selected != 2 && selected != camera)) return;
                    latest[camera] = display; lastFrame[camera] = SystemClock.elapsedRealtime(); previews[camera].setImageBitmap(display);
                    if (recording && recorder != null && fresh() && SystemClock.elapsedRealtime() - lastOffered >= 100) {
                        lastOffered = SystemClock.elapsedRealtime(); recorder.offer(CaptureFrames.compose(mode, latest[0], latest[1], mirrored[0], mirrored[1]));
                    }
                    updateControls();
                } finally { decoding[camera].set(false); }
            });
        } catch (RuntimeException error) { decoding[camera].set(false); }
    }
    @Override protected void onStop() {
        active = false; handler.removeCallbacks(tick); stopRecording();
        if (connection != null) { connection.close(); connection = null; } clearFrames();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); super.onStop();
    }
    @Override protected void onDestroy() { photos.shutdown(); super.onDestroy(); }
}
