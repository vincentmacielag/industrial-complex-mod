/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.bigrides;

import net.indcomplex.economy.Bank;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.Map;

/** Wreck sites: found once in deep water, shown as one unsaved entity while somebody is near, emptied by the submarine's arm. */
public final class Wrecks {
    private Wrecks() {}

    public static final int MAX = 4;
    static final long AGAIN = 48_000;   // two game days
    static final int SHOW = 64, HIDE = 96;
    private static final Map<Integer, WreckEntity> SHOWN = new HashMap<>();

    static void forget() { SHOWN.clear(); }

    static void tick(ServerTickEvent.Post e) {
        if (!Bigrides.on() || e.getServer().getTickCount() % 20 != 9) return;
        ServerLevel lv = e.getServer().overworld();
        if (lv.players().isEmpty()) return;
        WreckData d = WreckData.get(lv);
        long now = lv.getGameTime();
        if (d.cooling.removeIf(t -> now >= t)) d.setDirty();
        if (d.spots.size() + d.cooling.size() < MAX) look(lv, d, lv.random);
        for (WreckData.Spot s : d.spots.toArray(WreckData.Spot[]::new)) show(lv, d, s);
    }

    /** try a few places for one new site; the next tick tries again */
    private static void look(ServerLevel lv, WreckData d, RandomSource rnd) {
        ServerPlayer p = lv.players().get(rnd.nextInt(lv.players().size()));
        for (int i = 0; i < 4; i++) {
            double a = rnd.nextDouble() * Math.PI * 2, far = 400 + rnd.nextInt(3600);
            int x = Mth.floor(p.getX() + Math.cos(a) * far), z = Mth.floor(p.getZ() + Math.sin(a) * far);
            if (!lv.getWorldBorder().isWithinBounds((double) x, (double) z)) continue;
            int depth = Sea.depth(lv, x, z);
            if (depth < Sea.MIN_DEPTH || depth > Sea.MAX_DEPTH || Sea.blocked(lv, x, z) != null) continue;
            if (d.spots.stream().anyMatch(s -> Math.hypot(s.x() - x, s.z() - z) < 500)) continue;
            d.spots.add(new WreckData.Spot(d.nextId++, x, z, depth, rnd.nextInt(3)));
            d.setDirty();
            return;
        }
    }

    private static boolean playerWithin(ServerLevel lv, WreckData.Spot s, double r) {
        for (ServerPlayer p : lv.players()) if (Math.hypot(p.getX() - s.x(), p.getZ() - s.z()) < r) return true;
        return false;
    }

    private static void show(ServerLevel lv, WreckData d, WreckData.Spot s) {
        WreckEntity have = SHOWN.get(s.id());
        if (have != null && (have.isRemoved() || have.level() != lv)) { SHOWN.remove(s.id()); have = null; }
        if (have != null) {
            if (!playerWithin(lv, s, HIDE)) { have.discard(); SHOWN.remove(s.id()); }
            return;
        }
        if (!playerWithin(lv, s, SHOW) || !lv.hasChunk(s.x() >> 4, s.z() >> 4)) return;
        int floor = lv.getHeight(Heightmap.Types.OCEAN_FLOOR, s.x(), s.z());
        int top = lv.getHeight(Heightmap.Types.WORLD_SURFACE, s.x(), s.z());
        if (top - floor < 5 || Sea.blocked(lv, s.x(), s.z()) != null) { d.spots.remove(s); d.setDirty(); return; }
        WreckEntity w = BigridesSea.WRECK.get().create(lv);
        if (w == null) return;
        w.spot = s.id();
        w.setKind(s.kind());
        w.moveTo(s.x() + 0.5, floor, s.z() + 0.5, (s.id() * 73) % 360, 0);
        lv.addFreshEntity(w);
        SHOWN.put(s.id(), w);
    }

    static WreckData.Spot near(ServerLevel lv, double x, double z, double reach) {
        WreckData.Spot best = null;
        for (WreckData.Spot s : WreckData.get(lv).spots) {
            double d = Math.hypot(s.x() + 0.5 - x, s.z() + 0.5 - z);
            if (d < reach) { reach = d; best = s; }
        }
        return best;
    }

    /** Empty a site into the player's inventory. Returns the number of crates, 0 when nothing was done. */
    static int salvage(ServerLevel lv, ServerPlayer p, int spot) {
        WreckData d = WreckData.get(lv);
        WreckData.Spot s = d.spots.stream().filter(q -> q.id() == spot).findFirst().orElse(null);
        if (s == null) return 0;
        if (p.getInventory().items.stream().filter(ItemStack::isEmpty).count() < 2) {
            p.displayClientMessage(Component.literal("Make room first: you need two free inventory slots."), true);
            return 0;
        }
        d.spots.remove(s);
        d.cooling.add(lv.getGameTime() + AGAIN);
        d.setDirty();
        WreckEntity w = SHOWN.remove(spot);
        if (w != null) w.discard();
        int crates = 6 + lv.random.nextInt(5);
        Bank.give(p, new ItemStack(BigridesSea.CRATE.get(), crates));
        boolean find = lv.random.nextFloat() < 0.1f;
        if (find) Bank.give(p, new ItemStack(BigridesSea.SEXTANT_ITEM.get()));
        lv.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.NEUTRAL, 1.5f, 0.7f);
        p.sendSystemMessage(Component.literal("Salvaged " + crates + " crates" + (find ? " and a brass sextant" : "") + ". Port Authority buys them."));
        return crates;
    }

    static String compass(double dx, double dz) {
        String[] n = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        return n[Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(dx, -dz)) / 45.0), 8)];
    }
}
