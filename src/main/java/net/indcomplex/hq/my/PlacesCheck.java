/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.hq.my;

import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Bank;
import net.indcomplex.hq.Row;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.turnkey.Spots;
import net.indcomplex.turnkey.Turnkey;
import net.indcomplex.turnkey.install.InstallData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

final class PlacesCheck {
    private PlacesCheck() {}

    private static ServerPlayer fake(ServerLevel lv, String name) {
        return FakePlayerFactory.get(lv, new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name));
    }

    private static Row find(CompoundTag page, String action) {
        for (Tag t : page.getList("rows", Tag.TAG_COMPOUND)) {
            Row r = Row.fromTag((CompoundTag) t);
            for (var a : r.actions()) if (a.id().equals(action)) return r;
        }
        return null;
    }

    private static void stock(Checks.Report r, ServerPlayer p, Claim c) {
        var site = net.indcomplex.mining.MineSites.all().get(0);
        var ore = net.indcomplex.mining.OreData.get(r.server);
        var data = net.indcomplex.cargo.CargoData.get(r.server);
        String acc = p.getUUID().toString(), key = net.indcomplex.mining.OreApi.key(site.id);
        var plot = new net.indcomplex.mining.OreData.Plot();
        plot.pad = "check_stockpad"; plot.site = site.id; plot.account = acc;
        ore.plots.put(plot.pad, plot);
        data.store(acc, key).add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64));
        data.store(acc, key).add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.RAW_IRON, 57));
        try {
            Places.Place q = null;
            for (Places.Place x : Places.list(p)) if (x.tokens.contains(plot.pad)) q = x;
            String page = q == null ? "" : Places.state(p, q, "NEEDS", "", true).getList("rows", Tag.TAG_COMPOUND).toString();
            r.check("a far mine lists its stone", page.contains("64 x Cobblestone") && page.contains("57 x Raw Iron") && page.contains("client:mine"));
            Places.Place land = null;
            for (Places.Place x : Places.list(p)) if (x.claim == c) land = x;
            r.check("land with nothing says where to look", land != null && Places.state(p, land, "NEEDS", "", true).getList("rows", Tag.TAG_COMPOUND).toString().contains("chests"));
        } finally {
            ore.plots.remove(plot.pad);
            data.stores.get(acc).remove(key);
        }
    }

    /** The cargo store of a Loading Bay is listed for the owner of the land and not for a partner on that one plot. */
    private static void partnerStock(Checks.Report r, ServerPlayer p, Claim c) {
        var data = net.indcomplex.cargo.CargoData.get(r.server);
        BlockPos bay = new BlockPos(c.x0 + 5, 70, c.z0 + 5);
        String acc = p.getUUID().toString(), id = net.indcomplex.cargo.Places.bayId(bay);
        UUID owner = c.owner, boss = UUID.nameUUIDFromBytes("places_boss".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        try {
            for (String a : new String[]{acc, boss.toString()}) {
                data.bays.computeIfAbsent(a, k -> new java.util.HashSet<>()).add(bay.asLong());
                data.store(a, id).add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COPPER_INGOT, 33));
            }
            r.check("the owner of land sees what is in its cargo store", bayPage(p, c).contains("33 x Copper Ingot"));
            c.owner = boss;
            c.partners.put(p.getUUID(), "places_owner");
            String page = bayPage(p, c);
            r.check("a partner on the plot does not", page.contains("not shown to partners") && !page.contains("Copper Ingot"));
        } finally {
            c.owner = owner;
            c.partners.remove(p.getUUID());
            for (String a : new String[]{acc, boss.toString()}) { data.bays.remove(a); data.stores.remove(a); }
        }
    }

    private static String bayPage(ServerPlayer p, Claim c) {
        for (Places.Place x : Places.list(p)) if (x.claim == c) return Places.state(p, x, "NEEDS", "", true).getList("rows", Tag.TAG_COMPOUND).toString();
        return "";
    }

    static void register() {
        Checks.add("places", r -> {
            ServerLevel ow = r.server.overworld();
            PlaceBook book = PlaceBook.get(r.server);
            long day = Bank.day(r.server);

            book.add("test:a", 100, day);
            book.add("test:a", 50, day);
            r.check("takings of a day add up", book.today("test:a", day) == 150);
            r.check("yesterday's takings are not today's", book.today("test:a", day + 1) == 0);
            PlaceBook again = PlaceBook.load(book.save(new CompoundTag(), ow.registryAccess()), ow.registryAccess());
            r.check("takings survive a restart", again.today("test:a", day) == 150);
            book.forget("test:a");

            ServerPlayer p = fake(ow, "places_owner"), other = fake(ow, "places_other");
            PropertyData pd = PropertyData.get(ow);
            Claim c = new Claim(Claim.Kind.DEED, pd.nextDeed++);
            c.x0 = 40000; c.z0 = 40000; c.x1 = 40099; c.z1 = 40099;
            c.owner = p.getUUID(); c.ownerName = "places_owner";
            pd.deeds.add(c);
            PlaceBook.Shop shop = new PlaceBook.Shop();
            shop.pos = new BlockPos(40200, 70, 40200).asLong(); shop.owner = p.getUUID(); shop.name = "Test counter";
            book.shop(shop);
            PlaceBook.take(r.server, "shop:" + shop.pos, 25);

            ConstructData cd = ConstructData.get(ow);
            String piece = "";
            for (Catalogue.Piece x : Catalogue.pieces()) if (!Spots.of(x.id(), 0).isEmpty() && piece.isEmpty()) piece = x.id();
            ConstructData.Site site = new ConstructData.Site();
            site.id = 990000; site.owner = p.getUUID(); site.what = piece; site.cx = 40050; site.cz = 40050; site.floorY = 70;
            cd.sites.put(site.id, site);
            long had = Bank.balance(p);
            InstallData data = InstallData.get(r.server);
            try {
                List<Places.Place> mine = Places.list(p);
                Places.Place plot = null, counter = null;
                for (Places.Place q : mine) {
                    if (q.claim == c) plot = q;
                    if (q.shop == shop) counter = q;
                }
                r.check("the list has the plot, as a factory", plot != null && plot.kind.equals("Factory"));
                r.check("the list has the shop", counter != null && counter.kind.equals("Shop"));
                r.check("another player sees neither", Places.list(other).isEmpty());
                r.check("another player cannot open the plot", plot != null && Places.find(other, plot.key) == null);
                int today = -1;
                for (Tag t : Places.cards(p)) if (((CompoundTag) t).getString("name").equals("Test counter")) today = (int) ((CompoundTag) t).getLong("today");
                r.check("the shop's card shows today's takings", today == 25);
                if (plot != null && counter != null) {
                    for (String page : new String[]{"JOBS", "NEEDS", "STAFF", "MONEY", "DELIVER", "MACHINES"}) {
                        Places.state(p, plot, page, "", true);
                        Places.state(p, counter, page, "", true);
                    }
                    r.check("every page builds", true);
                }
                stock(r, p, c);
                partnerStock(r, p, c);
                if (plot != null && r.check("equipment is on sale here", Turnkey.on() && find(Places.state(p, plot, "MACHINES", "", true), "one") != null)) {
                    var buy = find(Places.state(p, plot, "MACHINES", "", true), "one").actions().get(0);
                    long price = buy.args().getLong("shown");
                    if (had > 0) Bank.charge(p, had, "check");
                    r.check("no money, nothing bought", !Places.press(p, plot, "one", buy.args()).ok() && data.lines.values().stream().noneMatch(l -> l.site == site.id));
                    Bank.deposit(p, price, "check");
                    CompoundTag low = buy.args().copy();
                    low.putLong("shown", price - 1);
                    r.check("a changed price takes nothing", !Places.press(p, plot, "one", low).ok() && Bank.balance(p) == price);
                    r.check("one press buys and pays the price shown", Places.press(p, plot, "one", buy.args()).ok() && Bank.balance(p) == 0
                            && data.lines.values().stream().filter(l -> l.site == site.id).count() == 1);
                    Row coming = find(Places.state(p, plot, "DELIVER", "", true), "refund");
                    r.check("it shows under Deliveries", coming != null);
                    if (coming != null)
                        r.check("cancelling pays it back once", Places.press(p, plot, "refund", coming.actions().get(0).args()).ok() && Bank.balance(p) == price
                                && !Places.press(p, plot, "refund", coming.actions().get(0).args()).ok() && Bank.balance(p) == price);
                }
            } finally {
                for (var l : new ArrayList<>(data.lines.values())) if (l.site == site.id) data.lines.remove(l.id);
                data.setDirty();
                cd.sites.remove(site.id);
                pd.deeds.remove(c);
                book.gone(shop.pos);
                book.forget("shop:" + shop.pos);
                long now = Bank.balance(p);
                if (now > had) Bank.charge(p, now - had, "check");
                else if (had > now) Bank.deposit(p, had - now, "check");
            }
            r.done();
        });
    }
}
