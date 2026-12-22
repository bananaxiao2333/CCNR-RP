/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

import com.ccnrcom.rp.profession.DirectorArsenal;
import com.ccnrcom.rp.profession.FirearmPolicy;
import com.ccnrcom.rp.profession.ItemStackCodec;
import com.ccnrcom.rp.profession.TaczGear;
import com.ccnrcom.rp.profession.Wardrobe;
import com.google.gson.JsonObject;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** 部署终端的枪械选择。预览在本地构建，部署只提交编号。 */
final class GunSelection {
    private static final Set<String> PRIMARY = Set.of("rifle", "smg", "shotgun", "sniper", "heavy");
    private static final int ROW = 36;

    private final class Slot {
        List<JsonObject> catalog = List.of();
        JsonObject gun;
        List<JsonObject> parts = List.of();
        final Map<String, String> choices = new LinkedHashMap<>();

        void select(JsonObject next) {
            if (gun == next) return;
            if (gun == null || next == null || !field(gun, "id").equals(field(next, "id"))) choices.clear();
            gun = next;
            parts = objects(next, "attachments");
            if (next != null && DirectorArsenal.allowed(currentRole)) {
                var configured = new java.util.HashSet<String>();
                for (var part : parts) configured.add(field(part, "model"));
                var merged = new ArrayList<>(parts);
                for (var part : DirectorArsenal.parts(currentRole, sample(next)))
                    if (!configured.contains(field(part, "model"))) merged.add(part);
                parts = merged;
            }
            choices.entrySet().removeIf(choice -> parts.stream()
                    .noneMatch(part -> field(part, "type").equals(choice.getKey())
                            && field(part, "id").equals(choice.getValue())));
        }

        void sync(List<JsonObject> all, int slot) {
            catalog = all.stream().filter(o -> matches(o, slot)).toList();
            if (gun != null) {
                String id = field(gun, "id");
                select(catalog.stream()
                        .filter(o -> id.equals(field(o, "id")))
                        .findFirst()
                        .orElse(null));
            }
        }
    }

    private final Slot[] slots = {new Slot(), new Slot()};
    private JsonObject currentRole;
    private final int[] start = new int[2];
    private final int[] cursor = new int[2];
    private int editing = -1;
    private int focus;
    private boolean keyboard;
    private boolean enabled;
    private int left, right, top, bottom, middle, capacity;

    private static String field(JsonObject o, String key) {
        return o != null && o.has(key) && o.get(key).isJsonPrimitive()
                ? o.get(key).getAsString()
                : "";
    }

    private static List<JsonObject> objects(JsonObject root, String key) {
        if (root == null || !root.has(key) || !root.get(key).isJsonArray()) return List.of();
        List<JsonObject> out = new ArrayList<>();
        for (var el : root.getAsJsonArray(key)) {
            if (el.isJsonObject() && !field(el.getAsJsonObject(), "id").isBlank()) out.add(el.getAsJsonObject());
        }
        return out;
    }

    private static boolean matches(JsonObject gun, int slot) {
        String group = field(gun, "group");
        return Integer.toString(slot).equals(field(gun, "slot"))
                && (slot == 0 ? PRIMARY.contains(group) : "pistol".equals(group));
    }

    void sync(JsonObject role, RolePanelLayout layout) {
        boolean wasEnabled = enabled;
        enabled = ClientCharacterState.weaponDistributionEnabled()
                && role != null
                && FirearmPolicy.allowed(field(role, "factionId"));
        if (!enabled) clear();
        // 同一界面的布局变化复用职业快照，切换职业或收到新快照时重建。
        if (currentRole != role || wasEnabled != enabled) {
            currentRole = role;
            icons.clear();
            var all = new ArrayList<JsonObject>();
            if (enabled) {
                all.addAll(objects(role, "guns"));
                if (DirectorArsenal.allowed(role)) {
                    var configured = new java.util.HashSet<String>();
                    for (var entry : all) {
                        var stack = sample(entry);
                        if (TaczGear.gun(stack)) configured.add(stack.getTag().getString("GunId"));
                    }
                    for (var entry : DirectorArsenal.guns(role))
                        if (!configured.contains(field(entry, "model"))) all.add(entry);
                }
            }
            for (int i = 0; i < slots.length; i++) slots[i].sync(all, i);
        }
        left = layout.x();
        right = left + layout.width();
        top = layout.y();
        bottom = top + layout.height();
        middle = left + (right - left) * 28 / 100;
        capacity = (bottom - top - 108) / ROW;
        if (isOpen()) {
            refreshModel();
            clampList();
        }
    }

    boolean enabled() {
        return enabled;
    }

    boolean isOpen() {
        return editing >= 0;
    }

    int count() {
        return (slots[0].gun == null ? 0 : 1) + (slots[1].gun == null ? 0 : 1);
    }

    void clear() {
        editing = -1;
        for (var s : slots) s.select(null);
    }

    boolean occupied(int slot) {
        return slot >= 0 && slot < 2 && slots[slot].gun != null;
    }

    void removeAt(int slot) {
        if (slot >= 0 && slot < slots.length) slots[slot].select(null);
    }

    void load(JsonObject data) {
        if (!enabled || data == null) return;
        for (var s : slots)
            for (var candidate : s.catalog) {
                String id = field(candidate, "id");
                if (!data.has(id) || !data.get(id).isJsonArray()) continue;
                s.select(candidate);
                s.choices.clear();
                for (var part : s.parts)
                    if (data.getAsJsonArray(id).contains(part.get("id")))
                        s.choices.put(field(part, "type"), field(part, "id"));
                break;
            }
    }

    void addPreview(List<JsonObject> items) {
        for (var s : slots) if (s.gun != null) items.add(s.gun);
    }

    Map<String, List<String>> payload() {
        var result = new LinkedHashMap<String, List<String>>();
        for (var s : slots) if (s.gun != null) result.put(field(s.gun, "id"), List.copyOf(s.choices.values()));
        return result;
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("ccnr_rp.gui.guns." + key, args).getString();
    }

    private static String label(int slot) {
        return tr(slot == 0 ? "primary" : "secondary");
    }

    private static String name(JsonObject o) {
        String n = field(o, "name");
        return n.isBlank() ? field(o, "id") : n;
    }

    private static boolean hit(int[] b, double x, double y) {
        return x >= b[0] && x < b[2] && y >= b[1] && y < b[3];
    }

    void drawSlot(GuiGraphics g, Font font, int slot, int[] rect, boolean occupied, int mx, int my) {
        Slot s = slots[slot];
        String value = s.gun == null ? tr(occupied ? "occupied" : "empty") : name(s.gun);
        String prefix = label(slot);
        int x = rect[0], y = rect[1], end = rect[2];
        boolean hot = hit(rect, mx, my);
        RpRoundRect.outlined(
                g,
                x,
                y,
                end,
                rect[3],
                4,
                hot ? RpTheme.TEXT_PRIMARY : RpTheme.PANEL_BORDER,
                hot ? RpTheme.PANEL_BG_ALT : RpTheme.SURFACE_CONTROL);
        int baseline = (rect[1] + rect[3] - font.lineHeight) / 2;
        int split = Math.min(x + font.width(prefix) + 14, x + (end - x) / 2);
        g.drawString(font, RpTheme.clip(font, prefix, split - x - 10), x + 6, baseline, RpTheme.TEXT_SECONDARY, false);
        g.drawString(font, RpTheme.clip(font, value, end - split - 16), split, baseline, RpTheme.TEXT_PRIMARY, false);
        g.drawString(font, ">", end - 11, baseline, RpTheme.TEXT_SECONDARY, false);
    }

    private static final List<String> GROUPS = List.of("rifle", "smg", "shotgun", "sniper", "heavy");
    private static final int BASE = RpTheme.SURFACE_SCREEN,
            PANEL = RpTheme.SURFACE_CONTROL,
            HOVER = RpTheme.SURFACE_CONTROL_HOVER,
            ACCENT = RpTheme.GOLD,
            INK = RpTheme.TEXT_PRIMARY,
            MUTED = RpTheme.TEXT_SECONDARY;
    private String group = "rifle", socket = "";
    private boolean modding, dragging;
    private float yaw, pitch, zoom;
    private List<String> sockets = List.of();
    private ItemStack model = ItemStack.EMPTY;
    private GunBounds bounds;
    private JsonObject display;
    private final Map<String, ItemStack> icons = new LinkedHashMap<>();

    private static String typeLabel(String name) {
        return Component.translatableWithFallback("ccnr_rp.guns." + name, name).getString();
    }

    private List<String> tabs() {
        return modding ? sockets : editing == 0 ? GROUPS : List.of("pistol");
    }

    private String activeTab() {
        return modding ? socket : group;
    }

    private List<JsonObject> rowSource, filteredRows;
    private String rowTab;

    private List<JsonObject> rows() {
        var s = slots[editing];
        var source = modding ? s.parts : s.catalog;
        if (rowSource != source || !activeTab().equals(rowTab)) {
            rowSource = source;
            rowTab = activeTab();
            filteredRows = source.stream()
                    .filter(e -> field(e, modding ? "type" : "group").equals(rowTab))
                    .toList();
        }
        return filteredRows;
    }

    private void clampList() {
        int n = rows().size();
        start[0] = Math.max(0, Math.min(start[0], n - capacity));
        cursor[0] = Math.max(start[0], Math.min(cursor[0], Math.min(n - 1, start[0] + capacity - 1)));
    }

    void open(int slot) {
        if (!enabled) return;
        editing = slot;
        modding = dragging = keyboard = false;
        icons.clear();
        Slot s = slots[slot];
        group = s.gun != null
                ? field(s.gun, "group")
                : s.catalog.isEmpty() ? (slot == 0 ? "rifle" : "pistol") : field(s.catalog.get(0), "group");
        start[0] = cursor[0] = 0;
        resetView();
        refreshModel();
    }

    private void resetView() {
        yaw = -12;
        pitch = 7;
        zoom = 1;
        dragging = false;
    }

    private ItemStack sample(JsonObject obj) {
        return icons.computeIfAbsent(field(obj, "id"), k -> {
            try {
                if (obj.has("nbt")) return ItemStack.of(ItemStackCodec.decodeNbt(field(obj, "nbt")));
                var it = Wardrobe.stack(field(obj, "item"));
                if (!it.isEmpty()) it.getOrCreateTag().putString("AttachmentId", field(obj, "model"));
                return it;
            } catch (RuntimeException bad) {
                return ItemStack.EMPTY;
            }
        });
    }

    private static final class NativeSlots {
        static List<String> read(ItemStack stack) {
            var gun = com.tacz.guns.api.item.IGun.getIGunOrNull(stack);
            List<String> result = new ArrayList<>();
            if (gun != null && !gun.hasAttachmentLock(stack))
                for (var type : com.tacz.guns.api.item.attachment.AttachmentType.values()) {
                    if (type != com.tacz.guns.api.item.attachment.AttachmentType.NONE
                            && gun.allowAttachmentType(stack, type))
                        result.add(type.name().toLowerCase(java.util.Locale.ROOT));
                }
            return result;
        }
    }

    private void refreshModel() {
        Slot slot = slots[editing];
        display = slot.gun;
        if (!modding && (display == null || !group.equals(field(display, "group"))))
            display = rows().stream().findFirst().orElse(null);
        bounds = null;
        model = ItemStack.EMPTY;
        sockets = List.of();
        if (display == null) {
            modding = false;
            return;
        }
        var gun = sample(display);
        if (!TaczGear.gun(gun)) return;
        try {
            var parts = new ArrayList<ItemStack>();
            if (display == slot.gun)
                for (var part : slot.parts) if (slot.choices.containsValue(field(part, "id"))) parts.add(sample(part));
            model = TaczGear.assemble(gun, parts);
            sockets = NativeSlots.read(model);
            if (!sockets.contains(socket)) socket = sockets.isEmpty() ? "" : sockets.get(0);
        } catch (RuntimeException bad) {
            model = gun;
        }
    }

    private int[] rowRect(int column, int visibleRow) {
        int y = top + 62 + visibleRow * ROW;
        return new int[] {left + 10, y, middle - 10, y + ROW - 3};
    }

    private int[] adminRect() {
        return new int[] {left + 10, top + 36, middle - 10, top + 58};
    }

    boolean manage(double x, double y) {
        return enabled && ClientCharacterState.isAdmin() && !modding && hit(adminRect(), x, y);
    }

    private int[] buttonRect(int index) {
        int w = Math.min(108, (right - middle - 32) / 3);
        int x = index == 0 ? left + 12 : right - 12 - w - (index == 1 ? w + 7 : 0);
        if (index == 3) return new int[] {right - 79, top + 43, right - 12, top + 64};
        return new int[] {x, bottom - 36, x + w, bottom - 11};
    }

    private int[] tabRect(int i) {
        int w = Math.min(112, (right - left - 22) / Math.max(1, tabs().size()));
        int x = left + 11 + i * w;
        return new int[] {x, top + 6, x + w - 3, top + 31};
    }

    private void tab(int i) {
        if (modding) socket = tabs().get(i);
        else group = tabs().get(i);
        start[0] = cursor[0] = 0;
        refreshModel();
    }

    private void select(int i, Map<Integer, String> ordinary) {
        var list = rows();
        if (i < 0 || i >= list.size()) return;
        var s = slots[editing];
        var item = list.get(i);
        cursor[0] = i;
        if (!modding) {
            s.select(item);
            ordinary.remove(editing);
            resetView();
        } else if (!s.choices.remove(socket, field(item, "id"))) s.choices.put(socket, field(item, "id"));
        refreshModel();
    }

    private void finish() {
        dragging = false;
        if (modding) {
            modding = false;
            start[0] = cursor[0] = 0;
            refreshModel();
        } else editing = -1;
    }

    boolean press(double x, double y) {
        dragging = x >= middle && x < right && y >= top + 65 && y < bottom - 46;
        return true;
    }

    boolean drag(double dx, double dy) {
        if (!dragging) return false;
        yaw = net.minecraft.util.Mth.wrapDegrees(yaw - (float) dx * 280 / (right - middle));
        pitch = net.minecraft.util.Mth.clamp(pitch - (float) dy * 140 / (bottom - top), -85, 85);
        return true;
    }

    void release() {
        dragging = false;
    }

    void click(double x, double y, Map<Integer, String> ordinary) {
        keyboard = false;
        Slot s = slots[editing];
        for (int i = 0; i < tabs().size(); i++)
            if (hit(tabRect(i), x, y)) {
                tab(i);
                return;
            }
        for (int i = 0; i < capacity; i++)
            if (hit(rowRect(0, i), x, y)) {
                select(start[0] + i, ordinary);
                return;
            }
        if (hit(buttonRect(3), x, y)) {
            resetView();
            return;
        }
        if (hit(buttonRect(0), x, y)) {
            if (modding) s.choices.clear();
            else s.select(null);
            refreshModel();
            return;
        }
        if (hit(buttonRect(1), x, y)) {
            if (modding) {
                s.choices.remove(socket);
                refreshModel();
            } else if (display != null && !sockets.isEmpty()) {
                s.select(display);
                ordinary.remove(editing);
                modding = true;
                socket = sockets.stream()
                        .filter(t -> s.parts.stream().anyMatch(a -> t.equals(field(a, "type"))))
                        .findFirst()
                        .orElse(sockets.get(0));
                start[0] = cursor[0] = 0;
                refreshModel();
            }
            return;
        }
        if (hit(buttonRect(2), x, y)) finish();
    }

    void wheel(double x, double y, double delta) {
        if (x < middle) {
            start[0] -= (int) Math.signum(delta);
            clampList();
        } else zoom = net.minecraft.util.Mth.clamp(zoom + (float) delta * .09f, .45f, 2.5f);
    }

    void key(int key, Map<Integer, String> ordinary) {
        keyboard = true;
        switch (key) {
            case 256 -> finish();
            case 265, 264 -> {
                cursor[0] += key == 265 ? -1 : 1;
                start[0] = Math.min(cursor[0], Math.max(start[0], cursor[0] - capacity + 1));
                clampList();
            }
            case 262, 263, 258 -> {
                var list = tabs();
                if (!list.isEmpty()) tab(Math.floorMod(list.indexOf(activeTab()) + (key == 263 ? -1 : 1), list.size()));
            }
            case 257, 335, 32 -> select(cursor[0], ordinary);
            default -> {}
        }
    }

    private void drawModel(GuiGraphics g) {
        if (model.isEmpty()) return;
        var mc = Minecraft.getInstance();
        g.flush();
        RpTheme.scissor(g, middle + 4, top + 70, right - 4, bottom - 65);
        var pose = g.pose();
        pose.pushPose();
        try {
            if (bounds == null) bounds = GunBounds.measure(mc, model);
            pose.translate((middle + right) / 2f, (top + bottom) / 2f, 250);
            float size = bounds.scale(right - middle, bottom - top - 144) * zoom;
            pose.scale(size, -size, size);
            pose.mulPose(Axis.XP.rotationDegrees(pitch));
            pose.mulPose(Axis.YP.rotationDegrees(yaw));
            bounds.center(pose);
            com.mojang.blaze3d.platform.Lighting.setupForEntityInInventory();
            mc.getItemRenderer()
                    .renderStatic(
                            model,
                            net.minecraft.world.item.ItemDisplayContext.FIXED,
                            15728880,
                            net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,
                            pose,
                            g.bufferSource(),
                            mc.level,
                            0);
            g.flush();
        } finally {
            pose.popPose();
            g.disableScissor();
            com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
        }
    }

    private static void control(
            GuiGraphics g, Font f, int[] b, String text, boolean selected, boolean active, int mx, int my) {
        int bg = selected ? RpTheme.ACCENT_FILL : active && hit(b, mx, my) ? HOVER : PANEL;
        RpRoundRect.outlined(g, b[0], b[1], b[2], b[3], 4, selected ? ACCENT : RpTheme.PANEL_BORDER, bg);
        String s = RpTheme.clip(f, text, b[2] - b[0] - 8);
        g.drawString(
                f,
                s,
                (b[0] + b[2] - f.width(s)) / 2,
                (b[1] + b[3] - 8) / 2,
                selected ? ACCENT : active ? INK : MUTED,
                false);
    }

    void render(GuiGraphics g, Font font, RolePanelLayout layout, int mx, int my, Map<Integer, String> ordinary) {
        g.fill(0, 0, 2 * left + layout.width() + 2, 2 * top + layout.height() + 2, BASE);
        var s = slots[editing];
        var filters = tabs();
        for (int i = 0; i < filters.size(); i++)
            control(
                    g,
                    font,
                    tabRect(i),
                    typeLabel(filters.get(i)),
                    filters.get(i).equals(activeTab()),
                    true,
                    mx,
                    my);
        g.fill(left + 10, top + 35, right - 10, top + 36, HOVER);
        g.fill(middle, top + 40, middle + 1, bottom - 46, HOVER);
        var list = rows();
        if (ClientCharacterState.isAdmin() && !modding)
            control(
                    g,
                    font,
                    adminRect(),
                    Component.translatable("ccnr_rp.gear.admin").getString(),
                    false,
                    true,
                    mx,
                    my);
        else
            g.drawString(
                    font,
                    (modding ? tr("attachments") : label(editing)) + "  /  " + list.size(),
                    left + 13,
                    top + 45,
                    MUTED,
                    false);
        if (list.isEmpty())
            g.drawString(
                    font,
                    RpTheme.clip(font, tr(modding ? "noParts" : "noGuns"), middle - left - 22),
                    left + 12,
                    top + 71,
                    MUTED,
                    false);
        for (int i = 0; i < capacity && i + start[0] < list.size(); i++) {
            int j = i + start[0];
            var e = list.get(j);
            int[] q = rowRect(0, i);
            boolean picked = modding ? field(e, "id").equals(s.choices.get(socket)) : s.gun == e;
            boolean hot = hit(q, mx, my) || keyboard && cursor[0] == j;
            RpRoundRect.outlined(
                    g,
                    q[0],
                    q[1],
                    q[2],
                    q[3],
                    4,
                    picked ? ACCENT : hot ? INK : PANEL,
                    picked ? RpTheme.ACCENT_FILL : hot ? HOVER : PANEL);
            var item = sample(e);
            if (!item.isEmpty()) {
                g.pose().pushPose();
                g.pose().translate(q[0] + 6, q[1] + 5, 0);
                g.pose().scale(1.4f, 1.4f, 1);
                g.renderItem(item, 0, 0);
                g.pose().popPose();
            }
            g.drawString(
                    font,
                    RpTheme.clip(font, name(e), q[2] - q[0] - 45),
                    q[0] + 36,
                    q[1] + (modding ? 12 : 6),
                    picked ? ACCENT : INK,
                    false);
            if (!modding)
                g.drawString(
                        font,
                        RpTheme.clip(
                                font,
                                switch (field(e, "scope")) {
                                    case "director" -> Component.translatable("ccnr_rp.director.all")
                                            .getString();
                                    case "faction" -> GunAdminScreen.label("faction")
                                            .getString();
                                    default -> GunAdminScreen.label("profession")
                                            .getString();
                                },
                                q[2] - q[0] - 42),
                        q[0] + 36,
                        q[1] + 18,
                        MUTED,
                        false);
        }
        if (list.size() > capacity)
            RpScrollbar.draw(g, middle - 7, top + 62, top + 62 + capacity * ROW, list.size(), capacity, start[0]);
        if (display != null) {
            g.drawString(
                    font, RpTheme.clip(font, name(display), right - middle - 105), middle + 14, top + 48, INK, false);
            control(g, font, buttonRect(3), tr("resetView"), false, true, mx, my);
            drawModel(g);
            String hint = tr("rotate");
            g.drawString(font, hint, (middle + right - font.width(hint)) / 2, bottom - 59, MUTED, false);
        }
        control(g, font, buttonRect(0), tr(modding ? "clear" : "unequip"), false, s.gun != null, mx, my);
        boolean can = modding ? s.choices.containsKey(socket) : !sockets.isEmpty();
        control(g, font, buttonRect(1), tr(modding ? "detach" : "modify"), false, can, mx, my);
        control(g, font, buttonRect(2), tr("done"), true, true, mx, my);
    }
}
