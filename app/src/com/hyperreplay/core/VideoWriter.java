package com.hyperreplay.core;

import android.media.MediaCodec;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.util.Log;

import java.io.File;
import java.nio.ByteBuffer;

/** Writes a snapshot to MP4 (platform MediaMuxer) or MKV (custom EBML writer). */
public final class VideoWriter {
    private static final String TAG = "HR.Writer";

    public static final class Result {
        public final boolean ok;
        public final String error;
        public final long bytes;
        public final String container;

        Result(boolean ok, String error, long bytes, String container) {
            this.ok = ok;
            this.error = error;
            this.bytes = bytes;
            this.container = container;
        }
    }

    private VideoWriter() {
    }

    public static Result write(File out, CaptureConfig cfg, ReplayBuffer.Snapshot snap,
                               MediaFormat videoFormat, MediaFormat audioFormat, int rotation) {
        if (snap == null || snap.entries.isEmpty()) {
            return new Result(false, "缓冲区为空", 0, cfg.container);
        }
        if ("mkv".equals(cfg.container)) {
            boolean ok = MkvWriter.write(out, cfg, snap, videoFormat, audioFormat);
            if (!ok) return new Result(false, "MKV 写入失败", 0, "mkv");
            return new Result(true, null, out.length(), "mkv");
        }
        return writeMp4(out, cfg, snap, videoFormat, audioFormat, rotation);
    }

    private static Result writeMp4(File out, CaptureConfig cfg, ReplayBuffer.Snapshot snap,
                                   MediaFormat videoFormat, MediaFormat audioFormat, int rotation) {
        MediaMuxer mux = null;
        boolean started = false;
        try {
            boolean hasAudio = false;
            for (ReplayBuffer.Entry e : snap.entries) {
                if (!e.isVideo()) {
                    hasAudio = true;
                    break;
                }
            }
            mux = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            if (rotation == 90 || rotation == 180 || rotation == 270) {
                mux.setOrientationHint(rotation);
            }
            int vTrack = mux.addTrack(videoFormat);
            int aTrack = -1;
            if (hasAudio && audioFormat != null) {
                try {
                    aTrack = mux.addTrack(audioFormat);
                } catch (Throwable t) {
                    Log.w(TAG, "audio track rejected, video only", t);
                    aTrack = -1;
                }
            }
            mux.start();
            started = true;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int written = 0;
            for (ReplayBuffer.Entry e : snap.entries) {
                byte[] data = snap.data(e);
                if (data == null || data.length == 0) continue;
                int track = e.isVideo() ? vTrack : aTrack;
                if (track < 0) continue;
                long pts = Math.max(0, e.ptsUs - snap.startUs);
                info.set(0, data.length, pts, e.flags);
                mux.writeSampleData(track, ByteBuffer.wrap(data), info);
                written++;
            }
            if (written == 0) {
                throw new IllegalStateException("没有可写入的样本");
            }
            mux.stop();
            started = false;
            mux.release();
            mux = null;
            return new Result(true, null, out.length(), "mp4");
        } catch (Throwable t) {
            Log.w(TAG, "MP4 mux failed", t);
            //noinspection ResultOfMethodCallIgnored
            out.delete();
            return new Result(false, "MP4 写入失败: " + t.getMessage(), 0, "mp4");
        } finally {
            if (mux != null) {
                try {
                    if (started) mux.stop();
                } catch (Throwable ignored) {
                }
                try {
                    mux.release();
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
