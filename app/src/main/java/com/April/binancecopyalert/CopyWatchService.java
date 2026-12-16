package com.April.binancecopyalert;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import java.io.File;
import java.net.Proxy;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class CopyWatchService extends Service {
    public static final String PREFS = "copy_watch_preferences";
    public static final String ACTION_START = "com.April.binancecopyalert.START";
    public static final String ACTION_CHECK = "com.April.binancecopyalert.CHECK";
    public static final String ACTION_STOP = "com.April.binancecopyalert.STOP";
    public static final String ACTION_UPDATE = "com.April.binancecopyalert.UPDATE";
    public static final String EXTRA_TARGET = "target_input";
    private static final String SERVICE_CHANNEL = "copy_monitor_status";
    /** 声音按开平方向分成两个渠道：渠道声音创建后不可改，只能换新渠道 ID。 */
    static final String TRADE_CHANNEL_OPEN = "copy_trade_open_v5";
    static final String TRADE_CHANNEL_CLOSE = "copy_trade_close_v5";
    /** 下架公告专用渠道：约 3 秒快速滴滴滴警报声，和开平仓两种提示音都不一样。v4：用独立 wav 文件（旧资源 id 被系统缓存串音）。 */
    static final String DELIST_CHANNEL = "delist_alert_v4";
    /** 成交通知用独立分组：ColorOS 的自动分组（Aggregate_AlertingSection）会把无组通知并成摘要，摘要不弹横幅时子通知也被压掉。 */
    private static final String GROUP_TRADE_OPEN = "trade_open";
    private static final String GROUP_TRADE_CLOSE = "trade_close";
    public static final String ACTION_ALERT = "com.April.binancecopyalert.ALERT";
    public static final String ALERT_KIND = "alert_kind";
    public static final String ALERT_TITLE = "alert_title";
    public static final String ALERT_BODY = "alert_body";
    /** 点交易提醒通知进入 App 时触发弹窗的动作与内容（与前台广播同一份标题/摘要）。 */
    public static final String ACTION_OPEN_ALERT = "com.April.binancecopyalert.OPEN_ALERT";
    private static final int ONGOING_ID = 7110;
    private static final int ALERT_OPEN_ID = 7112;
    private static final int ALERT_CLOSE_ID = 7113;
    private static final long POLL_MS = 1_500L;
    private static final long NEXT_TARGET_MS = 2_500L;
    private static final long CHECK_TIMEOUT_MS = 35_000L;

    private static CopyWatchService currentInstance;

    static boolean isChecking() { return currentInstance != null && currentInstance.state.busy(); }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final MonitorState state = new MonitorState();
    private SharedPreferences prefs;
    private TradeHistorySupport.Target target;
    private Future<?> task;
    private BinanceTradeTransport transport;
    private int latestStartId;

    // 仅主线程调度；同一时刻最多一个待执行的轮询或一个在途检查。
    private boolean pollScheduled;
    private Runnable checkTimeout;
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            pollScheduled = false;
            step();
        }
    };
    private int cursor;
    private long lastPublishAt;
    private long lastNotifyAt;
    private String lastOngoingText = "";

    @Override public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        currentInstance = this;
        createChannels(this);
        // 常驻服务起来后也把云同步线程带上：App 界面关掉时，后台改动照样能同步出去。
        CloudSync.startAutoSync(this);
        // 下架公告轮询跟着常驻服务跑：App 界面关掉、锁屏时也能第一时间收到专属通知。
        DelistWatch.startLoop(this);
    }

    static String savedInput(SharedPreferences prefs) {
        return prefs.getString(EXTRA_TARGET, prefs.getString("uid", TradeHistorySupport.DEFAULT_ID));
    }

    /** 本机成交档案目录：独立于 SharedPreferences，历史越积越多也不会把 24 小时快照撑大。 */
    static File archiveDir(Context context) { return new File(context.getFilesDir(), "archive"); }

    /** One snapshot per copy-trader so switching targets keeps each history. */
    static String snapshotKey(String identity) { return "snapshot:" + identity; }

    static TradeHistorySupport.History savedHistory(SharedPreferences prefs, String identity, long now) {
        try { return TradeHistorySupport.History.read(prefs.getString(snapshotKey(identity), ""), identity, now); }
        catch (Exception e) { return TradeHistorySupport.History.empty(identity); }
    }

    /** An empty host and port means direct mode; a half-filled configuration is treated as not configured. */
    static Proxy savedProxy(SharedPreferences prefs) {
        String host = prefs.getString("proxy_host", "").trim();
        String port = prefs.getString("proxy_port", "").trim();
        if (host.isEmpty() && port.isEmpty()) return null;
        if (host.isEmpty() || port.isEmpty()) return null;
        try { return BinanceProxyConfig.parse(prefs.getString("proxy_type", "http"), host, port); }
        catch (IllegalArgumentException e) { return null; }
    }

    /** Remembers whether the no-VPN CloudFront front route is enabled. */
    static boolean frontEnabled(SharedPreferences prefs) {
        return prefs.getBoolean("front_enabled", true);
    }

    static String savedFrontHost(SharedPreferences prefs) {
        String host = prefs.getString("front_host", "").trim();
        return !host.isEmpty() && BinanceFrontRoute.isSafeFrontHost(host) ? host : BinanceFrontRoute.DEFAULT_FRONT_HOST;
    }

    /**
     * 前置主机热备：同一台 CloudFront 发行版换节点后，名字可能整批失效。
     * 用户没手动填过主机时，记下最近发现的一台可用主机名，切换时才不用重新去 DoH 找。
     */
    static String backupFrontHost(SharedPreferences prefs) {
        String host = prefs.getString("front_host_backup", "").trim();
        return !host.isEmpty() && BinanceFrontRoute.isSafeFrontHost(host) ? host : "";
    }

    static String savedRouteLabel(SharedPreferences prefs) {
        String host = prefs.getString("proxy_host", "").trim();
        String port = prefs.getString("proxy_port", "").trim();
        if (!host.isEmpty() && !port.isEmpty()) {
            String type = prefs.getString("proxy_type", "http");
            return ("socks5".equals(type) ? "SOCKS5 " : "HTTP代理 ") + host + ":" + port;
        }
        if (frontEnabled(prefs)) return "前置 " + savedFrontHost(prefs);
        return "直连";
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        latestStartId = startId;
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            state.stop();
            handler.removeCallbacks(poll);
            pollScheduled = false;
            cancelWork();
            BackgroundGuard.stop(this);
            prefs.edit().putBoolean("active", false).putBoolean("checking", false)
                .putString("status", "监控已停止").apply();
            publish();
            stopForeground(true);
            stopSelfResult(startId);
            return START_NOT_STICKY;
        }
        boolean start = ACTION_START.equals(action);
        boolean manual = ACTION_CHECK.equals(action);
        if (!start && !manual && !prefs.getBoolean("active", false)) {
            stopSelfResult(startId);
            return START_NOT_STICKY;
        }

        // Enter the foreground promptly for both a continuing monitor and a one-off sync.
        startForeground(ONGOING_ID, ongoing("正在连接 Binance"));
        String input = intent == null ? null : intent.getStringExtra(EXTRA_TARGET);
        TradeHistorySupport.Target requested = TradeHistorySupport.Target.parse(input != null ? input : savedInput(prefs));
        List<TradeHistorySupport.Target> watching = activeTargets();
        if (requested == null && watching.isEmpty()) {
            prefs.edit().putString("status", "跟单地址无效，请重新输入").putBoolean("checking", false).apply();
            publish();
            if (!state.monitoring()) { stopForeground(true); stopSelfResult(startId); }
            return state.monitoring() ? START_STICKY : START_NOT_STICKY;
        }
        target = firstTarget(requested, watching);
        boolean wasMonitoring = state.monitoring();
        boolean active = wasMonitoring || start || prefs.getBoolean("active", false);
        state.setMonitoring(active);
        // 只在配置改变时保存；普通检查和粘性重启不写入临时状态。
        boolean selectionChanged = input != null && requested != null
            && (!requested.input.equals(savedInput(prefs))
                || !requested.identity().equals(prefs.getString("target_identity", "")));
        if (active != prefs.getBoolean("active", false) || selectionChanged) {
            SharedPreferences.Editor editor = prefs.edit().putBoolean("active", active);
            if (selectionChanged) {
                editor.putString(EXTRA_TARGET, requested.input).putString("uid", requested.id)
                    .putString("target_identity", requested.identity());
            }
            editor.apply();
        }
        if (active) {
            // 每次进入前台都重排兜底闹钟：被冻结/被唤醒后时间戳会漂移，重排才能保持 2 分钟一次。
            BackgroundGuard.ensure(this);
            // START_STICKY 可带空 intent。已有检查或定时回调时，系统唤醒不能抢跑。
            if (!state.busy() && !pollScheduled) {
                cursor = 0;
                schedulePoll(manual || !wasMonitoring ? 0L : 400L);
            }
        } else if (manual && !state.busy()) {
            state.setTarget(target.identity());
            enqueueFor(target, false);
        }
        return active ? START_STICKY : START_NOT_STICKY;
    }

    private void schedulePoll(long delayMs) {
        if (!state.monitoring() || state.busy() || pollScheduled) return;
        pollScheduled = handler.postDelayed(poll, delayMs);
    }

    private void clearTimeout() {
        if (checkTimeout != null) handler.removeCallbacks(checkTimeout);
        checkTimeout = null;
    }

    /** 所有已添加的跟单员；列表为空时回退到输入框里那一个地址。 */
    private List<TradeHistorySupport.Target> activeTargets() {
        List<TradeHistorySupport.Target> list = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (TargetItem item : Targets.load(prefs)) {
            TradeHistorySupport.Target parsed = TradeHistorySupport.Target.parse(item.input);
            if (parsed != null && seen.add(parsed.identity())) list.add(parsed);
        }
        if (list.isEmpty()) {
            TradeHistorySupport.Target single = TradeHistorySupport.Target.parse(savedInput(prefs));
            if (single != null) list.add(single);
        }
        return list;
    }

    private static TradeHistorySupport.Target firstTarget(TradeHistorySupport.Target requested,
            List<TradeHistorySupport.Target> watching) {
        if (requested != null) return requested;
        return watching.isEmpty() ? null : watching.get(0);
    }

    private void step() {
        if (!state.monitoring() || state.busy()) return;
        List<TradeHistorySupport.Target> list = activeTargets();
        if (list.isEmpty() || cursor >= list.size()) {
            // 等待期间列表可能被清空或缩短。
            cursor = 0;
            schedulePoll(POLL_MS);
            return;
        }
        TradeHistorySupport.Target next = list.get(cursor++);
        state.setTarget(next.identity());
        enqueueFor(next, false);
    }

    /** 通知里用用户自己起的备注名，没备注就退回编号。 */
    private String nicknameOf(String identity) {
        for (TargetItem item : Targets.load(prefs)) {
            TradeHistorySupport.Target parsed = TradeHistorySupport.Target.parse(item.input);
            if (parsed != null && parsed.identity().equals(identity)) {
                String remark = TargetItem.safeRemark(item.remark);
                return remark.isEmpty() ? item.label() : remark;
            }
        }
        return "跟单员";
    }

    // 工作线程填充后交给主线程；只有仍有效的令牌能提交这一批数据。
    private static final class CheckResult {
        TradeHistorySupport.Merge merged;
        String snapshot;
        String refreshedHost;
        String fillKey;
        Exception failure;
        long latencyAt;
        long latencyMs;
        /** 这一发成交查询是否复用了已有连接（false 表示刚握手，往返里含冷启动）。 */
        boolean warm;
        /** 独立探针量到的单次往返；-1 表示没量到。 */
        long probeMs = -1L;

        void recordLatency(long startedAt) {
            recordLatencyValue(SystemClock.elapsedRealtime() - startedAt);
        }

        void recordLatencyValue(long ms) {
            latencyMs = Math.max(0L, ms);
            latencyAt = System.currentTimeMillis();
        }
    }

    private void enqueueFor(TradeHistorySupport.Target incoming, boolean requestFull) {
        if (incoming == null) return;
        target = incoming;
        long now = System.currentTimeMillis();
        final TradeHistorySupport.History previous = savedHistory(prefs, incoming.identity(), now);
        boolean full = requestFull || previous.needsFull(now);
        final MonitorState.Token token = state.begin(full);
        if (token == null) return; // Full requests coalesce; the executor never accumulates button clicks.
        final TradeHistorySupport.Target requestTarget = incoming;
        final long syncTime = now;
        // 首次建立跟单员只看最近 24 小时；之后从上次成功的位置继续补，拉到的全部留在本机。
        final long since = full ? TradeHistorySupport.cutoff(now)
            : Math.max(1L, previous.lastSuccess - TradeHistorySupport.OVERLAP_MS);
        final Proxy requestProxy = savedProxy(prefs);
        final String requestFront = requestProxy == null && frontEnabled(prefs) ? savedFrontHost(prefs) : null;
        final BinanceTradeTransport requestTransport = new BinanceTradeTransport(requestProxy, requestFront);
        transport = requestTransport;
        // 检查状态由 isChecking() 提供。兜底只对应本次任务，不驱动空闲轮询。
        final long queuedAt = SystemClock.elapsedRealtime();
        checkTimeout = () -> {
            if (!state.accepts(token)) return;
            cancelWork();
            CheckResult timeout = new CheckResult();
            timeout.failure = new SocketTimeoutException("查询超时");
            timeout.recordLatency(queuedAt);
            complete(token, timeout, requestFront);
        };
        handler.postDelayed(checkTimeout, CHECK_TIMEOUT_MS);
        task = worker.submit(new Runnable() {
            @Override public void run() {
                PowerManager.WakeLock wake = null;
                final CheckResult result = new CheckResult();
                long startedAt = SystemClock.elapsedRealtime();
                try {
                    PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
                    if (power != null) {
                        wake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BinanceCopyAlert:sync");
                        wake.setReferenceCounted(false);
                        wake.acquire(180_000L);
                    }
                    TradeHistorySupport.FetchResult fetched;
                    try {
                        fetched = TradeHistorySupport.fetch(requestTarget, since, syncTime, requestTransport);
                    } catch (Exception first) {
                        // A rotated CloudFront host is the most likely cause; rediscover once.
                        if (requestFront == null) throw first;
                        requestTransport.checkCancelled();
                        String refreshed = BinanceFrontRoute.discoverFrontHost(5000);
                        if (refreshed.isEmpty() || refreshed.equals(requestTransport.frontHost())) throw first;
                        requestTransport.setFrontHost(refreshed);
                        fetched = TradeHistorySupport.fetch(requestTarget, since, syncTime, requestTransport);
                        result.refreshedHost = refreshed;
                    }
                    // 界面上的「延迟」只取单次请求往返：整轮多页同步耗时是几秒，不能当网络延迟展示。
                    long roundTrip = requestTransport.lastRoundTripMs();
                    result.warm = requestTransport.lastRequestReused();
                    if (roundTrip > 0) result.recordLatencyValue(roundTrip);
                    else result.recordLatency(startedAt);
                    // 再单独量一次：复用连接被服务端掐掉、或首包带了冷启动时，
                    // 探针的结果才是「现在这条线路到底多快」。
                    result.probeMs = probeRoundTrip(requestTarget, requestFront);
                    if (roundTrip <= 0 && result.probeMs > 0) {
                        result.recordLatencyValue(result.probeMs);
                    }
                    TradeHistorySupport.Merge settled = previous.merge(fetched, token.full, syncTime);
                    // 窗口里只剩平仓时，开仓在更早的页里：每个跟单员补拉一次，把那笔开仓找回来配对。
                    final String fillKey = "open_fill_v1:" + requestTarget.identity();
                    if (!prefs.getBoolean(fillKey, false)
                            && TradeHistorySupport.hasUnmatchedClose(settled.history.trades)) {
                        try {
                            TradeHistorySupport.FetchResult earlier = TradeHistorySupport.fetch(requestTarget,
                                syncTime - TradeHistorySupport.LOOKBACK_MS, syncTime, requestTransport, 4);
                            TradeHistorySupport.History before = settled.history;
                            TradeHistorySupport.Merge deeper = before.merge(earlier, false, syncTime);
                            settled = new TradeHistorySupport.Merge(
                                new TradeHistorySupport.History(before.target, deeper.history.trades,
                                    before.baseline, before.complete, before.lastSuccess, before.lastFull),
                                settled.fresh, settled.warning);
                            result.fillKey = fillKey;
                        } catch (Exception ignored) {
                            // 补拉失败不写标记，下次检查再试。
                        }
                    }
                    requestTransport.checkCancelled();
                    result.merged = settled;
                    result.snapshot = settled.history.toJson().toString();
                    requestTransport.checkCancelled();
                    // 本机档案独立保存，失败不影响快照和通知。
                    try {
                        TradeArchive.merge(archiveDir(CopyWatchService.this), requestTarget.identity(), settled.history.trades);
                    } catch (Exception ignored) {}
                } catch (Exception e) {
                    result.failure = e;
                    result.recordLatency(startedAt);
                } finally {
                    if (wake != null && wake.isHeld()) wake.release();
                }
                handler.post(() -> complete(token, result, requestFront));
            }
        });
    }

    /** 独立探针：一条短连接打一次最小 HEAD，量当前的纯网络往返（毫秒）；失败返回 -1。 */
    private long probeRoundTrip(TradeHistorySupport.Target target, String frontHost) {
        if (frontHost == null || frontHost.trim().isEmpty()) return -1L;
        try {
            String path = target != null && target.portfolio ? PositionHistory.PATH
                : "/bapi/futures/v1/public/future/leaderboard/getOtherTradeList";
            FrontProbe.Result probe = FrontProbe.ping(frontHost.trim(), BinanceFrontRoute.API_HOST, path, 6000);
            return probe.rttMs;
        } catch (Exception ignored) {
            return -1L;
        }
    }

    private void complete(MonitorState.Token token, CheckResult result, String requestFront) {
        // 超时或停止之后的迟到结果既不写盘，也不能改动下一次调度。
        if (!state.finish(token)) return;
        clearTimeout();
        task = null;
        transport = null;
        TradeHistorySupport.Merge merged = result.merged;
        Exception failure = result.failure;
        // 推送抢在任何写盘、状态刷新之前：拿到新成交立即出声、立即发界面横幅。
        if (failure == null && state.monitoring() && !merged.fresh.isEmpty()) {
            dispatchAlerts(merged.fresh, merged.history.target);
        }
        SharedPreferences.Editor editor = prefs.edit()
            .putLong("latency_at", result.latencyAt)
            .putLong("latency_ms", result.latencyMs)
            .putBoolean("latency_ok", failure == null)
            .putBoolean("latency_warm", result.warm)
            .putLong("latency_probe", result.probeMs)
            .putBoolean("checking", false);
        String route = savedRouteLabel(prefs);
        String status;
        List<TradeHistorySupport.Target> watching = activeTargets();
        if (failure == null) {
            if (result.refreshedHost != null && savedFrontHost(prefs).equals(requestFront)
                    && savedProxy(prefs) == null && frontEnabled(prefs)) {
                editor.putString("front_host", result.refreshedHost);
                route = "前置 " + result.refreshedHost;
            }
            if (result.fillKey != null) editor.putBoolean(result.fillKey, true);
            int watched = watching.size();
            if (watched > 1) {
                // 多跟单员时状态行报合计：否则切到谁，看到的都是“刚检查完那一位”的数字。
                // 只读整数计数器：主线程每轮解析 4 份快照会把界面拖住。
                int total = 0;
                for (TradeHistorySupport.Target one : watching) {
                    total += merged.history.target.equals(one.identity())
                        ? merged.history.trades.size() : prefs.getInt("count:" + one.identity(), 0);
                }
                status = watched + " 位跟单员 · 累计 " + total + " 笔";
            } else {
                status = "累计 " + merged.history.trades.size() + " 笔";
            }
            status += " · " + route;
            if (!merged.history.complete) status += " · 结果不完整";
            if (!merged.warning.isEmpty()) status += "\n" + merged.warning;
            editor.putString(snapshotKey(merged.history.target), result.snapshot)
                .putInt("count:" + merged.history.target, merged.history.trades.size());
            // 这一位开了「自动跟随」：抓完成交顺手做一轮目标仓位同步。
            // 独立线程，不占用抓取线程，也不影响通知与写盘；AutoFollow 自己串行、限频。
            TargetItem followItem = TargetItem.find(Targets.load(prefs), merged.history.target);
            if (followItem != null && followItem.follow) {
                final TargetItem requestFollow = followItem;
                final java.util.List<TradeHistorySupport.Trade> freshTrades = merged.fresh;
                final java.util.List<TradeHistorySupport.Trade> historyTrades = merged.history.trades;
                new Thread(() -> AutoFollow.run(CopyWatchService.this, requestFollow, freshTrades, historyTrades),
                    "auto-follow").start();
            }
        } else {
            if (target != null) editor.putLong("fail_at:" + target.identity(), System.currentTimeMillis());
            status = errorMessage(failure) + "\n通道 " + route
                + " · 保留上次成功数据，未将失败记为零成交";

        }
        editor.putString("status", status).apply();
        publish();
        if (state.takePendingFull()) {
            enqueueFor(target, true);
        } else if (state.monitoring()) {
            NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            long now = System.currentTimeMillis();
            if (!status.equals(lastOngoingText) && (now - lastNotifyAt > 2_500L || lastOngoingText.isEmpty())) {
                lastNotifyAt = now;
                lastOngoingText = status;
                manager.notify(ONGOING_ID, ongoing(status));
            }
            // 轮间只等待一次 1 秒，同一轮内仍按原间隔串行检查。
            boolean roundDone = cursor >= watching.size();
            if (roundDone) cursor = 0;
            schedulePoll(roundDone ? POLL_MS : NEXT_TARGET_MS);
        } else {
            stopForeground(true);
            stopSelfResult(latestStartId);
        }
    }

    static String errorMessage(Exception e) {
        if (e instanceof SocketTimeoutException) return "连接 Binance 超时";
        if (e instanceof UnknownHostException) return "无法解析 Binance 或代理域名";
        if (e instanceof java.net.ConnectException) return "连接被拒绝，请检查代理地址、端口和服务是否已启动";
        if (e instanceof java.net.NoRouteToHostException) return "网络不可达，请检查代理或本地网络";
        String text = e.getMessage();
        if (text == null || text.trim().isEmpty()) return "公开成交查询失败";
        return text.length() > 160 ? text.substring(0, 160) : text;
    }

    private void cancelWork() {
        clearTimeout();
        if (transport != null) transport.cancel();
        if (task != null) task.cancel(true);
        transport = null;
        task = null;
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onDestroy() {
        if (currentInstance == this) currentInstance = null;
        state.destroy();
        handler.removeCallbacks(poll);
        pollScheduled = false;
        cancelWork();
        worker.shutdownNow();
        // Only an explicit STOP clears the user's desired monitoring state.
        stopForeground(true);
        super.onDestroy();
    }

    private void publish() {
        long now = System.currentTimeMillis();
        if (now - lastPublishAt < 400L) return;
        lastPublishAt = now;
        sendBroadcast(new Intent(ACTION_UPDATE).setPackage(getPackageName()));
    }

    static void createChannels(Context context) {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            NotificationManager manager = (NotificationManager) context.getSystemService(NOTIFICATION_SERVICE);
            // 旧版单渠道已废弃：先清掉，避免用户继续点进旧渠道改声音。
            for (String legacy : new String[] { "copy_trade_alerts_v3", "copy_trade_alerts_v2", "delist_alert_v1", "copy_trade_open_v4", "copy_trade_close_v4", "delist_alert_v2", "delist_alert_v3" }) {
                try { NotificationManager.class.getMethod("deleteNotificationChannel", String.class)
                    .invoke(manager, legacy); } catch (Exception ignored) {}
            }
            Class<?> type = Class.forName("android.app.NotificationChannel");
            android.media.AudioAttributes attrs = new android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
            for (String id : new String[] { SERVICE_CHANNEL, TRADE_CHANNEL_OPEN, TRADE_CHANNEL_CLOSE, DELIST_CHANNEL }) {
                boolean service = id.equals(SERVICE_CHANNEL);
                boolean opening = id.equals(TRADE_CHANNEL_OPEN);
                boolean delist = id.equals(DELIST_CHANNEL);
                Object channel = type.getConstructor(String.class, CharSequence.class, int.class)
                    .newInstance(id, service ? "后台监控状态" : delist ? "下架公告博弈"
                        : opening ? "开仓 / 加仓提醒" : "平仓 / 减仓提醒",
                        service ? 2 : 4);
                type.getMethod("setDescription", String.class)
                    .invoke(channel, service ? "常驻显示监控是否在跑"
                        : delist ? "币安下架公告即时提醒（3 秒快速滴滴警报）"
                        : opening ? "开仓、加仓成交即时提醒（上扬提示音）"
                        : "平仓、减仓成交即时提醒（下抑提示音）");
                if (!service) {
                    // 三个渠道都是高优先级横幅；声音文件各不相同，闭眼也能按声音分辨是开仓、平仓还是下架公告。
                    type.getMethod("enableVibration", boolean.class).invoke(channel, true);
                    type.getMethod("setVibrationPattern", long[].class)
                        .invoke(channel, delist ? (Object) new long[] { 0L, 90L, 55L, 90L, 55L, 90L, 55L, 90L, 55L, 90L, 55L, 260L }
                            : (Object) new long[] { 0L, 220L, 140L, 220L });
                    type.getMethod("setShowBadge", boolean.class).invoke(channel, true);
                    type.getMethod("enableLights", boolean.class).invoke(channel, true);
                    type.getMethod("setLightColor", int.class)
                        .invoke(channel, delist ? 0xFFFF5A3C : 0xFFF0B90B);
                    android.net.Uri sound = android.net.Uri.parse("android.resource://"
                        + context.getPackageName() + "/"
                        + (delist ? R.raw.sound_delist_alarm3s : opening ? R.raw.sound_open_tone : R.raw.sound_close_tone));
                    type.getMethod("setSound", android.net.Uri.class, android.media.AudioAttributes.class)
                        .invoke(channel, sound, attrs);
                    type.getMethod("setLockscreenVisibility", int.class)
                        .invoke(channel, android.app.Notification.VISIBILITY_PUBLIC);
                }
                NotificationManager.class.getMethod("createNotificationChannel", type).invoke(manager, channel);
            }
        } catch (Exception ignored) {}
    }

    /** 渠道已存在时系统不会改旧设置：删掉重建，把声音、振动、横幅、角标一次性补齐。 */
    static void recreateChannels(Context context) {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            NotificationManager manager = (NotificationManager) context.getSystemService(NOTIFICATION_SERVICE);
            for (String id : new String[] { SERVICE_CHANNEL, TRADE_CHANNEL_OPEN, TRADE_CHANNEL_CLOSE,
                    DELIST_CHANNEL, "delist_alert_v3", "delist_alert_v2", "delist_alert_v1", "copy_trade_alerts_v3", "copy_trade_alerts_v2", "copy_trade_open_v4", "copy_trade_close_v4" }) {
                NotificationManager.class.getMethod("deleteNotificationChannel", String.class).invoke(manager, id);
            }
        } catch (Exception ignored) {}
        createChannels(context);
    }

    /** 一笔新成交都不攒：抓取完成的当下按开/平分组立即推送，两个渠道声音不同。 */
    private void dispatchAlerts(List<TradeHistorySupport.Trade> fresh, String identity) {
        if (fresh == null || fresh.isEmpty()) return;
        List<TradeHistorySupport.Trade> opens = new ArrayList<TradeHistorySupport.Trade>();
        List<TradeHistorySupport.Trade> closes = new ArrayList<TradeHistorySupport.Trade>();
        for (TradeHistorySupport.Trade trade : fresh) {
            if (PositionBook.opening(trade.action)) opens.add(trade);
            else closes.add(trade);
        }
        notifyGroup(identity, opens, true);
        notifyGroup(identity, closes, false);
    }

    /** 金额缩写：928 / 1.2 万 / 3.45 亿。 */
    private static String money(long value) {
        if (value <= 0) return "";
        if (value < 10_000L) return String.valueOf(value);
        if (value < 100_000_000L) {
            double wan = value / 10_000.0d;
            return (wan >= 100 ? String.valueOf(Math.round(wan))
                : String.valueOf(Math.round(wan * 10) / 10.0d)).replace(".0", "") + " 万";
        }
        double yi = value / 100_000_000.0d;
        return (Math.round(yi * 10) / 10.0d) + " 亿";
    }

    /** 同一品种同方向的几笔合并成一行：BTC 多 · 1.5 · 均价 62,340（3 笔）。 */
    private static List<String> groupedLines(List<TradeHistorySupport.Trade> trades) {
        java.util.ArrayList<String> lines = new java.util.ArrayList<String>();
        java.util.ArrayList<String> keys = new java.util.ArrayList<String>();
        double[] qty = new double[trades.size()];
        double[] value = new double[trades.size()];
        int[] count = new int[trades.size()];
        for (TradeHistorySupport.Trade trade : trades) {
            boolean known = !trade.qty.isEmpty() && !trade.price.isEmpty();
            String key = trade.shortSymbol() + "|" + trade.side() + "|" + known;
            int slot = keys.indexOf(key);
            if (slot < 0) { slot = keys.size(); keys.add(key); qty[slot] = 0; value[slot] = 0; count[slot] = 0; }
            qty[slot] += trade.qtyValue();
            value[slot] += trade.notional();
            count[slot]++;
        }
        for (int i = 0; i < keys.size(); i++) {
            String[] parts = keys.get(i).split("\\|");
            StringBuilder line = new StringBuilder(parts[0]);
            if ("1".equals(parts[1])) line.append(" 多");
            else if ("-1".equals(parts[1])) line.append(" 空");
            String qtyText = TradeHistorySupport.Trade.qtyText(qty[i]);
            if (!qtyText.isEmpty()) line.append(" · ").append(qtyText);
            if (qty[i] > 0) {
                String priceText = TradeHistorySupport.Trade.priceText(value[i] / qty[i]);
                if (!priceText.isEmpty()) line.append(" · 均价 ").append(priceText);
            }
            if (count[i] > 1) line.append("（").append(count[i]).append(" 笔）");
            lines.add(line.toString());
        }
        return lines;
    }

    private void notifyGroup(String identity, List<TradeHistorySupport.Trade> trades, boolean opening) {
        if (trades.isEmpty()) return;
        String who = nicknameOf(identity);
        String label = opening ? "开仓/加仓" : "平仓/减仓";
        List<String> lines = groupedLines(trades);

        // 标题：谁 · 做什么（N 笔）；只有一笔时不写笔数，避免噪音。
        String title = who + " · " + label + (trades.size() > 1 ? "（" + trades.size() + " 笔）" : "");

        // 正文：最多 3 行摘要，超过折叠成「等 N 项」；第一行永远是主交易。
        StringBuilder body = new StringBuilder();
        int shown = 0;
        for (String line : lines) {
            if (shown == 3) break;
            if (body.length() > 0) body.append('\n');
            body.append(line);
            shown++;
        }
        if (lines.size() > shown) body.append("\n等 ").append(lines.size()).append(" 项");

        // 详情展开：每笔明细 + 盈亏 + 合计，只在用户下拉时出现，不挤在首屏。
        StringBuilder detail = new StringBuilder();
        double notional = 0;
        double pnl = 0;
        long earliest = Long.MAX_VALUE;
        long latest = 0L;
        for (TradeHistorySupport.Trade trade : trades) {
            if (detail.length() > 0) detail.append('\n');
            detail.append(trade.display());
            notional += trade.notional();
            if (trade.hasPnl()) pnl += trade.pnlValue();
            earliest = Math.min(earliest, trade.time);
            latest = Math.max(latest, Math.max(trade.time, trade.updated));
        }
        StringBuilder footer = new StringBuilder();
        if (notional > 0) footer.append("合计约 ").append(money(Math.round(notional))).append(" U");
        if (pnl != 0) {
            if (footer.length() > 0) footer.append(" · ");
            footer.append("已实现 ").append(pnl > 0 ? "盈 " : "亏 ")
                .append(money(Math.round(Math.abs(pnl)))).append(" U");
        }
        SimpleDateFormat clock = new SimpleDateFormat("HH:mm:ss", java.util.Locale.SIMPLIFIED_CHINESE);
        String when = (earliest == latest ? clock.format(new Date(latest))
            : clock.format(new Date(earliest)) + "–" + clock.format(new Date(latest)));
        if (footer.length() > 0) footer.append(" · ");
        footer.append(when);

        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) {
            String kind = opening ? "open" : "close";
            Notification.Builder nb = notification(title, body.toString(), false,
                    opening ? TRADE_CHANNEL_OPEN : TRADE_CHANNEL_CLOSE)
                .setSubText(footer.toString())
                .setGroup(opening ? GROUP_TRADE_OPEN : GROUP_TRADE_CLOSE)
                .setStyle(new Notification.BigTextStyle().bigText(detail.toString())
                    .setSummaryText(footer.toString()));
            // 点通知进 App 后弹出同一份推送内容。开/平通知各用独立 requestCode，
            // 避免两条通知共用 PendingIntent 时后建的 extras 把前一条覆盖掉。
            Intent openAlert = new Intent(this, MainActivity.class)
                .setAction(ACTION_OPEN_ALERT)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(ALERT_KIND, kind)
                .putExtra(ALERT_TITLE, title)
                .putExtra(ALERT_BODY, body.toString());
            int pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT | 0x04000000;
            nb.setContentIntent(PendingIntent.getActivity(this, opening ? ALERT_OPEN_ID : ALERT_CLOSE_ID,
                openAlert, pendingFlags));
            manager.notify(opening ? ALERT_OPEN_ID : ALERT_CLOSE_ID, nb.build());
        }
        sendBroadcast(new Intent(ACTION_ALERT).setPackage(getPackageName())
            .putExtra(ALERT_KIND, opening ? "open" : "close")
            .putExtra(ALERT_TITLE, title).putExtra(ALERT_BODY, body.toString()));
    }

    private Notification.Builder notification(String title, String body, boolean ongoing) {
        return notification(title, body, ongoing, null);
    }

    private Notification.Builder notification(String title, String body, boolean ongoing, String channelId) {
        Notification.Builder builder = new Notification.Builder(this);
        if (Build.VERSION.SDK_INT >= 26) {
            try { Notification.Builder.class.getMethod("setChannelId", String.class)
                .invoke(builder, ongoing ? SERVICE_CHANNEL : (channelId != null ? channelId : TRADE_CHANNEL_OPEN)); }
            catch (Exception ignored) {}
        } else if (!ongoing) {
            // Android 7 及以下没有渠道，声音直接挂在通知上。
            boolean opening = !TRADE_CHANNEL_CLOSE.equals(channelId);
            builder.setSound(android.net.Uri.parse("android.resource://" + getPackageName() + "/"
                + (opening ? R.raw.sound_open_tone : R.raw.sound_close_tone)));
            builder.setVibrate(new long[] { 0L, 220L, 140L, 220L });
        }
        int pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT | 0x04000000;
        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        builder.setSmallIcon(R.drawable.ic_notify).setContentTitle(title).setContentText(body)
            .setStyle(new Notification.BigTextStyle().bigText(body))
            .setContentIntent(PendingIntent.getActivity(this, 0, open, pendingFlags))
            .setOngoing(ongoing).setAutoCancel(!ongoing).setOnlyAlertOnce(ongoing)
            .setPriority(ongoing ? Notification.PRIORITY_LOW : Notification.PRIORITY_HIGH);
        if (ongoing) {
            Intent stop = new Intent(this, CopyWatchService.class).setAction(ACTION_STOP);
            builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "停止",
                PendingIntent.getService(this, 1, stop, pendingFlags));
        }
        return builder;
    }

    private Notification ongoing(String body) {
        String line = body == null ? "" : body;
        int cut = line.indexOf('\n');
        String head = cut > 0 ? line.substring(0, cut) : line;
        if (head.length() > 90) head = head.substring(0, 88) + "…";
        return notification("币安跟单监控", head.isEmpty() ? "正在监控" : head, true).build();
    }
}
