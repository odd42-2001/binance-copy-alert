package com.April.binancecopyalert;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** Confirms the transport actually hands the explicit proxy to URL.openConnection. */
public final class ProxyTransportSelfTest {
    private static Proxy observed;
    private static int checks;

    public static void main(String[] args) throws Exception {
        URL.setURLStreamHandlerFactory(protocol -> "https".equals(protocol) ? new URLStreamHandler() {
            @Override protected URLConnection openConnection(URL url) {
                return new MockConnection(url);
            }
            @Override protected URLConnection openConnection(URL url, Proxy proxy) {
                observed = proxy;
                return new MockConnection(url);
            }
        } : null);
        Proxy proxy = BinanceProxyConfig.parse("socks5", "127.0.0.1", "1080");
        JSONObject response = new BinanceTradeTransport(proxy).page(
            TradeHistorySupport.Target.parse(TradeHistorySupport.DEFAULT_ID), 1, 1);
        require(proxy.equals(observed), "transport passes the explicit proxy to the connection");
        require("000000".equals(response.optString("code")), "transport still parses the response");
        observed = null;
        new BinanceTradeTransport().page(TradeHistorySupport.Target.parse(TradeHistorySupport.DEFAULT_ID), 1, 1);
        require(observed == null, "direct mode passes no proxy");
        System.out.println("ProxyTransportSelfTest: " + checks + " checks passed");
    }

    private static void require(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }

    private static final class MockConnection extends HttpURLConnection {
        private final ByteArrayOutputStream sent = new ByteArrayOutputStream();
        MockConnection(URL url) { super(url); }
        @Override public void connect() { connected = true; }
        @Override public boolean usingProxy() { return false; }
        @Override public void disconnect() {}
        @Override public OutputStream getOutputStream() { return sent; }
        @Override public int getResponseCode() { return 200; }
        @Override public InputStream getInputStream() {
            return new ByteArrayInputStream(("{\"code\":\"000000\",\"data\":{\"list\":[],\"total\":0}}")
                .getBytes(StandardCharsets.UTF_8));
        }
    }
}
