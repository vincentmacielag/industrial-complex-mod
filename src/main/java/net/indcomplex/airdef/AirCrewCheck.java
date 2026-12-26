/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import net.indcomplex.airdef.AirDefData.Rec;
import net.indcomplex.airdef.AirTypes.Mode;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.construct.Jobs;
import net.indcomplex.construct.Looks;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Hooks;
import net.indcomplex.garrison.AmmoDumpBE;
import net.indcomplex.garrison.GarrisonData;
import net.indcomplex.garrison.GuardSites;
import net.indcomplex.military.Mil;
import net.indcomplex.milbase.BaseSpots;
import net.indcomplex.milbase.CrewLink;
import net.indcomplex.milbase.CrewMember;
import net.indcomplex.milbase.CrewRole;
import net.indcomplex.milbase.MilBase;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.turnkey.Placed;
import net.indcomplex.turnkey.Spot;
import net.indcomplex.turnkey.Spots;
import net.indcomplex.turnkey.install.Install;
import net.indcomplex.turnkey.install.InstallData;
import net.indcomplex.vehicles.VehicleBase;
import net.indcomplex.vehicles.Vehicles;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;

final class AirCrewCheck {
    private static final UUID ID = new UUID(0xA12C2EL, 42);
    private static final int BASE = 14000, Y = -61;
    static void register() { Checks.add("aircrew", r -> new AirCrewCheck(r).run()); }

    private final Checks.Report r;
    private final ServerLevel ow;
    private final ServerPlayer p;
    private final GarrisonData g;
    private final AirDefData d;
    private final List<long[]> forced = new ArrayList<>();
    private final List<Entity> made = new ArrayList<>();
    private final BlockPos sam = new BlockPos(BASE + 6, Y + 1, BASE + 6), store = new BlockPos(BASE + 10, Y + 1, BASE + 6);
    private final Hooks.Money money = Hooks.charge;
    private Claim deed;
    private GuardSites.Site site;
    private ConstructData.Site hall;
    private BlockPos center, desk;
    private VehicleBase foe;
    private long had;
    private boolean over;

    private AirCrewCheck(Checks.Report r) {
        this.r = r; ow = r.server.overworld(); g = GarrisonData.get(ow); d = AirDefData.get(r.server);
        p = FakePlayerFactory.get(ow, new com.mojang.authlib.GameProfile(ID, "AirCrewCheck"));
    }

    private void run() {
        r.limit(20 * 60 * 14);
        looks();
        if (!r.check("both lanes are on", MilBase.on() && AirDef.on() && GuardSites.on())) { r.done(); return; }
        had = Hooks.balance.balance(p);
        Hooks.deposit.deposit(p, 90_000_000, "check");
        AirDefServer.TEST.put(ID, p);
        deed = new Claim(Claim.Kind.DEED, -9642);
        deed.x0 = BASE; deed.z0 = BASE; deed.x1 = BASE + 127; deed.z1 = BASE + 127; deed.y0 = Y + 1; deed.y1 = Y + 9;
        deed.owner = ID; deed.ownerName = "AirCrewCheck"; deed.key = "aircrew";
        PropertyData.get(ow).deeds.add(deed);
        site = GuardSites.at(r.server, ID, sam);
        for (int x = (BASE - 32) >> 4; x <= (BASE + 224) >> 4; x++) for (int z = (BASE - 32) >> 4; z <= (BASE + 160) >> 4; z++) if (ow.setChunkForced(x, z, true)) forced.add(new long[]{x, z});
        then(200, this::build);
    }
    private void then(int ticks, Runnable step) {
        r.after(ticks, () -> { if (over) return; try { step.run(); } catch (Throwable t) { net.indcomplex.IndComplex.LOG.error("[aircrew check]", t); r.check("a step threw", false, t); clean(); } });
    }
    private void until(int max, BooleanSupplier ok, Runnable then) { then(2, () -> { if (max <= 0 || ok.getAsBoolean()) then.run(); else until(max - 2, ok, then); }); }
    private String ask(String action, Object... kv) {
        p.moveTo(desk.getX() + 1, desk.getY(), desk.getZ() + 1);
        CompoundTag t = new CompoundTag();
        for (int i = 0; i < kv.length; i += 2) { if (kv[i + 1] instanceof BlockPos b) t.putLong((String) kv[i], b.asLong()); else t.putString((String) kv[i], kv[i + 1].toString()); }
        return AirDefServer.ask(p, desk, action, t);
    }
    private Rec rec() { return d.units.get(sam.asLong()); }
    private AirContacts.Net net() { return AirContacts.net("p:" + ID); }

    // ------------------------------------------------------------------ all looks, without a world
    private void looks() {
        Catalogue.Piece piece = Catalogue.piece(AirDef.CENTER);
        List<Integer> styles = new ArrayList<>(Looks.of(AirDef.CENTER));
        if (!styles.contains(0)) styles.add(0);
        String bad = "";
        int doors = 0, things = 0;
        for (int style : styles) for (int rot = 0; rot < 4; rot++) {
            ConstructData.Site s = new ConstructData.Site();
            s.what = AirDef.CENTER; s.style = style; s.rot = rot; s.floorY = 64; s.done = true;
            Set<Long> guard = new HashSet<>();
            for (BlockPos q : BaseSpots.doors(s)) { doors++; for (int dx = -1; dx < 2; dx++) for (int dz = -1; dz < 2; dz++) guard.add(BlockPos.asLong(q.getX() + dx, 0, q.getZ() + dz)); }
            if (guard.isEmpty()) bad += " " + style + "/" + rot + ": no place at a door;";
            for (Spot t : Spots.of(AirDef.CENTER, style)) {
                Placed at = t.auto() ? null : Spots.place(piece, 0, 0, style, rot, 0, 0, 64, t);
                if (at == null) continue;
                things++;
                for (BlockPos q : BlockPos.betweenClosed(at.min(), at.max())) if (guard.contains(BlockPos.asLong(q.getX(), 0, q.getZ()))) { bad += " " + style + "/" + rot + " " + t.id() + ";"; break; }
            }
        }
        r.check("no furniture stands on a guard's place at the doors, in every look", bad.isEmpty() && styles.size() >= 5 && doors > 0 && things > 100, styles.size() + " looks, " + doors + " places, " + things + " things;" + bad);
    }

    // ------------------------------------------------------------------ the room
    private void build() {
        int style = Looks.of(AirDef.CENTER).get(0);
        var res = Jobs.order(p, "ironbridge_construction", AirDef.CENTER, 0, style, 0, BASE + 64, BASE + 64, true, true);
        hall = ConstructData.get(ow).sites.values().stream().filter(s -> ID.equals(s.owner) && s.what.equals(AirDef.CENTER)).findFirst().orElse(null);
        if (!r.check("the hall stands", res.error() == null && hall != null, res.error())) { clean(); return; }
        List<BlockPos> doors = BaseSpots.outside(hall);
        List<int[]> kept = AirSpots.areas(r.server);
        r.check("the guard's place at the door is kept free of numbered spots", !doors.isEmpty() && doors.stream().allMatch(q -> kept.stream().anyMatch(a -> a.length > 4 && a[0] < q.getX() && a[2] > q.getX() && a[1] < q.getZ() && a[3] > q.getZ())));
        net.indcomplex.ship.heli.Heli.testPlayer(ID, p);
        AirSpots.page(p, deed, "", true, true);
        ow.setBlock(sam, Mil.SAM.get().defaultBlockState(), 3);
        Install.Target t = Install.targets(p).stream().filter(x -> x.site() == hall.id).findFirst().orElse(null);
        String no = t == null ? "no target" : Install.buyPackage(p, t, "ops", true);
        r.check("the operations room is bought", no.isEmpty(), no);
        until(1200, () -> waiting() == 0, () -> {
            r.check("and stands", waiting() == 0, waiting());
            CrewLink.forget();
            AirCrew.clear();
            long[] n = d.spots.getOrDefault(deed.id, new long[0]);
            String on = "";
            for (long x : n) { BlockPos q = BlockPos.of(x); for (BlockPos b : doors) if (Math.abs(b.getX() - q.getX()) <= 9 && Math.abs(b.getZ() - q.getZ()) <= 9) on += " " + q.toShortString(); }
            r.check("no numbered spot reaches the guard's place", n.length > 0 && on.isEmpty(), n.length + " spots" + on);
            center = CrewLink.center(ow, site);
            if (!r.check("without a console a station is the center", center != null && ow.getBlockState(center).is(AirDefBlocks.STATION.get()), center)) { clean(); return; }
            desk = center;
            List<CrewLink.Seat> s = CrewLink.seats.of(ow, center);
            r.check("twelve chairs: operators in front, the officer at the last one", s.size() == 12 && s.get(0).role() == CrewRole.RADAR && s.get(1).role() == CrewRole.BATTERY && s.get(11).role() == CrewRole.OFFICER
                    && s.stream().allMatch(x -> x.sit() && ow.getBlockState(x.at()).is(AirDefBlocks.CHAIR.get())), s);
            String say = ask("mode", "p", sam, "m", "AUTO");
            r.check("without a crew Automatic is refused and says who is missing", say.contains("No radar operator and no battery operator") && rec().mode == Mode.HOLD, say);
            for (CrewRole role : new CrewRole[]{CrewRole.RADAR, CrewRole.BATTERY, CrewRole.OFFICER, CrewRole.RADAR}) say = GuardSites.hire(p, site, role.id, 0);
            Set<String> names = new HashSet<>();
            long all = g.roster.values().stream().filter(x -> ID.equals(x.getUUID("o"))).peek(x -> names.add(x.getString("n"))).count() + g.tickets.stream().filter(x -> x.owner.equals(ID)).peek(x -> names.add(x.name)).count();
            r.check("four hired, four different names", all == 4 && names.size() == 4, all + " " + names + " " + say);
            until(1500, () -> crew().stream().filter(m -> m.sitting() && m.onDuty()).count() == 4, this::seated);
        });
    }
    private int waiting() { int n = 0; for (InstallData.Line l : InstallData.get(r.server).lines.values()) if (l.site == hall.id) n++; return n; }
    private List<CrewMember> crew() {
        List<CrewMember> out = new ArrayList<>();
        for (UUID id : List.copyOf(g.roster.keySet())) if (ow.getEntity(id) instanceof CrewMember m && ID.equals(m.ownerId()) && m.isAlive()) out.add(m);
        return out;
    }
    private CrewMember of(CrewRole role) { return crew().stream().filter(m -> m.role() == role).findFirst().orElse(null); }

    // ------------------------------------------------------------------ Automatic
    private void raider() { foe = raider(Vehicles.HELI.get(), 90); }
    private VehicleBase raider(net.minecraft.world.entity.EntityType<? extends VehicleBase> type, int dx) {
        VehicleBase foe = type.create(ow);
        Vec3 at = new Vec3(sam.getX() + dx, sam.getY() + 60, sam.getZ() + 40);
        foe.moveTo(at.x, at.y, at.z, 0, 0);
        ow.addFreshEntity(foe);
        foe.addTag("indc_raider");   // after it joined: a raider loaded with its tag is turned away
        foe.setHealth(foe.maxHealth());
        made.add(foe);
        pin(foe, at);
        return foe;
    }
    private void pin(Entity e, Vec3 at) { if (!over && !e.isRemoved()) { e.setPos(at); e.setDeltaMovement(0.1, 0, 0); e.setOnGround(false); r.after(1, () -> pin(e, at)); } }

    private String state() {
        AirContacts.Seen x = net().seen.get(foe.getId());
        return rec().state + " " + rec().mode + " " + rec().rounds + " held " + AirDefServer.live(rec()).held + ", foe " + foe.position() + " removed " + foe.isRemoved() + " tracked " + AirContacts.TRACKED.containsKey(foe.getId())
                + " sees " + AirContacts.sees(ow, rec(), foe) + " reaches " + AirContacts.reaches(rec(), foe) + " may '" + AirShots.mayFire(ow, net(), foe, null, false, false) + "'" + (x == null ? " not seen" : " side " + x.c.side() + " reach '" + AirShots.reach(ow, rec(), x) + "' since " + x.since + " shots " + x.shots) + " awake " + AirDefServer.awake(ow, rec()) + " ask " + (net().ask != null);
    }
    private void seated() {
        String who = crew().stream().map(m -> m.line() + (m.sitting() ? " sits at " : " stands at ") + m.blockPosition().toShortString()).toList().toString();
        List<CrewLink.Seat> s = CrewLink.seats.of(ow, center);
        r.check("all four sit in chairs of their own job", crew().size() == 4 && crew().stream().allMatch(m -> m.sitting() && m.onDuty() && s.stream().anyMatch(x -> x.at().equals(m.blockPosition()) && x.role() == m.role())), who);
        r.check("two radar operators, one for the launchers, one officer: 60 ticks", CrewLink.reactionTicks(ow, center) == 60, CrewLink.reactionTicks(ow, center));
        rec().rounds = 4;
        String say = ask("mode", "p", sam, "m", "AUTO");
        r.check("with the crew Automatic can be chosen", rec().mode == Mode.AUTO && rec().center == center.asLong(), say);
        AirDefData n = AirDefData.load(d.save(new CompoundTag(), ow.registryAccess()), ow.registryAccess());
        r.check("the center is saved with it", n.units.get(sam.asLong()).center == center.asLong());
        then(60, () -> {
            raider();
            float hp = foe.health();
            long[] shot = {0, 0};
            until(400, () -> {
                AirContacts.Seen x = net().seen.get(foe.getId());
                if (x != null && shot[0] == 0 && !AirShots.SHOTS.isEmpty()) { shot[0] = ow.getGameTime(); shot[1] = x.since; }
                return foe.isRemoved() || foe.health() < hp;
            }, () -> {
                r.check("Automatic with the crew: the enemy is hit, nobody was asked", (foe.isRemoved() || foe.health() < hp) && net().ask == null, foe.health() + " of " + hp + ", " + state());
                r.check("not before the crew's reaction time", shot[1] > 0 && shot[0] - shot[1] >= 60, shot[0] - shot[1]);
                foe.discard();
                until(300, AirShots.SHOTS::isEmpty, this::strong);
            });
        });
    }
    /** A craft that takes more than two hits, a second one behind it, and one the crew keeps missing. */
    private void strong() {
        foe = raider(Vehicles.ATTACK_HELI.get(), 70);
        foe.setHealth(45);
        VehicleBase far = raider(Vehicles.HELI.get(), 100);
        float whole = far.health();
        int[] n = {0};   // hits
        float[] last = {45};
        BooleanSupplier hits = () -> { rec().rounds = 4; if (foe.health() < last[0]) { last[0] = foe.health(); n[0]++; } return foe.isRemoved() || foe.health() <= 0; };
        until(1600, hits, () -> {
            r.check("Automatic goes on until a strong attack helicopter is down", (foe.isRemoved() || foe.health() <= 0) && n[0] > 2, n[0] + " hits, " + state());
            until(900, () -> { rec().rounds = 4; return far.isRemoved() || far.health() < whole; }, () -> {
                r.check("then the second enemy is hit", far.isRemoved() || far.health() < whole, far.health());
                far.discard(); foe.discard();
                until(300, AirShots.SHOTS::isEmpty, this::misses);
            });
        });
    }
    private void misses() {
        rec().mode = Mode.HOLD;
        net().ask = null;
        VehicleBase near = raider(Vehicles.HELI.get(), 70), far = raider(Vehicles.HELI.get(), 100);
        foe = near;
        float whole = far.health();
        until(200, () -> net().seen.containsKey(near.getId()) && net().seen.containsKey(far.getId()), () -> {
            if (!r.check("both are seen", net().seen.containsKey(near.getId()) && net().seen.containsKey(far.getId()), state())) { clean(); return; }
            AirContacts.Seen x = net().seen.get(near.getId());
            x.shots = 2;
            rec().rounds = 4;
            rec().mode = Mode.AUTO;
            until(500, () -> far.isRemoved() || far.health() < whole, () -> {
                r.check("missed twice: the crew takes the other enemy first", (far.isRemoved() || far.health() < whole) && near.health() == near.maxHealth(), far.health() + ", " + state());
                far.discard();
                net().ask = null;
                until(400, () -> net().ask != null, () -> {
                    r.check("and asks about the one it missed", net().ask != null && net().ask.entity == near.getId() && x.shots == 2, state());
                    if (net().ask != null) net().ask.until = 0;   // nobody answers
                    then(30, () -> {
                        r.check("no answer: it waits half a minute", x.again > ow.getGameTime() && near.health() == near.maxHealth(), state());
                        x.again = ow.getGameTime();
                        until(400, () -> near.isRemoved() || near.health() < near.maxHealth(), () -> {
                            r.check("then it tries again, and a hit clears the count", (near.isRemoved() || near.health() < near.maxHealth()) && x.shots == 0, state());
                            near.discard();
                            until(300, AirShots.SHOTS::isEmpty, this::dismissed);
                        });
                    });
                });
            });
        });
    }
    private void asks(String when, Runnable then) {
        rec().rounds = 4;
        int before = AirShots.SHOTS.size();
        raider();
        float hp = foe.health();
        net().ask = null;
        until(320, () -> net().ask != null || !AirShots.SHOTS.isEmpty(), () -> {
            r.check(when + ": the launcher asks and does not fire", before == 0 && net().ask != null && AirShots.SHOTS.isEmpty() && rec().rounds == 4 && foe.health() == hp && rec().mode == Mode.AUTO, state());
            net().ask = null;
            AirContacts.Seen seen = net().seen.get(foe.getId());
            AirShots.launch(ow, rec(), foe, null, false);
            then(3, () -> {
                r.check(when + ": a round that still waits is called back", seen != null && AirShots.SHOTS.isEmpty() && rec().rounds == 4 && !AirDefServer.live(rec()).held);
                foe.discard();
                net().ask = null;
                then.run();
            });
        });
    }
    private void dismissed() {
        AirCrew.said = "";
        of(CrewRole.BATTERY).dismiss();
        then(90, () -> {
            r.check("dismissed: the players are told that Automatic stopped and why", AirCrew.said.contains("stopped") && AirCrew.said.contains("o battery operator"), AirCrew.said);
            asks("battery operator dismissed", () -> {
                GuardSites.hire(p, site, CrewRole.BATTERY.id, 0);
                until(1500, () -> CrewLink.crewOnDuty(ow, center), () -> then(100, () -> {
                    r.check("a new one: it works again and says so", AirCrew.onDuty(ow, rec()) && AirCrew.said.contains("works again"), AirCrew.said);
                    hurt();
                }));
            });
        });
    }
    private void hurt() {
        CrewMember b = of(CrewRole.BATTERY);
        b.setHealth(4);
        then(60, () -> {
            r.check("hurt: he leaves his station", !b.onDuty() && !b.sitting(), b.line());
            asks("battery operator hurt", () -> {
                b.setHealth(b.getMaxHealth());
                until(1500, b::onDuty, this::unpaid);
            });
        });
    }
    private void unpaid() {
        CrewMember b = of(CrewRole.BATTERY);
        r.check("recovered he works again", b.onDuty() && AirCrew.onDuty(ow, rec()), b.line());
        Hooks.charge = (who, amount, why) -> false;
        Hooks.Balance was = Hooks.balance;
        Hooks.balance = who -> 0;
        b.payroll.owed = 1;
        boolean gone = b.payroll.pay(p, b);
        Hooks.balance = was; Hooks.charge = money;
        r.check("not paid: Automatic stops", !gone && !b.onDuty() && !AirCrew.onDuty(ow, rec()), b.line());
        CompoundTag kept = new CompoundTag();
        b.addAdditionalSaveData(kept);
        CrewMember same = (CrewMember) b.getType().create(ow);
        same.readAdditionalSaveData(kept);
        r.check("not paid is still so after a save and load", same.payroll.unpaid() && same.payroll.owed == 1, same.payroll.warned);
        kept.getCompound("Garrison").remove("warned");
        same.readAdditionalSaveData(kept);
        r.check("somebody saved before this counts as paid", !same.payroll.unpaid());
        asks("battery operator not paid", () -> {
            b.payroll.pay(p, b);
            r.check("paid: it works again", b.onDuty() && AirCrew.onDuty(ow, rec()), b.line());
            off();
        });
    }
    private void off() {
        try {
            var set = net.indcomplex.core.Lanes.class.getDeclaredMethod("remote", List.class);
            set.setAccessible(true);
            set.invoke(null, List.of(MilBase.LANE));
            r.check("crews switched off on the server: Automatic stops", !MilBase.on() && !AirCrew.onDuty(ow, rec()) && AirCrew.missing(ow, center).contains("switched off"));
        } catch (ReflectiveOperationException e) { r.check("the switch can be turned", false, e); }
        finally { net.indcomplex.core.Lanes.forget(); }
        then(60, this::reload);
    }

    // ------------------------------------------------------------------ rounds from the ammo dump
    private void reload() {
        Item it = AirDefServer.round(AirTypes.Unit.SAM);
        Rec u = rec();
        u.rounds = 1; u.mode = Mode.HOLD;
        ow.setBlock(store, net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.indcomplex.core.Reg.id("ammo_dump")).defaultBlockState(), 3);
        if (!r.check("an ammo dump", ow.getBlockEntity(store) instanceof AmmoDumpBE)) { clean(); return; }
        AmmoDumpBE b = (AmmoDumpBE) ow.getBlockEntity(store);
        b.setOwner(ID);
        b.put(it, 10);
        then(40, () -> {
            CrewMember o = of(CrewRole.OFFICER);
            long m = Hooks.balance.balance(p);
            o.reload(ow);
            r.check("the officer fills the launcher from the dump: three out, three in, no money", u.queued == 3 && u.rounds == 1 && b.stock.getOrDefault(it, 0) == 7 && m == Hooks.balance.balance(p), u.rounds + "+" + u.queued + ", " + b.stock);
            o.reload(ow);
            r.check("a full launcher takes nothing more", u.queued == 3 && b.stock.getOrDefault(it, 0) == 7);
            then(220, () -> {
                r.check("one round every ten seconds", u.rounds == 2 && u.queued == 2, u.rounds + "+" + u.queued);
                String say = ask("stop", "p", sam);
                int lie = 0;
                for (ItemEntity e : ow.getEntitiesOfClass(ItemEntity.class, new AABB(sam).inflate(8), x -> x.getItem().is(it))) { lie += e.getItem().getCount(); e.discard(); }
                r.check("stopped: the rest lies beside it, no money comes back", u.queued == 0 && lie == 2 && m == Hooks.balance.balance(p), say + " " + lie);
                u.rounds = 0;
                u.queued = 1; u.paidEach = 5; u.payer = new net.indcomplex.campus.Account(ID, "").save();
                o.reload(ow);
                r.check("while bought rounds go in nothing is mixed in", u.queued == 1 && b.stock.getOrDefault(it, 0) == 7);
                u.queued = 0; u.paidEach = 0; u.payer = new CompoundTag();
                b.stock.clear();
                marks(it, u);
                clean();
            });
        });
    }

    /** Used missiles go in by hand and from the bag, Stop: what was used stays used. */
    private void marks(Item it, Rec u) {
        p.moveTo(desk.getX() + 1, desk.getY(), desk.getZ() + 1);
        p.getInventory().clearContent();
        p.getInventory().selected = 0;
        p.getInventory().setItem(0, AirDef.used(new net.minecraft.world.item.ItemStack(it)));
        AirDefServer.useUnit(p, sam);
        boolean hand = u.queued == 1 && u.worn == 1 && p.getInventory().isEmpty();
        p.getInventory().setItem(1, new net.minecraft.world.item.ItemStack(it));
        p.getInventory().setItem(2, AirDef.used(new net.minecraft.world.item.ItemStack(it)));
        CompoundTag t = new CompoundTag();
        t.putLong("p", sam.asLong()); t.putInt("n", 2); t.putBoolean("own", true);
        String say = AirDefServer.ask(p, desk, "reload", t);
        r.check("three missiles wait, two of them used, saved so", hand && u.queued == 3 && u.worn == 2
                && AirDefData.load(d.save(new CompoundTag(), ow.registryAccess()), ow.registryAccess()).units.get(sam.asLong()).worn == 2, hand + " " + u.queued + " " + u.worn + " " + say);
        ask("stop", "p", sam);
        int used = 0, fresh = 0;
        for (ItemEntity e : ow.getEntitiesOfClass(ItemEntity.class, new AABB(sam).inflate(8), x -> x.getItem().is(it))) { if (AirDef.isUsed(e.getItem())) used += e.getItem().getCount(); else fresh += e.getItem().getCount(); e.discard(); }
        r.check("Stop: used missiles come back used, the new one new", used == 2 && fresh == 1 && u.worn == 0, used + " used, " + fresh + " new");
        p.getInventory().clearContent();
    }

    private void clean() {
        if (over) return;
        over = true;
        Hooks.charge = money;
        AirShots.cancel(rec() == null ? new Rec() : rec());
        for (CrewMember m : crew()) m.dismiss();
        for (UUID id : List.copyOf(g.roster.keySet())) if (ID.equals(g.roster.get(id).getUUID("o"))) g.forget(id);
        g.tickets.removeIf(k -> ID.equals(k.owner));
        g.setDirty();
        made.forEach(Entity::discard);
        ow.removeBlock(store, false);
        ow.removeBlock(sam, false);
        d.units.values().removeIf(x -> x.holder.equals("p:" + ID));
        if (deed != null) d.spots.remove(deed.id);
        d.setDirty();
        if (hall != null) {
            InstallData.get(r.server).lines.values().removeIf(l -> l.site == hall.id);
            BlockState air = Blocks.AIR.defaultBlockState();
            for (BlockPos q : BlockPos.betweenClosed(BASE + 30, Y + 1, BASE + 30, BASE + 100, Y + 40, BASE + 100)) if (!ow.getBlockState(q).isAir()) ow.setBlock(q, air, 18);
            ConstructData.get(ow).sites.remove(hall.id);
            ConstructData.get(ow).setDirty();
        }
        for (ItemEntity e : ow.getEntitiesOfClass(ItemEntity.class, new AABB(BASE, Y, BASE, BASE + 128, Y + 60, BASE + 128))) e.discard();
        if (deed != null) { PropertyData.get(ow).deeds.remove(deed); PropertyData.get(ow).setDirty(); }
        AirDefServer.TEST.remove(ID);
        net.indcomplex.ship.heli.Heli.testPlayer(ID, null);
        for (long[] c : forced) ow.setChunkForced((int) c[0], (int) c[1], false);
        long extra = Hooks.balance.balance(p) - had;
        if (extra > 0) Hooks.charge.charge(p, extra, "check");
        r.done();
    }
}
