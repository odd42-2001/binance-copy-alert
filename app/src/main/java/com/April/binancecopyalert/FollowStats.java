package com.April.binancecopyalert;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 跟单统计（纯逻辑，可在电脑上单测）。
 *
 * 两个口径互补：
 * 1. 交易所账单：/fapi/v1/income 的 REALIZED_PNL / COMMISSION / FUNDING_FEE，回答「到底挣了/亏了多少」；
 * 2. 本机台账：把跟单产生的真实成功订单按平均成本还原成平仓交易，回答「哪一位跟单员、哪个币、
 *    胜率多少、最大盈利/亏损多少」——交易所账单里没有跟单员名字，这部分只能靠本机台账。
 */
final class FollowStats {
    private FollowStats() {}

    static final class Closed {
        long at;
        String symbol = "";
        String label = "";
        String side = "";
        double qty;
        double entry;
        double exit;
        double pnl;
    }

    static final class Bucket {
        String key = "";
        double pnl;
        double volume;
        int orders;
        int closes;
        int wins;
        int losses;
    }

    static final class Summary {
        int successOrders;
        int skipped;
        int failed;
        double volume;
        double realizedPnl;
        int closes;
        int wins;
        int losses;
        double grossProfit;
        double grossLoss;
        double bestWin;
        double worstLoss;
        final List<Closed> closed = new ArrayList<>();
        final List<Bucket> byLabel = new ArrayList<>();
        final List<Bucket> bySymbol = new ArrayList<>();

        double winRate() {
            int decided = wins + losses;
            return decided <= 0 ? 0 : (wins * 100.0 / decided);
        }

        double avgWin() {
            return wins <= 0 ? 0 : grossProfit / wins;
        }

        double avgLoss() {
            return losses <= 0 ? 0 : grossLoss / losses;
        }

        double profitFactor() {
            if (grossLoss > 0.0000001) return grossProfit / grossLoss;
            return grossProfit > 0.0000001 ? Double.POSITIVE_INFINITY : 0;
        }
    }

    static final class Income {
        double realized;
        double commission;
        double funding;
        double other;
        int events;
        int wins;
        int losses;

        double net() {
            return realized + commission + funding;
        }
    }

    private static final class Position {
        double qty;
        double avg;
    }

    private static double number(JSONObject row, String key) {
        if (row == null) return 0;
        Object raw = row.opt(key);
        if (raw instanceof Number) return ((Number) raw).doubleValue();
        if (raw == null) return 0;
        try {
            return Double.parseDouble(String.valueOf(raw).trim());
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static double parse(String value) {
        if (value == null) return 0;
        try {
            return Double.parseDouble(value.trim());
        } catch (Exception ignored) {
            return 0;
        }
    }

    /** 按本机台账推算统计；只统计指定交易环境的真实订单（预览/影子不计）。 */
    static Summary compute(List<FollowLedger.Entry> entries, int env) {
        return compute(entries, env, 0L);
    }

    /**
     * 同上，但只统计 at >= fromAt 的订单；fromAt<=0 表示全部。
     * 持仓成本仍从更早的成交连续推算，所以窗口一开始就处在持仓中的部分也能正确结出平仓盈亏。
     */
    static Summary compute(List<FollowLedger.Entry> entries, int env, long fromAt) {
        Summary out = new Summary();
        if (entries == null) return out;
        List<FollowLedger.Entry> sorted = new ArrayList<>();
        for (FollowLedger.Entry entry : entries) {
            if (entry != null) sorted.add(entry);
        }
        Collections.sort(sorted, new Comparator<FollowLedger.Entry>() {
            @Override public int compare(FollowLedger.Entry a, FollowLedger.Entry b) {
                return Long.compare(a.at, b.at);
            }
        });
        Map<String, Bucket> labels = new LinkedHashMap<>();
        Map<String, Bucket> symbols = new LinkedHashMap<>();
        Map<String, Position> positions = new LinkedHashMap<>();

        for (FollowLedger.Entry entry : sorted) {
            if (FollowLedger.envOf(entry) != env) continue;
            boolean inRange = fromAt <= 0 || entry.at >= fromAt;
            String status = FollowLedger.statusOf(entry);
            if (inRange && ("live".equals(entry.mode) || "error".equals(entry.mode))) {
                if (FollowLedger.STATUS_SKIPPED.equals(status)) out.skipped++;
                else if (FollowLedger.STATUS_FAILED.equals(status)) out.failed++;
            }
            if (!"live".equals(entry.mode) || !FollowLedger.STATUS_SUCCESS.equals(status)) continue;
            if (entry.symbol == null || entry.symbol.trim().isEmpty()) continue;
            String symbol = entry.symbol.trim();
            double qty = parse(entry.executedQty);
            if (qty <= 0) qty = parse(entry.qty);
            double price = parse(entry.avgPrice);
            if (price <= 0) price = entry.price;
            double notional = entry.notional > 0 ? entry.notional : qty * price;
            String label = entry.label == null ? "" : entry.label;
            Bucket byLabel = null;
            Bucket bySymbol = null;
            if (inRange) {
                out.successOrders++;
                out.volume += Math.max(0, notional);
                byLabel = bucket(labels, label);
                bySymbol = bucket(symbols, symbol);
                byLabel.orders++;
                byLabel.volume += Math.max(0, notional);
                bySymbol.orders++;
                bySymbol.volume += Math.max(0, notional);
            }

            if (qty <= 0 || price <= 0) continue;
            String positionSide = entry.positionSide == null ? "" : entry.positionSide;
            String groupKey = symbol + "|" + ("LONG".equals(positionSide) || "SHORT".equals(positionSide)
                ? positionSide : "NET");
            Position pos = positions.get(groupKey);
            if (pos == null) {
                pos = new Position();
                positions.put(groupKey, pos);
            }
            // 有方向的持仓：BUY 加仓/平空，SELL 加空/平多；都用带符号数量表示。
            double delta = "BUY".equals(entry.side) ? qty : -qty;
            if (Math.abs(pos.qty) < 0.0000001) {
                pos.qty = delta;
                pos.avg = price;
                continue;
            }
            if ((pos.qty > 0 && delta > 0) || (pos.qty < 0 && delta < 0)) {
                double total = Math.abs(pos.qty) + Math.abs(delta);
                pos.avg = (Math.abs(pos.qty) * pos.avg + Math.abs(delta) * price) / total;
                pos.qty += delta;
                continue;
            }
            // 反向成交：先按平均成本平掉能平的部分，多出来的反手开新仓。
            boolean wasLong = pos.qty > 0;
            double closeQty = Math.min(Math.abs(delta), Math.abs(pos.qty));
            double pnl = wasLong ? (price - pos.avg) * closeQty : (pos.avg - price) * closeQty;
            if (inRange) {
                record(out, byLabel, bySymbol, entry, symbol, label, wasLong, closeQty, pos.avg, price, pnl);
            }
            pos.qty += delta;
            if (Math.abs(pos.qty) < 0.0000001) {
                pos.qty = 0;
                pos.avg = 0;
            } else if ((wasLong && pos.qty < 0) || (!wasLong && pos.qty > 0)) {
                pos.avg = price; // 反手后的新仓成本
            }
        }
        out.byLabel.addAll(labels.values());
        out.bySymbol.addAll(symbols.values());
        sortBuckets(out.byLabel);
        sortBuckets(out.bySymbol);
        Collections.sort(out.closed, new Comparator<Closed>() {
            @Override public int compare(Closed a, Closed b) {
                return Long.compare(b.at, a.at);
            }
        });
        return out;
    }

    private static Bucket bucket(Map<String, Bucket> map, String key) {
        Bucket found = map.get(key);
        if (found == null) {
            found = new Bucket();
            found.key = key == null ? "" : key;
            map.put(found.key, found);
        }
        return found;
    }

    private static void record(Summary out, Bucket byLabel, Bucket bySymbol, FollowLedger.Entry entry,
            String symbol, String label, boolean wasLong, double qty, double avg, double price, double pnl) {
        Closed trade = new Closed();
        trade.at = entry.at;
        trade.symbol = symbol;
        trade.label = label;
        trade.side = wasLong ? "多" : "空";
        trade.qty = qty;
        trade.entry = avg;
        trade.exit = price;
        trade.pnl = pnl;
        out.closed.add(trade);

        out.realizedPnl += pnl;
        out.closes++;
        if (pnl > 0.0000001) {
            out.wins++;
            out.grossProfit += pnl;
            if (pnl > out.bestWin) out.bestWin = pnl;
        } else if (pnl < -0.0000001) {
            out.losses++;
            out.grossLoss += Math.abs(pnl);
            if (pnl < out.worstLoss) out.worstLoss = pnl;
        }
        apply(byLabel, pnl);
        apply(bySymbol, pnl);
    }

    private static void apply(Bucket b, double pnl) {
        b.pnl += pnl;
        b.closes++;
        if (pnl > 0.0000001) b.wins++;
        else if (pnl < -0.0000001) b.losses++;
    }

    private static void sortBuckets(List<Bucket> list) {
        Collections.sort(list, new Comparator<Bucket>() {
            @Override public int compare(Bucket a, Bucket b) {
                int byPnl = Double.compare(b.pnl, a.pnl);
                if (byPnl != 0) return byPnl;
                return Double.compare(b.volume, a.volume);
            }
        });
    }

    /** 汇总某段交易所资金流水：时间在 [from, to] 内的合计（from<=0 表示不限）。 */
    static Income incomeIn(JSONArray rows, long from, long to) {
        Income out = new Income();
        if (rows == null) return out;
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            long time = (long) number(row, "time");
            if (from > 0 && time < from) continue;
            if (to > 0 && time > to) continue;
            String type = row.optString("incomeType", "");
            double value = number(row, "income");
            if ("REALIZED_PNL".equals(type)) {
                out.realized += value;
                out.events++;
                if (value > 0) out.wins++;
                else if (value < 0) out.losses++;
            } else if ("COMMISSION".equals(type)) {
                out.commission += value;
            } else if ("FUNDING_FEE".equals(type)) {
                out.funding += value;
            } else {
                out.other += value;
            }
        }
        return out;
    }

    static String signedMoney(double value) {
        double rounded = Math.round(value * 100.0) / 100.0;
        if (Math.abs(rounded) < 0.005) return "$0.00";
        return String.format(Locale.US, "%s$%.2f", rounded > 0 ? "+" : "-", Math.abs(rounded));
    }

    static String plainMoney(double value) {
        return String.format(Locale.US, "$%.2f", value);
    }
}
