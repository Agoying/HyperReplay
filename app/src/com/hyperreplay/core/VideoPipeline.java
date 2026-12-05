package com.hyperreplay.core;

import android.content.Context;
import android.graphics.ImageFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.ImageWriter;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.projection.MediaProjection;
import android.os.Bundle;
import android.util.Log;
import android.view.Surface;

import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;

/** MediaProjection -> VirtualDisplay -> MediaCodec input Surface (zero-copy). */
public final class VideoPipeline {
    private static final String TAG = "HR.Video";
    // ImageReader/ImageWriter gate blocks on this device after a few frames; keep the
    // code for reference, but use the encoder-level frame cap by default.
    private static final boolean USE_IMAGE_GATE = false;

    public interface Listener {
        void onVideoFormat(MediaFormat format);
        void onVideoError(String message);
    }

    private final Context context;
    private final CaptureConfig cfg;
    private final MediaProjection projection;
    private final ReplayBuffer buffer;
    private final Listener listener;

    private MediaCodec codec;
    private Surface inputSurface;
    private VirtualDisplay virtualDisplay;
    private MediaFormat outputFormat;
    private Thread drainThread;
    private ImageReader frameReader;
    private ImageWriter frameWriter;
    private Thread gateThread;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile String lastError;
    private volatile int targetFps;

    public VideoPipeline(Context context, CaptureConfig cfg, MediaProjection projection,
                         ReplayBuffer buffer, Listener listener) {
        this.context = context.getApplicationContext();
        this.cfg = cfg;
        this.projection = projection;
        this.buffer = buffer;
        this.listener = listener;
        this.targetFps = cfg.fps;
    }

    public boolean start() {
        if (running.get()) return true;
        try {
            MediaFormat format = MediaFormat.createVideoFormat(cfg.mime, cfg.width, cfg.height);
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            format.setInteger(MediaFormat.KEY_BIT_RATE, cfg.bitrate);
            format.setInteger(MediaFormat.KEY_FRAME_RATE, cfg.fps);
            try {
                format.setFloat(MediaFormat.KEY_MAX_FPS_TO_ENCODER, cfg.fps);
            } catch (Throwable ignored) {
            }
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, cfg.iframeSec);
            format.setInteger(MediaFormat.KEY_BITRATE_MODE,
                    "VBR".equals(cfg.bitrateMode)
                            ? MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
                            : MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR);
            format.setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0);
            format.setInteger(MediaFormat.KEY_OPERATING_RATE, cfg.fps);
            format.setInteger(MediaFormat.KEY_PRIORITY, 0);
            try {
                format.setInteger(MediaFormat.KEY_LATENCY, 1);
            } catch (Throwable ignored) {
            }
            if (cfg.codecName != null && !cfg.codecName.isEmpty()) {
                codec = MediaCodec.createByCodecName(cfg.codecName);
            } else {
                codec = MediaCodec.createEncoderByType(cfg.mime);
            }
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            inputSurface = codec.createInputSurface();
            codec.start();
            running.set(true);

            Surface displaySurface = inputSurface;
            boolean gated = false;
            if (USE_IMAGE_GATE) {
                try {
                    frameReader = ImageReader.newInstance(cfg.width, cfg.height,
                            ImageFormat.PRIVATE, 3);
                    frameWriter = ImageWriter.newInstance(inputSurface, 3);
                    displaySurface = frameReader.getSurface();
                    gated = true;
                    Log.i(TAG, "GPU frame gate enabled @" + cfg.fps + "fps");
                } catch (Throwable t) {
                    Log.w(TAG, "frame gate unavailable; using direct surface", t);
                    closeGate();
                    displaySurface = inputSurface;
                }
            }

            virtualDisplay = projection.createVirtualDisplay("HyperReplay",
                    cfg.width, cfg.height, DeviceCapabilities.get(context).densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    displaySurface, null, null);
            if (virtualDisplay == null) {
                throw new IllegalStateException("VirtualDisplay 创建失败");
            }
            applyFrameRate(cfg.fps);

            if (gated) {
                gateThread = new Thread(this::gateLoop, "HR-FrameGate");
                gateThread.setPriority(Thread.NORM_PRIORITY);
                gateThread.start();
            }

            drainThread = new Thread(this::drainLoop, "HR-VideoDrain");
            drainThread.setPriority(Thread.NORM_PRIORITY - 1);
            drainThread.start();
            return true;
        } catch (Throwable t) {
            lastError = String.valueOf(t.getMessage());
            Log.w(TAG, "start failed", t);
            stop();
            if (listener != null) listener.onVideoError("编码器启动失败: " + t.getMessage());
            return false;
        }
    }

    private void gateLoop() {
        long nextNs = System.nanoTime();
        while (running.get() && frameReader != null) {
            Image image = null;
            try {
                image = frameReader.acquireLatestImage();
                if (image != null) {
                    if (frameWriter != null) {
                        frameWriter.queueInputImage(image);
                        image = null;
                    } else {
                        image.close();
                        image = null;
                    }
                }
            } catch (Throwable t) {
                if (running.get()) Log.w(TAG, "frame gate", t);
                if (image != null) {
                    try { image.close(); } catch (Throwable ignored) {}
                }
                break;
            }

            int fps = Math.max(1, targetFps);
            long intervalNs = 1_000_000_000L / fps;
            nextNs += intervalNs;
            long now = System.nanoTime();
            long sleepNs = nextNs - now;
            if (sleepNs > 0) {
                try {
                    Thread.sleep(sleepNs / 1_000_000L, (int) (sleepNs % 1_000_000L));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            } else if (now - nextNs > intervalNs * 4) {
                nextNs = now;
            }
        }
    }

    private void closeGate() {
        if (frameReader != null) {
            try { frameReader.close(); } catch (Throwable ignored) {}
            frameReader = null;
        }
        if (frameWriter != null) {
            try { frameWriter.close(); } catch (Throwable ignored) {}
            frameWriter = null;
        }
    }

    private void drainLoop() {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (running.get()) {
            try {
                int idx = codec.dequeueOutputBuffer(info, 10_000);
                if (idx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    continue;
                }
                if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    outputFormat = codec.getOutputFormat();
                    if (listener != null) listener.onVideoFormat(outputFormat);
                    continue;
                }
                if (idx < 0) continue;
                ByteBuffer out = codec.getOutputBuffer(idx);
                if (out != null && info.size > 0) {
                    out.position(info.offset);
                    out.limit(info.offset + info.size);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                        if (outputFormat == null) {
                            outputFormat = codec.getOutputFormat();
                            if (listener != null) listener.onVideoFormat(outputFormat);
                        }
                    } else {
                        buffer.add(0, info.presentationTimeUs, info.flags, out);
                    }
                }
                codec.releaseOutputBuffer(idx, false);
            } catch (IllegalStateException e) {
                if (running.get()) Log.w(TAG, "drain state", e);
                break;
            } catch (Throwable t) {
                if (running.get()) Log.w(TAG, "drain failed", t);
                break;
            }
        }
    }

    public void applyFrameRate(int fps) {
        targetFps = Math.max(24, Math.min(fps, cfg.fps));
        try {
            if (virtualDisplay != null) {
                java.lang.reflect.Method m = VirtualDisplay.class.getMethod(
                        "setRefreshRate", float.class);
                m.invoke(virtualDisplay, (float) targetFps);
            }
        } catch (Throwable ignored) {
        }
        try {
            if (inputSurface != null) {
                inputSurface.setFrameRate(targetFps, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE);
            }
        } catch (Throwable ignored) {
        }
    }

    public void requestKeyFrame() {
        try {
            Bundle b = new Bundle();
            b.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0);
            codec.setParameters(b);
        } catch (Throwable ignored) {
        }
    }

    public void setBitrate(int bitrate) {
        try {
            Bundle b = new Bundle();
            b.putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, bitrate);
            codec.setParameters(b);
        } catch (Throwable ignored) {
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

    public int targetFps() {
        return targetFps;
    }

    public void stop() {
        running.set(false);
        if (virtualDisplay != null) {
            try {
                virtualDisplay.release();
            } catch (Throwable ignored) {
            }
            virtualDisplay = null;
        }
        if (frameReader != null) {
            try { frameReader.close(); } catch (Throwable ignored) {}
            frameReader = null;
        }
        if (gateThread != null) {
            try {
                gateThread.join(600);
            } catch (InterruptedException ignored) {
            }
            gateThread = null;
        }
        if (frameWriter != null) {
            try { frameWriter.close(); } catch (Throwable ignored) {}
            frameWriter = null;
        }
        if (codec != null) {
            try {
                codec.signalEndOfInputStream();
            } catch (Throwable ignored) {
            }
        }
        if (drainThread != null) {
            try {
                drainThread.join(1000);
            } catch (InterruptedException ignored) {
            }
            drainThread = null;
        }
        if (codec != null) {
            try {
                codec.stop();
            } catch (Throwable ignored) {
            }
            try {
                codec.release();
            } catch (Throwable ignored) {
            }
            codec = null;
        }
        if (inputSurface != null) {
            try {
                inputSurface.release();
            } catch (Throwable ignored) {
            }
            inputSurface = null;
        }
    }
}
