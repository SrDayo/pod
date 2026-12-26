package com.pod.truck;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;
import android.view.WindowManager;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The head unit says it runs Android 15, but underneath it is much older Android.
 * So every newer call is tried first and falls back to the old way if it isn't there.
 */
final class Compat {
    private Compat() { }

    static void startService(Context ctx) { startService(ctx, false); }

    /** greet: the unit just turned on, so Pod says hi. */
    static void startService(Context ctx, boolean greet) {
        Intent i = new Intent(ctx, PodService.class).putExtra("greet", greet);
        try {
            if (Build.VERSION.SDK_INT >= 26) { ctx.startForegroundService(i); return; }
        } catch (Throwable ignored) { }
        try { ctx.startService(i); } catch (Throwable ignored) { }
    }

    @SuppressWarnings("deprecation")
    static Notification notification(Context ctx, String text) {
        Notification.Builder b = null;
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
                nm.createNotificationChannel(new NotificationChannel("pod", "Pod", NotificationManager.IMPORTANCE_LOW));
                b = new Notification.Builder(ctx, "pod");
            } catch (Throwable ignored) { b = null; }
        }
        if (b == null) b = new Notification.Builder(ctx).setPriority(Notification.PRIORITY_MIN);
        return b.setSmallIcon(R.mipmap.ic_launcher).setContentTitle("Pod").setContentText(text).setOngoing(true).build();
    }

    static boolean canDrawOverlays(Context ctx) {
        try { if (Build.VERSION.SDK_INT >= 23) return Settings.canDrawOverlays(ctx); } catch (Throwable ignored) { }
        return true;
    }

    /** Window types to try for the pop-up, newest first. */
    @SuppressWarnings("deprecation")
    @SuppressLint("InlinedApi")
    static int[] overlayTypes() {
        return new int[]{
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,   // Android 8+
            WindowManager.LayoutParams.TYPE_PHONE,                 // older
            WindowManager.LayoutParams.TYPE_SYSTEM_ALERT,
        };
    }

    /** This unit's IPv4 addresses, so the settings panel can show where Pod can reach it. */
    static List<String> addresses() {
        List<String> out = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses()))
                    if (a instanceof Inet4Address) out.add(a.getHostAddress() + "  (" + ni.getName() + ")");
            }
        } catch (Throwable ignored) { }
        return out;
    }
}
