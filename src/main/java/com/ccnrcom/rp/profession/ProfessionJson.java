/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.profession;

import com.google.gson.JsonObject;
import java.util.List;

/** 武器库单条物品与槽位的 JSON 编解码。 */
public final class ProfessionJson {

    /** 单槽物品（nbt 为 CompoundTag 的 NbtIo 字节 base64；可为 null）。 */
    public record SlotItem(int slot, String item, int count, String nbtBase64) {}

    private ProfessionJson() {}

    public static JsonObject slotToJson(SlotItem s) {
        JsonObject o = new JsonObject();
        o.addProperty("slot", s.slot());
        o.addProperty("item", s.item());
        o.addProperty("count", s.count());
        if (s.nbtBase64() != null) {
            o.addProperty("nbt", s.nbtBase64());
        }
        return o;
    }

    public static SlotItem slotFromJson(JsonObject o, String path, List<String> errors) {
        if (!o.has("slot") || !o.has("item")) {
            errors.add(path + ": 缺少 slot/item");
            return null;
        }
        int slot = o.get("slot").getAsInt();
        int count = o.has("count") ? o.get("count").getAsInt() : 1;
        String nbt = o.has("nbt") && !o.get("nbt").isJsonNull() ? o.get("nbt").getAsString() : null;
        return new SlotItem(slot, o.get("item").getAsString(), count, nbt);
    }
}
