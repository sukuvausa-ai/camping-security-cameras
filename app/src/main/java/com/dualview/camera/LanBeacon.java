package com.dualview.camera;

import java.io.*;

/** Public discovery metadata only. Pairing still authenticates the TCP endpoint. */
final class LanBeacon {
    static final int PORT = 52742, MAX_BYTES = 512;
    private static final int MAGIC = 0x43535031;
    final String id, name;
    final int port;
    LanBeacon(String id, String name, int port) throws IOException {
        if (id == null || !id.matches("[a-zA-Z0-9-]{1,64}") || name == null || name.isEmpty() || name.length() > 80 || port < 1 || port > 65535)
            throw new IOException("Invalid camera announcement");
        this.id = id; this.name = name; this.port = port;
    }
    byte[] encode() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(); DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(MAGIC); out.writeUTF(id); out.writeUTF(name); out.writeShort(port);
        byte[] packet = bytes.toByteArray(); if (packet.length > MAX_BYTES) throw new IOException("Announcement too large"); return packet;
    }
    static LanBeacon decode(byte[] packet, int length) throws IOException {
        if (length < 1 || length > MAX_BYTES || length > packet.length) throw new IOException("Invalid announcement length");
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(packet, 0, length));
        if (in.readInt() != MAGIC) throw new IOException("Unknown announcement");
        LanBeacon beacon = new LanBeacon(in.readUTF(), in.readUTF(), in.readUnsignedShort());
        if (in.available() != 0) throw new IOException("Unexpected announcement data"); return beacon;
    }
}
