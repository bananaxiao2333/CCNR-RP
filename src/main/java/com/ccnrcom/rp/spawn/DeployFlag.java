/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.spawn;

import java.util.EnumSet;
import java.util.Set;

/**
 * 部署行为 flag（只定义行为，不定义预设/来源）：
 * 自部署 / 管理员刷人 / 手动部署全部收敛到
 * {@link SpawnFramework#deploy(net.minecraft.server.level.ServerPlayer, String, Set)}，
 * 行为差异一律由本枚举控制。
 */
public enum DeployFlag {
    /** 取消开局黑屏（入场电影）。 */
    SKIP_CINEMATIC,
    /** 强制部署不论存活（跳过单在场守卫；管理员刷人用）。 */
    FORCE_DEPLOY,
    /** 关闭部署音乐（入场电影音乐置空）。 */
    NO_MUSIC,
    /** 不刷额外提示（安静部署：不广播部署成功文案）。 */
    QUIET;

    public static Set<DeployFlag> of(DeployFlag... flags) {
        return flags.length == 0 ? EnumSet.noneOf(DeployFlag.class) : EnumSet.of(flags[0], flags);
    }
}
