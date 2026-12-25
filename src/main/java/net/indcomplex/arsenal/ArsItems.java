/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.arsenal;

import net.indcomplex.core.Reg;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ArsItems {
    private ArsItems() {}

    public static final Map<String, DeferredItem<Item>> AMMO = new LinkedHashMap<>();
    public static final Map<String, DeferredItem<Item>> ATTACH = new LinkedHashMap<>();

    public static class AttachmentItem extends Item {
        private final String tip;
        public AttachmentItem(Properties p, String tip) { super(p); this.tip = tip; }
        @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> t, TooltipFlag f) {
            t.add(Component.literal(tip).withStyle(ChatFormatting.GRAY));
            t.add(Component.literal("Fit it at a Gunsmith Bench.").withStyle(ChatFormatting.DARK_GRAY));
        }
    }
    private static void att(String id, String tip) {
        ATTACH.put(id, Reg.item(id, p -> new AttachmentItem(p, tip), Reg.Tab.DEFENSE));
    }

    static {
        for (String a : new String[]{"magnum_ammo", "sniper_ammo"}) AMMO.put(a, Reg.item(a, Reg.Tab.DEFENSE));
        att("red_dot_sight", "Optic: red dot, light zoom, fast aim.");
        att("holo_sight", "Optic: holographic sight, clear ring reticle.");
        att("scope_4x", "Optic: 4x scope.");
        att("scope_8x", "Optic: 8x long range scope.");
        att("suppressor", "Muzzle: quiet, no muzzle flash, -5% damage.");
        att("compensator", "Muzzle: -25% recoil.");
        att("vertical_grip", "Underbarrel: -30% recoil.");
        att("laser_module", "Underbarrel: tighter hip fire.");
        att("extended_mag", "Magazine: +50% capacity.");
    }

    // ---- blocks ----
    public static final DeferredBlock<GunsmithBenchBlock> BENCH = Reg.BLOCKS.register("gunsmith_bench", GunsmithBenchBlock::new);
    public static final DeferredBlock<GunRackBlock> RACK = Reg.BLOCKS.register("gun_rack", GunRackBlock::new);
    static {
        Reg.item("gunsmith_bench", p -> new BlockItem(BENCH.get(), p), Reg.Tab.DEFENSE);
        Reg.item("gun_rack", p -> new BlockItem(RACK.get(), p), Reg.Tab.DEFENSE);
    }
}
