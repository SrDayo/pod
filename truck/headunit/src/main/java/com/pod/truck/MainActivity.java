package com.pod.truck;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * The full Pod screen: clock and speed on top, the orb, Pod's latest message,
 * and big buttons for the apps you use while driving. Swipe up for earlier messages.
 */
public class MainActivity extends Activity {
    static volatile boolean visible = false;

    private static final int DIM = 0xFF8F82AD, SOFT = 0xFFD8CCF5, BG = 0xFF0B0714;

    private OrbView orb;
    private SkyView sky;
    private View controls;
    private boolean controlsHidden = false, swallowing = false;
    private TextView hideToggle, autoBtToggle, song, playPause;
    private View songRow;
    private static final long HIDE_AFTER_MS = 8000;
    private final Runnable hideControls = new Runnable() { @Override public void run() { setControlsHidden(true); } };
    private Popup testPopup;
    private TextView clock, date, speed, units, title, text, when, hint, info, speakToggle;
    private final Button[] slotButtons = new Button[AppSlots.NAMES.length];
    private final AppSlots.App[] slotApps = new AppSlots.App[AppSlots.NAMES.length];
    private View settings, history;
    private LinearLayout historyList;
    private GestureDetector gestures;
    private TextView trip, nightToggle, greetToggle;
    private View nightShade;
    private Boolean nightShown = null;
    private String shownClock = "";

    private final Handler handler = new Handler();
    private final Runnable tick = new Runnable() {
        @Override public void run() { tick(); handler.postDelayed(this, 1000); }
    };
    private final BroadcastReceiver onMessage = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { refreshMessage(); orb.pulse(); }
    };

    // ---- small helpers ------------------------------------------------------------------

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private SharedPreferences prefs() { return PodService.prefs(this); }

    private TextView label(float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private GradientDrawable box(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    private Button button(String s, int heightDp, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        b.setBackgroundDrawable(box(0x8C2A1D4A, 14));
        b.setOnClickListener(l);
        b.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(heightDp)));
        return b;
    }

    private LinearLayout.LayoutParams margins(LinearLayout.LayoutParams lp, int l, int t, int r, int b) {
        lp.setMargins(dp(l), dp(t), dp(r), dp(b));
        return lp;
    }

    // ---- building the screen ------------------------------------------------------------

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Compat.startService(this);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF07060D);
        sky = new SkyView(this);
        root.addView(sky, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(12), dp(18), dp(14));
        col.addView(topBar());
        trip = label(15, DIM, false);
        trip.setPadding(0, dp(2), 0, 0);
        col.addView(trip);

        orb = new OrbView(this);
        orb.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { orb.wiggle(); } });
        col.addView(orb, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        col.addView(songRow());
        col.addView(messageBlock());
        controls = appButtons();
        col.addView(controls);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        // night mode: a dark veil over the screen (taps go straight through it)
        nightShade = new View(this);
        nightShade.setBackgroundColor(0x8C000000);
        nightShade.setVisibility(View.GONE);
        root.addView(nightShade, new FrameLayout.LayoutParams(-1, -1));

        history = historyPanel();
        root.addView(history, new FrameLayout.LayoutParams(-1, -1));
        settings = settingsPanel();
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        slp.setMargins(dp(14), dp(14), dp(14), dp(14));
        root.addView(settings, slp);

        // Swipe up anywhere for earlier messages; swipe down to close them.
        gestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (e1 == null || e2 == null || Math.abs(vy) < Math.abs(vx) * 1.5f) return false;
                if (vy < -800 && e1.getY() - e2.getY() > dp(80) && history.getVisibility() != View.VISIBLE
                        && settings.getVisibility() != View.VISIBLE) { openHistory(); return true; }
                if (vy > 800 && e2.getY() - e1.getY() > dp(80) && history.getVisibility() == View.VISIBLE) {
                    history.setVisibility(View.GONE); return true;
                }
                return false;
            }
        });

        setContentView(root);
        askLocation();
    }

    private View topBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.TOP);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        clock = label(52, Color.WHITE, true);
        date = label(17, DIM, false);
        left.addView(clock);
        left.addView(date);
        bar.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.END);
        speed = label(52, Color.WHITE, true);
        units = label(17, DIM, false);
        right.addView(speed);
        right.addView(units);
        right.setOnClickListener(new View.OnClickListener() {   // tap the speed to switch mph / km/h
            @Override public void onClick(View v) { prefs().edit().putBoolean("kmh", !prefs().getBoolean("kmh", false)).apply(); showSpeed(); }
        });
        bar.addView(right);

        TextView gear = label(28, DIM, false);
        gear.setText("\u2699");
        gear.setPadding(dp(18), dp(4), dp(2), dp(4));
        gear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                refreshInfo();
                settings.setVisibility(settings.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
            }
        });
        bar.addView(gear);
        return bar;
    }

    /** What's playing, with previous / play-pause / next. Tap the song to open Bluetooth music. */
    private View songRow() {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(14), dp(6), dp(6), dp(6));
        r.setBackgroundDrawable(box(0x59211640, 16));
        song = label(18, SOFT, false);
        song.setSingleLine(true);
        song.setEllipsize(TextUtils.TruncateAt.END);
        song.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { BtMusic.open(MainActivity.this); } });
        r.addView(song, new LinearLayout.LayoutParams(0, -2, 1));
        String[] icons = {"\u25C0\u25C0", "\u25B6", "\u25B6\u25B6"};
        final int[] keys = {android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            android.view.KeyEvent.KEYCODE_MEDIA_NEXT};
        for (int i = 0; i < 3; i++) {
            final int k = keys[i];
            TextView b = label(26, Color.WHITE, false);
            b.setText(icons[i]);
            b.setGravity(Gravity.CENTER);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { MediaWatcher.control(MainActivity.this, k); }
            });
            if (i == 1) playPause = b;
            r.addView(b, new LinearLayout.LayoutParams(dp(58), dp(52)));
        }
        songRow = r;
        r.setVisibility(View.GONE);
        LinearLayout.LayoutParams lp = margins(new LinearLayout.LayoutParams(-1, -2), 0, 0, 0, 6);
        r.setLayoutParams(lp);
        return r;
    }

    private void refreshSong() {
        String t = MediaWatcher.title;
        if (t == null || t.length() == 0) { songRow.setVisibility(View.GONE); return; }
        songRow.setVisibility(View.VISIBLE);
        String a = MediaWatcher.artist;
        song.setText("\u266A  " + t + (a == null || a.length() == 0 ? "" : "  \u00B7  " + a));
        playPause.setText(MediaWatcher.playing ? "\u275A\u275A" : "\u25B6");
    }

    private View messageBlock() {
        LinearLayout m = new LinearLayout(this);
        m.setOrientation(LinearLayout.VERTICAL);
        m.setGravity(Gravity.CENTER_HORIZONTAL);
        m.setPadding(dp(8), dp(4), dp(8), dp(10));
        title = label(24, Color.WHITE, true);
        text = label(19, SOFT, false);
        when = label(13, DIM, false);
        hint = label(13, DIM, false);
        hint.setText("Swipe up for earlier messages");
        for (TextView t : new TextView[]{title, text, when, hint}) { t.setGravity(Gravity.CENTER_HORIZONTAL); m.addView(t); }
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        text.setMaxLines(3);
        text.setEllipsize(TextUtils.TruncateAt.END);
        m.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { openHistory(); } });
        return m;
    }

    private View appButtons() {
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        for (int row = 0; row < 2; row++) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < 2; c++) {
                final int slot = row * 2 + c;
                Button b = button(AppSlots.NAMES[slot], 76, new View.OnClickListener() {
                    @Override public void onClick(View v) { openSlot(slot); }
                });
                b.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override public boolean onLongClick(View v) { pickSlot(slot, false); return true; }
                });
                slotButtons[slot] = b;
                r.addView(b, margins(new LinearLayout.LayoutParams(0, dp(76), 1), c == 0 ? 0 : 5, 5, c == 0 ? 5 : 0, 5));
            }
            grid.addView(r);
        }
        Button all = button("All apps", 50, new View.OnClickListener() {
            @Override public void onClick(View v) {
                AppSlots.choose(MainActivity.this, "All apps", new AppSlots.Picked() {
                    @Override public void onPicked(AppSlots.App a) { AppSlots.launch(MainActivity.this, a); }
                });
            }
        });
        all.setTextColor(SOFT);
        all.setBackgroundDrawable(box(0x66150E24, 14));
        all.setLayoutParams(margins(new LinearLayout.LayoutParams(-1, dp(50)), 0, 5, 0, 0));
        grid.addView(all);
        return grid;
    }

    private View historyPanel() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setBackgroundColor(0xF207060D);
        p.setPadding(dp(20), dp(18), dp(20), dp(18));
        p.setClickable(true);   // don't let taps fall through to the buttons underneath

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView h = label(26, Color.WHITE, true);
        h.setText("Pod's messages");
        head.addView(h, new LinearLayout.LayoutParams(0, -2, 1));
        TextView close = label(20, SOFT, false);
        close.setText("Close");
        close.setPadding(dp(16), dp(10), dp(4), dp(10));
        close.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { history.setVisibility(View.GONE); } });
        head.addView(close);
        p.addView(head);

        ScrollView scroll = new ScrollView(this);
        historyList = new LinearLayout(this);
        historyList.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(historyList);
        p.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        p.addView(button("Clear all", 50, new View.OnClickListener() {
            @Override public void onClick(View v) {
                History.clear(MainActivity.this);
                PodService.lastAt = 0;
                fillHistory();
                refreshMessage();
            }
        }));
        p.setVisibility(View.GONE);
        return p;
    }

    private View settingsPanel() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(20), dp(18), dp(20), dp(18));
        GradientDrawable bg = box(0xF5150E24, 18);
        bg.setStroke(dp(1), 0xFF4B3880);
        p.setBackgroundDrawable(bg);
        p.setClickable(true);

        info = label(15, SOFT, false);
        p.addView(info);
        View.OnClickListener toggleSpeak = new View.OnClickListener() {
            @Override public void onClick(View v) { prefs().edit().putBoolean("speak", !Speaker.enabled(MainActivity.this)).apply(); refreshInfo(); }
        };
        Button speak = button("", 52, toggleSpeak);
        speakToggle = speak;
        p.addView(spaced(speak));
        Button hide = button("", 52, new View.OnClickListener() {
            @Override public void onClick(View v) { prefs().edit().putBoolean("autohide", !autoHide()).apply(); refreshInfo(); poke(); }
        });
        hideToggle = hide;
        p.addView(spaced(hide));
        Button nightB = button("", 52, new View.OnClickListener() {
            @Override public void onClick(View v) {
                prefs().edit().putInt("night", (Night.mode(MainActivity.this) + 1) % 3).apply();
                nightShown = null; applyNight(); refreshInfo();
            }
        });
        nightToggle = nightB;
        p.addView(spaced(nightB));
        Button greetB = button("", 52, new View.OnClickListener() {
            @Override public void onClick(View v) { prefs().edit().putBoolean("greet", !PodService.greetOn(MainActivity.this)).apply(); refreshInfo(); }
        });
        greetToggle = greetB;
        p.addView(spaced(greetB));
        Button autoBt = button("", 52, new View.OnClickListener() {
            @Override public void onClick(View v) { prefs().edit().putBoolean("autobt", !BtMusic.autoOn(MainActivity.this)).apply(); refreshInfo(); }
        });
        autoBtToggle = autoBt;
        p.addView(spaced(autoBt));
        p.addView(spaced(button("Open Bluetooth music now", 52, new View.OnClickListener() {
            @Override public void onClick(View v) {
                settings.setVisibility(View.GONE);
                if (!BtMusic.open(MainActivity.this))
                    Toast.makeText(MainActivity.this, "Couldn't find the Bluetooth music app. Hold the Music button to pick it.", Toast.LENGTH_LONG).show();
            }
        })));
        p.addView(spaced(button("Show song names (allow access)", 52, new View.OnClickListener() {
            @Override public void onClick(View v) { openListenerSettings(); }
        })));
        p.addView(spaced(button("Show test message", 52, new View.OnClickListener() {
            @Override public void onClick(View v) { testMessage(); }
        })));
        p.addView(spaced(button("Allow pop-ups over other apps", 52, new View.OnClickListener() {
            @Override public void onClick(View v) { openOverlaySettings(); }
        })));
        p.addView(spaced(button("Make Pod the home screen", 52, new View.OnClickListener() {
            @Override public void onClick(View v) { openHomeSettings(); }
        })));
        p.addView(spaced(button("Forget paired phone", 52, new View.OnClickListener() {
            @Override public void onClick(View v) { prefs().edit().remove("token").apply(); refreshInfo(); }
        })));
        p.addView(spaced(button("Close", 52, new View.OnClickListener() {
            @Override public void onClick(View v) { settings.setVisibility(View.GONE); }
        })));
        ScrollView s = new ScrollView(this);
        s.addView(p);
        s.setVisibility(View.GONE);
        return s;
    }

    private View spaced(View v) {
        v.setLayoutParams(margins(new LinearLayout.LayoutParams(-1, dp(52)), 0, 8, 0, 0));
        return v;
    }

    // ---- what the screen does -----------------------------------------------------------

    private void tick() {
        Date now = new Date();
        String c = DateFormat.getTimeFormat(this).format(now);
        if (!c.equals(shownClock)) {
            shownClock = c;
            sky.refresh();
            clock.setText(c);
            date.setText(DateFormat.format("EEEE, MMM d", now));
            refreshMessage();   // keeps "5 minutes ago" current
        }
        refreshSong();
        showSpeed();
        trip.setText(Trip.summary(prefs().getBoolean("kmh", false)));
        applyNight();
    }

    private static CharSequence ago(long at) {
        long now = System.currentTimeMillis();
        if (now - at < 60000) return "Just now";
        return DateUtils.getRelativeTimeSpanString(at, now, DateUtils.MINUTE_IN_MILLIS);
    }

    private void showSpeed() {
        boolean kmh = prefs().getBoolean("kmh", false);
        units.setText(kmh ? "km/h" : "mph");
        float ms = Trip.speed();
        if (ms < 0) { speed.setText("--"); return; }
        float v = ms * (kmh ? 3.6f : 2.23694f);
        speed.setText(String.valueOf(v < 1 ? 0 : Math.round(v)));
    }

    private void refreshMessage() {
        if (PodService.lastAt == 0) {
            History.Item last = History.latest(this);
            if (last != null) { PodService.lastTitle = last.title; PodService.lastText = last.text; PodService.lastAt = last.at; }
        }
        if (PodService.lastAt == 0) {
            title.setText("Pod");
            text.setText("Waiting for messages");
            when.setText("");
        } else {
            title.setText(PodService.lastTitle);
            text.setText(PodService.lastText);
            text.setVisibility(PodService.lastText.length() == 0 ? View.GONE : View.VISIBLE);
            when.setText(ago(PodService.lastAt));
        }
        hint.setVisibility(History.all(this).size() <= 1 ? View.GONE : controlsHidden ? View.INVISIBLE : View.VISIBLE);
    }

    private void refreshInfo() {
        StringBuilder s = new StringBuilder();
        s.append(PodService.listening ? "Listening for Pod on port " + PodService.PORT : "Not listening yet. " + PodService.problem);
        s.append("\nAddresses:");
        for (String a : Compat.addresses()) s.append("\n  ").append(a);
        s.append("\nPop-ups over other apps: ").append(Compat.canDrawOverlays(this) ? "allowed" : "NOT allowed (tap below)");
        s.append("\nPaired phone: ").append(prefs().getString("token", "").length() > 0 ? "yes" : "not yet");
        String voice = Speaker.get(this).status();
        s.append("\nVoice: ").append(voice.equals("missing")
            ? "none on this unit. Install \"Speech Services by Google\" from the Play Store." : voice);
        s.append("\nBluetooth music app: ").append(BtMusic.describe(this));
        s.append("\nSong names: ").append(MediaWatcher.allowed(this) ? "allowed" : "not allowed yet (tap below, turn on Pod)");
        s.append("\nTip: hold an app button to change which app it opens.");
        info.setText(s);
        speakToggle.setText("Read messages out loud: " + (Speaker.enabled(this) ? "ON" : "OFF"));
        nightToggle.setText("Night mode: " + Night.MODES[Night.mode(this)] + (Night.now(this) ? "  (dark now)" : ""));
        greetToggle.setText("Say hi when the truck starts: " + (PodService.greetOn(this) ? "ON" : "OFF"));
        autoBtToggle.setText("Bluetooth music when phone connects: " + (BtMusic.autoOn(this) ? "ON" : "OFF"));
        hideToggle.setText("Hide buttons when not in use: " + (autoHide() ? "ON" : "OFF"));
    }

    private void refreshSlots() {
        List<AppSlots.App> apps = AppSlots.installed(this);
        for (int i = 0; i < slotButtons.length; i++) {
            slotApps[i] = AppSlots.resolve(this, i, apps);
            String sub = slotApps[i] == null ? "Tap to choose" : slotApps[i].label;
            String name = AppSlots.NAMES[i];
            if (slotApps[i] != null && slotApps[i].label.equalsIgnoreCase(name)) sub = "";
            SpannableString s = new SpannableString(sub.length() == 0 ? name : name + "\n" + sub);
            if (sub.length() > 0) s.setSpan(new RelativeSizeSpan(0.7f), name.length() + 1, s.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            slotButtons[i].setText(s);
        }
    }

    private void openSlot(int slot) {
        if (slotApps[slot] != null) AppSlots.launch(this, slotApps[slot]);
        else pickSlot(slot, true);
    }

    private void pickSlot(final int slot, final boolean openAfter) {
        AppSlots.choose(this, "App for the " + AppSlots.NAMES[slot] + " button", new AppSlots.Picked() {
            @Override public void onPicked(AppSlots.App a) {
                AppSlots.save(MainActivity.this, slot, a);
                refreshSlots();
                if (openAfter) AppSlots.launch(MainActivity.this, a);
            }
        });
    }

    private void openHistory() {
        fillHistory();
        history.setVisibility(View.VISIBLE);
    }

    private void fillHistory() {
        historyList.removeAllViews();
        List<History.Item> items = History.all(this);
        if (items.isEmpty()) {
            TextView t = label(18, DIM, false);
            t.setText("No messages yet.");
            t.setPadding(0, dp(20), 0, 0);
            historyList.addView(t);
            return;
        }
        for (History.Item it : items) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(14), dp(12), dp(14), dp(12));
            row.setBackgroundDrawable(box(0x80211640, 14));
            TextView w = label(13, DIM, false);
            w.setText(DateFormat.getTimeFormat(this).format(new Date(it.at)) + "  ·  " + ago(it.at));
            TextView t = label(20, Color.WHITE, true);
            t.setText(it.title);
            row.addView(w);
            row.addView(t);
            if (it.text.length() > 0) { TextView x = label(17, SOFT, false); x.setText(it.text); row.addView(x); }
            historyList.addView(row, margins(new LinearLayout.LayoutParams(-1, -2), 0, 10, 0, 0));
        }
    }

    private void testMessage() {
        settings.setVisibility(View.GONE);
        String t = "Hey, it's Pod", x = "This is how my messages will look.";
        PodService.lastTitle = t; PodService.lastText = x; PodService.lastAt = System.currentTimeMillis();
        History.add(this, t, x, PodService.lastAt);
        Speaker.get(this).say(t, x);
        refreshMessage();
        OrbView.burstAt = SystemClock.uptimeMillis();
        if (testPopup == null) testPopup = new Popup(getApplicationContext());
        if (!testPopup.show(t, x))
            Toast.makeText(this, "Pop-ups aren't allowed yet. Tap the gear, then 'Allow pop-ups over other apps'.", Toast.LENGTH_LONG).show();
    }

    private void openOverlaySettings() {
        try {
            startActivity(new Intent("android.settings.action.MANAGE_OVERLAY_PERMISSION", Uri.parse("package:" + getPackageName())));
            return;
        } catch (Throwable ignored) { }
        try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
        catch (Throwable ignored) { }
    }

    private void openListenerSettings() {
        try { startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")); return; } catch (Throwable ignored) { }
        try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Throwable ignored) { }
        Toast.makeText(this, "Find \"Notification access\" and turn on Pod.", Toast.LENGTH_LONG).show();
    }

    private void openHomeSettings() {
        try { startActivity(new Intent(Settings.ACTION_HOME_SETTINGS)); return; } catch (Throwable ignored) { }
        try {
            // Older units: pressing Home shows "Which home screen?" Pick Pod and "Always".
            startActivity(Intent.createChooser(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), "Choose Pod"));
        } catch (Throwable ignored) {
            Toast.makeText(this, "Press the Home button and pick Pod, then 'Always'.", Toast.LENGTH_LONG).show();
        }
    }

    private void askLocation() {
        try {
            // location for the speed, and "hear what's playing" so the orb bumps to the beat
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                    || checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.RECORD_AUDIO}, 1);
        } catch (Throwable ignored) { }   // older Android: allowed at install
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        startGps();
        Compat.startService(this);
    }

    private void startGps() {
        Trip.start(getApplicationContext());   // the GPS lives in Pod's background service
    }

    /** Night mode: dim this screen and lay a dark veil over it once it's dark out. */
    private void applyNight() {
        boolean night = Night.now(this);
        if (nightShown != null && nightShown == night) return;
        nightShown = night;
        nightShade.setVisibility(night ? View.VISIBLE : View.GONE);
        try {
            android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.screenBrightness = night ? 0.15f : -1f;   // -1: the unit's own brightness
            getWindow().setAttributes(lp);
        } catch (Throwable ignored) { }
    }

    // ---- lifecycle ----------------------------------------------------------------------

    // ---- hiding the buttons -------------------------------------------------------------

    private boolean autoHide() { return prefs().getBoolean("autohide", true); }

    private boolean panelOpen() {
        return settings.getVisibility() == View.VISIBLE || history.getVisibility() == View.VISIBLE;
    }

    /** Someone touched the screen: show the buttons and start the hide timer again. */
    private void poke() {
        handler.removeCallbacks(hideControls);
        if (controlsHidden) setControlsHidden(false);
        if (autoHide()) handler.postDelayed(hideControls, HIDE_AFTER_MS);
    }

    private void setControlsHidden(boolean hide) {
        if (hide && (panelOpen() || !autoHide())) { handler.postDelayed(hideControls, HIDE_AFTER_MS); return; }
        controlsHidden = hide;
        final View[] views = {controls, hint};
        for (final View v : views) {
            if (v == hint && History.all(this).size() <= 1) continue;
            v.animate().cancel();
            if (hide) {
                v.animate().alpha(0f).setDuration(600).withEndAction(new Runnable() {
                    @Override public void run() { if (controlsHidden) v.setVisibility(View.INVISIBLE); }
                });
            } else {
                v.setVisibility(View.VISIBLE);
                v.animate().alpha(1f).setDuration(200);
            }
        }
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            // While the buttons are hidden, the first touch only brings them back.
            swallowing = controlsHidden && !panelOpen();
            poke();
        }
        if (swallowing) {
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) swallowing = false;
            return true;
        }
        if (gestures != null && gestures.onTouchEvent(e)) {
            e.setAction(MotionEvent.ACTION_CANCEL);   // the swipe was ours: don't also press a button
        }
        return super.dispatchTouchEvent(e);
    }

    @Override public void onBackPressed() {
        if (settings.getVisibility() == View.VISIBLE) settings.setVisibility(View.GONE);
        else if (history.getVisibility() == View.VISIBLE) history.setVisibility(View.GONE);
        else moveTaskToBack(true);   // never close: Pod may be the home screen
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        registerReceiver(onMessage, new IntentFilter(PodService.ACTION_MESSAGE));
        shownClock = "";
        handler.post(tick);
        refreshSlots();
        refreshMessage();
        showSpeed();
        startGps();
        controlsHidden = true;   // so poke() brings everything fully back
        poke();
    }

    @Override protected void onPause() {
        visible = false;
        try { unregisterReceiver(onMessage); } catch (Throwable ignored) { }
        handler.removeCallbacks(tick);
        handler.removeCallbacks(hideControls);
        super.onPause();
    }
}
