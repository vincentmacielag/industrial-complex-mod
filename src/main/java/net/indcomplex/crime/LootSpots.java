/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.crime;

import com.mojang.brigadier.CommandDispatcher;
import net.indcomplex.IndComplex;
import net.indcomplex.map.NationMap;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.*;

/**
 * Loot that comes back: chests and barrels at insurgent camps, villages and the insurgent city, military bases and outposts.
 * The first time one is opened it gets loot (if empty). Once looted, it fills its empty slots again when opened after the
 * restock time (crime config, 12 min default). Never touches player-placed containers and never removes items.
 */
public final class LootSpots {
    private LootSpots() {}
    private static final Set<String> KINDS = Set.of("insurgent_camp", "insurgent_village", "insurgent_city", "base", "outpost");

    public static void init() {
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e) -> {
            if (e.getLevel() instanceof ServerLevel lv && e.getEntity() instanceof ServerPlayer) opened(lv, e.getPos(), false);
        });
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent e) -> {
            if (!(e.getLevel() instanceof ServerLevel lv) || !(e.getEntity() instanceof ServerPlayer) || !isBox(e.getPlacedBlock())) return;
            if (kindAt(lv, e.getPos()) == null) return;
            Data d = Data.get(lv); d.player.add(e.getPos().asLong()); d.setDirty();
        });
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> commands(e.getDispatcher()));
    }

    static boolean isBox(BlockState s) { return s.is(Blocks.CHEST) || s.is(Blocks.BARREL) || s.is(Blocks.TRAPPED_CHEST); }

    /** Which kind of loot place this position is in, or null. */
    static String kindAt(ServerLevel lv, BlockPos p) {
        if (lv.dimension() != Level.OVERWORLD) return null;
        try {                                         // army bases and outposts (also the ones built lazily off the map)
            for (net.indcomplex.military.MilData.Site s : net.indcomplex.military.MilData.get(lv.getServer().overworld()).sites)
                if (Math.abs(p.getX() - s.center.getX()) <= Math.max(s.w, s.d) / 2 + 10 && Math.abs(p.getZ() - s.center.getZ()) <= Math.max(s.w, s.d) / 2 + 10) return "base";
        } catch (Throwable ignored) {}
        NationMap m = NationMap.of(lv);
        if (m == null) return null;
        for (NationMap.Site s : m.sites) {
            if (!KINDS.contains(s.kind())) continue;
            int r = Math.max(Math.max(s.w(), s.d()), s.size()) / 2 + 10;
            if (Math.abs(p.getX() - s.x()) <= r && Math.abs(p.getZ() - s.z()) <= r) return s.kind();
        }
        return null;
    }

    /** Called when a player right-clicks a block (or by the self test). Returns the number of stacks added. */
    static int opened(ServerLevel lv, BlockPos pos, boolean force) {
        BlockState st = lv.getBlockState(pos);
        if (!isBox(st) || !(lv.getBlockEntity(pos) instanceof Container c)) return 0;
        String kind = kindAt(lv, pos);
        if (kind == null) return 0;
        Data d = Data.get(lv);
        long key = pos.asLong(), now = lv.getGameTime();
        if (d.player.contains(key)) return 0;
        Long last = d.last.get(key);
        int used = 0;
        for (int i = 0; i < c.getContainerSize(); i++) if (!c.getItem(i).isEmpty()) used++;
        int added = 0;
        if (last == null) {
            if (used == 0) added = fill(c, kind, lv.random);
            d.last.put(key, now); d.setDirty();
        } else if (force || now - last >= CrimeConfig.restockTicks()) {
            if (used < 3) added = fill(c, kind, lv.random);
            d.last.put(key, now); d.setDirty();
        }
        return added;
    }

    private static int fill(Container c, String kind, RandomSource r) {
        List<ItemStack> l = loot(kind, r);
        int added = 0, slot = 0;
        for (ItemStack s : l) {
            while (slot < c.getContainerSize() && !c.getItem(slot).isEmpty()) slot++;
            if (slot >= c.getContainerSize()) break;
            c.setItem(slot++, s); added++;
        }
        c.setChanged();
        return added;
    }

    private static ItemStack of(String id, int n) {
        var it = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id.contains(":") ? id : IndComplex.MODID + ":" + id));
        return it == Items.AIR ? ItemStack.EMPTY : new ItemStack(it, Math.max(1, Math.min(n, it.getDefaultMaxStackSize())));
    }
    private static int rng(RandomSource r, int a, int b) { return a + r.nextInt(b - a + 1); }
    private static void add(List<ItemStack> l, ItemStack s) { if (!s.isEmpty()) l.add(s); }

    static List<ItemStack> loot(String kind, RandomSource r) {
        List<ItemStack> l = new ArrayList<>();
        switch (kind) {
            case "insurgent_camp" -> {          // smuggler stash: cargo, cash, stolen watches
                l.addAll(net.indcomplex.security.Loot.cargo(r));
                for (int i = 0; i < 2; i++) add(l, net.indcomplex.security.SecItems.cash(rng(r, 400, 1300)));
                if (r.nextFloat() < 0.5f) add(l, Jewelry.stolen(Jewelry.WATCH.get(), 1));
                add(l, of("rifle_ammo", rng(r, 8, 24)));
                if (r.nextFloat() < 0.25f) add(l, of(r.nextBoolean() ? "assault_rifle" : "smg", 1));
            }
            case "insurgent_village", "insurgent_city" -> {   // militia stores
                add(l, of(r.nextBoolean() ? "rifle_ammo" : "pistol_ammo", rng(r, 8, 24)));
                if (r.nextFloat() < 0.4f) add(l, of("frag_grenade", rng(r, 1, 3)));
                if (r.nextFloat() < 0.15f) add(l, of(r.nextBoolean() ? "assault_rifle" : "smg", 1));
                if (r.nextFloat() < 0.5f) add(l, net.indcomplex.security.SecItems.cash(rng(r, 150, 600)));
                add(l, new ItemStack(r.nextBoolean() ? Items.BREAD : Items.COOKED_MUTTON, rng(r, 2, 6)));
                if (r.nextFloat() < 0.3f) net.indcomplex.security.Loot.cargo(r).stream().limit(1).forEach(l::add);
            }
            default -> {                         // base / outpost armory
                add(l, of(r.nextBoolean() ? "rifle_ammo" : "pistol_ammo", rng(r, 12, 32)));
                if (r.nextFloat() < 0.5f) add(l, of("frag_grenade", rng(r, 1, 4)));
                if (r.nextFloat() < 0.25f) add(l, of(r.nextBoolean() ? "steel_helmet" : "ballistic_vest", 1));
                if (r.nextFloat() < 0.15f) add(l, of(r.nextFloat() < 0.6f ? "service_pistol" : "battle_rifle", 1));
                if (r.nextFloat() < 0.1f) add(l, of("ammo_crate", 1));
                add(l, new ItemStack(Items.BREAD, rng(r, 2, 5)));
            }
        }
        return l;
    }

    // ------------------------------------------------------------------ saved state
    static final class Data extends SavedData {
        final Map<Long, Long> last = new HashMap<>();
        final Set<Long> player = new HashSet<>();
        static Data get(ServerLevel lv) {
            return lv.getServer().overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, Data::load, null), "indc_lootspots");
        }
        static Data load(CompoundTag t, HolderLookup.Provider p) {
            Data d = new Data();
            long[] a = t.getLongArray("pos"), b = t.getLongArray("time");
            for (int i = 0; i < Math.min(a.length, b.length); i++) d.last.put(a[i], b[i]);
            for (long x : t.getLongArray("player")) d.player.add(x);
            return d;
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider p) {
            long[] a = new long[last.size()], b = new long[last.size()]; int i = 0;
            for (var e : last.entrySet()) { a[i] = e.getKey(); b[i++] = e.getValue(); }
            t.putLongArray("pos", a); t.putLongArray("time", b);
            t.putLongArray("player", player.stream().mapToLong(Long::longValue).toArray());
            return t;
        }
    }

    // ------------------------------------------------------------------ test command: /indcloot selftest (nearest loot container within 48 blocks)
    private static void commands(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("indcloot").requires(s -> s.hasPermission(2))
            .then(Commands.literal("selftest").executes(c -> {
                ServerLevel lv = c.getSource().getLevel(); BlockPos at = BlockPos.containing(c.getSource().getPosition());
                String kind = kindAt(lv, at);
                BlockPos best = null; double bd = Double.MAX_VALUE;
                for (BlockPos q : BlockPos.betweenClosed(at.offset(-110, -20, -110), at.offset(110, 20, 110))) {
                    if (!isBox(lv.getBlockState(q))) continue;
                    double dd = q.distSqr(at); if (dd < bd) { bd = dd; best = q.immutable(); }
                }
                String res;
                if (kind == null) res = "FAIL not inside a loot place";
                else if (best == null) res = "FAIL no chest or barrel within 110 blocks (" + kind + ")";
                else {
                    Container box = (Container) lv.getBlockEntity(best);
                    Data dd = Data.get(lv); dd.last.remove(best.asLong());
                    for (int i = 0; i < box.getContainerSize(); i++) box.setItem(i, ItemStack.EMPTY);
                    int a = opened(lv, best, false);                                  // first open: fills
                    for (int i = 0; i < box.getContainerSize(); i++) box.setItem(i, ItemStack.EMPTY);   // looted
                    int b = opened(lv, best, false);                                  // too soon: stays empty
                    dd.last.put(best.asLong(), lv.getGameTime() - CrimeConfig.restockTicks() - 1);
                    int k = opened(lv, best, false);                                  // after the restock time: refills
                    boolean ok = a > 0 && b == 0 && k > 0;
                    res = (ok ? "PASS" : "FAIL") + " " + kind + " at " + best.toShortString() + " first=" + a + " tooSoon=" + b + " afterTimer=" + k + " restockMin=" + CrimeConfig.restockTicks() / 1200;
                }
                IndComplex.LOG.info("lootspots selftest: {}", res);
                c.getSource().sendSuccess(() -> Component.literal(res), false);
                return 1;
            })));
    }
}
