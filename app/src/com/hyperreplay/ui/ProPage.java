package com.hyperreplay.ui;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.hyperreplay.MainActivity;
import com.hyperreplay.core.CaptureConfig;
import com.hyperreplay.core.DeviceCapabilities;
import com.hyperreplay.core.Prefs;
import com.hyperreplay.core.QualityPreset;

import java.util.Arrays;
import java.util.Locale;

/** Tab 3: quality tiers and the full encoder parameter matrix. */
public final class ProPage {
    private final MainActivity host;
    private final Prefs prefs;
    private final ScrollView root;
    private final LinearLayout body;
    private final DeviceCapabilities caps;
    private final LinearLayout[] qualityCards = new LinearLayout[4];

    private Segmented resolution, fpsSeg, bitrateMode, codecSeg, containerSeg;
    private SliderRow bitrate, iframe;
    private TextView customValue, encoderInfo, outputInfo, cacheInfo, warningText;
    private int lastResolutionIndex = 0;

    private static final String[] RES_MODES = {"system", "720", "1080", "1440", "2160", "custom"};
    private static final String[] RES_LABELS = {"系统", "720P", "1080P", "2K", "4K", "自定义"};

    public ProPage(MainActivity host) {
        this.host = host;
        this.prefs = host.prefs();
        this.caps = DeviceCapabilities.get(host);
        root = Ui.page(host);
        body = Ui.body(root);
        build();
    }

    public View view() {
        return root;
    }

    private void build() {
        body.addView(Ui.title(host, "专业参数"));
        TextView sub = Ui.textView(host, "画质档位与编码器参数，全部可手动覆盖", 14, Ui.sub(host), false);
        sub.setPadding(0, Ui.dp(host, 6), 0, Ui.dp(host, 8));
        body.addView(sub);

        body.addView(Ui.section(host, "画质档位"));
        LinearLayout row1 = Ui.row(host);
        row1.addView(qualityCard(0), cardLp(0));
        row1.addView(qualityCard(1), cardLp(1));
        body.addView(row1);
        LinearLayout row2 = Ui.row(host);
        row2.addView(qualityCard(2), cardLp(0));
        row2.addView(qualityCard(3), cardLp(1));
        body.addView(row2);
        TextView qNote = Ui.textView(host, "切换档位会重置分辨率、帧率、码率与编码器为该档推荐值", 11, Ui.sub(host), false);
        qNote.setPadding(Ui.dp(host, 4), Ui.dp(host, 8), 0, 0);
        body.addView(qNote);

        buildVideo();
        buildEncoder();
        buildPerformanceBudget();
    }

    private LinearLayout.LayoutParams cardLp(int pos) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = pos == 0 ? Ui.dp(host, 10) : 0;
        lp.bottomMargin = Ui.dp(host, 10);
        return lp;
    }

    private LinearLayout qualityCard(int id) {
        QualityPreset p = QualityPreset.of(id);
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(host, 14), Ui.dp(host, 14), Ui.dp(host, 14), Ui.dp(host, 13));
        card.setClickable(true);
        card.setOnClickListener(v -> {
            prefs.applyPreset(id);
            host.onPrefsChanged();
            refresh();
        });

        TextView name = Ui.textView(host, p.name, 16, Ui.text(host), true);
        card.addView(name);
        TextView tag = Ui.textView(host, p.tagline, 11, Ui.sub(host), false);
        tag.setPadding(0, Ui.dp(host, 2), 0, Ui.dp(host, 9));
        card.addView(tag);
        TextView spec = Ui.textView(host,
                (p.shortEdge == 0 ? "系统" : p.shortEdge + "P") + " · " + p.fps + "fps",
                12, Ui.text(host), false);
        card.addView(spec);
        TextView spec2 = Ui.textView(host, p.bitrateMbps + "Mbps · " + p.codecLabel(), 11, Ui.sub(host), false);
        spec2.setPadding(0, Ui.dp(host, 3), 0, 0);
        card.addView(spec2);
        qualityCards[id] = card;
        return card;
    }

    private void paintQualityCards() {
        int q = prefs.quality();
        for (int i = 0; i < 4; i++) {
            boolean on = i == q;
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(Ui.dp(host, 20));
            g.setColor(on ? blend(Ui.surface(host), Ui.accent(host), 0.13f) : Ui.surface(host));
            g.setStroke(Ui.dp(host, on ? 2 : 1), on ? Ui.accent(host) : Ui.outline(host));
            qualityCards[i].setBackground(g);
        }
    }

    private void buildVideo() {
        body.addView(Ui.section(host, "视频"));
        LinearLayout card = Ui.card(host);
        card.addView(Ui.textView(host, "分辨率", 15, Ui.text(host), true));
        resolution = new Segmented(host);
        resolution.setOptions(Arrays.asList(RES_LABELS));
        resolution.setOnSelected(this::onResolution);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = Ui.dp(host, 9);
        card.addView(resolution, rlp);

        LinearLayout customRow = Ui.row(host);
        customRow.setPadding(0, Ui.dp(host, 10), 0, 0);
        customValue = Ui.textView(host, "", 12, Ui.sub(host), false);
        customRow.addView(customValue, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView edit = Ui.textView(host, "输入宽高", 12, Ui.accent(host), true);
        edit.setPadding(Ui.dp(host, 8), Ui.dp(host, 4), 0, Ui.dp(host, 4));
        edit.setOnClickListener(v -> showCustomDialog());
        customRow.addView(edit);
        card.addView(customRow);

        card.addView(Ui.divider(host));
        card.addView(Ui.textView(host, "帧率", 15, Ui.text(host), true));
        TextView fnote = Ui.textView(host,
                caps.supports120() ? "设备编码器支持 120fps；实际帧率仍受屏幕刷新率限制"
                        : "当前编码器可能不支持 120fps，启动时会自动降到可用档位",
                11, Ui.sub(host), false);
        fnote.setPadding(0, Ui.dp(host, 3), 0, Ui.dp(host, 8));
        card.addView(fnote);
        fpsSeg = new Segmented(host);
        fpsSeg.setOptions(Arrays.asList("30 fps", "60 fps", "120 fps"));
        fpsSeg.setOnSelected(i -> {
            int v = i == 0 ? 30 : i == 1 ? 60 : 120;
            prefs.setFps(v);
            if (v == 120 && !caps.supports120()) host.toast("编码器可能不支持 120fps，将自动调整");
            host.onPrefsChanged();
            refresh();
        });
        card.addView(fpsSeg);

        card.addView(Ui.divider(host));
        bitrate = new SliderRow(host, "视频码率");
        bitrate.setRange(2, 120, 1);
        bitrate.setFormatter(v -> v + " Mbps");
        bitrate.setValue(prefs.bitrateMbps());
        bitrate.setOnChanged((v, fromUser) -> {
            prefs.setBitrateMbps(v);
            if (fromUser) {
                host.onPrefsChanged();
                refreshInfo();
            }
        });
        card.addView(bitrate);

        TextView bm = Ui.textView(host, "码率控制", 14, Ui.text(host), false);
        bm.setPadding(0, Ui.dp(host, 10), 0, 0);
        card.addView(bm);
        bitrateMode = new Segmented(host);
        bitrateMode.setOptions(Arrays.asList("CBR 固定", "VBR 动态"));
        bitrateMode.select("VBR".equals(prefs.bitrateMode()) ? 1 : 0);
        bitrateMode.setOnSelected(i -> {
            prefs.setBitrateMode(i == 1 ? "VBR" : "CBR");
            host.onPrefsChanged();
            refresh();
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = Ui.dp(host, 8);
        card.addView(bitrateMode, blp);

        card.addView(Ui.divider(host));
        iframe = new SliderRow(host, "关键帧间隔");
        iframe.setRange(1, 5, 1);
        iframe.setFormatter(v -> v + " 秒");
        iframe.setValue(prefs.iframeSec());
        iframe.setOnChanged((v, fromUser) -> {
            prefs.setIframeSec(v);
            if (fromUser) host.onPrefsChanged();
        });
        card.addView(iframe);
        body.addView(card);
    }

    private void onResolution(int index) {
        if (index < 0 || index >= RES_MODES.length) return;
        if (index == 5) {
            showCustomDialog();
            return;
        }
        lastResolutionIndex = index;
        prefs.setResMode(RES_MODES[index]);
        host.onPrefsChanged();
        refresh();
    }

    private void buildEncoder() {
        body.addView(Ui.section(host, "编码与封装"));
        LinearLayout card = Ui.card(host);
        card.addView(Ui.textView(host, "视频编码器", 15, Ui.text(host), true));
        codecSeg = new Segmented(host);
        codecSeg.setOptions(Arrays.asList("自动", "H.264", "H.265", "AV1"));
        codecSeg.setOnSelected(i -> {
            if (i == 3 && caps.av1 == null) {
                host.toast("此设备没有可用的 AV1 硬件编码器");
                refresh();
                return;
            }
            prefs.setCodec(i == 0 ? "auto" : i == 1 ? "h264" : i == 2 ? "hevc" : "av1");
            host.onPrefsChanged();
            refresh();
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = Ui.dp(host, 9);
        card.addView(codecSeg, clp);
        encoderInfo = Ui.textView(host, "", 11, Ui.sub(host), false);
        encoderInfo.setPadding(0, Ui.dp(host, 8), 0, 0);
        card.addView(encoderInfo);

        card.addView(Ui.divider(host));
        card.addView(Ui.textView(host, "封装格式", 15, Ui.text(host), true));
        containerSeg = new Segmented(host);
        containerSeg.setOptions(Arrays.asList("MP4", "MKV"));
        containerSeg.select("mkv".equals(prefs.container()) ? 1 : 0);
        containerSeg.setOnSelected(i -> {
            prefs.setContainer(i == 1 ? "mkv" : "mp4");
            host.onPrefsChanged();
            refresh();
        });
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = Ui.dp(host, 9);
        card.addView(containerSeg, plp);
        TextView cnote = Ui.textView(host, "AV1 或设备 MP4 封装异常时会自动改用 MKV，确保文件可播放", 11, Ui.sub(host), false);
        cnote.setPadding(0, Ui.dp(host, 7), 0, 0);
        card.addView(cnote);
        body.addView(card);
    }

    private void buildPerformanceBudget() {
        body.addView(Ui.section(host, "当前输出"));
        LinearLayout card = Ui.card(host);
        outputInfo = Ui.textView(host, "", 14, Ui.text(host), true);
        card.addView(outputInfo);
        cacheInfo = Ui.textView(host, "", 12, Ui.sub(host), false);
        cacheInfo.setPadding(0, Ui.dp(host, 6), 0, 0);
        cacheInfo.setLineSpacing(Ui.dpf(host, 2), 1f);
        card.addView(cacheInfo);
        warningText = Ui.textView(host, "", 11, 0xFFFF9F0A, false);
        warningText.setPadding(0, Ui.dp(host, 8), 0, 0);
        warningText.setLineSpacing(Ui.dpf(host, 2), 1f);
        card.addView(warningText);
        body.addView(card);

        LinearLayout budget = Ui.card(host);
        budget.addView(Ui.textView(host, "后台缓存性能预算", 14, Ui.text(host), true));
        String[][] rows = {
                {"低画质", "CPU ≤ 5%", "内存 ≤ 150MB", "功耗 ≤ 5%"},
                {"中画质", "CPU ≤ 10%", "内存 ≤ 250MB", "功耗 ≤ 8%"},
                {"高画质", "CPU ≤ 18%", "内存 ≤ 400MB", "功耗 ≤ 12%"},
                {"原画", "CPU ≤ 25%", "内存 ≤ 600MB", "功耗 ≤ 18%"}
        };
        for (String[] r : rows) {
            LinearLayout line = Ui.row(host);
            line.setPadding(0, Ui.dp(host, 9), 0, 0);
            TextView a = Ui.textView(host, r[0], 12, Ui.text(host), false);
            line.addView(a, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView b = Ui.textView(host, r[1], 11, Ui.sub(host), false);
            b.setGravity(Gravity.END);
            line.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f));
            TextView c = Ui.textView(host, r[2], 11, Ui.sub(host), false);
            c.setGravity(Gravity.END);
            line.addView(c, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f));
            budget.addView(line);
        }
        TextView foot = Ui.textView(host, "实测受屏幕内容、SoC 与温度影响；压测数据见项目 PERFORMANCE.md", 11, Ui.sub(host), false);
        foot.setPadding(0, Ui.dp(host, 11), 0, 0);
        budget.addView(foot);
        body.addView(budget);
    }

    private void showCustomDialog() {
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(host, 22), Ui.dp(host, 8), Ui.dp(host, 22), 0);
        TextView hint = Ui.textView(host, "宽度 320–4096，高度 240–4096；竖屏/横屏会自动按屏幕方向校正", 12, Ui.sub(host), false);
        box.addView(hint);
        EditText w = numberField(prefs.customW());
        EditText h = numberField(prefs.customH());
        TextView wl = Ui.textView(host, "宽度", 12, Ui.sub(host), false);
        wl.setPadding(0, Ui.dp(host, 12), 0, Ui.dp(host, 2));
        box.addView(wl);
        box.addView(w);
        TextView hl = Ui.textView(host, "高度", 12, Ui.sub(host), false);
        hl.setPadding(0, Ui.dp(host, 10), 0, Ui.dp(host, 2));
        box.addView(hl);
        box.addView(h);

        AlertDialog d = new AlertDialog.Builder(host)
                .setTitle("自定义分辨率")
                .setView(box)
                .setNegativeButton("取消", (x, y) -> restoreResolution())
                .setPositiveButton("应用", null)
                .create();
        d.setOnCancelListener(x -> restoreResolution());
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int ww = parseInt(w.getText().toString(), 0);
            int hh = parseInt(h.getText().toString(), 0);
            if (ww < 320 || ww > 4096 || hh < 240 || hh > 4096) {
                host.toast("请输入 320×240 到 4096×4096 之间的尺寸");
                return;
            }
            prefs.setCustomSize(ww, hh);
            prefs.setResMode("custom");
            d.dismiss();
            host.onPrefsChanged();
            refresh();
        }));
        d.show();
    }

    private void restoreResolution() {
        if (resolution != null && lastResolutionIndex >= 0 && lastResolutionIndex < RES_MODES.length) {
            resolution.select(lastResolutionIndex);
        }
    }

    private EditText numberField(int value) {        EditText e = new EditText(host);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setText(String.valueOf(value));
        e.setTextSize(16);
        e.setSingleLine(true);
        e.setSelectAllOnFocus(true);
        return e;
    }

    private int parseInt(String s, int fallback) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Throwable t) {
            return fallback;
        }
    }

    private void refreshInfo() {
        CaptureConfig cfg = CaptureConfig.from(host);
        outputInfo.setText(cfg.summary());
        String layer = cfg.useDisk ? "内存 + 磁盘分层" : "纯内存循环";
        cacheInfo.setText("缓存 " + cfg.durationLabel() + " · 约 " + cfg.cacheLabel()
                + " · " + layer + "\n音频 " + cfg.audioLabel() + " · " + cfg.container.toUpperCase(Locale.US)
                + " · 关键帧 " + cfg.iframeSec + "s");
        encoderInfo.setText((cfg.codecName.isEmpty() ? "未找到编码器" : cfg.codecName)
                + (cfg.codecName.contains("c2.") || cfg.codecName.contains("OMX.") ? "" : "")
                + "\n" + caps.socLabel() + (caps.hyperOs ? " · HyperOS " + caps.hyperOsVersion : ""));
        if (cfg.warnings.isEmpty()) {
            warningText.setVisibility(View.GONE);
        } else {
            warningText.setVisibility(View.VISIBLE);
            StringBuilder sb = new StringBuilder();
            for (String s : cfg.warnings) sb.append("· ").append(s).append('\n');
            warningText.setText(sb.toString().trim());
        }
    }

    public void refresh() {
        paintQualityCards();
        CaptureConfig cfg = CaptureConfig.from(host);
        String mode = prefs.resMode();
        int ri;
        if ("custom".equals(mode)) ri = 5;
        else if ("system".equals(mode)) ri = 0;
        else if ("720".equals(mode)) ri = 1;
        else if ("1080".equals(mode)) ri = 2;
        else if ("1440".equals(mode) || "2k".equals(mode)) ri = 3;
        else if ("2160".equals(mode) || "4k".equals(mode)) ri = 4;
        else {
            int se = QualityPreset.of(prefs.quality()).shortEdge;
            ri = se == 720 ? 1 : se == 1080 ? 2 : se == 1440 ? 3 : se == 2160 ? 4 : 0;
        }
        lastResolutionIndex = ri;
        resolution.select(ri);
        customValue.setText(prefs.customW() + " × " + prefs.customH()
                + (ri == 5 ? "  ·  使用中" : "  ·  点击右侧编辑"));
        customValue.setTextColor(ri == 5 ? Ui.accent(host) : Ui.sub(host));

        fpsSeg.select(prefs.fps() == 120 ? 2 : prefs.fps() == 60 ? 1 : 0);
        bitrate.setValue(prefs.bitrateMbps());
        bitrateMode.select("VBR".equals(prefs.bitrateMode()) ? 1 : 0);
        iframe.setValue(prefs.iframeSec());
        String c = prefs.codec();
        codecSeg.select("h264".equals(c) ? 1 : "hevc".equals(c) ? 2 : "av1".equals(c) ? 3 : 0);
        containerSeg.select("mkv".equals(prefs.container()) ? 1 : 0);
        refreshInfo();
    }

    private static int blend(int from, int to, float t) {
        float it = 1f - t;
        int a = Math.round(Color.alpha(from) * it + Color.alpha(to) * t);
        int r = Math.round(Color.red(from) * it + Color.red(to) * t);
        int g = Math.round(Color.green(from) * it + Color.green(to) * t);
        int b = Math.round(Color.blue(from) * it + Color.blue(to) * t);
        return Color.argb(a, r, g, b);
    }
}
