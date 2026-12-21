/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** 炭黑与暖金控制台。底板只合成一次，保证叠加在世界上时仍能读清文字。 */
public final class RpTheme {
    public static final float RADIUS_MEDIUM = 5f;
    public static final float RADIUS_LARGE = 9f;

    // 半透明表面和输入域
    public static final int BG_DEEP = 0xFF141414;
    public static final int SURFACE_SCREEN = 0xFF141414;
    public static final int PANEL_BG = 0xAB202020;
    public static final int OVERLAY = 0xE6141414;
    public static final int PANEL_BG_EVEN = 0xD0181818;
    public static final int PANEL_BG_ALT = 0xDC353535;
    public static final int SURFACE_CARD = 0xE6141414;
    public static final int SURFACE_CARD_DIM = 0xE6181818;
    public static final int SURFACE_ALERT = 0xEE202020;
    public static final int SURFACE_POPUP = 0xFF181818;
    public static final int SURFACE_CONTROL = 0xFF181818;
    public static final int SURFACE_CONTROL_HOVER = 0xFF303030;
    public static final int SURFACE_CONTROL_ON = 0xFF493D28;
    public static final int SURFACE_CONTROL_OFF = SURFACE_CONTROL;
    public static final int SURFACE_INSET = 0xFF181818;
    public static final int SURFACE_SUNKEN = 0xFF080808;
    public static final int SURFACE_DISC = SURFACE_CARD;
    public static final int PANEL_BORDER = 0xFF555555;
    public static final int PANEL_BORDER_BRIGHT = 0xFFE7C37D;
    public static final int BORDER_DIM = 0xFF353535;
    public static final int SCRIM = 0x99000000;
    public static final int SCRIM_LIGHT = 0x99000000;
    public static final int VEIL = 0x99080808;
    public static final int SHADOW = 0x66000000;
    public static final int TRANSPARENT = 0;
    public static final int BLACK = 0xFF000000;
    public static final int ROW_STRIPE = 0x10FFFFFF;
    public static final int ROW_SEL = 0xFF493D28;
    public static final int ROW_SEL_HOVER = 0xFF55452D;
    public static final int ROW_IDLE = SURFACE_CONTROL;
    public static final int SCROLL_TRACK = 0x30FFFFFF;
    public static final int SCROLL_TRACK_ACTIVE = 0x55FFFFFF;
    public static final int TAB_TRACK = SCROLL_TRACK_ACTIVE;
    public static final int BADGE_DISC = 0xFF181818;
    public static final int BADGE_PUNCH = BADGE_DISC;
    public static final int SLOT_BG = SURFACE_INSET;
    public static final int SLOT_PUNCH = SURFACE_INSET;
    public static final int PREVIEW_BEAM_TOP = TRANSPARENT;
    public static final int PREVIEW_BEAM = TRANSPARENT;
    public static final int PREVIEW_RING = PANEL_BORDER;
    public static final int PREVIEW_GRID = TRANSPARENT;

    // 白字与浅底选中态。沿用 CYAN 等旧常量名，避免调用端混用两套语义。
    public static final int TEXT_PRIMARY = 0xFFF5F5F5;
    public static final int TEXT_BRIGHT = 0xFFF0F0F0;
    public static final int TEXT_SECONDARY = 0xFFCDCDCD;
    public static final int TEXT_DIM = 0xFFBDBDBD;
    public static final int TEXT_DISABLED = 0xFFA0A0A0;
    public static final int CYAN = 0xFFE7C37D;
    public static final int CYAN_DIM = TEXT_DIM;
    public static final int BLUE_BADGE = TEXT_DIM;
    public static final int ACCENT = CYAN_DIM;
    public static final int ACCENT_HOVER = CYAN;
    public static final int ACCENT_TEXT = CYAN;
    public static final int ACCENT_FILL = 0xFF493D28;
    public static final int ACCENT_FILL_HOVER = 0xFF55452D;
    public static final int GREEN = TEXT_BRIGHT;
    public static final int RED = CYAN;
    public static final int RED_DIM = CYAN;
    public static final int RED_BG = 0xFF353535;
    public static final int RED_LINE = RED;
    public static final int DANGER = RED_DIM;
    public static final int DANGER_HOVER = RED;
    public static final int RED_BG_SOFT = 0xFF202020;
    public static final int RED_BG_HOVER = ACCENT_FILL;
    public static final int RED_BG_FILL = RED_BG;
    public static final int FRIENDLY = 0xFFBDBDBD;
    public static final int NEUTRAL = TEXT_PRIMARY;
    public static final int HOSTILE = RED;
    public static final int GOLD = CYAN;
    public static final int STATUS_ALIVE = TEXT_PRIMARY;
    public static final int STATUS_DEAD = RED;
    public static final int STATUS_OBSERVING = TEXT_DIM;
    public static final int COOLDOWN = TEXT_SECONDARY;
    public static final int SCANLINE = TRANSPARENT;
    public static final int SHEEN = TRANSPARENT;

    public static final int FRAME_BORDER = 0xFF746348;

    private RpTheme() {}

    /** 1.20.1 的裁剪坐标不跟随 PoseStack。仅用于未旋转的管理面板。 */
    static void scissor(GuiGraphics g, int left, int top, int right, int bottom) {
        var pose = g.pose().last().pose();
        g.enableScissor(
                Math.round(left * pose.m00() + pose.m30()),
                Math.round(top * pose.m11() + pose.m31()),
                Math.round(right * pose.m00() + pose.m30()),
                Math.round(bottom * pose.m11() + pose.m31()));
    }

    /** rgb + alpha 混合。 */
    public static int alphaBlend(int rgb, int alpha) {
        return (alpha << 24) | (rgb & 0xFFFFFF);
    }

    /** 状态字符串 → 状态色：alive 白 / dead 浅灰 / 其余（含 null 与未知值）一律观察态弱灰。 */
    public static int statusColor(String status) {
        return switch (status == null ? "" : status) {
            case "alive" -> STATUS_ALIVE;
            case "dead" -> STATUS_DEAD;
            default -> STATUS_OBSERVING;
        };
    }

    /** 机构等级 → 徽章环色：1 白(最高机密) / 2 浅灰(标准机构) / 3 灰(普通编制)。 */
    public static int tierColor(int tier) {
        return switch (Math.max(1, Math.min(3, tier))) {
            case 1 -> TEXT_PRIMARY;
            case 2 -> TEXT_SECONDARY;
            default -> TEXT_DIM;
        };
    }

    /** 关系类型 → 语义色：中立白 / 敌对浅灰 / 友好灰（未知按中立）。 */
    public static int relationColor(String type) {
        return switch (type == null ? "" : type) {
            case "hostile" -> HOSTILE;
            case "friendly" -> FRIENDLY;
            default -> NEUTRAL;
        };
    }

    // ================= 共享绘制入口（同类构件只有一种画法） =================

    // ================= 文本布局（同类构件只有一种画法） =================

    /**
     * 按像素宽度贪心断行：**逐字符累计 {@code font.width}，超宽即断**（CJK 没有空格，按词断行会整行溢出）。
     * 支持 {@code \n} 强制换行；空/空白串返回单行空串（调用方不必判空）。
     *
     * <p>弹窗正文、字幕、简历等一切"多行文本"都走这里，禁止各界面自写一份（docs/14 §2.1 / docs/11 §8.4）。
     */
    public static java.util.List<String> wrapText(Font font, String text, int maxWidth) {
        return wrapText(text, maxWidth, s -> font.width(s));
    }

    /**
     * 纯逻辑重载（可脱机单测）：宽度函数由调用方提供（生产传 {@code font::width}，测试传"每字 N 像素"的假函数）。
     * 算法只有这一份，中文（无空格）与英文（有空格）走同一条逐字符路径。
     */
    public static java.util.List<String> wrapText(
            String text, int maxWidth, java.util.function.ToIntFunction<String> width) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (text == null || text.isBlank()) {
            out.add("");
            return out;
        }
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n' || width.applyAsInt(cur.toString() + c) > maxWidth) {
                out.add(cur.toString());
                cur.setLength(0);
                if (c == '\n') {
                    continue;
                }
            }
            cur.append(c);
        }
        if (cur.length() > 0) {
            out.add(cur.toString());
        }
        return out;
    }

    /**
     * 按像素宽度裁剪单行文本（超宽截断加省略号）。
     * 列表行、表头、弹窗里的"单行标识"（id/名称）统一走这里，避免长 id 压到右侧标签或溢出面板
     * （docs/11 §8.4）。
     */
    public static String clip(Font font, String s, int maxWidth) {
        return clip(s, maxWidth, t -> font.width(t));
    }

    /** 纯逻辑重载（可脱机单测）：宽度函数由调用方提供。 */
    public static String clip(String s, int maxWidth, java.util.function.ToIntFunction<String> width) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        if (width.applyAsInt(s) <= maxWidth) {
            return s;
        }
        String out = s;
        while (!out.isEmpty() && width.applyAsInt(out + "…") > maxWidth) {
            out = out.substring(0, out.length() - 1);
        }
        // 极窄列下一个字符都放不下：至少给一个字符，避免返回纯省略号
        return out.isEmpty() ? s.substring(0, 1) : out + "…";
    }

    /** 半透明面板不重复铺底。 */
    public static void terminalPanel(GuiGraphics g, int x1, int y1, int x2, int y2, float radius) {
        RpRoundRect.outlined(g, x1, y1, x2, y2, radius, FRAME_BORDER, OVERLAY);
    }

    public static void terminalFrame(GuiGraphics g, int x1, int y1, int x2, int y2, float radius) {
        terminalPanel(g, x1, y1, x2, y2, RADIUS_LARGE);
    }

    public static void card(GuiGraphics g, int x1, int y1, int x2, int y2, float radius, int bg) {
        RpRoundRect.outlined(g, x1, y1, x2, y2, radius, PANEL_BORDER, bg);
    }

    /** 内嵌分组卡片（面板/只读域）：灰底 + 细灰边。 */
    public static void sectionCard(GuiGraphics g, int x1, int y1, int x2, int y2) {
        RpRoundRect.outlined(g, x1, y1, x2, y2, 4f, PANEL_BORDER, PANEL_BG);
    }

    /** 内嵌列表容器（滚动区）：列表底 + 细灰边。 */
    public static void listPanel(GuiGraphics g, int x1, int y1, int x2, int y2) {
        RpRoundRect.outlined(g, x1, y1, x2, y2, 4f, PANEL_BORDER, PANEL_BG_EVEN);
    }

    /**
     * 列表行底色（纯函数，供守护测试）：悬停 → 卡片灰；偶数行 → 面板底；奇数行 → 透明（透出列表容器底）。
     */
    public static int rowColor(int index, boolean hovered) {
        return hovered ? PANEL_BG_ALT : (index % 2 == 0 ? PANEL_BG : TRANSPARENT);
    }

    /**
     * 列表行底（斑马纹 + 悬停高亮）。选中行不在这里画：选中态一律用 {@link #selectedBar}
     * + {@link #ACCENT_TEXT} 反白（见 docs/14 §6 可读性约束）。index 为数据行下标（非屏幕行）。
     */
    public static void listRow(GuiGraphics g, int x1, int y1, int x2, int y2, int index, boolean hovered) {
        int bg = rowColor(index, hovered);
        if ((bg >>> 24) != 0) {
            RpRoundRect.fill(g, x1, y1, x2, y2, 3, bg);
        }
    }

    /** 列表行底（悬停由鼠标位置内部判定，省去调用方重复的命中判断）。 */
    public static void listRow(GuiGraphics g, int x1, int y1, int x2, int y2, int index, int mx, int my) {
        listRow(g, x1, y1, x2, y2, index, mx >= x1 && mx <= x2 && my >= y1 && my <= y2);
    }

    /** 表头带 / 分区线（列表容器内）。 */
    public static void listHeaderRule(GuiGraphics g, int x1, int x2, int y) {
        g.fill(x1, y, x2, y + 1, PANEL_BORDER);
    }

    /**
     * 输入 / 下拉控件框（常态细灰边 + 控件底；激活或悬停时描边提到深灰）。
     * 三个页签的下拉、只读输入域共用同一画法。
     */
    public static void controlBox(GuiGraphics g, int x1, int y1, int x2, int y2, boolean active) {
        RpRoundRect.outlined(g, x1, y1, x2, y2, 3f, active ? PANEL_BORDER_BRIGHT : PANEL_BORDER, SURFACE_CONTROL);
    }

    /** 浮层 / HUD 实心卡片：黑色半透明底 + 可指定描边（常态 PANEL_BORDER，警示 RED_LINE/RED_DIM）。 */
    public static void hudCard(GuiGraphics g, int x1, int y1, int x2, int y2, int border) {
        hudCard(g, x1, y1, x2, y2, border, SURFACE_CARD);
    }

    /** 浮层 / HUD 卡片（可指定底：SURFACE_CARD / SURFACE_CARD_DIM / SURFACE_ALERT）。 */
    public static void hudCard(GuiGraphics g, int x1, int y1, int x2, int y2, int border, int bg) {
        RpRoundRect.outlined(g, x1, y1, x2, y2, RADIUS_MEDIUM, border, bg);
    }

    /** HUD 卡片左侧状态条（3px 强调色，贴在卡片左缘内）。 */
    public static void accentBar(GuiGraphics g, int x1, int y1, int x2, int y2, int color) {
        RpRoundRect.fill(g, x1 + 2, y1 + 4, x1 + 4, y2 - 4, 1, color);
    }

    /** 下拉 / 悬浮浮层：实心浮层底 + 深灰边（与各页签下拉保持一致）。 */
    public static void popupPanel(GuiGraphics g, int x1, int y1, int x2, int y2) {
        RpRoundRect.outlined(g, x1, y1, x2, y2, 4f, PANEL_BORDER_BRIGHT, SURFACE_POPUP);
    }

    /** 下拉候选行底（浮层内）：当前项浅底深字，悬停项低透明高亮。 */
    public static void popupRow(GuiGraphics g, int x1, int y1, int x2, int y2, boolean current, boolean hovered) {
        if (current) {
            selectedBar(g, x1, y1, x2, y2, 3f);
        } else if (hovered) {
            RpRoundRect.fill(g, x1, y1, x2, y2, 3f, alphaBlend(CYAN, 0x1F));
        }
    }

    /** 下拉候选行文字色（配合 {@link #popupRow}：浅底上用深色）。 */
    public static int popupRowText(boolean current, boolean hovered) {
        return current ? ACCENT_TEXT : TEXT_PRIMARY;
    }

    /** 输入框补全浮层（统一外形）：浮层底，rows = 候选行数（每行 12px）。 */
    public static void suggestionPopup(GuiGraphics g, int sx, int sy, int sw, int rows) {
        popupPanel(g, sx - 1, sy - 1, sx + sw + 1, sy + rows * 12 + 1);
    }

    /**
     * 补全候选行（无阴影文字，与输入框内文字风格一致）：
     * 键盘当前项反白（浅底 + {@link #ACCENT_TEXT}），鼠标悬停项低透明高亮。
     */
    public static void suggestionRow(
            GuiGraphics g, Font font, int sx, int sy, int sw, String label, boolean current, boolean hovered) {
        popupRow(g, sx, sy, sx + sw, sy + 12, current, hovered);
        g.drawString(font, label, sx + 4, sy + 2, popupRowText(current, hovered), false);
    }

    /** 模态遮罩（全屏）：管理面板 / K 面板弹窗统一走此入口。 */
    public static void modalScrim(GuiGraphics g, int w, int h) {
        g.fill(0, 0, w, h, SCRIM);
    }

    /** 轻遮罩（嵌入式确认弹窗）。 */
    public static void lightScrim(GuiGraphics g, int w, int h) {
        g.fill(0, 0, w, h, SCRIM_LIGHT);
    }

    /** 选中行使用浅底深字。 */
    public static void selectedBar(GuiGraphics g, int x1, int y1, int x2, int y2, float radius) {
        RpRoundRect.outlined(g, x1, y1, x2, y2, Math.max(3f, radius), GOLD, ACCENT_FILL);
    }

    public static String tag(String s) {
        return s;
    }

    public static String section(String s) {
        return s;
    }
}
