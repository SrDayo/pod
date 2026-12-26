package com.pod.truck;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;

import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

/**
 * Opens the Pod screen on a simulated head unit (768x1024, like the truck) and saves
 * screenshots to build/screens/, so layout problems and crashes show up before installing.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w768dp-h1024dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ScreenTest {

    private static void shot(View root, String name) throws Exception {
        root.measure(View.MeasureSpec.makeMeasureSpec(768, View.MeasureSpec.EXACTLY),
                     View.MeasureSpec.makeMeasureSpec(1024, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 768, 1024);
        Bitmap b = Bitmap.createBitmap(768, 1024, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(b));
        File dir = new File("build/screens");
        dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    @Test public void screens() throws Exception {
        History.add(androidx(), "New email", "From Mom: call me when you get a chance", System.currentTimeMillis() - 20 * 60000);
        History.add(androidx(), "Reminder", "Pick up the trailer hitch before 5", System.currentTimeMillis() - 3 * 60000);

        MediaWatcher.set("Broken Headphones", "slack", true);
        // a short drive so the trip line has something to show
        android.location.Location l = new android.location.Location("gps");
        l.setAccuracy(5); l.setSpeed(15); l.setBearing(50); l.setLatitude(32.78); l.setLongitude(-96.80);
        Trip.fix(l);
        android.location.Location l2 = new android.location.Location(l);
        l2.setLatitude(32.79);
        Trip.fix(l2);
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a = c.get();
        View root = a.getWindow().getDecorView().getRootView();
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));   // let the orb grow in
        shot(root, "1-home");

        // The message area opens the history list.
        View history = find(root, "Pod's messages");
        assertTrue(history != null);
        click(root, "Reminder");
        shadowOf(Looper.getMainLooper()).idle();
        shot(root, "2-history");
        click(root, "Close");

        // Gear opens settings.
        click(root, "\u2699");
        shadowOf(Looper.getMainLooper()).idle();
        shot(root, "3-settings");
        click(root, "Show test message");
        shadowOf(Looper.getMainLooper()).idle();
        shot(root, "4-test-message");

        // Left alone, the buttons fade away.
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(10));
        shot(root, "5-buttons-hidden");

        c.pause().stop().destroy();
    }

    private static android.content.Context androidx() { return org.robolectric.RuntimeEnvironment.getApplication(); }

    private static View find(View v, String text) {
        if (v instanceof android.widget.TextView && text.equals(String.valueOf(((android.widget.TextView) v).getText()))) return v;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) { View f = find(g.getChildAt(i), text); if (f != null) return f; }
        }
        return null;
    }

    private static void click(View root, String text) {
        View v = find(root, text);
        assertTrue("no view with text " + text, v != null);
        // The message title sits inside the tappable message block.
        while (v != null && !v.hasOnClickListeners()) v = (View) v.getParent();
        assertTrue("nothing to tap for " + text, v != null);
        v.performClick();
    }
}
