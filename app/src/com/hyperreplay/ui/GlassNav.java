package com.hyperreplay.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.hyperreplay.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Floating "liquid glass" bottom bar. A downscaled snapshot of the page content
 * is blurred with RenderEffect and tinted, so the blur follows scrolling instead
 * of being a static translucent panel.
 */
public final class GlassNav extends FrameLayout {
    public interface OnTab {
        void onTab(int index);
    }

    private static final int CONTENT_HEIGHT_DP = 64;

    private final BackdropView backdrop;
    private final View tint;
    private final LinearLayout strip;
    private final List<TabItem> items = new ArrayList<>();
    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Runnable refreshTask = this::refreshBackdrop;
    private View content;
    private int selected;
    private OnTab listener;
    private int bottomInset;
    private long lastRefresh;

    public GlassNav(Context c) {
        super(c);
        setWillNotDraw(false);
        setElevation(Ui.dpf(c, 22));
        setClipToOutline(false);

        backdrop = new BackdropView(c);
        addView(backdrop, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        tint = new View(c);
        int glass = c.getColor(R.color.glass_tint);
        GradientDrawable glassTint = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Ui.alpha(glass, 0.44f), Ui.alpha(glass, 0.76f)});
        float radius = Ui.dpf(c, 28);
        glassTint.setCornerRadii(new float[]{radius, radius, radius, radius,
                radius, radius, radius, radius});
        tint.setBackground(glassTint);
        addView(tint, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        tint.setClickable(false);

        strip = new LinearLayout(c);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER);
        strip.setPadding(Ui.dp(c, 8), Ui.dp(c, 6), Ui.dp(c, 8), Ui.dp(c, 6));
        LayoutParams slp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        slp.gravity = Gravity.BOTTOM;
        addView(strip, slp);

        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(Ui.dpf(c, 1.25f));
        border.setColor(0x99FFFFFF);
    }

    public void addTab(int icon, String label) {
        TabItem item = new TabItem(getContext(), icon, label);
        final int index = items.size();
        item.setOnClickListener(v -> choose(index));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LayoutParams.MATCH_PARENT, 1f);
        lp.leftMargin = Ui.dp(getContext(), 4);
        lp.rightMargin = Ui.dp(getContext(), 4);
        items.add(item);
        strip.addView(item, lp);
        if (index == 0) item.applySelected(true);
    }

    public void setOnTab(OnTab l) {
        listener = l;
    }

    public void choose(int index) {
        if (index == selected) return;
        selected = index;
        for (int i = 0; i < items.size(); i++) items.get(i).applySelected(i == index);
        if (listener != null) listener.onTab(index);
        scheduleRefresh(30);
    }

    public void bindContent(View v) {
        if (content == v) {
            scheduleRefresh(30);
            return;
        }
        content = v;
        if (v != null) {
            watchScroll(v);
            v.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    long now = SystemClock.uptimeMillis();
                    if (now - lastRefresh >= 60) scheduleRefresh(0);
                    return true;
                }
            });
            v.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> scheduleRefresh(60));
        }
        scheduleRefresh(120);
    }

    private void watchScroll(View v) {
        if (v instanceof ScrollView) {
            ((ScrollView) v).setOnScrollChangeListener((view, sx, sy, osx, osy) -> scheduleRefresh(30));
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) watchScroll(g.getChildAt(i));
        }
    }

    public void setBottomInset(int inset) {
        // The floating bar sits above the gesture area via its bottom margin.
        bottomInset = inset;
        strip.setPadding(Ui.dp(getContext(), 8), Ui.dp(getContext(), 6),
                Ui.dp(getContext(), 8), Ui.dp(getContext(), 6));
    }

    public static int height(Context c, int inset) {
        return Ui.dp(c, CONTENT_HEIGHT_DP);
    }

    private void scheduleRefresh(int delay) {
        removeCallbacks(refreshTask);
        postDelayed(refreshTask, delay);
    }

    private void refreshBackdrop() {
        if (content == null || getWidth() <= 0 || getHeight() <= 0 || content.getHeight() <= 0) {
            return;
        }
        backdrop.refresh();
        lastRefresh = SystemClock.uptimeMillis();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        scheduleRefresh(80);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        float r = Ui.dpf(getContext(), 28);
        float inset = Ui.dpf(getContext(), 0.8f);
        canvas.drawRoundRect(inset, inset, getWidth() - inset, getHeight() - inset,
                r, r, border);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(refreshTask);
        super.onDetachedFromWindow();
    }

    /**
     * Hardware RenderNode backdrop. The previous implementation drew the page into a
     * software Bitmap; that loses hardware layers and produces a blank/static strip.
     * Recording the page into a RenderNode and blurring that node is the same model
     * used by Kyant0/AndroidLiquidGlass (Compose GraphicsLayer + RenderEffect).
     */
    private final class BackdropView extends View {
        private final RenderNode node = new RenderNode("HyperReplayGlass");
        private final Path shape = new Path();
        private final int pad;
        private final float radius;

        BackdropView(Context c) {
            super(c);
            setWillNotDraw(false);
            pad = Ui.dp(c, 18);
            radius = Ui.dpf(c, 28);
        }

        void refresh() {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0 || content == null) return;
            int nodeH = h + pad * 2;
            node.setPosition(0, 0, w, nodeH);
            RecordingCanvas canvas = node.beginRecording(w, nodeH);
            canvas.translate(-GlassNav.this.getLeft(), -(content.getHeight() - h - pad));
            content.draw(canvas);
            node.endRecording();
            if (Build.VERSION.SDK_INT >= 31) {
                node.setRenderEffect(RenderEffect.createBlurEffect(
                        Ui.dpf(getContext(), 22), Ui.dpf(getContext(), 22),
                        Shader.TileMode.CLAMP));
            }
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            shape.reset();
            shape.addRoundRect(0, 0, w, h,
                    new float[]{radius, radius, radius, radius,
                            radius, radius, radius, radius}, Path.Direction.CW);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (getWidth() <= 0 || getHeight() <= 0) return;
            canvas.save();
            canvas.clipPath(shape);
            canvas.translate(0, -pad);
            canvas.drawRenderNode(node);
            canvas.restore();
        }
    }

    private final class TabItem extends FrameLayout {
        private final LinearLayout pill;
        private final IconView icon;
        private final TextView label;
        private boolean on;

        TabItem(Context c, int iconKind, String text) {
            super(c);
            setClickable(true);
            setFocusable(true);
            pill = new LinearLayout(c);
            pill.setOrientation(LinearLayout.VERTICAL);
            pill.setGravity(Gravity.CENTER);
            pill.setPadding(Ui.dp(c, 12), Ui.dp(c, 5), Ui.dp(c, 12), Ui.dp(c, 5));
            icon = new IconView(c);
            icon.setKind(iconKind);
            icon.setTint(Ui.text(c));
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(c, 23), Ui.dp(c, 23));
            pill.addView(icon, ilp);
            label = Ui.textView(c, text, 10, Ui.text(c), true);
            label.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = Ui.dp(c, 2);
            pill.addView(label, tlp);
            LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            lp.gravity = Gravity.CENTER;
            addView(pill, lp);
        }

        void applySelected(boolean selected) {
            if (on == selected && pill.getBackground() != null) return;
            on = selected;
            int accent = Ui.accent(getContext());
            if (selected) {
                pill.setBackground(Ui.rounded(getContext(), Ui.alpha(accent, 0.18f), 16));
                icon.setTint(0xFFFFFFFF);
                label.setTextColor(0xFFFFFFFF);
            } else {
                pill.setBackground(null);
                icon.setTint(Ui.text(getContext()));
                label.setTextColor(Ui.text(getContext()));
            }
            pill.animate().cancel();
            pill.setScaleX(selected ? 1f : 0.94f);
            pill.setScaleY(selected ? 1f : 0.94f);
            pill.animate().scaleX(selected ? 1.06f : 1f).scaleY(selected ? 1.06f : 1f)
                    .setDuration(160).withEndAction(() -> pill.animate().scaleX(1f).scaleY(1f)
                            .setDuration(120).start()).start();
        }
    }
}
