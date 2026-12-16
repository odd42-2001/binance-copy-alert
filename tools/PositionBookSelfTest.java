package com.April.binancecopyalert;

import java.util.ArrayList;
import java.util.List;

/** Offline checks for the derived position book. */
public final class PositionBookSelfTest {
    private static int checks;

    public static void main(String[] args) {
        legs();
        build();
        undeclared();
        System.out.println("PositionBookSelfTest: " + checks + " checks passed");
    }

    private static void legs() {
        require(PositionBook.side("开多") == 1, "开多 is long");
        require(PositionBook.side("平多") == 1, "平多 is long");
        require(PositionBook.side("开空") == -1, "开空 is short");
        require(PositionBook.side("平空") == -1, "平空 is short");
        require(PositionBook.side("多向成交（开平未公开）") == 1, "long side is known");
        require(PositionBook.side("买入（开平未公开）") == 0, "undisclosed buy has no side");
        require(PositionBook.opening("开多") && !PositionBook.opening("平多"), "open and close differ");
    }

    private static void build() {
        List<TradeHistorySupport.Trade> trades = new ArrayList<>();
        trades.add(trade("BTCUSDT", "开多", "2", "100", 1000L));
        trades.add(trade("BTCUSDT", "开多", "1", "160", 2000L));
        PositionBook.Snapshot snapshot = PositionBook.compute(trades);
        require(snapshot.positions.size() == 1, "one symbol");
        PositionBook.Position position = snapshot.positions.get(0);
        require("3".equals(PositionBook.format(position.longQty)), "long quantity accumulates");
        require("120".equals(PositionBook.format(position.longAvg())), "average is cost weighted");
        trades.add(trade("BTCUSDT", "平多", "1", "200", 3000L));
        snapshot = PositionBook.compute(trades);
        position = snapshot.positions.get(0);
        require("2".equals(PositionBook.format(position.longQty)), "close reduces quantity");
        require("120".equals(PositionBook.format(position.longAvg())), "closing keeps average");
        trades.add(trade("BTCUSDT", "平多", "5", "200", 4000L));
        snapshot = PositionBook.compute(trades);
        require(snapshot.positions.isEmpty(), "over-close flattens instead of going negative");
    }

    private static void undeclared() {
        List<TradeHistorySupport.Trade> trades = new ArrayList<>();
        trades.add(trade("ETHUSDT", "买入（开平未公开）", "1", "10", 1000L));
        trades.add(trade("ETHUSDT", "卖出（开平未公开）", "1", "11", 2000L));
        PositionBook.Snapshot snapshot = PositionBook.compute(trades);
        require(snapshot.positions.isEmpty(), "undisclosed sides never invent positions");
        require(snapshot.unknownLegs == 2, "undisclosed legs are counted");
        List<TradeHistorySupport.Trade> shortOnly = new ArrayList<>();
        shortOnly.add(trade("SOLUSDT", "开空", "4", "50", 1000L));
        PositionBook.Position position = PositionBook.compute(shortOnly).positions.get(0);
        require("4".equals(PositionBook.format(position.shortQty)), "short quantity");
        require("50".equals(PositionBook.format(position.shortAvg())), "short average");
    }

    private static TradeHistorySupport.Trade trade(String symbol, String action, String qty, String price, long time) {
        return TradeHistorySupport.Trade.fixture(symbol + ":" + time, symbol, action, qty, price, time);
    }

    private static void require(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
