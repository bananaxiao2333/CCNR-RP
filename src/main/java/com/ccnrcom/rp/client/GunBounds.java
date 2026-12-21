/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Measure the actual rendered weapon once per selection, including attachments. */
final class GunBounds implements VertexConsumer {
    private double x1 = Double.POSITIVE_INFINITY, y1 = x1, z1 = x1, x2 = -x1, y2 = x2, z2 = x2;

    static GunBounds measure(Minecraft mc, ItemStack stack) {
        GunBounds bounds = new GunBounds();
        mc.getItemRenderer()
                .renderStatic(
                        stack,
                        ItemDisplayContext.FIXED,
                        15728880,
                        OverlayTexture.NO_OVERLAY,
                        new PoseStack(),
                        type -> bounds,
                        mc.level,
                        0);
        if (!(bounds.x2 > bounds.x1)) {
            bounds.vertex(-1.45, -.65, -.2);
            bounds.vertex(.85, .52, .2);
        }
        return bounds;
    }

    float scale(int w, int h) {
        return (float) Math.min(
                w * .86 / Math.max(.3, x2 - x1 + .2 * (z2 - z1)), h * .79 / Math.max(.3, y2 - y1 + .16 * (z2 - z1)));
    }

    void center(PoseStack pose) {
        pose.translate(-(x1 + x2) / 2, -(y1 + y2) / 2, -(z1 + z2) / 2);
    }

    @Override
    public VertexConsumer vertex(double x, double y, double z) {
        if (Double.isFinite(x + y + z)) {
            x1 = Math.min(x1, x);
            y1 = Math.min(y1, y);
            z1 = Math.min(z1, z);
            x2 = Math.max(x2, x);
            y2 = Math.max(y2, y);
            z2 = Math.max(z2, z);
        }
        return this;
    }

    @Override
    public VertexConsumer color(int r, int g, int b, int a) {
        return this;
    }

    @Override
    public VertexConsumer uv(float u, float v) {
        return this;
    }

    @Override
    public VertexConsumer overlayCoords(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer uv2(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer normal(float x, float y, float z) {
        return this;
    }

    @Override
    public void endVertex() {}

    @Override
    public void defaultColor(int r, int g, int b, int a) {}

    @Override
    public void unsetDefaultColor() {}
}
