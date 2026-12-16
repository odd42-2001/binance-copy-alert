package com.April.binancecopyalert;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

/** Offline checks for saved copy-trader entries and remark handling. */
public final class TargetItemSelfTest {
    private static int checks;

    public static void main(String[] args) throws Exception {
        remarks();
        items();
        lookup();
        fixedSize();
        System.out.println("TargetItemSelfTest: " + checks + " checks passed");
    }

    private static void remarks() {
        require("老王".equals(TargetItem.safeRemark("  老王  ")), "remark trimmed");
        require("".equals(TargetItem.safeRemark(null)), "null remark empty");
        require("ab".equals(TargetItem.safeRemark("a\u0000b")), "control characters removed");
        String longText = "0123456789012345678901234567890";
        require(TargetItem.safeRemark(longText).length() == TargetItem.MAX_REMARK, "remark capped");
    }

    private static void items() throws Exception {
        JSONObject json = new JSONObject().put("input", "5075281354358777856")
            .put("id", "5075281354358777856").put("portfolio", true).put("remark", "老王");
        TargetItem item = TargetItem.fromJson(json);
        require(item != null && "老王".equals(item.label()), "remark used as label");
        require("portfolio:5075281354358777856".equals(item.identity()), "portfolio identity");
        require("5075281354358777856".equals(item.toJson().optString("input")), "input round-trips");
        TargetItem noRemark = TargetItem.fromJson(new JSONObject()
            .put("id", "123456789012345678").put("portfolio", false));
        require(noRemark != null && noRemark.label().equals("123456789012345678"), "id used when no remark");
        require("uid:123456789012345678".equals(noRemark.identity()), "uid identity");
        require(TargetItem.fromJson(new JSONObject().put("remark", "x")) == null, "missing id rejected");
    }

    private static void lookup() {
        List<TargetItem> items = new ArrayList<>();
        items.add(new TargetItem("111111111111111111", "111111111111111111", true, "A"));
        items.add(new TargetItem("222222222222222222", "222222222222222222", true, "B"));
        require(TargetItem.find(items, "portfolio:222222222222222222") != null, "find by identity");
        require(TargetItem.find(items, "portfolio:333333333333333333") == null, "missing identity");
    }


    private static void fixedSize() throws Exception {
        require(TargetItem.leverageFor(150, 15) == 10, "150U / 15U = 10x");
        require(TargetItem.leverageFor(100, 10) == 10, "100U / 10U = 10x");
        require(TargetItem.leverageFor(150, 20) == 8, "round 7.5 to 8x");
        require(TargetItem.leverageFor(150, 200) == 1, "min 1x");
        require(TargetItem.leverageFor(1, 0.001) == 125, "max 125x");
        require(TargetItem.leverageFor(0, 15) == 0, "invalid input");
        JSONObject json = new JSONObject().put("id", "123456789012345678").put("portfolio", true)
            .put("remark", "固定").put("follow", true).put("ratio", 0.1)
            .put("fixed", true).put("fixedUsd", 150.0).put("marginUsd", 15.0);
        TargetItem item = TargetItem.fromJson(json);
        require(item != null && item.fixedValid(), "fixed fields load");
        require(item.leverage() == 10, "leverage 10x");
        require(Math.abs(item.marginAtLeverage() - 15.0) < 1e-9, "margin 15U");
        require("固定 150U · 10×".equals(item.modeLabel()), "mode label");
        TargetItem copy = TargetItem.fromJson(item.toJson());
        require(copy.fixed && copy.fixedUsd == 150.0 && copy.marginUsd == 15.0, "fixed round-trip");
        TargetItem old = TargetItem.fromJson(new JSONObject().put("id", "987654321098765432"));
        require(old != null && !old.fixedValid() && old.leverage() == 0, "old rows default to ratio mode");
        require("跟随".equals(old.modeLabel()), "ratio label hidden");
    }

    private static void require(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
