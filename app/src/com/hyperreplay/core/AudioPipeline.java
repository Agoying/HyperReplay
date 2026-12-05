package com.hyperreplay.core;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaRecorder;
import android.media.projection.MediaProjection;
import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * System playback capture + microphone, mixed in software with independent gains,
 * encoded once to AAC-LC. Two short reader threads feed a lock-free-ish ring; one
 * mixer/encoder thread drains it in 1024-frame blocks.
 */
public final class AudioPipeline {
    private static final String TAG = "HR.Audio";
    private static final int FRAMES = 1024;

    public interface Listener {
        void onAudioFormat(MediaFormat format);
        void onAudioError(String message);
    }

    private final Context context;
    private final CaptureConfig cfg;
    private final MediaProjection projection;
    private final ReplayBuffer buffer;
    private final Listener listener;

    private Source system;
    private Source mic;
    private MediaCodec encoder;
    private MediaFormat outputFormat;
    private Thread mixerThread;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile long baseUs;
    private volatile String lastError;

    public AudioPipeline(Context context, CaptureConfig cfg, MediaProjection projection,
                         ReplayBuffer buffer, Listener listener) {
        this.context = context.getApplicationContext();
        this.cfg = cfg;
        this.projection = projection;
        this.buffer = buffer;
        this.listener = listener;
    }

    public boolean start() {
        if (running.get()) return true;
        if (!openEncoder()) {
            lastError = "AAC 编码器初始化失败";
            listener.onAudioError(lastError);
            return false;
        }
        boolean wantSystem = cfg.usesSystemAudio();
        boolean wantMic = cfg.usesMic();
        if (wantSystem) {
            system = openSystem();
            if (system == null) {
                lastError = "系统内录不可用（应用可能禁止捕获）";
                listener.onAudioError(lastError);
            }
        }
        if (wantMic) {
            mic = openMic();
            if (mic == null) {
                lastError = "麦克风不可用，请检查权限";
                listener.onAudioError(lastError);
            }
        }
        if (system == null && mic == null) {
            stopInternal();
            return false;
        }
        running.set(true);
        if (system != null) system.start();
        if (mic != null) mic.start();
        mixerThread = new Thread(this::mixLoop, "HR-AudioMix");
        mixerThread.setPriority(Thread.NORM_PRIORITY - 1);
        mixerThread.start();
        return true;
    }

    private boolean openEncoder() {
        try {
            MediaFormat f = MediaFormat.createAudioFormat("audio/mp4a-latm", cfg.sampleRate, 2);
            f.setInteger(MediaFormat.KEY_AAC_PROFILE,
                    MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            f.setInteger(MediaFormat.KEY_BIT_RATE, cfg.audioBitrate);
            f.setInteger(MediaFormat.KEY_CHANNEL_COUNT, 2);
            f.setInteger(MediaFormat.KEY_SAMPLE_RATE, cfg.sampleRate);
            f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, FRAMES * 4 * 4);
            encoder = MediaCodec.createEncoderByType("audio/mp4a-latm");
            encoder.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "encoder init failed", t);
            encoder = null;
            return false;
        }
    }

    private Source openSystem() {
        try {
            AudioPlaybackCaptureConfiguration.Builder b =
                    new AudioPlaybackCaptureConfiguration.Builder(projection);
            b.addMatchingUsage(android.media.AudioAttributes.USAGE_MEDIA);
            b.addMatchingUsage(android.media.AudioAttributes.USAGE_GAME);
            b.addMatchingUsage(android.media.AudioAttributes.USAGE_UNKNOWN);
            AudioFormat fmt = pcmFormat();
            int min = AudioRecord.getMinBufferSize(cfg.sampleRate,
                    AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT);
            AudioRecord rec = new AudioRecord.Builder()
                    .setAudioFormat(fmt)
                    .setBufferSizeInBytes(Math.max(min * 4, cfg.sampleRate * 2))
                    .setAudioPlaybackCaptureConfig(b.build())
                    .build();
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                rec.release();
                return null;
            }
            return new Source("sys", rec);
        } catch (Throwable t) {
            Log.w(TAG, "system capture failed", t);
            return null;
        }
    }

    private Source openMic() {
        try {
            AudioFormat fmt = pcmFormat();
            int min = AudioRecord.getMinBufferSize(cfg.sampleRate,
                    AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT);
            AudioRecord rec = new AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.MIC)
                    .setAudioFormat(fmt)
                    .setBufferSizeInBytes(Math.max(min * 4, cfg.sampleRate * 2))
                    .build();
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                rec.release();
                return null;
            }
            return new Source("mic", rec);
        } catch (Throwable t) {
            Log.w(TAG, "mic capture failed", t);
            return null;
        }
    }

    private AudioFormat pcmFormat() {
        return new AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(cfg.sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                .build();
    }

    private void mixLoop() {
        short[] sysBuf = new short[FRAMES * 2];
        short[] micBuf = new short[FRAMES * 2];
        short[] mix = new short[FRAMES * 2];
        int sysGain = cfg.sysGain;
        int micGain = cfg.micGain;
        long framesFed = 0;
        while (running.get()) {
            int haveSys = system == null ? 0 : system.ring.available();
            int haveMic = mic == null ? 0 : mic.ring.available();
            boolean systemReady = system == null || haveSys >= FRAMES;
            boolean micReady = mic == null || haveMic >= FRAMES;
            if (!systemReady || !micReady) {
                try {
                    Thread.sleep(3);
                } catch (InterruptedException e) {
                    break;
                }
                continue;
            }
            int nSys = system == null ? 0 : system.ring.read(sysBuf, FRAMES);
            int nMic = mic == null ? 0 : mic.ring.read(micBuf, FRAMES);
            for (int i = 0; i < FRAMES * 2; i++) {
                int s = 0;
                if (system != null && i < nSys) s += sysBuf[i] * sysGain / 100;
                if (mic != null && i < nMic) s += micBuf[i] * micGain / 100;
                if (s > 32767) s = 32767;
                if (s < -32768) s = -32768;
                mix[i] = (short) s;
            }
            if (baseUs == 0) baseUs = System.nanoTime() / 1000L;
            long pts = baseUs + framesFed * 1_000_000L / cfg.sampleRate;
            feedEncoder(mix, FRAMES, pts);
            framesFed += FRAMES;
            drainEncoder(false);
        }
        drainEncoder(true);
    }

    private void feedEncoder(short[] pcm, int frames, long ptsUs) {
        if (encoder == null) return;
        int bytes = frames * 2 * 2;
        for (int attempt = 0; attempt < 8; attempt++) {
            try {
                int idx = encoder.dequeueInputBuffer(10_000);
                if (idx >= 0) {
                    ByteBuffer in = encoder.getInputBuffer(idx);
                    if (in == null) continue;
                    in.clear();
                    in.order(ByteOrder.LITTLE_ENDIAN);
                    in.asShortBuffer().put(pcm, 0, frames * 2);
                    encoder.queueInputBuffer(idx, 0, bytes, ptsUs, 0);
                    return;
                }
                drainEncoder(false);
            } catch (Throwable t) {
                Log.w(TAG, "feed failed", t);
                return;
            }
        }
    }

    private void drainEncoder(boolean end) {
        if (encoder == null) return;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        try {
            if (end) encoder.signalEndOfInputStream();
            while (true) {
                int idx = encoder.dequeueOutputBuffer(info, end ? 20_000 : 0);
                if (idx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (!end) return;
                } else if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    outputFormat = encoder.getOutputFormat();
                    if (listener != null) listener.onAudioFormat(outputFormat);
                } else if (idx >= 0) {
                    ByteBuffer out = encoder.getOutputBuffer(idx);
                    if (out != null && info.size > 0) {
                        out.position(info.offset);
                        out.limit(info.offset + info.size);
                        buffer.add(1, info.presentationTimeUs, info.flags, out);
                    }
                    encoder.releaseOutputBuffer(idx, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return;
                } else {
                    return;
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "drain failed", t);
        }
    }

    public MediaFormat outputFormat() {
        return outputFormat;
    }

    public boolean isRunning() {
        return running.get();
    }

    public String lastError() {
        return lastError;
    }

    public void stop() {
        running.set(false);
        if (mixerThread != null) {
            try {
                mixerThread.join(600);
            } catch (InterruptedException ignored) {
            }
            mixerThread = null;
        }
        if (system != null) {
            system.stop();
            system = null;
        }
        if (mic != null) {
            mic.stop();
            mic = null;
        }
        stopInternal();
    }

    private void stopInternal() {
        if (encoder != null) {
            try {
                encoder.stop();
            } catch (Throwable ignored) {
            }
            try {
                encoder.release();
            } catch (Throwable ignored) {
            }
            encoder = null;
        }
    }

    private static final class Source {
        final String name;
        final AudioRecord record;
        final PcmRing ring = new PcmRing(48_000 * 4);
        volatile boolean running;
        Thread thread;

        Source(String name, AudioRecord record) {
            this.name = name;
            this.record = record;
        }

        void start() {
            running = true;
            try {
                record.startRecording();
            } catch (Throwable t) {
                running = false;
                return;
            }
            thread = new Thread(this::loop, "HR-Audio-" + name);
            thread.setPriority(Thread.NORM_PRIORITY - 1);
            thread.start();
        }

        void loop() {
            short[] buf = new short[1024 * 2];
            while (running) {
                int n = record.read(buf, 0, buf.length);
                if (n > 0) ring.write(buf, n);
            }
        }

        void stop() {
            running = false;
            try {
                record.stop();
            } catch (Throwable ignored) {
            }
            if (thread != null) {
                try {
                    thread.join(400);
                } catch (InterruptedException ignored) {
                }
            }
            try {
                record.release();
            } catch (Throwable ignored) {
            }
        }
    }

    private static final class PcmRing {
        private final short[] data;
        private int read;
        private int write;
        private int count;

        PcmRing(int capacityFrames) {
            data = new short[capacityFrames * 2];
        }

        synchronized void write(short[] src, int n) {
            for (int i = 0; i < n; i++) {
                data[write] = src[i];
                write = (write + 1) % data.length;
                if (count < data.length) count++;
                else read = (read + 1) % data.length;
            }
        }

        synchronized int available() {
            return count / 2;
        }

        synchronized int read(short[] dst, int frames) {
            int want = Math.min(frames * 2, count);
            for (int i = 0; i < want; i++) {
                dst[i] = data[read];
                read = (read + 1) % data.length;
            }
            count -= want;
            return want;
        }
    }
}
