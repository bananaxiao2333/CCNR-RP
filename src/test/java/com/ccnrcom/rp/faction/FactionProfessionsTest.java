/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.faction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;
import org.junit.jupiter.api.Test;

/** P3 扩展：职业 cmdcamScene 字段 upsert 写盘/回读（空串=移除字段）；职业部署点（复活点）spawn 解析。 */
class FactionProfessionsTest {

    @Test
    void upsertWritesAndReadsCmdcamScene() {
        JsonObject root = new JsonObject();
        List<String> errors = FactionProfessions.upsert(
                root, "medic", "军医", "a", false, 0, "", "", "intro_cam", null, false, id -> id.equals("a"));
        assertTrue(errors.isEmpty(), () -> errors.toString());
        JsonObject def = FactionProfessions.find(root, "medic").orElseThrow();
        assertEquals("intro_cam", FactionProfessions.cmdcamScene(def));

        // 空串 → 移除字段，回读为空
        FactionProfessions.upsert(root, "medic", "军医", "a", false, 0, "", "", "", null, false, id -> id.equals("a"));
        def = FactionProfessions.find(root, "medic").orElseThrow();
        assertEquals("", FactionProfessions.cmdcamScene(def));
    }

    @Test
    void spawnParsesPointsAndRule() {
        JsonObject def = new JsonObject();
        def.addProperty("id", "medic");
        JsonObject spawn = new JsonObject();
        spawn.addProperty("rule", "SINGLE");
        JsonArray pts = new JsonArray();
        JsonObject p1 = new JsonObject();
        p1.addProperty("x", 10);
        p1.addProperty("y", 64);
        p1.addProperty("z", -5);
        p1.addProperty("dim", "minecraft:overworld");
        pts.add(p1);
        JsonObject p2 = new JsonObject();
        p2.addProperty("x", 20);
        p2.addProperty("y", 70);
        p2.addProperty("z", 0);
        pts.add(p2);
        spawn.add("points", pts);
        def.add("spawn", spawn);

        com.ccnrcom.rp.faction.FactionManager.FactionSpawn s = FactionProfessions.spawn(def);
        assertTrue(s != null);
        assertEquals(com.ccnrcom.rp.faction.FactionManager.SPAWN_RULE_SINGLE, s.rule());
        assertEquals(2, s.points().size());
        assertEquals(10.0, s.points().get(0).x());
        assertEquals(64.0, s.points().get(0).y());
        assertEquals(-5.0, s.points().get(0).z());
        assertEquals("minecraft:overworld", s.points().get(0).dim());
        // 未配置 spawn → null（回退阵营/世界复活点）
        JsonObject noSpawn = new JsonObject();
        noSpawn.addProperty("id", "medic");
        assertNull(FactionProfessions.spawn(noSpawn));
        assertNull(FactionProfessions.spawn(null));
    }

    @Test
    void armoryChoicesAreSinglePerSlotAndRejectExpiredIds() {
        JsonObject def = new JsonObject();
        JsonArray armory = new JsonArray();
        armory.add(armoryEntry("hq_compass", 0, "minecraft:compass"));
        armory.add(armoryEntry("hq_radio", 0, "minecraft:clock"));
        armory.add(armoryEntry("hq_helmet", 39, "minecraft:iron_helmet"));
        def.add("armory", armory);
        assertEquals(
                1,
                FactionProfessions.selectedArmory(def, List.of("hq_compass"))
                        .orElseThrow()
                        .size());
        assertTrue(FactionProfessions.selectedArmory(def, List.of("missing")).isEmpty());
        assertTrue(FactionProfessions.selectedArmory(def, List.of("hq_compass", "hq_radio"))
                .isEmpty());
        assertTrue(FactionProfessions.selectedArmory(def, List.of("hq_compass", "hq_compass"))
                .isEmpty());
    }

    private static JsonObject armoryEntry(String id, int slot, String item) {
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.addProperty("name", id);
        o.addProperty("slot", slot);
        o.addProperty("item", item);
        o.addProperty("count", 1);
        return o;
    }

    @Test
    void radioUpsertWritesAndReads() {
        JsonObject root = new JsonObject();
        JsonObject radio = new JsonObject();
        radio.addProperty("speaker", "指挥官");
        JsonArray lines = new JsonArray();
        JsonObject l1 = new JsonObject();
        l1.addProperty("text", "欢迎");
        l1.addProperty("wait", 2.0);
        lines.add(l1);
        radio.add("lines", lines);
        List<String> errors = FactionProfessions.upsert(
                root, "medic", "军医", "a", false, 0, "", "", "", radio, true, id -> id.equals("a"));
        assertTrue(errors.isEmpty(), () -> errors.toString());
        JsonObject def = FactionProfessions.find(root, "medic").orElseThrow();
        assertTrue(FactionProfessions.hasRadioLines(FactionProfessions.radio(def)));
        assertTrue(FactionProfessions.radioDisabled(def));
        FactionProfessions.upsert(
                root, "medic", "军医", "a", false, 0, "", "", "", new JsonObject(), true, id -> id.equals("a"));
        def = FactionProfessions.find(root, "medic").orElseThrow();
        assertNull(FactionProfessions.radio(def));
        assertFalse(FactionProfessions.hasRadioLines(null));
        assertFalse(FactionProfessions.radioDisabled(new JsonObject()));
    }

    @Test
    void professionEditLeavesArmoryUntouched() {
        JsonObject root = new JsonObject();
        JsonArray factions = new JsonArray();
        JsonObject f = new JsonObject();
        f.addProperty("id", "a");
        factions.add(f);
        root.add("factions", factions);
        JsonArray armory = new JsonArray();
        armory.add(armoryEntry("tool", 3, "minecraft:compass"));
        JsonArray professions = new JsonArray();
        JsonObject existing = new JsonObject();
        existing.addProperty("id", "medic");
        existing.addProperty("name", "军医");
        existing.addProperty("factionId", "a");
        existing.add("armory", armory);
        professions.add(existing);
        root.add("professions", professions);
        var save = FactionProfessions.resolveSave(new JsonObject(), existing);
        assertTrue(FactionProfessions.upsert(
                        root, "medic", "新军医", "a", false, 2, "", "", "", null, false, id -> id.equals("a"))
                .isEmpty());
        assertEquals(
                "tool",
                FactionProfessions.armory(FactionProfessions.find(root, "medic").orElseThrow())
                        .get(0)
                        .id());
    }
}
