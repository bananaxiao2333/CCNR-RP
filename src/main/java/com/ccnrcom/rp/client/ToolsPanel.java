/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

import com.ccnrcom.rp.profession.ArmoryCategory;
import com.ccnrcom.rp.profession.ItemStackCodec;
import com.ccnrcom.rp.profession.ProfessionJson;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Client-only draft editor. The parent owns the choices and deployment. */
final class ToolsPanel {
    private static final int GOLD = RpTheme.GOLD, TEXT = RpTheme.TEXT_PRIMARY, SUB = RpTheme.TEXT_SECONDARY;
    private static final int ROW = 42, CELL = 22;
    private final CharacterManagementScreen parent;
    private final Map<String, Tool> tools = new HashMap<>();
    private final Map<String, List<Tool>> tabs = new HashMap<>();
    private final Map<String, Integer> sources = new HashMap<>();
    private JsonObject role;
    private int left, top, width, bottom, columns, rows, inventoryTop, inventoryRows;
    private int tab, scroll, inventoryScroll;
    private Tool pressed, focused;
    private boolean fromGrid;
    private double pressX, pressY;
    private String notice = "";

    private record Tool(String id, int source, String name, ItemStack stack) {}

    ToolsPanel(CharacterManagementScreen parent) {
        this.parent = parent;
    }

    void reset() {
        role = null;
        tools.clear();
        tabs.clear();
        sources.clear();
        pressed = focused = null;
        tab = scroll = inventoryScroll = 0;
        notice = "";
    }

    private static String field(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
    }

    // ClientCharacterState replaces the profession objects on sync. Decode NBT once per snapshot.
    private void sync() {
        String id = parent.toolRole();
        JsonObject current = null;
        if (id != null && !id.isBlank()) {
            for (var p : ClientCharacterState.professions()) {
                if (id.equals(field(p, "id"))) {
                    current = p;
                    break;
                }
            }
        }
        if (current == role) return;
        reset();
        role = current;
        if (role == null || !role.has("armory") || !role.get("armory").isJsonArray()) return;
        for (var e : role.getAsJsonArray("armory")) {
            if (!e.isJsonObject()) continue;
            var o = e.getAsJsonObject();
            String key = field(o, "id");
            if (key.isBlank()) continue;
            try {
                var item = ProfessionJson.slotFromJson(o, "armory", new ArrayList<>());
                if (item == null || item.slot() < 0 || item.slot() > 35) continue;
                sources.put(key, item.slot());
                String category = ArmoryCategory.toolTab(ArmoryCategory.of(o), item.item());
                if (category.isEmpty()) continue;
                ItemStack stack = ItemStackCodec.toStack(item);
                if (stack.isEmpty()) continue;
                String name = field(o, "name");
                if (name.isBlank()) name = stack.getHoverName().getString();
                Tool tool = new Tool(key, item.slot(), name, stack);
                tools.put(key, tool);
                tabs.computeIfAbsent(category, unused -> new ArrayList<>()).add(tool);
            } catch (RuntimeException invalid) {
                // One malformed server entry must not prevent browsing the rest of the catalog.
            }
        }
    }

    private static String tr(String key) {
        return Component.translatable("ccnr_rp.tools." + key).getString();
    }

    private List<Tool> available() {
        return tabs.getOrDefault(ArmoryCategory.TOOLS.get(tab), List.of());
    }

    private List<Tool> selected(Map<Integer, String> choices) {
        List<Tool> list = new ArrayList<>();
        for (String id : choices.values()) {
            Tool tool = tools.get(id);
            if (tool != null) list.add(tool);
        }
        return list;
    }

    private static int maxScroll(int size, int cols, int lines) {
        return Math.max(0, (size + cols - 1) / cols - lines);
    }

    private static void center(GuiGraphics g, Font f, String value, int x, int y, int w, int color) {
        String label = RpTheme.clip(f, value, w - 2);
        g.drawString(f, label, x + (w - f.width(label)) / 2, y, color, false);
    }

    private static void cell(GuiGraphics g, int x, int y, int w, int h, boolean active, boolean hover) {
        RpRoundRect.fill(
                g,
                x,
                y,
                x + w - 2,
                y + h - 2,
                4f,
                active ? RpTheme.ROW_SEL : hover ? RpTheme.SURFACE_CONTROL_HOVER : RpTheme.SURFACE_CONTROL);
        if (active || hover)
            RpRoundRect.outlined(
                    g,
                    x,
                    y,
                    x + w - 2,
                    y + h - 2,
                    4f,
                    hover ? TEXT : GOLD,
                    active ? RpTheme.ROW_SEL : RpTheme.SURFACE_CONTROL_HOVER);
        if (active) g.fill(x, y + h - 4, x + w - 2, y + h - 2, GOLD);
    }

    private static void scrollbar(GuiGraphics g, int x, int y, int h, int offset, int max, int lines) {
        if (max <= 0) return;
        int thumb = Math.max(6, h * lines / (max + lines));
        int start = y + (h - thumb) * offset / max;
        g.fill(x, start, x + 2, start + thumb, GOLD);
    }

    private int index(double x, double y, int start, int w, int cols, int h, int lines) {
        if (x < left || x >= left + w || y < start || y >= start + h * lines) return -1;
        return (int) (y - start) / h * cols + ((int) (x - left) * cols + cols - 1) / w;
    }

    private int hotbar(double x, double y) {
        return index(x, y, bottom - 59, width, 9, 32, 1);
    }

    private boolean remove(double x, double y) {
        return index(x, y, bottom - 24, width, 1, 24, 1) == 0;
    }

    private boolean locked(int slot, Map<Integer, String> choices) {
        return parent.toolLocked(slot) || (choices.containsKey(slot) && !tools.containsKey(choices.get(slot)));
    }

    void render(GuiGraphics g, Font font, int l, int t, int r, int b, int mx, int my) {
        sync();
        left = l;
        top = t;
        bottom = b;
        width = r - l;
        columns = Math.max(1, (width - 4) / 48);
        inventoryRows = b - t >= 289 ? 2 : 1;
        inventoryTop = b - 78 - inventoryRows * CELL;
        rows = Math.max(1, (inventoryTop - 34 - (t + 42)) / ROW);
        g.drawString(font, tr("title"), l, t + 2, TEXT, false);
        if (role == null) {
            center(g, font, tr("role"), l, (t + b) / 2, width, SUB);
            return;
        }
        Map<Integer, String> choices = parent.toolChoices();
        List<Tool> grid = available(), inventory = selected(choices);
        if (focused != null && !choices.containsValue(focused.id)) focused = null;
        int max = maxScroll(grid.size(), columns, rows);
        int invMax = maxScroll(inventory.size(), 9, inventoryRows);
        scroll = Math.min(scroll, max);
        inventoryScroll = Math.min(inventoryScroll, invMax);
        int n = ArmoryCategory.TOOLS.size();
        int hoveredTab = index(mx, my, t + 15, width, n, 23, 1);
        for (int i = 0; i < n; i++) {
            int x = l + i * width / n, w = l + (i + 1) * width / n - x;
            cell(g, x, t + 15, w, 23, i == tab, hoveredTab == i);
            center(g, font, tr(ArmoryCategory.TOOLS.get(i)), x, t + 21, w - 2, i == tab ? TEXT : SUB);
        }
        Tool hover = null;
        for (int section = 0; section < 2; section++) {
            boolean catalog = section == 0;
            List<Tool> list = catalog ? grid : inventory;
            int cols = catalog ? columns : 9, lines = catalog ? rows : inventoryRows;
            int start = catalog ? t + 42 : inventoryTop, h = catalog ? ROW : CELL;
            int offset = catalog ? scroll : inventoryScroll;
            int hit = index(mx, my, start, width - 4, cols, h, lines);
            for (int i = 0; i < cols * lines && i + offset * cols < list.size(); i++) {
                Tool tool = list.get(i + offset * cols);
                int x = l + i % cols * (width - 4) / cols, y = start + i / cols * h;
                int w = l + (i % cols + 1) * (width - 4) / cols - x;
                if (hit == i) hover = tool;
                cell(g, x, y, w, h, catalog ? choices.containsValue(tool.id) : focused == tool, hit == i);
                g.renderItem(tool.stack, x + (w - 18) / 2, y + (catalog ? 5 : 2));
                if (catalog) center(g, font, tool.name, x, y + 26, w - 2, TEXT);
            }
            scrollbar(g, r - 2, start, lines * h - 2, offset, catalog ? max : invMax, lines);
        }
        if (grid.isEmpty()) center(g, font, tr("empty"), l, t + 42 + rows * ROW / 2 - 4, width, SUB);
        g.drawString(font, tr("inventory") + "  " + inventory.size(), l, inventoryTop - 30, TEXT, false);
        g.drawString(font, tr("hotbar"), l, b - 72, TEXT, false);
        int target = hotbar(mx, my);
        for (int i = 0; i < 9; i++) {
            int x = l + i * width / 9, w = l + (i + 1) * width / 9 - x;
            Tool tool = tools.get(choices.get(i));
            boolean busy = locked(i, choices);
            cell(g, x, b - 59, w, 32, focused != null && focused == tool, !busy && target == i);
            center(g, font, Integer.toString(i + 1), x, b - 57, w - 2, GOLD);
            if (busy) center(g, font, tr("locked"), x, b - 43, w - 2, SUB);
            else if (tool != null) {
                g.renderItem(tool.stack, x + (w - 18) / 2, b - 48);
                if (target == i) hover = tool;
            }
        }
        String hint = tr(focused == null ? "hint" : "move");
        if (hover != null) hint = hover.name + " ×" + hover.stack.getCount();
        if (!notice.isEmpty()) hint = tr(notice);
        g.drawString(font, RpTheme.clip(font, hint, width), l, inventoryTop - 15, SUB, false);
        cell(g, l, b - 24, width, 24, false, remove(mx, my) && (pressed != null || focused != null));
        center(g, font, tr(focused == null ? "remove" : "removeSelected"), l, b - 17, width - 2, SUB);
        if (pressed != null && dragging(mx, my)) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 250);
            g.renderItem(pressed.stack, mx - 8, my - 8);
            g.pose().popPose();
        }
    }

    private boolean dragging(double x, double y) {
        return Math.abs(x - pressX) >= 3 || Math.abs(y - pressY) >= 3;
    }

    boolean click(double x, double y) {
        sync();
        pressed = null;
        notice = "";
        if (role == null || x < left || x >= left + width || y < top || y >= bottom) return false;
        int category = index(x, y, top + 15, width, ArmoryCategory.TOOLS.size(), 23, 1);
        if (category >= 0) {
            tab = category;
            scroll = 0;
            focused = null;
            return true;
        }
        var choices = parent.toolChoices();
        int target = hotbar(x, y);
        int grid = index(x, y, top + 42, width - 4, columns, ROW, rows);
        int inv = index(x, y, inventoryTop, width - 4, 9, CELL, inventoryRows);
        fromGrid = grid >= 0;
        pressX = x;
        pressY = y;
        if (remove(x, y) && focused != null) {
            drop(focused, -1);
        } else if (target >= 0) {
            if (locked(target, choices)) notice = "busy";
            else if (focused != null) drop(focused, target);
            else pressed = tools.get(choices.get(target));
        } else if (grid >= 0 && grid + scroll * columns < available().size()) {
            pressed = available().get(grid + scroll * columns);
        } else if (inv >= 0) {
            var list = selected(choices);
            if (inv + inventoryScroll * 9 < list.size()) pressed = list.get(inv + inventoryScroll * 9);
        } else focused = null;
        return true;
    }

    boolean release(double x, double y) {
        sync();
        if (pressed == null) return false;
        Tool tool = pressed;
        pressed = null;
        boolean chosen = parent.toolChoices().containsValue(tool.id);
        int target = hotbar(x, y);
        if (!dragging(x, y)) {
            if (fromGrid) drop(tool, chosen ? -1 : -2);
            else focused = focused == tool ? null : tool;
        } else if (target >= 0) drop(tool, target);
        else if (remove(x, y) && chosen) drop(tool, -1);
        else if (index(x, y, inventoryTop, width - 4, 9, CELL, inventoryRows) >= 0) drop(tool, tool.source);
        return true;
    }

    // -1 removes a choice, -2 chooses its default destination. Only hotbar positions may be remapped.
    private void drop(Tool tool, int target) {
        Map<Integer, String> next = new TreeMap<>(parent.toolChoices());
        focused = null;
        if (target == -1) {
            if (next.values().remove(tool.id)) parent.applyTools(next);
            return;
        }
        int previous = -1;
        for (var entry : next.entrySet()) {
            if (sources.getOrDefault(entry.getValue(), -1) != tool.source) continue;
            if (!tools.containsKey(entry.getValue())) {
                notice = "conflict";
                return;
            }
            previous = entry.getKey();
            break;
        }
        if (previous >= 0) next.remove(previous);
        if (target == -2) {
            target = previous >= 0 ? previous : tool.source;
            if (next.containsKey(target) || (target < 9 && parent.toolLocked(target))) {
                target = 0;
                while (target < 9 && (next.containsKey(target) || parent.toolLocked(target))) target++;
                if (target == 9) {
                    notice = "busy";
                    return;
                }
            }
        }
        if ((target < 9 && locked(target, next)) || (target >= 9 && target != tool.source)) {
            notice = "busy";
            return;
        }
        Tool displaced = tools.get(next.get(target));
        if (displaced != null) {
            int back = previous >= 0 && previous < 9 ? previous : displaced.source;
            if (back == target || next.containsKey(back) || (back < 9 && parent.toolLocked(back))) {
                notice = "busy";
                return;
            }
            next.put(back, displaced.id);
        }
        next.put(target, tool.id);
        parent.applyTools(next);
    }

    boolean wheel(double x, double y, double delta) {
        if (role == null || x < left || x >= left + width || delta == 0) return false;
        int step = delta > 0 ? -1 : 1;
        if (y >= top + 42 && y < inventoryTop - 32) {
            scroll = Math.max(0, Math.min(scroll + step, maxScroll(available().size(), columns, rows)));
        } else if (y >= inventoryTop && y < inventoryTop + inventoryRows * CELL) {
            int max = maxScroll(selected(parent.toolChoices()).size(), 9, inventoryRows);
            inventoryScroll = Math.max(0, Math.min(inventoryScroll + step, max));
        } else return false;
        return true;
    }
}
