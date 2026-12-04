package dev.local.essentials;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

/**
 * Global UI scale. The whole interface (activities and every floating window)
 * is laid out at a density smaller than the system one; dp, sp, vector icons
 * and WindowManager dp maths then shrink together because they all read the
 * same wrapped context.
 *
 * <p>The final factor is the user slider value (0.60–1.00) times a device
 * factor derived from the smallest screen width, so small phones do not get
 * too tiny and tablets do not stay too large.</p>
 */
final class UiScale {

    static final String KEY = "scale";
    static final float MIN = 0.60f;
    static final float MAX = 1.00f;
    static final float DEFAULT = 0.75f;
    static final float STEP = 0.05f;

    /** Smallest readable type token: 12sp caption must stay >= 11sp. */
    private static final float MIN_TEXT_RATIO = 11f / 12f;

    private UiScale() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(Theme.PREF, Context.MODE_PRIVATE);
    }

    static float user(Context c) {
        float v;
        try {
            v = prefs(c).getFloat(KEY, DEFAULT);
        } catch (ClassCastException e) {
            // A restored backup may have stored the slider as another type.
            v = DEFAULT;
        }
        return clamp(v, MIN, MAX);
    }

    static void setUser(Context c, float value) {
        float snapped = Math.round(value / STEP) * STEP;
        prefs(c).edit().putFloat(KEY, clamp(snapped, MIN, MAX)).apply();
    }

    /** Device factor from the official smallest-width bucket. */
    static float deviceFactor(Context c) {
        Configuration cfg = c.getResources().getConfiguration();
        int sw = cfg.smallestScreenWidthDp;
        if (sw <= 0) {
            android.util.DisplayMetrics m = c.getResources().getDisplayMetrics();
            sw = Math.round(Math.min(m.widthPixels, m.heightPixels) / m.density);
        }
        return clamp(sw / 360f, 0.9f, 1.15f);
    }

    /** Final factor applied to density. */
    static float factor(Context c) {
        return clamp(user(c) * deviceFactor(c), 0.5f, 1.2f);
    }

    /**
     * Wraps a component context with the scaled configuration. Called from
     * attachBaseContext exactly once per Activity/Service.
     */
    static Context wrap(Context base) {
        try {
            Configuration cfg = new Configuration(base.getResources().getConfiguration());
            float f = factor(base);
            cfg.densityDpi = Math.max(72, Math.round(cfg.densityDpi * f));
            // Keep the smallest token readable: compensate the font scale when
            // the density shrinks past the 11sp floor, instead of shrinking text
            // into illegibility. Only type is compensated; spacing stays scaled.
            if (f < MIN_TEXT_RATIO) {
                cfg.fontScale = cfg.fontScale * (MIN_TEXT_RATIO / f);
            }
            return base.createConfigurationContext(cfg);
        } catch (Throwable t) {
            return base;
        }
    }

    /** Density ratio currently applied to this (already wrapped) context. */
    static float applied(Context c) {
        if (c == null) return 1f;
        int scaled = c.getResources().getDisplayMetrics().densityDpi;
        int system = android.content.res.Resources.getSystem()
                .getDisplayMetrics().densityDpi;
        if (system <= 0) return 1f;
        return scaled / (float) system;
    }

    /**
     * Minimum touch size in scaled dp that still measures at least 44dp in the
     * original system density. The glyph keeps its size; only the touch area
     * grows.
     */
    static float touchDp(Context c) {
        float f = applied(c);
        if (f <= 0.01f) return Theme.TOUCH_MIN;
        return Math.max(Theme.TOUCH_MIN, (float) Math.ceil(44f / f));
    }

    static String label(Context c) {
        return Math.round(user(c) * 100) + "%";
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
