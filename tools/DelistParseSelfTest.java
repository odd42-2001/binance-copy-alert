package com.April.binancecopyalert;

import java.util.List;

final class DelistParseSelfTest {
    private DelistParseSelfTest() {}

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    public static void main(String[] args) {
        List<String> simple = DelistParse.coinsOf("币安将下架 PNUT（2026-12-16）");
        check(simple.size() == 1 && simple.get(0).equals("PNUT"), "title coin: " + simple);

        List<String> futures = DelistParse.coinsOf("币安合约将下架 PTBUSDT 和 MITOUSDT U本位永续合约（2026-10-23）");
        check(futures.size() == 2 && futures.contains("PTB") && futures.contains("MITO"), "strip quote: " + futures);

        check(DelistParse.coinsOf("币安合约将下架多个 U本位永续合约").isEmpty(), "no coin in plural title");

        String body = "{\"node\":\"root\",\"child\":[{\"node\":\"element\",\"child\":[{\"node\":\"text\",\"text\":\"2026年12月16日19:30 PNUTUSDT 和 PNUTUSDC U本位永续合约\"}]},"
            + "{\"node\":\"element\",\"child\":[{\"node\":\"text\",\"text\":\"2026年12月17日17:00 LYNUSDT 和 GUAUSDT U本位永续合约\"}]}]}";
        String plain = DelistParse.plainText(body);
        check(plain.contains("PNUTUSDT") && plain.contains("GUAUSDT"), "flatten: " + plain);
        List<String> fromBody = DelistParse.coinsFromText(plain);
        check(fromBody.size() == 3 && fromBody.contains("PNUT") && fromBody.contains("LYN") && fromBody.contains("GUA"),
            "body coins: " + fromBody);

        List<String> lever = DelistParse.coinsOf("币安杠杆及借币将下架ADX、DCR、MBL、SC（2026-12-18）");
        check(lever.size() == 4 && lever.contains("ADX") && lever.contains("SC"), "leverage: " + lever);
        System.out.println("DelistParseSelfTest OK");
    }
}
