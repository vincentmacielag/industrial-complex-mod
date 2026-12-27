/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.shipyard;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Checks;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.List;
import java.util.Map;

/** The shipyard points of /indc check ships: old hulls unchanged, old saves, new hulls, fit-outs. Changes nothing in the world. */
public final class ShipCheck {
    private ShipCheck() {}

    private static final String[][] OLD = {
        {"patrol_boat", "160:1760874559:150:{keel_section=2}|478:2696505327:600:{hull_module=6}|48:1624074651:300:{marine_engine=1, propeller_shaft=1, propeller=1}|294:4233328595:300:{superstructure_module=1}|530:1323489203:200:{outfitting_kit=1}|"},
        {"gunboat", "200:3553356664:200:{keel_section=2}|652:2361506788:900:{hull_module=8}|50:2910109404:450:{marine_engine=2, propeller_shaft=2, propeller=2}|481:1514275059:450:{superstructure_module=1, rifle_barrel=2}|708:1833292402:300:{outfitting_kit=2}|"},
        {"cargo_freighter", "600:2348170323:400:{keel_section=4}|2376:2556912961:3000:{hull_module=20}|68:3819494810:900:{marine_engine=2, propeller_shaft=2, propeller=2}|2633:1059779209:1200:{superstructure_module=3}|2502:2363358725:700:{outfitting_kit=3}|"},
        {"corvette", "420:2983379844:600:{keel_section=6}|1530:3491988001:4500:{hull_module=30}|93:3377322318:1400:{marine_engine=3, propeller_shaft=3, propeller=3}|1426:2890737599:1800:{superstructure_module=4, rifle_barrel=4}|1638:2850173647:1100:{outfitting_kit=6}|"},
    };

    /** "blocks:crc" per stage of the first civil hulls (shape 0): projects started with them count into these lists */
    private static final String[][] FIRST_CIVIL = {
        {"harbor_tug", "164:735091174 540:1264074806 46:1138600370 502:1316031257 660:2015700533"},
        {"car_ferry", "378:1388017195 1412:3653075357 60:4122136605 3087:746707470 1510:1614728296"},
        {"supply_vessel", "432:1654637500 1624:432687373 93:3377322318 2383:2226116785 1726:3225193408"},
        {"coastal_tanker", "794:565229746 3194:428308011 78:4151527287 3239:2572432400 4823:474257775"},
    };

    private static String first(ShipTypes.Type t) {
        StringBuilder s = new StringBuilder();
        for (int st = 0; st < ShipTypes.STAGES; st++) {
            java.util.zip.CRC32 c = new java.util.zip.CRC32();
            for (int[] x : ShipModel.cells(t, st, 0)) c.update((x[0] + "," + x[1] + "," + x[2] + "," + x[3] + ";").getBytes());
            s.append(st == 0 ? "" : " ").append(ShipModel.total(t, st, 0)).append(':').append(c.getValue());
        }
        return s.toString();
    }

    /** every block of the finished ship is joined face to face to the hull */
    private static int loose(ShipTypes.Type t) {
        java.util.Set<BlockPos> all = new java.util.HashSet<>();
        for (int s = 0; s < ShipTypes.STAGES; s++) for (int[] c : ShipModel.cells(t, s)) all.add(new BlockPos(c[0], c[2], c[1]));
        java.util.ArrayDeque<BlockPos> todo = new java.util.ArrayDeque<>();
        BlockPos keel = new BlockPos(t.len() / 2, 0, 0);
        if (all.remove(keel)) todo.add(keel);
        while (!todo.isEmpty()) {
            BlockPos at = todo.poll();
            for (Direction dir : Direction.values()) { BlockPos n = at.relative(dir); if (all.remove(n)) todo.add(n); }
        }
        return all.size();
    }

    /** Builds the ship on a slip of its own, launches and clears it, then puts the ground back. Test worlds only. */
    private static void slip(Checks.Report r, ShipTypes.Type t, int shape) {
        var lv = r.server.overworld();
        String name = t.id() + " shape " + shape;
        var spawn = lv.getSharedSpawnPos();
        DockDef d = new DockDef("check_slip", "check", "check", "Check slip", "large", spawn.getX(), spawn.getZ(), Direction.EAST, false, 0);
        int floorY = ChunkGate.sea(lv) + 2 - DockDef.DEPTH;
        java.util.Map<BlockPos, BlockState> before = new java.util.LinkedHashMap<>();
        for (int s = 0; s < ShipTypes.STAGES; s++) for (int[] c : ShipModel.cells(t, s, shape)) {
            BlockPos p = DockOps.cellPos(d, t, floorY, c);
            if (lv.isOutsideBuildHeight(p)) { net.indcomplex.IndComplex.LOG.info("CHECK ships info: slip test not run in this world (below the build height)"); return; }
            lv.getChunk(p.getX() >> 4, p.getZ() >> 4);
            before.putIfAbsent(p, lv.getBlockState(p));
            if (lv.getBlockEntity(p) != null) return;
        }
        DockData.State st = new DockData.State();
        st.ship = t.id(); st.shape = shape; st.owner = java.util.UUID.randomUUID().toString();
        DockData data = new DockData();
        for (int i = 0; i < 2000 && st.stage < ShipTypes.STAGES; i++) {
            var stg = t.stages().get(st.stage);
            st.delivered.putAll(stg.need()); st.work = stg.work();
            DockOps.progress(lv, d, data, st);
        }
        int missing = 0;
        for (int s = 0; s < ShipTypes.STAGES; s++) for (int[] c : ShipModel.cells(t, s, shape)) if (lv.getBlockState(DockOps.cellPos(d, t, floorY, c)).isAir()) missing++;
        String launched = DockOps.launch(lv, d, st, "sell");
        DockOps.clearShip(lv, d, st, false);
        int left = 0;
        for (BlockPos p : before.keySet()) if (!lv.getBlockState(p).isAir()) left++;
        before.forEach((p, b) -> lv.setBlock(p, b, DockOps.F));
        r.check(name + ": builds, launches and clears", st.stage == ShipTypes.STAGES && launched == null && missing == 0 && left == 0,
                "stage " + st.stage + ", " + launched + ", missing " + missing + ", left " + left);
    }

    private static String print(ShipTypes.Type t) {
        StringBuilder s = new StringBuilder();
        for (int st = 0; st < ShipTypes.STAGES; st++) {
            java.util.zip.CRC32 c = new java.util.zip.CRC32();
            for (int[] x : ShipModel.cells(t, st)) c.update((x[0] + "," + x[1] + "," + x[2] + "," + x[3] + ";").getBytes());
            var sg = t.stages().get(st);
            s.append(ShipModel.total(t, st)).append(':').append(c.getValue()).append(':').append(sg.work()).append(':').append(sg.need().toString().replace("indcomplex:", "")).append('|');
        }
        return s.toString();
    }

    private static int count(ShipTypes.Type t, int shape) {
        int n = 0;
        for (int s = 0; s < ShipTypes.STAGES; s++) n += ShipModel.total(t, s, shape);
        return n;
    }

    public static void run(Checks.Report r) {
        // items and money first
        // a half-built freighter out of an old save (no fit-out list)
        var reg = r.server.registryAccess();
        CompoundTag old = new CompoundTag(); old.putString("id", "check_dock"); old.putString("ship", "cargo_freighter"); old.putInt("stage", 1); old.putDouble("work", 1234); old.putInt("placed", 900);
        CompoundTag dl = new CompoundTag(); dl.putInt(ShipTypes.HULL, 7); old.put("deliv", dl);
        ListTag l = new ListTag(); l.add(old); CompoundTag root = new CompoundTag(); root.put("docks", l);
        DockData d = DockData.load(root, reg);
        DockData.State st = d.st("check_dock");
        r.check("old save: stage, work, blocks and parts kept", st.stage == 1 && st.work == 1234 && st.placed == 900 && st.delivered.getOrDefault(ShipTypes.HULL, 0) == 7 && st.extras.isEmpty());
        st.extras.put(ShipTypes.BRIDGE, 1);
        DockData.State back = DockData.load(d.save(new CompoundTag(), reg), reg).st("check_dock");
        r.check("fit-out parts survive a save", back.extras.getOrDefault(ShipTypes.BRIDGE, 0) == 1 && back.stage == 1);

        // fitting and handing back, with a stand-in player
        var lv = r.server.overworld();
        FakePlayer p = FakePlayerFactory.getMinecraft(lv);
        p.getInventory().clearContent();
        DockData.State f = new DockData.State();
        f.ship = "patrol_boat"; f.stage = ShipTypes.STAGES;
        var bridge = ShipParts.item(ShipTypes.BRIDGE);
        p.getInventory().add(new ItemStack(bridge, 3));
        int first = DockOps.fit(lv, f, p, ShipTypes.BRIDGE), second = DockOps.fit(lv, f, p, ShipTypes.BRIDGE);
        r.check("fit-out takes only what the ship needs", first == 1 && second == 0 && DockOps.count(p, bridge) == 2, first + " " + second + " " + DockOps.count(p, bridge));
        long one = net.indcomplex.economy.Prices.base(ShipTypes.BRIDGE);
        r.check("fit-out bonus is four times the price", one > 0 && DockOps.bonus(f) == 4 * one, DockOps.bonus(f));
        DockOps.handBack(p, f);
        r.check("kept ship gives the fit-out parts back", f.extras.isEmpty() && DockOps.count(p, bridge) == 3, DockOps.count(p, bridge));
        p.getInventory().clearContent();
        f.stage = 2; p.getInventory().add(new ItemStack(bridge, 1));
        r.check("an unfinished ship takes no fit-outs", DockOps.fit(lv, f, p, ShipTypes.BRIDGE) == 0 && DockOps.count(p, bridge) == 1);
        p.getInventory().clearContent();
        // stage parts: what leaves the bag is what lands on the slip, and a second click takes nothing
        DockData.State g = new DockData.State();
        g.ship = "harbor_tug"; g.stage = 0;
        var keel = ShipParts.item(ShipTypes.KEEL);
        p.getInventory().add(new ItemStack(keel, 5));
        int took = DockOps.deliver(lv, null, g, p, ShipTypes.KEEL), again = DockOps.deliver(lv, null, g, p, ShipTypes.KEEL);
        r.check("stage parts are counted once", took == 2 && again == 0 && g.delivered.get(ShipTypes.KEEL) == 2 && DockOps.count(p, keel) == 3, took + " " + again + " " + DockOps.count(p, keel));
        DockOps.handBack(p, f);
        r.check("a second hand-back gives nothing", DockOps.count(p, bridge) == 0, DockOps.count(p, bridge));
        p.getInventory().clearContent();
        for (String[] o : OLD) {
            ShipTypes.Type t = ShipTypes.get(o[0]);
            String now = t == null ? "gone" : print(t);
            r.check("old hull unchanged: " + o[0], o[1].equals(now), now);
        }
        for (ShipTypes.Type t : ShipTypes.ALL.values()) {
            boolean items = true, kinds = true, inside = true, built = true;
            for (int s = 0; s < ShipTypes.STAGES; s++) {
                var need = t.stages().get(s).need();
                kinds &= need.size() <= ProjectMenu.SLOTS.length;
                for (String id : need.keySet()) items &= BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)) != Items.AIR;
                built &= ShipModel.total(t, s) > 0;
                for (int[] c : ShipModel.cells(t, s)) inside &= c[0] >= -1 && c[0] <= t.len() && Math.abs(c[1]) <= t.beam() / 2 + 2 && c[2] >= -1 && c[2] <= 30;
            }
            for (String id : ShipTypes.fitouts(t.id()).keySet()) items &= BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)) != Items.AIR;
            r.check("ship " + t.id() + ": every part exists", items);
            r.check("ship " + t.id() + ": parts fit the board", kinds && ShipTypes.fitouts(t.id()).size() <= ProjectMenu.FIT_SLOTS.length);
            r.check("ship " + t.id() + ": every stage places blocks inside its hull box", built && inside);
        }
        // the civil hulls: a project from before the new shape stays on the old blocks
        var oldTug = new CompoundTag(); oldTug.putString("id", "check_tug"); oldTug.putString("ship", "harbor_tug"); oldTug.putInt("stage", 1); oldTug.putInt("placed", 200);
        ListTag ol = new ListTag(); ol.add(oldTug); CompoundTag oroot = new CompoundTag(); oroot.put("docks", ol);
        DockData od = DockData.load(oroot, reg);
        r.check("a project without a shape number keeps the first hull", od.st("check_tug").shape == 0 && od.st("check_tug").placed == 200);
        od.st("check_tug").shape = ShipModel.SHAPE;
        r.check("the shape number survives a save", DockData.load(od.save(new CompoundTag(), reg), reg).st("check_tug").shape == ShipModel.SHAPE);
        for (String[] o : FIRST_CIVIL) {
            ShipTypes.Type t = ShipTypes.get(o[0]);
            r.check("first civil hull kept: " + o[0], o[1].equals(first(t)), first(t));
            int n = loose(t);
            r.check(o[0] + ": nothing floats", n == 0, n);
            if (!net.indcomplex.map.NationMap.mapMode) for (int shape = 0; shape <= ShipModel.SHAPE; shape++) slip(r, t, shape);
            net.indcomplex.IndComplex.LOG.info("CHECK ships info: {} blocks {} -> {}", o[0], count(t, 0), count(t, ShipModel.SHAPE));
        }
        r.check("all ships on the board", ShipTypes.ALL.size() - Warships.ALL.size() == ProjectMenu.SLOTS.length && Warships.ALL.size() <= ProjectMenu.WAR_SLOTS.length && ShipTypes.ALL.keySet().containsAll(Warships.ALL.keySet()), ShipTypes.ALL.size());

        for (ShipTypes.Type t : ShipTypes.ALL.values()) {
            DockData.State all = new DockData.State();
            ShipTypes.fitouts(t.id()).forEach(all.extras::put);
            if (!all.extras.isEmpty()) net.indcomplex.IndComplex.LOG.info("CHECK ships info: {} sells for {} plus fit-outs {}", t.id(), t.payout(), DockOps.bonus(all));
        }
    }
}
