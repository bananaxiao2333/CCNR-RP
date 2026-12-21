/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/** 仅绘制服务端同步的已部署玩家。佩戴称号时在真实玩家名和职业上方加一行称号。 */
public final class PlayerNametagRenderer {

    private static final float TITLE_SCALE = 0.75F;
    private static final float NAME_SCALE = 1.4F;
    private static final float PROFESSION_Y = 15.0F;

    // ---- 缩放（仿原版名字牌）----
    /** 世界缩放（原版名字牌同款：文字/几何整体缩放，远小近大）。 */
    private static final float TAG_SCALE = -0.025F;

    private static final int COLOR_NAME = 0xFFFFFFFF;
    private static final int COLOR_OUTLINE = 0xFF101010;

    private PlayerNametagRenderer() {}

    private static boolean blocked(Camera camera, Entity player, Vec3 target) {
        ClipContext ray = new ClipContext(
                camera.getPosition(), target, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, camera.getEntity());
        return player.level().clip(ray).getType() != HitResult.Type.MISS;
    }

    /** 原版名字牌带透墙绘制层，已部署玩家在被遮挡时须直接取消。 */
    static boolean hideVanillaName(AbstractClientPlayer player, float partialTick) {
        ClientCharacterState.PlayerTag tag = ClientCharacterState.playerTag(player.getStringUUID());
        if (tag == null) {
            return false;
        }
        if (player.isInvisible() || ClientCharacterState.nametagEnabled()) {
            return true;
        }
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        return blocked(camera, player, player.getEyePosition(partialTick))
                || blocked(camera, player, player.getPosition(partialTick).add(0, player.getNameTagOffsetY(), 0));
    }

    /** 世界空间渲染：RenderLevelStageEvent.AFTER_ENTITIES。 */
    public static void renderWorld(PoseStack poseStack, Camera cam, float partialTick, MultiBufferSource buffer) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.font == null || cam == null) {
            return;
        }
        if (!ClientCharacterState.nametagEnabled()) {
            return; // 服务端配置：头顶悬浮标签总开关关闭
        }
        Font font = mc.font;
        Vec3 camPos = cam.getPosition();
        Quaternionf camRot = mc.getEntityRenderDispatcher().cameraOrientation();
        double tagOffset = ClientCharacterState.nametagOffset();
        float titleY = -13.0F;
        Vec3 up = new Vec3(cam.getUpVector());
        Vec3 professionOffset = up.scale(TAG_SCALE * PROFESSION_Y);
        Vec3 titleOffset = up.scale(TAG_SCALE * titleY);
        for (AbstractClientPlayer other : mc.level.players()) {
            if (other instanceof CharacterPreview.PreviewPlayer || other.isInvisible() || !isInView(mc, other)) {
                continue;
            }
            ClientCharacterState.PlayerTag tag = ClientCharacterState.playerTag(other.getStringUUID());
            if (tag == null || (other == cam.getEntity() && !cam.isDetached())) {
                continue;
            }
            boolean hasTitle = !tag.title().isBlank();
            Vec3 anchor = other.getPosition(partialTick).add(0, other.getBbHeight() + tagOffset, 0);
            if (blocked(cam, other, other.getEyePosition(partialTick))
                    || blocked(cam, other, anchor)
                    || blocked(cam, other, anchor.add(professionOffset))
                    || (hasTitle && blocked(cam, other, anchor.add(titleOffset)))) {
                continue;
            }
            poseStack.pushPose();
            poseStack.translate(anchor.x - camPos.x, anchor.y - camPos.y, anchor.z - camPos.z);
            poseStack.mulPose(camRot);
            poseStack.scale(TAG_SCALE, TAG_SCALE, -TAG_SCALE);
            Matrix4f matrix = poseStack.last().pose();
            if (hasTitle) {
                Matrix4f titleMatrix =
                        new Matrix4f(matrix).translate(0, titleY, 0).scale(TITLE_SCALE);
                Component title = Component.literal("• " + tag.title() + " •");
                drawOutlined(font, titleMatrix, buffer, title, -font.width(title) / 2.0F, tag.titleColor());
            }
            Component name =
                    Component.literal(other.getGameProfile().getName()).withStyle(net.minecraft.ChatFormatting.BOLD);
            drawOutlined(
                    font, new Matrix4f(matrix).scale(NAME_SCALE), buffer, name, -font.width(name) / 2.0F, COLOR_NAME);
            Component profession = Component.literal(professionDisplay(tag.professionId()));
            Matrix4f professionMatrix = new Matrix4f(matrix).translate(0, PROFESSION_Y, 0);
            drawOutlined(
                    font, professionMatrix, buffer, profession, -font.width(profession) / 2.0F, tag.professionColor());
            poseStack.popPose();
        }
    }

    /** 原版描边保留深度测试，行中心与遮挡射线的落点一致。 */
    private static void drawOutlined(
            Font font, Matrix4f matrix, MultiBufferSource buffer, Component text, float x, int color) {
        font.drawInBatch8xOutline(
                text.getVisualOrderText(),
                x,
                -font.lineHeight / 2.0F,
                color,
                COLOR_OUTLINE,
                matrix,
                buffer,
                LightTexture.FULL_BRIGHT);
    }

    private static boolean isInView(Minecraft mc, Entity e) {
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        double dist = mc.gameRenderer.getRenderDistance();
        return e.distanceToSqr(cam) < dist * dist;
    }

    private static String professionDisplay(String professionId) {
        if (professionId == null || professionId.isBlank()) {
            return "?";
        }
        return ClientCharacterState.professionName(professionId);
    }
}
