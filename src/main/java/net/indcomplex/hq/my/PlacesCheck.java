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
