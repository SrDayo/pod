package com.pod.truck;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The big app buttons. Each one guesses a good app the first time (by package
 * or name), and a long press lets you pick any app for it instead.
 */
final class AppSlots {
    static final String[] NAMES = {"Android Auto", "Maps", "Music", "Radio"};

    /** Known package names, tried first, then words to look for in app names. */
    private static final String[][] PACKAGES = {
        {"com.zjinnova.zlink", "com.zjinnova.zlink5", "com.zjinnova.zlinkpro", "com.suding.speedplay", "com.carlinkit.autokit",
         "com.google.android.projection.gearhead"},
        {"com.google.android.apps.maps", "com.waze", "com.here.app.maps", "net.osmand"},
        {"com.spotify.music", "com.google.android.apps.youtube.music", "com.pandora.android", "com.amazon.mp3", "com.apple.android.music"},
        {},
    };
    private static final String[][] WORDS = {
        {"zlink", "android auto", "carplay", "autokit", "carlink", "phone link", "auto link"},
        {"maps", "waze", "navi", "gps"},
        {"music", "spotify", "player", "media"},
        {"radio", "fm"},
    };

    static final class App {
        final String label, pkg, cls;
        App(String label, String pkg, String cls) { this.label = label; this.pkg = pkg; this.cls = cls; }
    }

    private AppSlots() { }

    static List<App> installed(Context c) {
        PackageManager pm = c.getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<App> out = new ArrayList<>();
        try {
            for (ResolveInfo r : pm.queryIntentActivities(i, 0)) {
                if (c.getPackageName().equals(r.activityInfo.packageName)) continue;
                out.add(new App(String.valueOf(r.loadLabel(pm)), r.activityInfo.packageName, r.activityInfo.name));
            }
        } catch (Throwable ignored) { }
        Collections.sort(out, new Comparator<App>() {
            @Override public int compare(App a, App b) { return a.label.compareToIgnoreCase(b.label); }
        });
        return out;
    }

    /** The app for a button: the one you picked, or the best guess. Null if nothing fits. */
    static App resolve(Context c, int slot, List<App> apps) {
        String saved = PodService.prefs(c).getString("slot" + slot, "");
        for (App a : apps) if ((a.pkg + "/" + a.cls).equals(saved)) return a;
        for (String p : PACKAGES[slot]) for (App a : apps) if (a.pkg.equals(p)) return a;
        for (String w : WORDS[slot])
            for (App a : apps) if (a.label.toLowerCase(Locale.US).contains(w) || a.pkg.toLowerCase(Locale.US).contains(w.replace(" ", ""))) return a;
        return null;
    }

    static void launch(Context c, App a) {
        try {
            c.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(a.pkg, a.cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
        } catch (Throwable t) {
            Toast.makeText(c, "Couldn't open " + a.label, Toast.LENGTH_SHORT).show();
        }
    }

    interface Picked { void onPicked(App a); }

    /** A list of every app. Used to choose a button's app, and as the "All apps" drawer. */
    static void choose(Context c, String title, final Picked picked) {
        final List<App> apps = installed(c);
        String[] labels = new String[apps.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = apps.get(i).label;
        new AlertDialog.Builder(c)
            .setTitle(title)
            .setItems(labels, new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int which) { picked.onPicked(apps.get(which)); }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    static void save(Context c, int slot, App a) {
        PodService.prefs(c).edit().putString("slot" + slot, a.pkg + "/" + a.cls).apply();
    }
}
