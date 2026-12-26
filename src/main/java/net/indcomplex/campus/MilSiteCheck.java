/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.campus;

import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Bank;
import net.indcomplex.garrison.GuardSites;
import net.indcomplex.hq.Outcome;
import net.indcomplex.landsale.Area;
import net.indcomplex.milbase.BaseSpot;
import net.indcomplex.milbase.BaseSpots;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * 042 milsite: "indc check milsite". The layouts are ordered on two touching test deeds far out (survey only, no ground read); then a
 * tower on the border and a wall with a gate across it are really built on a platform in the air over spawn, and the plots are sold.
 */
final class MilSiteCheck {
    private MilSiteCheck() {}
    private static final int FLOOR = 224, SIDE = 48, FLAGS = 2 | 16;
    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-00000042b001");

    static void register() {
        Checks.add(SiteLand.LANE, r -> {
            if (!SiteLand.on() || !Campus.on()) { r.check("switched on", false); r.done(); return; }
            ServerLevel lv = r.server.overworld();
            ServerPlayer p = net.neoforged.neoforge.common.util.FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(ID, "SiteCheck"));
            long had = Bank.balance(p);
            try {
                places(r);
                layouts(r, lv, p);
                built(r, lv, p);
            } catch (Exception e) {
                net.indcomplex.IndComplex.LOG.error("[milsite] self check", e);
                r.check("no error", false, e.toString());
            } finally {
                CampusData.get(r.server).orders.values().removeIf(o -> ID.equals(o.account.player()));
                CampusData.get(r.server).setDirty();
                PropertyData.get(lv).deeds.removeIf(c -> ID.equals(c.owner));
                PropertyData.get(lv).setDirty();
                ConstructData.get(lv).sites.values().removeIf(c -> ID.equals(c.owner));
                ConstructData.get(lv).setDirty();
                SiteSale.forget();
                long extra = Bank.balance(p) - had;
                if (extra != 0) net.indcomplex.economy.EconData.get(r.server).add(ID, -extra, "Self check", Bank.day(r.server));
            }
            r.done();
        });
    }

    private static Claim deed(ServerLevel lv, int id, int x0, int z0, int x1, int z1) {
        Claim c = new Claim(Claim.Kind.DEED, id);
        c.owner = ID; c.x0 = x0; c.z0 = z0; c.x1 = x1; c.z1 = z1;
        PropertyData.get(lv).deeds.add(c);
        return c;
    }

    private static void places(Checks.Report r) {
        int[] a = {0, 0, 191, 191}, b = {192, 0, 383, 191}, off = {192, 16, 383, 207};
        r.check("a plot that is big enough keeps the layout in its middle", Arrays.equals(SiteLand.place(new int[]{0, 0, 303, 303}, new int[][]{{0, 0, 303, 303}, {304, 0, 607, 303}}, 192, 192), new int[]{56, 56}));
        r.check("two plots side by side take the wide layout", Arrays.equals(SiteLand.place(b, new int[][]{a, b}, 384, 192), new int[]{0, 0}));
        r.check("two plots that are shifted do not", SiteLand.place(a, new int[][]{a, off}, 384, 192) == null);
        r.check("one plot does not", SiteLand.place(a, new int[][]{a}, 384, 192) == null);
        r.check("turned it needs plots one behind the other", SiteLand.place(a, new int[][]{a, b}, 192, 384) == null
                && SiteLand.place(a, new int[][]{a, {0, 192, 191, 383}}, 192, 384) != null);
    }

    private static Catalogue.Firm firm(boolean fort) { return Campus.firms().stream().filter(f -> f.fort() == fort).findFirst().orElse(null); }

    private static void layouts(Checks.Report r, ServerLevel lv, ServerPlayer p) {
        var s = lv.getServer();
        int x = lv.getSharedSpawnPos().getX() + 24_000 & ~15, z = lv.getSharedSpawnPos().getZ() + 24_000 & ~15;
        Claim a = deed(lv, -4201, x, z, x + 191, z + 191), b = deed(lv, -4202, x + 192, z, x + 383, z + 191);
        Catalogue.Firm yes = firm(true), no = firm(false);
        if (!r.check("a site builder that also builds walls is there", yes != null)) return;
        r.check("touching plots are one group", SiteLand.group(lv, a).size() == 2);
        String joins = SiteLand.joins(lv, ID, "", new Area(x + 384, z, x + 575, z + 191));
        r.check("the land page says what a touching square joins", joins.contains("one site of 3 plots"), joins);
        r.check("and says nothing for a square apart", SiteLand.joins(lv, ID, "", new Area(x + 400, z, x + 591, z + 191)).isEmpty());
        String corner = SiteLand.joins(lv, ID, "", new Area(x + 384, z + 192, x + 575, z + 383));
        r.check("a square at a corner is not called one site", corner.contains("only at a corner") && !corner.contains("one site"), corner);
        r.check("another payer stays another site", SiteLand.joins(lv, ID, "someco", new Area(x + 384, z, x + 575, z + 191)).contains("one site.") );
        if (no != null) { var out = Campus.survey(p, a.id, "military_base", no.id(), 0, 0); r.check("a firm that builds no walls is refused", !out.ok() && Campus.orderOn(s, a.kind, a.id) == null, out.say()); }
        for (String id : new String[]{"military_base", "military_base_large"}) {
            Preset pre = Presets.get(id);
            if (!r.check(id + " is read", pre != null && pre.military() && pre.fort())) continue;
            boolean wide = pre.w() > 192;
            for (int front = 0; front < 4; front++) {
                Claim second = b;
                if (wide && (front & 1) == 1) { b.x0 = x; b.x1 = x + 191; b.z0 = z + 192; b.z1 = z + 383; } else { b.x0 = x + 192; b.x1 = x + 383; b.z0 = z; b.z1 = z + 191; }
                var out = Campus.survey(p, a.id, id, yes.id(), front);
                Order o = Campus.orderOn(s, a.kind, a.id);
                String n = id + " front " + front + ": ";
                if (!r.check(n + "ordered", out.ok() && o != null, out.say())) continue;
                r.check(n + "nothing is left out", o.note.isBlank(), o.note);
                r.check(n + (wide ? "holds both plots" : "holds one plot"), o.on(b) == wide && (Campus.orderOn(s, second.kind, second.id) == o) == wide && o.land.length == (wide ? 1 : 0));
                int want = pre.pieces().size() + pre.walls().size(), got = 0, out8 = 0, hit = 0;
                List<Slot> big = new ArrayList<>();
                for (Slot q : o.slots) {
                    if (q.kind.equals("building") || q.kind.equals("pad")) {
                        if (q.kind.equals("building")) got++;
                        if (q.x0 < o.x0 + 8 || q.z0 < o.z0 + 8 || q.x1 > o.x1 - 8 || q.z1 > o.z1 - 8) out8++;
                        for (Slot w : big) if (w.x0 <= q.x1 && w.x1 >= q.x0 && w.z0 <= q.z1 && w.z1 >= q.z0 && !(SiteWalls.is(w) && SiteWalls.is(q))) hit++;
                        big.add(q);
                    }
                }
                r.check(n + "every building and wall is in it, inside, none on another", got == want && out8 == 0 && hit == 0, got + " of " + want + ", outside " + out8 + ", on each other " + hit);
                r.check(n + "the pads are in it", !net.indcomplex.ship.heli.SitePad.on() || o.slots.stream().filter(q -> q.kind.equals("pad")).count() == pre.pads().size());
                // each part costs what it costs alone
                long parts = 0, asked = 0;
                for (Preset.Part q : pre.pieces()) parts += Catalogue.price(yes, Catalogue.piece(q.piece()), q.tier());
                for (Preset.Wall w : pre.walls()) parts += Catalogue.wallPerCell(yes, Catalogue.wall(w.wall()), w.tier()) * (Math.abs(w.x2() - w.x1()) + Math.abs(w.z2() - w.z1()) + 1) + (w.gate() == null ? 0 : Catalogue.gatePrice(yes, w.tier()));
                long ground = 0;
                for (Slot q : o.slots) if (q.kind.equals("building") || q.kind.equals("foundation")) asked += q.price; else ground += q.price;
                r.check(n + "costs its parts bought one by one", parts == asked && parts > 100_000, asked + " / " + parts + ", ground and pads " + ground);
                r.check(n + "saved and loaded it is the same", Order.load(o.save()).save().equals(o.save()));
                if (front == 0) net.indcomplex.IndComplex.LOG.info("[milsite] {} price with ground and pads {}", id, asked + ground);
                out = Campus.cancel(p, o.id);
                r.check(n + "dropped, nothing charged", out.ok() && Campus.orderOn(s, b.kind, b.id) == null, out.say());
            }
        }
        b.x0 = x + 192; b.x1 = x + 383; b.z0 = z; b.z1 = z + 191;
        var turned = Campus.survey(p, a.id, "military_base_large", yes.id(), 1);
        r.check("the wrong way round it says how to turn the front", !turned.ok() && turned.say().contains("south or north"), turned.say());
        for (int look : new int[]{-1, 0}) {
            Campus.survey(p, a.id, "military_base", yes.id(), 0, look);
            Order o = Campus.orderOn(s, a.kind, a.id);
            boolean tilt = o != null && o.slots.stream().anyMatch(q -> q.style == net.indcomplex.construct.Looks.number("tiltup"));
            r.check(look < 0 ? "nothing chosen gives the layout's own look" : "a chosen Standard stays Standard", o != null && tilt == look < 0);
            if (o != null) Campus.cancel(p, o.id);
        }
        b.x0 = x + 193; b.x1 = x + 384; b.z0 = z; b.z1 = z + 191;
        var out = Campus.survey(p, a.id, "military_base_large", yes.id(), 0, 0);
        r.check("plots with a gap between them do not take the large base", !out.ok(), out.say());
        PropertyData.get(lv).deeds.remove(a); PropertyData.get(lv).deeds.remove(b);
    }

    private static void set(ServerLevel lv, int x0, int z0, boolean ground) {
        for (int x = x0; x < x0 + SIDE; x++) for (int z = z0; z < z0 + SIDE; z++) for (int y = FLOOR + 29; y >= FLOOR - 16; y--) {
            BlockPos q = new BlockPos(x, y, z);
            BlockState b = !ground || y > FLOOR || y < FLOOR - 3 ? Blocks.AIR.defaultBlockState() : y == FLOOR ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.STONE.defaultBlockState();
            if (lv.getBlockState(q) != b) lv.setBlock(q, b, FLAGS);
        }
    }

    private static Outcome start(ServerLevel lv, ServerPlayer p, Order o) {
        Survey.setFloor(new Stepper.Run(lv, true), o, FLOOR);
        o.cursor = o.gen.length;
        for (int i = 0; i < 50 && o.state == Order.State.SURVEY; i++) Survey.step(new Stepper.Run(lv, true), o);
        o.seen = true;
        var out = Campus.confirm(p, o.id, false);
        Campus.topUp(p, o.id, -1);
        return out;
    }
    private static void work(ServerLevel lv, Order o, int steps) {
        for (int i = 0; i < steps && o.state == Order.State.ACTIVE; i++) { Stepper.memory(o).sleep = 0; Stepper.memory(o).retry.clear(); Stepper.step(new Stepper.Run(lv, true), o); }
    }

    private static void pads(Checks.Report r, ServerLevel lv, ServerPlayer p, Claim a, int x0, int z0, int mid) {
        var s = lv.getServer();
        int px = mid, pz = z0 + 16;
        BlockPos in = new BlockPos(px + 7, FLOOR + 1, pz + 3), base = new BlockPos(px, FLOOR, pz);
        for (int go = 0; go < 2; go++) {
            String n = go == 0 ? "helipad given up: " : "helipad laid: ";
            ConstructData.get(lv).sites.values().removeIf(c -> ID.equals(c.owner));
            set(lv, x0, z0, true);
            var out = Campus.surveySingle(p, a.kind, a.id, "watchtower", firm(true).id(), mid - 1, pz, 0);
            Order o = Campus.orderOn(s, a.kind, a.id);
            if (!r.check(n + "ordered", out.ok() && o != null, out.say())) return;
            o.slots.removeIf(q -> q.kind.equals("building") || q.kind.equals("foundation"));
            int h = net.indcomplex.ship.heli.SitePad.HALF;
            Slot pad = Campus.ground("pad", px - h, pz - h, px + h, pz + h);
            pad.price = net.indcomplex.ship.heli.Heli.PAD;
            o.slots.add(pad);
            o.x0 = x0; o.z0 = z0; o.x1 = x0 + SIDE - 1; o.z1 = z0 + SIDE - 1;
            for (Slot q : o.slots) if (q.kind.equals("clear") || q.kind.equals("level")) { q.x0 = o.x0; q.z0 = o.z0; q.x1 = o.x1; q.z1 = o.z1; }
            o.gen = new int[SIDE * SIDE];
            Arrays.fill(o.gen, FLOOR);
            o.total = o.slots.stream().mapToLong(q -> q.price).sum();
            long had = Bank.balance(p);
            start(lv, p, o);
            lv.setBlock(in, Blocks.BRICKS.defaultBlockState(), FLAGS);
            work(lv, o, 60);
            r.check(n + "a block of his in the way: it waits, unpaid, and says where", o.state == Order.State.ACTIVE && pad.state == Slot.State.WAITING && pad.paid == 0 && pad.waiting.contains(in.getX() + ", " + in.getY() + ", " + in.getZ()), pad.state + " " + pad.waiting);
            lv.setBlock(in, Blocks.AIR.defaultBlockState(), FLAGS);
            work(lv, o, 60);
            r.check(n + "taken away: handed to the pad crew", o.state == Order.State.DONE && pad.state == Slot.State.DONE, o.state + " " + pad.waiting);
            if (go == 0) lv.setBlock(in, Blocks.BRICKS.defaultBlockState(), FLAGS);
            net.indcomplex.ship.heli.SitePad.finishNow(s);
            boolean up = net.indcomplex.ship.heli.SitePad.stands(s, px, FLOOR, pz);
            long cost = had - Bank.balance(p);
            if (go == 0) r.check(n + "the list says left out and the pad's money is back", !up && pad.state == Slot.State.SKIPPED && CampusView.finished(o).startsWith("Closed") && cost == o.total - pad.price && o.spent == cost, up + " " + pad.state + " paid " + cost + " of " + o.total);
            else r.check(n + "it stands across the border for its price", up && pad.state == Slot.State.DONE && CampusView.finished(o).equals("Finished.") && cost == o.total, up + " " + pad.state + " paid " + cost + " of " + o.total + ", " + lv.getBlockState(base));
        }
    }

    private static void built(Checks.Report r, ServerLevel lv, ServerPlayer p) {
        var s = lv.getServer();
        BlockPos spawn = lv.getSharedSpawnPos();
        int x0 = spawn.getX() - SIDE / 2, z0 = spawn.getZ() - SIDE / 2, mid = x0 + SIDE / 2;
        for (int x = x0; x < x0 + SIDE; x++) for (int z = z0; z < z0 + SIDE; z++) for (int y = FLOOR - 16; y < FLOOR + 30; y++)
            if (!lv.getBlockState(new BlockPos(x, y, z)).isAir()) { r.check("room for the test ground in the air at spawn", false, x + " " + y + " " + z); return; }
        Claim a = deed(lv, -4203, x0, z0, mid - 1, z0 + SIDE - 1), b = deed(lv, -4204, mid, z0, x0 + SIDE - 1, z0 + SIDE - 1);
        Bank.pay(s, ID, 5_000_000, "Self check");
        long had = Bank.balance(p);
        try {
            set(lv, x0, z0, true);
            Catalogue.Firm f = firm(true);
            var out = Campus.surveySingle(p, a.kind, a.id, "watchtower", f.id(), mid - 1, z0 + 14, 0);
            Order o = Campus.orderOn(s, b.kind, b.id);
            if (!r.check("a single tower may stand across the border", out.ok() && o != null && o.on(a), out.say())) return;
            // the same order gets a wall across both plots, with a gate, and the whole test ground
            int wz = z0 + 34;
            List<Slot> run = SiteWalls.slots(lv, f, "twall", 1, new int[]{x0 + 9, wz, x0 + SIDE - 10, wz, mid, wz, 1});
            if (!r.check("a wall with a gate can be planned", run != null)) return;
            o.slots.addAll(run);
            o.x0 = x0; o.z0 = z0; o.x1 = x0 + SIDE - 1; o.z1 = z0 + SIDE - 1;
            for (Slot q : o.slots) if (q.kind.equals("clear") || q.kind.equals("level")) { q.x0 = o.x0; q.z0 = o.z0; q.x1 = o.x1; q.z1 = o.z1; }
            o.gen = new int[SIDE * SIDE];
            Arrays.fill(o.gen, FLOOR);
            o.total = o.slots.stream().mapToLong(q -> q.price).sum();
            out = start(lv, p, o);
            r.check("paid before the work", out.ok() && had - Bank.balance(p) == o.total, out.say() + " " + o.state);
            work(lv, o, 600);
            r.check("tower and wall are finished for exactly the price", o.state == Order.State.DONE && had - Bank.balance(p) == o.total && o.spent == o.total, o.state + " " + o.waiting);
            ConstructData.Site wall = null, tower = null;
            for (ConstructData.Site c : ConstructData.get(lv).sites.values()) if (ID.equals(c.owner)) { if (c.wall) wall = c; else tower = c; }
            if (!r.check("both are in the records", wall != null && tower != null)) return;
            r.check("the wall has a gate that can open", !wall.gate.isEmpty() && wall.gate.size() == wall.gateState.size(), wall.gate.size() + " blocks");
            GuardSites.Site site = GuardSites.of(s, ID).stream().filter(q -> q.land().contains(a)).findFirst().orElse(null);
            r.check("the guards see both plots as one site", site != null && site.land().contains(b));
            List<BaseSpot> spots = site == null ? List.of() : BaseSpots.of(s, site);
            String west = "", east = "";
            for (BaseSpot q : spots) if (q.key().startsWith("b:twall")) { if (q.at().getX() < mid) west = q.label(); else east = q.label(); }
            r.check("the tower and the wall offer posts on both plots", spots.stream().anyMatch(q -> q.key().startsWith("b:watchtower")) && !west.isEmpty() && !east.isEmpty(), spots.size() + " spots, " + west + " / " + east);

            PropertyData d = PropertyData.get(lv);
            r.check("handing on one half is refused", SiteSale.cut(lv, List.of(a)) != null && SiteSale.cut(lv, List.of(a, b)) == null, "" + SiteSale.cut(lv, List.of(a)));
            BlockPos box = new BlockPos(mid + 10, FLOOR + 1, z0 + 4);
            lv.setBlock(box, Blocks.CHEST.defaultBlockState(), FLAGS);
            if (lv.getBlockEntity(box) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest) chest.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 3));
            long before = Bank.balance(p), worth = d.sellBack(a) + d.sellBack(b);
            String first = net.indcomplex.property.PropertyNet.sell(p, lv, d, a);
            r.check("selling one half asks first and changes nothing", d.deeds.contains(a) && d.deeds.contains(b) && Bank.balance(p) == before && first.contains("across the border"), first);
            r.check("it names the other plot and the chest on it", first.contains((b.x0 + b.x1) / 2 + ", " + (b.z0 + b.z1) / 2) && first.contains("1 container with items") && first.contains(box.toShortString()), first);
            String again = net.indcomplex.property.PropertyNet.sell(p, lv, d, a);
            r.check("the second press sells both, each paid once", !d.deeds.contains(a) && !d.deeds.contains(b) && Bank.balance(p) == before + worth, again + " worth " + worth);
            r.check("and says that the chest stayed", again.contains("1 container with items"), again);
            d.deeds.add(a); d.deeds.add(b);
            SiteSale.Joint page = SiteSale.look(p, lv, d, a);
            r.check("the confirm page shows both plots, the sum and the chest", page != null && page.ready() && page.total() == worth && page.inside().equals(List.of(box)), "" + page);
            net.indcomplex.property.PropertyNet.sell(p, lv, d, a);
            r.check("after the confirm page one press sells both", !d.deeds.contains(a) && !d.deeds.contains(b));
            if (lv.getBlockEntity(box) instanceof net.minecraft.world.Container chest) chest.clearContent();
            d.deeds.add(a); d.deeds.add(b);
            for (int i = 0; i < tower.pos.size(); i++) lv.setBlock(tower.pos.get(i), Blocks.AIR.defaultBlockState(), FLAGS);
            r.check("a tower that was taken down and a wall bind nothing", SiteSale.cut(lv, List.of(a)) == null);
            if (net.indcomplex.ship.heli.SitePad.on()) pads(r, lv, p, a, x0, z0, mid);
        } finally {
            net.indcomplex.ship.heli.SitePad.forget(s, mid, z0 + 16);
            set(lv, x0, z0, false);
        }
    }
}
