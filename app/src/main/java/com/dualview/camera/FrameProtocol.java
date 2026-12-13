package com.dualview.camera;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** Framing independent of network read boundaries. Camera 0=rear, 1=front. */
final class FrameProtocol {
    static final int MAGIC = 0x44563431; // DV41
    static final int MAX_FRAME = 1024 * 1024;

    static final class Frame {
        final int camera, rotation;
        final byte[] jpeg;
        Frame(int camera, int rotation, byte[] jpeg) {
            this.camera = camera;
            this.rotation = rotation;
            this.jpeg = jpeg;
        }
    }

    static byte[] encode(int camera, int rotation, byte[] jpeg) throws IOException {
        validate(camera, rotation, jpeg.length);
        ByteArrayOutputStream buffer = new ByteArrayOutputStream(jpeg.length + 11);
        DataOutputStream out = new DataOutputStream(buffer);
        out.writeInt(MAGIC);
        out.writeByte(camera);
        out.writeShort(rotation);
        out.writeInt(jpeg.length);
        out.write(jpeg);
        return buffer.toByteArray();
    }

    static Frame read(InputStream input) throws IOException {
        DataInputStream in = new DataInputStream(input);
        int magic = in.readInt();
        int skipped = 0;
        while (magic != MAGIC) {
            if (++skipped > MAX_FRAME) throw new IOException("Invalid frame stream");
            magic = (magic << 8) | in.readUnsignedByte();
        }
        int camera = in.readUnsignedByte();
        int rotation = in.readUnsignedShort();
        int length = in.readInt();
        validate(camera, rotation, length);
        byte[] jpeg = new byte[length];
        in.readFully(jpeg);
        return new Frame(camera, rotation, jpeg);
    }

    private static void validate(int camera, int rotation, int length) throws IOException {
        if (camera < 0 || camera > 1 || rotation < 0 || rotation > 270 || rotation % 90 != 0
                || length < 1 || length > MAX_FRAME) throw new IOException("Invalid camera frame header");
    }
}
