package com.April.binancecopyalert;

import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;

/** Persists saved copy-traders for the quick switch bar. */
final class Targets {
    static final String KEY = "targets_v1";
    private static final int MAX_ITEMS = 30;

    private Targets() {}

    static List<TargetItem> load(SharedPreferences prefs) {
        ArrayList<TargetItem> result = new ArrayList<>();
        String raw = prefs == null ? "" : prefs.getString(KEY, "");
        if (raw == null || raw.isEmpty()) return result;
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length() && result.size() < MAX_ITEMS; i++) {
                TargetItem item = TargetItem.fromJson(array.optJSONObject(i));
                if (item == null || find(result, item.identity()) != null) continue;
                result.add(item);
            }
        } catch (Exception ignored) {}
        return result;
    }

    static void save(SharedPreferences prefs, List<TargetItem> items) {
        JSONArray array = new JSONArray();
        for (int i = 0; i < items.size() && i < MAX_ITEMS; i++) {
            try { array.put(items.get(i).toJson()); } catch (Exception ignored) {}
        }
        prefs.edit().putString(KEY, array.toString()).apply();
    }

    static TargetItem find(List<TargetItem> items, String identity) {
        return TargetItem.find(items, identity);
    }

    /** Adds or refreshes a target so the quick bar always contains the current one. */
    static List<TargetItem> upsert(SharedPreferences prefs, TradeHistorySupport.Target target, String remark) {
        List<TargetItem> items = load(prefs);
        TargetItem existing = find(items, target.identity());
        if (existing != null) {
            if (remark != null) existing.remark = TargetItem.safeRemark(remark);
        } else {
            items.add(new TargetItem(target.input, target.id, target.portfolio, TargetItem.safeRemark(remark)));
        }
        save(prefs, items);
        return items;
    }

    static List<TargetItem> remove(SharedPreferences prefs, String identity) {
        List<TargetItem> items = load(prefs);
        for (int i = items.size() - 1; i >= 0; i--) {
            if (items.get(i).identity().equals(identity)) items.remove(i);
        }
        save(prefs, items);
        return items;
    }
}
