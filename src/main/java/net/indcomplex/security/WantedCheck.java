/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.security;

import net.indcomplex.core.Checks;
import net.indcomplex.core.DamageTypes;
import net.indcomplex.core.Hooks;
import net.indcomplex.crime.CrimeEntities;
import net.indcomplex.crime.Insurgent;
import net.indcomplex.defense.DefItems;
import net.indcomplex.defense.Defense;
import net.indcomplex.defense.FragGrenadeEntity;
import net.indcomplex.defense.GunItem;
import net.indcomplex.defense.GunType;
import net.indcomplex.defense.Gunplay;
import net.indcomplex.defense.RpgRocketEntity;
import net.indcomplex.drones.DroneEntity;
import net.indcomplex.drones.DroneType;
import net.indcomplex.drones.Drones;
import net.indcomplex.heavy.Grenade40Entity;
import net.indcomplex.law.PoliceCar;
import net.indcomplex.law.PoliceOfficer;
import net.indcomplex.rail.Rail;
import net.indcomplex.sentry.Sentry;
import net.indcomplex.sentry.SentryBE;
import net.indcomplex.vehicles.VehicleBase;
import net.indcomplex.vehicles.Vehicles;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.UUID;
import java.util.function.Consumer;

final class WantedCheck {
    private WantedCheck() {}

    private static ServerPlayer player(ServerLevel lv, String name) {
        return FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), "[" + name + "]"));
    }
    private static <T extends Entity> T place(ServerLevel lv, T e, BlockPos p) {
        e.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 0, 0);
        lv.addFreshEntity(e);
        return e;
    }
    private static Insurgent insurgent(ServerLevel lv, BlockPos p) {
        Insurgent i = CrimeEntities.INSURGENT.get().create(lv);
        i.setup(Insurgent.DUST, "raider", p);
        return place(lv, i, p);
    }
    private static SecurityGuard guard(ServerLevel lv, BlockPos p, UUID owner) { return SecurityGuard.create(lv, p, owner, owner == null ? "shop" : "home"); }
    private static void clean(ServerPlayer p) { Wanted.clear(p); Alarms.forget(p); }
    private static boolean calm(ServerPlayer p) { return Wanted.level(p) == 0 && Alarms.alertUntil(p) == 0; }
    private static void sweep(ServerLevel lv, BlockPos p) { for (Entity e : lv.getEntities((Entity) null, new AABB(p).inflate(90), e -> !(e instanceof Player))) e.discard(); }

    static void run(Checks.Report r) {
        ServerLevel lv = r.server.overworld();
        BlockPos at = lv.getSharedSpawnPos().offset(-3000, 0, 3000);
        int cx = at.getX() >> 4, cz = at.getZ() >> 4;
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) lv.setChunkForced(cx + x, cz + z, true);
        ServerPlayer fp = player(lv, "wanted"), second = player(lv, "wanted2"), third = player(lv, "wanted3"), fourth = player(lv, "wanted4"), fifth = player(lv, "wanted5"), sixth = player(lv, "wanted6");
        r.after(100, () -> {
            BlockPos p = new BlockPos(at.getX(), lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()), at.getZ());
            BlockPos air = p.above(40);   // blasts up here break nothing
            lv.players().add(fp); lv.players().add(third); lv.players().add(fourth);   // drones and rockets look their owner up in this list
            try { weapons(r, lv, air, fp); drone(r, lv, air, fp); strayDrone(r, lv, air, third, true); strayDrone(r, lv, air, fourth, false); trucks(r, lv, p, fp); crates(r, lv, p, fp); crimes(r, lv, p, second); }
            catch (Exception e) { throw new RuntimeException(e); }
            finally { lv.players().remove(fp); lv.players().remove(third); lv.players().remove(fourth); clean(fp); clean(third); clean(fourth); clean(second); sweep(lv, p); }
            // a stray hit in a fight
            SecurityGuard g = guard(lv, p, null);
            Insurgent foe = insurgent(lv, p.offset(6, 0, 0));
            foe.provoke(fp);
            g.hurt(lv.damageSources().playerAttack(fp), 1);
            r.check("stray hit on a guard in a fight with insurgents: first one is only a warning", calm(fp) && !g.isHostileTo(fp), "stars " + Wanted.level(fp));
            foe.provoke(fifth); foe.provoke(sixth);
            PoliceOfficer hit = PoliceOfficer.spawn(lv, p.getX() + .5, p.getY(), p.getZ() - 3.5, PoliceOfficer.PATROL);
            PoliceCar car = PoliceCar.spawn(lv, p.getX() - 5.5, p.getY(), p.getZ() + .5, 0, 0, PoliceCar.PARKED);
            hit.hurt(lv.damageSources().playerAttack(fifth), 1);
            r.check("stray hit on police in a fight with insurgents: first one is only a warning", calm(fifth), "stars " + Wanted.level(fifth));
            car.hurt(lv.damageSources().playerAttack(sixth), 1);
            r.check("stray hit on a police car in that fight: only a warning, the car stays parked", calm(sixth) && car.mode() == PoliceCar.PARKED, "stars " + Wanted.level(sixth));
            foe.discard();
            r.after(25, () -> {
                Insurgent foe2 = insurgent(lv, p.offset(6, 0, 0));
                foe2.provoke(fp);
                g.invulnerableTime = 0;
                g.hurt(lv.damageSources().playerAttack(fp), 1);
                r.check("the second hit on a guard counts", Wanted.level(fp) > 0);
                foe2.provoke(fifth); foe2.provoke(sixth);
                hit.invulnerableTime = 0;
                hit.hurt(lv.damageSources().playerAttack(fifth), 1);
                car.hurt(lv.damageSources().playerAttack(sixth), 1);
                r.check("the second hit on police or a police car: 2 stars", Wanted.level(fifth) >= 2 && Wanted.level(sixth) >= 2, Wanted.level(fifth) + " " + Wanted.level(sixth));
                clean(fifth); clean(sixth);
                clean(fp); sweep(lv, p);
                SecurityGuard g2 = guard(lv, p, null);
                Insurgent a = insurgent(lv, p.offset(8, 0, 0)), b = insurgent(lv, p.offset(0, 0, 40));
                PoliceOfficer cop = PoliceOfficer.spawn(lv, p.getX() + .5, p.getY(), p.getZ() + 32.5, PoliceOfficer.PATROL);
                float ah = a.getHealth(), bh = b.getHealth();
                r.after(100, () -> {
                    r.check("a company guard shoots insurgents he sees", a.getHealth() < ah, a.getHealth());
                    r.check("police shoot insurgents they see", b.getHealth() < bh, b.getHealth());
                    r.check("nobody is wanted for that", calm(fp) && calm(second));
                    g2.discard(); cop.discard();
                    clean(fp); clean(second); sweep(lv, p);
                    for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) lv.setChunkForced(cx + x, cz + z, false);
                    r.done();
                });
            });
        });
    }

    /** Fire at one insurgent, then at one guard: the first is free, the second is a crime. */
    private static void shot(Checks.Report r, ServerLevel lv, BlockPos at, ServerPlayer fp, String what, boolean guardToo, Consumer<LivingEntity> fire) {
        clean(fp);
        Insurgent i = insurgent(lv, at);
        float h = i.getHealth();
        fire.accept(i);
        r.check(what + ": insurgent hit, not wanted", i.getHealth() < h && calm(fp), "health " + h + " -> " + i.getHealth() + ", stars " + Wanted.level(fp) + ", alarm " + Alarms.alertUntil(fp));
        i.discard();
        clean(fp);
        if (!guardToo) return;
        SecurityGuard g = guard(lv, at, null);
        fire.accept(g);
        r.check(what + ": a guard hit is a crime, and the text says why", Wanted.level(fp) > 0 && !Wanted.reason(fp).isEmpty(), Wanted.level(fp) + " " + Wanted.reason(fp));
        g.discard();
        clean(fp);
    }

    private static void weapons(Checks.Report r, ServerLevel lv, BlockPos at, ServerPlayer fp) throws Exception {
        fp.moveTo(at.getX() + 0.5, at.getY(), at.getZ() - 5.5, 0, 4);
        fp.setYHeadRot(0);
        for (GunType t : GunType.values()) {
            if (t == GunType.MINIGUN || t == GunType.GRENADE) continue;   // spins up first / throws the 40 mm grenade below
            ItemStack gun = new ItemStack(DefItems.GUNS.get(t).get());
            shot(r, lv, at, fp, "gun " + t.id, true, v -> {
                gun.set(Defense.MAG.get(), 5);
                fp.setItemInHand(InteractionHand.MAIN_HAND, gun);
                fp.getCooldowns().removeCooldown((GunItem) gun.getItem());
                Gunplay.fire(fp, gun, true);
            });
        }
        fp.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        shot(r, lv, at, fp, "fist or sword", true, v -> v.hurt(lv.damageSources().playerAttack(fp), 3));
        shot(r, lv, at, fp, "minigun, emplaced gun, suit gun (bullet damage)", true, v -> v.hurt(DamageTypes.bullet(lv, fp, fp), 3));
        shot(r, lv, at, fp, "tank shell, jet missile, emplaced rocket, mine blast (blast damage)", true, v -> v.hurt(lv.damageSources().explosion(null, fp), 3));
        shot(r, lv, at, fp, "hand grenade", true, v -> {
            FragGrenadeEntity g = new FragGrenadeEntity(lv, fp);
            g.setNoGravity(true); g.setPos(v.getX() + 1, v.getY() + 0.5, v.getZ()); g.setDeltaMovement(Vec3.ZERO);
            for (int k = 0; k < 200 && !g.isRemoved(); k++) g.tick();
        });
        shot(r, lv, at, fp, "40 mm grenade", true, v -> {
            Grenade40Entity g = new Grenade40Entity(lv, fp);
            g.setPos(v.getX(), v.getY() + 1, v.getZ() - 3); g.setDeltaMovement(0, 0, 1);
            for (int k = 0; k < 60 && !g.isRemoved(); k++) g.tick();
        });
        shot(r, lv, at, fp, "rocket launcher", false, v -> {
            RpgRocketEntity k = new RpgRocketEntity(Defense.RPG_ROCKET.get(), lv);
            k.launch(new Vec3(v.getX(), v.getY() + 1, v.getZ() - 4), new Vec3(0, 0, 1), fp.getUUID());
            for (int n = 0; n < 60 && !k.isRemoved(); n++) k.tick();
        });
        VehicleBase truck = Vehicles.PICKUP.get().create(lv);
        truck.setPos(at.getX() + 0.5, at.getY(), at.getZ() - 8);
        var ray = VehicleBase.class.getDeclaredMethod("hitscan", Vec3.class, Vec3.class, double.class, float.class, Player.class, float.class);
        ray.setAccessible(true);
        shot(r, lv, at, fp, "vehicle gun", true, v -> { try { ray.invoke(truck, v.position().add(0, 1, -4), new Vec3(0, 0, 1), 20.0, 4f, fp, 1f); } catch (ReflectiveOperationException e) { throw new RuntimeException(e); } });
        SentryBE be = new SentryBE(at.offset(5, 0, 0), Sentry.RIFLE.get().defaultBlockState());
        be.setLevel(lv);
        var hit = SentryBE.class.getDeclaredMethod("damage", ServerLevel.class, Entity.class, float.class, ServerPlayer.class, int.class);
        hit.setAccessible(true);
        shot(r, lv, at, fp, "his sentry", true, v -> { try { hit.invoke(be, lv, v, 4f, fp, 0); } catch (ReflectiveOperationException e) { throw new RuntimeException(e); } });
        SecurityGuard mine = guard(lv, at.offset(0, 0, -5), fp.getUUID());
        shot(r, lv, at, fp, "his hired guard", false, v -> { for (int k = 0; k < 20 && v.getHealth() >= v.getMaxHealth(); k++) mine.shoot(v); });
        mine.discard();
    }

    private static void drone(Checks.Report r, ServerLevel lv, BlockPos at, ServerPlayer fp) {
        Consumer<LivingEntity> fpv = v -> {
            DroneEntity d = Drones.DRONE.get().create(lv);
            d.setup(DroneType.FPV, fp, 100f);
            d.setPos(v.getX(), v.getY() + 1, v.getZ() - 1.2);
            lv.addFreshEntity(d);
            d.detonate();
        };
        shot(r, lv, at, fp, "FPV drone", true, fpv);
        blast(r, lv, at, fp, fpv, "a rail bandit", false, () -> place(lv, Rail.BANDIT.get().create(lv), at.offset(1, 0, 0)));
        blast(r, lv, at, fp, fpv, "his own hired guard", false, () -> guard(lv, at.offset(1, 0, 0), fp.getUUID()));
        blast(r, lv, at, fp, fpv, "a villager", true, () -> place(lv, EntityType.VILLAGER.create(lv), at.offset(1, 0, 0)));
        blast(r, lv, at, fp, fpv, "a shop clerk", true, () -> Hooks.spawnNpc.spawn(lv, at.offset(1, 0, 0), "realty", "clerk"));
        blast(r, lv, at, fp, fpv, "a police officer in armour, who lives", false, () -> PoliceOfficer.spawn(lv, at.getX() + 1.5, at.getY(), at.getZ() + 0.5, PoliceOfficer.SWAT));
    }
    private static void strayDrone(Checks.Report r, ServerLevel lv, BlockPos at, ServerPlayer fp, boolean fight) {
        clean(fp);
        Insurgent i = insurgent(lv, at);
        SecurityGuard g = guard(lv, at.offset(2, 0, 0), null);
        if (fight) i.provoke(fp);
        DroneEntity d = Drones.DRONE.get().create(lv);
        d.setup(DroneType.FPV, fp, 100f);
        d.setPos(i.getX() - 1, i.getY() + 1, i.getZ());
        lv.addFreshEntity(d);
        d.detonate();
        r.check("FPV drone on insurgents (" + (fight ? "already fighting" : "his strike starts the fight") + "), a guard caught in it but alive: only a warning", g.isAlive() && calm(fp), "stars " + Wanted.level(fp) + ", guard " + g.getHealth());
        g.discard();
        SecurityGuard dead = guard(lv, at.offset(2, 0, 0), null);
        dead.setHealth(0.5f);
        DroneEntity k = Drones.DRONE.get().create(lv);
        k.setup(DroneType.FPV, fp, 100f);
        k.setPos(at.getX() + 1.5, at.getY() + 1, at.getZ() + 0.5);
        lv.addFreshEntity(k);
        k.detonate();
        r.check("FPV drone in that fight kills a guard: a crime", !dead.isAlive() && Wanted.level(fp) >= 2, "stars " + Wanted.level(fp));
        i.discard(); dead.discard(); clean(fp);
    }
    private static void blast(Checks.Report r, ServerLevel lv, BlockPos at, ServerPlayer fp, Consumer<LivingEntity> fpv, String who, boolean crime, java.util.function.Supplier<Entity> other) {
        clean(fp);
        Insurgent i = insurgent(lv, at);
        Entity o = other.get();
        fpv.accept(i);
        r.check("FPV drone on an insurgent beside " + who + ": " + (crime ? "a crime" : "not wanted"), o != null && (crime ? Wanted.level(fp) > 0 : calm(fp)), "stars " + Wanted.level(fp));
        i.discard();
        if (o != null) o.discard();
        clean(fp);
    }

    private static void trucks(Checks.Report r, ServerLevel lv, BlockPos p, ServerPlayer fp) {
        for (String f : new String[]{"syndicate", Insurgent.DUST, "verdant", "ironclad"}) {
            clean(fp);
            Entity e = Hooks.spawnVehicle.spawn(lv, p.offset(3, 0, 3), "pickup_truck", f, false);
            if (e instanceof VehicleBase v) v.devHotwire(fp);
            boolean army = f.equals("verdant") || f.equals("ironclad");
            r.check("taking a truck of " + f + (army ? ": a crime" : ": not wanted"), e instanceof VehicleBase && (army ? Wanted.level(fp) > 0 : calm(fp)), "stars " + Wanted.level(fp));
            if (army) r.check("the text names whose truck of " + f + " it is", Wanted.reason(fp).contains(f.equals("ironclad") ? "Ironclad Security vehicle" : "army vehicle"), Wanted.reason(fp));
            if (e != null) e.discard();
        }
        clean(fp);
    }

    /** The cash crate in a syndicate hideout (not registered as a gang site yet) is free to take, any other locked crate is not. */
    private static void crates(Checks.Report r, ServerLevel lv, BlockPos p, ServerPlayer fp) {
        var cd = net.indcomplex.crime.CrimeData.get(lv.getServer());
        var house = new net.indcomplex.crime.CrimeData.Shop();
        house.type = "syndicate"; house.front = p.offset(-6, 0, 13).asLong();   // crate at 16,5 and front at 10,18 in Shops.syndicate
        for (boolean crooks : new boolean[]{true, false}) {
            clean(fp);
            if (crooks) cd.shops.add(house);
            lv.setBlock(p, SecBlocks.SECURED_CRATE.get().defaultBlockState().setValue(SecuredCrateBlock.KIND, Loot.CrateKind.CASH), 3);
            SecuredCrateBlock.cutOpen(lv, p, fp);
            boolean open = lv.getBlockState(p).getValue(SecuredCrateBlock.OPEN);
            r.check("cutting " + (crooks ? "the cash crate of a syndicate hideout: not wanted, no alarm" : "any other locked crate: 2 stars"), open && (crooks ? calm(fp) : Wanted.level(fp) >= 2), "open " + open + ", stars " + Wanted.level(fp));
            cd.shops.remove(house);
            lv.removeBlock(p, false);
        }
        clean(fp);
    }

    /** Real crimes beside insurgents. */
    private static void crimes(Checks.Report r, ServerLevel lv, BlockPos p, ServerPlayer fp) {
        Insurgent i = insurgent(lv, p.offset(5, 0, 0));
        SecurityGuard g = guard(lv, p, null);
        g.hurt(lv.damageSources().playerAttack(fp), 1);
        r.check("a guard hit while an insurgent only stands near: a crime", Wanted.level(fp) > 0);
        clean(fp);
        PoliceOfficer c = PoliceOfficer.spawn(lv, p.getX() + .5, p.getY(), p.getZ() - 1.5, PoliceOfficer.PATROL);
        c.hurt(lv.damageSources().playerAttack(fp), 1);
        r.check("police hit while an insurgent only stands near: 2 stars", Wanted.level(fp) >= 2);
        clean(fp);
        i.provoke(fp);
        SecurityGuard dead = guard(lv, p.offset(0, 0, 2), null);
        dead.hurt(lv.damageSources().playerAttack(fp), 10000);
        r.check("a guard killed in a fight with insurgents: 2 stars", !dead.isAlive() && Wanted.level(fp) >= 2, Wanted.level(fp));
        clean(fp);
        c.invulnerableTime = 0;
        c.hurt(lv.damageSources().playerAttack(fp), 10000);
        r.check("police killed in a fight with insurgents: 4 stars", !c.isAlive() && Wanted.level(fp) >= 4, Wanted.level(fp));
        clean(fp);
        Entity n = Hooks.spawnNpc.spawn(lv, p.offset(-2, 0, 0), net.indcomplex.casino.CasinoCrime.COMPANY, "dealer");   // shop clerks cannot be hurt, casino staff can
        if (n != null) n.hurt(lv.damageSources().playerAttack(fp), 1);
        r.check("a casino dealer hit in a fight with insurgents: a crime", n != null && Wanted.level(fp) > 0);
        clean(fp);
    }
}
