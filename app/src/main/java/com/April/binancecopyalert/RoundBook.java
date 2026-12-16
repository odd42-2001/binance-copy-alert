package com.April.binancecopyalert;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 按账户内品种和方向归并，归零后才开始下一组，让开仓和平仓在同一张卡里首尾呼应。
 * 公开成交只给 symbol / positionSide / side / executedQty / avgPrice / totalPnl，
 * 这里只做展示用的归并，不冒充交易所的持仓记录。
 */
final class RoundBook {
    private RoundBook() {}

    static final class Fill {
        final TradeHistorySupport.Trade trade;
        final double qty;
        Fill(TradeHistorySupport.Trade t, double q) { trade=t; qty=q; }
    }
    static final class Round {
        final List<Fill> fills=new ArrayList<>();
        /** 全部平完。 */
        static final int CLOSED = 0;
        /** 平了一部分，还有剩余仓位。 */
        static final int PARTIAL = 1;
        /** 只开了仓，还没平。 */
        static final int OPEN = 2;
        /** 只有平仓，开仓在 24 小时窗口之外。 */
        static final int EXTERNAL = 3;
        /** 方向未公开的单笔成交，无法判断开平。 */
        static final int SINGLE = 4;

        final String symbol;
        final int side;           // 1 多头 / -1 空头 / 0 未公开
        final int status;
        final long openTime;      // 0 = 窗口内没有开仓；多笔时取第一笔
        final double openQty;     // 窗口内的开仓总量
        final double openAvg;
        final int openOrders;
        final long closeTime;     // 0 = 没有平仓；多笔时取最后一笔
        final double closeQty;
        final double closeAvg;
        final int closeOrders;
        final double pnl;         // 所有平仓单的已实现盈亏之和
        final boolean pnlKnown;
        /** 杠杆倍数：只有官方 position-history 记录带这个字段，用成交明细推出来的组一律 0（未知）。 */
        final int leverage;
        /** 官方 roi：收益 ÷ 保证金，已含杠杆；0 表示接口没给（成交明细推出来的组）。 */
        final double roi;

        Round(String symbol, int side, int status, long openTime, double openQty, double openAvg, int openOrders,
              long closeTime, double closeQty, double closeAvg, int closeOrders, double pnl, boolean pnlKnown) {
            this(symbol, side, status, openTime, openQty, openAvg, openOrders,
                closeTime, closeQty, closeAvg, closeOrders, pnl, pnlKnown, 0, 0);
        }

        Round(String symbol, int side, int status, long openTime, double openQty, double openAvg, int openOrders,
              long closeTime, double closeQty, double closeAvg, int closeOrders, double pnl, boolean pnlKnown,
              int leverage, double roi) {
            this.leverage = Math.max(0, leverage);
            this.roi = roi;
            this.symbol = symbol;
            this.side = side;
            this.status = status;
            this.openTime = openTime;
            this.openQty = openQty;
            this.openAvg = openAvg;
            this.openOrders = openOrders;
            this.closeTime = closeTime;
            this.closeQty = closeQty;
            this.closeAvg = closeAvg;
            this.closeOrders = closeOrders;
            this.pnl = pnl;
            this.pnlKnown = pnlKnown;
        }


        boolean hasOpen() { return openOrders > 0; }

        boolean hasClose() { return closeOrders > 0; }

        /** 还留在仓里的数量；窗口外开仓时为 0。 */
        double remaining() { return Math.max(0, openQty - closeQty); }

        /**
         * 展示用平仓量：判定为已全部平仓时，成交明细偶尔比持仓页少一小截（订单快照的中途值），
         * 这时按开仓量显示——它就是币安持仓页那栏「已平仓量」。
         */
        double shownCloseQty() {
            if (status == CLOSED && openOrders > 0 && closeQty < openQty) return openQty;
            return closeQty;
        }

        /** 窗口内的开仓量与平仓量对得上，就可以断言这批仓位已经全部平完。 */
        boolean matched() {
            return openOrders > 0 && closeOrders > 0 && sameQuantity(openQty, closeQty);
        }

        /** 有平仓的用最后一次平仓时间排序，没有的用开仓时间；最近的排前面。 */
        long lastAction() { return closeTime > 0 ? closeTime : openTime; }

        /** 从第一笔开仓到最后一次平仓的持有时间。 */
        long heldMillis() {
            if (openTime <= 0 || closeTime <= 0) return 0;
            return Math.max(0, closeTime - openTime);
        }
    }

    private static final class Lot {
        final String symbol;
        final int side;
        long openTime;
        final List<Fill> fills=new ArrayList<>();
        double entryAvg;
        long closeTime;
        long firstCloseTime;
        double openQty;
        double openCost;
        double closeQty;
        double closeCost;
        double pnl;
        int openOrders;
        int closeOrders;
        boolean pnlKnown;

        Lot(String symbol, int side) {
            this.symbol = symbol;
            this.side = side;
        }

        double remaining() { return Math.max(0, openQty - closeQty); }

        boolean done() { return openQty > 0 && remaining() <= tolerance(openQty); }

        /**
         * 币安持仓页按持仓系统统计「已平仓量」，成交明细里的订单偶尔是抓取当时的中途快照
         * （executedQty 还没更新到最终值），合计会比开仓少一小截。缺口 ≤ 5% 且所有平仓都在
         * 一次连续清仓里完成（首末平仓 ≤ 5 分钟）时按「已全部平仓」处理；真正的分批减仓
         * 缺口远大于此，平仓也会拉开更长时间。
         */
        boolean nearComplete() {
            if (openQty <= 0 || closeQty <= 0) return false;
            double gap = openQty - closeQty;
            if (gap <= tolerance(openQty)) return true;
            if (gap > openQty * 0.05) return false;
            return firstCloseTime > 0 && closeTime >= firstCloseTime
                && closeTime - firstCloseTime <= 300_000L;
        }

        void addOpen(long time, double qty, double price) {
            if (openOrders == 0) openTime = time;
            double held = remaining();
            entryAvg = (held * entryAvg + qty * price) / (held + qty);
            openOrders++;
            openQty += qty;
            openCost += qty * price;
        }

        void addClose(long time, double qty, double price, Double pnlShare) {
            if (firstCloseTime == 0) firstCloseTime = time;
            closeTime = time;
            closeOrders++;
            closeQty += qty;
            closeCost += qty * price;
            if (pnlShare != null) {
                pnlKnown = true;
                pnl += pnlShare;
            }
        }

        Round build() {
            double openAvg = done() ? openCost / openQty : entryAvg;
            double closeAvg = closeQty > 0 ? closeCost / closeQty : 0;
            int status;
            if (closeOrders == 0) status = Round.OPEN;
            else if (openOrders == 0) status = Round.EXTERNAL;
            else if (remaining() > tolerance(openQty) && !nearComplete()) status = Round.PARTIAL;
            else status = Round.CLOSED;
            Round result = new Round(symbol, side, status, openOrders > 0 ? openTime : 0, openQty, openAvg, openOrders,
                closeOrders > 0 ? closeTime : 0, closeQty, closeAvg, closeOrders, pnl, pnlKnown);
            result.fills.addAll(fills);
            return result;
        }
    }

    /** 数量允许的误差：只用来吃掉浮点累加噪声，不做四舍五入式凑数。 */
    private static double tolerance(double qty) {
        return Math.max(1e-9, Math.abs(qty) * 1e-9);
    }

    /** 数量对得上：允许浮点求和误差，不做四舍五入式凑数。 */
    static boolean sameQuantity(double openQty, double closeQty) {
        return Math.abs(openQty - closeQty) <= tolerance(openQty);
    }

    static List<Round> compute(List<TradeHistorySupport.Trade> rows) {
        List<Round> rounds = new ArrayList<>();
        if (rows == null || rows.isEmpty()) return rounds;
        List<TradeHistorySupport.Trade> sorted = new ArrayList<>(rows);
        sorted.sort((left, right) -> Long.compare(left.time, right.time));
        Map<String, Lot> active = new LinkedHashMap<>();
        Map<String, Lot> orphans = new LinkedHashMap<>();
        for (TradeHistorySupport.Trade trade : sorted) {
            int side = PositionBook.side(trade.action);
            if (side == 0) {
                rounds.add(new Round(trade.symbol, 0, Round.SINGLE, 0, 0, 0, 0,
                    trade.time, number(trade.qty), number(trade.price), 1, number(trade.pnl), hasPnl(trade.pnl)));
                rounds.get(rounds.size()-1).fills.add(new Fill(trade,number(trade.qty)));
                continue;
            }
            String key = trade.symbol + "|" + side;
            double qty = number(trade.qty), price = number(trade.price);
            if (!(qty > 0)) continue;
            Lot lot = active.get(key);
            if (PositionBook.opening(trade.action)) {
                Lot earlier = orphans.remove(key);
                if (earlier != null) rounds.add(earlier.build());
                if (lot == null) active.put(key, lot = new Lot(trade.symbol, side));
                lot.fills.add(new Fill(trade,qty));
                lot.addOpen(trade.time, qty, price);
                continue;
            }
            double left = qty;
            boolean known = hasPnl(trade.pnl);
            double profit = number(trade.pnl);
            if (lot != null) {
                double take = Math.min(qty, lot.remaining());
                left -= take;
                lot.fills.add(new Fill(trade,take));
                lot.addClose(trade.time, take, price, known ? Double.valueOf(profit * (take / qty)) : null);
                if (lot.done()) {
                    rounds.add(lot.build());
                    active.remove(key);
                }
            }
            if (left > tolerance(qty)) {
                Lot orphan = orphans.get(key);
                if (orphan == null) orphans.put(key, orphan = new Lot(trade.symbol, side));
                orphan.fills.add(new Fill(trade,left));
                orphan.addClose(trade.time, left, price, known ? Double.valueOf(profit * (left / qty)) : null);
            }
        }
        for (Lot lot : active.values()) rounds.add(lot.build());
        for (Lot orphan : orphans.values()) rounds.add(orphan.build());
        rounds.sort((left, right) -> Long.compare(right.lastAction(), left.lastAction()));
        return rounds;
    }

    private static boolean hasPnl(String raw) {
        return raw != null && !raw.trim().isEmpty();
    }

    private static double number(String raw) {
        if (raw == null || raw.trim().isEmpty()) return 0;
        try {
            return Double.parseDouble(raw.trim());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }
}
