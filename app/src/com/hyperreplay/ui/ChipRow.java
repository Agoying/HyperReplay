package com.hyperreplay.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Horizontally scrolling preset chips (15s / 30s / 1min ...). */
public final class ChipRow extends HorizontalScrollView {
    public interface OnSelected {
        void onSelected(int index);
    }

    private final LinearLayout strip;
    private final List<TextView> chips = new ArrayList<>();
    private int selected;
    private OnSelected listener;
    private final int accent;

    public ChipRow(Context c) {
        super(c);
        setHorizontalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        setClipToPadding(false);
        strip = new LinearLayout(c);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        addView(strip, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        accent = Ui.accent(c);
    }

    public void setOptions(List<String> labels) {
        chips.clear();
        strip.removeAllViews();
        for (int i = 0; i < labels.size(); i++) {
            final int index = i;
            TextView t = new TextView(getContext());
            t.setText(labels.get(i));
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            t.setGravity(Gravity.CENTER);
            t.setPadding(Ui.dp(getContext(), 15), Ui.dp(getContext(), 9),
                    Ui.dp(getContext(), 15), Ui.dp(getContext(), 9));
            t.setOnClickListener(v -> select(index, true));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(getContext(), 8);
            t.setLayoutParams(lp);
            strip.addView(t);
            chips.add(t);
        }
        paint();
    }

    public void select(int index) {
        select(index, false);
    }

    public void select(int index, boolean notify) {
        if (index < 0 || index >= chips.size()) return;
        selected = index;
        paint();
        if (notify && listener != null) listener.onSelected(index);
    }

    public int selected() {
        return selected;
    }

    public void setOnSelected(OnSelected l) {
        listener = l;
    }

    private void paint() {
        for (int i = 0; i < chips.size(); i++) {
            TextView t = chips.get(i);
            boolean on = i == selected;
            if (on) {
                t.setBackground(Ui.rounded(getContext(), accent, 12));
                t.setTextColor(0xFFFFFFFF);
            } else {
                t.setBackground(Ui.ripple(getContext(),
                        Ui.rounded(getContext(), Ui.surface2(getContext()), 12), Ui.alpha(accent, 0.12f)));
                t.setTextColor(Ui.text(getContext()));
            }
        }
    }
}
