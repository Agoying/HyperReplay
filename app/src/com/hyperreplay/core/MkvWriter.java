package com.hyperreplay.core;

import android.media.MediaFormat;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Minimal streaming Matroska/EBML writer for H.264 / H.265 / AV1 + AAC.
 * MediaMuxer on Android cannot emit MKV, so this writes the subset players need:
 * EBML header, Segment(unknown size), Info, Tracks, Clusters with SimpleBlocks.
 */
final class MkvWriter {
    private static final int ID_EBML = 0x1A45DFA3;
    private static final int ID_EBML_VERSION = 0x4286;
    private static final int ID_EBML_READ_VERSION = 0x42F7;
    private static final int ID_EBML_MAX_ID_LENGTH = 0x42F2;
    private static final int ID_EBML_MAX_SIZE_LENGTH = 0x42F3;
    private static final int ID_DOC_TYPE = 0x4282;
    private static final int ID_DOC_TYPE_VERSION = 0x4287;
    private static final int ID_DOC_TYPE_READ_VERSION = 0x4285;
    private static final int ID_SEGMENT = 0x18538067;
    private static final int ID_INFO = 0x1549A966;
    private static final int ID_TIMECODE_SCALE = 0x2AD7B1;
    private static final int ID_MUXING_APP = 0x4D80;
    private static final int ID_WRITING_APP = 0x5741;
    private static final int ID_DURATION = 0x4489;
    private static final int ID_TRACKS = 0x1654AE6B;
    private static final int ID_TRACK_ENTRY = 0xAE;
    private static final int ID_TRACK_NUMBER = 0xD7;
    private static final int ID_TRACK_UID = 0x73C5;
    private static final int ID_TRACK_TYPE = 0x83;
    private static final int ID_CODEC_ID = 0x86;
    private static final int ID_CODEC_PRIVATE = 0x63A2;
    private static final int ID_DEFAULT_DURATION = 0x23E383;
    private static final int ID_VIDEO = 0xE0;
    private static final int ID_PIXEL_WIDTH = 0xB0;
    private static final int ID_PIXEL_HEIGHT = 0xBA;
    private static final int ID_AUDIO = 0xE1;
    private static final int ID_SAMPLING_FREQUENCY = 0xB5;
    private static final int ID_CHANNELS = 0x9F;
    private static final int ID_BIT_DEPTH = 0x6264;
    private static final int ID_CLUSTER = 0x1F43B675;
    private static final int ID_TIMECODE = 0xE7;
    private static final int ID_SIMPLE_BLOCK = 0xA3;

    private MkvWriter() {
    }

    static boolean write(File out, CaptureConfig cfg, ReplayBuffer.Snapshot snap,
                         MediaFormat videoFormat, MediaFormat audioFormat) {
        OutputStream os = null;
        try {
            os = new BufferedOutputStream(new FileOutputStream(out), 256 * 1024);
            writeEbmlHeader(os);
            masterUnknown(os, ID_SEGMENT);
            writeInfo(os, snap.durationUs() / 1000L);
            byte[] videoPrivate = codecPrivate(cfg.codecKey, videoFormat);
            byte[] audioPrivate = audioPrivate(audioFormat, cfg);
            writeTracks(os, cfg, videoFormat, audioFormat, videoPrivate, audioPrivate);

            ByteArrayOutputStream cluster = new ByteArrayOutputStream();
            long clusterTimeMs = -1;
            long clusterBytes = 0;
            int blocks = 0;
            for (ReplayBuffer.Entry e : snap.entries) {
                byte[] data = snap.data(e);
                if (data == null || data.length == 0) continue;
                long ptsMs = Math.max(0, e.ptsUs - snap.startUs) / 1000L;
                if (clusterTimeMs < 0) clusterTimeMs = ptsMs;
                long rel = ptsMs - clusterTimeMs;
                boolean needNew = blocks > 0 && (rel > 30000 || rel < -30000
                        || ptsMs - clusterTimeMs > 4000 || clusterBytes > 6 * 1024 * 1024);
                if (needNew) {
                    flushCluster(os, cluster, clusterTimeMs);
                    cluster.reset();
                    clusterTimeMs = ptsMs;
                    rel = 0;
                    clusterBytes = 0;
                    blocks = 0;
                }
                byte[] payload = e.isVideo() ? lengthPrefixed(cfg.codecKey, data) : data;
                if (payload == null) continue;
                byte[] block = simpleBlock(e.isVideo() ? 1 : 2, (int) rel,
                        e.isVideo() && e.isKeyFrame(), payload);
                element(cluster, ID_SIMPLE_BLOCK, block);
                clusterBytes += block.length + 6;
                blocks++;
            }
            if (blocks > 0) flushCluster(os, cluster, clusterTimeMs);
            os.flush();
            return true;
        } catch (Throwable t) {
            //noinspection ResultOfMethodCallIgnored
            out.delete();
            return false;
        } finally {
            if (os != null) {
                try {
                    os.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static void writeEbmlHeader(OutputStream os) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        element(b, ID_EBML_VERSION, uint(1));
        element(b, ID_EBML_READ_VERSION, uint(1));
        element(b, ID_EBML_MAX_ID_LENGTH, uint(4));
        element(b, ID_EBML_MAX_SIZE_LENGTH, uint(8));
        element(b, ID_DOC_TYPE, str("matroska"));
        element(b, ID_DOC_TYPE_VERSION, uint(4));
        element(b, ID_DOC_TYPE_READ_VERSION, uint(2));
        element(os, ID_EBML, b.toByteArray());
    }

    private static void writeInfo(OutputStream os, long durationMs) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        element(b, ID_TIMECODE_SCALE, uint(1_000_000));
        element(b, ID_MUXING_APP, str("HyperReplay"));
        element(b, ID_WRITING_APP, str("HyperReplay 1.0"));
        if (durationMs > 0) element(b, ID_DURATION, flt(durationMs));
        element(os, ID_INFO, b.toByteArray());
    }

    private static void writeTracks(OutputStream os, CaptureConfig cfg, MediaFormat video,
                                    MediaFormat audio, byte[] videoPrivate, byte[] audioPrivate)
            throws IOException {
        ByteArrayOutputStream tracks = new ByteArrayOutputStream();

        ByteArrayOutputStream v = new ByteArrayOutputStream();
        element(v, ID_TRACK_NUMBER, uint(1));
        element(v, ID_TRACK_UID, uint(1));
        element(v, ID_TRACK_TYPE, uint(1));
        element(v, ID_CODEC_ID, str(codecId(cfg.codecKey)));
        if (videoPrivate != null && videoPrivate.length > 0) {
            element(v, ID_CODEC_PRIVATE, videoPrivate);
        }
        element(v, ID_DEFAULT_DURATION, uint(1_000_000_000L / Math.max(1, cfg.fps)));
        ByteArrayOutputStream vi = new ByteArrayOutputStream();
        element(vi, ID_PIXEL_WIDTH, uint(cfg.width));
        element(vi, ID_PIXEL_HEIGHT, uint(cfg.height));
        element(v, ID_VIDEO, vi.toByteArray());
        element(tracks, ID_TRACK_ENTRY, v.toByteArray());

        if (audio != null) {
            ByteArrayOutputStream a = new ByteArrayOutputStream();
            element(a, ID_TRACK_NUMBER, uint(2));
            element(a, ID_TRACK_UID, uint(2));
            element(a, ID_TRACK_TYPE, uint(2));
            element(a, ID_CODEC_ID, str("A_AAC"));
            if (audioPrivate != null && audioPrivate.length > 0) {
                element(a, ID_CODEC_PRIVATE, audioPrivate);
            }
            ByteArrayOutputStream au = new ByteArrayOutputStream();
            int rate = cfg.sampleRate;
            try {
                if (audio.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    rate = audio.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                }
            } catch (Throwable ignored) {
            }
            int channels = 2;
            try {
                if (audio.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    channels = audio.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                }
            } catch (Throwable ignored) {
            }
            element(au, ID_SAMPLING_FREQUENCY, flt(rate));
            element(au, ID_CHANNELS, uint(channels));
            element(au, ID_BIT_DEPTH, uint(16));
            element(a, ID_AUDIO, au.toByteArray());
            element(tracks, ID_TRACK_ENTRY, a.toByteArray());
        }
        element(os, ID_TRACKS, tracks.toByteArray());
    }

    private static String codecId(String codec) {
        if ("h264".equals(codec)) return "V_MPEG4/ISO/AVC";
        if ("hevc".equals(codec)) return "V_MPEGH/ISO/HEVC";
        if ("av1".equals(codec)) return "V_AV1";
        return "V_MPEG4/ISO/AVC";
    }

    private static void flushCluster(OutputStream os, ByteArrayOutputStream cluster, long timeMs)
            throws IOException {
        if (cluster.size() == 0) return;
        ByteArrayOutputStream payload = new ByteArrayOutputStream(cluster.size() + 16);
        element(payload, ID_TIMECODE, uint(timeMs));
        payload.write(cluster.toByteArray());
        element(os, ID_CLUSTER, payload.toByteArray());
    }

    private static byte[] simpleBlock(int track, int relMs, boolean key, byte[] data) {
        byte[] out = new byte[4 + data.length];
        out[0] = (byte) (0x80 | track);
        out[1] = (byte) ((relMs >> 8) & 0xFF);
        out[2] = (byte) (relMs & 0xFF);
        out[3] = (byte) (key ? 0x80 : 0x00);
        System.arraycopy(data, 0, out, 4, data.length);
        return out;
    }

    // ---------------- codec private ----------------

    private static byte[] codecPrivate(String codec, MediaFormat fmt) {
        byte[] csd = csd(fmt);
        if ("h264".equals(codec)) return avcC(csd);
        if ("hevc".equals(codec)) return hvcC(csd);
        if ("av1".equals(codec)) return csd;
        return csd;
    }

    private static byte[] csd(MediaFormat fmt) {
        if (fmt == null) return null;
        try {
            ByteBuffer b = fmt.getByteBuffer("csd-0");
            if (b == null) return null;
            b = b.duplicate();
            byte[] out = new byte[b.remaining()];
            b.get(out);
            return out;
        } catch (Throwable t) {
            return null;
        }
    }

    private static byte[] audioPrivate(MediaFormat fmt, CaptureConfig cfg) {
        byte[] csd = csd(fmt);
        if (csd != null && csd.length >= 2) return csd;
        int freqIndex;
        if (cfg.sampleRate == 44100) freqIndex = 4;
        else if (cfg.sampleRate == 48000) freqIndex = 3;
        else freqIndex = 3;
        int v = (2 << 11) | (freqIndex << 7) | (2 << 3);
        return new byte[]{(byte) (v >> 8), (byte) v};
    }

    private static byte[] avcC(byte[] csd) {
        if (csd == null || csd.length < 4) return null;
        if (csd[0] == 1 && csd.length > 8) return csd;
        List<byte[]> nals = splitAnnexB(csd);
        byte[] sps = null, pps = null;
        for (byte[] n : nals) {
            int type = n[0] & 0x1F;
            if (type == 7 && sps == null) sps = n;
            if (type == 8 && pps == null) pps = n;
        }
        if (sps == null || pps == null || sps.length < 4) return null;
        int size = 11 + sps.length + pps.length;
        byte[] out = new byte[size];
        int p = 0;
        out[p++] = 1;
        out[p++] = sps[1];
        out[p++] = sps[2];
        out[p++] = sps[3];
        out[p++] = (byte) 0xFF;
        out[p++] = (byte) 0xE1;
        out[p++] = (byte) (sps.length >> 8);
        out[p++] = (byte) sps.length;
        System.arraycopy(sps, 0, out, p, sps.length);
        p += sps.length;
        out[p++] = 1;
        out[p++] = (byte) (pps.length >> 8);
        out[p++] = (byte) pps.length;
        System.arraycopy(pps, 0, out, p, pps.length);
        return out;
    }

    private static byte[] hvcC(byte[] csd) {
        if (csd == null || csd.length < 8) return null;
        if (csd[0] == 1 && csd.length > 23) return csd;
        List<byte[]> nals = splitAnnexB(csd);
        byte[] vps = null, sps = null, pps = null;
        for (byte[] n : nals) {
            if (n.length < 2) continue;
            int type = (n[0] >> 1) & 0x3F;
            if (type == 32 && vps == null) vps = n;
            if (type == 33 && sps == null) sps = n;
            if (type == 34 && pps == null) pps = n;
        }
        if (vps == null || sps == null || pps == null || sps.length < 15) return null;

        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(1);
        b.write(sps[3]);
        b.write(sps, 4, 4);
        b.write(sps, 8, 6);
        b.write(sps[14]);
        b.write(0xF0);
        b.write(0x00);
        b.write(0xFC);
        b.write(0xFC);
        b.write(0xF8);
        b.write(0xF8);
        b.write(0x00);
        b.write(0x00);
        b.write(0x0F);
        b.write(3);
        writeArray(b, 0xA0, vps);
        writeArray(b, 0xA1, sps);
        writeArray(b, 0xA2, pps);
        return b.toByteArray();
    }

    private static void writeArray(ByteArrayOutputStream b, int type, byte[] nal) {
        b.write(type);
        b.write((nal.length >> 8) & 0xFF);
        b.write(nal.length & 0xFF);
        b.write(nal, 0, nal.length);
    }

    // ---------------- sample format ----------------

    private static byte[] lengthPrefixed(String codec, byte[] data) {
        if ("av1".equals(codec)) return data;
        boolean annexB = data.length >= 3 && data[0] == 0 && data[1] == 0
                && (data[2] == 1 || (data.length >= 4 && data[2] == 0 && data[3] == 1));
        if (!annexB && data.length >= 4) {
            int len = ((data[0] & 0xFF) << 24) | ((data[1] & 0xFF) << 16)
                    | ((data[2] & 0xFF) << 8) | (data[3] & 0xFF);
            if (len > 0 && len <= data.length - 4) {
                // Already length-prefixed; verify at least the first NAL fits.
                return data;
            }
        }
        List<byte[]> nals = splitAnnexB(data);
        if (nals.isEmpty()) return null;
        int total = 0;
        for (byte[] n : nals) total += 4 + n.length;
        byte[] out = new byte[total];
        int p = 0;
        for (byte[] n : nals) {
            out[p++] = (byte) (n.length >> 24);
            out[p++] = (byte) (n.length >> 16);
            out[p++] = (byte) (n.length >> 8);
            out[p++] = (byte) n.length;
            System.arraycopy(n, 0, out, p, n.length);
            p += n.length;
        }
        return out;
    }

    private static List<byte[]> splitAnnexB(byte[] data) {
        List<byte[]> out = new ArrayList<>();
        int i = 0;
        int start = -1;
        while (i + 2 < data.length) {
            int sc = -1;
            if (data[i] == 0 && data[i + 1] == 0 && data[i + 2] == 1) sc = 3;
            else if (i + 3 < data.length && data[i] == 0 && data[i + 1] == 0
                    && data[i + 2] == 0 && data[i + 3] == 1) sc = 4;
            if (sc > 0) {
                if (start >= 0 && i > start) {
                    int end = i;
                    while (end > start && data[end - 1] == 0) end--;
                    if (end > start) {
                        byte[] n = new byte[end - start];
                        System.arraycopy(data, start, n, 0, n.length);
                        out.add(n);
                    }
                }
                i += sc;
                start = i;
            } else {
                i++;
            }
        }
        if (start >= 0 && start < data.length) {
            int end = data.length;
            while (end > start && data[end - 1] == 0) end--;
            if (end > start) {
                byte[] n = new byte[end - start];
                System.arraycopy(data, start, n, 0, n.length);
                out.add(n);
            }
        }
        return out;
    }

    // ---------------- EBML primitives ----------------

    private static void masterUnknown(OutputStream os, int id) throws IOException {
        writeId(os, id);
        // 8-byte unknown size: 0x01FFFFFFFFFFFFFF
        os.write(new byte[]{0x01, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF,
                (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF});
    }

    private static void element(OutputStream os, int id, byte[] payload) throws IOException {
        writeId(os, id);
        writeSize(os, payload.length);
        os.write(payload);
    }

    private static void writeId(OutputStream os, int id) throws IOException {
        int len = 1;
        if (id > 0xFFFFFF) len = 4;
        else if (id > 0xFFFF) len = 3;
        else if (id > 0xFF) len = 2;
        for (int i = len - 1; i >= 0; i--) {
            os.write((id >> (8 * i)) & 0xFF);
        }
    }

    private static void writeSize(OutputStream os, long v) throws IOException {
        int len = 1;
        while (len < 8 && v >= ((1L << (7 * len)) - 1)) len++;
        long val = v | (1L << (7 * len));
        for (int i = len - 1; i >= 0; i--) {
            os.write((int) ((val >> (8 * i)) & 0xFF));
        }
    }

    private static byte[] uint(long v) {
        int len = 1;
        while (len < 8 && (v >> (8 * len)) != 0) len++;
        byte[] out = new byte[len];
        for (int i = 0; i < len; i++) out[i] = (byte) (v >> (8 * (len - 1 - i)));
        return out;
    }

    private static byte[] flt(double v) {
        int bits = Float.floatToIntBits((float) v);
        return new byte[]{(byte) (bits >> 24), (byte) (bits >> 16),
                (byte) (bits >> 8), (byte) bits};
    }

    private static byte[] str(String s) {
        return s.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }
}
