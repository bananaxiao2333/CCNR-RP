/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.experience;

import com.ccnrcom.rp.CCNRRPMod;
import com.ccnrcom.rp.config.CCNRRPConfig;
import com.ccnrcom.rp.experience.XpChangeList.XpChange;
import com.ccnrcom.rp.network.RpChannels;
import com.ccnrcom.rp.network.RpPackets;
import com.ccnrcom.rp.status.CharacterStatus;
import com.ccnrcom.rp.sync.DataReports;
import com.ccnrcom.rp.user.UserService;
import com.ccnrcom.rp.util.JsonUtil;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** 账号经验、手动记分与结算。击杀和死亡只上报数据服务。 */
public final class ExperienceService {
    private static final Logger LOGGER = LogManager.getLogger();

    /** 一次用户结算的汇总结果。 */
    public record SettleSummary(long gain, long newXp, int newLevel, List<XpChange> changes) {}

    private final MinecraftServer server;
    private final PendingNoticeStore pending;
    private long tickCounter = 0;

    public ExperienceService(MinecraftServer server) {
        this.server = server;
        var worldDir = server.getWorldPath(new net.minecraft.world.level.storage.LevelResource("ccnr_rp"));
        this.pending = new PendingNoticeStore(worldDir);
    }

    /** 上报玩家击杀事件。 */
    public void reportKill(String killerUuid, ServerPlayer killer, LivingEntity victim) {
        UserService users = CCNRRPMod.users;
        if (users == null || killerUuid == null || victim == null) {
            return;
        }
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("uuid", killerUuid);
        params.put("playerName", killer.getName().getString());
        params.put("professionId", str(users.professionId(killerUuid)));
        params.put("factionId", str(users.factionId(killerUuid)));
        params.put("victimType", victimType(victim));
        params.put("victimName", victim.getName().getString());
        String vu = victim instanceof ServerPlayer sp ? sp.getUUID().toString() : "";
        params.put("victimUuid", vu);
        params.put("victimProfessionId", vu.isEmpty() || !users.hasProfile(vu) ? "" : str(users.professionId(vu)));
        params.put("victimFactionId", vu.isEmpty() || !users.hasProfile(vu) ? "" : str(users.factionId(vu)));
        // 击杀者 ↔ 被击杀者的阵营关系（hostile/neutral/friendly；任一方无阵营/未知返回空串）
        String victimFaction = vu.isEmpty() || !users.hasProfile(vu) ? "" : str(users.factionId(vu));
        params.put(
                "victimRelation",
                relationName(
                        CCNRRPMod.factions == null ? null : CCNRRPMod.factions.graph(),
                        str(users.factionId(killerUuid)),
                        victimFaction));
        DataReports.event(
                com.ccnrcom.rp.sync.EventKinds.CHARACTER_KILL,
                params.get("playerName") + " 击杀了 " + params.get("victimName"),
                b -> b.setActorUuid(killerUuid).setTargetUuid(vu).setPayloadJson(JsonUtil.GSON.toJson(params)));
    }

    /** 两阵营间生效关系的小写名（hostile/neutral/friendly）；任一方为空/未知返回空串（纯静态，可脱机单测）。 */
    public static String relationName(com.ccnrcom.rp.faction.FactionGraph graph, String factionA, String factionB) {
        if (graph == null || factionA == null || factionA.isBlank() || factionB == null || factionB.isBlank()) {
            return "";
        }
        try {
            return graph.resolve(factionA, factionB).name().toLowerCase(java.util.Locale.ROOT);
        } catch (IllegalArgumentException e) {
            return ""; // 未知阵营：按无关系处理
        }
    }

    /** 上报角色死亡或掉线判死。 */
    public void reportDeath(String uuid, String reason) {
        UserService users = CCNRRPMod.users;
        if (users == null || uuid == null) {
            return;
        }
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("uuid", uuid);
        params.put("playerName", playerName(uuid));
        params.put("professionId", str(users.professionId(uuid)));
        params.put("factionId", str(users.factionId(uuid)));
        params.put("reason", reason == null ? "" : reason);
        DataReports.event(
                com.ccnrcom.rp.sync.EventKinds.CHARACTER_DEATH,
                params.get("playerName") + " 阵亡（" + params.get("reason") + "）",
                b -> b.setTargetUuid(uuid).setPayloadJson(JsonUtil.GSON.toJson(params)));
    }

    /**
     * 管理员手动记分（/rp xp add）：向用户待结算列表追加一条自定义标题/数值的变化（可为负）。
     * 同标题条目合并（数值相加、标题取后来者）；返回错误消息（空 = 成功）。
     */
    public String addManualScore(String playerUuid, String title, long value) {
        UserService users = CCNRRPMod.users;
        if (users == null || playerUuid == null || title == null || title.isBlank()) {
            return "ccnr_rp.xp.add.invalid";
        }
        if (!users.hasProfile(playerUuid)) {
            return "ccnr_rp.error.player_not_found";
        }
        String ruleId = "manual:" + title;
        List<XpChange> list = XpChangeList.add(users.pendingXp(playerUuid), ruleId, title, value);
        users.setPendingXp(playerUuid, list);
        users.save();
        pushXpList(playerUuid);
        return "";
    }

    /** 每秒累计在场时长，不改变账号经验或待结算明细。 */
    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || CCNRRPMod.users == null) {
            return;
        }
        if (++tickCounter < 20) {
            return;
        }
        tickCounter = 0;
        UserService users = CCNRRPMod.users;
        // 每秒：ALIVE 用户本回合存活秒数 +1（部署时清零；不逐秒落盘，结算/部署/事件变更时持久化）
        for (String uuid : users.uuids()) {
            if (users.status(uuid) == CharacterStatus.ALIVE) {
                users.setXpDuty(uuid, users.userXp(uuid), users.dutySeconds(uuid) + 1);
            }
        }
    }

    // ------------------------------------------------------------------ 结算

    /** 无来源标注时的结算原因。刻意**不**猜：猜错的原因写进库里比空着更难查。 */
    public static final String REASON_UNSPECIFIED = "unspecified";

    /**
     * 结算某用户并上报到数据服务。
     *
     * <p>这是**全部**经验变化的唯一汇聚点（/rp settle、死亡、掉线、退役、疏散都经过这里），
     * 所以数据上报也接在这一处，而不是在每个上游分支各接一次。
     *
     * @param reason 结算原因，落库到 {@code settlements.reason}；取值见 CCNR-Data docs/04 §2.1
     */
    public SettleSummary settleUser(String playerUuid, boolean notifyOwner, String reason) {
        if (CCNRRPMod.users == null) {
            return null;
        }
        UserService users = CCNRRPMod.users;
        List<XpChange> changes = List.copyOf(users.pendingXp(playerUuid));
        long gain = XpChangeList.sum(changes);
        LevelCurve curve = new LevelCurve(CCNRRPConfig.LEVEL_BASE.get(), CCNRRPConfig.LEVEL_POW.get());
        long before = users.userXp(playerUuid);
        long newXp = users.addXp(playerUuid, gain);
        int newLevel = curve.level(newXp);
        // 列表结算即清空（幂等：重复 settle 无增量）
        users.setPendingXp(playerUuid, List.of());
        users.save();

        ServerPlayer owner = online(playerUuid);
        if (owner != null) {
            // 经验值走本地账本（模组就是经验的权威端），**等级走数据服务确认过的值** —— 见 pushUserXp
            pushUserXp(playerUuid);
            if (!changes.isEmpty()) {
                RpChannels.sendTo(owner, new RpPackets.XpSettleAnimS2C(xpPayload(changes, newXp)));
            } else {
                pushXpList(playerUuid);
            }
        }
        if (curve.level(before) < newLevel) {
            // 升级动画按**本地**曲线判定：等级数值本身由本模组计算（权威端），数据服务只负责确认与持久化。
            // 等确认回来才播动画会让升级延迟一个网络往返，而升级是手感的一部分。
            com.ccnrcom.rp.animation.AnimationHooks.levelUp(owner, newLevel);
        }
        reportSettlement(playerUuid, reason, before, newXp, curve.level(before), newLevel, gain, changes);
        return new SettleSummary(gain, newXp, newLevel, changes);
    }

    // ------------------------------------------------------------------ 数据服务上报与等级显示

    /**
     * 上报一次结算；数据服务确认后回填 {@link com.ccnrcom.rp.sync.RemoteProfiles} 并重推等级。
     *
     * <p>幂等键 = {@code matchId/playerUuid/settledAtMillis}。**同一笔结算重试时必须复用同一个键**：
     * 这不是「唯一标识这次调用」，而是「唯一标识这次业务意图」（CCNR-Data docs/04 §2.4）。
     * 所以键在组装请求时算一次，重放走的是同一份字节（见 sync.DataOutbox）。
     */
    private void reportSettlement(
            String playerUuid,
            String reason,
            long xpBefore,
            long xpAfter,
            int levelBefore,
            int levelAfter,
            long gain,
            List<XpChange> changes) {
        // 只填**纯数据**草稿：protobuf 消息由 sync.DataLink 内部构造（serverId/matchId/requestId
        // 也在那里盖章）。本类必然会被加载，因此签名里一个通信类型都不能有 ——
        // 曾经的 RecordSettlementRequest.Builder 就让普通 jar 一走到结算就崩（见 sync.DataReports）。
        java.util.List<com.ccnrcom.rp.sync.SettlementDraft.Line> lines = new java.util.ArrayList<>(changes.size());
        for (XpChange c : changes) {
            lines.add(new com.ccnrcom.rp.sync.SettlementDraft.Line(c.ruleId(), c.title(), c.value()));
        }
        com.ccnrcom.rp.sync.SettlementDraft draft = new com.ccnrcom.rp.sync.SettlementDraft(
                playerUuid,
                playerName(playerUuid),
                reason == null ? REASON_UNSPECIFIED : reason,
                xpBefore,
                xpAfter,
                levelBefore,
                levelAfter,
                gain,
                lines);
        com.ccnrcom.rp.sync.DataReports.settlement(draft, () -> {
            // 主线程回调：确认后立刻刷新界面，让「等级刚变成多少」与「账上确认的值」是同一个
            pushUserXp(playerUuid);
        });
    }

    /**
     * 把**数据服务确认过的**等级推给该玩家；未确认就推 {@code levelKnown=false}（界面不显示等级）。
     *
     * <p>这是等级显示的唯一出口。任何地方想显示等级都必须走它，否则就又出现了第二个来源。
     */
    public void pushUserXp(String playerUuid) {
        ServerPlayer owner = online(playerUuid);
        if (owner == null || CCNRRPMod.users == null) {
            return;
        }
        long xp = CCNRRPMod.users.userXp(playerUuid);
        com.ccnrcom.rp.sync.RemoteProfiles.Snapshot snap = com.ccnrcom.rp.sync.DataReports.confirmedProfile(playerUuid);
        if (snap == null) {
            RpChannels.sendTo(owner, new RpPackets.UserXpS2C(xp, 0, false, 0f));
            return;
        }
        RpChannels.sendTo(owner, new RpPackets.UserXpS2C(xp, snap.level(), true, progressOf(snap)));
    }

    /**
     * 当前等级内的进度 0..1，用**确认过的** xp 与等级算（两者同源才自洽）。
     *
     * <p>刻意在服务端算：客户端拿不到等级曲线（{@code levelBase}/{@code levelPow} 已不再下发），
     * 于是它没有任何算等级的材料 —— 这正是「取不到就不显示」能成立的前提。
     */
    public static float progressOf(com.ccnrcom.rp.sync.RemoteProfiles.Snapshot snap) {
        LevelCurve curve = new LevelCurve(CCNRRPConfig.LEVEL_BASE.get(), CCNRRPConfig.LEVEL_POW.get());
        long cur = curve.xpForLevel(snap.level());
        long next = curve.xpForLevel(snap.level() + 1);
        if (next <= cur) {
            return 0f;
        }
        return (float) Math.max(0.0, Math.min(1.0, (double) (snap.xp() - cur) / (next - cur)));
    }

    /** 死亡/断联/退役落定：结算该用户；在线看 HUD 结算动画，离线挂起上线补发。 */
    public void settleUserDown(String playerUuid, ServerPlayer ownerOrNull, String resultKey, String reason) {
        SettleSummary s = settleUser(playerUuid, true, reason);
        if (s == null) {
            return;
        }
        // 结算完成后强制刷成观察者身份（防任何路径残留非观察状态）
        if (CCNRRPMod.users != null && CCNRRPMod.users.status(playerUuid) != CharacterStatus.OBSERVING) {
            CCNRRPMod.users.setStatus(playerUuid, CharacterStatus.OBSERVING);
            CCNRRPMod.users.save();
            // 切观察者即清背包 + 卸下阵营属性（非死亡路径 → 直接删除，不爆落地）；
            // retire 路径已在其内部处理过，这里是任何"绕过 retire 直接刷观察者"的兜底入口。
            com.ccnrcom.rp.status.StatusManager.purgeOnObserving(ownerOrNull, false);
        }
        // 在线：HUD 结算动画已下发（XpSettleAnimS2C）；离线：挂起，登录补发（flushPending）
        if (ownerOrNull == null) {
            pending.store(playerUuid, resultKey, new String[] {
                String.valueOf(s.gain()), String.valueOf(s.newXp()), String.valueOf(s.newLevel())
            });
        }
    }

    /** 上线补发离线期间的结算通知（发送即删除）。 */
    public void flushPending(ServerPlayer player) {
        for (Object[] n : pending.drain(player.getUUID().toString())) {
            RpChannels.sendTo(player, new RpPackets.ErrorS2C((String) n[0], (String[]) n[1]));
        }
    }

    /** 结算全部（all）或单个玩家；单条坏档异常隔离，不阻塞整批。 */
    public List<SettleSummary> settleAll(String playerUuidOrNull) {
        List<SettleSummary> results = new ArrayList<>();
        if (CCNRRPMod.users == null) {
            return results;
        }
        for (String uuid : CCNRRPMod.users.uuids()) {
            if (playerUuidOrNull == null || uuid.equals(playerUuidOrNull)) {
                try {
                    results.add(settleUser(uuid, false, "command"));
                } catch (Exception ex) {
                    LOGGER.error("[CCNR-RP] 结算失败（跳过该用户，不影响整批）: {}", uuid, ex);
                }
            }
        }
        return results;
    }

    // ------------------------------------------------------------------ 疏散结算（EVACUATE）

    /**
     * /rp evac 为当前在场的用户追加疏散分，结算全部待结算条目后转为观察者。
     * 已退场的用户不参与疏散。
     *
     * <p>单个用户异常隔离，不阻塞整批（与 {@link #settleAll} 同一纪律）。
     *
     * @param title 疏散分标题（非空；同时作为合并键与结算动画显示文案）
     * @param xp    疏散分
     * @return 实际疏散的人数
     */
    public int evacuateAlive(String title, long xp) {
        UserService users = CCNRRPMod.users;
        if (users == null || title == null || title.isBlank()) {
            return 0;
        }
        String safeTitle = title.trim();
        int count = 0;
        for (String uuid : List.copyOf(users.uuids())) {
            if (users.status(uuid) != CharacterStatus.ALIVE) {
                continue; // 仅在场 ALIVE（docs/06 §6 疏散结算范围）
            }
            try {
                users.setPendingXp(uuid, EvacSettlement.apply(users.pendingXp(uuid), safeTitle, xp));
                users.save();
                settleUser(uuid, true, "evac"); // 整份列表求和入账 + 清空列表（含疏散分与既有条目）
                users.setStatus(uuid, CharacterStatus.OBSERVING);
                users.save();
                ServerPlayer owner = online(uuid);
                if (owner != null) {
                    // 切观察者统一清理：清背包（非死亡路径 → 直接删除）+ 卸下阵营属性 + 刷新档案
                    // （与 retire 同一纪律，docs/16 §2.2、docs/05 §3）
                    com.ccnrcom.rp.status.StatusManager.purgeOnObserving(owner, false);
                    if (CCNRRPMod.characters != null) {
                        CCNRRPMod.characters.sendList(owner);
                    }
                }
                count++;
            } catch (Exception ex) {
                LOGGER.error("[CCNR-RP] 疏散结算失败（跳过该用户，不影响整批）: {}", uuid, ex);
            }
        }
        LOGGER.info("[CCNR-RP] 疏散结算完成：{} 人（+{}「{}」）", count, xp, safeTitle);
        Map<String, Object> evac = new LinkedHashMap<>();
        evac.put("title", safeTitle);
        evac.put("xp", xp);
        evac.put("count", count);
        DataReports.event(
                com.ccnrcom.rp.sync.EventKinds.EVACUATION,
                "疏散结算：" + count + " 人（+" + xp + "「" + safeTitle + "」）",
                b -> b.setPayloadJson(JsonUtil.GSON.toJson(evac)));
        return count;
    }

    // ------------------------------------------------------------------ 客户端推送

    /** 推送当前待结算列表 + 当前总经验（HUD 常驻显示）。 */
    private void pushXpList(String playerUuid) {
        ServerPlayer owner = online(playerUuid);
        if (owner == null || CCNRRPMod.users == null) {
            return;
        }
        RpChannels.sendTo(
                owner,
                new RpPackets.XpListS2C(
                        xpPayload(CCNRRPMod.users.pendingXp(playerUuid), CCNRRPMod.users.userXp(playerUuid))));
    }

    /** 列表 + 总经验 JSON：{total, items:[{title,value}]}。 */
    private String xpPayload(List<XpChange> changes, long total) {
        JsonObject o = new JsonObject();
        o.addProperty("total", total);
        JsonArray arr = new JsonArray();
        for (XpChange c : changes) {
            JsonObject item = new JsonObject();
            item.addProperty("title", c.title() == null ? "" : c.title());
            item.addProperty("value", c.value());
            arr.add(item);
        }
        o.add("items", arr);
        return o.toString();
    }

    // ------------------------------------------------------------------ 工具

    /** 在线玩家（按 uuid）；不存在返回 null。 */
    private ServerPlayer online(String playerUuid) {
        try {
            return server.getPlayerList().getPlayer(java.util.UUID.fromString(playerUuid));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private String playerName(String playerUuid) {
        ServerPlayer p = online(playerUuid);
        return p == null ? "" : p.getName().getString();
    }

    private static String str(String s) {
        return s == null ? "" : s;
    }

    /** 上报数据中的实体类型短名。 */
    private static String victimType(LivingEntity victim) {
        try {
            return victim.getType().builtInRegistryHolder().key().location().getPath();
        } catch (Exception e) {
            return victim.getType().toString();
        }
    }
}
