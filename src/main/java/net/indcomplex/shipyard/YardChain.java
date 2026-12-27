/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.shipyard;

import net.indcomplex.economy.ContractBoard;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.my.Places;
import net.indcomplex.manage.Crew;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 043 chain: what the supply chain page needs from a shipyard. All parts wait on the dock's own list first, never in somebody's bag. */
public final class YardChain {
    private YardChain() {}

    public record Part(String item, int need, int now, int waiting, int stage) {}

    public static boolean ship(ContractBoard.Contract c) { return YardDeals.ours(c) && ShipTypes.get(YardDeals.type(c)) != null; }
    public static String name(ContractBoard.Contract c) { return YardDeals.name(c); }
    public static String account(MinecraftServer s, ContractBoard.Contract c) { return YardDeals.accountOf(s, c); }

    /** The dock that builds this order, "" = not started. */
    public static String dock(ServerLevel lv, int cid) {
        for (var e : DockData.get(lv).docks.entrySet()) if (e.getValue().deal == cid && !e.getValue().ship.isEmpty() && DockDef.get(e.getKey()) != null) return e.getKey();
        return "";
    }
    public static BlockPos at(String dock) { DockDef d = DockDef.get(dock); return d == null ? null : d.center(64); }
    public static String title(String dock) { DockDef d = DockDef.get(dock); return d == null ? "the dock" : d.name; }

    public static List<Part> parts(ServerLevel lv, ContractBoard.Contract c, UUID owner) {
        DockData.State st = DockData.get(lv).docks.get(dock(lv, c.id));
        int from = st == null ? 0 : st.stage;
        Map<String, int[]> all = new LinkedHashMap<>();
        var stages = ShipTypes.get(YardDeals.type(c)).stages();
        for (int i = from; i < stages.size(); i++) {
            int at = i;
            stages.get(i).need().forEach((id, n) -> {
                int left = n - (st != null && at == from ? st.delivered.getOrDefault(id, 0) : 0);
                if (left <= 0) return;
                int[] v = all.computeIfAbsent(id, k -> new int[]{0, 0, at + 1});
                v[0] += left;
                if (st != null && at == from) v[1] += left;
            });
        }
        Map<String, Integer> back = st == null ? Map.of() : st.back.getOrDefault(owner.toString(), Map.of());
        List<Part> out = new ArrayList<>();
        all.forEach((id, v) -> out.add(new Part(id, v[0], v[1], back.getOrDefault(id, 0), v[2])));
        return out;
    }

    /** What stops the ship itself, or null. */
    public static String stall(ServerLevel lv, String dock) {
        DockData.State st = DockData.get(lv).docks.get(dock);
        return st == null ? null : YardDeals.stall(lv, DockDef.get(dock), st);
    }

    /** Goods reach the dock: they wait there for their stage and stay the owner's. False = that dock is gone. */
    public static boolean arrive(ServerLevel lv, String dock, UUID owner, String item, int n) {
        DockData.State st = DockData.get(lv).docks.get(dock);
        if (st == null || n <= 0) return false;
        DockData.add(st.back, owner.toString(), item, n);
        DockData.get(lv).setDirty();
        return true;
    }

    public static int handIn(ServerLevel lv, String dock, UUID owner) {
        DockData.State st = DockData.get(lv).docks.get(dock);
        ShipTypes.Type t = st == null || st.ship.isEmpty() ? null : ShipTypes.get(st.ship);
        Map<String, Integer> back = st == null ? null : st.back.get(owner.toString());
        if (t == null || back == null || st.stage >= ShipTypes.STAGES) return 0;
        int all = 0;
        for (var e : t.stages().get(st.stage).need().entrySet()) {
            int n = Math.min(back.getOrDefault(e.getKey(), 0), e.getValue() - st.delivered.getOrDefault(e.getKey(), 0));
            if (n <= 0) continue;
            if (n == back.get(e.getKey())) back.remove(e.getKey()); else back.merge(e.getKey(), -n, Integer::sum);
            DockData.add(st.paid, owner.toString(), e.getKey(), n);
            st.delivered.merge(e.getKey(), n, Integer::sum);
            all += n;
        }
        if (back.isEmpty()) st.back.remove(owner.toString());
        if (all > 0) DockData.get(lv).setDirty();
        return all;
    }

    public static long price(MinecraftServer s, ContractBoard.Contract c, String item) { return YardDeals.partPrice(s, YardDeals.type(c), item); }

    /** Overall completion 0..100 across all stages (completed stages + delivered/waiting parts). */
    public static int progressPct(ServerLevel lv, ContractBoard.Contract c, UUID owner) {
        ShipTypes.Type t = ShipTypes.get(YardDeals.type(c));
        if (t == null) return 0;
        String dockId = dock(lv, c.id);
        DockData.State st = dockId.isEmpty() ? null : DockData.get(lv).docks.get(dockId);
        int curStage = st == null ? 0 : st.stage;
        Map<String, Integer> back = st == null ? Map.of() : new LinkedHashMap<>(st.back.getOrDefault(owner.toString(), Map.of()));
        int total = 0, done = 0;
        var stages = t.stages();
        for (int i = 0; i < stages.size(); i++) {
            for (var e : stages.get(i).need().entrySet()) {
                int need = e.getValue();
                total += need;
                if (i < curStage) {
                    done += need;
                } else {
                    int del = (st != null && i == curStage) ? Math.min(need, st.delivered.getOrDefault(e.getKey(), 0)) : 0;
                    int rem = Math.max(0, need - del);
                    int wait = Math.min(rem, back.getOrDefault(e.getKey(), 0));
                    if (wait > 0) back.put(e.getKey(), back.getOrDefault(e.getKey(), 0) - wait);
                    done += del + wait;
                }
            }
        }
        return total <= 0 ? 100 : Math.min(100, (int) Math.round(100.0 * done / total));
    }

    private static List<String> accountDocks(ServerPlayer p, String account) {
        ServerLevel lv = p.server.overworld();
        var u = Crew.person(account);
        String biz = Crew.bizId(account);
        Set<String> found = new LinkedHashSet<>();
        if (u != null) DockData.get(lv).docks.forEach((id, st) -> { if (st.owner.equals(u.toString()) && DockStaff.bizOf(lv, id).isEmpty()) found.add(id); });
        for (Claim c : PropertyData.get(lv).exts) {
            if (!"drydock".equals(c.lotKind) || c.owner == null) continue;
            String cb = c.biz == null ? "" : c.biz;
            if (u != null ? cb.isEmpty() && c.owner.equals(u) : cb.equals(biz)) found.add(c.key);
        }
        found.removeIf(id -> DockDef.get(id) == null);
        return new ArrayList<>(found);
    }

    /** First empty dry dock of this account that fits the ship, as {dockId, dockName}, or null. */
    public static String[] freeDock(ServerPlayer p, String account, ContractBoard.Contract c) {
        ShipTypes.Type t = ShipTypes.get(YardDeals.type(c));
        if (t == null) return null;
        ServerLevel lv = p.server.overworld();
        if (YardDeals.taken(lv, c.id)) return null;
        for (String id : accountDocks(p, account)) {
            DockDef d = DockDef.get(id);
            DockData.State st = DockData.get(lv).st(id);
            if (d != null && st.ship.isEmpty() && st.phase == DockData.DRY && ShipTypes.fits(t, d))
                return new String[]{id, d.name};
        }
        return null;
    }

    /** Starts building the contract's hull in the first fitting empty dry dock of this account. */
    public static Outcome startHull(ServerPlayer p, String account, ContractBoard.Contract c) {
        ShipTypes.Type t = ShipTypes.get(YardDeals.type(c));
        if (t == null) return Outcome.no("Unknown ship type.");
        ServerLevel lv = p.server.overworld();
        if (YardDeals.taken(lv, c.id)) return Outcome.yes("Hull is already under construction.");
        String[] free = freeDock(p, account, c);
        if (free == null) return Outcome.no("No empty, dry " + t.minSize() + "+ shipyard is free for " + t.label() + ".");
        DockDef d = DockDef.get(free[0]);
        DockData.State st = DockData.get(lv).st(free[0]);
        String why = DockOps.start(lv, d, st, t.id(), p);
        return why == null ? Outcome.yes("Keel laid at " + d.name + "! Next: ensure welders and stage crew are hired.") : Outcome.no(why);
    }

    /** Finds the My Company facility key for a dock (or any dock of this account if dockId is empty). */
    public static String dockPlaceKey(ServerPlayer p, String account, String dockId) {
        String fallback = "";
        for (Places.Place q : Places.list(p)) {
            if (!q.kind.equals("Dock")) continue;
            if (!dockId.isEmpty() && q.tokens.contains(dockId)) return q.key;
            if (fallback.isEmpty() && (account.startsWith("p:") ? q.account.startsWith("p:") : q.account.equals(account))) fallback = q.key;
        }
        return fallback;
    }

    /** For the self check: a dock that is only a name on the map; null name plate = take it off again. */
    public static void dockForCheck(String id, BlockPos at) {
        DockDef.list();
        if (at == null) DockDef.ALL.remove(id);
        else DockDef.ALL.put(id, new DockDef(id, id, "valemont", "Check Yard", "medium", at.getX(), at.getZ(), net.minecraft.core.Direction.SOUTH, false, 1));
    }
}
