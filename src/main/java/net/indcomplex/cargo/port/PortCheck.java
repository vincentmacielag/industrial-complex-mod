/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo.port;

import net.indcomplex.business.BizData;
import net.indcomplex.cargo.*;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Prices;
import net.indcomplex.map.NationMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.*;

/**
 * The own-port part of "/indc check cargo": private port and shipping records, its own clock and wallet. No block or chunk
 * is touched; the test port is forgotten again at the end.
 */
public final class PortCheck {
    private PortCheck() {}

    private static final class Fake extends Env {
        long clock = 1000, wallet = 1_000_000;
        boolean online = true;
        Fake(MinecraftServer server, CargoData data) { super(server, data); }
        @Override public long now() { return clock; }
        @Override public boolean online(UUID u) { return online; }
        @Override public boolean on() { return true; }
        @Override public boolean airOpen(String id) { return true; }
        @Override public BizData.Biz biz(String account) { return null; }
        @Override public long balance(String account) { return wallet; }
        @Override protected String take(UUID u, long amount, String why) {
            if (wallet < amount) return "not enough";
            wallet -= amount;
            return null;
        }
        @Override protected void pay(UUID u, long amount, String why) { wallet += amount; }
        @Override public void tell(String account, String msg) {}
    }

    /** Runs the points and then ends the report. */
    public static void run(Checks.Report r) {
        r.check("Port Office, pier, shed and crane are sold with a price", Prices.priced("indcomplex:port_office") && Prices.priced("indcomplex:cargo_pier")
                && Prices.priced("indcomplex:cargo_shed") && Prices.priced("indcomplex:cargo_crane"));
        Map<String, List<List<int[]>>> lanes = PortModule.lanesByPort();
        r.check("sea lanes to join exist for the country ports and the new quays", lanes.size() >= 8, lanes.size());
        int[] dry = inland();
        if (dry != null) {
            SeaRoute none = new SeaRoute(NationMap.get()::heightAt, dry[0], dry[1], lanes);
            r.check("a spot far inland has no sea route", none.done() && none.result() == null);
        }
        List<List<int[]>> home = lanes.get("port:brinehold");
        if (home == null || home.get(0).size() < 2) { r.check("the home port has a lane", false); r.done(); return; }
        int[] water = home.get(0).get(1);
        SeaRoute route = new SeaRoute(NationMap.get()::heightAt, water[0], water[1], lanes);
        slice(r, route, water, 0);
    }

    /** One slice per tick, like a real survey. */
    private static void slice(Checks.Report r, SeaRoute route, int[] water, int ticks) {
        if (!route.done() && ticks < 2000) {
            route.step(8_000_000L);
            r.after(1, () -> slice(r, route, water, ticks + 1));
            return;
        }
        boolean found = r.check("the sea route is found in slices", route.done() && route.result() != null && route.result().size() == PortModule.lanesByPort().size(),
                route.problem() + " after " + ticks + " ticks");
        if (found) money(r, route.result(), water);
        r.done();
    }

    private static int[] inland() {
        for (var s : NationMap.get().byId.values()) {
            boolean dry = true;
            for (int dx = -400; dx <= 400 && dry; dx += 16) for (int dz = -400; dz <= 400 && dry; dz += 16)
                if (NationMap.get().heightAt(s.x() + dx, s.z() + dz) < 62) dry = false;
            if (dry) return new int[]{s.x(), s.z()};
        }
        return null;
    }

    private static void money(Checks.Report r, Map<String, List<int[]>> ways, int[] water) {
        MinecraftServer server = r.server;
        CargoData cargo = new CargoData();
        Fake env = new Fake(server, cargo);
        CargoEngine g = new CargoEngine(cargo, env, new Random(3));
        PortData data = new PortData();
        data.prefix = "port:owncheck";
        PortOps ops = new PortOps(g, data);
        UUID boss = new UUID(33, 44);
        String me = boss.toString();
        BlockPos office = new BlockPos(water[0], 64, water[1]);
        try {
            env.wallet = 100;
            r.check("without the money no port opens and nothing is taken", !ops.open(me, boss, office, ways).ok() && env.wallet == 100 && data.ports.isEmpty());
            env.wallet = 1_000_000;
            Result first = ops.open(me, boss, office, ways);
            PortData.Port p = ops.openPortOf(me);
            if (!r.check("opening takes the licence once", first.ok() && p != null && env.wallet == 1_000_000 - CargoPrices.PORT_LICENCE, first.message())) return;
            r.check("a second port of the same owner is refused without a charge", !ops.open(me, boss, office.offset(200, 0, 0), ways).ok()
                    && env.wallet == 1_000_000 - CargoPrices.PORT_LICENCE);
            r.check("his own port is free for him and holds a full warehouse", g.owns(me, p.id) && g.capacity(me, p.id) == CargoEngine.OWN_STACKS
                    && SeaLanes.has(p.id, "port:verdant"));
            r.check("sea loads go to and from the port for its owner only", g.board(Mode.SEA, me).stream().anyMatch(o -> o.to().equals(p.id) || o.from().equals(p.id))
                    && g.board(Mode.SEA, new UUID(5, 6).toString()).stream().noneMatch(o -> o.to().equals(p.id) || o.from().equals(p.id)));

            long w = env.wallet;
            ops.calls();
            r.check("no line calls on the day the port opens", env.wallet == w);
            env.clock += PortOps.dayTicks();
            ops.calls();
            ops.calls();
            r.check("one call fee per game day", env.wallet == w + CargoPrices.PORT_CALL_FEE, env.wallet - w);
            env.clock += PortOps.dayTicks();
            env.online = false;
            ops.calls();
            r.check("no fee while nobody is online", env.wallet == w + CargoPrices.PORT_CALL_FEE);
            env.online = true;

            ItemStack stack = new ItemStack(Items.IRON_INGOT, 64);
            g.put(me, boss, p.id, stack);
            CompoundTag saved = data.save(new CompoundTag(), server.registryAccess());
            PortData back = PortData.load(saved, server.registryAccess());
            PortData.Port q = back.ports.get(p.id);
            r.check("the port and its route survive saving", q != null && q.open && q.licence && q.account.equals(me) && q.office.equals(p.office)
                    && q.lanes.keySet().equals(p.lanes.keySet()));

            ops.close(p, "check");
            w = env.wallet;
            env.clock += PortOps.dayTicks();
            ops.calls();
            r.check("a closed port earns nothing and takes no new loads", env.wallet == w
                    && g.board(Mode.SEA, me).stream().noneMatch(o -> o.to().equals(p.id) || o.from().equals(p.id)));
            List<ItemStack> out = new ArrayList<>();
            boolean took = g.take(me, boss, p.id, 0, out).ok();
            r.check("the goods of a closed port can still be taken out, none lost", took && out.size() == 1 && out.get(0).getCount() == 64);
            w = env.wallet;
            Result again = ops.open(me, boss, office.offset(300, 0, 0), ways);
            r.check("opening again elsewhere costs no second licence", again.ok() && env.wallet == w && ops.openPortOf(me) != p, again.message());
        } finally {
            for (PortData.Port p : data.ports.values()) Places.unregister(p.id);
        }
    }
}
