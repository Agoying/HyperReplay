package com.hyperreplay.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Rounded segmented control, the MIUI X equivalent of a radio group. */
public final class Segmented extends LinearLayout {
    public interface OnSelected {
        void onSelected(int index);
    }

    private final List<TextView> tabs = new ArrayList<>();
    private final List<String> labels = new ArrayList<>();
    private int selected = -1;
    private OnSelected listener;
    private int accent;

    public Segmented(Context c) {
        super(c);
        setOrientation(HORIZONTAL);
        setPadding(Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4));
        setBackground(Ui.rounded(c, Ui.surface2(c), 16));
        accent = Ui.accent(c);
    }

    public void setOptions(List<String> options) {
        labels.clear();
        labels.addAll(options);
        tabs.clear();
        removeAllViews();
        for (int i = 0; i < options.size(); i++) {
            final int index = i;
            TextView t = new TextView(getContext());
            t.setText(options.get(i));
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            t.setGravity(Gravity.CENTER);
            t.setPadding(Ui.dp(getContext(), 6), Ui.dp(getContext(), 9),
                    Ui.dp(getContext(), 6), Ui.dp(getContext(), 9));
            t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            t.setOnClickListener(v -> select(index, true));
            LayoutParams lp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            t.setLayoutParams(lp);
            addView(t);
            tabs.add(t);
        }
        if (selected < 0 || selected >= tabs.size()) selected = 0;
        paint();
    }

    public int selected() {
        return selected;
    }

    public void select(int index) {
        select(index, false);
    }

    public void select(int index, boolean notify) {
        if (index < 0 || index >= tabs.size() || selected == index) {
            if (selected == -1 && !tabs.isEmpty()) {
                selected = index;
                paint();
            }
            return;
        }
        selected = index;
        paint();
        if (notify && listener != null) listener.onSelected(index);
    }

    public void setOnSelected(OnSelected l) {
        listener = l;
    }

    private void paint() {
        for (int i = 0; i < tabs.size(); i++) {
            TextView t = tabs.get(i);
            boolean on = i == selected;
            if (on) {
                t.setBackground(Ui.rounded(getContext(), Ui.alpha(accent, 0.16f), 12));
                t.setTextColor(accent);
            } else {
                t.setBackground(null);
                t.setTextColor(Ui.sub(getContext()));
            }
            t.animate().scaleX(on ? 1f : 0.97f).scaleY(on ? 1f : 0.97f).setDuration(150).start();
        }
    }

    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        for (TextView t : tabs) {
            t.setEnabled(enabled);
            t.setAlpha(enabled ? 1f : 0.4f);
        }
    }
}
