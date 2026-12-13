package com.dualview.camera;

import java.net.InetAddress;

final class LanAddress {
    static boolean sameSubnet(InetAddress local, int prefix, InetAddress target) {
        byte[] a = local.getAddress(), b = target.getAddress();
        if (a.length != b.length || prefix < 0 || prefix > a.length * 8) return false;
        for (int bit = 0; bit < prefix; bit++) {
            int mask = 1 << (7 - bit % 8);
            if ((a[bit / 8] & mask) != (b[bit / 8] & mask)) return false;
        }
        return true;
    }
}
