/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.factions;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public final class Diplo {
    private Diplo() {}

    /** Client sets this at setup; the packet handler calls it (keeps client classes out of this class). */
    public static volatile Consumer<CompoundTag> clientState = t -> {};

    public record ReqPayload(String action, String a, String b) implements CustomPacketPayload {
        public static final Type<ReqPayload> TYPE = new Type<>(Reg.id("dip_req"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ReqPayload> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, ReqPayload::action, ByteBufCodecs.STRING_UTF8, ReqPayload::a, ByteBufCodecs.STRING_UTF8, ReqPayload::b, ReqPayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record StatePayload(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<StatePayload> TYPE = new Type<>(Reg.id("dip_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, StatePayload> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, StatePayload::tag, StatePayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    // ------------------------------------------------------------------ saved relations
    public static final class Rel extends SavedData {
        final Map<String, Integer> rel = new HashMap<>();
        final Map<String, Long> truce = new HashMap<>();          // pair -> day the truce ends
        final Map<UUID, Map<String, List<String>>> reasons = new HashMap<>();
        final Map<String, Integer> fin = new HashMap<>();         // nation -> times financed during the current war
        final Map<UUID, Mission> missions = new HashMap<>();
        String lastWar = "";
        // 043 sides: saved alliance blocs, drift tracking, war alliance call, and one-time old-world migration
        boolean blocMigrated;
        final Map<String, Integer> alliance = new HashMap<>();    // nation -> +1 West, -1 East, 0 middle/outside
        final Map<String, Integer> driftDays = new HashMap<>();   // consecutive days below 0 (leave) or above 40 (join)
        String warAggressor = "";
        long warStartDay = -1, warCallDay = -1, allianceDay = -1;
        static Rel get(ServerLevel ow) { return ow.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Rel::new, Rel::load, null), "indcomplex_relations"); }
        static Rel load(CompoundTag t, HolderLookup.Provider r) {
            Rel x = new Rel();
            CompoundTag a = t.getCompound("rel"); for (String k : a.getAllKeys()) x.rel.put(k, a.getInt(k));
            CompoundTag b = t.getCompound("truce"); for (String k : b.getAllKeys()) x.truce.put(k, b.getLong(k));
            CompoundTag f = t.getCompound("fin"); for (String k : f.getAllKeys()) x.fin.put(k, f.getInt(k));
            x.lastWar = t.getString("lastWar");
            x.blocMigrated = t.getBoolean("blocMig");
            CompoundTag al = t.getCompound("alliance"); for (String k : al.getAllKeys()) x.alliance.put(k, al.getInt(k));
            CompoundTag dr = t.getCompound("drift"); for (String k : dr.getAllKeys()) x.driftDays.put(k, dr.getInt(k));
            x.warAggressor = t.getString("warAgg");
            x.warStartDay = t.contains("warStart") ? t.getLong("warStart") : -1;
            x.warCallDay = t.contains("warCall") ? t.getLong("warCall") : -1;
            x.allianceDay = t.contains("allDay") ? t.getLong("allDay") : -1;
            CompoundTag ms = t.getCompound("missions");
            for (String u : ms.getAllKeys()) { CompoundTag m = ms.getCompound(u); try { x.missions.put(UUID.fromString(u), new Mission(m.getString("from"), m.getString("to"), m.getBoolean("peace"), m.getLong("dl"), m.contains("paused") ? m.getLong("paused") : -1)); } catch (Exception ignored) {} }
            CompoundTag rs = t.getCompound("reasons");
            for (String u : rs.getAllKeys()) {
                Map<String, List<String>> m = new HashMap<>(); CompoundTag nn = rs.getCompound(u);
                for (String n : nn.getAllKeys()) { List<String> l = new ArrayList<>(); ListTag lt = nn.getList(n, Tag.TAG_STRING); for (int i = 0; i < lt.size(); i++) l.add(lt.getString(i)); m.put(n, l); }
                try { x.reasons.put(UUID.fromString(u), m); } catch (Exception ignored) {}
            }
            return x;
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
            CompoundTag a = new CompoundTag(); for (var e : rel.entrySet()) a.putInt(e.getKey(), e.getValue()); t.put("rel", a);
            CompoundTag b = new CompoundTag(); for (var e : truce.entrySet()) b.putLong(e.getKey(), e.getValue()); t.put("truce", b);
            CompoundTag f = new CompoundTag(); for (var e : fin.entrySet()) f.putInt(e.getKey(), e.getValue()); t.put("fin", f);
            t.putString("lastWar", lastWar);
            t.putBoolean("blocMig", blocMigrated);
            CompoundTag al = new CompoundTag(); for (var e : alliance.entrySet()) al.putInt(e.getKey(), e.getValue()); t.put("alliance", al);
            CompoundTag dr = new CompoundTag(); for (var e : driftDays.entrySet()) dr.putInt(e.getKey(), e.getValue()); t.put("drift", dr);
            t.putString("warAgg", warAggressor);
            t.putLong("warStart", warStartDay); t.putLong("warCall", warCallDay); t.putLong("allDay", allianceDay);
            CompoundTag ms = new CompoundTag();
            for (var e : missions.entrySet()) { CompoundTag m = new CompoundTag(); m.putString("from", e.getValue().from()); m.putString("to", e.getValue().to()); m.putBoolean("peace", e.getValue().peace()); m.putLong("dl", e.getValue().deadline()); if (e.getValue().paused() >= 0) m.putLong("paused", e.getValue().paused()); ms.put(e.getKey().toString(), m); }
            t.put("missions", ms);
            CompoundTag rs = new CompoundTag();
            for (var e : reasons.entrySet()) { CompoundTag nn = new CompoundTag(); for (var m : e.getValue().entrySet()) { ListTag lt = new ListTag(); for (String s : m.getValue()) lt.add(StringTag.valueOf(s)); nn.put(m.getKey(), lt); } rs.put(e.getKey().toString(), nn); }
            t.put("reasons", rs);
            return t;
        }
    }

    static String key(String a, String b) { return a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a; }
    /** Saved alliance (+1 West, -1 East, 0 middle/outside); leaders never change. */
    static int allianceOf(Rel r, String id) {
        if (id == null || DUST.equals(id)) return 0;
        if (Sides.leads(id)) return Sides.defaultBloc(id);
        return r == null ? Sides.defaultBloc(id) : r.alliance.getOrDefault(id, Sides.defaultBloc(id));
    }
    static int allianceOf(MinecraftServer s, String id) {
        if (id == null || DUST.equals(id)) return 0;
        if (Sides.leads(id) || s == null || s.overworld() == null) return Sides.defaultBloc(id);
        return allianceOf(Rel.get(s.overworld()), id);
    }
    /** Pre-043 baseline, used once to shift standing worlds smoothly onto the alliance baselines. */
    static int oldBaseline(String a, String b) {
        if (DUST.equals(a) || DUST.equals(b)) return baseline(null, a, b);
        String k = key(a, b);
        return switch (k) {
            case "red_mesa|saltmarsh" -> 65;
            case "ironhaven|ostrand" -> 62;
            case "valemont|verdant" -> 30;
            case "brinehold|red_mesa" -> 20;
            case "kaldera|sunreach", "ironhaven|kaldera", "ostrand|valemont", "ironhaven|valemont", "brinehold|ironhaven", "brinehold|saltmarsh", "red_mesa|verdant" -> -40;
            case "ironhaven|tarnfell", "sunreach|verdant" -> 25;
            default -> 0;
        };
    }
    /** Where a pair settles when nobody interferes: allies +75, West/East leaders -50, other cross-bloc -35, middle -15 to either bloc. */
    static int baseline(String a, String b) { return baseline(null, a, b); }
    static int baseline(Rel r, String a, String b) {
        if (DUST.equals(a) || DUST.equals(b)) {
            String o = DUST.equals(a) ? b : a;
            return switch (o) { case "red_mesa" -> -100; case "ostrand" -> -60; case "valemont" -> -35; case "verdant" -> -30; case "brinehold" -> -20; case "saltmarsh" -> 25; case "kaldera" -> -30; case "sunreach" -> -10; default -> 0; };
        }
        Nation na = Nation.get(a), nb = Nation.get(b);
        if (na == null || nb == null) return 0;
        int ba = allianceOf(r, a), bb = allianceOf(r, b);
        if (ba != 0 && ba == bb) return 75;                                     // same alliance
        if (ba != 0 && bb != 0 && ba == -bb) return Sides.leads(a) && Sides.leads(b) ? -50 : -35;
        String k = key(a, b);
        if (k.equals("red_mesa|saltmarsh")) return 65;
        if (k.equals("brinehold|red_mesa")) return 20;
        if (a.equals("tarnfell") || b.equals("tarnfell")) return 5;
        if (Arrays.asList(na.rivals()).contains(b) || Arrays.asList(nb.rivals()).contains(a)) return -40;
        if (a.equals("brinehold") && nb.coastal() || b.equals("brinehold") && na.coastal()) return -20;
        boolean midA = a.equals("red_mesa") || a.equals("saltmarsh"), midB = b.equals("red_mesa") || b.equals("saltmarsh");
        if (midA && bb != 0 || midB && ba != 0) return -15;                     // middle nations can fight either side
        return 0;
    }
    /** One-time migration for existing worlds: shifts saved non-war pairs by (newBaseline - oldBaseline), clamped -90..90. */
    static void migrateBlocs(MinecraftServer s, Rel r) {
        if (r.blocMigrated) return;
        r.blocMigrated = true;
        if (!r.rel.isEmpty()) {
            FactionData d = s == null ? null : Factions.data(s);
            List<Nation> ns = Nation.list();
            for (int i = 0; i < ns.size(); i++) for (int j = i + 1; j < ns.size(); j++) {
                String a = ns.get(i).id(), b = ns.get(j).id(), k = key(a, b);
                if (!r.rel.containsKey(k)) continue;
                if (d != null && d.warBetween(a, b)) continue;
                int cur = r.rel.get(k);
                int shifted = Math.max(-90, Math.min(90, cur + baseline(r, a, b) - oldBaseline(a, b)));
                int ba = allianceOf(r, a), bb = allianceOf(r, b);
                if (ba != 0 && ba == bb) shifted = Math.max(-20, shifted);
                r.rel.put(k, shifted);
            }
        }
        r.setDirty();
    }
    public static int relation(Rel r, String a, String b) { return r.rel.getOrDefault(key(a, b), baseline(r, a, b)); }
    static void setRel(Rel r, String a, String b, int v) {
        int ba = allianceOf(r, a), bb = allianceOf(r, b);
        int floor = ba != 0 && ba == bb ? -20 : -100;   // a bloc never fights itself
        r.rel.put(key(a, b), Math.max(floor, Math.min(100, v)));
        r.setDirty();
    }
    static void addRel(Rel r, String a, String b, int d) { setRel(r, a, b, relation(r, a, b) + d); }
    /** Called by Factions.startWar so alliance calls know who attacked whom. */
    static void onWarStarted(MinecraftServer s, String aggressor, String defender) {
        if (s == null || s.overworld() == null) return;
        Rel r = Rel.get(s.overworld());
        long day = net.indcomplex.core.Days.of(s.overworld());
        r.warAggressor = aggressor == null ? "" : aggressor;
        r.warStartDay = day;
        r.warCallDay = day;
        r.setDirty();
        if (!Sides.on() || aggressor == null || defender == null) return;
        int bd = allianceOf(r, defender), ba = allianceOf(r, aggressor);
        if (bd == 0 || bd == ba) return;
        List<String> allies = new ArrayList<>();
        for (Nation n : Nation.list()) if (!n.id().equals(defender) && !n.id().equals(aggressor) && allianceOf(r, n.id()) == bd) allies.add(n.name());
        if (!allies.isEmpty()) {
            Hooks.postNews.post(s.overworld(), "war", Component.literal(String.join(" and ", allies) + " warned " + Nation.get(aggressor).name() + " over its attack on " + Nation.get(defender).name() + " (1 day to stand down)."), null);
        }
    }
    /** Daily alliance call (allies of an attacked member escalate -20/day after 1 day) and dynamic alliance shifts (5 days <0 to leave, 10 days >40 to join). */
    static void allianceStep(MinecraftServer s, FactionData d, Rel r, long day) {
        if (!Sides.on()) return;
        if (d.atWar() && !r.warAggressor.isEmpty() && day > r.warStartDay && day != r.warCallDay) {
            String agg = r.warAggressor;
            String def = d.warA.equals(agg) ? d.warB : d.warB.equals(agg) ? d.warA : "";
            int bd = allianceOf(r, def), ba = allianceOf(r, agg);
            if (!def.isEmpty() && bd != 0 && bd != ba) {
                for (Nation n : Nation.list()) {
                    String id = n.id();
                    if (id.equals(def) || id.equals(agg) || id.equals("tarnfell")) continue;
                    if (allianceOf(r, id) == bd) addRel(r, id, agg, -20);
                }
            }
            r.warCallDay = day;
            r.setDirty();
        }
        if (day == r.allianceDay) return;
        r.allianceDay = day;
        for (Nation n : Nation.list()) {
            String id = n.id();
            if (Sides.leads(id) || id.equals("tarnfell") || id.equals("brinehold")) continue;
            int b = allianceOf(r, id);
            if (b != 0) {
                String leader = b > 0 ? "valemont" : "ostrand";
                if (relation(r, id, leader) < 0) {
                    int days = r.driftDays.merge("leave:" + id, 1, Integer::sum);
                    if (days >= 5) {
                        r.alliance.put(id, 0);
                        r.driftDays.remove("leave:" + id);
                        Hooks.postNews.post(s.overworld(), "town", Component.literal(n.name() + " has left the " + (b > 0 ? "Western" : "Eastern") + " alliance after days of strained ties with " + Nation.get(leader).name() + "."), null);
                    }
                } else r.driftDays.remove("leave:" + id);
            } else {
                int rw = relation(r, id, "valemont"), re = relation(r, id, "ostrand");
                int target = rw > 40 && rw >= re ? 1 : re > 40 && re > rw ? -1 : 0;
                if (target != 0) {
                    String k = "join:" + id + ":" + target;
                    r.driftDays.remove("join:" + id + ":" + (-target));
                    int days = r.driftDays.merge(k, 1, Integer::sum);
                    if (days >= 10) {
                        r.alliance.put(id, target);
                        r.driftDays.remove(k);
                        Hooks.postNews.post(s.overworld(), "town", Component.literal(n.name() + " has joined the " + (target > 0 ? "Western" : "Eastern") + " alliance."), null);
                    }
                } else {
                    r.driftDays.remove("join:" + id + ":1");
                    r.driftDays.remove("join:" + id + ":-1");
                }
            }
        }
        r.setDirty();
    }
    /** An attack on a player's site in b by a: war now, or (one war at a time) relations 30 worse. False = nothing changed. */
    public static boolean playerWar(MinecraftServer s, String a, String b) {
        if (!FactionConfig.WARS_ENABLED.get() || a.equals(b) || Nation.get(a) == null || Nation.get(b) == null) return false;
        Rel r = Rel.get(s.overworld());
        if (truce(r, a, b, net.indcomplex.core.Days.of(s.overworld()))) return false;
        FactionData d = Factions.data(s);
        if (d.warBetween(a, b)) return false;
        if (d.atWar()) addRel(r, a, b, -30);
        else Factions.startWar(s, a, b);
        return true;
    }
    static boolean truce(Rel r, String a, String b, long day) { return r.truce.getOrDefault(key(a, b), 0L) > day; }

    // ------------------------------------------------------------------ actions table (what the page shows before you confirm)
    record Act(String id, String label, int cost, int minStanding, int cooldownMin, int caught, String how) {}
    static final List<Act> ACTS = List.of(
            new Act("gift", "Send a gift", 400, -100, 2, 0, "Pay $400 to the first nation. Standing +6 with it."),
            new Act("letter_peace", "Carry a peace letter", 0, -20, 5, 0, "Take a letter from the first nation to the capital of the second (about 20 min). Relations +12, pays $800."),
            new Act("letter_threat", "Carry a threat letter", 0, -20, 5, 0, "Same trip, but the letter is an insult. Relations -12, pays $800."),
            new Act("trade", "Broker a trade deal", 1500, 25, 5, 0, "Needs good standing with both. Pay $1500. Relations +15."),
            new Act("truce", "Broker a truce", 3000, 30, 10, 0, "Both must be at war and like you. Pay $3000. 65% they accept, more with high standing."),
            new Act("finance", "Finance the first side", 2000, 0, 3, 0, "At war only. Pay $2000. Standing up with it, down with its enemy. After 3 payments the other side collapses."),
            new Act("rumour", "Spread a rumour", 300, -100, 3, 20, "Tell the first nation lies about the second. Relations -8. 20% you are caught: standing -15."),
            new Act("falseflag", "Stage a false flag", 1500, -100, 10, 40, "Attack a convoy of the second nation in the first one's uniform. Relations -25. 40% you are caught: standing -30 with both and your name in the news.")
    );
    static Act act(String id) { for (Act a : ACTS) if (a.id().equals(id)) return a; return null; }

    private static final Map<String, Long> COOLDOWN = new ConcurrentHashMap<>();   // uuid:action -> server tick when ready
    record Mission(String from, String to, boolean peace, long deadline, long paused) {}   // deadline = overworld game time, before time away
    private static long due(MinecraftServer s, UUID who, Mission m) { return net.indcomplex.manage.AwayClock.due(s, who, m.deadline(), m.paused()); }
    private static Map<UUID, Mission> missionMap(MinecraftServer s) { return Rel.get(s.overworld()).missions; }
    private static final Random RNG = new Random();

    // ------------------------------------------------------------------ setup
    public static void init(IEventBus modBus) {
        modBus.addListener(Diplo::register);
        NeoForge.EVENT_BUS.addListener(Diplo::tick);
        NeoForge.EVENT_BUS.addListener(Diplo::commands);
    }

    private static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(StatePayload.TYPE, StatePayload.CODEC, (p, ctx) -> ctx.enqueueWork(() -> clientState.accept(p.tag())));
        r.playToServer(ReqPayload.TYPE, ReqPayload.CODEC, (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> request(sp, p.action(), p.a(), p.b())); });
    }

    /** Called from Factions.addStanding: remembers why standing changed (last 5 per player and nation). */
    static void reason(ServerPlayer p, String nation, int delta, String why) { reason(p.server, p.getUUID(), nation, delta, why); }
    static void reason(MinecraftServer s, UUID who, String nation, int delta, String why) {
        try {
            Rel r = Rel.get(s.overworld());
            long day = net.indcomplex.core.Days.of(s.overworld());
            List<String> l = r.reasons.computeIfAbsent(who, k -> new HashMap<>()).computeIfAbsent(nation, k -> new ArrayList<>());
            l.add(0, (delta > 0 ? "+" : "") + delta + "  " + (why == null || why.isEmpty() ? "Changed" : why) + "  (day " + day + ")");
            while (l.size() > 5) l.remove(l.size() - 1);
            r.setDirty();
        } catch (Exception ignored) {}
    }

    // ------------------------------------------------------------------ world tick: drift, war sync, missions
    private static void tick(ServerTickEvent.Post e) {
        MinecraftServer s = e.getServer();
        int t = s.getTickCount();
        if (t % 20 == 0 && !missionMap(s).isEmpty()) missions(s);
        if (t % 100 == 37 && Factions.lastData != null) { gunLaw(s); }
        if (t % 100 == 71 && Factions.lastData != null) domestic(s);
        if (t % 1200 != 600) return;
        worldStep(s);
    }

    static void worldStep(MinecraftServer s) {
        if (Factions.lastData == null || s.overworld() == null) return;
        FactionData d = Factions.data(s);
        Rel r = Rel.get(s.overworld());
        migrateBlocs(s, r);
        long day = net.indcomplex.core.Days.of(s.overworld());
        allianceStep(s, d, r, day);
        // war sync: a war that started or ended anywhere (random, command, truce) moves the numbers
        String now = d.atWar() ? key(d.warA, d.warB) : "";
        if (!now.equals(r.lastWar)) {
            if (!now.isEmpty()) { setRel(r, d.warA, d.warB, -100); r.fin.clear(); }
            else if (!r.lastWar.isEmpty()) {
                String[] p = r.lastWar.split("\\|");
                setRel(r, p[0], p[1], -50); r.truce.put(r.lastWar, day + 3); r.fin.clear();
            }
            r.lastWar = now; r.setDirty();
        }
        List<String> ids = ids();
        for (int i = 0; i < ids.size(); i++) for (int j = i + 1; j < ids.size(); j++) {
            String a = ids.get(i), b = ids.get(j);
            if (!now.isEmpty() && now.equals(key(a, b))) continue;
            int v = relation(r, a, b), base = baseline(r, a, b);
            if (isExtra(a) || isExtra(b)) { if (v != base && RNG.nextInt(3) == 0) setRel(r, a, b, v + (v < base ? 1 : -1)); continue; }
            if (v != base && RNG.nextInt(100) < 45 - (pol(a).aggression() + pol(b).aggression()) / 4) setRel(r, a, b, v + (v < base ? 1 : -1));
        }
        // now and then something small happens between two nations (keeps the world moving without a player)
        List<Nation> ns = Nation.list();
        if (RNG.nextInt(8) == 0 && now.isEmpty()) {
            Nation a = ns.get(RNG.nextInt(ns.size())), b = ns.get(RNG.nextInt(ns.size()));
            if (a != b) {
                int agg = pol(a.id()).aggression();
                int dlt = RNG.nextInt(7) - 3 - (RNG.nextInt(100) < agg ? 2 : 0) + (pol(a.id()).aggression() < 30 && RNG.nextBoolean() ? 1 : 0);
                addRel(r, a.id(), b.id(), dlt);
                if (dlt <= -3) Hooks.postNews.post(s.overworld(), "town", Component.literal(a.leader() + " of " + a.name() + " " + statement(a, b)), null);
                else if (dlt >= 3 && pol(a.id()).aggression() < 40) Hooks.postNews.post(s.overworld(), "town", Component.literal(a.leader() + " of " + a.name() + " welcomed envoys from " + b.name() + "."), null);
            }
        }
        // peaceful nations offer a truce while a war goes on; the arms exporter profits from it
        if (!now.isEmpty()) {
            Nation wa = Nation.get(d.warA), wb = Nation.get(d.warB);
            Nation dove = pol(wa.id()).aggression() <= pol(wb.id()).aggression() ? wa : wb, other = dove == wa ? wb : wa;
            if (pol(dove.id()).aggression() <= 25 && d.warEnd - day <= 3 && RNG.nextInt(4) == 0) {
                String x = d.warA, y = d.warB; d.warA = ""; d.warB = ""; d.nextWarCheck = day + 3; d.setDirty();
                s.getPlayerList().broadcastSystemMessage(Component.literal("[World] ").withStyle(ChatFormatting.GOLD).append(dove.label()).append(Component.literal(" offered a truce and " + other.name() + " accepted.").withStyle(ChatFormatting.GOLD)), false);
                Hooks.postNews.post(s.overworld(), "war", Component.literal(dove.leader() + " of " + dove.name() + " offered a truce to " + other.name() + ". The guns are going quiet."), null);
                net.indcomplex.news.News.warEnded(s, x, y);
                return;
            }
            if (RNG.nextInt(6) == 0 && !d.warA.equals("ironhaven") && !d.warB.equals("ironhaven")) Hooks.postNews.post(s.overworld(), "market", Component.literal("Ironhaven Admiralty shipyards are selling shells and rifles to both sides of the " + wa.name() + " - " + wb.name() + " war."), null);
        }
        // the insurgents are always at war with Red Mesa (and whoever hates them most)
        setRel(r, DUST, "red_mesa", -100);
        // tension past the limit = war
        if (now.isEmpty() && net.indcomplex.core.Hooks.atWar != null && FactionConfig.WARS_ENABLED.get()) {
            for (int i = 0; i < ns.size(); i++) for (int j = i + 1; j < ns.size(); j++) {
                String a = ns.get(i).id(), b = ns.get(j).id();
                if (a.equals("tarnfell") || b.equals("tarnfell")) continue;   // armed neutral
                int ba = allianceOf(r, a), bb = allianceOf(r, b);
                if (ba != 0 && ba == bb) continue;   // a bloc never fights itself
                if (relation(r, a, b) <= warLimit(a, b) && !truce(r, a, b, day)) { Factions.startWar(s, a, b); return; }
            }
        }
    }


    /** Dev/ops: /indcdiplo rel | cash N | set A B V | act ACTION A B | tick (runs the world step now) */
    private static void commands(net.neoforged.neoforge.event.RegisterCommandsEvent e) {
        e.getDispatcher().register(net.minecraft.commands.Commands.literal("indcdiplo").requires(x -> x.hasPermission(2))
                .then(net.minecraft.commands.Commands.literal("rel").executes(c -> {
                    Rel r = Rel.get(c.getSource().getServer().overworld()); StringBuilder sb = new StringBuilder("relations:");
                    List<Nation> ns = Nation.list();
                    for (int i = 0; i < ns.size(); i++) for (int j = i + 1; j < ns.size(); j++) sb.append(' ').append(ns.get(i).id()).append('/').append(ns.get(j).id()).append('=').append(relation(r, ns.get(i).id(), ns.get(j).id()));
                    String out = sb.toString(); c.getSource().sendSuccess(() -> Component.literal(out), false); return 1; }))
                .then(net.minecraft.commands.Commands.literal("cash").then(net.minecraft.commands.Commands.argument("n", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1)).executes(c -> {
                    Hooks.deposit.deposit(c.getSource().getPlayerOrException(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "n"), "dev"); return 1; })))
                .then(net.minecraft.commands.Commands.literal("set").then(net.minecraft.commands.Commands.argument("a", com.mojang.brigadier.arguments.StringArgumentType.word()).then(net.minecraft.commands.Commands.argument("b", com.mojang.brigadier.arguments.StringArgumentType.word()).then(net.minecraft.commands.Commands.argument("v", com.mojang.brigadier.arguments.IntegerArgumentType.integer(-100, 100)).executes(c -> {
                    Rel r = Rel.get(c.getSource().getServer().overworld());
                    setRel(r, com.mojang.brigadier.arguments.StringArgumentType.getString(c, "a"), com.mojang.brigadier.arguments.StringArgumentType.getString(c, "b"), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "v")); return 1; })))))
                .then(net.minecraft.commands.Commands.literal("nolicence").then(net.minecraft.commands.Commands.argument("on", com.mojang.brigadier.arguments.BoolArgumentType.bool()).executes(c -> { noLicenceDev = com.mojang.brigadier.arguments.BoolArgumentType.getBool(c, "on"); return 1; })))
                .then(net.minecraft.commands.Commands.literal("reset").executes(c -> { COOLDOWN.clear(); return 1; }))
                .then(net.minecraft.commands.Commands.literal("dust").executes(c -> { dustSeen = true; return 1; }))
                .then(net.minecraft.commands.Commands.literal("mission").executes(c -> {
                    var p = c.getSource().getPlayerOrException(); Mission m = missionMap(c.getSource().getServer()).get(p.getUUID());
                    String o = m == null ? "mission: none" : "mission: " + m.from() + " -> " + m.to() + " left " + (due(c.getSource().getServer(), p.getUUID(), m) - c.getSource().getServer().overworld().getGameTime()) / 20 + " s";
                    c.getSource().sendSuccess(() -> Component.literal(o), false); return 1; }))
                .then(net.minecraft.commands.Commands.literal("tax").then(net.minecraft.commands.Commands.argument("n", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c -> {
                    String n = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "n");
                    var f = net.indcomplex.core.Shops.SELLERS.get(n);
                    String o = "tax " + n + " mul=" + taxMul(n) + " sellFactor(steel_ingot)=" + (f == null ? "none" : String.valueOf(f.of("indcomplex:steel_ingot", 0)));
                    c.getSource().sendSuccess(() -> Component.literal(o), false); return 1; })))
                .then(net.minecraft.commands.Commands.literal("tick").executes(c -> { worldStep(c.getSource().getServer()); return 1; }))
                .then(net.minecraft.commands.Commands.literal("act").then(net.minecraft.commands.Commands.argument("act", com.mojang.brigadier.arguments.StringArgumentType.word()).then(net.minecraft.commands.Commands.argument("a", com.mojang.brigadier.arguments.StringArgumentType.word()).then(net.minecraft.commands.Commands.argument("b", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    request(p, com.mojang.brigadier.arguments.StringArgumentType.getString(c, "act"), com.mojang.brigadier.arguments.StringArgumentType.getString(c, "a"), com.mojang.brigadier.arguments.StringArgumentType.getString(c, "b")); return 1; }))))));
    }


    /** Tension at which two nations go to war: aggressive nations snap sooner (-75 for the most aggressive, -90 for peaceful pairs). */
    static int warLimit(String a, String b) { return -95 + Math.max(pol(a).aggression(), pol(b).aggression()) / 4; }
    static String statement(Nation a, Nation b) {
        String f = pol(a.id()).foreign();
        return switch (f) {
            case "Expansionist" -> "said the borders with " + b.name() + " are \"a matter of time\".";
            case "Diplomatic" -> "threatened sanctions on " + b.name() + " unless talks resume.";
            case "Border hawk" -> "accused " + b.name() + " of sheltering raiders.";
            case "Isolationist" -> "told " + b.name() + " to keep its people out of their land.";
            case "Arms exporter" -> "offered " + b.name() + " a \"generous\" arms catalogue and a warning.";
            case "Naval power" -> "ordered a patrol fleet to shadow " + b.name() + " shipping.";
            default -> "dropped an old deal with " + b.name() + " and hinted at a better offer elsewhere.";
        };
    }

    // ------------------------------------------------------------------ domestic policy: guns in a country that bans them
    private static final Map<UUID, int[]> GUNSTRIKE = new HashMap<>();   // {strikes, last tick}
    private static boolean gun(net.minecraft.world.item.ItemStack st) {
        if (st.isEmpty()) return false;
        var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem());
        if (!id.getNamespace().equals("indcomplex")) return false;
        String p = id.getPath();
        return p.contains("pistol") && !p.contains("ammo") || p.contains("rifle") && !p.contains("ammo") || p.contains("carbine") || p.contains("shotgun") && !p.contains("shell") || p.equals("smg") || p.equals("lmg") || p.contains("rpg_launcher") || p.contains("sniper");
    }
    static void gunLaw(MinecraftServer s) {
        FactionData d = Factions.data(s);
        BlockPos town = Hooks.townCenter.get(s.overworld());
        int tk = s.getTickCount();
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            if (p.isCreative() || p.isSpectator()) continue;
            String terr = d.territoryAt(p.getBlockX(), p.getBlockZ(), town);
            int[] g = GUNSTRIKE.get(p.getUUID());
            boolean holding = terr != null && (gun(p.getMainHandItem()) || gun(p.getOffhandItem()));
            boolean licensedNeeded = holding && pol(terr).guns() == Policy.GunLaw.LICENSED && !licenceOk(p, terr);
            boolean armed = holding && (pol(terr).guns() == Policy.GunLaw.BANNED || licensedNeeded);
            if (!armed) { if (g != null && tk - g[1] > 1200) GUNSTRIKE.remove(p.getUUID()); continue; }
            if (g == null) { g = new int[]{0, tk - 1000}; GUNSTRIKE.put(p.getUUID(), g); }
            if (tk - g[1] < 600) continue;
            g[0]++; g[1] = tk;
            Nation n = Nation.get(terr);
            boolean lic = pol(terr).guns() == Policy.GunLaw.LICENSED;
            if (lic && terr.equals("kaldera") && g[0] == 2) g[0] = 3;   // company rule: one warning, then a fine
            if (g[0] == 1) p.sendSystemMessage(Component.literal(lic ? n.name() + " requires a gun licence. Buy one at a gun shop or put the weapon away." : n.name() + " bans carrying guns in the open. Put it away.").withStyle(ChatFormatting.YELLOW));
            else if (g[0] == 2) p.sendSystemMessage(Component.literal(lic ? "Last warning: no licence, no weapon. A fine is next." : "Last warning: holster that weapon or " + n.adjective() + " police will deal with you.").withStyle(ChatFormatting.GOLD));
            else if (lic) { int fineAmt = terr.equals("kaldera") ? 500 : 300;
                if (Hooks.charge.charge(p, fineAmt, "Unlicensed weapon fine")) p.sendSystemMessage(Component.literal("Fined $" + fineAmt + " for an unlicensed weapon.").withStyle(ChatFormatting.RED)); else Factions.addStanding(p, terr, -3, "Unlicensed weapon"); g[0] = 0; }
            else { Factions.provoke(p, terr, provokeTicks(terr)); Factions.addStanding(p, terr, -5, "Armed in a gun-free nation"); g[0] = 0; }
        }
    }


    public static final String DUST = "dust_reckoning", DUST_NAME = "The Dust Reckoning";
    static final String DUST_BLURB = "Not a nation. Desert fighters and traders with a black market, always at war with someone.";
    static final Policy DUST_POLICY = new Policy("At war", "Warlords", "Always fighting a nation; angry at anyone who trades with its enemy.", "Whoever has the guns makes the rules. Black market stalls.", 90, 5, Policy.GunLaw.OPEN, 0.0, 70);
    static boolean noLicenceDev;
    static Policy pol(String id) {
        Policy p = Policy.of(id);
        if (!p.foreign().equals("Neutral") || id == null) return p;
        return switch (id) {
            case "tarnfell" -> new Policy("Armed neutral", "Strict papers", "Never joins a war, sells to anyone who pays, keeps the army home.", "Everyone is checked at the border; private banks keep the accounts.", 15, 75, Policy.GunLaw.LICENSED, 0.10, 70);
            case "kaldera" -> new Policy("Aggressive", "Company rule", "Quick to threaten, fights for ore and nickel.", "Company law: fines instead of jail.", 70, 80, Policy.GunLaw.LICENSED, 0.07, 50);
            case "sunreach" -> new Policy("Peaceful trader", "Open federation", "Trades with everybody and pays for peace.", "Relaxed laws, welcomes visitors.", 10, 45, Policy.GunLaw.LICENSED, 0.12, 20);
            default -> p;
        };
    }

    /** Nation ids plus the insurgents when the insurgent entity exists in this build. */
    static List<String> ids() {
        List<String> l = new ArrayList<>(); for (Nation n : Nation.list()) l.add(n.id());
        if (dustPresent()) l.add(DUST);
        return l;
    }
    static Boolean dustSeen;
    static boolean dustPresent() {
        if (dustSeen == null) dustSeen = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.containsKey(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("indcomplex", "insurgent"));
        return dustSeen;
    }
    public static boolean isExtra(String id) { return DUST.equals(id) && dustPresent(); }
    static int extraStandingOf(FactionData d, ServerPlayer p, String id) { Map<String, Integer> m = d.standing.get(p.getUUID()); return m != null && m.containsKey(id) ? m.get(id) : -40; }
    static void extraStanding(ServerPlayer p, String id, int delta, String why) {
        if (delta == 0) return;
        FactionData d = Factions.data(p.server);
        int before = extraStandingOf(d, p, id);
        int after = Math.max(-100, Math.min(100, before + delta));
        d.setStanding(p.getUUID(), id, after);
        if (after == before) return;
        reason(p, id, delta, why);
        p.displayClientMessage(Component.literal(DUST_NAME + " standing " + (delta > 0 ? "+" : "") + delta + " -> " + after + (why == null || why.isEmpty() ? "" : "  (" + why + ")")).withStyle(delta > 0 ? ChatFormatting.GREEN : ChatFormatting.RED), true);
    }
    public static List<String> insurgentEnemies(MinecraftServer s) {
        Rel r = Rel.get(s.overworld()); List<String> out = new ArrayList<>();
        for (Nation n : Nation.list()) if (relation(r, DUST, n.id()) <= -85) out.add(n.id());
        return out;
    }

    /** Shop tax: prices in a nation's shops are this much higher. */
    static double taxMul(String nation) { return 1.0 + pol(nation).tax(); }
    static int provokeTicks(String nation) { return 1200 + pol(nation).police() * 36; }
    /** Standing below which a nation's guards attack on sight: isolationists snap early, police states quickly. */
    static int hostileBelow(String nation) {
        int base = FactionConfig.HOSTILE_BELOW.get(); Policy p = pol(nation);
        if (p.foreign().equals("Isolationist")) return base + 30;
        if (nation.equals("kaldera")) return base + 25;   // reacts fast to threats
        if (p.police() >= 85) return base + 10;
        if (p.police() <= 30) return base - 15;
        return base;
    }
    static boolean sellsToBoth(String nation) { return pol(nation).foreign().equals("Arms exporter"); }
    static boolean hasCurfew(String nation) { return nation.equals("ostrand") || nation.equals("ironhaven"); }
    static int curfewFine(String nation) { return 60 + pol(nation).police() * 2; }
    /** Sanctions: a nation at -50 or worse with X refuses players who stand 40+ with X and under 40 with the nation. Arms exporters never do. Returns X or null. */
    public static String sanctionedBy(ServerPlayer p, String nation) { return sanctioned(p, nation); }
    static String sanctioned(ServerPlayer p, String nation) {
        if (Nation.get(nation) == null || sellsToBoth(nation)) return null;
        if (Sides.stage(p, nation) >= Sides.SANCTIONS) return Sides.bloc(p.server, nation) > 0 ? "ostrand" : "valemont";   // 043 sides
        try {
            if (nation.equals("tarnfell")) {   // the private banks freeze the accounts of anyone a nation has put on its sanction list (standing -60 or worse)
                FactionData d0 = Factions.data(p.server);
                for (Nation x : Nation.list()) if (!x.id().equals(nation) && d0.getStanding(p.getUUID(), x.id()) <= -60) return x.id();
                return null;
            }
            FactionData d = Factions.data(p.server); Rel r = Rel.get(p.server.overworld());
            if (d.getStanding(p.getUUID(), nation) >= 40) return null;
            for (Nation x : Nation.list()) {
                if (x.id().equals(nation)) continue;
                if (relation(r, nation, x.id()) <= -50 && d.getStanding(p.getUUID(), x.id()) >= 40) return x.id();
            }
        } catch (Exception ignored) {}
        return null;
    }
    static List<String> perks(String id) {
        List<String> l = new ArrayList<>();
        if (DUST.equals(id)) { l.add("Easy to anger: guns drawn, theft or trading with its enemy turns the place hostile."); l.add("Black market stalls sell what nobody else will. Gifts calm them down."); l.add("Always at war with Red Mesa."); return l; }
        Policy po = pol(id);
        int tax = (int) Math.round(po.tax() * 100);
        l.add("Shop tax: everything in their shops costs " + tax + "% more.");
        l.add("Guards: stay angry for " + provokeTicks(id) / 1200 + " min after a fight; attack on sight below standing " + hostileBelow(id) + ".");
        switch (po.guns()) {
            case BANNED -> l.add("Guns: banned in the open. Warning, last warning, then their soldiers attack.");
            case LICENSED -> l.add("Guns: you need their licence (gun shop). No licence: warning, then a $300 fine.");
            default -> l.add("Guns: carry them openly, nobody cares.");
        }
        if (id.equals("tarnfell")) { l.add("Never joins a war. Papers check on entry: $120 fee below standing 20, free above."); l.add("Banks freeze (shops refuse) anyone at -60 or worse with another nation."); }
        if (id.equals("kaldera")) { l.add("Company law: one warning, then a $500 fine for a gun without licence. No jail."); l.add("Touchy: guards turn hostile already at standing " + hostileBelow(id) + "."); }
        if (id.equals("sunreach")) { l.add("No war contracts. Peace letters, truces and trade deals that involve them pay you $400 and +4 standing."); }
        if (hasCurfew(id)) l.add("Curfew at night: a warning, then a $" + curfewFine(id) + " fine every 3 min. Never an attack.");
        if (po.aggression() >= 60) l.add("Warlike: border patrols meet unfriendly visitors; goes to war sooner.");
        if (po.aggression() <= 25) l.add("Peaceful: offers truces in wars; trade deals cost half.");
        if (id.equals("tarnfell") || id.equals("sunreach")) { /* no sanctions line */ }
        else if (sellsToBoth(id)) l.add("Arms exporter: sells to both sides of a war and never sanctions you, even when you arm the West.");
        else l.add("Sanctions: refuses shops and contracts to friends (40+) of nations it is at -50 with.");
        if (po.foreign().equals("Naval power") || po.foreign().equals("Opportunist")) l.add("Money talks: a gift also calls off angry guards, standing +9.");
        if (po.foreign().equals("Opportunist")) l.add("Changes sides: two war payments topple them.");
        if (po.foreign().equals("Isolationist")) l.add("Trespassers: guards turn hostile already at standing " + hostileBelow(id) + ".");
        return l;
    }

    private static final Map<UUID, int[]> CURFEW = new HashMap<>();   // {strikes, last tick}
    /** Sunreach pays for peace: $400 and +4 standing when a peace deal involves it. */
    static void peaceBonus(ServerPlayer p, String a, String b) {
        if (!a.equals("sunreach") && !b.equals("sunreach")) return;
        Hooks.deposit.deposit(p, 400, "Sunreach peace bonus");
        Factions.addStanding(p, "sunreach", 4, "Peace bonus");
        p.sendSystemMessage(Component.literal("Sunreach Federation pays you a $400 bonus for working on peace.").withStyle(ChatFormatting.GREEN));
    }
    private static final Map<UUID, int[]> PAPERS = new HashMap<>();
    private static final Map<UUID, Integer> PATROL = new HashMap<>();
    private static Boolean licenceOk(ServerPlayer p, String nation) {
        if (noLicenceDev) return false;
        try {
            Class<?> c = Class.forName("net.indcomplex.stores.StoreData");
            Object sd = c.getMethod("get", ServerLevel.class).invoke(null, p.serverLevel());
            return (Boolean) c.getMethod("hasLicence", UUID.class, String.class).invoke(sd, p.getUUID(), nation);
        } catch (Throwable t) { return true; }   // the stores module is not in this build: no licence rule
    }
    /** Night curfew in strict nations, and warlike nations posting patrols at players (runs every 5 s). */
    static void domestic(MinecraftServer s) {
        FactionData d = Factions.data(s);
        ServerLevel ow = s.overworld();
        BlockPos town = Hooks.townCenter.get(ow);
        int tk = s.getTickCount();
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            if (p.isCreative() || p.isSpectator() || p.serverLevel() != ow) continue;
            String terr = d.territoryAt(p.getBlockX(), p.getBlockZ(), town);
            int[] c = CURFEW.get(p.getUUID());
            boolean night = Hooks.townNight.test(ow);
            if (terr != null && hasCurfew(terr) && night) {
                if (c == null || c[2] != terr.hashCode()) { c = new int[]{0, tk - 100000, terr.hashCode()}; CURFEW.put(p.getUUID(), c); }
                if (c[0] == 0 && tk - c[1] > 600) { c[0] = 1; c[1] = tk; p.sendSystemMessage(Component.literal("Curfew in " + Nation.get(terr).name() + ". Get indoors or leave, or you will be fined.").withStyle(ChatFormatting.YELLOW)); }
                else if (c[0] >= 1 && tk - c[1] > 1200) {
                    c[0]++; c[1] = tk;
                    int fine = curfewFine(terr);
                    if (Hooks.charge.charge(p, fine, "Curfew fine")) p.sendSystemMessage(Component.literal("Curfew fine: $" + fine + ".").withStyle(ChatFormatting.RED));
                    else { Factions.addStanding(p, terr, -2, "Broke curfew"); }
                }
            } else if (c != null) CURFEW.remove(p.getUUID());
            if ("tarnfell".equals(terr)) {
                int[] pc = PAPERS.computeIfAbsent(p.getUUID(), k -> new int[]{-100000});
                if (tk - pc[0] > 12000) {
                    pc[0] = tk;
                    if (d.getStanding(p.getUUID(), terr) < 20) {
                        if (Hooks.charge.charge(p, 120, "Tarnfell entry papers")) p.sendSystemMessage(Component.literal("Tarnfell border papers check: $120 entry fee. Higher standing makes it free.").withStyle(ChatFormatting.YELLOW));
                        else p.sendSystemMessage(Component.literal("Tarnfell border guards look at your papers for a long time.").withStyle(ChatFormatting.YELLOW));
                    } else p.sendSystemMessage(Component.literal("Tarnfell papers check: in order. Welcome.").withStyle(ChatFormatting.GREEN));
                }
            }
            // warlike nations post a patrol near visitors they don't like
            if (terr != null && pol(terr).aggression() >= 60 && d.getStanding(p.getUUID(), terr) < 20) {
                int last = PATROL.getOrDefault(p.getUUID(), -100000);
                long near = ow.getEntitiesOfClass(Soldier.class, p.getBoundingBox().inflate(70), x -> x.life > 0).size();
                if (tk - last > 4800 && near < 3) {
                    PATROL.put(p.getUUID(), tk);
                    double ang = RNG.nextDouble() * Math.PI * 2;
                    BlockPos c1 = Factions.surface(ow, p.getBlockX() + (int) (Math.cos(ang) * 38), p.getBlockZ() + (int) (Math.sin(ang) * 38));
                    Factions.squad(ow, terr, c1, 2, 3600);
                    p.displayClientMessage(Component.literal("A " + Nation.get(terr).adjective() + " border patrol has noticed you.").withStyle(ChatFormatting.GOLD), true);
                }
            }
        }
    }

    private static void missions(MinecraftServer s) {
        FactionData d = Factions.data(s);
        long gt = s.overworld().getGameTime();
        for (var it = missionMap(s).entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            ServerPlayer p = s.getPlayerList().getPlayer(en.getKey());
            Mission m = en.getValue();
            if (p == null) continue;
            if (gt > due(s, p.getUUID(), m)) { it.remove(); Rel.get(s.overworld()).setDirty(); p.sendSystemMessage(Component.literal("The letter went stale. Nobody wants it now.").withStyle(ChatFormatting.GRAY)); continue; }
            FactionData.Site cap = d.capital(m.to());
            if (cap == null) { it.remove(); Rel.get(s.overworld()).setDirty(); continue; }
            long dx = p.getBlockX() - cap.x(), dz = p.getBlockZ() - cap.z();
            if (dx * dx + dz * dz > 45L * 45L) continue;
            it.remove();
            Rel r = Rel.get(s.overworld()); r.setDirty();
            addRel(r, m.from(), m.to(), m.peace() ? 12 : -12);
            Hooks.deposit.deposit(p, 800, "Diplomatic letter");
            Factions.addStanding(p, m.to(), m.peace() ? 4 : -4, "Delivered a letter");
            if (m.peace()) peaceBonus(p, m.from(), m.to());
            Factions.addStanding(p, m.from(), 3, "Carried their letter");
            p.sendSystemMessage(Component.literal("Letter delivered. $800 paid.").withStyle(ChatFormatting.GREEN));
            Hooks.postNews.post(p.serverLevel(), "town", Component.literal((m.peace() ? "A courier brought a letter of goodwill from " : "A courier brought a sharp letter from ") + Nation.get(m.from()).name() + " to " + Nation.get(m.to()).name() + "."), cap == null ? null : new BlockPos(cap.x(), cap.y(), cap.z()));
            send(p, "Letter delivered. $800 paid.");
        }
    }

    static void request(ServerPlayer p, String action, String a, String b) {
        if (action.equals("open")) { send(p, ""); return; }
        if (action.startsWith("side_")) { send(p, Sides.act(p, action, a)); return; }   // 043 sides
        Act ac = act(action);
        if (ac == null) return;
        if (isExtra(a) || isExtra(b)) {
            if (!action.equals("gift") || !isExtra(a)) { send(p, "The Dust Reckoning does not do paperwork. Only gifts work."); return; }
            Long rd0 = COOLDOWN.get(p.getUUID() + ":gift");
            if (rd0 != null && rd0 > p.server.getTickCount()) { send(p, "Wait before sending another gift."); return; }
            if (!Hooks.charge.charge(p, 400, "Gift to the Dust Reckoning")) { send(p, "You can't afford $400."); return; }
            Factions.addStanding(p, DUST, 6, "Gift");
            COOLDOWN.put(p.getUUID() + ":gift", (long) p.server.getTickCount() + 2400L);
            send(p, "The Dust Reckoning takes your gift without a word."); return;
        }
        Nation na = Nation.get(a), nb = Nation.get(b);
        if (na == null) return;
        boolean needB = !action.equals("gift");
        if (needB && (nb == null || na == nb)) { send(p, "Pick a second nation first."); return; }
        MinecraftServer s = p.server;
        FactionData d = Factions.data(s);
        Rel r = Rel.get(s.overworld());
        ServerLevel lv = p.serverLevel();
        long day = net.indcomplex.core.Days.of(lv);
        int tk = s.getTickCount();
        String ck = p.getUUID() + ":" + action;
        Long ready = COOLDOWN.get(ck);
        if (ready != null && ready > tk) { send(p, "Wait " + ((ready - tk) / 20) + " s before doing that again."); return; }
        int sa = d.getStanding(p.getUUID(), a), sb = nb == null ? 0 : d.getStanding(p.getUUID(), b);
        if (ac.minStanding() > -100 && (sa < ac.minStanding() || (needB && sb < ac.minStanding()))) {
            send(p, "You need standing " + ac.minStanding() + " or more with " + (needB ? "both nations." : na.name() + ".")); return;
        }
        boolean war = d.atWar() && nb != null && d.warBetween(a, b);
        String msg;
        switch (action) {
            case "gift" -> {
                if (Sides.noGifts(p, a)) { send(p, Sides.NO_GIFTS); return; }   // 043 sides
                if (!Hooks.charge.charge(p, ac.cost(), "Gift to " + na.name())) { send(p, "You can't afford $" + ac.cost() + "."); return; }
                boolean bribe = pol(a).foreign().equals("Naval power") || pol(a).foreign().equals("Opportunist");
                Factions.addStanding(p, a, bribe ? 9 : 6, "Gift");
                if (bribe && Factions.provokedPublic(p, a)) { Factions.provoke(p, a, -1); msg = na.name() + " takes the money and calls off its guards."; }
                else msg = na.name() + " thanks you for the gift.";
            }
            case "letter_peace", "letter_threat" -> {
                if (missionMap(s).containsKey(p.getUUID())) { send(p, "You are already carrying a letter."); return; }
                FactionData.Site cap = d.capital(b);
                if (cap == null) { send(p, nb.name() + " has no capital yet."); return; }
                if (d.atWar() && (d.warA.equals(a) || d.warB.equals(a)) && (d.warA.equals(b) || d.warB.equals(b))) { send(p, "They are at war. Nobody takes letters across that border."); return; }
                missionMap(s).put(p.getUUID(), new Mission(a, b, action.equals("letter_peace"), s.overworld().getGameTime() + 20L * 60 * 20, net.indcomplex.manage.AwayClock.mark(s, p.getUUID()))); r.setDirty();
                msg = "Take the letter to " + nb.name() + "'s capital (" + cap.x() + ", " + cap.z() + ") within 20 minutes.";
            }
            case "trade" -> {
                if (war) { send(p, "They are at war."); return; }
                boolean dove = pol(a).aggression() <= 25 || pol(b).aggression() <= 25;
                int tcost = dove ? ac.cost() / 2 : ac.cost();
                if (!Hooks.charge.charge(p, tcost, "Trade deal")) { send(p, "You can't afford $" + tcost + "."); return; }
                addRel(r, a, b, dove ? 25 : 15);
                peaceBonus(p, a, b); Factions.addStanding(p, a, 3, "Trade deal"); Factions.addStanding(p, b, 3, "Trade deal");
                msg = dove ? "Trade deal signed (half price: a peaceful nation is at the table). Relations improve a lot." : "Trade deal signed. Relations improve.";
                Hooks.postNews.post(lv, "market", Component.literal(na.name() + " and " + nb.name() + " signed a trade deal."), null);
            }
            case "truce" -> {
                if (!war) { send(p, "Those two are not at war."); return; }
                if (!Hooks.charge.charge(p, ac.cost(), "Truce talks")) { send(p, "You can't afford $" + ac.cost() + "."); return; }
                int chance = Math.min(95, 65 + (sa + sb) / 10);
                if (RNG.nextInt(100) < chance) {
                    String wa = d.warA, wb = d.warB;
                    d.warA = ""; d.warB = ""; d.nextWarCheck = day + 3; d.setDirty();
                    s.getPlayerList().broadcastSystemMessage(Component.literal("[World] ").withStyle(ChatFormatting.GOLD).append(na.label()).append(Component.literal(" and ").withStyle(ChatFormatting.GOLD)).append(nb.label()).append(Component.literal(" agreed to a truce, brokered by " + p.getGameProfile().getName() + ".").withStyle(ChatFormatting.GOLD)), false);
                    net.indcomplex.news.News.warEnded(s, wa, wb);
                    Factions.addStanding(p, a, 8, "Brokered a truce"); Factions.addStanding(p, b, 8, "Brokered a truce");
                    peaceBonus(p, a, b);
                    msg = "Truce agreed.";
                } else { Factions.addStanding(p, b, -3, "Truce talks failed"); msg = "They refused. The $" + ac.cost() + " is gone."; }
            }
            case "finance" -> {
                if (!war) { send(p, "Only works while those two are at war."); return; }
                if (!Hooks.charge.charge(p, ac.cost(), "War financing")) { send(p, "You can't afford $" + ac.cost() + "."); return; }
                Factions.addStanding(p, a, 8, "Financed their war"); Factions.addStanding(p, b, -6, "Financed their enemy");
                int n = r.fin.merge(a, 1, Integer::sum); r.setDirty();
                int need = pol(b).foreign().equals("Opportunist") ? 2 : 3;
                msg = na.name() + " thanks you (" + n + "/" + need + ").";
                if (n >= need) {
                    String wa = d.warA, wb = d.warB;
                    d.warA = ""; d.warB = ""; d.nextWarCheck = day + 3; d.setDirty();
                    Hooks.postNews.post(lv, "war", Component.literal(nb.name() + " collapsed under " + na.name() + "'s offensive. A ceasefire was signed. Money from an unnamed backer is rumoured."), null);
                    s.getPlayerList().broadcastSystemMessage(Component.literal("[World] The war ended: ").withStyle(ChatFormatting.GOLD).append(na.label()).append(Component.literal(" wins.").withStyle(ChatFormatting.GOLD)), false);
                    net.indcomplex.news.News.warEnded(s, wa, wb);
                    msg = nb.name() + " collapsed. The war is over.";
                }
            }
            case "rumour" -> {
                if (war) { send(p, "They are already at war."); return; }
                if (!Hooks.charge.charge(p, ac.cost(), "Rumour")) { send(p, "You can't afford $" + ac.cost() + "."); return; }
                addRel(r, a, b, -8);
                if (RNG.nextInt(100) < ac.caught()) { Factions.addStanding(p, a, -15, "Caught spreading lies"); msg = "Caught! " + na.name() + " knows it was you."; }
                else msg = "The rumour is spreading. Relations drop.";
            }
            case "falseflag" -> {
                if (war) { send(p, "They are already at war."); return; }
                if (!Hooks.charge.charge(p, ac.cost(), "False flag")) { send(p, "You can't afford $" + ac.cost() + "."); return; }
                addRel(r, a, b, -25);
                boolean caught = RNG.nextInt(100) < ac.caught();
                if (caught) {
                    Factions.addStanding(p, a, -30, "False flag exposed"); Factions.addStanding(p, b, -30, "False flag exposed");
                    Hooks.postNews.post(lv, "crime", Component.literal(p.getGameProfile().getName() + " was exposed staging an attack on a " + nb.adjective() + " convoy in " + na.adjective() + " uniforms."), p.blockPosition());
                    msg = "Exposed! Both nations now hate you.";
                } else {
                    Hooks.postNews.post(lv, "military", Component.literal("Men in " + na.adjective() + " uniforms hit a " + nb.adjective() + " supply convoy. " + nb.name() + " demands answers."), null);
                    msg = "It worked. " + nb.name() + " blames " + na.name() + ".";
                }
            }
            default -> { return; }
        }
        COOLDOWN.put(ck, (long) tk + ac.cooldownMin() * 1200L);
        send(p, msg);
    }

    // ------------------------------------------------------------------ state for the page
    static void send(ServerPlayer p, String msg) {
        MinecraftServer s = p.server;
        FactionData d = Factions.data(s);
        Rel r = Rel.get(s.overworld());
        long day = net.indcomplex.core.Days.of(p.serverLevel());
        CompoundTag t = new CompoundTag();
        t.putString("msg", msg);
        t.putLong("balance", Hooks.balance.balance(p));
        t.putLong("day", day);
        t.putInt("hostile", FactionConfig.HOSTILE_BELOW.get());
        if (d.atWar()) { t.putString("warA", d.warA); t.putString("warB", d.warB); t.putLong("warEnd", d.warEnd); }
        List<String> ns = ids();
        ListTag nl = new ListTag();
        for (String id : ns) {
            CompoundTag c = new CompoundTag();
            Nation n = Nation.get(id);
            boolean extra = n == null;
            c.putString("id", id); c.putString("name", extra ? DUST_NAME : n.name()); c.putString("leader", extra ? "Council of Captains" : n.leader()); c.putString("blurb", extra ? DUST_BLURB : n.blurb());
            c.putBoolean("extra", extra);
            c.putInt("color", extra ? 0xFFC2A25A : Hooks.factionColor.argb(id)); c.putInt("v", extra ? extraStandingOf(d, p, id) : d.getStanding(p.getUUID(), id));
            c.putInt("fin", r.fin.getOrDefault(id, 0));
            Policy po = extra ? DUST_POLICY : pol(id);
            c.putString("pf", po.foreign()); c.putString("pd", po.domestic()); c.putString("pft", po.foreignText()); c.putString("pdt", po.domesticText());
            c.putInt("agg", po.aggression()); c.putInt("pol", po.police()); c.putString("gun", po.guns().name()); c.putInt("tax", (int) Math.round(po.tax() * 100)); c.putInt("smug", po.smugglingRisk());
            ListTag pk = new ListTag(); for (String x : perks(id)) pk.add(StringTag.valueOf(x)); c.put("perks", pk);
            FactionData.Site cap = d.capital(id);
            if (cap != null) { c.putInt("cx", cap.x()); c.putInt("cz", cap.z()); }
            ListTag rs = new ListTag();
            for (String x : r.reasons.getOrDefault(p.getUUID(), Map.of()).getOrDefault(id, List.of())) rs.add(StringTag.valueOf(x));
            c.put("why", rs);
            if (!extra) {
                c.putInt("sideBloc", Sides.bloc(s, id));
                c.putString("sideLabel", Sides.allianceLabel(s, id));
                Embassy.tablet(p, id, c);
            }
            nl.add(c);
        }
        t.put("nations", nl);
        t.put("sides", Sides.page(p));   // 043 sides
        ListTag pl = new ListTag();
        for (ServerPlayer q : p.server.getPlayerList().getPlayers()) if (q != p && q.level() == p.level()) { CompoundTag c = new CompoundTag(); c.putString("n", q.getGameProfile().getName()); c.putInt("x", q.getBlockX()); c.putInt("z", q.getBlockZ()); pl.add(c); }
        t.put("pl", pl);
        ListTag pins = new ListTag();
        try {
            Object lst = Class.forName("net.indcomplex.crime.Shops").getMethod("knownPins", MinecraftServer.class, ServerPlayer.class).invoke(null, p.server, p);
            if (lst instanceof List<?> ll) for (Object o : ll) {
                String nm = String.valueOf(o.getClass().getMethod("name").invoke(o)); BlockPos ps = (BlockPos) o.getClass().getMethod("pos").invoke(o);
                CompoundTag c = new CompoundTag(); c.putString("n", nm); c.putInt("x", ps.getX()); c.putInt("z", ps.getZ()); pins.add(c);
            }
        } catch (Throwable ignored) {}
        try { for (var q : net.indcomplex.underworld.Underworld.pins(p.server, p.getUUID())) { CompoundTag c = new CompoundTag(); c.putString("n", q.name()); c.putInt("x", q.x()); c.putInt("z", q.z()); c.putInt("col", q.color()); pins.add(c); } } catch (Throwable ignored) {}
        try {
            for (var y : net.indcomplex.shipyard.DockData.offered(p.server.overworld())) {
                CompoundTag c = new CompoundTag(); var at = net.indcomplex.shipyard.DockData.boardSpot(p.server.overworld(), y);
                c.putString("n", y.name); c.putInt("x", at.getX()); c.putInt("z", at.getZ()); c.putString("yard", y.id); c.putString("nat", y.nation);
                c.putString("size", y.sizeLabel()); c.putLong("price", y.price); pins.add(c);
            }
        } catch (Throwable ignored) {}
        t.put("pins", pins);
        int[] grid = new int[ns.size() * ns.size()];
        ListTag tr = new ListTag();
        for (int i = 0; i < ns.size(); i++) for (int j = 0; j < ns.size(); j++) {
            if (i == j) continue;
            String a = ns.get(i), b = ns.get(j);
            grid[i * ns.size() + j] = relation(r, a, b);
            if (i < j) { long left = r.truce.getOrDefault(key(a, b), 0L) - day; if (left > 0) { CompoundTag c = new CompoundTag(); c.putString("a", a); c.putString("b", b); c.putLong("days", left); tr.add(c); } }
        }
        t.putIntArray("rel", grid);
        t.put("truces", tr);
        ListTag al = new ListTag();
        int tk = s.getTickCount();
        for (Act a : ACTS) {
            CompoundTag c = new CompoundTag();
            c.putString("id", a.id()); c.putString("label", a.label()); c.putInt("cost", a.cost()); c.putInt("min", a.minStanding()); c.putInt("cd", a.cooldownMin()); c.putInt("caught", a.caught()); c.putString("how", a.how());
            Long rd = COOLDOWN.get(p.getUUID() + ":" + a.id());
            c.putInt("wait", rd == null || rd <= tk ? 0 : (int) ((rd - tk) / 20));
            al.add(c);
        }
        t.put("acts", al);
        Mission m = missionMap(s).get(p.getUUID());
        if (m != null) {
            FactionData.Site cap = d.capital(m.to());
            t.putString("mission", "Letter from " + Nation.get(m.from()).name() + " to " + Nation.get(m.to()).name() + ", " + Math.max(0, (due(s, p.getUUID(), m) - s.overworld().getGameTime()) / 1200) + " min left");
            if (cap != null) { t.putInt("mx", cap.x()); t.putInt("mz", cap.z()); }
        }
        PacketDistributor.sendToPlayer(p, new StatePayload(t));
    }
}
