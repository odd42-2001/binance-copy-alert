package com.April.binancecopyalert;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 实时价格：一次请求拿回所有关注品种的标记价与 24 小时涨跌。
 * 只依赖公开的 /fapi/v1/ticker/24hr，走已有的 CloudFront 前置通道，不需要 API Key。
 */
final class PriceTicker {

    static final String PREF_CACHE = "prices_cache";
    static final String PREF_CACHE_AT = "prices_cache_at";
    /** 实时价刷新间隔：每秒一次。 */
    static final long MIN_INTERVAL_MS = 1_000L;
    /** 24 小时涨跌幅（/ticker/24hr 响应大、权重高）单独低频刷新，不拖慢 1 秒节拍。 */
    static final long CHANGE_INTERVAL_MS = 60_000L;
    /** 一次实时刷新最多拉几个品种的 /ticker/price（每个品种一个轻量请求，复用同一条连接）。 */
    static final int MAX_LIVE_SYMBOLS = 16;
    /** 持仓中的品种每秒都拉；其余（最近几笔 + 历史）每股间隔几秒轮着补。 */
    static final int LIVE_SYMBOLS = 6;
    /** 单拍上限：每拍 8 条并行 lane，每 lane 最多打 2 个品种（MAX_SYMBOL_SCOPES），实测每拍 ~0.3s 拿全。 */
    static final int MAX_BEAT = 16;
    /** 并行 lane 数：与 BinanceFrontRoute.QUOTE_LANES 一致（quote0..quote7 各一条独立 keep-alive 连接）。 */
    static final int LANES = BinanceFrontRoute.QUOTE_LANES;
    /** 单个品种每拍最多请求次数：lane 超时/失败换下一条空闲 lane 再试一次，避免一个慢品种拖到下一拍。 */
    static final int TICK_ATTEMPTS = 2;
    /** 同一批品种 24 小时行情（体积大）的最短重试间隔：失败后 10 秒内不再打。 */
    static final long CHANGE_RETRY_MS = 10_000L;

    static final class Quote {
        String symbol = "";
        /** 最新成交价：/fapi/v1/ticker/24hr 的 lastPrice（不是标记价 markPrice，也不是指数价）。 */
        double mark;
        double change;    // 24 小时涨跌幅，百分比
        long at;
        boolean ok;
    }

    private PriceTicker() {}

    /**
     * 需要实时价的品种：
     *  1) 池子 = 所有跟单员「当前持仓」的品种（永远最先、每秒必刷）；
     *     再按「最近平仓时间倒序」补上其余品种（8 小时前的旧品种不进池），覆盖屏幕上刚平仓的卡。
     *  2) 池内所有品种按「最久没刷新」排序轮换（LRU）：每拍取 budget 个，
     *     屏幕可见的品种（focus）强制排最前，保证「能看到的价格都在动」。
     *
     * @param lastAt 各品种「最近一次拿到价的时刻」，用于 LRU；可空
     * @param focus  必须本拍刷新的品种（当前屏幕可见的卡）
     * @param budget 本拍最多刷几个（延迟高时收小）
     */
    static List<String> wanted(Context context, Map<String, Long> lastAt, List<String> focus, int budget) {
        SharedPreferences prefs = context.getSharedPreferences(CopyWatchService.PREFS, Context.MODE_PRIVATE);
        java.io.File dir = new java.io.File(context.getFilesDir(), "positions");
        final long now = System.currentTimeMillis();
        java.util.LinkedHashSet<String> live = new java.util.LinkedHashSet<>();
        java.util.LinkedHashMap<String, Long> closed = new java.util.LinkedHashMap<>();
        for (TargetItem item : Targets.load(prefs)) {
            List<RoundBook.Round> rounds = PositionHistory.parse(PositionHistory.load(dir, item.identity()));
            for (RoundBook.Round round : rounds) {
                String symbol = round.symbol;
                if (symbol == null || symbol.isEmpty()) continue;
                if (round.status == RoundBook.Round.OPEN || round.status == RoundBook.Round.PARTIAL) {
                    live.add(symbol);
                } else {
                    Long prev = closed.get(symbol);
                    long at = Math.max(round.closeTime, round.openTime);
                    if (prev == null || at > prev) closed.put(symbol, at);
                }
            }
        }
        // 候选池：全部持仓 + 最近平仓品种（最多 60 个；8 小时前的旧品种不进池）。
        List<String> pool = new ArrayList<>();
        java.util.Set<String> inPool = new java.util.LinkedHashSet<>();
        for (String s : live) { pool.add(s); inPool.add(s); }
        List<java.util.Map.Entry<String, Long>> closedList = new ArrayList<>(closed.entrySet());
        java.util.Collections.sort(closedList, new java.util.Comparator<java.util.Map.Entry<String, Long>>() {
            @Override public int compare(java.util.Map.Entry<String, Long> a, java.util.Map.Entry<String, Long> b) {
                return Long.compare(b.getValue(), a.getValue());
            }
        });
        int closedAdded = 0;
        for (java.util.Map.Entry<String, Long> e : closedList) {
            if (closedAdded >= 60) break;
            if (now - e.getValue() > 8L * 3600_000L) break;
            if (inPool.contains(e.getKey())) continue;
            pool.add(e.getKey());
            inPool.add(e.getKey());
            closedAdded++;
        }
        // 屏幕上看得见的一定要刷：focus 全部收入（最多 MAX_BEAT 个），不受 budget 收缩影响。
        int cap = Math.min(MAX_BEAT, Math.max(1, budget));
        List<String> out = new ArrayList<>();
        if (focus != null) {
            for (String s : focus) {
                if (out.size() >= cap) break;
                if (s == null || out.contains(s)) continue;
                out.add(s);
            }
        }
        int left = cap - out.size();
        for (String s : live) {
            if (left <= 0) break;
            if (!out.contains(s)) { out.add(s); left--; }
        }
        if (left > 0) {
            List<String> rest = new ArrayList<>();
            for (String s : pool) if (!out.contains(s)) rest.add(s);
            java.util.Collections.sort(rest, new java.util.Comparator<String>() {
                @Override public int compare(String a, String b) {
                    long ta = lastAt == null ? 0L : (lastAt.containsKey(a) ? lastAt.get(a) : 0L);
                    long tb = lastAt == null ? 0L : (lastAt.containsKey(b) ? lastAt.get(b) : 0L);
                    return Long.compare(ta, tb);
                }
            });
            for (int i = 0; i < rest.size() && left > 0; i++) { out.add(rest.get(i)); left--; }
        }
        return out;
    }

    /** 兼容旧调用：持仓 + 轮换。 */
    static List<String> wanted(Context context) { return wanted(context, null, null, LIVE_SYMBOLS); }

    /** 单拍数量预算（按单品种平均往返）：正常 6 个；连接慢时收小，避免越积越慢。 */
    static int liveBudget(long perQuoteMs) {
        if (perQuoteMs < 0) return LIVE_SYMBOLS;
        if (perQuoteMs <= 400) return LIVE_SYMBOLS;
        if (perQuoteMs <= 800) return 4;
        if (perQuoteMs <= 1500) return 3;
        return 2;
    }

    /** 已经拉过 24h 行情、但还没拿到实时价的品种（勾选品种）：每秒跟着主列表一起拉轻量价。 */
    static List<String> checked(List<String> symbols) {
        List<String> out = new ArrayList<>();
        if (symbols == null) return out;
        for (int i = MAX_LIVE_SYMBOLS; i < symbols.size(); i++) out.add(symbols.get(i));
        return out;
    }

    /** 同步拉一次报价；失败抛 IOException，调用方保留旧缓存。 */
    static List<Quote> fetch(Context context, List<String> symbols) throws IOException {
        List<Quote> quotes = new ArrayList<>();
        if (symbols == null || symbols.isEmpty()) return quotes;
        SharedPreferences prefs = context.getSharedPreferences(CopyWatchService.PREFS, Context.MODE_PRIVATE);
        String host = CopyWatchService.savedFrontHost(prefs);
        if (host == null || host.trim().isEmpty()) throw new IOException("前置主机未配置");

        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < symbols.size(); i++) {
            if (i > 0) json.append(',');
            json.append('"').append(symbols.get(i)).append('"');
        }
        json.append(']');

        FuturesApi api = new FuturesApi(context, true);
        JSONObject payload;
        try {
            payload = api.ticker24(json.toString());
        } catch (IOException failure) {
            throw failure;
        }
        JSONArray rows = payload.optJSONArray("data");
        if (rows == null) rows = new JSONArray().put(payload);
        long now = System.currentTimeMillis();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            Quote quote = new Quote();
            quote.symbol = row.optString("symbol", "");
            quote.mark = num(row, "lastPrice");
            quote.change = num(row, "priceChangePercent");
            quote.at = now;
            quote.ok = !quote.symbol.isEmpty() && quote.mark > 0;
            if (quote.ok) quotes.add(quote);
        }
        if (quotes.isEmpty()) throw new IOException("价格接口没有返回可用数据");
        return quotes;
    }

    /**
     * 轻量实时价：逐个品种请求 GET /fapi/v1/ticker/price?symbol=X（响应约 60 字节，实测单次约 115ms）。
     * 不用 symbols=[...] 批量：那个接口会把交易所全部交易对都返回来（约 50KB），耗时 0.4~1.2 秒。
     * 常驻 6 条 lane 线程（不每拍新建），每 lane 一条独立 keep-alive TLS 连接、严格串行，
     * 品种按 i % 6 分配；等 2.5 秒，拿到多少返回多少。
     */
    /**
     * 实测（CloudFront 前置 dobbmei4jnjlh）：单连接串行打单品种接口，每个 ~120ms；
     * 并发开多条 TLS 连接反而每个都慢到 0.5~3 秒（握手被串行化）。
     * 所以只用 **一条** keep-alive 连接、一个专用线程顺序拉；每个品种拿到后立刻放进结果表，
     * 调用方轮询（30ms）就能按到达顺序即时更新界面，总耗时 ≈ 品种数 × 120ms。
     */
    /**
     * N 条并行的 keep-alive lane（各一条独立连接、各一个线程）：品种按 i % N 分配，并行拉。
     * 实测（2026-12-15 深夜）CloudFront 前置对并发 1~8 条连接单品种往返都在 115~230ms（p50≈120ms），
     * 8 条 lane 同拍 8 个品种 0.25s 内全部回来；而 2 条 lane 每边 4 个串行要 0.45~1.0s，
     * 偶尔撞上 500ms 的慢请求整拍就超时，才会出现「有的卡停在 3~11s 前」。所以开满 8 条。
     */
    private static final java.util.concurrent.ExecutorService[] QUOTE_LANES = new java.util.concurrent.ExecutorService[LANES];
    static {
        for (int i = 0; i < LANES; i++) QUOTE_LANES[i] = lane(i);
    }
    private static java.util.concurrent.ExecutorService lane(final int index) {
        return java.util.concurrent.Executors.newSingleThreadExecutor(new java.util.concurrent.ThreadFactory() {
            @Override public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "price-quote" + index);
                t.setDaemon(true);
                return t;
            }
        });
    }
    /** 当前拍号：用来让还在跑上一拍的 lane 线程尽快退出（每拍开始时 +1）。 */
    private static final java.util.concurrent.atomic.AtomicLong ROUND =
        new java.util.concurrent.atomic.AtomicLong(0);
    /** 连续失败次数 / 暂时跳过截止时间：坏品种（停牌、已下线）不拖累整拍。 */
    private static final java.util.concurrent.ConcurrentHashMap<String, Integer> DEAD_STREAK =
        new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ConcurrentHashMap<String, Long> DEAD_UNTIL =
        new java.util.concurrent.ConcurrentHashMap<>();

    /** 每个品种一拿到就回调（后台线程），界面按到达顺序即时更新，不必等整批。 */
    interface QuoteSink { void onQuote(Quote quote); }

    static List<Quote> fetchPrices(Context context, final List<String> symbols) throws IOException {
        return fetchPrices(context, symbols, null);
    }

    static List<Quote> fetchPrices(Context context, final List<String> symbols, final QuoteSink sink) throws IOException {
        final List<Quote> quotes = java.util.Collections.synchronizedList(new ArrayList<Quote>());
        if (symbols == null || symbols.isEmpty()) return quotes;
        SharedPreferences prefs = context.getSharedPreferences(CopyWatchService.PREFS, Context.MODE_PRIVATE);
        String host = CopyWatchService.savedFrontHost(prefs);
        if (host == null || host.trim().isEmpty()) throw new IOException("前置主机未配置");
        final FuturesApi api = new FuturesApi(context, true);
        final long round = ROUND.incrementAndGet();
        final long dbgBeat = round;
        final List<String> batch = new ArrayList<>(symbols);
        // 8 条 lane 并行：同一拍里每个品种最多被尝试 TICK_ATTEMPTS 次（第一次失败/超时后换下一条空闲 lane 再试）。
        // 截止 = 0.6s + 每个「多出来的品种」0.25s：8 个品种 0.85s，16 个 1.0s，仍小于 1 秒节拍。
        final long beatDeadline = System.nanoTime()
            + 600_000_000L + 250_000_000L * Math.max(0, batch.size() - LANES);
        final java.util.concurrent.atomic.AtomicIntegerArray attempts = new java.util.concurrent.atomic.AtomicIntegerArray(batch.size());
        final java.util.concurrent.atomic.AtomicInteger cursor = new java.util.concurrent.atomic.AtomicInteger(0);
        final java.util.Set<String> got = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());
        final Runnable runner = new Runnable() {
            @Override public void run() {
                while (true) {
                    if (ROUND.get() != round) return; // 有了更新的一拍，旧拍剩余品种不再打，防止积压
                    int bi = cursor.getAndIncrement();
                    if (bi >= batch.size()) return;
                    if (System.nanoTime() >= beatDeadline) return; // 到截止时刻：剩下的留给下一拍（它们已排最前）
                    String symbol = batch.get(bi);
                    synchronized (got) { if (got.contains(symbol)) continue; }
                    Long deadUntilDead = DEAD_UNTIL.get(symbol);
                    if (deadUntilDead != null && deadUntilDead > System.currentTimeMillis()) continue;
                    try {
                        List<Quote> one = new ArrayList<>();
                        long reqStart = System.nanoTime();
                        // 每条 lane 各用一条独立连接（quote0..quote7），互不排队。
                        int laneIndex = bi % LANES;
                        collectPrices(api.tickerPrice(symbol, "quote" + laneIndex), one, System.currentTimeMillis());
                        long rtt = (System.nanoTime() - reqStart) / 1_000_000L;
                        if (one.isEmpty()) throw new IOException("空响应");
                        // 慢请求：回来时这一拍早已过去（> 截止后 400ms）→ 这条价格已不新鲜，丢弃，
                        // 让下一拍重新拿（下一拍它排最前），不要把旧价写进界面。
                        if (System.nanoTime() > beatDeadline + 400_000_000L) {
                            android.util.Log.i("CopyPrice", "stale " + symbol + " " + rtt + "ms");
                            continue;
                        }
                        DEAD_UNTIL.remove(symbol);
                        DEAD_STREAK.remove(symbol);
                        got.add(symbol);
                        quotes.addAll(one);
                        if (sink != null) for (Quote q : one) sink.onQuote(q);
                    } catch (Exception failure) {
                        long ms = System.currentTimeMillis();
                        int streak = DEAD_STREAK.containsKey(symbol) ? DEAD_STREAK.get(symbol) + 1 : 1;
                        DEAD_STREAK.put(symbol, streak);
                        // 只跳过「连续失败 3 次、且最后一次是 HTTP 4xx（不存在/已下线）」的品种；
                        // 超时类失败（网络抖动）绝不跳过，否则一抖 15 秒，屏幕上那张卡就 15 秒不动。
                        boolean is4xx = failure.getMessage() != null && failure.getMessage().contains("HTTP 4");
                        if (streak >= 3 && is4xx) DEAD_UNTIL.put(symbol, ms + 15_000L);
                        else if (streak >= 3 && !is4xx) DEAD_STREAK.put(symbol, 2); // 超时不计入死品种
                        android.util.Log.w("CopyPrice", "one failed " + symbol + " (" + failure + ") streak=" + streak
                            + " skip=" + (DEAD_UNTIL.containsKey(symbol) && DEAD_UNTIL.get(symbol) > ms));
                        // 失败/超时（非 4xx）且还有重试次数：当场再打一次（换一个 lane 序号），
                        // 读超时 1.5s 足够等一次抖动过去；拿到的价仍须在截止后 400ms 内才收。
                        if (!is4xx && attempts.get(bi) + 1 < TICK_ATTEMPTS) {
                            int attempt = attempts.incrementAndGet(bi);
                            try {
                                List<Quote> one = new ArrayList<>();
                                long retryStart = System.nanoTime();
                                collectPrices(api.tickerPrice(symbol, "quote" + ((bi + attempt) % LANES)), one, System.currentTimeMillis());
                                long retryRtt = (System.nanoTime() - retryStart) / 1_000_000L;
                                if (!one.isEmpty() && System.nanoTime() <= beatDeadline + 400_000_000L) {
                                    DEAD_UNTIL.remove(symbol);
                                    DEAD_STREAK.remove(symbol);
                                    got.add(symbol);
                                    quotes.addAll(one);
                                    if (sink != null) for (Quote q : one) sink.onQuote(q);
                                } else {
                                    android.util.Log.i("CopyPrice", "retry late " + symbol + " " + retryRtt + "ms");
                                }
                            } catch (Exception retryFailure) {
                                android.util.Log.w("CopyPrice", "one retry failed " + symbol + " (" + retryFailure + ")");
                            }
                        }
                    }
                }
            }
        };
        for (int laneIndex = 0; laneIndex < LANES; laneIndex++) {
            QUOTE_LANES[laneIndex].execute(runner);
        }
        // 等待：每拍至少等到 deadline 或全部到齐。等待条件里不再要求 ROUND == round ——
        // 引擎到点就会起下一拍（ROUND 立刻 +1），以前这里因此提前退出，而旧线程又因 ROUND 变了直接 return，
        // 整批品种被白白丢掉；下一拍再撞上同样情况就出现「隔 2 秒才动一次」。
        while (System.nanoTime() < beatDeadline && quotes.size() < batch.size()) {
            try { Thread.sleep(10L); } catch (InterruptedException stop) { Thread.currentThread().interrupt(); break; }
        }
        if (quotes.isEmpty()) {
            // 再宽限 500ms 等第一条（冷连接握手可能要 0.3~0.5 秒）
            long grace = System.nanoTime() + 500_000_000L;
            while (System.nanoTime() < grace && quotes.isEmpty()) {
                try { Thread.sleep(10L); } catch (InterruptedException stop) { break; }
            }
        }
        // 补齐：截止时仍没拿到的品种，立刻用第三条短连接（docs 通道，独立于 quote0..7）单品种再拉一次，
        // 别让那些卡再等一整拍。一次最多补 4 个，按顺序串行，每个读超时 1.5s。
        java.util.List<String> missing = new ArrayList<>();
        if (quotes.size() < batch.size()) {
            synchronized (got) {
                for (String sym : batch) if (!got.contains(sym) && !missing.contains(sym)) missing.add(sym);
            }
        }
        if (!missing.isEmpty()) {
            long bfStart = System.nanoTime();
            FuturesApi spare = new FuturesApi(context, true);
            int filled = 0;
            for (int i = 0; i < missing.size() && i < 4; i++) {
                String sym = missing.get(i);
                synchronized (got) { if (got.contains(sym)) continue; }
                try {
                    List<Quote> one = new ArrayList<>();
                    collectPrices(spare.tickerPrice(sym, BinanceFrontRoute.CHANNEL_DOCS), one, System.currentTimeMillis());
                    if (one.isEmpty()) continue;
                    got.add(sym);
                    synchronized (quotes) { quotes.addAll(one); }
                    if (sink != null) for (Quote q : one) sink.onQuote(q);
                    filled++;
                } catch (Exception ignored) {
                    // 补齐失败就按现有 quotes 返回
                }
            }
            android.util.Log.i("CopyPrice", "backfill " + filled + "/" + missing.size() + " "
                + ((System.nanoTime() - bfStart) / 1_000_000L) + "ms");
        }
        if (quotes.isEmpty()) throw new IOException("价格接口没有返回可用数据");
        return new ArrayList<>(quotes);
    }

    /** 兜底：一个 symbols=[...] 批量请求（CloudFront 偶尔把单品种连接重置时用），响应约 50KB。 */
    static List<Quote> fetchBatch(Context context, List<String> symbols) throws IOException {
        List<Quote> quotes = new ArrayList<>();
        if (symbols == null || symbols.isEmpty()) return quotes;
        SharedPreferences prefs = context.getSharedPreferences(CopyWatchService.PREFS, Context.MODE_PRIVATE);
        String host = CopyWatchService.savedFrontHost(prefs);
        if (host == null || host.trim().isEmpty()) throw new IOException("前置主机未配置");
        collectPrices(new FuturesApi(context, true).tickerPrices(toJson(symbols)), quotes, System.currentTimeMillis());
        if (quotes.isEmpty()) throw new IOException("价格接口没有返回可用数据");
        // 批量接口经前置会返回全交易所 826 个品种：只保留要的那几个（几十 KB 的响应不该把无关品种塞进界面状态）。
        java.util.Set<String> wanted = new java.util.HashSet<>(symbols);
        List<Quote> filtered = new ArrayList<>();
        for (Quote q : quotes) if (wanted.contains(q.symbol)) filtered.add(q);
        if (filtered.isEmpty()) throw new IOException("价格接口没有返回可用数据");
        return filtered;
    }

    private static void collectPrices(JSONObject payload, List<Quote> quotes, long now) {
        if (payload == null) return;
        JSONArray rows = payload.optJSONArray("data");
        if (rows == null) {
            JSONObject one = payload.optJSONObject("data");
            if (one != null) rows = new JSONArray().put(one);
        }
        if (rows == null) rows = new JSONArray().put(payload);
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            String symbol = row.optString("symbol", "");
            double price = 0;
            try { price = Double.parseDouble(row.optString("price", "").trim()); }
            catch (NumberFormatException ignored) { }
            if (symbol.isEmpty() || !(price > 0)) continue;
            Quote quote = new Quote();
            quote.symbol = symbol;
            quote.mark = price;
            quote.change = Double.NaN;
            quote.at = now;
            quote.ok = true;
            quotes.add(quote);
        }
    }

    /** 字符串化的数字也解析（币安新版接口把 price 放在字符串里）。 */
    static double num(JSONObject row, String key) {
        if (row == null) return 0;
        Object raw = row.opt(key);
        if (raw instanceof Number) return ((Number) raw).doubleValue();
        if (raw == null) return 0;
        try { return Double.parseDouble(String.valueOf(raw).trim()); }
        catch (NumberFormatException ignored) { return 0; }
    }

    static String toJson(List<String> symbols) {
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < symbols.size(); i++) {
            if (i > 0) json.append(',');
            json.append('"').append(symbols.get(i)).append('"');
        }
        return json.append(']').toString();
    }

    static void save(Context context, List<Quote> quotes) {
        JSONArray rows = new JSONArray();
        for (Quote quote : quotes) {
            try {
                rows.put(new JSONObject().put("symbol", quote.symbol).put("mark", quote.mark)
                    .put("change", quote.change));
            } catch (Exception ignored) {
            }
        }
        context.getSharedPreferences(CopyWatchService.PREFS, Context.MODE_PRIVATE).edit()
            .putString(PREF_CACHE, rows.toString())
            .putLong(PREF_CACHE_AT, System.currentTimeMillis())
            .apply();
    }

    /** 上次保存的报价：symbol -> Quote，界面先用它铺满，再等新数据。 */
    static java.util.Map<String, Quote> cached(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(CopyWatchService.PREFS, Context.MODE_PRIVATE);
        java.util.Map<String, Quote> map = new java.util.HashMap<>();
        try {
            JSONArray rows = new JSONArray(prefs.getString(PREF_CACHE, "[]"));
            long at = prefs.getLong(PREF_CACHE_AT, 0L);
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.optJSONObject(i);
                if (row == null) continue;
                Quote quote = new Quote();
                quote.symbol = row.optString("symbol", "");
                quote.mark = row.optDouble("mark", 0);
                quote.change = row.optDouble("change", 0);
                quote.at = at;
                quote.ok = quote.mark > 0;
                if (quote.ok) map.put(quote.symbol, quote);
            }
        } catch (Exception ignored) {
        }
        return map;
    }

    /** 价格文本：大数 2 位、1 以上 3 位、以下 5 位。 */
    static String priceText(double value) {
        return TradeHistorySupport.Trade.priceText(value);
    }

    /** 涨跌幅文本：+1.23% / -0.45%。 */
    static String changeText(double percent) {
        return (percent > 0 ? "+" : percent < 0 ? "-" : "") + String.format(java.util.Locale.US, "%.2f", Math.abs(percent)) + "%";
    }
}
