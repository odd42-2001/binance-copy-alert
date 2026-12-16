package com.April.binancecopyalert;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 本机成交档案：币安公开成交接口每次只给滚动 24 小时窗口，这里把已经拉到的每一笔原样留在手机上。
 * 窗口滚过去之后，成交不会消失，界面照样能显示。
 *
 * 只做「拉到了就存」：没有拉到的成交（例如 App 长时间没运行、超过接口能翻的页数）不会出现在档案里，
 * 所以它不是完整账户流水，也不冒充交易所的成交明细。
 */
final class TradeArchive {
    private TradeArchive() {}

    /** 单机保存上限，超过后最早的成交不再保留（档案会标记 truncated）。 */
    static final int MAX_STORED = 12000;

    private static final Object LOCK = new Object();
    private static final Map<String, Cache> CACHES = new HashMap<>();

    private static final class Cache {
        long stamp;
        long size;
        List<TradeHistorySupport.Trade> trades = new ArrayList<>();
        boolean truncated;
    }

    static File file(File dir, String identity) {
        String safe = identity == null ? "" : identity.replace(':', '_').replace('/', '_').replace('\\', '_');
        return new File(dir, (safe.isEmpty() ? "default" : safe) + ".json");
    }

    /** 读取本机累积的全部成交，最近的在前。文件缺失或损坏时返回缓存或空档案。 */
    static List<TradeHistorySupport.Trade> load(File dir, String identity) {
        synchronized (LOCK) {
            return new ArrayList<>(read(dir, identity).trades);
        }
    }

    /** 档案是否因为超过上限丢掉过最早的成交。 */
    static boolean truncated(File dir, String identity) {
        synchronized (LOCK) {
            return read(dir, identity).truncated;
        }
    }

    /**
     * 把最近一次拉取结果并进档案并落盘。
     * 同一笔成交按 key 去重，已成交数量更大的版本优先，旧数据不会覆盖新数据。
     * 内容没有变化时不重写文件（监控每 30 秒轮询一次，避免反复写盘）。
     *
     * @return 合并后的全量成交，最近的在前
     */
    static List<TradeHistorySupport.Trade> merge(File dir, String identity,
            List<TradeHistorySupport.Trade> fresh) {
        synchronized (LOCK) {
            Cache cache = read(dir, identity);
            LinkedHashMap<String, TradeHistorySupport.Trade> union = new LinkedHashMap<>();
            for (TradeHistorySupport.Trade trade : cache.trades) union.put(trade.key, trade);
            boolean dirty = cache.trades.isEmpty();
            if (fresh != null) {
                for (TradeHistorySupport.Trade trade : fresh) {
                    if (trade == null) continue;
                    TradeHistorySupport.Trade known = union.get(trade.key);
                    TradeHistorySupport.Trade picked = known == null
                        ? trade : TradeHistorySupport.Trade.preferred(known, trade);
                    if (known == null || !sameTrade(known, picked)) dirty = true;
                    union.put(picked.key, picked);
                }
            }
            ArrayList<TradeHistorySupport.Trade> all = new ArrayList<>(union.values());
            TradeHistorySupport.sort(all);
            boolean dropped = all.size() > MAX_STORED;
            if (dropped) all = new ArrayList<>(all.subList(0, MAX_STORED));
            boolean truncated = cache.truncated || dropped;
            if (dirty || truncated != cache.truncated) write(dir, identity, all, truncated);
            return new ArrayList<>(all);
        }
    }

    /** 清空某个跟单员的档案（界面没有入口，留给排查时使用）。 */
    static void clear(File dir, String identity) {
        synchronized (LOCK) {
            File target = file(dir, identity);
            CACHES.remove(target.getAbsolutePath());
            if (target.isFile()) target.delete();
        }
    }

    private static Cache read(File dir, String identity) {
        File target = file(dir, identity);
        String path = target.getAbsolutePath();
        Cache cached = CACHES.get(path);
        long stamp = target.lastModified();
        long size = target.length();
        if (cached != null && cached.stamp == stamp && cached.size == size) return cached;
        Cache loaded = new Cache();
        loaded.stamp = stamp;
        loaded.size = size;
        if (target.isFile()) {
            try {
                String json = new String(readAll(target), "UTF-8");
                JSONObject object = new JSONObject(json);
                JSONArray rows = object.optJSONArray("trades");
                ArrayList<TradeHistorySupport.Trade> trades = new ArrayList<>();
                if (rows != null) {
                    for (int i = 0; i < rows.length(); i++) {
                        try {
                            trades.add(TradeHistorySupport.Trade.fromSaved(rows.optJSONObject(i)));
                        } catch (Exception ignored) {
                            // 单条坏记录不该让整份档案作废。
                        }
                    }
                }
                TradeHistorySupport.sort(trades);
                loaded.trades = trades;
                loaded.truncated = object.optBoolean("truncated", false);
            } catch (Exception broken) {
                // 文件损坏时：能用旧缓存就用，宁可少显示，也不把已有记录清零。
                if (cached != null) return cached;
            }
        }
        CACHES.put(path, loaded);
        return loaded;
    }

    private static void write(File dir, String identity, List<TradeHistorySupport.Trade> trades, boolean truncated) {
        File target = file(dir, identity);
        File temp = new File(target.getAbsolutePath() + ".tmp");
        try {
            if (!dir.isDirectory() && !dir.mkdirs()) return;
            JSONArray rows = new JSONArray();
            for (TradeHistorySupport.Trade trade : trades) rows.put(trade.toJson());
            JSONObject object = new JSONObject().put("version", 1).put("truncated", truncated).put("trades", rows);
            FileOutputStream out = new FileOutputStream(temp);
            try {
                out.write(object.toString().getBytes("UTF-8"));
                out.flush();
                out.getFD().sync();
            } finally {
                out.close();
            }
            if (!temp.renameTo(target)) {
                target.delete();
                if (!temp.renameTo(target)) return;
            }
            Cache cache = CACHES.get(target.getAbsolutePath());
            if (cache == null) {
                cache = new Cache();
                CACHES.put(target.getAbsolutePath(), cache);
            }
            cache.stamp = target.lastModified();
            cache.size = target.length();
            cache.trades = new ArrayList<>(trades);
            cache.truncated = truncated;
        } catch (Exception ignored) {
            temp.delete();
        }
    }

    /** 同一笔成交在两次拉取之间是否有实质变化（成交量、价格、盈亏、状态）。 */
    private static boolean sameTrade(TradeHistorySupport.Trade left, TradeHistorySupport.Trade right) {
        return left == right || (left.time == right.time
            && left.updated == right.updated
            && left.qty.equals(right.qty)
            && left.price.equals(right.price)
            && left.pnl.equals(right.pnl)
            && left.action.equals(right.action));
    }

    private static byte[] readAll(File file) throws Exception {
        FileInputStream in = new FileInputStream(file);
        try {
            byte[] buffer = new byte[(int) Math.max(1, file.length())];
            int read = 0;
            while (read < buffer.length) {
                int step = in.read(buffer, read, buffer.length - read);
                if (step < 0) break;
                read += step;
            }
            if (read == buffer.length) return buffer;
            byte[] trimmed = new byte[read];
            System.arraycopy(buffer, 0, trimmed, 0, read);
            return trimmed;
        } finally {
            in.close();
        }
    }
}
