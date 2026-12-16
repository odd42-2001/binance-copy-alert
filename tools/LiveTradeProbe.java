package com.April.binancecopyalert;

import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Runs the same transport and parser as the APK, never substitutes fixtures for a live response. */
public final class LiveTradeProbe {
    public static void main(String[] args) throws Exception {
        String input = args.length > 0 ? args[0] : TradeHistorySupport.DEFAULT_ID;
        TradeHistorySupport.Target target = TradeHistorySupport.Target.parse(input);
        if (target == null) throw new IllegalArgumentException("Invalid Binance target");
        long now = System.currentTimeMillis();
        SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT);
        iso.setTimeZone(TimeZone.getTimeZone("UTC"));
        JSONObject report = new JSONObject().put("checkedAtUtc", iso.format(new Date(now)))
            .put("target", target.identity()).put("windowStartMs", TradeHistorySupport.cutoff(now))
            .put("windowEndMs", now).put("method", target.portfolio ? "POST" : "GET")
            .put("endpoint", BinanceTradeTransport.endpoint(target, 1, TradeHistorySupport.PAGE_SIZE))
            .put("realNetworkRequest", true).put("fixtureData", false)
            .put("semantics", target.portfolio ? "Executed orders, filtered by orderTime; not individual fills" : "Public trade history");
        if (target.portfolio) report.put("requestBody", BinanceTradeTransport.body(target, 1, TradeHistorySupport.PAGE_SIZE));
        int exitCode = 0;
        try {
            TradeHistorySupport.FetchResult result = TradeHistorySupport.fetch(target, TradeHistorySupport.cutoff(now), now,
                new BinanceTradeTransport());
            report.put("passed", result.complete).put("complete", result.complete)
                .put("recordsLast24h", result.trades.size()).put("pages", result.pages).put("rawRows", result.rowsRead)
                .put("warning", result.warning);
            if (!result.trades.isEmpty()) {
                report.put("newestOrderTimeMs", result.trades.get(0).time)
                    .put("oldestOrderTimeMs", result.trades.get(result.trades.size() - 1).time);
            }
            if (!result.complete) exitCode = 2;
        } catch (Exception e) {
            report.put("passed", false).put("complete", false).put("errorType", e.getClass().getSimpleName())
                .put("error", e.getMessage() == null ? "Unknown network error" : e.getMessage());
            // No recordsLast24h field on failure: network errors are not evidence of zero transactions.
            exitCode = 1;
        }
        System.out.println(report.toString(2));
        if (exitCode != 0) System.exit(exitCode);
    }
}
