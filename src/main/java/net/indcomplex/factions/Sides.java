/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.factions;

import net.indcomplex.arms.DefCo;
import net.indcomplex.arms.Trade;
import net.indcomplex.business.BizData;
import net.indcomplex.business.Business;
import net.indcomplex.core.Days;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

public final class Sides {
    private Sides() {}

    public static final String LANE = "sides";
    /** Points on the bar where the treatment changes, the same to both sides. */
    static final int[] STEP = {20, 35, 50, 65, 80};
    public static final int ARMS_SHUT = 2, SANCTIONS = 3, FROZEN = 4, PORTS = 5;
    private static final double[] MALUS = {1, 0.92, 0.85, 0.75, 0.65, 0.5}, BONUS = {1, 1.04, 1.06, 1.08, 1.10, 1.12};
    private static final String[] BAD = {"pays 8% less, holds one arms order back", "pays 15% less, shuts arms shops and arms orders", "sanctions: no shops, no contracts",
            "its companies freeze their market offers", "its ports refuse your cargo"};
    private static final String[] GOOD = {"pays 4% more", "pays 6% more, a big arms order daily", "pays 8% more", "pays 10% more", "pays 12% more"};
    private static final String[] BAD_WORD = {"Open", "Cool", "Arms shut", "Banned", "Frozen", "Ports"}, GOOD_WORD = {"Open", "Friend", "Partner", "Partner", "Ally", "Ally"};
    static final long KNOWN_DEALER = 100_000;

    public static boolean on() { return Lanes.on(LANE); }
    /** Default bloc (+1 West, -1 East, 0 middle/outside) before any in-world alliance shift. */
    public static int defaultBloc(String nation) {
        return nation == null ? 0 : switch (nation) { case "valemont", "sunreach", "verdant" -> 1; case "ostrand", "ironhaven", "kaldera" -> -1; default -> 0; };
    }
    /** +1 West, -1 East, 0 middle/outside. Static default when no server context is available. */
    public static int bloc(String nation) { return defaultBloc(nation); }
    /** +1 West, -1 East, 0 middle/outside, reflecting saved alliance changes on this server. */
    public static int bloc(MinecraftServer s, String nation) {
        if (nation == null) return 0;
        if (s == null || s.overworld() == null || !on()) return defaultBloc(nation);
        return Diplo.allianceOf(s, nation);
    }
    public static boolean leads(String nation) { return "valemont".equals(nation) || "ostrand".equals(nation); }
    public static String allianceLabel(MinecraftServer s, String nation) {
        int b = bloc(s, nation);
        if (b > 0) return "Western alliance";
        if (b < 0) return "Eastern alliance";
        if ("tarnfell".equals(nation)) return "Armed neutral";
        if ("brinehold".equals(nation)) return "Corsairs";
        return "Middle";
    }
    /** Laser weapons, laser turrets, laser vehicles and underbarrel laser modules (not industrial CNC laser cutters). */
    public static boolean isLaserWeapon(String itemId) {
        if (itemId == null || itemId.isEmpty()) return false;
        String p = itemId.contains(":") ? itemId.substring(itemId.indexOf(':') + 1).toLowerCase(Locale.ROOT) : itemId.toLowerCase(Locale.ROOT);
        if (!p.contains("laser")) return false;
        return !p.contains("laser_cutter") && !p.contains("laser_cell") && !p.equals("compact_laser");
    }
    /** Western leader gets top tech & lasers; Eastern nations NEVER have lasers (or top-tier Western rail rifles). */
    public static boolean allowsItem(String nation, String itemId) { return allowsItem(null, nation, itemId); }
    public static boolean allowsItem(MinecraftServer s, String nation, String itemId) {
        if (nation == null || itemId == null || itemId.isEmpty()) return true;
        int b = bloc(s, nation);
        if (isLaserWeapon(itemId)) return b > 0;
        String p = itemId.contains(":") ? itemId.substring(itemId.indexOf(':') + 1).toLowerCase(Locale.ROOT) : itemId.toLowerCase(Locale.ROOT);
        if (b < 0 && (p.contains("rail_rifle") || p.contains("rail_slug"))) return false;
        return true;
    }
    static String sideName(int b) { return b > 0 ? "West" : b < 0 ? "East" : "in between"; }
    private static String key(MinecraftServer s, String nation) { int b = bloc(s, nation); return b > 0 ? "west" : b < 0 ? "east" : nation; }
    private static String foes(MinecraftServer s, String nation) { int b = bloc(s, nation); return b > 0 ? "east" : b < 0 ? "west" : ""; }

    // ------------------------------------------------------------------ saved
    static final class P {
        double v;
        long seen, volDay = -1;
        final Map<String, Long> vol = new HashMap<>(), sold = new HashMap<>(), open = new HashMap<>(), used = new HashMap<>(), grace = new HashMap<>();   // sold = ever, open = not yet settled by a fine
        final Map<String, Double> frac = new HashMap<>();
        final List<CompoundTag> moves = new ArrayList<>();   // {d day, a amount, t text}, newest first
    }
    static final class Data extends SavedData {
        final Map<UUID, P> all = new HashMap<>();
        static Data get(MinecraftServer s) { return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, Data::load, null), "indcomplex_sides"); }
        private static void longs(CompoundTag t, String k, Map<String, Long> m) { CompoundTag c = t.getCompound(k); for (String x : c.getAllKeys()) m.put(x, c.getLong(x)); }
        private static CompoundTag longs(Map<String, Long> m) { CompoundTag c = new CompoundTag(); m.forEach(c::putLong); return c; }
        static Data load(CompoundTag t, HolderLookup.Provider r) {
            Data d = new Data();
            CompoundTag a = t.getCompound("p");
            for (String u : a.getAllKeys()) {
                CompoundTag c = a.getCompound(u); P p = new P();
                p.v = c.getDouble("v"); p.seen = c.getLong("seen"); p.volDay = c.getLong("volDay");
                longs(c, "vol", p.vol); longs(c, "sold", p.sold); longs(c, "open", p.open); longs(c, "used", p.used); longs(c, "grace", p.grace);
                CompoundTag f = c.getCompound("frac"); for (String x : f.getAllKeys()) p.frac.put(x, f.getDouble(x));
                for (Tag m : c.getList("moves", Tag.TAG_COMPOUND)) p.moves.add((CompoundTag) m);
                try { d.all.put(UUID.fromString(u), p); } catch (IllegalArgumentException ignored) {}
            }
            return d;
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
            CompoundTag a = new CompoundTag();
            all.forEach((u, p) -> {
                CompoundTag c = new CompoundTag();
                c.putDouble("v", p.v); c.putLong("seen", p.seen); c.putLong("volDay", p.volDay);
                c.put("vol", longs(p.vol)); c.put("sold", longs(p.sold)); c.put("open", longs(p.open)); c.put("used", longs(p.used)); c.put("grace", longs(p.grace));
                CompoundTag f = new CompoundTag(); p.frac.forEach(f::putDouble); c.put("frac", f);
                ListTag m = new ListTag(); for (CompoundTag x : p.moves) m.add(x.copy()); c.put("moves", m);
                a.put(u.toString(), c);
            });
            t.put("p", a);
            return t;
        }
    }

    private static long day(MinecraftServer s) { return Days.of(s.overworld()); }

    static P of(MinecraftServer s, UUID u) {
        Data d = Data.get(s);
        long day = day(s);
        P p = d.all.get(u);
        if (p == null) {
            p = new P(); p.seen = day;
            FactionData fd = Factions.data(s);
            double sum = 0;
            for (Nation n : Nation.list()) sum += bloc(s, n.id()) * (fd.getStanding(u, n.id()) - n.startStanding()) / 3.0;
            p.v = Math.max(-15, Math.min(15, sum / 8));
            d.all.put(u, p); d.setDirty();
        }
        if (day > p.seen) {   // one point a day back to the middle, three at most for a longer absence
            double back = Math.min(3, day - p.seen);
            p.v = Math.abs(p.v) <= back ? 0 : p.v - Math.signum(p.v) * back;
            p.seen = day; d.setDirty();
        } else if (day < p.seen) { p.seen = day; d.setDirty(); }
        return p;
    }

    public static UUID who(ServerPlayer p) {
        BizData.Biz b = Business.active(p);
        return b == null ? p.getUUID() : owner(b, p.getUUID());
    }
    private static UUID owner(BizData.Biz b, UUID otherwise) {
        for (var e : b.members.entrySet()) if (e.getValue() == BizData.OWNER) return e.getKey();
        return otherwise;
    }
    public static double value(MinecraftServer s, UUID u) { return of(s, u).v; }

    // ------------------------------------------------------------------ moving the bar
    static int level(double v) { int l = 0; for (int x : STEP) if (Math.abs(v) >= x) l++; return l * (v < 0 ? -1 : 1); }

    public static void move(MinecraftServer s, UUID u, double by, String why) {
        if (!on() || Math.abs(by) < 0.005) return;
        P p = of(s, u);
        double was = p.v;
        p.v = Math.max(-100, Math.min(100, was + by));
        long day = day(s);
        CompoundTag last = p.moves.isEmpty() ? null : p.moves.get(0);
        if (last != null && last.getLong("d") == day && last.getString("t").equals(why)) last.putDouble("a", last.getDouble("a") + p.v - was);
        else {
            CompoundTag m = new CompoundTag(); m.putLong("d", day); m.putDouble("a", p.v - was); m.putString("t", why);
            p.moves.add(0, m);
            while (p.moves.size() > 20) p.moves.remove(p.moves.size() - 1);
        }
        Data.get(s).setDirty();
        int a = level(was), b = level(p.v);
        ServerPlayer on = s.getPlayerList().getPlayer(u);
        if (a == b || on == null) return;
        int side = b != 0 ? Integer.signum(b) : Integer.signum(a), n = Math.abs(b);
        String text = n == 0 ? "Both sides see you as neutral again." : "You now stand " + Math.round(Math.abs(p.v)) + " " + sideName(side) + ". " + sideName(side) + ": " + GOOD[n - 1] + ". " + sideName(-side) + ": " + BAD[n - 1] + ".";
        on.sendSystemMessage(Component.literal("[Sides] " + text + " See Nations, Sides.").withStyle(Math.abs(b) > Math.abs(a) ? ChatFormatting.GOLD : ChatFormatting.GREEN));
    }

    public static void stand(MinecraftServer s, UUID u, String nation, int delta, String why) {
        if (delta == 0 || Nation.get(nation) == null) return;
        ServerPlayer on = s.getPlayerList().getPlayer(u);
        if (on != null) { Factions.addStanding(on, nation, delta, why); return; }
        FactionData d = Factions.data(s);
        int before = d.getStanding(u, nation);
        if (d.addStanding(u, nation, delta) != before) Diplo.reason(s, u, nation, delta, why);
    }

    private static double log2(double x) { return Math.log(x) / Math.log(2); }
    /** Anger over the arms sold in one day, at war and in peace. The first $5,000 a day go unnoticed in peace; many small sales count like one big one. */
    static double warAnger(double x) { return 10 * log2(1 + x / 15_000); }
    static double peaceAnger(double x) { return 6 * log2(1 + Math.max(0, x - 5_000) / 40_000); }
    private static double pull(double x) { return 4 * log2(1 + x / 50_000); }

    public record Hit(String nation, int points, boolean war) {}
    private record Plan(double side, List<Hit> angry, Map<String, Double> frac) {}

    private static boolean sidesAtWar(MinecraftServer s, int b) {
        for (Nation x : Nation.list()) if (bloc(s, x.id()) == b) for (Nation y : Nation.list()) if (bloc(s, y.id()) == -b && Trade.warring(x.id(), y.id())) return true;
        return false;
    }
    private static boolean rivals(String a, String b) {
        Nation x = Nation.get(a), y = Nation.get(b);
        return x != null && y != null && (Arrays.asList(x.rivals()).contains(b) || Arrays.asList(y.rivals()).contains(a));
    }
    /** What a sale of this size does, without doing it. The screens and the sale itself both come through here. */
    private static Plan plan(MinecraftServer s, P p, long day, String nation, long value) {
        int b = bloc(s, nation);
        double had = p.volDay == day ? p.vol.getOrDefault(key(s, nation), 0L) : 0, now = had + Math.max(0, value);
        boolean blocWar = b != 0 && sidesAtWar(s, b), war = false;
        List<Hit> hits = new ArrayList<>(); Map<String, Double> frac = new HashMap<>();
        for (Nation e : Nation.list()) {
            String id = e.id();
            if (id.equals(nation)) continue;
            double pts;
            boolean w = Trade.warring(nation, id);
            war |= w;
            if (w) pts = (warAnger(now) - warAnger(had)) * (0.6 + Policy.of(id).aggression() / 100.0);
            else if (b != 0 && bloc(s, id) == -b) pts = (peaceAnger(now) - peaceAnger(had)) * (rivals(nation, id) ? 1 : leads(id) ? 0.8 : 0.5) * (blocWar ? 1.5 : 1);
            else if (rivals(nation, id)) pts = (peaceAnger(now) - peaceAnger(had)) * 0.6;
            else continue;
            double sum = p.frac.getOrDefault(id, 0.0) + pts;
            int whole = (int) Math.floor(sum + 1e-9);
            frac.put(id, sum - whole);
            if (whole > 0) hits.add(new Hit(id, whole, w));
        }
        hits.sort((x, y) -> y.points() - x.points());
        return new Plan(b * (pull(now) - pull(had)) * (leads(nation) ? 1 : 0.8) * (war ? 1.5 : 1), hits, frac);
    }

    /** Arms worth this much went to a nation: its enemies hold it against the owner and the bar moves. Call once per sale, after the money. */
    public static void arms(ServerPlayer p, String nation, long value, String why) { arms(p.server, who(p), nation, value, why); }
    public static void arms(MinecraftServer s, UUID u, String nation, long value, String why) {
        if (value <= 0 || Nation.get(nation) == null) return;
        if (!on()) { for (String e : Trade.enemiesOf(nation)) stand(s, u, e, Trade.penaltyFor(e, value), "You armed their enemy"); return; }
        P p = of(s, u);
        long day = day(s);
        Plan plan = plan(s, p, day, nation, value);
        if (p.volDay != day) { p.volDay = day; p.vol.clear(); }
        p.vol.merge(key(s, nation), value, Long::sum); p.sold.merge(key(s, nation), value, Long::sum); p.open.merge(key(s, nation), value, Long::sum);
        p.frac.putAll(plan.frac());
        Data.get(s).setDirty();
        for (Hit h : plan.angry()) stand(s, u, h.nation(), -h.points(), h.war() ? "You armed their enemy in a war" : "Arms for " + Nation.shortName(nation));
        move(s, u, plan.side(), why);
        net.indcomplex.war.Campaign.sold(s, u, nation);   // 043 war: a promise not to
    }
    // 043 war: below
    /** Selling arms to one is an insult to the other. */
    public static boolean foes(String a, String b) { return foes(null, a, b); }
    public static boolean foes(MinecraftServer s, String a, String b) { return !a.equals(b) && (bloc(s, a) * bloc(s, b) < 0 || Factions.atWar(a, b)); }
    /** The other countries of its side. */
    public static List<String> friendsOf(MinecraftServer s, String nation) {
        List<String> out = new ArrayList<>();
        int b = bloc(s, nation);
        if (b != 0) for (Nation n : Nation.list()) if (!n.id().equals(nation) && bloc(s, n.id()) == b) out.add(n.id());
        return out;
    }
    public static boolean supports(ServerPlayer p, String nation) {
        return Embassy.isCitizen(p, nation) || Factions.data(p.server).getStanding(p.getUUID(), nation) >= 60 || p.getUUID().equals(who(p)) && friend(p, nation) >= 3;
    }
    /** Civil goods hardly move anything. */
    public static void civil(ServerPlayer p, String nation, long value) {
        if (value > 0) move(p.server, who(p), bloc(p.server, nation) * 0.3 * log2(1 + value / 50_000.0), "Civil goods for " + Nation.shortName(nation));
    }

    /** Shown before a sale: who will be angry, by how much, and where the bar goes. "" = nobody minds. */
    public static String warning(ServerPlayer p, String nation, long value) {
        if (Nation.get(nation) == null || value <= 0) return "";
        StringBuilder b = new StringBuilder();
        if (!on()) { for (String e : Trade.enemiesOf(nation)) b.append(b.isEmpty() ? "Angers " : ", ").append(Nation.shortName(e)).append(' ').append(Trade.penaltyFor(e, value)); return b.toString(); }
        Plan plan = plan(p.server, of(p.server, who(p)), day(p.server), nation, value);
        for (Hit h : plan.angry()) b.append(b.isEmpty() ? "Angers " : ", ").append(Nation.shortName(h.nation())).append(" -").append(h.points()).append(h.war() ? " (war)" : "");
        String word = net.indcomplex.war.Campaign.breaks(p.server, p.getUUID(), nation);   // 043 war
        if (!word.isEmpty()) b.append(b.isEmpty() ? "" : ". ").append(word);
        if (Math.abs(plan.side()) >= 0.5) b.append(b.isEmpty() ? "" : ". ").append("You go ").append(num(Math.abs(plan.side()))).append(' ').append(sideName(bloc(p.server, nation)));
        return b.toString();
    }
    private static String num(double d) { return String.format(Locale.ROOT, "%.1f", d); }

    /** From Factions.addStanding: attacks, treaties and war work also move the bar. Arms sales move it themselves. */
    static void felt(ServerPlayer p, String nation, int delta, String why) {
        int b = bloc(p.server, nation);
        if (b == 0 || why == null || !on()) return;
        String w = why.toLowerCase(Locale.ROOT);
        double f;
        if (delta < 0 && (w.startsWith("attacked") || w.startsWith("killed") || w.startsWith("sank") || w.startsWith("destroyed") || w.startsWith("robbed") || w.startsWith("became a citizen") || w.startsWith("declared war"))) f = 0.5;
        else if (delta > 0 && (w.startsWith("naval contract") || w.startsWith("financed their war"))) f = 0.5;
        else if (w.startsWith("trade deal") || w.startsWith("brokered") || w.startsWith("carried their letter") || w.startsWith("delivered a letter") || w.contains("caught gun running") || w.startsWith("false flag")) f = 0.3;
        else return;
        move(p.server, p.getUUID(), b * delta * f, why + " (" + Nation.shortName(nation) + ")");
    }

    /** 0 = open, 1 cool, 2 arms shut, 3 sanctions, 4 offers frozen, 5 ports shut. */
    public static int stage(MinecraftServer s, UUID u, String nation) {
        int b = bloc(s, nation);
        if (b == 0 || !on()) return 0;
        P p = of(s, u);
        int st = Factions.data(s).getStanding(u, nation), a = Math.max(0, level(-b * p.v)), k = 0;
        if (a > 0 && a < PORTS && st >= 40) a--;   // a good name with this one nation softens it by a step
        if (p.sold.getOrDefault(foes(s, nation), 0L) >= KNOWN_DEALER) k = st <= -85 ? 5 : st <= -70 ? 4 : st <= -60 ? 3 : st <= -45 ? 2 : st <= -25 ? 1 : 0;
        int r = Math.max(a, k);
        if (r > 0 && p.grace.getOrDefault(nation, -1L) >= day(s)) r--;
        return r;
    }
    public static int stage(ServerPlayer p, String nation) { return bloc(p.server, nation) == 0 ? 0 : stage(p.server, who(p), nation); }
    public static int friend(ServerPlayer p, String nation) {
        int b = bloc(p.server, nation);
        return b == 0 || !on() || stage(p, nation) > 0 ? 0 : Math.max(0, level(b * of(p.server, who(p)).v));
    }
    public static double pay(ServerPlayer p, String nation) { int st = stage(p, nation); return st > 0 ? MALUS[st] : BONUS[friend(p, nation)]; }
    static String shut(int stage, String kind, int index) {
        boolean arms = kind.equals("arms") || kind.equals("war");
        return stage >= SANCTIONS ? "Sanctions: they sign nothing with you." : stage == ARMS_SHUT && arms ? "They buy no arms from you now." : stage == 1 && arms && index == 3 ? "They keep this one for their friends." : "";
    }
    /** Gifts do not wipe out arms for the enemy: the ways back are on the Sides page. */
    static boolean noGifts(ServerPlayer p, String nation) {
        return stage(p, nation) > 0 || bloc(p.server, nation) != 0 && on() && of(p.server, who(p)).open.getOrDefault(foes(p.server, nation), 0L) > 0 && Factions.data(p.server).getStanding(who(p), nation) < 0;
    }
    public static final String NO_GIFTS = "No gifts from someone who arms their enemy. See Nations, Sides for the ways back.";

    /** The nation behind a company of the market, or null. */
    public static String nationOf(String company) {
        if (company == null) return null;
        DefCo.Co co = DefCo.get(company);
        if (co != null) return co.nation();
        for (Nation n : Nation.list()) if (company.equals(n.id()) || company.startsWith(n.id() + "_")) return n.id();
        return null;
    }
    public static String frozen(ServerPlayer p, String company) {
        String n = nationOf(company);
        return n != null && stage(p, n) >= FROZEN ? Nation.shortName(n) + " froze its offers to you (see Nations, Sides)" : "";
    }
    public static boolean refuses(ServerPlayer p, String company) { String n = nationOf(company); return n != null && stage(p, n) >= SANCTIONS; }
    /** Nations whose ports take no new cargo of this shipping account (a player's id or "biz:id"). */
    public static Set<String> portsShut(MinecraftServer s, String account) {
        if (s == null || !on()) return Set.of();
        UUID u;
        try {
            if (account.startsWith("biz:")) { BizData.Biz b = BizData.get(s).biz.get(account.substring(4)); u = b == null ? null : owner(b, null); }
            else u = UUID.fromString(account);
        } catch (IllegalArgumentException e) { return Set.of(); }
        if (u == null) return Set.of();
        Set<String> out = new HashSet<>();
        for (Nation n : Nation.list()) if (stage(s, u, n.id()) >= PORTS) out.add(n.id());
        return out;
    }

    private static final Set<String> ARMS = new HashSet<>();
    /** Weapons, armor and what only an army uses. Metals, trucks and plain parts are civil goods. */
    public static boolean isArms(String id) {
        if (ARMS.isEmpty()) {
            Set<String> a = new HashSet<>();
            for (DefCo.Cat c : List.of(DefCo.Cat.SMALL_ARMS, DefCo.Cat.ARMOR, DefCo.Cat.MISSILES)) a.addAll(c.items);
            a.removeAll(DefCo.Cat.METALS.items);
            ARMS.addAll(a);
        }
        if (ARMS.contains(id)) return true;
        if (!id.startsWith("indcomplex:")) return false;
        String p = id.substring(11);
        for (String w : new String[]{"rifle", "pistol", "shotgun", "smg", "minigun", "machine_gun", "_ammo", "grenade", "missile", "torpedo", "warhead", "rocket_launcher", "rpg", "apc", "ifv", "armored", "turret", "ciws", "howitzer", "mortar", "autocannon",
                "gunboat", "patrol_boat", "corvette", "frigate", "destroyer", "cruiser", "attack_helicopter", "fighter", "stealth", "recon_uav", "track_drive", "interceptor", "sam_"}) if (p.contains(w)) return true;
        return p.equals("tank") || p.equals("mini_tank") || p.equals("carbine");
    }

    // ------------------------------------------------------------------ the ways back
    private static final long AID = 25_000, TALK = 5_000;
    private static long fine(MinecraftServer s, P p, String nation) { return Math.max(20_000, Math.min(2_000_000, Math.round(p.open.getOrDefault(foes(s, nation), 0L) * 0.05 / 100) * 100)); }
    private static Diplomacy.Contract goods(ServerPlayer p, String nation) { return Diplomacy.contracts(p, nation).get(0); }
    private static long wait(P p, String what, String nation, long day) { return Math.max(0, p.used.getOrDefault(what + "|" + nation, Long.MIN_VALUE / 2) - day); }

    /** One of the four ways back, for the page: what it costs, what it does, and why not now. */
    private static CompoundTag way(ServerPlayer sp, P p, String nation, String what) {
        long day = day(sp.server);
        int b = bloc(sp.server, nation), st = Factions.data(sp.server).getStanding(who(sp), nation);
        double wrong = Math.max(0, -b * p.v);
        CompoundTag c = new CompoundTag();
        String label, effect, no = ""; long cost = 0;
        switch (what) {
            case "side_goods" -> {
                var g = goods(sp, nation); int n = g.count() * 2, have = Diplomacy.count(sp, g.item());
                label = "Civil goods"; effect = n + " " + itemName(g.item()) + ": +4" + (b == 0 ? "" : ", 2 " + sideName(b));
                if (have < n) no = "You have " + have + " of " + n + " in your inventory.";
            }
            case "side_aid" -> { label = "Aid"; cost = AID; effect = "+6" + (b == 0 ? "" : ", 3 " + sideName(b)); }
            case "side_fine" -> {
                label = "Pay a fine"; cost = fine(sp.server, p, nation);
                int up = Math.min(15, Math.max(0, -st)); double back = Math.min(10, wrong);
                effect = "+" + up + (back > 0 ? ", " + num(back) + " back" : "") + ", old deals settled";
                if (up == 0 && back == 0) no = "They hold nothing against you.";
            }
            default -> { label = "Embassy talk"; cost = TALK; effect = "+3, one step milder, 3 days"; if (stage(sp, nation) == 0 && st >= 0) no = "Nothing to talk about: they treat you well."; }
        }
        long w = wait(p, what, nation, day);
        if (w > 0) no = "Again in " + w + (w == 1 ? " day." : " days.");
        else if (Factions.provokedPublic(sp, nation)) no = "Their guards are angry at you. Wait.";
        else if (no.isEmpty() && Hooks.balance.balance(sp) < cost) no = "You need $" + String.format(Locale.ROOT, "%,d", cost) + ".";
        c.putString("id", what); c.putString("label", label); c.putLong("cost", cost); c.putString("effect", effect); c.putString("no", no);
        return c;
    }
    private static String itemName(String id) { return new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(id))).getHoverName().getString(); }
    static final List<String> WAYS = List.of("side_goods", "side_aid", "side_fine", "side_talk");

    /** A button of the page. Returns the line for the player. */
    static String act(ServerPlayer sp, String what, String nation) {
        Nation n = Nation.get(nation);
        if (n == null || !WAYS.contains(what) || !on()) return "That is not possible.";
        nation = n.id();
        UUID u = who(sp);
        P p = of(sp.server, u);
        CompoundTag c = way(sp, p, nation, what);
        if (!c.getString("no").isEmpty()) return c.getString("no");
        long cost = c.getLong("cost"), day = day(sp.server);
        int b = bloc(sp.server, nation), st = Factions.data(sp.server).getStanding(u, nation), days = 1;
        if (what.equals("side_goods")) { var g = goods(sp, nation); Diplomacy.take(sp, g.item(), g.count() * 2); }
        else if (!Hooks.charge.charge(sp, cost, c.getString("label") + ": " + n.name())) return "The payment was refused.";
        switch (what) {
            case "side_goods" -> { stand(sp.server, u, nation, 4, "Civil goods"); move(sp.server, u, b * 2, "Civil goods for " + Nation.shortName(nation)); }
            case "side_aid" -> { stand(sp.server, u, nation, 6, "Aid"); move(sp.server, u, b * 3, "Aid for " + Nation.shortName(nation)); }
            case "side_fine" -> {
                stand(sp.server, u, nation, Math.min(15, Math.max(0, -st)), "Paid a fine");
                move(sp.server, u, b * Math.min(10, Math.max(0, -b * p.v)), "Fine paid to " + Nation.shortName(nation));
                p.open.remove(foes(sp.server, nation)); p.sold.remove(foes(sp.server, nation)); days = 5;
            }
            default -> { stand(sp.server, u, nation, 3, "Embassy talk"); p.grace.put(nation, day + 2); days = 6; }
        }
        p.used.put(what + "|" + nation, day + days);
        Data.get(sp.server).setDirty();
        return n.name() + " accepted. " + c.getString("label") + ": done.";
    }

    // ------------------------------------------------------------------ the page
    static CompoundTag page(ServerPlayer sp) {
        CompoundTag t = new CompoundTag();
        t.putBoolean("on", on());
        if (!on()) return t;
        UUID u = who(sp);
        P p = of(sp.server, u);
        t.putDouble("v", p.v);
        if (!u.equals(sp.getUUID())) { BizData.Biz b = Business.active(sp); if (b != null) t.putString("for", b.name + " counts for its owner, " + b.nameOf(u) + "."); }
        int l = level(p.v), n = Math.abs(l), side = p.v < 0 ? -1 : 1;
        List<String> next = new ArrayList<>();
        if (n == 0) for (int b : new int[]{1, -1}) next.add("At 20 " + sideName(b) + ": " + sideName(b) + " " + GOOD[0] + "; " + sideName(-b) + " " + BAD[0] + ".");
        else {
            if (n < 5) next.add("At " + STEP[n] + " " + sideName(side) + ": " + sideName(side) + " " + GOOD[n] + "; " + sideName(-side) + " " + (n >= 2 ? "adds " : "") + BAD[n] + ".");
            else next.add("There is no step above this one.");
            next.add("Below " + STEP[n - 1] + ": " + sideName(-side) + " drops this: " + BAD[n - 1] + ".");
        }
        ListTag nx = new ListTag(); for (String x : next) nx.add(StringTag.valueOf(x)); t.put("next", nx);
        ListTag mv = new ListTag(); for (CompoundTag m : p.moves) mv.add(m.copy()); t.put("moves", mv);
        CompoundTag ns = new CompoundTag();
        for (Nation x : Nation.list()) {
            CompoundTag c = new CompoundTag();
            int st = stage(sp, x.id()), fr = friend(sp, x.id()), b = bloc(sp.server, x.id());
            c.putInt("b", b); c.putInt("bad", st); c.putInt("good", fr);
            c.putString("sideLabel", allianceLabel(sp.server, x.id()));
            c.putString("word", b == 0 ? allianceLabel(sp.server, x.id()) : st > 0 ? BAD_WORD[st] : GOOD_WORD[fr]);
            c.putInt("st", Factions.data(sp.server).getStanding(u, x.id()));
            String now;
            if (b == 0) now = allianceLabel(sp.server, x.id()) + ". Belongs to neither alliance; only its own standing counts.";
            else if (st > 0) {
                StringBuilder w = new StringBuilder("Quartermaster and arms orders pay you " + Math.round((1 - MALUS[st]) * 100) + "% less");
                w.append(st == 1 ? ", one arms order held back" : ". Arms shops shut");
                if (st >= SANCTIONS) w.append(", sanctions"); if (st >= FROZEN) w.append(", offers frozen"); if (st >= PORTS) w.append(", ports closed");
                now = w.append('.').toString();
            } else now = fr > 0 ? "Quartermaster and arms orders pay you " + Math.round((BONUS[fr] - 1) * 100) + "% more" + (fr >= 2 ? " and has a big arms order for you daily." : ".") : "Trades with you like with anyone.";
            if (p.grace.getOrDefault(x.id(), -1L) >= day(sp.server)) now += " Milder after your talk.";
            c.putString("now", now);
            ListTag ws = new ListTag(); for (String w : WAYS) ws.add(way(sp, p, x.id(), w)); c.put("ways", ws);
            ns.put(x.id(), c);
        }
        t.put("n", ns);
        return t;
    }
}
