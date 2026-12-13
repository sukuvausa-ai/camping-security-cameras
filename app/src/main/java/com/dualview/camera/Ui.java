package com.dualview.camera;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.widget.*;
import androidx.core.graphics.Insets;
import androidx.core.view.*;
import java.util.Locale;

final class Ui {
    static final int BG = 0xFF10130F, PANEL = 0xFF20261C, ACCENT = 0xFFB8F36E, MUTED = 0xFFB5C0AE;
    static int dp(Context c, int value) { return Math.round(value * c.getResources().getDisplayMetrics().density); }
    static GradientDrawable rounded(Context c, int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color); drawable.setCornerRadius(dp(c, radius)); return drawable;
    }
    static LinearLayout root(Activity activity) {
        WindowCompat.setDecorFitsSystemWindows(activity.getWindow(), false);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(BG);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left + dp(activity, 16), bars.top + dp(activity, 8), bars.right + dp(activity, 16), bars.bottom + dp(activity, 8));
            return insets;
        });
        return root;
    }
    static TextView text(Context c, String value, int size, int color) {
        TextView view = new TextView(c); view.setText(value); view.setTextSize(size); view.setTextColor(color); return view;
    }
    static Button button(Context c, String label, boolean primary) {
        Button button = new Button(c); button.setText(label); button.setAllCaps(false); button.setTextSize(13);
        button.setTypeface(null, Typeface.BOLD); button.setTextColor(primary ? BG : 0xFFFFFFFF);
        button.setMinWidth(0); button.setMinimumWidth(0); button.setPadding(dp(c, 8), 0, dp(c, 8), 0);
        button.setBackgroundTintList(null); button.setBackground(rounded(c, primary ? ACCENT : 0xFF303A29, 14)); updateIcon(button); return button;
    }
    static void setIcon(Button button, int icon) {
        if (button.getTag() instanceof Integer && ((Integer) button.getTag()) == icon) return;
        button.setTag(icon); button.setCompoundDrawablesWithIntrinsicBounds(icon, 0, 0, 0); button.setCompoundDrawablePadding(dp(button.getContext(), 6));
        button.setCompoundDrawableTintList(ColorStateList.valueOf(button.getCurrentTextColor() == BG ? BG : ACCENT));
    }
    static void updateIcon(Button button) {
        String text = button.getText().toString().toLowerCase(Locale.ROOT); int icon = 0;
        if (text.startsWith("connect") || text.startsWith("pair")) icon = R.drawable.ic_link;
        else if (text.startsWith("show selected")) icon = R.drawable.ic_check;
        else if (text.equals("grid") || text.equals("dashboard")) icon = R.drawable.ic_back;
        else if (text.startsWith("switch") || text.equals("mode") || text.equals("change mode")) icon = R.drawable.ic_swap;
        else if (text.startsWith("both")) icon = R.drawable.ic_dual;
        else if (text.startsWith("take photo") || text.startsWith("single view") || text.startsWith("camera")) icon = R.drawable.ic_camera;
        else if (text.startsWith("stop")) icon = R.drawable.ic_stop;
        else if (text.startsWith("record") || text.startsWith("saving")) icon = R.drawable.ic_record;
        else if (text.startsWith("start sharing")) icon = R.drawable.ic_play;
        else if (text.startsWith("continue in background")) icon = R.drawable.ic_background;
        else if (text.startsWith("mirror")) icon = R.drawable.ic_mirror;
        else if (text.equals("rename") || text.startsWith("edit device")) icon = R.drawable.ic_edit;
        else if (text.startsWith("info")) icon = R.drawable.ic_info;
        else if (text.startsWith("viewer")) icon = R.drawable.ic_grid;
        else if (text.startsWith("open linkedin")) icon = R.drawable.ic_external;
        setIcon(button, icon);
    }
}
