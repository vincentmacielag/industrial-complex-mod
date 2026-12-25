/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.map;

import net.indcomplex.map.MapLayers;
import net.indcomplex.map.MapNet;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.neoforged.neoforge.network.PacketDistributor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public final class MapData {
    private MapData() {}

    public static final class Mark {
        public String layer, id, name = "", text = "", button = "";
        public int x, z, color, width, depth;
        public MapLayers.Icon icon = MapLayers.Icon.DOT;
        public int[] route;
        private double fromX, fromZ;
        private long moved;
        /** Where to draw it now: a mark that moved between two answers glides from the old spot to the new one. */
        public double drawX() { double k = glide(); return fromX + (x - fromX) * k; }
        public double drawZ() { double k = glide(); return fromZ + (z - fromZ) * k; }
        private double glide() { return Math.max(0, Math.min(1, (System.currentTimeMillis() - moved) / (double) EVERY)); }
        public String key() { return layer + "/" + id; }
        /** A mark the client makes itself (towns come from the map data, not from the server). */
        public static Mark local(String layer, String id, String name, int x, int z, MapLayers.Icon icon, int color) {
            Mark m = new Mark();
            m.layer = layer; m.id = id; m.name = name; m.x = x; m.z = z; m.icon = icon; m.color = color; m.fromX = x; m.fromZ = z;
            return m;
        }
    }

    public static final class Layer {
        public String id, name = "";
        public int color;
        public MapLayers.Icon icon = MapLayers.Icon.DOT;
        private boolean onByDefault = true;
        public final List<Mark> marks = new ArrayList<>();
        public boolean on() { return onByDefault ^ flipped().contains(id); }
    }

    static final long EVERY = 2000;
    private static boolean searching;
    private static final Map<String, Layer> LAYERS = new LinkedHashMap<>();
    private static Set<String> flip;
    private static long asked, seen;
    private static String said = "";
    private static long saidAt;
    private static int version;
    private static List<int[]> roads = List.of(); // maptrue: {kind, x, z, ...}
    private static int roadVersion;
    public static List<int[]> roads() { return roads; }

    public static List<Layer> layers() { return new ArrayList<>(LAYERS.values()); }
    /** Goes up with every answer, so a view can tell that lists changed. */
    public static int version() { return version; }
    /** The sentence a mark's button answered with (shown for 8 s). */
    public static String said() { return System.currentTimeMillis() - saidAt < 8000 ? said : ""; }

    /** A mark by {@link Mark#key}, also in a layer that is switched off but was loaded for a search. */
    public static Mark find(String key) {
        if (key == null) return null;
        for (Layer l : LAYERS.values()) for (Mark m : l.marks) if (m.key().equals(key)) return m;
        return null;
    }

    /** Call every frame while a map is drawn: asks the server at most every 2 s, from scratch after a pause. */
    public static void poll() {
        long now = System.currentTimeMillis();
        boolean fresh = now - seen > 1500;
        seen = now;
        if (!fresh && now - asked < EVERY) return;
        if (Minecraft.getInstance().getConnection() == null) return;
        if (fresh) { MapNet.clientState = MapData::receive; LAYERS.clear(); searching = false; }
        send(fresh);
    }
    private static void send(boolean fresh) {
        asked = System.currentTimeMillis();
        CompoundTag t = new CompoundTag();
        t.putBoolean("fresh", fresh);
        ListTag f = new ListTag();
        if (searching) { for (Layer l : LAYERS.values()) if (!l.onByDefault) f.add(StringTag.valueOf(l.id)); }   // everything on
        else for (String s : flipped()) f.add(StringTag.valueOf(s));
        t.put("flip", f);
        t.putInt("rv", roadVersion);
        try { PacketDistributor.sendToServer(new MapNet.Ask(t)); } catch (Throwable ignored) {}
    }

    public static void search(boolean on) {
        if (searching == on) return;
        searching = on;
        send(true);
    }
    public static void refresh() { send(true); }
    public static boolean isOn(String clientLayer) { return !flipped().contains(clientLayer); }

    public static void toggle(String layer) {
        Set<String> f = flipped();
        if (!f.remove(layer)) f.add(layer);
        try { Files.write(file(), f); } catch (Exception ignored) {}
        send(true);
    }
    public static void press(Mark m) {
        CompoundTag t = new CompoundTag();
        t.putString("press", m.layer); t.putString("id", m.id);
        try { PacketDistributor.sendToServer(new MapNet.Ask(t)); } catch (Throwable ignored) {}
    }

    private static Path file() { return Minecraft.getInstance().gameDirectory.toPath().resolve("indcomplex_map_layers.txt"); }
    private static Set<String> flipped() {
        if (flip == null) {
            flip = new LinkedHashSet<>();
            try { if (Files.exists(file())) flip.addAll(Files.readAllLines(file())); } catch (Exception ignored) {}
        }
        return flip;
    }

    static void receive(CompoundTag t) {
        if (t.contains("said")) { said = t.getString("said"); saidAt = System.currentTimeMillis(); return; }
        if (t.contains("roads")) {
            List<int[]> next0 = new java.util.ArrayList<>();
            for (Tag r : t.getList("roads", Tag.TAG_INT_ARRAY)) next0.add(((net.minecraft.nbt.IntArrayTag) r).getAsIntArray());
            roads = next0; roadVersion = t.getInt("rv");
        }
        ListTag ls = t.getList("layers", Tag.TAG_COMPOUND);
        Map<String, Layer> next = new LinkedHashMap<>();
        for (int i = 0; i < ls.size(); i++) {
            CompoundTag c = ls.getCompound(i);
            String id = c.getString("id");
            Layer old = LAYERS.get(id), l = new Layer();
            l.id = id; l.name = c.getString("n"); l.color = c.getInt("c"); l.icon = icon(c.getString("ic"), MapLayers.Icon.DOT); l.onByDefault = c.getBoolean("on");
            if (c.getBoolean("same")) { if (old != null) l.marks.addAll(old.marks); }
            else {
                Map<String, Mark> before = new HashMap<>();
                if (old != null) for (Mark m : old.marks) before.put(m.id, m);
                ListTag ms = c.getList("m", Tag.TAG_COMPOUND);
                for (int k = 0; k < ms.size(); k++) l.marks.add(read(l, ms.getCompound(k), before.get(ms.getCompound(k).getString("id"))));
            }
            next.put(id, l);
        }
        LAYERS.clear(); LAYERS.putAll(next); version++;
    }
    private static Mark read(Layer l, CompoundTag c, Mark before) {
        Mark m = new Mark();
        m.layer = l.id; m.id = c.getString("id"); m.name = c.getString("n"); m.x = c.getInt("x"); m.z = c.getInt("z");
        m.icon = icon(c.getString("ic"), l.icon); m.color = c.contains("c") ? c.getInt("c") : l.color;
        m.text = c.getString("t"); m.button = c.getString("b"); m.width = c.getInt("w"); m.depth = c.getInt("d");
        if (c.contains("r")) m.route = c.getIntArray("r");
        m.fromX = before == null ? m.x : before.drawX(); m.fromZ = before == null ? m.z : before.drawZ();
        m.moved = System.currentTimeMillis();
        return m;
    }
    private static MapLayers.Icon icon(String s, MapLayers.Icon other) {
        if (s.isEmpty()) return other;
        try { return MapLayers.Icon.valueOf(s); } catch (IllegalArgumentException e) { return other; }
    }
}
