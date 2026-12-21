/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.profession;

import com.ccnrcom.rp.CCNRRPMod;
import com.ccnrcom.rp.client.ClientCharacterState;
import com.ccnrcom.rp.status.CharacterStatus;
import com.tacz.guns.api.event.common.GunFireEvent;
import com.tacz.guns.api.event.common.GunShootEvent;
import com.tacz.guns.api.item.IGun;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

/** 按开火当时的阵营判定，枪械的取得途径不影响权限。 */
@Mod.EventBusSubscriber(modid = CCNRRPMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class FirearmPolicy {
    private FirearmPolicy() {}

    public static boolean allowed(String factionId) {
        return "admin_hq".equals(factionId) || "qdf".equals(factionId) || "raiders".equals(factionId);
    }

    public static boolean permitted(ServerPlayer player) {
        if (player == null || player.isSpectator()) return false;
        String uuid = player.getUUID().toString();
        var users = CCNRRPMod.users;
        return users != null && users.isAlive(uuid) && allowed(users.factionId(uuid));
    }

    public static boolean isFirearm(ItemStack stack) {
        return ModList.get().isLoaded("tacz") && TaCZ.isGun(stack);
    }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        if (ModList.get().isLoaded("tacz")) {
            event.enqueueWork(() -> MinecraftForge.EVENT_BUS.register(TaCZ.class));
        }
    }

    /** TaCZ 的类型只出现在这个延迟注册的类中，无模组时不解析其事件签名。 */
    public static final class TaCZ {
        private TaCZ() {}

        static boolean isGun(ItemStack stack) {
            return stack != null && !stack.isEmpty() && IGun.getIGunOrNull(stack) != null;
        }

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public static void onShoot(GunShootEvent event) {
            check(event, event.getShooter(), event.getGunItemStack(), event.getLogicalSide());
        }

        /** 连发期间可能切换阵营，每一发在消耗弹药和生成弹丸之前重新检查。 */
        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public static void onFire(GunFireEvent event) {
            check(event, event.getShooter(), event.getGunItemStack(), event.getLogicalSide());
        }

        private static void check(Event event, LivingEntity shooter, ItemStack stack, LogicalSide side) {
            if (!isGun(stack)) return;
            if (side == LogicalSide.SERVER) {
                if (shooter instanceof ServerPlayer player && !permitted(player)) {
                    event.setCanceled(true);
                    player.displayClientMessage(Component.translatable("ccnr_rp.armory.fire_denied"), true);
                }
            } else if (side == LogicalSide.CLIENT) {
                LocalView.check(event, shooter);
            }
        }
    }

    /** 只抑制本人的开火预测，其他玩家的开火音效与动作仍由服务端同步。 */
    private static final class LocalView {
        private static long nextHint;

        static void check(Event event, LivingEntity shooter) {
            var player = net.minecraft.client.Minecraft.getInstance().player;
            if (player == null || shooter != player) return;
            boolean canFire = ClientCharacterState.userStatus() == CharacterStatus.ALIVE
                    && allowed(ClientCharacterState.userFactionId());
            if (canFire && !player.isSpectator()) return;
            event.setCanceled(true);
            long now = net.minecraft.Util.getMillis();
            if (now >= nextHint) {
                player.displayClientMessage(Component.translatable("ccnr_rp.armory.fire_denied"), true);
                nextHint = now + 1000;
            }
        }
    }
}
