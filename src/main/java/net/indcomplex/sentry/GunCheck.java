/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.sentry;

import com.mojang.authlib.GameProfile;
import net.indcomplex.airdef.AirHits;
import net.indcomplex.aviation.AirCraft;
import net.indcomplex.core.Checks;
import net.indcomplex.drones.Drones;
import net.indcomplex.heavy.SamMissileEntity;
import net.indcomplex.law.LawEntities;
import net.indcomplex.naval.Naval;
import net.indcomplex.naval.ShipBase;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.tank.Tank;
import net.indcomplex.vehicles.VehicleBase;
import net.indcomplex.vehicles.Vehicles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** "/indc check guns": both gun turrets far out: room, old saves, who is a target, and measured duels with every kind of target. Lines "GUNS ..." in the log are the measurements. Removes what it made. */
final class GunCheck {
    private GunCheck() {}
    private static final int X = 34000, Z = 34000, Y = 120, APART = 320;
    static void run(Checks.Report r) { r.limit(24000); new Run(r).start(); }

    private static final class Run {
        final Checks.Report r; final ServerLevel lv; final PropertyData pd; final ServerPlayer owner, pal, stranger;
        final Claim land = claim(X, 990311), other = claim(X + 64, 990312);
        boolean pvp; int running; final List<Entity> made = new ArrayList<>();
        Run(Checks.Report r) { this.r = r; lv = r.server.overworld(); pd = PropertyData.get(lv); owner = person("guns-owner"); pal = person("guns-pal"); stranger = person("guns-other"); }
        ServerPlayer person(String n) {
            GameProfile who = new GameProfile(UUID.nameUUIDFromBytes(n.getBytes()), n);
            ServerPlayer s = new ServerPlayer(lv.getServer(), lv, who, net.minecraft.server.level.ClientInformation.createDefault());
            s.connection = FakePlayerFactory.get(lv, who).connection;
            s.moveTo(X + 20, Y + 1, Z + 20);
            return s;
        }
        static Claim claim(int x, int id) { Claim c = new Claim(Claim.Kind.DEED, id); c.x0 = x; c.z0 = Z; c.x1 = x + 63; c.z1 = Z + 63; return c; }
        void force(boolean on) { for (int s = 0; s < 2; s++) for (int cx = (X - 112) >> 4; cx <= (X + 144) >> 4; cx++) for (int cz = (Z + s * APART - 112) >> 4; cz <= (Z + s * APART + 144) >> 4; cz++) lv.setChunkForced(cx, cz, on); }
        void fill(int x0, int y0, int z0, int x1, int y1, int z1, Block b) { for (BlockPos p : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) if (!lv.getBlockState(p).is(b)) lv.setBlock(p, b.defaultBlockState(), 2); }
        SentryBE put(SentryBlock b, BlockPos at) {
            var s = b.defaultBlockState();
            lv.setBlock(at, s, 3);
            b.setPlacedBy(lv, at, s, owner, ItemStack.EMPTY);
            return (SentryBE) lv.getBlockEntity(at);
        }
        GunFit fit(BlockPos at) { return lv.getBlockState(at).getValue(SentryBlock.FIT); }
        int parts(BlockPos at) { int n = 0; for (BlockPos p : BlockPos.betweenClosed(at.offset(-3, 0, -3), at.offset(3, 5, 3))) if (lv.getBlockState(p).getBlock() instanceof GunPart) n++; return n; }
        int lying(BlockPos at, net.minecraft.world.item.Item it) {
            int n = 0;
            for (var e : lv.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(at).inflate(8))) { if (e.getItem().is(it)) n += e.getItem().getCount(); e.discard(); }
            return n;
        }

        void start() {
            pvp = lv.getServer().isPvpAllowed(); lv.getServer().setPvpAllowed(true);
            force(true);
            land.owner = owner.getUUID(); land.ownerName = "guns-owner"; other.owner = stranger.getUUID(); other.ownerName = "guns-other";
            pd.deeds.add(land); pd.deeds.add(other);
            for (int s = 0; s < 2; s++) fill(X - 4, Y - 1, Z + s * APART - 4, X + 36, Y, Z + s * APART + 36, Blocks.STONE);
            r.after(40, () -> guard(this::room));
        }
        void guard(Runnable x) { try { x.run(); } catch (Throwable t) { net.indcomplex.IndComplex.LOG.error("[guns check]", t); r.check("the check ran without an error", false, t); finish(); } }

        // ------------------------------------------------------------------ room, old saves, breaking
        void room() {
            BlockPos a = new BlockPos(X + 4, Y + 1, Z + 4), b = new BlockPos(X + 14, Y + 1, Z + 4), c = new BlockPos(X + 24, Y + 1, Z + 4), f = new BlockPos(X + 6, Y + 1, Z + 20);
            SentryBE full = put(Sentry.BOFORS.get(), a);
            r.check("50 mm with room: full size at once", fit(a) == GunFit.FULL && parts(a) > 15, fit(a) + " " + parts(a));
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (x != 0 || z != 0) lv.setBlock(b.offset(x, 0, z), Blocks.STONE_BRICKS.defaultBlockState(), 2);
            put(Sentry.BOFORS.get(), b);
            boolean whole = true; for (int x = -1; x <= 1; x++) whole &= lv.getBlockState(b.offset(x, 0, 1)).is(Blocks.STONE_BRICKS);
            r.check("50 mm between parapets: stands on its post above them, no block lost", fit(b) == GunFit.RAISED && whole, fit(b));
            fill(c.getX() - 1, Y + 3, c.getZ() - 1, c.getX() + 1, Y + 3, c.getZ() + 1, Blocks.STONE);
            // an old world: the block has no "fit" in its state and the data of the old turret
            SentryBE keep = new SentryBE(c, Sentry.BOFORS.get().defaultBlockState());
            keep.setOwner(owner); keep.mode = Sentry.TRESPASS; keep.police = true; keep.store = 137; keep.friends.put(pal.getUUID(), "guns-pal");
            CompoundTag save = keep.saveWithFullMetadata(lv.registryAccess()), old = new CompoundTag();
            old.putString("Name", "indcomplex:sentry_bofors");
            lv.setBlock(c, NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), old), 3);
            lv.getBlockEntity(c).loadWithComponents(save, lv.registryAccess());
            r.check("a 5-inch turret under a roof has no room", !GunRoom.five(lv, new BlockPos(X + 24, Y + 1, Z + 5), owner.getUUID()).isEmpty());
            BlockPos thin = new BlockPos(X + 20, Y + 1, Z + 28);
            fill(X + 18, Y - 1, Z + 26, X + 22, Y - 1, Z + 30, Blocks.AIR); fill(X + 18, Y, Z + 26, X + 22, Y, Z + 30, Blocks.OAK_TRAPDOOR);
            r.check("nor on a weak floor", !GunRoom.five(lv, thin, owner.getUUID()).isEmpty());
            fill(X + 18, Y - 1, Z + 26, X + 22, Y, Z + 30, Blocks.STONE);
            r.check("nor half over a neighbour's land", !GunRoom.five(lv, new BlockPos(X + 63, Y + 1, Z + 20), owner.getUUID()).isEmpty());
            edges();
            put(Sentry.FIVE.get(), f);
            r.check("5-inch with room: full size at once", fit(f) == GunFit.FULL && parts(f) > 50, fit(f) + " " + parts(f));
            r.after(100, () -> guard(() -> {
                SentryBE o = (SentryBE) lv.getBlockEntity(c);
                r.check("old turret with a low roof: stays on its small mount and keeps everything", fit(c) == GunFit.SMALL && same(o), fit(c) + " " + o.store);
                r.check("and it still works at the old height", o.muzzle().y == c.getY() + 1.5);
                fill(c.getX() - 1, Y + 3, c.getZ() - 1, c.getX() + 1, Y + 3, c.getZ() + 1, Blocks.AIR);
                r.after(60, () -> guard(() -> {
                    SentryBE q = (SentryBE) lv.getBlockEntity(c);
                    r.check("room again: it becomes full size by itself and keeps everything", fit(c) == GunFit.FULL && same(q), fit(c) + " " + q.store);
                    full.store = 200;
                    lv.destroyBlock(a.offset(1, 1, 0), false);
                    r.check("breaking any cell takes the whole 50 mm, the item and the ammo drop", lv.getBlockState(a).isAir() && parts(a) == 0 && lying(a, Sentry.BOFORS_ITEM.get()) == 1);
                    lv.destroyBlock(f.offset(2, 2, 0), false);
                    r.check("the same for the 5-inch", lv.getBlockState(f).isAir() && parts(f) == 0 && lying(f, Sentry.FIVE_ITEM.get()) == 1);
                    lv.removeBlock(b, false); lv.removeBlock(c, false);
                    r.check("nothing of the others stays behind", parts(b) == 0 && parts(c) == 0);
                    fill(X, Y + 1, Z, X + 36, Y + 5, Z + 36, Blocks.AIR);
                    work();
                }));
            }));
        }
        /** Rights at the edge of the land, doors, hoppers, town repairs. */
        void edges() {
            BlockPos e = new BlockPos(X, Y + 1, Z + 30), out = e.offset(-1, 1, 0), g = new BlockPos(X + 10, Y + 1, Z + 32), t = new BlockPos(X - 20, Y + 1, Z + 10);
            put(Sentry.BOFORS.get(), e);
            r.check("50 mm at the edge of the land: does not grow over free ground", fit(e) == GunFit.SMALL && parts(e) == 0, fit(e));
            r.check("a 5-inch is refused there", !GunRoom.five(lv, e.east(), owner.getUUID()).isEmpty());
            GunRoom.build(lv, e, GunRoom.Form.FIFTY);                                          // as if the land beside it had been given up later
            stranger.setPos(X - 4, Y + 1, Z + 30);
            var br = new net.neoforged.neoforge.event.level.BlockEvent.BreakEvent(lv, out, lv.getBlockState(out), stranger);
            net.indcomplex.property.Protection.onBreak(br);
            var ex = new net.minecraft.world.level.Explosion(lv, null, out.getX(), out.getY(), out.getZ(), 4f, false, net.minecraft.world.level.Explosion.BlockInteraction.DESTROY);
            ex.getToBlow().add(out);
            net.indcomplex.property.Protection.onExplosion(new net.neoforged.neoforge.event.level.ExplosionEvent.Detonate(lv, ex, new ArrayList<>()));
            r.check("a stranger outside can't break or blow up its outer cell", br.isCanceled() && ex.getToBlow().isEmpty(), br.isCanceled() + " " + ex.getToBlow());
            var h = lv.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, out, net.minecraft.core.Direction.UP);
            boolean fed = h != null && h.insertItem(0, new ItemStack(Sentry.CAN_50MM.get()), false).isEmpty();
            r.check("a hopper at any cell feeds it", fed && ((SentryBE) lv.getBlockEntity(e)).rounds() == 200);
            lv.removeBlock(e, false); lying(e, Sentry.BOFORS_ITEM.get());
            Blocks.OAK_DOOR.setPlacedBy(lv, g.east(2), Blocks.OAK_DOOR.defaultBlockState(), null, ItemStack.EMPTY); lv.setBlock(g.east(2), Blocks.OAK_DOOR.defaultBlockState(), 2);
            put(Sentry.BOFORS.get(), g);
            r.check("it does not grow in front of a door", fit(g) == GunFit.SMALL, fit(g));
            lv.removeBlock(g, false); lying(g, Sentry.BOFORS_ITEM.get()); fill(g.getX() + 2, Y + 1, g.getZ(), g.getX() + 2, Y + 2, g.getZ(), Blocks.AIR);
            // town repairs: first a turret a player put up, then a public one
            var rd = net.indcomplex.rules.RulesData.get(lv);
            put(Sentry.BOFORS.get(), t); rd.placed.add(t.asLong());
            boolean kept = net.indcomplex.rules.Rebuild.capture(lv, rd, t.offset(1, 1, 0));
            r.check("town repair leaves a player's turret to him", !kept && !rd.placed.contains(t.asLong()) && fit(t) == GunFit.FULL, kept + " " + fit(t));
            boolean pub = net.indcomplex.rules.Rebuild.capture(lv, rd, t.offset(1, 1, 0));
            var last = rd.entries.isEmpty() ? null : rd.entries.get(rd.entries.size() - 1);
            r.check("a public one is saved whole, no cell alone", pub && last != null && last.pos == t.asLong() && last.state.getValue(SentryBlock.FIT) == GunFit.SMALL && parts(t) == 0 && lv.getBlockState(t).isAir() && lying(t, Sentry.BOFORS_ITEM.get()) == 0);
            rd.forget(t);
        }
        /** The hired runner fills the 5-inch, and a drone goes before the tank the 50 mm works on. */
        void work() {
            BlockPos f = new BlockPos(X + 8, Y + 1, Z + 8), d = new BlockPos(X + 26, Y + 1, Z + 8), b = new BlockPos(X + 16, Y + 1, Z + APART + 16);
            SentryBE five = put(Sentry.FIVE.get(), f), fifty = put(Sentry.BOFORS.get(), b);
            lv.setBlock(d, net.indcomplex.garrison.Garrison.AMMO_DUMP.get().defaultBlockState(), 3);
            var dump = (net.indcomplex.garrison.AmmoDumpBE) lv.getBlockEntity(d); dump.setOwner(owner.getUUID()); dump.put(Sentry.SHELL_5IN.get(), 12);
            var runner = net.indcomplex.garrison.AmmoRunner.create(lv, d.south(2), owner.getUUID(), null); made.add(runner);
            Vec3 m = fifty.muzzle();
            Entity low = spawn(EntityType.HUSK, new Vec3(m.x + 6, m.y - 10, m.z)), own = spawn(Vehicles.JET_MISSILE.get(), m.add(20, 8, 0)), hot = spawn(Vehicles.JET_MISSILE.get(), m.add(20, 8, 0));
            r.check("a target steeper than the barrel tips is out of reach", !fifty.arc(low) && fifty.arc(hot));
            ((net.indcomplex.vehicles.JetMissile) own).setOwner(owner);
            r.check("a missile of the owner is let through, another is not", !fifty.valid(own, Sentry.EVERYONE) && fifty.valid(hot, Sentry.EVERYONE), ((net.indcomplex.vehicles.JetMissile) own).owner());
            low.discard(); own.discard(); hot.discard();
            Entity tank = spawn(Tank.TANK.get(), new Vec3(m.x + 20, m.y - 1.5, m.z)); tank.addTag("indc_raider"); fifty.store = 400;
            Entity[] drone = new Entity[1];
            r.after(30, () -> guard(() -> { drone[0] = spawn(Drones.DRONE.get(), m.add(0, 6, 25)); drone[0].addTag("indc_raider"); }));
            r.after(65, () -> guard(() -> {
                r.check("a drone goes before the tank it is shooting at", tank.isAlive() && health(tank) < ((VehicleBase) tank).maxHealth() && !drone[0].isAlive(), health(tank) + " " + drone[0].isAlive());
                tank.discard(); lv.removeBlock(b, false); lying(b, Sentry.BOFORS_ITEM.get());
            }));
            r.after(500, () -> guard(() -> {
                r.check("the hired runner loads the 5-inch", five.store >= 20, five.store + " " + runner.line() + ", " + runner.state() + " at " + runner.blockPosition().toShortString() + ", for " + runner.target() + ", lost " + runner.lost + " " + runner.blocked());
                runner.dismiss(); lv.removeBlock(f, false); lying(f, Sentry.FIVE_ITEM.get()); lv.removeBlock(d, false); lying(d, Sentry.SHELL_5IN.get());
                fill(X, Y + 1, Z, X + 36, Y + 5, Z + 36, Blocks.AIR);
                who();
            }));
        }
        boolean same(SentryBE o) { return o.store == 137 && o.mode == Sentry.TRESPASS && o.police && owner.getUUID().equals(o.owner) && o.friends.containsKey(pal.getUUID()); }

        // ------------------------------------------------------------------ whose side
        void who() {
            for (int s = 0; s < 2; s++) {
                SentryBlock b = s == 0 ? Sentry.BOFORS.get() : Sentry.FIVE.get();
                String n = b.kind.title + ": ";
                SentryBE be = put(b, new BlockPos(X + 16, Y + 1, Z + 16));
                be.claim = land; be.mode = Sentry.EVERYONE; be.friends.put(pal.getUUID(), "guns-pal");
                int ev = Sentry.EVERYONE;
                for (ServerPlayer p : new ServerPlayer[]{owner, pal, stranger}) p.setPos(X + 30, Y + 1, Z + 30);
                r.check(n + "not the owner, not a friend, but a stranger on the land", !be.valid(owner, ev) && !be.valid(pal, ev) && be.valid(stranger, ev));
                stranger.setPos(X + 80, Y + 1, Z + 30);
                r.check(n + "nobody on another player's land", !be.valid(stranger, ev));
                stranger.setPos(X + 30, Y + 1, Z + 30);
                lv.getServer().setPvpAllowed(false);
                r.check(n + "no player while the server has player damage off", !be.valid(stranger, ev));
                lv.getServer().setPvpAllowed(true);
                Entity cop = LawEntities.OFFICER.get().create(lv); cop.setPos(X + 30, Y + 1, Z + 30);
                boolean off = !be.valid(cop, ev); be.police = true;
                r.check(n + "police only with the police switch", off && be.valid(cop, ev)); be.police = false;
                VehicleBase car = Vehicles.PICKUP.get().create(lv); car.moveTo(X + 30, Y + 1, Z + 26, 0, 0); lv.addFreshEntity(car); made.add(car);
                r.check(n + "an empty car is left alone", !be.valid(car, ev));
                stranger.startRiding(car, true);
                r.check(n + "with a stranger in it the car is the target", be.valid(car, ev) && !be.valid(stranger, ev));
                lv.getServer().setPvpAllowed(false);
                r.check(n + "but not while player damage is off", !be.valid(car, ev));
                lv.getServer().setPvpAllowed(true);
                stranger.stopRiding(); pal.startRiding(car, true);
                r.check(n + "never with a friend in it", !be.valid(car, ev));
                pal.stopRiding(); car.discard();
                VehicleBase taxi = Vehicles.HELI.get().create(lv); taxi.moveTo(X + 30, Y + 20, Z + 26, 0, 0); taxi.setOnGround(false);
                boolean shot = be.valid(taxi, ev); taxi.addTag("indc_ship");
                r.check(n + "an empty aircraft in mode everyone, but not a freight helicopter", shot && !be.valid(taxi, ev));
                lv.removeBlock(new BlockPos(X + 16, Y + 1, Z + 16), false);
                lying(new BlockPos(X + 16, Y + 1, Z + 16), Items());
            }
            blast();
        }
        net.minecraft.world.item.Item Items() { return net.minecraft.world.item.Items.AIR; }

        /** A husk between a golem and a stone wall: the golem and every block must be as before. */
        void blast() {
            BlockPos at = new BlockPos(X + 6, Y + 1, Z + 6);
            SentryBE be = put(Sentry.FIVE.get(), at);
            be.store = 60;
            fill(X + 28, Y + 1, Z + 4, X + 28, Y + 4, Z + 9, Blocks.GLASS);
            LivingEntity golem = (LivingEntity) spawn(EntityType.IRON_GOLEM, new Vec3(X + 26, Y + 1, Z + 8)), husk = (LivingEntity) spawn(EntityType.HUSK, new Vec3(X + 26, Y + 1, Z + 6));
            r.after(160, () -> guard(() -> {
                boolean glass = true; for (BlockPos p : BlockPos.betweenClosed(X + 28, Y + 1, Z + 4, X + 28, Y + 4, Z + 9)) glass &= lv.getBlockState(p).is(Blocks.GLASS);
                r.check("5-inch blast: the mob is dead, the golem beside it unhurt, no block broken", !husk.isAlive() && golem.getHealth() == golem.getMaxHealth() && glass, husk.isAlive() + " " + golem.getHealth() + " " + glass);
                lv.removeBlock(at, false); golem.discard(); husk.discard();
                fill(X, Y + 1, Z, X + 36, Y + 5, Z + 36, Blocks.AIR);
                running = 2;
                new Duel(0).next(); new Duel(1).next();
            }));
        }
        Entity spawn(EntityType<?> t, Vec3 at) {
            Entity e = t.create(lv);
            e.moveTo(at.x, at.y, at.z, 0, 0); e.setNoGravity(true);
            if (e instanceof Mob m) { m.setNoAi(true); m.setPersistenceRequired(); }
            lv.addFreshEntity(e); made.add(e);
            return e;
        }

        // ------------------------------------------------------------------ duels
        private record Foe(String name, EntityType<?> type, boolean air, double speed) {}
        final Foe[] foes = {new Foe("person", EntityType.HUSK, false, 0), new Foe("car", Vehicles.PICKUP.get(), false, .3), new Foe("armored carrier", Vehicles.APC.get(), false, .2), new Foe("tank", Tank.TANK.get(), false, .2),
                new Foe("patrol boat", Naval.PATROL_BOAT.get(), false, .3), new Foe("gunboat", Naval.GUNBOAT.get(), false, .2), new Foe("drone", Drones.DRONE.get(), true, .4), new Foe("missile", Vehicles.JET_MISSILE.get(), true, .8),
                new Foe("helicopter", Vehicles.HELI.get(), true, .6), new Foe("attack helicopter", Vehicles.ATTACK_HELI.get(), true, .6), new Foe("fighter jet", Vehicles.JET.get(), true, 1.4), new Foe("airliner", AirCraft.LINER.get(), true, .9)};
        final class Duel {
            final SentryBE be; final Sentry.Kind k; final Vec3 mid; int i = -1, t, first, shots0, hits; Entity foe; double rad, ang; float hp;
            Duel(int s) {
                SentryBlock b = s == 0 ? Sentry.BOFORS.get() : Sentry.FIVE.get();
                be = put(b, new BlockPos(X + 16, Y + 1, Z + s * APART + 16)); k = b.kind; be.mode = Sentry.HOSTILE; mid = be.muzzle();
            }
            /** every target close (20 blocks) and far (85% of the range), circling the turret at its speed */
            void next() {
                if (foe != null) { foe.ejectPassengers(); foe.discard(); }
                if (++i >= foes.length * 2) {
                    lv.removeBlock(be.getBlockPos(), false);
                    if (--running == 0) missiles();
                    return;
                }
                Foe f = foes[i / 2];
                rad = i % 2 == 0 ? 20 : k.range * .85; ang = .3; t = 0; first = -1; hits = 0; be.store = k.store; shots0 = be.lastFire;
                foe = spawn(f.type, at());
                foe.addTag("indc_raider");
                hp = health(foe);
                r.after(1, () -> guard(this::step));
            }
            Vec3 at() {
                double up = foes[i / 2].air ? Math.min(14, rad * .4) : 0, flat = Math.sqrt(rad * rad - up * up);
                return new Vec3(mid.x + Math.cos(ang) * flat, mid.y - 1.2 + up, mid.z + Math.sin(ang) * flat);
            }
            void step() {
                Foe f = foes[i / 2];
                t++;
                boolean dead = foe.isRemoved() || !foe.isAlive() || health(foe) <= 0;
                if (first < 0 && be.lastFire > shots0) first = t;
                if (health(foe) < hp || dead) { hits++; hp = health(foe); }
                if (dead || t > 900) {
                    int shots = be.lastFire - shots0;
                    net.indcomplex.IndComplex.LOG.info("GUNS {} | {} | {} m | {} | {} shots, {} hits | {} s from first shot, {} s from sight", k.title, f.name, Math.round(rad), dead ? "destroyed" : "SURVIVED 45 s", shots, hits,
                            String.format(java.util.Locale.ROOT, "%.1f", (t - Math.max(0, first)) / 20f), String.format(java.util.Locale.ROOT, "%.1f", t / 20f));
                    boolean close = i % 2 == 0;
                    r.check(k.title + " destroys a " + f.name + (close ? " close" : " far"), dead && (!f.air || !close || t - first <= (f.name.equals("airliner") ? 120 : 100)), shots + " shots, " + hits + " hits, " + t + " ticks");
                    r.after(10, () -> guard(this::next));
                    return;
                }
                ang += f.speed / rad;
                Vec3 p = at();
                foe.setPos(p); foe.setDeltaMovement(-Math.sin(ang) * f.speed, 0, Math.cos(ang) * f.speed); foe.setOnGround(false);
                r.after(1, () -> guard(this::step));
            }
        }
        static float health(Entity e) { return e instanceof VehicleBase v ? v.health() : e instanceof ShipBase s ? s.health() : e instanceof LivingEntity l ? l.getHealth() : 1; }

        // ------------------------------------------------------------------ launchers
        private record Craft(String name, EntityType<? extends VehicleBase> type, int battery, int sam) {}
        void missiles() {
            Craft[] all = {new Craft("helicopter", Vehicles.HELI.get(), 1, 1), new Craft("attack helicopter", Vehicles.ATTACK_HELI.get(), 1, 2), new Craft("transport helicopter", Vehicles.TRANSPORT_HELI.get(), 1, 2),
                    new Craft("heavy-lift helicopter", Vehicles.HEAVY_HELI.get(), 2, 2), new Craft("fighter jet", Vehicles.JET.get(), 1, 1), new Craft("stealth jet", Vehicles.STEALTH.get(), 1, 1),
                    new Craft("small plane", AirCraft.SMALL.get(), 1, 1), new Craft("private jet", AirCraft.BIZ.get(), 1, 2), new Craft("airliner", AirCraft.LINER.get(), 2, 4)};
            for (Craft c : all) {
                int[] n = new int[3];
                for (int u = 0; u < 3; u++) {
                    VehicleBase v = (VehicleBase) spawn(c.type, new Vec3(X + 16, Y + 40, Z + 16));
                    while (n[u] < 20 && !v.isRemoved() && v.health() > 0) { n[u]++; v.invulnerableTime = 0; v.hurt(lv.damageSources().explosion(null, null), u == 2 ? SamMissileEntity.AIR_DAMAGE : AirHits.damage(u == 0, v)); }
                    v.discard();
                }
                net.indcomplex.IndComplex.LOG.info("GUNS hits needed | {} | battery {} | SAM truck or launcher {} | shoulder launcher {}", c.name, n[0], n[1], n[2]);
                r.check("missile hits for a " + c.name, n[0] == c.battery && n[1] == c.sam, n[0] + " " + n[1]);
            }
            finish();
        }
        void finish() {
            for (Entity e : made) e.discard();
            pd.deeds.remove(land); pd.deeds.remove(other);
            for (int s = 0; s < 2; s++) fill(X - 4, Y - 1, Z + s * APART - 4, X + 36, Y + 5, Z + s * APART + 36, Blocks.AIR);
            lv.getServer().setPvpAllowed(pvp);
            force(false);
            r.done();
        }
    }
}
