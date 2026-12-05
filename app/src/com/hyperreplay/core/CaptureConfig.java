package com.hyperreplay.core;

import android.content.Context;

import com.hyperreplay.App;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Fully resolved, encoder-valid capture configuration.
 * Every number here has already been clamped to what this device can actually encode.
 */
public final class CaptureConfig {
    public final int quality;
    public final String qualityName;
    public final int width;
    public final int height;
    public final int fps;
    public final int bitrate;
    public final String bitrateMode;
    public final String codecKey;
    public final String mime;
    public final String codecName;
    public final String container;
    public final int iframeSec;
    public final int durationSec;

    public final String audioSource;
    public final int sampleRate;
    public final int audioBitrate;
    public final int sysGain;
    public final int micGain;

    public final int memoryBudgetMb;
    public final long estimatedBytesPerSec;
    public final long cacheBytes;
    public final boolean useDisk;
    public final boolean touch;
    public final boolean thermal;
    public final boolean dynamic;

    public final int displayW;
    public final int displayH;
    public final String socLabel;
    public final boolean hyperOs;
    public final List<String> warnings;

    private CaptureConfig(Builder b) {
        quality = b.quality;
        qualityName = b.qualityName;
        width = b.width;
        height = b.height;
        fps = b.fps;
        bitrate = b.bitrate;
        bitrateMode = b.bitrateMode;
        codecKey = b.codecKey;
        mime = b.mime;
        codecName = b.codecName;
        container = b.container;
        iframeSec = b.iframeSec;
        durationSec = b.durationSec;
        audioSource = b.audioSource;
        sampleRate = b.sampleRate;
        audioBitrate = b.audioBitrate;
        sysGain = b.sysGain;
        micGain = b.micGain;
        memoryBudgetMb = b.memoryBudgetMb;
        estimatedBytesPerSec = b.estimatedBytesPerSec;
        cacheBytes = b.cacheBytes;
        useDisk = b.useDisk;
        touch = b.touch;
        thermal = b.thermal;
        dynamic = b.dynamic;
        displayW = b.displayW;
        displayH = b.displayH;
        socLabel = b.socLabel;
        hyperOs = b.hyperOs;
        warnings = b.warnings;
    }

    public static CaptureConfig from(Context c) {
        Prefs p = App.get().prefs();
        DeviceCapabilities dc = DeviceCapabilities.get(c);
        QualityPreset qp = QualityPreset.of(p.quality());
        Builder b = new Builder();
        b.quality = p.quality();
        b.qualityName = qp.name;
        b.displayW = dc.displayW;
        b.displayH = dc.displayH;
        b.socLabel = dc.socLabel();
        b.hyperOs = dc.hyperOs;
        b.durationSec = p.durationSec();
        b.iframeSec = p.iframeSec();
        b.audioSource = p.audioSource();
        b.sampleRate = p.sampleRate();
        b.audioBitrate = p.audioBitrate();
        b.sysGain = p.sysGain();
        b.micGain = p.micGain();
        b.touch = p.touch();
        b.thermal = p.thermalGuard();
        b.dynamic = p.dynamicFrames();
        b.memoryBudgetMb = qp.memoryMb;

        // ---- codec selection with graceful fallback ----
        String want = p.codec();
        if ("auto".equals(want)) want = qp.codec;
        DeviceCapabilities.EncoderInfo enc = dc.forCodec(want);
        if (enc == null) {
            b.warnings.add("当前设备没有 " + codecLabel(want) + " 硬件编码器，已自动降级");
            want = dc.hevc != null ? "hevc" : "h264";
            enc = dc.forCodec(want);
        }
        if (enc == null) {
            want = "h264";
            enc = dc.avc;
        }
        b.codecKey = want;
        b.mime = mimeOf(want);
        b.codecName = enc == null ? "" : enc.codecName;

        // ---- resolution ----
        int shortEdge;
        String mode = p.resMode();
        if ("custom".equals(mode)) {
            shortEdge = 0;
        } else if ("system".equals(mode)) {
            shortEdge = 0;
        } else if ("720".equals(mode)) {
            shortEdge = 720;
        } else if ("1080".equals(mode)) {
            shortEdge = 1080;
        } else if ("1440".equals(mode) || "2k".equals(mode)) {
            shortEdge = 1440;
        } else if ("2160".equals(mode) || "4k".equals(mode)) {
            shortEdge = 2160;
        } else {
            shortEdge = qp.shortEdge;
        }

        int dw = dc.displayW;
        int dh = dc.displayH;
        int w, h;
        if ("custom".equals(mode)) {
            w = p.customW();
            h = p.customH();
            boolean displayPortrait = dh >= dw;
            boolean customPortrait = h >= w;
            if (displayPortrait != customPortrait) {
                int t = w;
                w = h;
                h = t;
            }
        } else if (shortEdge <= 0) {
            w = dw;
            h = dh;
        } else {
            int currentShort = Math.min(dw, dh);
            if (shortEdge >= currentShort) {
                w = dw;
                h = dh;
            } else {
                float scale = shortEdge / (float) currentShort;
                w = Math.round(dw * scale);
                h = Math.round(dh * scale);
            }
        }

        // Encoder dimension limits.
        if (enc != null) {
            int limitW = Math.min(enc.maxW, 4096);
            int limitH = Math.min(enc.maxH, 4096);
            if (w > limitW || h > limitH) {
                float scale = Math.min(limitW / (float) w, limitH / (float) h);
                w = Math.round(w * scale);
                h = Math.round(h * scale);
                b.warnings.add("分辨率超过编码器上限，已缩放至 " + w + "×" + h);
            }
            int alignW = Math.max(2, enc.widthAlign);
            int alignH = Math.max(2, enc.heightAlign);
            int aw = (w / alignW) * alignW;
            int ah = (h / alignH) * alignH;
            if (aw != w || ah != h) {
                b.warnings.add("编码器要求 " + alignW + "×" + alignH + " 对齐，已取整");
            }
            w = Math.max(alignW * 10, aw);
            h = Math.max(alignH * 10, ah);
        } else {
            w = (w / 16) * 16;
            h = (h / 16) * 16;
        }
        b.width = w;
        b.height = h;

        // ---- fps ----
        int fps = p.fps();
        int capFps = 240;
        if (enc != null) capFps = Math.min(capFps, (int) Math.floor(enc.maxFps));
        capFps = Math.min(capFps, (int) Math.floor(dc.maxRefresh));
        if (fps > capFps) {
            b.warnings.add("当前屏幕/编码器最高支持 " + capFps + "fps，已自动调整");
            fps = capFps >= 60 ? 60 : (capFps >= 30 ? 30 : capFps);
        }
        fps = Math.max(24, fps);
        b.fps = fps;

        // ---- bitrate ----
        long wanted = (long) p.bitrateMbps() * 1_000_000L;
        long lo = enc == null ? 1_000_000L : enc.minBitrate;
        long hi = enc == null ? 200_000_000L : enc.maxBitrate;
        if (wanted < lo) {
            wanted = lo;
            b.warnings.add("码率低于编码器下限，已提升至 " + (lo / 1_000_000) + "Mbps");
        }
        if (wanted > hi) {
            wanted = hi;
            b.warnings.add("码率超过编码器上限，已降至 " + (hi / 1_000_000) + "Mbps");
        }
        b.bitrate = (int) wanted;

        String modeBitrate = p.bitrateMode();
        if ("CBR".equals(modeBitrate) && enc != null && !enc.cbr) {
            modeBitrate = enc.vbr ? "VBR" : "CBR";
            if (enc.vbr) b.warnings.add("该编码器不支持 CBR，已切换为 VBR");
        } else if ("VBR".equals(modeBitrate) && enc != null && !enc.vbr) {
            modeBitrate = enc.cbr ? "CBR" : "VBR";
            if (enc.cbr) b.warnings.add("该编码器不支持 VBR，已切换为 CBR");
        }
        b.bitrateMode = modeBitrate;

        // ---- container ----
        String container = p.container();
        if ("av1".equals(want) && "mp4".equals(container)) {
            container = "mkv";
            b.warnings.add("AV1 与 MP4 兼容性有限，已改用 MKV 封装");
        }
        b.container = container;

        // ---- cache sizing ----
        long overhead = 192 * 1024L;
        b.estimatedBytesPerSec = b.bitrate / 8L + b.audioBitrate / 8L + overhead;
        b.cacheBytes = b.estimatedBytesPerSec * b.durationSec;
        long memBytes = (long) b.memoryBudgetMb * 1024L * 1024L;
        b.useDisk = b.cacheBytes > memBytes;
        if (!b.useDisk) {
            b.memoryBudgetMb = (int) Math.max(24, (b.cacheBytes / (1024L * 1024L)) + 8);
        }

        if (b.useDisk) {
            b.warnings.add("长时缓存已启用磁盘分层，节省约 "
                    + Math.max(0, (b.cacheBytes - memBytes) / (1024L * 1024L)) + "MB 内存");
        }
        return new CaptureConfig(b);
    }

    public static String mimeOf(String codec) {
        if ("h264".equals(codec)) return "video/avc";
        if ("hevc".equals(codec)) return "video/hevc";
        if ("av1".equals(codec)) return "video/av01";
        return "video/avc";
    }

    public static String codecLabel(String codec) {
        if ("h264".equals(codec)) return "H.264";
        if ("hevc".equals(codec)) return "H.265";
        if ("av1".equals(codec)) return "AV1";
        return codec;
    }

    public String codecLabel() {
        return codecLabel(codecKey);
    }

    public String resolutionLabel() {
        return width + " × " + height;
    }

    public String fpsLabel() {
        return fps + " fps";
    }

    public String bitrateLabel() {
        return String.format(Locale.US, "%.1f Mbps", bitrate / 1_000_000f);
    }

    public String audioLabel() {
        String src;
        if (Prefs.AUDIO_MIC.equals(audioSource)) src = "麦克风";
        else if (Prefs.AUDIO_MIX.equals(audioSource)) src = "系统 + 麦克风";
        else src = "系统内录";
        return src + " · " + (sampleRate / 1000) + "kHz · " + (audioBitrate / 1000) + "kbps";
    }

    public String cacheLabel() {
        long mb = cacheBytes / (1024L * 1024L);
        if (mb >= 1024) return String.format(Locale.US, "%.1f GB", mb / 1024f);
        return mb + " MB";
    }

    public String durationLabel() {
        if (durationSec < 60) return durationSec + " 秒";
        int m = durationSec / 60;
        int s = durationSec % 60;
        return s == 0 ? m + " 分钟" : m + " 分 " + s + " 秒";
    }

    public String summary() {
        return resolutionLabel() + " · " + fpsLabel() + " · " + codecLabel() + " · " + bitrateLabel();
    }

    public boolean audioActive() {
        return true;
    }

    public boolean usesMic() {
        return Prefs.AUDIO_MIC.equals(audioSource) || Prefs.AUDIO_MIX.equals(audioSource);
    }

    public boolean usesSystemAudio() {
        return Prefs.AUDIO_SYSTEM.equals(audioSource) || Prefs.AUDIO_MIX.equals(audioSource);
    }

    public static final class Builder {
        int quality;
        String qualityName = "";
        int width, height, fps, bitrate;
        String bitrateMode = "CBR";
        String codecKey = "h264";
        String mime = "video/avc";
        String codecName = "";
        String container = "mp4";
        int iframeSec = 1;
        int durationSec = 30;
        String audioSource = Prefs.AUDIO_SYSTEM;
        int sampleRate = 48000;
        int audioBitrate = 192000;
        int sysGain = 100;
        int micGain = 100;
        int memoryBudgetMb = 96;
        long estimatedBytesPerSec;
        long cacheBytes;
        boolean useDisk;
        boolean touch;
        boolean thermal;
        boolean dynamic;
        int displayW, displayH;
        String socLabel = "";
        boolean hyperOs;
        final List<String> warnings = new ArrayList<>();
    }
}
