package com.hyperreplay.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.hyperreplay.R;

import java.util.Locale;

/** Small design-system helpers shared by every screen. */
public final class Ui {
    private Ui() {
    }

    public static float dpf(Context c, float v) {
        return v * c.getResources().getDisplayMetrics().density;
    }

    public static int dp(Context c, float v) {
        return Math.round(dpf(c, v));
    }

    public static int sp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().scaledDensity);
    }

    public static int color(Context c, int res) {
        return c.getColor(res);
    }

    public static int bg(Context c) {
        return color(c, R.color.bg);
    }

    public static int surface(Context c) {
        return color(c, R.color.surface);
    }

    public static int surface2(Context c) {
        return color(c, R.color.surface_2);
    }

    public static int text(Context c) {
        return color(c, R.color.text_primary);
    }

    public static int sub(Context c) {
        return color(c, R.color.text_secondary);
    }

    public static int outline(Context c) {
        return color(c, R.color.outline);
    }

    public static int accent(Context c) {
        try {
            return c.getColor(android.R.color.system_accent1_500);
        } catch (Throwable t) {
            return color(c, R.color.accent);
        }
    }

    public static int accent2(Context c) {
        try {
            return c.getColor(android.R.color.system_accent1_300);
        } catch (Throwable t) {
            return color(c, R.color.accent_2);
        }
    }

    public static int onAccent(Context c) {
        return Color.WHITE;
    }

    public static int alpha(int c, float a) {
        return (c & 0x00FFFFFF) | (((int) (Math.max(0, Math.min(1, a)) * 255)) << 24);
    }

    public static int mix(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        int aa = (int) (((a >>> 24) & 0xFF) * (1 - t) + ((b >>> 24) & 0xFF) * t);
        int rr = (int) (((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
        int gg = (int) (((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
        int bb = (int) ((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return (aa << 24) | (rr << 16) | (gg << 8) | bb;
    }

    public static TextView textView(Context c, CharSequence text, float size, int color, boolean medium) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(Typeface.create(medium ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        t.setIncludeFontPadding(false);
        t.setLineSpacing(dpf(c, 2), 1f);
        return t;
    }

    public static TextView title(Context c, CharSequence text) {
        return textView(c, text, 34, text(c), true);
    }

    public static TextView section(Context c, CharSequence text) {
        TextView t = textView(c, text, 13, sub(c), true);
        t.setLetterSpacing(0.04f);
        t.setPadding(dp(c, 4), dp(c, 18), dp(c, 4), dp(c, 8));
        return t;
    }

    public static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static GradientDrawable rounded(Context c, int fillColor, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fillColor);
        g.setCornerRadius(dpf(c, radiusDp));
        return g;
    }

    public static GradientDrawable rounded(Context c, int fillColor, float radiusDp, int strokeColor, float strokeDp) {
        GradientDrawable g = rounded(c, fillColor, radiusDp);
        g.setStroke(Math.max(1, dp(c, strokeDp)), strokeColor);
        return g;
    }

    public static GradientDrawable topRounded(Context c, int fillColor, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fillColor);
        float r = dpf(c, radiusDp);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return g;
    }

    public static RippleDrawable ripple(Context c, GradientDrawable content, int rippleColor) {
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, null);
    }

    public static LinearLayout card(Context c) {
        LinearLayout l = column(c);
        l.setPadding(dp(c, 18), dp(c, 18), dp(c, 18), dp(c, 18));
        l.setBackground(rounded(c, surface(c), 24, outline(c), 1));
        l.setElevation(dpf(c, 1));
        return l;
    }

    public static ScrollView page(Context c) {
        ScrollView s = new ScrollView(c);
        s.setFillViewport(true);
        s.setClipToPadding(false);
        s.setVerticalScrollBarEnabled(false);
        s.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout body = column(c);
        body.setPadding(dp(c, 20), dp(c, 12), dp(c, 20), dp(c, 24));
        s.addView(body, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return s;
    }

    public static LinearLayout body(ScrollView page) {
        return (LinearLayout) page.getChildAt(0);
    }

    public static View spacer(Context c, float h) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, h)));
        return v;
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(outline(c));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 0.7f)));
        lp.topMargin = dp(c, 14);
        lp.bottomMargin = dp(c, 14);
        v.setLayoutParams(lp);
        return v;
    }

    public static void margins(View v, int l, int t, int r, int b) {
        ViewGroup.LayoutParams p = v.getLayoutParams();
        if (p instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) p).setMargins(l, t, r, b);
            v.setLayoutParams(p);
        }
    }

    public static LinearLayout.LayoutParams lp(Context c, int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    public static LinearLayout.LayoutParams lp(Context c, int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }

    public static String bytes(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format(Locale.US, "%.0f KB", b / 1024f);
        if (b < 1024L * 1024 * 1024) return String.format(Locale.US, "%.1f MB", b / (1024f * 1024));
        return String.format(Locale.US, "%.2f GB", b / (1024f * 1024 * 1024));
    }

    public static String duration(long ms) {
        long total = Math.max(0, ms) / 1000;
        long m = total / 60;
        long s = total % 60;
        if (m >= 60) return String.format(Locale.US, "%d:%02d:%02d", m / 60, m % 60, s);
        return String.format(Locale.US, "%02d:%02d", m, s);
    }

    public static String durationUs(long us) {
        return duration(us / 1000);
    }

    public static int statusBar(Context c) {
        int id = c.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? c.getResources().getDimensionPixelSize(id) : dp(c, 28);
    }
}
