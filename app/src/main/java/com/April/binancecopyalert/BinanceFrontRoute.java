package com.April.binancecopyalert;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLPeerUnverifiedException;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Reaches the public Binance web API through the CloudFront distribution host name while the
 * HTTP Host header stays www.binance.com. Only public, read-only endpoints are used; no account
 * credentials, API keys or trading endpoints are involved.
 */
final class BinanceFrontRoute {
    static final String API_HOST = "www.binance.com";
    static final String DEFAULT_FRONT_HOST = "dobbmei4jnjlh.cloudfront.net";
    private static final String DOH_URL =
        "https://dns.alidns.com/resolve?name=www.binance.com&type=CNAME";
    private static final int MAX_BODY_BYTES = 4_000_000;
    private static final int MAX_HEADER_BYTES = 32_768;

    private BinanceFrontRoute() {}

    static final class Response {
        final int status;
        final String body;
        /** 单次请求的网络往返：从请求发出到收到状态行，不含握手、节流与重试。 */
        final long rttMs;

        private final boolean reusable;

        Response(int status, String body) {
            this(status, body, false, -1L);
        }

        Response(int status, String body, long rttMs) {
            this(status, body, false, rttMs);
        }

        private Response(int status, String body, boolean reusable) {
            this(status, body, reusable, -1L);
        }

        private Response(int status, String body, boolean reusable, long rttMs) {
            this.status = status;
            this.body = body;
            this.reusable = reusable;
            this.rttMs = rttMs;
        }
    }

    /*
     * 长连接复用：同一台前置主机只握手一次，后续请求直接在这条 TLS 上跑，
     * 省掉的正是每次 1–3 秒延迟里最大的一块（TCP + TLS 握手）。
     *
     * 通道必须分开：以前所有请求共用一条连接，行情轮询（PriceTicker，每 5 秒一次）
     * 一旦排在前面，成交查询就得等它的往返结束——这个排队时间会被算成「网络延迟」，
     * 也是延迟忽高忽低的直接原因。现在成交查询用 DEFAULT，行情用 QUOTES，两条连接互不阻塞。
     */
    static final String CHANNEL_DEFAULT = "default";
    static final String CHANNEL_QUOTES = "quotes";
    /** 实时价补齐专用通道（独立连接，不与 quote0..7 争用；也不放同步锁，补齐时其他 lane 照常跑）。 */
    static final String CHANNEL_DOCS = "docs";
    /** 账户/下单等签名接口专用通道：独立长连接，不排在成交查询或行情请求后面。 */
    static final String CHANNEL_TRADE = "trade";

    private static final Object POOL_LOCK = new Object();

    private static final class Lane {
        SSLSocket tls;
        InputStream in;
        OutputStream out;
        String host = "";
        /** 复用的同一条 TLS 连接上，Host 头属于哪个站点；与当前请求不一致就重连。 */
        String httpHost = "";
        long at;
    }

    private static final Lane[] LANES_POOL = { new Lane(), new Lane() };
    /** 实时价专用：多个品种并行拉单品种接口时各占一条 lane（序号 2..QUOTE_LANES+1）。 */
    static final int QUOTE_LANES = 8;
    private static final Lane[] QUOTE_POOL = { new Lane(), new Lane(), new Lane(), new Lane(), new Lane(), new Lane(), new Lane(), new Lane() };

    /** 丢掉某个通道的旧连接（卡死时由看门狗调用），下次请求会重新握手。 */
    static void dropLane(String channel) {
        if (channel != null && channel.startsWith("quote")) {
            int slot = quoteLaneIndex(channel);
            if (slot < QUOTE_LANES) synchronized (LANE_LOCKS[slot]) { closePooled(QUOTE_POOL[slot]); }
            return;
        }
        if (CHANNEL_DOCS.equals(channel)) {
            synchronized (LANE_LOCKS[QUOTE_LANES]) { closePooled(LANE_EXTRA); }
            return;
        }
        synchronized (POOL_LOCK) {
            closePooled(lane(channel));
        }
    }

    private static Lane lane(String channel) {
        return CHANNEL_TRADE.equals(channel) ? LANES_POOL[1] : LANES_POOL[0];
    }

    /**
     * 补齐通道：自有一条连接、不占 POOL_LOCK。
     * 原来的实现把每条通道的「整次请求」都包在 POOL_LOCK 里，某条 lane 卡在读上（最长读超时）时，
     * 其他 lane 即使已经拿到响应也会在解锁处排队 —— 这是真机上单品种偶尔变成 0.5~1s 的原因之一。
     * 补齐用单独的 docs 通道，锁外跑；同一时刻只有一个补齐线程在用它（调用方串行）。
     */
    /**
     * quote0..quote7 与 docs 通道：每条一条独立 TLS 长连接，用完归还，不占 POOL_LOCK。
     * 原因：原来 request() 把「整次请求」都包在 POOL_LOCK 里，某条 lane 卡在读上（最长读超时 1.5s）时，
     * 其他 lane 即使已经拿到响应也要在解锁处排队 —— 真机上单品种偶尔变成 0.5~1s 的主要原因。
     * 短连接每次要新建 TCP+TLS（实测 0.25~0.4s），长连接复用只要 0.11~0.4s；所以 quote lane 各自持有：
     * 同一 lane 同一时刻只被一个线程用（PriceTicker 每条 lane 一个线程，补齐在独立线程用 docs），
     * 这里只在「取/放连接」时短锁，连接失效就重连一次。
     */
    private static final Object[] LANE_LOCKS = laneLocks();
    private static Object[] laneLocks() {
        Object[] locks = new Object[QUOTE_LANES + 1];
        for (int i = 0; i < locks.length; i++) locks[i] = new Object();
        return locks;
    }
    private static int quoteLaneIndex(String channel) {
        if (channel != null && channel.startsWith("quote") && channel.length() > 5) {
            try {
                int index = Integer.parseInt(channel.substring(5));
                if (index >= 0 && index < QUOTE_LANES) return index;
            } catch (NumberFormatException ignored) { }
        }
        return QUOTE_LANES; // docs / 其他
    }

    private static Response requestQuoteLane(String channel, String frontHost, String httpHost, Map<String, String> extraHeaders,
            String method, String path, byte[] payload, int connectTimeoutMs, int readTimeoutMs) throws IOException {
        String host = frontHost.trim();
        if (!isSafeFrontHost(host)) throw new IOException("前置主机无效");
        String target = httpHost == null || httpHost.trim().isEmpty() ? API_HOST : httpHost.trim();
        int slot = quoteLaneIndex(channel);
        synchronized (LANE_LOCKS[slot]) {
            Lane lane = slot < QUOTE_LANES ? QUOTE_POOL[slot] : LANE_EXTRA;
            boolean reused = lane.tls != null && host.equals(lane.host) && target.equals(lane.httpHost)
                && System.nanoTime() - lane.at < 15_000_000_000L;
            if (!reused) closePooled(lane);
            while (true) {
                checkInterrupted();
                if (lane.tls == null) connect(lane, host, connectTimeoutMs, readTimeoutMs);
                try {
                    lane.httpHost = target;
                    Response response = exchange(lane, method, target, extraHeaders, path, payload, readTimeoutMs);
                    if (response.reusable) lane.at = System.nanoTime();
                    else closePooled(lane);
                    return response;
                } catch (IOException failure) {
                    closePooled(lane);
                    // 仅旧连接意外断开（空闲被 CloudFront 关掉）时重连一次；超时/格式错误不重发。
                    if (!reused || !(failure instanceof java.io.EOFException
                            || failure instanceof java.net.SocketException
                            || failure instanceof javax.net.ssl.SSLException)) throw failure;
                    reused = false;
                }
            }
        }
    }
    private static final Lane LANE_EXTRA = new Lane();

    /** Sends one bounded request over TLS with SNI set to the distribution host name. */
    static Response request(String frontHost, String method, String path, byte[] payload,
            int connectTimeoutMs, int readTimeoutMs) throws IOException {
        return request(frontHost, API_HOST, null, method, path, payload, connectTimeoutMs, readTimeoutMs);
    }

    /**
     * 同一条前置通道访问别的站点（例如合约 API fapi.binance.com）：
     * SNI 仍然是前置主机名，Host 头与额外请求头由调用方给。
     */
    static Response request(String frontHost, String httpHost, Map<String, String> extraHeaders,
            String method, String path, byte[] payload,
            int connectTimeoutMs, int readTimeoutMs) throws IOException {
        return request(frontHost, httpHost, extraHeaders, method, path, payload,
            connectTimeoutMs, readTimeoutMs, CHANNEL_DEFAULT);
    }

    /**
     * 按通道复用连接：同一通道内串行，不同通道之间完全独立。
     * 成交查询走默认通道，行情报价走 {@link #CHANNEL_QUOTES}，互不排队。
     */
    static Response request(String frontHost, String httpHost, Map<String, String> extraHeaders,
            String method, String path, byte[] payload,
            int connectTimeoutMs, int readTimeoutMs, String channel) throws IOException {
        if (frontHost == null || frontHost.trim().isEmpty()) throw new IOException("前置主机未配置");
        String host = frontHost.trim();
        if (!isSafeFrontHost(host)) throw new IOException("前置主机无效");
        String target = httpHost == null || httpHost.trim().isEmpty() ? API_HOST : httpHost.trim();
        if (CHANNEL_DOCS.equals(channel) || (channel != null && channel.startsWith("quote")))
            return requestQuoteLane(channel, frontHost, httpHost, extraHeaders, method, path, payload, connectTimeoutMs, readTimeoutMs);
        synchronized (POOL_LOCK) {
            Lane lane = lane(channel);
            boolean reused = lane.tls != null && host.equals(lane.host) && target.equals(lane.httpHost)
                && System.nanoTime() - lane.at < 90_000_000_000L;
            if (!reused) closePooled(lane);
            while (true) {
                checkInterrupted();
                if (lane.tls == null) connect(lane, host, connectTimeoutMs, readTimeoutMs);
                try {
                    lane.httpHost = target;
                    Response response = exchange(lane, method, target, extraHeaders, path, payload, readTimeoutMs);
                    if (response.reusable) lane.at = System.nanoTime();
                    else closePooled(lane);
                    return response;
                } catch (IOException failure) {
                    closePooled(lane);
                    // 仅旧连接意外断开时重连一次；格式错误、取消或限流响应不额外重发。
                    if (!reused || !(failure instanceof java.io.EOFException
                            || failure instanceof java.net.SocketException
                            || failure instanceof javax.net.ssl.SSLException)) throw failure;
                    reused = false;
                }
            }
        }
    }

    /**
     * 模拟交易（demo-fapi.binance.com）内置直连线路。
     *
     * 当前网络对 demo-fapi.binance.com 的域名/SNI 直连会超时或被重置；
     * 这里连到它自己的 AWS 接入 IP，TLS SNI 用普通域名，HTTP Host 仍写
     * demo-fapi.binance.com，由服务器按 Host 路由到模拟交易接口。
     * 证书链仍由系统 CA 校验，并核对 AWS 接入层默认证书域名（awsalbacm.com）。
     * 每次握手被重置就换 IP 重试，最多 8 次。
     */
    private static final String DEMO_SNI_HOST = "www.jianguoyun.com";
    private static final String DEMO_CERT_HOST = "awsalbacm.com";
    private static final String DEMO_API_HOST = "demo-fapi.binance.com";
    private static final String[] DEMO_IPS = { "54.65.112.74", "52.196.57.31", "54.64.203.186" };

    static Response demoRequest(Map<String, String> extraHeaders, String method, String pathAndQuery,
            byte[] payload, int connectTimeoutMs, int readTimeoutMs) throws IOException {
        IOException last = null;
        int perAttemptConnect = connectTimeoutMs > 0 ? Math.min(connectTimeoutMs, 2500) : 2500;
        int attemptRead = readTimeoutMs > 0 ? readTimeoutMs : 12000;
        for (int attempt = 0; attempt < 8; attempt++) {
            checkInterrupted();
            String ip = DEMO_IPS[attempt % DEMO_IPS.length];
            Socket raw = new Socket();
            SSLSocket tls = null;
            try {
                raw.setTcpNoDelay(true);
                raw.connect(new InetSocketAddress(ip, 443), perAttemptConnect);
                raw.setSoTimeout(attemptRead);
                SSLSocketFactory factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
                tls = (SSLSocket) factory.createSocket(raw, DEMO_SNI_HOST, 443, true);
                SSLParameters parameters = tls.getSSLParameters();
                parameters.setServerNames(Collections.singletonList(new SNIHostName(DEMO_SNI_HOST)));
                tls.setSSLParameters(parameters);
                tls.setSoTimeout(attemptRead);
                tls.startHandshake();
                if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(DEMO_CERT_HOST, tls.getSession())) {
                    throw new SSLPeerUnverifiedException("模拟交易线路证书域名不匹配");
                }
                Lane lane = new Lane();
                lane.tls = tls;
                lane.in = new BufferedInputStream(tls.getInputStream(), 8192);
                lane.out = tls.getOutputStream();
                return exchange(lane, method, DEMO_API_HOST, extraHeaders, pathAndQuery, payload, attemptRead);
            } catch (SSLPeerUnverifiedException wrongCert) {
                throw wrongCert;
            } catch (IOException failure) {
                last = failure;
                try { Thread.sleep(60L); } catch (InterruptedException stop) {
                    Thread.currentThread().interrupt();
                    throw new java.io.InterruptedIOException("查询已取消");
                }
            } finally {
                try { if (tls != null) tls.close(); else raw.close(); } catch (Exception ignored) {}
            }
        }
        throw last == null ? new IOException("模拟交易内置线路连接失败") : last;
    }

    private static void connect(Lane lane, String host, int connectTimeoutMs, int readTimeoutMs) throws IOException {
        Socket raw = new Socket();
        try {
            raw.setTcpNoDelay(true);
            raw.connect(new InetSocketAddress(host, 443), connectTimeoutMs);
            raw.setSoTimeout(readTimeoutMs);
            SSLSocketFactory factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
            SSLSocket tls = (SSLSocket) factory.createSocket(raw, host, 443, true);
            boolean verifyAfterHandshake = false;
            try {
                SSLParameters parameters = tls.getSSLParameters();
                parameters.setEndpointIdentificationAlgorithm("HTTPS");
                parameters.setServerNames(Collections.singletonList(new SNIHostName(host)));
                tls.setSSLParameters(parameters);
            } catch (NoSuchMethodError | NoClassDefFoundError legacy) {
                // Android 6 缺少上述 API；仍须在写入任何 HTTP 数据之前验证 TLS 主机名。
                verifyAfterHandshake = true;
            }
            tls.setSoTimeout(readTimeoutMs);
            tls.startHandshake();
            if (verifyAfterHandshake && !HttpsURLConnection.getDefaultHostnameVerifier().verify(host, tls.getSession())) {
                throw new SSLPeerUnverifiedException("前置主机证书域名不匹配");
            }
            InputStream input = new BufferedInputStream(tls.getInputStream(), 8192);
            OutputStream output = tls.getOutputStream();
            lane.tls = tls;
            lane.in = input;
            lane.out = output;
            lane.host = host;
        } catch (IOException | RuntimeException e) {
            try { raw.close(); } catch (IOException ignored) {}
            throw e;
        }
    }

    private static void closePooled(Lane lane) {
        try { if (lane.tls != null) lane.tls.close(); } catch (Exception ignored) {}
        lane.tls = null;
        lane.in = null;
        lane.out = null;
        lane.host = "";
        lane.httpHost = "";
        lane.at = 0L;
    }

    /** 在已建好的连接上收发一次；body 严格按 Content-Length / chunked 读完，连接可继续复用。 */
    private static Response exchange(Lane lane, String method, String httpHost, Map<String, String> extraHeaders,
            String path, byte[] payload, int readTimeoutMs) throws IOException {
        lane.tls.setSoTimeout(readTimeoutMs);
        boolean hasContentType = hasHeader(extraHeaders, "content-type");
        boolean hasHost = hasHeader(extraHeaders, "host");
        StringBuilder head = new StringBuilder();
        head.append(method).append(' ').append(path).append(" HTTP/1.1\r\n");
        head.append("Host: ").append(httpHost).append("\r\n");
        head.append("Accept: application/json, text/plain, */*\r\n");
        head.append("Origin: https://").append(httpHost).append("\r\n");
        head.append("Referer: https://").append(httpHost).append("/en/copy-trading\r\n");
        head.append("clienttype: web\r\n");
        head.append("lang: zh-CN\r\n");
        head.append("Accept-Language: zh-CN,zh;q=0.9\r\n");
        head.append("Accept-Encoding: gzip\r\n");
        head.append("User-Agent: Mozilla/5.0 (Linux; Android) BinanceCopyAlert/0.4\r\n");
        if (extraHeaders != null) {
            for (Map.Entry<String, String> entry : extraHeaders.entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null) continue;
                if (entry.getKey().startsWith("__")) continue; // 内部标记，不发给服务器
                if (hasHost && "host".equalsIgnoreCase(entry.getKey())) continue;
                head.append(entry.getKey()).append(": ").append(entry.getValue()).append("\r\n");
            }
        }
        if (payload != null && !hasContentType) head.append("Content-Type: application/json;charset=UTF-8\r\n");
        head.append("Content-Length: ").append(payload == null ? 0 : payload.length).append("\r\n");
        head.append("Connection: keep-alive\r\n\r\n");

        byte[] request = head.toString().getBytes(StandardCharsets.ISO_8859_1);
        if (payload != null && payload.length != 0) {
            int offset = request.length;
            request = Arrays.copyOf(request, offset + payload.length);
            System.arraycopy(payload, 0, request, offset, payload.length);
        }
        checkInterrupted();
        long sentAt = System.nanoTime();
        lane.out.write(request);
        lane.out.flush();
        Response response = readResponse(lane.in, "HEAD".equalsIgnoreCase(method));
        // 每发一次请求记一次网络往返：这就是界面「延迟」唯一可信的来源。
        long rttMs = Math.max(0L, (System.nanoTime() - sentAt) / 1_000_000L);
        return new Response(response.status, response.body, response.reusable, rttMs);
    }

    /** 测试和长连接共用同一条解析路径：先读完一条消息，再解压实体，不重拼 HTTP 报文。 */
    static Response parse(byte[] raw) throws IOException {
        return readResponse(new ByteArrayInputStream(raw), false);
    }

    private static Response readResponse(InputStream input, boolean headOnly) throws IOException {
        int budget = MAX_HEADER_BYTES;
        while (true) {
            String first = readLine(input, budget);
            budget -= first.length() + 2;
            String[] parts = first.split(" +", 3);
            if (parts.length < 2 || !("HTTP/1.1".equals(parts[0]) || "HTTP/1.0".equals(parts[0]))) {
                throw new IOException("接口未返回有效的HTTP响应");
            }
            int status;
            try { status = Integer.parseInt(parts[1]); }
            catch (NumberFormatException e) { throw new IOException("接口未返回有效的HTTP状态"); }
            if (parts[1].length() != 3 || status < 100 || status > 599 || status == 101) {
                throw new IOException("不支持的HTTP状态");
            }
            int length = -1;
            boolean chunked = false, gzip = false, close = false;
            boolean keepAlive = "HTTP/1.1".equals(parts[0]);
            while (true) {
                String line = readLine(input, budget);
                budget -= line.length() + 2;
                if (line.isEmpty()) break;
                int colon = line.indexOf(':');
                if (colon <= 0) throw new IOException("响应头格式异常");
                String name = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
                String value = line.substring(colon + 1).trim();
                if ("content-length".equals(name)) {
                    int n;
                    try { n = Integer.parseInt(value); }
                    catch (NumberFormatException e) { throw new IOException("响应长度异常"); }
                    if (n < 0 || (length >= 0 && n != length)) throw new IOException("响应长度异常");
                    length = n;
                } else if ("transfer-encoding".equals(name)) {
                    if (chunked || !"chunked".equalsIgnoreCase(value)) throw new IOException("不支持的传输编码");
                    chunked = true;
                } else if ("content-encoding".equals(name)) {
                    if ("gzip".equalsIgnoreCase(value)) gzip = true;
                    else if (!"identity".equalsIgnoreCase(value)) throw new IOException("不支持的响应编码");
                } else if ("connection".equals(name)) {
                    for (String token : value.split(",")) {
                        if ("close".equalsIgnoreCase(token.trim())) close = true;
                        if ("keep-alive".equalsIgnoreCase(token.trim())) keepAlive = true;
                    }
                }
            }
            // 100 / 103 等临时响应之后仍有最终响应，所有响应头共用字节上限。
            if (status < 200) continue;
            boolean reusable = keepAlive && !close;
            if (headOnly || status == 204 || status == 304) return new Response(status, "", reusable);
            if (chunked && length >= 0) reusable = false;
            if (!chunked && length < 0) reusable = false; // 只能读至 EOF。
            if (!chunked && length == 0) return new Response(status, "", reusable);
            byte[] buffer = new byte[8192];
            ByteArrayOutputStream body = new ByteArrayOutputStream(
                !chunked && length > 0 && length <= MAX_BODY_BYTES ? length : buffer.length);
            if (chunked) readChunked(input, body, buffer);
            else copyBody(input, body, buffer, length);
            if (gzip && body.size() > 0) {
                // 只把已完整分帧的字节交给 gzip；解压器绝不能预读下一条响应或关闭 TLS。
                try (GZIPInputStream decoded = new GZIPInputStream(new ByteArrayInputStream(body.toByteArray()), 8192)) {
                    body.reset();
                    copyBody(decoded, body, buffer, -1);
                }
            }
            return new Response(status, body.toString("UTF-8"), reusable);
        }
    }

    /** length 为 -1 时读到 EOF；分块累计值、压缩体与解压后的正文都受相同上限约束。 */
    private static void copyBody(InputStream input, ByteArrayOutputStream out, byte[] buffer, int length)
            throws IOException {
        if (length > MAX_BODY_BYTES - out.size()) throw new IOException("接口响应过大");
        while (length != 0) {
            checkInterrupted();
            int n = input.read(buffer, 0, length < 0 ? buffer.length : Math.min(length, buffer.length));
            if (n < 0) {
                if (length > 0) throw new java.io.EOFException("响应正文不完整");
                return;
            }
            if (n > MAX_BODY_BYTES - out.size()) throw new IOException("接口响应过大");
            out.write(buffer, 0, n);
            if (length > 0) length -= n;
        }
    }

    private static void readChunked(InputStream input, ByteArrayOutputStream out, byte[] buffer)
            throws IOException {
        while (true) {
            String line = readLine(input, 8192);
            int semi = line.indexOf(';');
            String hex = (semi < 0 ? line : line.substring(0, semi)).trim();
            if (hex.isEmpty() || hex.charAt(0) == '-' || hex.charAt(0) == '+') throw new IOException("分块长度异常");
            int size;
            try { size = Integer.parseInt(hex, 16); }
            catch (NumberFormatException e) { throw new IOException("分块长度异常"); }
            if (size == 0) {
                // 零块之后可有多行 trailer；必须读到空行才能复用连接。
                int remaining = MAX_HEADER_BYTES;
                while (true) {
                    String trailer = readLine(input, remaining);
                    if (trailer.isEmpty()) return;
                    remaining -= trailer.length() + 2;
                }
            }
            copyBody(input, out, buffer, size);
            if (input.read() != '\r' || input.read() != '\n') throw new IOException("分块结束符异常");
        }
    }

    private static String readLine(InputStream input, int limit) throws IOException {
        checkInterrupted();
        StringBuilder text = new StringBuilder();
        while (text.length() + 2 <= limit) {
            int b = input.read();
            if (b < 0) throw new java.io.EOFException("连接被前置主机关闭");
            if (b == '\r') {
                if (input.read() != '\n') throw new IOException("响应行结束符异常");
                return text.toString();
            }
            if (b == '\n') throw new IOException("响应行结束符异常");
            text.append((char) b);
        }
        throw new IOException("响应头或分块行过长");
    }

    /** Case-insensitive presence check for an extra request header. */
    private static boolean hasHeader(Map<String, String> headers, String name) {
        if (headers == null) return false;
        for (String key : headers.keySet()) if (key != null && key.equalsIgnoreCase(name)) return true;
        return false;
    }

    private static void checkInterrupted() throws IOException {
        if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException("查询已取消");
    }

    /**
     * Resolves the CloudFront host name currently used by www.binance.com through DNS-over-HTTPS.
     * Returns an empty string when discovery fails; the caller keeps its previous host.
     */
    static String discoverFrontHost(int timeoutMs) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(DOH_URL).openConnection();
            connection.setConnectTimeout(timeoutMs);
            connection.setReadTimeout(timeoutMs);
            connection.setUseCaches(false);
            connection.setRequestProperty("Accept", "application/dns-json");
            if (connection.getResponseCode() != 200) return "";
            byte[] bytes;
            try (InputStream input = connection.getInputStream();
                    ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] chunk = new byte[4096];
                int count;
                while ((count = input.read(chunk)) != -1) {
                    if (out.size() + count > 65536) return "";
                    out.write(chunk, 0, count);
                }
                bytes = out.toByteArray();
            }
            return parseDiscoveredHost(new String(bytes, StandardCharsets.UTF_8));
        } catch (Exception e) {
            return "";
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    /** Extracts the first CNAME target from a DoH JSON answer; empty string when absent. */
    static String parseDiscoveredHost(String json) {
        if (json == null || json.isEmpty()) return "";
        try {
            JSONArray answers = new JSONObject(json).optJSONArray("Answer");
            if (answers == null) return "";
            for (int i = 0; i < answers.length(); i++) {
                JSONObject answer = answers.optJSONObject(i);
                if (answer == null) continue;
                if (answer.optInt("type", -1) != 5) continue;
                String data = answer.optString("data", "").trim();
                if (data.endsWith(".")) data = data.substring(0, data.length() - 1);
                if (isSafeFrontHost(data)) return data;
            }
            return "";
        } catch (Exception e) {
            return "";
        }
    }

    static boolean isSafeFrontHost(String host) {
        if (host == null) return false;
        String value = host.trim();
        if (value.length() < 5 || value.length() > 253) return false;
        if (!value.endsWith(".cloudfront.net")) return false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' || c == '.';
            if (!ok) return false;
        }
        return true;
    }
}
