package com.dualview.camera;

import android.content.Context;
import android.net.*;
import android.os.*;
import java.net.*;
import java.util.*;

/** Unicast announcements reach the hotspot host even when mDNS isn't relayed. */
final class HotspotDiscovery implements AutoCloseable {
    private final ConnectivityManager networks;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private volatile boolean closed;
    private volatile DatagramSocket socket;
    private Thread worker;
    HotspotDiscovery(Context context) { networks = context.getSystemService(ConnectivityManager.class); }
    void listen(PeerDiscovery.Listener listener) {
        worker = new Thread(() -> {
            while (!closed) {
                try (DatagramSocket receiver = new DatagramSocket(null)) {
                    receiver.setReuseAddress(true); receiver.bind(new InetSocketAddress(LanBeacon.PORT)); receiver.setSoTimeout(1500); socket = receiver;
                    while (!closed) {
                        byte[] bytes = new byte[LanBeacon.MAX_BYTES + 1]; DatagramPacket packet = new DatagramPacket(bytes, bytes.length);
                        try {
                            receiver.receive(packet);
                            if (!(packet.getAddress() instanceof Inet4Address) || packet.getAddress().isAnyLocalAddress()) continue;
                            LanBeacon beacon = LanBeacon.decode(bytes, packet.getLength()); String ip = packet.getAddress().getHostAddress();
                            handler.post(() -> { if (!closed) listener.onPeer(beacon.id, beacon.name, ip, beacon.port); });
                        } catch (SocketTimeoutException timeout) { }
                        catch (java.io.IOException invalid) { if (receiver.isClosed()) break; }
                    }
                } catch (java.io.IOException unavailable) { }
                pause();
            }
        }, "campsite-discovery"); worker.start();
    }
    void advertise(String id, String name, int port) {
        worker = new Thread(() -> {
            while (!closed) {
                for (Network network : networks.getAllNetworks()) {
                    NetworkCapabilities caps = networks.getNetworkCapabilities(network);
                    if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue;
                    LinkProperties properties = networks.getLinkProperties(network); if (properties == null) continue;
                    for (LinkAddress address : properties.getLinkAddresses()) {
                        if (!(address.getAddress() instanceof Inet4Address) || address.getAddress().isLoopbackAddress()) continue;
                        try (DatagramSocket sender = new DatagramSocket(new InetSocketAddress(address.getAddress(), 0))) {
                            socket = sender; network.bindSocket(sender); sender.setBroadcast(true);
                            byte[] packet = new LanBeacon(id, name.length() > 80 ? name.substring(0, 80) : name, port).encode();
                            Set<InetAddress> targets = new HashSet<>();
                            for (RouteInfo route : properties.getRoutes()) if (route.getGateway() instanceof Inet4Address && !route.getGateway().isAnyLocalAddress()) targets.add(route.getGateway());
                            byte[] broadcast = address.getAddress().getAddress().clone(); int prefix = address.getPrefixLength();
                            for (int bit = prefix; bit < 32; bit++) broadcast[bit / 8] |= (byte) (1 << (7 - bit % 8));
                            targets.add(InetAddress.getByAddress(broadcast));
                            for (InetAddress target : targets) try { sender.send(new DatagramPacket(packet, packet.length, target, LanBeacon.PORT)); } catch (java.io.IOException ignored) { }
                        } catch (java.io.IOException unavailable) { }
                    }
                }
                pause();
            }
        }, "campsite-announcement"); worker.start();
    }
    private void pause() { try { Thread.sleep(2000); } catch (InterruptedException ignored) { } }
    @Override public void close() {
        closed = true; handler.removeCallbacksAndMessages(null);
        if (socket != null) socket.close(); if (worker != null) worker.interrupt();
    }
}
