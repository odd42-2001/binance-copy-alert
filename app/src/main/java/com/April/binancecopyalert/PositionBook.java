package com.April.binancecopyalert;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

/**
 * Derives open positions from the public order list. This is a reconstruction of the last 24 hours of
 * executed orders, not the trader's real account exposure, and it never guesses an undisclosed side.
 */
final class PositionBook {
    private PositionBook() {}

    static final class Position {
        final String symbol;
        double longQty;
        double shortQty;
        double longCost;
        double shortCost;
        long lastTime;

        Position(String symbol) { this.symbol = symbol; }

        double longAvg() { return longQty <= 0 ? 0 : longCost / longQty; }

        double shortAvg() { return shortQty <= 0 ? 0 : shortCost / shortQty; }

        boolean isEmpty() { return longQty <= 0.0000001 && shortQty <= 0.0000001; }
    }

    static final class Snapshot {
        final List<Position> positions;
        final int unknownLegs;
        final int orders;
        /** Sum of the realized PnL reported by each order inside the window. */
        final double realizedPnl;
        final int openOrders;
        final int closeOrders;
        final int pnlOrders;

        Snapshot(List<Position> positions, int unknownLegs, int orders) {
            this(positions, unknownLegs, orders, 0, 0, 0, 0);
        }

        Snapshot(List<Position> positions, int unknownLegs, int orders,
                double realizedPnl, int openOrders, int closeOrders, int pnlOrders) {
            this.positions = positions;
            this.unknownLegs = unknownLegs;
            this.orders = orders;
            this.realizedPnl = realizedPnl;
            this.openOrders = openOrders;
            this.closeOrders = closeOrders;
            this.pnlOrders = pnlOrders;
        }
    }

    /** side: 1 long, -1 short, 0 undisclosed. */
    static int side(String action) {
        if (action == null) return 0;
        String value = action.trim();
        if (value.contains("多头") || value.startsWith("开多") || value.startsWith("平多") || value.startsWith("多向")) return 1;
        if (value.contains("空头") || value.startsWith("开空") || value.startsWith("平空") || value.startsWith("空向")) return -1;
        return 0;
    }

    static boolean opening(String action) {
        return action != null && action.trim().startsWith("开");
    }

    static Snapshot compute(List<TradeHistorySupport.Trade> trades) {
        if (trades == null || trades.isEmpty()) return new Snapshot(new ArrayList<Position>(), 0, 0);
        ArrayList<TradeHistorySupport.Trade> ordered = new ArrayList<>(trades);
        Collections.sort(ordered, new Comparator<TradeHistorySupport.Trade>() {
            @Override public int compare(TradeHistorySupport.Trade a, TradeHistorySupport.Trade b) {
                int byTime = Long.compare(a.time, b.time);
                return byTime != 0 ? byTime : a.key.compareTo(b.key);
            }
        });
        LinkedHashMap<String, Position> map = new LinkedHashMap<>();
        int unknown = 0;
        int counted = 0;
        double realized = 0;
        int opens = 0;
        int closes = 0;
        int pnlOrders = 0;
        for (TradeHistorySupport.Trade trade : ordered) {
            double quantity = number(trade.qty);
            double price = number(trade.price);
            int side = side(trade.action);
            double pnl = number(trade.pnl);
            if (pnl != 0) { realized += pnl; pnlOrders++; }
            if (side != 0) { if (opening(trade.action)) opens++; else closes++; }
            boolean hasDirection = side != 0;
            if (!hasDirection && !"".equals(trade.action == null ? "" : trade.action)) unknown++;
            if (quantity <= 0) continue;
            Position position = map.get(trade.symbol);
            if (position == null) { position = new Position(trade.symbol); map.put(trade.symbol, position); }
            if (!hasDirection) { position.lastTime = Math.max(position.lastTime, trade.time); continue; }
            if (opening(trade.action)) {
                if (side > 0) { position.longQty += quantity; position.longCost += quantity * price; }
                else { position.shortQty += quantity; position.shortCost += quantity * price; }
            } else if (price > 0) {
                if (side > 0) {
                    double reduce = Math.min(quantity, position.longQty);
                    double avg = position.longAvg();
                    position.longQty -= reduce;
                    position.longCost -= avg * reduce;
                    if (position.longQty <= 0.0000001) { position.longQty = 0; position.longCost = 0; }
                } else {
                    double reduce = Math.min(quantity, position.shortQty);
                    double avg = position.shortAvg();
                    position.shortQty -= reduce;
                    position.shortCost -= avg * reduce;
                    if (position.shortQty <= 0.0000001) { position.shortQty = 0; position.shortCost = 0; }
                }
            }
            position.lastTime = Math.max(position.lastTime, trade.time);
            counted++;
        }
        ArrayList<Position> open = new ArrayList<>();
        for (Position position : map.values()) if (!position.isEmpty()) open.add(position);
        Collections.sort(open, new Comparator<Position>() {
            @Override public int compare(Position a, Position b) { return Long.compare(b.lastTime, a.lastTime); }
        });
        return new Snapshot(open, unknown, counted, realized, opens, closes, pnlOrders);
    }

    private static double number(String value) {
        if (value == null || value.isEmpty()) return 0;
        try { return Double.parseDouble(value.trim()); }
        catch (NumberFormatException e) { return 0; }
    }

    static String format(double value) {
        if (value <= 0) return "0";
        String text = String.format(Locale.ROOT, "%.6f", value);
        while (text.endsWith("0") && text.contains(".")) text = text.substring(0, text.length() - 1);
        if (text.endsWith(".")) text = text.substring(0, text.length() - 1);
        return text;
    }
}
