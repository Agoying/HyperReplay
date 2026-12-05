package com.hyperreplay.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import com.hyperreplay.MainActivity;
import com.hyperreplay.R;
import com.hyperreplay.core.Prefs;
import com.hyperreplay.core.QualityPreset;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Tab 1: the one-tap instant replay control surface. */
public final class ReplayPage {
    private final MainActivity host;
    private final ScrollView root;
    private final LinearLayout body;
    private final Prefs prefs;

    private TextView heroState, heroTime, heroHint, statCached, statSize, statQuality;
    private ProgressBar progress;
    private TextView saveButton, runButton, durationValue, durationNote;
    private ChipRow durations;
    private MiSwitch ballSwitch, volumeSwitch, notifSwitch;
    private TextView overlayState, accessState, notifState, screenState;
    private LinearLayout hero;

    private static final int[] PRESETS = {15, 30, 60, 180, 300};

    public ReplayPage(MainActivity host) {
        this.host = host;
        this.prefs = host.prefs();
        root = Ui.page(host);
        body = Ui.body(root);
        build();
    }

    public View view() {
        return root;
    }

    private void build() {
        LinearLayout head = Ui.row(host);
        LinearLayout titles = Ui.column(host);
        TextView title = Ui.title(host, "即时回放");
        TextView sub = Ui.textView(host, "留住刚刚发生的精彩，不必提前按下录制", 14,
                Ui.sub(host), false);
        sub.setPadding(0, Ui.dp(host, 6), 0, 0);
        titles.addView(title);
        titles.addView(sub);
        head.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView badge = Ui.textView(host, "SHADOW", 10, Ui.accent(host), true);
        badge.setLetterSpacing(0.14f);
        badge.setPadding(Ui.dp(host, 10), Ui.dp(host, 6), Ui.dp(host, 10), Ui.dp(host, 6));
        badge.setBackground(Ui.rounded(host, Ui.alpha(Ui.accent(host), 0.13f), 10));
        head.addView(badge);
        body.addView(head);

        body.addView(Ui.spacer(host, 18));
        buildHero();
        body.addView(Ui.spacer(host, 16));
        buildDuration();
        body.addView(Ui.spacer(host, 16));
        buildTriggers();
        body.addView(Ui.spacer(host, 16));
        buildStats();
        body.addView(Ui.spacer(host, 16));
        buildPermissions();
        body.addView(Ui.spacer(host, 16));

        TextView tip = Ui.textView(host,
                "即时回放只保留最近一段时间的编码数据，不生成临时视频文件。触发保存后才写入相册。",
                12, Ui.sub(host), false);
        tip.setLineSpacing(Ui.dpf(host, 3), 1f);
        tip.setPadding(Ui.dp(host, 4), 0, Ui.dp(host, 4), 0);
        body.addView(tip);
    }

    private void buildHero() {
        hero = Ui.column(host);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Ui.accent(host), Ui.mix(Ui.accent(host), Color.BLACK, 0.42f)});
        g.setCornerRadius(Ui.dpf(host, 24));
        hero.setBackground(g);
        hero.setPadding(Ui.dp(host, 20), Ui.dp(host, 18), Ui.dp(host, 20), Ui.dp(host, 18));
        hero.setElevation(Ui.dpf(host, 6));

        LinearLayout top = Ui.row(host);
        View dot = new View(host);
        dot.setBackground(Ui.rounded(host, 0xFFFFFFFF, 4));
        top.addView(dot, new LinearLayout.LayoutParams(Ui.dp(host, 7), Ui.dp(host, 7)));
        Ui.margins(dot, 0, 0, Ui.dp(host, 8), 0);
        heroState = Ui.textView(host, "待机中", 13, 0xE6FFFFFF, true);
        top.addView(heroState, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView tag = Ui.textView(host, "循环缓存", 11, 0xCCFFFFFF, true);
        tag.setPadding(Ui.dp(host, 9), Ui.dp(host, 4), Ui.dp(host, 9), Ui.dp(host, 4));
        tag.setBackground(Ui.rounded(host, 0x33FFFFFF, 9));
        top.addView(tag);
        hero.addView(top);

        heroTime = Ui.textView(host, "00:00", 52, 0xFFFFFFFF, true);
        heroTime.setLetterSpacing(-0.03f);
        heroTime.setPadding(0, Ui.dp(host, 13), 0, 0);
        hero.addView(heroTime);
        heroHint = Ui.textView(host, "最近 30 秒将随时可保存", 13, 0xCCFFFFFF, false);
        heroHint.setPadding(0, Ui.dp(host, 2), 0, Ui.dp(host, 12));
        hero.addView(heroHint);

        progress = new ProgressBar(host, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(30);
        progress.setProgress(0);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
        progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x33FFFFFF));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(host, 6));
        hero.addView(progress, plp);

        LinearLayout actions = Ui.row(host);
        actions.setPadding(0, Ui.dp(host, 16), 0, 0);
        saveButton = action("保存回放", true);
        saveButton.setOnClickListener(v -> host.saveNow());
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, Ui.dp(host, 50), 1f);
        slp.rightMargin = Ui.dp(host, 8);
        actions.addView(saveButton, slp);
        runButton = action("开始回放", false);
        runButton.setOnClickListener(v -> {
            if (host.isCapturing()) host.stopCapture();
            else host.startCapture();
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, Ui.dp(host, 50), 1f);
        rlp.leftMargin = Ui.dp(host, 8);
        actions.addView(runButton, rlp);
        hero.addView(actions);
        body.addView(hero);
    }

    private TextView action(String text, boolean primary) {
        TextView t = Ui.textView(host, text, 15, primary ? Ui.accent(host) : 0xFFFFFFFF, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(primary
                ? Ui.ripple(host, Ui.rounded(host, 0xFFFFFFFF, 14), 0x22000000)
                : Ui.ripple(host, Ui.rounded(host, 0x22FFFFFF, 14, 0x66FFFFFF, 1), 0x22FFFFFF));
        t.setClickable(true);
        t.setFocusable(true);
        return t;
    }

    private void buildDuration() {
        LinearLayout card = Ui.card(host);
        LinearLayout head = Ui.row(host);
        TextView title = Ui.textView(host, "回放时长", 16, Ui.text(host), true);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        durationValue = Ui.textView(host, "", 15, Ui.accent(host), true);
        head.addView(durationValue);
        card.addView(head);
        TextView sub = Ui.textView(host, "缓存窗口越长，占用空间越大", 12, Ui.sub(host), false);
        sub.setPadding(0, Ui.dp(host, 5), 0, Ui.dp(host, 12));
        card.addView(sub);

        durations = new ChipRow(host);
        durations.setOptions(Arrays.asList("15 秒", "30 秒", "1 分钟", "3 分钟", "5 分钟", "自定义"));
        durations.setOnSelected(i -> {
            if (i == 5) {
                showCustomDuration();
            } else {
                prefs.setDurationSec(PRESETS[i]);
                host.onPrefsChanged();
                refresh();
            }
        });
        card.addView(durations, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        durationNote = Ui.textView(host, "", 11, Ui.sub(host), false);
        durationNote.setPadding(0, Ui.dp(host, 10), 0, 0);
        card.addView(durationNote);
        body.addView(card);
    }

    private void showCustomDuration() {
        EditText input = new EditText(host);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setHint("10 – 600 秒");
        input.setText(String.valueOf(prefs.durationSec()));
        input.setSelectAllOnFocus(true);
        LinearLayout wrap = new LinearLayout(host);
        wrap.setPadding(Ui.dp(host, 20), Ui.dp(host, 4), Ui.dp(host, 20), 0);
        wrap.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(host)
                .setTitle("自定义回放时长")
                .setMessage("输入 10 到 600 秒")
                .setView(wrap)
                .setNegativeButton("取消", null)
                .setPositiveButton("应用", (d, w) -> {
                    try {
                        int sec = Integer.parseInt(input.getText().toString().trim());
                        prefs.setDurationSec(sec);
                        host.onPrefsChanged();
                        refresh();
                    } catch (Throwable t) {
                        host.toast("请输入有效秒数");
                    }
                }).show();
    }

    private void buildTriggers() {
        LinearLayout card = Ui.card(host);
        TextView title = Ui.textView(host, "快捷触发", 16, Ui.text(host), true);
        card.addView(title);
        TextView sub = Ui.textView(host, "悬浮球与音量键需要额外授权，通知开关即时生效", 12, Ui.sub(host), false);
        sub.setPadding(0, Ui.dp(host, 5), 0, Ui.dp(host, 8));
        card.addView(sub);

        card.addView(triggerRow(IconView.TOUCH, "桌面悬浮球", "贴边自动隐藏，轻点保存，长按进入应用；点边缘把手召回", true));
        card.addView(Ui.divider(host));
        card.addView(triggerRow(IconView.SPEAKER, "音量键双击", "连续按两次音量减，保存最近片段", false));
        card.addView(Ui.divider(host));
        card.addView(triggerRow(IconView.BELL, "常驻通知", "在通知栏显示缓存状态与保存按钮", false));
        body.addView(card);
    }

    private View triggerRow(int iconKind, String title, String sub, boolean ball) {
        LinearLayout row = Ui.row(host);
        IconView icon = new IconView(host);
        icon.setKind(iconKind);
        icon.setTint(Ui.accent(host));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(host, 22), Ui.dp(host, 22));
        ilp.rightMargin = Ui.dp(host, 12);
        row.addView(icon, ilp);
        LinearLayout texts = Ui.column(host);
        texts.addView(Ui.textView(host, title, 15, Ui.text(host), false));
        TextView s = Ui.textView(host, sub, 11, Ui.sub(host), false);
        s.setPadding(0, Ui.dp(host, 2), 0, 0);
        texts.addView(s);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        MiSwitch sw = new MiSwitch(host);
        if (ball) {
            ballSwitch = sw;
            sw.setChecked(prefs.ball(), false);
            sw.setOnChangeListener((v, checked) -> {
                prefs.setBall(checked);
                if (checked && !host.hasOverlayPermission()) host.requestOverlayPermission();
                host.onPrefsChanged();
            });
        } else if (iconKind == IconView.SPEAKER) {
            volumeSwitch = sw;
            sw.setChecked(prefs.volumeKey(), false);
            sw.setOnChangeListener((v, checked) -> {
                prefs.setVolumeKey(checked);
                if (checked && !host.hasAccessibility()) host.openAccessibilitySettings();
                host.onPrefsChanged();
            });
        } else {
            notifSwitch = sw;
            sw.setChecked(prefs.notification(), false);
            sw.setOnChangeListener((v, checked) -> {
                prefs.setNotification(checked);
                if (checked) host.requestNotificationPermission();
                host.onPrefsChanged();
            });
        }
        row.addView(sw, new LinearLayout.LayoutParams(Ui.dp(host, 50), Ui.dp(host, 30)));
        return row;
    }

    private void buildStats() {
        LinearLayout card = Ui.card(host);
        LinearLayout row = Ui.row(host);
        statCached = stat(row, "已缓存", "00:00", IconView.CLOCK);
        statSize = stat(row, "占用空间", "0 MB", IconView.DISK);
        statQuality = stat(row, "画质", "1080P", IconView.MONITOR);
        card.addView(row);
        body.addView(card);
    }

    private TextView stat(LinearLayout row, String label, String value, int iconKind) {
        LinearLayout col = Ui.column(host);
        IconView icon = new IconView(host);
        icon.setKind(iconKind);
        icon.setTint(Ui.accent(host));
        col.addView(icon, new LinearLayout.LayoutParams(Ui.dp(host, 18), Ui.dp(host, 18)));
        TextView v = Ui.textView(host, value, 17, Ui.text(host), true);
        v.setPadding(0, Ui.dp(host, 7), 0, 0);
        col.addView(v);
        TextView l = Ui.textView(host, label, 11, Ui.sub(host), false);
        l.setPadding(0, Ui.dp(host, 3), 0, 0);
        col.addView(l);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return v;
    }

    private void buildPermissions() {
        LinearLayout card = Ui.card(host);
        LinearLayout head = Ui.row(host);
        head.addView(Ui.textView(host, "权限状态", 16, Ui.text(host), true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView rerun = Ui.textView(host, "刷新", 12, Ui.accent(host), true);
        rerun.setOnClickListener(v -> refresh());
        head.addView(rerun);
        card.addView(head);

        screenState = permissionRow(card, IconView.MONITOR, "屏幕录制", "首次开始时授权",
                "开始", v -> {
                    if (host.isCapturing()) host.stopCapture();
                    else host.startCapture();
                });
        overlayState = permissionRow(card, IconView.TOUCH, "悬浮窗", "桌面悬浮球与快捷保存",
                "设置", v -> host.requestOverlayPermission());
        accessState = permissionRow(card, IconView.SPEAKER, "无障碍服务", "全局触摸点与音量键",
                "设置", v -> host.openAccessibilitySettings());
        notifState = permissionRow(card, IconView.BELL, "通知", "常驻缓存状态",
                "设置", v -> host.requestNotificationPermission());
        body.addView(card);
    }

    private TextView permissionRow(LinearLayout card, int iconKind, String title, String sub,
                                   String action, View.OnClickListener click) {
        LinearLayout row = Ui.row(host);
        row.setPadding(0, Ui.dp(host, 12), 0, Ui.dp(host, 2));
        IconView icon = new IconView(host);
        icon.setKind(iconKind);
        icon.setTint(Ui.sub(host));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(host, 20), Ui.dp(host, 20));
        ilp.rightMargin = Ui.dp(host, 12);
        row.addView(icon, ilp);
        LinearLayout texts = Ui.column(host);
        texts.addView(Ui.textView(host, title, 14, Ui.text(host), false));
        TextView s = Ui.textView(host, sub, 11, Ui.sub(host), false);
        s.setPadding(0, Ui.dp(host, 2), 0, 0);
        texts.addView(s);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView st = Ui.textView(host, action, 12, Ui.accent(host), true);
        st.setPadding(Ui.dp(host, 8), Ui.dp(host, 4), 0, Ui.dp(host, 4));
        st.setOnClickListener(click);
        row.addView(st);
        card.addView(row);
        return st;
    }

    public void refresh() {
        boolean running = host.isCapturing();
        int cached = host.cachedSeconds();
        int duration = prefs.durationSec();
        heroState.setText(running ? "正在缓存" : "待机中");
        heroTime.setText(Ui.duration(cached * 1000L));
        heroHint.setText(running
                ? "最近 " + (duration >= 60 ? (duration / 60) + " 分钟" : duration + " 秒") + " 随时可保存"
                : "点击开始，循环缓存最近 " + (duration >= 60 ? (duration / 60) + " 分钟" : duration + " 秒"));
        progress.setMax(Math.max(1, duration));
        progress.setProgress(Math.min(duration, cached));
        runButton.setText(running ? "停止缓存" : "开始回放");
        saveButton.setEnabled(running);
        saveButton.setAlpha(running ? 1f : 0.5f);

        int idx = -1;
        for (int i = 0; i < PRESETS.length; i++) if (PRESETS[i] == duration) idx = i;
        durations.select(idx < 0 ? 5 : idx);
        durationValue.setText(duration >= 60
                ? String.format(Locale.US, "%d 分 %02d 秒", duration / 60, duration % 60)
                : duration + " 秒");
        durationNote.setText("内存优先 · 超过 90 秒自动启用磁盘二级缓存 · 上限 600 秒");

        statCached.setText(Ui.duration(cached * 1000L));
        long bytes = host.cacheBytes();
        statSize.setText(bytes > 0 ? Ui.bytes(bytes) : "0 MB");
        QualityPreset q = QualityPreset.of(prefs.quality());
        statQuality.setText(q.resolutionLabel().equals("跟随系统") ? "原画" : q.resolutionLabel());

        ballSwitch.setChecked(prefs.ball(), false);
        volumeSwitch.setChecked(prefs.volumeKey(), false);
        notifSwitch.setChecked(prefs.notification(), false);

        overlayState.setText(host.hasOverlayPermission() ? "已授权" : "去设置");
        overlayState.setTextColor(host.hasOverlayPermission() ? Ui.sub(host) : Ui.accent(host));
        accessState.setText(host.hasAccessibility() ? "已开启" : "去设置");
        accessState.setTextColor(host.hasAccessibility() ? Ui.sub(host) : Ui.accent(host));
        notifState.setText(host.notificationsEnabled() ? "已开启" : "去设置");
        notifState.setTextColor(host.notificationsEnabled() ? Ui.sub(host) : Ui.accent(host));
        screenState.setText(running ? "缓存中" : "开始");
        screenState.setTextColor(Ui.accent(host));
    }
}
