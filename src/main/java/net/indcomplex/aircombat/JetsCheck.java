/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.aircombat;

import com.mojang.authlib.GameProfile;
import net.indcomplex.business.BizData;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Hooks;
import net.indcomplex.heavy.Heavy;
import net.indcomplex.heavy.SamMissileEntity;
import net.indcomplex.vehicles.Fighter;
import net.indcomplex.vehicles.Helicopter;
import net.indcomplex.vehicles.JetMissile;
import net.indcomplex.vehicles.VehicleBase;
import net.indcomplex.vehicles.Vehicles;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/** /indc check jets: cannon, seeker, flares and stealth on real entities far out over empty land; prints measured hit rates ("JETS hit rate"). Removes everything it made. */
final class JetsCheck {
    private static final int X = 21000, Z = 21000, Y = 120, SHOTS = 25, LANES = 4;
    private final Checks.Report r; private final ServerLevel lv; private final ServerPlayer a, b;
    private final List<Entity> made = new ArrayList<>();
    private final List<Lane> lanes = new ArrayList<>();
    private boolean pvp;

    private JetsCheck(Checks.Report r) { this.r = r; lv = r.server.overworld(); a = person("jets-a"); b = person("jets-b"); }
    static void run(Checks.Report r) { new JetsCheck(r).start(); }

    private ServerPlayer person(String n) {
        GameProfile who = new GameProfile(UUID.nameUUIDFromBytes(n.getBytes()), n);
        ServerPlayer s = new ServerPlayer(lv.getServer(), lv, who, net.minecraft.server.level.ClientInformation.createDefault());
        s.connection = FakePlayerFactory.get(lv, who).connection;
        s.moveTo(X, Y, Z);
        return s;
    }
    private void force(boolean on) { for (int cx = X - 128 >> 4; cx <= X + 288 >> 4; cx++) for (int cz = Z - 128 >> 4; cz <= Z + 144 >> 4; cz++) lv.setChunkForced(cx, cz, on); }
    private <T extends Entity> T put(T e, double x, double y, double z, float yaw) { e.moveTo(x, y, z, yaw, 0); lv.addFreshEntity(e); made.add(e); return e; }
    private Fighter jet(boolean stealth, double x, double y, double z, float yaw) { return put(stealth ? Vehicles.STEALTH.get().create(lv) : Vehicles.JET.get().create(lv), x, y, z, yaw); }

    /** A pinned entity stays where it is while something is tried on it. */
    private final List<Object[]> pins = new ArrayList<>();
    private void pin(Entity e) { pins.add(new Object[]{e, e.position()}); }
    private void hold() {
        for (Object[] p : pins) { Entity e = (Entity) p[0]; if (!e.isRemoved()) { e.setPos((Vec3) p[1]); e.setDeltaMovement(Vec3.ZERO); e.setOnGround(false); } }
        lanes.forEach(Lane::step);
        if (!over) r.after(1, this::hold);
    }
    private boolean over;
    private void next(int t, Runnable run) {
        r.after(t, () -> { try { run.run(); } catch (Throwable ex) { net.indcomplex.IndComplex.LOG.error("[jets check]", ex); r.check("ran without an error", false, ex); finish(); } });
    }

    private void start() {
        r.limit(20 * 60 * 6);
        AirRules.sure = false;
        pvp = lv.getServer().isPvpAllowed(); lv.getServer().setPvpAllowed(true);
        force(true);
        r.after(1, this::hold);
        next(30, this::cannon);
    }

    // ------------------------------------------------------------------ cannon and rack, in survival
    private void cannon() {
        Fighter j = jet(false, X, Y, Z, 0);
        pin(j);
        r.check("the pilot sits in", a.startRiding(j, true) && j.getControllingPassenger() == a);
        VehicleBase t = put(Vehicles.HELI.get().create(lv), X, Y, Z + 90, 0);
        pin(t);
        int had = j.ammo(); float hp = t.health(), own = j.health();
        j.applyInput(a, VehicleBase.IN_FIRE, 0.5f);
        next(6, () -> {
            j.applyInput(a, 0, 0.5f);
            r.check("cannon: rounds go down and an aircraft 90 blocks ahead is hit", j.ammo() < had && t.health() < hp && j.health() == own, j.ammo() + " " + t.health() + "/" + hp);
            j.setAmmo(0); t.setHealth(t.maxHealth());
            j.applyInput(a, VehicleBase.IN_FIRE, 0.5f);
            next(6, () -> {
                r.check("cannon: empty does nothing", j.ammo() == 0 && t.health() == t.maxHealth(), j.ammo());
                a.getInventory().add(new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.indcomplex.core.Reg.id("rifle_ammo")), 2));
                j.applyInput(a, 0, 0.5f); j.applyInput(a, VehicleBase.IN_FIRE, 0.5f);
                next(14, () -> {
                    r.check("cannon: takes rifle ammo from the pilot and fires on", t.health() < t.maxHealth(), t.health());
                    j.applyInput(a, 0, 0.5f);
                    t.setHealth(t.maxHealth());
                    b.startRiding(t, true); team(true);
                    j.applyInput(a, VehicleBase.IN_FIRE, 0.5f);
                    next(6, () -> {
                        j.applyInput(a, 0, 0.5f);
                        r.check("cannon: a member of the same company is not hurt", t.health() == t.maxHealth(), t.health());
                        r.check("seeker: nor locked", !AirRules.mayLock(lv, a, t));
                        team(false);
                        var was = Hooks.protectedArea;
                        Hooks.protectedArea = (l, p) -> true;
                        boolean no = !AirRules.mayLock(lv, a, t);
                        Hooks.protectedArea = was;
                        r.check("seeker: nothing over a protected area, strangers else", no && AirRules.mayLock(lv, a, t));
                        rules(j, t); packets(j);
                        rack(j, t);
                    });
                });
            });
        });
    }
    /** Owners, freight, delivery drones, sight over missing land, rounds without an entity. */
    private void rules(Fighter j, VehicleBase t) {
        Helicopter h = put(Vehicles.HELI.get().create(lv), X + 60, Y + 30, Z, 0); pin(h); h.setOnGround(false);
        boolean free = AirRules.mayLock(lv, a, h);
        h.onPlaced(a);
        boolean own = AirRules.friend(a, h) && !AirRules.mayLock(lv, a, h);
        h.onPlaced(b);
        boolean away = !AirRules.friend(a, h) && !AirRules.mayLock(lv, a, h);
        team(true); boolean firm = AirRules.friend(a, h); team(false);
        r.check("rules: an empty aircraft of one's own, of the company or of somebody who is offline is not locked", free && own && away && firm, free + " " + own + " " + away + " " + firm);
        h.getPersistentData().remove(net.indcomplex.ship.heli.Heli.PLACER); h.addTag("indc_ship");
        r.check("rules: nor a freight helicopter", !AirRules.mayLock(lv, a, h));
        drop(h);
        var cargo = net.indcomplex.automation.Automation.DRONE.get().create(lv);
        r.check("rules: a delivery drone is no target", !AirRules.aircraft(cargo));
        r.check("rules: only shots at aircraft miss by themselves", AirRules.missChance(j) > 0 && AirRules.missChance(Vehicles.JET_MISSILE.get().create(lv)) == 0);
        Vec3 eye = new Vec3(X, Y, Z), far = new Vec3(X + 40, Y, Z + 900), cut = AirRules.loaded(lv, eye, far);
        int cx = X + 40 >> 4, cz = Z + 900 >> 4;
        boolean blind = !AirRules.clear(lv, eye, far, j);
        r.check("sight: a ray ends where the land is not loaded and loads nothing", blind && cut.z > Z + 100 && cut.z < Z + 300 && !net.indcomplex.core.ChunkGate.hasChunk(lv, cx, cz) && AirRules.loaded(lv, eye, new Vec3(X + 90, Y, Z + 90)).z == Z + 90, cut);
        // a round of a launcher, counted without an entity
        Object shot = new Object();
        Vec3 from = t.position().add(0, 0, 80);
        AirRules.aim(shot, from, 4, t);
        boolean told = Threats.level(t) == 3;
        for (int i = 0; i < 60 && !(Threats.missiles(t).isEmpty()); i++) { Object s = shot; if (i > 0) { s = new Object(); AirRules.aim(s, from, 4, t); shot = s; } AirCombat.drop(lv, t, Vec3.ZERO); }
        Vec3 now = AirRules.aim(shot, from, 4, t);
        r.check("ground launcher: its round warns the pilot and flares pull it away", told && AirRules.misses(shot) && now.distanceTo(t.getBoundingBox().getCenter()) > 0.5, told + " " + now);
        for (FlareEntity f : lv.getEntitiesOfClass(FlareEntity.class, t.getBoundingBox().inflate(60))) f.discard();
        // an AI jet whose target got out keeps no lock on the empty aircraft
        Fighter ai = jet(false, X + 60, Y + 60, Z, 0);
        Fighter prey = jet(false, X + 60, Y + 60, Z + 60, 0); prey.setOnGround(false);
        for (int i = 0; i < 40; i++) { ai.tickCount = i * 2; ai.lock.follow(prey); }
        boolean had = ai.lock.locked();
        prey.setOnGround(true); ai.checkCombat(prey);
        r.check("AI jet: a target on the ground clears the old lock", had && ai.lock.target() == null, had);
        drop(ai); drop(prey); clear();
        // the brake at the edge of the loaded land
        Fighter run = jet(false, X + 100, 300, Z - 60, 0);
        run.speed = 3.6; run.aiFwd = 2; run.setDeltaMovement(0, 0, 3.6);
        double[] v = {9, 0};
        for (int i = 1; i < 260; i++) r.after(i, () -> { if (!run.isRemoved()) { v[0] = run.speed; v[1] = run.getZ() - Z; } });
        r.after(261, () -> { double left = AirRules.loaded(lv, run.position(), run.position().add(0, 0, 400)).z - run.getZ();
            r.check("brake: a jet at full burner is slow before the land ends", v[1] > 60 && v[0] < 0.85 + Math.max(0, left - 8) * 0.04, "speed " + v[0] + " at " + v[1] + ", " + left + " blocks left"); run.discard(); });
    }
    /** Three moves at burner speed handled in one server tick, as after a short network delay. */
    private void packets(Fighter j) {
        var was = a.connection;
        Vec3 home = j.position();
        try {
            var con = new net.minecraft.server.network.ServerGamePacketListenerImpl(lv.getServer(), new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND), a,
                    net.minecraft.server.network.CommonListenerCookie.createInitial(a.getGameProfile(), false));
            double x = (X >> 4 << 4) + 8, z = (Z >> 4 << 4) + 1;
            j.setPos(x, Y, z); a.setPos(x, Y, z); a.setLastSectionPos(net.minecraft.core.SectionPos.of(a));
            Class<?> c = net.minecraft.server.network.ServerGamePacketListenerImpl.class;
            var last = c.getDeclaredField("lastVehicle"); last.setAccessible(true); last.set(con, j);
            for (String s : new String[]{"First", "Last"}) for (int i = 0; i < 3; i++) { var f = c.getDeclaredField("vehicle" + s + "Good" + "XYZ".charAt(i)); f.setAccessible(true); f.setDouble(con, i == 0 ? x : i == 1 ? Y : z); }
            for (int i = 1; i <= 3; i++) {
                j.setPos(x, Y, z + 3.6 * i); var p = new net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket(j); j.setPos(x, Y, z + 3.6 * (i - 1));
                con.handleMoveVehicle(p);
            }
            r.check("three late moves at burner speed in one tick are taken, no pull back", Math.abs(j.getZ() - z - 10.8) < 0.01, j.getZ() - z);
        } catch (Throwable ex) { net.indcomplex.IndComplex.LOG.error("[jets check]", ex); r.check("three late moves at burner speed in one tick are taken, no pull back", false, ex); }
        a.connection = was; j.setPos(home);
    }
    private void team(boolean on) {
        BizData d = BizData.get(lv.getServer());
        if (!on) { d.biz.remove("jets-check"); return; }
        BizData.Biz firm = new BizData.Biz();
        firm.id = firm.name = "jets-check"; firm.members.put(a.getUUID(), BizData.OWNER); firm.members.put(b.getUUID(), BizData.OWNER);
        d.biz.put(firm.id, firm);
    }
    private void rack(Fighter j, VehicleBase t) {
        int had = j.missiles();
        j.applyInput(a, VehicleBase.IN_MISSILE, 0.5f); j.applyInput(a, 0, 0.5f);
        r.check("missile: without a lock it leaves too and counts", j.missiles() == had - 1 && shots(j).size() == 1 && shots(j).get(0).guide() == null, j.missiles());
        Fighter q = jet(false, X - 60, Y, Z, 0);
        clear(); q.speed = 3.6; q.launchMissile(null);
        JetMissile fast = shots(q).stream().findFirst().orElse(null);
        if (fast != null) for (int i = 0; i < 5; i++) fast.tick();
        r.check("missile: without a lock it stays faster than a jet at full burner", fast != null && fast.getDeltaMovement().length() > 4.5, fast == null ? "none" : fast.getDeltaMovement().length());
        drop(q);
        r.check("missile: never written to disk, a restart in flight leaves nothing", shots(j).stream().noneMatch(Entity::shouldBeSaved));
        clear();
        next(30, () -> {
            int[] n = {0};
            locks(j, a, n, () -> {
                r.check("seeker: a normal aircraft is locked in 1.5 s", j.lock.target() == t && Math.abs(n[0] - 30) <= 2, n[0]);
                r.check("warning: the other pilot is told", AirCombat.state(b, t).warn() == 2, Threats.level(t));
                j.applyInput(a, VehicleBase.IN_MISSILE, 0.5f); j.applyInput(a, 0, 0.5f);
                r.check("missile: with a lock it is guided, the target sees it coming", shots(j).size() == 1 && shots(j).get(0).guide() != null && AirCombat.state(b, t).warn() == 3);
                clear();
                next(30, () -> {
                    j.applyInput(a, VehicleBase.IN_MISSILE, 0.5f); j.applyInput(a, 0, 0.5f);
                    r.check("missile: an empty rack fires nothing", j.missiles() == 0 && shots(j).isEmpty(), j.missiles());
                    ItemStack m = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.indcomplex.core.Reg.id("tactical_missile")), 1);
                    b.stopRiding(); b.setItemInHand(InteractionHand.MAIN_HAND, m); j.interactAt(b, new Vec3(0, 1, 0), InteractionHand.MAIN_HAND);
                    r.check("missile: loading one works", j.missiles() == 1, j.missiles());
                    int f = j.flares();
                    r.check("flares: one press takes one of thirty", f == 30 && j.dropFlares() && j.flares() == 29 && !j.dropFlares(), j.flares());
                    drop(t); stealthLock(j);
                });
            });
        });
    }
    private List<JetMissile> shots(Fighter j) { return lv.getEntitiesOfClass(JetMissile.class, j.getBoundingBox().inflate(120), m -> !m.isRemoved()); }
    private void clear() { for (JetMissile m : lv.getEntitiesOfClass(JetMissile.class, new net.minecraft.world.phys.AABB(X - 200, -64, Z - 200, X + 400, 400, Z + 400))) m.discard(); }
    private void drop(Entity e) { e.ejectPassengers(); e.discard(); pins.removeIf(p -> p[0] == e); }
    /** Runs the seeker of j until it is locked, at most 6 s; n = ticks it took. */
    private void locks(Fighter j, ServerPlayer p, int[] n, Runnable then) {
        if (n[0] == 0) j.lock.next();
        AirCombat.state(p, j); n[0] += AirLock.STEP;
        if (j.lock.locked() || n[0] > 120) then.run(); else next(AirLock.STEP, () -> locks(j, p, n, then));
    }
    private void stealthLock(Fighter j) {
        Fighter s = jet(true, X, Y, Z + 100, 0), far = jet(false, X + 12, Y, Z + 160, 0);
        pin(s); pin(far);
        next(4, () -> {
            int[] n = {0};
            r.check("seeker: stealth is out of reach at 160 blocks, a normal jet is not", 160 > AirRules.lockRange(j.spec().lockRange(), s) && 160 < AirRules.lockRange(j.spec().lockRange(), far));
            locks(j, a, n, () -> {
                r.check("seeker: a stealth jet takes 2.5 times as long", j.lock.target() == s && Math.abs(n[0] - 75) <= 3, n[0]);
                j.lock.next(); AirCombat.state(a, j);
                r.check("seeker: the key goes on to the next aircraft", j.lock.target() == far, j.lock.target());
                drop(j); drop(s); drop(far);
                // the stealth jet's own missile must leave its bay
                Fighter own = jet(true, X, Y, Z, 0);
                pin(own); a.startRiding(own, true);
                float hp = own.health();
                own.applyInput(a, VehicleBase.IN_MISSILE, 0.5f); own.applyInput(a, 0, 0.5f);
                next(24, () -> {
                    r.check("stealth jet: its missile leaves the bay and the jet is whole", shots(own).size() == 1 && own.health() == hp && own.missiles() == 3, shots(own).size() + " " + own.health());
                    clear(); drop(own);
                    net.indcomplex.world.ParkedJets.check(r, lv, X, Y, Z, a);
                    rates();
                });
            });
        });
    }

    // ------------------------------------------------------------------ hit rates
    private final class Lane {
        final String what; final Supplier<Entity> maker; final double speed, turn, y; final boolean flares, sam;
        Entity target, shot; double angle; int left = SHOTS, hits, wait; boolean dropped;
        Lane(String what, Supplier<Entity> maker, double speed, double turn, boolean flares, boolean sam) {
            this.what = what; this.maker = maker; this.speed = speed; this.turn = turn; this.flares = flares; this.sam = sam; y = 100 + lanes.size() * 40; angle = lanes.size() * 47;
        }
        void step() {
            if (shot != null && shot.isRemoved()) {
                Entity s = shot instanceof JetMissile m ? m.struck() : ((SamMissileEntity) shot).struck;
                if (s != null && net.indcomplex.core.Dmg.root(s) == target) hits++;
                shot = null;
            }
            if (left <= 0 && shot == null) return;
            if (target == null || target.isRemoved() || target instanceof VehicleBase v && (v.burning() || v.health() <= 0)) {
                if (target != null) target.discard();
                target = put(maker.get(), X + 150, y, Z, 0);
            }
            if (target instanceof VehicleBase v) { v.setHealth(v.maxHealth()); v.setDmg(0); }
            double rad = speed / Math.toRadians(turn);
            angle += turn;
            double q = Math.toRadians(angle);
            target.setPos(X + 150 + Math.cos(q) * rad, y, Z + Math.sin(q) * rad); target.setYRot((float) angle); target.setOnGround(false);
            if (shot == null) {
                if (--wait > 0) return;
                wait = 6; dropped = false; left--;
                Vec3 from = new Vec3(X - 40, y, Z), dir = target.position().subtract(from).normalize();
                if (sam) { SamMissileEntity m = Heavy.SAM_MISSILE.get().create(lv); m.launch(from, dir, null, target.getId()); shot = m; }
                else { JetMissile m = Vehicles.JET_MISSILE.get().create(lv); m.setPos(from); m.shoot(dir, 3.3); m.setHoming(target); shot = m; }
                lv.addFreshEntity(shot);
                return;
            }
            double eta = Threats.arrives(target);
            if (flares && !dropped && eta < 30) { dropped = true; AirCombat.drop(lv, target, Vec3.ZERO); }
        }
    }
    private void rates() {
        Supplier<Entity> f = () -> Vehicles.JET.get().create(lv), s = () -> Vehicles.STEALTH.get().create(lv), h = () -> Vehicles.HELI.get().create(lv), d = () -> {
            var x = net.indcomplex.drones.Drones.DRONE.get().create(lv); x.setup(net.indcomplex.drones.DroneType.UAV, b, 1f); return x; };
        double dry = JetSpec.FIGHTER.dry(), full = JetSpec.FIGHTER.burner();
        for (int i = 0; i < LANES; i++) {
            lanes.add(new Lane("normal jet", f, dry, 1.5, false, false)); lanes.add(new Lane("normal jet, one flare press in time", f, dry, 1.5, true, false));
            lanes.add(new Lane("stealth jet", s, dry, 1.5, false, false)); lanes.add(new Lane("stealth jet, one flare press in time", s, dry, 1.5, true, false));
            lanes.add(new Lane("normal jet, full burner, tightest turn", f, full, 3.6, false, false));
            lanes.add(new Lane("helicopter", h, 0.8, 1.0, false, false)); lanes.add(new Lane("drone", d, 1.0, 1.2, false, false));
            lanes.add(new Lane("ground SAM at a normal jet", f, dry, 1.5, false, true)); lanes.add(new Lane("ground SAM at a stealth jet", s, dry, 1.5, false, true));
        }
        waitRates(0);
    }
    private void waitRates(int t) {
        if (t < 5000 && lanes.stream().anyMatch(l -> l.left > 0 || l.shot != null)) { next(20, () -> waitRates(t + 20)); return; }
        int[] p = new int[9];
        for (int i = 0; i < 9; i++) {
            int hits = 0, n = 0;
            for (int k = i; k < lanes.size(); k += 9) { hits += lanes.get(k).hits; n += SHOTS - lanes.get(k).left; }
            p[i] = n == 0 ? -1 : 100 * hits / n;
            net.indcomplex.IndComplex.LOG.info("JETS hit rate {}: {} of {} = {}%", lanes.get(i).what, hits, n, p[i]);
        }
        r.check("rates: a normal jet is hit by most, a stealth jet by about half", p[0] >= 72 && p[0] <= 96 && p[2] >= 34 && p[2] <= 66, p[0] + " " + p[2]);
        r.check("rates: flares help", p[1] < p[0] - 20 && p[3] < p[2], p[1] + " " + p[3]);
        r.check("rates: helicopter and drone", p[5] >= 72 && p[6] >= 72, p[5] + " " + p[6]);
        r.check("rates: a hard turn at full burner is not hit more often, chance of 100 shots allowed for", p[4] <= p[0] + 10, p[4] + " " + p[0]);
        r.check("rates: ground missiles follow the same rule", p[7] >= 72 && p[8] >= 34 && p[8] <= 66, p[7] + " " + p[8]);
        finish();
    }
    private void finish() {
        if (over) return;
        over = true;
        lanes.clear();
        a.stopRiding(); b.stopRiding();
        for (Entity e : made) if (!e.isRemoved()) { e.ejectPassengers(); e.discard(); }
        clear(); team(false);
        for (Entity e : lv.getEntities((Entity) null, new net.minecraft.world.phys.AABB(X - 200, -64, Z - 200, X + 400, 3000, Z + 400), e -> !(e instanceof net.minecraft.world.entity.player.Player))) e.discard();
        lv.getServer().setPvpAllowed(pvp);
        force(false);
        r.done();
    }
}
