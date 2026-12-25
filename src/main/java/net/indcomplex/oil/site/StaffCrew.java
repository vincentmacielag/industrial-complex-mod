/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Lanes;
import net.indcomplex.world.Names;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@EventBusSubscriber(modid = IndComplex.MODID)
public final class StaffCrew {
    private StaffCrew() {}

    private static final int STEP = 10, DWELL = 100, HOP = 14, STUCK = 60, TOO_LONG = 900;

    private static final class Walk {
        OilWorker npc;
        int next, dwell, still, age;
        BlockPos last;
    }

    private static final Map<String, Walk> WALKS = new HashMap<>();

    @SubscribeEvent
    static void tick(ServerTickEvent.Post e) {
        MinecraftServer server = e.getServer();
        if (server.getTickCount() % STEP != 0) return;
        for (RefinerySite s : OilSites.get(server).sites.values()) refresh(server, s);
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent e) { WALKS.clear(); }

    /** The site is gone (plot sold): its people leave. */
    static void clear(String plot) {
        for (Role r : Role.values()) {
            Walk w = WALKS.remove(plot + "/" + r.ordinal());
            if (w != null) w.npc.discard();
        }
    }

    /** Brings the people of one site in line with its pay roll and moves them on. */
    static void refresh(MinecraftServer server, RefinerySite s) {
        OilPlots.Plot plot = OilPlots.plot(s.plot);
        if (plot == null) return;
        ServerLevel lv = server.overworld();
        StaffData.Crew c = StaffData.get(server).crew(s.plot);
        boolean open = Lanes.on("oil") && OilSiteModule.online(server, s);
        for (Role r : Role.values()) {
            String key = s.plot + "/" + r.ordinal();
            Walk w = WALKS.get(key);
            if (!open || !c.has(r)) {
                if (w != null) { w.npc.discard(); WALKS.remove(key); }
                continue;
            }
            if (w != null && w.npc.isRemoved()) { WALKS.remove(key); w = null; }
            if (w == null) {
                w = spawn(lv, plot, r);
                if (w != null) WALKS.put(key, w);
                continue;
            }
            step(lv, plot, s, r, w, c.waits(r));
        }
    }

    private static final int GATE_U = 103, GATE_V = 205;

    private static BlockPos stand(ServerLevel lv, OilPlots.Plot plot, int u, int v) {
        BlockPos gate = plot.at(GATE_U, GATE_V, 0), at = plot.at(u, v, 0);
        if (!lv.isPositionEntityTicking(at) || !lv.hasChunk(gate.getX() >> 4, gate.getZ() >> 4)) return null;
        int ground = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, gate.getX(), gate.getZ());
        // the cell itself first, then around it: a pipe or a post may stand on the planned cell
        for (BlockPos c : BlockPos.withinManhattan(new BlockPos(at.getX(), ground, at.getZ()), 2, 0, 2)) {
            if (!lv.hasChunk(c.getX() >> 4, c.getZ() >> 4)) continue;
            for (int dy : new int[]{0, 1, -1, 2, -2, 3, -3}) {
                BlockPos p = c.above(dy);
                if (lv.getBlockState(p.below()).isFaceSturdy(lv, p.below(), net.minecraft.core.Direction.UP)
                        && lv.getBlockState(p).getCollisionShape(lv, p).isEmpty() && lv.getBlockState(p.above()).getCollisionShape(lv, p.above()).isEmpty()) return p.immutable();
            }
        }
        return new BlockPos(at.getX(), lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()), at.getZ());
    }

    private static Walk spawn(ServerLevel lv, OilPlots.Plot plot, Role r) {
        BlockPos at = stand(lv, plot, GATE_U - r.ordinal() + 2, GATE_V);
        if (at == null) return null;
        OilWorker n = StaffBlocks.WORKER.get().create(lv);
        if (n == null) return null;
        n.plot = plot.id();
        n.job = r;
        n.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        n.setup("", "oil", r.skin, Names.random(lv.random) + ", " + r.title, at);
        lv.addFreshEntity(n);
        Walk w = new Walk();
        w.npc = n;
        return w;
    }

    /** The round of one role as plan cells, built from what stands on the site now. */
    static List<int[]> round(RefinerySite s, Role r) {
        List<int[]> l = new ArrayList<>();
        switch (r) {
            case REFINERY_OPERATOR -> {
                l.add(new int[]{60, 95});
                fronts(s, l, false);
            }
            case BARREL_FILLER -> {
                l.add(new int[]{28, 162});
                fronts(s, l, true);
            }
            case DEPOT_LOADER -> { l.add(new int[]{52, 164}); l.add(new int[]{76, 172}); }
            case DRIVER -> { l.add(new int[]{77, 188}); l.add(new int[]{103, 170}); }
            case MANAGER -> { l.add(new int[]{18, 188}); l.add(new int[]{60, 63}); l.add(new int[]{76, 148}); }
        }
        return l;
    }

    private static void fronts(RefinerySite s, List<int[]> l, boolean fillers) {
        for (OilPlots.Spot sp : OilPlots.spots())
            if (s.units.containsKey(sp.id()) && (sp.kind() == UnitKind.FILLER) == fillers)
                l.add(new int[]{sp.u() + sp.w() / 2, sp.v() + sp.d() + 1});
    }

    private static void step(ServerLevel lv, OilPlots.Plot plot, RefinerySite s, Role r, Walk w, boolean waiting) {
        OilWorker n = w.npc;
        List<int[]> round = round(s, r);
        int[] cell = round.get(waiting ? 0 : w.next % round.size());
        BlockPos to = stand(lv, plot, cell[0], cell[1]);
        if (to == null) { n.getNavigation().stop(); return; }
        double dx = to.getX() + 0.5 - n.getX(), dz = to.getZ() + 0.5 - n.getZ(), far = Math.sqrt(dx * dx + dz * dz);
        carry(n, r, !waiting && w.next % round.size() != 0);
        if (far < 1.6 && Math.abs(to.getY() - n.getY()) < 2) {
            n.getNavigation().stop();
            w.still = w.age = 0;
            if (waiting) return;
            w.dwell += STEP;
            if (w.dwell % 30 < STEP) n.swing(InteractionHand.MAIN_HAND);
            if (w.dwell >= DWELL) { w.dwell = 0; w.next++; }
            return;
        }
        w.age += STEP;
        w.still = n.blockPosition().equals(w.last) ? w.still + STEP : 0;
        w.last = n.blockPosition();
        if (w.still >= STUCK || w.age >= TOO_LONG) {
            n.getNavigation().stop();
            n.teleportTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
            w.still = w.age = 0;
            return;
        }
        if (n.getNavigation().isDone() || w.age % 40 == 0) {
            // the path finder has a short range, so go in hops
            double f = Math.min(1, HOP / Math.max(1, far));
            double x = n.getX() + dx * f, z = n.getZ() + dz * f;
            n.getNavigation().moveTo(x, f >= 1 ? to.getY() : n.getY(), z, 1.0);
        }
    }

    private static void carry(OilWorker n, Role r, boolean carrying) {
        ItemStack want = ItemStack.EMPTY;
        if (carrying && (r == Role.DEPOT_LOADER || r == Role.DRIVER)) want = new ItemStack(OilStaff.item(Product.GASOLINE));
        if (!ItemStack.isSameItem(n.getMainHandItem(), want)) n.setItemSlot(EquipmentSlot.MAINHAND, want);
    }
}
