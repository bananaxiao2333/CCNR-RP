/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.client;

import com.ccnrcom.rp.profession.Wardrobe;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/** Independent local cosmetic sets. Never writes to the player's inventory. */
public final class WorkshopOutfit {
    static final int COUNT = 7, SETS = 5;
    static final int[][] COLORS = {
        {0xeeeeea, 0x34465b},
        {0x424b53, 0x252c32},
        {0x63879c, 0xdee1dd},
        {0xe2e6e9, 0xf4bb24},
        {0x303840, 0x536049},
        {0x593f30, 0x25282b},
        {0x50647c, 0x454b51}
    };

    public record Piece(int variant, String item) {
        public Piece {
            if (item == null) item = "";
            if (variant < 0 || variant > 1 || item.length() > 128) throw new IllegalArgumentException();
        }
    }

    record Entry(Piece piece, ItemStack stack, String slot) {}

    static final List<List<Entry>> catalog = new ArrayList<>();
    static int revision;

    static {
        for (int i = 0; i < COUNT; i++) catalog.add(new ArrayList<>());
    }

    static void sync(JsonArray rows) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        for (int i = 0; i < COUNT; i++) {
            var list = catalog.get(i);
            list.clear();
            if (!Wardrobe.accessory(i))
                for (int v = 0; v < 2; v++) list.add(new Entry(new Piece(v, ""), ItemStack.EMPTY, ""));
        }
        for (var e : rows) {
            try {
                var o = e.getAsJsonObject();
                int part = o.get("part").getAsInt();
                String id = o.get("item").getAsString();
                var stack = Wardrobe.stack(id);
                String slot = Wardrobe.match(part, stack, player);
                if (!slot.isEmpty()) catalog.get(part).add(new Entry(new Piece(0, id), stack, slot));
            } catch (RuntimeException invalid) {
                continue;
            }
        }
        revision++;
    }

    private final Piece[] slots = new Piece[COUNT];

    Entry entry(int i) {
        if (slots[i] != null) for (var e : catalog.get(i)) if (e.piece.equals(slots[i])) return e;
        return null;
    }

    public Piece piece(int i) {
        var e = entry(i);
        return e == null ? null : e.piece;
    }

    void toggle(int slot, Piece next) {
        slots[slot] = next.equals(slots[slot]) ? null : next;
    }

    WorkshopOutfit copy() {
        WorkshopOutfit o = new WorkshopOutfit();
        System.arraycopy(slots, 0, o.slots, 0, COUNT);
        return o;
    }

    int size() {
        int n = 0;
        for (int i = 0; i < COUNT; i++) if (piece(i) != null) n++;
        return n;
    }

    static EquipmentSlot armor(int slot) {
        return switch (slot) {
            case 0, 1, 2 -> EquipmentSlot.HEAD;
            case 3, 6 -> EquipmentSlot.CHEST;
            case 4 -> EquipmentSlot.LEGS;
            default -> EquipmentSlot.FEET;
        };
    }

    private static UUID owner;
    private static final Gson GSON = new Gson();
    private static int active;
    private static WorkshopOutfit[] saved;

    static JsonObject profile = new JsonObject();

    private record Data(int active, Piece[][] sets) {}

    private static boolean unreadable;

    static void read(UUID player) {
        owner = player;
        receive(new JsonObject());
    }

    static JsonObject section(String key) {
        return profile.has(key) ? profile.getAsJsonObject(key) : new JsonObject();
    }

    static void receive(JsonObject root) {
        profile = root;
        active = 0;
        unreadable = false;
        saved = new WorkshopOutfit[SETS];
        Arrays.setAll(saved, i -> new WorkshopOutfit());
        if (!root.has("gear")) return;
        try {
            var data = GSON.fromJson(section("gear"), Data.class);
            if (data.active < 0 || data.active >= SETS || data.sets.length != SETS)
                throw new IllegalArgumentException();
            for (var row : data.sets) if (row == null || row.length != COUNT) throw new IllegalArgumentException();
            for (int i = 0; i < SETS; i++) System.arraycopy(data.sets[i], 0, saved[i].slots, 0, COUNT);
            active = data.active;
        } catch (RuntimeException ex) {
            unreadable = true;
        }
    }

    static void submit(String key, JsonObject data) {
        com.ccnrcom.rp.network.RpChannels.sendToServer(
                new com.ccnrcom.rp.network.RpPackets.ProfileC2S(key, data.toString()));
    }

    static boolean invalidFile() {
        return unreadable;
    }

    static int active() {
        return active;
    }

    static WorkshopOutfit[] drafts() {
        return Arrays.stream(saved).map(WorkshopOutfit::copy).toArray(WorkshopOutfit[]::new);
    }

    static void save(int index, WorkshopOutfit[] drafts) {
        Piece[][] data = new Piece[SETS][COUNT];
        for (int i = 0; i < SETS; i++) for (int j = 0; j < COUNT; j++) data[i][j] = drafts[i].piece(j);
        submit("gear", GSON.toJsonTree(new Data(index, data)).getAsJsonObject());
    }

    static void clear() {
        catalog.forEach(List::clear);
        owner = null;
        saved = null;
        profile = new JsonObject();
    }

    public static WorkshopOutfit forPlayer(AbstractClientPlayer p) {
        var mc = Minecraft.getInstance();
        if (mc.screen instanceof TitleScreenEditor editor && editor.isPreview(p)) return editor.previewOutfit();
        return null;
    }
}
