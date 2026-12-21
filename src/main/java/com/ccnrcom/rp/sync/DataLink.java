/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.sync;

import com.ccnrcom.rp.CCNRRPMod;
import com.google.gson.JsonObject;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** 存档内独立流水。玩家经验和角色状态由 UserService 保存。 */
public final class DataLink {
    private static final Logger LOGGER = LogManager.getLogger();
    private final java.nio.file.Path directory;
    private final int recentCap;
    private final Deque<JsonObject> recent = new ArrayDeque<>();
    private final String matchId = UUID.randomUUID().toString();
    private java.io.BufferedWriter writer;
    private long count, failed;
    private String error = "";

    public DataLink(java.nio.file.Path world, int cap) {
        directory = world.resolve("records");
        recentCap = Math.max(1, cap);
    }

    public void start() {
        try {
            java.nio.file.Files.createDirectories(directory);
            writer = java.nio.file.Files.newBufferedWriter(
                    directory.resolve(matchId + ".jsonl"), java.nio.file.StandardOpenOption.CREATE_NEW);
        } catch (java.io.IOException e) {
            failure(e);
        }
    }

    public void flush() {
        try {
            if (writer != null) writer.flush();
        } catch (java.io.IOException e) {
            failure(e);
        }
    }

    public void stop() {
        try {
            if (writer != null) writer.close();
        } catch (java.io.IOException e) {
            failure(e);
        } finally {
            writer = null;
        }
    }

    private void failure(java.io.IOException e) {
        failed++;
        error = e.toString();
        LOGGER.error("保存流水失败", e);
    }

    public String matchId() {
        return matchId;
    }

    public void recordEvent(String kind, String summary, Consumer<EventPayload> fill) {
        var payload = new Payload();
        if (fill != null) fill.accept(payload);
        append(kind, summary, new com.google.gson.Gson().toJsonTree(payload));
    }

    public void recordEvent(String kind, String summary) {
        recordEvent(kind, summary, null);
    }

    private boolean append(String kind, String summary, com.google.gson.JsonElement payload) {
        JsonObject row = new JsonObject();
        row.addProperty("kind", kind);
        row.addProperty("text", summary);
        row.addProperty("at", System.currentTimeMillis());
        row.add("data", payload);
        recent.addLast(row);
        while (recent.size() > recentCap) recent.removeFirst();
        if (writer == null) return false;
        try {
            writer.write(row.toString());
            writer.newLine();
            writer.flush();
            count++;
            return true;
        } catch (java.io.IOException e) {
            failure(e);
            return false;
        }
    }

    public void recordSettlement(SettlementDraft draft, Runnable ack) {
        if (append("settlement", draft.playerUuid(), new com.google.gson.Gson().toJsonTree(draft)) && ack != null)
            ack.run();
    }

    public List<JsonObject> recentEvents() {
        return List.copyOf(recent);
    }

    public JsonObject statusPayload() {
        var out = new JsonObject();
        out.addProperty("enabled", true);
        out.addProperty("state", writer == null ? "ERROR" : "READY");
        out.addProperty("target", directory.toString());
        out.addProperty("serverId", matchId);
        out.addProperty("sentOk", count);
        out.addProperty("sentFail", failed);
        out.addProperty("pending", 0);
        out.addProperty("dropped", 0);
        out.addProperty("lastError", error);
        var profiles = new JsonObject();
        profiles.addProperty(
                "known", CCNRRPMod.users == null ? 0 : CCNRRPMod.users.uuids().size());
        profiles.addProperty("failed", 0);
        out.add("profiles", profiles);
        return out;
    }

    private static final class Payload implements EventPayload {
        String definitionId = "",
                phaseId = "",
                previousPhaseId = "",
                actorUuid = "",
                targetUuid = "",
                payloadJson = "{}";

        public EventPayload setDefinitionId(String value) {
            definitionId = nz(value);
            return this;
        }

        public EventPayload setPhaseId(String value) {
            phaseId = nz(value);
            return this;
        }

        public EventPayload setPreviousPhaseId(String value) {
            previousPhaseId = nz(value);
            return this;
        }

        public EventPayload setActorUuid(String value) {
            actorUuid = nz(value);
            return this;
        }

        public EventPayload setTargetUuid(String value) {
            targetUuid = nz(value);
            return this;
        }

        public EventPayload setPayloadJson(String value) {
            payloadJson = nz(value);
            return this;
        }

        private static String nz(String value) {
            return value == null ? "" : value;
        }
    }

    public enum State {
        DISABLED,
        CONNECTING,
        READY,
        DOWN
    }
}
