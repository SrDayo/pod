package com.pod.truck;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/**
 * Pod's own background (pod.css + drawStars in pod.js): a near-black sky, two soft glows in
 * Pod's mood colors (top left and bottom right) and a still field of stars. Drawn once into a
 * picture and only redrawn when the size or Pod's mood changes, so it costs nothing per frame.
 */
public class SkyView extends View {
    private Bitmap pic;
    private String drawnMood = "";
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public SkyView(Context c) { super(c); }

    /** Call now and then (the clock tick does): redraws if Pod's mood changed. */
    public void refresh() { if (!OrbView.mood.equals(drawnMood)) { pic = null; invalidate(); } }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { pic = null; }

    @Override protected void onDraw(Canvas cv) {
        int w = getWidth(), h = getHeight();
        if (w < 1 || h < 1) return;
        if (pic == null) {
            try { pic = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); }
            catch (Throwable oom) { cv.drawColor(0xFF07060D); return; }
            drawnMood = OrbView.mood;
            paint(new Canvas(pic), w, h, OrbView.palette(drawnMood));
        }
        cv.drawBitmap(pic, 0, 0, null);
    }

    private void glow(Canvas c, int w, int h, float atX, float atY, float rx, float ry, int[] col, float alpha) {
        // An ellipse-shaped fade: draw a circle gradient, then stretch it.
        float cx = w * atX, cy = h * atY, r = w * rx;
        int a = (int) (alpha * .9f * 255);
        RadialGradient g = new RadialGradient(cx, cy, r,
            new int[]{Color.argb(a, col[0], col[1], col[2]), Color.argb(0, col[0], col[1], col[2])},
            new float[]{0, .7f}, Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        m.setScale(1, (h * ry) / r, cx, cy);
        g.setLocalMatrix(m);
        paint.setShader(g);
        c.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
    }

    private void paint(Canvas c, int w, int h, int[][] pal) {
        c.drawColor(0xFF07060D);
        glow(c, w, h, .22f, .08f, .60f, .45f, pal[1], .38f);   // bg1 = mood o1
        glow(c, w, h, .95f, 1.0f, .55f, .45f, pal[0], .22f);   // bg2 = mood halo
        // the same stars every time, like Pod's (seeded, not random)
        long s = 7;
        float scale = getResources().getDisplayMetrics().density;
        int n = Math.round((w / scale) * (h / scale) / 2600f);
        for (int i = 0; i < n; i++) {
            s = (s * 16807) % 2147483647; float z = s / 2147483647f;
            s = (s * 16807) % 2147483647; float px = s / 2147483647f * w;
            s = (s * 16807) % 2147483647; float py = s / 2147483647f * h;
            float r = (z < .94f ? z * .9f + .2f : 1.5f) * scale;
            if (z > .97f) paint.setColor(0xFFE9D5FF);
            else paint.setColor(Color.argb((int) ((.2f + z * .6f) * 255), 255, 255, 255));
            c.drawCircle(px, py, r, paint);
        }
    }
}
