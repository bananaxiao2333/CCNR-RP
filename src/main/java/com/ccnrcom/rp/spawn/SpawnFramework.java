/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.spawn;

import com.ccnrcom.rp.CCNRRPMod;
import com.ccnrcom.rp.faction.FactionProfessions;
import com.ccnrcom.rp.network.RpChannels;
import com.ccnrcom.rp.network.RpPackets;
import com.ccnrcom.rp.status.CharacterStatus;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class SpawnFramework {
    private static final Logger LOGGER = LogManager.getLogger();

    private final MinecraftServer server;

    /**
     * 落位超时：客户端未在期限内通知（掉线/动画中断/场景时长超预期）时兜底传送，防卡暂存点。
     * 120s 覆盖「HUD 电影 + CMDCam 场景」完整动画时长；正常路径客户端播完即落位，超时仅兜底。
     */
    private static final long LANDING_TIMEOUT_MS = 120_000L;

    /** 待落位部署（入场动画播放期间暂存：落位出生点来源 wave+factionId+professionId，动画完再传）。 */
    private record PendingLanding(String factionId, String professionId, long deadline) {}

    private final Map<UUID, PendingLanding> pendingLandings = new HashMap<>();

    /** 首次入服自动部署（入队时刻 → 等素材同步完成且入服稳定后执行 deploy）。 */
    private final Map<UUID, Long> pendingFirstJoin = new HashMap<>();

    /** 首次入服自动部署的最小等待（ms）：给客户端登录/素材同步留时间，避免入服瞬间抢占。 */
    private static final long FIRST_JOIN_MIN_WAIT_MS = 2_000L;

    public SpawnFramework(MinecraftServer server) {
        this.server = server;
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        checkPendingLandings(); // 部署落位超时兜底（每 tick，开销可忽略）
        checkFirstJoinDeploys(); // 首次入服自动部署（等素材同步后执行，每 tick 开销可忽略）
    }

    private void applyDeployCore(
            ServerPlayer p,
            String name,
            String professionId,
            String factionId,
            String background,
            boolean cinematic,
            boolean musicOn,
            java.util.Map<Integer, net.minecraft.world.item.ItemStack> selectedItems) {
        // 部署前清空背包（含护甲/副手）并重设角色状态（生命/饱食/效果/火/坠落/空气）：
        // 防止死亡/观察期间遗留物品与状态带进新岗位
        clearInventory(p);
        // 阵营属性（docs/16）必须在 resetPlayerState **之前**套用：resetPlayerState 用 getMaxHealth() 回满，
        // 顺序反了就会按旧上限回满（改了血量出门却不是满状态）。首次套用/换阵营都会先清理旧修饰（幂等）。
        com.ccnrcom.rp.attribute.AttributeService.applyTo(p, factionId, professionId);
        resetPlayerState(p);
        com.ccnrcom.rp.profession.ArmoryManager.apply(p, selectedItems);
        String cmdcamScene = resolveCmdcamScene(factionId, professionId);
        boolean sceneReady = !cmdcamScene.isBlank() && com.ccnrcom.rp.cmdcam.CamSceneBridge.available();
        // 时序（2.14.0 起「先播后落位」；2.14.5 起电影 HUD/音乐与 CMDCam 解耦；本版起无 CMDCam 改「先落位 + 动画同播」）：
        // - 电影 HUD + 出场音乐始终播放（未 SKIP_CINEMATIC/NO_MUSIC）；CMDCam 场景为可选叠加层：
        //   场景已配置且 CMDCam 已装 → 强制旁观者 + 电影 HUD 与场景同一时刻播放 → 全部播完
        //   （客户端检测 HUD 结束 + 场景结束）发 DeployLandC2S → 移动玩家到部署点 → 下发部署模式（默认生存）；
        // - 未配置场景 / 未装 CMDCam → 开局直接传送部署点 + 下发部署模式，电影 HUD/音乐与落位同一时刻开始
        //   （不再等动画播完；客户端播完后的 DeployLandC2S 因无待落位记录而为空操作）；
        // - SKIP_CINEMATIC → 开局直接落位下发部署模式（不播动画、不等待）。
        boolean deferred = cinematic && sceneReady; // 仅 CMDCam 场景可用时延迟落位（旁观者播场景）
        if (deferred) {
            p.setGameMode(GameType.SPECTATOR); // 动画全程强制旁观者（不可见/不可交互/不可被打）
            pendingLandings.put(
                    p.getUUID(),
                    new PendingLanding(factionId, professionId, System.currentTimeMillis() + LANDING_TIMEOUT_MS));
            LOGGER.info(
                    "[CCNR-RP] 部署入场动画（旁观者 + 电影 HUD + CMDCam 场景）: {} → 场景 {}",
                    p.getName().getString(),
                    cmdcamScene);
        } else {
            teleport(p, factionId, professionId); // 开局直接落位：移动玩家到部署点 + 下发部署模式（teleport 内含）
            LOGGER.info(
                    "[CCNR-RP] 部署直接落位（{}）: {}",
                    cinematic ? "无 CMDCam 场景" : "SKIP_CINEMATIC/跳过动画",
                    p.getName().getString());
        }
        // 入场电影（统一组装：名字/职业/阵营/关系推导/背景）
        try {
            com.google.gson.JsonObject en = new com.google.gson.JsonObject();
            en.addProperty("name", name);
            en.addProperty("professionName", professionId);
            String music = "";
            String profProfile = "";
            com.google.gson.JsonArray relations = new com.google.gson.JsonArray();
            if (CCNRRPMod.factions != null) {
                var profDef = CCNRRPMod.factions.findProfession(professionId).orElse(null);
                if (profDef != null) {
                    en.addProperty("professionName", FactionProfessions.idsSafeName(profDef));
                    music = FactionProfessions.music(profDef);
                    profProfile = FactionProfessions.profile(profDef);
                }
                var graph = CCNRRPMod.factions.graph();
                var f = graph.factions().get(factionId);
                if (f != null) {
                    en.addProperty("factionName", f.name());
                    en.addProperty("icon", f.icon());
                    en.addProperty("tier", f.tier());
                    en.addProperty("factionMusic", f.music());
                    en.addProperty("factionId", factionId);
                    // 阵营关系行：按「阵营组 + 关系」合并可合并项（纯逻辑见 CinematicRelations）
                    for (com.google.gson.JsonObject o :
                            com.ccnrcom.rp.faction.CinematicRelations.collapse(graph, factionId)) {
                        relations.add(o);
                    }
                }
            }
            if (!en.has("factionName")) {
                en.addProperty("factionName", factionId);
                en.addProperty("icon", "hex");
                en.addProperty("tier", 2);
            }
            if (!en.has("factionMusic")) {
                en.addProperty("factionMusic", "");
            }
            // 场景不可播放（未配置/未装 CMDCam）时载荷置空：客户端不等待场景，HUD 播完即结束
            en.addProperty("cmdcamScene", sceneReady ? cmdcamScene : "");
            en.addProperty("music", musicOn ? music : "");
            en.add("relations", relations);
            // 「项目简历」行：职业 profile（项目简历）优先，未配置则回退角色背景（当前部署路径背景恒为空）
            en.addProperty("background", !profProfile.isBlank() ? profProfile : (background == null ? "" : background));
            // 入场无线电（播放优先级：职业 > 阵营；职业 radioDisabled 时该职业不播任何无线电）：
            // 播完入场动画后客户端 action bar 打字机逐句展示；注入阵营色（说话人按阵营颜色渲染）
            com.google.gson.JsonObject radio = resolveRadio(factionId, professionId);
            if (com.ccnrcom.rp.faction.FactionProfessions.hasRadioLines(radio)) {
                com.google.gson.JsonObject r = radio.deepCopy();
                var fac = CCNRRPMod.factions == null
                        ? null
                        : CCNRRPMod.factions.graph().factions().get(factionId);
                if (fac != null) {
                    r.addProperty("color", fac.color() == null ? "#FFFFFF" : fac.color());
                }
                en.add("radio", r);
            }
            if (cinematic) {
                // 电影 HUD 与（可选）CMDCam 场景同一时刻开始播放（场景在目标维度查取）；
                // 无 CMDCam 时玩家已先落位并拿到部署模式，动画仅作视觉叠加
                RpChannels.sendTo(p, new RpPackets.CinematicS2C(en.toString()));
                if (sceneReady) {
                    com.ccnrcom.rp.cmdcam.CamSceneBridge.playScene(
                            resolveDeployLevel(factionId, professionId), cmdcamScene, p);
                }
            }
        } catch (Exception ex) {
            LOGGER.warn("[CCNR-RP] 入场电影数据异常，跳过动画", ex);
            if (deferred) {
                // 兜底：电影数据异常 → 直接落位（防卡在暂存点）
                pendingLandings.remove(p.getUUID());
                teleport(p, factionId, professionId);
            }
        }
    }

    /**
     * 入场无线电（播放优先级：职业 > 阵营；职业 radioDisabled=true 时不播任何无线电，含阵营默认）。
     * 返回 {speaker, lines:[{text, wait}]}；未配置/禁用返回 null。
     */
    private static com.google.gson.JsonObject resolveRadio(String factionId, String professionId) {
        if (CCNRRPMod.factions == null) {
            return null;
        }
        var profDef = CCNRRPMod.factions.findProfession(professionId).orElse(null);
        if (profDef != null) {
            if (FactionProfessions.radioDisabled(profDef)) {
                return null; // 职业禁用无线电：不播（含阵营默认）
            }
            com.google.gson.JsonObject profRadio = FactionProfessions.radio(profDef);
            if (FactionProfessions.hasRadioLines(profRadio)) {
                return profRadio; // 职业无线电优先
            }
        }
        return CCNRRPMod.factions.factionRadio(factionId);
    }

    private static String resolveCmdcamScene(String factionId, String professionId) {
        String profScene = "";
        String facScene = "";
        if (CCNRRPMod.factions != null) {
            var profDef = CCNRRPMod.factions.findProfession(professionId).orElse(null);
            if (profDef != null) {
                profScene = FactionProfessions.cmdcamScene(profDef);
            }
            var f = CCNRRPMod.factions.graph().factions().get(factionId);
            if (f != null) {
                facScene = f.cmdcamScene() == null ? "" : f.cmdcamScene();
            }
        }
        String scene = facScene;
        if (!profScene.isBlank()) {
            scene = profScene;
        }
        return scene;
    }

    /**
     * 客户端全部动画播完（DeployLandC2S，HUD 电影 + CMDCam 场景均已结束）：
     * 移动玩家到部署点 → 下发部署模式（teleport 内部先传送后设模式，默认生存）。
     * CMDCam 场景已在部署时与电影同步播放，此处不再触发。
     */
    public void onDeployLand(ServerPlayer player) {
        PendingLanding landing = pendingLandings.remove(player.getUUID());
        if (landing == null) {
            return; // 非待落位（重复/过期通知）忽略
        }
        teleport(player, landing.factionId(), landing.professionId());
        LOGGER.info("[CCNR-RP] 部署落位完成: {}", player.getName().getString());
    }

    /** 落位超时兜底（每 tick 调用）：动画期间掉线/中断不卡状态，超时直接落位。 */
    private void checkPendingLandings() {
        if (pendingLandings.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        var it = pendingLandings.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            if (e.getValue().deadline() > now) {
                continue;
            }
            UUID uuid = e.getKey();
            PendingLanding landing = e.getValue();
            it.remove();
            ServerPlayer p = server.getPlayerList().getPlayer(uuid);
            if (p != null) {
                teleport(p, landing.factionId(), landing.professionId());
                LOGGER.warn("[CCNR-RP] 部署落位超时兜底（动画未完成通知）: {}", p.getName().getString());
            }
        }
    }

    /** 掉线清理：入场动画期间掉线移除待落位（离线判死流程接管，防残留）。 */
    @SubscribeEvent
    public void onPlayerLoggedOut(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            pendingLandings.remove(player.getUUID());
            pendingFirstJoin.remove(player.getUUID());
        }
    }

    /**
     * 清空玩家背包/护甲/副手（部署前防遗留物品）。转调 {@link com.ccnrcom.rp.status.DeathDrops#clearAll}——
     * "直接删除背包"这件事只有一份实现（部署前清理与"非死亡退场清理"共用同一语义，docs/01 §9.4 对称清理）。
     */
    private static void clearInventory(ServerPlayer p) {
        com.ccnrcom.rp.status.DeathDrops.clearAll(p);
    }

    /**
     * 重设角色状态（部署前，配合 clearInventory）：生命回满、饱食度/饱和度/消耗回满、
     * 清空全部药水效果、灭火、清坠落距离、补满空气、清除吸收值——新岗位不带旧状态上场。
     */
    private static void resetPlayerState(ServerPlayer p) {
        p.setHealth(p.getMaxHealth());
        p.getFoodData().setFoodLevel(20);
        p.getFoodData().setSaturation(5.0f);
        p.getFoodData().setExhaustion(0.0f);
        p.removeAllEffects();
        p.clearFire();
        p.setAbsorptionAmount(0.0f);
        p.fallDistance = 0.0f;
        p.setAirSupply(p.getMaxAirSupply());
    }

    /** 部署目标维度：职业部署点维度优先，否则阵营出生点维度，再否则 wave.dim，最后主世界（与 teleport 落位一致）。 */
    private ServerLevel resolveDeployLevel(String factionId, String professionId) {
        if (CCNRRPMod.factions != null && professionId != null && !professionId.isBlank()) {
            com.ccnrcom.rp.faction.FactionManager.FactionSpawn ps = CCNRRPMod.factions.professionSpawn(professionId);
            if (ps != null && !ps.points().isEmpty()) {
                ServerLevel level = spawnLevel(ps.points().get(0).dim());
                if (level != null) {
                    return level;
                }
            }
        }
        if (CCNRRPMod.factions != null && factionId != null && !factionId.isBlank()) {
            com.ccnrcom.rp.faction.FactionManager.FactionSpawn spawn = CCNRRPMod.factions.factionSpawn(factionId);
            if (spawn != null && !spawn.points().isEmpty()) {
                ServerLevel level = spawnLevel(spawn.points().get(0).dim());
                if (level != null) {
                    return level;
                }
            }
        }
        return server.overworld();
    }

    /**
     * 职业/阵营部署点均为管理面板可配置的「多个点 + 分布规则」。
     *
     * <p>落位同时下发**部署游戏模式**（{@link #deployedGameMode()}）：这是全部部署入口唯一的模式下发点。
     */
    private void teleport(ServerPlayer p, String factionId, String professionId) {
        // 职业部署点优先（管理面板可为每个职业配置专属部署点）
        if (CCNRRPMod.factions != null && professionId != null && !professionId.isBlank()) {
            com.ccnrcom.rp.faction.FactionManager.FactionSpawn ps = CCNRRPMod.factions.professionSpawn(professionId);
            if (ps != null && !ps.points().isEmpty()) {
                List<com.ccnrcom.rp.faction.FactionManager.SpawnPoint> pts = ps.points();
                com.ccnrcom.rp.faction.FactionManager.SpawnPoint sp;
                if (com.ccnrcom.rp.faction.FactionManager.SPAWN_RULE_SINGLE.equals(ps.rule())) {
                    sp = pts.get(Math.floorMod(factionId.hashCode(), pts.size()));
                } else {
                    // 分摊：每个部署的人随机分配一个点，分散开
                    sp = pts.get(new Random().nextInt(pts.size()));
                }
                ServerLevel level = spawnLevel(sp.dim());
                if (level != null) {
                    p.teleportTo(level, sp.x() + 0.5, sp.y(), sp.z() + 0.5, 0, 0);
                    p.setGameMode(deployedGameMode());
                    return;
                }
            }
        }
        // 阵营出生点次之（管理员可在管理面板配置多个出生点与分布规则）
        if (CCNRRPMod.factions != null && factionId != null && !factionId.isBlank()) {
            com.ccnrcom.rp.faction.FactionManager.FactionSpawn spawn = CCNRRPMod.factions.factionSpawn(factionId);
            if (spawn != null && !spawn.points().isEmpty()) {
                List<com.ccnrcom.rp.faction.FactionManager.SpawnPoint> pts = spawn.points();
                com.ccnrcom.rp.faction.FactionManager.SpawnPoint sp;
                if (com.ccnrcom.rp.faction.FactionManager.SPAWN_RULE_SINGLE.equals(spawn.rule())) {
                    sp = pts.get(Math.floorMod(factionId.hashCode(), pts.size()));
                } else {
                    // 分摊：每个部署的人随机分配一个点，分散开
                    sp = pts.get(new Random().nextInt(pts.size()));
                }
                ServerLevel level = spawnLevel(sp.dim());
                if (level != null) {
                    p.teleportTo(level, sp.x() + 0.5, sp.y(), sp.z() + 0.5, 0, 0);
                    p.setGameMode(deployedGameMode());
                    return;
                }
            }
        }
        ServerLevel level = resolveDeployLevel(factionId, professionId);
        var pos = level.getSharedSpawnPos();
        p.teleportTo(level, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        p.setGameMode(deployedGameMode());
    }

    /**
     * 落位时要下发的游戏模式：默认**生存**；管理面板「设置」页的全局开关
     * {@code deployAdventureMode}（settings.json）打开时改发**冒险**——防在场玩家破坏/放置方块。
     *
     * <p><b>为什么收成一个方法</b>：落位点有三条分支（职业部署点 / 阵营部署点 / 世界复活点），
     * 历史上每一条都各写一次 {@code setGameMode(SURVIVAL)}；开关只改其中一条就成了"部分生效"的假开关。
     * 现在三条分支共用这一处判据（docs/01 §9.3「同一件事只留一个判据」），取值语义在纯类
     * {@link DeployedGameMode} 里，本方法只做"模式名 → GameType"的映射。
     */
    private static GameType deployedGameMode() {
        return gameType(deployedGameModeName());
    }

    /** 开关 → 本次应下发的模式名（纯判据见 {@link DeployedGameMode#target(boolean)}）。 */
    private static String deployedGameModeName() {
        return DeployedGameMode.target(
                CCNRRPMod.managerSettings != null && CCNRRPMod.managerSettings.deployAdventureMode());
    }

    /** 模式名 → GameType（只认本 mod 会下发的两种：生存 / 冒险）。 */
    private static GameType gameType(String name) {
        return DeployedGameMode.ADVENTURE.equals(name) ? GameType.ADVENTURE : GameType.SURVIVAL;
    }

    /**
     * 状态重放（单个玩家）：按当前开关值把该玩家迁移到部署模式。返回 true = 真的改了模式。
     *
     * <p>用于两处，判据同一份：
     * <ol>
     *   <li>管理员在面板上切换 {@code deployAdventureMode} 时（{@link #reapplyDeployedGameModeAll()}）；</li>
     *   <li>玩家登录时（CCNRRPMod 的 PlayerLoggedInEvent）——原版把游戏模式随 playerdata 持久化，
     *       跨重启/手改 settings.json/切换配置档后可能残留上一个取值。</li>
     * </ol>
     *
     * 管理员的创造模式不被本开关碰（判据在 {@link DeployedGameMode#shouldSwitch}）。
     * 死亡界面中的玩家跳过（与 2 秒旁观轮询同一条纪律：不打断死亡结算）。
     */
    public boolean reapplyDeployedGameMode(ServerPlayer player) {
        if (player == null || CCNRRPMod.users == null || player.isDeadOrDying()) {
            return false;
        }
        String uuid = player.getUUID().toString();
        boolean deployed = CCNRRPMod.users.isAlive(uuid);
        if (!deployed) {
            return false;
        }
        String target = deployedGameModeName();
        if (!DeployedGameMode.shouldSwitch(
                player.gameMode.getGameModeForPlayer().name(), target)) {
            return false;
        }
        player.setGameMode(gameType(target));
        return true;
    }

    /**
     * 状态重放（全服）：管理员切换 {@code deployAdventureMode} 后立即调用（docs/01 §9.5
     * 「运行时切换必须完成旧模式清理、新模式初始化和必要的状态重放」）。返回实际改动的玩家人数。
     */
    public int reapplyDeployedGameModeAll() {
        int changed = 0;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (reapplyDeployedGameMode(p)) {
                changed++;
            }
        }
        return changed;
    }

    /** 按维度 id 解析 ServerLevel；未知维度回退主世界。 */
    private ServerLevel spawnLevel(String dim) {
        ResourceLocation dimLoc = ResourceLocation.tryParse(dim);
        ServerLevel level = dimLoc == null
                ? null
                : server.getLevel(net.minecraft.resources.ResourceKey.create(
                        net.minecraft.core.registries.Registries.DIMENSION, dimLoc));
        return level == null ? server.overworld() : level;
    }

    /** 自刷新部署（GUI/命令）：以「职位」为维度，状态 OBSERVING → ALIVE。等级门控已在 CharacterService 校验。 */
    public boolean deployPosition(ServerPlayer player, String professionId) {
        return deployPosition(player, professionId, com.ccnrcom.rp.profession.GunCatalog.Selection.empty());
    }

    public boolean deployPosition(
            ServerPlayer player, String professionId, com.ccnrcom.rp.profession.GunCatalog.Selection armoryChoices) {
        if (player == null || professionId == null || CCNRRPMod.users == null || CCNRRPMod.factions == null) {
            return false;
        }
        String uuid = player.getUUID().toString();
        if (!CCNRRPMod.users.isObserving(uuid) || CCNRRPMod.users.onCooldown(uuid)) {
            return false;
        }
        var def = CCNRRPMod.factions.findProfession(professionId).orElse(null);
        if (def == null) {
            return false;
        }
        return deploy(player, professionId, DeployFlag.of(), armoryChoices);
    }

    public boolean deploy(ServerPlayer player, String professionId, Set<DeployFlag> flags) {
        return deploy(player, professionId, flags, com.ccnrcom.rp.profession.GunCatalog.Selection.empty());
    }

    /** 部署并按服务端职业定义覆盖所选军械槽位。choices 只允许条目 id。 */
    public boolean deploy(
            ServerPlayer player,
            String professionId,
            Set<DeployFlag> flags,
            com.ccnrcom.rp.profession.GunCatalog.Selection armoryChoices) {
        if (player == null || professionId == null || CCNRRPMod.users == null || CCNRRPMod.factions == null) {
            return false;
        }
        String uuid = player.getUUID().toString();
        boolean force = flags != null && flags.contains(DeployFlag.FORCE_DEPLOY);
        boolean quiet = flags != null && flags.contains(DeployFlag.QUIET);
        // 素材同步完成前禁用部署/复活（客户端异步下载中）
        if (!com.ccnrcom.rp.assets.AssetLibrary.isSynced(player)) {
            RpChannels.sendTo(player, new RpPackets.ErrorS2C("ccnr_rp.gui.asset.syncing"));
            return false;
        }
        if (!force && (CCNRRPMod.users.isAlive(uuid))) {
            return false;
        }
        var def = CCNRRPMod.factions.findProfession(professionId).orElse(null);
        if (def == null || !com.ccnrcom.rp.web.AccessPolicy.allowed(player, professionId)) return false;
        String factionId = def == null ? "" : FactionProfessions.factionId(def);
        String displayName = def == null ? professionId : FactionProfessions.idsSafeName(def);
        boolean cinematic = flags == null || !flags.contains(DeployFlag.SKIP_CINEMATIC);
        boolean musicOn = flags == null || !flags.contains(DeployFlag.NO_MUSIC);
        var prepared = com.ccnrcom.rp.profession.ArmoryManager.prepare(def, armoryChoices);
        if (prepared.isEmpty()) return false;
        applyDeployCore(
                player, player.getName().getString(), professionId, factionId, "", cinematic, musicOn, prepared.get());
        var profile = com.ccnrcom.rp.profession.OutfitStore.get(player.getUUID());
        if (profile.has("gear")
                && !com.ccnrcom.rp.profession.WearService.applyDeployment(player, profile.getAsJsonObject("gear")))
            RpChannels.sendTo(player, new RpPackets.ErrorS2C("ccnr_rp.gear.conflict"));
        // 正式用户：状态 ALIVE + 冷却清零 + 经验回合重置（部署 = 新一局开始：
        // 待结算经验变化列表清空、存活秒数归零；已累计用户 XP 保留）
        CCNRRPMod.users.setRole(uuid, professionId, factionId);
        CCNRRPMod.users.setStatus(uuid, CharacterStatus.ALIVE);
        CCNRRPMod.users.setCooldown(uuid, 0);
        CCNRRPMod.users.setXpDuty(uuid, CCNRRPMod.users.userXp(uuid), 0);
        CCNRRPMod.users.setPendingXp(uuid, java.util.List.of());
        CCNRRPMod.users.save();
        com.ccnrcom.rp.sync.DataReports.event(
                com.ccnrcom.rp.sync.EventKinds.CHARACTER_DEPLOYED,
                player.getName().getString() + " 部署为 " + displayName,
                b -> {
                    // JsonObject 构造而不是拼接：factionId 来自配置，拼接会在带引号时写出非法 JSON
                    com.google.gson.JsonObject pay = new com.google.gson.JsonObject();
                    pay.addProperty("factionId", factionId == null ? "" : factionId);
                    b.setActorUuid(uuid)
                            .setTargetUuid(uuid)
                            .setDefinitionId(professionId)
                            .setPayloadJson(pay.toString());
                });
        if (CCNRRPMod.characters != null) {
            CCNRRPMod.characters.sendList(player);
        }
        if (!quiet) {
            RpChannels.sendTo(player, new RpPackets.ErrorS2C("ccnr_rp.spawn.deployed", displayName));
        }
        if (!quiet) {
            RpChannels.sendTo(player, new RpPackets.DeployNoticeS2C(displayName, factionId));
        }
        // 部署后刷新全服头顶标签（职位/阵营/等级可能变化）
        if (CCNRRPMod.characters != null) {
            CCNRRPMod.characters.broadcastPlayerTags();
        }
        return true;
    }

    // ---------- 首次入服自动部署 ----------

    /**
     * 首次入服自动部署入队（登录时调用；必须在用户档案被惰性创建前判定「首次」）：
     * 玩家无用户档案（首次进入设施）且设置了自动部署职业 → 入队，等素材同步完成且入服稳定后走统一 deploy()。
     */
    public void maybeQueueFirstJoin(ServerPlayer player) {
        if (player == null
                || CCNRRPMod.users == null
                || CCNRRPMod.factions == null
                || CCNRRPMod.managerSettings == null) {
            return;
        }
        if (!CCNRRPMod.managerSettings.firstJoinAutoDeploy()) {
            return;
        }
        String uuid = player.getUUID().toString();
        if (CCNRRPMod.users.hasProfile(uuid)) {
            return; // 非首次入服（已有档案）
        }
        String profId = CCNRRPMod.managerSettings.firstJoinProfession();
        if (profId == null || profId.isBlank()) {
            return; // 未配置自动部署职业（空串 = 关闭）
        }
        if (CCNRRPMod.factions.findProfession(profId).isEmpty()) {
            LOGGER.warn("[CCNR-RP] 首次入服自动部署职业不存在（跳过）: {}", profId);
            return;
        }
        pendingFirstJoin.put(player.getUUID(), System.currentTimeMillis());
        LOGGER.info("[CCNR-RP] 首次入服玩家已入队自动部署: {} → {}", player.getName().getString(), profId);
    }

    /** 每 tick：等素材同步完成（客户端异步下载中，60s 超时兜底）且过最小等待后执行自动部署。 */
    private void checkFirstJoinDeploys() {
        if (pendingFirstJoin.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        var it = pendingFirstJoin.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            UUID uuid = e.getKey();
            ServerPlayer p = server.getPlayerList().getPlayer(uuid);
            if (p == null) {
                it.remove(); // 已离线（onPlayerLoggedOut 兜底清理）
                continue;
            }
            String suuid = uuid.toString();
            if (CCNRRPMod.users == null || CCNRRPMod.users.isAlive(suuid)) {
                it.remove();
                continue;
            }
            if (now - e.getValue() < FIRST_JOIN_MIN_WAIT_MS || !com.ccnrcom.rp.assets.AssetLibrary.isSynced(p)) {
                continue; // 未到最小等待 / 素材未同步完成
            }
            String profId = CCNRRPMod.managerSettings == null ? "" : CCNRRPMod.managerSettings.firstJoinProfession();
            var def = CCNRRPMod.factions == null || profId.isBlank()
                    ? null
                    : CCNRRPMod.factions.findProfession(profId).orElse(null);
            if (def == null) {
                LOGGER.warn("[CCNR-RP] 首次入服自动部署职业无效，取消: {}（{}）", p.getName().getString(), profId);
                it.remove();
                continue;
            }
            String factionId = com.ccnrcom.rp.faction.FactionProfessions.factionId(def);
            boolean ok = deploy(p, profId, DeployFlag.of());
            it.remove();
            LOGGER.info(
                    "[CCNR-RP] 首次入服自动部署{}: {} → {}（{}）",
                    ok ? "完成" : "失败",
                    p.getName().getString(),
                    profId,
                    factionId);
        }
    }

    // ---------- 重新部署 ----------

    /**
     * 重新部署（GUI 确认后，onKillDeploy 调用）：在场（ALIVE）玩家直接重新部署为选定职位——
     * 不处死、不留遗体、不结算死亡经验。走统一 deploy()（FORCE_DEPLOY 绕过单在场守卫）：
     * 清背包 → 发放新职位装备 → 传送到部署点（阵营出生点 → 匹配波 deployAt → 世界出生点）→ 入场电影 → ALIVE + 冷却清零。
     */
    public boolean redeploy(ServerPlayer player, String professionId) {
        return redeploy(player, professionId, com.ccnrcom.rp.profession.GunCatalog.Selection.empty());
    }

    public boolean redeploy(
            ServerPlayer player, String professionId, com.ccnrcom.rp.profession.GunCatalog.Selection armoryChoices) {
        if (player == null || professionId == null || CCNRRPMod.users == null || CCNRRPMod.factions == null) {
            return false;
        }
        String uuid = player.getUUID().toString();
        if (!CCNRRPMod.users.isAlive(uuid)) {
            return false; // 仅在场（ALIVE）可重新部署（onKillDeploy 已校验，防御性复查）
        }
        var def = CCNRRPMod.factions.findProfession(professionId).orElse(null);
        if (def == null) {
            return false;
        }
        return deploy(player, professionId, DeployFlag.of(DeployFlag.FORCE_DEPLOY), armoryChoices);
    }

    private String factionDisplayName(String factionId) {
        if (CCNRRPMod.factions == null || factionId == null || factionId.isBlank()) {
            return factionId == null ? "" : factionId;
        }
        var f = CCNRRPMod.factions.graph().factions().get(factionId);
        return f != null && f.name() != null && !f.name().isBlank() ? f.name() : factionId;
    }
}
