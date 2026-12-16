package com.April.binancecopyalert;

import java.util.ArrayList;
import java.util.List;

/**
 * 「延迟」标签的取数口径。
 *
 * <p>以前界面上的延迟有时是 164ms、有时 1128ms，切换站点又会跳，原因是这个数字的来源不固定：
 * 成功时用整轮多页耗时、失败时用排队到超时的耗时、超时还可能是被节流或被别的请求挡住。
 * 现在统一成两条规矩：
 * <ol>
 *   <li>只认<b>真实请求的往返</b>（请求发出 → 收到状态行），抓取往返优先，没有就用探针往返；</li>
 *   <li>没有成功样本就显示「超时」，绝不用排队时间顶替。</li>
 * </ol>
 *
 * <p>纯逻辑、不碰网络与 Android API，便于在主机 JVM 上直接跑测试。
 */
final class LatencyMeter {
    /** 每次探针的原始结果，用于取中位数，避免单个抖动值决定评级。 */
    static final class Samples {
        final List<Long> values = new ArrayList<>();

        void add(long ms) {
            if (ms < 0) return;
            values.add(ms);
            while (values.size() > 5) values.remove(0);
        }

        boolean isEmpty() { return values.isEmpty(); }

        /** 中位数：偶数量取偏小的一侧，宁可乐观 1ms，也不让单个尖峰把整行染红。 */
        long median() {
            if (values.isEmpty()) return -1L;
            List<Long> sorted = new ArrayList<>(values);
            java.util.Collections.sort(sorted);
            return sorted.get((sorted.size() - 1) / 2);
        }

        /** 最近一次的原始值，用来判断是否还在高位徘徊。 */
        long latest() { return values.isEmpty() ? -1L : values.get(values.size() - 1); }
    }

    /** 一次检查结束时该写入的延迟值；-1 表示没有可信样本。 */
    static long pick(long roundTripMs, long probeMs) {
        if (roundTripMs >= 0) return roundTripMs;
        return probeMs >= 0 ? probeMs : -1L;
    }

    /** 三档评级：≤400 良好、≤800 一般、其余差。 */
    static int grade(long ms) {
        if (ms < 0) return -1;
        if (ms <= 400) return 0;
        if (ms <= 800) return 1;
        return 2;
    }

    static String gradeText(long ms) {
        switch (grade(ms)) {
            case -1: return "超时";
            case 0: return "良好";
            case 1: return "一般";
            default: return "差";
        }
    }

    /** 评级文字的颜色档位：0 绿、1 黄、2 红、-1 红（超时）。 */
    static int tone(long ms) {
        int grade = grade(ms);
        return grade <= 0 ? (grade < 0 ? 2 : 0) : grade;
    }
}
