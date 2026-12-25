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
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Money;
import net.indcomplex.map.NationMap;
import net.minecraft.core.BlockPos;

import java.util.*;

/** What happens to own ports: open, close, the lines' call fee. Reads no block and no chunk. */
final class PortOps {
    final CargoEngine g;
    final PortData data;

    PortOps(CargoEngine g, PortData data) { this.g = g; this.data = data; }

    PortData.Port openPortOf(String account) {
        for (PortData.Port p : data.ports.values()) if (p.open && p.account.equals(account)) return p;
        return null;
    }

    PortData.Port at(BlockPos office) {
        for (PortData.Port p : data.ports.values()) if (p.open && p.office.equals(office)) return p;
        return null;
    }

    /** A closed port of this account that still carries a paid licence. */
    private PortData.Port spare(String account) {
        for (PortData.Port p : data.ports.values()) if (!p.open && p.licence && p.account.equals(account)) return p;
        return null;
    }

    long price(String account) { return spare(account) != null ? 0 : CargoPrices.PORT_LICENCE; }

    /** Tell the shipping company about this port. Again after every server start. */
    void register(PortData.Port p) {
        Places.register(new Place(p.id, Place.Type.PORT, p.name + (p.open ? "" : " (closed)"), p.nation, p.office.getX(), p.office.getZ(), p.landmass, ""), p.account);
        Places.setClosed(p.id, !p.open);
        for (var e : p.lanes.entrySet()) SeaLanes.add(p.id, e.getKey(), e.getValue());
    }

    void registerAll() { data.ports.values().forEach(this::register); }

    /** The licence is paid and the port opens. The caller has checked the land, the water and the road. */
    Result open(String account, UUID actor, BlockPos office, Map<String, List<int[]>> lanes) {
        if (g.env.role(account, actor) < BizData.PARTNER) return Result.no("Only owners and partners can open a port.");
        PortData.Port has = openPortOf(account);
        if (has != null) return Result.no("You already run a port at " + has.office.getX() + " " + has.office.getZ() + ". Break its Port Office first; you keep the licence.");
        if (lanes == null || lanes.isEmpty()) return Result.no("No sea route from here, so there is nothing to pay for.");
        PortData.Port old = spare(account);
        if (old == null) {
            String why = g.env.debit(account, actor, CargoPrices.PORT_LICENCE, "Port licence");
            if (why != null) return Result.no(why);
        }
        PortData.Port p = old != null && old.office.distSqr(office) <= 64 * 64 ? old : null;
        if (p == null) {
            p = new PortData.Port();
            p.id = data.prefix + data.next++;
            p.account = account;
            data.ports.put(p.id, p);
        }
        if (old != null) old.licence = false;
        NationMap.Site s = NationMap.get().nearestSite(office.getX(), office.getZ(), null, 100_000);
        p.office = office.immutable();
        p.nation = s == null || s.nation() == null ? "" : s.nation();
        p.landmass = s == null ? NationMap.get().mainLandmass() : s.landmass();
        p.name = "Private port" + (s == null || s.name() == null ? "" : " near " + s.name());
        p.open = true;
        p.licence = true;
        p.lanes.clear();
        p.lanes.putAll(lanes);
        UUID boss = g.env.person(account, actor);
        p.boss = boss;
        data.paidDay.putIfAbsent(boss, g.day());   // the first call is tomorrow
        data.setDirty();
        register(p);
        return Result.ok("Your port is open" + (old == null ? " for " + Money.fmt(CargoPrices.PORT_LICENCE) : ", the licence was already paid")
                + ". Your ships and trucks use it without fees, its warehouse holds " + CargoEngine.OWN_STACKS + " stacks, and a shipping line pays "
                + Money.fmt(CargoPrices.PORT_CALL_FEE) + " each game day (20 minutes) while you or a company member is online.");
    }

    void close(PortData.Port p, String why) {
        if (!p.open) return;
        p.open = false;
        data.setDirty();
        register(p);
        g.env.tell(p.account, "Your port at " + p.office.getX() + " " + p.office.getZ() + " is closed: " + why
                + ". Nothing is lost: send the goods out from a Dispatch Desk or take them out at the spot. A new Port Office on your coast land costs no second licence.");
    }

    /** A business that is gone leaves its ports to the player who closed it, like its goods. */
    void handOver() {
        for (PortData.Port p : data.ports.values()) {
            if (!p.account.startsWith("biz:") || g.env.biz(p.account) != null) continue;
            UUID heir = g.data.closed.getOrDefault(p.account, g.data.owners.getOrDefault(p.account, p.boss));
            if (heir == null) continue;
            p.account = heir.toString();
            if (p.open && data.ports.values().stream().anyMatch(o -> o != p && o.open && o.account.equals(p.account))) p.open = false;
            data.setDirty();
            register(p);
        }
    }

    /** Once a game day a line calls at one port of each person who is online (or whose company has somebody online). */
    void calls() {
        if (!g.env.on()) return;
        long day = g.day();
        for (PortData.Port p : data.ports.values()) {
            if (!p.open || p.lanes.isEmpty() || !g.env.anyOnline(p.account)) continue;
            UUID boss = g.env.person(p.account, null);
            if (boss == null || data.paidDay.getOrDefault(boss, -1L) >= day) continue;
            data.paidDay.put(boss, day);
            data.setDirty();
            g.portFee(boss, p.account, CargoPrices.PORT_CALL_FEE, "Shipping line call at your port");
            boolean later = g.waiting(boss) > 0;
            g.env.tell(p.account, "A shipping line called at your port: " + Money.fmt(CargoPrices.PORT_CALL_FEE)
                    + (later ? ", paid in a later hour because you are at this hour's limit." : "."));
        }
    }

    /** The game day, for the check. */
    static long dayTicks() { return ContractBoard.DAY; }
}
