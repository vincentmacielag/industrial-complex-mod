/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.hq.my;

import net.indcomplex.construct.Catalogue;
import net.indcomplex.campus.Slot;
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
import net.indcomplex.shop.ShopRegistry;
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
        public final List<Claim> claims = new ArrayList<>();
        public String plot = "";
        public PlaceBook.Shop shop;
        public final List<String> buildings = new ArrayList<>();
        public String label = "";
        public boolean auto;
        /** When a single plot holds multiple distinct factories (e.g. Chip Fab + Jet Engine Plant), each split entry pins its own Plant. */
        public net.indcomplex.chips.FabRole.Plant plant;

        boolean in(int px, int pz) {
            if (claims.isEmpty()) return px >= x0 && px <= x1 && pz >= z0 && pz <= z1;
            for (Claim c : claims) if (c.contains(px, pz)) return true;
            return false;
        }
    }

    // ------------------------------------------------------------------ which places
    static String accountOf(String biz, UUID owner) { return biz == null || biz.isEmpty() ? "p:" + owner : "b:" + biz; }

    static List<String> accounts(ServerPlayer p) {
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
                q.claims.add(c);
                q.key = "c:" + c.kind.name() + ":" + c.id;
                q.account = accountOf(c.company() ? c.biz : "", c.owner);
                q.x0 = c.x0; q.z0 = c.z0; q.x1 = c.x1; q.z1 = c.z1;
                q.x = (c.x0 + c.x1) / 2; q.z = (c.z0 + c.z1) / 2;
                if (!c.key.isEmpty()) q.tokens.add(c.key);
                q.kind = "drydock".equals(c.lotKind) ? "Dock" : c.kind == Claim.Kind.LOT ? "Business lot" : "Land";
                q.name = c.business.isEmpty() ? "" : c.business;
                out.add(q);
            }
        join(p, ow, out);
        if (Lanes.on("oil")) for (RefinerySite s : OilSites.get(p.server).sites.values()) {
            if (!OilStaff.member(p, s)) continue;
            OilPlots.Plot plot = OilPlots.plot(s.plot);
            if (plot == null) continue;
            int x = (plot.box().x0() + plot.box().x1()) / 2, z = (plot.box().z0() + plot.box().z1()) / 2;
            String rbiz = !s.biz.isEmpty() && BizData.get(p.server).biz.containsKey(s.biz) ? s.biz : "";
            Place q = at(out, x, z);
            if (q == null) {
                q = point("r:" + s.plot, "Refinery", "", accountOf(rbiz, s.owner), x, z);
                q.x0 = plot.box().x0(); q.z0 = plot.box().z0(); q.x1 = plot.box().x1(); q.z1 = plot.box().z1();
                out.add(q);
            }
            q.kind = "Refinery"; q.plot = s.plot; q.tokens.add(s.plot);
            q.account = accountOf(rbiz, s.owner);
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
        if (Lanes.on("parity2") && Lanes.on("data")) for (long n : net.indcomplex.datacenter.DcData.get(p.server).nodes.keySet()) {   // 040 parity2: also one that is not finished
            Place q = at(out, BlockPos.getX(n), BlockPos.getZ(n));
            if (q != null && (q.kind.equals("Land") || q.kind.equals("Business lot")) && !machinesOnly(p, q)) q.kind = "Data center";
        }
        ConstructData cd = ConstructData.get(ow);
        for (ConstructData.Site c : cd.sites.values()) {
            if (c.wall) continue;
            Place q = at(out, c.cx, c.cz);
            if (q != null && (q.kind.equals("Land") || q.kind.equals("Business lot"))) q.kind = "Factory";
        }
        for (Place q : out) if ((q.kind.equals("Land") || q.kind.equals("Business lot")) && station(p, q) && !machinesOnly(p, q)) q.kind = "Power station";   // 040 parity2
        for (PlaceBook.Shop s : PlaceBook.get(p.server).shops.values()) {
            if (!shopMine(p, s)) continue;
            BlockPos at = BlockPos.of(s.pos);
            String sbiz = !s.biz.isEmpty() && BizData.get(p.server).biz.containsKey(s.biz) ? s.biz : "";
            Place q = point("s:" + s.pos, "Shop", s.name, accountOf(sbiz, s.owner), at.getX(), at.getZ());
            q.shop = s;
            out.add(q);
        }
        if (Floor.on()) {
            List<Place> expanded = new ArrayList<>(out.size());
            for (Place q : out) {
                boolean alsoDataCenter = q.kind.equals("Data center");
                if (q.claim == null || !(q.kind.equals("Factory") || q.kind.equals("Land") || q.kind.equals("Business lot") || alsoDataCenter)) {
                    expanded.add(q);
                    continue;
                }
                List<net.indcomplex.chips.FabRole.Plant> foundPlants = new ArrayList<>();
                for (var x : net.indcomplex.chips.FabRole.Plant.values()) {
                    if (x.metal() && !onlyMill(p, q)) continue;   // 040 parity: a workshop with a plate mill stays a workshop
                    if (q.claims.stream().anyMatch(c -> !net.indcomplex.chips.FabCrew.machines(p.server, x, c.x0, c.z0, c.x1, c.z1).isEmpty())) {
                        foundPlants.add(x);
                    }
                }
                if (alsoDataCenter && foundPlants.isEmpty()) {
                    expanded.add(q);
                    continue;
                }
                if (alsoDataCenter) {
                    // Keep the Data center card visible AND also emit each factory on the same plot!
                    expanded.add(q);
                }
                if (!alsoDataCenter && !foundPlants.isEmpty()) q.kind = "Factory";
                if (q.kind.equals("Factory") || alsoDataCenter) buildings(p, q, cd);
                // Also detect distinct factory buildings (even before machines are installed) or hired crews on the plot
                for (String b : q.buildings) {
                    var bp = Floor.plantOfBuilding(b);
                    if (bp != null && !foundPlants.contains(bp)) foundPlants.add(bp);
                }
                for (var x : net.indcomplex.chips.FabRole.Plant.values()) {
                    if (!foundPlants.contains(x) && !Floor.team(p, q, x).isEmpty()) foundPlants.add(x);
                }
                long majorPlants = foundPlants.stream().filter(x -> !x.metal()).count();
                if (majorPlants >= 2 || (alsoDataCenter && !foundPlants.isEmpty())) {
                    // Include Plate/Ingot Mills present on the plot so mills never vanish when splitting a multi-plant plot
                    for (var x : net.indcomplex.chips.FabRole.Plant.values()) {
                        if (x.metal() && !foundPlants.contains(x)
                                && q.claims.stream().anyMatch(c -> !net.indcomplex.chips.FabCrew.machines(p.server, x, c.x0, c.z0, c.x1, c.z1).isEmpty())) {
                            foundPlants.add(x);
                        }
                    }
                    for (var pl : foundPlants) {
                        Place sub = new Place();
                        sub.claim = q.claim;
                        sub.claims.addAll(q.claims);
                        sub.tokens.addAll(q.tokens);
                        sub.key = q.key + "@" + pl.name();
                        sub.kind = "Factory";
                        sub.account = q.account;
                        sub.x0 = q.x0; sub.z0 = q.z0; sub.x1 = q.x1; sub.z1 = q.z1;
                        sub.x = q.x; sub.z = q.z;
                        sub.plant = pl;
                        for (String b : q.buildings) if (Floor.plantOfBuilding(b) == pl) sub.buildings.add(b);
                        String buildingTitle = sub.buildings.isEmpty() ? pl.title : sub.buildings.get(0).replace(UNBUILT, "");
                        sub.label = buildingTitle;
                        sub.buildings.sort(Comparator.comparing((String b) -> !b.startsWith(sub.label)));
                        // Position at this specific facility's machines, or its building center if machines aren't installed yet
                        int oldX = sub.x, oldZ = sub.z;
                        at(p, sub, pl);
                        if (sub.x == oldX && sub.z == oldZ) {
                            for (ConstructData.Site cs : cd.sites.values()) {
                                if (cs.wall || !q.in(cs.cx, cs.cz)) continue;
                                Catalogue.Piece pc = Catalogue.piece(cs.what);
                                if (pc != null && (Floor.plantOfBuilding(pc.label()) == pl || Floor.plantOfBuilding(cs.what) == pl)) {
                                    sub.x = cs.cx; sub.z = cs.cz; break;
                                }
                            }
                        }
                        if (!q.name.isEmpty()) sub.name = q.name + " - " + sub.label;
                        expanded.add(sub);
                    }
                    continue;
                }
                var plant = foundPlants.isEmpty() ? null : foundPlants.get(0);
                if (plant != null && (!plant.metal() || onlyMill(p, q))
                        && q.claims.stream().anyMatch(c -> !net.indcomplex.chips.FabCrew.machines(p.server, plant, c.x0, c.z0, c.x1, c.z1).isEmpty())) {
                    // a place with a factory's own machines is that factory, whatever else stands on it
                    at(p, q, plant);
                    q.label = plant.title;
                    q.buildings.sort(Comparator.comparing((String b) -> !b.startsWith(plant.title)));
                }
                expanded.add(q);
            }
            out = expanded;
        }
        for (Place q : out) if (q.name.isEmpty()) {
            q.auto = true;
            boolean own = !q.buildings.isEmpty() && q.buildings.get(0).startsWith(q.label);   // the name is that of the first building
            int more = q.buildings.size() - (own ? 1 : 0);
            String loc = where(q.x, q.z);
            q.name = q.label.isEmpty() ? q.kind + " · " + loc
                    : q.label + (more > 0 ? " + " + more + " more" : "") + " · " + loc
                    + (own && q.buildings.get(0).endsWith(UNBUILT) ? UNBUILT : "");
        }
        return out.size() > MAX ? new ArrayList<>(out.subList(0, MAX)) : out;
    }

    /** Plain-English location tag for menus & hiring: e.g. "Valemont (1200, -450)" or "(1200, -450)". */
    public static String where(int x, int z) {
        try {
            var nm = net.indcomplex.map.NationMap.get();
            if (nm != null) {
                String nid = nm.nationAt(x, z);
                if (nid != null && !nid.isEmpty()) {
                    var n = net.indcomplex.factions.Nation.get(nid);
                    String cname = n != null && n.name() != null && !n.name().isEmpty() ? n.name() : nid.replace('_', ' ');
                    return cname + " (" + x + ", " + z + ")";
                }
            }
        } catch (Throwable ignored) {}
        return "(" + x + ", " + z + ")";
    }

    static boolean onlyMill(ServerPlayer p, Place q) {
        String mill = net.indcomplex.machine.MachineType.PLATE_MILL.display;
        for (ShopRegistry.Rec r : ShopRegistry.get(p.server).recs.values())
            if ("minecraft:overworld".equals(r.dim) && q.in(r.pos.getX(), r.pos.getZ()) && !mill.equals(r.snap.getString("type"))) return false;
        return true;
    }

    private static void at(ServerPlayer p, Place q, net.indcomplex.chips.FabRole.Plant plant) {
        List<BlockPos> m = new ArrayList<>();
        for (Claim c : q.claims) net.indcomplex.chips.FabCrew.machines(p.server, plant, c.x0, c.z0, c.x1, c.z1).forEach(r -> m.add(r.pos));
        if (m.isEmpty()) return;
        long x = 0, z = 0;
        for (BlockPos b : m) { x += b.getX(); z += b.getZ(); }
        int ax = (int) (x / m.size()), az = (int) (z / m.size());
        BlockPos near = java.util.Collections.min(m, Comparator.comparingLong(b -> (long) (b.getX() - ax) * (b.getX() - ax) + (long) (b.getZ() - az) * (b.getZ() - az)));
        q.x = near.getX(); q.z = near.getZ();
    }

    private static final String UNBUILT = " (under construction)";

    private static void join(ServerPlayer p, ServerLevel ow, List<Place> out) {
        EstateData sites = EstateData.get(p.server);
        ConstructData cons = ConstructData.get(ow);
        for (int i = 0; i < out.size(); i++) {
            Place a = out.get(i);
            for (int j = i + 1; j < out.size(); j++) {
                if (!together(p, sites, cons, ow, a, out.get(j))) continue;
                Place b = out.remove(j);
                a.claims.addAll(b.claims);
                a.tokens.addAll(b.tokens);
                a.x0 = Math.min(a.x0, b.x0); a.z0 = Math.min(a.z0, b.z0); a.x1 = Math.max(a.x1, b.x1); a.z1 = Math.max(a.z1, b.z1);
                j = i;   // the bigger place may now reach one passed over before
            }
            if (a.claims.size() < 2) continue;
            a.claims.sort(Comparator.<Claim>comparingInt(c -> c.kind.ordinal()).thenComparingInt(c -> c.id));
            Claim first = a.claims.get(0);
            a.claim = first;
            a.key = "c:" + first.kind.name() + ":" + first.id;
            a.x = (first.x0 + first.x1) / 2; a.z = (first.z0 + first.z1) / 2;
            a.kind = "drydock".equals(first.lotKind) ? "Dock" : first.kind == Claim.Kind.LOT ? "Business lot" : "Land";
            a.name = "";
            for (Claim c : a.claims) if (!c.business.isEmpty()) { a.name = c.business; break; }
        }
    }

    private static boolean together(ServerPlayer p, EstateData sites, ConstructData cons, ServerLevel ow, Place a, Place b) {
        Claim x = a.claim, y = b.claim;
        if (x == null || y == null) return false;
        String xb = x.company() ? x.biz : "", yb = y.company() ? y.biz : "";
        if (!xb.equals(yb)) return false;
        if (xb.isEmpty() && !java.util.Objects.equals(x.owner, y.owner)) return false;
        boolean oilA = false, oilB = false, near = false, site = false;
        for (Claim c : a.claims) { if (mine(c)) return false; oilA |= net.indcomplex.oil.site.OilLand.isOilPlot(c); }
        for (Claim d : b.claims) { if (mine(d)) return false; oilB |= net.indcomplex.oil.site.OilLand.isOilPlot(d); }
        if (oilA && oilB) return false;
        for (Claim c : a.claims) for (Claim d : b.claims) {
            near |= d.x0 <= c.x1 + 1 && d.x1 >= c.x0 - 1 && d.z0 <= c.z1 + 1 && d.z1 >= c.z0 - 1;
            if (c.kind == Claim.Kind.DEED && d.kind == Claim.Kind.DEED)
                for (EstateData.Site s : sites.sites.values()) site |= s.claims.contains(c.id) && s.claims.contains(d.id);
        }
        if (site) return true;
        if (!near) return false;
        for (Claim c : a.claims) for (Claim d : b.claims)
            if (!c.business.isEmpty() && !d.business.isEmpty() && !c.business.equals(d.business)) return false;
        Set<String> one = stands(p, cons, a), two = stands(p, cons, b);
        return one.isEmpty() || two.isEmpty() || !java.util.Collections.disjoint(one, two);
    }

    /** The kinds of factory with machines on this land, and the buildings on it. */
    private static Set<String> stands(ServerPlayer p, ConstructData cons, Place q) {
        Set<String> out = new java.util.HashSet<>();
        for (Claim c : q.claims) {
            for (var plant : net.indcomplex.chips.FabRole.Plant.values())
                if (!plant.metal() && !net.indcomplex.chips.FabCrew.machines(p.server, plant, c.x0, c.z0, c.x1, c.z1).isEmpty()) out.add(plant.name());
            for (ConstructData.Site s : cons.sites.values()) {
                Catalogue.Piece piece = s.wall || !c.contains(s.cx, s.cz) ? null : Catalogue.piece(s.what);
                if (piece != null) out.add(piece.label());
            }
        }
        return out;
    }

    private static boolean mine(Claim c) { return net.indcomplex.mining.OreWork.mineSite(c) != null; }

    private static boolean onClaim(Place q, Order o) {
        for (Claim c : q.claims) if (o.on(c)) return true;
        return false;
    }

    private static void buildings(ServerPlayer p, Place q, ConstructData cd) {
        record B(String label, boolean done, long price) {}
        List<B> found = new ArrayList<>();
        Set<Integer> sites = new java.util.HashSet<>();
        for (ConstructData.Site c : cd.sites.values()) {
            Catalogue.Piece piece = c.wall || !q.in(c.cx, c.cz) ? null : Catalogue.piece(c.what);
            if (piece != null && sites.add(c.id)) found.add(new B(piece.label(), c.done, c.paid));
        }
        for (Order o : CampusData.get(p.server).orders.values()) {
            if (!o.open() || !onClaim(q, o)) continue;
            for (Slot s : o.slots) {
                Catalogue.Piece piece = !s.kind.equals("building") || s.state == Slot.State.DONE || s.state == Slot.State.SKIPPED
                        || s.siteId > 0 && sites.contains(s.siteId) ? null : Catalogue.piece(s.piece);
                if (piece != null) found.add(new B(piece.label(), false, s.price));
            }
        }
        found.sort(java.util.Comparator.comparing((B b) -> !b.done()).thenComparingLong(b -> -b.price()));
        for (B b : found) q.buildings.add(b.label() + (b.done() ? "" : UNBUILT));
        if (!found.isEmpty()) q.label = found.get(0).label();
    }

    private static Map<UUID, List<Hosting.Site>> centres;
    private static Object centresIn;
    private static int centresTick;

    static Map<UUID, List<Hosting.Site>> centres(ServerPlayer p) {
        int tick = p.server.getTickCount();
        if (centres == null || centresIn != p.server || tick - centresTick >= 100 || tick < centresTick) {
            centres = Hosting.sites(p.server); centresIn = p.server; centresTick = tick;
        }
        return centres;
    }

    static void forget() { centres = null; }

    static UUID hostKey(String account) {
        String biz = Crew.bizId(account);
        return biz.isEmpty() ? Crew.person(account) : UUID.nameUUIDFromBytes(("indc-company:" + biz).getBytes(StandardCharsets.UTF_8));
    }

    public static Place find(ServerPlayer p, String key) {
        List<Place> all = list(p);
        for (Place q : all) if (q.key.equals(key)) return q;
        for (Place q : all) for (Claim c : q.claims) if (key.equals("c:" + c.kind.name() + ":" + c.id)) return q;
        return null;
    }

    // ------------------------------------------------------------------ rows of one place
    /** 040 parity2: generators that can feed others stand here. */
    private static boolean station(ServerPlayer p, Place q) {
        if (q.claim == null || !net.indcomplex.power.PowerBiz.on()) return false;
        var d = net.indcomplex.power.PowerBiz.get(p.server);
        return d.any() && q.claims.stream().anyMatch(c -> !d.on(c).isEmpty());
    }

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
        // 040 parity2: rows of a whole account that have only this kind of place to be shown on
        if (k.startsWith("staff:")) return r.provider().equals("data") && q.kind.equals("Data center") || r.provider().equals("power") && station(p, q);
        if (r.provider().equals("shipyard") && q.kind.equals("Dock") && k.matches("(won|offer|bid|navy)\\d+|navyoffer.*|navydebt")) return true;
        if (r.provider().equals("data") && q.kind.equals("Data center") && r.key().indexOf("dc") != 0) return true;   // hosting deals
        if (r.provider().equals("sites") && q.claim != null) {
            int colon = k.indexOf(':');
            String id = colon < 0 ? "" : k.substring(colon + 1);
            for (EstateData.Site s : EstateData.get(p.server).sites.values()) {
                if (q.claims.stream().noneMatch(c -> c.kind == Claim.Kind.DEED && s.claims.contains(c.id))) continue;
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
            if (o.open() && onClaim(q, o)) return o;
        return null;
    }

    private static boolean lineMatchesPlant(Place q, InstallData.Line l, ConstructData cd, CampusData campus) {
        if (q.plant == null) return true;
        String label = "", pieceId = "";
        if (l.site > 0) {
            ConstructData.Site c = cd.sites.get(l.site);
            if (c != null) {
                pieceId = c.what;
                Catalogue.Piece pc = Catalogue.piece(c.what);
                if (pc != null) label = pc.label();
            }
        } else {
            Order o = campus.orders.get(l.order);
            if (o != null && l.slot >= 0 && l.slot < o.slots.size()) {
                pieceId = o.slots.get(l.slot).piece;
                Catalogue.Piece pc = Catalogue.piece(pieceId);
                if (pc != null) label = pc.label();
            }
        }
        var tp = Floor.plantOfBuilding(label);
        if (tp == null) tp = Floor.plantOfBuilding(pieceId);
        return tp == null || tp == q.plant;
    }

    static List<InstallData.Line> waiting(ServerPlayer p, Place q) {
        List<InstallData.Line> out = new ArrayList<>();
        if (q.claim == null) return out;
        ConstructData cd = ConstructData.get(p.server.overworld());
        CampusData campus = CampusData.get(p.server);
        for (InstallData.Line l : InstallData.get(p.server).lines.values()) {
            ConstructData.Site c = l.site > 0 ? cd.sites.get(l.site) : null;
            Order o = c != null ? null : campus.orders.get(l.order);
            if ((c != null ? q.in(c.cx, c.cz) : o != null && o.open() && onClaim(q, o)) && lineMatchesPlant(q, l, cd, campus)) out.add(l);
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
        if (q.kind.equals("Data center")) for (Row r : lineRows(p, q.account, Line.Page.STAFF, cache))
            if (r.provider().equals("data") && !r.alert().isEmpty()) return new MyState.Light(MyState.RED, "Needs attention: " + r.alert());
        for (Row r : lineRows(p, q.account, Line.Page.NEEDS, cache))
            if (r.provider().equals("power") && !r.alert().isEmpty() && q.claims.stream().anyMatch(c -> net.indcomplex.power.TownPower.key(c).equals(r.key())))
                return new MyState.Light(MyState.RED, "Needs attention: " + r.alert());
        RefinerySite oil = q.plot.isEmpty() || !Lanes.on("oil") ? null : OilSites.get(p.server).sites.get(q.plot);
        if (oil == null && q.shop == null) {   // 040 parity: a factory with its own crew says what is in the way, like the refinery
            PlantDesk.Status st = PlantDesk.status(p, q);
            if (st != null) return new MyState.Light(st.light(), st.text());
        }
        if (oil != null) {
            var st = net.indcomplex.oil.site.OilStatus.of(p.server, oil);
            return new MyState.Light(st.state() == net.indcomplex.oil.site.OilStatus.GOOD ? MyState.GREEN : MyState.AMBER, st.text());
        }
        Row gap = gap(p, q, cache);   // 040 parity
        if (gap != null && gap.going()) return new MyState.Light(MyState.GREEN, gap.title());   // 040 parity2
        if (gap != null) return new MyState.Light(MyState.AMBER, gap.title());
        for (InstallData.Line w : waiting(p, q)) if (!w.why.isEmpty()) return new MyState.Light(MyState.AMBER, "A machine is waiting: " + w.why);
        if (l.light() != MyState.GREY) return l;
        Order o = building(p, q);
        if (o != null) return new MyState.Light(MyState.GREEN, "Building work in progress (order " + o.id + ")");
        return jobs.isEmpty() && staff.isEmpty() ? new MyState.Light(MyState.GREY, "Nothing needs you") : l;
    }

    /** -1 = nothing keeps a record of what this place earns. */
    static long today(ServerPlayer p, Place q) {
        PlaceBook b = PlaceBook.get(p.server);
        long day = Bank.day(p.server), sum = 0;
        if (q.shop != null) return b.today("shop:" + q.shop.pos, day);
        long desk = PlantDesk.today(p.server, q);   // 040 parity
        if (station(p, q)) {   // 040 parity2
            long power = 0;
            for (Claim c : q.claims) power += b.today("power:" + net.indcomplex.power.TownPower.key(c), day);
            if (power > 0 || q.kind.equals("Power station")) desk = Math.max(0, desk) + power;
        }
        boolean isDc = q.kind.equals("Data center");
        int dcCount = isDc ? Math.max(1, centres(p).getOrDefault(hostKey(q.account), List.of()).size()) : 0;
        if (!isDc && (q.tokens.isEmpty() || !(q.kind.equals("Refinery") || q.kind.equals("Mine") || q.kind.equals("Dock")))) return desk;
        sum = Math.max(0, desk) + (isDc ? b.today("data:" + q.account, day) / dcCount : 0);
        for (String t : q.tokens) sum += b.today("oil:" + t, day) + b.today("mine:" + t, day) + b.today("dock:" + t, day);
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
            c.putString("account", q.account);
            c.putString("buildings", String.join(", ", q.buildings));
            c.putString("name", q.name);
            c.putString("kind", q.label.isEmpty() ? q.kind : q.label);
            c.putBoolean("auto", q.auto);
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

    static String ownerName(ServerPlayer p, String account) {
        if (account.startsWith("b:")) {
            BizData.Biz b = BizData.get(p.server).biz.get(account.substring(2));
            return b == null ? "Personal" : b.name;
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

    static Action showMe(ServerPlayer p, Place q) {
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
                String about = (q.buildings.isEmpty() ? (q.label.isEmpty() ? q.kind : q.label) + " - " : "Buildings: " + String.join(", ", q.buildings) + ". ") + ownerName(p, q.account)
                        + (q.x == 0 && q.z == 0 ? "" : " - at " + q.x + ", " + q.z);
                if (q.auto && !q.label.isEmpty() && p.getUUID().equals(q.claim.owner) && q.claim.kind == Claim.Kind.LOT)
                    about += ". To name it yourself: Property app > Set sign";
                long t = today(p, q);
                here.add(row("about", q.name, about + (t >= 0 ? ". Earned today: " + Money.fmt(t) : ""), "",
                        q.x == 0 && q.z == 0 ? new Action[0] : new Action[]{showMe(p, q)}));
                here.add(Assign.belongs(p, q));
                Row step = next(p, q);
                here.add(0, status(p, q, cache, step));   // 040 parity: what is in the way comes first
                if (step != null && here.get(0) != step) here.add(step);
                here.addAll(Floor.overview(p, q));
                Order o = building(p, q);
                if (o != null) here.add(row("order", "Building order " + o.id, "The builders are on it.", "",
                        act("client:sites", "Open Sites", false, new CompoundTag())));
                if (q.shop == null && q.claim != null && net.indcomplex.ship.heli.Heli.on()) {
                    CompoundTag at = new CompoundTag();
                    at.putInt("x", q.claim.center(64).getX()); at.putInt("z", q.claim.center(64).getZ());
                    here.add(row("heli", "Helipad and flights", "Build a helipad here, call your helicopter or charter a flight.", "", act("client:heli", "Open", false, at)));
                }
                if (net.indcomplex.minemgmt.MineMgmt.on()) for (String pad : q.tokens) if (OreData.get(p.server).plots.containsKey(pad))
                    here.add(row("minepage" + pad, "Mine page", "Crew, supplies, and the ore: keep, sell, deliver or mill it.", "", act("client:mine", "Open mine page", false, tag("pad", pad))));
                for (Claim c : q.claims) if (c.kind == Claim.Kind.DEED && c.isMember(p.getUUID()) && net.indcomplex.estate.Estate.on()) {
                    CompoundTag a = new CompoundTag();
                    a.putInt("claim", c.id);
                    here.add(row("plot", "Plot and shared storage", "The plot's buildings, sorters and shared storage.", "", act("client:site", "Open", false, a)));
                    break;
                }
                here.addAll(ownRows(p, q, Line.Page.JOBS, cache));
                if (q.shop != null) for (int i = 0; i < q.shop.sales.size(); i++) here.add(row("sale" + i, q.shop.sales.get(i), "", ""));
                out.put(q.shop != null ? "Sales" : "Orders and work", here);
                launch(p, q, Line.Page.JOBS, "Launch jobs", cache, out);
            }
            case "NEEDS" -> {
                if (q.shop != null) {
                    int i = 0;
                    for (String s : q.shop.stock) {
                        boolean none = s.startsWith("0x ");
                        here.add(row("stock" + i++, s, "", none ? "Sold out: put more on the counter." : ""));
                    }
                    if (here.isEmpty()) here.add(row("stock", "Nothing on the counter", "Use the counter to list goods.", ""));
                } else {
                    boolean seen = PlantDesk.stock(p, q, out);   // 040 parity: chests and crates, from any distance
                    PlaceStock.add(p, q, out, seen);
                    here.addAll(ownRows(p, q, Line.Page.NEEDS, cache));
                    if (out.isEmpty() && here.isEmpty()) here.add(row("nostock", "Nothing is stored at this facility", "Ore, fuel, ship parts and Loading Bay goods show here. Buy a mine under Services, or put a Loading Bay on your land.", ""));
                }
                if (!here.isEmpty()) out.put("Stock and needs", here);
                launch(p, q, Line.Page.NEEDS, "Launch parts needed", cache, out);
            }
            case "STAFF" -> {
                out.putAll(Crew.as(p, Payer.of(p, q.account), () -> Floor.sections(p, q)));
                if (!PlantDesk.on()) {
                    List<Row> make = Floor.orders(p, q);
                    if (!make.isEmpty()) out.put("What the crew makes", make);
                }
                here.addAll(ownRows(p, q, Line.Page.STAFF, cache));
                out.put("Staff here", here);
                operators(p, q, out);
                launch(p, q, Line.Page.STAFF, "Launch crew", cache, out);
                if (whole) {
                    List<Row> all = new ArrayList<>();
                    boolean launch = out.keySet().stream().anyMatch(k -> k.startsWith("Launch crew"));
                    for (Row r : lineRows(p, q.account, Line.Page.STAFF, cache)) if (!PLACED.contains(r.provider()) && !(launch && r.provider().equals("space"))) all.add(r);
                    out.put("Managers, wages and Automatic (" + ownerName(p, q.account) + ", works at all its facilities)", all);
                }
            }
            case "MONEY" -> {
                long t = today(p, q);
                if (q.shop != null) here.add(row("take", "Earned today " + Money.fmt(Math.max(0, t)), "All time " + Money.fmt(q.shop.total), ""));
                else if (t >= 0) here.add(row("take", "Earned today " + Money.fmt(t), "Sales from this facility since the game day began.", ""));
                else here.add(row("take", "Earnings are counted per account", "No separate record for this facility: they show under " + ownerName(p, q.account) + ".", ""));
                PlantDesk.money(p, q, here);   // 040 parity
                if (q.kind.equals("Data center")) here.add(row("hosting", "Hosting earned today " + Money.fmt(PlaceBook.get(p.server).today("data:" + q.account, Bank.day(p.server))),
                        "All data centers of " + ownerName(p, q.account) + " together, paid out by itself.", ""));
                here.addAll(ownRows(p, q, Line.Page.MONEY, cache));
                out.put("This facility", here);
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
                if (here.isEmpty()) here.add(row("none", "No machine is on its way", "Buy them on the Machines tab.", ""));
                out.put("Machines on the way", here);
                if (whole) {
                    List<Row> all = new ArrayList<>();
                    for (Row r : lineRows(p, q.account, Line.Page.JOBS, cache))
                        if (r.provider().equals("cargo") || r.provider().equals("haul")) all.add(r);
                    out.put("Trucks, ships and drivers of " + ownerName(p, q.account), all);
                }
            }
            case "MACHINES" -> machines(p, q, out);
            case "MAKE" -> PlantDesk.rows(p, q, out);   // 040 parity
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
            String key = page.getString("key"), payer = Payer.name(p.server, payerFor(p, q, target(p, q, key)));
            List<Row> rows = new ArrayList<>();
            if (!page.getString("power").isEmpty()) rows.add(row(key + "power", "Power", page.getString("power"), ""));
            for (Tag t : page.getList("packs", Tag.TAG_COMPOUND)) {
                CompoundTag k = (CompoundTag) t;
                int fit = k.getInt("n"), left = k.getInt("left");
                if (fit == 0 && left == 0) continue;
                String rest = left == 0 ? "" : " " + left + (left == 1 ? " more has" : " more have") + " no free spot: not counted, not charged.";   // 040 leadfix
                if (fit == 0) { rows.add(row(key + "pack" + k.getString("set"), k.getString("label") + ": no free spot for the rest", rest.trim(), "")); continue; }
                long total = k.getLong("list") + k.getLong("fee");
                CompoundTag a = tag("target", key);
                a.putString("set", k.getString("set"));
                a.putLong("shown", total);
                rows.add(row(key + "pack" + k.getString("set"), "All of it: " + k.getString("label") + ", " + fit + (fit == 1 ? " machine fits" : " machines fit") + " here",
                        Money.fmt(k.getLong("list")) + " plus " + Money.fmt(k.getLong("fee")) + " fitting = " + Money.fmt(total) + " installed. Paid from " + payer + "." + rest, "",
                        act("pack", "Buy all for " + Money.fmt(total) + " - " + payer, true, a)));
            }
            Map<String, List<CompoundTag>> byName = new LinkedHashMap<>();
            for (Tag t : page.getList("spots", Tag.TAG_COMPOUND)) byName.computeIfAbsent(((CompoundTag) t).getString("name"), n -> new ArrayList<>()).add((CompoundTag) t);
            byName.forEach((name, spots) -> {
                List<CompoundTag> free = spots.stream().filter(s -> s.getString("state").equals("empty")).toList();
                long filled = spots.stream().filter(s -> s.getString("state").equals("filled")).count();
                long coming = spots.stream().filter(s -> s.getString("state").equals("ordered")).count();
                String have = filled + " in place" + (coming > 0 ? ", " + coming + " on the way" : "");
                if (free.isEmpty()) {   // 040 leadfix: finished, or no room: two different things
                    String in = spots.stream().filter(s -> s.getString("state").equals("blocked")).map(s -> s.getString("why")).findFirst().orElse("");
                    boolean room = spots.stream().allMatch(s -> s.getString("state").equals("filled") || s.getString("state").equals("ordered"));
                    rows.add(row(key + name, name + (room ? coming > 0 ? ": bought" : ": complete" : ": no free spot"), have + (room ? "" : !in.isEmpty() ? ". " + in : ". This building has no more room for it."), ""));
                    return;
                }
                CompoundTag s = free.get(0);
                long total = s.getLong("price") + s.getLong("fee");
                CompoundTag a = tag("target", key);
                a.putString("spot", s.getString("id"));
                a.putLong("shown", total);
                rows.add(row(key + name, name + ": " + free.size() + (free.size() == 1 ? " free spot" : " free spots"),
                        Money.fmt(total) + " installed each. " + have + ". Paid from " + payer + ".", "",
                        act("one", "Buy one for " + Money.fmt(total) + " - " + payer, true, a)));
            });
            rows.add(row(key + "full", "Full equipment screen", "Every spot on its own, and power. That screen pays with your Pay with setting, now " + Business.payerName(p) + ".", "",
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

    private static Row next(ServerPlayer p, Place q) {
        if (q.claim == null || q.shop != null || !MyState.mine(p, q.account)) return null;
        boolean factory = Floor.on() && !Floor.sections(p, q).isEmpty();
        if (factory) {
            if (PlantDesk.on()) {
                List<net.indcomplex.chips.FabRole.Plant> pls = PlantDesk.plants(p, q);
                boolean hasCrew = pls.stream().anyMatch(x -> !Floor.team(p, q, x).isEmpty());
                if (hasCrew) {
                    DeskData.Desk d = PlantDesk.peek(p.server, q);
                    boolean keepOn = d != null && !d.keep.isEmpty();
                    boolean hasOpen = net.indcomplex.orders.OrderManager.get(p.server).openOrders().stream()
                            .anyMatch(o -> !o.state.over() && o.owner != null
                                    && (o.owner.equals(p.getUUID()) || (q.account.startsWith("b:") && Crew.role(p.server, q.account, o.owner) >= BizData.EMPLOYEE))
                                    && pls.stream().anyMatch(x -> Floor.plantOrder(o, x)));
                    if (hasOpen || keepOn) return null;
                    return row("paid", "Making and getting paid", "Production tab: choose what the crew makes, or set Keep making. Keep a Shipping Crate within 32 blocks of the machines: "
                            + "finished goods go into it, won contracts ship from there, and you or your clerk can sell the rest.", "",
                            act("client:page", "Open Production", false, tag("page", "MAKE")));
                }
                return row("paid", "Making and getting paid", "Staff tab: hire the crew, then open Production to choose what they make. Keep a Shipping Crate within 32 blocks of the machines: "
                        + "finished goods go into it, won contracts ship from there, and you or your clerk can sell the rest.", "",
                        act("client:page", "Open Staff", false, tag("page", "STAFF")));
            }
            return row("paid", "Making and getting paid", "Staff tab: hire the crew, then choose what they make. Keep a Shipping Crate within 32 blocks of the machines: "
                    + "finished goods go into it, a won contract's pickup takes them from there, and Market sells the rest.", "", act("client:page", "Open Staff", false, tag("page", "STAFF")));
        }
        if (q.buildings.isEmpty()) {
            // 040 parity: a refinery, mine, dock, data center or a place with machines is not empty ground
            if (!(q.kind.equals("Land") || q.kind.equals("Business lot")) || !q.plot.isEmpty() || PlantDesk.peek(p.server, q) != null || building(p, q) != null || machinesHere(p, q)) return null;
            for (Claim c : q.claims) if (c.kind == Claim.Kind.DEED && c.isMember(p.getUUID()) && net.indcomplex.estate.Estate.on()) {
                CompoundTag a = new CompoundTag();
                a.putInt("claim", c.id);
                return row("next", "Next step: put up a building", "Nothing is built here yet.", "", act("client:build", "Choose a building", false, a));
            }
            if (Lanes.on("parity2")) return row("next", "Nothing earns money here yet", "Buy machines, a generator, server racks or furnaces and set them up here, or buy a mine, dock or refinery under Services.", "",
                    act("client:app", "Machines", false, tag("app", "machines")), act("client:app", "Services", false, tag("app", "services")));   // 040 parity2
            return null;
        }
        if (Turnkey.on()) for (CompoundTag page : targets(p, q))
            for (Tag t : page.getList("spots", Tag.TAG_COMPOUND)) if (((CompoundTag) t).getString("state").equals("empty"))
                return row("next", "Next step: buy its machines", "The building is up. Its crew can be hired once the machines are in.", "",
                        act("client:page", "Buy machines", false, tag("page", "MACHINES")));
        return null;
    }

    private static boolean machinesOnly(ServerPlayer p, Place q) {
        for (ShopRegistry.Rec r : ShopRegistry.get(p.server).recs.values())
            if ("minecraft:overworld".equals(r.dim) && q.in(r.pos.getX(), r.pos.getZ())) return true;
        return false;
    }

    private static boolean machinesHere(ServerPlayer p, Place q) {
        if (machinesOnly(p, q)) return true;
        return net.indcomplex.space.SpaceData.get(p.server).pieces().stream().anyMatch(r -> r.owner().equals(q.account) && q.in(r.pos().getX(), r.pos().getZ()));
    }

    /** 040 parity: a mine or dock that stands still because nobody was hired or nothing was started. */
    private static Row gap(ServerPlayer p, Place q, Map<String, List<Row>> cache) {
        List<Row> power = ownRows(p, q, Line.Page.JOBS, cache).stream().filter(r -> r.provider().equals("power")).toList();
        if (power.stream().noneMatch(r -> r.detail().startsWith("Town power on")))
            for (Row r : power) if (r.detail().startsWith("Stopped")) return new Row("power", "status", "A generator stands still", r.title() + ". " + r.detail(), "", r.actions());
        if (q.kind.equals("Power station")) {   // 040 parity2
            var now = net.indcomplex.manage.line.PowerLine.now(p, q.account, q.claims);
            if (now != null) return now.row().asGoing(now.green());
        }
        if (q.kind.equals("Data center")) for (Row r : ownRows(p, q, Line.Page.JOBS, cache))
            if (r.provider().equals("data") && r.title().startsWith("Paused")) return new Row("data", "status", r.title(), r.detail(), "", r.actions());
        if (q.tokens.isEmpty()) return Lanes.on("parity2") && q.claim != null && q.plot.isEmpty() && machinesOnly(p, q) ? workshop(p, q) : null;
        for (Row r : ownRows(p, q, Line.Page.STAFF, cache)) for (String t : q.tokens) {
            if (!r.key().equals("crew" + t)) continue;
            if (r.provider().equals("mines")) {
                OreData.Plot m = OreData.get(p.server).plots.values().stream().filter(x -> x.pad.equals(t)).findFirst().orElse(null);
                if (m != null && m.still()) return new Row("mines", "status", "The mine is paused", "Nobody digs and nobody is paid.", "",
                        ownRows(p, q, Line.Page.JOBS, cache).stream().filter(x -> x.key().equals(t + ":pause")).flatMap(x -> x.actions().stream()).toList());   // 040 parity2
                if (m != null && m.miners.isEmpty() && m.robots == 0) return new Row("mines", "status", "Nobody digs here", "Hire miners, or bring mining robots. " + r.detail(), "",
                        r.actions().stream().filter(a -> a.id().equals("miner") || a.id().equals("client:mine")).toList());
            }
            if (r.provider().equals("shipyard")) {
                var st = net.indcomplex.shipyard.DockData.get(p.server.overworld()).docks.get(t);
                if (st != null && st.still()) return new Row("shipyard", "status", "The dock is paused", "Nothing is built here.", "",
                        ownRows(p, q, Line.Page.JOBS, cache).stream().filter(x -> x.key().equals(t + ":pause")).flatMap(x -> x.actions().stream()).toList());   // 040 parity2
                List<Action> hire = r.actions().stream().filter(a -> a.id().equals("welder")).toList();
                if (st == null || st.ship.isEmpty()) for (Row w : ownRows(p, q, Line.Page.JOBS, cache))   // 040 parity2: an order that is won comes first
                    if ((w.key().startsWith("won") || w.key().matches("navy\\d+") && w.actions().stream().anyMatch(a -> a.id().equals("build"))) && !w.actions().isEmpty()) return new Row("shipyard", "status", "You won a ship order: start building", w.title() + ". " + w.detail(), "", w.actions());
                if (st == null || st.ship.isEmpty()) return new Row("shipyard", "status", "No ship is being built", "Take a ship order below, or start a ship at the project board of the dock.", "", List.of(showMe(p, q)));
                if (net.indcomplex.shipyard.Warships.is(st.ship)) {
                    for (Row w : ownRows(p, q, Line.Page.JOBS, cache)) if (w.key().equals(t))
                        return new Row("shipyard", "status", st.stage >= net.indcomplex.shipyard.ShipTypes.STAGES ? "The ship is finished" : w.alert().isEmpty() ? "The ship is being built" : w.alert(), w.detail(), "",
                                w.actions().stream().filter(a -> a.id().equals("chain") || a.id().equals("launch") || a.id().equals("welder") || a.id().equals("tradehire")).toList()).asGoing(w.alert().isEmpty());
                    return null;
                }
                if (st.stage >= net.indcomplex.shipyard.ShipTypes.STAGES) return new Row("shipyard", "status", "The ship is finished", "Launch her here and she is sold, or go to the dock to keep her or load her.", "",
                        Lanes.on("parity2") ? List.of(new Action("launch", "Launch and sell", dockTag(t), true), showMe(p, q)) : List.of(showMe(p, q)));
                if (st.welders == 0) return new Row("shipyard", "status", "No welders work on the ship", r.detail(), "", hire);
            }
        }
        return null;
    }

    /** 040 parity2: machines without a factory crew: somebody must run them, and they work by orders. */
    private static Row workshop(ServerPlayer p, Place q) {
        net.indcomplex.orders.OrderManager om = net.indcomplex.orders.OrderManager.get(p.server);
        Set<UUID> team = new LinkedHashSet<>();
        team.add(p.getUUID());
        if (q.account.startsWith("b:")) {
            BizData.Biz b = BizData.get(p.server).biz.get(q.account.substring(2));
            if (b != null) team.addAll(b.members.keySet());
        }
        boolean hasHands = team.stream().anyMatch(om::hasHands);
        if (!hasHands) return row("status", "Nobody runs the machines", "Hire a machinist for a machine, or use the machines yourself. Robots work too.", "",
                act("client:page", "Hire a machinist", false, tag("page", "STAFF")));
        long open = om.openOrders().stream().filter(o -> !o.state.over() && o.owner != null && team.contains(o.owner)).count();
        CompoundTag to = tag("key", "");
        to.putString("account", q.account);
        Action see = act("client:place", "See orders", false, to);
        return open > 0 ? row("status", open == 1 ? "1 order is open" : open + " orders are open", "Your machinists and robots work on them.", "", see).asGoing(true)
                : row("status", "The machines have no order", "Take one: the machinists and robots make it and it is paid when it is delivered.", "", see);
    }

    private static CompoundTag dockTag(String dock) {
        CompoundTag a = tag("dock", dock);
        a.putString("ask", "Launch the ship and sell her? A won ship order is delivered with it.");
        return a;
    }

    /** 040 parity: the first line of every facility: what runs, or the first thing in the way with the button that fixes it. */
    private static Row status(ServerPlayer p, Place q, Map<String, List<Row>> cache, Row next) {
        MyState.Light l = light(p, q, cache);
        if (l.light() == MyState.RED) {
            List<Row> all = new ArrayList<>();
            for (Line.Page g : List.of(Line.Page.JOBS, Line.Page.NEEDS, Line.Page.STAFF)) {
                for (Row r : ownRows(p, q, g, cache)) if (!r.alert().isEmpty()) all.add(r);
                for (Row r : lineRows(p, q.account, g, cache)) if (!r.alert().isEmpty() && (q.kind.equals("Data center") && r.provider().equals("data")
                        || r.provider().equals("power") && q.claims.stream().anyMatch(c -> net.indcomplex.power.TownPower.key(c).equals(r.key())))) all.add(r);
            }
            for (Row r : all) if (l.text().endsWith(r.alert())) {
                List<Action> fix = new ArrayList<>(r.actions().subList(0, Math.min(2, r.actions().size())));
                if (fix.isEmpty()) fix.add(PlantDesk.page("STAFF", "Open Staff"));
                String more = r.title() + (r.detail().isEmpty() || r.detail().equals(r.alert()) ? "" : ". " + r.detail());
                return new Row(r.provider(), "status", r.alert(), more, r.alert(), fix);
            }
        }
        PlantDesk.Status st = q.plot.isEmpty() && q.shop == null ? PlantDesk.status(p, q) : null;
        if (st != null && st.text().equals(l.text())) return new Row(BUY, "status", st.text(), st.detail(), st.light() == MyState.RED ? st.detail() : "", st.fix());
        if (!q.plot.isEmpty()) return new Row("oil", "status", l.text(), "", "", List.of(new Action("desk", "Refinery screen", tag("plot", q.plot), false)));
        Row gap = q.shop == null ? gap(p, q, cache) : null;
        if (gap != null && gap.title().equals(l.text())) return gap;
        if (l.text().startsWith("A machine is waiting")) return row("status", l.text(), "", "", PlantDesk.page("DELIVER", "See deliveries"));
        if (q.shop != null) return row("status", l.text(), l.light() == MyState.GREEN ? "" : "Stock and open it at the counter.", l.light() == MyState.RED ? l.text() : "", showMe(p, q));
        if (next != null) return next;
        return row("status", l.text(), "", l.light() == MyState.RED ? l.text() : "");
    }

    /** The equipment pages of the buildings on this place, the same ones the equipment screen shows. */
    private static List<CompoundTag> targets(ServerPlayer p, Place q) {
        List<Install.Target> matched = new ArrayList<>(), other = new ArrayList<>();
        for (Install.Target t : Install.targets(p)) {
            if (!q.in(t.x(), t.z())) continue;
            if (q.plant == null) {
                matched.add(t);
            } else {
                var tp = Floor.plantOfBuilding(t.label());
                if (tp == null) tp = Floor.plantOfBuilding(t.piece());
                if (tp == q.plant) matched.add(t);
                else if (tp == null) other.add(t);
            }
        }
        List<Install.Target> pick = matched.isEmpty() ? other : matched;
        List<CompoundTag> out = new ArrayList<>();
        for (Install.Target t : pick) {
            if (out.size() >= 8) break;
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
                    boss ? new Action[]{act("oil", "Buy one for " + Money.fmt(each) + " - " + refineryPayer(p, s), true, a)} : new Action[0]));
        }
        out.put("Refinery equipment (paid by the refinery's account)", rows);
    }

    /** A press on a buying row. Every call used here checks rights and money itself. */
    static net.indcomplex.hq.Outcome press(ServerPlayer p, Place q, String action, CompoundTag a) {
        Install.Target t = action.equals("one") || action.equals("pack") ? target(p, q, a.getString("target")) : null;
        return Payer.on(p, q, payerFor(p, q, t), () -> run(p, q, action, a));
    }

    private static net.indcomplex.hq.Outcome run(ServerPlayer p, Place q, String action, CompoundTag a) {
        if (action.startsWith("floor:")) return Floor.press(p, q, action, a);
        if (action.startsWith("desk:")) return PlantDesk.press(p, q, action, a);   // 040 parity
        if (action.equals("sup_ok")) {
            if (Crew.role(p.server, q.account, p.getUUID()) < BizData.PARTNER) return net.indcomplex.hq.Outcome.no("Only an owner or partner can approve that.");
            CompoundTag sa = a.copy();
            if (!sa.contains("order") && sa.contains("id")) sa.putInt("order", sa.getInt("id"));
            return net.indcomplex.managerbuy.Supplies.press(p, q.account, "sup_ok", sa);
        }
        if (action.equals("chain")) return net.indcomplex.chain.ChainNet.open(p, a.getInt("cid"));
        if (action.equals("operator")) return operator(p, q, a);
        if (action.equals("operator_all")) return operatorAll(p, q, a);
        if (action.equals("operator_fire")) return operatorFire(p, q, a);
        if (action.equals("site_hire")) return siteHire(p, q, a);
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
        Install.Target t = target(p, q, a.getString("target"));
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

    private static Install.Target target(ServerPlayer p, Place q, String key) {
        for (Install.Target x : Install.targets(p)) if (x.key().equals(key) && q.in(x.x(), x.z())) return x;
        return null;
    }

    /** The facility's company; equipment for a building already paid for is paid by whoever paid the building. */
    private static String payerFor(ServerPlayer p, Place q, Install.Target t) {
        if (t != null && t.order() > 0) {
            Order o = CampusData.get(p.server).orders.get(t.order());
            if (o != null && o.state != Order.State.SURVEY && o.state != Order.State.REVIEW)
                return o.account.bizId().isEmpty() ? "p:" + p.getUUID() : "b:" + o.account.bizId();
        }
        return Payer.of(p, q.account);
    }

    /** Refinery things are paid by the refinery's own account (Facility.charge). */
    private static String refineryPayer(ServerPlayer p, RefinerySite s) {
        if (!s.biz.isEmpty()) return Payer.name(p.server, "b:" + s.biz);
        return p.getUUID().equals(s.owner) ? "your own money" : "the owner";
    }

    /** Buy and hire buttons of the lines say who pays, unless they already do. */
    private static Row named(ServerPlayer p, Place q, Row r) {
        if (r.provider().equals(BUY)) return r;
        RefinerySite s = r.provider().equals("oil") ? OilSites.get(p.server).sites.get(q.plot) : null;
        String who = s != null ? refineryPayer(p, s) : Payer.name(p.server, Payer.of(p, q.account));
        return r.withActions(r.actions().stream().map(a -> (a.label().startsWith("Buy") || a.label().startsWith("Hire")) && !a.label().contains("paid by")
                && !a.id().startsWith("client:") ? new Action(a.id(), a.label() + " - " + who, a.args(), a.confirm()) : a).toList());
    }

    private static final int OPERATORS = 10;

    /** A hired machinist for each machine here that no factory crew runs, plus remote site staff (guards, haulers, loaders). */
    private static void operators(ServerPlayer p, Place q, Map<String, List<Row>> out) {
        if (q.claim == null) return;
        ShopRegistry reg = ShopRegistry.get(p.server);
        ServerLevel ow = p.server.overworld();
        Set<BlockPos> crewed = new java.util.HashSet<>(), taken = new java.util.HashSet<>();
        for (Claim c : q.claims) for (var plant : net.indcomplex.chips.FabRole.Plant.values())
            if (Floor.on()) net.indcomplex.chips.FabCrew.machines(p.server, plant, c.x0, c.z0, c.x1, c.z1).forEach(r -> crewed.add(r.pos));
        List<net.indcomplex.world.IndustrialNpc> working = new ArrayList<>();
        for (var n : net.indcomplex.orders.Triggers.hired(p.server)) {
            if (n.machinePos() != null) {
                taken.add(n.machinePos());
                if (q.in(n.machinePos().getX(), n.machinePos().getZ())) working.add(n);
            }
        }
        String account = Payer.of(p, q.account), who = Payer.name(p.server, account);
        long wage = net.indcomplex.shop.ShopServer.wage("machinist");
        List<ShopRegistry.Rec> unmanned = new ArrayList<>();
        String here = ow.dimension().location() + "|";
        for (var e : reg.recs.entrySet()) {
            ShopRegistry.Rec r = e.getValue();
            if (!e.getKey().startsWith(here) || !q.in(r.pos.getX(), r.pos.getZ()) || crewed.contains(r.pos) || taken.contains(r.pos) || !ShopRegistry.mayUse(p.server, p, r)) continue;
            unmanned.add(r);
        }
        List<Row> rows = new ArrayList<>();
        if (unmanned.size() > 1) {
            long total = wage * unmanned.size();
            CompoundTag all = new CompoundTag();
            all.putLong("shown", total);
            all.putString("ask", "Hire " + unmanned.size() + " machinists for all unmanned machines here? " + Money.fmt(total) + " now, then " + Money.fmt(total) + " a game day. Paid from " + who + ".");
            rows.add(row("opall", unmanned.size() + " unmanned machines here", "Hire one machinist for every unmanned machine at this facility (" + Money.fmt(total) + "/day).", "",
                    act("operator_all", "Hire all " + unmanned.size() + " (" + Money.fmt(total) + ") - " + who, true, all)));
        }
        int shown = 0, more = 0;
        for (ShopRegistry.Rec r : unmanned) {
            if (shown >= OPERATORS) { more++; continue; }
            shown++;
            CompoundTag a = new CompoundTag();
            a.putLong("pos", r.pos.asLong());
            a.putLong("shown", wage);
            a.putString("ask", "Hire a machinist for the " + r.snap.getString("type") + "? " + Money.fmt(wage) + " now, then " + Money.fmt(wage) + " a game day. Paid from " + who + ".");
            rows.add(row("op" + r.pos.asLong(), r.snap.getString("type") + " at " + r.pos.getX() + ", " + r.pos.getZ(), "Nobody is hired for it.", "",
                    act("operator", "Hire " + Money.fmt(wage) + " - " + who, true, a)));
        }
        if (more > 0) rows.add(row("opmore", more + " more unmanned machines", "Use Hire all above, or the Shop floor app.", ""));
        for (var n : working) {
            BlockPos mp = n.machinePos();
            ShopRegistry.Rec rec = reg.recs.get(here + mp.asLong());
            String mname = rec != null ? rec.snap.getString("type") : "Machine";
            long nw = net.indcomplex.shop.ShopServer.wage(n.role());
            CompoundTag fa = new CompoundTag();
            fa.putString("id", n.getStringUUID());
            fa.putString("ask", "Let " + n.npcName() + " (" + n.role().replace('_', ' ') + " at " + mname + ") go?");
            boolean canFireOp = p.getUUID().equals(n.owner())
                    || (q.account.startsWith("b:") && Crew.role(p.server, q.account, p.getUUID()) >= BizData.PARTNER
                    && n.owner() != null && Crew.role(p.server, q.account, n.owner()) >= BizData.EMPLOYEE);
            if (canFireOp)
                rows.add(row("opw" + n.getStringUUID(), n.npcName() + " - " + mname, "Working at " + mp.getX() + ", " + mp.getZ() + ". " + Money.fmt(nw) + " a game day.", "",
                        act("operator_fire", "Let go", true, fa)));
            else
                rows.add(row("opw" + n.getStringUUID(), n.npcName() + " - " + mname, "Working at " + mp.getX() + ", " + mp.getZ() + ". Hired by another player.", ""));
        }
        if (!rows.isEmpty()) out.put("Machine operators", rows);

        // Direct remote hiring for general facility staff (guards, haulers, loaders) spawned right at this facility
        List<Row> siteRows = new ArrayList<>();
        for (String[] spec : new String[][]{
                {"guard", "Site Guard", "Patrols and defends this facility."},
                {"hauler", "Site Hauler", "Moves supplies and finished goods between chests and shipping crates here."},
                {"loader", "Site Loader", "Loads machines and clears output into storage here."}}) {
            long sw = net.indcomplex.shop.ShopServer.wage(spec[0]);
            CompoundTag sa = new CompoundTag();
            sa.putString("role", spec[0]);
            sa.putLong("shown", sw);
            sa.putString("ask", "Hire a " + spec[1] + " for " + q.name + "? " + Money.fmt(sw) + " now, then " + Money.fmt(sw) + " a game day. Paid from " + who + ".");
            siteRows.add(row("sh_" + spec[0], spec[1], spec[2] + " " + Money.fmt(sw) + " a game day.", "",
                    act("site_hire", "Hire " + Money.fmt(sw) + " - " + who, true, sa)));
        }
        siteRows.add(row("opshop", "Custom routes and salespeople", "Open the Shop floor app to set custom routes or hire salespeople.", "",
                act("client:app", "Shop floor", false, tag("app", "shop"))));
        out.put("Site staff", siteRows);
    }

    private static net.indcomplex.hq.Outcome operator(ServerPlayer p, Place q, CompoundTag a) {
        ShopRegistry.Rec rec = ShopRegistry.get(p.server).recs.get(p.server.overworld().dimension().location() + "|" + a.getLong("pos"));
        if (rec == null || !q.in(rec.pos.getX(), rec.pos.getZ()) || !ShopRegistry.mayUse(p.server, p, rec)) return net.indcomplex.hq.Outcome.no("That machine is not here any more.");
        if (net.indcomplex.shop.ShopServer.wage("machinist") > a.getLong("shown")) return net.indcomplex.hq.Outcome.no("The wage changed. Look at the list again.");
        String say = net.indcomplex.shop.ShopServer.hire(p, "machinist", rec);
        return new net.indcomplex.hq.Outcome(say.toLowerCase(java.util.Locale.ROOT).contains("hired"), say);
    }

    private static net.indcomplex.hq.Outcome operatorAll(ServerPlayer p, Place q, CompoundTag a) {
        ShopRegistry reg = ShopRegistry.get(p.server);
        ServerLevel ow = p.server.overworld();
        Set<BlockPos> crewed = new java.util.HashSet<>(), taken = new java.util.HashSet<>();
        for (Claim c : q.claims) for (var plant : net.indcomplex.chips.FabRole.Plant.values())
            if (Floor.on()) net.indcomplex.chips.FabCrew.machines(p.server, plant, c.x0, c.z0, c.x1, c.z1).forEach(r -> crewed.add(r.pos));
        for (var n : net.indcomplex.orders.Triggers.hired(p.server)) if (n.machinePos() != null) taken.add(n.machinePos());
        String here = ow.dimension().location() + "|";
        List<ShopRegistry.Rec> unmanned = new ArrayList<>();
        for (var e : reg.recs.entrySet()) {
            ShopRegistry.Rec r = e.getValue();
            if (!e.getKey().startsWith(here) || !q.in(r.pos.getX(), r.pos.getZ()) || crewed.contains(r.pos) || taken.contains(r.pos) || !ShopRegistry.mayUse(p.server, p, r)) continue;
            unmanned.add(r);
        }
        if (unmanned.isEmpty()) return net.indcomplex.hq.Outcome.no("All machines here already have operators.");
        long wage = net.indcomplex.shop.ShopServer.wage("machinist");
        long total = wage * unmanned.size();
        if (total > a.getLong("shown")) return net.indcomplex.hq.Outcome.no("The machine list changed. Look at it again.");
        int hired = 0;
        String lastErr = "";
        for (ShopRegistry.Rec r : unmanned) {
            String say = net.indcomplex.shop.ShopServer.hire(p, "machinist", r);
            if (say.toLowerCase(java.util.Locale.ROOT).contains("hired")) hired++;
            else { lastErr = say; break; }
        }
        return hired > 0 ? net.indcomplex.hq.Outcome.yes("Hired " + hired + " machinist" + (hired == 1 ? "" : "s") + "." + (lastErr.isEmpty() ? "" : " " + lastErr))
                : net.indcomplex.hq.Outcome.no(lastErr.isEmpty() ? "Could not hire machinists here." : lastErr);
    }

    private static net.indcomplex.hq.Outcome operatorFire(ServerPlayer p, Place q, CompoundTag a) {
        UUID id;
        try { id = UUID.fromString(a.getString("id")); } catch (IllegalArgumentException x) { return net.indcomplex.hq.Outcome.no("Worker not found."); }
        for (var n : net.indcomplex.orders.Triggers.hired(p.server)) {
            if (!n.getUUID().equals(id)) continue;
            boolean canFireOp = p.getUUID().equals(n.owner())
                    || (q.account.startsWith("b:") && Crew.role(p.server, q.account, p.getUUID()) >= BizData.PARTNER
                    && n.owner() != null && Crew.role(p.server, q.account, n.owner()) >= BizData.EMPLOYEE);
            if (!canFireOp) return net.indcomplex.hq.Outcome.no("Only the player who hired them or a company partner can let them go.");
            String name = n.npcName();
            n.fire(p);
            return net.indcomplex.hq.Outcome.yes(name + " let go.");
        }
        return net.indcomplex.hq.Outcome.no("That worker is not here any more.");
    }

    private static net.indcomplex.hq.Outcome siteHire(ServerPlayer p, Place q, CompoundTag a) {
        String role = a.getString("role");
        if (!java.util.Set.of("guard", "hauler", "loader").contains(role)) return net.indcomplex.hq.Outcome.no("Unknown role.");
        long wage = net.indcomplex.shop.ShopServer.wage(role);
        if (wage > a.getLong("shown")) return net.indcomplex.hq.Outcome.no("The wage changed. Look at the list again.");
        ServerLevel ow = p.server.overworld();
        BlockPos at = new BlockPos(q.x, 64, q.z);
        BlockPos fallback = null;
        for (ConstructData.Site c : ConstructData.get(ow).sites.values()) {
            if (c.wall || !c.done || !q.in(c.cx, c.cz)) continue;
            BlockPos bp = new BlockPos(c.cx, c.floorY + 1, c.cz);
            if (q.plant != null) {
                Catalogue.Piece pc = Catalogue.piece(c.what);
                var tp = pc != null ? Floor.plantOfBuilding(pc.label()) : null;
                if (tp == null) tp = Floor.plantOfBuilding(c.what);
                if (tp == q.plant) { at = bp; fallback = null; break; }
                if (fallback == null) fallback = bp;
            } else { at = bp; break; }
        }
        if (fallback != null && at.getY() == 64) at = fallback;
        String say = net.indcomplex.shop.ShopServer.hireAt(p, role, at, ow);
        return new net.indcomplex.hq.Outcome(say.toLowerCase(java.util.Locale.ROOT).contains("hired"), say);
    }

    /** The launch crew and jobs, on the land that has one of the account's launch mounts. */
    private static void launch(ServerPlayer p, Place q, Line.Page page, String title, Map<String, List<Row>> cache, Map<String, List<Row>> out) {
        if (q.claim == null || net.indcomplex.space.SpaceData.get(p.server).pieces().stream()
                .noneMatch(r -> r.piece().equals("launch_mount") && r.owner().equals(q.account) && q.in(r.pos().getX(), r.pos().getZ()))) return;
        List<Row> rows = lineRows(p, q.account, page, cache).stream().filter(r -> r.provider().equals("space")).toList();
        if (!rows.isEmpty()) out.put(title + " (all launch mounts of " + ownerName(p, q.account) + ")", rows);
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
        t.putBoolean("make", q.plot.isEmpty() && (PlantDesk.peek(p.server, q) != null || !PlantDesk.plants(p, q).isEmpty() || q.claim != null && q.shop == null && PlantDesk.on() && machinesOnly(p, q)));   // 040 parity: the tab
        BizData.Biz b = q.account.startsWith("b:") ? BizData.get(p.server).biz.get(q.account.substring(2)) : null;
        t.putLong("bal", b != null ? b.balance : Bank.balance(p));
        Map<String, List<Row>> cache = new HashMap<>();
        MyState.Light lt = light(p, q, cache);
        t.putInt("light", lt.light());
        t.putString("lightText", lt.text());
        t.putString("kind", q.label.isEmpty() ? q.kind : q.label);
        MyState.putOpsMeta(p, q.account, t);
        CompoundTag ta = new CompoundTag(), tw = new CompoundTag();
        int totalRed = 0;
        for (Line.Page pg : new Line.Page[]{Line.Page.JOBS, Line.Page.NEEDS, Line.Page.STAFF}) {
            int r = 0, w = 0;
            for (Row row : ownRows(p, q, pg, cache)) {
                if (!row.alert().isEmpty()) r++;
                else if (!row.going() && row.actions().stream().anyMatch(a -> a.id().equals("staff") || a.id().equals("robots") || a.id().equals("myself"))) w++;
            }
            if (r > 0) ta.putInt(pg.name(), r);
            if (w > 0) tw.putInt(pg.name(), w);
            totalRed += r;
        }
        int waitInst = 0;
        for (InstallData.Line l : waiting(p, q)) if (!l.why.isEmpty()) waitInst++;
        if (waitInst > 0) tw.putInt("DELIVER", waitInst);
        t.put("tabAlerts", ta);
        t.put("tabWait", tw);
        t.putInt("alerts", totalRed > 0 ? totalRed : lt.light() == MyState.RED ? 1 : 0);
        ListTag rows = new ListTag();
        int more = 0;
        for (var group : groups(p, q, page).entrySet())
            for (Row r : group.getValue()) {
                if (rows.size() >= 150) { more++; continue; }
                CompoundTag c = named(p, q, r).toTag();
                c.putString("line", group.getKey());
                rows.add(c);
            }
        t.put("rows", rows);
        t.putInt("more", more);
        return t;
    }
}
