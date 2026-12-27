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
import net.indcomplex.airdef.AirTypes.Unit;
import net.indcomplex.business.BizData;
import net.indcomplex.cargo.CargoData;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.construct.Jobs;
import net.indcomplex.construct.Looks;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.garrison.AmmoDumpBE;
import net.indcomplex.garrison.AmmoRunner;
import net.indcomplex.garrison.AmmoStores;
import net.indcomplex.garrison.GarrisonData;
import net.indcomplex.garrison.GuardSites;
import net.indcomplex.milbase.BaseNet;
import net.indcomplex.milbase.CrewLink;
import net.indcomplex.milbase.CrewMember;
import net.indcomplex.milbase.MilBase;
import net.indcomplex.milbase.Supply;
import net.indcomplex.power.TownPower;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.turnkey.install.Install;
import net.indcomplex.turnkey.install.InstallData;
import net.indcomplex.vehicles.VehicleBase;
import net.indcomplex.vehicles.Vehicles;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

final class AutoLoadCheck {
    private static final UUID ID = new UUID(0xA0710ADL, 43);
    private static final int BASE = 17008, Y = -61;
    static void register() {
        Checks.add("autoload", r -> new AutoLoadCheck(r).run());
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) -> {
            var one = net.minecraft.commands.Commands.literal("autodemo");
            for (String step : new String[]{"hall", "units", "page"}) one.then(net.minecraft.commands.Commands.literal(step).executes(c -> demo(c.getSource().getPlayerOrException(), step)));
            e.getDispatcher().register(net.minecraft.commands.Commands.literal("indc").requires(s -> s.hasPermission(2)).then(one));
        });
    }
    private static final List<String> DEMO = new ArrayList<>();
    private static int demo(ServerPlayer p, String step) {
        ServerLevel ow = p.server.overworld();
        GuardSites.Site site = GuardSites.at(p.server, p.getUUID(), p.blockPosition());
        if (site == null) return 0;
        Claim c = site.land().get(0);
        if (step.equals("page")) { CrewLink.forget(); BaseNet.automation(p, site); return 1; }
        if (step.equals("hall")) {
            Bank.pay(p.server, p.getUUID(), 60_000_000, "demo");
            var res = Jobs.order(p, "ironbridge_construction", AirDef.CENTER, 0, Looks.of(AirDef.CENTER).get(0), 0, (c.x0 + c.x1) / 2, (c.z0 + c.z1) / 2, true, true);
            for (Install.Target t : Install.targets(p)) net.indcomplex.IndComplex.LOG.info("autodemo rooms {}", Install.buyPackage(p, t, "ops", true));
            net.indcomplex.IndComplex.LOG.info("autodemo hall {}", res.error());
            TownPower.setSubscribed(p, TownPower.key(c), true);
            return 1;
        }
        if (DEMO.isEmpty()) { DEMO.addAll(List.of("sam_launcher", AirDef.ARRAY_RADAR, AirDef.BATTERY)); AirSpots.page(p, c, "", true, true); }
        net.indcomplex.IndComplex.LOG.info("autodemo spots {}", AirSpots.state(ow, c, List.of(c), true));
        for (String item : List.copyOf(DEMO))
            for (AirSpots.Spot s : AirSpots.state(ow, c, List.of(c), true)) if (s.state().equals("free") && AirSpots.buy(p, c, s.n(), item, "", AirSpots.price(item) + s.work()).ok()) { DEMO.remove(item); break; }
        return 1;
    }

    private final Checks.Report r;
    private final ServerLevel ow;
    private final ServerPlayer p;
    private final GarrisonData g;
    private final AirDefData d;
    private final List<long[]> forced = new ArrayList<>();
    private final Item small = AirSupply.missile(false), big = AirSupply.missile(true);
    private Claim deed, plant;
    private GuardSites.Site site, other;
    private ConstructData.Site hall;
    private VehicleBase foe;
    private long t0;
    private boolean over;

    private AutoLoadCheck(Checks.Report r) {
        this.r = r; ow = r.server.overworld(); g = GarrisonData.get(ow); d = AirDefData.get(r.server);
        p = FakePlayerFactory.get(ow, new com.mojang.authlib.GameProfile(ID, "AutoLoadCheck"));
    }

    // ------------------------------------------------------------------ tools
    private void then(int ticks, Runnable step) {
        r.after(ticks, () -> { if (over) return; try { step.run(); } catch (Throwable t) { net.indcomplex.IndComplex.LOG.error("[autoload check]", t); r.check("a step threw", false, t); clean(); } });
    }
    private void until(int max, BooleanSupplier ok, Runnable then) { then(2, () -> { if (max <= 0 || ok.getAsBoolean()) then.run(); else until(max - 2, ok, then); }); }
    private CompoundTag press(String action, Object... kv) {
        CompoundTag t = new CompoundTag();
        t.putString("site", site.key());
        for (int i = 0; i < kv.length; i += 2) {
            String k = (String) kv[i];
            if (kv[i + 1] instanceof Boolean b) t.putBoolean(k, b); else if (kv[i + 1] instanceof Integer n) t.putInt(k, n); else if (kv[i + 1] instanceof Long n) t.putLong(k, n); else if (kv[i + 1] instanceof UUID u) t.putUUID(k, u); else t.putString(k, kv[i + 1].toString());
        }
        CompoundTag out = BaseNet.ask(p, action, t);
        return out == null ? new CompoundTag() : out;
    }
    private CompoundTag page() { return press("auto.open").getCompound("auto"); }
    private String truth() { return page().getString("truth"); }
    private CompoundTag supply() { return page().getCompound("supply"); }
    private CompoundTag row(String label) { for (Tag t : page().getList("rows", 10)) if (((CompoundTag) t).getString("label").equals(label)) return (CompoundTag) t; return new CompoundTag(); }
    private String guns() { StringBuilder b = new StringBuilder(); for (Tag t : page().getList("guns", 10)) { CompoundTag x = (CompoundTag) t; b.append(x.getString("name")).append(' ').append(x.getInt("rounds")).append('/').append(x.getInt("max")).append(" store ").append(x.getInt("store")).append(": ").append(x.getString("who")).append("; "); } return b.toString(); }
    private long money() { return EconData.get(r.server).balance(ID); }
    private Rec rec(Unit u) { for (Rec x : d.units.values()) if (x.unit == u && site.contains(BlockPos.of(x.pos))) return x; return null; }
    private Rec sam() { return rec(Unit.SAM); }
    private Rec bat() { return rec(Unit.BATTERY); }
    private AABB land() { return new AABB(BASE - 8, Y - 10, BASE - 8, BASE + 260, Y + 80, BASE + 140); }
    private List<AmmoRunner> men() { return AmmoRunner.all(ow).stream().filter(m -> ID.equals(m.ownerId())).toList(); }
    private int stored(Item it) { return AmmoStores.have(AmmoStores.of(ow, site), it); }
    /** Every missile of this kind there is, wherever it is just now. */
    private int all(Item it) {
        int n = stored(it) + AmmoStores.have(AmmoStores.of(ow, other), it) + Supply.onTheWay(r.server, site.key(), it);
        for (Rec x : d.units.values()) if (site.contains(BlockPos.of(x.pos)) && AirDefServer.round(x.unit) == it && !x.unit.radar()) n += x.rounds + x.queued;
        for (AmmoRunner m : men()) if (m.cargo().is(it)) n += m.cargo().getCount();
        for (ItemEntity e : ow.getEntitiesOfClass(ItemEntity.class, land())) if (e.getItem().is(it)) n += e.getItem().getCount();
        for (var l : CargoData.get(r.server).stores.getOrDefault(ID.toString(), java.util.Map.of()).values()) for (ItemStack s : l) if (s.is(it)) n += s.getCount();
        return n;
    }
    private AmmoRunner carrying(Item it) { return men().stream().filter(m -> m.isAlive() && m.cargo().is(it) && (m.work() == 3 || m.work() == 4)).findFirst().orElse(null); }
    private String men(String s) { StringBuilder b = new StringBuilder(s); for (AmmoRunner m : men()) b.append(" | ").append(m.rosterName()).append(' ').append(m.state()).append(" at ").append(m.blockPosition().toShortString()); return b.toString(); }

    // ------------------------------------------------------------------ an empty control center
    private void run() {
        r.limit(20 * 60 * 90);
        if (!r.check("the lanes are on", MilBase.on() && AirDef.on() && GuardSites.on())) { r.done(); return; }
        Bank.pay(r.server, ID, 60_000_000, "check");
        AirDefServer.TEST.put(ID, p);
        Supply.test(p, true);
        net.indcomplex.ship.heli.Heli.testPlayer(ID, p);
        deed = claim(-9643, BASE, 127, "autoload"); plant = claim(-9644, BASE + 200, 31, "autoplant");
        site = GuardSites.at(r.server, ID, new BlockPos(BASE + 5, Y + 1, BASE + 5));
        other = GuardSites.at(r.server, ID, new BlockPos(BASE + 205, Y + 1, BASE + 5));
        force(true);
        then(200, () -> {
            var res = Jobs.order(p, "ironbridge_construction", AirDef.CENTER, 0, Looks.of(AirDef.CENTER).get(0), 0, BASE + 64, BASE + 64, true, true);
            hall = ConstructData.get(ow).sites.values().stream().filter(s -> ID.equals(s.owner) && s.what.equals(AirDef.CENTER)).findFirst().orElse(null);
            if (!r.check("the hall stands", res.error() == null && hall != null, res.error())) { clean(); return; }
            Install.Target t = Install.targets(p).stream().filter(x -> x.site() == hall.id).findFirst().orElse(null);
            String no = t == null ? "no target" : Install.buyPackage(p, t, "ops", true);
            r.check("the operations room is bought", no.isEmpty(), no);
            until(1600, () -> InstallData.get(r.server).lines.values().stream().noneMatch(l -> l.site == hall.id), this::empty);
        });
    }
    private Claim claim(int id, int x, int size, String key) {
        Claim c = new Claim(Claim.Kind.DEED, id);
        c.x0 = x; c.z0 = BASE; c.x1 = x + size; c.z1 = BASE + size; c.y0 = Y + 1; c.y1 = Y + 9; c.owner = ID; c.ownerName = "AutoLoadCheck"; c.key = key;
        PropertyData.get(ow).deeds.add(c);
        return c;
    }
    private void force(boolean on) {
        if (on) { for (int x = (BASE - 32) >> 4; x <= (BASE + 260) >> 4; x++) for (int z = (BASE - 32) >> 4; z <= (BASE + 160) >> 4; z++) if (ow.setChunkForced(x, z, true)) forced.add(new long[]{x, z}); }
        else { for (long[] c : forced) ow.setChunkForced((int) c[0], (int) c[1], false); forced.clear(); }
    }

    private void empty() {
        CrewLink.forget();
        t0 = ow.getGameTime();
        String t = truth();
        r.check("an empty control center: everything that is missing stands in one line", !page().getBoolean("ok") && t.contains("radar") && t.contains("launcher") && t.contains("radar operator") && t.contains("battery operator") && t.contains("missile loader") && t.contains("store") && t.contains("restock") && t.contains("fire mode"), t + ", store: " + row("Store").getString("text"));
        String bare = "";
        for (Tag x : page().getList("rows", 10)) { CompoundTag c = (CompoundTag) x; if (!c.getBoolean("ok") && c.getString("fix").isEmpty()) bare += c.getString("label") + " "; }
        r.check("every red line has its button", bare.isEmpty(), bare);
        if (!row("Power").getBoolean("ok")) TownPower.setSubscribed(p, TownPower.key(deed), true);   // the button of the app Town power
        AirSpots.page(p, deed, "", true, true);
        until(2400, () -> AirSpots.state(ow, deed, List.of(deed), true).stream().filter(s -> s.state().equals("free")).count() > 2, this::units);
    }
    private void units() {
        buy("sam_launcher"); buy(AirDef.ARRAY_RADAR); buy(AirDef.BATTERY);
        until(12000, () -> sam() != null && bat() != null && rec(Unit.ARRAY) != null, () -> {
            if (!r.check("radar and both launchers are delivered", sam() != null && bat() != null && rec(Unit.ARRAY) != null, d.units.size())) { clean(); return; }
            r.check("new launchers are empty", sam().rounds == 0 && bat().rounds == 0);
            hires();
        });
    }
    private void buy(String item) {
        String say = "no free place " + AirSpots.state(ow, deed, List.of(deed), true);
        for (AirSpots.Spot s : AirSpots.state(ow, deed, List.of(deed), true)) if (s.state().equals("free")) { var o = AirSpots.buy(p, deed, s.n(), item, "", AirSpots.price(item) + s.work()); say = o.ok() ? "" : o.say(); if (o.ok()) break; }
        r.check("bought: " + item, say.isEmpty(), say);
    }
    private void hires() {
        long m = money();
        CompoundTag fix = row("Missile loader");
        r.check("the loader has a button with his price", fix.getString("act").equals("hire.crew_loader") && fix.getLong("price") == 2000, fix);
        for (String s : new String[]{"crew_radar", "crew_battery", "crew_loader", "crew_loader"}) { CompoundTag o = press("crew.hire", "role", s); r.check("hired: " + s, o.getBoolean("ok"), o.getString("say")); }
        r.check("the four cost their price", m - money() == 2500 + 3000 + 2000 + 2000, m - money());
        m = money();
        CompoundTag o = press("auto.store", "price", 1L);
        r.check("a store at a wrong price costs nothing", !o.getBoolean("ok") && money() == m && AmmoStores.of(ow, site).isEmpty(), o.getString("say"));
        long price = row("Store").getLong("price");
        o = press("auto.store", "price", price);
        r.check("the store stands and costs what the button says", o.getBoolean("ok") && m - money() == price, o.getString("say") + " " + (m - money()) + " of " + price);
        m = money();
        press("auto.limit", "n", 25_000L);
        press("auto.on", "on", true);
        long left = m, each = AirSupply.price(true);
        then(260, () -> {
            r.check("it is a store now", AmmoStores.of(ow, site).size() == 1 && row("Store").getBoolean("ok"), row("Store"));
            String note = supply().getString("note");
            r.check("a daily limit below the price says so and is kept", each <= 25_000 || note.contains("daily limit") && left - money() <= 25_000, note + " spent " + (left - money()) + ", prices " + AirSupply.price(false) + " " + each);
            press("auto.limit", "n", 10_000_000L);
            until(4000, () -> { String t = truth(); return t.equals("Runs by itself") || t.equals("Still to do: fire mode"); }, () -> {
                CompoundTag f = press("auto.fire");
                r.check("Set Automatic", f.getBoolean("ok"), f.getString("say"));
                r.check("RUNS BY ITSELF, with nothing but the buttons", page().getBoolean("ok") && truth().equals("Runs by itself"), truth() + " after " + (ow.getGameTime() - t0) / 20 + " s");
                filled(left);
            });
        });
    }
    private void filled(long before) {
        until(20000, () -> sam().rounds == 4 && bat().rounds == 8 && Supply.onTheWay(r.server, site.key(), small) + Supply.onTheWay(r.server, site.key(), big) == 0 && stored(small) == 8 && stored(big) == 8, () -> {
            r.check("nobody got stuck on open ground", men().stream().allMatch(m -> m.lost == 0), men(""));
                r.check("two loaders fill both launchers and the restock fills the store again", sam().rounds == 4 && bat().rounds == 8 && stored(small) == 8 && stored(big) == 8, guns() + men(""));
            long paid = before - money(), due = 12 * AirSupply.price(false) + 16 * AirSupply.price(true);
            r.check("28 missiles paid at the price of the station, 28 there", paid == due && all(small) == 12 && all(big) == 16, paid + " of " + due + ", " + all(small) + " + " + all(big));
            r.check("bought ones stay marked in the store, no order takes them", AmmoStores.dumps(ow, site).get(0).take(small, 1).getComponentsPatch().isEmpty() == false);   // one taken here on purpose
            fire();
        });
    }

    // ------------------------------------------------------------------ fires until empty
    private void fire() {
        press("auto.on", "on", false);
        int had = all(small);
        foe = Vehicles.HEAVY_HELI.get().create(ow);   // 043 guns: one missile brings a light helicopter down, this one takes two and pin() heals it
        Vec3 at = Vec3.atCenterOf(BlockPos.of(sam().pos)).add(80, 60, 20);
        foe.moveTo(at.x, at.y, at.z, 0, 0);
        ow.addFreshEntity(foe);
        foe.addTag("indc_raider");
        pin(foe, at);
        boolean[] dry = {false};
        long start = ow.getGameTime();
        until(9000, () -> { dry[0] |= sam().rounds == 0; return dry[0] && stored(small) <= 1; }, () -> {
            int shot = had - all(small);
            r.check("in a fight the launcher fires until it is empty and is filled again by the loader", dry[0] && shot >= 5, shot + " fired in " + (ow.getGameTime() - start) / 20 + " s, " + guns());
            foe.discard();
            press("auto.on", "on", true);
            until(9000, () -> sam().rounds == 4 && bat().rounds == 8 && stored(small) == 8 && stored(big) == 8, () -> {
                r.check("after it everything is full again, nobody helped", sam().rounds == 4 && bat().rounds == 8 && stored(small) == 8, guns());
                own();
            });
        });
    }
    private void pin(VehicleBase e, Vec3 at) { if (!over && !e.isRemoved()) { e.setPos(at); e.setDeltaMovement(0.1, 0, 0); e.setOnGround(false); e.setHealth(e.maxHealth()); r.after(1, () -> pin(e, at)); } }

    // ------------------------------------------------------------------ where the missiles come from
    private void own() {
        BlockPos chest = new BlockPos(BASE + 210, Y + 1, BASE + 8);
        ow.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        ((ChestBlockEntity) ow.getBlockEntity(chest)).setItem(3, new ItemStack(small, 3));
        CargoData.get(r.server).insert(ID.toString(), "bay:check", new ItemStack(small, 2), 9);
        long m = money();
        int had = all(small);
        press("auto.keep", "kind", 0, "n", 13);
        until(2400, () -> stored(small) == 13, () -> {
            r.check("own missiles from another site and the warehouse come first and cost nothing", stored(small) == 13 && money() == m && all(small) == had, stored(small) + ", money " + (m - money()) + ", " + all(small) + " of " + had);
            // the daily limit
            long each = AirSupply.price(false), spent = supply().getLong("spent");
            press("auto.limit", "n", spent + each + each / 2);
            press("auto.keep", "kind", 0, "n", 16);
            long m2 = money();
            until(1500, () -> stored(small) == 14 && !supply().getString("note").isEmpty(), () -> then(200, () -> {
                r.check("at the daily limit it buys one and stops", stored(small) == 14 && m2 - money() == each && supply().getString("note").contains("Daily limit"), stored(small) + " " + (m2 - money()) + " " + supply().getString("note"));
                r.check("and the page says restock is what is missing", truth().equals("Still to do: restock"), truth());
                // no money
                press("auto.limit", "n", 10_000_000L);
                long rest = money();
                EconData.get(r.server).add(ID, -rest + 5, "check", Bank.day(r.server));
                then(260, () -> {
                    r.check("an empty account buys nothing and says so", money() == 5 && stored(small) == 14 && supply().getString("note").contains("Not enough money"), money() + " " + supply().getString("note"));
                    EconData.get(r.server).add(ID, rest - 5, "check", Bank.day(r.server));
                    press("auto.keep", "kind", 0, "n", 48);
                    until(3000, () -> stored(small) == 48, () -> { press("auto.on", "on", false); wall(); });
                });
            }));
        });
    }

    // ------------------------------------------------------------------ what can go wrong
    private void ring(boolean on) {
        BlockPos o = BlockPos.of(sam().pos);
        for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++) if (Math.max(Math.abs(x), Math.abs(z)) == 8) for (int y = 0; y < 3; y++) if (ow.getBlockState(o.offset(x, y, z)).is(on ? Blocks.AIR : Blocks.STONE_BRICKS)) ow.setBlockAndUpdate(o.offset(x, y, z), (on ? Blocks.STONE_BRICKS : Blocks.AIR).defaultBlockState());
    }
    private void wall() {
        ring(true);
        sam().rounds = 0;
        int had = all(small);
        boolean[] said = {false};
        long start = ow.getGameTime();
        until(6000, () -> { said[0] |= guns().contains("Stone Bricks"); return sam().rounds == 4; }, () -> {
            r.check("a wall all round: the page names it, then he steps over it", said[0] && sam().rounds == 4 && all(small) == had, said[0] + " " + sam().rounds + " " + (ow.getGameTime() - start) / 20 + " s, " + all(small) + " of " + had);
            ring(false);
            killed();
        });
    }
    private void killed() {
        sam().rounds = 0;
        int had = all(small);
        until(4000, () -> carrying(small) != null, () -> {
            AmmoRunner m = carrying(small);
            if (!r.check("one is on his way with missiles", m != null, men(""))) { clean(); return; }
            m.hurt(ow.damageSources().genericKill(), 1000);
            then(40, () -> {
                r.check("killed on the way: nothing lost, nothing doubled", all(small) == had, all(small) + " of " + had);
                r.check("a replacement is on the list", g.tickets.stream().anyMatch(k -> k.kind.equals("crew_loader") && ID.equals(k.owner)));
                until(4000, () -> sam().rounds == 4, () -> { r.check("the other one takes over", sam().rounds == 4 && all(small) == had, guns() + men("")); fired(); });
            });
        });
    }
    private void fired() {
        for (ItemEntity e : ow.getEntitiesOfClass(ItemEntity.class, land())) e.discard();
        sam().rounds = 0;
        int had = all(small);
        until(4000, () -> carrying(small) != null, () -> {
            AmmoRunner m = carrying(small);
            if (!r.check("one is on his way again", m != null, men(""))) { clean(); return; }
            CompoundTag o = press("crew.dismiss", "staff", m.getUUID());
            then(20, () -> {
                r.check("let go on the way: his missiles are back in the store", o.getBoolean("ok") && m.isRemoved() && all(small) == had, o.getString("say") + " " + all(small) + " of " + had);
                press("crew.hire", "role", "crew_loader");
                unload();
            });
        });
    }
    private void unload() {
        int had = all(small);
        until(4000, () -> carrying(small) != null, () -> {
            AmmoRunner m = carrying(small);
            if (!r.check("a new one carries", m != null, men(""))) { clean(); return; }
            UUID id = m.getUUID();
            int with = m.cargo().getCount();
            Supply.again(r.server);
            CompoundTag nbt = m.saveWithoutId(new CompoundTag());
            AmmoRunner copy = net.indcomplex.garrison.Garrison.RUNNER.get().create(ow);
            copy.load(nbt);
            r.check("written down and read again he has the same missiles, target and job", copy.saveWithoutId(new CompoundTag()).getCompound("Load").equals(nbt.getCompound("Load")) && nbt.contains("Dev") && copy.loader(), nbt.getCompound("Load"));
            force(false);
            until(2400, () -> ow.getEntity(id) == null, () -> {
                boolean gone = ow.getEntity(id) == null;
                force(true);
                until(6000, () -> sam().rounds == 4, () -> {
                    r.check("land unloaded while he carried " + with + ": he comes back and goes on", gone && sam().rounds == 4 && all(small) == had, gone + " " + sam().rounds + " " + all(small) + " of " + had + men(""));
                    broken();
                });
            });
        });
    }
    private void broken() {
        sam().rounds = 0;
        int had = all(small);
        until(4000, () -> carrying(small) != null, () -> {
            BlockPos at = BlockPos.of(sam().pos);
            var was = ow.getBlockState(at);
            ow.destroyBlock(at, false);
            until(3000, () -> men().stream().allMatch(m -> m.cargo().isEmpty()), () -> {
                r.check("launcher taken away while missiles are on the way: they go back into the store", sam() == null && stored(small) == had && all(small) == had, stored(small) + " " + all(small) + " of " + had);
                ow.setBlockAndUpdate(at, was);
                until(400, () -> sam() != null, () -> until(4000, () -> carrying(small) != null, this::noStore));
            });
        });
    }
    private void noStore() {
        int had = all(small);
        BlockPos at = AmmoStores.dumps(ow, site).get(0).at();
        int store = stored(small) + stored(big);
        ow.removeBlock(at, false);
        then(40, () -> {
            int lie = 0;
            for (ItemEntity e : ow.getEntitiesOfClass(ItemEntity.class, land())) if (AirSupply.isMissile(e.getItem().getItem())) lie += e.getItem().getCount();
            r.check("dump broken while missiles are on the way: its stock lies there, all counted", all(small) == had && lie == store && store > 0, all(small) + " of " + had + ", " + lie + " lie, " + store + " were in it");
            for (ItemEntity e : ow.getEntitiesOfClass(ItemEntity.class, land())) e.discard();
            until(4000, () -> men().stream().allMatch(m -> m.cargo().isEmpty()), () -> {
                sam().rounds = 4; bat().rounds = 8;
                String page = row("Store").getString("text");
                CompoundTag o = press("auto.store", "price", row("Store").getLong("price"));
                r.check("the page says the store is missing and builds a new one", page.startsWith("No Ammo Dump") && o.getBoolean("ok"), page + " " + o.getString("say"));
                refund();
            });
        });
    }
    private void refund() {
        press("auto.keep", "kind", 0, "n", stored(small) + 2);
        press("auto.keep", "kind", 1, "n", 0);
        press("auto.on", "on", true);
        long m = money(), spent = supply().getLong("spent"), each = AirSupply.price(false), day = Bank.day(r.server);
        until(400, () -> money() < m, () -> {
            press("auto.on", "on", false);
            r.check("two ordered", m - money() == 2 * each && Supply.onTheWay(r.server, site.key(), small) == 2, m - money());
            for (AmmoStores.Store s : AmmoStores.of(ow, site)) ow.removeBlock(s.at(), false);
            until(7600, () -> money() == m, () -> {
                r.check("no store left when they arrive: the money goes back, also off the daily sum", money() == m && Supply.onTheWay(r.server, site.key(), small) == 0 && (Bank.day(r.server) != day || supply().getLong("spent") == spent), (m - money()) + " way " + Supply.onTheWay(r.server, site.key(), small) + " spent " + supply().getLong("spent") + " before " + spent + " day " + day + " " + Bank.day(r.server));
                more();
            });
        });
    }

    private AmmoDumpBE dump(BlockPos at) {
        ow.setBlockAndUpdate(at, net.indcomplex.garrison.Garrison.AMMO_DUMP.get().defaultBlockState());
        AmmoDumpBE b = (AmmoDumpBE) ow.getBlockEntity(at);
        b.setOwner(ID);
        return b;
    }
    private int near(Rec x, Item it) { return AmmoStores.have(AmmoStores.of(ow, site).stream().filter(s -> s.far(BlockPos.of(x.pos)) <= AmmoStores.REACH).toList(), it); }
    private void more() {
        for (AmmoRunner m : men()) m.dismiss();
        sam().rounds = 4; bat().rounds = 8;
        BlockPos a = BlockPos.of(sam().pos), b = BlockPos.of(bat().pos), corner = null;
        for (BlockPos q : new BlockPos[]{new BlockPos(BASE + 3, Y + 1, BASE + 3), new BlockPos(BASE + 124, Y + 1, BASE + 3), new BlockPos(BASE + 3, Y + 1, BASE + 124), new BlockPos(BASE + 124, Y + 1, BASE + 124)})
            if (corner == null || Math.max(q.distSqr(a), q.distSqr(b)) > Math.max(corner.distSqr(a), corner.distSqr(b))) corner = q;
        dump(corner);
        then(20, this::second);
    }
    private void second() {
        CompoundTag row = row("Store");
        r.check("a store too far away: the row says for which launcher and builds one near it", !row.getBoolean("ok") && row.getString("text").startsWith("Too far from") && row.getString("act").equals("auto.store") && row.getLong("price") > 0, row);
        CompoundTag o = press("auto.store", "price", row.getLong("price"));
        long m = money();
        CompoundTag twice = press("auto.store", "price", row.getLong("price"));
        r.check("pressed twice in a row it is built and paid once", !twice.getBoolean("ok") && money() == m, twice.getString("say"));
        then(20, () -> stands(o));
    }
    private void stands(CompoundTag o) {
        r.check("a second store stands, the row is green", o.getBoolean("ok") && AmmoStores.dumps(ow, site).size() == 2 && row("Store").getBoolean("ok"), o.getString("say") + " " + row("Store"));
        press("auto.keep", "kind", 0, "n", 2); press("auto.keep", "kind", 1, "n", 1);
        press("auto.on", "on", true);
        until(2400, () -> near(sam(), small) >= 2 && near(bat(), big) >= 1, () -> {
            r.check("goods arrive where the launcher can be loaded from", near(sam(), small) >= 2 && near(bat(), big) >= 1, near(sam(), small) + " " + near(bat(), big) + " " + guns());
            press("auto.keep", "kind", 1, "n", 0);
            r.check("Keep 0 is never green", !page().getBoolean("ok") && row("Restock").getString("text").startsWith("Keeps 0"), truth() + " / " + row("Restock"));
            bases();
        });
    }
    private void bases() {
        BlockPos chest = new BlockPos(BASE + 210, Y + 1, BASE + 8), gun = new BlockPos(BASE + 216, Y + 1, BASE + 20);
        ow.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        ((ChestBlockEntity) ow.getBlockEntity(chest)).setItem(0, new ItemStack(small, 5));
        ow.setBlockAndUpdate(gun, net.indcomplex.military.Mil.SAM.get().defaultBlockState());
        until(600, () -> d.units.containsKey(gun.asLong()), () -> {
            long m = money();
            press("auto.keep", "kind", 0, "n", stored(small) + 2);
            until(1500, () -> money() < m, () -> {
                int left = AmmoStores.have(AmmoStores.of(ow, other), small);
                r.check("another base with a launcher keeps its missiles", d.units.containsKey(gun.asLong()) && left == 5 && money() < m, left + " left, paid " + (m - money()));
                press("auto.on", "on", false);
                ow.removeBlock(gun, false); d.units.remove(gun.asLong()); ow.removeBlock(chest, false);
                neighbour();
            });
        });
    }
    private void neighbour() {
        Claim c = new Claim(Claim.Kind.DEED, -9645);
        c.x0 = BASE + 232; c.z0 = BASE; c.x1 = BASE + 250; c.z1 = BASE + 31; c.y0 = Y + 1; c.y1 = Y + 9; c.owner = new UUID(1, 2); c.ownerName = "neighbour"; c.key = "autonext";
        PropertyData.get(ow).deeds.add(c);
        AmmoRunner m = AmmoRunner.create(ow, new BlockPos(BASE + 231, Y + 1, BASE + 10), ID, null, "crew_loader");
        AABB truck = new AABB(BASE + 229, Y + 1, BASE + 4, BASE + 232, Y + 2, BASE + 17);
        BlockPos at = m.placeAt(ow, new BlockPos(BASE + 230, Y + 1, BASE + 10), truck);
        r.check("a launcher at the border: he stands on his own land", at != null && other.contains(at), at);
        m.dismiss();
        PropertyData.get(ow).deeds.remove(c);
        partners();
    }
    private void partners() {
        ServerPlayer q = FakePlayerFactory.get(ow, new com.mojang.authlib.GameProfile(new UUID(0xA0710ADL, 44), "AutoLoadMate"));
        BizData bd = BizData.get(r.server);
        BizData.Biz one = new BizData.Biz(), two = new BizData.Biz();
        one.id = "chk_auto1"; one.name = "Check One"; one.members.put(ID, BizData.OWNER); one.members.put(q.getUUID(), BizData.PARTNER);
        two.id = "chk_auto2"; two.name = "Check Two"; two.balance = 1_000_000; two.members.put(ID, BizData.OWNER);
        bd.biz.put(one.id, one); bd.biz.put(two.id, two);
        plant.biz = one.id;
        Bank.pay(r.server, q.getUUID(), 777, "check");
        GuardSites.Site firm = GuardSites.at(r.server, ID, new BlockPos(BASE + 205, Y + 1, BASE + 5));
        boolean a = act(p, firm, "auto.on", true).getBoolean("ok");
        r.check("a partner pays with his own money: the other one cannot raise it, and does not see how much he has", a && !limit(q, firm).getBoolean("ok") && sup(q, firm).getBoolean("other") && !sup(q, firm).contains("money"), sup(q, firm));
        act(p, firm, "auto.on", false);
        r.check("switched off, the other one sees his own account", sup(q, firm).getLong("money") == 777 && sup(q, firm).getString("account").equals("own money"), sup(q, firm).getString("account") + " " + sup(q, firm).getLong("money"));
        act(q, firm, "auto.on", true);
        r.check("whoever switches it on pays", !sup(q, firm).getBoolean("other") && sup(p, firm).getBoolean("other"), sup(p, firm).getString("account"));
        act(q, firm, "auto.on", false);
        CompoundTag t = new CompoundTag(); t.putString("site", firm.key()); t.putString("biz", two.id);
        BaseNet.ask(p, "auto.pay", t);
        act(p, firm, "auto.on", true);
        r.check("money of a company he has no say in: he cannot raise it either", !limit(q, firm).getBoolean("ok") && limit(p, firm).getBoolean("ok") && sup(p, firm).getString("account").equals("Check Two"), sup(p, firm).getString("account"));
        act(q, firm, "auto.on", false); act(q, firm, "auto.on", true);
        r.check("after off and on it is his own money", sup(q, firm).getString("account").equals("own money") && two.balance == 1_000_000, sup(q, firm).getString("account"));
        Supply.forget(r.server, firm.key());
        plant.biz = "";
        bd.biz.remove(one.id); bd.biz.remove(two.id); bd.setDirty();
        EconData.get(r.server).add(q.getUUID(), -EconData.get(r.server).balance(q.getUUID()), "check", Bank.day(r.server));
        clean();
    }
    private static CompoundTag act(ServerPlayer who, GuardSites.Site s, String action, boolean on) { CompoundTag t = new CompoundTag(); t.putString("site", s.key()); t.putBoolean("on", on); CompoundTag o = BaseNet.ask(who, action, t); return o == null ? new CompoundTag() : o; }
    private static CompoundTag limit(ServerPlayer who, GuardSites.Site s) { CompoundTag t = new CompoundTag(); t.putString("site", s.key()); t.putLong("n", 10_000_000L); CompoundTag o = BaseNet.ask(who, "auto.limit", t); return o == null ? new CompoundTag() : o; }
    private static CompoundTag sup(ServerPlayer who, GuardSites.Site s) { return act(who, s, "auto.open", false).getCompound("auto").getCompound("supply"); }

    private void clean() {
        if (over) return;
        over = true;
        try {
            if (foe != null) foe.discard();
            for (AmmoRunner m : men()) m.dismiss();
            for (UUID id : List.copyOf(g.roster.keySet())) if (ID.equals(g.roster.get(id).getUUID("o"))) { if (ow.getEntity(id) instanceof CrewMember m) m.dismiss(); g.forget(id); }
            g.tickets.removeIf(k -> ID.equals(k.owner)); g.setDirty();
            Supply.forget(r.server, site.key()); Supply.test(p, false);
            CargoData.get(r.server).stores.remove(ID.toString());
            for (Rec x : List.copyOf(d.units.values())) if (site.contains(BlockPos.of(x.pos))) { for (BlockPos q : BlockPos.betweenClosed(BlockPos.of(x.pos), BlockPos.of(x.pos).offset(12, 6, 12))) if (!ow.getBlockState(q).isAir()) ow.setBlock(q, Blocks.AIR.defaultBlockState(), 18); d.units.remove(x.pos); }
            d.spots.remove(deed.id); d.setDirty();
            if (hall != null) {
                InstallData.get(r.server).lines.values().removeIf(l -> l.site == hall.id);
                for (BlockPos q : BlockPos.betweenClosed(BASE + 30, Y + 1, BASE + 30, BASE + 100, Y + 40, BASE + 100)) if (!ow.getBlockState(q).isAir()) ow.setBlock(q, Blocks.AIR.defaultBlockState(), 18);
                ConstructData.get(ow).sites.remove(hall.id); ConstructData.get(ow).setDirty();
            }
            for (AmmoStores.Store s : AmmoStores.of(ow, site)) ow.removeBlock(s.at(), false);
            ow.removeBlock(new BlockPos(BASE + 210, Y + 1, BASE + 8), false);
            for (Entity e : ow.getEntitiesOfClass(ItemEntity.class, land())) e.discard();
        } catch (Throwable t) { net.indcomplex.IndComplex.LOG.error("[autoload check] clean", t); }
        PropertyData.get(ow).deeds.remove(deed); PropertyData.get(ow).deeds.remove(plant); PropertyData.get(ow).setDirty();
        AirDefServer.TEST.remove(ID);
        net.indcomplex.ship.heli.Heli.testPlayer(ID, null);
        EconData.get(r.server).add(ID, -money(), "check", Bank.day(r.server));
        force(false);
        r.done();
    }
}
