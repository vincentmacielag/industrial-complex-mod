/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.garrison;

import net.indcomplex.construct.ConstructData;
import net.indcomplex.construct.Jobs;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Hooks;
import net.indcomplex.fort.FortGrid;
import net.indcomplex.fort.FortOrders;
import net.indcomplex.fort.FortPieces;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.*;

/** "/indc check sitesec": hiring without a Barracks on several kinds of site, unloaded sites, limits, replacement, old saves, the Barracks order. */
final class SiteSecCheck {
    private SiteSecCheck() {}
    private static final UUID ID = new UUID(0x517E5ECL, 1);
    private static final int BASE = 9000;

    static void register() { Checks.add("sitesec", SiteSecCheck::run); }

    private static Claim claim(PropertyData pd, Claim.Kind kind, int id, int x, int z, int size, int y, String lotKind) {
        Claim c = new Claim(kind, id);
        c.x0 = x; c.z0 = z; c.x1 = x + size - 1; c.z1 = z + size - 1; c.y0 = y; c.y1 = y + 8;
        c.owner = ID; c.ownerName = "SiteSecCheck"; c.lotKind = lotKind; c.key = "sitesec" + id;
        (kind == Claim.Kind.DEED ? pd.deeds : pd.exts).add(c);
        pd.setDirty();
        return c;
    }

    private static void run(Checks.Report r) {
        var server = r.server;
        ServerLevel ow = server.overworld();
        PropertyData pd = PropertyData.get(ow);
        GarrisonData d = GarrisonData.get(ow);
        ServerPlayer p = FakePlayerFactory.get(ow, new com.mojang.authlib.GameProfile(ID, "SiteSecCheck"));
        if (!r.check("the lane is on", GuardSites.on())) { r.done(); return; }
        long had = Hooks.balance.balance(p);
        Hooks.deposit.deposit(p, 2_000_000, "check");
        int y = -60;
        Claim deed = claim(pd, Claim.Kind.DEED, -9401, BASE, BASE, 64, y, "");
        Claim shop = claim(pd, Claim.Kind.EXT, -9402, BASE + 200, BASE, 14, y, "shop");
        Claim mine = claim(pd, Claim.Kind.EXT, -9403, BASE + 400, BASE, 40, y, "mine_claim");
        List<long[]> forced = new ArrayList<>();
        List<GuardSites.Site> sites = GuardSites.of(server, ID);
        GuardSites.Site a = GuardSites.at(server, ID, deed.center(y)), b = GuardSites.at(server, ID, shop.center(y)), c = GuardSites.at(server, ID, mine.center(y));
        if (!r.check("three sites: a deed, a shop lot and a mine plot", sites.size() == 3 && a != null && b != null && c != null, "" + sites)) { clean(r, p, forced, had, deed, shop, mine); return; }
        r.check("limits follow the land (deed 12, shop 4)", GuardSites.cap(server, a) == 12 && GuardSites.cap(server, b) == 4, GuardSites.cap(server, a) + " / " + GuardSites.cap(server, b));
        r.check("the sites are not loaded", !ow.hasChunk(deed.x0 >> 4, deed.z0 >> 4) && !ow.hasChunk(shop.x0 >> 4, shop.z0 >> 4));
        long before = Hooks.balance.balance(p);
        String said = GuardSites.hire(p, a, false, 0);
        GuardSites.hire(p, a, false, 1);
        GuardSites.hire(p, c, true, 0);
        Respawns.deliver(server);
        r.check("hired with no Barracks at an unloaded site, paid once, waiting", said.contains("when it is loaded") && d.staffCount(ID) == 3
                && before - Hooks.balance.balance(p) == Tier.ROOKIE.hire + Tier.TRAINED.hire + Tier.RUNNER_HIRE, said);
        for (int i = 0; i < 4; i++) GuardSites.hire(p, b, false, 0);
        long full = Hooks.balance.balance(p);
        String no = GuardSites.hire(p, b, false, 0);
        r.check("a full site refuses and takes nothing", no.contains("is full") && Hooks.balance.balance(p) == full && GuardSites.count(server, b) == 4, no);
        // a save and a load, then a save from before sites
        HolderLookup.Provider reg = ow.registryAccess();
        GarrisonData back = GarrisonData.load(d.save(new CompoundTag(), reg), reg);
        r.check("waiting guards survive a save", back.tickets.size() == d.tickets.size()
                && back.tickets.get(0).paid == d.tickets.get(0).paid && back.tickets.get(0).id.equals(d.tickets.get(0).id));
        CompoundTag old = d.tickets.get(0).save();
        old.remove("paid"); old.remove("id"); old.getCompound("p").remove("site");
        old.getCompound("p").putLong("deathAt", deed.center(y).asLong());
        GarrisonData.Ticket was = GarrisonData.Ticket.load(old);
        r.check("an old replacement ticket loads as unpaid, at the spot of death", was.paid == 0 && was.anchor().equals(deed.center(y)));
        CompoundTag entry = new CompoundTag();
        entry.putUUID("o", ID); entry.putString("k", "guard"); entry.putString("n", "Old"); entry.putInt("w", 150);
        UUID oldId = UUID.randomUUID();
        d.roster.put(oldId, entry);
        r.check("an old roster entry counts for the player and for no site", d.staffCount(ID) == 8 && GuardSites.count(server, a) == 2);
        d.roster.remove(oldId);

        for (Claim q : new Claim[]{deed, shop, mine}) for (int x = (q.x0 - 16) >> 4; x <= (q.x1 + 16) >> 4; x++)
            for (int z = (q.z0 - 16) >> 4; z <= (q.z1 + 16) >> 4; z++) if (ow.setChunkForced(x, z, true)) forced.add(new long[]{x, z});
        r.after(200, () -> {
            Respawns.deliver(server);
            long paid = Hooks.balance.balance(p);
            Respawns.deliver(server);
            List<HiredGuard> guards = new ArrayList<>();
            for (var e : d.roster.entrySet()) if (ow.getEntity(e.getKey()) instanceof HiredGuard g) guards.add(g);
            r.check("they report when the site loads, once each", d.tickets.stream().noneMatch(t -> ID.equals(t.owner)) && d.staffCount(ID) == 7
                    && guards.size() == 6 && Hooks.balance.balance(p) == paid && paid == full, d.staffCount(ID) + " staff, " + guards.size() + " guards");
            r.check("each stands on his site, outdoors, not in a heap", guards.stream().map(SiteSecCheck::given).allMatch(q -> GuardSites.at(server, ID, q) != null && ow.canSeeSky(q))
                    && guards.stream().map(SiteSecCheck::given).distinct().count() == guards.size(), "" + guards.stream().map(g -> given(g).toShortString()).toList());
            HiredGuard one = guards.stream().filter(g -> a.contains(given(g))).findFirst().orElse(null);
            r.check("Guard here works on a shop lot", one != null && one.orderGuard(given(one)) && !one.orderGuard(shop.center(given(one).getY()))
                    && one.orderRefused.contains("full"), one == null ? "no guard" : one.orderRefused);
            r.check("off your own land it is refused", one != null && !one.orderGuard(new BlockPos(BASE + 100, -60, BASE)));
            r.check("a double click is one hire", !GarrisonNet.tooSoon(ID, 100) && GarrisonNet.tooSoon(ID, 102) && !GarrisonNet.tooSoon(ID, 130));
            UUID seller = shop.owner;
            shop.owner = UUID.randomUUID();
            r.check("sold land: the seller's guards do not fill the buyer's limit", GuardSites.count(server, b) == 0, "" + GuardSites.count(server, b));
            shop.owner = seller;
            long m0 = Hooks.balance.balance(p);
            var bad = Jobs.order(p, "bastion_works", "barracks", 0, 0, 0, shop.x0 + 7, shop.z0 + 7, false, true);
            r.check("a barracks that does not fit is refused and takes nothing", bad.error() != null && m0 == Hooks.balance.balance(p), "" + bad.error());
            // the Barracks: ordered, built, working
            long price = net.indcomplex.construct.Catalogue.price(net.indcomplex.construct.Catalogue.firm("bastion_works"), net.indcomplex.construct.Catalogue.piece("barracks"), 0);
            long m = Hooks.balance.balance(p);
            var res = Jobs.order(p, "bastion_works", "barracks", 0, 0, 0, deed.x0 + 32, deed.z0 + 32, false, true);
            BlockPos mark = res.site() == null ? null : res.site().marks.get("barracks");
            r.check("a barracks is ordered for $" + price + " (never under the $18,000 block)", res.error() == null && m - Hooks.balance.balance(p) == price && price >= 18000, "" + res.error());
            r.check("it holds a working Barracks block, registered to the owner", mark != null && ow.getBlockState(mark).getBlock() instanceof BarracksBlock
                    && d.barracks.getOrDefault(ID, Set.of()).contains(mark.asLong()));
            r.check("the site limit is 4 higher", GuardSites.cap(server, a) == 16, "" + GuardSites.cap(server, a));
            var fort = FortPieces.plan(List.of(), List.of(new FortPieces.Inside(new FortGrid.Cell(0, 0), FortGrid.Choice.BARRACKS, 2, 64, 1)), (x, z) -> 64);
            r.check("the defense planner builds one too", fort.get(0).blocks.containsValue("indcomplex:barracks") && FortOrders.price(FortGrid.Choice.BARRACKS, "fence", 0, false) == price);
            // replacement
            HiredGuard at = one, bt = guards.stream().filter(g -> b.contains(given(g))).findFirst().orElse(null);
            if (at != null && bt != null) {
                long now = ow.getGameTime();
                at.hurt(ow.damageSources().genericKill(), Float.MAX_VALUE);
                bt.hurt(ow.damageSources().genericKill(), Float.MAX_VALUE);
                var due = d.tickets.stream().filter(t -> ID.equals(t.owner)).toList();
                r.check("killed: replaced after 5 minutes, half that with a Barracks", due.size() == 2 && due.get(0).readyAt - now == Tier.RESPAWN_TICKS / 2
                        && due.get(1).readyAt - now == Tier.RESPAWN_TICKS && d.staffCount(ID) == 7, due.size() + " tickets");
                long m2 = Hooks.balance.balance(p), fee = 0;
                boolean came = true;
                for (var t : due) {
                    fee += Respawns.fee(t.kind, t.profile);
                    came &= Respawns.report(ow, d, t, p);
                    d.tickets.remove(t);
                }
                r.check("replacements stand outdoors, also where there is a Barracks", d.roster.keySet().stream().allMatch(u -> !(ow.getEntity(u) instanceof HiredGuard h) || !h.isAlive() || !ID.equals(h.ownerId()) || ow.canSeeSky(given(h))));
                r.check("the replacements report on their sites for the same fee", came && m2 - Hooks.balance.balance(p) == fee && d.staffCount(ID) == 7, (m2 - Hooks.balance.balance(p)) + " of " + fee);
            } else r.check("two guards to kill", false);
            // wages after a long absence: the days there is money for are paid, and nobody leaves
            HiredGuard g = null;
            for (var e : d.roster.entrySet()) if (ID.equals(e.getValue().getUUID("o")) && ow.getEntity(e.getKey()) instanceof HiredGuard h && h.isAlive()) g = h;
            if (g != null) {
                Payroll pay = new Payroll();
                pay.owed = 30;
                long m3 = Hooks.balance.balance(p);
                boolean quit = pay.pay(p, g);
                r.check("30 days owed with the money there: paid, stays", !quit && pay.owed == 0 && m3 - Hooks.balance.balance(p) == 30L * g.wage());
            } else r.check("a guard to pay", false);
            // 042: "Post here" pressed on the screen, for two guards one after the other from the same place, close to where they already stand
            List<HiredGuard> two = new ArrayList<>();
            for (var e : d.roster.entrySet()) if (ID.equals(e.getValue().getUUID("o")) && ow.getEntity(e.getKey()) instanceof HiredGuard h && h.isAlive() && a.contains(h.blockPosition()) && two.size() < 2) two.add(h);
            if (!r.check("two guards on the deed for a post", two.size() == 2, two.size() + "")) { clean(r, p, forced, had, deed, shop, mine); return; }
            BlockPos here = Garrison.freeSpot(ow, two.get(0).blockPosition().offset(6, 0, 3));
            p.setPos(here.getX() + .5, here.getY(), here.getZ() + .5);
            for (HiredGuard h : two) {
                CompoundTag press = new CompoundTag();
                press.putBoolean("all", false); press.putUUID("id", h.getUUID()); press.putString("o", "post");
                press.putString("a", "order"); GarrisonNet.act(p, press);
            }
            r.check("Post here: both are on their way", two.stream().allMatch(HiredGuard::posted));
            r.after(500, () -> {
                r.check("Post here: both walked over and stand on a spot of their own beside it", two.stream().allMatch(h -> h.atPost() && h.blockPosition().distSqr(here) <= 9)
                        && two.get(0).blockPosition().distSqr(two.get(1).blockPosition()) >= 1, here.toShortString() + " / " + two.stream().map(h -> h.blockPosition().toShortString()).toList());
                clean(r, p, forced, had, deed, shop, mine);
            });
        });
    }

    private static BlockPos given(HiredGuard g) {
        return BlockPos.of(g.profile().getLong("site"));
    }

    private static void clean(Checks.Report r, ServerPlayer p, List<long[]> forced, long had, Claim... claims) {
        ServerLevel ow = r.server.overworld();
        GarrisonData d = GarrisonData.get(ow);
        for (var e : new ArrayList<>(d.roster.entrySet())) if (ID.equals(e.getValue().getUUID("o"))) {
            if (ow.getEntity(e.getKey()) instanceof Staff s) s.dismiss(); else d.forget(e.getKey());
        }
        d.tickets.removeIf(t -> ID.equals(t.owner));
        d.barracks.remove(ID);
        d.setDirty();
        ConstructData cd = ConstructData.get(ow);
        for (var s : new ArrayList<>(cd.sites.values())) if (ID.equals(s.owner)) {
            for (BlockPos q : s.pos) if (q.getY() > s.floorY) ow.setBlock(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 18);
            cd.sites.remove(s.id);
            cd.setDirty();
        }
        PropertyData pd = PropertyData.get(ow);
        for (Claim c : claims) { pd.deeds.remove(c); pd.exts.remove(c); }
        pd.setDirty();
        for (long[] c : forced) ow.setChunkForced((int) c[0], (int) c[1], false);
        long extra = Hooks.balance.balance(p) - had;
        if (extra > 0) Hooks.charge.charge(p, extra, "check");
        r.done();
    }
}
