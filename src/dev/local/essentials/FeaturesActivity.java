package dev.local.essentials;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One switchboard: enable or hide each tool, pin the useful ones to the top,
 * reorder them with the handles, and back up or restore every setting as a
 * single JSON file.
 */
public class FeaturesActivity extends ScaledActivity {

    private static final int REQ_BACKUP = 81;
    private static final int REQ_RESTORE = 82;

    private LinearLayout list;
    private TextView summary;
    private EditText search;
    private String query = "";
    private final Handler scaleHandler = new Handler(Looper.getMainLooper());
    private Runnable scaleApply;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Ui.applyWindow(this);

        LinearLayout root = Ui.col(this);
        root.setBackgroundColor(Theme.BG);

        LinearLayout header = Ui.row(this);
        header.setPadding(Theme.dp(this, Theme.SPACE_8), Theme.dp(this, Theme.SPACE_16),
                Theme.dp(this, Theme.SPACE_16), Theme.dp(this, Theme.SPACE_8));
        header.addView(Kit.glyphButton(this, "\u2039", "Quay lại",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        finish();
                    }
                }));
        header.addView(Ui.text(this, "Tính năng & dữ liệu", Theme.TEXT_HEADLINE,
                Theme.TEXT, true), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(header);

        ScrollView sv = new ScrollView(this);
        LinearLayout body = Ui.col(this);
        int pad = Theme.dp(this, Theme.SPACE_16);
        body.setPadding(pad, Theme.dp(this, Theme.SPACE_4), pad,
                Theme.dp(this, Theme.SPACE_32));
        sv.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(sv, Ui.fill(1f));

        try {
            body.addView(appearanceCard());
        } catch (Throwable t) {
            // A vendor widget must never take the whole switchboard down.
            android.util.Log.w("Essentials", "appearance card skipped", t);
        }
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.topMargin = Theme.dp(this, Theme.SPACE_12);
        body.addView(dataCard(), ap);

        LinearLayout perms = Kit.listRow(this, R.drawable.ic_lock, "Quyền hệ thống",
                "Kiểm tra và cấp quyền trước khi cần", null);
        perms.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(FeaturesActivity.this,
                        PermissionsActivity.class));
            }
        });
        Ui.press(perms, 0.98f);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pp.topMargin = Theme.dp(this, Theme.SPACE_12);
        body.addView(perms, pp);

        summary = Ui.text(this, "", Theme.TEXT_BODY, Theme.MUTED, false);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = Theme.dp(this, Theme.SPACE_24);
        body.addView(summary, sp);

        search = new EditText(this);
        search.setSingleLine(true);
        search.setBackground(Theme.pill(this, Theme.SURFACE));
        search.setTextColor(Theme.TEXT);
        search.setHintTextColor(Theme.MUTED);
        search.setHint("Tìm công cụ...");
        search.setTextSize(Theme.TEXT_BODY);
        search.setMinHeight(Theme.touch(this));
        search.setPadding(Theme.dp(this, Theme.SPACE_16), Theme.dp(this, Theme.SPACE_8),
                Theme.dp(this, Theme.SPACE_16), Theme.dp(this, Theme.SPACE_8));
        search.setContentDescription("Tìm công cụ");
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fp.topMargin = Theme.dp(this, Theme.SPACE_8);
        body.addView(search, fp);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                query = s.toString();
                render();
            }
        });

        list = Ui.col(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Theme.dp(this, Theme.SPACE_12);
        body.addView(list, lp);

        setContentView(root);
        try {
            render();
        } catch (Throwable t) {
            android.util.Log.w("Essentials", "tool list failed", t);
            list.addView(Kit.emptyState(this, R.drawable.ic_quick,
                    "Không tải được danh sách", "Thử mở lại màn hình này"));
        }
    }

    /** Theme + dynamic colour controls. */
    private View appearanceCard() {
        LinearLayout card = Kit.card(this);
        card.addView(Ui.text(this, "Giao diện", Theme.TEXT_TITLE, Theme.TEXT, true));
        TextView theme = Ui.text(this,
                (Theme.isNight() ? "Bảng tối" : "Bảng sáng")
                        + " · theo cài đặt hệ thống",
                Theme.TEXT_CAPTION, Theme.MUTED, false);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.topMargin = Theme.dp(this, 2);
        tp.bottomMargin = Theme.dp(this, Theme.SPACE_12);
        card.addView(theme, tp);

        final TextView scaleValue = Ui.text(this,
                UiScale.label(this) + " · " + effectiveScaleText(),
                Theme.TEXT_CAPTION, Theme.MUTED, false);
        LinearLayout.LayoutParams svp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        svp.topMargin = Theme.dp(this, Theme.SPACE_8);
        card.addView(scaleValue, svp);

        TextView scaleTitle = Ui.text(this, "Cỡ giao diện", Theme.TEXT_BODY,
                Theme.TEXT, true);
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stp.topMargin = Theme.dp(this, Theme.SPACE_12);
        card.addView(scaleTitle, stp);

        View slider = Kit.sliderRow(this, "Tỉ lệ", 60, 100,
                Math.round(UiScale.user(this) * 100), "%", new Kit.OnValue() {
                    public void onValueChanged(int value) {
                        UiScale.setUser(FeaturesActivity.this, value / 100f);
                        scaleValue.setText(UiScale.label(FeaturesActivity.this)
                                + " · " + effectiveScaleText());
                        scheduleScaleApply();
                    }
                });
        card.addView(slider);

        TextView scaleNote = Ui.text(this,
                "Giao diện nhỏ hơn hệ thống, tự điều chỉnh theo kích thước máy. "
                        + "Chữ và vùng chạm luôn giữ ở mức đọc và bấm được.",
                Theme.TEXT_CAPTION, Theme.MUTED, false);
        scaleNote.setLineSpacing(Theme.dp(this, 2), 1f);
        LinearLayout.LayoutParams snp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        snp.topMargin = Theme.dp(this, Theme.SPACE_4);
        snp.bottomMargin = Theme.dp(this, Theme.SPACE_12);
        card.addView(scaleNote, snp);

        LinearLayout divider = new LinearLayout(this);
        divider.setBackgroundColor(Theme.OUTLINE);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Theme.dp(this, 0.6f)));
        dlp.bottomMargin = Theme.dp(this, Theme.SPACE_12);
        card.addView(divider, dlp);

        if (Build.VERSION.SDK_INT >= 31) {
            LinearLayout row = Kit.toggleRow(this, R.drawable.ic_settings,
                    "Màu theo hình nền", "Lấy màu nhấn từ hệ thống",
                    Theme.dynamicEnabled(this),
                    new Kit.OnChecked() {
                        public void onCheckedChanged(boolean checked) {
                            Theme.setDynamicEnabled(FeaturesActivity.this, checked);
                            Ui.apply(FeaturesActivity.this);
                            SidebarService.refreshTheme();
                            recreate();
                        }
                    });
            // The toggleRow already owns a switch; keep our state in sync by
            // clicking through it instead of adding a second control.
            card.addView(row);
        } else {
            TextView note = Ui.text(this,
                    "Bản Android này dùng bảng màu cố định. Từ Android 12, ứng dụng "
                            + "có thể lấy màu nhấn theo hình nền.",
                    Theme.TEXT_CAPTION, Theme.MUTED, false);
            note.setLineSpacing(Theme.dp(this, 2), 1f);
            card.addView(note);
        }
        return card;
    }

    /** Human readable final factor: user slider x device factor. */
    private String effectiveScaleText() {
        float device = UiScale.deviceFactor(this);
        float total = UiScale.factor(this);
        return "máy " + Math.round(device * 100) + "% · thực tế "
                + Math.round(total * 100) + "%";
    }

    /** Waits for the slider to settle, then rebuilds once with the new density. */
    private void scheduleScaleApply() {
        if (scaleApply != null) scaleHandler.removeCallbacks(scaleApply);
        scaleApply = new Runnable() {
            public void run() {
                Ui.apply(FeaturesActivity.this);
                SidebarService.refreshScale();
                recreate();
            }
        };
        scaleHandler.postDelayed(scaleApply, 450);
    }

    @Override
    protected void onDestroy() {
        if (scaleApply != null) scaleHandler.removeCallbacks(scaleApply);
        super.onDestroy();
    }

    private View dataCard() {
        LinearLayout card = Kit.card(this);
        card.addView(Ui.text(this, "Sao lưu & khôi phục", Theme.TEXT_TITLE,
                Theme.TEXT, true));
        TextView note = Ui.text(this,
                "Ghi chú, mẫu giờ hẹn, bố cục thanh bên và mọi cài đặt vào một tệp JSON. "
                        + "Đổi máy hoặc cài lại thì khôi phục lại là xong.",
                Theme.TEXT_CAPTION, Theme.MUTED, false);
        note.setLineSpacing(Theme.dp(this, 2), 1f);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        np.topMargin = Theme.dp(this, Theme.SPACE_4);
        card.addView(note, np);

        LinearLayout row = Ui.row(this);
        row.addView(Kit.primaryButton(this, "Sao lưu", new View.OnClickListener() {
            public void onClick(View v) {
                startBackup();
            }
        }), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rp.leftMargin = Theme.dp(this, Theme.SPACE_8);
        row.addView(Kit.tonalButton(this, "Khôi phục", new View.OnClickListener() {
            public void onClick(View v) {
                startRestore();
            }
        }), rp);
        LinearLayout.LayoutParams rowp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowp.topMargin = Theme.dp(this, Theme.SPACE_12);
        card.addView(row, rowp);
        return card;
    }

    private void render() {
        if (list == null) return;
        list.removeAllViews();
        String q = fold(query);
        List<Modules.Item> all = Modules.all();

        List<Modules.Item> pinned = new ArrayList<>();
        List<Modules.Item> on = new ArrayList<>();
        List<Modules.Item> off = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            Modules.Item item = all.get(i);
            if (!q.isEmpty() && !fold(item.label).contains(q)
                    && !fold(item.id).contains(q)) continue;
            if (Modules.pinned(this, item.id)) pinned.add(item);
            else if (Modules.enabled(this, item.id)) on.add(item);
            else off.add(item);
        }

        if (!pinned.isEmpty()) addGroup("Đã ghim", pinned);
        if (!on.isEmpty()) addGroup("Đang bật", on);
        if (!off.isEmpty()) addGroup("Đang ẩn", off);
        if (pinned.isEmpty() && on.isEmpty() && off.isEmpty()) {
            list.addView(Kit.emptyState(this, R.drawable.ic_quick,
                    "Không tìm thấy công cụ", "Thử từ khoá khác"));
        }

        int enabled = Modules.enabledCount(this);
        summary.setText(enabled + "/" + all.size() + " công cụ đang bật"
                + (q.isEmpty() ? " · chạm công tắc để bật/tắt, kéo tay cầm để đổi thứ tự"
                               : " · " + (pinned.size() + on.size() + off.size())
                                       + " kết quả"));
    }

    private void addGroup(String name, List<Modules.Item> items) {
        list.addView(Kit.sectionTitle(this, name));
        LinearLayout card = Kit.card(this);
        card.setPadding(Theme.dp(this, Theme.SPACE_8), Theme.dp(this, Theme.SPACE_8),
                Theme.dp(this, Theme.SPACE_8), Theme.dp(this, Theme.SPACE_8));
        for (int i = 0; i < items.size(); i++) {
            LinearLayout.LayoutParams mp = rowLp();
            if (i == 0) mp.topMargin = 0;
            card.addView(moduleRow(items.get(i)), mp);
        }
        list.addView(card);
    }

    private LinearLayout.LayoutParams rowLp() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = Theme.dp(this, Theme.SPACE_8);
        return p;
    }

    private View moduleRow(final Modules.Item item) {
        final boolean on = Modules.enabled(this, item.id);
        final boolean pin = Modules.pinned(this, item.id);

        final int group = Theme.groupColor(Side.groupOf(item.id));
        LinearLayout row = Ui.row(this);
        row.setBackground(Ui.bg(Theme.SURFACE_HI, Theme.groupOutline(group),
                this, Theme.RADIUS_INNER, 1f));
        row.setMinimumHeight(Theme.dp(this, 64));
        row.setPadding(Theme.dp(this, Theme.SPACE_8), Theme.dp(this, Theme.SPACE_8),
                Theme.dp(this, Theme.SPACE_8), Theme.dp(this, Theme.SPACE_8));

        LinearLayout box = Ui.col(this);
        box.setBackground(Theme.bg(Theme.groupSoft(group), this, Theme.RADIUS_INNER));
        box.setGravity(Gravity.CENTER);
        ImageView icon = new ImageView(this);
        icon.setImageResource(item.icon);
        icon.setColorFilter(on ? group : Theme.MUTED);
        int s = Theme.dp(this, Theme.SPACE_24);
        box.addView(icon, new LinearLayout.LayoutParams(s, s));
        row.addView(box, new LinearLayout.LayoutParams(
                Theme.dp(this, 44), Theme.dp(this, 44)));

        LinearLayout text = Ui.col(this);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.leftMargin = Theme.dp(this, Theme.SPACE_12);
        TextView name = Ui.text(this, item.label, Theme.TEXT_BODY,
                on ? Theme.TEXT : Theme.MUTED, true);
        name.setMaxLines(2);
        text.addView(name);
        TextView state = Ui.text(this,
                on ? (pin ? "Đang bật · đã ghim" : "Đang bật") : "Đang ẩn",
                Theme.TEXT_CAPTION, on ? (pin ? Theme.GOOD : Theme.MUTED) : Theme.WARN,
                false);
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stp.topMargin = Theme.dp(this, 2);
        text.addView(state, stp);
        row.addView(text, tp);

        FrameLayout pinBox = Kit.glyphButton(this, pin ? "\u2605" : "\u2606",
                pin ? "Bỏ ghim " + item.label : "Ghim " + item.label,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        Modules.setPinned(FeaturesActivity.this, item.id, !pin);
                        render();
                        SidebarService.refreshItems();
                    }
                });
        row.addView(pinBox);

        final Kit.SwitchView sw = new Kit.SwitchView(this);
        sw.setLabel(item.label);
        sw.setChecked(on, false);
        sw.setOnChecked(new Kit.OnChecked() {
            public void onCheckedChanged(boolean checked) {
                Modules.setEnabled(FeaturesActivity.this, item.id, checked);
                render();
                SidebarService.refreshItems();
            }
        });
        row.addView(sw, new LinearLayout.LayoutParams(
                Theme.dp(this, 56), Theme.touch(this)));

        final TextView handle = Ui.text(this, "\u2261", Theme.TEXT_TITLE,
                Theme.MUTED, false);
        handle.setGravity(Gravity.CENTER);
        handle.setMinWidth(Theme.touch(this));
        handle.setMinHeight(Theme.touch(this));
        handle.setContentDescription("Kéo để đổi thứ tự " + item.label);
        handle.setOnTouchListener(new View.OnTouchListener() {
            float downY;
            float downRaw;

            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downY = e.getY();
                        downRaw = e.getRawY();
                        v.setAlpha(0.6f);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        v.setTranslationY(e.getRawY() - downRaw);
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        v.setAlpha(1f);
                        v.setTranslationY(0f);
                        int step = Theme.dp(FeaturesActivity.this, 64
                                + Theme.SPACE_8);
                        int steps = Math.round((e.getRawY() - downRaw) / step);
                        if (steps != 0) move(item.id, steps);
                        return true;
                    default:
                        return false;
                }
            }
        });
        row.addView(handle);
        return row;
    }

    /** Moves a tool by {@code steps} positions in the saved sidebar order. */
    private void move(String id, int steps) {
        List<String> ids = Side.items(this);
        int from = ids.indexOf(id);
        if (from < 0) return;
        int to = Math.max(0, Math.min(ids.size() - 1, from + steps));
        if (to == from) return;
        ids.remove(from);
        ids.add(to, id);
        Side.setItems(this, ids);
        SidebarService.refreshItems();
        render();
        toast("Đã lưu thứ tự công cụ");
    }

    // ------------------------------------------------------------ backup

    private void startBackup() {
        try {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/json");
            i.putExtra(Intent.EXTRA_TITLE, "essentials-backup.json");
            startActivityForResult(i, REQ_BACKUP);
        } catch (Exception e) {
            toast("Máy không có trình chọn tệp");
        }
    }

    private void startRestore() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, REQ_RESTORE);
        } catch (Exception e) {
            toast("Máy không có trình chọn tệp");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();

        if (req == REQ_BACKUP) {
            try {
                String json = Backup.exportJson(this);
                Backup.write(this, uri, json);
                toast("Đã sao lưu xong");
            } catch (Exception e) {
                toast("Sao lưu thất bại: " + e.getMessage());
            }
            return;
        }

        if (req == REQ_RESTORE) {
            final String json;
            try {
                json = Backup.read(this, uri);
            } catch (Exception e) {
                toast("Không đọc được tệp");
                return;
            }
            new AlertDialog.Builder(this)
                    .setTitle("Khôi phục dữ liệu?")
                    .setMessage("Mọi cài đặt và ghi chú hiện tại sẽ được thay bằng "
                            + "nội dung trong tệp sao lưu.")
                    .setPositiveButton("Khôi phục", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int which) {
                            doRestore(json);
                        }
                    })
                    .setNegativeButton("Huỷ", null)
                    .show();
        }
    }

    private void doRestore(String json) {
        try {
            int n = Backup.restoreJson(this, json);
            Side.reapplyTrim140(this);
            render();
            restartSidebar();
            toast("Đã khôi phục " + n + " mục cài đặt");
        } catch (Exception e) {
            toast("Tệp không hợp lệ");
        }
    }

    private void restartSidebar() {
        boolean wasOn = SidebarService.running();
        if (wasOn) stopService(new Intent(this, SidebarService.class));
        if (!wasOn) return;
        final boolean enabled = Side.on(this);
        if (!enabled) return;
        new android.os.Handler(getMainLooper()).postDelayed(new Runnable() {
            public void run() {
                try {
                    Intent i = new Intent(FeaturesActivity.this, SidebarService.class);
                    if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
                    else startService(i);
                } catch (Exception ignored) {
                }
            }
        }, 350);
    }

    private static String fold(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        n = n.replace('đ', 'd').replace('Đ', 'D');
        return n.toLowerCase(Locale.ROOT).trim();
    }

    private void toast(String s) {
        Notify.show(this, s);
    }
}
