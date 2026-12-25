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
import net.indcomplex.factions.Estate;
import net.indcomplex.world.Arch;
import net.indcomplex.world.Canvas;
import net.indcomplex.world.SafeSwap;
import net.indcomplex.world.arch.Tpl;
import net.indcomplex.world.plan.Plan;
import net.indcomplex.world.plan.PlanBuilder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class NameSwap {
    private NameSwap() {}
    private static final Set<String> MAIN_STREET = Set.of("bakery_pink", "grocery_corner", "gun_shop", "mainstreet_store");

    /** true = this building has a name to exchange in this world. */
    static boolean add(ServerLevel ow, Plan plan, int i, long seed, int cx, int y, int cz, int size, Rotation rot) {
        String key = "name032:" + plan.nation + "_" + cx + "_" + cz + "_" + i;
        if (SafeSwap.version(ow, key) >= 1) return false;
        int x0 = cx - size / 2, z0 = cz - size / 2;
        List<Canvas.Label> now = labels(plan, seed, i, false), was = labels(plan, seed, i, true), names = new ArrayList<>();
        String design = plan.buildings.get(i).name();
        // Red Mesa's shops never had a name; Sunreach's main-street names were made bigger in the template itself
        boolean added = plan.nation.equals("red_mesa") && design.startsWith("shop_"), enlarged = plan.nation.equals("sunreach") && MAIN_STREET.contains(design);
        Set<String> fresh = new HashSet<>();
        List<Float> old = new ArrayList<>();
        BoundingBox box = null;
        for (int k = 0; k < now.size() && k < was.size(); k++) {
            boolean main = enlarged && now.get(k).scale() > 2;
            if ((now.get(k).color() & Tpl.GROWN) == 0 && !added && !main) continue;
            if (added) fresh.add(now.get(k).text());
            Canvas.Label a = Estate.world(rot, x0, y, z0, size, size, now.get(k)), b = Estate.world(rot, x0, y, z0, size, size, was.get(k));
            BoundingBox at = BoundingBox.fromCorners(net.minecraft.core.BlockPos.containing(a.x(), a.y(), a.z()), net.minecraft.core.BlockPos.containing(b.x(), b.y(), b.z()));
            if (box == null) box = at; else box.encapsulate(at);
            box.encapsulate(net.minecraft.core.BlockPos.containing(a.x() - a.facing().getStepX(), a.y(), a.z() - a.facing().getStepZ()));   // the wall behind: a sign hangs just outside its claim
            names.add(a);
            old.add(main ? 0.75f : added ? 0f : b.scale());
        }
        if (box == null) { SafeSwap.done(ow, key, 1); return false; }
        BoundingBox area = box;
        SafeSwap.add(ow, key, 1, area, c -> {
            for (int k = 0; k < names.size(); k++) {
                if (!fresh.contains(names.get(k).text()) && !hangs(ow, area, names.get(k).text())) continue;
                Canvas.Label l = fit(ow, names.get(k), old.get(k), true);
                // a lamp and no other spot: the name hangs behind the lamp rather than not at all
                if (l == null) l = fit(ow, names.get(k), old.get(k), false);
                if (l != null) c.labels.add(l);   // null = the old sign stays as it is
            }
        });
        return true;
    }

    private static List<Canvas.Label> labels(Plan plan, long seed, int i, boolean small) {
        Tpl.smallNames = small;
        try { Arch.Placed p = PlanBuilder.drawBuilding((x, y, z, s) -> {}, plan, seed, i); return p == null ? List.of() : p.labels(); }
        finally { Tpl.smallNames = false; }
    }

    /**
     * The template had free wall there, the town may not (a pier, a neighbour): the new name is cut to the longest stretch of its width with no
     * solid block (and, with lamps, no street lamp) in its own block layer or the one in front. Null when that is no real gain over the old sign,
     * or too small to read.
     */
    private static Canvas.Label fit(ServerLevel lv, Canvas.Label l, float oldScale, boolean lamps) {
        boolean alongX = l.facing().getStepZ() != 0;
        double wide = Tpl.px(l.text()) * 0.025, c = alongX ? l.x() : l.z(), lo = c - wide * l.scale() / 2, hi = c + wide * l.scale() / 2;
        int row = (int) Math.floor(l.y() + 0.14 * l.scale());
        double from = lo, bestFrom = lo, bestTo = lo;
        for (int a = (int) Math.floor(lo); a <= (int) Math.floor(hi); a++) {
            boolean blocked = false;
            for (int d = 0; d <= 1; d++) {
                var p = net.minecraft.core.BlockPos.containing(alongX ? a + 0.5 : l.x() + d * l.facing().getStepX(), row, alongX ? l.z() + d * l.facing().getStepZ() : a + 0.5);
                var s = lv.getBlockState(p);
                for (int f = d; lamps && d == 1 && f <= 5; f++)   // a street lamp post further out cuts the name in two just as well
                    blocked |= lamp(lv, p.relative(l.facing(), f - d));
                blocked |= lamps && lamp(lv, p) || s.canOcclude() && !(s.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock) && !(s.getBlock() instanceof net.minecraft.world.level.block.SnowLayerBlock);
            }
            if (blocked) from = a + 1;
            else if (Math.min(hi, a + 1) - from > bestTo - bestFrom) { bestFrom = from; bestTo = Math.min(hi, a + 1); }
        }
        if (bestTo - bestFrom >= hi - lo - 0.01) return l;
        float scale = (float) Math.min(l.scale(), (bestTo - bestFrom - 0.25) / wide);
        if (scale <= Math.max(oldScale * 1.15f, 0.4f)) return null;
        double mid = (bestFrom + bestTo) / 2;
        return new Canvas.Label(alongX ? mid : l.x(), row + 0.5 - 0.14 * scale, alongX ? l.z() : mid, l.facing(), scale, l.text(), l.color());
    }

    private static boolean lamp(ServerLevel lv, net.minecraft.core.BlockPos p) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(lv.getBlockState(p).getBlock()).getPath().equals("street_light");
    }

    private static boolean hangs(ServerLevel lv, BoundingBox box, String text) {
        String t = "\"" + text.replace("\"", "'") + "\"";
        for (Display.TextDisplay td : lv.getEntitiesOfClass(Display.TextDisplay.class, AABB.of(box).inflate(2)))
            if (td.saveWithoutId(new CompoundTag()).getString("text").contains(t)) return true;
        return false;
    }
}
