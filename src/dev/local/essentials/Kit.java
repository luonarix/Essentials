package dev.local.essentials;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * Shared component library for the "Tonal Surfaces" redesign.
 *
 * <p>Everything is built in code with plain SDK widgets. Components take their
 * colours, spacing, radii, type sizes and durations from {@link Theme}, keep a
 * minimum 48dp touch target, and expose pressed/selected/disabled states that
 * do not rely on colour alone. Motion honours the system animation scale.</p>
 */
final class Kit {

    interface OnChecked {
        void onCheckedChanged(boolean checked);
    }

    interface OnValue {
        void onValueChanged(int value);
    }

    private Kit() {}

    // ------------------------------------------------------------ structural

    static TextView sectionTitle(Context c, String text) {
        return sectionTitle(c, text, Theme.MUTED);
    }

    /** Section title tinted with its tool group colour. */
    static TextView sectionTitle(Context c, String text, int color) {
        TextView t = Ui.text(c, text, Theme.TEXT_CAPTION, color, true);
        t.setLetterSpacing(0.12f);
        t.setAllCaps(true);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = Theme.dp(c, Theme.SPACE_24);
        p.bottomMargin = Theme.dp(c, Theme.SPACE_8);
        t.setLayoutParams(p);
        return t;
    }

    /** Opaque tonal card: 28dp corners, no frame. */
    static LinearLayout card(Context c) {
        LinearLayout col = Ui.col(c);
        col.setBackground(Theme.card(c));
        int pad = Theme.dp(c, Theme.SPACE_16);
        col.setPadding(pad, pad, pad, pad);
        return col;
    }

    static LinearLayout card(Context c, int bgColor) {
        LinearLayout col = Ui.col(c);
        col.setBackground(Theme.card(c, bgColor));
        int pad = Theme.dp(c, Theme.SPACE_16);
        col.setPadding(pad, pad, pad, pad);
        return col;
    }

    static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(Theme.OUTLINE);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Theme.dp(c, 0.6f))));
        return v;
    }

    /** Small pill centred at the top of a sheet or floating tab card. */
    static View bottomSheetHandle(Context c) {
        FrameLayout holder = new FrameLayout(c);
        View bar = new View(c);
        bar.setBackground(Theme.pill(c, Theme.mix(Theme.TEXT, Theme.SURFACE, 0.35f)));
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(
                Theme.dp(c, 36), Theme.dp(c, 4), Gravity.CENTER);
        holder.addView(bar, bp);
        holder.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(c, Theme.SPACE_16)));
        return holder;
    }

    // ------------------------------------------------------------ buttons

    static TextView primaryButton(Context c, String text, View.OnClickListener click) {
        TextView t = Ui.text(c, text, Theme.TEXT_BODY, Theme.ON_ACCENT, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(Theme.touch(c));
        t.setPadding(Theme.dp(c, Theme.SPACE_24), Theme.dp(c, Theme.SPACE_8),
                Theme.dp(c, Theme.SPACE_24), Theme.dp(c, Theme.SPACE_8));
        t.setBackground(Theme.pill(c, Theme.ACCENT));
        if (click != null) t.setOnClickListener(click);
        Ui.press(t, 0.96f);
        return t;
    }

    static TextView tonalButton(Context c, String text, View.OnClickListener click) {
        TextView t = Ui.text(c, text, Theme.TEXT_BODY, Theme.TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(Theme.touch(c));
        t.setPadding(Theme.dp(c, Theme.SPACE_24), Theme.dp(c, Theme.SPACE_8),
                Theme.dp(c, Theme.SPACE_24), Theme.dp(c, Theme.SPACE_8));
        t.setBackground(Theme.pill(c, Theme.SURFACE_HIGHEST));
        if (click != null) t.setOnClickListener(click);
        Ui.press(t, 0.96f);
        return t;
    }

    /** 48dp square touch target around a 22dp icon. */
    static FrameLayout iconButton(Context c, int iconRes, String label,
                                  View.OnClickListener click) {
        ImageView icon = new ImageView(c);
        icon.setImageResource(iconRes);
        icon.setColorFilter(Theme.ACCENT);
        return iconButton(c, icon, label, click);
    }

    static FrameLayout iconButton(Context c, View glyph, String label,
                                  View.OnClickListener click) {
        FrameLayout box = new FrameLayout(c);
        box.setMinimumWidth(Theme.touch(c));
        box.setMinimumHeight(Theme.touch(c));
        box.setContentDescription(label);
        box.setClickable(true);
        box.setFocusable(true);
        if (glyph != null) {
            int size = Theme.dp(c, Theme.SPACE_24);
            box.addView(glyph, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        }
        if (click != null) box.setOnClickListener(click);
        Ui.press(box, 0.92f);
        return box;
    }

    static FrameLayout glyphButton(Context c, String glyph, String label,
                                   View.OnClickListener click) {
        TextView t = Ui.text(c, glyph, Theme.TEXT_GLYPH, Theme.MUTED, false);
        t.setGravity(Gravity.CENTER);
        return iconButtonText(c, t, label, click);
    }

    static FrameLayout iconButtonText(Context c, TextView inside, String label,
                                      View.OnClickListener click) {
        FrameLayout box = new FrameLayout(c);
        box.setMinimumWidth(Theme.touch(c));
        box.setMinimumHeight(Theme.touch(c));
        box.setContentDescription(label);
        box.setClickable(true);
        box.setFocusable(true);
        box.addView(inside, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER));
        if (click != null) box.setOnClickListener(click);
        Ui.press(box, 0.92f);
        return box;
    }

    /** Text chip; selected shows a check mark so colour is not the only cue. */
    static TextView chip(Context c, String text, boolean selected,
                         View.OnClickListener click) {
        TextView t = Ui.text(c, selected ? "\u2713 " + text : text,
                Theme.TEXT_CAPTION, selected ? Theme.TEXT : Theme.MUTED, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(Theme.touch(c));
        t.setPadding(Theme.dp(c, Theme.SPACE_16), Theme.dp(c, Theme.SPACE_8),
                Theme.dp(c, Theme.SPACE_16), Theme.dp(c, Theme.SPACE_8));
        t.setBackground(Theme.pill(c, selected ? Theme.ACCENT_SOFT : Theme.SURFACE_HI));
        if (selected) {
            t.setBackground(Ui.bg(Theme.ACCENT_SOFT, Theme.OUTLINE, c,
                    Theme.RADIUS_PILL, 1f));
        }
        if (click != null) t.setOnClickListener(click);
        Ui.press(t, 0.94f);
        return t;
    }

    // ------------------------------------------------------------ rows

    static LinearLayout listRow(Context c, int iconRes, String title, String desc,
                                View action) {
        return listRow(c, iconRes, title, desc, action, Theme.ACCENT);
    }

    /** List row with a circular icon badge tinted by its tool group. */
    static LinearLayout listRow(Context c, int iconRes, String title, String desc,
                                View action, int badgeColor) {
        LinearLayout row = Ui.row(c);
        row.setMinimumHeight(Math.max(Theme.dp(c, 56), Theme.touch(c)));
        row.setPadding(Theme.dp(c, Theme.SPACE_8), Theme.dp(c, Theme.SPACE_8),
                Theme.dp(c, Theme.SPACE_8), Theme.dp(c, Theme.SPACE_8));
        row.setBackground(Ui.bg(Theme.SURFACE_HI, Theme.groupOutline(badgeColor),
                c, Theme.RADIUS_INNER, 1f));

        FrameLayout box = new FrameLayout(c);
        box.setBackground(Theme.bg(Theme.groupSoft(badgeColor), c, Theme.RADIUS_PILL));
        if (iconRes != 0) {
            ImageView icon = new ImageView(c);
            icon.setImageResource(iconRes);
            icon.setColorFilter(badgeColor);
            int s = Theme.dp(c, 22);
            box.addView(icon, new FrameLayout.LayoutParams(s, s, Gravity.CENTER));
        }
        row.addView(box, new LinearLayout.LayoutParams(
                Theme.dp(c, 40), Theme.dp(c, 40)));

        LinearLayout text = Ui.col(c);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.leftMargin = Theme.dp(c, Theme.SPACE_12);
        TextView t = Ui.text(c, title, Theme.TEXT_BODY, Theme.TEXT, true);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        text.addView(t);
        if (desc != null && !desc.isEmpty()) {
            TextView d = Ui.text(c, desc, Theme.TEXT_CAPTION, Theme.MUTED, false);
            d.setMaxLines(2);
            d.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dp.topMargin = Theme.dp(c, 2);
            text.addView(d, dp);
        }
        row.addView(text, tp);

        if (action != null) row.addView(action);
        else row.addView(chevron(c));
        return row;
    }

    static LinearLayout toggleRow(Context c, int iconRes, String title, String desc,
                                  boolean checked, OnChecked cb) {
        LinearLayout row = Ui.row(c);
        row.setMinimumHeight(Math.max(Theme.dp(c, 56), Theme.touch(c)));
        row.setPadding(Theme.dp(c, Theme.SPACE_8), Theme.dp(c, Theme.SPACE_8),
                Theme.dp(c, Theme.SPACE_8), Theme.dp(c, Theme.SPACE_8));
        row.setBackground(Ui.bg(Theme.SURFACE_HI, Theme.groupOutline(Theme.ACCENT),
                c, Theme.RADIUS_INNER, 1f));

        FrameLayout box = new FrameLayout(c);
        box.setBackground(Theme.bg(Theme.ACCENT_SOFT, c, Theme.RADIUS_INNER));
        if (iconRes != 0) {
            ImageView icon = new ImageView(c);
            icon.setImageResource(iconRes);
            icon.setColorFilter(Theme.ACCENT);
            int s = Theme.dp(c, Theme.SPACE_24);
            box.addView(icon, new FrameLayout.LayoutParams(s, s, Gravity.CENTER));
        }
        row.addView(box, new LinearLayout.LayoutParams(
                Theme.dp(c, 44), Theme.dp(c, 44)));

        LinearLayout text = Ui.col(c);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.leftMargin = Theme.dp(c, Theme.SPACE_12);
        text.addView(Ui.text(c, title, Theme.TEXT_BODY, Theme.TEXT, true));
        if (desc != null && !desc.isEmpty()) {
            TextView d = Ui.text(c, desc, Theme.TEXT_CAPTION, Theme.MUTED, false);
            d.setMaxLines(2);
            LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dp.topMargin = Theme.dp(c, 2);
            text.addView(d, dp);
        }
        row.addView(text, tp);

        final SwitchView sw = new SwitchView(c);
        sw.setLabel(title);
        sw.setChecked(checked, false);
        if (cb != null) sw.setOnChecked(cb);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                Math.max(Theme.dp(c, 56), Theme.touch(c)), Theme.touch(c));
        sp.leftMargin = Theme.dp(c, Theme.SPACE_8);
        row.addView(sw, sp);
        return row;
    }

    static TextView chevron(Context c) {
        TextView t = Ui.text(c, "\u203A", Theme.TEXT_TITLE, Theme.MUTED, false);
        t.setMinWidth(Theme.dp(c, Theme.SPACE_24));
        t.setGravity(Gravity.CENTER);
        return t;
    }

    // ------------------------------------------------------------ value controls

    static LinearLayout sliderRow(Context c, String label, int min, int max,
                                  int value, final String suffix, final OnValue cb) {
        LinearLayout col = Ui.col(c);
        col.setBackground(Theme.inner(c));
        int pad = Theme.dp(c, Theme.SPACE_12);
        col.setPadding(pad, Theme.dp(c, Theme.SPACE_8), pad, Theme.dp(c, Theme.SPACE_4));

        LinearLayout head = Ui.row(c);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                Theme.touch(c), Theme.touch(c));
        TextView name = Ui.text(c, label, Theme.TEXT_BODY, Theme.TEXT, false);
        name.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(name, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView readout = Ui.text(c,
                value + (suffix == null ? "" : suffix), Theme.TEXT_BODY, Theme.ACCENT, true);
        readout.setMinWidth(Theme.dp(c, Theme.SPACE_24));
        readout.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        head.addView(readout);
        col.addView(head);

        final SeekBar bar = new SeekBar(c);
        bar.setMax(Math.max(1, max - min));
        bar.setProgress(clamp(value - min, 0, max - min));
        // Some vendor SeekBar drawables ship with empty layers; tinting them
        // can throw before the slider is ever shown. A plain slider is better
        // than a crash on those builds.
        try {
            bar.setProgressTintList(ColorStateList.valueOf(Theme.ACCENT));
            bar.setProgressBackgroundTintList(ColorStateList.valueOf(Theme.SURFACE_HIGHEST));
            bar.setThumbTintList(ColorStateList.valueOf(Theme.ACCENT));
        } catch (Throwable ignored) {
        }
        bar.setMinimumHeight(Theme.touch(c));
        bar.setContentDescription(label);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                int now = min + progress;
                readout.setText(now + (suffix == null ? "" : suffix));
                if (fromUser && cb != null) cb.onValueChanged(now);
            }

            public void onStartTrackingTouch(SeekBar sb) {
            }

            public void onStopTrackingTouch(SeekBar sb) {
            }
        });
        col.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return col;
    }

    static LinearLayout stepper(Context c, int value, int min, int max,
                                final String suffix, final OnValue cb) {
        final int[] current = {clamp(value, min, max)};
        LinearLayout row = Ui.row(c);
        row.setMinimumHeight(Theme.touch(c));

        final TextView readout = Ui.text(c, current[0] + (suffix == null ? "" : suffix),
                Theme.TEXT_TITLE, Theme.TEXT, true);
        readout.setGravity(Gravity.CENTER);
        readout.setMinWidth(Theme.dp(c, 64));

        FrameLayout minus = iconButtonText(c, glyph(c, "\u2212"), "Giảm", null);
        FrameLayout plus = iconButtonText(c, glyph(c, "+"), "Tăng", null);

        minus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (current[0] <= min) return;
                current[0]--;
                readout.setText(current[0] + (suffix == null ? "" : suffix));
                Ui.pop(readout);
                if (cb != null) cb.onValueChanged(current[0]);
            }
        });
        plus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (current[0] >= max) return;
                current[0]++;
                readout.setText(current[0] + (suffix == null ? "" : suffix));
                Ui.pop(readout);
                if (cb != null) cb.onValueChanged(current[0]);
            }
        });

        row.addView(minus);
        row.addView(readout, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(plus);
        return row;
    }

    private static TextView glyph(Context c, String s) {
        TextView t = Ui.text(c, s, Theme.TEXT_HEADLINE, Theme.TEXT, true);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    static LinearLayout segmented(Context c, String[] options, int selected,
                                  final OnValue cb) {
        final LinearLayout row = Ui.row(c);
        row.setBackground(Theme.pill(c, Theme.SURFACE_HI));
        int pad = Theme.dp(c, Theme.SPACE_4);
        row.setPadding(pad, pad, pad, pad);

        final TextView[] views = new TextView[options.length];
        for (int i = 0; i < options.length; i++) {
            final int index = i;
            final TextView t = Ui.text(c, options[i], Theme.TEXT_CAPTION,
                    i == selected ? Theme.TEXT : Theme.MUTED, i == selected);
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(Theme.touch(c));
            t.setPadding(Theme.dp(c, Theme.SPACE_8), Theme.dp(c, Theme.SPACE_4),
                    Theme.dp(c, Theme.SPACE_8), Theme.dp(c, Theme.SPACE_4));
            t.setBackground(i == selected ? Theme.pill(c, Theme.SURFACE_HIGHEST)
                    : Theme.pill(c, Color.TRANSPARENT));
            t.setContentDescription(options[i] + (i == selected ? " · đang chọn" : ""));
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    for (int j = 0; j < views.length; j++) {
                        boolean on = j == index;
                        views[j].setBackground(on ? Theme.pill(c, Theme.SURFACE_HIGHEST)
                                : Theme.pill(c, Color.TRANSPARENT));
                        views[j].setTextColor(on ? Theme.TEXT : Theme.MUTED);
                        views[j].setTypeface(Typeface.create("sans-serif-medium",
                                Typeface.NORMAL), on ? Typeface.BOLD : Typeface.NORMAL);
                        views[j].setContentDescription(options[j]
                                + (on ? " · đang chọn" : ""));
                    }
                    Ui.pop(views[index]);
                    if (cb != null) cb.onValueChanged(index);
                }
            });
            views[i] = t;
            row.addView(t, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return row;
    }

    // ------------------------------------------------------------ misc

    static LinearLayout emptyState(Context c, int iconRes, String title, String desc) {
        LinearLayout col = Ui.col(c);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(Theme.dp(c, Theme.SPACE_24), Theme.dp(c, Theme.SPACE_32),
                Theme.dp(c, Theme.SPACE_24), Theme.dp(c, Theme.SPACE_32));

        FrameLayout box = new FrameLayout(c);
        box.setBackground(Theme.bg(Theme.ACCENT_SOFT, c, Theme.RADIUS_PILL));
        if (iconRes != 0) {
            ImageView icon = new ImageView(c);
            icon.setImageResource(iconRes);
            icon.setColorFilter(Theme.MUTED);
            int s = Theme.dp(c, Theme.SPACE_24);
            box.addView(icon, new FrameLayout.LayoutParams(s, s, Gravity.CENTER));
        }
        col.addView(box, new LinearLayout.LayoutParams(
                Theme.dp(c, 64), Theme.dp(c, 64)));

        TextView t = Ui.text(c, title, Theme.TEXT_TITLE, Theme.TEXT, true);
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.topMargin = Theme.dp(c, Theme.SPACE_12);
        col.addView(t, tp);

        TextView d = Ui.text(c, desc, Theme.TEXT_CAPTION, Theme.MUTED, false);
        d.setGravity(Gravity.CENTER);
        d.setMaxLines(4);
        col.addView(d);
        return col;
    }

    /** Disables a control and states why, without relying on colour alone. */
    static void setDisabled(View v, String reason) {
        if (v == null) return;
        v.setEnabled(false);
        v.setAlpha(0.45f);
        v.setContentDescription(reason);
    }

    static int clamp(int v, int min, int max) {
        return v < min ? min : (v > max ? max : v);
    }

    // ------------------------------------------------------------ switch

    /**
     * Small SDK-only switch. The track changes colour, the thumb slides, and a
     * check/dash glyph inside the thumb plus the state description keep the
     * state clear for colour-blind and TalkBack users.
     */
    static final class SwitchView extends View {

        private static final int OFF = 0;
        private static final int ON = 1;

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF track = new RectF();
        private final Paint glyph = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean checked;
        private float fraction;
        private int onColor = Theme.ACCENT;
        private int offColor = Theme.SURFACE_HIGHEST;
        private android.animation.ValueAnimator anim;
        private OnChecked listener;
        private String label = "";

        SwitchView(Context c) {
            super(c);
            setClickable(true);
            setFocusable(true);
            setMinimumWidth(Math.max(Theme.dp(c, 56), Theme.touch(c)));
            setMinimumHeight(Theme.touch(c));
            paint.setStyle(Paint.Style.FILL);
            glyph.setStyle(Paint.Style.STROKE);
            glyph.setStrokeCap(Paint.Cap.ROUND);
            setOnClickListener(new OnClickListener() {
                public void onClick(View v) {
                    setChecked(!checked, true);
                    if (listener != null) listener.onCheckedChanged(checked);
                }
            });
            updateDescription();
        }

        void setLabel(String text) {
            label = text == null ? "" : text;
            updateDescription();
        }

        void setOnChecked(OnChecked cb) {
            listener = cb;
        }

        /** Track colours for switches placed on a filled surface. */
        void setColors(int off, int on) {
            offColor = off;
            onColor = on;
            invalidate();
        }

        boolean isChecked() {
            return checked;
        }

        void setChecked(boolean value, boolean animate) {
            if (checked == value && fraction == (value ? 1f : 0f)) {
                updateDescription();
                return;
            }
            checked = value;
            updateDescription();
            if (anim != null) anim.cancel();
            float target = value ? 1f : 0f;
            if (!animate || !Ui.motionEnabled(getContext())) {
                fraction = target;
                invalidate();
                return;
            }
            anim = android.animation.ValueAnimator.ofFloat(fraction, target);
            anim.setDuration(Theme.MOTION_BASE);
            anim.setInterpolator(Motion.spring(Motion.DAMPING_SOFT, Theme.MOTION_BASE));
            anim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
                public void onAnimationUpdate(android.animation.ValueAnimator a) {
                    fraction = (Float) a.getAnimatedValue();
                    invalidate();
                }
            });
            anim.start();
        }

        private void updateDescription() {
            String state = checked ? "đang bật" : "đang tắt";
            String text = label.isEmpty() ? state : label + " · " + state;
            setContentDescription(text);
            if (Build.VERSION.SDK_INT >= 30) {
                try {
                    setStateDescription(state);
                } catch (Throwable ignored) {
                }
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            int trackH = Theme.dp(getContext(), 30);
            int trackW = Math.min(w, Theme.dp(getContext(), 52));
            float left = (w - trackW) / 2f;
            float top = (h - trackH) / 2f;
            track.set(left, top, left + trackW, top + trackH);

            int off = offColor;
            int on = onColor;
            int color = blend(off, on, fraction);
            paint.setColor(color);
            canvas.drawRoundRect(track, trackH / 2f, trackH / 2f, paint);

            float thumbR = trackH / 2f - Theme.dp(getContext(), 3);
            float cx = track.left + thumbR + Theme.dp(getContext(), 3)
                    + (trackW - trackH) * fraction;
            float cy = track.centerY();
            // Off is a quiet grey knob with no mark; on is a bright knob with
            // a tick. The old white "minus" read like a disabled control.
            int thumbColor = blend(Theme.MUTED, Theme.betterTextOn(on), fraction);
            paint.setColor(thumbColor);
            canvas.drawCircle(cx, cy, thumbR, paint);

            if (fraction > 0.5f) {
                glyph.setColor(color);
                glyph.setStrokeWidth(Theme.dp(getContext(), 2));
                float g = thumbR * 0.55f;
                canvas.drawLine(cx - g, cy, cx - g * 0.15f, cy + g * 0.7f, glyph);
                canvas.drawLine(cx - g * 0.15f, cy + g * 0.7f, cx + g, cy - g * 0.6f, glyph);
            }
        }

        private static int blend(int from, int to, float t) {
            int a = Math.round(Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * t);
            int r = Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * t);
            int gg = Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * t);
            int b = Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t);
            return Color.argb(a, r, gg, b);
        }

        @Override
        protected void onDetachedFromWindow() {
            if (anim != null) anim.cancel();
            super.onDetachedFromWindow();
        }
    }
}
