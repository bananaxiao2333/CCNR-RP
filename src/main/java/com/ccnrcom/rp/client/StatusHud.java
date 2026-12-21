/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * 右下角状态栏 HUD：每行 = 方形图标 + 等宽长方形（进度条或文字，由配置决定）。
 * 行：职位（等级进度）/ 阵营（进度条使用阵营色）/ 血量（百分比）。全部可在管理器设置。
 * 非存活（观察模式/死亡，含角色库为空）时套用一个状态：职业=观察者、阵营=观察模式、血量=不适用。
 */
public final class StatusHud {

    private StatusHud() {}

    /** 入服时刻（ms，0=未入服）：刚入服 5 秒内右下角三状态栏常驻显示（不管背包是否打开）。 */
    private static long joinMs = 0;

    private static final long JOIN_DISPLAY_MS = 5000L;

    /** 客户端登录时调用：记录入服时刻。 */
    public static void markJoin() {
        joinMs = System.currentTimeMillis();
    }

    /** 刚入服 5 秒常驻覆盖层：仅入服后 5 秒内渲染（其余时间仅背包界面显示，见 onScreenRender）。 */
    public static void renderJoinOverlay(GuiGraphics g, int w, int h) {
        if (Minecraft.getInstance().screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen) {
            return; // 背包在 ScreenEvent.Render.Post 单独绘制。
        }
        if (joinMs == 0 || System.currentTimeMillis() - joinMs > JOIN_DISPLAY_MS) {
            return;
        }
        render(g, w, h);
    }

    static final int PANEL_HEIGHT = 76;

    static int panelWidth(int width) {
        return Math.min(184, Math.max(56, (width - 176) / 2 - 16));
    }

    public static void render(GuiGraphics g, int w, int h) {
        if (!ClientCharacterState.settingBool("hudEnabled", true)) {
            return;
        }
        // 入场电影黑屏期间隐藏 HUD。
        if (CinematicController.active()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        boolean alive = ClientCharacterState.isDeployed();
        String profName = (alive
                ? professionNameById(ClientCharacterState.userProfessionId())
                : Component.translatable("ccnr_rp.hud.observer").getString());
        int profColor = alive ? RpTheme.CYAN : RpTheme.STATUS_OBSERVING;
        JsonObject faction = factionById(ClientCharacterState.userFactionId());
        String facName = alive
                ? (faction == null ? (ClientCharacterState.userFactionId()) : str(faction, "name"))
                : Component.translatable("ccnr_rp.hud.observe_mode").getString();
        int facColor = alive
                ? (faction == null ? RpTheme.CYAN_DIM : parseColor(str(faction, "color"), RpTheme.CYAN_DIM))
                : RpTheme.STATUS_OBSERVING;
        float health = mc.player.getHealth();
        float maxHealth = mc.player.getMaxHealth();
        int healthPct = maxHealth <= 0 ? 0 : Math.round(health / maxHealth * 100f);

        int rowW = mc.screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen
                ? panelWidth(w)
                : Math.min(184, w - 16);
        int iconS = 16;
        int barW = rowW - 32;
        int barH = 16;
        int rowGap = 6;
        int px = w - rowW - 8;
        int py = h - PANEL_HEIGHT - 8;
        RpTheme.hudCard(g, px, py, px + rowW, py + PANEL_HEIGHT, RpTheme.PANEL_BORDER);
        px += 6;
        py += 8;

        int rowY = py;
        // 职位
        RpIcons.badge(g, px + iconS / 2, rowY + barH / 2, iconS / 2 - 1, "cross", 2, false);
        drawRow(
                g,
                px,
                rowY,
                iconS,
                barW,
                barH,
                profName,
                ClientCharacterState.settingBool("hudProfessionText", true),
                alive ? levelProgress() : 0f,
                profColor);
        // 阵营（进度条使用阵营色）
        rowY += barH + rowGap;
        RpIcons.factionBadge(g, px + iconS / 2, rowY + barH / 2, iconS / 2 - 1, faction, false);
        drawRow(
                g,
                px,
                rowY,
                iconS,
                barW,
                barH,
                facName,
                ClientCharacterState.settingBool("hudFactionText", false),
                alive ? 1.0f : 0f,
                facColor);
        // 血量 / 观察模式（非存活第三行显示“不适用”）
        rowY += barH + rowGap;
        if (!alive) {
            int obsColor = RpTheme.STATUS_OBSERVING;
            RpIcons.slot(g, px + 1, rowY + 1, iconS - 2, "heart", obsColor);
            drawRow(
                    g,
                    px,
                    rowY,
                    iconS,
                    barW,
                    barH,
                    Component.translatable("ccnr_rp.hud.health_na").getString(),
                    true,
                    0f,
                    obsColor);
        } else {
            float hpProgress = healthPct / 100f;
            int hpColor = healthPct > 50 ? RpTheme.TEXT_PRIMARY : (healthPct > 25 ? RpTheme.TEXT_BRIGHT : RpTheme.RED);
            RpIcons.slot(g, px + 1, rowY + 1, iconS - 2, "heart", hpColor);
            drawRow(
                    g,
                    px,
                    rowY,
                    iconS,
                    barW,
                    barH,
                    healthPct + "%",
                    ClientCharacterState.settingBool("hudHealthText", false),
                    hpProgress,
                    hpColor);
        }
    }

    /** 行渲染：等宽长方形（textMode → 文字；否则进度条 fill）。图标由调用方先画。 */
    private static void drawRow(
            GuiGraphics g,
            int px,
            int y,
            int iconS,
            int barW,
            int barH,
            String label,
            boolean textMode,
            float fill,
            int color) {
        int bx = px + iconS + 4;
        var font = Minecraft.getInstance().font;
        int textY = y + (barH - font.lineHeight) / 2;
        if (textMode) {
            g.drawString(font, RpTheme.clip(font, label, barW), bx, textY, RpTheme.TEXT_PRIMARY, false);
            return;
        }
        // 将读数放在进度条外，任意阵营色和填充比例都不影响文字对比度。
        String pct = Math.round(fill * 100f) + "%";
        int numberX = bx + barW - font.width(pct);
        int trackW = numberX - bx - 6;
        if (trackW >= 8) {
            int fillPx = Math.max(0, Math.min(trackW, Math.round(trackW * fill)));
            RpRoundRect.fill(g, bx, y + 6, bx + trackW, y + 10, 2f, RpTheme.PANEL_BORDER);
            if (fillPx > 0) {
                RpRoundRect.fill(g, bx, y + 6, bx + fillPx, y + 10, 2f, color);
            }
        }
        g.drawString(font, pct, numberX, textY, RpTheme.TEXT_PRIMARY, false);
    }

    private static String professionNameById(String pid) {
        if (pid == null || pid.isBlank()) {
            return Component.translatable("ccnr_rp.hud.observer").getString();
        }
        for (JsonObject p : ClientCharacterState.professions()) {
            if (pid.equals(str(p, "id"))) {
                String n = str(p, "name");
                return n.isBlank() ? pid : n;
            }
        }
        return pid;
    }

    private static JsonObject factionById(String fid) {
        if (fid == null || fid.isBlank()) {
            return null;
        }
        for (JsonObject f : ClientCharacterState.factions()) {
            if (fid.equals(str(f, "id"))) {
                return f;
            }
        }
        return null;
    }

    /**
     * 等级进度（0..1）：**直接取服务端算好的值**。
     *
     * <p>以前这里用下发的 levelBase/levelPow 在客户端自己算，那是等级在三个地方各算一遍的
     * 第三处（见 CCNR-Data docs/04 §3.2）。现在曲线与进度都只在服务端算，客户端没有算它的材料，
     * 也就不会再出现"客户端算出来的等级与服务端确认的不一致"。
     *
     * <p>未确认（数据服务不可达 / 还没回）时返回 0：空条比一条按错数字填的条诚实。
     */
    private static float levelProgress() {
        return ClientCharacterState.userLevelProgress();
    }

    private static int parseColor(String hex, int def) {
        if (hex == null || !hex.startsWith("#") || hex.length() != 7) {
            return def;
        }
        try {
            return 0xFF000000 | Integer.parseInt(hex.substring(1), 16);
        } catch (Exception e) {
            return def;
        }
    }

    private static String str(JsonObject o, String key) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : "";
    }
}
