/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.profession;

import com.ccnrcom.rp.CCNRRPMod;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Server-thread wardrobe operations. Presets carry choices only, never client-authored stacks. */
public final class WearService {
    private static final String CLAIMS = "ccnr_rp:wear_claims";
    private static final int ARMOR = (1 << 0) | (1 << 3) | (1 << 4) | (1 << 5);

    private WearService() {}

    /** Validate all presets without requiring their slots to be free at save time. */
    public static boolean valid(ServerPlayer p, JsonObject gear) {
        return resolve(p, gear) != null;
    }

    public static boolean apply(ServerPlayer p, JsonObject gear) {
        return wear(p, gear, false);
    }

    /** Only after the server has accepted a deployment and cleared ordinary inventory and armor. */
    public static boolean applyDeployment(ServerPlayer p, JsonObject gear) {
        return wear(p, gear, true);
    }

    private static int index(JsonElement value, int limit) {
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) return -1;
        String text = value.getAsString();
        if (text.length() != 1) return -1;
        int n = text.charAt(0) - '0';
        return n >= 0 && n < limit ? n : -1;
    }

    private static ItemStack[] resolve(ServerPlayer p, JsonObject gear) {
        if (p == null || gear == null || !p.serverLevel().getServer().isSameThread()) return null;
        try {
            int active = index(gear.get("active"), 5);
            JsonArray sets = gear.getAsJsonArray("sets");
            if (active < 0 || sets.size() != 5) return null;
            var catalog = CCNRRPMod.factions.wardrobe();
            ItemStack[] selected = new ItemStack[7];
            for (int i = 0; i < sets.size(); i++) {
                var pieces = sets.get(i).getAsJsonArray();
                if (pieces.size() != selected.length) return null;
                for (int part = 0; part < selected.length; part++) {
                    if (pieces.get(part).isJsonNull()) continue;
                    var choice = pieces.get(part).getAsJsonObject();
                    int variant = index(choice.get("variant"), 2);
                    if (variant < 0 || choice.size() != (choice.has("item") ? 2 : 1)) return null;
                    if (choice.has("item") && !choice.getAsJsonPrimitive("item").isString()) return null;
                    String id = choice.has("item") ? choice.get("item").getAsString() : "";
                    if (id.length() > 128 || (!id.isEmpty() && variant != 0)) return null;
                    ItemStack stack = id.isEmpty() ? builtin(part, variant) : sample(catalog, part, id);
                    if (Wardrobe.match(part, stack, p).isEmpty()) return null;
                    if (i == active) selected[part] = stack;
                }
            }
            return selected;
        } catch (RuntimeException malformed) {
            return null;
        }
    }

    private static ItemStack builtin(int part, int variant) {
        boolean iron = variant == 1;
        return switch (part) {
            case 0 -> new ItemStack(iron ? Items.IRON_HELMET : Items.LEATHER_HELMET);
            case 3 -> new ItemStack(iron ? Items.IRON_CHESTPLATE : Items.LEATHER_CHESTPLATE);
            case 4 -> new ItemStack(iron ? Items.IRON_LEGGINGS : Items.LEATHER_LEGGINGS);
            case 5 -> new ItemStack(iron ? Items.IRON_BOOTS : Items.LEATHER_BOOTS);
            default -> ItemStack.EMPTY;
        };
    }

    private static ItemStack sample(JsonArray catalog, int part, String id) {
        for (var element : catalog) {
            var row = element.getAsJsonObject();
            if (index(row.get("part"), 7) != part || !id.equals(row.get("item").getAsString())) continue;
            var registered = Wardrobe.stack(id);
            if (registered.isEmpty() || !row.has("nbt")) return registered;
            var full = ItemStack.of(ItemStackCodec.decodeNbt(row.get("nbt").getAsString()));
            if (full.isEmpty() || !full.is(registered.getItem())) return ItemStack.EMPTY;
            full.setCount(1);
            return full;
        }
        return ItemStack.EMPTY;
    }

    private record Slot(Supplier<ItemStack> read, Consumer<ItemStack> write) {}

    private record Move(Slot slot, ItemStack stack, int source) {}

    private static boolean wear(ServerPlayer p, JsonObject gear, boolean deployment) {
        var selected = resolve(p, gear);
        if (selected == null || !p.isAlive() || p.isRemoved()) return false;
        CompoundTag data = p.getPersistentData();
        CompoundTag persisted = data.getCompound(Player.PERSISTED_NBT_TAG);
        int claims = persisted.getInt(CLAIMS);
        if (deployment) claims &= ~ARMOR;
        var inventory = p.getInventory();
        int[] reserved = new int[inventory.items.size()];
        List<Move> moves = new ArrayList<>();
        for (int part = 0; part < selected.length; part++) {
            var sample = selected[part];
            if (sample == null) continue;
            int source = -1;
            for (int i = 0; i < reserved.length; i++) {
                var owned = inventory.getItem(i);
                if (owned.getCount() > reserved[i] && owned.is(sample.getItem())) {
                    source = i;
                    break;
                }
            }
            var stack = source < 0 ? sample : inventory.getItem(source).copyWithCount(1);
            Slot slot;
            if (Wardrobe.accessory(part)) {
                slot = Curios.slot(p, part, stack);
            } else {
                var armor = Wardrobe.armor(part);
                if (p.getItemBySlot(armor).isEmpty() && !stack.canEquip(armor, p)) return false;
                slot = new Slot(() -> p.getItemBySlot(armor), s -> p.setItemSlot(armor, s));
            }
            if (slot == null) return false;
            var current = slot.read.get();
            int bit = 1 << part;
            if (!current.isEmpty()) {
                if (!current.is(sample.getItem())) return false;
            } else {
                if (source < 0 && (claims & bit) != 0) return false;
                if (source >= 0) reserved[source]++;
                moves.add(new Move(slot, stack, source));
            }
            claims |= bit;
        }

        // All occupied slots, inventory sources and Curios equip predicates have been checked.
        for (var move : moves) {
            if (!move.slot.read.get().isEmpty()) return false;
            if (move.source >= 0) {
                var owned = inventory.getItem(move.source);
                if (owned.getCount() < reserved[move.source] || !ItemStack.isSameItemSameTags(owned, move.stack))
                    return false;
            }
        }
        persisted.putInt(CLAIMS, claims);
        data.put(Player.PERSISTED_NBT_TAG, persisted);
        for (var move : moves) {
            var actual = move.source < 0 ? move.stack : inventory.removeItem(move.source, 1);
            move.slot.write.accept(actual);
        }
        if (!moves.isEmpty()) {
            inventory.setChanged();
            p.containerMenu.broadcastChanges();
        }
        return true;
    }

    /** Keep the optional API out of the service's signatures and constant pool. */
    private static final class Curios {
        static Slot slot(ServerPlayer p, int part, ItemStack stack) {
            var inventory = top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(p)
                    .resolve()
                    .orElse(null);
            if (inventory == null) return null;
            var allowed = top.theillusivec4.curios.api.CuriosApi.getItemStackSlots(stack, p);
            Slot free = null;
            for (var id : Wardrobe.slots(part)) {
                if (!allowed.containsKey(id)) continue;
                var handler = inventory.getStacksHandler(id).orElse(null);
                if (handler == null) continue;
                var stacks = handler.getStacks();
                for (int i = 0; i < stacks.getSlots(); i++) {
                    int idx = i;
                    Slot target = new Slot(() -> stacks.getStackInSlot(idx), s -> stacks.setStackInSlot(idx, s));
                    var current = target.read.get();
                    if (current.is(stack.getItem())) return target;
                    if (free == null
                            && current.isEmpty()
                            && stacks.insertItem(i, stack, true).isEmpty()) free = target;
                }
            }
            return free;
        }
    }
}
