/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 经验 HUD（经验系统 v3）：右下角内收（不贴角）、水平居中、文字中心对齐。
 * 仅「结算时」显示：结算动画（纯视觉；服务端结算瞬时完成），结算后**先等 3 秒**
 * （列表静止展示）→ 最底一项移入数字并消失 → 数字更新 → 列表下移补齐 → 停顿 →
 * 循环至全部吸入 → 数字停在新总值；动画播完后总数字**停留 5 秒**再消失。
 * 存活期间不常驻显示；死亡结算动画（含死亡界面）同样可见。
 */
public final class XpHudOverlay {

    private record Item(String title, long value) {}

    private static long total = 0;
    /** 动画结束后总数字停留展示的截止时刻（ms）；0 = 不展示。 */
    private static long resultUntil = 0;
    /** 结算后总数字停留时长（ms）。 */
    private static final long RESULT_MS = 5000;

    /** 动画态：剩余待吸入项目 / 动画中数字 / 正在飞入的项目 / 下一项允许起飞时刻。 */
    private static List<Item> animRemaining = List.of();

    private static long animTotal = 0;
    private static Item flying = null;
    private static long flyStart = 0;
    private static long nextFlyAt = 0;
    /** 动画开始时刻（ms）：结算后先等 START_DELAY_MS 再开始逐项吸入。 */
    private static long startAt = 0;
    /** 结算动画开始前等待时长（ms）。 */
    private static final long START_DELAY_MS = 3000;
    /** 单项飞入时长（ms）：只用于数值变化反馈。 */
    private static final long FLY_MS = 200;
    /** 项目间停顿（ms）。 */
    private static final long GAP_MS = 150;

    private static final int ROW_H = 16;
    private static final int NUM_H = 24;
    private static final int MAX_ROWS = 12;
    /** 水平居中锚点（距右缘内收，靠近中心不贴角）。 */
    private static final int CX_INSET = 260;
    /** 底部数字行底边距屏幕底的高度（状态栏上方）。 */
    private static final int BOTTOM_INSET = 116;

    private XpHudOverlay() {}

    /** 服务端推送当前总经验（XpListS2C）：作为结算动画数字底数；不触发显示。 */
    public static synchronized void setList(String payload) {
        JsonObject root = parse(payload);
        if (root == null) {
            return;
        }
        if (root.has("total")) {
            total = root.get("total").getAsLong();
        }
        if (!animating()) {
            animTotal = total;
        }
    }

    /** 结算动画（XpSettleAnimS2C）：服务端已瞬时结算，此处仅视觉逐项吸入。 */
    public static synchronized void playSettle(String payload) {
        JsonObject root = parse(payload);
        if (root == null) {
            return;
        }
        animRemaining = new ArrayList<>(parseItems(root));
        if (root.has("total")) {
            total = root.get("total").getAsLong();
        }
        if (animRemaining.isEmpty()) {
            // 无变化：直接进入结果展示（总数字停留 5 秒）
            animTotal = total;
            flying = null;
            resultUntil = System.currentTimeMillis() + RESULT_MS;
            return;
        }
        // 结算后先等 3 秒再开始逐项吸入（期间显示待吸入列表静止 + 旧数字）
        long now = System.currentTimeMillis();
        startAt = now + START_DELAY_MS;
        nextFlyAt = startAt;
        flying = null;
    }

    private static boolean animating() {
        return flying != null || !animRemaining.isEmpty();
    }

    /** 起飞最底下一个（列表末尾 = 最靠近数字的一行）。 */
    private static void startNextFly() {
        if (animRemaining.isEmpty()) {
            flying = null;
            return;
        }
        flying = animRemaining.get(animRemaining.size() - 1);
        animRemaining = animRemaining.subList(0, animRemaining.size() - 1);
        flyStart = System.currentTimeMillis();
    }

    public static void render(GuiGraphics g, int w, int h) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || CinematicController.active()) {
            return;
        }
        long now = System.currentTimeMillis();
        boolean anim = animating();
        if (!anim && now > resultUntil) {
            return; // 仅结算动画 + 动画后 5 秒结果展示；存活期间不常驻显示
        }
        if (anim) {
            if (flying != null) {
                float t = (float) (now - flyStart) / (float) FLY_MS;
                if (t >= 1f) {
                    animTotal = Math.max(0, animTotal + flying.value()); // 数字更新
                    flying = null;
                    if (animRemaining.isEmpty()) {
                        animTotal = total;
                        resultUntil = now + RESULT_MS;
                    }
                    nextFlyAt = now + GAP_MS; // 项目间停顿
                    t = 1f;
                }
                drawAnim(g, w, h, Math.min(1f, t));
                return;
            }
            if (now < startAt) {
                drawAnim(g, w, h, 0f); // 开始前等待：列表静止待吸入
                return;
            }
            if (now >= nextFlyAt) {
                startNextFly();
                drawAnim(g, w, h, 0f);
                return;
            }
            drawAnim(g, w, h, 1f); // 停顿：剩余项目静止在终位
            return;
        }
        drawAnim(g, w, h, 1f);
    }

    private static void drawAnim(GuiGraphics g, int w, int h, float t) {
        Minecraft mc = Minecraft.getInstance();
        var font = mc.font;
        String totalText = net.minecraft.network.chat.Component.translatable("ccnr_rp.hud.xp_total", animTotal)
                .getString();
        int panelW = Math.min(w - 16, Math.max(152, font.width(totalText) + 24));
        int cx = Math.max(8 + panelW / 2, w - CX_INSET);
        int x = cx - panelW / 2;
        int bottom = h - BOTTOM_INSET;
        int numTop = bottom - NUM_H + 8;
        int n = animRemaining.size();
        int rows = Math.min(MAX_ROWS, (bottom - NUM_H - 8) / ROW_H);
        int shown = Math.min(rows, n + (flying == null ? 0 : 1));
        RpTheme.hudCard(g, x, bottom - NUM_H - shown * ROW_H, x + panelW, bottom, RpTheme.PANEL_BORDER);
        // 关闭画面效果时保持条目静止，仍按原节奏结算每一项。
        boolean motion = mc.options.screenEffectScale().get() > 0.0;
        float e = flying == null ? 1f : motion ? t * (2f - t) : 0f;
        int shift = Math.round(e * ROW_H);
        int first = Math.max(0, n - shown + (flying == null ? 0 : 1));
        for (int i = first; i < n; i++) {
            int y = numTop - ROW_H * (n + 1 - i) + shift;
            drawItem(g, animRemaining.get(i), cx, y, panelW - 16);
        }
        if (flying != null && shift <= ROW_H - font.lineHeight) {
            drawItem(g, flying, cx, numTop - ROW_H + shift, panelW - 16);
        }
        g.drawString(font, totalText, cx - font.width(totalText) / 2, numTop, RpTheme.TEXT_PRIMARY, false);
    }

    /** 加减号保留在数值前，长标题按面板宽度截断。 */
    private static void drawItem(GuiGraphics g, Item it, int cx, int y, int width) {
        var font = Minecraft.getInstance().font;
        String text = RpTheme.clip(font, (it.value() >= 0 ? "+" : "") + it.value() + " " + it.title(), width);
        g.drawString(font, text, cx - font.width(text) / 2, y, RpTheme.TEXT_SECONDARY, false);
    }

    private static JsonObject parse(String payload) {
        if (payload == null || payload.isBlank()) {
            return null;
        }
        try {
            return com.ccnrcom.rp.util.JsonUtil.GSON.fromJson(payload, JsonObject.class);
        } catch (Exception e) {
            return null;
        }
    }

    private static List<Item> parseItems(JsonObject root) {
        List<Item> out = new ArrayList<>();
        if (root != null && root.has("items") && root.get("items").isJsonArray()) {
            for (var el : root.getAsJsonArray("items")) {
                if (!el.isJsonObject()) {
                    continue;
                }
                JsonObject o = el.getAsJsonObject();
                try {
                    String title = o.has("title") ? o.get("title").getAsString() : "";
                    long value = o.has("value") ? o.get("value").getAsLong() : 0;
                    out.add(new Item(title == null ? "" : title, value));
                } catch (Exception ignored) {
                    // 坏条目跳过
                }
            }
        }
        return out;
    }
}
