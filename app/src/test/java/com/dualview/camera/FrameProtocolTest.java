package com.dualview.camera;

import org.junit.Test;
import java.io.*;
import java.security.GeneralSecurityException;
import static org.junit.Assert.*;

public class FrameProtocolTest {
    @Test public void interleavedFramesSurviveFragmentedReads() throws Exception {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        buffer.write(new byte[] {1, 2, 3}); // Resynchronize after an interrupted stream.
        buffer.write(FrameProtocol.encode(0, 90, new byte[] {1, 2, 3, 4}));
        buffer.write(FrameProtocol.encode(1, 270, new byte[] {5, 6, 7}));
        InputStream fragmented = new FilterInputStream(new ByteArrayInputStream(buffer.toByteArray())) {
            @Override public int read(byte[] b, int offset, int length) throws IOException {
                return super.read(b, offset, Math.min(length, 2));
            }
        };
        FrameProtocol.Frame rear = FrameProtocol.read(fragmented);
        FrameProtocol.Frame front = FrameProtocol.read(fragmented);
        assertEquals(0, rear.camera);
        assertEquals(90, rear.rotation);
        assertArrayEquals(new byte[] {1, 2, 3, 4}, rear.jpeg);
        assertEquals(1, front.camera);
        assertEquals(270, front.rotation);
    }
    @Test(expected = IOException.class) public void oversizedFrameRejectedBeforeAllocation() throws Exception {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(buffer);
        out.writeInt(FrameProtocol.MAGIC);
        out.writeByte(0);
        out.writeShort(0);
        out.writeInt(Integer.MAX_VALUE);
        FrameProtocol.read(new ByteArrayInputStream(buffer.toByteArray()));
    }
    @Test(expected = EOFException.class) public void truncatedFrameFails() throws Exception {
        byte[] packet = FrameProtocol.encode(0, 0, new byte[10]);
        FrameProtocol.read(new ByteArrayInputStream(java.util.Arrays.copyOf(packet, packet.length - 1)));
    }
    @Test public void encryptedFrameRoundTrips() throws Exception {
        byte[] key = SecureFrames.key("123456", new byte[16]);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        SecureFrames.write(new DataOutputStream(bytes), key, FrameProtocol.encode(1, 180, new byte[] {7, 8, 9}));
        FrameProtocol.Frame frame = SecureFrames.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())), key);
        assertEquals(1, frame.camera);
        assertEquals(180, frame.rotation);
        assertArrayEquals(new byte[] {7, 8, 9}, frame.jpeg);
    }
    @Test(expected = GeneralSecurityException.class) public void alteredCiphertextRejected() throws Exception {
        byte[] key = new byte[32];
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        SecureFrames.write(new DataOutputStream(bytes), key, FrameProtocol.encode(0, 0, new byte[] {1, 2, 3}));
        byte[] packet = bytes.toByteArray();
        packet[packet.length - 1] ^= 1;
        SecureFrames.read(new DataInputStream(new ByteArrayInputStream(packet)), key);
    }
    @Test public void wrongCodeProducesDifferentProof() throws Exception {
        byte[] salt = new byte[16], challenge = new byte[32];
        assertFalse(java.util.Arrays.equals(SecureFrames.proof(SecureFrames.key("123456", salt), challenge),
            SecureFrames.proof(SecureFrames.key("654321", salt), challenge)));
    }
    @Test public void rememberedSecretSurvivesEncryptedExchange() throws Exception {
        byte[] trusted = SecureFrames.random(32);
        byte[] key = SecureFrames.sessionKey(SecureFrames.random(32), SecureFrames.random(32));
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        SecureFrames.write(new DataOutputStream(buffer), key, trusted);
        assertArrayEquals(trusted, SecureFrames.readPayload(new DataInputStream(new ByteArrayInputStream(buffer.toByteArray())), key));
    }
    @Test public void sessionKeyIsDifferentFromPublicAuthenticationProof() throws Exception {
        byte[] key = new byte[32], challenge = new byte[32];
        assertFalse(java.util.Arrays.equals(SecureFrames.proof(key, challenge), SecureFrames.sessionKey(key, challenge)));
        byte[] first = SecureFrames.sessionKey(key, challenge);
        challenge[0] = 1;
        assertFalse(java.util.Arrays.equals(first, SecureFrames.sessionKey(key, challenge)));
    }
}
