/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.profession;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class DirectorArsenalTest {
    @Test
    void onlyDefaultRoleIsDirector() throws Exception {
        var doc = JsonParser.parseString(
                        Files.readString(Path.of("src/main/resources/assets/ccnr_rp/defaults/factions.json")))
                .getAsJsonObject();
        assertEquals(6, doc.getAsJsonArray("factions").size());
        var jobs = doc.getAsJsonArray("professions");
        assertEquals(1, jobs.size());
        var job = jobs.get(0).getAsJsonObject();
        assertTrue(DirectorArsenal.allowed(job));
        assertEquals("设施总监", job.get("name").getAsString());
        assertEquals("这个设施里没有人能审判我", job.get("profile").getAsString());
        job.addProperty("factionId", "qdf");
        assertFalse(DirectorArsenal.allowed(job));
        job.addProperty("factionId", "admin_hq");
        job.addProperty("id", "another_role");
        assertFalse(DirectorArsenal.allowed(job));
        assertFalse(DirectorArsenal.allowed(null));
    }
}
