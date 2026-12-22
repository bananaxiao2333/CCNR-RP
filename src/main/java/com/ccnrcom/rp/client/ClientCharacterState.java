/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

import com.ccnrcom.rp.status.CharacterStatus;
import com.ccnrcom.rp.util.JsonUtil;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;

public final class ClientCharacterState {
    private static final List<JsonObject> characters = new ArrayList<>();
    private static final List<JsonObject> factions = new ArrayList<>();
    private static final List<JsonObject> groups = new ArrayList<>();
    private static final List<JsonObject> professions = new ArrayList<>();
    private static JsonObject settings = new JsonObject();
    private static JsonObject serverConfig = new JsonObject();
    /** 玩家头顶悬浮标签开关（服务端同步，默认开）。 */
    private static boolean nametagEnabled = true;
    /** 玩家头顶悬浮标签阵营徽章大小（服务端同步，默认 9；0=不显示徽章）。 */
    private static int nametagBadgeSize = 9;
    /** 玩家头顶悬浮标签离头顶高度（格，服务端同步，默认 0.9）。 */
    private static double nametagOffset = 0.9;
    /** 击杀友好提示距聊天区上方的额外间距（像素，服务端同步，默认 4）。 */
    private static int killNoticeOffset = 4;

    private static boolean isAdmin = false;
    private static boolean autoOpenPending = false;
    private static boolean panelLocked = false;
    /** 已上传音乐名（管理面板补全提示）。 */
    private static final List<String> musicList = new ArrayList<>();
    /** CMDCam 已保存场景名（管理面板 CMDCam 场景输入项补全提示；未装/读取失败=空）。 */
    private static final List<String> camScenes = new ArrayList<>();
    /** 已注册属性 id（原版 + 已装 mod；「阵营属性档案」属性 id 输入框补全；未同步=空）。 */
    private static final List<String> attributeIds = new ArrayList<>();

    // 用户维度（经验随用户走 / 支援开关）
    private static long userXp = 0;
    private static int userLevel = 0;
    /**
     * 该等级是否已被数据服务（CCNR-Data）确认。**false = 界面不得显示任何等级**。
     *
     * <p>默认 false 而不是 true：连接建立到第一次确认之间有一段真空期，默认 true 会让这段真空期
     * 显示上一局的旧值 —— 那比不显示更糟（看起来像"等级掉了"）。
     */
    private static boolean userLevelKnown = false;
    /** 当前等级内的进度 0..1（服务端算好下发；客户端没有曲线，算不出来也不该算）。 */
    private static float userLevelProgress = 0f;

    /** 关系测定图边（a↔b 生效关系；来自 CharacterListS2C 的 relations）。 */
    private static final List<JsonObject> relations = new ArrayList<>();
    /** 原始关系规则（管理面板编辑用；来自 CharacterListS2C 的 relationRules）。 */
    private static final List<JsonObject> relationRules = new ArrayList<>();
    /** 是否已在本连接内武装过入服自动开面板（每登录一次，防每次列表同步反复弹面板）。 */
    private static boolean autoOpenArmed = false;
    // 用户级身份（v2：删除角色实体后唯一身份）
    private static CharacterStatus userStatus = CharacterStatus.OBSERVING;
    private static String userProfessionId = "";
    private static String userFactionId = "";
    private static long userCooldownUntil = 0;
    // 全玩家头顶标签（uuid -> 档案摘要；旁观者视角渲染其他玩家阵营/职业/等级）
    private static final java.util.Map<String, PlayerTag> playerTags = new java.util.HashMap<>();

    private ClientCharacterState() {}

    /** 其他玩家头顶标签（客户端镜像）。 */
    public record PlayerTag(
            String name, String professionId, String factionId, String title, int titleColor, int professionColor) {}

    static JsonObject access = new JsonObject();

    static int color(JsonObject obj, String key, int fallback) {
        String hex = str(obj, key, "");
        return hex.matches("#[0-9a-fA-F]{6}") ? 0xff000000 | Integer.parseInt(hex.substring(1), 16) : fallback;
    }

    static boolean allowedRole(String role) {
        return !access.has("roles") || access.getAsJsonArray("roles").contains(new com.google.gson.JsonPrimitive(role));
    }

    /** 更新全玩家头顶标签（服务端 PlayerTagsS2C 下发）。 */
    public static synchronized void setPlayerTags(String payload) {
        playerTags.clear();
        if (payload == null || payload.isBlank()) {
            return;
        }
        try {
            JsonObject root = JsonUtil.GSON.fromJson(payload, JsonObject.class);
            if (root == null) {
                return;
            }
            for (var e : root.entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                playerTags.put(
                        e.getKey(),
                        new PlayerTag(
                                str(o, "name", e.getKey()),
                                str(o, "professionId", ""),
                                str(o, "factionId", ""),
                                str(o, "title", ""),
                                color(o, "titleColor", 0xffff5050),
                                color(o, "professionColor", 0xffffda41)));
            }
        } catch (Exception ignored) {
            // 标签数据异常仅丢弃本次更新
        }
    }

    /** 某玩家头顶标签（无则 null）。 */
    public static synchronized PlayerTag playerTag(String uuid) {
        return playerTags.get(uuid);
    }

    private static String str(JsonObject o, String key, String def) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : def;
    }

    public static synchronized void setList(String payload) {
        JsonObject root = JsonUtil.GSON.fromJson(payload, JsonObject.class);
        if (root == null) {
            return;
        }
        if (root.has("wardrobe") && root.get("wardrobe").isJsonArray())
            WorkshopOutfit.sync(root.getAsJsonArray("wardrobe"));
        // 角色列表只携带公开配置，不替换已收到的管理面板字段。
        serverConfig.remove("weaponDistribution");
        if (root.has("serverConfig") && root.get("serverConfig").isJsonObject()) {
            var config = root.getAsJsonObject("serverConfig");
            if (config.has("weaponDistribution"))
                serverConfig.add("weaponDistribution", config.get("weaponDistribution"));
        }
        access = root.has("access") ? root.getAsJsonObject("access") : new JsonObject();
        if (root.has("equipment")) WorkshopOutfit.receive(root.getAsJsonObject("equipment"));
        factions.clear();
        if (root.has("factions")) {
            for (JsonElement e : root.getAsJsonArray("factions")) {
                factions.add(e.getAsJsonObject());
            }
        }
        professions.clear();
        if (root.has("professions")) {
            for (JsonElement e : root.getAsJsonArray("professions")) {
                professions.add(e.getAsJsonObject());
            }
        }
        groups.clear();
        if (root.has("groups") && root.get("groups").isJsonArray()) {
            for (JsonElement e : root.getAsJsonArray("groups")) {
                if (e.isJsonObject()) {
                    groups.add(e.getAsJsonObject());
                }
            }
        }
        relations.clear();
        if (root.has("relations") && root.get("relations").isJsonArray()) {
            for (JsonElement e : root.getAsJsonArray("relations")) {
                if (e.isJsonObject()) {
                    relations.add(e.getAsJsonObject());
                }
            }
        }
        relationRules.clear();
        if (root.has("relationRules") && root.get("relationRules").isJsonArray()) {
            for (JsonElement e : root.getAsJsonArray("relationRules")) {
                if (e.isJsonObject()) {
                    relationRules.add(e.getAsJsonObject());
                }
            }
        }
        if (root.has("settings") && root.get("settings").isJsonObject()) {
            settings = root.getAsJsonObject("settings");
        }
        isAdmin = root.has("admin") && root.get("admin").getAsBoolean();
        if (root.has("userXp")) {
            userXp = root.get("userXp").getAsLong();
        }
        if (root.has("userLevel")) {
            userLevel = root.get("userLevel").getAsInt();
        }
        // 缺键时按「未确认」处理：老服务端/异常载荷不该让客户端显示一个来源不明的等级
        userLevelKnown =
                root.has("userLevelKnown") && root.get("userLevelKnown").getAsBoolean();
        userLevelProgress = 0f;
        if (root.has("status")) {
            userStatus = CharacterStatus.parse(root.get("status").getAsString());
        }
        if (root.has("professionId")) {
            userProfessionId = root.get("professionId").getAsString();
        }
        if (root.has("factionId")) {
            userFactionId = root.get("factionId").getAsString();
        }
        if (root.has("cooldownUntil")) {
            userCooldownUntil = root.get("cooldownUntil").getAsLong();
        }
        panelLocked = false;
        // 玩家头顶悬浮标签配置跟随服务端（服务端权威）
        if (root.has("nametagEnabled")) {
            nametagEnabled = root.get("nametagEnabled").getAsBoolean();
        }
        if (root.has("nametagBadgeSize")) {
            nametagBadgeSize = root.get("nametagBadgeSize").getAsInt();
        }
        if (root.has("nametagOffset")) {
            nametagOffset = root.get("nametagOffset").getAsDouble();
        }
        if (root.has("killNoticeOffset")) {
            killNoticeOffset = root.get("killNoticeOffset").getAsInt();
        }
        // 入服自动开面板不在列表同步时武装——等素材同步完成后由 armAutoOpenPanel() 武装
        // （同步完成前部署被禁用，面板提前打开无意义）。
    }

    /** 素材同步完成后武装自动开面板（每连接仅一次；受服务端设置 openPanelOnJoin 控制）。 */
    public static synchronized void armAutoOpenPanel() {
        if (!autoOpenArmed) {
            autoOpenArmed = true;
            autoOpenPending = bool("openPanelOnJoin", true) && !panelLocked;
        }
    }

    public static synchronized void resetForJoin() {
        serverConfig = new JsonObject();
        autoOpenArmed = false;
        autoOpenPending = false;
        // 管理权限默认拒绝：否则在 A 服是管理员、切到 B 服（或重连后尚未收到列表）时会**沿用上一个服的
        // isAdmin=true**，管理面板就能被打开。服务端随后会用 CharacterListS2C 的 admin 字段重下发真值
        // （applyUserListFields → Permissions.canAdmin），所以清成 false 不会误伤真管理员。
        isAdmin = false;
        // 等级回到「未确认」：换服/重连后必须等数据服务重新确认，不能沿用上一个服的值
        userLevelKnown = false;
        userLevelProgress = 0f;
    }

    /**
     * 用户经验/等级更新（结算推送，服务端权威）。
     *
     * @param levelKnown false = 数据服务尚未确认该等级 → 界面不显示等级（{@link #userLevel()} 无意义）
     */
    public static synchronized void setUserXp(long xp, int level, boolean levelKnown, float levelProgress) {
        userXp = xp;
        userLevel = level;
        userLevelKnown = levelKnown;
        userLevelProgress = levelProgress;
    }

    public static synchronized long userXp() {
        return userXp;
    }

    /**
     * 玩家等级。**调用前必须先看 {@link #userLevelKnown()}**：未确认时这个值没有意义，
     * 任何把它画到界面上的地方都是 bug。
     */
    public static synchronized int userLevel() {
        return userLevel;
    }

    /** 等级是否已被数据服务确认。false = 不显示等级（不是"显示 0 级"）。 */
    public static synchronized boolean userLevelKnown() {
        return userLevelKnown;
    }

    /** 当前等级内的进度 0..1（服务端下发；未确认时为 0）。 */
    public static synchronized float userLevelProgress() {
        return userLevelKnown ? userLevelProgress : 0f;
    }

    /** 玩家头顶悬浮标签开关（服务端同步）。 */
    public static synchronized boolean nametagEnabled() {
        return nametagEnabled;
    }

    /** 玩家头顶悬浮标签阵营徽章大小（服务端同步；0=不显示徽章）。 */
    public static synchronized int nametagBadgeSize() {
        return nametagBadgeSize;
    }

    /** 玩家头顶悬浮标签离头顶高度（格，服务端同步）。 */
    public static synchronized double nametagOffset() {
        return nametagOffset;
    }

    /** 击杀友好提示距聊天区上方的额外间距（像素，服务端同步）。 */
    public static synchronized int killNoticeOffset() {
        return killNoticeOffset;
    }

    // ---------- 用户级身份（v2） ----------

    public static synchronized CharacterStatus userStatus() {
        return userStatus;
    }

    public static synchronized String userProfessionId() {
        return userProfessionId;
    }

    public static synchronized String userFactionId() {
        return userFactionId;
    }

    public static synchronized long userCooldownUntil() {
        return userCooldownUntil;
    }

    public static synchronized boolean isDeployed() {
        return userStatus == CharacterStatus.ALIVE;
    }

    /** 用户级身份更新（部署/状态变化推送）。 */
    public static synchronized void setUserStatus(CharacterStatus status) {
        if (status != null) {
            userStatus = status;
        }
    }

    public static synchronized void setUserRole(String professionId, String factionId) {
        userProfessionId = professionId == null ? "" : professionId;
        userFactionId = factionId == null ? "" : factionId;
    }

    /** 关系测定图边（阵营对 + 生效类型）。 */
    public static synchronized List<JsonObject> relations() {
        return List.copyOf(relations);
    }

    /** 原始关系规则（管理面板编辑用）。 */
    public static synchronized List<JsonObject> relationRules() {
        return List.copyOf(relationRules);
    }

    /** 面板锁（v2：已取消打开限制，恒为 false，K 面板任意时刻可开）。 */
    public static synchronized boolean panelLocked() {
        return panelLocked;
    }

    private static void refreshPanelLocked() {
        panelLocked = false;
    }

    private static boolean bool(String key, boolean def) {
        try {
            if (!settings.has(key)) {
                return def;
            }
            return settings.get(key).getAsBoolean();
        } catch (Exception e) {
            return def;
        }
    }

    /** 字符串设置项当前值（缺省按 ManagerSettings 默认值，与服务端一致）。 */
    public static synchronized String settingString(String key, String def) {
        try {
            if (!settings.has(key)) {
                return def;
            }
            return settings.get(key).getAsString();
        } catch (Exception e) {
            return def;
        }
    }

    public static synchronized List<JsonObject> factions() {
        return List.copyOf(factions);
    }

    /** 阵营组（服务端顶层数组；管理面板组编辑器列举用）。 */
    public static synchronized List<JsonObject> groups() {
        return List.copyOf(groups);
    }

    public static synchronized List<JsonObject> professions() {
        return List.copyOf(professions);
    }

    public static synchronized List<JsonObject> professionsOf(String factionId) {
        return professions.stream()
                .filter(p ->
                        p.has("factionId") && p.get("factionId").getAsString().equals(factionId))
                .toList();
    }

    /** 职位显示名（无则回退原始 id，避免空串）。 */
    public static synchronized String professionName(String professionId) {
        for (JsonObject p : professions) {
            String pid = p.has("id") && !p.get("id").isJsonNull() ? p.get("id").getAsString() : "";
            if (pid.equals(professionId)) {
                String n = p.has("name") && !p.get("name").isJsonNull()
                        ? p.get("name").getAsString()
                        : "";
                return n.isBlank() ? professionId : n;
            }
        }
        return professionId;
    }

    /** 职位所属阵营显示名（无则回退阵营 id，再回退空串——用于邀请显示，避免露出内部 ID）。 */
    public static synchronized String factionNameOf(String professionId) {
        for (JsonObject p : professions) {
            String pid = p.has("id") && !p.get("id").isJsonNull() ? p.get("id").getAsString() : "";
            if (pid.equals(professionId)) {
                String fid = p.has("factionId") && !p.get("factionId").isJsonNull()
                        ? p.get("factionId").getAsString()
                        : "";
                for (JsonObject f : factions) {
                    String f2 = f.has("id") && !f.get("id").isJsonNull()
                            ? f.get("id").getAsString()
                            : "";
                    if (fid.equals(f2)) {
                        String n = f.has("name") && !f.get("name").isJsonNull()
                                ? f.get("name").getAsString()
                                : "";
                        return n.isBlank() ? fid : n;
                    }
                }
                return fid;
            }
        }
        return "";
    }

    public static synchronized JsonObject find(String charId) {
        return characters.stream()
                .filter(c -> c.get("id").getAsString().equals(charId))
                .findFirst()
                .orElse(null);
    }

    /** serverconfig 当前值（管理面板程序化设定；key → 数值）。 */
    public static synchronized JsonObject serverConfig() {
        return serverConfig;
    }

    public static synchronized boolean weaponDistributionEnabled() {
        var value = serverConfig.get("weaponDistribution");
        return value != null
                && value.isJsonPrimitive()
                && value.getAsJsonPrimitive().isBoolean()
                && value.getAsBoolean();
    }

    public static synchronized boolean settingBool(String key, boolean def) {
        return bool(key, def);
    }

    /** 管理面板开关键列表（程序化渲染用；键来自服务端 settings.json 下发）。 */
    public static synchronized List<String> settingKeys() {
        return com.ccnrcom.rp.config.ManagerSettings.keys();
    }

    public static synchronized boolean isAdmin() {
        return isAdmin;
    }

    /** 管理器状态（ManagerStateS2C）更新。 */
    public static synchronized void setManager(String payload) {
        JsonObject root = JsonUtil.GSON.fromJson(payload, JsonObject.class);
        if (root == null) {
            return;
        }
        if (root.has("settings") && root.get("settings").isJsonObject()) {
            settings = root.getAsJsonObject("settings");
        }
        serverConfig = root.has("serverConfig") && root.get("serverConfig").isJsonObject()
                ? root.getAsJsonObject("serverConfig")
                : new JsonObject();
        isAdmin = root.has("admin") && root.get("admin").getAsBoolean();
        camScenes.clear();
        if (root.has("camScenes") && root.get("camScenes").isJsonArray()) {
            for (JsonElement e : root.getAsJsonArray("camScenes")) {
                if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isString()) {
                    camScenes.add(e.getAsString());
                }
            }
        }
        attributeIds.clear();
        if (root.has("attributeIds") && root.get("attributeIds").isJsonArray()) {
            for (JsonElement e : root.getAsJsonArray("attributeIds")) {
                if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isString()) {
                    attributeIds.add(e.getAsString());
                }
            }
        }
        CharacterManagementScreen.refreshIfOpen();
        RpAdminScreen.refreshIfOpen();
    }

    private static void copyArray(JsonObject root, String key, List<JsonObject> out) {
        if (root.has(key) && root.get(key).isJsonArray()) {
            for (JsonElement e : root.getAsJsonArray(key)) {
                if (e.isJsonObject()) {
                    out.add(e.getAsJsonObject());
                }
            }
        }
    }

    public static synchronized String professionProfile(String professionId) {
        for (JsonObject p : professions) {
            String pid = p.has("id") && !p.get("id").isJsonNull() ? p.get("id").getAsString() : "";
            if (pid.equals(professionId)) {
                return p.has("profile") && !p.get("profile").isJsonNull()
                        ? p.get("profile").getAsString()
                        : "";
            }
        }
        return "";
    }

    private static int num(JsonObject o, String key, int def) {
        try {
            return o.has(key) ? o.get(key).getAsInt() : def;
        } catch (Exception e) {
            return def;
        }
    }

    /** 已上传音乐名列表（JSON 数组字符串载荷）。 */
    public static synchronized void setMusicList(String payload) {
        musicList.clear();
        try {
            JsonArray a = JsonUtil.GSON.fromJson(payload, JsonArray.class);
            if (a != null) {
                for (JsonElement e : a) {
                    if (e.isJsonPrimitive()) {
                        musicList.add(e.getAsString());
                    }
                }
            }
        } catch (Exception ignored) {
            // 解析失败保持空列表
        }
    }

    public static synchronized List<String> musicList() {
        return List.copyOf(musicList);
    }

    /** CMDCam 已保存场景名列表（管理面板补全提示数据源）。 */
    public static synchronized List<String> camScenes() {
        return List.copyOf(camScenes);
    }

    /** 已注册属性 id 列表（「阵营属性档案」属性 id 输入框补全数据源；未同步时为空）。 */
    public static synchronized List<String> attributeIds() {
        return List.copyOf(attributeIds);
    }

    /** 入服自动打开面板是否处于待定状态（未消费也未取消）。 */
    public static synchronized boolean isAutoOpenPending() {
        return autoOpenPending;
    }

    /** 取消入服自动打开面板（用户已打开其他界面/状态不再允许时）。 */
    public static synchronized void cancelAutoOpenPanel() {
        autoOpenPending = false;
    }

    /** 消耗入服自动打开面板标记（仅在实际打开面板时调用）。 */
    public static synchronized void consumeAutoOpenPanel() {
        autoOpenPending = false;
    }

    public static synchronized void clear() {
        playerTags.clear();
    }
}
