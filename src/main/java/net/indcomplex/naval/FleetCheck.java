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
import net.indcomplex.core.Checks;
import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

final class FleetCheck {
    private FleetCheck() {}
    private static final int W = 16, Z0 = -70, Z1 = 340, DEEP = 7;
    private static final UUID OWNER = UUID.nameUUIDFromBytes("fleet-check-owner".getBytes()), OTHER = UUID.nameUUIDFromBytes("fleet-check-other".getBytes());

    static void run(Checks.Report r) {
        ServerLevel lv = r.server.overworld();
        r.limit(6000);
        BlockPos s = lv.getSharedSpawnPos(), at = new BlockPos((s.getX() & ~15) + 1608, lv.getMaxBuildHeight() - 40, (s.getZ() & ~15) + 608);
        List<ChunkPos> area = new ArrayList<>();
        for (int x = (at.getX() - W) >> 4; x <= (at.getX() + W) >> 4; x++) for (int z = (at.getZ() + Z0) >> 4; z <= (at.getZ() + Z1) >> 4; z++) area.add(new ChunkPos(x, z));
        force(lv, area, true);
        r.after(80, () -> {
            UUID id = null;
            try { data(r); pool(lv, at, false); id = sail(r, lv, at); }
            catch (Throwable t) { net.indcomplex.IndComplex.LOG.error("fleet check", t); r.check("no error", false, t); }
            UUID ship = id;
            if (ship == null) { end(r, lv, at, area, null); return; }
            force(lv, area, false);
            r.after(300, () -> {
                r.check("unload: the ship is out of the game", lv.getEntity(ship) == null);
                r.check("unload: her place is still known", FleetData.get(r.server).ships.containsKey(ship));
                force(lv, area, true);
                r.after(100, () -> {
                    FleetShip w = lv.getEntity(ship) instanceof FleetShip x ? x : null;
                    r.check("load: back with owner, class, hull and open doors", w != null && OWNER.equals(w.owner()) && w.cls() == WarClass.FFG_W && Math.abs(w.health() - 500) < 0.1 && w.door(0) == 2 && w.lids() == 5, w);
                    r.check("load: at her water line", w != null && Math.abs(w.getY() - at.getY() - DEEP - 0.89 + w.draft()) < 0.3, w == null ? "gone" : w.getY() - at.getY());
                    end(r, lv, at, area, w);
                });
            });
        });
    }
    private static void end(Checks.Report r, ServerLevel lv, BlockPos at, List<ChunkPos> area, FleetShip w) {
        if (w != null) { UUID id = w.getUUID(); w.discard(); r.check("a ship that is gone leaves the list", !FleetData.get(r.server).ships.containsKey(id)); }
        lv.setBlock(at.offset(W, DEEP + 2, 0), Blocks.AIR.defaultBlockState(), 2 | 16);
        pool(lv, at, true);
        force(lv, area, false);
        r.done();
    }
    private static void force(ServerLevel lv, List<ChunkPos> area, boolean on) { for (ChunkPos c : area) lv.setChunkForced(c.x, c.z, on); }
    private static void pool(ServerLevel lv, BlockPos at, boolean away) {
        BlockState air = Blocks.AIR.defaultBlockState(), stone = Blocks.STONE.defaultBlockState(), water = Blocks.WATER.defaultBlockState();
        for (int pass = 0; pass < 2; pass++) for (int x = -W; x <= W; x++) for (int z = Z0; z <= Z1; z++) for (int y = 0; y <= DEEP + 1; y++) {
            boolean wall = y == 0 || Math.abs(x) == W || z == Z0 || z == Z1;
            if (wall != (away ? pass == 1 : pass == 0)) continue;
            lv.setBlock(at.offset(x, y, z), away ? air : wall ? y > DEEP ? air : stone : y > DEEP ? air : water, 2 | 16);
        }
    }

    /** The data files belong to the meshes that are shipped. */
    private static void data(Checks.Report r) throws Exception {
        for (FleetSale.Offer o : FleetSale.OFFERS) {
            FleetGeo g = o.cls().fleet;
            try (var in = FleetCheck.class.getResourceAsStream("/assets/indcomplex/mesh/" + g.mesh + ".icm")) {
                String h = in == null ? "none" : HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(in.readAllBytes())).substring(0, 12);
                r.check(o.name() + ": walk data made from this mesh (else run tools/mesh/navy_geo.py)", h.equals(g.hash), h + " / " + g.hash);
            }
            ShipGeo s = g.geo(0);
            r.check(o.name() + ": fits her hit boxes, boxes near a place are few", s.hits.size() <= 40 && s.near(s.solidsFor(0, 0, 0), 0).length < 700, s.hits.size() + " " + s.solids.size() + " " + s.near(s.solidsFor(0, 0, 0), 0).length);
            // every ladder ends on a deck, and somebody at its foot or top is not inside a wall
            int bad = 0;
            for (float[] l : s.ladders) {
                double[] foot = {l[0] + l[2] * (l[6] + 0.35), l[4] + 0.02, l[1] + l[3] * (l[6] + 0.35)}, top = {l[0] - l[2] * 0.6, l[5], l[1] - l[3] * 0.6};
                for (double[] p : new double[][]{foot, top}) {
                    double x = p[0], y = p[1], z = p[2];
                    boolean stand = DeckPhysics.resolve(s.near(s.solidsFor(0, 0, 0), z), p, 0.3, 1.8, y, 0);
                    if (!stand || Math.hypot(p[0] - x, p[2] - z) > 0.45 || Math.abs(p[1] - y) > 0.5) { bad++; net.indcomplex.IndComplex.LOG.info("fleet ladder {} {} -> {} {} {} stand {}", java.util.Arrays.toString(l), y, p[0] - x, p[1] - y, p[2] - z, stand); }
                }
            }
            r.check(o.name() + ": ladders lead from deck to deck", bad == 0, s.ladders.length + " ladders, bad ends " + bad);
            double[] e = {g.exit[0], g.exit[1], g.exit[2]};
            r.check(o.name() + ": place to step out is a clear deck", DeckPhysics.resolve(s.near(s.solidsFor(0, 0, 0), e[2]), e, 0.3, 1.8, e[1], -0.1) && Math.abs(e[1] - g.exit[1]) < 0.2, e[1]);
        }
    }

    private static ServerPlayer player(ServerLevel lv, UUID id, String name, BlockPos p) {
        GameProfile who = new GameProfile(id, name);
        ServerPlayer s = new ServerPlayer(lv.getServer(), lv, who, net.minecraft.server.level.ClientInformation.createDefault());
        s.connection = FakePlayerFactory.get(lv, who).connection;
        s.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
        return s;
    }
    private static void run(FleetShip s, int n, float fwd, float steer, net.minecraft.world.entity.Entity... with) {
        s.aiFwd = fwd; s.aiSteer = steer;
        for (int i = 0; i < n; i++) { s.tick(); for (var e : with) e.tick(); }
        s.aiFwd = s.aiSteer = 0;
    }

    private static UUID sail(Checks.Report r, ServerLevel lv, BlockPos at) {
        BlockPos desk = at.offset(W, DEEP + 2, 0);
        FleetSale.Offer o = FleetSale.offer("ffg_w"), big = FleetSale.offer("ddg_w");
        ServerPlayer p = player(lv, OWNER, "FleetCheckA", desk.above()), q = player(lv, OTHER, "FleetCheckB", desk.above());
        int before = FleetData.get(r.server).ships.size();
        // ---- refusals
        r.check("refused: no harbor master there", FleetSale.buy(p, desk, o).contains("harbor master"), FleetSale.buy(p, desk, o));
        lv.setBlock(desk, Naval.HARBOR_MASTER.get().defaultBlockState(), 2 | 16);
        long have = Hooks.balance.balance(p);
        if (have < o.price()) { String m = FleetSale.buy(p, desk, o); r.check("refused: not enough money, says how much", m.equals("You need " + FreightJobs.money(o.price() - have) + " more (your own money)."), m); }
        FleetSale.Spot dry = FleetSale.spot(lv, at.offset(0, -200, 1000), o.cls());
        r.check("refused: no deep water", dry.why().startsWith("No room"), dry.why());
        // ---- buy
        Hooks.deposit.deposit(p, o.price() + big.price() + 5 - have, "fleet check");
        r.check("nothing was paid or built by the refusals", Hooks.balance.balance(p) == o.price() + big.price() + 5 && FleetData.get(r.server).ships.size() == before, Hooks.balance.balance(p));
        String m = FleetSale.buy(p, desk, o);
        List<FleetShip> l = lv.getEntitiesOfClass(FleetShip.class, new net.minecraft.world.phys.AABB(at).inflate(400));
        r.check("bought: one frigate, price paid once", m.isEmpty() && l.size() == 1 && Hooks.balance.balance(p) == big.price() + 5, m + " " + l.size() + " " + Hooks.balance.balance(p));
        if (l.isEmpty()) return null;
        FleetShip s = l.get(0);
        m = FleetSale.buy(p, desk, big);
        List<FleetShip> two = lv.getEntitiesOfClass(FleetShip.class, new net.minecraft.world.phys.AABB(at).inflate(400), x -> x != s);
        FleetShip d = two.isEmpty() ? null : two.get(0);
        r.check("bought: the destroyer lies clear of the frigate", m.isEmpty() && d != null && Math.abs(d.getZ() - s.getZ()) > 108, m + (d == null ? "" : " " + (d.getZ() - s.getZ())));
        Hooks.deposit.deposit(p, -Hooks.balance.balance(p), "fleet check");
        r.check("owner, class, hull, no missiles", OWNER.equals(s.owner()) && s.cls() == WarClass.FFG_W && s.health() == s.cls().hp && s.missiles() == 0 && s.shouldBeSaved());
        // ---- strangers
        r.check("a stranger cannot take the wheel or be in her alone", !q.startRiding(s) && s.getPassengers().isEmpty());
        r.check("the owner can", p.startRiding(s) && s.ops.holder(ShipOps.HELM) == p);
        boolean second = q.startRiding(s);
        s.ops.warned.add(OWNER); int had = s.ops.mag[ShipOps.BOW];
        s.ops.op(p, new ShipOpsNet.Op(ShipOpsNet.OPEN, ShipOps.GUN, 0, 0, 0, 0, 0));
        for (int i = 0; i < 40 && s.ops.mag[ShipOps.BOW] == had; i++) { s.ops.op(p, new ShipOpsNet.Op(ShipOpsNet.AIM, 0, 0, 0, 0, s.getYRot() + 20, -4)); s.ops.op(p, new ShipOpsNet.Op(ShipOpsNet.FIRE, 0, 0, 0, 0, 0, 0)); s.tick(); }
        s.ops.op(p, new ShipOpsNet.Op(ShipOpsNet.FIRE, 0, 0, 0, 0, 0, 0));
        var shots = lv.getEntitiesOfClass(ShellProjectile.class, s.getBoundingBox().inflate(120));
        r.check("one person alone fires the bow gun, one shell each", second && s.ops.holder(ShipOps.GUN) == p && shots.size() == 1 && s.ops.mag[ShipOps.BOW] == had - 1, second + " " + shots.size() + " " + had + " " + s.ops.mag[ShipOps.BOW]);
        shots.forEach(net.minecraft.world.entity.Entity::discard);
        q.stopRiding(); q.getInventory().clearContent();
        r.check("and she stays when he leaves the game", !s.hasExactlyOnePlayerPassenger());
        p.stopRiding();
        r.check("he steps out onto a deck", DeckPhysics.inGravZone(s.geo(), arr(DeckPhysics.local(s, s.getDismountLocationForPassenger(p)))));
        // ---- 200 blocks with a sheep on the flight deck; the ships are put at the ends of the basin
        s.moveTo(at.getX() + 0.5, at.getY() + DEEP + 0.89 - s.draft(), at.getZ() + Z0 + 58, 0, 0);
        if (d != null) d.moveTo(at.getX() + 0.5, at.getY() + DEEP + 0.89 - d.draft(), at.getZ() + Z1 + 200, 0, 0);
        run(s, 1, 0, 0);
        var sheep = EntityType.SHEEP.create(lv);
        sheep.setNoAi(false); sheep.goalSelector.removeAllGoals(g -> true);
        Vec3 deck = DeckPhysics.world(s, 0, s.cls().deck + 0.3, -44);
        sheep.moveTo(deck.x, deck.y, deck.z); lv.addFreshEntity(sheep);
        double z = s.getZ(); int ticks = 0; double worst = 0;
        long t0 = System.nanoTime();
        s.aiFwd = 1;
        while (s.getZ() - z < 200 && ticks++ < 1500) { s.tick(); sheep.tick(); worst = Math.max(worst, off(s, sheep)); }
        double ms = (System.nanoTime() - t0) / 1e6 / Math.max(1, ticks);
        r.check("sails 200 blocks, the sheep stays where it stood", s.getZ() - z >= 200 && worst < 0.6, ticks + " ticks, " + (s.getZ() - z) + " blocks, sheep off by " + worst + ", speed " + s.getDeltaMovement().z);
        r.check("tick time of one sailing ship under 1.5 ms", ms < 1.5, ms + " ms");
        // ---- the wall at the end
        double v = 0, last = s.getDeltaMovement().z, jerk = 0;
        for (int i = 0; i < 900; i++) { s.aiFwd = 1; s.tick(); sheep.tick(); v = s.getDeltaMovement().z; jerk = Math.max(jerk, last - v); last = v; }
        double bow = s.getZ() + s.cls().len / 2 - at.getZ();
        r.check("slows down softly and stops before the wall", bow < Z1 + 0.1 && bow > Z1 - 8 && jerk < 0.03 && Math.abs(v) < 0.02, "bow " + bow + " of " + Z1 + ", hardest brake " + jerk + ", speed " + v);
        run(s, 300, -1, 0, sheep);
        r.check("backs away again", s.getZ() + s.cls().len / 2 - at.getZ() < bow - 8, s.getZ() + s.cls().len / 2 - at.getZ());
        run(s, 400, 0, 0, sheep);
        float yaw = s.getYRot();
        run(s, 300, 0, 1, sheep);
        r.check("the narrow basin stops her turning, the sheep is still aboard", Math.abs(s.getYRot() - yaw) < 12 && off(s, sheep) < 0.8, s.getYRot() - yaw + " " + off(s, sheep));
        sheep.discard();
        // ---- two ships
        if (d != null) {
            s.moveTo(at.getX() + 0.5, s.getY(), at.getZ() + Z0 + 58, 0, 0); s.setDeltaMovement(Vec3.ZERO);
            d.discard();
            d = (FleetShip) WarShip.forPlayer(lv, WarClass.DDG_W, OWNER, "");
            d.moveTo(at.getX() + 0.5, at.getY() + DEEP + 0.89 - d.draft(), at.getZ() + Z1 - 60, 0, 0); lv.addFreshEntity(d);
            run(d, 2, 0, 0);
            run(s, 1200, 1, 0);
            double gap = d.getZ() - d.cls().len / 2 - s.getZ() - s.cls().len / 2;
            r.check("stops at another ship", gap > -0.5 && gap < 10, gap + ", found " + lv.getEntitiesOfClass(ShipBase.class, d.getBoundingBox().inflate(5)).contains(d) + " " + d.position() + " " + s.position() + " " + d.isRemoved());
            FleetShip c = (FleetShip) WarShip.forPlayer(lv, WarClass.FFG_W, OWNER, "");
            c.moveTo(at.getX() + 0.5, s.getY(), s.getZ() - 112, 0, 0); lv.addFreshEntity(c);
            long t1 = System.nanoTime();
            for (int i = 0; i < 400; i++) for (FleetShip x : new FleetShip[]{s, c, d}) { x.aiFwd = i % 100 < 50 ? 0.4f : -0.4f; x.tick(); }
            double three = (System.nanoTime() - t1) / 1e6 / 400;
            r.check("tick time of three ships under 4 ms", three < 4, three + " ms");
            c.discard(); d.discard();
        }
        // ---- guns, doors, shells
        ShipGeo shut = s.geo();
        s.setDoor(1, 1);
        r.check("an open hangar door lets people through, a closed one does not", s.geo().solids.size() == shut.solids.size() - 1, s.geo().solids.size() + " / " + shut.solids.size());
        s.setDoor(1, 0); s.setDoor(0, 9); s.setLids(5);
        Vec3 bridge = DeckPhysics.world(s, 0, 14, 10), air = DeckPhysics.world(s, 0, 14, 40);
        r.check("shells hit the house, not the air over the bow", s.shellHit(bridge) && !s.shellHit(air));
        s.setHealth(500);
        CompoundTag t = s.saveWithoutId(new CompoundTag());
        r.check("saved: owner, doors, lids", t.hasUUID("Owner") && t.getInt("Doors") == 2 && t.getLong("Lids") == 5, t.getInt("Doors"));
        s.moveTo(at.getX() + 0.5, at.getY() + DEEP + 0.89 - s.draft(), at.getZ() + 60, 0, 0); s.setDeltaMovement(Vec3.ZERO); run(s, 5, 0, 0);
        FleetData.get(r.server).seen(s);
        return s.getUUID();
    }
    private static double[] arr(Vec3 v) { return new double[]{v.x, v.y, v.z}; }
    /** How far the sheep is from its place on the flight deck. */
    private static double off(FleetShip s, net.minecraft.world.entity.Entity e) { Vec3 l = DeckPhysics.local(s, e.position()); return Math.hypot(l.x, l.z + 44) + Math.max(0, Math.abs(l.y - s.cls().deck) - 0.3); }
}
