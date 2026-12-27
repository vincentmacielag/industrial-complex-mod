/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.datacenter;

import net.indcomplex.business.Business;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.economy.Bank;
import net.indcomplex.power.PowerGrid;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class Hosting {
    private Hosting() {}
    public static final int MAX_SERVERS = 24, MAX_AI = 8;
    public static final long MAX_PER_HOUR = 80_000;
    /** Pay per server and real hour (about 5 to 6 online hours to earn a server back). */
    public static final int COMPUTE_PAY = 1_000, STORAGE_PAY = 1_400, AI_PAY = 5_500;
    static final double COMPUTE_KW = 1.0, STORAGE_KW = 1.2, AI_KW = 6.0, COOLER_KW = 10, UPS_KW = 10, BILL_PER_KW_HOUR = 90;   // 30 a kW per game day, 3 game days an hour
    static final int CHILLER_COOLERS = 6, BACKUP_TICKS = Wear.DAY / 2;
    private static final int EVERY = 100, TICKS_PER_HOUR = 72_000;

    /** One property's data center, worked out. */
    public static final class Site {
        public int compute, storage, ai, cooled, cooledAi, coolers, rating;
        public double load, gross, bill, extraKw;
        public boolean console, power, generator, hot, away, nearGen, mains, backup;
        /** 040 parity2: 0 = working, 1 = all of it paused, 2 = only its hosting deals go on */
        public int paused;
        public String biz = "";
        public UUID buyer;
        public double upsKw;
        public long key;
        public final List<Long> racks = new ArrayList<>();
        public double net() { return Math.max(0, gross - bill); }
    }

    /** Pay, cooling and bill for so many servers. {@code allowed} = how many servers still count for this owner. */
    public static Site work(int compute, int storage, int ai, int coolers, int rating, boolean town, int allowed, int allowedAi) {
        return work(compute, storage, ai, coolers, rating, town, allowed, allowedAi, 0);
    }

    public static Site work(int compute, int storage, int ai, int coolers, int rating, boolean town, int allowed, int allowedAi, double extraKw) {
        Site s = new Site();
        s.compute = compute; s.storage = storage; s.ai = ai; s.coolers = coolers; s.rating = rating;
        int count = 0, countAi = 0;
        for (int i = 0; i < ai + compute + storage; i++) {   // servers over the owner's limit stay off: they draw no power either
            boolean a = i < ai;
            if (count >= allowed || (a && countAi >= allowedAi)) continue;
            count++; if (a) countAi++;
            s.load += a ? AI_KW : i < ai + compute ? COMPUTE_KW : STORAGE_KW;
        }
        s.generator = rating > 0 && rating >= s.load;
        s.power = s.generator || town;
        double cold = coolers * COOLER_KW + extraKw;
        s.extraKw = extraKw;
        for (int i = 0; i < ai + compute + storage; i++) {   // the best paying are cooled first
            boolean a = i < ai, c = !a && i < ai + compute;
            double kw = a ? AI_KW : c ? COMPUTE_KW : STORAGE_KW;
            if (s.cooled >= allowed || (a && s.cooledAi >= allowedAi)) continue;
            if (cold + 1e-6 < kw) { s.hot = true; continue; }
            cold -= kw; s.cooled++; if (a) s.cooledAi++;
            s.gross += a ? AI_PAY : c ? COMPUTE_PAY : STORAGE_PAY;
        }
        if (!s.power) s.gross = 0;
        s.bill = s.generator ? 0 : s.load * BILL_PER_KW_HOUR;
        return s;
    }

    private static Claim claim(PropertyData d, long pos) { return d.claimAt(BlockPos.getX(pos), BlockPos.getZ(pos)); }

    /** Who the pay and the limits belong to: the company that holds the land, while it exists, else the player. */
    static UUID key(Claim c) {
        return c.company() ? UUID.nameUUIDFromBytes(("indc-company:" + c.biz).getBytes(java.nio.charset.StandardCharsets.UTF_8)) : c.owner;
    }

    static boolean mayUse(ServerLevel lv, BlockPos pos, UUID who) {
        Claim c = PropertyData.get(lv.getServer().overworld()).claimAt(pos.getX(), pos.getZ());
        return lv != lv.getServer().overworld() || c == null || c.owner == null || c.isMember(who) || Business.canUse(who, c.owner);
    }

    /** Servers already racked that count against the owner of the land at {@code pos} (off owned land: those in this place only). */
    static int racked(ServerLevel lv, BlockPos pos, boolean aiOnly) {
        MinecraftServer server = lv.getServer();
        PropertyData pd = PropertyData.get(server.overworld());
        Claim here = lv == server.overworld() ? pd.claimAt(pos.getX(), pos.getZ()) : null;
        if (here == null || here.owner == null) return 0;
        int n = 0;
        for (var e : DcData.get(server).nodes.entrySet()) {
            Claim c = claim(pd, e.getKey());
            if (c != null && c.owner != null && key(here).equals(key(c))) n += aiOnly ? e.getValue().ai() + e.getValue().downAi() : e.getValue().racked();
        }
        return n;
    }

    private static int rating(ServerLevel lv, BlockPos pos) {
        PowerGrid.GenInfo g = PowerGrid.generatorFor(lv, pos);
        if (g == null || !g.running() || !ChunkGate.has(lv, g.pos())) return 0;
        return net.indcomplex.turnkey.power.SiteKw.supply(g.tier(), lv, g.pos());
    }

    /** Every working data center by owner, in the order the consoles were put down. */
    public static Map<UUID, List<Site>> sites(MinecraftServer server) {
        ServerLevel lv = server.overworld();
        PropertyData pd = PropertyData.get(lv);
        Map<Claim, int[]> have = new HashMap<>();
        Map<Claim, List<Long>> racks = new HashMap<>();
        Map<Claim, Long> consoles = new java.util.LinkedHashMap<>();
        for (var e : DcData.get(server).nodes.entrySet()) {
            Claim c = claim(pd, e.getKey());
            if (c == null || c.owner == null) continue;
            DcData.Node n = e.getValue();
            int[] h = have.computeIfAbsent(c, k -> new int[6]);
            if (n.kind() == DcBlock.Kind.RACK && n.sw()) { h[0] += n.compute(); h[1] += n.storage(); h[3] += n.ai(); racks.computeIfAbsent(c, k -> new ArrayList<>()).add(e.getKey()); }
            else if (n.kind() == DcBlock.Kind.COOLER) { h[2]++; h[5]++; }
            else if (n.kind() == DcBlock.Kind.CHILLER) h[2] += CHILLER_COOLERS;
            else if (n.kind() == DcBlock.Kind.UPS) h[4]++;
            else if (n.kind() == DcBlock.Kind.CONSOLE && n.uplink()) consoles.putIfAbsent(c, e.getKey());
        }
        Map<UUID, List<Site>> out = new HashMap<>();
        Map<UUID, Integer> used = new HashMap<>(), usedAi = new HashMap<>();
        Map<BlockPos, Double> taken = new HashMap<>();
        Map<BlockPos, Double> siteUse = new HashMap<>();   // what consoles fed by a whole site took from it, so range users cannot take it again
        consoles.forEach((c, pos) -> {
            UUID who = key(c);
            PowerGrid.GenInfo gen = PowerGrid.generatorFor(lv, BlockPos.of(pos));
            int[] h = have.get(c).clone();
            int pause = !net.indcomplex.core.Lanes.on("parity2") ? 0 : DcData.get(server).paused.getOrDefault(pos, 0);   // 040 parity2: paused servers are off: no pay, no power, no deal
            if (pause == 1) h[0] = h[1] = h[3] = 0;
            BlockPos at = BlockPos.of(pos);
            BlockPos genSite = gen == null ? null : net.indcomplex.turnkey.power.SitePower.siteKey(lv, gen.pos());
            int rating = (int) Math.max(0, rating(lv, at) - (gen == null ? 0 : taken.getOrDefault(gen.pos(), 0.0) + siteUse.getOrDefault(genSite, 0.0)));
            BlockPos siteKey = net.indcomplex.turnkey.power.SitePower.siteKey(lv, at);   // generators in spots serve the whole site, equipment first
            int spare = siteKey == null ? 0 : (int) Math.max(0, net.indcomplex.turnkey.power.SitePower.spare(lv, at) - taken.getOrDefault(siteKey, 0.0));
            boolean bySite = spare > 0 && spare >= rating;
            if (bySite) rating = spare;
            boolean town = PowerGrid.townPowered(lv, at);
            double load = h[0] * COMPUTE_KW + h[1] * STORAGE_KW + h[3] * AI_KW, ups = h[4] * UPS_KW;
            boolean mains = town || (rating > 0 && rating >= load);
            boolean backup = !mains && load > 0 && ups >= load && DcData.get(server).charge.getOrDefault(pos, 0) > 0;
            Site s = work(h[0], h[1], h[3], h[2], rating, town || backup,
                    MAX_SERVERS - used.getOrDefault(who, 0), MAX_AI - usedAi.getOrDefault(who, 0),
                    net.indcomplex.tech.factory.TechFactory.extraKw(lv, c, h[5]));
            s.key = pos; s.mains = mains; s.backup = backup; s.upsKw = ups;
            if (backup) s.bill = 0;
            s.paused = pause;
            if (pause == 2) s.gross = 0;
            if (s.generator && s.load > 0 && gen != null && !bySite) taken.merge(gen.pos(), s.load, Double::sum);
            if (s.generator && s.load > 0 && bySite) siteUse.merge(siteKey, s.load, Double::sum);
            if (s.generator && s.load > 0 && !bySite && genSite != null && !genSite.equals(siteKey)) taken.merge(genSite, s.load, Double::sum);
            if (s.generator && s.load > 0 && siteKey != null) taken.merge(siteKey, s.load, Double::sum);
            if (c.company()) { s.biz = c.biz; s.buyer = c.owner; }
            s.console = true;
            s.racks.addAll(racks.getOrDefault(c, List.of()));
            s.nearGen = gen != null || bySite;
            DcData books = DcData.get(server);
            Long known = books.gens.get(pos);
            if (bySite) s.away = false;   // the site's record knows whether they still run
            else if (gen != null && ChunkGate.has(lv, gen.pos())) {
                if (known == null || known != gen.pos().asLong()) { books.gens.put(pos, gen.pos().asLong()); books.setDirty(); }
            } else if (known != null && ChunkGate.has(lv, BlockPos.of(known))) { books.gens.remove(pos); books.setDirty(); }   // gone or stopped
            else s.away = gen != null || known != null;
            if (s.away) { s.gross = 0; s.bill = 0; }   // the generator's place is not loaded: no pay, and no money taken
            used.merge(who, s.cooled, Integer::sum);
            usedAi.merge(who, s.cooledAi, Integer::sum);
            out.computeIfAbsent(who, k -> new ArrayList<>()).add(s);
        });
        return out;
    }

    static UUID person(UUID owner, List<Site> sites) { return sites.get(0).buyer != null ? sites.get(0).buyer : owner; }

    /**
     * Breakdown of live cooled & powered servers across sites:
     * {cooledCompute, cooledStorage, cooledAi, hasUps (0/1), totalInstalled, totalCooled}.
     */
    public static int[] cooledBreakdown(List<Site> sites) {
        int c = 0, s = 0, a = 0, ups = 0, installed = 0, cooled = 0;
        if (sites != null) {
            for (Site site : sites) {
                installed += site.compute + site.storage + site.ai;
                if (!site.power || site.away || site.paused == 1) continue;
                int rest = Math.max(0, site.cooled - site.cooledAi);
                int comp = Math.min(site.compute, rest);
                int stor = Math.min(site.storage, Math.max(0, rest - comp));
                a += site.cooledAi;
                c += comp;
                s += stor;
                cooled += site.cooled;
                if (site.upsKw > 0 && site.upsKw >= site.load) ups = 1;
            }
        }
        return new int[]{c, s, a, ups, installed, cooled};
    }

    static double perHour(List<Site> sites) {
        double sum = 0;
        for (Site s : sites) sum += s.net();
        return Math.min(MAX_PER_HOUR, sum);
    }

    /** Someone of the owner's side who is online now, or null. */
    private static ServerPlayer online(MinecraftServer s, UUID owner, String biz) {
        for (ServerPlayer p : s.getPlayerList().getPlayers())
            if (biz.isEmpty() ? p.getUUID().equals(owner) || Business.canUse(p.getUUID(), owner) : Business.isMember(biz, p.getUUID())) return p;
        return null;
    }

    public static void tick(ServerTickEvent.Post e) {
        MinecraftServer server = e.getServer();
        if (server.getTickCount() % EVERY == 0) run(server, server.getTickCount() % 1200 == 0);
    }

    /** One step of earning, and of paying out what is owed. Switched off: nothing is earned, billed or paid, what is owed stays. */
    public static void run(MinecraftServer server, boolean payNow) {
        if (!DataCenter.on()) return;
        DcData d = DcData.get(server);
        if (d.nodes.isEmpty() && d.due.isEmpty()) return;
        Map<UUID, Double> taken = new HashMap<>();   // per person: what of this hour's limit is used up in this step
        sites(server).forEach((owner, list) -> {
            boolean on = online(server, owner, list.get(0).biz) != null;
            for (Site s : list) {   // charges while there is power, runs down only while it keeps servers earning
                if (s.upsKw <= 0 || s.away) continue;
                int had = d.charge.getOrDefault(s.key, 0), now = s.mains ? Math.min(BACKUP_TICKS, had + EVERY) : s.backup && on ? Math.max(0, had - EVERY) : had;
                if (now != had) { d.charge.put(s.key, now); d.setDirty(); }
            }
            UUID person = person(owner, list);
            double room = Math.max(0, MAX_PER_HOUR - taken.getOrDefault(person, 0.0)), h = Math.min(perHour(list), room);
            String account = net.indcomplex.manage.Away.of(person, list.get(0).biz);
            if (!on && !net.indcomplex.manage.Away.onShift(server, account)) return;
            if (!on && !net.indcomplex.manage.AwayCap.fits(server, account, (long) Math.ceil(h * EVERY / TICKS_PER_HOUR))) return;
            var deals = on ? d.deals.get(owner) : null;
            var rentals = d.rentals.get(owner);
            boolean hasRentals = rentals != null && !rentals.isEmpty();
            if (h <= 0 && (deals == null || deals.isEmpty()) && !hasRentals) return;
            List<Site> here = list.stream().filter(s -> !s.away).toList();   // a day does not count while nobody can tell
            double bonus = deals == null || deals.isEmpty() || here.isEmpty() ? 0 : Deals.step(deals, here, EVERY, room - h, TICKS_PER_HOUR);
            double rentalPay = !hasRentals || here.isEmpty() ? 0 : Rentals.step(rentals, here, EVERY);
            double held = deals == null ? 0 : Math.min(room - h, deals.stream().mapToDouble(x -> x.offer.perHour()).sum());   // contracts share the same limit
            taken.merge(person, h + held, Double::sum);
            if (!list.get(0).biz.isEmpty()) d.companies.put(owner, list.get(0).biz + "|" + list.get(0).buyer);
            double before = d.due.getOrDefault(owner, 0.0), after = d.due.merge(owner, h * EVERY / TICKS_PER_HOUR + bonus + rentalPay, Double::sum);
            long more = (long) Math.floor(after) - (long) Math.floor(before);
            if (!on) net.indcomplex.manage.Away.earned(server, account, more);
            if (more > 0) net.indcomplex.hq.my.PlaceBook.take(server, "data:" + account, more);   // 040 parity: shown as earned today
            for (Site s : list) if (s.gross > 0 || s.paused == 2 && s.power) for (long rack : s.racks) d.worked.merge(rack, EVERY, Integer::sum);
            d.setDirty();
        });
        if (!payNow) return;
        ServerLevel over = server.overworld();
        for (long rack : List.copyOf(d.worked.keySet())) {
            BlockPos at = BlockPos.of(rack);
            if (ChunkGate.has(over, at) && over.getBlockEntity(at) instanceof DcBE be) be.settle();
        }
        for (var en : d.due.entrySet()) {
            long whole = (long) Math.floor(en.getValue());
            if (whole <= 0) continue;
            String company = d.companies.get(en.getKey());
            String account = net.indcomplex.manage.Away.of(en.getKey(), company == null ? "" : company.substring(0, company.indexOf('|')));
            boolean away = online(server, en.getKey(), company == null ? "" : company.substring(0, company.indexOf('|'))) == null
                    && net.indcomplex.manage.Away.working(server, account);
            if (away && server.getTickCount() % net.indcomplex.manage.Away.DAY != 0) continue;
            if (company == null) Bank.pay(server, en.getKey(), whole, "Hosting");
            else {
                String biz = company.substring(0, company.indexOf('|'));
                if (Business.nameOf(biz) == null) Bank.pay(server, UUID.fromString(company.substring(biz.length() + 1)), whole, "Hosting");   // closed since: to who holds the land
                else {
                    ServerPlayer member = online(server, en.getKey(), biz);
                    if (member == null && away) member = net.indcomplex.manage.Away.standIn(server, UUID.fromString(company.substring(biz.length() + 1)));
                    if (member == null || !payCompany(member, biz, whole)) continue;   // stays owed
                }
            }
            en.setValue(en.getValue() - whole);
            d.setDirty();
        }
    }

    private static int chargeSeconds(MinecraftServer s, long console) { return DcData.get(s).charge.getOrDefault(console, 0) / 20; }

    /** The company's account, never the member's own. */
    static boolean payCompany(ServerPlayer member, String biz, long amount) { return Business.payCompany(biz, member, amount, "Hosting"); }

    private static void say(ServerPlayer p, String key, Object... args) { p.displayClientMessage(Component.translatable("dc.indcomplex." + key, args), false); }

    /** The console's screen in words; a rack or cooler also says what is in it. */
    static void report(ServerPlayer p, ServerLevel lv, BlockPos pos) {
        if (!(lv.getBlockEntity(pos) instanceof DcBE be)) return;
        MinecraftServer server = lv.getServer();
        if (be.kind() == DcBlock.Kind.RACK) be.settle();
        if (be.kind() == DcBlock.Kind.RACK) say(p, "rack", be.count("compute_server"), be.count("storage_server"), be.count("ai_server"), DcBE.SERVERS,
                Component.translatable(be.count("network_switch") > 0 ? "dc.indcomplex.yes" : "dc.indcomplex.no"));
        if (be.kind() == DcBlock.Kind.RACK) be.condition(p);
        if (be.kind() == DcBlock.Kind.COOLER) say(p, "cooler", (int) COOLER_KW);
        if (be.kind() == DcBlock.Kind.CHILLER) say(p, "cooler", (int) COOLER_KW * CHILLER_COOLERS);
        if (be.kind() == DcBlock.Kind.UPS) say(p, "ups", (int) UPS_KW);
        Claim c = lv == server.overworld() ? PropertyData.get(lv).claimAt(pos.getX(), pos.getZ()) : null;
        if (c == null || c.owner == null) { say(p, "no_land"); return; }
        if (!mayUse(lv, pos, p.getUUID())) { say(p, "not_yours"); return; }
        if (be.kind() == DcBlock.Kind.CONSOLE && be.count("fiber_cable") < DcBE.CABLES_NEEDED) say(p, "need_uplink", be.count("fiber_cable"), DcBE.CABLES_NEEDED);
        List<Site> list = sites(server).getOrDefault(key(c), List.of());
        int racked = racked(lv, pos, false);
        say(p, "servers", racked, MAX_SERVERS);
        int down = 0;
        for (var e : DcData.get(server).nodes.entrySet()) {
            Claim at = claim(PropertyData.get(server.overworld()), e.getKey());
            if (at != null && at.owner != null && key(c).equals(key(at))) down += e.getValue().down();
        }
        if (down > 0) say(p, "broken", down);
        if (racked >= MAX_SERVERS) say(p, "cap_reached", MAX_SERVERS);
        if (list.isEmpty()) { say(p, "no_console"); return; }
        double gross = 0, bill = 0, load = 0, cooling = 0;
        boolean dark = false, warm = false, aiOver = false;
        for (Site s : list) {
            gross += s.gross; bill += s.bill; load += s.load; cooling += s.coolers * COOLER_KW + s.extraKw;
            if (s.backup) say(p, "on_backup", chargeSeconds(server, s.key));
            else if (s.upsKw > 0) say(p, "backup", Math.round(100.0 * DcData.get(server).charge.getOrDefault(s.key, 0) / BACKUP_TICKS), (int) s.upsKw);
            if (s.away) say(p, "gen_away");
            else if (!s.power && s.load > 0 && s.nearGen) say(p, "gen_weak", s.rating, String.format("%.1f", s.load));
            else dark |= !s.power && s.load > 0;
            warm |= s.hot;
            aiOver |= s.ai > s.cooledAi && s.cooledAi >= MAX_AI;
        }
        say(p, "power", String.format("%.1f", load), String.format("%.0f", cooling));
        if (dark) say(p, "no_power");
        if (warm) say(p, "too_warm");
        if (aiOver) say(p, "ai_over", MAX_AI);
        say(p, "money", Math.round(gross), Math.round(bill), Math.round(perHour(list)));
        if (perHour(list) >= MAX_PER_HOUR) say(p, "pay_cap", MAX_PER_HOUR);
        if (be.kind() == DcBlock.Kind.CONSOLE) Deals.list(p);
    }
}
