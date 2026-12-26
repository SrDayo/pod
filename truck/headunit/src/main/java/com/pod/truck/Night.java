package com.pod.truck;

import android.content.Context;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * Night mode: is it dark out? Uses sunset and sunrise for where the truck is (from the GPS);
 * before the first GPS fix, 7 pm to 7 am. The setting can also force it on or off.
 */
final class Night {
    static final String[] MODES = {"Auto", "On", "Off"};

    private Night() { }

    static int mode(Context c) { return PodService.prefs(c).getInt("night", 0); }

    static boolean now(Context c) {
        int m = mode(c);
        if (m == 1) return true;
        if (m == 2) return false;
        Calendar cal = Calendar.getInstance();
        double hour = cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60.0;
        double lat = Trip.lat, lon = Trip.lon;
        if (Double.isNaN(lat)) return hour >= 19 || hour < 7;
        double[] sun = sunriseSunset(cal, lat, lon);
        if (sun == null) return hour >= 19 || hour < 7;   // polar day/night: just use the clock
        return hour < sun[0] || hour >= sun[1];
    }

    /** Local sunrise and sunset in hours (NOAA's simple sunrise equation), or null if the sun doesn't rise or set. */
    static double[] sunriseSunset(Calendar cal, double lat, double lon) {
        int day = cal.get(Calendar.DAY_OF_YEAR);
        double offset = TimeZone.getDefault().getOffset(cal.getTimeInMillis()) / 3600000.0;
        double g = 2 * Math.PI / 365 * (day - 1);   // fraction of the year, in radians
        double eqTime = 229.18 * (0.000075 + 0.001868 * Math.cos(g) - 0.032077 * Math.sin(g)
            - 0.014615 * Math.cos(2 * g) - 0.040849 * Math.sin(2 * g));
        double decl = 0.006918 - 0.399912 * Math.cos(g) + 0.070257 * Math.sin(g) - 0.006758 * Math.cos(2 * g)
            + 0.000907 * Math.sin(2 * g) - 0.002697 * Math.cos(3 * g) + 0.00148 * Math.sin(3 * g);
        double latR = Math.toRadians(lat);
        double cosH = Math.cos(Math.toRadians(90.833)) / (Math.cos(latR) * Math.cos(decl)) - Math.tan(latR) * Math.tan(decl);
        if (cosH > 1 || cosH < -1) return null;
        double h = Math.toDegrees(Math.acos(cosH));
        double noon = 720 - 4 * lon - eqTime;            // minutes, UTC
        double rise = (noon - 4 * h) / 60 + offset, set = (noon + 4 * h) / 60 + offset;
        return new double[]{(rise + 24) % 24, (set + 24) % 24};
    }
}
