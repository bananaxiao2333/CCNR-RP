/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

import com.ccnrcom.rp.network.RpChannels;
import com.ccnrcom.rp.network.RpPackets;
import com.ccnrcom.rp.profession.ArmoryCategory;
import com.ccnrcom.rp.status.CharacterStatus;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 角色控制台。阵营 → 职业 → 装备详情，所有状态都保留在客户端呈现层。 */
public class CharacterManagementScreen extends Screen {
    private enum Page {
        FACTIONS,
        PROFESSIONS,
        DETAIL
    }

    private static final float PROFILE_SCALE = 0.85f;
    private static CharacterManagementScreen open;
    private Page page = Page.FACTIONS;
    private final List<JsonObject> factions = new ArrayList<>();
    private final List<JsonObject> professions = new ArrayList<>();
    private String factionId = "";
    private String professionId = "";
    private final int[] offsets = new int[3];
    private final int[] cursors = new int[3];
    private List<JsonObject> jobs = List.of();
    private boolean keyboard;
    private RolePanelLayout layout;
    private long submitAfter;
    private List<JsonObject> entries = List.of();
    private List<String> profile = List.of();
    private int profileOffset;
    private List<JsonObject> preview = List.of();
    private List<JsonObject> catalog = List.of();
    private int filter;
    private final GunSelection guns = new GunSelection();
    private final Map<String, Integer> toolPositions = new TreeMap<>();

    boolean previewDirector() {
        return "hq_ceo".equals(professionId) && "admin_hq".equals(factionId);
    }

    String toolRole() {
        return professionId;
    }

    boolean toolLocked(int index) {
        return guns.occupied(index);
    }

    Map<Integer, String> toolChoices() {
        Map<Integer, String> data = new TreeMap<>();
        armoryChoices.forEach((slot, id) -> data.put(toolPositions.getOrDefault(id, slot), id));
        return data;
    }

    void applyTools(Map<Integer, String> choices) {
        armoryChoices.clear();
        toolPositions.clear();
        for (var e : catalog) {
            String id = str(e, "id");
            int source = number(e, "slot");
            for (var entry : choices.entrySet())
                if (entry.getValue().equals(id)) {
                    armoryChoices.put(source, id);
                    if (source != entry.getKey()) toolPositions.put(id, entry.getKey());
                }
        }
        updatePreview();
    }

    private final Map<Integer, String> armoryChoices = new TreeMap<>();

    public CharacterManagementScreen() {
        super(Component.translatable("ccnr_rp.gui.character.title"));
    }

    public static void refreshIfOpen() {
        if (open != null) {
            open.reloadData();
            open.relayout();
        }
    }

    public static void closeIfOpen() {
        if (open != null) open.onClose();
    }

    @Override
    protected void init() {
        open = this;
        reloadData();
        relayout();
    }

    @Override
    public void removed() {
        if (open == this) open = null;
        super.removed();
    }

    private void reloadData() {
        factions.clear();
        factions.addAll(ClientCharacterState.factions());
        professions.clear();
        professions.addAll(ClientCharacterState.professions());
        if (faction() == null) {
            factionId = "";
            page = Page.FACTIONS;
        }
        if (profession() == null) {
            professionId = "";
            armoryChoices.clear();
            guns.clear();
            if (page == Page.DETAIL) page = Page.PROFESSIONS;
        }
    }

    private JsonObject faction() {
        for (var f : factions) if (str(f, "id").equals(factionId)) return f;
        return null;
    }

    private JsonObject profession() {
        for (var p : professions)
            if (str(p, "id").equals(professionId) && str(p, "factionId").equals(factionId)) return p;
        return null;
    }

    private void relayout() {
        layout = RolePanelLayout.fit(width, height);
        jobs = factionId.isEmpty() ? List.of() : ClientCharacterState.professionsOf(factionId);
        entries = List.of();
        catalog = preview = List.of();
        profile = List.of();
        JsonObject role = profession();
        guns.sync(role, layout);
        if (role != null) {
            List<JsonObject> items = new ArrayList<>();
            if (role.has("armory"))
                for (var el : role.getAsJsonArray("armory")) {
                    if (el.isJsonObject()) items.add(el.getAsJsonObject());
                }
            items.sort(Comparator.comparingInt(e -> number(e, "slot")));
            catalog = items;
            filterEntries();
            armoryChoices.entrySet().removeIf(choice -> items.stream()
                    .noneMatch(o ->
                            number(o, "slot") == choice.getKey() && str(o, "id").equals(choice.getValue())));
            updatePreview();
        }
        if (role != null) {
            profile = RpTheme.wrapText(
                    font, str(role, "profile"), (int) ((layout.right(2) - summaryX() - 14) / PROFILE_SCALE));
        }
        profileOffset = Math.min(profileOffset, Math.max(0, profile.size() - profileLines()));
        for (int c = 0; c < 3; c++) {
            cursors[c] = Math.min(cursors[c], Math.max(0, list(c).size() - 1));
            offsets[c] = Math.min(offsets[c], maxScroll(c));
        }
    }

    void restoreTools() {
        var root = WorkshopOutfit.profile;
        if (!root.has("tools") || !root.getAsJsonObject("tools").has(professionId)) return;
        var data = root.getAsJsonObject("tools").getAsJsonObject(professionId);
        guns.load(data.getAsJsonObject("guns"));
        var map = new TreeMap<Integer, String>();
        if (data.has("slots"))
            for (var entry : data.getAsJsonObject("slots").entrySet()) {
                int pos = Integer.parseInt(entry.getKey());
                if (!toolLocked(pos)) map.put(pos, entry.getValue().getAsString());
            }
        applyTools(map);
    }

    void saveTools() {
        if (professionId.isEmpty()) return;
        var data = new JsonObject();
        data.addProperty("professionId", professionId);
        var map = new JsonObject();
        toolChoices().forEach((slot, id) -> map.addProperty(slot.toString(), id));
        data.add("slots", map);
        if (guns.enabled()) data.add("guns", new com.google.gson.Gson().toJsonTree(guns.payload()));
        WorkshopOutfit.submit("tools", data);
    }

    private void updatePreview() {
        toolPositions.keySet().retainAll(armoryChoices.values());
        for (var entry : new ArrayList<>(toolPositions.entrySet()))
            if (guns.occupied(entry.getValue())) {
                armoryChoices.values().remove(entry.getKey());
                toolPositions.remove(entry.getKey());
            }
        var selected = new ArrayList<JsonObject>();
        guns.addPreview(selected);
        for (var item : catalog)
            if (chosen(item)) {
                var copy = item.deepCopy();
                copy.addProperty("slot", toolPositions.getOrDefault(str(item, "id"), number(item, "slot")));
                selected.add(copy);
            }
        preview = List.copyOf(selected);
    }

    private void filterEntries() {
        String selected = ArmoryCategory.FILTERS.get(filter);
        entries = filter == 0
                ? catalog
                : catalog.stream()
                        .filter(item -> selected.equals(ArmoryCategory.of(item)))
                        .toList();
    }

    private boolean chosen(JsonObject item) {
        return str(item, "id").equals(armoryChoices.get(number(item, "slot")));
    }

    private List<JsonObject> list(int c) {
        return switch (c) {
            case 0 -> factions;
            case 1 -> jobs;
            default -> List.of();
        };
    }

    private int maxScroll(int c) {
        return Math.max(0, list(c).size() - layout.capacity(c));
    }

    private int summaryX() {
        return layout.left(2)
                + Math.min((layout.right(2) - layout.left(2)) * 44 / 100, layout.summaryHeight() * 3 / 4)
                + 5;
    }

    private int summaryHeight() {
        return layout.summaryHeight() - (guns.enabled() ? 26 : 0);
    }

    private int[] gunSlotRect(int slot) {
        int left = layout.left(2), right = layout.right(2), middle = (left + right) / 2;
        int bottom = layout.y() + 36 + layout.summaryHeight();
        return new int[] {slot == 0 ? left : middle + 2, bottom - 22, slot == 0 ? middle - 2 : right, bottom};
    }

    private int profileTop() {
        return summaryHeight() < 65 ? 34 : 41;
    }

    private int profileLines() {
        return Math.max(1, (summaryHeight() - profileTop() - 4) / 12);
    }

    private int[] rowRect(int column, int index) {
        return layout.row(column, index, maxScroll(column) > 0);
    }

    private int[] button(int index) {
        if (index == 0 || index == 3) return layout.button(index);
        int x = layout.left(2), end = layout.right(2), count = showWeapons() ? 3 : 2;
        int i = index == 1 ? 0 : index == 4 ? 1 : count - 1;
        return new int[] {
            x + i * (end - x + 5) / count,
            layout.bottom() - 36,
            x + (i + 1) * (end - x + 5) / count - 5,
            layout.bottom() - 11
        };
    }

    private void action(GuiGraphics g, int i, String label, boolean enabled, int mx, int my) {
        int[] b = button(i);
        if (enabled) RpButton.draw(g, b[0], b[1], b[2], b[3], label, RpTheme.PANEL_BORDER, i == 2, inside(mx, my, b));
        else {
            RpRoundRect.fill(g, b[0], b[1], b[2], b[3], 4f, RpTheme.SURFACE_CONTROL);
            String t = RpTheme.clip(font, label, b[2] - b[0] - 6);
            g.drawString(
                    font,
                    t,
                    (b[0] + b[2] - font.width(t)) / 2,
                    (b[1] + b[3] - font.lineHeight) / 2,
                    RpTheme.TEXT_DISABLED,
                    false);
        }
    }

    private void text(GuiGraphics g, String s, int x, int y, int end, int color) {
        if (end - x >= 8) g.drawString(font, RpTheme.clip(font, s, end - x), x, y, color, false);
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("ccnr_rp.gui.console." + key, args).getString();
    }

    private static int number(JsonObject o, String key) {
        return o.has(key) ? o.get(key).getAsInt() : 0;
    }

    private static String str(JsonObject o, String key) {
        return o != null && o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : "";
    }

    private static boolean inside(double x, double y, int[] r) {
        return x >= r[0] && x < r[2] && y >= r[1] && y < r[3];
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        float scale = layout.scale();
        g.pose().pushPose();
        try {
            g.pose().scale(scale, scale, 1f);
            int x = (int) (mx / scale), y = (int) (my / scale);
            if (!guns.isOpen()) drawConsole(g, x, y);
            if (guns.isOpen()) guns.render(g, font, layout, x, y, armoryChoices);
        } finally {
            g.pose().popPose();
        }
    }

    private void drawConsole(GuiGraphics g, int mx, int my) {
        int top = layout.y(), bottom = layout.bottom(), left = layout.left(0), right = layout.right(2);
        RpTheme.terminalPanel(g, layout.x(), top, layout.x() + layout.width(), bottom, RpTheme.RADIUS_LARGE);
        if (ClientCharacterState.isAdmin()) action(g, 3, tr("admin"), true, mx, my);
        action(g, 0, tr("close"), true, mx, my);
        for (int c = 0; c < 3; c++) {
            if (c > 0) g.fill(layout.left(c) - 6, top + 36, layout.left(c) - 5, bottom - 12, RpTheme.BORDER_DIM);
            String label =
                    switch (c) {
                        case 0 -> tr("factions");
                        case 1 -> tr("jobs");
                        default -> Component.translatable("ccnr_rp.gui.character.section.preview")
                                .getString();
                    };
            if (c < 2 && !list(c).isEmpty()) label += "  (" + list(c).size() + ")";
            text(
                    g,
                    label,
                    layout.left(c) + 4,
                    top + 14,
                    c == 2 ? button(3)[0] - 5 : layout.right(c),
                    RpTheme.TEXT_SECONDARY);
        }
        drawColumn(g, 0, mx, my);
        if (factionId.isEmpty()) {
            text(g, tr("factions"), layout.left(1) + 8, layout.top(1) + 12, layout.right(1), RpTheme.TEXT_DIM);
        } else drawColumn(g, 1, mx, my);
        int x = layout.left(2);
        drawSummary(g, x, right, mx, my);
        if (guns.enabled()) {
            for (int slot = 0; slot < 2; slot++) {
                guns.drawSlot(g, font, slot, gunSlotRect(slot), armoryChoices.containsKey(slot), mx, my);
            }
        }
        boolean ready = profession() != null;
        action(g, 1, tr("editGear"), true, mx, my);
        if (showWeapons()) action(g, 4, tr("editWeapon"), ready, mx, my);
        String reason = ready ? blocked(profession()) : "";
        action(g, 2, reason.isEmpty() ? tr("deploy") : reason, ready && reason.isEmpty(), mx, my);
    }

    private void drawColumn(GuiGraphics g, int c, int mx, int my) {
        List<JsonObject> rows = list(c);
        if (rows.isEmpty())
            text(
                    g,
                    tr(c == 2 ? "emptyGear" : "empty"),
                    layout.left(c) + 6,
                    layout.top(c) + 10,
                    layout.right(c),
                    RpTheme.TEXT_DIM);
        for (int i = 0; i < layout.capacity(c) && i + offsets[c] < rows.size(); i++) {
            int index = i + offsets[c];
            var e = rows.get(index);
            int[] r = rowRect(c, i);
            boolean selected =
                    switch (c) {
                        case 0 -> factionId.equals(str(e, "id"));
                        case 1 -> professionId.equals(str(e, "id"));
                        default -> chosen(e);
                    };
            boolean focus = keyboard && c == page.ordinal() && cursors[c] == index;
            boolean hot = inside(mx, my, r) || focus;
            int bg = selected ? RpTheme.ACCENT_FILL : hot ? RpTheme.PANEL_BG_ALT : RpTheme.PANEL_BG_EVEN;
            int ink = selected ? RpTheme.ACCENT_TEXT : RpTheme.TEXT_PRIMARY,
                    sub = selected ? ink : RpTheme.TEXT_SECONDARY;
            if (selected) RpTheme.selectedBar(g, r[0], r[1], r[2], r[3], 5);
            else if (hot) RpRoundRect.outlined(g, r[0], r[1], r[2], r[3], 5, RpTheme.TEXT_PRIMARY, bg);
            else RpRoundRect.fill(g, r[0], r[1], r[2], r[3], 5, bg);
            int center = (r[1] + r[3]) / 2, y = center - 4, x = r[0] + 9, end = r[2] - 8;
            String name = str(e, "name");
            if (c == 0) {
                int rad = Math.min(13, (r[3] - r[1] - 6) / 2);
                RpIcons.factionBadge(g, x + rad, center, rad, e, false);
                text(g, name, x + 2 * rad + 7, y, end, ink);
            } else if (c == 1) {
                String reason = blocked(e);
                String status = reason.isEmpty() ? tr("available") : reason;
                text(g, name, x, center - 12, end, ink);
                int sx = Math.max(x + 40, end - font.width(status));
                text(
                        g,
                        Component.translatable("ccnr_rp.gui.character.level", number(e, "unlockLevel"))
                                .getString(),
                        x,
                        center + 3,
                        sx - 4,
                        sub);
                text(g, status, sx, center + 3, end, sub);
            } else {
                int slot = number(e, "slot");
                int mark = end - 15;
                String dest = slotName(toolPositions.getOrDefault(str(e, "id"), slot));
                int slotX = Math.max(x + 54, mark - 6 - font.width(dest));
                text(g, name + "  ×" + number(e, "count"), x, y, slotX - 5, ink);
                text(g, dest, slotX, y, mark - 3, sub);
                RpRoundRect.outlined(g, mark, center - 5, mark + 10, center + 5, 3, sub, selected ? ink : bg);
                if (selected) RpRoundRect.fill(g, mark + 3, center - 2, mark + 7, center + 2, 1, bg);
            }
        }
        if (maxScroll(c) > 0)
            RpScrollbar.draw(
                    g, layout.right(c) - 5, layout.top(c), layout.end(c), rows.size(), layout.capacity(c), offsets[c]);
    }

    private String slotName(int slot) {
        return switch (slot) {
            case 36 -> tr("feet");
            case 37 -> tr("legs");
            case 38 -> tr("chest");
            case 39 -> tr("head");
            case 40 -> tr("offhand");
            default -> slot < 9 ? tr("hotbar", slot + 1) : tr("bag", slot - 8);
        };
    }

    private void drawSummary(GuiGraphics g, int x, int right, int mx, int my) {
        int top = layout.y() + 36, bottom = top + summaryHeight(), start = summaryX();
        RpRoundRect.fill(g, x, top, right, bottom, 6, RpTheme.PANEL_BG_EVEN);
        int scale = Math.min((bottom - top - 26) / 2, (start - x - 18));
        RpTheme.scissor(g, x, top, start, bottom);
        try {
            CharacterPreview.renderPortrait(
                    g,
                    (x + start) / 2,
                    (top + bottom) / 2,
                    scale,
                    professionId.isEmpty() ? "preview" : professionId,
                    "",
                    preview);
        } finally {
            g.disableScissor();
        }
        var p = profession();
        if (p == null) {
            text(
                    g,
                    faction() == null ? tr("factions") : str(faction(), "name"),
                    start,
                    (top + bottom) / 2 - 11,
                    right - 6,
                    RpTheme.TEXT_PRIMARY);
            if (faction() != null)
                text(g, tr("jobs"), start, (top + bottom) / 2 + 4, right - 6, RpTheme.TEXT_SECONDARY);
            return;
        }
        text(g, str(p, "name"), start, top + (summaryHeight() < 65 ? 5 : 10), right - 7, RpTheme.TEXT_PRIMARY);
        text(
                g,
                str(faction(), "name"),
                start,
                top + (summaryHeight() < 65 ? 19 : 25),
                right - 7,
                RpTheme.TEXT_SECONDARY);
        g.pose().pushPose();
        g.pose().translate(start, top + profileTop(), 0);
        g.pose().scale(PROFILE_SCALE, PROFILE_SCALE, 1);
        for (int i = 0; i < profileLines() && i + profileOffset < profile.size(); i++)
            g.drawString(font, profile.get(i + profileOffset), 0, i * 14, RpTheme.TEXT_SECONDARY, false);
        g.pose().popPose();
        if (profile.size() > profileLines())
            RpScrollbar.draw(
                    g, right - 9, top + profileTop(), bottom - 6, profile.size(), profileLines(), profileOffset);
    }

    private String blocked(JsonObject p) {
        if (!ClientCharacterState.allowedRole(str(p, "id")))
            return Component.translatable("ccnr_rp.access.denied").getString();
        if (net.minecraft.Util.getMillis() < submitAfter) return tr("pending");
        if (ClientCharacterState.userCooldownUntil() > System.currentTimeMillis()) return tr("cooldown");
        boolean alive = ClientCharacterState.userStatus() == CharacterStatus.ALIVE;
        if (!alive && ClientCharacterState.userStatus() != CharacterStatus.OBSERVING) return tr("locked");
        if (ClientCharacterState.userLevelKnown() && ClientCharacterState.userLevel() < number(p, "unlockLevel"))
            return tr("low");
        return "";
    }

    private boolean showWeapons() {
        return com.ccnrcom.rp.config.CCNRRPConfig.WEAPON_DISTRIBUTION.get()
                && com.ccnrcom.rp.profession.FirearmPolicy.allowed(factionId);
    }

    private void pick(int c, int index) {
        if (index < 0 || index >= list(c).size()) return;
        cursors[c] = index;
        var e = list(c).get(index);
        String id = str(e, "id");
        if (c == 0) {
            if (!id.equals(factionId)) {
                filter = 0;
                factionId = id;
                professionId = "";
                offsets[1] = offsets[2] = cursors[1] = cursors[2] = profileOffset = 0;
                armoryChoices.clear();
                toolPositions.clear();
                guns.clear();
            }
            page = Page.PROFESSIONS;
            relayout();
        } else if (c == 1) {
            if (!id.equals(professionId)) {
                filter = 0;
                professionId = id;
                offsets[2] = cursors[2] = profileOffset = 0;
                armoryChoices.clear();
                toolPositions.clear();
                guns.clear();
            }
            page = Page.DETAIL;
            relayout();
            restoreTools();
        } else {
            page = Page.DETAIL;
            int slot = number(e, "slot");
            if (chosen(e)) armoryChoices.remove(slot);
            else {
                for (var other : new ArrayList<>(toolPositions.entrySet()))
                    if (other.getValue() == slot) armoryChoices.values().remove(other.getKey());
                guns.removeAt(slot);
                armoryChoices.put(slot, id);
            }
            updatePreview();
        }
    }

    private int column(double x) {
        for (int i = 0; i < 3; i++) if (x >= layout.left(i) && x < layout.right(i)) return i;
        return -1;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 1 && guns.isOpen()) return guns.press(mx / layout.scale(), my / layout.scale());
        if (button != 0) return guns.isOpen();
        keyboard = false;
        mx /= layout.scale();
        my /= layout.scale();
        if (guns.isOpen()) {
            if (guns.manage(mx, my) && profession() != null) {
                minecraft.setScreen(new GunAdminScreen(this, professionId));
                return true;
            }
            guns.click(mx, my, armoryChoices);
            updatePreview();
            if (!guns.isOpen()) saveTools();
            return true;
        }
        if (inside(mx, my, button(1))) {
            minecraft.setScreen(new TitleScreenEditor(this, true));
            return true;
        }
        if (showWeapons() && profession() != null && inside(mx, my, button(4))) {
            guns.open(0);
            return true;
        }
        if (ClientCharacterState.isAdmin() && inside(mx, my, button(3))) {
            RpAdminScreen.open();
            return true;
        }
        if (inside(mx, my, button(0))) {
            onClose();
            return true;
        }
        if (profession() != null) {
            if (guns.enabled()) {
                for (int slot = 0; slot < 2; slot++) {
                    if (inside(mx, my, gunSlotRect(slot))) {
                        guns.open(slot);
                        return true;
                    }
                }
            }
            if (inside(mx, my, button(2)) && blocked(profession()).isEmpty()) {
                submitAfter = net.minecraft.Util.getMillis() + 750;
                RpChannels.sendToServer(new RpPackets.ArmoryDeployC2S(
                        professionId,
                        List.copyOf(armoryChoices.values()),
                        ClientCharacterState.userStatus() == CharacterStatus.ALIVE,
                        guns.payload(),
                        toolPositions));
                return true;
            }
        }
        int c = column(mx);
        if (c < 0) return false;
        for (int i = 0; i < layout.capacity(c) && i + offsets[c] < list(c).size(); i++)
            if (inside(mx, my, rowRect(c, i))) {
                pick(c, i + offsets[c]);
                return true;
            }
        return false;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button == 1 && guns.isOpen()) return guns.drag(dx / layout.scale(), dy / layout.scale());
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (button == 1) {
            guns.release();
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (guns.isOpen()) {
            guns.wheel(mx / layout.scale(), my / layout.scale(), delta);
            return true;
        }
        int c = column(mx / layout.scale());
        if (c < 0) return false;
        int step = (int) Math.signum(delta);
        keyboard = false;
        if (c == 2 && my / layout.scale() < layout.y() + 36 + summaryHeight() && profile.size() > profileLines())
            profileOffset = Math.max(0, Math.min(profile.size() - profileLines(), profileOffset - step));
        else {
            offsets[c] = Math.max(0, Math.min(maxScroll(c), offsets[c] - step));
            cursors[c] = Math.max(offsets[c], Math.min(offsets[c] + layout.capacity(c) - 1, cursors[c]));
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (guns.isOpen()) {
            guns.key(key, armoryChoices);
            updatePreview();
            if (!guns.isOpen()) saveTools();
            return true;
        }
        int c = page.ordinal();
        keyboard = true;
        switch (key) {
            case 256 -> onClose();
            case 263 -> page = Page.values()[Math.max(0, c - 1)];
            case 262 -> {
                if (c < 2 && !list(c + 1).isEmpty()) page = Page.values()[c + 1];
            }
            case 265, 264 -> {
                cursors[c] = Math.max(0, Math.min(list(c).size() - 1, cursors[c] + (key == 265 ? -1 : 1)));
                offsets[c] =
                        Math.max(0, Math.min(cursors[c], Math.max(offsets[c], cursors[c] - layout.capacity(c) + 1)));
            }
            case 257, 335, 32 -> pick(c, cursors[c]);
            default -> {
                return super.keyPressed(key, scan, mods);
            }
        }
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
