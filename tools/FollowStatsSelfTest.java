package com.April.binancecopyalert;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** FollowStats 纯逻辑自测：平均成本平仓盈亏、多空方向、按跟单员/币种汇总、交易所账单汇总。 */
public final class FollowStatsSelfTest {
    private static int checks;

    public static void main(String[] args) throws Exception {
        longAverageCost();
        shortAndOneWay();
        filtersAndHealth();
        income();
        formatting();
        windowRange();
        System.out.println("FollowStatsSelfTest: " + checks + " checks passed");
    }

    private static void longAverageCost() {
        List<FollowLedger.Entry> list = new ArrayList<>();
        list.add(entry(1, "A", "BTCUSDT", "BUY", "LONG", 1, 100, "1", "9001"));
        list.add(entry(2, "A", "BTCUSDT", "BUY", "LONG", 1, 120, "2", "9002"));
        list.add(entry(3, "A", "BTCUSDT", "SELL", "LONG", 1, 130, "3", "9003"));
        list.add(entry(4, "A", "BTCUSDT", "SELL", "LONG", 1, 90, "4", "9004"));
        FollowStats.Summary s = FollowStats.compute(list, ApiEnvironment.DEMO);
        check("long success orders", 4, s.successOrders);
        check("long realized", 0.0, round(s.realizedPnl));
        check("long closes", 2, s.closes);
        check("long wins", 1, s.wins);
        check("long losses", 1, s.losses);
        check("long gross profit", 20.0, round(s.grossProfit));
        check("long gross loss", 20.0, round(s.grossLoss));
        check("long best", 20.0, round(s.bestWin));
        check("long worst", -20.0, round(s.worstLoss));
        check("long winrate", 50.0, round(s.winRate()));
        check("long pf", 1.0, round(s.profitFactor()));
        check("long avg win", 20.0, round(s.avgWin()));
        check("long avg loss", 20.0, round(s.avgLoss()));
        check("long volume", 440.0, round(s.volume));
        check("closed count", 2, s.closed.size());
        check("newest closed first", -20.0, round(s.closed.get(0).pnl));
        check("avg cost entry", 110.0, round(s.closed.get(0).entry));
        check("closed side", "多", s.closed.get(0).side);
        check("oldest closed pnl", 20.0, round(s.closed.get(1).pnl));
    }

    private static void shortAndOneWay() {
        List<FollowLedger.Entry> list = new ArrayList<>();
        list.add(entry(1, "B", "ETHUSDT", "SELL", "SHORT", 2, 100, "1", "1"));
        list.add(entry(2, "B", "ETHUSDT", "BUY", "SHORT", 1, 90, "2", "2"));
        list.add(entry(3, "B", "ETHUSDT", "BUY", "SHORT", 1, 110, "3", "3"));
        FollowStats.Summary s = FollowStats.compute(list, ApiEnvironment.DEMO);
        check("short closes", 2, s.closes);
        check("short realized", 0.0, round(s.realizedPnl));
        check("short wins", 1, s.wins);
        check("short losses", 1, s.losses);
        check("short side", "空", s.closed.get(0).side);
        double shortProfit = s.closed.get(1).pnl;
        check("short profit", 10.0, round(shortProfit));
        check("short entry avg", 100.0, round(s.closed.get(1).entry));

        List<FollowLedger.Entry> one = new ArrayList<>();
        one.add(entry(1, "C", "SOLUSDT", "BUY", "BOTH", 0.5, 10, "0.5", "11"));
        one.add(entry(2, "C", "SOLUSDT", "SELL", "BOTH", 0.5, 12, "0.5", "12"));
        FollowStats.Summary s2 = FollowStats.compute(one, ApiEnvironment.DEMO);
        check("oneway pnl", 1.0, round(s2.realizedPnl));
        check("oneway side long", "多", s2.closed.get(0).side);

        // 单向反手：先多 1@10，再卖 2@8 => 平多 -2 并反手开空 1@8；再买 1@6 => 空平 +2
        List<FollowLedger.Entry> flip = new ArrayList<>();
        flip.add(entry(1, "D", "ADAUSDT", "BUY", "BOTH", 1, 10, "1", "1"));
        flip.add(entry(2, "D", "ADAUSDT", "SELL", "BOTH", 2, 8, "2", "2"));
        flip.add(entry(3, "D", "ADAUSDT", "BUY", "BOTH", 1, 6, "1", "3"));
        FollowStats.Summary s3 = FollowStats.compute(flip, ApiEnvironment.DEMO);
        check("flip closes", 2, s3.closes);
        check("flip realized", 0.0, round(s3.realizedPnl));
        check("flip first", -2.0, round(s3.closed.get(1).pnl));
        check("flip second", 2.0, round(s3.closed.get(0).pnl));
    }

    private static void filtersAndHealth() {
        List<FollowLedger.Entry> list = new ArrayList<>();
        list.add(entry(1, "A", "BTCUSDT", "BUY", "LONG", 1, 100, "1", "1"));
        list.add(entry(2, "A", "BTCUSDT", "SELL", "LONG", 1, 110, "1", "2"));
        FollowLedger.Entry preview = entry(3, "A", "BTCUSDT", "BUY", "LONG", 5, 100, "", "");
        preview.mode = "preview"; list.add(preview);
        FollowLedger.Entry failed = entry(4, "A", "CLUSDT", "BUY", "LONG", 1, 10, "", "");
        failed.error = "exchange error -2010"; list.add(failed);
        FollowLedger.Entry skipped = entry(5, "A", "XUSDT", "BUY", "LONG", 1, 10, "", "");
        skipped.error = "cooldown"; list.add(skipped);
        FollowLedger.Entry otherEnv = entry(6, "A", "BTCUSDT", "BUY", "LONG", 1, 100, "1", "9");
        otherEnv.env = "real"; list.add(otherEnv);
        FollowStats.Summary s = FollowStats.compute(list, ApiEnvironment.DEMO);
        check("preview ignored", 2, s.successOrders);
        check("skipped count", 1, s.skipped);
        check("failed count", 1, s.failed);
        check("env filtered pnl", 10.0, round(s.realizedPnl));
        check("env filtered volume", 210.0, round(s.volume));
        FollowStats.Summary real = FollowStats.compute(list, ApiEnvironment.REAL);
        check("real env success", 1, real.successOrders);
        check("real env no closes", 0, real.closes);

        // 按跟单员/币种 + 排序（盈利高的在前）
        List<FollowLedger.Entry> multi = new ArrayList<>();
        multi.add(entry(1, "甲", "BTCUSDT", "BUY", "LONG", 1, 100, "1", "1"));
        multi.add(entry(2, "甲", "BTCUSDT", "SELL", "LONG", 1, 120, "1", "2"));
        multi.add(entry(3, "乙", "ETHUSDT", "BUY", "LONG", 1, 100, "1", "3"));
        multi.add(entry(4, "乙", "ETHUSDT", "SELL", "LONG", 1, 90, "1", "4"));
        multi.add(entry(5, "乙", "ETHUSDT", "BUY", "LONG", 1, 100, "1", "5"));
        multi.add(entry(6, "乙", "ETHUSDT", "SELL", "LONG", 1, 115, "1", "6"));
        FollowStats.Summary m = FollowStats.compute(multi, ApiEnvironment.DEMO);
        check("bucket labels", 2, m.byLabel.size());
        check("bucket top label", "甲", m.byLabel.get(0).key);
        check("bucket top pnl", 20.0, round(m.byLabel.get(0).pnl));
        check("bucket label closes", 1, m.byLabel.get(0).closes);
        check("bucket symbol", "BTCUSDT", m.bySymbol.get(0).key);
        check("bucket orders", 2, m.byLabel.get(0).orders);
    }

    private static void windowRange() {
        // 开仓发生在窗口之前：窗口内只统计平仓与窗口内的下单，但平均成本仍从更早的成交推。
        List<FollowLedger.Entry> list = new ArrayList<>();
        list.add(entry(10, "A", "BTCUSDT", "BUY", "LONG", 1, 100, "1", "1"));
        list.add(entry(20, "A", "BTCUSDT", "SELL", "LONG", 1, 110, "1", "2"));
        list.add(entry(30, "A", "BTCUSDT", "BUY", "LONG", 1, 200, "1", "3"));
        list.add(entry(40, "A", "BTCUSDT", "SELL", "LONG", 1, 210, "1", "4"));
        FollowStats.Summary all = FollowStats.compute(list, ApiEnvironment.DEMO);
        check("all closes", 2, all.closes);
        check("all pnl", 20.0, round(all.realizedPnl));
        FollowStats.Summary win = FollowStats.compute(list, ApiEnvironment.DEMO, 25);
        check("window orders", 2, win.successOrders);
        check("window closes", 1, win.closes);
        check("window pnl", 10.0, round(win.realizedPnl));
        check("window volume", 410.0, round(win.volume));
    }

    private static void income() throws Exception {
        JSONArray rows = new JSONArray();
        rows.put(row(1000, "REALIZED_PNL", 120.5));
        rows.put(row(1500, "REALIZED_PNL", -40.0));
        rows.put(row(1600, "COMMISSION", -1.5));
        rows.put(row(1700, "FUNDING_FEE", -0.2));
        rows.put(row(1800, "TRANSFER", 100));
        rows.put(row(2000, "REALIZED_PNL", 5.0));
        FollowStats.Income all = FollowStats.incomeIn(rows, 0, 0);
        check("income realized", 85.5, round(all.realized));
        check("income commission", -1.5, round(all.commission));
        check("income funding", -0.2, round(all.funding));
        check("income other", 100.0, round(all.other));
        check("income net", 83.8, round(all.net()));
        check("income events", 3, all.events);
        check("income wins", 2, all.wins);
        check("income losses", 1, all.losses);
        FollowStats.Income first = FollowStats.incomeIn(rows, 1200, 1750);
        check("window realized", -40.0, round(first.realized));
        check("window net", -41.7, round(first.net()));
    }

    private static void formatting() {
        check("signed plus", "+$12.35", FollowStats.signedMoney(12.345));
        check("signed minus", "-$5.10", FollowStats.signedMoney(-5.104));
        check("signed zero", "$0.00", FollowStats.signedMoney(0.001));
        check("plain", "$12.34", FollowStats.plainMoney(12.34));
    }

    private static JSONObject row(long time, String type, double income) throws Exception {
        return new JSONObject().put("time", time).put("incomeType", type).put("income", income);
    }

    private static FollowLedger.Entry entry(long at, String label, String symbol, String side,
            String positionSide, double qty, double price, String executed, String orderId) {
        FollowLedger.Entry e = new FollowLedger.Entry();
        e.at = at;
        e.label = label;
        e.symbol = symbol;
        e.side = side;
        e.positionSide = positionSide;
        e.qty = trim(qty);
        e.executedQty = trim(qty);
        e.price = price;
        e.avgPrice = trim(price);
        e.notional = qty * price;
        e.orderId = orderId;
        e.mode = "live";
        e.source = "auto";
        e.env = "demo";
        e.status = FollowLedger.statusOf(e);
        return e;
    }

    private static String trim(double value) {
        return String.valueOf(value);
    }

    private static double round(double value) {
        return Math.round(value * 1_000_000.0) / 1_000_000.0;
    }

    private static void check(String name, double expected, double actual) {
        checks++;
        if (Math.abs(expected - actual) > 0.00001) {
            throw new AssertionError(name + ": expected " + expected + " but was " + actual);
        }
    }

    private static void check(String name, int expected, int actual) {
        checks++;
        if (expected != actual) {
            throw new AssertionError(name + ": expected " + expected + " but was " + actual);
        }
    }

    private static void check(String name, String expected, String actual) {
        checks++;
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(name + ": expected " + expected + " but was " + actual);
        }
    }
}
