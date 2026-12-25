/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.group;

import net.indcomplex.business.BizData;
import net.indcomplex.business.BizData.Biz;
import net.indcomplex.business.Business;
import net.indcomplex.company.CompanyData;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Contracts;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.Row;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MakesIndex;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.ship.ShipCrateBE;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;

public final class GroupOrders {
    private GroupOrders() {}

    public static final int MAX_QTY = 640, MAX_OPEN = 20;

    /**
     * Cost of one, in dollars: the list price of the materials of the cheapest machine job, shared over what it makes.
     * No machine time, no margin. 0 = not machine made, or a material has no list price.
     */
    public static double unitCost(String item) {
        Item it = Prices.item(item);
        if (it == Items.AIR || MakesIndex.machinesFor(it).isEmpty()) return 0;
        double best = 0;
        for (Job j : Jobs.forPricing()) {
            if (j.output().get() != it || j.outCount() < 1) continue;
            double sum = 0;
            for (Job.Input in : j.inputs()) {
                long cheapest = 0;
                for (ItemStack alt : in.ingredient().getItems()) {
                    long price = Prices.base(Prices.idOf(alt.getItem()));
                    if (price > 0 && (cheapest == 0 || price < cheapest)) cheapest = price;
                }
                if (cheapest == 0) { sum = 0; break; }
                sum += (double) cheapest * in.count();
            }
            double each = sum / j.outCount();
            if (each > 0 && (best == 0 || each < best)) best = each;
        }
        return best;
    }

    public static long price(String item, int qty) {
        double u = unitCost(item);
        return u <= 0 ? 0 : Math.max(1, (long) Math.ceil(u * qty - 1e-9));
    }

    /** Why these two cannot trade at cost for this player, or null. */
    static String refusal(BizData bd, CompanyData cd, UUID u, String buyerId, String makerId) {
        Biz buyer = bd.biz.get(buyerId), maker = bd.biz.get(makerId);
        if (buyer == null || maker == null || buyer == maker) return "Pick two different companies of your group.";
        String g = GroupOps.groupOf(bd, cd, buyerId);
        if (g == null || !g.equals(GroupOps.groupOf(bd, cd, makerId))) return "Those two companies are not in the same group. Outside a group, trade at market price.";
        if (buyer.role(u) < BizData.OWNER || maker.role(u) < BizData.OWNER || bd.biz.get(g).role(u) < BizData.OWNER)
            return "Only someone who owns the parent company and both companies can order at cost.";
        for (Biz b : List.of(buyer, maker)) {
            var others = GroupOps.others(b, u);
            if (!others.isEmpty()) return b.name + " is shared with " + GroupOps.names(b, others) + ". Selling at cost would take from their share, so it trades at market price.";
        }
        return null;
    }

    public static String place(BizData bd, CompanyData cd, GroupData g, UUID u, String buyerId, String makerId, String item, int qty) {
        if (!GroupOps.on()) return GroupOps.OFF;
        String r = refusal(bd, cd, u, buyerId, makerId);
        if (r != null) return r;
        if (bd.biz.get(makerId).holding) return "A parent company makes nothing itself. Order from one of the companies under it.";
        if (qty < 1 || qty > MAX_QTY) return "Order 1 to " + MAX_QTY + " pieces.";
        long price = price(item, qty);
        if (price <= 0) return "Only machine-made items with priced materials can be ordered at cost.";
        if (g.deals.values().stream().filter(d -> d.by.equals(u)).count() >= MAX_OPEN) return "You have " + MAX_OPEN + " orders open. Finish or cancel one first.";
        GroupData.Deal d = new GroupData.Deal();
        d.id = g.nextId++; d.buyer = buyerId; d.maker = makerId; d.item = Prices.idOf(Prices.item(item)); d.qty = qty; d.by = u; d.price = price;
        g.deals.put(d.id, d);
        g.setDirty();
        return null;
    }

    private static boolean counts(ItemStack s, String item) { return !s.isEmpty() && Contracts.matches(s, item, -1); }

    public static int count(List<Container> from, String item) {
        int n = 0;
        for (Container c : from) for (int i = 0; i < c.getContainerSize(); i++) if (counts(c.getItem(i), item)) n += c.getItem(i).getCount();
        return n;
    }

    /**
     * The one step that pays. Everything is checked first; then goods and money change together on the server thread, so
     * a save (and so a crash) holds either both or neither. null = done.
     */
    public static String handOver(BizData bd, CompanyData cd, GroupData g, UUID u, int id, List<Container> from, long day) {
        if (!GroupOps.on()) return GroupOps.OFF;
        GroupData.Deal d = g.deals.get(id);
        if (d == null) return "That order is gone.";
        if (d.paid) return "That order was already handed over.";
        if (!u.equals(d.by)) return "Only the one who placed the order can hand it over.";
        String r = refusal(bd, cd, u, d.buyer, d.maker);
        if (r != null) return r;
        Biz buyer = bd.biz.get(d.buyer), maker = bd.biz.get(d.maker);
        if (buyer.balance < d.price) return buyer.name + " needs " + Money.fmt(d.price) + " and has " + Money.fmt(buyer.balance) + ". Nothing was taken.";
        int have = count(from, d.item);
        if (have < d.qty) return "There are " + have + " of " + d.qty + " " + Prices.nice(d.item) + " in your inventory and shipping crate. Nothing was taken.";
        int left = d.qty;
        for (Container c : from) {
            for (int i = 0; i < c.getContainerSize() && left > 0; i++) {
                if (!counts(c.getItem(i), d.item)) continue;
                ItemStack took = c.removeItem(i, Math.min(left, c.getItem(i).getCount()));
                left -= took.getCount();
                if (!took.isEmpty()) d.held.add(took);
            }
            c.setChanged();
        }
        // Booked like a money move (profit leaves first), so the maker earns nothing by it: no payout or tax from a sale that was none.
        long profit = Math.max(0, buyer.balance - buyer.startTotal);
        buyer.startTotal = Math.max(0, buyer.startTotal - Math.max(0, d.price - profit));
        maker.startTotal += d.price;
        buyer.balance -= d.price; maker.balance += d.price;
        buyer.book(day, "transfers", -d.price); maker.book(day, "transfers", d.price);
        String what = d.qty + "x " + Prices.nice(d.item);
        buyer.note("D" + day + "  Paid " + Money.fmt(d.price) + " to " + maker.name + " for " + what + " (at cost)");
        maker.note("D" + day + "  " + what + " handed to " + buyer.name + " for " + Money.fmt(d.price) + " (at cost)");
        d.paid = true;
        bd.setDirty(); g.setDirty();
        return null;
    }

    /** Give the paid goods out. give returns what did not fit, which stays in the order. Returns how many were given. */
    public static int collect(GroupData g, UUID u, int id, UnaryOperator<ItemStack> give) {
        GroupData.Deal d = g.deals.get(id);
        if (d == null || !d.paid || !u.equals(d.by)) return 0;
        int given = 0;
        for (int i = d.held.size() - 1; i >= 0; i--) {
            ItemStack s = d.held.get(i);
            int before = s.getCount();
            ItemStack rest = give.apply(s.copy());
            given += before - rest.getCount();
            if (rest.isEmpty()) d.held.remove(i); else d.held.set(i, rest);
        }
        if (d.held.isEmpty()) g.deals.remove(id);
        g.setDirty();
        return given;
    }

    public static String cancel(BizData bd, GroupData g, UUID u, int id) {
        GroupData.Deal d = g.deals.get(id);
        if (d == null) return "That order is gone.";
        if (d.paid) return "It is already paid. Collect the goods instead.";
        Biz buyer = bd.biz.get(d.buyer);
        if (!u.equals(d.by) && (buyer == null || buyer.role(u) < BizData.OWNER)) return "That order is not yours.";
        g.deals.remove(id);
        g.setDirty();
        return null;
    }

    // ------------------------------------------------------------------ for the player

    private static ShipCrateBE crate(ServerPlayer p, GroupData.Deal d) {
        OrderManager om = OrderManager.get(p.server);
        Order o = d.robotOrder == 0 ? null : om.order(d.robotOrder);
        BlockPos at = o != null && o.owner.equals(p.getUUID()) ? om.target(o) : null;
        if (at == null) at = om.settings(p.getUUID()).crate;
        var lv = p.server.overworld();
        if (at == null || !ChunkGate.has(lv, at) || !(lv.getBlockEntity(at) instanceof ShipCrateBE c)) return null;
        return c.owner != null && Business.canUse(p, c.owner) ? c : null;
    }

    static void rows(ServerPlayer p, BizData bd, CompanyData cd, GroupData g, List<Row> out) {
        UUID u = p.getUUID();
        for (GroupData.Deal d : g.deals.values()) {
            Biz buyer = bd.biz.get(d.buyer), maker = bd.biz.get(d.maker);
            boolean mine = u.equals(d.by);
            if (!mine && (buyer == null || buyer.role(u) < BizData.OWNER)) continue;
            CompoundTag a = new CompoundTag();
            a.putInt("deal", d.id);
            String title = "Order " + d.id + ": " + d.qty + " x " + Prices.nice(d.item);
            String who = (buyer == null ? "A closed company" : buyer.name) + " from " + (maker == null ? "a closed company" : maker.name) + ", " + Money.fmt(d.price) + " at cost. ";
            List<Action> acts = new ArrayList<>();
            String detail, alert = "";
            if (d.paid) {
                detail = who + "Paid. " + d.held.stream().mapToInt(ItemStack::getCount).sum() + " pieces wait to be collected.";
                if (mine) acts.add(new Action("collect", "Collect", a, false));
            } else {
                detail = who + "Not paid yet. Make the goods, have them in your inventory or shipping crate, then hand over.";
                if (buyer != null && buyer.balance < d.price) alert = buyer.name + " does not have enough money for order " + d.id + ".";
                if (mine) {
                    acts.add(new Action("handover", "Hand over and pay", a, true));
                    Order o = d.robotOrder == 0 ? null : OrderManager.get(p.server).order(d.robotOrder);
                    if (o != null && o.owner.equals(u) && !o.state.over()) detail += " Your robots are on it" + (o.note.isEmpty() ? "." : ": " + o.note);
                    else acts.add(new Action("robots", "Robots make it", a, false));
                }
                acts.add(new Action("cancel", "Cancel", a, true));
            }
            out.add(new Row("group", "d:" + d.id, title, detail, alert, acts));
        }
    }

    static CompoundTag find(ServerPlayer p, CompoundTag req) {
        String q = req.getString("q").trim().toLowerCase(java.util.Locale.ROOT);
        ListTag l = new ListTag();
        if (q.length() >= 2 && q.length() <= 32) {
            Map<Item, Boolean> seen = new LinkedHashMap<>();
            for (Job j : Jobs.forPricing()) {
                Item it = j.output().get();
                if (seen.put(it, true) != null) continue;
                String id = Prices.idOf(it), name = Prices.nice(id);
                if (!name.toLowerCase(java.util.Locale.ROOT).contains(q)) continue;
                double unit = unitCost(id);
                if (unit <= 0) continue;
                CompoundTag c = new CompoundTag();
                c.putString("id", id); c.putString("name", name); c.putDouble("unit", unit);
                l.add(c);
                if (l.size() >= 5) break;
            }
        }
        CompoundTag t = new CompoundTag();
        t.put("items", l);
        return t;
    }

    static Outcome perform(ServerPlayer p, String action, CompoundTag a) {
        BizData bd = BizData.get(p.server); CompanyData cd = CompanyData.get(p.server); GroupData g = GroupData.get(p.server);
        UUID u = p.getUUID();
        int id = a.getInt("deal");
        GroupData.Deal d = g.deals.get(id);
        switch (action) {
            case "order" -> {
                int qty = (int) Math.min(Integer.MAX_VALUE, Math.max(0, a.getLong("qty")));
                String r = place(bd, cd, g, u, a.getString("buyer"), a.getString("maker"), a.getString("item"), qty);
                if (r != null) return Outcome.no(r);
                return Outcome.yes("Ordered at " + Money.fmt(price(a.getString("item"), qty)) + ". Nothing is paid until you hand it over.");
            }
            case "handover" -> {
                if (d == null) return Outcome.no("That order is gone.");
                List<Container> from = new ArrayList<>();
                from.add(p.getInventory());
                ShipCrateBE c = crate(p, d);
                if (c != null) from.add(c);
                String r = handOver(bd, cd, g, u, id, from, Bank.day(p.server));
                if (r != null) return Outcome.no(r);
                p.getInventory().setChanged();
                return Outcome.yes("Handed over and paid. Press Collect to take the goods.");
            }
            case "robots" -> {
                if (d == null || d.paid || !u.equals(d.by)) return Outcome.no("That order is not open for you.");
                OrderManager om = OrderManager.get(p.server);
                Order old = d.robotOrder == 0 ? null : om.order(d.robotOrder);
                if (old != null && old.owner.equals(u) && !old.state.over()) return Outcome.no("Your robots are already on it.");
                Order o = om.create(u, Order.MANUAL, -1, d.item, d.qty);
                if (o == null) return Outcome.no("Your robots cannot make this yet. Make it on a machine yourself, or set up a tending robot first.");
                d.robotOrder = o.id; g.setDirty();
                return Outcome.yes("Your robots will put it in the shipping crate. Then press Hand over.");
            }
            case "collect" -> {
                var inv = p.getInventory();
                int n = collect(g, u, id, s -> { if (inv.getFreeSlot() >= 0 || inv.getSlotWithRemainingSpace(s) >= 0) inv.add(s); return s; });
                if (n == 0) return Outcome.no("Nothing was collected. Make room in your inventory.");
                return Outcome.yes(n + " pieces collected." + (g.deals.containsKey(id) ? " The rest waits: make room and press Collect again." : ""));
            }
            case "cancel" -> {
                String r = cancel(bd, g, u, id);
                return r != null ? Outcome.no(r) : Outcome.yes("Order cancelled. Nothing was paid. A robot order for it, if any, stays in your order list.");
            }
            default -> { return Outcome.no("That button does nothing any more. Open the screen again."); }
        }
    }
}
