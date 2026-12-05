package com.hyperreplay.core;

/** Four quality tiers. All values are defaults; every field can be overridden. */
public final class QualityPreset {
    public static final int LOW = 0;
    public static final int MEDIUM = 1;
    public static final int HIGH = 2;
    public static final int ORIGINAL = 3;

    private static final QualityPreset[] ALL = new QualityPreset[]{
            new QualityPreset(LOW, "低画质", "流畅优先", 720, 30, 6, "h264", 64),
            new QualityPreset(MEDIUM, "中画质", "均衡推荐", 1080, 30, 12, "hevc", 96),
            new QualityPreset(HIGH, "高画质", "清晰细节", 1440, 60, 24, "hevc", 144),
            new QualityPreset(ORIGINAL, "原画", "系统分辨率", 0, 60, 50, "hevc", 192)
    };

    public final int id;
    public final String name;
    public final String tagline;
    public final int shortEdge;
    public final int fps;
    public final int bitrateMbps;
    public final String codec;
    public final int memoryMb;

    private QualityPreset(int id, String name, String tagline, int shortEdge, int fps,
                          int bitrateMbps, String codec, int memoryMb) {
        this.id = id;
        this.name = name;
        this.tagline = tagline;
        this.shortEdge = shortEdge;
        this.fps = fps;
        this.bitrateMbps = bitrateMbps;
        this.codec = codec;
        this.memoryMb = memoryMb;
    }

    public static QualityPreset of(int id) {
        return ALL[Math.max(0, Math.min(3, id))];
    }

    public static QualityPreset[] all() {
        return ALL.clone();
    }

    public String codecLabel() {
        if ("h264".equals(codec)) return "H.264";
        if ("hevc".equals(codec)) return "H.265";
        if ("av1".equals(codec)) return "AV1";
        return codec.toUpperCase();
    }

    public String resolutionLabel() {
        if (shortEdge == 0) return "跟随系统";
        return shortEdge + "P";
    }
}
