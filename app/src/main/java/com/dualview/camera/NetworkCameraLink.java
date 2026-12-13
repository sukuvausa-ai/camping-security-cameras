package com.dualview.camera;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.*;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.Log;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.RejectedExecutionException;

/** Paired, encrypted LAN streams with service discovery and automatic reconnect. */
final class NetworkCameraLink implements AutoCloseable {
    static final int PORT = 52741;
    private static final int HANDSHAKE = 0x44564E34;
    interface Listener {
        void onStatus(String text, boolean connected);
        void onFrame(FrameProtocol.Frame frame);
        default void onPeerFound(String ip, String name, boolean paired) { }
        default void onIdentity(String id, String name) { }
        default void onSelectionRequested(int mode) { }
        default void onSelectionChanged(int mode, String text) { }
        default void onCapabilities(boolean bothSupported) { }
    }
    private final Context context;
    private final boolean sender;
    private final Listener listener;
    private final SharedPreferences prefs;
    private final String deviceId;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Object frames = new Object();
    private final byte[][] pending = new byte[2][];
    private byte[] pendingStatus;
    private final ExecutorService commands = Executors.newSingleThreadExecutor();
    private final ExecutorService viewers = new ThreadPoolExecutor(0, 4, 30, TimeUnit.SECONDS, new SynchronousQueue<>());
    private final Set<Socket> viewerSockets = ConcurrentHashMap.newKeySet();
    private String activeViewerId;
    private volatile DataOutputStream controlOutput;
    private volatile byte[] controlKey;
    private volatile int desiredMode = StreamControl.BOTH;
    private boolean targeted;
    private boolean localSender;
    private volatile boolean closed, connected, connecting;
    private volatile int generation;
    private ServerSocket server;
    private volatile Socket socket;
    private PeerDiscovery discovery;
    private String peerId, peerIp;
    private int peerPort = PORT;
    private long frameCount;
    private final ConnectivityManager networks;
    private final ConnectivityManager.NetworkCallback networkChanges = new ConnectivityManager.NetworkCallback() {
        @Override public void onLost(Network network) {
            if (localSender || (targeted && "127.0.0.1".equals(peerIp))) return;
            synchronized (NetworkCameraLink.this) {
                if (socket != null) try { socket.close(); } catch (IOException ignored) { }
                if (server != null) try { server.close(); } catch (IOException ignored) { }
            }
        }
        @Override public void onAvailable(Network network) { handler.post(() -> autoConnect()); }
    };

    NetworkCameraLink(Context context, boolean sender, Listener listener) {
        this.context = context;
        this.sender = sender;
        this.listener = listener;
        networks = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        prefs = context.getSharedPreferences("dualview_pairing", Context.MODE_PRIVATE);
        String savedId = prefs.getString("deviceId", null);
        if (savedId == null) {
            savedId = UUID.randomUUID().toString();
            prefs.edit().putString("deviceId", savedId).commit();
        }
        deviceId = savedId;
        peerId = prefs.getString("lastPeerId", "");
        peerIp = prefs.getString("lastPeerIp", "");
        networks.registerNetworkCallback(new NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), networkChanges);
    }

    boolean isConnected() { return !closed && connected; }
    String getPeerIp() { return peerIp == null ? "" : peerIp; }
    boolean hasPairedPeer() { return secret(peerId) != null; }
    void startReceivingPeer(String id, String ip, int port, int mode) {
        targeted = true;
        peerId = id;
        peerIp = ip;
        peerPort = port;
        desiredMode = mode;
        status(hasPairedPeer() ? "Connecting…" : "Pair this device once", false);
        handler.post(reconnect);
    }
    void updatePeerAddress(String ip, int port) { peerIp = ip; peerPort = port; autoConnect(); }
    void selectCamera(int mode) {
        if (mode < 0 || mode > 2 || closed) return;
        desiredMode = mode;
        sendSelection();
    }
    private void sendSelection() {
        if (closed) return;
        commands.execute(() -> {
            DataOutputStream out = controlOutput;
            byte[] key = controlKey;
            if (out == null || key == null || !isConnected()) return;
            try { SecureFrames.write(out, key, StreamControl.selection(desiredMode)); }
            catch (Exception error) { synchronized (this) { if (socket != null) try { socket.close(); } catch (IOException ignored) { } } }
        });
    }
    void reportSelection(int mode, String text) {
        try {
            byte[] payload = StreamControl.status(mode, text);
            synchronized (frames) { pendingStatus = payload; frames.notifyAll(); }
        } catch (IOException ignored) { }
    }
    void reportSelection(int mode, String text, boolean bothSupported) {
        try {
            byte[] payload = StreamControl.status(mode, text, bothSupported);
            synchronized (frames) { pendingStatus = payload; frames.notifyAll(); }
        } catch (IOException ignored) { }
    }
    private byte[] secret(String id) {
        String value = prefs.getString("peer_" + id, null);
        if (value == null) return null;
        try { byte[] key = Base64.decode(value, Base64.NO_WRAP); return key.length == 32 ? key : null; }
        catch (IllegalArgumentException invalid) { return null; }
    }
    private void remember(String id, byte[] secret) {
        prefs.edit().putString("peer_" + id, Base64.encodeToString(secret, Base64.NO_WRAP)).commit();
    }

    private static Network wifi(Context context) throws IOException {
        ConnectivityManager manager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        for (Network network : manager.getAllNetworks()) {
            NetworkCapabilities caps = manager.getNetworkCapabilities(network);
            if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return network;
        }
        throw new IOException("Connect this phone to Wi-Fi first");
    }
    private static String address(Context context, Network network) throws IOException {
        ConnectivityManager manager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        LinkProperties properties = manager.getLinkProperties(network);
        if (properties != null) for (LinkAddress link : properties.getLinkAddresses())
            if (link.getAddress() instanceof Inet4Address && !link.getAddress().isLoopbackAddress()) return link.getAddress().getHostAddress();
        throw new IOException("Wi-Fi has no local address");
    }

    private static void bindViewerSocket(Context context, Socket socket, InetAddress target) throws IOException {
        ConnectivityManager manager = context.getSystemService(ConnectivityManager.class);
        Network wifiFallback = null;
        for (Network network : manager.getAllNetworks()) {
            NetworkCapabilities caps = manager.getNetworkCapabilities(network);
            if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue;
            wifiFallback = network; LinkProperties properties = manager.getLinkProperties(network);
            if (properties != null) for (LinkAddress address : properties.getLinkAddresses()) {
                if (LanAddress.sameSubnet(address.getAddress(), address.getPrefixLength(), target)) { network.bindSocket(socket); return; }
            }
        }
        // A hotspot host may expose no TRANSPORT_WIFI Network. Bind its downstream
        // local interface instead of requiring a Wi-Fi client connection.
        Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
        while (interfaces != null && interfaces.hasMoreElements()) {
            NetworkInterface network = interfaces.nextElement(); if (!network.isUp() || network.isLoopback()) continue;
            for (InterfaceAddress address : network.getInterfaceAddresses()) {
                if (!(address.getAddress() instanceof Inet4Address)) continue;
                if (LanAddress.sameSubnet(address.getAddress(), address.getNetworkPrefixLength(), target)) {
                    socket.bind(new InetSocketAddress(address.getAddress(), 0)); return;
                }
            }
        }
        if (wifiFallback != null) { wifiFallback.bindSocket(socket); return; }
        throw new IOException("Connect to the camera Wi-Fi or turn on this phone's hotspot");
    }

    void startReceiving() {
        if (closed) return;
        status(hasPairedPeer() ? "Finding your paired phone…" : "Searching Wi-Fi for the sharing phone…", false);
        discovery = new PeerDiscovery(context);
        discovery.discover((id, name, ip, port) -> handler.post(() -> {
            if (closed || id.equals(deviceId)) return;
            boolean paired = secret(id) != null;
            Log.i("DualViewNet", "DNS-SD found " + name + ", paired=" + paired);
            // Once paired, an unrelated nearby phone never takes over the saved connection.
            if (hasPairedPeer() && !id.equals(peerId)) return;
            peerIp = ip;
            peerPort = port;
            if (paired) {
                peerId = id;
                prefs.edit().putString("lastPeerIp", ip).apply();
            }
            listener.onPeerFound(ip, name, paired);
            if (!paired && !connected && !connecting) status("Found " + name + ". Tap Pair phone once.", false);
            autoConnect();
        }));
        handler.post(reconnect);
    }

    private final Runnable reconnect = new Runnable() {
        @Override public void run() {
            if (closed) return;
            autoConnect();
            handler.postDelayed(this, 2000);
        }
    };
    private void autoConnect() {
        if (sender) return;
        if (!closed && !connected && !connecting && hasPairedPeer() && peerIp != null && !peerIp.isEmpty())
            connectInternal(peerIp, peerPort, null, peerId);
    }

    void startSharing() {
        startSharing(false);
    }
    void startSharing(boolean localOnly) {
        localSender = localOnly;
        int token = generation;
        new Thread(() -> {
            while (!closed && token == generation) {
                PeerDiscovery announcement = null;
                ServerSocket listening = null;
                try {
                    String ip = localOnly ? "127.0.0.1" : address(context, wifi(context));
                    String code = String.format(Locale.US, "%06d", new SecureRandom().nextInt(1000000));
                    byte[] salt = SecureFrames.random(16);
                    byte[] pinKey = SecureFrames.key(code, salt);
                    listening = new ServerSocket();
                    listening.setReuseAddress(true);
                    listening.bind(new InetSocketAddress(ip, PORT));
                    listening.setSoTimeout(1500);
                    synchronized (this) {
                        if (closed || token != generation) { listening.close(); return; }
                        server = listening;
                    }
                    if (!localOnly) {
                        announcement = new PeerDiscovery(context);
                        announcement.advertise(deviceId, PORT);
                    }
                    String info = "Address: " + ip + "    Code: " + code;
                    status(info + "\nPaired phones connect automatically.", false);
                    PairingWindow attempts = new PairingWindow();
                    while (!closed && token == generation) {
                        Socket client;
                        try { client = listening.accept(); }
                        catch (SocketTimeoutException timeout) {
                            if (!localOnly && !ip.equals(address(context, wifi(context)))) throw new IOException("Wi-Fi address changed");
                            continue;
                        }
                        viewerSockets.add(client);
                        try { viewers.execute(() -> serveViewer(client, salt, pinKey, info, token, attempts)); }
                        catch (RejectedExecutionException busy) {
                            viewerSockets.remove(client);
                            client.close();
                        }
                    }
                } catch (Exception e) {
                    if (!closed) status("Waiting for Wi-Fi. Will reconnect automatically.", false);
                } finally {
                    for (Socket client : viewerSockets) try { client.close(); } catch (IOException ignored) { }
                    if (announcement != null) announcement.close();
                    if (listening != null) try { listening.close(); } catch (IOException ignored) { }
                }
                if (!closed) try { Thread.sleep(1500); } catch (InterruptedException stopped) { return; }
            }
        }, "wifi-camera-server").start();
    }

    private static final class PairingWindow {
        private int failures;
        private long start = System.currentTimeMillis();
        synchronized boolean allowed() {
            if (System.currentTimeMillis() - start > 60000) { start = System.currentTimeMillis(); failures = 0; }
            return failures < 5;
        }
        synchronized void failed() { failures++; }
    }

    private void serveViewer(Socket remote, byte[] salt, byte[] pinKey, String info, int token, PairingWindow attempts) {
        try (remote) {
            if (!attempts.allowed()) return;
            remote.setSoTimeout(5000);
            remote.setTcpNoDelay(true);
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(remote.getOutputStream(), 65536));
            DataInputStream in = new DataInputStream(remote.getInputStream());
            byte[] challenge = SecureFrames.random(32);
            out.writeInt(HANDSHAKE); out.writeUTF(deviceId); out.writeUTF(DeviceIdentity.name(context));
            out.write(salt); out.write(challenge); out.flush();
            String clientId = in.readUTF();
            if (!clientId.matches("[a-zA-Z0-9-]{1,64}")) throw new IOException("Invalid peer identity");
            int method = in.readUnsignedByte();
            byte[] key = method == 0 ? pinKey : method == 1 ? secret(clientId) : null;
            byte[] proof = new byte[32]; in.readFully(proof);
            boolean authenticated = key != null && MessageDigest.isEqual(proof, SecureFrames.proof(key, challenge));
            if (!authenticated) attempts.failed();
            byte[] session = authenticated ? SecureFrames.sessionKey(key, challenge) : null;
            synchronized (this) {
                if (closed || token != generation) return;
                // Only an explicit code pairing may replace a different active display.
                // Its old remembered viewer cannot immediately take the stream back.
                boolean accepted = authenticated && (!connected || method == 0 || clientId.equals(activeViewerId));
                out.writeBoolean(accepted); out.flush();
                if (!accepted) return;
                byte[] trusted = secret(clientId);
                if (trusted == null) { trusted = SecureFrames.random(32); remember(clientId, trusted); }
                SecureFrames.write(out, session, trusted);
                Socket previous = socket;
                socket = remote; activeViewerId = clientId; connected = true;
                synchronized (frames) { pending[0] = null; pending[1] = null; pendingStatus = null; frames.notifyAll(); }
                if (previous != null && previous != remote) try { previous.close(); } catch (IOException ignored) { }
                status("Connected • camera controlled by your viewer\n" + info, true);
            }
            remote.setSoTimeout(0);
            new Thread(() -> {
                try {
                    while (!closed && socket == remote && !remote.isClosed()) {
                        int mode = StreamControl.readSelection(SecureFrames.readPayload(in, session));
                        synchronized (NetworkCameraLink.this) {
                            if (!closed && socket == remote) listener.onSelectionRequested(mode);
                        }
                    }
                } catch (Exception disconnected) {
                    try { remote.close(); } catch (IOException ignored) { }
                    synchronized (frames) { frames.notifyAll(); }
                }
            }, "camera-command-reader").start();
            sendLoop(remote, out, session, token);
        } catch (Exception e) {
            if (!closed) Log.i("DualViewNet", "Viewer disconnected: " + e.getClass().getSimpleName());
        } finally {
            viewerSockets.remove(remote);
            synchronized (this) {
                if (socket == remote) {
                    connected = false; socket = null; activeViewerId = null;
                    synchronized (frames) { pending[0] = null; pending[1] = null; pendingStatus = null; frames.notifyAll(); }
                    if (!closed && token == generation) status(info + "\nWaiting for your paired phone…", false);
                }
            }
        }
    }

    void connect(String ip, String code) {
        disconnect();
        connectInternal(ip, targeted ? peerPort : PORT, code, targeted ? peerId : null);
    }

    private synchronized void connectInternal(String ip, int port, String code, String expectedPeer) {
        if (closed || connecting || connected) return;
        connecting = true;
        int token = generation;
        status(code == null ? "Reconnecting to your paired phone…" : "Pairing phones…", false);
        new Thread(() -> {
            Socket remote = new Socket();
            try {
                if (!validAddress(ip) || (code != null && !code.matches("[0-9]{6}"))) throw new IOException("Check address and six-digit code");
                boolean loopback = InetAddress.getByName(ip).isLoopbackAddress();
                // Loopback supports local diagnostics; discovered camera addresses use Wi-Fi.
                if (!loopback) bindViewerSocket(context, remote, InetAddress.getByName(ip));
                synchronized (this) {
                    if (closed || token != generation) return;
                    socket = remote;
                }
                remote.connect(new InetSocketAddress(ip, port), 4000);
                remote.setTcpNoDelay(true);
                remote.setSoTimeout(8000);
                DataInputStream in = new DataInputStream(new BufferedInputStream(remote.getInputStream(), 65536));
                DataOutputStream out = new DataOutputStream(remote.getOutputStream());
                if (in.readInt() != HANDSHAKE) throw new IOException("Update Camping Security Cameras on both phones");
                String serverId = in.readUTF();
                String serverName = in.readUTF();
                if (!serverId.matches("[a-zA-Z0-9-]{1,64}")) throw new IOException("Invalid phone identity");
                if (expectedPeer != null && !expectedPeer.equals(serverId)) throw new IOException("Waiting for your paired phone");
                byte[] salt = new byte[16], challenge = new byte[32];
                in.readFully(salt);
                in.readFully(challenge);
                byte[] key = code == null ? secret(serverId) : SecureFrames.key(code, salt);
                if (key == null) throw new IOException("Pair this phone once first");
                out.writeUTF(deviceId);
                out.writeByte(code == null ? 1 : 0);
                out.write(SecureFrames.proof(key, challenge));
                out.flush();
                if (!in.readBoolean()) throw new IOException(code == null ? "Pairing was reset on the other phone" : "Wrong pairing code");
                byte[] session = SecureFrames.sessionKey(key, challenge);
                byte[] trusted = SecureFrames.readPayload(in, session);
                if (trusted.length != 32) throw new IOException("Invalid pairing response");
                if (code == null && !MessageDigest.isEqual(trusted, key)) throw new IOException("Phone identity changed; pair again");
                if (closed || token != generation) return;
                remember(serverId, trusted);
                Log.i("DualViewNet", code == null ? "Authenticated remembered phone" : "Initial pairing complete");
                synchronized (this) {
                    if (closed || token != generation) return;
                    peerId = serverId;
                    peerIp = ip;
                    peerPort = port;
                    connected = true;
                    controlOutput = out;
                    controlKey = session;
                }
                if (!targeted) prefs.edit().putString("lastPeerId", serverId).putString("lastPeerIp", ip).apply();
                listener.onIdentity(serverId, serverName);
                status("Connected automatically over Wi-Fi", true);
                sendSelection();
                while (!closed && token == generation) {
                    byte[] payload = SecureFrames.readPayload(in, session);
                    if (payload.length > 0 && payload[0] == 0x53) {
                        StreamControl.Status reply = StreamControl.readStatus(payload);
                        if (!closed && token == generation) {
                            if (reply.bothSupported != null) listener.onCapabilities(reply.bothSupported);
                            listener.onSelectionChanged(reply.mode, reply.text);
                        }
                        continue;
                    }
                    FrameProtocol.Frame frame = FrameProtocol.read(new ByteArrayInputStream(payload));
                    if (++frameCount % 100 == 1) Log.i("DualViewNet", "Received frame " + frameCount + " camera=" + frame.camera);
                    if (!closed && token == generation) listener.onFrame(frame);
                }
            } catch (Exception e) {
                if (!closed && token == generation) {
                    connected = false;
                    status(code != null ? "Cannot pair: " + e.getMessage() + ". Tap Pair phone."
                        : "Connection lost. Reconnecting automatically…", false);
                }
            } finally {
                try { remote.close(); } catch (IOException ignored) { }
                synchronized (this) {
                    if (socket == remote) { socket = null; controlOutput = null; controlKey = null; }
                    if (token == generation) connecting = false;
                }
            }
        }, "wifi-camera-receiver").start();
    }

    static boolean validAddress(String ip) {
        if (ip == null || !ip.matches("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}")) return false;
        for (String part : ip.split("\\.")) if (Integer.parseInt(part) > 255) return false;
        return true;
    }

    void offer(int camera, int rotation, byte[] jpeg) throws IOException {
        if (!isConnected()) return;
        byte[] packet = FrameProtocol.encode(camera, rotation, jpeg);
        synchronized (frames) { pending[camera] = packet; frames.notifyAll(); }
    }
    private void sendLoop(Socket remote, DataOutputStream out, byte[] key, int token) throws Exception {
        int next = 0;
        while (!closed && connected && socket == remote && !remote.isClosed() && token == generation) {
            byte[] packet;
            synchronized (frames) {
                while (pending[0] == null && pending[1] == null && pendingStatus == null && !closed && connected && socket == remote && !remote.isClosed() && token == generation) frames.wait(1000);
                if (closed || !connected || socket != remote || remote.isClosed() || token != generation) return;
                if (pendingStatus != null) {
                    packet = pendingStatus;
                    pendingStatus = null;
                } else {
                int index = pending[next] != null ? next : 1 - next;
                packet = pending[index];
                pending[index] = null;
                next = 1 - index;
                }
            }
            if (packet != null) SecureFrames.write(out, key, packet);
        }
    }
    private void status(String text, boolean ready) { if (!closed) listener.onStatus(text, ready); }
    private synchronized void disconnect() {
        generation++;
        connected = false;
        connecting = false;
        controlOutput = null;
        controlKey = null;
        if (socket != null) { try { socket.close(); } catch (IOException ignored) { } socket = null; }
        synchronized (frames) { pending[0] = null; pending[1] = null; pendingStatus = null; frames.notifyAll(); }
    }
    @Override public synchronized void close() {
        closed = true;
        commands.shutdownNow();
        viewers.shutdownNow();
        for (Socket client : viewerSockets) try { client.close(); } catch (IOException ignored) { }
        handler.removeCallbacksAndMessages(null);
        try { networks.unregisterNetworkCallback(networkChanges); } catch (RuntimeException ignored) { }
        if (discovery != null) discovery.close();
        disconnect();
        if (server != null) { try { server.close(); } catch (IOException ignored) { } server = null; }
    }
}
