package com.dualview.camera;

import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.graphics.YuvImage;
import androidx.camera.core.ImageProxy;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;

final class CameraFrameEncoder {
    static byte[] jpeg(ImageProxy image) {
        int width = image.getWidth(), height = image.getHeight();
        byte[] nv21 = new byte[width * height * 3 / 2];
        ImageProxy.PlaneProxy[] planes = image.getPlanes();
        for (int plane = 0; plane < 3; plane++) {
            ByteBuffer bytes = planes[plane].getBuffer().duplicate();
            int base = bytes.position();
            int rows = plane == 0 ? height : height / 2;
            int cols = plane == 0 ? width : width / 2;
            int stride = planes[plane].getRowStride(), pixel = planes[plane].getPixelStride();
            for (int y = 0; y < rows; y++) for (int x = 0; x < cols; x++) {
                int destination = plane == 0 ? y * width + x
                    : width * height + y * width + x * 2 + (plane == 1 ? 1 : 0);
                nv21[destination] = bytes.get(base + y * stride + x * pixel);
            }
        }
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream(65536);
        return new YuvImage(nv21, ImageFormat.NV21, width, height, null)
            .compressToJpeg(new Rect(0, 0, width, height), 65, jpeg) ? jpeg.toByteArray() : null;
    }
}
