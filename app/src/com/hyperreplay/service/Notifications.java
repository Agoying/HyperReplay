package com.hyperreplay.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;

import com.hyperreplay.MainActivity;
import com.hyperreplay.R;

import org.json.JSONArray;
import org.json.JSONObject;

/** One low-importance channel, one ongoing notification with save/stop actions. */
public final class Notifications {
    public static final String CHANNEL = "replay_v2";
    public static final int ID = 0x5245504C;

    private Notifications() {
    }

    public static void ensureChannel(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "即时回放岛",
                    NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("回放缓存状态与快捷保存");
            ch.setShowBadge(false);
            ch.setSound(null, null);
            ch.enableVibration(false);
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            nm.createNotificationChannel(ch);
        }
    }

    public static Notification build(Context c, String title, String text, boolean saving) {
        ensureChannel(c);
        Intent open = new Intent(c, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(c, 1, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent save = new Intent(c, CaptureService.class).setAction(CaptureService.ACTION_SAVE);
        PendingIntent savePi = PendingIntent.getService(c, 2, save,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stop = new Intent(c, CaptureService.class).setAction(CaptureService.ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(c, 3, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setSubText("即时重放")
                .setContentIntent(openPi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(Notification.PRIORITY_MAX)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setColor(Color.parseColor("#FF6A00"))
                .setShowWhen(false);
        Notification.Action saveAction = new Notification.Action.Builder(
                Icon.createWithResource(c, R.drawable.ic_save), "保存回放", savePi).build();
        if (!saving) {
            b.addAction(saveAction);
            Bundle actions = new Bundle();
            actions.putParcelable("miui.focus.action_save", saveAction);
            Bundle extras = new Bundle();
            extras.putBundle("miui.focus.actions", actions);
            Bundle pics = new Bundle();
            pics.putParcelable("miui.focus.pic_icon",
                    Icon.createWithResource(c, R.drawable.ic_notification));
            extras.putBundle("miui.focus.pics", pics);
            b.addExtras(extras);
        }
        b.addAction(new Notification.Action.Builder(
                Icon.createWithResource(c, R.drawable.ic_close), "停止", stopPi).build());
        if (Build.VERSION.SDK_INT >= 31) {
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        Notification n = b.build();
        if (!saving) {
            String island = islandParams(title, text);
            if (island != null) n.extras.putString("miui.focus.param", island);
        }
        return n;
    }

    /** OS3 island payload modeled on a working HyperOS 4 focus notification. */
    private static String islandParams(String title, String text) {
        try {
            String content = text == null ? "点击保存最近片段" : text;
            JSONObject picInfo = new JSONObject()
                    .put("type", 1)
                    .put("pic", "miui.focus.pic_icon");
            JSONObject bigText = new JSONObject()
                    .put("title", title)
                    .put("content", content)
                    .put("useHighLight", false);
            JSONObject bigLeft = new JSONObject()
                    .put("type", 1)
                    .put("picInfo", picInfo)
                    .put("textInfo", bigText);
            JSONObject big = new JSONObject().put("imageTextInfoLeft", bigLeft);
            JSONObject smallText = new JSONObject()
                    .put("title", "保存回放")
                    .put("useHighLight", false);
            JSONObject small = new JSONObject()
                    .put("type", 1)
                    .put("picInfo", picInfo)
                    .put("textInfo", smallText);
            JSONObject share = new JSONObject()
                    .put("pic", "miui.focus.pic_icon")
                    .put("title", title)
                    .put("content", content)
                    .put("shareContent", "HyperReplay 即时回放");
            JSONObject island = new JSONObject()
                    .put("islandProperty", 1)
                    .put("islandTimeout", 3600)
                    .put("bigIslandArea", big)
                    .put("smallIslandArea", small)
                    .put("shareData", share);
            JSONObject hint = new JSONObject()
                    .put("type", 1)
                    .put("title", "即时重放缓存中");
            JSONArray actions = new JSONArray()
                    .put(new JSONObject().put("action", "miui.focus.action_save"));
            JSONObject base = new JSONObject()
                    .put("title", title)
                    .put("content", content)
                    .put("type", 2);
            JSONObject v2 = new JSONObject()
                    .put("protocol", 3)
                    .put("business", "screen_replay")
                    .put("updatable", true)
                    .put("islandFirstFloat", true)
                    .put("enableFloat", true)
                    .put("filterWhenNoPermission", false)
                    .put("timeout", 720)
                    .put("islandTimeout", 3600)
                    .put("ticker", title)
                    .put("tickerPic", "miui.focus.pic_icon")
                    .put("aodTitle", title)
                    .put("aodPic", "miui.focus.pic_icon")
                    .put("param_island", island)
                    .put("hintInfo", hint)
                    .put("baseInfo", base)
                    .put("actions", actions);
            return new JSONObject().put("param_v2", v2).toString();
        } catch (Exception e) {
            return null;
        }
    }

    private static final class Icon {
        static android.graphics.drawable.Icon createWithResource(Context c, int res) {
            return android.graphics.drawable.Icon.createWithResource(c, res);
        }
    }

    public static void cancel(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(ID);
    }
}
