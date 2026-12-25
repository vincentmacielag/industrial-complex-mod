/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.map;

import net.indcomplex.IndComplex;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

public final class MapLayers {
    private MapLayers() {}

    public static final String TOWNS = "towns", PORTS = "ports", AIRPORTS = "airports", SHOPS = "shops", YARDS = "yards",
            SHIPYARDS = "shipyards", LAND_SALE = "land_sale", LAND_OWN = "land_own", LAUNCH = "launch", ROBOTS = "robots",
            VEHICLES = "vehicles", TRAFFIC = "traffic", PLAYERS = "players", HIDEOUTS = "hideouts";

    /** Pixel symbols of the map. New ones go at the END (they travel as names, the order is free but keep it). */
    public enum Icon { DOT, CAPITAL, TOWN, PORT, BERTH, AIRPORT, AIRPORT_CLOSED, SHOP, YARD, SHIPYARD, LAND_SALE, LAND_OWN, BUILDING, HQ, LAUNCH, ROBOT, TRUCK, SHIP, PLANE, ROCKET, PLAYER, HIDEOUT, WARNING }

    public record Layer(String id, String name, Icon icon, int color, boolean onByDefault) {}

    /** One thing on the map. Fluent setters; only id, name and position are needed. */
    public static final class Mark {
        public static final int MAX_TEXT = 240, MAX_POINTS = 64;
        public final String id, name;
        public final int x, z;
        public Icon icon;               // null = the layer's
        public int color;               // 0 = the layer's
        public String text = "";        // short, one or two sentences; "\n" starts a new line
        public int[] route;             // x0, z0, x1, z1, ... : a way or a line
        public int width, depth;        // > 0: a footprint in blocks centred on x, z (land, buildings)
        public String button = "";
        public Function<ServerPlayer, String> press;

        private Mark(String id, String name, int x, int z) { this.id = id; this.name = name == null ? "" : name; this.x = x; this.z = z; }
        public static Mark at(String id, String name, int x, int z) { return new Mark(id, name, x, z); }
        public Mark icon(Icon i) { icon = i; return this; }
        public Mark color(int argb) { color = argb | 0xFF000000; return this; }
        public Mark text(String t) { text = t == null ? "" : t.length() > MAX_TEXT ? t.substring(0, MAX_TEXT) : t; return this; }
        /** The way as x, z pairs; long ways are thinned to MAX_POINTS points, both ends kept. */
        public Mark route(int... xz) { route = thin(xz); return this; }
        public Mark area(int w, int d) { width = Math.max(0, w); depth = Math.max(0, d); return this; }
        /** A button in the details; the server runs it only while this mark is still offered to the player. The returned sentence is shown. */
        public Mark button(String label, Function<ServerPlayer, String> onPress) { button = label == null ? "" : label; press = onPress; return this; }
    }

    @FunctionalInterface
    public interface Provider { void marks(ServerPlayer player, Consumer<Mark> out); }

    public static final int MAX_PER_LAYER = 300;
    private static final Map<String, Layer> LAYERS = new LinkedHashMap<>();
    private static final Map<String, List<Provider>> PROVIDERS = new LinkedHashMap<>();

    static {
        define(TOWNS, "Towns", Icon.TOWN, 0xFF9CA3AF, true);
        define(PORTS, "Ports and berths", Icon.PORT, 0xFF38BDF8, true);
        define(AIRPORTS, "Airports", Icon.AIRPORT, 0xFFE5E7EB, true);
        define(SHOPS, "Shops", Icon.SHOP, 0xFFFBBF24, false);
        define(YARDS, "Truck yards", Icon.YARD, 0xFFFB923C, true);
        define(SHIPYARDS, "Shipyards", Icon.SHIPYARD, 0xFF22D3EE, true);
        define(LAND_SALE, "Land for sale", Icon.LAND_SALE, 0xFFA3E635, false);
        define(LAND_OWN, "Your land and buildings", Icon.LAND_OWN, 0xFF22C55E, true);
        define(LAUNCH, "Launch sites", Icon.LAUNCH, 0xFFF472B6, true);
        define(ROBOTS, "Your robots", Icon.ROBOT, 0xFFC4B5FD, true);
        define(VEHICLES, "Your vehicles under way", Icon.TRUCK, 0xFF4ADE80, true);
        define(TRAFFIC, "Other traffic", Icon.TRUCK, 0xFF94A3B8, false);
        define(PLAYERS, "Friends", Icon.PLAYER, 0xFF60A5FA, true);
        define(HIDEOUTS, "Known hideouts", Icon.HIDEOUT, 0xFFEF4444, true);
    }

    private static void define(String id, String name, Icon icon, int color, boolean on) { LAYERS.put(id, new Layer(id, name, icon, color, on)); }

    public static synchronized void layer(Layer l) { LAYERS.putIfAbsent(l.id(), l); }

    public static synchronized void add(String layer, Provider p) {
        LAYERS.putIfAbsent(layer, new Layer(layer, layer, Icon.DOT, 0xFFE5E7EB, true));
        PROVIDERS.computeIfAbsent(layer, k -> new ArrayList<>()).add(p);
    }

    public static synchronized List<Layer> layers() { return List.copyOf(LAYERS.values()); }
    public static synchronized boolean fed(String layer) { return PROVIDERS.containsKey(layer); }

    /** All marks of one layer for this player. A provider that throws is skipped (and logged once a minute at most). */
    public static List<Mark> marks(ServerPlayer player, String layer) {
        List<Provider> ps;
        synchronized (MapLayers.class) { ps = PROVIDERS.containsKey(layer) ? List.copyOf(PROVIDERS.get(layer)) : List.of(); }
        List<Mark> out = new ArrayList<>();
        for (Provider p : ps) {
            try { p.marks(player, m -> { if (m != null && out.size() < (layer.equals("places") ? 2 * MAX_PER_LAYER : MAX_PER_LAYER)) out.add(m); }); }
            catch (Throwable t) {
                failures++;
                long now = System.currentTimeMillis();
                if (now - lastError > 60_000) { lastError = now; IndComplex.LOG.error("map layer {}: a provider failed", layer, t); }
            }
        }
        return out;
    }
    private static long lastError;
    private static volatile int failures;
    /** How often a provider has thrown since the start (self check). */
    public static int failures() { return failures; }

    static int[] thin(int[] xz) {
        if (xz == null || xz.length < 4) return null;
        int n = xz.length / 2;
        if (n <= Mark.MAX_POINTS) return java.util.Arrays.copyOf(xz, n * 2);
        int[] out = new int[Mark.MAX_POINTS * 2];
        for (int i = 0; i < Mark.MAX_POINTS; i++) {
            int k = (int) Math.round(i * (n - 1.0) / (Mark.MAX_POINTS - 1));
            out[i * 2] = xz[k * 2]; out[i * 2 + 1] = xz[k * 2 + 1];
        }
        return out;
    }
}
