package dev.local.essentials;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** One search box for every tool, grouped by category, accents ignored. */
public class SearchActivity extends ScaledActivity {

    private EditText input;
    private LinearLayout results;
    private TextView count;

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
        header.addView(Ui.text(this, "Tìm công cụ", Theme.TEXT_HEADLINE,
                Theme.TEXT, true), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(header);

        input = new EditText(this);
        input.setSingleLine(true);
        input.setBackground(Theme.pill(this, Theme.SURFACE));
        input.setTextColor(Theme.TEXT);
        input.setHintTextColor(Theme.MUTED);
        input.setHint("Gõ tên công cụ, ví dụ: đèn, ghi chú...");
        input.setTextSize(Theme.TEXT_BODY);
        input.setMinHeight(Theme.dp(this, 56));
        input.setPadding(Theme.dp(this, Theme.SPACE_16), Theme.dp(this, Theme.SPACE_12),
                Theme.dp(this, Theme.SPACE_16), Theme.dp(this, Theme.SPACE_12));
        input.setContentDescription("Tìm công cụ");
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ip.leftMargin = Theme.dp(this, Theme.SPACE_16);
        ip.rightMargin = Theme.dp(this, Theme.SPACE_16);
        ip.topMargin = Theme.dp(this, Theme.SPACE_8);
        root.addView(input, ip);
        input.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                render(s.toString());
            }
        });

        count = Ui.text(this, "", Theme.TEXT_CAPTION, Theme.MUTED, false);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.leftMargin = Theme.dp(this, Theme.SPACE_16);
        cp.rightMargin = Theme.dp(this, Theme.SPACE_16);
        cp.topMargin = Theme.dp(this, Theme.SPACE_8);
        root.addView(count, cp);

        ScrollView sv = new ScrollView(this);
        results = Ui.col(this);
        int pad = Theme.dp(this, Theme.SPACE_16);
        results.setPadding(pad, Theme.dp(this, Theme.SPACE_4), pad,
                Theme.dp(this, Theme.SPACE_32));
        sv.addView(results, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(sv, Ui.fill(1f));

        setContentView(root);
        Ui.rise(header, 20, Theme.MOTION_BASE);
        Ui.rise(input, 50, Theme.MOTION_BASE);
        render("");
        input.requestFocus();
        input.postDelayed(new Runnable() {
            public void run() {
                try {
                    InputMethodManager imm = (InputMethodManager)
                            getSystemService(INPUT_METHOD_SERVICE);
                    if (imm != null) {
                        imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
                    }
                } catch (Exception ignored) {
                }
            }
        }, 220);
    }

    private void render(String query) {
        if (results == null) return;
        results.removeAllViews();
        String q = fold(query);
        List<Modules.Item> all = Modules.all();

        Map<String, List<Modules.Item>> groups = new LinkedHashMap<>();
        for (int i = 0; i < all.size(); i++) {
            Modules.Item item = all.get(i);
            if (!Modules.enabled(this, item.id)) continue;
            if (!q.isEmpty() && !fold(item.label).contains(q)
                    && !fold(item.id).contains(q)) continue;
            String group = Side.groupOf(item.id);
            List<Modules.Item> bucket = groups.get(group);
            if (bucket == null) {
                bucket = new ArrayList<>();
                groups.put(group, bucket);
            }
            bucket.add(item);
        }

        int shown = 0;
        for (String name : groups.keySet()) {
            List<Modules.Item> bucket = groups.get(name);
            shown += bucket.size();
            results.addView(Kit.sectionTitle(this, name));
            LinearLayout card = Kit.card(this);
            card.setPadding(Theme.dp(this, Theme.SPACE_8),
                    Theme.dp(this, Theme.SPACE_8), Theme.dp(this, Theme.SPACE_8),
                    Theme.dp(this, Theme.SPACE_8));
            for (int i = 0; i < bucket.size(); i++) {
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) p.topMargin = Theme.dp(this, Theme.SPACE_8);
                card.addView(row(bucket.get(i)), p);
            }
            results.addView(card);
        }

        if (shown == 0) {
            results.addView(Kit.emptyState(this, R.drawable.ic_quick,
                    "Không tìm thấy công cụ", "Thử từ khoá khác hoặc bật thêm công cụ"));
        }
        count.setText(shown == 0 ? "Không có kết quả" : shown + " công cụ");
        Ui.stagger(results, 20, 14);
    }

    private View row(final Modules.Item item) {
        LinearLayout r = Kit.listRow(this, item.icon, item.label, null, null);
        r.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openTool(item.id);
            }
        });
        Ui.press(r, 0.98f);
        return r;
    }

    private void openTool(String id) {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Cấp quyền \"Hiển thị trên ứng dụng khác\" rồi thử lại",
                    Toast.LENGTH_SHORT).show();
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception ignored) {
            }
            return;
        }
        Side.setOn(this, true);
        SidebarService.requestTool(this, id);
        finish();
    }

    private static String fold(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        n = n.replace('đ', 'd').replace('Đ', 'D');
        return n.toLowerCase(Locale.ROOT).trim();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (input != null) {
            input.setText("");
            render("");
        }
    }
}
