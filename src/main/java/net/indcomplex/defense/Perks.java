/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.defense;

import net.indcomplex.core.Hooks;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Satellite perks per player (recon / comms / gps), persistent in the overworld's data storage. */
public final class Perks extends SavedData {
    private final Map<UUID, Set<String>> perks = new HashMap<>();

    public static Perks get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Perks::new, Perks::load), "indcomplex_satellites");
    }
    private static Perks load(CompoundTag tag, HolderLookup.Provider reg) {
        Perks p = new Perks();
        CompoundTag all = tag.getCompound("p");
        for (String k : all.getAllKeys()) {
            Set<String> s = new TreeSet<>();
            for (Tag t : all.getList(k, Tag.TAG_STRING)) s.add(t.getAsString());
            try { p.perks.put(UUID.fromString(k), s); } catch (IllegalArgumentException ignored) {}
        }
        return p;
    }
    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        CompoundTag all = new CompoundTag();
        perks.forEach((u, s) -> { ListTag l = new ListTag(); s.forEach(x -> l.add(StringTag.valueOf(x))); all.put(u.toString(), l); });
        tag.put("p", all);
        return tag;
    }

    public boolean has(UUID id, String perk) { return perks.getOrDefault(id, Set.of()).contains(perk); }
    public Set<String> of(UUID id) { return perks.getOrDefault(id, Set.of()); }
    public void add(UUID id, String perk) { perks.computeIfAbsent(id, k -> new TreeSet<>()).add(perk); setDirty(); }
    public void clear(UUID id) { perks.remove(id); setDirty(); }

    public static void sync(ServerPlayer p) {
        PacketDistributor.sendToPlayer(p, new DefNet.PerkSync(new ArrayList<>(get(p.server).of(p.getUUID()))));
    }

    /** satellite item id -> perk */
    public static String perkFor(net.minecraft.world.item.Item item) {
        if (item == DefItems.RECON_SAT.get()) return "recon";
        if (item == DefItems.COMMS_SAT.get()) return "comms";
        if (item == DefItems.GPS_SAT.get()) return "gps";
        return null;
    }

    // ---------------------------------------------------------------- GPS pushes
    private static final Pattern NUM = Pattern.compile("-?\\d+");
    /** Nearest structure to the player, parsed from the world module's strings ("name ... x, y, z"). */
    public static void pushGps(ServerPlayer p) {
        List<String> list = Hooks.findStructures.nearby((ServerLevel) p.level(), p.blockPosition(), 4000);
        String bestLabel = ""; int bx = 0, bz = 0; double best = Double.MAX_VALUE; boolean ok = false;
        for (String s : list) {
            Matcher m = NUM.matcher(s);
            List<Integer> n = new ArrayList<>();
            while (m.find()) n.add(Integer.parseInt(m.group()));
            if (n.size() < 2) continue;
            int x = n.get(0), z = n.size() >= 3 ? n.get(2) : n.get(1);
            double d = Math.hypot(x - p.getX(), z - p.getZ());
            if (d < best) { best = d; bestLabel = s.replaceAll("[\\s@:(\\[,\\-0-9]+$|[\\(\\[].*$", "").trim(); if (bestLabel.isEmpty()) bestLabel = "Structure"; bx = x; bz = z; ok = true; }
        }
        PacketDistributor.sendToPlayer(p, new DefNet.Gps(bestLabel, bx, bz, ok));
    }
}
