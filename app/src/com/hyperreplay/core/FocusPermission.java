package com.hyperreplay.core;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;

/** Queries Xiaomi's focus-notification permission through the public SystemUI provider. */
public final class FocusPermission {
    private static final Uri URI = Uri.parse("content://miui.statusbar.notification.public");

    private FocusPermission() {
    }

    public static boolean canShow(Context c) {
        try {
            Bundle request = new Bundle();
            request.putString("package", c.getPackageName());
            Bundle reply = c.getContentResolver().call(URI, "canShowFocus", null, request);
            return reply != null && reply.getBoolean("canShowFocus", false);
        } catch (Exception e) {
            return false;
        }
    }
}
