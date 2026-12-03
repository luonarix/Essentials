package dev.local.essentials;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Hidden developer screen: long-press the version in the licence screen.
 * Holds the frame profiler and a shortcut to the component gallery.
 */
public class DevToolsActivity extends ScaledActivity {

    private TextView summary;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        public void run() {
            if (summary != null && FrameMeter.enabled()) {
                summary.setText(FrameMeter.report());
                handler.postDelayed(this, 1000);
            }
        }
    };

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
        header.addView(Ui.text(this, "Đo khung hình", Theme.TEXT_HEADLINE,
                Theme.TEXT, true), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(header);

        ScrollView sv = new ScrollView(this);
        LinearLayout body = Ui.col(this);
        int pad = Theme.dp(this, Theme.SPACE_16);
        body.setPadding(pad, 0, pad, Theme.dp(this, Theme.SPACE_32));
        sv.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(sv, Ui.fill(1f));

        body.addView(Kit.toggleRow(this, R.drawable.ic_timer, "Bật đo khung hình",
                "Chạy nền khi bạn thao tác, không thêm hiệu ứng", FrameMeter.enabled(),
                new Kit.OnChecked() {
                    public void onCheckedChanged(boolean checked) {
                        FrameMeter.setEnabled(DevToolsActivity.this, checked);
                        startWatching();
                        summary.setText(FrameMeter.report());
                    }
                }));

        body.addView(Kit.sectionTitle(this, "Kịch bản"));
        body.addView(bodyText("Mở/đóng dock · mở rồi đóng 3 tab liên tiếp · "
                + "thu rồi mở tay nắm · vào/ra màn Bấm giờ · xoay màn hình. "
                + "Lặp mỗi thao tác 10 lần để lấy mẫu."));

        body.addView(Kit.sectionTitle(this, "Số liệu"));
        summary = Ui.text(this, FrameMeter.report(), Theme.TEXT_CAPTION,
                Theme.TEXT, false);
        summary.setLineSpacing(Theme.dp(this, 2), 1f);
        summary.setTextIsSelectable(true);
        body.addView(summary);

        LinearLayout actions = Ui.row(this);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ap.topMargin = Theme.dp(this, Theme.SPACE_12);
        actions.addView(Kit.primaryButton(this, "Xuất báo cáo", new View.OnClickListener() {
            public void onClick(View v) {
                String path = FrameMeter.export();
                if (path.isEmpty()) {
                    Notify.show(DevToolsActivity.this, "Không ghi được tệp");
                } else {
                    Notify.longShow(DevToolsActivity.this, "Đã ghi " + path);
                }
            }
        }), ap);

        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        gp.leftMargin = Theme.dp(this, Theme.SPACE_8);
        gp.topMargin = Theme.dp(this, Theme.SPACE_12);
        actions.addView(Kit.tonalButton(this, "Thành phần", new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(DevToolsActivity.this, GalleryActivity.class));
            }
        }), gp);
        body.addView(actions);

        body.addView(Kit.sectionTitle(this, "Ghi chú"));
        body.addView(bodyText("Số liệu chỉ có nghĩa khi đo trên máy thật, cùng một "
                + "thiết bị cho cả trước và sau. Báo cáo ghi kèm tên máy, độ phân "
                + "giải và tần số quét."));

        setContentView(root);
    }

    private TextView bodyText(String s) {
        TextView t = Ui.text(this, s, Theme.TEXT_CAPTION, Theme.MUTED, false);
        t.setLineSpacing(Theme.dp(this, 3), 1f);
        t.setGravity(Gravity.START);
        return t;
    }

    private void startWatching() {
        handler.removeCallbacks(refresh);
        if (FrameMeter.enabled()) handler.postDelayed(refresh, 1000);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (summary != null) summary.setText(FrameMeter.report());
        startWatching();
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(refresh);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(refresh);
        super.onDestroy();
    }
}
