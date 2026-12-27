/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.war;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.factions.FactionData;
import net.indcomplex.factions.Nation;
import net.indcomplex.factions.Policy;
import net.indcomplex.factions.Sides;
import net.indcomplex.factions.Soldier;
import net.indcomplex.military.MilData;
import net.indcomplex.naval.WarShip;
import net.indcomplex.property.Claim;
import net.indcomplex.rules.Rules;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

import java.util.*;

public final class Campaign {
    private Campaign() {}

    static final int MIN = Threat.MINUTE;
    static final int WARN_MIN = 20, ULTI_MIN = 30, QUIET_MIN = 120, ALLY_MIN = 60, OFFER_MIN = 30, STRIKES = 3;
    static final int BASE_KILLS = 8, FAIR = -39;
    private static final Random RNG = new Random();
    /** Set by a check to skip the dice. */
    static Boolean dice;

    // ------------------------------------------------------------------ switches and the two conditions
    /** The new rules for countries. Crime gangs keep war/Threat's own rules. */
    static boolean on() { return Lanes.on(Sides.LANE) && Threat.lane(); }
    static boolean attacks() { return on() && Threat.attacksOn() && WarConfig.countryAttacks(); }
    static boolean country(String source) { return Nation.get(source) != null; }
    static String name(String n) { return n.isEmpty() ? "" : Nation.shortName(n); }

    static ThreatData.P threat(ServerPlayer p) { return ThreatData.get(p.server).of(p.getUUID()); }
    static WarData.P data(ServerPlayer p) { return WarData.get(p.server).of(p.getUUID()); }
    static Camp camp(ServerPlayer p) { return data(p).camp; }
    private static void dirty(ServerPlayer p) { WarData.get(p.server).setDirty(); ThreatData.get(p.server).setDirty(); }

    /** Points of guns, sentries and guards that work at this site now. Walls alone are no defence. */
    static int armed(ServerPlayer p, ThreatData.P t, Facilities.Facility f) {
        int sum = 0;
        for (long[] v : t.seen.getOrDefault(f.key(), Map.of()).values()) sum += (int) v[0];
        Facilities.Defence d = Facilities.recorded(p.server, f);
        return sum + d.devices() + d.guardPoints();
    }
    static boolean protectedPlace(ServerPlayer p, Facilities.Facility f) {
        var ow = p.server.overworld();
        for (Claim c : f.land()) for (int[] q : new int[][]{{c.x0, c.z0}, {c.x1, c.z1}, {(c.x0 + c.x1) / 2, (c.z0 + c.z1) / 2}})
            if (Hooks.protectedArea.is(ow, new BlockPos(q[0], ow.getSeaLevel(), q[1]))) return true;
        return false;
    }
    static String siteBlocked(ServerPlayer p, ThreatData.P t, Facilities.Facility f) {
        if (f.claim() == null || !p.getUUID().equals(f.owner())) return "not his own land";
        for (Claim c : f.land()) if (!p.getUUID().equals(c.owner)) return "not his own land";
        if (protectedPlace(p, f)) return "protected place";
        int a = armed(p, t, f);
        return a < WarConfig.minDefence() ? "defences " + a + " of " + WarConfig.minDefence() : "";
    }
    static List<Facilities.Facility> targets(ServerPlayer p, ThreatData.P t, boolean fresh) {
        List<Facilities.Facility> out = new ArrayList<>(Threat.sites(p, fresh));
        out.removeIf(f -> !siteBlocked(p, t, f).isEmpty());
        return out;
    }
    /** The two conditions, for the page and for every step. why = one sentence for the player. */
    record May(boolean ok, String why, long assets, int sites) {}
    static May may(ServerPlayer p, ThreatData.P t, boolean fresh) {
        if (!attacks()) return new May(false, "No. Attacks by countries are switched off on this server.", 0, 0);
        long a = Assets.of(p.server, p.getUUID()).total(), min = WarConfig.minAssets();
        int n = targets(p, t, fresh).size();
        String m = Money.fmt(a) + " of " + Money.fmt(min);
        if (Rules.isSpared(p)) return new May(false, "No. You are protected right now.", a, n);
        if (a < min) return new May(false, "No. You own too little (" + m + "). Countries leave small businesses alone.", a, n);
        if (n == 0) return new May(false, "No. None of your sites has working defences (" + WarConfig.minDefence() + " points of guns or guards).", a, n);
        return new May(true, "Yes, if one hates you enough. " + n + (n == 1 ? " defended site" : " defended sites") + " can be hit, one at a time, always after a warning.", a, n);
    }
    /** Own navy and air force. */
    static boolean fleet(ServerPlayer p) {
        return Assets.count(p.server, p.getUUID(), Assets.WARSHIP) >= WarConfig.warShips() && Assets.count(p.server, p.getUUID(), Assets.AIRCRAFT) >= WarConfig.warPlanes();
    }

    static String anger(ServerPlayer p, String nation) {
        if (!country(nation) || net.indcomplex.factions.Embassy.isCitizen(p, nation)) return null;
        int st = FactionData.get(p.server.overworld()).getStanding(p.getUUID(), nation);
        if (Sides.stage(p.server, p.getUUID(), nation) >= Sides.SANCTIONS) return "You arm their enemies";
        if (st <= -60) return "You are their enemy";
        return st <= -40 && Director.armedTheirEnemy(p, nation) ? "You arm the country they fight" : null;
    }

    // ------------------------------------------------------------------ the clock: once a second per online player, from war/Threat
    static void step(ServerPlayer p, ThreatData.P t, long session) {
        WarData.P d = data(p);
        Camp c = d.camp;
        long now = t.online;
        if (d.war != null && country(d.war.source) && on()) {   // a war from before this version
            d.truce.put(d.war.source, game(p) + 2L * Director.DAY); d.war = null; dirty(p);
            say(p, "Your old war is over. Countries now fight by new rules, see the War Room.", ChatFormatting.GOLD);
        }
        if (!attacks()) {
            Battles.stop(p.getUUID());
            if (c != null) { giveBack(p, c); cancel(p, t, c); d.camp = null; dirty(p); say(p, "Attacks by countries are switched off. " + name(c.enemy) + " leaves you alone.", ChatFormatting.GREEN); Director.sync(p, false); }
            return;
        }
        if (now % MIN == 0) pledges(p, d, t);
        c = d.camp;
        if (c == null) {
            long day = net.indcomplex.core.Days.of(p.server.overworld());
            if (now % MIN != 0 || now - session < Threat.AFTER_LOGIN || d.war != null || d.countryDay == day) return;
            boolean first = d.countryDay < 0;
            d.countryDay = day; dirty(p);
            if (!first) roll(p, t, d);
            return;
        }
        if (c.war()) { war(p, t, d, c, now, session); return; }
        if (now % Threat.STEP != 0) return;
        if (now % MIN == 0 && c.stage != Camp.STRIKES && !may(p, t, true).ok()) { end(p, d, c, 3, "They no longer see you as a target."); return; }
        if (c.stage == Camp.WARNED && now >= c.until) ultimatum(p, t, c);
        else if (c.stage == Camp.ULTIMATUM) {
            if (now >= c.until) refused(p, t, d, c);
            else if (c.until - now == 5 * MIN || c.until - now == MIN) say(p, name(c.enemy) + " waits " + (c.until - now) / MIN + " more min for your answer (War Room).", ChatFormatting.RED);
        } else if (c.stage == Camp.STRIKES && now % MIN == 0) {
            if (c.held >= 2 || c.held + c.lost >= STRIKES) { end(p, d, c, 7, c.held > c.lost ? "You beat them off." : "They have made their point."); return; }
            if (now - c.lastFight >= QUIET_MIN * (long) MIN) { end(p, d, c, 3, "They lost interest."); return; }
            strike(p, t, d, c, now, session);
        }
    }

    /** Once a game day: does one of the angry countries start something? */
    static void roll(ServerPlayer p, ThreatData.P t, WarData.P d) {
        if (!may(p, t, true).ok()) return;
        List<String> all = new ArrayList<>();
        for (Nation n : Nation.list()) if (d.truce.getOrDefault(n.id(), 0L) <= game(p) && anger(p, n.id()) != null) all.add(n.id());
        Collections.shuffle(all, RNG);
        for (String n : all) {
            int chance = 8 + Policy.of(n).aggression() / 4 + 6 * Math.max(0, Sides.stage(p.server, p.getUUID(), n) - 2);
            if (dice != null ? dice : RNG.nextInt(100) < chance) { begin(p, t, d, n, anger(p, n)); return; }
        }
    }
    static void begin(ServerPlayer p, ThreatData.P t, WarData.P d, String nation, String why) {
        Camp c = new Camp();
        c.enemy = nation; c.why = why == null ? "" : why; c.since = t.online; c.until = t.online + WARN_MIN * (long) MIN; c.lastFight = t.online;
        d.camp = c; dirty(p);
        Director.title(p, "WARNING", Nation.get(nation).name());
        say(p, Nation.get(nation).name() + " warns you: " + c.why.toLowerCase(Locale.ROOT) + ". In " + WARN_MIN + " min they will name their terms. Settle it now in the War Room or make up with them (Nations, Sides).", ChatFormatting.RED);
        Director.sync(p, false);
    }
    static long price(ServerPlayer p, Camp c) {
        long a = Math.max(100_000, Math.min(1_000_000, Assets.of(p.server, p.getUUID()).total() / 100));
        return Math.round((c != null && c.stage == Camp.STRIKES ? a * 1.5 : c != null && c.stage == Camp.WARNED ? a * 0.5 : a) / 1000.0) * 1000;
    }
    private static void ultimatum(ServerPlayer p, ThreatData.P t, Camp c) {
        c.stage = Camp.ULTIMATUM; c.until = t.online + ULTI_MIN * (long) MIN; c.demand = price(p, c); dirty(p);
        Director.title(p, "ULTIMATUM", name(c.enemy) + " gives you " + ULTI_MIN + " min");
        say(p, name(c.enemy) + " demands one of these within " + ULTI_MIN + " min: stop arming their enemies, pay " + Money.fmt(c.demand) + ", or stay out of their country. Answer in the War Room. Otherwise they strike.", ChatFormatting.RED);
        Director.sync(p, false);
    }
    private static void refused(ServerPlayer p, ThreatData.P t, WarData.P d, Camp c) {
        if (WarConfig.wars() && fleet(p) && (dice != null ? dice : RNG.nextInt(100) < Policy.of(c.enemy).aggression() / 2)) { startWar(p, t, d, c, false); return; }
        c.stage = Camp.STRIKES; c.demand = price(p, c); c.lastFight = t.online; c.next = t.online + 5L * MIN; dirty(p);
        Director.title(p, "NO DEAL", name(c.enemy) + " will strike");
        say(p, name(c.enemy) + " got no answer. Expect up to " + STRIKES + " strikes, one site at a time, each with a warning. Beat off two and they stop. You can still settle.", ChatFormatting.RED);
        Director.sync(p, false);
    }

    /** One strike if everything allows it right now; the warning itself is war/Threat's. */
    static boolean strike(ServerPlayer p, ThreatData.P t, WarData.P d, Camp c, long now, long session) {
        if (now < c.next || t.coming != null || d.war != null || Director.raid(p.getUUID()) != null || Battles.of(p.getUUID()) != null) return false;
        if (now - session < Threat.AFTER_LOGIN || d.lastAttack >= 0 && now - d.lastAttack < WarConfig.attackGapMinutes() * (long) MIN) return false;
        May m = may(p, t, true);
        List<Facilities.Facility> all = m.ok() ? targets(p, t, false) : List.of();
        if (all.isEmpty()) return false;
        Facilities.Facility f = all.get(RNG.nextInt(all.size()));
        d.lastAttack = now;
        Threat.warn(p, ThreatData.get(p.server), t, c.enemy, f, WarConfig.threatWarningSeconds(), false);
        return true;
    }
    /** Sized to what defends the site: the first ones a good defence beats alone, later ones need the owner there. */
    static int strength(ServerPlayer p, ThreatData.P t, Facilities.Facility f, String source) {
        Camp c = camp(p);
        int def = Threat.defence(p, t, f, source), n = c == null ? 0 : c.held + c.lost;
        double k = c != null && c.war() ? 0.9 + 0.05 * Math.min(6, n) + (c.ally.isEmpty() ? 0 : 0.15) : 0.8 + 0.18 * Math.min(2, n);
        int cap = c != null && c.war() ? 96 : 48;
        return Math.max(4, (int) Math.round(Math.min(cap, def * k) * (WarConfig.threatStrength() <= 1 ? 0.7 : WarConfig.threatStrength() == 2 ? 1 : 1.2)));
    }
    static String callOff(ServerPlayer p, ThreatData.P t, ThreatData.Coming c, Facilities.Facility f) {
        if (!country(c.source) || c.test) return "";
        May m = may(p, t, true);
        String s = siteBlocked(p, t, f);
        return !m.ok() ? m.why() : s.isEmpty() ? "" : "The site is no target any more (" + s + ").";
    }
    /** A strike is over: war/Threat calls this for held and lost ones. */
    static void siteResult(ServerPlayer p, String source, boolean held, Facilities.Facility f) {
        Camp c = camp(p);
        if (c == null || !c.enemy.equals(source)) return;
        long now = threat(p).online;
        if (held) c.held++; else c.lost++;
        c.lastFight = now; c.next = now + WarConfig.attackGapMinutes() * (long) MIN; c.paused = 0;
        data(p).lastAttack = now;
        String at = f == null ? "a site" : "your " + f.type().words + " at " + f.centreX() + ", " + f.centreZ();
        c.note((held ? "Held: " : "Hit: ") + at);
        if (c.war()) { score(p, c, held ? 10 : -10, held ? "strike beaten off" : "site knocked out"); if (held) { int n = 1 + RNG.nextInt(3); c.prisoners += n; c.note(n + " prisoners taken"); } }
        dirty(p);
    }

    // ------------------------------------------------------------------ settling it
    static long game(ServerPlayer p) { return p.server.overworld().getGameTime(); }
    private static void lift(ServerPlayer p, String nation, int to, String why) {
        int st = FactionData.get(p.server.overworld()).getStanding(p.getUUID(), nation);
        if (st < to) Sides.stand(p.server, p.getUUID(), nation, to - st, why);
    }
    /** What is on the way or fighting goes home; damage of a fight that did not end is undone. */
    private static void cancel(ServerPlayer p, ThreatData.P t, Camp c) {
        Raid r = Director.raid(p.getUUID());
        if (r != null && r.source.equals(c.enemy)) Director.abort(r, p.server);
        if (t.coming != null && t.coming.source.equals(c.enemy)) Threat.done(p, t);
        Battles.stop(p.getUUID());
    }
    private static void end(ServerPlayer p, WarData.P d, Camp c, int days, String why) {
        cancel(p, threat(p), c);
        d.camp = null;
        d.truce.put(c.enemy, game(p) + (long) days * Director.DAY);
        if (!c.ally.isEmpty()) d.truce.put(c.ally, game(p) + (long) days * Director.DAY);
        d.proposals.removeIf(q -> q.source().equals(c.enemy));
        Director.history(d, (c.war() ? "War with " : "Quarrel with ") + name(c.enemy) + " over: " + why);
        say(p, why + " " + name(c.enemy) + " leaves you alone for " + days + " days.", ChatFormatting.GREEN);
        dirty(p); Director.sync(p, false);
    }
    /** Pay what they demand. "" = done. */
    static String pay(ServerPlayer p, String nation) {
        if (!on()) return "Switched off on this server.";
        WarData.P d = data(p); Camp c = d.camp;
        if (c == null || !c.enemy.equals(nation)) return "They demand nothing from you. Make up with them in Nations, Sides.";
        if (c.war()) return "This is a war. Offer them a treaty.";
        long cost = price(p, c);
        if (!Bank.charge(p, cost, "Settled with " + name(nation))) return "That costs " + Money.fmt(cost) + ". You can't afford it.";
        lift(p, nation, -35, "Paid their demand");
        end(p, d, c, 7, "You paid " + Money.fmt(cost) + ".");
        return "";
    }
    static final int STOP_DAYS = 5, LEAVE_DAYS = 3;
    static String promise(ServerPlayer p, boolean leave) {
        if (!on()) return "Switched off on this server.";
        WarData.P d = data(p); Camp c = d.camp;
        if (c == null) return "Nobody demands anything from you.";
        if (c.war()) return "This is a war. Offer them a treaty.";
        long day = net.indcomplex.core.Days.of(p.server.overworld());
        int n = leave ? LEAVE_DAYS : STOP_DAYS;
        if (leave && inside(p, c.enemy)) return "You are in " + name(c.enemy) + ". Leave first, then promise.";
        (leave ? d.leave : d.pledge).put(c.enemy, day + n);
        end(p, d, c, n, leave ? "You promised to stay out of " + name(c.enemy) + "." : "You promised to sell no arms to their enemies.");
        return "";
    }
    private static boolean inside(ServerPlayer p, String nation) { return p.serverLevel() == p.server.overworld() && nation.equals(Hooks.nationAt.at(p.serverLevel(), p.blockPosition())); }

    private static void pledges(ServerPlayer p, WarData.P d, ThreatData.P t) {
        if (d.pledge.isEmpty() && d.leave.isEmpty()) return;
        long day = net.indcomplex.core.Days.of(p.server.overworld());
        if (d.pledge.values().removeIf(x -> x <= day) | d.leave.values().removeIf(x -> x <= day)) dirty(p);
        for (String n : List.copyOf(d.leave.keySet())) if (inside(p, n)) {
            if (d.warned.add(n)) say(p, "You promised to stay out of " + name(n) + ". Leave within a minute.", ChatFormatting.RED);
            else { d.warned.remove(n); broken(p, t, d, n); }
        } else d.warned.remove(n);
    }
    private static void broken(ServerPlayer p, ThreatData.P t, WarData.P d, String nation) {
        d.pledge.remove(nation); d.leave.remove(nation); d.truce.remove(nation); dirty(p);
        Sides.stand(p.server, p.getUUID(), nation, -10, "You broke your promise");
        say(p, "You broke your promise to " + name(nation) + ".", ChatFormatting.RED);
        if (d.camp != null || !may(p, t, true).ok()) return;
        begin(p, t, d, nation, "You broke your promise");
        refused(p, t, d, d.camp);
    }
    public static void sold(MinecraftServer s, UUID u, String nation) {
        WarData.P d = WarData.get(s).players.get(u);
        if (d == null || d.pledge.isEmpty() || !on()) return;
        long day = net.indcomplex.core.Days.of(s.overworld());
        if (d.pledge.values().removeIf(exp -> exp <= day)) WarData.get(s).setDirty();
        ServerPlayer p = s.getPlayerList().getPlayer(u);
        for (String to : List.copyOf(d.pledge.keySet())) if (Sides.foes(s, to, nation)) {
            if (p != null) broken(p, ThreatData.get(s).of(u), d, to);
            else { d.pledge.remove(to); d.truce.remove(to); Sides.stand(s, u, to, -10, "You broke your promise"); WarData.get(s).setDirty(); }
        }
    }
    /** For the warning before a sale. "" = breaks nothing. */
    public static String breaks(MinecraftServer s, UUID u, String nation) {
        WarData.P d = WarData.get(s).players.get(u);
        if (d == null || !on()) return "";
        long day = net.indcomplex.core.Days.of(s.overworld());
        StringBuilder b = new StringBuilder();
        for (var e : d.pledge.entrySet()) if (e.getValue() > day && Sides.foes(s, e.getKey(), nation)) b.append(b.isEmpty() ? "Breaks your promise to " : ", ").append(name(e.getKey()));
        return b.toString();
    }

    // ------------------------------------------------------------------ full war
    /** {ships, combat aircraft} a country can throw into a war against one player. */
    static int[] power(String nation) { return nation.equals("valemont") ? new int[]{14, 26} : nation.equals("ostrand") ? new int[]{12, 22} : new int[]{5, 9}; }

    static String cannotDeclare(ServerPlayer p, String nation) {
        WarData.P d = data(p);
        if (!attacks() || !WarConfig.wars()) return "Wars with countries are switched off on this server.";
        if (!country(nation)) return "No such country.";
        if (d.camp != null && (d.camp.war() || !d.camp.enemy.equals(nation))) return "You already have a quarrel with " + name(d.camp.enemy) + ".";
        if (d.war != null || Director.raid(p.getUUID()) != null) return "First finish the fight you are in.";
        if (d.truce.getOrDefault(nation, 0L) > game(p)) return "You have peace with them for " + Math.max(1, (d.truce.get(nation) - game(p) + Director.DAY - 1) / Director.DAY) + " more days.";
        if (!fleet(p)) return "You need " + WarConfig.warShips() + " warships and " + WarConfig.warPlanes() + " combat aircraft of your own (board each one once).";
        return "";
    }
    static String declare(ServerPlayer p, String nation) {
        String no = cannotDeclare(p, nation);
        if (!no.isEmpty()) return no;
        WarData.P d = data(p); ThreatData.P t = threat(p);
        Camp c = d.camp;
        if (c == null) { c = new Camp(); c.enemy = nation; c.why = "You declared war"; c.since = t.online; d.camp = c; }
        startWar(p, t, d, c, true);
        return "";
    }
    static void startWar(ServerPlayer p, ThreatData.P t, WarData.P d, Camp c, boolean his) {
        int[] w = power(c.enemy);
        c.stage = Camp.WAR; c.since = t.online; c.lastFight = t.online; c.lastOffer = t.online; c.held = c.lost = 0; c.score = 0;
        c.ships = w[0]; c.planes = w[1]; c.day = net.indcomplex.core.Days.of(p.server.overworld());
        c.next = t.online + 15L * MIN; c.battle = t.online + 5L * MIN;
        int st = FactionData.get(p.server.overworld()).getStanding(p.getUUID(), c.enemy);
        if (st > -70) Sides.stand(p.server, p.getUUID(), c.enemy, -70 - st, his ? "Declared war on them" : "At war with them");
        if (his) for (String a : Sides.friendsOf(p.server, c.enemy)) Sides.stand(p.server, p.getUUID(), a, -10, "Declared war on their friend");
        for (Nation n : Nation.list()) if (c.helper.isEmpty() && !n.id().equals(c.enemy) && !Sides.friendsOf(p.server, c.enemy).contains(n.id()) && Sides.supports(p, n.id())) c.helper = n.id();
        c.note(his ? "You declared war on " + name(c.enemy) : name(c.enemy) + " declared war on you");
        dirty(p);
        Director.title(p, "WAR", his ? "You against " + name(c.enemy) : name(c.enemy) + " declares war on you");
        say(p, "You are at war with " + Nation.get(c.enemy).name() + ". Sink ships, shoot down aircraft, beat off strikes and knock out bases for score. The War Room shows both sides and the treaty."
                + (c.helper.isEmpty() ? "" : " " + name(c.helper) + " sends soldiers to your sites."), ChatFormatting.RED);
        var at = p.blockPosition();
        Hooks.postNews.post(p.server.overworld(), "war", net.minecraft.network.chat.Component.literal(Nation.get(c.enemy).name() + " and " + p.getGameProfile().getName() + " are at war"), at);
        Director.sync(p, false);
    }
    static void score(ServerPlayer p, Camp c, double by, String why) {
        c.score = Math.max(-100, Math.min(100, c.score + by));
        c.lastFight = threat(p).online;
        c.note((by > 0 ? "+" : "") + Math.round(by) + " " + why);
        p.displayClientMessage(net.minecraft.network.chat.Component.literal("War score " + (by > 0 ? "+" : "") + Math.round(by) + " (" + why + "): " + Math.round(c.score)).withStyle(by > 0 ? ChatFormatting.GREEN : ChatFormatting.RED), true);
        dirty(p);
    }
    private static void war(ServerPlayer p, ThreatData.P t, WarData.P d, Camp c, long now, long session) {
        Battles.auto(p, t, c, now, session);
        if (now % MIN != 0) return;
        if (!WarConfig.wars()) { giveBack(p, c); end(p, d, c, 7, "Wars are switched off."); return; }
        long day = net.indcomplex.core.Days.of(p.server.overworld());
        if (day != c.day) { c.day = day; int[] w = power(c.enemy); c.ships = Math.min(w[0], c.ships + 1); c.planes = Math.min(w[1], c.planes + 2); dirty(p); }
        if (now - c.lastFight >= QUIET_MIN * (long) MIN) { giveBack(p, c); end(p, d, c, 7, "Nobody fought for two hours. The war fizzled out."); return; }
        if (c.ally.isEmpty() && now - c.since >= ALLY_MIN * (long) MIN && c.score >= 15) {
            for (String a : Sides.friendsOf(p.server, c.enemy)) if (d.truce.getOrDefault(a, 0L) <= game(p) && !a.equals(c.helper) && !Sides.supports(p, a)) { join(p, c, a); break; }
        }
        if (c.offer == null && now - c.since >= OFFER_MIN * (long) MIN && now - c.lastOffer >= OFFER_MIN * (long) MIN && Math.abs(c.score) >= 40) {
            Camp.Terms o = new Camp.Terms();
            o.days = 14;
            if (c.score > 0) { o.money = -Math.min(owed(c), 500_000); o.gear = !c.gear.isEmpty(); o.free = c.prisoners > 0; }
            else { o.stop = 7; o.free = c.prisoners > 0; o.money = need(p, c, o); }
            c.offer = o; c.lastOffer = now; dirty(p);
            Director.title(p, "PEACE OFFER", name(c.enemy));
            say(p, name(c.enemy) + " offers peace: " + words(c, o) + ". Answer in the War Room.", ChatFormatting.GOLD);
            Director.sync(p, false);
        }
        strike(p, t, d, c, now, session);
    }
    static void join(ServerPlayer p, Camp c, String ally) {
        int[] w = power(ally);
        c.ally = ally; c.allyShips = w[0] / 2 + 1; c.allyPlanes = w[1] / 2 + 1; c.note(name(ally) + " joined " + name(c.enemy));
        Sides.stand(p.server, p.getUUID(), ally, -15, "At war with their friend");
        Director.title(p, "WAR", name(ally) + " joins " + name(c.enemy));
        say(p, name(ally) + " joins the war on the side of " + name(c.enemy) + ".", ChatFormatting.RED);
        dirty(p); Director.sync(p, false);
    }

    // ------------------------------------------------------------------ what counts
    /** A ship of the enemy went down. */
    static void sunk(String faction, String cls, ServerPlayer killer) {
        if (killer == null) return;
        Camp c = camp(killer);
        if (c == null || !c.against(faction)) return;
        c.sunk++;
        if (faction.equals(c.enemy)) c.ships = Math.max(0, c.ships - 1); else c.allyShips = Math.max(0, c.allyShips - 1);
        score(killer, c, cls.equals("destroyer") ? 12 : cls.equals("frigate") ? 9 : cls.equals("patrol") ? 4 : 7, name(faction) + " " + cls + " sunk");
        Director.sync(killer, false);
    }
    static void shotDown(ServerPlayer p, Camp c, String faction, boolean byHim) {
        c.shot++;
        if (faction.equals(c.enemy)) c.planes = Math.max(0, c.planes - 1); else c.allyPlanes = Math.max(0, c.allyPlanes - 1);
        score(p, c, byHim ? 6 : 2, name(faction) + " aircraft down");
        Director.sync(p, false);
    }
    static void ownLost(MinecraftServer s, Assets.Rec r, Entity e) {
        ServerPlayer p = s.getPlayerList().getPlayer(r.owner());
        Camp c = WarData.get(s).of(r.owner()).camp;
        if (p == null || c == null || !c.war() || !Battles.enemyNear(p, c, e)) return;
        if (r.kind() == Assets.WARSHIP) {
            c.shipsLost++;
            ItemStack back = e instanceof WarShip w && w.shipItem() != null ? new ItemStack(w.shipItem()) : ItemStack.EMPTY;
            if (!back.isEmpty()) c.gear.add(back);
            score(p, c, -10, "you lost a warship");
        } else { c.planesLost++; score(p, c, -6, "you lost an aircraft"); }
        Director.sync(p, false);
    }
    static void fell(Soldier so, ServerPlayer p) {
        Camp c = camp(p);
        if (c == null || !c.against(so.nation()) || so.getTags().contains("indc_raider")) return;
        MilData.Site b = MilData.get(p.server.overworld()).nearest(so.blockPosition(), 140);
        c.lastFight = threat(p).online;
        if (b == null || !c.against(b.nation) || c.kills.getOrDefault(b.id, 0) < 0) return;
        int n = c.kills.merge(b.id, 1, Integer::sum);
        if (n < BASE_KILLS) { p.displayClientMessage(net.minecraft.network.chat.Component.literal("Base: " + n + " of " + BASE_KILLS + " soldiers beaten").withStyle(ChatFormatting.GOLD), true); return; }
        c.kills.put(b.id, -1); c.bases++; c.prisoners += 3;
        score(p, c, 15, "base knocked out");
        say(p, "You knocked out a base of " + name(b.nation) + ". It counts for this war, and you hold 3 more prisoners.", ChatFormatting.GREEN);
        Director.sync(p, false);
    }
    static void repaired(ServerPlayer p, long cost) { Camp c = camp(p); if (c != null && c.war() && cost > 0) { c.costs += cost; dirty(p); } }

    // ------------------------------------------------------------------ the treaty
    static long gearValue(Camp c) { long v = 0; for (ItemStack s : c.gear) v += net.indcomplex.economy.Prices.base(net.indcomplex.economy.Prices.idOf(s.getItem())); return v; }
    static long owed(Camp c) { return Math.min(500_000, c.costs) / 100 * 100; }
    static double patience(Camp c, long now) { return Math.min(15, (now - c.since) / (double) (60 * MIN) * 5); }
    /** What they are short of, in points. 0 or less = they sign. */
    static double gap(ServerPlayer p, Camp c, Camp.Terms o) {
        double v = c.score + patience(c, threat(p).online) - 5 - Policy.of(c.enemy).aggression() / 10.0;
        v += o.money > 0 ? o.money / 20_000.0 : o.money / 10_000.0;
        v += o.stop;
        if (o.free) v += Math.min(12, c.prisoners * 3);
        if (o.gear) v -= Math.min(20, c.gear.size() * 3 + gearValue(c) / 50_000.0);
        return -v;
    }
    /** The price that makes them sign these terms. */
    static long need(ServerPlayer p, Camp c, Camp.Terms o) {
        long had = o.money; o.money = 0;
        double g = gap(p, c, o); o.money = had;
        long top = Math.max(250_000, Math.min(5_000_000, Assets.of(p.server, p.getUUID()).total() / 12));
        return g <= 0 ? 0 : Math.min(top, (long) Math.ceil(g * 20_000 / 10_000) * 10_000);
    }
    static boolean signs(ServerPlayer p, Camp c, Camp.Terms o) { return o.money < 0 && -o.money > owed(c) ? false : gap(p, c, o) <= 0 || o.money > 0 && o.money >= need(p, c, o); }
    static String verdict(ServerPlayer p, Camp c) {
        Camp.Terms o = c.draft;
        if (o.money < 0 && -o.money > owed(c)) return "They pay at most what your repairs cost: " + Money.fmt(owed(c)) + ".";
        if (signs(p, c, o)) return "They will sign this.";
        return "They refuse. With " + Money.fmt(need(p, c, o)) + " from you they would sign.";
    }
    static String words(Camp c, Camp.Terms o) {
        StringBuilder b = new StringBuilder(o.money > 0 ? "you pay " + Money.fmt(o.money) : o.money < 0 ? "they pay " + Money.fmt(-o.money) : "nobody pays");
        if (o.stop > 0) b.append(", no arms to their enemies for ").append(o.stop).append(" days");
        if (o.free && c.prisoners > 0) b.append(", you free ").append(c.prisoners).append(" prisoners");
        if (o.gear && !c.gear.isEmpty()) b.append(", they return ").append(c.gear.size()).append(c.gear.size() == 1 ? " ship" : " ships");
        return b.append(", peace for ").append(o.days).append(" days").toString();
    }
    static void draft(ServerPlayer p, String what) {
        Camp c = camp(p);
        if (c == null || !c.war()) return;
        Camp.Terms o = c.draft;
        switch (what) {
            case "more" -> o.money = Math.min(5_000_000, o.money + step(o.money, 1));
            case "less" -> o.money = Math.max(-owed(c), o.money - step(o.money, -1));
            case "ask" -> o.money = need(p, c, o);
            case "stop" -> o.stop = o.stop == 0 ? 7 : o.stop == 7 ? 14 : 0;
            case "days" -> o.days = o.days == 7 ? 14 : o.days == 14 ? 30 : 7;
            case "free" -> o.free = !o.free && c.prisoners > 0;
            case "gear" -> o.gear = !o.gear && !c.gear.isEmpty();
            default -> {}
        }
        dirty(p);
    }
    private static long step(long m, int dir) { long a = Math.abs(m) + (m * dir > 0 ? 1 : 0); return a > 1_000_000 ? 250_000 : a > 200_000 ? 50_000 : 10_000; }
    static String sign(ServerPlayer p, boolean theirs) {
        if (!on()) return "Switched off on this server.";
        WarData.P d = data(p); Camp c = d.camp;
        if (c == null || !c.war()) return "You are not at war with a country.";
        Camp.Terms o = theirs ? c.offer : c.draft;
        if (o == null) return "There is no offer.";
        if (!theirs && !signs(p, c, o)) return verdict(p, c);
        if (o.money > 0 && !Bank.charge(p, o.money, "Peace treaty with " + name(c.enemy))) return "The treaty costs " + Money.fmt(o.money) + ". You can't afford it.";
        long back = Math.min(-o.money, owed(c));
        if (back > 0) Bank.deposit(p, back, "Repairs paid by " + name(c.enemy));
        if (o.gear) giveBack(p, c);
        long day = net.indcomplex.core.Days.of(p.server.overworld());
        if (o.stop > 0) d.pledge.put(c.enemy, day + o.stop);
        lift(p, c.enemy, FAIR, "Peace treaty");
        end(p, d, c, o.days, "Peace: " + words(c, o) + ".");
        Hooks.postNews.post(p.server.overworld(), "war", net.minecraft.network.chat.Component.literal(Nation.get(c.enemy).name() + " and " + p.getGameProfile().getName() + " signed a peace treaty"), p.blockPosition());
        Director.title(p, "PEACE", "with " + name(c.enemy));
        return "";
    }
    private static void giveBack(ServerPlayer p, Camp c) { for (ItemStack s : c.gear) Bank.give(p, s.copy()); c.gear.clear(); }

    // ------------------------------------------------------------------ the War Room
    static void say(ServerPlayer p, String msg, ChatFormatting c) { Director.say(p, msg, c); }
    /** Buttons of the page: c_... */
    static void act(ServerPlayer p, String action, String arg) {
        if (!on() && !action.equals("c_fix")) return;
        WarData.P d = data(p);
        String m = switch (action) {
            case "c_pay" -> d.camp == null ? "" : pay(p, d.camp.enemy);
            case "c_stop" -> promise(p, false);
            case "c_leave" -> promise(p, true);
            case "c_war" -> declare(p, arg);
            case "c_draft" -> { draft(p, arg); yield ""; }
            case "c_send" -> sign(p, false);
            case "c_sign" -> sign(p, true);
            case "c_refuse" -> { if (d.camp != null) { d.camp.offer = null; dirty(p); } yield ""; }
            case "c_fix" -> fix(p);
            case "c_fight" -> Battles.seek(p);
            default -> "";
        };
        if (!m.isEmpty()) say(p, m, ChatFormatting.GOLD);
    }
    /** One button: every damaged machine and every broken wall block. */
    static String fix(ServerPlayer p) {
        if (Director.raid(p.getUUID()) != null) return "First finish the fight.";
        boolean any = !Threat.broken(p).isEmpty();
        String m = any ? Threat.repairAll(p) : "";
        List<DamageData.Item> walls = new ArrayList<>();
        if (Repair.on()) for (DamageData.Item i : DamageData.get(p.server).of(p.getUUID()).items) if (i.status == DamageData.Status.OPEN) walls.add(i);
        if (!walls.isEmpty()) {
            String no = Repair.queue(p.server, p.getUUID(), p.getUUID(), walls, true);
            m += (m.isEmpty() ? "" : " ") + (no == null || no.isEmpty() ? "The builders put " + walls.size() + " wall blocks back." : no);
        }
        return m.isEmpty() ? "Nothing is broken." : m;
    }
    private static long[] broken(ServerPlayer p) {
        long n = 0, cost = 0;
        for (ThreatHooks.Broken b : Threat.broken(p)) { n++; cost += b.price(); }
        if (Repair.on()) {
            List<DamageData.Item> walls = new ArrayList<>();
            for (DamageData.Item i : DamageData.get(p.server).of(p.getUUID()).items) if (i.status == DamageData.Status.OPEN) walls.add(i);
            n += walls.size(); cost += Repair.cost(p.server, walls);
        }
        return new long[]{n, cost};
    }
    static void sync(ServerPlayer p, CompoundTag out) {
        CompoundTag t = new CompoundTag();
        t.putBoolean("on", on());
        out.put("camp", t);
        if (!on()) return;
        ThreatData.P th = threat(p); WarData.P d = data(p); Camp c = d.camp;
        May m = may(p, th, false);
        Assets.Worth w = Assets.of(p.server, p.getUUID());
        t.putBoolean("may", m.ok()); t.putString("mayWhy", m.why());
        t.putLongArray("worth", new long[]{w.cash(), w.companies(), w.land(), w.machines(), w.vehicles(), w.total(), WarConfig.minAssets()});
        int def = 0; ListTag sites = new ListTag();
        for (Facilities.Facility f : Threat.sites(p, false)) {
            if (!p.getUUID().equals(f.owner())) continue;
            int a = armed(p, th, f); def += a;
            String no = siteBlocked(p, th, f);
            CompoundTag q = new CompoundTag(); q.putString("n", cap(f.type().words) + " at " + f.centreX() + ", " + f.centreZ()); q.putInt("a", a); q.putBoolean("t", no.isEmpty()); q.putString("no", no);
            sites.add(q);
        }
        t.put("sites", sites); t.putInt("need", WarConfig.minDefence());
        t.putIntArray("fleet", new int[]{Assets.count(p.server, p.getUUID(), Assets.WARSHIP), Assets.count(p.server, p.getUUID(), Assets.AIRCRAFT), def, WarConfig.warShips(), WarConfig.warPlanes()});
        ListTag ns = new ListTag();
        for (Nation n : Nation.list()) {
            CompoundTag q = new CompoundTag(); String a = anger(p, n.id());
            long truce = d.truce.getOrDefault(n.id(), 0L) - game(p);
            q.putString("id", n.id()); q.putString("n", name(n.id())); q.putInt("st", FactionData.get(p.server.overworld()).getStanding(p.getUUID(), n.id()));
            q.putString("a", truce > 0 ? "peace, " + (truce + Director.DAY - 1) / Director.DAY + " days" : a == null ? "" : a); q.putBoolean("bad", truce <= 0 && a != null);
            q.putString("no", cannotDeclare(p, n.id()));
            ns.add(q);
        }
        t.put("nations", ns);
        long day = net.indcomplex.core.Days.of(p.server.overworld());
        ListTag pl = new ListTag();
        d.pledge.forEach((n, x) -> { if (x > day) pl.add(StringTag.valueOf("Promise to " + name(n) + ": no arms to its enemies, " + (x - day) + " days left")); });
        d.leave.forEach((n, x) -> { if (x > day) pl.add(StringTag.valueOf("Promise to " + name(n) + ": stay out, " + (x - day) + " days left")); });
        t.put("pledges", pl);
        t.putLongArray("fix", broken(p));
        if (c == null || Nation.get(c.enemy) == null) return;
        t.putInt("stage", c.stage); t.putString("enemy", Nation.get(c.enemy).name()); t.putString("short", name(c.enemy)); t.putString("why", c.why);
        t.putInt("left", (int) Math.max(0, (c.until - th.online) / 20)); t.putLong("pay", c.war() ? 0 : price(p, c)); t.putInt("held", c.held); t.putInt("lost", c.lost);
        t.putInt("strikes", STRIKES); t.putInt("stopDays", STOP_DAYS); t.putInt("leaveDays", LEAVE_DAYS);
        ListTag log = new ListTag(); for (String s : c.log) log.add(StringTag.valueOf(s)); t.put("log", log);
        if (!c.war()) return;
        t.putDouble("score", c.score); t.putString("ally", name(c.ally)); t.putString("helper", name(c.helper));
        int[] e = power(c.enemy);
        t.putIntArray("theirs", new int[]{c.ships, e[0], c.planes, e[1], c.allyShips, c.allyPlanes});
        t.putIntArray("tally", new int[]{c.sunk, c.shot, c.bases, c.held, c.shipsLost, c.planesLost, c.lost, c.prisoners, c.gear.size()});
        ListTag bs = new ListTag();
        List<MilData.Site> near = new ArrayList<>(MilData.get(p.server.overworld()).sites);
        near.removeIf(b -> !c.against(b.nation));
        near.sort(Comparator.comparingDouble(b -> b.center.distSqr(p.blockPosition())));
        for (int i = 0; i < near.size() && i < 3; i++) {
            MilData.Site b = near.get(i); int k = c.kills.getOrDefault(b.id, 0);
            bs.add(StringTag.valueOf((b.nation.equals(c.enemy) ? "" : name(b.nation) + " ") + "base at " + b.center.getX() + ", " + b.center.getZ() + ": " + (k < 0 ? "knocked out" : k + " of " + BASE_KILLS + " soldiers beaten")));
        }
        t.put("bases", bs);
        t.putString("fight", Battles.cannot(p));
        t.put("draft", c.draft.save()); t.putString("draftWords", words(c, c.draft)); t.putString("verdict", verdict(p, c)); t.putBoolean("signs", signs(p, c, c.draft));
        if (c.offer != null) t.putString("offer", words(c, c.offer));
        t.putInt("quiet", (int) Math.max(0, QUIET_MIN - (th.online - c.lastFight) / MIN));
    }
    private static String cap(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }
}
