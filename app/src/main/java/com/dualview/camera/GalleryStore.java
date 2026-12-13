package com.dualview.camera;

import android.content.*;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

final class GalleryStore {
    static String prefix(String name) {
        String clean = name.replaceAll("[^\\p{L}\\p{N}._-]", "_");
        if (clean.length() > 40) clean = clean.substring(0, 40);
        return "CampingSecurityCameras_" + clean + "_";
    }
    static Uri create(Context context, String device, boolean video) throws IOException {
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, prefix(device) + new SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(new Date()) + (video ? ".mp4" : ".jpg"));
        values.put(MediaStore.MediaColumns.MIME_TYPE, video ? "video/mp4" : "image/jpeg");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, (video ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES) + "/Camping Security Cameras");
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri collection = video ? MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) : MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        Uri uri = context.getContentResolver().insert(collection, values);
        if (uri == null) throw new IOException("Could not create a Gallery file");
        return uri;
    }
    static void publish(Context context, Uri uri) {
        ContentValues values = new ContentValues(); values.put(MediaStore.MediaColumns.IS_PENDING, 0);
        context.getContentResolver().update(uri, values, null, null);
    }
    static void remove(Context context, Uri uri) { if (uri != null) try { context.getContentResolver().delete(uri, null, null); } catch (RuntimeException ignored) { } }
    static Uri photo(Context context, String device, Bitmap image) throws IOException {
        Uri uri = create(context, device, false);
        try {
            try (OutputStream out = context.getContentResolver().openOutputStream(uri)) {
                if (out == null || !image.compress(Bitmap.CompressFormat.JPEG, 95, out)) throw new IOException("Could not write photo");
            }
            publish(context, uri); return uri;
        } catch (IOException | RuntimeException error) { remove(context, uri); throw error; }
    }
}
