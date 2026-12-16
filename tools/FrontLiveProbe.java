package com.April.binancecopyalert;

import java.nio.charset.StandardCharsets;

/** Manual, read-only live check of the front route. Never run by test.sh. */
public final class FrontLiveProbe {
    public static void main(String[] args) throws Exception {
        String host = BinanceFrontRoute.discoverFrontHost(6000);
        System.out.println("discovered=" + (host.isEmpty() ? "(none)" : host));
        String use = host.isEmpty() ? BinanceFrontRoute.DEFAULT_FRONT_HOST : host;
        TradeHistorySupport.Target target = TradeHistorySupport.Target.parse(TradeHistorySupport.DEFAULT_ID);
        byte[] payload = BinanceTradeTransport.body(target, 1, 1).toString().getBytes(StandardCharsets.UTF_8);
        String path = "/bapi/futures/v1/friendly/future/copy-trade/lead-portfolio/order-history";
        long started = System.currentTimeMillis();
        BinanceFrontRoute.Response response =
            BinanceFrontRoute.request(use, "POST", path, payload, 8000, 14000);
        System.out.println("status=" + response.status + " elapsed=" + (System.currentTimeMillis() - started) + "ms");
        System.out.println("body=" + (response.body.length() > 300 ? response.body.substring(0, 300) : response.body));
    }
}
