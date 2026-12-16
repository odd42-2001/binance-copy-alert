package com.April.binancecopyalert;

import java.util.ArrayList;
import java.util.List;

/** Offline checks for the per-symbol open/close grouping. */
public final class RoundBookSelfTest {
    private static int checks;

    public static void main(String[] args) {
        simpleRound();
        weightedOpen();
        partialClose();
        orphanClose();
        stillOpen();
        bothSides();
        matchedQuantity();
        oversizedClose();
        pnlSplitAcrossRounds();
        separateRounds();
        ordering();
        System.out.println("RoundBookSelfTest: " + checks + " checks passed");
    }

    private static void simpleRound() {
        List<TradeHistorySupport.Trade> trades = new ArrayList<>();
        trades.add(trade("SOXLUSDT", "开仓多头", "10", "100", 1000L, "0"));
        trades.add(trade("SOXLUSDT", "平仓多头", "10", "110", 2000L, "100"));
        List<RoundBook.Round> rounds = RoundBook.compute(trades);
        require(rounds.size() == 1, "one open and one close make one card");
        RoundBook.Round round = rounds.get(0);
        require("SOXLUSDT".equals(round.symbol) && round.side == 1, "symbol and long side");
        require(round.status == RoundBook.Round.CLOSED, "fully closed");
        require(round.openTime == 1000L && round.closeTime == 2000L, "both timestamps kept");
        require(round.openAvg == 100 && round.closeAvg == 110, "prices kept");
        require(round.pnl == 100 && round.pnlKnown, "realized pnl kept");
        require(round.heldMillis() == 1000L, "holding time is open to close");
        require(round.remaining() == 0, "nothing left over");
    }

    private static void weightedOpen() {
        List<TradeHistorySupport.Trade> trades = new ArrayList<>();
        trades.add(trade("BTCUSDT", "开仓多头", "1", "100", 1000L, "0"));
        trades.add(trade("BTCUSDT", "开仓多头", "3", "200", 2000L, "0"));
        trades.add(trade("BTCUSDT", "平仓多头", "4", "200", 3000L, "300"));
        List<RoundBook.Round> rounds = RoundBook.compute(trades);
        require(rounds.size() == 1, "two opens merge into the same card");
        RoundBook.Round round = rounds.get(0);
        require(round.openOrders == 2, "two opening orders counted");
        require(round.openQty == 4, "opening quantity sums up");
        require(Math.abs(round.openAvg - 175) < 1e-9, "average is quantity weighted");
        require(round.openTime == 1000L, "card starts at the first opening");
    }

    private static void partialClose() {
        List<TradeHistorySupport.Trade> trades = new ArrayList<>();
        trades.add(trade("XAUUSDT", "开仓空头", "10", "100", 1000L, "0"));
        trades.add(trade("XAUUSDT", "平仓空头", "4", "90", 2000L, "40"));
        List<RoundBook.Round> rounds = RoundBook.compute(trades);
        require(rounds.size() == 1, "a partial close stays on one card with its opening");
        RoundBook.Round round = rounds.get(0);
        require(round.status == RoundBook.Round.PARTIAL, "partial close status");
        require(round.openQty == 10 && round.closeQty == 4, "both sides keep their own quantity");
        require(round.remaining() == 6, "remaining quantity is derived");
        require(round.pnl == 40 && round.pnlKnown, "realized pnl of the closed part");
        require(round.side == -1, "short side");
    }

    private static void orphanClose() {
        List<TradeHistorySupport.Trade> trades = new ArrayList<>();
        trades.add(trade("BTCUSDT", "平仓空头", "5", "49000", 5000L, "123"));
        RoundBook.Round round = RoundBook.compute(trades).get(0);
        require(round.status == RoundBook.Round.EXTERNAL, "close without an opening is external");
        require(!round.hasOpen() && round.openTime == 0, "no opening is invented");
        require(round.closeTime == 5000L && round.closeQty == 5, "close side is kept");
        require(round.heldMillis() == 0, "unknown holding time is never invented");
    }

    private static void stillOpen() {
        List<TradeHistorySupport.Trade> trades = new ArrayList<>();
        trades.add(trade("SOLUSDT", "开仓空头", "4", "50", 1000L, "0"));
        trades.add(trade("SOLUSDT", "开仓空头", "1", "60", 2000L, "0"));
        List<RoundBook.Round> rounds = RoundBook.compute(trades);
        require(rounds.size() == 1, "repeated openings merge into one card");
        RoundBook.Round round = rounds.get(0);
        require(round.status == RoundBook.Round.OPEN, "no close means still open");
        require(round.openQty == 5 && round.openOrders == 2, "all openings counted");
        require(Math.abs(round.openAvg - 52) < 1e-9, "merged average");
        require(round.side == -1, "short side");
    }

    private static void bothSides() {
        List<TradeHistorySupport.Trade> trades = new ArrayList<>();
        trades.add(trade("SOXLUSDT", "开仓多头", "1", "10", 1000L, "0"));
        trades.add(trade("SOXLUSDT", "开仓空头", "1", "11", 2000L, "0"));
        List<RoundBook.Round> rounds = RoundBook.compute(trades);
        require(rounds.size() == 2, "long and short of one symbol stay apart");
        require(rounds.get(0).side != rounds.get(1).side, "the two cards differ by side");
    }

    private static void ordering() {
        List<TradeHistorySupport.Trade> trades = new ArrayList<>();
        trades.add(trade("AUSDT", "开仓多头", "1", "10", 1000L, "0"));
        trades.add(trade("AUSDT", "平仓多头", "1", "11", 2000L, "1"));
        trades.add(trade("BUSDT", "开仓多头", "1", "10", 3000L, "0"));
        trades.add(trade("BUSDT", "平仓多头", "1", "11", 4000L, "1"));
        trades.add(trade("CUSDT", "开仓多头", "1", "10", 9000L, "0"));
        List<RoundBook.Round> rounds = RoundBook.compute(trades);
        require(rounds.get(0).symbol.equals("CUSDT"), "still-open card sorts by its opening time");
        require(rounds.get(1).symbol.equals("BUSDT"), "newest close first");
        require(rounds.get(2).symbol.equals("AUSDT"), "oldest close last");
        List<TradeHistorySupport.Trade> undisclosed = new ArrayList<>();
        undisclosed.add(trade("ETHUSDT", "买入（方向未公开）", "1", "10", 5000L, ""));
        RoundBook.Round round = RoundBook.compute(undisclosed).get(0);
        require(round.side == 0 && round.status == RoundBook.Round.SINGLE,
            "undisclosed direction never invents a side");
    }

    /** 两笔开仓、两笔平仓，数量对得上就是全部平完。 */
    private static void matchedQuantity() {
        List<TradeHistorySupport.Trade> trades = new ArrayList<>();
        trades.add(trade("SOXLUSDT", "开仓多头", "19000.5", "35.2", 1000L, "0"));
        trades.add(trade("SOXLUSDT", "开仓多头", "19526.89", "34.9", 2000L, "0"));
        trades.add(trade("SOXLUSDT", "平仓多头", "19000.5", "34.2", 3000L, "-450"));
        trades.add(trade("SOXLUSDT", "平仓多头", "19526.89", "34.1", 4000L, "-460"));
        List<RoundBook.Round> rounds = RoundBook.compute(trades);
        require(rounds.size() == 1, "two opens and two closes stay on one card");
        RoundBook.Round round = rounds.get(0);
        require(round.openOrders == 2 && round.closeOrders == 2, "both legs count two orders");
        require(round.status == RoundBook.Round.CLOSED, "matching quantity means fully closed");
        require(round.matched(), "matching quantity is reported as matched");
        require(round.remaining() == 0, "matched round leaves nothing behind");
        require(Math.abs(round.pnl + 910) < 1e-9, "both closing pnls are summed");
    }

    private static void separateRounds() {
        List<TradeHistorySupport.Trade> t = new ArrayList<>();
        t.add(trade("SOXLUSDT","开仓空头","17476.16","31.45172",1000L,"0"));
        t.add(trade("SOXLUSDT","平仓空头","17476.16","31.34",960000L,"1952.42539971"));
        t.add(trade("SOXLUSDT","开仓空头","37577.24","31.57",960001L,"0"));
        List<RoundBook.Round> r = RoundBook.compute(t);
        require(r.size()==2 && r.get(1).matched() && r.get(1).pnl==1952.42539971,"close then reopen");
        require(r.get(0).fills.size()==1 && r.get(1).fills.size()==2,"reopen isolated details");
        require(r.get(0).remaining()==37577.24 && !r.get(0).hasClose(),"new position");
        t.clear();
        t.add(trade("ANTUSDT","开仓空头","3721.99","117.7952462",1797001522559L,"0"));
        t.add(trade("ANTUSDT","开仓空头","3596.56","117.9093301",1797001517490L,"0"));
        t.add(trade("ANTUSDT","开仓空头","4355.4","114.6720116",1796999902928L,"0"));
        t.add(trade("ANTUSDT","开仓空头","4342.53","114.9736894",1796999893329L,"0"));
        t.add(trade("ANTUSDT","开仓空头","4334.25","115.2368895",1796999875273L,"0"));
        t.add(trade("ANTUSDT","开仓空头","4337.64","115.2872187",1796999838551L,"0"));
        r=RoundBook.compute(t);
        require(r.get(0).fills.size()==6 && r.get(0).fills.get(0).trade.time < r.get(0).fills.get(5).trade.time,"ANT detail order");
        require(r.size()==1 && r.get(0).openOrders==6 && r.get(0).status==RoundBook.Round.OPEN,"ANT six opens one position");
        require(Math.abs(r.get(0).remaining()-24688.37)<1e-8 && Math.abs(r.get(0).openAvg-115.87479542223561)<1e-8,"ANT weighted average");
    }
    private static void pnlSplitAcrossRounds() {
        List<TradeHistorySupport.Trade> t = new ArrayList<>();
        t.add(trade("BTCUSDT","开仓多头","100","10",1000L,"0"));
        t.add(trade("BTCUSDT","平仓多头","50","11",2000L,"50"));
        t.add(trade("BTCUSDT","开仓多头","200","12",90000000L,"0"));
        List<RoundBook.Round> r=RoundBook.compute(t);
        require(r.size()==1 && r.get(0).remaining()==250 && r.get(0).openAvg==11.6,"partial then add uses remaining cost");
        t.add(trade("BTCUSDT","平仓多头","250","11",91000000L,"-150"));
        r=RoundBook.compute(t);
        require(r.size()==1 && r.get(0).matched() && r.get(0).pnl==-100,"single round total pnl");
    }

    private static void oversizedClose() {
        List<TradeHistorySupport.Trade> trades = new ArrayList<>();
        trades.add(trade("ETHUSDT", "开仓空头", "2", "100", 1000L, "0"));
        trades.add(trade("ETHUSDT", "平仓空头", "3", "90", 2000L, "30"));
        List<RoundBook.Round> rounds = RoundBook.compute(trades);
        require(rounds.size() == 2, "oversized close splits into covered and orphan parts");
        RoundBook.Round covered = null;
        RoundBook.Round orphan = null;
        for (RoundBook.Round round : rounds) {
            if (round.status == RoundBook.Round.EXTERNAL) orphan = round;
            else covered = round;
        }
        require(covered != null && covered.status == RoundBook.Round.CLOSED, "covered part is fully closed");
        require(covered.matched() && Math.abs(covered.closeQty - 2) < 1e-9, "covered part matches the open quantity");
        require(orphan != null && Math.abs(orphan.closeQty - 1) < 1e-9, "extra quantity has no opening");
    }

    private static TradeHistorySupport.Trade trade(String symbol, String action, String qty, String price,
            long time, String pnl) {
        return TradeHistorySupport.Trade.fixture(symbol + ":" + time, symbol, action, qty, price, time, pnl);
    }

    private static void require(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
