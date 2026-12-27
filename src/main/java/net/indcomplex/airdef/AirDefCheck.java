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
import net.indcomplex.airdef.AirContacts.Track;
import net.indcomplex.airdef.AirDefData.Rec;
import net.indcomplex.airdef.AirTypes.Mode;
import net.indcomplex.airdef.AirTypes.Side;
import net.indcomplex.airdef.AirTypes.State;
import net.indcomplex.airdef.AirTypes.Unit;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.EconData;
import net.indcomplex.fort.FortData;
import net.indcomplex.military.Gear;
import net.indcomplex.military.Mil;
import net.indcomplex.military.MilData;
import net.indcomplex.power.TownPower;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.vehicles.JetMissile;
import net.indcomplex.vehicles.VehicleBase;
import net.indcomplex.vehicles.Vehicles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.*;
import java.util.function.BooleanSupplier;

/** /indc check airdef: a plot far out with every unit on it, stand-in pilots, real shots at pinned craft. Removes everything it made. */
final class AirDefCheck {
    private AirDefCheck() {}
    private static final int X = 26000, Z = 26000, Y = 120;
    static void run(Checks.Report r) { new Run(r).start(); }

    private static final class Run {
        final Checks.Report r; final MinecraftServer sv; final ServerLevel ow; final PropertyData pd; final AirDefData d;
        final ServerPlayer owner, stranger, pal; final Claim land;
        final Map<Entity, Vec3> pins = new HashMap<>(); final List<Entity> made = new ArrayList<>();
        final BlockPos dish = new BlockPos(X + 5, Y + 1, Z + 5), array = new BlockPos(X + 12, Y + 1, Z + 5), battery = new BlockPos(X + 24, Y + 1, Z + 5),
                sam = new BlockPos(X + 40, Y + 1, Z + 5), desk = new BlockPos(X + 40, Y + 1, Z + 40), base = new BlockPos(X + 5, Y + 1, Z + 150);
        Hooks.Money was; long paid; boolean over, pvp; MilData.Site site; Runnable lights = () -> {};
        VehicleBase foe; float hp;

        Run(Checks.Report r) {
            this.r = r; sv = r.server; ow = sv.overworld(); pd = PropertyData.get(ow); d = AirDefData.get(sv);
            owner = person("airdef-owner"); stranger = person("airdef-other"); pal = person("airdef-pal");
            land = new Claim(Claim.Kind.DEED, 990201);
            land.x0 = X; land.z0 = Z; land.x1 = X + 63; land.z1 = Z + 63; land.owner = owner.getUUID(); land.ownerName = "airdef-owner";
        }
        ServerPlayer person(String n) {
            GameProfile who = new GameProfile(UUID.nameUUIDFromBytes(n.getBytes()), n);
            ServerPlayer s = new ServerPlayer(sv, ow, who, net.minecraft.server.level.ClientInformation.createDefault());
            s.connection = FakePlayerFactory.get(ow, who).connection;
            s.moveTo(desk.getX() + 1, Y + 1, desk.getZ() + 2);
            AirDefServer.TEST.put(s.getUUID(), s);
            return s;
        }
        void force(boolean on) { for (int cx = (X - 48) >> 4; cx <= (X + 320) >> 4; cx++) for (int cz = (Z - 64) >> 4; cz <= (Z + 192) >> 4; cz++) ow.setChunkForced(cx, cz, on); }
        void fill(int x0, int y0, int z0, int x1, int y1, int z1, net.minecraft.world.level.block.Block b) {
            for (BlockPos p : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) if (!ow.getBlockState(p).is(b)) ow.setBlock(p, b.defaultBlockState(), 2);
        }

        void start() {
            net.indcomplex.aircombat.AirRules.sure = true;   // 043 jets: this check counts every hit
            force(true);
            fill(X, Y, Z, X + 63, Y, Z + 63, Blocks.STONE);
            pd.deeds.add(land);
            was = Hooks.charge;
            Hooks.charge = (who, amount, why) -> { paid += amount; return true; };
            pvp = sv.isPvpAllowed(); sv.setPvpAllowed(true);
            r.after(1, this::pin);
            next(40, this::sides);
        }
        void pin() {
            if (over) return;
            pins.forEach((e, at) -> { if (!e.isRemoved()) { e.setPos(at); e.setDeltaMovement(0.1, 0, 0); e.setOnGround(false); } });
            r.after(1, this::pin);
        }
        void next(int ticks, Runnable run) {
            r.after(ticks, () -> {
                if (over) return;
                try { run.run(); } catch (Throwable ex) { net.indcomplex.IndComplex.LOG.error("[airdef check]", ex); r.check("the check ran without an error", false, ex); finish(); }
            });
        }
        /** goes on as soon as it is true, at the latest after max ticks */
        void until(int max, BooleanSupplier ok, Runnable then) { next(2, () -> { if (max <= 0 || ok.getAsBoolean()) then.run(); else until(max - 2, ok, then); }); }

        VehicleBase craft(EntityType<? extends VehicleBase> type, double x, double y, double z) {
            VehicleBase e = type.create(ow);
            e.moveTo(x, y, z, 0, 0);
            ow.addFreshEntity(e);
            pins.put(e, new Vec3(x, y, z)); made.add(e);
            return e;
        }
        void away(Entity e) { pins.remove(e); e.ejectPassengers(); e.discard(); }
        AirContacts.Net net() { return AirContacts.net("p:" + owner.getUUID()); }
        Side side(Entity e) { Track t = AirContacts.TRACKED.get(e.getId()); return t == null ? null : AirContacts.side(ow, net(), t); }
        String may(Entity e, ServerPlayer who, boolean hand) { return AirShots.mayFire(ow, net(), e, who, hand, false); }
        Rec rec(BlockPos p) { return d.units.get(p.asLong()); }
        String say(ServerPlayer p, String action, Object... kv) {
            CompoundTag t = new CompoundTag();
            for (int i = 0; i < kv.length; i += 2) {
                String k = (String) kv[i]; Object v = kv[i + 1];
                if (v instanceof BlockPos b) t.putLong(k, b.asLong()); else if (v instanceof Integer n) t.putInt(k, n); else if (v instanceof Boolean b) t.putBoolean(k, b);
                else if (v instanceof Float f) t.putFloat(k, f); else if (v instanceof Long l) t.putLong(k, l); else t.putString(k, v.toString());
            }
            return AirDefServer.ask(p, desk, action, t);
        }
        int lying(net.minecraft.world.item.Item it, BlockPos near) {
            int n = 0;
            for (ItemEntity e : ow.getEntitiesOfClass(ItemEntity.class, new AABB(near).inflate(8), x -> x.getItem().is(it))) { n += e.getItem().getCount(); e.discard(); }
            return n;
        }
        void big(AirBigBlock b, BlockPos at, Direction f) { var s = b.defaultBlockState().setValue(AirBigBlock.FACING, f); ow.setBlock(at, s, 3); b.setPlacedBy(ow, at, s, null, ItemStack.EMPTY); }

        // -------------------------------------------------------------- whose side
        void sides() {
            VehicleBase h = craft(Vehicles.HELI.get(), X + 120, Y + 60, Z + 30);
            r.check("an empty craft of nobody is not an enemy", side(h) == Side.OTHER, side(h));
            r.check("Automatic never picks it", !may(h, null, false).isEmpty());
            h.addTag("indc_charter");
            r.check("a charter helicopter is civil and refused by hand too", side(h) == Side.CIVIL && !may(h, owner, true).isEmpty());
            h.removeTag("indc_charter"); h.addTag("indc_ship");
            r.check("so is the freight helicopter of the Ship page", side(h) == Side.CIVIL && !may(h, owner, true).isEmpty());
            h.removeTag("indc_ship"); h.addTag("indc_raider");
            r.check("a raider is an enemy", side(h) == Side.ENEMY && may(h, null, false).isEmpty(), side(h) + " " + may(h, null, false));
            r.check("a stranger gets aboard", stranger.startRiding(h, true));
            r.check("with a player aboard even a raider's craft is not shot by itself", side(h) == Side.OTHER && !may(h, null, false).isEmpty(), side(h));
            r.check("by hand near the land it is allowed", may(h, owner, true).isEmpty(), may(h, owner, true));
            sv.setPvpAllowed(false);
            r.check("not when player damage is off", !may(h, owner, true).isEmpty());
            sv.setPvpAllowed(true);
            Vec3 at = pins.get(h);
            h.setPos(X + 63 + AirDef.PLAYER_ZONE + 20, Y + 60, Z + 30);
            r.check("not far from the land", !may(h, owner, true).isEmpty());
            h.setPos(at);
            h.setOnGround(true); h.setDeltaMovement(0, 0, 0);
            r.check("not when parked", may(h, owner, true).contains("parked"));
            h.setOnGround(false); h.setDeltaMovement(0.1, 0, 0);
            d.friends.computeIfAbsent("p:" + owner.getUUID(), k -> new LinkedHashSet<>()).add(stranger.getUUID());
            r.check("a player on the friends list is never a target", side(h) == Side.FRIEND && !may(h, owner, true).isEmpty());
            d.friends.clear();
            FortData.get(ow).guests.put(owner.getUUID(), new LinkedHashSet<>(List.of("airdef-other")));
            r.check("nor a guest of the place", side(h) == Side.FRIEND);
            FortData.get(ow).guests.remove(owner.getUUID());
            land.partners.put(stranger.getUUID(), "airdef-other");
            r.check("nor a member of the land", side(h) == Side.FRIEND);
            land.partners.clear();
            r.check("nor the owner himself, next to a stranger", owner.startRiding(h, true) && side(h) == Side.FRIEND);
            h.ejectPassengers();
            away(h);
            VehicleBase plane = craft(net.indcomplex.aviation.AirCraft.LINER.get(), X + 120, Y + 70, Z + 30);
            plane.addTag("indc_raider");
            r.check("a passenger plane is always civil", side(plane) == Side.CIVIL && !may(plane, owner, true).isEmpty());
            away(plane);
            // missiles
            JetMissile m = Vehicles.JET_MISSILE.get().create(ow);
            m.setPos(X + 200, Y + 40, Z + 30); m.shoot(new Vec3(-1, 0, 0), 2);
            Track t = new Track(m, true);
            r.check("a missile that flies at the land is a threat", AirContacts.side(ow, net(), t) == Side.MISSILE);
            m.shoot(new Vec3(1, 0, 0), 2);
            r.check("one that flies away is not", AirContacts.side(ow, net(), t) == Side.OTHER);
            m.shoot(new Vec3(-1, 0, 0), 2); m.setOwner(owner);
            Track mine = new Track(m, true);
            r.check("your own missile is a friend", AirContacts.side(ow, net(), mine) == Side.FRIEND && owner.getUUID().equals(mine.owner));
            Entity ski = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(net.indcomplex.core.Reg.id("jet_ski")).create(ow);
            r.check("a jet ski is no aircraft", ski instanceof net.indcomplex.rides.JetSki && !Gear.isAircraft(ski), ski);
            r.check("people on foot and trains are not even tracked", !AirContacts.missile(owner) && !Gear.isAircraft(owner));
            place();
        }

        // -------------------------------------------------------------- units
        void place() {
            for (ServerPlayer p : new ServerPlayer[]{owner, stranger, pal}) { p.stopRiding(); p.moveTo(desk.getX() + 1, Y + 1, desk.getZ() + 2); }
            r.check("a unit is refused on land of nobody", !AirDefServer.mayPlace(ow, new BlockPos(X + 100, Y, Z), Unit.BATTERY, owner).isEmpty());
            r.check("and for a stranger", !AirDefServer.mayPlace(ow, battery, Unit.BATTERY, stranger).isEmpty() && AirDefServer.mayPlace(ow, battery, Unit.BATTERY, owner).isEmpty());
            ow.setBlock(dish, Mil.RADAR.get().defaultBlockState(), 3);
            big(AirDefBlocks.ARRAY.get(), array, Direction.EAST);
            big(AirDefBlocks.BATTERY.get(), battery, Direction.EAST);
            big(AirDefBlocks.STATION.get(), desk, Direction.SOUTH);
            ow.setBlock(sam, Mil.SAM.get().defaultBlockState(), 3);
            next(90, () -> {
                r.check("dish, array, battery and SAM are in the owner's network", rec(dish) != null && rec(array) != null && rec(battery) != null && rec(sam) != null, d.units.keySet());
                r.check("new launchers are empty and on Hold", rec(battery).rounds == 0 && rec(sam).rounds == 0 && rec(battery).mode == Mode.HOLD && rec(battery).state == State.EMPTY, rec(battery).state);
                r.check("the battery linked itself to the array", rec(battery).radar == array.asLong());
                r.check("the powered dish works", rec(dish).state == State.READY, rec(dish).state);
                r.check("a station has one seat in front of it", AirDefServer.seats(ow, desk).size() == 1 && AirDefServer.seats(ow, desk).get(0).z > desk.getZ() + 1);
                limit(); sees(); money();
            });
        }
        void limit() {
            String h = "p:" + owner.getUUID();
            for (int i = 0; i < AirDef.MAX_UNITS; i++) { Rec x = new Rec(); x.pos = new BlockPos(X + 3000 + i, Y, Z).asLong(); x.holder = h; x.checked = 1; d.units.put(x.pos, x); }
            r.check("with 24 units no more can be put down, and it says why", AirDefServer.full(ow, sam).contains("24") && !AirDefServer.mayPlace(ow, battery, Unit.BATTERY, owner).isEmpty());
            d.units.remove(sam.asLong());
            AirDefServer.sam(ow, sam, false);
            r.check("one that stands already is still in the network", rec(sam) != null);
            for (int i = 0; i < AirDef.MAX_UNITS; i++) d.units.remove(new BlockPos(X + 3000 + i, Y, Z).asLong());
            r.check("then there is room again", AirDefServer.full(ow, sam).isEmpty());
            for (String id : new String[]{"radar_dish", "sam_launcher", "manpads_missile"}) {
                ItemStack s = new ItemStack(net.indcomplex.economy.Prices.item("indcomplex:" + id));
                r.check("orders take a new " + id + ", not one that was set up before", net.indcomplex.economy.Contracts.matches(s, "indcomplex:" + id, -1) && !net.indcomplex.economy.Contracts.matches(AirDef.used(s.copy()), "indcomplex:" + id, -1));
            }
        }
        void sees() {
            VehicleBase h = craft(Vehicles.HELI.get(), X + 150, Y + 12, Z + 8);
            r.check("the array sees what is in front of it", AirContacts.sees(ow, rec(array), h));
            fill(X + 80, Y, Z + 4, X + 100, Y + 24, Z + 12, Blocks.STONE);
            r.check("a hill hides a low flyer", !AirContacts.sees(ow, rec(array), h) && !AirContacts.sees(ow, rec(dish), h));
            h.setPos(X + 150, Y + 90, Z + 8);
            r.check("not a high one", AirContacts.sees(ow, rec(array), h));
            fill(X + 80, Y, Z + 4, X + 100, Y + 24, Z + 12, Blocks.AIR);
            h.setPos(X - 100, Y + 40, Z + 8);
            r.check("behind the array only the dish sees it", !AirContacts.sees(ow, rec(array), h) && AirContacts.sees(ow, rec(dish), h));
            h.setPos(X + 150, Y + 40, Z + 8); h.addTag("indcomplex_stealth");
            r.check("stealth is seen only close by", !AirContacts.sees(ow, rec(dish), h) && AirContacts.sees(ow, rec(array), h));
            away(h);
        }

        // -------------------------------------------------------------- money and rounds
        void money() {
            long each = AirDefServer.reloadEach(Unit.BATTERY);
            r.check("an interceptor has a price", each > 1000 && AirDefServer.reloadEach(Unit.SAM) > 100, each);
            for (Unit u : new Unit[]{Unit.BATTERY, Unit.SAM}) {
                double top = 0; long day = net.indcomplex.economy.Bank.day(sv);
                for (int i = 0; i < 30; i++) top = Math.max(top, net.indcomplex.economy.Prices.topAny(AirDefServer.roundId(u), day + i));
                r.check("a bought round (" + u + ") can never be sold for more, today or in 30 days", top < AirDefServer.reloadEach(u), top + " / " + AirDefServer.reloadEach(u));
            }
            r.check("a stranger cannot reload, fire or change anything", say(stranger, "reload", "p", battery, "n", 2).contains("somebody else") && paid == 0);
            owner.moveTo(X + 10, Y + 1, Z + 55);
            r.check("nor anybody far from the station", say(owner, "reload", "p", battery, "n", 2).contains("too far") && paid == 0);
            owner.moveTo(desk.getX() + 1, Y + 1, desk.getZ() + 2);
            String s = say(owner, "reload", "p", battery, "n", 99);
            r.check("asking for 99 buys 8 and charges exactly 8", paid == each * 8 && rec(battery).queued == 8, s + " " + paid);
            long bank = EconData.get(sv).balance(owner.getUUID());
            until(260, () -> rec(battery).rounds > 0, () -> {
                r.check("one round goes in after 10 seconds", rec(battery).rounds == 1 && rec(battery).queued == 7, rec(battery).rounds + "+" + rec(battery).queued);
                land.partners.put(stranger.getUUID(), "airdef-other");
                r.check("a partner of the lot cannot choose Automatic", say(stranger, "mode", "p", battery, "m", 2).contains("Only the owner"));
                r.check("a partner may stop the loading", say(stranger, "stop", "p", battery).startsWith("Stopped"));
                land.partners.clear();
                r.check("the money goes to the payer, not to who pressed", EconData.get(sv).balance(owner.getUUID()) - bank == each * 7 && EconData.get(sv).balance(stranger.getUUID()) == 0, EconData.get(sv).balance(owner.getUUID()) - bank);
                owner.getInventory().add(new ItemStack(AirDefServer.round(Unit.BATTERY), 3));
                r.check("own rounds come out of the bag for nothing", say(owner, "reload", "p", battery, "n", 3, "own", true).startsWith("3 missiles") && rec(battery).queued == 3 && !owner.getInventory().contains(new ItemStack(AirDefServer.round(Unit.BATTERY))) && paid == each * 8);
                say(owner, "stop", "p", battery);
                r.check("and lie beside the launcher after Stop", lying(AirDefServer.round(Unit.BATTERY), battery) == 3);
                rec(battery).rounds = 8;
                saved(); hold();
            });
        }
        void saved() {
            Rec a = rec(battery);
            a.queued = 2; a.paidEach = 77; a.payer = new net.indcomplex.campus.Account(owner.getUUID(), "").save(); a.mode = Mode.ASK;
            d.quiet.add("p:test"); d.spots.put(5, new long[]{1, 2});
            d.friends.put("p:test", new LinkedHashSet<>(Set.of(pal.getUUID())));
            AirDefData n = AirDefData.load(d.save(new CompoundTag(), sv.registryAccess()), sv.registryAccess());
            Rec b = n.units.get(battery.asLong());
            r.check("everything survives save and load", n.units.size() == d.units.size() && b.unit == Unit.BATTERY && b.rounds == 8 && b.queued == 2 && b.paidEach == 77 && b.payer.equals(a.payer) && b.mode == Mode.ASK
                    && b.radar == a.radar && b.holder.equals(a.holder) && n.quiet.contains("p:test") && n.friends.get("p:test").contains(pal.getUUID()) && n.spots.get(5).length == 2);
            r.check("an empty old save loads", AirDefData.load(new CompoundTag(), sv.registryAccess()).units.isEmpty());
            a.queued = 0; a.payer = new CompoundTag(); a.paidEach = 0; a.mode = Mode.HOLD;
            d.quiet.remove("p:test"); d.spots.remove(5); d.friends.remove("p:test");
        }

        // -------------------------------------------------------------- Hold, Ask me, Automatic
        void raider(double x) { foe = craft(Vehicles.HELI.get(), x, Y + 60, Z + 8); foe.addTag("indc_raider"); foe.setHealth(foe.maxHealth()); hp = foe.health(); }
        void hold() {
            raider(X + 170);
            next(100, () -> {
                r.check("the network shows the enemy", net().seen.containsKey(foe.getId()) && AirDefServer.contacts(sv, "p:" + owner.getUUID()).stream().anyMatch(c -> c.entity() == foe.getId() && c.side() == Side.ENEMY));
                r.check("Hold: nothing is fired and nothing is asked", AirShots.SHOTS.isEmpty() && net().ask == null && foe.health() == hp && rec(battery).rounds == 8);
                r.check("a stranger cannot fire", say(stranger, "fire", "p", battery, "e", foe.getId()).contains("somebody else"));
                r.check("Automatic is refused without a crew", say(owner, "mode", "p", battery, "m", 2).contains("crew"));
                rec(battery).mode = Mode.AUTO;   // chosen earlier, the crew has gone home since
                next(60, () -> {
                    r.check("Automatic without a crew only asks", AirShots.SHOTS.isEmpty() && rec(battery).rounds == 8 && net().ask != null);
                    say(owner, "answer", "p", battery, "e", foe.getId(), "yes", false);
                    r.check("No means no shot", net().ask == null && rec(battery).rounds == 8);
                    net().seen.get(foe.getId()).askAgain = 0;
                    say(owner, "mode", "p", battery, "m", "ASK");
                    until(60, () -> net().ask != null, this::answer);
                });
            });
        }
        void answer() {
            CompoundTag snap = AirDefServer.snapshot(owner, desk);
            r.check("the question reaches the station", snap != null && snap.getCompound("ask").getInt("e") == foe.getId() && snap.getList("units", 10).size() == 4 && !snap.getList("contacts", 10).isEmpty());
            String s = say(owner, "answer", "p", battery, "e", foe.getId(), "yes", true);
            r.check("Yes: the box turns first, the round is still in", s.equals(AirShots.FIRED) && rec(battery).rounds == 8 && AirShots.SHOTS.size() == 1 && AirShots.SHOTS.get(0).waits, s);
            r.check("the next one has to wait", !say(owner, "fire", "p", battery, "e", foe.getId()).equals(AirShots.FIRED) && AirShots.SHOTS.size() == 1);
            say(owner, "mode", "p", battery, "m", 0);
            r.check("Hold calls it back: nothing used", AirShots.SHOTS.isEmpty() && rec(battery).rounds == 8 && net().seen.get(foe.getId()).shots == 0 && AirDefServer.refusal(rec(battery)).startsWith("It is"));
            next(25, this::fires);
        }
        AirShots.Shot flying() { for (AirShots.Shot s : AirShots.SHOTS) if (!s.waits) return s; return null; }
        void fires() {
            String s = say(owner, "fire", "p", battery, "e", foe.getId());
            r.check("it can be ordered again at once", s.equals(AirShots.FIRED), s);
            until(120, () -> flying() != null, () -> {
                AirShots.Shot f = flying();
                if (r.check("the round leaves", f != null && rec(battery).rounds == 7)) {
                    Vec3 mid = new Vec3(battery.getX() + 5.5, battery.getY(), battery.getZ() + 1.5), to = f.pos.subtract(mid), dir = foe.position().subtract(mid).multiply(1, 0, 1).normalize();
                    r.check("out of the mouth of the raised box, along it, toward the enemy", f.age < 4 && to.length() < 14 && to.y > 4 && f.dir.y > 0.5 && f.dir.multiply(1, 0, 1).normalize().dot(dir) > 0.97, f.age + " " + to + " " + f.dir);
                }
            });
            until(400, () -> flying() == null && AirShots.SHOTS.isEmpty(), () -> {
                r.check("it hits the enemy", foe.health() < hp || foe.isRemoved(), foe.health() + " of " + hp);
                if (!foe.isRemoved()) away(foe);
                boards();
            });
        }
        void boards() {
            raider(X + 170);
            until(80, () -> net().seen.containsKey(foe.getId()), () -> {
                String s = say(owner, "fire", "p", battery, "e", foe.getId());
                r.check("Hold still fires by hand", s.equals(AirShots.FIRED), s);
                until(120, () -> flying() != null, () -> {
                    r.check("a member boards in flight", flying() != null && pal.startRiding(foe, true));
                    land.partners.put(pal.getUUID(), "airdef-pal");
                    until(280, () -> AirShots.SHOTS.isEmpty(), () -> {
                        r.check("then the round does no damage", !foe.isRemoved() && foe.health() == hp, foe.health() + " of " + hp);
                        land.partners.clear();
                        away(foe);
                        empty();
                    });
                });
            });
        }
        /** an empty craft of nobody: a stranger gets in while the round flies, and once more while the box still turns */
        void empty() {
            foe = craft(Vehicles.HELI.get(), X + 170, Y + 60, Z + 8); hp = foe.health();
            until(120, () -> net().seen.containsKey(foe.getId()) && rec(battery).state == State.READY, () -> {
                say(owner, "fire", "p", battery, "e", foe.getId());
                String s = say(owner, "fire", "p", battery, "e", foe.getId(), "sure", true);
                until(120, () -> flying() != null, () -> {
                    r.check("an empty craft is fired at after the question, a stranger gets in", s.equals(AirShots.FIRED) && flying() != null && stranger.startRiding(foe, true), s);
                    until(280, () -> AirShots.SHOTS.isEmpty(), () -> {
                        r.check("he is not hurt: he was never warned", !foe.isRemoved() && foe.health() == hp, foe.health() + " of " + hp);
                        stranger.stopRiding();
                        until(120, () -> net().seen.containsKey(foe.getId()) && rec(battery).state == State.READY, () -> {
                            int n = rec(battery).rounds;
                            say(owner, "fire", "p", battery, "e", foe.getId());
                            say(owner, "fire", "p", battery, "e", foe.getId(), "sure", true);
                            boolean waits = AirShots.SHOTS.size() == 1 && AirShots.SHOTS.get(0).waits;
                            stranger.startRiding(foe, true);
                            next(4, () -> {
                                r.check("somebody gets in while the box turns: no shot, round kept", waits && AirShots.SHOTS.isEmpty() && rec(battery).rounds == n);
                                stranger.stopRiding();
                                away(foe);
                                auto();
                            });
                        });
                    });
                });
            });
        }
        void auto() {
            AirCrew.test = (s, h) -> h.equals("p:" + owner.getUUID());
            raider(X + 170);
            VehicleBase civil = craft(Vehicles.HELI.get(), X + 150, Y + 80, Z + 20), other = craft(Vehicles.HELI.get(), X + 150, Y + 90, Z + 30);
            civil.addTag("indc_charter"); stranger.startRiding(other, true);
            float c0 = civil.health(), o0 = other.health();
            r.check("with a crew Automatic can be chosen", say(owner, "mode", "p", battery, "m", 2).contains("Automatic"));
            until(300, () -> foe.isRemoved() || foe.health() < hp, () -> {
                r.check("Automatic hits the enemy", foe.isRemoved() || foe.health() < hp);
                if (!foe.isRemoved()) away(foe);
                foe = craft(Vehicles.HEAVY_HELI.get(), X + 170, Y + 60, Z + 8); foe.addTag("indc_raider"); foe.setHealth(foe.maxHealth()); hp = foe.health();
                rec(battery).rounds = 8;
                int[] most = {0};
                until(1600, () -> { most[0] = Math.max(most[0], AirShots.SHOTS.size()); return foe.isRemoved() || foe.health() <= 0; }, () -> {
                    int used = 8 - rec(battery).rounds;
                    r.check("the battery goes on until a heavy-lift helicopter is down, one round at a time", (foe.isRemoved() || foe.health() <= 0) && used >= 2 && used <= 4 && most[0] == 1, used + " rounds, " + most[0] + " at once, " + foe.health() + " left");
                    r.check("the charter and the player's craft were left alone", civil.health() == c0 && other.health() == o0 && !civil.isRemoved() && !other.isRemoved());
                    say(owner, "mode", "p", battery, "m", 0);
                    if (!foe.isRemoved()) away(foe);
                    away(civil);
                    missile(other);
                });
            });
        }
        void missile(VehicleBase other) {
            say(owner, "mode", "p", battery, "m", 2);
            JetMissile m = Vehicles.JET_MISSILE.get().create(ow);
            Vec3 at = new Vec3(X + 170, Y + 60, Z + 30);
            m.setPos(at); m.shoot(new Vec3(-1, 0, 0), 1);
            ow.addFreshEntity(m); made.add(m);
            holdStill(m, at);
            until(150, m::isRemoved, () -> {
                r.check("Automatic shoots down a missile that comes at the land", m.isRemoved() && m.tickCount < 155, m.tickCount);
                say(owner, "mode", "p", battery, "m", 0);
                AirCrew.test = (s, h) -> false;
                until(280, () -> AirShots.SHOTS.isEmpty(), () -> next(AirDef.BATTERY_COOLDOWN + 20, () -> byHand(other)));   // 043 jets: missiles arrive sooner, the launcher still gets ready
            });
        }
        void holdStill(Entity m, Vec3 at) { if (!over && !m.isRemoved()) { m.setPos(at); m.setDeltaMovement(-1, 0, 0); r.after(1, () -> holdStill(m, at)); } }

        void byHand(VehicleBase h) {
            until(80, () -> net().seen.containsKey(h.getId()), () -> {
                int n = rec(battery).rounds;
                String s = say(owner, "fire", "p", battery, "e", h.getId(), "sure", true);
                r.check("a player's craft always asks first, even with sure in the first packet", s.contains("airdef-other") && s.contains("Really") && rec(battery).rounds == n, s);
                s = say(owner, "fire", "p", battery, "e", h.getId(), "sure", true);
                r.check("then he is warned, nothing leaves yet", s.contains("warned") && AirShots.PENDING.size() == 1 && rec(battery).rounds == n, s);
                pins.put(h, new Vec3(X + 63 + AirDef.PLAYER_ZONE + 25, Y + 90, Z + 30));
                next(30, () -> {
                    r.check("he turns away: no shot, round kept", AirShots.PENDING.isEmpty() && AirShots.SHOTS.isEmpty() && rec(battery).rounds == n);
                    away(h);
                    noRadar();
                });
            });
        }

        // -------------------------------------------------------------- radar off, no power, destroyed, asleep
        void noRadar() {
            raider(X + 170);
            until(80, () -> net().seen.containsKey(foe.getId()), () -> {
                say(owner, "off", "p", array, "off", true);
                String s = say(owner, "fire", "p", battery, "e", foe.getId());
                r.check("without a working array the battery refuses", s.contains("array radar"), s);
                say(owner, "off", "p", array, "off", false);
                lights = TownPower.cutForCheck(ow, dish);
                AirDefServer.live(rec(dish)).powerAt = Long.MIN_VALUE;
                AirDefServer.refresh(ow, d, rec(dish));
                r.check("power loss: the dish is blind, the array has its own generator", rec(dish).state == State.NO_POWER && rec(array).state == State.READY && !AirContacts.looks(rec(dish)), rec(dish).state);
                r.check("and the station is dark", say(owner, "look").contains("no power"));
                lights.run(); lights = () -> {};
                AirDefServer.live(rec(dish)).powerAt = Long.MIN_VALUE;
                AirDefServer.refresh(ow, d, rec(dish));
                r.check("power back: it works again", rec(dish).state == State.READY);
                ow.removeBlock(array, false);
                r.check("array destroyed: record gone, link gone", rec(array) == null && rec(battery).radar == 0);
                r.check("its other blocks are gone too", ow.getBlockState(array.offset(1, 1, 1)).isAir());
                s = say(owner, "fire", "p", battery, "e", foe.getId());
                r.check("and the battery cannot fire", s.contains("array radar"), s);
                away(foe);
                asleep();
            });
        }
        void asleep() {
            Rec far = new Rec();
            far.pos = new BlockPos(X + 2000, Y, Z).asLong(); far.unit = Unit.BATTERY; far.holder = "p:" + owner.getUUID(); far.rounds = 5; far.state = State.READY; far.checked = 1;
            d.units.put(far.pos, far);
            next(30, () -> {
                r.check("a launcher in sleeping land keeps its record and is asleep", d.units.get(far.pos) == far && far.state == State.ASLEEP && far.rounds == 5 && far.checked == 1);
                r.check("it cannot fire or reload", say(owner, "fire", "p", far.pos, "e", 1).contains("asleep") && say(owner, "reload", "p", far.pos, "n", 1).contains("asleep"));
                r.check("Ask me is still saved for it", say(owner, "mode", "p", far.pos, "m", 1).contains("Ask me") && far.mode == Mode.ASK);
                r.check("nothing loaded its land", !net.indcomplex.core.ChunkGate.hasBlock(ow, X + 2000, Z));
                d.units.remove(far.pos);
                Rec ghost = new Rec();
                BlockPos g = new BlockPos(X + 30, Y + 5, Z + 30);
                ghost.pos = g.asLong(); ghost.unit = Unit.BATTERY; ghost.holder = far.holder; ghost.queued = 2; ghost.paidEach = 50; ghost.payer = new net.indcomplex.campus.Account(pal.getUUID(), "").save();
                d.units.put(ghost.pos, ghost);
                long b = EconData.get(sv).balance(pal.getUUID());
                next(30, () -> {
                    r.check("a record whose block is gone is dropped and paid back", !d.units.containsKey(g.asLong()) && EconData.get(sv).balance(pal.getUUID()) - b == 100);
                    old();
                });
            });
        }

        // -------------------------------------------------------------- old launchers, sale, bases, switch
        void old() {
            r.check("the new SAM stayed empty", rec(sam).rounds == 0);
            if (ow.getBlockEntity(sam) instanceof Gear.TurretBE t) t.loadWithComponents(new CompoundTag(), sv.registryAccess());
            next(30, () -> {
                r.check("a SAM from before 0.4.2 gets 4 rounds", rec(sam).rounds == 4, rec(sam).rounds);
                rec(sam).rounds = 2;
                next(50, () -> {
                    r.check("only once", rec(sam).rounds == 2);
                    CompoundTag t = ow.getBlockEntity(sam).saveWithoutMetadata(sv.registryAccess());
                    r.check("and that is saved", t.getBoolean("air1"));
                    ow.removeBlock(sam, false);
                    r.check("broken: its rounds drop, no more", rec(sam) == null && lying(AirDefServer.round(Unit.SAM), sam) == 2);
                    rec(battery).rounds = 3;
                    rec(battery).queued = 0;
                    say(owner, "reload", "p", battery, "n", 2);
                    rec(battery).mode = Mode.ASK;
                    long b = EconData.get(sv).balance(owner.getUUID());
                    land.owner = stranger.getUUID();
                    next(30, () -> {
                        r.check("land sold: Hold, new holder, money back to the one who paid", rec(battery).mode == Mode.HOLD && rec(battery).holder.equals("p:" + stranger.getUUID()) && rec(battery).queued == 0
                                && EconData.get(sv).balance(owner.getUUID()) - b == 2 * AirDefServer.reloadEach(Unit.BATTERY));
                        r.check("the old owner is locked out", say(owner, "mode", "p", battery, "m", 1).contains("somebody else"));
                        land.owner = owner.getUUID();
                        next(30, this::bases);
                    });
                });
            });
        }
        void bases() {
            site = new MilData.Site();
            site.nation = "ostrand"; site.kind = "outpost"; site.tier = 1; site.w = 20; site.d = 20; site.center = base;
            MilData.get(ow).add(site);
            r.check("a base without a dish on record sees as before", AirDef.baseSees(ow, base.east(4)));
            ow.setBlock(base, Mil.RADAR.get().defaultBlockState(), 3);
            next(60, () -> {
                r.check("a base's dish is remembered, and is nobody's unit", site.dishes.contains(base) && rec(base) == null && AirDef.baseSees(ow, base.east(4)));
                MilData.Site copy = MilData.get(ow).sites.get(MilData.get(ow).sites.indexOf(site));
                ow.removeBlock(base, false);
                r.check("dish destroyed: the base sees less", copy.dishes.contains(base) && !AirDef.baseSees(ow, base.east(4)));
                r.check("its dish leaves nothing to sell", lying(Mil.RADAR_ITEM.get(), base) == 0);
                r.check("it does not come back at once", !net.indcomplex.rules.Rules.respawnReady(ow, base, "dish"));
                sv.getCommands().performPrefixedCommand(sv.createCommandSourceStack().withSuppressedOutput(), "indcmil restock");
                r.check("restocked: the dish stands again and the base sees", ow.getBlockState(base).is(Mil.RADAR.get()) && AirDef.baseSees(ow, base.east(4)));
                ow.removeBlock(base, false);
                AirDef.testOff = true;
                rec(battery).rounds = 3;
                AirDefServer.refresh(ow, d, rec(battery));
                r.check("switched off: units stay, nothing works, the station says so", rec(battery) != null && rec(battery).state == State.OFF && say(owner, "fire", "p", battery, "e", 1).equals(AirDef.OFF_TEXT)
                        && say(owner, "look").equals(AirDef.OFF_TEXT) && !AirDefServer.mayPlace(ow, battery, Unit.BATTERY, owner).isEmpty());
                r.check("switched off: a base is as before 0.4.2", AirDef.baseSees(ow, base.east(4)));
                rec(battery).queued = 1; rec(battery).paidEach = 9; rec(battery).payer = new net.indcomplex.campus.Account(owner.getUUID(), "").save();
                r.check("switched off: money can still be taken back", say(owner, "stop", "p", battery).startsWith("Stopped"));
                AirDef.testOff = false;
                finish();
            });
        }

        void finish() {
            if (over) return;
            over = true;
            AirDef.testOff = false; net.indcomplex.aircombat.AirRules.sure = false;
            AirCrew.test = null;
            lights.run();
            Hooks.charge = was;
            sv.setPvpAllowed(pvp);
            for (Entity e : made) if (!e.isRemoved()) { e.ejectPassengers(); e.discard(); }
            for (BlockPos p : new BlockPos[]{dish, array, battery, sam, desk, base}) ow.removeBlock(p, false);
            for (ItemEntity e : ow.getEntitiesOfClass(ItemEntity.class, new AABB(X - 20, Y - 60, Z - 20, X + 120, Y + 60, Z + 170))) e.discard();
            r.check("nothing is left behind", d.units.values().stream().noneMatch(u -> u.holder.equals("p:" + owner.getUUID()) || u.holder.equals("p:" + stranger.getUUID())) && AirShots.PENDING.isEmpty());
            fill(X, Y, Z, X + 63, Y, Z + 63, Blocks.AIR);
            fill(X + 80, Y, Z + 4, X + 100, Y + 24, Z + 12, Blocks.AIR);
            if (site != null) { MilData.get(ow).sites.remove(site); MilData.get(ow).setDirty(); }
            pd.deeds.remove(land);
            FortData.get(ow).guests.remove(owner.getUUID());
            AirDefServer.TEST.clear();
            AirContacts.NETS.remove("p:" + owner.getUUID()); AirContacts.NETS.remove("p:" + stranger.getUUID());
            AirShots.clear();
            force(false);
            r.done();
        }
    }
}
