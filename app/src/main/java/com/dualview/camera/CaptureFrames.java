package com.dualview.camera;

import android.graphics.*;

/** Copy only camera pixels into an owned bitmap, including the chosen preview mirroring. */
final class CaptureFrames {
    static Bitmap compose(int mode, Bitmap rear, Bitmap front) {
        return compose(mode, rear, front, true, false);
    }
    static Bitmap compose(int mode, Bitmap rear, Bitmap front, boolean mirrorRear, boolean mirrorFront) {
        Bitmap first = mode == StreamControl.FRONT ? front : rear;
        if (first == null || (mode == StreamControl.BOTH && front == null)) throw new IllegalStateException("Waiting for camera frames");
        int tileWidth = mode == StreamControl.BOTH ? Math.max(rear.getWidth(), front.getWidth()) : first.getWidth();
        int height = mode == StreamControl.BOTH ? Math.max(rear.getHeight(), front.getHeight()) : first.getHeight();
        Bitmap output = Bitmap.createBitmap(tileWidth, height * (mode == StreamControl.BOTH ? 2 : 1), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(output); canvas.drawColor(Color.BLACK);
        if (mode == StreamControl.BOTH) {
            draw(canvas, rear, new RectF(0, 0, tileWidth, height), mirrorRear);
            draw(canvas, front, new RectF(0, height, tileWidth, height * 2), mirrorFront);
        } else draw(canvas, first, new RectF(0, 0, tileWidth, height), mode == StreamControl.REAR ? mirrorRear : mirrorFront);
        return output;
    }
    static void draw(Canvas canvas, Bitmap bitmap, RectF box, boolean mirror) {
        float scale = Math.min(box.width() / bitmap.getWidth(), box.height() / bitmap.getHeight());
        float width = bitmap.getWidth() * scale, height = bitmap.getHeight() * scale;
        RectF destination = new RectF(box.centerX() - width / 2, box.centerY() - height / 2, box.centerX() + width / 2, box.centerY() + height / 2);
        canvas.save(); if (mirror) canvas.scale(-1, 1, box.centerX(), box.centerY());
        canvas.drawBitmap(bitmap, null, destination, new Paint(Paint.FILTER_BITMAP_FLAG)); canvas.restore();
    }
}
