/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

import net.indcomplex.airdef.AirDef;
import net.indcomplex.airdef.AirSpots;
import net.indcomplex.airdef.AirSupply;
import net.indcomplex.campus.Account;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.garrison.AmmoDumpBE;
import net.indcomplex.garrison.AmmoRunner;
import net.indcomplex.garrison.AmmoStores;
import net.indcomplex.garrison.Garrison;
import net.indcomplex.garrison.GuardSites;
import net.indcomplex.hq.Outcome;
import net.indcomplex.power.PowerGrid;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 043: the page "Automation": everything the launchers of one site need to fire and to be filled again without the owner, each missing thing with its button. */
public final class Automation {
    private Automation() {}

    static long storePrice(net.minecraft.server.MinecraftServer s) { return Math.max(12_000, Prices.spotPrice(Prices.ind("ammo_dump"), Bank.day(s))); }

    static Outcome act(ServerPlayer p, GuardSites.Site site, String action, CompoundTag t) {
        return switch (action) {
            case "auto.store" -> store(p, site, t.getLong("price"));
            case "auto.fire" -> {
                BlockPos c = CrewLink.center(p.server.overworld(), site);
                if (c == null) yield Outcome.no("There is no control center on this site.");
                String say = AirSupply.automatic(p, site, c);
                yield say.endsWith("now.") ? Outcome.yes(say) : Outcome.no(say);
            }
            default -> Supply.act(p, site, action, t);
        };
    }

    // ------------------------------------------------------------------ an ammo dump, set up near the launchers
    /** site -> when one was set up: it counts as a store only a moment later */
    private static final java.util.Map<String, Long> BUILT = new java.util.HashMap<>();
    private static Outcome store(ServerPlayer p, GuardSites.Site site, long shown) {
        ServerLevel lv = p.server.overworld();
        Long last = BUILT.get(site.key());
        if (last != null && lv.getGameTime() >= last && lv.getGameTime() - last < 20) return Outcome.no("It has just been set up. One moment.");
        if (!Supply.boss(p.server, site, p.getUUID())) return Outcome.no("Only the owner or a partner of the company can put a store here.");
        if (!AmmoStores.of(lv, site).isEmpty() && covered(lv, site)) return Outcome.no("Every launcher here has a store near enough already.");
        long price = storePrice(p.server);
        if (shown != price) return Outcome.no("The price is " + Money.fmt(price) + " now. Press again.");
        BlockPos at = place(lv, site);
        if (at == null) return Outcome.no("No free flat ground of 3 x 3 blocks near the launchers. Stand there or make room.");
        Account a = Account.charge(p, price, "Ammo Dump for " + site.name());
        if (a == null) return Outcome.no("Not enough money: an Ammo Dump costs " + Money.fmt(price) + ".");
        if (!lv.setBlockAndUpdate(at, Garrison.AMMO_DUMP.get().defaultBlockState()) || !(lv.getBlockEntity(at) instanceof AmmoDumpBE b)) { a.refund(p.server, price, "Ammo Dump could not be set up"); return Outcome.no("It could not be set up there. Money back."); }
        b.setOwner(p.getUUID());
        BUILT.put(site.key(), lv.getGameTime());
        return Outcome.yes("The Ammo Dump stands at " + at.toShortString() + ". Put missiles in, or switch on Restock.");
    }
    private static boolean near(List<AmmoStores.Store> stores, AirSupply.Row g) { return stores.stream().anyMatch(s -> s.far(BlockPos.of(g.pos())) <= AmmoStores.REACH); }
    /** Every launcher has a store it can be loaded from. */
    private static boolean covered(ServerLevel lv, GuardSites.Site site) { List<AmmoStores.Store> stores = AmmoStores.of(lv, site); return AirSupply.launchers(lv, site).stream().allMatch(g -> near(stores, g)); }
    /** Free ground with room to walk round it, 12 to 30 blocks from a launcher (clear of the truck), on no numbered place. Only air is replaced. */
    static BlockPos place(ServerLevel lv, GuardSites.Site site) {
        List<int[]> kept = AirSpots.areas(lv.getServer());
        List<BlockPos> from = new ArrayList<>();
        List<AmmoStores.Store> stores = AmmoStores.of(lv, site);
        for (AirSupply.Row r : AirSupply.launchers(lv, site)) if (!near(stores, r)) from.add(BlockPos.of(r.pos()));   // the ones without a store near enough
        BlockPos center = CrewLink.center(lv, site);
        if (from.isEmpty() && center != null) from.add(center);
        for (BlockPos o : from) for (int d = 12; d <= 30; d++) for (int i = -d; i <= d; i += 2) for (int side = 0; side < 4; side++) {
            int x = o.getX() + (side == 0 ? i : side == 1 ? i : side == 2 ? d : -d), z = o.getZ() + (side == 0 ? d : side == 1 ? -d : i);
            BlockPos q = free(lv, site, kept, x, z);
            if (q != null && Math.abs(q.getY() - o.getY()) <= 6) return q;
        }
        return null;
    }
    private static BlockPos free(ServerLevel lv, GuardSites.Site site, List<int[]> kept, int x, int z) {
        for (int[] a : kept) if (x >= a[0] - 1 && x <= a[2] + 1 && z >= a[1] - 1 && z <= a[3] + 1) return null;
        int y = Integer.MIN_VALUE;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            if (!site.contains(x + dx, z + dz) || !ChunkGate.has(lv, new BlockPos(x + dx, 64, z + dz))) return null;
            int h = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x + dx, z + dz);
            if (y != Integer.MIN_VALUE && h != y) return null;
            y = h;
            BlockPos u = new BlockPos(x + dx, h - 1, z + dz);
            if (!lv.getBlockState(u).isCollisionShapeFullBlock(lv, u) || !lv.getBlockState(u.above()).isAir() || !lv.getBlockState(u.above(2)).isAir()) return null;
        }
        return new BlockPos(x, y, z);
    }

    // ------------------------------------------------------------------ the page
    private record Row(String label, boolean ok, String text, String fix, String act, long price) {}

    /** "auto" {truth, ok, rows[{label, ok, text, fix, act, price}], guns[{name, rounds, max, store, ok, who}], supply{}}. act = an action of this page, or "go.xxx" = another page. */
    static void view(ServerPlayer p, GuardSites.Site site, CompoundTag all) {
        ServerLevel lv = p.server.overworld();
        CompoundTag t = new CompoundTag();
        if (!AirDef.on()) { t.putString("truth", AirDef.OFF_TEXT); all.put("auto", t); return; }
        BlockPos center = CrewLink.center(lv, site);
        List<AirSupply.Row> guns = AirSupply.launchers(lv, site);
        List<AmmoStores.Store> stores = AmmoStores.of(lv, site);
        List<AmmoRunner> men = AmmoRunner.on(lv, site);
        CompoundTag sup = Supply.view(p, site, stores);
        List<Row> rows = new ArrayList<>();
        if (center == null) rows.add(new Row("Control center", false, "None found here. Order the Command Center Hall" + hall() + ", and its Operations room with it", "Order", "go.build", 0));
        boolean power = center != null && PowerGrid.powered(lv, center);
        rows.add(new Row("Power", power, power ? "On" : center == null ? "Needs the control center first" : "The control center has no power", power ? "" : "Power", "go.power", 0));
        String radar = AirSupply.radar(lv, site);
        rows.add(new Row("Radar", radar.isEmpty(), radar.isEmpty() ? "Works" : radar + (radar.contains("no power") || radar.contains("asleep") || radar.contains("off") ? "" : ". " + (radar.startsWith("The big") ? "" : AirSupply.offer("radar_dish") + " or ") + AirSupply.offer(AirDef.ARRAY_RADAR)), radar.isEmpty() ? "" : radar.contains("no power") ? "Power" : "Buy", radar.contains("no power") ? "go.power" : "go.spots", 0));
        long asleep = guns.stream().filter(AirSupply.Row::asleep).count();
        boolean gun = !guns.isEmpty() && asleep == 0;
        rows.add(new Row("Launcher", gun, guns.isEmpty() ? "None here. " + AirSupply.offer("sam_launcher") + " or " + AirSupply.offer(AirDef.BATTERY) : asleep > 0 ? asleep + " of " + guns.size() + " asleep: nobody is near" : guns.size() + (guns.size() == 1 ? " stands ready" : " stand ready"), gun ? "" : guns.isEmpty() ? "Buy" : "Way", guns.isEmpty() ? "go.spots" : "go.way", 0));
        crew(p, site, lv, center, CrewRole.RADAR, rows);
        crew(p, site, lv, center, CrewRole.BATTERY, rows);
        crew(p, site, lv, center, CrewRole.LOADER, rows);
        boolean near = !stores.isEmpty() && guns.stream().allMatch(g -> near(stores, g));
        rows.add(new Row("Store", near, near ? stores.size() == 1 ? stores.get(0).name() + " at " + stores.get(0).at().toShortString() : stores.size() + " stores, dumps and racks" : stores.isEmpty() ? "No Ammo Dump, and no rack or chest that has held missiles" : "Too far from " + guns.stream().filter(g -> !near(stores, g)).map(AirSupply.Row::name).collect(java.util.stream.Collectors.joining(", ")) + ", " + AmmoStores.REACH + " blocks at most. Another one goes up near it",
                near ? "" : "Build", "auto.store", near ? 0 : storePrice(p.server)));
        boolean on = sup.getBoolean("on"), fine = sup.getString("note").isEmpty();
        rows.add(new Row("Restock", on && fine, !on ? "Off: nobody refills the store" : fine ? "On, " + Money.fmt(sup.getLong("spent")) + " of " + Money.fmt(sup.getLong("limit")) + " spent today" : sup.getString("note"), on && fine ? "" : on ? "Settings" : "Set up", "go.supply", 0));
        long auto = guns.stream().filter(AirSupply.Row::auto).count();
        boolean fire = !guns.isEmpty() && auto == guns.size();
        rows.add(new Row("Fire mode", fire, fire ? "Automatic" : guns.isEmpty() ? "Needs a launcher first" : auto + " of " + guns.size() + " on Automatic", fire ? "" : "Set Automatic", "auto.fire", 0));

        StringBuilder miss = new StringBuilder();
        ListTag l = new ListTag();
        for (Row r : rows) {
            if (!r.ok) miss.append(miss.isEmpty() ? "" : ", ").append(r.label.toLowerCase(Locale.ROOT));
            CompoundTag x = new CompoundTag();
            x.putString("label", r.label); x.putBoolean("ok", r.ok); x.putString("text", r.text); x.putString("fix", r.fix); x.putString("act", r.act); x.putLong("price", r.price);
            l.add(x);
        }
        t.put("rows", l);
        ListTag g = new ListTag();
        String bad = "";
        for (AirSupply.Row r : guns) {
            CompoundTag x = new CompoundTag();
            Item it = AirSupply.missile(r.battery());
            String[] who = who(lv, site, r, it, stores, men, sup.getList("kinds", 10).getCompound(r.battery() ? 1 : 0));
            if (!who[0].isEmpty() && bad.isEmpty()) bad = r.name() + ": " + who[1];
            x.putString("item", it.getDescription().getString()); x.putString("name", r.name()); x.putInt("rounds", r.rounds()); x.putInt("max", r.max()); x.putInt("store", AmmoStores.have(stores, it)); x.putBoolean("ok", who[0].isEmpty()); x.putString("who", who[1]);
            g.add(x);
        }
        t.put("guns", g);
        // green only when every launcher is full or gets its missiles too
        t.putBoolean("ok", miss.isEmpty() && bad.isEmpty());
        t.putString("truth", !miss.isEmpty() ? "Still to do: " + miss : bad.isEmpty() ? "Runs by itself" : bad);
        if (!guns.isEmpty()) t.putLong("way", guns.stream().filter(AirSupply.Row::asleep).findFirst().orElse(guns.get(0)).pos());
        t.put("supply", sup);
        all.put("auto", t);
    }

    /** What the cheapest firm asks for the small hall. */
    private static String hall() {
        var piece = net.indcomplex.construct.Catalogue.piece(AirDef.CENTER);
        long low = Long.MAX_VALUE;
        if (piece != null) for (var f : net.indcomplex.construct.Catalogue.firms()) if (f.facilities()) low = Math.min(low, net.indcomplex.construct.Catalogue.price(f, piece, 0));
        return low == Long.MAX_VALUE ? "" : ", from " + Money.fmt(low);
    }
    private static void crew(ServerPlayer p, GuardSites.Site site, ServerLevel lv, BlockPos center, CrewRole role, List<Row> rows) {
        boolean loader = role == CrewRole.LOADER;
        int have = Crew.have(p.server, site, role), work = loader ? AmmoRunner.working(lv, site) : center == null ? 0 : CrewLink.onDuty(lv, center, role);
        if (work > 0) rows.add(new Row(role.label, true, work + " at work", "", "", 0));
        else if (have > 0) rows.add(new Row(role.label, false, "Hired, but not at work. The crew list says why", "Crew", "go.crew", 0));
        else if (!loader && center == null) rows.add(new Row(role.label, false, "Needs the control center first", "Order", "go.build", 0));
        else rows.add(new Row(role.label, false, "Nobody hired, " + Money.fmt(role.wage) + " a day", "Hire", "hire." + role.id, role.hire));
    }

    /** {"" or "bad", who loads it or why nobody comes}. */
    private static String[] who(ServerLevel lv, GuardSites.Site site, AirSupply.Row r, Item it, List<AmmoStores.Store> stores, List<AmmoRunner> men, CompoundTag kind) {
        BlockPos at = BlockPos.of(r.pos());
        StringBuilder now = new StringBuilder();
        String bad = "";
        for (AmmoRunner m : men) if (at.equals(m.target())) {
            now.append(now.isEmpty() ? "" : ". ").append(m.rosterName()).append(": ").append(m.state());
            if (!m.blocked().isEmpty()) bad = "bad";
        }
        if (!now.isEmpty()) return new String[]{bad, now.toString()};
        if (r.asleep()) return new String[]{"bad", "Asleep: works when somebody is near"};
        if (r.rounds() >= r.max()) return new String[]{"", "Full"};
        if (r.bought() > 0) return new String[]{"", r.bought() + " bought at the station go in now"};
        if (men.isEmpty()) return new String[]{"bad", "No loader hired"};
        if (men.stream().noneMatch(AmmoRunner::ready)) return new String[]{"bad", "The loader does not work: " + men.get(0).state()};
        if (stores.isEmpty()) return new String[]{"bad", "No store on this site"};
        int way = kind.getInt("way");
        if (AmmoStores.have(stores, it) == 0) return kind.getBoolean("full") ? new String[]{"bad", "The store has none, and " + way + " wait outside: it is full of other things"} : way > 0 ? new String[]{"", "The store has none, " + way + " arrive in " + kind.getInt("in") + " s"} : new String[]{"bad", "The store has none"};
        double far = stores.stream().filter(s -> s.have(it) > 0).mapToDouble(s -> s.far(at)).min().orElse(0);
        if (far > AmmoStores.REACH) return new String[]{"bad", "Too far: the store is " + (int) far + " blocks away, " + AmmoStores.REACH + " at most"};
        return new String[]{"", "Next in line, the loader is busy or on his way"};
    }
}
