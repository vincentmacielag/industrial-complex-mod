/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

import net.indcomplex.business.BizData;
import net.indcomplex.company.CompanyTypes;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.economy.Money;
import net.indcomplex.garrison.GarrisonData;
import net.indcomplex.garrison.GuardSites;
import net.indcomplex.garrison.Tier;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.Row;
import net.indcomplex.hq.my.Line;
import net.indcomplex.manage.Crew;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

final class BaseLine implements Line {
    @Override public String id() { return "base"; }
    @Override public String label() { return "Bases"; }
    @Override public boolean on() { return MilBase.on(); }

    /** A security company, or a player who has somebody at a post or bought a weapon for a spot. */
    @Override public boolean runs(ServerPlayer p, String account) {
        MinecraftServer s = p.server;
        String biz = Crew.bizId(account);
        if (!biz.isEmpty()) return MilCompany.TYPE.equals(CompanyTypes.typeOf(s, biz));
        BaseData d = BaseData.get(s);
        UUID me = p.getUUID();
        for (BaseData.Post x : d.posts.values()) if (me.equals(x.owner)) return true;
        for (BaseData.Mount x : d.mounts.values()) if (me.equals(x.owner)) return true;
        return false;
    }
    /** Whose people belong to this account: the player, or the company's owners and partners. */
    private static Set<UUID> bosses(MinecraftServer s, String account) {
        Set<UUID> out = new HashSet<>();
        UUID one = Crew.person(account);
        if (one != null) { out.add(one); return out; }
        BizData.Biz b = BizData.get(s).biz.get(Crew.bizId(account));
        if (b != null) for (UUID u : b.members.keySet()) if (b.role(u) >= BizData.PARTNER) out.add(u);
        return out;
    }

    private static Row row(String key, String title, String detail, String alert, List<Action> a) { return new Row("", key, title, detail, alert, a); }
    private static Action button(String id, String label, String key, String value, boolean sure) {
        CompoundTag t = new CompoundTag();
        t.putString(key, value);
        return new Action(id, label, t, sure);
    }
    /** Where a post or weapon is, in words, from its key. */
    static String where(String key, BlockPos at) {
        String b = BaseSpot.buildingOf(key), what = b.startsWith("b:") && b.contains("@") ? b.substring(2, b.indexOf('@')) : "";
        Catalogue.Piece p = Catalogue.piece(what);
        return (p != null ? p.label() : "Defenses") + " at " + at.getX() + ", " + at.getZ();
    }

    @Override public List<Row> rows(ServerPlayer p, String account, Page page) {
        List<Row> out = new ArrayList<>();
        MinecraftServer s = p.server;
        int rank = Crew.role(s, account, p.getUUID());
        if (rank < 0) return out;
        String biz = Crew.bizId(account);
        BaseData d = BaseData.get(s);
        Set<UUID> bosses = bosses(s, account);
        switch (page) {
            case JOBS -> {
                if (biz.isEmpty()) return out;
                List<Contracts.Card> cards = Contracts.cards(p, biz);
                for (Contracts.Card c : cards) out.add(row("c:" + c.id(), c.title(), c.detail(), "", switch (c.state()) {
                    case "offer" -> List.of(button("accept", "Accept", "contract", c.id(), false));
                    case "running" -> List.of(button("drop", "Give up", "contract", c.id(), true));
                    default -> List.of();
                }).asGoing(c.state().equals("running")));
                if (cards.isEmpty()) out.add(row("none", "No contract offered", "Nations with a standing of 0 or more ask for guards. New ones come each game day.", "", List.of()));
            }
            case NEEDS -> {
                if (!biz.isEmpty()) for (Contracts.Card c : Contracts.cards(p, biz)) if (!c.alert().isEmpty()) out.add(row("short:" + c.id(), c.title(), c.detail(), c.alert(), sites(p)));
                // a running standby contract counts Trained and Elite only
                Tier kind = !biz.isEmpty() && !Contracts.standby(s, biz).isEmpty() ? Tier.TRAINED : Tier.ROOKIE;
                for (GuardSites.Site site : GuardSites.of(s, p.getUUID())) {
                    Posts.Quote q = Posts.quote(s, p.getUUID(), site, kind.ordinal());
                    if (q.posts() <= 0) continue;
                    List<Action> a = new ArrayList<>();
                    if (q.own() + q.hired() > 0) {
                        CompoundTag t = new CompoundTag();
                        t.putString("site", site.key()); t.putInt("tier", kind.ordinal()); t.putLong("price", q.hire());
                        a.add(new Action("fill", q.hired() == 0 ? "Post " + q.own() + " of your guards" : "Fill for " + Money.fmt(q.hire()) + " + " + Money.fmt(q.wage()) + " a day", t, true));
                    }
                    a.add(button("open", "Open base", "site", site.key(), false));
                    out.add(row("posts:" + site.key(), site.name() + ": " + q.posts() + (q.posts() == 1 ? " empty post" : " empty posts"),
                            q.own() + " of your free guards fit, " + q.hired() + " would be hired (" + kind.title + ")" + (q.noRoom() > 0 ? ", " + q.noRoom() + " stay empty: the site is full" : "") + ".", "", a));
                }
                for (var e : d.mounts.entrySet()) if (bosses.contains(e.getValue().owner) && e.getValue().state == BaseData.Mount.State.WAITING)
                    out.add(row("w:" + e.getKey(), e.getValue().weapon.label + " waits to be installed", where(e.getKey(), e.getValue().at) + ". "
                            + (e.getValue().why.isEmpty() ? "It is installed when you are near." : e.getValue().why), "", List.of(button("open", "Open base", "at", e.getValue().at.asLong() + "", false))));
            }
            case STAFF -> {
                GarrisonData g = GarrisonData.get(s.overworld());
                for (var e : g.roster.entrySet()) {
                    CompoundTag t = e.getValue();
                    if (!bosses.contains(t.getUUID("o"))) continue;
                    String key = d.postOf(e.getKey());
                    CrewRole role = CrewRole.of(t.getString("k"));
                    out.add(row("s:" + e.getKey(), t.getString("n") + (role != null ? ", " + role.label : t.getString("k").equals("runner") ? ", ammo runner" : ", guard"),
                            Money.fmt(t.getInt("w")) + " a day. " + (key != null ? "Post: " + where(key, d.posts.get(key).at) + "." : role != null ? "Control center crew." : "No fixed post."), "", List.of()));
                }
                int waiting = 0;
                for (GarrisonData.Ticket k : g.tickets) if (bosses.contains(k.owner)) waiting++;
                if (waiting > 0) out.add(row("tickets", waiting + (waiting == 1 ? " person is" : " people are") + " on the way", "New people and replacements report when their site is loaded.", "", List.of()));
                if (out.isEmpty()) out.add(row("nobody", "Nobody hired yet", "Open your base: every post has a button to hire a guard for it.", "", sites(p)));
            }
            case MONEY -> {
                int wages = 0;
                for (UUID u : bosses) wages += GarrisonData.get(s.overworld()).wagesPerDay(u);
                out.add(row("wages", "Wages: " + Money.fmt(wages) + " a day", "Guards, runners and control center crew. Each person is paid by whoever hired him.", "", List.of()));
                if (!biz.isEmpty()) out.add(row("earned", "Contracts earned " + Money.fmt(Contracts.earned(s, biz)), "Paid into the company's account.", "", List.of()));
                long spent = 0;
                for (BaseData.Mount m : d.mounts.values()) if (m.account.bizId().equals(biz) && (!biz.isEmpty() || bosses.contains(m.account.player()))) spent += m.paid + m.paidLoad;
                if (spent > 0) out.add(row("arms", "Weapons on spots: " + Money.fmt(spent), "What was paid for the mounted weapons and sentries you have now.", "", List.of()));
            }
        }
        if (rank < BizData.PARTNER) out.replaceAll(r -> r.withActions(List.of()));
        return out;
    }
    private static List<Action> sites(ServerPlayer p) {
        List<GuardSites.Site> all = GuardSites.of(p.server, p.getUUID());
        return all.isEmpty() ? List.of() : List.of(button("open", "Open base", "site", "", false));
    }

    @Override public Outcome act(ServerPlayer p, String account, String action, CompoundTag args) {
        if (Crew.role(p.server, account, p.getUUID()) < BizData.PARTNER) return Outcome.no("Only the owner or a partner can do that.");
        if (action.equals("drop")) return Contracts.drop(p, Crew.bizId(account), args.getString("contract"));
        if (!on()) return Outcome.no(MilBase.OFF);
        if (action.equals("accept")) return Contracts.accept(p, Crew.bizId(account), args.getString("contract"));
        List<GuardSites.Site> all = GuardSites.of(p.server, p.getUUID());
        GuardSites.Site site = null;
        for (GuardSites.Site x : all) if (args.contains("at") ? x.contains(BlockPos.of(at(args.getString("at")))) : x.key().equals(args.getString("site"))) site = x;
        if (site == null && !args.contains("at") && args.getString("site").isEmpty() && !all.isEmpty()) site = GuardSites.at(p.server, p.getUUID(), p.blockPosition()) != null
                ? GuardSites.at(p.server, p.getUUID(), p.blockPosition()) : all.get(0);
        if (site == null) return Outcome.no("That land is not yours any more.");
        if (action.equals("open")) { BaseNet.send(p, site, null, true); return Outcome.yes("Opening " + site.name() + "."); }
        if (action.equals("fill")) return Posts.act(p, site, "post.fill", args.copy());
        return Outcome.no("That button does nothing here.");
    }
    private static long at(String s) { try { return Long.parseLong(s); } catch (NumberFormatException e) { return 0; } }
}
