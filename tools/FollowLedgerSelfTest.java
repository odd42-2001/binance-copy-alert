package com.April.binancecopyalert;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** FollowLedger 纯逻辑自测：状态判定、汇总、落盘/读取/清空、400 条上限。 */
public final class FollowLedgerSelfTest {
    private static int checks;

    public static void main(String[] args) throws Exception {
        status();
        summary();
        roundTrip();
        environments();
        cap();
        brokenFile();
        System.out.println("FollowLedgerSelfTest: " + checks + " checks passed");
    }

    private static void status() {
        FollowLedger.Entry e = new FollowLedger.Entry();
        e.mode = "live"; e.qty = "1"; e.orderId = "123";
        check("success", FollowLedger.STATUS_SUCCESS, FollowLedger.statusOf(e));
        e = new FollowLedger.Entry(); e.mode = "live"; e.qty = "1"; e.error = "下单被拒绝但原因未知";
        check("failed", FollowLedger.STATUS_FAILED, FollowLedger.statusOf(e));
        e = new FollowLedger.Entry(); e.mode = "live"; e.qty = "1"; e.error = "余额不足：这笔约需保证金 31.1U";
        check("skip insufficient balance", FollowLedger.STATUS_SKIPPED, FollowLedger.statusOf(e));
        e = new FollowLedger.Entry(); e.mode = "live"; e.qty = "1"; e.error = "模拟交易没有 CLUSDT 这个交易对，模拟账户下不了这一单";
        check("skip demo symbol", FollowLedger.STATUS_SKIPPED, FollowLedger.statusOf(e));
        e = new FollowLedger.Entry(); e.mode = "live"; e.qty = "1"; e.error = "HTTP 4xx Please sign TradFi-Perps agreement contract fapi.（-4411）";
        check("skip tradfi agreement", FollowLedger.STATUS_SKIPPED, FollowLedger.statusOf(e));
        e = new FollowLedger.Entry(); e.mode = "live"; e.qty = "1"; e.error = "设置 104× 杠杆失败：HTTP 4xx 杠杆倍数不被接受（-4028）";
        check("skip leverage rejected", FollowLedger.STATUS_SKIPPED, FollowLedger.statusOf(e));
        check("brief tradfi", "未签 TradFi 协议 -4411", FollowLedger.briefError("HTTP 4xx Please sign TradFi-Perps agreement contract fapi.（-4411）"));
        check("brief demo symbol", "模拟交易没有这个交易对", FollowLedger.briefError("模拟交易没有 CLUSDT 这个交易对，模拟账户下不了这一单；可切换真实盘"));
        check("brief leverage", "杠杆倍数不被接受 -4028", FollowLedger.briefError("设置 104× 杠杆失败：HTTP 4xx 杠杆倍数不被接受（-4028）"));
        e = new FollowLedger.Entry(); e.mode = "live"; e.error = "cooldown";
        check("skip cooldown", FollowLedger.STATUS_SKIPPED, FollowLedger.statusOf(e));
        e = new FollowLedger.Entry(); e.mode = "live"; e.error = "no-price";
        check("skip no-price", FollowLedger.STATUS_SKIPPED, FollowLedger.statusOf(e));
        e = new FollowLedger.Entry(); e.mode = "live"; e.qty = "1"; e.error = "over-order-limit";
        check("skip over order", FollowLedger.STATUS_SKIPPED, FollowLedger.statusOf(e));
        e = new FollowLedger.Entry(); e.mode = "live"; e.qty = "1"; e.error = "over-total-limit";
        check("skip over total", FollowLedger.STATUS_SKIPPED, FollowLedger.statusOf(e));
        e = new FollowLedger.Entry(); e.mode = "shadow"; e.qty = "1";
        check("shadow", FollowLedger.STATUS_SHADOW, FollowLedger.statusOf(e));
        e = new FollowLedger.Entry(); e.mode = "preview"; e.qty = "1";
        check("preview", FollowLedger.STATUS_PREVIEW, FollowLedger.statusOf(e));
        e = new FollowLedger.Entry(); e.mode = "preview"; e.error = "no-price";
        check("preview no qty is skip", FollowLedger.STATUS_SKIPPED, FollowLedger.statusOf(e));
        e = new FollowLedger.Entry(); e.mode = "live"; e.qty = "1";
        check("no id is failed", FollowLedger.STATUS_FAILED, FollowLedger.statusOf(e));
        e = new FollowLedger.Entry(); e.mode = "live"; e.qty = "1"; e.orderId = "0";
        check("zero id is failed", FollowLedger.STATUS_FAILED, FollowLedger.statusOf(e));
    }

    private static void summary() {
        List<FollowLedger.Entry> list = new ArrayList<>();
        list.add(entry("success", 10, 12.5));
        list.add(entry("success", 10, 7.5));
        list.add(entry("failed", 0, 0));
        list.add(entry("skipped", 0, 0));
        list.add(entry("shadow", 30, 0));
        list.add(entry("preview", 20, 0));
        for (int i = 0; i < list.size(); i++) list.get(i).at = 10001 + i;
        FollowLedger.Summary summary = FollowLedger.summarize(list);
        check("summary success", "2", String.valueOf(summary.success));
        check("summary failed", "1", String.valueOf(summary.failed));
        check("summary skipped", "1", String.valueOf(summary.skipped));
        check("summary shadow", "1", String.valueOf(summary.shadow));
        check("summary preview", "1", String.valueOf(summary.preview));
        check("summary total", "6", String.valueOf(summary.total()));
        check("live notional", "20.0", String.valueOf(summary.liveNotional));
        check("plan notional", "50.0", String.valueOf(summary.planNotional));
        check("latest", "10006", String.valueOf(summary.latestAt));
    }

    private static void roundTrip() throws Exception {
        File dir = temp();
        FollowLedger.Entry first = new FollowLedger.Entry();
        first.at = 10001; first.identity = "a"; first.label = "甲"; first.source = "auto";
        first.mode = "live"; first.symbol = "BTCUSDT"; first.side = "BUY"; first.qty = "0.01";
        first.price = 50000; first.notional = 500; first.orderId = "9988";
        first.exchangeStatus = "FILLED"; first.executedQty = "0.01"; first.avgPrice = "50010";
        first.env = "demo";
        FollowLedger.Entry second = new FollowLedger.Entry();
        second.at = 10002; second.identity = "b"; second.label = "乙"; second.source = "manual";
        second.mode = "shadow"; second.symbol = "ETHUSDT"; second.side = "SELL"; second.qty = "0.2";
        second.price = 3000; second.notional = 600; second.shadow = true;
        List<FollowLedger.Entry> add = new ArrayList<>();
        add.add(first); add.add(second);
        FollowLedger.append(dir, add);
        List<FollowLedger.Entry> loaded = FollowLedger.load(dir);
        check("roundtrip size", "2", String.valueOf(loaded.size()));
        check("roundtrip newest first", "ETHUSDT", loaded.get(0).symbol);
        check("roundtrip symbol", "BTCUSDT", loaded.get(1).symbol);
        check("roundtrip status", "FILLED", loaded.get(1).exchangeStatus);
        check("roundtrip notional", "500.0", String.valueOf(loaded.get(1).notional));
        check("roundtrip env", "demo", loaded.get(1).env);
        check("roundtrip env label", "模拟交易", FollowLedger.envLabel(loaded.get(1)));
        FollowLedger.clear(dir);
        check("clear size", "0", String.valueOf(FollowLedger.load(dir).size()));
        delete(dir);
    }

    private static void environments() throws Exception {
        File dir = temp();
        File file = new File(dir, "follow-ledger.json");
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(("{\"version\":1,\"entries\":[{\"at\":1,\"symbol\":\"OLD\",\"mode\":\"live\","
                + "\"qty\":\"1\",\"orderId\":\"9\",\"testnet\":true}]}").getBytes(StandardCharsets.UTF_8));
        }
        List<FollowLedger.Entry> loaded = FollowLedger.load(dir);
        check("legacy env size", "1", String.valueOf(loaded.size()));
        check("legacy env testnet", "1", String.valueOf(FollowLedger.envOf(loaded.get(0))));
        check("legacy env label", "测试网", FollowLedger.envLabel(loaded.get(0)));
        delete(dir);
    }

    private static void cap() throws Exception {
        File dir = temp();
        List<FollowLedger.Entry> batch = new ArrayList<>();
        for (int i = 0; i < 450; i++) {
            FollowLedger.Entry e = new FollowLedger.Entry();
            e.at = 20000 + i; e.identity = "x"; e.mode = "shadow"; e.symbol = "S" + i;
            e.qty = "1"; e.notional = 1; e.shadow = true;
            batch.add(e);
        }
        FollowLedger.append(dir, batch);
        List<FollowLedger.Entry> loaded = FollowLedger.load(dir);
        check("cap size", "400", String.valueOf(loaded.size()));
        check("cap keeps first new", "S449", loaded.get(0).symbol);
        check("cap drops oldest", "S50", loaded.get(399).symbol);
        delete(dir);
    }

    private static void brokenFile() throws Exception {
        File dir = temp();
        File file = new File(dir, "follow-ledger.json");
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write("{broken".getBytes(StandardCharsets.UTF_8));
        }
        check("broken empty", "0", String.valueOf(FollowLedger.load(dir).size()));
        delete(dir);
    }

    private static FollowLedger.Entry entry(String status, double notional, double unused) {
        FollowLedger.Entry e = new FollowLedger.Entry();
        e.mode = "live";
        e.qty = "1";
        if ("success".equals(status)) { e.orderId = "1"; e.notional = notional; }
        else if ("failed".equals(status)) e.error = "x";
        else if ("skipped".equals(status)) e.error = "cooldown";
        else if ("shadow".equals(status)) { e.mode = "shadow"; e.shadow = true; e.notional = notional; }
        else if ("preview".equals(status)) { e.mode = "preview"; e.notional = notional; }
        return e;
    }

    private static File temp() throws Exception {
        File dir = File.createTempFile("follow-ledger-test", "");
        if (!dir.delete() || !dir.mkdirs()) throw new IllegalStateException("cannot create temp dir");
        return dir;
    }

    private static void delete(File dir) {
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) f.delete();
        dir.delete();
    }

    private static void check(String name, String expected, String actual) {
        checks++;
        if (!expected.equals(actual)) {
            throw new AssertionError(name + ": expected " + expected + " but was " + actual);
        }
    }
}
