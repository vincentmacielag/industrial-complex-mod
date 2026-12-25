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
import net.indcomplex.campus.Campus;
import net.indcomplex.company.CompanyData;
import net.indcomplex.company.CompanyTypes;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Money;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Hq;
import net.indcomplex.hq.HqBlocks;
import net.indcomplex.hq.Row;
import net.indcomplex.hq.Tab;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class GroupView {
    private GroupView() {}

    private static CompoundTag args(String... kv) {
        CompoundTag t = new CompoundTag();
        for (int i = 0; i + 1 < kv.length; i += 2) t.putString(kv[i], kv[i + 1]);
        return t;
    }
    private static Action act(String id, String label, String... kv) { return new Action(id, label, args(kv), false); }
    private static Action sure(String id, String label, String... kv) { return new Action(id, label, args(kv), true); }
    private static Row row(String key, String title, String detail, String alert, List<Action> a) { return new Row("group", key, title, detail, alert, a); }

    /** Why something of this company stands still; empty when nothing does. */
    static List<String> stopped(ServerPlayer p, BizData bd, GroupData g, Biz b, Set<Integer> listed) {
        List<String> out = new ArrayList<>();
        PropertyData land = PropertyData.get(p.server.overworld());
        for (var o : Campus.ordersFor(p)) {
            if (!o.open() || o.waiting.isEmpty()) continue;
            List<Claim> claims = new ArrayList<>(land.deeds);
            claims.addAll(land.exts); claims.addAll(land.lots.values());
            for (Claim c : claims) if (c.kind == o.claimKind && c.id == o.claimId && b.id.equals(c.biz)) { out.add("Building order " + o.id + ": " + o.waiting); listed.add(o.id); break; }
        }
        for (var d : g.deals.values())
            if (!d.paid && d.buyer.equals(b.id) && b.balance < d.price) out.add("Order " + d.id + " cannot be handed over: " + Money.fmt(d.price - b.balance) + " is missing.");
        return out;
    }

    private static Row company(ServerPlayer p, BizData bd, CompanyData cd, GroupData g, Biz b, Biz parent, Set<Integer> listed) {
        UUID u = p.getUUID();
        if (b.role(u) < 0) {   // an owner of the parent who is not in this company sees only that it belongs to the group
            List<Action> only = parent != null && parent.role(u) >= BizData.OWNER ? List.of(sure("leave", "Take out", "biz", b.id)) : List.of();
            return row("c:" + b.id, b.name, "Under this parent company. You are not a member of it, so its figures are not shown.", "", only);
        }
        long day = Bank.day(p.server);
        long today = b.todayDay == day ? b.today : 0;
        long typeOrders = cd.orders.getOrDefault(b.id, List.of()).stream().filter(o -> !o.done).count();
        long deals = g.deals.values().stream().filter(d -> d.buyer.equals(b.id) || d.maker.equals(b.id)).count();
        int hired = (int) b.members.values().stream().filter(r -> r == BizData.EMPLOYEE).count();
        List<String> still = stopped(p, bd, g, b, listed);
        List<UUID> others = GroupOps.others(b, u);
        String detail = (b.holding ? "" : CompanyTypes.byId(cd.type(b.id)).label() + ". ")
                + "Money " + Money.fmt(b.balance) + ". Today " + (today >= 0 ? "+" : "-") + Money.fmt(Math.abs(today))
                + ". Open orders: " + (typeOrders + deals) + ". Members: " + b.members.size() + (hired > 0 ? " (" + hired + " employees)" : "") + "."
                + (others.isEmpty() ? "" : " Shared with " + GroupOps.names(b, others) + ".");
        List<Action> a = new ArrayList<>();
        if (b.role(u) >= 0) a.add(act("openbiz", "Open", "biz", b.id));
        if (b.role(u) >= BizData.OWNER && parent != null && parent.role(u) >= BizData.OWNER) {
            a.add(act("form:money", "Send money", "from", b.id));
            a.add(act("form:order", "Order goods", "buyer", b.id));
        }
        if (!b.holding && parent != null && (b.role(u) >= BizData.OWNER || parent.role(u) >= BizData.OWNER)) a.add(sure("leave", "Take out", "biz", b.id));
        return row("c:" + b.id, (b.holding ? "PARENT: " : "") + b.name, detail, String.join(" ", still), a);
    }

    /** The building order a row of the Sites tab belongs to ("site3" or "site3.1"), else -1. */
    private static int siteOrder(String key) {
        if (!key.matches("site[0-9]{1,9}([.][0-9]+)?")) return -1;
        int dot = key.indexOf('.');
        return Integer.parseInt(key.substring(4, dot < 0 ? key.length() : dot));
    }

    static boolean atWork(ServerPlayer p) {
        try {
            if ((Boolean) Class.forName("net.indcomplex.tech.OfficeLinks").getMethod("atComputer", ServerPlayer.class).invoke(null, p)) return true;
        } catch (ReflectiveOperationException e) {
            // no office computers in this build
        }
        if (p.isSpectator()) return false;
        BlockPos me = p.blockPosition();
        for (BlockPos at : BlockPos.betweenClosed(me.offset(-DESK, -DESK, -DESK), me.offset(DESK, DESK, DESK)))
            if (at.distToCenterSqr(p.getX(), p.getY(), p.getZ()) <= DESK * DESK && ChunkGate.has(p.level(), at)
                    && p.level().getBlockState(at).is(HqBlocks.DESK.get())) return true;
        return false;
    }
    private static final int DESK = 8;

    /** forHq = the headquarters tab: no forms there, one button opens the screen of its own. */
    public static List<Row> rows(ServerPlayer p, boolean forHq) {
        BizData bd = BizData.get(p.server); CompanyData cd = CompanyData.get(p.server); GroupData g = GroupData.get(p.server);
        UUID u = p.getUUID();
        List<Row> out = new ArrayList<>();
        Biz mine = GroupOps.holdingOf(bd, u);
        if (forHq) out.add(row("screen", "Parent company", "All your companies on one screen: money, orders between them, what stands still.", "",
                List.of(act("screen", "Open the parent company screen"))));

        // questions waiting for this player's yes
        for (var e : g.requests.entrySet()) {
            Biz b = bd.biz.get(e.getKey()), parent = bd.biz.get(e.getValue());
            if (b == null || parent == null || !GroupOps.others(b, null).contains(u) || u.toString().equals(g.askers.get(b.id))
                    || b.members.keySet().stream().noneMatch(x -> b.role(x) >= BizData.OWNER && parent.role(x) >= BizData.OWNER)   // sold meanwhile
                    || !GroupOps.waitingFor(bd, g, b.id, parent.id, null).contains(u)) continue;
            out.add(row("ask:" + b.id, "Question about " + b.name, "Its owner wants to put it under the parent company " + parent.name
                    + ". Your share and rights in " + b.name + " stay as they are, and money can then only leave it to the group as a payout by shares.",
                    "Waiting for your yes or no on " + b.name + ".", List.of(sure("yes", "Yes", "biz", b.id, "parent", parent.id), act("no", "No", "biz", b.id, "parent", parent.id))));
        }

        List<Biz> shown = new ArrayList<>();
        Set<Integer> listed = new HashSet<>();   // building orders already shown on a company's card
        for (Biz b : bd.biz.values()) if (b.holding && b.role(u) >= 0) {
            out.add(company(p, bd, cd, g, b, b, listed));
            shown.add(b);
            for (Biz d : GroupOps.daughters(bd, cd, b.id)) if (b.role(u) >= BizData.OWNER) { out.add(company(p, bd, cd, g, d, b, listed)); shown.add(d); }
        }
        for (Biz b : bd.of(u)) {
            if (b.holding || shown.contains(b)) continue;
            Biz parent = GroupOps.parentOf(bd, cd, b.id);
            List<Action> a = new ArrayList<>();
            a.add(act("openbiz", "Open", "biz", b.id));
            String detail;
            if (parent != null) {
                detail = "Under the parent company " + parent.name + ".";
                if (b.role(u) >= BizData.OWNER) a.add(sure("leave", "Take out", "biz", b.id));
            } else {
                detail = "Money " + Money.fmt(b.balance) + ". Not under a parent company.";
                if (mine != null && b.role(u) >= BizData.OWNER) a.add(sure("join", "Put under " + mine.name, "biz", b.id));
            }
            out.add(row("c:" + b.id, b.name, detail, "", a));
        }
        if (mine == null) out.add(row("found", "Found a parent company", "It owns your companies: move money between them and order goods from each other at cost. Costs "
                + Money.fmt(GroupOps.FOUND_FEE) + " from your own money (you have " + Money.fmt(EconData.get(p.server).balance(u)) + ") and needs "
                + GroupOps.NEEDS_COMPANIES + " companies that you own.", "", GroupOps.on() ? List.of(act("form:found", "Found it")) : List.of()));

        GroupOrders.rows(p, bd, cd, g, out);

        if (!forHq) {
            // machines, robots, workers and power belong to people, not to one company: show what stands still of those
            int n = 0;
            boolean at = atWork(p);
            for (Tab t : Hq.tabs()) {
                if (t == Tab.ATTENTION || t == Tab.GROUP) continue;
                for (Row r : Hq.rows(p, t)) {
                    if (r.alert().isEmpty() || listed.contains(siteOrder(r.key())) || n >= 30) continue;
                    n++;
                    List<Action> a = new ArrayList<>();
                    for (Action x : r.actions()) if (!x.confirm() && a.size() < 2 && (at || x.id().startsWith("client:"))) {
                        CompoundTag wrap = new CompoundTag();
                        wrap.putString("provider", r.provider()); wrap.putString("do", x.id()); wrap.put("args", x.args());
                        a.add(x.id().startsWith("client:") ? x : new Action("hq", x.label(), wrap, false));
                    }
                    boolean hidden = !at && r.actions().stream().anyMatch(x -> !x.confirm() && !x.id().startsWith("client:"));
                    out.add(row("hq:" + r.key(), r.title(), "Yours, not tied to one company."
                            + (hidden ? " To act on it, go to your headquarters desk or an office computer." : ""), r.alert(), a));
                }
            }
        }
        return out;
    }
}
