/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/** 称号预览的方块办公室。作为界面第一层调用，返回时已清空房间深度，供人物和控件绘制。 */
public final class TitleRoom {
    private static final float TARGET = 0.94f;
    private static final float PERSON = 1.875f;
    private static final int QUARTZ = 0,
            TILE = 1,
            IRON = 2,
            WOOD = 3,
            DARK = 4,
            PAINT = 5,
            LIGHT = 6,
            BOOKS = 7,
            CABINET = 8,
            GLASS = 9,
            DOOR_TOP = 10,
            DOOR_BASE = 11;
    private static final ResourceLocation[] MATERIALS = {
        block("quartz_block_side"), block("smooth_stone"), block("iron_block"), block("spruce_planks"),
        block("dark_oak_planks"), block("white_concrete"), block("sea_lantern"), block("bookshelf"),
        block("polished_andesite"), block("glass"), block("iron_door_top"), block("iron_door_bottom")
    };
    private static final List<Box> ROOM = build();

    private TitleRoom() {}

    private static ResourceLocation block(String name) {
        return new ResourceLocation("minecraft", "block/" + name);
    }

    /** 右手坐标，Y 向上。相机从 +Z 开始绕原点转动，近裁剪和遮挡均交给 GPU。 */
    public static void render(GuiGraphics g, int w, int h, float yaw, float pitch) {
        if (w <= 0 || h <= 0) return;
        float angle = (float) Math.toRadians(yaw);
        float elevation = (float) Math.toRadians(Math.max(-18, Math.min(18, pitch)));
        float sin = (float) Math.sin(elevation);
        float cos = (float) Math.cos(elevation);
        // 仰视时收短轨道，避免相机穿地板。同步调节焦距，保持角色与地面的比例。
        float radius = sin < 0 ? Math.min(3.85f, (TARGET - 0.22f) / -sin) : 3.85f;
        float horizontal = radius * cos;
        float eyeX = horizontal * (float) Math.sin(angle);
        float eyeY = TARGET + radius * sin;
        float eyeZ = horizontal * (float) Math.cos(angle);
        float focal = 0.17f * (radius + TARGET * sin) / (TARGET * cos);
        Matrix4f projection =
                new Matrix4f().perspective((float) (2 * Math.atan(0.5 / focal)), w / (float) h, 0.04f, 32f);
        // 中心位于屏幕高度的 56.5%，地面原点投影恰好位于 73.5%。
        projection.m21(0.13f);
        projection.lookAt(eyeX, eyeY, eyeZ, 0, TARGET, 0, 0, 1, 0);

        g.flush();
        var atlas = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS);
        TextureAtlasSprite[] sprites = new TextureAtlasSprite[MATERIALS.length];
        for (int i = 0; i < sprites.length; i++) sprites[i] = atlas.apply(MATERIALS[i]);
        var oldProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        var sorting = RenderSystem.getVertexSorting();
        var shader = RenderSystem.getShader();
        int texture = RenderSystem.getShaderTexture(0);
        float[] tint = RenderSystem.getShaderColor().clone();
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean mask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        int func = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        var view = RenderSystem.getModelViewStack();
        view.pushPose();
        try {
            view.setIdentity();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection, VertexSorting.DISTANCE_TO_ORIGIN);
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.disableCull();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            BufferBuilder buffer = Tesselator.getInstance().getBuilder();
            buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (Box box : ROOM) box.draw(buffer, sprites[box.material], eyeX, eyeY, eyeZ);
            BufferUploader.drawWithShader(buffer.end());
        } finally {
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            RenderSystem.depthMask(mask);
            RenderSystem.depthFunc(func);
            if (!depth) RenderSystem.disableDepthTest();
            if (cull) RenderSystem.enableCull();
            RenderSystem.setShaderColor(tint[0], tint[1], tint[2], tint[3]);
            RenderSystem.setShaderTexture(0, texture);
            RenderSystem.setShader(() -> shader);
            view.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(oldProjection, sorting);
        }
    }

    /** 室内留出半径四格的观察空间。观察窗后有独立机房，转动时可看到视差。 */
    private static List<Box> build() {
        var room = new ArrayList<Box>();
        for (int x = -6; x < 6; x++) {
            for (int z = -6; z < 6; z++) {
                boolean edge = x == -6 || z == -6 || x == 5 || z == 5;
                add(room, TILE, edge ? 0xA5ACAF : 0xBEC4C5, x, -1, z, 1, 1, 1);
                boolean light = (x == -4 || x == -2 || x == 1 || x == 3) && z >= -5 && z <= 4 && z != -1;
                add(room, light ? LIGHT : IRON, light ? 0xFFFFFF : 0xB7BEC1, x, 4, z, 1, 1, 1);
            }
        }
        for (int i = -6; i < 6; i++) {
            for (int y = 0; y < 4; y++) {
                int m = y == 0 ? WOOD : QUARTZ;
                int tint = y == 0 ? 0xD5CDC2 : 0xE4E8EB;
                add(room, m, tint, i, y, 6, 1, 1, 1);
                add(room, m, tint, -7, y, i, 1, 1, 1);
                add(room, m, tint, 6, y, i, 1, 1, 1);
                if (i < -4 || i >= 4 || y == 0 || y == 3) {
                    add(room, m, tint, i, y, -7, 1, 1, 1);
                } else {
                    add(room, GLASS, 0xD0EAFF, i, y, -6.15, 1, 1, 0.02);
                }
            }
        }
        for (int i = -6; i < 6; i++) {
            add(room, DARK, 0xB8B8B8, i, 0, -6, 1, 0.12, 0.05);
            add(room, DARK, 0xB8B8B8, i, 0, 5.95, 1, 0.12, 0.05);
            add(room, DARK, 0xB8B8B8, -6, 0, i, 0.05, 0.12, 1);
            add(room, DARK, 0xB8B8B8, 5.95, 0, i, 0.05, 0.12, 1);
        }
        for (int x = -4; x <= 4; x += 2) add(room, PAINT, 0x465A65, x - 0.05, 1, -6.12, 0.10, 2, 0.18);
        for (int y : new int[] {1, 3}) add(room, PAINT, 0x465A65, -4.1, y - 0.07, -6.2, 8.2, 0.14, 0.38);
        add(room, PAINT, 0x819CA9, -4, 1, -7.1, 8, 0.04, 1);
        add(room, PAINT, 0x728591, -4, 2.96, -7.1, 8, 0.04, 1);
        add(room, PAINT, 0x4F6C79, -9, 0, -10, 18, 5, 0.1);
        add(room, PAINT, 0x425B69, -9, 0, -10, 18, 0.15, 4);
        add(room, PAINT, 0x70858D, -9, 3.9, -10, 18, 0.1, 4);
        for (int x : new int[] {-9, 9}) add(room, PAINT, 0x58717F, x, 0, -10, 0.1, 4, 4);
        for (int x = -8; x < 8; x += 2) {
            add(room, IRON, 0x7894A1, x, 0, -9.6, 1, 3.3, 1);
            add(room, PAINT, 0x2C404D, x + 0.09, 1.1, -8.59, 0.82, 1.42, 0.04);
            for (int j = 0; j < 4; j++) add(room, PAINT, 0x8CAEB9, x + 0.17, 1.3 + j * 0.32, -8.54, 0.66, 0.065, 0.04);
        }
        desk(room, -3.15);
        desk(room, 3.15);
        for (int i = 0; i < 4; i++) {
            double z = -3.9 + i * 1.04;
            add(room, IRON, 0xAFBABA, 5.16, 0, z, 0.8, 2.25, 1);
            for (int j = 0; j < 4; j++) {
                add(room, PAINT, 0xADB3B3, 5.12, 0.08 + j * 0.54, z + 0.05, 0.05, 0.5, 0.9);
                add(room, PAINT, 0x414748, 5.065, 0.43 + j * 0.54, z + 0.37, 0.055, 0.07, 0.26);
            }
        }
        for (int i = -2; i <= 1; i++) {
            for (int y = 0; y < 3; y++) add(room, BOOKS, 0xC0BFBA, -5.99, y, i, 0.85, 1, 1);
        }
        for (int i = -1; i < 1; i++) {
            add(room, PAINT, 0x303C43, i, 0, 5.74, 1, 2.18, 0.2);
            add(room, DOOR_TOP, 0xDEDEDE, i, 1, 5.71, 1, 1, 0.03);
            add(room, DOOR_BASE, 0xDEDEDE, i, 0, 5.71, 1, 1, 0.03);
        }
        add(room, LIGHT, 0xCDEAD9, -0.42, 2.31, 5.9, 0.84, 0.21, 0.08);
        for (int side : new int[] {-1, 1}) {
            double x = side * 3.7;
            add(room, DARK, 0xCACACA, x - 1.35, 0, 5.08, 2.7, 0.42, 0.8);
            for (int i = -1; i <= 1; i++) {
                add(room, PAINT, 0x4C6068, x + i * 0.88 - 0.425, 0.42, 5.05, 0.85, 0.19, 0.83);
                add(room, PAINT, 0x3E505A, x + i * 0.88 - 0.425, 0.61, 5.7, 0.85, 0.7, 0.18);
            }
            add(room, WOOD, 0xD9D1C2, x - 1.05, 1.64, 5.89, 2.1, 1.15, 0.1);
            for (int i = 0; i < 3; i++)
                add(room, QUARTZ, 0xF5F2EC, x - 0.88 + i * 0.61, 1.8 + i * 0.06, 5.86, 0.51, 0.69, 0.03);
        }
        return List.copyOf(room);
    }

    private static void desk(List<Box> room, double x) {
        for (int side : new int[] {-1, 1})
            add(room, CABINET, 0xB0B7BB, x + side * 1.06 - 0.22, 0, -5.76, 0.44, 0.86, 0.87);
        add(room, WOOD, 0xE8DFD0, x - 1.42, 0.86, -5.87, 2.84, 0.15, 1.14);
        add(room, PAINT, 0x32393C, x - 0.27, 1.01, -5.63, 0.54, 0.05, 0.34);
        add(room, PAINT, 0x3A4143, x - 0.065, 1.06, -5.55, 0.13, 0.23, 0.13);
        add(room, PAINT, 0x20272A, x - 0.58, 1.22, -5.55, 1.16, 0.72, 0.11);
        add(room, PAINT, 0x344E5E, x - 0.52, 1.28, -5.44, 1.04, 0.6, 0.02);
        for (int i = 0; i < 4; i++)
            add(room, PAINT, 0x9BC2CE, x - 0.45, 1.74 - i * 0.115, -5.42, 0.43 + (i % 3) * 0.14, 0.034, 0.012);
        add(room, PAINT, 0x333B3E, x - 0.41, 1.01, -5.19, 0.82, 0.056, 0.28);
        add(room, QUARTZ, 0xDDDEDA, x + 0.84, 1.01, -5.50, 0.4, 0.086, 0.55);
        add(room, PAINT, 0x3B4245, x - 0.32, 0, -4.68, 0.64, 0.09, 0.64);
        add(room, IRON, 0xA1A6A8, x - 0.08, 0.09, -4.44, 0.16, 0.46, 0.16);
        add(room, PAINT, 0x414E53, x - 0.41, 0.55, -4.73, 0.82, 0.16, 0.8);
        add(room, PAINT, 0x38434A, x - 0.39, 0.71, -4.06, 0.78, 0.89, 0.14);
    }

    private static void add(
            List<Box> room, int material, int color, double x, double y, double z, double w, double h, double d) {
        room.add(new Box(material, color, x, y, z, x + w, y + h, z + d));
    }

    private record Box(int material, int color, double x, double y, double z, double X, double Y, double Z) {
        void draw(BufferBuilder b, TextureAtlasSprite sprite, float eyeX, float eyeY, float eyeZ) {
            int side = material == LIGHT ? 255 : 202;
            if (eyeX < x) face(b, sprite, side, x, Y, z, 0, 0, Z - z, 0, y - Y, 0);
            if (eyeX > X) face(b, sprite, side, X, Y, Z, 0, 0, z - Z, 0, y - Y, 0);
            if (eyeY < y) face(b, sprite, material == LIGHT ? 255 : 217, x, y, Z, X - x, 0, 0, 0, 0, z - Z);
            if (eyeY > Y) face(b, sprite, 255, x, Y, z, X - x, 0, 0, 0, 0, Z - z);
            if (eyeZ < z) face(b, sprite, 224, X, Y, z, x - X, 0, 0, 0, y - Y, 0);
            if (eyeZ > Z) face(b, sprite, 238, x, Y, Z, X - x, 0, 0, 0, y - Y, 0);
        }

        private void face(
                BufferBuilder b,
                TextureAtlasSprite s,
                int light,
                double ax,
                double ay,
                double az,
                double ux,
                double uy,
                double uz,
                double vx,
                double vy,
                double vz) {
            int red = (color >> 16 & 255) * light / 255;
            int green = (color >> 8 & 255) * light / 255;
            int blue = (color & 255) * light / 255;
            float u = s.getU(0.04), v = s.getV(0.04), u1 = s.getU(15.96), v1 = s.getV(15.96);
            b.vertex(ax, ay, az).uv(u, v).color(red, green, blue, 255).endVertex();
            b.vertex(ax + vx, ay + vy, az + vz)
                    .uv(u, v1)
                    .color(red, green, blue, 255)
                    .endVertex();
            b.vertex(ax + ux + vx, ay + uy + vy, az + uz + vz)
                    .uv(u1, v1)
                    .color(red, green, blue, 255)
                    .endVertex();
            b.vertex(ax + ux, ay + uy, az + uz)
                    .uv(u1, v)
                    .color(red, green, blue, 255)
                    .endVertex();
        }
    }
}
