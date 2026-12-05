package com.hyperreplay.core;

import android.net.Uri;

/** One saved recording, either in MediaStore or a user-picked SAF folder. */
public final class Recording {
    public final Uri uri;
    public final String name;
    public final String mime;
    public final long size;
    public final long dateMs;
    public final long durationMs;
    public final boolean saf;

    public Recording(Uri uri, String name, String mime, long size, long dateMs, long durationMs, boolean saf) {
        this.uri = uri;
        this.name = name == null ? "HyperReplay" : name;
        this.mime = mime == null ? "video/mp4" : mime;
        this.size = size;
        this.dateMs = dateMs;
        this.durationMs = durationMs;
        this.saf = saf;
    }
}
