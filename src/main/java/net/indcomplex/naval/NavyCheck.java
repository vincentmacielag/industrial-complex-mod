/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import com.mojang.authlib.GameProfile;
import net.indcomplex.airdef.AirDefData;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Catalog;
import net.indcomplex.core.Companies;
import net.indcomplex.economy.JobGate;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

final class NavyCheck {
    private NavyCheck() {}
    private static final int W = 15, Z0 = -63, Z1 = 97, DEEP = 7, PIER = 75;

    static void run(Checks.Report r) {
        ServerLevel lv = r.server.overworld();
        BlockPos s = lv.getSharedSpawnPos(), at = new BlockPos((s.getX() & ~15) + 1208, lv.getMaxBuildHeight() - 50, (s.getZ() & ~15) + 608);
        List<ChunkPos> area = new ArrayList<>();
        for (int x = (at.getX() - W) >> 4; x <= (at.getX() + W) >> 4; x++) for (int z = (at.getZ() + Z0) >> 4; z <= (at.getZ() + Z1) >> 4; z++) area.add(new ChunkPos(x, z));
        force(lv, area, true);
        r.after(60, () -> {
            UUID ship = null;
            try {
                goods(r, lv);
                pool(lv, at, false);
                ship = new Test(r, lv, at).all();
            } catch (Throwable t) {
                net.indcomplex.IndComplex.LOG.error("navy check", t);
                r.check("no error", false, t);
            }
            UUID id = ship;
            if (id == null) { end(r, lv, at, area, null); return; }
            force(lv, area, false);
            r.after(300, () -> {
                r.check("unload: the place and the ship are out of the game", lv.getEntity(id) == null);
                force(lv, area, true);
                r.after(100, () -> {
                    WarShip w = lv.getEntity(id) instanceof WarShip x ? x : null;
                    r.check("load: she is back with owner, company, class, missiles and hull", w != null && Test.OWNER.equals(w.owner()) && w.company().equals("navycheck") && w.cls() == WarClass.DESTROYER
                            && w.missiles() == 3 && Math.abs(w.health() - 300) < 0.01, w == null ? "gone" : w.owner() + " " + w.company() + " " + w.missiles() + " " + w.health());
                    r.check("load: still solid, still a player's ship, still in the water", w != null && !w.noPhysics && w.playerShip() && w.tickCount > 5 && Math.abs(w.getY() - at.getY() - 3.4) < 1, w == null ? "" : w.getY() - at.getY());
                    end(r, lv, at, area, w);
                });
            });
        });
    }
    private static void end(Checks.Report r, ServerLevel lv, BlockPos at, List<ChunkPos> area, WarShip w) {
        if (w != null) w.discard();
        pool(lv, at, true);
        force(lv, area, false);
        r.done();
    }
    private static void force(ServerLevel lv, List<ChunkPos> area, boolean on) { for (ChunkPos c : area) lv.setChunkForced(c.x, c.z, on); }

    /** Stone basin, water 7 deep, a pier on posts across it. */
    private static void pool(ServerLevel lv, BlockPos at, boolean away) {
        BlockState air = Blocks.AIR.defaultBlockState(), stone = Blocks.STONE.defaultBlockState(), water = Blocks.WATER.defaultBlockState(), wood = Blocks.OAK_PLANKS.defaultBlockState();
        for (int pass = 0; pass < 2; pass++) for (int x = -W; x <= W; x++) for (int z = Z0; z <= Z1; z++) for (int y = 0; y <= DEEP + 1; y++) {
            boolean wall = y == 0 || Math.abs(x) == W || z == Z0 || z == Z1;
            if (wall != (away ? pass == 1 : pass == 0)) continue;   // the water never stands without its walls
            boolean pier = z >= PIER && z < PIER + 5 && (y == DEEP + 1 || z == PIER && x % 4 == 0);
            BlockState b = away ? air : wall ? y > DEEP ? air : stone : pier ? wood : y > DEEP ? air : water;
            lv.setBlock(at.offset(x, y, z), b, 2 | 16);
        }
    }

    private static void goods(Checks.Report r, ServerLevel lv) {
        String id = "indcomplex:cruise_missile";
        Job j = Jobs.get("cruise_missile");
        if (!r.check("cruise missile: made in the munitions cell", j != null && j.kind() == MachineType.Kind.MUNITIONS && j.inputs().size() == 5)) return;
        double parts = 0, top = 0;
        for (Job.Input i : j.inputs()) parts += Prices.base(Prices.idOf(i.ingredient().getItems()[0].getItem())) * (double) i.count();
        for (long d = 0; d < 60; d++) top = Math.max(top, Prices.topAny(id, d));
        r.check("cruise missile: list price 6500, above its parts", Prices.base(id) == 6500 && parts > 1000 && parts * 1.1 < 6500, Prices.base(id) + " / " + parts);
        r.check("cruise missile: nobody pays more than the parts cost", top < parts, top + " / " + parts);
        r.check("cruise missile: needs a good name, no shop sells it", JobGate.repFor("cruise_missile") > JobGate.repFor("anti_ship_missile") && Companies.ALL.keySet().stream().allMatch(c -> Catalog.markup(c, id, 5) == 0));
        r.check("hooks: empty ones answer", !NavyApi.strikeWhy(lv, null, "", 0, 0).isEmpty() && !NavyApi.strikeHit(lv, BlockPos.ZERO, null, ""));
    }

    private record Test(Checks.Report r, ServerLevel lv, BlockPos at, List<net.minecraft.world.entity.Entity> made) {
        static final UUID OWNER = UUID.nameUUIDFromBytes("navy-check-owner".getBytes()), OTHER = UUID.nameUUIDFromBytes("navy-check-other".getBytes());
        Test(Checks.Report r, ServerLevel lv, BlockPos at) { this(r, lv, at, new ArrayList<>()); }

        ServerPlayer player(UUID id, String name) {   // not a FakePlayer: those cannot ride
            GameProfile who = new GameProfile(id, name);
            ServerPlayer p = new ServerPlayer(r.server, lv, who, net.minecraft.server.level.ClientInformation.createDefault());
            p.connection = FakePlayerFactory.get(lv, who).connection;
            p.moveTo(at.getX(), at.getY() + 12, at.getZ());
            return p;
        }
        <T extends ShipBase> T put(T s, double z) {
            s.moveTo(at.getX() + 0.5, at.getY() + DEEP + 0.89 - s.draft(), at.getZ() + z, 0, 0);
            lv.addFreshEntity(s); made.add(s);
            return s;
        }
        double bow(WarShip s) { return s.getZ() + s.cls().len / 2 - at.getZ(); }
        void run(ShipBase s, int n, float fwd, float steer) { s.aiFwd = fwd; s.aiSteer = steer; for (int i = 0; i < n; i++) s.tick(); s.aiFwd = s.aiSteer = 0; }

        /** @return the ship that is left in the water for the unload test */
        UUID all() {
            WarShip keep = null;
            try {
                small();
                sink();
                keep = destroyer();
            } finally { for (var e : made) if (e != keep) e.discard(); }
            return keep == null ? null : keep.getUUID();
        }

        WarShip destroyer() {
            WarShip s = put(WarShip.forPlayer(lv, WarClass.DESTROYER, OWNER, "navycheck"), 0), nation = Naval.WARSHIP.get().create(lv);
            nation.init(WarClass.DESTROYER, "chk_navy");
            r.check("owned: a player's ship, solid, saved, cells empty", s.playerShip() && s.bigOwned() && !s.noPhysics && s.shouldBeSaved() && s.missiles() == 0 && s.faction().equals("player"));
            r.check("nation ship: as before, not saved, no owner, full launchers", !nation.playerShip() && nation.noPhysics && !nation.shouldBeSaved() && nation.missiles() == 6 && nation.maxSeats() == 0);
            CompoundTag t = nation.saveWithoutId(new CompoundTag());
            WarShip n2 = Naval.WARSHIP.get().create(lv); n2.load(t); n2.tick();
            r.check("nation ship: a leftover from a save is still thrown away", !t.contains("Owner") && n2.isRemoved());

            double z = s.getZ(); float yaw = s.getYRot();
            for (int i = 0; i < 200; i++) s.tick();
            r.check("alone: she does not sail, turn or aim by herself", Math.abs(s.getZ() - z) < 0.01 && s.getYRot() == yaw && !s.engaged() && s.aiFwd == 0, s.getZ() - z);
            r.check("alone: floats free, nothing touched", s.aground(s.getX(), s.getZ(), 0) == 0 && Math.abs(s.getY() - at.getY() - 3.4) < 0.3, s.getY() - at.getY());

            run(s, 500, 1, 0);
            r.check("pier: the bow stops at it", bow(s) > PIER - 1.5 && bow(s) <= PIER + 0.01, bow(s));
            r.check("pier: nothing of her is inside it", s.aground(s.getX(), s.getZ(), s.getYRot()) == 0);
            run(s, 300, -1, 0);
            double back = bow(s);
            r.check("pier: she can back away", back < PIER - 5, back);
            run(s, 400, 0.3f, 1);
            r.check("walls: she turns until the hull would touch, not further", Math.abs(s.getYRot()) > 0.4 && Math.abs(s.getYRot()) < 30 && s.aground(s.getX(), s.getZ(), s.getYRot()) == 0, s.getYRot());
            s.moveTo(at.getX() + 0.5, s.getY(), at.getZ() + 5, 0, 0); s.setDeltaMovement(Vec3.ZERO);

            double from = s.getZ();
            run(s, 100, 1, 0);
            double clear = s.getZ() - from;
            s.moveTo(at.getX() + 0.5, s.getY(), from, 0, 0); s.setDeltaMovement(Vec3.ZERO);
            var pig = net.minecraft.world.entity.EntityType.PIG.create(lv);   // stands on the open deck just ahead of the pivot
            pig.setNoAi(true); pig.setPos(s.getX(), s.getY() + s.cls().deck, s.getZ() + 2.2);
            lv.addFreshEntity(pig); made.add(pig);
            boolean inWay = pig.getBoundingBox().intersects(s.getBoundingBox().expandTowards(0, 0, 1));
            for (int i = 0; i < 100; i++) { pig.setPos(s.getX(), s.getY() + s.cls().deck, s.getZ() + 2.2); run(s, 1, 1, 0); }
            r.check("deck: somebody standing in the middle of it does not stop her", inWay && clear > 3 && Math.abs(s.getZ() - from - clear) < 0.05, inWay + " " + clear + " / " + (s.getZ() - from));
            pig.discard();
            s.moveTo(at.getX() + 0.5, s.getY(), from, 0, 0); s.setDeltaMovement(Vec3.ZERO);

            crew(s);
            s.setMissiles(3); s.setHealth(300);
            return s;
        }

        void crew(WarShip s) {
            ServerPlayer a = player(OWNER, "navyowner"), b = player(OTHER, "navyother");
            var hand = InteractionHand.MAIN_HAND;
            s.interact(b, hand);
            r.check("stranger: cannot take the wheel", b.getVehicle() == null && !b.startRiding(s) && s.getPassengers().isEmpty());
            b.setItemInHand(hand, new ItemStack(Naval.ANTI_SHIP_MISSILE.get(), 2));
            s.interact(b, hand);
            r.check("stranger: cannot touch the missiles", s.missiles() == 0 && b.getMainHandItem().getCount() == 2 && !NavyRules.mayUse(s, b));
            a.setItemInHand(hand, new ItemStack(Naval.ANTI_SHIP_MISSILE.get(), 2));
            s.interact(a, hand);
            r.check("owner: loads one", s.missiles() == 1 && a.getMainHandItem().getCount() == 1, s.missiles());
            a.setItemInHand(hand, ItemStack.EMPTY); b.setItemInHand(hand, ItemStack.EMPTY);
            s.interact(a, hand);
            r.check("owner: takes the wheel", a.getVehicle() == s && s.getControllingPassenger() == a && ShipMissiles.operator(s, a));
            r.check("owner: the ship stays in the world when he leaves the game at the wheel", s.shouldBeSaved() && !s.hasExactlyOnePlayerPassenger());
            s.interact(b, hand);
            boolean along = b.getVehicle() == s;
            Vec3 d = s.getDismountLocationForPassenger(a).subtract(s.position());
            a.stopRiding(); s.tick();
            r.check("stranger: rides along with the owner, is put off when the wheel falls to him", along && b.getVehicle() == null);
            boolean free = d.y >= s.cls().deck;
            for (float[] q : ShipGeo.war(s.cls()).solids) if (d.x > q[0] && d.x < q[3] && d.z > q[2] && d.z < q[5] && d.y + 1.7 > q[1] && d.y < q[4]) free = false;
            r.check("leaving the wheel puts you on free deck", free, d);

            var lists = AirDefData.get(r.server).friends;
            String key = "p:" + OWNER;
            Set<UUID> had = lists.put(key, new LinkedHashSet<>(Set.of(OTHER)));
            try {
                r.check("friend: on the owner's friends list, both ways round, may use her", NavyRules.friend(r.server, OWNER, OTHER) && NavyRules.friend(r.server, OTHER, OWNER) && NavyRules.mayUse(s, b));
                r.check("friend: may not be attacked", NavyRules.fair(r.server, OTHER, OWNER).endsWith("is a friend."), NavyRules.fair(r.server, OTHER, OWNER));
            } finally { if (had == null) lists.remove(key); else lists.put(key, had); }
            r.check("no friend: offline players and yourself may not be attacked", !NavyRules.friend(r.server, OWNER, OTHER) && !NavyRules.fair(r.server, OTHER, OWNER).isEmpty() && !NavyRules.fair(r.server, OWNER, OWNER).isEmpty());
        }

        /** Boats from before, and how a small owned one behaves. */
        void small() {
            ServerPlayer b = player(OTHER, "navyother");
            WarShip old = put(Naval.GUNBOAT.get().create(lv), -30);
            CompoundTag t = old.saveWithoutId(new CompoundTag());
            WarShip two = Naval.GUNBOAT.get().create(lv); two.load(t);
            r.check("old gunboat: no owner, nothing new in the save, open to all", !t.contains("Owner") && !two.owned() && two.shouldBeSaved() && NavyRules.mayUse(old, b) && old.maxSeats() == 4);
            old.interact(b, InteractionHand.MAIN_HAND);
            r.check("old gunboat: anybody still takes the wheel, she goes with him when he leaves the game", b.getVehicle() == old && old.hasExactlyOnePlayerPassenger());
            b.stopRiding(); old.discard();
            CargoFreighter f = put(Naval.CARGO_FREIGHTER.get().create(lv), -20);
            f.setOwner(OWNER, "");
            CompoundTag c = f.saveWithoutId(new CompoundTag());
            CargoFreighter g = Naval.CARGO_FREIGHTER.get().create(lv); g.load(c);
            f.takeShellHit(32, "chk_navy", null);
            r.check("freighter: owner saved, a shell hurts her as before", OWNER.equals(g.owner()) && Math.abs(f.health() - (f.maxHealth() - 32)) < 0.01, f.health());
            f.discard();
            leaving(put(Naval.CARGO_FREIGHTER.get().create(lv), -20), "freighter");
            leaving(put(Naval.GUNBOAT.get().create(lv), -20), "gunboat");
            leaving(put(Naval.PATROL_BOAT.get().create(lv), -20), "patrol boat");
        }

        void leaving(ShipBase s, String what) {
            s.setOwner(OWNER, "");
            ServerPlayer a = player(OWNER, "navyowner"), b = player(OTHER, "navyother");
            boolean own = a.startRiding(s) && s.hasExactlyOnePlayerPassenger() && b.startRiding(s);
            a.stopRiding();
            r.check(what + ": goes with her owner, stays when somebody else leaves the game at the wheel", own && s.getFirstPassenger() == b && !s.hasExactlyOnePlayerPassenger() && s.shouldBeSaved());
            b.stopRiding(); s.discard();
        }

        void sink() {
            WarShip s = put(WarShip.forPlayer(lv, WarClass.FRIGATE, OWNER, ""), 0);
            int[] n = {0};
            NavyApi.Rooms was = NavyApi.rooms;
            NavyApi.rooms = new NavyApi.Rooms() { @Override public void onSink(WarShip w) { n[0]++; } };
            try { s.takeShellHit(100, "chk_navy", null); float hp = s.health(); s.takeShellHit(9999, "chk_navy", null); s.takeShellHit(9999, "chk_navy", null);
                r.check("sinking: hull goes down by the hit, then she sinks, told once", Math.abs(hp - (s.maxHealth() - 100)) < 0.01 && s.sinking() && n[0] == 1, hp + " " + n[0]);
            } finally { NavyApi.rooms = was; }
            s.discard();
        }
    }
}
