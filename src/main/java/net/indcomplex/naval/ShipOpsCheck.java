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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class ShipOpsCheck {
    private ShipOpsCheck() {}
    private static final int W = 34, Z0 = -80, Z1 = 330, DEEP = 7;
    private static final UUID A = UUID.nameUUIDFromBytes("stations-a".getBytes()), B = UUID.nameUUIDFromBytes("stations-b".getBytes());

    static void run(Checks.Report r) {
        ServerLevel lv = r.server.overworld();
        r.limit(6000);
        BlockPos s = lv.getSharedSpawnPos(), at = new BlockPos((s.getX() & ~15) + 2608, lv.getMaxBuildHeight() - 40, (s.getZ() & ~15) + 608);
        List<ChunkPos> area = new ArrayList<>();
        for (int x = (at.getX() - W - 20) >> 4; x <= (at.getX() + W + 20) >> 4; x++) for (int z = (at.getZ() + Z0 - 20) >> 4; z <= (at.getZ() + Z1 + 20) >> 4; z++) area.add(new ChunkPos(x, z));
        for (ChunkPos c : area) lv.setChunkForced(c.x, c.z, true);
        r.after(120, () -> {
            FleetShip f = null;
            try { pool(lv, at, false); f = first(r, lv, at); }
            catch (Throwable t) { net.indcomplex.IndComplex.LOG.error("stations check", t); r.check("no error", false, t); }
            if (f == null) { end(r, lv, at, area); return; }
            FleetShip ship = f;
            // ---- live: a missile and a drone against automatic air defence
            ship.ops.supply(); ship.ops.mode(ShipOps.AUTO);
            int c0 = ship.ops.mag[ShipOps.CELLS] + ship.ops.mag[ShipOps.LAUNCHER];
            Vec3 from = ship.position().add(-20, 30, 190);
            for (int i = 0; i < 3; i++) ShipMissiles.fire(lv, from.add(i * 6, 0, 0), ship.position().subtract(from).normalize(), ShipOps.RAIDER, null, null, ship);
            TargetDrone d = Naval.TARGET_DRONE.get().create(lv); d.at(ship); d.moveTo(ship.getX() + 10, ship.getY() + 45, ship.getZ() + 120); lv.addFreshEntity(d);
            float hull = ship.health();
            r.after(400, () -> {
                int left = lv.getEntitiesOfClass(ShipMissileEntity.class, ship.getBoundingBox().inflate(300)).size();
                r.check("automatic: the drone and most of three missiles are shot down", d.isRemoved() && left == 0 && ship.health() > hull - 230, "drone gone " + d.isRemoved() + ", missiles left " + left + ", hull " + ship.health() + " of " + hull);
                r.check("automatic: it used her missiles", ship.ops.mag[ShipOps.CELLS] + ship.ops.mag[ShipOps.LAUNCHER] < c0, c0 + " -> " + (ship.ops.mag[ShipOps.CELLS] + ship.ops.mag[ShipOps.LAUNCHER]));
                // ---- off: a drone flies on
                ship.ops.mode(ShipOps.OFF);
                TargetDrone o = Naval.TARGET_DRONE.get().create(lv); o.at(ship); o.moveTo(ship.getX(), ship.getY() + 45, ship.getZ() + 100); lv.addFreshEntity(o);
                WarShip raider = NavalWar.spawn(lv, at.getX() + 0.5, at.getY() + DEEP + 0.9, at.getZ() + 205.5, ShipOps.TARGET, WarClass.CORVETTE, 90);
                int shells = ship.ops.mag[ShipOps.BOW];
                r.after(20, () -> {
                    ServerPlayer p = player(lv, A, "StationsA", at.above(12)); p.startRiding(ship);
                    ship.ops.scan();
                    ShipOps.Contact c = raider == null ? null : ship.ops.seen.get(raider.getId());
                    r.check("radar: the target ship is hostile, with distance", c != null && c.side == ShipOps.HOSTILE && c.kind == ShipOps.SEA && c.dist > 100, c == null ? "none" : c.name + " " + c.dist);
                    if (c == null) { r.after(1, () -> end(r, lv, at, area)); return; }
                    ship.ops.target = c.id;
                    r.check("weapons: RAM launcher refuses a ship, with the reason", ship.ops.why(ShipOps.LAUNCHER, c).startsWith("Only at aircraft"), ship.ops.why(ShipOps.LAUNCHER, c));
                    r.check("no shot before the warning was read", ship.ops.engage(p, ShipOps.ASM, false).contains("warning"));
                    ship.ops.warned.add(A);
                    int m0 = ship.missiles(); float h0 = raider.health();
                    String e = ship.ops.engage(p, ShipOps.ASM, false);
                    r.check("engage: one anti-ship missile leaves", e.equals("Missile away.") && ship.missiles() == m0 - 1, e);
                    e = ship.ops.engage(p, ShipOps.BOW, false);
                    r.check("engage: the gunners open fire for the player who pressed Engage", e.startsWith("The gunners") && A.equals(ship.ops.salvoBy), e + " " + ship.ops.salvoBy);
                    r.after(300, () -> {
                        r.check("the target is hit by shells and missile", raider.isRemoved() || raider.sinking() || raider.health() < h0 - 40, raider.health() + " of " + h0);
                        r.check("shells were used", ship.ops.mag[ShipOps.BOW] < shells, shells + " -> " + ship.ops.mag[ShipOps.BOW]);
                        r.check("off: the drone is left alone", !o.isRemoved());
                        o.discard(); raider.discard();
                        // ---- by hand
                        ship.ops.op(p, op(ShipOpsNet.OPEN, ShipOps.GUN, 0, 0, 0));
                        r.check("he leaves the wheel for the gun", ship.ops.holder(ShipOps.GUN) == p && ship.ops.holder(ShipOps.HELM) == null);
                        int s1 = ship.ops.mag[ShipOps.BOW]; int[] n = {0};
                        hand(r, ship, p, n, () -> {
                            r.check("by hand: the gun fires where he looks", ship.ops.mag[ShipOps.BOW] < s1, s1 - ship.ops.mag[ShipOps.BOW] + " shells");
                            p.stopRiding();
                            // ---- save and load
                            CompoundTag t = new CompoundTag(); ship.ops.way.add(new int[]{5, 6}); ship.ops.fire = 2; ship.saveWithoutId(t);
                            FleetShip k = Naval.FLEET_SHIP.get().create(lv); k.load(t);
                            r.check("saved: crew, rounds, course points, fire, warning", k.ops.crew == ((1 << ShipOps.ROLE.length) - 1) && k.ops.mag[ShipOps.BOW] == ship.ops.mag[ShipOps.BOW] && k.ops.way.size() == ship.ops.way.size() && k.ops.fire == 2 && k.ops.warned.contains(A));
                            // ---- patrol pay
                            ship.ops.way.clear(); ship.ops.fire = 0; p.startRiding(ship);
                            WarShip x = NavalWar.spawn(lv, at.getX() + 0.5, at.getY() + DEEP + 0.9, at.getZ() + 205.5, ShipOps.RAIDER, WarClass.PATROL, 90);
                            long b0 = Hooks.balance.balance(p); int cr = ship.ops.crew;
                            if (x != null) { ship.ops.prey = x.getUUID(); ship.ops.preyFor = B; ship.ops.preyPay = ShipOps.PAY[0]; ship.ops.preyUntil = ship.tickCount + 9000; x.takeShellHit(9999, "player", B); }
                            r.after(30, () -> {
                                r.check("raider: hunts nobody but her job ship", x != null && !NavalWar.hostileTo(p, ShipOps.RAIDER, lv.getGameTime()) && !x.hunted(ship) && hunts(x, ship));
                                r.check("patrol: pay for a player who is away is kept for him", x != null && ship.ops.prey == null && ship.ops.owed.getOrDefault(B, 0L) == ShipOps.PAY[0] && Hooks.balance.balance(p) == b0, ship.ops.owed + " " + ship.ops.note);
                                r.check("crew stays", ship.ops.crew == cr);
                                if (x != null) x.discard();
                                deckGuns(r, lv, at, area, ship, p);
                            });
                        });
                    });
                });
            });
        });
    }
    private static boolean hunts(WarShip x, FleetShip s) { x.hunts = s.getUUID(); return x.hunted(s); }
    private static void deckGuns(Checks.Report r, ServerLevel lv, BlockPos at, List<ChunkPos> area, FleetShip s, ServerPlayer p) {
        s.ops.mode(ShipOps.OFF); s.ops.mag[ShipOps.CLOSE] = s.ops.max(ShipOps.CLOSE); s.ops.owed.clear();
        WarShip x = NavalWar.spawn(lv, at.getX() + 0.5, at.getY() + DEEP + 0.9, at.getZ() + 62.5, ShipOps.RAIDER, WarClass.PATROL, 90);
        if (x == null) { r.check("deck guns: a raider", false); end(r, lv, at, area); return; }
        x.setHealth(6); x.hunts = s.getUUID();
        s.ops.prey = x.getUUID(); s.ops.preyFor = A; s.ops.preyPay = 8000; s.ops.preyUntil = s.tickCount + 9000; s.ops.scan(); s.ops.target = x.getId();
        String e = s.ops.engage(p, ShipOps.CLOSE, false);
        r.after(110, () -> {
            r.check("deck guns alone: the raider sinks for the one who pressed Engage and is paid", A.equals(x.lastAttacker) && s.ops.prey == null && s.ops.owed.getOrDefault(A, 0L) == 8000L, e + " " + x.health() + " " + x.lastAttacker + " " + s.ops.owed + " " + s.ops.note);
            WarShip y = NavalWar.spawn(lv, at.getX() + 0.5, at.getY() + DEEP + 0.9, at.getZ() + 205.5, ShipOps.RAIDER, WarClass.PATROL, 90);
            if (y != null) y.hunts = s.getUUID();
            p.stopRiding(); s.discard(); x.discard();
            r.after(50, () -> { r.check("a raider leaves when her job ship is gone", y != null && y.isRemoved()); end(r, lv, at, area); });
        });
    }
    private static void tick(FleetShip s) { s.tickCount++; s.tick(); }
    private static void hand(Checks.Report r, FleetShip s, ServerPlayer p, int[] n, Runnable then) {
        s.ops.op(p, op(ShipOpsNet.AIM, 0, 0, s.getYRot() + 12, -1)); s.ops.op(p, op(ShipOpsNet.FIRE, 0, 0, 0, 0));
        if (n[0]++ > 40) then.run(); else r.after(2, () -> hand(r, s, p, n, then));
    }
    private static ShipOpsNet.Op op(int o, int a, double x, float yaw, float pitch) { return new ShipOpsNet.Op(o, a, 1, x, 0, yaw, pitch); }

    /** Everything that needs no waiting. */
    private static FleetShip first(Checks.Report r, ServerLevel lv, BlockPos at) {
        FleetShip s = FleetSale.deliver(lv, new FleetSale.Spot(at.getX() + 0.5, at.getY() + DEEP + 0.89, at.getZ() + 0.5, 0, ""), WarClass.FFG_W, A, "");
        ServerPlayer p = player(lv, A, "StationsA", at.above(12)), q = player(lv, B, "StationsB", at.above(12));
        long have = Hooks.balance.balance(p);
        // ---- desk on deck, seat, back to the deck
        float[] d = s.desk(0); Vec3 deck = DeckPhysics.world(s, d[0], d[1] + 0.02, d[2] + 1);
        p.moveTo(deck.x, deck.y, deck.z, s.getYRot() + 180, 30); p.setYHeadRot(p.getYRot());
        r.check("deck: looking at the helm desk is the helm", s.looksAt(p) == -10, s.looksAt(p));
        r.check("deck: a click sits him at the helm", s.ops.open(p, ShipOps.HELM) && p.getVehicle() == s && s.ops.holder(ShipOps.HELM) == p);
        r.check("a stranger cannot open the stations from outside", !s.ops.open(q, ShipOps.HELM));
        r.check("a guest who is no friend rides along without a station", q.startRiding(s) && s.ops.at.getOrDefault(B, 9) == -1);
        s.ops.op(p, op(ShipOpsNet.CLOSE, 0, 0, 0, 0)); s.ops.at.put(A, ShipOps.COMBAT); q.zza = 1; q.xxa = 1; float yaw0 = s.getYRot(); for (int i = 0; i < 30; i++) tick(s);
        r.check("a guest cannot steer while the wheel is free", s.ops.holder(ShipOps.HELM) == null && s.ops.order == 0 && s.getYRot() == yaw0, s.ops.order);
        q.zza = q.xxa = 0; p.zza = 1; tick(s); p.zza = 0;
        r.check("a steering key takes the free wheel", s.ops.holder(ShipOps.HELM) == p); s.ops.order = 0;
        s.ops.op(q, op(ShipOpsNet.ORDER, 3, 0, 0, 0));
        r.check("a guest who is no friend cannot give orders", s.ops.order == 0 && s.ops.note.isEmpty(), s.ops.note);
        s.ops.run(q, op(ShipOpsNet.ORDER, 3, 0, 0, 0));
        r.check("the second player cannot take the wheel", s.ops.order == 0 && s.ops.note.contains("has the wheel"), s.ops.note);
        q.stopRiding();
        s.ops.op(p, op(ShipOpsNet.OPEN, ShipOps.COMBAT, 0, 0, 0)); boolean away = s.ops.holder(ShipOps.HELM) == null; s.ops.op(p, op(ShipOpsNet.CLOSE, 0, 0, 0, 0));
        r.check("alone: closing the screen brings him back to the wheel", away && s.ops.holder(ShipOps.HELM) == p);
        s.ops.warned.add(A); s.ops.ask = new ShipOps.Contact(); boolean k1 = s.ops.missileKey(p); s.ops.ask = null;
        r.check("the key pressed twice does not fire a missile of our own", s.ops.defence == ShipOps.ASK && k1 && s.ops.missileKey(p)); s.ops.mode(ShipOps.ASK); s.ops.warned.remove(A);
        var mine = net.indcomplex.defense.Defense.MISSILE.get().create(lv); var his = net.indcomplex.defense.Defense.MISSILE.get().create(lv);
        mine.launch(s.position().add(0, 30, 60), s.position(), A); his.launch(s.position().add(0, 30, 60), s.position(), null);
        r.check("a tactical missile knows who fired it", A.equals(ShipOps.shotBy(mine)) && ShipOps.shotBy(his) == null && s.ops.side(mine) == ShipOps.FRIEND && s.ops.side(his) == ShipOps.NEUTRAL);
        // ---- shells and people
        ShellProjectile sh = Naval.SHELL.get().create(lv); sh.shooter = A; boolean own = sh.spared(lv, p), off = sh.spared(lv, q); sh.shooter = null;
        r.check("shells of a player spare whom he may not attack, shells of nations nobody", own && off && !sh.spared(lv, p));
        // ---- engine order and hand steering
        s.ops.op(p, op(ShipOpsNet.ORDER, 2, 0, 0, 0));
        double z = s.getZ(); for (int i = 0; i < 260; i++) tick(s);
        r.check("half ahead: she sails", s.getZ() - z > 10 && s.way() > 0.2, s.getZ() - z + " blocks, " + s.way());
        float y0 = s.getYRot(); for (int i = 0; i < 40; i++) { s.ops.op(p, op(ShipOpsNet.STEER, 0, 0, -1, 0)); tick(s); }
        r.check("turn right: heading goes up", s.getYRot() > y0 + 0.5, s.getYRot() - y0);
        s.ops.op(p, op(ShipOpsNet.ORDER, 0, 0, 0, 0)); for (int i = 0; i < 400; i++) tick(s);
        r.check("stop: she stops by herself", Math.abs(s.way()) < 0.03, s.way());
        // ---- course
        s.ops.op(p, op(ShipOpsNet.COURSE, 1, 0, 0, 0));
        r.check("no course without a captain", !s.ops.course && s.ops.note.contains("captain"), s.ops.note);
        long fee = s.ops.fee(ShipOps.CAPTAIN);
        Hooks.deposit.deposit(p, fee + 7 - have, "stations check");
        s.ops.op(p, op(ShipOpsNet.HIRE, ShipOps.CAPTAIN, fee - 1, 0, 0));
        boolean no = !s.ops.has(ShipOps.CAPTAIN);
        s.ops.op(p, op(ShipOpsNet.HIRE, ShipOps.CAPTAIN, fee, 0, 0)); s.ops.op(p, op(ShipOpsNet.HIRE, ShipOps.CAPTAIN, fee, 0, 0));
        r.check("captain hired once, paid once, not at another price", no && s.ops.has(ShipOps.CAPTAIN) && Hooks.balance.balance(p) == 7, Hooks.balance.balance(p));
        s.moveTo(at.getX() + 0.5, s.getY(), at.getZ() + 0.5, 0, 0);
        s.ops.way.clear(); s.ops.way.add(new int[]{at.getX() + 6, at.getZ() + 110}); s.ops.way.add(new int[]{at.getX() - 4, at.getZ() + 200});
        s.ops.op(p, op(ShipOpsNet.COURSE, 1, 0, 0, 0)); p.stopRiding();
        int n = 0; double cpu = System.nanoTime(); while (s.ops.course && n++ < 3000) tick(s); cpu = (System.nanoTime() - cpu) / 1e6 / Math.max(1, n);
        r.check("the captain sails both points alone and stops", !s.ops.course && s.ops.way.isEmpty() && s.getZ() > at.getZ() + 165, n + " ticks, z " + (s.getZ() - at.getZ()) + ", " + s.ops.note);
        r.check("tick time on course under 2.5 ms", cpu < 2.5, cpu + " ms");
        s.moveTo(at.getX() + 0.5, at.getY() + DEEP + 0.89 - WarClass.FFG_W.draft, at.getZ() + 0.5, 0, 0); s.setDeltaMovement(Vec3.ZERO);
        // ---- fire, repair, loading
        p.startRiding(s);
        s.ops.fire = 2; s.setHealth(300); s.ops.op(p, op(ShipOpsNet.PUTOUT, 0, 0, 0, 0)); s.ops.op(p, op(ShipOpsNet.PUTOUT, 0, 0, 0, 0));
        r.check("fire: one level by hand, then a pause", s.ops.fire == 1, s.ops.fire);
        s.ops.op(p, op(ShipOpsNet.REPAIR, 0, 1e9, 0, 0));
        r.check("repair needs a harbor", s.health() == 300 && s.ops.note.contains("harbor"), s.ops.note);
        s.ops.fire = 0; s.ops.crew |= 1 << ShipOps.ENGINEER; for (int i = 0; i < 100; i++) tick(s);
        r.check("the engineer repairs slowly", s.health() > 300 && s.health() < 340, s.health());
        s.ops.mag[ShipOps.BOW] = 238; p.getInventory().clearContent(); p.getInventory().add(new ItemStack(Naval.CANNON_SHELL.get(), 5));
        s.ops.op(p, op(ShipOpsNet.LOAD, ShipOps.BOW, 0, 0, 0));
        r.check("loading takes only what fits", s.ops.mag[ShipOps.BOW] == 240 && p.getInventory().countItem(Naval.CANNON_SHELL.get()) == 3, s.ops.mag[ShipOps.BOW]);
        long each = ShipOps.price(lv, ShipOps.ASM);
        s.ops.op(p, new ShipOpsNet.Op(ShipOpsNet.BUY, ShipOps.ASM, 1, each, 0, 0, 0));
        boolean far = s.missiles() == 0; BlockPos desk = at.offset(W, DEEP + 2, 0); NavalData.get(lv).add(desk);
        Hooks.deposit.deposit(p, each * 2 + s.ops.repairCost() - Hooks.balance.balance(p), "stations check");
        long cost = s.ops.repairCost();
        s.ops.op(p, new ShipOpsNet.Op(ShipOpsNet.BUY, ShipOps.ASM, 2, each, 0, 0, 0));
        r.check("missiles are bought only at a harbor, for the price shown", far && each > 0 && s.missiles() == 2 && Hooks.balance.balance(p) == cost, each + " " + s.missiles() + " " + s.ops.note);
        s.ops.op(p, op(ShipOpsNet.REPAIR, 0, cost, 0, 0));
        r.check("dock repair: full hull for the price", s.health() == s.maxHealth() && Hooks.balance.balance(p) == 0, s.health() + " " + Hooks.balance.balance(p));
        NavalData.get(lv).ports.remove(desk.asLong());
        Hooks.deposit.deposit(p, have, "stations check"); p.getInventory().clearContent();
        s.ops.mode(ShipOps.OFF);
        long opFee = s.ops.fee(ShipOps.OPERATOR);
        Hooks.deposit.deposit(p, opFee, "stations check");
        s.ops.op(p, op(ShipOpsNet.HIRE, ShipOps.OPERATOR, opFee, 0, 0));
        r.check("hiring operator turns air defence from Off to Automatic", s.ops.has(ShipOps.OPERATOR) && s.ops.defence == ShipOps.AUTO && s.ops.note.contains("Automatic"), s.ops.defence + " " + s.ops.note);
        s.ops.crew = 0; s.ops.mode(ShipOps.AUTO);
        r.check("automatic needs an operator", s.ops.defence == ShipOps.ASK, s.ops.note);
        // ---- note: per-player, clears on tab switch and after 6 s
        s.ops.op(p, op(ShipOpsNet.OPEN, ShipOps.DEFENCE, 0, 0, 0));
        s.ops.op(p, op(ShipOpsNet.MODE, ShipOps.AUTO, 0, 0, 0));
        boolean seenMine = s.ops.state(p, ShipOps.DEFENCE, false).getString("note").contains("operator");
        boolean hidOther = s.ops.state(q, ShipOps.DEFENCE, false).getString("note").isEmpty();
        boolean hidTab = s.ops.state(p, ShipOps.GUN, false).getString("note").isEmpty();
        s.ops.op(p, op(ShipOpsNet.OPEN, ShipOps.GUN, 0, 0, 0));
        boolean clearedTab = s.ops.note.isEmpty();
        s.ops.mode(ShipOps.AUTO);
        for (int i = 0; i < 120; i++) tick(s);
        r.check("note: scoped to player/tab, clears on tab switch and after 6 s", seenMine && hidOther && hidTab && clearedTab && s.ops.note.isEmpty(), seenMine + " " + hidOther + " " + hidTab + " " + clearedTab + " '" + s.ops.note + "'");
        // ---- OPEN rate limit (same tick flood drops excess packets)
        int[] tabs = {ShipOps.HELM, ShipOps.COMBAT, ShipOps.GUN, ShipOps.DEFENCE, ShipOps.CREW, ShipOps.SUPPLY};
        for (int tb : tabs) s.ops.op(p, op(ShipOpsNet.OPEN, tb, 0, 0, 0));
        r.check("OPEN packet flood is rate-limited", s.ops.openTab(A) != ShipOps.SUPPLY, s.ops.openTab(A));
        // ---- missile key respects neutral target rule (never fires at neutral via V)
        WarShip neut = NavalWar.spawn(lv, at.getX() + 0.5, at.getY() + DEEP + 0.9, at.getZ() + 100.5, "valemont", WarClass.PATROL, 90);
        if (neut != null) {
            s.setMissiles(2); s.ops.warned.add(A); s.ops.scan(); s.ops.target = neut.getId();
            s.ops.missileKey(p);
            r.check("missile key does not fire at a neutral ship", s.missiles() == 2, s.missiles());
            s.ops.warned.remove(A); s.ops.target = -1; s.setMissiles(0); neut.discard();
        }
        p.stopRiding();
        // ---- right-clicking the ship while standing on deck remembers the deck spot
        Vec3 aft = DeckPhysics.world(s, 0, s.cls().deck + 0.05, -44);
        p.moveTo(aft.x, aft.y, aft.z); p.getInventory().clearContent();
        s.interactBoard(p, net.minecraft.world.InteractionHand.MAIN_HAND);
        Vec3 back = s.getDismountLocationForPassenger(p);
        r.check("boarding from deck puts him back where he stood", p.getVehicle() == s && back.distanceTo(aft) < 1.0, p.getVehicle() + " " + back.distanceTo(aft));
        p.stopRiding();
        return s;
    }

    private static void end(Checks.Report r, ServerLevel lv, BlockPos at, List<ChunkPos> area) {
        for (var e : lv.getEntitiesOfClass(ShipBase.class, new net.minecraft.world.phys.AABB(at).inflate(400))) e.discard();
        pool(lv, at, true);
        for (ChunkPos c : area) lv.setChunkForced(c.x, c.z, false);
        r.done();
    }
    private static ServerPlayer player(ServerLevel lv, UUID id, String name, BlockPos p) {
        GameProfile who = new GameProfile(id, name);
        ServerPlayer s = new ServerPlayer(lv.getServer(), lv, who, net.minecraft.server.level.ClientInformation.createDefault());
        s.connection = FakePlayerFactory.get(lv, who).connection;
        s.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
        return s;
    }
    private static void pool(ServerLevel lv, BlockPos at, boolean away) {
        BlockState air = Blocks.AIR.defaultBlockState(), stone = Blocks.STONE.defaultBlockState(), water = Blocks.WATER.defaultBlockState();
        for (int pass = 0; pass < 2; pass++) for (int x = -W; x <= W; x++) for (int z = Z0; z <= Z1; z++) for (int y = 0; y <= DEEP + 1; y++) {
            boolean wall = y == 0 || Math.abs(x) == W || z == Z0 || z == Z1;
            if (wall != (away ? pass == 1 : pass == 0)) continue;
            lv.setBlock(at.offset(x, y, z), away ? air : wall ? y > DEEP ? air : stone : y > DEEP ? air : water, 2 | 16);
        }
    }
}
