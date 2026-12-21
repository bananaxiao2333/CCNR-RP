/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.web;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

class AccessPolicyTest {
    @Test
    void directorNeedsGrantOrDefaultOperator() {
        assertFalse(AccessPolicy.permitted(null, "hq_ceo", false));
        assertTrue(AccessPolicy.permitted(null, "hq_ceo", true));
        assertTrue(AccessPolicy.permitted(null, "custom", false));
        var rule = JsonParser.parseString("{\"roles\":[\"hq_ceo\"]}").getAsJsonObject();
        assertTrue(AccessPolicy.permitted(rule, "hq_ceo", false));
        assertFalse(AccessPolicy.permitted(rule, "custom", true));
        rule.getAsJsonArray("roles").remove(0);
        assertFalse(AccessPolicy.permitted(rule, "hq_ceo", true));
    }

    @Test
    void colorIsOpaqueRgb() {
        assertEquals("#AABB00", AccessPolicy.hex("#aabb00"));
        for (String invalid : new String[] {"#abc", "#00000000", "#GGGGGG", "red", ""})
            assertThrows(IllegalArgumentException.class, () -> AccessPolicy.hex(invalid));
    }
}
