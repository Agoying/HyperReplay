package com.hyperreplay.service;

import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.MediaFormat;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import com.hyperreplay.MainActivity;
import com.hyperreplay.core.CaptureConfig;
import com.hyperreplay.core.CaptureEngine;
import com.hyperreplay.core.PerformanceMonitor;
import com.hyperreplay.core.ReplayBuffer;

import java.util.Locale;

/**
 * Foreground mediaProjection service. It must be in the foreground before
 * getMediaProjection() is called on Android 14+, which is why startForeground()
 * runs first and the projection data arrives as an Intent extra.
 */
public final class CaptureService extends Service implements CaptureEngine.Listener {
    private static final String TAG = "HR.Service";
    public static final String ACTION_START = "com.hyperreplay.START";
    public static final String ACTION_STOP = "com.hyperreplay.STOP";
    public static final String ACTION_SAVE = "com.hyperreplay.SAVE";
    public static final String EXTRA_RESULT_CODE = "result_code";
    public static final String EXTRA_RESULT_DATA = "result_data";
    public static final String ACTION_STATS = "com.hyperreplay.STATS";
    public static final String ACTION_SAVED = "com.hyperreplay.SAVED";
    public static final String ACTION_ERROR = "com.hyperreplay.ERROR";
    public static final String EXTRA_TEXT = "text";
    public static final String EXTRA_RUNNING = "running";
    public static final String EXTRA_URI = "uri";
    public static final String EXTRA_NAME = "name";

    private final IBinder binder = new LocalBinder();
    private CaptureEngine engine;
    private MediaProjection projection;
    private Handler handler;
    private PerformanceMonitor perf;
    private NotificationManager nm;
    private boolean tickerStarted;
    private boolean stopping;
    private String lastStatus = "";
    private long lastThermalCheck;
    private FloatingBall ball;

    public final class LocalBinder extends Binder {
        public CaptureService service() {
            return CaptureService.this;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        handler = new Handler(Looper.getMainLooper());
        perf = new PerformanceMonitor(this);
        nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        engine = new CaptureEngine(this, this);
        Notifications.ensureChannel(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_START.equals(action)) {
            startForegroundNow("正在准备录屏…");
            if (intent.hasExtra(EXTRA_RESULT_CODE) && intent.hasExtra(EXTRA_RESULT_DATA)) {
                int code = intent.getIntExtra(EXTRA_RESULT_CODE, 0);
                Intent data = intent.getParcelableExtra(EXTRA_RESULT_DATA);
                startProjection(code, data);
            }
            return START_NOT_STICKY;
        }
        if (ACTION_SAVE.equals(action)) {
            if (engine != null) engine.saveNow();
            return START_NOT_STICKY;
        }
        if (ACTION_STOP.equals(action)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_NOT_STICKY;
    }

    private void startForegroundNow(String text) {
        Notification n = Notifications.build(this, "即时回放", text, false);
        try {
            startForeground(Notifications.ID, n,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                            | ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        } catch (Throwable t) {
            // HyperOS occasionally rejects the microphone type if the permission is not yet granted.
            Log.w(TAG, "foreground with mic type failed, retry projection only", t);
            startForeground(Notifications.ID, n,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        }
    }

    private void startProjection(int resultCode, Intent data) {
        if (data == null) {
            fail("录屏授权数据为空");
            return;
        }
        if (engine.isRunning()) {
            engine.stop();
        }
        try {
            MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            projection = mpm.getMediaProjection(resultCode, data);
            if (projection == null) {
                fail("录屏授权已失效，请重新授权");
                return;
            }
            projection.registerCallback(new MediaProjection.Callback() {
                @Override
                public void onStop() {
                    Log.w(TAG, "projection stopped by system/user");
                    if (!stopping) {
                        engine.stop();
                        broadcastStats(false);
                        stopSelf();
                    }
                }
            }, handler);
            CaptureConfig cfg = CaptureConfig.from(this);
            if (!engine.start(projection, cfg)) {
                fail("编码器启动失败，请检查画质参数");
                return;
            }
            startTicker();
            updateNotification("正在缓存 · " + cfg.resolutionLabel() + " · " + cfg.fps + "fps");
            if (com.hyperreplay.App.get().prefs().ball()) {
                if (ball == null) ball = new FloatingBall(this);
                ball.show();
            }
        } catch (Throwable t) {
            Log.e(TAG, "startProjection failed", t);
            fail("启动失败: " + t.getMessage());
        }
    }

    private void startTicker() {
        if (tickerStarted) return;
        tickerStarted = true;
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (!engine.isRunning()) {
                    tickerStarted = false;
                    return;
                }
                tick();
                handler.postDelayed(this, 1000);
            }
        });
    }

    private void tick() {
        ReplayBuffer.Stats s = engine.stats();
        CaptureConfig cfg = engine.config();
        if (s == null || cfg == null) return;
        int sec = (int) (s.durationUs / 1_000_000L);
        long mb = s.totalBytes / (1024L * 1024L);
        String text = String.format(Locale.US, "已缓存 %02d:%02d · %d MB · 预计 %s",
                sec / 60, sec % 60, mb, cfg.cacheLabel());
        updateNotification(text);
        broadcastStats(true);

        long now = System.currentTimeMillis();
        if (cfg.thermal && now - lastThermalCheck > 2500) {
            lastThermalCheck = now;
            try {
                PerformanceMonitor.Sample sample = perf.sample();
                engine.applyThermalLevel(sample.thermalStatus);
            } catch (Throwable ignored) {
            }
        }
    }

    private void updateNotification(String text) {
        lastStatus = text;
        try {
            Notification n = Notifications.build(this, "即时回放缓存中", text, false);
            nm.notify(Notifications.ID, n);
        } catch (Throwable t) {
            Log.w(TAG, "notify failed", t);
        }
    }

    private void broadcastStats(boolean running) {
        Intent i = new Intent(ACTION_STATS);
        i.setPackage(getPackageName());
        i.putExtra(EXTRA_RUNNING, running);
        i.putExtra(EXTRA_TEXT, lastStatus);
        ReplayBuffer.Stats s = engine.stats();
        if (s != null) {
            i.putExtra("duration", (int) (s.durationUs / 1_000_000L));
            i.putExtra("bytes", s.totalBytes);
            i.putExtra("memory", s.memoryBytes);
            i.putExtra("disk", s.disk);
        }
        sendBroadcast(i);
    }

    private void fail(String message) {
        Log.e(TAG, message);
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        Intent i = new Intent(ACTION_ERROR);
        i.setPackage(getPackageName());
        i.putExtra(EXTRA_TEXT, message);
        sendBroadcast(i);
        updateNotification(message);
        handler.postDelayed(this::stopSelf, 1800);
    }

    @Override
    public void onEngineState(boolean running, String message) {
        broadcastStats(running);
    }

    @Override
    public void onEngineStats(ReplayBuffer.Stats stats, int cachedSeconds) {
    }

    @Override
    public void onEngineSaved(String displayName, Uri uri, long bytes, long elapsedMs) {
        String text = "已保存 " + displayName + " · " + (bytes / (1024 * 1024)) + " MB · " + elapsedMs + "ms";
        try {
            Notification n = Notifications.build(this, "回放已保存", text, true);
            nm.notify(Notifications.ID + 1, n);
        } catch (Throwable ignored) {
        }
        Intent i = new Intent(ACTION_SAVED);
        i.setPackage(getPackageName());
        i.putExtra(EXTRA_NAME, displayName);
        i.putExtra(EXTRA_URI, uri == null ? "" : uri.toString());
        i.putExtra("bytes", bytes);
        i.putExtra("elapsed", elapsedMs);
        sendBroadcast(i);
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
        handler.postDelayed(() -> {
            if (nm != null) nm.cancel(Notifications.ID + 1);
        }, 5000);
    }

    @Override
    public void onEngineError(String message) {
        Intent i = new Intent(ACTION_ERROR);
        i.setPackage(getPackageName());
        i.putExtra(EXTRA_TEXT, message);
        sendBroadcast(i);
        if (engine.isRunning()) updateNotification(message);
    }

    @Override
    public void onVideoFormat(MediaFormat format) {
    }

    @Override
    public void onAudioFormat(MediaFormat format) {
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public void onDestroy() {
        stopping = true;
        tickerStarted = false;
        handler.removeCallbacksAndMessages(null);
        if (engine != null) engine.stop();
        if (ball != null) {
            ball.hide();
            ball = null;
        }
        if (projection != null) {
            try {
                projection.stop();
            } catch (Throwable ignored) {
            }
            projection = null;
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        Notifications.cancel(this);
        super.onDestroy();
    }

    public CaptureEngine engine() {
        return engine;
    }

    public boolean isCapturing() {
        return engine != null && engine.isRunning();
    }

    public void save() {
        if (engine != null) engine.saveNow();
    }

    public static boolean isServiceRunning(Context c) {
        try {
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            for (ActivityManager.RunningServiceInfo s : am.getRunningServices(Integer.MAX_VALUE)) {
                if (CaptureService.class.getName().equals(s.service.getClassName())) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
}
