/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.sync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class DataLinkDirectTest {
    @Test
    void localJournalPersistsAndKeepsWorldsSeparate(@org.junit.jupiter.api.io.TempDir java.nio.file.Path world)
            throws Exception {
        var link = new DataLink(world, 1);
        link.start();
        String uuid = "00112233-4455-6677-8899-aabbccddeeff";
        link.recordEvent("deploy", "部署", payload -> payload.setActorUuid(uuid));
        var ack = new java.util.concurrent.atomic.AtomicBoolean();
        link.recordSettlement(
                new SettlementDraft(
                        uuid, "player", "test", 1, 2, 0, 1, 1, List.of(new SettlementDraft.Line("manual", "test", 1))),
                () -> ack.set(true));
        link.stop();
        assertTrue(ack.get());
        assertEquals(1, link.recentEvents().size());
        var file = world.resolve("records").resolve(link.matchId() + ".jsonl");
        var lines = java.nio.file.Files.readAllLines(file);
        assertEquals(2, lines.size());
        assertEquals(
                uuid,
                com.google.gson.JsonParser.parseString(lines.get(0))
                        .getAsJsonObject()
                        .getAsJsonObject("data")
                        .get("actorUuid")
                        .getAsString());
        assertEquals(
                2,
                com.google.gson.JsonParser.parseString(lines.get(1))
                        .getAsJsonObject()
                        .getAsJsonObject("data")
                        .get("xpAfter")
                        .getAsInt());
        var other = new DataLink(world, 1);
        other.start();
        other.stop();
        assertTrue(!other.matchId().equals(link.matchId()));
        assertEquals(lines, java.nio.file.Files.readAllLines(file));
    }
}
