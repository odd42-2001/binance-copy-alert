package com.April.binancecopyalert;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Offline checks for the CloudFront front route: HTTP parsing, chunked bodies and DoH answers. */
public final class FrontRouteSelfTest {
    private static int checks;

    public static void main(String[] args) throws Exception {
        plainResponse();
        chunkedResponse();
        invalidResponses();
        dohAnswers();
        hostValidation();
        System.out.println("FrontRouteSelfTest: " + checks + " checks passed");
    }

    private static void plainResponse() throws Exception {
        String raw = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 17\r\n\r\n"
            + "{\"code\":\"000000\"}";
        BinanceFrontRoute.Response response = BinanceFrontRoute.parse(raw.getBytes(StandardCharsets.ISO_8859_1));
        require(response.status == 200, "status 200 parsed");
        require("{\"code\":\"000000\"}".equals(response.body), "content-length body kept");
        String longer = raw + "GARBAGE";
        require(BinanceFrontRoute.parse(longer.getBytes(StandardCharsets.ISO_8859_1)).body
            .equals("{\"code\":\"000000\"}"), "content-length truncates padding");
        String empty = "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n";
        BinanceFrontRoute.Response notFound = BinanceFrontRoute.parse(empty.getBytes(StandardCharsets.ISO_8859_1));
        require(notFound.status == 404, "status 404 parsed");
        require(notFound.body.isEmpty(), "empty body parsed");
    }

    private static void chunkedResponse() throws Exception {
        String raw = "HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n"
            + "5\r\n{\"a\":\r\n5\r\n\"bc\"}\r\n0\r\n\r\n";
        BinanceFrontRoute.Response response = BinanceFrontRoute.parse(raw.getBytes(StandardCharsets.ISO_8859_1));
        require("{\"a\":\"bc\"}".equals(response.body), "chunked body decoded");
    }

    private static void invalidResponses() {
        expectFailure("".getBytes(StandardCharsets.ISO_8859_1), "empty response rejected");
        expectFailure("HTTP/1.1 200 OK\r\nContent-Length: 5\r\n".getBytes(StandardCharsets.ISO_8859_1),
            "missing header terminator rejected");
        expectFailure("HTTP/1.1 ABC OK\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1), "bad status rejected");
        expectFailure("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\nzz\r\n".getBytes(StandardCharsets.ISO_8859_1),
            "bad chunk size rejected");
    }

    private static void dohAnswers() {
        String json = "{\"Status\":0,\"Answer\":[{\"name\":\"www.binance.com.\",\"type\":5,"
            + "\"data\":\"d7890.cloudfront.net.\"}]}";
        require("d7890.cloudfront.net".equals(BinanceFrontRoute.parseDiscoveredHost(json)),
            "DoH CNAME parsed");
        String aOnly = "{\"Status\":0,\"Answer\":[{\"name\":\"www.binance.com.\",\"type\":1,\"data\":\"1.2.3.4\"}]}";
        require(BinanceFrontRoute.parseDiscoveredHost(aOnly).isEmpty(), "A record is not used as front host");
        String foreign = "{\"Status\":0,\"Answer\":[{\"name\":\"x.\",\"type\":5,\"data\":\"evil.example.com.\"}]}";
        require(BinanceFrontRoute.parseDiscoveredHost(foreign).isEmpty(), "foreign CNAME rejected");
        require(BinanceFrontRoute.parseDiscoveredHost("not json").isEmpty(), "invalid JSON yields empty host");
        require(BinanceFrontRoute.parseDiscoveredHost("").isEmpty(), "empty JSON yields empty host");
    }

    private static void hostValidation() {
        require(BinanceFrontRoute.isSafeFrontHost("dobbmei4jnjlh.cloudfront.net"), "distribution host accepted");
        require(BinanceFrontRoute.isSafeFrontHost("a1.cloudfront.net"), "short distribution host accepted");
        require(!BinanceFrontRoute.isSafeFrontHost("cloudfront.net"), "bare domain rejected");
        require(!BinanceFrontRoute.isSafeFrontHost("d1.cloudfront.net.evil.com"), "suffix trick rejected");
        require(!BinanceFrontRoute.isSafeFrontHost("d1.CloudFront.net"), "upper case rejected");
        require(!BinanceFrontRoute.isSafeFrontHost("d1 /x.cloudfront.net"), "space rejected");
        require(!BinanceFrontRoute.isSafeFrontHost(null), "null rejected");
    }

    private static void expectFailure(byte[] raw, String message) {
        checks++;
        try {
            BinanceFrontRoute.parse(raw);
            throw new AssertionError(message);
        } catch (IOException expected) {
        }
    }

    private static void require(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
