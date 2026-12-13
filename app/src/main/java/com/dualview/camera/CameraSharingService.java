package com.dualview.camera;

import android.Manifest;
import android.app.*;
import android.content.Intent;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.*;
import android.util.Log;
import android.util.Size;
import android.view.Surface;
import androidx.annotation.NonNull;
import androidx.camera.core.*;
import androidx.camera.core.resolutionselector.*;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.*;
import java.util.*;
import java.util.concurrent.*;

/** Explicit camera foreground service with a persistent notification and a Stop action. */
public class CameraSharingService extends Service implements LifecycleOwner {
    static final String STOP = "com.dualview.camera.STOP_SHARING";
    static final String CHANNEL = "camera_sharing";
    private static final int NOTIFICATION = 22;
    static volatile boolean running;
    static volatile String message = "Sharing is stopped.";
    static volatile long[] framesSent = new long[2];
    private final LifecycleRegistry lifecycle = new LifecycleRegistry(this);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService analysisThread = Executors.newSingleThreadExecutor();
    private final List<ImageAnalysis> analyses = new ArrayList<>();
    private final long[] lastFrame = new long[2];
    private List<Camera> cameras = Collections.emptyList();
    private ProcessCameraProvider provider;
    private volatile NetworkCameraLink link;
    private PowerManager.WakeLock wakeLock;
    private volatile boolean stopped;
    private volatile int cameraGeneration;
    private volatile int activeMode = StreamControl.REAR;
    private boolean bothSupported;

    @NonNull @Override public Lifecycle getLifecycle() { return lifecycle; }
    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        lifecycle.setCurrentState(Lifecycle.State.CREATED);
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel(CHANNEL, "Camera sharing active", NotificationManager.IMPORTANCE_LOW));
    }

    static boolean sharingWanted(Context context) {
        return context.getSharedPreferences("dualview_pairing", MODE_PRIVATE).getBoolean("backgroundSharing", false);
    }

    static void setSharingWanted(Context context, boolean wanted) {
        context.getSharedPreferences("dualview_pairing", MODE_PRIVATE).edit().putBoolean("backgroundSharing", wanted).apply();
    }

    static boolean notificationsAllowed(android.content.Context context) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
            Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
        return manager.areNotificationsEnabled() && (channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && STOP.equals(intent.getAction())) {
            setSharingWanted(this, false);
            message = "Sharing stopped. Tap Start sharing to resume.";
            stopSelf(); return START_NOT_STICKY;
        }
        if (running) return START_NOT_STICKY;
        if (!notificationsAllowed(this) || ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED) {
            message = "Camera and notification permissions are required. Open Camping Security Cameras to start.";
            stopSelf();
            return START_NOT_STICKY;
        }
        try {
            startForeground(NOTIFICATION, notification("Camera sharing is ready for your paired viewer."),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA);
            running = true;
            message = "Starting camera sharing…";
            framesSent = new long[2];
            PowerManager power = getSystemService(PowerManager.class);
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DualView:camera-sharing");
            wakeLock.setReferenceCounted(false);
            wakeLock.acquire(90000);
            lifecycle.setCurrentState(Lifecycle.State.STARTED);
            link = new NetworkCameraLink(this, true, new NetworkCameraLink.Listener() {
                @Override public void onFrame(FrameProtocol.Frame frame) { }
                @Override public void onSelectionRequested(int mode) {
                    handler.post(() -> {
                        if (stopped) return;
                        if (mode == activeMode && !analyses.isEmpty()) {
                            if (link != null) link.reportSelection(activeMode, StreamControl.label(activeMode), bothSupported);
                        } else startCameras(mode);
                    });
                }
                @Override public void onStatus(String text, boolean connected) {
                    handler.post(() -> {
                        if (stopped) return;
                        message = text;
                        getSystemService(NotificationManager.class).notify(NOTIFICATION, notification(
                            connected ? "Camera streaming to your paired viewer. Tap Stop to end."
                                : "Camera sharing enabled. Waiting for your paired phone."));
                    });
                }
            });
            link.startSharing();
            startCameras(StreamControl.REAR);
            handler.post(health);
        } catch (RuntimeException e) {
            Log.e("DualViewBackground", "Cannot start camera service", e);
            message = "Open Camping Security Cameras and tap Start sharing while the phone is unlocked.";
            stopSelf();
        }
        // Never launch cameras invisibly after a reboot or process kill.
        return START_NOT_STICKY;
    }

    private Notification notification(String text) {
        PendingIntent open = PendingIntent.getActivity(this, 22, new Intent(this, ScreenOffActivity.class),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 23, new Intent(this, CameraSharingService.class).setAction(STOP),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_camera)
            .setContentTitle("Camera sharing active").setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text)).setContentIntent(open)
            .setOngoing(true).setOnlyAlertOnce(true).setCategory(Notification.CATEGORY_SERVICE)
            .addAction(new Notification.Action.Builder(null, "Stop sharing", stop).build()).build();
    }

    private void startCameras(int requestedMode) {
        int token = ++cameraGeneration;
        com.google.common.util.concurrent.ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            if (stopped || token != cameraGeneration) return;
            try {
                provider = future.get();
                CameraInfo back = null, front = null, pairBack = null, pairFront = null;
                for (CameraInfo info : provider.getAvailableCameraInfos()) {
                    if (info.getLensFacing() == CameraSelector.LENS_FACING_BACK && back == null) back = info;
                    if (info.getLensFacing() == CameraSelector.LENS_FACING_FRONT && front == null) front = info;
                }
                for (List<CameraInfo> pair : provider.getAvailableConcurrentCameraInfos()) {
                    CameraInfo b = null, f = null;
                    for (CameraInfo info : pair) {
                        if (info.getLensFacing() == CameraSelector.LENS_FACING_BACK) b = info;
                        if (info.getLensFacing() == CameraSelector.LENS_FACING_FRONT) f = info;
                    }
                    if (b != null && f != null) { pairBack = b; pairFront = f; break; }
                }
                int selected = requestedMode;
                bothSupported = pairBack != null && pairFront != null;
                String note = StreamControl.label(selected);
                if (selected == StreamControl.BOTH && (pairBack == null || pairFront == null)) {
                    selected = back != null ? StreamControl.REAR : StreamControl.FRONT;
                    note = "Both cameras unavailable on this device; showing " + StreamControl.label(selected);
                }
                if ((selected == StreamControl.REAR && back == null) || (selected == StreamControl.FRONT && front == null)) {
                    selected = back != null ? StreamControl.REAR : StreamControl.FRONT;
                    note = "Requested camera unavailable; showing " + StreamControl.label(selected);
                }
                for (Camera camera : cameras) camera.getCameraInfo().getCameraState().removeObservers(this);
                cameras = Collections.emptyList();
                provider.unbindAll();
                analyses.clear();
                activeMode = selected;
                if (selected == StreamControl.BOTH) {
                    ImageAnalysis rear = analysis(0, token), selfie = analysis(1, token);
                    analyses.add(rear);
                    analyses.add(selfie);
                    ConcurrentCamera session = provider.bindToLifecycle(Arrays.asList(
                        new ConcurrentCamera.SingleCameraConfig(pairBack.getCameraSelector(), new UseCaseGroup.Builder().addUseCase(rear).build(), this),
                        new ConcurrentCamera.SingleCameraConfig(pairFront.getCameraSelector(), new UseCaseGroup.Builder().addUseCase(selfie).build(), this)));
                    cameras = session.getCameras();
                } else {
                    CameraInfo info = selected == StreamControl.REAR ? back : front;
                    if (info == null) throw new IllegalStateException("No usable camera found");
                    ImageAnalysis only = analysis(selected, token);
                    analyses.add(only);
                    cameras = Collections.singletonList(provider.bindToLifecycle(this, info.getCameraSelector(), only));
                }
                for (Camera camera : cameras) camera.getCameraInfo().getCameraState().observe(this, state -> {
                    if (!stopped && token == cameraGeneration && state.getError() != null) {
                        message = "Camera unavailable. Reopen Camping Security Cameras to restart sharing.";
                        Log.e("DualViewBackground", "Camera error: " + state.getError());
                        stopSelf();
                    }
                });
                if (link != null) link.reportSelection(selected, note, bothSupported);
                Log.i("DualViewBackground", "Camera mode bound: " + selected);
            } catch (Exception e) {
                message = "Could not start screen-off cameras: " + e.getMessage();
                Log.e("DualViewBackground", "Camera setup", e);
                stopSelf();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private ImageAnalysis analysis(int camera, int token) {
        int rotation = getSystemService(android.view.WindowManager.class).getDefaultDisplay().getRotation();
        ImageAnalysis useCase = new ImageAnalysis.Builder().setTargetRotation(rotation)
            .setResolutionSelector(new ResolutionSelector.Builder().setResolutionStrategy(new ResolutionStrategy(
                new Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build())
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
        useCase.setAnalyzer(analysisThread, image -> {
            try {
                NetworkCameraLink active = link;
                long now = SystemClock.elapsedRealtime();
                if (stopped || token != cameraGeneration || active == null || !active.isConnected() || now - lastFrame[camera] < 100) return;
                lastFrame[camera] = now;
                byte[] jpeg = CameraFrameEncoder.jpeg(image);
                if (jpeg != null) {
                    active.offer(camera, image.getImageInfo().getRotationDegrees(), jpeg);
                    long count = ++framesSent[camera];
                    if (count % 100 == 1) Log.i("DualViewBackground", "Streaming camera=" + camera + " frames=" + count);
                }
            } catch (Exception e) { Log.e("DualViewBackground", "Frame encoding", e); }
            finally { image.close(); }
        });
        return useCase;
    }

    private final Runnable health = new Runnable() {
        @Override public void run() {
            if (stopped) return;
            if (!notificationsAllowed(CameraSharingService.this)) { stopSelf(); return; }
            if (wakeLock != null) wakeLock.acquire(90000);
            handler.postDelayed(this, 30000);
        }
    };

    @Override public void onDestroy() {
        stopped = true;
        cameraGeneration++;
        running = false;
        handler.removeCallbacksAndMessages(null);
        if (link != null) { link.close(); link = null; }
        for (Camera camera : cameras) camera.getCameraInfo().getCameraState().removeObservers(this);
        if (provider != null && analyses.stream().anyMatch(provider::isBound)) provider.unbindAll();
        lifecycle.setCurrentState(Lifecycle.State.DESTROYED);
        analysisThread.shutdownNow();
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        stopForeground(STOP_FOREGROUND_REMOVE);
        Log.i("DualViewBackground", "Screen-off sharing stopped; cameras and wake lock released");
        super.onDestroy();
    }
}
