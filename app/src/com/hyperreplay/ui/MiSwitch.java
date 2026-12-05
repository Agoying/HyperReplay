package com.hyperreplay.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/** MIUI-style pill switch with a spring-free, quick thumb slide. */
public final class MiSwitch extends View {
    public interface OnChangeListener {
        void onChanged(MiSwitch view, boolean checked);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean checked;
    private float progress;
    private ValueAnimator anim;
    private OnChangeListener listener;
    private int accent;

    public MiSwitch(Context c) {
        super(c);
        setClickable(true);
        setFocusable(true);
        accent = Ui.accent(c);
        shadow.setColor(0x33000000);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
    }

    public boolean isChecked() {
        return checked;
    }

    public void setChecked(boolean v) {
        setChecked(v, true);
    }

    public void setChecked(boolean v, boolean animate) {
        if (checked == v) return;
        checked = v;
        if (anim != null) anim.cancel();
        if (!animate) {
            progress = v ? 1f : 0f;
            invalidate();
        } else {
            anim = ValueAnimator.ofFloat(progress, v ? 1f : 0f);
            anim.setDuration(180);
            anim.setInterpolator(new DecelerateInterpolator());
            anim.addUpdateListener(a -> {
                progress = (float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        }
        if (listener != null) listener.onChanged(this, checked);
    }

    public void setOnChangeListener(OnChangeListener l) {
        listener = l;
    }

    public void setAccent(int c) {
        accent = c;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(resolveSize(Ui.dp(getContext(), 50), widthMeasureSpec),
                resolveSize(Ui.dp(getContext(), 30), heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float trackH = Math.min(h * 0.86f, Ui.dpf(getContext(), 30));
        float top = (h - trackH) / 2f;
        float radius = trackH / 2f;
        int off = Ui.mix(Ui.outline(getContext()), Ui.surface2(getContext()), 0.42f);
        int track = Ui.mix(off, accent, progress);
        paint.setColor(track);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(new RectF(0, top, w, top + trackH), radius, radius, paint);
        if (progress < 0.98f) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Ui.dpf(getContext(), 0.8f));
            paint.setColor(Ui.alpha(Color.WHITE, 0.20f * (1 - progress)));
            canvas.drawRoundRect(new RectF(0.4f, top + 0.4f, w - 0.4f, top + trackH - 0.4f),
                    radius, radius, paint);
        }
        float thumbR = radius - Ui.dpf(getContext(), 2.4f);
        float cx = radius + progress * (w - radius * 2);
        shadow.setShadowLayer(Ui.dpf(getContext(), 3), 0, Ui.dpf(getContext(), 1.4f), 0x40000000);
        paint.setColor(Color.WHITE);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(cx, h / 2f, thumbR, shadow);
        canvas.drawCircle(cx, h / 2f, thumbR, paint);
        paint.clearShadowLayer();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            if (e.getX() >= 0 && e.getX() <= getWidth() && e.getY() >= 0 && e.getY() <= getHeight()) {
                setChecked(!checked);
                performClick();
            }
        }
        return true;
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        setAlpha(enabled ? 1f : 0.45f);
    }
}
