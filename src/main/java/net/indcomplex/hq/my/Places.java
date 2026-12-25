/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.hq.my;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
import net.indcomplex.business.BizData;
import net.indcomplex.business.Business;
import net.indcomplex.campus.Campus;
import net.indcomplex.campus.CampusData;
import net.indcomplex.campus.Order;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.Lanes;
import net.indcomplex.datacenter.Hosting;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.estate.EstateData;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Row;
import net.indcomplex.manage.Crew;
import net.indcomplex.mining.MineSites;
import net.indcomplex.mining.OreData;
import net.indcomplex.oil.site.OilInstall;
import net.indcomplex.oil.site.OilPlots;
import net.indcomplex.oil.site.OilSites;
import net.indcomplex.oil.site.OilStaff;
import net.indcomplex.oil.site.RefinerySite;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.turnkey.Turnkey;
import net.indcomplex.turnkey.install.Install;
import net.indcomplex.turnkey.install.InstallData;
import net.indcomplex.turnkey.install.InstallNet;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

public final class Places {
    private Places() {}

    public static boolean on() { return Lanes.on("places"); }

    public static final int MAX = 120;
    /** Lines whose rows each belong to one place; the rows of every other line belong to the whole company. */
    private static final Set<String> PLACED = Set.of("oil", "mines", "sites", "shipyard", "data", "power");
    /** Buttons of the buying rows: handled here, not by a Line. */
    public static final String BUY = "@places";

    public static final class Place {
        public String key = "", kind = "", name = "", account = "";
        public int x, z;
        public int x0, z0, x1, z1;
        /** Plot, pad and dock ids this place goes by in the rows of the lines. */
        public final Set<String> tokens = new LinkedHashSet<>();
        public Claim claim;
        public String plot = "";
        public PlaceBook.Shop shop;

        boolean in(int px, int pz) { return px >= x0 && px <= x1 && pz >= z0 && pz <= z1; }
    }

    // ------------------------------------------------------------------ which places
    private static String accountOf(String biz, UUID owner) { return biz == null || biz.isEmpty() ? "p:" + owner : "b:" + biz; }

    private static List<String> accounts(ServerPlayer p) {
        List<String> out = new ArrayList<>();
        out.add("p:" + p.getUUID());
        for (BizData.Biz b : BizData.get(p.server).biz.values()) if (b.role(p.getUUID()) >= BizData.EMPLOYEE) out.add("b:" + b.id);
        return out;
    }

    private static boolean shopMine(ServerPlayer p, PlaceBook.Shop s) {
        BizData.Biz b = s.biz.isEmpty() ? null : BizData.get(p.server).biz.get(s.biz);
        if (b != null) return b.role(p.getUUID()) >= BizData.EMPLOYEE;
        return p.getUUID().equals(s.owner);
    }

    private static Place point(String key, String kind, String name, String account, int x, int z) {
        Place q = new Place();
        q.key = key; q.kind = kind; q.name = name; q.account = account; q.x = x; q.z = z;
        q.x0 = q.x1 = x; q.z0 = q.z1 = z;
        return q;
    }

    private static Place at(List<Place> list, int x, int z) {
        for (Place q : list) if (q.claim != null && q.in(x, z)) return q;
        return null;
    }

    public static List<Place> list(ServerPlayer p) {
        List<Place> out = new ArrayList<>();
        if (!on()) return out;
        ServerLevel ow = p.server.overworld();
        PropertyData pd = PropertyData.get(ow);
        List<String> mine = accounts(p);
        for (List<Claim> claims : List.of(new ArrayList<>(pd.lots.values()), pd.deeds, pd.exts))
            for (Claim c : claims) {
                if (c.owner == null || !c.isMember(p.getUUID())) continue;
                Place q = new Place();
                q.claim = c;
                q.key = "c:" + c.kind.name() + ":" + c.id;
                q.account = accountOf(c.biz, c.owner);
                q.x0 = c.x0; q.z0 = c.z0; q.x1 = c.x1; q.z1 = c.z1;
                q.x = (c.x0 + c.x1) / 2; q.z = (c.z0 + c.z1) / 2;
                if (!c.key.isEmpty()) q.tokens.add(c.key);
                q.kind = "drydock".equals(c.lotKind) ? "Dock" : c.kind == Claim.Kind.LOT ? "Business lot" : "Land";
                q.name = c.business.isEmpty() ? "" : c.business;
                out.add(q);
            }
        if (Lanes.on("oil")) for (RefinerySite s : OilSites.get(p.server).sites.values()) {
            if (!OilStaff.member(p, s)) continue;
            OilPlots.Plot plot = OilPlots.plot(s.plot);
            if (plot == null) continue;
            int x = (plot.box().x0() + plot.box().x1()) / 2, z = (plot.box().z0() + plot.box().z1()) / 2;
            Place q = at(out, x, z);
            if (q == null) {
                q = point("r:" + s.plot, "Refinery", "", accountOf(s.biz, s.owner), x, z);
                q.x0 = plot.box().x0(); q.z0 = plot.box().z0(); q.x1 = plot.box().x1(); q.z1 = plot.box().z1();
                out.add(q);
            }
            q.kind = "Refinery"; q.plot = s.plot; q.tokens.add(s.plot);
            q.account = accountOf(s.biz, s.owner);
        }
        for (OreData.Plot m : OreData.get(p.server).plots.values()) {
            String account = null;
            for (String a : mine) if (Crew.cargoId(a).equals(m.account)) account = a;
            if (account == null) continue;
            Place q = null;
            for (Place o : out) if (o.tokens.contains(m.pad)) q = o;
            MineSites.Site site = MineSites.byId(m.site);
            if (q == null) {
                q = point("m:" + m.pad, "Mine", "", account, 0, 0);
                out.add(q);
            }
            q.kind = "Mine"; q.tokens.add(m.pad);
            if (q.name.isEmpty() && site != null) q.name = site.name;
        }
        var centres = centres(p);
        for (String a : mine) {
            for (Hosting.Site d : centres.getOrDefault(hostKey(a), List.of())) {
                BlockPos at = BlockPos.of(d.key);
                Place q = at(out, at.getX(), at.getZ());
                if (q == null) { q = point("d:" + d.key, "Data center", "", a, at.getX(), at.getZ()); out.add(q); }
                if (q.kind.equals("Land") || q.kind.equals("Business lot") || q.kind.equals("Data center")) q.kind = "Data center";
            }
        }
        ConstructData cd = ConstructData.get(ow);
        for (ConstructData.Site c : cd.sites.values()) {
            if (c.wall) continue;
            Place q = at(out, c.cx, c.cz);
            if (q != null && (q.kind.equals("Land") || q.kind.equals("Business lot"))) q.kind = "Factory";
        }
        for (PlaceBook.Shop s : PlaceBook.get(p.server).shops.values()) {
            if (!shopMine(p, s)) continue;
            BlockPos at = BlockPos.of(s.pos);
            Place q = point("s:" + s.pos, "Shop", s.name, accountOf(s.biz, s.owner), at.getX(), at.getZ());
            q.shop = s;
            out.add(q);
        }
        for (Place q : out) if (q.name.isEmpty()) q.name = q.kind + " at " + q.x + ", " + q.z;
        return out.size() > MAX ? new ArrayList<>(out.subList(0, MAX)) : out;
    }

    private static Map<UUID, List<Hosting.Site>> centres;
    private static Object centresIn;
    private static int centresTick;

    private static Map<UUID, List<Hosting.Site>> centres(ServerPlayer p) {
        int tick = p.server.getTickCount();
        if (centres == null || centresIn != p.server || tick - centresTick >= 100 || tick < centresTick) {
            centres = Hosting.sites(p.server); centresIn = p.server; centresTick = tick;
        }
        return centres;
    }

    private static UUID hostKey(String account) {
        String biz = Crew.bizId(account);
        return biz.isEmpty() ? Crew.person(account) : UUID.nameUUIDFromBytes(("indc-company:" + biz).getBytes(StandardCharsets.UTF_8));
    }

    public static Place find(ServerPlayer p, String key) {
        for (Place q : list(p)) if (q.key.equals(key)) return q;
        return null;
    }

    // ------------------------------------------------------------------ rows of one place
    private static boolean belongs(ServerPlayer p, Place q, Row r) {
        String k = r.key();
        for (String t : q.tokens) {
            if (k.equals(t) || k.startsWith(t + ":") || k.equals("crew" + t)) return true;
        }
        if (r.provider().equals("shipyard")) for (String t : q.tokens) if (k.startsWith(t)) return true;
        for (Action a : r.actions()) {
            CompoundTag g = a.args();
            for (String n : new String[]{"plot", "pad", "dock"}) if (g.contains(n) && q.tokens.contains(g.getString(n))) return true;
            if (g.contains("x") && g.contains("z") && q.claim != null && q.in(g.getInt("x"), g.getInt("z"))) return true;
        }
        if (r.provider().equals("sites") && q.claim != null) {
            int colon = k.indexOf(':');
            String id = colon < 0 ? "" : k.substring(colon + 1);
            for (EstateData.Site s : EstateData.get(p.server).sites.values()) {
                if (!s.claims.contains(q.claim.id)) continue;
                if (id.equals(String.valueOf(s.id))) return true;
                for (UUID u : s.sorters) if (id.equals(u.toString())) return true;
            }
        }
        return false;
    }

    private static List<Row> lineRows(ServerPlayer p, String account, Line.Page page, Map<String, List<Row>> cache) {
        return cache.computeIfAbsent(account + "|" + page, k -> {
            List<Row> out = new ArrayList<>();
            for (Line l : Lines.all()) {
                if (!MyState.runs(l, p, account)) continue;
                List<Row> rows = MyState.rows(l, p, account, page);
                out.addAll(rows);
            }
            return out;
        });
    }

    private static List<Row> ownRows(ServerPlayer p, Place q, Line.Page page, Map<String, List<Row>> cache) {
        List<Row> out = new ArrayList<>();
        for (Row r : lineRows(p, q.account, page, cache)) if (PLACED.contains(r.provider()) && belongs(p, q, r)) out.add(r);
        return out;
    }

    // ------------------------------------------------------------------ the list
    private static Order building(ServerPlayer p, Place q) {
        if (q.claim == null) return null;
        for (Order o : CampusData.get(p.server).orders.values())
            if (o.open() && o.claimKind == q.claim.kind && o.claimId == q.claim.id) return o;
        return null;
    }

    private static List<InstallData.Line> waiting(ServerPlayer p, Place q) {
        List<InstallData.Line> out = new ArrayList<>();
        if (q.claim == null) return out;
        ConstructData cd = ConstructData.get(p.server.overworld());
        Order o = building(p, q);
        for (InstallData.Line l : InstallData.get(p.server).lines.values()) {
            ConstructData.Site c = l.site > 0 ? cd.sites.get(l.site) : null;
            if (c != null ? q.in(c.cx, c.cz) : o != null && l.order == o.id) out.add(l);
        }
        return out;
    }

    /** {light, words} of one place. */
    private static MyState.Light light(ServerPlayer p, Place q, Map<String, List<Row>> cache) {
        if (q.shop != null) {
            if (!q.shop.open) return new MyState.Light(MyState.AMBER, "Closed");
            if (q.shop.stock.isEmpty()) return new MyState.Light(MyState.AMBER, "Nothing is for sale");
            if (q.shop.empty > 0) return new MyState.Light(MyState.RED, q.shop.empty == 1 ? "1 thing is sold out" : q.shop.empty + " things are sold out");
            return new MyState.Light(MyState.GREEN, "Selling");
        }
        List<Row> jobs = new ArrayList<>(ownRows(p, q, Line.Page.JOBS, cache)), staff = ownRows(p, q, Line.Page.STAFF, cache);
        jobs.addAll(ownRows(p, q, Line.Page.NEEDS, cache));
        MyState.Light l = MyState.light(jobs, staff);
        if (l.light() == MyState.RED) return l;
        for (InstallData.Line w : waiting(p, q)) if (!w.why.isEmpty()) return new MyState.Light(MyState.AMBER, "A machine is waiting: " + w.why);
        if (l.light() != MyState.GREY) return l;
        Order o = building(p, q);
        if (o != null) return new MyState.Light(MyState.GREEN, "Building work in progress (order " + o.id + ")");
        return jobs.isEmpty() && staff.isEmpty() ? new MyState.Light(MyState.GREY, "Nothing needs you") : l;
    }

    /** -1 = nothing keeps a record of what this place earns. */
    private static long today(ServerPlayer p, Place q) {
        PlaceBook b = PlaceBook.get(p.server);
        long day = Bank.day(p.server), sum = 0;
        if (q.shop != null) return b.today("shop:" + q.shop.pos, day);
        if (q.tokens.isEmpty() || !(q.kind.equals("Refinery") || q.kind.equals("Mine"))) return -1;
        for (String t : q.tokens) sum += b.today("oil:" + t, day) + b.today("mine:" + t, day);
        return sum;
    }

    static ListTag cards(ServerPlayer p) {
        Map<String, List<Row>> cache = new HashMap<>();
        record Card(CompoundTag tag, int light, String name) {}
        List<Card> out = new ArrayList<>();
        for (Place q : list(p)) {
            MyState.Light l = light(p, q, cache);
            CompoundTag c = new CompoundTag();
            c.putString("key", q.key);
            c.putString("name", q.name);
            c.putString("kind", q.kind);
            c.putString("where", q.x == 0 && q.z == 0 ? "" : q.x + ", " + q.z);
            c.putString("owner", ownerName(p, q.account));
            long t = today(p, q);
            if (t >= 0) c.putLong("today", t);
            c.putInt("light", l.light());
            c.putString("line", l.text());
            out.add(new Card(c, l.light(), q.name));
        }
        out.sort(Comparator.<Card>comparingInt(Card::light).thenComparing(Card::name));
        ListTag tags = new ListTag();
        for (Card c : out) tags.add(c.tag());
        return tags;
    }

    private static String ownerName(ServerPlayer p, String account) {
        if (account.startsWith("b:")) {
            BizData.Biz b = BizData.get(p.server).biz.get(account.substring(2));
            return b == null ? "A closed company" : b.name;
        }
        return account.equals("p:" + p.getUUID()) ? "Your own" : "Shared with you";
    }

    // ------------------------------------------------------------------ one place
    private static Row row(String key, String title, String detail, String alert, Action... a) {
        return new Row(BUY, key, title, detail, alert, List.of(a));
    }

    private static Action act(String id, String label, boolean confirm, CompoundTag args) { return new Action(id, label, args, confirm); }

    private static CompoundTag tag(String k, String v) {
        CompoundTag t = new CompoundTag();
        t.putString(k, v);
        return t;
    }

    private static Action showMe(ServerPlayer p, Place q) {
        CompoundTag t = new CompoundTag();
        t.putInt("x", q.x);
        t.putInt("y", p.blockPosition().getY());
        t.putInt("z", q.z);
        return new Action("showme", "Show me", t, false);
    }

    /** {heading, rows} groups of one page of a place. */
    private static Map<String, List<Row>> groups(ServerPlayer p, Place q, String page) {
        Map<String, List<Row>> cache = new HashMap<>();
        Map<String, List<Row>> out = new LinkedHashMap<>();
        boolean whole = MyState.mine(p, q.account);
        List<Row> here = new ArrayList<>();
        switch (page) {
            case "JOBS" -> {
                String about = q.kind + " - " + ownerName(p, q.account) + (q.x == 0 && q.z == 0 ? "" : " - at " + q.x + ", " + q.z);
                long t = today(p, q);
                here.add(row("about", q.name, about + (t >= 0 ? ". Earned today: " + Money.fmt(t) : ""), "",
                        q.x == 0 && q.z == 0 ? new Action[0] : new Action[]{showMe(p, q)}));
                Order o = building(p, q);
                if (o != null) here.add(row("order", "Building order " + o.id, "The builders are on it.", "",
                        act("client:sites", "Open Sites", false, new CompoundTag())));
                if (net.indcomplex.minemgmt.MineMgmt.on()) for (String pad : q.tokens) if (OreData.get(p.server).plots.containsKey(pad))
                    here.add(row("minepage" + pad, "Mine page", "Crew, supplies, and the ore: keep, sell, deliver or mill it.", "", act("client:mine", "Open mine page", false, tag("pad", pad))));
                here.addAll(ownRows(p, q, Line.Page.JOBS, cache));
                if (q.shop != null) for (int i = 0; i < q.shop.sales.size(); i++) here.add(row("sale" + i, q.shop.sales.get(i), "", ""));
                out.put(q.shop != null ? "Sales" : "Orders and work", here);
            }
            case "NEEDS" -> {
                if (q.shop != null) {
                    int i = 0;
                    for (String s : q.shop.stock) {
                        boolean none = s.startsWith("0x ");
                        here.add(row("stock" + i++, s, "", none ? "Sold out: put more on the counter." : ""));
                    }
                    if (here.isEmpty()) here.add(row("stock", "Nothing on the counter", "Use the counter to list goods.", ""));
                } else here.addAll(ownRows(p, q, Line.Page.NEEDS, cache));
                out.put("Stock and needs", here);
            }
            case "STAFF" -> {
                here.addAll(ownRows(p, q, Line.Page.STAFF, cache));
                out.put("Staff here", here);
                if (whole) {
                    List<Row> all = new ArrayList<>();
                    for (Row r : lineRows(p, q.account, Line.Page.STAFF, cache)) if (!PLACED.contains(r.provider())) all.add(r);
                    out.put("Managers, wages and Automatic (" + ownerName(p, q.account) + ", works at all its places)", all);
                }
            }
            case "MONEY" -> {
                long t = today(p, q);
                if (q.shop != null) here.add(row("take", "Earned today " + Money.fmt(Math.max(0, t)), "All time " + Money.fmt(q.shop.total), ""));
                else if (t >= 0) here.add(row("take", "Earned today " + Money.fmt(t), "Sales from this place since the game day began.", ""));
                else here.add(row("take", "Earnings are counted per account", "No separate record for this place: they show under " + ownerName(p, q.account) + ".", ""));
                here.addAll(ownRows(p, q, Line.Page.MONEY, cache));
                out.put("This place", here);
                if (whole) {
                    List<Row> all = new ArrayList<>();
                    for (Row r : lineRows(p, q.account, Line.Page.MONEY, cache)) if (r.provider().equals("office")) all.add(r);
                    out.put(ownerName(p, q.account), all);
                }
            }
            case "DELIVER" -> {
                for (InstallData.Line l : waiting(p, q)) {
                    CompoundTag a = new CompoundTag();
                    a.putInt("line", l.id);
                    here.add(row("inst" + l.id, Install.itemName(l.item) + " on its way",
                            "Paid " + Money.fmt(l.paid) + ". " + (l.why.isEmpty() ? "The crew installs it when the building is ready." : l.why), "",
                            act("refund", "Cancel and refund " + Money.fmt(l.paid), true, a)));
                }
                if (here.isEmpty()) here.add(row("none", "No machine is on its way", "Buy them under Buy machines.", ""));
                out.put("Machines on the way", here);
                if (whole) {
                    List<Row> all = new ArrayList<>();
                    for (Row r : lineRows(p, q.account, Line.Page.JOBS, cache))
                        if (r.provider().equals("cargo") || r.provider().equals("haul")) all.add(r);
                    out.put("Trucks, ships and drivers of " + ownerName(p, q.account), all);
                }
            }
            case "MACHINES" -> machines(p, q, out);
            default -> {}
        }
        return out;
    }

    // ------------------------------------------------------------------ buy and install
    private static void machines(ServerPlayer p, Place q, Map<String, List<Row>> out) {
        if (!q.plot.isEmpty()) refinery(p, q, out);
        boolean any = false;
        if (q.claim != null && Turnkey.on()) for (CompoundTag page : targets(p, q)) {
            any = true;
            String key = page.getString("key"), payer = Business.payerName(p);
            List<Row> rows = new ArrayList<>();
            if (!page.getString("power").isEmpty()) rows.add(row(key + "power", "Power", page.getString("power"), ""));
            for (Tag t : page.getList("packs", Tag.TAG_COMPOUND)) {
                CompoundTag k = (CompoundTag) t;
                if (k.getInt("n") == 0) continue;
                long total = k.getLong("list") + k.getLong("fee");
                CompoundTag a = tag("target", key);
                a.putString("set", k.getString("set"));
                a.putLong("shown", total);
                rows.add(row(key + "pack" + k.getString("set"), "All of it: " + k.getString("label") + ", " + k.getInt("n") + " machines",
                        Money.fmt(k.getLong("list")) + " plus " + Money.fmt(k.getLong("fee")) + " fitting = " + Money.fmt(total) + " installed. Paid from " + payer + ".", "",
                        act("pack", "Buy all for " + Money.fmt(total), true, a)));
            }
            Map<String, List<CompoundTag>> byName = new LinkedHashMap<>();
            for (Tag t : page.getList("spots", Tag.TAG_COMPOUND)) byName.computeIfAbsent(((CompoundTag) t).getString("name"), n -> new ArrayList<>()).add((CompoundTag) t);
            byName.forEach((name, spots) -> {
                List<CompoundTag> free = spots.stream().filter(s -> s.getString("state").equals("empty")).toList();
                long filled = spots.stream().filter(s -> s.getString("state").equals("filled")).count();
                long coming = spots.stream().filter(s -> s.getString("state").equals("ordered")).count();
                String have = filled + " in place" + (coming > 0 ? ", " + coming + " on the way" : "");
                if (free.isEmpty()) { rows.add(row(key + name, name + ": no free spot", have, "")); return; }
                CompoundTag s = free.get(0);
                long total = s.getLong("price") + s.getLong("fee");
                CompoundTag a = tag("target", key);
                a.putString("spot", s.getString("id"));
                a.putLong("shown", total);
                rows.add(row(key + name, name + ": " + free.size() + (free.size() == 1 ? " free spot" : " free spots"),
                        Money.fmt(total) + " installed each. " + have + ". Paid from " + payer + ".", "",
                        act("one", "Buy one for " + Money.fmt(total), true, a)));
            });
            rows.add(row(key + "full", "Full equipment screen", "Every spot on its own, and power.", "",
                    act("client:equip", "Open", false, tag("key", key))));
            out.put(page.getString("label"), rows);
        }
        if (!any && q.plot.isEmpty()) {
            String why = q.shop != null ? "A shop counter takes no machines: stock it with goods." : !Turnkey.on() ? Turnkey.OFF
                    : "No building here takes ordered installs. Buy in Machines, stand where you want it and press Install in Services, or order a building under Sites.";
            out.put("Buy and install machines", new ArrayList<>(List.of(row("none", "Nothing to install here", why, "",
                    q.claim != null ? new Action[]{act("client:app", "Machines", false, tag("app", "machines")), act("client:app", "Services", false, tag("app", "services")),
                            act("client:sites", "Open Sites", false, new CompoundTag())} : new Action[0]))));
        }
    }

    /** The equipment pages of the buildings on this place, the same ones the equipment screen shows. */
    private static List<CompoundTag> targets(ServerPlayer p, Place q) {
        List<CompoundTag> out = new ArrayList<>();
        for (Install.Target t : Install.targets(p)) {
            if (!q.in(t.x(), t.z()) || out.size() >= 8) continue;
            out.add(InstallNet.page(p, t.key(), true));
        }
        return out;
    }

    private static void refinery(ServerPlayer p, Place q, Map<String, List<Row>> out) {
        RefinerySite s = OilSites.get(p.server).sites.get(q.plot);
        if (s == null) return;
        boolean boss = OilStaff.manages(p, s);
        List<Row> rows = new ArrayList<>();
        for (int k = 0; k < OilInstall.KINDS; k++) {
            int free = OilInstall.free(s, k);
            long each = OilInstall.each(k);
            String name = OilInstall.NAMES[k];
            if (free <= 0) { rows.add(row(q.plot + "k" + k, name + ": no free spot", "Filled or paid for.", "")); continue; }
            String why = OilInstall.why(p.server, s, k);
            CompoundTag a = tag("plot", q.plot);
            a.putInt("kind", k);
            a.putLong("shown", each);
            rows.add(row(q.plot + "k" + k, name + ": " + free + (free == 1 ? " free spot" : " free spots"),
                    Money.fmt(each) + " installed each." + (why == null || why.isEmpty() ? "" : " " + why), "",
                    boss ? new Action[]{act("oil", "Buy one for " + Money.fmt(each), true, a)} : new Action[0]));
        }
        out.put("Refinery equipment (paid by the refinery's account)", rows);
    }

    /** A press on a buying row. Every call used here checks rights and money itself. */
    static net.indcomplex.hq.Outcome press(ServerPlayer p, Place q, String action, CompoundTag a) {
        if (action.equals("oil")) {
            RefinerySite s = OilSites.get(p.server).sites.get(q.plot);
            int k = a.getInt("kind");
            if (s == null || k < 0 || k >= OilInstall.KINDS) return net.indcomplex.hq.Outcome.no("That is not your refinery.");
            int[] want = new int[OilInstall.KINDS];
            want[k] = 1;
            long before = s.due.size() + s.units.size() + s.tanks.size() + s.pumpjacks.size();
            String say = OilInstall.buy(p, s, want, a.getLong("shown"));
            return new net.indcomplex.hq.Outcome(s.due.size() + s.units.size() + s.tanks.size() + s.pumpjacks.size() > before, say);
        }
        if (action.equals("refund")) {
            for (InstallData.Line l : waiting(p, q))
                if (l.id == a.getInt("line")) return done(Install.refund(p, l.id), "Paid back to the account that paid.");
            return net.indcomplex.hq.Outcome.no("That order is gone.");
        }
        Install.Target t = null;
        for (Install.Target x : Install.targets(p)) if (x.key().equals(a.getString("target")) && q.in(x.x(), x.z())) t = x;
        if (t == null) return net.indcomplex.hq.Outcome.no("That building is not yours.");
        CompoundTag page = InstallNet.page(p, t.key(), true);
        long now = -1;
        if (action.equals("pack")) {
            for (Tag x : page.getList("packs", Tag.TAG_COMPOUND)) {
                CompoundTag k = (CompoundTag) x;
                if (k.getString("set").equals(a.getString("set")) || Install.setName(a.getString("set")).equals(k.getString("label"))) now = k.getLong("list") + k.getLong("fee");
            }
        } else if (action.equals("one")) {
            for (Tag x : page.getList("spots", Tag.TAG_COMPOUND)) {
                CompoundTag s = (CompoundTag) x;
                if (s.getString("id").equals(a.getString("spot")) && s.getString("state").equals("empty")) now = s.getLong("price") + s.getLong("fee");
            }
        } else return net.indcomplex.hq.Outcome.no("That button does nothing here.");
        if (now < 0) return net.indcomplex.hq.Outcome.no("That is no longer on offer.");
        if (now > a.getLong("shown")) return net.indcomplex.hq.Outcome.no("The price changed. Look at the list again.");
        String why = action.equals("pack") ? Install.buyPackage(p, t, a.getString("set"), true)
                : Install.buy(p, List.of(t), List.of(a.getString("spot")));
        return done(why, "Bought. The crew installs it; you carry nothing.");
    }

    private static net.indcomplex.hq.Outcome done(String why, String ok) {
        return why.isEmpty() ? net.indcomplex.hq.Outcome.yes(ok) : net.indcomplex.hq.Outcome.no(why);
    }

    // ------------------------------------------------------------------ the page
    static CompoundTag state(ServerPlayer p, Place q, String page, String say, boolean ok) {
        CompoundTag t = new CompoundTag();
        t.putString("say", say);
        t.putBoolean("ok", ok);
        t.putString("account", q.account);
        t.putString("place", q.key);
        t.putString("page", page);
        t.putString("name", q.name);
        BizData.Biz b = q.account.startsWith("b:") ? BizData.get(p.server).biz.get(q.account.substring(2)) : null;
        t.putLong("bal", b != null ? b.balance : Bank.balance(p));
        ListTag rows = new ListTag();
        int more = 0;
        for (var group : groups(p, q, page).entrySet())
            for (Row r : group.getValue()) {
                if (rows.size() >= 150) { more++; continue; }
                CompoundTag c = r.toTag();
                c.putString("line", group.getKey());
                rows.add(c);
            }
        t.put("rows", rows);
        t.putInt("more", more);
        return t;
    }
}
