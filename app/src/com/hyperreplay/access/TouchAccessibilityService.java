package com.hyperreplay.access;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

import com.hyperreplay.App;
import com.hyperreplay.core.Prefs;
import com.hyperreplay.service.CaptureService;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Two jobs:
 *  - draw a non-touchable touch indicator overlay (captured by MediaProjection), and
 *  - treat a double volume-down as the hardware save shortcut.
 */
public final class TouchAccessibilityService extends AccessibilityService {
    private static final String TAG = "HR.Touch";
    private static volatile TouchAccessibilityService instance;

    private WindowManager wm;
    private TouchView view;
    private boolean attached;
    private long lastVolumeDown;
    private Prefs prefs;

    public static TouchAccessibilityService get() {
        return instance;
    }

    public static boolean isConnected() {
        return instance != null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        prefs = App.get().prefs();
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        AccessibilityServiceInfo info = getServiceInfo();
        if (info != null) {
            info.flags |= AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
            try {
                setServiceInfo(info);
            } catch (Throwable ignored) {
            }
        }
        if (Build.VERSION.SDK_INT >= 34) {
            // Do NOT call setMotionEventSources(SOURCE_TOUCHSCREEN): Android 14 removes
            // those events from the rest of the system, which makes the device unusable.
            // A passive global touch overlay is not available to unrooted apps.
        }
        attachIfNeeded();
    }

    private void attachIfNeeded() {
        if (!prefs.touch()) {
            detach();
            return;
        }
        if (attached) {
            view.refreshStyle();
            return;
        }
        try {
            view = new TouchView(this);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.x = 0;
            lp.y = 0;
            wm.addView(view, lp);
            attached = true;
        } catch (Throwable t) {
            Log.w(TAG, "overlay add failed", t);
            attached = false;
        }
    }

    private void detach() {
        if (view != null && attached) {
            try {
                wm.removeView(view);
            } catch (Throwable ignored) {
            }
        }
        attached = false;
        view = null;
    }

    public void refresh() {
        if (prefs.touch()) attachIfNeeded();
        else detach();
        if (view != null) view.refreshStyle();
    }

    @Override
    public void onMotionEvent(MotionEvent event) {
        if (view == null || !attached) return;
        try {
            int action = event.getActionMasked();
            for (int i = 0; i < event.getPointerCount(); i++) {
                view.addPoint(event.getX(i), event.getY(i), action);
            }
        } catch (Throwable t) {
            Log.w(TAG, "motion", t);
        }
    }

    @Override
    public boolean onKeyEvent(android.view.KeyEvent event) {
        if (!prefs.volumeKey()) return false;
        if (event.getKeyCode() == android.view.KeyEvent.KEYCODE_VOLUME_DOWN
                && event.getAction() == android.view.KeyEvent.ACTION_DOWN
                && event.getRepeatCount() == 0) {
            long now = SystemClock.uptimeMillis();
            if (now - lastVolumeDown < 650) {
                lastVolumeDown = 0;
                try {
                    Intent i = new Intent(this, CaptureService.class);
                    i.setAction(CaptureService.ACTION_SAVE);
                    startService(i);
                } catch (Throwable t) {
                    Log.w(TAG, "volume save failed", t);
                }
            } else {
                lastVolumeDown = now;
            }
        }
        return false;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onDestroy() {
        detach();
        instance = null;
        super.onDestroy();
    }

    /** Transparent, non-touchable canvas for the touch point and fading trail. */
    static final class TouchView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final List<Point> points = new ArrayList<>();
        private int color;
        private float radius;
        private long trailMs;
        private boolean scheduled;

        TouchView(Context context) {
            super(context);
            setWillNotDraw(false);
            paint.setStyle(Paint.Style.FILL_AND_STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            refreshStyle();
        }

        void refreshStyle() {
            Prefs p = App.get().prefs();
            color = p.touchColor();
            float density = getResources().getDisplayMetrics().density;
            radius = p.touchSize() * density / 2f;
            trailMs = p.touchTrail();
            invalidate();
        }

        void addPoint(float x, float y, int action) {
            synchronized (points) {
                points.add(new Point(x, y, SystemClock.uptimeMillis()));
                if (points.size() > 120) points.remove(0);
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                // Keep the last point for the trail fade.
            }
            if (!scheduled) {
                scheduled = true;
                postInvalidateOnAnimation();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            long now = SystemClock.uptimeMillis();
            synchronized (points) {
                Iterator<Point> it = points.iterator();
                while (it.hasNext()) {
                    if (now - it.next().t > trailMs) it.remove();
                }
                if (points.isEmpty()) {
                    scheduled = false;
                    return;
                }
                Point prev = null;
                for (Point p : points) {
                    float age = Math.min(1f, (now - p.t) / (float) trailMs);
                    int alpha = (int) ((1f - age) * 210);
                    paint.setColor(color);
                    paint.setAlpha(alpha);
                    paint.setStrokeWidth(radius * 0.55f);
                    paint.setStyle(Paint.Style.STROKE);
                    if (prev != null) canvas.drawLine(prev.x, prev.y, p.x, p.y, paint);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setAlpha(Math.min(255, alpha + 30));
                    canvas.drawCircle(p.x, p.y, radius, paint);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(Math.max(1f, radius * 0.18f));
                    paint.setColor(Color.WHITE);
                    paint.setAlpha(Math.min(220, alpha + 20));
                    canvas.drawCircle(p.x, p.y, radius * 1.15f, paint);
                    prev = p;
                }
            }
            postInvalidateOnAnimation();
        }

        private static final class Point {
            final float x;
            final float y;
            final long t;

            Point(float x, float y, long t) {
                this.x = x;
                this.y = y;
                this.t = t;
            }
        }
    }
}
