package com.dualview.camera;

import java.io.*;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.nio.charset.StandardCharsets;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** A fresh pairing key per sharing session; authenticated encryption for every frame. */
final class SecureFrames {
    private static final SecureRandom RANDOM = new SecureRandom();
    static byte[] random(int count) {
        byte[] bytes = new byte[count];
        RANDOM.nextBytes(bytes);
        return bytes;
    }
    static byte[] key(String code, byte[] salt) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(code.toCharArray(), salt, 100000, 256);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(); }
        finally { spec.clearPassword(); }
    }
    static byte[] proof(byte[] key, byte[] challenge) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return mac.doFinal(challenge);
    }
    static byte[] sessionKey(byte[] key, byte[] challenge) throws GeneralSecurityException {
        byte[] label = "DualView frames v3".getBytes(StandardCharsets.UTF_8);
        byte[] data = new byte[challenge.length + label.length];
        System.arraycopy(challenge, 0, data, 0, challenge.length);
        System.arraycopy(label, 0, data, challenge.length, label.length);
        return proof(key, data);
    }
    static void write(DataOutputStream out, byte[] key, byte[] frame) throws IOException, GeneralSecurityException {
        byte[] nonce = random(12);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        byte[] encrypted = cipher.doFinal(frame);
        out.writeInt(encrypted.length);
        out.write(nonce);
        out.write(encrypted);
        out.flush();
    }
    static FrameProtocol.Frame read(DataInputStream in, byte[] key) throws IOException, GeneralSecurityException {
        return FrameProtocol.read(new ByteArrayInputStream(readPayload(in, key)));
    }
    static byte[] readPayload(DataInputStream in, byte[] key) throws IOException, GeneralSecurityException {
        int length = in.readInt();
        if (length < 16 || length > FrameProtocol.MAX_FRAME + 64) throw new IOException("Invalid encrypted frame size");
        byte[] nonce = new byte[12];
        in.readFully(nonce);
        byte[] encrypted = new byte[length];
        in.readFully(encrypted);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        return cipher.doFinal(encrypted);
    }
}
