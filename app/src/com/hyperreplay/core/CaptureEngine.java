package com.hyperreplay.core;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.media.MediaFormat;
import android.media.projection.MediaProjection;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.DocumentsContract;
import android.util.Log;
import android.view.Display;
import android.view.WindowManager;

import com.hyperreplay.App;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Owns the capture pipelines, the ring buffer and the save pipeline. */
public final class CaptureEngine {
    private static final String TAG = "HR.Engine";

    public interface Listener {
        void onEngineState(boolean running, String message);

        void onEngineStats(ReplayBuffer.Stats stats, int cachedSeconds);

        void onEngineSaved(String displayName, Uri uri, long bytes, long elapsedMs);

        void onEngineError(String message);

        void onVideoFormat(MediaFormat format);

        void onAudioFormat(MediaFormat format);
    }

    private final Context context;
    private final Listener listener;
    private final ExecutorService saveExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "HR-Save");
        t.setPriority(Thread.NORM_PRIORITY - 2);
        return t;
    });
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean saving = new AtomicBoolean(false);

    private CaptureConfig cfg;
    private ReplayBuffer buffer;
    private VideoPipeline video;
    private AudioPipeline audio;
    private MediaFormat videoFormat;
    private MediaFormat audioFormat;
    private MediaProjection projection;
    private volatile long startedAtMs;
    private volatile int thermalLevel;
    private volatile int currentFps;
    private volatile int currentBitrate;

    public CaptureEngine(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
    }

    public boolean isRunning() {
        return running.get();
    }

    public CaptureConfig config() {
        return cfg;
    }

    public ReplayBuffer.Stats stats() {
        return buffer == null ? null : buffer.stats();
    }

    public int cachedSeconds() {
        if (buffer == null) return 0;
        return (int) (buffer.stats().durationUs / 1_000_000L);
    }

    public boolean start(MediaProjection projection, CaptureConfig config) {
        if (running.get()) return true;
        this.projection = projection;
        this.cfg = config;
        this.videoFormat = null;
        this.audioFormat = null;
        this.currentFps = config.fps;
        this.currentBitrate = config.bitrate;
        File disk = new File(context.getCacheDir(), "replay");
        buffer = new ReplayBuffer(context, config, config.useDisk, disk);
        video = new VideoPipeline(context, config, projection, buffer, new VideoPipeline.Listener() {
            @Override
            public void onVideoFormat(MediaFormat format) {
                videoFormat = format;
                if (listener != null) listener.onVideoFormat(format);
            }

            @Override
            public void onVideoError(String message) {
                if (listener != null) listener.onEngineError(message);
            }
        });
        audio = new AudioPipeline(context, config, projection, buffer, new AudioPipeline.Listener() {
            @Override
            public void onAudioFormat(MediaFormat format) {
                audioFormat = format;
                if (listener != null) listener.onAudioFormat(format);
            }

            @Override
            public void onAudioError(String message) {
                if (listener != null) listener.onEngineError(message);
            }
        });

        if (!video.start()) {
            buffer.close();
            buffer = null;
            video = null;
            audio = null;
            running.set(false);
            return false;
        }
        boolean audioOk = audio.start();
        if (!audioOk) {
            Log.w(TAG, "audio unavailable, continuing video only");
            audio = null;
        }
        running.set(true);
        startedAtMs = System.currentTimeMillis();
        if (listener != null) listener.onEngineState(true, "正在缓存");
        return true;
    }

    public void stop() {
        if (!running.getAndSet(false)) {
            release();
            return;
        }
        if (video != null) video.stop();
        if (audio != null) audio.stop();
        if (buffer != null) buffer.close();
        video = null;
        audio = null;
        buffer = null;
        if (listener != null) listener.onEngineState(false, "已停止");
    }

    private void release() {
        if (buffer != null) buffer.close();
        buffer = null;
        video = null;
        audio = null;
    }

    public void requestKeyFrame() {
        if (video != null) video.requestKeyFrame();
    }

    public void applyThermalLevel(int level) {
        if (!running.get() || cfg == null || video == null) return;
        if (level == thermalLevel) return;
        thermalLevel = level;
        int fps = cfg.fps;
        int bitrate = cfg.bitrate;
        if (level >= 4) {
            fps = Math.min(fps, 24);
            bitrate = (int) (bitrate * 0.55);
        } else if (level >= 3) {
            fps = Math.min(fps, 30);
            bitrate = (int) (bitrate * 0.72);
        } else if (level == 2) {
            fps = Math.min(fps, 45);
            bitrate = (int) (bitrate * 0.86);
        }
        if (level >= 2) {
            currentFps = fps;
            currentBitrate = bitrate;
            video.applyFrameRate(fps);
            video.setBitrate(bitrate);
            video.requestKeyFrame();
            if (listener != null) {
                listener.onEngineError("温度升高，已自动降至 " + fps + "fps / "
                        + (bitrate / 1_000_000) + "Mbps");
            }
        } else if (level <= 1) {
            currentFps = cfg.fps;
            currentBitrate = cfg.bitrate;
            video.applyFrameRate(cfg.fps);
            video.setBitrate(cfg.bitrate);
            video.requestKeyFrame();
        }
    }

    public int currentFps() {
        return currentFps;
    }

    public int currentBitrate() {
        return currentBitrate;
    }

    public long startedAtMs() {
        return startedAtMs;
    }

    public boolean saveNow() {
        if (!running.get() || buffer == null || cfg == null) {
            if (listener != null) listener.onEngineError("回放服务尚未运行");
            return false;
        }
        if (videoFormat == null) {
            if (listener != null) listener.onEngineError("编码器尚未就绪，请稍后再试");
            return false;
        }
        if (!saving.compareAndSet(false, true)) {
            if (listener != null) listener.onEngineError("正在保存上一个片段");
            return false;
        }
        final long durationUs = Math.min(cfg.durationSec * 1_000_000L,
                Math.max(0, buffer.stats().durationUs));
        if (durationUs < 500_000L) {
            saving.set(false);
            if (listener != null) listener.onEngineError("缓存不足 1 秒");
            return false;
        }
        final ReplayBuffer.Snapshot snap = buffer.snapshot(durationUs);
        final CaptureConfig config = cfg;
        final MediaFormat vf = videoFormat;
        final MediaFormat af = audioFormat;
        final int rotation = rotationDegrees();
        saveExecutor.execute(() -> {
            long t0 = System.currentTimeMillis();
            String ext = "mkv".equals(config.container) ? "mkv" : "mp4";
            String name = "HyperReplay_" + new SimpleDateFormat("yyyyMMdd_HHmmss",
                    Locale.US).format(new Date()) + "." + ext;
            File tmp = new File(context.getCacheDir(), "save-" + System.currentTimeMillis() + "." + ext);
            boolean ok = false;
            long bytes = 0;
            String error = null;
            try {
                VideoWriter.Result r = VideoWriter.write(tmp, config, snap, vf, af, rotation);
                ok = r.ok;
                bytes = r.bytes;
                error = r.error;
                if (ok) {
                    Uri uri = publish(tmp, name, ext);
                    long elapsed = System.currentTimeMillis() - t0;
                    if (listener != null) {
                        listener.onEngineSaved(name, uri, bytes, elapsed);
                    }
                } else {
                    if (listener != null) listener.onEngineError("保存失败: " + error);
                }
            } catch (Throwable t) {
                Log.w(TAG, "save failed", t);
                if (listener != null) listener.onEngineError("保存失败: " + t.getMessage());
            } finally {
                snap.close();
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                saving.set(false);
            }
        });
        return true;
    }

    private int rotationDegrees() {
        try {
            WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
            int r = wm.getDefaultDisplay().getRotation();
            if (r == android.view.Surface.ROTATION_90) return 90;
            if (r == android.view.Surface.ROTATION_180) return 180;
            if (r == android.view.Surface.ROTATION_270) return 270;
        } catch (Throwable ignored) {
        }
        return 0;
    }

    private Uri publish(File tmp, String name, String ext) throws Exception {
        String mime = "mkv".equals(ext) ? "video/x-matroska" : "video/mp4";
        String tree = App.get().prefs().saveTree();
        if (tree != null && tree.startsWith("content://")) {
            Uri treeUri = Uri.parse(tree);
            Uri doc = DocumentsContract.createDocument(context.getContentResolver(), treeUri, mime, name);
            if (doc != null) {
                try (InputStream in = new FileInputStream(tmp);
                     OutputStream out = context.getContentResolver().openOutputStream(doc)) {
                    if (out == null) throw new IllegalStateException("无法写入所选目录");
                    copy(in, out);
                }
                return doc;
            }
        }
        ContentResolver cr = context.getContentResolver();
        ContentValues cv = new ContentValues();
        cv.put(MediaStore.Video.Media.DISPLAY_NAME, name);
        cv.put(MediaStore.Video.Media.MIME_TYPE, mime);
        cv.put(MediaStore.Video.Media.RELATIVE_PATH,
                Environment.DIRECTORY_MOVIES + "/HyperReplay");
        cv.put(MediaStore.Video.Media.IS_PENDING, 1);
        Uri uri = cr.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv);
        if (uri == null) throw new IllegalStateException("MediaStore 插入失败");
        try (InputStream in = new FileInputStream(tmp);
             OutputStream out = cr.openOutputStream(uri)) {
            if (out == null) throw new IllegalStateException("无法写入媒体库");
            copy(in, out);
        }
        ContentValues done = new ContentValues();
        done.put(MediaStore.Video.Media.IS_PENDING, 0);
        cr.update(uri, done, null, null);
        return uri;
    }

    private static void copy(InputStream in, OutputStream out) throws Exception {
        byte[] buf = new byte[128 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        out.flush();
    }

    public void releaseProjection() {
        if (projection != null) {
            try {
                projection.stop();
            } catch (Throwable ignored) {
            }
            projection = null;
        }
    }
}
