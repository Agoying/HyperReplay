package com.hyperreplay.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.util.SparseArray;
import android.view.MotionEvent;
import android.view.View;

import com.hyperreplay.App;
import com.hyperreplay.core.Prefs;

import java.util.ArrayList;

/**
 * Non-touchable overlay that draws a dot under every finger and lets it fade after lift.
 * It is fed from Activity.dispatchTouchEvent(), so it never consumes input.
 */
public final class TouchPointerView extends View {
    private static final int MAX_TRAIL = 28;

    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trail = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final SparseArray<Pointer> fingers = new SparseArray<>();

    private int color;
    private float radius;
    private long fadeMs;

    private static final class Pointer {
        float x;
        float y;
        long upAt;
        final ArrayList<float[]> history = new ArrayList<>();
    }

    public TouchPointerView(Context context) {
        super(context);
        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        dot.setStyle(Paint.Style.FILL);
        ring.setStyle(Paint.Style.STROKE);
        trail.setStyle(Paint.Style.STROKE);
        trail.setStrokeCap(Paint.Cap.ROUND);
        refreshStyle();
    }

    public void refreshStyle() {
        Prefs p = App.get().prefs();
        color = p.touchColor();
        radius = Ui.dpf(getContext(), p.touchSize() / 2f);
        fadeMs = Math.max(120, p.touchTrail());
        ring.setStrokeWidth(Ui.dpf(getContext(), 1.6f));
        trail.setStrokeWidth(Math.max(1f, radius * 0.55f));
        invalidate();
    }

    public void feed(MotionEvent ev) {
        if (ev == null) return;
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                int i = ev.getActionIndex();
                Pointer p = new Pointer();
                p.x = ev.getX(i);
                p.y = ev.getY(i);
                addPoint(p, p.x, p.y);
                fingers.put(ev.getPointerId(i), p);
                break;
            }
            case MotionEvent.ACTION_MOVE: {
                for (int i = 0; i < ev.getPointerCount(); i++) {
                    Pointer p = fingers.get(ev.getPointerId(i));
                    if (p == null) {
                        p = new Pointer();
                        fingers.put(ev.getPointerId(i), p);
                    }
                    for (int h = 0; h < ev.getHistorySize(); h++) {
                        addPoint(p, ev.getHistoricalX(i, h), ev.getHistoricalY(i, h));
                    }
                    addPoint(p, ev.getX(i), ev.getY(i));
                }
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP: {
                Pointer p = fingers.get(ev.getPointerId(ev.getActionIndex()));
                if (p != null && p.upAt == 0) p.upAt = SystemClock.uptimeMillis();
                break;
            }
            case MotionEvent.ACTION_CANCEL: {
                long now = SystemClock.uptimeMillis();
                for (int i = 0; i < fingers.size(); i++) {
                    Pointer p = fingers.valueAt(i);
                    if (p.upAt == 0) p.upAt = now;
                }
                break;
            }
            default:
                break;
        }
        postInvalidateOnAnimation();
    }

    private static void addPoint(Pointer p, float x, float y) {
        p.x = x;
        p.y = y;
        if (p.history.isEmpty()
                || Math.abs(p.history.get(p.history.size() - 1)[0] - x) > 1.2f
                || Math.abs(p.history.get(p.history.size() - 1)[1] - y) > 1.2f) {
            p.history.add(new float[]{x, y});
            if (p.history.size() > MAX_TRAIL) p.history.remove(0);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        for (int i = 0; i < fingers.size(); i++) {
            Pointer p = fingers.valueAt(i);
            float alpha = p.upAt == 0 ? 1f : 1f - (now - p.upAt) / (float) fadeMs;
            if (alpha <= 0f) {
                fingers.removeAt(i--);
                continue;
            }

            int n = p.history.size();
            for (int j = 0; j < n - 1; j++) {
                float[] a = p.history.get(j);
                float[] b = p.history.get(j + 1);
                float t = (j + 1f) / n;
                trail.setColor(color);
                trail.setAlpha((int) (alpha * 130 * t));
                canvas.drawLine(a[0], a[1], b[0], b[1], trail);
            }

            dot.setColor(color);
            dot.setAlpha((int) (alpha * 210));
            canvas.drawCircle(p.x, p.y, radius, dot);

            ring.setColor(0xFFFFFFFF);
            ring.setAlpha((int) (alpha * 220));
            canvas.drawCircle(p.x, p.y, radius + Ui.dpf(getContext(), 1.2f), ring);
        }
        if (fingers.size() > 0) postInvalidateOnAnimation();
    }
}
