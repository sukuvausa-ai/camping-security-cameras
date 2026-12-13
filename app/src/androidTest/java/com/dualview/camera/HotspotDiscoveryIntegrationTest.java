package com.dualview.camera;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.net.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;
import static org.junit.Assume.assumeNotNull;

@RunWith(AndroidJUnit4.class)
public class HotspotDiscoveryIntegrationTest {
    @Test public void receivesUdpAnnouncementWithoutNsd() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        HotspotDiscovery listener = new HotspotDiscovery(context); CountDownLatch received = new CountDownLatch(1);
        try {
            listener.listen((id, name, ip, port) -> { if (id.equals("udp-fixture") && name.equals("Tent") && port == 52741) received.countDown(); });
            byte[] bytes = new LanBeacon("udp-fixture", "Tent", 52741).encode();
            try (DatagramSocket sender = new DatagramSocket()) {
                for (int attempt = 0; attempt < 5 && received.getCount() > 0; attempt++) {
                    sender.send(new DatagramPacket(bytes, bytes.length, InetAddress.getByName("127.0.0.1"), LanBeacon.PORT)); received.await(200, TimeUnit.MILLISECONDS);
                }
            }
            assertTrue("UDP discovery did not deliver the source", received.await(5, TimeUnit.SECONDS));
        } finally { listener.close(); }
    }
    @Test public void receivesPhysicalCameraAtHotspotGateway() throws Exception {
        String expected = InstrumentationRegistry.getArguments().getString("expectedPeerId"); assumeNotNull(expected);
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        HotspotDiscovery listener = new HotspotDiscovery(context); CountDownLatch received = new CountDownLatch(1);
        AtomicReference<String> sourceIp = new AtomicReference<>();
        try {
            listener.listen((id, name, ip, port) -> { if (expected.equals(id)) { sourceIp.set(ip); received.countDown(); } });
            assertTrue("Hotspot host did not receive the real camera announcement", received.await(12, TimeUnit.SECONDS));
            assertFalse("Must cross the physical Wi-Fi link", InetAddress.getByName(sourceIp.get()).isLoopbackAddress());
        } finally { listener.close(); }
    }
}
