/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

import com.ccnrcom.rp.network.RpChannels;
import com.ccnrcom.rp.network.RpPackets;
import com.ccnrcom.rp.profession.FirearmPolicy;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 按职业管理枪械。服务端从指定背包槽位采集物品、校验并保存。 */
final class GunAdminScreen extends Screen {
    private final InventoryPicker picker = new InventoryPicker();
    private static final int ROW = 30;
    private final Screen parent;
    private final String professionId;
    private final List<JsonObject> guns = new ArrayList<>();
    private final List<JsonObject> parts = new ArrayList<>();
    private JsonArray snapshot;
    private boolean shared = true;
    private String selected = "";
    private String roleName = "";
    private int left, split, right, top, bottom, listY, visible, gunScroll, partScroll;
    private RpEditBox name, ammo;
    private RpButton addPart, applyAmmo;
    private long noticeUntil;
    private String notice = "";
    private boolean pending;
    private Removal removal;

    private record Removal(String gunId, String partId, String name) {}

    GunAdminScreen(Screen parent, String professionId) {
        super(label("title"));
        this.parent = parent;
        this.professionId = professionId;
    }

    static Component label(String key, Object... args) {
        return Component.translatable("ccnr_rp.gui.gunadmin." + key, args);
    }

    private static Component common(String key) {
        return Component.translatable("ccnr_rp.gui.admin.armory." + key);
    }

    private static String val(JsonObject o, String key) {
        return o != null && o.has(key) && o.get(key).isJsonPrimitive()
                ? o.get(key).getAsString()
                : "";
    }

    private static String display(JsonObject o) {
        String n = val(o, "name");
        return n.isBlank() ? val(o, "id") : n;
    }

    private static JsonObject find(List<JsonObject> list, String id) {
        for (JsonObject o : list) if (id.equals(val(o, "id"))) return o;
        return null;
    }

    private static JsonArray array(JsonObject o, String key) {
        return o != null && o.has(key) && o.get(key).isJsonArray() ? o.getAsJsonArray(key) : null;
    }

    private static void copyRows(JsonArray arr, List<JsonObject> rows) {
        rows.clear();
        if (arr != null)
            for (var e : arr) {
                if (e.isJsonObject() && !val(e.getAsJsonObject(), "id").isBlank()) rows.add(e.getAsJsonObject());
            }
    }

    private JsonObject role() {
        for (var o : ClientCharacterState.professions()) if (professionId.equals(val(o, "id"))) return o;
        return null;
    }

    private boolean allowed(JsonObject job) {
        return job != null
                && com.ccnrcom.rp.config.CCNRRPConfig.WEAPON_DISTRIBUTION.get()
                && ClientCharacterState.isAdmin()
                && FirearmPolicy.allowed(val(job, "factionId"));
    }

    @Override
    protected void init() {
        int w = Math.min(654, width - 16), h = Math.min(420, height - 16);
        left = (width - w) / 2 + 10;
        right = left + w - 20;
        split = left + (right - left) * 45 / 100;
        top = (height - h) / 2;
        bottom = top + h;
        listY = top + 77;
        visible = Math.max(1, (bottom - 110 - listY) / ROW);
        addRenderableWidget(RpButton.secondary(
                right - 48, top + 7, 48, 20, Component.translatable("ccnr_rp.gui.console.back"), b -> onClose()));
        int btn = Math.min(112, (right - left) / 4);
        String oldName = name == null ? "" : name.getValue();
        name = addRenderableWidget(
                new RpEditBox(font, left, bottom - 43, right - left - 2 * btn - 10, 21, common("name")));
        name.setHint(common("name"));
        name.setMaxLength(64);
        name.setValue(oldName);
        addRenderableWidget(RpButton.secondary(
                right - 2 * btn - 5, bottom - 43, btn, 21, InventoryPicker.label("gun"), b -> pick("addGun")));
        addPart = addRenderableWidget(RpButton.secondary(
                right - btn, bottom - 43, btn, 21, InventoryPicker.label("part"), b -> pick("addAttachment")));
        String oldAmmo = ammo == null ? "" : ammo.getValue();
        ammo = addRenderableWidget(new RpEditBox(font, right - btn - 47, bottom - 94, 42, 21, label("ammo")));
        ammo.setMaxLength(3);
        ammo.setFilter(s -> s.matches("[0-9]{0,3}"));
        ammo.setValue(oldAmmo);
        applyAmmo = addRenderableWidget(
                RpButton.primary(right - btn, bottom - 94, btn, 21, label("apply"), b -> submit("ammo", "")));
        refresh();
        updateControls();
    }

    private void select(JsonObject row) {
        String id = val(row, "id");
        if (!selected.equals(id)) partScroll = 0;
        selected = id;
        copyRows(array(row, "attachments"), parts);
        ammo.setValue(val(row, "ammo").isEmpty() ? "0" : val(row, "ammo"));
        updateControls();
    }

    private void updateControls() {
        ammo.active = applyAmmo.active = addPart.active = !selected.isEmpty();
        gunScroll = Math.min(gunScroll, Math.max(0, guns.size() - visible));
        partScroll = Math.min(partScroll, Math.max(0, parts.size() - visible));
    }

    private void refresh() {
        JsonObject job = role();
        roleName = display(job);
        if (shared && job != null)
            for (var f : ClientCharacterState.factions())
                if (val(f, "id").equals(val(job, "factionId"))) roleName = display(f);
        JsonArray current = array(job, "guns");
        if (snapshot == current) return;
        if (current != null && current.equals(snapshot)) {
            snapshot = current;
            return;
        }
        snapshot = current;
        copyRows(current, guns);
        guns.removeIf(g -> shared != "faction".equals(val(g, "scope")));
        var currentGun = find(guns, selected);
        select(currentGun != null ? currentGun : guns.isEmpty() ? null : guns.get(0));
        if (removal != null
                && (!removal.gunId.equals(selected)
                        || (!removal.partId.isEmpty() && find(parts, removal.partId) == null))) {
            removal = null;
            message(label("stale"));
        } else if (pending) message(label("updated"));
        pending = false;
    }

    @Override
    public void tick() {
        if (!allowed(role())) {
            onClose();
            return;
        }
        refresh();
        name.tick();
        ammo.tick();
    }

    private void message(Component text) {
        notice = text.getString();
        noticeUntil = System.currentTimeMillis() + 2500;
    }

    private void pick(String action) {
        String target = selected;
        picker.open(slot -> submit(action, "", target, slot));
    }

    private void submit(String action, String partId) {
        submit(action, partId, selected, -1);
    }

    private void submit(String action, String partId, String target, int sourceSlot) {
        refresh();
        if (!allowed(role()) || minecraft.player == null) {
            onClose();
            return;
        }
        if (!action.equals("addGun") && (!target.equals(selected) || find(guns, selected) == null)) {
            message(label("stale"));
            return;
        }
        JsonObject payload = new JsonObject();
        payload.addProperty("professionId", professionId);
        payload.addProperty("scope", shared ? "faction" : "profession");
        payload.addProperty("factionId", val(role(), "factionId"));
        if (!action.equals("addGun")) payload.addProperty("gunId", selected);
        if (action.equals("addGun") || action.equals("addAttachment")) {
            String expectedItem = InventoryPicker.itemId(sourceSlot);
            if (expectedItem.isEmpty()) {
                message(InventoryPicker.label("changed"));
                return;
            }
            payload.addProperty("sourceSlot", sourceSlot);
            payload.addProperty("expectedItem", expectedItem);
            payload.addProperty("name", name.getValue().strip());
        } else if (action.equals("ammo")) {
            int count = ammo.getValue().isEmpty() ? -1 : Integer.parseInt(ammo.getValue());
            if (count < 0 || count > 256) {
                message(label("range"));
                return;
            }
            payload.addProperty("ammo", count);
        } else if (action.equals("delAttachment")) {
            if (find(parts, partId) == null) {
                message(label("stale"));
                return;
            }
            payload.addProperty("attachmentId", partId);
        }
        RpChannels.sendToServer(new RpPackets.ManagerCrudC2S("guns", action, payload.toString()));
        pending = true;
        message(common("sent"));
    }

    private void text(GuiGraphics g, String s, int x, int y, int end, int color) {
        if (end - x > 7) g.drawString(font, RpTheme.clip(font, s, end - x), x, y, color, false);
    }

    private static boolean inside(double x, double y, int a, int b, int c, int d) {
        return x >= a && x < c && y >= b && y < d;
    }

    private void drawRows(GuiGraphics g, int mx, int my, boolean isGun) {
        int x = isGun ? left : split + 6,
                end = (isGun ? split - 6 : right) - 7,
                offset = isGun ? gunScroll : partScroll;
        List<JsonObject> rows = isGun ? guns : parts;
        text(
                g,
                label(isGun ? "list" : "attachments").getString() + "  (" + rows.size() + ")",
                x + 2,
                listY - 15,
                end,
                RpTheme.TEXT_SECONDARY);
        if (rows.isEmpty())
            text(g, label(isGun ? "no_guns" : "no_parts").getString(), x + 2, listY + 8, end, RpTheme.TEXT_DIM);
        for (int i = 0; i < visible && i + offset < rows.size(); i++) {
            var row = rows.get(i + offset);
            int y = listY + i * ROW;
            boolean picked = isGun && selected.equals(val(row, "id"));
            boolean hot = inside(mx, my, x, y, end, y + ROW - 3);
            RpRoundRect.fill(
                    g,
                    x,
                    y,
                    end,
                    y + ROW - 3,
                    5,
                    picked ? RpTheme.ACCENT_FILL : hot ? RpTheme.PANEL_BG_ALT : RpTheme.PANEL_BG_EVEN);
            int ink = picked ? RpTheme.ACCENT_TEXT : RpTheme.TEXT_PRIMARY;
            int textEnd = isGun ? end - 5 : end - 46;
            text(g, display(row), x + 6, y + 4, textEnd, ink);
            String type = val(row, isGun ? "group" : "type");
            String detail = Component.translatableWithFallback("ccnr_rp.guns." + type, type)
                    .getString();
            if (isGun) detail += "  /  " + label("per_gun", val(row, "ammo")).getString();
            text(g, detail, x + 6, y + 15, textEnd, picked ? ink : RpTheme.TEXT_SECONDARY);
            if (!isGun)
                RpButton.draw(
                        g,
                        end - 42,
                        y + 4,
                        end - 3,
                        y + 23,
                        common("remove").getString(),
                        RpTheme.PANEL_BORDER,
                        false,
                        inside(mx, my, end - 42, y + 4, end - 3, y + 23));
        }
        if (rows.size() > visible)
            RpScrollbar.draw(g, end + 2, listY, listY + visible * ROW - 3, rows.size(), visible, offset);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        g.fill(0, 0, width, height, RpTheme.SURFACE_SCREEN);
        RpTheme.terminalPanel(g, left - 10, top, right + 10, bottom, RpTheme.RADIUS_LARGE);
        text(g, title.getString() + "  /  " + roleName, left, top + 13, right - 53, RpTheme.TEXT_PRIMARY);
        for (int i = 0; i < 2; i++) {
            int a = i == 0 ? left : split + 3, b = i == 0 ? split - 3 : right;
            RpButton.draw(
                    g,
                    a,
                    top + 31,
                    b,
                    top + 52,
                    (i == 0 ? label("faction") : label("profession")).getString(),
                    RpTheme.PANEL_BORDER,
                    (i == 0) == shared,
                    inside(mx, my, a, top + 31, b, top + 52));
        }
        drawRows(g, mx, my, true);
        drawRows(g, mx, my, false);
        var gun = find(guns, selected);
        if (gun != null) {
            int y = bottom - 94;
            RpButton.draw(
                    g,
                    left,
                    y,
                    left + 40,
                    y + 21,
                    common("remove").getString(),
                    RpTheme.PANEL_BORDER,
                    false,
                    inside(mx, my, left, y, left + 40, y + 21));
            int labelX = ammo.getX() - font.width(label("ammo")) - 6;
            text(g, display(gun), left + 45, y + 6, labelX - 4, RpTheme.TEXT_PRIMARY);
        }
        text(
                g,
                label("ammo").getString(),
                ammo.getX() - font.width(label("ammo")) - 6,
                bottom - 88,
                ammo.getX() - 2,
                RpTheme.TEXT_SECONDARY);
        text(g, InventoryPicker.label("hint").getString(), left, bottom - 61, right, RpTheme.TEXT_SECONDARY);
        if (System.currentTimeMillis() < noticeUntil) text(g, notice, left, bottom - 15, right, RpTheme.TEXT_PRIMARY);
        super.render(g, picker.active() ? -1 : mx, picker.active() ? -1 : my, partial);
        if (removal != null) {
            RpTheme.modalScrim(g, width, height);
            int x = width / 2 - Math.min(160, (right - left) / 2), x2 = width - x, y = height / 2 - 42;
            RpTheme.terminalPanel(g, x, y, x2, y + 84, 7);
            text(
                    g,
                    label(removal.partId.isEmpty() ? "confirm_gun" : "confirm_part")
                            .getString(),
                    x + 12,
                    y + 12,
                    x2 - 12,
                    RpTheme.TEXT_PRIMARY);
            text(g, removal.name, x + 12, y + 31, x2 - 12, RpTheme.TEXT_SECONDARY);
            for (int i = 0; i < 2; i++) {
                int a = i == 0 ? x + 12 : x2 - 92;
                RpButton.draw(
                        g,
                        a,
                        y + 52,
                        a + 80,
                        y + 73,
                        common(i == 0 ? "confirm_no" : "confirm_yes").getString(),
                        RpTheme.PANEL_BORDER,
                        i == 1,
                        inside(mx, my, a, y + 52, a + 80, y + 73));
            }
        }
        picker.render(g, font, width, height, mx, my);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (picker.click(mx, my, button)) return true;
        if (button != 0) return false;
        if (removal != null) {
            int x = width / 2 - Math.min(160, (right - left) / 2), x2 = width - x, y = height / 2 - 42;
            if (inside(mx, my, x + 12, y + 52, x + 92, y + 73)) removal = null;
            else if (inside(mx, my, x2 - 92, y + 52, x2 - 12, y + 73)) {
                var target = removal;
                removal = null;
                refresh();
                if (target.gunId.equals(selected))
                    submit(target.partId.isEmpty() ? "delGun" : "delAttachment", target.partId);
                else message(label("stale"));
            }
            return true;
        }
        if (inside(mx, my, left, top + 31, right, top + 52)) {
            setFocused(null);
            shared = mx < split;
            selected = "";
            pending = false;
            noticeUntil = 0;
            gunScroll = partScroll = 0;
            snapshot = null;
            name.setValue("");
            refresh();
            return true;
        }
        if (inside(mx, my, left, bottom - 94, left + 40, bottom - 73) && !selected.isEmpty()) {
            setFocused(null);
            removal = new Removal(selected, "", display(find(guns, selected)));
            return true;
        }
        for (int i = 0; i < visible; i++) {
            int y = listY + i * ROW;
            if (i + gunScroll < guns.size() && inside(mx, my, left, y, split - 13, y + ROW - 3)) {
                setFocused(null);
                select(guns.get(i + gunScroll));
                return true;
            }
            if (i + partScroll < parts.size() && inside(mx, my, right - 49, y + 4, right - 10, y + 23)) {
                var row = parts.get(i + partScroll);
                setFocused(null);
                removal = new Removal(selected, val(row, "id"), display(row));
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (picker.active() || removal != null || !inside(mx, my, left, listY, right, listY + visible * ROW))
            return true;
        int step = (int) Math.signum(delta);
        if (mx < split) gunScroll = Math.max(0, gunScroll - step);
        else partScroll = Math.max(0, partScroll - step);
        updateControls();
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (picker.keyPressed(key)) return true;
        if (removal == null) return super.keyPressed(key, scan, mods);
        if (key == 256) removal = null;
        return true;
    }

    @Override
    public boolean charTyped(char ch, int mods) {
        return picker.active() || removal != null || super.charTyped(ch, mods);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return picker.active() || super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        minecraft.setScreen(ClientCharacterState.isAdmin() ? parent : null);
    }
}
