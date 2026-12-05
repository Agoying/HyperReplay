package com.hyperreplay.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/** 24dp geometric icon set drawn with strokes, matching MIUI X's light line style. */
public final class IconView extends View {
    public static final int REPLAY = 1;
    public static final int SETTINGS = 2;
    public static final int TUNE = 3;
    public static final int FOLDER = 4;
    public static final int SAVE = 5;
    public static final int PLAY = 6;
    public static final int SHARE = 7;
    public static final int TRASH = 8;
    public static final int EDIT = 9;
    public static final int CHEVRON = 10;
    public static final int CHECK = 11;
    public static final int MIC = 12;
    public static final int SPEAKER = 13;
    public static final int TOUCH = 14;
    public static final int CLOCK = 15;
    public static final int DISK = 16;
    public static final int SHIELD = 17;
    public static final int BELL = 18;
    public static final int MONITOR = 19;
    public static final int GAUGE = 20;
    public static final int FILM = 21;
    public static final int CLOSE = 22;
    public static final int MORE = 23;
    public static final int BACK = 24;
    public static final int STOP = 25;
    public static final int RECORD = 26;
    public static final int INFO = 27;
    public static final int THERMO = 28;
    public static final int CPU = 29;
    public static final int PALETTE = 30;
    public static final int SORT = 31;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int kind = REPLAY;
    private int tint = Color.WHITE;

    public IconView(Context c) {
        this(c, null);
    }

    public IconView(Context c, AttributeSet attrs) {
        super(c, attrs);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setKind(int kind) {
        this.kind = kind;
        invalidate();
    }

    public int kind() {
        return kind;
    }

    public void setTint(int color) {
        this.tint = color;
        invalidate();
    }

    public int tint() {
        return tint;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int def = Ui.dp(getContext(), 24);
        setMeasuredDimension(resolveSize(def, widthMeasureSpec), resolveSize(def, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float size = Math.min(getWidth(), getHeight());
        if (size <= 0) return;
        canvas.save();
        canvas.translate((getWidth() - size) / 2f, (getHeight() - size) / 2f);
        canvas.scale(size / 24f, size / 24f);
        paint.setColor(tint);
        paint.setStrokeWidth(1.8f);
        paint.setStyle(Paint.Style.STROKE);
        drawIcon(canvas);
        canvas.restore();
    }

    private void drawIcon(Canvas c) {
        RectF r;
        Path p;
        switch (kind) {
            case REPLAY:
                r = new RectF(3.2f, 3.2f, 20.8f, 20.8f);
                c.drawArc(r, -55, 295, false, paint);
                p = new Path();
                p.moveTo(16.4f, 2.2f);
                p.lineTo(20.9f, 4.4f);
                p.lineTo(17.1f, 7.4f);
                c.drawPath(p, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(12f, 12f, 2.4f, paint);
                paint.setStyle(Paint.Style.STROKE);
                break;
            case SETTINGS:
                c.drawLine(3.5f, 7f, 20.5f, 7f, paint);
                c.drawLine(3.5f, 12f, 20.5f, 12f, paint);
                c.drawLine(3.5f, 17f, 20.5f, 17f, paint);
                circle(c, 9f, 7f, 2.2f);
                circle(c, 16f, 12f, 2.2f);
                circle(c, 7f, 17f, 2.2f);
                break;
            case TUNE:
                c.drawLine(7f, 3.5f, 7f, 20.5f, paint);
                c.drawLine(17f, 3.5f, 17f, 20.5f, paint);
                circle(c, 7f, 9f, 2.4f);
                circle(c, 17f, 15f, 2.4f);
                break;
            case FOLDER:
                p = new Path();
                p.moveTo(3f, 7.2f);
                p.lineTo(3f, 18.4f);
                p.quadTo(3f, 20f, 4.7f, 20f);
                p.lineTo(19.3f, 20f);
                p.quadTo(21f, 20f, 21f, 18.4f);
                p.lineTo(21f, 8.6f);
                p.quadTo(21f, 7f, 19.3f, 7f);
                p.lineTo(12.2f, 7f);
                p.lineTo(10.2f, 5f);
                p.lineTo(4.7f, 5f);
                p.quadTo(3f, 5f, 3f, 6.7f);
                p.close();
                c.drawPath(p, paint);
                break;
            case SAVE:
                c.drawLine(12f, 3f, 12f, 15f, paint);
                c.drawLine(7.5f, 10.8f, 12f, 15.3f, paint);
                c.drawLine(16.5f, 10.8f, 12f, 15.3f, paint);
                p = new Path();
                p.moveTo(4f, 15.5f);
                p.lineTo(4f, 19f);
                p.quadTo(4f, 21f, 6f, 21f);
                p.lineTo(18f, 21f);
                p.quadTo(20f, 21f, 20f, 19f);
                p.lineTo(20f, 15.5f);
                c.drawPath(p, paint);
                break;
            case PLAY:
                paint.setStyle(Paint.Style.FILL);
                p = new Path();
                p.moveTo(8f, 5.5f);
                p.lineTo(19.5f, 12f);
                p.lineTo(8f, 18.5f);
                p.close();
                c.drawPath(p, paint);
                paint.setStyle(Paint.Style.STROKE);
                break;
            case SHARE:
                circle(c, 6.5f, 12f, 2.5f);
                circle(c, 17.5f, 6f, 2.5f);
                circle(c, 17.5f, 18f, 2.5f);
                c.drawLine(8.7f, 10.8f, 15.3f, 7.2f, paint);
                c.drawLine(8.7f, 13.2f, 15.3f, 16.8f, paint);
                break;
            case TRASH:
                c.drawLine(4f, 6.5f, 20f, 6.5f, paint);
                c.drawLine(9f, 6.5f, 9.6f, 4f, paint);
                c.drawLine(15f, 6.5f, 14.4f, 4f, paint);
                c.drawLine(9.6f, 4f, 14.4f, 4f, paint);
                p = new Path();
                p.moveTo(6f, 7f);
                p.lineTo(7f, 19f);
                p.quadTo(7.1f, 20.5f, 8.6f, 20.5f);
                p.lineTo(15.4f, 20.5f);
                p.quadTo(16.9f, 20.5f, 17f, 19f);
                p.lineTo(18f, 7f);
                c.drawPath(p, paint);
                c.drawLine(10.2f, 10f, 10.6f, 17.2f, paint);
                c.drawLine(13.8f, 10f, 13.4f, 17.2f, paint);
                break;
            case EDIT:
                p = new Path();
                p.moveTo(4f, 20f);
                p.lineTo(5.2f, 15.2f);
                p.lineTo(15.5f, 4.9f);
                p.quadTo(16.8f, 3.6f, 18.1f, 4.9f);
                p.lineTo(19.1f, 5.9f);
                p.quadTo(20.4f, 7.2f, 19.1f, 8.5f);
                p.lineTo(8.8f, 18.8f);
                p.close();
                c.drawPath(p, paint);
                c.drawLine(13.8f, 6.6f, 17.4f, 10.2f, paint);
                break;
            case CHEVRON:
                c.drawLine(9.5f, 5f, 16.5f, 12f, paint);
                c.drawLine(16.5f, 12f, 9.5f, 19f, paint);
                break;
            case CHECK:
                c.drawLine(4.5f, 12.5f, 9.5f, 17.5f, paint);
                c.drawLine(9.5f, 17.5f, 19.5f, 6.5f, paint);
                break;
            case MIC:
                r = new RectF(8.5f, 3f, 15.5f, 14f);
                c.drawRoundRect(r, 3.5f, 3.5f, paint);
                c.drawArc(new RectF(5f, 6f, 19f, 18f), 0, 180, false, paint);
                c.drawLine(12f, 18f, 12f, 21f, paint);
                c.drawLine(8.5f, 21f, 15.5f, 21f, paint);
                break;
            case SPEAKER:
                p = new Path();
                p.moveTo(4f, 9.5f);
                p.lineTo(8f, 9.5f);
                p.lineTo(12.5f, 5.5f);
                p.lineTo(12.5f, 18.5f);
                p.lineTo(8f, 14.5f);
                p.lineTo(4f, 14.5f);
                p.close();
                c.drawPath(p, paint);
                c.drawArc(new RectF(11f, 7f, 18f, 17f), -50, 100, false, paint);
                c.drawArc(new RectF(9.5f, 4.5f, 21f, 19.5f), -45, 90, false, paint);
                break;
            case TOUCH:
                circle(c, 12f, 12f, 7.2f);
                circle(c, 12f, 12f, 2.2f);
                c.drawLine(12f, 2f, 12f, 5f, paint);
                c.drawLine(12f, 19f, 12f, 22f, paint);
                c.drawLine(2f, 12f, 5f, 12f, paint);
                c.drawLine(19f, 12f, 22f, 12f, paint);
                break;
            case CLOCK:
                circle(c, 12f, 12f, 8.8f);
                c.drawLine(12f, 6.8f, 12f, 12f, paint);
                c.drawLine(12f, 12f, 16f, 14f, paint);
                break;
            case DISK:
                r = new RectF(4f, 5f, 20f, 10f);
                c.drawOval(r, paint);
                c.drawLine(4f, 5f, 4f, 19f, paint);
                c.drawLine(20f, 5f, 20f, 19f, paint);
                c.drawArc(new RectF(4f, 14f, 20f, 19f), 0, 180, false, paint);
                break;
            case SHIELD:
                p = new Path();
                p.moveTo(12f, 3f);
                p.lineTo(19.5f, 6f);
                p.lineTo(19.5f, 11.5f);
                p.quadTo(19.5f, 17.5f, 12f, 21f);
                p.quadTo(4.5f, 17.5f, 4.5f, 11.5f);
                p.lineTo(4.5f, 6f);
                p.close();
                c.drawPath(p, paint);
                c.drawLine(8.5f, 12f, 11f, 14.5f, paint);
                c.drawLine(11f, 14.5f, 15.5f, 9.5f, paint);
                break;
            case BELL:
                p = new Path();
                p.moveTo(6f, 16f);
                p.lineTo(6f, 11f);
                p.quadTo(6f, 6f, 12f, 6f);
                p.quadTo(18f, 6f, 18f, 11f);
                p.lineTo(18f, 16f);
                p.lineTo(19.5f, 18f);
                p.lineTo(4.5f, 18f);
                p.close();
                c.drawPath(p, paint);
                c.drawArc(new RectF(10f, 18f, 14f, 22f), 0, 180, false, paint);
                break;
            case MONITOR:
                c.drawRoundRect(new RectF(3f, 4.5f, 21f, 16.5f), 2f, 2f, paint);
                c.drawLine(12f, 16.5f, 12f, 20f, paint);
                c.drawLine(8f, 20f, 16f, 20f, paint);
                break;
            case GAUGE:
                c.drawArc(new RectF(3.5f, 5f, 20.5f, 22f), 200, 140, false, paint);
                c.drawLine(12f, 14f, 16f, 9f, paint);
                c.drawCircle(12f, 14f, 1.4f, paint);
                break;
            case FILM:
                c.drawRoundRect(new RectF(3f, 4.5f, 21f, 19.5f), 2.5f, 2.5f, paint);
                c.drawLine(7.5f, 4.5f, 7.5f, 19.5f, paint);
                c.drawLine(16.5f, 4.5f, 16.5f, 19.5f, paint);
                c.drawLine(3f, 9f, 7.5f, 9f, paint);
                c.drawLine(3f, 15f, 7.5f, 15f, paint);
                c.drawLine(16.5f, 9f, 21f, 9f, paint);
                c.drawLine(16.5f, 15f, 21f, 15f, paint);
                break;
            case CLOSE:
                c.drawLine(6f, 6f, 18f, 18f, paint);
                c.drawLine(18f, 6f, 6f, 18f, paint);
                break;
            case MORE:
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(6f, 12f, 1.6f, paint);
                c.drawCircle(12f, 12f, 1.6f, paint);
                c.drawCircle(18f, 12f, 1.6f, paint);
                paint.setStyle(Paint.Style.STROKE);
                break;
            case BACK:
                c.drawLine(14.5f, 5f, 7.5f, 12f, paint);
                c.drawLine(7.5f, 12f, 14.5f, 19f, paint);
                break;
            case STOP:
                paint.setStyle(Paint.Style.FILL);
                c.drawRoundRect(new RectF(7f, 7f, 17f, 17f), 2f, 2f, paint);
                paint.setStyle(Paint.Style.STROKE);
                break;
            case RECORD:
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(12f, 12f, 6.5f, paint);
                paint.setStyle(Paint.Style.STROKE);
                break;
            case INFO:
                circle(c, 12f, 12f, 8.7f);
                c.drawLine(12f, 10.5f, 12f, 16.5f, paint);
                c.drawPoint(12f, 7.8f, paint);
                break;
            case THERMO:
                p = new Path();
                p.moveTo(10f, 14.5f);
                p.lineTo(10f, 5.5f);
                p.quadTo(10f, 3f, 12f, 3f);
                p.quadTo(14f, 3f, 14f, 5.5f);
                p.lineTo(14f, 14.5f);
                p.quadTo(16f, 16f, 16f, 18f);
                p.quadTo(16f, 21f, 12f, 21f);
                p.quadTo(8f, 21f, 8f, 18f);
                p.quadTo(8f, 16f, 10f, 14.5f);
                c.drawPath(p, paint);
                c.drawLine(12f, 9f, 12f, 18f, paint);
                break;
            case CPU:
                c.drawRoundRect(new RectF(6f, 6f, 18f, 18f), 2f, 2f, paint);
                c.drawRoundRect(new RectF(9.5f, 9.5f, 14.5f, 14.5f), 1f, 1f, paint);
                for (int i = 0; i < 3; i++) {
                    float x = 8f + i * 4f;
                    c.drawLine(x, 6f, x, 3f, paint);
                    c.drawLine(x, 18f, x, 21f, paint);
                    float y = 8f + i * 4f;
                    c.drawLine(6f, y, 3f, y, paint);
                    c.drawLine(18f, y, 21f, y, paint);
                }
                break;
            case PALETTE:
                circle(c, 12f, 12f, 8.7f);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(8f, 9f, 1.3f, paint);
                c.drawCircle(12f, 7.5f, 1.3f, paint);
                c.drawCircle(16f, 9.5f, 1.3f, paint);
                c.drawCircle(9f, 15f, 1.3f, paint);
                paint.setStyle(Paint.Style.STROKE);
                break;
            case SORT:
                c.drawLine(4f, 6.5f, 20f, 6.5f, paint);
                c.drawLine(4f, 12f, 15f, 12f, paint);
                c.drawLine(4f, 17.5f, 10f, 17.5f, paint);
                break;
            default:
                break;
        }
    }

    private void circle(Canvas c, float x, float y, float r) {
        c.drawCircle(x, y, r, paint);
    }
}
