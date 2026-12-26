/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.hq.my;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.indcomplex.business.BizData;
import net.indcomplex.business.Business;
import net.indcomplex.business.ShopCounterBE;
import net.indcomplex.landsale.LandData;
import net.indcomplex.landsale.LandNumbers;
import net.indcomplex.landsale.LandSize;
import net.indcomplex.landsale.Parcel;
import net.indcomplex.minemgmt.MineBook;
import net.indcomplex.cargo.CargoData;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.space.SpaceData;
import net.indcomplex.space.Vehicle;
import net.indcomplex.turnkey.install.InstallData;
import net.indcomplex.core.Checks;
import net.indcomplex.datacenter.DcBlock;
import net.indcomplex.datacenter.DcData;
import net.indcomplex.economy.Bank;
import net.indcomplex.estate.EstateData;
import net.indcomplex.mining.MineSites;
import net.indcomplex.mining.OreApi;
import net.indcomplex.mining.OreData;
import net.indcomplex.oil.site.OilPlots;
import net.indcomplex.oil.site.OilSites;
import net.indcomplex.oil.site.RefinerySite;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

final class AssignCheck {
    private AssignCheck() {}

    private static ServerPlayer fake(ServerLevel lv, String name) {
        return new net.neoforged.neoforge.common.util.FakePlayer(lv,
                new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name));
    }

    private static BizData.Biz company(BizData bd, String id, String name, UUID owner) {
        BizData.Biz b = new BizData.Biz();
        b.id = id; b.name = name; b.balance = 1_000;
        b.members.put(owner, BizData.OWNER);
        bd.biz.put(id, b);
        return b;
    }

    private static Claim land(Claim.Kind kind, int id, int x0, int z0, int w, UUID owner, String name) {
        Claim c = new Claim(kind, id);
        c.x0 = x0; c.z0 = z0; c.x1 = x0 + w - 1; c.z1 = z0 + 49;
        c.owner = owner; c.ownerName = name;
        return c;
    }

    private static Places.Place place(ServerPlayer p, Claim c) {
        for (Places.Place q : Places.list(p)) if (q.claims.contains(c)) return q;
        return null;
    }

    private static boolean moved(ServerPlayer p, Claim c, String to) {
        Places.Place q = place(p, c);
        return q != null && Assign.move(p, q.key, to).ok() && c.biz.equals(to.startsWith("b:") ? to.substring(2) : "") && p.getUUID().equals(c.owner);
    }

    private static boolean refused(MinecraftServer s, UUID u, Claim c, String to, String says) {
        String before = c.biz, no = Assign.land(s, u, Assign.whole(s.overworld(), List.of(c)), to);
        return no != null && no.contains(says) && c.biz.equals(before);
    }

    private static int cards(ListTag l, String account) {
        int n = 0;
        for (Tag t : l) if (((CompoundTag) t).getString("account").equals(account)) n++;
        return n;
    }

    static void register() {
        Checks.add("facility", r -> {
            if (!Places.on()) { r.check("switched off on this server, not run", true); r.done(); return; }
            MinecraftServer s = r.server;
            ServerLevel ow = s.overworld();
            ServerPlayer p = fake(ow, "facility_owner"), other = fake(ow, "facility_other");
            UUID me = p.getUUID();
            BizData bd = BizData.get(s);
            PropertyData pd = PropertyData.get(ow);
            CargoData cargo = CargoData.get(s);
            OreData ore = OreData.get(s);
            DcData dc = DcData.get(s);
            EstateData estates = EstateData.get(s);
            String mineNow = "p:" + me, a = "b:m039a", b = "b:m039b";
            List<Claim> deeds = new ArrayList<>();
            Claim mine = null;
            EstateData.Site site = null;
            OilPlots.Plot oil = null;
            MineSites.Site dig = MineSites.all().get(0);
            String pad = dig.pads().get(0).id(), bayKey = "";
            long rack = new BlockPos(41010, 70, 41010).asLong();
            try {
                BizData.Biz one = company(bd, "m039a", "Check Works", me), two = company(bd, "m039b", "Check Aeroworks", me);
                one.members.put(other.getUUID(), BizData.EMPLOYEE);
                Claim single = land(Claim.Kind.DEED, pd.nextDeed++, 41000, 41000, 50, me, "facility_owner");
                deeds.add(single);
                // three parcels of one joined site, side by side
                for (int i = 0; i < 3; i++) deeds.add(land(Claim.Kind.DEED, pd.nextDeed++, 41200 + i * 50, 41000, 50, me, "facility_owner"));
                pd.deeds.addAll(deeds);
                site = estates.create("check");
                for (int i = 1; i < 4; i++) site.claims.add(deeds.get(i).id);
                Claim first = deeds.get(1), last = deeds.get(3);

                Places.Place joined = place(p, first);
                r.check("land over three claims is one place", joined != null && joined.claims.size() == 3 && place(p, last) != null && place(p, last).key.equals(joined.key));
                r.check("land apart stays its own place", place(p, single) != null && place(p, single).claims.size() == 1);
                r.check("a joined site is moved whole", Assign.whole(ow, List.of(last)).size() == 3);

                long had = Bank.balance(p);
                boolean round = moved(p, single, a) && moved(p, single, b) && moved(p, single, mineNow);
                r.check("land goes Myself, company, other company, Myself", round);
                round = moved(p, first, a) && last.biz.equals("m039a") && moved(p, last, b) && first.biz.equals("m039b") && moved(p, first, mineNow) && last.biz.isEmpty();
                r.check("a 3-parcel site goes there and back, never split", round);
                r.check("no balance changes", Bank.balance(p) == had && one.balance == 1_000 && two.balance == 1_000);

                r.check("refused: a stranger", refused(s, other.getUUID(), single, "p:" + other.getUUID(), "on the deed") && Assign.move(other, "c:DEED:" + single.id, "p:" + other.getUUID()).ok() == false);
                r.check("refused: already there", refused(s, me, single, mineNow, "already"));
                r.check("refused: into a company he does not own", refused(s, other.getUUID(), single, a, "company you own"));
                moved(p, single, a);
                r.check("refused: an employee takes company land", refused(s, other.getUUID(), single, "p:" + other.getUUID(), "Only an owner"));
                single.heirs.put(other.getUUID(), "x");
                r.check("refused: land of a closed company", refused(s, me, single, mineNow, "closed company"));
                single.heirs.clear();
                moved(p, single, mineNow);
                single.partners.put(other.getUUID(), "facility_other");
                r.check("a partner cannot move it", refused(s, other.getUUID(), single, "p:" + other.getUUID(), "on the deed"));
                r.check("a partner stays a partner after a move", moved(p, single, a) && single.partners.containsKey(other.getUUID()) && moved(p, single, mineNow));
                single.partners.clear();

                var sale = new net.indcomplex.company.CompanySales.Sale();
                sale.seller = me; sale.buyer = other.getUUID(); sale.expiresDay = Bank.day(s) + 2;
                net.indcomplex.company.CompanyData.get(s).sales.put("m039a", sale);
                r.check("refused: into a company that is offered for sale", refused(s, me, single, a, "offered for sale"));
                net.indcomplex.company.CompanyData.get(s).sales.remove("m039a");

                LandData facts = LandData.get(s);
                List<Claim> parcels = new ArrayList<>();
                for (int i = 0; i < LandNumbers.MAX_PARCELS; i++) {
                    Claim c = land(Claim.Kind.DEED, pd.nextDeed++, 42000 + i * 100, 41000, 50, me, "facility_owner");
                    c.biz = "m039a";
                    parcels.add(c);
                }
                Claim extra = land(Claim.Kind.DEED, pd.nextDeed++, 43000, 41000, 50, me, "facility_owner");
                parcels.add(extra);
                pd.deeds.addAll(parcels);
                deeds.addAll(parcels);
                for (Claim c : parcels) facts.put(new Parcel(c.id, "ostmark", LandSize.values()[0], false, 0));
                r.check("refused: more parcels than one holder may have", refused(s, me, extra, a, "parcels"));
                for (Claim c : parcels) { facts.remove(c.id); pd.deeds.remove(c); deeds.remove(c); }

                dc.nodes.put(rack, new DcData.Node(DcBlock.Kind.RACK, 1, 0, 0, 0, 0, false, false));
                r.check("refused: a racked data center", refused(s, me, single, a, "racks"));
                dc.nodes.remove(rack);

                SpaceData sd = SpaceData.get(s);
                BlockPos mount = new BlockPos(41020, 70, 41020);
                Vehicle v = new Vehicle();
                v.owner = mineNow; v.mountPos = mount;
                try {
                    sd.addPiece(mount, "launch_mount", net.minecraft.core.Direction.NORTH, mineNow);
                    sd.vehicles.put(v.id, v);
                    r.check("refused: a rocket on a launch mount there", refused(s, me, single, a, "launch mount") && v.mountPos.equals(mount));
                    sd.vehicles.remove(v.id);
                    r.check("an empty mount moves", moved(p, single, a) && moved(p, single, mineNow));
                } finally {
                    sd.vehicles.remove(v.id);
                    sd.removePiece(mount);
                }

                InstallData install = InstallData.get(s);
                ConstructData built = ConstructData.get(ow);
                ConstructData.Site due = new ConstructData.Site();
                due.id = 990_391; due.what = "m039 due"; due.cx = single.x0 + 10; due.cz = single.z0 + 10;
                InstallData.Line line = new InstallData.Line();
                line.id = -39; line.site = due.id; line.paid = 500; line.account = new net.indcomplex.campus.Account(me, "");
                long held = Bank.balance(p);
                try {
                    built.sites.put(due.id, due);
                    install.lines.put(line.id, line);
                    r.check("refused: machines he paid for are on the way", refused(s, me, single, a, "still on the way"));
                    line.account = new net.indcomplex.campus.Account(me, "m039a");
                    r.check("the account that paid for them may get the land, and nothing is charged or refunded",
                            moved(p, single, a) && install.lines.containsKey(line.id) && Bank.balance(p) == held && one.balance == 1_000);
                    r.check("refused: the company's machines go to Myself", refused(s, me, single, mineNow, "Check Works"));
                } finally {
                    install.lines.remove(line.id);
                    built.sites.remove(due.id);
                }
                moved(p, single, mineNow);

                Claim west = land(Claim.Kind.DEED, pd.nextDeed++, 41400, 41000, 50, me, "facility_owner");
                Claim east = land(Claim.Kind.DEED, pd.nextDeed++, 41450, 41000, 50, me, "facility_owner");
                deeds.add(west); deeds.add(east);
                pd.deeds.add(west); pd.deeds.add(east);
                r.check("two bare pieces side by side are one place", place(p, west).claims.size() == 2);
                west.business = "Jet plant"; east.business = "Rocket works";
                r.check("two different names stay two places", place(p, west).claims.size() == 1 && place(p, east).name.equals("Rocket works"));
                west.business = ""; east.business = "";
                ConstructData.Site fab = new ConstructData.Site(), other2 = new ConstructData.Site();
                fab.id = 990_392; fab.what = "chip_fab_shell"; fab.cx = 41410; fab.cz = 41010;
                other2.id = 990_393; other2.what = "warehouse"; other2.cx = 41460; other2.cz = 41010;
                try {
                    built.sites.put(fab.id, fab);
                    built.sites.put(other2.id, other2);
                    r.check("two different buildings side by side stay two places", place(p, west).claims.size() == 1 && place(p, east).claims.size() == 1);
                } finally {
                    built.sites.remove(fab.id);
                    built.sites.remove(other2.id);
                }
                pd.deeds.remove(west); pd.deeds.remove(east);

                BlockPos bay = new BlockPos(41005, 70, 41005);
                String acc = me.toString();
                cargo.bays.computeIfAbsent(acc, k -> new java.util.HashSet<>()).add(bay.asLong());
                bayKey = cargo.key(acc, net.indcomplex.cargo.Places.bayId(bay));
                cargo.store(acc, bayKey).add(new ItemStack(Items.COPPER_INGOT, 5));
                r.check("refused: goods in its Loading Bay store", refused(s, me, single, a, "cargo store") && cargo.store(acc, bayKey).get(0).getCount() == 5);
                cargo.store(acc, bayKey).clear();
                r.check("an empty one moves", moved(p, single, a) && moved(p, single, mineNow));
                cargo.bays.remove(acc);

                mine = land(Claim.Kind.EXT, 990390, 41600, 41000, 50, me, "facility_owner");
                mine.lotKind = "mine_claim"; mine.key = pad;
                pd.exts.add(mine);
                ore.grant(acc, dig.id);
                r.check("refused: the company has no site access", refused(s, me, mine, a, "site access"));
                ore.grant("biz:m039a", dig.id);
                cargo.store(acc, OreApi.key(dig.id)).add(new ItemStack(Items.COBBLESTONE, 64));
                r.check("refused: a mine with ore in the warehouse", refused(s, me, mine, a, "warehouse"));
                cargo.store(acc, OreApi.key(dig.id)).clear();
                MineBook book = MineBook.get(s);
                MineBook.Cfg cfg = new MineBook.Cfg();
                cfg.account = acc; cfg.pad = pad; cfg.owed.put("minecraft:cobblestone", 3);
                MineBook.Cfg kept = book.plots.put(pad, cfg);
                r.check("refused: goods still owed from the mine", refused(s, me, mine, a, "waiting to be delivered"));
                if (kept == null) book.plots.remove(pad); else book.plots.put(pad, kept);
                CargoData.Job run = new CargoData.Job();
                run.id = -39; run.account = acc; run.from = OreApi.key(dig.id);
                cargo.jobs.put(run.id, run);
                r.check("refused: a truck is loading at the warehouse", refused(s, me, mine, a, "still working"));
                cargo.jobs.remove(run.id);
                r.check("an empty mine moves and its record follows", moved(p, mine, a) && ore.plots.get(pad) != null && ore.plots.get(pad).account.equals("biz:m039a"));
                r.check("and back", moved(p, mine, mineNow) && ore.plots.get(pad).account.equals(acc));

                for (OilPlots.Plot x : OilPlots.all()) if (oil == null && !OilSites.get(s).sites.containsKey(x.id())) oil = x;
                if (net.indcomplex.core.Lanes.on("oil") && r.check("an unsold oil plot for the test", oil != null)) {
                    Claim c = new Claim(Claim.Kind.DEED, pd.nextDeed++);
                    c.x0 = oil.box().x0(); c.z0 = oil.box().z0(); c.x1 = oil.box().x1(); c.z1 = oil.box().z1();
                    c.owner = me; c.ownerName = "facility_owner";
                    pd.deeds.add(c);
                    deeds.add(c);
                    OilSites.get(s).sites.put(oil.id(), new RefinerySite(oil.id(), me, ""));
                    r.check("an oil plot moves and the refinery follows at once", moved(p, c, a) && OilSites.get(s).sites.get(oil.id()).biz.equals("m039a")
                            && moved(p, c, mineNow) && OilSites.get(s).sites.get(oil.id()).biz.isEmpty());
                    // 042: a running refinery goes to the company and back with everything in it; only a sale asks for the units to be taken off
                    RefinerySite works = OilSites.get(s).sites.get(oil.id());
                    works.units.put("check1", net.indcomplex.oil.site.UnitKind.CRUDE_UNIT);
                    works.units.put("check2", net.indcomplex.oil.site.UnitKind.FILLER);
                    works.add(net.indcomplex.oil.site.Product.CRUDE, 5_000);
                    works.atFiller[1] = 3; works.depot[2] = 7;
                    works.staff.add(net.indcomplex.oil.site.Role.REFINERY_OPERATOR);
                    CompoundTag full = works.save();
                    r.check("a running refinery: a sale is still held", net.indcomplex.landsale.Busy.why(c) != null);
                    boolean in = moved(p, c, a);
                    CompoundTag there = OilSites.get(s).sites.get(oil.id()).save();
                    r.check("a running refinery moves to the company at once", in && there.getString("biz").equals("m039a"));
                    there.putString("biz", "");
                    r.check("its units, oil, barrels and crew went along", there.equals(full));
                    r.check("and back to the owner, the same", moved(p, c, mineNow) && OilSites.get(s).sites.get(oil.id()).save().equals(full));
                    OilSites.get(s).sites.put(oil.id(), new RefinerySite(oil.id(), me, ""));
                    // 040 parity: a standing refinery is not empty ground
                    String page = Places.state(p, Places.find(p, "c:DEED:" + c.id), "JOBS", "", true).toString();
                    r.check("the refinery Overview shows its state, not that nothing is built", !page.contains("Nothing is built here yet") && page.contains("Refinery screen"));
                }

                moved(p, single, a);
                String key = place(p, single).key;
                r.check("rename: a stranger may not", !Assign.rename(other, key, "Mine now").ok() && single.business.isEmpty());
                r.check("rename: the owner may", Assign.rename(p, key, "Chip hall").ok() && place(p, single).name.equals("Chip hall"));
                Claim read = Claim.load(single.save());
                r.check("company and name survive a save", read.biz.equals("m039a") && read.business.equals("Chip hall") && me.equals(read.owner));

                PlaceBook.Shop shop = new PlaceBook.Shop();
                shop.pos = new BlockPos(48000, 70, 48000).asLong(); shop.owner = me; shop.name = "Check counter";
                PlaceBook.get(s).shop(shop);
                var out = Assign.move(p, "s:" + shop.pos, a);
                r.check("a shop whose counter is not loaded says go there", !out.ok() && out.say().contains("Go to the shop") && shop.biz.isEmpty());

                BlockPos at = new BlockPos(8, 300, 8);
                ow.getChunk(at);
                if (r.check("a free block for the test counter", ow.getBlockState(at).isAir())) {
                    ow.setBlock(at, Business.COUNTER.get().defaultBlockState(), 3);
                    try {
                        ShopCounterBE be = (ShopCounterBE) ow.getBlockEntity(at);
                        be.owner = me; be.ownerName = "facility_owner";
                        be.note(ow);
                        String k = "s:" + at.asLong();
                        r.check("a shop: a stranger may not move it", !Assign.move(other, k, "p:" + other.getUUID()).ok() && be.bizId.isEmpty());
                        r.check("a shop moves to a company and back", Assign.move(p, k, a).ok() && be.bizId.equals("m039a")
                                && Assign.move(p, k, mineNow).ok() && be.bizId.isEmpty() && me.equals(be.owner));
                        r.check("a shop is renamed", Assign.rename(p, k, "Parts desk").ok() && be.displayName().equals("Parts desk"));
                    } finally {
                        ow.setBlock(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                        PlaceBook.get(s).gone(at.asLong());
                    }
                }

                ListTag flat = Places.cards(p), in = MyState.state(p, a, "FACILITIES", "", true).getList("places", Tag.TAG_COMPOUND);
                r.check("the company page lists what the flat list has for it", in.size() == cards(flat, a) && in.size() == 1);
                ListTag add = MyState.state(p, a, "ADD", "", true).getList("rows", Tag.TAG_COMPOUND);
                long owned = add.stream().filter(x -> ((CompoundTag) x).getString("line").startsWith("Add what you own")).count();
                r.check("Add a facility offers everything else", owned == flat.size() - in.size());
                String build = add.toString();
                r.check("Build new offers the company's land, land for sale and Pay with", build.contains("client:build") && build.contains("Buy land") && build.contains("client:paywith"));

                ConstructData cons = ConstructData.get(ow);
                net.indcomplex.construct.ConstructData.Site shed = new net.indcomplex.construct.ConstructData.Site();
                shed.id = 990_390; shed.what = "m039 shed";
                shed.x0b = single.x0; shed.z0b = single.z0; shed.x1b = single.x0 + 4; shed.z1b = single.z0 + 4;
                EstateData.Site shared = estates.create("m039 who may use");
                try {
                    cons.sites.put(shed.id, shed);
                    shared.company.put(shed.id, "m039b");
                    r.check("who may use: a building on this land is found", net.indcomplex.estate.Estate.staleRunBy(s, List.of(single), null, false).size() == 1 && !shared.company.isEmpty());
                    r.check("who may use: the move resets it", Assign.move(p, place(p, single).key, mineNow).ok() && shared.company.isEmpty());
                    shared.company.put(shed.id, "m039b");
                    net.indcomplex.estate.Estate.companyGone(s, "m039b");
                    r.check("who may use: a sold or closed company keeps no building", shared.company.isEmpty());
                    r.check("who may use: moved back", Assign.move(p, place(p, single).key, a).ok());
                } finally {
                    cons.sites.remove(shed.id);
                    estates.sites.remove(shared.id);
                }
                boolean unpowered = MyState.state(p, a, "NEEDS", "", true).toString().contains("A property has no town power");
                String card = Places.cards(p).toString();
                r.check("a property without town power is red on its own card", !unpowered || card.contains("Needs attention: A property has no town power"), unpowered ? card : "no such row here");
                r.check("the facility page says whose it is", Places.state(p, place(p, single), "JOBS", "", true).getList("rows", Tag.TAG_COMPOUND).toString().contains("Belongs to: Check Works"));
                r.check("a company with an employee offers him nothing to add", MyState.state(other, a, "ADD", "", true).getList("rows", Tag.TAG_COMPOUND).isEmpty());
                PlaceBook.get(s).gone(shop.pos);
            } finally {
                for (Claim c : deeds) pd.deeds.remove(c);
                if (mine != null) pd.exts.remove(mine);
                ore.plots.remove(pad);
                ore.revoke(me.toString(), dig.id);
                ore.revoke("biz:m039a", dig.id);
                if (site != null) estates.sites.remove(site.id);
                if (oil != null) { OilSites.get(s).sites.remove(oil.id()); OilSites.get(s).setDirty(); }
                dc.nodes.remove(rack);
                cargo.bays.remove(me.toString());
                if (cargo.stores.containsKey(me.toString())) cargo.stores.get(me.toString()).remove(OreApi.key(dig.id));
                if (!bayKey.isEmpty() && cargo.stores.containsKey(me.toString())) cargo.stores.get(me.toString()).remove(bayKey);
                bd.biz.remove("m039a");
                bd.biz.remove("m039b");
                pd.setDirty(); estates.setDirty(); bd.setDirty(); cargo.setDirty();
                MyState.changed();
                Places.forget();
            }
            r.done();
        });
    }
}
