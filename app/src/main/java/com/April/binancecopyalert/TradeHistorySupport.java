package com.April.binancecopyalert;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URL;
import java.net.URLDecoder;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

/** Platform-independent request, parsing, pagination and history logic used by the APK and probes. */
final class TradeHistorySupport {
    static final String DEFAULT_ID = "5075281354358777856";
    static final long WINDOW_MS = 24L * 60L * 60L * 1000L;
    static final long OVERLAP_MS = 5L * 60L * 1000L;
    static final long FULL_SYNC_MS = 60L * 60L * 1000L;
    static final int PAGE_SIZE = 100;
    static final int MAX_PAGES = 50;
    static final int MAX_STORED = 10000;

    private TradeHistorySupport() {}

    /** 建立跟单员时的拉取起点：只看最近 24 小时；这 24 小时没有成交就不再往前翻。 */
    static long cutoff(long now) { return now - WINDOW_MS; }

    /** 本机保留已经拉到的每一笔，24 小时滚过去也不丢。 */
    static boolean isInWindow(long timestamp, long now) {
        return timestamp > 0 && timestamp <= now;
    }

    /** 汇总卡「近 24 小时」口径。 */
    static boolean isRecent(long timestamp, long now) {
        return timestamp > 0 && timestamp >= cutoff(now) && timestamp <= now;
    }

    /** 补拉范围：24 小时窗口里只剩平仓时，往前找开仓最多找 7 天。 */
    static final long LOOKBACK_MS = 7L * 24L * 60L * 60L * 1000L;

    /** 有没有「只有平仓、找不到开仓」的组：说明开仓在更早的页里。 */
    static boolean hasUnmatchedClose(List<Trade> trades) {
        for (RoundBook.Round round : RoundBook.compute(trades)) {
            if (round.status == RoundBook.Round.EXTERNAL) return true;
        }
        return false;
    }

    static final class Target {
        final String id;
        final boolean portfolio;
        final String input;

        private Target(String id, boolean portfolio, String input) {
            this.id = id;
            this.portfolio = portfolio;
            this.input = input;
        }

        String identity() { return (portfolio ? "portfolio:" : "leaderboard:") + id; }

        static Target parse(String raw) {
            if (raw == null) return null;
            String value = raw.trim();
            if (value.matches("[A-Za-z0-9_-]{8,128}")) {
                return new Target(value, value.matches("[0-9]+"), value);
            }
            try {
                URL url = new URL(value);
                String host = url.getHost().toLowerCase(Locale.ROOT);
                if (!"https".equals(url.getProtocol()) || url.getUserInfo() != null
                        || !(host.equals("binance.com") || host.endsWith(".binance.com"))) return null;
                String[] path = url.getPath().split("/");
                for (int i = 0; i + 1 < path.length; i++) {
                    if ("lead-details".equals(path[i]) && path[i + 1].matches("[0-9]{8,30}")) {
                        return new Target(path[i + 1], true, value);
                    }
                }
                String query = url.getQuery();
                if (query == null) return null;
                for (String item : query.split("&")) {
                    String[] pair = item.split("=", 2);
                    if (pair.length != 2) continue;
                    String key = URLDecoder.decode(pair[0], "UTF-8");
                    String id = URLDecoder.decode(pair[1], "UTF-8");
                    if ("portfolioId".equals(key) && id.matches("[0-9]{8,30}")) {
                        return new Target(id, true, value);
                    }
                    if ("encryptedUid".equals(key) && id.matches("[A-Za-z0-9_-]{8,128}")) {
                        return new Target(id, false, value);
                    }
                }
            } catch (Exception ignored) {}
            return null;
        }
    }

    static String first(JSONObject row, String... keys) {
        for (String key : keys) {
            Object value = row.opt(key);
            if (value == null || value == JSONObject.NULL) continue;
            String text = String.valueOf(value).trim();
            if (!text.isEmpty() && !"null".equals(text)) return text;
        }
        return "";
    }

    static long timestamp(JSONObject row) {
        for (String key : new String[] { "orderTime", "time", "tradeTime", "timestamp", "orderUpdateTime", "updateTime", "createTime" }) {
            String text = first(row, key);
            if (text.isEmpty()) continue;
            try {
                long value = new BigDecimal(text).longValueExact();
                if (value <= 0) continue;
                return value < 10_000_000_000L ? value * 1000L : value;
            } catch (Exception ignored) {}
            // Only accept date strings with an explicit timezone; do not guess the device timezone.
            String zoned = text.endsWith("Z") ? text.substring(0, text.length() - 1) + "+0000"
                : text.replaceFirst("([+-][0-9]{2}):([0-9]{2})$", "$1$2");
            for (String pattern : new String[] {
                    "yyyy-MM-dd'T'HH:mm:ss.SSSZ", "yyyy-MM-dd'T'HH:mm:ssZ" }) {
                SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.ROOT);
                format.setTimeZone(TimeZone.getTimeZone("UTC"));
                format.setLenient(false);
                ParsePosition position = new ParsePosition(0);
                java.util.Date date = format.parse(zoned, position);
                if (date != null && position.getIndex() == zoned.length()) return date.getTime();
            }
        }
        return 0L;
    }

    static final class Trade {
        final String key;
        final String symbol;
        final String action;
        final String qty;
        final String price;
        final long time;
        final long updated;
        /** realized PnL reported by the public order record, empty when unavailable. */
        final String pnl;

        /** Test-only factory; production paths always go through parse or fromSaved. */
        static Trade fixture(String key, String symbol, String action, String qty, String price, long time) {
            return new Trade(key, symbol, action, qty, price, time, time);
        }

        /** Test-only factory with a realized PnL value. */
        static Trade fixture(String key, String symbol, String action, String qty, String price, long time, String pnl) {
            return new Trade(key, symbol, action, qty, price, time, time, pnl);
        }

        private Trade(String key, String symbol, String action, String qty, String price, long time, long updated) {
            this(key, symbol, action, qty, price, time, updated, "");
        }

        private Trade(String key, String symbol, String action, String qty, String price, long time, long updated,
                String pnl) {
            this.key = key; this.symbol = symbol; this.action = action;
            this.qty = qty; this.price = price; this.time = time; this.updated = updated;
            this.pnl = pnl == null ? "" : pnl;
        }

        static Trade parse(JSONObject row) throws IOException {
            String symbol = first(row, "symbol", "symbolName", "contract");
            long time = timestamp(row);
            if (symbol.isEmpty() || time <= 0) throw new IOException("接口成交缺少交易对或有效时间，无法验证24小时范围");
            // 公开成交只给 positionSide(LONG/SHORT/BOTH) 与 side(BUY/SELL)，没有独立的开/平字段。
            // 币安页面按这两个字段组合出四种标签，这里沿用同一口径，原样输出，不再自行拼「·买入」后缀。
            String position = first(row, "positionSide", "positionType", "position").toUpperCase(Locale.ROOT);
            String order = first(row, "side", "tradeSide", "direction", "orderSide").toUpperCase(Locale.ROOT);
            String type = (first(row, "type") + " " + first(row, "tradeType") + " "
                + first(row, "action") + " " + first(row, "tradeAction")).toUpperCase(Locale.ROOT);
            boolean longLeg = position.contains("LONG") || (position.isEmpty() && type.contains("LONG"));
            boolean shortLeg = position.contains("SHORT") || (position.isEmpty() && type.contains("SHORT"));
            boolean buyOrder = "BUY".equals(order);
            boolean sellOrder = "SELL".equals(order);
            String action;
            if (longLeg ^ shortLeg) {
                String leg = longLeg ? "多头" : "空头";
                boolean closing = longLeg ? sellOrder : buyOrder; // 多头卖出、空头买入 = 平仓
                boolean opening = longLeg ? buyOrder : sellOrder; // 多头买入、空头卖出 = 开仓
                if (type.contains("CLOSE") || type.contains("EXIT")) action = "平仓" + leg;
                else if (type.contains("OPEN") || type.contains("ENTRY")) action = "开仓" + leg;
                else if (closing) action = "平仓" + leg;
                else if (opening) action = "开仓" + leg;
                else action = leg + "成交（买卖未公开）";
            } else if (buyOrder) {
                action = "买入（方向未公开）";
            } else if (sellOrder) {
                action = "卖出（方向未公开）";
            } else {
                action = "成交（方向未公开）";
            }
            boolean aggregate = row.has("orderTime");
            String qty = aggregate ? first(row, "executedQty")
                : first(row, "qty", "quantity", "amount", "executedQty", "positionAmount");
            if (aggregate) {
                try {
                    if (new BigDecimal(qty).signum() <= 0) return null;
                } catch (NumberFormatException e) {
                    throw new IOException("成交订单缺少有效的实际成交数量");
                }
            }
            String price = aggregate ? first(row, "avgPrice", "price") : first(row, "price", "avgPrice", "tradePrice");
            String id = aggregate ? first(row, "orderId", "id") : first(row, "tradeId", "id");
            String key = !id.isEmpty() ? symbol + (aggregate ? ":order:" : ":trade:") + id
                : aggregate ? symbol + ":order-fallback:" + time + ":" + order + ":" + position
                    + ":" + qty + ":" + price
                : symbol + ":fill:" + first(row, "orderId") + ":" + time + ":" + order + ":"
                    + position + ":" + qty + ":" + price;
            long updated = row.optLong("orderUpdateTime", time);
            if (updated > 0 && updated < 10_000_000_000L) updated *= 1000L;
            String pnl = first(row, "totalPnl", "realizedPnl", "pnl", "profit");
            return new Trade(key, symbol, action, qty, price, time, updated, pnl);
        }

        static Trade fromSaved(JSONObject row) throws IOException {
            if (row == null) throw new IOException("历史记录格式错误");
            String key = row.optString("key", "");
            String symbol = row.optString("symbol", "");
            long time = row.optLong("time", 0L);
            if (key.isEmpty() || symbol.isEmpty() || time <= 0) throw new IOException("历史记录字段错误");
            return new Trade(key, symbol, row.optString("action", "成交"), row.optString("qty", ""),
                row.optString("price", ""), time, row.optLong("updated", time), row.optString("pnl", ""));
        }

        JSONObject toJson() throws Exception {
            return new JSONObject().put("key", key).put("symbol", symbol).put("action", action)
                .put("qty", qty).put("price", price).put("time", time).put("updated", updated)
                .put("pnl", pnl);
        }

        /** Executed quantity is cumulative for an order; a stale response must never undo it. */
        static Trade preferred(Trade known, Trade incoming) {
            if (known == null || !(incoming.key.startsWith(incoming.symbol + ":order:")
                    || incoming.key.startsWith(incoming.symbol + ":order-fallback:"))) return incoming;
            try {
                int quantity = new BigDecimal(incoming.qty).compareTo(new BigDecimal(known.qty));
                if (quantity < 0 || (quantity == 0 && incoming.updated < known.updated)) return known;
            } catch (NumberFormatException ignored) {
                // Malformed legacy cache must not displace a valid freshly parsed response.
            }
            return incoming;
        }

        boolean hasMoreExecutionThan(Trade previous) {
            if (previous == null) return true;
            try { return new BigDecimal(qty).compareTo(new BigDecimal(previous.qty)) > 0; }
            catch (NumberFormatException e) { return false; }
        }

        String display() {
            String result = action + " " + symbol;
            if (!qty.isEmpty()) result += " · 已成交 " + qty;
            if (!price.isEmpty()) result += " · 均价 " + price;
            SimpleDateFormat format = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.SIMPLIFIED_CHINESE);
            result += " · " + format.format(time);
            return updated > time ? result + "\n更新 " + format.format(updated) : result;
        }

        /** 方向：1 多，-1 空，0 未公开。 */
        int side() { return PositionBook.side(action); }

        /** 单价：优先「均价」，没有就用成交价。 */
        double priceValue() {
            try { return Double.parseDouble(price.trim()); } catch (Exception e) { return 0; }
        }

        double qtyValue() {
            try { return Double.parseDouble(qty.trim()); } catch (Exception e) { return 0; }
        }

        /** 名义金额（USDT）；取不到返回 0。 */
        double notional() { return qtyValue() * priceValue(); }

        boolean hasPnl() {
            return pnl != null && !pnl.trim().isEmpty();
        }

        double pnlValue() {
            try { return Double.parseDouble(pnl.trim()); } catch (Exception e) { return 0; }
        }

        /** 品种显示名：剥掉合约后缀，BTCUSDT 之类保持原样给用户看。 */
        String shortSymbol() { return symbol; }

        /** 极简价格格式：大数保留 2 位，小数按有效位。 */
        static String priceText(double value) {
            if (value <= 0) return "";
            String pattern;
            if (value >= 100) pattern = "%.2f";
            else if (value >= 1) pattern = "%.3f";
            else pattern = "%.5f";
            return trimZeros(String.format(java.util.Locale.US, pattern, value));
        }

        /** 数量：最多 4 位有效小数，整数不带小数点。 */
        static String qtyText(double value) {
            if (value <= 0) return "";
            String pattern = value >= 1000 ? "%.1f" : "%.4f";
            return trimZeros(String.format(java.util.Locale.US, pattern, value));
        }

        static String trimZeros(String text) {
            if (text.indexOf('.') < 0) return text;
            int end = text.length();
            while (end > 0 && text.charAt(end - 1) == '0') end--;
            if (end > 0 && text.charAt(end - 1) == '.') end--;
            return text.substring(0, end);
        }
    }

    interface PageSource {
        JSONObject page(Target target, int pageNumber, int pageSize) throws Exception;
        void checkCancelled() throws Exception;
    }

    static final class FetchResult {
        final List<Trade> trades;
        final boolean complete;
        final String warning;
        final int pages;
        final int rowsRead;

        FetchResult(List<Trade> trades, boolean complete, String warning, int pages, int rowsRead) {
            this.trades = trades; this.complete = complete; this.warning = warning;
            this.pages = pages; this.rowsRead = rowsRead;
        }
    }

    private static JSONArray rows(JSONObject payload) throws Exception {
        Object code = payload.opt("code");
        if (payload.optBoolean("success", true) == false
                || (code != null && code != JSONObject.NULL && !("000000".equals(String.valueOf(code))
                    || "0".equals(String.valueOf(code)) || "200".equals(String.valueOf(code))))) {
            throw new IOException("Binance 公开查询失败（代码 " + String.valueOf(code) + "）");
        }
        Object data = payload.opt("data");
        if (data instanceof JSONArray) return (JSONArray) data;
        JSONObject object = data instanceof JSONObject ? (JSONObject) data : payload;
        for (String key : new String[] { "list", "rows", "tradeList", "otherTradeList", "trades" }) {
            JSONArray result = object.optJSONArray(key);
            if (result != null) return result;
        }
        throw new IOException("接口未返回成交列表，可能未公开或返回格式已变更");
    }

    private static long total(JSONObject payload) {
        JSONObject data = payload.optJSONObject("data");
        JSONObject object = data != null ? data : payload;
        for (String key : new String[] { "total", "totalCount", "totalRecords" }) {
            if (object.has(key) && !object.isNull(key)) return object.optLong(key, -1L);
        }
        return -1L;
    }

    static FetchResult fetch(Target target, long since, long now, PageSource source) throws Exception {
        return fetch(target, since, now, source, MAX_PAGES);
    }

    static FetchResult fetch(Target target, long since, long now, PageSource source, int maxPages) throws Exception {
        LinkedHashMap<String, Trade> collected = new LinkedHashMap<>();
        Set<String> allKeys = new HashSet<>();
        int rowsRead = 0;
        for (int page = 1; page <= maxPages; page++) {
            source.checkCancelled();
            JSONObject payload;
            try {
                payload = source.page(target, page, PAGE_SIZE);
            } catch (Exception pageFailure) {
                // 大跟单员一轮要翻多页：某一页偶发繁忙（如 11012005）不应该把前面已经抓到的页丢掉。
                // 第一页就失败说明这次完全没有新数据，仍按整轮失败处理，保留上次成功快照。
                if (page == 1 || collected.isEmpty()) throw pageFailure;
                String reason = pageFailure.getMessage() == null
                    ? pageFailure.getClass().getSimpleName() : pageFailure.getMessage();
                return result(collected, false,
                    "第 " + page + " 页暂时失败（" + reason + "），已保留前 " + (page - 1) + " 页成交", page - 1, rowsRead);
            }
            JSONArray records = rows(payload);
            long total = total(payload);
            rowsRead += records.length();
            if (records.length() == 0) {
                boolean complete = total < 0 || allKeys.size() >= total;
                return result(collected, complete, complete ? "" : "接口提前返回空页，结果不完整", page, rowsRead);
            }
            long newest = 0L;
            int newKeys = 0;
            for (int i = 0; i < records.length(); i++) {
                source.checkCancelled();
                JSONObject row = records.optJSONObject(i);
                if (row == null) throw new IOException("接口成交行不是有效对象");
                long rowTime = timestamp(row);
                if (rowTime <= 0) throw new IOException("接口成交缺少有效时间，无法验证24小时范围");
                Trade trade = Trade.parse(row);
                // 接口列表按 orderUpdateTime 倒序：止盈/止损单在开仓时就已经挂上（orderTime 很早），
                // 成交时只刷新 orderUpdateTime。判断「这一行最近有没有变化」要取更晚的那个时刻，
                // 否则旧 orderTime 的新成交会被 since 过滤掉，只能等整点全量同步（那时又超出
                // 5 分钟新成交窗口），结果既不提醒也不自动跟单。
                long effective = trade == null ? rowTime : Math.max(trade.time, trade.updated);
                newest = Math.max(newest, effective);
                String key = trade != null ? trade.key : "unfilled:" + first(row, "symbol") + ":"
                    + first(row, "orderId", "id") + ":" + rowTime + ":" + first(row, "side");
                if (allKeys.add(key)) newKeys++;
                if (trade != null && effective >= since && isInWindow(trade.time, now)) {
                    collected.put(trade.key, Trade.preferred(collected.get(trade.key), trade));
                }
            }
            if (newKeys == 0) return result(collected, false, "接口返回重复分页，结果不完整", page, rowsRead);
            // These public histories are newest-first. A whole older page covers the requested window.
            if (newest < since || (total >= 0 && allKeys.size() >= total)) {
                return result(collected, true, "", page, rowsRead);
            }
            // A short page alone is not proof of completion: the server may enforce a smaller page size.
        }
        return result(collected, false, "已达到" + maxPages + "页查询上限，结果不完整", maxPages, rowsRead);
    }

    private static FetchResult result(LinkedHashMap<String, Trade> trades, boolean complete,
            String warning, int pages, int rows) {
        ArrayList<Trade> ordered = new ArrayList<>(trades.values());
        sort(ordered);
        return new FetchResult(ordered, complete, warning, pages, rows);
    }

    static void sort(List<Trade> trades) {
        Collections.sort(trades, new Comparator<Trade>() {
            @Override public int compare(Trade left, Trade right) {
                int byTime = Long.compare(right.time, left.time);
                return byTime != 0 ? byTime : left.key.compareTo(right.key);
            }
        });
    }

    static final class History {
        final String target;
        final List<Trade> trades;
        final boolean baseline;
        final boolean complete;
        final long lastSuccess;
        final long lastFull;

        History(String target, List<Trade> trades, boolean baseline, boolean complete,
                long lastSuccess, long lastFull) {
            this.target = target; this.trades = trades; this.baseline = baseline;
            this.complete = complete; this.lastSuccess = lastSuccess; this.lastFull = lastFull;
        }

        static History empty(String target) {
            return new History(target, new ArrayList<Trade>(), false, false, 0L, 0L);
        }

        static History read(String json, String target, long now) throws Exception {
            if (json == null || json.isEmpty()) return empty(target);
            JSONObject object = new JSONObject(json);
            if (!target.equals(object.optString("target"))) return empty(target);
            ArrayList<Trade> trades = new ArrayList<>();
            JSONArray rows = object.getJSONArray("trades");
            for (int i = 0; i < rows.length(); i++) {
                Trade trade = Trade.fromSaved(rows.optJSONObject(i));
                if (isInWindow(trade.time, now)) trades.add(trade);
            }
            sort(trades);
            long lastSuccess = object.optLong("lastSuccess");
            boolean recentWindow = lastSuccess > 0L && lastSuccess <= now && now - lastSuccess < WINDOW_MS;
            return new History(target, trades, object.optBoolean("baseline"), object.optBoolean("complete") && recentWindow,
                lastSuccess, object.optLong("lastFull"));
        }

        boolean needsFull(long now) {
            return !complete || !baseline || lastFull == 0L || now < lastFull || now - lastFull >= FULL_SYNC_MS;
        }

        JSONObject toJson() throws Exception {
            JSONArray rows = new JSONArray();
            for (Trade trade : trades) rows.put(trade.toJson());
            return new JSONObject().put("target", target).put("trades", rows).put("baseline", baseline)
                .put("complete", complete).put("lastSuccess", lastSuccess).put("lastFull", lastFull);
        }

        Merge merge(FetchResult fetched, boolean full, long now) {
            LinkedHashMap<String, Trade> union = new LinkedHashMap<>();
            LinkedHashMap<String, Trade> old = new LinkedHashMap<>();
            for (Trade trade : trades) {
                old.put(trade.key, trade);
                // 已经拉到的每一笔都留在本机：full 只重新核对最近 24 小时，不能借“重建快照”丢掉更早的记录。
                if (isInWindow(trade.time, now)) union.put(trade.key, trade);
            }
            ArrayList<Trade> fresh = new ArrayList<>();
            for (Trade trade : fetched.trades) {
                if (!isInWindow(trade.time, now)) continue;
                Trade previous = old.get(trade.key);
                Trade preferred = Trade.preferred(previous, trade);
                if (baseline && preferred.hasMoreExecutionThan(previous)
                        && Math.max(preferred.time, preferred.updated) >= lastSuccess - OVERLAP_MS) fresh.add(preferred);
                union.put(preferred.key, preferred);
            }
            ArrayList<Trade> ordered = new ArrayList<>(union.values());
            sort(ordered);
            sort(fresh);
            boolean capped = ordered.size() > MAX_STORED;
            if (capped) ordered = new ArrayList<>(ordered.subList(0, MAX_STORED));
            boolean covered = fetched.complete && !capped;
            History history = new History(target, ordered, baseline || (full && covered),
                full ? covered : complete && covered,
                covered ? now : lastSuccess, full && covered ? now : lastFull);
            return new Merge(history, fresh, capped ? "本地记录达到保存上限，结果不完整" : fetched.warning);
        }
    }

    static final class Merge {
        final History history;
        final List<Trade> fresh;
        final String warning;
        Merge(History history, List<Trade> fresh, String warning) {
            this.history = history; this.fresh = fresh; this.warning = warning;
        }
    }
}
