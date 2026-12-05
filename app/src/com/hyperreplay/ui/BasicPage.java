package com.hyperreplay.ui;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.hyperreplay.MainActivity;
import com.hyperreplay.access.TouchAccessibilityService;
import com.hyperreplay.core.Prefs;

import java.util.Arrays;

/** Tab 2: touch overlay, audio routing, storage and background survival. */
public final class BasicPage {
    private final MainActivity host;
    private final Prefs prefs;
    private final ScrollView root;
    private final LinearLayout body;
    private final int[] colors = {0xFFFF6A00, 0xFF34C759, 0xFF32ADE6, 0xFFFF2D55, 0xFFFFFFFF, 0xFFFFCC00};
    private final View[] swatches = new View[6];

    private MiSwitch touchSwitch, notificationSwitch, dynamicSwitch, thermalSwitch;
    private SliderRow sizeSlider, trailSlider, sysGain, micGain;
    private Segmented audioSource, sampleRate, audioBitrate;
    private TextView folderValue;

    public BasicPage(MainActivity host) {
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
        body.addView(Ui.title(host, "基础设置"));
        TextView sub = Ui.textView(host, "触摸可视化、声音来源与文件去向", 14, Ui.sub(host), false);
        sub.setPadding(0, Ui.dp(host, 6), 0, Ui.dp(host, 8));
        body.addView(sub);

        buildTouch();
        buildAudio();
        buildStorage();
        buildBackground();

        TextView tip = Ui.textView(host,
                "更改录制参数会在下一次开始缓存时生效；悬浮球与触摸点在保存的视频中可见。",
                12, Ui.sub(host), false);
        tip.setLineSpacing(Ui.dpf(host, 3), 1f);
        tip.setPadding(Ui.dp(host, 4), Ui.dp(host, 18), Ui.dp(host, 4), 0);
        body.addView(tip);
    }

    private void buildTouch() {
        body.addView(Ui.section(host, "触摸显示"));
        LinearLayout card = Ui.card(host);
        LinearLayout head = Ui.row(host);
        LinearLayout texts = Ui.column(host);
        texts.addView(Ui.textView(host, "显示触摸点与轨迹", 16, Ui.text(host), true));
        TextView sub = Ui.textView(host, "录进视频，便于演示与教学", 12, Ui.sub(host), false);
        sub.setPadding(0, Ui.dp(host, 4), 0, 0);
        texts.addView(sub);
        head.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        touchSwitch = new MiSwitch(host);
        touchSwitch.setChecked(prefs.touch(), false);
        touchSwitch.setOnChangeListener((v, checked) -> {
            prefs.setTouch(checked);
            TouchAccessibilityService s = TouchAccessibilityService.get();
            if (s != null) s.refresh();
            if (checked && !host.hasAccessibility()) host.openAccessibilitySettings();
        });
        head.addView(touchSwitch, new LinearLayout.LayoutParams(Ui.dp(host, 50), Ui.dp(host, 30)));
        card.addView(head);

        card.addView(Ui.divider(host));
        TextView colorLabel = Ui.textView(host, "指示器颜色", 13, Ui.sub(host), true);
        card.addView(colorLabel);
        LinearLayout swatchRow = Ui.row(host);
        swatchRow.setPadding(0, Ui.dp(host, 10), 0, Ui.dp(host, 8));
        for (int i = 0; i < colors.length; i++) {
            final int color = colors[i];
            View v = new View(host);
            v.setBackground(circle(color, false));
            v.setOnClickListener(x -> {
                prefs.setTouchColor(color);
                paintSwatches();
                host.refreshTouchPointer();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(host, 32), Ui.dp(host, 32));
            lp.rightMargin = Ui.dp(host, 12);
            swatchRow.addView(v, lp);
            swatches[i] = v;
        }
        card.addView(swatchRow);
        paintSwatches();

        sizeSlider = new SliderRow(host, "指示器大小");
        sizeSlider.setRange(8, 40, 2);
        sizeSlider.setFormatter(v -> v + " dp");
        sizeSlider.setValue(prefs.touchSize());
        sizeSlider.setOnChanged((v, fromUser) -> {
            prefs.setTouchSize(v);
            host.refreshTouchPointer();
        });
        card.addView(sizeSlider);

        trailSlider = new SliderRow(host, "轨迹停留");
        trailSlider.setRange(100, 1200, 50);
        trailSlider.setFormatter(v -> v + " ms");
        trailSlider.setValue(prefs.touchTrail());
        trailSlider.setOnChanged((v, fromUser) -> {
            prefs.setTouchTrail(v);
            host.refreshTouchPointer();
        });
        card.addView(trailSlider);

        TextView note = Ui.textView(host, "应用内触摸点随手势淡出；桌面/其他应用需开启系统“显示点按操作反馈”", 11, Ui.sub(host), false);
        note.setPadding(0, Ui.dp(host, 6), 0, 0);
        card.addView(note);
        body.addView(card);
    }

    private void paintSwatches() {
        int current = prefs.touchColor();
        for (int i = 0; i < swatches.length; i++) {
            if (swatches[i] != null) swatches[i].setBackground(circle(colors[i], colors[i] == current));
        }
    }

    private GradientDrawable circle(int color, boolean selected) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        if (selected) g.setStroke(Ui.dp(host, 2.5f), Ui.accent(host));
        else g.setStroke(Ui.dp(host, 1), 0x33000000);
        return g;
    }

    private void buildAudio() {
        body.addView(Ui.section(host, "声音"));
        LinearLayout card = Ui.card(host);
        card.addView(Ui.textView(host, "音频来源", 16, Ui.text(host), true));
        TextView sub = Ui.textView(host, "系统内录不会录制通知音；部分应用可能禁止被录制", 12, Ui.sub(host), false);
        sub.setPadding(0, Ui.dp(host, 4), 0, Ui.dp(host, 10));
        card.addView(sub);

        audioSource = new Segmented(host);
        audioSource.setOptions(Arrays.asList("系统内录", "麦克风", "混合"));
        audioSource.select(indexOfAudio(prefs.audioSource()));
        audioSource.setOnSelected(i -> {
            prefs.setAudioSource(i == 0 ? Prefs.AUDIO_SYSTEM : i == 1 ? Prefs.AUDIO_MIC : Prefs.AUDIO_MIX);
            refreshGains();
        });
        card.addView(audioSource);

        card.addView(Ui.divider(host));
        sysGain = new SliderRow(host, "系统音量");
        sysGain.setRange(0, 200, 5);
        sysGain.setFormatter(v -> v + "%");
        sysGain.setValue(prefs.sysGain());
        sysGain.setOnChanged((v, u) -> prefs.setSysGain(v));
        card.addView(sysGain);

        micGain = new SliderRow(host, "麦克风音量");
        micGain.setRange(0, 200, 5);
        micGain.setFormatter(v -> v + "%");
        micGain.setValue(prefs.micGain());
        micGain.setOnChanged((v, u) -> prefs.setMicGain(v));
        card.addView(micGain);

        card.addView(Ui.divider(host));
        TextView sr = Ui.textView(host, "采样率", 14, Ui.text(host), false);
        card.addView(sr);
        sampleRate = new Segmented(host);
        sampleRate.setOptions(Arrays.asList("44.1 kHz", "48 kHz"));
        sampleRate.select(prefs.sampleRate() == 44100 ? 0 : 1);
        sampleRate.setOnSelected(i -> prefs.setSampleRate(i == 0 ? 44100 : 48000));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(host, 8);
        card.addView(sampleRate, slp);

        TextView ab = Ui.textView(host, "音频码率", 14, Ui.text(host), false);
        ab.setPadding(0, Ui.dp(host, 14), 0, 0);
        card.addView(ab);
        audioBitrate = new Segmented(host);
        audioBitrate.setOptions(Arrays.asList("128 kbps", "192 kbps", "256 kbps"));
        int ai = prefs.audioBitrate() == 128000 ? 0 : prefs.audioBitrate() == 256000 ? 2 : 1;
        audioBitrate.select(ai);
        audioBitrate.setOnSelected(i -> prefs.setAudioBitrate(i == 0 ? 128000 : i == 1 ? 192000 : 256000));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = Ui.dp(host, 8);
        card.addView(audioBitrate, alp);
        refreshGains();
        body.addView(card);
    }

    private int indexOfAudio(String s) {
        return Prefs.AUDIO_MIC.equals(s) ? 1 : Prefs.AUDIO_MIX.equals(s) ? 2 : 0;
    }

    private void refreshGains() {
        String src = prefs.audioSource();
        boolean sys = !Prefs.AUDIO_MIC.equals(src);
        boolean mic = !Prefs.AUDIO_SYSTEM.equals(src);
        if (sysGain != null) sysGain.setEnabled(sys);
        if (micGain != null) micGain.setEnabled(mic);
    }

    private void buildStorage() {
        body.addView(Ui.section(host, "文件"));
        LinearLayout card = Ui.card(host);
        LinearLayout row = Ui.row(host);
        IconView icon = new IconView(host);
        icon.setKind(IconView.FOLDER);
        icon.setTint(Ui.accent(host));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(host, 22), Ui.dp(host, 22));
        ilp.rightMargin = Ui.dp(host, 12);
        row.addView(icon, ilp);
        LinearLayout texts = Ui.column(host);
        texts.addView(Ui.textView(host, "保存位置", 15, Ui.text(host), false));
        folderValue = Ui.textView(host, "", 11, Ui.sub(host), false);
        folderValue.setPadding(0, Ui.dp(host, 3), 0, 0);
        texts.addView(folderValue);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView choose = Ui.textView(host, "更改", 12, Ui.accent(host), true);
        choose.setPadding(Ui.dp(host, 10), Ui.dp(host, 6), 0, Ui.dp(host, 6));
        choose.setOnClickListener(v -> host.chooseSaveFolder());
        row.addView(choose);
        card.addView(row);

        card.addView(Ui.divider(host));
        LinearLayout notifRow = Ui.row(host);
        LinearLayout nt = Ui.column(host);
        nt.addView(Ui.textView(host, "常驻通知", 15, Ui.text(host), false));
        TextView ns = Ui.textView(host, "显示已缓存时长与空间占用", 11, Ui.sub(host), false);
        ns.setPadding(0, Ui.dp(host, 3), 0, 0);
        nt.addView(ns);
        notifRow.addView(nt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        notificationSwitch = new MiSwitch(host);
        notificationSwitch.setChecked(prefs.notification(), false);
        notificationSwitch.setOnChangeListener((v, checked) -> {
            prefs.setNotification(checked);
            if (checked) host.requestNotificationPermission();
        });
        notifRow.addView(notificationSwitch, new LinearLayout.LayoutParams(Ui.dp(host, 50), Ui.dp(host, 30)));
        card.addView(notifRow);

        TextView naming = Ui.textView(host,
                "命名规则  HyperReplay_yyyyMMdd_HHmmss  ·  默认相册 Movies/HyperReplay", 11, Ui.sub(host), false);
        naming.setPadding(0, Ui.dp(host, 12), 0, 0);
        card.addView(naming);
        body.addView(card);
    }

    private void buildBackground() {
        body.addView(Ui.section(host, "性能与保活"));
        LinearLayout card = Ui.card(host);
        LinearLayout dyn = toggleRow("动态帧控", "前台高负载时丢弃非关键帧，优先保证游戏流畅", prefs.dynamicFrames(),
                (v, checked) -> prefs.setDynamicFrames(checked));
        dynamicSwitch = (MiSwitch) dyn.getChildAt(dyn.getChildCount() - 1);
        card.addView(dyn);
        card.addView(Ui.divider(host));
        LinearLayout th = toggleRow("温控保护", "温度升高时自动降低码率与帧率", prefs.thermalGuard(),
                (v, checked) -> prefs.setThermalGuard(checked));
        thermalSwitch = (MiSwitch) th.getChildAt(th.getChildCount() - 1);
        card.addView(th);

        card.addView(Ui.divider(host));
        LinearLayout battery = Ui.row(host);
        IconView icon = new IconView(host);
        icon.setKind(IconView.SHIELD);
        icon.setTint(Ui.accent(host));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(host, 22), Ui.dp(host, 22));
        ilp.rightMargin = Ui.dp(host, 12);
        battery.addView(icon, ilp);
        LinearLayout texts = Ui.column(host);
        texts.addView(Ui.textView(host, "后台保活", 15, Ui.text(host), false));
        TextView s = Ui.textView(host, "关闭电池优化，并在 HyperOS 中允许自启动", 11, Ui.sub(host), false);
        s.setPadding(0, Ui.dp(host, 3), 0, 0);
        texts.addView(s);
        battery.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView go = Ui.textView(host, "去设置", 12, Ui.accent(host), true);
        go.setOnClickListener(v -> host.openBatterySettings());
        battery.addView(go);
        card.addView(battery);
        body.addView(card);
    }

    private LinearLayout toggleRow(String title, String sub, boolean checked, MiSwitch.OnChangeListener l) {
        LinearLayout row = Ui.row(host);
        LinearLayout texts = Ui.column(host);
        texts.addView(Ui.textView(host, title, 15, Ui.text(host), false));
        TextView s = Ui.textView(host, sub, 11, Ui.sub(host), false);
        s.setPadding(0, Ui.dp(host, 3), 0, 0);
        texts.addView(s);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        MiSwitch sw = new MiSwitch(host);
        sw.setChecked(checked, false);
        sw.setOnChangeListener(l);
        row.addView(sw, new LinearLayout.LayoutParams(Ui.dp(host, 50), Ui.dp(host, 30)));
        return row;
    }

    public void refresh() {
        touchSwitch.setChecked(prefs.touch(), false);
        sizeSlider.setValue(prefs.touchSize());
        trailSlider.setValue(prefs.touchTrail());
        paintSwatches();
        audioSource.select(indexOfAudio(prefs.audioSource()));
        sysGain.setValue(prefs.sysGain());
        micGain.setValue(prefs.micGain());
        sampleRate.select(prefs.sampleRate() == 44100 ? 0 : 1);
        int ai = prefs.audioBitrate() == 128000 ? 0 : prefs.audioBitrate() == 256000 ? 2 : 1;
        audioBitrate.select(ai);
        refreshGains();
        folderValue.setText(prefs.saveTree().isEmpty()
                ? "相册 / Movies / HyperReplay"
                : "自定义目录（已授权持久访问）");
        notificationSwitch.setChecked(prefs.notification(), false);
        dynamicSwitch.setChecked(prefs.dynamicFrames(), false);
        thermalSwitch.setChecked(prefs.thermalGuard(), false);
    }
}
