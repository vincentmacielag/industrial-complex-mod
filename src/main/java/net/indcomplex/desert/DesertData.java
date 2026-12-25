/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.desert;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Saved: where the insurgent places are, what lives there, raid timers, and the day's market stock. */
public final class DesertData extends SavedData {
    public static final class Site {
        public int id; public String kind = "insurgent_village", name = "";
        public BlockPos pos = BlockPos.ZERO; public long seed; public boolean market;
        public final List<Pen.Spot> spots = new ArrayList<>();
        // raid state: 0 quiet, 1 warning, 2 raid, 3 cleaning up
        public int state; public long stateUntil, closedUntil, lastFighterTopUp;
        public double playMin, nextRaidMin = 30; public String enemy = "red_mesa"; public int kills;
        public int radius() { return kind.equals("insurgent_city") ? Layout.CITY / 2 : Layout.VILLAGE / 2; }
    }
    public final List<Site> sites = new ArrayList<>();
    public String warNation = "red_mesa";
    public long warChangeAt, bootTick; public boolean fallbackDone;
    public long soldDay = Long.MIN_VALUE; public final Map<String, Integer> sold = new LinkedHashMap<>();
    public int nextId = 1;

    public static DesertData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(DesertData::new, DesertData::load, null), "indc_desert");
    }
    public Site byId(int id) { for (Site s : sites) if (s.id == id) return s; return null; }

    static DesertData load(CompoundTag t, HolderLookup.Provider r) {
        DesertData d = new DesertData();
        d.warNation = t.getString("war").isEmpty() ? "red_mesa" : t.getString("war");
        d.warChangeAt = t.getLong("warAt"); d.fallbackDone = t.getBoolean("fb"); d.nextId = Math.max(1, t.getInt("nid"));
        d.soldDay = t.contains("sd") ? t.getLong("sd") : Long.MIN_VALUE;
        CompoundTag so = t.getCompound("sold"); for (String k : so.getAllKeys()) d.sold.put(k, so.getInt(k));
        ListTag l = t.getList("sites", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) {
            CompoundTag c = l.getCompound(i); Site s = new Site();
            s.id = c.getInt("id"); s.kind = c.getString("kind"); s.name = c.getString("name"); s.pos = BlockPos.of(c.getLong("pos")); s.seed = c.getLong("seed"); s.market = c.getBoolean("mk");
            s.state = c.getInt("st"); s.stateUntil = c.getLong("su"); s.closedUntil = c.getLong("cu"); s.playMin = c.getDouble("pm"); s.nextRaidMin = c.getDouble("nr");
            s.enemy = c.getString("en").isEmpty() ? "red_mesa" : c.getString("en"); s.kills = c.getInt("k");
            ListTag sp = c.getList("spots", Tag.TAG_COMPOUND);
            for (int j = 0; j < sp.size(); j++) { CompoundTag q = sp.getCompound(j); s.spots.add(new Pen.Spot(q.getString("k"), q.getString("w"), q.getString("n"), BlockPos.of(q.getLong("p")), q.getFloat("y"))); }
            d.sites.add(s);
        }
        return d;
    }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        t.putString("war", warNation); t.putLong("warAt", warChangeAt); t.putBoolean("fb", fallbackDone); t.putInt("nid", nextId); t.putLong("sd", soldDay);
        CompoundTag so = new CompoundTag(); sold.forEach(so::putInt); t.put("sold", so);
        ListTag l = new ListTag();
        for (Site s : sites) {
            CompoundTag c = new CompoundTag();
            c.putInt("id", s.id); c.putString("kind", s.kind); c.putString("name", s.name); c.putLong("pos", s.pos.asLong()); c.putLong("seed", s.seed); c.putBoolean("mk", s.market);
            c.putInt("st", s.state); c.putLong("su", s.stateUntil); c.putLong("cu", s.closedUntil); c.putDouble("pm", s.playMin); c.putDouble("nr", s.nextRaidMin); c.putString("en", s.enemy); c.putInt("k", s.kills);
            ListTag sp = new ListTag();
            for (Pen.Spot p : s.spots) { CompoundTag q = new CompoundTag(); q.putString("k", p.kind()); q.putString("w", p.what()); q.putString("n", p.name()); q.putLong("p", p.pos().asLong()); q.putFloat("y", p.yaw()); sp.add(q); }
            c.put("spots", sp); l.add(c);
        }
        t.put("sites", l);
        return t;
    }
}
