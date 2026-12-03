package dev.local.essentials;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends ScaledActivity {

    private static final int REQ_CAMERA = 42;
    private static final int REQ_NOTIF = 43;

    private TextView title;
    private TextView subtitle;
    private TextView sideStatus;
    private Kit.SwitchView sideSwitch;
    private TextView torchState;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Ui.applyWindow(this);

        LinearLayout root = Ui.col(this);
        root.setBackgroundColor(Theme.BG);

        // ---- collapsing title -------------------------------------------
        LinearLayout header = Ui.col(this);
        int hpad = Theme.dp(this, Theme.SPACE_16);
        header.setPadding(hpad, Theme.dp(this, Theme.SPACE_24), hpad,
                Theme.dp(this, Theme.SPACE_8));

        title = Ui.text(this, "Essentials", Theme.TEXT_HERO, Theme.TEXT, true);
        header.addView(title);

        subtitle = Ui.text(this, today(), Theme.TEXT_BODY, Theme.MUTED, false);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = Theme.dp(this, Theme.SPACE_4);
        header.addView(subtitle, sp);
        root.addView(header);

        // ---- pinned search bar -------------------------------------------
        LinearLayout search = buildSearchBar();
        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchLp.leftMargin = hpad;
        searchLp.rightMargin = hpad;
        root.addView(search, searchLp);

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setOnScrollChangeListener(new View.OnScrollChangeListener() {
            public void onScrollChange(View v, int x, int y, int oldX, int oldY) {
                float t = Math.min(1f, Math.max(0f, y / (float) Theme.dp(
                        MainActivity.this, 72)));
                title.setTextSize(TypedValue.COMPLEX_UNIT_SP,
                        Theme.TEXT_HERO - (Theme.TEXT_HERO - Theme.TEXT_HEADLINE) * t);
                subtitle.setAlpha(1f - t * 0.8f);
            }
        });

        LinearLayout body = Ui.col(this);
        body.setPadding(hpad, Theme.dp(this, Theme.SPACE_16), hpad,
                Theme.dp(this, Theme.SPACE_32));
        sv.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(sv, Ui.fill(1f));

        body.addView(buildSideCard());

        body.addView(buildQuickActions());

        body.addView(Kit.sectionTitle(this, "Ứng dụng"));
        LinearLayout apps = Kit.card(this);
        apps.setPadding(Theme.dp(this, Theme.SPACE_8), Theme.dp(this, Theme.SPACE_8),
                Theme.dp(this, Theme.SPACE_8), Theme.dp(this, Theme.SPACE_8));
        addRow(apps, R.drawable.ic_note, "Ghi chú", "Ghi chú nhanh trên toàn màn hình",
                open(NotesActivity.class), false);
        addRow(apps, R.drawable.ic_timer, "Bấm giờ", "Đo thời gian và ghi lap",
                open(StopwatchActivity.class), true);
        addRow(apps, R.drawable.ic_convert, "Quy đổi", "Độ dài, khối lượng, nhiệt độ",
                open(ConverterActivity.class), true);
        torchState = Ui.text(this, "", Theme.TEXT_CAPTION, Theme.MUTED, false);
        LinearLayout torchRow = Kit.listRow(this, R.drawable.ic_flash, "Đèn pin",
                "Bật hoặc tắt đèn flash", torchState);
        torchRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                toggleTorch();
            }
        });
        Ui.press(torchRow, 0.98f);
        apps.addView(torchRow, rowLp(true));
        body.addView(apps);

        body.addView(Kit.sectionTitle(this, "Công cụ"));
        addGroup(body, "Chụp & ghi", new String[]{
                "#shot", "#ruler", "#color", "#black", "#refimage"});
        addGroup(body, "Âm thanh", new String[]{"#volume", "#ringer", "#dnd"});
        addGroup(body, "Màn hình", new String[]{
                "#caffeine", "#brightness", "#rotate", "#hud", "#crosshair"});
        addGroup(body, "Hẹn giờ & đếm", new String[]{"#timers", "#tally"});
        addGroup(body, "Văn bản & mã", new String[]{
                "#clip", "#qr", "#secure", "#sticky"});
        addGroup(body, "Nâng cao", new String[]{
                "#lock", "#autoclick", "#battery", "#side"});

        TextView manage = Kit.tonalButton(this, "Quản lý công cụ", new View.OnClickListener() {
            public void onClick(View v) {
                go(FeaturesActivity.class);
            }
        });
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mp.topMargin = Theme.dp(this, Theme.SPACE_12);
        body.addView(manage, mp);

        LinearLayout links = Ui.col(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Theme.dp(this, Theme.SPACE_24);
        body.addView(links, lp);
        LinearLayout features = Kit.listRow(this, R.drawable.ic_settings,
                "Tính năng & dữ liệu", "Bật tắt công cụ, sao lưu, khôi phục", null);
        features.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                go(FeaturesActivity.class);
            }
        });
        Ui.press(features, 0.98f);
        links.addView(features);
        LinearLayout perms = Kit.listRow(this, R.drawable.ic_lock, "Quyền hệ thống",
                "Kiểm tra quyền và cấp trước khi cần", null);
        perms.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                go(PermissionsActivity.class);
            }
        });
        Ui.press(perms, 0.98f);
        links.addView(perms, rowLp(true));

        TextView author = Ui.text(this, "Developer: " + getString(R.string.developer),
                Theme.TEXT_CAPTION, Theme.MUTED, false);
        author.setGravity(Gravity.CENTER_HORIZONTAL);
        author.setLetterSpacing(0.04f);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.topMargin = Theme.dp(this, Theme.SPACE_24);
        body.addView(author, ap);

        TextView licence = Ui.text(this, "Giấy phép & bản quyền \u203A",
                Theme.TEXT_CAPTION, Theme.ACCENT, true);
        licence.setGravity(Gravity.CENTER_HORIZONTAL);
        licence.setMinHeight(Theme.touch(this));
        licence.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                go(AboutActivity.class);
            }
        });
        Ui.press(licence);
        body.addView(licence);

        setContentView(root);
        Shortcuts.sync(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Side.on(this) && canOverlay() && !SidebarService.running()) {
            startSidebar(false);
        }
        refreshSide();
        paintTorch(false);
    }

    // ------------------------------------------------------------ sidebar

    private boolean canOverlay() {
        return Settings.canDrawOverlays(this);
    }

    private LinearLayout buildSearchBar() {
        LinearLayout bar = Ui.row(this);
        bar.setBackground(Theme.pill(this, Theme.SURFACE_HIGHEST));
        bar.setMinimumHeight(Theme.dp(this, 56));
        int pad = Theme.dp(this, Theme.SPACE_16);
        bar.setPadding(pad, Theme.dp(this, Theme.SPACE_8), pad,
                Theme.dp(this, Theme.SPACE_8));

        FrameLayout iconBox = new FrameLayout(this);
        android.widget.ImageView icon = new android.widget.ImageView(this);
        icon.setImageResource(R.drawable.ic_quick);
        icon.setColorFilter(Theme.MUTED);
        int s = Theme.dp(this, Theme.SPACE_24);
        iconBox.addView(icon, new FrameLayout.LayoutParams(s, s, Gravity.CENTER));
        bar.addView(iconBox, new LinearLayout.LayoutParams(s, s));

        TextView hint = Ui.text(this, "Tìm công cụ...", Theme.TEXT_BODY, Theme.MUTED, false);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        hp.leftMargin = Theme.dp(this, Theme.SPACE_12);
        bar.addView(hint, hp);

        bar.addView(Ui.text(this, "Tìm \u203A", Theme.TEXT_BODY, Theme.ACCENT, true));

        bar.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                go(SearchActivity.class);
            }
        });
        bar.setClickable(true);
        Ui.press(bar, 0.99f);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = Theme.dp(this, Theme.SPACE_8);
        bar.setLayoutParams(p);
        return bar;
    }

    private View buildSideCard() {
        LinearLayout card = Ui.col(this);
        card.setBackground(Theme.bg(Theme.ACCENT, this, Theme.RADIUS_CARD));
        int pad = Theme.dp(this, Theme.SPACE_16);
        card.setPadding(pad, pad, pad, pad);

        LinearLayout top = Ui.row(this);
        LinearLayout text = Ui.col(this);
        text.addView(Ui.text(this, "Thanh bên nổi", Theme.TEXT_TITLE,
                Theme.ON_ACCENT, true));
        sideStatus = Ui.text(this, "", Theme.TEXT_CAPTION,
                Theme.mix(Theme.ON_ACCENT, Theme.ACCENT, 0.78f), false);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = Theme.dp(this, Theme.SPACE_4);
        text.addView(sideStatus, sp);
        top.addView(text, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        sideSwitch = new Kit.SwitchView(this);
        sideSwitch.setLabel("Thanh bên nổi");
        sideSwitch.setColors(Theme.mix(Theme.ON_ACCENT, Theme.ACCENT, 0.32f),
                Theme.ON_ACCENT);
        top.addView(sideSwitch, new LinearLayout.LayoutParams(
                Math.max(Theme.dp(this, 56), Theme.touch(this)), Theme.touch(this)));
        card.addView(top);

        TextView counts = Ui.text(this,
                Modules.enabledCount(this) + " công cụ đang bật", Theme.TEXT_CAPTION,
                Theme.mix(Theme.ON_ACCENT, Theme.ACCENT, 0.78f), false);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.topMargin = Theme.dp(this, Theme.SPACE_8);
        card.addView(counts, cp);

        card.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                onSideClick();
            }
        });
        card.setClickable(true);
        Ui.press(card, 0.99f);
        return card;
    }

    private void onSideClick() {
        if (Side.on(this) && SidebarService.running()) {
            stopService(new Intent(this, SidebarService.class));
            Side.setOn(this, false);
            toast("Đã tắt thanh bên");
            refreshSide();
            return;
        }
        if (!canOverlay()) {
            toast("Cấp quyền \"Hiển thị trên ứng dụng khác\" rồi bấm lại");
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception ignored) {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
            }
            return;
        }
        startSidebar(true);
    }

    private void startSidebar(boolean announce) {
        Side.setOn(this, true);
        Intent i = new Intent(this, SidebarService.class);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(i);
            } else {
                startService(i);
            }
        } catch (Exception e) {
            toast("Không khởi động được thanh bên");
            return;
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQ_NOTIF);
        }
        refreshSide();
        if (announce) toast("Đã bật thanh bên — kéo mép phải để mở");
    }

    private void refreshSide() {
        if (sideStatus == null) return;
        boolean on = Side.on(this) && SidebarService.running();
        if (on) {
            sideStatus.setText("Đang bật · mép "
                    + (Side.sidebarLeft(this) ? "trái" : "phải"));
        } else if (!canOverlay()) {
            sideStatus.setText("Cần quyền hiển thị trên ứng dụng khác");
        } else {
            sideStatus.setText("Đang tắt");
        }
        if (sideSwitch != null) sideSwitch.setChecked(on, false);
    }

    private View buildQuickActions() {
        LinearLayout wrap = Ui.col(this);
        wrap.addView(Kit.sectionTitle(this, "Mở nhanh"));

        android.widget.HorizontalScrollView scroll =
                new android.widget.HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = Ui.row(this);
        row.setPadding(0, Theme.dp(this, Theme.SPACE_4), 0,
                Theme.dp(this, Theme.SPACE_4));

        addChip(row, "Máy ảnh", new View.OnClickListener() {
            public void onClick(View v) {
                launch(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));
            }
        });
        addChip(row, "Gọi điện", new View.OnClickListener() {
            public void onClick(View v) {
                launch(new Intent(Intent.ACTION_DIAL));
            }
        });
        addChip(row, "Trình duyệt", new View.OnClickListener() {
            public void onClick(View v) {
                launch(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")));
            }
        });
        addChip(row, "Cài đặt", new View.OnClickListener() {
            public void onClick(View v) {
                launch(new Intent(Settings.ACTION_SETTINGS));
            }
        });

        scroll.addView(row, new android.widget.HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        wrap.addView(scroll);
        return wrap;
    }

    private void addChip(LinearLayout row, String label, View.OnClickListener click) {
        TextView chip = Kit.chip(this, label, false, click);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (row.getChildCount() > 0) p.leftMargin = Theme.dp(this, Theme.SPACE_8);
        row.addView(chip, p);
    }

    private void addGroup(LinearLayout body, String name, String[] ids) {
        final LinearLayout group = Ui.col(this);
        group.setBackground(Theme.card(this));
        int pad = Theme.dp(this, Theme.SPACE_8);
        group.setPadding(pad, pad, pad, pad);

        final LinearLayout rows = Ui.col(this);
        int count = 0;
        for (int i = 0; i < ids.length; i++) {
            if (!Modules.enabled(this, ids[i]) && !"#shot".equals(ids[i])) continue;
            count++;
            final String id = ids[i];
            LinearLayout row = Kit.listRow(this, Modules.iconFor(id), Side.labelOf(id),
                    Side.descOf(id), null, Theme.groupColor(name));
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    openTool(id);
                }
            });
            Ui.press(row, 0.98f);
            rows.addView(row, rowLp(i > 0));
        }

        LinearLayout head = Ui.row(this);
        head.setMinimumHeight(Theme.touch(this));
        head.setPadding(Theme.dp(this, Theme.SPACE_8), 0,
                Theme.dp(this, Theme.SPACE_8), 0);
        FrameLayout dot = new FrameLayout(this);
        dot.setBackground(Theme.bg(Theme.groupSoft(Theme.groupColor(name)), this,
                Theme.RADIUS_PILL));
        int ds = Theme.dp(this, 10);
        head.addView(dot, new LinearLayout.LayoutParams(ds, ds));
        TextView groupTitle = Ui.text(this, name, Theme.TEXT_BODY,
                Theme.groupInk(name), true);
        LinearLayout.LayoutParams gtp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        gtp.leftMargin = Theme.dp(this, Theme.SPACE_8);
        head.addView(groupTitle, gtp);
        final TextView chevron = Ui.text(this, "\u203A", Theme.TEXT_TITLE,
                Theme.groupInk(name), false);
        chevron.setRotation(90f);
        head.addView(chevron);
        final int total = count;
        head.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean show = rows.getVisibility() != View.VISIBLE;
                rows.setVisibility(show ? View.VISIBLE : View.GONE);
                chevron.animate().rotation(show ? 90f : 0f)
                        .setDuration(Ui.motionEnabled(MainActivity.this)
                                ? Theme.MOTION_BASE : 0)
                        .setInterpolator(Ui.standard()).start();
            }
        });
        group.addView(head);
        group.addView(rows);

        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = Theme.dp(this, Theme.SPACE_8);
        body.addView(group, p);
    }

    private void addRow(LinearLayout card, int icon, String title, String desc,
                        View.OnClickListener click, boolean gap) {
        LinearLayout row = Kit.listRow(this, icon, title, desc, null);
        row.setOnClickListener(click);
        Ui.press(row, 0.98f);
        card.addView(row, rowLp(gap));
    }

    private LinearLayout.LayoutParams rowLp(boolean gap) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (gap) p.topMargin = Theme.dp(this, Theme.SPACE_8);
        return p;
    }

    private void openTool(String id) {
        if (!canOverlay()) {
            toast("Cấp quyền ứng dụng hiển thị trên ứng dụng khác rồi thử lại");
            return;
        }
        Side.setOn(this, true);
        SidebarService.requestTool(this, id);
        refreshSide();
    }

    private void openCaptureTab() {
        if (!canOverlay()) {
            toast("Cấp quyền ứng dụng hiển thị trên ứng dụng khác rồi bấm lại");
            return;
        }
        Side.setOn(this, true);
        SidebarService.requestShot(this);
        refreshSide();
    }

    // ------------------------------------------------------------ torch

    private void toggleTorch() {
        if (Torch.id(this) == null) {
            toast("Máy không có đèn flash");
            return;
        }
        if (checkSelfPermission(Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
            return;
        }
        if (!Torch.toggle(this)) toast("Không bật được đèn pin");
        paintTorch(true);
    }

    private void paintTorch(boolean animate) {
        if (torchState == null) return;
        boolean on = Torch.isOn();
        torchState.setText(on ? "Đang bật" : "Đang tắt");
        torchState.setTextColor(on ? Theme.WARN : Theme.MUTED);
        if (animate) Ui.pop(torchState);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code == REQ_CAMERA && results.length > 0
                && results[0] == PackageManager.PERMISSION_GRANTED) {
            toggleTorch();
        }
    }

    // ------------------------------------------------------------ helpers

    private String today() {
        String s = new SimpleDateFormat("EEEE, d 'tháng' M", new Locale("vi", "VN"))
                .format(new Date());
        if (!s.isEmpty()) s = Character.toUpperCase(s.charAt(0)) + s.substring(1);
        return s;
    }

    private View.OnClickListener open(final Class<?> c) {
        return new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, c));
            }
        };
    }

    /** Opens a screen directly; the listener form above is for row builders. */
    private void go(Class<?> c) {
        startActivity(new Intent(this, c));
    }

    private void launch(Intent i) {
        try {
            startActivity(i);
        } catch (Exception e) {
            toast("Máy không có ứng dụng phù hợp");
        }
    }

    private void toast(String s) {
        Notify.show(this, s);
    }
}
