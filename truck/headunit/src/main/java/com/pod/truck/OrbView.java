package com.pod.truck;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Pod's orb, ported from Pod's own app (src/pod/web/pod.js, makeOrb): the layered core, a soft
 * halo, three tilted rings of dots turning in 3D, sound lines round the core, drifting sparks and
 * two thin outer arcs. It breathes by the time of day (sleepy at night), glances around, wiggles
 * when tapped, bursts on a new message and moves while Pod talks.
 *
 * Drawn with plain Android canvas calls, batched so a slow head unit (AC8227L) keeps up.
 */
public class OrbView extends View {
    // ---- shared by every orb (the full screen one and the pop-up's) --------------------------
    /** "idle" or "speak". */
    static volatile String state = "idle";
    static volatile String mood = "chill";
    static volatile long burstAt = 0;

    /** Pod's mood palettes: halo, outer (o1 to o2), middle (m1 to m2), inner glow (i1 to i2). */
    static final Map<String, int[][]> MOODS = new HashMap<>();
    private static void m(String name, int[]... c) { MOODS.put(name, c); }
    static {
        m("chill",     new int[]{139, 92, 246}, new int[]{91, 33, 182}, new int[]{46, 16, 101}, new int[]{167, 139, 250}, new int[]{109, 40, 217}, new int[]{245, 237, 255}, new int[]{196, 181, 253});
        m("happy",     new int[]{236, 72, 153}, new int[]{157, 23, 77}, new int[]{80, 7, 36}, new int[]{249, 168, 212}, new int[]{219, 39, 119}, new int[]{255, 240, 246}, new int[]{251, 207, 232});
        m("hyped",     new int[]{249, 115, 22}, new int[]{194, 65, 12}, new int[]{124, 45, 18}, new int[]{253, 186, 116}, new int[]{234, 88, 12}, new int[]{255, 247, 237}, new int[]{254, 215, 170});
        m("proud",     new int[]{234, 179, 8}, new int[]{161, 98, 7}, new int[]{113, 63, 18}, new int[]{253, 224, 71}, new int[]{202, 138, 4}, new int[]{254, 252, 232}, new int[]{254, 240, 138});
        m("curious",   new int[]{20, 184, 166}, new int[]{15, 118, 110}, new int[]{19, 78, 74}, new int[]{94, 234, 212}, new int[]{13, 148, 136}, new int[]{240, 253, 250}, new int[]{153, 246, 228});
        m("playful",   new int[]{217, 70, 239}, new int[]{134, 25, 143}, new int[]{74, 4, 78}, new int[]{240, 171, 252}, new int[]{192, 38, 211}, new int[]{253, 244, 255}, new int[]{245, 208, 254});
        m("sarcastic", new int[]{132, 204, 22}, new int[]{77, 124, 15}, new int[]{54, 83, 20}, new int[]{190, 242, 100}, new int[]{101, 163, 13}, new int[]{247, 254, 231}, new int[]{217, 249, 157});
        m("annoyed",   new int[]{239, 68, 68}, new int[]{153, 27, 27}, new int[]{69, 10, 10}, new int[]{252, 165, 165}, new int[]{220, 38, 38}, new int[]{254, 242, 242}, new int[]{254, 202, 202});
        m("serious",   new int[]{59, 130, 246}, new int[]{30, 64, 175}, new int[]{23, 37, 84}, new int[]{147, 197, 253}, new int[]{37, 99, 235}, new int[]{239, 246, 255}, new int[]{191, 219, 254});
        m("gentle",    new int[]{251, 113, 133}, new int[]{159, 18, 57}, new int[]{76, 5, 25}, new int[]{253, 164, 175}, new int[]{225, 29, 72}, new int[]{255, 241, 242}, new int[]{254, 205, 211});
        m("calm",      new int[]{56, 189, 248}, new int[]{3, 105, 161}, new int[]{12, 74, 110}, new int[]{125, 211, 252}, new int[]{2, 132, 199}, new int[]{240, 249, 255}, new int[]{186, 230, 253});
        m("sleepy",    new int[]{99, 102, 241}, new int[]{55, 48, 163}, new int[]{30, 27, 75}, new int[]{165, 180, 252}, new int[]{79, 70, 229}, new int[]{224, 231, 255}, new int[]{165, 180, 252});
    }
    /** While music plays the orb heads to the next of these every second big beat, like Pod's app. */
    private static final String[] MUSIC_COLORS = {"chill", "playful", "happy", "hyped", "proud", "curious", "calm", "serious"};
    private static final int HALO = 0, O1 = 1, O2 = 2, M1 = 3, M2 = 4, I1 = 5, I2 = 6;

    static int[][] palette(String name) { int[][] p = MOODS.get(name); return p == null ? MOODS.get("chill") : p; }
    /** Pod's state from the phone app (listen, think, speak, idle); falls back to idle if the phone goes quiet. */
    static volatile String phoneState = "idle";
    static volatile long phoneStateAt = 0;
    static void setPhoneState(String s) {
        if (s == null) s = "idle";
        phoneState = s; phoneStateAt = SystemClock.uptimeMillis();
    }
    /** What the orb shows: the truck's own voice first, then what the phone says Pod is doing. */
    static String shown() {
        if ("speak".equals(state)) return "speak";
        if (SystemClock.uptimeMillis() - phoneStateAt > 30000) return "idle";
        return phoneState;
    }

    static void setMood(String name) {
        if (name == null || !MOODS.containsKey(name)) return;
        if (!name.equals(mood) && (name.equals("happy") || name.equals("proud") || name.equals("hyped"))) burstAt = SystemClock.uptimeMillis();
        mood = name;
    }

    /** Energy by the time of day: sleepy late at night, bounciest in the morning. */
    private static final float[][] ENERGY_BY_HOUR = {{0, .5f}, {5, .5f}, {7, .8f}, {9, 1.2f}, {12, 1.05f}, {17, 1f}, {20, .85f}, {22, .7f}, {23.5f, .5f}, {24, .5f}};
    static float energyNow() {
        Calendar c = Calendar.getInstance();
        float h = c.get(Calendar.HOUR_OF_DAY) + c.get(Calendar.MINUTE) / 60f;
        for (int i = 1; i < ENERGY_BY_HOUR.length; i++) {
            float h1 = ENERGY_BY_HOUR[i - 1][0], e1 = ENERGY_BY_HOUR[i - 1][1], h2 = ENERGY_BY_HOUR[i][0], e2 = ENERGY_BY_HOUR[i][1];
            if (h <= h2) return e1 + (e2 - e1) * (h - h1) / (h2 - h1);
        }
        return 1;
    }

    // ---- the rings, sparks and this orb's own state ------------------------------------------
    private static final float[][] RINGS = {   // radius, tiltX, tiltY, speed, dots
        {1.75f, 1.15f, 0f, .55f, 110}, {2.05f, 1.35f, .9f, -.4f, 130}, {2.3f, .55f, -.7f, .3f, 150}};
    private static final int[][] RING_COLORS = {{196, 181, 253}, {139, 92, 246}, {240, 171, 252}};
    private static final int[] RING_TONES = {6, 0, 3};   // with music the rings take the orb's colors: i2, halo, m1
    private static final int SPARKS = 46, BARS = 90, DEPTHS = 3, ALPHAS = 4;

    private final boolean rings;
    private final float[][] pal = new float[7][3];
    private final float[] sparkA = new float[SPARKS], sparkR = new float[SPARKS], sparkV = new float[SPARKS], sparkTw = new float[SPARKS], sparkZ = new float[SPARKS];
    // dots sorted into buckets by ring, front/back, depth and brightness, so each bucket is one draw call
    private final float[][] buckets = new float[3 * 2 * DEPTHS * ALPHAS][];
    private final int[] counts = new int[buckets.length];
    private final float[][] barBuckets = new float[ALPHAS][BARS * 4];
    private final int[] barCounts = new int[ALPHAS];

    private final Paint normal = new Paint(Paint.ANTI_ALIAS_FLAG), add = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dots = new Paint(Paint.ANTI_ALIAS_FLAG), dotsAdd = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lines = new Paint(Paint.ANTI_ALIAS_FLAG), arcsP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF oval = new RectF();

    private final long start = SystemClock.uptimeMillis();
    private long last = 0, bornAt = 0, seenBurst = 0, glanceAt = 0, energyAt = 0;
    private int lastBeat = -1, musicColor = 0;
    private long beatAt = 0, colorAt = 0;
    private float ringMix = 0, kick = 0;
    private float level = 0, spin = 0, burst = 0, wig = 0, lookX = 0, lookY = 0, glanceX = 0, glanceY = 0, energy = 1, ga = 1;
    private int frameMs = 33;
    private boolean running = false;
    private final Random rnd = new Random();

    public OrbView(Context ctx) { this(ctx, true); }

    /** rings: false for a small orb (just the core and halo), like the one in Pod's menu corner. */
    public OrbView(Context ctx, boolean rings) {
        super(ctx);
        this.rings = rings;
        int[][] p = palette(mood);
        for (int k = 0; k < 7; k++) for (int i = 0; i < 3; i++) pal[k][i] = p[k][i];
        for (int i = 0; i < SPARKS; i++) {
            sparkA[i] = (float) (rnd.nextFloat() * Math.PI * 2); sparkR[i] = 1.3f + rnd.nextFloat() * 1.3f;
            sparkV[i] = (.05f + rnd.nextFloat() * .2f) * (i % 2 == 1 ? 1 : -1); sparkTw[i] = rnd.nextFloat() * 6; sparkZ[i] = rnd.nextFloat() * 2 - 1;
        }
        for (int r = 0; r < 3; r++) for (int b = 0; b < 2 * DEPTHS * ALPHAS; b++) buckets[r * 2 * DEPTHS * ALPHAS + b] = new float[(int) RINGS[r][4] * 2];
        PorterDuffXfermode lighter = new PorterDuffXfermode(PorterDuff.Mode.ADD);
        add.setXfermode(lighter);
        dotsAdd.setXfermode(lighter);
        arcsP.setXfermode(lighter);
        for (Paint d : new Paint[]{dots, dotsAdd}) { d.setStyle(Paint.Style.STROKE); d.setStrokeCap(Paint.Cap.ROUND); }
        lines.setStyle(Paint.Style.STROKE); lines.setStrokeCap(Paint.Cap.ROUND);
        arcsP.setStyle(Paint.Style.STROKE); arcsP.setStrokeCap(Paint.Cap.ROUND);
    }

    public void setFps(int fps) { frameMs = 1000 / Math.max(5, fps); }
    /** A happy burst, as when a message comes in. */
    public void pulse() { burst = 1; }
    /** A quick springy wobble, as when you tap it. */
    public void wiggle() { wig = 1.3f; }

    private int c(int k, float a) {
        int al = (int) (Math.max(0, Math.min(1, a * ga)) * 255);
        return Color.argb(al, (int) pal[k][0], (int) pal[k][1], (int) pal[k][2]);
    }

    /** How much of an effect is left after dt, for an effect the web app eases by k per 60 fps frame. */
    private static float ease(float k, float dt) { return 1 - (float) Math.pow(1 - k, dt * 60); }

    private void blob(Canvas cv, float cx, float cy, float r0, float wob, float t, int k, float ph, Shader fill) {
        path.rewind();
        for (int i = 0; i <= 64; i++) {
            double a = i / 64.0 * Math.PI * 2;
            float w = (float) (Math.sin(a * k + t + ph) * .6 + Math.sin(a * (k + 2) - t * 1.3 + ph) * .4);
            float r = r0 * (1 + wob * w);
            float x = cx + (float) Math.cos(a) * r, y = cy + (float) Math.sin(a) * r;
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
        add.setShader(fill);
        cv.drawPath(path, add);
    }

    @Override protected void onDraw(Canvas cv) {
        long now = SystemClock.uptimeMillis();
        float dt = last == 0 ? 1 / 30f : Math.min(.1f, (now - last) / 1000f);
        last = now;
        float t = (now - start) / 1000f, W = getWidth(), H = getHeight(), cx = W / 2, cy = H / 2;
        if (W < 2 || H < 2) { schedule(); return; }
        if (now - energyAt > 60000) { energy = energyNow(); energyAt = now; }
        if (bornAt == 0) bornAt = now;
        String st = shown();
        boolean speaking = "speak".equals(st), listening = "listen".equals(st), thinking = "think".equals(st);
        // music: move with it and bump on each big beat (Pod's app does the same)
        MusicBeat mb = MusicBeat.get(getContext());
        mb.poll();
        boolean dancing = !speaking && !listening && !thinking && (mb.on || MediaWatcher.playing);
        if (mb.beat != lastBeat) {
            if (lastBeat >= 0 && mb.on) {
                beatAt = now;
                if (mb.beat % 2 == 0) { musicColor++; colorAt = now; }
            }
            lastBeat = mb.beat;
        }
        if (dancing && !mb.on && now - colorAt > 4000) { musicColor++; colorAt = now; }   // can't hear the beat: drift anyway
        kick = dancing ? (float) Math.exp(-(now - beatAt) / 140.0) : 0;
        float musicLevel = mb.on ? (float) mb.level : .3f + .1f * (float) Math.sin(t * 3);

        // how lively: talking moves with the voice; resting breathes by the time of day
        float target, speed;
        if (speaking) {
            float voice = .35f + .25f * (float) Math.sin(t * 9);
            target = .25f + voice * .9f; speed = 2.2f;
        } else if (listening) {
            target = .35f + .12f * (float) Math.sin(t * 5); speed = 1.6f;
        } else if (thinking) {
            target = .3f; speed = 3.5f;
        } else if (dancing) {
            target = .1f + musicLevel * .4f; speed = .8f + musicLevel;
        } else {
            float e = energy;
            target = (.08f + .04f * (float) Math.sin(t * 1.2 * e)) * (.6f + .4f * e) + Math.max(0, e - 1) * .12f;
            speed = .5f * e;
        }
        float yawnT = (t % 40) / 3;
        float yawn = "idle".equals(st) && !dancing && energy < .65f && yawnT < 1 ? (float) Math.sin(yawnT * Math.PI) * (.65f - energy) / .15f : 0;
        level += (target - level) * ease(.12f, dt);
        spin += speed * .016f * dt * 60;
        int[][] goal = palette(dancing ? MUSIC_COLORS[musicColor % MUSIC_COLORS.length] : mood);
        float drift = ease(dancing ? .05f : .035f, dt);
        ringMix += ((dancing ? 1 : 0) - ringMix) * ease(.03f, dt);
        for (int k = 0; k < 7; k++) for (int i = 0; i < 3; i++) pal[k][i] += (goal[k][i] - pal[k][i]) * drift;
        float grow = Math.min(1, (now - bornAt) / 1400f), easeIn = 1 - (float) Math.pow(1 - grow, 3);
        if (burstAt > seenBurst) { seenBurst = burstAt; burst = 1; }
        burst *= (float) Math.pow(.965, dt * 60);
        wig *= (float) Math.pow(.94, dt * 60);
        // nobody to watch in the truck: it glances around by itself every few seconds
        if (now > glanceAt) {
            double a = rnd.nextDouble() * Math.PI * 2;
            float m = rnd.nextFloat() < .35f ? 0 : .3f + rnd.nextFloat() * .4f;
            glanceX = (float) Math.cos(a) * m; glanceY = (float) Math.sin(a) * m * .7f;
            glanceAt = now + (long) ((2500 + rnd.nextFloat() * 3500) / Math.max(.5f, energy));
        }
        lookX += (glanceX - lookX) * ease(.08f, dt);
        lookY += (glanceY - lookY) * ease(.08f, dt);
        float bounce = wig * (float) Math.sin(t * 22) * .05f;
        float rest = !"idle".equals(st) || dancing ? 1 : .55f + .45f * Math.min(1, energy);   // dimmer late at night
        ga = easeIn;

        float base = Math.min(W, H) * (rings ? .16f : .3f);
        float R = base * (1 + level * .18f) * (.55f + .45f * easeIn + (float) Math.sin(grow * Math.PI) * .12f)
            * (1 + burst * .22f + kick * .12f + bounce + yawn * .08f);

        // soft halo
        float haloR = Math.min(R * 1.7f * (1 + burst * .5f + kick * .15f), Math.min(W, H) / 2f);
        normal.setShader(new RadialGradient(cx, cy, haloR,
            new int[]{c(HALO, 0), c(HALO, (.35f + level * .3f + burst * .4f + kick * .3f + (float) Math.sin(grow * Math.PI) * .35f) * rest), c(HALO, 0)},
            new float[]{0, Math.min(.9f, R * .4f / haloR), 1}, Shader.TileMode.CLAMP));
        cv.drawCircle(cx, cy, haloR, normal);
        normal.setShader(null);

        if (rings) {
            ringPoints(t, cx, cy, R, base);
            drawDots(cv, false, base);   // the half of each ring behind the core
            sparks(cv, t, dt, cx, cy, R, base);
            bars(cv, t, cx, cy, R, base);
        }

        // layered blobs, dark outside to bright inside; each leans a bit more the way it's looking
        float ox1 = cx + lookX * R * .05f, oy1 = cy + lookY * R * .05f;
        float ox2 = cx + lookX * R * .14f, oy2 = cy + lookY * R * .14f;
        float ox3 = cx + lookX * R * .28f, oy3 = cy + lookY * R * .28f;
        blob(cv, ox1, oy1, R * 1.12f, .05f + level * .12f + burst * .1f + wig * .08f, spin, 3, 0,
            new RadialGradient(ox1, oy1, R * 1.25f, c(O1, .9f), c(O2, .25f), Shader.TileMode.CLAMP));
        blob(cv, ox2, oy2, R * .9f, .06f + level * .15f + wig * .1f, -spin * 1.3f, 4, 2,
            new RadialGradient(ox2 - R * .1f, oy2 - R * .12f, R * 1.05f, c(M1, .85f), c(M2, .35f), Shader.TileMode.CLAMP));
        blob(cv, ox3, oy3, R * .55f, .05f + level * .2f + wig * .12f, spin * 1.7f, 5, 4,
            new RadialGradient(ox3 - R * .08f, oy3 - R * .1f, R * .65f, c(I1, .95f), c(I2, .15f), Shader.TileMode.CLAMP));
        add.setShader(null);

        if (rings) { drawDots(cv, true, base); arcs(cv, cx, cy, R, base); }   // the front half, then the outer arcs
        schedule();
    }

    // Each ring is a circle tilted in 3D and turning; its dots get bigger and brighter up front.
    private void ringPoints(float t, float cx, float cy, float R, float base) {
        for (int i = 0; i < counts.length; i++) counts[i] = 0;
        float lift = 1 + level * .12f;
        for (int gi = 0; gi < 3; gi++) {
            float[] g = RINGS[gi];
            int n = (int) g[4];
            float turn = spin * g[3] * 1.6f + gi;
            float cxT = (float) Math.cos(g[1]), sxT = (float) Math.sin(g[1]);
            float cyT = (float) Math.cos(g[2] + t * .07f), syT = (float) Math.sin(g[2] + t * .07f);
            float rr = R * g[0] * lift;
            for (int i = 0; i < n; i++) {
                double a = (double) i / n * Math.PI * 2 + turn;
                float x = (float) Math.cos(a) * rr, y = (float) Math.sin(a) * rr;
                float y1 = y * cxT, z1 = y * sxT;                   // tip it over
                float x2 = x * cyT + z1 * syT, z2 = -x * syT + z1 * cyT;   // and swing it round
                float p = 1 / (1 - z2 / (R * 9));                    // a little perspective
                float flick = .55f + .45f * (float) Math.sin(i * 1.7f + t * (2 + level * 8));   // a few dots flicker, alive
                float depth = (z2 / (base * 2.4f) + 1) / 2;
                float alpha = (.25f + depth * .75f) * flick * (.85f + level * .6f);
                int d = Math.max(0, Math.min(DEPTHS - 1, (int) (depth * DEPTHS)));
                int al = Math.max(0, Math.min(ALPHAS - 1, (int) (Math.min(1, alpha) * ALPHAS)));
                int b = ((gi * 2 + (z2 > 0 ? 1 : 0)) * DEPTHS + d) * ALPHAS + al;
                float[] arr = buckets[b];
                arr[counts[b]++] = cx + x2 * p;
                arr[counts[b]++] = cy + y1 * p;
            }
        }
    }

    private void drawDots(Canvas cv, boolean front, float base) {
        Paint paint = front ? dotsAdd : dots;
        for (int gi = 0; gi < 3; gi++) {
            int[] own = RING_COLORS[gi];
            float[] tone = pal[RING_TONES[gi]];
            int[] col = {(int) (own[0] + (tone[0] - own[0]) * ringMix), (int) (own[1] + (tone[1] - own[1]) * ringMix),
                (int) (own[2] + (tone[2] - own[2]) * ringMix)};
            for (int d = 0; d < DEPTHS; d++) {
                float depth = (d + .5f) / DEPTHS;
                paint.setStrokeWidth(Math.max(1, base * .02f * (.6f + depth * .9f)));
                for (int al = 0; al < ALPHAS; al++) {
                    int b = ((gi * 2 + (front ? 1 : 0)) * DEPTHS + d) * ALPHAS + al;
                    if (counts[b] == 0) continue;
                    float alpha = (al + .5f) / ALPHAS * ga;
                    paint.setColor(Color.argb((int) (alpha * 255), col[0], col[1], col[2]));
                    cv.drawPoints(buckets[b], 0, counts[b], paint);
                }
            }
        }
    }

    // Short lines all round the core that jump with Pod's voice.
    private void bars(Canvas cv, float t, float cx, float cy, float R, float base) {
        float inner = R * 1.28f;
        for (int i = 0; i < ALPHAS; i++) barCounts[i] = 0;
        for (int i = 0; i < BARS; i++) {
            double a = (double) i / BARS * Math.PI * 2 - Math.PI / 2;
            float wave = .5f + .5f * (float) (Math.sin(i * .9 + t * 6) * Math.sin(i * .37 - t * 3.1));
            float len = R * (.04f + level * .55f * wave + kick * .3f * wave);
            float alpha = .18f + level * .6f * wave + kick * .3f;
            int b = Math.max(0, Math.min(ALPHAS - 1, (int) (Math.min(1, alpha) * ALPHAS)));
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            float[] arr = barBuckets[b];
            arr[barCounts[b]++] = cx + ca * inner;
            arr[barCounts[b]++] = cy + sa * inner;
            arr[barCounts[b]++] = cx + ca * (inner + len);
            arr[barCounts[b]++] = cy + sa * (inner + len);
        }
        lines.setStrokeWidth(Math.max(1, base * .014f));
        for (int b = 0; b < ALPHAS; b++) {
            if (barCounts[b] == 0) continue;
            lines.setColor(c(M1, (b + .5f) / ALPHAS));
            cv.drawLines(barBuckets[b], 0, barCounts[b], lines);
        }
    }

    private void sparks(Canvas cv, float t, float dt, float cx, float cy, float R, float base) {
        float size = Math.max(.7f, base * .01f);
        for (int i = 0; i < SPARKS; i++) {
            sparkA[i] += sparkV[i] * .016f * (1 + level * 3) * dt * 60;
            float rr = R * sparkR[i] * (1 + .05f * (float) Math.sin(t + sparkTw[i]));
            float x = cx + (float) Math.cos(sparkA[i]) * rr, y = cy + (float) Math.sin(sparkA[i]) * rr * .55f + sparkZ[i] * R * .6f;
            float a = .25f + .5f * (.5f + .5f * (float) Math.sin(t * 2.5f + sparkTw[i]));
            normal.setColor(Color.argb((int) (a * ga * 255), 233, 213, 255));
            cv.drawCircle(x, y, size, normal);
        }
    }

    // Two thin arcs far out that creep round.
    private void arcs(Canvas cv, float cx, float cy, float R, float base) {
        float rr = R * 2.75f;
        oval.set(cx - rr, cy - rr, cx + rr, cy + rr);
        arcsP.setStrokeWidth(Math.max(1, base * .012f));
        float[][] specs = {{spin * .9f, 1.1f, .5f}, {-spin * .6f + 2, .7f, .35f}};
        for (float[] s : specs) {
            arcsP.setColor(c(M1, s[2]));
            float startDeg = (float) Math.toDegrees(s[0]), lenDeg = (float) Math.toDegrees(s[1]);
            cv.drawArc(oval, startDeg, lenDeg, false, arcsP);
            cv.drawArc(oval, startDeg + 180, lenDeg * .6f, false, arcsP);
        }
    }

    private void schedule() { if (running) postInvalidateDelayed(frameMs); }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); running = true; last = 0; if (bornAt == 0) bornAt = SystemClock.uptimeMillis(); invalidate(); }
    @Override protected void onDetachedFromWindow() {
        running = false;
        if (rings) MusicBeat.get(getContext()).stop();   // off screen: stop listening to the music
        super.onDetachedFromWindow();
    }
    @Override protected void onWindowVisibilityChanged(int v) {
        super.onWindowVisibilityChanged(v);
        boolean was = running;
        running = v == VISIBLE && getWindowToken() != null;
        if (running && !was) { last = 0; invalidate(); }
        if (!running && was && rings) MusicBeat.get(getContext()).stop();
    }
}
