/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Hooks;
import net.indcomplex.defense.DefConfig;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.ArrayList;
import java.util.List;

/** "indc check shipmissile": on a plate high in the air, away from the spawn; everything is taken away again. */
final class ShipMissileCheck {
    private ShipMissileCheck() {}
    private static final int L = 80, W = 26;

    static void run(Checks.Report r) {
        ServerLevel lv = r.server.overworld();
        BlockPos s = lv.getSharedSpawnPos(), at = new BlockPos((s.getX() & ~15) + 1208, lv.getMaxBuildHeight() - 50, (s.getZ() & ~15) + 8);
        List<ChunkPos> forced = new ArrayList<>();
        for (int x = (at.getX() - L) >> 4; x <= (at.getX() + L) >> 4; x++) for (int z = (at.getZ() - W) >> 4; z <= (at.getZ() + W) >> 4; z++)
            if (lv.setChunkForced(x, z, true)) forced.add(new ChunkPos(x, z));
        r.after(60, () -> {
            List<BlockPos> put = new ArrayList<>();
            boolean air = true;
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-L, 0, -W), at.offset(L, 3, W))) if (!lv.getBlockState(p).isAir()) { air = false; break; }
            try {
                if (!r.check("the test place is free", air)) return;
                for (BlockPos p : BlockPos.betweenClosed(at.offset(-L, 0, -W), at.offset(L, 1, W))) { lv.setBlock(p, Blocks.STONE.defaultBlockState(), 2 | 16); put.add(p.immutable()); }
                new Test(r, lv, at.above(2)).all();
            } catch (Throwable t) {
                net.indcomplex.IndComplex.LOG.error("shipmissile check", t);
                r.check("no error", false, t);
            } finally {
                for (BlockPos p : put) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
                for (ChunkPos c : forced) lv.setChunkForced(c.x, c.z, false);
                r.done();
            }
        });
    }

    private record Test(Checks.Report r, ServerLevel lv, BlockPos at, List<net.minecraft.world.entity.Entity> made) {
        Test(Checks.Report r, ServerLevel lv, BlockPos at) { this(r, lv, at, new ArrayList<>()); }

        WarShip ship(WarClass c, String faction, int dx) {
            WarShip s = (c.player() ? Naval.GUNBOAT.get() : Naval.WARSHIP.get()).create(lv);
            if (!c.player()) s.init(c, faction);
            s.moveTo(at.getX() + dx, at.getY(), at.getZ() + 0.5, 0, 0);
            lv.addFreshEntity(s);
            made.add(s);
            return s;
        }
        /** ticks it takes until the missile is gone */
        int fly(ShipMissileEntity m) { int n = 0; while (!m.isRemoved() && n < ShipMissileEntity.LIFE + 5) { m.tick(); n++; } return n; }
        void clear() { for (var e : made) e.discard(); made.clear(); }

        void all() {
            var who = new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes("shipmissile-check".getBytes()), "shipmissile");
            // not a FakePlayer: those cannot ride
            ServerPlayer p = new ServerPlayer(r.server, lv, who, net.minecraft.server.level.ClientInformation.createDefault());
            p.connection = FakePlayerFactory.get(lv, who).connection;
            p.moveTo(at.getX(), at.getY() + 1, at.getZ());
            long tac = net.indcomplex.economy.Prices.base("indcomplex:tactical_missile"), anti = net.indcomplex.economy.Prices.base("indcomplex:anti_ship_missile");
            r.check("price: above the tactical missile, below three of them (" + tac + ", " + anti + ")", anti > tac && anti < tac * 3);
            p.getInventory().clearContent();
            boolean pairs = NavalWar.testPairs.add("chk_a|chk_b");
            ShipMissiles.closeInOff = true;
            try { war(); crew(p); jet(p); ground(p); }
            finally {
                ShipMissiles.closeInOff = false;
                if (pairs) NavalWar.testPairs.remove("chk_a|chk_b");
                p.stopRiding(); p.getInventory().clearContent();
                clear();
            }
        }

        void war() {
            for (WarClass c : new WarClass[]{WarClass.DESTROYER, WarClass.FRIGATE, WarClass.CORVETTE}) {
                WarShip a = ship(c, "chk_a", -62), b = ship(WarClass.DESTROYER, "chk_b", 62), n = ship(WarClass.CORVETTE, "chk_n", 0);
                n.setPos(n.getX(), n.getY(), n.getZ() + 14);
                int had = a.missiles(); float hp = b.health();
                r.check(c.id + ": has missiles on board", had > 0 && had <= ShipMissiles.tubes(c), had);
                a.missileCd = 0;
                ShipMissiles.npc(a, b, 124);
                var m = last(a);
                if (r.check(c.id + ": launches at an enemy ship", m != null)) {
                    r.check(c.id + ": one missile used, then a long reload", a.missiles() == had - 1 && a.missileCd >= 800, a.missiles() + " " + a.missileCd);
                    ShipMissiles.npc(a, b, 124);
                    r.check(c.id + ": no second one during the reload", a.missiles() == had - 1);
                    int t = fly(m);
                    r.check(c.id + ": hits hard and does not sink it at once", b.health() < hp - 80 && !b.sinking(), hp + " -> " + b.health() + " after " + t + " ticks, last at " + m.position().subtract(Vec3.atLowerCornerOf(at)));
                    r.check(c.id + ": firing ship and neutral ship not hit", a.health() == a.maxHealth() && n.health() == n.maxHealth(), a.health() + " " + n.health());
                }
                clear();
            }
            WarShip a = ship(WarClass.DESTROYER, "chk_a", -62), b = ship(WarClass.DESTROYER, "chk_b", 62), own = ship(WarClass.CORVETTE, "chk_a", 0);
            var m = ShipMissiles.fire(a, b, null);
            m.tick();
            r.check("a ship of the own side is no target", !m.enemy(own) && !m.enemy(a) && m.enemy(b));
            b.discard();
            fly(m);
            r.check("target gone: the missile ends by itself, nobody is hit", m.isRemoved() && own.health() == own.maxHealth() && a.health() == a.maxHealth());
            clear();
            a = ship(WarClass.DESTROYER, "chk_a", -30); b = ship(WarClass.DESTROYER, "chk_b", 30);
            ShipMissiles.closeInOff = false;
            // ten missiles: each one falls in the end, and not all of them to the very first burst (one alone may be a lucky hit)
            int down = 0, shots = 0;
            for (int i = 0; i < 10; i++) {
                m = ShipMissiles.fire(lv, a.position().add(0, 20, 0), new Vec3(0, 1, 0), "chk_a", null, a, b);   // not from its racks: they stay full for the next point
                if (m == null) continue;
                m.setPos(b.position().add(-30, 6, 0));
                for (int k = 0; k < 2000 && !m.isRemoved(); k++) { ShipMissiles.closeIn(lv, b, m); shots++; }
                if (m.isRemoved()) down++;
                m.discard();
            }
            ShipMissiles.closeInOff = true;
            r.check("close-in guns can shoot one down, not every time", down == 10 && shots > down, down + " of 10 with " + shots + " bursts");
            List<ShipMissileEntity> many = new ArrayList<>();
            for (int i = 0; i < ShipMissiles.MAX_LIVE + 6; i++) { var x = ShipMissiles.fire(lv, a.position().add(0, 20, 0), new Vec3(0, 1, 0), "chk_a", null, a, b); if (x != null) many.add(x); }
            r.check("never more than " + ShipMissiles.MAX_LIVE + " in the air", many.size() == ShipMissiles.MAX_LIVE, many.size());
            many.forEach(net.minecraft.world.entity.Entity::discard);
            r.check("nobody near the way: no launch, and it says so", "path".equals(ShipMissiles.why(lv, a.position().add(4000, 20, 0), b))
                    && ShipMissiles.fire(lv, a.position().add(4000, 20, 0), new Vec3(0, 1, 0), "chk_a", null, a, b) == null);
            m = ShipMissiles.fire(a, b, null);
            if (r.check("a missile for the next point", m != null)) {
                m.setPos(m.position().add(4000, 0, 0));
                ShipMissiles.live(lv);
                r.check("a missile standing still in a part of the world that does not run is taken away", m.isRemoved());
            }
            clear();
        }

        ShipMissileEntity last(WarShip from) {
            for (var e : lv.getEntitiesOfClass(ShipMissileEntity.class, from.getBoundingBox().inflate(60))) if (from.getUUID().equals(e.fromShip) && !e.isRemoved()) return e;
            return null;
        }

        void crew(ServerPlayer p) {
            WarShip g = ship(WarClass.GUNBOAT, "player", -62), b = ship(WarClass.FRIGATE, "chk_b", 50), friend = ship(WarClass.GUNBOAT, "player", 0);
            friend.setPos(friend.getX(), friend.getY(), friend.getZ() + 16);
            friend.setYRot(90);
            var item = Naval.ANTI_SHIP_MISSILE.get();
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item, 2));
            g.interact(p, InteractionHand.MAIN_HAND);
            r.check("gunboat: a right-click loads one from the hand", g.missiles() == 1 && p.getInventory().countItem(item) == 1, g.missiles());
            p.startRiding(g, true);
            r.check("gunboat: the player is at the wheel", ShipMissiles.operator(g, p));
            look(p, b);
            g.missileCd = 0; ShipMissiles.key(g, p);
            r.check("gunboat: the first press locks the ship in view", g.lockId() == b.getId() && g.missiles() == 1, g.lockId());
            ShipMissiles.key(g, p);
            r.check("gunboat: not both on one key press", g.missiles() == 1);
            g.missileCd = 0; ShipMissiles.key(g, p);
            var m = last(g);
            float hp = b.health(), dmg = Math.min(net.indcomplex.core.Dmg.gun(ShipMissileEntity.DAMAGE, true), b.maxHealth() * 0.6f);
            if (r.check("gunboat: the second press fires, one missile used", m != null && g.missiles() == 0 && g.missileCd > 0)) {
                fly(m);
                r.check("gunboat: hit and damage", Math.abs(hp - b.health() - dmg) < 1, hp + " -> " + b.health());
                r.check("gunboat: another player's boat is not hit", friend.health() == friend.maxHealth() && !m.enemy(friend));
            }
            g.missileCd = 0; ShipMissiles.key(g, p);
            r.check("gunboat: empty tubes load from the bag and take time", g.missiles() == 1 && p.getInventory().countItem(item) == 0 && g.missileCd == ShipMissiles.LOAD_TICKS, g.missiles());
            g.missileCd = 0; b.discard(); g.setLock(-1); look(p, friend); ShipMissiles.key(g, p); g.missileCd = 0; ShipMissiles.key(g, p);
            r.check("gunboat: no lock on a player's boat, nothing fired", g.lockId() == -1 && g.missiles() == 1);
            p.stopRiding();
            CompoundTag t = g.saveWithoutId(new CompoundTag());
            WarShip two = Naval.GUNBOAT.get().create(lv); two.load(t);
            t.remove("ShipMissiles");
            WarShip old = Naval.GUNBOAT.get().create(lv); old.load(t);
            r.check("gunboat: saved and loaded, also from a save without missiles", two.missiles() == 1 && old.missiles() == 0 && old.health() == g.health(), two.missiles() + " " + old.missiles());
            clear();
        }
        void look(ServerPlayer p, WarShip s) { p.lookAt(EntityAnchorArgument.Anchor.EYES, s.position().add(0, s.cls().deck + 2, 0)); }

        void jet(ServerPlayer p) {
            var j = net.indcomplex.vehicles.Vehicles.JET.get().create(lv);
            j.moveTo(at.getX() - 60, at.getY() + 14, at.getZ() + 0.5, -90, 0);
            lv.addFreshEntity(j); made.add(j);
            WarShip b = ship(WarClass.FRIGATE, "chk_b", 50);
            var item = Naval.ANTI_SHIP_MISSILE.get();
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item, 1));
            j.interactAt(p, new Vec3(0, 1, 0), InteractionHand.MAIN_HAND);
            int normal = j.missiles();
            r.check("jet: takes one on its rails", j.shipMissiles() == 1 && p.getInventory().countItem(item) == 0, j.shipMissiles());
            CompoundTag t = j.saveWithoutId(new CompoundTag());
            var two = net.indcomplex.vehicles.Vehicles.JET.get().create(lv); two.load(t);
            r.check("jet: saved and loaded", two.shipMissiles() == 1 && two.missiles() == normal);
            j.launchMissile(p);
            float hp = b.health();
            var l = lv.getEntitiesOfClass(ShipMissileEntity.class, j.getBoundingBox().inflate(20), e -> !e.isRemoved());
            if (r.check("jet: fires it at the ship ahead, the normal missiles stay", l.size() == 1 && j.shipMissiles() == 0 && j.missiles() == normal, l.size() + " " + j.missiles())) {
                int n = fly(l.get(0));
                r.check("jet: hits", b.health() < hp - 80, hp + " -> " + b.health() + " " + n);
            }
            clear();
        }

        void ground(ServerPlayer p) {
            BlockPos a = at.offset(-20, 0, 0), b = at.offset(20, 0, 0);
            PropertyData pd = PropertyData.get(lv);
            Claim c = new Claim(Claim.Kind.DEED, -77);
            c.x0 = a.getX() - 6; c.x1 = a.getX() + 6; c.z0 = a.getZ() - 6; c.z1 = a.getZ() + 6; c.y0 = a.getY() - 4; c.y1 = a.getY() + 20;
            c.owner = new java.util.UUID(7, 7); c.ownerName = "check";
            pd.deeds.add(0, c);
            try {
                int before = stone(a);
                var stand = new net.minecraft.world.entity.decoration.ArmorStand(lv, a.getX() + 1.5, a.getY(), a.getZ() + 0.5);
                lv.addFreshEntity(stand); made.add(stand);
                hit(a, p.getUUID()); hit(a, null);
                r.check("owned land: an armour stand stays", stand.isAlive());
                r.check("owned land: no block is changed", before > 100 && stone(a) == before, before + " -> " + stone(a));
            } finally { pd.deeds.remove(c); }
            boolean breaks = DefConfig.MISSILE_BLOCK_DAMAGE.get() && !Hooks.protectedArea.is(lv, b);
            int before = stone(b);
            hit(b, p.getUUID());
            r.check("free land: same rule as the tactical missile (breaks blocks: " + breaks + ")", breaks == stone(b) < before, before + " -> " + stone(b));
            for (var e : lv.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at).inflate(L, 60, W))) e.discard();
            WarShip s = ship(WarClass.FRIGATE, "chk_b", 20);
            r.check("launcher: finds the warship near the X / Z", ShipMissiles.near(lv, b.getX() + 8, b.getZ()) == s && ShipMissiles.near(lv, at.getX() - 76, b.getZ()) == null);
            var m = ShipMissiles.fire(lv, Vec3.atBottomCenterOf(at.offset(-70, 5, 0)), new Vec3(0, 1, 0), "player", p.getUUID(), null, s);
            float hp = s.health();
            int n = fly(m);
            r.check("launcher: straight up, over and down onto the ship", s.health() < hp - 80, hp + " -> " + s.health() + " " + n);
            clear();
        }
        void hit(BlockPos a, java.util.UUID who) {
            ShipMissileEntity m = Naval.SHIP_MISSILE.get().create(lv);
            m.faction = who == null ? "chk_a" : "player"; m.shooter = who;
            m.land(lv, Vec3.atBottomCenterOf(a).add(0, 0.2, 0));
        }
        int stone(BlockPos a) { int n = 0; for (BlockPos q : BlockPos.betweenClosed(a.offset(-5, -2, -5), a.offset(5, 0, 5))) if (lv.getBlockState(q).is(Blocks.STONE)) n++; return n; }
    }
}
