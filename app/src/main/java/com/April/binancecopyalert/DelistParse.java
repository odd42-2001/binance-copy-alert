package com.April.binancecopyalert;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 下架公告的纯文本解析：不碰 Android Context，能在 JVM 自测里直接跑。
 *
 * 币安公告有三层：
 *  - 列表标题：有的直接写币种（「将下架 PNUT」），有的只写「多个 U 本位永续合约」；
 *  - 公告正文：data.body 是富文本树（node: root/child/element/text）的 JSON 字符串；
 *  - 正文里常见的写法是「PNUTUSDT 和 PNUTUSDC U本位永续合约」或「将下架 PNUT、LYN」。
 *
 * 只要标题或正文能抽到可交易的合约币种，就当信号处理；抽不到就只记录，不下单。
 */
final class DelistParse {
    private DelistParse() {}

    static final List<String> QUOTES = Arrays.asList("USDT", "USDC", "BUSD", "FDUSD", "TUSD");

    /** 标题里常见、但并不是币种的大写词。 */
    private static final Set<String> IGNORED = new HashSet<>(Arrays.asList(
        "USDT", "USDC", "BUSD", "FDUSD", "TUSD", "API", "VIP", "APP", "NFT", "ETF", "DAO", "CEO", "CFO", "CTO",
        "AI", "OK", "UTC", "CST", "AM", "PM", "ID", "TVL", "USD", "BNB", "U", "IDO", "IEO", "KYC",
        "POS", "POW", "DEX", "CEX", "TV", "ALPHA", "BINANCE", "FUTURES", "USDⓈ", "DIF", "DEP",
        "NOTICE", "ANNOUNCEMENT", "DELIST", "DELISTING", "WILL", "THE", "AND", "FOR", "PERPETUAL",
        "CONTRACTS", "CONTRACT", "SPOT", "TRADING", "PAIR", "PAIRS", "LISTING", "LAUNCH", "NEW", "UPDATE"));

    private static final Pattern TOKEN = Pattern.compile("(?<![A-Za-z0-9])([A-Z0-9]{2,24})(?![A-Za-z0-9])");
    private static final Pattern PAIR = Pattern.compile(
        "(?<![A-Za-z0-9])([A-Z0-9]{1,18})[/_-]?(USDT|USDC|BUSD|FDUSD|TUSD)(?![A-Za-z0-9])");
    private static final Pattern AFTER_DELIST = Pattern.compile(
        "(?:下架|移除|delist(?:ing)?)[\\s:：]*([A-Z0-9]{2,20}(?:[\\s、,，/]+[A-Z0-9]{2,20})*)",
        Pattern.CASE_INSENSITIVE);

    static boolean mentionsDelist(String title) {
        if (title == null) return false;
        String lower = title.toLowerCase(Locale.ROOT);
        return title.contains("下架") || lower.contains("delist");
    }

    static String normalizeCoin(String token) {
        if (token == null) return null;
        String value = token.trim();
        if (value.isEmpty()) return null;
        for (String quote : QUOTES) {
            if (value.length() > quote.length() && value.endsWith(quote)) {
                value = value.substring(0, value.length() - quote.length());
                break;
            }
        }
        if (value.length() < 2 || value.length() > 18) return null;
        boolean hasLetter = false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c >= 'A' && c <= 'Z') { hasLetter = true; break; }
        }
        if (!hasLetter) return null;
        if (IGNORED.contains(value)) return null;
        return value;
    }

    private static void add(List<String> out, String token) {
        String coin = normalizeCoin(token);
        if (coin != null && !out.contains(coin)) out.add(coin);
    }

    /** 从标题抽币种：能识别 PNUT，也能把 PTBUSDT / MITOUSDT 还原成 PTB / MITO。 */
    static List<String> coinsOf(String title) {
        List<String> out = new ArrayList<>();
        if (!mentionsDelist(title)) return out;
        Matcher matcher = TOKEN.matcher(title);
        while (matcher.find()) add(out, matcher.group(1));
        return out;
    }

    /** 从公告正文抽币种：先找 XXXUSDT / XXX/USDC 交易对，再找「下架 A、B」清单。 */
    static List<String> coinsFromText(String text) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isEmpty()) return out;
        Matcher pairs = PAIR.matcher(text);
        while (pairs.find()) add(out, pairs.group(1));
        Matcher after = AFTER_DELIST.matcher(text);
        while (after.find()) {
            String group = after.group(1);
            for (String token : group.split("[\\s、,，/]+")) add(out, token);
        }
        return out;
    }

    /** 富文本树 / HTML / 纯文本统一拍平成可搜的字串。 */
    static String plainText(String raw) {
        if (raw == null) return "";
        String value = raw.trim();
        if (value.startsWith("{") || value.startsWith("[")) {
            try {
                StringBuilder out = new StringBuilder();
                collect(value.startsWith("[") ? new JSONArray(value) : new JSONObject(value), out);
                if (out.length() > 0) return out.toString();
            } catch (Exception ignored) {
            }
        }
        return value.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ");
    }

    private static void collect(Object node, StringBuilder out) {
        if (node == null) return;
        if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) collect(array.opt(i), out);
            return;
        }
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            String type = object.optString("node", "");
            if ("text".equals(type) || "title".equals(type)) {
                String text = object.optString("text", object.optString("content", ""));
                if (!text.isEmpty()) out.append(text).append(' ');
                return;
            }
            JSONArray child = object.optJSONArray("child");
            if (child != null) {
                for (int i = 0; i < child.length(); i++) collect(child.opt(i), out);
                return;
            }
            java.util.Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                Object value = object.opt(key);
                if (value instanceof JSONObject || value instanceof JSONArray) collect(value, out);
                else if (("text".equals(key) || "content".equals(key)) && value instanceof String) {
                    out.append((String) value).append(' ');
                }
            }
            return;
        }
        if (node instanceof String) {
            String text = (String) node;
            String trimmed = text.trim();
            if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
                try {
                    collect(trimmed.startsWith("[") ? new JSONArray(trimmed) : new JSONObject(trimmed), out);
                    return;
                } catch (Exception ignored) {
                }
            }
            out.append(text).append(' ');
        }
    }
}
