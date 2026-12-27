/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import com.mojang.authlib.GameProfile;
import net.indcomplex.airdef.AirDefData.Rec;
import net.indcomplex.airdef.AirTypes.State;
import net.indcomplex.airdef.AirTypes.Unit;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.construct.Jobs;
import net.indcomplex.construct.RadarBuild;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.EconData;
import net.indcomplex.property.Claim;
import net.indcomplex.power.TownPower;
import net.indcomplex.property.PropertyData;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** /indc check radarstation: orders, builds, uses and takes down both forms on a plot far out. Removes everything it made. */
final class RadarStationCheck {
    private RadarStationCheck() {}
    private static final int X = 29000, Z = 26000, Y = 150, SIDE = 80;
    private static final long PURSE = 100_000_000;
    static void register() { Checks.add(RadarStation.LANE, r -> new Run(r).start()); }

    private static final class Run {
        final Checks.Report r; final ServerLevel ow; final PropertyData pd; final AirDefData d; final EconData ed; final ConstructData cd;
        final UUID id = UUID.nameUUIDFromBytes("radar-check".getBytes());
        final ServerPlayer p; final Claim land = new Claim(Claim.Kind.DEED, -4043);
        final String holder = "p:" + id;
        final List<BlockPos> cores = new ArrayList<>();
        Runnable lights = () -> {}; boolean over; String firm = "";

        Run(Checks.Report r) {
            this.r = r; ow = r.server.overworld(); pd = PropertyData.get(ow); d = AirDefData.get(r.server); ed = EconData.get(r.server); cd = ConstructData.get(ow);
            p = FakePlayerFactory.get(ow, new GameProfile(id, "RadarCheck"));
            land.x0 = X; land.z0 = Z; land.x1 = X + SIDE - 1; land.z1 = Z + SIDE - 1; land.owner = id; land.ownerName = "RadarCheck";
        }
        void force(boolean on) { for (int cx = (X - 32) >> 4; cx <= (X + SIDE + 32) >> 4; cx++) for (int cz = (Z - 32) >> 4; cz <= (Z + SIDE + 32) >> 4; cz++) ow.setChunkForced(cx, cz, on); }
        void ground(Block b) { for (BlockPos q : BlockPos.betweenClosed(X - 4, Y - 5, Z - 4, X + SIDE + 3, Y, Z + SIDE + 3)) if (!ow.getBlockState(q).is(b)) ow.setBlock(q, b.defaultBlockState(), 2 | 16); }
        int wipe() { int n = 0; for (BlockPos q : BlockPos.betweenClosed(X - 4, Y + 1, Z - 4, X + SIDE + 3, Y + 36, Z + SIDE + 3)) if (!ow.getBlockState(q).isAir()) { n++; ow.setBlock(q, Blocks.AIR.defaultBlockState(), 2 | 16); } return n; }
        int count(Block b) { int n = 0; for (BlockPos q : BlockPos.betweenClosed(X, Y + 1, Z, X + SIDE - 1, Y + 34, Z + SIDE - 1)) if (ow.getBlockState(q).is(b)) n++; return n; }
        void next(int ticks, Runnable run) {
            r.after(ticks, () -> {
                if (over) return;
                try { run.run(); } catch (Throwable ex) { net.indcomplex.IndComplex.LOG.error("[radarstation check]", ex); r.check("the check ran without an error", false, ex); finish(); }
            });
        }
        Jobs.Result order(RadarForm f, int rot, int x, int z) { return Jobs.order(p, firm, f.piece(), 0, 0, rot, x, z, false, false); }

        void start() {
            r.limit(2400);
            force(true); ground(Blocks.DIRT); wipe();
            pd.deeds.add(land);
            ed.add(id, PURSE - ed.balance(id), "check", 0);
            for (Catalogue.Firm f : Catalogue.firms()) if (f.facilities()) { firm = f.id(); break; }
            next(40, this::orders);
        }

        // -------------------------------------------------------------- ordering and money
        void orders() {
            for (RadarForm f : RadarForm.values()) {
                RadarForm.Data t = f.data();
                r.check(f.id + ": shape, courses and furniture load", t.cells.size() > 3000 && t.bands.length == 4 && t.tops.stream().noneMatch(List::isEmpty) && t.furniture.size() > 10, t.cells.size() + " wall cells, " + t.furniture.size() + " pieces");
                Catalogue.Piece piece = Catalogue.piece(f.piece());
                if (!r.check(f.id + ": on the Builders list for more than 5 million", piece != null && Catalogue.price(Catalogue.firm(firm), piece, 0) >= 5_000_000, piece == null ? "" : Jobs.money(Catalogue.price(Catalogue.firm(firm), piece, 0)))) { finish(); return; }
            }
            var res = order(RadarForm.PYRAMID, 0, X + 10, Z + 40);
            r.check("half on somebody else's land: refused, nothing paid", res.error() != null && ed.balance(id) == PURSE, res.error());
            RadarStation.testOff = true;
            res = order(RadarForm.PYRAMID, 0, X + 40, Z + 40);
            r.check("switched off: refused, nothing paid", RadarStation.OFF_TEXT.equals(res.error()) && ed.balance(id) == PURSE, res.error());
            RadarStation.testOff = false;
            res = order(RadarForm.PYRAMID, 0, X + 40, Z + 40);
            if (!r.check("ordered on own land, paid once", res.error() == null && ed.balance(id) == PURSE - res.price(), res.error())) { finish(); return; }
            // something is put where the wall comes: the crew waits, then gives everything back
            ConstructData.Site s = res.site();
            BlockPos in = null;
            for (int i = 0; i < s.pos.size(); i++) if (s.state.get(i).is(RadarStation.SHELL.get()) && s.pos.get(i).getY() == Y + 3) in = s.pos.get(i);
            BlockPos chest = in;
            ow.setBlock(chest, Blocks.CHEST.defaultBlockState(), 2);
            RadarBuild.rush(ow, s, false);
            next(5, () -> {
                r.check("a chest in the wall: the job waits and is not finished", cd.sites.get(s.id) == s && !s.done && ow.getBlockState(chest).is(Blocks.CHEST));
                RadarBuild.rush(ow, s, true);
                next(5, () -> {
                    r.check("not finished in time: the job is gone and all the money is back", !cd.sites.containsKey(s.id) && ed.balance(id) == PURSE, ed.balance(id));
                    r.check("the loan takes its part of that refund first, no cash from credit", net.indcomplex.prog3.Loans.share(RadarBuild.REASON + ": radar station not finished") == 100);
                    ow.removeBlock(chest, false);
                    int left = wipe();
                    r.check("and nothing of it is left over", left <= 30, left + " blocks");   // scaffolding feet at most
                    r.check("no radar is on record", d.units.values().stream().noneMatch(u -> u.holder.equals(holder)));
                    blockedCancel(chest);
                });
            });
        }
        /** the owner does not wait: Cancel while something stands in the wall */
        void blockedCancel(BlockPos chest) {
            ground(Blocks.DIRT);
            var res = order(RadarForm.PYRAMID, 0, X + 40, Z + 40);
            if (!r.check("ordered again", res.error() == null, res.error())) { finish(); return; }
            ow.setBlock(chest, Blocks.CHEST.defaultBlockState(), 2);
            RadarBuild.rush(ow, res.site(), false);
            next(5, () -> {
                r.check("Cancel while the crew waits: all the money is back", !res.site().done && Jobs.cancel(p, res.site().id).price() == res.price() && ed.balance(id) == PURSE, ed.balance(id));
                r.check("the chest is still there", ow.getBlockState(chest).is(Blocks.CHEST));
                ow.removeBlock(chest, false);
                int left = wipe();
                r.check("and nothing else is left over", left <= 30, left + " blocks");
                ground(Blocks.DIRT);
                stopped();
            });
        }
        void stopped() {
            var res = order(RadarForm.ONEFACE, 1, X + 40, Z + 40);
            if (!r.check("the other form can be ordered, turned", res.error() == null, res.error())) { finish(); return; }
            next(60, () -> {
                long back = Jobs.cancel(p, res.site().id).price();
                r.check("stopped by the owner: 90 % of the price back, no wall stays", back == Math.round(res.price() * 0.9) && ed.balance(id) == PURSE - res.price() + back && count(RadarStation.SHELL.get()) == 0 && count(RadarStation.CORE.get()) == 0,
                        back + " of " + res.price() + ", walls " + count(RadarStation.SHELL.get()));
                ed.add(id, PURSE - ed.balance(id), "check", 0);
                int left = wipe();
                r.check("and the site is empty", left <= 30, left + " blocks");
                ground(Blocks.DIRT);
                build(RadarForm.PYRAMID, 0, () -> build(RadarForm.ONEFACE, 1, this::finish));
            });
        }

        // -------------------------------------------------------------- a finished one
        void build(RadarForm f, int rot, Runnable then) {
            var res = order(f, rot, X + 40, Z + 40);
            if (!r.check(f.id + ": ordered", res.error() == null, res.error())) { finish(); return; }
            RadarBuild.rush(ow, res.site(), false);
            next(5, () -> {
                BlockPos core = null;
                for (BlockPos q : res.site().pos) if (ow.getBlockState(q).is(RadarStation.CORE.get())) core = q;
                if (!r.check(f.id + ": finished, the radar stands", res.site().done && core != null)) { finish(); return; }
                BlockPos at = core;
                cores.add(at);
                int st = 0, stations = count(AirDefBlocks.STATION.get()), walls = count(RadarStation.SHELL.get());
                for (RadarForm.Furniture x : f.data().furniture) if (x.block().equals(AirDef.STATION)) st++;
                r.check(f.id + ": every wall cell and the operations room are there", walls == f.data().cells.size() && stations == st && count(AirDefBlocks.WALL.get()) == 1, walls + " walls, " + stations + " stations");
                slope(f, at, ow.getBlockState(at).getValue(AirBigBlock.FACING));
                next(45, () -> use(f, at, then));
            });
        }
        /** Shots from outside straight at the leaning wall: where they stop is the drawn plane. */
        void slope(RadarForm f, BlockPos core, Direction look) {
            double worst = 0, k = Math.tan(Math.toRadians(20)); int n = 0; String where = "";
            for (double y = 4.6; y < 26; y += 0.7) for (double x = -0.6; x <= 0.7; x += 0.4) {
                double z = f == RadarForm.PYRAMID ? 19 - 0.33 * y : y < 7 ? 23.5 : 22.5 + 7 * k - k * y;
                Vec3 a = f.world(core, look, x, y, 29), b = f.world(core, look, x, y, 0);
                var hit = ow.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
                double off = hit.getType() == HitResult.Type.MISS ? 99 : Math.abs(hit.getLocation().distanceTo(a) - (29 - z));
                if (off > worst) { worst = off; where = " at height " + y; }
                n++;
            }
            r.check(f.id + ": what you bump into follows the drawn slope within 0.35 block (" + n + " places)", worst <= 0.35, worst + where);
            Vec3 in = f.world(core, look, f == RadarForm.PYRAMID ? 0 : 11, 0.05, f == RadarForm.PYRAMID ? 20 : 11);
            Vec3 way = f == RadarForm.PYRAMID ? f.world(core, look, 0, 0.05, 15) : f.world(core, look, 9, 0.05, 11);
            boolean free = true;
            for (double t = 0; t <= 1; t += 0.05) {
                Vec3 q = in.lerp(way, t);
                AABB body = new AABB(q.x - 0.3, q.y, q.z - 0.3, q.x + 0.3, q.y + 1.8, q.z + 0.3);
                for (BlockPos c : BlockPos.betweenClosed(BlockPos.containing(body.minX, body.minY, body.minZ), BlockPos.containing(body.maxX, body.maxY, body.maxZ)))
                    if (ow.getBlockState(c).is(RadarStation.SHELL.get())) for (AABB box : ow.getBlockState(c).getCollisionShape(ow, c).toAabbs()) if (box.move(c).intersects(body)) free = false;
            }
            r.check(f.id + ": a person fits through the door in the wall", free);
        }
        Rec rec(BlockPos p) { return d.units.get(p.asLong()); }
        State now(BlockPos at) { AirDefServer.live(rec(at)).powerAt = Long.MIN_VALUE; AirDefServer.refresh(ow, d, rec(at)); return rec(at).state; }
        boolean sees(RadarForm f, BlockPos at, double dist, double angle) {
            Direction look = ow.getBlockState(at).getValue(AirBigBlock.FACING);
            Vec3 eye = AirDefServer.live(rec(at)).eye(rec(at));
            Vec3 t = f.world(at, look, Math.sin(Math.toRadians(angle)) * dist, 0, Math.cos(Math.toRadians(angle)) * dist), zero = f.world(at, look, 0, 0, 0);
            net.minecraft.world.entity.Entity e = new net.minecraft.world.entity.item.PrimedTnt(ow, eye.x + t.x - zero.x, eye.y + 40, eye.z + t.z - zero.z, null);
            return AirContacts.reaches(rec(at), e);
        }
        void use(RadarForm f, BlockPos at, Runnable then) {
            Rec u = rec(at);
            if (!r.check(f.id + ": it is in the network of the owner", u != null && u.unit == Unit.STATION && u.holder.equals(holder), u)) { finish(); return; }
            RadarStation.testCrew = null;
            r.check(f.id + ": with power but no operator it does not look", now(at) == State.NO_CREW && !AirContacts.looks(u) && AirDefServer.refusal(u).contains("hire"), u.state);
            Boolean was = RadarStation.testCrew; RadarStation.testCrew = null; RadarStation.testNoCrews = true;
            r.check(f.id + ": with crews switched off on the server it works without an operator", now(at) == State.READY, now(at));
            RadarStation.testCrew = was; RadarStation.testNoCrews = false;
            RadarStation.testCrew = true;
            r.check(f.id + ": with an operator it works", now(at) == State.READY && AirContacts.looks(u), u.state);
            boolean two = f == RadarForm.PYRAMID;
            r.check(f.id + ": sees 1500 blocks, not 1700", sees(f, at, 1500, 0) && sees(f, at, 1500, two ? 115 : 55) && !sees(f, at, 1700, 0));
            r.check(f.id + ": only inside its " + 2 * u.half + " degrees", u.half == (two ? 120 : 60) && !sees(f, at, 500, two ? 125 : 65) && !sees(f, at, 500, 180) && sees(f, at, 500, two ? -115 : -55));
            AirTypes.View v = AirDefServer.units(r.server, holder).get(0), w = AirTypes.View.load(v.save());
            r.check(f.id + ": the screens get its range and its slice", w.unit() == Unit.STATION && w.half() == u.half && AirMap.reach(w) == RadarStation.RANGE);
            Rec b = new Rec(); b.unit = Unit.BATTERY; b.holder = holder; b.pos = at.offset(500, 0, 0).asLong();
            r.check(f.id + ": a battery 500 blocks away can follow it, one at 700 not", AirDefServer.fits(b, u) && !AirDefServer.fits(far(b, at), u));
            u.off = true;
            r.check(f.id + ": switched off at a station", now(at) == State.OFF && !AirContacts.looks(u));
            AirDefData back = AirDefData.load(d.save(new net.minecraft.nbt.CompoundTag(), ow.registryAccess()), ow.registryAccess());
            Rec s = back.units.get(at.asLong());
            r.check(f.id + ": saved and loaded: kind, owner, slice and switch", s != null && s.unit == Unit.STATION && s.holder.equals(holder) && s.half == u.half && s.off && s.facing == u.facing);
            var be = ow.getBlockEntity(at);
            var tag = be.saveWithFullMetadata(ow.registryAccess());
            var copy = net.minecraft.world.level.block.entity.BlockEntity.loadStatic(at, ow.getBlockState(at), tag, ow.registryAccess());
            r.check(f.id + ": the building itself is saved whole", copy instanceof RadarStation.BE c && c.bands == 4);
            u.off = false;
            RadarStation.testOff = true;
            r.check(f.id + ": switched off on the server", now(at) == State.OFF && AirDefServer.refusal(u).equals(RadarStation.OFF_TEXT));
            RadarStation.testOff = false;
            lights = TownPower.cutForCheck(ow, at);
            r.check(f.id + ": without power it is blind", now(at) == State.NO_POWER && !AirContacts.looks(u), u.state);
            lights.run(); lights = () -> {};
            long t = ow.getGameTime();
            ServerPlayer other = FakePlayerFactory.get(ow, new GameProfile(UUID.nameUUIDFromBytes("radar-other".getBytes()), "RadarOther"));
            RadarStation.take(other, at, t); RadarStation.take(other, at, t + 5);
            boolean stays = ow.getBlockState(at).is(RadarStation.CORE.get());
            RadarStation.take(p, at, t);
            stays &= ow.getBlockState(at).is(RadarStation.CORE.get());
            RadarStation.take(p, at, t + 5);
            r.check(f.id + ": a stranger cannot take it down, the owner can, asked twice", stays && ow.getBlockState(at).isAir() && count(RadarStation.SHELL.get()) == 0 && rec(at) == null, count(RadarStation.SHELL.get()));
            cd.sites.values().removeIf(x -> x.owner.equals(id));
            ed.add(id, PURSE - ed.balance(id), "check", 0);
            wipe(); ground(Blocks.DIRT);
            next(10, then);
        }
        Rec far(Rec b, BlockPos at) { b.pos = at.offset(700, 0, 0).asLong(); return b; }

        void finish() {
            if (over) return;
            over = true;
            RadarStation.testOff = false; RadarStation.testCrew = null;
            lights.run();
            for (ConstructData.Site s : List.copyOf(cd.sites.values())) if (s.owner.equals(id)) { if (!s.done) Jobs.cancel(p, s.id); cd.sites.remove(s.id); }
            for (BlockPos c : cores) ow.removeBlock(c, false);
            wipe(); ground(Blocks.AIR);
            for (ItemEntity e : ow.getEntitiesOfClass(ItemEntity.class, new AABB(X - 10, Y - 90, Z - 10, X + SIDE + 10, Y + 60, Z + SIDE + 10))) e.discard();
            d.units.values().removeIf(u -> u.holder.equals(holder)); d.setDirty();
            AirContacts.NETS.remove(holder);
            pd.deeds.remove(land);
            ed.add(id, -ed.balance(id), "check", 0);
            cd.setDirty();
            force(false);
            r.done();
        }
    }
}
