package com.pod.truck;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import java.util.List;
import java.util.Locale;

/**
 * The head unit only plays phone music after its Bluetooth app's music page is opened. This finds
 * that page, and (if turned on) opens it by itself when the phone connects, presses play, and then
 * goes back to Pod.
 */
final class BtMusic {
    private static ComponentName found;
    private static long lastAutoAt = 0;

    private BtMusic() { }

    static boolean autoOn(Context c) { return PodService.prefs(c).getBoolean("autobt", false); }

    /** The Bluetooth music page, or null if this unit doesn't seem to have one. */
    static synchronized ComponentName find(Context c) {
        String saved = PodService.prefs(c).getString("btmusic", "");
        if (saved.length() > 0) return ComponentName.unflattenFromString(saved);
        if (found != null) return found;
        // an app picked for the Music button that looks like Bluetooth counts too
        String slot = PodService.prefs(c).getString("slot2", "");
        String low = slot.toLowerCase(Locale.US);
        if (low.contains("bluetooth") || low.contains("bt")) return ComponentName.unflattenFromString(slot);
        PackageManager pm = c.getPackageManager();
        int bestScore = 0;
        try {
            for (ApplicationInfo a : pm.getInstalledApplications(0)) {
                String pkg = a.packageName.toLowerCase(Locale.US);
                String label = String.valueOf(pm.getApplicationLabel(a)).toLowerCase(Locale.US);
                boolean bt = pkg.contains("bluetooth") || pkg.contains(".bt") || pkg.contains("bt.")
                    || label.contains("bluetooth") || label.startsWith("bt") || label.contains("蓝牙");
                if (!bt || pkg.equals("com.android.bluetooth") || pkg.contains("settings")) continue;
                // never the hidden test and log tools (like "BT Tool")
                if (bad(pkg) || bad(label)) continue;
                PackageInfo info;
                try { info = pm.getPackageInfo(a.packageName, PackageManager.GET_ACTIVITIES); }
                catch (Throwable t) { continue; }
                if (info.activities == null) continue;
                for (ActivityInfo ai : info.activities) {
                    if (!ai.exported) continue;
                    String n = ai.name.toLowerCase(Locale.US);
                    if (bad(n)) continue;
                    // only a page that is clearly the music page
                    int score = n.contains("music") ? 10 : n.contains("a2dp") ? 9 : 0;
                    if (label.contains("music")) score += 3;
                    if (score > bestScore) { bestScore = score; found = new ComponentName(ai.packageName, ai.name); }
                }
            }
        } catch (Throwable ignored) { }
        return found;
    }

    private static boolean bad(String s) {
        for (String w : new String[]{"tool", "test", "log", "engineer", "debug", "mtk", "mock", "factory", "setting"})
            if (s.contains(w)) return true;
        return false;
    }

    static String describe(Context c) {
        ComponentName cn = find(c);
        return cn == null ? "not found" : cn.getPackageName() + "/" + cn.getShortClassName();
    }

    /** Opens the Bluetooth music page. False if there isn't one or it won't open. */
    static boolean open(Context c) {
        ComponentName cn = find(c);
        if (cn == null) return false;
        try {
            c.startActivity(new Intent(Intent.ACTION_MAIN).setComponent(cn).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (Throwable t) {
            try {
                Intent i = c.getPackageManager().getLaunchIntentForPackage(cn.getPackageName());
                if (i != null) { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true; }
            } catch (Throwable ignored) { }
        }
        return false;
    }

    /** Open Bluetooth music, press play, then come back to Pod if Pod was on screen. */
    static void switchTo(final Context c) {
        final boolean podWasUp = MainActivity.visible;
        if (!open(c)) { MediaWatcher.key(c, KeyEvent.KEYCODE_MEDIA_PLAY); return; }
        final Handler h = new Handler(Looper.getMainLooper());
        h.postDelayed(new Runnable() {
            @Override public void run() {
                if (!MediaWatcher.playing) MediaWatcher.key(c, KeyEvent.KEYCODE_MEDIA_PLAY);
                if (podWasUp) h.postDelayed(new Runnable() {
                    @Override public void run() {
                        try {
                            c.startActivity(new Intent(c, MainActivity.class)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
                        } catch (Throwable ignored) { }
                    }
                }, 1500);
            }
        }, 2500);
    }

    /** When the phone connects over Bluetooth, switch to its music (once per connection). */
    static void listen(final Context c) {
        IntentFilter f = new IntentFilter();
        f.addAction("android.bluetooth.device.action.ACL_CONNECTED");
        f.addAction("android.bluetooth.a2dp-sink.profile.action.CONNECTION_STATE_CHANGED");
        try {
            c.registerReceiver(new BroadcastReceiver() {
                @Override public void onReceive(Context ctx, Intent i) {
                    if (i.getAction() != null && i.getAction().contains("a2dp-sink")
                        && i.getIntExtra("android.bluetooth.profile.extra.STATE", -1) != 2) return;   // 2 = connected
                    long now = SystemClock.uptimeMillis();
                    if (!autoOn(c) || now - lastAutoAt < 30000) return;
                    lastAutoAt = now;
                    // give the phone a few seconds to finish connecting
                    new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                        @Override public void run() { switchTo(c); }
                    }, 4000);
                }
            }, f);
        } catch (Throwable ignored) { }
    }
}
