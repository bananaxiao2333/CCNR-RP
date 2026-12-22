/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.config;

import com.google.gson.JsonObject;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.common.ForgeConfigSpec.ConfigValue;

/** CCNR-RP 服务端调参配置（serverconfig/ccnr_rp-server.toml）。 */
public final class CCNRRPConfig {
    private static final org.apache.logging.log4j.Logger LOGGER = org.apache.logging.log4j.LogManager.getLogger();

    public static final ForgeConfigSpec SPEC;

    /** 角色死亡后冷却时长（分钟）。 */
    public static final ConfigValue<Integer> DEATH_COOLDOWN_MINUTES;
    /** 掉线判死兜底：角色 alive 但玩家离线超过该秒数补判死。 */
    public static final ConfigValue<Integer> OFFLINE_GRACE_SECONDS;
    /** 掉线判死兜底轮询间隔（秒）。 */
    public static final ConfigValue<Integer> OFFLINE_POLL_SECONDS;
    /** 出生复活延迟（tick，防传送闪断）。 */
    public static final ConfigValue<Integer> SPAWN_DELAY_TICKS;
    /** 等级曲线的经验阈值参数。 */
    public static final ConfigValue<Double> LEVEL_BASE;

    public static final ConfigValue<Double> LEVEL_POW;

    /** 玩家头顶悬浮标签总开关（服务端权威，客户端遵从）。 */
    public static final ConfigValue<Boolean> NAMETAG_ENABLED;
    /** 玩家头顶悬浮标签阵营徽章大小（世界单位，默认 9；0=不显示徽章）。 */
    public static final ConfigValue<Integer> NAMETAG_BADGE_SIZE;
    /** 玩家头顶悬浮标签离头顶的高度（格，默认 0.9；越大标签越高）。 */
    public static final ConfigValue<Double> NAMETAG_OFFSET;
    /** 击杀友好玩家时左下角提示（可配置开关；false=关闭提示）。 */
    public static final ConfigValue<Boolean> KILL_FRIENDLY_NOTICE;
    /** 击杀友好提示距聊天区上方的额外间距（像素；锚点=聊天区底部+聊天区高度+本数值）。 */
    public static final ConfigValue<Integer> KILL_NOTICE_OFFSET;

    // ---------- 数据服务（CCNR-Data）----------
    // 刻意**不进**管理面板的 values()/keys()：那张表是按「扁平 key」寻址的（上面已有两个
    // "enabled"），再塞一组进去必然撞名；而且连接参数改完要重连，本就不该在局内随手改。

    /** 管理面板保留的当局事件条数（仅内存环形缓冲，不落盘）。 */
    public static final ConfigValue<Integer> DATA_RECENT_EVENTS;

    public static final ConfigValue<Boolean> WEAPON_DISTRIBUTION;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.push("character");
        WEAPON_DISTRIBUTION = b.comment("显示武器编辑及枪械配置，允许部署时发放武器、配件和弹药").define("weaponDistribution", false);
        DEATH_COOLDOWN_MINUTES = b.comment("角色死亡后的冷却时长（分钟）").define("deathCooldownMinutes", 30);
        b.pop();
        b.push("status");
        OFFLINE_GRACE_SECONDS = b.comment("角色 alive 但玩家离线超过该秒数（轮询兜底）补判死").define("offlineGraceSeconds", 10);
        OFFLINE_POLL_SECONDS = b.comment("掉线判死兜底轮询间隔（秒）").define("offlinePollSeconds", 5);
        b.pop();
        b.push("spawn");
        SPAWN_DELAY_TICKS = b.comment("部署延迟（tick）").define("deployDelayTicks", 5);
        b.pop();
        b.push("level");
        LEVEL_BASE = b.comment("等级曲线基数：xpForLevel(n) = base * n^pow").define("base", 100.0);
        LEVEL_POW = b.comment("等级曲线指数").define("pow", 2.0);
        b.pop();
        b.push("nametag");
        NAMETAG_ENABLED = b.comment("玩家头顶悬浮标签总开关（false=完全关闭）").define("enabled", true);
        NAMETAG_BADGE_SIZE = b.comment("头顶标签阵营徽章大小（世界单位，0=不显示徽章，只显示文字）").define("badgeSize", 9);
        NAMETAG_OFFSET = b.comment("头顶标签离头顶的高度（格，越大标签越高）").define("offset", 0.9);
        b.pop();
        b.push("kill");
        KILL_FRIENDLY_NOTICE = b.comment("击杀友好玩家时左下角提示（false=关闭）").define("friendlyNotice", true);
        KILL_NOTICE_OFFSET = b.comment("击杀友好提示距聊天区上方的额外间距（像素）").define("noticeOffset", 4);
        b.pop();
        b.push("data");
        DATA_RECENT_EVENTS = b.comment("管理面板保留的当局事件条数（内存环形缓冲，不落盘）").define("recentEvents", 200);
        b.pop();
        SPEC = b.build();
    }

    private CCNRRPConfig() {}

    // ---------- 管理面板程序化设定（serverconfig 只读/写） ----------

    /** serverconfig 可编辑项键（管理面板「设定」标签展示顺序）。 */
    public static java.util.List<String> keys() {
        return java.util.List.of(
                "deathCooldownMinutes",
                "offlineGraceSeconds",
                "offlinePollSeconds",
                "deployDelayTicks",
                "base",
                "pow",
                "enabled",
                "badgeSize",
                "offset",
                "friendlyNotice",
                "noticeOffset");
    }

    /** 普通玩家登录时只同步界面所需的公开开关。 */
    public static JsonObject clientValues() {
        JsonObject o = new JsonObject();
        o.addProperty("weaponDistribution", WEAPON_DISTRIBUTION.get());
        return o;
    }

    /** 管理面板额外接收可编辑的设置。 */
    public static JsonObject values() {
        JsonObject o = clientValues();
        o.addProperty("deathCooldownMinutes", DEATH_COOLDOWN_MINUTES.get());
        o.addProperty("offlineGraceSeconds", OFFLINE_GRACE_SECONDS.get());
        o.addProperty("offlinePollSeconds", OFFLINE_POLL_SECONDS.get());
        o.addProperty("deployDelayTicks", SPAWN_DELAY_TICKS.get());
        o.addProperty("base", LEVEL_BASE.get());
        o.addProperty("pow", LEVEL_POW.get());
        o.addProperty("enabled", NAMETAG_ENABLED.get());
        o.addProperty("badgeSize", NAMETAG_BADGE_SIZE.get());
        o.addProperty("offset", NAMETAG_OFFSET.get());
        o.addProperty("friendlyNotice", KILL_FRIENDLY_NOTICE.get());
        o.addProperty("noticeOffset", KILL_NOTICE_OFFSET.get());
        return o;
    }

    /** 设置单个 serverconfig 项并落盘；DB 启用时写库（server_settings），否则写 Forge toml。返回错误（空=成功）。 */
    public static java.util.List<String> set(String key, String value) {
        java.util.List<String> errs = applyValue(key, value);
        if (!errs.isEmpty()) {
            return errs;
        }
        if (com.ccnrcom.rp.data.ServerSettingsStore.enabled()) {
            com.ccnrcom.rp.data.ServerSettingsStore.save(key, value.trim(), typeOf(key));
        } else {
            SPEC.save();
        }
        return java.util.List.of();
    }

    /** 应用单个键值到对应 ConfigValue（不改持久化）。返回错误（空=成功）。 */
    private static java.util.List<String> applyValue(String key, String value) {
        try {
            switch (key) {
                case "deathCooldownMinutes" -> DEATH_COOLDOWN_MINUTES.set(Integer.parseInt(value.trim()));
                case "offlineGraceSeconds" -> OFFLINE_GRACE_SECONDS.set(Integer.parseInt(value.trim()));
                case "offlinePollSeconds" -> OFFLINE_POLL_SECONDS.set(Integer.parseInt(value.trim()));
                case "deployDelayTicks" -> SPAWN_DELAY_TICKS.set(Integer.parseInt(value.trim()));
                case "base" -> LEVEL_BASE.set(Double.parseDouble(value.trim()));
                case "pow" -> LEVEL_POW.set(Double.parseDouble(value.trim()));
                case "enabled" -> NAMETAG_ENABLED.set(Boolean.parseBoolean(value.trim()));
                case "badgeSize" -> NAMETAG_BADGE_SIZE.set(Integer.parseInt(value.trim()));
                case "offset" -> NAMETAG_OFFSET.set(Double.parseDouble(value.trim()));
                case "friendlyNotice" -> KILL_FRIENDLY_NOTICE.set(Boolean.parseBoolean(value.trim()));
                case "noticeOffset" -> KILL_NOTICE_OFFSET.set(Integer.parseInt(value.trim()));
                default -> {
                    return java.util.List.of("未知配置项: " + key);
                }
            }
            return java.util.List.of();
        } catch (NumberFormatException e) {
            return java.util.List.of("配置值需为数字: " + value);
        }
    }

    private static String typeOf(String key) {
        return switch (key) {
            case "enabled", "friendlyNotice" -> "bool";
            default -> "number";
        };
    }

    /** 数据库启用时，从 server_settings（当前配置档）覆盖各 ConfigValue 运行时值。于各 manager 构造前调用。 */
    public static void applyDbOverrides() {
        if (!com.ccnrcom.rp.data.ServerSettingsStore.enabled()) {
            return;
        }
        for (var e : com.ccnrcom.rp.data.ServerSettingsStore.loadAll().entrySet()) {
            applyValue(e.getKey(), e.getValue());
        }
        LOGGER.info(
                "[CCNR-RP] 已应用数据库调参覆盖（{} 项）",
                com.ccnrcom.rp.data.ServerSettingsStore.loadAll().size());
    }
}
