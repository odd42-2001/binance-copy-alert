package com.April.binancecopyalert;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.json.JSONObject;

/** One saved copy-trader entry. Pure data so it can be unit tested off-device. */
final class TargetItem {
    static final int MAX_REMARK = 24;
    static final double MIN_FIXED_USD = 5.0;
    static final int MAX_LEVERAGE = 125;

    final String input;
    final String id;
    final boolean portfolio;
    String remark;
    /** 是否自动跟随这一位下单；默认关闭，必须逐个打开。 */
    boolean follow;
    /** 跟随比例：他的名义仓位 × ratio = 我的目标名义仓位（0.01–1.0）。 */
    double ratio;
    /** 是否启用固定金额模式（不按比例）。 */
    boolean fixed;
    /** 每单开仓名义金额（USDT）；<=0 表示没填。 */
    double fixedUsd;
    /** 愿为这一单投入的保证金（USDT）；与 fixedUsd 一起换算杠杆。 */
    double marginUsd;

    TargetItem(String input, String id, boolean portfolio, String remark) {
        this(input, id, portfolio, remark, false, 0.1);
    }

    TargetItem(String input, String id, boolean portfolio, String remark, boolean follow, double ratio) {
        this.input = input;
        this.id = id;
        this.portfolio = portfolio;
        this.remark = remark;
        this.follow = follow;
        this.ratio = clampRatio(ratio);
    }

    /** 比例限制在 1%–100%，避免手滑输入 10 变成十倍仓。 */
    static double clampRatio(double value) {
        if (Double.isNaN(value) || value <= 0) return 0.1;
        if (value < 0.01) return 0.01;
        if (value > 1.0) return 1.0;
        return Math.round(value * 100.0) / 100.0;
    }

    /** 每单开仓金额 ÷ 保证金 = 倍数；四舍五入到整数，限制 1–125×；输入无效返回 0。 */
    static int leverageFor(double fixedUsd, double marginUsd) {
        if (Double.isNaN(fixedUsd) || Double.isNaN(marginUsd) || fixedUsd <= 0 || marginUsd <= 0) return 0;
        long rounded = Math.round(fixedUsd / marginUsd);
        if (rounded < 1) rounded = 1;
        if (rounded > MAX_LEVERAGE) rounded = MAX_LEVERAGE;
        return (int) rounded;
    }

    boolean fixedValid() {
        return fixed && fixedUsd > 0 && marginUsd > 0
            && !Double.isNaN(fixedUsd) && !Double.isNaN(marginUsd);
    }

    int leverage() {
        return fixedValid() ? leverageFor(fixedUsd, marginUsd) : 0;
    }

    /** 按换算出的整数倍数实际占用的保证金（USDT）= 名义 ÷ 倍数。 */
    double marginAtLeverage() {
        int lev = leverage();
        return lev > 0 ? fixedUsd / lev : 0;
    }

    /** 跟单方式短标签：「固定 150U · 10×」；旧数据未设固定金额时只显示「跟随」（比例已隐藏）。 */
    String modeLabel() {
        if (fixedValid()) return "固定 " + num(fixedUsd) + "U · " + leverage() + "×";
        return "跟随";
    }

    /** 去掉末尾多余的 0，最多保留 4 位小数。 */
    static String num(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) return "0";
        return BigDecimal.valueOf(value).setScale(4, RoundingMode.HALF_UP)
            .stripTrailingZeros().toPlainString();
    }

    String identity() { return portfolio ? "portfolio:" + id : "uid:" + id; }

    String label() { return remark == null || remark.isEmpty() ? id : remark; }

    JSONObject toJson() throws Exception {
        return new JSONObject().put("input", input).put("id", id)
            .put("portfolio", portfolio).put("remark", remark == null ? "" : remark)
            .put("follow", follow).put("ratio", ratio)
            .put("fixed", fixed).put("fixedUsd", fixedUsd).put("marginUsd", marginUsd);
    }

    static TargetItem fromJson(JSONObject row) {
        if (row == null) return null;
        String id = row.optString("id", "").trim();
        if (id.isEmpty()) return null;
        String input = row.optString("input", "").trim();
        if (input.isEmpty()) input = id;
        TargetItem item = new TargetItem(input, id, row.optBoolean("portfolio", true),
            safeRemark(row.optString("remark", "")), row.optBoolean("follow", false),
            row.optDouble("ratio", 0.1));
        item.fixed = row.optBoolean("fixed", false);
        double fixedUsd = row.optDouble("fixedUsd", 0);
        double marginUsd = row.optDouble("marginUsd", 0);
        item.fixedUsd = fixedUsd > 0 ? fixedUsd : 0;
        item.marginUsd = marginUsd > 0 ? marginUsd : 0;
        return item;
    }

    static TargetItem find(List<TargetItem> items, String identity) {
        for (TargetItem item : items) if (item.identity().equals(identity)) return item;
        return null;
    }

    static String safeRemark(String value) {
        if (value == null) return "";
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isISOControl(c)) continue;
            builder.append(c);
        }
        String clean = builder.toString().trim();
        return clean.length() > MAX_REMARK ? clean.substring(0, MAX_REMARK) : clean;
    }
}
