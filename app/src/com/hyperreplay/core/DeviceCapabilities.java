package com.hyperreplay.core;

import android.content.Context;
import android.graphics.Point;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.WindowManager;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** Probes the device once: display, SoC family, and every hardware video encoder. */
public final class DeviceCapabilities {
    public final int displayW;
    public final int displayH;
    public final int densityDpi;
    public final float maxRefresh;
    public final float currentRefresh;
    public final boolean xiaomi;
    public final boolean hyperOs;
    public final String hyperOsVersion;
    public final String socVendor;
    public final String socModel;
    public final String hardware;
    public final EncoderInfo avc;
    public final EncoderInfo hevc;
    public final EncoderInfo av1;

    public static final class EncoderInfo {
        public final String mime;
        public final String codecName;
        public final boolean hardware;
        public final int maxW;
        public final int maxH;
        public final float maxFps;
        public final int minBitrate;
        public final int maxBitrate;
        public final boolean cbr;
        public final boolean vbr;
        public final int widthAlign;
        public final int heightAlign;

        EncoderInfo(String mime, String codecName, boolean hardware, int maxW, int maxH, float maxFps,
                    int minBitrate, int maxBitrate, boolean cbr, boolean vbr, int wa, int ha) {
            this.mime = mime;
            this.codecName = codecName;
            this.hardware = hardware;
            this.maxW = maxW;
            this.maxH = maxH;
            this.maxFps = maxFps;
            this.minBitrate = minBitrate;
            this.maxBitrate = maxBitrate;
            this.cbr = cbr;
            this.vbr = vbr;
            this.widthAlign = Math.max(2, wa);
            this.heightAlign = Math.max(2, ha);
        }

        public boolean supports(int w, int h) {
            return w <= maxW && h <= maxH;
        }

        public String label() {
            return codecName + (hardware ? " · 硬件" : " · 软件");
        }
    }

    private DeviceCapabilities(Context c) {
        WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        Display d = wm.getDefaultDisplay();
        Point p = new Point();
        d.getRealSize(p);
        displayW = p.x;
        displayH = p.y;
        DisplayMetrics dm = c.getResources().getDisplayMetrics();
        densityDpi = dm.densityDpi;
        float max = d.getRefreshRate();
        try {
            for (Display.Mode m : d.getSupportedModes()) {
                if (m.getRefreshRate() > max) max = m.getRefreshRate();
            }
        } catch (Throwable ignored) {
        }
        maxRefresh = max;
        currentRefresh = d.getRefreshRate();
        xiaomi = isXiaomi();
        String os = prop("ro.mi.os.version.name");
        if (os == null) os = prop("ro.miui.ui.version.name");
        hyperOsVersion = os == null ? "" : os;
        hyperOs = xiaomi && (hyperOsVersion.toUpperCase().startsWith("OS")
                || Build.VERSION.SDK_INT >= 34 && xiaomi);
        socVendor = safe(() -> Build.SOC_MANUFACTURER);
        socModel = safe(() -> Build.SOC_MODEL);
        hardware = Build.HARDWARE == null ? "" : Build.HARDWARE;
        avc = best("video/avc");
        hevc = best("video/hevc");
        av1 = best("video/av01");
    }

    private static DeviceCapabilities cached;

    public static synchronized DeviceCapabilities get(Context c) {
        if (cached == null) cached = new DeviceCapabilities(c.getApplicationContext());
        return cached;
    }

    public EncoderInfo best(String mime) {
        try {
            MediaCodecList list = new MediaCodecList(MediaCodecList.REGULAR_CODECS);
            EncoderInfo best = null;
            for (MediaCodecInfo info : list.getCodecInfos()) {
                if (!info.isEncoder()) continue;
                boolean supports = false;
                for (String t : info.getSupportedTypes()) {
                    if (t.equalsIgnoreCase(mime)) {
                        supports = true;
                        break;
                    }
                }
                if (!supports) continue;
                MediaCodecInfo.CodecCapabilities caps;
                try {
                    caps = info.getCapabilitiesForType(mime);
                } catch (Throwable t) {
                    continue;
                }
                MediaCodecInfo.VideoCapabilities vc = caps.getVideoCapabilities();
                if (vc == null) continue;
                boolean hw = true;
                try {
                    hw = info.isHardwareAccelerated();
                } catch (Throwable ignored) {
                }
                int maxW = vc.getSupportedWidths().getUpper();
                int maxH = vc.getSupportedHeights().getUpper();
                float maxFps = (float) vc.getSupportedFrameRates().getUpper();
                int minBr = vc.getBitrateRange().getLower();
                int maxBr = vc.getBitrateRange().getUpper();
                boolean cbr = false, vbr = false;
                try {
                    cbr = caps.getEncoderCapabilities().isBitrateModeSupported(
                            MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR);
                    vbr = caps.getEncoderCapabilities().isBitrateModeSupported(
                            MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR);
                } catch (Throwable ignored) {
                }
                EncoderInfo e = new EncoderInfo(mime, info.getName(), hw, maxW, maxH, maxFps,
                        minBr, maxBr, cbr, vbr, vc.getWidthAlignment(), vc.getHeightAlignment());
                if (best == null || score(e) > score(best)) best = e;
            }
            return best;
        } catch (Throwable t) {
            return null;
        }
    }

    private static int score(EncoderInfo e) {
        int s = e.hardware ? 1000000 : 0;
        s += Math.min(4096, e.maxW) + Math.min(4096, e.maxH);
        s += (int) Math.min(240, e.maxFps);
        return s;
    }

    public EncoderInfo forCodec(String codec) {
        if ("h264".equals(codec)) return avc;
        if ("hevc".equals(codec)) return hevc;
        if ("av1".equals(codec)) return av1;
        return hevc != null ? hevc : avc;
    }

    public List<String> supportedCodecs() {
        List<String> out = new ArrayList<>();
        if (avc != null) out.add("H.264");
        if (hevc != null) out.add("H.265");
        if (av1 != null) out.add("AV1");
        return out;
    }

    public boolean supports120() {
        return (hevc != null && hevc.maxFps >= 120f) || (avc != null && avc.maxFps >= 120f);
    }

    public String socLabel() {
        String v = socVendor == null ? "" : socVendor;
        String m = socModel == null ? "" : socModel;
        if (v.toLowerCase().contains("qualcomm") || hardware.toLowerCase().contains("qcom")
                || m.toLowerCase().contains("snapdragon")) return "高通骁龙";
        if (v.toLowerCase().contains("mediatek") || hardware.toLowerCase().contains("mt")
                || m.toLowerCase().contains("dimensity")) return "联发科天玑";
        if (v.isEmpty() && m.isEmpty()) return "Android";
        return (v + " " + m).trim();
    }

    private static boolean isXiaomi() {
        String m = (Build.MANUFACTURER + " " + Build.BRAND).toLowerCase();
        return m.contains("xiaomi") || m.contains("redmi") || m.contains("poco");
    }

    private static String prop(String key) {
        try {
            Class<?> c = Class.forName("android.os.SystemProperties");
            Method get = c.getMethod("get", String.class);
            Object v = get.invoke(null, key);
            return v == null ? null : v.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    private interface Supplier<T> {
        T get();
    }

    private static <T> T safe(Supplier<T> s) {
        try {
            return s.get();
        } catch (Throwable t) {
            return null;
        }
    }
}
