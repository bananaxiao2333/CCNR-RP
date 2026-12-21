/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.profession;

import com.ccnrcom.rp.CCNRRPMod;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

/** Server catalog: only registered identifiers, no stacks or attributes are granted. */
public final class Wardrobe {
    private Wardrobe() {}

    public static List<String> slots(int part) {
        return switch (part) {
            case 1 -> List.of("head", "hat");
            case 2 -> List.of("face", "eyes", "mask");
            case 6 -> List.of("necklace", "body", "chest");
            default -> List.of();
        };
    }

    public static boolean accessory(int part) {
        return part == 1 || part == 2 || part == 6;
    }

    public static EquipmentSlot armor(int part) {
        return switch (part) {
            case 0 -> EquipmentSlot.HEAD;
            case 3 -> EquipmentSlot.CHEST;
            case 4 -> EquipmentSlot.LEGS;
            default -> EquipmentSlot.FEET;
        };
    }

    public static ItemStack stack(String id) {
        var key = ResourceLocation.tryParse(id);
        if (key == null || !ForgeRegistries.ITEMS.containsKey(key)) return ItemStack.EMPTY;
        return new ItemStack(ForgeRegistries.ITEMS.getValue(key));
    }

    public static String match(int part, ItemStack stack, LivingEntity player) {
        if (stack.isEmpty() || part < 0 || part > 6) return "";
        if (!accessory(part))
            return stack.getItem() instanceof ArmorItem a && a.getEquipmentSlot() == armor(part) ? "armor" : "";
        if (!ModList.get().isLoaded("curios")) return "";
        return Bridge.match(part, stack, player);
    }

    private static class Bridge {
        static String match(int part, ItemStack stack, LivingEntity p) {
            var options = top.theillusivec4.curios.api.CuriosApi.getItemStackSlots(stack, p);
            for (String id : slots(part)) if (options.containsKey(id)) return id;
            return "";
        }
    }

    private static JsonObject row(int part, String item) {
        var o = new JsonObject();
        o.addProperty("part", part);
        o.addProperty("item", item);
        return o;
    }

    public static JsonArray defaults() {
        var a = new JsonArray();
        a.add(row(1, "cc_rc:industrial_earmuffs"));
        a.add(row(2, "create:goggles"));
        a.add(row(6, "cc_rc:rgb_67_necklace"));
        return a;
    }

    public static ItemStack source(ServerPlayer player, int index, String expected) {
        if (index < 0 || index > 40 || expected == null || expected.isBlank()) return ItemStack.EMPTY;
        var stack = player.getInventory().getItem(index);
        return !stack.isEmpty() && expected.equals(String.valueOf(ForgeRegistries.ITEMS.getKey(stack.getItem())))
                ? stack.copy()
                : ItemStack.EMPTY;
    }

    public static ItemStack source(ServerPlayer player, JsonObject input) {
        if (!input.has("sourceSlot") || !input.has("expectedItem")) return ItemStack.EMPTY;
        return source(
                player,
                input.get("sourceSlot").getAsInt(),
                input.get("expectedItem").getAsString());
    }

    public static String edit(ServerPlayer p, String action, JsonObject input) {
        if (!com.ccnrcom.rp.util.Permissions.canAdmin(p, com.ccnrcom.rp.util.Permissions.ADMIN_FACTION))
            return "denied";
        try {
            int part = input.get("part").getAsInt();
            if (part < 0 || part >= 7) return "invalid";
            var held = source(p, input);
            String id = action.equals("add")
                    ? input.get("expectedItem").getAsString()
                    : input.get("item").getAsString();
            var key = ResourceLocation.tryParse(id);
            if (key == null || id.length() > 128) return "invalid";
            id = key.toString();
            var arr = CCNRRPMod.factions.wardrobe();
            int found = -1;
            for (int i = 0; i < arr.size(); i++) {
                var o = arr.get(i).getAsJsonObject();
                if (part == o.get("part").getAsInt() && id.equals(o.get("item").getAsString())) {
                    found = i;
                    break;
                }
            }
            if (action.equals("add")) {
                if (found >= 0) return "duplicate";
                if (arr.size() >= 96
                        || held.isEmpty()
                        || GunCatalog.reserved(held)
                        || match(part, held, p).isEmpty()) return "invalid";
                var entry = row(part, id);
                String nbt = ItemStackCodec.encodeNbt(held.copyWithCount(1).save(new net.minecraft.nbt.CompoundTag()));
                if (nbt.length() > 32768) return "invalid";
                entry.addProperty("nbt", nbt);
                arr.add(entry);
            } else if (action.equals("delete") && found >= 0) arr.remove(found);
            else return "invalid";
            return CCNRRPMod.factions.saveWardrobe(arr) ? "updated" : "error";
        } catch (RuntimeException bad) {
            return "invalid";
        }
    }
}
