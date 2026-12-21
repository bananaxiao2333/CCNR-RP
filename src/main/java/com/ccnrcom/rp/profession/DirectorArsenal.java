/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.profession;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IAttachment;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.AttachmentItemBuilder;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;

/** 总监的运行时目录不写入职业配置，也不随角色列表下发。 */
public final class DirectorArsenal {
    private DirectorArsenal() {}

    private static final String GUN = "dg/", PART = "da/";

    public static boolean allowed(JsonObject role) {
        return role != null
                && new JsonPrimitive("hq_ceo").equals(role.get("id"))
                && new JsonPrimitive("admin_hq").equals(role.get("factionId"));
    }

    private static boolean loaded() {
        return ModList.get() != null && ModList.get().isLoaded("tacz");
    }

    public static List<JsonObject> guns(JsonObject role) {
        return allowed(role) && loaded() ? Api.rows(null) : List.of();
    }

    public static List<JsonObject> parts(JsonObject role, ItemStack gun) {
        return allowed(role) && TaczGear.gun(gun) ? Api.rows(gun) : List.of();
    }

    static boolean dynamic(String id) {
        return id.startsWith(GUN) || id.startsWith(PART);
    }

    static ItemStack resolve(JsonObject role, String id, boolean gun) {
        if (!allowed(role) || id.length() > 64 || !id.startsWith(gun ? GUN : PART) || !loaded())
            throw new IllegalArgumentException();
        return Api.resolve(id, gun);
    }

    static String group(ItemStack gun) {
        String group = TaczGear.group(gun);
        // 枪包可自定义分类，未映射的主武器归入重型栏。
        return group.isEmpty() && TaczGear.gun(gun) ? "heavy" : group;
    }

    private static final class Api {
        private static String key(String prefix, ResourceLocation id) {
            String value = prefix + id;
            return value.length() <= 64
                    ? value
                    : prefix + "~" + UUID.nameUUIDFromBytes(value.getBytes(StandardCharsets.UTF_8));
        }

        private static Set<? extends Map.Entry<ResourceLocation, ?>> index(boolean gun) {
            return gun ? TimelessAPI.getAllCommonGunIndex() : TimelessAPI.getAllCommonAttachmentIndex();
        }

        private static ItemStack resolve(String token, boolean gun) {
            String prefix = gun ? GUN : PART;
            String value = token.substring(prefix.length());
            ResourceLocation id = null;
            if (value.startsWith("~")) {
                // 仅超长资源名需要回查，拒绝有歧义的短编号。
                for (var entry : index(gun)) {
                    if (!key(prefix, entry.getKey()).equals(token)) continue;
                    if (id != null) throw new IllegalArgumentException();
                    id = entry.getKey();
                }
            } else id = ResourceLocation.tryParse(value);
            if (id == null || !key(prefix, id).equals(token)) throw new IllegalArgumentException();
            return build(id, gun);
        }

        private static ItemStack build(ResourceLocation id, boolean gun) {
            if (gun) {
                var data = TimelessAPI.getCommonGunIndex(id).orElseThrow().getGunData();
                var builder = GunItemBuilder.create().setId(id).setHeatData(data.hasHeatData());
                if (!data.getFireModeSet().isEmpty())
                    builder.setFireMode(data.getFireModeSet().get(0));
                var stack = builder.build();
                if (!TaczGear.gun(stack) || !id.equals(IGun.getIGunOrNull(stack).getGunId(stack)))
                    throw new IllegalArgumentException();
                return stack;
            }
            TimelessAPI.getCommonAttachmentIndex(id).orElseThrow();
            var stack = AttachmentItemBuilder.create().setId(id).build();
            if (!TaczGear.attachment(stack)
                    || !id.equals(IAttachment.getIAttachmentOrNull(stack).getAttachmentId(stack)))
                throw new IllegalArgumentException();
            return stack;
        }

        private static List<JsonObject> rows(ItemStack selected) {
            boolean gun = selected == null;
            List<JsonObject> result = new ArrayList<>();
            for (var id : index(gun).stream().map(Map.Entry::getKey).sorted().toList()) {
                try {
                    var stack = build(id, gun);
                    if (!gun && !TaczGear.fits(selected, stack)) continue;
                    String group = gun ? group(stack) : "";
                    int slot = group.equals("pistol") ? 1 : 0;
                    var row = ProfessionJson.slotToJson(ItemStackCodec.fromStack(slot, stack));
                    row.addProperty("id", key(gun ? GUN : PART, id));
                    row.addProperty("name", stack.getHoverName().getString());
                    row.addProperty("scope", "director");
                    row.addProperty(gun ? "group" : "type", gun ? group : TaczGear.type(stack));
                    row.addProperty("model", id.toString());
                    result.add(row);
                } catch (RuntimeException invalid) {
                    // 单个损坏的枪包条目不能阻止其他型号显示。
                    continue;
                }
            }
            return result;
        }
    }
}
