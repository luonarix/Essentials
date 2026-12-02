package dev.local.essentials;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Hidden component gallery: long-press the version number in the licence
 * screen to open it. Shows every Kit component in the current theme, with a
 * light/dark preview switch for screenshots.
 */
public class GalleryActivity extends ScaledActivity {

    private LinearLayout body;
    private boolean previewNight;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Ui.applyWindow(this);
        previewNight = Theme.isNight();
        rebuild();
    }

    private void rebuild() {
        Theme.applyPreview(this, previewNight);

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
        header.addView(Ui.text(this, "Thư viện thành phần", Theme.TEXT_HERO,
                Theme.TEXT, true), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(header);

        LinearLayout previewRow = Ui.row(this);
        previewRow.setPadding(Theme.dp(this, Theme.SPACE_16), 0,
                Theme.dp(this, Theme.SPACE_16), 0);
        final TextView light = Kit.chip(this, "Sáng", !previewNight,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        previewNight = false;
                        rebuild();
                    }
                });
        final TextView dark = Kit.chip(this, "Tối", previewNight,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        previewNight = true;
                        rebuild();
                    }
                });
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gap.leftMargin = Theme.dp(this, Theme.SPACE_8);
        previewRow.addView(light);
        previewRow.addView(dark, gap);
        root.addView(previewRow);

        ScrollView sv = new ScrollView(this);
        body = Ui.col(this);
        body.setPadding(Theme.dp(this, Theme.SPACE_16), 0,
                Theme.dp(this, Theme.SPACE_16), Theme.dp(this, Theme.SPACE_32));
        sv.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(sv, Ui.fill(1f));

        body.addView(Kit.bottomSheetHandle(this));

        body.addView(Kit.sectionTitle(this, "Nút"));
        LinearLayout buttons = Ui.row(this);
        buttons.addView(Kit.primaryButton(this, "Nút chính", new View.OnClickListener() {
            public void onClick(View v) {
            }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bp.leftMargin = Theme.dp(this, Theme.SPACE_8);
        buttons.addView(Kit.tonalButton(this, "Nút phụ", new View.OnClickListener() {
            public void onClick(View v) {
            }
        }), bp);
        body.addView(buttons);

        body.addView(Kit.sectionTitle(this, "Chip"));
        LinearLayout chips = Ui.row(this);
        chips.addView(Kit.chip(this, "Chưa chọn", false, null));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.leftMargin = Theme.dp(this, Theme.SPACE_8);
        chips.addView(Kit.chip(this, "Đang chọn", true, null), cp);
        body.addView(chips);

        body.addView(Kit.sectionTitle(this, "Danh sách"));
        LinearLayout list = Kit.card(this);
        LinearLayout row = Kit.listRow(this, R.drawable.ic_note, "Một dòng danh sách",
                "Mô tả ngắn cho dòng này", null);
        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
            }
        });
        Ui.press(row, 0.98f);
        list.addView(row);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gp.topMargin = Theme.dp(this, Theme.SPACE_8);
        LinearLayout toggle = Kit.toggleRow(this, R.drawable.ic_flash, "Công tắc",
                "Có dấu tick khi bật", true, null);
        list.addView(toggle, gp);
        body.addView(list);

        body.addView(Kit.sectionTitle(this, "Thanh kéo & bước"));
        LinearLayout controls = Kit.card(this);
        controls.addView(Kit.sliderRow(this, "Độ mờ", 0, 100, 60, "%", null));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = Theme.dp(this, Theme.SPACE_8);
        controls.addView(Kit.stepper(this, 3, 0, 10, "", null), sp);
        body.addView(controls);

        body.addView(Kit.sectionTitle(this, "Chọn một trong"));
        body.addView(Kit.segmented(this, new String[]{"Dọc", "Ngang", "Tự động"}, 0, null));

        body.addView(Kit.sectionTitle(this, "Trạng thái rỗng"));
        body.addView(Kit.emptyState(this, R.drawable.ic_quick, "Chưa có gì",
                "Thử lại sau khi thêm nội dung"));

        body.addView(Kit.sectionTitle(this, "Bảng màu"));
        LinearLayout swatches = Ui.row(this);
        int[] colors = {Theme.BG, Theme.SURFACE, Theme.SURFACE_HI,
                Theme.SURFACE_HIGHEST, Theme.ACCENT, Theme.GOOD, Theme.WARN};
        String[] names = {"Nền", "Bề mặt", "Nổi", "Cao nhất", "Nhấn", "Tốt", "Cảnh báo"};
        for (int i = 0; i < colors.length; i++) {
            LinearLayout item = Ui.col(this);
            View dot = new View(this);
            dot.setBackground(Ui.bg(colors[i], Theme.OUTLINE, this,
                    Theme.RADIUS_INNER, 1f));
            item.addView(dot, new LinearLayout.LayoutParams(
                    Theme.dp(this, 32), Theme.dp(this, 32)));
            TextView name = Ui.text(this, names[i], Theme.TEXT_CAPTION,
                    Theme.MUTED, false);
            name.setGravity(Gravity.CENTER);
            item.addView(name);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) ip.leftMargin = Theme.dp(this, Theme.SPACE_4);
            swatches.addView(item, ip);
        }
        body.addView(swatches);

        setContentView(root);
        Ui.stagger(body, 20, 18);
    }
}
