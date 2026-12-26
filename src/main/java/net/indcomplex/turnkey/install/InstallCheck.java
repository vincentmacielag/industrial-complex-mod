/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.install;

import net.indcomplex.construct.Looks;
import net.indcomplex.IndComplex;
import net.indcomplex.construct.Plans;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;

import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.core.Checks;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.MachineType;
import net.indcomplex.turnkey.Placed;
import net.indcomplex.turnkey.Spot;
import net.indcomplex.turnkey.Spots;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;

/** /indc check turnkey_install: every spot is a real item of the right size, fits all four ways and shares no cell. */
final class InstallCheck {
    private InstallCheck() {}
    private static final String[] PIECES = {"chip_fab_shell", "computer_factory", "med_works", "warehouse", "data_hall", "power_yard",
            "factory", "complex", "aerospace_works", "hangar", "test_site", "command_center_hall"};

    static void init() {
        Checks.add("turnkey_install", r -> {
            ServerLevel lv = r.server.overworld();
            for (String id : PIECES) {
                Catalogue.Piece p = Catalogue.piece(id);
                if (!r.check(id + " is in the catalogue", p != null)) continue;
                r.check(id + " has spots", !Rooms.spots(lv, id, 0, 0).isEmpty());
            }
            spots(r, lv);
            r.check("fee is a tenth, rounded up", Spots.fee(1000) == 100 && Spots.fee(1001) == 101);
            r.done();
        });
    }
    /** Every building sold with equipment, every tier, style and turn: each machine must have a free, floored, reachable place clear of doors. */
    private static void spots(Checks.Report r, ServerLevel lv) {
        Map<String, String> hits = new LinkedHashMap<>();
        int buildings = 0, machines = 0;
        for (Catalogue.Piece p : Catalogue.pieces()) {
            List<Integer> styles = new ArrayList<>(Looks.of(p.id()));
            for (int i = 0; i < Math.max(1, p.styles().size()); i++) styles.add(i);
            for (int style : styles) for (int tier = 0; tier < p.tiers(); tier++) {
                if (Spots.of(p.id(), style).isEmpty()) continue;
                List<Spot> spots = Rooms.spots(lv, p.id(), tier, style);
                for (int rot = 0; rot < 4; rot++) {
                    Plans.Plan plan = Plans.piece(lv, p, tier, style, rot, 0, 0, 64);
                    if (plan == null) continue;
                    buildings++;
                    Map<BlockPos, Spot> used = new HashMap<>();
                    Map<Spot, List<BlockPos>> at = new LinkedHashMap<>();
                    Map<Spot, String> bad = new LinkedHashMap<>();
                    for (Spot t : spots) {
                        machines++;
                        Placed pl = t.auto() ? null : Spots.place(p, 0, tier, style, rot, 0, 0, 64, t);
                        if (pl == null) { bad.put(t, "no place"); continue; }
                        MachineType m = Rooms.type(t.item());
                        List<BlockPos> cells = Install.cells(pl, m);
                        boolean hangs = Install.hangs(BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse(t.item())));
                        if (!cells.stream().allMatch(pl::has)) bad.put(t, "does not fit its box");
                        at.put(t, cells);
                        for (BlockPos q : cells) {
                            BlockState now = plan.blocks.get(q);
                            if (now != null && !now.isAir() && !(now.canBeReplaced() && now.getFluidState().isEmpty()))
                                bad.putIfAbsent(t, "blocked by " + BuiltInRegistries.BLOCK.getKey(now.getBlock()).getPath() + " at " + q.toShortString());
                            if (q.getX() < plan.x0 || q.getX() > plan.x1 || q.getZ() < plan.z0 || q.getZ() > plan.z1) bad.putIfAbsent(t, "outside at " + q.toShortString());
                            if (hangs && !faces(plan.blocks.get(q.relative(pl.facing().getOpposite())), pl.facing())) bad.putIfAbsent(t, "no wall behind at " + q.toShortString());
                            for (Direction d : Direction.Plane.HORIZONTAL) if (door(plan.blocks.get(q.relative(d)))) bad.putIfAbsent(t, "in front of a door at " + q.toShortString());
                            Spot other = used.put(q, t);
                            if (other != null && other != t && (other.set().isEmpty() || t.set().isEmpty() || other.set().equals(t.set()))) bad.putIfAbsent(t, "overlaps " + other.id());
                        }
                    }
                    at.forEach((t, cells) -> {
                        if (Install.hangs(BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse(t.item())))) return;
                        for (BlockPos q : cells) if (q.getY() == cells.get(0).getY() && q.getY() > 65 && !used.containsKey(q.below()) && !sturdy(plan.blocks.get(q.below()))
                                && !t.item().contains("tower") && !t.item().contains("arm")) bad.putIfAbsent(t, "no floor under " + q.toShortString());
                    });
                    Set<BlockPos> walk = walk(plan, used.keySet());
                    at.forEach((t, cells) -> {
                        if (cells.get(0).getY() == 65 && cells.stream().noneMatch(q -> Direction.Plane.HORIZONTAL.stream().anyMatch(d -> walk.contains(q.relative(d)))))
                            bad.putIfAbsent(t, "cannot be walked to");
                    });
                    int turn = rot, lvl = tier;
                    bad.forEach((t, why) -> hits.merge(p.id() + " style " + style + " tier " + lvl + " " + t.id() + " [" + why.replaceAll(" (at|under) -?\\d.*", "") + "] turns",
                            "" + turn, String::concat));
                }
            }
        }
        hits.forEach((k, v) -> IndComplex.LOG.info("SPOTHIT {} {}", k, v));
        r.check("spots: " + buildings + " buildings, " + machines + " machine places, all free", hits.isEmpty(), hits.size() + " hits");
    }

    private static boolean door(BlockState b) { return b != null && BuiltInRegistries.BLOCK.getKey(b.getBlock()).getPath().contains("door"); }

    private static boolean faces(BlockState b, Direction f) { return b != null && b.isFaceSturdy(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, f); }
    private static boolean sturdy(BlockState b) { return b != null && b.isFaceSturdy(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, Direction.UP); }

    /** Where a player on foot gets to from outside, on the ground floor and up single steps. */
    private static Set<BlockPos> walk(Plans.Plan plan, Set<BlockPos> machines) {
        Set<BlockPos> seen = new HashSet<>();
        Deque<BlockPos> todo = new ArrayDeque<>();
        todo.add(new BlockPos(plan.x0 - 1, 65, plan.z0 - 1));
        while (!todo.isEmpty()) {
            BlockPos q = todo.poll();
            for (Direction d : Direction.Plane.HORIZONTAL) for (int dy = -1; dy <= 1; dy++) {
                BlockPos n = q.relative(d).above(dy);
                if (n.getX() < plan.x0 - 1 || n.getX() > plan.x1 + 1 || n.getZ() < plan.z0 - 1 || n.getZ() > plan.z1 + 1 || n.getY() < 65 || n.getY() > 68) continue;
                BlockState under = plan.blocks.get(n.below());   // 042: stairs are walked on too (the old control center is entered over its lobby stairs)
                if (n.getY() > 65 && !sturdy(under) && !(under != null && under.getBlock() instanceof net.minecraft.world.level.block.StairBlock)) continue;
                if (open(plan, machines, n) && open(plan, machines, n.above()) && seen.add(n)) todo.add(n);
            }
        }
        return seen;
    }

    private static boolean open(Plans.Plan plan, Set<BlockPos> machines, BlockPos q) {
        BlockState b = plan.blocks.get(q);
        return !machines.contains(q) && (b == null || door(b) || b.getBlock() instanceof FenceGateBlock || b.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).max(Direction.Axis.Y) <= 0.5);
    }
}
