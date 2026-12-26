package com.pod.truck;

import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.SystemClock;

/**
 * The GPS: speed, heading and this drive's trip (time, miles, average speed). Runs in Pod's
 * background service so the trip keeps counting while Android Auto or Maps is on screen.
 * A new trip starts when the unit starts, or after 20 minutes parked with no movement.
 */
final class Trip {
    static volatile float speedMs = -1;       // -1 = no GPS fix right now
    static volatile float bearing = -1;       // degrees, -1 = unknown (stopped)
    static volatile long fixAt = 0;           // uptime of the last fix
    static volatile double lat = Double.NaN, lon = Double.NaN;
    static volatile long startedAt = SystemClock.uptimeMillis();
    static volatile double meters = 0;
    static volatile long movingMs = 0;

    private static Location last;
    private static long lastMovingAt = SystemClock.uptimeMillis();
    private static boolean running = false;

    private static final LocationListener gps = new LocationListener() {
        @Override public void onLocationChanged(Location l) { fix(l); }
        @Override public void onStatusChanged(String p, int s, Bundle b) { }
        @Override public void onProviderEnabled(String p) { }
        @Override public void onProviderDisabled(String p) { speedMs = -1; }
    };

    private Trip() { }

    /** Start the GPS if it isn't running (needs the location permission). */
    static synchronized void start(Context c) {
        if (running) return;
        try {
            LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, gps);
            running = true;
        } catch (Throwable ignored) { }   // no permission yet or no GPS
    }

    static synchronized void fix(Location l) {
        long now = SystemClock.uptimeMillis();
        speedMs = l.hasSpeed() ? l.getSpeed() : -1;
        bearing = l.hasBearing() && speedMs > 2 ? l.getBearing() : -1;
        lat = l.getLatitude(); lon = l.getLongitude();
        boolean moving = speedMs > 1.5f;
        if (moving) {
            if (now - lastMovingAt > 20 * 60000) newTrip(now);   // parked a while: this is a new drive
            if (fixAt > 0 && now - fixAt < 5000) movingMs += now - fixAt;
            lastMovingAt = now;
        }
        // add up distance, ignoring GPS wobble while parked and bad fixes
        if (last != null && moving && l.getAccuracy() < 30) meters += last.distanceTo(l);
        if (l.getAccuracy() < 30) last = l;
        fixAt = now;
    }

    private static void newTrip(long now) { startedAt = now; meters = 0; movingMs = 0; last = null; }

    /** The current speed, or -1 if the last fix is too old. */
    static float speed() { return fixAt > 0 && SystemClock.uptimeMillis() - fixAt < 5000 ? speedMs : -1; }

    static String compass() {
        float b = bearing;
        if (b < 0 || speed() < 0) return "";
        String[] dirs = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        return dirs[Math.round(b / 45f) % 8];
    }

    /** "18 min · 6.2 mi · avg 34 mph · NE" */
    static String summary(boolean kmh) {
        long mins = (SystemClock.uptimeMillis() - startedAt) / 60000;
        String time = mins < 60 ? mins + " min" : (mins / 60) + " h " + (mins % 60) + " min";
        double dist = kmh ? meters / 1000 : meters / 1609.344;
        String u = kmh ? "km" : "mi";
        StringBuilder s = new StringBuilder(time).append("  \u00B7  ").append(String.format(java.util.Locale.US, "%.1f ", dist)).append(u);
        if (movingMs > 60000) {
            double avg = (meters / (movingMs / 1000.0)) * (kmh ? 3.6 : 2.23694);
            s.append("  \u00B7  avg ").append(Math.round(avg)).append(kmh ? " km/h" : " mph");
        }
        String c = compass();
        if (c.length() > 0) s.append("  \u00B7  ").append(c);
        return s.toString();
    }
}
