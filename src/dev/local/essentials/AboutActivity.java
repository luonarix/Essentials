package dev.local.essentials;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Copyright and licence notice, opened from the main screen footer. */
public class AboutActivity extends ScaledActivity {

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Ui.apply(this);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Theme.BG);

        LinearLayout root = Ui.col(this);
        int pad = dp(Theme.SPACE_16);
        root.setPadding(pad, dp(Theme.SPACE_16), pad, dp(Theme.SPACE_16));

        LinearLayout head = Ui.row(this);
        head.addView(Ui.text(this, "Giấy phép & bản quyền", Theme.TEXT_HEADLINE,
                Theme.TEXT, true), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(Kit.glyphButton(this, "\u00d7", "Đóng",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        finish();
                    }
                }));
        root.addView(head);

        TextView app = Ui.text(this, "Essentials " + version(), Theme.TEXT_BODY,
                Theme.ACCENT, true);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.topMargin = dp(Theme.SPACE_4);
        root.addView(app, ap);
        // Hidden entry point to the component gallery: long-press the version.
        app.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                startActivity(new Intent(AboutActivity.this, DevToolsActivity.class));
                return true;
            }
        });
        app.setContentDescription("Essentials " + version()
                + ". Giữ lâu để mở công cụ đo khung hình.");

        TextView copyright = Ui.text(this,
                "\u00a9 2026 Nguyễn Nhật Minh Hoàng\nAll rights reserved",
                Theme.TEXT_BODY, Theme.TEXT, true);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.topMargin = dp(Theme.SPACE_12);
        root.addView(copyright, cp);

        LinearLayout intro = Kit.card(this);
        intro.addView(body("Mã nguồn và ứng dụng thuộc bản quyền của tác giả. "
                + "Việc công khai mã nguồn không đặt dự án vào phạm vi công cộng và "
                + "không cấp thêm quyền nào ngoài các quyền dưới đây."));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ip.topMargin = dp(Theme.SPACE_12);
        root.addView(intro, ip);

        root.addView(section(R.drawable.ic_secure, "Được phép",
                "Đọc, nghiên cứu và đánh giá mã nguồn.\n"
                        + "\u2022 Cài đặt và dùng bản chính thức, không chỉnh sửa, cho "
                        + "mục đích cá nhân và phi thương mại trên thiết bị của bạn.\n"
                        + "\u2022 Trích dẫn ngắn kèm ghi nguồn khi review hoặc thảo luận."));

        root.addView(section(R.drawable.ic_lock, "Không được phép khi chưa có văn bản "
                + "đồng ý của tác giả",
                "\u2022 Sao chép, đăng lại, phân phối lại mã nguồn hoặc APK, dù chỉ một "
                        + "phần.\n"
                        + "\u2022 Sửa đổi, chuyển thể, port sang nền tảng khác hoặc tạo "
                        + "sản phẩm phái sinh.\n"
                        + "\u2022 Đưa mã nguồn vào project, ứng dụng hay repository khác.\n"
                        + "\u2022 Bán, cho thuê, cấp phép lại hoặc khai thác thương mại "
                        + "dưới bất kỳ hình thức nào.\n"
                        + "\u2022 Xoá hoặc sửa thông báo bản quyền."));

        LinearLayout tail = Kit.card(this);
        tail.addView(body("GitHub cho phép fork repository công khai theo Điều khoản "
                + "dịch vụ của GitHub, nhưng bản fork vẫn phải tuân theo giấy phép này "
                + "và không được phát hành như một sản phẩm riêng, không được phân phối "
                + "hay dùng cho mục đích thương mại."));
        tail.addView(body("Phần mềm được cung cấp \"nguyên trạng\", không kèm bảo hành "
                + "dưới bất kỳ hình thức nào."));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.topMargin = dp(Theme.SPACE_12);
        root.addView(tail, tp);

        TextView close = Kit.primaryButton(this, "Đóng", new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = dp(Theme.SPACE_12);
        root.addView(close, bp);

        sv.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(sv);
        getWindow().setLayout(
                (int) (getResources().getDisplayMetrics().widthPixels * 0.94f),
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    /** A tonal card with an icon heading and its legal body text. */
    private View section(int iconRes, String title, String text) {
        LinearLayout card = Kit.card(this);
        LinearLayout head = Ui.row(this);
        FrameLayout box = new FrameLayout(this);
        box.setBackground(Theme.bg(Theme.ACCENT_SOFT, this, Theme.RADIUS_INNER));
        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        icon.setColorFilter(Theme.ACCENT);
        int s = dp(Theme.SPACE_24);
        box.addView(icon, new FrameLayout.LayoutParams(s, s, Gravity.CENTER));
        head.addView(box, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView t = Ui.text(this, title, Theme.TEXT_BODY, Theme.TEXT, true);
        t.setMaxLines(3);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        hp.leftMargin = dp(Theme.SPACE_12);
        head.addView(t, hp);
        card.addView(head);
        card.addView(body(text));

        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(Theme.SPACE_12);
        card.setLayoutParams(p);
        return card;
    }

    private TextView body(String s) {
        TextView t = Ui.text(this, s, Theme.TEXT_CAPTION, Theme.MUTED, false);
        t.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(Theme.SPACE_8);
        t.setLayoutParams(p);
        return t;
    }

    private String version() {
        try {
            PackageInfo info = getPackageManager()
                    .getPackageInfo(getPackageName(), 0);
            return info.versionName == null ? "" : info.versionName;
        } catch (Exception e) {
            return "";
        }
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }
}
