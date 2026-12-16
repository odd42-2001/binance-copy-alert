package com.April.binancecopyalert;

import java.net.Proxy;
import org.json.JSONObject;

/** One bounded, read-only connectivity check. It never logs in, trades, or changes state. */
final class BinanceConnectivityProbe {
    private BinanceConnectivityProbe() {}

    static final class Result {
        final boolean networkReachable;
        final boolean apiAccepted;
        final String detail;
        final long elapsedMs;

        Result(boolean networkReachable, boolean apiAccepted, String detail, long elapsedMs) {
            this.networkReachable = networkReachable;
            this.apiAccepted = apiAccepted;
            this.detail = detail;
            this.elapsedMs = elapsedMs;
        }

        boolean ok() { return networkReachable && apiAccepted; }
    }

    static Result check(String targetInput, Proxy proxy) { return check(targetInput, proxy, null); }

    static Result check(String targetInput, Proxy proxy, String frontHost) {
        long started = System.currentTimeMillis();
        TradeHistorySupport.Target target = TradeHistorySupport.Target.parse(targetInput);
        if (target == null) return new Result(false, false, "跟单地址或编号无效", 0L);
        try {
            JSONObject payload = new BinanceTradeTransport(proxy, frontHost).page(target, 1, 1);
            String code = payload.has("code") && !payload.isNull("code") ? String.valueOf(payload.opt("code")) : "";
            boolean accepted = code.isEmpty() || "0".equals(code) || "000000".equals(code) || "200".equals(code);
            if (!accepted) {
                return new Result(true, false, "已到达币安，但接口返回代码 " + code, System.currentTimeMillis() - started);
            }
            return new Result(true, true, "已到达币安，返回 JSON（code " + (code.isEmpty() ? "未提供" : code) + "）",
                System.currentTimeMillis() - started);
        } catch (Exception e) {
            return new Result(false, false, friendly(e), System.currentTimeMillis() - started);
        }
    }

    private static String friendly(Exception e) {
        String name = e.getClass().getSimpleName();
        String message = e.getMessage() == null ? "" : e.getMessage().trim();
        if (e instanceof java.net.SocketTimeoutException) return "连接超时（网络路径没有在限定时间内建立连接）";
        if (e instanceof java.net.UnknownHostException) return "域名或代理主机无法解析";
        if (e instanceof java.net.ConnectException) return "连接被拒绝或无法建立";
        if (message.isEmpty()) return name;
        return message.length() > 120 ? message.substring(0, 120) : message;
    }
}
