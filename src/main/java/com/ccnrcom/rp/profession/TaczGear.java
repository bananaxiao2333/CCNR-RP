/*
 * Copyright (c) 2026 CCNR
 * SPDX-License-Identifier: MIT
 */
package com.ccnrcom.rp.profession;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IAttachment;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.api.item.nbt.GunItemDataAccessor;
import com.tacz.guns.resource.index.CommonGunIndex;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;

/** TaCZ 可选适配。只在模组存在时加载内部类，所有判定都读取当前枪包的公用索引。 */
public final class TaczGear {
    private TaczGear() {}

    private static boolean available(ItemStack stack) {
        return stack != null
                && !stack.isEmpty()
                && ModList.get() != null
                && ModList.get().isLoaded("tacz");
    }

    public static boolean gun(ItemStack stack) {
        return available(stack) && Api.isGun(stack);
    }

    public static boolean attachment(ItemStack stack) {
        return !type(stack).isEmpty();
    }

    public static boolean ammo(ItemStack stack) {
        return available(stack) && Api.isAmmo(stack);
    }

    public static String group(ItemStack stack) {
        return available(stack) ? Api.group(stack) : "";
    }

    public static String type(ItemStack stack) {
        return available(stack) ? Api.type(stack) : "";
    }

    public static boolean fits(ItemStack gun, ItemStack attachment) {
        return gun(gun) && attachment(attachment) && Api.fits(Api.cleanCopy(gun), attachment);
    }

    /** 从空载副本开始，未选槽位不会继承管理员样品里的配件。 */
    public static ItemStack assemble(ItemStack gun, List<ItemStack> attachments) {
        if (!gun(gun) || attachments == null || attachments.size() > 6) {
            throw new IllegalArgumentException("Invalid TaCZ gun or attachment list");
        }
        return Api.assemble(Api.cleanCopy(gun), attachments);
    }

    /** 返回单组弹药，数量越界或枪包缺少定义时拒绝生成。 */
    public static ItemStack ammunition(ItemStack gun, int count) {
        if (!gun(gun) || count <= 0) throw new IllegalArgumentException("Invalid TaCZ gun or ammo count");
        return Api.ammunition(gun, count);
    }

    private static final class Api {
        private static boolean isGun(ItemStack stack) {
            return index(stack) != null;
        }

        private static CommonGunIndex index(ItemStack stack) {
            IGun gun = IGun.getIGunOrNull(stack);
            if (gun == null || !stack.hasTag()) return null;
            return TimelessAPI.getCommonGunIndex(gun.getGunId(stack)).orElse(null);
        }

        private static String group(ItemStack stack) {
            var index = index(stack);
            if (index == null || index.getType() == null) return "";
            return switch (index.getType().toLowerCase(Locale.ROOT)) {
                case "rifle" -> "rifle";
                case "smg" -> "smg";
                case "shotgun" -> "shotgun";
                case "sniper", "dmr" -> "sniper";
                case "mg", "rpg", "heavy" -> "heavy";
                case "pistol" -> "pistol";
                default -> "";
            };
        }

        private static boolean isAmmo(ItemStack stack) {
            IAmmo ammo = IAmmo.getIAmmoOrNull(stack);
            return ammo != null
                    && stack.hasTag()
                    && TimelessAPI.getCommonAmmoIndex(ammo.getAmmoId(stack)).isPresent();
        }

        private static String type(ItemStack stack) {
            IAttachment item = IAttachment.getIAttachmentOrNull(stack);
            if (item == null || !stack.hasTag()) return "";
            AttachmentType slot = item.getType(stack);
            return slot == null || slot == AttachmentType.NONE
                    ? ""
                    : slot.name().toLowerCase(Locale.ROOT);
        }

        private static ItemStack cleanCopy(ItemStack sample) {
            ItemStack copy = sample.copyWithCount(1);
            IGun gun = IGun.getIGunOrNull(copy);
            gun.setCurrentAmmoCount(copy, 0);
            gun.setBulletInBarrel(copy, false);
            var tag = copy.getOrCreateTag();
            // TaCZ 通过标签存在性判断虚拟弹药模式，写零仍然会阻止散装弹药正常使用。
            tag.remove(GunItemDataAccessor.GUN_DUMMY_AMMO);
            tag.remove(GunItemDataAccessor.GUN_MAX_DUMMY_AMMO);
            tag.remove("SlotAdapters");
            for (AttachmentType slot : AttachmentType.values()) {
                tag.remove(GunItemDataAccessor.GUN_ATTACHMENT_BASE + slot.name());
            }
            return copy;
        }

        private static boolean fits(ItemStack gun, ItemStack part) {
            IGun item = IGun.getIGunOrNull(gun);
            var slot = IAttachment.getIAttachmentOrNull(part).getType(part);
            return !item.hasAttachmentLock(gun)
                    && item.allowAttachmentType(gun, slot)
                    && item.allowAttachment(gun, part);
        }

        private static ItemStack assemble(ItemStack target, List<ItemStack> parts) {
            IGun gun = IGun.getIGunOrNull(target);
            var occupied = EnumSet.noneOf(AttachmentType.class);
            for (ItemStack part : parts) {
                if (!attachment(part) || !fits(target, part))
                    throw new IllegalArgumentException("Incompatible attachment");
                IAttachment item = IAttachment.getIAttachmentOrNull(part);
                AttachmentType slot = item.getType(part);
                if (!occupied.add(slot)) throw new IllegalArgumentException("Duplicate slot: " + slot);
                gun.installAttachment(target, part.copyWithCount(1));
                if (!item.getAttachmentId(part).equals(gun.getAttachmentId(target, slot))) {
                    throw new IllegalArgumentException("TaCZ rejected attachment: " + slot);
                }
            }
            return target;
        }

        private static ItemStack ammunition(ItemStack gun, int count) {
            var id = index(gun).getGunData().getAmmoId();
            if (id == null || TimelessAPI.getCommonAmmoIndex(id).isEmpty()) {
                throw new IllegalArgumentException("Missing TaCZ ammunition definition");
            }
            ItemStack result =
                    AmmoItemBuilder.create().setId(id).setCount(count).build();
            IAmmo ammo = IAmmo.getIAmmoOrNull(result);
            if (ammo == null || count > result.getMaxStackSize() || !ammo.isAmmoOfGun(gun, result)) {
                throw new IllegalArgumentException("Invalid TaCZ ammunition or stack size");
            }
            return result;
        }
    }
}
