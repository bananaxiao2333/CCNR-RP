/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.profession;

import com.ccnrcom.rp.CCNRRPMod;
import com.ccnrcom.rp.network.RpChannels;
import com.ccnrcom.rp.network.RpPackets;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.*;
import net.minecraft.server.level.ServerPlayer;

public final class ProfileService {
    private ProfileService() {}

    public static void save(ServerPlayer player, String section, String json) {
        if (player == null || CCNRRPMod.factions == null) return;
        String result = "error";
        try {
            var id = player.getUUID();
            var obj = JsonParser.parseString(json).getAsJsonObject();
            if ("wearTitle".equals(section)) {
                com.ccnrcom.rp.web.AccessPolicy.choose(player, obj.get("id").getAsString());
                return;
            }
            boolean ok =
                    switch (section) {
                        case "gear" -> WearService.valid(player, obj);
                        case "tools" -> validTools(obj);
                        case "titles" -> {
                            String faction = obj.get("faction").getAsString();
                            String icon = obj.get("icon").getAsString();
                            var f = CCNRRPMod.factions.graph().factions().get(faction);
                            yield obj.size() == 3
                                    && obj.getAsJsonPrimitive("roleColor").isBoolean()
                                    && (icon.isEmpty()
                                            || f != null
                                                    && faction.equals(CCNRRPMod.users.factionId(id.toString()))
                                                    && icon.equals(f.icon()));
                        }
                        default -> false;
                    };
            if (ok && OutfitStore.save(id, section, obj)) {
                result = "saved";
                if (section.equals("gear") && CCNRRPMod.users.isAlive(id.toString()) && !WearService.apply(player, obj))
                    result = "conflict";
                CCNRRPMod.characters.sendList(player);
            }
        } catch (RuntimeException malformed) {
            result = "error";
        }
        RpChannels.sendTo(player, new RpPackets.ErrorS2C("ccnr_rp.gear." + result));
    }

    private static boolean validTools(JsonObject data) {
        var role = CCNRRPMod.factions
                .findProfession(data.get("professionId").getAsString())
                .orElseThrow();
        var slots = data.getAsJsonObject("slots");
        if (slots.size() > 36 || data.size() != (data.has("guns") ? 3 : 2)) return false;
        Map<String, List<String>> guns = new HashMap<>();
        if (data.has("guns"))
            for (var entry : data.getAsJsonObject("guns").entrySet()) {
                var parts = new ArrayList<String>();
                for (var part : entry.getValue().getAsJsonArray()) parts.add(part.getAsString());
                if (parts.size() > 6) return false;
                guns.put(entry.getKey(), parts);
            }
        List<String> ids = new ArrayList<>();
        Map<String, Integer> pos = new HashMap<>();
        for (var e : slots.entrySet()) {
            int slot = Integer.parseInt(e.getKey());
            if (slot < 0 || slot > 35 || !Integer.toString(slot).equals(e.getKey())) return false;
            String id = e.getValue().getAsString();
            ids.add(id);
            pos.put(id, slot);
        }
        var selected = com.ccnrcom.rp.faction.FactionProfessions.selectedArmory(role, ids)
                .orElseThrow();
        for (var item : selected)
            if (item.slot() > 35
                    || ArmoryCategory.toolTab(item.category(), item.item()).isEmpty()
                    || (pos.get(item.id()) > 8 && pos.get(item.id()) != item.slot())) return false;
        for (var entry : selected) if (pos.get(entry.id()) == entry.slot()) pos.remove(entry.id());
        return ArmoryManager.prepare(role, new GunCatalog.Selection(ids, guns, pos))
                .isPresent();
    }
}
