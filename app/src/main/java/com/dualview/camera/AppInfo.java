package com.dualview.camera;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.view.Gravity;
import android.widget.*;

/** Developer contact details shown on demand; links open only after a user tap. */
final class AppInfo {
    static void show(Activity activity) {
        LinearLayout content = new LinearLayout(activity); content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(activity, 24), Ui.dp(activity, 12), Ui.dp(activity, 24), Ui.dp(activity, 12));
        ImageView logo = new ImageView(activity); logo.setImageResource(R.drawable.ic_camping); logo.setContentDescription(activity.getString(R.string.app_name) + " logo");
        LinearLayout.LayoutParams logoParams = new LinearLayout.LayoutParams(Ui.dp(activity, 88), Ui.dp(activity, 88)); logoParams.gravity = Gravity.CENTER_HORIZONTAL; content.addView(logo, logoParams);
        TextView name = Ui.text(activity, activity.getString(R.string.app_name), 23, 0xFFFFFFFF); name.setGravity(Gravity.CENTER); content.addView(name);
        content.addView(label(activity, "Developed by"));
        TextView developer = Ui.text(activity, activity.getString(R.string.developer_name), 19, 0xFFFFFFFF); developer.setTextIsSelectable(true); content.addView(developer);
        content.addView(label(activity, "Email"));
        Button email = Ui.button(activity, activity.getString(R.string.developer_email), false); email.setTextSize(14);
        Ui.setIcon(email, R.drawable.ic_mail);
        email.setOnClickListener(v -> open(activity, new Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", activity.getString(R.string.developer_email), null))));
        content.addView(email, new LinearLayout.LayoutParams(-1, Ui.dp(activity, 52)));
        content.addView(label(activity, "LinkedIn"));
        TextView profile = Ui.text(activity, activity.getString(R.string.developer_linkedin), 13, Ui.MUTED); profile.setTextIsSelectable(true); content.addView(profile);
        Button linkedin = Ui.button(activity, "Open LinkedIn profile", false);
        linkedin.setOnClickListener(v -> open(activity, new Intent(Intent.ACTION_VIEW, Uri.parse(activity.getString(R.string.developer_linkedin)))));
        LinearLayout.LayoutParams linkParams = new LinearLayout.LayoutParams(-1, Ui.dp(activity, 52)); linkParams.topMargin = Ui.dp(activity, 8); content.addView(linkedin, linkParams);
        ScrollView scroll = new ScrollView(activity); scroll.addView(content);
        new AlertDialog.Builder(activity).setTitle("App info").setView(scroll).setPositiveButton("Close", null).show();
    }
    private static TextView label(Activity activity, String text) {
        TextView label = Ui.text(activity, text, 12, Ui.MUTED); label.setPadding(0, Ui.dp(activity, 20), 0, Ui.dp(activity, 6)); return label;
    }
    private static void open(Activity activity, Intent intent) {
        try { activity.startActivity(intent); }
        catch (ActivityNotFoundException unavailable) { Toast.makeText(activity, "No app is available to open this link", Toast.LENGTH_SHORT).show(); }
    }
}
