package com.hyperreplay.core;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.MediaStore;

import com.hyperreplay.App;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Reads saved clips from MediaStore and, when configured, the SAF save folder. */
public final class Recordings {
    private Recordings() {
    }

    public static List<Recording> load(Context context) {
        List<Recording> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        loadMediaStore(context, out, seen);
        loadSaf(context, out, seen);
        Collections.sort(out, (a, b) -> Long.compare(b.dateMs, a.dateMs));
        return out;
    }

    private static void loadMediaStore(Context c, List<Recording> out, Set<String> seen) {
        String[] proj = {
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.MIME_TYPE,
                MediaStore.Video.Media.SIZE,
                MediaStore.Video.Media.DATE_ADDED,
                MediaStore.Video.Media.DURATION
        };
        String sel = "(" + MediaStore.Video.Media.RELATIVE_PATH + " LIKE ? OR "
                + MediaStore.Video.Media.DISPLAY_NAME + " LIKE ?)";
        String[] args = {"Movies/HyperReplay%", "HyperReplay_%"};
        try (Cursor cur = c.getContentResolver().query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI, proj, sel, args,
                MediaStore.Video.Media.DATE_ADDED + " DESC")) {
            if (cur == null) return;
            int id = cur.getColumnIndexOrThrow(MediaStore.Video.Media._ID);
            int name = cur.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME);
            int mime = cur.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE);
            int size = cur.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE);
            int date = cur.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED);
            int dur = cur.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION);
            while (cur.moveToNext()) {
                String n = cur.getString(name);
                long sz = cur.getLong(size);
                String key = n + "|" + sz;
                if (!seen.add(key)) continue;
                Uri uri = Uri.withAppendedPath(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        String.valueOf(cur.getLong(id)));
                out.add(new Recording(uri, n, cur.getString(mime), sz,
                        cur.getLong(date) * 1000L, cur.getLong(dur), false));
            }
        } catch (Throwable ignored) {
        }
    }

    private static void loadSaf(Context c, List<Recording> out, Set<String> seen) {
        String tree = App.get().prefs().saveTree();
        if (tree == null || !tree.startsWith("content://")) return;
        Uri treeUri = Uri.parse(tree);
        String root;
        try {
            root = DocumentsContract.getTreeDocumentId(treeUri);
        } catch (Throwable t) {
            return;
        }
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, root);
        String[] proj = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
        };
        try (Cursor cur = c.getContentResolver().query(children, proj, null, null, null)) {
            if (cur == null) return;
            int id = cur.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID);
            int name = cur.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME);
            int mime = cur.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE);
            int size = cur.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE);
            int date = cur.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED);
            while (cur.moveToNext()) {
                String m = cur.getString(mime);
                if (m == null || !m.startsWith("video/")) continue;
                String n = cur.getString(name);
                long sz = cur.getLong(size);
                String key = n + "|" + sz;
                if (!seen.add(key)) continue;
                Uri uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, cur.getString(id));
                out.add(new Recording(uri, n, m, sz, cur.getLong(date), 0, true));
            }
        } catch (Throwable ignored) {
        }
    }

    public static boolean delete(Context c, Recording r) {
        try {
            ContentResolver cr = c.getContentResolver();
            if (r.saf) return DocumentsContract.deleteDocument(cr, r.uri);
            return cr.delete(r.uri, null, null) > 0;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean rename(Context c, Recording r, String newName) {
        try {
            ContentResolver cr = c.getContentResolver();
            if (r.saf) {
                return DocumentsContract.renameDocument(cr, r.uri, newName) != null;
            }
            android.content.ContentValues cv = new android.content.ContentValues();
            cv.put(MediaStore.Video.Media.DISPLAY_NAME, newName);
            return cr.update(r.uri, cv, null, null) > 0;
        } catch (Throwable t) {
            return false;
        }
    }
}
