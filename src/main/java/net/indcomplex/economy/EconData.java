/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.economy;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** Per-player money, reputation, known suppliers, history. Keyed by UUID so offline players can be paid. */
public final class EconData extends SavedData {
    public static final long START_BALANCE = 1000;
    public static final int[] TIER_REP = {0, 4, 12, 35, 90};
    public static final String[] TIER_NAMES = {"Garage Shop", "Job Shop", "Certified Supplier", "Prime Contractor", "Strategic Partner"};

    public final Map<UUID, Long> bal = new HashMap<>();
    public final Map<UUID, Integer> rep = new HashMap<>();
    public final Map<UUID, Set<String>> known = new HashMap<>();
    public final Map<UUID, List<String>> hist = new HashMap<>();
    public final Map<UUID, List<String>> inbox = new HashMap<>();
    public final Map<UUID, String> names = new HashMap<>();

    /** Keeps the name shown in money records. A stand-in (FakePlayer) never writes one over a player's own. */
    public void name(net.minecraft.world.entity.player.Player p) {
        if (p instanceof net.neoforged.neoforge.common.util.FakePlayer && names.containsKey(p.getUUID())) return;
        names.put(p.getUUID(), p.getGameProfile().getName());
        setDirty();
    }

    public static EconData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(EconData::new, EconData::load, null), "indc_econ");
    }

    public long balance(UUID id) { return bal.getOrDefault(id, 0L); }
    public boolean hasAccount(UUID id) { return bal.containsKey(id); }
    public int rep(UUID id) { return rep.getOrDefault(id, 0); }
    public int tier(UUID id) { return tierOf(rep(id)); }
    public static int tierOf(int rep) { int t = 0; for (int i = 0; i < TIER_REP.length; i++) if (rep >= TIER_REP[i]) t = i; return t; }

    public void log(UUID id, String line) {
        if (net.indcomplex.manage.Away.quiet) return;
        List<String> l = hist.computeIfAbsent(id, k -> new ArrayList<>());
        l.add(0, line);
        while (l.size() > 20) l.remove(l.size() - 1);
        setDirty();
    }
    /** Add (or subtract) money and log it. */
    public void add(UUID id, long amount, String reason, long day) {
        bal.merge(id, amount, Long::sum);
        log(id, "D" + day + "  " + (amount >= 0 ? "+" : "-") + Money.fmt(Math.abs(amount)) + "  " + reason);
        setDirty();
    }
    private static final Set<String> ONLINE_ONLY = Set.of("skyline_metals", "skyfield_robotics", "layerline_supply", "frontier_outfitters", "roadline_motors",
            "trailhead_outfitters", "bastion_ordnance", "bulwark_security", "aegis_sentry", "voltline_power", "greenfield_farms", "bedrock_builders", "bellcrest_lab_supply", "harbor_supply",
            "cardell_process");
    public boolean isKnown(UUID id, String company) { return ONLINE_ONLY.contains(company) || known.getOrDefault(id, Set.of()).contains(company); }
    public void meet(UUID id, String company) { if (known.computeIfAbsent(id, k -> new HashSet<>()).add(company)) setDirty(); }
    public void notice(UUID id, String msg) { inbox.computeIfAbsent(id, k -> new ArrayList<>()).add(msg); setDirty(); }

    // ---- save / load
    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag players = new ListTag();
        Set<UUID> all = new HashSet<>(bal.keySet());
        all.addAll(rep.keySet()); all.addAll(known.keySet()); all.addAll(hist.keySet()); all.addAll(inbox.keySet());
        for (UUID u : all) {
            CompoundTag c = new CompoundTag();
            c.putUUID("id", u);
            c.putLong("bal", balance(u));
            c.putBoolean("acct", hasAccount(u));
            c.putInt("rep", rep(u));
            c.putString("name", names.getOrDefault(u, ""));
            c.put("known", strings(known.getOrDefault(u, Set.of())));
            c.put("hist", strings(hist.getOrDefault(u, List.of())));
            c.put("inbox", strings(inbox.getOrDefault(u, List.of())));
            players.add(c);
        }
        tag.put("players", players);
        return tag;
    }
    private static ListTag strings(Collection<String> s) { ListTag l = new ListTag(); for (String x : s) l.add(StringTag.valueOf(x)); return l; }
    private static List<String> readList(CompoundTag c, String k) {
        List<String> out = new ArrayList<>();
        for (Tag t : c.getList(k, Tag.TAG_STRING)) out.add(t.getAsString());
        return out;
    }
    public static EconData load(CompoundTag tag, HolderLookup.Provider reg) {
        EconData d = new EconData();
        for (Tag t : tag.getList("players", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            UUID u = c.getUUID("id");
            if (c.getBoolean("acct")) d.bal.put(u, c.getLong("bal"));
            d.rep.put(u, c.getInt("rep"));
            d.names.put(u, c.getString("name"));
            d.known.put(u, new HashSet<>(readList(c, "known")));
            d.hist.put(u, readList(c, "hist"));
            d.inbox.put(u, readList(c, "inbox"));
        }
        return d;
    }
}
