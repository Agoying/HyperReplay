package com.hyperreplay.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/** Title + live value + MIUI-tinted seek bar. */
public final class SliderRow extends LinearLayout {
    public interface Formatter {
        String format(int value);
    }

    public interface OnChanged {
        void onChanged(int value, boolean fromUser);
    }

    private final TextView title;
    private final TextView value;
    private final SeekBar bar;
    private int min;
    private int max;
    private int step = 1;
    private Formatter formatter;
    private OnChanged listener;
    private boolean updating;
    private final int accent;

    public SliderRow(Context c, String titleText) {
        super(c);
        setOrientation(VERTICAL);
        accent = Ui.accent(c);
        LinearLayout head = Ui.row(c);
        title = Ui.textView(c, titleText, 15, Ui.text(c), false);
        value = Ui.textView(c, "", 14, accent, true);
        value.setGravity(Gravity.END);
        head.addView(title, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(value, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(head);

        bar = new SeekBar(c);
        bar.setPadding(0, Ui.dp(c, 8), 0, 0);
        bar.setSplitTrack(false);
        bar.setMax(1);
        bar.setProgressTintList(ColorStateList.valueOf(accent));
        bar.setThumbTintList(ColorStateList.valueOf(accent));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(Ui.outline(c)));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (updating) return;
                int v = valueFor(progress);
                value.setText(label(v));
                if (listener != null) listener.onChanged(v, fromUser);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        addView(bar, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, 38)));
    }

    public void setRange(int min, int max, int step) {
        this.min = min;
        this.max = Math.max(min + step, max);
        this.step = Math.max(1, step);
        bar.setMax((this.max - this.min) / this.step);
    }

    public void setFormatter(Formatter f) {
        formatter = f;
        value.setText(label(getValue()));
    }

    public void setOnChanged(OnChanged l) {
        listener = l;
    }

    public int getValue() {
        return valueFor(bar.getProgress());
    }

    public void setValue(int v) {
        updating = true;
        int idx = Math.round((v - min) / (float) step);
        bar.setProgress(Math.max(0, Math.min(bar.getMax(), idx)));
        value.setText(label(getValue()));
        updating = false;
    }

    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        bar.setEnabled(enabled);
        setAlpha(enabled ? 1f : 0.4f);
    }

    private int valueFor(int progress) {
        return min + progress * step;
    }

    private String label(int v) {
        return formatter == null ? String.valueOf(v) : formatter.format(v);
    }
}
