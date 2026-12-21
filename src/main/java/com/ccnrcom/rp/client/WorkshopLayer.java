/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;

/** Geometry is shared between thumbnails and the animated player layer. */
public final class WorkshopLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final ResourceLocation WHITE = new ResourceLocation("ccnr_rp", "textures/gui/outfit_white.png");
    private static final int TINT = -1, INK = 0x21262c, METAL = 0xa5b0b8, SILVER = 0xe1e5df;

    private record Part(ModelPart.Cube box, int rgb, int limb) {}

    private static final List<List<Part>> MODELS = new ArrayList<>();

    static {
        for (int i = 0; i < 7; i++) for (int v = 0; v < 2; v++) MODELS.add(build(i, v == 1));
    }

    private final PlayerRenderer parent;

    public WorkshopLayer(PlayerRenderer parent) {
        super(parent);
        this.parent = parent;
    }

    private static class Shape extends ArrayList<Part> {
        int limb;

        void box(int tint, float x, float y, float z, float w, float h, float d) {
            add(new Part(
                    new ModelPart.Cube(
                            0,
                            0,
                            x - w / 2,
                            y - h / 2,
                            z - d / 2,
                            w,
                            h,
                            d,
                            0,
                            0,
                            0,
                            false,
                            64,
                            64,
                            EnumSet.allOf(Direction.class)),
                    tint,
                    limb));
        }
    }

    private static List<Part> build(int slot, boolean alt) {
        Shape s = new Shape();
        switch (slot) {
            case 0 -> {
                s.box(TINT, 0, -7.6f, 0, 9.4f, 2.9f, 9.4f);
                s.box(TINT, 0, -9.1f, 0, 7.8f, .65f, 7.8f);
                if (alt) {
                    s.box(TINT, 0, -6.25f, -5.6f, 8, .43f, 3.6f);
                    s.box(SILVER, 0, -7.55f, -4.76f, 2, 1, .18f);
                } else {
                    s.box(TINT, 0, -6.15f, -.4f, 10, .55f, 10.8f);
                    s.box(TINT, 0, -9.5f, 0, 1.7f, .38f, 7);
                    s.box(INK, 0, -7.3f, -4.78f, 2.4f, .9f, .2f);
                    s.box(METAL, 0, -7.3f, -4.92f, .9f, .52f, .12f);
                }
            }
            case 1 -> {
                for (int side : new int[] {-1, 1}) {
                    s.box(INK, side * 4.92f, -5, 0, .5f, 3.6f, .75f);
                    s.box(INK, side * 4.82f, -3.3f, 0, .9f, 3.25f, 2.8f);
                    s.box(TINT, side * 5.54f, -3.3f, 0, .85f, 2.8f, 2.45f);
                    s.box(METAL, side * 6, -3.4f, 0, .16f, .7f, 1.1f);
                }
                if (alt) {
                    s.box(INK, 5, -2, -2.5f, .3f, .3f, 5);
                    s.box(INK, 3.5f, -1.9f, -5, 3.3f, .3f, .3f);
                    s.box(TINT, 1.7f, -2, -5, .85f, .6f, .6f);
                }
            }
            case 2 -> {
                if (!alt) {
                    s.box(INK, 0, -3.72f, -4.58f, 8.6f, 1.92f, .38f);
                    for (int side : new int[] {-1, 1}) {
                        s.box(TINT, side * 2, -3.72f, -4.82f, 3.34f, 1.43f, .2f);
                        s.box(SILVER, side * 2.6f, -4.1f, -4.96f, .85f, .28f, .12f);
                        s.box(INK, side * 4.37f, -3.85f, -2.54f, .35f, .5f, 4.1f);
                    }
                } else {
                    s.box(TINT, 0, -1.42f, -4.55f, 6.8f, 2.6f, .6f);
                    s.box(TINT, 0, -1.42f, -5, 4.8f, 2.35f, .58f);
                    s.box(METAL, 0, -2.1f, -5.34f, 2.8f, .26f, .15f);
                    for (int side : new int[] {-1, 1}) s.box(INK, side * 3.6f, -1.4f, -4.45f, 1, .36f, .28f);
                }
            }
            case 3 -> {
                s.box(TINT, 0, 5.55f, 0, 8.72f, 11.5f, 4.72f);
                s.box(INK, 0, 5.5f, -2.42f, .4f, 11.2f, .13f);
                s.box(INK, 0, .52f, -2.45f, 2.15f, 1.14f, .2f);
                if (alt) {
                    for (int k : new int[] {-1, 1}) s.box(SILVER, k * 2.5f, 4.6f, 0, 1.25f, 9.5f, 4.86f);
                    s.box(SILVER, 0, 8.5f, 0, 8.88f, 1.23f, 4.94f);
                    s.box(INK, 0, 10.95f, 0, 8.84f, .82f, 4.84f);
                } else {
                    s.box(INK, 2.1f, 4.12f, -2.46f, 2.4f, .45f, .17f);
                    s.box(METAL, 2.1f, 4.94f, -2.48f, 2, 1, .21f);
                }
                for (int side : new int[] {-1, 1}) {
                    s.limb = side;
                    s.box(TINT, 0, alt ? 3.2f : 1, 0, 4.65f, alt ? 11 : 6.55f, 4.65f);
                    s.box(alt ? SILVER : INK, 0, alt ? 5.7f : 3.88f, 0, 4.76f, alt ? 1.2f : .7f, 4.77f);
                }
            }
            case 4, 5 -> {
                for (int side : new int[] {-1, 1}) {
                    s.limb = side;
                    if (slot == 4) {
                        s.box(TINT, 0, 5.35f, 0, 4.48f, 11.25f, 4.68f);
                        s.box(INK, 0, .5f, 0, 4.55f, 1, 4.78f);
                        s.box(TINT, side * 2.25f, 3.2f, 0, .72f, 2.5f, 2.7f);
                        if (alt) {
                            s.box(INK, 0, 6.35f, -2.45f, 3.3f, 2.8f, .52f);
                            s.box(METAL, 0, 6.35f, -2.75f, 2.2f, .42f, .15f);
                        }
                    } else {
                        s.box(TINT, 0, alt ? 9.7f : 10.7f, 0, 4.69f, alt ? 4.4f : 2.5f, 4.93f);
                        s.box(TINT, 0, 10.97f, -1, 4.74f, 1.56f, 3.72f);
                        s.box(INK, 0, 11.85f, -.24f, 4.86f, .5f, 5.5f);
                        s.box(METAL, 0, 10.24f, -2.58f, 2, .32f, .3f);
                    }
                }
            }
            case 6 -> {
                for (int side : new int[] {-1, 1}) {
                    s.box(TINT, side * 1.6f, 1.3f, -2.67f, .64f, 2.7f, .3f);
                    s.box(TINT, side * .91f, 2.97f, -2.67f, .73f, 1.1f, .3f);
                }
                s.box(TINT, 0, 4.86f, -2.8f, alt ? 3.6f : 3.08f, alt ? 2.9f : 3.64f, .63f);
                if (alt) {
                    s.box(INK, 0, 4.86f, -3.37f, 3, 2.58f, .65f);
                    s.box(0xffefae, 0, 4.86f, -3.77f, 2.2f, 1.76f, .22f);
                } else {
                    s.box(SILVER, 0, 5, -3.2f, 2.5f, 2.68f, .2f);
                    s.box(0x416782, -.5f, 4.65f, -3.32f, .95f, 1.12f, .1f);
                    s.box(INK, 0, 5.78f, -3.32f, 1.91f, .23f, .1f);
                }
            }
        }
        return List.copyOf(s);
    }

    private static void draw(Part part, PoseStack pose, VertexConsumer out, int light, int color) {
        int rgb = part.rgb == TINT ? color : part.rgb;
        part.box.compile(
                pose.last(),
                out,
                light,
                OverlayTexture.NO_OVERLAY,
                ((rgb >> 16) & 255) / 255f,
                ((rgb >> 8) & 255) / 255f,
                (rgb & 255) / 255f,
                1);
    }

    @Override
    public void render(
            PoseStack pose,
            MultiBufferSource buffers,
            int light,
            AbstractClientPlayer player,
            float swing,
            float amount,
            float partial,
            float age,
            float headYaw,
            float headPitch) {
        var outfit = WorkshopOutfit.forPlayer(player);
        if (outfit == null || player.isInvisible() || player.isSpectator()) return;
        var m = getParentModel();
        for (int slot = 0; slot < 7; slot++) {
            var entry = outfit.entry(slot);
            if (entry == null) continue;
            var piece = entry.piece();
            if (!entry.stack().isEmpty()) {
                if (entry.slot().equals("armor")) continue;
                if (CurioVisual.draw(
                        entry, player, pose, parent, buffers, light, swing, amount, partial, age, headYaw, headPitch))
                    continue;
            } else if (!player.getItemBySlot(WorkshopOutfit.armor(slot)).isEmpty()) continue;
            VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
            for (Part part : MODELS.get(slot * 2 + piece.variant())) {
                ModelPart bone = slot < 3
                        ? m.head
                        : part.limb == 0
                                ? m.body
                                : slot == 3
                                        ? (part.limb > 0 ? m.leftArm : m.rightArm)
                                        : (part.limb > 0 ? m.leftLeg : m.rightLeg);
                if (!bone.visible) continue;
                pose.pushPose();
                bone.translateAndRotate(pose);
                draw(part, pose, out, light, WorkshopOutfit.COLORS[slot][piece.variant()]);
                pose.popPose();
            }
        }
    }

    private static final class CurioVisual {
        static boolean draw(
                WorkshopOutfit.Entry e,
                AbstractClientPlayer p,
                PoseStack pose,
                PlayerRenderer parent,
                MultiBufferSource buffers,
                int light,
                float swing,
                float amount,
                float partial,
                float age,
                float yaw,
                float pitch) {
            var renderer = top.theillusivec4.curios.api.client.CuriosRendererRegistry.getRenderer(
                    e.stack().getItem());
            if (renderer.isEmpty()) return false;
            pose.pushPose();
            try {
                renderer.get()
                        .render(
                                e.stack(),
                                new top.theillusivec4.curios.api.SlotContext(e.slot(), p, 0, true, true),
                                pose,
                                parent,
                                buffers,
                                light,
                                swing,
                                amount,
                                partial,
                                age,
                                yaw,
                                pitch);
            } finally {
                pose.popPose();
            }
            return true;
        }
    }

    static void thumbnail(GuiGraphics g, int slot, int variant, int color, int cx, int cy, int size) {
        g.flush();
        var p = g.pose();
        p.pushPose();
        p.translate(cx, cy, 60);
        float scale = size * 16f / (slot == 3 ? 21 : slot == 6 ? 9 : 15);
        p.scale(scale, scale, -scale);
        p.mulPose(Axis.XP.rotationDegrees(13));
        p.mulPose(Axis.YP.rotationDegrees(-24));
        float centerY =
                switch (slot) {
                    case 0 -> -7;
                    case 1 -> -4;
                    case 2 -> variant == 0 ? -3.7f : -1.4f;
                    case 3, 4 -> 5.7f;
                    case 5 -> 10;
                    default -> 3.4f;
                };
        p.translate(0, -centerY / 16f, slot == 2 ? 4f / 16 : slot == 6 ? 3f / 16 : 0);
        com.mojang.blaze3d.platform.Lighting.setupForEntityInInventory();
        var out = g.bufferSource().getBuffer(RenderType.entityCutoutNoCull(WHITE));
        for (Part part : MODELS.get(slot * 2 + variant)) {
            p.pushPose();
            p.translate(part.limb * (slot == 3 ? 5.4f : 2.1f) / 16f, slot == 3 && part.limb != 0 ? 2f / 16 : 0, 0);
            draw(part, p, out, 15728880, color);
            p.popPose();
        }
        g.flush();
        p.popPose();
        com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
    }
}
