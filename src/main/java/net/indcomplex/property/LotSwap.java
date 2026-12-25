/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

import net.indcomplex.IndComplex;
import net.indcomplex.factions.FactionData;
import net.indcomplex.world.Canvas;
import net.indcomplex.world.SafeSwap;
import net.indcomplex.world.arch.Tpl;
import net.indcomplex.world.plan.Plan;
import net.indcomplex.world.plan.PlanBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class LotSwap {
    private LotSwap() {}
    private static final int VERSION = 3;
    private static int ticks = -1;

    public static void init() {
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> ticks = 0);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> { if (ticks >= 0 && ++ticks >= 240) { ticks = -1; register(e.getServer()); } });   // after CityLots (200)
    }

    /**
     * A capital or town that has just been built: its buildings and stalls are the current ones, so nothing of it is swapped at a later start.
     * Without this every unsold shop and office in it says "Being rebuilt" after the next restart. Same plan and keys as in register().
     */
    public static void builtNew(ServerLevel ow, String nation, int cx, int cz) {
        if (!net.indcomplex.map.NationMap.mapMode) return;
        net.indcomplex.map.NationMap.Site ms = net.indcomplex.map.NationMap.get().siteAt(cx, cz, 2);
        if (ms == null || !ms.kind().equals("capital") && !ms.kind().equals("town")) return;
        int size = ms.kind().equals("capital") ? net.indcomplex.factions.Factions.citySize() : net.indcomplex.factions.Factions.townSize();
        long seed = (long) cx * 341873128712L + cz * 132897987541L + nation.hashCode();
        Plan plan = PlanBuilder.find(nation, ms.kind(), size, seed, PlanBuilder.mapHarbour(cx, cz));
        if (plan == null) return;
        String at = plan.nation + "_" + cx + "_" + cz + "_";
        for (int i = 0; i < plan.buildings.size(); i++) {
            SafeSwap.done(ow, "lot030:" + at + i, VERSION);
            SafeSwap.done(ow, "name032:" + at + i, 1);
        }
        Direction[] st = PlanBuilder.stalls(plan);
        for (int i = 0; i < st.length; i++) if (st[i] != null) SafeSwap.done(ow, "stall031:" + at + i + ":dug", 1);
    }

    private static void register(MinecraftServer server) {
        try {
            if (!net.indcomplex.map.NationMap.mapMode) return;
            ServerLevel ow = server.overworld();
            int n = 0, names = 0; long nameNs = 0;
            java.util.List<LotTrees.Design> designs = new java.util.ArrayList<>(), houses = new java.util.ArrayList<>();
            for (FactionData.Site s : new java.util.ArrayList<>(FactionData.get(ow).sites)) {
                net.indcomplex.map.NationMap.Site ms = net.indcomplex.map.NationMap.get().siteAt(s.x(), s.z(), 2);
                if (ms == null) continue;
                String findKind; int size;
                if (ms.kind().equals("capital")) { findKind = "capital"; size = net.indcomplex.factions.Factions.citySize(); }
                else if (ms.kind().equals("town")) { findKind = "town"; size = net.indcomplex.factions.Factions.townSize(); }
                else continue;
                long seed = (long) s.x() * 341873128712L + s.z() * 132897987541L + s.nation().hashCode();
                Plan plan = PlanBuilder.find(s.nation(), findKind, size, seed, PlanBuilder.mapHarbour(s.x(), s.z()));
                if (plan == null) continue;
                Rotation rot = net.indcomplex.factions.Factions.rotOf(ms.rot());
                for (int i = 0; i < plan.buildings.size(); i++) {
                    if (add(ow, plan, i, seed, s.x(), s.y(), s.z(), size, rot)) n++;
                    long t0 = System.nanoTime();
                    if (NameSwap.add(ow, plan, i, seed, s.x(), s.y(), s.z(), size, rot)) names++;
                    nameNs += System.nanoTime() - t0;
                    LotTrees.Design g = design(plan, i, seed, s.x(), s.y(), s.z(), size, rot);
                    if (g != null) designs.add(g);
                    else { LotTrees.Design h = building(plan, i, seed, s.x(), s.y(), s.z(), size, rot); if (h != null) houses.add(h); }
                }
                GroundDig.site(ow, plan, seed, s.x(), s.y(), s.z(), size, rot);
                stalls(ow, plan, seed, s.x(), s.y(), s.z(), size, rot);
            }
            IndComplex.LOG.info("lot swap: {} town lots to check for the furnished interiors", n);
            IndComplex.LOG.info("lot swap: {} front names to check, worked out in {} ms", names, nameNs / 1_000_000);
            DoorSteps.register(ow);
            IndComplex.LOG.info("lot swap: {} pharmacies to check", net.indcomplex.pharma.PharmacySwap.register(ow));
            LotTrees.register(ow, designs, houses);
            IndComplex.LOG.info("lot swap: {} airport buildings to check", net.indcomplex.aviation.HangarSwap.register(ow));
            IndComplex.LOG.info("lot swap: {} drydock halls to check", net.indcomplex.shipyard.DockSwap.register(ow));
            if (net.indcomplex.core.Lanes.on("roadsteps")) net.indcomplex.factions.RoadSteps.register(ow);
        } catch (Exception e) { IndComplex.LOG.warn("lot swap failed", e); }
    }

    private static void stalls(ServerLevel ow, Plan plan, long seed, int cx, int y, int cz, int size, Rotation rot) {
        Direction[] st = PlanBuilder.stalls(plan);
        java.util.Map<Long, Boolean> green = PlanBuilder.green(plan);
        int x0 = cx - size / 2, z0 = cz - size / 2;
        for (int i = 0; i < st.length; i++) {
            Direction f = st[i]; if (f == null) continue;
            int who = i; Plan.Person q = plan.people.get(i); Direction r = f.getClockWise();
            BlockPos p = CityLots.pos(x0, y, z0, size, rot, q.x() - 2 * r.getStepX(), 0, q.z() - 2 * r.getStepZ());   // box includes the old seller's row
            BlockPos e = CityLots.pos(x0, y, z0, size, rot, q.x() + 2 * r.getStepX() + 3 * f.getStepX(), q.y() + 4, q.z() + 2 * r.getStepZ() + 3 * f.getStepZ());
            java.util.Set<Long> tree = PlanBuilder.tree(green, q, f);
            BoundingBox box = BoundingBox.fromCorners(p, e);
            for (long k : tree) box.encapsulate(CityLots.pos(x0, y, z0, size, rot, BlockPos.getX(k), BlockPos.getY(k), BlockPos.getZ(k)));
            SafeSwap.Plan now = c -> {
                for (long k : tree) c.set(BlockPos.getX(k), BlockPos.getY(k), BlockPos.getZ(k), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                net.indcomplex.world.NationStall.draw(c::set, plan.nation, q.x(), q.y(), q.z(), f, who);
            };
            SafeSwap.Frame frame = new SafeSwap.Frame(x0, y, z0, size, size, rot);
            BlockPos was = CityLots.pos(x0, y, z0, size, rot, q.x(), q.y(), q.z()), to = CityLots.pos(x0, y, z0, size, rot, q.x() + 2 * f.getStepX(), q.y(), q.z() + 2 * f.getStepZ());
            // the trader is a faction Soldier, not a drawn seller: moved behind the counter once the stall stands
            GroundDig.addStall(ow, plan, seed, "stall031:" + plan.nation + "_" + cx + "_" + cz + "_" + i, 1, box, new SafeSwap.Plan() {
                public void draw(net.indcomplex.world.Canvas c) { now.draw(c); }
                @Override public java.util.List<SafeSwap.Plan> old() { return java.util.List.of(c -> PlanBuilder.drawOldStall(c, plan, who, f, tree)); }
                @Override public SafeSwap.Frame frame(BoundingBox b) { return frame; }
                @Override public void after(ServerLevel lv) {
                    for (net.indcomplex.factions.Soldier s : lv.getEntitiesOfClass(net.indcomplex.factions.Soldier.class, new net.minecraft.world.phys.AABB(was).inflate(24)))
                        if (s.role().equals("merchant") && s.post().distManhattan(was) <= 2) { s.movePost(to); IndComplex.LOG.info("stall031: trader at {} now behind the counter at {}", was.toShortString(), to.toShortString()); return; }
                    // nobody has this post any more (killed, or suffocated in old ground): a stall without a trader sells nothing
                    if (net.indcomplex.factions.Factions.spawn(lv, plan.nation, "merchant", to, to, null, -1) != null) IndComplex.LOG.info("stall031: new trader behind the counter at {}", to.toShortString());
                }
            });
        }
    }

    /** A plan building that is for sale, with the box it stands in (one block of margin). null = not a lot, or no template for this nation. */
    private static LotTrees.Design design(Plan plan, int i, long seed, int cx, int y, int cz, int size, Rotation rot) {
        Plan.Bld b = plan.buildings.get(i);
        boolean lot = b.sale() || b.func().isEmpty() && b.shop().isEmpty() && (b.use().equals("shop") || b.use().equals("office"));
        return lot ? building(plan, i, seed, cx, y, cz, size, rot) : null;
    }

    /** Any plan building, for sale or not: the box it stands in. null = no template for this nation. */
    private static LotTrees.Design building(Plan plan, int i, long seed, int cx, int y, int cz, int size, Rotation rot) {
        Plan.Bld b = plan.buildings.get(i);
        int h = 0; int[] wd = null;   // the real size of this nation's building: PlanBuilder.sizeOf only knows tarnfell and says 12x12 for the rest, which cut the swap short
        for (net.indcomplex.world.Arch.Choice c : net.indcomplex.world.Arch.choices(plan.nation, b.use())) if (c.name().equals(b.name())) { h = c.h(); wd = new int[]{c.w(), c.d()}; }
        if (h <= 0) return null;
        boolean ns = PlanBuilder.dirOf(b.front()).getAxis() == Direction.Axis.Z;
        int ex = ns ? wd[0] : wd[1], ez = ns ? wd[1] : wd[0];
        int x0 = cx - size / 2, z0 = cz - size / 2;
        BlockPos p = CityLots.pos(x0, y, z0, size, rot, b.x() - 1, 0, b.z() - 1), q = CityLots.pos(x0, y, z0, size, rot, b.x() + ex, h + 2, b.z() + ez);
        return new LotTrees.Design(BoundingBox.fromCorners(p, q), plan.nation, plan, seed, i, x0, y, z0, size, rot);
    }

    private static boolean add(ServerLevel ow, Plan plan, int i, long seed, int cx, int y, int cz, int size, Rotation rot) {
        Plan.Bld b = plan.buildings.get(i);
        LotTrees.Design g = design(plan, i, seed, cx, y, cz, size, rot);
        String file = plan.nation + "/" + b.use() + "/" + b.name() + ".nbt";
        if (g == null || !Tpl.hasOld("arch_old030", file) && !Tpl.hasOld("arch_old030r", file)) return false;
        SafeSwap.Plan now = draw(plan, seed, i, null);
        SafeSwap.Frame frame = new SafeSwap.Frame(g.x0(), y, g.z0(), size, size, rot);
        SafeSwap.add(ow, "lot030:" + plan.nation + "_" + cx + "_" + cz + "_" + i, VERSION, g.box(),
                SafeSwap.plan(frame, now, draw(plan, seed, i, "arch_old030"), draw(plan, seed, i, "arch_old030r")));
        return true;
    }

    private static SafeSwap.Plan draw(Plan plan, long seed, int i, String folder) {
        return (Canvas c) -> {
            c.skin = plan.nation;
            Tpl.oldFolder = folder;
            try { PlanBuilder.drawBuilding(c::set, plan, seed, i); }
            finally { Tpl.oldFolder = null; }
        };
    }
}
