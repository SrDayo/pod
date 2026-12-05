package com.pod.truck;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Pod Link's one screen: set up the truck's Wi-Fi, see the status, send a test. */
public class MainActivity extends Activity {
    private TextView status, address, key;
    private EditText ssid, pass;
    private final Handler handler = new Handler();
    private final Runnable tick = new Runnable() { @Override public void run() { refresh(); handler.postDelayed(this, 1500); } };

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private TextView text(LinearLayout parent, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(14), 0, dp(4));
        t.setTextIsSelectable(true);
        parent.addView(t);
        return t;
    }

    private void button(LinearLayout parent, String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        parent.addView(b);
    }

    private EditText field(LinearLayout parent, String hint, String value, boolean secret) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setSingleLine(true);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(0xFF8F82AD);
        if (secret) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        parent.addView(e);
        return e;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF0B0714);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(22), dp(28), dp(22), dp(40));
        scroll.addView(col);

        text(col, "Pod Link", 30, Color.WHITE, true);
        status = text(col, "", 16, 0xFFC4B5FD, false);

        text(col, "1. Truck Wi-Fi", 20, Color.WHITE, true);
        text(col, "The head unit's hotspot name and password. Don't join it in your phone's Wi-Fi settings: this app connects privately, so your mobile data keeps working.", 14, 0xFFA99CC4, false);
        ssid = field(col, "Hotspot name (e.g. AndroidAP_4278)", LinkService.prefs(this).getString("ssid", ""), false);
        pass = field(col, "Hotspot password", LinkService.prefs(this).getString("pass", ""), true);
        button(col, "Save", new View.OnClickListener() { @Override public void onClick(View v) { save(); } });
        button(col, "Connect to truck now (approve once)", new View.OnClickListener() {
            @Override public void onClick(View v) { connectNow(); }
        });

        text(col, "2. Tell Pod where to send", 20, Color.WHITE, true);
        text(col, "Put these two lines in Pod's truck settings on your PC.", 14, 0xFFA99CC4, false);
        address = text(col, "", 16, Color.WHITE, false);
        key = text(col, "", 16, Color.WHITE, false);
        button(col, "Copy both", new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClipboardManager cb = getSystemService(ClipboardManager.class);
                cb.setPrimaryClip(ClipData.newPlainText("Pod truck settings", address.getText() + "\n" + key.getText()));
                Toast.makeText(MainActivity.this, "Copied", Toast.LENGTH_SHORT).show();
            }
        });

        text(col, "3. Test it", 20, Color.WHITE, true);
        button(col, "Send a test message to the truck", new View.OnClickListener() {
            @Override public void onClick(View v) { sendTest(); }
        });
        button(col, "Let Pod Link run in the background", new View.OnClickListener() {
            @Override public void onClick(View v) { askBattery(); }
        });

        setContentView(scroll);

        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        LinkService.start(this);
    }

    private void save() {
        LinkService.prefs(this).edit()
            .putString("ssid", ssid.getText().toString().trim())
            .putString("pass", pass.getText().toString())
            .apply();
        Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show();
        LinkService.start(this);
    }

    private void connectNow() {
        save();
        final LinkService s = LinkService.running;
        if (s == null) { Toast.makeText(this, "Starting Pod Link… try again in a second", Toast.LENGTH_SHORT).show(); return; }
        new Thread(new Runnable() { @Override public void run() { s.link().connect(60000); } }).start();
    }

    private void sendTest() {
        final LinkService s = LinkService.running;
        if (s == null) { LinkService.start(this); return; }
        LinkService.lastResult = "Sending test…";
        new Thread(new Runnable() {
            @Override public void run() {
                String err = s.link().send("Hey, it's Pod", "Test message from your phone. I can reach the truck!", LinkService.key(MainActivity.this));
                LinkService.lastResult = err == null ? "Test delivered" : "Test not delivered: " + err;
            }
        }).start();
    }

    private void askBattery() {
        PowerManager pm = getSystemService(PowerManager.class);
        if (pm.isIgnoringBatteryOptimizations(getPackageName())) {
            Toast.makeText(this, "Already allowed", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        }
    }

    private void refresh() {
        LinkService s = LinkService.running;
        String st = s == null ? "Pod Link is starting…" : s.status();
        if (LinkService.lastResult.length() > 0) st += "\n" + LinkService.lastResult;
        status.setText(st);
        String ip = LinkService.tailscaleIp();
        address.setText(ip == null ? "POD_TRUCK_URL=(turn on Tailscale on this phone)" : "POD_TRUCK_URL=http://" + ip + ":" + LinkService.PORT);
        key.setText("POD_TRUCK_KEY=" + LinkService.key(this));
    }

    @Override protected void onResume() { super.onResume(); handler.post(tick); }
    @Override protected void onPause() { handler.removeCallbacks(tick); super.onPause(); }
}
