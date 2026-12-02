package dev.local.essentials;

import android.content.Context;
import android.os.Build;
import android.util.Log;
import android.view.Choreographer;
import android.view.Display;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Hidden frame profiler, enabled from the developer tools screen (long-press
 * the version in the licence screen).
 *
 * <p>While a scenario is active every vsync is recorded through
 * {@link Choreographer.FrameCallback}. A frame is "janky" when its interval is
 * longer than 1.5 refresh periods. Each scenario keeps its last ten runs and
 * reports p95/p99 frame time, so before/after numbers come from the same code
 * path. Nothing runs while the profiler is off, and no animation is added.</p>
 */
final class FrameMeter {

    private static final String TAG = "EssentialsFrameMeter";
    private static final int KEEP_RUNS = 10;

    /** One timed scenario run, in milliseconds. */
    static final class Run {
        final int frames;
        final int janky;
        final float p95;
        final float p99;
        final float worst;
        final float refreshHz;

        Run(int frames, int janky, float p95, float p99, float worst, float refreshHz) {
            this.frames = frames;
            this.janky = janky;
            this.p95 = p95;
            this.p99 = p99;
            this.worst = worst;
            this.refreshHz = refreshHz;
        }

        float period() {
            return refreshHz <= 0f ? 16.7f : 1000f / refreshHz;
        }

        float jankPercent() {
            return frames <= 0 ? 0f : 100f * janky / frames;
        }
    }

    private static final Map<String, List<Run>> RUNS = new LinkedHashMap<>();
    private static boolean enabled;
    private static String scenario;
    private static List<Long> frames;
    private static long lastVsyncNs;
    private static float refreshHz = 60f;
    private static Context appContext;

    private FrameMeter() {}

    static boolean enabled() {
        return enabled;
    }

    static void setEnabled(Context c, boolean on) {
        if (c != null) appContext = c.getApplicationContext();
        enabled = on;
        if (!on) end();
    }

    static void begin(Context c, String name) {
        if (!enabled || name == null) return;
        if (c != null) appContext = c.getApplicationContext();
        end();
        scenario = name;
        frames = new ArrayList<>();
        lastVsyncNs = 0L;
        refreshHz = refreshRate(c);
        Choreographer.getInstance().postFrameCallback(CALLBACK);
    }

    /** Ends only when the named scenario is the active one. */
    static void end(String name) {
        if (name != null && name.equals(scenario)) end();
    }

    static void end() {
        if (scenario == null) return;
        String name = scenario;
        scenario = null;
        List<Long> list = frames;
        frames = null;
        if (list == null || list.size() < 3) return;
        long[] sorted = new long[list.size()];
        for (int i = 0; i < list.size(); i++) sorted[i] = list.get(i);
        java.util.Arrays.sort(sorted);
        float period = refreshHz <= 0f ? 16.7f : 1000f / refreshHz;
        int janky = 0;
        for (int i = 0; i < sorted.length; i++) {
            if (sorted[i] > 1.5f * period) janky++;
        }
        Run run = new Run(sorted.length, janky,
                percentile(sorted, 0.95f), percentile(sorted, 0.99f),
                sorted[sorted.length - 1] / 1000000f, refreshHz);
        List<Run> runs = RUNS.get(name);
        if (runs == null) {
            runs = new ArrayList<>();
            RUNS.put(name, runs);
        }
        runs.add(run);
        while (runs.size() > KEEP_RUNS) runs.remove(0);
        Log.i(TAG, name + ": " + run.frames + " frames, "
                + String.format(Locale.US, "p95 %.1fms p99 %.1fms, jank %.1f%%",
                run.p95, run.p99, run.jankPercent()));
    }

    private static final Choreographer.FrameCallback CALLBACK =
            new Choreographer.FrameCallback() {
                public void doFrame(long frameTimeNanos) {
                    if (scenario == null || frames == null) return;
                    if (lastVsyncNs != 0L) {
                        frames.add(frameTimeNanos - lastVsyncNs);
                    }
                    lastVsyncNs = frameTimeNanos;
                    Choreographer.getInstance().postFrameCallback(this);
                }
            };

    private static float percentile(long[] sorted, float p) {
        if (sorted.length == 0) return 0f;
        int index = (int) Math.min(sorted.length - 1,
                Math.max(0, Math.round(p * (sorted.length - 1))));
        return sorted[index] / 1000000f;
    }

    @SuppressWarnings("deprecation")
    private static float refreshRate(Context c) {
        try {
            if (c != null) {
                Display d = Build.VERSION.SDK_INT >= 30
                        ? c.getDisplay() : null;
                if (d == null) {
                    android.view.WindowManager wm = (android.view.WindowManager)
                            c.getSystemService(Context.WINDOW_SERVICE);
                    if (wm != null) d = wm.getDefaultDisplay();
                }
                if (d != null) {
                    float hz = d.getRefreshRate();
                    if (hz >= 30f && hz <= 240f) return hz;
                }
            }
        } catch (Throwable ignored) {
        }
        return 60f;
    }

    /** All scenario names, in the order they were first measured. */
    static List<String> scenarios() {
        return new ArrayList<>(RUNS.keySet());
    }

    static Run last(String name) {
        List<Run> runs = RUNS.get(name);
        return runs == null || runs.isEmpty() ? null : runs.get(runs.size() - 1);
    }

    static int runCount(String name) {
        List<Run> runs = RUNS.get(name);
        return runs == null ? 0 : runs.size();
    }

    /** Human-readable summary used by the developer screen. */
    static String report() {
        if (RUNS.isEmpty()) {
            return "Chưa có số liệu.\nBật đo rồi mở/đóng dock, mở 3 tab, "
                    + "thu tay nắm, vào Bấm giờ và xoay màn hình.";
        }
        StringBuilder b = new StringBuilder();
        b.append("Kết quả đo khung hình\n\n");
        for (String name : RUNS.keySet()) {
            Run r = last(name);
            if (r == null) continue;
            b.append(name).append(" · ").append(runCount(name)).append(" lần\n");
            b.append(String.format(Locale.US,
                    "  %d khung · p95 %.1f ms · p99 %.1f ms\n"
                            + "  giật %.1f%% · tệ nhất %.1f ms · %.0f Hz\n\n",
                    r.frames, r.p95, r.p99, r.jankPercent(), r.worst, r.refreshHz));
        }
        b.append("Chu kỳ làm tươi 60 Hz = 16.7 ms. Mục tiêu: p95 ≤ 16.7 ms "
                + "và số khung giật ≤ 3%.");
        return b.toString();
    }

    /** Writes the same report to the app's external files folder. */
    static String export() {
        if (appContext == null) return "";
        try {
            File dir = appContext.getExternalFilesDir(null);
            if (dir == null) dir = appContext.getFilesDir();
            File out = new File(dir, "perf-frames.txt");
            FileOutputStream fos = new FileOutputStream(out);
            fos.write(report().getBytes("UTF-8"));
            fos.close();
            return out.getAbsolutePath();
        } catch (Throwable t) {
            return "";
        }
    }
}
