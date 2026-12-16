package com.April.binancecopyalert;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 自动跟单下单台账。
 *
 * 每轮自动跟单或「立即跟一轮」结束后，把计划与真实下单结果追加到本机
 * files/follow-ledger.json，供「自动跟单记录」窗口查看。只在本机保存，不上传。
 *
 * 记录状态：
 * - success 真实下单成功（拿到交易所 orderId）
 * - failed  真实尝试下单但失败（带错误原因）
 * - skipped 被冷却/风控上限/精度等规则跳过，没有发到交易所
 * - shadow  旧版影子记录（影子模式已移除，仅用于读取历史台账，显示为「预览」）
 * - preview 未填 Key：只做预览计划
 */
final class FollowLedger {
    static final String STATUS_SUCCESS = "success";
    static final String STATUS_FAILED = "failed";
    static final String STATUS_SKIPPED = "skipped";
    static final String STATUS_SHADOW = "shadow";
    static final String STATUS_PREVIEW = "preview";

    private static final String FILE_NAME = "follow-ledger.json";
    private static final int MAX_ENTRIES = 400;
    private static final Object LOCK = new Object();

    /** 一笔计划或真实下单。 */
    static final class Entry {
        long at;
        String identity = "";
        String label = "";
        /** auto=自动跟单引擎；manual=「立即跟一轮」 */
        String source = "";
        /** live=真实下单；shadow=影子；preview=未填 Key 预览；error=引擎异常 */
        String mode = "";
        String symbol = "";
        String side = "";
        String positionSide = "";
        String qty = "";
        double price;
        double notional;
        String action = "";
        String orderId = "";
        String status = "";
        String error = "";
        String note = "";
        String exchangeStatus = "";
        String executedQty = "";
        String avgPrice = "";
        boolean shadow;
        /** 旧字段，仅用于兼容旧台账；新记录同时写 env。 */
        boolean testnet;
        /** real / testnet / demo；旧记录为空时回退 testnet 布尔值。 */
        String env = "";
    }

    /** 台账记录对应的交易环境；旧记录没有 env 时按 testnet 布尔值推断。 */
    static int envOf(Entry entry) {
        if (entry == null) return ApiEnvironment.REAL;
        int parsed = ApiEnvironment.parse(entry.env);
        if (parsed >= 0) return parsed;
        return entry.testnet ? ApiEnvironment.TESTNET : ApiEnvironment.REAL;
    }

    static String envLabel(Entry entry) {
        if (entry == null) return "";
        if ((entry.env == null || entry.env.isEmpty()) && "error".equals(entry.mode)) return "环境未记录";
        return ApiEnvironment.label(envOf(entry));
    }

    /** 汇总。 */
    static final class Summary {
        int success;
        int failed;
        int skipped;
        int shadow;
        int preview;
        double liveNotional;
        double planNotional;
        long latestAt;

        int total() {
            return success + failed + skipped + shadow + preview;
        }
    }

    private FollowLedger() {}

    /** 计算一笔记录的状态（记录写入时也会落这个值）。 */
    static String statusOf(Entry entry) {
        if (entry == null) return STATUS_SKIPPED;
        if (entry.shadow || STATUS_SHADOW.equals(entry.mode)) return STATUS_SHADOW;
        if (STATUS_PREVIEW.equals(entry.mode)) {
            return entry.qty == null || entry.qty.isEmpty() ? STATUS_SKIPPED : STATUS_PREVIEW;
        }
        if (isSkipError(entry.error)) return STATUS_SKIPPED;
        if (entry.orderId != null && !entry.orderId.isEmpty() && !"0".equals(entry.orderId)) {
            return STATUS_SUCCESS;
        }
        if (entry.error != null && !entry.error.isEmpty()) return STATUS_FAILED;
        if (entry.qty == null || entry.qty.isEmpty()) return STATUS_SKIPPED;
        return STATUS_FAILED;
    }

    private static boolean isSkipError(String error) {
        if (error == null) return false;
        return "cooldown".equals(error) || "no-price".equals(error)
            || "over-order-limit".equals(error) || "over-total-limit".equals(error)
            // 明确的「买不了」：直接跳过并汇报，不当作致命失败。
            || error.contains("-1121") || error.contains("这个交易对")
            || error.contains("-4411") || error.contains("TradFi-Perps")
            || error.contains("-4028") || error.contains("杠杆倍数不被接受")
            || error.contains("-2019") || error.contains("余额不足") || error.contains("保证金不足")
            || error.contains("-1111");
    }

    /** 把一条失败\/跳过原因压成适合一行汇报的短句（完整原因仍记在台账里）。 */
    static String briefError(String error) {
        if (error == null) return "";
        String s = error.replace('\n', ' ').trim();
        if (s.isEmpty()) return "";
        if (s.contains("TradFi-Perps") || s.contains("-4411")) return "未签 TradFi 协议 -4411";
        if (s.contains("这个交易对")) {
            if (s.contains("模拟交易")) return "模拟交易没有这个交易对";
            if (s.contains("测试网")) return "测试网没有这个交易对";
            return "当前环境没有这个交易对";
        }
        if (s.contains("-4028") || s.contains("杠杆倍数不被接受")) return "杠杆倍数不被接受 -4028";
        int cut = s.indexOf('；');
        if (cut > 0) s = s.substring(0, cut);
        int lev = s.indexOf("杠杆失败：");
        if (lev >= 0) s = s.substring(lev + "杠杆失败：".length());
        if (s.length() > 44) s = s.substring(0, 42) + "…";
        return s.trim();
    }

    static Summary summarize(List<Entry> entries) {
        Summary summary = new Summary();
        if (entries == null) return summary;
        for (Entry entry : entries) {
            String status = statusOf(entry);
            if (STATUS_SUCCESS.equals(status)) {
                summary.success++;
                summary.liveNotional += entry.notional;
            } else if (STATUS_FAILED.equals(status)) summary.failed++;
            else if (STATUS_SKIPPED.equals(status)) summary.skipped++;
            else if (STATUS_SHADOW.equals(status)) {
                summary.shadow++;
                summary.planNotional += entry.notional;
            } else if (STATUS_PREVIEW.equals(status)) {
                summary.preview++;
                summary.planNotional += entry.notional;
            }
            if (entry.at > summary.latestAt) summary.latestAt = entry.at;
        }
        return summary;
    }

    static List<Entry> load(File filesDir) {
        List<Entry> out = new ArrayList<>();
        if (filesDir == null) return out;
        synchronized (LOCK) {
            File file = new File(filesDir, FILE_NAME);
            if (!file.isFile()) return out;
            try {
                JSONObject root = new JSONObject(read(file));
                JSONArray entries = root.optJSONArray("entries");
                for (int i = 0; entries != null && i < entries.length(); i++) {
                    JSONObject row = entries.optJSONObject(i);
                    if (row == null) continue;
                    Entry entry = fromJson(row);
                    if (entry != null) out.add(entry);
                }
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    static void append(File filesDir, List<Entry> additions) {
        if (filesDir == null || additions == null || additions.isEmpty()) return;
        synchronized (LOCK) {
            List<Entry> all = new ArrayList<>();
            for (Entry entry : additions) {
                if (entry == null) continue;
                if (entry.status == null || entry.status.isEmpty()) entry.status = statusOf(entry);
                all.add(entry);
            }
            if (all.isEmpty()) return;
            List<Entry> old = load(filesDir);
            all.addAll(old);
            Collections.sort(all, new Comparator<Entry>() {
                @Override public int compare(Entry left, Entry right) {
                    return Long.compare(right.at, left.at);
                }
            });
            if (all.size() > MAX_ENTRIES) all = new ArrayList<>(all.subList(0, MAX_ENTRIES));
            JSONArray array = new JSONArray();
            for (Entry entry : all) {
                try {
                    array.put(toJson(entry));
                } catch (Exception ignored) {
                }
            }
            try {
                JSONObject root = new JSONObject().put("version", 1).put("entries", array);
                write(new File(filesDir, FILE_NAME), root.toString());
            } catch (Exception ignored) {
            }
        }
    }

    static void clear(File filesDir) {
        if (filesDir == null) return;
        synchronized (LOCK) {
            try {
                JSONObject root = new JSONObject().put("version", 1).put("entries", new JSONArray());
                write(new File(filesDir, FILE_NAME), root.toString());
            } catch (Exception ignored) {
            }
        }
    }

    private static Entry fromJson(JSONObject row) {
        try {
            Entry entry = new Entry();
            entry.at = row.optLong("at", 0L);
            entry.identity = row.optString("identity", "");
            entry.label = row.optString("label", "");
            entry.source = row.optString("source", "");
            entry.mode = row.optString("mode", "");
            entry.symbol = row.optString("symbol", "");
            entry.side = row.optString("side", "");
            entry.positionSide = row.optString("positionSide", "");
            entry.qty = row.optString("qty", "");
            entry.price = row.optDouble("price", 0);
            entry.notional = row.optDouble("notional", 0);
            entry.action = row.optString("action", "");
            entry.orderId = row.optString("orderId", "");
            entry.status = row.optString("status", "");
            entry.error = row.optString("error", "");
            entry.note = row.optString("note", "");
            entry.exchangeStatus = row.optString("exchangeStatus", "");
            entry.executedQty = row.optString("executedQty", "");
            entry.avgPrice = row.optString("avgPrice", "");
            entry.shadow = row.optBoolean("shadow", false);
            entry.testnet = row.optBoolean("testnet", false);
            entry.env = row.optString("env", "");
            return entry;
        } catch (Exception broken) {
            return null;
        }
    }

    private static JSONObject toJson(Entry entry) throws Exception {
        return new JSONObject()
            .put("at", entry.at)
            .put("identity", entry.identity)
            .put("label", entry.label)
            .put("source", entry.source)
            .put("mode", entry.mode)
            .put("symbol", entry.symbol)
            .put("side", entry.side)
            .put("positionSide", entry.positionSide)
            .put("qty", entry.qty)
            .put("price", entry.price)
            .put("notional", entry.notional)
            .put("action", entry.action)
            .put("orderId", entry.orderId)
            .put("status", entry.status)
            .put("error", entry.error)
            .put("note", entry.note)
            .put("exchangeStatus", entry.exchangeStatus)
            .put("executedQty", entry.executedQty)
            .put("avgPrice", entry.avgPrice)
            .put("shadow", entry.shadow)
            .put("testnet", entry.testnet)
            .put("env", entry.env);
    }

    private static String read(File file) throws Exception {
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] bytes = new byte[(int) Math.min(file.length(), 4 * 1024 * 1024)];
            int count = in.read(bytes);
            return new String(bytes, 0, Math.max(0, count), StandardCharsets.UTF_8);
        }
    }

    private static void write(File file, String text) {
        try {
            File temp = new File(file.getAbsolutePath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(temp)) {
                out.write(text.getBytes(StandardCharsets.UTF_8));
            }
            if (!temp.renameTo(file)) {
                if (file.exists()) file.delete();
                temp.renameTo(file);
            }
        } catch (Exception ignored) {
        }
    }
}
