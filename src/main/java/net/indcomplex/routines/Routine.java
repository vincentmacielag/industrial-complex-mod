/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.routines;

import net.indcomplex.core.Hooks;
import net.indcomplex.townlife.TownData;
import net.indcomplex.townlife.TownNpc;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/** Daily routines. Residents leave home 6:00-7:30, walk to a work spot (shop counter, plaza), take lunch around noon, go out in the evening and are home for the night;
 *  shop staff leave when the shops close at 20:00 and are back before 6:00. Decisions are made every few seconds per NPC (Residents.schedule calls townNpc), never per tick. */
public final class Routine {
    private Routine() {}
    static final Set<String> OUT_OF_SCOPE = Set.of("thug", "enforcer", "lookout", "bartender", "clerk", "fixer", "fence", "launderer", "dealer", "smuggler", "car_salesman");
    public static int statWalkers;

    public static boolean townNpc(TownNpc n, ServerLevel lv) {
        String role = n.role(), grp = n.groupName();
        if (OUT_OF_SCOPE.contains(role) || grp.equals("bar") || TownNpc.ARMED.contains(role)) return false;
        long tod = Hours.tod(lv);
        BlockPos home = n.homePos();
        int id = n.getId();
        CompoundTag pd = n.getPersistentData();
        boolean post = grp.equals("shop") || grp.equals("park");
        BlockPos goal; double speed = 0.7; boolean wander = false;
        if (post) {
            boolean away = tod >= Hours.CLOSE_TICK + (id * 37L) % 700 && tod < 23300;
            if (away) goal = bed(n, lv, pd); else { goal = home; wander = false; }
        } else {
            int stag = (int) ((id * 41L) % 1300);
            if (tod < 1500) { goal = tod >= stag ? work(n, lv, pd, home) : home; speed = 0.75; wander = tod >= stag; }
            else if (tod < 5500) { goal = work(n, lv, pd, home); wander = true; }
            else if (tod < 7000) { goal = tod >= 5500 + (id * 17L) % 600 ? lunch(n, lv, pd, home) : work(n, lv, pd, home); wander = true; }
            else if (tod < 10800) { goal = work(n, lv, pd, home); wander = true; }
            else if (tod < 13800) { goal = evening(n, lv, pd, home); wander = true; }
            else {
                boolean owl = id % 9 == 0;
                long leave = 13800 + (id * 53L) % 1500 + (owl ? 2200 : 0);
                if (tod < 23000 && tod >= leave) goal = home;
                else if (tod >= 23000) goal = home;
                else { goal = evening(n, lv, pd, home); wander = true; }
            }
        }
        if (goal == null) return false;
        double d2 = n.distanceToSqr(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5);
        if (d2 > 5.0) {
            long key = goal.asLong();
            if (n.getNavigation().isDone() || pd.getLong("rt_goal") != key) {
                pd.putLong("rt_goal", key);
                n.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, speed);
                statWalkers++;
            }
        } else if (wander && n.getRandom().nextInt(3) == 0 && n.getNavigation().isDone()) {
            int r = 3;
            n.getNavigation().moveTo(goal.getX() + 0.5 + n.getRandom().nextInt(2 * r + 1) - r, goal.getY(), goal.getZ() + 0.5 + n.getRandom().nextInt(2 * r + 1) - r, 0.5);
        }
        return true;
    }

    // ------------------------------------------------------------------ places (cached per NPC per day in its persistent data)
    static List<BlockPos> posts(ServerLevel lv, TownNpc self, BlockPos around, String... groups) {
        List<BlockPos> out = new ArrayList<>();
        for (TownNpc o : lv.getEntitiesOfClass(TownNpc.class, new net.minecraft.world.phys.AABB(around).inflate(90, 40, 90))) {
            if (o == self) continue;
            String g = o.groupName();
            for (String want : groups) if (g.equals(want)) { out.add(o.homePos()); break; }
        }
        out.sort(Comparator.comparingLong(BlockPos::asLong));
        return out;
    }
    static BlockPos cached(CompoundTag pd, String key, long day) { return pd.getLong(key + "_d") == day + 1 && pd.contains(key) ? BlockPos.of(pd.getLong(key)) : null; }
    static void store(CompoundTag pd, String key, long day, BlockPos p) { pd.putLong(key, p.asLong()); pd.putLong(key + "_d", day + 1); }
    static BlockPos around(TownNpc n, BlockPos p, int r) {
        int h = Glow.hash(n.getId(), 1, 7);
        return p.offset((h % (2 * r + 1)) - r, 0, ((h >> 8) % (2 * r + 1)) - r);
    }

    static BlockPos work(TownNpc n, ServerLevel lv, CompoundTag pd, BlockPos home) {
        long day = net.indcomplex.core.Days.of(lv);
        BlockPos c = cached(pd, "rt_work", day);
        if (c != null) return c;
        BlockPos pick = null;
        List<BlockPos> shops = posts(lv, n, home, "shop");
        if (!shops.isEmpty() && n.getId() % 5 != 0) pick = shops.get(Math.floorMod(n.getId() * 31, shops.size())).offset(n.getId() % 3 - 1, 0, 2);
        else {
            BlockPos tc = Hooks.townCenter.get(lv);
            if (tc != null && tc.distSqr(new BlockPos(home.getX(), tc.getY(), home.getZ())) < 140 * 140) pick = around(n, new BlockPos(tc.getX(), home.getY(), tc.getZ()), 9);
        }
        if (pick == null) pick = home;
        store(pd, "rt_work", day, pick);
        return pick;
    }
    static BlockPos lunch(TownNpc n, ServerLevel lv, CompoundTag pd, BlockPos home) {
        long day = net.indcomplex.core.Days.of(lv);
        BlockPos c = cached(pd, "rt_lunch", day);
        if (c != null) return c;
        BlockPos pick = bar(lv, home);
        if (pick == null) { List<BlockPos> parks = posts(lv, n, home, "park"); if (!parks.isEmpty()) pick = parks.get(Math.floorMod(n.getId(), parks.size())); }
        if (pick == null) pick = work(n, lv, pd, home);
        else pick = around(n, pick, 3);
        store(pd, "rt_lunch", day, pick);
        return pick;
    }
    static BlockPos evening(TownNpc n, ServerLevel lv, CompoundTag pd, BlockPos home) {
        int k = n.getId() % 4;
        if (k >= 2) return home;
        if (k == 0) { BlockPos b = bar(lv, home); if (b != null) return around(n, b, 2); }
        return lunch(n, lv, pd, home);
    }
    static BlockPos bed(TownNpc n, ServerLevel lv, CompoundTag pd) {
        long day = net.indcomplex.core.Days.of(lv);
        BlockPos c = cached(pd, "rt_bed", day);
        if (c != null) return c;
        BlockPos best = n.homePos(); double bd = 1e18;
        for (TownNpc o : lv.getEntitiesOfClass(TownNpc.class, new net.minecraft.world.phys.AABB(n.homePos()).inflate(70, 30, 70))) {
            if (o == n || !o.groupName().isEmpty() || o.role().equals("bartender")) continue;
            double d = o.homePos().distSqr(n.homePos()); if (d < bd && d > 25) { bd = d; best = o.homePos(); }
        }
        store(pd, "rt_bed", day, best);
        return best;
    }
    static BlockPos bar(ServerLevel lv, BlockPos from) {
        BlockPos best = null; double bd = 1e18;
        for (long l : TownData.get(lv).bars) { BlockPos b = BlockPos.of(l); double d = b.distSqr(from); if (d < bd && d < 160 * 160) { bd = d; best = b; } }
        return best;
    }

    // ------------------------------------------------------------------ company staff (IndustrialNpc): called from their StayHome goal every few seconds
    /** @return true when the routine moves this NPC (the old stay-near-home wander is skipped). */
    public static boolean industrial(IndustrialNpc npc) {
        if (npc.isHired() || !(npc.level() instanceof ServerLevel lv)) return false;
        String role = npc.role();
        CompoundTag pd = npc.getPersistentData();
        long gt = lv.getGameTime(), tod = Hours.tod(lv);
        BlockPos home = npc.homePos();
        if (home == null) return false;
        // shift change at the whistle: walk out toward the gate and back
        if (pd.getLong("rt_shift") > gt && !role.equals("clerk") && !role.equals("guard") && !role.equals("salesperson")) {
            BlockPos g = BlockPos.of(pd.getLong("rt_gate"));
            if (npc.distanceToSqr(g.getX() + 0.5, g.getY(), g.getZ() + 0.5) > 4 && npc.getNavigation().isDone()) npc.getNavigation().moveTo(g.getX() + 0.5, g.getY(), g.getZ() + 0.5, 0.8);
            return true;
        }
        if (!(role.equals("clerk") || role.equals("salesperson"))) return false;
        boolean away = tod >= Hours.CLOSE_TICK + (npc.getId() * 29L) % 600 && tod < 23300;
        BlockPos goal = home;
        if (away) {
            long day = net.indcomplex.core.Days.of(lv);
            BlockPos c = cached(pd, "rt_bed", day);
            if (c == null) {
                BlockPos best = home; double bd = 1e18;
                for (TownNpc o : lv.getEntitiesOfClass(TownNpc.class, new net.minecraft.world.phys.AABB(home).inflate(90, 30, 90))) {
                    if (!o.groupName().isEmpty() || o.role().equals("bartender")) continue;
                    double d = o.homePos().distSqr(home); if (d < bd) { bd = d; best = o.homePos(); }
                }
                store(pd, "rt_bed", day, best); c = best;
            }
            goal = c;
        }
        if (npc.distanceToSqr(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5) > 9) {
            npc.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, 0.7);
            return true;
        }
        return away;      // sleeping: stay put
    }
}
