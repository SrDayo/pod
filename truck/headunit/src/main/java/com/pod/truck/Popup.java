package com.pod.truck;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The card that drops in at the top of the screen, over Android Auto or anything else. */
final class Popup {
    private static final long SHOW_MS = 10000;

    private final Context ctx;
    private final WindowManager wm;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hideLater = new Runnable() { @Override public void run() { hide(); } };
    private LinearLayout card;
    private OrbView orb;
    private TextView title, text;
    private boolean added;

    Popup(Context ctx) {
        this.ctx = ctx;
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
    }

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.getResources().getDisplayMetrics());
    }

    private void build() {
        card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(10), dp(10), dp(18), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF0150E24);
        bg.setCornerRadius(dp(18));
        bg.setStroke(dp(1), 0xFF4B3880);
        card.setBackgroundDrawable(bg);

        orb = new OrbView(ctx, false);
        orb.setFps(20);
        card.addView(orb, new LinearLayout.LayoutParams(dp(84), dp(84)));

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(8), 0, 0, 0);
        title = new TextView(ctx);
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        text = new TextView(ctx);
        text.setTextColor(0xFFD8CCF5);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        text.setMaxLines(3);
        text.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(title);
        col.addView(text);
        card.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        // Tap the card to open the full Pod screen.
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                hide();
                try { ctx.startActivity(new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
            }
        });
    }

    /** Returns false if this unit won't allow pop-ups. */
    boolean show(String t, String body) {
        if (!Compat.canDrawOverlays(ctx)) return false;
        if (card == null) build();
        title.setText(t);
        text.setText(body);
        text.setVisibility(body.length() == 0 ? View.GONE : View.VISIBLE);
        if (!added) {
            int width = Math.min(ctx.getResources().getDisplayMetrics().widthPixels - dp(24), dp(560));
            for (int type : Compat.overlayTypes()) {
                try {
                    WindowManager.LayoutParams lp = new WindowManager.LayoutParams(width,
                        WindowManager.LayoutParams.WRAP_CONTENT, type,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                        PixelFormat.TRANSLUCENT);
                    lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
                    lp.y = dp(16);
                    wm.addView(card, lp);
                    added = true;
                    break;
                } catch (Throwable ignored) { }
            }
            if (!added) return false;
        }
        orb.pulse();
        handler.removeCallbacks(hideLater);
        handler.postDelayed(hideLater, SHOW_MS);
        return true;
    }

    void hide() {
        handler.removeCallbacks(hideLater);
        if (added) {
            try { wm.removeView(card); } catch (Throwable ignored) { }
            added = false;
        }
    }
}
