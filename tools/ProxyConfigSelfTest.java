package com.April.binancecopyalert;

import java.net.InetSocketAddress;
import java.net.Proxy;

/** Pure JVM checks for the explicit, per-request Binance proxy configuration. */
public final class ProxyConfigSelfTest {
    private static int checks;

    public static void main(String[] args) {
        Proxy http = BinanceProxyConfig.parse("http", "127.0.0.1", "7890");
        require(http.type() == Proxy.Type.HTTP, "http type is HTTP CONNECT");
        InetSocketAddress httpAddress = (InetSocketAddress) http.address();
        require(httpAddress.isUnresolved(), "proxy hostname is resolved on the request thread");
        require("127.0.0.1".equals(httpAddress.getHostString()) && httpAddress.getPort() == 7890,
            "http host and port are preserved");

        Proxy socks = BinanceProxyConfig.parse("socks5", "[::1]", "1080");
        require(socks.type() == Proxy.Type.SOCKS, "socks5 type is SOCKS");
        require("::1".equals(((InetSocketAddress) socks.address()).getHostString()), "IPv6 brackets are stripped");

        reject("", "7890", "http", "empty host");
        reject("proxy.example", "", "http", "empty port");
        reject("proxy.example", "0", "http", "zero port");
        reject("proxy.example", "65536", "http", "oversized port");
        reject("http://proxy.example", "7890", "http", "scheme in host");
        reject("proxy.example", "7890", "ftp", "unknown proxy type");

        System.out.println("ProxyConfigSelfTest: " + checks + " checks passed");
    }

    private static void reject(String host, String port, String type, String message) {
        try {
            BinanceProxyConfig.parse(type, host, port);
        } catch (IllegalArgumentException expected) {
            require(true, message);
            return;
        }
        throw new AssertionError(message);
    }

    private static void require(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
