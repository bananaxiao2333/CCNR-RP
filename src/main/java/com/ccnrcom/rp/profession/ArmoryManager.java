/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.profession;

import com.ccnrcom.rp.faction.FactionProfessions;
import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

/** 先在服务端解析本次选择的所有物品，任何一项无效都在清理背包前拒绝整次部署。 */
public final class ArmoryManager {
    private ArmoryManager() {}

    public static boolean validSlot(ItemStack stack, int slot) {
        if (slot < 0 || slot > 40) return false;
        if (slot < 36 || slot == 40) return true;
        return stack.getItem() instanceof ArmorItem armor
                && armor.getEquipmentSlot().getIndex() == slot - 36;
    }

    public static Optional<Map<Integer, ItemStack>> prepare(JsonObject profession, GunCatalog.Selection requested) {
        var choices = FactionProfessions.selectedArmory(profession, requested.items());
        if (choices.isEmpty()) return Optional.empty();
        if (!requested.items().containsAll(requested.tools().keySet())) return Optional.empty();
        Map<Integer, ItemStack> items = new HashMap<>();
        for (var entry : choices.get()) {
            if ("weapon".equals(entry.category()) && !com.ccnrcom.rp.config.CCNRRPConfig.WEAPON_DISTRIBUTION.get())
                return Optional.empty();
            var id = ResourceLocation.tryParse(entry.item());
            if (id == null
                    || !ForgeRegistries.ITEMS.containsKey(id)
                    || (entry.nbt() != null && entry.nbt().length() > 65536)) return Optional.empty();
            try {
                var stack = ItemStackCodec.toStack(
                        new ProfessionJson.SlotItem(entry.slot(), entry.item(), entry.count(), entry.nbt()));
                if (GunCatalog.reserved(stack)
                        || stack.isEmpty()
                        || stack.getCount() != entry.count()
                        || !id.equals(ForgeRegistries.ITEMS.getKey(stack.getItem()))
                        || entry.count() > stack.getMaxStackSize()
                        || !validSlot(stack, entry.slot())) return Optional.empty();
                int dest = entry.slot();
                if (requested.tools().containsKey(entry.id())) {
                    dest = requested.tools().get(entry.id());
                    if (entry.slot() > 35
                            || dest < 0
                            || dest > 8
                            || ArmoryCategory.toolTab(entry.category(), entry.item())
                                    .isEmpty()) return Optional.empty();
                }
                if (items.putIfAbsent(dest, stack) != null) return Optional.empty();
            } catch (RuntimeException invalid) {
                return Optional.empty();
            }
        }
        return GunCatalog.prepare(profession, requested.guns(), items) ? Optional.of(items) : Optional.empty();
    }

    public static void apply(ServerPlayer player, Map<Integer, ItemStack> items) {
        items.forEach(player.getInventory()::setItem);
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
    }
}
