/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

/** Read-only overlay. Indices refer to the player inventory, never menu slot IDs. */
public final class InventoryPicker {
    private static final int CANCEL = 41, CONFIRM = 42;
    private IntConsumer callback;
    private int selected = -1, focus = -1;
    private ItemStack snapshot = ItemStack.EMPTY;
    private boolean changed;
    private int left, top, cell, right, buttons;

    public void open(IntConsumer callback) {
        close();
        this.callback = callback;
    }

    public boolean active() {
        return callback != null;
    }

    public void close() {
        callback = null;
        selected = focus = -1;
        snapshot = ItemStack.EMPTY;
        cell = 0;
        changed = false;
    }

    static Component label(String key) {
        return Component.translatable("ccnr_rp.gui.picker." + key);
    }

    private static ItemStack stack(int slot) {
        var player = Minecraft.getInstance().player;
        return player == null || slot < 0 || slot > 40
                ? ItemStack.EMPTY
                : player.getInventory().getItem(slot);
    }

    public static String itemId(int slot) {
        ItemStack item = stack(slot);
        if (item.isEmpty()) return "";
        var id = ForgeRegistries.ITEMS.getKey(item.getItem());
        return id == null ? "" : id.toString();
    }

    private void validate() {
        if (selected >= 0 && !ItemStack.matches(snapshot, stack(selected))) {
            selected = -1;
            snapshot = ItemStack.EMPTY;
            changed = true;
        }
    }

    private static int slot(int index) {
        if (index < 36) return (index + 9) % 36;
        return index < 40 ? 75 - index : 40;
    }

    private int x(int index) {
        if (index == CANCEL) return left;
        if (index == CONFIRM) return right - 4 * cell;
        return left + (index == 40 ? 7 : index % 9) * cell;
    }

    private int y(int index) {
        if (index >= CANCEL) return buttons;
        int row = index / 9;
        return top + row * cell + Math.max(0, row - 2) * 15;
    }

    private boolean hit(int index, double mx, double my) {
        int w = index >= CANCEL ? 4 * cell : cell;
        return mx >= x(index) && mx < x(index) + w && my >= y(index) && my < y(index) + cell;
    }

    public void render(GuiGraphics g, Font font, int width, int height, int mx, int my) {
        if (!active()) return;
        validate();
        cell = Math.max(18, Math.min(34, Math.min((width - 32) / 9, (height - 90) / 6)));
        left = (width - 9 * cell) / 2;
        right = left + 9 * cell;
        top = (height - 6 * cell - 82) / 2 + 23;
        buttons = top + 5 * cell + 49;
        g.pose().pushPose();
        g.pose().translate(0, 0, 350);
        RpTheme.modalScrim(g, width, height);
        RpRoundRect.outlined(
                g,
                left - 10,
                top - 23,
                right + 10,
                buttons + cell + 10,
                RpTheme.RADIUS_LARGE,
                RpTheme.PANEL_BORDER_BRIGHT,
                RpTheme.SURFACE_POPUP);
        g.drawString(font, label("title"), left, top - 15, RpTheme.TEXT_PRIMARY, false);
        g.drawString(font, label("hotbar"), left, y(27) - 12, RpTheme.TEXT_SECONDARY, false);
        g.drawString(font, label("armor"), left, y(36) - 12, RpTheme.TEXT_SECONDARY, false);
        g.drawString(font, label("offhand"), x(40), y(40) - 12, RpTheme.TEXT_SECONDARY, false);
        ItemStack hover = ItemStack.EMPTY;
        boolean empty = true;
        for (int i = 0; i <= 40; i++) {
            int x = x(i), y = y(i), slot = slot(i);
            ItemStack item = stack(slot);
            boolean picked = selected == slot, hot = hit(i, mx, my) && !item.isEmpty();
            int border = picked || focus == i ? RpTheme.PANEL_BORDER_BRIGHT : RpTheme.PANEL_BORDER;
            int bg = picked ? RpTheme.ACCENT_FILL : hot ? RpTheme.SURFACE_CONTROL_HOVER : RpTheme.SURFACE_CONTROL;
            RpRoundRect.outlined(g, x, y, x + cell - 1, y + cell - 1, 4, border, bg);
            if (focus == i) g.fill(x + 3, y + cell - 3, x + cell - 4, y + cell - 1, border);
            if (item.isEmpty()) continue;
            empty = false;
            int offset = (cell - 16) / 2;
            g.renderItem(item, x + offset, y + offset);
            g.renderItemDecorations(font, item, x + offset, y + offset);
            if (hot) hover = item;
        }
        String status = selected >= 0
                ? snapshot.getHoverName().getString() + " × " + snapshot.getCount()
                : label(changed ? "changed" : empty ? "empty" : "choose").getString();
        g.drawString(font, RpTheme.clip(font, status, right - left), left, buttons - 14, RpTheme.TEXT_PRIMARY, false);
        for (int i = CANCEL; i <= CONFIRM; i++) {
            boolean enabled = i == CANCEL || selected >= 0;
            String text = (i == CANCEL ? Component.translatable("gui.cancel") : label("confirm")).getString();
            RpButton.draw(
                    g,
                    x(i),
                    buttons,
                    x(i) + 4 * cell,
                    buttons + cell,
                    text,
                    RpTheme.PANEL_BORDER,
                    i == CONFIRM && enabled,
                    enabled && (hit(i, mx, my) || focus == i));
            if (focus == i)
                g.fill(
                        x(i) + 5,
                        buttons + cell - 4,
                        x(i) + 4 * cell - 5,
                        buttons + cell - 2,
                        RpTheme.PANEL_BORDER_BRIGHT);
        }
        if (!hover.isEmpty()) g.renderTooltip(font, hover, mx, my);
        g.pose().popPose();
    }

    private void activate(int index) {
        validate();
        if (index == CANCEL) close();
        else if (index == CONFIRM) {
            if (selected < 0) return;
            int source = selected;
            IntConsumer accept = callback;
            close();
            accept.accept(source);
        } else if (index >= 0 && !stack(slot(index)).isEmpty()) {
            selected = slot(index);
            snapshot = stack(selected).copy();
            changed = false;
        }
    }

    public boolean click(double x, double y, int button) {
        if (!active()) return false;
        if (button == 0 && cell > 0) {
            focus = -1;
            for (int i = 0; i <= CONFIRM; i++) {
                if (hit(i, x, y)) {
                    activate(i);
                    break;
                }
            }
        }
        return true;
    }

    public boolean keyPressed(int key) {
        if (!active()) return false;
        if (key == GLFW.GLFW_KEY_ESCAPE) close();
        else if (key == GLFW.GLFW_KEY_TAB) {
            int step = net.minecraft.client.gui.screens.Screen.hasShiftDown() ? -1 : 1;
            if (focus < 0 && step < 0) focus = 0;
            do {
                focus = Math.floorMod(focus + step, CONFIRM + 1);
            } while (focus < CANCEL ? stack(slot(focus)).isEmpty() : focus == CONFIRM && selected < 0);
        } else if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_SPACE) {
            activate(focus < 0 ? CONFIRM : focus);
        }
        return true;
    }
}
