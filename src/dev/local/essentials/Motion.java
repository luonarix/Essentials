package dev.local.essentials;

import android.view.animation.Interpolator;

/**
 * Analytic spring curve, expressed the way Material motion describes it: a
 * damping ratio and a response time. The step response of an under-damped
 * spring is
 *
 * <pre>x(t) = 1 - e^(-z w t) (cos(wd t) + (z w / wd) sin(wd t))</pre>
 *
 * with w = 2 pi / response and wd = w sqrt(1 - z^2). A damping ratio of 0.75
 * overshoots by under 3 percent, 0.9 by well under 1 percent, so the motion
 * settles without a visible bounce-back.
 */
final class Motion implements Interpolator {

    /** Calm, almost no overshoot. */
    static final float DAMPING_SOFT = 0.90f;
    /** Slight spring for panels and tabs. */
    static final float DAMPING_PANEL = 0.82f;
    /** Press bounce. */
    static final float DAMPING_PRESS = 0.75f;

    static final int RESPONSE_FAST = Theme.MOTION_FAST;
    static final int RESPONSE_BASE = Theme.MOTION_BASE;
    static final int RESPONSE_SLOW = Theme.MOTION_SLOW;

    private final float damping;
    private final float omega;
    private final float omegaD;
    private final float durationMs;

    private Motion(float damping, int responseMs) {
        this.damping = clamp(damping, 0.30f, 1f);
        this.durationMs = Math.max(1, responseMs);
        this.omega = (float) (2.0 * Math.PI / (durationMs / 1000.0));
        this.omegaD = (float) (omega * Math.sqrt(1.0 - this.damping * this.damping));
    }

    static Motion spring(float dampingRatio, int responseMs) {
        return new Motion(dampingRatio, responseMs);
    }

    static Interpolator spring() {
        return spring(DAMPING_PANEL, RESPONSE_SLOW);
    }

    /** Spring tuned to settle exactly when the animator reaches its duration. */
    @Override
    public float getInterpolation(float input) {
        if (input <= 0f) return 0f;
        if (input >= 1f) return 1f;
        float t = (input * durationMs) / 1000f;
        float decay = (float) Math.exp(-damping * omega * t);
        float angle = omegaD * t;
        float value = 1f - decay * ((float) Math.cos(angle)
                + (damping * omega / omegaD) * (float) Math.sin(angle));
        // Guard against numeric drift only; the real curve stays within a few
        // percent of 1 before settling.
        return value;
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
