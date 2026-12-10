package dev.local.essentials;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ClipData;
import android.content.BroadcastReceiver;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.graphics.drawable.GradientDrawable;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Edge sidebar drawn over other apps (TYPE_APPLICATION_OVERLAY).
 * Minimal motion: 180ms slide+fade, handle chevron rotates, border brightens.
 * Glass panels: sidebar (right), quick note (right), notes list/detail (left),
 * capture options (left).
 */
public class SidebarService extends Service {

    static final String CHANNEL = "sidebar";
    private static final int NOTIF_ID = 41;
    private static final int TYPE = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
    private static final long AUTO_HIDE_MS = 12000L;
    private static final long TUCK_DELAY_MS = 3000L;
    private static final int ANIM_MS = Ui.MOTION_BASE;
    /** Tabs fade/slide in and out with the same duration, mirrored. */
    private static final int TAB_ANIM_MS = Ui.MOTION_BASE;
    /** 0ms when the user turned system animations off. */
    private int anim(int ms) {
        return Ui.motionEnabled(this) ? ms : 0;
    }

    private static int TOGGLE_GREEN = Ui.GOOD;
    private static int TOGGLE_GREEN_BOX = 0x336FE3A1;
    private static int TOGGLE_CYAN = 0xFF27D3E0;
    private static int TOGGLE_CYAN_BOX = 0x3327D3E0;
    private static int TOGGLE_AMBER = Ui.WARN;
    private static int TOGGLE_AMBER_BOX = 0x33FFB05A;
    private static final int EDGE_INSET_DP = 10;
    private static final int PANEL_INSET_DP = 42;

    // handle resting / tucked geometry
    private static final int HANDLE_W_DP = 40;        // window is wider than the chip
    private static final int HANDLE_CHIP_DP = 8;      // thin bar when resting
    private static final int HANDLE_CHIP_OPEN_DP = 26; // pill when open / touched
    private static final int HANDLE_H_NORMAL = 68;
    private static final int HANDLE_H_TUCKED = 118;
    private static final int HANDLE_X_NORMAL = 10;
    private static final int HANDLE_X_TUCKED = 0;
    private static final int HANDLE_BAR_DP = 18;      // tucked: visible sliver, in dp
    private static final int HANDLE_TUCK_OVERHANG_DP = 7; // half the rounded end sits past the edge
    private static final int HANDLE_CHEVRON_DP = 16;
    private static final int HANDLE_CHEVRON_MARGIN_DP = 5;
    private static final float HANDLE_A_NORMAL = 1f;
    private static final float HANDLE_A_TUCKED = 1f;


    /** Glass panels: 0.85 alpha, so the app behind still shows through. */
    private static int GLASS = 0xFF141A22;
    private static int GLASS_HANDLE = 0xFF1D2531;
    private static int ITEM_BG = 0x1FFFFFFF;
    private static int ITEM_BG_SOFT = 0x14FFFFFF;

    private static final int STROKE_CLOSED = 0x00000000;
    private static final int STROKE_OPEN = 0x00000000;

    // panel kinds
    private static final int KIND_NONE = 0;
    private static final int KIND_MENU = 1;
    private static final int KIND_EDITOR = 2;
    private static final int KIND_QUICKNOTE = 3;
    private static final int KIND_NOTES = 4;
    private static final int KIND_NOTE_DETAIL = 5;
    private static final int KIND_SHOT = 6;
    private static final int KIND_VOLUME = 7;
    private static final int KIND_DOCK = 8;

    static SidebarService current;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable autoHide = new Runnable() {
        public void run() {
            closePanel();
        }
    };
    private final Runnable tuckIdle = new Runnable() {
        public void run() {
            tuckHandle();
        }
    };

    private android.content.res.Resources scaledResources;
    private WindowManager wm;
    private View handle;
    private WindowManager.LayoutParams handleParams;
    private TextView chevron;
    private GradientDrawable handleBg;
    private View handleChip;
    private int chipWidthPx;
    private int strokeColor = STROKE_CLOSED;
    private int strokePx;
    private boolean tucked;
    private boolean untuckingAtDown;
    private ValueAnimator handleAnim;

    private View panel;          // full-screen host window
    private View panelCard;      // the visible glass card inside it
    private WindowManager.LayoutParams panelParams;
    private boolean panelOpen;
    private boolean panelOnRight = true;
    private int panelKind = KIND_NONE;

    // Dock: the menu is permanent, tool tabs stack beside it.
    private FrameLayout dockRoot;
    private LinearLayout dockMenu;
    private LinearLayout dockTabs;
    private ScrollView dockScroll;
    private final Map<String, View> tabViews = new LinkedHashMap<>();
    private final Map<String, View> menuButtons = new LinkedHashMap<>();
    private String buildingTab;
    private boolean dockFocusable;

    // Editor tab: rows, their ids, and the row being dragged.
    private LinearLayout editorList;
    private EditorScroll editorScroll;
    private final List<LinearLayout> editorRows = new ArrayList<>();
    private final List<String> editorIds = new ArrayList<>();
    private LinearLayout editorDragRow;
    private int editorDragFrom = -1;
    private int editorDragTo = -1;
    private int editorDragScrollStart;
    private float editorDragDownRaw;
    private boolean innerGesture;
    private final Map<View, ValueAnimator> tabUnfolds = new HashMap<>();

    private static final String TAB_NOTES = "notes";
    private static final String TAB_NOTEDETAIL = "notedetail";
    private static final String TAB_VOLUME = "volume";
    private static final String TAB_SHOT = "shot";
    private static final String TAB_EDITOR = "editor";
    private static final String TAB_TALLY = "tally";
    private static final String TAB_CLIP = "clip";
    private static final String TAB_QR = "qr";
    private static final String TAB_CROSSHAIR = "crosshair";
    private static final String TAB_TIMERS = "timers";
    private static final String TAB_AUTOCLICK = "autoclick";
    private static final String TAB_SECURE = "secure";
    private static final String TAB_BATTERY = "battery";
    private static final String TAB_REFIMAGE = "refimage";
    private static final String TAB_STICKY = "sticky";

    /** App-defined accessibility actions for the editor's drag handle. */
    private static final int A11Y_MOVE_UP = 0x01000001;
    private static final int A11Y_MOVE_DOWN = 0x01000002;

    /** Tab key -> the menu button that toggles it. */
    private static String tabButtonId(String key) {
        if (TAB_NOTES.equals(key)) return "#notes";
        if (TAB_VOLUME.equals(key)) return "#volume";
        if (TAB_SHOT.equals(key)) return "#shot";
        if (TAB_TALLY.equals(key)) return "#tally";
        if (TAB_CLIP.equals(key)) return "#clip";
        if (TAB_QR.equals(key)) return "#qr";
        if (TAB_CROSSHAIR.equals(key)) return "#crosshair";
        if (TAB_TIMERS.equals(key)) return "#timers";
        if (TAB_AUTOCLICK.equals(key)) return "#autoclick";
        if (TAB_SECURE.equals(key)) return "#secure";
        if (TAB_BATTERY.equals(key)) return "#battery";
        if (TAB_REFIMAGE.equals(key)) return "#refimage";
        if (TAB_STICKY.equals(key)) return "#sticky";
        return null;
    }

    // stateful buttons
    private ImageView torchIcon;
    private View torchBox;
    private int iconTint = Ui.ACCENT;
    private int boxTint = ITEM_BG_SOFT;

    private final Map<String, ImageView> toggleIcons = new LinkedHashMap<>();
    private final Map<String, View> toggleBoxes = new LinkedHashMap<>();
    private final Map<String, Integer> toggleIconTint = new LinkedHashMap<>();
    private final Map<String, Integer> toggleBoxTint = new LinkedHashMap<>();

    private ImageView caffeineIcon;
    private View caffeineBox;
    private int caffeineIconTint = Ui.ACCENT;
    private int caffeineBoxTint = ITEM_BG_SOFT;
    private boolean keepAwake;

    // extra overlays
    private FrameLayout colorRoot;
    private Bitmap colorBitmap;
    private FrameLayout lockRoot;
    private FrameLayout rulerRoot;
    private RulerView rulerView;
    private FrameLayout blackRoot;

    // clipboard tab state
    private LinearLayout clipPinnedList;
    private LinearLayout clipHistoryList;
    private TextView clipStatus;

    // ------------------------------------------------------------ lifecycle

    @Override
    protected void attachBaseContext(android.content.Context base) {
        android.content.Context wrapped = UiScale.wrap(base);
        super.attachBaseContext(wrapped);
        scaledResources = wrapped.getResources();
    }

    /** Always read the scaled resources, even after a system density change. */
    @Override
    public android.content.res.Resources getResources() {
        return scaledResources != null ? scaledResources : super.getResources();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        current = this;
        applyPalette();
        Side.ensureCaptureTools(this);
        Side.ensureVolume(this);
        Side.ensureHud(this);
        Side.ensureTrim140(this);
        keepAwake = Side.caffeineOn(this);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        lastConfigW = getResources().getDisplayMetrics().widthPixels;
        lastConfigH = getResources().getDisplayMetrics().heightPixels;
        lastConfigFont = getResources().getConfiguration().fontScale;
        lastConfigDensity = getResources().getDisplayMetrics().densityDpi;
        startForegroundSafe();
        if (!addHandle()) {
            toast("Không tạo được thanh bên");
            stopSelf();
        } else {
            applyKeepAwake(keepAwake);
            loadTimers();
            restartTimerTick();
            scheduleTuck();
            if (Side.hudOn(this)) addHud(false);
            if (Crosshair.enabled(this)) addCrosshair(false);
            registerBatteryMonitor();
            registerScreenMonitor();
            if (refPrefs().getBoolean("on", false)) showReference(false);
            if (stickyPrefs().getBoolean("on", false)) showSticky(false);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "stop".equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && "capture".equals(intent.getAction())) {
            handler.postDelayed(new Runnable() {
                public void run() {
                    openShot();
                }
            }, 300);
        }
        if (intent != null && "tool".equals(intent.getAction())) {
            final String tool = intent.getStringExtra("tool");
            if (tool != null) {
                handler.postDelayed(new Runnable() {
                    public void run() {
                        showRequestedTool(tool);
                    }
                }, 320);
            }
        }
        return START_STICKY;
    }

    /**
     * Screen rotation changes the display bounds; the handle and its tucked
     * geometry are rebuilt from scratch so the bar keeps the same thickness in
     * portrait and landscape. Open panels and overlays are dismissed because
     * their old coordinates no longer match the display.
     */
    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        int w = getResources().getDisplayMetrics().widthPixels;
        int h = getResources().getDisplayMetrics().heightPixels;
        float font = getResources().getConfiguration().fontScale;
        int dpi = getResources().getDisplayMetrics().densityDpi;
        if (w == lastConfigW && h == lastConfigH
                && font == lastConfigFont && dpi == lastConfigDensity) return;
        lastConfigW = w;
        lastConfigH = h;
        lastConfigFont = font;
        lastConfigDensity = dpi;
        if (autoRunning) stopAuto(true);
        FrameMeter.begin(this, "rotate");
        // The wrapped resources are rebuilt from the app context so the new
        // system density is scaled once, not compounded.
        try {
            android.content.Context fresh = UiScale.wrap(getApplicationContext());
            scaledResources = fresh.getResources();
        } catch (Throwable ignored) {
        }
        applyPalette();
        resetSidebar();
        handler.postDelayed(new Runnable() {
            public void run() {
                FrameMeter.end("rotate");
            }
        }, 450);
    }

    /** Recomputes every overlay colour from the current Ui palette. */
    private void applyPalette() {
        Ui.apply(this);
        // Background-only translucency: text and icons stay fully opaque.
        GLASS = Theme.withAlpha(Ui.SURFACE, Theme.PANEL_ALPHA);
        GLASS_HANDLE = Theme.withAlpha(Ui.SURFACE_HI, Theme.PANEL_ALPHA);
        ITEM_BG = Ui.mix(Ui.TEXT, Ui.SURFACE, Ui.isNight() ? 0.10f : 0.06f);
        ITEM_BG_SOFT = Ui.mix(Ui.TEXT, Ui.SURFACE, Ui.isNight() ? 0.06f : 0.04f);
        TOGGLE_GREEN = Ui.GOOD;
        TOGGLE_GREEN_BOX = Ui.mix(Ui.GOOD, Ui.SURFACE, 0.18f);
        TOGGLE_CYAN = Ui.INFO;
        TOGGLE_CYAN_BOX = Ui.mix(Ui.INFO, Ui.SURFACE, 0.18f);
        TOGGLE_AMBER = Ui.WARN;
        TOGGLE_AMBER_BOX = Ui.mix(Ui.WARN, Ui.SURFACE, 0.18f);
    }

    private void resetSidebar() {
        handler.removeCallbacksAndMessages(null);
        if (handleAnim != null) {
            handleAnim.cancel();
            handleAnim = null;
        }
        removeShotPicker();
        removeAutoPicker(autoPickRoot);
        removeAutoDot();
        removeReferenceWindow();
        removeStickyWindow();
        removeTouchLock(false);
        closeColorPicker(false);
        stopRuler(false);
        stopBlackScreen(false);
        detachCrosshair();
        detachHud();
        hideNow();
        if (handle != null) {
            try {
                Ui.cancel(handle);                wm.removeView(handle);
            } catch (Exception ignored) {
            }
            handle = null;
        }

        tucked = false;
        untuckingAtDown = false;
        shotBusy = false;
        Side.setPos(this, -1);

        if (!addHandle()) {
            toast("Không tạo lại được thanh bên");
            return;
        }
        applyKeepAwake(keepAwake);
        scheduleTuck();
        if (Side.hudOn(this)) addHud(false);
        if (Crosshair.enabled(this)) addCrosshair(false);
        restartTimerTick();
        if (autoRunning) {
            showAutoDot();
            handler.removeCallbacks(autoClickTick);
            handler.postDelayed(autoClickTick, 160);
        }
        if (refPrefs().getBoolean("on", false)) showReference(false);
        if (stickyPrefs().getBoolean("on", false)) showSticky(false);
    }

    @Override
    public void onDestroy() {
        stopAuto(false);
        saveStickyText();
        removeStickyWindow();
        unregisterBatteryMonitor();
        unregisterScreenMonitor();
        removeAutoPicker(autoPickRoot);
        removeReferenceWindow();
        removeTouchLock(false);
        closeColorPicker(false);
        stopRuler(false);
        stopBlackScreen(false);
        detachCrosshair();
        releaseTone();
        detachHud();
        hideNow();
        handler.removeCallbacksAndMessages(null);
        if (handle != null) {
            try {
                Ui.cancel(handle);                wm.removeView(handle);
            } catch (Exception ignored) {
            }
            handle = null;
        }
        if (current == this) current = null;
        super.onDestroy();
    }

    static boolean running() {
        return current != null;
    }

    /**
     * Rebuilds the overlay after the UI-scale preference changed. Recreating
     * the service is the only way to re-run attachBaseContext, so the floating
     * windows pick up the new density instead of mixing scales.
     */
    static void refreshScale() {
        final SidebarService s = current;
        if (s == null) return;
        final boolean on = Side.on(s);
        final android.content.Context app = s.getApplicationContext();
        s.stopSelf();
        if (!on) return;
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            public void run() {
                try {
                    Intent i = new Intent(app, SidebarService.class);
                    if (Build.VERSION.SDK_INT >= 26) app.startForegroundService(i);
                    else app.startService(i);
                } catch (Throwable ignored) {
                }
            }
        }, 300);
    }

    /** Rebuilds the overlay after the light/dark or accent setting changed. */
    static void refreshTheme() {
        if (current == null) return;
        current.applyPalette();
        current.resetSidebar();
    }

    /** Called after the action list changed elsewhere. */
    static void refreshItems() {
        if (current != null && current.panelOpen && current.panelKind == KIND_DOCK) {
            current.rebuildDockMenu();
        }
    }

    /** Opens the screenshot tab, starting the sidebar first if needed. */
    static void requestShot(Context c) {
        if (current != null) {
            current.openShot();
            return;
        }
        Intent i = new Intent(c, SidebarService.class);
        i.setAction("capture");
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Exception e) {
            Notify.show(c, "Không mở được thanh bên");
        }
    }

    /** Opens one tool chosen from search, starting the sidebar when needed. */
    static void requestTool(Context c, String id) {
        if (id == null || id.isEmpty()) return;
        if (current != null) {
            current.showRequestedTool(id);
            return;
        }
        Intent i = new Intent(c, SidebarService.class);
        i.setAction("tool");
        i.putExtra("tool", id);
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Exception e) {
            Notify.show(c, "Không mở được thanh bên");
        }
    }

    /** Re-reads timers after a tile or alarm changed them. */
    static void refreshTimers() {
        if (current == null) return;
        current.timersLoaded = false;
        current.loadTimers();
        current.updateTimerLabels();
        current.stopTimerTickIfIdle();
        current.restartTimerTick();
    }

    /** Picks up the caffeine switch after a tile or shortcut toggled it. */
    static void refreshCaffeine() {
        if (current == null) return;
        current.keepAwake = Side.caffeineOn(current);
        current.applyKeepAwake(current.keepAwake);
        current.paintCaffeine(true);
    }

    private void showRequestedTool(final String id) {
        if (panel == null) openMenu();
        final boolean ready = panel != null;
        handler.postDelayed(new Runnable() {
            public void run() {
                perform(id);
                if (ready) bumpAutoHide();
            }
        }, ready ? 140 : 420);
    }

    // ------------------------------------------------------------ capture hooks

    private void hideHandleForCapture() {
        // Full-screen overlays own the screen from here: a running auto click
        // would keep tapping coordinates the user can no longer see.
        if (autoRunning) stopAuto(true);
        handler.removeCallbacksAndMessages(null);
        hideNow();
        handler.removeCallbacksAndMessages(null);
        if (handleAnim != null) {
            handleAnim.cancel();
            handleAnim = null;
        }
        if (handle != null) {
            try {
                Ui.cancel(handle);                wm.removeView(handle);
            } catch (Exception ignored) {
            }
            handle = null;
        }
        // wipe() above also cleared the timer heartbeat; countdowns must keep
        // running while a capture, ruler or black-screen overlay is open.
        restartTimerTick();
    }

    /** Puts the handle back and re-opens the dock after a full-screen capture. */
    private void restoreAfterCapture() {
        restoreHandleAfterCapture();
        if (panel == null) openMenu();
    }

    private void restoreHandleAfterCapture() {
        if (handle != null) return;
        tucked = false;
        untuckingAtDown = false;
        if (!addHandle()) {
            toast("Không tạo lại được thanh bên");
            return;
        }
        if (hudView != null) {
            hudView.setVisibility(View.VISIBLE);
            resumeHudTick();
        }
        applyKeepAwake(keepAwake);
        scheduleTuck();
        restartTimerTick();
    }

    /** Re-arms the HUD refresh after the handler queue was wiped. */
    private void resumeHudTick() {
        if (hudView == null) return;
        handler.removeCallbacks(hudTick);
        hudTick.run();
    }

    // ------------------------------------------------------------ notification

    private void startForegroundSafe() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Thanh bên",
                    NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }

        PendingIntent pi = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
        b.setContentTitle("Thanh bên Essentials")
                .setContentText("Đang bật")
                .setSmallIcon(R.drawable.ic_note)
                .setContentIntent(pi)
                .setOngoing(true);

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, b.build(),
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, b.build());
        }
    }

    // ------------------------------------------------------------ handle

    private boolean addHandle() {
        FrameLayout box = new FrameLayout(this);

        // the chip: rounded bar that shrinks to a sliver when tucked
        handleChip = new View(this);
        handleBg = new GradientDrawable();
        handleBg.setColor(GLASS_HANDLE);
        handleBg.setCornerRadius(dp(Ui.RADIUS_PILL));
        strokePx = 0;
        handleChip.setBackground(handleBg);
        chipWidthPx = dp(HANDLE_CHIP_DP);
        final boolean left = Side.sidebarLeft(this);
        FrameLayout.LayoutParams chipLp = new FrameLayout.LayoutParams(
                chipWidthPx, ViewGroup.LayoutParams.MATCH_PARENT,
                left ? Gravity.START : Gravity.END);
        box.addView(handleChip, chipLp);

        // the chevron lives beside the chip, so it stays visible when the chip tucks
        chevron = new TextView(this);
        chevron.setText(left ? "\u203A" : "\u2039");
        chevron.setTextColor(Ui.ACCENT);
        chevron.setTextSize(Ui.TEXT_TITLE);
        chevron.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                dp(HANDLE_CHEVRON_DP), ViewGroup.LayoutParams.MATCH_PARENT,
                left ? Gravity.START : Gravity.END);
        if (left) clp.leftMargin = dp(HANDLE_CHEVRON_MARGIN_DP);
        else clp.rightMargin = dp(HANDLE_CHEVRON_MARGIN_DP);
        box.addView(chevron, clp);

        box.setAlpha(HANDLE_A_NORMAL);

        handleParams = new WindowManager.LayoutParams(dp(HANDLE_W_DP), dp(HANDLE_H_NORMAL), TYPE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | (keepAwake ? WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON : 0),
                PixelFormat.TRANSLUCENT);
        handleParams.gravity = Gravity.TOP
                | (left ? Gravity.START : Gravity.END);
        // clear of the system back-gesture edge
        handleParams.x = dp(EDGE_INSET_DP);
        handleParams.y = startY();

        try {
            wm.addView(box, handleParams);
        } catch (Exception e) {
            return false;
        }
        handle = box;
        box.setContentDescription("Tay nắm thanh bên");
        box.setOnTouchListener(new View.OnTouchListener() {
            float startRaw;
            int startParam;
            boolean moved;

            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        handler.removeCallbacks(tuckIdle);
                        // Resting bar widens into a pill under the finger.
                        setChipWidth(dp(HANDLE_CHIP_OPEN_DP));
                        startRaw = e.getRawY();
                        startParam = handleParams.y;
                        moved = false;
                        untuckingAtDown = tucked;
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        int dy = (int) (e.getRawY() - startRaw);
                        if (Math.abs(dy) > ViewConfiguration.get(SidebarService.this)
                                .getScaledTouchSlop()) {
                            moved = true;
                        }
                        handleParams.y = clamp(startParam + dy, 0, maxY());
                        try {
                            wm.updateViewLayout(handle, handleParams);
                        } catch (Exception ignored) {
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                        Side.setPos(SidebarService.this, handleParams.y);
                        if (moved) {
                            scheduleTuck();
                        } else {
                            if (tucked) animateHandle(false);
                            togglePanel();
                        }
                        if (!panelOpen) setChipWidth(dp(HANDLE_CHIP_DP));
                        untuckingAtDown = false;
                        return true;
                    default:
                        return false;
                }
            }
        });
        return true;
    }

    /** Width of the visible bar; the tuck animation also drives this. */
    private void setChipWidth(int px) {
        chipWidthPx = px;
        if (handleChip == null) return;
        ViewGroup.LayoutParams lp = handleChip.getLayoutParams();
        lp.width = px;
        handleChip.setLayoutParams(lp);
    }

    /** Chevron rotates, border/icon brighten. */
    private void setHandleOpen(boolean open) {
        setChipWidth(dp(open ? HANDLE_CHIP_OPEN_DP : HANDLE_CHIP_DP));
        if (chevron != null) {
            chevron.animate()
                    .rotation(open ? 180f : 0f)
                    .setDuration(anim(ANIM_MS))
                    .setInterpolator(Ui.standard())
                    .start();
            chevron.setTextColor(open ? 0xFFC2D2FF : Ui.ACCENT);
        }
        animateStroke(open ? STROKE_OPEN : STROKE_CLOSED);
    }

    private void animateStroke(int to) {
        if (handleBg == null || strokePx <= 0) return;
        ValueAnimator a = ValueAnimator.ofObject(new ArgbEvaluator(), strokeColor, to);
        a.setDuration(anim(ANIM_MS));
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator an) {
                strokeColor = (Integer) an.getAnimatedValue();
                handleBg.setStroke(strokePx, strokeColor);
            }
        });
        a.start();
    }

    // ------------------------------------------------------------ tuck / untuck

    /** After 5s of no use, the handle shrinks into the edge: longer, 50% opacity. */
    private void scheduleTuck() {
        handler.removeCallbacks(tuckIdle);
        if (!panelOpen && !tucked) handler.postDelayed(tuckIdle, TUCK_DELAY_MS);
    }

    private void tuckHandle() {
        if (tucked || panelOpen || handle == null) return;
        untuckingAtDown = false;
        animateHandle(true);
    }

    /**
     * Animates x / height / alpha of the tiny handle window.
     * A 26dp-wide window relayout is cheap; the big panels use view transforms instead.
     */
    private void animateHandle(final boolean toTucked) {
        if (handleAnim != null) handleAnim.cancel();
        if (handle == null || handleParams == null || handleChip == null) return;

        final boolean left = Side.sidebarLeft(this);
        final int fromX = handleParams.x;
        final int toX = dp(toTucked ? HANDLE_X_TUCKED : HANDLE_X_NORMAL);
        final int fromH = handleParams.height;
        final int toH = dp(toTucked ? HANDLE_H_TUCKED : HANDLE_H_NORMAL);
        final int center = handleParams.y + handleParams.height / 2;
        final float fromA = handle.getAlpha();
        final float toA = toTucked ? HANDLE_A_TUCKED : HANDLE_A_NORMAL;
        final int overhang = dp(HANDLE_TUCK_OVERHANG_DP);
        final int fromBar = chipWidthPx;
        final int toBar = toTucked
                ? tuckBarPx() + overhang : dp(HANDLE_CHIP_DP);
        final FrameLayout.LayoutParams fromChipLp =
                (FrameLayout.LayoutParams) handleChip.getLayoutParams();
        final int fromChipMargin = left ? fromChipLp.leftMargin : fromChipLp.rightMargin;
        final int toChipMargin = toTucked ? -overhang : 0;
        final FrameLayout.LayoutParams fromChevronLp = chevron == null ? null
                : (FrameLayout.LayoutParams) chevron.getLayoutParams();
        final int fromMargin = fromChevronLp == null ? 0
                : (left ? fromChevronLp.leftMargin : fromChevronLp.rightMargin);
        // tucked: the arrow centres inside the visible part of the bar
        final int toMargin = toTucked
                ? Math.max(0, (tuckBarPx() - dp(HANDLE_CHEVRON_DP)) / 2)
                : dp(HANDLE_CHEVRON_MARGIN_DP);

        // Reserve the tallest box once, before the animation, then animate the
        // chip inside it. The window is relaid out at most twice: once to make
        // room, once when the motion has settled.
        final int boxH = Math.max(fromH, toH);
        final int barBox = Math.max(fromBar, toBar);
        final int edge = left ? 1 : -1;
        final float chipDelta = (fromX - toX) + edge * (fromChipMargin - toChipMargin);
        final float chevronDelta = (fromX - toX) + edge * (fromMargin - toMargin);
        handleParams.x = toX;
        handleParams.height = boxH;
        handleParams.y = clamp(center - boxH / 2, 0, Math.max(0, screenH() - boxH));
        FrameLayout.LayoutParams clp0 =
                (FrameLayout.LayoutParams) handleChip.getLayoutParams();
        clp0.width = barBox;
        if (left) clp0.leftMargin = toChipMargin;
        else clp0.rightMargin = toChipMargin;
        handleChip.setLayoutParams(clp0);
        handleChip.setPivotX(left ? 0f : barBox);
        handleChip.setPivotY(boxH / 2f);
        handleChip.setTranslationX(chipDelta);
        handleChip.setScaleX(fromBar / (float) barBox);
        handleChip.setScaleY(fromH / (float) boxH);
        Ui.hw(handleChip);
        if (chevron != null) {
            FrameLayout.LayoutParams clp =
                    (FrameLayout.LayoutParams) chevron.getLayoutParams();
            if (left) clp.leftMargin = toMargin;
            else clp.rightMargin = toMargin;
            chevron.setLayoutParams(clp);
            chevron.setTranslationX(chevronDelta);
        }
        try {
            wm.updateViewLayout(handle, handleParams);
        } catch (Exception ignored) {
        }

        FrameMeter.begin(this, "handle");
        handleAnim = ValueAnimator.ofFloat(0f, 1f);
        handleAnim.setDuration(anim(Ui.MOTION_SLOW));
        handleAnim.setInterpolator(Motion.spring(Motion.DAMPING_PANEL, Ui.MOTION_SLOW));
        handleAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator a) {
                float t = a.getAnimatedFraction();
                if (handleChip == null) return;
                handleChip.setScaleX(fromBar / (float) barBox
                        + (toBar / (float) barBox - fromBar / (float) barBox) * t);
                handleChip.setScaleY(fromH / (float) boxH
                        + (toH / (float) boxH - fromH / (float) boxH) * t);
                handleChip.setTranslationX(chipDelta * (1f - t));
                handle.setAlpha(fromA + (toA - fromA) * t);
                if (chevron != null) {
                    chevron.setTranslationX(chevronDelta * (1f - t));
                }
            }
        });
        handleAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator a) {
                // Settle: drop the transforms, shrink the window to its final
                // height and put the chip back at its resting size.
                if (handleChip != null) {
                    handleChip.setScaleX(1f);
                    handleChip.setScaleY(1f);
                    handleChip.setTranslationX(0f);
                    Ui.sw(handleChip);
                    FrameLayout.LayoutParams lp =
                            (FrameLayout.LayoutParams) handleChip.getLayoutParams();
                    lp.width = toBar;
                    if (left) lp.leftMargin = toChipMargin;
                    else lp.rightMargin = toChipMargin;
                    handleChip.setLayoutParams(lp);
                    chipWidthPx = toBar;
                }
                if (chevron != null) chevron.setTranslationX(0f);
                if (handle != null && handleParams != null) {
                    handleParams.x = toX;
                    handleParams.height = toH;
                    handleParams.y = clamp(center - toH / 2, 0, Math.max(0, screenH() - toH));
                    try {
                        wm.updateViewLayout(handle, handleParams);
                    } catch (Exception ignored) {
                    }
                }
                FrameMeter.end("handle");
            }
        });
        handleAnim.start();
        tucked = toTucked;
    }

    private int startY() {
        int stored = Side.pos(this);
        if (stored >= 0) return clamp(stored, 0, maxY());
        return Math.max(0, screenH() / 2 - dp(34));
    }

    private int maxY() {
        int h = handleParams != null ? handleParams.height : dp(HANDLE_H_NORMAL);
        return Math.max(0, screenH() - h);
    }

    private int maxPanelY() {
        return Math.max(dp(120), screenH() - dp(330));
    }

    /** Cap for a tab list: grows with the screen but always leaves the header visible. */
    private int tabScrollMax() {
        return Math.max(dp(160), Math.min(dp(560), screenH() - dp(260)));
    }

    /** Tallest the whole tab column may get inside the dock. */
    private int dockMaxHeight() {
        return Math.max(dp(180), Math.min(tabScrollMax(), dockAvailableHeight()));
    }

    private int screenH() {
        return getResources().getDisplayMetrics().heightPixels;
    }

    private int screenW() {
        return getResources().getDisplayMetrics().widthPixels;
    }

    /** Height of the status bar in pixels, or 0 when it cannot be read. */
    private int statusBarHeight() {
        try {
            int id = getResources().getIdentifier(
                    "status_bar_height", "dimen", "android");
            if (id > 0) return getResources().getDimensionPixelSize(id);
        } catch (Throwable ignored) {
        }
        return 0;
    }

    /** Height of the navigation bar in pixels, or 0 when it cannot be read. */
    private int navBarHeight() {
        try {
            boolean landscape = screenW() > screenH();
            int id = getResources().getIdentifier(
                    landscape ? "navigation_bar_height_landscape" : "navigation_bar_height",
                    "dimen", "android");
            if (id > 0) return getResources().getDimensionPixelSize(id);
        } catch (Throwable ignored) {
        }
        return 0;
    }

    /** The dock never starts under the status bar. */
    private int panelTopInset() {
        return Math.max(dp(24), statusBarHeight() + dp(8));
    }

    /** Space the dock may use, excluding the system bars and edge margins. */
    private int dockAvailableHeight() {
        return Math.max(dp(160), screenH() - panelTopInset()
                - navBarHeight() - dp(16));
    }

    /**
     * Width of the tucked sliver. A fixed dp size keeps it identical in
     * portrait and landscape, and on every screen density.
     */
    private int tuckBarPx() {
        return dp(HANDLE_BAR_DP);
    }

    private static int clamp(int v, int min, int max) {
        return v < min ? min : (v > max ? max : v);
    }

    // ------------------------------------------------------------ panel plumbing

    /** Flips the handle and dock between the right and left screen edges. */
    private void switchSidebarSide() {
        int pos = handleParams != null ? handleParams.y : Side.pos(this);
        boolean left = !Side.sidebarLeft(this);
        Side.setSidebarLeft(this, left);
        resetSidebar();
        if (handleParams != null && pos >= 0) {
            handleParams.y = clamp(pos, 0, maxY());
            try {
                wm.updateViewLayout(handle, handleParams);
            } catch (Exception ignored) {
            }
            Side.setPos(this, handleParams.y);
        }
        toast(left ? "Thanh bên chuyển sang trái" : "Thanh bên chuyển sang phải");
    }

    private void togglePanel() {
        if (panelOpen) closePanel();
        else openMenu();
    }

    /**
     * Opens the dock: the menu stays put on the right edge while tool tabs
     * stack in a scrollable column beside it. Tapping the handle again (or
     * anywhere outside) closes the whole dock.
     */
    private void openMenu() {
        if (panelOpen && panelKind == KIND_DOCK) return;
        hideNow();
        panelKind = KIND_DOCK;
        final boolean left = Side.sidebarLeft(this);
        panelOnRight = !left;
        handler.removeCallbacks(tuckIdle);

        FrameLayout root = new FrameLayout(this) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) bumpAutoHide();
                return super.dispatchTouchEvent(e);
            }
        };
        root.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    boolean inMenu = insideView(dockMenu, e.getX(), e.getY());
                    boolean inTabs = dockScroll != null
                            && dockScroll.getVisibility() == View.VISIBLE
                            && insideView(dockScroll, e.getX(), e.getY());
                    if (!inMenu && !inTabs) closePanel();
                }
                return true;
            }
        });
        root.setOnKeyListener(new View.OnKeyListener() {
            public boolean onKey(View v, int code, KeyEvent ev) {
                if (code == KeyEvent.KEYCODE_BACK && ev.getAction() == KeyEvent.ACTION_UP) {
                    if (tabViews.containsKey(TAB_NOTES)) closeTab(TAB_NOTES);
                    else closePanel();
                    return true;
                }
                return false;
            }
        });
        dockRoot = root;

        dockTabs = Ui.col(this);
        MaxScroll scroll = new MaxScroll(this);
        scroll.setMaxHeight(dockMaxHeight());
        scroll.setFillViewport(false);
        scroll.addView(dockTabs, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        dockScroll = scroll;

        LinearLayout menu = buildMenu();
        dockMenu = menu;

        // Measure before the window is shown so the card is already at its
        // final vertical position. Re-positioning it in a post used to make
        // the menu jump up from the bottom for one frame.
        menu.measure(View.MeasureSpec.makeMeasureSpec(screenW(), View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(screenH(), View.MeasureSpec.AT_MOST));
        int menuW = menu.getMeasuredWidth();
        int menuH = menu.getMeasuredHeight();

        // Right mode: menu on the right, tabs fill the space to its left.
        // Left mode mirrors it: menu on the left, tabs to its right.
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(
                dockTabWidth(), ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.gravity = Gravity.TOP | Gravity.START;
        sp.leftMargin = left
                ? dp(PANEL_INSET_DP) + menuW + dp(10)
                : dp(EDGE_INSET_DP);
        sp.topMargin = panelTopInset();
        root.addView(dockScroll, sp);
        dockScroll.setVisibility(tabViews.isEmpty() ? View.GONE : View.VISIBLE);

        final FrameLayout.LayoutParams mp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        mp.gravity = Gravity.TOP | (left ? Gravity.START : Gravity.END);
        if (left) mp.leftMargin = dp(PANEL_INSET_DP);
        else mp.rightMargin = dp(PANEL_INSET_DP);
        int center = handleParams.y + handleParams.height / 2;
        int minTop = panelTopInset();
        int maxTop = Math.max(minTop, screenH() - menuH - dp(8));
        mp.topMargin = clamp(center - menuH / 2, minTop, maxTop);
        // Off-screen on the menu's own edge before the first frame, so the
        // slide-in never flashes at its final position.
        menu.setTranslationX(dp(left ? -340 : 340));
        menu.setAlpha(0f);
        root.addView(menu, mp);

        // Size the tab column from the menu's measured width up front, so tabs
        // do not reflow after the window appears.
        sp.width = Math.max(dp(180), screenW() - menuW - dp(PANEL_INSET_DP)
                - dp(EDGE_INSET_DP) - dp(10));

        panelParams = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                TYPE, WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        panelParams.gravity = Gravity.TOP | Gravity.START;
        Ui.blurBehind(this, panelParams);
        try {
            wm.addView(root, panelParams);
        } catch (Exception e) {
            panelKind = KIND_NONE;
            toast("Không mở được thanh bên");
            return;
        }
        panel = root;
        panelCard = menu;
        panelOpen = true;
        dockFocusable = false;
        setHandleOpen(true);

        menu.post(new Runnable() {
            public void run() {
                if (dockMenu == null) return;
                // Only the panel itself moves; the tabs inside are already
                // final, so nothing shifts after the first frame.
                Ui.hw(dockMenu);
                dockMenu.animate().translationX(0f).alpha(1f)
                        .setDuration(anim(Ui.MOTION_BASE))
                        .setInterpolator(Motion.spring(
                                Motion.DAMPING_PANEL, Ui.MOTION_BASE))
                        .withEndAction(new Runnable() {
                            public void run() {
                                Ui.sw(dockMenu);
                                if (dockMenu != null) dockMenu.setTranslationX(0f);
                            }
                        })
                        .start();
            }
        });

        bumpAutoHide();
    }

    /** Rebuilds just the menu card, keeping every open tab untouched. */
    private void rebuildDockMenu() {
        if (dockRoot == null || dockMenu == null) return;
        if (!panelOpen || panelKind != KIND_DOCK) return;
        final int scrollY = dragScroll != null ? dragScroll.getScrollY() : 0;
        ViewGroup.LayoutParams lp = dockMenu.getLayoutParams();
        LinearLayout fresh = buildMenu();
        dockRoot.removeView(dockMenu);
        dockRoot.addView(fresh, lp);
        dockMenu = fresh;
        panelCard = fresh;
        final MaxScroll rail = dragScroll;
        if (rail != null) {
            // Apply the old offset before the first frame. Posting it made the
            // rail visibly jump back to the top for one frame after every
            // toggle or drag.
            rail.scrollTo(0, scrollY);
            rail.getViewTreeObserver().addOnPreDrawListener(
                    new ViewTreeObserver.OnPreDrawListener() {
                public boolean onPreDraw() {
                    if (rail.getViewTreeObserver().isAlive()) {
                        rail.getViewTreeObserver().removeOnPreDrawListener(this);
                    }
                    rail.scrollTo(0, scrollY);
                    return true;
                }
            });
        }
    }

    private final Runnable railRefresh = new Runnable() {
        public void run() {
            rebuildDockMenu();
        }
    };

    /** Coalesces several quick edits into one rail rebuild. */
    private void scheduleRailRefresh() {
        handler.removeCallbacks(railRefresh);
        handler.postDelayed(railRefresh, 150);
    }

    /** Fixed tab column width, clamped to what the screen can host. */
    private int dockTabWidth() {
        int fit = screenW() - dp(PANEL_INSET_DP) - dp(EDGE_INSET_DP) - dp(10)
                - dp(MENU_CELL_DP) - dp(24);
        return Math.max(dp(Theme.TAB_MIN_WIDTH),
                Math.min(dp(Theme.TAB_MAX_WIDTH), Math.max(dp(Theme.TAB_MIN_WIDTH), fit)));
    }

    private static boolean insideView(View v, float x, float y) {
        return v != null && v.getVisibility() == View.VISIBLE
                && x >= v.getLeft() && x <= v.getRight()
                && y >= v.getTop() && y <= v.getBottom();
    }

    /** Menu alone times out after 12 s; open tabs keep the dock alive. */
    private void bumpAutoHide() {
        handler.removeCallbacks(autoHide);
        if (!tabViews.isEmpty()) return;
        handler.postDelayed(autoHide, AUTO_HIDE_MS);
    }

    /**
     * Hosts one full-screen transparent window and slides the card inside it.
     * Animating a view (translationX) is GPU work; animating window params
     * relayouts the window every frame and stutters.
     *
     * @param right true = card on the right edge, false = left edge
     */
    private void showPanel(View card, boolean right, int widthPx, int y,
                           boolean autoHideAfter, boolean focusable, int kind,
                           boolean centerOnHandle) {
        handler.removeCallbacks(tuckIdle);
        hideNow();
        panelKind = kind;
        panelOnRight = right;

        FrameLayout root = new FrameLayout(this);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(widthPx,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.gravity = Gravity.TOP | (right ? Gravity.END : Gravity.START);
        cp.topMargin = y;
        if (right) cp.rightMargin = dp(PANEL_INSET_DP);
        else cp.leftMargin = dp(EDGE_INSET_DP);
        root.addView(card, cp);

        // Tapping anywhere outside the card closes the panel.
        root.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    View c = panelCard;
                    if (c == null || e.getX() < c.getLeft() || e.getX() > c.getRight()
                            || e.getY() < c.getTop() || e.getY() > c.getBottom()) {
                        closePanel();
                    }
                }
                return true;
            }
        });
        root.setOnKeyListener(new View.OnKeyListener() {
            public boolean onKey(View v, int code, KeyEvent ev) {
                if (code == KeyEvent.KEYCODE_BACK && ev.getAction() == KeyEvent.ACTION_UP) {
                    closePanel();
                    return true;
                }
                return false;
            }
        });

        int flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        if (focusable) {
            flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        } else {
            flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        }

        panelParams = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                TYPE, flags, PixelFormat.TRANSLUCENT);
        panelParams.gravity = Gravity.TOP | Gravity.START;
        if (focusable) {
            panelParams.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE;
        }

        try {
            wm.addView(root, panelParams);
        } catch (Exception e) {
            panelKind = KIND_NONE;
            return;
        }
        panel = root;
        panelCard = card;
        panelOpen = true;
        if (right) setHandleOpen(true);

        final int travel = widthPx == ViewGroup.LayoutParams.WRAP_CONTENT
                ? dp(340)
                : widthPx + dp(right ? PANEL_INSET_DP : EDGE_INSET_DP);
        card.setAlpha(0f);
        card.setTranslationX(right ? travel : -travel);
        Ui.hw(card);
        FrameMeter.begin(this, "dock_open");
        final FrameLayout.LayoutParams cpRef = cp;
        card.post(new Runnable() {
            public void run() {
                if (centerOnHandle) {
                    int ph = card.getHeight();
                    if (ph > 0) {
                        int center = handleParams.y + handleParams.height / 2;
                        cpRef.topMargin = clamp(center - ph / 2, 0,
                                Math.max(0, screenH() - ph));
                        card.setLayoutParams(cpRef);
                    }
                }
                card.animate()
                        .translationX(0f)
                        .alpha(1f)
                        .setDuration(anim(ANIM_MS))
                        .setInterpolator(Motion.spring(
                                Motion.DAMPING_PANEL, ANIM_MS))
                        .withEndAction(new Runnable() {
                            public void run() {
                                Ui.sw(card);
                                FrameMeter.end("dock_open");
                            }
                        })
                        .start();
            }
        });

        if (autoHideAfter) handler.postDelayed(autoHide, AUTO_HIDE_MS);
    }

    private void closePanel() {
        closePanel(true);
    }

    /**
     * @param animate false when an overlay is about to open on top (screenshot,
     *                colour picker, touch lock) and the dock must vanish at once.
     */
    private void closePanel(boolean animate) {
        handler.removeCallbacks(autoHide);
        final View root = panel;
        if (root == null) {
            hideNow();
            return;
        }
        if (!animate || panelKind != KIND_DOCK) {
            hideNow();
            return;
        }
        panelOpen = false;
        setHandleOpen(false);
        panelKind = KIND_NONE;
        FrameMeter.begin(this, "dock_close");

        if (dockScroll != null) {
            dockScroll.animate().alpha(0f)
                    .translationX(panelOnRight ? -dp(22) : dp(22))
                    .setDuration(anim(Ui.MOTION_FAST))
                    .setInterpolator(Ui.standard())
                    .start();
        }
        if (dockMenu != null) {
            final int travel = dockMenu.getWidth() > 0
                    ? dockMenu.getWidth() + dp(60) : dp(340);
            Ui.hw(dockMenu);
            dockMenu.animate()
                    .translationX(panelOnRight ? travel : -travel)
                    .alpha(0f)
                    .setDuration(anim(ANIM_MS))
                    .setInterpolator(Ui.standard())
                    .withEndAction(new Runnable() {
                        public void run() {
                            if (panel != root) return;
                            hideNow();
                        }
                    })
                    .start();
        } else {
            hideNow();
        }
    }

    /** Removes the dock/tab window immediately (no animation). */
    private void hideNow() {
        handler.removeCallbacks(autoHide);
        View root = panel;
        if (dockMenu != null) dockMenu.animate().cancel();
        if (dockScroll != null) dockScroll.animate().cancel();
        if (root != null) {
            try {
                Ui.cancelTree(root);
                wm.removeView(root);
            } catch (Exception ignored) {
            }
        }
        FrameMeter.end("dock_close");
        panel = null;
        panelCard = null;
        panelOpen = false;
        panelKind = KIND_NONE;
        dockRoot = null;
        dockMenu = null;
        dockScroll = null;
        dockTabs = null;
        dockFocusable = false;
        tabViews.clear();
        menuButtons.clear();
        buildingTab = null;
        stickyStatusView = null;
        stickyPinButton = null;
        stickyClickButton = null;
        for (int i = 0; i < FARM_SLOTS; i++) {
            farmValues[i] = null;
            farmNames[i] = null;
        }
        setHandleOpen(false);
        scheduleTuck();
    }

    // ------------------------------------------------------------ tabs

    /** Toggles a tool tab: opening it leaves the menu where it is. */
    private void toggleTab(String key) {
        if (tabViews.containsKey(key)) {
            closeTab(key);
            return;
        }
        if (TAB_NOTES.equals(key)) openNotes();
        else if (TAB_VOLUME.equals(key)) openVolume();
        else if (TAB_SHOT.equals(key)) openShot();
        else if (TAB_EDITOR.equals(key)) showEditor();
        else if (TAB_TALLY.equals(key)) openTally();
        else if (TAB_CLIP.equals(key)) openClip();
        else if (TAB_QR.equals(key)) openQr();
        else if (TAB_CROSSHAIR.equals(key)) openCrosshair();
        else if (TAB_TIMERS.equals(key)) openTimers();
        else if (TAB_AUTOCLICK.equals(key)) openAutoClick();
        else if (TAB_SECURE.equals(key)) openSecure();
        else if (TAB_BATTERY.equals(key)) openBattery();
        else if (TAB_REFIMAGE.equals(key)) openRefImage();
        else if (TAB_STICKY.equals(key)) openSticky();
        else if (TAB_NOTEDETAIL.equals(key)) openNotes();
    }

    private void addTab(final String key, View card) {
        if (panel == null || panelKind != KIND_DOCK) {
            openMenu();
            if (panel == null) return;
        }
        if (tabViews.containsKey(key) || dockTabs == null) return;

        if (card instanceof LinearLayout) {
            LinearLayout cardCol = (LinearLayout) card;
            if (cardCol.findViewWithTag("tab_handle") == null) {
                View handle = Kit.bottomSheetHandle(this);
                handle.setTag("tab_handle");
                cardCol.addView(handle, 0);
            }
        }
        if (TAB_EDITOR.equals(key) && card instanceof LinearLayout) {
            fitEditorCard((LinearLayout) card);
        }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.bottomMargin = dp(8);
        // A hairline frame in the tab's own tool colour keeps every card
        // recognisable now that its fill is only 80% opaque.
        String tabTool = tabButtonId(key);
        if (tabTool == null && TAB_NOTEDETAIL.equals(key)) tabTool = "#notes";
        if (tabTool != null) {
            int tabGroup = Theme.groupColor(Side.groupOf(tabTool));
            card.setBackground(Ui.bg(GLASS, Theme.groupOutline(tabGroup), this,
                    Ui.RADIUS_CARD, 1f));
        }
        // Measure the card before it is in the column, so the unfold can
        // animate its real height instead of guessing.
        card.measure(View.MeasureSpec.makeMeasureSpec(dockTabWidth(),
                        View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        final int fullHeight = Math.max(0, card.getMeasuredHeight());

        card.setAlpha(0f);
        card.setTranslationX(dp(-18));
        card.setScaleX(0.98f);
        p.height = fullHeight > 0 ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT;
        dockTabs.addView(card, p);
        tabViews.put(key, card);
        dockScroll.setVisibility(View.VISIBLE);
        paintTabButton(key, true);
        handler.removeCallbacks(autoHide);

        FrameMeter.begin(this, "tab_open");
        Ui.hw(card);
        if (fullHeight > 0) {
            unfoldTab(card, p, fullHeight);
        } else {
            card.animate().alpha(1f).translationX(0f).scaleX(1f)
                    .setDuration(anim(TAB_ANIM_MS))
                    .setInterpolator(Motion.spring(Motion.DAMPING_PANEL, TAB_ANIM_MS))
                    .withEndAction(new Runnable() {
                        public void run() {
                            Ui.sw(card);
                            FrameMeter.end("tab_open");
                            scrollTabIntoView(card);
                        }
                    })
                    .start();
        }

        // Tabs with text fields need a focusable window before the first tap,
        // otherwise the IME never appears inside the overlay.
        setDockFocusable(needsKeyboard());
    }

    /** Unfolds a new tab from zero height, then brings its top into view. */
    private void unfoldTab(final View card, final LinearLayout.LayoutParams lp,
                           final int fullHeight) {
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        tabUnfolds.put(card, a);
        a.setDuration(anim(TAB_ANIM_MS));
        a.setInterpolator(Motion.spring(Motion.DAMPING_PANEL, TAB_ANIM_MS));
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator va) {
                float t = va.getAnimatedFraction();
                lp.height = Math.max(0, Math.round(fullHeight * t));
                card.setLayoutParams(lp);
                card.setAlpha(t);
                card.setTranslationX(dp(-18) * (1f - t));
                card.setScaleX(0.98f + 0.02f * t);
            }
        });
        a.addListener(new AnimatorListenerAdapter() {
            private boolean canceled;

            @Override
            public void onAnimationCancel(Animator animation) {
                canceled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                tabUnfolds.remove(card);
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                card.setLayoutParams(lp);
                card.setAlpha(1f);
                card.setTranslationX(0f);
                card.setScaleX(1f);
                Ui.sw(card);
                FrameMeter.end("tab_open");
                if (!canceled) {
                    card.post(new Runnable() {
                        public void run() {
                            scrollTabIntoView(card);
                        }
                    });
                }
            }
        });
        a.start();
    }

    /** Shows a tab from its own top edge without jumping to the dock bottom. */
    private void scrollTabIntoView(final View card) {
        if (dockScroll == null || dockTabs == null
                || card.getParent() != dockTabs) return;
        int top = card.getTop();
        int bottom = card.getBottom();
        int viewport = dockScroll.getHeight();
        int current = dockScroll.getScrollY();
        if (bottom <= top || viewport <= 0) return;
        if (top >= current && bottom <= current + viewport) return;
        int target = Math.min(top, Math.max(0, bottom - viewport));
        dockScroll.smoothScrollTo(0, Math.max(0, target));
    }

    private void closeTab(String key) {
        final View card = tabViews.remove(key);
        if (card == null) return;

        if (TAB_NOTES.equals(key)) {
            try {
                InputMethodManager imm = (InputMethodManager)
                        getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) imm.hideSoftInputFromWindow(card.getWindowToken(), 0);
            } catch (Exception ignored) {
            }
        }

        final boolean lastTab = tabViews.isEmpty();
        if (dockTabs != null) {
            final ViewGroup parent = dockTabs;
            ValueAnimator unfolding = tabUnfolds.remove(card);
            if (unfolding != null) unfolding.cancel();
            card.animate().cancel();
            card.setAlpha(1f);
            card.setTranslationX(0f);

            final int index = parent.indexOfChild(card);
            final int startHeight = Math.max(card.getHeight(), card.getMeasuredHeight());
            if (index >= 0 && startHeight > 0
                    && card.getLayoutParams() instanceof LinearLayout.LayoutParams) {
                // Fold the card back into its own top edge. The shrinking
                // layout height also slides the tabs below up smoothly.
                final LinearLayout.LayoutParams lp =
                        (LinearLayout.LayoutParams) card.getLayoutParams();
                lp.height = startHeight;
                card.setLayoutParams(lp);
                card.setAlpha(1f);
                Ui.hw(card);
                ValueAnimator fold = ValueAnimator.ofFloat(1f, 0f);
                fold.setDuration(anim(TAB_ANIM_MS));
                fold.setInterpolator(Ui.standard());
                fold.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                    public void onAnimationUpdate(ValueAnimator va) {
                        float t = va.getAnimatedFraction();
                        lp.height = Math.max(0, Math.round(startHeight * (1f - t)));
                        card.setLayoutParams(lp);
                        card.setAlpha(1f - t);
                        card.setTranslationX(dp(-16) * t);
                        card.setScaleX(1f - 0.02f * t);
                    }
                });
                fold.addListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        Ui.sw(card);
                        parent.removeView(card);
                        if (lastTab && tabViews.isEmpty() && dockScroll != null) {
                            dockScroll.setVisibility(View.GONE);
                            bumpAutoHide();
                        }
                    }
                });
                fold.start();
            } else {
                final List<View> below = new ArrayList<>();
                final List<Integer> oldTops = new ArrayList<>();
                if (index >= 0) {
                    for (int i = index + 1; i < parent.getChildCount(); i++) {
                        View v = parent.getChildAt(i);
                        below.add(v);
                        oldTops.add(v.getTop());
                    }
                }
                Ui.hw(card);
                card.animate().alpha(0f)
                        .translationX(-dp(16))
                        .scaleX(0.98f)
                        .scaleY(0.98f)
                        .setDuration(anim(Ui.MOTION_FAST))
                        .setInterpolator(Ui.standard())
                        .withEndAction(new Runnable() {
                            public void run() {
                                Ui.sw(card);
                                parent.removeView(card);
                                flipUp(parent, below, oldTops);
                                if (lastTab && tabViews.isEmpty() && dockScroll != null) {
                                    dockScroll.setVisibility(View.GONE);
                                    bumpAutoHide();
                                }
                            }
                        })
                        .start();
            }
        } else if (lastTab && dockScroll != null) {
            dockScroll.setVisibility(View.GONE);
            bumpAutoHide();
        }
        paintTabButton(key, false);
        if (TAB_STICKY.equals(key)) {
            stickyStatusView = null;
            stickyPinButton = null;
            stickyClickButton = null;
        }
        if (TAB_EDITOR.equals(key)) rebuildDockMenu();
        setDockFocusable(needsKeyboard());
    }

    /** One relayout, then a translation-only settle for the tabs that moved. */
    private void flipUp(final ViewGroup parent, final List<View> views,
                        final List<Integer> oldTops) {
        if (views.isEmpty()) return;
        final ViewTreeObserver vto = parent.getViewTreeObserver();
        vto.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            public boolean onPreDraw() {
                ViewTreeObserver live = parent.getViewTreeObserver();
                if (live.isAlive()) live.removeOnPreDrawListener(this);
                for (int i = 0; i < views.size(); i++) {
                    final View v = views.get(i);
                    float delta = oldTops.get(i) - v.getTop();
                    if (Math.abs(delta) < 0.5f) continue;
                    Ui.hw(v);
                    v.setTranslationY(delta);
                    v.animate().translationY(0f)
                            .setDuration(anim(Ui.MOTION_BASE))
                            .setInterpolator(Motion.spring(
                                    Motion.DAMPING_PANEL, Ui.MOTION_BASE))
                            .withEndAction(new Runnable() {
                                public void run() {
                                    Ui.sw(v);
                                }
                            })
                            .start();
                }
                return true;
            }
        });
        parent.requestLayout();
    }

    /** True while a tab with a text field is open, so the IME can show. */
    private boolean needsKeyboard() {
        return tabViews.containsKey(TAB_NOTES)
                || tabViews.containsKey(TAB_CLIP)
                || tabViews.containsKey(TAB_QR)
                || tabViews.containsKey(TAB_SECURE)
                || tabViews.containsKey(TAB_TIMERS)
                || tabViews.containsKey(TAB_TALLY);
    }

    /** Warm accent frame on menu buttons whose tab is open. */
    private void paintTabButton(String key, boolean on) {
        String id = tabButtonId(key);
        if (id == null) return;
        View b = menuButtons.get(id);
        if (b == null) return;
        b.setBackground(Ui.bg(ITEM_BG_SOFT, this, Ui.RADIUS_INNER));
        // Open tool: a tonal pill sits behind the icon instead of a frame.
        if (!(b instanceof FrameLayout)) return;
        FrameLayout box = (FrameLayout) b;
        View old = box.findViewWithTag("rail_indicator");
        if (on) {
            if (old != null) return;
            View pill = new View(this);
            pill.setTag("rail_indicator");
            pill.setBackground(Ui.bg(Ui.ACCENT_SOFT, this, Ui.RADIUS_PILL));
            box.addView(pill, 0, new FrameLayout.LayoutParams(
                    dp(40), dp(40), Gravity.CENTER));
            // Short colour bloom into the selected state, off with animations.
            pill.setAlpha(0f);
            pill.animate().alpha(1f).setDuration(anim(Ui.MOTION_BASE))
                    .setInterpolator(Ui.standard()).start();
        } else if (old != null) {
            final View pill = old;
            pill.animate().cancel();
            pill.animate().alpha(0f).setDuration(anim(Ui.MOTION_FAST))
                    .withEndAction(new Runnable() {
                        public void run() {
                            if (pill.getParent() instanceof ViewGroup) {
                                ((ViewGroup) pill.getParent()).removeView(pill);
                            }
                        }
                    }).start();
        }
    }

    /** The dock window becomes focusable only while the note editor needs IME. */
    private void setDockFocusable(boolean on) {
        if (panel == null || panelParams == null || dockFocusable == on) return;
        dockFocusable = on;
        panelParams.flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | (on ? WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                     : WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        panelParams.softInputMode = on
                ? WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                  | WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED
                : WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED;
        try {
            wm.updateViewLayout(panel, panelParams);
        } catch (Exception ignored) {
        }
    }

    /** ScrollView that never grows past the screen height. */
    private class MaxScroll extends ScrollView {
        private int maxHeight = Integer.MAX_VALUE;
        private float lastTouchY;

        MaxScroll(Context c) {
            super(c);
        }

        void setMaxHeight(int h) {
            maxHeight = h;
            requestLayout();
        }

        /**
         * While this list can still scroll in the direction of the finger,
         * keep the gesture here; otherwise the outer dock scroll takes over
         * and the whole card slides instead.
         */
        private void trackNestedScroll(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    lastTouchY = e.getY();
                    break;
                case MotionEvent.ACTION_MOVE:
                    float dy = lastTouchY - e.getY();
                    if ((dy > 0 && canScrollVertically(1))
                            || (dy < 0 && canScrollVertically(-1))) {
                        requestDisallowInterceptTouchEvent(true);
                    }
                    lastTouchY = e.getY();
                    break;
                default:
                    break;
            }
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            // The dock column must never steal a gesture that began on one
            // of its inner lists (the editor list or the menu rail): those
            // scroll on their own, including at their top and bottom edges.
            if (this == dockScroll && innerOwnsGesture(e)) return false;
            trackNestedScroll(e);
            return super.onInterceptTouchEvent(e);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            trackNestedScroll(e);
            return super.onTouchEvent(e);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int h = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED
                    ? maxHeight
                    : Math.min(MeasureSpec.getSize(heightSpec), maxHeight);
            super.onMeasure(widthSpec,
                    MeasureSpec.makeMeasureSpec(h, MeasureSpec.AT_MOST));
        }
    }

    /**
     * Small vertical scroller for the editor list. It is a plain child of the
     * tab card instead of a nested ScrollView, so it always owns its own drag
     * and can never be swallowed by the outer dock scroll.
     */
    private class EditorScroll extends FrameLayout {
        private int maxHeight = Integer.MAX_VALUE;
        private float lastY;
        private final int slop;

        EditorScroll(Context c) {
            super(c);
            slop = ViewConfiguration.get(c).getScaledTouchSlop();
            setClipChildren(true);
        }

        void setMaxHeight(int h) {
            maxHeight = h;
            requestLayout();
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int width = getDefaultSize(getSuggestedMinimumWidth(), widthSpec);
            View child = getChildCount() > 0 ? getChildAt(0) : null;
            if (child != null && child.getVisibility() != GONE) {
                // Measure the list at its real height. A plain FrameLayout
                // clamps the child to the frame, which leaves nothing to scroll.
                int cw = Math.max(0, width - getPaddingLeft() - getPaddingRight());
                child.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            }
            int childH = child != null && child.getVisibility() != GONE
                    ? child.getMeasuredHeight() : 0;
            int content = childH + getPaddingTop() + getPaddingBottom();
            int avail = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED
                    ? maxHeight : Math.min(MeasureSpec.getSize(heightSpec), maxHeight);
            int h = Math.min(content, Math.max(0, avail));
            h = Math.max(h, getSuggestedMinimumHeight());
            setMeasuredDimension(width, h);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                lastY = e.getY();
                return false;
            }
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE
                    && Math.abs(e.getY() - lastY) > slop) {
                return true;
            }
            return false;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    lastY = e.getY();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dy = lastY - e.getY();
                    lastY = e.getY();
                    scrollStep(dy);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    return true;
                default:
                    return super.onTouchEvent(e);
            }
        }

        /** Moves the list, clamped to its real content height. */
        void scrollStep(float dy) {
            View child = getChildCount() > 0 ? getChildAt(0) : null;
            if (child == null) return;
            int range = Math.max(0, child.getHeight()
                    + getPaddingTop() + getPaddingBottom() - getHeight());
            int target = clamp(Math.round(getScrollY() + dy), 0, range);
            scrollTo(0, target);
        }

        @Override
        protected int computeVerticalScrollRange() {
            View child = getChildCount() > 0 ? getChildAt(0) : null;
            return child == null ? 0 : child.getHeight();
        }

        @Override
        protected int computeVerticalScrollOffset() {
            return getScrollY();
        }

        @Override
        protected int computeVerticalScrollExtent() {
            return getHeight();
        }
    }

    // ------------------------------------------------------------ glass bits

    private LinearLayout glassCard() {
        LinearLayout col = Ui.col(this);
        col.setBackground(Ui.card(GLASS, this));
        return col;
    }

    private View header(String title, boolean back, View.OnClickListener onBack) {
        LinearLayout row = Ui.row(this);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.setPadding(dp(4), dp(2), dp(2), dp(2));

        if (back) {
            TextView b = Ui.text(this, "\u2039", Ui.TEXT_GLYPH, Ui.ACCENT, false);
            b.setGravity(Gravity.CENTER);
            b.setMinWidth(dp(48));
            b.setMinHeight(dp(48));
            b.setContentDescription("Quay lại");
            b.setOnClickListener(onBack);
            row.addView(b);
            Ui.press(b, 0.86f);
        }

        String toolId = tabButtonId(buildingTab);
        if (toolId == null && TAB_NOTEDETAIL.equals(buildingTab)) toolId = "#notes";
        if (toolId != null) {
            int group = Theme.groupColor(Side.groupOf(toolId));
            FrameLayout badge = new FrameLayout(this);
            badge.setBackground(Ui.bg(Theme.groupSoft(group), this, Ui.RADIUS_PILL));
            ImageView bi = new ImageView(this);
            bi.setImageResource(Modules.iconFor(toolId));
            bi.setColorFilter(group);
            badge.addView(bi, new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(36), dp(36));
            blp.rightMargin = dp(8);
            row.addView(badge, blp);
        }

        TextView t = Ui.text(this, title, Ui.TEXT_TITLE, Ui.TEXT, true);
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final String owner = buildingTab;
        row.addView(Kit.glyphButton(this, "\u00d7", "Đóng tab",
                new View.OnClickListener() {
            public void onClick(View v) {
                if (owner != null) closeTab(owner);
                else closePanel();
            }
        }));
        return row;
    }

    // ------------------------------------------------------------ menu panel

    /**
     * Tools visible before the menu starts scrolling. Older builds wrapped the
     * menu into extra columns, which made it too wide for the tab area (and in
     * landscape it ran off-screen), so the menu is a single scrolling column
     * now: six buttons tall, then swipe.
     */
    private static final int MENU_ROWS = 6;
    private static final int MENU_CELL_DP = 56;
    private static final int MENU_GAP_DP = 6;

    // Long-press drag-to-reorder state for the menu column.
    private View dragView;
    private int dragIndex = -1;
    private int dragBaseIndex = -1;
    private float dragBaseRawY;
    private float dragTouchRawY;
    private float dragGrabOffset;
    private int dragScrollStart;
    private LinearLayout dragColumn;
    private MaxScroll dragScroll;

    private LinearLayout buildMenu() {
        torchIcon = null;
        torchBox = null;
        caffeineIcon = null;
        caffeineBox = null;
        caffeineIconTint = Ui.ACCENT;
        caffeineBoxTint = ITEM_BG_SOFT;
        toggleIcons.clear();
        toggleBoxes.clear();
        toggleIconTint.clear();
        toggleBoxTint.clear();

        List<View> buttons = new ArrayList<>();
        menuButtons.clear();
        for (String id : Modules.menuItems(this)) {
            View b = itemButton(id);
            if (b != null) {
                b.setTag(id);
                attachReorder(b);
                buttons.add(b);
                menuButtons.put(id, b);
            }
        }

        LinearLayout card = glassCard();
        card.setBackground(Ui.bg(GLASS, Theme.OUTLINE, this, Ui.RADIUS_CARD, 1f));
        card.setPadding(dp(8), dp(8), dp(8), dp(8));

        LinearLayout column = Ui.col(this);
        column.setClipChildren(false);
        for (int i = 0; i < buttons.size(); i++) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                    dp(MENU_CELL_DP), dp(MENU_CELL_DP));
            p.bottomMargin = dp(MENU_GAP_DP);
            column.addView(buttons.get(i), p);
        }

        int pitch = dp(MENU_CELL_DP + MENU_GAP_DP);
        int rows = Math.min(MENU_ROWS, Math.max(1, buttons.size()));
        int wanted = rows * pitch - dp(MENU_GAP_DP);
        // Leave room for the pinned add button and both screen edges so the
        // menu still fits in landscape.
        int room = Math.max(dp(MENU_CELL_DP * 2), screenH() - dp(150));
        int maxHeight = Math.min(wanted, room);

        MaxScroll tools = new MaxScroll(this);
        tools.setMaxHeight(maxHeight);
        tools.setFillViewport(false);
        tools.setVerticalScrollBarEnabled(false);
        tools.setHorizontalScrollBarEnabled(false);
        // No stock scrollbar and no fade layer: the buttons themselves dim
        // near the edges (see updateMenuScrollUi), so the fade always matches
        // the real menu background instead of painting a darker patch on top.
        tools.setVerticalFadingEdgeEnabled(false);
        tools.setHorizontalFadingEdgeEnabled(false);
        tools.setClipChildren(false);
        tools.addView(column, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        card.addView(tools, new LinearLayout.LayoutParams(
                dp(MENU_CELL_DP), ViewGroup.LayoutParams.WRAP_CONTENT));
        dragColumn = column;
        dragScroll = tools;

        tools.setOnScrollChangeListener(new View.OnScrollChangeListener() {
            public void onScrollChange(View v, int x, int y, int oldX, int oldY) {
                updateMenuScrollUi();
            }
        });
        tools.post(new Runnable() {
            public void run() {
                updateMenuScrollUi();
            }
        });
        column.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            public void onLayoutChange(View v, int l, int t, int r, int b,
                    int ol, int ot, int or, int ob) {
                updateMenuScrollUi();
            }
        });

        View divider = new View(this);
        divider.setBackgroundColor(Ui.SURFACE_HIGHEST);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        dl.topMargin = dp(5);
        dl.bottomMargin = dp(7);
        card.addView(divider, dl);

        // The add/edit button sits outside the scroll view, so it stays put
        // while the tools scroll and never leaves the bottom of the menu.
        View edit = iconButton(R.drawable.ic_edit, "Sửa thanh bên",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        toggleTab(TAB_EDITOR);
                    }
                }, ITEM_BG_SOFT);
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(
                dp(MENU_CELL_DP), dp(MENU_CELL_DP));
        ep.gravity = Gravity.CENTER_HORIZONTAL;
        card.addView(edit, ep);

        paintCaffeine(false);
        for (String key : tabViews.keySet()) paintTabButton(key, true);
        return card;
    }

    /**
     * Fades the menu buttons themselves near the scroll edges: only the side
     * that still has hidden content is faded, so the top row stays solid when
     * the list is at the top and the bottom row stays solid at the end.
     */
    private void updateMenuScrollUi() {
        MaxScroll s = dragScroll;
        LinearLayout col = dragColumn;
        if (s == null || col == null) return;
        int track = s.getHeight();
        int content = col.getHeight();
        int count = col.getChildCount();
        if (track <= 0 || count == 0) return;

        int scroll = s.getScrollY();
        int maxScroll = Math.max(0, content - track);
        boolean scrollable = content > track + dp(1);
        boolean hasTop = scrollable && scroll > dp(2);
        boolean hasBottom = scrollable && scroll < maxScroll - dp(2);
        float zone = Math.max(1f, dp(44));
        float min = 0.15f;

        for (int i = 0; i < count; i++) {
            View c = col.getChildAt(i);
            if (c == dragView) continue;
            float next;
            if (!scrollable) {
                next = 1f;
            } else {
                float center = c.getTop() + c.getHeight() / 2f - scroll;
                float topF = hasTop
                        ? Math.max(0f, Math.min(1f, center / zone)) : 1f;
                float bottomF = hasBottom
                        ? Math.max(0f, Math.min(1f, (track - center) / zone)) : 1f;
                next = min + (1f - min) * Math.min(topF, bottomF);
            }
            // setAlpha invalidates the row; skip values that are visually the
            // same so a slow scroll does not redraw the whole rail every frame.
            if (Math.abs(c.getAlpha() - next) > 0.01f) c.setAlpha(next);
        }
    }

    /** Wires long-press drag so tools can be moved up or down the menu. */
    private void attachReorder(final View v) {
        v.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View view) {
                return startDrag(view);
            }
        });
        v.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View view, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        dragTouchRawY = e.getRawY();
                        view.animate().cancel();
                        view.animate().scaleX(0.90f).scaleY(0.90f)
                                .setDuration(anim(Ui.MOTION_FAST)).start();
                        break;
                    case MotionEvent.ACTION_MOVE:
                        dragTouchRawY = e.getRawY();
                        if (dragView == view) moveDrag(e.getRawY());
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        view.animate().scaleX(1f).scaleY(1f)
                                .setDuration(anim(Ui.MOTION_BASE))
                                .setInterpolator(Ui.emphasizedDecelerate())
                                .start();
                        if (dragView == view) finishDrag();
                        break;
                    default:
                        break;
                }
                return false;
            }
        });
    }

    private boolean startDrag(View v) {
        if (dragColumn == null || dragColumn.indexOfChild(v) < 0) return false;
        dragView = v;
        dragIndex = dragColumn.indexOfChild(v);
        dragBaseIndex = dragIndex;
        dragBaseRawY = dragTouchRawY;
        dragScrollStart = dragScroll == null ? 0 : dragScroll.getScrollY();
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        dragGrabOffset = dragTouchRawY - loc[1];
        v.setAlpha(0.92f);
        v.setTranslationZ(dp(10));
        v.animate().scaleX(1.06f).scaleY(1.06f)
                .setDuration(anim(Ui.MOTION_FAST))
                .setInterpolator(Ui.emphasizedDecelerate()).start();
        if (dragScroll != null) {
            dragScroll.requestDisallowInterceptTouchEvent(true);
        }
        Ui.pop(v);
        toast("Kéo lên/xuống để đổi thứ tự");
        return true;
    }

    private void moveDrag(float rawY) {
        if (dragView == null || dragColumn == null) return;
        int pitch = Math.max(1, dp(MENU_CELL_DP + MENU_GAP_DP));

        // Keep the lifted button under the finger even when its slot changes
        // or the list auto-scrolls, so the drag feels continuous.
        int[] loc = new int[2];
        dragView.getLocationOnScreen(loc);
        dragView.setTranslationY(dragView.getTranslationY()
                + (rawY - dragGrabOffset - loc[1]));

        int scrolled = (dragScroll == null ? 0 : dragScroll.getScrollY()) - dragScrollStart;
        int count = dragColumn.getChildCount();
        int target = dragBaseIndex
                + Math.round((rawY - dragBaseRawY + scrolled) / pitch);
        target = clamp(target, 0, Math.max(0, count - 1));

        while (dragIndex < target && dragIndex + 1 < count) {
            View sibling = dragColumn.getChildAt(dragIndex + 1);
            dragColumn.removeView(sibling);
            dragColumn.addView(sibling, dragIndex);
            slideToSlot(sibling, pitch);
            dragIndex++;
        }
        while (dragIndex > target && dragIndex - 1 >= 0) {
            View sibling = dragColumn.getChildAt(dragIndex - 1);
            dragColumn.removeView(sibling);
            dragColumn.addView(sibling, dragIndex);
            slideToSlot(sibling, -pitch);
            dragIndex--;
        }

        if (dragScroll != null) {
            int[] sloc = new int[2];
            dragScroll.getLocationOnScreen(sloc);
            int top = sloc[1];
            int bottom = top + dragScroll.getHeight();
            if (rawY < top + dp(46)) dragScroll.scrollBy(0, -dp(6));
            else if (rawY > bottom - dp(46)) dragScroll.scrollBy(0, dp(6));
        }
    }

    /**
     * Makes a neighbour appear to slide from its old slot into the new one:
     * the layout already moved it, so a matching start offset animates back
     * to zero.
     */
    private void slideToSlot(final View sibling, int oldOffsetPx) {
        sibling.animate().cancel();
        Ui.hw(sibling);
        sibling.setTranslationY(oldOffsetPx);
        sibling.animate().translationY(0f)
                .setDuration(anim(Ui.MOTION_BASE))
                .setInterpolator(Motion.spring(Motion.DAMPING_PANEL, Ui.MOTION_BASE))
                .withEndAction(new Runnable() {
                    public void run() {
                        Ui.sw(sibling);
                    }
                })
                .start();
    }

    private void finishDrag() {
        View v = dragView;
        LinearLayout col = dragColumn;
        dragView = null;
        dragIndex = -1;
        dragBaseIndex = -1;
        if (dragScroll != null) {
            dragScroll.requestDisallowInterceptTouchEvent(false);
        }
        if (v != null) {
            v.setAlpha(1f);
            Ui.hw(v);
            v.animate().translationY(0f).translationZ(0f)
                    .scaleX(1f).scaleY(1f)
                    .setDuration(anim(Ui.MOTION_BASE))
                    .setInterpolator(Motion.spring(Motion.DAMPING_PANEL, Ui.MOTION_BASE))
                    .withEndAction(new Runnable() {
                        public void run() {
                            if (dragView == null) Ui.sw(v);
                        }
                    })
                    .start();
        }
        if (col == null) return;
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < col.getChildCount(); i++) {
            Object tag = col.getChildAt(i).getTag();
            if (tag instanceof String) ids.add((String) tag);
        }
        if (ids.isEmpty()) return;
        // Keep items that had no visible button (e.g. an uninstalled shortcut)
        // at the end instead of dropping them from the saved list.
        for (String id : Side.items(this)) {
            if (!ids.contains(id)) ids.add(id);
        }
        Side.setItems(this, ids);
        toast("Đã lưu thứ tự tiện ích");
        handler.postDelayed(new Runnable() {
            public void run() {
                rebuildDockMenu();
            }
        }, 190);
    }

    private View itemButton(final String id) {
        if (id.startsWith("app:")) {
            String pkg = id.substring(4);
            Drawable icon = Apps.iconOf(this, pkg);
            if (icon == null) return null;
            return iconButton(icon, Apps.labelOf(this, pkg), new View.OnClickListener() {
                public void onClick(View v) {
                    Apps.launch(SidebarService.this, id.substring(4));
                    closePanel();
                }
            }, ITEM_BG_SOFT);
        }

        if ("#torch".equals(id)) {
            torchIcon = new ImageView(this);
            torchIcon.setImageResource(R.drawable.ic_flash);
            View b = iconButton(torchIcon, "Đèn pin", new View.OnClickListener() {
                public void onClick(View v) {
                    perform(id);
                }
            }, ITEM_BG_SOFT);
            torchBox = b;
            paintTorch(Torch.isOn(), false);
            return b;
        }

        if ("#caffeine".equals(id)) {
            caffeineIcon = new ImageView(this);
            caffeineIcon.setImageResource(R.drawable.ic_caffeine);
            View b = iconButton(caffeineIcon, "Giữ sáng màn hình",
                    new View.OnClickListener() {
                        public void onClick(View v) {
                            toggleCaffeine();
                        }
                    }, ITEM_BG_SOFT);
            caffeineBox = b;
            paintCaffeine(false);
            return b;
        }

        final int iconRes;
        switch (id) {
            case "#notes":
                iconRes = R.drawable.ic_note;
                break;
            case "#timer":
                iconRes = R.drawable.ic_timer;
                break;
            case "#convert":
                iconRes = R.drawable.ic_convert;
                break;
            case "#shot":
                iconRes = R.drawable.ic_camera;
                break;
            case "#volume":
                iconRes = R.drawable.ic_volume;
                break;
            case "#hud":
                iconRes = R.drawable.ic_stats;
                break;
            case "#ringer":
                iconRes = R.drawable.ic_ringer;
                break;
            case "#color":
                iconRes = R.drawable.ic_dropper;
                break;
            case "#lock":
                iconRes = R.drawable.ic_lock;
                break;
            case "#ruler":
                iconRes = R.drawable.ic_ruler;
                break;
            case "#tally":
                iconRes = R.drawable.ic_tally;
                break;
            case "#clip":
                iconRes = R.drawable.ic_clip;
                break;
            case "#black":
                iconRes = R.drawable.ic_black;
                break;
            case "#qr":
                iconRes = R.drawable.ic_qr;
                break;
            case "#crosshair":
                iconRes = R.drawable.ic_crosshair;
                break;
            case "#timers":
                iconRes = R.drawable.ic_multitimer;
                break;
            case "#brightness":
                iconRes = R.drawable.ic_brightness;
                break;
            case "#rotate":
                iconRes = R.drawable.ic_rotate;
                break;
            case "#dnd":
                iconRes = R.drawable.ic_dnd;
                break;
            case "#autoclick":
                iconRes = R.drawable.ic_autoclick;
                break;
            case "#secure":
                iconRes = R.drawable.ic_secure;
                break;
            case "#battery":
                iconRes = R.drawable.ic_battery_alert;
                break;
            case "#refimage":
                iconRes = R.drawable.ic_refimage;
                break;
            case "#side":
                iconRes = R.drawable.ic_side;
                break;
            case "#sticky":
                iconRes = R.drawable.ic_sticky;
                break;
            case "#menu":
                iconRes = R.drawable.ic_settings;
                break;
            default:
                return null;
        }

        View.OnClickListener click = new View.OnClickListener() {
            public void onClick(View v) {
                perform(id);
            }
        };
        if (statefulToggle(id)) {
            ImageView icon = new ImageView(this);
            icon.setImageResource(iconRes);
            View box = iconButton(icon, Side.labelOf(id), click, ITEM_BG_SOFT);
            toggleIcons.put(id, icon);
            toggleBoxes.put(id, box);
            toggleIconTint.put(id, Ui.ACCENT);
            toggleBoxTint.put(id, ITEM_BG_SOFT);
            paintToggle(id, toggleOn(id), false);
            return box;
        }
        int group = Theme.groupColor(Side.groupOf(id));
        return iconButton(iconRes, Side.labelOf(id), click,
                Theme.groupSoft(group), group);
    }

    private boolean statefulToggle(String id) {
        return "#hud".equals(id) || "#crosshair".equals(id)
                || "#brightness".equals(id) || "#rotate".equals(id)
                || "#dnd".equals(id) || "#autoclick".equals(id)
                || "#refimage".equals(id) || "#sticky".equals(id);
    }

    private boolean toggleOn(String id) {
        if ("#hud".equals(id)) return hudView != null;
        if ("#crosshair".equals(id)) return crosshairView != null;
        if ("#brightness".equals(id)) return lockPrefs().getBoolean("bright", false);
        if ("#rotate".equals(id)) return lockPrefs().getBoolean("rotate", false);
        if ("#dnd".equals(id)) return dndOn();
        if ("#autoclick".equals(id)) return autoRunning;
        if ("#refimage".equals(id)) return refPinned;
        if ("#sticky".equals(id)) return stickyOn;
        return false;
    }

    private boolean dndOn() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null || !nm.isNotificationPolicyAccessGranted()) return false;
        try {
            int filter = nm.getCurrentInterruptionFilter();
            return filter != NotificationManager.INTERRUPTION_FILTER_ALL
                    && filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN;
        } catch (Exception e) {
            return false;
        }
    }

    private int toggleColor(String id) {
        if ("#crosshair".equals(id) || "#autoclick".equals(id)
                || "#refimage".equals(id) || "#sticky".equals(id)) return TOGGLE_CYAN;
        if ("#dnd".equals(id)) return TOGGLE_AMBER;
        return TOGGLE_GREEN;
    }

    private int toggleBoxColor(String id) {
        if ("#crosshair".equals(id) || "#autoclick".equals(id)
                || "#refimage".equals(id) || "#sticky".equals(id)) return TOGGLE_CYAN_BOX;
        if ("#dnd".equals(id)) return TOGGLE_AMBER_BOX;
        return TOGGLE_GREEN_BOX;
    }

    /** Colours a toggle menu icon green/cyan/amber while the feature is on. */
    private void paintToggle(String id, boolean on, boolean animate) {
        final ImageView icon = toggleIcons.get(id);
        final View box = toggleBoxes.get(id);
        if (icon == null || box == null) return;
        box.setContentDescription(Side.labelOf(id) + (on ? " · đang bật" : " · đang tắt"));
        setToggleBadge(box, on);
        final int iconTo = on ? toggleColor(id) : Ui.ACCENT;
        final int boxTo = on ? toggleBoxColor(id) : ITEM_BG_SOFT;

        if (!animate) {
            toggleIconTint.put(id, iconTo);
            toggleBoxTint.put(id, boxTo);
            icon.setColorFilter(iconTo);
            setBoxColor(box, boxTo);
            return;
        }

        Integer storedIcon = toggleIconTint.get(id);
        Integer storedBox = toggleBoxTint.get(id);
        final int iconFrom = storedIcon == null ? Ui.ACCENT : storedIcon;
        final int boxFrom = storedBox == null ? ITEM_BG_SOFT : storedBox;
        final String key = id;
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(anim(Ui.MOTION_BASE));
        a.setInterpolator(Ui.standard());
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator va) {
                float t = va.getAnimatedFraction();
                int iconColor = blend(iconFrom, iconTo, t);
                int boxColor = blend(boxFrom, boxTo, t);
                toggleIconTint.put(key, iconColor);
                toggleBoxTint.put(key, boxColor);
                ImageView currentIcon = toggleIcons.get(key);
                View currentBox = toggleBoxes.get(key);
                if (currentIcon != null) currentIcon.setColorFilter(iconColor);
                if (currentBox != null) setBoxColor(currentBox, boxColor);
            }
        });
        a.start();
        Ui.pop(box);
    }

    private void perform(String id) {
        if ("#torch".equals(id)) {
            if (checkSelfPermission(android.Manifest.permission.CAMERA)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                toast("Cấp quyền Camera trong app trước");
                return;
            }
            if (Torch.id(this) == null) {
                toast("Máy không có đèn flash");
                return;
            }
            if (Torch.toggle(this)) {
                paintTorch(Torch.isOn(), true);
            } else {
                toast("Không bật được đèn pin");
            }
            return; // keep panel open for another toggle
        }

        if ("#notes".equals(id)) {
            toggleTab(TAB_NOTES);
            return;
        }

        if ("#shot".equals(id) || "#capture".equals(id)) {
            toggleTab(TAB_SHOT);
            return;
        }
        if ("#volume".equals(id)) {
            toggleTab(TAB_VOLUME);
            return;
        }
        if ("#tally".equals(id)) {
            toggleTab(TAB_TALLY);
            return;
        }
        if ("#clip".equals(id)) {
            toggleTab(TAB_CLIP);
            return;
        }
        if ("#qr".equals(id)) {
            toggleTab(TAB_QR);
            return;
        }
        if ("#crosshair".equals(id)) {
            toggleTab(TAB_CROSSHAIR);
            return;
        }
        if ("#timers".equals(id)) {
            toggleTab(TAB_TIMERS);
            return;
        }
        if ("#brightness".equals(id)) {
            toggleBrightnessLock();
            return;
        }
        if ("#rotate".equals(id)) {
            toggleRotationLock();
            return;
        }
        if ("#dnd".equals(id)) {
            toggleDnd();
            return;
        }
        if ("#autoclick".equals(id)) {
            toggleTab(TAB_AUTOCLICK);
            return;
        }
        if ("#secure".equals(id)) {
            toggleTab(TAB_SECURE);
            return;
        }
        if ("#battery".equals(id)) {
            toggleTab(TAB_BATTERY);
            return;
        }
        if ("#refimage".equals(id)) {
            toggleTab(TAB_REFIMAGE);
            return;
        }
        if ("#side".equals(id)) {
            switchSidebarSide();
            return;
        }
        if ("#sticky".equals(id)) {
            toggleTab(TAB_STICKY);
            return;
        }
        if ("#ruler".equals(id)) {
            closePanel(false);
            handler.postDelayed(new Runnable() {
                public void run() {
                    hideHandleForCapture();
                    startRuler();
                }
            }, 240);
            return;
        }
        if ("#black".equals(id)) {
            closePanel(false);
            handler.postDelayed(new Runnable() {
                public void run() {
                    hideHandleForCapture();
                    startBlackScreen();
                }
            }, 240);
            return;
        }
        if ("#hud".equals(id)) {
            toggleHud();
            return;
        }
        if ("#ringer".equals(id)) {
            cycleRinger();
            return;
        }
        if ("#caffeine".equals(id)) {
            toggleCaffeine();
            return;
        }
        if ("#color".equals(id)) {
            startColorPick();
            return;
        }
        if ("#lock".equals(id)) {
            closePanel(false);
            handler.postDelayed(new Runnable() {
                public void run() {
                    enableTouchLock();
                }
            }, 240);
            return;
        }

        Class<?> target = null;
        if ("#timer".equals(id)) target = StopwatchActivity.class;
        else if ("#convert".equals(id)) target = ConverterActivity.class;
        else if ("#menu".equals(id)) target = MainActivity.class;

        if (target != null) open(target);
        closePanel();
    }

    private void open(Class<?> c) {
        try {
            Intent i = new Intent(this, c);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            toast("Không mở được");
        }
    }

    // ------------------------------------------------------------ quick note tab

    // ------------------------------------------------------------ notes tab (left)

    private int notesWidth() {
        return Math.min(screenW() - dp(48), dp(320));
    }

    private void openNotes() {
        if (tabViews.containsKey(TAB_NOTES)) return;
        buildingTab = TAB_NOTES;
        LinearLayout card = buildNotesPage();
        buildingTab = null;
        addTab(TAB_NOTES, card);
    }

    private LinearLayout buildNotesPage() {
        LinearLayout wrap = glassCard();
        wrap.setPadding(dp(12), dp(10), dp(12), dp(10));

        wrap.addView(header("Ghi chú", false, null));

        final EditText quick = new EditText(this);
        quick.setBackground(Ui.inner(ITEM_BG_SOFT, this));
        quick.setTextColor(Ui.TEXT);
        quick.setHintTextColor(0xB3AAB3C4);
        quick.setHint("Viết ghi chú mới...");
        quick.setTextSize(Ui.TEXT_BODY);
        quick.setGravity(Gravity.TOP | Gravity.START);
        quick.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        quick.setMinLines(2);
        quick.setMaxLines(3);
        quick.setPadding(dp(10), dp(8), dp(10), dp(8));

        LinearLayout quickRow = Ui.row(this);
        quickRow.addView(quick, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView quickSave = pill("Lưu", true);
        quickSave.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String text = quick.getText().toString();
                if (TextUtils.isEmpty(text.trim())) {
                    toast("Chưa có nội dung");
                    return;
                }
                Notes.insert(SidebarService.this, text);
                quick.setText("");
                renderNotes();
                toast("Đã lưu ghi chú");
            }
        });
        LinearLayout.LayoutParams qslp = Ui.lp(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qslp.leftMargin = dp(8);
        quickRow.addView(quickSave, qslp);
        LinearLayout.LayoutParams qrp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qrp.topMargin = dp(8);
        qrp.bottomMargin = dp(4);
        wrap.addView(quickRow, qrp);

        TextView hint = Ui.text(this, "Chạm để xem · × để xoá", Ui.TEXT_CAPTION, Ui.MUTED, false);
        hint.setLayoutParams(Ui.lp());
        Ui.margin(this, hint, 2, 2, 0, 6);
        wrap.addView(hint);

        MaxScroll sv = new MaxScroll(this);
        sv.setVerticalFadingEdgeEnabled(true);
        sv.setFadingEdgeLength(dp(24));
        sv.setFillViewport(false);
        LinearLayout list = Ui.col(this);
        list.setPadding(0, 0, 0, dp(Ui.SPACE_8));
        list.setClipToPadding(false);
        notesList = list;
        sv.addView(list, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        sv.setMaxHeight(tabScrollMax());
        wrap.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView all = Ui.text(this, "Mở màn ghi chú đầy đủ", Ui.TEXT_CAPTION, Ui.ACCENT, false);
        all.setPadding(dp(2), dp(12), 0, dp(2));
        all.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                closePanel();
                open(NotesActivity.class);
            }
        });
        wrap.addView(all);
        Ui.press(all, 0.96f);

        renderNotes();
        return wrap;
    }

    private LinearLayout notesList;

    private void renderNotes() {
        if (notesList == null) return;
        notesList.removeAllViews();
        List<Notes.Note> notes = Notes.load(this);

        if (notes.isEmpty()) {
            TextView empty = Ui.text(this, "Chưa có ghi chú nào", Ui.TEXT_BODY, Ui.MUTED, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(28), 0, dp(28));
            notesList.addView(empty, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return;
        }

        for (final Notes.Note note : notes) {
            LinearLayout row = Ui.row(this);
            row.setPadding(dp(8), dp(8), dp(2), dp(8));
            row.setBackground(Ui.inner(ITEM_BG_SOFT, this));

            LinearLayout col = Ui.col(this);
            TextView body = Ui.text(this, note.text, Ui.TEXT_BODY, Ui.TEXT, false);
            body.setMaxLines(2);
            body.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(body);

            TextView time = Ui.text(this, when(note.time), Ui.TEXT_CAPTION, Ui.MUTED, false);
            time.setLayoutParams(Ui.lp());
            Ui.margin(this, time, 0, 4, 0, 0);
            col.addView(time);

            row.addView(col, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            final TextView del = Ui.text(this, "\u00d7", Ui.TEXT_TITLE, 0xFF8B94A7, false);
            del.setGravity(Gravity.CENTER);
            del.setPadding(dp(12), dp(4), dp(9), dp(4));
            del.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Notes.delete(SidebarService.this, note);
                    toast("Đã xoá ghi chú");
                    renderNotes();
                }
            });
            row.addView(del);
            Ui.press(del, 0.82f);

            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    openNoteDetail(note);
                }
            });
            row.setClickable(true);
            Ui.press(row, 0.98f);

            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            p.bottomMargin = dp(6);
            notesList.addView(row, p);
        }
    }

    private void openNoteDetail(final Notes.Note note) {
        buildingTab = TAB_NOTEDETAIL;
        LinearLayout wrap = glassCard();
        wrap.setPadding(dp(14), dp(10), dp(14), dp(12));

        wrap.addView(header("Ghi chú", true, new View.OnClickListener() {
            public void onClick(View v) {
                closeTab(TAB_NOTEDETAIL);
            }
        }));

        TextView time = Ui.text(this, when(note.time), Ui.TEXT_CAPTION, Ui.MUTED, false);
        time.setLayoutParams(Ui.lp());
        Ui.margin(this, time, 2, 2, 0, 6);
        wrap.addView(time);

        MaxScroll sv = new MaxScroll(this);
        TextView body = Ui.text(this, note.text, Ui.TEXT_BODY, Ui.TEXT, false);
        body.setLineSpacing(dp(4), 1f);
        int pad = dp(10);
        body.setPadding(pad, pad, pad, pad);
        body.setBackground(Ui.bg(Ui.SURFACE_HI, this, Ui.RADIUS_INNER));
        sv.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        sv.setMaxHeight(tabScrollMax());
        wrap.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView del = Ui.text(this, "Xoá ghi chú", Ui.TEXT_CAPTION, Ui.DANGER, false);
        del.setGravity(Gravity.CENTER);
        del.setPadding(0, dp(12), 0, dp(4));
        del.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Notes.delete(SidebarService.this, note);
                toast("Đã xoá ghi chú");
                closeTab(TAB_NOTEDETAIL);
                renderNotes();
            }
        });
        wrap.addView(del);
        Ui.press(del, 0.96f);

        buildingTab = null;
        closeTab(TAB_NOTEDETAIL);
        addTab(TAB_NOTEDETAIL, wrap);
    }

    private String when(long t) {
        if (t <= 0) return "";
        long d = System.currentTimeMillis() - t;
        if (d < 60000L) return "vừa xong";
        if (d < 3600000L) return (d / 60000L) + " phút trước";
        if (d < 86400000L) return (d / 3600000L) + " giờ trước";
        return new SimpleDateFormat("d MMM, HH:mm", new Locale("vi", "VN")).format(new Date(t));
    }


    // ------------------------------------------------------------ screenshot tab (left)

    private int captureWidth() {
        return Math.min(screenW() - dp(40), dp(360));
    }

    private void openShot() {
        if (tabViews.containsKey(TAB_SHOT)) return;
        buildingTab = TAB_SHOT;
        LinearLayout card = buildShotPanel();
        buildingTab = null;
        addTab(TAB_SHOT, card);
    }

    private LinearLayout buildShotPanel() {
        LinearLayout card = glassCard();
        card.setPadding(dp(14), dp(12), dp(14), dp(16));

        card.addView(header("Chụp màn hình", false, null));

        boolean ready = ShotService.ready();
        TextView hint = Ui.text(this, ready
                ? "Ảnh lưu ngay, không hỏi quyền. Tay nắm tự ẩn khi chụp."
                : "Bật Trợ năng cho Essentials một lần để chụp không popup.",
                11, ready ? Ui.MUTED : 0xFFFFC57A, false);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = dp(2);
        hp.bottomMargin = dp(12);
        card.addView(hint, hp);

        LinearLayout full = shotButton("Chụp toàn màn hình",
                "Cả màn hình, đúng độ phân giải máy " + screenW() + "×" + screenH(), true);
        full.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startShotAction(false);
            }
        });
        card.addView(full, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(60)));

        LinearLayout region = shotButton("Chọn vùng",
                "Kéo khung trên màn hình rồi bấm Lưu vùng chọn", false);
        region.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startShotAction(true);
            }
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(60));
        rlp.topMargin = dp(10);
        card.addView(region, rlp);

        TextView path = Ui.text(this, "Pictures/Essentials", Ui.TEXT_CAPTION, Ui.MUTED, false);
        path.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        pp.topMargin = dp(12);
        card.addView(path, pp);

        return card;
    }

    private LinearLayout shotButton(String title, String sub, boolean primary) {
        LinearLayout b = Ui.col(this);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setBackground(Ui.bg(primary ? Ui.ACCENT_SOFT : Ui.SURFACE_HI,
                this, Ui.RADIUS_INNER));
        b.setPadding(dp(14), dp(9), dp(14), dp(9));

        TextView t = Ui.text(this, title, Ui.TEXT_BODY, primary ? Ui.TEXT : Ui.TEXT, true);
        t.setLayoutParams(Ui.lp());
        b.addView(t);

        TextView s = Ui.text(this, sub, Ui.TEXT_CAPTION, Ui.MUTED, false);
        s.setLayoutParams(Ui.lp());
        Ui.margin(this, s, 0, 3, 0, 0);
        b.addView(s);

        b.setClickable(true);
        Ui.press(b, 0.97f);
        return b;
    }

    // ------------------------------------------------------------ shot runtime

    private View pickRoot;
    private Bitmap freezeBmp;
    private boolean shotBusy;
    private int lastConfigW = -1;
    private int lastConfigH = -1;
    private float lastConfigFont = -1f;
    private int lastConfigDensity = -1;

    private void startShotAction(final boolean region) {
        if (!ShotService.ready()) {
            toast("Bật Trợ năng cho Essentials một lần rồi thử lại");
            openAccessibilitySettings();
            closePanel(false);
            return;
        }
        if (shotBusy) return;
        shotBusy = true;
        closePanel(false);
        hideHandleForCapture();
        if (hudView != null) hudView.setVisibility(View.GONE);
        if (region) {
            // Freeze first: the screenshot is taken a beat after the panel is
            // removed, then the picker draws that exact frame. Whatever was on
            // screen at the tap stays put while the user drags a rectangle.
            handler.postDelayed(new Runnable() {
                public void run() {
                    freezeShotPicker();
                }
            }, 90);
        } else {
            handler.postDelayed(new Runnable() {
                public void run() {
                    grabShot(null);
                }
            }, 420);
        }
    }

    private void openAccessibilitySettings() {
        try {
            Intent i = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            toast("Mở Cài đặt → Trợ năng để bật Essentials");
        }
    }

    private void grabShot(final Rect crop) {
        ShotService.take(new ShotService.ShotCallback() {
            public void onShot(Bitmap bmp) {
                saveShot(bmp, crop);
            }

            public void onFail(String message) {
                shotBusy = false;
                toast(message);
                restoreAfterCapture();
            }
        });
    }

    /**
     * Crops the frozen frame using the same stretch the picker drew, so the
     * saved region is exactly the rectangle the user saw, even when the
     * screenshot was captured without the status bar or at a lower resolution.
     */
    private void saveFrozenShot(Bitmap frozen, Rect crop, int viewW, int viewH) {
        Bitmap out = frozen;
        if (crop != null) {
            try {
                int w = frozen.getWidth();
                int h = frozen.getHeight();
                float scale = Math.min(viewW / (float) Math.max(1, w),
                        viewH / (float) Math.max(1, h));
                if (scale <= 0f) scale = 1f;
                float drawnW = w * scale;
                float drawnH = h * scale;
                float offX = (viewW - drawnW) / 2f;
                float offY = (viewH - drawnH) / 2f;
                int l = clamp(Math.round((crop.left - offX) / scale), 0, w - 2);
                int t = clamp(Math.round((crop.top - offY) / scale), 0, h - 2);
                int r = clamp(Math.round((crop.right - offX) / scale), l + 2, w);
                int b = clamp(Math.round((crop.bottom - offY) / scale), t + 2, h);
                out = Bitmap.createBitmap(frozen, l, t, r - l, b - t);
            } catch (Exception ignored) {
                out = frozen;
            }
        }
        String path = Shots.saveImage(this, out);
        if (out != frozen) out.recycle();
        if (!frozen.isRecycled()) frozen.recycle();
        shotBusy = false;
        toast(path != null ? "Đã lưu: " + path : "Không lưu được ảnh");
        restoreAfterCapture();
    }

    private void saveShot(Bitmap bmp, Rect crop) {
        Bitmap out = bmp;
        if (crop != null) {
            Rect c = new Rect(crop);
            // The picker reports physical screen coordinates, but the
            // accessibility screenshot can be captured at a different size
            // (system bars, cutouts, reduced-resolution screenshots). Map the
            // rectangle onto the bitmap instead of assuming 1:1 pixels, which
            // used to shift the result upwards on some displays.
            DisplayMetrics dm = new DisplayMetrics();
            try {
                wm.getDefaultDisplay().getRealMetrics(dm);
            } catch (Exception e) {
                dm = getResources().getDisplayMetrics();
            }
            if (dm.widthPixels > 0 && dm.heightPixels > 0
                    && (dm.widthPixels != out.getWidth()
                    || dm.heightPixels != out.getHeight())) {
                float rx = out.getWidth() / (float) dm.widthPixels;
                float ry = out.getHeight() / (float) dm.heightPixels;
                if (Math.abs(rx - ry) < 0.01f) {
                    // Uniformly downscaled screenshot: scale the rectangle.
                    c.left = Math.round(c.left * rx);
                    c.top = Math.round(c.top * ry);
                    c.right = Math.round(c.right * rx);
                    c.bottom = Math.round(c.bottom * ry);
                } else {
                    // The bitmap is the display minus one or more system bars,
                    // so it still starts at the top-left corner. Only the
                    // status bar moves the origin downwards.
                    int statusH = systemBarHeight("status_bar_height");
                    int navH = systemBarHeight("navigation_bar_height");
                    int lostH = dm.heightPixels - out.getHeight();
                    if (statusH > 0 && (Math.abs(lostH - statusH) <= dp(2)
                            || (navH > 0
                            && Math.abs(lostH - statusH - navH) <= dp(2)))) {
                        c.top -= statusH;
                        c.bottom -= statusH;
                    }
                }
            }
            c.left = Math.max(0, Math.min(c.left, out.getWidth() - 2));
            c.top = Math.max(0, Math.min(c.top, out.getHeight() - 2));
            c.right = Math.max(c.left + 2, Math.min(c.right, out.getWidth()));
            c.bottom = Math.max(c.top + 2, Math.min(c.bottom, out.getHeight()));
            try {
                Bitmap cut = Bitmap.createBitmap(out, c.left, c.top,
                        c.right - c.left, c.bottom - c.top);
                out.recycle();
                out = cut;
            } catch (Exception ignored) {
            }
        }
        String path = Shots.saveImage(this, out);
        out.recycle();
        if (bmp != out && !bmp.isRecycled()) bmp.recycle();
        shotBusy = false;
        toast(path != null ? "Đã lưu: " + path : "Không lưu được ảnh");
        restoreAfterCapture();
    }

    /** Captures one frame so the region picker works on a still image. */
    private void freezeShotPicker() {
        ShotService.take(new ShotService.ShotCallback() {
            public void onShot(Bitmap bmp) {
                if (bmp == null) {
                    shotBusy = false;
                    toast("Không chụp được màn hình");
                    restoreAfterCapture();
                    return;
                }
                showShotPicker(bmp);
            }

            public void onFail(String message) {
                shotBusy = false;
                toast(message);
                restoreAfterCapture();
            }
        });
    }

    private void showShotPicker(final Bitmap frozen) {
        final FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        if (frozen != null) {
            freezeBmp = frozen;
            ImageView still = new ImageView(this);
            // FIT_CENTER keeps the aspect ratio: stretching the frame to the
            // window made the picture look squashed. The crop maths below uses
            // the same fit so the saved region matches what is visible.
            still.setScaleType(ImageView.ScaleType.FIT_CENTER);
            still.setImageBitmap(frozen);
            root.addView(still, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }
        final PickView pick = new PickView(this);
        root.addView(pick, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final TextView hint = Ui.text(this, "Kéo để chọn vùng cần chụp", Ui.TEXT_BODY, Ui.TEXT, false);
        hint.setGravity(Gravity.CENTER);
        hint.setBackground(Ui.inner(Ui.SURFACE_HIGHEST, this));
        hint.setPadding(dp(14), dp(8), dp(14), dp(8));
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        hp.topMargin = dp(42);
        root.addView(hint, hp);

        final LinearLayout bar = Ui.row(this);
        bar.setBackground(Ui.inner(Ui.SURFACE_HIGHEST, this));
        bar.setPadding(dp(6), dp(6), dp(6), dp(6));
        bar.setVisibility(View.GONE);

        TextView cancel = Ui.text(this, "Huỷ", Ui.TEXT_BODY, Ui.MUTED, false);
        cancel.setPadding(dp(18), dp(10), dp(18), dp(10));
        cancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                removeShotPicker();
                shotBusy = false;
                toast("Đã huỷ");
                restoreAfterCapture();
            }
        });
        bar.addView(cancel);
        Ui.press(cancel, 0.94f);

        TextView ok = Ui.text(this, "Lưu vùng chọn", Ui.TEXT_BODY, Ui.ON_ACCENT, true);
        ok.setGravity(Gravity.CENTER);
        ok.setBackground(Ui.bg(Ui.ACCENT, this, Ui.RADIUS_PILL));
        ok.setPadding(dp(18), dp(10), dp(18), dp(10));
        ok.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                final Rect r = pick.selection();
                if (r == null || r.width() < dp(8) || r.height() < dp(8)) {
                    toast("Vùng chọn quá nhỏ");
                    return;
                }
                Bitmap still = freezeBmp;
                freezeBmp = null;
                int viewW = pick.getWidth();
                int viewH = pick.getHeight();
                removeShotPicker();
                if (still != null) {
                    saveFrozenShot(still, r, viewW, viewH);
                } else {
                    handler.postDelayed(new Runnable() {
                        public void run() {
                            grabShot(r);
                        }
                    }, 350);
                }
            }
        });
        bar.addView(ok);
        Ui.press(ok, 0.94f);

        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        bp.bottomMargin = dp(48);
        root.addView(bar, bp);

        pick.onSelection = new Runnable() {
            public void run() {
                hint.setVisibility(View.GONE);
                bar.setVisibility(View.VISIBLE);
                bar.setAlpha(0f);
                bar.animate().alpha(1f).setDuration(anim(Ui.MOTION_BASE)).start();
            }
        };

        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                TYPE, WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_FULLSCREEN
                | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        try {
            wm.addView(root, lp);
            pickRoot = root;
        } catch (Exception e) {
            shotBusy = false;
            toast("Không mở được vùng chọn");
            restoreAfterCapture();
        }
    }

    private void removeShotPicker() {
        if (pickRoot != null) {
            try {
                Ui.cancel(pickRoot);                wm.removeView(pickRoot);
            } catch (Exception ignored) {
            }
            pickRoot = null;
        }
        if (freezeBmp != null) {
            freezeBmp.recycle();
            freezeBmp = null;
        }
    }

    /** Dim overlay with a draggable rectangle. */
    private class PickView extends View {
        private final Paint dim = new Paint();
        private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF sel = new RectF();
        private final RectF rawSel = new RectF();
        private float startX, startY;
        private float rawStartX, rawStartY;
        private boolean dragging;
        Runnable onSelection;

        PickView(Context c) {
            super(c);
            dim.setColor(0x99000000);
            border.setStyle(Paint.Style.STROKE);
            border.setStrokeWidth(dp(2));
            border.setColor(Ui.ACCENT);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (sel.width() < 2 || sel.height() < 2) {
                canvas.drawRect(0, 0, w, h, dim);
                return;
            }
            canvas.drawRect(0, 0, w, sel.top, dim);
            canvas.drawRect(0, sel.bottom, w, h, dim);
            canvas.drawRect(0, sel.top, sel.left, sel.bottom, dim);
            canvas.drawRect(sel.right, sel.top, w, sel.bottom, dim);
            canvas.drawRect(sel, border);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    startX = e.getX();
                    startY = e.getY();
                    rawStartX = e.getRawX();
                    rawStartY = e.getRawY();
                    sel.set(startX, startY, startX, startY);
                    rawSel.set(rawStartX, rawStartY, rawStartX, rawStartY);
                    dragging = true;
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!dragging) return true;
                    sel.set(Math.min(startX, e.getX()), Math.min(startY, e.getY()),
                            Math.max(startX, e.getX()), Math.max(startY, e.getY()));
                    rawSel.set(Math.min(rawStartX, e.getRawX()),
                            Math.min(rawStartY, e.getRawY()),
                            Math.max(rawStartX, e.getRawX()),
                            Math.max(rawStartY, e.getRawY()));
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                    dragging = false;
                    invalidate();
                    if (onSelection != null && sel.width() > dp(8) && sel.height() > dp(8)) {
                        onSelection.run();
                    }
                    return true;
                default:
                    return false;
            }
        }

        Rect selection() {
            if (rawSel.width() < 2 || rawSel.height() < 2) return null;
            // Raw coordinates are in display space, unaffected by any window
            // origin offset introduced by the overlay flags.
            return new Rect(Math.round(rawSel.left), Math.round(rawSel.top),
                    Math.round(rawSel.right), Math.round(rawSel.bottom));
        }
    }

    // ------------------------------------------------------------ system actions

    /** Closes the menu, waits for the overlay to slide away, then fires an action. */
    private void fireGlobal(final int action) {
        if (!ShotService.ready()) {
            toast("Bật Trợ năng cho Essentials để dùng nút này");
            openAccessibilitySettings();
            closePanel(false);
            return;
        }
        closePanel(false);
        handler.postDelayed(new Runnable() {
            public void run() {
                if (!ShotService.global(action)) {
                    toast("Máy không cho thực hiện thao tác này");
                }
            }
        }, 320);
    }

    /** RINGER_MODE_NORMAL -> VIBRATE -> SILENT -> NORMAL. */
    private void cycleRinger() {
        final AudioManager am = audio();
        if (am == null) return;
        int mode = am.getRingerMode();
        int next = mode == AudioManager.RINGER_MODE_NORMAL
                ? AudioManager.RINGER_MODE_VIBRATE
                : mode == AudioManager.RINGER_MODE_VIBRATE
                ? AudioManager.RINGER_MODE_SILENT
                : AudioManager.RINGER_MODE_NORMAL;
        try {
            am.setRingerMode(next);
            toast(next == AudioManager.RINGER_MODE_NORMAL ? "Chuông"
                    : next == AudioManager.RINGER_MODE_VIBRATE ? "Rung" : "Im lặng");
        } catch (Exception e) {
            toast("Hệ thống chặn đổi chế độ — cấp quyền Không làm phiền");
            try {
                Intent i = new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Exception ignored) {
            }
        }
    }

    // ------------------------------------------------------------ keep screen on

    private void toggleCaffeine() {
        keepAwake = !keepAwake;
        Side.setCaffeineOn(this, keepAwake);
        applyKeepAwake(keepAwake);
        paintCaffeine(true);
        toast(keepAwake ? "Giữ sáng màn hình: BẬT" : "Giữ sáng màn hình: TẮT");
    }

    /**
     * FLAG_KEEP_SCREEN_ON on the always-visible handle (and the HUD when shown)
     * keeps the display awake without a wake lock, so there is nothing to leak.
     */
    private void applyKeepAwake(boolean on) {
        int flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        if (handleParams != null && handle != null) {
            handleParams.flags = on ? (handleParams.flags | flag)
                    : (handleParams.flags & ~flag);
            try {
                wm.updateViewLayout(handle, handleParams);
            } catch (Exception ignored) {
            }
        }
        if (hudParams != null && hudView != null) {
            hudParams.flags = on ? (hudParams.flags | flag)
                    : (hudParams.flags & ~flag);
            try {
                wm.updateViewLayout(hudView, hudParams);
            } catch (Exception ignored) {
            }
        }
    }

    /** Yellow when the screen is pinned awake, default otherwise. */
    private void paintCaffeine(boolean animate) {
        if (caffeineIcon == null || caffeineBox == null) return;
        final int iconTo = keepAwake ? 0xFFFFD166 : Ui.ACCENT;
        final int boxTo = keepAwake ? 0x33FFD166 : ITEM_BG_SOFT;

        if (!animate) {
            caffeineIconTint = iconTo;
            caffeineBoxTint = boxTo;
            caffeineIcon.setColorFilter(iconTo);
            setBoxColor(caffeineBox, boxTo);
            return;
        }

        final int iconFrom = caffeineIconTint;
        final int boxFrom = caffeineBoxTint;
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(anim(Ui.MOTION_BASE));
        a.setInterpolator(Ui.standard());
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator va) {
                float t = va.getAnimatedFraction();
                caffeineIconTint = blend(iconFrom, iconTo, t);
                caffeineBoxTint = blend(boxFrom, boxTo, t);
                if (caffeineIcon != null) caffeineIcon.setColorFilter(caffeineIconTint);
                if (caffeineBox != null) setBoxColor(caffeineBox, caffeineBoxTint);
            }
        });
        a.start();
        Ui.pop(caffeineBox);
    }

    // ------------------------------------------------------------ touch lock

    private void enableTouchLock() {
        if (lockRoot != null) return;
        FrameLayout root = new FrameLayout(this);
        GradientDrawable shield = new GradientDrawable();
        shield.setColor(0x08000000);
        shield.setStroke(Math.max(1, dp(2)), 0x806E9BFF);
        root.setBackground(shield);

        // Swallow every touch that is not on the unlock button.
        root.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent e) {
                return true;
            }
        });

        final TextView hint = Ui.text(this,
                "Đã khoá cảm ứng · chạm ổ khoá để mở", Ui.TEXT_CAPTION, Ui.TEXT, false);
        hint.setGravity(Gravity.CENTER);
        hint.setBackground(Ui.inner(Ui.SURFACE_HIGHEST, this));
        hint.setPadding(dp(14), dp(8), dp(14), dp(8));
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.gravity = Gravity.BOTTOM | Gravity.END;
        hp.bottomMargin = dp(98);
        hp.rightMargin = dp(18);
        root.addView(hint, hp);

        FrameLayout lock = new FrameLayout(this);
        lock.setBackground(Ui.bg(Ui.SURFACE_HIGHEST, this, Ui.RADIUS_PILL));
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_lock);
        icon.setColorFilter(Ui.ACCENT);
        lock.addView(icon, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        lock.setContentDescription("Mở khoá cảm ứng");
        lock.setClickable(true);
        lock.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                removeTouchLock(true);
            }
        });
        Ui.press(lock, 0.90f);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(54), dp(54));
        lp.gravity = Gravity.BOTTOM | Gravity.END;
        lp.bottomMargin = dp(28);
        lp.rightMargin = dp(18);
        root.addView(lock, lp);

        WindowManager.LayoutParams wlp = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                TYPE, WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        wlp.gravity = Gravity.TOP | Gravity.START;
        try {
            wm.addView(root, wlp);
            lockRoot = root;
        } catch (Exception e) {
            toast("Không khoá được cảm ứng");
            return;
        }

        toast("Đã khoá cảm ứng");
        hint.animate().alpha(0f).setStartDelay(anim(Ui.MOTION_SLOW)).setDuration(anim(Ui.MOTION_SLOW))
                .withEndAction(new Runnable() {
                    public void run() {
                        hint.setVisibility(View.GONE);
                    }
                }).start();
    }

    private void removeTouchLock(boolean announce) {
        if (lockRoot == null) return;
        try {
            Ui.cancel(lockRoot);            wm.removeView(lockRoot);
        } catch (Exception ignored) {
        }
        lockRoot = null;
        if (announce) {
            toast("Đã mở khoá cảm ứng");
            if (panel == null) openMenu();
        }
    }

    // ------------------------------------------------------------ colour picker

    private void startColorPick() {
        if (!ShotService.ready()) {
            toast("Bật Trợ năng cho Essentials để soi màu");
            openAccessibilitySettings();
            closePanel(false);
            return;
        }
        if (shotBusy) return;
        shotBusy = true;
        closePanel(false);
        hideHandleForCapture();
        if (hudView != null) hudView.setVisibility(View.GONE);
        handler.postDelayed(new Runnable() {
            public void run() {
                ShotService.take(new ShotService.ShotCallback() {
                    public void onShot(Bitmap bmp) {
                        shotBusy = false;
                        showColorPicker(bmp);
                    }

                    public void onFail(String message) {
                        shotBusy = false;
                        toast(message);
                        restoreAfterCapture();
                    }
                });
            }
        }, 420);
    }

    private void showColorPicker(Bitmap bmp) {
        colorBitmap = bmp;
        FrameLayout root = new FrameLayout(this);
        final ColorPickView pick = new ColorPickView(this);
        root.addView(pick, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final TextView hex = Ui.text(this, "#------", Ui.TEXT_BODY, Ui.TEXT, true);
        hex.setTypeface(android.graphics.Typeface.MONOSPACE);
        hex.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout bar = Ui.row(this);
        bar.setBackground(Ui.inner(Ui.SURFACE_HIGHEST, this));
        bar.setPadding(dp(14), dp(8), dp(8), dp(8));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bar.addView(hex, hp);

        TextView copy = Ui.text(this, "Chép", Ui.TEXT_BODY, Ui.ON_ACCENT, true);
        copy.setGravity(Gravity.CENTER);
        copy.setBackground(Ui.bg(Ui.ACCENT, this, Ui.RADIUS_PILL));
        copy.setPadding(dp(16), dp(9), dp(16), dp(9));
        copy.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (copyHex(pick.hex())) Ui.pop(copy);
            }
        });
        bar.addView(copy);
        Ui.press(copy, 0.94f);

        TextView close = Ui.text(this, "Đóng", Ui.TEXT_BODY, Ui.MUTED, false);
        close.setPadding(dp(14), dp(9), dp(12), dp(9));
        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                closeColorPicker(true);
            }
        });
        bar.addView(close);
        Ui.press(close, 0.94f);

        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.gravity = Gravity.BOTTOM;
        bp.leftMargin = dp(14);
        bp.rightMargin = dp(14);
        bp.bottomMargin = dp(30);
        root.addView(bar, bp);

        TextView hint = Ui.text(this,
                "Kéo để soi màu · chạm để chép mã", Ui.TEXT_CAPTION, Ui.TEXT, false);
        hint.setGravity(Gravity.CENTER);
        hint.setBackground(Ui.inner(Ui.SURFACE_HIGHEST, this));
        hint.setPadding(dp(12), dp(7), dp(12), dp(7));
        FrameLayout.LayoutParams hp2 = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        hp2.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        hp2.topMargin = dp(40);
        root.addView(hint, hp2);

        pick.onColor = new Runnable() {
            public void run() {
                hex.setText(pick.hex());
            }
        };
        pick.onTap = new Runnable() {
            public void run() {
                copyHex(pick.hex());
            }
        };
        WindowManager.LayoutParams wlp = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                TYPE, WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        wlp.gravity = Gravity.TOP | Gravity.START;
        try {
            wm.addView(root, wlp);
            colorRoot = root;
        } catch (Exception e) {
            colorRoot = null;
            closeColorPicker(true);
            toast("Không mở được bảng soi màu");
        }
    }

    private boolean copyHex(String value) {
        if (value == null || value.startsWith("#-")) return false;
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm == null) return false;
            cm.setPrimaryClip(ClipData.newPlainText("Hex", value));
            toast("Đã chép " + value);
            return true;
        } catch (Exception e) {
            toast("Không chép được");
            return false;
        }
    }

    private void closeColorPicker(boolean restore) {
        if (colorRoot != null) {
            try {
                Ui.cancel(colorRoot);                wm.removeView(colorRoot);
            } catch (Exception ignored) {
            }
            colorRoot = null;
        }
        if (colorBitmap != null) {
            try {
                colorBitmap.recycle();
            } catch (Exception ignored) {
            }
            colorBitmap = null;
        }
        if (restore) {
            if (hudView != null) hudView.setVisibility(View.VISIBLE);
            restoreAfterCapture();
        }
    }

    // ------------------------------------------------------------ volume tab (right)

    private void openVolume() {
        if (tabViews.containsKey(TAB_VOLUME)) return;
        buildingTab = TAB_VOLUME;
        LinearLayout card = buildVolumePanel();
        buildingTab = null;
        addTab(TAB_VOLUME, card);
    }

    private AudioManager audio() {
        return (AudioManager) getSystemService(AUDIO_SERVICE);
    }

    private LinearLayout buildVolumePanel() {
        LinearLayout card = glassCard();
        card.setPadding(dp(14), dp(12), dp(14), dp(12));

        card.addView(header("Âm lượng", false, null));

        TextView hint = Ui.text(this, "Kéo để chỉnh · giá trị đang áp dụng", Ui.TEXT_CAPTION, Ui.MUTED, false);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = dp(2);
        hp.bottomMargin = dp(10);
        card.addView(hint, hp);

        card.addView(volumeRow(AudioManager.STREAM_MUSIC, "Nhạc & video", true));
        card.addView(volumeRow(AudioManager.STREAM_RING, "Chuông & thông báo", false));
        card.addView(volumeRow(AudioManager.STREAM_ALARM, "Báo thức", false));

        return card;
    }

    private View volumeRow(final int stream, String label, boolean first) {
        LinearLayout col = Ui.col(this);

        LinearLayout head = Ui.row(this);
        TextView name = Ui.text(this, label, Ui.TEXT_CAPTION, Ui.TEXT, true);
        head.addView(name, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final AudioManager am = audio();
        final int max = am == null ? 1 : Math.max(1, am.getStreamMaxVolume(stream));
        final TextView value = Ui.text(this, percent(am, stream), Ui.TEXT_CAPTION, Ui.ACCENT, true);
        head.addView(value);
        col.addView(head);

        SeekBar bar = new SeekBar(this);
        bar.setMax(max);
        bar.setProgress(am == null ? 0 : am.getStreamVolume(stream));
        try {
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
            bar.setThumbTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        } catch (Exception ignored) {
        }
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser || am == null) return;
                try {
                    am.setStreamVolume(stream, progress, 0);
                    value.setText((progress * 100 / Math.max(1, sb.getMax())) + "%");
                } catch (Exception e) {
                    toast("Hệ thống đang chặn đổi âm lượng");
                }
            }

            public void onStartTrackingTouch(SeekBar sb) {
            }

            public void onStopTrackingTouch(SeekBar sb) {
            }
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(34));
        bp.topMargin = dp(4);
        col.addView(bar, bp);

        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        if (!first) cp.topMargin = dp(10);
        col.setLayoutParams(cp);
        return col;
    }

    private String percent(AudioManager am, int stream) {
        if (am == null) return "--";
        int max = Math.max(1, am.getStreamMaxVolume(stream));
        return (am.getStreamVolume(stream) * 100 / max) + "%";
    }

    // ------------------------------------------------------------ performance HUD

    private TextView hudView;
    private WindowManager.LayoutParams hudParams;
    private boolean hudCompact;
    private boolean hudLongFired;
    private boolean hudHiding;

    private final Runnable hudTick = new Runnable() {
        public void run() {
            updateHud();
            handler.postDelayed(SidebarService.this.hudTick, 1000);
        }
    };

    private final Runnable hudLongPress = new Runnable() {
        public void run() {
            hudLongFired = true;
            if (hudView != null) removeHud(true);
        }
    };

    private void toggleHud() {
        if (hudView != null) removeHud(true);
        else addHud(true);
    }

    private void addHud(boolean announce) {
        if (hudView != null) return;
        hudCompact = Side.hudCompact(this);

        TextView v = new TextView(this);
        v.setTextColor(Ui.TEXT);
        v.setTypeface(android.graphics.Typeface.create("monospace",
                android.graphics.Typeface.NORMAL));
        v.setBackground(Ui.inner(Ui.SURFACE_HI, this));
        v.setSingleLine(true);
        hudView = v;
        applyHudStyle();

        hudParams = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, TYPE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | (keepAwake ? WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON : 0),
                PixelFormat.TRANSLUCENT);
        hudParams.gravity = Gravity.TOP | Gravity.START;
        int sx = Side.hudX(this);
        int sy = Side.hudY(this);
        hudParams.x = sx >= 0 ? sx : dp(16);
        hudParams.y = sy >= 0 ? sy : dp(96);

        v.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            int startX, startY;
            boolean moved;

            public boolean onTouch(View view, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        downY = e.getRawY();
                        startX = hudParams.x;
                        startY = hudParams.y;
                        moved = false;
                        hudLongFired = false;
                        handler.postDelayed(hudLongPress,
                                ViewConfiguration.getLongPressTimeout());
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        int slop = ViewConfiguration.get(SidebarService.this)
                                .getScaledTouchSlop();
                        if (!moved && (Math.abs(e.getRawX() - downX) > slop
                                || Math.abs(e.getRawY() - downY) > slop)) {
                            moved = true;
                            handler.removeCallbacks(hudLongPress);
                        }
                        if (moved) {
                            hudParams.x = clamp(startX + (int) (e.getRawX() - downX), 0,
                                    Math.max(0, screenW() - view.getWidth()));
                            hudParams.y = clamp(startY + (int) (e.getRawY() - downY), 0,
                                    Math.max(0, screenH() - view.getHeight()));
                            try {
                                wm.updateViewLayout(hudView, hudParams);
                            } catch (Exception ignored) {
                            }
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        handler.removeCallbacks(hudLongPress);
                        if (moved) {
                            Side.setHudPos(SidebarService.this, hudParams.x, hudParams.y);
                        } else if (!hudLongFired && hudView != null) {
                            hudCompact = !hudCompact;
                            Side.setHudCompact(SidebarService.this, hudCompact);
                            applyHudStyle();
                            updateHud();
                            Ui.pop(hudView);
                            handler.post(new Runnable() {
                                public void run() {
                                    clampHudPosition();
                                    if (hudParams != null) {
                                        Side.setHudPos(SidebarService.this,
                                                hudParams.x, hudParams.y);
                                    }
                                }
                            });
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });

        try {
            wm.addView(v, hudParams);
            clampHudPosition();
            if (sx < 0 || sy < 0) {
                Side.setHudPos(this, hudParams.x, hudParams.y);
            }
        } catch (Exception e) {
            hudView = null;
            hudParams = null;
            toast("Không tạo được HUD");
            return;
        }

        Side.setHudOn(this, true);
        paintToggle("#hud", true, true);
        hudHiding = false;
        applyKeepAwake(keepAwake);
        Stats.cpu(); // prime the /proc/stat delta
        hudView.setText(hudCompact ? "--% • -- • -- • --°C"
                : "CPU --%  FPS --  RAM --  --°C");
        v.setAlpha(0f);
        v.setScaleX(0.88f);
        v.setScaleY(0.88f);
        v.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setStartDelay(anim(60))
                .setDuration(anim(Ui.MOTION_BASE))
                .setInterpolator(Ui.emphasizedDecelerate())
                .start();
        handler.removeCallbacks(hudTick);
        handler.postDelayed(hudTick, 700);
        if (announce) toast("HUD: chạm để thu gọn · giữ để ẩn");
    }

    private void removeHud(boolean announce) {
        handler.removeCallbacks(hudTick);
        handler.removeCallbacks(hudLongPress);
        Side.setHudOn(this, false);
        paintToggle("#hud", false, true);
        final TextView v = hudView;
        if (v == null) {
            hudParams = null;
            if (announce) toast("Đã ẩn HUD hiệu năng");
            return;
        }
        hudHiding = true;
        v.animate().cancel();
        v.animate().alpha(0f).scaleX(0.88f).scaleY(0.88f)
                .setDuration(anim(Ui.MOTION_BASE))
                .setInterpolator(Ui.standard())
                .withEndAction(new Runnable() {
                    public void run() {
                        if (hudView == v) {
                            hudView = null;
                            hudParams = null;
                            hudHiding = false;
                        }
                        try {
                            Ui.cancel(v);                            wm.removeView(v);
                        } catch (Exception ignored) {
                        }
                    }
                }).start();
        if (announce) toast("Đã ẩn HUD hiệu năng");
    }

    /** Removes the window but keeps the "HUD on" preference for a service restart. */
    private void detachHud() {
        handler.removeCallbacks(hudTick);
        handler.removeCallbacks(hudLongPress);
        hudHiding = false;
        if (hudView != null) {
            hudView.animate().cancel();
            try {
                Ui.cancel(hudView);                wm.removeView(hudView);
            } catch (Exception ignored) {
            }
            hudView = null;
        }
        hudParams = null;
    }

    private void applyHudStyle() {
        if (hudView == null) return;
        if (hudCompact) {
            hudView.setTextSize(Ui.TEXT_CAPTION);
            hudView.setPadding(dp(Ui.SPACE_8), dp(Ui.SPACE_4), dp(Ui.SPACE_8), dp(Ui.SPACE_4));
        } else {
            hudView.setTextSize(Ui.TEXT_BODY);
            hudView.setPadding(dp(Ui.SPACE_12), dp(Ui.SPACE_8), dp(Ui.SPACE_12), dp(Ui.SPACE_8));
        }
    }

    private void updateHud() {
        if (hudView == null || hudHiding) return;
        int cpu = Stats.cpu();
        int fps = Stats.fps(this);
        String ram = Stats.ram(this);
        int temp = Stats.batteryTempC(this);
        String c = cpu < 0 ? "--" : String.valueOf(cpu);
        String t = temp < 0 ? "--" : String.valueOf(temp);
        if (hudCompact) {
            hudView.setText(c + "% \u2022 " + fps + " \u2022 " + ram
                    + " \u2022 " + t + "\u00b0C");
        } else {
            hudView.setText("CPU " + c + "%  FPS " + fps + "  RAM " + ram
                    + "  " + t + "\u00b0C");
        }
        if (temp >= 42) hudView.setTextColor(0xFFFF5A5A);
        else if (temp >= 40) hudView.setTextColor(Ui.WARN);
        else hudView.setTextColor(Ui.TEXT);
        clampHudPosition();
    }

    private void clampHudPosition() {
        if (hudView == null || hudParams == null) return;
        int w = hudView.getWidth();
        int h = hudView.getHeight();
        if (w <= 0 || h <= 0) return;
        hudParams.x = clamp(hudParams.x, 0, Math.max(0, screenW() - w));
        hudParams.y = clamp(hudParams.y, 0, Math.max(0, screenH() - h));
        try {
            wm.updateViewLayout(hudView, hudParams);
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------ editor

    private void showEditor() {
        if (tabViews.containsKey(TAB_EDITOR)) return;
        buildingTab = TAB_EDITOR;
        LinearLayout card = buildEditor();
        buildingTab = null;
        addTab(TAB_EDITOR, card);
    }

    private LinearLayout buildEditor() {
        LinearLayout wrap = glassCard();
        wrap.setPadding(dp(Ui.SPACE_16), dp(Ui.SPACE_16),
                dp(Ui.SPACE_16), dp(Ui.SPACE_12));

        wrap.addView(Ui.text(this, "Sửa thanh bên", Ui.TEXT_TITLE, Ui.TEXT, true));
        TextView hint = Ui.text(this,
                "Chạm để bật/tắt · kéo ≡ để đổi thứ tự", Ui.TEXT_CAPTION, Ui.MUTED, false);
        hint.setLayoutParams(Ui.lp());
        Ui.margin(this, hint, 0, 3, 0, 6);
        wrap.addView(hint);

        editorRows.clear();
        editorIds.clear();
        editorList = Ui.col(this);
        editorList.setClipChildren(false);
        editorList.setClipToPadding(false);
        editorList.setPadding(0, 0, 0, dp(Ui.SPACE_8));

        // The full order includes tools that are switched off, so an off tool
        // keeps its place and comes back there when it is switched on again.
        // Read the active and disabled sets once instead of once per row.
        List<String> order = Side.order(this);
        List<String> active = Side.items(this, order);
        List<String> off = Modules.disabled(this);
        for (String id : order) {
            LinearLayout row = editorRow(id, editorLabelOf(id),
                    active.contains(id), Modules.enabledIn(id, off));
            row.setTag(id);
            editorList.addView(row);
            editorRows.add(row);
            editorIds.add(id);
        }

        editorScroll = new EditorScroll(this);
        editorScroll.setTag("editor_scroll");
        // Its own frame makes the two scroll zones obvious: the outer card
        // (title, hint, buttons) and this framed tool list.
        editorScroll.setBackground(Ui.bg(0x00000000, Theme.OUTLINE, this,
                Ui.RADIUS_INNER, 1f));
        editorScroll.setPadding(dp(6), dp(6), dp(6), dp(6));
        editorScroll.addView(editorList, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // The real height is fitted to the dock in addTab(), after the tab
        // handle has been inserted and the panel width is known.
        editorScroll.setMaxHeight(dp(240));
        wrap.addView(editorScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView add = Kit.tonalButton(this, "+  Thêm ứng dụng",
                new View.OnClickListener() {
            public void onClick(View v) {
                closePanel();
                open(AddShortcutActivity.class);
            }
        });
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        addLp.topMargin = dp(Ui.SPACE_8);
        wrap.addView(add, addLp);

        TextView done = Kit.primaryButton(this, "Xong", new View.OnClickListener() {
            public void onClick(View v) {
                closeTab(TAB_EDITOR);
            }
        });
        LinearLayout.LayoutParams doneLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        doneLp.topMargin = dp(Ui.SPACE_8);
        wrap.addView(done, doneLp);
        return wrap;
    }

    private String editorLabelOf(String id) {
        if (id != null && id.startsWith("app:")) {
            return Apps.labelOf(this, id.substring(4));
        }
        for (int i = 0; i < Side.BUILTIN.length; i++) {
            if (Side.BUILTIN[i].equals(id)) return Side.LABELS[i];
        }
        return id == null ? "" : id;
    }

    /** A toggle row that updates itself in place, no rebuild. */
    private LinearLayout editorRow(final String id, String label,
            final boolean on, final boolean available) {
        final LinearLayout row = Ui.row(this);
        row.setBackground(Ui.inner(ITEM_BG_SOFT, this));
        row.setMinimumHeight(Math.max(dp(48), Theme.touch(this) - dp(4)));
        row.setPadding(dp(Ui.SPACE_12), dp(Ui.SPACE_4),
                dp(Ui.SPACE_8), dp(Ui.SPACE_4));
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = dp(2);
        row.setLayoutParams(rowLp);

        LinearLayout text = Ui.col(this);
        final TextView name = Ui.text(this, label, Ui.TEXT_BODY,
                available && on ? Ui.TEXT : Ui.MUTED, false);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        text.addView(name, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (!available) {
            TextView note = Ui.text(this, "Đang ẩn trong Tính năng & dữ liệu",
                    Ui.TEXT_CAPTION, Ui.MUTED, false);
            note.setMaxLines(2);
            text.addView(note, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.setAlpha(0.7f);
        }
        row.addView(text, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final Kit.SwitchView sw = new Kit.SwitchView(this);
        sw.setLabel(label);
        sw.setChecked(on, false);
        sw.setEnabled(available);
        sw.setClickable(available);
        if (!available) sw.setAlpha(0.45f);
        sw.setOnChecked(new Kit.OnChecked() {
            public void onCheckedChanged(boolean checked) {
                Side.setEnabled(SidebarService.this, id, checked);
                name.setTextColor(checked ? Ui.TEXT : Ui.MUTED);
                scheduleRailRefresh();
            }
        });
        row.addView(sw, new LinearLayout.LayoutParams(
                dp(56), Theme.touch(this)));

        if (available) {
            // The whole row is the target, like the old editor; a direct tap
            // on the switch is consumed by the switch and toggles once.
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    sw.performClick();
                }
            });
            row.setClickable(true);
            row.setContentDescription(label);
        }

        final TextView handle = Ui.text(this, "\u2261", Ui.TEXT_TITLE, Ui.MUTED, false);
        handle.setGravity(Gravity.CENTER);
        handle.setMinWidth(dp(48));
        handle.setMinHeight(dp(48));
        handle.setContentDescription("Kéo để đổi thứ tự " + label);
        handle.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startEditorDrag(row, e.getRawY());
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        moveEditorDrag(row, e.getRawY());
                        return true;
                    case MotionEvent.ACTION_UP:
                        endEditorDrag(row, true);
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        endEditorDrag(row, false);
                        return true;
                    default:
                        return false;
                }
            }
        });
        if (Build.VERSION.SDK_INT >= 21) {
            handle.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override
                public void onInitializeAccessibilityNodeInfo(View host,
                        AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
                            A11Y_MOVE_UP, "Di chuyển lên"));
                    info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
                            A11Y_MOVE_DOWN, "Di chuyển xuống"));
                }

                @Override
                public boolean performAccessibilityAction(View host, int action, Bundle args) {
                    if (action == A11Y_MOVE_UP) {
                        moveEditorRowBy(id, -1);
                        return true;
                    }
                    if (action == A11Y_MOVE_DOWN) {
                        moveEditorRowBy(id, 1);
                        return true;
                    }
                    return super.performAccessibilityAction(host, action, args);
                }
            });
        }
        row.addView(handle);
        Ui.press(row, 0.98f);
        return row;
    }

    /**
     * True while a gesture that started inside the editor list or the menu
     * rail is active. The dock column checks this before it tries to scroll,
     * so an inner list and the tab column never move together.
     */
    private boolean innerOwnsGesture(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            innerGesture = hits(e, editorScroll) || hits(e, dragScroll);
        }
        return innerGesture;
    }

    private boolean hits(MotionEvent e, View v) {
        if (v == null || v.getVisibility() != View.VISIBLE || v.getHeight() <= 0) {
            return false;
        }
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        float x = e.getRawX();
        float y = e.getRawY();
        return x >= loc[0] && x <= loc[0] + v.getWidth()
                && y >= loc[1] && y <= loc[1] + v.getHeight();
    }

    private void startEditorDrag(LinearLayout row, float rawY) {
        editorDragRow = row;
        editorDragFrom = editorRows.indexOf(row);
        editorDragTo = editorDragFrom;
        editorDragDownRaw = rawY;
        editorDragScrollStart = editorScroll != null ? editorScroll.getScrollY() : 0;
        if (editorDragFrom < 0) return;
        row.setElevation(dp(8));
        row.setScaleX(1.03f);
        row.setScaleY(1.03f);
        row.setAlpha(0.95f);
        // Stop every scroll parent from taking the gesture away from the row.
        row.requestDisallowInterceptTouchEvent(true);
    }

    private void moveEditorDrag(LinearLayout row, float rawY) {
        if (editorDragRow != row || editorDragFrom < 0) return;
        float dy = rawY - editorDragDownRaw;
        row.setTranslationY(dy);
        row.requestDisallowInterceptTouchEvent(true);
        autoScrollEditor(rawY);

        int scrolled = editorScroll != null
                ? editorScroll.getScrollY() - editorDragScrollStart : 0;
        float center = row.getTop() + row.getHeight() / 2f + dy + scrolled;
        int to = editorDragFrom;
        if (center < row.getTop() + row.getHeight() / 2f) {
            for (int i = editorDragFrom - 1; i >= 0; i--) {
                View r = editorRows.get(i);
                if (center < r.getTop() + r.getHeight() / 2f) to = i;
                else break;
            }
        } else {
            for (int i = editorDragFrom + 1; i < editorRows.size(); i++) {
                View r = editorRows.get(i);
                if (center > r.getTop() + r.getHeight() / 2f) to = i;
                else break;
            }
        }
        editorDragTo = to;

        float shift = row.getHeight() + dp(2);
        for (int i = 0; i < editorRows.size(); i++) {
            if (i == editorDragFrom) continue;
            LinearLayout other = editorRows.get(i);
            float offset = 0f;
            if (editorDragFrom < to && i > editorDragFrom && i <= to) offset = -shift;
            else if (editorDragFrom > to && i >= to && i < editorDragFrom) offset = shift;
            other.animate().cancel();
            other.setTranslationY(offset);
        }
    }

    private void autoScrollEditor(float rawY) {
        if (editorScroll == null) return;
        int[] loc = new int[2];
        editorScroll.getLocationOnScreen(loc);
        float y = rawY - loc[1];
        int edge = dp(44);
        if (y < edge) editorScroll.scrollStep(-dp(10));
        else if (y > editorScroll.getHeight() - edge) editorScroll.scrollStep(dp(10));
    }

    private void endEditorDrag(LinearLayout row, boolean commit) {
        if (editorDragRow != row) return;
        int from = editorDragFrom;
        int to = editorDragTo;
        editorDragRow = null;
        editorDragFrom = -1;
        editorDragTo = -1;
        row.requestDisallowInterceptTouchEvent(false);
        row.setElevation(0f);
        row.setScaleX(1f);
        row.setScaleY(1f);
        row.setAlpha(1f);

        if (!commit || from < 0 || to == from) {
            row.setTranslationY(0f);
            for (LinearLayout r : editorRows) {
                if (r == row) continue;
                r.animate().translationY(0f).setDuration(anim(140))
                        .setInterpolator(Ui.standard()).start();
            }
            return;
        }

        final Map<View, Integer> before = captureEditorTops();
        String id = from < editorIds.size() ? editorIds.get(from) : null;
        row.setTranslationY(0f);
        if (id == null || !commitEditorMove(id, to)) {
            for (LinearLayout r : editorRows) r.setTranslationY(0f);
            return;
        }
        flipEditorRows(before);
    }

    private Map<View, Integer> captureEditorTops() {
        Map<View, Integer> tops = new HashMap<>();
        for (LinearLayout r : editorRows) {
            tops.put(r, r.getTop() + Math.round(r.getTranslationY()));
        }
        return tops;
    }

    /** Reorders the view rows to match the saved order, without a rebuild. */
    private boolean commitEditorMove(String id, int to) {
        int from = editorIds.indexOf(id);
        if (from < 0 || from == to) return false;
        if (!Side.moveInOrder(this, id, to)) return false;
        LinearLayout row = editorRows.get(from);
        ViewGroup.LayoutParams lp = row.getLayoutParams();
        editorList.removeView(row);
        editorList.addView(row, Math.max(0, Math.min(to, editorList.getChildCount())), lp);
        for (int i = 0; i < editorList.getChildCount(); i++) {
            editorList.getChildAt(i).setTranslationY(0f);
        }
        rebuildEditorIndex();
        scheduleRailRefresh();
        toast("Đã lưu thứ tự tiện ích");
        return true;
    }

    private void rebuildEditorIndex() {
        editorRows.clear();
        editorIds.clear();
        if (editorList == null) return;
        for (int i = 0; i < editorList.getChildCount(); i++) {
            View v = editorList.getChildAt(i);
            Object tag = v.getTag();
            if (v instanceof LinearLayout && tag instanceof String) {
                editorRows.add((LinearLayout) v);
                editorIds.add((String) tag);
            }
        }
    }

    /** Slides the rows from where they looked to be to their new slots. */
    private void flipEditorRows(final Map<View, Integer> before) {
        if (editorList == null) return;
        final LinearLayout list = editorList;
        final ViewTreeObserver vto = list.getViewTreeObserver();
        vto.addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            public void onGlobalLayout() {
                if (!vto.isAlive()) return;
                vto.removeOnGlobalLayoutListener(this);
                if (editorList != list) return;
                for (int i = 0; i < list.getChildCount(); i++) {
                    View child = list.getChildAt(i);
                    Integer old = before.get(child);
                    if (old == null) continue;
                    int delta = old - child.getTop();
                    if (delta == 0) continue;
                    child.setTranslationY(delta);
                    child.animate().translationY(0f).setDuration(anim(170))
                            .setInterpolator(Ui.standard()).start();
                }
            }
        });
    }

    /** Accessibility shortcut: move a row one slot without dragging. */
    private void moveEditorRowBy(String id, int step) {
        int from = editorIds.indexOf(id);
        if (from < 0) return;
        int to = Math.max(0, Math.min(editorRows.size() - 1, from + step));
        if (to == from) return;
        final Map<View, Integer> before = captureEditorTops();
        if (commitEditorMove(id, to)) flipEditorRows(before);
    }

    /** Fits the editor's inner list so header, rows and buttons all fit. */
    private void fitEditorCard(LinearLayout card) {
        View v = card.findViewWithTag("editor_scroll");
        if (!(v instanceof EditorScroll)) return;
        EditorScroll ms = (EditorScroll) v;
        int width = dockScroll != null && dockScroll.getLayoutParams() != null
                && dockScroll.getLayoutParams().width > 0
                ? dockScroll.getLayoutParams().width : dockTabWidth();
        ms.setMaxHeight(0);
        card.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int fixed = card.getMeasuredHeight();
        // Header, hint, handle and both buttons are already measured; the
        // list gets what is left of the dock column, never more than 420dp.
        int max = clamp(dockMaxHeight() - fixed, dp(160), dp(420));
        ms.setMaxHeight(max);
    }

    // ------------------------------------------------------------ state

    /** Yellow when on, default when off. Animates tint, background and a small pop. */
    private void paintTorch(boolean on, boolean animate) {
        if (torchIcon == null || torchBox == null) return;
        final int iconTo = on ? 0xFFFFD166 : Ui.ACCENT;
        final int boxTo = on ? 0x33FFD166 : ITEM_BG_SOFT;

        if (!animate) {
            iconTint = iconTo;
            boxTint = boxTo;
            torchIcon.setColorFilter(iconTo);
            setBoxColor(torchBox, boxTo);
            return;
        }

        final int iconFrom = iconTint;
        final int boxFrom = boxTint;
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(anim(Ui.MOTION_BASE));
        a.setInterpolator(Ui.standard());
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator va) {
                float t = va.getAnimatedFraction();
                iconTint = blend(iconFrom, iconTo, t);
                boxTint = blend(boxFrom, boxTo, t);
                if (torchIcon != null) torchIcon.setColorFilter(iconTint);
                if (torchBox != null) setBoxColor(torchBox, boxTint);
            }
        });
        a.start();

        torchBox.animate().scaleX(1.10f).scaleY(1.10f).setDuration(anim(Ui.MOTION_FAST))
                .withEndAction(new Runnable() {
                    public void run() {
                        if (torchBox != null) {
                            torchBox.animate().scaleX(1f).scaleY(1f).setDuration(anim(Ui.MOTION_FAST)).start();
                        }
                    }
                }).start();
    }

    private static int blend(int from, int to, float t) {
        return (Integer) new ArgbEvaluator().evaluate(t, from, to);
    }

    /** Small dot on a toggled-on icon, so state is not signalled by colour alone. */
    private void setToggleBadge(View box, boolean on) {
        if (!(box instanceof android.widget.FrameLayout)) return;
        android.widget.FrameLayout f = (android.widget.FrameLayout) box;
        View badge = f.findViewWithTag("toggle_badge");
        if (!on) {
            if (badge != null) f.removeView(badge);
            return;
        }
        if (badge != null) return;
        View dot = new View(this);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(Ui.TEXT);
        dot.setBackground(g);
        dot.setTag("toggle_badge");
        android.widget.FrameLayout.LayoutParams lp =
                new android.widget.FrameLayout.LayoutParams(dp(5), dp(5),
                        Gravity.TOP | Gravity.END);
        lp.topMargin = dp(7);
        lp.rightMargin = dp(7);
        f.addView(dot, lp);
    }

    private void setBoxColor(View v, int color) {
        if (v == null) return;
        Drawable d = v.getBackground();
        if (d instanceof GradientDrawable) ((GradientDrawable) d).setColor(color);
    }

    // ------------------------------------------------------------ widgets

    private View iconButton(int iconRes, String label, View.OnClickListener click, int bgColor) {
        return iconButton(iconRes, label, click, bgColor, Ui.ACCENT);
    }

    private View iconButton(int iconRes, String label, View.OnClickListener click,
                            int bgColor, int tint) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        iv.setColorFilter(tint);
        return iconButton(iv, label, click, bgColor, tint);
    }

    private View iconButton(Drawable icon, String label, View.OnClickListener click, int bgColor) {
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(icon);
        return iconButton(iv, label, click, bgColor, Ui.ACCENT);
    }

    private View iconButton(ImageView iv, String label, View.OnClickListener click, int bgColor) {
        return iconButton(iv, label, click, bgColor, Ui.ACCENT);
    }

    private View iconButton(ImageView iv, String label, View.OnClickListener click,
                            int bgColor, int outline) {
        FrameLayout box = new FrameLayout(this);
        box.setBackground(Ui.bg(bgColor, Theme.groupOutline(outline), this,
                Ui.RADIUS_INNER, 1f));
        box.addView(iv, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        box.setContentDescription(label);
        box.setOnClickListener(click);
        box.setClickable(true);
        addPressFeedback(box);
        return box;
    }

    /** Subtle press-in/press-out scale; does not consume the event. */
    private void addPressFeedback(final View v) {
        addPressFeedback(v, 0.97f);
    }

    private void addPressFeedback(final View v, final float scale) {
        v.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View view, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        // Immediate, so the press shows on the next vsync.
                        view.animate().cancel();
                        Ui.hw(view);
                        view.setScaleX(scale);
                        view.setScaleY(scale);
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        view.animate().scaleX(1f).scaleY(1f)
                                .setDuration(anim(Ui.MOTION_BASE))
                                .setInterpolator(Motion.spring(
                                        Motion.DAMPING_PRESS, Ui.MOTION_BASE))
                                .withEndAction(new Runnable() {
                                    public void run() {
                                        Ui.sw(view);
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

    /** Frozen screenshot + zoomed loupe that samples the pixel under the finger. */
    private class ColorPickView extends View {
        private final Paint shotPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint cross = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clipPath = new Path();
        private final RectF src = new RectF();
        private final RectF dst = new RectF();
        private final Rect srcI = new Rect();

        private float x, y;
        private float downX, downY;
        private boolean dragged;
        private boolean primed;
        private int color;

        Runnable onColor;
        Runnable onTap;

        ColorPickView(Context c) {
            super(c);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(dp(2));
            ring.setColor(Ui.ACCENT);
            cross.setStyle(Paint.Style.STROKE);
            cross.setStrokeWidth(Math.max(1, dp(1)));
            cross.setColor(0xAAFFFFFF);
            dot.setStyle(Paint.Style.FILL);
            dot.setColor(0xFFFFFFFF);
        }

        String hex() {
            return String.format(Locale.US, "#%06X", color & 0xFFFFFF);
        }

        private void sample() {
            if (colorBitmap == null) return;
            int w = getWidth() > 0 ? getWidth() : 1;
            int h = getHeight() > 0 ? getHeight() : 1;
            int bw = colorBitmap.getWidth();
            int bh = colorBitmap.getHeight();
            int bx = clamp((int) (x * bw / (float) w), 0, bw - 1);
            int by = clamp((int) (y * bh / (float) h), 0, bh - 1);
            try {
                color = colorBitmap.getPixel(bx, by);
            } catch (Exception e) {
                return;
            }
            if (onColor != null) onColor.run();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (colorBitmap == null) return;
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            if (!primed) {
                x = w / 2f;
                y = h / 2f;
                primed = true;
                sample();
            }

            canvas.drawBitmap(colorBitmap, null, new RectF(0, 0, w, h), shotPaint);

            // crosshair on the sampled point
            float gap = dp(13);
            float arm = dp(26);
            canvas.drawLine(x - arm, y, x - gap, y, cross);
            canvas.drawLine(x + gap, y, x + arm, y, cross);
            canvas.drawLine(x, y - arm, x, y - gap, cross);
            canvas.drawLine(x, y + gap, x, y + arm, cross);
            canvas.drawCircle(x, y, gap, cross);

            // loupe above the finger, flipped below when it would leave the screen
            float mr = dp(46);
            float mx = Math.max(mr + dp(10), Math.min(w - mr - dp(10), x));
            float my = y - dp(96);
            if (my - mr < dp(96)) {
                my = Math.min(h - mr - dp(12), y + dp(96));
            }
            if (my - mr < 0) my = mr + dp(10);

            float zoom = 7f;
            float scale = colorBitmap.getWidth() / (float) w;
            float half = mr * scale / zoom;
            src.set(x * scale - half, y * scale - half, x * scale + half, y * scale + half);
            if (src.left < 0) src.offset(-src.left, 0);
            if (src.top < 0) src.offset(0, -src.top);
            if (src.right > colorBitmap.getWidth()) {
                src.offset(colorBitmap.getWidth() - src.right, 0);
            }
            if (src.bottom > colorBitmap.getHeight()) {
                src.offset(0, colorBitmap.getHeight() - src.bottom);
            }

            clipPath.reset();
            clipPath.addCircle(mx, my, mr, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(clipPath);
            dst.set(mx - mr, my - mr, mx + mr, my + mr);
            src.roundOut(srcI);
            canvas.drawBitmap(colorBitmap, srcI, dst, shotPaint);
            canvas.restore();
            canvas.drawCircle(mx, my, mr, ring);

            // centre marker of the loupe
            canvas.drawCircle(mx, my, dp(3.5f), dot);
            ring.setColor(0x66000000);
            canvas.drawCircle(mx, my, mr + dp(1.5f), ring);
            ring.setColor(Ui.ACCENT);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getX();
                    downY = e.getY();
                    dragged = false;
                    x = downX;
                    y = downY;
                    sample();
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                    if (Math.abs(e.getX() - downX) > slop
                            || Math.abs(e.getY() - downY) > slop) {
                        dragged = true;
                    }
                    x = e.getX();
                    y = e.getY();
                    sample();
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (!dragged && onTap != null) onTap.run();
                    return true;
                default:
                    return true;
            }
        }
    }


    // ------------------------------------------------------------ tally tab

    private void openTally() {
        if (tabViews.containsKey(TAB_TALLY)) return;
        buildingTab = TAB_TALLY;
        LinearLayout card = buildTallyPanel();
        buildingTab = null;
        addTab(TAB_TALLY, card);
    }

    private LinearLayout buildTallyPanel() {
        LinearLayout card = glassCard();
        card.setPadding(dp(14), dp(12), dp(14), dp(14));
        card.addView(header("Bộ đếm", false, null));

        TextView hint = Ui.text(this,
                "Đếm số ván, lượt quay, rương hay nguyên liệu trong một phiên. "
                        + "Chạm tên để đổi nhãn; tên và số được lưu lại.", Ui.TEXT_CAPTION, Ui.MUTED, false);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = dp(2);
        hp.bottomMargin = dp(8);
        card.addView(hint, hp);

        for (int i = 0; i < FARM_SLOTS; i++) {
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rp.topMargin = dp(i == 0 ? 0 : 8);
            card.addView(farmRow(i), rp);
        }

        TextView resetAll = pill("Đặt lại tất cả", false);
        resetAll.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                for (int i = 0; i < FARM_SLOTS; i++) {
                    setFarmValue(i, 0);
                    paintFarmValue(i);
                }
                toast("Đã đặt lại bộ đếm");
            }
        });
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.topMargin = dp(12);
        card.addView(resetAll, ap);

        card.addView(label("NGẪU NHIÊN"));

        final TextView result = Ui.text(this, "\u2014", Ui.TEXT_HERO, Ui.TEXT, true);
        result.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = dp(10);
        card.addView(result, rp);

        LinearLayout randomRow = Ui.row(this);
        randomRow.setGravity(Gravity.CENTER);
        TextView dice = pill("Xúc xắc", false);
        TextView coin = pill("Đồng xu", false);
        TextView number = pill("1\u2013100", false);
        dice.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                randomResult(result, String.valueOf(1 + (int) (Math.random() * 6)));
            }
        });
        coin.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                randomResult(result, Math.random() < 0.5 ? "Sấp" : "Ngửa");
            }
        });
        number.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                randomResult(result, String.valueOf(1 + (int) (Math.random() * 100)));
            }
        });
        LinearLayout.LayoutParams rr = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rr.topMargin = dp(10);
        randomRow.addView(dice, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        randomRow.addView(coin, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        randomRow.addView(number, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(randomRow, rr);
        return card;
    }

    private void randomResult(TextView view, String text) {
        view.setText(text);
        Ui.pop(view);
    }

    // ------------------------------------------------------------ clipboard tab

    private void openClip() {
        if (tabViews.containsKey(TAB_CLIP)) return;
        String clip = readClipboard();
        if (clip != null) Snippets.addHistory(this, clip);
        buildingTab = TAB_CLIP;
        LinearLayout card = buildClipPanel();
        buildingTab = null;
        addTab(TAB_CLIP, card);
        setDockFocusable(true);
    }

    private LinearLayout buildClipPanel() {
        LinearLayout card = glassCard();
        card.setPadding(dp(12), dp(10), dp(12), dp(12));
        card.addView(header("Clipboard & đoạn mẫu", false, null));

        card.addView(label("ĐOẠN MẪU ĐÃ GHIM"));
        clipPinnedList = Ui.col(this);
        card.addView(clipPinnedList);

        final EditText input = new EditText(this);
        input.setBackground(Ui.inner(ITEM_BG_SOFT, this));
        input.setTextColor(Ui.TEXT);
        input.setHintTextColor(0xB3AAB3C4);
        input.setHint("Câu lệnh, mã màu, ký tự hay dùng...");
        input.setTextSize(Ui.TEXT_BODY);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setMinLines(2);
        input.setMaxLines(3);
        input.setPadding(dp(10), dp(8), dp(10), dp(8));

        LinearLayout add = Ui.row(this);
        add.addView(input, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView save = pill("Ghim", true);
        save.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String text = input.getText().toString().trim();
                if (text.isEmpty()) {
                    toast("Chưa có nội dung");
                    return;
                }
                Snippets.addPinned(SidebarService.this, text);
                input.setText("");
                renderClipLists();
                toast("Đã ghim");
            }
        });
        LinearLayout.LayoutParams saveLp = Ui.lp(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        saveLp.leftMargin = dp(8);
        add.addView(save, saveLp);
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        addLp.topMargin = dp(8);
        card.addView(add, addLp);

        card.addView(label("CLIPBOARD GẦN ĐÂY"));
        clipHistoryList = Ui.col(this);
        card.addView(clipHistoryList);

        TextView refresh = pill("Đọc clipboard ngay", false);
        refresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String clip = readClipboard();
                if (clip == null) {
                    toast("Không đọc được clipboard — mở app Essentials rồi thử lại");
                    return;
                }
                Snippets.addHistory(SidebarService.this, clip);
                renderClipLists();
                toast("Đã thêm đoạn vừa copy");
            }
        });
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = dp(8);
        card.addView(refresh, rp);

        clipStatus = Ui.text(this, "", Ui.TEXT_CAPTION, Ui.MUTED, false);
        clipStatus.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = dp(8);
        card.addView(clipStatus, sp);

        renderClipLists();
        return card;
    }

    private void renderClipLists() {
        if (clipPinnedList != null) {
            clipPinnedList.removeAllViews();
            List<String> pinned = Snippets.pinned(this);
            if (pinned.isEmpty()) {
                clipPinnedList.addView(emptyRow("Chưa ghim đoạn nào"));
            } else {
                for (String text : pinned) clipPinnedList.addView(clipRow(text, true));
            }
        }
        if (clipHistoryList != null) {
            clipHistoryList.removeAllViews();
            List<String> history = Snippets.history(this);
            if (history.isEmpty()) {
                clipHistoryList.addView(emptyRow("Chưa có đoạn nào"));
            } else {
                for (String text : history) clipHistoryList.addView(clipRow(text, false));
            }
        }
        if (clipStatus != null) {
            clipStatus.setText("Chạm một dòng để chép vào bộ nhớ đệm.");
        }
    }

    private View emptyRow(String text) {
        TextView empty = Ui.text(this, text, Ui.TEXT_CAPTION, Ui.MUTED, false);
        empty.setPadding(dp(6), dp(8), dp(6), dp(8));
        return empty;
    }

    private View clipRow(final String text, final boolean pinned) {
        LinearLayout row = Ui.row(this);
        row.setBackground(Ui.inner(ITEM_BG_SOFT, this));
        row.setPadding(dp(10), dp(9), dp(2), dp(9));

        TextView body = Ui.text(this, text.replace('\n', ' '), Ui.TEXT_CAPTION, Ui.TEXT, false);
        body.setSingleLine(true);
        body.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(body, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView del = Ui.text(this, "\u00d7", Ui.TEXT_GLYPH, Ui.MUTED, false);
        del.setPadding(dp(10), 0, dp(9), 0);
        del.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (pinned) Snippets.removePinned(SidebarService.this, text);
                else Snippets.removeHistory(SidebarService.this, text);
                renderClipLists();
            }
        });
        row.addView(del);

        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                copyToClipboard(text);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        row.setLayoutParams(lp);
        Ui.press(row, 0.98f);
        return row;
    }

    private void copyToClipboard(String text) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm == null) throw new IllegalStateException();
            cm.setPrimaryClip(ClipData.newPlainText("Essentials", text));
            Snippets.addHistory(this, text);
            renderClipLists();
            toast("Đã chép");
        } catch (Exception e) {
            toast("Không chép được");
        }
    }

    /**
     * Copies a generated password without keeping it anywhere: no clipboard
     * history, and on Android 13+ the clip is marked so the system hides its
     * preview. Backups only contain prefs, so nothing is written to them.
     */
    private void copySensitiveToClipboard(String text) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm == null) throw new IllegalStateException();
            ClipData clip = ClipData.newPlainText("Mật khẩu", text);
            if (Build.VERSION.SDK_INT >= 33) {
                android.os.PersistableBundle extras = new android.os.PersistableBundle();
                extras.putBoolean("android.content.extra.IS_SENSITIVE", true);
                clip.getDescription().setExtras(extras);
            }
            cm.setPrimaryClip(clip);
            toast("Đã chép mật khẩu");
        } catch (Exception e) {
            toast("Không chép được");
        }
    }

    private String readClipboard() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) return null;
            ClipData clip = cm.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return null;
            CharSequence text = clip.getItemAt(0).coerceToText(this);
            if (text == null) return null;
            String value = text.toString().trim();
            return value.isEmpty() ? null : value;
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------ QR tab

    private void openQr() {
        if (tabViews.containsKey(TAB_QR)) return;
        buildingTab = TAB_QR;
        LinearLayout card = buildQrPanel();
        buildingTab = null;
        addTab(TAB_QR, card);
        setDockFocusable(true);
    }

    private LinearLayout buildQrPanel() {
        LinearLayout card = glassCard();
        card.setPadding(dp(12), dp(10), dp(12), dp(12));
        card.addView(header("Mã QR offline", false, null));

        final EditText input = new EditText(this);
        input.setBackground(Ui.inner(ITEM_BG_SOFT, this));
        input.setTextColor(Ui.TEXT);
        input.setHintTextColor(0xB3AAB3C4);
        input.setHint("Dán văn bản hoặc link...");
        input.setTextSize(Ui.TEXT_BODY);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(2);
        input.setMaxLines(4);
        input.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ip.topMargin = dp(8);
        card.addView(input, ip);

        final ImageView image = new ImageView(this);
        // CENTER keeps the modules on exact pixel boundaries; FIT_CENTER would
        // blur large symbols when it scales them up to the view.
        image.setScaleType(ImageView.ScaleType.CENTER);
        image.setBackground(Ui.bg(0xFFFFFFFF, this, 12));
        image.setPadding(dp(6), dp(6), dp(6), dp(6));
        int side = dp(228);
        LinearLayout.LayoutParams imLp = new LinearLayout.LayoutParams(side, side);
        imLp.gravity = Gravity.CENTER_HORIZONTAL;
        imLp.topMargin = dp(10);
        card.addView(image, imLp);

        final TextView status = Ui.text(this,
                "Nhập nội dung rồi bấm Tạo mã (tối đa " + QrCode.maxBytes() + " byte)", Ui.TEXT_CAPTION, Ui.MUTED, false);
        status.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stp.topMargin = dp(10);
        card.addView(status, stp);

        LinearLayout buttons = Ui.row(this);
        TextView paste = pill("Dán clipboard", false);
        TextView make = pill("Tạo mã", true);
        paste.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String clip = readClipboard();
                if (clip == null) {
                    toast("Không đọc được clipboard — mở app Essentials rồi thử lại");
                    return;
                }
                input.setText(clip);
            }
        });
        make.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                renderQr(image, status, input.getText().toString());
            }
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = dp(10);
        buttons.addView(paste, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams mk = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mk.leftMargin = dp(8);
        buttons.addView(make, mk);
        card.addView(buttons, bp);
        return card;
    }

    private void renderQr(final ImageView view, final TextView status, String text) {
        final String value = text == null ? "" : text.trim();
        if (value.isEmpty()) {
            toast("Chưa có nội dung");
            return;
        }
        if (!QrCode.fits(value)) {
            status.setText("Quá dài: tối đa " + QrCode.maxBytes() + " byte");
            status.setTextColor(0xFFFF7A7A);
            return;
        }
        status.setTextColor(Ui.MUTED);
        status.setText("Đang tạo mã QR...");
        // Large symbols need eight mask trials; build them off the UI thread so
        // the dock does not freeze for a second on the biggest payloads.
        new Thread(new Runnable() {
            public void run() {
                Bitmap bmp = null;
                int n = 0;
                int bytes = 0;
                try {
                    bytes = value.getBytes("UTF-8").length;
                    boolean[][] modules = QrCode.encode(value);
                    n = modules.length;
                    int quiet = 4;
                    int target = dp(216);
                    int scale = Math.max(1, target / (n + quiet * 2));
                    int px = (n + quiet * 2) * scale;
                    bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
                    Canvas canvas = new Canvas(bmp);
                    canvas.drawColor(0xFFFFFFFF);
                    Paint paint = new Paint();
                    paint.setColor(0xFF000000);
                    for (int y = 0; y < n; y++) {
                        for (int x = 0; x < n; x++) {
                            if (modules[y][x]) {
                                int left = (x + quiet) * scale;
                                int top = (y + quiet) * scale;
                                canvas.drawRect(left, top, left + scale, top + scale, paint);
                            }
                        }
                    }
                } catch (Throwable t) {
                    bmp = null;
                }
                final Bitmap image = bmp;
                final int size = n;
                final int count = bytes;
                handler.post(new Runnable() {
                    public void run() {
                        if (image == null) {
                            status.setTextColor(0xFFFF7A7A);
                            status.setText("Không tạo được mã QR");
                            return;
                        }
                        view.setImageBitmap(image);
                        status.setTextColor(Ui.MUTED);
                        status.setText("QR " + size + "×" + size + " · "
                                + count + " byte");
                    }
                });
            }
        }, "qr-encode").start();
    }

    // ------------------------------------------------------------ shared bits

    private TextView pill(String label, boolean primary) {
        TextView t = Ui.text(this, label, Ui.TEXT_BODY, primary ? Ui.ON_ACCENT : Ui.TEXT, primary);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(48));
        t.setBackground(Ui.bg(primary ? Ui.ACCENT : ITEM_BG_SOFT, this, Ui.RADIUS_PILL));
        t.setPadding(dp(12), dp(9), dp(12), dp(9));
        Ui.press(t, 0.94f);
        return t;
    }

    private TextView label(String text) {
        TextView t = Ui.text(this, text, Ui.TEXT_CAPTION, Ui.MUTED, true);
        t.setLetterSpacing(0.12f);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(14);
        p.bottomMargin = dp(2);
        t.setLayoutParams(p);
        return t;
    }


    // ------------------------------------------------------------ crosshair

    private CrosshairView crosshairView;
    private WindowManager.LayoutParams crosshairParams;

    private void openCrosshair() {
        if (tabViews.containsKey(TAB_CROSSHAIR)) return;
        buildingTab = TAB_CROSSHAIR;
        LinearLayout card = buildCrosshairPanel();
        buildingTab = null;
        addTab(TAB_CROSSHAIR, card);
    }

    private LinearLayout buildCrosshairPanel() {
        LinearLayout card = glassCard();
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.addView(header("Tâm ngắm ảo", false, null));

        final TextView status = Ui.text(this, "", Ui.TEXT_CAPTION, Ui.MUTED, false);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = dp(2);
        sp.bottomMargin = dp(8);
        card.addView(status, sp);

        final TextView toggle = pill("", true);
        toggle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (crosshairView == null) addCrosshair(true);
                else removeCrosshair(true);
                paintCrosshairStatus(status, toggle);
            }
        });
        card.addView(toggle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        paintCrosshairStatus(status, toggle);

        card.addView(label("KIỂU TÂM"));

        final String[] names = {"Chấm", "Chữ thập", "Tròn"};
        final TextView[] stylePills = new TextView[names.length];
        LinearLayout styles = Ui.row(this);
        for (int i = 0; i < names.length; i++) {
            final int style = i;
            final TextView p = pill(names[i], false);
            p.setPadding(dp(6), dp(9), dp(6), dp(9));
            p.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Crosshair.setStyle(SidebarService.this, style);
                    for (int k = 0; k < stylePills.length; k++) {
                        setPillState(stylePills[k], k == style);
                    }
                    updateCrosshair();
                }
            });
            stylePills[i] = p;
            LinearLayout.LayoutParams pp = Ui.lp(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) pp.leftMargin = dp(6);
            styles.addView(p, pp);
        }
        card.addView(styles);
        for (int i = 0; i < stylePills.length; i++) {
            setPillState(stylePills[i], Crosshair.style(this) == i);
        }

        card.addView(label("MÀU"));

        final GradientDrawable[] swatchBg = new GradientDrawable[Crosshair.COLORS.length];
        LinearLayout colorRow1 = Ui.row(this);
        LinearLayout colorRow2 = Ui.row(this);
        for (int i = 0; i < Crosshair.COLORS.length; i++) {
            final int color = Crosshair.COLORS[i];
            View swatch = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(color);
            g.setStroke(Math.max(1, dp(1)), Ui.SURFACE_HIGHEST);
            swatch.setBackground(g);
            swatchBg[i] = g;
            swatch.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Crosshair.setColor(SidebarService.this, color);
                    updateCrosshair();
                    for (int k = 0; k < swatchBg.length; k++) {
                        boolean on = Crosshair.COLORS[k] == color;
                        swatchBg[k].setStroke(Math.max(1, dp(on ? 2 : 1)),
                                on ? Ui.TEXT : Ui.SURFACE_HIGHEST);
                    }
                }
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(26), dp(26));
            if (i % 4 > 0) cp.leftMargin = dp(7);
            (i < 4 ? colorRow1 : colorRow2).addView(swatch, cp);
        }
        card.addView(colorRow1);
        LinearLayout.LayoutParams cr2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cr2.topMargin = dp(7);
        card.addView(colorRow2, cr2);
        for (int i = 0; i < swatchBg.length; i++) {
            boolean on = Crosshair.COLORS[i] == Crosshair.color(this);
            swatchBg[i].setStroke(Math.max(1, dp(on ? 2 : 1)),
                    on ? Ui.TEXT : Ui.SURFACE_HIGHEST);
        }

        card.addView(label("KÍCH THƯỚC"));
        final TextView sizeValue = Ui.text(this, Crosshair.sizeDp(this) + "dp", Ui.TEXT_CAPTION, Ui.ACCENT, true);
        sizeValue.setGravity(Gravity.END);
        card.addView(sizeValue);
        SeekBar sizeBar = new SeekBar(this);
        sizeBar.setMax(42);
        sizeBar.setProgress(Crosshair.sizeDp(this) - 6);
        tintSeek(sizeBar);
        sizeBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                int size = progress + 6;
                Crosshair.setSizeDp(SidebarService.this, size);
                sizeValue.setText(size + "dp");
                updateCrosshair();
            }

            public void onStartTrackingTouch(SeekBar sb) {
            }

            public void onStopTrackingTouch(SeekBar sb) {
            }
        });
        card.addView(sizeBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(34)));

        card.addView(label("ĐỘ MỜ"));
        final TextView alphaValue = Ui.text(this, Crosshair.alphaPercent(this) + "%", Ui.TEXT_CAPTION, Ui.ACCENT, true);
        alphaValue.setGravity(Gravity.END);
        card.addView(alphaValue);
        SeekBar alphaBar = new SeekBar(this);
        alphaBar.setMax(80);
        alphaBar.setProgress(Crosshair.alphaPercent(this) - 20);
        tintSeek(alphaBar);
        alphaBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                int percent = progress + 20;
                Crosshair.setAlphaPercent(SidebarService.this, percent);
                alphaValue.setText(percent + "%");
                updateCrosshair();
            }

            public void onStartTrackingTouch(SeekBar sb) {
            }

            public void onStopTrackingTouch(SeekBar sb) {
            }
        });
        card.addView(alphaBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(34)));

        card.addView(label("TINH CHỈNH VỊ TRÍ"));
        final TextView[] offsets = new TextView[2];
        offsets[0] = offsetRow(card, "Lệch X", true);
        offsets[1] = offsetRow(card, "Lệch Y", false);

        TextView center = pill("Đưa về chính giữa", false);
        center.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Crosshair.setOffset(SidebarService.this, 0, 0);
                offsets[0].setText("0dp");
                offsets[1].setText("0dp");
                updateCrosshair();
            }
        });
        LinearLayout.LayoutParams ctr = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ctr.topMargin = dp(10);
        card.addView(center, ctr);

        TextView note = Ui.text(this,
                "Tâm ngắm nằm trên mọi ứng dụng và không chặn thao tác chạm.", Ui.TEXT_CAPTION, Ui.MUTED, false);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        np.topMargin = dp(10);
        card.addView(note, np);
        return card;
    }

    private void paintCrosshairStatus(TextView status, TextView toggle) {
        boolean on = crosshairView != null;
        status.setText(on
                ? "Đang hiển thị · thay đổi bên dưới được áp dụng ngay"
                : "Đang tắt · bật để xem trước và chỉnh trực tiếp");
        toggle.setText(on ? "Đang bật · chạm để tắt" : "Đang tắt · chạm để bật");
        setPillState(toggle, on);
    }

    private void setPillState(TextView t, boolean active) {
        t.setBackground(Ui.bg(active ? Ui.ACCENT : ITEM_BG_SOFT, this, Ui.RADIUS_PILL));
        t.setTextColor(active ? Ui.ON_ACCENT : Ui.TEXT);
    }

    private void tintSeek(SeekBar bar) {
        try {
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
            bar.setThumbTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        } catch (Exception ignored) {
        }
    }

    private TextView offsetRow(LinearLayout card, String name, final boolean xAxis) {
        LinearLayout row = Ui.row(this);
        TextView label = Ui.text(this, name, Ui.TEXT_CAPTION, Ui.TEXT, false);
        row.addView(label, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView value = Ui.text(this,
                (xAxis ? Crosshair.offsetX(this) : Crosshair.offsetY(this)) + "dp", Ui.TEXT_CAPTION, Ui.ACCENT, true);
        row.addView(value);

        TextView minus = pill("\u2212", false);
        minus.setPadding(dp(13), dp(6), dp(13), dp(6));
        minus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                stepOffset(xAxis, -2, value);
            }
        });
        LinearLayout.LayoutParams ml = Ui.lp(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ml.leftMargin = dp(10);
        row.addView(minus, ml);

        TextView plus = pill("+", false);
        plus.setPadding(dp(13), dp(6), dp(13), dp(6));
        plus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                stepOffset(xAxis, 2, value);
            }
        });
        LinearLayout.LayoutParams pl = Ui.lp(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pl.leftMargin = dp(6);
        row.addView(plus, pl);

        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = dp(6);
        card.addView(row, rp);
        return value;
    }

    private void stepOffset(boolean xAxis, int delta, TextView value) {
        int x = Crosshair.offsetX(this);
        int y = Crosshair.offsetY(this);
        if (xAxis) x += delta;
        else y += delta;
        x = clamp(x, -400, 400);
        y = clamp(y, -400, 400);
        Crosshair.setOffset(this, x, y);
        value.setText((xAxis ? x : y) + "dp");
        updateCrosshair();
    }

    private void addCrosshair(boolean announce) {
        if (crosshairView != null) {
            updateCrosshair();
            return;
        }
        CrosshairView v = new CrosshairView(this);
        v.setStyle(Crosshair.style(this));
        v.setColor(Crosshair.color(this));
        v.setSizeDp(Crosshair.sizeDp(this));
        v.setAlpha(Math.max(0.05f, Math.min(1f, Crosshair.alphaPercent(this) / 100f)));
        int size = v.windowSizePx();
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                size, size, TYPE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        crosshairView = v;
        crosshairParams = lp;
        positionCrosshair();
        try {
            wm.addView(v, lp);
        } catch (Exception e) {
            crosshairView = null;
            crosshairParams = null;
            Crosshair.setEnabled(this, false);
            toast("Không bật được tâm ngắm");
            return;
        }
        Crosshair.setEnabled(this, true);
        paintToggle("#crosshair", true, true);
        if (announce) toast("Đã bật tâm ngắm · mở tab để tinh chỉnh");
    }

    private void updateCrosshair() {
        if (crosshairView == null || crosshairParams == null) return;
        crosshairView.setStyle(Crosshair.style(this));
        crosshairView.setColor(Crosshair.color(this));
        crosshairView.setSizeDp(Crosshair.sizeDp(this));
        crosshairView.setAlpha(Math.max(0.05f, Math.min(1f,
                Crosshair.alphaPercent(this) / 100f)));
        int size = crosshairView.windowSizePx();
        crosshairParams.width = size;
        crosshairParams.height = size;
        positionCrosshair();
        try {
            wm.updateViewLayout(crosshairView, crosshairParams);
        } catch (Exception ignored) {
        }
    }

    private void positionCrosshair() {
        if (crosshairView == null || crosshairParams == null) return;
        int size = crosshairParams.width;
        int x = (screenW() - size) / 2 + dp(Crosshair.offsetX(this));
        int y = (screenH() - size) / 2 + dp(Crosshair.offsetY(this));
        crosshairParams.x = clamp(x, -size / 2,
                Math.max(-size / 2, screenW() - size / 2));
        crosshairParams.y = clamp(y, -size / 2,
                Math.max(-size / 2, screenH() - size / 2));
    }

    private void removeCrosshair(boolean announce) {
        detachCrosshair();
        Crosshair.setEnabled(this, false);
        paintToggle("#crosshair", false, true);
        if (announce) toast("Đã tắt tâm ngắm");
    }

    private void detachCrosshair() {
        if (crosshairView != null) {
            try {
                Ui.cancel(crosshairView);                wm.removeView(crosshairView);
            } catch (Exception ignored) {
            }
            crosshairView = null;
        }
        crosshairParams = null;
    }

    // ------------------------------------------------------------ multi timer

    private static final int TIMER_SLOTS = 4;
    private final long[] timerRemain = new long[TIMER_SLOTS];
    private final long[] timerEnd = new long[TIMER_SLOTS];
    private final long[] timerTotal = new long[TIMER_SLOTS];
    private final boolean[] timerRunning = new boolean[TIMER_SLOTS];
    private final TextView[] timerLabels = new TextView[TIMER_SLOTS];
    private final TextView[] timerButtons = new TextView[TIMER_SLOTS];
    private boolean timersLoaded;
    private ToneGenerator tone;

    private void openTimers() {
        if (tabViews.containsKey(TAB_TIMERS)) return;
        loadTimers();
        buildingTab = TAB_TIMERS;
        LinearLayout card = buildTimersPanel();
        buildingTab = null;
        addTab(TAB_TIMERS, card);
    }

    private void loadTimers() {
        if (timersLoaded) return;
        long nowWall = System.currentTimeMillis();
        long nowMono = SystemClock.elapsedRealtime();
        for (int i = 0; i < TIMER_SLOTS; i++) {
            long storedTotal = TimerStore.total(this, i);
            long total = storedTotal > 0 ? storedTotal
                    : Side.timerMinutes(this, i) * 60000L;
            timerTotal[i] = total;
            timerRunning[i] = TimerStore.running(this, i);
            timerEnd[i] = 0L;
            timerRemain[i] = total;
            if (timerRunning[i]) {
                long left = TimerStore.endWall(this, i) - nowWall;
                if (left > 0) {
                    timerRemain[i] = left;
                    timerEnd[i] = nowMono + left;
                } else {
                    // Ended while the process was gone; the alarm already told
                    // the user, so just settle the slot back to a fresh timer.
                    timerRunning[i] = false;
                    timerRemain[i] = total;
                    TimerStore.notifyDone(SidebarService.this, i);
                    TimerStore.clear(SidebarService.this, i);
                }
            } else {
                long storedRemain = TimerStore.remain(this, i);
                if (storedRemain > 0) timerRemain[i] = Math.min(storedRemain, total);
            }
        }
        timersLoaded = true;
    }

    private LinearLayout buildTimersPanel() {
        LinearLayout card = glassCard();
        card.setPadding(dp(14), dp(12), dp(14), dp(14));
        card.addView(header("Đa hẹn giờ", false, null));

        TextView hint = Ui.text(this,
                "4 đồng hồ chạy song song · báo tiếng khi hết giờ", Ui.TEXT_CAPTION, Ui.MUTED, false);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = dp(2);
        hp.bottomMargin = dp(8);
        card.addView(hint, hp);

        final EditText note = new EditText(this);
        note.setBackground(Ui.inner(Ui.SURFACE, this));
        note.setTextColor(Ui.TEXT);
        note.setHintTextColor(Ui.MUTED);
        note.setHint("Lời nhắc khi hết giờ (tuỳ chọn)");
        note.setTextSize(Ui.TEXT_BODY);
        note.setPadding(dp(12), dp(9), dp(12), dp(9));
        note.setSingleLine(true);
        note.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        note.setText(Side.timerNote(this));
        note.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void afterTextChanged(android.text.Editable e) {
                Side.setTimerNote(SidebarService.this, e.toString());
            }
        });
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.bottomMargin = dp(8);
        card.addView(note, nlp);

        for (int i = 0; i < TIMER_SLOTS; i++) {
            card.addView(timerRow(i), timerRowParams(i));
        }

        TextView resetAll = pill("Đặt lại tất cả", false);
        resetAll.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                for (int i = 0; i < TIMER_SLOTS; i++) {
                    timerRunning[i] = false;
                    timerTotal[i] = Side.timerMinutes(SidebarService.this, i) * 60000L;
                    timerRemain[i] = timerTotal[i];
                    TimerStore.save(SidebarService.this, i, false, 0L,
                            timerRemain[i], timerTotal[i]);
                    TimerStore.cancel(SidebarService.this, i);
                }
                handler.removeCallbacks(timerTick);
                updateTimerLabels();
                toast("Đã đặt lại 4 đồng hồ");
            }
        });
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = dp(12);
        card.addView(resetAll, rp);
        return card;
    }

    private LinearLayout.LayoutParams timerRowParams(int index) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (index > 0) p.topMargin = dp(8);
        return p;
    }

    private View timerRow(final int index) {
        LinearLayout box = Ui.col(this);
        box.setBackground(Ui.inner(ITEM_BG_SOFT, this));
        box.setPadding(dp(10), dp(8), dp(10), dp(9));

        LinearLayout top = Ui.row(this);
        TextView name = Ui.text(this, "Hẹn " + (index + 1), Ui.TEXT_CAPTION, Ui.MUTED, true);
        top.addView(name, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView time = Ui.text(this, formatTimer(timerRemain[index]), Ui.TEXT_TITLE, Ui.ACCENT, true);
        time.setTypeface(android.graphics.Typeface.MONOSPACE);
        top.addView(time);
        box.addView(top);

        LinearLayout actions = Ui.row(this);
        TextView minus = pill("\u22121p", false);
        minus.setPadding(dp(9), dp(6), dp(9), dp(6));
        minus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                adjustTimer(index, -1);
            }
        });
        TextView plus = pill("+1p", false);
        plus.setPadding(dp(9), dp(6), dp(9), dp(6));
        plus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                adjustTimer(index, 1);
            }
        });
        final TextView start = pill(timerRunning[index] ? "Tạm dừng" : "Bắt đầu", true);
        start.setPadding(dp(8), dp(6), dp(8), dp(6));
        start.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                toggleTimer(index);
            }
        });
        TextView reset = pill("\u21ba", false);
        reset.setPadding(dp(11), dp(6), dp(11), dp(6));
        reset.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                timerRunning[index] = false;
                timerTotal[index] = Side.timerMinutes(SidebarService.this, index) * 60000L;
                timerRemain[index] = timerTotal[index];
                TimerStore.save(SidebarService.this, index, false, 0L,
                        timerRemain[index], timerTotal[index]);
                TimerStore.cancel(SidebarService.this, index);
                updateTimerLabels();
                stopTimerTickIfIdle();
            }
        });

        actions.addView(minus);
        LinearLayout.LayoutParams lp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = dp(5);
        actions.addView(plus, lp);
        LinearLayout.LayoutParams sp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.6f);
        sp.leftMargin = dp(5);
        actions.addView(start, sp);
        LinearLayout.LayoutParams rp = Ui.lp(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.leftMargin = dp(5);
        actions.addView(reset, rp);

        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.topMargin = dp(7);
        box.addView(actions, ap);

        timerLabels[index] = time;
        timerButtons[index] = start;
        return box;
    }

    private String formatTimer(long ms) {
        long total = Math.max(0, (ms + 999) / 1000);
        long h = total / 3600;
        long m = (total % 3600) / 60;
        long sec = total % 60;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, sec);
        return String.format(Locale.US, "%02d:%02d", m, sec);
    }

    private void toggleTimer(int index) {
        loadTimers();
        long now = SystemClock.elapsedRealtime();
        if (timerRunning[index]) {
            timerRemain[index] = Math.max(0, timerEnd[index] - now);
            timerRunning[index] = false;
            TimerStore.save(this, index, false, 0L, timerRemain[index], timerTotal[index]);
            TimerStore.cancel(this, index);
            stopTimerTickIfIdle();
        } else {
            if (timerRemain[index] <= 0) timerRemain[index] = timerTotal[index];
            if (timerRemain[index] <= 0) timerRemain[index] = 60000L;
            timerEnd[index] = now + timerRemain[index];
            timerRunning[index] = true;
            long wallEnd = System.currentTimeMillis() + timerRemain[index];
            TimerStore.save(this, index, true, wallEnd, timerRemain[index], timerTotal[index]);
            TimerStore.schedule(this, index, wallEnd);
            handler.removeCallbacks(timerTick);
            handler.post(timerTick);
        }
        updateTimerLabels();
        Ui.pop(timerButtons[index]);
    }

    private void adjustTimer(int index, int deltaMinutes) {
        loadTimers();
        long delta = deltaMinutes * 60000L;
        if (timerRunning[index]) {
            long now = SystemClock.elapsedRealtime();
            timerEnd[index] = Math.max(now + 1000L, timerEnd[index] + delta);
            timerRemain[index] = Math.max(0, timerEnd[index] - now);
        } else {
            timerRemain[index] = Math.max(1000L, timerRemain[index] + delta);
        }
        timerTotal[index] = Math.max(60000L, timerRemain[index]);
        int minutes = (int) Math.max(1, Math.round(timerTotal[index] / 60000d));
        Side.setTimerMinutes(this, index, minutes);
        if (timerRunning[index]) {
            long wallEnd = System.currentTimeMillis() + timerRemain[index];
            TimerStore.save(this, index, true, wallEnd, timerRemain[index], timerTotal[index]);
            TimerStore.schedule(this, index, wallEnd);
        } else {
            TimerStore.save(this, index, false, 0L, timerRemain[index], timerTotal[index]);
        }
        updateTimerLabels();
    }

    private void updateTimerLabels() {
        for (int i = 0; i < TIMER_SLOTS; i++) {
            if (timerLabels[i] != null) {
                timerLabels[i].setText(formatTimer(timerRemain[i]));
            }
            if (timerButtons[i] != null) {
                timerButtons[i].setText(timerRunning[i] ? "Tạm dừng" : "Bắt đầu");
                setPillState(timerButtons[i], !timerRunning[i]);
            }
        }
    }

    private final Runnable timerTick = new Runnable() {
        public void run() {
            long now = SystemClock.elapsedRealtime();
            boolean any = false;
            for (int i = 0; i < TIMER_SLOTS; i++) {
                if (!timerRunning[i]) continue;
                long left = timerEnd[i] - now;
                if (left <= 0) {
                    left = 0;
                    timerRunning[i] = false;
                    TimerStore.clear(SidebarService.this, i);
                    TimerStore.notifyDone(SidebarService.this, i);
                    beepTimer();
                    toast("Hết giờ · Hẹn " + (i + 1));
                }
                timerRemain[i] = left;
                any = true;
            }
            updateTimerLabels();
            if (any) handler.postDelayed(timerTick, 250);
        }
    };

    private void stopTimerTickIfIdle() {
        for (int i = 0; i < TIMER_SLOTS; i++) {
            if (timerRunning[i]) return;
        }
        handler.removeCallbacks(timerTick);
    }

    private void restartTimerTick() {
        for (int i = 0; i < TIMER_SLOTS; i++) {
            if (timerRunning[i]) {
                handler.removeCallbacks(timerTick);
                handler.post(timerTick);
                return;
            }
        }
    }

    private void beepTimer() {
        try {
            if (tone == null) {
                tone = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80);
            }
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 260);
            handler.postDelayed(new Runnable() {
                public void run() {
                    try {
                        if (tone != null) {
                            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 260);
                        }
                    } catch (Exception ignored) {
                    }
                }
            }, 430);
        } catch (Exception ignored) {
        }
    }

    private void releaseTone() {
        if (tone != null) {
            try {
                tone.release();
            } catch (Exception ignored) {
            }
            tone = null;
        }
    }

    // ------------------------------------------------------------ system locks

    private SharedPreferences lockPrefs() {
        return getSharedPreferences("locks", MODE_PRIVATE);
    }

    private boolean requireWriteSettings() {
        if (Settings.System.canWrite(this)) return true;
        toast("Cấp quyền Sửa cài đặt hệ thống cho Essentials");
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    android.net.Uri.parse("package:" + getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            toast("Mở Cài đặt → Ứng dụng → Sửa cài đặt hệ thống");
        }
        return false;
    }

    private void toggleBrightnessLock() {
        if (!requireWriteSettings()) return;
        SharedPreferences sp = lockPrefs();
        try {
            android.content.ContentResolver cr = getContentResolver();
            boolean locked = sp.getBoolean("bright", false);
            if (locked) {
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE,
                        sp.getInt("bright_mode", Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC));
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS,
                        sp.getInt("bright_value", 128));
                sp.edit().putBoolean("bright", false).apply();
                toast("Đã mở khoá độ sáng");
            } else {
                int mode = Settings.System.getInt(cr,
                        Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC);
                int value = Settings.System.getInt(cr,
                        Settings.System.SCREEN_BRIGHTNESS, 128);
                sp.edit().putBoolean("bright", true)
                        .putInt("bright_mode", mode)
                        .putInt("bright_value", value).apply();
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, value);
                toast("Đã khoá độ sáng " + Math.round(value * 100f / 255f) + "%");
            }
        } catch (Exception e) {
            toast("Hệ thống chặn đổi độ sáng");
        }
        paintToggle("#brightness", lockPrefs().getBoolean("bright", false), true);
    }

    private void toggleRotationLock() {
        if (!requireWriteSettings()) return;
        SharedPreferences sp = lockPrefs();
        try {
            android.content.ContentResolver cr = getContentResolver();
            boolean locked = sp.getBoolean("rotate", false);
            if (locked) {
                Settings.System.putInt(cr, Settings.System.ACCELEROMETER_ROTATION, 1);
                sp.edit().putBoolean("rotate", false).apply();
                toast("Đã mở khoá xoay màn hình");
            } else {
                int rotation = wm.getDefaultDisplay().getRotation();
                Settings.System.putInt(cr, Settings.System.USER_ROTATION, rotation);
                Settings.System.putInt(cr, Settings.System.ACCELEROMETER_ROTATION, 0);
                sp.edit().putBoolean("rotate", true).apply();
                boolean landscape = rotation == android.view.Surface.ROTATION_90
                        || rotation == android.view.Surface.ROTATION_270;
                toast(landscape ? "Đã khoá hướng ngang" : "Đã khoá hướng dọc");
            }
        } catch (Exception e) {
            toast("Hệ thống chặn đổi hướng xoay");
        }
        paintToggle("#rotate", lockPrefs().getBoolean("rotate", false), true);
    }

    private void toggleDnd() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (!nm.isNotificationPolicyAccessGranted()) {
            toast("Cấp quyền Không làm phiền cho Essentials");
            try {
                Intent i = new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Exception ignored) {
            }
            return;
        }
        try {
            int filter = nm.getCurrentInterruptionFilter();
            if (filter == NotificationManager.INTERRUPTION_FILTER_ALL) {
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY);
                toast("Không làm phiền: chỉ ưu tiên");
            } else {
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL);
                toast("Đã tắt Không làm phiền");
            }
        } catch (Exception e) {
            toast("Hệ thống chặn đổi Không làm phiền");
        }
        paintToggle("#dnd", dndOn(), true);
    }


    // ------------------------------------------------------------ auto clicker

    private boolean autoRunning;
    private float autoX = -1f;
    private float autoY = -1f;
    private int autoInterval = 220;
    private int autoJitter = 15;
    private View autoDot;
    private WindowManager.LayoutParams autoDotParams;
    private TextView autoStatusView;
    private TextView autoStartButton;
    private TextView autoIntervalValue;
    private TextView autoJitterValue;
    private final java.util.Random autoRandom = new java.util.Random();

    private SharedPreferences toolPrefs() {
        return getSharedPreferences("tools", MODE_PRIVATE);
    }

    private void openAutoClick() {
        if (tabViews.containsKey(TAB_AUTOCLICK)) return;
        SharedPreferences sp = toolPrefs();
        autoInterval = sp.getInt("auto_interval", autoInterval);
        autoJitter = sp.getInt("auto_jitter", autoJitter);
        autoX = sp.getFloat("auto_x", autoX);
        autoY = sp.getFloat("auto_y", autoY);
        buildingTab = TAB_AUTOCLICK;
        LinearLayout card = buildAutoPanel();
        buildingTab = null;
        addTab(TAB_AUTOCLICK, card);
    }

    private LinearLayout buildAutoPanel() {
        LinearLayout card = glassCard();
        card.setPadding(dp(14), dp(12), dp(14), dp(14));
        card.addView(header("Tự động chạm", false, null));

        TextView hint = Ui.text(this,
                "Một điểm chạm lặp lại theo chu kỳ, có độ trễ ngẫu nhiên nhẹ. "
                        + "Cần bật Trợ năng cho Essentials.", Ui.TEXT_CAPTION, Ui.MUTED, false);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = dp(2);
        hp.bottomMargin = dp(8);
        card.addView(hint, hp);

        autoStatusView = Ui.text(this, "", Ui.TEXT_CAPTION, Ui.ACCENT, true);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.bottomMargin = dp(8);
        card.addView(autoStatusView, sp);

        LinearLayout chooseRow = Ui.row(this);
        TextView choose = pill("Chọn điểm trên màn hình", true);
        choose.setPadding(dp(10), dp(10), dp(10), dp(10));
        choose.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pickAutoPoint();
            }
        });
        chooseRow.addView(choose, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(chooseRow);

        card.addView(label("CHU KỲ"));
        LinearLayout intervalRow = Ui.row(this);
        TextView minus = pill("\u2212", false);
        minus.setPadding(dp(13), dp(7), dp(13), dp(7));
        minus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                autoInterval = clamp(autoInterval - 50, 50, 3000);
                toolPrefs().edit().putInt("auto_interval", autoInterval).apply();
                paintAutoValues();
            }
        });
        autoIntervalValue = Ui.text(this, autoInterval + " ms", Ui.TEXT_BODY, Ui.TEXT, true);
        autoIntervalValue.setGravity(Gravity.CENTER);
        TextView plus = pill("+", false);
        plus.setPadding(dp(13), dp(7), dp(13), dp(7));
        plus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                autoInterval = clamp(autoInterval + 50, 50, 3000);
                toolPrefs().edit().putInt("auto_interval", autoInterval).apply();
                paintAutoValues();
            }
        });
        intervalRow.addView(minus);
        intervalRow.addView(autoIntervalValue, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        intervalRow.addView(plus);
        card.addView(intervalRow);

        card.addView(label("ĐỘ TRỄ NGẪU NHIÊN"));
        LinearLayout jitterRow = Ui.row(this);
        TextView jminus = pill("\u2212", false);
        jminus.setPadding(dp(13), dp(7), dp(13), dp(7));
        jminus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                autoJitter = clamp(autoJitter - 5, 0, 50);
                toolPrefs().edit().putInt("auto_jitter", autoJitter).apply();
                paintAutoValues();
            }
        });
        autoJitterValue = Ui.text(this, "\u00b1" + autoJitter + "%", Ui.TEXT_BODY, Ui.TEXT, true);
        autoJitterValue.setGravity(Gravity.CENTER);
        TextView jplus = pill("+", false);
        jplus.setPadding(dp(13), dp(7), dp(13), dp(7));
        jplus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                autoJitter = clamp(autoJitter + 5, 0, 50);
                toolPrefs().edit().putInt("auto_jitter", autoJitter).apply();
                paintAutoValues();
            }
        });
        jitterRow.addView(jminus);
        jitterRow.addView(autoJitterValue, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        jitterRow.addView(jplus);
        card.addView(jitterRow);

        autoStartButton = pill("", true);
        autoStartButton.setPadding(dp(10), dp(12), dp(10), dp(12));
        autoStartButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (autoRunning) stopAuto(true);
                else startAuto();
            }
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = dp(14);
        card.addView(autoStartButton, bp);

        TextView note = Ui.text(this,
                "Điểm chạm không ảnh hưởng thao tác khác. Mở tab này bấm Dừng để tắt.", Ui.TEXT_CAPTION, Ui.MUTED, false);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        np.topMargin = dp(10);
        card.addView(note, np);

        paintAutoValues();
        return card;
    }

    private void paintAutoValues() {
        if (autoIntervalValue != null) autoIntervalValue.setText(autoInterval + " ms");
        if (autoJitterValue != null) autoJitterValue.setText("\u00b1" + autoJitter + "%");
        if (autoStatusView != null) {
            autoStatusView.setText(autoX < 0 || autoY < 0
                    ? "Chưa chọn điểm chạm"
                    : "Điểm: " + Math.round(autoX) + ", " + Math.round(autoY)
                        + (autoRunning ? " · đang chạy" : ""));
        }
        if (autoStartButton != null) {
            autoStartButton.setText(autoRunning ? "Dừng tự động chạm" : "Bắt đầu tự động chạm");
            setPillState(autoStartButton, !autoRunning);
        }
    }

    private void pickAutoPoint() {
        closePanel(false);
        hideHandleForCapture();
        final FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0x40000000);

        final AutoPickView view = new AutoPickView(this);
        root.addView(view, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final TextView hint = Ui.text(this, "Chạm vào điểm cần tự động bấm", Ui.TEXT_BODY, Ui.TEXT, false);
        hint.setGravity(Gravity.CENTER);
        hint.setBackground(Ui.inner(Ui.SURFACE_HIGHEST, this));
        hint.setPadding(dp(14), dp(8), dp(14), dp(8));
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        hp.topMargin = dp(42);
        root.addView(hint, hp);

        TextView cancel = Ui.text(this, "Huỷ", Ui.TEXT_BODY, Ui.MUTED, false);
        cancel.setGravity(Gravity.CENTER);
        cancel.setBackground(Ui.inner(Ui.SURFACE_HIGHEST, this));
        cancel.setPadding(dp(20), dp(9), dp(20), dp(9));
        cancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                removeAutoPicker(root);
                restoreAfterCapture();
            }
        });
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        cp.bottomMargin = dp(46);
        root.addView(cancel, cp);

        view.onPick = new Runnable() {
            public void run() {
                autoX = view.pickedX;
                autoY = view.pickedY;
                toolPrefs().edit().putFloat("auto_x", autoX).putFloat("auto_y", autoY).apply();
                removeAutoPicker(root);
                toast("Đã chọn điểm chạm");
                handler.postDelayed(new Runnable() {
                    public void run() {
                        restoreAfterCapture();
                    }
                }, 120);
            }
        };

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                TYPE, WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        try {
            wm.addView(root, lp);
            autoPickRoot = root;
        } catch (Exception e) {
            restoreAfterCapture();
            toast("Không mở được lớp chọn điểm");
        }
    }

    private View autoPickRoot;

    private void removeAutoPicker(View root) {
        if (root == null) return;
        try {
            Ui.cancel(root);            wm.removeView(root);
        } catch (Exception ignored) {
        }
        if (autoPickRoot == root) autoPickRoot = null;
    }

    private class AutoPickView extends View {
        Runnable onPick;
        float pickedX;
        float pickedY;

        AutoPickView(Context c) {
            super(c);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                pickedX = e.getRawX();
                pickedY = e.getRawY();
                if (onPick != null) onPick.run();
            }
            return true;
        }
    }

    private void startAuto() {
        if (!ShotService.ready()) {
            toast("Bật Trợ năng cho Essentials một lần rồi thử lại");
            openAccessibilitySettings();
            return;
        }
        if (autoX < 0 || autoY < 0) {
            toast("Chọn điểm chạm trước");
            return;
        }
        autoRunning = true;
        showAutoDot();
        paintToggle("#autoclick", true, true);
        paintAutoValues();
        handler.removeCallbacks(autoClickTick);
        handler.postDelayed(autoClickTick, 120);
        toast("Bắt đầu tự động chạm");
    }

    private void stopAuto(boolean announce) {
        autoRunning = false;
        handler.removeCallbacks(autoClickTick);
        removeAutoDot();
        paintToggle("#autoclick", false, true);
        paintAutoValues();
        if (announce) toast("Đã dừng tự động chạm");
    }

    private final Runnable autoClickTick = new Runnable() {
        public void run() {
            if (!autoRunning) return;
            float ix = autoX;
            float iy = autoY;
            if (autoJitter > 0) {
                float span = Math.max(dp(1), dp(9) * autoJitter / 100f);
                ix += (autoRandom.nextFloat() * 2f - 1f) * span;
                iy += (autoRandom.nextFloat() * 2f - 1f) * span;
            }
            if (!ShotService.tap(ix, iy)) {
                stopAuto(false);
                toast("Trợ năng ngắt kết nối, đã dừng");
                return;
            }
            int base = Math.max(40, autoInterval);
            int spread = Math.round(base * autoJitter / 100f);
            int delay = base;
            if (spread > 0) {
                delay += autoRandom.nextInt(spread * 2 + 1) - spread;
            }
            handler.postDelayed(this, Math.max(25, delay));
        }
    };

    private void showAutoDot() {
        if (autoDot != null) updateAutoDot();
        if (autoDot == null) {
            View dot = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(0xCC27D3E0);
            g.setStroke(Math.max(1, dp(1)), 0x99FFFFFF);
            dot.setBackground(g);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    dp(14), dp(14), TYPE,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            autoDot = dot;
            autoDotParams = lp;
            try {
                wm.addView(dot, lp);
            } catch (Exception e) {
                autoDot = null;
                autoDotParams = null;
                return;
            }
        }
        updateAutoDot();
    }

    private void updateAutoDot() {
        if (autoDot == null || autoDotParams == null) return;
        autoDotParams.x = clamp(Math.round(autoX) - dp(7), 0, Math.max(0, screenW() - dp(14)));
        autoDotParams.y = clamp(Math.round(autoY) - dp(7), 0, Math.max(0, screenH() - dp(14)));
        try {
            wm.updateViewLayout(autoDot, autoDotParams);
        } catch (Exception ignored) {
        }
    }

    private void removeAutoDot() {
        if (autoDot == null) return;
        try {
            Ui.cancel(autoDot);            wm.removeView(autoDot);
        } catch (Exception ignored) {
        }
        autoDot = null;
        autoDotParams = null;
    }

    // ------------------------------------------------------------ password & hash

    private int passLen = 16;
    private boolean passSpecial = true;

    private void openSecure() {
        if (tabViews.containsKey(TAB_SECURE)) return;
        SharedPreferences sp = getSharedPreferences("secure", MODE_PRIVATE);
        passLen = clamp(sp.getInt("len", passLen), 8, 64);
        passSpecial = sp.getBoolean("special", passSpecial);
        buildingTab = TAB_SECURE;
        LinearLayout card = buildSecurePanel();
        buildingTab = null;
        addTab(TAB_SECURE, card);
    }

    private LinearLayout buildSecurePanel() {
        LinearLayout card = glassCard();
        card.setPadding(dp(14), dp(12), dp(14), dp(14));
        card.addView(header("Tạo mật khẩu", false, null));

        TextView hint = Ui.text(this,
                "Tạo mật khẩu mạnh ngay trên máy, không dùng mạng.", Ui.TEXT_CAPTION, Ui.MUTED, false);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = dp(2);
        card.addView(hint, hp);

        card.addView(label("MẬT KHẨU NGẪU NHIÊN"));
        final TextView password = Ui.text(this, "", Ui.TEXT_BODY, Ui.ACCENT, true);
        password.setTypeface(android.graphics.Typeface.MONOSPACE);
        password.setTextIsSelectable(true);
        password.setBackground(Ui.inner(ITEM_BG_SOFT, this));
        password.setPadding(dp(12), dp(10), dp(12), dp(10));

        final TextView lenValue = Ui.text(this, passLen + " ký tự", Ui.TEXT_CAPTION, Ui.TEXT, false);
        lenValue.setGravity(Gravity.CENTER);
        final TextView special = pill(passSpecial ? "Có ký tự đặc biệt" : "Chỉ chữ & số", false);
        special.setPadding(dp(10), dp(7), dp(10), dp(7));
        special.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                passSpecial = !passSpecial;
                getSharedPreferences("secure", MODE_PRIVATE).edit()
                        .putBoolean("special", passSpecial).apply();
                special.setText(passSpecial ? "Có ký tự đặc biệt" : "Chỉ chữ & số");
                setPillState(special, passSpecial);
            }
        });

        final Runnable generate = new Runnable() {
            public void run() {
                password.setText(generatePassword(passLen, passSpecial));
            }
        };

        LinearLayout lenRow = Ui.row(this);
        TextView minus = pill("\u2212", false);
        minus.setPadding(dp(13), dp(7), dp(13), dp(7));
        minus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                passLen = clamp(passLen - 4, 8, 64);
                lenValue.setText(passLen + " ký tự");
                getSharedPreferences("secure", MODE_PRIVATE).edit()
                        .putInt("len", passLen).apply();
            }
        });
        TextView plus = pill("+", false);
        plus.setPadding(dp(13), dp(7), dp(13), dp(7));
        plus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                passLen = clamp(passLen + 4, 8, 64);
                lenValue.setText(passLen + " ký tự");
                getSharedPreferences("secure", MODE_PRIVATE).edit()
                        .putInt("len", passLen).apply();
            }
        });
        lenRow.addView(minus);
        lenRow.addView(lenValue, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        lenRow.addView(plus);
        LinearLayout.LayoutParams lrp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lrp.topMargin = dp(2);
        card.addView(lenRow, lrp);

        LinearLayout specialRow = Ui.row(this);
        specialRow.addView(special);
        LinearLayout.LayoutParams srp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srp.topMargin = dp(6);
        card.addView(specialRow, srp);
        setPillState(special, passSpecial);

        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pp.topMargin = dp(10);
        card.addView(password, pp);

        LinearLayout passActions = Ui.row(this);
        TextView renew = pill("Tạo mới", true);
        renew.setPadding(dp(10), dp(9), dp(10), dp(9));
        renew.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                generate.run();
                Ui.pop(password);
            }
        });
        TextView copyPass = pill("Chép", false);
        copyPass.setPadding(dp(10), dp(9), dp(10), dp(9));
        copyPass.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (password.getText().length() > 0) {
                    copySensitiveToClipboard(password.getText().toString());
                }
            }
        });
        passActions.addView(renew, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams cp2 = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cp2.leftMargin = dp(6);
        passActions.addView(copyPass, cp2);
        LinearLayout.LayoutParams pap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pap.topMargin = dp(8);
        card.addView(passActions, pap);

        generate.run();
        return card;
    }

    private String generatePassword(int length, boolean special) {
        String upper = "ABCDEFGHJKLMNPQRSTUVWXYZ";
        String lower = "abcdefghijkmnopqrstuvwxyz";
        String digits = "23456789";
        String extra = "!@#$%^&*()-_=+[]{}";
        String pool = upper + lower + digits + (special ? extra : "");
        SecureRandom rnd = new SecureRandom();
        StringBuilder sb = new StringBuilder(length);
        sb.append(upper.charAt(rnd.nextInt(upper.length())));
        sb.append(lower.charAt(rnd.nextInt(lower.length())));
        sb.append(digits.charAt(rnd.nextInt(digits.length())));
        if (special) sb.append(extra.charAt(rnd.nextInt(extra.length())));
        while (sb.length() < length) sb.append(pool.charAt(rnd.nextInt(pool.length())));
        for (int i = sb.length() - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            char t = sb.charAt(i);
            sb.setCharAt(i, sb.charAt(j));
            sb.setCharAt(j, t);
        }
        return sb.toString();
    }

    // ------------------------------------------------------------ battery alert

    private boolean battLowOn;
    private boolean battFullOn;
    private boolean battLowFired;
    private boolean battFullFired;
    private int battLowPct = 25;
    private int battFullPct = 85;
    private int battPct = -1;
    private boolean battCharging;
    private TextView battStatusView;

    private SharedPreferences battPrefs() {
        return getSharedPreferences("battery", MODE_PRIVATE);
    }

    private void openBattery() {
        if (tabViews.containsKey(TAB_BATTERY)) return;
        SharedPreferences sp = battPrefs();
        battLowOn = sp.getBoolean("low_on", false);
        battFullOn = sp.getBoolean("full_on", false);
        battLowPct = clamp(sp.getInt("low_pct", battLowPct), 5, 50);
        battFullPct = clamp(sp.getInt("full_pct", battFullPct), 50, 100);
        buildingTab = TAB_BATTERY;
        LinearLayout card = buildBatteryPanel();
        buildingTab = null;
        addTab(TAB_BATTERY, card);
        refreshBatteryStatus();
    }

    private LinearLayout buildBatteryPanel() {
        LinearLayout card = glassCard();
        card.setPadding(dp(14), dp(12), dp(14), dp(14));
        card.addView(header("Cảnh báo pin", false, null));

        battStatusView = Ui.text(this, "Pin: --%", Ui.TEXT_BODY, Ui.ACCENT, true);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = dp(2);
        sp.bottomMargin = dp(6);
        card.addView(battStatusView, sp);

        card.addView(batteryThresholdRow(true));
        card.addView(batteryThresholdRow(false));

        TextView note = Ui.text(this,
                "Rung nhẹ và hiện thông báo khi pin chạm ngưỡng. Mỗi ngưỡng chỉ báo "
                        + "một lần cho tới khi pin đổi chiều đủ xa.", Ui.TEXT_CAPTION, Ui.MUTED, false);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        np.topMargin = dp(12);
        card.addView(note, np);
        return card;
    }

    private View batteryThresholdRow(final boolean low) {
        LinearLayout box = Ui.col(this);
        box.setBackground(Ui.inner(ITEM_BG_SOFT, this));
        box.setPadding(dp(11), dp(9), dp(11), dp(10));

        LinearLayout top = Ui.row(this);
        TextView name = Ui.text(this, low ? "Báo khi pin thấp" : "Báo khi pin đầy", Ui.TEXT_BODY, Ui.TEXT, false);
        top.addView(name, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView toggle = pill(low ? (battLowOn ? "Bật" : "Tắt")
                : (battFullOn ? "Bật" : "Tắt"), false);
        toggle.setPadding(dp(12), dp(6), dp(12), dp(6));
        setPillState(toggle, low ? battLowOn : battFullOn);
        toggle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (low) {
                    battLowOn = !battLowOn;
                    battPrefs().edit().putBoolean("low_on", battLowOn).apply();
                    toggle.setText(battLowOn ? "Bật" : "Tắt");
                    setPillState(toggle, battLowOn);
                } else {
                    battFullOn = !battFullOn;
                    battPrefs().edit().putBoolean("full_on", battFullOn).apply();
                    toggle.setText(battFullOn ? "Bật" : "Tắt");
                    setPillState(toggle, battFullOn);
                }
                if (battPct >= 0) handleBattery(battPct, battCharging);
            }
        });
        top.addView(toggle);
        box.addView(top);

        final TextView value = Ui.text(this,
                (low ? battLowPct : battFullPct) + "%", Ui.TEXT_TITLE, Ui.ACCENT, true);
        value.setTypeface(android.graphics.Typeface.MONOSPACE);

        LinearLayout row = Ui.row(this);
        TextView minus = pill("\u22125", false);
        minus.setPadding(dp(11), dp(6), dp(11), dp(6));
        minus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (low) battLowPct = clamp(battLowPct - 5, 5, 50);
                else battFullPct = clamp(battFullPct - 5, 50, 100);
                value.setText((low ? battLowPct : battFullPct) + "%");
                battPrefs().edit()
                        .putInt(low ? "low_pct" : "full_pct",
                                low ? battLowPct : battFullPct).apply();
            }
        });
        TextView plus = pill("+5", false);
        plus.setPadding(dp(11), dp(6), dp(11), dp(6));
        plus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (low) battLowPct = clamp(battLowPct + 5, 5, 50);
                else battFullPct = clamp(battFullPct + 5, 50, 100);
                value.setText((low ? battLowPct : battFullPct) + "%");
                battPrefs().edit()
                        .putInt(low ? "low_pct" : "full_pct",
                                low ? battLowPct : battFullPct).apply();
            }
        });
        row.addView(minus);
        row.addView(value, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(plus);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = dp(8);
        box.addView(row, rp);

        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = dp(10);
        box.setLayoutParams(bp);
        return box;
    }

    private void refreshBatteryStatus() {
        if (battStatusView == null) return;
        if (battPct < 0) {
            battStatusView.setText("Pin: --%");
            return;
        }
        battStatusView.setText("Pin: " + battPct + "% · "
                + (battCharging ? "đang sạc" : "đang dùng pin"));
    }

    private void handleBattery(int pct, boolean charging) {
        battPct = pct;
        battCharging = charging;
        if (charging || pct > battLowPct + 2) battLowFired = false;
        if (!charging || pct < battFullPct - 2) battFullFired = false;

        if (battLowOn && !charging && pct <= battLowPct && !battLowFired) {
            battLowFired = true;
            alertBattery("Pin thấp · " + pct + "%", "Cắm sạc để tránh tụt nguồn");
        }
        if (battFullOn && charging && pct >= battFullPct && !battFullFired) {
            battFullFired = true;
            alertBattery("Pin đã đầy · " + pct + "%", "Rút sạc để giữ tuổi thọ pin");
        }
        refreshBatteryStatus();
    }

    private void alertBattery(String title, String sub) {
        toast(title + " · " + sub);
        try {
            Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (v == null || !v.hasVibrator()) return;
            if (Build.VERSION.SDK_INT >= 26) {
                v.vibrate(VibrationEffect.createOneShot(170,
                        VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                v.vibrate(170);
            }
        } catch (Exception ignored) {
        }
    }

    private BroadcastReceiver batteryReceiver;

    private void registerBatteryMonitor() {
        if (batteryReceiver != null) return;
        SharedPreferences sp = battPrefs();
        battLowOn = sp.getBoolean("low_on", false);
        battFullOn = sp.getBoolean("full_on", false);
        battLowPct = clamp(sp.getInt("low_pct", battLowPct), 5, 50);
        battFullPct = clamp(sp.getInt("full_pct", battFullPct), 50, 100);
        batteryReceiver = new BroadcastReceiver() {
            public void onReceive(Context c, Intent i) {
                if (i == null) return;
                int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                if (level < 0 || scale <= 0) return;
                int pct = Math.round(level * 100f / scale);
                int status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                        || status == BatteryManager.BATTERY_STATUS_FULL;
                handleBattery(pct, charging);
            }
        };
        try {
            registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        } catch (Exception e) {
            batteryReceiver = null;
        }
    }

    private void unregisterBatteryMonitor() {
        if (batteryReceiver == null) return;
        try {
            unregisterReceiver(batteryReceiver);
        } catch (Exception ignored) {
        }
        batteryReceiver = null;
    }

    // ------------------------------------------------------------ screen state

    private BroadcastReceiver screenReceiver;

    /** Stops auto click when the screen turns off: taps would else queue up
     *  at coordinates that no longer mean anything when it comes back. */
    private void registerScreenMonitor() {
        if (screenReceiver != null) return;
        screenReceiver = new BroadcastReceiver() {
            public void onReceive(Context c, Intent i) {
                if (i == null || !Intent.ACTION_SCREEN_OFF.equals(i.getAction())) return;
                if (autoRunning) stopAuto(true);
                handler.removeCallbacks(autoClickTick);
            }
        };
        try {
            IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(screenReceiver, f, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(screenReceiver, f);
            }
        } catch (Exception e) {
            screenReceiver = null;
        }
    }

    private void unregisterScreenMonitor() {
        if (screenReceiver == null) return;
        try {
            unregisterReceiver(screenReceiver);
        } catch (Exception ignored) {
        }
        screenReceiver = null;
    }

    // ------------------------------------------------------------ floating reference image

    private ImageView refView;
    private WindowManager.LayoutParams refParams;
    private Bitmap refBitmap;
    private boolean refPinned;
    private boolean refClickThrough;
    private int refAlpha = 92;
    private int refWidthPct = 60;
    private TextView refStateView;

    private SharedPreferences refPrefs() {
        return getSharedPreferences("refimage", MODE_PRIVATE);
    }

    static void setReferenceImage(Context c, Uri uri) {
        if (uri == null) return;
        c.getSharedPreferences("refimage", Context.MODE_PRIVATE).edit()
                .putString("uri", uri.toString())
                .putBoolean("on", true)
                .apply();
        if (current != null) current.showReference(true);
    }

    private void openRefImage() {
        if (tabViews.containsKey(TAB_REFIMAGE)) return;
        SharedPreferences sp = refPrefs();
        refAlpha = clamp(sp.getInt("alpha", refAlpha), 20, 100);
        refClickThrough = sp.getBoolean("click", refClickThrough);
        refWidthPct = clamp(sp.getInt("width", refWidthPct), 20, 100);
        buildingTab = TAB_REFIMAGE;
        LinearLayout card = buildRefPanel();
        buildingTab = null;
        addTab(TAB_REFIMAGE, card);
        paintRefState();
    }

    private LinearLayout buildRefPanel() {
        LinearLayout card = glassCard();
        card.setPadding(dp(14), dp(12), dp(14), dp(14));
        card.addView(header("Ảnh tham chiếu nổi", false, null));

        TextView hint = Ui.text(this,
                "Ghim một ảnh lên màn hình để vừa xem mẫu vừa vẽ hoặc làm việc ở app khác.", Ui.TEXT_CAPTION, Ui.MUTED, false);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = dp(2);
        hp.bottomMargin = dp(8);
        card.addView(hint, hp);

        refStateView = Ui.text(this, "", Ui.TEXT_CAPTION, Ui.ACCENT, true);
        LinearLayout.LayoutParams ssp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ssp.bottomMargin = dp(8);
        card.addView(refStateView, ssp);

        TextView choose = pill("Chọn ảnh từ thư viện", true);
        choose.setPadding(dp(10), dp(11), dp(10), dp(11));
        choose.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                closePanel(false);
                try {
                    Intent i = new Intent(SidebarService.this, RefImageActivity.class);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                } catch (Exception e) {
                    toast("Không mở được thư viện ảnh");
                }
            }
        });
        card.addView(choose);

        LinearLayout pinRow = Ui.row(this);
        final TextView pin = pill("", false);
        pin.setPadding(dp(8), dp(10), dp(8), dp(10));
        pin.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (refPinned) removeReference(true);
                else showReference(true);
                paintRefState();
            }
        });
        pinRow.addView(pin, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView click = pill("", false);
        click.setPadding(dp(8), dp(10), dp(8), dp(10));
        click.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                refClickThrough = !refClickThrough;
                refPrefs().edit().putBoolean("click", refClickThrough).apply();
                applyRefTouchMode();
                paintRefState();
            }
        });
        LinearLayout.LayoutParams clp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.leftMargin = dp(6);
        pinRow.addView(click, clp);
        LinearLayout.LayoutParams prp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        prp.topMargin = dp(8);
        card.addView(pinRow, prp);

        card.addView(label("ĐỘ MỜ"));
        final TextView alphaValue = Ui.text(this, refAlpha + "%", Ui.TEXT_CAPTION, Ui.TEXT, true);
        alphaValue.setGravity(Gravity.CENTER);
        LinearLayout alphaRow = Ui.row(this);
        TextView aminus = pill("\u2212", false);
        aminus.setPadding(dp(13), dp(7), dp(13), dp(7));
        aminus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                refAlpha = clamp(refAlpha - 10, 20, 100);
                refPrefs().edit().putInt("alpha", refAlpha).apply();
                alphaValue.setText(refAlpha + "%");
                applyRefAlpha();
            }
        });
        TextView aplus = pill("+", false);
        aplus.setPadding(dp(13), dp(7), dp(13), dp(7));
        aplus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                refAlpha = clamp(refAlpha + 10, 20, 100);
                refPrefs().edit().putInt("alpha", refAlpha).apply();
                alphaValue.setText(refAlpha + "%");
                applyRefAlpha();
            }
        });
        alphaRow.addView(aminus);
        alphaRow.addView(alphaValue, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        alphaRow.addView(aplus);
        card.addView(alphaRow);

        card.addView(label("KÍCH THƯỚC"));
        final TextView widthValue = Ui.text(this, refWidthPct + "% bề ngang", Ui.TEXT_CAPTION, Ui.TEXT, true);
        widthValue.setGravity(Gravity.CENTER);
        LinearLayout sizeRow = Ui.row(this);
        TextView sminus = pill("\u2212", false);
        sminus.setPadding(dp(13), dp(7), dp(13), dp(7));
        sminus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                refWidthPct = clamp(refWidthPct - 10, 20, 100);
                refPrefs().edit().putInt("width", refWidthPct).apply();
                widthValue.setText(refWidthPct + "% bề ngang");
                applyRefSize();
            }
        });
        TextView splus = pill("+", false);
        splus.setPadding(dp(13), dp(7), dp(13), dp(7));
        splus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                refWidthPct = clamp(refWidthPct + 10, 20, 100);
                refPrefs().edit().putInt("width", refWidthPct).apply();
                widthValue.setText(refWidthPct + "% bề ngang");
                applyRefSize();
            }
        });
        sizeRow.addView(sminus);
        sizeRow.addView(widthValue, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sizeRow.addView(splus);
        card.addView(sizeRow);

        TextView note = Ui.text(this,
                "Khi tắt Xuyên thấu: kéo ảnh để dời, chụm hai ngón để phóng to/thu nhỏ. "
                        + "Bật Xuyên thấu để vẽ xuyên qua ảnh.", Ui.TEXT_CAPTION, Ui.MUTED, false);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        np.topMargin = dp(12);
        card.addView(note, np);

        refPinButton = pin;
        refClickButton = click;
        paintRefState();
        return card;
    }

    private TextView refPinButton;
    private TextView refClickButton;

    private void paintRefState() {
        boolean hasImage = refPrefs().getString("uri", null) != null;
        if (refStateView != null) {
            refStateView.setText(refPinned ? "Đang ghim ảnh trên màn hình"
                    : hasImage ? "Đã chọn ảnh · chưa ghim"
                    : "Chưa chọn ảnh");
        }
        if (refPinButton != null) {
            refPinButton.setText(refPinned ? "Gỡ ảnh khỏi màn hình" : "Ghim ảnh lên màn hình");
            setPillState(refPinButton, !refPinned);
        }
        if (refClickButton != null) {
            refClickButton.setText(refClickThrough ? "Xuyên thấu: bật" : "Xuyên thấu: tắt");
            setPillState(refClickButton, refClickThrough);
        }
    }

    private Bitmap loadRefBitmap(Uri uri) {
        InputStream in = null;
        try {
            BitmapFactory.Options probe = new BitmapFactory.Options();
            probe.inJustDecodeBounds = true;
            in = getContentResolver().openInputStream(uri);
            BitmapFactory.decodeStream(in, null, probe);
            if (in != null) in.close();
            if (probe.outWidth <= 0 || probe.outHeight <= 0) return null;
            int sample = 1;
            while (probe.outWidth / (sample * 2) >= 1400
                    && probe.outHeight / (sample * 2) >= 1400) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            in = getContentResolver().openInputStream(uri);
            return BitmapFactory.decodeStream(in, null, opts);
        } catch (Exception e) {
            return null;
        } finally {
            try {
                if (in != null) in.close();
            } catch (Exception ignored) {
            }
        }
    }

    private void showReference(boolean announce) {
        String raw = refPrefs().getString("uri", null);
        if (raw == null) {
            toast("Chọn ảnh tham chiếu trước");
            return;
        }
        Uri uri;
        try {
            uri = Uri.parse(raw);
        } catch (Exception e) {
            toast("Đường dẫn ảnh không hợp lệ");
            return;
        }
        removeReferenceWindow();
        Bitmap bmp = loadRefBitmap(uri);
        if (bmp == null) {
            toast("Không đọc được ảnh");
            return;
        }
        refBitmap = bmp;
        int w = Math.max(dp(80), Math.round(screenW() * refWidthPct / 100f));
        int h = Math.max(dp(80), Math.round(w * bmp.getHeight() / (float) bmp.getWidth()));
        if (h > screenH() - dp(24)) {
            h = Math.max(dp(80), screenH() - dp(24));
            w = Math.max(dp(80), Math.round(h * bmp.getWidth() / (float) bmp.getHeight()));
        }

        ImageView view = new ImageView(this);
        view.setImageBitmap(bmp);
        view.setScaleType(ImageView.ScaleType.FIT_XY);
        view.setAlpha(refAlpha / 100f);
        view.setOnTouchListener(refTouch);

        SharedPreferences sp = refPrefs();
        int x = clamp(sp.getInt("x", dp(16)), 0, Math.max(0, screenW() - w));
        int y = clamp(sp.getInt("y", screenH() / 3), 0, Math.max(0, screenH() - h));

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                w, h, TYPE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | (refClickThrough ? WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE : 0)
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = x;
        lp.y = y;

        try {
            wm.addView(view, lp);
        } catch (Exception e) {
            if (refBitmap != null) refBitmap.recycle();
            refBitmap = null;
            toast("Không ghim được ảnh");
            return;
        }
        refView = view;
        refParams = lp;
        refPinned = true;
        refPrefs().edit().putBoolean("on", true).apply();
        paintToggle("#refimage", true, true);
        paintRefState();
        if (announce) toast("Đã ghim ảnh tham chiếu");
    }

    private void removeReference(boolean announce) {
        removeReferenceWindow();
        refPrefs().edit().putBoolean("on", false).apply();
        paintToggle("#refimage", false, true);
        paintRefState();
        if (announce) toast("Đã gỡ ảnh");
    }

    private void removeReferenceWindow() {
        if (refView != null) {
            try {
                Ui.cancel(refView);                wm.removeView(refView);
            } catch (Exception ignored) {
            }
            refView = null;
        }
        refParams = null;
        if (refBitmap != null) {
            refBitmap.recycle();
            refBitmap = null;
        }
        refPinned = false;
    }

    private void applyRefAlpha() {
        if (refView != null) refView.setAlpha(refAlpha / 100f);
    }

    private void applyRefTouchMode() {
        if (refView == null || refParams == null) return;
        refParams.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | (refClickThrough ? WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE : 0)
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        try {
            wm.updateViewLayout(refView, refParams);
        } catch (Exception ignored) {
        }
    }

    private void applyRefSize() {
        if (refView == null || refParams == null || refBitmap == null) return;
        int w = Math.max(dp(80), Math.round(screenW() * refWidthPct / 100f));
        int h = Math.max(dp(80), Math.round(w * refBitmap.getHeight()
                / (float) refBitmap.getWidth()));
        if (h > screenH() - dp(24)) {
            h = Math.max(dp(80), screenH() - dp(24));
            w = Math.max(dp(80), Math.round(h * refBitmap.getWidth()
                    / (float) refBitmap.getHeight()));
        }
        refParams.width = w;
        refParams.height = h;
        refParams.x = clamp(refParams.x, 0, Math.max(0, screenW() - w));
        refParams.y = clamp(refParams.y, 0, Math.max(0, screenH() - h));
        try {
            wm.updateViewLayout(refView, refParams);
        } catch (Exception ignored) {
        }
        refPrefs().edit().putInt("x", refParams.x).putInt("y", refParams.y).apply();
    }

    private final View.OnTouchListener refTouch = new View.OnTouchListener() {
        private float downX;
        private float downY;
        private int startX;
        private int startY;
        private float startDist;
        private int startW;
        private int startH;
        private boolean pinching;

        public boolean onTouch(View view, MotionEvent e) {
            if (refParams == null) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX();
                    downY = e.getRawY();
                    startX = refParams.x;
                    startY = refParams.y;
                    pinching = false;
                    return true;
                case MotionEvent.ACTION_POINTER_DOWN:
                    if (e.getPointerCount() >= 2) {
                        pinching = true;
                        startDist = spacing(e);
                        startW = refParams.width;
                        startH = refParams.height;
                    }
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (pinching && e.getPointerCount() >= 2 && startDist > 1f) {
                        float k = spacing(e) / startDist;
                        int w = clamp(Math.round(startW * k), dp(70), screenW());
                        int h = Math.max(dp(70), Math.round(w * startH / (float) startW));
                        if (h > screenH()) {
                            h = screenH();
                            w = Math.max(dp(70), Math.round(h * startW / (float) startH));
                        }
                        int cx = refParams.x + refParams.width / 2;
                        int cy = refParams.y + refParams.height / 2;
                        refParams.width = w;
                        refParams.height = h;
                        refParams.x = clamp(cx - w / 2, 0, Math.max(0, screenW() - w));
                        refParams.y = clamp(cy - h / 2, 0, Math.max(0, screenH() - h));
                        try {
                            wm.updateViewLayout(refView, refParams);
                        } catch (Exception ignored) {
                        }
                    } else if (!pinching) {
                        refParams.x = clamp(startX + Math.round(e.getRawX() - downX),
                                -refParams.width / 2,
                                Math.max(-refParams.width / 2, screenW() - refParams.width / 2));
                        refParams.y = clamp(startY + Math.round(e.getRawY() - downY),
                                -refParams.height / 2,
                                Math.max(-refParams.height / 2, screenH() - refParams.height / 2));
                        try {
                            wm.updateViewLayout(refView, refParams);
                        } catch (Exception ignored) {
                        }
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (refParams != null) {
                        refParams.x = clamp(refParams.x, 0,
                                Math.max(0, screenW() - refParams.width));
                        refParams.y = clamp(refParams.y, 0,
                                Math.max(0, screenH() - refParams.height));
                        try {
                            wm.updateViewLayout(refView, refParams);
                        } catch (Exception ignored) {
                        }
                        refPrefs().edit()
                                .putInt("x", refParams.x)
                                .putInt("y", refParams.y)
                                .apply();
                        refWidthPct = clamp(Math.round(refParams.width * 100f / screenW()),
                                20, 100);
                        refPrefs().edit().putInt("width", refWidthPct).apply();
                    }
                    pinching = false;
                    return true;
                default:
                    return false;
            }
        }

        private float spacing(MotionEvent e) {
            if (e.getPointerCount() < 2) return 1f;
            float dx = e.getX(0) - e.getX(1);
            float dy = e.getY(0) - e.getY(1);
            return Math.max(1f, (float) Math.hypot(dx, dy));
        }
    };


    // ------------------------------------------------------------ settings shortcuts

    private void openSystemSettings(Intent intent, String fallback) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
            return;
        } catch (Exception ignored) {
        }
        try {
            Intent f = new Intent(fallback);
            f.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(f);
        } catch (Exception e) {
            toast("Máy không mở được trang cài đặt này");
        }
    }

    // ------------------------------------------------------------ sticky scratchpad

    private View stickyView;
    private WindowManager.LayoutParams stickyParams;
    private EditText stickyEdit;
    private boolean stickyOn;
    private int stickyAlpha = 80;
    private boolean stickyClickThrough;
    private TextView stickyStatusView;
    private TextView stickyPinButton;
    private TextView stickyClickButton;

    private SharedPreferences stickyPrefs() {
        return getSharedPreferences("sticky", MODE_PRIVATE);
    }

    private void openSticky() {
        if (tabViews.containsKey(TAB_STICKY)) return;
        SharedPreferences sp = stickyPrefs();
        stickyAlpha = clamp(sp.getInt("alpha", stickyAlpha), 20, 100);
        stickyClickThrough = sp.getBoolean("click", false);
        buildingTab = TAB_STICKY;
        LinearLayout card = buildStickyPanel();
        buildingTab = null;
        addTab(TAB_STICKY, card);
        paintStickyState();
    }

    private LinearLayout buildStickyPanel() {
        LinearLayout card = glassCard();
        card.setPadding(dp(14), dp(12), dp(14), dp(14));
        card.addView(header("Bảng nháp ghim", false, null));

        TextView hint = Ui.text(this,
                "Tờ giấy nháp nhỏ đè lên màn hình để chép token, port hay tọa độ khi làm việc giữa hai cửa sổ.", Ui.TEXT_CAPTION, Ui.MUTED, false);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = dp(2);
        hp.bottomMargin = dp(8);
        card.addView(hint, hp);

        stickyStatusView = Ui.text(this, "", Ui.TEXT_CAPTION, Ui.ACCENT, true);
        LinearLayout.LayoutParams ssp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ssp.bottomMargin = dp(8);
        card.addView(stickyStatusView, ssp);

        LinearLayout pinRow = Ui.row(this);
        stickyPinButton = pill("", true);
        stickyPinButton.setPadding(dp(8), dp(11), dp(8), dp(11));
        stickyPinButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (stickyOn) hideSticky(true);
                else showSticky(true);
                paintStickyState();
            }
        });
        stickyClickButton = pill("", false);
        stickyClickButton.setPadding(dp(8), dp(11), dp(8), dp(11));
        stickyClickButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                stickyClickThrough = !stickyClickThrough;
                stickyPrefs().edit().putBoolean("click", stickyClickThrough).apply();
                applyStickyTouchMode();
                paintStickyState();
            }
        });
        pinRow.addView(stickyPinButton, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams ccp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ccp.leftMargin = dp(6);
        pinRow.addView(stickyClickButton, ccp);
        card.addView(pinRow);

        card.addView(label("ĐỘ TRONG SUỐT"));
        final TextView alphaValue = Ui.text(this, stickyAlpha + "%", Ui.TEXT_CAPTION, Ui.TEXT, true);
        alphaValue.setGravity(Gravity.CENTER);
        LinearLayout alphaRow = Ui.row(this);
        TextView aminus = pill("\u2212", false);
        aminus.setPadding(dp(13), dp(7), dp(13), dp(7));
        aminus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                stickyAlpha = clamp(stickyAlpha - 10, 20, 100);
                stickyPrefs().edit().putInt("alpha", stickyAlpha).apply();
                alphaValue.setText(stickyAlpha + "%");
                if (stickyView != null) stickyView.setAlpha(stickyAlpha / 100f);
            }
        });
        TextView aplus = pill("+", false);
        aplus.setPadding(dp(13), dp(7), dp(13), dp(7));
        aplus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                stickyAlpha = clamp(stickyAlpha + 10, 20, 100);
                stickyPrefs().edit().putInt("alpha", stickyAlpha).apply();
                alphaValue.setText(stickyAlpha + "%");
                if (stickyView != null) stickyView.setAlpha(stickyAlpha / 100f);
            }
        });
        alphaRow.addView(aminus);
        alphaRow.addView(alphaValue, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        alphaRow.addView(aplus);
        card.addView(alphaRow);

        TextView clear = pill("Xoá nội dung nháp", false);
        clear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                stickyPrefs().edit().putString("text", "").apply();
                if (stickyEdit != null) stickyEdit.setText("");
                toast("Đã xoá bảng nháp");
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(6);
        card.addView(clear, clp);

        TextView note = Ui.text(this,
                "Kéo thanh NHÁP để dời bảng. Bật Xuyên thấu để chạm thẳng vào nút bên dưới; tắt để kéo và gõ.", Ui.TEXT_CAPTION, Ui.MUTED, false);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        np.topMargin = dp(12);
        card.addView(note, np);

        paintStickyState();
        return card;
    }

    private void paintStickyState() {
        if (stickyStatusView != null) {
            boolean hasText = !stickyPrefs().getString("text", "").isEmpty();
            stickyStatusView.setText(stickyOn ? "Đang ghim trên màn hình"
                    : hasText ? "Có nội dung · chưa ghim" : "Bảng nháp trống");
        }
        if (stickyPinButton != null) {
            stickyPinButton.setText(stickyOn ? "Bỏ ghim" : "Ghim bảng");
            setPillState(stickyPinButton, !stickyOn);
        }
        if (stickyClickButton != null) {
            stickyClickButton.setText(stickyClickThrough ? "Xuyên thấu" : "Nhận chạm");
            setPillState(stickyClickButton, stickyClickThrough);
        }
    }

    private void applyStickyTouchMode() {
        if (stickyView == null || stickyParams == null) return;
        stickyParams.flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | (stickyClickThrough
                ? WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE : 0);
        try {
            wm.updateViewLayout(stickyView, stickyParams);
        } catch (Exception ignored) {
        }
    }

    private void showSticky(boolean announce) {
        if (stickyView != null) {
            paintStickyState();
            return;
        }
        SharedPreferences sp = stickyPrefs();
        stickyAlpha = clamp(sp.getInt("alpha", stickyAlpha), 20, 100);

        LinearLayout box = Ui.col(this);
        box.setBackground(Ui.inner(Ui.SURFACE_HIGHEST, this));
        box.setPadding(dp(10), dp(8), dp(10), dp(8));
        box.setAlpha(stickyAlpha / 100f);

        LinearLayout headerRow = Ui.row(this);
        TextView tag = Ui.text(this, "NHÁP", Ui.TEXT_CAPTION, Ui.ACCENT, true);
        tag.setLetterSpacing(0.14f);
        headerRow.addView(tag, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = Ui.text(this, "\u00d7", Ui.TEXT_GLYPH, Ui.MUTED, false);
        close.setPadding(dp(8), 0, dp(4), 0);
        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                saveStickyText();
                hideSticky(false);
            }
        });
        headerRow.addView(close);
        box.addView(headerRow);

        final EditText edit = new EditText(this);
        edit.setBackground(null);
        edit.setTextColor(Ui.TEXT);
        edit.setHintTextColor(Ui.MUTED);
        edit.setHint("Token, port, tọa độ...");
        edit.setTextSize(Ui.TEXT_CAPTION);
        edit.setTypeface(android.graphics.Typeface.MONOSPACE);
        edit.setGravity(Gravity.TOP | Gravity.START);
        edit.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        edit.setPadding(dp(2), dp(6), dp(2), dp(2));
        edit.setText(sp.getString("text", ""));
        edit.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void afterTextChanged(android.text.Editable e) {
                stickyPrefs().edit().putString("text", e.toString()).apply();
            }
        });
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        ep.topMargin = dp(2);
        box.addView(edit, ep);
        stickyEdit = edit;

        int w = dp(252);
        int h = dp(150);
        int x = clamp(sp.getInt("x", dp(14)), 0, Math.max(0, screenW() - w));
        int y = clamp(sp.getInt("y", screenH() / 4), 0, Math.max(0, screenH() - h));

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                w, h, TYPE,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | (stickyClickThrough
                        ? WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE : 0),
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = x;
        lp.y = y;
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED;

        headerRow.setOnTouchListener(new View.OnTouchListener() {
            float downX;
            float downY;
            int startX;
            int startY;

            public boolean onTouch(View v, MotionEvent e) {
                if (stickyParams == null) return false;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        downY = e.getRawY();
                        startX = stickyParams.x;
                        startY = stickyParams.y;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        stickyParams.x = clamp(startX + Math.round(e.getRawX() - downX),
                                0, Math.max(0, screenW() - stickyParams.width));
                        stickyParams.y = clamp(startY + Math.round(e.getRawY() - downY),
                                0, Math.max(0, screenH() - stickyParams.height));
                        try {
                            wm.updateViewLayout(stickyView, stickyParams);
                        } catch (Exception ignored) {
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (stickyParams != null) {
                            stickyPrefs().edit()
                                    .putInt("x", stickyParams.x)
                                    .putInt("y", stickyParams.y)
                                    .apply();
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });

        try {
            wm.addView(box, lp);
        } catch (Exception e) {
            stickyEdit = null;
            toast("Không ghim được bảng nháp");
            return;
        }
        stickyView = box;
        stickyParams = lp;
        stickyOn = true;
        stickyPrefs().edit().putBoolean("on", true).apply();
        paintToggle("#sticky", true, true);
        paintStickyState();
        if (announce) toast("Đã ghim bảng nháp");
    }

    private void hideSticky(boolean announce) {
        saveStickyText();
        removeStickyWindow();
        stickyPrefs().edit().putBoolean("on", false).apply();
        paintToggle("#sticky", false, true);
        paintStickyState();
        if (announce) toast("Đã bỏ ghim bảng nháp");
    }

    private void saveStickyText() {
        if (stickyEdit != null) {
            stickyPrefs().edit()
                    .putString("text", stickyEdit.getText().toString())
                    .apply();
        }
    }

    private void removeStickyWindow() {
        if (stickyView != null) {
            try {
                Ui.cancel(stickyView);                wm.removeView(stickyView);
            } catch (Exception ignored) {
            }
        }
        stickyView = null;
        stickyParams = null;
        stickyEdit = null;
        stickyOn = false;
    }

    // ------------------------------------------------------------ counter slots

    private static final int FARM_SLOTS = 3;
    private static final String[] FARM_DEFAULT_NAMES = {
            "Ván thắng", "Rương đã mở", "Nguyên liệu"
    };
    private final TextView[] farmValues = new TextView[FARM_SLOTS];
    private final EditText[] farmNames = new EditText[FARM_SLOTS];

    private SharedPreferences farmPrefs() {
        return getSharedPreferences("farm", MODE_PRIVATE);
    }

    private int farmValue(int i) {
        return farmPrefs().getInt("val" + i, 0);
    }

    private void setFarmValue(int i, int value) {
        farmPrefs().edit().putInt("val" + i, Math.max(0, value)).apply();
    }

    private String farmName(int i) {
        return farmPrefs().getString("name" + i, FARM_DEFAULT_NAMES[i]);
    }

    private View farmRow(final int index) {
        LinearLayout box = Ui.col(this);
        box.setBackground(Ui.inner(ITEM_BG_SOFT, this));
        box.setPadding(dp(11), dp(7), dp(11), dp(9));

        LinearLayout top = Ui.row(this);
        final EditText name = new EditText(this);
        name.setBackground(null);
        name.setTextColor(Ui.TEXT);
        name.setTextSize(Ui.TEXT_BODY);
        name.setHintTextColor(Ui.MUTED);
        name.setHint("Tên chỉ số");
        name.setSingleLine(true);
        name.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        name.setPadding(0, 0, dp(6), 0);
        name.setText(farmName(index));
        name.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void afterTextChanged(android.text.Editable e) {
                farmPrefs().edit().putString("name" + index, e.toString()).apply();
            }
        });
        farmNames[index] = name;
        top.addView(name, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView value = Ui.text(this, String.valueOf(farmValue(index)), Ui.TEXT_HERO, Ui.ACCENT, true);
        value.setTypeface(android.graphics.Typeface.MONOSPACE);
        value.setGravity(Gravity.END);
        value.setMinWidth(dp(58));
        farmValues[index] = value;
        top.addView(value);
        box.addView(top);

        LinearLayout actions = Ui.row(this);
        TextView minus = pill("\u22121", false);
        minus.setPadding(dp(8), dp(6), dp(8), dp(6));
        minus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                setFarmValue(index, farmValue(index) - 1);
                paintFarmValue(index);
            }
        });
        TextView reset = pill("Đặt lại", false);
        reset.setPadding(dp(8), dp(6), dp(8), dp(6));
        reset.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                setFarmValue(index, 0);
                paintFarmValue(index);
            }
        });
        TextView plus = pill("+1", true);
        plus.setPadding(dp(8), dp(6), dp(8), dp(6));
        plus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                setFarmValue(index, farmValue(index) + 1);
                paintFarmValue(index);
            }
        });
        LinearLayout.LayoutParams lp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        actions.addView(minus, lp);
        LinearLayout.LayoutParams lp2 = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp2.leftMargin = dp(5);
        actions.addView(reset, lp2);
        LinearLayout.LayoutParams lp3 = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp3.leftMargin = dp(5);
        actions.addView(plus, lp3);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.topMargin = dp(6);
        box.addView(actions, ap);
        return box;
    }

    private void paintFarmValue(int index) {
        TextView value = farmValues[index];
        if (value == null) return;
        value.setText(String.valueOf(farmValue(index)));
        Ui.pop(value);
    }


    // ------------------------------------------------------------ ruler overlay

    private void startRuler() {
        if (rulerRoot != null) return;
        final RulerView ruler = new RulerView(this);
        FrameLayout root = new FrameLayout(this);
        root.addView(ruler, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final TextView unit = pill("Đơn vị: dp", false);
        TextView close = pill("Đóng", true);
        unit.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                ruler.setPixels(!ruler.isPixels());
                unit.setText(ruler.isPixels() ? "Đơn vị: px" : "Đơn vị: dp");
            }
        });
        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                stopRuler(true);
            }
        });

        LinearLayout bar = Ui.row(this);
        bar.setGravity(Gravity.CENTER);
        bar.addView(unit);
        LinearLayout.LayoutParams gap = Ui.lp(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gap.leftMargin = dp(8);
        bar.addView(close, gap);

        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        bp.bottomMargin = dp(26);
        root.addView(bar, bp);

        WindowManager.LayoutParams wlp = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                TYPE, WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        wlp.gravity = Gravity.TOP | Gravity.START;
        try {
            wm.addView(root, wlp);
            rulerRoot = root;
            rulerView = ruler;
        } catch (Exception e) {
            toast("Không mở được thước đo");
            restoreHandleAfterCapture();
            return;
        }
        toast("Chạm để đặt tâm đo · lưới 10dp / 50dp");
    }

    private void stopRuler(boolean restore) {
        if (rulerRoot == null) return;
        try {
            Ui.cancel(rulerRoot);            wm.removeView(rulerRoot);
        } catch (Exception ignored) {
        }
        rulerRoot = null;
        rulerView = null;
        if (restore) {
            if (hudView != null) hudView.setVisibility(View.VISIBLE);
            restoreHandleAfterCapture();
            if (panel == null) openMenu();
        }
    }

    // ------------------------------------------------------------ black screen

    private void startBlackScreen() {
        if (blackRoot != null) return;
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        root.setClickable(true);
        root.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                stopBlackScreen(true);
                return true;
            }
        });

        final TextView hint = Ui.text(this, "Giữ lâu để thoát", Ui.TEXT_CAPTION, 0x40FFFFFF, false);
        hint.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        hp.bottomMargin = dp(46);
        root.addView(hint, hp);

        WindowManager.LayoutParams wlp = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                TYPE, WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.OPAQUE);
        wlp.gravity = Gravity.TOP | Gravity.START;
        try {
            wm.addView(root, wlp);
            blackRoot = root;
        } catch (Exception e) {
            toast("Không bật được màn hình đen");
            restoreHandleAfterCapture();
            return;
        }
        hint.animate().alpha(0f).setStartDelay(anim(Ui.MOTION_SLOW)).setDuration(anim(Ui.MOTION_SLOW)).start();
    }

    private void stopBlackScreen(boolean restore) {
        if (blackRoot == null) return;
        try {
            Ui.cancel(blackRoot);            wm.removeView(blackRoot);
        } catch (Exception ignored) {
        }
        blackRoot = null;
        if (restore) {
            if (hudView != null) hudView.setVisibility(View.VISIBLE);
            restoreHandleAfterCapture();
            if (panel == null) openMenu();
        }
    }

    /** Height of a framework system bar in pixels, or 0 if unavailable. */
    private int systemBarHeight(String name) {
        int id = getResources().getIdentifier(name, "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : 0;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void toast(String s) {
        Notify.show(this, s);
    }
}
