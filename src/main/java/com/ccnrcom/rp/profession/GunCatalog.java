/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.profession;

import com.ccnrcom.rp.CCNRRPMod;
import com.ccnrcom.rp.faction.FactionProfessions;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Server-owned game items. Clients submit entry IDs only. */
public final class GunCatalog {
    private GunCatalog() {}

    public record Selection(List<String> items, Map<String, List<String>> guns, Map<String, Integer> tools) {
        public Selection(List<String> items, Map<String, List<String>> guns) {
            this(items, guns, Map.of());
        }

        public static Selection empty() {
            return new Selection(List.of(), Map.of());
        }
    }

    public static boolean reserved(String item) {
        return item != null && item.startsWith("tacz:");
    }

    public static boolean reserved(ItemStack item) {
        return reserved(String.valueOf(net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(item.getItem())))
                || FirearmPolicy.isFirearm(item)
                || TaczGear.attachment(item)
                || TaczGear.ammo(item);
    }

    private static String str(JsonObject o, String k) {
        return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : "";
    }

    private static JsonArray rows(JsonObject o, String k) {
        return o != null && o.has(k) && o.get(k).isJsonArray() ? o.getAsJsonArray(k) : new JsonArray();
    }

    private static JsonObject find(JsonArray list, String id) {
        JsonObject found = null;
        for (var v : list)
            if (!id.isBlank() && id.equals(str(v.getAsJsonObject(), "id"))) {
                if (found != null) throw new IllegalArgumentException();
                found = v.getAsJsonObject();
            }
        return Objects.requireNonNull(found);
    }

    private static int ammo(JsonObject o) {
        int n = o.has("ammo") ? Integer.parseInt(str(o, "ammo")) : 0;
        if (n < 0 || n > 256) throw new IllegalArgumentException();
        return n;
    }

    private static ItemStack stack(JsonObject o) {
        String data = str(o, "nbt");
        if (data.isEmpty() || data.length() > 32768) throw new IllegalArgumentException();
        return ItemStack.of(ItemStackCodec.decodeNbt(data));
    }

    private static JsonObject capture(ItemStack stack, String label) {
        var o = ProfessionJson.slotToJson(ItemStackCodec.fromStack(0, stack.copyWithCount(1)));
        if (label.isBlank()) label = stack.getHoverName().getString();
        if (label.length() > 64 || str(o, "nbt").length() > 32768) throw new IllegalArgumentException();
        o.addProperty("id", UUID.randomUUID().toString());
        o.addProperty("name", label);
        return o;
    }

    public static String edit(ServerPlayer player, String action, JsonObject input) {
        try {
            if (!com.ccnrcom.rp.config.CCNRRPConfig.WEAPON_DISTRIBUTION.get()) return "denied";
            String pid = str(input, "professionId");
            var mgr = CCNRRPMod.factions;
            var role = mgr.findProfession(pid).orElseThrow();
            if (!FirearmPolicy.allowed(FactionProfessions.factionId(role))) return "denied";
            String scope = str(input, "scope");
            boolean shared = scope.equals("faction");
            if (!shared && !scope.isEmpty() && !scope.equals("profession")) return "invalid";
            if (shared && !FactionProfessions.factionId(role).equals(str(input, "factionId"))) return "invalid";
            var guns = rows(role, shared ? "factionGuns" : "guns").deepCopy();
            var hand = Wardrobe.source(player, input);
            String name = str(input, "name").strip();
            if (action.equals("addGun")) {
                String group = TaczGear.group(hand);
                if (group.isEmpty() || guns.size() >= 24) return "invalid";
                var item = capture(TaczGear.assemble(hand, List.of()), name);
                item.addProperty("group", group);
                item.addProperty("slot", group.equals("pistol") ? 1 : 0);
                item.addProperty("ammo", ammo(input));
                item.add("attachments", new JsonArray());
                guns.add(item);
            } else {
                JsonObject gun = find(guns, str(input, "gunId"));
                var parts = rows(gun, "attachments");
                switch (action) {
                    case "delGun" -> guns.remove(gun);
                    case "ammo" -> gun.addProperty("ammo", ammo(input));
                    case "addAttachment" -> {
                        if (parts.size() >= 32 || !TaczGear.fits(stack(gun), hand)) return "incompatible";
                        var part = capture(hand, name);
                        part.addProperty("type", TaczGear.type(hand));
                        parts.add(part);
                        gun.add("attachments", parts);
                    }
                    case "delAttachment" -> parts.remove(find(parts, str(input, "attachmentId")));
                    default -> {
                        return "invalid";
                    }
                }
            }
            if (guns.toString().length() > 131072) return "invalid";
            return mgr.saveGuns(pid, guns, shared) ? "updated" : "invalid";
        } catch (RuntimeException invalid) {
            return "invalid";
        }
    }

    public static JsonArray view(JsonObject role) {
        JsonArray result = new JsonArray();
        if (!com.ccnrcom.rp.config.CCNRRPConfig.WEAPON_DISTRIBUTION.get()
                || !FirearmPolicy.allowed(FactionProfessions.factionId(role))) return result;
        appendView(result, rows(role, "factionGuns"), true);
        appendView(result, rows(role, "guns"), false);
        return result;
    }

    private static void appendView(JsonArray result, JsonArray entries, boolean shared) {
        for (var entry : entries)
            try {
                var gun = entry.getAsJsonObject();
                var out = new JsonObject();
                out.addProperty("scope", shared ? "faction" : "profession");
                for (String k : List.of("id", "name", "item", "slot", "count", "group", "ammo")) out.add(k, gun.get(k));
                var model = ItemStackCodec.decodeNbt(str(gun, "nbt"));
                String id = model.getCompound("tag").getString("GunId");
                var tag = new CompoundTag();
                tag.putString("GunId", id);
                var display = new CompoundTag();
                display.putString("id", str(gun, "item"));
                display.putByte("Count", (byte) 1);
                display.put("tag", tag);
                out.addProperty("nbt", ItemStackCodec.encodeNbt(display));
                var parts = new JsonArray();
                for (var a : rows(gun, "attachments")) {
                    var part = new JsonObject();
                    for (String k : List.of("id", "name", "type"))
                        part.add(k, a.getAsJsonObject().get(k));
                    var obj = a.getAsJsonObject();
                    var tagPart = ItemStackCodec.decodeNbt(str(obj, "nbt")).getCompound("tag");
                    part.addProperty("item", str(obj, "item"));
                    part.addProperty("model", tagPart.getString("AttachmentId"));
                    parts.add(part);
                }
                out.add("attachments", parts);
                result.add(out);
            } catch (RuntimeException invalid) {
                continue;
            }
    }

    static JsonObject resolve(JsonObject role, String id) {
        JsonArray all = new JsonArray();
        all.addAll(rows(role, "factionGuns"));
        all.addAll(rows(role, "guns"));
        return find(all, id);
    }

    private static int configuredAmmo(JsonObject role, ItemStack sample) {
        String model = sample.getOrCreateTag().getString("GunId");
        if (model.isBlank()) return 0;
        for (String source : List.of("guns", "factionGuns")) {
            for (var entry : rows(role, source)) {
                var gun = entry.getAsJsonObject();
                if (gun.has("ammo") && model.equals(stack(gun).getOrCreateTag().getString("GunId"))) return ammo(gun);
            }
        }
        return 0;
    }

    static boolean prepare(JsonObject role, Map<String, List<String>> guns, Map<Integer, ItemStack> target) {
        if (guns.isEmpty()) return true;
        if (!com.ccnrcom.rp.config.CCNRRPConfig.WEAPON_DISTRIBUTION.get()) return false;
        if (role == null || guns.size() > 2 || !FirearmPolicy.allowed(FactionProfessions.factionId(role))) return false;
        try {
            for (var selection : guns.entrySet()) {
                String key = selection.getKey();
                if (key.length() > 64 || selection.getValue().size() > 6) return false;
                var gun = DirectorArsenal.dynamic(key) ? null : resolve(role, key);
                var sample = gun == null ? DirectorArsenal.resolve(role, key, true) : stack(gun);
                String group = gun == null ? DirectorArsenal.group(sample) : TaczGear.group(sample);
                if (group.isEmpty() || (gun != null && !group.equals(str(gun, "group")))) return false;
                int slot = group.equals("pistol") ? 1 : 0;
                if (target.containsKey(slot)) return false;
                List<ItemStack> parts = new ArrayList<>();
                for (String id : selection.getValue()) {
                    if (id.length() > 64) return false;
                    parts.add(
                            DirectorArsenal.dynamic(id)
                                    ? DirectorArsenal.resolve(role, id, false)
                                    : stack(find(rows(gun, "attachments"), id)));
                }
                var issued = TaczGear.assemble(sample, parts);
                target.put(slot, issued);
                int remaining = gun == null ? configuredAmmo(role, sample) : ammo(gun);
                if (remaining == 0) continue;
                ItemStack round = TaczGear.ammunition(issued, 1);
                int max = Math.min(64, round.getMaxStackSize());
                for (int i = 9; i < 36 && remaining > 0; i++)
                    if (!target.containsKey(i)) {
                        int portion = Math.min(remaining, max);
                        target.put(i, round.copyWithCount(portion));
                        remaining -= portion;
                    }
                if (remaining != 0) return false;
            }
            return true;
        } catch (RuntimeException bad) {
            return false;
        }
    }
}
