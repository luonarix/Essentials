package dev.local.essentials;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Sidebar state: which actions are shown, and whether the bar is on. */
final class Side {

    static final String PREF = "sidebar";
    static final String KEY_ITEMS = "items";
    /** Full editor order, including tools that are currently switched off. */
    static final String KEY_ORDER = "order_all";
    static final String KEY_ON = "on";
    static final String KEY_POS = "pos";

    /** id -> label, in the order they appear in the editor */
    static final String[] BUILTIN = {
            "#torch", "#notes", "#timer", "#convert", "#shot", "#volume",
            "#hud", "#ringer", "#caffeine", "#color", "#lock",
            "#ruler", "#tally", "#clip", "#black", "#qr",
            "#crosshair", "#timers", "#brightness", "#rotate", "#dnd",
            "#autoclick", "#secure", "#battery", "#refimage", "#side",
            "#sticky", "#menu"
    };

    static final String[] LABELS = {
            "Đèn pin", "Ghi chú", "Bấm giờ", "Quy đổi",
            "Chụp màn hình", "Âm lượng", "HUD hiệu năng",
            "Chuông / Rung / Im", "Giữ sáng màn hình", "Soi màu & lấy mã Hex",
            "Khoá cảm ứng",
            "Thước đo & lưới", "Bộ đếm", "Clipboard & đoạn mẫu",
            "Màn hình đen", "Mã QR offline", "Tâm ngắm ảo", "Đa hẹn giờ",
            "Khoá độ sáng", "Khoá xoay màn hình", "Không làm phiền",
            "Tự động chạm", "Tạo mật khẩu", "Cảnh báo pin",
            "Ảnh tham chiếu nổi", "Đổi bên thanh bên", "Bảng nháp ghim",
            "Menu đầy đủ"
    };

    /** One line of help for each builtin tool, in the same order as BUILTIN. */
    static final String[] DESCS = {
            "Bật tắt đèn flash nhanh", "Ghi chú nhanh trên toàn màn hình",
            "Bấm giờ và ghi lap", "Độ dài, khối lượng, nhiệt độ",
            "Chụp toàn màn hình hoặc chọn vùng", "Chỉnh âm lượng và chuông",
            "CPU, FPS, RAM và nhiệt độ", "Chuông, rung hoặc im lặng",
            "Giữ màn hình luôn sáng", "Soi màu và lấy mã Hex",
            "Khoá cảm ứng toàn màn hình", "Thước đo và lưới chia",
            "Bộ đếm nhiều ô", "Lịch sử clipboard và mẫu",
            "Phủ màn hình đen", "Tạo mã QR offline",
            "Tâm ngắm trên mọi ứng dụng", "Bốn hẹn giờ song song",
            "Khoá độ sáng màn hình", "Khoá xoay màn hình",
            "Bật chế độ không làm phiền", "Tự động chạm một điểm",
            "Tạo mật khẩu mạnh", "Cảnh báo ngưỡng pin",
            "Ghim ảnh tham chiếu nổi", "Sửa thanh bên",
            "Tờ giấy nháp nổi", "Mở menu công cụ"
    };

    /** Short description for a tool id, or an empty string. */
    static String descOf(String id) {
        for (int i = 0; i < BUILTIN.length; i++) {
            if (BUILTIN[i].equals(id)) return DESCS[i];
        }
        return "";
    }


    /** Tool groups used by the home screen and search, in display order. */
    static final String[] GROUP_NAMES = {
            "Chụp & ghi", "Âm thanh", "Màn hình", "Hẹn giờ & đếm",
            "Văn bản & mã", "Nâng cao"
    };

    static final String[][] GROUP_IDS = {
            {"#shot", "#ruler", "#color", "#black", "#refimage"},
            {"#volume", "#ringer", "#dnd"},
            {"#caffeine", "#brightness", "#rotate", "#hud", "#crosshair"},
            {"#timers", "#tally"},
            {"#clip", "#qr", "#secure", "#sticky"},
            {"#lock", "#autoclick", "#battery", "#side"}
    };

    /** Group label for a tool id, or "Khác" when it is not in a group. */
    static String groupOf(String id) {
        for (int i = 0; i < GROUP_IDS.length; i++) {
            for (int j = 0; j < GROUP_IDS[i].length; j++) {
                if (GROUP_IDS[i][j].equals(id)) return GROUP_NAMES[i];
            }
        }
        return "Khác";
    }

    private Side() {}

    /** The saved switch state, in no particular order of its own. */
    private static List<String> rawItems(Context c) {
        String raw = read(c, KEY_ITEMS);
        if (raw == null) {
            return new ArrayList<>(Arrays.asList("#torch", "#notes",
                    "#timer", "#convert", "#shot", "#volume", "#hud",
                    "#ringer", "#caffeine", "#color", "#lock",
                    "#ruler", "#tally", "#clip", "#black", "#qr",
                    "#crosshair", "#timers", "#brightness", "#rotate", "#dnd",
                    "#autoclick", "#secure", "#battery", "#refimage", "#side",
                    "#sticky"));
        }
        List<String> out = new ArrayList<>();
        for (String s : raw.split(",")) {
            if (!s.trim().isEmpty()) out.add(s.trim());
        }
        return out;
    }

    /**
     * Editor order: every tool, switched on or off, in the order the user
     * arranged. Missing tools are appended and ids that no longer exist are
     * dropped, so an old save always opens as a complete list.
     */
    static List<String> order(Context c) {
        List<String> active = rawItems(c);
        List<String> out = new ArrayList<>();
        String raw = read(c, KEY_ORDER);
        if (raw != null) {
            for (String id : raw.split(",")) {
                id = id.trim();
                if (id.isEmpty() || !keepId(id) || out.contains(id)) continue;
                out.add(id);
            }
        } else {
            for (String id : active) {
                if (keepId(id) && !out.contains(id)) out.add(id);
            }
        }
        for (String id : active) {
            if (keepId(id) && !out.contains(id)) out.add(id);
        }
        for (String id : BUILTIN) {
            if (!out.contains(id)) out.add(id);
        }
        StringBuilder sb = new StringBuilder();
        for (String id : out) {
            if (sb.length() > 0) sb.append(',');
            sb.append(id);
        }
        if (raw == null || !sb.toString().equals(raw)) {
            write(c, KEY_ORDER, out);
        }
        return out;
    }

    /** Tools that are switched on, in editor order. */
    static List<String> items(Context c) {
        return items(c, order(c));
    }

    /** Same, when the caller already read the full order. */
    static List<String> items(Context c, List<String> order) {
        List<String> active = rawItems(c);
        List<String> out = new ArrayList<>();
        for (String id : order) {
            if (active.contains(id)) out.add(id);
        }
        for (String id : active) {
            if (keepId(id) && !out.contains(id)) out.add(id);
        }
        return out;
    }

    /**
     * Saves a new active list. Items that are not in {@code ids} keep their
     * slot in the editor order as switched-off rows, while a reordered list
     * slides into those slots.
     */
    static void setItems(Context c, List<String> ids) {
        List<String> wanted = new ArrayList<>();
        for (String id : ids) {
            if (keepId(id) && !wanted.contains(id)) wanted.add(id);
        }
        List<String> old = new ArrayList<>();
        String raw = read(c, KEY_ORDER);
        if (raw != null) {
            for (String id : raw.split(",")) {
                id = id.trim();
                if (keepId(id) && !old.contains(id)) old.add(id);
            }
        }
        List<String> next = new ArrayList<>();
        int w = 0;
        for (String id : old) {
            if (wanted.contains(id)) {
                if (w < wanted.size()) next.add(wanted.get(w++));
                else next.add(id);
            } else {
                next.add(id);
            }
        }
        while (w < wanted.size()) next.add(wanted.get(w++));
        for (String id : BUILTIN) {
            if (!next.contains(id)) next.add(id);
        }
        write(c, KEY_ORDER, next);
        write(c, KEY_ITEMS, ids);
    }

    static boolean has(Context c, String id) {
        return items(c).contains(id);
    }

    static void toggle(Context c, String id) {
        setEnabled(c, id, !has(c, id));
    }

    /**
     * Switches one tool on or off without moving it: a tool that is switched
     * back on returns at its saved place in the editor.
     */
    static void setEnabled(Context c, String id, boolean on) {
        List<String> active = rawItems(c);
        if (on) {
            if (!active.contains(id)) active.add(id);
        } else {
            active.remove(id);
        }
        write(c, KEY_ITEMS, active);
        // Read the order only after the active set is saved, so a new id is
        // appended and an existing id keeps its old slot.
        if (on) order(c);
    }

    /** Moves a tool to a new index in the editor order. */
    static boolean moveInOrder(Context c, String id, int to) {
        List<String> order = order(c);
        int from = order.indexOf(id);
        if (from < 0) return false;
        to = Math.max(0, Math.min(order.size() - 1, to));
        if (to == from) return false;
        order.remove(from);
        order.add(to, id);
        write(c, KEY_ORDER, order);
        return true;
    }

    private static String read(Context c, String key) {
        try {
            return c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                    .getString(key, null);
        } catch (ClassCastException e) {
            return null;
        }
    }

    private static void write(Context c, String key, List<String> ids) {
        StringBuilder sb = new StringBuilder();
        for (String id : ids) {
            if (sb.length() > 0) sb.append(',');
            sb.append(id);
        }
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit().putString(key, sb.toString()).apply();
    }

    /**
     * One-time migration of saved item lists: "#capture" (v5.0) becomes "#shot",
     * the removed "#record" is dropped, and "#shot" is appended if missing.
     */
    static void ensureCaptureTools(Context c) {
        SharedPreferences sp = c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        if (sp.getInt("capture_tools", 0) >= 3) return;
        List<String> ids = items(c);
        int legacy = ids.indexOf("#capture");
        if (legacy >= 0) {
            ids.remove(legacy);
            ids.add(legacy, "#shot");
        }
        ids.remove("#record");
        if (!ids.contains("#shot")) ids.add("#shot");
        setItems(c, ids);
        sp.edit().putInt("capture_tools", 3).apply();
    }

    /** Adds the volume button once for lists saved before v5.2. */
    static void ensureVolume(Context c) {
        SharedPreferences sp = c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        if (sp.getBoolean("volume_added", false)) return;
        List<String> ids = items(c);
        if (!ids.contains("#volume")) ids.add("#volume");
        setItems(c, ids);
        sp.edit().putBoolean("volume_added", true).apply();
    }

    /** Adds the performance HUD button once for lists saved before v5.3. */
    static void ensureHud(Context c) {
        SharedPreferences sp = c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        if (sp.getBoolean("hud_added", false)) return;
        List<String> ids = items(c);
        if (!ids.contains("#hud")) ids.add("#hud");
        setItems(c, ids);
        sp.edit().putBoolean("hud_added", true).apply();
    }

    /** Maps a tool that was folded into another one, or returns id unchanged. */
    private static String fold(String id) {
        if ("#quicknote".equals(id)) return "#notes";
        if ("#toasttimer".equals(id)) return "#timers";
        if ("#farm".equals(id)) return "#tally";
        return id;
    }

    /** A tool id we still ship, or a user shortcut ("app:"). */
    private static boolean keepId(String id) {
        return isBuiltin(id) || id.startsWith("app:");
    }

    /**
     * One-time clean-up for the 1.4.0 tool list: folded ids are remapped,
     * removed ids are dropped, and user shortcuts ("app:...") are always kept.
     */
    static void ensureTrim140(Context c) {
        SharedPreferences sp = c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        if (sp.getBoolean("trim_140", false)) return;
        trim140(c);
        sp.edit().putBoolean("trim_140", true).apply();
    }

    /** Runs the 1.4.0 clean-up again, e.g. after restoring an older backup. */
    static void reapplyTrim140(Context c) {
        trim140(c);
    }

    private static void trim140(Context c) {
        SharedPreferences sp = c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        List<String> ids = items(c);
        List<String> next = new ArrayList<>();
        for (String id : ids) {
            String mapped = fold(id);
            if (!keepId(mapped) || next.contains(mapped)) continue;
            next.add(mapped);
        }
        if (!ids.equals(next)) setItems(c, next);

        SharedPreferences fp = c.getSharedPreferences(Modules.PREF, Context.MODE_PRIVATE);
        for (String key : new String[]{Modules.KEY_DISABLED, Modules.KEY_PINNED}) {
            String raw = fp.getString(key, "");
            List<String> kept = new ArrayList<>();
            for (String s : raw.split(",")) {
                String id = fold(s.trim());
                if (id.isEmpty() || !keepId(id) || kept.contains(id)) continue;
                kept.add(id);
            }
            StringBuilder sb = new StringBuilder();
            for (String id : kept) {
                if (sb.length() > 0) sb.append(',');
                sb.append(id);
            }
            if (!raw.equals(sb.toString())) fp.edit().putString(key, sb.toString()).apply();
        }

        // Carry the old single tally into the first free counter slot instead
        // of dropping it when the farm counter already had a value.
        int tally = sp.getInt("tally", 0);
        if (tally > 0) {
            SharedPreferences farm = c.getSharedPreferences("farm", Context.MODE_PRIVATE);
            for (int i = 0; i < 3; i++) {
                if (farm.getInt("val" + i, 0) != 0) continue;
                farm.edit().putInt("val" + i, tally).apply();
                break;
            }
        }
        if (tally != 0) sp.edit().remove("tally").apply();

        // Keep the old quick-reminder text in the merged multi-timer.
        if (timerNote(c).isEmpty()) {
            String oldText = c.getSharedPreferences("reminder", Context.MODE_PRIVATE)
                    .getString("text", "");
            if (!oldText.trim().isEmpty()) setTimerNote(c, oldText);
        }
    }

    static boolean isBuiltin(String id) {
        for (String item : BUILTIN) if (item.equals(id)) return true;
        return false;
    }

    /** True when the handle and dock sit on the left screen edge. */
    static boolean sidebarLeft(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getBoolean("left", false);
    }

    static void setSidebarLeft(Context c, boolean left) {
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putBoolean("left", left).apply();
    }

    /** Default countdown lengths for the four multi-timer slots, in minutes. */
    private static final int[] TIMER_DEFAULTS = {5, 10, 15, 30};

    static int timerMinutes(Context c, int index) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getInt("timer_min_" + index,
                        TIMER_DEFAULTS[index % TIMER_DEFAULTS.length]);
    }

    static void setTimerMinutes(Context c, int index, int minutes) {
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putInt("timer_min_" + index, Math.max(1, minutes)).apply();
    }

    static String timerNote(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getString("timer_note", "");
    }

    static void setTimerNote(Context c, String text) {
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putString("timer_note", text == null ? "" : text).apply();
    }

    static boolean caffeineOn(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getBoolean("caffeine", false);
    }

    static void setCaffeineOn(Context c, boolean on) {
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putBoolean("caffeine", on).apply();
    }

    static boolean hudOn(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean("hud", false);
    }

    static void setHudOn(Context c, boolean on) {
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putBoolean("hud", on).apply();
    }

    static boolean hudCompact(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getBoolean("hud_compact", false);
    }

    static void setHudCompact(Context c, boolean compact) {
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putBoolean("hud_compact", compact).apply();
    }

    static int hudX(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt("hud_x", -1);
    }

    static int hudY(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt("hud_y", -1);
    }

    static void setHudPos(Context c, int x, int y) {
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putInt("hud_x", x).putInt("hud_y", y).apply();
    }

    static boolean on(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(KEY_ON, false);
    }

    static void setOn(Context c, boolean on) {
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, on).apply();
    }

    static int pos(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt(KEY_POS, -1);
    }

    static void setPos(Context c, int y) {
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putInt(KEY_POS, y).apply();
    }

    static String labelOf(String id) {
        for (int i = 0; i < BUILTIN.length; i++) {
            if (BUILTIN[i].equals(id)) return LABELS[i];
        }
        return id;
    }
}
