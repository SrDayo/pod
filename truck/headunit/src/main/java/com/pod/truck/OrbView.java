package com.pod.truck;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/**
 * Pod's orb: soft glowing blobs that breathe and slowly change color.
 * The same look as the orb on Pod's web page, redrawn with plain Android drawing
 * and capped at a low frame rate so a slow head unit can keep up.
 */
public class OrbView extends View {
    private static final int[][][] PALS = {
        {{139, 92, 246}, {91, 33, 182}, {167, 139, 250}, {245, 237, 255}},   // purple
        {{236, 72, 153}, {157, 23, 77}, {249, 168, 212}, {255, 240, 246}},   // pink
        {{56, 189, 248}, {3, 105, 161}, {125, 211, 252}, {240, 249, 255}},   // blue
        {{217, 70, 239}, {134, 25, 143}, {240, 171, 252}, {253, 244, 255}},  // fuchsia
    };
    private static final int POINTS = 64;

    private final float[] cos = new float[POINTS + 1], sin = new float[POINTS + 1];
    private final float[][] pal = new float[4][3];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final long start = SystemClock.uptimeMillis();
    private long lastSwitch = start;
    private int goal = 0;
    private float boost = 0f;
    private int frameMs = 33;          // about 30 frames a second
    private boolean running = false;

    public OrbView(Context ctx) {
        super(ctx);
        for (int i = 0; i <= POINTS; i++) {
            double a = i / (double) POINTS * Math.PI * 2;
            cos[i] = (float) Math.cos(a);
            sin[i] = (float) Math.sin(a);
        }
        for (int k = 0; k < 4; k++) for (int i = 0; i < 3; i++) pal[k][i] = PALS[0][k][i];
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
    }

    /** Slower frame rate for a smaller orb or to save the CPU. */
    public void setFps(int fps) { frameMs = 1000 / Math.max(5, fps); }

    /** Make the orb swell, as if Pod is talking. */
    public void pulse() { boost = 0.6f; }

    private int c(int k, float a) {
        return Color.argb((int) (a * 255), (int) pal[k][0], (int) pal[k][1], (int) pal[k][2]);
    }

    private void blob(Canvas cv, float cx, float cy, float r0, float wob, float t, int k, float ph, Shader fill) {
        path.rewind();
        for (int i = 0; i <= POINTS; i++) {
            double a = i / (double) POINTS * Math.PI * 2;
            float w = (float) (Math.sin(a * k + t + ph) * .6 + Math.sin(a * (k + 2) - t * 1.3 + ph) * .4);
            float r = r0 * (1 + wob * w);
            float x = cx + cos[i] * r, y = cy + sin[i] * r;
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
        paint.setShader(fill);
        cv.drawPath(path, paint);
    }

    @Override protected void onDraw(Canvas cv) {
        long now = SystemClock.uptimeMillis();
        float t = (now - start) / 1000f;
        if (now - lastSwitch > 4000) { lastSwitch = now; goal = (goal + 1) % PALS.length; }
        for (int k = 0; k < 4; k++) for (int i = 0; i < 3; i++) pal[k][i] += (PALS[goal][k][i] - pal[k][i]) * .04f;
        boost *= 0.95f;

        float w = getWidth(), h = getHeight(), cx = w / 2, cy = h / 2;
        float lvl = .12f + .08f * (float) Math.sin(t * 1.4) + boost;
        float R = Math.min(w, h) * .24f * (1 + lvl * .2f);
        if (R <= 1) { schedule(); return; }

        // Keep the glow inside the view so it never shows a hard edge.
        float haloR = Math.min(R * 2, Math.min(w, h) / 2f);
        halo.setShader(new RadialGradient(cx, cy, haloR,
            new int[]{c(0, .45f), c(0, .45f), c(0, 0)}, new float[]{0f, Math.min(.5f, R * .4f / haloR), 1f}, Shader.TileMode.CLAMP));
        cv.drawCircle(cx, cy, haloR, halo);

        blob(cv, cx, cy, R * 1.12f, .05f + lvl * .12f, t * .6f, 3, 0,
            new RadialGradient(cx, cy, R * 1.25f, c(1, .9f), c(1, .2f), Shader.TileMode.CLAMP));
        blob(cv, cx, cy, R * .9f, .06f + lvl * .15f, -t * .8f, 4, 2,
            new RadialGradient(cx - R * .1f, cy - R * .12f, R * 1.05f, c(2, .85f), c(1, .35f), Shader.TileMode.CLAMP));
        blob(cv, cx, cy, R * .55f, .05f + lvl * .2f, t, 5, 4,
            new RadialGradient(cx - R * .08f, cy - R * .1f, R * .65f, c(3, .95f), c(2, .15f), Shader.TileMode.CLAMP));
        schedule();
    }

    private void schedule() { if (running) postInvalidateDelayed(frameMs); }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); running = true; invalidate(); }
    @Override protected void onDetachedFromWindow() { running = false; super.onDetachedFromWindow(); }
    @Override protected void onWindowVisibilityChanged(int v) {
        super.onWindowVisibilityChanged(v);
        boolean was = running;
        running = v == VISIBLE && getWindowToken() != null;
        if (running && !was) invalidate();
    }
}
