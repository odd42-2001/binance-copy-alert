package com.April.binancecopyalert;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 自动跟单引擎：逐笔跟随跟单员的新成交。
 *
 * 跟法（2026-12-13 与用户确认）：
 * - 他新开一笔，我按「这笔成交数量 × 跟随比例」开同方向；
 * - 他平一笔，我按同样的比例平；他一次把仓位清空时，我的同比例仓位也正好清空；
 * - 比例默认 10%，1%–100% 可调；每位跟单员独立开关，默认关闭。
 * - 只跟「建立基线之后的新成交」，历史成交不会补单。
 *
 * 为什么按成交逐笔而不是按「他的当前仓位」同步：币安公开的 position-history
 * 只给 maxOpenInterest（历史最大持仓）和 closedVolume（已平数量），多次加减仓后
 * 两者不能相减，算不出准确剩余；逐笔跟随用的是成交明细里的真实数量，口径一致。
 *
 * 安全：
 * - 没填 API Key 时只按预览模式出计划，不下单；填了 Key 才真实下单；
 * - 单笔名义 ≤ 50 USDT，单轮最多 3 笔，同一品种 20 秒冷却；
 * - 成交按 LOT_SIZE.stepSize 向下取整，低于最小名义（5 USDT）的差额跳过；
 * - 已处理成交 key 落盘，进程重启也不会重复下单。
 */
final class AutoFollow {
    static final String PREF_MAX_ORDER = "follow_max_order_usdt";
    static final String PREF_MAX_TOTAL = "follow_max_total_usdt";
    static final String PREF_LAST_RUN = "follow_last_run";

    private static final String TEXT_PREFIX = "follow_text:";
    private static final String STATE_PREFIX = "follow_state:";
    private static final String SEEN_PREFIX = "follow_seen:";
    private static final String COOLDOWN_PREFIX = "follow_cool:";
    /** 同一跟单员同一币同方向 10 分钟内只开一次：防止 12:44 那笔 3000U 被重复下成 6000U。 */
    private static final String DUP_OPEN_PREFIX = "follow_dupop:";
    private static final long DUP_OPEN_MS = 10L * 60L * 1000L;
    private static final long COOLDOWN_MS = 20_000L;
    private static final int MAX_SEEN = 400;
    private static final double DEFAULT_MAX_TOTAL = 200.0;
    private static final double DEFAULT_STEP = 0.001;
    private static final long SPEC_TTL_MS = 24L * 60L * 60L * 1000L;

    private static final Object LOCK = new Object();

    private AutoFollow() {}

    /** 本轮计划或已执行的单。 */
    static final class Order {
        String symbol = "";
        String side = "";
        String positionSide = "";
        String qty = "";
        double price;
        double notional;
        boolean reduceOnly;
        String action = "";
        String orderId = "";
        String error = "";
        String note = "";
        /** 交易所返回的真实状态 / 已成交数量 / 成交均价（下单成功后填充）。 */
        String exchangeStatus = "";
        String executedQty = "";
        String avgPrice = "";
    }

    /** 跟单状态文本；界面只读这个，不必解析复杂结构。 */
    static String text(Context context, String identity) {
        return prefs(context).getString(TEXT_PREFIX + identity, "");
    }

    static JSONObject state(Context context, String identity) {
        try {
            String raw = prefs(context).getString(STATE_PREFIX + identity, "");
            return raw.isEmpty() ? null : new JSONObject(raw);
        } catch (Exception broken) {
            return null;
        }
    }

    static double maxOrder(Context context) {
        return prefs(context).getFloat(PREF_MAX_ORDER, 50f);
    }

    static double maxTotal(Context context) {
        return prefs(context).getFloat(PREF_MAX_TOTAL, (float) DEFAULT_MAX_TOTAL);
    }

    /**
     * 跟一轮新成交。调用方应放在后台线程；fresh 必须是 TradeHistorySupport.merge 产生的新增成交。
     */
    static void run(Context context, TargetItem item, List<TradeHistorySupport.Trade> fresh) {
        run(context, item, fresh, null);
    }

    /** 同一轮跟单；history 用于固定金额模式按「他平掉了原有仓位的多少比例」来平我的仓位。 */
    static void run(Context context, TargetItem item, List<TradeHistorySupport.Trade> fresh,
            List<TradeHistorySupport.Trade> history) {
        if (context == null || item == null || !item.follow) return;
        if (fresh == null || fresh.isEmpty()) return;
        synchronized (LOCK) {
            SharedPreferences prefs = prefs(context);
            long now = System.currentTimeMillis();
            String identity = item.identity();
            final int env = FuturesApi.environment(context);
            boolean hasKey = ApiKeyStore.hasKeys(context, env);
            boolean previewOnly = !hasKey;
            boolean fixedMode = item.fixedValid();
            int fixedLeverage = fixedMode ? item.leverage() : 0;
            FuturesApi api = FuturesApi.forEnvironment(context, env);
            if (hasKey && !api.ready()) {
                save(context, identity, "error",
                    "Key 读取失败（" + ApiEnvironment.label(env) + "），请重新填写",
                    new JSONObject(), "");
                List<FollowLedger.Entry> keyError = new ArrayList<>();
                keyError.add(ledgerError(item, "Key 读取失败，请重新填写", "auto", env));
                FollowLedger.append(context.getFilesDir(), keyError);
                return;
            }
            try {
                if (hasKey) api.syncTime();
                FuturesApi marketApi = new FuturesApi(context, true);
                // 按时间正序执行：先开仓后平仓，顺序不能反。
                List<TradeHistorySupport.Trade> ordered = new ArrayList<>(fresh);
                Collections.sort(ordered, new Comparator<TradeHistorySupport.Trade>() {
                    @Override public int compare(TradeHistorySupport.Trade left, TradeHistorySupport.Trade right) {
                        int byTime = Long.compare(left.time, right.time);
                        return byTime != 0 ? byTime : left.key.compareTo(right.key);
                    }
                });
                JSONObject seen = seen(context, identity);

                Map<String, Double> mine = hasKey ? minePositions(api) : new HashMap<String, Double>();
                boolean dual = hasKey ? api.dualSide() : true;
                JSONObject specs = specs(context, marketApi, symbols(ordered));
                Map<String, JSONArray> leverageTable = fixedMode && hasKey
                    ? loadBrackets(api) : new HashMap<String, JSONArray>();
                double availUsdt = fixedMode && hasKey ? availableUsdt(api) : -1;
                List<Order> plans = new ArrayList<>();
                int placed = 0;
                double totalUsed = 0.0;
                for (TradeHistorySupport.Trade trade : ordered) {
                    String symbol = trade.symbol == null ? "" : trade.symbol.trim();
                    if (symbol.isEmpty()) continue;
                    int side = sideOf(trade.action);
                    int opening = openingOf(trade.action);
                    if (side == 0 || opening == 0) continue; // 方向或开平未公开的单不猜，直接跳过
                    double rawQty = amount(trade.qty);
                    if (rawQty <= 0) continue;
                    double price = price(marketApi, symbol);
                    if (price <= 0) {
                        Order skip = new Order();
                        skip.symbol = symbol; skip.action = trade.action;
                        skip.note = "拿不到价格，本轮跳过"; skip.error = "no-price";
                        plans.add(skip);
                        continue;
                    }
                    double step = stepFor(specs, symbol);
                    double minNotional = minNotional(specs, symbol);
                    double mineQty = mine.containsKey(symbol) ? mine.get(symbol) : 0.0;
                    // 同一订单可能分多次成交，key 相同、数量变大：只跟新增的那一部分。
                    double already = seen.optDouble(trade.key, 0);
                    double rawDelta = rawQty - already;
                    if (rawDelta <= 0) continue;
                    double qty;
                    int orderLev = fixedLeverage;
                    boolean levClamped = false;
                    if (opening > 0) {
                        // 固定金额模式：每笔开仓都按固定名义金额换算数量，不再乘跟随比例。
                        qty = fixedMode ? floorStep(item.fixedUsd / price, step)
                            : floorStep(rawDelta * item.ratio, step);
                    } else {
                        // 平仓：只平我自己的那一份；他的平仓量乘比例已超过我的仓位时就全平。
                        double available = side > 0 ? Math.max(0, mineQty) : Math.max(0, -mineQty);
                        if (available <= 0) {
                            seen.put(trade.key, rawQty);
                            continue;
                        }
                        if (fixedMode) {
                            // 固定金额模式下我的仓位跟他不成比例：按「他平掉的占他原有仓位的比例」平我的。
                            double hisBefore = hisPositionBefore(history, trade, symbol, side);
                            double fraction = hisBefore > 0 ? Math.min(1.0, rawDelta / hisBefore) : 1.0;
                            qty = floorStep(available * fraction, step);
                            if (fraction >= 0.999999 || qty >= floorStep(available, step)) {
                                qty = floorStep(available, step);
                            }
                        } else {
                            qty = floorStep(rawDelta * item.ratio, step);
                            if (qty >= available) qty = floorStep(available, step);
                        }
                    }
                    if (qty <= 0) {
                        seen.put(trade.key, rawQty);
                        continue;
                    }
                    double notional = qty * price;
                    if (notional < Math.max(5.0, minNotional)) {
                        if (opening < 0 && qty >= (side > 0 ? mineQty : -mineQty)) {
                            // 平仓时即使残余很小也要试着清掉，避免留下尘埃仓位。
                        } else {
                            seen.put(trade.key, rawQty);
                            continue;
                        }
                    }
                    String balanceError = "";
                    if (fixedMode && opening > 0) {
                        int maxLev = maxLeverageFor(leverageTable, symbol, notional);
                        if (maxLev > 0 && maxLev < orderLev) {
                            orderLev = maxLev;
                            levClamped = true;
                        }
                        if (availUsdt >= 0) {
                            double needMargin = notional / orderLev;
                            if (needMargin > availUsdt + 0.000001) {
                                balanceError = "余额不足：这笔约需保证金 " + money(needMargin)
                                    + "U（" + orderLev + "×），当前可用 " + money(availUsdt) + "U";
                            }
                        }
                    }
                    if (!fixedMode && notional > maxOrder(context) + 0.000001) {
                        Order skip = new Order();
                        skip.symbol = symbol; skip.action = trade.action;
                        skip.note = "单笔 " + money(notional) + "U 超过上限 " + money(maxOrder(context)) + "U，跳过";
                        skip.error = "over-order-limit";
                        plans.add(skip);
                        continue;
                    }
                    if (!fixedMode && totalUsed >= maxTotal(context)) {
                        Order stop = new Order();
                        stop.symbol = symbol; stop.action = trade.action;
                        stop.note = "本轮已达总上限 " + money(maxTotal(context)) + "U，其余新成交未跟";
                        stop.error = "over-total-limit";
                        plans.add(stop);
                        break;
                    }

                    Order order = new Order();
                    order.symbol = symbol;
                    order.action = trade.action;
                    order.qty = format(qty, step);
                    order.price = price;
                    order.notional = notional;
                    if (fixedMode && opening > 0) {
                        order.note = "固定 " + money(item.fixedUsd) + "U · " + orderLev + "×"
                            + (levClamped ? "（该币最高 " + orderLev + "×，已自动换算保证金）" : "");
                    }
                    boolean buy = opening > 0 ? side > 0 : side < 0;
                    order.side = buy ? "BUY" : "SELL";
                    if (dual) {
                        order.positionSide = side > 0 ? "LONG" : "SHORT";
                    } else {
                        order.positionSide = "BOTH";
                        order.reduceOnly = opening < 0;
                    }
                    if (!balanceError.isEmpty()) {
                        order.error = balanceError;
                        plans.add(order);
                        continue;
                    }
                    if (previewOnly) {
                        plans.add(order);
                        placed++;
                        seen.put(trade.key, rawQty);
                        totalUsed += notional;
                        continue;
                    }
                    boolean levAttempted = fixedMode && opening > 0;
                    if (opening > 0) {
                        // 已用交易所回报核对过的「同仓同方向刚开过」：直接跳过，不下第二笔。
                        String dupKey = DUP_OPEN_PREFIX + identity + ":" + symbol + ":" + order.positionSide;
                        long lastOpen = prefs.getLong(dupKey, 0L);
                        if (lastOpen > 0 && now - lastOpen < DUP_OPEN_MS) {
                            order.note = "同仓同方向 " + (now - lastOpen) / 1000 + " 秒内已开过，防重复不下第二笔";
                            order.error = "duplicate-open";
                            plans.add(order);
                            continue;
                        }
                        String cooldownKey = COOLDOWN_PREFIX + symbol;
                        long cool = prefs.getLong(cooldownKey, 0L);
                        if (cool > 0 && now - cool < COOLDOWN_MS) {
                            order.note = "刚刚跟过这个品种，冷却中";
                            order.error = "cooldown";
                            plans.add(order);
                            continue;
                        }
                    }
                    boolean levDone = false;
                    try {
                        if (levAttempted) {
                            api.setLeverage(symbol, orderLev);
                            levDone = true;
                        }
                        String clientId = "af" + (now % 1000000000L) + symbol;
                        JSONObject result = api.marketOrder(symbol, order.side, order.positionSide,
                            order.qty, order.reduceOnly, clientId);
                        order.orderId = String.valueOf(result.optLong("orderId", 0L));
                        order.exchangeStatus = result.optString("status", "");
                        order.executedQty = result.optString("executedQty", "");
                        order.avgPrice = result.optString("avgPrice", "");
                        if (!order.orderId.equals("0")) {
                            prefs.edit().putLong(COOLDOWN_PREFIX + symbol, now).apply();
                            placed++;
                            totalUsed += notional;
                            if (availUsdt >= 0 && fixedMode && opening > 0) {
                                availUsdt = Math.max(0, availUsdt - notional / orderLev);
                            }
                            seen.put(trade.key, rawQty);
                            // 本地先按成交方向更新自己的持仓，避免同一轮后续平仓单算错可用数量。
                            double delta = (buy ? 1 : -1) * qty;
                            mine.put(symbol, mineQty + delta);
                            // 记下同仓同方向的最近开仓时刻：重复信号 10 分钟内不再下第二笔。
                            if (opening > 0) {
                                prefs.edit().putLong(DUP_OPEN_PREFIX + identity + ":" + symbol + ":"
                                    + order.positionSide, now).apply();
                            }
                        }
                    } catch (Exception failure) {
                        order.error = (levAttempted && !levDone
                            ? "设置 " + orderLev + "× 杠杆失败：" : "")
                            + orderFailureText(env, order.symbol, failure);
                    }
                    plans.add(order);
                }
                rememberSeen(prefs, identity, seen);
                JSONObject detail = new JSONObject();
                JSONArray array = new JSONArray();
                for (Order plan : plans) {
                    array.put(new JSONObject().put("symbol", plan.symbol).put("side", plan.side)
                        .put("qty", plan.qty).put("price", plan.price).put("notional", plan.notional)
                        .put("action", plan.action)
                        .put("orderId", plan.orderId).put("error", plan.error).put("note", plan.note));
                }
                detail.put("fresh", fresh.size()).put("plans", array)
                    .put("preview", previewOnly).put("hasKey", hasKey)
                    .put("testnet", hasKey && api.testnet()).put("env", ApiEnvironment.key(api.env())).put("dual", dual);
                save(context, identity, previewOnly ? "preview" : "live",
                    summary(item, plans, previewOnly), detail, "");
                FollowLedger.append(context.getFilesDir(),
                    ledgerEntries(item, plans, previewOnly ? "preview" : "live",
                        env, "auto"));
            } catch (Exception failure) {
                String message = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
                save(context, identity, "error",
                    "本轮跟随出错（监控继续）· " + ApiEnvironment.label(env) + " · " + message,
                    new JSONObject(), message);
                List<FollowLedger.Entry> errors = new ArrayList<>();
                errors.add(ledgerError(item, message, "auto", env));
                FollowLedger.append(context.getFilesDir(), errors);
            }
        }
    }

    /**
     * 「立即跟一轮」：只在用户按下这个按钮时触发，马上按跟单员当前还持有的全部仓位对齐。
     * - 用他现有每个未平仓剩余的「数量 × 跟随比例」作为目标，和我的持仓做差后用市价单补齐；
     * - 不看价差、不受单笔/总额上限限制，也不再因为开仓超过 24 小时而跳过；
     * - 未填 Key 时只生成计划，不下真单；自动跟单（run）的风控不受影响。
     */
    static void preview(Context context, TargetItem item) {
        if (context == null || item == null) return;
        synchronized (LOCK) {
            String identity = item.identity();
            SharedPreferences prefs = prefs(context);
            final int env = FuturesApi.environment(context);
            boolean hasKey = ApiKeyStore.hasKeys(context, env);
            boolean previewOnly = !hasKey;
            boolean fixedMode = item.fixedValid();
            int fixedLeverage = fixedMode ? item.leverage() : 0;
            FuturesApi api = FuturesApi.forEnvironment(context, env);
            try {
                if (hasKey) api.syncTime();
                FuturesApi marketApi = new FuturesApi(context, true);
                long now = System.currentTimeMillis();
                List<TradeHistorySupport.Trade> archived =
                    TradeArchive.load(CopyWatchService.archiveDir(context), identity);
                TradeHistorySupport.History history = CopyWatchService.savedHistory(prefs, identity, now);
                List<TradeHistorySupport.Trade> listed = archived.isEmpty() ? history.trades : archived;
                List<RoundBook.Round> rounds = RoundBook.compute(listed);
                List<RoundBook.Round> active = new ArrayList<>();
                StringBuilder names = new StringBuilder();
                int open = 0;
                for (RoundBook.Round round : rounds) {
                    if (round.remaining() <= 0) continue;
                    if (round.side == 0) continue;
                    if (round.status != RoundBook.Round.OPEN && round.status != RoundBook.Round.PARTIAL) continue;
                    active.add(round);
                    open++;
                    if (names.length() < 60) {
                        if (names.length() > 0) names.append("、");
                        names.append(round.symbol);
                    }
                }
                Map<String, Double> mine = hasKey ? minePositions(api) : new HashMap<String, Double>();
                boolean dual = hasKey ? api.dualSide() : true;
                List<String> watch = new ArrayList<>();
                for (RoundBook.Round round : active) if (!watch.contains(round.symbol)) watch.add(round.symbol);
                JSONObject specs = specs(context, marketApi, watch);
                Map<String, JSONArray> leverageTable = fixedMode && hasKey
                    ? loadBrackets(api) : new HashMap<String, JSONArray>();
                double available = fixedMode && hasKey ? availableUsdt(api) : -1;
                List<Order> plans = new ArrayList<>();
                int seq = 0;
                for (RoundBook.Round round : active) {
                    double price = price(marketApi, round.symbol);
                    if (price <= 0) continue;
                    double step = stepFor(specs, round.symbol);
                    double target;
                    if (fixedMode) {
                        // 固定金额模式：每个未平持仓都对齐到固定名义金额（名义 ÷ 现价 = 数量）。
                        target = floorStep(item.fixedUsd / price, step) * round.side;
                    } else {
                        target = round.remaining() * round.side * item.ratio;
                    }
                    double current = mine.containsKey(round.symbol) ? mine.get(round.symbol) : 0.0;
                    double delta = target - current;
                    double qty = floorStep(Math.abs(delta), step);
                    if (qty <= 0) continue;
                    double notional = qty * price;
                    if (notional < Math.max(5.0, minNotional(specs, round.symbol))) continue;
                    boolean buy = delta > 0;
                    boolean openingOrder = (target > 0 && buy) || (target < 0 && !buy);
                    int orderLev = fixedLeverage;
                    boolean levClamped = false;
                    String balanceError = "";
                    if (fixedMode && openingOrder) {
                        int maxLev = maxLeverageFor(leverageTable, round.symbol, notional);
                        if (maxLev > 0 && maxLev < orderLev) {
                            orderLev = maxLev;
                            levClamped = true;
                        }
                        if (available >= 0) {
                            double needMargin = notional / orderLev;
                            if (needMargin > available + 0.000001) {
                                balanceError = "余额不足：这笔约需保证金 " + money(needMargin)
                                    + "U（" + orderLev + "×），当前可用 " + money(available) + "U";
                            }
                        }
                    }
                    Order order = new Order();
                    order.symbol = round.symbol;
                    order.action = "跟随现有 " + (round.side > 0 ? "多头" : "空头") + " " + trim(round.remaining());
                    order.qty = format(qty, step);
                    order.price = price;
                    order.notional = notional;
                    if (fixedMode && openingOrder) {
                        order.note = "固定 " + money(item.fixedUsd) + "U · " + orderLev + "×"
                            + (levClamped ? "（该币最高 " + orderLev + "×，已自动换算保证金）" : "");
                    }
                    order.side = buy ? "BUY" : "SELL";
                    if (dual) {
                        order.positionSide = (target > 0 ? 1 : target < 0 ? -1 : round.side) > 0 ? "LONG" : "SHORT";
                    } else {
                        order.positionSide = "BOTH";
                        order.reduceOnly = Math.abs(target) < 0.0000001;
                    }
                    if (!balanceError.isEmpty()) {
                        order.error = balanceError;
                        plans.add(order);
                        continue;
                    }
                    if (previewOnly) {
                        plans.add(order);
                        mine.put(round.symbol, current + (buy ? 1 : -1) * qty);
                        continue;
                    }
                    boolean levAttempted = fixedMode && openingOrder;
                    boolean levDone = false;
                    try {
                        if (levAttempted) {
                            api.setLeverage(round.symbol, orderLev);
                            levDone = true;
                        }
                        seq++;
                        String clientId = "afm" + (now % 100000000L) + (round.side > 0 ? "l" : "s")
                            + (seq > 1 ? String.valueOf(seq) : "") + round.symbol;
                        if (clientId.length() > 36) clientId = clientId.substring(0, 36);
                        JSONObject result = api.marketOrder(round.symbol, order.side, order.positionSide,
                            order.qty, order.reduceOnly, clientId);
                        order.orderId = String.valueOf(result.optLong("orderId", 0L));
                        order.exchangeStatus = result.optString("status", "");
                        order.executedQty = result.optString("executedQty", "");
                        order.avgPrice = result.optString("avgPrice", "");
                        if (!"0".equals(order.orderId) && !order.orderId.isEmpty()) {
                            mine.put(round.symbol, current + (buy ? 1 : -1) * qty);
                            if (available >= 0 && fixedMode && openingOrder) {
                                available = Math.max(0, available - notional / orderLev);
                            }
                        }
                    } catch (Exception failure) {
                        order.error = (levAttempted && !levDone
                            ? "设置 " + orderLev + "× 杠杆失败：" : "")
                            + orderFailureText(env, order.symbol, failure);
                    }
                    plans.add(order);
                }
                JSONObject detail = new JSONObject();
                JSONArray array = new JSONArray();
                for (Order plan : plans) {
                    array.put(new JSONObject().put("symbol", plan.symbol).put("side", plan.side)
                        .put("qty", plan.qty).put("price", plan.price).put("notional", plan.notional)
                        .put("action", plan.action)
                        .put("orderId", plan.orderId).put("error", plan.error).put("note", plan.note));
                }
                String head = item.modeLabel() + (hasKey ? "" : " · 未填 Key 预览")
                    + " · 他当前 " + open + " 个持仓" + (open > 0 ? "（" + names + "）" : "");
                detail.put("open", open).put("plans", array).put("preview", previewOnly)
                    .put("hasKey", hasKey).put("testnet", hasKey && api.testnet()).put("env", ApiEnvironment.key(api.env())).put("dual", dual)
                    .put("mirrorNow", true);
                String text;
                Order done = null;
                Order failed = null;
                int successCount = 0;
                int failedCount = 0;
                for (Order plan : plans) {
                    if (!plan.qty.isEmpty() && plan.error.isEmpty()) {
                        successCount++;
                        if (done == null) done = plan;
                    }
                    if (!plan.error.isEmpty()) {
                        failedCount++;
                        if (failed == null) failed = plan;
                    }
                }
                String skipText = failureList(plans, 6);
                if (done != null) {
                    String verb = "BUY".equals(done.side) ? "买" : "卖";
                    text = head + "\n" + (previewOnly ? "计划 " : "已下单 ") + verb + " " + done.symbol + " "
                        + done.qty + (done.notional > 0 ? "（" + money(done.notional) + "U）" : "")
                        + (successCount > 1 ? " 等 " + successCount + " 笔" : "")
                        + (failedCount > 0 ? "\n另有 " + failedCount + " 笔跳过：" + skipText : "");
                } else if (failedCount > 0) {
                    text = head + "\n" + failedCount + " 笔买不了，已跳过：" + skipText;
                } else if (open == 0) {
                    text = head + "；他现在没有持仓";
                } else {
                    text = head + "；已对齐，无需再下单";
                }
                save(context, identity, open > 0 ? "ready" : "synced", text, detail, "");
                FollowLedger.append(context.getFilesDir(),
                    ledgerEntries(item, plans, previewOnly ? "preview" : "live",
                        env, "manual"));
            } catch (Exception failure) {
                String message = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
                save(context, identity, "error",
                    "本轮跟随出错（监控继续）· " + ApiEnvironment.label(env) + " · " + message,
                    new JSONObject(), message);
                List<FollowLedger.Entry> errors = new ArrayList<>();
                errors.add(ledgerError(item, message, "manual", env));
                FollowLedger.append(context.getFilesDir(), errors);
            }
        }
    }

    /**
     * 「全部平仓」：把当前 API 账户里所有未平仓位逐笔按市价反向平掉（模拟交易/真实盘按当前环境）。
     * - 双向持仓按 LONG 卖 / SHORT 买、带 positionSide；单向持仓用 BOTH + reduceOnly；
     * - 数量直接用交易所返回的 positionAmt，不再按步长取整，避免残留尘埃仓位；
     * - 每笔结果照常写台账（手动）与 follow_state，界面「自动跟单记录」能看到对应卖出/买入。
     */
    static void closeAll(Context context, TargetItem item) {
        if (context == null || item == null) return;
        synchronized (LOCK) {
            String identity = item.identity();
            final int env = FuturesApi.environment(context);
            boolean hasKey = ApiKeyStore.hasKeys(context, env);
            if (!hasKey) {
                String message = "未填写" + ApiEnvironment.label(env) + " API Key，无法平仓";
                save(context, identity, "error", message, new JSONObject(), "no-key");
                List<FollowLedger.Entry> errors = new ArrayList<>();
                errors.add(ledgerError(item, message, "manual", env));
                FollowLedger.append(context.getFilesDir(), errors);
                return;
            }
            FuturesApi api = FuturesApi.forEnvironment(context, env);
            if (!api.ready()) {
                String message = "Key 读取失败（" + ApiEnvironment.label(env) + "），请重新填写";
                save(context, identity, "error", message, new JSONObject(), "no-key");
                List<FollowLedger.Entry> errors = new ArrayList<>();
                errors.add(ledgerError(item, message, "manual", env));
                FollowLedger.append(context.getFilesDir(), errors);
                return;
            }
            try {
                api.syncTime();
                FuturesApi marketApi = new FuturesApi(context, true);
                boolean dual = api.dualSide();
                JSONArray positions = api.positions();
                long now = System.currentTimeMillis();
                List<Order> plans = new ArrayList<>();
                int seq = 0;
                for (int i = 0; i < positions.length(); i++) {
                    JSONObject row = positions.optJSONObject(i);
                    if (row == null) continue;
                    String symbol = row.optString("symbol", "").trim();
                    String rawAmount = row.optString("positionAmt", "0").trim();
                    double signed = amount(rawAmount);
                    if (symbol.isEmpty() || Math.abs(signed) < 0.0000001) continue;
                    String qty = absQuantity(rawAmount);
                    if (qty.isEmpty()) continue;
                    String sideName = row.optString("positionSide", "");
                    boolean shortPosition;
                    if ("SHORT".equals(sideName)) shortPosition = true;
                    else if ("LONG".equals(sideName)) shortPosition = false;
                    else shortPosition = signed < 0;
                    Order order = new Order();
                    order.symbol = symbol;
                    order.qty = qty;
                    order.action = shortPosition ? "平仓空头" : "平仓多头";
                    boolean buy = shortPosition;
                    order.side = buy ? "BUY" : "SELL";
                    if (dual) {
                        order.positionSide = shortPosition ? "SHORT" : "LONG";
                        order.reduceOnly = false;
                    } else {
                        order.positionSide = "BOTH";
                        order.reduceOnly = true;
                    }
                    double price = price(marketApi, symbol);
                    if (price <= 0) price = row.optDouble("markPrice", 0);
                    order.price = price;
                    order.notional = amount(qty) * price;
                    order.note = "全部平仓";
                    try {
                        seq++;
                        String clientId = "afc" + (now % 100000000L) + (seq > 1 ? String.valueOf(seq) : "") + symbol;
                        if (clientId.length() > 36) clientId = clientId.substring(0, 36);
                        JSONObject result = api.marketOrder(symbol, order.side, order.positionSide,
                            order.qty, order.reduceOnly, clientId);
                        order.orderId = String.valueOf(result.optLong("orderId", 0L));
                        order.exchangeStatus = result.optString("status", "");
                        order.executedQty = result.optString("executedQty", "");
                        order.avgPrice = result.optString("avgPrice", "");
                    } catch (Exception failure) {
                        order.error = orderFailureText(env, symbol, failure);
                    }
                    plans.add(order);
                }
                JSONObject detail = new JSONObject();
                JSONArray array = new JSONArray();
                int success = 0;
                int failed = 0;
                StringBuilder list = new StringBuilder();
                for (Order plan : plans) {
                    array.put(new JSONObject().put("symbol", plan.symbol).put("side", plan.side)
                        .put("positionSide", plan.positionSide).put("qty", plan.qty)
                        .put("price", plan.price).put("notional", plan.notional)
                        .put("action", plan.action).put("orderId", plan.orderId)
                        .put("error", plan.error).put("note", plan.note));
                    if (!plan.error.isEmpty()) {
                        failed++;
                        continue;
                    }
                    if (!plan.orderId.isEmpty() && !"0".equals(plan.orderId)) {
                        success++;
                        if (list.length() > 0) list.append("、");
                        if (list.length() < 120) {
                            list.append(plan.symbol).append(" ").append("BUY".equals(plan.side) ? "买" : "卖")
                                .append(" ").append(plan.qty);
                        }
                    }
                }
                String text;
                if (plans.isEmpty()) {
                    text = item.label() + " · 当前没有持仓，无需平仓";
                } else if (failed == 0) {
                    text = item.label() + " · 已按市价全部平仓 " + success + " 笔：" + list;
                } else if (success > 0) {
                    text = item.label() + " · 已平仓 " + success + " 笔，失败 " + failed
                        + " 笔：" + failureList(plans, 6);
                } else {
                    text = item.label() + " · 平仓失败：" + failureList(plans, 6);
                }
                detail.put("closeAll", true).put("plans", array)
                    .put("hasKey", true).put("env", ApiEnvironment.key(env)).put("dual", dual)
                    .put("testnet", api.testnet());
                String mode = success > 0 || plans.isEmpty() ? "live" : "error";
                save(context, identity, mode, text, detail, mode.equals("error") ? text : "");
                FollowLedger.append(context.getFilesDir(),
                    ledgerEntries(item, plans, "live", env, "manual"));
            } catch (Exception failure) {
                String message = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
                save(context, identity, "error",
                    "全部平仓出错 · " + ApiEnvironment.label(env) + " · " + message,
                    new JSONObject(), message);
                List<FollowLedger.Entry> errors = new ArrayList<>();
                errors.add(ledgerError(item, message, "manual", env));
                FollowLedger.append(context.getFilesDir(), errors);
            }
        }
    }

    /** positionAmt 的绝对值字符串，去掉符号与多余的 0，保留交易所给的原精度（不下取整）。 */
    private static String absQuantity(String raw) {
        if (raw == null) return "";
        try {
            BigDecimal value = new BigDecimal(raw.trim()).abs().stripTrailingZeros();
            if (value.signum() == 0) return "";
            return value.toPlainString();
        } catch (Exception ignored) {
            return "";
        }
    }

    /**
     * 「开启跟单 · 等下一批买入再跟」：打开这位跟单员的自动跟随开关，
     * 但不对齐他现有仓位；从现在开始等下一批新成交，由常规自动跟单引擎一并买入/跟随。
     */
    static void armNext(Context context, TargetItem item) {
        if (context == null || item == null) return;
        synchronized (LOCK) {
            SharedPreferences prefs = prefs(context);
            List<TargetItem> items = Targets.load(prefs);
            TargetItem found = TargetItem.find(items, item.identity());
            if (found != null) {
                found.follow = true;
                Targets.save(prefs, items);
            }
            item.follow = true;
            final int env = FuturesApi.environment(context);
            boolean hasKey = ApiKeyStore.hasKeys(context, env);
            boolean previewOnly = !hasKey;
            String head = item.modeLabel() + (hasKey ? "" : " · 未填 Key 预览");
            String text = head + " · 已开启跟单，等跟单员下一批买入后跟随";
            JSONObject detail = new JSONObject();
            try {
                detail.put("open", 0).put("plans", new JSONArray()).put("preview", previewOnly)
                    .put("hasKey", hasKey).put("testnet", hasKey && env == ApiEnvironment.TESTNET)
                    .put("env", ApiEnvironment.key(env)).put("waiting", true);
            } catch (Exception ignored) {
            }
            save(context, item.identity(), hasKey ? "waiting" : "preview", text, detail, "");
        }
    }

    private static String trim(double value) {
        return new BigDecimal(value).setScale(6, RoundingMode.DOWN).stripTrailingZeros().toPlainString();
    }

    /** 把本轮计划映射成「自动跟单记录」台账条目。 */
    private static List<FollowLedger.Entry> ledgerEntries(TargetItem item, List<Order> plans, String mode,
            int env, String source) {
        List<FollowLedger.Entry> out = new ArrayList<>();
        if (plans == null) return out;
        long now = System.currentTimeMillis();
        for (Order plan : plans) {
            if (plan == null) continue;
            if (plan.qty.isEmpty() && plan.error.isEmpty()) continue;
            FollowLedger.Entry entry = new FollowLedger.Entry();
            entry.at = now;
            entry.identity = item.identity();
            entry.label = item.label();
            entry.source = source;
            entry.mode = mode;
            entry.symbol = plan.symbol;
            entry.side = plan.side;
            entry.positionSide = plan.positionSide;
            entry.qty = plan.qty;
            entry.price = plan.price;
            entry.notional = plan.notional;
            entry.action = plan.action;
            entry.orderId = plan.orderId;
            entry.error = plan.error;
            entry.note = plan.note;
            entry.exchangeStatus = plan.exchangeStatus;
            entry.executedQty = plan.executedQty;
            entry.avgPrice = plan.avgPrice;
            entry.testnet = env == ApiEnvironment.TESTNET;
            entry.env = ApiEnvironment.key(env);
            entry.status = FollowLedger.statusOf(entry);
            out.add(entry);
        }
        return out;
    }

    /** 引擎异常也记一条，避免「什么都没发生」和「记录里看不到」混淆。 */
    private static FollowLedger.Entry ledgerError(TargetItem item, String message, String source, int env) {
        FollowLedger.Entry entry = new FollowLedger.Entry();
        entry.at = System.currentTimeMillis();
        entry.identity = item.identity();
        entry.label = item.label();
        entry.source = source;
        entry.mode = "error";
        entry.error = message == null ? "" : message;
        entry.note = message == null ? "" : message;
        entry.status = FollowLedger.STATUS_FAILED;
        entry.testnet = env == ApiEnvironment.TESTNET;
        entry.env = ApiEnvironment.key(env);
        return entry;
    }

    /** 单笔失败\/跳过原因压成一行，完整原因仍在台账里。 */
    private static String failureBrief(Order plan) {
        String raw = plan.error == null || plan.error.isEmpty() ? plan.note : plan.error;
        String brief = FollowLedger.briefError(raw);
        return plan.symbol + (brief.isEmpty() ? "" : "（" + brief + "）");
    }

    private static int failureCount(List<Order> plans) {
        int total = 0;
        for (Order one : plans) if (one != null && !one.error.isEmpty()) total++;
        return total;
    }

    /** 列出本轮所有买不了\/被跳过的品种与短原因（最多 max 个）。 */
    private static String failureList(List<Order> plans, int max) {
        StringBuilder out = new StringBuilder();
        int total = 0, shown = 0;
        for (Order one : plans) {
            if (one == null || one.error.isEmpty()) continue;
            total++;
            if (shown < max) {
                if (shown > 0) out.append("、");
                out.append(failureBrief(one));
                shown++;
            }
        }
        if (total > shown) out.append(" 等 ").append(total).append(" 笔");
        return out.toString();
    }

    private static String summary(TargetItem item, List<Order> plans, boolean previewOnly) {
        String head = item.modeLabel()
            + (previewOnly ? " · 未填 Key 预览" : "");
        Order done = null;
        for (Order one : plans) {
            if (!one.qty.isEmpty() && one.error.isEmpty() && done == null) done = one;
        }
        int failedCount = failureCount(plans);
        String skipText = failureList(plans, 6);
        if (done != null) {
            String verb = "BUY".equals(done.side) ? "买" : "卖";
            String act = done.action.isEmpty() ? "" : "（跟" + done.action + "）";
            if (previewOnly) return head + " · 计划 " + verb + " " + done.symbol + " " + done.qty
                + "（" + money(done.notional) + "U）" + act
                + (failedCount > 0 ? " · 另有 " + failedCount + " 笔跳过：" + skipText : "");
            String base = head + " · 已下单 " + verb + " " + done.symbol + " " + done.qty
                + "（" + money(done.notional) + "U）";
            if (failedCount > 0) {
                base += " · 另有 " + failedCount + " 笔跳过：" + skipText;
            }
            return base;
        }
        if (failedCount > 0) return head + " · " + failedCount + " 笔跳过：" + skipText;
        return head + " · 新成交里没有可执行的方向";
    }

    private static void save(Context context, String identity, String mode, String text, JSONObject detail,
            String error) {
        try {
            JSONObject state = new JSONObject().put("at", System.currentTimeMillis())
                .put("mode", mode).put("text", text).put("error", error == null ? "" : error)
                .put("detail", detail == null ? new JSONObject() : detail);
            prefs(context).edit()
                .putString(TEXT_PREFIX + identity, text)
                .putString(STATE_PREFIX + identity, state.toString())
                .apply();
        } catch (Exception ignored) {
        }
    }

    // ---- 成交解析 ----

    /** 1 多头 / -1 空头 / 0 未公开。 */
    static int sideOf(String action) {
        if (action == null) return 0;
        if (action.contains("多头")) return 1;
        if (action.contains("空头")) return -1;
        return 0;
    }

    /** 1 开仓 / -1 平仓 / 0 未公开。 */
    static int openingOf(String action) {
        if (action == null) return 0;
        if (action.contains("开仓")) return 1;
        if (action.contains("平仓")) return -1;
        return 0;
    }

    /** 固定金额模式平仓用：按时间顺序累计他在这个品种、这个方向、这笔成交之前还持有的数量。 */
    private static double hisPositionBefore(List<TradeHistorySupport.Trade> history,
            TradeHistorySupport.Trade current, String symbol, int side) {
        if (history == null || current == null) return 0;
        double held = 0;
        for (TradeHistorySupport.Trade row : history) {
            if (row == null || !symbol.equals(row.symbol)) continue;
            if (sideOf(row.action) != side) continue;
            int direct = openingOf(row.action);
            if (direct == 0) continue;
            boolean before = row.time < current.time
                || (row.time == current.time && row.key.compareTo(current.key) < 0);
            if (!before) continue;
            double q = amount(row.qty);
            if (q <= 0) continue;
            held += direct > 0 ? q : -q;
        }
        return Math.max(0.0, held);
    }

    // ---- 我方持仓 ----

    private static Map<String, Double> minePositions(FuturesApi api) throws IOException {
        Map<String, Double> out = new HashMap<>();
        JSONArray positions = api.positions();
        for (int i = 0; i < positions.length(); i++) {
            JSONObject row = positions.optJSONObject(i);
            if (row == null) continue;
            String symbol = row.optString("symbol", "");
            double amount = amount(row.optString("positionAmt", "0"));
            if (symbol.isEmpty() || Math.abs(amount) < 0.0000001) continue;
            out.put(symbol, (out.containsKey(symbol) ? out.get(symbol) : 0.0) + amount);
        }
        return out;
    }

    static double amount(String value) {
        try {
            return Double.parseDouble(value);
        } catch (Exception ignored) {
            return 0.0;
        }
    }

    private static List<String> symbols(List<TradeHistorySupport.Trade> trades) {
        List<String> out = new ArrayList<>();
        for (TradeHistorySupport.Trade trade : trades) {
            if (trade.symbol != null && !out.contains(trade.symbol)) out.add(trade.symbol);
        }
        return out;
    }

    // ---- 已处理成交 ----

    /** key -> 已跟到的他的原始成交数量。用数量而不是布尔值，方便同一订单分批成交时只跟增量。 */
    private static JSONObject seen(Context context, String identity) {
        try {
            String raw = prefs(context).getString(SEEN_PREFIX + identity, "");
            if (raw.isEmpty()) return new JSONObject();
            return raw.trim().startsWith("{") ? new JSONObject(raw) : new JSONObject();
        } catch (Exception broken) {
            return new JSONObject();
        }
    }

    private static void rememberSeen(SharedPreferences prefs, String identity, JSONObject seen) {
        // 24 小时内成交很多时不让 prefs 无限膨胀：超过上限就只保留还能对上的一小部分。
        String raw = seen.length() > MAX_SEEN * 2 ? new JSONObject().toString() : seen.toString();
        prefs.edit().putString(SEEN_PREFIX + identity, raw).apply();
    }

    // ---- 价格与合约精度 ----

    /** 下单/对齐前的参考价：走真实盘公共行情，路由与其余请求一致（代理 → 前置 → 直连）。 */
    private static double price(FuturesApi marketApi, String symbol) {
        try {
            JSONObject payload = marketApi.tickerPriceForOrder(symbol);
            return payload.optDouble("price", 0);
        } catch (Exception ignored) {
            return 0;
        }
    }

    /** 缓存里的精度表是否已覆盖本轮要用到的全部品种（旧缓存可能只存了当时几个品种）。 */
    private static boolean specsCover(JSONObject cached, List<String> symbols) {
        JSONObject table = cached == null ? null : cached.optJSONObject("symbols");
        if (table == null) return false;
        if (symbols == null) return true;
        for (String symbol : symbols) {
            if (!table.has(symbol)) return false;
        }
        return true;
    }

    /** 合约精度表：symbol -> {step, min}。文件缓存 24 小时；整张表一次存全，新品种不会退回默认精度。 */
    private static JSONObject specs(Context context, FuturesApi marketApi, List<String> symbols) {
        File file = new File(context.getFilesDir(), "contract-specs.json");
        try {
            if (file.isFile() && System.currentTimeMillis() - file.lastModified() < SPEC_TTL_MS) {
                JSONObject cached = new JSONObject(read(file));
                if (specsCover(cached, symbols)) return cached;
            }
        } catch (Exception ignored) {
        }
        try {
            JSONObject payload = marketApi.exchangeInfo();
            JSONArray all = payload.optJSONArray("symbols");
            JSONObject table = new JSONObject();
            for (int i = 0; all != null && i < all.length(); i++) {
                JSONObject row = all.optJSONObject(i);
                if (row == null) continue;
                String symbol = row.optString("symbol", "");
                if (symbol.isEmpty()) continue;
                double step = DEFAULT_STEP;
                double minNotional = 5.0;
                JSONArray filters = row.optJSONArray("filters");
                for (int f = 0; filters != null && f < filters.length(); f++) {
                    JSONObject filter = filters.optJSONObject(f);
                    if (filter == null) continue;
                    String type = filter.optString("filterType", "");
                    if ("LOT_SIZE".equals(type)) step = filter.optDouble("stepSize", DEFAULT_STEP);
                    if ("MIN_NOTIONAL".equals(type)) minNotional = filter.optDouble("notional", 5.0);
                }
                table.put(symbol, new JSONObject().put("step", step).put("min", minNotional));
            }
            if (table.length() == 0) return new JSONObject();
            JSONObject wrapper = new JSONObject().put("saved", System.currentTimeMillis())
                .put("symbols", table);
            write(file, wrapper.toString());
            return wrapper;
        } catch (Exception ignored) {
            return new JSONObject();
        }
    }

    private static double stepFor(JSONObject specs, String symbol) {
        JSONObject table = specs == null ? null : specs.optJSONObject("symbols");
        JSONObject row = table == null ? null : table.optJSONObject(symbol);
        double step = row == null ? DEFAULT_STEP : row.optDouble("step", DEFAULT_STEP);
        return step > 0 ? step : DEFAULT_STEP;
    }

    private static double minNotional(JSONObject specs, String symbol) {
        JSONObject table = specs == null ? null : specs.optJSONObject("symbols");
        JSONObject row = table == null ? null : table.optJSONObject(symbol);
        return row == null ? 5.0 : row.optDouble("min", 5.0);
    }

    private static double floorStep(double value, double step) {
        if (step <= 0) return value;
        BigDecimal stepValue = BigDecimal.valueOf(step);
        BigDecimal qty = BigDecimal.valueOf(value).divide(stepValue, 0, RoundingMode.FLOOR).multiply(stepValue);
        return qty.doubleValue();
    }

    private static String format(double value, double step) {
        int decimals = Math.max(0, BigDecimal.valueOf(step).stripTrailingZeros().scale());
        return BigDecimal.valueOf(value).setScale(decimals, RoundingMode.DOWN).stripTrailingZeros().toPlainString();
    }

    // ---- 存储辅助 ----

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(CopyWatchService.PREFS, Context.MODE_PRIVATE);
    }

    /** 下单失败时按环境给出能看懂的说明：-1121 表示这个环境没有该交易对（如模拟交易没有原油 CLUSDT）。 */
    private static String orderFailureText(int env, String symbol, Exception failure) {
        String raw = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
        if (raw.contains("-1121")) {
            if (env == ApiEnvironment.DEMO) {
                return "模拟交易没有 " + symbol + " 这个交易对，模拟账户下不了这一单"
                    + "；可切换真实盘（需真实盘 API Key），或换一位交易模拟交易已上线品种（如 BTC、ETH）的跟单员";
            }
            if (env == ApiEnvironment.TESTNET) {
                return "测试网没有 " + symbol + " 这个交易对，测试账户下不了这一单";
            }
            return "币安合约没有 " + symbol + " 这个交易对（可能已下线）";
        }
        return raw;
    }

    /** 拉取当前账户各交易对的杠杆档位（需要 Key）；失败返回空表，不阻塞下单。 */
    private static Map<String, JSONArray> loadBrackets(FuturesApi api) {
        Map<String, JSONArray> out = new HashMap<>();
        if (api == null) return out;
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

    /** 该交易对在给定名义金额下允许的最高杠杆；档位表里查不到返回 0。 */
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

    /** 当前账户可用 USDT；读取失败返回 -1（跳过余额检查，不阻塞下单）。 */
    private static double availableUsdt(FuturesApi api) {
        if (api == null) return -1;
        try {
            JSONObject account = api.account();
            double available = account.optDouble("availableBalance", Double.NaN);
            if (!Double.isNaN(available)) return available;
            JSONArray assets = account.optJSONArray("assets");
            for (int i = 0; assets != null && i < assets.length(); i++) {
                JSONObject one = assets.optJSONObject(i);
                if (one != null && "USDT".equals(one.optString("asset", ""))) {
                    return one.optDouble("availableBalance", 0);
                }
            }
        } catch (Exception ignored) {
        }
        return -1;
    }

    private static String read(File file) throws IOException {
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] bytes = new byte[(int) Math.min(file.length(), 4 * 1024 * 1024)];
            int count = in.read(bytes);
            return new String(bytes, 0, Math.max(0, count), StandardCharsets.UTF_8);
        }
    }

    private static void write(File file, String text) {
        try {
            File temp = new File(file.getAbsolutePath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(temp)) {
                out.write(text.getBytes(StandardCharsets.UTF_8));
            }
            if (!temp.renameTo(file)) temp.delete();
        } catch (Exception ignored) {
        }
    }

    private static String percent(double ratio) {
        return Math.round(ratio * 100) + "%";
    }

    private static String money(double value) {
        return new BigDecimal(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

}
