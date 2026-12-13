package com.dualview.camera;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import java.util.*;

/** Discover/pair devices here; the dashboard contains only explicitly selected feeds. */
public class CameraSelectionActivity extends ComponentActivity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, DeviceRow> rows = new LinkedHashMap<>();
    private Set<String> draft;
    private LinearLayout list;
    private TextView empty;
    private Button done;
    private PeerDiscovery discovery;
    private boolean active;
    private int generation;
    private SwipeRefreshLayout refresh;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state); draft = state == null ? ViewerCatalog.selected(this) : new HashSet<>(state.getStringArrayList("draft"));
        LinearLayout root = Ui.root(this), header = new LinearLayout(this); header.setGravity(Gravity.CENTER_VERTICAL);
        Button back = Ui.button(this, "Dashboard", false); back.setOnClickListener(v -> finish());
        header.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 104), Ui.dp(this, 48)));
        TextView title = Ui.text(this, "Select cameras", 23, 0xFFFFFFFF); title.setPadding(Ui.dp(this, 12), 0, 0, 0); header.addView(title); root.addView(header);
        TextView hint = Ui.text(this, "Pair devices once. Choose Rear, Front, or both. Rename each feed by its place or direction.", 14, Ui.MUTED);
        hint.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 12)); root.addView(hint);
        ScrollView scroll = new ScrollView(this); list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); scroll.addView(list);
        refresh = new SwipeRefreshLayout(this); refresh.setColorSchemeColors(Ui.ACCENT); refresh.setProgressBackgroundColorSchemeColor(Ui.PANEL);
        refresh.setOnChildScrollUpCallback((p, c) -> scroll.canScrollVertically(-1)); refresh.setOnRefreshListener(() -> { reload(); handler.postDelayed(() -> { if (active) refresh.setRefreshing(false); }, 2500); });
        refresh.setContentDescription("Pull down to discover camera devices"); refresh.addView(scroll); root.addView(refresh, new LinearLayout.LayoutParams(-1, 0, 1));
        done = Ui.button(this, "", true); done.setOnClickListener(v -> {
            for (String feed : draft) {
                DeviceRow row = rows.get(ViewerCatalog.device(feed));
                if (row == null || !row.link.hasPairedPeer()) { Toast.makeText(this, "Pair the selected device first", Toast.LENGTH_LONG).show(); return; }
                if (row.bothSupported == Boolean.FALSE && draft.contains(ViewerCatalog.feed(row.id, 0)) && draft.contains(ViewerCatalog.feed(row.id, 1))) {
                    Toast.makeText(this, "Choose Rear or Front on " + row.name + "; both cannot run together", Toast.LENGTH_LONG).show(); return;
                }
            }
            ViewerCatalog.select(this, draft); finish();
        });
        root.addView(done, new LinearLayout.LayoutParams(-1, Ui.dp(this, 56))); updateCount(); setContentView(root);
    }
    private void updateCount() { done.setText("Show selected cameras (" + draft.size() + ")"); Ui.updateIcon(done); }
    @Override protected void onStart() { super.onStart(); active = true; stopService(new Intent(this, CameraSharingService.class)); reload(); }
    private void reload() {
        int token = ++generation; close(); rows.clear(); list.removeAllViews();
        empty = Ui.text(this, "Searching for cameras on your hotspot or Wi-Fi…\n\nOn each camera phone, open the app and choose Camera.", 16, Ui.MUTED); empty.setPadding(0, Ui.dp(this, 28), 0, 0); list.addView(empty);
        List<String> ids = new ArrayList<>(ViewerCatalog.prefs(this).getStringSet("devices", Collections.emptySet()));
        ids.sort(Comparator.comparing(id -> ViewerCatalog.deviceName(this, id), String.CASE_INSENSITIVE_ORDER));
        for (String id : ids) addPeer(id, ViewerCatalog.deviceName(this, id), ViewerCatalog.prefs(this).getString(id + ".ip", ""), ViewerCatalog.prefs(this).getInt(id + ".port", NetworkCameraLink.PORT));
        discovery = new PeerDiscovery(this); discovery.discover((id, name, ip, port) -> { if (active && token == generation) addPeer(id, name, ip, port); });
    }
    void addPeer(String id, String name, String ip, int port) {
        if (!active || id.equals(ViewerCatalog.ownId(this)) || !id.matches("[a-zA-Z0-9-]{1,64}")) return;
        DeviceRow row = rows.get(id);
        if (row != null) { row.name = name; row.ip = ip; row.port = port; row.link.updatePeerAddress(ip, port); row.labels(); if (row.link.hasPairedPeer()) ViewerCatalog.remember(this, id, name, ip, port); return; }
        if (empty != null) { list.removeView(empty); empty = null; }
        row = new DeviceRow(id, name, ip, port); rows.put(id, row); list.addView(row.root); row.start();
    }
    private void close() { if (discovery != null) { discovery.close(); discovery = null; } for (DeviceRow row : rows.values()) { row.closed = true; row.link.close(); } }
    @Override protected void onStop() { active = false; generation++; handler.removeCallbacksAndMessages(null); refresh.setRefreshing(false); close(); super.onStop(); }
    @Override protected void onSaveInstanceState(Bundle state) { state.putStringArrayList("draft", new ArrayList<>(draft)); super.onSaveInstanceState(state); }

    private final class DeviceRow implements NetworkCameraLink.Listener {
        final String id; String name, ip; int port; boolean closed, changing; Boolean bothSupported;
        final LinearLayout root; final TextView heading, status, capability; final CheckBox[] checks = new CheckBox[2]; final TextView[] labels = new TextView[2]; final Button pair;
        NetworkCameraLink link;
        DeviceRow(String id, String name, String ip, int port) {
            this.id = id; this.name = name; this.ip = ip; this.port = port;
            root = new LinearLayout(CameraSelectionActivity.this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(Ui.dp(CameraSelectionActivity.this, 12), Ui.dp(CameraSelectionActivity.this, 12), Ui.dp(CameraSelectionActivity.this, 12), Ui.dp(CameraSelectionActivity.this, 12)); root.setBackground(Ui.rounded(CameraSelectionActivity.this, Ui.PANEL, 16));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2); params.bottomMargin = Ui.dp(CameraSelectionActivity.this, 12); root.setLayoutParams(params);
            heading = Ui.text(CameraSelectionActivity.this, name, 19, 0xFFFFFFFF); root.addView(heading);
            status = Ui.text(CameraSelectionActivity.this, "Connecting…", 12, Ui.MUTED); root.addView(status);
            capability = Ui.text(CameraSelectionActivity.this, "Choose Rear or Front. This device cannot run both cameras together.", 12, Ui.MUTED); capability.setVisibility(View.GONE); root.addView(capability);
            for (int camera = 0; camera < 2; camera++) {
                final int facing = camera; String feed = ViewerCatalog.feed(id, camera);
                LinearLayout row = new LinearLayout(CameraSelectionActivity.this); row.setGravity(Gravity.CENTER_VERTICAL);
                checks[camera] = new CheckBox(CameraSelectionActivity.this); checks[camera].setText(ViewerCatalog.facing(camera)); checks[camera].setTextColor(0xFFFFFFFF); checks[camera].setChecked(draft.contains(feed));
                checks[camera].setContentDescription("Select " + name + " " + ViewerCatalog.facing(camera));
                checks[camera].setOnCheckedChangeListener((button, checked) -> {
                    if (changing) return;
                    if (checked && !link.hasPairedPeer()) { changing = true; button.setChecked(false); changing = false; Toast.makeText(CameraSelectionActivity.this, "Pair this device first", Toast.LENGTH_SHORT).show(); return; }
                    if (checked) {
                        draft.add(feed);
                        if (bothSupported == Boolean.FALSE) {
                            changing = true; checks[1 - facing].setChecked(false); changing = false; draft.remove(ViewerCatalog.feed(id, 1 - facing));
                        }
                    } else draft.remove(feed);
                    updateCount();
                });
                row.addView(checks[camera], new LinearLayout.LayoutParams(Ui.dp(CameraSelectionActivity.this, 92), Ui.dp(CameraSelectionActivity.this, 52)));
                labels[camera] = Ui.text(CameraSelectionActivity.this, "", 13, Ui.MUTED); labels[camera].setMaxLines(2); row.addView(labels[camera], new LinearLayout.LayoutParams(0, -2, 1));
                Button rename = Ui.button(CameraSelectionActivity.this, "Rename", false); rename.setContentDescription("Rename " + name + " " + ViewerCatalog.facing(camera));
                rename.setOnClickListener(v -> ViewerCatalog.rename(CameraSelectionActivity.this, feed, this::labels)); row.addView(rename, new LinearLayout.LayoutParams(Ui.dp(CameraSelectionActivity.this, 96), Ui.dp(CameraSelectionActivity.this, 48))); root.addView(row);
            }
            pair = Ui.button(CameraSelectionActivity.this, "Pair device", true); pair.setOnClickListener(v -> pair()); root.addView(pair, new LinearLayout.LayoutParams(-1, Ui.dp(CameraSelectionActivity.this, 48))); labels();
        }
        void labels() {
            heading.setText(name + "  ·  " + id.substring(0, Math.min(4, id.length())));
            for (int camera = 0; camera < 2; camera++) {
                String custom = ViewerCatalog.prefs(CameraSelectionActivity.this).getString(ViewerCatalog.feed(id, camera) + ".label", "").trim();
                labels[camera].setText(custom.isEmpty() ? name + " · " + ViewerCatalog.facing(camera) : custom);
            }
        }
        void start() { link = new NetworkCameraLink(CameraSelectionActivity.this, false, this); link.startReceivingPeer(id, ip, port, 0); updatePair(); }
        void updatePair() { pair.setVisibility(link.hasPairedPeer() ? View.GONE : View.VISIBLE); }
        void pair() {
            EditText pin = new EditText(CameraSelectionActivity.this); pin.setInputType(InputType.TYPE_CLASS_NUMBER); pin.setHint("6-digit code on " + name);
            AlertDialog dialog = new AlertDialog.Builder(CameraSelectionActivity.this).setTitle("Pair " + name).setMessage("Enter the current code shown on the camera phone once.").setView(pin).setNegativeButton("Cancel", null).setPositiveButton("Pair", null).create();
            dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> { String code = pin.getText().toString().trim(); if (!code.matches("[0-9]{6}")) { pin.setError("Enter six digits"); return; } link.connect(ip, code); dialog.dismiss(); })); dialog.show();
        }
        @Override public void onStatus(String text, boolean connected) { handler.post(() -> { if (!active || closed) return; status.setText(connected ? "Paired · Ready to select" : link.hasPairedPeer() ? "Paired · Reconnecting…" : text.startsWith("Cannot pair:") ? text : "Available · Pair this device once"); updatePair(); }); }
        @Override public void onIdentity(String sourceId, String sourceName) { handler.post(() -> { if (!active || closed) return; name = sourceName; ViewerCatalog.remember(CameraSelectionActivity.this, id, name, ip, port); labels(); updatePair(); }); }
        @Override public void onCapabilities(boolean supported) { handler.post(() -> { if (!active || closed) return; bothSupported = supported; capability.setVisibility(supported ? View.GONE : View.VISIBLE); }); }
        @Override public void onFrame(FrameProtocol.Frame frame) { }
    }
}
