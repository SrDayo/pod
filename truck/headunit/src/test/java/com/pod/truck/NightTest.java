package com.pod.truck;

import org.junit.Test;

import java.util.Calendar;
import java.util.TimeZone;

import static org.junit.Assert.assertEquals;

public class NightTest {
    /** Dallas on Dec 20: sunrise about 7:25 am, sunset about 5:25 pm (Central time). */
    @Test public void dallasInWinter() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/Chicago"));
        Calendar c = Calendar.getInstance();
        c.set(2026, Calendar.DECEMBER, 20, 12, 0);
        double[] sun = Night.sunriseSunset(c, 32.78, -96.80);
        assertEquals(7.42, sun[0], 0.15);
        assertEquals(17.42, sun[1], 0.15);
    }
}
