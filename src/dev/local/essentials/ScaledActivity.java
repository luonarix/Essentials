package dev.local.essentials;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.View;
import android.view.ViewTreeObserver;

/**
 * Base activity for every screen. Wraps the base context with the global UI
 * scale, rebuilds when the user or the system changes it, and tags the first
 * frame for the hidden frame profiler.
 */
public class ScaledActivity extends Activity {

    private float lastUserScale;
    private int lastWidth;
    private int lastHeight;
    private int lastDensity;
    private float lastFont;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(UiScale.wrap(base));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        lastUserScale = UiScale.user(this);
        remember(this);
        FrameMeter.begin(this, "screen_open");
        final View root = getWindow().getDecorView();
        root.getViewTreeObserver().addOnPreDrawListener(
                new ViewTreeObserver.OnPreDrawListener() {
                    public boolean onPreDraw() {
                        root.getViewTreeObserver().removeOnPreDrawListener(this);
                        root.postDelayed(new Runnable() {
                            public void run() {
                                FrameMeter.end("screen_open");
                            }
                        }, 360);
                        return true;
                    }
                });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Math.abs(UiScale.user(this) - lastUserScale) > 0.001f) {
            lastUserScale = UiScale.user(this);
            remember(this);
            recreate();
            return;
        }
        // A system density/font change while the screen stayed alive.
        int w = getResources().getDisplayMetrics().widthPixels;
        int h = getResources().getDisplayMetrics().heightPixels;
        int dpi = getResources().getDisplayMetrics().densityDpi;
        float font = getResources().getConfiguration().fontScale;
        if (w != lastWidth || h != lastHeight || dpi != lastDensity
                || Math.abs(font - lastFont) > 0.001f) {
            remember(this);
            recreate();
        }
    }

    private void remember(Context c) {
        android.util.DisplayMetrics m = c.getResources().getDisplayMetrics();
        lastWidth = m.widthPixels;
        lastHeight = m.heightPixels;
        lastDensity = m.densityDpi;
        lastFont = c.getResources().getConfiguration().fontScale;
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        // Default activities are recreated by the system; this covers screens
        // that ask to keep themselves alive.
        recreate();
    }
}
