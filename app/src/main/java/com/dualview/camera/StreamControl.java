package com.dualview.camera;

import java.io.*;

/** Commands and acknowledgements use the same authenticated encryption as video. */
final class StreamControl {
    static final int REAR = 0, FRONT = 1, BOTH = 2;
    static void validate(int mode) throws IOException {
        if (mode < REAR || mode > BOTH) throw new IOException("Invalid camera selection");
    }
    static byte[] selection(int mode) throws IOException {
        validate(mode);
        return new byte[] {0x43, (byte) mode};
    }
    static int readSelection(byte[] payload) throws IOException {
        if (payload.length != 2 || payload[0] != 0x43) throw new IOException("Invalid camera command");
        int mode = payload[1] & 255;
        validate(mode);
        return mode;
    }
    static byte[] status(int mode, String text) throws IOException {
        validate(mode);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeByte(0x53);
        out.writeByte(mode);
        out.writeUTF(text);
        return bytes.toByteArray();
    }
    static byte[] status(int mode, String text, boolean bothSupported) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(); bytes.write(status(mode, text));
        bytes.write(bothSupported ? 1 : 0); return bytes.toByteArray();
    }
    static final class Status {
        final int mode;
        final String text;
        final Boolean bothSupported;
        Status(int mode, String text, Boolean bothSupported) { this.mode = mode; this.text = text; this.bothSupported = bothSupported; }
    }
    static Status readStatus(byte[] payload) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload));
        if (in.readUnsignedByte() != 0x53) throw new IOException("Invalid camera status");
        int mode = in.readUnsignedByte(); validate(mode); String text = in.readUTF(); Boolean both = null;
        if (in.available() == 1) {
            int flag = in.readUnsignedByte(); if (flag > 1) throw new IOException("Invalid camera capability"); both = flag == 1;
        } else if (in.available() != 0) throw new IOException("Invalid camera capabilities");
        return new Status(mode, text, both);
    }
    static String label(int mode) { return mode == REAR ? "Rear" : mode == FRONT ? "Front" : "Both cameras"; }
}
