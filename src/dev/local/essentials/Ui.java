package dev.local.essentials;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Compatibility layer for the pre-1.5.0 call sites.
 *
 * <p>All tokens now live in {@link Theme}; this class keeps the old
 * {@code Ui.*} names working while the screens move to {@link Kit}. Values are
 * refreshed by {@link Theme#apply(Context)} (see {@link #apply(Context)}).</p>
 */
final class Ui {

    // ------------------------------------------------------------ palette

    static int BG = Theme.BG;
    static int SURFACE = Theme.SURFACE;
    static int SURFACE_HI = Theme.SURFACE_HI;
    static int SURFACE_HIGHEST = Theme.SURFACE_HIGHEST;
    static int TEXT = Theme.TEXT;
    static int MUTED = Theme.MUTED;
    static int ACCENT = Theme.ACCENT;
    static int ACCENT_SOFT = Theme.ACCENT_SOFT;
    static int ON_ACCENT = Theme.ON_ACCENT;
    static int TONAL = Theme.TONAL;
    static int GOOD = Theme.GOOD;
    static int WARN = Theme.WARN;
    static int INFO = Theme.INFO;
    static int DANGER = Theme.DANGER;
    /** Kept for old call sites; the accent frame no longer exists. */
    static final int FRAME = 0x00000000;

    static final String UI_PREF = Theme.PREF;
    static final String KEY_DYNAMIC_ACCENT = Theme.KEY_DYNAMIC_ACCENT;

    private static boolean night = true;

    /** Spacing scale, in dp. */
    static final int SPACE_4 = Theme.SPACE_4;
    static final int SPACE_8 = Theme.SPACE_8;
    static final int SPACE_12 = Theme.SPACE_12;
    static final int SPACE_16 = Theme.SPACE_16;
    static final int SPACE_24 = Theme.SPACE_24;
    static final int SPACE_32 = Theme.SPACE_32;

    /** Shape scale, in dp. */
    static final int RADIUS_CARD = Theme.RADIUS_CARD;
    static final int RADIUS_INNER = Theme.RADIUS_INNER;
    static final int RADIUS_PILL = Theme.RADIUS_PILL;

    /** Type scale, in sp. */
    static final float TEXT_CAPTION = Theme.TEXT_CAPTION;
    static final float TEXT_BODY = Theme.TEXT_BODY;
    static final float TEXT_TITLE = Theme.TEXT_TITLE;
    static final float TEXT_HEADLINE = Theme.TEXT_HEADLINE;
    static final float TEXT_HERO = Theme.TEXT_HERO;
    static final float TEXT_GLYPH = Theme.TEXT_GLYPH;
    static final float TEXT_DISPLAY = Theme.TEXT_DISPLAY;

    private Ui() {}

    static void apply(Context c) {
        Theme.apply(c);
    }

    static void setNight(boolean value) {
        night = value;
    }

    static boolean isNight() {
        return night;
    }

    static boolean dynamicAccentEnabled(Context c) {
        return Theme.dynamicEnabled(c);
    }

    static void setDynamicAccentEnabled(Context c, boolean on) {
        Theme.setDynamicEnabled(c, on);
    }

    /** Applies palette, window background and system bar icon colours. */
    static void applyWindow(android.app.Activity a) {
        Theme.applyWindow(a);
        night = Theme.isNight();
    }

    // ------------------------------------------------------------ shapes

    static GradientDrawable bg(int color, Context c, float radius) {
        return Theme.bg(color, c, radius);
    }

    static GradientDrawable card(int color, Context c) {
        return Theme.bg(color, c, Theme.RADIUS_CARD);
    }

    static GradientDrawable inner(int color, Context c) {
        return Theme.bg(color, c, Theme.RADIUS_INNER);
    }

    /** Legacy name: cards are flat tonal surfaces now, with no frame. */
    static GradientDrawable framed(int color, Context c, float radius) {
        return Theme.bg(color, c, radius);
    }

    static GradientDrawable bg(int color, int strokeColor, Context c, float radius, float stroke) {
        GradientDrawable d = Theme.bg(color, c, radius);
        d.setStroke(Math.max(1, dp(c, stroke)), strokeColor);
        return d;
    }

    // ------------------------------------------------------------ colour math

    static int mix(int fg, int bg, float f) {
        return Theme.mix(fg, bg, f);
    }

    static float luminance(int color) {
        return Theme.luminance(color);
    }

    static float contrast(int a, int b) {
        return Theme.contrast(a, b);
    }

    static int ensureContrast(int fg, int bg, float min) {
        return Theme.ensureContrast(fg, bg, min);
    }

    static int betterTextOn(int bg) {
        return Theme.betterTextOn(bg);
    }

    static boolean blurAvailable(Context c) {
        return Theme.blurAvailable(c);
    }

    static void blurBehind(Context c, android.view.WindowManager.LayoutParams p) {
        Theme.blurBehind(c, p);
    }

    // ------------------------------------------------------------ layout

    static int dp(Context c, float v) {
        return Theme.dp(c, v);
    }

    static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static TextView text(Context c, String s, float sp, int color, boolean medium) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (medium) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    static LinearLayout.LayoutParams lp() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    static LinearLayout.LayoutParams lp(int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }

    static LinearLayout.LayoutParams lpw(float weight, int h) {
        return new LinearLayout.LayoutParams(0, h, weight);
    }

    static LinearLayout.LayoutParams fill(float weight) {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, weight);
    }

    static void margin(Context c, View v, float l, float t, float r, float b) {
        if (v.getLayoutParams() instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) v.getLayoutParams();
            p.setMargins(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
            v.setLayoutParams(p);
        }
    }

    // ------------------------------------------------------------ motion

    static final int MOTION_FAST = Theme.MOTION_FAST;
    static final int MOTION_BASE = Theme.MOTION_BASE;
    static final int MOTION_SLOW = Theme.MOTION_SLOW;
    static final float RISE_DP = Theme.RISE_DP;

    private static Interpolator emphasizedDecelerate;
    private static Interpolator standard;

    static Interpolator emphasizedDecelerate() {
        if (emphasizedDecelerate == null) {
            emphasizedDecelerate = new PathInterpolator(0.05f, 0.7f, 0.1f, 1f);
        }
        return emphasizedDecelerate;
    }

    static Interpolator standard() {
        if (standard == null) {
            standard = new PathInterpolator(0.2f, 0f, 0f, 1f);
        }
        return standard;
    }

    static boolean motionEnabled(Context c) {
        if (c == null) return true;
        try {
            float scale = Settings.Global.getFloat(c.getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            return scale > 0f;
        } catch (Exception e) {
            return true;
        }
    }

    static void cancel(View v) {
        if (v != null) v.animate().cancel();
    }

    /** Hardware layer only while a transform animation runs. */
    static void hw(View v) {
        if (v != null) v.setLayerType(View.LAYER_TYPE_HARDWARE, null);
    }

    /** Drops the hardware layer once the animation has settled. */
    static void sw(View v) {
        if (v != null) v.setLayerType(View.LAYER_TYPE_NONE, null);
    }

    /** Cancels every running animator under this view, e.g. before detaching. */
    static void cancelTree(View v) {
        if (v == null) return;
        v.animate().cancel();
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) cancelTree(g.getChildAt(i));
        }
    }

    static void rise(View v, int delay) {
        rise(v, delay, MOTION_SLOW);
    }

    static void rise(View v, int delay, int duration) {
        if (v == null) return;
        if (!motionEnabled(v.getContext())) {
            v.setAlpha(1f);
            v.setTranslationY(0f);
            return;
        }
        v.setAlpha(0f);
        v.setTranslationY(dp(v.getContext(), RISE_DP));
        v.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(delay)
                .setDuration(duration)
                .setInterpolator(emphasizedDecelerate())
                .start();
    }

    static void stagger(ViewGroup parent, int startDelay, int step) {
        if (parent == null) return;
        int n = parent.getChildCount();
        if (n == 0) return;
        if (!motionEnabled(parent.getContext())) {
            for (int i = 0; i < n; i++) {
                View c = parent.getChildAt(i);
                if (c.getVisibility() != View.VISIBLE) continue;
                c.setAlpha(1f);
                c.setTranslationY(0f);
            }
            return;
        }
        if (n > 12) step = Math.max(8, MOTION_SLOW / n);
        step = Math.max(0, step);
        for (int i = 0; i < n; i++) {
            View c = parent.getChildAt(i);
            if (c.getVisibility() != View.VISIBLE) continue;
            rise(c, startDelay + i * step, MOTION_BASE);
        }
    }

    static void press(View v) {
        press(v, 0.97f);
    }

    static void press(final View v, final float scale) {
        touch(v, scale);
    }

    /** Ripple only, for controls that should not change size (e.g. Spinners). */
    static void ripple(View v) {
        touch(v, 0f);
    }

    private static void touch(final View v, final float scale) {
        if (v == null) return;
        v.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View view, MotionEvent e) {
                boolean motion = motionEnabled(view.getContext());
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        if (!motion) return false;
                        TouchFade.play(view, e.getX(), e.getY(), Theme.ACCENT);
                        if (scale > 0f) {
                            // Applied synchronously so the press is visible in
                            // the very next frame, before any animator ticks.
                            view.animate().cancel();
                            hw(view);
                            view.setScaleX(scale);
                            view.setScaleY(scale);
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (!motion || scale <= 0f) break;
                        view.animate().scaleX(1f).scaleY(1f)
                                .setDuration(MOTION_BASE)
                                .setInterpolator(Motion.spring(
                                        Motion.DAMPING_PRESS, MOTION_BASE))
                                .withEndAction(new Runnable() {
                                    public void run() {
                                        sw(view);
                                    }
                                })
                                .start();
                        break;
                    default:
                        break;
                }
                return false;
            }
        });
    }

    static void pop(View v) {
        if (v == null || !motionEnabled(v.getContext())) return;
        hw(v);
        v.animate().scaleX(1.12f).scaleY(1.12f).setDuration(MOTION_FAST)
                .setInterpolator(standard())
                .withEndAction(new Runnable() {
                    public void run() {
                        v.animate().scaleX(1f).scaleY(1f)
                                .setDuration(MOTION_BASE)
                                .setInterpolator(Motion.spring(
                                        Motion.DAMPING_SOFT, MOTION_BASE))
                                .withEndAction(new Runnable() {
                                    public void run() {
                                        sw(v);
                                    }
                                }).start();
                    }
                }).start();
    }
}
