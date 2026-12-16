package com.April.binancecopyalert;

import java.net.InetSocketAddress;
import java.net.Proxy;

/** Explicit per-app proxy configuration. No proxy discovery, credentials, or system-wide changes. */
final class BinanceProxyConfig {
    private BinanceProxyConfig() {}

    static Proxy parse(String kind, String host, String portText) {
        String cleanHost = host == null ? "" : host.trim();
        String cleanPort = portText == null ? "" : portText.trim();
        if (cleanHost.startsWith("[") && cleanHost.endsWith("]") && cleanHost.length() > 2) {
            cleanHost = cleanHost.substring(1, cleanHost.length() - 1);
        }
        if (cleanHost.isEmpty() || cleanHost.length() > 253 || cleanHost.contains("://")
                || cleanHost.indexOf('/') >= 0 || cleanHost.indexOf('@') >= 0) {
            throw new IllegalArgumentException("请填写有效的代理主机名或 IP 地址");
        }
        for (int i = 0; i < cleanHost.length(); i++) {
            char c = cleanHost.charAt(i);
            if (Character.isWhitespace(c) || Character.isISOControl(c)) {
                throw new IllegalArgumentException("代理主机名不能包含空格或控制字符");
            }
        }
        final int port;
        try { port = Integer.parseInt(cleanPort); }
        catch (NumberFormatException e) { throw new IllegalArgumentException("代理端口须为 1–65535 之间的数字"); }
        if (port < 1 || port > 65535) throw new IllegalArgumentException("代理端口须为 1–65535 之间的数字");

        Proxy.Type type;
        if ("http".equalsIgnoreCase(kind)) type = Proxy.Type.HTTP;
        else if ("socks5".equalsIgnoreCase(kind) || "socks".equalsIgnoreCase(kind)) type = Proxy.Type.SOCKS;
        else throw new IllegalArgumentException("代理类型请选择 HTTP CONNECT 或 SOCKS5");

        // Resolve the proxy hostname on the background request thread, not while drawing the UI.
        return new Proxy(type, InetSocketAddress.createUnresolved(cleanHost, port));
    }
}
