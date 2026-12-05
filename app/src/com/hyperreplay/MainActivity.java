package com.hyperreplay;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.view.animation.AnimationSet;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.TranslateAnimation;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.ViewFlipper;

import com.hyperreplay.access.TouchAccessibilityService;
import com.hyperreplay.core.Prefs;
import com.hyperreplay.service.CaptureService;
import com.hyperreplay.ui.BasicPage;
import com.hyperreplay.ui.FilesPage;
import com.hyperreplay.ui.GlassNav;
import com.hyperreplay.ui.IconView;
import com.hyperreplay.ui.ProPage;
import com.hyperreplay.ui.ReplayPage;
import com.hyperreplay.ui.TouchPointerView;
import com.hyperreplay.ui.Ui;

/** Single-activity shell: four MIUI X pages over a live liquid-glass navigation bar. */
public final class MainActivity extends Activity {
    private static final int REQ_CAPTURE = 3001;
    private static final int REQ_SAVE_TREE = 3002;
    private static final int REQ_MIC = 3003;
    private static final int REQ_NOTIFICATIONS = 3004;

    private Prefs prefs;
    private FrameLayout stage;
    private TextView a11yBanner;
    private ViewFlipper flipper;
    private GlassNav nav;
    private ReplayPage replayPage;
    private BasicPage basicPage;
    private ProPage proPage;
    private FilesPage filesPage;
    private TouchPointerView pointerOverlay;
    private View[] pages;
    private int current = -1;
    private boolean running;
    private int cachedSeconds;
    private long cacheBytes;
    private boolean pendingStart;

    private final BroadcastReceiver events = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (CaptureService.ACTION_STATS.equals(action)) {
                running = intent.getBooleanExtra(CaptureService.EXTRA_RUNNING, false);
                cachedSeconds = intent.getIntExtra("duration", 0);
                cacheBytes = intent.getLongExtra("bytes", 0L);
                if (replayPage != null) replayPage.refresh();
            } else if (CaptureService.ACTION_SAVED.equals(action)) {
                String name = intent.getStringExtra(CaptureService.EXTRA_NAME);
                toast("已保存 " + (name == null ? "回放" : name));
                if (filesPage != null) filesPage.refresh();
                if (replayPage != null) replayPage.refresh();
            } else if (CaptureService.ACTION_ERROR.equals(action)) {
                running = false;
                toast(intent.getStringExtra(CaptureService.EXTRA_TEXT));
                if (replayPage != null) replayPage.refresh();
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = App.get().prefs();
        edgeToEdge();
        buildUi();
        applyInsets();
        requestFirstRunPermissions();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (pointerOverlay != null && prefs != null && prefs.touch()) {
            pointerOverlay.feed(ev);
        }
        return super.dispatchTouchEvent(ev);
    }

    private void edgeToEdge() {
        Window w = getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            w.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        boolean dark = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        if (Build.VERSION.SDK_INT >= 30) {
            w.getInsetsController().setSystemBarsAppearance(
                    dark ? 0 : android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        }
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(getColor(R.color.bg));
        root.setFitsSystemWindows(false);

        // Page content lives in a separate stage so the glass nav can record
        // exactly what is behind it and blur that backdrop live.
        stage = new FrameLayout(this);
        stage.setBackgroundColor(getColor(R.color.bg));
        stage.setLayerType(View.LAYER_TYPE_NONE, null);
        android.graphics.drawable.GradientDrawable ambient =
                new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP,
                        new int[]{Ui.alpha(Ui.accent(this), 0.42f),
                                getColor(R.color.bg), getColor(R.color.bg)});
        stage.setBackground(ambient);

        flipper = new ViewFlipper(this);
        flipper.setBackgroundColor(Color.TRANSPARENT);
        flipper.setAnimateFirstView(false);
        flipper.setClipToPadding(false);

        replayPage = new ReplayPage(this);
        basicPage = new BasicPage(this);
        proPage = new ProPage(this);
        filesPage = new FilesPage(this);
        pages = new View[]{replayPage.view(), basicPage.view(), proPage.view(), filesPage.view()};
        for (View page : pages) flipper.addView(page, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        flipper.setDisplayedChild(0);
        stage.addView(flipper, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        root.addView(stage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        nav = new GlassNav(this);
        nav.addTab(IconView.REPLAY, "即时回放");
        nav.addTab(IconView.SETTINGS, "基础设置");
        nav.addTab(IconView.TUNE, "专业参数");
        nav.addTab(IconView.FOLDER, "录制文件");
        nav.setOnTab(this::switchTab);
        FrameLayout.LayoutParams nlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, GlassNav.height(this, 0));
        nlp.gravity = Gravity.BOTTOM;
        int side = Ui.dp(this, 24);
        nlp.leftMargin = side;
        nlp.rightMargin = side;
        nlp.bottomMargin = Ui.dp(this, 22);
        root.addView(nav, nlp);
        nav.bindContent(stage);

        a11yBanner = Ui.textView(this, "无障碍服务已断开 · 点此重新开启", 13, Color.WHITE, true);
        a11yBanner.setGravity(Gravity.CENTER);
        a11yBanner.setPadding(Ui.dp(this, 16), Ui.dp(this, 10),
                Ui.dp(this, 16), Ui.dp(this, 10));
        a11yBanner.setBackground(Ui.rounded(this, 0xFFD9480F, 16));
        a11yBanner.setElevation(Ui.dp(this, 30));
        a11yBanner.setOnClickListener(v -> openAccessibilitySettings());
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        blp.leftMargin = Ui.dp(this, 30);
        blp.rightMargin = Ui.dp(this, 30);
        blp.bottomMargin = GlassNav.height(this, 0) + Ui.dp(this, 22) + Ui.dp(this, 14);
        root.addView(a11yBanner, blp);
        a11yBanner.setVisibility(View.GONE);

        pointerOverlay = new TouchPointerView(this);
        pointerOverlay.setElevation(Ui.dp(this, 40));
        root.addView(pointerOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
        current = 0;
        replayPage.refresh();
        basicPage.refresh();
        proPage.refresh();
        filesPage.refresh();
    }

    private void applyInsets() {
        if (flipper == null || nav == null) return;
        View decor = getWindow().getDecorView();
        WindowInsets insets = decor.getRootWindowInsets();
        if (insets == null) {
            decor.post(this::applyInsets);
            return;
        }
        int top = insets.getInsets(WindowInsets.Type.statusBars()).top;
        int bottom = insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
        flipper.setPadding(0, top, 0, 0);
        ViewGroup.LayoutParams lp = nav.getLayoutParams();
        if (lp instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) lp;
            flp.height = GlassNav.height(this, 0);
            flp.bottomMargin = bottom + Ui.dp(this, 20);
            nav.setLayoutParams(flp);
        }
        nav.setBottomInset(0);
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        edgeToEdge();
        getWindow().getDecorView().post(this::applyInsets);
        onPrefsChanged();
    }

    private void switchTab(int index) {
        if (index < 0 || index >= pages.length || index == current) {
            refreshPage(index);
            return;
        }
        boolean forward = index > current;
        int dx = Ui.dp(this, 26);
        Animation out = new TranslateAnimation(0, forward ? -dx : dx, 0, 0);
        out.setDuration(170);
        out.setInterpolator(new AccelerateInterpolator());
        AnimationSet outset = new AnimationSet(false);
        outset.addAnimation(out);
        outset.addAnimation(new AlphaAnimation(1f, 0.35f));
        outset.setDuration(170);

        Animation in = new TranslateAnimation(forward ? dx : -dx, 0, 0, 0);
        in.setDuration(240);
        in.setStartOffset(30);
        in.setInterpolator(new DecelerateInterpolator());
        AnimationSet inset = new AnimationSet(false);
        inset.addAnimation(in);
        inset.addAnimation(new AlphaAnimation(0.35f, 1f));
        inset.setDuration(270);

        flipper.setInAnimation(inset);
        flipper.setOutAnimation(outset);
        flipper.setDisplayedChild(index);
        current = index;
        refreshPage(index);
        nav.bindContent(stage);
    }

    private void refreshPage(int index) {
        if (index == 0) replayPage.refresh();
        else if (index == 1) basicPage.refresh();
        else if (index == 2) proPage.refresh();
        else if (index == 3) filesPage.refresh();
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter f = new IntentFilter();
        f.addAction(CaptureService.ACTION_STATS);
        f.addAction(CaptureService.ACTION_SAVED);
        f.addAction(CaptureService.ACTION_ERROR);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(events, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(events, f);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        running = running || CaptureService.isServiceRunning(this);
        if (current >= 0) refreshPage(current);
        updateA11yBanner();
        if (a11yBanner != null) a11yBanner.postDelayed(this::updateA11yBanner, 350);
        applyInsets();
    }

    private void updateA11yBanner() {
        if (a11yBanner == null) return;
        boolean connected = TouchAccessibilityService.isConnected();
        a11yBanner.setVisibility(connected ? View.GONE : View.VISIBLE);
    }

    @Override
    protected void onStop() {
        try {
            unregisterReceiver(events);
        } catch (Throwable ignored) {
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (filesPage != null) filesPage.close();
        super.onDestroy();
    }

    // ---- API consumed by the four pages -------------------------------------

    public Prefs prefs() {
        return prefs;
    }

    public boolean isCapturing() {
        return running || CaptureService.isServiceRunning(this);
    }

    public int cachedSeconds() {
        return cachedSeconds;
    }

    public long cacheBytes() {
        return cacheBytes;
    }

    public boolean hasOverlayPermission() {
        return Settings.canDrawOverlays(this);
    }

    public boolean hasAccessibility() {
        if (TouchAccessibilityService.get() != null) return true;
        String enabled = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) return false;
        String me = getPackageName() + "/" + TouchAccessibilityService.class.getName();
        return enabled.contains(me);
    }

    public boolean notificationsEnabled() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        return nm != null && nm.areNotificationsEnabled();
    }

    public void startCapture() {
        if (isCapturing()) {
            toast("即时回放已在缓存");
            return;
        }
        if (needsMic() && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            pendingStart = true;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        requestProjection();
    }

    private boolean needsMic() {
        return !Prefs.AUDIO_SYSTEM.equals(prefs.audioSource());
    }

    private void requestProjection() {
        MediaProjectionManager mpm =
                (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        if (mpm == null) {
            toast("系统不支持录屏");
            return;
        }
        try {
            startActivityForResult(mpm.createScreenCaptureIntent(), REQ_CAPTURE);
        } catch (Throwable t) {
            toast("无法打开录屏授权: " + t.getMessage());
        }
    }

    public void stopCapture() {
        try {
            stopService(new Intent(this, CaptureService.class));
        } catch (Throwable ignored) {
        }
        running = false;
        cachedSeconds = 0;
        cacheBytes = 0;
        if (replayPage != null) replayPage.refresh();
        toast("已停止缓存");
    }

    public void saveNow() {
        if (!isCapturing()) {
            toast("请先开始即时回放");
            return;
        }
        try {
            Intent i = new Intent(this, CaptureService.class).setAction(CaptureService.ACTION_SAVE);
            startService(i);
            toast("正在保存最近片段…");
        } catch (Throwable t) {
            toast("保存失败: " + t.getMessage());
        }
    }

    public void requestOverlayPermission() {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable t) {
            toast("请在系统设置中授予悬浮窗权限");
        }
    }

    public void openAccessibilitySettings() {
        try {
            Intent detail = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS");
            detail.putExtra("android.intent.extra.COMPONENT_NAME",
                    new ComponentName(this, TouchAccessibilityService.class));
            startActivity(detail);
        } catch (Throwable t) {
            try {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                toast("请找到「即时重放」并开启无障碍服务");
            } catch (Throwable t2) {
                toast("无法打开无障碍设置");
            }
        }
    }

    public void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
        } else {
            toast("通知已开启");
        }
    }

    public void chooseSaveFolder() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(i, REQ_SAVE_TREE);
        } catch (Throwable t) {
            toast("系统没有可用的文件选择器");
        }
    }

    public void openBatterySettings() {
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle("后台保活")
                .setMessage("HyperOS 会清理后台服务。建议关闭电池优化，并在「自启动管理」中允许即时重放。")
                .setPositiveButton("电池优化", (d, w) -> requestIgnoreBattery())
                .setNegativeButton("取消", null);
        if (isMiui()) {
            b.setNeutralButton("自启动管理", (d, w) -> openMiuiAutostart());
        }
        b.show();
    }

    private void requestIgnoreBattery() {
        try {
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable t) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Throwable ignored) {
                toast("请手动在系统设置中关闭电池优化");
            }
        }
    }

    private boolean isMiui() {
        try {
            return Class.forName("miui.os.Build") != null;
        } catch (Throwable t) {
            return false;
        }
    }

    private void openMiuiAutostart() {
        try {
            Intent i = new Intent();
            i.setComponent(new ComponentName("com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity"));
            startActivity(i);
        } catch (Throwable t) {
            toast("请在手机管家中开启自启动权限");
        }
    }

    public void onPrefsChanged() {
        if (pointerOverlay != null) pointerOverlay.refreshStyle();
        if (replayPage != null) replayPage.refresh();
        if (basicPage != null) basicPage.refresh();
        if (proPage != null) proPage.refresh();
    }

    /** Called immediately by the touch style controls so the live dot updates without rebuilding the page. */
    public void refreshTouchPointer() {
        if (pointerOverlay != null) pointerOverlay.refreshStyle();
    }

    public void toast(String text) {
        if (text != null && !text.isEmpty()) {
            Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
        }
    }

    private void requestFirstRunPermissions() {
        if (!prefs.firstRun()) return;
        prefs.setFirstRun(false);
        String[] wanted;
        if (Build.VERSION.SDK_INT >= 33) {
            wanted = new String[]{Manifest.permission.RECORD_AUDIO,
                    Manifest.permission.POST_NOTIFICATIONS};
        } else {
            wanted = new String[]{Manifest.permission.RECORD_AUDIO};
        }
        requestPermissions(wanted, REQ_NOTIFICATIONS);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_CAPTURE) {
            if (resultCode != RESULT_OK || data == null) {
                toast("已取消屏幕录制授权");
                return;
            }
            try {
                Intent svc = new Intent(this, CaptureService.class)
                        .setAction(CaptureService.ACTION_START)
                        .putExtra(CaptureService.EXTRA_RESULT_CODE, resultCode)
                        .putExtra(CaptureService.EXTRA_RESULT_DATA, data);
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(svc);
                else startService(svc);
                running = true;
                toast("即时回放已启动");
                if (replayPage != null) replayPage.refresh();
            } catch (Throwable t) {
                running = false;
                toast("启动失败: " + t.getMessage());
            }
        } else if (requestCode == REQ_SAVE_TREE) {
            if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
            Uri uri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Throwable ignored) {
            }
            prefs.setSaveTree(uri.toString());
            onPrefsChanged();
            if (filesPage != null) filesPage.refresh();
            toast("保存位置已更新");
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQ_MIC) {
            boolean ok = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
            if (!ok) toast("未授权麦克风，将仅录制画面");
            if (pendingStart) {
                pendingStart = false;
                requestProjection();
            }
        } else if (requestCode == REQ_NOTIFICATIONS) {
            if (replayPage != null) replayPage.refresh();
        }
    }
}
