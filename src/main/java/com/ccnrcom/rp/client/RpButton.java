/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** 共享按钮。鼠标悬停改变填充，键盘聚焦增加外框。 */
public final class RpButton extends Button {
    private boolean square;

    public RpButton square() {
        square = true;
        return this;
    }

    private final int fill;
    private final int fillHover;
    private final int border;
    private final int borderHover;
    private final int fg;
    private final int fgHover;

    private RpButton(
            int x,
            int y,
            int w,
            int h,
            Component label,
            OnPress onPress,
            int fill,
            int fillHover,
            int border,
            int borderHover,
            int fg,
            int fgHover) {
        super(x, y, w, h, label, onPress, DEFAULT_NARRATION);
        this.fill = fill;
        this.fillHover = fillHover;
        this.border = border;
        this.borderHover = borderHover;
        this.fg = fg;
        this.fgHover = fgHover;
    }

    /** 主操作：深底白字。 */
    public static RpButton primary(int x, int y, int w, int h, Component label, OnPress onPress) {
        return new RpButton(
                x,
                y,
                w,
                h,
                label,
                onPress,
                RpTheme.ACCENT_FILL,
                RpTheme.ACCENT_FILL_HOVER,
                RpTheme.CYAN,
                RpTheme.ACCENT_HOVER,
                RpTheme.ACCENT_TEXT,
                RpTheme.ACCENT_TEXT);
    }

    /** 次级：浅底灰边深字。 */
    public static RpButton secondary(int x, int y, int w, int h, Component label, OnPress onPress) {
        return new RpButton(
                x,
                y,
                w,
                h,
                label,
                onPress,
                RpTheme.SURFACE_CONTROL,
                RpTheme.SURFACE_CONTROL_HOVER,
                RpTheme.PANEL_BORDER_BRIGHT,
                RpTheme.TEXT_SECONDARY,
                RpTheme.TEXT_PRIMARY,
                RpTheme.TEXT_PRIMARY);
    }

    /** 危险：红边红字，悬停红底白字。 */
    public static RpButton danger(int x, int y, int w, int h, Component label, OnPress onPress) {
        return new RpButton(
                x,
                y,
                w,
                h,
                label,
                onPress,
                RpTheme.RED_BG_SOFT,
                RpTheme.RED_BG_HOVER,
                RpTheme.RED_DIM,
                RpTheme.RED,
                RpTheme.RED_LINE,
                RpTheme.ACCENT_TEXT);
    }

    /** 弹窗内静态绘制按钮（非 widget，交给父屏手动命中）。 */
    public static void draw(GuiGraphics g, int x1, int y1, int x2, int y2, String label, int border, boolean primary) {
        draw(g, x1, y1, x2, y2, label, border, primary, false);
    }

    public static void draw(
            GuiGraphics g, int x1, int y1, int x2, int y2, String label, int border, boolean primary, boolean hovered) {
        int edge = primary || hovered ? RpTheme.GOLD : border;
        int bg = primary
                ? (hovered ? RpTheme.ACCENT_FILL_HOVER : RpTheme.ACCENT_FILL)
                : (hovered ? RpTheme.SURFACE_CONTROL_HOVER : RpTheme.SURFACE_CONTROL);
        RpRoundRect.outlined(g, x1, y1, x2, y2, 4f, edge, bg);
        caption(g, x1, y1, x2 - x1, y2 - y1, label, primary ? RpTheme.ACCENT_TEXT : RpTheme.TEXT_PRIMARY);
    }

    private static void caption(GuiGraphics g, int x, int y, int w, int h, String text, int color) {
        Font font = Minecraft.getInstance().font;
        String label = RpTheme.clip(font, text, Math.max(1, w - 8));
        int width = font.width(label);
        if (width <= w) g.drawString(font, label, x + (w - width) / 2, y + (h - font.lineHeight + 1) / 2, color, false);
    }

    @Override
    public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        boolean hot = active && isHoveredOrFocused();
        int bg = active ? (hot ? fillHover : fill) : RpTheme.SURFACE_CARD_DIM;
        int edge = active ? (hot ? borderHover : border) : RpTheme.BORDER_DIM;
        if (active && isFocused()) {
            RpRoundRect.outlined(
                    g,
                    x - 2,
                    y - 2,
                    x + w + 2,
                    y + h + 2,
                    square ? 0f : 6f,
                    RpTheme.TEXT_PRIMARY,
                    RpTheme.SURFACE_INSET);
        }
        RpRoundRect.outlined(g, x, y, x + w, y + h, square ? 0f : 4f, edge, bg);
        caption(g, x, y, w, h, getMessage().getString(), active ? (hot ? fgHover : fg) : RpTheme.TEXT_DISABLED);
    }
}
