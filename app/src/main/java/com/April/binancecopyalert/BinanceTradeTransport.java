package com.April.binancecopyalert;

import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** Public, read-only transport. Never sends account credentials or calls a trading endpoint. */
final class BinanceTradeTransport implements TradeHistorySupport.PageSource {
    private static final String BASE = "https://www.binance.com/bapi/futures/v1/";
    private final Object lock = new Object();
    private final Proxy proxy;
    private volatile String frontHost;
    private volatile boolean cancelled;
    private HttpURLConnection active;
    private static final long MIN_GAP_MS = 400L;
    private long lastRequestAt;
    private volatile long lastRoundTripMs = -1;
    /** 这一发是否复用了已有 TLS 连接：冷连接的首包会把握手时间一起算进去，展示时要说明。 */
    private volatile boolean lastReused;

    /** 最近一次成功请求的往返耗时：不含节流等待、重试退避，也不含多页合计。 */
    long lastRoundTripMs() { return lastRoundTripMs; }

    boolean lastRequestReused() { return lastReused; }
    private final long deadlineNanos = System.nanoTime() + 60_000_000_000L;

    BinanceTradeTransport() { this(null); }

    /** The explicit proxy applies only to Binance requests made by this transport instance. */
    BinanceTradeTransport(Proxy proxy) { this(proxy, null); }

    /** A non-null front host sends the same public request over the CloudFront host name. */
    BinanceTradeTransport(Proxy proxy, String frontHost) { this.proxy = proxy; this.frontHost = frontHost; }

    String frontHost() { return frontHost; }

    void setFrontHost(String host) { this.frontHost = host; }

    static String endpoint(TradeHistorySupport.Target target, int page, int size) throws Exception {
        if (target.portfolio) return BASE + "friendly/future/copy-trade/lead-portfolio/order-history";
        return BASE + "public/future/leaderboard/getOtherTradeList?encryptedUid=" + URLEncoder.encode(target.id, "UTF-8")
            + "&tradeType=PERPETUAL&page=" + page + "&rows=" + size;
    }

    static JSONObject body(TradeHistorySupport.Target target, int page, int size) throws Exception {
        return new JSONObject().put("pageNumber", page).put("pageSize", size).put("portfolioId", target.id);
    }

    @Override public void checkCancelled() throws Exception {
        if (cancelled || Thread.currentThread().isInterrupted()) throw new InterruptedIOException("查询已取消");
        if (System.nanoTime() >= deadlineNanos) throw new IOException("查询超过60秒，保留上次结果；可稍后重试");
    }

    void cancel() {
        synchronized (lock) {
            cancelled = true;
            if (active != null) active.disconnect();
        }
    }

    /** Same public request, sent over the distribution host name instead of www.binance.com. */
    private JSONObject pageThroughFront(String host, TradeHistorySupport.Target target, int page, int size)
            throws Exception {
        byte[] payload = target.portfolio ? body(target, page, size).toString().getBytes(StandardCharsets.UTF_8) : null;
        String requestPath = new URL(endpoint(target, page, size)).getFile();
        BinanceFrontRoute.Response response = BinanceFrontRoute.request(host, BinanceFrontRoute.API_HOST, null,
            target.portfolio ? "POST" : "GET", requestPath, payload, 8000, 14000,
            BinanceFrontRoute.CHANNEL_DEFAULT);
        checkCancelled();
        if (response.status < 200 || response.status >= 300) throw statusError(response.status);
        // 单次请求的真实网络往返；握手、节流、重试都不算在延迟里。
        if (response.rttMs >= 0) lastRoundTripMs = response.rttMs;
        lastReused = true;
        String text = response.body.trim();
        if (!text.startsWith("{")) throw new IOException("接口未返回JSON，可能需要网页验证或公开接口已变更");
        try { return new JSONObject(text); }
        catch (org.json.JSONException e) { throw new IOException("接口JSON格式无效"); }
    }

    static IOException statusError(int status) {
        String reason = status == 429 ? "请求过于频繁" : status == 451 ? "当前网络或地区无法访问"
            : status == 403 || status == 418 ? "公开接口拒绝访问" : "公开接口返回错误";
        return new IOException(reason + "（HTTP " + status + "）");
    }

    @Override public JSONObject page(TradeHistorySupport.Target target, int page, int size) throws Exception {
        IOException lastError = null;
        for (int attempt = 1; attempt <= 4; attempt++) {
            throttle();
            long startedAt = System.nanoTime();
            try {
                JSONObject payload = pageOnce(target, page, size);
                if (!isBusy(payload)) {
                    lastRoundTripMs = Math.max(0L, (System.nanoTime() - startedAt) / 1_000_000L);
                    return payload;
                }
                lastError = new IOException("币安公开接口暂时繁忙（11012005），已自动重试");
            } catch (java.net.SocketTimeoutException | java.net.ConnectException transientError) {
                lastError = transientError;
            }
            checkCancelled();
            long[] backoff = { 700L, 1_600L, 3_200L };
            if (attempt - 1 < backoff.length) Thread.sleep(backoff[attempt - 1]);
        }
        throw lastError == null ? new IOException("Binance 公开查询失败") : lastError;
    }

    /** 币安对同一来源的连续分页请求会偶发 11012005，这里按间隔节流并重试。 */
    private void throttle() throws InterruptedException {
        long wait = MIN_GAP_MS - (System.currentTimeMillis() - lastRequestAt);
        if (wait > 0) Thread.sleep(wait);
        lastRequestAt = System.currentTimeMillis();
    }

    static boolean isBusy(JSONObject payload) {
        if (payload == null) return false;
        Object code = payload.opt("code");
        return code != null && "11012005".equals(String.valueOf(code));
    }

    private JSONObject pageOnce(TradeHistorySupport.Target target, int page, int size) throws Exception {
        checkCancelled();
        String host = frontHost;
        if (host != null && !host.trim().isEmpty()) return pageThroughFront(host.trim(), target, page, size);
        URL url = new URL(endpoint(target, page, size));
        HttpURLConnection connection = (HttpURLConnection) (proxy == null
            ? url.openConnection() : url.openConnection(proxy));
        synchronized (lock) {
            checkCancelled();
            active = connection;
        }
        try {
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(12000);
            connection.setUseCaches(false);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) BinanceCopyAlert/0.3");
            connection.setRequestProperty("clienttype", "web");
            connection.setRequestProperty("lang", "zh-CN");
            connection.setRequestProperty("Origin", "https://www.binance.com");
            connection.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9");
            connection.setRequestProperty("Referer", target.portfolio
                ? "https://www.binance.com/en/copy-trading/lead-details/" + target.id
                : "https://www.binance.com/en/futures-activity/leaderboard");
            if (target.portfolio) {
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json;charset=UTF-8");
                byte[] body = body(target, page, size).toString().getBytes(StandardCharsets.UTF_8);
                connection.setFixedLengthStreamingMode(body.length);
                try (java.io.OutputStream output = connection.getOutputStream()) { output.write(body); }
            } else connection.setRequestMethod("GET");
            checkCancelled();
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) throw statusError(status);
            byte[] bytes;
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[4096];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    checkCancelled();
                    if (output.size() + count > 1_000_000) throw new IOException("接口响应过大，未将其当作完整成交记录");
                    output.write(buffer, 0, count);
                }
                bytes = output.toByteArray();
            }
            String text = new String(bytes, StandardCharsets.UTF_8).trim();
            if (!text.startsWith("{")) throw new IOException("接口未返回JSON，可能需要网页验证或公开接口已变更");
            try { return new JSONObject(text); }
            catch (org.json.JSONException e) { throw new IOException("接口JSON格式无效"); }
        } finally {
            synchronized (lock) { if (active == connection) active = null; }
            connection.disconnect();
        }
    }
}
