/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

import com.ccnrcom.rp.network.RpChannels;
import com.ccnrcom.rp.network.RpPackets;
import com.ccnrcom.rp.profession.ArmoryCategory;
import com.ccnrcom.rp.profession.FirearmPolicy;
import com.ccnrcom.rp.profession.GunCatalog;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 武器库按职业维护。背包物品及其 NBT 只由服务端采集，筛选只改变本地列表。 */
public final class ArmoryAdminScreen extends Screen {
    private final InventoryPicker picker = new InventoryPicker();
    private static final String[] WITH_WEAPONS = {
        "all", "weapon", "armor", "supply", "tool", "checklist", "activity", "snack", "medical"
    };
    private static final String[] WITHOUT_WEAPONS = {
        "all", "tool", "armor", "supply", "checklist", "activity", "snack", "medical"
    };
    private String[] categories = ClientCharacterState.weaponDistributionEnabled() ? WITH_WEAPONS : WITHOUT_WEAPONS;
    private static final int ROW_H = 29;
    private final Screen parent;
    private final String professionId;
    private final List<JsonObject> rows = new ArrayList<>();
    private JsonArray source;
    private int filter;
    private int category = 1;
    private RpEditBox nameBox;
    private RpEditBox slotBox;
    private RpButton categoryButton;
    private RpButton gunButton;
    private int left, right, top, bottom, listTop, visible, scroll;
    private String notice = "";
    private long noticeUntil;
    private String confirmEntryId = "";
    private String confirmEntryName = "";

    public ArmoryAdminScreen(Screen parent, String professionId) {
        super(label("title"));
        this.parent = parent;
        this.professionId = professionId;
    }

    private static Component label(String key, Object... args) {
        return Component.translatable("ccnr_rp.gui.admin.armory." + key, args);
    }

    private static Component categoryName(String key) {
        return Component.translatable("ccnr_rp.armory." + key);
    }

    @Override
    protected void init() {
        int w = Math.min(640, width - 16);
        int h = Math.min(408, height - 16);
        left = (width - w) / 2 + 12;
        right = left + w - 24;
        top = (height - h) / 2;
        bottom = top + h;
        listTop = top + 84;
        visible = Math.max(1, (bottom - 96 - listTop) / ROW_H);
        String oldName = nameBox == null ? "" : nameBox.getValue();
        String oldSlot = slotBox == null ? "0" : slotBox.getValue();
        int y = bottom - 43;
        int span = right - left;
        int captureW = Math.min(112, span / 4);
        int categoryW = Math.min(96, span / 5);
        int slotW = 48;
        int nameW = span - slotW - categoryW - captureW - 15;
        int slotX = left + nameW + 5;
        int categoryX = slotX + slotW + 5;
        nameBox = addRenderableWidget(new RpEditBox(font, left, y, nameW, 21, label("name")));
        nameBox.setMaxLength(64);
        nameBox.setValue(oldName);
        slotBox = addRenderableWidget(new RpEditBox(font, slotX, y, slotW, 21, InventoryPicker.label("destination")));
        slotBox.setMaxLength(2);
        slotBox.setFilter(text -> text.matches("[0-9]{0,2}"));
        slotBox.setValue(oldSlot);
        categoryButton = addRenderableWidget(RpButton.secondary(
                categoryX,
                y,
                categoryW,
                21,
                categoryName(categories[category]),
                b -> chooseCategory(category % (categories.length - 1) + 1)));
        categoryButton.setTooltip(Tooltip.create(label("category_hint")));
        addRenderableWidget(
                RpButton.primary(right - captureW, y, captureW, 21, InventoryPicker.label("add"), b -> capture()));
        gunButton =
                addRenderableWidget(RpButton.primary(right - 133, top + 7, 80, 20, GunAdminScreen.label("title"), b -> {
                    if (gunsAllowed()) Minecraft.getInstance().setScreen(new GunAdminScreen(this, professionId));
                }));
        addRenderableWidget(RpButton.secondary(
                right - 48, top + 7, 48, 20, Component.translatable("ccnr_rp.gui.admin.field.close"), b -> onClose()));
        updateList();
    }

    private void chooseCategory(int next) {
        category = next;
        categoryButton.setMessage(categoryName(categories[next]));
        if (filter != 0 && filter != category) {
            filter = category;
            scroll = 0;
            filterRows();
        }
    }

    private void setFilter(int next) {
        filter = next;
        scroll = 0;
        if (next != 0) chooseCategory(next);
        filterRows();
    }

    private JsonObject profession() {
        for (JsonObject p : ClientCharacterState.professions()) {
            if (professionId.equals(str(p, "id"))) return p;
        }
        return null;
    }

    private static String str(JsonObject obj, String key) {
        return obj != null && obj.has(key) && obj.get(key).isJsonPrimitive()
                ? obj.get(key).getAsString()
                : "";
    }

    private void updateList() {
        var next = ClientCharacterState.weaponDistributionEnabled() ? WITH_WEAPONS : WITHOUT_WEAPONS;
        if (categories != next) {
            categories = next;
            filter = scroll = 0;
            category = 1;
            categoryButton.setMessage(categoryName(categories[category]));
            picker.close();
            filterRows();
        }
        JsonObject role = profession();
        gunButton.visible = gunButton.active = gunsAllowed();
        JsonArray current =
                role != null && role.has("armory") && role.get("armory").isJsonArray()
                        ? role.getAsJsonArray("armory")
                        : null;
        if (source != current) {
            source = current;
            filterRows();
        }
        scroll = Math.min(scroll, Math.max(0, rows.size() - visible));
    }

    private boolean gunsAllowed() {
        return ClientCharacterState.weaponDistributionEnabled()
                && ClientCharacterState.isAdmin()
                && FirearmPolicy.allowed(str(profession(), "factionId"));
    }

    private void filterRows() {
        rows.clear();
        if (source == null) return;
        for (var value : source) {
            if (!value.isJsonObject()) continue;
            JsonObject e = value.getAsJsonObject();
            if (!ClientCharacterState.weaponDistributionEnabled() && "weapon".equals(ArmoryCategory.of(e))) continue;
            if (filter == 0 || categories[filter].equals(ArmoryCategory.of(e))) rows.add(e);
        }
    }

    @Override
    public void tick() {
        if (!ClientCharacterState.isAdmin()) {
            Minecraft.getInstance().setScreen(null);
            return;
        }
        updateList();
        nameBox.tick();
        slotBox.tick();
    }

    private void notifyUser(String key) {
        notice = label(key).getString();
        noticeUntil = System.currentTimeMillis() + 2200;
    }

    private void capture() {
        if (profession() == null) {
            notifyUser("unavailable");
            return;
        }
        int slot = slotBox.getValue().isEmpty() ? -1 : Integer.parseInt(slotBox.getValue());
        if (slot < 0 || slot > 40) {
            notifyUser("slot_invalid");
            return;
        }
        picker.open(sourceSlot -> capture(slot, sourceSlot));
    }

    private void capture(int slot, int sourceSlot) {
        if (!ClientCharacterState.isAdmin() || profession() == null) {
            notifyUser("unavailable");
            return;
        }
        String expectedItem = InventoryPicker.itemId(sourceSlot);
        if (expectedItem.isEmpty()) {
            notice = InventoryPicker.label("changed").getString();
            noticeUntil = System.currentTimeMillis() + 2200;
            return;
        }
        if (GunCatalog.reserved(expectedItem)) {
            notice = GunAdminScreen.label(gunsAllowed() ? "reserved" : "denied").getString();
            noticeUntil = System.currentTimeMillis() + 3200;
            return;
        }
        RpChannels.sendToServer(new RpPackets.ArmoryEditC2S(
                professionId, "", slot, nameBox.getValue().trim(), categories[category], sourceSlot, expectedItem));
        notifyUser("sent");
    }

    private int tabX(int i) {
        return left + (right - left + 4) * i / 5;
    }

    private void text(GuiGraphics g, String value, int x, int y, int end, int color) {
        if (end - x >= 8) g.drawString(font, RpTheme.clip(font, value, end - x), x, y, color, false);
    }

    private static boolean inside(double x, double y, int x1, int y1, int x2, int y2) {
        return x >= x1 && x < x2 && y >= y1 && y < y2;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        g.fill(0, 0, width, height, RpTheme.SURFACE_SCREEN);
        RpTheme.terminalPanel(g, left - 12, top, right + 12, bottom, RpTheme.RADIUS_LARGE);
        String name = str(profession(), "name");
        String heading = title.getString() + "   /   " + (name.isBlank() ? professionId : name);
        text(g, heading, left, top + 13, right - (gunButton.visible ? 140 : 55), RpTheme.TEXT_PRIMARY);
        for (int i = 0; i < categories.length; i++) {
            int x1 = tabX(i % 5), x2 = tabX(i % 5 + 1) - 4;
            int ty = top + 33 + (i / 5) * 23;
            boolean hot = inside(mx, my, x1, ty, x2, ty + 21);
            RpButton.draw(
                    g,
                    x1,
                    ty,
                    x2,
                    ty + 21,
                    categoryName(categories[i]).getString(),
                    RpTheme.PANEL_BORDER,
                    filter == i,
                    hot);
        }
        if (rows.isEmpty()) {
            text(
                    g,
                    label(profession() == null ? "unavailable" : "empty").getString(),
                    left + 8,
                    listTop + 9,
                    right - 8,
                    RpTheme.TEXT_SECONDARY);
        }
        for (int index = 0; index < visible && index + scroll < rows.size(); index++) {
            JsonObject e = rows.get(index + scroll);
            int y = listTop + index * ROW_H;
            int end = right - 66;
            boolean hot = inside(mx, my, end, y + 3, right - 14, y + 23);
            RpRoundRect.fill(
                    g,
                    left,
                    y,
                    right - 8,
                    y + ROW_H - 3,
                    RpTheme.RADIUS_MEDIUM,
                    inside(mx, my, left, y, right - 8, y + ROW_H - 3) ? RpTheme.PANEL_BG_ALT : RpTheme.PANEL_BG_EVEN);
            String categoryLabel = categoryName(ArmoryCategory.of(e)).getString();
            int labelX = end - font.width(categoryLabel) - 10;
            String itemName = str(e, "name").isBlank() ? str(e, "item") : str(e, "name");
            text(g, itemName, left + 8, y + 3, labelX - 6, RpTheme.TEXT_PRIMARY);
            text(g, categoryLabel, labelX, y + 3, end - 4, RpTheme.TEXT_SECONDARY);
            String detail = label("entry_detail", str(e, "slot"), str(e, "item"), str(e, "count"))
                    .getString();
            text(g, detail, left + 8, y + 14, end - 6, RpTheme.TEXT_SECONDARY);
            RpButton.draw(
                    g, end, y + 3, right - 14, y + 23, label("remove").getString(), RpTheme.PANEL_BORDER, false, hot);
        }
        if (rows.size() > visible) {
            RpScrollbar.draw(g, right - 5, listTop, listTop + ROW_H * visible - 3, rows.size(), visible, scroll);
        }
        text(g, InventoryPicker.label("hint").getString(), left, bottom - 92, right, RpTheme.TEXT_PRIMARY);
        text(g, label("slot_usage").getString(), left, bottom - 78, right, RpTheme.TEXT_SECONDARY);
        text(g, label("name").getString(), left, bottom - 57, slotBox.getX() - 5, RpTheme.TEXT_SECONDARY);
        text(
                g,
                InventoryPicker.label("destination").getString(),
                slotBox.getX(),
                bottom - 57,
                categoryButton.getX() - 5,
                RpTheme.TEXT_SECONDARY);
        text(
                g,
                label("category").getString(),
                categoryButton.getX(),
                bottom - 57,
                categoryButton.getX() + categoryButton.getWidth(),
                RpTheme.TEXT_SECONDARY);
        if (System.currentTimeMillis() < noticeUntil) text(g, notice, left, bottom - 15, right, RpTheme.TEXT_PRIMARY);
        super.render(g, picker.active() ? -1 : mx, picker.active() ? -1 : my, partial);
        if (!confirmEntryId.isBlank()) drawConfirmation(g, mx, my);
        picker.render(g, font, width, height, mx, my);
    }

    private void drawConfirmation(GuiGraphics g, int mx, int my) {
        RpTheme.modalScrim(g, width, height);
        int half = Math.min(170, (right - left) / 2 - 6);
        int x1 = width / 2 - half, x2 = width / 2 + half, y = height / 2 - 42;
        RpRoundRect.outlined(g, x1, y, x2, y + 84, RpTheme.RADIUS_LARGE, RpTheme.PANEL_BORDER, RpTheme.SURFACE_POPUP);
        text(g, label("confirm_title").getString(), x1 + 12, y + 12, x2 - 12, RpTheme.TEXT_PRIMARY);
        text(
                g,
                label("confirm_remove", confirmEntryName).getString(),
                x1 + 12,
                y + 31,
                x2 - 12,
                RpTheme.TEXT_SECONDARY);
        for (int i = 0; i < 2; i++) {
            int x = i == 0 ? x1 + 12 : x2 - 92;
            RpButton.draw(
                    g,
                    x,
                    y + 52,
                    x + 80,
                    y + 73,
                    label(i == 0 ? "confirm_no" : "confirm_yes").getString(),
                    RpTheme.PANEL_BORDER,
                    i == 1,
                    inside(mx, my, x, y + 52, x + 80, y + 73));
        }
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (!picker.active() && confirmEntryId.isBlank() && inside(mx, my, left, listTop, right, bottom - 96)) {
            scroll = Math.max(0, Math.min(scroll - (int) Math.signum(delta), Math.max(0, rows.size() - visible)));
        }
        return true;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (picker.click(mx, my, button)) return true;
        if (button != 0) return false;
        if (!confirmEntryId.isBlank()) {
            int half = Math.min(170, (right - left) / 2 - 6);
            int x1 = width / 2 - half, x2 = width / 2 + half, y = height / 2 - 42;
            if (inside(mx, my, x2 - 92, y + 52, x2 - 12, y + 73)) {
                RpChannels.sendToServer(new RpPackets.ArmoryEditC2S(professionId, confirmEntryId, 0, ""));
                notifyUser("sent");
                confirmEntryId = "";
            } else if (inside(mx, my, x1 + 12, y + 52, x1 + 92, y + 73)) {
                confirmEntryId = "";
            }
            return true;
        }
        for (int i = 0; i < categories.length; i++) {
            if (inside(mx, my, tabX(i % 5), top + 33 + i / 5 * 23, tabX(i % 5 + 1) - 4, top + 54 + i / 5 * 23)) {
                setFocused(null);
                setFilter(i);
                return true;
            }
        }
        for (int index = 0; index < visible && index + scroll < rows.size(); index++) {
            int y = listTop + index * ROW_H;
            if (inside(mx, my, right - 66, y + 3, right - 14, y + 23)) {
                JsonObject entry = rows.get(index + scroll);
                confirmEntryId = str(entry, "id");
                confirmEntryName = str(entry, "name");
                if (confirmEntryName.isBlank()) confirmEntryName = str(entry, "item");
                setFocused(null);
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (picker.keyPressed(key)) return true;
        if (confirmEntryId.isBlank()) return super.keyPressed(key, scan, mods);
        if (key == 256) confirmEntryId = "";
        return true;
    }

    @Override
    public boolean charTyped(char ch, int mods) {
        return picker.active() || !confirmEntryId.isBlank() || super.charTyped(ch, mods);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return picker.active() || super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
