package com.April.binancecopyalert;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Typeface;
import android.os.Build;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.ReplacementSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.TextView;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.net.Proxy;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

public class MainActivity extends Activity {
    static final int THEME_SYSTEM = 0;
    static final int THEME_LIGHT = 1;
    static final int THEME_DARK = 2;
    static final String PREF_THEME = "theme_mode";

    // 这两套色板在 onCreate 里按「跟随系统 / 浅色 / 深色」选一套，之后全类共用。
    private static int BG = Color.rgb(247, 247, 248);
    private static int CARD = Color.WHITE;
    private static int INK = Color.rgb(20, 20, 22);
    private static int INK2 = Color.rgb(64, 64, 68);
    private static int MUTED = Color.rgb(122, 122, 128);
    private static int FAINT = Color.rgb(160, 160, 166);
    /** 次要说明文字：比 FAINT 更深，保证小字在浅底上仍看得清。 */
    private static int DETAIL = Color.rgb(128, 128, 134);
    private static int HAIR = Color.rgb(232, 232, 235);
    private static int PRIMARY = Color.rgb(255, 105, 0);
    private static int PRIMARY_SOFT = Color.rgb(255, 240, 230);
    private static int GREEN = Color.rgb(0, 160, 90);
    private static int GREEN_BG = Color.rgb(230, 247, 239);
    private static int RED = Color.rgb(255, 59, 48);
    private static int RED_BG = Color.rgb(255, 235, 233);
    private static int SOFT = Color.rgb(240, 240, 242);
    private static int FIELD = Color.rgb(245, 245, 247);
    private static int AMBER = Color.rgb(217, 154, 0);
    private static int AMBER_BG = Color.rgb(255, 248, 232);
    /** 倍率文字：浅色用更深的琥珀色保证小字对比度，深色用亮金。 */
    private static int LEV_FG = Color.rgb(150, 104, 0);
    /** 玻璃卡描边（rim light）、弹窗更实的霜化底、主按钮上的文字色、唯一的冰川发光色。 */
    private static int RIM = 0x1FFFFFFF;
    private static int CARD_STRONG = 0x66FFFFFF;
    private static int ON_PRIMARY = 0xFF0B0C0E;
    private static int GLOW = 0xFF9DC5E3;

    /**
     * 色板由 Miuix 主题层提供，这里只做「Miuix 语义名 -> 本界面旧变量名」的映射，
     * 保证上百处调用点不用逐个改，同时色值只有一个来源。
     */
    private static void applyPalette(boolean dark) {
        Miuix.dark = dark;
        // Miuix 的层次是「页面 surface(#F7F7F7) -> 卡片 surfaceContainer(纯白)」，
        // 浅色下卡片比页面更亮才对；深色下 surface 纯黑、容器 #242424，同样卡片更亮。
        BG = Miuix.surface();
        CARD = Miuix.surfaceContainer();
        INK = Miuix.onSurface();
        INK2 = Miuix.onSecondaryVariant();
        MUTED = Miuix.onSurfaceContainerVariant();
        FAINT = Miuix.disabledOnSurface();
        DETAIL = Miuix.onSurfaceContainerVariant();
        HAIR = Miuix.dividerLine();
        PRIMARY = Miuix.primary();
        PRIMARY_SOFT = dark ? 0x33FFFFFF : 0x26101214;
        GREEN = dark ? 0xFF8FD3A6 : 0xFF2F8A55;
        GREEN_BG = dark ? 0x14FFFFFF : 0x14101214;
        RED = Miuix.error();
        RED_BG = dark ? 0x14FFFFFF : 0x14101214;
        SOFT = dark ? 0x24FFFFFF : 0x14101214;
        FIELD = Miuix.surfaceContainerHigh();
        AMBER = dark ? 0xFFF0A93B : 0xFFC98418;
        AMBER_BG = dark ? 0x1AF0A93B : 0x14C98418;
        LEV_FG = dark ? 0xFFF0A93B : 0xFF8A5A0B;
        RIM = dark ? 0x1FFFFFFF : 0xCCFFFFFF;
        CARD_STRONG = dark ? 0xFC1A1F24 : 0xFCFFFFFF;
        ON_PRIMARY = dark ? 0xFF0B0C0E : 0xFFFFFFFF;
        GLOW = dark ? 0xFF9DC5E3 : 0xFF4F86B0;
    }

    /** 跟随系统时看系统的深色开关，否则看用户自己选的。 */
    private boolean darkNow() {
        int mode = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE).getInt(PREF_THEME, THEME_SYSTEM);
        if (mode == THEME_DARK) return true;
        if (mode == THEME_LIGHT) return false;
        return (getResources().getConfiguration().uiMode
            & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
            == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    private EditText address;
    private TextView mode;
    private TextView status;
    private TextView latencyView;
    private TextView historyTitle;
    private LinearLayout pullBar;
    private ProgressBar pullSpinner;
    private TextView pullLabel;
    private boolean pullRunning;
    private long pullShownAt;
    private LinearLayout history;
    /** 实时价格：品种 -> 报价；界面直接读这里，后台线程更新后只刷新可见卡片。 */
    private final java.util.Map<String, PriceTicker.Quote> livePrices =
        new java.util.concurrent.ConcurrentHashMap<>();
    private volatile long priceFetchAt;
    private volatile long priceFetchMono;
    /** 连续失败次数：用于价格请求退避，成功立刻清零（后台线程写、引擎线程读）。 */
    private volatile int priceFailures;
    /** 每个品种最近一次拿到价的时刻：用于 LRU 轮换，保证屏幕上「最久没动」的币先刷。 */
    private final java.util.Map<String, Long> priceLastAt = new java.util.concurrent.ConcurrentHashMap<>();
    /** 界面第一次看到该品种报价的本地时刻：拿到新价时记录，用来显示「更新于 Ns前」而不受手机时钟差影响。 */
    private final java.util.Map<String, Long> priceSeenAt = new java.util.concurrent.ConcurrentHashMap<>();
    /** 最近一次实时价请求的往返耗时（发起 → 收到并解析），后台线程写、主线程读。 */
    private volatile long priceLatencyMs = -1L;
    /** 最近一次拿到新价格的时刻（毫秒）：用来判断价格是不是真的在动。 */
    private volatile long priceUpdatedAt;
    /** 拍序号：新一拍开始时 +1，旧一拍迟到的回调据此丢弃（防止旧价覆盖新价）。 */
    private final java.util.concurrent.atomic.AtomicLong beatSeq = new java.util.concurrent.atomic.AtomicLong();
    private volatile long priceChangeAt;
    private volatile long priceCheckedAt;
    private String priceSummaryNote = "";
    /** 最近一次用于汇总卡的行集：价格变化时只重算这一列，不重建整个列表。 */
    private List<TradeHistorySupport.Trade> lastSummaryRows = new java.util.ArrayList<>();
    private String lastLiveSignature = "";
    /** 持仓卡里的价格与浮动盈亏文本，重建列表时顺带刷新。 */
    private final java.util.Map<String, TextView> priceViews = new java.util.HashMap<>();
    /** 「Nms前」小字：直观看到价格确实每秒在刷新。 */
    private final java.util.Map<String, TextView> priceAgeViews = new java.util.HashMap<>();
    /** 正在屏幕上显示价格小字（现价 + Nms前）的品种：整拍优先刷它们，保证看得到的价格都在动。
     *  用并发集合：主线程每 250ms clear/add，引擎线程每秒遍历一次，普通集合会抛 ConcurrentModificationException。 */
    private final java.util.Set<String> onScreenPrices =
        java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<String, Boolean>());
    /** 当前屏幕上未平仓的轮次与它们的「浮盈」文本，每秒按新报价重绑。
     *  同上：主线程重建列表时 clear/put，引擎线程遍历 keySet 取 focus。 */
    private final java.util.Map<String, RoundBook.Round> liveRounds = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<String, TextView> floatingViews = new java.util.HashMap<>();

    /** 现价后面的距今毫秒数：颜色按往返耗时（绿 ≤500 / 黄 ≤800 / 红）。 */
    private TextView addPriceAge(LinearLayout row) {
        TextView age = text("", 9.5f, FAINT);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = dp(6);
        row.addView(age, lp);
        return age;
    }

    /** 报价在本机到手的时刻：quote.at 是后台线程收到响应时记的；priceSeenAt 是写进 livePrices 的时刻，
     *  取二者较晚者（若被主线程卡住延迟显示，age 从「手上已有这个价」开始算，而不是从「界面画出来」算，
     *  否则主线程卡 0.4s 会让全部 8 张卡的「Nms前」看起来集体变老）。 */
    private long seenAt(PriceTicker.Quote q) {
        Long seen = priceSeenAt.get(q.symbol);
        long at = q.at;
        if (seen != null && seen > at) return seen;
        return at;
    }

    private void applyPriceAges() {
        long t0 = System.nanoTime();
        long now = System.currentTimeMillis();
        // 打印主线程自上次 age 以来被卡住的最长时间（诊断：文字刷新与主线程卡顿的关系）
        long worstAge = 0L;
        // 每 250ms 重建一次可见集合：主线程上遍历，和 UI 操作同线程，没有并发问题；
        // 不在屏幕上的卡（被滑出、已 detach、文字为空）不会被当作「可见」去占刷新名额。
        onScreenPrices.clear();
        int shownCount = 0;
        String worstSym = "";
        for (java.util.Map.Entry<String, TextView> e : priceAgeViews.entrySet()) {
            TextView v = e.getValue();
            if (v == null) continue;
            // 可见性 = 真的在屏幕上（挂在窗口上且可见）：不在屏幕上的不占刷新名额。
            boolean shown = v.isAttachedToWindow() && v.getVisibility() == View.VISIBLE && v.getWidth() > 0;
            if (shown) onScreenPrices.add(e.getKey());
            if (shown) {
                PriceTicker.Quote qq = livePrices.get(e.getKey());
                if (qq != null && qq.ok) {
                    long a = Math.max(0L, now - seenAt(qq));
                    shownCount++;
                    if (a > worstAge) { worstAge = a; worstSym = e.getKey(); }
                }
            }
            PriceTicker.Quote q = livePrices.get(e.getKey());
            if (q == null || !q.ok) { if (v.getText().length() > 0) v.setText(""); continue; }
            long age = Math.max(0L, now - seenAt(q));
            String t = age < 1000 ? age + "ms" : (age / 1000) + "s";
            if (!t.equals(v.getText().toString())) v.setText(t);
            long lat = priceLatencyMs;
            int color = age > 3000 ? RED : lat < 0 ? FAINT : lat <= 500 ? GREEN : lat <= 800 ? AMBER : RED;
            if (v.getCurrentTextColor() != color) v.setTextColor(color);
        }
        // 可见卡里最老的那张：真机自检用（logcat -s CopyPrice | grep age）。每 5 秒最多打一条。
        if (shownCount > 0 && now - lastAgeLogAt >= 5_000L) {
            lastAgeLogAt = now;
            android.util.Log.i("CopyPrice", "age worst=" + worstSym + " " + worstAge + "ms shown=" + shownCount);
        }
    }
    private long lastAgeLogAt;
    private FrameLayout overlayRoot;
    private AlertDialog alertPopup;

    // ---- 底部悬浮导航：监控（原主界面）/ 跟单（原「自动跟单账户」弹窗搬到这里）----
    private static final int TAB_MONITOR = 0;
    private static final int TAB_FOLLOW = 1;
    /** 悬浮导航自动隐藏：静止这么久没有操作就沉下去，从底部上滑再叫出来。 */
    private static final long NAV_AUTO_HIDE_MS = 2800L;
    private int activeTab = TAB_MONITOR;
    private FrameLayout pageRoot;
    private FrameLayout monitorShell;
    private LinearLayout navBar;
    private TextView navMonitor;
    private TextView navFollow;
    private boolean navVisible;
    private float navRevealStartX;
    private float navRevealStartY;
    private boolean navRevealTracking;
    private boolean navRevealConsume;
    private ValueAnimator tabAnimator;
    private final Runnable navHideRunnable = new Runnable() {
        @Override public void run() {
            hideFloatNav(true);
        }
    };
    private ScrollView followScroll;
    private boolean followPageBuilt;
    private int followInsetTop;
    private int followInsetBottom;
    private TextView followAccountStatus;
    private final TextView[] followEnvChips = new TextView[2];
    private static final int[] FOLLOW_ENVS = { ApiEnvironment.REAL, ApiEnvironment.DEMO };
    private int followSelectedEnv = ApiEnvironment.DEMO;
    private final Runnable[] followEnvSwitchers = new Runnable[3];
    private final Runnable[] followEnvOpeners = new Runnable[3];
    private TextView followEnvConn;
    private TextView followResult;
    private LinearLayout followStateCard;
    private TextView followStateName;
    private TextView followStateDetail;
    private LinearLayout followTargetChipsBox;
    private String lastFollowChipSignature = "";
    /** 点系统通知进入 App 后待弹出的提醒内容；等登录门/首次引导让开后再弹。 */
    private String pendingAlertKind;
    private String pendingAlertTitle;
    private String pendingAlertBody;
    private LinearLayout summaryBoard;
    /** 当前跟单员的自动跟单状态：已下单 / 等待下一批 / 待填 Key 预览。 */
    private TextView followBar;
    /** 状态栏/导航栏占用：预览页要和真实页面用同一套上下内边距，比例才对得上。 */
    private int insetTop;
    private int insetBottom;
    private LinearLayout inputCardView;
    private TextView headerAddView;
    private LinearLayout chipsRow;
    /** 监控页的跟单员 chips 横向容器：均匀分布时要拿它的宽度。 */
    private HorizontalScrollView monitorChipScroll;
    private TextView refresh;
    private BroadcastReceiver updates;
    private int displayLimit = 50;
    private String lastListSignature = "";
    private String lastChipsSignature = "";
    private AlertDialog setupDialog;
    private LinearLayout setupRows;
    private android.hardware.display.DisplayManager.DisplayListener displayListener;
    private final java.util.ArrayList<AlertDialog> liveDialogs = new java.util.ArrayList<>();
    /** 提醒弹窗的自动关闭倒计时；手动关闭、切后台或新提醒顶替时取消。 */
    private final java.util.HashMap<AlertDialog, Runnable> autoDismissRunnables = new java.util.HashMap<>();
    private boolean loginGateShowing;
    private boolean loginGateSkipped;
    private AlertDialog loginGateDialogRef;
    private AlertDialog cloudBackupDialogRef;
    /** 云同步弹窗「返回」要回到哪一层（设置）；为空时按系统默认关掉。 */
    private Runnable cloudBackParent;
    private EditText loginGateAccountRef;
    private EditText loginGatePasswordRef;
    private TextView loginGateLoginBtnRef;
    private static final int REQ_CLOUD_AUTO = 4203;
    private final Handler handler = new Handler(Looper.getMainLooper());
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 先定色板再建界面：深色、浅色、跟随系统都在这里决定。
        applyPalette(darkNow());
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        CopyWatchService.createChannels(this); // Create before Android 13's system-controlled legacy permission prompt.
        buildUi();
        SharedPreferences prefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
        address.setText(savedInstanceState == null ? CopyWatchService.savedInput(prefs)
            : savedInstanceState.getString("input", CopyWatchService.savedInput(prefs)));
        if (savedInstanceState != null) displayLimit = savedInstanceState.getInt("display_limit", 50);
        if (savedInstanceState == null && !prefs.getBoolean("setup_done", false)) {
            address.post(() -> showSetupGuide());
        } else {
            address.post(() -> maybeShowLoginGate());
        }
        handleTestAlertIntent(getIntent());
        consumeAlertIntent(getIntent());
        consumeDelistIntent(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleTestAlertIntent(intent);
        consumeAlertIntent(intent);
        consumeDelistIntent(intent);
    }

    /** 点「下架公告」专属通知进来时，直接打开下架公告博弈面板（公告记录就在里面）。 */
    private void consumeDelistIntent(Intent intent) {
        if (intent == null || !DelistWatch.ACTION_OPEN_DELIST.equals(intent.getAction())) return;
        intent.setAction(null);
        handler.postDelayed(() -> {
            if (isFinishing()) return;
            if (setupDialog != null && setupDialog.isShowing()) return;
            showDelistDialog(null);
        }, 420L);
    }

    private void handleTestAlertIntent(Intent intent) {
        if (intent == null || !intent.getBooleanExtra("eta_test_alert", false)) return;
        boolean close = intent.getBooleanExtra("eta_test_close", false);
        intent.removeExtra("eta_test_alert");
        intent.removeExtra("eta_test_close");
        scheduleTestAlert(close);
    }

    /**
     * 调试入口：延迟 8 秒按真实渠道发一条成交通知，用于验证是否弹出顶部横幅。
     * 启动后请立刻回到桌面（应用在前台时系统不会弹横幅）。
     */
    private void scheduleTestAlert(final boolean close) {
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                try {
                    NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                    if (manager == null) return;
                    String kind = close ? "close" : "open";
                    String title = "测试跟单员 · " + (close ? "平仓/减仓" : "开仓/加仓") + "提醒（1 笔）";
                    String body = "BTCUSDT 多 · 0.5 · 均价 90,000";
                    Notification.Builder builder = new Notification.Builder(MainActivity.this);
                    if (Build.VERSION.SDK_INT >= 26) {
                        try {
                            Notification.Builder.class.getMethod("setChannelId", String.class)
                                .invoke(builder, close ? "copy_trade_close_v5" : "copy_trade_open_v5");
                        } catch (Exception ignored) {
                        }
                    }
                    Intent open = new Intent(MainActivity.this, MainActivity.class)
                        .setAction(CopyWatchService.ACTION_OPEN_ALERT)
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        .putExtra(CopyWatchService.ALERT_KIND, kind)
                        .putExtra(CopyWatchService.ALERT_TITLE, title)
                        .putExtra(CopyWatchService.ALERT_BODY, body);
                    int pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT | 0x04000000;
                    builder.setSmallIcon(R.drawable.ic_notify)
                        .setContentTitle(title)
                        .setContentText(body)
                        .setStyle(new Notification.BigTextStyle().bigText(body))
                        .setSubText("调试通知 · 点击后进 App 弹窗")
                        .setGroup(close ? "trade_close" : "trade_open")
                        .setContentIntent(PendingIntent.getActivity(MainActivity.this, close ? 7113 : 7112, open, pendingFlags))
                        .setAutoCancel(true)
                        .setPriority(Notification.PRIORITY_HIGH);
                    manager.notify(close ? 7113 : 7112, builder.build());
                } catch (Throwable ignored) {
                }
            }
        }, 8000);
    }

    /** 跟随当前屏幕刷新率：90/120/144/165Hz 屏幕自动按对应帧率出帧。 */
    private void applyPreferredFrameRate() {
        applyFrameRate(getWindow());
    }

    /**
     * 把窗口期望帧率对齐到当前面板刷新率。先走 Window.setFrameRate（hint，系统可在
     * 90/120Hz 之间自适应时仍按面板值出帧）；反射失败再退回 LayoutParams.preferredRefreshRate，
     * 保证老系统/定制 ROM 上不会悄悄停在 60Hz。
     */
    private void applyFrameRate(Window window) {
        if (window == null || Build.VERSION.SDK_INT < 30) return;
        try {
            android.view.Display display = getDisplay();
            if (display == null) return;
            float rate = display.getRefreshRate();
            if (rate <= 0f) return;
            try {
                java.lang.reflect.Method method = Window.class.getMethod(
                    "setFrameRate", float.class, int.class);
                method.invoke(window, rate, 0); // FRAME_RATE_COMPATIBILITY_DEFAULT
                return;
            } catch (Throwable ignored) {
            }
            try {
                java.lang.reflect.Method method = Window.class.getMethod("setFrameRate", float.class);
                method.invoke(window, rate);
                return;
            } catch (Throwable ignored) {
            }
            try {
                WindowManager.LayoutParams lp = window.getAttributes();
                lp.preferredRefreshRate = rate;
                window.setAttributes(lp);
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }
    }

    /** 系统刷新率变了（省电切 60、外接屏切 120 等）要立刻跟上。 */
    private void watchFrameRate() {
        if (displayListener != null) return;
        try {
            android.hardware.display.DisplayManager manager =
                (android.hardware.display.DisplayManager) getSystemService(DISPLAY_SERVICE);
            if (manager == null) return;
            displayListener = new android.hardware.display.DisplayManager.DisplayListener() {
                @Override public void onDisplayAdded(int displayId) {}
                @Override public void onDisplayRemoved(int displayId) {}
                @Override public void onDisplayChanged(int displayId) {
                    applyPreferredFrameRate();
                    for (int i = 0; i < liveDialogs.size(); i++) {
                        AlertDialog open = liveDialogs.get(i);
                        if (open != null && open.isShowing()) applyFrameRate(open.getWindow());
                    }
                }
            };
            manager.registerDisplayListener(displayListener, null);
        } catch (Throwable ignored) {
            displayListener = null;
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (setupDialog != null && setupDialog.isShowing()) renderSetupRows();
        if (pendingAlertTitle != null) handler.postDelayed(this::maybeShowPendingAlert, 150L);
        handler.removeCallbacks(priceTick);
        handler.postDelayed(priceTick, 250L);
        priceEngineRunning = true;
        startPriceEngine();
        // 冷启动先用上次保存的报价铺底，界面不空白，下一秒新价回来就覆盖。
        if (livePrices.isEmpty()) {
            livePrices.putAll(PriceTicker.cached(this));
            lastLiveSignature = "";
            applyPriceTexts();
        }
    }

    @Override protected void onStart() {
        super.onStart();
        registerUpdates();
        loadSavedState();
        // 云同步：已登录就起常驻同步线程（本地每秒检查，远端约 4 秒探测一次）。
        CloudSync.startAutoSync(this);
        // 下架公告轮询：即使开关关着也隔 90 秒拉一次只做展示，打开面板就能看到最新公告。
        DelistWatch.startLoop(this);
        SharedPreferences prefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
        if (prefs.getBoolean("active", false)) {
            sendServiceCommand(CopyWatchService.ACTION_START, CopyWatchService.savedInput(prefs));
        }

    }

    @Override protected void onStop() {
        // 引擎不随 onStop 停：Eta 浮窗盖过来时 App 会 onStop，但用户仍然要看每秒的价格。
        // 只有 onDestroy（Activity 真正销毁）才停引擎；切走时 tick 仍然更新报价，价格变化照样写进 View。
        if (alertPopup != null) {
            cancelAutoDismiss(alertPopup);
            if (alertPopup.isShowing()) alertPopup.dismiss();
        }
        alertPopup = null;
        if (updates != null) { unregisterReceiver(updates); updates = null; }
        CloudSync.autoSync(this);
        super.onStop();
    }

    @Override protected void onDestroy() {
        priceEngineRunning = false;
        handler.removeCallbacks(priceTick);
        for (AlertDialog pendingAuto : new java.util.ArrayList<>(autoDismissRunnables.keySet())) {
            cancelAutoDismiss(pendingAuto);
        }
        if (displayListener != null) {
            try {
                android.hardware.display.DisplayManager manager =
                    (android.hardware.display.DisplayManager) getSystemService(DISPLAY_SERVICE);
                if (manager != null) manager.unregisterDisplayListener(displayListener);
            } catch (Throwable ignored) {
            }
            displayListener = null;
        }
        if (coinIcons != null) { coinIcons.close(); coinIcons = null; }
        super.onDestroy();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putString("input", address.getText().toString());
        out.putInt("display_limit", displayLimit);
        super.onSaveInstanceState(out);
    }

    private int dp(float value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }

    private LinearLayout.LayoutParams params(int width, int height) {
        return new LinearLayout.LayoutParams(width < 0 ? width : dp(width), height < 0 ? height : dp(height));
    }

    private TextView text(String value, float size, int color) {
        TextView view = new TextView(this);
        view.setText(value); view.setTextSize(size); view.setTextColor(color);
        view.setLineSpacing(dp(3), 1.0f);
        return view;
    }

    /** 统一按钮：纯 TextView + 纯色圆角背景。不用系统 Button，避免主题自带 inset/描边被看成多余白边。 */
    private TextView button(String label) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextSize(14);
        view.setTextColor(INK2);
        view.setGravity(Gravity.CENTER);
        view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setClickable(true);
        view.setFocusable(true);
        view.setBackground(fill(SOFT, 16));
        view.setMinimumHeight(dp(44));
        view.setPadding(dp(12), dp(8), dp(12), dp(8));
        pressFade(view);
        return view;
    }

    /** 按下时轻轻压暗并缩小一点，松开回弹；不用水波纹，白底上不留灰影。 */
    private void pressFade(final View view) {
        view.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        v.animate().cancel();
                        v.animate().alpha(0.72f).scaleX(0.97f).scaleY(0.97f)
                            .setDuration(90).setInterpolator(new DecelerateInterpolator()).start();
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        v.animate().cancel();
                        v.animate().alpha(1f).scaleX(1f).scaleY(1f)
                            .setDuration(170).setInterpolator(new OvershootInterpolator(1.4f)).start();
                        break;
                    default:
                        break;
                }
                return false;
            }
        });
    }

    /** 统一样式的无标题面板对话框；圆角底与淡入由 openFade 统一处理。 */
    /** 下拉框在深色卡片里默认是黑字，选中项统一染色成当前主题文字色。 */
    private ArrayAdapter<String> pickerAdapter(String[] labels) {
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this,
            android.R.layout.simple_spinner_item, labels) {
            @Override public View getView(int position, View convertView, android.view.ViewGroup parent) {
                View view = super.getView(position, convertView, parent);
                if (view instanceof TextView) {
                    ((TextView) view).setTextColor(INK);
                    ((TextView) view).setTextSize(14);
                }
                return view;
            }
        };
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        return adapter;
    }

    /** 登录失败时给出明确说明；401/403 时告诉用户这里需要坚果云的「应用密码」而不是登录密码。 */
    private void showLoginFailure(String message) {
        boolean rate = message != null && message.contains("流量额度");
        if (rate) {
            showTextDialog(new AlertDialog.Builder(this)
                .setTitle("坚果云上传额度不足")
                .setMessage(message + "\n\n账号和应用密码是对的，不用重新登录。备份都在本机，额度恢复后会自动上传。")
                .setNegativeButton("关闭", null));
            return;
        }
        boolean auth = message != null && (message.contains("401") || message.contains("403"));
        if (!auth) {
            showTextDialog(new AlertDialog.Builder(this)
                .setTitle("登录失败")
                .setMessage(message == null ? "未知错误" : message)
                .setNegativeButton("关闭", null));
            return;
        }
        showTextDialog(new AlertDialog.Builder(this)
            .setTitle("登录失败：账号或应用密码不对")
            .setMessage("坚果云的「登录密码」不能用来做云同步，这里要填的是「应用密码」。\n\n不用手动去找应用密码：点下方按钮在 App 内登录坚果云，然后点「我已登录 · 一键完成」，会自动生成应用密码并登录云同步。")
            .setNegativeButton("关闭", null)
            .setPositiveButton("在 App 内登录坚果云", (d, w) -> showRegisterGuide()));
    }

    private AlertDialog dialog(LinearLayout panel) {
        return new AlertDialog.Builder(this).setView(panel).create();
    }

    /** Center settings copy and actions without changing EditText/CheckBox affordances. */
    private void centerSettingsText(View view) {
        if (view instanceof EditText || view instanceof CheckBox) return;
        if (view instanceof TextView) ((TextView) view).setGravity(Gravity.CENTER);
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) centerSettingsText(group.getChildAt(i));
        }
    }

    private View settingsDivider() {
        View line = new View(this);
        line.setBackgroundColor(HAIR);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1) / 2));
        lp.topMargin = dp(8);
        line.setMinimumHeight(Math.max(1, dp(1) / 2));
        line.setLayoutParams(lp);
        return line;
    }

    /**
     * 二级弹窗按返回键回到「上一层」，而不是把整条弹窗链一起关掉：
     * 拦下 KEYCODE_BACK（按下/抬起都吃掉），关掉自己后再打开父面板。父面板传 null 时保持系统默认。
     */
    private void backToParent(final AlertDialog dialog, final Runnable parent) {
        if (dialog == null || parent == null) return;
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (keyCode != android.view.KeyEvent.KEYCODE_BACK) return false;
            if (event.getAction() == android.view.KeyEvent.ACTION_UP) {
                try { d.dismiss(); } catch (Exception ignored) { }
                handler.post(parent);
            }
            return true;
        });
    }

    /** 对话框统一淡入淡出（含遮罩），不再硬切。 */
    private void openFade(AlertDialog dialog) {
        dialog.show();
        Window window = dialog.getWindow();
        if (window == null) return;
        window.setWindowAnimations(R.style.DialogFade);
        // 圆角卡片底：既挡掉深色下系统对话框的白框，又和一级界面的卡片圆角一致。
        window.setBackgroundDrawable(dialogBg());
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                window.getAttributes().getClass().getField("blurBehindRadius").setInt(window.getAttributes(), dp(24));
                // API 31+ also exposes the window background blur; reflection keeps the old build tools compatible.
                Window.class.getMethod("setBackgroundBlurRadius", int.class).invoke(window, dp(24));
                window.setDimAmount(0.38f);
            } catch (Throwable ignored) {
            }
        }
        tintDialogContent(dialog);
        if (!liveDialogs.contains(dialog)) liveDialogs.add(dialog);
        dialog.setOnDismissListener(d -> liveDialogs.remove(d));
    }

    /** 系统 AlertDialog 的标题/正文/按钮使用 Manifest 里浅色主题的默认字色（黑色）。
     *  深色主题下 openFade 会把弹窗底换成 CARD 深色，黑字压深底就看不见了。
     *  这里统一把系统自带的标题、正文、按钮刷成当前色板；自定义面板里的控件没有这些 id，不受影响。 */
    private void tintDialogContent(AlertDialog dialog) {
        if (dialog == null) return;
        Window window = dialog.getWindow();
        if (window == null) return;
        int alertTitle = getResources().getIdentifier("alertTitle", "id", "android");
        tintDialogView(window.getDecorView(), alertTitle);
    }

    private void tintDialogView(View view, int alertTitle) {
        if (view == null) return;
        int id = view.getId();
        if (view instanceof TextView) {
            if (id == android.R.id.message || id == alertTitle || id == android.R.id.title) {
                ((TextView) view).setTextColor(INK);
                ((TextView) view).setGravity(Gravity.CENTER_HORIZONTAL);
            } else if (id == android.R.id.button1 || id == android.R.id.button2 || id == android.R.id.button3) {
                ((TextView) view).setTextColor(PRIMARY);
                ((TextView) view).setGravity(Gravity.CENTER);
            }
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) tintDialogView(group.getChildAt(i), alertTitle);
        }
    }

    /** 统一弹系统文字对话框：openFade 负责深/浅底与淡入，tintDialogContent 负责文字颜色。 */
    private AlertDialog showTextDialog(AlertDialog.Builder builder) {
        AlertDialog dialog = builder.create();
        openFade(dialog);
        return dialog;
    }

    /** 提醒弹窗：倒计时写在「知道了」后面的括号里，归零自动关闭，也可手动点「知道了」。 */
    private void attachAlertAutoDismiss(final AlertDialog dialog, final int seconds) {
        if (dialog == null) return;
        final TextView positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (positive == null) return;
        final String label = positive.getText() == null ? "知道了" : positive.getText().toString();
        final int[] remaining = { Math.max(1, seconds) };
        final Runnable tick = new Runnable() {
            @Override public void run() {
                if (!dialog.isShowing() || isFinishing()) {
                    autoDismissRunnables.remove(dialog);
                    return;
                }
                int left = remaining[0];
                if (left <= 0) {
                    autoDismissRunnables.remove(dialog);
                    try { dialog.dismiss(); } catch (Exception ignored) {}
                    return;
                }
                positive.setText(label + "（" + left + "秒后关闭）");
                remaining[0] = left - 1;
                handler.postDelayed(this, 1000L);
            }
        };
        Runnable old = autoDismissRunnables.put(dialog, tick);
        if (old != null) handler.removeCallbacks(old);
        dialog.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override public void onDismiss(android.content.DialogInterface d) {
                cancelAutoDismiss(dialog);
                liveDialogs.remove(dialog);
            }
        });
        tick.run();
    }

    private void cancelAutoDismiss(AlertDialog dialog) {
        if (dialog == null) return;
        Runnable pending = autoDismissRunnables.remove(dialog);
        if (pending != null) handler.removeCallbacks(pending);
    }

    /** 设置页显示当前面板刷新率，换到 120/144/165Hz 手机时能一眼确认 App 跟的是哪一档。 */
    private String refreshRateLabel() {
        try {
            android.view.Display display = getDisplay();
            if (display != null) {
                float rate = display.getRefreshRate();
                if (rate > 0f) return Math.round(rate) + " Hz · 界面按此帧率渲染";
            }
        } catch (Throwable ignored) {
        }
        return "读取不到";
    }

    /** 主/次要动作按钮。 */
    private TextView action(String label, int bg, int fg) {
        TextView view = button(label);
        view.setBackground(fill(bg, 999));
        view.setTextColor(fg);
        return view;
    }

    /**
     * Miuix 超椭圆填充。参数保留成一整个 fill(color, radius) 的形式，
     * 但底层交给 Miuix.squircle 画连续曲率轮廓，而不是普通圆角矩形。
     * radius 传 999 表示胶囊（会被限制到短边一半）。
     */
    private Drawable fill(int color, float radius) {
        return Miuix.squircle(color, radius, this);
    }

    /** Slack Water 卡片：18dp 超椭圆 + 0.5dp 细描边，白卡从暖纸底上「浮」起来但不加投影。 */
    private Drawable cardBg() {
        return Miuix.glass(this, CARD, 24, RIM);
    }

    /** 汇总主卡：Obsidian Mist 的 panel-hero，圆角更大一号。 */
    private Drawable heroCardBg() {
        return Miuix.glass(this, CARD, 28, RIM);
    }

    /** 弹窗：霜化更强的玻璃（panel-strong），配合窗口级 blurBehind；液态玻璃高光。 */
    private Drawable dialogBg() {
        return Miuix.liquidGlass(this, CARD_STRONG, 24, RIM);
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        // 与预览页保持一致：滚动条会改变内容可用宽度（个别 ROM 是 insideInset），
        // 两页宽度差 2~3px 时翻页落定会整页横向跳一下。
        scroll.setVerticalScrollBarEnabled(false);
        // 关键：整页底色由容器负责，内容只留布局边距。
        // 关掉 clipToPadding 后内容可以滚到 padding 区，滚动中途底部不会漏出未绘制的空区。
        scroll.setClipToPadding(false);
        scroll.setBackgroundColor(Color.TRANSPARENT);
        // 内容根容器也铺一层同色底：root 高度不足一屏（内容少）时，下方同样是页面色而不是黑。
        final LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.TRANSPARENT);
        // 悬浮导航平时自动隐藏，所以内容底部只留一小段呼吸距离，不再为常驻胶囊让位。
        root.setPadding(dp(20), dp(20), dp(20), dp(28));
        scroll.addView(root);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("跟单提醒", 22, INK);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        // 右侧：状态药丸 + 延迟，只在「监控中」旁边显示；设置入口已挪到跟单页，监控页不再放。
        LinearLayout headerRight = new LinearLayout(this);
        headerRight.setOrientation(LinearLayout.HORIZONTAL);
        headerRight.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);

        mode = text("● 未开启", 11, Miuix.onSecondaryVariant());
        mode.setGravity(Gravity.CENTER);
        mode.setPadding(dp(12), dp(6), dp(12), dp(6));
        mode.setMinHeight(dp(30));
        mode.setMinWidth(dp(64));
        mode.setBackground(fill(SOFT, 999));
        mode.setClickable(true);
        mode.setOnClickListener(v -> toggleMonitoring());
        headerRight.addView(mode, new LinearLayout.LayoutParams(-2, -2));

        latencyView = text("", 10, FAINT);
        latencyView.setSingleLine(true);
        latencyView.setGravity(Gravity.CENTER);
        latencyView.setPadding(dp(4), 0, dp(4), 0);
        latencyView.setVisibility(View.INVISIBLE);
        latencyView.setOnClickListener(v -> showNetworkDialog());
        LinearLayout.LayoutParams latencyParams = new LinearLayout.LayoutParams(-2, -2);
        latencyParams.leftMargin = dp(4);
        headerRight.addView(latencyView, latencyParams);
        header.addView(headerRight, new LinearLayout.LayoutParams(-2, -2));
        root.addView(header, params(-1, -2));

        LinearLayout.LayoutParams space = params(-1, -2);
        HorizontalScrollView chipScroll = new HorizontalScrollView(this);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setClipToPadding(false);
        chipScroll.setFillViewport(true);
        chipsRow = new LinearLayout(this);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        chipsRow.setGravity(Gravity.CENTER_VERTICAL);
        chipScroll.addView(chipsRow, new FrameLayout.LayoutParams(-1, -2));
        monitorChipScroll = chipScroll;
        space = params(-1, -2); space.topMargin = dp(9);
        root.addView(chipScroll, space);

        // 下拉刷新的动画指示器：转圈 + 文字，放在 chips 下面，不会被系统气泡挡住。
        pullBar = new LinearLayout(this);
        pullBar.setOrientation(LinearLayout.HORIZONTAL);
        pullBar.setGravity(Gravity.CENTER);
        pullBar.setVisibility(View.GONE);
        pullBar.setPadding(0, dp(6), 0, dp(6));
        LinearLayout.LayoutParams pullParams = new LinearLayout.LayoutParams(-1, -2);
        root.addView(pullBar, pullParams);

        pullSpinner = new ProgressBar(this, null, android.R.attr.progressBarStyleSmall);
        LinearLayout.LayoutParams spinnerParams = new LinearLayout.LayoutParams(dp(20), dp(20));
        spinnerParams.rightMargin = dp(9);
        pullBar.addView(pullSpinner, spinnerParams);
        pullLabel = text("正在刷新…", 12, MUTED);
        pullBar.addView(pullLabel, new LinearLayout.LayoutParams(-2, -2));

        LinearLayout inputCard = new LinearLayout(this);
        inputCard.setOrientation(LinearLayout.VERTICAL);
        inputCard.setBackground(cardBg());
        inputCard.setPadding(dp(14), dp(14), dp(14), dp(14));
        inputCard.setVisibility(View.GONE);
        inputCardView = inputCard;
        space = params(-1, -2); space.topMargin = dp(10);
        root.addView(inputCard, space);

        address = new EditText(this);
        address.setSingleLine(true);
        address.setTextSize(14);
        address.setHint("粘贴跟单链接或编号");
        address.setHintTextColor(FAINT);
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setTextColor(INK);
        address.setGravity(Gravity.CENTER_VERTICAL);
        address.setBackground(fill(FIELD, 14));
        address.setPadding(dp(14), 0, dp(14), 0);
        inputCard.addView(address, params(-1, 50));

        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        space = params(-1, -2); space.topMargin = dp(10);
        inputCard.addView(actions, space);
        TextView start = action("添加并监控", PRIMARY, ON_PRIMARY);
        actions.addView(start, new LinearLayout.LayoutParams(0, dp(44), 1));
        TextView stop = action("停止监控", SOFT, INK2);
        LinearLayout.LayoutParams stopParams = new LinearLayout.LayoutParams(0, dp(44), 1);
        stopParams.leftMargin = dp(10);
        actions.addView(stop, stopParams);
        start.setOnClickListener(v -> addCurrentTarget(getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE)));
        stop.setOnClickListener(v -> {
            SharedPreferences stopPrefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
            stopPrefs.edit().putBoolean("active", false).putBoolean("checking", false)
                .putString("status", "监控已停止").apply();
            sendServiceCommand(CopyWatchService.ACTION_STOP, null);
            loadSavedState();
        });

        summaryBoard = new LinearLayout(this);
        summaryBoard.setOrientation(LinearLayout.VERTICAL);
        summaryBoard.setBackground(heroCardBg());
        summaryBoard.setPadding(dp(16), dp(16), dp(16), dp(16));
        space = params(-1, -2); space.topMargin = dp(14);
        root.addView(summaryBoard, space);

        // 监控页只做监控：自动跟单状态条（「模拟交易 · 固定 3000U …」）已隐藏，跟单状态只在「跟单」页展示。

        status = text("", 11, MUTED);
        status.setVisibility(View.GONE);
        space = params(-1, -2); space.topMargin = dp(8);
        root.addView(status, space);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        space = params(-1, -2); space.topMargin = dp(18);
        root.addView(titleRow, space);
        historyTitle = text("仓位", 17, INK);
        historyTitle.setTypeface(Typeface.DEFAULT_BOLD);
        titleRow.addView(historyTitle, new LinearLayout.LayoutParams(0, -2, 1));

        history = new LinearLayout(this);
        history.setOrientation(LinearLayout.VERTICAL);
        space = params(-1, -2); space.topMargin = dp(10);
        root.addView(history, space);

        monitorShell = new FrameLayout(this);
        monitorShell.setBackground(Miuix.haze(this));
        swipePrev = buildSwipePane();
        swipeNext = buildSwipePane();
        monitorShell.addView(swipePrev, new FrameLayout.LayoutParams(-1, -1));
        monitorShell.addView(swipeNext, new FrameLayout.LayoutParams(-1, -1));
        monitorShell.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        contentScroll = scroll;
        overlayRoot = monitorShell;

        // 「跟单」页：独立整屏滚动，第一次切过去时才建内容（buildFollowPage）。
        followScroll = new ScrollView(this);
        followScroll.setFillViewport(true);
        followScroll.setVerticalScrollBarEnabled(false);
        followScroll.setClipToPadding(false);
        followScroll.setBackground(Miuix.haze(this));
        followScroll.setVisibility(View.GONE);

        // 根容器：监控页 + 跟单页 + 底部悬浮胶囊导航，三块叠在一起，胶囊永远浮在内容上。
        pageRoot = new FrameLayout(this);
        pageRoot.setBackground(Miuix.haze(this));
        pageRoot.addView(monitorShell, new FrameLayout.LayoutParams(-1, -1));
        pageRoot.addView(followScroll, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout.LayoutParams navParams = new FrameLayout.LayoutParams(-2, -2,
            Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        navParams.bottomMargin = dp(12);
        pageRoot.addView(buildFloatNav(), navParams);
        // 顶部区域（状态栏下方第一屏的空白处）点一下也能叫出导航；平时静止自动藏起来，从底部上滑同样能叫出。
        pageRoot.setClipChildren(false);
        pageRoot.setClipToPadding(false);

        setContentView(pageRoot);
        pageRoot.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> restNavOffset());
        navVisible = true;
        navBar.setVisibility(View.VISIBLE);
        navBar.setAlpha(1f);
        scheduleNavHide(true);
        // 整页下拉刷新：滚到顶部再往下拉一段就重新拉取。
        final float[] pullFrom = new float[] { 0f };
        final boolean[] pulling = new boolean[] { false };
        scroll.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pullFrom[0] = event.getY();
                    pulling[0] = false;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (!pulling[0] && scroll.getScrollY() <= 0 && event.getY() - pullFrom[0] > dp(90)) {
                        pulling[0] = true;
                        pullRefresh();
                    }
                    break;
                default:
                    break;
            }
            return false;
        });
        scroll.setBackgroundColor(Color.TRANSPARENT);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(BG);
        boolean dark = Color.luminance(BG) < 0.4f;
        // 同时让开状态栏和导航栏：内容延伸到两块系统栏下面，再由 inset 把文字顶回来，
        // 这样滚动时整屏都是页面色，不会在底部露出一条没画过的黑边。
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            | (dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR));
        getWindow().getDecorView().setBackgroundColor(BG);
        pageRoot.setOnApplyWindowInsetsListener((view, insets) -> {
            insetTop = Math.max(0, insets.getSystemWindowInsetTop());
            insetBottom = Math.max(0, insets.getSystemWindowInsetBottom());
            // 页面已延伸到系统栏下方，所以内容要让开状态栏与导航栏。
            // 底部内边距只作为「最后一条内容与导航栏之间的呼吸距离」，不再额外堆 34dp 基础值，
            // 否则滚到底会多出一截纯色空白 —— 之前「滑完闪一下」就是它。
            root.setPadding(dp(20), dp(20) + insetTop, dp(20), insetBottom + dp(86));
            syncPreviewInsets(swipePrev);
            syncPreviewInsets(swipeNext);
            applyFollowInsets();
            if (navBar != null) {
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) navBar.getLayoutParams();
                int want = insetBottom + dp(12);
                if (lp.bottomMargin != want) {
                    lp.bottomMargin = want;
                    navBar.setLayoutParams(lp);
                }
                restNavOffset();
            }
            return insets;
        });
        // 启动时不抢焦点，避免打开应用就弹输入法把内容顶上去。
        scroll.setFocusableInTouchMode(true);
        scroll.requestFocus();
        applyActiveTab();
    }

    // ---------------- 底部悬浮导航 + 跟单页 ----------------

    /**
     * 悬浮导航：监控 / 跟单两个**独立**的液态玻璃胶囊，中间留缝。
     * 平时静止自动沉到屏幕底部之外，只留边缘一点点影子；从底部往上滑（或在屏幕顶部空白处点一下）叫出来，
     * 停到屏幕中下部；几秒不碰自动再藏回去。
     */
    private LinearLayout buildFloatNav() {
        navBar = new LinearLayout(this);
        navBar.setOrientation(LinearLayout.HORIZONTAL);
        navBar.setGravity(Gravity.CENTER_VERTICAL | Gravity.CENTER_HORIZONTAL);
        navBar.setClipChildren(false);
        navBar.setClipToPadding(false);
        navBar.setElevation(dp(10));
        navMonitor = navPill("监控");
        navFollow = navPill("跟单");
        navMonitor.setOnClickListener(v -> switchTab(TAB_MONITOR));
        navFollow.setOnClickListener(v -> switchTab(TAB_FOLLOW));
        navBar.addView(navMonitor, new LinearLayout.LayoutParams(dp(112), dp(50)));
        LinearLayout.LayoutParams followParams = new LinearLayout.LayoutParams(dp(112), dp(50));
        followParams.leftMargin = dp(14);
        navBar.addView(navFollow, followParams);
        return navBar;
    }

    /** 单个液态玻璃胶囊按钮：每颗自成一枚超椭圆玻璃，选中态用透过玻璃的强调色块。 */
    private TextView navPill(String label) {
        TextView view = text(label, 14, INK2);
        view.setGravity(Gravity.CENTER);
        view.setClickable(true);
        view.setFocusable(true);
        view.setBackground(Miuix.liquidGlassPill(this));
        view.setElevation(dp(8));
        view.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline outline) {
                if (v.getWidth() <= 0 || v.getHeight() <= 0) return;
                outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), v.getHeight() / 2f);
            }
        });
        return view;
    }

    /** 触摸点是否落在导航胶囊上（含少量外扩，避免边缘难按）。 */
    private boolean touchInsideNav(MotionEvent event) {
        if (navBar == null || navBar.getVisibility() != View.VISIBLE) return false;
        int[] loc = new int[2];
        navBar.getLocationOnScreen(loc);
        float x = event.getRawX();
        float y = event.getRawY();
        int pad = dp(8);
        return x >= loc[0] - pad && x <= loc[0] + navBar.getWidth() + pad
            && y >= loc[1] - pad && y <= loc[1] + navBar.getHeight() + pad;
    }

    /** 导航现在在屏幕上的静止位置：常显模式下一直是 0。 */
    private int navRestOffset() {
        return navBar == null ? 0 : navBar.getHeight() + dp(14);
    }

    /** 没有动画地把导航摆到当前状态（隐藏时整条沉到屏幕底外）。 */
    private void restNavOffset() {
        if (navBar == null) return;
        navBar.setTranslationY(navVisible ? 0f : navRestOffset());
    }

    private void showFloatNav(boolean animate) {
        if (navBar == null) return;
        boolean was = navVisible;
        navVisible = true;
        navBar.setVisibility(View.VISIBLE);
        if (!animate || was) {
            navBar.animate().cancel();
            navBar.setTranslationY(0f);
            navBar.setAlpha(1f);
            return;
        }
        navBar.animate().cancel();
        navBar.animate().translationY(0f).alpha(1f).setDuration(240)
            .setInterpolator(new DecelerateInterpolator()).start();
    }

    /** 导航常显：不再自动隐藏。 */
    private void scheduleNavHide(boolean autoHide) {
        handler.removeCallbacks(navHideRunnable);
        showFloatNav(false);
    }

    private void hideFloatNav(boolean animate) {
        if (navBar == null) return;
        handler.removeCallbacks(navHideRunnable);
        navVisible = false;
        navBar.animate().cancel();
        if (!animate) {
            navBar.setTranslationY(navRestOffset());
            navBar.setAlpha(0f);
            return;
        }
        navBar.animate().translationY(navRestOffset()).alpha(0f).setDuration(260)
            .setInterpolator(new DecelerateInterpolator()).start();
    }

    /** 切页：顺手把左右翻页留下的位移/动画清干净，监控页回来时不会带着半截偏移。 */
    private void switchTab(int tab) {
        if (activeTab == tab) { scheduleNavHide(true); return; }
        final boolean toFollow = tab == TAB_FOLLOW;
        final boolean fromFollow = activeTab == TAB_FOLLOW;
        activeTab = tab;
        cancelSwipeAnimation();
        if (tabAnimator != null) { tabAnimator.cancel(); tabAnimator = null; }
        swipeDragging = false;
        swipeSettling = false;
        swipeGrace = false;
        handler.removeCallbacks(swipeCommitRunnable);
        if (contentScroll != null) contentScroll.setTranslationX(0f);
        resetSwipePanes();
        collapseInputCard();
        styleNavPills(toFollow);
        final View incoming = toFollow ? followScroll : monitorShell;
        final View outgoing = fromFollow ? monitorShell : followScroll;
        if (fromFollow != toFollow && incoming != null && outgoing != null) {
            // 平移切换：新页面从被切走那一侧滑进来，旧页面朝反方向滑出去，整段 260ms。
            if (toFollow) buildFollowPage();
            final float dist = Math.min(screenWidth(), dp(360)) * (toFollow ? 1f : -1f) * 0.42f;
            incoming.setVisibility(View.VISIBLE);
            incoming.setTranslationX(dist);
            incoming.setAlpha(0.6f);
            outgoing.setTranslationX(0f);
            outgoing.setAlpha(1f);
            applyActiveTab();
            final ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(260);
            anim.setInterpolator(new PathInterpolator(0.22f, 0.8f, 0.26f, 1f));
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator a) {
                    float f = a.getAnimatedFraction();
                    float eased = 1f - (1f - f) * (1f - f);
                    incoming.setTranslationX(dist * (1f - eased));
                    incoming.setAlpha(0.6f + 0.4f * eased);
                    outgoing.setTranslationX(-dist * 0.45f * eased);
                    outgoing.setAlpha(1f - 0.55f * eased);
                }
            });
            anim.addListener(new AnimatorListenerAdapter() {
                private boolean cancelled;
                @Override public void onAnimationCancel(Animator a) { cancelled = true; }
                @Override public void onAnimationEnd(Animator a) {
                    if (tabAnimator == anim) tabAnimator = null;
                    incoming.setTranslationX(0f);
                    incoming.setAlpha(1f);
                    outgoing.setTranslationX(0f);
                    outgoing.setAlpha(1f);
                    if (!cancelled && activeTab == tab) applyActiveTab();
                }
            });
            tabAnimator = anim;
            anim.start();
        } else {
            applyActiveTab();
        }
        showFloatNav(true);
    }

    /** 两个独立胶囊各自的选中样式：选中的那枚透出强调色层并加粗，另一枚保持中性玻璃。 */
    private void styleNavPills(boolean follow) {
        if (navMonitor != null) {
            navMonitor.setBackground(Miuix.liquidGlassPill(this));
            navMonitor.setTextColor(follow ? INK2 : PRIMARY);
            navMonitor.setTypeface(follow ? Typeface.DEFAULT : Typeface.DEFAULT_BOLD);
            navMonitor.setForeground(follow ? null : navActiveTint());
            navMonitor.setElevation(follow ? dp(8) : dp(10));
        }
        if (navFollow != null) {
            navFollow.setBackground(Miuix.liquidGlassPill(this));
            navFollow.setTextColor(follow ? PRIMARY : INK2);
            navFollow.setTypeface(follow ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            navFollow.setForeground(follow ? navActiveTint() : null);
            navFollow.setElevation(follow ? dp(10) : dp(8));
        }
    }

    /** 选中胶囊里透出的强调色（半透明，玻璃质感仍在）。 */
    private Drawable navActiveTint() {
        int tint = Miuix.dark ? 0x40FFFFFF : 0x29FFFFFF;
        return Miuix.squircle(tint, 999, this);
    }

    private void applyActiveTab() {
        boolean follow = activeTab == TAB_FOLLOW;
        if (follow && !followPageBuilt) buildFollowPage();
        if (monitorShell != null) monitorShell.setVisibility(follow ? View.GONE : View.VISIBLE);
        if (followScroll != null) followScroll.setVisibility(follow ? View.VISIBLE : View.GONE);
        styleNavPills(follow);
        if (follow) {
            refreshFollowPageStatus();
            followScroll.requestFocus();
        } else {
            contentScroll.requestFocus();
        }
    }

    @Override public void onBackPressed() {
        // 跟单页按返回先回监控页，而不是直接退出 App。
        if (activeTab == TAB_FOLLOW) {
            switchTab(TAB_MONITOR);
            return;
        }
        super.onBackPressed();
    }

    /** 系统栏内边距变了：跟单页的上下留白同步，底部继续给悬浮导航让位。 */
    private void applyFollowInsets() {
        followInsetTop = insetTop;
        followInsetBottom = insetBottom;
        if (followScroll == null || followScroll.getChildCount() == 0) return;
        View column = followScroll.getChildAt(0);
        if (column == null) return;
        column.setPadding(dp(20), dp(20) + followInsetTop, dp(20), followInsetBottom + dp(86));
    }

    /** 跟单页的账户卡 / 网络检测结果写回。 */
    private void setFollowResult(int color, String message) {
        if (followResult == null) return;
        followResult.setTextColor(color);
        followResult.setVisibility(message == null || message.isEmpty() ? View.GONE : View.VISIBLE);
        followResult.setText(message == null ? "" : message);
    }

    /** 跟单页：把原「设置 → 自动跟单账户」弹窗里的东西整页铺开。 */
    private void buildFollowPage() {
        followPageBuilt = true;
        SharedPreferences prefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
        followSelectedEnv = FuturesApi.environment(this);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setBackgroundColor(Color.TRANSPARENT);
        column.setPadding(dp(20), dp(20) + followInsetTop, dp(20), followInsetBottom + dp(86));
        followScroll.removeAllViews();
        followScroll.addView(column, new ScrollView.LayoutParams(-1, -2));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("跟单", 22, INK);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView settings = text("设置", 11, Miuix.onSecondaryVariant());
        settings.setGravity(Gravity.CENTER);
        settings.setPadding(dp(10), dp(5), dp(10), dp(5));
        settings.setBackground(fill(SOFT, 999));
        settings.setClickable(true);
        settings.setOnClickListener(v -> showSettingsDialog());
        header.addView(settings, new LinearLayout.LayoutParams(-2, -2));
        column.addView(header, params(-1, -2));

        LinearLayout.LayoutParams subParams = params(-1, -2);
        subParams.topMargin = dp(4);
        column.addView(text("自动跟单账户 · 用当前跟单员的目标仓位跟随下单", 11, MUTED), subParams);

        // ---- 账户卡：当前环境 + Key 状态 + 环境切换 + 网络检测 ----
        LinearLayout accountCard = new LinearLayout(this);
        accountCard.setOrientation(LinearLayout.VERTICAL);
        accountCard.setBackground(heroCardBg());
        accountCard.setPadding(dp(16), dp(15), dp(16), dp(15));
        LinearLayout.LayoutParams accountParams = params(-1, -2);
        accountParams.topMargin = dp(13);
        column.addView(accountCard, accountParams);

        TextView accountTitle = text("自动跟单账户", 12, MUTED);
        accountCard.addView(accountTitle, params(-1, -2));
        followAccountStatus = text("", 14, INK);
        LinearLayout.LayoutParams statusParams = params(-1, -2);
        statusParams.topMargin = dp(3);
        accountCard.addView(followAccountStatus, statusParams);

        final String[] envNames = { "真实盘", "模拟交易" };
        LinearLayout envRow = new LinearLayout(this);
        envRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams envRowParams = params(-1, -2);
        envRowParams.topMargin = dp(11);
        accountCard.addView(envRow, envRowParams);
        for (int i = 0; i < FOLLOW_ENVS.length; i++) {
            final int value = FOLLOW_ENVS[i];
            TextView chip = action(envNames[i], FIELD, INK2);
            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(0, dp(42), 1f);
            if (i > 0) chipParams.leftMargin = dp(8);
            envRow.addView(chip, chipParams);
            followEnvChips[i] = chip;
            followEnvOpeners[value] = () -> showEnvKeyDialog(value, (color, message) -> setFollowResult(color, message),
                this::refreshFollowPageStatus);
            chip.setOnClickListener(v -> {
                if (value != followSelectedEnv) {
                    if (value == ApiEnvironment.REAL
                            && ApiKeyStore.hasKeys(MainActivity.this, ApiEnvironment.REAL)) {
                        showTextDialog(new AlertDialog.Builder(MainActivity.this)
                            .setTitle("切换到真实盘？")
                            .setMessage("真实盘会用真钱下单。真实盘已保存 Key，切换后下一轮自动跟单可能直接下真实订单。确定切换吗？")
                            .setPositiveButton("切换到真实盘", (d, w) -> {
                                if (followEnvSwitchers[value] != null) followEnvSwitchers[value].run();
                                if (followEnvOpeners[value] != null) followEnvOpeners[value].run();
                            })
                            .setNegativeButton("取消", null));
                        return;
                    }
                    if (followEnvSwitchers[value] != null) followEnvSwitchers[value].run();
                }
                if (followEnvOpeners[value] != null) followEnvOpeners[value].run();
            });
        }

        TextView envTest = action("检测网络", SOFT, INK2);
        LinearLayout.LayoutParams envTestParams = new LinearLayout.LayoutParams(-1, dp(42));
        envTestParams.topMargin = dp(10);
        accountCard.addView(envTest, envTestParams);
        followEnvConn = text("", 10, MUTED);
        followEnvConn.setVisibility(View.GONE);
        LinearLayout.LayoutParams envConnParams = params(-1, -2);
        envConnParams.topMargin = dp(6);
        accountCard.addView(followEnvConn, envConnParams);
        envTest.setOnClickListener(v -> {
            final int env = followSelectedEnv;
            envTest.setEnabled(false);
            followEnvConn.setTextColor(MUTED);
            followEnvConn.setVisibility(View.VISIBLE);
            followEnvConn.setText("正在检测" + ApiEnvironment.label(env) + "接口"
                + (env == ApiEnvironment.DEMO ? "（内置直连线路，不用 VPN；已配置代理时走代理）" : "") + "…");
            new Thread(() -> {
                String message;
                boolean ok = false;
                try {
                    FuturesApi api = FuturesApi.forEnvironment(MainActivity.this, env);
                    long startedAt = System.nanoTime();
                    api.syncTime();
                    long ms = Math.max(0L, (System.nanoTime() - startedAt) / 1_000_000L);
                    message = "网络正常 · " + ApiEnvironment.label(env) + "接口可达 · " + ms + " ms";
                    ok = true;
                } catch (Exception failure) {
                    String detail = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
                    message = "网络失败：" + detail;
                    if (env == ApiEnvironment.DEMO && !detail.contains("代理")) {
                        message += "\n模拟交易内置直连线路暂时连不上：可稍后重试，或到「设置 → 外观」下方的网络入口配置代理。";
                    }
                }
                final String shown = message;
                final boolean success = ok;
                runOnUiThread(() -> {
                    if (isFinishing()) return;
                    envTest.setEnabled(true);
                    if (followSelectedEnv != env || followEnvConn == null) return;
                    followEnvConn.setTextColor(success ? GREEN : RED);
                    followEnvConn.setText(shown);
                });
            }, "env-network-test").start();
        });

        followResult = text("", 11, MUTED);
        followResult.setVisibility(View.GONE);
        LinearLayout.LayoutParams resultParams = params(-1, -2);
        resultParams.topMargin = dp(9);
        accountCard.addView(followResult, resultParams);

        // 真正切换交易环境：更新全局偏好、清掉旧环境留下的状态文字。
        for (int v = 0; v < FOLLOW_ENVS.length; v++) {
            final int value = FOLLOW_ENVS[v];
            followEnvSwitchers[value] = () -> {
                if (followSelectedEnv == value) return;
                followSelectedEnv = value;
                SharedPreferences.Editor editor = prefs.edit().putInt(ApiEnvironment.PREF_ENV, value);
                for (TargetItem one : Targets.load(prefs)) {
                    editor.remove("follow_text:" + one.identity());
                    editor.remove("follow_state:" + one.identity());
                }
                editor.apply();
                setFollowResult(0, "");
                if (followEnvConn != null) {
                    followEnvConn.setText("");
                    followEnvConn.setVisibility(View.GONE);
                }
                refreshFollowPageStatus();
                refreshFollowBar();
            };
        }

        // ---- 跟单对象：chips 切换 + 当前自动跟单状态 ----
        LinearLayout targetCard = new LinearLayout(this);
        targetCard.setOrientation(LinearLayout.VERTICAL);
        targetCard.setBackground(cardBg());
        targetCard.setPadding(dp(14), dp(13), dp(14), dp(13));
        LinearLayout.LayoutParams targetParams = params(-1, -2);
        targetParams.topMargin = dp(10);
        column.addView(targetCard, targetParams);
        LinearLayout targetHead = new LinearLayout(this);
        targetHead.setGravity(Gravity.CENTER_VERTICAL);
        TextView targetTitle = text("跟单对象", 13, INK);
        targetTitle.setTypeface(Typeface.DEFAULT_BOLD);
        targetHead.addView(targetTitle, new LinearLayout.LayoutParams(0, -2, 1));
        targetCard.addView(targetHead, params(-1, -2));

        followTargetChipsBox = new LinearLayout(this);
        followTargetChipsBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams chipParams = params(-1, -2);
        chipParams.topMargin = dp(8);
        targetCard.addView(followTargetChipsBox, chipParams);

        // 跟单对象卡片只保留名字和已跟单/未跟单分组，多行状态文字全部去掉。
        followStateCard = null;
        followStateName = null;
        followStateDetail = null;

        // ---- 操作按钮 ----
        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actionRowParams = params(-1, -2);
        actionRowParams.topMargin = dp(12);
        column.addView(actionRow, actionRowParams);
        final TextView followNow = action("立即跟一轮", PRIMARY_SOFT, PRIMARY);
        followNow.setTextSize(13);
        actionRow.addView(followNow, new LinearLayout.LayoutParams(0, dp(44), 1f));
        final TextView ledgerButton = action("查看自动跟单记录", SOFT, INK2);
        ledgerButton.setTextSize(13);
        LinearLayout.LayoutParams ledgerParams = new LinearLayout.LayoutParams(0, dp(44), 1f);
        ledgerParams.leftMargin = dp(10);
        actionRow.addView(ledgerButton, ledgerParams);

        final TextView armButton = action("开启跟单 · 等下一批买入再跟", PRIMARY, ON_PRIMARY);
        armButton.setTypeface(Typeface.DEFAULT_BOLD);
        armButton.setTextSize(14);
        LinearLayout.LayoutParams armParams = new LinearLayout.LayoutParams(-1, dp(44));
        armParams.topMargin = dp(9);
        column.addView(armButton, armParams);
        final TextView statsButton = action("跟单统计 · 赚了多少、亏了多少", SOFT, INK2);
        statsButton.setTextSize(13);
        LinearLayout.LayoutParams statsParams = new LinearLayout.LayoutParams(-1, dp(44));
        statsParams.topMargin = dp(9);
        column.addView(statsButton, statsParams);
        final TextView positionsButton = action("持有仓位 · 查看当前未平仓", PRIMARY_SOFT, PRIMARY);
        LinearLayout.LayoutParams positionsParams = new LinearLayout.LayoutParams(-1, dp(44));
        positionsParams.topMargin = dp(9);
        column.addView(positionsButton, positionsParams);
        final TextView flattenButton = action("全部平仓 · 按市价平掉我的持仓", RED_BG, RED);
        flattenButton.setTextSize(13);
        LinearLayout.LayoutParams flattenParams = new LinearLayout.LayoutParams(-1, dp(44));
        flattenParams.topMargin = dp(9);
        column.addView(flattenButton, flattenParams);

        followNow.setOnClickListener(v -> {
            TargetItem item = currentWatchedTarget(prefs);
            if (item == null) {
                setFollowResult(RED, "先添加跟单员，再点「立即跟一轮」");
                return;
            }
            setFollowResult(MUTED, "正在按「" + item.label() + "」现有的持仓立刻跟随…");
            new Thread(() -> {
                AutoFollow.preview(MainActivity.this, item);
                final String message = AutoFollow.text(MainActivity.this, item.identity());
                final JSONObject state = AutoFollow.state(MainActivity.this, item.identity());
                final boolean error = state != null && "error".equals(state.optString("mode"));
                final boolean hasKey = stateHasKey(state);
                runOnUiThread(() -> {
                    if (isFinishing()) return;
                    setFollowResult(error ? RED : hasKey ? GREEN : MUTED,
                        message.isEmpty() ? "已完成一轮" : message);
                    refreshFollowBar();
                    refreshFollowState();
                });
            }, "follow-now").start();
        });
        armButton.setOnClickListener(v -> {
            TargetItem item = currentWatchedTarget(prefs);
            if (item == null) {
                setFollowResult(RED, "先添加跟单员，再开启跟单");
                return;
            }
            AutoFollow.armNext(MainActivity.this, item);
            final String message = AutoFollow.text(MainActivity.this, item.identity());
            setFollowResult(GREEN, message.isEmpty() ? "已开启跟单，等下一批买入后跟随" : message);
            renderChips(prefs);
            refreshFollowPageStatus();
            refreshFollowBar();
        });
        ledgerButton.setOnClickListener(v -> showFollowLedgerDialog());
        statsButton.setOnClickListener(v -> showFollowStatsDialog());
        positionsButton.setOnClickListener(v -> {
            final int env = followSelectedEnv;
            if (!ApiKeyStore.hasKeys(MainActivity.this, env)) {
                setFollowResult(RED, "先填写「" + ApiEnvironment.label(env) + "」API Key，再查看持有仓位");
                return;
            }
            showPositionsDialog(env);
        });
        flattenButton.setOnClickListener(v -> {
            final TargetItem item = currentWatchedTarget(prefs);
            if (item == null) {
                setFollowResult(RED, "先添加跟单员，再全部平仓");
                return;
            }
            final int env = FuturesApi.environment(MainActivity.this);
            showTextDialog(new AlertDialog.Builder(MainActivity.this)
                .setTitle("全部平仓？")
                .setMessage("会把当前「" + ApiEnvironment.label(env) + "」API 账户里所有未平仓位逐笔按市价反向平掉，不能撤回。\n\n平掉后自动跟单只跟随之后的新成交，不会自动补回跟单员现有持仓；要重新对齐，请平仓后再点「立即跟一轮」。确定继续吗？")
                .setNegativeButton("取消", null)
                .setPositiveButton("全部平仓", (d, w) -> {
                    setFollowResult(MUTED, "正在按市价平掉我的全部持仓…");
                    new Thread(() -> {
                        AutoFollow.closeAll(MainActivity.this, item);
                        final String message = AutoFollow.text(MainActivity.this, item.identity());
                        final JSONObject state = AutoFollow.state(MainActivity.this, item.identity());
                        final boolean error = state != null && "error".equals(state.optString("mode"));
                        runOnUiThread(() -> {
                            if (isFinishing()) return;
                            setFollowResult(error ? RED : GREEN,
                                message.isEmpty() ? "已发出全部平仓指令" : message);
                            refreshFollowBar();
                            refreshFollowState();
                            loadSavedState();
                        });
                    }, "follow-close-all").start();
                }));
        });
        refreshFollowPageStatus();
    }

    /** 跟单页的账户状态 / 环境 chips / 跟单对象 chips / 状态条一起刷新。 */
    private void refreshFollowPageStatus() {
        if (!followPageBuilt) return;
        SharedPreferences prefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
        int env = followSelectedEnv;
        boolean has = ApiKeyStore.hasKeys(this, env);
        if (followAccountStatus != null) {
            followAccountStatus.setText(ApiEnvironment.label(env) + " · "
                + (has ? "已保存 " + ApiKeyStore.masked(this, env) : "未填写 Key"));
            followAccountStatus.setTextColor(has ? INK : MUTED);
        }
        for (int i = 0; i < followEnvChips.length; i++) {
            TextView chip = followEnvChips[i];
            if (chip == null) continue;
            boolean on = FOLLOW_ENVS[i] == env;
            chip.setBackground(fill(on ? PRIMARY_SOFT : FIELD, 999));
            chip.setTextColor(on ? PRIMARY : INK2);
        }
        renderFollowTargetChips(prefs);
        refreshFollowState();
    }

    /**
     * 跟单对象：分「已跟单 / 未跟单」两组，只显示名字，字体字号完全一致。
     * 点一下切换当前查看的跟单员；长按切换「是否自动跟单」——未跟单是默认色，跟单后变成浅灰玻璃。
     */
    private void renderFollowTargetChips(SharedPreferences prefs) {
        if (followTargetChipsBox == null) return;
        List<TargetItem> items = Targets.load(prefs);
        TradeHistorySupport.Target current = TradeHistorySupport.Target.parse(CopyWatchService.savedInput(prefs));
        String currentIdentity = current == null ? "" : current.identity();
        StringBuilder sign = new StringBuilder(currentIdentity);
        for (TargetItem item : items) {
            sign.append('|').append(item.identity()).append(',').append(item.remark)
                .append(',').append(item.follow).append(',').append(item.ratio)
                .append(',').append(item.fixed).append(',').append(item.fixedUsd).append(',').append(item.marginUsd);
        }
        if (sign.toString().equals(lastFollowChipSignature) && followTargetChipsBox.getChildCount() > 0) return;
        lastFollowChipSignature = sign.toString();
        followTargetChipsBox.removeAllViews();
        if (items.isEmpty()) {
            TextView empty = text("还没有跟单员，点监控页右上角「＋」添加，添加后默认未跟单", 11, MUTED);
            empty.setPadding(dp(2), dp(6), dp(2), dp(6));
            followTargetChipsBox.addView(empty, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        List<TargetItem> followed = new ArrayList<>();
        List<TargetItem> unfollowed = new ArrayList<>();
        for (TargetItem item : items) {
            if (item.follow) followed.add(item);
            else unfollowed.add(item);
        }
        addFollowGroup("已跟单", followed, currentIdentity, prefs);
        addFollowGroup("未跟单", unfollowed, currentIdentity, prefs);
    }

    private void addFollowGroup(String label, List<TargetItem> group, String currentIdentity,
            final SharedPreferences prefs) {
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(label, 10.5f, MUTED);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        if (group.isEmpty()) {
            head.addView(text("暂无", 10.5f, FAINT), new LinearLayout.LayoutParams(-2, -2));
        } else {
            head.addView(text(String.valueOf(group.size()), 10.5f, FAINT),
                new LinearLayout.LayoutParams(-2, -2));
        }
        LinearLayout.LayoutParams headParams = new LinearLayout.LayoutParams(-1, -2);
        if (followTargetChipsBox.getChildCount() > 0) headParams.topMargin = dp(9);
        followTargetChipsBox.addView(head, headParams);
        if (group.isEmpty()) {
            LinearLayout.LayoutParams emptyParams = new LinearLayout.LayoutParams(-1, -2);
            emptyParams.topMargin = dp(5);
            followTargetChipsBox.addView(text("—", 11, FAINT), emptyParams);
            return;
        }
        final HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setFillViewport(true);
        final LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        scroll.addView(row, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(-1, -2);
        scrollParams.topMargin = dp(5);
        followTargetChipsBox.addView(scroll, scrollParams);
        for (TargetItem item : group) {
            boolean selected = item.identity().equals(currentIdentity);
            String name = item.remark == null || item.remark.isEmpty()
                ? "#" + (item.id.length() > 6 ? item.id.substring(item.id.length() - 6) : item.id)
                : item.remark;
            TextView chip = text(name, 13, INK);
            chip.setTypeface(Typeface.DEFAULT);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(14), dp(8), dp(14), dp(8));
            int bg = item.follow
                ? (Miuix.dark ? 0x3DFFFFFF : 0xFFE4E4E8)
                : (Miuix.dark ? 0x1FFFFFFF : 0xFFFFFFFF);
            chip.setBackground(Miuix.squircleStroke(this, bg, 999,
                selected ? PRIMARY : 0x00000000));
            chip.setOnClickListener(v -> switchTarget(item));
            chip.setOnLongClickListener(v -> {
                List<TargetItem> latest = Targets.load(prefs);
                TargetItem found = Targets.find(latest, item.identity());
                if (found == null) return true;
                found.follow = !found.follow;
                Targets.save(prefs, latest);
                lastFollowChipSignature = "";
                Toast.makeText(MainActivity.this,
                    found.follow ? "已设为自动跟单 · " + found.label() : "已取消自动跟单 · " + found.label(),
                    Toast.LENGTH_SHORT).show();
                renderFollowTargetChips(prefs);
                refreshFollowState();
                renderChips(prefs);
                return true;
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            row.addView(chip, lp);
        }
        // 复用监控页那套自适应排布：一组放不下时自动压缩内边距/字号，整行都显示出来。
        layoutChipsEvenly(scroll, row);
    }

    /** 跟单页里那句「当前跟单员的自动跟单状态」，和监控页 followBar 同一套口径。 */
    /** 跟单对象卡片已经不再显示状态文字。 */
    private void refreshFollowState() {
    }

    /** 状态条固定文案：开着监控时顺便告诉用户同时在盯几位。 */
    private static String modeText(SharedPreferences prefs, boolean active) {
        if (!active) return "● 未开启";
        int watched = Targets.load(prefs).size();
        return watched > 1 ? "● 监控中 " + watched + " 位" : "● 监控中";
    }

    /** 列表内容指纹：只有真的多了一组、少了一组或数量变了才重建，避免刷新闪烁。 */
    private String listSignature(String identity, List<RoundBook.Round> rounds, boolean complete) {
        StringBuilder sb = new StringBuilder(identity).append('|').append(displayLimit)
            .append('|').append(complete);
        for (RoundBook.Round round : rounds) {
            sb.append('|').append(round.symbol).append(',').append(round.side).append(',')
                .append(round.status).append(',').append(round.openQty).append(',')
                .append(round.closeQty).append(',').append(round.openOrders).append(',')
                .append(round.closeOrders).append(',').append(round.openTime).append(',')
                .append(round.closeTime).append(',').append(round.pnl).append(',').append(round.openAvg).append(',').append(round.closeAvg);
            for (RoundBook.Fill f:round.fills) sb.append(':').append(f.trade.key).append(':').append(f.trade.updated);
        }
        return sb.toString();
    }

    /** 延迟短标签（不含网络地址）：123 ms · 良好 / 超时 / 空。 */
    private String latencyValue(SharedPreferences prefs) {
        // 有实时价往返就用它（每秒都在测，最准）；没有才退回上一轮的探测值。
        long live = priceLatencyMs;
        if (live >= 0) return latencyText(live);
        long ms = prefs.getLong("latency_ms", -1L);
        boolean ok = prefs.getBoolean("latency_ok", false);
        if (ms < 0) return "";
        if (!ok) return "超时";
        return latencyText(ms);
    }

    /** 延迟文字只在两处出现；与设置面板共用同一套阈值，避免两处评级不一致。 */
    private static String latencyText(long ms) {
        return ms + " ms · " + LatencyMeter.gradeText(ms);
    }

    private int latencyColor(SharedPreferences prefs) {
        if (priceLatencyMs >= 0) {
            switch (LatencyMeter.grade(priceLatencyMs)) {
                case 0: return GREEN;
                case 1: return AMBER;
                default: return RED;
            }
        }
        long ms = prefs.getLong("latency_ms", -1L);
        boolean ok = prefs.getBoolean("latency_ok", false);
        if (ms < 0) return FAINT;
        if (!ok) return RED;
        switch (LatencyMeter.grade(ms)) {
            case 0: return GREEN;
            case 1: return AMBER;
            default: return RED;
        }
    }

    private void renderLatency(SharedPreferences prefs) {
        if (latencyView == null) return;
        String value = latencyValue(prefs);
        if (!value.equals(latencyView.getText().toString())) latencyView.setText(value);
        latencyView.setTextColor(latencyColor(prefs));
        latencyView.setVisibility(value.isEmpty() ? View.INVISIBLE : View.VISIBLE);
    }

    /** 状态行只保留异常；成功文案与汇总卡、列表重复，直接隐藏。 */
    private void setStatus(String raw) {
        if (status == null) return;
        String value = shortStatus(raw == null ? "" : raw);
        // 成功时的「N 位跟单员 · 累计 X 笔」不再占一行：信息已经在汇总卡和列表里。
        if (value.startsWith("近") || value.startsWith("正在") || "尚未成功同步".equals(value)
                || value.contains("位跟单员")) value = "";
        if (value.equals(status.getText().toString())) return;
        status.setText(value);
        status.setVisibility(value.isEmpty() ? View.GONE : View.VISIBLE);
        boolean bad = value.contains("失败") || value.contains("错误") || value.contains("异常")
            || value.contains("中断") || value.contains("超时") || value.contains("无法");
        status.setTextColor(bad ? RED : MUTED);
    }

    /** 最后一次刷新距今多久；秒级刷新，一眼看出有没有在动。 */
    private static String dayKey(long time) {
        return new SimpleDateFormat("yyyyMMdd", Locale.SIMPLIFIED_CHINESE).format(time);
    }

    // ---- 首次启动：一次性权限引导（结果记在 prefs，之后不再弹） ----

    private boolean notificationsOn() {
        if (Build.VERSION.SDK_INT < 24) return true;
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        return manager != null && manager.areNotificationsEnabled();
    }

    private boolean batteryWhitelisted() {
        if (Build.VERSION.SDK_INT < 23) return true;
        PowerManager manager = (PowerManager) getSystemService(POWER_SERVICE);
        return manager != null && manager.isIgnoringBatteryOptimizations(getPackageName());
    }

    private void startSafely(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException error) {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null)));
            } catch (Exception ignored) {
                Toast.makeText(this, "请在系统设置里手动打开本应用权限", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void openNotificationSettings() {
        if (Build.VERSION.SDK_INT >= 26) {
            startSafely(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        } else {
            startSafely(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", getPackageName(), null)));
        }
    }

    /** 走手机自带的应用信息页（里面就有电池/耗电管理入口），比原生白名单列表好找。 */
    private void openBatterySettings() {
        startSafely(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", getPackageName(), null)));
    }

    /** ColorOS 会拦截第三方直接启动「自启动管理」，因此统一跳到应用信息页，自启动与后台都在那一页。 */
    private void openStartupSettings() {
        startSafely(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", getPackageName(), null)));
    }

    private void markSetupDone() {
        getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE).edit().putBoolean("setup_done", true).apply();
    }

    private void showSetupGuide() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Color.TRANSPARENT);
        panel.setPadding(dp(20), dp(20), dp(20), dp(16));

        TextView title = text("先开启三项权限", 20, INK);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        panel.addView(title, params(-1, -2));
        LinearLayout.LayoutParams space = params(-1, -2); space.topMargin = dp(5);
        panel.addView(text("跟单提醒要在后台持续检查成交，缺了下面权限就收不到提醒。只设置这一次，结果会记住。", 12, MUTED), space);

        setupRows = new LinearLayout(this);
        setupRows.setOrientation(LinearLayout.VERTICAL);
        space = params(-1, -2); space.topMargin = dp(14);
        panel.addView(setupRows, space);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        space = params(-1, -2); space.topMargin = dp(16);
        panel.addView(buttons, space);
        TextView later = action("稍后再说", SOFT, INK2);
        buttons.addView(later, new LinearLayout.LayoutParams(0, dp(44), 1));
        TextView done = action("一键开启", PRIMARY, ON_PRIMARY);
        LinearLayout.LayoutParams doneParams = new LinearLayout.LayoutParams(0, dp(44), 1);
        doneParams.leftMargin = dp(10);
        buttons.addView(done, doneParams);

        setupDialog = dialog(panel);
        setupDialog.setCancelable(false);
        setupDialog.setCanceledOnTouchOutside(false);
        later.setOnClickListener(v -> { markSetupDone(); setupDialog.dismiss(); setupDialog = null; maybeShowLoginGate(); maybeShowPendingAlert(); });
        // 一个按钮点到底：通知、声音、横幅、后台一次性开好，系统最多再弹两个确认框。
        done.setOnClickListener(v -> enableEverything());
        openFade(setupDialog);
        renderSetupRows();
    }

    /**
     * 一键开启：先把通知渠道的声音/振动/横幅/角标全部补齐，再申请通知权限，
     * 权限结果回来接着申请电池白名单。系统确认框只有这两个，其余不再麻烦用户。
     */
    private void enableEverything() {
        CopyWatchService.recreateChannels(this);
        boolean needsNotification = Build.VERSION.SDK_INT >= 33
            && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                != android.content.pm.PackageManager.PERMISSION_GRANTED;
        if (needsNotification) {
            requestPermissions(new String[] { "android.permission.POST_NOTIFICATIONS" }, 4101);
        } else {
            askBatteryWhitelist();
        }
    }

    private void askBatteryWhitelist() {
        if (batteryWhitelisted() || Build.VERSION.SDK_INT < 23) {
            finishSetup();
            return;
        }
        try {
            startActivityForResult(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.fromParts("package", getPackageName(), null)), 4103);
        } catch (Exception ignored) {
            // 部分 ROM 不认这个 action，退回应用信息页，用户仍在一个页面里能改完。
            openBatterySettings();
            finishSetup();
        }
    }

    private void finishSetup() {
        markSetupDone();
        if (setupDialog != null && setupDialog.isShowing()) {
            setupDialog.dismiss();
            setupDialog = null;
        }
        Toast.makeText(this, "已开启提醒 · 后台会持续检查成交", Toast.LENGTH_SHORT).show();
        maybeShowLoginGate();
        maybeShowPendingAlert();
        SharedPreferences prefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
        if (prefs.getBoolean("active", false)) {
            sendServiceCommand(CopyWatchService.ACTION_START, CopyWatchService.savedInput(prefs));
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == 4101) askBatteryWhitelist();
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code == 4103) finishSetup();
        else if (code == 4201 && result == RESULT_OK && data != null && data.getData() != null) {
            exportBackupTo(data.getData(), data.getFlags());
        } else if (code == 4202 && result == RESULT_OK && data != null && data.getData() != null) {
            importBackupFrom(data.getData());
        } else if (code == REQ_CLOUD_AUTO && result == RESULT_OK && data != null) {
            String email = data.getStringExtra(CloudRegisterActivity.EXTRA_EMAIL);
            String pwd = data.getStringExtra(CloudRegisterActivity.EXTRA_PWD);
            if (email != null && !email.isEmpty() && pwd != null && !pwd.isEmpty()) {
                boolean gateVisible = loginGateDialogRef != null && loginGateDialogRef.isShowing();
                if (gateVisible && loginGateAccountRef != null) loginGateAccountRef.setText(email);
                if (gateVisible && loginGatePasswordRef != null) loginGatePasswordRef.setText(pwd);
                AlertDialog host = gateVisible ? loginGateDialogRef
                    : (cloudBackupDialogRef != null && cloudBackupDialogRef.isShowing() ? cloudBackupDialogRef : null);
                cloudLogin(0, email, pwd, "", CloudBackup.includeKeys(this),
                    gateVisible ? loginGateLoginBtnRef : null, host);
            }
        }
    }

    private void renderSetupRows() {
        if (setupRows == null) return;
        setupRows.removeAllViews();
        addSetupRow("通知提醒", "显示常驻状态与成交提醒", Boolean.valueOf(notificationsOn()), this::openNotificationSettings);
        addSetupRow("电池与耗电管理", "在应用信息页把耗电管理设为「允许后台运行」", Boolean.valueOf(batteryWhitelisted()), this::openBatterySettings);
        addSetupRow("自启动与后台", "在应用信息页打开「自启动」和「后台运行」", null, this::openStartupSettings);
    }

    private void addSetupRow(String name, String desc, Boolean ok, Runnable open) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(fill(FIELD, 14));
        row.setPadding(dp(14), dp(12), dp(12), dp(12));
        LinearLayout.LayoutParams rowParams = params(-1, -2);
        rowParams.bottomMargin = dp(8);
        setupRows.addView(row, rowParams);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        row.addView(info, new LinearLayout.LayoutParams(0, -2, 1));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        info.addView(head, params(-1, -2));
        TextView nameView = text(name, 14, INK);
        nameView.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(nameView, new LinearLayout.LayoutParams(-2, -2));
        TextView state = text(ok == null ? " 建议 " : ok.booleanValue() ? " 已开启 " : " 未开启 ", 11,
            ok == null ? MUTED : ok.booleanValue() ? GREEN : RED);
        state.setGravity(Gravity.CENTER);
        state.setBackground(fill(ok == null ? SOFT : ok.booleanValue() ? GREEN_BG : RED_BG, 999));
        LinearLayout.LayoutParams stateParams = new LinearLayout.LayoutParams(-2, -2);
        stateParams.leftMargin = dp(8);
        head.addView(state, stateParams);
        LinearLayout.LayoutParams descParams = params(-1, -2); descParams.topMargin = dp(2);
        info.addView(text(desc, 11, MUTED), descParams);

        TextView go = action(ok != null && ok.booleanValue() ? "去看看" : "去开启", PRIMARY_SOFT, PRIMARY);
        go.setTextSize(12);
        go.setPadding(dp(14), dp(9), dp(14), dp(9));
        go.setOnClickListener(v -> open.run());
        LinearLayout.LayoutParams goParams = new LinearLayout.LayoutParams(-2, -2);
        goParams.leftMargin = dp(10);
        row.addView(go, goParams);
    }

    private void renderChips(SharedPreferences prefs) {
        List<TargetItem> targetItems = Targets.load(prefs);
        TradeHistorySupport.Target currentTarget = TradeHistorySupport.Target.parse(CopyWatchService.savedInput(prefs));
        StringBuilder chipSign = new StringBuilder(currentTarget == null ? "" : currentTarget.identity());
        for (TargetItem item : targetItems) chipSign.append('|').append(item.identity()).append(',').append(item.remark)
            .append(',').append(item.follow).append(',').append(item.ratio)
            .append(',').append(item.fixed).append(',').append(item.fixedUsd).append(',').append(item.marginUsd);
        if (chipSign.toString().equals(lastChipsSignature) && chipsRow.getChildCount() > 0) return;
        lastChipsSignature = chipSign.toString();
        chipsRow.removeAllViews();
        String currentIdentity = currentTarget == null ? "" : currentTarget.identity();
        for (TargetItem item : targetItems) {
            boolean selected = item.identity().equals(currentIdentity);
            String name = item.remark == null || item.remark.isEmpty()
                ? "#" + (item.id.length() > 6 ? item.id.substring(item.id.length() - 6) : item.id)
                : item.remark;
            TextView chip = text(name, CHIP_FULL_SP, selected ? INK : INK2);
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            chip.setPadding(dp(14), dp(8), dp(14), dp(8));
            chip.setBackground(fill(selected ? PRIMARY_SOFT : CARD, 999));
            chip.setOnClickListener(v -> switchTarget(item));
            // 长按选择跟单已取消：监控页只负责切换查看，是否跟单到「跟单」页长按切换。
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = dp(7);
            chipsRow.addView(chip, lp);
        }
        // 「＋」固定放在最后，和名字一起参与自适应：整行必须全部显示、加号完整可见。
        TextView addChip = text("＋", 16, PRIMARY);
        addChip.setTypeface(Typeface.DEFAULT_BOLD);
        addChip.setGravity(Gravity.CENTER);
        addChip.setSingleLine(true);
        addChip.setPadding(dp(14), dp(8), dp(14), dp(8));
        addChip.setBackground(fill(PRIMARY_SOFT, 999));
        addChip.setClickable(true);
        addChip.setOnClickListener(v -> toggleInputCard());
        headerAddView = addChip;
        chipsRow.addView(addChip, new LinearLayout.LayoutParams(-2, -2));
        layoutChipsEvenly(monitorChipScroll, chipsRow);
    }

    private static final float CHIP_FULL_SP = 13f;

    /**
     * 跟单员 chips 横排自适应：这一排（含末尾「＋」）必须全部显示在同一行、加号完整不漏。
     * 先按原始字号测量总宽：放得下就把剩余空间均分成间距；放不下就逐级压缩水平内边距、再加字间距、
     * 再缩字号（最多缩到 9.5sp），每一级都重新量到能放下为止；实在还不够才允许横向滚动兜底（会缩到最小再滚）。
     * 监控页、跟单页、预览页共用同一套算法，翻页时宽度才对得上。
     */
    private void layoutChipsEvenly(final HorizontalScrollView scroll, final LinearLayout row) {
        if (scroll == null || row == null) return;
        row.post(new Runnable() {
            @Override public void run() {
                int count = row.getChildCount();
                if (count == 0) return;
                int available = scroll.getWidth() - scroll.getPaddingLeft() - scroll.getPaddingRight();
                if (available <= 0) return;
                int minGap = dp(6);
                float density = getResources().getDisplayMetrics().scaledDensity;
                int[] pads = { dp(14), dp(11), dp(9), dp(7), dp(5), dp(4) };
                float[] sizes = { CHIP_FULL_SP, 12.5f, 12f, 11.5f, 11f, 10.5f, 10f, 9.5f };
                float[] scales = { 1.0f, 0.92f, 0.86f, 0.80f };
                int total = 0;
                boolean fits = false;
                outer:
                for (int si = 0; si < sizes.length; si++) {
                    for (int pi = 0; pi < pads.length; pi++) {
                        int p = pads[pi];
                        float sz = sizes[si];
                        float sc = scales[pi]; // 内边距越窄，字间距也略微收紧
                        int sum = 0;
                        for (int i = 0; i < count; i++) {
                            View child = row.getChildAt(i);
                            if (child instanceof TextView) {
                                TextView tv = (TextView) child;
                                if (Math.abs(tv.getTextSize() - sz * density) > 0.01f) tv.setTextSize(sz);
                                tv.setLetterSpacing(sc * 0.06f);
                                int pv = Math.min(p, child.getPaddingTop());
                                tv.setPadding(p, pv, p, pv);
                            }
                            child.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                            sum += child.getMeasuredWidth();
                        }
                        total = sum;
                        if (sum + minGap * (count - 1) <= available) {
                            fits = true;
                            break outer;
                        }
                    }
                }
                int gap;
                if (fits) {
                    // 剩余宽度只分给名字之间的间隙，首尾不再算额外 margin：
                    // 原来把剩余空间也给了首尾，最后一个「＋」右边缘顶到内容边界被裁掉一角。
                    gap = Math.min(dp(26), (available - total) / Math.max(1, count - 1));
                    if (gap < minGap) gap = minGap;
                } else {
                    gap = minGap;
                }
                for (int i = 0; i < count; i++) {
                    View child = row.getChildAt(i);
                    LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) child.getLayoutParams();
                    lp.width = LinearLayout.LayoutParams.WRAP_CONTENT;
                    lp.weight = 0f;
                    lp.leftMargin = 0;
                    lp.rightMargin = (!fits || i == count - 1) ? 0 : gap;
                    child.setLayoutParams(lp);
                }
                int side = fits ? Math.min(gap, dp(10)) : 0;
                if (row.getPaddingLeft() != side || row.getPaddingRight() != side) {
                    row.setPadding(side, 0, side, 0);
                }
                row.setGravity(Gravity.CENTER_VERTICAL);
                // 放得下就固定成行宽（不滚），放不下才允许横向滚动。
                row.setLayoutParams(new FrameLayout.LayoutParams(fits ? -1 : -2, -2));
                row.requestLayout();
                if (fits) scroll.scrollTo(0, 0);
            }
        });
    }

    /** 「＋ 添加跟单员」展开手动粘贴编号的输入卡；再点一次加号或点屏幕空白处收起（同时收起键盘）。 */
    private void toggleInputCard() {
        if (inputCardView == null) return;
        boolean show = inputCardView.getVisibility() != View.VISIBLE;
        if (!show) {
            collapseInputCard();
            return;
        }
        inputCardView.setVisibility(View.VISIBLE);
        if (address != null) {
            // 框里若已经是清单中的那位，清空它：这里要填的是新跟单员。
            SharedPreferences prefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
            TradeHistorySupport.Target parsed = TradeHistorySupport.Target.parse(address.getText().toString().trim());
            if (parsed != null && Targets.find(Targets.load(prefs), parsed.identity()) != null) address.setText("");
            address.requestFocus();
            InputMethodManager keyboard = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (keyboard != null) keyboard.showSoftInput(address, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    /** 收起「添加跟单员」输入卡：隐藏输入卡、清掉焦点并收起键盘。 */
    private void collapseInputCard() {
        if (inputCardView != null) inputCardView.setVisibility(View.GONE);
        if (address == null) return;
        address.clearFocus();
        InputMethodManager keyboard = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (keyboard != null) {
            android.os.IBinder token = address.getWindowToken();
            if (token == null && getWindow() != null) token = getWindow().getDecorView().getWindowToken();
            if (token != null) keyboard.hideSoftInputFromWindow(token, 0);
        }
    }

    /** 触摸点是否落在某个 View 的屏幕范围内（用于点空白处收起输入卡）。 */
    private static boolean touchInsideView(View view, MotionEvent event) {
        if (view == null) return false;
        int[] location = new int[2];
        view.getLocationOnScreen(location);
        float x = event.getRawX();
        float y = event.getRawY();
        return x >= location[0] && x < location[0] + view.getWidth()
            && y >= location[1] && y < location[1] + view.getHeight();
    }

    /** 顶部状态药丸：未开启时点一下恢复监控；监控中点一下确认是否停止。 */
    private void toggleMonitoring() {
        SharedPreferences prefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
        boolean active = prefs.getBoolean("active", false);
        if (active) {
            showTextDialog(new AlertDialog.Builder(this)
                .setTitle("停止监控？")
                .setMessage("停止后不再拉取成交和提醒；需要时点顶部「未开启」就能重新开启。")
                .setPositiveButton("停止监控", (d, w) -> {
                    prefs.edit().putBoolean("active", false).putBoolean("checking", false)
                        .putString("status", "监控已停止").apply();
                    sendServiceCommand(CopyWatchService.ACTION_STOP, null);
                    loadSavedState();
                })
                .setNegativeButton("取消", null));
            return;
        }
        String input = CopyWatchService.savedInput(prefs);
        if (input == null || input.trim().isEmpty()) {
            toggleInputCard();
            Toast.makeText(this, "先添加一位跟单员，再开启监控", Toast.LENGTH_SHORT).show();
            return;
        }
        prefs.edit().putBoolean("active", true).apply();
        sendServiceCommand(CopyWatchService.ACTION_START, input);
        loadSavedState();
        Toast.makeText(this, "已开启监控", Toast.LENGTH_SHORT).show();
    }

    private ScrollView contentScroll;
    private FrameLayout swipePrev;
    private FrameLayout swipeNext;
    /** 相邻跟单员的预览页数据：同一人 60 秒内复用，拖动时不用再解析档案。 */
    private final java.util.Map<String, PreviewPage> previewPages = new java.util.concurrent.ConcurrentHashMap<>();
    private long previewPrefetchAt;
    private boolean swipeAvailable;

    private static final class PreviewPage {
        List<RoundBook.Round> rounds = new ArrayList<>();
        List<TradeHistorySupport.Trade> rows = new ArrayList<>();
        long stamp;
    }
    private boolean swipeDragging;
    /** 翻页动画刚落定、预览页还盖在屏幕上重建真实页的短暂窗口：此时禁止手势和预览页重置。 */
    private boolean swipeSettling;
    /** 兜底：万一落定窗口里页面被切走导致 postOnAnimation 不回来，3 秒后强制收尾。 */
    private final Runnable swipeSettleWatchdog = new Runnable() {
        @Override public void run() {
            if (!swipeSettling) return;
            swipeSettling = false;
            swipeGrace = false;
            if (contentScroll != null) contentScroll.setTranslationX(0f);
            resetSwipePanes();
        }
    };
    /**
     * 落定后的短暂“可撤销窗口”：预览页已经停在目标位置盖住屏幕，但真实页还没重建。
     * 这段时间里反方向一划，就把页面原地滑回去（旧页内容完全没动，零成本撤销），
     * 不用等整页重建完再滑回来。
     */
    private boolean swipeGrace;
    private int swipeGraceDir;
    private FrameLayout swipeGracePane;
    private FrameLayout swipeGraceOther;
    private float swipeGracePaneRest;
    private float swipeGraceOtherRest;
    private float swipeGraceDownX;
    private float swipeGraceDownY;
    private final Runnable swipeCommitRunnable = new Runnable() {
        @Override public void run() {
            if (!swipeGrace) return;
            swipeGrace = false;
            commitSettledSwipe();
        }
    };
    private float swipeStartX;
    private float swipeStartY;
    private int swipeDir;
    private VelocityTracker swipeVelocity;
    /** 回弹/翻页统一走一个 ValueAnimator，保证每一帧只改平移量，不被多个 ViewPropertyAnimator 抢。 */
    private ValueAnimator swipeAnimator;
    private String swipePrevKey;
    private String swipeNextKey;

    private int screenWidth() { return getResources().getDisplayMetrics().widthPixels; }

    private void cancelSwipeAnimation() {
        if (swipeAnimator == null) return;
        ValueAnimator running = swipeAnimator;
        swipeAnimator = null;
        running.removeAllListeners();
        running.removeAllUpdateListeners();
        running.cancel();
    }

    /** 跟手拖动：当前页与下一页按 1:1 跟手，拖过 55% 屏宽才开始加阻力；松手定翻页或回弹。 */
    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        // 导航常显：不再需要底部上滑叫出，这里也不再吞手势。
        // 「添加跟单员」输入卡展开时，点屏幕空白处（输入卡和右上角＋以外的区域）直接收起。
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN && inputCardView != null
                && inputCardView.getVisibility() == View.VISIBLE
                && !touchInsideView(inputCardView, event) && !touchInsideView(headerAddView, event)) {
            collapseInputCard();
            return true;
        }
        if (swipeSettling) {
            if (!swipeGrace) return true;   // 重建真实页的窗口：吞掉手势，等下一帧完成
            int a = event.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                swipeGraceDownX = event.getX();
                swipeGraceDownY = event.getY();
                // 手指已经按下了，就把“自动落实当前页”的计时往后推，给这次手势留出完整时间。
                handler.removeCallbacks(swipeCommitRunnable);
                handler.postDelayed(swipeCommitRunnable, 300);
                return true;
            }
            if (a == MotionEvent.ACTION_MOVE) {
                float gdx = event.getX() - swipeGraceDownX;
                float gdy = event.getY() - swipeGraceDownY;
                if (Math.abs(gdx) > dp(12) && Math.abs(gdx) > Math.abs(gdy) * 1.2f) {
                    boolean opposite = swipeGraceDir > 0 ? gdx > 0 : gdx < 0;
                    if (opposite) {
                        rewindSettledSwipe();
                    } else {
                        // 同方向再滑：先落实当前页，这一下不再翻页
                        swipeGrace = false;
                        handler.removeCallbacks(swipeCommitRunnable);
                        commitSettledSwipe();
                    }
                }
                return true;
            }
            return true;
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            cancelSwipeAnimation();
            swipeStartX = event.getX();
            swipeStartY = event.getY();
            swipeDragging = false;
            swipeAvailable = canSwipe();
            if (contentScroll != null) contentScroll.setTranslationX(0f);
            resetSwipePanes();
            if (swipeVelocity != null) swipeVelocity.recycle();
            swipeVelocity = VelocityTracker.obtain();
            swipeVelocity.addMovement(event);
        } else if (action == MotionEvent.ACTION_MOVE && contentScroll != null) {
            if (swipeVelocity != null) swipeVelocity.addMovement(event);
            float dx = event.getX() - swipeStartX;
            float dy = event.getY() - swipeStartY;
            if (!swipeDragging && swipeAvailable && Math.abs(dx) > dp(10) && Math.abs(dx) > Math.abs(dy) * 1.2f) {
                swipeDragging = true;
                contentScroll.requestDisallowInterceptTouchEvent(true);
                updateSwipePanes(dx < 0 ? 1 : -1);
            }
            if (swipeDragging) {
                applyDrag(dx);
                return true;
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            float velocityX = 0f;
            if (swipeVelocity != null) {
                swipeVelocity.computeCurrentVelocity(1000);
                velocityX = swipeVelocity.getXVelocity();
                swipeVelocity.recycle();
                swipeVelocity = null;
            }
            if (swipeDragging) {
                swipeDragging = false;
                settleSwipe(contentScroll == null ? 0f : contentScroll.getTranslationX(),
                    event.getX(), action == MotionEvent.ACTION_CANCEL, velocityX);
                return true;
            }
        }
        return super.dispatchTouchEvent(event);
    }

    /** 只有两个以上跟单员才有左右页可翻。 */
    private boolean canSwipe() {
        return Targets.load(getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE)).size() >= 2;
    }

    /** 拖动位移：前 42% 屏宽 1:1 跟手，之后用指数曲线逐渐加阻尼，越拖越沉。
     *  原来 55% 之后突然改成 0.4 倍，斜率在拐点处断掉，手上会觉得「突然被拉住」；
     *  指数曲线在拐点处斜率仍为 1，之后平滑衰减，松手前的阻尼是连续的。 */
    private float dragOffset(float dx) {
        int width = Math.max(1, screenWidth());
        float sign = dx < 0 ? -1f : 1f;
        float magnitude = Math.abs(dx);
        float knee = width * 0.42f;
        if (magnitude <= knee) return sign * magnitude;
        float span = width * 0.58f;
        float eased = knee + span * (1f - (float) Math.exp(-(magnitude - knee) / span));
        return sign * Math.min(eased, width);
    }

    private void applyDrag(float dx) {
        if (contentScroll == null) return;
        int width = Math.max(1, screenWidth());
        float offset = dragOffset(dx);
        int dir = offset < 0 ? 1 : -1;
        if (dir != swipeDir) {
            swipeDir = dir;
            updateSwipePanes(dir); // 同一次拖动里改了方向，也要先把另一侧画好
        }
        contentScroll.setTranslationX(offset);
        FrameLayout shown = offset < 0 ? swipeNext : swipePrev;
        FrameLayout hidden = offset < 0 ? swipePrev : swipeNext;
        if (shown != null) {
            // 同步纵向滚动位置：两页从同一个高度开始平移，中途才不会错位跳动。
            Object scrollTag = shown.getTag();
            if (scrollTag instanceof ScrollView && contentScroll != null) {
                ScrollView previewScroll = (ScrollView) scrollTag;
                if (previewScroll.getScrollY() != contentScroll.getScrollY()) {
                    previewScroll.scrollTo(0, contentScroll.getScrollY());
                }
            }
            // 下一页整页跟着走：和当前页同速，看上去就是下一页从边上被拉进来。
            shown.setTranslationX(offset + (offset < 0 ? width : -width));
            shown.setAlpha(1f);
        }
        if (hidden != null) {
            hidden.setTranslationX(hidden == swipePrev ? -width : width);
            hidden.setAlpha(0f);
        }
    }

    private void settleSwipe(float offset, float endX, boolean cancelled, float velocityX) {
        if (contentScroll == null) return;
        cancelSwipeAnimation();
        int width = Math.max(1, screenWidth());
        boolean forward = offset < 0;
        float travelled = Math.abs(endX - swipeStartX);
        // 方向感知的甩动：只有「朝翻页方向」的快速短甩才直接翻页；
        // 已经拖出一段又快速甩回原方向时，优先回弹，不把一次反悔手势误判成翻页。
        float dirVelocity = forward ? -velocityX : velocityX;
        boolean flingForward = dirVelocity > dp(170);
        boolean flingBack = dirVelocity < -dp(170);
        boolean commit;
        if (cancelled) {
            commit = false;
        } else if (flingBack && Math.abs(offset) < width * 0.45f) {
            commit = false;
        } else {
            commit = Math.abs(offset) > width * 0.20f
                || travelled > width * 0.24f
                || (flingForward && Math.abs(offset) > dp(10));
        }
        FrameLayout pane = forward ? swipeNext : swipePrev;
        FrameLayout other = forward ? swipePrev : swipeNext;
        if (pane == null) {
            contentScroll.setTranslationX(0f);
            resetSwipePanes();
            return;
        }
        final float start = contentScroll.getTranslationX();
        final float target = commit ? (forward ? -width : width) : 0f;
        final float paneRest = forward ? width : -width;
        final float otherRest = forward ? -width : width;
        // 阻尼手感：拖得越少，补完剩余距离需要的时间越长；拖到尾声则收得快。
        // 快速甩动再缩短一点，避免「甩了还要等动画」。插值器用先快后慢的 Bezier，
        // 没有回弹过冲，落定前有一段柔和的收尾，不会像原来 190ms 那样戛然而止。
        float fraction = Math.min(1f, Math.abs(offset) / width);
        float speed = Math.abs(velocityX);
        float duration;
        if (commit) {
            duration = 205f + (1f - fraction) * 115f;
            if (speed > dp(1200)) duration *= 0.82f;
            duration = Math.max(185f, Math.min(330f, duration));
        } else {
            duration = 180f + fraction * 100f;
            if (speed > dp(1200)) duration *= 0.88f;
            duration = Math.max(165f, Math.min(290f, duration));
        }
        ValueAnimator anim = ValueAnimator.ofFloat(start, target);
        anim.setDuration((long) duration);
        anim.setInterpolator(new PathInterpolator(0.18f, 0.86f, 0.26f, 1f));
        anim.addUpdateListener(a -> {
            float value = (Float) a.getAnimatedValue();
            contentScroll.setTranslationX(value);
            pane.setTranslationX(value + paneRest);
            pane.setAlpha(1f);
            if (other != null) {
                other.setAlpha(0f);
                other.setTranslationX(otherRest);
            }
        });
        anim.addListener(new AnimatorListenerAdapter() {
            private boolean cancelledAnim;
            @Override public void onAnimationCancel(Animator animation) {
                cancelledAnim = true;
            }
            @Override public void onAnimationEnd(Animator animation) {
                if (cancelledAnim) return;
                if (swipeAnimator == animation) swipeAnimator = null;
                if (commit) {
                    // 关键：动画最后一帧的值虽然到 -width、预览页刚好在 0，但 onAnimationEnd
                    // 是在同一帧 traversal 之前执行的。此处先把预览页钉在 0 并让它画出去，
                    // 真实页重建要等“可撤销窗口”结束——给用户留出马上滑回去的机会。
                    pane.setTranslationX(0f);
                    swipeSettling = true;
                    swipeGrace = true;
                    swipeGraceDir = forward ? 1 : -1;
                    swipeGracePane = pane;
                    swipeGraceOther = other;
                    swipeGracePaneRest = paneRest;
                    swipeGraceOtherRest = otherRest;
                    handler.removeCallbacks(swipeCommitRunnable);
                    handler.postDelayed(swipeCommitRunnable, 400);
                    handler.removeCallbacks(swipeSettleWatchdog);
                    handler.postDelayed(swipeSettleWatchdog, 3000);
                } else {
                    contentScroll.setTranslationX(0f);
                    pane.setAlpha(0f);
                    pane.setTranslationX(paneRest);
                    if (other != null) {
                        other.setAlpha(0f);
                        other.setTranslationX(otherRest);
                    }
                }
            }
        });
        swipeAnimator = anim;
        anim.start();
    }

    /** 撤销窗口结束：真正切到目标跟单员并重建真实页（预览页仍盖在屏幕上）。 */
    private void commitSettledSwipe() {
        if (!swipeSettling || swipeGracePane == null) return;
        final FrameLayout pane = swipeGracePane;
        final FrameLayout otherPane = swipeGraceOther;
        final float paneRest = swipeGracePaneRest;
        final float otherRest = swipeGraceOtherRest;
        final int delta = swipeGraceDir;
        handler.removeCallbacks(swipeSettleWatchdog);
        handler.postDelayed(swipeSettleWatchdog, 2000);
        pane.postOnAnimation(() -> {
            // 这一帧预览页仍在 0 位；重建真实页（可能几百毫秒），屏幕上是静止的预览页。
            cycleTarget(delta);
            contentScroll.scrollTo(0, 0);
            contentScroll.setTranslationX(0f);
            // 真实页已同位置准备好，同一帧撤预览页，肉眼看不到切换。
            pane.setAlpha(0f);
            pane.setTranslationX(paneRest);
            if (otherPane != null) {
                otherPane.setAlpha(0f);
                otherPane.setTranslationX(otherRest);
            }
            swipeSettling = false;
            swipeGracePane = null;
            swipeGraceOther = null;
            handler.removeCallbacks(swipeSettleWatchdog);
            schedulePrepareSwipePanes();
        });
    }

    /** 落定后马上反方向滑：不切跟单员，预览页原路滑回，旧页内容没动过，零重建。 */
    private void rewindSettledSwipe() {
        if (!swipeGrace || swipeGracePane == null) return;
        swipeGrace = false;
        handler.removeCallbacks(swipeCommitRunnable);
        handler.removeCallbacks(swipeSettleWatchdog);
        final FrameLayout pane = swipeGracePane;
        final FrameLayout otherPane = swipeGraceOther;
        final float paneRest = swipeGracePaneRest;
        final float otherRest = swipeGraceOtherRest;
        final float fromContent = contentScroll == null ? 0f : contentScroll.getTranslationX();
        final float fromPane = pane.getTranslationX();
        ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(200);
        anim.setInterpolator(new PathInterpolator(0.18f, 0.86f, 0.26f, 1f));
        anim.addUpdateListener(a -> {
            float t = (Float) a.getAnimatedValue();
            if (contentScroll != null) contentScroll.setTranslationX(fromContent * (1f - t));
            pane.setTranslationX(fromPane + (paneRest - fromPane) * t);
            pane.setAlpha(1f);
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (contentScroll != null) contentScroll.setTranslationX(0f);
                pane.setAlpha(0f);
                pane.setTranslationX(paneRest);
                if (otherPane != null) {
                    otherPane.setAlpha(0f);
                    otherPane.setTranslationX(otherRest);
                }
                swipeSettling = false;
                swipeGracePane = null;
                swipeGraceOther = null;
                if (swipeAnimator == animation) swipeAnimator = null;
                schedulePrepareSwipePanes();
            }
        });
        swipeAnimator = anim;
        anim.start();
    }

    private void resetSwipePanes() {
        int width = Math.max(1, screenWidth());
        if (swipePrev != null) {
            swipePrev.setTranslationX(-width);
            swipePrev.setAlpha(0f);
        }
        if (swipeNext != null) {
            swipeNext.setTranslationX(width);
            swipeNext.setAlpha(0f);
        }
    }

    private int currentTargetIndex(List<TargetItem> items) {
        SharedPreferences prefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
        TradeHistorySupport.Target current = TradeHistorySupport.Target.parse(CopyWatchService.savedInput(prefs));
        String identity = current == null ? "" : current.identity();
        for (int i = 0; i < items.size(); i++) if (items.get(i).identity().equals(identity)) return i;
        return 0;
    }

    private void updateSwipePanes(int dir) {
        swipeDir = dir;
        SharedPreferences prefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
        List<TargetItem> items = Targets.load(prefs);
        if (items.size() < 2) return;
        int index = currentTargetIndex(items);
        int nextIndex = ((index + dir) % items.size() + items.size()) % items.size();
        FrameLayout pane = dir > 0 ? swipeNext : swipePrev;
        FrameLayout other = dir > 0 ? swipePrev : swipeNext;
        if (pane == null) return;
        ensureSwipePane(pane, items.get(nextIndex), prefs);
        int width = Math.max(1, screenWidth());
        if (other != null) {
            other.setAlpha(0f);
            other.setTranslationX(other == swipePrev ? -width : width);
        }
        pane.setAlpha(1f);
        pane.setTranslationX(dir > 0 ? width : -width);
    }

    private void ensureSwipePane(FrameLayout pane, TargetItem item, SharedPreferences prefs) {
        if (pane == null) return;
        PreviewPage data = previewOf(item);
        String key = item.identity() + "@" + data.stamp;
        boolean same = pane.getChildCount() > 0 && key.equals(pane == swipePrev ? swipePrevKey : swipeNextKey);
        if (same) return;
        fillPreview(pane, item, prefs);
        if (pane == swipePrev) swipePrevKey = key; else swipeNextKey = key;
        int width = Math.max(1, screenWidth());
        pane.setAlpha(0f);
        pane.setTranslationX(pane == swipePrev ? -width : width);
    }

    private void schedulePrepareSwipePanes() {
        handler.removeCallbacks(prepareSwipeRunnable);
        handler.postDelayed(prepareSwipeRunnable, 120);
    }

    private final Runnable prepareSwipeRunnable = new Runnable() {
        @Override public void run() {
            if (swipeDragging || swipeAnimator != null || swipeSettling) return;
            prepareSwipePanes(getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE));
        }
    };

    /** 预先建好左右两页，手势中只做透明度/平移，避免在 ACTION_MOVE 里 addView 造成掉帧和闪屏。 */
    private void prepareSwipePanes(SharedPreferences prefs) {
        if (swipePrev == null || swipeNext == null) return;
        // 拖动中 / 翻页动画中绝对不要碰预览页：
        // 下面会把两个 pane 重置成 alpha=0、translation=±width，
        // 等于把已经拉进屏幕的下一页瞬间弹回原位 —— 用户看到的就是「那一块左右动一下」。
        // 服务每 400ms 广播一次，loadSavedState 每次都排这个任务，所以拖动时很容易踩上。
        if (swipeDragging || swipeAnimator != null || swipeSettling) return;
        List<TargetItem> items = Targets.load(prefs);
        int width = Math.max(1, screenWidth());
        if (items.size() < 2) {
            swipePrevKey = null;
            swipeNextKey = null;
            resetSwipePanes();
            return;
        }
        int index = currentTargetIndex(items);
        int count = items.size();
        TargetItem prev = items.get((index - 1 + count) % count);
        TargetItem next = items.get((index + 1) % count);
        ensureSwipePane(swipePrev, prev, prefs);
        ensureSwipePane(swipeNext, next, prefs);
        swipePrev.setAlpha(0f);
        swipePrev.setTranslationX(-width);
        swipeNext.setAlpha(0f);
        swipeNext.setTranslationX(width);
    }

    /** Keep already-built preview pages on the same insets as the real page.
     *  Without this, a status/navigation bar inset change leaves the preview 2dp
     *  off until it is rebuilt, which shows up as a jump when settling a swipe. */
    private void syncPreviewInsets(FrameLayout pane) {
        if (pane == null) return;
        Object tag = pane.getTag();
        if (!(tag instanceof ScrollView)) return;
        ScrollView previewScroll = (ScrollView) tag;
        if (previewScroll.getChildCount() == 0) return;
        View column = previewScroll.getChildAt(0);
        if (column == null) return;
        int left = column.getPaddingLeft();
        int right = column.getPaddingRight();
        // The inner page column always uses the 20dp Obsidian Mist margin;
        // only the system-bar insets vary.
        if (left != dp(20) || right != dp(20)) {
            left = dp(20);
            right = dp(20);
        }
        column.setPadding(left, dp(20) + insetTop, right, insetBottom + dp(86));
    }

    private FrameLayout buildSwipePane() {
        FrameLayout pane = new FrameLayout(this);
        pane.setBackground(Miuix.haze(this));
        pane.setAlpha(0f);
        // 预览页永远是整屏大小的背景板，内容不足一屏时也不会露出底下的黑。
        pane.setClipChildren(false);
        return pane;
    }

    /** 预览页：照真实页面的结构画一遍相邻跟单员的内容，拖出来看到的就是下一页本身。 */
    private void fillPreview(FrameLayout pane, TargetItem item, SharedPreferences prefs) {
        pane.removeAllViews();
        PreviewPage data = previewOf(item);
        long now = System.currentTimeMillis();
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        // 与真实页面同一套内边距，翻页时两页高度才对得上，不会一个长一个短。
        column.setBackgroundColor(Color.TRANSPARENT);
        column.setPadding(dp(20), dp(20) + insetTop, dp(20), insetBottom + dp(86));

        boolean active = prefs.getBoolean("active", false);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("跟单提醒", 22, INK);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout headerRight = new LinearLayout(this);
        headerRight.setOrientation(LinearLayout.HORIZONTAL);
        headerRight.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        // 和主页面用同一套语义色，否则左右滑动时这块会从绿变蓝。
        // 字号与内边距必须和主页面那个药丸一模一样：差 1sp 滑动时就能看出「突然变大」。
        TextView modePill = text(modeText(prefs, active), 11,
            active ? Miuix.primary() : Miuix.onSecondaryVariant());
        modePill.setGravity(Gravity.CENTER);
        modePill.setPadding(dp(12), dp(6), dp(12), dp(6));
        modePill.setMinHeight(dp(30));
        modePill.setMinWidth(dp(64));
        modePill.setBackground(fill(active ? Miuix.tertiaryContainer() : Miuix.secondaryVariant(), 999));
        headerRight.addView(modePill, new LinearLayout.LayoutParams(-2, -2));
        String latency = latencyValue(prefs);
        TextView latencyPreview = text(latency, 10, latencyColor(prefs));
        latencyPreview.setSingleLine(true);
        latencyPreview.setGravity(Gravity.CENTER);
        latencyPreview.setPadding(dp(4), 0, dp(4), 0);
        latencyPreview.setVisibility(latency.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        LinearLayout.LayoutParams latencyParams = new LinearLayout.LayoutParams(-2, -2);
        latencyParams.leftMargin = dp(4);
        headerRight.addView(latencyPreview, latencyParams);
        header.addView(headerRight, new LinearLayout.LayoutParams(-2, -2));
        column.addView(header, params(-1, -2));

        // chips 里高亮的是被预览的跟单员；预览页不接点击，切过去之后用的是真实页面的 chips。
        HorizontalScrollView chipScroll = new HorizontalScrollView(this);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setClipToPadding(false);
        chipScroll.setFillViewport(true);
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setGravity(Gravity.CENTER_VERTICAL);
        chipScroll.addView(chips, new FrameLayout.LayoutParams(-1, -2));
        for (TargetItem other : Targets.load(prefs)) {
            boolean selected = other.identity().equals(item.identity());
            String name = other.remark == null || other.remark.isEmpty()
                ? "#" + (other.id.length() > 6 ? other.id.substring(other.id.length() - 6) : other.id)
                : other.remark;
            TextView chip = text(name, CHIP_FULL_SP, selected ? INK : INK2);
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            chip.setPadding(dp(14), dp(8), dp(14), dp(8));
            chip.setBackground(fill(selected ? PRIMARY_SOFT : CARD, 999));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = dp(7);
            chips.addView(chip, lp);
        }
        // 与监控页一致：末尾同样跟一个「＋」占位（预览不接点击），自适应排布后宽度才对得上。
        TextView addPreview = text("＋", 16, PRIMARY);
        addPreview.setTypeface(Typeface.DEFAULT_BOLD);
        addPreview.setGravity(Gravity.CENTER);
        addPreview.setSingleLine(true);
        addPreview.setPadding(dp(14), dp(8), dp(14), dp(8));
        addPreview.setBackground(fill(PRIMARY_SOFT, 999));
        chips.addView(addPreview, new LinearLayout.LayoutParams(-2, -2));
        layoutChipsEvenly(chipScroll, chips);
        LinearLayout.LayoutParams chipParams = params(-1, -2);
        chipParams.topMargin = dp(9);
        column.addView(chipScroll, chipParams);

        LinearLayout board = new LinearLayout(this);
        board.setOrientation(LinearLayout.VERTICAL);
        board.setBackground(heroCardBg());
        // 与主页面 summaryBoard 完全一致：差 1~2dp 的高度，滑动时整块就会上下跳。
        board.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout.LayoutParams boardParams = params(-1, -2);
        boardParams.topMargin = dp(14);
        column.addView(board, boardParams);
        renderSummaryInto(board, data.rows);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams titleParams = params(-1, -2);
        titleParams.topMargin = dp(18);
        column.addView(titleRow, titleParams);
        TextView section = text("仓位", 17, INK);
        section.setTypeface(Typeface.DEFAULT_BOLD);
        titleRow.addView(section, new LinearLayout.LayoutParams(0, -2, 1));

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams listParams = params(-1, -2);
        listParams.topMargin = dp(10);
        column.addView(list, listParams);
        List<RoundBook.Round> live = new ArrayList<>();
        List<RoundBook.Round> done = new ArrayList<>();
        for (RoundBook.Round round : data.rounds) {
            if (round.status == RoundBook.Round.OPEN || round.status == RoundBook.Round.PARTIAL) live.add(round);
            else done.add(round);
        }
        SimpleDateFormat clock = new SimpleDateFormat("HH:mm:ss", Locale.SIMPLIFIED_CHINESE);
        // 预览页要盖满一屏，落位时下面才不会突然冒出一堆卡片（那一冒就是「闪一下」）。
        final int capacity = 14;
        int shown = 0;
        if (!live.isEmpty()) {
            LinearLayout.LayoutParams headParams = params(-1, -2);
            headParams.bottomMargin = dp(7);
            list.addView(sectionHead("当前持仓", live.size(), GREEN), headParams);
            for (int i = 0; i < live.size() && shown < capacity; i++) {
                LinearLayout.LayoutParams lp = params(-1, -2);
                lp.bottomMargin = dp(6);
                list.addView(previewLiveCard(live.get(i), clock, now), lp);
                shown++;
            }
        }
        if (!done.isEmpty() && shown < capacity) {
            LinearLayout.LayoutParams headParams = params(-1, -2);
            headParams.topMargin = live.isEmpty() ? 0 : dp(12);
            headParams.bottomMargin = dp(7);
            list.addView(sectionHead("已平仓", done.size(), FAINT), headParams);
            String lastDay = "";
            for (int i = 0; i < done.size() && shown < capacity; i++) {
                RoundBook.Round round = done.get(i);
                long at = round.lastAction();
                String day = dayKey(at);
                if (!day.equals(lastDay)) {
                    lastDay = day;
                    LinearLayout.LayoutParams dividerParams = params(-1, -2);
                    dividerParams.topMargin = i == 0 ? 0 : dp(4);
                    dividerParams.bottomMargin = dp(7);
                    list.addView(dayDivider(at), dividerParams);
                }
                LinearLayout.LayoutParams lp = params(-1, -2);
                lp.bottomMargin = dp(6);
                list.addView(roundCard(round, clock, now), lp);
                shown++;
            }
        }
        if (shown == 0) {
            TextView empty = text("还没有拉到公开成交", 14, MUTED);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(16), dp(26), dp(16), dp(26));
            empty.setBackground(cardBg());
            list.addView(empty, params(-1, -2));
        }
        // 预览页必须和主页面同构：外层一个占满整屏的 ScrollView（-1, -1），
        // 内容才有同样的滚动范围与高度。之前直接把 -2 高的 column 放进 pane，
        // 内容一多预览页就比当前页长，平移时下半截对不上。
        ScrollView previewScroll = new ScrollView(this);
        previewScroll.setFillViewport(true);
        previewScroll.setClipToPadding(false);
        previewScroll.setBackgroundColor(Color.TRANSPARENT);
        previewScroll.setVerticalScrollBarEnabled(false);
        previewScroll.addView(column);
        // 记在 tag 上：滑动开始时要让预览页对齐当前页的滚动位置，
        // 否则当前页滚到中间、预览页还在顶部，横滑时中间那块就会上下错位。
        pane.setTag(previewScroll);
        pane.addView(previewScroll, new FrameLayout.LayoutParams(-1, -1));
    }

    /** 预览页数据：官方已平仓仓位优先，和当前页完全同一套口径。 */
    private PreviewPage previewOf(TargetItem item) {
        long now = System.currentTimeMillis();
        PreviewPage cached = previewPages.get(item.identity());
        if (cached != null && now - cached.stamp < 60_000L) return cached;
        SharedPreferences prefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
        List<TradeHistorySupport.Trade> archived =
            TradeArchive.load(CopyWatchService.archiveDir(this), item.identity());
        TradeHistorySupport.History snapshot = CopyWatchService.savedHistory(prefs, item.identity(), now);
        List<TradeHistorySupport.Trade> listed = archived.isEmpty() ? snapshot.trades : archived;
        List<RoundBook.Round> rounds = RoundBook.compute(listed);
        List<RoundBook.Round> official =
            PositionHistory.parse(PositionHistory.load(positionsDir(), item.identity()));
        if (!official.isEmpty()) rounds = mergeOfficial(official, rounds);
        PreviewPage page = new PreviewPage();
        page.rounds = rounds;
        page.rows = listed;
        page.stamp = now;
        previewPages.put(item.identity(), page);
        return page;
    }

    /** 先在后台把各跟单员的预览页算好，第一次拖动就不用等解析档案。 */
    private void prefetchPreviews() {
        long now = System.currentTimeMillis();
        if (now - previewPrefetchAt < 30_000L) return;
        previewPrefetchAt = now;
        new Thread(() -> {
            try {
                List<TargetItem> items = Targets.load(getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE));
                for (TargetItem item : items) previewOf(item);
            } catch (Exception ignored) {
            }
        }, "preview-prefetch").start();
    }

    private void cycleTarget(int delta) {
        SharedPreferences prefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
        List<TargetItem> items = Targets.load(prefs);
        if (items.size() < 2) return;
        TradeHistorySupport.Target current = TradeHistorySupport.Target.parse(CopyWatchService.savedInput(prefs));
        String identity = current == null ? "" : current.identity();
        int index = 0;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).identity().equals(identity)) { index = i; break; }
        }
        int next = ((index + delta) % items.size() + items.size()) % items.size();
        switchTarget(items.get(next));
    }

    private void switchTarget(TargetItem item) {
        SharedPreferences prefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
        if (address != null) {
            address.setText(item.input);
            address.clearFocus();
        }
        prefs.edit().putString(CopyWatchService.EXTRA_TARGET, item.input).putString("uid", item.id).apply();
        displayLimit = 50;
        // 这里只是切换查看谁，后台仍在同时监控所有已添加的跟单员。
        // 只刷新 chips 选中态和状态条，不整页 loadSavedState：整页重建会把滚动位置弹回去，
        // 看起来就是点一下屏幕动一下。成交列表等服务广播带着新数据回来时再重建。
        renderChips(prefs);
        refreshFollowBar();
    }

    /** 输入卡主按钮：粘贴编号后一键进入监控清单；备注是必填，确认后才算添加完成。 */
    private void addCurrentTarget(SharedPreferences prefs) {
        String raw = address.getText().toString().trim();
        TradeHistorySupport.Target target = TradeHistorySupport.Target.parse(raw);
        if (target == null) {
            Toast.makeText(this, "请先粘贴跟单链接或编号", Toast.LENGTH_LONG).show();
            if (inputCardView != null) inputCardView.setVisibility(View.VISIBLE);
            address.requestFocus();
            return;
        }
        TargetItem existing = Targets.find(Targets.load(prefs), target.identity());
        if (existing != null) {
            // 已在清单里：切换查看并把后台监控打开，不重复添加。
            prefs.edit().putString(CopyWatchService.EXTRA_TARGET, target.input).putString("uid", target.id)
                .putBoolean("active", true).apply();
            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(address.getWindowToken(), 0);
            if (inputCardView != null) inputCardView.setVisibility(View.GONE);
            displayLimit = 50;
            sendServiceCommand(CopyWatchService.ACTION_START, target.input);
            loadSavedState();
            Toast.makeText(this, "已在监控清单 · 正在查看 " + existing.label(), Toast.LENGTH_SHORT).show();
            return;
        }
        showAddTargetDialog(prefs, target);
    }

    /** 新增跟单员：必须先填备注并确认，才算添加完成；取消则不添加。 */
    private void showAddTargetDialog(final SharedPreferences prefs, final TradeHistorySupport.Target target) {
        final TargetItem existing = Targets.find(Targets.load(prefs), target.identity());

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Color.TRANSPARENT);
        panel.setPadding(dp(20), dp(18), dp(20), dp(16));
        TextView title = text("添加跟单员", 20, INK);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        panel.addView(title, params(-1, -2));
        LinearLayout.LayoutParams space = params(-1, -2); space.topMargin = dp(4);
        panel.addView(text("编号 " + target.id, 12, FAINT), space);

        TextView label = text("备注（必填）", 12, MUTED);
        space = params(-1, -2); space.topMargin = dp(14);
        panel.addView(label, space);
        final EditText remark = new EditText(this);
        remark.setSingleLine(true);
        remark.setHint("例如 老王、主力A");
        remark.setHintTextColor(FAINT);
        remark.setText(existing == null ? "" : existing.remark);
        remark.setTextSize(15);
        remark.setTextColor(INK);
        remark.setGravity(Gravity.CENTER_VERTICAL);
        remark.setBackground(fill(FIELD, 14));
        remark.setPadding(dp(14), 0, dp(14), 0);
        remark.setSelection(remark.getText().length());
        space = params(-1, 48); space.topMargin = dp(6);
        panel.addView(remark, space);
        space = params(-1, -2); space.topMargin = dp(8);
        panel.addView(text("备注会显示在顶部快捷切换里，点一下就能切到这个跟单员。", 11, FAINT), space);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        space = params(-1, -2); space.topMargin = dp(16);
        panel.addView(buttons, space);
        TextView cancel = action("取消", SOFT, INK2);
        buttons.addView(cancel, new LinearLayout.LayoutParams(0, dp(44), 1));
        TextView ok = action("完成添加", PRIMARY, ON_PRIMARY);
        LinearLayout.LayoutParams okParams = new LinearLayout.LayoutParams(0, dp(44), 1);
        okParams.leftMargin = dp(10);
        buttons.addView(ok, okParams);

        final AlertDialog dialog = dialog(panel);
        cancel.setOnClickListener(v -> dialog.dismiss());
        ok.setOnClickListener(v -> {
            String value = TargetItem.safeRemark(remark.getText().toString());
            if (value.isEmpty()) {
                Toast.makeText(this, "请先填一个备注名，再完成添加", Toast.LENGTH_SHORT).show();
                remark.requestFocus();
                return;
            }
            Targets.upsert(prefs, target, value);
            if (!target.input.equals(address.getText().toString().trim())) address.setText(target.input);
            prefs.edit().putString(CopyWatchService.EXTRA_TARGET, target.input).putString("uid", target.id)
                .putBoolean("active", true).apply();
            dialog.dismiss();
            displayLimit = 50;
            if (inputCardView != null) inputCardView.setVisibility(View.GONE);
            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(address.getWindowToken(), 0);
            // 绑定即开始后台监控：不用再手动点开始，关掉界面也会继续拉取并推送。
            sendServiceCommand(CopyWatchService.ACTION_START, target.input);
            loadSavedState();
            Toast.makeText(this, "已添加 " + value + " · 已加入后台监控", Toast.LENGTH_SHORT).show();
        });
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);
        openFade(dialog);
        // openFade 会把 OnDismissListener 设成只清 liveDialogs；这里接上：点空白/返回取消时也收起键盘。
        dialog.setOnDismissListener(d -> {
            liveDialogs.remove(d);
            InputMethodManager keyboard = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (keyboard != null && address != null) {
                android.os.IBinder token = address.getWindowToken();
                if (token == null && getWindow() != null) token = getWindow().getDecorView().getWindowToken();
                if (token != null) keyboard.hideSoftInputFromWindow(token, 0);
            }
        });
        remark.requestFocus();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
    }

    private void showTargetDialog(final TargetItem item) {
        final SharedPreferences prefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Color.TRANSPARENT);
        panel.setPadding(dp(20), dp(18), dp(20), dp(16));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        panel.addView(head, params(-1, -2));
        TextView title = text("跟单员设置", 20, INK);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView remove = action("删除", RED_BG, RED);
        remove.setTextSize(12);
        remove.setPadding(dp(14), dp(7), dp(14), dp(7));
        head.addView(remove, new LinearLayout.LayoutParams(-2, -2));

        LinearLayout.LayoutParams space = params(-1, -2); space.topMargin = dp(4);
        panel.addView(text("编号 " + item.id, 12, FAINT), space);

        TextView label = text("备注", 12, MUTED);
        space = params(-1, -2); space.topMargin = dp(14);
        panel.addView(label, space);
        final EditText remark = new EditText(this);
        remark.setSingleLine(true);
        remark.setHint("例如 老王");
        remark.setHintTextColor(FAINT);
        remark.setText(item.remark);
        remark.setTextSize(15);
        remark.setTextColor(INK);
        remark.setGravity(Gravity.CENTER_VERTICAL);
        remark.setBackground(fill(FIELD, 14));
        remark.setPadding(dp(14), 0, dp(14), 0);
        remark.setSelection(remark.getText().length());
        space = params(-1, 48); space.topMargin = dp(6);
        panel.addView(remark, space);

        // 自动跟随：每一位单独开关，比例按「他的名义仓位 × N%」折算，默认关闭。
        LinearLayout followCard = new LinearLayout(this);
        followCard.setOrientation(LinearLayout.VERTICAL);
        followCard.setBackground(fill(FIELD, 14));
        followCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams followParams = params(-1, -2); followParams.topMargin = dp(12);
        panel.addView(followCard, followParams);

        final CheckBox followBox = new CheckBox(this);
        followBox.setText("自动跟随他下单");
        followBox.setTextSize(14);
        followBox.setTextColor(INK);
        followBox.setChecked(item.follow);
        followCard.addView(followBox, params(-1, -2));

        LinearLayout.LayoutParams followHint = params(-1, -2); followHint.topMargin = dp(2);
        followCard.addView(text("固定金额模式：每单都开填写的金额，杠杆由保证金换算并按币种自动设置；需要先在底部「跟单」页填好 API Key。", 11, MUTED), followHint);

        final LinearLayout ratioArea = new LinearLayout(this);
        ratioArea.setOrientation(LinearLayout.VERTICAL);

        LinearLayout ratioRow = new LinearLayout(this);
        ratioRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ratioRowParams = params(-1, -2); ratioRowParams.topMargin = dp(8);
        ratioArea.addView(ratioRow, ratioRowParams);
        ratioRow.addView(text("跟随比例", 12, MUTED), new LinearLayout.LayoutParams(-2, -2));
        final EditText ratioInput = new EditText(this);
        ratioInput.setSingleLine(true);
        ratioInput.setTextSize(15);
        ratioInput.setTextColor(INK);
        ratioInput.setGravity(Gravity.CENTER_VERTICAL);
        ratioInput.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        ratioInput.setBackground(fill(FIELD, 14));
        ratioInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        ratioInput.setText(String.valueOf(Math.max(1, Math.round(item.ratio * 100))));
        LinearLayout.LayoutParams ratioInputParams = new LinearLayout.LayoutParams(0, dp(44), 1);
        ratioInputParams.leftMargin = dp(10);
        ratioRow.addView(ratioInput, ratioInputParams);
        LinearLayout.LayoutParams percentParams = new LinearLayout.LayoutParams(-2, -2);
        percentParams.leftMargin = dp(6);
        ratioRow.addView(text("%", 13, MUTED), percentParams);

        LinearLayout chips = new LinearLayout(this);
        LinearLayout.LayoutParams chipsParams = params(-1, -2); chipsParams.topMargin = dp(8);
        ratioArea.addView(chips, chipsParams);
        for (int percent : new int[] { 5, 10, 25, 50, 100 }) {
            final int value = percent;
            TextView chip = action(percent + "%", SOFT, INK2);
            chip.setTextSize(11);
            chip.setPadding(dp(10), dp(6), dp(10), dp(6));
            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(0, -2, 1);
            chipParams.rightMargin = dp(6);
            chips.addView(chip, chipParams);
            chip.setOnClickListener(v -> ratioInput.setText(String.valueOf(value)));
        }

        // 比例输入已隐藏：固定金额模式不需要它（不再把 ratioArea 加进界面）。

        final CheckBox fixedBox = new CheckBox(this);
        fixedBox.setText("固定每单金额");
        fixedBox.setTextSize(14);
        fixedBox.setTextColor(INK);
        fixedBox.setChecked(item.fixedValid());
        LinearLayout.LayoutParams fixedBoxParams = params(-1, -2);
        fixedBoxParams.topMargin = dp(6);
        followCard.addView(fixedBox, fixedBoxParams);

        final LinearLayout fixedArea = new LinearLayout(this);
        fixedArea.setOrientation(LinearLayout.VERTICAL);

        LinearLayout fixedRow1 = new LinearLayout(this);
        fixedRow1.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams fixedRow1Params = params(-1, -2);
        fixedRow1Params.topMargin = dp(8);
        fixedArea.addView(fixedRow1, fixedRow1Params);
        fixedRow1.addView(text("每单开仓金额", 12, MUTED), new LinearLayout.LayoutParams(-2, -2));
        final EditText fixedInput = new EditText(this);
        fixedInput.setSingleLine(true);
        fixedInput.setHint("150");
        fixedInput.setHintTextColor(FAINT);
        fixedInput.setTextSize(15);
        fixedInput.setTextColor(INK);
        fixedInput.setGravity(Gravity.CENTER_VERTICAL);
        fixedInput.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        fixedInput.setBackground(fill(FIELD, 14));
        fixedInput.setPadding(dp(12), dp(8), dp(12), dp(8));
        if (item.fixedUsd > 0) fixedInput.setText(TargetItem.num(item.fixedUsd));
        LinearLayout.LayoutParams fixedInputParams = new LinearLayout.LayoutParams(0, dp(44), 1);
        fixedInputParams.leftMargin = dp(10);
        fixedRow1.addView(fixedInput, fixedInputParams);
        LinearLayout.LayoutParams unitParams = new LinearLayout.LayoutParams(-2, -2);
        unitParams.leftMargin = dp(6);
        fixedRow1.addView(text("USDT", 12, MUTED), unitParams);

        LinearLayout fixedRow2 = new LinearLayout(this);
        fixedRow2.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams fixedRow2Params = params(-1, -2);
        fixedRow2Params.topMargin = dp(6);
        fixedArea.addView(fixedRow2, fixedRow2Params);
        fixedRow2.addView(text("愿付保证金", 12, MUTED), new LinearLayout.LayoutParams(-2, -2));
        final EditText marginInput = new EditText(this);
        marginInput.setSingleLine(true);
        marginInput.setHint("15");
        marginInput.setHintTextColor(FAINT);
        marginInput.setTextSize(15);
        marginInput.setTextColor(INK);
        marginInput.setGravity(Gravity.CENTER_VERTICAL);
        marginInput.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        marginInput.setBackground(fill(FIELD, 14));
        marginInput.setPadding(dp(12), dp(8), dp(12), dp(8));
        if (item.marginUsd > 0) marginInput.setText(TargetItem.num(item.marginUsd));
        LinearLayout.LayoutParams marginInputParams = new LinearLayout.LayoutParams(0, dp(44), 1);
        marginInputParams.leftMargin = dp(10);
        fixedRow2.addView(marginInput, marginInputParams);
        LinearLayout.LayoutParams unitParams2 = new LinearLayout.LayoutParams(-2, -2);
        unitParams2.leftMargin = dp(6);
        fixedRow2.addView(text("USDT", 12, MUTED), unitParams2);

        final TextView fixedCalc = text("", 12, PRIMARY);
        LinearLayout.LayoutParams calcParams = params(-1, -2);
        calcParams.topMargin = dp(8);
        fixedArea.addView(fixedCalc, calcParams);

        final CheckBox applyAll = new CheckBox(this);
        applyAll.setText("同时应用到全部跟单员");
        applyAll.setTextSize(13);
        applyAll.setTextColor(INK2);
        fixedArea.addView(applyAll, params(-1, -2));
        followCard.addView(fixedArea, params(-1, -2));

        final Runnable updateFixedCalc = new Runnable() {
            @Override public void run() {
                try {
                    double usd = Double.parseDouble(fixedInput.getText().toString().trim());
                    double margin = Double.parseDouble(marginInput.getText().toString().trim());
                    int lev = TargetItem.leverageFor(usd, margin);
                    if (lev <= 0) {
                        fixedCalc.setText("填每单开仓金额和保证金，自动换算杠杆");
                        fixedCalc.setTextColor(MUTED);
                    } else {
                        fixedCalc.setText("→ " + lev + "× 杠杆 · 实际占用保证金约 "
                            + TargetItem.num(usd / lev) + "U（另加手续费）");
                        fixedCalc.setTextColor(PRIMARY);
                    }
                } catch (Exception invalid) {
                    fixedCalc.setText("填每单开仓金额和保证金，自动换算杠杆");
                    fixedCalc.setTextColor(MUTED);
                }
            }
        };
        final Runnable refreshFixedVisibility = new Runnable() {
            @Override public void run() {
                boolean on = fixedBox.isChecked();
                ratioArea.setVisibility(on ? View.GONE : View.VISIBLE);
                fixedArea.setVisibility(on ? View.VISIBLE : View.GONE);
                if (on) updateFixedCalc.run();
            }
        };
        fixedBox.setOnClickListener(v -> {
            refreshFixedVisibility.run();
            updateFixedCalc.run();
        });
        refreshFixedVisibility.run();

        LinearLayout buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        space = params(-1, -2); space.topMargin = dp(16);
        panel.addView(buttons, space);
        TextView cancel = action("取消", SOFT, INK2);
        buttons.addView(cancel, new LinearLayout.LayoutParams(0, dp(44), 1));
        TextView save = action("保存", PRIMARY, ON_PRIMARY);
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(0, dp(44), 1);
        saveParams.leftMargin = dp(10);
        buttons.addView(save, saveParams);

        ScrollView targetScroll = new ScrollView(this);
        targetScroll.setFillViewport(false);
        targetScroll.addView(panel);
        final AlertDialog dialog = new AlertDialog.Builder(this).setView(targetScroll).create();
        remove.setOnClickListener(v -> {
            dialog.dismiss();
            Targets.remove(prefs, item.identity());
            loadSavedState();
        });
        cancel.setOnClickListener(v -> dialog.dismiss());
        save.setOnClickListener(v -> {
            List<TargetItem> items = Targets.load(prefs);
            TargetItem found = Targets.find(items, item.identity());
            if (found != null) {
                found.remark = TargetItem.safeRemark(remark.getText().toString());
                double percentValue;
                try {
                    percentValue = Double.parseDouble(ratioInput.getText().toString().trim());
                } catch (NumberFormatException invalid) {
                    percentValue = 10;
                }
                found.follow = followBox.isChecked();
                found.ratio = TargetItem.clampRatio(percentValue / 100.0);
                boolean useFixed = fixedBox.isChecked();
                double fixedUsd = 0;
                double marginUsd = 0;
                if (useFixed) {
                    try {
                        fixedUsd = Double.parseDouble(fixedInput.getText().toString().trim());
                        marginUsd = Double.parseDouble(marginInput.getText().toString().trim());
                    } catch (NumberFormatException invalid) {
                        Toast.makeText(MainActivity.this, "请填写每单开仓金额和保证金", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (fixedUsd < TargetItem.MIN_FIXED_USD) {
                        Toast.makeText(MainActivity.this, "每单开仓金额至少 "
                            + TargetItem.num(TargetItem.MIN_FIXED_USD) + " USDT", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (marginUsd <= 0) {
                        Toast.makeText(MainActivity.this, "请填写保证金", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    double rawLev = fixedUsd / marginUsd;
                    if (rawLev < 1.0) {
                        Toast.makeText(MainActivity.this, "保证金不能高于每单开仓金额（至少 1×）",
                            Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (rawLev > TargetItem.MAX_LEVERAGE + 0.000001) {
                        Toast.makeText(MainActivity.this, "最高 " + TargetItem.MAX_LEVERAGE
                            + "×：每单 " + TargetItem.num(fixedUsd) + "U 的保证金不能低于 "
                            + TargetItem.num(fixedUsd / TargetItem.MAX_LEVERAGE) + "U", Toast.LENGTH_LONG).show();
                        return;
                    }
                    found.fixed = true;
                    found.fixedUsd = fixedUsd;
                    found.marginUsd = marginUsd;
                } else {
                    found.fixed = false;
                }
                boolean applyToAll = useFixed && applyAll.isChecked();
                if (applyToAll) {
                    int count = 0;
                    for (TargetItem one : items) {
                        if (one == found) continue;
                        one.fixed = true;
                        one.fixedUsd = fixedUsd;
                        one.marginUsd = marginUsd;
                        count++;
                    }
                    Toast.makeText(MainActivity.this, "已套用到全部跟单员（共 " + (count + 1) + " 位）",
                        Toast.LENGTH_SHORT).show();
                }
                Targets.save(prefs, items);
            }
            dialog.dismiss();
            loadSavedState();
        });
        openFade(dialog);
    }

    /** 设置：外观、网络、通知、说明都收在这里，主界面不再放按钮条。 */
    private void showSettingsDialog() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setBackgroundColor(Color.TRANSPARENT);
        panel.setPadding(dp(20), dp(18), dp(20), dp(16));
        TextView title = text("设置", 20, INK);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        panel.addView(title, params(-1, -2));
        LinearLayout.LayoutParams space = params(-1, -2); space.topMargin = dp(4);
        TextView subtitle = text("跟单提醒 · 只显示这一份", 11, FAINT);
        subtitle.setGravity(Gravity.CENTER);
        panel.addView(subtitle, space);

        final AlertDialog dialog = dialog(panel);
        final boolean delistOn = DelistWatch.enabled(this);
        String[][] entries = {
            { "下架公告博弈", delistOn
                ? "已开启 · 每笔 " + DelistWatch.money(DelistWatch.notional(this)) + "U · "
                    + DelistWatch.leverage(this) + "× 做空"
                : "币安公告一下架就固定倍数做空 · 未开启" },
            { "外观", "跟随系统 / 浅色 / 深色" },
            { "云同步 · 换机迁移", "登录后本机改动立即上传，另一台手机自动更新" },
        };
        for (int i = 0; i < entries.length; i++) {
            final int which = i;
            if (i > 0) panel.addView(settingsDivider());
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setGravity(Gravity.CENTER);
            row.setPadding(dp(16), dp(13), dp(16), dp(13));
            row.setClickable(true);
            LinearLayout.LayoutParams rowParams = params(-1, -2);
            rowParams.topMargin = dp(8);
            panel.addView(row, rowParams);
            TextView name = text(entries[i][0], 14, INK);
            name.setGravity(Gravity.CENTER);
            row.addView(name, params(-1, -2));
            LinearLayout.LayoutParams descParams = params(-1, -2);
            descParams.topMargin = dp(3);
            TextView desc = text(entries[i][1], 11, MUTED);
            desc.setGravity(Gravity.CENTER);
            row.addView(desc, descParams);
            row.setOnClickListener(v -> {
                dialog.dismiss();
                if (which == 0) showDelistDialog(this::showSettingsDialog);
                else if (which == 1) showAppearanceDialog(this::showSettingsDialog);
                else showCloudBackupDialog(this::showSettingsDialog);
            });
        }
        // 自动跟单账户已经搬到「跟单」页；刷新率诊断行保持不显示。
        openFade(dialog);
    }

    /**
     * 下架公告博弈：独立开关、每笔金额、固定倍数，以及能回看的「公告记录」。
     * 记录来自 DelistWatch 本地索引；「立即检查一次」会实时读币安「下架讯息」分类。
     */
    private void showDelistDialog(final Runnable back) {
        final SharedPreferences prefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setBackgroundColor(Color.TRANSPARENT);
        panel.setPadding(dp(20), dp(18), dp(20), dp(16));

        TextView title = text("下架公告博弈", 20, INK);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        panel.addView(title, params(-1, -2));
        LinearLayout.LayoutParams subParams = params(-1, -2); subParams.topMargin = dp(4);
        TextView subtitle = text("币安一下架就固定倍数做空 · 专属通知与提示音", 11, MUTED);
        subtitle.setGravity(Gravity.CENTER);
        panel.addView(subtitle, subParams);

        LinearLayout switchCard = new LinearLayout(this);
        switchCard.setOrientation(LinearLayout.VERTICAL);
        switchCard.setBackground(fill(FIELD, 14));
        switchCard.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout.LayoutParams switchParams = params(-1, -2); switchParams.topMargin = dp(12);
        panel.addView(switchCard, switchParams);

        final CheckBox enabledBox = new CheckBox(this);
        enabledBox.setText("开启下架公告博弈");
        enabledBox.setTextSize(14);
        enabledBox.setTextColor(INK);
        enabledBox.setChecked(DelistWatch.enabled(this));
        switchCard.addView(enabledBox, params(-1, -2));
        LinearLayout.LayoutParams switchHintParams = params(-1, -2); switchHintParams.topMargin = dp(2);
        TextView switchHint = text("只做空、只市价；每 15 秒扫一次公告，「合约将下架多个永续合约」这类预告也会读正文抽出币种立刻开空（比正式下架公告早一天）。首次开启只记基线，不追历史公告。", 11, MUTED);
        switchHint.setGravity(Gravity.CENTER);
        switchCard.addView(switchHint, switchHintParams);

        LinearLayout configCard = new LinearLayout(this);
        configCard.setOrientation(LinearLayout.VERTICAL);
        configCard.setBackground(fill(FIELD, 14));
        configCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams configParams = params(-1, -2); configParams.topMargin = dp(10);
        panel.addView(configCard, configParams);

        LinearLayout amountRow = new LinearLayout(this);
        amountRow.setGravity(Gravity.CENTER_VERTICAL);
        configCard.addView(amountRow, params(-1, -2));
        amountRow.addView(text("每笔金额", 12, MUTED), new LinearLayout.LayoutParams(-2, -2));
        final EditText amountInput = new EditText(this);
        amountInput.setSingleLine(true);
        amountInput.setTextSize(15);
        amountInput.setTextColor(INK);
        amountInput.setGravity(Gravity.CENTER_VERTICAL);
        amountInput.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        amountInput.setBackground(fill(FIELD, 14));
        amountInput.setPadding(dp(12), dp(8), dp(12), dp(8));
        amountInput.setText(numOf(DelistWatch.notional(this), 2));
        LinearLayout.LayoutParams amountParams = new LinearLayout.LayoutParams(0, dp(44), 1);
        amountParams.leftMargin = dp(10);
        amountRow.addView(amountInput, amountParams);
        LinearLayout.LayoutParams amountUnitParams = new LinearLayout.LayoutParams(-2, -2);
        amountUnitParams.leftMargin = dp(6);
        amountRow.addView(text("USDT", 12, MUTED), amountUnitParams);

        LinearLayout leverageRow = new LinearLayout(this);
        leverageRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams leverageRowParams = params(-1, -2); leverageRowParams.topMargin = dp(8);
        configCard.addView(leverageRow, leverageRowParams);
        leverageRow.addView(text("固定倍数", 12, MUTED), new LinearLayout.LayoutParams(-2, -2));
        final EditText leverageInput = new EditText(this);
        leverageInput.setSingleLine(true);
        leverageInput.setTextSize(15);
        leverageInput.setTextColor(INK);
        leverageInput.setGravity(Gravity.CENTER_VERTICAL);
        leverageInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        leverageInput.setBackground(fill(FIELD, 14));
        leverageInput.setPadding(dp(12), dp(8), dp(12), dp(8));
        leverageInput.setText(String.valueOf(DelistWatch.leverage(this)));
        LinearLayout.LayoutParams leverageParams = new LinearLayout.LayoutParams(0, dp(44), 1);
        leverageParams.leftMargin = dp(10);
        leverageRow.addView(leverageInput, leverageParams);
        LinearLayout.LayoutParams leverageUnitParams = new LinearLayout.LayoutParams(-2, -2);
        leverageUnitParams.leftMargin = dp(6);
        leverageRow.addView(text("×", 12, MUTED), leverageUnitParams);

        LinearLayout.LayoutParams configHintParams = params(-1, -2); configHintParams.topMargin = dp(8);
        TextView configHint = text("该币档位不到这个倍数时，自动降为它能给到的最高倍数；每笔名义金额不变，保证金按倍数换算。", 10.5f, DETAIL);
        configHint.setGravity(Gravity.CENTER);
        configCard.addView(configHint, configHintParams);

        LinearLayout statusCard = new LinearLayout(this);
        statusCard.setOrientation(LinearLayout.VERTICAL);
        statusCard.setBackground(fill(FIELD, 14));
        statusCard.setPadding(dp(14), dp(11), dp(14), dp(11));
        LinearLayout.LayoutParams statusParams = params(-1, -2); statusParams.topMargin = dp(10);
        panel.addView(statusCard, statusParams);
        final TextView statusHead = text("", 12, INK2);
        statusHead.setTypeface(Typeface.DEFAULT_BOLD);
        statusHead.setGravity(Gravity.CENTER);
        statusCard.addView(statusHead, params(-1, -2));
        final TextView statusBody = text("", 10.5f, MUTED);
        statusBody.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams statusBodyParams = params(-1, -2); statusBodyParams.topMargin = dp(3);
        statusCard.addView(statusBody, statusBodyParams);

        final Runnable refreshHead = new Runnable() {
            @Override public void run() {
                String last = DelistWatch.lastCheckText(MainActivity.this);
                statusHead.setText(last.isEmpty() ? "还没有检查过公告" : "最近检查：" + last);
            }
        };
        final Runnable refreshStatus = new Runnable() {
            @Override public void run() {
                refreshHead.run();
                String state = DelistWatch.stateText(MainActivity.this);
                statusBody.setTextColor(MUTED);
                statusBody.setText(state.isEmpty()
                    ? "开启后每 15 秒读一次「下架讯息」分类；标题没写币种的合约公告会读正文抽币，抢先机。也可以点下面「立即检查一次」。"
                    : state);
            }
        };
        refreshStatus.run();

        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actionsParams = params(-1, -2); actionsParams.topMargin = dp(10);
        panel.addView(actions, actionsParams);
        final TextView check = action("立即检查一次", SOFT, INK2);
        actions.addView(check, new LinearLayout.LayoutParams(0, dp(44), 1));
        final TextView save = action("保存设置", PRIMARY, ON_PRIMARY);
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(0, dp(44), 1);
        saveParams.leftMargin = dp(8);
        actions.addView(save, saveParams);

        final TextView testNotify = action("测试专属通知（听提示音）", SOFT, INK2);
        LinearLayout.LayoutParams testParams = params(-1, -2); testParams.topMargin = dp(8);
        panel.addView(testNotify, testParams);

        final LinearLayout recordsBox = new LinearLayout(this);
        recordsBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams recordsTitleParams = params(-1, -2); recordsTitleParams.topMargin = dp(16);
        TextView recordsTitle = text("公告记录", 13, INK);
        recordsTitle.setTypeface(Typeface.DEFAULT_BOLD);
        recordsTitle.setGravity(Gravity.CENTER);
        panel.addView(recordsTitle, recordsTitleParams);
        LinearLayout.LayoutParams recordsHintParams = params(-1, -2); recordsHintParams.topMargin = dp(2);
        TextView recordsHint = text("最近 60 条 · 能看到是否触发做空与执行结果", 10.5f, MUTED);
        recordsHint.setGravity(Gravity.CENTER);
        panel.addView(recordsHint, recordsHintParams);
        LinearLayout.LayoutParams recordsBoxParams = params(-1, -2); recordsBoxParams.topMargin = dp(4);
        panel.addView(recordsBox, recordsBoxParams);

        final SimpleDateFormat recordTime = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA);
        final Runnable renderNews = new Runnable() {
            @Override public void run() {
                recordsBox.removeAllViews();
                JSONArray rows = DelistWatch.readNews(MainActivity.this);
                if (rows.length() == 0) {
                    TextView empty = text("还没有公告记录。点「立即检查一次」读取币安「下架讯息」的最新公告。", 11, MUTED);
                    empty.setGravity(Gravity.CENTER);
                    empty.setPadding(dp(12), dp(18), dp(12), dp(18));
                    recordsBox.addView(empty, params(-1, -2));
                    return;
                }
                for (int i = 0; i < rows.length() && i < 60; i++) {
                    JSONObject row = rows.optJSONObject(i);
                    if (row == null) continue;
                    String rowTitle = row.optString("title", "");
                    if (rowTitle.isEmpty()) continue;
                    StringBuilder meta = new StringBuilder();
                    long at = row.optLong("at", 0L);
                    if (at > 0) meta.append(recordTime.format(new java.util.Date(at)));
                    StringBuilder coins = new StringBuilder();
                    try {
                        JSONArray array = new JSONArray(row.optString("coins", "[]"));
                        for (int c = 0; c < array.length(); c++) {
                            if (coins.length() > 0) coins.append("、");
                            coins.append(array.optString(c, ""));
                        }
                    } catch (Exception ignored) {
                    }
                    if (coins.length() > 0) meta.append(meta.length() > 0 ? " · " : "").append(coins);
                    boolean signal = row.optBoolean("signal", false);
                    boolean handled = row.optBoolean("handled", false);
                    String kind = DelistWatch.kindLabel(row.optString("kind", DelistWatch.kindOf(rowTitle)));
                    meta.append(meta.length() > 0 ? " · " : "").append(signal ? "下架信号" : "仅记录");
                    if (!kind.isEmpty()) meta.append(" · ").append(kind);

                    LinearLayout item = new LinearLayout(MainActivity.this);
                    item.setOrientation(LinearLayout.VERTICAL);
                    item.setBackground(fill(FIELD, 12));
                    item.setPadding(dp(12), dp(9), dp(12), dp(9));

                    LinearLayout first = new LinearLayout(MainActivity.this);
                    first.setGravity(Gravity.CENTER_VERTICAL);
                    String badgeText = handled ? "已触发" : signal ? "信号" : "记录";
                    int badgeFg = handled ? GREEN : signal ? AMBER : MUTED;
                    int badgeBg = handled ? GREEN_BG : signal ? AMBER_BG : SOFT;
                    TextView badge = text(badgeText, 9.5f, badgeFg);
                    badge.setTypeface(Typeface.DEFAULT_BOLD);
                    badge.setPadding(dp(7), dp(2), dp(7), dp(2));
                    badge.setBackground(fill(badgeBg, 6));
                    first.addView(badge, new LinearLayout.LayoutParams(-2, -2));
                    TextView rowTitleView = text(rowTitle, 12, INK);
                    rowTitleView.setTypeface(Typeface.DEFAULT_BOLD);
                    LinearLayout.LayoutParams rowTitleParams = new LinearLayout.LayoutParams(0, -2, 1);
                    rowTitleParams.leftMargin = dp(8);
                    first.addView(rowTitleView, rowTitleParams);
                    item.addView(first, params(-1, -2));

                    TextView metaView = text(meta.toString(), 10, MUTED);
                    LinearLayout.LayoutParams metaParams = params(-1, -2); metaParams.topMargin = dp(3);
                    item.addView(metaView, metaParams);
                    String resultText = row.optString("result", "");
                    if (!resultText.isEmpty()) {
                        TextView resultView = text(resultText, 10, DETAIL);
                        LinearLayout.LayoutParams resultParams = params(-1, -2); resultParams.topMargin = dp(3);
                        item.addView(resultView, resultParams);
                    }
                    LinearLayout.LayoutParams itemParams = params(-1, -2); itemParams.topMargin = dp(6);
                    recordsBox.addView(item, itemParams);
                }
            }
        };
        renderNews.run();

        check.setOnClickListener(v -> {
            check.setEnabled(false);
            statusBody.setTextColor(MUTED);
            statusBody.setText("正在读取币安「下架讯息」公告…");
            final boolean hunt = DelistWatch.enabled(MainActivity.this);
            new Thread(new Runnable() {
                @Override public void run() {
                    String result;
                    boolean success = true;
                    try {
                        result = hunt ? DelistWatch.scan(MainActivity.this) : DelistWatch.scanNow(MainActivity.this);
                    } catch (Exception failure) {
                        success = false;
                        result = "读取失败：" + (failure.getMessage() == null
                            ? failure.getClass().getSimpleName() : failure.getMessage());
                    }
                    final String textOut = result;
                    final boolean ok = success;
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (isFinishing()) return;
                            check.setEnabled(true);
                            refreshHead.run();
                            statusBody.setTextColor(ok ? MUTED : RED);
                            statusBody.setText(textOut);
                            renderNews.run();
                            if (!ok) Toast.makeText(MainActivity.this, textOut, Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }, "delist-manual-check").start();
        });
        save.setOnClickListener(v -> {
            if (!saveDelistSettings(amountInput, leverageInput, true)) return;
            if (enabledBox.isChecked()) DelistWatch.startLoop(this);
            Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show();
            refreshStatus.run();
        });
        testNotify.setOnClickListener(v -> {
            DelistWatch.testNotify(this);
            Toast.makeText(this, "已发送测试通知，回到桌面看横幅、听专属提示音", Toast.LENGTH_LONG).show();
        });
        enabledBox.setOnClickListener(v -> {
            boolean want = enabledBox.isChecked();
            if (want && !saveDelistSettings(amountInput, leverageInput, false)) {
                enabledBox.setChecked(false);
                Toast.makeText(this, "先填好每笔金额（大于 0）再开启", Toast.LENGTH_LONG).show();
                return;
            }
            prefs.edit().putBoolean(DelistWatch.P_ENABLED, want).apply();
            if (want) {
                DelistWatch.startLoop(this);
                Toast.makeText(this, "已开启：只跟踪开启之后的新公告", Toast.LENGTH_LONG).show();
            } else {
                DelistWatch.stopLoop();
                Toast.makeText(this, "已关闭下架公告博弈", Toast.LENGTH_SHORT).show();
            }
            refreshStatus.run();
        });

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.addView(panel);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(scroll).create();
        backToParent(dialog, back);
        openFade(dialog);
    }

    /** 保存下架博弈的金额与倍数；返回 false 时界面提示具体原因。 */
    private boolean saveDelistSettings(EditText amountInput, EditText leverageInput, boolean toast) {
        double amount;
        int leverage;
        try {
            amount = Double.parseDouble(amountInput.getText().toString().trim());
        } catch (NumberFormatException invalid) {
            if (toast) Toast.makeText(this, "每笔金额请填数字，例如 200", Toast.LENGTH_SHORT).show();
            return false;
        }
        if (amount <= 0) {
            if (toast) Toast.makeText(this, "每笔金额要大于 0 USDT", Toast.LENGTH_SHORT).show();
            return false;
        }
        try {
            leverage = Integer.parseInt(leverageInput.getText().toString().trim());
        } catch (NumberFormatException invalid) {
            if (toast) Toast.makeText(this, "固定倍数请填整数，例如 10", Toast.LENGTH_SHORT).show();
            return false;
        }
        if (leverage < 1 || leverage > DelistWatch.MAX_LEVERAGE) {
            if (toast) Toast.makeText(this, "固定倍数范围 1–" + DelistWatch.MAX_LEVERAGE, Toast.LENGTH_SHORT).show();
            return false;
        }
        getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE).edit()
            .putFloat(DelistWatch.P_NOTIONAL, (float) amount)
            .putInt(DelistWatch.P_LEVERAGE, leverage).apply();
        return true;
    }

    private void showNoticeDialog() {
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("通知与后台运行")
            .setMessage("通知、声音、横幅和后台已经一键开好；厂商省电策略或息屏省电仍可能延迟检查。\n\n监控开启时会显示常驻通知，点通知可回到本页。设备重启或应用更新后会尝试恢复此前开启的监控。")
            .setPositiveButton("知道了", null)
            .create();
        openFade(dialog);
    }

    private void showDataNoteDialog() {
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("数据说明")
            .setMessage("建立跟单员时只取最近 24 小时的成交；之后拉到的每一笔都留在本机，时间过去也不会消失。\n\n窗口里只剩平仓、找不到开仓时，会自动往前翻几页把开仓找回来；同品种、同方向按数量配成一组。数量对得上就写「已全部平仓」。\n\n首次同步只建立基线，之后的新成交才提醒。")
            .setPositiveButton("知道了", null)
            .create();
        openFade(dialog);
    }

    /**
     * 交易环境 Key 管理（在底部「跟单」页里用）：点任一环境，没填过 Key 就弹填写，
     * 已保存就显示打码 Key 并询问是否删除。保存后自动跑一次只读账户自检。
     */
    private interface AccountTestSink {
        void show(int color, String message);
    }

    /** 当前正在查看的跟单员；没有添加过则返回 null。 */
    private TargetItem currentWatchedTarget(SharedPreferences prefs) {
        TradeHistorySupport.Target watching = TradeHistorySupport.Target.parse(CopyWatchService.savedInput(prefs));
        return watching == null ? null : TargetItem.find(Targets.load(prefs), watching.identity());
    }

    /**
     * 点交易环境后的入口：
     * 没填过 Key → 直接弹出填写 Key/Secret；已保存 → 告知已有（打码）并询问是否删除当前 API Key。
     */
    private void showEnvKeyDialog(final int env, final AccountTestSink testSink, final Runnable onChanged) {
        final String envLabel = ApiEnvironment.label(env);
        if (ApiKeyStore.hasKeys(this, env)) {
            LinearLayout panel = new LinearLayout(this);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setBackgroundColor(Color.TRANSPARENT);
            panel.setPadding(dp(20), dp(18), dp(20), dp(16));
            TextView title = text(envLabel + " · 已有 API Key", 17, INK);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            panel.addView(title, params(-1, -2));
            LinearLayout.LayoutParams savedParams = params(-1, -2); savedParams.topMargin = dp(12);
            panel.addView(text("已保存：" + ApiKeyStore.masked(this, env), 14, INK), savedParams);
            LinearLayout.LayoutParams askParams = params(-1, -2); askParams.topMargin = dp(8);
            panel.addView(text("删除当前 API Key？", 14, INK2), askParams);
            LinearLayout buttons = new LinearLayout(this);
            buttons.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams buttonsParams = params(-1, -2); buttonsParams.topMargin = dp(14);
            panel.addView(buttons, buttonsParams);
            final TextView cancel = action("取消", SOFT, INK2);
            buttons.addView(cancel, new LinearLayout.LayoutParams(0, dp(44), 1f));
            final TextView delete = action("删除 API Key", RED_BG, RED);
            LinearLayout.LayoutParams deleteParams = new LinearLayout.LayoutParams(0, dp(44), 1f);
            deleteParams.leftMargin = dp(10);
            buttons.addView(delete, deleteParams);
            final AlertDialog dialog = dialog(panel);
            cancel.setOnClickListener(v -> dialog.dismiss());
            delete.setOnClickListener(v -> {
                dialog.dismiss();
                ApiKeyStore.clear(MainActivity.this, env);
                SharedPreferences prefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
                SharedPreferences.Editor wipe = prefs.edit();
                for (TargetItem one : Targets.load(prefs)) {
                    wipe.remove("follow_text:" + one.identity());
                    wipe.remove("follow_state:" + one.identity());
                }
                wipe.apply();
                Toast.makeText(MainActivity.this, "已删除「" + envLabel + "」的 API Key", Toast.LENGTH_SHORT).show();
                if (onChanged != null) onChanged.run();
                refreshFollowBar();
            });
            openFade(dialog);
            return;
        }
        showEnvKeyInputDialog(env, testSink, onChanged);
    }

    /** 填写某个交易环境的 API Key + Secret；保存后接着做一次只读账户自检。 */
    private void showEnvKeyInputDialog(final int env, final AccountTestSink testSink, final Runnable onChanged) {
        final String envLabel = ApiEnvironment.label(env);
        final SharedPreferences prefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Color.TRANSPARENT);
        panel.setPadding(dp(20), dp(18), dp(20), dp(16));
        TextView title = text(envLabel + " · 填写 API Key", 17, INK);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        panel.addView(title, params(-1, -2));

        final EditText keyInput = new EditText(this);
        keyInput.setSingleLine(true);
        keyInput.setHint("粘贴 API Key");
        keyInput.setHintTextColor(FAINT);
        keyInput.setTextSize(14);
        keyInput.setTextColor(INK);
        keyInput.setGravity(Gravity.CENTER_VERTICAL);
        keyInput.setBackground(fill(FIELD, 14));
        keyInput.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams inputParams = params(-1, -2); inputParams.topMargin = dp(10);
        panel.addView(keyInput, inputParams);

        final EditText secretInput = new EditText(this);
        secretInput.setSingleLine(true);
        secretInput.setHint("粘贴 Secret Key");
        secretInput.setHintTextColor(FAINT);
        secretInput.setTextSize(14);
        secretInput.setTextColor(INK);
        secretInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        secretInput.setGravity(Gravity.CENTER_VERTICAL);
        secretInput.setBackground(fill(FIELD, 14));
        secretInput.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams secretParams = params(-1, -2); secretParams.topMargin = dp(8);
        panel.addView(secretInput, secretParams);

        final TextView result = text("", 11, MUTED);
        result.setVisibility(View.GONE);
        LinearLayout.LayoutParams resultParams = params(-1, -2); resultParams.topMargin = dp(8);
        panel.addView(result, resultParams);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams buttonsParams = params(-1, -2); buttonsParams.topMargin = dp(14);
        panel.addView(buttons, buttonsParams);
        final TextView cancel = action("取消", SOFT, INK2);
        buttons.addView(cancel, new LinearLayout.LayoutParams(0, dp(44), 1));
        final TextView save = action("保存并测试", PRIMARY, ON_PRIMARY);
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(0, dp(44), 2);
        saveParams.leftMargin = dp(10);
        buttons.addView(save, saveParams);

        final AlertDialog dialog = dialog(panel);
        cancel.setOnClickListener(v -> dialog.dismiss());
        save.setOnClickListener(v -> {
            final String rawKey = keyInput.getText().toString().trim();
            final String rawSecret = secretInput.getText().toString().trim();
            if (rawKey.isEmpty() || rawSecret.isEmpty()) {
                result.setTextColor(RED);
                result.setVisibility(View.VISIBLE);
                result.setText("Key 或 Secret 是空的");
                return;
            }
            try {
                ApiKeyStore.save(MainActivity.this, rawKey, rawSecret, env);
            } catch (Exception failure) {
                result.setTextColor(RED);
                result.setVisibility(View.VISIBLE);
                result.setText("保存失败：" + failure.getMessage());
                return;
            }
            // 新 Key 保存后清掉每位跟单员的限频时间，下一轮检测就会立即生效。
            // 旧 Key/预览留下的过时状态文字一并清掉，避免跟单条继续显示旧内容。
            SharedPreferences.Editor reset = prefs.edit();
            for (TargetItem one : Targets.load(prefs)) {
                reset.remove(AutoFollow.PREF_LAST_RUN + ":" + one.identity());
                JSONObject old = AutoFollow.state(MainActivity.this, one.identity());
                if (!stateHasKey(old) || "preview".equals(old.optString("mode"))) {
                    reset.remove("follow_text:" + one.identity());
                    reset.remove("follow_state:" + one.identity());
                }
            }
            reset.apply();
            // 保存成功立即关掉填写弹窗，不再停在原地像「还要再保存一次」。
            dialog.dismiss();
            if (onChanged != null) onChanged.run();
            refreshFollowBar();
            runAccountTest(env, testSink);
        });
        openFade(dialog);
    }

    /** 用当前环境的 Key 做一次只读自检（账户余额、持仓、下单权限），结果显示在自动跟单账户弹窗。 */
    private void runAccountTest(final int env, final AccountTestSink sink) {
        if (sink == null) return;
        sink.show(MUTED, "正在测试" + ApiEnvironment.label(env) + "账户接口…");
        new Thread(() -> {
            String message;
            boolean ok = false;
            try {
                FuturesApi api = FuturesApi.forEnvironment(this, env);
                if (!api.ready()) throw new IOException("Key 未读取到，请重新保存");
                api.syncTime();
                JSONObject account = api.account();
                double wallet = account.optDouble("totalWalletBalance", 0);
                double available = account.optDouble("availableBalance", 0);
                boolean canTrade = account.optBoolean("canTrade", false);
                JSONArray positions = api.positions();
                int open = 0;
                for (int i = 0; i < positions.length(); i++) {
                    JSONObject one = positions.optJSONObject(i);
                    if (one == null) continue;
                    if (Math.abs(amount(one.optString("positionAmt", "0"))) > 0.0000001) open++;
                }
                boolean dual = api.dualSide();
                message = "连接正常" + (api.testnet() ? "（测试网）" : api.demo() ? "（模拟交易）" : "（真实盘）")
                    + "\n钱包余额 " + String.format(Locale.US, "%.2f", wallet) + " USDT · 可用 "
                    + String.format(Locale.US, "%.2f", available) + " USDT"
                    + "\n下单权限 " + (canTrade ? "已开启" : "未开启")
                    + " · 持仓 " + open + " 个"
                    + "\n持仓模式 " + (dual ? "双向" : "单向");
                ok = true;
            } catch (Exception failure) {
                message = "测试失败：" + (failure.getMessage() == null
                    ? failure.getClass().getSimpleName() : failure.getMessage());
            }
            final String text = message;
            final boolean success = ok;
            runOnUiThread(() -> {
                if (isFinishing()) return;
                sink.show(success ? GREEN : RED, text);
            });
        }, "api-key-test").start();
    }

    /** 自动跟单记录：真实下单成功/失败、跳过原因与汇总，全部来自本机台账。 */
    /** 云同步 · 换机迁移：登录云盘账号（坚果云 / 自定义 WebDAV）自动恢复；也可用文件/口令迁移。 */
    /** 打开 App 时如果还没登录云同步账号，先显示登录页（可跳去注册引导）。 */
    private void maybeShowLoginGate() {
        if (CloudSync.loggedIn(this) || loginGateShowing || loginGateSkipped) return;
        SharedPreferences sp = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
        if (!sp.getBoolean("setup_done", false)) return;
        showLoginGateDialog();
    }

    private void showLoginGateDialog() {
        loginGateShowing = true;
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Color.TRANSPARENT);
        panel.setPadding(dp(20), dp(18), dp(20), dp(16));
        TextView title = text("登录云同步账号", 20, INK);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        panel.addView(title, params(-1, -2));
        LinearLayout.LayoutParams gap = params(-1, -2);
        gap.topMargin = dp(6);
        panel.addView(text("跟单数据会自动备份到你的坚果云账号，换手机后用同一个账号登录就能全部恢复（跟单员、设置、成交档案、台账、API Key）。", 12, INK2), gap);

        // 主入口：直接在 App 内登录 / 注册坚果云，登录后自动生成应用密码，不用先手填账号和应用密码。
        final TextView btnInApp = action("在 App 内登录 / 注册坚果云", PRIMARY, ON_PRIMARY);
        btnInApp.setTextSize(15);
        btnInApp.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams bi = params(-1, 52); bi.topMargin = dp(14);
        panel.addView(btnInApp, bi);
        btnInApp.setOnClickListener(v -> showRegisterGuide());
        LinearLayout.LayoutParams ih = params(-1, -2); ih.topMargin = dp(7);
        panel.addView(text("在 App 内登录或注册坚果云 → 点「我已登录 · 一键完成」，会自动生成应用密码并登录云同步，不用手动找应用密码。", 11, MUTED), ih);

        // 高级：手动填写账号 + 应用密码 / 自定义 WebDAV，默认收起，不占主流程。
        final LinearLayout manual = new LinearLayout(this);
        manual.setOrientation(LinearLayout.VERTICAL);
        manual.setVisibility(View.GONE);
        final TextView manualToggle = text("▸ 手动填写账号与应用密码 / 自定义 WebDAV（高级）", 12, MUTED);
        manualToggle.setPadding(dp(4), dp(12), dp(4), dp(6));
        manualToggle.setClickable(true);
        LinearLayout.LayoutParams mt = params(-1, -2); mt.topMargin = dp(8);
        panel.addView(manualToggle, mt);

        final Spinner provider = new Spinner(this);
        ArrayAdapter<String> adapter = pickerAdapter(new String[] { "坚果云（账号 + 应用密码）", "自定义 WebDAV（高级）" });
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        provider.setAdapter(adapter);
        provider.setSelection(CloudSync.PROVIDER_CUSTOM.equals(CloudSync.savedProvider(this)) ? 1 : 0);
        LinearLayout.LayoutParams sp = params(-1, 48); sp.topMargin = dp(8);
        manual.addView(provider, sp);

        final EditText account = new EditText(this);
        account.setSingleLine(true);
        account.setHint("坚果云账号（邮箱）/ WebDAV 用户名");
        account.setText(CloudSync.savedUser(this));
        account.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        account.setTextSize(14); account.setTextColor(INK); account.setHintTextColor(FAINT);
        account.setBackground(fill(FIELD, 14));
        account.setPadding(dp(14), 0, dp(14), 0);
        LinearLayout.LayoutParams ap = params(-1, 54); ap.topMargin = dp(8);
        manual.addView(account, ap);

        final EditText password = new EditText(this);
        password.setSingleLine(true);
        password.setHint("应用密码 / WebDAV 密码");
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setTextSize(14); password.setTextColor(INK); password.setHintTextColor(FAINT);
        password.setBackground(fill(FIELD, 14));
        password.setPadding(dp(14), 0, dp(14), 0);
        LinearLayout.LayoutParams pp = params(-1, 54); pp.topMargin = dp(8);
        manual.addView(password, pp);

        TextView pwdHint = text("⚠ 手动登录这里要填坚果云的「应用密码」，不是登录密码。不确定就去掉手动，直接用上面的「在 App 内登录 / 注册坚果云」自动生成。", 11, MUTED);
        LinearLayout.LayoutParams ph = params(-1, -2); ph.topMargin = dp(6);
        manual.addView(pwdHint, ph);

        final EditText urlInput = new EditText(this);
        urlInput.setSingleLine(true);
        urlInput.setHint("WebDAV 地址（坚果云留空即可）");
        urlInput.setText(CloudSync.PROVIDER_CUSTOM.equals(CloudSync.savedProvider(this)) ? CloudSync.savedUrl(this) : "");
        urlInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        urlInput.setTextSize(14); urlInput.setTextColor(INK); urlInput.setHintTextColor(FAINT);
        urlInput.setBackground(fill(FIELD, 14));
        urlInput.setPadding(dp(14), 0, dp(14), 0);
        LinearLayout.LayoutParams up = params(-1, 54); up.topMargin = dp(8);
        manual.addView(urlInput, up);

        final TextView btnLogin = button("登录");
        LinearLayout.LayoutParams bl = params(-1, -2); bl.topMargin = dp(10);
        manual.addView(btnLogin, bl);

        panel.addView(manual, params(-1, -2));
        manualToggle.setOnClickListener(v -> {
            boolean open = manual.getVisibility() != View.VISIBLE;
            manual.setVisibility(open ? View.VISIBLE : View.GONE);
            manualToggle.setText((open ? "▾" : "▸") + " 手动填写账号与应用密码 / 自定义 WebDAV（高级）");
        });

        ScrollView gateScroll = new ScrollView(this);
        gateScroll.setFillViewport(false);
        gateScroll.addView(panel);
        final AlertDialog dialog = new AlertDialog.Builder(this).setView(gateScroll).create();
        loginGateDialogRef = dialog;
        loginGateAccountRef = account;
        loginGatePasswordRef = password;
        loginGateLoginBtnRef = btnLogin;
        btnLogin.setOnClickListener(v -> cloudLogin(provider.getSelectedItemPosition(), account.getText().toString(),
            password.getText().toString(), urlInput.getText().toString(), CloudBackup.includeKeys(this), btnLogin, dialog));

        LinearLayout.LayoutParams lr = params(-1, -2); lr.topMargin = dp(12);
        TextView localGateTitle = text("已经导出过备份？不登录也能从本机恢复：", 12, INK2);
        localGateTitle.setTypeface(Typeface.DEFAULT_BOLD);
        panel.addView(localGateTitle, lr);

        final TextView gatePhoneRestore = button("从手机存储里的备份恢复");
        LinearLayout.LayoutParams gpr = params(-1, -2); gpr.topMargin = dp(8);
        panel.addView(gatePhoneRestore, gpr);
        gatePhoneRestore.setOnClickListener(v -> {
            loginGateSkipped = true;
            dialog.dismiss();
            showLocalRestoreDialog();
        });

        final TextView gatePaste = button("粘贴备份口令恢复");
        LinearLayout.LayoutParams gp2 = params(-1, -2); gp2.topMargin = dp(8);
        panel.addView(gatePaste, gp2);
        gatePaste.setOnClickListener(v -> {
            loginGateSkipped = true;
            dialog.dismiss();
            showPasteBackupCodeDialog();
        });

        final TextView gateClip = button("从剪贴板恢复");
        LinearLayout.LayoutParams gc2 = params(-1, -2); gc2.topMargin = dp(8);
        panel.addView(gateClip, gc2);
        gateClip.setOnClickListener(v -> {
            loginGateSkipped = true;
            dialog.dismiss();
            restoreFromClipboard();
        });

        TextView skip = text("暂不登录，先进入本机数据（数据不会自动备份）", 12, MUTED);
        skip.setGravity(Gravity.CENTER);
        skip.setPadding(dp(8), dp(12), dp(8), dp(4));
        skip.setClickable(true);
        LinearLayout.LayoutParams sk = params(-1, -2); sk.topMargin = dp(2);
        panel.addView(skip, sk);
        skip.setOnClickListener(v -> {
            loginGateSkipped = true;
            dialog.dismiss();
        });
        dialog.setCancelable(false);
        openFade(dialog);
        dialog.setOnDismissListener(d -> {
            loginGateShowing = false;
            liveDialogs.remove(d);
            maybeShowPendingAlert();
        });
    }

    /** 注册引导：步骤 + App 内嵌注册页，全程在本 App 里完成，不跳外部浏览器。 */
    /** 去 App 内的注册引导页（独立窗口 WebView，输入法正常，不跳外部浏览器）。 */
    private void showRegisterGuide() {
        startActivityForResult(new Intent(this, CloudRegisterActivity.class), REQ_CLOUD_AUTO);
    }

    private void cloudDeleteAccount(final AlertDialog dialog) {
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    CloudSync.deleteSaved(app);
                    CloudSync.logout(app);
                    runOnUiThread(() -> {
                        Toast.makeText(MainActivity.this, "已注销：云端备份已删除，并退出登录", Toast.LENGTH_LONG).show();
                        if (dialog != null) dialog.dismiss();
                        recreate();
                    });
                } catch (Exception failed) {
                    final String msg = "注销失败：" + failed.getMessage();
                    runOnUiThread(() -> Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show());
                }
            }
        }).start();
    }

    private void showCloudBackupDialog() {
        showCloudBackupDialog(cloudBackParent);
    }

    /** back 非空时按返回回到上一层（设置）。内部刷新重开时沿用同一个 back。 */
    private void showCloudBackupDialog(final Runnable back) {
        cloudBackParent = back;
        final SharedPreferences prefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
        final AlertDialog[] holder = new AlertDialog[1];
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Color.TRANSPARENT);
        panel.setPadding(dp(20), dp(18), dp(20), dp(16));
        TextView title = text("云同步 · 换机迁移", 20, INK);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        panel.addView(title, params(-1, -2));

        LinearLayout.LayoutParams gap = params(-1, -2);
        gap.topMargin = dp(6);

        if (CloudSync.loggedIn(this)) {
            String autoState = CloudSync.autoStatusText(this);
            panel.addView(text("已登录：" + CloudSync.describe(this) + "\n上次同步：" + (CloudSync.lastSync(this).isEmpty() ? "还没同步过" : CloudSync.lastSync(this))
                + (autoState.isEmpty() ? "" : "\n自动同步：" + autoState)
                + "\n\n开着 App 就一直在同步：本机改了什么会立刻传到云端，另一台手机几秒内自动更新。换新手机时，装好后用同一个账号登录，一登录就自动从云端恢复。", 12, INK2), gap);

            final TextView btnUpload = button("立即上传本机到云端");
            LinearLayout.LayoutParams b1 = params(-1, -2); b1.topMargin = dp(10);
            panel.addView(btnUpload, b1);
            btnUpload.setOnClickListener(v -> cloudUploadNow(btnUpload, holder[0]));

            final TextView btnPull = button("从云端恢复本机");
            LinearLayout.LayoutParams b2 = params(-1, -2); b2.topMargin = dp(8);
            panel.addView(btnPull, b2);
            btnPull.setOnClickListener(v -> cloudRestoreNow(btnPull, holder[0]));

            final TextView btnLogout = button("退出云同步账号");
            LinearLayout.LayoutParams b3 = params(-1, -2); b3.topMargin = dp(8);
            panel.addView(btnLogout, b3);
            btnLogout.setOnClickListener(v -> {
                CloudSync.logout(this);
                Toast.makeText(this, "已退出云同步账号（云端备份保留）", Toast.LENGTH_SHORT).show();
                if (holder[0] != null) holder[0].dismiss();
                showCloudBackupDialog();
            });

            final TextView btnDelete = button("注销账号（删除云端备份）");
            btnDelete.setTextColor(RED);
            LinearLayout.LayoutParams b33 = params(-1, -2); b33.topMargin = dp(8);
            panel.addView(btnDelete, b33);
            btnDelete.setOnClickListener(v -> showTextDialog(new AlertDialog.Builder(this)
                .setTitle("注销云同步账号？")
                .setMessage("会删除云端保存的备份文件并退出登录；本机数据和本机已填的 Key 不受影响。")
                .setNegativeButton("取消", null)
                .setPositiveButton("注销并删除云端备份", (d, w) -> cloudDeleteAccount(holder[0]))));
        } else {
            panel.addView(text("登录同一个云盘账号：旧手机上传，新手机一登录就自动从云端恢复——跟单员、设置、成交档案、持仓快照、自动跟单记录和 API Key 都在里面。", 12, INK2), gap);

            // 主入口：直接在 App 内登录 / 注册坚果云（自动生成应用密码）。
            final TextView btnInApp = action("在 App 内登录 / 注册坚果云", PRIMARY, ON_PRIMARY);
            btnInApp.setTextSize(15);
            btnInApp.setTypeface(Typeface.DEFAULT_BOLD);
            LinearLayout.LayoutParams bi = params(-1, 52); bi.topMargin = dp(14);
            panel.addView(btnInApp, bi);
            btnInApp.setOnClickListener(v -> showRegisterGuide());
            LinearLayout.LayoutParams ih = params(-1, -2); ih.topMargin = dp(7);
            panel.addView(text("在 App 内登录或注册坚果云 → 点「我已登录 · 一键完成」，会自动生成应用密码并登录云同步，不用手动找应用密码。", 11, MUTED), ih);

            // 高级：手动填写账号 + 应用密码 / 自定义 WebDAV，默认收起。
            final LinearLayout manual = new LinearLayout(this);
            manual.setOrientation(LinearLayout.VERTICAL);
            manual.setVisibility(View.GONE);
            final TextView manualToggle = text("▸ 手动填写账号与应用密码 / 自定义 WebDAV（高级）", 12, MUTED);
            manualToggle.setPadding(dp(4), dp(12), dp(4), dp(6));
            manualToggle.setClickable(true);
            LinearLayout.LayoutParams mt = params(-1, -2); mt.topMargin = dp(8);
            panel.addView(manualToggle, mt);

            final Spinner provider = new Spinner(this);
            ArrayAdapter<String> adapter = pickerAdapter(new String[] { "坚果云（账号 + 应用密码）", "自定义 WebDAV（高级）" });
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            provider.setAdapter(adapter);
            provider.setSelection(CloudSync.PROVIDER_CUSTOM.equals(CloudSync.savedProvider(this)) ? 1 : 0);
            LinearLayout.LayoutParams sp = params(-1, 48); sp.topMargin = dp(8);
            manual.addView(provider, sp);

            final EditText account = new EditText(this);
            account.setSingleLine(true);
            account.setHint("坚果云账号（邮箱）/ WebDAV 用户名");
            account.setText(CloudSync.savedUser(this));
            account.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
            account.setTextSize(14); account.setTextColor(INK); account.setHintTextColor(FAINT);
            account.setBackground(fill(FIELD, 14));
            account.setPadding(dp(14), 0, dp(14), 0);
            LinearLayout.LayoutParams ap = params(-1, 48); ap.topMargin = dp(8);
            manual.addView(account, ap);

            final EditText password = new EditText(this);
            password.setSingleLine(true);
            password.setHint("应用密码 / WebDAV 密码");
            password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            password.setTextSize(14); password.setTextColor(INK); password.setHintTextColor(FAINT);
            password.setBackground(fill(FIELD, 14));
            password.setPadding(dp(14), 0, dp(14), 0);
            LinearLayout.LayoutParams pp = params(-1, 48); pp.topMargin = dp(8);
            manual.addView(password, pp);

            final EditText urlInput = new EditText(this);
            urlInput.setSingleLine(true);
            urlInput.setHint("WebDAV 地址（坚果云留空即可）");
            urlInput.setText(CloudSync.PROVIDER_CUSTOM.equals(CloudSync.savedProvider(this)) ? CloudSync.savedUrl(this) : "");
            urlInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            urlInput.setTextSize(14); urlInput.setTextColor(INK); urlInput.setHintTextColor(FAINT);
            urlInput.setBackground(fill(FIELD, 14));
            urlInput.setPadding(dp(14), 0, dp(14), 0);
            LinearLayout.LayoutParams up = params(-1, 48); up.topMargin = dp(8);
            manual.addView(urlInput, up);

            LinearLayout.LayoutParams hint = params(-1, -2); hint.topMargin = dp(6);
            manual.addView(text("手动登录：坚果云填邮箱 + 应用密码（不是登录密码）；自定义 WebDAV 填目录地址（如 https://dav.example.com/dav/），备份存为该目录下的 " + CloudSync.FILE_NAME + "。", 11, MUTED), hint);

            final TextView btnLogin = button("登录并同步");
            LinearLayout.LayoutParams bl = params(-1, -2); bl.topMargin = dp(10);
            manual.addView(btnLogin, bl);
            btnLogin.setOnClickListener(v -> cloudLogin(provider.getSelectedItemPosition(), account.getText().toString(),
                password.getText().toString(), urlInput.getText().toString(), withKeysBox(prefs), btnLogin, holder[0]));

            panel.addView(manual, params(-1, -2));
            manualToggle.setOnClickListener(v -> {
                boolean open = manual.getVisibility() != View.VISIBLE;
                manual.setVisibility(open ? View.VISIBLE : View.GONE);
                manualToggle.setText((open ? "▾" : "▸") + " 手动填写账号与应用密码 / 自定义 WebDAV（高级）");
            });

            String last = CloudSync.lastSync(this);
            if (!last.isEmpty()) {
                LinearLayout.LayoutParams ls = params(-1, -2); ls.topMargin = dp(6);
                panel.addView(text("上次同步：" + last, 11, MUTED), ls);
            }
        }

        final CheckBox withKeys = new CheckBox(this);
        withKeys.setText("同步包含 API Key / Secret（云盘 HTTPS 传输）");
        withKeys.setTextSize(12);
        withKeys.setTextColor(INK);
        withKeys.setChecked(CloudBackup.includeKeys(this));
        withKeys.setOnCheckedChangeListener((button, checked) -> prefs.edit().putBoolean(CloudBackup.PREF_KEYS, checked).apply());
        LinearLayout.LayoutParams keyParams = params(-1, -2); keyParams.topMargin = dp(8);
        panel.addView(withKeys, keyParams);

        // 本地备份（不走云盘）：云盘限流/额度用完时也能把数据搬到另一台手机。
        panel.addView(settingsDivider());
        TextView localTitle = text("本机备份 · 不走云盘", 13, INK);
        localTitle.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams localTitleParams = params(-1, -2); localTitleParams.topMargin = dp(10);
        panel.addView(localTitle, localTitleParams);
        LinearLayout.LayoutParams localNoteParams = params(-1, -2); localNoteParams.topMargin = dp(2);
        panel.addView(text("云盘传不上时用这个：导出备份文件传到新手机，在新手机上「从备份文件恢复」；或复制备份口令发过去「从剪贴板恢复」。", 11, MUTED), localNoteParams);

        final TextView btnExportFile = button("导出备份到文件");
        LinearLayout.LayoutParams exportParams = params(-1, -2); exportParams.topMargin = dp(8);
        panel.addView(btnExportFile, exportParams);
        btnExportFile.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
            startBackupExport();
        });

        final TextView btnImportFile = button("从备份文件恢复");
        LinearLayout.LayoutParams importParams = params(-1, -2); importParams.topMargin = dp(8);
        panel.addView(btnImportFile, importParams);
        btnImportFile.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
            startBackupImport();
        });

        final TextView btnCopyCode = button("复制备份口令（发微信/备忘录）");
        LinearLayout.LayoutParams codeParams = params(-1, -2); codeParams.topMargin = dp(8);
        panel.addView(btnCopyCode, codeParams);
        btnCopyCode.setOnClickListener(v -> copyBackupCode(btnCopyCode));

        final TextView btnPasteCode = button("从剪贴板恢复");
        LinearLayout.LayoutParams pasteParams = params(-1, -2); pasteParams.topMargin = dp(8);
        panel.addView(btnPasteCode, pasteParams);
        btnPasteCode.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
            restoreFromClipboard();
        });

        final TextView btnExportPhone = button("导出到手机存储（一键，不用选位置）");
        LinearLayout.LayoutParams ep2 = params(-1, -2); ep2.topMargin = dp(8);
        panel.addView(btnExportPhone, ep2);
        btnExportPhone.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
            exportBackupToPhoneStorage();
        });

        final TextView btnPhoneRestore = button("从手机存储里的备份恢复（不用选位置）");
        LinearLayout.LayoutParams pr2 = params(-1, -2); pr2.topMargin = dp(8);
        panel.addView(btnPhoneRestore, pr2);
        btnPhoneRestore.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
            showLocalRestoreDialog();
        });

        final TextView btnPasteCode2 = button("粘贴备份口令恢复");
        LinearLayout.LayoutParams pc2 = params(-1, -2); pc2.topMargin = dp(8);
        panel.addView(btnPasteCode2, pc2);
        btnPasteCode2.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
            showPasteBackupCodeDialog();
        });

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.addView(panel);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(scroll).create();
        holder[0] = dialog;
        cloudBackupDialogRef = dialog;
        centerSettingsText(panel);
        backToParent(dialog, back);
        openFade(dialog);
    }

    private static boolean withKeysBox(SharedPreferences prefs) {
        return prefs.getBoolean(CloudBackup.PREF_KEYS, true);
    }

    private void cloudLogin(int providerPos, String accountText, String passwordText, String urlText, boolean withKeys,
            final TextView trigger, final AlertDialog dialog) {
        final Context app = getApplicationContext();
        final String provider = providerPos == 1 ? CloudSync.PROVIDER_CUSTOM : CloudSync.PROVIDER_JIANGUO;
        final String user = accountText == null ? "" : accountText.trim();
        final String pass = passwordText == null ? "" : passwordText.trim();
        final String base = provider.equals(CloudSync.PROVIDER_CUSTOM) ? CloudSync.normalizeBase(urlText) : CloudSync.JIANGUO_BASE;
        if (user.isEmpty() || pass.isEmpty()) {
            Toast.makeText(this, "请填写账号和应用密码", Toast.LENGTH_SHORT).show();
            return;
        }
        if (provider.equals(CloudSync.PROVIDER_CUSTOM) && base.isEmpty()) {
            Toast.makeText(this, "请填写 WebDAV 地址", Toast.LENGTH_SHORT).show();
            return;
        }
        getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE).edit().putBoolean(CloudBackup.PREF_KEYS, withKeys).apply();
        if (trigger != null) trigger.setEnabled(false);
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String cloudJson = CloudSync.fetchWith(base, user, pass);
                    CloudSync.remember(app, provider, base, user, pass);
                    // 新登录：清掉旧的同步标记，立刻起自动同步线程（首次会先看云端有没有更新）。
                    CloudSync.resetAutoState(app);
                    CloudSync.startAutoSync(app);
                    if (cloudJson == null) {
                        String local = CloudBackup.buildJson(app, withKeys);
                        // 登录本身已经成功（账号和应用密码都验证过）；首份上传失败不能再报「登录失败」，
                        // 否则坚果云临时限流/流量额度不足时用户会以为账号填错了。
                        String uploadNote = "";
                        try {
                            CloudSync.uploadWith(base, user, pass, local);
                            CloudSync.markSynced(app);
                            uploadNote = "，已把本机数据上传（" + Math.max(1, local.getBytes("UTF-8").length / 1024) + " KB）";
                        } catch (Exception uploadFailed) {
                            uploadNote = "；首份备份暂未上传：" + uploadFailed.getMessage() + "，本机数据已保留，稍后自动重试";
                        }
                        final String msg = "登录成功" + uploadNote;
                        runOnUiThread(() -> {
                            Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show();
                            if (dialog != null) dialog.dismiss();
                            showCloudBackupDialog();
                        });
                        return;
                    }
                    final String parsed = cloudJson;
                    final JSONObject backup = CloudBackup.parse(parsed);
                    final boolean emptyLocal = Targets.load(getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE)).isEmpty();
                    if (emptyLocal) {
                        final String summary = CloudBackup.summary(backup);
                        CloudBackup.restore(app, parsed);
                        CloudSync.markSynced(app);
                        runOnUiThread(() -> {
                            Toast.makeText(MainActivity.this, "已登录，并从云端恢复：" + summary.replace("\n", " "), Toast.LENGTH_LONG).show();
                            recreate();
                        });
                    } else {
                        runOnUiThread(() -> {
                            if (dialog != null) dialog.dismiss();
                            showCloudLoginChoice(parsed, withKeys);
                        });
                    }
                } catch (Exception failed) {
                    final String msg = "登录失败：" + failed.getMessage();
                    runOnUiThread(() -> {
                        if (trigger != null) trigger.setEnabled(true);
                        showLoginFailure(msg);
                    });
                }
            }
        }).start();
    }

    private void showCloudLoginChoice(final String cloudJson, final boolean withKeys) {
        final Context app = getApplicationContext();
        String summary;
        try {
            summary = CloudBackup.summary(CloudBackup.parse(cloudJson));
        } catch (Exception failed) {
            Toast.makeText(this, "云端备份内容无效：" + failed.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }
        showTextDialog(new AlertDialog.Builder(this)
            .setTitle("云端已有备份")
            .setMessage(summary + "\n\n本机也有数据。要用云端覆盖本机，还是把本机上传覆盖云端？")
            .setNegativeButton("取消", null)
            .setNeutralButton("用本机覆盖云端", (d, w) -> cloudUploadCurrent(withKeys))
            .setPositiveButton("用云端恢复", (d, w) -> {
                try {
                    CloudBackup.restore(app, cloudJson);
                    CloudSync.markSynced(app);
                    Toast.makeText(MainActivity.this, "已从云端恢复，正在重新加载…", Toast.LENGTH_LONG).show();
                    recreate();
                } catch (Exception failed) {
                    Toast.makeText(MainActivity.this, "恢复失败：" + failed.getMessage(), Toast.LENGTH_LONG).show();
                }
            }));
    }

    private void cloudUploadCurrent(final boolean withKeys) {
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                String message;
                try {
                    String json = CloudBackup.buildJson(app, withKeys);
                    CloudSync.uploadSaved(app, json);
                    CloudSync.markSynced(app);
                    message = "已用本机数据覆盖云端（" + Math.max(1, json.getBytes("UTF-8").length / 1024) + " KB）";
                } catch (Exception failed) {
                    message = "上传失败：" + failed.getMessage();
                }
                final String text = message;
                runOnUiThread(() -> Toast.makeText(MainActivity.this, text, Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private void cloudUploadNow(final TextView trigger, final AlertDialog dialog) {
        final Context app = getApplicationContext();
        final boolean withKeys = CloudBackup.includeKeys(this);
        trigger.setEnabled(false);
        new Thread(new Runnable() {
            @Override public void run() {
                String message;
                boolean ok = false;
                try {
                    String json = CloudBackup.buildJson(app, withKeys);
                    CloudSync.uploadSaved(app, json);
                    CloudSync.markSynced(app);
                    ok = true;
                    message = "已上传到云端（" + Math.max(1, json.getBytes("UTF-8").length / 1024) + " KB）";
                } catch (Exception failed) {
                    message = "上传失败：" + failed.getMessage();
                }
                final String text = message;
                final boolean success = ok;
                runOnUiThread(() -> {
                    Toast.makeText(MainActivity.this, text, Toast.LENGTH_LONG).show();
                    if (success && dialog != null) {
                        dialog.dismiss();
                        showCloudBackupDialog();
                    } else {
                        trigger.setEnabled(true);
                    }
                });
            }
        }).start();
    }

    private void cloudRestoreNow(final TextView trigger, final AlertDialog dialog) {
        final Context app = getApplicationContext();
        trigger.setEnabled(false);
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final String json = CloudSync.fetchSaved(app);
                    if (json == null) {
                        runOnUiThread(() -> {
                            trigger.setEnabled(true);
                            Toast.makeText(MainActivity.this, "云端还没有备份，请先上传本机到云端", Toast.LENGTH_LONG).show();
                        });
                        return;
                    }
                    final String summary = CloudBackup.summary(CloudBackup.parse(json));
                    runOnUiThread(() -> {
                        trigger.setEnabled(true);
                        showTextDialog(new AlertDialog.Builder(MainActivity.this)
                            .setTitle("从云端恢复？")
                            .setMessage(summary + "\n\n会用云端备份覆盖本机的跟单员、设置、成交档案与自动跟单记录。")
                            .setNegativeButton("取消", null)
                            .setPositiveButton("覆盖并恢复", (d, w) -> {
                                try {
                                    CloudBackup.restore(app, json);
                                    CloudSync.markSynced(app);
                                    Toast.makeText(MainActivity.this, "已从云端恢复，正在重新加载…", Toast.LENGTH_LONG).show();
                                    recreate();
                                } catch (Exception failed) {
                                    Toast.makeText(MainActivity.this, "恢复失败：" + failed.getMessage(), Toast.LENGTH_LONG).show();
                                }
                            }));
                    });
                } catch (Exception failed) {
                    final String msg = "读取云端备份失败：" + failed.getMessage();
                    runOnUiThread(() -> {
                        trigger.setEnabled(true);
                        Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show();
                    });
                }
            }
        }).start();
    }

    private void startBackupExport() {
        try {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_TITLE, CloudBackup.fileName(System.currentTimeMillis()));
            startActivityForResult(intent, 4201);
        } catch (Exception failed) {
            Toast.makeText(this, "无法打开文件选择器：" + failed.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void exportBackupTo(final Uri uri, final int flags) {
        final boolean withKeys = CloudBackup.includeKeys(this);
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                String message;
                try {
                    String json = CloudBackup.buildJson(app, withKeys);
                    if (CloudBackup.writeToUri(app, uri, json)) {
                        boolean remembered = CloudBackup.rememberUri(app, uri, flags);
                        CloudBackup.markLast(app, System.currentTimeMillis());
                        int kb = Math.max(1, json.getBytes("UTF-8").length / 1024);
                        message = "已导出备份（" + kb + " KB）" + (remembered ? "，以后退出 App 会自动更新它" : "");
                    } else {
                        message = "导出失败：写不进这个文件";
                    }
                } catch (Exception failed) {
                    message = "导出失败：" + failed.getMessage();
                }
                final String text = message;
                runOnUiThread(() -> Toast.makeText(MainActivity.this, text, Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private void startBackupImport() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, 4202);
        } catch (Exception failed) {
            Toast.makeText(this, "无法打开文件选择器：" + failed.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void importBackupFrom(final Uri uri) {
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final String json = CloudBackup.readFromUri(app, uri);
                    CloudBackup.parse(json);
                    runOnUiThread(() -> confirmRestoreBackup(json));
                } catch (Exception failed) {
                    runOnUiThread(() -> Toast.makeText(MainActivity.this, "读取备份失败：" + failed.getMessage(), Toast.LENGTH_LONG).show());
                }
            }
        }).start();
    }

    private void copyBackupCode(final TextView trigger) {
        trigger.setEnabled(false);
        final boolean withKeys = CloudBackup.includeKeys(this);
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                String message;
                try {
                    String json = CloudBackup.buildJson(app, withKeys);
                    String code = CloudBackup.toPortable(json);
                    ClipboardManager manager = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    manager.setPrimaryClip(ClipData.newPlainText("币安跟单监控备份", code));
                    message = "备份口令已复制（" + Math.max(1, code.length() / 1024) + " KB），发到另一台手机后用「从剪贴板恢复」";
                } catch (Exception failed) {
                    message = "生成备份口令失败：" + failed.getMessage();
                }
                final String text = message;
                runOnUiThread(() -> {
                    trigger.setEnabled(true);
                    Toast.makeText(MainActivity.this, text, Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    private void restoreFromClipboard() {
        try {
            ClipboardManager manager = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (manager == null || !manager.hasPrimaryClip() || manager.getPrimaryClip() == null
                || manager.getPrimaryClip().getItemCount() == 0) {
                Toast.makeText(this, "剪贴板里没有内容", Toast.LENGTH_SHORT).show();
                return;
            }
            CharSequence raw = manager.getPrimaryClip().getItemAt(0).coerceToText(this);
            final String text = raw == null ? "" : raw.toString().trim();
            if (text.isEmpty()) {
                Toast.makeText(this, "剪贴板里没有内容", Toast.LENGTH_SHORT).show();
                return;
            }
            new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        CloudBackup.parse(text);
                        runOnUiThread(() -> confirmRestoreBackup(text));
                    } catch (Exception failed) {
                        runOnUiThread(() -> Toast.makeText(MainActivity.this, "剪贴板内容不是有效备份：" + failed.getMessage(), Toast.LENGTH_LONG).show());
                    }
                }
            }).start();
        } catch (Exception failed) {
            Toast.makeText(this, "读剪贴板失败：" + failed.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void updateRememberedCloudFile(final TextView trigger) {
        final SharedPreferences prefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
        final String uriText = CloudBackup.rememberedUri(this);
        if (uriText.isEmpty()) return;
        trigger.setEnabled(false);
        final Context app = getApplicationContext();
        final boolean withKeys = CloudBackup.includeKeys(this);
        new Thread(new Runnable() {
            @Override public void run() {
                String message;
                try {
                    String json = CloudBackup.buildJson(app, withKeys);
                    if (CloudBackup.writeToUri(app, Uri.parse(uriText), json)) {
                        CloudBackup.markLast(app, System.currentTimeMillis());
                        int kb = Math.max(1, json.getBytes("UTF-8").length / 1024);
                        message = "已更新云端备份（" + kb + " KB）";
                    } else {
                        message = "更新失败：云端文件打不开，可重新「导出到文件 / 云盘」";
                    }
                } catch (Exception failed) {
                    message = "更新失败：" + failed.getMessage();
                }
                final String text = message;
                runOnUiThread(() -> {
                    trigger.setEnabled(true);
                    Toast.makeText(MainActivity.this, text, Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    private void confirmRestoreBackup(final String json) {
        String summary;
        try {
            summary = CloudBackup.summary(CloudBackup.parse(json));
        } catch (Exception failed) {
            Toast.makeText(this, "备份内容无效：" + failed.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }
        showTextDialog(new AlertDialog.Builder(this)
            .setTitle("从备份恢复？")
            .setMessage(summary + "\n\n会用这份备份覆盖本机的跟单员、设置、成交档案与自动跟单台账。备份里不含 API Key 时，本机已填写的 Key 会保留。")
            .setNegativeButton("取消", null)
            .setPositiveButton("覆盖并恢复", (dialog, which) -> {
                try {
                    CloudBackup.restore(getApplicationContext(), json);
                    Toast.makeText(this, "已恢复，正在重新加载…", Toast.LENGTH_LONG).show();
                    recreate();
                } catch (Exception failed) {
                    Toast.makeText(this, "恢复失败：" + failed.getMessage(), Toast.LENGTH_LONG).show();
                }
            }));
    }

    /** 一键导出备份到手机存储（不用系统文件选择器）：Download/ + App 专属备份目录。 */
    private void exportBackupToPhoneStorage() {
        final boolean withKeys = CloudBackup.includeKeys(this);
        final Context app = getApplicationContext();
        Toast.makeText(this, "正在导出备份…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override public void run() {
                String message;
                try {
                    String json = CloudBackup.buildJson(app, withKeys);
                    String where = CloudBackup.exportToPhoneStorage(app, json);
                    if (where != null) {
                        int kb = Math.max(1, json.getBytes("UTF-8").length / 1024);
                        message = "已导出备份 " + kb + " KB → " + where;
                    } else {
                        message = "导出失败：手机存储写不进去，请改用「导出备份到文件」";
                    }
                } catch (Exception failed) {
                    message = "导出失败：" + failed.getMessage();
                }
                final String text = message;
                runOnUiThread(() -> Toast.makeText(MainActivity.this, text, Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    /** 直接列出手机存储里的备份文件供选择恢复（不用系统文件选择器）。 */
    private void showLocalRestoreDialog() {
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                final List<CloudBackup.LocalBackup> files = CloudBackup.listLocalBackups(app);
                runOnUiThread(() -> {
                    if (files == null || files.isEmpty()) {
                        new AlertDialog.Builder(MainActivity.this)
                            .setTitle("手机存储里没找到备份")
                            .setMessage("App 只能自动列出它自己导出过的备份。\n用浏览器、微信下载来的备份文件，请点「打开文件选择器」到 Download 里选，或者改用备份口令恢复。")
                            .setNegativeButton("取消", null)
                            .setNeutralButton("粘贴备份口令", (d, w) -> showPasteBackupCodeDialog())
                            .setPositiveButton("打开文件选择器", (d, w) -> startBackupImport())
                            .show();
                        return;
                    }
                    String[] labels = new String[files.size() + 1];
                    SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA);
                    for (int i = 0; i < files.size(); i++) {
                        CloudBackup.LocalBackup f = files.get(i);
                        labels[i] = f.name + "\n" + fmt.format(new java.util.Date(f.time)) + " · " + Math.max(1, f.size / 1024) + " KB";
                    }
                    labels[files.size()] = "其他文件…（用系统文件选择器找）";
                    new AlertDialog.Builder(MainActivity.this)
                        .setTitle("选择要恢复的备份")
                        .setItems(labels, (d, which) -> {
                            if (which >= files.size()) startBackupImport();
                            else importLocalBackup(files.get(which));
                        })
                        .setNegativeButton("取消", null)
                        .show();
                });
            }
        }).start();
    }

    private void importLocalBackup(final CloudBackup.LocalBackup file) {
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final String json = CloudBackup.readLocalBackup(app, file);
                    CloudBackup.parse(json);
                    runOnUiThread(() -> confirmRestoreBackup(json));
                } catch (Exception failed) {
                    runOnUiThread(() -> Toast.makeText(MainActivity.this, "读取备份失败：" + failed.getMessage(), Toast.LENGTH_LONG).show());
                }
            }
        }).start();
    }

    /** 手动粘贴以 BCA1: 开头的备份口令恢复（不靠系统文件选择器，也不依赖剪贴板权限）。 */
    private void showPasteBackupCodeDialog() {
        final EditText input = new EditText(this);
        input.setHint("把另一台手机「复制备份口令」得到的文本粘贴到这里（BCA1: 开头）");
        input.setTextSize(12);
        input.setTextColor(INK);
        input.setHintTextColor(FAINT);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(4);
        input.setMaxLines(8);
        input.setBackground(fill(FIELD, 14));
        input.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(12), dp(18), 0);
        box.addView(input, params(-1, -2));
        new AlertDialog.Builder(this)
            .setTitle("粘贴备份口令恢复")
            .setView(box)
            .setNegativeButton("取消", null)
            .setPositiveButton("下一步", (d, w) -> {
                final String text = input.getText().toString().trim();
                if (text.isEmpty()) {
                    Toast.makeText(MainActivity.this, "还没有粘贴备份口令", Toast.LENGTH_SHORT).show();
                    return;
                }
                new Thread(new Runnable() {
                    @Override public void run() {
                        try {
                            CloudBackup.parse(text);
                            runOnUiThread(() -> confirmRestoreBackup(text));
                        } catch (Exception failed) {
                            runOnUiThread(() -> Toast.makeText(MainActivity.this, "备份口令无效：" + failed.getMessage(), Toast.LENGTH_LONG).show());
                        }
                    }
                }).start();
            })
            .show();
    }

    /** 统计时间范围起点：0 表示今天本地零点，否则是现在往前 N 天。 */
    private long statsRangeStart(int rangeDays) {
        long now = System.currentTimeMillis();
        if (rangeDays > 0) return now - rangeDays * 24L * 60L * 60L * 1000L;
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    /** 盈亏文字颜色：正绿、负红、零灰。 */
    private static int statsPnlColor(double value) {
        if (value > 0.005) return GREEN;
        if (value < -0.005) return RED;
        return MUTED;
    }

    /** 把跟单员 / 币种的盈亏排行塞进容器。 */
    private void fillStatsBuckets(LinearLayout box, String title, List<FollowStats.Bucket> buckets, boolean byLabel) {
        if (buckets == null || buckets.isEmpty()) return;
        LinearLayout.LayoutParams titleParams = params(-1, -2);
        titleParams.topMargin = dp(10);
        box.addView(text(title, 12, MUTED), titleParams);
        int max = Math.min(6, buckets.size());
        for (int i = 0; i < max; i++) {
            FollowStats.Bucket b = buckets.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setBackground(fill(CARD, 14));
            row.setPadding(dp(12), dp(9), dp(12), dp(9));
            LinearLayout.LayoutParams rowParams = params(-1, -2);
            rowParams.topMargin = dp(6);
            box.addView(row, rowParams);
            LinearLayout first = new LinearLayout(this);
            first.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(first, params(-1, -2));
            String name = b.key == null || b.key.isEmpty() ? "未知" : b.key;
            TextView nameView = text(name, 12, INK);
            nameView.setTypeface(Typeface.DEFAULT_BOLD);
            first.addView(nameView, new LinearLayout.LayoutParams(0, -2, 1f));
            first.addView(text(FollowStats.signedMoney(b.pnl), 12, statsPnlColor(b.pnl)),
                new LinearLayout.LayoutParams(-2, -2));
            StringBuilder meta = new StringBuilder();
            if (byLabel) meta.append("下单 ").append(b.orders).append(" 笔 · ");
            meta.append("平仓 ").append(b.closes).append(" 笔 · 胜率 ").append(bucketWinRate(b));
            if (!byLabel) meta.append(" · 下单 ").append(b.orders).append(" 笔");
            meta.append(" · 成交量 ").append(FollowStats.plainMoney(b.volume));
            LinearLayout.LayoutParams metaParams = params(-1, -2);
            metaParams.topMargin = dp(2);
            row.addView(text(meta.toString(), 10, MUTED), metaParams);
        }
        if (buckets.size() > max) {
            LinearLayout.LayoutParams moreParams = params(-1, -2);
            moreParams.topMargin = dp(4);
            box.addView(text("其余 " + (buckets.size() - max) + " 项略", 10, MUTED), moreParams);
        }
    }

    private static String bucketWinRate(FollowStats.Bucket b) {
        int decided = b.wins + b.losses;
        if (decided <= 0) return "—";
        return Math.round(b.wins * 100.0 / decided) + "%";
    }

    /** 最近平仓列表：时间、币种、多空、数量、开仓→平仓价与盈亏。 */
    private void fillStatsClosed(LinearLayout box, List<FollowStats.Closed> closed) {
        int max = Math.min(8, closed.size());
        SimpleDateFormat timeFormat = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA);
        for (int i = 0; i < max; i++) {
            FollowStats.Closed one = closed.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(2), dp(6), dp(2), dp(6));
            LinearLayout first = new LinearLayout(this);
            first.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(first, params(-1, -2));
            StringBuilder head = new StringBuilder();
            head.append(timeFormat.format(new java.util.Date(one.at))).append(" · ").append(one.symbol);
            if (one.side != null && !one.side.isEmpty()) head.append(" · ").append(one.side);
            first.addView(text(head.toString(), 12, INK), new LinearLayout.LayoutParams(0, -2, 1f));
            first.addView(text(FollowStats.signedMoney(one.pnl), 12, statsPnlColor(one.pnl)),
                new LinearLayout.LayoutParams(-2, -2));
            String detail = formatQty(one.qty) + " · " + formatPrice(one.entry) + " → " + formatPrice(one.exit);
            if (one.label != null && !one.label.isEmpty()) detail += " · " + one.label;
            LinearLayout.LayoutParams detailParams = params(-1, -2);
            detailParams.topMargin = dp(2);
            row.addView(text(detail, 10, MUTED), detailParams);
            box.addView(row, params(-1, -2));
        }
        if (closed.size() > max) {
            LinearLayout.LayoutParams moreParams = params(-1, -2);
            moreParams.topMargin = dp(4);
            box.addView(text("共 " + closed.size() + " 笔平仓，这里只列最近 " + max + " 笔", 10, MUTED), moreParams);
        }
    }

    private static String formatQty(double value) {
        if (Math.abs(value - Math.round(value)) < 0.0000001) return String.format(Locale.US, "%.0f", value);
        String out = String.format(Locale.US, "%.4f", value);
        while (out.length() > 0 && out.charAt(out.length() - 1) == '0') {
            out = out.substring(0, out.length() - 1);
        }
        if (out.length() > 0 && out.charAt(out.length() - 1) == '.') {
            out = out.substring(0, out.length() - 1);
        }
        return out;
    }

    private static String formatPrice(double value) {
        if (value >= 1000) return String.format(Locale.US, "%.1f", value);
        if (value >= 1) return String.format(Locale.US, "%.4f", value);
        return String.format(Locale.US, "%.6f", value);
    }

    /** 读取 [from, to] 内的合约资金流水；单次窗口按 7 天分段，每段最多翻 5 页，避免漏单。 */
    private static JSONArray fetchIncomeRange(FuturesApi api, long from, long to) throws IOException {
        JSONArray all = new JSONArray();
        long week = 7L * 24L * 60L * 60L * 1000L;
        long cursor = from;
        while (cursor <= to) {
            long end = Math.min(to, cursor + week - 1);
            int page = 1;
            while (true) {
                JSONArray rows = api.income(cursor, end, page, 1000);
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject row = rows.optJSONObject(i);
                    if (row != null) all.put(row);
                }
                if (rows.length() < 1000 || page >= 5) break;
                page++;
            }
            cursor = end + 1;
        }
        return all;
    }

    /** 跟单统计：交易所账单（真金白银口径）+ 本机台账（跟单员/币种/平仓还原）合在一页。 */
    /** 交易所当前未平仓位的只读快照。 */
    private static final class OpenPositionRow {
        String symbol = "";
        String qty = "";
        String sideName = "";
        boolean isLong;
        double entryPrice;
        double markPrice;
        double unrealized;
        double leverage;
        double liquidationPrice;
        double notional;
    }

    private static String positionQuantity(String raw) {
        try {
            java.math.BigDecimal value = new java.math.BigDecimal(raw.trim()).abs().stripTrailingZeros();
            if (value.scale() < 0) value = value.setScale(0);
            return value.toPlainString();
        } catch (Exception ignored) {
            return raw == null ? "" : raw.trim().replace("-", "");
        }
    }

    private static String positionNumber(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value) || value <= 0) return "—";
        java.math.BigDecimal decimal = java.math.BigDecimal.valueOf(value).stripTrailingZeros();
        if (decimal.scale() > 8) {
            decimal = decimal.setScale(8, java.math.RoundingMode.HALF_UP).stripTrailingZeros();
        }
        return decimal.toPlainString();
    }

    private static String positionMoney(double value) {
        return String.format(Locale.US, "%,.2f", Math.abs(value));
    }

    private static String positionPnlText(double value) {
        if (value > 0.0000001) return "浮盈 $" + positionMoney(value);
        if (value < -0.0000001) return "浮亏 $" + positionMoney(value);
        return "持平";
    }

    private View positionCard(OpenPositionRow row) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(fill(FIELD, 14));
        card.setPadding(dp(14), dp(12), dp(14), dp(12));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView symbol = text(row.symbol, 14, INK);
        symbol.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(symbol, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView side = text(row.sideName, 10, row.isLong ? GREEN : RED);
        side.setTypeface(Typeface.DEFAULT_BOLD);
        side.setGravity(Gravity.CENTER);
        side.setPadding(dp(7), dp(2), dp(7), dp(2));
        side.setBackground(fill(row.isLong ? GREEN_BG : RED_BG, 999));
        head.addView(side, new LinearLayout.LayoutParams(-2, -2));
        if (row.leverage > 0) {
            TextView lev = text(Math.round(row.leverage) + "×", 10, LEV_FG);
            lev.setTypeface(Typeface.DEFAULT_BOLD);
            lev.setGravity(Gravity.CENTER);
            lev.setPadding(dp(7), dp(2), dp(7), dp(2));
            lev.setBackground(fill(AMBER_BG, 999));
            LinearLayout.LayoutParams levParams = new LinearLayout.LayoutParams(-2, -2);
            levParams.leftMargin = dp(6);
            head.addView(lev, levParams);
        }
        card.addView(head, params(-1, -2));

        LinearLayout.LayoutParams lineParams = new LinearLayout.LayoutParams(-1, -2);
        lineParams.topMargin = dp(6);
        TextView priceLine = text("数量 " + row.qty + " · 开仓价 " + positionNumber(row.entryPrice)
            + " · 标记价 " + positionNumber(row.markPrice), 11, INK2);
        card.addView(priceLine, lineParams);

        StringBuilder pnl = new StringBuilder(positionPnlText(row.unrealized));
        if (row.notional > 0) pnl.append(" · 名义 ").append(positionMoney(row.notional)).append(" USDT");
        if (row.liquidationPrice > 0) pnl.append(" · 强平价 ").append(positionNumber(row.liquidationPrice));
        int pnlColor = row.unrealized > 0.0000001 ? GREEN : row.unrealized < -0.0000001 ? RED : DETAIL;
        LinearLayout.LayoutParams pnlParams = new LinearLayout.LayoutParams(-1, -2);
        pnlParams.topMargin = dp(3);
        card.addView(text(pnl.toString(), 11, pnlColor), pnlParams);
        return card;
    }

    /** 跟单页 → 持有仓位：只读展示当前环境的交易所未平仓位。 */
    private void showPositionsDialog(final int env) {
        final String envLabel = ApiEnvironment.label(env);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Color.TRANSPARENT);
        panel.setPadding(dp(20), dp(18), dp(20), dp(16));

        TextView title = text("持有仓位", 20, INK);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        panel.addView(title, params(-1, -2));
        LinearLayout.LayoutParams subParams = params(-1, -2);
        subParams.topMargin = dp(4);
        TextView subtitle = text(envLabel + " · 我的 API 账户当前未平仓位", 11, MUTED);
        subtitle.setGravity(Gravity.CENTER);
        panel.addView(subtitle, subParams);
        LinearLayout.LayoutParams summaryParams = params(-1, -2);
        summaryParams.topMargin = dp(12);
        final TextView summary = text("正在读取持有仓位…", 13, MUTED);
        summary.setGravity(Gravity.CENTER);
        panel.addView(summary, summaryParams);

        final LinearLayout positionsBox = new LinearLayout(this);
        positionsBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams boxParams = params(-1, -2);
        boxParams.topMargin = dp(10);
        panel.addView(positionsBox, boxParams);

        LinearLayout buttonRow = new LinearLayout(this);
        buttonRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowParams = params(-1, -2);
        rowParams.topMargin = dp(12);
        panel.addView(buttonRow, rowParams);
        final TextView refresh = action("刷新", SOFT, INK2);
        buttonRow.addView(refresh, new LinearLayout.LayoutParams(0, dp(44), 1f));
        final TextView close = action("关闭", SOFT, INK2);
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(0, dp(44), 1f);
        closeParams.leftMargin = dp(10);
        buttonRow.addView(close, closeParams);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.addView(panel);
        final AlertDialog dialog = new AlertDialog.Builder(this).setView(scroll).create();
        close.setOnClickListener(v -> dialog.dismiss());
        openFade(dialog);

        final int[] token = { 0 };
        final Runnable load = new Runnable() {
            @Override public void run() {
                final int myToken = ++token[0];
                summary.setText("正在读取" + envLabel + "持有仓位…");
                summary.setTextColor(MUTED);
                positionsBox.removeAllViews();
                TextView loading = text("正在读取…", 12, MUTED);
                loading.setGravity(Gravity.CENTER);
                loading.setPadding(0, dp(24), 0, dp(24));
                positionsBox.addView(loading, params(-1, -2));
                refresh.setEnabled(false);
                new Thread(() -> {
                    List<OpenPositionRow> rows = new ArrayList<>();
                    double totalPnl = 0;
                    String failureMessage = null;
                    try {
                        FuturesApi api = FuturesApi.forEnvironment(MainActivity.this, env);
                        if (!api.ready()) throw new IOException("这个环境没有可用的 API Key");
                        api.syncTime();
                        JSONArray data = api.positions();
                        for (int i = 0; i < data.length(); i++) {
                            JSONObject item = data.optJSONObject(i);
                            if (item == null) continue;
                            String symbol = item.optString("symbol", "").trim();
                            String rawAmount = item.optString("positionAmt", "0").trim();
                            double signed = AutoFollow.amount(rawAmount);
                            if (symbol.isEmpty() || Math.abs(signed) < 0.0000001) continue;
                            OpenPositionRow one = new OpenPositionRow();
                            one.symbol = symbol;
                            one.qty = positionQuantity(rawAmount);
                            String side = item.optString("positionSide", "");
                            if ("SHORT".equals(side)) one.isLong = false;
                            else if ("LONG".equals(side)) one.isLong = true;
                            else one.isLong = signed > 0;
                            one.sideName = one.isLong ? "多头" : "空头";
                            one.entryPrice = item.optDouble("entryPrice", 0);
                            one.markPrice = item.optDouble("markPrice", 0);
                            one.unrealized = item.optDouble("unRealizedProfit", 0);
                            one.leverage = item.optDouble("leverage", 0);
                            one.liquidationPrice = item.optDouble("liquidationPrice", 0);
                            double notional = item.optDouble("notional", 0);
                            if (notional == 0 && one.markPrice > 0) notional = Math.abs(signed) * one.markPrice;
                            one.notional = Math.abs(notional);
                            totalPnl += one.unrealized;
                            rows.add(one);
                        }
                        java.util.Collections.sort(rows, new java.util.Comparator<OpenPositionRow>() {
                            @Override public int compare(OpenPositionRow a, OpenPositionRow b) {
                                return a.symbol.compareToIgnoreCase(b.symbol);
                            }
                        });
                    } catch (Exception failure) {
                        failureMessage = failure.getMessage() == null
                            ? failure.getClass().getSimpleName() : failure.getMessage();
                    }
                    final List<OpenPositionRow> resultRows = rows;
                    final double finalPnl = totalPnl;
                    final String error = failureMessage;
                    runOnUiThread(() -> {
                        if (isFinishing() || myToken != token[0] || !dialog.isShowing()) return;
                        refresh.setEnabled(true);
                        positionsBox.removeAllViews();
                        if (error != null) {
                            summary.setText("读取持有仓位失败");
                            summary.setTextColor(RED);
                            String tip = (env == ApiEnvironment.DEMO && !error.contains("代理"))
                                ? "\n模拟交易内置直连线路暂时连不上：可稍后重试，或到「设置 → 网络」配置代理。" : "";
                            TextView failed = text("读取失败：" + error + tip, 12, RED);
                            failed.setGravity(Gravity.CENTER);
                            failed.setPadding(dp(4), dp(10), dp(4), dp(10));
                            positionsBox.addView(failed, params(-1, -2));
                            return;
                        }
                        if (resultRows.isEmpty()) {
                            summary.setText(envLabel + " · 当前没有持有仓位（空仓）");
                            summary.setTextColor(MUTED);
                            TextView empty = text("当前没有持有仓位", 13, MUTED);
                            empty.setGravity(Gravity.CENTER);
                            empty.setPadding(0, dp(24), 0, dp(24));
                            positionsBox.addView(empty, params(-1, -2));
                            return;
                        }
                        summary.setText("共 " + resultRows.size() + " 个持仓 · " + positionPnlText(finalPnl));
                        summary.setTextColor(finalPnl > 0.0000001 ? GREEN : finalPnl < -0.0000001 ? RED : INK2);
                        for (int i = 0; i < resultRows.size(); i++) {
                            LinearLayout.LayoutParams cardParams = params(-1, -2);
                            if (i > 0) cardParams.topMargin = dp(8);
                            positionsBox.addView(positionCard(resultRows.get(i)), cardParams);
                        }
                    });
                }, "positions-read").start();
            }
        };
        refresh.setOnClickListener(v -> load.run());
        load.run();
    }

    private void showFollowStatsDialog() {
        final int env = FuturesApi.environment(this);
        final String envLabel = ApiEnvironment.label(env);

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Color.TRANSPARENT);
        panel.setPadding(dp(20), dp(18), dp(20), dp(16));
        TextView title = text("跟单统计", 20, INK);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        panel.addView(title, params(-1, -2));
        LinearLayout.LayoutParams subParams = params(-1, -2);
        subParams.topMargin = dp(4);
        panel.addView(text("当前环境：" + envLabel + " · 交易所账单 + 本机跟单记录", 11, MUTED), subParams);

        final String[] rangeNames = { "今日", "近7天", "近30天", "近90天" };
        final int[] rangeDays = { 0, 7, 30, 90 };
        // 每次打开默认落在「今日」，跟用户当下的关注点一致。
        final int[] selected = { 0 };
        LinearLayout rangeRow = new LinearLayout(this);
        rangeRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rangeParams = params(-1, -2);
        rangeParams.topMargin = dp(10);
        panel.addView(rangeRow, rangeParams);
        final TextView[] rangeChips = new TextView[rangeNames.length];
        for (int i = 0; i < rangeNames.length; i++) {
            final int index = i;
            TextView chip = action(rangeNames[i], i == selected[0] ? PRIMARY_SOFT : FIELD,
                i == selected[0] ? PRIMARY : INK2);
            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(0, dp(36), 1f);
            if (i > 0) chipParams.leftMargin = dp(6);
            rangeRow.addView(chip, chipParams);
            rangeChips[i] = chip;
        }

        // ---- 交易所账单 ----
        LinearLayout exchangeCard = new LinearLayout(this);
        exchangeCard.setOrientation(LinearLayout.VERTICAL);
        exchangeCard.setBackground(fill(FIELD, 14));
        exchangeCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams exchangeParams = params(-1, -2);
        exchangeParams.topMargin = dp(12);
        panel.addView(exchangeCard, exchangeParams);
        LinearLayout exchangeHead = new LinearLayout(this);
        exchangeHead.setGravity(Gravity.CENTER_VERTICAL);
        exchangeCard.addView(exchangeHead, params(-1, -2));
        exchangeHead.addView(text("交易所账单 · 真金白银口径", 12, MUTED),
            new LinearLayout.LayoutParams(0, -2, 1f));
        final TextView exchangeRefresh = action("刷新", SOFT, INK2);
        // 之前用 64x30dp 的自定义 LayoutParams，但 button() 里 minHeight=44dp、左右各 12dp 内边距，
        // 「刷新」两个字被压得只剩一半。这里把最小尺寸清零、内边距收窄，再给足宽度。
        exchangeRefresh.setTextSize(12);
        exchangeRefresh.setTypeface(Typeface.DEFAULT_BOLD);
        exchangeRefresh.setMinHeight(0);
        exchangeRefresh.setMinimumHeight(0);
        exchangeRefresh.setMinWidth(0);
        exchangeRefresh.setMinimumWidth(0);
        exchangeRefresh.setPadding(dp(10), 0, dp(10), 0);
        LinearLayout.LayoutParams refreshParams = new LinearLayout.LayoutParams(dp(58), dp(30));
        refreshParams.leftMargin = dp(6);
        exchangeHead.addView(exchangeRefresh, refreshParams);
        final TextView exchangeBig = text("—", 26, INK);
        exchangeBig.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams bigParams = params(-1, -2);
        bigParams.topMargin = dp(6);
        exchangeCard.addView(exchangeBig, bigParams);
        exchangeCard.addView(text("净盈亏（含手续费、资金费）", 10, MUTED), params(-1, -2));
        final TextView exchangeLines = text("", 11, INK2);
        LinearLayout.LayoutParams linesParams = params(-1, -2);
        linesParams.topMargin = dp(8);
        exchangeCard.addView(exchangeLines, linesParams);

        // ---- 本机台账 ----
        LinearLayout ledgerCard = new LinearLayout(this);
        ledgerCard.setOrientation(LinearLayout.VERTICAL);
        ledgerCard.setBackground(fill(FIELD, 14));
        ledgerCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams ledgerParams = params(-1, -2);
        ledgerParams.topMargin = dp(10);
        panel.addView(ledgerCard, ledgerParams);
        ledgerCard.addView(text("本机台账 · 跟单订单还原", 12, MUTED), params(-1, -2));
        final TextView ledgerBig = text("—", 26, INK);
        ledgerBig.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams ledgerBigParams = params(-1, -2);
        ledgerBigParams.topMargin = dp(6);
        ledgerCard.addView(ledgerBig, ledgerBigParams);
        ledgerCard.addView(text("已平仓盈亏（不含手续费、资金费）", 10, MUTED), params(-1, -2));
        final TextView ledgerLines = text("", 11, INK2);
        LinearLayout.LayoutParams ledgerLinesParams = params(-1, -2);
        ledgerLinesParams.topMargin = dp(8);
        ledgerCard.addView(ledgerLines, ledgerLinesParams);

        final LinearLayout bucketBox = new LinearLayout(this);
        bucketBox.setOrientation(LinearLayout.VERTICAL);
        panel.addView(bucketBox, params(-1, -2));

        final TextView closedTitle = text("最近平仓", 12, MUTED);
        LinearLayout.LayoutParams closedTitleParams = params(-1, -2);
        closedTitleParams.topMargin = dp(10);
        panel.addView(closedTitle, closedTitleParams);
        final LinearLayout closedBox = new LinearLayout(this);
        closedBox.setOrientation(LinearLayout.VERTICAL);
        panel.addView(closedBox, params(-1, -2));

        LinearLayout.LayoutParams noteParams = params(-1, -2);
        noteParams.topMargin = dp(12);
        panel.addView(text("口径说明：交易所账单取 /fapi/v1/income，净盈亏 = 已实现盈亏 + 手续费 + 资金费，不含转账等其他流水；本机台账只统计本机记录过的跟单成功订单，按成交价用平均成本推算平仓盈亏，不含手续费、资金费，也不含手动交易。两边略有差异属正常。", 10, DETAIL), noteParams);

        TextView close = action("关闭", SOFT, INK2);
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(-1, dp(44));
        closeParams.topMargin = dp(12);
        panel.addView(close, closeParams);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.addView(panel);
        final AlertDialog dialog = new AlertDialog.Builder(this).setView(scroll).create();
        close.setOnClickListener(v -> dialog.dismiss());
        openFade(dialog);

        final int[] token = { 0 };
        final Runnable refresh = new Runnable() {
            @Override public void run() {
                final int myToken = ++token[0];
                final long from = statsRangeStart(rangeDays[selected[0]]);
                // 本机台账先算，瞬间出结果，不等网络。
                List<FollowLedger.Entry> entries = FollowLedger.load(getFilesDir());
                FollowStats.Summary local = FollowStats.compute(entries, env, from);
                ledgerBig.setText(FollowStats.signedMoney(local.realizedPnl));
                ledgerBig.setTextColor(statsPnlColor(local.realizedPnl));
                StringBuilder lsb = new StringBuilder();
                lsb.append("成功 ").append(local.successOrders).append(" 笔 · 跳过 ").append(local.skipped)
                    .append(" · 失败 ").append(local.failed).append(" · 成交额 ")
                    .append(FollowStats.plainMoney(local.volume));
                if (local.closes > 0) {
                    lsb.append("\n已平仓 ").append(local.closes).append(" 笔 · 胜率 ")
                        .append(Math.round(local.winRate())).append("%（").append(local.wins)
                        .append(" 胜 ").append(local.losses).append(" 亏）");
                    lsb.append("\n最大盈利 ").append(FollowStats.signedMoney(local.bestWin))
                        .append(" · 最大亏损 ").append(FollowStats.signedMoney(local.worstLoss));
                    lsb.append("\n平均盈利 ").append(FollowStats.signedMoney(local.avgWin()))
                        .append(" · 平均亏损 ").append(FollowStats.signedMoney(-local.avgLoss()));
                    double pf = local.profitFactor();
                    lsb.append(" · 盈亏比 ").append(Double.isInfinite(pf) ? "∞"
                        : String.format(Locale.US, "%.2f", pf));
                }
                ledgerLines.setText(lsb.toString());
                bucketBox.removeAllViews();
                fillStatsBuckets(bucketBox, "按跟单员", local.byLabel, true);
                fillStatsBuckets(bucketBox, "按币种", local.bySymbol, false);
                closedBox.removeAllViews();
                closedTitle.setVisibility(local.closed.isEmpty() ? View.GONE : View.VISIBLE);
                if (!local.closed.isEmpty()) fillStatsClosed(closedBox, local.closed);

                // 交易所账单走网络，单独异步。
                final FuturesApi api = FuturesApi.forEnvironment(MainActivity.this, env);
                if (!api.ready()) {
                    exchangeBig.setText("未填 Key");
                    exchangeBig.setTextSize(20);
                    exchangeBig.setTextColor(MUTED);
                    exchangeLines.setTextColor(MUTED);
                    exchangeLines.setText("当前「" + envLabel + "」没有保存 API Key，读不到交易所账单。到「跟单」页填好 Key 后，这里会显示净盈亏、手续费、资金费和账户余额。");
                    exchangeRefresh.setEnabled(true);
                    return;
                }
                exchangeBig.setText("读取中…");
                exchangeBig.setTextSize(20);
                exchangeBig.setTextColor(MUTED);
                exchangeLines.setTextColor(MUTED);
                exchangeLines.setText("正在读取" + envLabel + "交易所账单…");
                exchangeRefresh.setEnabled(false);
                final long to = System.currentTimeMillis();
                new Thread(new Runnable() {
                    @Override public void run() {
                        FollowStats.Income income = null;
                        String accountLine = "";
                        String error = null;
                        String updatedAt = new SimpleDateFormat("HH:mm:ss", Locale.CHINA)
                            .format(new java.util.Date(System.currentTimeMillis()));
                        try {
                            api.syncTime();
                            try {
                                JSONObject acct = api.account();
                                if (acct != null) {
                                    String line = "账户 · 钱包 " + FollowStats.plainMoney(acct.optDouble("totalWalletBalance", 0))
                                        + " USDT · 可用 " + FollowStats.plainMoney(acct.optDouble("availableBalance", 0));
                                    if (acct.has("totalUnrealizedProfit")) {
                                        line += " · 未实现 " + FollowStats.signedMoney(acct.optDouble("totalUnrealizedProfit", 0));
                                    }
                                    accountLine = line;
                                }
                            } catch (Exception ignoredAccount) {
                                // 账户快照拿不到不影响资金流水统计
                            }
                            JSONArray rows = fetchIncomeRange(api, from, to);
                            income = FollowStats.incomeIn(rows, from, 0L);
                        } catch (Exception failure) {
                            String detail = failure.getMessage() == null
                                ? failure.getClass().getSimpleName() : failure.getMessage();
                            if (detail.length() > 180) detail = detail.substring(0, 180) + "…";
                            error = detail;
                        }
                        final FollowStats.Income result = income;
                        final String accountText = accountLine;
                        final String failureText = error;
                        final String timeText = updatedAt;
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                if (isFinishing() || token[0] != myToken) return;
                                exchangeRefresh.setEnabled(true);
                                if (result == null) {
                                    exchangeBig.setText("读取失败");
                                    exchangeBig.setTextColor(RED);
                                    exchangeLines.setTextColor(RED);
                                    exchangeLines.setText("读取交易所账单失败：" + failureText + "\n本机台账不受影响；可点右上角「刷新」重试。");
                                    return;
                                }
                                exchangeBig.setTextSize(26);
                                exchangeBig.setText(FollowStats.signedMoney(result.net()));
                                exchangeBig.setTextColor(statsPnlColor(result.net()));
                                StringBuilder eb = new StringBuilder();
                                eb.append("已实现 ").append(FollowStats.signedMoney(result.realized))
                                    .append(" · 手续费 ").append(FollowStats.signedMoney(result.commission))
                                    .append(" · 资金费 ").append(FollowStats.signedMoney(result.funding));
                                if (Math.abs(result.other) > 0.005) {
                                    eb.append("\n其他流水 ").append(FollowStats.signedMoney(result.other))
                                        .append("（不计入净盈亏）");
                                }
                                if (result.events > 0) {
                                    int decided = result.wins + result.losses;
                                    eb.append("\n交易事件 ").append(result.events).append(" 次 · 盈利 ")
                                        .append(result.wins).append(" · 亏损 ").append(result.losses);
                                    if (decided > 0) {
                                        eb.append(" · 胜率 ").append(Math.round(result.wins * 100.0 / decided)).append("%");
                                    }
                                }
                                if (accountText != null && !accountText.isEmpty()) eb.append("\n").append(accountText);
                                eb.append("\n交易所账单 · 更新于 ").append(timeText);
                                exchangeLines.setTextColor(INK2);
                                exchangeLines.setText(eb.toString());
                            }
                        });
                    }
                }, "follow-stats-fetch").start();
            }
        };

        for (int i = 0; i < rangeNames.length; i++) {
            final int index = i;
            rangeChips[i].setOnClickListener(v -> {
                if (selected[0] == index) return;
                selected[0] = index;
                for (int j = 0; j < rangeChips.length; j++) {
                    boolean on = j == index;
                    rangeChips[j].setBackground(fill(on ? PRIMARY_SOFT : FIELD, 16));
                    rangeChips[j].setTextColor(on ? PRIMARY : INK2);
                }
                refresh.run();
            });
        }
        exchangeRefresh.setOnClickListener(v -> refresh.run());
        refresh.run();
    }

    private void showFollowLedgerDialog() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Color.TRANSPARENT);
        panel.setPadding(dp(20), dp(18), dp(20), dp(16));
        TextView title = text("自动跟单记录", 20, INK);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        panel.addView(title, params(-1, -2));
        LinearLayout.LayoutParams space = params(-1, -2); space.topMargin = dp(4);
        panel.addView(text("本机保存 · 自动跟单与「立即跟一轮」的每笔结果", 11, MUTED), space);

        LinearLayout summaryCard = new LinearLayout(this);
        summaryCard.setOrientation(LinearLayout.VERTICAL);
        summaryCard.setBackground(fill(FIELD, 14));
        summaryCard.setPadding(dp(14), dp(11), dp(14), dp(11));
        LinearLayout.LayoutParams cardParams = params(-1, -2); cardParams.topMargin = dp(12);
        panel.addView(summaryCard, cardParams);
        final TextView summaryTitle = text("", 14, INK);
        summaryTitle.setTypeface(Typeface.DEFAULT_BOLD);
        summaryCard.addView(summaryTitle, params(-1, -2));
        final TextView summaryLine = text("", 11, MUTED);
        LinearLayout.LayoutParams lineParams = params(-1, -2); lineParams.topMargin = dp(3);
        summaryCard.addView(summaryLine, lineParams);

        final List<FollowLedger.Entry> entries = new ArrayList<>();
        final TextView empty = text("还没有自动跟单记录。\n保存 Key 后点「立即跟一轮」，或开启跟单等跟单员下一批买入。", 12, MUTED);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(16), dp(28), dp(16), dp(28));
        panel.addView(empty, new LinearLayout.LayoutParams(-1, -2));

        final SimpleDateFormat ledgerTime = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA);
        final android.widget.ListView list = new android.widget.ListView(this);
        list.setDivider(new ColorDrawable(HAIR));
        list.setDividerHeight(1);
        list.setClipToPadding(false);
        final android.widget.BaseAdapter adapter = new android.widget.BaseAdapter() {
            public int getCount() { return entries.size(); }
            public Object getItem(int i) { return entries.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View recycled, android.view.ViewGroup parent) {
                FollowLedger.Entry entry = entries.get(i);
                LinearLayout card = new LinearLayout(MainActivity.this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setPadding(dp(2), dp(9), dp(2), dp(9));

                LinearLayout first = new LinearLayout(MainActivity.this);
                first.setGravity(Gravity.CENTER_VERTICAL);
                String status = FollowLedger.statusOf(entry);
                String badgeText;
                int badgeFg;
                int badgeBg;
                if (FollowLedger.STATUS_SUCCESS.equals(status)) {
                    badgeText = "成功"; badgeFg = GREEN; badgeBg = GREEN_BG;
                } else if (FollowLedger.STATUS_FAILED.equals(status)) {
                    badgeText = "失败"; badgeFg = RED; badgeBg = RED_BG;
                } else if (FollowLedger.STATUS_SHADOW.equals(status)
                        || FollowLedger.STATUS_PREVIEW.equals(status)) {
                    badgeText = "预览"; badgeFg = INK2; badgeBg = SOFT;
                } else {
                    badgeText = "跳过"; badgeFg = DETAIL; badgeBg = SOFT;
                }
                TextView badge = text(badgeText, 9.5f, badgeFg);
                badge.setTypeface(Typeface.DEFAULT_BOLD);
                badge.setGravity(Gravity.CENTER);
                badge.setPadding(dp(7), dp(2), dp(7), dp(2));
                badge.setBackground(fill(badgeBg, 6));
                first.addView(badge, new LinearLayout.LayoutParams(-2, -2));

                String verb = "BUY".equals(entry.side) ? "买入" : "SELL".equals(entry.side) ? "卖出" : "";
                StringBuilder main = new StringBuilder();
                if (!entry.symbol.isEmpty()) main.append(entry.symbol);
                if (!verb.isEmpty()) main.append(main.length() > 0 ? " · " : "").append(verb);
                if (!entry.qty.isEmpty()) main.append(" ").append(entry.qty);
                if (entry.notional > 0) main.append(" · ").append(ledgerMoney(entry.notional)).append(" USDT");
                // 买入绿色、卖出红色，和行情/持仓的涨绿跌红同一套口径。
                int sideColor = "BUY".equals(entry.side) ? GREEN : "SELL".equals(entry.side) ? RED : INK;
                TextView mainView = text(main.length() == 0 ? "—" : main.toString(), 13, sideColor);
                mainView.setTypeface(Typeface.DEFAULT_BOLD);
                LinearLayout.LayoutParams mainParams = new LinearLayout.LayoutParams(0, -2, 1f);
                mainParams.leftMargin = dp(8);
                first.addView(mainView, mainParams);
                card.addView(first, params(-1, -2));

                StringBuilder meta = new StringBuilder();
                if (entry.at > 0) meta.append(ledgerTime.format(new java.util.Date(entry.at)));
                if (!entry.label.isEmpty()) meta.append(meta.length() > 0 ? " · " : "").append(entry.label);
                meta.append(meta.length() > 0 ? " · " : "").append("manual".equals(entry.source) ? "手动" : "自动");
                String envLabel = FollowLedger.envLabel(entry);
                if ("live".equals(entry.mode)) meta.append(" · ").append(envLabel);
                else if ("shadow".equals(entry.mode) || "preview".equals(entry.mode))
                    meta.append(" · 预览 · ").append(envLabel);
                else if ("error".equals(entry.mode)) meta.append(" · 引擎异常 · ").append(envLabel);
                TextView metaView = text(meta.toString(), 10, MUTED);
                LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(-1, -2);
                metaParams.topMargin = dp(3);
                card.addView(metaView, metaParams);

                StringBuilder detail = new StringBuilder();
                if (entry.orderId != null && !entry.orderId.isEmpty() && !"0".equals(entry.orderId)) {
                    detail.append("订单 ").append(entry.orderId);
                    if (!entry.exchangeStatus.isEmpty()) detail.append(" · ").append(entry.exchangeStatus);
                    if (!entry.executedQty.isEmpty()) detail.append(" · 成交 ").append(entry.executedQty);
                    if (!entry.avgPrice.isEmpty()) detail.append(" @ ").append(entry.avgPrice);
                }
                // 失败\/跳过记录优先显示错误原因；固定金额备注附在后面，不能把原因盖掉。
                String reason = "";
                if (entry.error != null && !entry.error.isEmpty()) reason = entry.error;
                if (entry.note != null && !entry.note.isEmpty()) {
                    reason += (reason.isEmpty() ? "" : "\n") + entry.note;
                }
                if (!reason.isEmpty()) {
                    if (detail.length() > 0) detail.append("\n");
                    detail.append(reason);
                }
                if (detail.length() > 0) {
                    TextView detailView = text(detail.toString(), 10,
                        FollowLedger.STATUS_FAILED.equals(status) ? RED : DETAIL);
                    LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(-1, -2);
                    detailParams.topMargin = dp(3);
                    card.addView(detailView, detailParams);
                }
                return card;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= entries.size()) return;
            FollowLedger.Entry entry = entries.get(position);
            if (entry.orderId == null || entry.orderId.isEmpty() || "0".equals(entry.orderId)) {
                Toast.makeText(this, "这条没有可核对的交易所订单", Toast.LENGTH_SHORT).show();
                return;
            }
            verifyLedgerOrder(entry);
        });
        final LinearLayout listWrap = new LinearLayout(this);
        listWrap.setOrientation(LinearLayout.VERTICAL);
        listWrap.addView(list, new LinearLayout.LayoutParams(-1, dp(360)));
        panel.addView(listWrap, new LinearLayout.LayoutParams(-1, -2));

        final Runnable reload = new Runnable() {
            @Override public void run() {
                entries.clear();
                entries.addAll(FollowLedger.load(getFilesDir()));
                FollowLedger.Summary summary = FollowLedger.summarize(entries);
                if (summary.total() == 0) {
                    summaryTitle.setText("还没有记录");
                    summaryLine.setText("预览也会记录计划；真实下单成功会带交易所订单号");
                } else {
                    summaryTitle.setText("成功 " + summary.success + " · 失败 " + summary.failed
                        + " · 跳过 " + summary.skipped + " · 预览 " + (summary.shadow + summary.preview));
                    summaryLine.setText("成交名义 " + ledgerMoney(summary.liveNotional) + " USDT · 计划名义 "
                        + ledgerMoney(summary.planNotional) + " USDT · 最近 "
                        + new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new java.util.Date(summary.latestAt)));
                }
                adapter.notifyDataSetChanged();
                empty.setVisibility(entries.isEmpty() ? View.VISIBLE : View.GONE);
                listWrap.setVisibility(entries.isEmpty() ? View.GONE : View.VISIBLE);
                int height = Math.min(dp(360), Math.max(dp(64), entries.size() * dp(68) + dp(4)));
                list.getLayoutParams().height = height;
                list.requestLayout();
            }
        };

        LinearLayout bottom = new LinearLayout(this);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams bottomParams = params(-1, -2); bottomParams.topMargin = dp(14);
        panel.addView(bottom, bottomParams);
        TextView refresh = action("刷新", SOFT, INK2);
        bottom.addView(refresh, new LinearLayout.LayoutParams(0, dp(44), 1));
        TextView clear = action("清空记录", RED_BG, RED);
        LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(0, dp(44), 1);
        clearParams.leftMargin = dp(10);
        bottom.addView(clear, clearParams);
        final AlertDialog dialog = dialog(panel);
        refresh.setOnClickListener(v -> reload.run());
        clear.setOnClickListener(v -> {
            showTextDialog(new AlertDialog.Builder(MainActivity.this)
                .setTitle("清空自动跟单记录")
                .setMessage("只删除本机记录，不影响交易所里的订单和持仓。确定清空吗？")
                .setPositiveButton("清空", (d, w) -> {
                    FollowLedger.clear(getFilesDir());
                    reload.run();
                    Toast.makeText(MainActivity.this, "已清空", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null));
        });
        TextView close = action("关闭", SOFT, INK2);
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(-1, dp(44));
        closeParams.topMargin = dp(8);
        panel.addView(close, closeParams);
        close.setOnClickListener(v -> dialog.dismiss());
        openFade(dialog);
        reload.run();
    }

    /** 向交易所核对一条台账订单的真实状态。 */
    private void verifyLedgerOrder(final FollowLedger.Entry entry) {
        final AlertDialog wait = new AlertDialog.Builder(this)
            .setTitle("核对订单")
            .setMessage("正在向交易所查询 " + entry.orderId + " …")
            .create();
        openFade(wait);
        new Thread(() -> {
            String output;
            try {
                FuturesApi api = FuturesApi.forEnvironment(MainActivity.this, FollowLedger.envOf(entry));
                if (!api.ready()) throw new IOException("这个环境没有可用的 API Key");
                api.syncTime();
                JSONObject result = api.order(entry.symbol, entry.orderId);
                StringBuilder message = new StringBuilder();
                message.append("交易所状态：").append(result.optString("status", "—"));
                String executed = result.optString("executedQty", "");
                String avg = result.optString("avgPrice", "");
                if (!executed.isEmpty()) message.append("\n已成交 ").append(executed);
                if (!avg.isEmpty()) message.append(" · 均价 ").append(avg);
                output = message.toString();
            } catch (Exception failure) {
                output = "查询失败：" + (failure.getMessage() == null
                    ? failure.getClass().getSimpleName() : failure.getMessage());
            }
            final String message = output;
            runOnUiThread(() -> {
                wait.dismiss();
                if (isFinishing()) return;
                AlertDialog detail = new AlertDialog.Builder(MainActivity.this)
                    .setTitle(entry.symbol + " 订单核对")
                    .setMessage(message)
                    .setPositiveButton("知道了", null)
                    .create();
                openFade(detail);
            });
        }, "ledger-verify").start();
    }

    private static String ledgerMoney(double value) {
        return String.format(Locale.US, "%.2f", value);
    }

    private void showAppearanceDialog() {
        showAppearanceDialog(null);
    }

    /** 外观：跟随系统 / 浅色 / 深色，选完立刻重排版面。back 非空时按返回回到上一层。 */
    private void showAppearanceDialog(final Runnable back) {
        final SharedPreferences prefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
        int current = prefs.getInt(PREF_THEME, THEME_SYSTEM);
        final String[] labels = { "跟随系统", "浅色", "深色" };
        final int[] values = { THEME_SYSTEM, THEME_LIGHT, THEME_DARK };
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setBackgroundColor(Color.TRANSPARENT);
        panel.setPadding(dp(20), dp(18), dp(20), dp(16));
        TextView title = text("外观", 20, INK);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        panel.addView(title, params(-1, -2));
        LinearLayout.LayoutParams space = params(-1, -2); space.topMargin = dp(4);
        TextView note = text("跟随系统时会随手机的深色模式自动切换。", 11, MUTED);
        note.setGravity(Gravity.CENTER);
        panel.addView(note, space);
        final AlertDialog dialog = dialog(panel);
        for (int i = 0; i < labels.length; i++) {
            final int value = values[i];
            boolean on = current == value;
            TextView row = text((on ? "●  " : "○  ") + labels[i], 15, on ? INK : INK2);
            row.setGravity(Gravity.CENTER);
            row.setPadding(dp(16), dp(13), dp(16), dp(13));
            row.setBackground(fill(on ? PRIMARY_SOFT : FIELD, 999));
            LinearLayout.LayoutParams rowParams = params(-1, -2);
            rowParams.topMargin = dp(8);
            panel.addView(row, rowParams);
            row.setOnClickListener(v -> {
                prefs.edit().putInt(PREF_THEME, value).apply();
                dialog.dismiss();
                lastListSignature = "";
                recreate();
            });
        }
        backToParent(dialog, back);
        openFade(dialog);
    }

    private void showNetworkDialog() {
        final SharedPreferences prefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(20), dp(18), dp(20), dp(16));
        LinearLayout introCard = new LinearLayout(this);
        introCard.setOrientation(LinearLayout.VERTICAL);
        introCard.setBackground(fill(FIELD, 14));
        introCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        introCard.addView(text("优先用免 VPN 的 CloudFront 前置：把请求发到币安的 CloudFront 分发主机名，"
            + "Host 头仍为 www.binance.com，不需要挂系统 VPN。", 12, INK2), params(-1, -2));
        LinearLayout.LayoutParams introSpace = params(-1, -2); introSpace.topMargin = dp(6);
        introCard.addView(text("专用代理只作用于本应用的币安请求，不会修改系统 VPN 或全局网络。", 12, MUTED), introSpace);
        // 延迟是怎么算的要说清楚：否则用户只看到数字跳，不知道是不是真网络问题。
        LinearLayout.LayoutParams metricSpace = params(-1, -2); metricSpace.topMargin = dp(6);
        long lastMs = prefs.getLong("latency_ms", -1L);
        boolean lastOk = prefs.getBoolean("latency_ok", false);
        boolean warm = prefs.getBoolean("latency_warm", true);
        long probe = prefs.getLong("latency_probe", -1L);
        StringBuilder metric = new StringBuilder("延迟口径：只算一次请求的真实往返（发出请求 → 收到响应头），"
            + "不含握手、节流等待和多页合计。");
        if (lastOk && lastMs >= 0) {
            metric.append("\n当前 ").append(latencyText(lastMs))
                .append(warm ? "（复用长连接）" : "（本次刚建连，数字偏大属正常）");
        }
        if (probe > 0) metric.append("\n独立探针 ").append(probe).append(" ms");
        introCard.addView(text(metric.toString(), 11.5f, DETAIL), metricSpace);
        panel.addView(introCard, params(-1, -2));
        final CheckBox front = new CheckBox(this);
        front.setText("免 VPN：经 CloudFront 前置访问币安（推荐）");
        front.setTextSize(14);
        front.setTextColor(INK);
        front.setChecked(CopyWatchService.frontEnabled(prefs));
        LinearLayout.LayoutParams frontSpace = params(-1, -2); frontSpace.topMargin = dp(10);
        panel.addView(front, frontSpace);
        final TextView frontHostText = text("前置主机：" + CopyWatchService.savedFrontHost(prefs), 12,
            DETAIL);
        panel.addView(frontHostText, params(-1, -2));
        final TextView discover = button("重新发现前置主机");
        LinearLayout.LayoutParams discoverSpace = params(-1, -2); discoverSpace.topMargin = dp(8);
        panel.addView(discover, discoverSpace);
        discover.setOnClickListener(v -> {
            discover.setEnabled(false);
            frontHostText.setText("正在通过 DNS-over-HTTPS 查询 www.binance.com 的 CloudFront 主机…");
            new Thread(new Runnable() {
                @Override public void run() {
                    final String found = BinanceFrontRoute.discoverFrontHost(6000);
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (isFinishing()) return;
                            discover.setEnabled(true);
                            if (found.isEmpty()) {
                                frontHostText.setText("未查询到新的前置主机，继续使用 "
                                    + CopyWatchService.savedFrontHost(prefs));
                            } else {
                                prefs.edit().putString("front_host", found).apply();
                                frontHostText.setText("前置主机：" + found + "（已保存）");
                                loadSavedState();
                            }
                        }
                    });
                }
            }).start();
        });

        final boolean hasProxy = !prefs.getString("proxy_host", "").trim().isEmpty()
            && !prefs.getString("proxy_port", "").trim().isEmpty();
        final LinearLayout proxyBlock = new LinearLayout(this);
        proxyBlock.setOrientation(LinearLayout.VERTICAL);
        proxyBlock.setVisibility(hasProxy ? View.VISIBLE : View.GONE);
        final TextView proxyToggle = button(hasProxy
            ? "备用出口：自定义代理（已配置）· 点击内收" : "备用出口：自定义代理（高级）· 点击展开");
        LinearLayout.LayoutParams toggleSpace = params(-1, -2); toggleSpace.topMargin = dp(14);
        panel.addView(proxyToggle, toggleSpace);
        panel.addView(proxyBlock, params(-1, -2));
        proxyToggle.setOnClickListener(v -> {
            boolean show = proxyBlock.getVisibility() != View.VISIBLE;
            proxyBlock.setVisibility(show ? View.VISIBLE : View.GONE);
            proxyToggle.setText(show ? "备用出口：自定义代理 · 点击内收"
                : "备用出口：自定义代理（高级）· 点击展开");
        });

        TextView typeLabel = text("代理类型", 14, INK2);
        LinearLayout.LayoutParams space = params(-1, -2); space.topMargin = dp(10);
        proxyBlock.addView(typeLabel, space);
        final Spinner type = new Spinner(this);
        ArrayAdapter<String> adapter = pickerAdapter(new String[] { "HTTP CONNECT", "SOCKS5" });
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        type.setAdapter(adapter);
        type.setSelection("socks5".equals(prefs.getString("proxy_type", "http")) ? 1 : 0);
        proxyBlock.addView(type, params(-1, 48));

        TextView hostLabel = text("主机名或 IP", 14, INK2);
        space = params(-1, -2); space.topMargin = dp(10);
        proxyBlock.addView(hostLabel, space);
        final EditText host = new EditText(this);
        host.setSingleLine(true);
        host.setHint("例如 127.0.0.1 或代理域名");
        host.setText(prefs.getString("proxy_host", ""));
        host.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        host.setTextSize(14); host.setTextColor(INK); host.setHintTextColor(FAINT);
        host.setGravity(Gravity.CENTER_VERTICAL);
        host.setBackground(fill(FIELD, 14));
        host.setPadding(dp(14), 0, dp(14), 0);
        proxyBlock.addView(host, params(-1, 48));

        TextView portLabel = text("端口", 14, INK2);
        space = params(-1, -2); space.topMargin = dp(10);
        proxyBlock.addView(portLabel, space);
        final EditText port = new EditText(this);
        port.setSingleLine(true);
        port.setHint("例如 7890");
        port.setText(prefs.getString("proxy_port", ""));
        port.setInputType(InputType.TYPE_CLASS_NUMBER);
        port.setTextSize(14); port.setTextColor(INK); port.setHintTextColor(FAINT);
        port.setGravity(Gravity.CENTER_VERTICAL);
        port.setBackground(fill(FIELD, 14));
        port.setPadding(dp(14), 0, dp(14), 0);
        proxyBlock.addView(port, params(-1, 48));

        final TextView result = text("", 13, DETAIL);
        result.setVisibility(View.GONE);
        space = params(-1, -2); space.topMargin = dp(10);
        panel.addView(result, space);

        final TextView test = button("测一下当前通道的往返延迟");
        space = params(-1, -2); space.topMargin = dp(8);
        panel.addView(test, space);
        test.setOnClickListener(v -> {
            String hostText = host.getText().toString().trim();
            String portText = port.getText().toString().trim();
            Proxy selected = null;
            if (!hostText.isEmpty() || !portText.isEmpty()) {
                try {
                    selected = BinanceProxyConfig.parse(type.getSelectedItemPosition() == 1 ? "socks5" : "http",
                        hostText, portText);
                } catch (IllegalArgumentException e) {
                    Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                    return;
                }
            }
            final String frontHost = selected == null && front.isChecked()
                ? CopyWatchService.savedFrontHost(prefs) : null;
            final Proxy proxyForTest = selected;
            final String route = selected != null ? "经代理 " + hostText + ":" + portText
                : frontHost != null ? "前置 " + frontHost : "直连";
            test.setEnabled(false);
            result.setVisibility(View.VISIBLE);
            result.setText("正在测量，最多 3 次…（" + route + "）");
            new Thread(new Runnable() {
                @Override public void run() {
                    final int runs = 3;
                    final LatencyMeter.Samples samples = new LatencyMeter.Samples();
                    final long[] handshakes = new long[runs];
                    String failure = "";
                    for (int i = 0; i < runs; i++) {
                        try {
                            FrontProbe.Result probe = frontHost != null
                                ? FrontProbe.ping(frontHost, BinanceFrontRoute.API_HOST, PositionHistory.PATH, 6000)
                                : FrontProbe.pingHttp(proxyForTest, FuturesApi.API_HOST, "/fapi/v1/time", 6000);
                            samples.add(probe.rttMs);
                            handshakes[i] = probe.handshakeMs;
                        } catch (Exception e) {
                            failure = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                        }
                    }
                    final String failureText = failure;
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (isFinishing()) return;
                            test.setEnabled(true);
                            result.setVisibility(View.VISIBLE);
                            if (samples.isEmpty()) {
                                result.setText("测量失败 · " + route + (failureText.isEmpty() ? "" : " · " + failureText));
                                return;
                            }
                            long best = samples.latest();
                            for (Long value : samples.values) best = Math.min(best, value);
                            result.setText("通道 " + route + "\n往返 " + samples.median() + " ms · "
                                + LatencyMeter.gradeText(samples.median())
                                + " · 最快 " + best + " ms · 握手 " + handshakes[0] + " ms（3 次取中位）");
                        }
                    });
                }
            }).start();
        });

        final TextView clear = button("清除代理配置（回到前置）");
        space = params(-1, -2); space.topMargin = dp(8);
        proxyBlock.addView(clear, space);
        clear.setOnClickListener(v -> {
            prefs.edit().remove("proxy_type").remove("proxy_host").remove("proxy_port").apply();
            host.setText(""); port.setText(""); type.setSelection(0);
            result.setVisibility(View.VISIBLE);
            result.setText("已清除代理配置，继续使用前置通道。");
            loadSavedState();
            if (prefs.getBoolean("active", false)) {
                sendServiceCommand(CopyWatchService.ACTION_CHECK, CopyWatchService.savedInput(prefs));
            }
        });

        LinearLayout bottom = new LinearLayout(this);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams bottomSpace = params(-1, -2); bottomSpace.topMargin = dp(14);
        panel.addView(bottom, bottomSpace);
        TextView cancel = action("取消", SOFT, INK2);
        bottom.addView(cancel, new LinearLayout.LayoutParams(0, dp(44), 1));
        TextView save = action("保存", PRIMARY, ON_PRIMARY);
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(0, dp(44), 1);
        saveParams.leftMargin = dp(10);
        bottom.addView(save, saveParams);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(panel);
        final AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("币安专用网络通道")
            .setView(scroll)
            .create();
        cancel.setOnClickListener(v -> dialog.dismiss());
        save.setOnClickListener(v -> {
            String hostText = host.getText().toString().trim();
            String portText = port.getText().toString().trim();
            if (hostText.isEmpty() && portText.isEmpty()) {
                prefs.edit().remove("proxy_type").remove("proxy_host").remove("proxy_port")
                    .putBoolean("front_enabled", front.isChecked()).apply();
                loadSavedState();
                dialog.dismiss();
                if (prefs.getBoolean("active", false)) {
                    sendServiceCommand(CopyWatchService.ACTION_CHECK, CopyWatchService.savedInput(prefs));
                }
                return;
            }
            try {
                BinanceProxyConfig.parse(type.getSelectedItemPosition() == 1 ? "socks5" : "http", hostText, portText);
            } catch (IllegalArgumentException e) {
                Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                return;
            }
            prefs.edit().putString("proxy_type", type.getSelectedItemPosition() == 1 ? "socks5" : "http")
                .putString("proxy_host", hostText).putString("proxy_port", portText)
                .putBoolean("front_enabled", front.isChecked()).apply();
            loadSavedState();
            dialog.dismiss();
            if (prefs.getBoolean("active", false)) {
                sendServiceCommand(CopyWatchService.ACTION_CHECK, CopyWatchService.savedInput(prefs));
            }
        });
        centerSettingsText(panel);
        openFade(dialog);
    }

    /** 下拉刷新：直接按当前查看的跟单员拉一次，不弹输入卡。 */
    private void pullRefresh() {
        String input = address.getText().toString().trim();
        if (TradeHistorySupport.Target.parse(input) == null) {
            SharedPreferences prefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
            input = CopyWatchService.savedInput(prefs);
        }
        if (TradeHistorySupport.Target.parse(input) == null) return;
        showPullBar();
        sendServiceCommand(CopyWatchService.ACTION_CHECK, input);
        // 网络慢时也不会一直转：最多 12 秒收起来。
        handler.postDelayed(this::hidePullBar, 12_000L);
    }

    /** 下拉指示器展开：高度 0 → 44dp，转圈开始转。 */
    private void showPullBar() {
        if (pullBar == null) return;
        pullRunning = true;
        pullShownAt = System.currentTimeMillis();
        pullLabel.setText("正在刷新…");
        pullSpinner.setVisibility(View.VISIBLE);
        pullBar.setVisibility(View.VISIBLE);
        pullBar.animate().cancel();
        pullBar.setAlpha(0f);
        pullBar.setTranslationY(-dp(10));
        pullBar.animate().alpha(1f).translationY(0f).setDuration(160).start();
    }

    /** 收起：先换文案再收高度，转圈停掉。 */
    private void hidePullBar() {
        if (pullBar == null || !pullRunning) return;
        pullRunning = false;
        pullSpinner.setVisibility(View.GONE);
        pullLabel.setTextColor(GREEN);
        pullLabel.setText("已刷新");
        // 「已刷新」亮 600ms，然后淡出收起。
        handler.postDelayed(() -> {
            pullLabel.setTextColor(MUTED);
            pullBar.animate().cancel();
            pullBar.animate().alpha(0f).setDuration(220)
                .withEndAction(() -> pullBar.setVisibility(View.GONE)).start();
        }, 600L);
    }

    private void sendServiceCommand(String action, String input) {
        Intent intent = new Intent(this, CopyWatchService.class).setAction(action);
        if (input != null) intent.putExtra(CopyWatchService.EXTRA_TARGET, input);
        try {
            if (Build.VERSION.SDK_INT >= 26 && !CopyWatchService.ACTION_STOP.equals(action)) {
                Context.class.getMethod("startForegroundService", Intent.class).invoke(this, intent);
            } else startService(intent);
        } catch (Exception e) {
            status.setText("无法启动监控服务，请重新打开应用后再试");
            Toast.makeText(this, "服务启动失败", Toast.LENGTH_LONG).show();
        }
    }

    /** 应用在前台时也弹一条系统弹窗：系统通知被厂商压掉时，界面里仍然第一时间能看到。 */
    /** 点交易通知进入 App：取出通知里的内容，清掉 extras 防界面重建时重复弹。 */
    private void consumeAlertIntent(Intent intent) {
        if (intent == null || !CopyWatchService.ACTION_OPEN_ALERT.equals(intent.getAction())) return;
        String kind = intent.getStringExtra(CopyWatchService.ALERT_KIND);
        String title = intent.getStringExtra(CopyWatchService.ALERT_TITLE);
        String body = intent.getStringExtra(CopyWatchService.ALERT_BODY);
        intent.removeExtra(CopyWatchService.ALERT_KIND);
        intent.removeExtra(CopyWatchService.ALERT_TITLE);
        intent.removeExtra(CopyWatchService.ALERT_BODY);
        if (title == null || title.isEmpty()) return;
        pendingAlertKind = kind;
        pendingAlertTitle = title;
        pendingAlertBody = body;
        handler.postDelayed(this::maybeShowPendingAlert, 350L);
    }

    /** 等登录门/首次引导关闭后再弹通知内容，避免两层弹窗叠在一起。 */
    private void maybeShowPendingAlert() {
        if (pendingAlertTitle == null || isFinishing()) return;
        if (loginGateShowing || (setupDialog != null && setupDialog.isShowing())) return;
        String kind = pendingAlertKind;
        String title = pendingAlertTitle;
        String body = pendingAlertBody;
        pendingAlertKind = null;
        pendingAlertTitle = null;
        pendingAlertBody = null;
        showAlertPopup(kind, title, body);
    }

    private void showAlertPopup(String kind, String title, String body) {
        if (isFinishing() || title == null) return;
        if (alertPopup != null) {
            cancelAutoDismiss(alertPopup);
            if (alertPopup.isShowing()) {
                try { alertPopup.dismiss(); } catch (Exception ignored) {}
            }
        }
        String heading = "close".equals(kind) ? "平仓 / 减仓提醒" : "开仓 / 加仓提醒";
        String message = title + (body == null || body.isEmpty() ? "" : "\n\n" + body);
        AlertDialog dialog = showTextDialog(new AlertDialog.Builder(this)
            .setTitle(heading)
            .setMessage(message)
            .setPositiveButton("知道了", null));
        alertPopup = dialog;
        attachAlertAutoDismiss(dialog, 5);
    }

    private void registerUpdates() {
        updates = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                if (CopyWatchService.ACTION_UPDATE.equals(intent.getAction())) loadSavedState();
                else if (CloudSync.ACTION_CLOUD_RESTORED.equals(intent.getAction())) {
                    // 另一台手机改的数据已经写回本机：重排列表、chips 与跟单页状态。
                    lastListSignature = "";
                    lastChipsSignature = "";
                    lastFollowChipSignature = "";
                    lastListTargetIdentity = "";
                    loadSavedState();
                    refreshFollowPageStatus();
                }
                else if (CopyWatchService.ACTION_ALERT.equals(intent.getAction())) {
                    showAlertPopup(intent.getStringExtra(CopyWatchService.ALERT_KIND),
                        intent.getStringExtra(CopyWatchService.ALERT_TITLE),
                        intent.getStringExtra(CopyWatchService.ALERT_BODY));
                }
            }
        };
        IntentFilter filter = new IntentFilter(CopyWatchService.ACTION_UPDATE);
        filter.addAction(CopyWatchService.ACTION_ALERT);
        filter.addAction(CloudSync.ACTION_CLOUD_RESTORED);
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                Context.class.getMethod("registerReceiver", BroadcastReceiver.class, IntentFilter.class, int.class)
                    .invoke(this, updates, filter, 4); // RECEIVER_NOT_EXPORTED
                return;
            } catch (Exception ignored) {}
        }
        registerReceiver(updates, filter);
    }

    /** 自动跟单状态里的 hasKey：新版本写在 detail 里，老版本写在顶层，两处都认。 */
    private static boolean stateHasKey(JSONObject state) {
        if (state == null) return false;
        if (state.optBoolean("hasKey", false)) return true;
        JSONObject detail = state.optJSONObject("detail");
        return detail != null && detail.optBoolean("hasKey", false);
    }

    /** 自动跟单状态条的文字与配色：监控页 followBar 与跟单页状态块共用同一套口径。 */
    private static final class FollowLine {
        final String text;
        final int color;
        FollowLine(String text, int color) { this.text = text; this.color = color; }
    }

    private FollowLine followLine(SharedPreferences prefs, TargetItem item) {
        int env = FuturesApi.environment(this);
        boolean keys = ApiKeyStore.hasKeys(this, env);
        String modeLabel = item.modeLabel();
        String message;
        int color;
        long failAt = prefs.getLong("fail_at:" + item.identity(), 0L);
        long stateAt = 0L;
        JSONObject engineState = AutoFollow.state(this, item.identity());
        if (engineState != null) stateAt = engineState.optLong("at", 0L);
        if (failAt > stateAt && System.currentTimeMillis() - failAt < 180_000L) {
            message = modeLabel + " · 成交抓取暂时繁忙，正在自动重试（保留上次数据）";
            color = RED;
        } else if (!keys) {
            // 旧 Key 跑出来的「已下单」状态不能拿来冒充当前状态：没 Key 时只认预览文本。
            boolean stateHadKey = stateHasKey(engineState);
            String preview = stateHadKey ? "" : AutoFollow.text(this, item.identity());
            message = preview.isEmpty() ? modeLabel + " · 未填 API Key（点这里）" : preview;
            // 「未填 Key」是待办提示，不是错误：走次级文字色，红色只留给真正的失败。
            color = Miuix.onSurfaceSummary();
        } else {
            // 上一轮状态是「未填 Key 预览」时，即使 Key 刚保存还没跑新的一轮，
            // 也绝不能继续显示「未填 Key 预览」；改为如实提示等待下一轮检测。
            boolean stalePreview = !stateHasKey(engineState)
                || "preview".equals(engineState.optString("mode"));
            String state = stalePreview ? "" : AutoFollow.text(this, item.identity());
            message = state.isEmpty() || state.startsWith("待填")
                ? modeLabel + " · Key 已保存，等待下一轮检测后同步" : state;
            boolean engineError = engineState != null && "error".equals(engineState.optString("mode"));
            color = engineError ? RED : PRIMARY;
        }
        String envLabel = ApiEnvironment.label(env);
        if (!message.contains(envLabel)) message = envLabel + " · " + message;
        return new FollowLine(message, color);
    }

    /** 监控页不再显示自动跟单状态条（跟单状态只在「跟单」页看），这里只同步跟单页状态块。 */
    private void refreshFollowBar() {
        refreshFollowState();
    }

    /**
     * 秒级实时价引擎：一条常驻线程，按单调时钟每个整秒发一拍（与网络快慢解耦）。
     * 每拍一个批量请求 /fapi/v1/ticker/price?symbols=[...]（约 60 字节/品种），
     * 一轮最多等 2.5 秒；慢过 2.5 秒的这一拍直接放弃，下一拍照常发新请求并另起连接，
     * 所以界面永远不会被一个卡住的请求拖成「几秒才动一次」。
     */
    private final java.util.concurrent.atomic.AtomicBoolean priceFetching =
        new java.util.concurrent.atomic.AtomicBoolean(false);
    private volatile boolean priceEngineRunning;
    private volatile int debugCount;
    private final java.util.concurrent.atomic.AtomicBoolean slowFetching =
        new java.util.concurrent.atomic.AtomicBoolean(false);

    private Thread engineThread;

    private void startPriceEngine() {
        android.util.Log.i("CopyPrice", "startPriceEngine running=" + priceEngineRunning
            + " engine=" + (engineThread != null ? engineThread.getName() + "/" + engineThread.isAlive() + "/" + engineThread.getState() : "null"));
        if (priceEngineRunning && engineThread != null && engineThread.isAlive()) return;
        priceEngineRunning = true;
        if (engineThread != null && engineThread.isAlive()) engineThread.interrupt();
        final Thread t = new Thread(new Runnable() {
            @Override public void run() {
                int beats = 0;
                // 对齐到下一个整秒再开始，之后每拍都落在整秒附近（日志时间 .0xx 便于对时）。
                long align = 1_000L - (System.currentTimeMillis() % 1_000L);
                if (align > 0 && align < 1_000L) {
                    try { Thread.sleep(align); } catch (InterruptedException stop) { return; }
                }
                android.util.Log.i("CopyPrice", "engine loop entered running=" + priceEngineRunning + " mono=" + priceFetchMono + " nowMono=" + System.nanoTime() / 1_000_000L);
                while (priceEngineRunning && !Thread.currentThread().isInterrupted()) {
                    long tickStart = System.nanoTime();
                    long gap = PriceTicker.MIN_INTERVAL_MS;
                    if (priceFailures > 0) gap = Math.min(8_000L, PriceTicker.MIN_INTERVAL_MS << Math.min(3, priceFailures));
                    try {
                        long nowMs = System.currentTimeMillis();
                        long nowMono = System.nanoTime() / 1_000_000L;
                        if (beats < 3) android.util.Log.i("CopyPrice", "loop diff=" + (nowMono - priceFetchMono) + " gap=" + gap);
                        if (nowMono - priceFetchMono >= gap || priceFetchMono == 0L) {
                            beats++;
                            // 本拍选品：LRU（最久没刷的先刷），首屏可见的品种强制排最前。
                            // 首屏卡 = liveRounds（持仓卡）+ priceViews 里 "close:" 开头的部分平仓卡。
                            // focus = 屏幕上真正看得见的价格（onScreenPrices 由 priceAgeViews 的可见性统计得出）
                            //   + 本应用内仍在持仓的卡（liveRounds，含被滑出屏幕的持仓卡：它们也值得每秒刷）。
                            // 注意：不能用「首屏可见的轮次」代替可见性——首屏 6 张卡只显示前 6 个持仓，
                            // 其余 8 个持仓永远排不进 focus，出现「有的币不刷新」。
                            final List<String> focus = new ArrayList<>();
                            for (String sym : onScreenPrices) if (sym != null && !focus.contains(sym)) focus.add(sym);
                            for (String sym : liveRounds.keySet()) if (sym != null && !focus.contains(sym)) focus.add(sym);
                            focus.remove(null);
                            final List<Long> lastSnapshot = new ArrayList<>();
                            final List<String> lastKeys = new ArrayList<>();
                            for (java.util.Map.Entry<String, Long> e : priceLastAt.entrySet()) {
                                if (e.getValue() != null) { lastKeys.add(e.getKey()); lastSnapshot.add(e.getValue()); }
                            }
                            java.util.Map<String, Long> lastMap = new java.util.HashMap<>();
                            for (int i = 0; i < lastKeys.size(); i++) lastMap.put(lastKeys.get(i), lastSnapshot.get(i));
                            // 预算：每拍 6 个；延迟按「单品种往返」评档——每品种 ~120ms 很正常，
                            // 只有单个品种都 >400ms 才说明连接真慢，此时收小到 4 个/拍。
                            // 预算跟着「屏幕上能看到几个」走：首屏有 6 个持仓卡就刷 6 个，
                            // 有 8 个就刷 8 个（上限 MAX_BEAT），不再出现「第 7、8 个永远轮到下一轮」。
                            // 单次往返变慢（>350ms/个）时才收回到 6 个以内。
                            // 首屏要刷的数字（可见价格 + 持仓卡）≤8 个：8 条 lane 每拍各打 1 个，0.3~0.4s 拿全；
                            // 再多排进来只会让同一 lane 串行第二个品种（多 0.15~0.25s），首屏反而更容易撞到截止。
                            // 所以预算 = 8，focus 超过 8 个时由 wanted() 取前 8 个（onScreenPrices 在前，按可见序）；
                            // 其余品种（滑出屏幕的持仓、最近平仓）按 LRU 轮换进剩余的槽位。
                            int wantVisible = Math.min(PriceTicker.MAX_BEAT, focus.size()); // 屏幕上有几个就看几个（上限 MAX_BEAT）；以前硬编码 8，9 个持仓时第 9 个永远被截掉、价格一直不动
                            int budget = Math.max(PriceTicker.LIVE_SYMBOLS, wantVisible);
                            budget = Math.max(1, Math.min(PriceTicker.MAX_BEAT, budget));
                            final List<String> symbols = PriceTicker.wanted(MainActivity.this, lastMap, focus, budget);
                            android.util.Log.i("CopyPrice", "tick " + beats + " symbols=" + symbols.size() + "/" + budget
                                + " fail=" + priceFailures + " lat=" + priceLatencyMs);
                            if (!symbols.isEmpty()) launchPriceFetch(symbols, nowMs);
                        }
                    } catch (Throwable engineError) {
                        android.util.Log.e("CopyPrice", "engine error: " + engineError);
                    }
                    // 按「距上一拍发起已过多久」补足到 gap：以前固定睡满 1 秒，而上一拍发起时刻比循环起点
                    // 晚 1~2ms，睡醒时只过了 998~999ms，条件不满足又睡 1 秒 → 实际变成 2 秒一拍。
                    // 这就是「有的币看着 2 秒才动一次」的最后一层原因。
                    long nowMono2 = System.nanoTime() / 1_000_000L;
                    long sinceFetch = priceFetchMono == 0L ? gap : nowMono2 - priceFetchMono;
                    long waitMs = Math.max(10L, gap - sinceFetch);
                    try { Thread.sleep(waitMs); } catch (InterruptedException stop) { break; }
                }
                android.util.Log.i("CopyPrice", "engine exit beats=" + beats + " running=" + priceEngineRunning + " interrupted=" + Thread.currentThread().isInterrupted());
            }
        }, "price-engine");
        engineThread = t;
        t.start();
    }

    private void launchPriceFetch(final List<String> symbols, final long started) {
        priceFetchAt = started;
        priceFetchMono = System.nanoTime() / 1_000_000L;
        priceSummaryNote = symbols.size() + " 个品种 · 每秒刷新";
        // 拍号清零延迟基准：每拍的所有品种共用同一 started。
        priceLatencyMs = -1L;
        // 进入新一拍：若上一拍还有线程没跑完（一条 lane 卡住、补齐在途），让它立刻作废，
        // 不再往界面写 2 秒前的旧价（那会把新价覆盖回去，卡在「几秒前」）。
        beatSeq.incrementAndGet();
        final long mySeq = beatSeq.get();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    // 每拍：一条 keep-alive 连接顺序拉每个品种的轻量 /ticker/price（~60 字节/个）。
                    // 每个品种一回来就单独更新它的那张卡（sink 回调），界面上各个币按其到达顺序即时跳。
                    boolean needChange = System.currentTimeMillis() - priceChangeAt >= PriceTicker.CHANGE_INTERVAL_MS;
                    PriceTicker.QuoteSink sink = new PriceTicker.QuoteSink() {
                        @Override public void onQuote(final PriceTicker.Quote quote) {
                            if (beatSeq.get() != mySeq) return; // 过期的一拍：丢弃，绝不覆盖新价
                            // 后台线程直接写进 livePrices（ConcurrentHashMap，读多写少，语义线程安全）。
                            // 以前每条报价都 runOnUiThread + applyPriceTexts（8 条/秒、每条把全部现价/浮盈重绑一遍），
                            // 主线程单帧被拉到 80~250ms（dumpsys gfxinfo 99% 掉帧），文字显示比报价晚 0.5~1.7 秒。
                            // 现在由 schedulePriceRefresh() 合并成一拍一次主线程刷新。
                            PriceTicker.Quote old = livePrices.get(quote.symbol);
                            if (old != null && old.at >= quote.at) return; // 同拍重复（lane + 补齐）只取第一条
                            if (old != null && !Double.isNaN(old.change)) quote.change = old.change;
                            livePrices.put(quote.symbol, quote);
                            priceLastAt.put(quote.symbol, quote.at);
                            priceSeenAt.put(quote.symbol, System.currentTimeMillis());
                            priceUpdatedAt = Math.max(priceUpdatedAt, quote.at);
                            long hop = Math.max(0L, quote.at - started);
                            if (priceLatencyMs < 0 || hop < priceLatencyMs) priceLatencyMs = hop;
                            schedulePriceRefresh();
                        }
                    };
                    List<PriceTicker.Quote> fetched;
                    try {
                        fetched = PriceTicker.fetchPrices(MainActivity.this, symbols, sink);
                    } catch (Exception serialFailure) {
                        // 单品种并行这条路没拿到任何数据（CloudFront 连接被重置等）→ 退回批量接口兜底。
                        fetched = PriceTicker.fetchBatch(MainActivity.this, symbols);
                        java.util.Set<String> wantedNow = new java.util.HashSet<>(symbols);
                        for (PriceTicker.Quote quote : fetched) if (wantedNow.contains(quote.symbol)) sink.onQuote(quote);
                    }
                    // 收尾：把 fetch 返回值再合一次（sink 已经逐个更新过，这里只补漏网的），仍在后台线程做。
                    if (beatSeq.get() == mySeq) {
                        for (PriceTicker.Quote quote : fetched) {
                            PriceTicker.Quote cur = livePrices.get(quote.symbol);
                            if (cur == null || quote.at > cur.at) sink.onQuote(quote);
                        }
                    }
                    priceFailures = 0;
                    // 涨跌幅（/ticker/24hr，大响应）与勾选品种放到独立线程低频补，绝不阻塞每秒节拍。
                    if (needChange && slowFetching.compareAndSet(false, true)) {
                        priceChangeAt = System.currentTimeMillis();
                        new Thread(new Runnable() {
                            @Override public void run() {
                                try {
                                    final List<PriceTicker.Quote> full = PriceTicker.fetch(MainActivity.this, symbols);
                                    PriceTicker.save(MainActivity.this, full);
                                    for (PriceTicker.Quote quote : full) {
                                        PriceTicker.Quote cur = livePrices.get(quote.symbol);
                                        if (cur != null) cur.change = quote.change;
                                    }
                                    schedulePriceRefresh();
                                } catch (Exception ignored) {
                                    // 涨跌幅补失败不影响实时价。
                                } finally {
                                    slowFetching.set(false);
                                }
                            }
                        }, "price-slow").start();
                    }
                } catch (Exception failure) {
                    // 拉不到就继续显示上一次的报价；失败计数用于退避，界面不弹错误。
                    android.util.Log.w("CopyPrice", "fetch failed: " + failure);
                    if (priceFailures < 10) priceFailures++;
                }
            }
        }, "price-ticker").start();
    }

    /**
     * 每拍 8 个品种同时到达 → 合并成一次主线程刷新（不在后台线程里逐条 runOnUiThread）。
     * 为保证「同一拍的价格同一刻跳」，下一次刷新默认安排在 40ms 后（等这一拍其余的也到齐），
     * 期间再来的新价只是把 pending 置位，不发多条消息。
     */
    private final java.util.concurrent.atomic.AtomicBoolean refreshPending =
        new java.util.concurrent.atomic.AtomicBoolean(false);
    private void schedulePriceRefresh() {
        if (!refreshPending.compareAndSet(false, true)) return;
        handler.postDelayed(priceRefreshRunnable, 40L);
    }
    private final Runnable priceRefreshRunnable = new Runnable() {
        @Override public void run() {
            refreshPending.set(false);
            flushPriceDirty();
        }
    };

    /** 每 250ms 只更新「Nms前」小字与文字颜色（很轻，不做浮盈重绑）。 */
    private final Runnable priceTick = new Runnable() {
        @Override public void run() {
            applyPriceAges();
            handler.postDelayed(this, 250L);
        }
    };

    /** 主线程：把当前报价写进持仓卡上的价格 / 浮盈文本（已合并成一拍一次）。 */
    private void flushPriceDirty() {
        if (latencyView != null) renderLatency(getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE));
        applyPriceTexts();
    }

    /** 汇总卡「浮动」一行每秒都会变；以前 liveSignature 把每个持仓的实时价都算进去 → 每秒重建整块汇总卡。
     *  现在指纹只含持仓品种与盈亏额（价格变到 0.5% 以上才换），实时价只更新那段文字。 */
    private String lastSummaryFingerprint = "";
    private String summaryFingerprint() {
        if (lastSummaryRows == null) return "";
        StringBuilder out = new StringBuilder();
        LivePnl live = liveSummary(lastSummaryRows);
        out.append(live.count).append('/').append(live.pending).append('/')
            .append(Math.round(live.sumPct * 100)).append('/').append(Math.round(live.total * 100));
        for (RoundBook.Round round : RoundBook.compute(lastSummaryRows)) {
            if (round.status != RoundBook.Round.OPEN && round.status != RoundBook.Round.PARTIAL) continue;
            PriceTicker.Quote quote = livePrices.get(round.symbol);
            // 价格取整到 0.5% 的档位（以千分比量化），避免每秒都变
            double mark = quote == null ? 0 : quote.mark;
            out.append('|').append(round.symbol).append(':').append(Math.round(mark * 200) / 200.0);
        }
        return out.toString();
    }

    private void applyPriceTexts() {
        // 只有真的变了才 setText：同一批报价重复到来时完全不触碰 View，避免无谓重绘和掉帧。
        for (java.util.Map.Entry<String, TextView> entry : priceViews.entrySet()) {
            String symbol = entry.getKey();
            TextView view = entry.getValue();
            if (view == null) continue;
            PriceTicker.Quote quote = livePrices.get(symbol);
            if (quote == null || !quote.ok) {
                // 只给「当前屏幕上」的持仓卡写等待文案；已平仓历史卡不动。
                if (liveRounds.containsKey(symbol) && !"等待报价".equals(view.getText().toString())) {
                    view.setText("等待报价");
                    view.setTextColor(FAINT);
                }
                continue;
            }
            String text = "现价 " + PriceTicker.priceText(quote.mark);
            if (!text.equals(view.getText().toString())) view.setText(text);
        }
        for (java.util.Map.Entry<String, TextView> entry : priceViews.entrySet()) {
            String key = entry.getKey();
            if (!key.startsWith("close:")) continue;
            TextView view = entry.getValue();
            if (view == null) continue;
            String symbol = key.substring("close:".length());
            PriceTicker.Quote quote = livePrices.get(symbol);
            if (quote == null || !quote.ok) continue;
            String text = "现价 " + PriceTicker.priceText(quote.mark);
            if (!text.equals(view.getText().toString())) view.setText(text);
        }
        if (summaryBoard != null && lastSummaryRows != null) {
            // 汇总卡里有「浮动」实时文字（每秒都变）：只有结构（持仓数/待报价/计数的金额）变了才重建整块卡，
            // 平时只用 updateSummaryLive 原地改那一个 TextView —— 之前每秒 removeAllViews 重建十几层视图，
            // 主线程一次 20~40ms，造成「每 5 秒一次 age worst 1.4~1.8s」（正好是日志节拍撞上重建）。
            String fingerprint = summaryFingerprint();
            if (!fingerprint.equals(lastSummaryFingerprint)) {
                lastSummaryFingerprint = fingerprint;
                renderSummaryInto(summaryBoard, lastSummaryRows);
            } else {
                updateSummaryLive(summaryBoard, lastSummaryRows);
            }
            bindLiveFloating();
        }
    }

    /** 每秒把实时报价重新绑到「现价 · 浮盈/浮亏」与「现价 x」这两处文字上（只改文字，不重建卡片）。 */
    private void bindLiveFloating() {
        for (java.util.Map.Entry<String, RoundBook.Round> e : liveRounds.entrySet()) {
            RoundBook.Round round = e.getValue();
            PriceTicker.Quote quote = livePrices.get(round.symbol);
            TextView priceView = priceViews.get(round.symbol);
            TextView floating = floatingViews.get(round.symbol);
            if (priceView != null && floating != null) bindQuote(round, quote, priceView, floating);
            if (round.status == RoundBook.Round.PARTIAL) {
                TextView closeView = priceViews.get("close:" + round.symbol);
                if (closeView != null && quote != null && quote.ok) {
                    String t = "现价 " + PriceTicker.priceText(quote.mark);
                    if (!t.equals(closeView.getText().toString())) closeView.setText(t);
                }
            }
        }
    }

    /** 浮盈列的指纹：价格、持仓数、待报价数任一变才重绘汇总卡。 */
    private String liveSignature(List<TradeHistorySupport.Trade> rows) {
        LivePnl live = liveSummary(rows);
        StringBuilder out = new StringBuilder();
        out.append(live.count).append('/').append(live.pending).append('/')
            .append(Math.round(live.sumPct * 100)).append('/').append(Math.round(live.total * 100));
        for (RoundBook.Round round : RoundBook.compute(rows)) {
            if (round.status != RoundBook.Round.OPEN && round.status != RoundBook.Round.PARTIAL) continue;
            PriceTicker.Quote quote = livePrices.get(round.symbol);
            out.append('|').append(round.symbol).append(':')
                .append(quote == null ? "-" : PriceTicker.priceText(quote.mark)).append('@').append(quote == null ? 0 : quote.at);
        }
        return out.toString();
    }

    /** 上次渲染成交列表时对应的跟单员，用来判断「换了人」而不是「同一个人数据更新」。 */
    private String lastListTargetIdentity = "";

    private void loadSavedState() {
        SharedPreferences prefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
        boolean active = prefs.getBoolean("active", false);
        String modeLabel = modeText(prefs, active);
        if (!modeLabel.equals(mode.getText().toString())) {
            mode.setText(modeLabel);
            // 运行态走 Miuix primary + tertiaryContainer，未运行态走次级容器色。
            mode.setTextColor(active ? Miuix.primary() : Miuix.onSecondaryVariant());
            mode.setBackground(fill(active ? Miuix.tertiaryContainer() : Miuix.secondaryVariant(), 999));
        }
        renderLatency(prefs);
        boolean checking = CopyWatchService.isChecking();
        setStatus(prefs.getBoolean("checking", false) && !checking
            ? "上次查询已中断，请重新拉取" : prefs.getString("status", "尚未成功同步"));
        // 检查一结束就把下拉转圈收起来；刚下拉的前 1.2 秒不收，否则转圈还没看见就没了。
        if (pullRunning && !checking && System.currentTimeMillis() - pullShownAt > 1_200L) hidePullBar();
        if (refresh != null) {
            refresh.setEnabled(!checking);
            refresh.setAlpha(checking ? 0.55f : 1f);
            refresh.setText(checking ? "拉取中…" : "刷新");
        }
        renderChips(prefs);
        refreshFollowBar();

        TradeHistorySupport.Target target = TradeHistorySupport.Target.parse(CopyWatchService.savedInput(prefs));
        if (target == null) return;
        long now = System.currentTimeMillis();
        TradeHistorySupport.History snapshot = CopyWatchService.savedHistory(prefs, target.identity(), now);
        List<TradeHistorySupport.Trade> window = recentTrades(snapshot.trades, now);
        // 界面显示本机累积档案：24 小时滚过去之后，拉过的成交仍然留在这里。
        List<TradeHistorySupport.Trade> archived =
            TradeArchive.load(CopyWatchService.archiveDir(this), target.identity());
        List<TradeHistorySupport.Trade> listed = archived.isEmpty() ? snapshot.trades : archived;
        List<RoundBook.Round> rounds = RoundBook.compute(listed);
        // 官方「已平仓仓位」优先：数量/均价/盈亏/是否完全平仓都来自同一个接口，和币安页面同源。
        List<RoundBook.Round> official =
            PositionHistory.parse(PositionHistory.load(positionsDir(), target.identity()));
        if (!official.isEmpty()) rounds = mergeOfficial(official, rounds);
        ensurePositions(target);
        prefetchPreviews();
        // 官方仓位同步完成后会重新 loadSavedState；上次签名相同也不在这里提前 return，等新数据再判断。
        schedulePrepareSwipePanes();
        // 内容没变就不重建：服务每轮广播都会回到这里，重建一次就会闪一下。
        String signature = listSignature(target.identity(), rounds, snapshot.complete);
        if (signature.equals(lastListSignature) && history.getChildCount() > 0) return;
        lastListSignature = signature;
        lastSummaryRows = listed;
        renderSummary(listed);
        // 重建前先清空实时绑定表：随后 build 的新卡片会重新登记自己。
        // 以前这几个 clear 放在 swapHistory 里，但那时新卡片已经登记完了 —— 一清就把整张表清空，
        // 结果现价 / 「Nms前」/ 距开仓价% 全都再也不刷新（只有列表重建时才变）。
        priceViews.clear();
        priceAgeViews.clear();
        liveRounds.clear();
        floatingViews.clear();
        onScreenPrices.clear();
        // 先把新列表完整建在一个新容器里，建完再一次性替换旧容器：
        // 旧列表仍在屏幕上、滚动位置不受影响，不会出现「清空 → 跳到顶部 → 再填回来」的闪动。
        final LinearLayout fresh = new LinearLayout(this);
        fresh.setOrientation(LinearLayout.VERTICAL);
        if (rounds.isEmpty()) {
            TextView empty = text(snapshot.complete ? "还没有拉到公开成交" : "尚未取得可显示成交，请检查连接状态", 14, MUTED);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(16), dp(26), dp(16), dp(26));
            empty.setBackground(cardBg());
            fresh.addView(empty, params(-1, -2));
            swapHistory(fresh);
            return;
        }
        SimpleDateFormat clock = new SimpleDateFormat("HH:mm:ss", Locale.SIMPLIFIED_CHINESE);
        // 持仓中的单独放上面一列，平完的和开仓没取到的都归到下面。
        List<RoundBook.Round> live = new ArrayList<>();
        List<RoundBook.Round> done = new ArrayList<>();
        for (RoundBook.Round round : rounds) {
            if (round.status == RoundBook.Round.OPEN || round.status == RoundBook.Round.PARTIAL) live.add(round);
            else done.add(round);
        }
        if (!live.isEmpty()) {
            // 每张持仓卡的右上角已经写着「持仓中」，这里的小标题不再重复同一个词，只给数量。
            LinearLayout.LayoutParams headParams = params(-1, -2);
            headParams.bottomMargin = dp(7);
            fresh.addView(sectionHead("当前持仓", live.size(), GREEN), headParams);
            for (int i = 0; i < live.size(); i++) {
                LinearLayout.LayoutParams lp = params(-1, -2);
                lp.bottomMargin = dp(6);
                fresh.addView(liveCard(live.get(i), clock, now), lp);
            }
        }
        if (!done.isEmpty()) {
            LinearLayout.LayoutParams headParams = params(-1, -2);
            headParams.topMargin = live.isEmpty() ? 0 : dp(12);
            headParams.bottomMargin = dp(7);
            fresh.addView(sectionHead("已平仓", done.size(), FAINT), headParams);
            int visible = Math.min(displayLimit, done.size());
            String lastDay = "";
            for (int i = 0; i < visible; i++) {
                RoundBook.Round round = done.get(i);
                long at = round.lastAction();
                String day = dayKey(at);
                if (!day.equals(lastDay)) {
                    lastDay = day;
                    LinearLayout.LayoutParams dividerParams = params(-1, -2);
                    dividerParams.topMargin = i == 0 ? 0 : dp(4);
                    dividerParams.bottomMargin = dp(7);
                    fresh.addView(dayDivider(at), dividerParams);
                }
                LinearLayout.LayoutParams lp = params(-1, -2);
                lp.bottomMargin = dp(6);
                fresh.addView(roundCard(round, clock, now), lp);
            }
            if (visible < done.size()) {
                TextView more = action("显示更多（已显示 " + visible + "/" + done.size() + " 组）", SOFT, INK2);
                LinearLayout.LayoutParams lp = params(-1, 46);
                lp.topMargin = dp(4);
                more.setOnClickListener(v -> { displayLimit += 50; loadSavedState(); });
                fresh.addView(more, lp);
            }
        }
        swapHistory(fresh);
    }

    /** 用新容器一次替换成交列表：沿用旧容器的布局位置与滚动量，肉眼不闪也不跳。 */
    private void swapHistory(final LinearLayout fresh) {
        if (history == null) return;
        ViewGroup parent = (ViewGroup) history.getParent();
        if (parent == null) { history = fresh; return; }
        int index = parent.indexOfChild(history);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) history.getLayoutParams();
        priceFetchAt = 0L;
        final int keepY = contentScroll == null ? 0 : contentScroll.getScrollY();
        fresh.setLayoutParams(lp);
        parent.addView(fresh, index);
        parent.removeView(history);
        history = fresh;
        if (contentScroll != null) {
            contentScroll.post(() -> {
                int max = Math.max(0, fresh.getHeight() - contentScroll.getHeight());
                int want = Math.min(keepY, max);
                if (contentScroll.getScrollY() != want) contentScroll.scrollTo(0, want);
            });
        }
    }

    /** 分组小标题：左边一个色点，后面是名称与组数。 */
    private View sectionHead(String label, int count, int dot) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        View marker = new View(this);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(dot);
        shape.setCornerRadius(dp(2));
        marker.setBackground(shape);
        LinearLayout.LayoutParams markerParams = new LinearLayout.LayoutParams(dp(6), dp(6));
        markerParams.rightMargin = dp(6);
        row.addView(marker, markerParams);
        TextView head = text(label, 12, INK2);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(head, new LinearLayout.LayoutParams(-2, -2));
        TextView amount = text(count + " 组", 11, DETAIL);
        LinearLayout.LayoutParams amountParams = new LinearLayout.LayoutParams(-2, -2);
        amountParams.leftMargin = dp(7);
        row.addView(amount, amountParams);
        return row;
    }

    /** 汇总卡只算最近 24 小时；本机保存的更早成交留给列表和开平仓配对。 */
    private static List<TradeHistorySupport.Trade> recentTrades(List<TradeHistorySupport.Trade> rows, long now) {
        ArrayList<TradeHistorySupport.Trade> recent = new ArrayList<>();
        for (TradeHistorySupport.Trade trade : rows) {
            if (TradeHistorySupport.isRecent(trade.time, now)) recent.add(trade);
        }
        return recent;
    }

    private File positionsDir() {
        File dir = new File(getFilesDir(), "positions");
        dir.mkdirs();
        return dir;
    }

    /**
     * 官方记录覆盖同品种同方向的推算轮次；但同一品种可以先平掉一轮再开一轮，
     * 所以只有「官方那一轮的平仓时间不早于这次开仓」才算同一段仓位，否则新建的仓要留下。
     */
    private static List<RoundBook.Round> mergeOfficial(List<RoundBook.Round> official,
                                                       List<RoundBook.Round> derived) {
        List<RoundBook.Round> out = new ArrayList<>(official);
        Map<String, Long> lastClosed = new HashMap<>();
        Map<String, RoundBook.Round> liveOfficial = new HashMap<>();
        for (RoundBook.Round round : official) {
            String key = round.symbol + "|" + round.side;
            if (round.status == RoundBook.Round.OPEN || round.status == RoundBook.Round.PARTIAL) {
                liveOfficial.put(key, round);
            }
            long closed = round.closeTime > 0 ? round.closeTime : round.lastAction();
            Long old = lastClosed.get(key);
            if (old == null || closed > old) lastClosed.put(key, closed);
        }
        for (RoundBook.Round round : derived) {
            if (round.status != RoundBook.Round.OPEN && round.status != RoundBook.Round.PARTIAL) continue;
            // 官方已经有一笔同品种、同方向、还没平完的仓位：本地推算的加仓成交属于同一段持仓，
            // 合并进官方那条，不再单列一张卡（否则会出现「两个 MUUSDT、数量价格都不一样」）。
            RoundBook.Round live = liveOfficial.get(round.symbol + "|" + round.side);
            if (live != null) {
                if (live.fills.isEmpty()) live.fills.addAll(round.fills);
                continue;
            }
            Long closed = lastClosed.get(round.symbol + "|" + round.side);
            // 官方在这一轮开仓之后才平仓 → 是同一段仓位的收尾，不再单列。
            if (closed != null && round.openTime > 0 && closed >= round.openTime) continue;
            out.add(round);
        }
        // 明细弹窗的逐笔成交仍来自订单历史：按品种、方向、平仓时间最近匹配。
        for (RoundBook.Round officialRound : out) {
            if (!officialRound.fills.isEmpty()) continue;
            RoundBook.Round match = nearestDerived(officialRound, derived);
            if (match != null) officialRound.fills.addAll(match.fills);
        }
        out.sort((left, right) -> Long.compare(right.lastAction(), left.lastAction()));
        return out;
    }

    private static RoundBook.Round nearestDerived(RoundBook.Round official, List<RoundBook.Round> derived) {
        RoundBook.Round best = null;
        long bestGap = Long.MAX_VALUE;
        long stamp = official.closeTime > 0 ? official.closeTime : official.openTime;
        for (RoundBook.Round candidate : derived) {
            if (!candidate.symbol.equals(official.symbol) || candidate.side != official.side
                    || candidate.fills.isEmpty()) continue;
            long other = candidate.closeTime > 0 ? candidate.closeTime : candidate.openTime;
            long gap = Math.abs(other - stamp);
            if (gap < bestGap) { bestGap = gap; best = candidate; }
        }
        return best;
    }

    private volatile long positionsSyncedAt;
    private volatile boolean positionsSyncing;

    /** 拉官方已平仓仓位（含手续费在内的官方平仓盈亏），两分钟内不重复拉。 */
    private void ensurePositions(final TradeHistorySupport.Target target) {
        if (positionsSyncing) return;
        long stamp = System.currentTimeMillis();
        // 官方已平仓仓位更新要快：刚平掉的仓 8 秒内就能出现在已平仓里（原来 120 秒太久）。
        if (stamp - positionsSyncedAt < 8_000L) return;
        positionsSyncedAt = stamp;
        positionsSyncing = true;
        new Thread(() -> {
            try {
                SharedPreferences prefs = getSharedPreferences(CopyWatchService.PREFS, MODE_PRIVATE);
                String host = CopyWatchService.savedFrontHost(prefs);
                org.json.JSONArray all = new org.json.JSONArray();
                for (int page = 1; page <= 5; page++) {
                    org.json.JSONObject body = new org.json.JSONObject()
                        .put("pageNumber", page).put("pageSize", 20).put("portfolioId", target.id);
                    BinanceFrontRoute.Response response = BinanceFrontRoute.request(host, BinanceFrontRoute.API_HOST, null, "POST",
                        PositionHistory.PATH, body.toString().getBytes("UTF-8"), 8000, 14000,
                        BinanceFrontRoute.CHANNEL_QUOTES);
                    if (response.status != 200 || response.body == null) break;
                    org.json.JSONObject payload = new org.json.JSONObject(response.body);
                    org.json.JSONObject data = payload.optJSONObject("data");
                    org.json.JSONArray list = data == null ? null : data.optJSONArray("list");
                    if (list == null || list.length() == 0) break;
                    for (int i = 0; i < list.length(); i++) all.put(list.optJSONObject(i));
                    if (list.length() < 20) break;
                }
                if (all.length() > 0) {
                    PositionHistory.save(positionsDir(), target.identity(), all);
                    // 预览页缓存（60 秒）也一并失效，否则左右滑页还是旧数据。
                    previewPages.clear();
                    previewPrefetchAt = 0L;
                    runOnUiThread(() -> {
                        lastListSignature = "";
                        loadSavedState();
                    });
                }
            } catch (Exception ignored) {
            } finally {
                positionsSyncing = false;
            }
        }, "positions-sync").start();
    }

    private void renderSummary(List<TradeHistorySupport.Trade> rows) {
        lastSummaryFingerprint = ""; // 列表重建后汇总卡要跟着整体重画一次
        renderSummaryInto(summaryBoard, rows);
    }

    /** 汇总卡画进任意容器：主页与左右预览页共用同一套排版。
     *  左列「累计已实现」= 已平仓的部分；右列「持仓浮动」= 按实时价重算的未实现盈亏。 */
    /** 汇总卡「浮动」一行原地改字（不 removeAllViews 重建）。找不到带 tag 的视图（还没重建过）就整体重绘一次。 */
    private void updateSummaryLive(LinearLayout board, List<TradeHistorySupport.Trade> rows) {
        LivePnl live = liveSummary(rows);
        TextView liveValue = findTagged(board, "summary-live");
        TextView liveUnit = findTagged(board, "summary-live-note");
        if (liveValue == null || liveUnit == null) {
            renderSummaryInto(board, rows);
            return;
        }
        int liveColor = live.count == 0 ? FAINT
            : live.sumPct > 0 ? GREEN : live.sumPct < 0 ? RED : DETAIL;
        String text;
        if (live.count == 0) text = "--";
        else {
            String w = pnlWord(live.sumPct);
            text = w.isEmpty() ? "持平" : w + " " + String.format(java.util.Locale.US, "%.2f%%", Math.abs(live.sumPct));
        }
        if (!text.equals(liveValue.getText().toString())) liveValue.setText(text);
        if (liveValue.getCurrentTextColor() != liveColor) liveValue.setTextColor(liveColor);
        String liveNote;
        if (live.count == 0) liveNote = live.pending > 0 ? "等待报价" : "无持仓";
        else if (!priceSummaryNote.isEmpty()) liveNote = priceSummaryNote;
        else liveNote = live.count + " 个持仓" + (live.pending > 0 ? " · 部分待报价" : "");
        if (!liveNote.equals(liveUnit.getText().toString())) liveUnit.setText(liveNote);
    }

    private static TextView findTagged(android.view.ViewGroup root, Object tag) {
        for (int i = 0; i < root.getChildCount(); i++) {
            android.view.View child = root.getChildAt(i);
            if (child instanceof TextView && tag.equals(child.getTag())) return (TextView) child;
            if (child instanceof android.view.ViewGroup) {
                TextView found = findTagged((android.view.ViewGroup) child, tag);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** Figures shrink down to 11sp when the column is narrower or the amount is long.
     *  Match-parent width is required for Android's auto-size to have a real bound. */
    private void fitSummaryFigure(TextView view, int maxSp) {
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setIncludeFontPadding(false);
        if (Build.VERSION.SDK_INT >= 26) {
            view.setAutoSizeTextTypeUniformWithConfiguration(11, maxSp, 1,
                android.util.TypedValue.COMPLEX_UNIT_SP);
        } else {
            view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, maxSp);
        }
    }

    private void renderSummaryInto(LinearLayout board, List<TradeHistorySupport.Trade> rows) {
        if (board == null) return;
        board.removeAllViews();
        PositionBook.Snapshot book = PositionBook.compute(rows);
        boolean hasPnl = book.pnlOrders > 0;
        int color = !hasPnl ? MUTED : book.realizedPnl > 0 ? GREEN : book.realizedPnl < 0 ? RED : MUTED;

        // 两列等宽：左「已实现」右「浮动」，标题一行、金额一行，纵向只用 2 行。
        LinearLayout columns = new LinearLayout(this);
        columns.setOrientation(LinearLayout.HORIZONTAL);

        LivePnl live = liveSummary(rows);
        board.addView(columns, params(-1, -2));

        // 左：已实现（平仓累计）
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        columns.addView(left, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView leftLabel = text("已实现", 12, MUTED);
        leftLabel.setLetterSpacing(0.06f);
        left.addView(leftLabel, params(-1, -2));
        LinearLayout leftBody = new LinearLayout(this);
        leftBody.setGravity(Gravity.BOTTOM);
        LinearLayout.LayoutParams leftBodyParams = params(-1, -2);
        leftBodyParams.topMargin = dp(1);
        left.addView(leftBody, leftBodyParams);
        TextView value = text(hasPnl ? "" : "--", 24, color);
        value.setSingleLine(true);
        value.setEllipsize(TextUtils.TruncateAt.END);
        fitSummaryFigure(value, 24);
        if (hasPnl) value.setText(pnlFigure(book.realizedPnl), TextView.BufferType.SPANNABLE);
        leftBody.addView(value, new LinearLayout.LayoutParams(-1, -2));
        String leftNote = hasPnl ? book.pnlOrders + " 笔平仓" : "接口未提供";
        TextView leftUnit = text(leftNote, 11, MUTED);
        leftUnit.setSingleLine(true);
        LinearLayout.LayoutParams leftUnitParams = params(-1, -2);
        leftUnitParams.topMargin = dp(1);
        left.addView(leftUnit, leftUnitParams);

        // 右：持仓浮动（按实时价重算）
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rightParams = new LinearLayout.LayoutParams(0, -2, 1f);
        rightParams.leftMargin = dp(16);
        columns.addView(right, rightParams);
        TextView rightLabel = text("浮动", 12, MUTED);
        rightLabel.setLetterSpacing(0.06f);
        right.addView(rightLabel, params(-1, -2));
        LinearLayout rightBody = new LinearLayout(this);
        rightBody.setGravity(Gravity.BOTTOM);
        LinearLayout.LayoutParams rightBodyParams = params(-1, -2);
        rightBodyParams.topMargin = dp(1);
        right.addView(rightBody, rightBodyParams);
        int liveColor = live.count == 0 ? FAINT
            : live.sumPct > 0 ? GREEN : live.sumPct < 0 ? RED : DETAIL;
        TextView liveValue = text(live.count == 0 ? "--" : "", 24, liveColor);
        liveValue.setSingleLine(true);
        liveValue.setEllipsize(TextUtils.TruncateAt.END);
        fitSummaryFigure(liveValue, 24);
        liveValue.setTag("summary-live");
        if (live.count > 0) {
            String w = pnlWord(live.sumPct);
            liveValue.setText(w.isEmpty() ? "持平"
                : w + " " + String.format(java.util.Locale.US, "%.2f%%", Math.abs(live.sumPct)));
        }
        rightBody.addView(liveValue, new LinearLayout.LayoutParams(-1, -2));

        // 注释单独一行、不参与金额排版：之前「4 个持仓」被挤成竖排就是因为和金额抢同一行宽度。
        // 这一行同时说明口径：金额后面跟的是「仓位收益率」（官方 roi，已含杠杆），不是现价涨跌幅。
        String liveNote;
        if (live.count == 0) {
            liveNote = live.pending > 0 ? "等待报价" : "无持仓";
        } else if (!priceSummaryNote.isEmpty()) {
            liveNote = priceSummaryNote;
        } else {
            // 这里不再写「加权收益率」：官方 roi 只在「已全部平仓」的记录上自洽，
            // 部分平仓记录的 roi 与 closingPnl / 价格不同源（实测差 6 倍），不能拿来汇总。
            liveNote = live.count + " 个持仓" + (live.pending > 0 ? " · 部分待报价" : "");
        }
        TextView liveUnit = text(liveNote, 11, MUTED);
        liveUnit.setSingleLine(true);
        liveUnit.setTag("summary-live-note");
        LinearLayout.LayoutParams liveUnitParams = params(-1, -2);
        liveUnitParams.topMargin = dp(1);
        right.addView(liveUnit, liveUnitParams);
    }

    /**
     * 盈亏方向只用字说，不用 + / − 号。
     * 空单价格下跌时是「盈」，只写 −$x 会被读成「价格跌了所以亏」，两者根本不是一回事。
     */
    private static String pnlWord(double value) {
        return value > 0 ? "盈" : value < 0 ? "亏" : "";
    }

    /** 汇总用的紧凑金额（不带符号）：超 10 万折成「万」，100 万折成「M」。 */
    private static String compactUsdt(double value) {
        double abs = Math.abs(value);
        if (abs >= 1_000_000) return "$" + String.format(java.util.Locale.US, "%.2f", abs / 1_000_000) + "M";
        if (abs >= 100_000) return "$" + String.format(java.util.Locale.US, "%.1f", abs / 10_000) + "万";
        return "$" + new java.text.DecimalFormat("#,##0.00").format(abs);
    }

    /** 汇总大数字：「盈 / 亏」小字前缀 + 大号金额；零值只写 $0.00，不写方向。 */
    private static CharSequence pnlFigure(double value) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        String word = pnlWord(value);
        if (!word.isEmpty()) {
            int start = out.length();
            out.append(word).append(" ");
            out.setSpan(new RelativeSizeSpan(0.64f), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        int amount = out.length();
        out.append(compactUsdt(value));
        out.setSpan(new StyleSpan(Typeface.BOLD), amount, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return out;
    }

    /** 明细小字用：「盈 $12.34」/「亏 $12.34」，保留两位小数，不折成「万」。 */
    private static String pnlMoney(double value) {
        String amount = usdtText(Math.abs(value));
        if (amount.isEmpty()) amount = "0.00";
        String word = pnlWord(value);
        return (word.isEmpty() ? "" : word + " ") + "$" + amount;
    }

    /** 持仓浮动盈亏合计。 */
    private static final class LivePnl {
        double total;
        /** 浮动百分比合计 = Σ 价格相对开仓均价的涨跌幅（不带杠杆倍数，与卡片上的「距开仓价盈/亏」同口径）。 */
        double sumPct;
        int count;
        int pending;
    }

    /**
     * 只用「还没平完的仓位」算：数量 × (现价 − 开仓均价) × 方向，价格取实时报价。
     * 汇总百分比与卡片同口径：都累加现价相对开仓均价的涨跌幅（不乘杠杆倍数）。
     */
    private LivePnl liveSummary(List<TradeHistorySupport.Trade> rows) {
        LivePnl live = new LivePnl();
        if (rows == null) return live;
        for (RoundBook.Round round : RoundBook.compute(rows)) {
            if (round.status != RoundBook.Round.OPEN && round.status != RoundBook.Round.PARTIAL) continue;
            double qty = round.remaining();
            if (!(qty > 0) || round.openAvg <= 0) continue;
            PriceTicker.Quote quote = livePrices.get(round.symbol);
            if (quote == null || !quote.ok) {
                live.pending++;
                continue;
            }
            double side = round.side >= 0 ? 1 : -1;
            double pnl = (quote.mark - round.openAvg) * qty * side;
            double pct = (quote.mark - round.openAvg) / round.openAvg * 100 * side;
            live.total += pnl;
            live.sumPct += pct;
            live.count++;
        }
        return live;
    }

    /** 日期分隔：今天 / 昨天 / 具体日期，给流水一个阅读锚点。 */
    private View dayDivider(long time) {
        String key = dayKey(time);
        long now = System.currentTimeMillis();
        String date = new SimpleDateFormat("MM-dd", Locale.SIMPLIFIED_CHINESE).format(time);
        String label = key.equals(dayKey(now)) ? "今天 · " + date
            : key.equals(dayKey(now - 86_400_000L)) ? "昨天 · " + date : date;
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView head = text(label, 11.5f, DETAIL);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(head, new LinearLayout.LayoutParams(-2, -2));
        View line = new View(this);
        line.setBackgroundColor(HAIR);
        LinearLayout.LayoutParams lineParams = new LinearLayout.LayoutParams(0, Math.max(1, dp(1)), 1f);
        lineParams.leftMargin = dp(9);
        row.addView(line, lineParams);
        return row;
    }

    /** 服务写入的状态带通道后缀，界面底部已有网络行，这里只留笔数与更新时间。 */
    private static String shortStatus(String raw) {
        if (raw == null) return "";
        for (String marker : new String[] { " · 前置 ", " · 代理 ", " · 直连" }) {
            int cut = raw.indexOf(marker);
            if (cut > 0) return raw.substring(0, cut);
        }
        return raw;
    }

    /** 解析接口返回的数字字符串；空或非法一律 0，不让格式化抛异常。 */
    private static double amount(String raw) {
        try { return Double.parseDouble(raw == null ? "" : raw.trim()); }
        catch (NumberFormatException invalid) { return 0; }
    }

    /** 有实时报价的持仓卡：在原卡片底部补一行「现价 x · 浮盈 $z（价格 ±p%）」。
     *  「浮盈/浮亏」用字说方向，不再用 + / − 号：空单价格下跌同样是赚，写成 −$x 会被读反。
     *  浮盈口径就是用户要的：从他开仓的那一刻（开仓均价）算到此刻最新成交价，
     *  数量取还留在仓里的部分（全部加仓后的加权开仓均价）。
     *  不额外套一层卡，只在内层容器里加这一行，避免外卡 + 内卡双份留白。 */
    private View liveCard(RoundBook.Round round, SimpleDateFormat clock, long now) {
        return liveCard(round, clock, now, true);
    }

    /** 预览页同样生成「现价」行，只是不注册到实时刷新表：
     *  这样左右滑动的页面和真实页高度一致，落定时不会突然冒出现价行把内容顶下去。 */
    private View previewLiveCard(RoundBook.Round round, SimpleDateFormat clock, long now) {
        return liveCard(round, clock, now, false);
    }

    private View liveCard(RoundBook.Round round, SimpleDateFormat clock, long now, boolean bindToUi) {
        View base = roundCard(round, clock, now);
        if (!(base instanceof LinearLayout)) return base;
        LinearLayout card = (LinearLayout) base;

        PriceTicker.Quote quote = livePrices.get(round.symbol);
        TextView priceView = text("", 11, DETAIL);
        if (bindToUi) priceViews.put(round.symbol, priceView);

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams priceParams = new LinearLayout.LayoutParams(-2, -2);
        row.addView(priceView, priceParams);
        TextView ageView = addPriceAge(row);
        if (bindToUi) {
            priceAgeViews.put(round.symbol, ageView);
        } else if (quote != null && quote.ok) {
            long age = Math.max(0L, System.currentTimeMillis() - seenAt(quote));
            ageView.setText(age < 1000 ? age + "ms" : (age / 1000) + "s");
            long lat = priceLatencyMs;
            ageView.setTextColor(age > 3000 ? RED : lat < 0 ? FAINT : lat <= 500 ? GREEN : lat <= 800 ? AMBER : RED);
        }

        TextView floating = text("", 11, DETAIL);
        floating.setGravity(Gravity.END);
        row.addView(floating, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams rowParams = params(-1, -2);
        rowParams.topMargin = dp(5);
        card.addView(row, rowParams);

        if (bindToUi) {
            if (round.symbol != null) liveRounds.put(round.symbol, round);
            floatingViews.put(round.symbol, floating);
        }
        bindQuote(round, quote, priceView, floating);
        return card;
    }

    /** 用实时价算浮动盈亏：数量 × (现价 − 开仓均价) × 方向，价格每拍刷新。
     *  所有持仓卡统一只显示价格相对开仓均价的距离（同样乘方向）：
     *  「距开仓价盈 x%」/「距开仓价亏 x%」/「距开仓价持平」。
     *  不再乘杠杆倍数、不再显示金额：有官方倍数与没有倍数的卡显示完全一致
     *  （用户 2026-12-15：为什么不统一成距开仓价亏还是盈）。
     *  官方 position-history 给了 leverage 的，倍数仍以金色胶囊单独显示在卡片顶部。 */
    private void bindQuote(RoundBook.Round round, PriceTicker.Quote quote,
            TextView priceView, TextView floating) {
        if (quote == null || !quote.ok || quote.mark <= 0) {
            priceView.setText("等待报价");
            priceView.setTextColor(FAINT);
            floating.setText("");
            return;
        }
        String priceText = "现价 " + PriceTicker.priceText(quote.mark);
        if (!priceText.equals(priceView.getText().toString())) priceView.setText(priceText);
        if (priceView.getCurrentTextColor() != DETAIL) priceView.setTextColor(DETAIL);
        double openAvg = round.openAvg;
        double qty = round.remaining();
        if (qty <= 0 || openAvg <= 0) {
            if (floating.getText().length() > 0) floating.setText("");
            return;
        }
        double side = round.side >= 0 ? 1 : -1;
        double pct = (quote.mark - openAvg) / openAvg * 100 * side;
        String pctWord = pnlWord(pct);
        int color = pct > 0 ? GREEN : pct < 0 ? RED : DETAIL;
        String text = pctWord.isEmpty() ? "距开仓价持平"
            : "距开仓价" + pctWord + " " + String.format(java.util.Locale.US, "%.2f%%", Math.abs(pct));
        if (!text.equals(floating.getText().toString())) floating.setText(text);
        if (floating.getCurrentTextColor() != color) floating.setTextColor(color);
    }

    /** 同品种同方向合成一张卡：开仓在上、平仓在下，一进一出首尾呼应。 */
    private View roundCard(RoundBook.Round round, SimpleDateFormat clock, long now) {
        boolean longLeg = round.side == 1;
        boolean shortLeg = round.side == -1;
        String leg = longLeg ? "多头" : shortLeg ? "空头" : "方向未公开";
        int base = longLeg ? GREEN : shortLeg ? RED : MUTED;
        int tint = longLeg ? GREEN_BG : shortLeg ? RED_BG : SOFT;
        boolean single = round.status == RoundBook.Round.SINGLE;
        boolean live = round.status == RoundBook.Round.OPEN || round.status == RoundBook.Round.PARTIAL;

        int chipFg;
        int chipBg;
        if (single) {
            chipFg = INK2;
            chipBg = SOFT;
        } else if (live) {
            // 深色下实底 + 白字对比度不够（亮绿底白字≈1.9:1）：统一成「浅底 + 方向色字」。
            chipFg = base;
            chipBg = tint;
        } else {
            chipFg = base;
            chipBg = tint;
        }

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(cardBg());
        card.setPadding(dp(16), dp(12), dp(16), dp(12));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(top, params(-1, -2));
        View logo = coinBadge(round.symbol);
        LinearLayout.LayoutParams logoParams = new LinearLayout.LayoutParams(dp(26), dp(26));
        logoParams.rightMargin = dp(8);
        top.addView(logo, logoParams);

        TextView symbol = text(round.symbol, 16, INK);
        symbol.setTypeface(Typeface.DEFAULT_BOLD);
        symbol.setSingleLine(true);
        symbol.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(symbol, new LinearLayout.LayoutParams(-2, -2));

        TextView chip = text(leg, 11, chipFg);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(7), dp(3), dp(7), dp(3));
        chip.setBackground(fill(chipBg, 999));
        LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(-2, -2);
        chipParams.leftMargin = dp(6);
        top.addView(chip, chipParams);

        // 杠杆倍数：来自官方 position-history 的 leverage 字段，成交明细推出来的组没有，就不显示。
        // 只读展示，倍率改了由跟单员那边决定，本机不参与。
        if (round.leverage > 0) {
            // 倍率做成金色小胶囊：数字加粗、乘号缩小，宽度随位数自然变化。
            String levNum = String.valueOf(round.leverage);
            SpannableStringBuilder levText = new SpannableStringBuilder(levNum);
            levText.setSpan(new StyleSpan(Typeface.BOLD), 0, levNum.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            int mulStart = levText.length();
            levText.append("×");
            levText.setSpan(new RelativeSizeSpan(0.72f), mulStart, levText.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            TextView lev = text("", 11, LEV_FG);
            lev.setText(levText);
            lev.setGravity(Gravity.CENTER);
            lev.setSingleLine(true);
            lev.setIncludeFontPadding(false);
            lev.setMinHeight(dp(20));
            lev.setPadding(dp(7), 0, dp(7), 0);
            lev.setBackground(fill(AMBER_BG, 999));
            LinearLayout.LayoutParams levParams = new LinearLayout.LayoutParams(-2, -2);
            levParams.leftMargin = dp(5);
            top.addView(lev, levParams);
        }

        // 中间留空把盈亏推到右边。
        top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        LinearLayout.LayoutParams rightParams = new LinearLayout.LayoutParams(-2, -2);
        rightParams.leftMargin = dp(8);
        if (round.pnlKnown && round.hasClose()) {
            TextView pnl = text("", 18, round.pnl > 0 ? GREEN : round.pnl < 0 ? RED : MUTED);
            pnl.setSingleLine(true);
            pnl.setText(pnlFigure(round.pnl), TextView.BufferType.SPANNABLE);
            top.addView(pnl, rightParams);
        } else if (live) {
            // 纯开仓未平：状态标只放卡片右上角，数量行不再重复（见 closeStateChip）。
            int stateFg = round.side == 1 ? GREEN : round.side == -1 ? RED : DETAIL;
            int stateBg = round.side == 1 ? GREEN_BG : round.side == -1 ? RED_BG : SOFT;
            TextView state = text("持仓中", 11, stateFg);
            state.setSingleLine(true);
            state.setBackground(fill(stateBg, 999));
            state.setPadding(dp(7), dp(3), dp(7), dp(3));
            top.addView(state, rightParams);
        } else {
            top.addView(text("—", 14, FAINT), rightParams);
        }

        // 时间只到分钟，够看先后；笔数与数量放在下面一行。
        SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.SIMPLIFIED_CHINESE);
        SpannableStringBuilder line = new SpannableStringBuilder();
        if (single) {
            line.append(hm.format(round.closeTime));
        } else if (round.hasOpen() && round.hasClose()) {
            badge(line, "开", tint, base);
            line.append(" ").append(hm.format(round.openTime));
            line.append("  →  ");
            badge(line, "平", SOFT, INK2);
            line.append(" ").append(hm.format(round.closeTime));
            if (round.status == RoundBook.Round.PARTIAL) {
                line.append("  ·  官方部分平仓");
            } else {
                String held = spanText(round.heldMillis());
                if (!held.isEmpty()) line.append("  ·  ").append(held);
            }
        } else if (round.hasOpen()) {
            badge(line, "开", tint, base);
            line.append(" ").append(hm.format(round.openTime));
            if (round.openTime > 0 && now > round.openTime) {
                String held = spanText(now - round.openTime);
                if (!held.isEmpty()) line.append("  ·  已持有 ").append(held);
            }
        } else if (round.hasClose()) {
            badge(line, "平", SOFT, INK2);
            line.append(" ").append(hm.format(round.closeTime)).append("  ·  开仓早于本机记录");
        }
        LinearLayout.LayoutParams lineParams = params(-1, -2);
        lineParams.topMargin = dp(5);
        TextView timeline = text("", 12, DETAIL);
        timeline.setText(line, TextView.BufferType.SPANNABLE);
        card.addView(timeline, lineParams);

        // 数量单独一行；开仓价与平仓价各占一半，标签用浅色小字，一眼分出是哪一类。
        LinearLayout qtyRow = new LinearLayout(this);
        qtyRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams qtyParams = params(-1, -2);
        qtyParams.topMargin = dp(4);
        card.addView(qtyRow, qtyParams);

        TextView qtyView = text("", 12, INK2);
        qtyView.setSingleLine(true);
        qtyView.setText(figure("数量", quantityText(round)), TextView.BufferType.SPANNABLE);
        qtyRow.addView(qtyView, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView stateChip = closeStateChip(round);
        if (stateChip != null) {
            LinearLayout.LayoutParams stateParams = new LinearLayout.LayoutParams(-2, -2);
            stateParams.leftMargin = dp(8);
            qtyRow.addView(stateChip, stateParams);
        }

        LinearLayout prices = new LinearLayout(this);
        prices.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams priceParams = params(-1, -2);
        priceParams.topMargin = dp(1);
        card.addView(prices, priceParams);

        TextView openView = text("", 12, INK2);
        openView.setSingleLine(true);
        openView.setText(figure("开仓价", openPrice(round)), TextView.BufferType.SPANNABLE);
        prices.addView(openView, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView closeView = text("", 12, INK2);
        closeView.setSingleLine(true);
        closeView.setGravity(Gravity.END);
        // 未平完的仓位要的是「最新成交价」；官方 avgClosePrice 是标记价、且只在拉取时更新一次，
        // 所以这里优先用实时报价，拿不到再退回官方值。
        String priceLabel = round.status == RoundBook.Round.PARTIAL ? "现价" : "平仓价";
        String priceValue;
        PriceTicker.Quote liveQuote = round.status == RoundBook.Round.PARTIAL ? livePrices.get(round.symbol) : null;
        if (liveQuote != null && liveQuote.ok) {
            priceValue = PriceTicker.priceText(liveQuote.mark);
        } else {
            priceValue = closePrice(round);
        }
        if (round.status == RoundBook.Round.PARTIAL) priceViews.put("close:" + round.symbol, closeView);
        closeView.setText(figure(priceLabel, priceValue), TextView.BufferType.SPANNABLE);
        prices.addView(closeView, new LinearLayout.LayoutParams(0, -2, 1f));
        card.setOnClickListener(v -> showFills(round));
        card.setFocusable(true);
        return card;
    }

    /** 当天只给时刻；不是同一天就带上月-日，免得跨夜的几笔看不出先后。 */
    private static String stamp(long millis, SimpleDateFormat hms, SimpleDateFormat md) {
        Calendar then = Calendar.getInstance(), now = Calendar.getInstance();
        then.setTimeInMillis(millis);
        boolean sameDay = then.get(Calendar.YEAR) == now.get(Calendar.YEAR)
            && then.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR);
        return sameDay ? hms.format(millis) : md.format(millis);
    }

    private void showFills(RoundBook.Round r) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(14), dp(12), dp(14), dp(6));

        boolean longLeg = r.side == 1;
        boolean shortLeg = r.side == -1;
        String leg = longLeg ? "多头" : shortLeg ? "空头" : "方向未公开";
        int sideColor = longLeg ? GREEN : shortLeg ? RED : MUTED;
        int sideBg = longLeg ? GREEN_BG : shortLeg ? RED_BG : SOFT;

        // 标题、方向、笔数压成一行，不再用独立副标题。
        LinearLayout headRow = new LinearLayout(this);
        headRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(r.symbol, 17, INK);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        headRow.addView(title, new LinearLayout.LayoutParams(-2, -2));
        TextView sideChip = text(leg, 10, sideColor);
        sideChip.setGravity(Gravity.CENTER);
        sideChip.setPadding(dp(7), dp(2), dp(7), dp(2));
        sideChip.setBackground(fill(sideBg, 7));
        LinearLayout.LayoutParams sideParams = new LinearLayout.LayoutParams(-2, -2);
        sideParams.leftMargin = dp(7);
        headRow.addView(sideChip, sideParams);
        headRow.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        headRow.addView(text(r.fills.size() + " 笔", 10, DETAIL), new LinearLayout.LayoutParams(-2, -2));
        panel.addView(headRow, params(-1, -2));

        // 汇总只用两行文字，去掉整块四格卡片，视觉上少一层色块。
        LinearLayout summary = new LinearLayout(this);
        summary.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams summaryParams = params(-1, -2);
        summaryParams.topMargin = dp(6);
        panel.addView(summary, summaryParams);

        SpannableStringBuilder first = new SpannableStringBuilder();
        span(first, "开仓 ", DETAIL);
        span(first, r.hasOpen() ? numOf(r.openAvg, 8) : "—", INK);
        if (r.hasOpen()) {
            span(first, r.status == RoundBook.Round.PARTIAL ? " · 最大持仓 " : " × ", MUTED);
            span(first, numOf(r.openQty, 8) + " " + CoinIcons.baseOf(r.symbol), INK);
        }
        TextView firstLine = text("", 10.5f, MUTED);
        firstLine.setText(first, TextView.BufferType.SPANNABLE);
        summary.addView(firstLine, new LinearLayout.LayoutParams(-1, -2));

        SpannableStringBuilder second = new SpannableStringBuilder();
        span(second, r.status == RoundBook.Round.PARTIAL ? "现价 " : "平仓 ", DETAIL);
        span(second, r.hasClose() ? numOf(r.closeAvg, 8) : "—", INK);
        if (r.pnlKnown && r.hasClose()) {
            span(second, r.status == RoundBook.Round.PARTIAL ? " · 累计已实现 " : " · 已实现 ", DETAIL);
            span(second, pnlMoney(r.pnl), r.pnl > 0 ? GREEN : r.pnl < 0 ? RED : MUTED);
        } else if (r.status == RoundBook.Round.OPEN || r.status == RoundBook.Round.PARTIAL) {
            span(second, " · ", DETAIL);
            span(second, r.status == RoundBook.Round.PARTIAL ? "部分平仓" : "持仓中",
                r.status == RoundBook.Round.PARTIAL ? AMBER : DETAIL);
        }
        TextView secondLine = text("", 10.5f, MUTED);
        secondLine.setText(second, TextView.BufferType.SPANNABLE);
        LinearLayout.LayoutParams secondParams = params(-1, -2);
        secondParams.topMargin = dp(1);
        summary.addView(secondLine, secondParams);

        // 成交明细偶尔比官方已平仓量少一截（订单快照停在成交中途），把差额如实标出来。
        double fillTotal = 0;
        for (RoundBook.Fill fill : r.fills) fillTotal += fill.qty;
        if (r.status == RoundBook.Round.CLOSED && r.hasClose()
                && Math.abs(fillTotal - r.closeQty) > Math.max(1e-9, Math.abs(r.closeQty) * 1e-6)) {
            SpannableStringBuilder note = new SpannableStringBuilder();
            span(note, "成交明细 ", DETAIL);
            span(note, numOf(fillTotal, 8) + " " + CoinIcons.baseOf(r.symbol), MUTED);
            span(note, " · 官方已平仓 ", DETAIL);
            span(note, numOf(r.closeQty, 8) + " " + CoinIcons.baseOf(r.symbol), MUTED);
            span(note, " · 盈/亏按官方口径（含手续费）", FAINT);
            TextView noteLine = text("", 9.5f, FAINT);
            noteLine.setText(note, TextView.BufferType.SPANNABLE);
            LinearLayout.LayoutParams noteParams = params(-1, -2);
            noteParams.topMargin = dp(1);
            summary.addView(noteLine, noteParams);
        }

        // 单行五列表格：开平仓、时间、数量、价格、盈亏都放在同一行，避免每笔两行。
        LinearLayout tableHead = new LinearLayout(this);
        tableHead.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams tableHeadParams = params(-1, -2);
        tableHeadParams.topMargin = dp(8);
        tableHeadParams.bottomMargin = dp(2);
        panel.addView(tableHead, tableHeadParams);
        tableHead.addView(text("操作", 9, FAINT), new LinearLayout.LayoutParams(dp(34), -2));
        tableHead.addView(text("时间", 9, FAINT), new LinearLayout.LayoutParams(dp(68), -2));
        TextView qtyHead = text("数量（" + CoinIcons.baseOf(r.symbol) + "）", 9, FAINT);
        qtyHead.setGravity(Gravity.END);
        tableHead.addView(qtyHead, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView priceHead = text("成交价", 9, FAINT);
        priceHead.setGravity(Gravity.END);
        tableHead.addView(priceHead, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView pnlHead = text("盈/亏", 9, FAINT);
        pnlHead.setGravity(Gravity.END);
        tableHead.addView(pnlHead, new LinearLayout.LayoutParams(0, -2, 1f));

        final String[] labels = new String[r.fills.size()];
        double held = 0;
        boolean hasShare = false;
        for (int i = 0; i < r.fills.size(); i++) {
            RoundBook.Fill f = r.fills.get(i);
            boolean open = PositionBook.opening(f.trade.action);
            if (open) { held += f.qty; labels[i] = i == 0 ? "开仓" : "加仓"; }
            else { held -= f.qty; labels[i] = held > 1e-9 ? "减仓" : "平仓"; }
            try {
                if (!RoundBook.sameQuantity(Double.parseDouble(f.trade.qty), f.qty)) hasShare = true;
            } catch (Exception ignored) {}
        }

        SimpleDateFormat fmt = new SimpleDateFormat("HH:mm:ss", Locale.CHINA);
        final SimpleDateFormat dayFmt = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA);
        android.widget.ListView list = new android.widget.ListView(this);
        list.setDivider(new ColorDrawable(HAIR));
        list.setDividerHeight(1);
        list.setClipToPadding(false);
        list.setAdapter(new android.widget.BaseAdapter() {
            public int getCount() { return r.fills.size(); }
            public Object getItem(int i) { return r.fills.get(i); }
            public long getItemId(int i) { return i; }
            public boolean isEnabled(int i) { return false; }
            public View getView(int i, View recycled, android.view.ViewGroup parent) {
                RoundBook.Fill f = r.fills.get(i);
                TradeHistorySupport.Trade t = f.trade;
                boolean open = PositionBook.opening(t.action);
                int actionColor = open ? sideColor : PRIMARY;
                int actionBg = open ? sideBg : PRIMARY_SOFT;

                LinearLayout row = new LinearLayout(MainActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(0), dp(4), dp(0), dp(4));

                TextView chip = text(labels[i], 9, actionColor);
                chip.setTypeface(Typeface.DEFAULT_BOLD);
                chip.setGravity(Gravity.CENTER);
                chip.setPadding(dp(3), dp(1), dp(3), dp(1));
                chip.setBackground(fill(actionBg, 5));
                row.addView(chip, new LinearLayout.LayoutParams(dp(34), -2));

                TextView time = text(stamp(t.time, fmt, dayFmt), 9.5f, MUTED);
                row.addView(time, new LinearLayout.LayoutParams(dp(68), -2));

                boolean share = false;
                try { share = !RoundBook.sameQuantity(Double.parseDouble(t.qty), f.qty); } catch (Exception ignored) {}
                TextView qty = text(numOf(f.qty, 8) + (share ? "*" : ""), 10, share ? AMBER : INK);
                qty.setGravity(Gravity.END);
                row.addView(qty, new LinearLayout.LayoutParams(0, -2, 1f));

                TextView price = text(num(t.price, 8), 10, INK);
                price.setGravity(Gravity.END);
                row.addView(price, new LinearLayout.LayoutParams(0, -2, 1f));

                String money = "";
                double moneyValue = 0;
                boolean hasMoney = false;
                if (!open && t.pnl != null && !t.pnl.trim().isEmpty()) {
                    try {
                        moneyValue = Double.parseDouble(t.pnl.trim());
                        money = pnlMoney(moneyValue);
                        hasMoney = true;
                    } catch (Exception ignored) {
                        money = t.pnl.trim();
                    }
                }
                TextView pnl = text(money, 10, hasMoney ? (moneyValue > 0 ? GREEN : moneyValue < 0 ? RED : INK2) : INK2);
                pnl.setTypeface(money.isEmpty() ? Typeface.DEFAULT : Typeface.DEFAULT_BOLD);
                pnl.setGravity(Gravity.END);
                row.addView(pnl, new LinearLayout.LayoutParams(0, -2, 1f));
                return row;
            }
        });
        // 明细多时列表内部滚动，不把弹窗撑出屏幕。
        int listHeight = Math.min(dp(360), Math.max(dp(70), r.fills.size() * dp(27) + dp(4)));
        panel.addView(list, new LinearLayout.LayoutParams(-1, listHeight));

        if (hasShare) {
            TextView note = text("* 橙色数量为跨组订单中属于本组的数量", 9.5f, AMBER);
            LinearLayout.LayoutParams noteParams = params(-1, -2);
            noteParams.topMargin = dp(2);
            panel.addView(note, noteParams);
        }

        // 关闭做成右下角文字按钮，不再占一整条灰底块。
        TextView close = text("关闭", 11, DETAIL);
        close.setGravity(Gravity.CENTER);
        close.setPadding(dp(8), dp(8), dp(8), dp(4));
        LinearLayout.LayoutParams closeParams = params(-1, -2);
        closeParams.topMargin = dp(2);
        panel.addView(close, closeParams);
        AlertDialog dialog = dialog(panel);
        close.setOnClickListener(v -> dialog.dismiss());
        openFade(dialog);
    }

    /** 向 Spannable 追加一段带颜色的文字。 */
    private static void span(SpannableStringBuilder out, String value, int color) {
        int start = out.length();
        out.append(value);
        out.setSpan(new ForegroundColorSpan(color), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private CoinIcons coinIcons;

    /** 币安官方图标异步加载；无可靠的精确映射时保留原来的首字母灰底圆标。 */
    private View coinBadge(String symbol) {
        String base = baseAssetOf(symbol);
        String letter = base.isEmpty() ? "?" : base.substring(0, 1).toUpperCase(Locale.ROOT);
        TextView view = text(letter, 12, INK2);
        view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setGravity(Gravity.CENTER);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(SOFT);
        view.setBackground(circle);
        if (coinIcons == null) coinIcons = new CoinIcons(this);
        return coinIcons.badge(symbol, view);
    }

    /** 去掉计价货币，得到基础币名：BTCUSDT → BTC。 */
    private static String baseAssetOf(String symbol) {
        if (symbol == null) return "";
        String upper = symbol.toUpperCase(Locale.ROOT);
        for (String unit : new String[] { "USDT", "USDC", "BUSD", "USD", "PERP" }) {
            if (upper.endsWith(unit) && upper.length() > unit.length()) {
                return upper.substring(0, upper.length() - unit.length());
            }
        }
        return upper;
    }

    /** 平仓状态：全部平完 / 还剩一部分；持仓中的状态已在卡片右上角，数量行不再重复。 */
    private TextView closeStateChip(RoundBook.Round round) {
        String label;
        int fg;
        int bg;
        if (round.status == RoundBook.Round.CLOSED) {
            label = "已全部平仓";
            fg = INK2;
            bg = SOFT;
        } else if (round.status == RoundBook.Round.PARTIAL) {
            label = "部分平仓";
            fg = AMBER;
            bg = SOFT;
        } else {
            return null;
        }
        TextView chip = text(label, 10, fg);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(7), dp(3), dp(7), dp(3));
        chip.setBackground(fill(bg, 7));
        return chip;
    }

    /** 「标签 + 数值」：标签浅色，数值正常色。 */
    private SpannableStringBuilder figure(String label, String value) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        int start = out.length();
        out.append(label).append(" ");
        out.setSpan(new ForegroundColorSpan(FAINT), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.append(value);
        return out;
    }

    /** 开仓价；没有开仓就显示 —。 */
    private static String openPrice(RoundBook.Round round) {
        if (!round.hasOpen() || round.openAvg <= 0) return "—";
        return priced(numOf(round.openAvg, 8), quoteOf(round.symbol));
    }

    /** 平仓价；已全平才是平仓均价，未平完的官方字段是当前标记价，界面会标成「现价」。 */
    private static String closePrice(RoundBook.Round round) {
        if (!round.hasClose() || round.closeAvg <= 0) return "—";
        return priced(numOf(round.closeAvg, 8), quoteOf(round.symbol));
    }

    /** 数量列：官方 position-history 里 closedVolume 是「已平数量」，maxOpenInterest 只是
     *  历史峰值参考（多次加仓后可能反而小于累计平仓量，800 → 880 这种）。统一只显示已平数量，
     *  没平过的才显示持仓数量，避免「2300 → 10 张」「800 → 880 张」这类误读。
     *  单位不用「张」，直接用币种基础名（MUUSDT → MU、CLUSDT → CL），避免把合约张数当成币的数量。 */
    private static String quantityText(RoundBook.Round round) {
        String openQty = numOf(round.openQty, 8);
        String closeQty = numOf(round.shownCloseQty(), 8);
        String unit = CoinIcons.baseOf(round.symbol);
        if (round.hasClose()) return "已平 " + closeQty + " " + unit;
        if (round.hasOpen()) return "持仓 " + openQty + " " + unit;
        return "";
    }

    /** 价格列：开仓价 → 平仓价，带计价单位；未平完的用「现价」。 */
    private static String priceText(RoundBook.Round round) {
        String quote = quoteOf(round.symbol);
        if (round.hasOpen() && round.hasClose()) {
            return numOf(round.openAvg, 8) + " → " + priced(numOf(round.closeAvg, 8), quote);
        }
        if (round.hasOpen()) return round.openAvg > 0 ? priced(numOf(round.openAvg, 8), quote) : "";
        if (round.hasClose()) return round.closeAvg > 0 ? priced(numOf(round.closeAvg, 8), quote) : "";
        return "";
    }

    /** 「开」「平」做成圆形小徽章：圆底 + 单字，一眼分清方向。 */
    private static final class BadgeSpan extends ReplacementSpan {
        private final int bg;
        private final int fg;
        private final float textSize;
        private final float pad;

        BadgeSpan(int bg, int fg, float textSize, float pad) {
            this.bg = bg;
            this.fg = fg;
            this.textSize = textSize;
            this.pad = pad;
        }

        private float width(Paint paint, CharSequence text, int start, int end) {
            Paint p = new Paint(paint);
            p.setTextSize(textSize);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            return p.measureText(text, start, end) + pad * 2;
        }

        @Override public int getSize(Paint paint, CharSequence text, int start, int end,
                Paint.FontMetricsInt fm) {
            int w = Math.round(width(paint, text, start, end));
            if (fm != null) {
                Paint p = new Paint(paint);
                p.setTextSize(textSize);
                Paint.FontMetricsInt m = p.getFontMetricsInt();
                fm.ascent = Math.min(fm.ascent, m.ascent);
                fm.descent = Math.max(fm.descent, m.descent);
            }
            return w;
        }

        @Override public void draw(Canvas canvas, CharSequence text, int start, int end,
                float x, int top, int y, int bottom, Paint paint) {
            Paint text_paint = new Paint(paint);
            text_paint.setAntiAlias(true);
            text_paint.setTextSize(textSize);
            text_paint.setTypeface(Typeface.DEFAULT_BOLD);
            float w = width(paint, text, start, end);
            float h = textSize * 1.75f;
            float cy = (top + bottom) / 2f;

            Paint circle = new Paint(Paint.ANTI_ALIAS_FLAG);
            circle.setColor(bg);
            canvas.drawRoundRect(new RectF(x, cy - h / 2f, x + w, cy + h / 2f), h / 2f, h / 2f, circle);

            text_paint.setColor(fg);
            float baseline = cy - (text_paint.descent() + text_paint.ascent()) / 2f;
            canvas.drawText(text, start, end, x + pad, baseline, text_paint);
        }
    }

    private void badge(SpannableStringBuilder line, String label, int bg, int fg) {
        int start = line.length();
        line.append(label);
        line.setSpan(new BadgeSpan(bg, fg, dp(9), dp(3)), start, line.length(),
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** 计价单位：从交易对尾巴取，取不到就不硬写。 */
    private static String quoteOf(String symbol) {
        if (symbol == null) return "";
        String upper = symbol.toUpperCase(Locale.ROOT);
        for (String unit : new String[] { "USDT", "USDC", "BUSD", "USD" }) {
            if (upper.endsWith(unit)) return unit;
        }
        return "";
    }

    /** 价格后面统一带计价单位，一眼看出这是价格而不是数量。 */
    private static String priced(String value, String quote) {
        return quote.isEmpty() ? value : value + " " + quote;
    }

    /** 持有时间：分钟级到天级，够读就好。 */
    private static String spanText(long millis) {
        if (millis <= 0) return "";
        long minutes = millis / 60_000L;
        if (minutes < 1) return "不到 1 分钟";
        if (minutes < 60) return minutes + " 分钟";
        long hours = minutes / 60;
        long rest = minutes % 60;
        if (hours < 24) return rest == 0 ? hours + " 小时" : hours + " 小时 " + rest + " 分";
        long days = hours / 24;
        long left = hours % 24;
        return left == 0 ? days + " 天" : days + " 天 " + left + " 小时";
    }

    private static String numOf(double value, int maxDecimals) {
        if (Double.isNaN(value) || Double.isInfinite(value)) return "-";
        java.math.BigDecimal decimal = new java.math.BigDecimal(value)
            .setScale(maxDecimals, java.math.RoundingMode.HALF_UP);
        return num(decimal.toPlainString(), maxDecimals);
    }

    /** 数字：去尾零并加千分位。 */
    private static String num(String raw, int maxDecimals) {
        if (raw == null || raw.trim().isEmpty()) return "";
        try {
            java.math.BigDecimal value = new java.math.BigDecimal(raw.trim())
                .setScale(maxDecimals, java.math.RoundingMode.HALF_UP).stripTrailingZeros();
            if (value.scale() < 0) value = value.setScale(0);
            return java.text.NumberFormat.getNumberInstance(Locale.US).format(value);
        } catch (Exception ignored) {
            return raw;
        }
    }

    private static String usdtText(double value) {
        if (value <= 0 || Double.isNaN(value) || Double.isInfinite(value)) return "";
        return new java.text.DecimalFormat("#,##0.00").format(value);
    }

}
