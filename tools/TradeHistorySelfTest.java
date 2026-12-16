package com.April.binancecopyalert;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** JSON integration tests using the same parser, history and transport as the APK. */
public final class TradeHistorySelfTest {
    private static final long NOW = 1_800_000_000_000L;
    private static final long CUTOFF = NOW - 24L * 60L * 60L * 1000L;
    private static final String SYMBOL = "BTCUSDT";
    private static int checks;
    private static int scenarios;
    private static int failures;
    private static MockConnection lastConnection;

    public static void main(String[] args) throws Exception {
        run("target parsing and request endpoints", TradeHistorySelfTest::targetsAndEndpoints);
        run("three server-capped short pages with total 25", TradeHistorySelfTest::shortPages);
        run("short pages without total continue until confirmed empty", TradeHistorySelfTest::shortPagesWithoutTotal);
        run("strict 24-hour boundaries through JSON fetch", TradeHistorySelfTest::windowBoundaries);
        run("seconds and explicitly zoned ISO timestamps", TradeHistorySelfTest::timestamps);
        run("LONG SHORT and BOTH direction handling", TradeHistorySelfTest::tradeActions);
        run("executed orders, averages, update times and zero execution", TradeHistorySelfTest::executedOrders);
        run("same-millisecond aggregate orders keep distinct identities", TradeHistorySelfTest::ambiguousOrdersDistinct);
        run("multiple fills with the same order id survive", TradeHistorySelfTest::multipleFills);
        run("overlapping pages deduplicate individual fills", TradeHistorySelfTest::overlappingPages);
        run("baseline and repeat checks do not alert", TradeHistorySelfTest::baselineAndRepeats);
        run("stable order partial-fill increase alerts exactly once", TradeHistorySelfTest::partialOrderUpdate);
        run("stale order versions cannot roll back execution or repeat alerts", TradeHistorySelfTest::staleOrderVersions);
        run("late fill of an order placed long ago still alerts on incremental poll", TradeHistorySelfTest::lateFillOldOrderTime);
        run("first sync stops when the last 24 hours are empty", TradeHistorySelfTest::firstSyncStopsInside24Hours);
        run("first sync pages until the 24-hour window is covered", TradeHistorySelfTest::firstSyncPagesUntilWindowCovered);
        run("full sync keeps records older than the 24-hour window", TradeHistorySelfTest::fullSyncKeepsOlderRecords);
        run("unmatched close asks for earlier opens", TradeHistorySelfTest::unmatchedCloseNeedsEarlierOpens);
        run("cache retention and target isolation", TradeHistorySelfTest::cacheIsolation);
        run("stale or future cache cursors require a fresh snapshot", TradeHistorySelfTest::cacheFreshness);
        run("repeated pages remain incomplete", TradeHistorySelfTest::repeatedPages);
        run("premature empty pages remain incomplete", TradeHistorySelfTest::prematureEmptyPage);
        run("invalid timestamps are failures, not zero trades", TradeHistorySelfTest::invalidTimesFail);
        run("API and response shape errors are failures", TradeHistorySelfTest::apiErrorsFail);
        run("page cap preserves incomplete state and cursors", TradeHistorySelfTest::pageCap);
        run("confirmed empty history is a successful empty baseline", TradeHistorySelfTest::confirmedEmpty);
        run("cancellation aborts an otherwise valid JSON page", TradeHistorySelfTest::cancellation);
        run("actual transport POST body and leaderboard GET", TradeHistorySelfTest::transportRequests);
        if (failures != 0) {
            throw new AssertionError("TradeHistorySelfTest: " + failures + " of " + scenarios + " scenarios failed");
        }
        System.out.println("TradeHistorySelfTest: " + checks + " checks passed (" + scenarios + " scenarios)");
    }

    private static void targetsAndEndpoints() throws Exception {
        TradeHistorySupport.Target numeric = target(TradeHistorySupport.DEFAULT_ID);
        require(numeric.portfolio, "default numeric id is a copy-trading portfolio");
        require(numeric.identity().equals("portfolio:" + TradeHistorySupport.DEFAULT_ID), "portfolio identity is namespaced");
        require(target("https://www.binance.com/en/copy-trading/lead-details/" + numeric.id).portfolio,
            "lead-details URL resolves to a portfolio");
        TradeHistorySupport.Target alpha = target("abc_DEF-123456");
        require(!alpha.portfolio && alpha.identity().equals("leaderboard:abc_DEF-123456"),
            "alphabetic UID is a leaderboard identity");
        require(!target("https://www.binance.com/en/futures-activity/leaderboard?encryptedUid=12345678").portfolio,
            "explicit encryptedUid stays leaderboard even when numeric");
        require(target("https://www.binance.com/en/copy-trading?portfolioId=12345678").portfolio,
            "portfolioId query resolves to a portfolio");
        require(TradeHistorySupport.Target.parse("https://binance.com.example.org/lead-details/12345678") == null,
            "lookalike host is rejected");
        require(TradeHistorySupport.Target.parse("http://www.binance.com/lead-details/12345678") == null,
            "non-HTTPS link is rejected");
        require(TradeHistorySupport.Target.parse("https://user@www.binance.com/lead-details/12345678") == null,
            "URL user information is rejected");
        require(BinanceTradeTransport.endpoint(numeric, 2, 10).equals(
            "https://www.binance.com/bapi/futures/v1/friendly/future/copy-trade/lead-portfolio/order-history"),
            "numeric id uses the portfolio order-history endpoint");
        JSONObject body = new JSONObject(BinanceTradeTransport.body(numeric, 2, 10).toString());
        require(body.get("portfolioId") instanceof String && body.getString("portfolioId").equals(numeric.id),
            "64-bit portfolio id is serialized as a JSON string");
        require(body.getInt("pageNumber") == 2 && body.getInt("pageSize") == 10, "POST pagination fields match the request");
        String endpoint = BinanceTradeTransport.endpoint(alpha, 3, 17);
        require(endpoint.contains("/public/future/leaderboard/getOtherTradeList?encryptedUid=abc_DEF-123456"),
            "alphabetic UID uses leaderboard endpoint");
        require(endpoint.endsWith("&tradeType=PERPETUAL&page=3&rows=17"), "leaderboard URL carries page parameters");
    }

    private static void shortPages() throws Exception {
        List<JSONObject> replies = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            JSONArray rows = new JSONArray();
            for (int index = page * 10; index < Math.min(25, (page + 1) * 10); index++) {
                rows.put(fill("short-" + index, NOW - (index + 1L) * 1000L));
            }
            replies.add(payload(rows, 25));
        }
        Pages source = new Pages(replies);
        TradeHistorySupport.FetchResult result = fetch(source, NOW);
        require(result.complete, "three short pages cover all 25 records");
        require(source.calls == 3 && result.pages == 3, "short first and second pages do not stop pagination");
        require(result.rowsRead == 25 && result.trades.size() == 25, "all 25 records survive JSON parsing");
        require(result.warning.isEmpty(), "complete result has no warning");
        require(result.trades.get(0).time == NOW - 1000L, "history is newest first");
        require(result.trades.get(24).time == NOW - 25_000L, "oldest record from page three is present");
    }

    private static void shortPagesWithoutTotal() throws Exception {
        JSONObject first = payload(new JSONArray().put(fill("no-total-a", NOW - 1000L)), 0);
        JSONObject second = payload(new JSONArray().put(fill("no-total-b", NOW - 2000L)), 0);
        JSONObject last = payload(new JSONArray(), 0);
        first.getJSONObject("data").remove("total");
        second.getJSONObject("data").remove("total");
        last.getJSONObject("data").remove("total");
        Pages source = new Pages(first, second, last);
        TradeHistorySupport.FetchResult result = fetch(source, NOW);
        require(result.complete && result.trades.size() == 2, "unknown total does not hide data after a short page");
        require(result.pages == 3 && source.calls == 3, "unknown total requires continuation to the empty page");
        require(has(result.trades, "no-total-a") && has(result.trades, "no-total-b"), "both short pages contribute trades");
    }

    private static void windowBoundaries() throws Exception {
        JSONArray rows = new JSONArray();
        rows.put(fill("future", NOW + 1L));
        rows.put(fill("now", NOW));
        rows.put(fill("seconds", (NOW - 60_000L) / 1000L));
        rows.put(fill("zoned", Instant.ofEpochMilli(NOW - 120_000L).toString()));
        rows.put(fill("boundary", CUTOFF));
        rows.put(fill("expired", CUTOFF - 1L));
        TradeHistorySupport.FetchResult result = fetch(new Pages(payload(rows, 6)), NOW);
        require(result.complete && result.rowsRead == 6, "boundary fixture is completely read");
        require(result.trades.size() == 4, "future and older-than-24h rows are excluded");
        require(has(result.trades, "now") && has(result.trades, "boundary"), "both inclusive endpoints are retained");
        require(!has(result.trades, "future") && !has(result.trades, "expired"), "strictly out-of-window rows are excluded");
        require(find(result.trades, "seconds").time == NOW - 60_000L, "second timestamp is normalized in fetch");
        require(find(result.trades, "zoned").time == NOW - 120_000L, "explicit timezone is normalized in fetch");
        require(!TradeHistorySupport.isInWindow(0L, NOW), "unknown timestamp is not in the window");
    }

    private static void timestamps() throws Exception {
        require(time(1_700_000_000L) == 1_700_000_000_000L, "numeric seconds normalize to milliseconds");
        require(time("1700000000") == 1_700_000_000_000L, "string seconds normalize to milliseconds");
        require(time("1700000000123") == 1_700_000_000_123L, "millisecond strings retain precision");
        require(time("2023-11-14T22:13:20Z") == 1_700_000_000_000L, "ISO UTC timestamp is accepted");
        require(time("2023-11-15T06:13:20+08:00") == 1_700_000_000_000L, "ISO offset produces the same instant");
        require(time("2023-11-14T22:13:20.123Z") == 1_700_000_000_123L, "ISO milliseconds retain precision");
        require(time("2023-11-14T22:13:20") == 0L, "timezone-free ISO timestamp is rejected");
        require(time("2023-02-30T00:00:00Z") == 0L, "invalid calendar date is rejected");
        require(time("not-a-date") == 0L && time(-1L) == 0L, "unusable timestamps are rejected");
        require(TradeHistorySupport.timestamp(new JSONObject().put("time", 0).put("tradeTime", NOW)) == NOW,
            "invalid primary timestamp can fall back to a valid published field");
    }

    private static void tradeActions() throws Exception {
        require(action("LONG", "BUY").equals("开仓多头"), "LONG BUY is opening long");
        require(action("LONG", "SELL").equals("平仓多头"), "LONG SELL is closing long");
        require(action("SHORT", "SELL").equals("开仓空头"), "SHORT SELL is opening short");
        require(action("SHORT", "BUY").equals("平仓空头"), "SHORT BUY is closing short");
        require(action("BOTH", "BUY").equals("买入（方向未公开）"), "BOTH BUY does not guess opening or closing");
        require(action("BOTH", "SELL").equals("卖出（方向未公开）"), "BOTH SELL does not guess opening or closing");
        JSONObject explicit = fill("explicit", NOW).put("positionSide", "LONG").put("side", "BUY").put("tradeAction", "CLOSE");
        require(TradeHistorySupport.Trade.parse(explicit).action.equals("平仓多头"), "published CLOSE overrides side inference");
        JSONObject undisclosed = fill("unknown", NOW).put("positionSide", "BOTH").put("side", "");
        require(TradeHistorySupport.Trade.parse(undisclosed).action.equals("成交（方向未公开）"),
            "missing direction is retained without fabrication");
    }

    private static void executedOrders() throws Exception {
        JSONObject row = order("order-7", NOW - 60_000L, "0.35", NOW - 10_000L)
            .put("quantity", "99").put("price", "500").put("avgPrice", "100")
            .put("orderUpdateTime", (NOW - 10_000L) / 1000L).put("time", NOW - 5000L);
        TradeHistorySupport.Trade trade = TradeHistorySupport.Trade.parse(new JSONObject(row.toString()));
        require(trade.time == NOW - 60_000L, "orderTime is the trade timestamp, not the later update");
        require(trade.qty.equals("0.35"), "aggregate orders use executedQty, not requested quantity");
        require(trade.price.equals("100"), "aggregate orders use avgPrice before limit price");
        require(trade.updated == NOW - 10_000L, "order update seconds normalize to milliseconds");
        require(trade.key.equals(SYMBOL + ":order:order-7"), "order identity is stable across execution updates");
        require(trade.display().contains("已成交 0.35") && trade.display().contains("均价 100")
            && trade.display().contains("更新 "), "display includes executed quantity, average and later update");
        JSONObject zero = order("zero", NOW - 1000L, "0", NOW).put("quantity", "20");
        require(TradeHistorySupport.Trade.parse(zero) == null, "unfilled requested quantity is not a trade");
        require(TradeHistorySupport.Trade.parse(order("negative", NOW, "-1", NOW)) == null, "nonpositive execution is excluded");
        JSONObject missing = order("missing", NOW, "1", NOW);
        missing.remove("executedQty");
        expectIOException(() -> TradeHistorySupport.Trade.parse(missing), "missing executedQty is an error");
        expectIOException(() -> TradeHistorySupport.Trade.parse(order("nan", NOW, "NaN", NOW)), "invalid executedQty is an error");
        TradeHistorySupport.FetchResult fetched = fetch(new Pages(payload(new JSONArray().put(zero).put(row), 2)), NOW);
        require(fetched.complete && fetched.rowsRead == 2 && fetched.trades.size() == 1,
            "unfilled order counts toward total coverage but not trade count");
    }

    private static void ambiguousOrdersDistinct() throws Exception {
        JSONObject first = order("remove-a", NOW - 1000L, "0.10", NOW).put("avgPrice", "100");
        JSONObject second = order("remove-b", NOW - 1000L, "0.20", NOW).put("avgPrice", "110");
        first.remove("orderId");
        second.remove("orderId");
        JSONArray rows = new JSONArray().put(first).put(second);
        TradeHistorySupport.FetchResult fetched = fetch(new Pages(payload(rows, 2)), NOW);
        require(fetched.trades.size() == 2,
            "same-millisecond orders without ids stay distinct through executed quantity and average price");
        JSONArray duplicated = new JSONArray().put(first).put(first);
        TradeHistorySupport.FetchResult deduped = fetch(new Pages(
            payload(duplicated, 2), payload(new JSONArray(), 2)), NOW);
        require(deduped.trades.size() == 1, "identical duplicated rows collapse into one order");
    }

    private static void multipleFills() throws Exception {
        JSONArray rows = new JSONArray();
        rows.put(withoutTradeId(fill("unused-1", NOW - 3000L)).put("orderId", "shared").put("qty", "1"));
        rows.put(withoutTradeId(fill("unused-2", NOW - 2000L)).put("orderId", "shared").put("qty", "1"));
        rows.put(withoutTradeId(fill("unused-3", NOW - 2000L)).put("orderId", "shared").put("qty", "2"));
        rows.put(fill("fill-4", NOW - 1000L).put("orderId", "shared"));
        rows.put(fill("fill-5", NOW - 1000L).put("orderId", "shared"));
        TradeHistorySupport.FetchResult result = fetch(new Pages(payload(rows, 5)), NOW);
        require(result.complete && result.trades.size() == 5, "five nonaggregate fills sharing orderId are preserved");
        require(has(result.trades, "fill-4") && has(result.trades, "fill-5"), "distinct tradeIds survive identical fill details");
        int synthetic = 0;
        for (TradeHistorySupport.Trade trade : result.trades) {
            if (trade.key.contains(":fill:shared:")) synthetic++;
        }
        require(synthetic == 3, "fallback fill keys include execution details rather than only orderId");
    }

    private static void overlappingPages() throws Exception {
        JSONObject a = fill("overlap-a", NOW - 1000L);
        JSONObject b = fill("overlap-b", NOW - 2000L);
        JSONObject c = fill("overlap-c", NOW - 3000L);
        TradeHistorySupport.FetchResult result = fetch(new Pages(
            payload(new JSONArray().put(a).put(b), 3), payload(new JSONArray().put(b).put(c), 3)), NOW);
        require(result.complete && result.pages == 2, "overlapping pages can still prove total coverage");
        require(result.rowsRead == 4 && result.trades.size() == 3, "one repeated fill is deduplicated without dropping new fills");
    }

    private static void baselineAndRepeats() throws Exception {
        String identity = target(TradeHistorySupport.DEFAULT_ID).identity();
        JSONObject initial = fill("baseline-old", NOW - 60_000L);
        TradeHistorySupport.FetchResult first = fetch(new Pages(payload(new JSONArray().put(initial), 1)), NOW);
        TradeHistorySupport.Merge baseline = TradeHistorySupport.History.empty(identity).merge(first, true, NOW);
        require(baseline.history.baseline && baseline.history.complete, "complete first full scan establishes baseline");
        require(baseline.fresh.isEmpty(), "initial history never alerts");
        require(baseline.history.lastSuccess == NOW && baseline.history.lastFull == NOW, "complete baseline advances both cursors");
        TradeHistorySupport.Merge duplicate = baseline.history.merge(first, true, NOW + 1000L);
        require(duplicate.fresh.isEmpty() && duplicate.history.trades.size() == 1, "repeating a full scan does not alert or duplicate");
        JSONObject added = fill("baseline-new", NOW + 1000L);
        TradeHistorySupport.FetchResult next = fetch(new Pages(payload(new JSONArray().put(added).put(initial), 2)), NOW + 2000L);
        TradeHistorySupport.Merge changed = baseline.history.merge(next, false, NOW + 2000L);
        require(changed.fresh.size() == 1 && changed.fresh.get(0).key.endsWith(":baseline-new"), "only one new fill alerts");
        require(changed.history.trades.size() == 2, "incremental merge preserves baseline plus new fill");
        require(changed.history.merge(next, false, NOW + 3000L).fresh.isEmpty(), "same incremental response does not alert twice");
    }

    private static void partialOrderUpdate() throws Exception {
        String identity = target(TradeHistorySupport.DEFAULT_ID).identity();
        JSONObject initial = order("partial-1", NOW - 3_600_000L, "0.10", NOW - 1000L).put("avgPrice", "100");
        TradeHistorySupport.FetchResult first = fetch(new Pages(payload(new JSONArray().put(initial), 1)), NOW);
        TradeHistorySupport.Merge baseline = TradeHistorySupport.History.empty(identity).merge(first, true, NOW);
        require(baseline.fresh.isEmpty(), "initial partial execution is baseline-only");
        JSONObject updated = order("partial-1", NOW - 3_600_000L, "0.40", NOW + 30_000L).put("avgPrice", "120");
        TradeHistorySupport.FetchResult next = fetch(new Pages(payload(new JSONArray().put(updated), 1)), NOW + 60_000L);
        require(first.trades.get(0).key.equals(next.trades.get(0).key), "partial updates share one stable order key");
        TradeHistorySupport.Merge merged = baseline.history.merge(next, false, NOW + 60_000L);
        require(merged.history.trades.size() == 1, "partial update replaces rather than appends the aggregate order");
        require(merged.history.trades.get(0).qty.equals("0.40") && merged.history.trades.get(0).price.equals("120"),
            "higher execution and latest average are retained");
        require(merged.fresh.size() == 1, "increased execution alerts despite an older orderTime");
        require(merged.history.merge(next, false, NOW + 120_000L).fresh.isEmpty(), "unchanged execution does not alert again");
    }

    private static void staleOrderVersions() throws Exception {
        String identity = target(TradeHistorySupport.DEFAULT_ID).identity();
        JSONObject initial = order("stable-version", NOW - 3_600_000L, "0.10", NOW - 1000L);
        JSONObject latest = order("stable-version", NOW - 3_600_000L, "0.40", NOW + 30_000L).put("avgPrice", "120");
        TradeHistorySupport.FetchResult overlapping = fetch(new Pages(
            payload(new JSONArray().put(latest).put(fill("version-a", NOW - 1000L)), 3),
            payload(new JSONArray().put(initial).put(fill("version-b", NOW - 2000L)), 3)), NOW + 60_000L);
        require(overlapping.complete && overlapping.trades.size() == 3, "overlapping aggregate pages retain all unique records");
        require(find(overlapping.trades, "stable-version").qty.equals("0.40"),
            "an older copy on a later page cannot replace higher execution");

        TradeHistorySupport.FetchResult first = fetch(new Pages(payload(new JSONArray().put(initial), 1)), NOW);
        TradeHistorySupport.History baseline = TradeHistorySupport.History.empty(identity).merge(first, true, NOW).history;
        TradeHistorySupport.FetchResult increased = fetch(new Pages(payload(new JSONArray().put(latest), 1)), NOW + 60_000L);
        TradeHistorySupport.Merge updated = baseline.merge(increased, false, NOW + 60_000L);
        require(updated.fresh.size() == 1, "a genuine execution increase still alerts");
        TradeHistorySupport.Merge stale = updated.history.merge(first, false, NOW + 120_000L);
        require(stale.history.trades.get(0).qty.equals("0.40") && stale.fresh.isEmpty(),
            "stale incremental response cannot roll back cumulative execution");
        require(stale.history.merge(increased, false, NOW + 180_000L).fresh.isEmpty(),
            "a recovered response after a stale one cannot alert twice");
        TradeHistorySupport.Merge staleFull = updated.history.merge(first, true, NOW + 120_000L);
        require(staleFull.history.trades.get(0).qty.equals("0.40") && staleFull.fresh.isEmpty(),
            "a complete full scan must also preserve higher known execution");

        JSONObject oldAverage = order("stable-version", NOW - 3_600_000L, "0.40", NOW + 10_000L).put("avgPrice", "110");
        TradeHistorySupport.FetchResult oldQuote = fetch(new Pages(payload(new JSONArray().put(oldAverage), 1)), NOW + 120_000L);
        TradeHistorySupport.Merge sameQuantity = updated.history.merge(oldQuote, false, NOW + 120_000L);
        require(sameQuantity.history.trades.get(0).price.equals("120"),
            "equal execution keeps the version with the later update time");
        JSONObject newAverage = order("stable-version", NOW - 3_600_000L, "0.40", NOW + 150_000L).put("avgPrice", "125");
        TradeHistorySupport.FetchResult newQuote = fetch(new Pages(payload(new JSONArray().put(newAverage), 1)), NOW + 180_000L);
        TradeHistorySupport.Merge repriced = sameQuantity.history.merge(newQuote, false, NOW + 180_000L);
        require(repriced.history.trades.get(0).price.equals("125") && repriced.fresh.isEmpty(),
            "equal execution may update the average without a new-execution alert");
    }

    /** 止盈/止损单开仓时就挂上（orderTime 很早），成交时只刷新 orderUpdateTime。
     *  增量轮询的 since 晚于 orderTime、早于 orderUpdateTime 时，这笔成交仍是「新成交」。 */
    private static void lateFillOldOrderTime() throws Exception {
        String identity = target(TradeHistorySupport.DEFAULT_ID).identity();
        JSONObject open = order("open-1", NOW - 600_000L, "1", NOW - 590_000L);
        TradeHistorySupport.FetchResult first = fetch(new Pages(payload(new JSONArray().put(open), 1)), NOW);
        TradeHistorySupport.History base = TradeHistorySupport.History.empty(identity).merge(first, true, NOW).history;
        require(base.baseline && base.complete, "baseline ready for late-fill scenario");

        long now = NOW + 600_000L;
        long since = base.lastSuccess - TradeHistorySupport.OVERLAP_MS;
        JSONObject tp = order("unused-tp", NOW - 3_600_000L, "1.54", now - 20_000L)
            .put("side", "SELL").put("avgPrice", "39.41");
        tp.remove("orderId");
        JSONObject old = order("unused-old", NOW - 7_200_000L, "5", now - 6_000_000L).put("side", "SELL");
        old.remove("orderId");
        JSONObject far = order("unused-far", NOW - 9_000_000L, "1", now - 20_000_000L);
        far.remove("orderId");
        Pages pages = new Pages(payload(new JSONArray().put(tp).put(old), 300),
            payload(new JSONArray().put(far), 300));
        TradeHistorySupport.FetchResult inc = TradeHistorySupport.fetch(target(TradeHistorySupport.DEFAULT_ID), since, now, pages);
        require(pages.calls == 2, "page whose newest update time is recent must continue paging");
        require(inc.complete, "coverage completes once update times fall behind since");
        require(inc.trades.size() == 1, "only the late-filled row within the update window is collected");
        TradeHistorySupport.Trade late = inc.trades.get(0);
        require(late.time == NOW - 3_600_000L && late.updated == now - 20_000L,
            "orderTime stays old while the fill update time is preserved");
        TradeHistorySupport.Merge merged = base.merge(inc, false, now);
        require(merged.fresh.size() == 1 && merged.fresh.get(0).updated == now - 20_000L,
            "a late fill of an order placed long ago is fresh on incremental merge");
        require(merged.history.trades.size() == 2, "late fill joins the saved history");
        TradeHistorySupport.Merge repeat = merged.history.merge(inc, false, now + 5000L);
        require(repeat.fresh.isEmpty(), "same late-fill response never alerts twice");
    }

    /** 建立跟单员时只看最近 24 小时；这 24 小时没有成交就停在第一页。 */
    private static void firstSyncStopsInside24Hours() throws Exception {
        JSONArray older = new JSONArray();
        older.put(order("old-near", CUTOFF - 60_000L, "1", CUTOFF - 60_000L));
        older.put(order("old-far", CUTOFF - 86_400_000L, "1", CUTOFF - 86_400_000L));
        Pages pages = new Pages(payload(older, 800));
        TradeHistorySupport.FetchResult result = fetch(pages, NOW);
        require(pages.calls == 1, "最近24小时没成交时不再往前翻页");
        require(result.trades.isEmpty() && result.complete, "首屏只保留最近24小时成交");
    }

    /** 24 小时内有成交时继续翻页，翻到窗口外即停。 */
    private static void firstSyncPagesUntilWindowCovered() throws Exception {
        JSONArray first = new JSONArray();
        first.put(order("in-1", NOW - 60_000L, "1", NOW - 60_000L));
        first.put(order("in-2", CUTOFF + 60_000L, "1", CUTOFF + 60_000L));
        JSONArray second = new JSONArray();
        second.put(order("out-1", CUTOFF - 60_000L, "1", CUTOFF - 60_000L));
        Pages pages = new Pages(payload(first, 300), payload(second, 300));
        TradeHistorySupport.FetchResult result = fetch(pages, NOW);
        require(pages.calls == 2, "24 小时内的成交没拉完就继续翻页");
        require(result.trades.size() == 2 && result.complete, "翻到窗口外即停，只保留窗口内成交");
    }

    /** 每小时一次的全量核对只覆盖最近 24 小时，不能把更早拉到的记录清掉。 */
    private static void fullSyncKeepsOlderRecords() throws Exception {
        List<TradeHistorySupport.Trade> stored = new ArrayList<>();
        stored.add(TradeHistorySupport.Trade.parse(fill("kept-old", CUTOFF - 86_400_000L)));
        TradeHistorySupport.History history = new TradeHistorySupport.History(
            target(TradeHistorySupport.DEFAULT_ID).identity(), stored, true, true, NOW - 60_000L, NOW - 60_000L);
        JSONArray fresh = new JSONArray();
        fresh.put(order("fresh-1", NOW - 60_000L, "1", NOW - 60_000L));
        TradeHistorySupport.FetchResult fetched = fetch(new Pages(payload(fresh, 1)), NOW);
        TradeHistorySupport.Merge merged = history.merge(fetched, true, NOW);
        require(merged.history.trades.size() == 2, "full 同步保留 24 小时之前的记录");
        require(has(merged.history.trades, "kept-old") && has(merged.history.trades, "fresh-1"), "新旧成交都保留");
    }

    /** 只有平仓没有开仓时才需要往前补；数量对得上就不打扰接口。 */
    private static void unmatchedCloseNeedsEarlierOpens() throws Exception {
        List<TradeHistorySupport.Trade> trades = new ArrayList<>();
        trades.add(TradeHistorySupport.Trade.parse(
            order("close-only", NOW - 3_600_000L, "5", NOW - 3_600_000L).put("side", "SELL")));
        require(TradeHistorySupport.hasUnmatchedClose(trades), "只有平仓时要往前找开仓");
        trades.add(TradeHistorySupport.Trade.parse(order("open-ok", NOW - 7_200_000L, "5", NOW - 7_200_000L)));
        require(!TradeHistorySupport.hasUnmatchedClose(trades), "数量对得上就不再补拉");
    }

    private static void cacheIsolation() throws Exception {
        String a = target(TradeHistorySupport.DEFAULT_ID).identity();
        String b = target("alpha_UID_9876").identity();
        List<TradeHistorySupport.Trade> stored = new ArrayList<>();
        stored.add(TradeHistorySupport.Trade.parse(fill("cache-expired", CUTOFF - 1L)));
        stored.add(TradeHistorySupport.Trade.parse(fill("cache-boundary", CUTOFF)));
        stored.add(TradeHistorySupport.Trade.parse(fill("cache-now", NOW)));
        stored.add(TradeHistorySupport.Trade.parse(fill("cache-future", NOW + 1L)));
        TradeHistorySupport.History original = new TradeHistorySupport.History(a, stored, true, true, NOW, NOW);
        String json = original.toJson().toString();
        TradeHistorySupport.History restored = TradeHistorySupport.History.read(json, a, NOW);
        require(restored.trades.size() == 3, "cache read keeps everything pulled and only drops future records");
        require(has(restored.trades, "cache-expired") && has(restored.trades, "cache-boundary")
            && has(restored.trades, "cache-now"), "cache retains records older than 24 hours");
        require(restored.baseline && restored.lastSuccess == NOW, "matching target retains sync state");
        TradeHistorySupport.History foreign = TradeHistorySupport.History.read(json, b, NOW);
        require(foreign.target.equals(b) && foreign.trades.isEmpty(), "another target cannot reuse cached trades");
        require(!foreign.baseline && !foreign.complete && foreign.lastSuccess == 0L && foreign.lastFull == 0L,
            "another target cannot reuse baseline or cursors");
        TradeHistorySupport.FetchResult empty = fetch(new Pages(payload(new JSONArray(), 0)), NOW);
        require(original.merge(empty, false, NOW).history.trades.size() == 3, "incremental merge keeps older cache entries");
        require(!restored.needsFull(NOW), "recent complete cache permits incremental polling");
        require(restored.needsFull(NOW + TradeHistorySupport.FULL_SYNC_MS), "hourly interval requests another full scan");
        MonitorState state = new MonitorState();
        state.setTarget(a);
        MonitorState.Token old = state.begin(true);
        state.setTarget(b);
        require(!state.accepts(old) && !state.finish(old), "state gate also rejects the previous cache target's result");
    }

    private static void cacheFreshness() throws Exception {
        String identity = target(TradeHistorySupport.DEFAULT_ID).identity();
        TradeHistorySupport.History stale = new TradeHistorySupport.History(identity,
            new ArrayList<TradeHistorySupport.Trade>(), true, true, CUTOFF, CUTOFF);
        TradeHistorySupport.History readStale = TradeHistorySupport.History.read(stale.toJson().toString(), identity, NOW);
        require(!readStale.complete && readStale.needsFull(NOW), "cache at exactly 24 hours is no longer a complete current snapshot");
        require(readStale.lastSuccess == CUTOFF && readStale.lastFull == CUTOFF, "stale cache retains its actual data timestamps");
        TradeHistorySupport.History future = new TradeHistorySupport.History(identity,
            new ArrayList<TradeHistorySupport.Trade>(), true, true, NOW + 1L, NOW + 1L);
        TradeHistorySupport.History readFuture = TradeHistorySupport.History.read(future.toJson().toString(), identity, NOW);
        require(!readFuture.complete && readFuture.needsFull(NOW), "future sync cursor cannot prove current coverage");
        TradeHistorySupport.History recent = new TradeHistorySupport.History(identity,
            new ArrayList<TradeHistorySupport.Trade>(), true, true, CUTOFF + 1L, NOW);
        require(TradeHistorySupport.History.read(recent.toJson().toString(), identity, NOW).complete,
            "cache just inside the 24-hour freshness threshold retains completeness");
    }

    private static void repeatedPages() throws Exception {
        JSONArray rows = new JSONArray().put(fill("repeat-a", NOW - 1000L)).put(fill("repeat-b", NOW - 2000L));
        TradeHistorySupport.FetchResult result = fetch(new Pages(payload(rows, 10), payload(rows, 10)), NOW);
        require(!result.complete && result.pages == 2, "repeated page cannot establish complete coverage");
        require(result.trades.size() == 2 && result.warning.contains("重复"), "repeated result keeps known trades and explains incompleteness");
        TradeHistorySupport.Merge merged = TradeHistorySupport.History.empty(target(TradeHistorySupport.DEFAULT_ID).identity()).merge(result, true, NOW);
        require(!merged.history.baseline && merged.history.lastSuccess == 0L && merged.history.lastFull == 0L,
            "incomplete initial full scan establishes neither baseline nor cursors");
        require(merged.history.needsFull(NOW), "incomplete history requests another full scan");
    }

    private static void prematureEmptyPage() throws Exception {
        TradeHistorySupport.FetchResult result = fetch(new Pages(
            payload(new JSONArray().put(fill("early-a", NOW - 1000L)), 5), payload(new JSONArray(), 5)), NOW);
        require(!result.complete && result.pages == 2 && result.trades.size() == 1, "empty page before advertised total is incomplete");
        require(result.warning.contains("空页"), "premature empty page is reported");
        assertCursorsUnchanged(result, "premature empty page");
    }

    private static void invalidTimesFail() throws Exception {
        expectIOException(() -> fetch(new Pages(payload(new JSONArray().put(fill("bad-time", "invalid")), 1)), NOW),
            "invalid time row fails instead of yielding a successful empty history");
        JSONObject missing = fill("missing-time", NOW);
        missing.remove("time");
        expectIOException(() -> fetch(new Pages(payload(new JSONArray().put(missing), 1)), NOW), "missing time is an error");
        expectIOException(() -> fetch(new Pages(payload(new JSONArray().put(fill("unqualified-time", "2027-01-15T08:00:00")), 1)), NOW),
            "ISO time without timezone cannot silently become zero trades");
        expectIOException(() -> fetch(new Pages(payload(new JSONArray().put("not-an-object"), 1)), NOW), "malformed row is an error");
    }

    private static void apiErrorsFail() throws Exception {
        JSONObject rejected = payload(new JSONArray(), 0).put("code", "403").put("success", false);
        expectIOException(() -> fetch(new Pages(rejected), NOW), "API rejection is not a successful empty result");
        JSONObject falseSuccess = payload(new JSONArray(), 0).put("success", false);
        expectIOException(() -> fetch(new Pages(falseSuccess), NOW), "success=false overrides nominal success code");
        JSONObject changedShape = new JSONObject().put("code", "000000").put("data", new JSONObject().put("list", new JSONObject()));
        expectIOException(() -> fetch(new Pages(changedShape), NOW), "changed list shape is not treated as empty");
        JSONObject nullData = new JSONObject().put("code", "000000").put("data", JSONObject.NULL);
        expectIOException(() -> fetch(new Pages(nullData), NOW), "missing public data is an error");
    }

    private static void pageCap() throws Exception {
        List<JSONObject> pages = new ArrayList<>();
        for (int i = 0; i < TradeHistorySupport.MAX_PAGES; i++) {
            pages.add(payload(new JSONArray().put(fill("cap-" + i, NOW - (i + 1L) * 1000L)), TradeHistorySupport.MAX_PAGES + 5));
        }
        Pages source = new Pages(pages);
        TradeHistorySupport.FetchResult result = fetch(source, NOW);
        require(!result.complete && source.calls == TradeHistorySupport.MAX_PAGES, "page cap cannot claim complete coverage");
        require(result.pages == TradeHistorySupport.MAX_PAGES && result.trades.size() == TradeHistorySupport.MAX_PAGES,
            "cap preserves every fetched row without requesting another page");
        require(result.warning.contains("页查询上限"), "page cap warning explains incomplete result");
        assertCursorsUnchanged(result, "page cap");
    }

    private static void confirmedEmpty() throws Exception {
        TradeHistorySupport.FetchResult result = fetch(new Pages(payload(new JSONArray(), 0)), NOW);
        require(result.complete && result.trades.isEmpty() && result.pages == 1, "confirmed total-zero page is complete");
        TradeHistorySupport.Merge merged = TradeHistorySupport.History.empty(target(TradeHistorySupport.DEFAULT_ID).identity()).merge(result, true, NOW);
        require(merged.history.baseline && merged.history.complete && merged.fresh.isEmpty(), "confirmed empty scan establishes a silent baseline");
        require(merged.history.lastSuccess == NOW && merged.history.lastFull == NOW, "only genuine empty success advances cursors");
    }

    private static void cancellation() throws Exception {
        Pages source = new Pages(payload(new JSONArray().put(fill("cancel", NOW)), 1));
        source.cancelAtCheck = 2;
        expectIOException(() -> fetch(source, NOW), "cancellation during a page aborts fetch");
        require(source.calls == 1, "cancellation after response prevents completing that page");
    }

    private static void transportRequests() throws Exception {
        // This standalone JVM owns the URL handler: HTTPS connections below are in-memory, never live network.
        URL.setURLStreamHandlerFactory(protocol -> "https".equals(protocol) ? new URLStreamHandler() {
            @Override protected URLConnection openConnection(URL url) {
                lastConnection = new MockConnection(url);
                return lastConnection;
            }
        } : null);
        TradeHistorySupport.Target numeric = target(TradeHistorySupport.DEFAULT_ID);
        JSONObject response = new BinanceTradeTransport().page(numeric, 2, 10);
        MockConnection post = lastConnection;
        require(post != null && post.getRequestMethod().equals("POST"), "actual numeric transport uses POST");
        require(post.getURL().getPath().endsWith("/friendly/future/copy-trade/lead-portfolio/order-history"), "actual POST uses copy-trade history");
        require(post.getDoOutput() && post.getRequestProperty("Content-Type").startsWith("application/json"), "POST sends a JSON body");
        JSONObject body = new JSONObject(new String(post.sent.toByteArray(), StandardCharsets.UTF_8));
        require(body.get("portfolioId") instanceof String && body.getString("portfolioId").equals(numeric.id),
            "actual request body keeps portfolio id as a string");
        require(body.getInt("pageNumber") == 2 && body.getInt("pageSize") == 10, "actual POST body uses requested pagination");
        require(response.getString("code").equals("000000") && post.disconnected, "actual transport parses JSON and disconnects");
        TradeHistorySupport.Target alpha = target("abc_DEF-123456");
        new BinanceTradeTransport().page(alpha, 3, 17);
        MockConnection get = lastConnection;
        require(get.getRequestMethod().equals("GET") && !get.getDoOutput(), "actual alphabetic UID transport uses GET");
        require(get.sent.size() == 0, "leaderboard GET has no POST body");
        require(get.getURL().toString().contains("encryptedUid=abc_DEF-123456")
            && get.getURL().getQuery().endsWith("page=3&rows=17"), "actual GET carries UID and requested pagination");
        require(get.disconnected, "GET connection is closed");
        BinanceTradeTransport cancelled = new BinanceTradeTransport();
        cancelled.cancel();
        expectIOException(cancelled::checkCancelled, "cancelled transport rejects further work");
    }

    private static void assertCursorsUnchanged(TradeHistorySupport.FetchResult result, String reason) throws Exception {
        long previousSuccess = NOW - 120_000L;
        long previousFull = NOW - 1_200_000L;
        TradeHistorySupport.History old = new TradeHistorySupport.History(target(TradeHistorySupport.DEFAULT_ID).identity(),
            new ArrayList<TradeHistorySupport.Trade>(), true, true, previousSuccess, previousFull);
        TradeHistorySupport.Merge merged = old.merge(result, true, NOW);
        require(!merged.history.complete, reason + " does not claim a complete snapshot");
        require(merged.history.lastSuccess == previousSuccess && merged.history.lastFull == previousFull,
            reason + " cannot advance sync cursors");
        require(merged.history.needsFull(NOW), reason + " requests another full sync");
        TradeHistorySupport.Merge incremental = old.merge(result, false, NOW);
        require(!incremental.history.complete, reason + " incremental merge marks coverage incomplete");
        require(incremental.history.lastSuccess == previousSuccess && incremental.history.lastFull == previousFull,
            reason + " incremental merge cannot advance either cursor");
        require(incremental.history.needsFull(NOW), reason + " incremental result requests a full sync");
    }

    private static TradeHistorySupport.FetchResult fetch(Pages source, long now) throws Exception {
        return TradeHistorySupport.fetch(target(TradeHistorySupport.DEFAULT_ID), TradeHistorySupport.cutoff(now), now, source);
    }

    private static TradeHistorySupport.Target target(String value) {
        TradeHistorySupport.Target target = TradeHistorySupport.Target.parse(value);
        if (target == null) throw new AssertionError("Invalid fixture target: " + value);
        return target;
    }

    private static JSONObject fill(String id, Object time) throws Exception {
        return new JSONObject().put("tradeId", id).put("symbol", SYMBOL).put("time", time)
            .put("positionSide", "LONG").put("side", "BUY").put("qty", "0.10").put("price", "100");
    }

    private static JSONObject order(String id, long time, String executed, long updated) throws Exception {
        return new JSONObject().put("orderId", id).put("symbol", SYMBOL).put("orderTime", time)
            .put("positionSide", "LONG").put("side", "BUY").put("executedQty", executed)
            .put("avgPrice", "100").put("orderUpdateTime", updated);
    }

    private static JSONObject withoutTradeId(JSONObject row) {
        row.remove("tradeId");
        return row;
    }

    private static JSONObject payload(JSONArray rows, int total) throws Exception {
        return new JSONObject().put("code", "000000").put("success", true)
            .put("data", new JSONObject().put("list", rows).put("total", total));
    }

    private static String action(String position, String side) throws Exception {
        return TradeHistorySupport.Trade.parse(fill("action", NOW).put("positionSide", position).put("side", side)).action;
    }

    private static long time(Object value) throws Exception {
        return TradeHistorySupport.timestamp(new JSONObject().put("time", value));
    }

    private static boolean has(List<TradeHistorySupport.Trade> trades, String id) {
        for (TradeHistorySupport.Trade trade : trades) if (trade.key.endsWith(":" + id)) return true;
        return false;
    }

    private static TradeHistorySupport.Trade find(List<TradeHistorySupport.Trade> trades, String id) {
        for (TradeHistorySupport.Trade trade : trades) if (trade.key.endsWith(":" + id)) return trade;
        throw new AssertionError("Missing fixture trade: " + id);
    }

    private static final class Pages implements TradeHistorySupport.PageSource {
        final List<JSONObject> replies;
        int calls;
        int cancellationChecks;
        int cancelAtCheck = Integer.MAX_VALUE;

        Pages(JSONObject... replies) { this(Arrays.asList(replies)); }
        Pages(List<JSONObject> replies) { this.replies = replies; }

        @Override public JSONObject page(TradeHistorySupport.Target target, int pageNumber, int pageSize) throws Exception {
            require(target.portfolio && target.id.equals(TradeHistorySupport.DEFAULT_ID), "fetch uses the intended target");
            require(pageNumber == calls + 1, "page numbers are consecutive");
            require(pageSize == TradeHistorySupport.PAGE_SIZE, "fetch supplies the configured requested page size");
            if (calls >= replies.size()) throw new AssertionError("Unexpected request for page " + pageNumber);
            return new JSONObject(replies.get(calls++).toString());
        }

        @Override public void checkCancelled() throws Exception {
            if (++cancellationChecks >= cancelAtCheck) throw new InterruptedIOException("fixture cancelled");
        }
    }

    private static final class MockConnection extends HttpURLConnection {
        final ByteArrayOutputStream sent = new ByteArrayOutputStream();
        boolean disconnected;

        MockConnection(URL url) { super(url); }
        @Override public void connect() { connected = true; }
        @Override public boolean usingProxy() { return false; }
        @Override public void disconnect() { disconnected = true; }
        @Override public OutputStream getOutputStream() { return sent; }
        @Override public int getResponseCode() { return 200; }
        @Override public InputStream getInputStream() {
            return new ByteArrayInputStream("{\"code\":\"000000\",\"data\":{\"list\":[],\"total\":0}}".getBytes(StandardCharsets.UTF_8));
        }
    }

    private interface Checked { void run() throws Exception; }

    private static void expectIOException(Checked action, String message) throws Exception {
        try { action.run(); }
        catch (IOException expected) { require(true, message); return; }
        throw new AssertionError(message + " (no IOException)");
    }

    private static void run(String name, Checked test) {
        scenarios++;
        try {
            test.run();
            System.out.println("PASS " + name);
        } catch (Exception | AssertionError failure) {
            failures++;
            System.err.println("FAIL " + name + ": " + failure);
            failure.printStackTrace(System.err);
        }
    }

    private static void require(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
