package com.dualview.camera;

import java.io.IOException;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class LanBeaconTest {
    @Test public void roundTripKeepsUnicodePositionNameAndPort() throws Exception {
        byte[] packet = new LanBeacon("camera-123", "Tent · North", 52741).encode();
        LanBeacon value = LanBeacon.decode(packet, packet.length);
        assertEquals("camera-123", value.id); assertEquals("Tent · North", value.name); assertEquals(52741, value.port);
    }
    @Test public void rejectsEveryTruncation() throws Exception {
        byte[] packet = new LanBeacon("camera-123", "Entrance", 52741).encode();
        for (int length = 0; length < packet.length; length++) {
            try { LanBeacon.decode(packet, length); fail("Accepted truncated packet " + length); } catch (IOException expected) { }
        }
    }
    @Test(expected = IOException.class) public void rejectsWrongProtocol() throws Exception {
        byte[] packet = new LanBeacon("camera-123", "Entrance", 52741).encode(); packet[0] = 0; LanBeacon.decode(packet, packet.length);
    }
    @Test(expected = IOException.class) public void rejectsTrailingData() throws Exception {
        byte[] packet = new LanBeacon("camera-123", "Entrance", 52741).encode(); packet = Arrays.copyOf(packet, packet.length + 1); LanBeacon.decode(packet, packet.length);
    }
    @Test(expected = IOException.class) public void rejectsOversizeDatagram() throws Exception { LanBeacon.decode(new byte[513], 513); }
    @Test(expected = IOException.class) public void rejectsInvalidIdentity() throws Exception { new LanBeacon("../camera", "Entrance", 52741); }
    @Test(expected = IOException.class) public void rejectsInvalidPort() throws Exception { new LanBeacon("camera", "Entrance", 0); }
}
