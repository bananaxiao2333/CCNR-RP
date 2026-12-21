/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** 内置徽章。生长图集取自原片前 2.4 秒，8 列 6 行，按实际渲染尺寸选择 64、128 或 256 像素，只在部署时播放。 */
enum MonoBadge {
    ADMIN("mono_admin"),
    NUCLEAR("mono_nuclear"),
    QDF("mono_qdf"),
    BRIAL("mono_brial");

    private static final int COLUMNS = 8;
    private static final int ROWS = 6;
    private static final int FRAME_MS = 50;
    private static final int SMALL_SIZE = 24;

    private final ResourceLocation[] still = new ResourceLocation[3];
    private final ResourceLocation small;
    private final ResourceLocation[] growth = new ResourceLocation[3];

    MonoBadge(String name) {
        String base = "textures/gui/badges/" + name;

        small = new ResourceLocation("ccnr_rp", base + "_small.png");
        for (int i = 0; i < still.length; i++) {
            String path = base + (i == 1 ? "" : "_" + (64 << i));
            still[i] = new ResourceLocation("ccnr_rp", path + ".png");
            growth[i] = new ResourceLocation("ccnr_rp", path + "_growth.png");
        }
    }

    static MonoBadge of(String icon) {
        return switch (icon == null ? "" : icon) {
            case "mono_admin" -> ADMIN;
            case "mono_nuclear" -> NUCLEAR;
            case "mono_qdf" -> QDF;
            case "mono_brial" -> BRIAL;
            default -> null;
        };
    }

    /** 只补缺省值，保留管理员指定的向量图标和服务器图片。 */
    static String resolve(String id, String icon) {
        if (icon != null && !icon.isBlank()) {
            return icon;
        }
        return switch (id == null ? "" : id) {
            case "admin_hq" -> "mono_admin";
            case "operations", "information", "engineering" -> "mono_nuclear";
            case "qdf" -> "mono_qdf";
            case "raiders" -> "mono_brial";
            default -> "hex";
        };
    }

    ResourceLocation texture(int size) {
        return size <= SMALL_SIZE ? small : still[1];
    }

    /** 负时间表示静态。时间来自当前部署的时钟，不在资源或全局计时器上循环。 */
    void draw(GuiGraphics g, int cx, int cy, int radius, int alpha, long elapsedMs) {
        if (radius <= 0 || alpha <= 0) {
            return;
        }
        int size = radius * 2;
        double pixels = size
                * Minecraft.getInstance().getWindow().getGuiScale()
                * Math.abs(g.pose().last().pose().m00());
        int level = pixels < 86 ? 0 : pixels < 172 ? 1 : 2;
        int frameSize = 64 << level;
        int x = cx - radius;
        int y = cy - radius;
        boolean animate = elapsedMs >= 0
                && elapsedMs < COLUMNS * ROWS * FRAME_MS
                && Minecraft.getInstance().options.screenEffectScale().get() > 0.0;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1f, 1f, 1f, alpha / 255f);
        try {
            if (animate) {
                int frame = (int) (elapsedMs / FRAME_MS);
                g.blit(
                        growth[level],
                        x,
                        y,
                        size,
                        size,
                        frame % COLUMNS * frameSize,
                        frame / COLUMNS * frameSize,
                        frameSize,
                        frameSize,
                        COLUMNS * frameSize,
                        ROWS * frameSize);
            } else {
                boolean tiny = pixels <= SMALL_SIZE && elapsedMs < 0;
                int source = tiny ? SMALL_SIZE : frameSize;
                g.blit(tiny ? small : still[level], x, y, size, size, 0, 0, source, source, source, source);
            }
        } finally {
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            RenderSystem.disableBlend();
        }
    }
}
