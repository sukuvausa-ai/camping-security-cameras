package com.dualview.camera;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.nio.charset.StandardCharsets;
import java.net.InetAddress;
import java.net.Inet4Address;
import java.util.Collections;
import java.util.List;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/** Android DNS-SD supplies current addresses; no subnet scans or location permission. */
final class PeerDiscovery implements AutoCloseable {
    static final String TYPE = "_dualview._tcp.";
    interface Listener { void onPeer(String id, String name, String ip, int port); }
    private final NsdManager manager;
    private final String displayName;
    private final HotspotDiscovery hotspot;
    private volatile boolean closed;
    private NsdManager.RegistrationListener registration;
    private NsdManager.DiscoveryListener discovery;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayDeque<NsdServiceInfo> pending = new ArrayDeque<>();
    private final Set<String> queued = new HashSet<>();
    private boolean resolving;

    PeerDiscovery(Context context) {
        manager = (NsdManager) context.getSystemService(Context.NSD_SERVICE);
        displayName = DeviceIdentity.name(context);
        hotspot = new HotspotDiscovery(context);
    }

    void advertise(String id, int port) {
        hotspot.advertise(id, displayName, port);
        NsdServiceInfo info = new NsdServiceInfo();
        info.setServiceType(TYPE);
        String shortName = displayName.replaceAll("[^a-zA-Z0-9-]", "-");
        if (shortName.length() > 24) shortName = shortName.substring(0, 24);
        info.setServiceName("DualView-" + shortName + "-" + id.substring(0, 8));
        info.setPort(port);
        info.setAttribute("id", id);
        info.setAttribute("model", displayName);
        info.setAttribute("version", "4");
        registration = new NsdManager.RegistrationListener() {
            @Override public void onServiceRegistered(NsdServiceInfo value) {
                if (closed) try { manager.unregisterService(this); } catch (RuntimeException ignored) { }
            }
            @Override public void onRegistrationFailed(NsdServiceInfo value, int error) { }
            @Override public void onServiceUnregistered(NsdServiceInfo value) { }
            @Override public void onUnregistrationFailed(NsdServiceInfo value, int error) { }
        };
        try { manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, registration); } catch (RuntimeException unavailable) { }
    }

    void discover(Listener listener) {
        hotspot.listen(listener);
        discovery = new NsdManager.DiscoveryListener() {
            @Override public void onDiscoveryStarted(String type) { }
            @Override public void onDiscoveryStopped(String type) { }
            @Override public void onStartDiscoveryFailed(String type, int error) { }
            @Override public void onStopDiscoveryFailed(String type, int error) { }
            @Override public void onServiceLost(NsdServiceInfo value) { }
            @Override public void onServiceFound(NsdServiceInfo value) {
                if (closed || !value.getServiceName().startsWith("DualView-")) return;
                handler.post(() -> {
                    if (closed || !queued.add(value.getServiceName())) return;
                    pending.add(value);
                    resolveNext(listener);
                });
            }
        };
        try { manager.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, discovery); } catch (RuntimeException unavailable) { }
    }

    private void resolveNext(Listener listener) {
        // Older NSD implementations allow only one outstanding resolve request.
        if (closed || resolving || pending.isEmpty()) return;
        NsdServiceInfo value = pending.removeFirst();
        resolving = true;
        try {
            manager.resolveService(value, new NsdManager.ResolveListener() {
                @Override public void onResolveFailed(NsdServiceInfo service, int error) {
                    handler.post(() -> resolved(value, listener));
                }
                @Override public void onServiceResolved(NsdServiceInfo service) {
                    handler.post(() -> {
                        try {
                        if (closed) return;
                        byte[] id = service.getAttributes().get("id");
                        byte[] model = service.getAttributes().get("model");
                        if (id == null) return;
                        List<InetAddress> addresses = Build.VERSION.SDK_INT >= 34
                            ? service.getHostAddresses() : service.getHost() == null
                            ? Collections.emptyList() : Collections.singletonList(service.getHost());
                        String ip = null;
                        for (InetAddress address : addresses) if (address instanceof Inet4Address) { ip = address.getHostAddress(); break; }
                        if (ip == null) return;
                        listener.onPeer(new String(id, StandardCharsets.UTF_8),
                            model == null ? service.getServiceName() : new String(model, StandardCharsets.UTF_8), ip, service.getPort());
                        } finally { resolved(value, listener); }
                    });
                }
            });
        } catch (RuntimeException error) { resolved(value, listener); }
    }

    private void resolved(NsdServiceInfo service, Listener listener) {
        queued.remove(service.getServiceName());
        resolving = false;
        handler.post(() -> resolveNext(listener));
    }

    @Override public void close() {
        closed = true;
        hotspot.close();
        handler.removeCallbacksAndMessages(null);
        pending.clear(); queued.clear();
        if (discovery != null) try { manager.stopServiceDiscovery(discovery); } catch (RuntimeException ignored) { }
        if (registration != null) try { manager.unregisterService(registration); } catch (RuntimeException ignored) { }
    }
}
