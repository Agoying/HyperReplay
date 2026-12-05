package com.hyperreplay.service;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Toast;

import com.hyperreplay.MainActivity;

/** Draggable save orb; excluded from capture with FLAG_SECURE. */
final class FloatingBall {
    private static final int BASE_DP = 46;
    private static final int HIDDEN_TOUCH_DP = 24;
    private static final int HANDLE_DP = 8;
    private static final int EDGE_DP = 28;
    private static final long HIDE_DELAY_MS = 1200L;
    private static final long SUMMON_GUARD_MS = 2500L;

    private final Context context;
    private final CaptureService service;
    private final WindowManager wm;
    private BallView view;
    private WindowManager.LayoutParams lp;
    private boolean attached;
    private int startX, startY;
    private float downRawX, downRawY;
    private long downAt;
    private boolean dragging;
    private boolean hidden;
    private boolean summoning;
    private int side = 1;
    private long summonUntil;

    private final Runnable hideRunnable = this::hideAtEdge;

    FloatingBall(CaptureService service) {
        this.service = service;
        this.context = service;
        this.wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
    }

    boolean canShow() {
        return Settings.canDrawOverlays(context);
    }

    void show() {
        if (attached || !canShow()) return;
        int size = dp(BASE_DP);
        int screenW = context.getResources().getDisplayMetrics().widthPixels;
        int screenH = context.getResources().getDisplayMetrics().heightPixels;
        view = new BallView(context);
        lp = new WindowManager.LayoutParams(size, size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_SECURE,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = screenW - size - dp(6);
        lp.y = (int) (screenH * 0.42f);
        view.setOnTouchListener(this::onTouch);
        try {
            wm.addView(view, lp);
            attached = true;
        } catch (Throwable t) {
            attached = false;
        }
    }

    void hide() {
        cancelHide();
        if (view != null && attached) {
            try {
                wm.removeView(view);
            } catch (Throwable ignored) {
            }
        }
        attached = false;
        view = null;
    }

    private boolean onTouch(View v, MotionEvent e) {
        if (hidden) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                summoning = true;
                expand();
            }
            return true;
        }
        if (summoning) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP
                    || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                summoning = false;
            }
            return true;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                cancelHide();
                startX = lp.x;
                startY = lp.y;
                downRawX = e.getRawX();
                downRawY = e.getRawY();
                downAt = SystemClock.uptimeMillis();
                dragging = false;
                v.animate().scaleX(0.9f).scaleY(0.9f).setDuration(90).start();
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getRawX() - downRawX;
                float dy = e.getRawY() - downRawY;
                if (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6)) dragging = true;
                if (dragging) {
                    lp.x = startX + (int) dx;
                    lp.y = startY + (int) dy;
                    clamp();
                    update();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                v.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
                if (!dragging && SystemClock.uptimeMillis() - downAt < 600) {
                    service.save();
                } else if (!dragging) {
                    openApp();
                }
                if (dragging) settleAfterDrag();
                return true;
            default:
                return false;
        }
    }

    private void settleAfterDrag() {
        int screenW = context.getResources().getDisplayMetrics().widthPixels;
        int center = lp.x + lp.width / 2;
        boolean nearLeft = center < dp(EDGE_DP);
        boolean nearRight = center > screenW - dp(EDGE_DP);
        if (!nearLeft && !nearRight) return;
        side = nearLeft ? 0 : 1;
        lp.x = side == 0 ? dp(6) : screenW - dp(BASE_DP) - dp(6);
        update();
        scheduleHide(HIDE_DELAY_MS);
    }

    private void hideAtEdge() {
        if (!attached || hidden) return;
        long now = SystemClock.uptimeMillis();
        if (now < summonUntil) {
            scheduleHide(summonUntil - now);
            return;
        }
        hidden = true;
        int screenW = context.getResources().getDisplayMetrics().widthPixels;
        int fromW = lp.width;
        int fromX = lp.x;
        int toW = dp(HIDDEN_TOUCH_DP);
        int toX = side == 0 ? 0 : screenW - toW;
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(220L);
        a.addUpdateListener(v -> {
            float f = (float) v.getAnimatedValue();
            lp.width = Math.round(fromW + (toW - fromW) * f);
            lp.x = Math.round(fromX + (toX - fromX) * f);
            if (view != null) view.setAlpha(1f - 0.55f * f);
            update();
        });
        a.start();
    }

    private void expand() {
        if (!attached || !hidden) return;
        hidden = false;
        summonUntil = SystemClock.uptimeMillis() + SUMMON_GUARD_MS;
        cancelHide();
        int screenW = context.getResources().getDisplayMetrics().widthPixels;
        int fromW = lp.width;
        int fromX = lp.x;
        int toW = dp(BASE_DP);
        int toX = side == 0 ? dp(6) : screenW - toW - dp(6);
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(220L);
        a.addUpdateListener(v -> {
            float f = (float) v.getAnimatedValue();
            lp.width = Math.round(fromW + (toW - fromW) * f);
            lp.x = Math.round(fromX + (toX - fromX) * f);
            if (view != null) view.setAlpha(0.45f + 0.55f * f);
            update();
        });
        a.start();
        scheduleHide(SUMMON_GUARD_MS);
    }

    private void scheduleHide(long delayMs) {
        if (view == null) return;
        view.removeCallbacks(hideRunnable);
        view.postDelayed(hideRunnable, Math.max(0L, delayMs));
    }

    private void cancelHide() {
        if (view != null) view.removeCallbacks(hideRunnable);
    }

    private void update() {
        try {
            if (attached) wm.updateViewLayout(view, lp);
        } catch (Throwable ignored) {
        }
    }

    private void openApp() {
        try {
            Intent i = new Intent(context, MainActivity.class);
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            context.startActivity(i);
        } catch (Throwable ignored) {
        }
    }

    private void clamp() {
        int screenW = context.getResources().getDisplayMetrics().widthPixels;
        int screenH = context.getResources().getDisplayMetrics().heightPixels;
        lp.x = Math.max(0, Math.min(lp.x, screenW - lp.width));
        lp.y = Math.max(dp(24), Math.min(lp.y, screenH - lp.height - dp(24)));
    }

    private int dp(int v) {
        return Math.round(v * context.getResources().getDisplayMetrics().density);
    }

    private final class BallView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint icon = new Paint(Paint.ANTI_ALIAS_FLAG);

        BallView(Context c) {
            super(c);
            setLayerType(LAYER_TYPE_HARDWARE, null);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (hidden) {
                drawHandle(canvas, w, h);
                return;
            }
            float cx = w / 2f;
            float cy = h / 2f;
            float r = Math.min(w, h) * 0.44f;
            paint.setShader(new RadialGradient(cx - r * 0.25f, cy - r * 0.3f, r * 1.5f,
                    new int[]{Color.parseColor("#FFB067"), Color.parseColor("#FF6A00"),
                            Color.parseColor("#E84E00")},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx, cy, r, paint);
            paint.setShader(new LinearGradient(0, 0, 0, h, 0x55FFFFFF, 0x11FFFFFF,
                    Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, r, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.2f));
            paint.setColor(0x66FFFFFF);
            canvas.drawCircle(cx, cy, r, paint);
            // White recording dot + save arrow.
            icon.setColor(Color.WHITE);
            icon.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx, cy - r * 0.18f, r * 0.20f, icon);
            icon.setStyle(Paint.Style.STROKE);
            icon.setStrokeWidth(dp(2.2f));
            icon.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawLine(cx - r * 0.32f, cy + r * 0.18f, cx, cy + r * 0.55f, icon);
            canvas.drawLine(cx + r * 0.32f, cy + r * 0.18f, cx, cy + r * 0.55f, icon);
        }

        private void drawHandle(Canvas canvas, float w, float h) {
            float hw = Math.min(w, dp(HANDLE_DP));
            float left = side == 0 ? 0 : w - hw;
            RectF r = new RectF(left, h * 0.18f, left + hw, h * 0.82f);
            paint.setShader(new LinearGradient(left, r.top, left + hw, r.bottom,
                    new int[]{0xFFFFB067, 0xFFFF6A00, 0xFFE84E00},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            paint.setStyle(Paint.Style.FILL);
            canvas.drawRoundRect(r, hw / 2f, hw / 2f, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1f));
            paint.setColor(0x99FFFFFF);
            canvas.drawRoundRect(r, hw / 2f, hw / 2f, paint);
            icon.setColor(0xCCFFFFFF);
            icon.setStyle(Paint.Style.STROKE);
            icon.setStrokeWidth(dp(1.6f));
            icon.setStrokeCap(Paint.Cap.ROUND);
            float cx = left + hw / 2f;
            canvas.drawLine(cx, h * 0.40f, cx, h * 0.60f, icon);
        }

        private int dp(float v) {
            return Math.round(v * getResources().getDisplayMetrics().density);
        }
    }
}
