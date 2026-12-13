package com.dualview.camera;

import java.net.InetAddress;
import org.junit.Test;
import static org.junit.Assert.*;

public class LanAddressTest {
    @Test public void matchesHotspotClientSubnet() throws Exception { assertTrue(LanAddress.sameSubnet(InetAddress.getByName("192.168.43.1"), 24, InetAddress.getByName("192.168.43.75"))); }
    @Test public void rejectsDifferentNetwork() throws Exception { assertFalse(LanAddress.sameSubnet(InetAddress.getByName("192.168.1.2"), 24, InetAddress.getByName("192.168.43.75"))); }
    @Test public void handlesNonBytePrefix() throws Exception {
        assertTrue(LanAddress.sameSubnet(InetAddress.getByName("192.168.42.1"), 23, InetAddress.getByName("192.168.43.75")));
        assertFalse(LanAddress.sameSubnet(InetAddress.getByName("192.168.42.1"), 23, InetAddress.getByName("192.168.44.75")));
    }
    @Test public void rejectsInvalidPrefixOrFamily() throws Exception {
        InetAddress a = InetAddress.getByName("192.168.43.1");
        assertFalse(LanAddress.sameSubnet(a, -1, a)); assertFalse(LanAddress.sameSubnet(a, 33, a));
        assertFalse(LanAddress.sameSubnet(a, 24, InetAddress.getByName("::1")));
    }
}
