package com.April.binancecopyalert;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLPeerUnverifiedException;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * 前置通道的轻量探针：一次 HEAD 请求，用来单独量网络往返。
 *
 * <p>为什么不复用 {@link BinanceFrontRoute} 的连接池：那个池是「一条连接串行所有请求」，
 * 探针一旦插进去就会与抓取抢同一条连接（排队时间会被算进延迟，抓取也会被拖慢）。
 * 这里自己开一条短连接，量完即关，对抓取没有任何干扰。
 *
 * <p>两段耗时分开记：
 * <ul>
 *   <li>{@code rtt}：请求发完 → 收到状态行，这才是界面要展示的「网络延迟」；</li>
 *   <li>{@code handshake}：TCP + TLS 握手，界面单独显示「新连接 x ms」，提醒用户
 *       这一发是冷启动，不代表之后的稳定延迟。</li>
 * </ul>
 */
final class FrontProbe {
    private FrontProbe() {}

    static final class Result {
        /** 冷连接总耗时：握手 + 请求往返。 */
        final long coldMs;
        /** 握手（TCP + TLS）耗时。 */
        final long handshakeMs;
        /** 单次请求往返：发出请求到收到状态行。 */
        final long rttMs;

        Result(long coldMs, long handshakeMs, long rttMs) {
            this.coldMs = coldMs;
            this.handshakeMs = handshakeMs;
            this.rttMs = rttMs;
        }
    }

    /** 对前置主机做一次 HEAD；请求本身走 CloudFront，Host 头保持目标站点。 */
    static Result ping(String frontHost, String httpHost, String path, int timeoutMs) throws IOException {
        Socket raw = new Socket();
        SSLSocket tls = null;
        try {
            raw.setTcpNoDelay(true);
            long startedAt = System.nanoTime();
            raw.connect(new InetSocketAddress(frontHost, 443), timeoutMs);
            raw.setSoTimeout(timeoutMs);
            SSLSocketFactory factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
            tls = (SSLSocket) factory.createSocket(raw, frontHost, 443, true);
            boolean verifyAfterHandshake = false;
            try {
                SSLParameters parameters = tls.getSSLParameters();
                parameters.setEndpointIdentificationAlgorithm("HTTPS");
                parameters.setServerNames(Collections.singletonList(new SNIHostName(frontHost)));
                tls.setSSLParameters(parameters);
            } catch (NoSuchMethodError | NoClassDefFoundError legacy) {
                // Android 6 缺少上述 API；仍须在写入任何 HTTP 数据之前验证 TLS 主机名。
                verifyAfterHandshake = true;
            }
            tls.setSoTimeout(timeoutMs);
            tls.startHandshake();
            if (verifyAfterHandshake
                    && !HttpsURLConnection.getDefaultHostnameVerifier().verify(frontHost, tls.getSession())) {
                throw new SSLPeerUnverifiedException("前置主机证书域名不匹配");
            }
            long handshakeMs = Math.max(0L, (System.nanoTime() - startedAt) / 1_000_000L);

            String head = "HEAD " + path + " HTTP/1.1\r\n"
                + "Host: " + httpHost + "\r\n"
                + "Origin: https://" + httpHost + "\r\n"
                + "clienttype: web\r\n"
                + "Accept: */*\r\n"
                + "Connection: close\r\n\r\n";
            long requestAt = System.nanoTime();
            OutputStream output = tls.getOutputStream();
            output.write(head.getBytes(StandardCharsets.ISO_8859_1));
            output.flush();
            String status = readLine(new BufferedInputStream(tls.getInputStream(), 2048));
            if (status == null || !status.startsWith("HTTP/")) throw new IOException("探针未收到有效响应");
            long rttMs = Math.max(0L, (System.nanoTime() - requestAt) / 1_000_000L);
            long coldMs = Math.max(0L, (System.nanoTime() - startedAt) / 1_000_000L);
            return new Result(coldMs, handshakeMs, rttMs);
        } finally {
            try { if (tls != null) tls.close(); else raw.close(); } catch (Exception ignored) {}
        }
    }

    /** 经显式代理（或直连）测一次 HTTPS 请求：代理模式与直连模式的延迟测试走这里。 */
    static Result pingHttp(Proxy proxy, String host, String path, int timeoutMs) throws IOException {
        URL url = new URL("https://" + host + path);
        HttpURLConnection connection = (HttpURLConnection) (proxy == null
            ? url.openConnection() : url.openConnection(proxy));
        try {
            connection.setConnectTimeout(timeoutMs);
            connection.setReadTimeout(timeoutMs);
            connection.setUseCaches(false);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("GET");
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) BinanceCopyAlert/0.4");
            long startedAt = System.nanoTime();
            connection.connect();
            long handshakeMs = Math.max(0L, (System.nanoTime() - startedAt) / 1_000_000L);
            long requestAt = System.nanoTime();
            int status = connection.getResponseCode();
            long rttMs = Math.max(0L, (System.nanoTime() - requestAt) / 1_000_000L);
            if (status < 200 || status >= 400) throw new IOException("接口返回 HTTP " + status);
            long coldMs = Math.max(0L, (System.nanoTime() - startedAt) / 1_000_000L);
            return new Result(coldMs, handshakeMs, rttMs);
        } finally {
            connection.disconnect();
        }
    }

    private static String readLine(InputStream input) throws IOException {
        StringBuilder text = new StringBuilder();
        while (text.length() < 512) {
            int b = input.read();
            if (b < 0) break;
            if (b == '\n') break;
            if (b != '\r') text.append((char) b);
        }
        return text.length() == 0 ? null : text.toString();
    }

    /**
     * 从 DoH 的 CNAME 答案里取当前的前置主机名：发行版轮换后旧主机名会失效，
     * 抓取失败时才去发现太被动，界面上的「重新发现」按钮需要有可复用的实现。
     */
    static String discover(int timeoutMs) {
        // 复用既有实现：它已按 DoH JSON 的 Answer 段取出第一个 CNAME 目标并做安全校验。
        return BinanceFrontRoute.discoverFrontHost(timeoutMs);
    }
}
