/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

import com.ccnrcom.rp.profession.ItemStackCodec;
import com.ccnrcom.rp.profession.ProfessionJson;
import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;

/**
 * 右侧 3D 模型预览：真实玩家模型和本次选中的武器库条目，XYZ 锁定正面视角（不跟随鼠标）。
 * 渲染复用原版 InventoryScreen.renderEntityInInventoryFollowsMouse（GUI 摄像机）。注意：该方法第 5/6 个参数是
 * 「鼠标相对模型锚点的像素增量」并按 atan(x/40) 求角，锁定正面视角必须传 0 增量，绝不能传绘制中心 cx/cy。
 */
public final class CharacterPreview {

    private static String cachedId = "";
    private static List<JsonObject> cachedSelection = List.of();
    private static WeakReference<AbstractClientPlayer> cached = new WeakReference<>(null);

    private CharacterPreview() {}

    public static void invalidate() {
        cachedId = "";
        cachedSelection = List.of();
        cached.clear();
    }

    /** 立绘渲染（按 charId/name，供无完整角色 JSON 的场景：装备面板）。XYZ 锁定正面视角（不跟随鼠标）。 */
    public static void renderPortrait(
            GuiGraphics g, int cx, int cy, int scale, String charId, String name, List<JsonObject> selected) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || charId == null || charId.isBlank()) {
            return;
        }
        AbstractClientPlayer p = entity(level, charId, name, selected == null ? List.of() : selected);
        if (p == null) {
            return;
        }
        // (cx, cy) 语义 = 立绘视觉中心：模型从脚底向上画（身高 ≈ 2×scale），脚底下移一个 scale 使人物居中于框；
        // XYZ 锁定：传 0 增量 → 角度为 0（正面、不倾斜）；勿传绘制中心（大像素值会被当增量放大成扭曲）。
        InventoryScreen.renderEntityInInventoryFollowsMouse(g, cx, cy + scale, scale, 0.0F, 0.0F, p);
    }

    private static AbstractClientPlayer entity(ClientLevel level, String id, String name, List<JsonObject> selected) {
        var previous = cached.get();
        if (previous != null && previous.level() == level && cachedId.equals(id) && cachedSelection.equals(selected)) {
            return previous;
        }
        Minecraft mc = Minecraft.getInstance();
        GameProfile gp;
        if (mc.player != null) {
            // 模型统一用「玩家自己的皮肤」：取本地玩家带 textures 的 GameProfile，所有预览模型都显示其本人皮肤。
            gp = mc.player.getGameProfile();
        } else {
            if (name == null || name.isBlank()) {
                name = Component.translatable("ccnr_rp.gui.character.preview_name")
                        .getString();
            }
            gp = new GameProfile(UUID.nameUUIDFromBytes(("ccnr-rp:" + id).getBytes(StandardCharsets.UTF_8)), name);
        }
        PreviewPlayer p = new PreviewPlayer(level, gp);
        // 装备变化只影响预览实体，不改本地玩家背包。
        p.setCustomNameVisible(false);
        p.setCustomName(null);
        equipSelection(p, selected);
        cachedId = id;
        cachedSelection = selected.stream().map(JsonObject::deepCopy).toList();
        cached = new WeakReference<>(p);
        return p;
    }

    /** 护甲和副手按指定槽位展示，背包优先展示武器，其次展示最靠前的物品。 */
    private static void equipSelection(AbstractClientPlayer player, List<JsonObject> selected) {
        ItemStack mainHand = ItemStack.EMPTY;
        int bestRank = Integer.MAX_VALUE;
        for (JsonObject entry : selected) {
            try {
                var item = ProfessionJson.slotFromJson(entry, "armory", new ArrayList<>());
                if (item == null || item.slot() < 0 || item.slot() > 40 || item.count() < 1) continue;
                ItemStack stack = ItemStackCodec.toStack(item);
                if (stack.isEmpty()) continue;
                if (item.slot() >= 36) {
                    player.getInventory().setItem(item.slot(), stack);
                    continue;
                }
                boolean weapon = stack.getItem() instanceof ProjectileWeaponItem
                        || stack.getItem() instanceof SwordItem
                        || stack.getItem() instanceof TridentItem
                        || (stack.hasTag() && stack.getTag().contains("GunId"))
                        || item.item().endsWith("_gun")
                        || item.item().endsWith("_baton");
                int rank = item.slot() + (weapon ? 0 : 36);
                if (rank < bestRank) {
                    mainHand = stack;
                    bestRank = rank;
                }
            } catch (RuntimeException ignored) {
                // 单条预览数据异常时，其他槽位仍然可以显示。
            }
        }
        player.getInventory().setItem(player.getInventory().selected, mainHand);
    }

    /** 预览用假玩家：按角色档案 GameProfile 构造，皮肤回退原版渲染。 */
    static final class PreviewPlayer extends AbstractClientPlayer {
        private final PlayerInfo info;

        PreviewPlayer(ClientLevel level, GameProfile gp) {
            super(level, gp);
            this.info = new PlayerInfo(gp, false);
        }

        @Override
        protected PlayerInfo getPlayerInfo() {
            return info;
        }
    }
}
