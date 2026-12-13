package com.dualview.camera;

import android.content.Intent;
import android.os.*;
import android.view.Gravity;
import android.widget.*;
import androidx.activity.ComponentActivity;

/** Branded launch screen; preserve the original component for installed shortcuts. */
public class MainActivity extends ComponentActivity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long started;
    private boolean routed;
    private final Runnable next = () -> {
        if (routed || isFinishing()) return;
        routed = true;
        startActivity(new Intent(this, HomeActivity.class).putExtra("choose", getIntent().getBooleanExtra("choose", false)));
        finish();
    };
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        started = state == null ? SystemClock.elapsedRealtime() : state.getLong("started", SystemClock.elapsedRealtime());
        LinearLayout root = Ui.root(this); root.setGravity(Gravity.CENTER);
        LinearLayout center = new LinearLayout(this); center.setOrientation(LinearLayout.VERTICAL); center.setGravity(Gravity.CENTER);
        ImageView logo = new ImageView(this); logo.setImageResource(R.drawable.ic_camping);
        center.addView(logo, new LinearLayout.LayoutParams(Ui.dp(this, 180), Ui.dp(this, 180)));
        TextView title = Ui.text(this, "Camping\nSecurity Cameras", 34, 0xFFFFFFFF); title.setGravity(Gravity.CENTER);
        title.setTypeface(null, android.graphics.Typeface.BOLD); center.addView(title);
        TextView subtitle = Ui.text(this, "Your campsite. Every angle.", 17, Ui.ACCENT);
        subtitle.setGravity(Gravity.CENTER); subtitle.setPadding(0, Ui.dp(this, 18), 0, 0); center.addView(subtitle);
        TextView hint = Ui.text(this, "Multiple cameras · One mobile view", 13, Ui.MUTED);
        hint.setGravity(Gravity.CENTER); hint.setPadding(0, Ui.dp(this, 10), 0, 0); center.addView(hint);
        root.addView(center, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView credit = Ui.text(this, "Developed by\n" + getString(R.string.developer_name), 15, Ui.MUTED);
        credit.setGravity(Gravity.CENTER); credit.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 28)); root.addView(credit);
        setContentView(root);
    }
    @Override protected void onResume() { super.onResume(); handler.postDelayed(next, Math.max(0, 1400 - (SystemClock.elapsedRealtime() - started))); }
    @Override protected void onPause() { handler.removeCallbacks(next); super.onPause(); }
    @Override protected void onSaveInstanceState(Bundle state) { state.putLong("started", started); super.onSaveInstanceState(state); }
}
