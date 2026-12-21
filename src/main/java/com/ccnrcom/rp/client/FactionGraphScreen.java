/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

import com.ccnrcom.rp.faction.RelationType;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * 关系测定图（全屏）：每个阵营 = 徽章 + 名称标签；有关系的阵营对之间连线
 * （点线中立 / 虚线敌对 / 实线友好）。可拖动平移、滚轮缩放，Esc 关闭返回。
 * 打开时作为独立全屏 Screen 显示（下层管理面板暂时隐藏，与部署点弹窗同逻辑）。
 */
public final class FactionGraphScreen extends Screen {

    /** 节点：阵营 JSON + 世界坐标（缩放前）。 */
    private record Node(JsonObject faction, double x, double y) {}

    private final List<Node> nodes = new ArrayList<>();
    /** 边：aId|bId|type。 */
    private final List<String[]> edges = new ArrayList<>();

    private double offsetX = 0;
    private double offsetY = 0;
    private double scale = 1.0;
    private static final double MIN_SCALE = 0.15;
    private static final double MAX_SCALE = 3.0;
    private boolean positioned;

    private static final int CLOSE_WIDTH = 46;
    private static final int CLOSE_HEIGHT = 20;
    private static final int BAR_HEIGHT = 36;
    private static final int CLOSE_X = 8;
    private static final int CLOSE_Y = 8;

    private final Screen parent;

    public FactionGraphScreen() {
        this(Minecraft.getInstance().screen);
    }

    /** 从上层界面打开（关闭时返回该界面）；命令打开时上层为 null → 关闭回游戏。 */
    public FactionGraphScreen(Screen parent) {
        super(Component.translatable("ccnr_rp.gui.admin.graph.title"));
        this.parent = parent;
        buildNodes();
    }

    private void buildNodes() {
        List<JsonObject> facs = ClientCharacterState.factions();
        nodes.clear();
        edges.clear();
        if (facs.isEmpty()) {
            return;
        }
        // 环形布局：圆心 (0,0)，半径随数量缩放，均匀分布
        int n = facs.size();
        double radius = n == 1 ? 0 : 150 + 40.0 * Math.sqrt(n);
        double rotation = n % 2 == 0 ? Math.PI / n : 0;
        for (int i = 0; i < n; i++) {
            double ang = 2 * Math.PI * i / n - Math.PI / 2 + rotation;
            nodes.add(new Node(facs.get(i), radius * Math.cos(ang), radius * Math.sin(ang)));
        }
        Map<String, String> byPair = new LinkedHashMap<>();
        for (JsonObject r : ClientCharacterState.relations()) {
            String a = str(r, "a");
            String b = str(r, "b");
            String type = str(r, "type");
            if (a.isBlank() || b.isBlank() || a.equals(b)) {
                continue;
            }
            String key = a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a;
            byPair.putIfAbsent(key, type);
        }
        for (Map.Entry<String, String> e : byPair.entrySet()) {
            String[] ids = e.getKey().split("\\|", 2);
            edges.add(new String[] {ids[0], ids[1], e.getValue()});
        }
    }

    private static String str(JsonObject o, String key) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : "";
    }

    private Node nodeOf(String id) {
        for (Node n : nodes) {
            if (str(n.faction(), "id").equals(id)) {
                return n;
            }
        }
        return null;
    }

    /** 鼠标所在的节点（徽章圆内，含少量余量）；不在任何节点上返回 null。 */
    private Node hoveredNode(double mouseX, double mouseY) {
        int cx = width / 2;
        int cy = height / 2;
        for (Node n : nodes) {
            int x = cx + (int) Math.round(offsetX + n.x() * scale);
            int y = cy + (int) Math.round(offsetY + n.y() * scale);
            int r = badgeRadius();
            double dx = mouseX - x;
            double dy = mouseY - y;
            if (dx * dx + dy * dy <= (r + 4.0) * (r + 4.0)) {
                return n;
            }
        }
        return null;
    }

    @Override
    protected void init() {
        if (positioned || nodes.isEmpty()) {
            return;
        }
        double radius = Math.hypot(nodes.get(0).x(), nodes.get(0).y());
        if (radius > 0) {
            int diameter = Math.min(width - 112, height - 2 * BAR_HEIGHT - 60);
            scale = Math.max(MIN_SCALE, Math.min(1.0, diameter / (2 * radius)));
        }
        positioned = true;
    }

    private int badgeRadius() {
        return Math.max(12, (int) Math.round(22 * scale));
    }

    private boolean inCanvas(double y) {
        return y >= BAR_HEIGHT && y < height - BAR_HEIGHT;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (button == 0 && inCanvas(mouseY)) {
            offsetX += dx;
            offsetY += dy;
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!inCanvas(mouseY)) {
            return false;
        }
        // 以光标为锚点缩放
        double prev = scale;
        scale = Math.max(MIN_SCALE, Math.min(MAX_SCALE, scale * (delta > 0 ? 1.15 : 1 / 1.15)));
        double k = scale / prev - 1;
        offsetX -= (mouseX - width / 2.0 - offsetX) * k;
        offsetY -= (mouseY - height / 2.0 - offsetY) * k;
        return true;
    }

    private boolean overClose(double x, double y) {
        return x >= CLOSE_X && x < CLOSE_X + CLOSE_WIDTH && y >= CLOSE_Y && y < CLOSE_Y + CLOSE_HEIGHT;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && overClose(mouseX, mouseY)) {
            onClose();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent); // 返回上层（管理面板/关系管理面板）；无上层则回游戏
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---------- 渲染 ----------

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, RpTheme.SURFACE_SCREEN);
        g.enableScissor(0, BAR_HEIGHT, width, height - BAR_HEIGHT);

        var font = Minecraft.getInstance().font;
        int cx = width / 2;
        int cy = height / 2;

        // 悬停高亮：鼠标放在某阵营图标上时，保留该阵营 + 其连线 + 直接相连阵营（连线/图标），其余全部变暗
        Node hover = inCanvas(mouseY) ? hoveredNode(mouseX, mouseY) : null;
        Set<String> keep = new HashSet<>();
        if (hover != null) {
            keep.add(str(hover.faction(), "id"));
            for (String[] e : edges) {
                if (e[0].equals(str(hover.faction(), "id")) || e[1].equals(str(hover.faction(), "id"))) {
                    keep.add(e[0]);
                    keep.add(e[1]);
                }
            }
        }

        // 连线（画在节点下层）：悬停时只保留与悬停阵营相连的边
        for (String[] e : edges) {
            Node na = nodeOf(e[0]);
            Node nb = nodeOf(e[1]);
            if (na == null || nb == null) {
                continue;
            }
            boolean dim = hover != null
                    && !e[0].equals(str(hover.faction(), "id"))
                    && !e[1].equals(str(hover.faction(), "id"));
            int color = dim ? RpTheme.PANEL_BORDER : RpTheme.TEXT_PRIMARY;
            int x1 = cx + (int) Math.round(offsetX + na.x() * scale);
            int y1 = cy + (int) Math.round(offsetY + na.y() * scale);
            int x2 = cx + (int) Math.round(offsetX + nb.x() * scale);
            int y2 = cy + (int) Math.round(offsetY + nb.y() * scale);
            drawLine(g, x1, y1, x2, y2, color, RelationType.parse(e[2]));
        }

        // 节点：徽章 + 名称（悬停时保留悬停阵营与直接相连阵营，淡化无关阵营）
        for (Node n : nodes) {
            int x = cx + (int) Math.round(offsetX + n.x() * scale);
            int y = cy + (int) Math.round(offsetY + n.y() * scale);
            int r = badgeRadius();
            boolean dim = hover != null && !keep.contains(str(n.faction(), "id"));
            // 先遮住穿过徽章的连线，透明图形内部保持干净。
            RpRoundRect.fill(
                    g, x - r - 2, y - r - 2, x + r + 2, y + r + 2, RpTheme.RADIUS_MEDIUM, RpTheme.SURFACE_SCREEN);
            RpIcons.factionBadge(g, x, y, r, n.faction(), n == hover);
            if (dim) {
                RpRoundRect.fill(
                        g,
                        x - r - 1,
                        y - r - 1,
                        x + r + 1,
                        y + r + 1,
                        RpTheme.RADIUS_MEDIUM,
                        RpTheme.alphaBlend(RpTheme.BLACK, 160));
            }
            String name = str(n.faction(), "name");
            if (name.isBlank()) {
                name = str(n.faction(), "id");
            }
            String label = RpTheme.clip(font, name, n == hover ? width - 24 : 100);
            int labelX = x - font.width(label) / 2;
            int labelY = y + r + 4;
            RpRoundRect.fill(
                    g, labelX - 3, labelY - 2, labelX + font.width(label) + 3, labelY + 11, 3f, RpTheme.SURFACE_SCREEN);
            g.drawString(font, label, labelX, labelY, dim ? RpTheme.TEXT_SECONDARY : RpTheme.TEXT_PRIMARY, false);
            if (n == hover) {
                g.fill(labelX, labelY + 10, labelX + font.width(label), labelY + 11, RpTheme.TEXT_PRIMARY);
            }
        }
        if (nodes.isEmpty()) {
            String empty =
                    Component.translatable("ccnr_rp.gui.admin.graph.empty").getString();
            g.drawString(font, empty, cx - font.width(empty) / 2, cy - 4, RpTheme.TEXT_SECONDARY, false);
        }
        g.disableScissor();

        g.fill(0, 0, width, BAR_HEIGHT, RpTheme.SURFACE_CARD);
        int lx = legendLine(g, width - 12, RelationType.FRIENDLY, "ccnr_rp.gui.admin.graph.friendly");
        lx = legendLine(g, lx, RelationType.HOSTILE, "ccnr_rp.gui.admin.graph.hostile");
        lx = legendLine(g, lx, RelationType.NEUTRAL, "ccnr_rp.gui.admin.graph.neutral");
        int titleX = CLOSE_X + CLOSE_WIDTH + 12;
        if (lx - titleX >= font.width(title)) {
            g.drawString(font, title, titleX, 14, RpTheme.TEXT_PRIMARY, false);
        }
        RpButton.draw(
                g,
                CLOSE_X,
                CLOSE_Y,
                CLOSE_X + CLOSE_WIDTH,
                CLOSE_Y + CLOSE_HEIGHT,
                Component.translatable("ccnr_rp.gui.admin.field.close").getString(),
                overClose(mouseX, mouseY) ? RpTheme.PANEL_BORDER_BRIGHT : RpTheme.PANEL_BORDER,
                false);
        String hint = Component.translatable("ccnr_rp.gui.admin.graph.hint").getString();
        List<String> lines = RpTheme.wrapText(font, hint, width - 24);
        int y = height - BAR_HEIGHT / 2 - (lines.size() > 1 ? 11 : 4);
        for (String line : lines) {
            g.drawString(font, line, cx - font.width(line) / 2, y, RpTheme.TEXT_SECONDARY, false);
            y += 14;
        }
    }

    private int legendLine(GuiGraphics g, int right, RelationType type, String key) {
        Component label = Component.translatable(key);
        int x = right - font.width(label);
        drawLine(g, x - 24, 18, x - 6, 18, RpTheme.TEXT_PRIMARY, type);
        g.drawString(font, label, x, 14, RpTheme.TEXT_SECONDARY, false);
        return x - 36;
    }

    /** 样式按屏幕像素计，缩放和平移不会拉伸虚线，图例和实际边共用同一笔画。 */
    private static void drawLine(GuiGraphics g, int x1, int y1, int x2, int y2, int color, RelationType type) {
        int dx = x2 - x1;
        int dy = y2 - y1;
        int steps = Math.max(1, Math.max(Math.abs(dx), Math.abs(dy)));
        boolean friendly = type == RelationType.FRIENDLY;
        if (!friendly) {
            steps = Math.max(1, (int) Math.ceil(Math.hypot(dx, dy)));
        }
        int screenW = g.guiWidth();
        int screenH = g.guiHeight();
        for (int i = 0; i <= steps; i++) {
            if (!friendly && (type == RelationType.HOSTILE ? i % 10 >= 6 : i % 4 != 0)) {
                continue;
            }
            int x = x1 + (int) Math.round((double) dx * i / steps);
            int y = y1 + (int) Math.round((double) dy * i / steps);
            if (x >= 0 && x < screenW && y >= 0 && y < screenH) {
                g.fill(x, y, x + 1, y + 1, color);
            }
        }
    }
}
