package com.pod.truck;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.text.format.DateUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** The full Pod screen: the orb, Pod's last message, and a small settings panel. */
public class MainActivity extends Activity {
    static volatile boolean visible = false;

    private OrbView orb;
    private Popup testPopup;
    private TextView title, text, when, info;
    private LinearLayout panel;
    private final Handler handler = new Handler();
    private final Runnable tick = new Runnable() {
        @Override public void run() { refresh(); handler.postDelayed(this, 30000); }
    };
    private final BroadcastReceiver onMessage = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { refresh(); orb.pulse(); }
    };

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private TextView label(float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button button(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF2A1F42);
        bg.setCornerRadius(dp(12));
        b.setBackgroundDrawable(bg);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
        lp.topMargin = dp(8);
        b.setLayoutParams(lp);
        return b;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Compat.startService(this);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0B0714);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(dp(20), dp(20), dp(20), dp(20));

        orb = new OrbView(this);
        int size = (int) (Math.min(getResources().getDisplayMetrics().widthPixels,
                                   getResources().getDisplayMetrics().heightPixels) * 0.8f);
        col.addView(orb, new LinearLayout.LayoutParams(size, size));

        title = label(26, Color.WHITE, true);
        text = label(20, 0xFFD8CCF5, false);
        when = label(14, 0xFF8F82AD, false);
        col.addView(title);
        col.addView(text);
        col.addView(when);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        // Settings panel, hidden until you tap the gear.
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(20), dp(20), dp(20), dp(20));
        GradientDrawable pbg = new GradientDrawable();
        pbg.setColor(0xF2150E24);
        pbg.setCornerRadius(dp(18));
        pbg.setStroke(dp(1), 0xFF4B3880);
        panel.setBackgroundDrawable(pbg);
        info = label(15, 0xFFD8CCF5, false);
        info.setGravity(Gravity.START);
        panel.addView(info);
        panel.addView(button("Allow pop-ups over other apps", new View.OnClickListener() {
            @Override public void onClick(View v) { openOverlaySettings(); }
        }));
        panel.addView(button("Forget paired phone", new View.OnClickListener() {
            @Override public void onClick(View v) { PodService.prefs(MainActivity.this).edit().remove("token").apply(); refresh(); }
        }));
        panel.addView(button("Show test message", new View.OnClickListener() {
            @Override public void onClick(View v) {
                panel.setVisibility(View.GONE);
                PodService.lastTitle = "Hey, it's Pod"; PodService.lastText = "This is how my messages will look.";
                PodService.lastAt = System.currentTimeMillis(); refresh(); orb.pulse();
                if (testPopup == null) testPopup = new Popup(getApplicationContext());
                if (!testPopup.show(PodService.lastTitle, PodService.lastText))
                    Toast.makeText(MainActivity.this, "Pop-ups aren't allowed yet. Tap the gear, then 'Allow pop-ups over other apps'.", Toast.LENGTH_LONG).show();
            }
        }));
        panel.addView(button("Close", new View.OnClickListener() {
            @Override public void onClick(View v) { panel.setVisibility(View.GONE); }
        }));
        panel.setVisibility(View.GONE);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        plp.setMargins(dp(16), dp(16), dp(16), dp(16));
        root.addView(panel, plp);

        TextView gear = label(30, 0xFF8F82AD, false);
        gear.setText("⚙");
        gear.setPadding(dp(16), dp(10), dp(16), dp(10));
        gear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                refresh();
                panel.setVisibility(panel.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
            }
        });
        root.addView(gear, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END));

        orb.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { orb.pulse(); } });
        setContentView(root);
    }

    private void openOverlaySettings() {
        try {
            startActivity(new Intent("android.settings.action.MANAGE_OVERLAY_PERMISSION",
                Uri.parse("package:" + getPackageName())));
            return;
        } catch (Throwable ignored) { }
        try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
        catch (Throwable ignored) { }
    }

    private void refresh() {
        if (PodService.lastAt == 0) {
            title.setText("Pod");
            text.setText("Waiting for messages");
            when.setText("");
        } else {
            title.setText(PodService.lastTitle);
            text.setText(PodService.lastText);
            when.setText(DateUtils.getRelativeTimeSpanString(PodService.lastAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS));
        }
        StringBuilder s = new StringBuilder();
        s.append(PodService.listening ? "Listening for Pod on port " + PodService.PORT : "Not listening yet. " + PodService.problem);
        s.append("\nAddresses: ");
        for (String a : Compat.addresses()) s.append("\n  ").append(a);
        s.append("\nPop-ups over other apps: ").append(Compat.canDrawOverlays(this) ? "allowed" : "NOT allowed (tap below)");
        s.append("\nPaired phone: ").append(PodService.prefs(this).getString("token", "").length() > 0 ? "yes" : "not yet");
        info.setText(s);
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        registerReceiver(onMessage, new IntentFilter(PodService.ACTION_MESSAGE));
        handler.post(tick);
    }

    @Override protected void onPause() {
        visible = false;
        try { unregisterReceiver(onMessage); } catch (Throwable ignored) { }
        handler.removeCallbacks(tick);
        super.onPause();
    }
}
