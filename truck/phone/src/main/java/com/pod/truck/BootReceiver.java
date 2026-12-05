package com.pod.truck;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Starts Pod Link again after the phone restarts. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent intent) {
        if (LinkService.prefs(ctx).getString("ssid", "").length() > 0) LinkService.start(ctx);
    }
}
