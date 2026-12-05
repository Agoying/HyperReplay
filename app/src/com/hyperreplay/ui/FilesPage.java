package com.hyperreplay.ui;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.hyperreplay.MainActivity;
import com.hyperreplay.core.Recording;
import com.hyperreplay.core.Recordings;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Tab 4: saved clips with preview, share, rename and delete. */
public final class FilesPage {
    private final MainActivity host;
    private final ScrollView root;
    private final LinearLayout body;
    private final LinearLayout list;
    private final TextView count;
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "HR-Files");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });
    private final SimpleDateFormat date = new SimpleDateFormat("MM-dd HH:mm", Locale.US);
    private volatile boolean alive = true;
    private int generation;

    public FilesPage(MainActivity host) {
        this.host = host;
        root = Ui.page(host);
        body = Ui.body(root);
        body.addView(Ui.title(host, "录制文件"));
        count = Ui.textView(host, "正在读取…", 13, Ui.sub(host), false);
        count.setPadding(0, Ui.dp(host, 8), 0, Ui.dp(host, 2));
        body.addView(count);

        list = Ui.column(host);
        body.addView(list);
        refresh();
    }

    public View view() {
        return root;
    }

    public void refresh() {
        final int gen = ++generation;
        io.execute(() -> {
            List<Recording> records = Recordings.load(host);
            if (!alive) return;
            host.runOnUiThread(() -> {
                if (!alive || gen != generation) return;
                render(records);
            });
        });
    }

    private void render(List<Recording> records) {
        list.removeAllViews();
        long total = 0;
        for (Recording r : records) total += Math.max(0, r.size);
        count.setText(records.isEmpty() ? "还没有录制文件"
                : records.size() + " 个文件 · 共 " + Ui.bytes(total));

        if (records.isEmpty()) {
            list.addView(emptyState());
            return;
        }
        int lastDay = -1;
        for (Recording r : records) {
            String day = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date(r.dateMs));
            int d = Integer.parseInt(day);
            if (d != lastDay) {
                lastDay = d;
                list.addView(dayHeader(r.dateMs));
            }
            list.addView(fileCard(r));
        }
    }

    private View emptyState() {
        LinearLayout box = Ui.column(host);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(0, Ui.dp(host, 70), 0, Ui.dp(host, 40));
        IconView icon = new IconView(host);
        icon.setKind(IconView.FILM);
        icon.setTint(Ui.alpha(Ui.sub(host), 0.55f));
        box.addView(icon, new LinearLayout.LayoutParams(Ui.dp(host, 64), Ui.dp(host, 64)));
        TextView t = Ui.textView(host, "回放片段会出现在这里", 16, Ui.text(host), true);
        t.setPadding(0, Ui.dp(host, 16), 0, 0);
        box.addView(t);
        TextView s = Ui.textView(host, "先开启即时回放缓存，再点保存或双击音量下键", 12, Ui.sub(host), false);
        s.setPadding(0, Ui.dp(host, 7), 0, 0);
        s.setGravity(Gravity.CENTER);
        box.addView(s);
        return box;
    }

    private View dayHeader(long ms) {
        TextView t = Ui.textView(host, date.format(new Date(ms)), 12, Ui.sub(host), true);
        t.setPadding(Ui.dp(host, 4), Ui.dp(host, 18), 0, Ui.dp(host, 7));
        return t;
    }

    private View fileCard(Recording r) {
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(Ui.dp(host, 10), Ui.dp(host, 10), Ui.dp(host, 6), Ui.dp(host, 10));
        card.setBackground(Ui.rounded(host, Ui.surface(host), 20, Ui.outline(host), 1));
        card.setClickable(true);
        card.setBackground(Ui.ripple(host,
                Ui.rounded(host, Ui.surface(host), 20, Ui.outline(host), 1),
                Ui.alpha(Ui.accent(host), 0.10f)));
        card.setOnClickListener(v -> preview(r));

        LinearLayout tile = new LinearLayout(host);
        tile.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(Ui.dp(host, 14));
        g.setColor(Ui.alpha(Ui.accent(host), 0.12f));
        tile.setBackground(g);
        IconView film = new IconView(host);
        film.setKind(IconView.PLAY);
        film.setTint(Ui.accent(host));
        tile.addView(film, new LinearLayout.LayoutParams(Ui.dp(host, 24), Ui.dp(host, 24)));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(Ui.dp(host, 56), Ui.dp(host, 56));
        tlp.rightMargin = Ui.dp(host, 12);
        card.addView(tile, tlp);

        LinearLayout texts = Ui.column(host);
        TextView name = Ui.textView(host, r.name, 14, Ui.text(host), true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        texts.addView(name);

        StringBuilder meta = new StringBuilder();
        if (r.durationMs > 0) meta.append(Ui.duration(r.durationMs)).append("  ·  ");
        meta.append(Ui.bytes(r.size));
        if (r.saf) meta.append("  ·  自定义目录");
        TextView m = Ui.textView(host, meta.toString(), 11, Ui.sub(host), false);
        m.setPadding(0, Ui.dp(host, 4), 0, Ui.dp(host, 3));
        texts.addView(m);
        TextView d = Ui.textView(host, date.format(new Date(r.dateMs)), 10, Ui.alpha(Ui.sub(host), 0.8f), false);
        texts.addView(d);
        card.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout more = new LinearLayout(host);
        more.setGravity(Gravity.CENTER);
        IconView dots = new IconView(host);
        dots.setKind(IconView.MORE);
        dots.setTint(Ui.sub(host));
        more.addView(dots, new LinearLayout.LayoutParams(Ui.dp(host, 20), Ui.dp(host, 20)));
        more.setBackground(Ui.ripple(host, Ui.rounded(host, Color.TRANSPARENT, 20),
                Ui.alpha(Ui.sub(host), 0.12f)));
        more.setOnClickListener(v -> menu(more, r));
        card.addView(more, new LinearLayout.LayoutParams(Ui.dp(host, 40), Ui.dp(host, 40)));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(host, 9);
        card.setLayoutParams(lp);
        return card;
    }

    private void menu(View anchor, Recording r) {
        PopupMenu pm = new PopupMenu(host, anchor);
        pm.getMenu().add(0, 1, 0, "预览");
        pm.getMenu().add(0, 2, 1, "分享");
        pm.getMenu().add(0, 3, 2, "重命名");
        pm.getMenu().add(0, 4, 3, "删除");
        pm.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1:
                    preview(r);
                    return true;
                case 2:
                    share(r);
                    return true;
                case 3:
                    rename(r);
                    return true;
                case 4:
                    delete(r);
                    return true;
            }
            return false;
        });
        pm.show();
    }

    private void preview(Recording r) {
        Intent i = new Intent(host, VideoPreviewActivity.class);
        i.setData(r.uri);
        i.putExtra("title", r.name);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        host.startActivity(i);
    }

    private void share(Recording r) {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType(r.mime == null ? "video/mp4" : r.mime);
        send.putExtra(Intent.EXTRA_STREAM, r.uri);
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            host.startActivity(Intent.createChooser(send, "分享视频"));
        } catch (Throwable t) {
            host.toast("没有可用的分享应用");
        }
    }

    private void rename(Recording r) {
        EditText input = new EditText(host);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setText(r.name);
        input.setSelectAllOnFocus(true);
        input.setSingleLine(true);
        LinearLayout box = new LinearLayout(host);
        box.setPadding(Ui.dp(host, 22), Ui.dp(host, 8), Ui.dp(host, 22), 0);
        box.addView(input);
        AlertDialog d = new AlertDialog.Builder(host)
                .setTitle("重命名")
                .setView(box)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", null)
                .create();
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String raw = input.getText().toString().trim();
            if (raw.isEmpty()) {
                host.toast("名称不能为空");
                return;
            }
            String name = raw;
            if (!name.contains(".")) {
                int dot = r.name.lastIndexOf('.');
                if (dot > 0) name += r.name.substring(dot);
            }
            if (Recordings.rename(host, r, name)) {
                d.dismiss();
                host.toast("已重命名");
                refresh();
            } else {
                host.toast("重命名失败，文件可能被占用");
            }
        }));
        d.show();
    }

    private void delete(Recording r) {
        new AlertDialog.Builder(host)
                .setTitle("删除视频")
                .setMessage(r.name + "\n此操作不可撤销。")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (d, w) -> {
                    if (Recordings.delete(host, r)) {
                        host.toast("已删除");
                        refresh();
                    } else {
                        host.toast("删除失败");
                    }
                })
                .show();
    }

    public void close() {
        alive = false;
        io.shutdownNow();
    }
}
