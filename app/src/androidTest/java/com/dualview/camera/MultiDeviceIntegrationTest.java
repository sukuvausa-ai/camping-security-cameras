package com.dualview.camera;

import android.content.Context;
import android.content.SharedPreferences;
import android.app.Instrumentation;
import android.os.SystemClock;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.util.Base64;
import android.view.*;
import android.widget.*;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

/** Real encrypted sockets and rendering, using two isolated synthetic camera sources. */
@RunWith(AndroidJUnit4.class)
public class MultiDeviceIntegrationTest {
    interface Check { boolean ok(); }
    private void await(Check condition) throws Exception {
        long until = System.currentTimeMillis() + 15000;
        while (System.currentTimeMillis() < until) { if (condition.ok()) return; Thread.sleep(100); }
        fail("Timed out waiting for independent camera streams");
    }

    @Test public void firstPinPairingThenAutomaticTrustedReconnect() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Fixture fixture = new Fixture("First pairing fixture", Color.CYAN, Color.MAGENTA);
        AtomicInteger received = new AtomicInteger();
        NetworkCameraLink[] receiver = new NetworkCameraLink[1];
        try {
            fixture.start();
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                receiver[0] = new NetworkCameraLink(context, false, new NetworkCameraLink.Listener() {
                    @Override public void onStatus(String text, boolean connected) { }
                    @Override public void onFrame(FrameProtocol.Frame frame) { received.incrementAndGet(); }
                });
                receiver[0].startReceivingPeer(fixture.id, "127.0.0.1", fixture.port(), 0);
                receiver[0].connect("127.0.0.1", "123456");
            });
            await(() -> fixture.connections.get() == 1 && received.get() > 3);
            int before = received.get(); fixture.dropClient();
            await(() -> fixture.connections.get() > 1 && received.get() > before + 3);
        } finally {
            if (receiver[0] != null) InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> receiver[0].close());
            fixture.close();
            context.getSharedPreferences("dualview_pairing", Context.MODE_PRIVATE).edit().remove("peer_" + fixture.id).commit();
        }
    }

    static final class Fixture implements AutoCloseable {
        final String id = UUID.randomUUID().toString(), name;
        final byte[] key = SecureFrames.random(32);
        final byte[][] jpeg = new byte[2][];
        final AtomicInteger mode = new AtomicInteger(), connections = new AtomicInteger(), sent = new AtomicInteger();
        final ServerSocket server;
        volatile Socket client;
        volatile boolean closed;
        NsdManager nsd;
        NsdManager.RegistrationListener registration;
        Fixture(String name, int rear, int front) throws Exception {
            this.name = name; server = new ServerSocket(0, 1);
            int[] colors = {rear, front};
            for (int camera = 0; camera < 2; camera++) {
                Bitmap image = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888); image.eraseColor(colors[camera]);
                ByteArrayOutputStream bytes = new ByteArrayOutputStream(); image.compress(Bitmap.CompressFormat.JPEG, 90, bytes); jpeg[camera] = bytes.toByteArray(); image.recycle();
            }
        }
        int port() { return server.getLocalPort(); }
        void advertise(Context context) throws Exception {
            nsd = (NsdManager) context.getSystemService(Context.NSD_SERVICE);
            CountDownLatch ready = new CountDownLatch(1); AtomicInteger error = new AtomicInteger();
            NsdServiceInfo service = new NsdServiceInfo(); service.setServiceType(PeerDiscovery.TYPE);
            service.setServiceName("DualView-Integration-" + id.substring(0, 8)); service.setPort(port());
            service.setAttribute("id", id); service.setAttribute("model", name); service.setAttribute("version", "4");
            registration = new NsdManager.RegistrationListener() {
                @Override public void onServiceRegistered(NsdServiceInfo info) { ready.countDown(); }
                @Override public void onRegistrationFailed(NsdServiceInfo info, int value) { error.set(value); ready.countDown(); }
                @Override public void onServiceUnregistered(NsdServiceInfo info) { }
                @Override public void onUnregistrationFailed(NsdServiceInfo info, int value) { }
            };
            nsd.registerService(service, NsdManager.PROTOCOL_DNS_SD, registration);
            assertTrue("Fixture discovery registration timed out", ready.await(10, TimeUnit.SECONDS));
            assertEquals("Fixture discovery registration failed", 0, error.get());
        }
        void start() {
            new Thread(() -> {
                while (!closed) try (Socket socket = server.accept()) {
                    client = socket; socket.setSoTimeout(5000);
                    DataInputStream in = new DataInputStream(socket.getInputStream()); DataOutputStream out = new DataOutputStream(socket.getOutputStream());
                    byte[] salt = SecureFrames.random(16), challenge = SecureFrames.random(32);
                    out.writeInt(0x44564E34); out.writeUTF(id); out.writeUTF(name); out.write(salt); out.write(challenge); out.flush();
                    in.readUTF(); int method = in.readUnsignedByte();
                    byte[] authentication = method == 0 ? SecureFrames.key("123456", salt) : key;
                    byte[] proof = new byte[32]; in.readFully(proof);
                    if (!MessageDigest.isEqual(proof, SecureFrames.proof(authentication, challenge))) throw new IOException("Wrong fixture key");
                    out.writeBoolean(true); out.flush(); byte[] session = SecureFrames.sessionKey(authentication, challenge); SecureFrames.write(out, session, key);
                    connections.incrementAndGet(); socket.setSoTimeout(0); AtomicBoolean changed = new AtomicBoolean();
                    Thread controls = new Thread(() -> {
                        try { while (!closed && !socket.isClosed()) { mode.set(StreamControl.readSelection(SecureFrames.readPayload(in, session))); changed.set(true); } }
                        catch (Exception done) { }
                    }); controls.setDaemon(true); controls.start();
                    while (!closed && !socket.isClosed()) {
                        int selected = mode.get();
                        if (changed.getAndSet(false)) SecureFrames.write(out, session, StreamControl.status(selected, StreamControl.label(selected)));
                        for (int camera = 0; camera < 2; camera++) if (selected == 2 || selected == camera) {
                            SecureFrames.write(out, session, FrameProtocol.encode(camera, 0, jpeg[camera])); sent.incrementAndGet();
                        }
                        Thread.sleep(80);
                    }
                } catch (Exception ignored) { }
            }, "camera-integration-fixture").start();
        }
        void dropClient() throws Exception { if (client != null) client.close(); }
        @Override public void close() throws Exception {
            closed = true;
            if (nsd != null && registration != null) try { nsd.unregisterService(registration); } catch (RuntimeException ignored) { }
            server.close(); dropClient();
        }
    }
}
