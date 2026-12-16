package com.April.binancecopyalert;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 官方「已平仓仓位」记录（position-history）。币安跟单详情页上那一列
 * 平仓盈亏 / 开仓价格 / 已平仓量 / 最大持仓量 / 是否完全平仓，全部直接来自这里，
 * 不再用成交明细反推——成交明细的订单快照会停在成交中途，数量和盈亏都会偏小。
 *
 * 字段口径（2026-12-12 对 4 位跟单员全量核对后确认）：
 * - closedVolume 是「已平数量」，maxOpenInterest 是历史最大持仓，两者不是同一时点、不能相减；
 *   多次加仓后 closedVolume 可能反而大于 maxOpenInterest（如 800 → 880 张）。
 * - status=Partially Closed 时 avgClosePrice 实际是当前标记价（用于算浮盈），
 *   closingPnl 是这一轮累计已实现盈亏，不是「最近一笔平仓价 × 全部数量」。
 *   因此界面只在已全平记录上标「平仓价」，部分平仓记录标「现价 / 累计已实现」。
 */
final class PositionHistory {
    private PositionHistory() {}

    static final String PATH =
        "/bapi/futures/v1/friendly/future/copy-trade/lead-portfolio/position-history";

    static File file(File dir, String identity) {
        String safe = identity == null ? "" : identity.replaceAll("[^A-Za-z0-9_-]", "_");
        return new File(dir, (safe.isEmpty() ? "default" : safe) + ".json");
    }

    /**
     * 稳定签名：用于云同步指纹。去掉每次保存都会变的 saved；部分平仓记录的
     * avgClosePrice 实际是当前标记价（每次轮询都会变），不进签名，否则旧版
     * 每隔几秒就会改一次文件、把自动同步变成不停上传。
     */
    static String stableSig(JSONArray rows) {
        JSONArray copy = new JSONArray();
        for (int i = 0; rows != null && i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            try {
                JSONObject keep = new JSONObject(row.toString());
                String st = row.optString("status", "").toLowerCase();
                if (st.contains("partial") && !st.contains("all closed")) keep.remove("avgClosePrice");
                copy.put(keep);
            } catch (Exception ignored) {
            }
        }
        return CloudSync.sha256(copy.toString());
    }

    static File sigFile(File target) {
        return new File(target.getAbsolutePath() + ".sig");
    }

    static synchronized void save(File dir, String identity, JSONArray rows) {
        File target = file(dir, identity);
        File temp = new File(target.getAbsolutePath() + ".tmp");
        try {
            dir.mkdirs();
            JSONObject wrapper = new JSONObject().put("version", 1)
                .put("saved", System.currentTimeMillis()).put("positions", rows);
            FileOutputStream out = new FileOutputStream(temp);
            try {
                out.write(wrapper.toString().getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            } finally {
                out.close();
            }
            if (!temp.renameTo(target)) temp.delete();
            writeSig(target, stableSig(rows));
        } catch (Exception ignored) {
            temp.delete();
        }
    }

    /** 签名文件只有几十字节：云同步每秒只读它，不去解析/哈希整份持仓文件。 */
    private static void writeSig(File target, String sig) {
        try {
            FileOutputStream out = new FileOutputStream(sigFile(target));
            try {
                out.write(sig.getBytes(StandardCharsets.UTF_8));
            } finally {
                out.close();
            }
        } catch (Exception ignored) {
        }
    }

    static synchronized JSONArray load(File dir, String identity) {
        File target = file(dir, identity);
        if (!target.isFile()) return new JSONArray();
        try (FileInputStream in = new FileInputStream(target)) {
            byte[] bytes = new byte[(int) Math.min(target.length() + 1, 2 * 1024 * 1024)];
            int read = in.read(bytes);
            if (read <= 0) return new JSONArray();
            JSONObject wrapper = new JSONObject(new String(bytes, 0, read, StandardCharsets.UTF_8));
            JSONArray rows = wrapper.optJSONArray("positions");
            return rows == null ? new JSONArray() : rows;
        } catch (Exception broken) {
            return new JSONArray();
        }
    }

    /** 把官方记录转成界面用的轮次：数量、均价、盈亏、时间都以官方字段为准。 */
    static List<RoundBook.Round> parse(JSONArray rows) {
        List<RoundBook.Round> out = new ArrayList<>();
        if (rows == null) return out;
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            String symbol = row.optString("symbol", "");
            if (symbol.isEmpty()) continue;
            String rawSide = row.optString("side", "").toUpperCase();
            int side = rawSide.contains("LONG") ? 1 : rawSide.contains("SHORT") ? -1 : 0;
            String rawStatus = row.optString("status", "").toLowerCase();
            int status = rawStatus.contains("all closed") ? RoundBook.Round.CLOSED
                : rawStatus.contains("closed") ? RoundBook.Round.PARTIAL
                : RoundBook.Round.OPEN;
            double openQty = row.optDouble("maxOpenInterest", 0);
            double closeQty = row.optDouble("closedVolume", 0);
            if (closeQty <= 0 && status == RoundBook.Round.CLOSED) closeQty = openQty;
            double openAvg = row.optDouble("avgCost", 0);
            double closeAvg = row.optDouble("avgClosePrice", 0);
            double pnl = row.optDouble("closingPnl", 0);
            // 杠杆与 roi 是 position-history 独有的字段（成交明细没有）：杠杆是倍数，roi 是含杠杆的收益率。
            int leverage = 0;
            double roi = 0;
            try { leverage = (int) Math.round(Double.parseDouble(row.optString("leverage", "0").trim())); }
            catch (NumberFormatException ignored) { }
            try {
                String rawRoi = row.optString("roi", "").trim();
                if (!rawRoi.isEmpty()) roi = Double.parseDouble(rawRoi);
            } catch (NumberFormatException ignored) { }
            long opened = row.optLong("opened", 0);
            long closed = row.optLong("closed", 0);
            RoundBook.Round round = new RoundBook.Round(symbol, side, status,
                opened, openQty, openAvg, openAvg > 0 ? 1 : 0,
                closed, closeQty, closeAvg, closeQty > 0 ? 1 : 0, pnl, true,
                leverage, roi);
            out.add(round);
        }
        return out;
    }
}
