package com.April.binancecopyalert;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** 本机成交档案的离线检查：去重、累积、不随 24 小时窗口丢弃、坏文件不炸。 */
public final class TradeArchiveSelfTest {
    private static int checks;

    public static void main(String[] args) throws Exception {
        File root = new File(System.getProperty("java.io.tmpdir"), "bca-archive-" + System.nanoTime());
        try {
            emptyArchive(root);
            firstMergeWrites(root);
            windowDoesNotExpire(root);
            dedupeAndGrow(root);
            repeatMergeIsQuiet(root);
            identityIsolation(root);
            brokenFile(root);
            truncatedFlag(root);
        } finally {
            clean(root);
        }
        System.out.println("TradeArchiveSelfTest: " + checks + " checks passed");
    }

    private static void emptyArchive(File root) {
        File dir = new File(root, "empty");
        require(TradeArchive.load(dir, "portfolio:1").isEmpty(), "missing archive loads as empty");
        require(!TradeArchive.file(dir, "portfolio:1").exists(), "loading never creates the file");
    }

    private static void firstMergeWrites(File root) {
        File dir = new File(root, "first");
        List<TradeHistorySupport.Trade> fresh = new ArrayList<>();
        fresh.add(trade("ETHUSDT:order:1", "ETHUSDT", "开仓多头", "1", "100", 2000L, "0"));
        fresh.add(trade("BTCUSDT:order:2", "BTCUSDT", "平仓空头", "2", "90000", 1000L, "5"));
        List<TradeHistorySupport.Trade> merged = TradeArchive.merge(dir, "portfolio:1", fresh);
        require(merged.size() == 2, "first merge keeps both trades");
        require(merged.get(0).time == 2000L, "newest trade comes first");
        require(TradeArchive.file(dir, "portfolio:1").isFile(), "archive file is written");
        require(!new File(TradeArchive.file(dir, "portfolio:1").getAbsolutePath() + ".tmp").exists(),
            "no temporary file is left behind");
        require(TradeArchive.load(dir, "portfolio:1").size() == 2, "archive is readable after write");
    }

    /** 窗口滚过去之后旧成交仍然在，正是本机档案的意义。 */
    private static void windowDoesNotExpire(File root) {
        File dir = new File(root, "window");
        long longAgo = 1_600_000_000_000L; // 远早于任何 24 小时窗口
        TradeArchive.merge(dir, "portfolio:2", list(trade("OLDUSDT:order:1", "OLDUSDT", "平仓多头", "3", "10", longAgo, "1")));
        TradeArchive.merge(dir, "portfolio:2",
            list(trade("NEWUSDT:order:2", "NEWUSDT", "开仓多头", "1", "20", System.currentTimeMillis(), "0")));
        List<TradeHistorySupport.Trade> all = TradeArchive.load(dir, "portfolio:2");
        require(all.size() == 2, "an old trade survives later merges");
        require("OLDUSDT".equals(all.get(1).symbol), "the old trade is kept at its place");
    }

    private static void dedupeAndGrow(File root) {
        File dir = new File(root, "dedupe");
        String key = "SOXLUSDT:order:9";
        TradeArchive.merge(dir, "portfolio:3", list(trade(key, "SOXLUSDT", "开仓多头", "10", "35", 1000L, "0")));
        TradeArchive.merge(dir, "portfolio:3", list(trade(key, "SOXLUSDT", "开仓多头", "12", "35", 1000L, "0")));
        List<TradeHistorySupport.Trade> all = TradeArchive.load(dir, "portfolio:3");
        require(all.size() == 1, "the same order key is stored once");
        require("12".equals(all.get(0).qty), "the larger executed quantity wins");
        TradeArchive.merge(dir, "portfolio:3", list(trade(key, "SOXLUSDT", "开仓多头", "8", "35", 1000L, "0")));
        require("12".equals(TradeArchive.load(dir, "portfolio:3").get(0).qty),
            "a stale smaller quantity never rolls the archive back");
    }

    private static void repeatMergeIsQuiet(File root) throws Exception {
        File dir = new File(root, "quiet");
        List<TradeHistorySupport.Trade> fresh =
            list(trade("ADAUSDT:order:5", "ADAUSDT", "平仓多头", "5", "2", 3000L, "7"));
        TradeArchive.merge(dir, "portfolio:4", fresh);
        long before = TradeArchive.file(dir, "portfolio:4").lastModified();
        Thread.sleep(30);
        TradeArchive.merge(dir, "portfolio:4", fresh);
        require(before == TradeArchive.file(dir, "portfolio:4").lastModified(),
            "merging identical data does not rewrite the file");
    }

    private static void identityIsolation(File root) {
        File dir = new File(root, "identity");
        TradeArchive.merge(dir, "portfolio:5", list(trade("XRPUSDT:order:1", "XRPUSDT", "开仓空头", "1", "1", 1000L, "0")));
        TradeArchive.merge(dir, "portfolio:6", list(trade("DOGEUSDT:order:1", "DOGEUSDT", "开仓空头", "1", "1", 2000L, "0")));
        require(TradeArchive.load(dir, "portfolio:5").size() == 1, "each copy-trader keeps its own file");
        require("XRPUSDT".equals(TradeArchive.load(dir, "portfolio:5").get(0).symbol),
            "one archive never bleeds into another");
    }

    private static void brokenFile(File root) throws Exception {
        File dir = new File(root, "broken");
        File target = TradeArchive.file(dir, "portfolio:7");
        dir.mkdirs();
        FileOutputStream out = new FileOutputStream(target);
        try {
            out.write("{ this is not json".getBytes("UTF-8"));
        } finally {
            out.close();
        }
        require(TradeArchive.load(dir, "portfolio:7").isEmpty(), "a corrupted archive reads as empty, not as a crash");
        List<TradeHistorySupport.Trade> merged =
            TradeArchive.merge(dir, "portfolio:7", list(trade("BNBUSDT:order:1", "BNBUSDT", "开仓多头", "1", "1", 5000L, "0")));
        require(merged.size() == 1, "a corrupted archive can be rebuilt");
    }

    private static void truncatedFlag(File root) throws Exception {
        File dir = new File(root, "capped");
        File target = TradeArchive.file(dir, "portfolio:8");
        dir.mkdirs();
        FileOutputStream out = new FileOutputStream(target);
        try {
            out.write("{\"version\":1,\"truncated\":true,\"trades\":[]}".getBytes("UTF-8"));
        } finally {
            out.close();
        }
        require(TradeArchive.truncated(dir, "portfolio:8"), "the truncation flag is read back");
        require(!TradeArchive.truncated(dir, "portfolio:9"), "a missing archive is never marked truncated");
    }

    private static List<TradeHistorySupport.Trade> list(TradeHistorySupport.Trade trade) {
        List<TradeHistorySupport.Trade> trades = new ArrayList<>();
        trades.add(trade);
        return trades;
    }

    private static TradeHistorySupport.Trade trade(String key, String symbol, String action, String qty,
            String price, long time, String pnl) {
        return TradeHistorySupport.Trade.fixture(key, symbol, action, qty, price, time, pnl);
    }

    private static void clean(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) for (File child : children) clean(child);
        file.delete();
    }

    private static void require(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
