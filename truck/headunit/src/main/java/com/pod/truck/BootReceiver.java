package com.pod.truck;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Starts Pod when the head unit turns on, so you never open it yourself. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent intent) {
        Compat.startService(ctx, true);
        if (PodService.prefs(ctx).getBoolean("openOnStart", true)) {
            try {
                ctx.startActivity(new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Throwable ignored) { }
        }
    }
}
