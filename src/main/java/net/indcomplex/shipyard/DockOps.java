/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.shipyard;

import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.naval.Naval;
import net.indcomplex.property.Claim;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.UUID;

/** The running side of a drydock: parts and work, the growing hull, flooding, the launch and draining again. */
public final class DockOps {
    private DockOps() {}
    static final int F = 2 | 16;
    static final long WAGE = 900, HIRE = 1200;

    // ------------------------------------------------------------------ project
    static boolean active(DockData.State st) { return !st.ship.isEmpty(); }

    static int deliveredPct(ShipTypes.Stage stg, DockData.State st) {
        double f = frac(stg, st); return (int) Math.round(f * 100);
    }
    static double frac(ShipTypes.Stage stg, DockData.State st) {
        double f = 1; boolean any = false;
        for (var e : stg.need().entrySet()) { any = true; f = Math.min(f, Math.min(1.0, st.delivered.getOrDefault(e.getKey(), 0) / (double) e.getValue())); }
        return any ? f : 1;
    }
    static double rate(DockDef d, DockData.State st) {
        if (Warships.is(st.ship)) return 1.0 + 3.0 * Math.min(st.welders, d.maxWelders) + Warships.TRADE_RATE * st.crew.getOrDefault(Warships.tradeFor(st.ship, st.stage).id, 0);
        return 1.0 + 3.0 * Math.min(st.welders, d.maxWelders);
    }

    public static String start(ServerLevel lv, DockDef d, DockData.State st, String typeId, ServerPlayer p) {
        ShipTypes.Type t = ShipTypes.get(typeId);
        if (t == null || !ShipTypes.fits(t, d)) return "That ship does not fit this dock.";
        if (ShipTypes.isNew(typeId) && !net.indcomplex.core.Lanes.on("ships")) return ShipTypes.OFF;
        if (active(st)) return "A ship is already on the slip.";
        if (st.phase != DockData.DRY) return "The basin must be dry (pump out first).";
        net.indcomplex.economy.ContractBoard.Contract deal = null;
        int subLockToApply = 0;
        if (Warships.is(typeId)) {
            if (!Warships.on()) return ShipTypes.OFF;
            if (Warships.isSub(typeId)) {
                int reqBloc = Warships.subBloc(typeId);
                var cyd = net.indcomplex.turnkey.yard.CoastalYardData.get(lv);
                var ce = cyd.yards.get(d.id);
                if (st.subBloc == 0 && ce != null && ce.subBloc != 0) {
                    st.subBloc = ce.subBloc;
                    DockData.get(lv).setDirty();
                }
                if (st.subBloc != 0 && st.subBloc != reqBloc) {
                    return "This shipyard is locked to " + (st.subBloc > 0 ? "Western" : "Eastern") + " submarines only. You cannot build opposing-bloc submarines here.";
                }
                String subNo = YardDeals.missingSubStartGear(lv, d);
                if (subNo != null) return subNo;
                if (st.subBloc == 0) subLockToApply = reqBloc;
            }
            deal = YardDeals.waiting(lv, d, p, typeId);
            if (deal == null && !YardHook.can(typeId)) return "No country has ordered one from you. Sign an order first on the Tablet: My Company, your shipyard.";
            String no = YardDeals.missingGear(lv, d, typeId, 0);
            if (no != null) return no;
        }
        if (subLockToApply != 0) {
            st.subBloc = subLockToApply;
            var cyd = net.indcomplex.turnkey.yard.CoastalYardData.get(lv);
            var ce = cyd.yards.get(d.id);
            if (ce != null && ce.subBloc == 0) {
                ce.subBloc = subLockToApply;
                cyd.setDirty();
            }
            p.sendSystemMessage(Component.literal(d.name + ": Nuclear Submarine Program permanently locked to " + Warships.blocName(subLockToApply) + " ONLY."));
        }
        if (st.pause == 1) st.pause = 0;   // 040 parity2: a ship started by hand is meant to be built
        st.ship = typeId; st.shape = ShipModel.SHAPE; st.stage = 0; st.work = 0; st.placed = 0; st.delivered.clear(); st.extras.clear(); st.pending = "";
        st.owner = p.getUUID().toString(); st.deal = deal == null ? 0 : deal.id;
        DockData.get(lv).setDirty();
        return null;
    }

    static int count(ServerPlayer p, net.minecraft.world.item.Item it) {
        int n = 0; for (var s : p.getInventory().items) if (s.is(it)) n += s.getCount(); return n;
    }
    static void take(ServerPlayer p, net.minecraft.world.item.Item it, int n) {
        for (var s : p.getInventory().items) { if (n <= 0) break; if (s.is(it)) { int k = Math.min(n, s.getCount()); s.shrink(k); n -= k; } }
    }

    /** moves as many parts of one kind as are still needed from the player's bag to the slip; returns how many */
    static int deliver(ServerLevel lv, DockDef d, DockData.State st, ServerPlayer p, String itemId) {
        ShipTypes.Type t = ShipTypes.get(st.ship); if (t == null || st.stage >= ShipTypes.STAGES) return 0;
        Integer need = t.stages().get(st.stage).need().get(itemId); if (need == null) return 0;
        int have = st.delivered.getOrDefault(itemId, 0);
        var it = ShipParts.item(itemId);
        int n = handIn(claim(lv, d), st, p, itemId, need - have);
        if (n <= 0) return 0;
        st.delivered.put(itemId, have + n); DockData.get(lv).setDirty();
        return n;
    }

    /** hands fit-out parts onto a finished ship, before the launch; returns how many */
    static int fit(ServerLevel lv, DockData.State st, ServerPlayer p, String itemId) { return fit(lv, null, st, p, itemId); }
    static int fit(ServerLevel lv, DockDef d, DockData.State st, ServerPlayer p, String itemId) {
        ShipTypes.Type t = ShipTypes.get(st.ship); if (t == null || st.stage < ShipTypes.STAGES || st.phase != DockData.DRY) return 0;
        Integer need = ShipTypes.fitouts(t.id()).get(itemId); if (need == null) return 0;
        int have = st.extras.getOrDefault(itemId, 0);
        int n = handIn(claim(lv, d), st, p, itemId, need - have);
        if (n <= 0) return 0;
        st.extras.put(itemId, have + n); DockData.get(lv).setDirty();
        return n;
    }

    /** what the fitted parts add to the sale */
    static long bonus(DockData.State st) {
        long sum = 0;
        for (var e : st.extras.entrySet()) sum += net.indcomplex.economy.Prices.base(e.getKey()) * e.getValue();
        return sum * ShipTypes.FITOUT_BONUS;
    }

    /** a kept ship is not sold: the fit-out parts go back to the owner (what does not fit the bag lies at their feet and never despawns) */
    static void handBack(ServerPlayer o, DockData.State st) {
        for (var e : st.extras.entrySet()) {
            int left = e.getValue();
            while (left > 0) {
                var s = new net.minecraft.world.item.ItemStack(ShipParts.item(e.getKey()));
                int k = Math.min(left, s.getMaxStackSize()); s.setCount(k); left -= k;
                if (!o.getInventory().add(s) && !s.isEmpty()) { var drop = o.drop(s, false); if (drop != null) drop.setUnlimitedLifetime(); }
            }
        }
        st.extras.clear();
    }

    /** scraps the project: every part handed in goes to the list, the player gets what fits; returns what to tell them */
    static String cancel(ServerLevel lv, DockDef d, DockData.State st, ServerPlayer p) {
        if (!active(st)) return "There is no project to scrap.";
        if (d != null && st.phase == DockData.DRY) clearShip(lv, d, st, false);
        int all = 0;
        for (var h : st.paid.entrySet()) {
            String who = h.getKey().isEmpty() ? p.getUUID().toString() : h.getKey();
            for (var e : h.getValue().entrySet()) { DockData.add(st.back, who, e.getKey(), e.getValue()); all += e.getValue(); }
        }
        st.paid.clear(); st.deal = 0;
        st.ship = ""; st.stage = 0; st.work = 0; st.placed = 0; st.delivered.clear(); st.extras.clear(); st.pending = "";
        DockData.get(lv).setDirty();
        if (all == 0) return "Project scrapped. No parts had been handed in.";
        int got = collect(lv, d, st, p), left = waiting(claim(lv, d), st, p);
        return "Scrapped: " + got + " parts back to you" + (left > 0 ? ", " + left + " to collect" : "") + (all > got + left ? ", the rest waits for who delivered it" : "") + ".";
    }

    // ------------------------------------------------------------------ parts to collect
    static Claim claim(ServerLevel lv, DockDef d) { return d == null ? null : DockBuilder.claimOf(lv, d); }

    /** whose waiting parts this player may take or use: their own, and those of others who still share the yard with them */
    static List<String> holders(Claim c, DockData.State st, ServerPlayer p) {
        String me = p.getUUID().toString();
        List<String> l = new java.util.ArrayList<>();
        if (st.back.containsKey(me)) l.add(me);
        boolean member = c != null && c.isMember(p.getUUID());
        for (String k : st.back.keySet()) {
            if (k.equals(me)) continue;
            if (k.isEmpty() ? c == null || member : member && c.isMember(UUID.fromString(k))) l.add(k);
        }
        return l;
    }
    static int waiting(Claim c, DockData.State st, ServerPlayer p) {
        int n = 0; for (String h : holders(c, st, p)) for (int v : st.back.get(h).values()) n += v; return n;
    }
    /** how many of this item the main inventory still takes (Inventory.add alone voids the rest for a creative player) */
    private static int room(ServerPlayer p, ItemStack one) {
        int n = 0;
        for (var s : p.getInventory().items) n += s.isEmpty() ? one.getMaxStackSize() : ItemStack.isSameItemSameComponents(s, one) ? Math.max(0, s.getMaxStackSize() - s.getCount()) : 0;
        return n;
    }
    /** moves what fits from the list into the inventory; returns how many */
    static int collect(ServerLevel lv, DockDef d, DockData.State st, ServerPlayer p) {
        int got = 0;
        for (String h : holders(claim(lv, d), st, p)) {
            var items = st.back.get(h);
            for (var i = items.entrySet().iterator(); i.hasNext(); ) {
                var e = i.next();
                ItemStack one = new ItemStack(ShipParts.item(e.getKey()));
                if (one.isEmpty()) continue;   // an item this jar does not know stays in the list
                int n = Math.min(e.getValue(), room(p, one)), left = n;
                while (left > 0) { int k = Math.min(left, one.getMaxStackSize()); p.getInventory().add(one.copyWithCount(k)); left -= k; }
                got += n;
                if (n >= e.getValue()) i.remove(); else e.setValue(e.getValue() - n);
            }
            if (items.isEmpty()) st.back.remove(h);
        }
        if (got > 0) { DockData.get(lv).setDirty(); p.containerMenu.broadcastChanges(); }
        return got;
    }
    /** takes up to want parts for the slip, from the waiting list first, then from the bag, and writes down whose they were */
    private static int handIn(Claim c, DockData.State st, ServerPlayer p, String itemId, int want) {
        int n = 0;
        for (String h : holders(c, st, p)) {
            var items = st.back.get(h);
            int k = Math.min(want - n, items.getOrDefault(itemId, 0));
            if (k <= 0) continue;
            if (k == items.get(itemId)) items.remove(itemId); else items.merge(itemId, -k, Integer::sum);
            if (items.isEmpty()) st.back.remove(h);
            DockData.add(st.paid, h.isEmpty() ? p.getUUID().toString() : h, itemId, k);
            n += k;
        }
        var it = ShipParts.item(itemId);
        int m = Math.min(want - n, count(p, it));
        if (m > 0) { take(p, it, m); DockData.add(st.paid, p.getUUID().toString(), itemId, m); n += m; }
        return n;
    }

    /** world position of a ship-space cell */
    static BlockPos cellPos(DockDef d, ShipTypes.Type t, int floorY, int[] c) {
        int u = -8 - (t.len() - 1) + c[0];
        return d.at(u, c[1], floorY + 2 + c[2]);
    }

    /** remove every placed ship block of the current progress (upto stage) */
    public static void clearShip(ServerLevel lv, DockDef d, DockData.State st, boolean water) {
        ShipTypes.Type t = ShipTypes.get(st.ship); if (t == null) return;
        int sea = d.seaY(lv), floorY = sea + 2 - DockDef.DEPTH, top = sea - 1;
        for (int s = 0; s <= Math.min(st.stage, ShipTypes.STAGES - 1); s++) {
            List<int[]> cells = ShipModel.cells(t, s, st.shape);
            int n = s < st.stage ? cells.size() : st.placed;
            for (int i = 0; i < n; i++) {
                BlockPos p = cellPos(d, t, floorY, cells.get(i));
                if (!ChunkGate.has(lv, p)) continue;
                lv.setBlock(p, water && p.getY() <= top ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(), F);
            }
        }
    }

    /** Online dock owner, or any online co-op company member for a company dock (or same business as st.owner). */
    private static ServerPlayer onlineMember(ServerLevel lv, DockDef d, DockData.State st) {
        ServerPlayer o = Welders.owner(lv, st);
        if (o != null) return o;
        String biz = d == null ? "" : DockStaff.bizOf(lv, d.id);
        UUID stOwner = null;
        if (st.owner != null && !st.owner.isEmpty()) {
            try { stOwner = UUID.fromString(st.owner); } catch (Exception ignored) {}
        }
        Claim c = claim(lv, d);
        for (ServerPlayer sp : lv.getServer().getPlayerList().getPlayers()) {
            if (!biz.isEmpty() && net.indcomplex.business.Business.isMember(biz, sp.getUUID())) return sp;
            if (stOwner != null && net.indcomplex.business.Business.canUse(sp.getUUID(), stOwner)) return sp;
            if (c != null && c.company() && c.isMember(sp.getUUID())) return sp;
        }
        return null;
    }

    // ------------------------------------------------------------------ per-second progress
    public static void progress(ServerLevel lv, DockDef d, DockData data, DockData.State st) {
        ShipTypes.Type t = ShipTypes.get(st.ship);
        if (t == null || st.phase != DockData.DRY || st.stage >= ShipTypes.STAGES || st.still()) return;   // 040 parity2: paused
        if (ShipTypes.isNew(t.id()) && !net.indcomplex.core.Lanes.on("ships")) return;   // switched off: a half-built one waits
        ShipTypes.Stage stg = t.stages().get(st.stage);
        if (Warships.is(t.id()) && YardDeals.stall(lv, d, st) != null) return;
        double f = frac(stg, st);
        double cap = stg.work() * f;
        boolean online = onlineMember(lv, d, st) != null;
        boolean welding = st.welders > 0 && online;
        st.work = Math.min(cap, st.work + (Warships.is(t.id()) ? online ? rate(d, st) : 0 : welding ? rate(d, st) : 1.0));
        double done = stg.work() == 0 ? 1 : st.work / stg.work();
        List<int[]> cells = ShipModel.cells(t, st.stage, st.shape);
        int target = (int) Math.floor(cells.size() * Math.min(1.0, done));
        if (st.work >= stg.work() - 1e-9 && f >= 1) target = cells.size();
        int floorY = d.seaY(lv) + 2 - DockDef.DEPTH;
        int budget = 500;
        while (st.placed < target && budget-- > 0) {
            int[] c = cells.get(st.placed);
            BlockPos p = cellPos(d, t, floorY, c);
            if (!ChunkGate.has(lv, p)) break;
            BlockState s = ShipModel.state(c[3], d, t);
            lv.setBlock(p, s, F);
            st.placed++;
        }
        data.setDirty();
        if (st.placed >= cells.size() && st.work >= stg.work() - 1e-9 && f >= 1) {
            st.stage++; st.work = 0; st.placed = 0; st.delivered.clear();
            if (Warships.is(t.id())) YardDeals.stageDone(lv, d, st);
            ServerPlayer o = onlineMember(lv, d, st);
            if (o != null) o.sendSystemMessage(Component.literal(st.stage >= ShipTypes.STAGES
                    ? d.name + ": the " + t.label() + " is finished. Open the project board to launch her."
                    : d.name + ": stage done. Next: " + t.stages().get(st.stage).name() + "."));
        }
    }

    // ------------------------------------------------------------------ launch / drain
    public static String launch(ServerLevel lv, DockDef d, DockData.State st, String mode) {
        ShipTypes.Type t = ShipTypes.get(st.ship);
        if (t == null || st.stage < ShipTypes.STAGES) return "The ship is not finished.";
        if (st.phase != DockData.DRY) return "The dock is not dry.";
        if (Warships.is(t.id())) {
            var c = YardDeals.deal(lv.getServer(), st);
            if (mode.equals("keep") && c != null) return "She is built for an order. Give that order up first if you want to keep her.";
            if (mode.equals("keep") && !YardHook.can(t.id())) return "This ship can only be handed over to a country.";
            if (!mode.equals("keep") && c == null) return "No order stands behind her. Sign one for this ship and she can be handed over.";
            if (c != null) { c.deliverBy = Math.max(c.deliverBy, net.indcomplex.economy.Bank.now(lv.getServer()) + net.indcomplex.economy.ContractBoard.DAY); net.indcomplex.economy.ContractBoard.get(lv.getServer()).setDirty(); }
        } else if (mode.equals("keep") && !t.keep()) return t.id().equals("corvette") ? "The navy takes this one. Sell it." : "This ship is built for sale. Sell it.";
        st.pending = mode; st.phase = DockData.FLOODING; st.phaseTick = 0;
        DockData.get(lv).setDirty();
        return null;
    }
    static String pumpOut(ServerLevel lv, DockData.State st) {
        if (st.phase != DockData.AFLOAT) return "Nothing to pump out right now.";
        if (active(st)) return "The ship has not left yet.";
        st.phase = DockData.CLOSING; st.phaseTick = 0; DockData.get(lv).setDirty(); return null;
    }

    private static boolean basinReady(ServerLevel lv, DockDef d) {
        int[] b = d.bounds(); return ChunkGate.ready(lv, b[0], b[1], b[2], b[3]);
    }

    static boolean sellsFor(String biz) { return net.indcomplex.business.Business.nameOf(biz) != null && net.indcomplex.manage.Crew.on(); }

    public static void phaseTick(ServerLevel lv, DockDef d, DockData data, DockData.State st) {
        if (st.phase == DockData.DRY || (st.phase == DockData.AFLOAT && !active(st))) return;
        if (!basinReady(lv, d)) return;
        int sea = d.seaY(lv), deck = sea + 2, floorY = deck - DockDef.DEPTH, top = sea - 1, L = d.L, hw = d.hw;
        st.phaseTick++;
        switch (st.phase) {
            case DockData.FLOODING -> {
                if (st.phaseTick % 5 != 0) break;
                int y = floorY + 1 + st.phaseTick / 5 - 1;
                if (y > top) { st.phase = DockData.GATE_OPEN; st.phaseTick = 0; break; }
                for (int u = -(L + 2); u <= -3; u++) for (int v = -hw; v <= hw; v++) {
                    BlockPos p = d.at(u, v, y); if (lv.getBlockState(p).isAir()) lv.setBlock(p, Blocks.WATER.defaultBlockState(), F);
                }
                if (st.phaseTick % 20 == 5) lv.playSound(null, d.basinCentre(deck), SoundEvents.WATER_AMBIENT, SoundSource.BLOCKS, 3f, 0.7f);
            }
            case DockData.GATE_OPEN -> {
                int r = st.phaseTick / 3;
                if (r > hw) { st.phase = DockData.AFLOAT; st.phaseTick = 0; break; }
                if (st.phaseTick % 3 != 0) break;
                for (int v : new int[]{r, -r}) for (int y = -DockDef.DEPTH; y <= 0; y++) for (int u = -2; u <= 0; u++) {
                    BlockPos p = d.at(u, v, deck + y);
                    lv.setBlock(p, deck + y <= top ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(), F);
                }
                if (r == 1) lv.playSound(null, d.at(-1, 0, deck), SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 4f, 0.5f);
            }
            case DockData.AFLOAT -> {          // ship leaves: take the hull blocks out of the water, then spawn the real one
                if (st.phaseTick < 40) break;
                clearShip(lv, d, st, true);
                ShipTypes.Type t = ShipTypes.get(st.ship);
                String mode = st.pending;
                if (t != null && Warships.is(t.id())) {
                    boolean gone = false;
                    if (mode.equals("keep")) try { gone = YardHook.can(t.id()) && YardHook.fleet.deliver(lv, d.at(-8 - t.len() / 2, 0, sea), YardDeals.yaw(d), t.id(), UUID.fromString(st.owner)); }
                        catch (Exception e) { net.indcomplex.IndComplex.LOG.error("yard: warship not launched", e); }
                    else gone = YardDeals.handOver(lv, d, st);
                    if (!gone) {
                        st.paid.forEach((who, items) -> items.forEach((k, n) -> DockData.add(st.back, who, k, n)));
                        ServerPlayer o = Welders.owner(lv, st);
                        if (o != null) o.sendSystemMessage(Component.literal(d.name + ": the " + t.label() + " could not be " + (mode.equals("keep") ? "launched into the water" : "handed over") + ". All of her parts wait for you at the project board."));
                    }
                    st.deal = 0;
                }
                else if (t != null && mode.startsWith("cargo:")) net.indcomplex.cargo.Cargo.dockLaunched(lv, d, t.id(), mode.substring(6));
                else if (t != null && mode.equals("keep") && t.keep()) {
                    if (!st.extras.isEmpty()) {
                        ServerPlayer o = onlineMember(lv, d, st);
                        if (o == null) { st.phaseTick = 39; break; }              // the fit-out parts need their owner or company partner
                        handBack(o, st);
                    }
                    spawnShip(lv, d, t);
                }
                else if (t != null) {
                    ServerPlayer o = onlineMember(lv, d, st);
                    if (o == null) { st.phaseTick = 39; break; }                  // wait for the owner or a company partner to be online
                    long extra = bonus(st);
                    if (extra > 0) {
                        Hooks.deposit.deposit(o, extra, "Ship fit-out: " + t.label());
                        o.sendSystemMessage(Component.literal("Fit-out bonus for the " + t.label() + ": +$" + String.format("%,d", extra)));
                    }
                    net.indcomplex.economy.ContractBoard.Contract shipOrder = net.indcomplex.economy.OrderPay.shipOrder(lv.getServer(), o.getUUID(), t.id());
                    if (net.indcomplex.economy.OrderPay.launchDelivers(o, t)) {
                        long paid = Math.max(t.payout(), shipOrder != null ? shipOrder.winBid : 0);
                        net.indcomplex.hq.my.PlaceBook.take(lv.getServer(), "dock:" + d.id, paid);
                    } else {
                        String biz = DockStaff.bizOf(lv, d.id);
                        if (!sellsFor(biz))
                             Hooks.deposit.deposit(o, t.payout(), "Ship sale: " + t.label());
                        else net.indcomplex.manage.Crew.credit(lv.getServer(), "b:" + biz, t.payout(), "Ship sale: " + t.label());
                        net.indcomplex.hq.my.PlaceBook.take(lv.getServer(), "dock:" + d.id, t.payout());   // 040 parity
                        o.sendSystemMessage(Component.literal("The " + t.label() + " sailed out under contract. +$" + String.format("%,d", t.payout())));
                    }
                }
                st.ship = ""; st.stage = 0; st.work = 0; st.placed = 0; st.delivered.clear(); st.extras.clear(); st.paid.clear(); st.pending = "";
            }
            case DockData.CLOSING -> {
                int r = hw - st.phaseTick / 3;
                if (r < 0) { st.phase = DockData.DRAINING; st.phaseTick = 0; break; }
                if (st.phaseTick % 3 != 0) break;
                DockPlan gp = new DockPlan(d, lv);
                for (int v : new int[]{r, -r}) for (int y = -DockDef.DEPTH; y <= 0; y++) for (int u = -2; u <= 0; u++) lv.setBlock(d.at(u, v, deck + y), gp.gateAt(u, v, y), F);
                if (r == 0) lv.playSound(null, d.at(-1, 0, deck), SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 4f, 0.5f);
            }
            case DockData.DRAINING -> {
                if (st.phaseTick % 5 != 0) break;
                int y = top - (st.phaseTick / 5 - 1);
                if (y <= floorY) { st.phase = DockData.DRY; st.phaseTick = 0; break; }
                for (int u = -(L + 2); u <= -3; u++) for (int v = -hw; v <= hw; v++) {
                    BlockPos p = d.at(u, v, y); if (lv.getBlockState(p).is(Blocks.WATER)) lv.setBlock(p, Blocks.AIR.defaultBlockState(), F);
                }
                if (st.phaseTick % 20 == 5) lv.playSound(null, d.basinCentre(deck), SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 3f, 0.5f);
            }
            default -> {}
        }
        data.setDirty();
    }

    static void spawnShip(ServerLevel lv, DockDef d, ShipTypes.Type t) {
        EntityType<? extends net.indcomplex.naval.ShipBase> et = switch (t.id()) {
            case "patrol_boat" -> Naval.PATROL_BOAT.get();
            case "gunboat" -> Naval.GUNBOAT.get();
            default -> Naval.CARGO_FREIGHTER.get();
        };
        var ship = et.create(lv); if (ship == null) return;
        BlockPos c = d.at(-8 - t.len() / 2, 0, d.seaY(lv));
        float yaw = switch (d.dir) { case SOUTH -> 0f; case WEST -> 90f; case NORTH -> 180f; default -> 270f; };
        ship.moveTo(c.getX() + 0.5, d.seaY(lv) - 0.3, c.getZ() + 0.5, yaw, 0);
        lv.addFreshEntity(ship);
    }
}
