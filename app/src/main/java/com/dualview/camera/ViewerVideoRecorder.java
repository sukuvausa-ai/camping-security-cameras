package com.dualview.camera;

import android.content.Context;
import android.graphics.*;
import android.media.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.util.Log;
import java.io.*;
import java.nio.ByteBuffer;

/** Encodes selected remote camera pixels locally; never captures other apps or audio. */
final class ViewerVideoRecorder {
    interface Listener { void onSaved(Uri uri); void onError(String message); }
    private final Context context;
    private final String name;
    private final Listener listener;
    private final Object lock = new Object();
    private final int requestedWidth, requestedHeight;
    private final long startedNs = System.nanoTime();
    private Bitmap pending;
    private long pendingNs;
    private volatile boolean stopping, finished;

    ViewerVideoRecorder(Context context, String name, int width, int height, Listener listener) {
        this.context = context.getApplicationContext(); this.name = name; this.listener = listener;
        requestedWidth = width; requestedHeight = height;
        new Thread(this::encode, "viewer-video-encoder").start();
    }
    void offer(Bitmap ownedSnapshot) {
        synchronized (lock) {
            if (stopping || finished) { ownedSnapshot.recycle(); return; }
            if (pending != null) pending.recycle(); pending = ownedSnapshot; pendingNs = System.nanoTime(); lock.notifyAll();
        }
    }
    void stop() { synchronized (lock) { stopping = true; lock.notifyAll(); } }

    private void encode() {
        Uri uri = null; ParcelFileDescriptor file = null; MediaCodec codec = null; MediaMuxer muxer = null;
        boolean muxerStarted = false, codecStarted = false; int track = -1, samples = 0;
        String failure = null; Bitmap scaled = null;
        try {
            codec = MediaCodec.createEncoderByType("video/avc");
            MediaCodecInfo.VideoCapabilities limits = codec.getCodecInfo().getCapabilitiesForType("video/avc").getVideoCapabilities();
            float scale = Math.min(1f, 1280f / Math.max(requestedWidth, requestedHeight));
            int width = align(Math.max(limits.getSupportedWidths().getLower(), Math.round(requestedWidth * scale)), limits.getWidthAlignment());
            int height = align(Math.max(limits.getSupportedHeights().getLower(), Math.round(requestedHeight * scale)), limits.getHeightAlignment());
            if (!limits.isSizeSupported(width, height)) throw new IOException("Video size is unsupported on this viewer");
            MediaFormat format = MediaFormat.createVideoFormat("video/avc", width, height);
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
            format.setInteger(MediaFormat.KEY_BIT_RATE, Math.max(500000, width * height * 5));
            format.setInteger(MediaFormat.KEY_FRAME_RATE, 10); format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
            format.setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT601_NTSC);
            format.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED);
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); codec.start(); codecStarted = true;
            uri = GalleryStore.create(context, name, true);
            file = context.getContentResolver().openFileDescriptor(uri, "rw");
            if (file == null) throw new IOException("Could not open video file");
            muxer = new MediaMuxer(file.getFileDescriptor(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            scaled = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888); Canvas canvas = new Canvas(scaled);
            int[] pixels = new int[width * height]; MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputEnd = false, outputEnd = false; long lastPts = 0, lastFrameNs = 0, endingSince = 0;
            while (!outputEnd) {
                Bitmap frame = null; long frameNs = 0;
                if (!inputEnd) synchronized (lock) {
                    if (pending == null && !stopping) lock.wait(20);
                    if (pending != null) { frame = pending; frameNs = pendingNs; pending = null; }
                }
                if (frame != null) {
                    try {
                        if (lastFrameNs == 0 || frameNs - lastFrameNs >= 90000000L) {
                            int index = codec.dequeueInputBuffer(10000);
                            if (index >= 0) {
                                canvas.drawColor(Color.BLACK); CaptureFrames.draw(canvas, frame, new RectF(0, 0, width, height), false);
                                scaled.getPixels(pixels, 0, width, 0, 0, width, height);
                                Image input = codec.getInputImage(index);
                                if (input == null) throw new IOException("Viewer encoder cannot accept image frames");
                                writeYuv(input, pixels, width, height);
                                lastPts = Math.max(lastPts + 1, (frameNs - startedNs) / 1000);
                                codec.queueInputBuffer(index, 0, width * height * 3 / 2, lastPts, 0); lastFrameNs = frameNs;
                            }
                        }
                    } finally { frame.recycle(); }
                }
                if (stopping && !inputEnd) {
                    if (endingSince == 0) endingSince = System.nanoTime();
                    int index = codec.dequeueInputBuffer(10000);
                    if (index >= 0) {
                        codec.queueInputBuffer(index, 0, 0, Math.max(lastPts + 1, (System.nanoTime() - startedNs) / 1000), MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        inputEnd = true;
                    }
                }
                while (true) {
                    int index = codec.dequeueOutputBuffer(info, inputEnd ? 10000 : 0);
                    if (index == MediaCodec.INFO_TRY_AGAIN_LATER) break;
                    if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { track = muxer.addTrack(codec.getOutputFormat()); muxer.start(); muxerStarted = true; }
                    else if (index >= 0) {
                        ByteBuffer encoded = codec.getOutputBuffer(index);
                        if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0;
                        if (info.size > 0) {
                            if (!muxerStarted || encoded == null) throw new IOException("Video encoder did not initialize");
                            encoded.position(info.offset); encoded.limit(info.offset + info.size); muxer.writeSampleData(track, encoded, info); samples++;
                        }
                        outputEnd = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0; codec.releaseOutputBuffer(index, false);
                    }
                }
                if (stopping && endingSince != 0 && !outputEnd && System.nanoTime() - endingSince > 5000000000L) throw new IOException("Video encoder did not finish");
            }
            if (!muxerStarted || samples == 0) throw new IOException("Recording was too short to save");
            muxer.stop(); muxerStarted = false;
        } catch (Exception error) {
            Log.e("DualViewCapture", "Video encoding failed", error);
            failure = error.getMessage() == null ? "Could not record video" : error.getMessage();
        }
        finally {
            if (scaled != null) scaled.recycle();
            if (codec != null) { if (codecStarted) try { codec.stop(); } catch (RuntimeException ignored) { } codec.release(); }
            if (muxer != null) { if (muxerStarted) try { muxer.stop(); } catch (RuntimeException ignored) { } muxer.release(); }
            if (file != null) try { file.close(); } catch (IOException ignored) { }
            synchronized (lock) { finished = true; if (pending != null) { pending.recycle(); pending = null; } }
        }
        if (failure == null && uri != null) {
            try { GalleryStore.publish(context, uri); listener.onSaved(uri); }
            catch (RuntimeException error) { GalleryStore.remove(context, uri); listener.onError("Could not publish video to Gallery"); }
        } else { GalleryStore.remove(context, uri); listener.onError(failure == null ? "Could not save video" : failure); }
    }
    private static int align(int value, int alignment) { int step = Math.max(2, alignment); return ((value + step - 1) / step) * step; }
    private static int clamp(int value) { return Math.max(0, Math.min(255, value)); }
    private static void writeYuv(Image image, int[] rgb, int width, int height) {
        Image.Plane[] planes = image.getPlanes(); ByteBuffer y = planes[0].getBuffer(), u = planes[1].getBuffer(), v = planes[2].getBuffer();
        int yBase = y.position(), uBase = u.position(), vBase = v.position();
        for (int row = 0; row < height; row++) for (int col = 0; col < width; col++) {
            int pixel = rgb[row * width + col], r = Color.red(pixel), g = Color.green(pixel), b = Color.blue(pixel);
            y.put(yBase + row * planes[0].getRowStride() + col * planes[0].getPixelStride(), (byte) clamp(((66 * r + 129 * g + 25 * b + 128) >> 8) + 16));
            if ((row & 1) == 0 && (col & 1) == 0) {
                u.put(uBase + row / 2 * planes[1].getRowStride() + col / 2 * planes[1].getPixelStride(), (byte) clamp(((-38 * r - 74 * g + 112 * b + 128) >> 8) + 128));
                v.put(vBase + row / 2 * planes[2].getRowStride() + col / 2 * planes[2].getPixelStride(), (byte) clamp(((112 * r - 94 * g - 18 * b + 128) >> 8) + 128));
            }
        }
    }
}
