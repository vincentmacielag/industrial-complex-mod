/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.ship;

import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Contracts;
import net.indcomplex.economy.EconData;
import net.indcomplex.orders.Order;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Books the shipment of one robot order from the shipping crate that holds it. Same fee, pay and reputation as booking it by hand. */
public final class AutoShip {
    private AutoShip() {}

    /**
     * Before anything is made: is there an insured way from this crate to the customer in time? Same choice of method as {@link #book}.
     * @return "" = yes (or nothing to ship), else the text for the player; null = not checked (the owner is away)
     */
    public static String noWay(MinecraftServer sv, Order o, ShipCrateBE crate) {
        if (o.contractId < 0 || Ship.inTransit(sv, o.contractId)) return "";
        ContractBoard.Contract c = ContractBoard.get(sv).find(o.contractId);
        if (c == null || c.kind != ContractBoard.BID && c.kind != ContractBoard.QUICK) return "";
        ServerPlayer p = DevBot.who(sv, o.owner);
        if (p == null || !(crate.getLevel() instanceof ServerLevel lv)) return null;
        BlockPos at = crate.getBlockPos();
        long left = (c.state == ContractBoard.S_BIDDING ? c.closeAt : c.deliverBy) - Bank.now(sv);
        String chosen = !crate.method.isEmpty() ? crate.method : o.shipMethod.equals("self") ? "" : o.shipMethod;
        StringBuilder why = new StringBuilder();
        for (Ship.Opt x : Ship.options(p, c.qty, Ship.contractRoute(lv, at, c), left, lv, at)) {
            boolean auto = !x.key().equals("self") && !x.key().equals("truck_u");
            if (x.ok() && (auto || x.key().equals(chosen))) return "";   // a picked way that does not work falls back to one that does
            if (!auto) continue;
            why.append(why.length() == 0 ? "" : "; ").append(x.label()).append(": ").append(x.why());
        }
        return "Nothing can ship this from your crate (" + why
                + "). Nothing is made for it. You can still hand it in yourself: Contracts tab, from anywhere.";
    }

    /** Books this order's contract, and only it. @return null when booked (or already on its way), else the reason */
    public static String book(MinecraftServer sv, Order o, ShipCrateBE crate) {
        if (o.contractId < 0) return "this order has nothing to ship";
        if (Ship.inTransit(sv, o.contractId)) return null;
        ContractBoard b = ContractBoard.get(sv);
        ContractBoard.Contract c = b.find(o.contractId);
        if (c == null) return "that contract is gone";
        ServerPlayer p = DevBot.who(sv, o.owner);
        if (p == null) p = net.indcomplex.manage.Away.standInFor(sv, o.owner);   // a manager books it for an owner who is away
        if (p == null) return "Waiting for owner to be online";
        if (!(crate.getLevel() instanceof ServerLevel lv)) return "the crate is not loaded";
        BlockPos at = crate.getBlockPos();
        if (crate.owner != null && !Ship.canUse(p, crate.owner) && !net.indcomplex.property.CompanyLand.member(lv, at, p.getUUID())) return "that shipping crate is not yours";
        long now = Bank.now(sv);
        // a quick job has no accept step: it is taken the moment its goods are booked
        boolean quick = c.kind == ContractBoard.QUICK && c.state == ContractBoard.S_BIDDING;
        if (quick) {
            if (now >= c.closeAt) return "that quick job is closed";
            if (EconData.get(sv).tier(o.owner) < c.tier) return "Too little reputation for this job";
        } else if ((c.kind != ContractBoard.BID && c.kind != ContractBoard.QUICK) || c.state != ContractBoard.S_AWARDED || !o.owner.equals(c.winner)) {
            return "that contract is not open for shipping";
        }
        int have = 0;
        for (ShipCrateBE box : Ship.cratesOnFacility(p, lv, at, crate)) {
            for (int i = 0; i < box.getContainerSize(); i++) if (Contracts.matches(box.getItem(i), c.item, c.minGrade)) have += box.getItem(i).getCount();
        }
        if (have < c.qty) return "the crate holds " + have + " of " + c.qty
                + (net.indcomplex.economy.PharmaOrders.medicine(c.item) ? " that count. " + net.indcomplex.economy.PharmaOrders.ONLY_NEW : "");

        int state = c.state; var winner = c.winner; String winnerName = c.winnerName; long winBid = c.winBid, deliverBy = c.deliverBy;
        boolean excused = c.excused.contains(o.owner);
        if (quick) {
            c.state = ContractBoard.S_AWARDED; c.winner = o.owner; c.winnerName = p.getGameProfile().getName(); c.winBid = c.budget; c.deliverBy = c.closeAt;
            c.excused.add(o.owner);   // no reputation loss, as with a quick job today
        }
        String err;
        String chosen = !crate.method.isEmpty() ? crate.method : o.shipMethod.equals("self") ? "" : o.shipMethod;
        err = bookWay(p, c, chosen, crate, lv, at);
        if (err != null && quick) {
            c.state = state; c.winner = winner; c.winnerName = winnerName; c.winBid = winBid; c.deliverBy = deliverBy;
            if (!excused) c.excused.remove(o.owner);
        }
        b.setDirty();
        return err;
    }

    /** Books the picked way ("" = none picked); when that one cannot do it, the cheapest one that can, with one chat line. @return null when booked */
    static String bookWay(ServerPlayer p, ContractBoard.Contract c, String chosen, ShipCrateBE crate, ServerLevel lv, BlockPos at) {
        List<Ship.Opt> all = Ship.options(p, c.qty, Ship.contractRoute(lv, at, c), c.deliverBy - Bank.now(p.server), lv, at);
        Ship.Opt picked = null;
        List<Ship.Opt> opts = new ArrayList<>();
        for (Ship.Opt x : all) {
            if (x.key().equals(chosen)) picked = x;
            if (x.ok() && !x.key().equals("self") && !x.key().equals("truck_u")) opts.add(x);
        }
        String err = null;
        if (picked != null && picked.ok()) {
            String e = Ship.bookContract(p, c.id, chosen, crate, lv, at);
            if (e == null) return null;
            err = e;
        }
        opts.sort(Comparator.<Ship.Opt>comparingLong(Ship.Opt::fee).thenComparingInt(Ship.Opt::secs));   // all of these arrive in time
        for (Ship.Opt x : opts) {
            if (x.key().equals(chosen)) continue;
            String e = Ship.bookContract(p, c.id, x.key(), crate, lv, at);
            if (e == null) {
                if (!chosen.isEmpty()) {
                    String reason = picked != null && !picked.why().isEmpty() ? picked.why() : err != null ? err : "";
                    p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Shipping] " + ShipNet.label(chosen) + " can't do contract #" + c.id
                            + (reason.isEmpty() ? "" : " (" + reason + ")") + ": sent by " + x.label() + " instead."));
                }
                return null;
            }
            if (err == null) err = e;
        }
        return err != null ? err : picked != null && !picked.why().isEmpty() ? picked.why() : "no shipping method can reach the customer in time";
    }
}
