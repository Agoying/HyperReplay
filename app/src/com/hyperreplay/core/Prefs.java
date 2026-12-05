package com.hyperreplay.core;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/** Single source of truth for every user-tunable capture parameter. */
public final class Prefs {
    public static final String K_QUALITY = "quality";
    public static final String K_DURATION = "duration_sec";
    public static final String K_RES_MODE = "res_mode";
    public static final String K_CUSTOM_W = "custom_w";
    public static final String K_CUSTOM_H = "custom_h";
    public static final String K_FPS = "fps";
    public static final String K_BITRATE = "bitrate_mbps";
    public static final String K_BITRATE_MODE = "bitrate_mode";
    public static final String K_CODEC = "codec";
    public static final String K_CONTAINER = "container";
    public static final String K_IFRAME = "iframe_sec";
    public static final String K_AUDIO_SOURCE = "audio_source";
    public static final String K_SYS_GAIN = "sys_gain";
    public static final String K_MIC_GAIN = "mic_gain";
    public static final String K_SAMPLE_RATE = "sample_rate";
    public static final String K_AUDIO_BITRATE = "audio_bitrate";
    public static final String K_TOUCH = "touch_enabled";
    public static final String K_TOUCH_COLOR = "touch_color";
    public static final String K_TOUCH_SIZE = "touch_size";
    public static final String K_TOUCH_TRAIL = "touch_trail";
    public static final String K_BALL = "floating_ball";
    public static final String K_VOLUME_KEY = "volume_key";
    public static final String K_NOTIFICATION = "notification";
    public static final String K_SAVE_TREE = "save_tree";
    public static final String K_THERMAL = "thermal_guard";
    public static final String K_DYNAMIC = "dynamic_frames";
    public static final String K_FIRST_RUN = "first_run";

    public static final String AUDIO_SYSTEM = "system";
    public static final String AUDIO_MIC = "mic";
    public static final String AUDIO_MIX = "mix";

    public interface Listener {
        void onPrefsChanged(String key);
    }

    private final SharedPreferences sp;
    private final List<Listener> listeners = new ArrayList<>();
    private final SharedPreferences.OnSharedPreferenceChangeListener internal =
            new SharedPreferences.OnSharedPreferenceChangeListener() {
                @Override
                public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
                    List<Listener> copy;
                    synchronized (listeners) {
                        copy = new ArrayList<>(listeners);
                    }
                    for (Listener l : copy) {
                        l.onPrefsChanged(key);
                    }
                }
            };

    public Prefs(Context context) {
        sp = context.getSharedPreferences("hyperreplay", Context.MODE_PRIVATE);
        ensureDefaults();
        sp.registerOnSharedPreferenceChangeListener(internal);
    }

    private void ensureDefaults() {
        if (!sp.contains(K_QUALITY)) {
            SharedPreferences.Editor e = sp.edit();
            e.putInt(K_QUALITY, QualityPreset.MEDIUM);
            e.putLong(K_DURATION, 30);
            e.putString(K_RES_MODE, "preset");
            e.putInt(K_CUSTOM_W, 1920);
            e.putInt(K_CUSTOM_H, 1080);
            e.putInt(K_FPS, 30);
            e.putInt(K_BITRATE, 12);
            e.putString(K_BITRATE_MODE, "CBR");
            e.putString(K_CODEC, "auto");
            e.putString(K_CONTAINER, "mp4");
            e.putInt(K_IFRAME, 1);
            e.putString(K_AUDIO_SOURCE, AUDIO_SYSTEM);
            e.putInt(K_SYS_GAIN, 100);
            e.putInt(K_MIC_GAIN, 100);
            e.putInt(K_SAMPLE_RATE, 48000);
            e.putInt(K_AUDIO_BITRATE, 192000);
            e.putBoolean(K_TOUCH, true);
            e.putInt(K_TOUCH_COLOR, 0xFFFF6A00);
            e.putInt(K_TOUCH_SIZE, 16);
            e.putInt(K_TOUCH_TRAIL, 450);
            e.putBoolean(K_BALL, false);
            e.putBoolean(K_VOLUME_KEY, false);
            e.putBoolean(K_NOTIFICATION, true);
            e.putString(K_SAVE_TREE, "");
            e.putBoolean(K_THERMAL, true);
            e.putBoolean(K_DYNAMIC, true);
            e.putBoolean(K_FIRST_RUN, true);
            e.apply();
        }
    }

    public void register(Listener l) {
        synchronized (listeners) {
            if (!listeners.contains(l)) listeners.add(l);
        }
    }

    public void unregister(Listener l) {
        synchronized (listeners) {
            listeners.remove(l);
        }
    }

    public SharedPreferences raw() {
        return sp;
    }

    public int quality() { return clamp(sp.getInt(K_QUALITY, QualityPreset.MEDIUM), 0, 3); }
    public void setQuality(int q) { sp.edit().putInt(K_QUALITY, clamp(q, 0, 3)).apply(); }

    public int durationSec() { return clamp((int) sp.getLong(K_DURATION, 30), 10, 600); }
    public void setDurationSec(int s) { sp.edit().putLong(K_DURATION, clamp(s, 10, 600)).apply(); }

    public String resMode() { return sp.getString(K_RES_MODE, "preset"); }
    public void setResMode(String v) { sp.edit().putString(K_RES_MODE, v).apply(); }
    public int customW() { return clamp(sp.getInt(K_CUSTOM_W, 1920), 320, 4096); }
    public int customH() { return clamp(sp.getInt(K_CUSTOM_H, 1080), 240, 4096); }
    public void setCustomSize(int w, int h) {
        sp.edit().putInt(K_CUSTOM_W, clamp(w, 320, 4096)).putInt(K_CUSTOM_H, clamp(h, 240, 4096)).apply();
    }

    public int fps() { return clamp(sp.getInt(K_FPS, 30), 24, 120); }
    public void setFps(int v) { sp.edit().putInt(K_FPS, clamp(v, 24, 120)).apply(); }

    public int bitrateMbps() { return clamp(sp.getInt(K_BITRATE, 12), 1, 200); }
    public void setBitrateMbps(int v) { sp.edit().putInt(K_BITRATE, clamp(v, 1, 200)).apply(); }

    public String bitrateMode() { return sp.getString(K_BITRATE_MODE, "CBR"); }
    public void setBitrateMode(String v) { sp.edit().putString(K_BITRATE_MODE, "VBR".equals(v) ? "VBR" : "CBR").apply(); }

    public String codec() { return sp.getString(K_CODEC, "auto"); }
    public void setCodec(String v) { sp.edit().putString(K_CODEC, v).apply(); }

    public String container() { return "mkv".equals(sp.getString(K_CONTAINER, "mp4")) ? "mkv" : "mp4"; }
    public void setContainer(String v) { sp.edit().putString(K_CONTAINER, "mkv".equals(v) ? "mkv" : "mp4").apply(); }

    public int iframeSec() { return clamp(sp.getInt(K_IFRAME, 1), 1, 10); }
    public void setIframeSec(int v) { sp.edit().putInt(K_IFRAME, clamp(v, 1, 10)).apply(); }

    public String audioSource() {
        String v = sp.getString(K_AUDIO_SOURCE, AUDIO_SYSTEM);
        if (AUDIO_MIC.equals(v) || AUDIO_MIX.equals(v)) return v;
        return AUDIO_SYSTEM;
    }
    public void setAudioSource(String v) { sp.edit().putString(K_AUDIO_SOURCE, v).apply(); }

    public int sysGain() { return clamp(sp.getInt(K_SYS_GAIN, 100), 0, 200); }
    public void setSysGain(int v) { sp.edit().putInt(K_SYS_GAIN, clamp(v, 0, 200)).apply(); }
    public int micGain() { return clamp(sp.getInt(K_MIC_GAIN, 100), 0, 200); }
    public void setMicGain(int v) { sp.edit().putInt(K_MIC_GAIN, clamp(v, 0, 200)).apply(); }

    public int sampleRate() { return sp.getInt(K_SAMPLE_RATE, 48000) == 44100 ? 44100 : 48000; }
    public void setSampleRate(int v) { sp.edit().putInt(K_SAMPLE_RATE, v == 44100 ? 44100 : 48000).apply(); }
    public int audioBitrate() {
        int v = sp.getInt(K_AUDIO_BITRATE, 192000);
        return (v == 128000 || v == 256000) ? v : 192000;
    }
    public void setAudioBitrate(int v) { sp.edit().putInt(K_AUDIO_BITRATE, v).apply(); }

    public boolean touch() { return sp.getBoolean(K_TOUCH, true); }
    public void setTouch(boolean v) { sp.edit().putBoolean(K_TOUCH, v).apply(); }
    public int touchColor() { return sp.getInt(K_TOUCH_COLOR, 0xFFFF6A00); }
    public void setTouchColor(int c) { sp.edit().putInt(K_TOUCH_COLOR, c).apply(); }
    public int touchSize() { return clamp(sp.getInt(K_TOUCH_SIZE, 16), 8, 40); }
    public void setTouchSize(int v) { sp.edit().putInt(K_TOUCH_SIZE, clamp(v, 8, 40)).apply(); }
    public int touchTrail() { return clamp(sp.getInt(K_TOUCH_TRAIL, 450), 100, 1200); }
    public void setTouchTrail(int v) { sp.edit().putInt(K_TOUCH_TRAIL, clamp(v, 100, 1200)).apply(); }

    public boolean ball() { return sp.getBoolean(K_BALL, false); }
    public void setBall(boolean v) { sp.edit().putBoolean(K_BALL, v).apply(); }
    public boolean volumeKey() { return sp.getBoolean(K_VOLUME_KEY, false); }
    public void setVolumeKey(boolean v) { sp.edit().putBoolean(K_VOLUME_KEY, v).apply(); }
    public boolean notification() { return sp.getBoolean(K_NOTIFICATION, true); }
    public void setNotification(boolean v) { sp.edit().putBoolean(K_NOTIFICATION, v).apply(); }

    public String saveTree() { return sp.getString(K_SAVE_TREE, ""); }
    public void setSaveTree(String v) { sp.edit().putString(K_SAVE_TREE, v == null ? "" : v).apply(); }

    public boolean thermalGuard() { return sp.getBoolean(K_THERMAL, true); }
    public void setThermalGuard(boolean v) { sp.edit().putBoolean(K_THERMAL, v).apply(); }
    public boolean dynamicFrames() { return sp.getBoolean(K_DYNAMIC, true); }
    public void setDynamicFrames(boolean v) { sp.edit().putBoolean(K_DYNAMIC, v).apply(); }

    public boolean firstRun() { return sp.getBoolean(K_FIRST_RUN, true); }
    public void setFirstRun(boolean v) { sp.edit().putBoolean(K_FIRST_RUN, v).apply(); }

    public void applyPreset(int q) {
        QualityPreset p = QualityPreset.of(q);
        SharedPreferences.Editor e = sp.edit();
        e.putInt(K_QUALITY, q);
        e.putString(K_RES_MODE, "preset");
        e.putInt(K_FPS, p.fps);
        e.putInt(K_BITRATE, p.bitrateMbps);
        e.putString(K_BITRATE_MODE, "CBR");
        e.putString(K_CODEC, p.codec);
        e.putString(K_CONTAINER, "mp4");
        e.putInt(K_IFRAME, 1);
        e.putString(K_AUDIO_SOURCE, AUDIO_SYSTEM);
        e.putInt(K_SAMPLE_RATE, 48000);
        e.putInt(K_AUDIO_BITRATE, 192000);
        e.apply();
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
