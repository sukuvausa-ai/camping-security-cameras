package com.dualview.camera;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.util.Base64;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import java.net.*;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.*;
import static org.junit.Assert.*;

/** Exercise the real source listener while its previous display remains connected. */
@RunWith(AndroidJUnit4.class)
public class ViewerHandoffIntegrationTest {
    @Test public void cameraModeNeverReconnectsFormerViewerPeers() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        SharedPreferences prefs = context.getSharedPreferences("dualview_pairing", Context.MODE_PRIVATE);
        String oldId = prefs.getString("lastPeerId", null), oldIp = prefs.getString("lastPeerIp", null);
        MultiDeviceIntegrationTest.Fixture fixture = new MultiDeviceIntegrationTest.Fixture("Former camera peer", Color.RED, Color.BLUE);
        NetworkCameraLink[] source = new NetworkCameraLink[1];
        try {
            fixture.start();
            prefs.edit().putString("lastPeerId", fixture.id).putString("lastPeerIp", "127.0.0.1")
                .putString("peer_" + fixture.id, Base64.encodeToString(fixture.key, Base64.NO_WRAP)).commit();
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                source[0] = new NetworkCameraLink(context, true, new NetworkCameraLink.Listener() {
                    @Override public void onStatus(String text, boolean connected) { }
                    @Override public void onFrame(FrameProtocol.Frame frame) { }
                });
                source[0].updatePeerAddress("127.0.0.1", fixture.port());
            });
            Thread.sleep(1500);
            assertEquals("Camera mode must not connect as a viewer when networks become available", 0, fixture.connections.get());
        } finally {
            if (source[0] != null) InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> source[0].close());
            fixture.close();
            prefs.edit().putString("lastPeerId", oldId).putString("lastPeerIp", oldIp).remove("peer_" + fixture.id).commit();
        }
    }
    @Test public void codePairingReplacesOldViewerWithoutLosingNewSession() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        AtomicReference<String> address = new AtomicReference<>(), pin = new AtomicReference<>();
        String oldId = UUID.randomUUID().toString(), newId = UUID.randomUUID().toString();
        NetworkCameraLink[] source = new NetworkCameraLink[1];
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                source[0] = new NetworkCameraLink(context, true, new NetworkCameraLink.Listener() {
                    @Override public void onFrame(FrameProtocol.Frame frame) { }
                    @Override public void onStatus(String text, boolean connected) {
                        Matcher match = Pattern.compile("Address: ([0-9.]+)    Code: ([0-9]{6})").matcher(text);
                        if (match.find()) { address.set(match.group(1)); pin.set(match.group(2)); }
                    }
                });
                source[0].startSharing();
            });
            long end = System.currentTimeMillis() + 15000;
            while (pin.get() == null && System.currentTimeMillis() < end) Thread.sleep(100);
            assertNotNull("Source must listen on Wi-Fi", pin.get());
            try (Viewer old = new Viewer(address.get()); Viewer replacement = new Viewer(address.get())) {
                assertTrue(old.authenticate(oldId, pin.get(), null));
                byte[] oldTrust = old.trust;
                source[0].offer(0, 0, new byte[] {1, 2, 3});
                assertEquals(0, old.frame().camera);
                // A wrong code cannot replace or interrupt the existing authenticated display.
                try (Viewer wrong = new Viewer(address.get())) {
                    assertFalse(wrong.authenticate(newId, pin.get().equals("000000") ? "000001" : "000000", null));
                }
                source[0].offer(1, 0, new byte[] {4, 5, 6});
                assertEquals(1, old.frame().camera);
                assertTrue("Pairing must complete while the old display is still connected", replacement.authenticate(newId, pin.get(), null));
                assertEquals("Old session must be closed", -1, old.in.read());
                // Auto-reconnect from the former display must not steal the new display's session.
                try (Viewer retry = new Viewer(address.get())) { assertFalse(retry.authenticate(oldId, null, oldTrust)); }
                source[0].offer(0, 0, new byte[] {7, 8, 9});
                assertArrayEquals(new byte[] {7, 8, 9}, replacement.frame().jpeg);
                // A fresh socket belonging to the current remembered display may reconnect.
                try (Viewer reconnect = new Viewer(address.get())) {
                    assertTrue(reconnect.authenticate(newId, null, replacement.trust));
                    source[0].offer(1, 0, new byte[] {10, 11, 12});
                    assertEquals(1, reconnect.frame().camera);
                }
            }
        } finally {
            if (source[0] != null) InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> source[0].close());
            context.getSharedPreferences("dualview_pairing", Context.MODE_PRIVATE).edit().remove("peer_" + oldId).remove("peer_" + newId).commit();
        }
    }

    static final class Viewer implements AutoCloseable {
        final Socket socket = new Socket();
        final DataInputStream in;
        final DataOutputStream out;
        byte[] session, trust;
        Viewer(String ip) throws Exception {
            socket.connect(new InetSocketAddress(ip, NetworkCameraLink.PORT), 4000); socket.setSoTimeout(8000);
            in = new DataInputStream(socket.getInputStream()); out = new DataOutputStream(socket.getOutputStream());
        }
        boolean authenticate(String id, String pin, byte[] remembered) throws Exception {
            assertEquals(0x44564E34, in.readInt()); in.readUTF(); in.readUTF();
            byte[] salt = new byte[16], challenge = new byte[32]; in.readFully(salt); in.readFully(challenge);
            byte[] key = pin == null ? remembered : SecureFrames.key(pin, salt);
            out.writeUTF(id); out.writeByte(pin == null ? 1 : 0); out.write(SecureFrames.proof(key, challenge)); out.flush();
            if (!in.readBoolean()) return false;
            session = SecureFrames.sessionKey(key, challenge); trust = SecureFrames.readPayload(in, session); return true;
        }
        FrameProtocol.Frame frame() throws Exception { return FrameProtocol.read(new ByteArrayInputStream(SecureFrames.readPayload(in, session))); }
        @Override public void close() throws IOException { socket.close(); }
    }
}
