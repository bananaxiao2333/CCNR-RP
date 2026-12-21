/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import org.joml.Quaternionf;

/** 本机头顶信息预览。预览实体与房间都不加入世界。 */
public final class TitleScreenEditor extends Screen {
    private static final int WHITE = RpTheme.TEXT_PRIMARY,
            GOLD = RpTheme.GOLD,
            GRAY = RpTheme.TEXT_SECONDARY,
            DARK = RpTheme.OVERLAY;
    private JsonObject faction;
    private String factionId = "";
    private String emblem = "";

    private boolean director() {
        if (parent instanceof CharacterManagementScreen editor
                && !editor.toolRole().isBlank()) return editor.previewDirector();
        return "hq_ceo".equals(ClientCharacterState.userProfessionId())
                && "admin_hq".equals(ClientCharacterState.userFactionId());
    }

    private String roleId() {
        return parent instanceof CharacterManagementScreen editor
                        && !editor.toolRole().isBlank()
                ? editor.toolRole()
                : ClientCharacterState.userProfessionId();
    }

    private int titleOffset;

    private boolean personalized() {
        return ClientCharacterState.access.has("custom")
                && ClientCharacterState.access.get("custom").getAsBoolean();
    }

    private java.util.List<JsonObject> titles() {
        var result = new java.util.ArrayList<JsonObject>();
        if (ClientCharacterState.access.has("titles"))
            for (var v : ClientCharacterState.access.getAsJsonArray("titles")) result.add(v.getAsJsonObject());
        return result;
    }

    private String activeTitle() {
        return personalized() ? ClientCharacterState.access.get("active").getAsString() : director() ? "director" : "";
    }

    private JsonObject currentTitle() {
        for (var t : titles()) if (t.get("id").getAsString().equals(activeTitle())) return t;
        return null;
    }

    private int[] titleRow(int i) {
        return new int[] {l + 10, t + 35 + i * 26, r - 10, t + 58 + i * 26};
    }

    private int titleCount() {
        return Math.max(1, (b - t - 140) / 26);
    }

    private void titleList(GuiGraphics g, int mx, int my) {
        g.drawString(font, tr("title"), l + 11, t + 12, WHITE, false);
        var list = titles();
        var current = currentTitle();
        if (!personalized()) list.removeIf(row -> !director());
        titleOffset = Math.min(titleOffset, Math.max(0, list.size() + 1 - titleCount()));
        for (int i = 0; i < titleCount() && i + titleOffset <= list.size(); i++) {
            int n = titleOffset + i;
            if (!personalized() && current != null && n == 0) continue;
            var entry = n == 0 ? null : list.get(n - 1);
            int[] q = titleRow(i);
            boolean selected = entry == null ? current == null : entry.equals(current);
            box(g, q, "", selected, mx, my);
            center(
                    g,
                    entry == null ? tr("none") : entry.get("name").getAsString(),
                    (l + r) / 2,
                    q[1] + 7,
                    entry == null ? WHITE : ClientCharacterState.color(entry, "color", WHITE),
                    r - l - 28);
        }
        if (list.size() + 1 > titleCount())
            RpScrollbar.draw(g, r - 7, t + 35, t + 35 + titleCount() * 26, list.size() + 1, titleCount(), titleOffset);
        if (current != null) {
            int y = b - 94;
            for (String line : RpTheme.wrapText(font, current.get("description").getAsString(), r - l - 26)) {
                if (y > b - 40) break;
                center(g, line, (l + r) / 2, y, WHITE, r - l - 26);
                y += 13;
            }
        }
        center(
                g,
                Component.translatable(personalized() ? "ccnr_rp.access.pick" : "ccnr_rp.access.default")
                        .getString(),
                (l + r) / 2,
                b - 21,
                GRAY,
                r - l - 20);
    }

    private void refreshFaction() {
        String id = ClientCharacterState.userFactionId();
        for (var p : ClientCharacterState.professions())
            if (p.get("id").getAsString().equals(roleId()))
                id = p.get("factionId").getAsString();
        JsonObject current = null;
        if (id != null && !id.isBlank())
            for (var f : ClientCharacterState.factions()) {
                if (f.has("id") && id.equals(f.get("id").getAsString())) {
                    current = f;
                    break;
                }
            }
        String next = current == null ? "" : id;
        String asset = current == null
                ? ""
                : MonoBadge.resolve(
                        next,
                        current.has("icon") && !current.get("icon").isJsonNull()
                                ? current.get("icon").getAsString()
                                : "");
        if (!next.equals(factionId) || !asset.equals(emblem)) icon = 0;
        factionId = next;
        emblem = asset;
        faction = current;
    }

    private void badge(GuiGraphics g, int x, int y, int size) {
        if (faction != null) RpIcons.factionBadge(g, x, y, size, faction, false);
    }

    private final Screen parent;
    private boolean gear;
    private WorkshopOutfit[] drafts;
    private WorkshopOutfit outfit;
    private int preset, part, gearPage, catalogRevision;
    private static final int[] ORDER = {0, 1, 6, 2, 3, 4, 5};
    private boolean manage;
    private boolean tools;
    private final ToolsPanel toolsPanel;
    private final InventoryPicker picker = new InventoryPicker();
    private String pendingRemove = "";

    private String itemLabel(int slot, WorkshopOutfit.Entry entry) {
        return entry.stack().isEmpty()
                ? word("item" + (slot * 2 + entry.piece().variant()))
                : entry.stack().getHoverName().getString();
    }

    private void changePart(int slot) {
        part = slot;
        gearPage = 0;
        pendingRemove = "";
    }

    private static String word(String key, Object... args) {
        return Component.translatable("ccnr_rp.gear." + key, args).getString();
    }

    boolean isPreview(net.minecraft.client.player.AbstractClientPlayer p) {
        return p == model;
    }

    WorkshopOutfit previewOutfit() {
        return outfit;
    }

    public TitleScreenEditor(Screen parent, boolean gear) {
        this(parent);
        this.gear = gear;
    }

    private void refreshArmor() {
        if (model == null || minecraft.player == null) return;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            var stack = minecraft.player.getItemBySlot(slot).copy();
            for (int i : new int[] {0, 3, 4, 5}) {
                var e = outfit.entry(i);
                if (e != null && WorkshopOutfit.armor(i) == slot)
                    stack = e.stack().copy();
            }
            model.setItemSlot(slot, stack);
        }
    }

    private void readGear() {

        drafts = WorkshopOutfit.drafts();
        preset = WorkshopOutfit.active();
        outfit = drafts[preset];
        refreshArmor();
    }

    private void switchMode(boolean next) {
        manage = false;

        gear = next;
        dragging = false;
        noticeUntil = 0;
    }

    private CharacterPreview.PreviewPlayer model;
    private float yaw, pitch, scale;
    private int icon, l, r, t, b, w, h;
    private boolean roleColor, dragging, hidden, initialized;
    private long noticeUntil;
    private String notice = "";

    public TitleScreenEditor(Screen parent) {
        super(label("title"));
        this.parent = parent;
        toolsPanel = parent instanceof CharacterManagementScreen screen ? new ToolsPanel(screen) : null;
    }

    private static Component label(String key) {
        return Component.translatable("ccnr_rp.titles." + key);
    }

    private static String tr(String key) {
        return label(key).getString();
    }

    void feedback(String key) {
        notice = Component.translatable(key).getString();
        noticeUntil = net.minecraft.Util.getMillis() + 2600;
    }

    private void notifyUser(String key) {
        notice = tr(key);
        noticeUntil = net.minecraft.Util.getMillis() + 2200;
    }

    private void load(boolean explicit) {
        try {
            JsonObject obj = WorkshopOutfit.section("titles");
            String id = obj.has("icon") ? obj.get("icon").getAsString() : "";
            roleColor = obj.has("roleColor") && obj.get("roleColor").getAsBoolean();
            icon = faction != null
                            && obj.has("faction")
                            && factionId.equals(obj.get("faction").getAsString())
                            && emblem.equals(id)
                    ? 1
                    : 0;
            if (explicit) notifyUser("loaded");
        } catch (Exception invalid) {
            notifyUser("error");
        }
    }

    private void save() {
        try {
            JsonObject obj = new JsonObject();
            obj.addProperty("faction", factionId);
            obj.addProperty("icon", icon == 1 ? emblem : "");
            obj.addProperty("roleColor", roleColor);
            WorkshopOutfit.submit("titles", obj);
        } catch (Exception ex) {
            notifyUser("error");
        }
    }

    @Override
    protected void init() {
        scale = Math.min(1f, Math.min(width / 640f, height / 360f));
        w = Math.round(width / scale);
        h = Math.round(height / scale);
        r = w - Math.round(w * .025f);
        l = r - Math.max(200, Math.round(w * .273f));
        t = Math.round(h * .108f);
        b = Math.round(h * .91f);
        if (minecraft.player == null || minecraft.level == null) return;
        refreshFaction();
        if (!initialized) {
            load(false);
            readGear();
            initialized = true;
        }
        var player = minecraft.player;
        model = new CharacterPreview.PreviewPlayer(minecraft.level, player.getGameProfile());
        model.setYRot(180);
        model.yRotO = model.yHeadRot = model.yHeadRotO = model.yBodyRot = model.yBodyRotO = 180;
        refreshArmor();
    }

    @Override
    public void removed() {
        dragging = false;
        model = null;
    }

    @Override
    public void onClose() {
        minecraft.setScreen(minecraft.level == null ? null : parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        if (minecraft.player == null || minecraft.level == null) minecraft.setScreen(null);
        else {
            refreshFaction();
            if (catalogRevision != WorkshopOutfit.revision) {
                catalogRevision = WorkshopOutfit.revision;
                refreshArmor();
                gearPage = Math.min(
                        gearPage, Math.max(0, (WorkshopOutfit.catalog.get(part).size() - 1) / 2));
            }
            if (!ClientCharacterState.isAdmin()) manage = false;
        }
    }

    private int split() {
        return (l + r) / 2;
    }

    private int[] bounds(int id) {
        if (id == 10) return new int[] {split() + 5, t + 80, r - 10, t + 103};
        if (id == 11) return new int[] {split() + 5, t + 109, r - 10, t + Math.min(166, b - t - 82)};
        if (id >= 0 && id <= 3) {
            int bw = Math.min(56, (r - l - 9) / 4), x = r - (4 - id) * bw - (3 - id) * 3;
            return new int[] {x, b + 5, x + bw, b + 26};
        }
        return switch (id) {
            case 4 -> new int[] {l + 10, t + 30, r - 10, t + 53};
            case 5 -> new int[] {l + 10, t + 80, split() - 5, t + 103};
            case 6 -> new int[] {12, h - 34, 64, h - 12};
            default -> new int[] {12, 7, 104, 28};
        };
    }

    private static boolean hit(int[] q, double x, double y) {
        return x >= q[0] && x < q[2] && y >= q[1] && y < q[3];
    }

    private void control(GuiGraphics g, int id, String text, boolean active, int mx, int my) {
        int[] q = bounds(id);
        boolean hot = hit(q, mx, my);
        RpRoundRect.outlined(
                g,
                q[0],
                q[1],
                q[2],
                q[3],
                4,
                active ? GOLD : hot ? WHITE : RpTheme.PANEL_BORDER,
                hot ? RpTheme.PANEL_BG_ALT : DARK);
        if (!text.isEmpty())
            center(g, text, (q[0] + q[2]) / 2, (q[1] + q[3]) / 2 - 4, active ? GOLD : WHITE, q[2] - q[0] - 5);
    }

    private void center(GuiGraphics g, String s, int x, int y, int color, int max) {
        String text = RpTheme.clip(font, s, max);
        g.drawString(font, text, x - font.width(text) / 2, y, color, false);
    }

    private void floating(GuiGraphics g, String s, float center, float y, float factor, int color) {
        g.pose().pushPose();
        g.pose().translate(center, y, 180);
        g.pose().scale(factor, factor, 1);
        String line = RpTheme.clip(font, s, (int) (width * .35f / factor));
        font.drawInBatch8xOutline(
                Component.literal(line).getVisualOrderText(),
                -font.width(line) / 2f,
                0,
                color,
                0xFF171717,
                g.pose().last().pose(),
                g.bufferSource(),
                net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
        g.pose().popPose();
        g.flush();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        if (model == null || minecraft.player == null) return;
        TitleRoom.render(g, width, height, yaw, pitch);
        int cx = width / 2, cy = Math.round(height * .565f), unit = Math.round(height * .34f / 1.875f);
        float tilt = (float) Math.toRadians(pitch);
        var angle = new Quaternionf().rotationZ((float) Math.PI).rotateX(-tilt).rotateY((float) Math.toRadians(-yaw));
        var dispatcher = minecraft.getEntityRenderDispatcher();
        var previous = new Quaternionf(dispatcher.cameraOrientation());
        try {
            InventoryScreen.renderEntityInInventory(
                    g,
                    cx,
                    cy + Math.round(unit * .94f * Mth.cos(tilt)),
                    unit,
                    angle,
                    new Quaternionf().rotationX(-tilt),
                    model);
        } finally {
            dispatcher.overrideCameraOrientation(previous);
        }
        String username = minecraft.player.getGameProfile().getName();
        String role = ClientCharacterState.professionName(roleId());
        if (role == null || role.isBlank())
            role = Component.translatable("ccnr_rp.gui.character.status.observing")
                    .getString();
        float factor = Math.max(.82f, height / 340f);
        var current = currentTitle();
        if (current != null) {
            String label = "• " + current.get("name").getAsString() + " •";
            int radius = Math.max(5, height / 75);
            float small = factor * .75f;
            float y = height * .274f;
            badge(g, Math.round(cx - font.width(label) * small / 2 - radius - 2), Math.round(y + 4 * small), radius);
            floating(g, label, cx + radius + 2, y, small, ClientCharacterState.color(current, "color", WHITE));
        }
        floating(g, username, cx, height * .310f, factor * 1.24f, WHITE);
        var colors = ClientCharacterState.access.getAsJsonObject("colors");
        floating(
                g,
                role,
                cx,
                height * .352f,
                factor,
                colors == null ? GOLD : ClientCharacterState.color(colors, roleId(), 0xffffda41));
        if (hidden) return;
        int mx = (int) (mouseX / scale), my = (int) (mouseY / scale);
        g.pose().pushPose();
        g.pose().translate(0, 0, 250);
        g.pose().scale(scale, scale, 1);
        control(g, 7, tr("hide"), false, mx, my);
        box(g, modeBounds(0), tr("entry"), !gear && !tools, mx, my);
        box(g, modeBounds(2), Component.translatable("ccnr_rp.tools.title").getString(), tools, mx, my);
        box(g, modeBounds(1), word("entry"), gear, mx, my);
        for (int i = !tools && !gear ? 3 : 0; i < 4; i++)
            control(
                    g,
                    i,
                    tr(
                            switch (i) {
                                case 0 -> "reset";
                                case 1 -> "load";
                                case 2 -> "save";
                                default -> "exit";
                            }),
                    i == 2,
                    mx,
                    my);
        RpRoundRect.outlined(g, l, t, r, b, 8, RpTheme.FRAME_BORDER, DARK);
        if (tools && toolsPanel != null) {
            toolsPanel.render(g, font, l + 8, t + 9, r - 8, b - 8, mx, my);
            if (ClientCharacterState.isAdmin()) box(g, adminBounds(0), word("admin"), false, mx, my);
        } else if (gear) {
            drawGear(g, mx, my);
            if (ClientCharacterState.isAdmin()) drawManager(g, mx, my);
        } else titleList(g, mx, my);
        control(g, 6, tr("front"), false, mx, my);
        g.drawString(font, tr("rotate"), 72, h - 27, WHITE, true);
        if (net.minecraft.Util.getMillis() < noticeUntil) {
            int half = Math.min(w / 6, font.width(notice) / 2 + 12);
            RpRoundRect.fill(g, w / 2 - half, h - 34, w / 2 + half, h - 12, 4, DARK);
            center(g, notice, w / 2, h - 27, WHITE, half * 2 - 8);
        }
        g.pose().popPose();
        if (picker.active()) picker.render(g, font, width, height, mouseX, mouseY);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double delta) {
        if (!gear && !tools && !hidden && personalized()) {
            titleOffset =
                    Math.max(0, Math.min(titles().size() + 1 - titleCount(), titleOffset - (int) Math.signum(delta)));
            return true;
        }
        return tools && !hidden && toolsPanel != null && toolsPanel.wheel(x / scale, y / scale, delta);
    }

    @Override
    public boolean mouseClicked(double x, double y, int btn) {
        if (picker.active()) return picker.click(x, y, btn);
        x /= scale;
        y /= scale;
        if (btn == 1) {
            dragging = hidden || x < l || x > r || y < t || y > b;
            return dragging;
        }
        if (btn != 0 || hidden) return false;
        for (int i = 0; i < 3; i++)
            if (hit(modeBounds(i), x, y)) {
                tools = i == 2 && toolsPanel != null;
                if (tools) toolsPanel.reset();
                switchMode(i == 1);
                return true;
            }
        if (tools && toolsPanel != null) {
            if (ClientCharacterState.isAdmin()
                    && hit(adminBounds(0), x, y)
                    && parent instanceof CharacterManagementScreen screen) {
                if (screen.toolRole().isBlank()) {
                    notice = Component.translatable("ccnr_rp.tools.role").getString();
                    noticeUntil = net.minecraft.Util.getMillis() + 2000;
                } else minecraft.setScreen(new ArmoryAdminScreen(this, screen.toolRole()));
                return true;
            }
            if (toolsPanel.click(x, y)) return true;
        }
        if (!gear && !tools) {
            if (hit(bounds(3), x, y)) onClose();
            else if (hit(bounds(6), x, y)) yaw = pitch = 0;
            else if (hit(bounds(7), x, y)) hidden = true;
            else if (personalized()) {
                var list = titles();
                for (int i = 0; i < titleCount() && i + titleOffset <= list.size(); i++)
                    if (hit(titleRow(i), x, y)) {
                        var request = new JsonObject();
                        int n = i + titleOffset;
                        request.addProperty(
                                "id", n == 0 ? "" : list.get(n - 1).get("id").getAsString());
                        WorkshopOutfit.submit("wearTitle", request);
                        break;
                    }
            }
            return true;
        }
        if (gear && ClientCharacterState.isAdmin() && managerClick(x, y)) return true;
        if (gear && gearClick(x, y)) return true;
        for (int i = 0; i <= 7; i++)
            if (hit(bounds(i), x, y)) {
                if (tools && parent instanceof CharacterManagementScreen screen) {
                    if (i == 0) screen.applyTools(java.util.Map.of());
                    if (i == 1) screen.restoreTools();
                    if (i == 2) screen.saveTools();
                    if (i < 3 || i == 4 || i == 5) return true;
                }
                if (gear && i < 3) {
                    if (i == 0) {
                        outfit = drafts[preset] = new WorkshopOutfit();
                        refreshArmor();
                    } else if (i == 1) {
                        readGear();
                        notifyUser(WorkshopOutfit.invalidFile() ? "error" : "loaded");
                    } else WorkshopOutfit.save(preset, drafts);
                    return true;
                }
                if (gear && (i == 4 || i == 5)) return false;
                switch (i) {
                    case 0 -> {
                        icon = 0;
                        roleColor = false;
                        yaw = pitch = 0;
                    }
                    case 1 -> load(true);
                    case 2 -> save();
                    case 3 -> onClose();
                    case 4 -> roleColor = !roleColor;
                    case 6 -> yaw = pitch = 0;
                    case 7 -> hidden = true;
                    default -> {}
                }
                return true;
            }
        if (gear || tools) return false;
        for (int n = 0; n < (faction == null ? 1 : 2); n++)
            if (hit(bounds(10 + n), x, y)) {
                icon = n;
                return true;
            }
        return false;
    }

    @Override
    public boolean mouseDragged(double x, double y, int btn, double dx, double dy) {
        if (btn != 1 || !dragging) return false;
        yaw = Mth.wrapDegrees(yaw - (float) (dx * 360 / width));
        pitch = Mth.clamp(pitch - (float) (dy * 90 / height), -18f, 18f);
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int btn) {
        if (btn == 0 && tools && !hidden && toolsPanel != null) return toolsPanel.release(x / scale, y / scale);
        if (btn == 1) {
            dragging = false;
            return true;
        }
        return super.mouseReleased(x, y, btn);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (picker.active()) return picker.keyPressed(key);
        if (key == 86) {
            dragging = false;
            hidden = !hidden;
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    private int[] modeBounds(int i) {
        int x = w / 2 - 92 + i * 63;
        return new int[] {x, 7, x + 59, 28};
    }

    private int[] gearBounds(int id) {
        int inner = r - l - 20;
        if (id < 7) {
            int order = 0;
            while (ORDER[order] != id) order++;
            int row = order / 4, n = row == 0 ? 4 : 3, col = order % 4;
            int x = l + 10 + (inner + 3) * col / n;
            return new int[] {x, t + 29 + row * 23, l + 7 + (inner + 3) * (col + 1) / n, t + 49 + row * 23};
        }
        if (id == 10 || id == 11) {
            int x = l + 10 + (id - 10) * (inner + 5) / 2;
            return new int[] {
                x, t + 98, x + (inner - 5) / 2, t + 98 + Math.min(113, Math.min((inner - 5) / 2, b - t - 186))
            };
        }
        if (id >= 30 && id < 35) {
            int x = l + 10 + (id - 30) * (inner + 3) / 5;
            return new int[] {x, b - 33, l + 7 + (id - 29) * (inner + 3) / 5, b - 10};
        }
        if (id >= 40 && id < 47) {
            int start = gearBounds(10)[3] + 49;
            int stride = Math.min(30, (b - 68 - start) / 7);
            if (stride < 16) return new int[] {0, 0, 0, 0};
            int row = start + (id - 40) * stride;
            return new int[] {l + 10, row, r - 10, row + stride - 1};
        }
        throw new IllegalArgumentException("unknown gear control " + id);
    }

    private void box(GuiGraphics g, int[] q, String text, boolean active, int mx, int my) {
        boolean over = hit(q, mx, my);
        RpRoundRect.outlined(
                g,
                q[0],
                q[1],
                q[2],
                q[3],
                4,
                active ? GOLD : over ? WHITE : RpTheme.PANEL_BORDER,
                active ? RpTheme.ACCENT_FILL : over ? RpTheme.PANEL_BG_ALT : DARK);
        if (!text.isEmpty())
            center(g, text, (q[0] + q[2]) / 2, (q[1] + q[3]) / 2 - 4, active ? GOLD : WHITE, q[2] - q[0] - 4);
    }

    private void drawGear(GuiGraphics g, int mx, int my) {
        var selected = outfit.piece(part);
        g.drawString(font, "CCNR  /  " + word("entry"), l + 10, t + 10, WHITE, false);
        String local = tr("local");
        g.drawString(font, local, r - 10 - font.width(local), t + 10, GRAY, false);
        for (int i = 0; i < 7; i++) {
            int[] q = gearBounds(i);
            box(g, q, word("part" + i), part == i, mx, my);
            if (outfit.piece(i) != null) g.fill(q[0] + 5, q[3] - 3, q[2] - 5, q[3] - 2, GOLD);
        }
        g.drawString(font, word("items"), l + 10, t + 82, GRAY, false);
        var list = WorkshopOutfit.catalog.get(part);
        int gridBottom = gearBounds(10)[3];
        if (list.size() > 2) {
            box(g, pageButton(0), "<", false, mx, my);
            box(g, pageButton(1), ">", false, mx, my);
            center(g, (gearPage + 1) + "/" + ((list.size() + 1) / 2), r - 55, t + 82, WHITE, 42);
        }
        for (int i = 0; i < 2 && 2 * gearPage + i < list.size(); i++) {
            var entry = list.get(2 * gearPage + i);
            int[] q = gearBounds(i + 10);
            boolean on = entry.piece().equals(selected);
            box(g, q, "", on, mx, my);
            int size = Math.min(q[3] - q[1] - 23, q[2] - q[0] - 12),
                    cx = (q[0] + q[2]) / 2,
                    cy = (q[1] + q[3] - 13) / 2;
            if (entry.stack().isEmpty())
                WorkshopLayer.thumbnail(
                        g,
                        part,
                        entry.piece().variant(),
                        WorkshopOutfit.COLORS[part][entry.piece().variant()],
                        cx,
                        cy,
                        size);
            else {
                g.pose().pushPose();
                g.pose().translate(cx, cy, -150);
                float factor = Math.min(3.5f, size / 18f);
                g.pose().scale(factor, factor, 1);
                g.renderItem(entry.stack(), -8, -8);
                g.pose().popPose();
            }
            center(g, itemLabel(part, entry), cx, q[3] - 14, on ? GOLD : WHITE, q[2] - q[0] - 6);
            if (on) g.drawString(font, "✓", q[2] - 14, q[1] + 5, GOLD, false);
        }
        center(
                g,
                word(list.isEmpty() ? "empty" : selected == null ? "try" : "remove"),
                (l + r) / 2,
                list.isEmpty() ? t + 116 : gridBottom + 8,
                GRAY,
                r - l - 16);
        if (gearBounds(40)[2] > 0) {
            g.drawString(font, word("worn"), l + 10, gridBottom + 31, GRAY, false);
            for (int i = 0; i < 7; i++) {
                var worn = outfit.entry(ORDER[i]);
                int[] q = gearBounds(40 + i);
                int textY = (q[1] + q[3]) / 2 - 4;
                if (hit(q, mx, my) || ORDER[i] == part)
                    RpRoundRect.fill(g, q[0], q[1], q[2], q[3], 3, RpTheme.PANEL_BG_ALT);
                g.drawString(font, word("part" + ORDER[i]), q[0] + 5, textY, ORDER[i] == part ? GOLD : GRAY, false);
                if (worn != null) {
                    g.drawString(
                            font,
                            RpTheme.clip(font, itemLabel(ORDER[i], worn), q[2] - q[0] - 85),
                            q[0] + 58,
                            textY,
                            WHITE,
                            false);
                    center(g, "×", q[2] - 10, textY, WHITE, 14);
                }
            }
        }
        int y = b - 56;
        g.fill(l + 10, y - 6, r - 10, y - 5, RpTheme.PANEL_BORDER);
        g.drawString(font, word("sets"), l + 10, y + 2, WHITE, false);
        String count = word("count", outfit.size());
        g.drawString(font, count, r - 10 - font.width(count), y + 2, GRAY, false);
        for (int i = 0; i < 5; i++) box(g, gearBounds(30 + i), Integer.toString(i + 1), i == preset, mx, my);
    }

    private int[] pageButton(int i) {
        int x = r - 99 + 67 * i;
        return new int[] {x, t + 76, x + 22, t + 94};
    }

    private int[] adminBounds(int i) {
        return switch (i) {
            case 0 -> new int[] {110, 7, 210, 28};
            case 1 -> new int[] {20, 123, 202, 144};
            case 2 -> new int[] {20, 177, 202, 198};
            default -> new int[] {20, 205, 202, 226};
        };
    }

    private void drawManager(GuiGraphics g, int mx, int my) {
        box(g, adminBounds(0), word("admin"), manage, mx, my);
        if (!manage) return;
        RpRoundRect.outlined(g, 12, 39, 210, 235, 6, RpTheme.PANEL_BORDER, DARK);
        g.drawString(font, word("admin") + "  /  " + word("part" + part), 20, 49, GOLD, false);
        for (int i = 0; i < 2; i++)
            g.drawString(
                    font,
                    RpTheme.clip(
                            font,
                            Component.translatable(i == 0 ? "ccnr_rp.gui.picker.hint" : "ccnr_rp.gui.picker.choose")
                                    .getString(),
                            181),
                    20,
                    74 + i * 16,
                    GRAY,
                    false);
        box(g, adminBounds(1), word("add"), true, mx, my);
        var e = outfit.entry(part);
        g.drawString(
                font,
                RpTheme.clip(font, e == null ? word("noSelection") : itemLabel(part, e), 182),
                20,
                157,
                GRAY,
                false);
        if (e != null && !e.stack().isEmpty())
            box(g, adminBounds(2), word(pendingRemove.equals(e.piece().item()) ? "confirm" : "del"), false, mx, my);
        box(g, adminBounds(3), word("back"), false, mx, my);
    }

    private boolean managerClick(double x, double y) {
        if (hit(adminBounds(0), x, y)) {
            manage = !manage;
            pendingRemove = "";

            return true;
        }
        if (!manage) return false;
        if (hit(adminBounds(3), x, y)) {
            manage = false;
            pendingRemove = "";
            return true;
        }
        boolean remove = hit(adminBounds(2), x, y);
        if (!remove && !hit(adminBounds(1), x, y)) return false;
        if (!remove) {
            int target = part;
            picker.open(slot -> {
                var payload = new JsonObject();
                payload.addProperty("part", target);
                payload.addProperty("sourceSlot", slot);
                payload.addProperty("expectedItem", InventoryPicker.itemId(slot));
                com.ccnrcom.rp.network.RpChannels.sendToServer(
                        new com.ccnrcom.rp.network.RpPackets.ManagerCrudC2S("wardrobe", "add", payload.toString()));
            });
            return true;
        }
        String id = "";
        if (remove) {
            var e = outfit.entry(part);
            if (e == null || e.stack().isEmpty()) return true;
            id = e.piece().item();
            if (!pendingRemove.equals(id)) {
                pendingRemove = id;
                return true;
            }
        }
        pendingRemove = "";
        var obj = new JsonObject();
        obj.addProperty("part", part);
        obj.addProperty("item", id);
        com.ccnrcom.rp.network.RpChannels.sendToServer(new com.ccnrcom.rp.network.RpPackets.ManagerCrudC2S(
                "wardrobe", remove ? "delete" : "add", obj.toString()));
        return true;
    }

    private boolean gearClick(double x, double y) {
        int pages = (WorkshopOutfit.catalog.get(part).size() + 1) / 2;
        if (pages > 1)
            for (int i = 0; i < 2; i++)
                if (hit(pageButton(i), x, y)) {
                    gearPage = Math.floorMod(gearPage + (i == 0 ? -1 : 1), pages);
                    return true;
                }

        for (int i = 0; i < 7; i++) {
            int[] q = gearBounds(40 + i);
            if (hit(q, x, y)) {
                changePart(ORDER[i]);
                if (x >= q[2] - 21 && outfit.piece(part) != null) {
                    outfit.toggle(part, outfit.piece(part));
                    refreshArmor();
                }
                return true;
            }
        }
        for (int i = 0; i < 7; i++)
            if (hit(gearBounds(i), x, y)) {
                changePart(i);
                return true;
            }
        for (int i = 0; i < 2; i++)
            if (hit(gearBounds(i + 10), x, y)) {
                var choices = WorkshopOutfit.catalog.get(part);
                if (i + gearPage * 2 >= choices.size()) return false;
                outfit.toggle(part, choices.get(i + gearPage * 2).piece());
                refreshArmor();
                return true;
            }
        for (int i = 0; i < 5; i++)
            if (hit(gearBounds(i + 30), x, y)) {
                preset = i;
                outfit = drafts[i];
                refreshArmor();
                return true;
            }
        return false;
    }
}
