/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.defense.industry;

import com.mojang.serialization.Codec;
import net.indcomplex.core.Reg;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.managerbuy.Supplies;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.registries.DeferredHolder;

/**
 * 043 defense_industry: origin mark on built defense units so country contracts accept only company-built hardware
 * (never dealer-bought, captured or imported units). Survives place -> drive -> save -> load -> packUp/pickUp.
 * Also marks units made by pre-update "_old" recipes as "older_pattern" so new country contracts refuse them.
 */
public final class DefenseOrigin {
    private DefenseOrigin() {}

    public static final String NBT_ORIGIN = "ic_defense_origin";
    public static final String NBT_LEGACY = "ic_older_pattern";

    /** Builder origin id ("b:<bizId>" or "p:<uuid>" or "built"). Absent on dealer-bought or captured units. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> ORIGIN =
            Reg.COMPONENTS.registerComponentType("defense_origin",
                    b -> b.persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8));

    /** True on items produced by pre-update "_old" compatibility jobs. Refused by new country contracts. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> OLDER_PATTERN =
            Reg.COMPONENTS.registerComponentType("older_pattern",
                    b -> b.persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL));

    static void init() {
        NeoForge.EVENT_BUS.addListener((ItemTooltipEvent e) -> {
            ItemStack st = e.getItemStack();
            if (isLegacyPattern(st)) {
                e.getToolTip().add(Component.literal("Older pattern (pre-update): fills pre-update orders only").withStyle(ChatFormatting.YELLOW));
            } else if (hasOrigin(st)) {
                e.getToolTip().add(Component.literal("Company-built (certified origin)").withStyle(ChatFormatting.AQUA));
            }
        });
    }

    public static String originOf(ItemStack st) {
        if (st == null || st.isEmpty()) return "";
        String o = st.get(ORIGIN.get());
        return o == null ? "" : o;
    }

    public static boolean hasOrigin(ItemStack st) {
        return !originOf(st).isEmpty();
    }

    public static boolean isLegacyPattern(ItemStack st) {
        return st != null && !st.isEmpty() && Boolean.TRUE.equals(st.get(OLDER_PATTERN.get()));
    }

    /** True when this stack is a valid company-built unit eligible for a new country defense contract. */
    public static boolean isCompanyBuilt(ItemStack st) {
        if (st == null || st.isEmpty()) return false;
        if (Supplies.isImport(st) || isLegacyPattern(st)) return false;
        var cd = st.get(DataComponents.CUSTOM_DATA);
        if (cd != null && cd.copyTag().getBoolean("Army")) return false;
        return hasOrigin(st);
    }

    public static ItemStack stamp(ItemStack st, String origin) {
        if (st != null && !st.isEmpty() && origin != null && !origin.isEmpty()) {
            st.set(ORIGIN.get(), origin);
        }
        return st;
    }

    public static ItemStack stampLegacy(ItemStack st) {
        if (st != null && !st.isEmpty()) {
            st.set(OLDER_PATTERN.get(), true);
        }
        return st;
    }

    /** Computes the origin string for a production machine (its owner or company, else "built"). */
    public static String machineOrigin(ProductionMachineBlockEntity be) {
        if (be == null || be.getLevel() == null || be.getLevel().isClientSide || be.getLevel().getServer() == null) return "built";
        String key = be.getLevel().dimension().location() + "|" + be.getBlockPos().asLong();
        ShopRegistry.Rec rec = ShopRegistry.get(be.getLevel().getServer()).recs.get(key);
        if (rec != null && rec.owner != null) {
            var bd = net.indcomplex.business.BizData.get(be.getLevel().getServer());
            String biz = bd.payAs.get(rec.owner);
            if (biz == null || biz.isEmpty()) biz = bd.memberOf.get(rec.owner);
            return biz != null && !biz.isEmpty() ? "b:" + biz : "p:" + rec.owner;
        }
        return "built";
    }

    /** Called by ProductionMachineBlockEntity when checking output fit or finishing a job. */
    public static void stampMade(ProductionMachineBlockEntity be, Job job, ItemStack out) {
        if (job == null || out.isEmpty()) return;
        if (Jobs.LEGACY.contains(job.id())) {
            stampLegacy(out);
            return;
        }
        String path = net.indcomplex.economy.Prices.path(net.indcomplex.economy.Prices.idOf(out.getItem()));
        if (DefenseBase.hasP(path)) {
            stamp(out, machineOrigin(be));
        }
    }
}
