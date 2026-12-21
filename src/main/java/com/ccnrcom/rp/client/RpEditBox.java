/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** 主题输入框。保留原版选择、横向滚动和光标逻辑，绘制与点击共用同一内边距。 */
public final class RpEditBox extends EditBox {
    private boolean square;

    public RpEditBox square() {
        square = true;
        return this;
    }

    private static final int PAD = 5;
    private final Font fieldFont;
    private Component placeholder;

    public RpEditBox(Font font, int x, int y, int width, int height, Component label) {
        super(font, x, y, width, height, label);
        fieldFont = font;
        setBordered(false);
        setTextColor(RpTheme.TEXT_PRIMARY);
        setTextColorUneditable(RpTheme.TEXT_SECONDARY);
    }

    @Override
    public void setHint(Component hint) {
        placeholder = hint;
    }

    @Override
    public int getInnerWidth() {
        return Math.max(1, getWidth() - PAD * 2);
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        super.onClick(Math.max(getX(), mouseX - PAD), mouseY);
    }

    @Override
    public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x = getX();
        int y = getY();
        int right = x + getWidth();
        int bottom = y + getHeight();
        int border = isHovered() ? RpTheme.PANEL_BORDER_BRIGHT : RpTheme.PANEL_BORDER;
        if (isFocused()) {
            RpRoundRect.outlined(
                    g, x - 1, y - 1, right + 1, bottom + 1, square ? 0f : 5f, RpTheme.CYAN, RpTheme.SURFACE_INSET);
            border = RpTheme.CYAN;
        }
        RpRoundRect.outlined(g, x, y, right, bottom, square ? 0f : 4f, border, RpTheme.SURFACE_INSET);
        RpTheme.scissor(g, x + 2, y + 1, right - 2, bottom - 1);
        g.pose().pushPose();
        g.pose().translate(PAD, (getHeight() - 8) / 2, 0);
        if (placeholder != null && !isFocused() && getValue().isEmpty()) {
            g.drawString(
                    fieldFont,
                    RpTheme.clip(fieldFont, placeholder.getString(), getInnerWidth()),
                    x,
                    y,
                    RpTheme.TEXT_SECONDARY,
                    false);
        } else {
            super.renderWidget(g, mouseX, mouseY, partialTick);
        }
        g.pose().popPose();
        g.disableScissor();
    }
}
