/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.faction;

import com.ccnrcom.rp.profession.Wardrobe;
import com.ccnrcom.rp.util.JsonUtil;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** 服务端装备目录。仅在读取职业时合并，阵营配置保留原始迁移数据。 */
final class EquipmentCatalog {
    private static final Logger LOGGER = LogManager.getLogger();
    private static final List<String> FIELDS = List.of("armory", "guns");
    private Path file;
    private JsonObject data;
    private boolean writable;

    void load(JsonObject factions) {
        Path path;
        try {
            path = FMLPaths.CONFIGDIR.get().resolve("ccnr_rp/equipment/catalog.json");
        } catch (LinkageError | NullPointerException | IllegalStateException unavailable) {
            // 单测没有 Forge 配置目录。
            file = null;
            data = null;
            writable = false;
            LOGGER.warn("[CCNR-RP] 装备目录不可用: {}", unavailable.toString());
            return;
        }
        load(path, factions);
    }

    void load(Path path, JsonObject factions) {
        if (!path.equals(file)) data = null;
        file = path;
        writable = false;
        boolean missing = Files.notExists(file);
        JsonObject next = missing ? new JsonObject() : JsonUtil.readObject(file).orElse(null);
        if (next == null || !valid(next)) {
            LOGGER.error("[CCNR-RP] 装备目录无效，保留上次数据并暂停写入: {}", file);
            return;
        }
        JsonObject original = next.deepCopy();
        if (missing) next.addProperty("version", 1);
        if (!next.has("factionGuns")) next.add("factionGuns", new JsonObject());
        if (!next.has("professions")) next.add("professions", new JsonObject());
        if (!next.has("wardrobe")) {
            next.add(
                    "wardrobe",
                    factions.has("wardrobe") && factions.get("wardrobe").isJsonArray()
                            ? factions.getAsJsonArray("wardrobe").deepCopy()
                            : Wardrobe.defaults());
        }
        for (var role : FactionProfessions.all(factions)) {
            if (!role.has("id") || !role.get("id").isJsonPrimitive()) continue;
            ensureRole(next, role);
        }
        if (!next.equals(original) && !JsonUtil.atomicWrite(file, next)) return;
        data = next;
        writable = true;
    }

    private static boolean valid(JsonObject doc) {
        if (doc.has("version") && !"1".equals(doc.get("version").toString())) return false;
        if (doc.has("factionGuns")) {
            if (!doc.get("factionGuns").isJsonObject()) return false;
            for (var v : doc.getAsJsonObject("factionGuns").entrySet())
                if (!v.getValue().isJsonArray()) return false;
        }
        if (doc.has("wardrobe") && !doc.get("wardrobe").isJsonArray()) return false;
        if (!doc.has("professions")) return doc.has("wardrobe") || doc.size() == 0;
        if (!doc.get("professions").isJsonObject()) return false;
        for (var entry : doc.getAsJsonObject("professions").entrySet()) {
            if (!entry.getValue().isJsonObject()) return false;
            var equipment = entry.getValue().getAsJsonObject();
            for (String field : FIELDS) {
                if (equipment.has(field) && !equipment.get(field).isJsonArray()) return false;
            }
        }
        return true;
    }

    /** 仅填缺失字段，显式空数组表示已清空。 */
    static JsonObject ensureRole(JsonObject doc, JsonObject role) {
        String id = role.get("id").getAsString();
        var roles = doc.getAsJsonObject("professions");
        if (!roles.has(id)) roles.add(id, new JsonObject());
        var equipment = roles.getAsJsonObject(id);
        for (String field : FIELDS) {
            if (!equipment.has(field)) {
                equipment.add(
                        field,
                        role.has(field) && role.get(field).isJsonArray()
                                ? role.getAsJsonArray(field).deepCopy()
                                : new JsonArray());
            }
        }
        return equipment;
    }

    JsonObject view(JsonObject role) {
        if (data == null || !role.has("id") || !role.get("id").isJsonPrimitive()) return role;
        var equipment = data.getAsJsonObject("professions")
                .getAsJsonObject(role.get("id").getAsString());

        var merged = role.deepCopy();
        if (equipment != null)
            for (String field : FIELDS) merged.add(field, equipment.get(field).deepCopy());
        var shared = data.getAsJsonObject("factionGuns");
        String fid = FactionProfessions.factionId(role);
        merged.add("factionGuns", shared.has(fid) ? shared.getAsJsonArray(fid).deepCopy() : new JsonArray());
        return merged;
    }

    JsonArray wardrobe(JsonObject factions) {
        var source = data == null ? factions : data;
        if (source.has("wardrobe") && source.get("wardrobe").isJsonArray())
            return source.getAsJsonArray("wardrobe").deepCopy();
        return Wardrobe.defaults();
    }

    JsonObject snapshot() {
        return writable ? data.deepCopy() : null;
    }

    boolean save(JsonObject next) {
        if (!writable) return false;
        if (data.equals(next)) return true;
        if (JsonUtil.readObject(file).filter(data::equals).isEmpty()) {
            LOGGER.error("[CCNR-RP] 装备目录已在外部修改，请重载后再保存: {}", file);
            return false;
        }
        if (!JsonUtil.atomicWrite(file, next)) return false;
        data = next;
        return true;
    }
}
