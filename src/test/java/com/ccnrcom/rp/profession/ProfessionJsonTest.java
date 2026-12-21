/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.profession;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.ccnrcom.rp.profession.ProfessionJson.SlotItem;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;

/** 武器库单条物品 JSON 编解码。 */
class ProfessionJsonTest {
    @Test
    void slotRoundTripKeepsNbt() {
        SlotItem s = new SlotItem(0, "minecraft:iron_sword", 1, "H4sIAA==");
        JsonObject o = ProfessionJson.slotToJson(s);
        assertEquals(s, ProfessionJson.slotFromJson(o, "armory[0]", new ArrayList<>()));
    }

    @Test
    void slotWithoutNbtKeepsNull() {
        SlotItem s = new SlotItem(5, "minecraft:torch", 64, null);
        JsonObject o = ProfessionJson.slotToJson(s);
        assertFalse(o.has("nbt"));
        SlotItem back = ProfessionJson.slotFromJson(o, "armory[0]", new ArrayList<>());
        assertNull(back.nbtBase64());
        assertEquals(64, back.count());
    }

    @Test
    void missingFieldsReported() {
        JsonObject bad = new JsonObject();
        bad.addProperty("slot", 1);
        var errors = new ArrayList<String>();
        assertNull(ProfessionJson.slotFromJson(bad, "armory[0]", errors));
        assertFalse(errors.isEmpty());
    }
}
