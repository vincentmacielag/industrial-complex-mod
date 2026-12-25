/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.stores;

import java.util.*;
import net.indcomplex.economy.Prices;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

public final class StallGoods {
    private StallGoods() {}
    private static final Map<String, Set<String>> SHOPS = Map.of(
            "food", Set.of("stores_grocery", "stores_bakery", "greenfield_farms"),
            "tools", Set.of("sparrow_tooling"),
            "steel", Set.of("keystone_steel"),
            "boxes", Set.of("bedrock_builders"),
            "outdoor", Set.of("stores_hunt", "trailhead_outfitters"),
            "clothing", Set.of("stores_hunt", "trailhead_outfitters"),
            "general", Set.of("stores_grocery", "bedrock_builders"));

    /** The goods on the stall of the nation trader next to the player: empty = no stall trader there, "general" = a trader without goods blocks. */
    public static Set<String> kinds(ServerPlayer p, String company) {
        var near = p.serverLevel().getEntitiesOfClass(net.indcomplex.factions.Soldier.class, p.getBoundingBox().inflate(8), s -> s.stallTrader(company));
        var trader = near.stream().min(Comparator.comparingDouble(s -> s.distanceToSqr(p))).orElse(null);
        if (trader == null) return Set.of();
        Set<String> out = new TreeSet<>();
        BlockPos at = trader.blockPosition();
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-2, 0, -2), at.offset(2, 1, 2))) {
            BlockState st = p.serverLevel().getBlockState(q);
            if (!BuiltInRegistries.BLOCK.getKey(st.getBlock()).getNamespace().equals("indcomplex")) continue;
            Property<?> pr = st.getBlock().getStateDefinition().getProperty("goods");
            if (pr == null) continue;
            String g = st.getValue(pr).toString().toLowerCase(Locale.ROOT);
            if (SHOPS.containsKey(g)) out.add(g);
        }
        return out.isEmpty() ? Set.of("general") : out;
    }

    /** Does a stall with these goods offer this shop's item? */
    public static boolean stocks(Set<String> kinds, String shop, String id) {
        if (id.endsWith("_nugget")) return false;
        for (String k : kinds) {
            if (!SHOPS.get(k).contains(shop)) continue;
            if (k.equals("outdoor") && !id.matches("minecraft:(bow|arrow|compass|spyglass|shield|bundle)|indcomplex:(large_)?backpack")) continue;
            if (k.equals("clothing") && !id.matches("minecraft:leather_(helmet|chestplate|leggings|boots)|indcomplex:(large_)?backpack")) continue;
            return true;
        }
        return false;
    }

    /** No money loop: a citizen pays 0.874 of the shop price here, so it stays 16 % over the best buyer anywhere, counter-only ones too. */
    public static long floor(String id, long day) {
        double top = Prices.topBid(id, day);
        for (Prices.Bid b : Prices.bids(id, day, ItemStack.EMPTY, "")) top = Math.max(top, Math.max(b.exact(), b.unit()));   // topBid skips cheap vanilla items (carpet sold to the miners for more than it cost)
        for (String c : net.indcomplex.core.Shops.IN_PERSON_ONLY)
            for (Prices.Bid b : Prices.bids(id, day, ItemStack.EMPTY, c)) top = Math.max(top, Math.max(b.exact(), b.unit()));
        return (long) Math.ceil(top * 1.16);
    }
}
