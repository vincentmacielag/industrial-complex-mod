/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo;

import net.indcomplex.area.AreaData;
import net.indcomplex.aviation.Airports;
import net.indcomplex.core.Checks;
import net.indcomplex.map.NationMap;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.*;

/**
 * "/indc check living": every area and huge land has its port, airfield, depots and hangar lots, and a shipment goes out to another country
 * and comes back, on a private copy of the shipping data with its own clock and wallet. It builds nothing and proves no road or pier in the world.
 */
public final class LivingCheck {
    private LivingCheck() {}
    public static void init() { Checks.add("living", LivingCheck::run); }

    private static void run(Checks.Report r) {
        NationMap map = NationMap.get();
        List<AreaData.Zone> zones = AreaData.all();
        r.check("23 places", zones.size() == 23, zones.size());
        CargoCheck.World w = new CargoCheck.World(r.server);
        CargoEngine g = w.g;
        g.hire(w.me, w.boss, "driver");
        r.check("a truck can be bought", g.buy(w.me, w.boss, "semi", 0, 0).ok(), "");
        CargoData.Vehicle truck = w.vehicle(VehicleType.SEMI);
        truck.autoRepair = false;
        int exts = 0;
        for (AreaData.Zone a : zones) {
            String id = a.id();
            Place port = Places.get("port:" + id + "_works"), air = Places.get("air:" + id + "_air"),
                    yp = Places.get("yard:" + id + "_port"), ya = Places.get("yard:" + id + "_air");
            if (!r.check(id + ": port, airfield and both depots", port != null && air != null && yp != null && ya != null,
                    "port " + (port != null) + " air " + (air != null) + " depots " + (yp != null) + "/" + (ya != null))) continue;
            r.check(id + ": the port depot drives to the port", yp.landmass() == port.landmass(), yp.landmass() + "/" + port.landmass());
            r.check(id + ": the airfield depot drives to the airfield", ya.landmass() == air.landmass(), ya.landmass() + "/" + air.landmass());
            r.check(id + ": the airfield is a flying airfield", Airports.byId(id + "_air") != null && Airports.byId(id + "_air").intl(), "");
            // lots are registered on the nations map only: elsewhere the layout is what can be counted
            long lots = NationMap.mapMode ? PropertyData.get(r.server.overworld()).exts.stream().filter(c -> c.key.startsWith(id + "_air_")).count()
                    : Airports.lotCount(id + "_air");
            r.check(id + ": hangar lots for sale", lots >= 2, lots);
            r.check(id + ": a pier beside the quay", !net.indcomplex.living.hub.Piers.columns(a).isEmpty(), "");

            // a bay in another country, goods there from this port, and back again
            AreaData.Zone o = null;
            for (AreaData.Zone z : zones) if (!z.nation().equals(a.nation()) && Places.get("port:" + z.id() + "_works") != null) { o = z; break; }
            Place far = o == null ? null : Places.get("yard:" + o.id() + "_port");
            if (!r.check(id + ": another country to ship to", far != null, "")) continue;
            BlockPos bayPos = new BlockPos(far.x(), 70, far.z());
            w.data.bays.put(w.me, new HashSet<>(Set.of(bayPos.asLong())));
            String bay = Places.bayId(bayPos);
            w.data.stores.remove(w.me);
            g.put(w.me, w.boss, port.id(), new ItemStack(Items.IRON_INGOT, 64));
            w.mark();
            Result out = g.ship(w.me, w.boss, port.id(), bay, "line", 0);
            w.settle();
            r.check(id + ": shipped to the door abroad", out.ok() && w.data.used(w.me, CargoData.BAY) == 1, out.message());
            Result home = g.ship(w.me, w.boss, bay, port.id(), "line", 0);
            w.settle();
            r.check(id + ": and back, every item once", home.ok() && w.data.used(w.me, port.id()) == 1 && w.items(Items.IRON_INGOT) == 64,
                    home.message() + " " + w.items(Items.IRON_INGOT));
            r.check(id + ": money moved is the two prices", w.changed() == w.expected(), w.changed() + "/" + w.expected());

            w.mark();
            Result m = g.data.vehicles.get(truck.id).place.equals(yp.id()) ? Result.ok("there") : LivingRoutes.move(g, w.me, w.boss, truck.id, yp.id());
            w.settle();
            r.check(id + ": an empty truck gets there and is paid for once", m.ok() && truck.place.equals(yp.id()) && w.changed() == w.expected(),
                    m.message() + " at " + truck.place);
            exts++;
        }
        r.check("places walked", exts == zones.size(), exts);

        Set<Integer> lands = new TreeSet<>(), ported = new HashSet<>();
        for (NationMap.Site s : map.sites) if (!s.kind().startsWith("insurgent")) lands.add(map.roadGroup(s.landmass()));
        for (Place p : Places.of(Place.Type.PORT)) ported.add(p.landmass());
        for (Place p : Places.of(Place.Type.AIRPORT)) ported.add(p.landmass());
        lands.removeAll(ported);
        r.check("every island with a map site has a port or an airport", lands.isEmpty(), "none on landmass " + lands);
        for (Place p : Places.of(Place.Type.PORT)) if (Places.landing(p.id()))
            r.check(p.id() + ": a sea way to the mainland ports", SeaLanes.has("port:valemont", p.id()) && SeaLanes.length("port:valemont", p.id()) > 0, "");

        failures(r, w, zones);
        r.done();
    }

    private static void failures(Checks.Report r, CargoCheck.World w, List<AreaData.Zone> zones) {
        CargoEngine g = w.g;
        Place from = Places.get("port:valemont"), far = null;
        for (AreaData.Zone z : zones) {
            Place y = Places.get("yard:" + z.id() + "_port");
            if (from != null && y != null && y.landmass() != from.landmass()) { far = y; break; }
        }
        if (!r.check("an island away from the mainland to test failures on", far != null, "")) return;
        BlockPos bayPos = new BlockPos(far.x(), 70, far.z());
        String bay = Places.bayId(bayPos);
        w.data.bays.put(w.me, new HashSet<>(Set.of(bayPos.asLong())));
        w.data.stores.remove(w.me);
        g.put(w.me, w.boss, from.id(), new ItemStack(Items.IRON_INGOT, 64));

        long money = w.s.wallet.get(w.boss);
        Result yard = g.ship(w.me, w.boss, from.id(), far.id(), "line", 0);
        Result nobay = g.ship(w.me, w.boss, from.id(), Places.bayId(bayPos.above()), "line", 0);
        Places.setClosed("port:verdant", true);
        Result shut = LivingRoutes.send(g, w.me, w.boss, from.id(), "port:verdant", Carrier.LINE);
        Places.setClosed("port:verdant", false);
        r.check("no route is said before paying", !yard.ok() && !nobay.ok() && !shut.ok() && money == w.s.wallet.get(w.boss) && w.data.used(w.me, from.id()) == 1,
                yard.message() + " / " + nobay.message() + " / " + shut.message());
        r.check("a big load is cheaper by ship than by plane", g.carrierPlan(Carrier.LINE, from.id(), "port:verdant", 200)[0]
                < g.carrierPlan(Carrier.AIRFIRM, from.id(), "port:verdant", 200)[0], "");

        // the bay is broken while the goods travel, with a restart and the owner gone
        w.mark();
        Result a = g.ship(w.me, w.boss, from.id(), bay, "line", 0);
        w.data.jobs.values().forEach(j -> w.seen.put(j, true));
        w.step(600);
        w.data.bays.remove(w.me);
        w.s.online.remove(w.boss);
        w.reload();
        g = w.g;
        long door = w.data.jobs.values().stream().mapToLong(j -> j.doorFee).sum();
        long before = w.s.wallet.get(w.boss);
        w.settle();
        w.s.online.add(w.boss);
        long kept = w.data.stores.get(w.me).entrySet().stream().filter(e -> e.getKey().startsWith("port:"))
                .mapToLong(e -> e.getValue().stream().filter(s -> !s.isEmpty()).count()).sum();
        r.check("a held load is said in a note that reaches an offline owner", w.s.notes.stream().anyMatch(n -> n.startsWith(w.me + " Not delivered")), w.s.notes);
        r.check("bay gone: held at the far port, the last truck refunded", a.ok() && w.data.jobs.isEmpty() && kept == 1 && w.items(Items.IRON_INGOT) == 64
                && w.s.wallet.get(w.boss) - before == door && door > 0, kept + " " + w.items(Items.IRON_INGOT) + " fee " + door);

        // a full bay
        String held = w.data.stores.get(w.me).entrySet().stream().filter(e -> w.data.used(w.me, e.getKey()) > 0).map(Map.Entry::getKey).findFirst().orElse(from.id());
        w.data.bays.put(w.me, new HashSet<>(Set.of(bayPos.asLong())));
        for (int i = 0; i < CargoEngine.BAY_STACKS; i++) w.data.insert(w.me, CargoData.BAY, new ItemStack(Items.STONE, 64), CargoEngine.BAY_STACKS);
        Result b = g.ship(w.me, w.boss, held, bay, "line", 0);
        w.settle();
        r.check("bay full: held at a port, nothing lost", b.ok() && w.data.jobs.isEmpty() && w.items(Items.IRON_INGOT) == 64 && w.data.used(w.me, CargoData.BAY) == CargoEngine.BAY_STACKS,
                b.message() + " " + w.items(Items.IRON_INGOT));

        // turned back on the way
        held = w.data.stores.get(w.me).keySet().stream().filter(k -> !CargoData.isBayKey(k) && w.data.used(w.me, k) > 0).findFirst().orElse(from.id());
        w.data.stores.get(w.me).keySet().removeIf(CargoData::isBayKey);
        Result c = g.ship(w.me, w.boss, held, bay, "line", 0);
        w.step(100);
        money = w.s.wallet.get(w.boss);
        Result back = c.ok() ? g.turnBack(w.me, w.boss, w.data.jobs.keySet().iterator().next()) : c;
        w.settle();
        r.check("turned back: goods where they were, part refunded", back.ok() && w.data.used(w.me, held) == 1 && w.items(Items.IRON_INGOT) == 64
                && w.s.wallet.get(w.boss) > money, back.message());
    }
}
