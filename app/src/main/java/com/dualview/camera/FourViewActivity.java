package com.dualview.camera;

import android.Manifest;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.util.Log;
import android.util.Size;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.camera.core.*;
import androidx.camera.core.Camera;
import androidx.camera.core.resolutionselector.ResolutionSelector;
import androidx.camera.core.resolutionselector.ResolutionStrategy;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import com.google.common.util.concurrent.ListenableFuture;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** One viewer combines its two cameras with two authenticated, encrypted LAN feeds. */
public class FourViewActivity extends ComponentActivity implements NetworkCameraLink.Listener {
    private static final int ACCENT = 0xFFB8F36E;
    private boolean sender;
    private volatile boolean foreground;
    private int cameraGeneration;
    private ProcessCameraProvider provider;
    private volatile NetworkCameraLink link;
    private final PreviewView[] local = new PreviewView[2];
    private final ImageView[] remote = new ImageView[2];
    private final TextView[] states = new TextView[4];
    private final boolean[] streaming = new boolean[2];
    private final boolean[] mirrored = new boolean[4];
    private final long[] lastRemote = new long[2];
    private final long[] lastEncoded = new long[2];
    private final long[] encodedCount = new long[2];
    private final AtomicBoolean[] displaying = { new AtomicBoolean(), new AtomicBoolean() };
    private final List<UseCase> useCases = new ArrayList<>();
    private List<Camera> cameras = Collections.emptyList();
    private final ExecutorService analyzer = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView status, detail;
    private String connectionStatus = "";
    private Button connect;
    private EditText pairingAddress;
    private int linkGeneration;
    private final ActivityResultLauncher<String> permission = registerForActivityResult(
        new ActivityResultContracts.RequestPermission(), granted -> {
            if (granted) startCameras();
            else detail.setText("Camera access is needed for this phone's two views. Enable it in app settings.");
        });

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        sender = getIntent().getBooleanExtra("sender", false);
        getSharedPreferences("dualview_pairing", MODE_PRIVATE).edit().putString("role", sender ? "sender" : "viewer").apply();
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        buildUi();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF10130F);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left + dp(12), bars.top + dp(6), bars.right + dp(12), bars.bottom + dp(6));
            return insets;
        });
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(sender ? "Share 2 cameras" : "Four views", 23, Color.WHITE);
        title.setTypeface(null, Typeface.BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(52), 1));
        status = text("STARTING", 12, ACCENT);
        header.addView(status);
        root.addView(header);

        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        for (int rowIndex = 0; rowIndex < (sender ? 1 : 2); rowIndex++) {
            LinearLayout row = new LinearLayout(this);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, 0, 1);
            if (rowIndex == 0 && !sender) rowParams.bottomMargin = dp(6);
            for (int col = 0; col < 2; col++) {
                int index = rowIndex * 2 + col;
                View image;
                if (index < 2) {
                    local[index] = new PreviewView(this);
                    local[index].setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
                    local[index].setScaleType(PreviewView.ScaleType.FILL_CENTER);
                    final int camera = index;
                    local[index].getPreviewStreamState().observe(this, value -> {
                        streaming[camera] = value == PreviewView.StreamState.STREAMING;
                        Log.i("DualViewFour", "Local camera " + camera + ": " + value);
                        updateStates();
                    });
                    image = local[index];
                } else {
                    remote[col] = new ImageView(this);
                    remote[col].setScaleType(ImageView.ScaleType.CENTER_CROP);
                    image = remote[col];
                }
                String source = index < 2 ? "THIS PHONE" : "OTHER PHONE";
                String facing = col == 0 ? "REAR" : "FRONT";
                image.setContentDescription(source + " " + facing + " live camera");
                mirrored[index] = getPreferences(MODE_PRIVATE).getBoolean("mirror" + index, col == 0);
                FrameLayout panel = new FrameLayout(this);
                panel.setBackground(background(0xFF20261C));
                panel.setClipToOutline(true);
                panel.addView(image, new FrameLayout.LayoutParams(-1, -1));
                TextView label = text(source + "\n" + facing, 10, Color.WHITE);
                label.setTypeface(null, Typeface.BOLD);
                label.setPadding(dp(8), dp(6), dp(8), dp(6));
                label.setBackground(background(0xBB10130F));
                FrameLayout.LayoutParams labelParams = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
                labelParams.setMargins(dp(8), dp(8), dp(8), 0);
                panel.addView(label, labelParams);
                states[index] = text("WAITING", 10, ACCENT);
                states[index].setPadding(dp(6), dp(5), dp(6), dp(5));
                states[index].setBackground(background(0xCC10130F));
                FrameLayout.LayoutParams stateParams = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
                stateParams.setMargins(0, 0, dp(8), dp(8));
                panel.addView(states[index], stateParams);
                Button flip = button("Flip ↔");
                flip.setTextSize(11);
                flip.setContentDescription("Flip " + source + " " + facing + " horizontally");
                final int mirrorIndex = index;
                applyMirror(index, image);
                flip.setOnClickListener(v -> {
                    mirrored[mirrorIndex] = !mirrored[mirrorIndex];
                    getPreferences(MODE_PRIVATE).edit().putBoolean("mirror" + mirrorIndex, mirrored[mirrorIndex]).apply();
                    applyMirror(mirrorIndex, image);
                });
                FrameLayout.LayoutParams flipParams = new FrameLayout.LayoutParams(dp(64), dp(48), Gravity.BOTTOM | Gravity.START);
                flipParams.setMargins(dp(8), 0, 0, dp(8));
                panel.addView(flip, flipParams);
                LinearLayout.LayoutParams cell = new LinearLayout.LayoutParams(0, -1, 1);
                if (col == 0) cell.setMarginEnd(dp(6));
                row.addView(panel, cell);
            }
            grid.addView(row, rowParams);
        }
        root.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        detail = text(sender ? "Starting automatic Wi-Fi sharing…" : "Finding your sharing phone on Wi-Fi…", 12, 0xFFCCD4C7);
        detail.setGravity(Gravity.CENTER);
        detail.setPadding(0, dp(8), 0, dp(8));
        root.addView(detail, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout buttons = new LinearLayout(this);
        Button back = button("Two views");
        back.setOnClickListener(v -> {
            getSharedPreferences("dualview_pairing", MODE_PRIVATE).edit().remove("role").apply();
            finish();
        });
        buttons.addView(back, new LinearLayout.LayoutParams(0, dp(48), 1));
        connect = button(sender ? "Restart sharing" : "Pair phone");
        connect.setOnClickListener(v -> { if (sender) restartLink(); else showConnectDialog(); });
        LinearLayout.LayoutParams connectParams = new LinearLayout.LayoutParams(0, dp(48), 1);
        connectParams.setMarginStart(dp(8));
        buttons.addView(connect, connectParams);
        if (sender) {
            Button screenOff = button("Screen off");
            screenOff.setOnClickListener(v -> {
                startActivity(new Intent(this, ScreenOffActivity.class).putExtra("autostart", true));
                finish();
            });
            LinearLayout.LayoutParams screenOffParams = new LinearLayout.LayoutParams(0, dp(48), 1);
            screenOffParams.setMarginStart(dp(8));
            buttons.addView(screenOff, screenOffParams);
        }
        root.addView(buttons);
        setContentView(root);
    }

    private void applyMirror(int index, View image) {
        // Local front PreviewView is mirrored already; remote raw frames are unmirrored.
        boolean defaultMirror = index == 1;
        image.setScaleX(mirrored[index] == defaultMirror ? 1f : -1f);
    }

    private void showConnectDialog() {
        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(dp(24), dp(8), dp(24), 0);
        EditText address = new EditText(this);
        pairingAddress = address;
        address.setHint("S23 address, e.g. 192.168.1.102");
        address.setContentDescription("Sharing phone Wi-Fi address");
        address.setInputType(InputType.TYPE_CLASS_PHONE);
        String foundIp = link == null ? "" : link.getPeerIp();
        address.setText(foundIp.isEmpty() ? getPreferences(MODE_PRIVATE).getString("peerAddress", "") : foundIp);
        fields.addView(address);
        EditText code = new EditText(this);
        code.setHint("6-digit code shown on S23");
        code.setContentDescription("Six digit pairing code");
        code.setInputType(InputType.TYPE_CLASS_NUMBER);
        fields.addView(code);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Pair once, then connect automatically")
            .setMessage("The sharing phone is found automatically. Enter its six-digit code once; future connections are automatic.")
            .setView(fields).setNegativeButton("Cancel", null).setPositiveButton("Connect", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String ip = address.getText().toString().trim();
            String pin = code.getText().toString().trim();
            if (!NetworkCameraLink.validAddress(ip)) { address.setError("Enter the address shown on the other phone"); return; }
            if (!pin.matches("[0-9]{6}")) { code.setError("Enter all six digits"); return; }
            getPreferences(MODE_PRIVATE).edit().putString("peerAddress", ip).apply();
            clearRemote();
            if (link != null) link.connect(ip, pin);
            dialog.dismiss();
        }));
        dialog.setOnDismissListener(ignored -> pairingAddress = null);
        dialog.show();
    }

    @Override protected void onStart() {
        super.onStart();
        foreground = true;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        restartLink();
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCameras();
        else permission.launch(Manifest.permission.CAMERA);
        handler.post(tick);
    }

    private void restartLink() {
        int token = ++linkGeneration;
        if (link != null) link.close();
        clearRemote();
        NetworkCameraLink replacement = new NetworkCameraLink(this, sender, new NetworkCameraLink.Listener() {
            @Override public void onFrame(FrameProtocol.Frame frame) {
                if (token == linkGeneration) FourViewActivity.this.onFrame(frame);
            }
            @Override public void onStatus(String text, boolean connected) {
                handler.post(() -> { if (token == linkGeneration) FourViewActivity.this.onStatus(text, connected); });
            }
            @Override public void onPeerFound(String ip, String name, boolean paired) {
                handler.post(() -> { if (token == linkGeneration) FourViewActivity.this.onPeerFound(ip, name, paired); });
            }
        });
        link = replacement;
        if (sender) replacement.startSharing();
        else replacement.startReceiving();
    }

    private void startCameras() {
        int token = ++cameraGeneration;
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            if (!foreground || token != cameraGeneration) return;
            try {
                provider = future.get();
                CameraInfo back = null, front = null;
                for (List<CameraInfo> pair : provider.getAvailableConcurrentCameraInfos()) {
                    CameraInfo b = null, f = null;
                    for (CameraInfo info : pair) {
                        if (info.getLensFacing() == CameraSelector.LENS_FACING_BACK) b = info;
                        if (info.getLensFacing() == CameraSelector.LENS_FACING_FRONT) f = info;
                    }
                    if (b != null && f != null) { back = b; front = f; break; }
                }
                if (back == null || front == null) throw new IllegalStateException("Simultaneous front/rear capture is unsupported");
                provider.unbindAll();
                useCases.clear();
                UseCaseGroup rearGroup = group(0);
                UseCaseGroup frontGroup = group(1);
                ConcurrentCamera session = provider.bindToLifecycle(Arrays.asList(
                    new ConcurrentCamera.SingleCameraConfig(back.getCameraSelector(), rearGroup, this),
                    new ConcurrentCamera.SingleCameraConfig(front.getCameraSelector(), frontGroup, this)));
                cameras = session.getCameras();
                for (Camera camera : cameras) camera.getCameraInfo().getCameraState().observe(this, value -> {
                    if (foreground && value.getError() != null) {
                        Log.e("DualViewFour", "Camera state: " + value.getError());
                        detail.setText("Camera unavailable. Close other camera apps, then reopen this mode.");
                    }
                });
                Log.i("DualViewFour", "Concurrent cameras bound, sender=" + sender);
            } catch (Exception e) {
                Log.e("DualViewFour", "Camera setup", e);
                detail.setText("Could not start this phone's two cameras: " + e.getMessage());
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private UseCaseGroup group(int camera) {
        int rotation = getWindowManager().getDefaultDisplay().getRotation();
        Preview preview = new Preview.Builder().setTargetRotation(rotation)
            .setResolutionSelector(resolution(1280, 720)).build();
        preview.setSurfaceProvider(local[camera].getSurfaceProvider());
        useCases.add(preview);
        UseCaseGroup.Builder group = new UseCaseGroup.Builder().addUseCase(preview);
        if (sender) {
            ImageAnalysis analysis = new ImageAnalysis.Builder().setTargetRotation(rotation)
                .setResolutionSelector(resolution(640, 480))
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
            analysis.setAnalyzer(analyzer, image -> encodeCamera(camera, image));
            useCases.add(analysis);
            group.addUseCase(analysis);
        }
        return group.build();
    }

    private ResolutionSelector resolution(int width, int height) {
        return new ResolutionSelector.Builder().setResolutionStrategy(new ResolutionStrategy(new Size(width, height),
            ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build();
    }

    private void encodeCamera(int camera, ImageProxy image) {
        try {
            if (encodedCount[camera] == 0) {
                Log.i("DualViewFour", "Analysis active camera=" + camera + " size=" + image.getWidth() + "x" + image.getHeight());
                encodedCount[camera]++;
            }
            NetworkCameraLink active = link;
            long now = SystemClock.elapsedRealtime();
            if (!foreground || active == null || !active.isConnected() || now - lastEncoded[camera] < 100) return;
            lastEncoded[camera] = now;
            byte[] jpeg = CameraFrameEncoder.jpeg(image);
            if (jpeg != null) {
                active.offer(camera, image.getImageInfo().getRotationDegrees(), jpeg);
                if (++encodedCount[camera] % 100 == 2) Log.i("DualViewFour", "Encoded camera=" + camera + " frames=" + encodedCount[camera]);
            }
        } catch (Exception e) { Log.e("DualViewFour", "Frame encoding", e); }
        finally { image.close(); }
    }

    @Override public void onFrame(FrameProtocol.Frame frame) {
        int camera = frame.camera;
        if (!foreground || sender || !displaying[camera].compareAndSet(false, true)) return;
        try {
            Bitmap decoded = BitmapFactory.decodeByteArray(frame.jpeg, 0, frame.jpeg.length);
            if (decoded == null || decoded.getWidth() > 2048 || decoded.getHeight() > 2048) {
                if (decoded != null) decoded.recycle();
                displaying[camera].set(false);
                return;
            }
            Bitmap display;
            if (frame.rotation != 0) {
                Matrix matrix = new Matrix();
                matrix.postRotate(frame.rotation);
                display = Bitmap.createBitmap(decoded, 0, 0, decoded.getWidth(), decoded.getHeight(), matrix, true);
                if (display != decoded) decoded.recycle();
            } else display = decoded;
            handler.post(() -> {
                try {
                    if (foreground && link != null && link.isConnected()) {
                        remote[camera].setImageBitmap(display);
                        remote[camera].setVisibility(View.VISIBLE);
                        lastRemote[camera] = SystemClock.elapsedRealtime();
                        updateStates();
                    }
                } finally { displaying[camera].set(false); }
            });
        } catch (Exception e) {
            displaying[camera].set(false);
            Log.e("DualViewFour", "Frame decoding", e);
        }
    }

    @Override public void onStatus(String value, boolean connected) {
        handler.post(() -> {
            if (!foreground) return;
            connectionStatus = value;
            detail.setText(value);
            if (!connected) clearRemote();
            updateStates();
        });
    }

    @Override public void onPeerFound(String ip, String name, boolean paired) {
        if (!foreground) return;
        getPreferences(MODE_PRIVATE).edit().putString("peerAddress", ip).apply();
        if (pairingAddress != null && pairingAddress.getText().length() == 0) pairingAddress.setText(ip);
    }

    private void updateStates() {
        if (status == null) return;
        int count = 0;
        for (int camera = 0; camera < 2; camera++) {
            if (states[camera] != null) states[camera].setText(streaming[camera] && foreground ? "● LIVE" : "STARTING");
            if (streaming[camera] && foreground) count++;
            if (!sender && states[camera + 2] != null) {
                boolean live = lastRemote[camera] != 0 && SystemClock.elapsedRealtime() - lastRemote[camera] < 2500;
                states[camera + 2].setText(live ? "● LIVE" : "WAITING");
                if (live) count++;
                else if (remote[camera] != null) remote[camera].setVisibility(View.INVISIBLE);
            }
        }
        status.setText(count + " / " + (sender ? 2 : 4) + " LIVE");
        if (connect != null) connect.setText(sender ? "Restart sharing" : "Pair phone");
    }

    private void clearRemote() {
        Arrays.fill(lastRemote, 0);
        for (ImageView image : remote) if (image != null) { image.setImageDrawable(null); image.setVisibility(View.INVISIBLE); }
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!foreground) return;
            updateStates();
            handler.postDelayed(this, 1000);
        }
    };

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        int rotation = getWindowManager().getDefaultDisplay().getRotation();
        for (UseCase useCase : useCases) {
            if (useCase instanceof Preview) ((Preview) useCase).setTargetRotation(rotation);
            if (useCase instanceof ImageAnalysis) ((ImageAnalysis) useCase).setTargetRotation(rotation);
        }
    }

    @Override protected void onStop() {
        foreground = false;
        linkGeneration++;
        cameraGeneration++;
        handler.removeCallbacks(tick);
        if (link != null) { link.close(); link = null; }
        for (Camera camera : cameras) camera.getCameraInfo().getCameraState().removeObservers(this);
        cameras = Collections.emptyList();
        // Concurrent mode requires unbindAll(). A resumed activity may already
        // have replaced this session, in which case leave its cameras alone.
        if (provider != null && useCases.stream().anyMatch(provider::isBound)) {
            provider.unbindAll();
            Log.i("DualViewFour", "Released concurrent camera session");
        }
        useCases.clear();
        Arrays.fill(streaming, false);
        clearRemote();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        super.onStop();
    }

    @Override protected void onDestroy() {
        analyzer.shutdownNow();
        super.onDestroy();
    }

    private Button button(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextColor(Color.WHITE);
        button.setTextSize(13);
        button.setPadding(dp(4), 0, dp(4), 0);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setBackgroundTintList(null);
        button.setBackground(background(0xFF283023));
        return button;
    }
    private TextView text(String value, int size, int color) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextColor(color);
        text.setTextSize(size);
        text.setGravity(Gravity.CENTER_VERTICAL);
        return text;
    }
    private GradientDrawable background(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(12));
        return drawable;
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
