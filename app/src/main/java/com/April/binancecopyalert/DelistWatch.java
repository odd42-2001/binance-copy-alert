package com.April.binancecopyalert;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 下架公告博弈：轮询币安「下架讯息」公告，一出现「将下架 X」就立刻对 X 开固定倍数空单。
 *
 * 为什么能博弈：币安公告一出，市场先砸盘再阴跌到下线，方向明确（只能做空），
 * 关键是抢在公告扩散开的头几分钟入场。所以这里只读公告列表（标题里就带币种），
 * 不解析正文，省掉一次请求的往返。
 *
 * 网络：公告接口 https://www.binance.com/bapi/... 在本机常常连不上，
 * 和行情一样走 CloudFront 前置（SNI = 前置主机，Host 头仍是 www.binance.com）。
 *
 * 安全口径：只做空、只市价、固定倍数（默认 10×，该币档位不到 10× 就用它能给到的最高倍数）、
 * 每笔固定名义金额；开关默认关闭，开启前必须自己填过金额。
 */
final class DelistWatch {

    // ---- 公告接口 ----
    static final String NEWS_HOST = "www.binance.com";
    private static final String CATALOG_PATH =
        "/bapi/composite/v1/public/cms/article/list/query?type=1&pageNo=1&pageSize=20&catalogId=161";
    /** 币安「下架讯息」分类 id：标题形如「币安将下架 PNUT（2026-12-16）」。 */
    static final int CATALOG_DELIST = 161;

    // ---- 偏好 ----
    static final String P_ENABLED = "delist_enabled";
    static final String P_NOTIONAL = "delist_notional";
    static final String P_LEVERAGE = "delist_leverage";
    static final String P_SEEN = "delist_seen";
    static final String P_BASELINE = "delist_baseline";
    static final String P_LAST = "delist_last";
    static final String P_STATE = "delist_state";
    static final String P_LOG = "delist_log";
    /** 公告记录（界面里「公告记录」面板读它）：最近 60 条，含是否触发下单。 */
    static final String P_NEWS = "delist_news";
    /** 点下架公告通知时打开 App 的哪个面板。 */
    static final String ACTION_OPEN_DELIST = "com.April.binancecopyalert.OPEN_DELIST";
    private static final String NEWS_FILE = "delist-news.json";

    static final double DEFAULT_NOTIONAL = 200.0;
    static final int DEFAULT_LEVERAGE = 10;
    static final int MAX_LEVERAGE = 125;
    /** 开关打开后的公告轮询间隔：15 秒一轮，抢在公告扩散前下单。 */
    private static final long ACTIVE_INTERVAL_MS = 15_000L;
    /** 不开启时也隔这么久看一次，用来随时展示「最近的下架公告」。 */
    private static final long IDLE_INTERVAL_MS = 90_000L;
    /** 公告详情：标题没写币种时用它从正文里抽（合约批量下架公告全靠它抢先机）。 */
    private static final String DETAIL_PATH =
        "/bapi/composite/v1/public/cms/article/detail/query?articleCode=";
    /** 同一币种 7 天内不重复开空：一条下架会先后发合约预告、杠杆公告、现货公告，只跟第一次。 */
    private static final long HUNT_COOLDOWN_MS = 7L * 24L * 60L * 60L * 1000L;
    private static final String P_RETRY = "delist_retry";
    private static final String P_ENRICHED = "delist_enriched_v2";
    private static final String P_HUNTED_PREFIX = "delist_hunted_";

    private DelistWatch() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(CopyWatchService.PREFS, Context.MODE_PRIVATE);
    }

    static boolean enabled(Context context) {
        return prefs(context).getBoolean(P_ENABLED, false);
    }

    static double notional(Context context) {
        double value = prefs(context).getFloat(P_NOTIONAL, (float) DEFAULT_NOTIONAL);
        return value > 0 ? value : 0;
    }

    static int leverage(Context context) {
        int value = prefs(context).getInt(P_LEVERAGE, DEFAULT_LEVERAGE);
        if (value <= 0) value = DEFAULT_LEVERAGE;
        return Math.min(MAX_LEVERAGE, value);
    }

    /** 开关、金额、倍数都能用：金额没填就不允许开启。 */
    static boolean usable(Context context) {
        return enabled(context) && notional(context) > 0;
    }

    static String stateText(Context context) {
        return prefs(context).getString(P_STATE, "");
    }

    static String lastCheckText(Context context) {
        return prefs(context).getString(P_LAST, "");
    }

    // ---- 公告结构 ----

    static final class Article {
        long id;
        String code = "";
        String title = "";
        long releaseDate;
    }

    /** 从标题里抽出来的币种（去重、保序）；PTBUSDT 这类会还原成 PTB。 */
    static List<String> coinsOf(String title) {
        return DelistParse.coinsOf(title);
    }

    /**
     * 标题里带「合约」「杠杆」「借币」这类只下架某个产品的公告算不算信号？
     * 算。币安的规律是先发「合约将下架多个 U 本位永续合约」（正文里才有币种），第二天才发带币种的
     * 「将下架 PNUT」。等后者就晚了整整一天，所以合约/杠杆公告一律先当信号、正文抽到币就立刻做空。
     */
    static boolean isSignalTitle(String title) {
        if (!DelistParse.mentionsDelist(title)) return false;
        // 延期不是新利空；抵押物、批量移除交易对不是「该币要下架」，避免误开一大串空单。
        if (title.contains("延期") || title.contains("推迟")) return false;
        if (title.contains("抵押物") || title.contains("移除部分")) return false;
        if (title.contains("Alpha将移除")) return false;
        return true;
    }

    /** 兼容旧调用：标题里有币种且是下架公告。 */
    static boolean isFullDelisting(String title) {
        return isSignalTitle(title) && !coinsOf(title).isEmpty();
    }

    /** 公告级别：futures=合约预告（最早信号）；spot=正式下架；leverage=杠杆/借币类；other=其他。 */
    static String kindOf(String title) {
        if (title == null) return "other";
        if (title.contains("合约") || title.contains("U本位") || title.contains("永续")) return "futures";
        if (title.contains("杠杆") || title.contains("借币")) return "leverage";
        if (title.contains("将下架") || title.matches(".*下架.*[A-Z].*")) return "spot";
        return "other";
    }

    static String kindLabel(String kind) {
        if ("futures".equals(kind)) return "合约预告";
        if ("leverage".equals(kind)) return "杠杆";
        if ("spot".equals(kind)) return "下架";
        return "";
    }

    /** 读公告列表；失败抛 IOException（调用方决定是否退避）。 */
    static List<Article> fetch(Context context, int readTimeoutMs) throws IOException {
        SharedPreferences prefs = prefs(context);
        String body;
        IOException last = null;
        // 先用保存的前置主机（已实测可用），失败再直连 www.binance.com。
        List<String> routes = new ArrayList<>();
        if (CopyWatchService.frontEnabled(prefs)) routes.add(CopyWatchService.savedFrontHost(prefs));
        routes.add("");
        for (String front : routes) {
            try {
                body = download(prefs, front, readTimeoutMs);
                JSONObject root = new JSONObject(body);
                JSONArray catalogs = root.optJSONObject("data") == null ? null
                    : root.optJSONObject("data").optJSONArray("catalogs");
                List<Article> list = new ArrayList<>();
                for (int i = 0; catalogs != null && i < catalogs.length(); i++) {
                    JSONObject catalog = catalogs.optJSONObject(i);
                    if (catalog == null) continue;
                    JSONArray articles = catalog.optJSONArray("articles");
                    for (int a = 0; articles != null && a < articles.length(); a++) {
                        JSONObject row = articles.optJSONObject(a);
                        if (row == null) continue;
                        Article article = new Article();
                        article.id = row.optLong("id", 0L);
                        article.code = row.optString("code", "");
                        article.title = row.optString("title", "");
                        article.releaseDate = row.optLong("releaseDate", 0L);
                        if (!article.title.isEmpty()) list.add(article);
                    }
                }
                if (!list.isEmpty()) {
                    Collections.sort(list, new Comparator<Article>() {
                        @Override public int compare(Article a, Article b) {
                            return Long.compare(b.releaseDate, a.releaseDate);
                        }
                    });
                }
                return list;
            } catch (IOException failure) {
                last = failure;
            } catch (Exception failure) {
                last = new IOException(failure.getMessage() == null
                    ? failure.getClass().getSimpleName() : failure.getMessage());
            }
        }
        throw last == null ? new IOException("公告接口没有返回内容") : last;
    }

    private static String download(SharedPreferences prefs, String front, int readTimeoutMs) throws IOException {
        return downloadPath(prefs, front, CATALOG_PATH, readTimeoutMs);
    }

    private static String downloadPath(SharedPreferences prefs, String front, String path, int readTimeoutMs) throws IOException {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Accept", "application/json");
        headers.put("Accept-Language", "zh-CN,zh;q=0.9");
        headers.put("clienttype", "web");
        headers.put("lang", "zh-CN");
        headers.put("User-Agent", "Mozilla/5.0 (Linux; Android) BinanceCopyAlert/0.4");
        BinanceFrontRoute.Response response;
        if (front == null || front.isEmpty()) {
            response = BinanceFrontRoute.request("www.binance.com", NEWS_HOST, headers,
                "GET", path, null, 8000, readTimeoutMs);
        } else {
            response = BinanceFrontRoute.request(front, NEWS_HOST, headers,
                "GET", path, null, 8000, readTimeoutMs, BinanceFrontRoute.CHANNEL_DOCS);
        }
        if (response.status < 200 || response.status >= 300) {
            throw new IOException("公告接口 HTTP " + response.status);
        }
        return response.body == null ? "" : response.body;
    }


    /** 读一篇公告详情，拍平成纯文本；失败返回空串（调用方按「抽不到币」处理）。 */
    static String fetchDetail(Context context, String code) {
        if (code == null || code.isEmpty()) return "";
        SharedPreferences prefs = prefs(context);
        List<String> routes = new ArrayList<>();
        if (CopyWatchService.frontEnabled(prefs)) routes.add(CopyWatchService.savedFrontHost(prefs));
        routes.add("");
        for (String front : routes) {
            try {
                String body = downloadPath(prefs, front, DETAIL_PATH + code, 8000);
                JSONObject root = new JSONObject(body);
                JSONObject data = root.optJSONObject("data");
                if (data == null) continue;
                String raw = data.optString("body", "");
                if (raw.isEmpty()) raw = data.optString("content", "");
                String plain = DelistParse.plainText(raw);
                if (!plain.isEmpty()) return plain;
            } catch (Exception ignored) {
            }
        }
        return "";
    }

    // ---- 扫描与下单 ----

    /**
     * 扫一轮：新出现的下架公告 → 抽币种 → 对每个币种开空。
     * 关键改动：标题没写币种的合约/杠杆公告（例如「币安合约将下架多个 U本位永续合约」）
     * 会再读一次公告正文，从「PNUTUSDT / LYNUSDT」里把币抽出来 —— 这才是 12-15 19:15 那条，
     * 比 12-16 的正式下架公告早了一整天。首次扫描仍然只记基线，不追历史公告。
     */
    static String scan(Context context) throws IOException {
        SharedPreferences prefs = prefs(context);
        List<Article> all = fetch(context, 12000);
        prefs.edit().putString(P_LAST, nowText()).apply();
        if (all.isEmpty()) return "公告列表为空";
        rememberNews(context, all);
        enrichStoredNews(context);

        boolean baselineDone = prefs.getBoolean(P_BASELINE, false);
        List<Long> seen = readSeen(prefs);
        if (!baselineDone || seen.isEmpty()) {
            // 建立基线：只展示分类，不补历史公告的单；最多读 5 篇正文，避免首次开启卡太久。
            int baselineBudget = 5;
            for (Article article : all) {
                if (baselineBudget <= 0) break;
                if (isSignalTitle(article.title) && coinsOf(article.title).isEmpty()) {
                    baselineBudget--;
                    List<String> coins = new ArrayList<>();
                    String plain = fetchDetail(context, article.code);
                    coins.addAll(DelistParse.coinsFromText(plain));
                    updateNewsRow(context, article, coins, isSignalTitle(article.title) && !coins.isEmpty());
                }
            }
            JSONArray ids = new JSONArray();
            for (Article article : all) ids.put(article.id);
            prefs.edit().putBoolean(P_BASELINE, true).putString(P_SEEN, ids.toString()).apply();
            Article newest = all.get(0);
            return "已记录 " + all.size() + " 条公告作为基线 · 最新：" + newest.title;
        }

        List<Article> fresh = new ArrayList<>();
        for (Article article : all) {
            if (!seen.contains(article.id)) fresh.add(article);
        }
        if (fresh.isEmpty()) {
            Article newest = all.get(0);
            return "暂无新下架公告 · 最新：" + newest.title;
        }

        StringBuilder summary = new StringBuilder();
        List<Article> signaled = new ArrayList<>();
        for (Article article : fresh) {
            boolean signalTitle = isSignalTitle(article.title);
            List<String> coins = new ArrayList<>(coinsOf(article.title));
            boolean detailFailed = false;
            if (signalTitle && coins.isEmpty() && article.code != null && !article.code.isEmpty()) {
                // 标题没币种：读正文。正文里常写「PNUTUSDT 和 PNUTUSDC」。
                String plain = fetchDetail(context, article.code);
                if (plain.isEmpty()) detailFailed = true;
                else coins.addAll(DelistParse.coinsFromText(plain));
            }
            // 标题和正文可能都提到同一个币，去重后再下单/记录。
            List<String> uniqueCoins = new ArrayList<>();
            for (String coin : coins) {
                if (!uniqueCoins.contains(coin)) uniqueCoins.add(coin);
            }
            coins = uniqueCoins;
            boolean signal = signalTitle && !coins.isEmpty();
            updateNewsRow(context, article, coins, signal);
            if (detailFailed && coins.isEmpty()) {
                int tries = prefs.getInt(P_RETRY + article.id, 0) + 1;
                prefs.edit().putInt(P_RETRY + article.id, tries).apply();
                if (tries < 5) continue; // 留在未读里，下一轮再读正文
            }
            if (!seen.contains(article.id)) seen.add(article.id);
            saveSeen(prefs, seen);
            if (!signal) continue;
            signaled.add(article);
            summary.append(article.title).append(" → ");
            for (int i = 0; i < coins.size(); i++) {
                if (i > 0) summary.append("、");
                summary.append(coins.get(i));
            }
            summary.append("：");
            List<String> toHunt = new ArrayList<>();
            for (String coin : coins) {
                if (recentlyHunted(prefs, coin)) {
                    summary.append(coin).append(" 7 天内已开空，跳过；");
                } else {
                    toHunt.add(coin);
                }
            }
            if (!toHunt.isEmpty()) summary.append(hunt(context, toHunt, article.title));
            summary.append("\n");
        }
        String text = summary.length() == 0 ? "新公告里没有可做空的下架信号" : summary.toString().trim();
        prefs.edit().putString(P_STATE, text).apply();
        if (signaled.size() > 0) {
            appendRecord(context, signaled, text);
            notify(context, "下架公告 · 按 " + leverage(context) + "× 做空", text);
        }
        return text;
    }

    private static List<Long> readSeen(SharedPreferences prefs) {
        List<Long> seen = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs.getString(P_SEEN, "[]"));
            for (int i = 0; i < array.length(); i++) seen.add(array.optLong(i, 0L));
        } catch (Exception ignored) {
        }
        return seen;
    }

    private static void saveSeen(SharedPreferences prefs, List<Long> seen) {
        JSONArray ids = new JSONArray();
        for (Long id : seen) ids.put(id.longValue());
        prefs.edit().putString(P_SEEN, ids.toString()).apply();
    }

    private static boolean recentlyHunted(SharedPreferences prefs, String coin) {
        if (coin == null || coin.isEmpty()) return false;
        long at = prefs.getLong(P_HUNTED_PREFIX + coin, 0L);
        return at > 0 && System.currentTimeMillis() - at < HUNT_COOLDOWN_MS;
    }

    /** 一条公告的标题/币种/信号分类写回「公告记录」。 */
    private static void updateNewsRow(Context context, Article article, List<String> coins, boolean signal) {
        JSONArray rows = readNews(context);
        boolean found = false;
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null || row.optLong("id", -1L) != article.id) continue;
            found = true;
            try {
                row.put("title", article.title);
                row.put("code", article.code == null ? "" : article.code);
                row.put("coins", new JSONArray(coins == null ? new ArrayList<String>() : coins).toString());
                row.put("signal", signal);
                if (article.releaseDate > 0) row.put("at", article.releaseDate);
            } catch (Exception ignored) {
            }
            break;
        }
        if (!found) {
            try {
                JSONObject row = new JSONObject();
                row.put("id", article.id).put("title", article.title).put("code", article.code)
                    .put("at", article.releaseDate > 0 ? article.releaseDate : System.currentTimeMillis())
                    .put("caught", System.currentTimeMillis())
                    .put("coins", new JSONArray(coins == null ? new ArrayList<String>() : coins).toString())
                    .put("signal", signal).put("handled", false);
                rows.put(row);
            } catch (Exception ignored) {
            }
        }
        prefs(context).edit().putString(P_NEWS, rows.toString()).apply();
    }

    /**
     * 一次性修补旧记录：把历史里因「标题没币种」被标成仅记录的合约公告补上正文币种；
     * 同时把旧版本错误保存的 PTBUSDT 这种「币+USDT」还原成 PTB。只更新展示，不补历史下单。
     */
    private static void enrichStoredNews(Context context) {
        SharedPreferences prefs = prefs(context);
        if (prefs.getBoolean(P_ENRICHED, false)) return;
        JSONArray rows = readNews(context);
        int budget = 4;
        boolean failed = false;
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            String title = row.optString("title", "");
            List<String> coins = new ArrayList<>();
            try {
                JSONArray stored = new JSONArray(row.optString("coins", "[]"));
                for (int c = 0; c < stored.length(); c++) {
                    String coin = DelistParse.normalizeCoin(stored.optString(c, ""));
                    if (coin != null && !coins.contains(coin)) coins.add(coin);
                }
            } catch (Exception ignored) {
            }
            boolean signal = isSignalTitle(title) && !coins.isEmpty();
            if (coins.isEmpty() && budget > 0 && isSignalTitle(title)) {
                String code = row.optString("code", "");
                if (!code.isEmpty()) {
                    budget--;
                    String plain = fetchDetail(context, code);
                    if (plain.isEmpty()) {
                        failed = true;
                    } else {
                        List<String> bodyCoins = DelistParse.coinsFromText(plain);
                        if (!bodyCoins.isEmpty()) {
                            coins.addAll(bodyCoins);
                            signal = true;
                        }
                    }
                }
            }
            try {
                row.put("coins", new JSONArray(coins).toString());
                row.put("signal", signal);
            } catch (Exception ignored) {
            }
        }
        prefs.edit().putString(P_NEWS, rows.toString()).apply();
        if (!failed) prefs.edit().putBoolean(P_ENRICHED, true).apply();
    }

    /**
     * 对一批币种开固定倍数空单。倍数固定在 preferLeverage（默认 10×）；
     * 该币在目标名义金额下档位低于这个倍数，就退到它能给到的最高倍数，并如实写进结果。
     */
    static String hunt(Context context, List<String> coins, String title) {
        SharedPreferences prefs = prefs(context);
        int env = FuturesApi.environment(context);
        double wantNotional = notional(context);
        if (wantNotional <= 0) return "没填每笔金额，未下单";
        int wantLeverage = leverage(context);

        FuturesApi api = FuturesApi.forEnvironment(context, env);
        if (!api.ready()) return "当前环境（" + ApiEnvironment.label(env) + "）还没填 API Key";
        StringBuilder out = new StringBuilder();
        try {
            api.syncTime();
        } catch (Exception ignored) {
        }
        Map<String, JSONArray> brackets;
        try {
            brackets = loadBrackets(api);
        } catch (Exception failure) {
            brackets = new HashMap<>();
        }
        boolean dual = true;
        try {
            dual = api.dualSide();
        } catch (Exception ignored) {
        }
        JSONObject specs = exchangeSpecs(context, api);
        double available = -1;
        try {
            available = availableUsdt(api);
        } catch (Exception ignored) {
        }
        long now = System.currentTimeMillis();
        List<FollowLedger.Entry> ledger = new ArrayList<>();

        for (String coin : coins) {
            String symbol = coin + "USDT";
            String head = coin + "：" + symbol + " ";
            try {
                double price = price(api, symbol);
                if (price <= 0) {
                    out.append(head).append("拿不到价格，跳过；");
                    ledger.add(entry(context, symbol, "SELL", "", price, 0, wantLeverage, env,
                        "failed", "no-price", title, "拿不到价格"));
                    continue;
                }
                double step = stepFor(specs, symbol);
                double minNotional = minNotional(specs, symbol);
                double qty = floorStep(wantNotional / price, step);
                double notional = qty * price;
                if (qty <= 0 || notional < Math.max(5.0, minNotional)) {
                    out.append(head).append("数量太小（名义 ").append(money(notional))
                        .append("U < 最小 ").append(money(Math.max(5.0, minNotional)))
                        .append("U），跳过；");
                    ledger.add(entry(context, symbol, "SELL", "0", price, notional, wantLeverage, env,
                        "failed", "too-small", title, "数量太小"));
                    continue;
                }
                int orderLev = wantLeverage;
                boolean clamped = false;
                int maxLev = maxLeverageFor(brackets, symbol, notional);
                if (maxLev > 0 && maxLev < orderLev) {
                    orderLev = maxLev;
                    clamped = true;
                }
                if (available >= 0 && notional / orderLev > available + 0.000001) {
                    out.append(head).append("余额不足：约需保证金 ").append(money(notional / orderLev))
                        .append("U（").append(orderLev).append("×），可用 ").append(money(available)).append("U，跳过；");
                    ledger.add(entry(context, symbol, "SELL", "", price, notional, orderLev, env,
                        "failed", "balance", title, "保证金不足"));
                    continue;
                }
                String qtyText = format(qty, step);
                String note = "下架公告 · 固定 " + money(notional) + "U · " + orderLev + "×"
                    + (clamped ? "（该币最高只有 " + orderLev + "×，已自动换算保证金）" : "");
                boolean levOk = true;
                String levError = "";
                try {
                    api.setLeverage(symbol, orderLev);
                } catch (Exception failure) {
                    levOk = false;
                    levError = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
                }
                if (!levOk) {
                    out.append(head).append("设置 ").append(orderLev).append("× 失败：").append(levError).append("；");
                    ledger.add(entry(context, symbol, "SELL", qtyText, price, notional, orderLev, env,
                        "failed", "leverage", title, note + "\n" + levError));
                    continue;
                }
                String clientId = "dl" + (now % 1000000000L) + symbol;
                try {
                    JSONObject result = api.marketOrder(symbol, "SELL",
                        dual ? "SHORT" : "BOTH", qtyText, !dual, clientId);
                    String orderId = String.valueOf(result.optLong("orderId", 0L));
                    String status = result.optString("status", "");
                    String executed = result.optString("executedQty", "");
                    String avg = result.optString("avgPrice", "");
                    if (available >= 0) available = Math.max(0, available - notional / orderLev);
                    prefs.edit().putLong(P_HUNTED_PREFIX + coin, now).apply();
                    out.append(head).append("已开空 ").append(qtyText).append("（").append(money(notional))
                        .append("U · ").append(orderLev).append("×")
                        .append(clamped ? "，已按最高倍数下调" : "").append("）")
                        .append(orderId.equals("0") ? "" : " · 订单 " + orderId).append("；");
                    FollowLedger.Entry entry = entry(context, symbol, "SELL", qtyText, price, notional,
                        orderLev, env, "success", "", title, note);
                    entry.orderId = orderId;
                    entry.exchangeStatus = status;
                    entry.executedQty = executed;
                    entry.avgPrice = avg;
                    ledger.add(entry);
                } catch (Exception failure) {
                    String message = failure.getMessage() == null
                        ? failure.getClass().getSimpleName() : failure.getMessage();
                    out.append(head).append("下单失败：").append(message).append("；");
                    ledger.add(entry(context, symbol, "SELL", qtyText, price, notional, orderLev, env,
                        "failed", "order", title, note + "\n" + message));
                }
            } catch (Exception failure) {
                String message = failure.getMessage() == null
                    ? failure.getClass().getSimpleName() : failure.getMessage();
                out.append(head).append("异常：").append(message).append("；");
            }
        }
        if (!ledger.isEmpty()) FollowLedger.append(context.getFilesDir(), ledger);
        String text = out.length() == 0 ? "没有可用币种" : out.toString();
        prefs.edit().putString(P_STATE, text).apply();
        return text;
    }

    /**
     * 把本轮公告写进「公告记录」，界面里能翻。只留最近 60 条，最旧的自然淘汰。
     * 已存在的公告只更新时间，不重复堆。
     */
    static void rememberNews(Context context, List<Article> all) {
        if (all == null || all.isEmpty()) return;
        JSONArray old = readNews(context);
        Map<Long, JSONObject> byId = new LinkedHashMap<>();
        for (int i = 0; i < old.length(); i++) {
            JSONObject row = old.optJSONObject(i);
            if (row == null) continue;
            byId.put(row.optLong("id", 0L), row);
        }
        for (Article article : all) {
            JSONObject row = byId.get(article.id);
            boolean fresh = row == null;
            if (fresh) row = new JSONObject();
            try {
                row.put("id", article.id);
                row.put("title", article.title);
                row.put("at", article.releaseDate > 0 ? article.releaseDate : System.currentTimeMillis());
                row.put("code", article.code);
                if (fresh) {
                    row.put("caught", System.currentTimeMillis());
                    row.put("coins", new JSONArray(coinsOf(article.title)).toString());
                    row.put("signal", isFullDelisting(article.title));
                    row.put("handled", false);
                    row.put("kind", kindOf(article.title));
                }
            } catch (Exception ignored) {
            }
            byId.put(article.id, row);
        }
        List<JSONObject> rows = new ArrayList<>(byId.values());
        Collections.sort(rows, new Comparator<JSONObject>() {
            @Override public int compare(JSONObject a, JSONObject b) {
                return Long.compare(b.optLong("at", 0L), a.optLong("at", 0L));
            }
        });
        JSONArray save = new JSONArray();
        for (int i = 0; i < rows.size() && i < 60; i++) save.put(rows.get(i));
        prefs(context).edit().putString(P_NEWS, save.toString()).apply();
    }

    /** 公告记录：最新的在前。 */
    static JSONArray readNews(Context context) {
        try {
            return new JSONArray(prefs(context).getString(P_NEWS, "[]"));
        } catch (Exception broken) {
            return new JSONArray();
        }
    }

    /** 给已下单的公告标记一句“已处理”的结果，界面里显示得清楚。 */
    private static void appendRecord(Context context, List<Article> fresh, String result) {
        JSONArray rows = readNews(context);
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            for (Article article : fresh) {
                if (article.id != row.optLong("id", -1L)) continue;
                try {
                    row.put("handled", true);
                    row.put("result", result);
                    row.put("handledAt", System.currentTimeMillis());
                } catch (Exception ignored) {
                }
            }
        }
        prefs(context).edit().putString(P_NEWS, rows.toString()).apply();
    }

    private static FollowLedger.Entry entry(Context context, String symbol, String side, String qty,
            double price, double notional, int leverage, int env, String status, String error,
            String title, String note) {
        FollowLedger.Entry entry = new FollowLedger.Entry();
        entry.at = System.currentTimeMillis();
        entry.identity = "delist:" + symbol;
        entry.label = "下架博弈";
        entry.source = "delist";
        entry.mode = "live";
        entry.symbol = symbol;
        entry.side = side;
        entry.positionSide = "SHORT";
        entry.qty = qty;
        entry.price = price;
        entry.notional = notional;
        entry.action = side + " SHORT";
        entry.status = status;
        entry.error = error == null ? "" : error;
        entry.note = (title == null ? "" : title) + "\n" + leverage + "× · " + (note == null ? "" : note);
        entry.env = ApiEnvironment.key(env);
        return entry;
    }

    // ---- 网络/精度小工具（避免动 AutoFollow 里已有的私有实现） ----

    static double price(FuturesApi api, String symbol) {
        try {
            JSONObject payload = api.tickerPriceForOrder(symbol);
            double price = payload.optDouble("price", 0);
            if (price > 0) return price;
        } catch (Exception ignored) {
        }
        try {
            // 模拟交易可能没有该交易对：这里只用来算数量，拿不到就放弃这一币种。
            JSONObject payload = api.tickerPrice(symbol, BinanceFrontRoute.CHANNEL_QUOTES);
            return payload.optDouble("price", 0);
        } catch (Exception ignored) {
            return 0;
        }
    }

    static JSONObject exchangeSpecs(Context context, FuturesApi api) {
        JSONObject table = new JSONObject();
        try {
            JSONObject payload = api.exchangeInfo();
            JSONArray all = payload.optJSONArray("symbols");
            for (int i = 0; all != null && i < all.length(); i++) {
                JSONObject row = all.optJSONObject(i);
                if (row == null) continue;
                String symbol = row.optString("symbol", "");
                if (symbol.isEmpty()) continue;
                double step = 0.001;
                double minNotional = 5.0;
                JSONArray filters = row.optJSONArray("filters");
                for (int f = 0; filters != null && f < filters.length(); f++) {
                    JSONObject filter = filters.optJSONObject(f);
                    if (filter == null) continue;
                    String type = filter.optString("filterType", "");
                    if ("LOT_SIZE".equals(type)) step = filter.optDouble("stepSize", step);
                    if ("MIN_NOTIONAL".equals(type)) minNotional = filter.optDouble("notional", 5.0);
                }
                table.put(symbol, new JSONObject().put("step", step).put("min", minNotional));
            }
        } catch (Exception ignored) {
        }
        JSONObject out = new JSONObject();
        try {
            out.put("symbols", table);
        } catch (Exception ignored) {
        }
        return out;
    }

    static double stepFor(JSONObject specs, String symbol) {
        JSONObject table = specs == null ? null : specs.optJSONObject("symbols");
        JSONObject row = table == null ? null : table.optJSONObject(symbol);
        double step = row == null ? 0.001 : row.optDouble("step", 0.001);
        return step > 0 ? step : 0.001;
    }

    static double minNotional(JSONObject specs, String symbol) {
        JSONObject table = specs == null ? null : specs.optJSONObject("symbols");
        JSONObject row = table == null ? null : table.optJSONObject(symbol);
        return row == null ? 5.0 : row.optDouble("min", 5.0);
    }

    static double floorStep(double value, double step) {
        if (step <= 0) return value;
        java.math.BigDecimal stepValue = java.math.BigDecimal.valueOf(step);
        return java.math.BigDecimal.valueOf(value)
            .divide(stepValue, 0, java.math.RoundingMode.FLOOR)
            .multiply(stepValue).doubleValue();
    }

    static String format(double value, double step) {
        int decimals = Math.max(0, java.math.BigDecimal.valueOf(step).stripTrailingZeros().scale());
        return java.math.BigDecimal.valueOf(value).setScale(decimals, java.math.RoundingMode.DOWN)
            .stripTrailingZeros().toPlainString();
    }

    static Map<String, JSONArray> loadBrackets(FuturesApi api) {
        Map<String, JSONArray> out = new HashMap<>();
        try {
            JSONArray rows = api.leverageBrackets();
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.optJSONObject(i);
                if (row == null) continue;
                String symbol = row.optString("symbol", "");
                JSONArray brackets = row.optJSONArray("brackets");
                if (!symbol.isEmpty() && brackets != null) out.put(symbol, brackets);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    static int maxLeverageFor(Map<String, JSONArray> table, String symbol, double notional) {
        JSONArray brackets = table == null ? null : table.get(symbol);
        if (brackets == null || brackets.length() == 0) return 0;
        int best = 0;
        double bestCap = Double.MAX_VALUE;
        int minLev = 0;
        for (int i = 0; i < brackets.length(); i++) {
            JSONObject row = brackets.optJSONObject(i);
            if (row == null) continue;
            int lev = row.optInt("initialLeverage", 0);
            if (lev <= 0) continue;
            if (minLev == 0 || lev < minLev) minLev = lev;
            double cap = row.optDouble("notionalCap", Double.MAX_VALUE);
            if (notional <= 0 || notional <= cap) {
                if (best == 0 || cap < bestCap) {
                    best = lev;
                    bestCap = cap;
                }
            }
        }
        return best > 0 ? best : minLev;
    }

    static double availableUsdt(FuturesApi api) {
        try {
            JSONObject account = api.account();
            double available = account.optDouble("availableBalance", Double.NaN);
            if (!Double.isNaN(available)) return available;
            JSONArray assets = account.optJSONArray("assets");
            for (int i = 0; assets != null && i < assets.length(); i++) {
                JSONObject one = assets.optJSONObject(i);
                if (one != null && "USDT".equals(one.optString("asset", ""))) {
                    return one.optDouble("availableBalance", -1);
                }
            }
        } catch (Exception ignored) {
        }
        return -1;
    }

    static String money(double value) {
        return String.format(Locale.US, "%.2f", value);
    }

    static String nowText() {
        SimpleDateFormat format = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
        return format.format(new java.util.Date(System.currentTimeMillis()));
    }

    // ---- 常驻轮询 ----

    private static volatile Thread loopThread;
    private static volatile boolean stopping;

    static void startLoop(final Context context) {
        synchronized (DelistWatch.class) {
            if (loopThread != null && loopThread.isAlive()) return;
            stopping = false;
        }
        final Context app = context.getApplicationContext();
        Thread thread = new Thread(new Runnable() {
            @Override public void run() {
                long backoff = 0L;
                long lastIdleAt = 0L;
                while (!stopping) {
                    boolean want = usable(app);
                    try {
                        if (want) {
                            String text = scan(app);
                            if (text != null && !text.isEmpty()) {
                                prefs(app).edit().putString(P_STATE, text).commit();
                            }
                        } else if (lastIdleAt == 0L || System.currentTimeMillis() - lastIdleAt >= 600_000L) {
                            // 开关没开也每 10 分钟刷新一次公告记录，面板里随时能看到最新的「下架讯息」。
                            lastIdleAt = System.currentTimeMillis();
                            List<Article> all = fetch(app, 10000);
                            if (!all.isEmpty()) {
                                rememberNews(app, all);
                                // 没开开关时也顺手把合约公告的正文币种补进「公告记录」。
                                enrichStoredNews(app);
                                prefs(app).edit().putString(P_LAST, nowText())
                                    .putString(P_STATE, (enabled(app) ? "已开启，等新一轮检查" : "未开启（仅展示）")
                                        + " · 最新：" + all.get(0).title).commit();
                            }
                        }
                        backoff = 0L;
                    } catch (Exception failure) {
                        String message = failure.getMessage() == null
                            ? failure.getClass().getSimpleName() : failure.getMessage();
                        prefs(app).edit().putString(P_LAST, nowText())
                            .putString(P_STATE, "公告读取失败，稍后重试：" + message).apply();
                        backoff = backoff <= 0L ? ACTIVE_INTERVAL_MS : Math.min(120_000L, backoff * 2);
                    }
                    try {
                        Thread.sleep(want ? Math.max(ACTIVE_INTERVAL_MS, backoff) : 600_000L);
                    } catch (InterruptedException stop) {
                        break;
                    }
                }
            }
        }, "delist-watch");
        thread.setDaemon(true);
        synchronized (DelistWatch.class) { loopThread = thread; }
        thread.start();
    }

    static void stopLoop() {
        stopping = true;
        Thread thread;
        synchronized (DelistWatch.class) { thread = loopThread; loopThread = null; }
        if (thread != null) thread.interrupt();
    }

    /** 开关打开时立刻扫一次（不等轮询间隔），返回本轮结果；失败抛异常给界面显示。 */
    static String scanNow(final Context context) throws IOException {
        List<Article> all = fetch(context, 12000);
        prefs(context).edit().putString(P_LAST, nowText()).apply();
        rememberNews(context, all);
        enrichStoredNews(context);
        // 手动检查也读一遍正文：页面里看到的币种就是真正会下单的币种。
        int budget = 5;
        for (Article article : all) {
            if (budget <= 0) break;
            if (!isSignalTitle(article.title) || !coinsOf(article.title).isEmpty()) continue;
            if (article.code == null || article.code.isEmpty()) continue;
            budget--;
            String plain = fetchDetail(context, article.code);
            if (!plain.isEmpty()) {
                List<String> coins = DelistParse.coinsFromText(plain);
                updateNewsRow(context, article, coins, !coins.isEmpty());
            }
        }
        prefs(context).edit().putBoolean(P_BASELINE, true).apply();
        JSONArray ids = new JSONArray();
        for (Article article : all) ids.put(article.id);
        prefs(context).edit().putString(P_SEEN, ids.toString()).apply();
        Article newest = all.isEmpty() ? null : all.get(0);
        String text = newest == null ? "公告列表为空" : "已记录 " + all.size() + " 条公告 · 最新：" + newest.title;
        prefs(context).edit().putString(P_STATE, text).apply();
        return text;
    }

    /** 手机上的「测试专属通知」按钮：用同一渠道发一条，用户回到桌面就能听到独有提示音。 */
    static void testNotify(Context context) {
        notify(context, "测试 · 下架公告专属通知",
            "这是下架公告博弈的专属提示音：\n约 3 秒快速「滴滴滴滴」警报声。\n与开仓、平仓铃声都不同。");
    }

    // ---- 通知 ----

    private static void notify(Context context, String title, String body) {
        try {
            NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager == null) return;
            Intent open = new Intent(context, MainActivity.class)
                .setAction(ACTION_OPEN_DELIST)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            int pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT | 0x04000000;
            Notification.Builder builder = new Notification.Builder(context);
            if (Build.VERSION.SDK_INT >= 26) {
                try {
                    Notification.Builder.class.getMethod("setChannelId", String.class)
                        .invoke(builder, CopyWatchService.DELIST_CHANNEL);
                } catch (Exception ignored) {
                }
            }
            builder.setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setContentIntent(PendingIntent.getActivity(context, 7211, open, pendingFlags))
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_HIGH);
            if (Build.VERSION.SDK_INT >= 21) {
                try {
                    Notification.Builder.class.getMethod("setCategory", String.class)
                        .invoke(builder, "trade");
                } catch (Exception ignored) {
                }
            }
            manager.notify(7211, builder.build());
        } catch (Throwable ignored) {
        }
    }
}