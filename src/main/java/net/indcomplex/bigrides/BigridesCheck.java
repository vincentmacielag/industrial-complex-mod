/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.bigrides;

import net.indcomplex.core.Checks;
import net.indcomplex.economy.EconData;
import net.indcomplex.rail.Rail;
import net.indcomplex.rail.RailNet;
import net.indcomplex.rail.Track;
import net.indcomplex.rail.TrainEntity;
import net.indcomplex.rail.TrainManager;
import net.indcomplex.rail.TrainPose;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.List;

/** /indc check bigrides */
final class BigridesCheck {
    private BigridesCheck() {}

    static void run(Checks.Report r) throws Exception {
        ServerLevel lv = r.server.overworld();
        loco(r, lv);
        sea(r, lv);
        paintAndSurvey(r, lv);
        r.done();
    }

    private static void paintAndSurvey(Checks.Report r, ServerLevel lv) {
        ServerPlayer p = tester(lv);
        var named = LocoDrive.toItem(new LocoData.Owned(p.getUUID(), "x", 5, "Old Bess"));
        var back = LocoDrive.fromItem(named, p.getUUID(), "x");
        r.check("a locomotive keeps its paint and name off the line", back.paint() == 5 && back.title().equals("Old Bess"), back);
        var plain = LocoDrive.fromItem(new net.minecraft.world.item.ItemStack(Bigrides.LOCOMOTIVE.get()), p.getUUID(), "x");
        r.check("a new locomotive is unpainted and unnamed", plain.paint() == -1 && plain.title().isEmpty());

        var keep = p.getPersistentData().getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG);
        keep.remove("indcSurvey");
        // a station where the tester is, so no deep water is needed
        var t = new net.minecraft.nbt.CompoundTag();
        t.putInt("X", 0); t.putInt("Z", 0);
        keep.put("indcSurvey", t);
        p.getPersistentData().put(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG, keep);
        long had = net.indcomplex.economy.Bank.balance(p);
        r.check("no sample from the surface", Survey.sample(lv, p, 0.5, 0.5, 1).startsWith("Dive") && Survey.sample(lv, p, 60, 0, 8) == null);
        for (int i = 0; i < Survey.STATIONS * Survey.SAMPLE_TICKS && Survey.active(p); i++) Survey.sample(lv, p, p.getPersistentData()
                .getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG).getCompound("indcSurvey").getInt("X") + 0.5,
                p.getPersistentData().getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG).getCompound("indcSurvey").getInt("Z") + 0.5, 8);
        r.check("three samples are one payment", !Survey.active(p) && net.indcomplex.economy.Bank.balance(p) == had + Survey.PAY, net.indcomplex.economy.Bank.balance(p) - had);
        r.check("one paid survey a day", Survey.take(lv, p, 0, 0).contains("today") && !Survey.active(p));
    }

    static ServerPlayer tester(ServerLevel lv) {
        ServerPlayer p = FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(java.util.UUID.fromString("5b1d0000-0000-4000-8000-000000000036"), "indc_bigrides"));
        p.getInventory().clearContent();
        return p;
    }

    private static int count(ServerPlayer p, net.minecraft.world.item.Item it) { return p.getInventory().countItem(it); }

    /** wreck exclusion, salvage once only, and a real dive in a water tank */
    private static void sea(Checks.Report r, ServerLevel lv) {
        for (String id : List.of("salvage_submarine", "pressure_dome", "thruster_pod", "manipulator_arm", "life_support_pack"))
            r.check("sub " + id + " has a job and a price", net.indcomplex.machine.Jobs.get(id) != null
                    && net.indcomplex.economy.Prices.priced("indcomplex:" + id), net.indcomplex.economy.Prices.base(id.contains(":") ? id : "indcomplex:" + id));
        r.check("sea lanes are known", net.indcomplex.cargo.SeaLanes.distance(6721, 844) < 1, net.indcomplex.cargo.SeaLanes.distance(6721, 844));
        r.check("sea no wreck on a ship lane", Sea.blocked(lv, 6721, 844) != null, Sea.blocked(lv, 6721, 844));
        ServerPlayer p = tester(lv);
        WreckData d = WreckData.get(lv);
        List<WreckData.Spot> had = new java.util.ArrayList<>(d.spots);
        List<Long> cool = new java.util.ArrayList<>(d.cooling);
        d.spots.clear(); d.spots.add(new WreckData.Spot(-5, 0, 0, 10, 0));
        int n = Wrecks.salvage(lv, p, -5);
        r.check("sea a wreck gives 6 to 10 crates", n >= 6 && n <= 10 && count(p, BigridesSea.CRATE.get()) == n, n);
        r.check("sea the same wreck gives nothing twice", Wrecks.salvage(lv, p, -5) == 0 && count(p, BigridesSea.CRATE.get()) == n);
        d.spots.clear(); d.spots.addAll(had); d.cooling.clear(); d.cooling.addAll(cool); d.setDirty();
        p.getInventory().clearContent();

        net.minecraft.core.BlockPos o = new net.minecraft.core.BlockPos(p.getBlockX() + 40, 150, p.getBlockZ() + 40);
        lv.getChunk(o);
        // on a lived-in world: never write over a block somebody placed
        if (net.minecraft.core.BlockPos.betweenClosedStream(o.offset(-1, -1, -1), o.offset(9, 11, 9)).anyMatch(q -> !lv.getBlockState(q).isAir())) {
            r.check("sub tank test not run: something is built where the tank would go", true);
            return;
        }
        box(lv, o, true);
        SubEntity s = BigridesSea.SUB.get().create(lv);
        s.moveTo(o.getX() + 4.5, o.getY() + 8, o.getZ() + 4.5, 0, 0);
        r.check("sub floats in a tank", !Double.isNaN(s.surface()), s.surface());
        double start = s.getY();
        s.inFlags = net.indcomplex.vehicles.VehicleBase.IN_DOWN;
        for (int i = 0; i < 40; i++) s.physics();
        double low = s.getY();
        r.check("sub dives with F", low < start - 3, start - low);
        net.minecraft.world.phys.Vec3 up = s.getDismountLocationForPassenger(p);
        r.check("sub getting off under water puts you above it", lv.getFluidState(net.minecraft.core.BlockPos.containing(up)).isEmpty(), up.y);
        s.inFlags = net.indcomplex.vehicles.VehicleBase.IN_UP;
        for (int i = 0; i < 200; i++) s.physics();
        r.check("sub climbs with R and stops at the surface", s.getY() > low + 3 && s.getY() + 1.4 <= s.surface() + 0.15, s.getY() - s.surface());
        s.setFuel(0); s.inFlags = net.indcomplex.vehicles.VehicleBase.IN_DOWN;
        double y = s.getY(); for (int i = 0; i < 20; i++) s.physics();
        r.check("sub with a flat battery does not dive", s.getY() >= y - 0.01);
        ItemStack st = new ItemStack(BigridesSea.SUB_ITEM.get());
        s.setFuel(40); s.stampHealth(st, 50);
        p.setItemInHand(InteractionHand.MAIN_HAND, st);
        SubEntity s2 = BigridesSea.SUB.get().create(lv);
        s2.onPlaced(p);
        r.check("sub keeps its charge in the item", Math.abs(s2.fuel() - 40) < 0.1, s2.fuel());
        p.getInventory().clearContent();
        box(lv, o, false);
    }

    /** a glass tank of water, 9 x 12 x 9 inside, or air again */
    private static void box(ServerLevel lv, net.minecraft.core.BlockPos o, boolean fill) {
        for (int x = -1; x <= 9; x++) for (int y = -1; y <= 11; y++) for (int z = -1; z <= 9; z++) {
            boolean wall = x < 0 || x > 8 || z < 0 || z > 8 || y < 0;
            var st = !fill ? net.minecraft.world.level.block.Blocks.AIR : wall ? net.minecraft.world.level.block.Blocks.GLASS
                    : y <= 11 ? net.minecraft.world.level.block.Blocks.WATER : net.minecraft.world.level.block.Blocks.AIR;
            lv.setBlock(o.offset(x, y, z), st.defaultBlockState(), 2);
        }
    }

    /** one whole driven leg on a made-up 550 m line, then the item back */
    private static void loco(Checks.Report r, ServerLevel lv) {
        for (String id : List.of("locomotive", "rail_bogie", "traction_motor", "prime_mover", "loco_cab"))
            r.check("loco " + id + " has a job and a price", net.indcomplex.machine.Jobs.get(id) != null
                    && net.indcomplex.economy.Prices.priced("indcomplex:" + id), net.indcomplex.economy.Prices.base("indcomplex:" + id));
        ServerPlayer p = tester(lv);
        RailNet n = new RailNet();
        RailNet.Line line = new RailNet.Line();
        RailNet.Station a = new RailNet.Station(), b = new RailNet.Station();
        line.id = 900001; a.id = 900001; b.id = 900002; a.line = b.line = line.id; a.s = 100; b.s = 650; a.built = b.built = true;
        line.stA = a.id; line.stB = b.id; line.built = true;
        line.track = Track.fromPolyline(List.of(new double[]{p.getX(), p.getZ()}, new double[]{p.getX() + 800, p.getZ()}), 100);
        n.lines.put(line.id, line); n.stations.put(a.id, a); n.stations.put(b.id, b);
        RailNet.TrainRec t = new RailNet.TrainRec();
        t.id = 900001; t.line = line.id; t.cars = TrainManager.CONSIST.clone(); t.sc = a.s; t.state = RailNet.DWELL; t.timer = 1e7;
        TrainEntity e = Rail.TRAIN.get().create(lv);
        e.getEntityData().set(TrainEntity.TRAIN, t.id);
        e.getEntityData().set(TrainEntity.LINE, line.id);
        LocoData d = LocoData.get(lv);
        d.remove(line.id);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Bigrides.LOCOMOTIVE.get()));
        LocoDrive.interact(e, t, "LOCO", p, InteractionHand.MAIN_HAND);
        r.check("loco goes onto the line and leaves the hand", d.owner(line.id) != null && count(p, Bigrides.LOCOMOTIVE.get()) == 0);
        r.check("loco coach is left alone", LocoDrive.interact(e, t, "COACH", p, InteractionHand.MAIN_HAND) == null);
        LocoDrive.seatForCheck(t, p, 0);
        r.check("loco due departure waits for the throttle", !LocoDrive.letGo(t, 1) && LocoDrive.letGo(t, 1 + LocoDrive.WAIT));
        long before = EconData.get(r.server).balance(p.getUUID());
        t.timer = 0;                                   // leave now
        TrainManager.checkSim(lv, n, line, t, 2);
        r.check("loco departs", t.state == RailNet.RUN);
        p.zza = 0;
        double top = 0;
        long gt = 3;
        for (; gt < 200; gt++) { TrainManager.checkSim(lv, n, line, t, gt); top = Math.max(top, t.v); }
        r.check("loco with the throttle shut does not move", top < 0.01, top);
        for (; gt < 8000 && t.state == RailNet.RUN; gt++) {
            p.zza = gt < 300 ? 1 : 0;                  // open up to notch 5 and hold
            TrainManager.checkSim(lv, n, line, t, gt);
            top = Math.max(top, t.v);
            p.zza = 0;
        }
        r.check("loco arrives at the far station", t.state == RailNet.DWELL && Math.abs(t.sc - b.s) < 1, t.sc);
        r.check("loco reaches speed under the driver", top > 10, top);
        long paid = EconData.get(r.server).balance(p.getUUID()) - before;
        r.check("loco run paid once, $150 or $200", paid == LocoDrive.lastPay && (paid == 150 || paid == 200), paid);
        if (paid > 0) EconData.get(r.server).add(p.getUUID(), -paid, "self check", net.indcomplex.economy.Bank.day(r.server));
        p.stopRiding();
        t.v = 0;
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        p.setShiftKeyDown(true);
        LocoDrive.interact(e, t, "LOCO", p, InteractionHand.MAIN_HAND);
        p.setShiftKeyDown(false);
        r.check("loco comes back as exactly one item", d.owner(line.id) == null && count(p, Bigrides.LOCOMOTIVE.get()) == 1);
        p.getInventory().clearContent();
        LocoDrive.forget();
    }
}
