/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.web;

import com.ccnrcom.rp.CCNRRPMod;
import com.ccnrcom.rp.attribute.AttributeService;
import com.ccnrcom.rp.faction.FactionProfessions;
import com.ccnrcom.rp.status.CharacterStatus;
import com.ccnrcom.rp.util.JsonUtil;
import com.google.gson.*;
import com.mojang.authlib.GameProfile;
import java.nio.file.*;
import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraftforge.fml.loading.FMLPaths;

/** UUID grants, read and modified only on the server thread. */
public final class AccessPolicy {
    private AccessPolicy() {}

    private static Path path;
    private static JsonObject data;
    private static boolean broken;
    private static final String DIRECTOR = "hq_ceo", GOLD = "#FFDA41";

    static JsonObject initial() {
        var root = new JsonObject();
        root.addProperty("revision", 0);
        for (String key : List.of("players", "titles", "colors", "names")) root.add(key, new JsonObject());
        return root;
    }

    public static void load() {
        path = FMLPaths.CONFIGDIR.get().resolve("ccnr_rp/access/permissions.json");
        data = initial();
        broken = false;
        try {
            if (Files.notExists(path)) {
                if (!JsonUtil.atomicWrite(path, data)) throw new IllegalStateException();
            } else {
                var doc = JsonUtil.readObject(path).orElseThrow();
                doc.get("revision").getAsLong();
                for (String key : List.of("players", "titles", "colors", "names"))
                    if (!doc.has(key) || !doc.get(key).isJsonObject()) throw new IllegalArgumentException();
                for (var e : doc.getAsJsonObject("players").entrySet()) {
                    UUID.fromString(e.getKey());
                    var value = e.getValue().getAsJsonObject();
                    value.getAsJsonArray("roles").size();
                    value.getAsJsonArray("titles").size();
                    value.get("active").getAsString();
                }
                data = doc;
            }
        } catch (Exception ex) {
            broken = true;
            org.apache.logging.log4j.LogManager.getLogger().error("无法读取玩家权限，已阻止部署和写入，请检查 {}", path, ex);
        }
    }

    public static void login(ServerPlayer p) {
        String id = p.getStringUUID(), name = p.getGameProfile().getName();
        if (!broken && !name.equals(text(names(), id))) {
            var next = data.deepCopy();
            next.getAsJsonObject("names").addProperty(id, name);
            if (JsonUtil.atomicWrite(path, next)) data = next;
        }
        enforce(p);
    }

    private static JsonObject names() {
        return data.getAsJsonObject("names");
    }

    private static String text(JsonObject o, String k) {
        return o != null && o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : "";
    }

    private static boolean has(JsonObject rule, String key, String id) {
        return rule.getAsJsonArray(key).contains(new JsonPrimitive(id));
    }

    private static JsonObject rule(String id) {
        return data.getAsJsonObject("players").getAsJsonObject(id);
    }

    static boolean permitted(JsonObject rule, String role, boolean op) {
        return rule != null ? has(rule, "roles", role) : !DIRECTOR.equals(role) || op;
    }

    private static boolean privileged(MinecraftServer server, UUID id) {
        var player = server.getPlayerList().getPlayer(id);
        var profile = player == null ? new GameProfile(id, text(names(), id.toString())) : player.getGameProfile();
        return server.isSingleplayerOwner(profile) || server.getPlayerList().isOp(profile);
    }

    public static boolean allowed(ServerPlayer p, String role) {
        return !broken
                && permitted(
                        rule(p.getStringUUID()),
                        role,
                        privileged(p.serverLevel().getServer(), p.getUUID()));
    }

    private static void enforce(ServerPlayer p) {
        var u = CCNRRPMod.users;
        String id = p.getStringUUID();
        if (u == null || !u.isAlive(id) || allowed(p, u.professionId(id))) return;
        u.setStatus(id, CharacterStatus.OBSERVING);
        u.setRole(id, "", "");
        u.save();
        AttributeService.clear(p);
        p.setGameMode(GameType.SPECTATOR);
        p.sendSystemMessage(net.minecraft.network.chat.Component.translatable("ccnr_rp.access.revoked"));
    }

    private static JsonObject title(String id, String name, String description, String color) {
        var t = new JsonObject();
        t.addProperty("id", id);
        t.addProperty("name", name);
        t.addProperty("description", description);
        t.addProperty("color", color);
        return t;
    }

    private static JsonObject title(String id) {
        return id.equals("director")
                ? title("director", "设施总监", "这个设施里没有人能审判我", "#FF5050")
                : data.getAsJsonObject("titles").getAsJsonObject(id);
    }

    private static String active(String id, String role) {
        var r = rule(id);
        if (r == null) return DIRECTOR.equals(role) ? "director" : "";
        String selected = text(r, "active");
        return has(r, "titles", selected) ? selected : "";
    }

    private static String color(String role) {
        String hex = text(data.getAsJsonObject("colors"), role);
        return hex.matches("#[0-9a-fA-F]{6}") ? hex : GOLD;
    }

    public static void decorate(JsonObject tag, String uuid, String role) {
        var t = title(active(uuid, role));
        tag.addProperty("title", text(t, "name"));
        tag.addProperty("titleColor", text(t, "color"));
        tag.addProperty("professionColor", color(role));
    }

    public static JsonObject personal(ServerPlayer p) {
        var id = p.getStringUUID();
        var doc = new JsonObject();
        var roles = new JsonArray();
        var titles = new JsonArray();
        var colors = new JsonObject();
        var r = rule(id);
        for (String role : CCNRRPMod.factions.professionIds()) {
            if (allowed(p, role)) roles.add(role);
            colors.addProperty(role, color(role));
        }
        if (r != null) {
            for (var t : r.getAsJsonArray("titles")) {
                var row = title(t.getAsString());
                if (row != null) titles.add(row.deepCopy());
            }
        } else if (allowed(p, DIRECTOR)) titles.add(title("director"));
        doc.add("roles", roles);
        doc.add("titles", titles);
        doc.add("colors", colors);
        doc.addProperty("custom", r != null);
        doc.addProperty("active", active(id, CCNRRPMod.users.professionId(id)));
        return doc;
    }

    public static JsonObject state(MinecraftServer server) {
        require(!broken, "权限文件损坏，请修复后重启服务端");
        var out = new JsonObject();
        out.add("revision", data.get("revision"));
        var roles = new JsonArray();
        var players = new JsonArray();
        var titles = new JsonArray();
        titles.add(title("director"));
        for (var entry : data.getAsJsonObject("titles").entrySet())
            titles.add(entry.getValue().deepCopy());
        for (String id : CCNRRPMod.factions.professionIds()) {
            var def = CCNRRPMod.factions.findProfession(id).orElseThrow();
            var row = new JsonObject();
            row.addProperty("id", id);
            row.addProperty("name", FactionProfessions.idsSafeName(def));
            var fid = FactionProfessions.factionId(def);
            var faction = CCNRRPMod.factions.graph().factions().get(fid);
            row.addProperty("faction", faction == null ? fid : faction.name());
            row.addProperty("color", color(id));
            roles.add(row);
        }
        Set<String> ids = new LinkedHashSet<>();
        for (var p : server.getPlayerList().getPlayers()) ids.add(p.getStringUUID());
        ids.addAll(names().keySet());
        ids.addAll(CCNRRPMod.users.uuids());
        ids.addAll(data.getAsJsonObject("players").keySet());
        for (var id : ids) {
            UUID uuid;
            try {
                uuid = UUID.fromString(id);
            } catch (IllegalArgumentException bad) {
                continue;
            }
            var p = server.getPlayerList().getPlayer(uuid);
            var row = new JsonObject();
            var r = rule(id);
            row.addProperty("uuid", id);
            row.addProperty("online", p != null);
            row.addProperty(
                    "name", p == null ? text(names(), id) : p.getGameProfile().getName());
            row.addProperty("custom", r != null);
            boolean op = privileged(server, uuid);
            var granted = new JsonArray();
            for (var role : roles) {
                String roleId = text(role.getAsJsonObject(), "id");
                if (permitted(r, roleId, op)) granted.add(roleId);
            }
            row.add("roles", granted);
            var ts = new JsonArray();
            if (r != null) {
                for (var v : r.getAsJsonArray("titles")) if (title(v.getAsString()) != null) ts.add(v);
            } else if (op) ts.add("director");
            row.add("titles", ts);
            row.addProperty("active", active(id, p == null ? "" : CCNRRPMod.users.professionId(id)));
            players.add(row);
        }
        out.add("players", players);
        out.add("roles", roles);
        out.add("titles", titles);
        return out;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalArgumentException(message);
    }

    static String hex(String v) {
        require(v.matches("#[a-fA-F0-9]{6}"), "请输入六位十六进制颜色");
        return v.toUpperCase(Locale.ROOT);
    }

    private static String plain(String value, int limit) {
        require(
                value.length() <= limit && value.chars().noneMatch(ch -> ch == 167 || Character.isISOControl(ch)),
                "文本过长或含格式控制符");
        return value.strip();
    }

    private static void commit(JsonObject next) {
        require(!broken, "权限文件不可写");
        next.addProperty("revision", data.get("revision").getAsLong() + 1);
        require(JsonUtil.atomicWrite(path, next), "写入权限文件失败");
        data = next;
    }

    public static void choose(ServerPlayer p, String selected) {
        var id = p.getStringUUID();
        var r = rule(id);
        require(r != null && (selected.isEmpty() || has(r, "titles", selected) && title(selected) != null), "未授权称号");
        var next = data.deepCopy();
        next.getAsJsonObject("players").getAsJsonObject(id).addProperty("active", selected);
        commit(next);
        CCNRRPMod.characters.sendList(p);
        CCNRRPMod.characters.broadcastPlayerTags();
    }

    public static JsonObject save(MinecraftServer server, JsonObject request) {
        require(request.has("revision") && request.get("revision").equals(data.get("revision")), "数据已更新，请刷新后重试");
        var next = data.deepCopy();
        var jobs = CCNRRPMod.factions.professionIds();
        UUID changed = null;
        switch (text(request, "action")) {
            case "color" -> {
                String id = text(request, "role");
                require(jobs.contains(id), "职业不存在");
                next.getAsJsonObject("colors").addProperty(id, hex(text(request, "color")));
            }
            case "title" -> {
                String id = text(request, "id");
                require(id.matches("[a-zA-Z0-9_-]{1,48}") && !id.equals("director"), "称号编号无效或已保留");
                String name = plain(text(request, "name"), 24);
                require(!name.isBlank(), "称号名称不能为空");
                var titles = next.getAsJsonObject("titles");
                require(titles.has(id) || titles.size() < 128, "最多创建 128 个称号");
                titles.add(id, title(id, name, plain(text(request, "description"), 160), hex(text(request, "color"))));
            }
            case "player", "reset" -> {
                String id = text(request, "uuid").toLowerCase(Locale.ROOT);
                changed = UUID.fromString(id);
                require(changed.toString().equals(id), "UUID 格式无效");
                var players = next.getAsJsonObject("players");
                if (text(request, "action").equals("reset")) players.remove(id);
                else {
                    var grant = new JsonObject();
                    for (String key : List.of("roles", "titles")) {
                        require(request.has(key) && request.get(key).isJsonArray(), "缺少权限清单");
                        var values = new JsonArray();
                        for (var item : request.getAsJsonArray(key)) {
                            require(
                                    item.isJsonPrimitive()
                                            && item.getAsJsonPrimitive().isString(),
                                    "无效的编号");
                            String value = item.getAsString();
                            require(key.equals("roles") ? jobs.contains(value) : title(value) != null, "职业或称号不存在，请刷新");
                            if (!values.contains(item)) values.add(item);
                        }
                        grant.add(key, values);
                    }
                    String active = text(request, "active");
                    require(active.isEmpty() || has(grant, "titles", active), "当前称号必须已授权");
                    grant.addProperty("active", active);
                    players.add(id, grant);
                }
            }
            default -> throw new IllegalArgumentException("不支持的操作");
        }
        commit(next);
        for (var p : server.getPlayerList().getPlayers())
            if (changed == null || p.getUUID().equals(changed)) {
                enforce(p);
                CCNRRPMod.characters.sendList(p);
            }
        CCNRRPMod.characters.broadcastPlayerTags();
        return state(server);
    }
}
