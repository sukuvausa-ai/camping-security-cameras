package com.dualview.camera;

import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Main dashboard: selected remote feeds only, one encrypted connection per source. */
public class MultiViewerActivity extends ComponentActivity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final LinkedHashMap<String, Source> sources = new LinkedHashMap<>();
    private final LinkedHashMap<String, CameraTile> tiles = new LinkedHashMap<>();
    private GridLayout grid;
    private ScrollView scroll;
    private SwipeRefreshLayout refresh;
    private TextView summary;
    private TextView rowLabel, columnLabel;
    private SeekBar rowSeek, columnSeek;
    private boolean updatingGridControls;
    private PeerDiscovery discovery;
    private volatile boolean active;
    private int generation, savedScroll;
    private Set<String> loadedFeeds = Collections.emptySet();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = Ui.root(this), header = new LinearLayout(this); header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this); logo.setImageResource(R.drawable.ic_camping); logo.setContentDescription(getString(R.string.app_name) + " logo");
        header.addView(logo, new LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 56)));
        TextView appName = Ui.text(this, getString(R.string.app_name), 20, 0xFFFFFFFF); appName.setTypeface(null, android.graphics.Typeface.BOLD); appName.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 8), 0);
        header.addView(appName, new LinearLayout.LayoutParams(0, -2, 1));
        Button info = Ui.button(this, "Info", false); info.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_info, 0, 0, 0); info.setCompoundDrawablePadding(Ui.dp(this, 4));
        info.setContentDescription("App info and developer contact details"); info.setOnClickListener(v -> AppInfo.show(this));
        header.addView(info, new LinearLayout.LayoutParams(Ui.dp(this, 96), Ui.dp(this, 48))); root.addView(header);
        LinearLayout credit = new LinearLayout(this); credit.setGravity(Gravity.CENTER_VERTICAL); credit.setBaselineAligned(false);
        credit.setMinimumHeight(Ui.dp(this, 56)); credit.setPadding(Ui.dp(this, 66), Ui.dp(this, 4), 0, Ui.dp(this, 4));
        LinearLayout developer = new LinearLayout(this); developer.setOrientation(LinearLayout.VERTICAL); developer.setPadding(0, 0, Ui.dp(this, 12), 0);
        TextView developedBy = Ui.text(this, "Developed by", 12, Ui.MUTED); developedBy.setIncludeFontPadding(false); developer.addView(developedBy);
        TextView developerName = Ui.text(this, getString(R.string.developer_name), 16, 0xFFFFFFFF); developerName.setIncludeFontPadding(false); developerName.setPadding(0, Ui.dp(this, 4), 0, 0); developer.addView(developerName);
        credit.addView(developer, new LinearLayout.LayoutParams(0, -2, 1));
        Button mode = Ui.button(this, "Mode", false); mode.setOnClickListener(v -> HomeActivity.chooseMode(this));
        credit.addView(mode, new LinearLayout.LayoutParams(Ui.dp(this, 96), Ui.dp(this, 48))); root.addView(credit);
        Button choose = Ui.button(this, "Connect / Select cameras", true);
        choose.setTextSize(18);
        choose.setOnClickListener(v -> startActivity(new Intent(this, CameraSelectionActivity.class)));
        LinearLayout.LayoutParams chooseParams = new LinearLayout.LayoutParams(-1, Ui.dp(this, 64));
        chooseParams.setMargins(0, Ui.dp(this, 12), 0, Ui.dp(this, 8)); root.addView(choose, chooseParams);
        LinearLayout gridControls = new LinearLayout(this);
        LinearLayout rows = gridControl(true), columns = gridControl(false);
        gridControls.addView(rows, new LinearLayout.LayoutParams(0, -2, 1));
        gridControls.addView(columns, new LinearLayout.LayoutParams(0, -2, 1)); root.addView(gridControls);
        summary = Ui.text(this, "", 13, Ui.ACCENT); summary.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 10)); root.addView(summary);
        scroll = new ScrollView(this); scroll.setFillViewport(true);
        grid = new GridLayout(this); scroll.addView(grid, new ScrollView.LayoutParams(-1, -2));
        scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> updateVisible());
        scroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (active && (r - l != or - ol || b - t != ob - ot)) layoutTiles(); });
        refresh = new SwipeRefreshLayout(this); refresh.setColorSchemeColors(Ui.ACCENT); refresh.setProgressBackgroundColorSchemeColor(Ui.PANEL);
        refresh.setOnChildScrollUpCallback((p, c) -> scroll.canScrollVertically(-1)); refresh.setOnRefreshListener(this::refreshConnections);
        refresh.setContentDescription("Pull down to refresh selected cameras"); refresh.addView(scroll);
        root.addView(refresh, new LinearLayout.LayoutParams(-1, 0, 1)); setContentView(root);
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                new android.app.AlertDialog.Builder(MultiViewerActivity.this).setTitle("Exit app?").setIcon(R.drawable.ic_exit)
                    .setMessage("Exit Camping Security Cameras? Camera phones will keep sharing.")
                    .setNegativeButton("Keep watching", null).setPositiveButton("Exit", (dialog, which) -> finish()).show();
            }
        });
    }
    private LinearLayout gridControl(boolean row) {
        LinearLayout control = new LinearLayout(this); control.setOrientation(LinearLayout.VERTICAL); control.setPadding(Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6), 0);
        TextView label = Ui.text(this, "", 13, Ui.MUTED);
        label.setCompoundDrawablesWithIntrinsicBounds(row ? R.drawable.ic_rows : R.drawable.ic_columns, 0, 0, 0); label.setCompoundDrawablePadding(Ui.dp(this, 6));
        SeekBar seek = new SeekBar(this); seek.setId(View.generateViewId()); label.setLabelFor(seek.getId());
        seek.setContentDescription(row ? "Rows on screen" : "Camera columns");
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser || updatingGridControls || !active) return;
                ViewerCatalog.prefs(MultiViewerActivity.this).edit().putInt(row ? "visibleRows" : "visibleColumns", progress + 1).apply();
                savedScroll = 0; scroll.scrollTo(0, 0); layoutTiles();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        control.addView(label); control.addView(seek, new LinearLayout.LayoutParams(-1, Ui.dp(this, 44)));
        if (row) { rowLabel = label; rowSeek = seek; } else { columnLabel = label; columnSeek = seek; }
        return control;
    }
    private void updateGridControls(GridSizing.Plan plan) {
        updatingGridControls = true;
        rowSeek.setMax(plan.maxRows - 1); rowSeek.setProgress(plan.rows - 1);
        columnSeek.setMax(plan.maxColumns - 1); columnSeek.setProgress(plan.columns - 1);
        rowSeek.setEnabled(!tiles.isEmpty() && plan.maxRows > 1); columnSeek.setEnabled(!tiles.isEmpty() && plan.maxColumns > 1);
        rowLabel.setText("Rows: " + plan.rows + " (max " + plan.maxRows + ")"); columnLabel.setText("Columns: " + plan.columns + " (max " + plan.maxColumns + ")");
        rowSeek.setStateDescription(plan.rows + " of " + plan.maxRows); columnSeek.setStateDescription(plan.columns + " of " + plan.maxColumns);
        updatingGridControls = false;
    }
    @Override protected void onStart() {
        super.onStart(); active = true; stopService(new Intent(this, CameraSharingService.class));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); loadSelected(); handler.post(tick);
    }
    @Override protected void onResume() {
        super.onResume();
        if (active && !ViewerCatalog.selected(this).equals(loadedFeeds)) loadSelected();
        else for (CameraTile tile : tiles.values()) tile.updateLabels();
    }
    private void loadSelected() {
        int token = ++generation; closeConnections(); sources.clear(); tiles.clear();
        loadedFeeds = ViewerCatalog.selected(this);
        List<String> selected = new ArrayList<>(loadedFeeds);
        selected.sort(Comparator.comparing(feed -> ViewerCatalog.label(this, feed), String.CASE_INSENSITIVE_ORDER));
        for (String feed : selected) {
            String id = ViewerCatalog.device(feed); Source source = sources.get(id);
            if (source == null) { source = new Source(id); sources.put(id, source); }
            CameraTile tile = new CameraTile(source, ViewerCatalog.camera(feed)); source.tiles.put(tile.camera, tile); tiles.put(feed, tile);
        }
        layoutTiles(); for (Source source : sources.values()) source.start();
        discovery = new PeerDiscovery(this);
        discovery.discover((id, name, ip, port) -> { if (active && token == generation) addPeer(id, name, ip, port); });
        scroll.post(() -> { if (active && token == generation) { scroll.scrollTo(0, savedScroll); updateVisible(); } }); updateSummary();
    }
    void addPeer(String id, String name, String ip, int port) {
        Source source = sources.get(id); if (!active || source == null || id.equals(ViewerCatalog.ownId(this))) return;
        source.name = name; source.ip = ip; source.port = port; source.link.updatePeerAddress(ip, port);
        if (source.link.hasPairedPeer()) ViewerCatalog.remember(this, id, name, ip, port);
        for (CameraTile tile : source.tiles.values()) tile.updateLabels();
    }
    void refreshConnections() {
        if (!active) return; savedScroll = 0; refresh.setRefreshing(true); loadSelected(); int token = generation;
        handler.postDelayed(() -> { if (active && token == generation) refresh.setRefreshing(false); }, 2500);
    }
    private void layoutTiles() {
        int gap = Ui.dp(this, 8), width = Math.max(Ui.dp(this, 280), scroll.getWidth());
        int height = scroll.getHeight() > 0 ? scroll.getHeight() : Ui.dp(this, 360);
        GridSizing.Plan plan = GridSizing.calculate(tiles.size(), width, height, Ui.dp(this, 112), Ui.dp(this, 72), gap,
            ViewerCatalog.prefs(this).getInt("visibleRows", 0), ViewerCatalog.prefs(this).getInt("visibleColumns", 0));
        grid.removeAllViews(); grid.setColumnCount(plan.columns); updateGridControls(plan);
        if (tiles.isEmpty()) {
            TextView empty = Ui.text(this, "Your selected cameras reconnect automatically.\n\nTap Connect / Select cameras to discover devices, choose Rear or Front, and name each view by its position.", 17, Ui.MUTED);
            empty.setPadding(Ui.dp(this, 12), Ui.dp(this, 40), Ui.dp(this, 12), 0); grid.addView(empty); return;
        }
        int index = 0;
        for (CameraTile tile : tiles.values()) {
            GridLayout.LayoutParams params = new GridLayout.LayoutParams(GridLayout.spec(index / plan.columns), GridLayout.spec(index % plan.columns, 1f));
            params.width = 0; params.height = plan.tileHeight; params.setMargins(gap / 2, gap / 2, gap / 2, gap / 2);
            tile.resize(plan.tileWidth, plan.tileHeight); grid.addView(tile.root, params); index++;
        }
        grid.post(this::updateVisible);
    }
    @Override public void onConfigurationChanged(Configuration config) { super.onConfigurationChanged(config); grid.post(this::layoutTiles); }
    private void updateVisible() { Rect rect = new Rect(); for (CameraTile tile : tiles.values()) tile.visible = tile.root.getGlobalVisibleRect(rect); }
    private void updateSummary() {
        int live = 0; for (CameraTile tile : tiles.values()) if (tile.live()) live++;
        String text = live + " live / " + tiles.size() + " cameras · " + sources.size() + " devices  •  Tap a view to capture";
        if (!text.contentEquals(summary.getText())) summary.setText(text);
    }
    private final Runnable tick = new Runnable() { @Override public void run() { if (!active) return; updateVisible(); for (CameraTile tile : tiles.values()) tile.refresh(); updateSummary(); handler.postDelayed(this, 750); } };
    private void closeConnections() {
        if (discovery != null) { discovery.close(); discovery = null; }
        for (Source source : sources.values()) { source.closed = true; if (source.link != null) source.link.close(); }
    }
    @Override protected void onStop() {
        savedScroll = scroll.getScrollY(); active = false; generation++; handler.removeCallbacksAndMessages(null); refresh.setRefreshing(false); closeConnections();
        for (CameraTile tile : tiles.values()) tile.clear(); getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); super.onStop();
    }

    private final class Source implements NetworkCameraLink.Listener {
        final String id; String name, ip; int port; NetworkCameraLink link; volatile boolean closed; Boolean bothSupported; String status = "Connecting…";
        final Map<Integer, CameraTile> tiles = new LinkedHashMap<>();
        Source(String id) { this.id = id; name = ViewerCatalog.deviceName(MultiViewerActivity.this, id); ip = ViewerCatalog.prefs(MultiViewerActivity.this).getString(id + ".ip", ""); port = ViewerCatalog.prefs(MultiViewerActivity.this).getInt(id + ".port", NetworkCameraLink.PORT); }
        void start() { link = new NetworkCameraLink(MultiViewerActivity.this, false, this); link.startReceivingPeer(id, ip, port, tiles.size() == 2 ? 2 : tiles.keySet().iterator().next()); }
        @Override public void onStatus(String text, boolean connected) { handler.post(() -> { if (!active || closed) return; status = connected ? "Starting…" : link.hasPairedPeer() ? "Reconnecting…" : "Pair in Select cameras"; if (!connected) for (CameraTile tile : tiles.values()) tile.clear(); }); }
        @Override public void onIdentity(String sourceId, String sourceName) { handler.post(() -> { if (!active || closed) return; name = sourceName; ViewerCatalog.remember(MultiViewerActivity.this, id, name, ip, port); for (CameraTile tile : tiles.values()) tile.updateLabels(); }); }
        @Override public void onCapabilities(boolean supported) { handler.post(() -> { if (!active || closed) return; bothSupported = supported; }); }
        @Override public void onFrame(FrameProtocol.Frame frame) {
            CameraTile tile = tiles.get(frame.camera); if (!active || closed || tile == null) return; tile.lastFrame = SystemClock.elapsedRealtime();
            if (!tile.visible || !tile.decoding.compareAndSet(false, true)) return;
            try {
                BitmapFactory.Options size = new BitmapFactory.Options(); size.inJustDecodeBounds = true; BitmapFactory.decodeByteArray(frame.jpeg, 0, frame.jpeg.length, size);
                if (size.outWidth < 1 || size.outHeight < 1 || size.outWidth > 2048 || size.outHeight > 2048) { tile.decoding.set(false); return; }
                Bitmap bitmap = BitmapFactory.decodeByteArray(frame.jpeg, 0, frame.jpeg.length); if (bitmap == null) { tile.decoding.set(false); return; }
                if (frame.rotation != 0) { Matrix matrix = new Matrix(); matrix.postRotate(frame.rotation); Bitmap rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true); if (rotated != bitmap) bitmap.recycle(); bitmap = rotated; }
                Bitmap display = bitmap;
                handler.post(() -> { try { if (active && !closed) tile.image.setImageBitmap(display); } finally { tile.decoding.set(false); } });
            } catch (RuntimeException invalid) { tile.decoding.set(false); }
        }
    }
    private final class CameraTile {
        final Source source; final int camera; final String feed; final FrameLayout root; final ImageView image; final TextView title, detail, status; final Button mirror;
        final AtomicBoolean decoding = new AtomicBoolean(); volatile boolean visible; volatile long lastFrame;
        CameraTile(Source source, int camera) {
            this.source = source; this.camera = camera; feed = ViewerCatalog.feed(source.id, camera);
            root = new FrameLayout(MultiViewerActivity.this); root.setBackground(Ui.rounded(MultiViewerActivity.this, 0xFF000000, 14)); root.setClipToOutline(true);
            image = new ImageView(MultiViewerActivity.this); image.setScaleType(ImageView.ScaleType.FIT_CENTER); root.addView(image, new FrameLayout.LayoutParams(-1, -1));
            LinearLayout labels = new LinearLayout(MultiViewerActivity.this); labels.setOrientation(LinearLayout.VERTICAL); labels.setPadding(Ui.dp(MultiViewerActivity.this, 10), Ui.dp(MultiViewerActivity.this, 7), Ui.dp(MultiViewerActivity.this, 10), Ui.dp(MultiViewerActivity.this, 7)); labels.setBackgroundColor(0xBA10130F);
            title = Ui.text(MultiViewerActivity.this, "", 15, 0xFFFFFFFF); title.setSingleLine(true); title.setEllipsize(TextUtils.TruncateAt.END); labels.addView(title);
            detail = Ui.text(MultiViewerActivity.this, "", 11, Ui.MUTED); detail.setSingleLine(true); detail.setEllipsize(TextUtils.TruncateAt.END); labels.addView(detail); root.addView(labels, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
            status = Ui.text(MultiViewerActivity.this, "Connecting…", 11, Ui.MUTED); status.setPadding(Ui.dp(MultiViewerActivity.this, 8), Ui.dp(MultiViewerActivity.this, 5), Ui.dp(MultiViewerActivity.this, 8), Ui.dp(MultiViewerActivity.this, 5)); status.setBackgroundColor(0xCC10130F);
            FrameLayout.LayoutParams statusParams = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END); statusParams.setMargins(Ui.dp(MultiViewerActivity.this, 46), 0, Ui.dp(MultiViewerActivity.this, 4), Ui.dp(MultiViewerActivity.this, 8)); root.addView(status, statusParams);
            mirror = Ui.button(MultiViewerActivity.this, "", false); Ui.setIcon(mirror, R.drawable.ic_mirror); mirror.setOnClickListener(v -> { boolean value = !MirrorOptions.get(ViewerCatalog.prefs(MultiViewerActivity.this), source.id, camera); MirrorOptions.set(ViewerCatalog.prefs(MultiViewerActivity.this), source.id, camera, value); applyMirror(); });
            FrameLayout.LayoutParams mirrorParams = new FrameLayout.LayoutParams(Ui.dp(MultiViewerActivity.this, 44), Ui.dp(MultiViewerActivity.this, 48), Gravity.BOTTOM | Gravity.START); root.addView(mirror, mirrorParams);
            root.setOnClickListener(v -> startActivity(new Intent(MultiViewerActivity.this, ExpandedViewerActivity.class).putExtra("id", source.id).putExtra("name", source.name).putExtra("ip", source.ip).putExtra("port", source.port).putExtra("camera", camera)));
            root.setOnLongClickListener(v -> { ViewerCatalog.rename(MultiViewerActivity.this, feed, this::updateLabels); return true; }); updateLabels(); applyMirror();
        }
        void updateLabels() { title.setText(ViewerCatalog.label(MultiViewerActivity.this, feed)); detail.setText(source.name + " · " + ViewerCatalog.facing(camera)); image.setContentDescription(source.name + " · " + ViewerCatalog.facing(camera) + " live preview"); root.setContentDescription("Open " + ViewerCatalog.label(MultiViewerActivity.this, feed)); }
        void applyMirror() { boolean value = MirrorOptions.get(ViewerCatalog.prefs(MultiViewerActivity.this), source.id, camera); image.setScaleX(value ? -1f : 1f); mirror.setContentDescription("Mirror " + ViewerCatalog.facing(camera).toLowerCase(Locale.ROOT) + " camera " + (value ? "on" : "off")); }
        void resize(int width, int height) {
            boolean compact = width < Ui.dp(MultiViewerActivity.this, 150) || height < Ui.dp(MultiViewerActivity.this, 120);
            detail.setVisibility(compact ? View.GONE : View.VISIBLE); title.setTextSize(compact ? 12 : 15); status.setTextSize(compact ? 10 : 11);
            mirror.setVisibility(width >= Ui.dp(MultiViewerActivity.this, 120) && height >= Ui.dp(MultiViewerActivity.this, 120) ? View.VISIBLE : View.GONE);
        }
        boolean live() { return source.link != null && source.link.isConnected() && lastFrame > 0 && SystemClock.elapsedRealtime() - lastFrame < 2500; }
        void clear() { lastFrame = 0; image.setImageDrawable(null); }
        void refresh() { boolean live = live(); String text = live ? "● Live" : source.bothSupported == Boolean.FALSE && source.tiles.size() == 2 ? "Choose one camera" : source.status; if (!text.contentEquals(status.getText())) status.setText(text); status.setTextColor(live ? Ui.ACCENT : Ui.MUTED); if (!live && lastFrame > 0 && SystemClock.elapsedRealtime() - lastFrame >= 2500) image.setImageDrawable(null); }
    }
}
