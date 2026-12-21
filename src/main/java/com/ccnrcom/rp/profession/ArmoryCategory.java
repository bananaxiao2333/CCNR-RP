/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.profession;

import com.google.gson.JsonObject;
import java.util.List;

/** 分类仅控制列表筛选。旧条目没有分类时按物品标识推断。 */
public final class ArmoryCategory {
    public static final List<String> FILTERS = List.of("all", "weapon", "armor", "supply", "tool");

    public static final List<String> TOOLS = List.of("tool", "checklist", "activity", "snack", "medical");

    public static String toolTab(String category, String id) {
        if (!"tool".equals(category) && !"supply".equals(category)) return TOOLS.contains(category) ? category : "";
        if (id.contains("checklist") || id.endsWith(":paper") || id.contains("book")) return "checklist";
        if (id.contains("bandage") || id.contains("medkit") || id.contains("potion") || id.contains("first_aid"))
            return "medical";
        if (id.contains("bread")
                || id.contains("potato")
                || id.contains("apple")
                || id.contains("cookie")
                || id.contains("food")) return "snack";
        return "tool";
    }

    private ArmoryCategory() {}

    public static boolean valid(String value) {
        return value != null && (FILTERS.indexOf(value) > 0 || TOOLS.contains(value));
    }

    public static String of(JsonObject entry) {
        if (entry == null) return "tool";
        var category = entry.get("category");
        if (category != null && category.isJsonPrimitive() && valid(category.getAsString()))
            return category.getAsString();
        var item = entry.get("item");
        if (item == null || !item.isJsonPrimitive()) return "tool";
        String id = item.getAsString();
        String path = id.substring(id.indexOf(':') + 1);
        if (path.contains("ammo")
                || path.endsWith("arrow")
                || path.contains("potion")
                || path.endsWith("bread")
                || path.endsWith("potato")
                || path.endsWith("apple")
                || path.contains("food")) return "supply";
        if (path.endsWith("helmet")
                || path.endsWith("chestplate")
                || path.endsWith("leggings")
                || path.endsWith("boots")
                || path.endsWith("shield")
                || path.contains("armor")) return "armor";
        if (path.endsWith("sword")
                || path.endsWith("gun")
                || path.endsWith("bow")
                || path.endsWith("trident")
                || path.endsWith("baton")
                || path.contains("weapon")) return "weapon";
        return "tool";
    }
}
