package dev.local.essentials;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Window;
import android.view.WindowInsetsController;
import android.view.WindowManager;

/**
 * Central token layer for the "Tonal Surfaces" design.
 *
 * <p>Every visible value used by a screen or by a floating window comes from
 * here: colours (light/dark, optional wallpaper accent), spacing, corner radii,
 * type sizes and motion durations. {@link Ui} stays as a compatibility layer
 * that forwards to this class, so older call sites keep working while the
 * screens migrate to {@link Kit}.</p>
 */
final class Theme {

    // ------------------------------------------------------------ palette

    static int BG = 0xFF0B0E13;
    static int SURFACE = 0xFF141A22;
    static int SURFACE_HI = 0xFF1D2531;
    static int SURFACE_HIGHEST = 0xFF283240;
    static int TEXT = 0xFFE9EEF7;
    static int MUTED = 0xFFA6B0C2;
    static int ACCENT = 0xFF6E9BFF;
    static int ACCENT_SOFT = 0xFF1D2A44;
    static int ON_ACCENT = 0xFF0B1020;
    static int TONAL = 0xFF1D2531;
    static int OUTLINE = 0xFF2A3341;
    static int GOOD = 0xFF7BE3A6;
    static int WARN = 0xFFFFC069;
    static int INFO = 0xFF63D8E6;
    static int DANGER = 0xFFFF9A9A;

    static boolean NIGHT = true;

    /** Per-group accents: blue, green, amber, teal, purple, red. */
    static int GROUP_BLUE = 0xFF6E9BFF;
    static int GROUP_GREEN = 0xFF6FE3A1;
    static int GROUP_AMBER = 0xFFFFC069;
    static int GROUP_TEAL = 0xFF4FD1C5;
    static int GROUP_PURPLE = 0xFFC39BFF;
    static int GROUP_RED = 0xFFFF8FA3;

    /** New preference file; the old app preferences are never touched. */
    static final String PREF = "essentials_ui";
    static final String KEY_DYNAMIC_ACCENT = "dynamic_accent";

    // ------------------------------------------------------------ tokens

    /** Spacing scale, in dp. */
    static final int SPACE_4 = 4;
    static final int SPACE_8 = 8;
    static final int SPACE_12 = 12;
    static final int SPACE_16 = 16;
    static final int SPACE_24 = 24;
    static final int SPACE_32 = 32;

    /** Shape scale, in dp. */
    static final int RADIUS_CARD = 28;
    static final int RADIUS_INNER = 16;
    /** Any large value: GradientDrawable clamps it to half the shorter side. */
    static final int RADIUS_PILL = 999;

    /** Background-only opacity of the floating sidebar and its tool tabs. */
    static final float PANEL_ALPHA = 0.8f;

    /** Dock tab column width range, in dp. */
    static final int TAB_MIN_WIDTH = 180;
    static final int TAB_MAX_WIDTH = 304;

    /** Type scale, in sp. */
    static final float TEXT_CAPTION = 12f;
    static final float TEXT_BODY = 14f;
    static final float TEXT_TITLE = 18f;
    static final float TEXT_HEADLINE = 20f;
    static final float TEXT_HERO = 28f;
    static final float TEXT_GLYPH = 26f;
    static final float TEXT_DISPLAY = 56f;

    /** Motion tokens, in ms. */
    static final int MOTION_FAST = 100;
    static final int MOTION_BASE = 220;
    static final int MOTION_SLOW = 320;

    /** Minimum touch target, in dp. */
    static final int TOUCH_MIN = 48;

    /** Distance every "rise" animation travels, in dp. */
    static final float RISE_DP = 14f;

    private Theme() {}

    // ------------------------------------------------------------ apply

    /** Recomputes the palette for the current configuration and accent setting. */
    static void apply(Context c) {
        if (c == null) return;
        int mode = c.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        apply(c, mode == Configuration.UI_MODE_NIGHT_YES);
    }

    /** Forces a palette, used by the hidden component gallery's light/dark preview. */
    static void applyPreview(Context c, boolean night) {
        if (c == null) return;
        apply(c, night);
    }

    private static void apply(Context c, boolean night) {
        NIGHT = night;

        if (NIGHT) {
            BG = 0xFF0B0E13;
            SURFACE = 0xFF141A22;
            SURFACE_HI = 0xFF1D2531;
            SURFACE_HIGHEST = 0xFF283240;
            TEXT = 0xFFE9EEF7;
            MUTED = 0xFFA6B0C2;
            ACCENT = 0xFF6E9BFF;
            GOOD = 0xFF7BE3A6;
            WARN = 0xFFFFC069;
            INFO = 0xFF63D8E6;
            DANGER = 0xFFFF9A9A;
        } else {
            BG = 0xFFF2F5FA;
            SURFACE = 0xFFFFFFFF;
            SURFACE_HI = 0xFFE8EEF8;
            SURFACE_HIGHEST = 0xFFDCE5F3;
            TEXT = 0xFF121821;
            MUTED = 0xFF4E5A6E;
            ACCENT = 0xFF2E5FCC;
            GOOD = 0xFF0C6B42;
            WARN = 0xFF875200;
            INFO = 0xFF00636F;
            DANGER = 0xFFB3261E;
        }

        if (Build.VERSION.SDK_INT >= 31 && dynamicEnabled(c)) {
            int accentId = NIGHT ? android.R.color.system_accent1_300
                    : android.R.color.system_accent1_600;
            int neutralId = NIGHT ? android.R.color.system_neutral1_900
                    : android.R.color.system_neutral1_100;
            try {
                int picked = c.getResources().getColor(accentId, c.getTheme());
                ACCENT = ensureContrast(picked, SURFACE, 4.5f);
                int neutral = c.getResources().getColor(neutralId, c.getTheme());
                SURFACE = mix(neutral, SURFACE, NIGHT ? 0.22f : 0.10f);
                SURFACE_HI = mix(neutral, SURFACE_HI, NIGHT ? 0.18f : 0.08f);
            } catch (Exception ignored) {
            }
        }

        MUTED = ensureContrast(MUTED, SURFACE_HI, 4.5f);
        // Group accents keep at least 3:1 against the card they sit on and
        // 4.5:1 when the same colour is used for a section title.
        GROUP_BLUE = ensureContrast(NIGHT ? 0xFF6E9BFF : 0xFF2456B8, SURFACE, 3.2f);
        GROUP_GREEN = ensureContrast(NIGHT ? 0xFF6FE3A1 : 0xFF1E7A4C, SURFACE, 3.2f);
        GROUP_AMBER = ensureContrast(NIGHT ? 0xFFFFC069 : 0xFF8A5300, SURFACE, 3.2f);
        GROUP_TEAL = ensureContrast(NIGHT ? 0xFF4FD1C5 : 0xFF0F6B63, SURFACE, 3.2f);
        GROUP_PURPLE = ensureContrast(NIGHT ? 0xFFC39BFF : 0xFF6B3FA0, SURFACE, 3.2f);
        GROUP_RED = ensureContrast(NIGHT ? 0xFFFF8FA3 : 0xFFA3243B, SURFACE, 3.2f);
        ACCENT_SOFT = mix(ACCENT, SURFACE, NIGHT ? 0.18f : 0.12f);
        TONAL = mix(ACCENT, SURFACE, NIGHT ? 0.10f : 0.07f);
        OUTLINE = mix(TEXT, SURFACE, NIGHT ? 0.12f : 0.16f);
        ON_ACCENT = betterTextOn(ACCENT);
        syncLegacy();
    }

    /** Pushes the palette into the compatibility layer used by old call sites. */
    private static void syncLegacy() {
        Ui.BG = BG;
        Ui.SURFACE = SURFACE;
        Ui.SURFACE_HI = SURFACE_HI;
        Ui.SURFACE_HIGHEST = SURFACE_HIGHEST;
        Ui.TEXT = TEXT;
        Ui.MUTED = MUTED;
        Ui.ACCENT = ACCENT;
        Ui.ACCENT_SOFT = ACCENT_SOFT;
        Ui.ON_ACCENT = ON_ACCENT;
        Ui.TONAL = TONAL;
        Ui.GOOD = GOOD;
        Ui.WARN = WARN;
        Ui.INFO = INFO;
        Ui.DANGER = DANGER;
        Ui.setNight(NIGHT);
    }

    static boolean isNight() {
        return NIGHT;
    }

    /**
     * True when the user allowed wallpaper colours (Android 12+), default on.
     * Stored in the new "essentials_ui" file so old keys stay untouched.
     */
    static boolean dynamicEnabled(Context c) {
        if (c == null) return false;
        SharedPreferences sp = c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        return sp.getBoolean(KEY_DYNAMIC_ACCENT, true);
    }

    static void setDynamicEnabled(Context c, boolean on) {
        if (c == null) return;
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_DYNAMIC_ACCENT, on).apply();
    }

    /** Palette + system bars. Call once per activity, before inflating UI. */
    static void applyWindow(Activity a) {
        if (a == null) return;
        apply(a);
        Window w = a.getWindow();
        try {
            w.setStatusBarColor(BG);
            w.setNavigationBarColor(BG);
        } catch (Exception ignored) {
        }
        int bars = 0;
        if (!NIGHT) {
            bars = android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) {
                bars |= android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
        }
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                WindowInsetsController ctl = w.getInsetsController();
                if (ctl != null) {
                    int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                    ctl.setSystemBarsAppearance(NIGHT ? 0 : mask, mask);
                }
            } else {
                w.getDecorView().setSystemUiVisibility(bars);
            }
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------ blur

    /** True when the platform can blur what sits behind an overlay window. */
    static boolean blurAvailable(Context c) {
        if (Build.VERSION.SDK_INT < 31 || c == null) return false;
        try {
            WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
            return wm != null && wm.isCrossWindowBlurEnabled();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Adds blur behind an overlay when supported. Surfaces stay opaque, so the
     * fallback on older APIs or with reduced effects is visually identical.
     */
    static void blurBehind(Context c, WindowManager.LayoutParams p) {
        if (p == null || !blurAvailable(c) || !Ui.motionEnabled(c)) return;
        try {
            p.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
            p.setBlurBehindRadius(dp(c, 24));
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------ shapes

    static GradientDrawable bg(int color, Context c, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(c, radius));
        return d;
    }

    /** Large tonal card: opaque fill with a hairline frame. */
    static GradientDrawable card(Context c) {
        GradientDrawable d = bg(SURFACE, c, RADIUS_CARD);
        d.setStroke(Math.max(1, dp(c, 1f)), OUTLINE);
        return d;
    }

    static GradientDrawable card(Context c, int color) {
        return bg(color, c, RADIUS_CARD);
    }

    /** Element inside a card: opaque tonal, 16dp corners. */
    static GradientDrawable inner(Context c) {
        return bg(SURFACE_HI, c, RADIUS_INNER);
    }

    static GradientDrawable inner(Context c, int color) {
        return bg(color, c, RADIUS_INNER);
    }

    static GradientDrawable pill(Context c, int color) {
        return bg(color, c, RADIUS_PILL);
    }

    // ------------------------------------------------------------ colour math

    /** Accent colour for a tool group, falling back to the main accent. */
    static int groupColor(String group) {
        if (group == null) return ACCENT;
        if ("Chụp & ghi".equals(group)) return GROUP_BLUE;
        if ("Âm thanh".equals(group)) return GROUP_GREEN;
        if ("Màn hình".equals(group)) return GROUP_AMBER;
        if ("Hẹn giờ & đếm".equals(group)) return GROUP_TEAL;
        if ("Văn bản & mã".equals(group)) return GROUP_PURPLE;
        if ("Nâng cao".equals(group)) return GROUP_RED;
        return ACCENT;
    }

    /** Light tonal wash behind a group icon: mostly the card surface. */
    static int groupSoft(int color) {
        return mix(color, SURFACE, NIGHT ? 0.18f : 0.12f);
    }

    /** Thin frame around a tool card, derived from its group colour. */
    static int groupOutline(int color) {
        return mix(color, SURFACE, NIGHT ? 0.46f : 0.38f);
    }

    /** Same colour with a new alpha, used for background-only translucency. */
    static int withAlpha(int color, float alpha) {
        int a = Math.round(Math.max(0f, Math.min(1f, alpha)) * 255f);
        return (color & 0x00FFFFFF) | (a << 24);
    }

    /** The group colour adjusted for text on the page background. */
    static int groupInk(String group) {
        return ensureContrast(groupColor(group), BG, 4.5f);
    }

    /** Minimum touch size in px, floored to 44dp of the original density. */
    static int touch(Context c) {
        return dp(c, UiScale.touchDp(c));
    }

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static int mix(int fg, int bg, float f) {
        int a = Math.round(((fg >>> 24) & 0xFF) * f + ((bg >>> 24) & 0xFF) * (1f - f));
        int r = Math.round(((fg >>> 16) & 0xFF) * f + ((bg >>> 16) & 0xFF) * (1f - f));
        int g = Math.round(((fg >>> 8) & 0xFF) * f + ((bg >>> 8) & 0xFF) * (1f - f));
        int b = Math.round((fg & 0xFF) * f + (bg & 0xFF) * (1f - f));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static float channel(int c) {
        float v = c / 255f;
        return v <= 0.03928f ? v / 12.92f : (float) Math.pow((v + 0.055) / 1.055, 2.4);
    }

    static float luminance(int color) {
        return 0.2126f * channel((color >>> 16) & 0xFF)
                + 0.7152f * channel((color >>> 8) & 0xFF)
                + 0.0722f * channel(color & 0xFF);
    }

    static float contrast(int a, int b) {
        float la = luminance(a);
        float lb = luminance(b);
        float hi = Math.max(la, lb);
        float lo = Math.min(la, lb);
        return (hi + 0.05f) / (lo + 0.05f);
    }

    /** Pushes {@code fg} toward black/white until it reaches {@code min}. */
    static int ensureContrast(int fg, int bg, float min) {
        if (contrast(fg, bg) >= min) return fg;
        int target = luminance(bg) > 0.45f ? 0xFF000000 : 0xFFFFFFFF;
        int out = fg;
        for (int i = 1; i <= 20; i++) {
            out = mix(target, fg, i / 20f);
            if (contrast(out, bg) >= min) return out;
        }
        return target;
    }

    /** Highest-contrast text colour for a filled accent surface. */
    static int betterTextOn(int bg) {
        return contrast(0xFFFFFFFF, bg) >= contrast(0xFF0B1020, bg)
                ? 0xFFFFFFFF : 0xFF0B1020;
    }
}
