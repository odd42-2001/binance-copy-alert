package com.April.binancecopyalert;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 币安 U 本位合约私有接口（需要 API Key）。
 *
 * 网络：直连 fapi.binance.com 在部分网络会被重置，所以和公开接口一样走 CloudFront 前置：
 * SNI = 前置主机名，HTTP Host = fapi.binance.com。实测 /fapi/v2/account、/fapi/v2/positionRisk、
 * /fapi/v1/order、/fapi/v1/leverage 都能透传（带假 Key 会正常返回 -2014）。
 * 注意：/fapi/v1/account、/fapi/v1/balance 这类旧路径会被前置层挡成 404，一律用 v2/v3。
 *
 * 安全：Key/Secret 只在内存里使用，签名在本机算，不写日志、不上传。
 */
final class FuturesApi {
    static final String API_HOST = "fapi.binance.com";
    /** 测试网：独立账户、虚拟资金，接口路径与真实盘一致。 */
    static final String TESTNET_HOST = "testnet.binancefuture.com";
    /** 测试网自己的 CloudFront 分发主机名（实测可用）。 */
    static final String TESTNET_FRONT = "d1ttzas476mze3.cloudfront.net";
    /** 币安 App「模拟交易 / Demo Trading」的合约接口；与老测试网、真实盘都不是同一套账户。 */
    static final String DEMO_HOST = "demo-fapi.binance.com";
    static final String PREF_TESTNET = "api_testnet";

    private final String frontHost;
    private final String apiHost;
    private final boolean testnet;
    private final boolean demo;
    private final int env;
    private final Proxy proxy;
    private final String apiKey;
    private final String secret;
    private long timeOffsetMs;

    /** 读取当前交易环境；旧版只有一个 api_testnet 布尔开关，首次读取时自动迁移。
     *  测试网选项已移除：旧偏好若还停在测试网，自动迁到模拟交易（虚拟资金，不会误下真单）。 */
    static int environment(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(CopyWatchService.PREFS, Context.MODE_PRIVATE);
        int env = prefs.getInt(ApiEnvironment.PREF_ENV, -1);
        if (env < 0) {
            env = ApiEnvironment.fromLegacy(prefs.getBoolean(ApiEnvironment.LEGACY_PREF_TESTNET, false));
            prefs.edit().putInt(ApiEnvironment.PREF_ENV, env).apply();
        }
        int normalized = ApiEnvironment.normalize(env);
        if (normalized == ApiEnvironment.TESTNET) {
            normalized = ApiEnvironment.DEMO;
            prefs.edit().putInt(ApiEnvironment.PREF_ENV, normalized).apply();
        }
        return normalized;
    }

    FuturesApi(Context context) {
        this(context, false);
    }

    /** realMarketOnly=true 时，公开行情接口固定走真实盘（fapi.binance.com），不受模拟盘/测试网开关影响。
     *  实时价、合约精度这些公开数据必须来自真实盘，否则模拟盘不存在的品种（SNDK、CL 等）会一直「等待报价」。 */
    FuturesApi(Context context, boolean realMarketOnly) {
        this(context, environment(context), realMarketOnly);
    }

    /** 指定环境（用于核对历史台账：即使当前切到别的环境，也要用当时那套 Key 查订单）。 */
    static FuturesApi forEnvironment(Context context, int env) {
        return new FuturesApi(context, env, false);
    }

    private FuturesApi(Context context, int env, boolean realMarketOnly) {
        SharedPreferences prefs = context.getSharedPreferences(CopyWatchService.PREFS, Context.MODE_PRIVATE);
        this.env = realMarketOnly ? ApiEnvironment.REAL : ApiEnvironment.normalize(env);
        this.testnet = this.env == ApiEnvironment.TESTNET;
        this.demo = this.env == ApiEnvironment.DEMO;
        this.apiHost = demo ? DEMO_HOST : testnet ? TESTNET_HOST : API_HOST;
        if (testnet) this.frontHost = TESTNET_FRONT;
        else if (!demo && CopyWatchService.frontEnabled(prefs)) this.frontHost = CopyWatchService.savedFrontHost(prefs);
        else this.frontHost = null;
        this.proxy = CopyWatchService.savedProxy(prefs);
        this.apiKey = ApiKeyStore.apiKey(context, this.env);
        this.secret = ApiKeyStore.secret(context, this.env);
    }

    boolean testnet() {
        return testnet;
    }

    boolean demo() {
        return demo;
    }

    int env() {
        return env;
    }

    boolean ready() {
        return !apiKey.isEmpty() && !secret.isEmpty();
    }

    /** 用服务器时间校准本机时间差；签名接口对时间偏差敏感（-1021）。 */
    void syncTime() throws IOException {
        JSONObject payload = publicGet("/fapi/v1/time", "");
        long server = payload.optLong("serverTime", 0L);
        if (server > 0) timeOffsetMs = server - System.currentTimeMillis();
    }

    JSONObject account() throws IOException {
        return signedGet("/fapi/v2/account", "");
    }

    JSONArray positions() throws IOException {
        JSONObject payload = send("GET", "/fapi/v2/positionRisk", "", true, BinanceFrontRoute.CHANNEL_TRADE);
        JSONArray array = payload.optJSONArray("data");
        return array == null ? new JSONArray() : array;
    }

    /** 合约精度表（公开）：自动跟单取 LOT_SIZE / MIN_NOTIONAL 用，遵循当前网络路由（代理 / 前置 / 直连）。 */
    JSONObject exchangeInfo() throws IOException {
        return send("GET", "/fapi/v1/exchangeInfo", "", false, BinanceFrontRoute.CHANNEL_DEFAULT, 25000);
    }

    /** 各交易对的杠杆档位（签名 GET）：用于按名义金额查该币最多允许多少倍。 */
    JSONArray leverageBrackets() throws IOException {
        JSONObject payload = send("GET", "/fapi/v1/leverageBracket", "", true, BinanceFrontRoute.CHANNEL_TRADE);
        JSONArray array = payload.optJSONArray("data");
        return array == null ? new JSONArray() : array;
    }

    /** 合约资金流水（签名 GET /fapi/v1/income）：startTime/endTime 毫秒，page 从 1 开始，limit<=1000。 */
    JSONArray income(long startTime, long endTime, int page, int limit) throws IOException {
        StringBuilder query = new StringBuilder();
        if (startTime > 0) query.append("startTime=").append(startTime);
        if (endTime > 0) {
            if (query.length() > 0) query.append('&');
            query.append("endTime=").append(endTime);
        }
        if (query.length() > 0) query.append('&');
        query.append("page=").append(page).append("&limit=").append(limit);
        JSONObject payload = send("GET", "/fapi/v1/income", query.toString(), true, BinanceFrontRoute.CHANNEL_TRADE);
        JSONArray array = payload.optJSONArray("data");
        return array == null ? new JSONArray() : array;
    }

    /** 下单前取单品种真实盘成交价（公开）：走交易专用通道、8 秒读超时，避免和行情轮询挤在一起。 */
    JSONObject tickerPriceForOrder(String symbol) throws IOException {
        return send("GET", "/fapi/v1/ticker/price", "symbol=" + enc(symbol), false,
            BinanceFrontRoute.CHANNEL_TRADE, 8000);
    }

    /** 双向持仓模式下 positionSide=LONG/SHORT；单向模式用 BOTH。 */
    boolean dualSide() throws IOException {
        JSONObject payload = signedGet("/fapi/v1/positionSide/dual", "");
        return payload.optBoolean("dualSidePosition", false);
    }

    /** 实时标记价格 + 24 小时涨跌：GET /fapi/v1/ticker/24hr?symbols=["BTCUSDT",...]（公开，无需 Key）。 */
    /** 实时成交价（轻量）：GET /fapi/v1/ticker/price?symbol=BTCUSDT（公开，无需 Key）。 */
    JSONObject tickerPrice(String symbol) throws IOException {
        return tickerPrice(symbol, BinanceFrontRoute.CHANNEL_QUOTES);
    }

    /** 同上，走指定通道（多个品种并行时各用一条独立连接）。 */
    JSONObject tickerPrice(String symbol, String channel) throws IOException {
        return publicGet("/fapi/v1/ticker/price", "symbol=" + enc(symbol), channel);
    }

    /** 一次拉多个品种的实时价：GET /fapi/v1/ticker/price?symbols=["A","B"]（一个请求替代 N 个）。 */
    JSONObject tickerPrices(String symbolsJson) throws IOException {
        return publicGet("/fapi/v1/ticker/price", "symbols=" + enc(symbolsJson));
    }

    JSONObject ticker24(String symbolsJson) throws IOException {
        return publicGet("/fapi/v1/ticker/24hr", "symbols=" + enc(symbolsJson));
    }

    /** 查询单笔订单（用于「下单记录」里核对交易所真实状态）。 */
    JSONObject order(String symbol, String orderId) throws IOException {
        return signedGet("/fapi/v1/order", "symbol=" + enc(symbol) + "&orderId=" + enc(orderId));
    }

    /**
     * 市价单。quantity 必须已经按交易所精度取整。
     * positionSide 在双向模式必须给 LONG/SHORT；单向模式给 BOTH 且用 reduceOnly 表示平仓。
     */
    JSONObject marketOrder(String symbol, String side, String positionSide, String quantity,
            boolean reduceOnly, String clientId) throws IOException {
        StringBuilder form = new StringBuilder();
        form.append("symbol=").append(enc(symbol))
            .append("&side=").append(side)
            .append("&type=MARKET")
            .append("&quantity=").append(quantity)
            .append("&newOrderRespType=RESULT");
        if (positionSide != null && !positionSide.isEmpty() && !"BOTH".equals(positionSide)) {
            form.append("&positionSide=").append(positionSide);
        } else if (reduceOnly) {
            form.append("&reduceOnly=true");
        }
        if (clientId != null && !clientId.isEmpty()) form.append("&newClientOrderId=").append(enc(clientId));
        return signedPost("/fapi/v1/order", form.toString());
    }

    /** 修改合约杠杆（签名 POST）：下单前把该交易对设成固定金额模式换算出的倍数。 */
    JSONObject setLeverage(String symbol, int leverage) throws IOException {
        return signedPost("/fapi/v1/leverage", "symbol=" + enc(symbol) + "&leverage=" + leverage);
    }

    // ---- 内部实现 ----

    private JSONObject publicGet(String path, String query) throws IOException {
        return send("GET", path, query, false, BinanceFrontRoute.CHANNEL_QUOTES);
    }

    private JSONObject publicGet(String path, String query, String channel) throws IOException {
        return send("GET", path, query, false, channel);
    }

    private JSONObject signedGet(String path, String query) throws IOException {
        return send("GET", path, query, true, BinanceFrontRoute.CHANNEL_TRADE);
    }

    private JSONObject signedPost(String path, String query) throws IOException {
        return send("POST", path, query, true, BinanceFrontRoute.CHANNEL_TRADE);
    }

    private JSONObject send(String method, String path, String query, boolean signed, String channel) throws IOException {
        return send(method, path, query, signed, channel, -1);
    }

    private JSONObject send(String method, String path, String query, boolean signed, String channel,
            int readTimeoutOverride) throws IOException {
        String finalQuery = signed ? sign(query) : query;
        byte[] payload = "POST".equals(method) ? finalQuery.getBytes(StandardCharsets.UTF_8) : null;
        // POST 的参数只能出现在表单体里：此前 URL 又拼了一遍同一份 query，服务器把 query+body 合并后
        // 验签对不上，下单接口固定返回 -1022（查询类 GET 不走这里所以正常）。
        String url = payload != null ? path : (finalQuery.isEmpty() ? path : path + "?" + finalQuery);

        Map<String, String> headers = new LinkedHashMap<>();
        if (!apiKey.isEmpty()) headers.put("X-MBX-APIKEY", apiKey);
        if (payload != null) headers.put("Content-Type", "application/x-www-form-urlencoded");

        BinanceFrontRoute.Response response;
        try {
            // 单品种并行 lane（quote0..quote7）：读超时 1000ms。整拍截止 600ms，超过 1000ms 的价格
            // 必然已被判 stale 丢弃；继续等只会占住这条 lane，让下一拍的同一品种排在它后面（真机
            // 出现过 1.4~1.7s 的连环延迟）。到 1s 就断开重连，下一拍立即换新连接。
            // 普通报价/补齐通道（quotes/docs）保留 1500ms：补齐是在拍尾串行跑，允许稍慢。
            // 签名接口（trade）12 秒：下单、查单、账户查询不能被行情通道的短超时误杀。
            boolean perLaneQuote = channel.startsWith("quote") && channel.length() > 5
                && Character.isDigit(channel.charAt(5));
            int readTimeout = readTimeoutOverride > 0 ? readTimeoutOverride
                : perLaneQuote ? 1000
                : ((channel.startsWith("quote") || BinanceFrontRoute.CHANNEL_DOCS.equals(channel)) ? 1500 : 12000);
            if (proxy != null) {
                // 有显式代理时优先走代理：模拟交易(demo)没有可用 CloudFront 前置，只能靠直连/代理。
                response = directRequest(proxy, apiHost, headers, method, url, payload, 8000, readTimeout);
            } else if (demo) {
                // 模拟交易内置直连线路：换 SNI 连它的 AWS 接入 IP，Host 仍是 demo-fapi，不用 VPN。
                response = BinanceFrontRoute.demoRequest(headers, method, url, payload, 8000, readTimeout);
            } else if (frontHost != null && !frontHost.trim().isEmpty()) {
                response = BinanceFrontRoute.request(frontHost, apiHost, headers, method, url, payload, 8000, readTimeout,
                    channel);
            } else {
                response = directRequest(null, apiHost, headers, method, url, payload, 8000, readTimeout);
            }
        } catch (IOException failure) {
            String detail = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
            String hint = demo && proxy == null
                ? "；模拟交易内置直连线路暂时连不上，请稍后重试或到「设置 → 网络」配置代理" : "";
            throw new IOException("连接币安合约接口失败：" + detail + hint);
        }
        if (response.status < 200 || response.status >= 300) {
            // 4xx 是「品种不存在/已下线」这类确定性错误（不该重试），5xx/网络错另说。
            String tag = response.status >= 400 && response.status < 500 ? "HTTP 4xx " : "";
            String message = describe(response.status, response.body);
            if (testnet && message.contains("-2015")) {
                message += "；测试网 Key 必须来自 testnet.binancefuture.com，币安 App「模拟交易」(demo.binance.com) 的 Key 不通用";
            } else if (demo && message.contains("-2015")) {
                message += "；模拟交易 Key 必须来自币安 App「模拟交易」，与真实盘/老测试网不通用";
            }
            throw new IOException(tag + message);
        }
        String body = response.body == null ? "" : response.body.trim();
        if (!body.startsWith("{") && !body.startsWith("[")) {
            throw new IOException("合约接口未返回 JSON（可能需要重新校准前置主机）");
        }
        try {
            if (body.startsWith("[")) {
                JSONObject wrapper = new JSONObject();
                wrapper.put("data", new JSONArray(body));
                return wrapper;
            }
            return new JSONObject(body);
        } catch (Exception failure) {
            throw new IOException("合约接口返回无法解析：" + body.substring(0, Math.min(80, body.length())));
        }
    }

    /** 直连 / 显式代理：用于模拟交易(demo-fapi)以及关闭前置或配置代理的情况。 */
    private BinanceFrontRoute.Response directRequest(Proxy proxy, String host, Map<String, String> headers,
            String method, String pathAndQuery, byte[] payload, int connectTimeoutMs, int readTimeoutMs)
            throws IOException {
        URL url = new URL("https://" + host + pathAndQuery);
        HttpURLConnection connection = (HttpURLConnection) (proxy == null
            ? url.openConnection() : url.openConnection(proxy));
        long startedAt = System.nanoTime();
        try {
            connection.setConnectTimeout(connectTimeoutMs);
            connection.setReadTimeout(readTimeoutMs);
            connection.setUseCaches(false);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod(method);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) BinanceCopyAlert/0.4");
            if (headers != null) {
                for (Map.Entry<String, String> entry : headers.entrySet()) {
                    if (entry.getKey() == null || entry.getValue() == null) continue;
                    if (entry.getKey().startsWith("__")) continue;
                    connection.setRequestProperty(entry.getKey(), entry.getValue());
                }
            }
            if (payload != null) {
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(payload.length);
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(payload);
                }
            }
            int status = connection.getResponseCode();
            InputStream input = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            if (input != null) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (body.size() + count > 4_000_000) throw new IOException("接口响应过大");
                    body.write(buffer, 0, count);
                }
                input.close();
            }
            long rttMs = Math.max(0L, (System.nanoTime() - startedAt) / 1_000_000L);
            return new BinanceFrontRoute.Response(status, body.toString("UTF-8"), rttMs);
        } finally {
            connection.disconnect();
        }
    }

    private String sign(String query) throws IOException {
        long timestamp = System.currentTimeMillis() + timeOffsetMs;
        String base = (query == null || query.isEmpty()) ? "" : query + "&";
        String payload = base + "timestamp=" + timestamp + "&recvWindow=5000";
        return payload + "&signature=" + hmac(payload);
    }

    private String hmac(String payload) throws IOException {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] raw = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(raw.length * 2);
            for (byte b : raw) {
                String part = Integer.toHexString(b & 0xFF);
                if (part.length() == 1) hex.append('0');
                hex.append(part);
            }
            return hex.toString();
        } catch (Exception failure) {
            throw new IOException("签名失败：" + failure.getMessage());
        }
    }

    private static String enc(String value) {
        try {
            return URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (Exception ignored) {
            return value == null ? "" : value;
        }
    }

    /** 把币安错误码翻成能看懂的说明，保留原始 code 便于排查。 */
    static String describe(int status, String body) {
        String code = "";
        String message = "";
        try {
            JSONObject error = new JSONObject(body == null ? "{}" : body.trim());
            code = error.optString("code", "");
            message = error.optString("msg", "");
        } catch (Exception ignored) {
        }
        String hint;
        switch (code) {
            case "-2014": hint = "API Key 格式无效"; break;
            case "-2015": hint = "Key 无效、IP 不在白名单，或没有合约权限"; break;
            case "-1022": hint = "签名不对，Secret 可能填错"; break;
            case "-1021": hint = "本机时间与服务器偏差过大"; break;
            case "-2019": hint = "保证金不足"; break;
            case "-4164": hint = "数量精度不符，需要按交易所步进取整"; break;
            case "-1121": hint = "交易对不存在或当前环境未上线"; break;
            case "-4046": hint = "没有可平仓位（reduceOnly 订单被拒）"; break;
            case "-4028": hint = "杠杆倍数不被接受（可能超过该交易对允许的最大倍数）"; break;
            case "-4061": hint = "下单方向与持仓模式不匹配（单向/双向）"; break;
            default: hint = message.isEmpty() ? "接口返回 " + status : message;
        }
        return hint + (code.isEmpty() ? "" : "（" + code + "）");
    }
}
