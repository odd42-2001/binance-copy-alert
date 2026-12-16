package com.April.binancecopyalert;

/** ApiEnvironment 纯逻辑自测：三环境归一化、旧开关迁移、落盘短名、存储槽后缀。 */
public final class ApiEnvironmentSelfTest {
    private static int checks;

    public static void main(String[] args) {
        check("real", "0", String.valueOf(ApiEnvironment.REAL));
        check("testnet", "1", String.valueOf(ApiEnvironment.TESTNET));
        check("demo", "2", String.valueOf(ApiEnvironment.DEMO));
        check("normalize -1", "0", String.valueOf(ApiEnvironment.normalize(-1)));
        check("normalize 3", "0", String.valueOf(ApiEnvironment.normalize(3)));
        check("normalize 2", "2", String.valueOf(ApiEnvironment.normalize(2)));
        check("legacy false", "0", String.valueOf(ApiEnvironment.fromLegacy(false)));
        check("legacy true", "1", String.valueOf(ApiEnvironment.fromLegacy(true)));
        check("key real", "real", ApiEnvironment.key(0));
        check("key testnet", "testnet", ApiEnvironment.key(1));
        check("key demo", "demo", ApiEnvironment.key(2));
        check("parse real", "0", String.valueOf(ApiEnvironment.parse("real")));
        check("parse testnet", "1", String.valueOf(ApiEnvironment.parse("testnet")));
        check("parse demo", "2", String.valueOf(ApiEnvironment.parse("demo")));
        check("parse unknown", "-1", String.valueOf(ApiEnvironment.parse("x")));
        check("parse null", "-1", String.valueOf(ApiEnvironment.parse(null)));
        check("label real", "真实盘", ApiEnvironment.label(0));
        check("label testnet", "测试网", ApiEnvironment.label(1));
        check("label demo", "模拟交易", ApiEnvironment.label(2));
        check("slot real", "", ApiEnvironment.slotSuffix(0));
        check("slot testnet", "_test", ApiEnvironment.slotSuffix(1));
        check("slot demo", "_demo", ApiEnvironment.slotSuffix(2));
        System.out.println("ApiEnvironmentSelfTest: " + checks + " checks passed");
    }

    private static void check(String name, String expected, String actual) {
        checks++;
        if (!expected.equals(actual)) throw new AssertionError(name + ": expected " + expected + " but was " + actual);
    }
}
