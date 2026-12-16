package com.April.binancecopyalert;

/**
 * 自动跟单的三种交易环境。
 *
 * 这三套系统彼此完全隔离，Key、账户、资金、订单都不通用：
 * - REAL    真实盘：fapi.binance.com，真钱。
 * - TESTNET 老测试网：testnet.binancefuture.com，需在测试网单独注册、创建 Key，虚拟资金。
 * - DEMO    模拟交易：币安 App「模拟交易 / Demo Trading」(demo.binance.com)，
 *           接口为 demo-fapi.binance.com；它和老测试网不是同一个系统。
 *
 * 本类保持纯 Java（不依赖 Android），方便 JVM 自测覆盖环境解析与迁移规则。
 */
final class ApiEnvironment {
    static final int REAL = 0;
    static final int TESTNET = 1;
    static final int DEMO = 2;

    /** 当前选择的交易环境（int，0/1/2）。 */
    static final String PREF_ENV = "api_env";
    /** 旧版本只有一个「使用测试网」布尔开关，仅用于迁移。 */
    static final String LEGACY_PREF_TESTNET = "api_testnet";

    private ApiEnvironment() {}

    /** 越界值一律当真实盘，避免坏偏好把订单发到意外环境。 */
    static int normalize(int value) {
        return value == TESTNET || value == DEMO ? value : REAL;
    }

    /** 旧布尔开关迁移：true → 测试网，false → 真实盘。 */
    static int fromLegacy(boolean testnet) {
        return testnet ? TESTNET : REAL;
    }

    /** 机器可读的短名，落盘与日志用。 */
    static String key(int env) {
        switch (normalize(env)) {
            case TESTNET: return "testnet";
            case DEMO: return "demo";
            default: return "real";
        }
    }

    /** 从落盘短名解析；无法识别时返回 -1（调用方可回退旧字段）。 */
    static int parse(String key) {
        if (key == null) return -1;
        if ("real".equals(key)) return REAL;
        if ("testnet".equals(key)) return TESTNET;
        if ("demo".equals(key)) return DEMO;
        return -1;
    }

    /** 界面上的中文名。 */
    static String label(int env) {
        switch (normalize(env)) {
            case TESTNET: return "测试网";
            case DEMO: return "模拟交易";
            default: return "真实盘";
        }
    }

    /** 界面上的一句话说明。 */
    static String detail(int env) {
        switch (normalize(env)) {
            case TESTNET: return "testnet.binancefuture.com · 虚拟资金 · 需在测试网单独注册";
            case DEMO: return "demo-fapi.binance.com · 虚拟资金 · 币安 App「模拟交易」Key（内置直连线路，无需 VPN）";
            default: return "fapi.binance.com · 真实资金 · 真实下单";
        }
    }

    /** Key 存储槽后缀：真实盘用旧槽位，保证老用户 Key 不丢。 */
    static String slotSuffix(int env) {
        switch (normalize(env)) {
            case TESTNET: return "_test";
            case DEMO: return "_demo";
            default: return "";
        }
    }
}
