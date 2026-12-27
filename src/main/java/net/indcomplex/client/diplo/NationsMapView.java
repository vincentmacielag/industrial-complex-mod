/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.diplo;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.math.Axis;
import net.indcomplex.client.map.MapData;
import net.indcomplex.client.map.MapIcons;
import net.indcomplex.map.MapLayers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;

import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

final class NationsMapView {
    record Town(String id, String name, String nation, String kind, int x, int z) {}
    static final int VIEW = 190;                    // square viewport of the Nations app in GUI pixels
    static final double PICKUP_BPS = 12.0;          // blocks per second of a pickup on a road, for the travel time
    static final String TOWNS = MapLayers.TOWNS;
    private static List<Town> sites;
    private static int minX = net.indcomplex.map.NationMap.ORG, minZ = minX, maxX = -minX, maxZ = -minX;
    private static final Set<String> SEEN = new HashSet<>();
    private static String seenKey = "";

    double cx, cz, zoom = 1.0;                      // zoom 1 = whole map in the viewport
    private double wantZoom = 1.0, anchorX, anchorZ, anchorPx, anchorPy;   // smooth zoom toward an anchor
    private boolean anchored;
    private long frame;
    int viewW = VIEW, viewH = VIEW;
    boolean showAll;                                // world map screen: every town, not only the ones visited
    private String picked;                          // MapData.Mark.key()
    private ListTag nations = new ListTag();

    static void load() {
        if (sites != null) return;
        sites = new ArrayList<>();
        try (var in = NationsMapView.class.getResourceAsStream("/data/indcomplex/nations_map/map.json")) {
            if (in == null) return;
            JsonObject o = JsonParser.parseReader(new InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            if (o.has("org") && o.has("n") && o.has("cell")) {       // the picture and the rasters cover org .. org + n * cell
                minX = minZ = o.get("org").getAsInt(); maxX = maxZ = minX + o.get("n").getAsInt() * o.get("cell").getAsInt();
            }
            if (o.has("sites")) for (JsonElement e : o.getAsJsonArray("sites")) {
                JsonObject s = e.getAsJsonObject();
                String kind = s.has("kind") ? s.get("kind").getAsString() : "";
                String name = s.has("name") ? s.get("name").getAsString() : "";
                if (name.isEmpty() || !(kind.equals("capital") || kind.equals("town") || kind.equals("colony") || kind.equals("village") || kind.equals("city") || kind.equals("insurgent_city") || kind.equals("insurgent_village"))) continue;
                sites.add(new Town(s.get("id").getAsString(), name, s.has("nation") ? s.get("nation").getAsString() : "", kind, s.get("x").getAsInt(), s.get("z").getAsInt()));
            }
        } catch (Throwable t) { /* capitals then come from the server state only */ }
    }
    static int spanX() { return Math.max(1, maxX - minX); }
    static int spanZ() { return Math.max(1, maxZ - minZ); }

    NationsMapView() { load(); centreOnMe(); }
    void centreOnMe() {
        var p = Minecraft.getInstance().player;
        if (p != null) { cx = p.getX(); cz = p.getZ(); } else { cx = (minX + maxX) / 2.0; cz = (minZ + maxZ) / 2.0; }
        anchored = false; clamp();
    }
    void centreOn(double x, double z, double atLeast) {
        cx = x; cz = z; anchored = false;
        if (zoom < atLeast) zoom = wantZoom = atLeast;
        clamp();
    }
    /** GUI pixels per block. */
    private double scale() { return Math.min(viewW / (double) spanX(), viewH / (double) spanZ()) * zoom; }
    private double maxZoom() {                       // about 400 blocks across at the closest
        return Math.max(4.0, Math.max(spanX(), spanZ()) / 400.0);
    }
    void clamp() {
        zoom = Math.max(1.0, Math.min(maxZoom(), zoom)); wantZoom = Math.max(1.0, Math.min(maxZoom(), wantZoom));
        double hx = viewW / scale() / 2, hz = viewH / scale() / 2;
        cx = hx * 2 >= spanX() ? (minX + maxX) / 2.0 : Math.max(minX + hx, Math.min(maxX - hx, cx));
        cz = hz * 2 >= spanZ() ? (minZ + maxZ) / 2.0 : Math.max(minZ + hz, Math.min(maxZ - hz, cz));
    }
    private void zoomAt(double factor, double px, double py) {   // px, py from the middle of the view
        anchorX = cx + px / scale(); anchorZ = cz + py / scale(); anchorPx = px; anchorPy = py; anchored = true;
        wantZoom = Math.max(1.0, Math.min(maxZoom(), wantZoom * factor));
    }
    void zoomBy(double f) { zoomAt(f, 0, 0); }
    void zoomAll() { anchorX = (minX + maxX) / 2.0; anchorZ = (minZ + maxZ) / 2.0; anchorPx = anchorPy = 0; anchored = true; wantZoom = 1.0; }
    private void animate() {
        long now = System.currentTimeMillis();
        double dt = Math.max(0, Math.min(100, now - frame)); frame = now;
        if (Math.abs(wantZoom - zoom) > zoom * 0.001) zoom *= Math.pow(wantZoom / zoom, 1 - Math.exp(-dt / 60.0));
        else zoom = wantZoom;
        if (anchored) { cx = anchorX - anchorPx / scale(); cz = anchorZ - anchorPy / scale(); if (zoom == wantZoom) anchored = false; }
        clamp();
    }
    void drag(double dx, double dz) { anchored = false; cx -= dx / scale(); cz -= dz / scale(); clamp(); }
    private double sx(int x0, double wx) { return x0 + viewW / 2.0 + (wx - cx) * scale(); }
    private double sz(int y0, double wz) { return y0 + viewH / 2.0 + (wz - cz) * scale(); }

    private static String fileFor() { return "indcomplex_seen_" + seenKey.replaceAll("[^A-Za-z0-9._-]", "_") + ".txt"; }
    private static void loadSeen() {
        var mc = Minecraft.getInstance();
        String key = mc.getCurrentServer() != null ? mc.getCurrentServer().ip : mc.getSingleplayerServer() != null ? "sp_" + mc.getSingleplayerServer().getWorldData().getLevelName() : "x";
        if (key.equals(seenKey)) return;
        seenKey = key; SEEN.clear();
        try { Path f = mc.gameDirectory.toPath().resolve(fileFor()); if (Files.exists(f)) SEEN.addAll(Files.readAllLines(f)); } catch (Exception ignored) {}
    }
    /** Marks towns the player has walked into (within 300 blocks). */
    static void discover() {
        load(); loadSeen();
        var p = Minecraft.getInstance().player; if (p == null) return;
        boolean ch = false;
        for (Town s : sites) if (!SEEN.contains(s.id()) && Math.abs(s.x() - p.getX()) < 300 && Math.abs(s.z() - p.getZ()) < 300) { SEEN.add(s.id()); ch = true; }
        if (ch) try { Files.write(Minecraft.getInstance().gameDirectory.toPath().resolve(fileFor()), SEEN); } catch (Exception ignored) {}
    }

    void nations(ListTag n) { nations = n; }
    /** Capitals always (from map.json, else the server state); other places once discovered. */
    List<MapData.Mark> towns() {
        List<MapData.Mark> l = new ArrayList<>(); Set<String> capNations = new HashSet<>();
        MapData.Mark spawn = MapData.Mark.local(TOWNS, "spawn", "Spawn", 0, 0, MapLayers.Icon.DOT, 0xFFFDE047);
        spawn.text = "Industrial Exchange, where new players start.";
        l.add(spawn);
        for (Town s : sites) if (s.kind().equals("capital")) { l.add(town(s.id(), s.name(), s.nation(), true, s.x(), s.z(), colorOf(s.nation()))); capNations.add(s.nation()); }
        for (int i = 0; i < nations.size(); i++) {
            CompoundTag n = nations.getCompound(i);
            if (n.contains("cx") && !capNations.contains(n.getString("id"))) l.add(town(n.getString("id") + "_cap", n.getString("name"), n.getString("id"), true, n.getInt("cx"), n.getInt("cz"), n.getInt("color")));
        }
        for (Town s : sites) if (!s.kind().equals("capital") && (showAll || SEEN.contains(s.id()))) l.add(town(s.id(), s.name(), s.nation(), false, s.x(), s.z(), s.nation().equals("dust_reckoning") ? 0xFF7F1D1D : colorOf(s.nation())));
        return l;
    }
    private MapData.Mark town(String id, String name, String nation, boolean capital, int x, int z, int color) {
        MapData.Mark m = MapData.Mark.local(TOWNS, id, name, x, z, capital ? MapLayers.Icon.CAPITAL : MapLayers.Icon.TOWN, color | 0xFF000000);
        m.text = (capital ? "Capital. " : "") + nationName(nation);
        return m;
    }
    private int colorOf(String id) {
        for (int i = 0; i < nations.size(); i++) if (nations.getCompound(i).getString("id").equals(id)) return nations.getCompound(i).getInt("color");
        return 0xFF9CA3AF;
    }
    private String nationName(String id) {
        for (int i = 0; i < nations.size(); i++) if (nations.getCompound(i).getString("id").equals(id)) return nations.getCompound(i).getString("name");
        return id.isEmpty() ? "Syndicate or independent" : id.equals("dust_reckoning") ? "The Dust Reckoning (insurgents)" : id;
    }

    /** Everything that is drawn and can be clicked now. */
    private List<MapData.Mark> visible() {
        List<MapData.Mark> l = new ArrayList<>();
        if (MapData.isOn(TOWNS)) l.addAll(towns());
        for (MapData.Layer layer : MapData.layers()) if (layer.on() && !layer.id.equals(TOWNS)) l.addAll(layer.marks);
        MapData.Mark p = picked();
        if (p != null && l.stream().noneMatch(m -> m.key().equals(p.key()))) l.add(p);   // picked in a search, its layer is off
        return l;
    }
    /** Every place with a name that has this in it, the nearest first. */
    List<MapData.Mark> find(String text) {
        String q = text.trim().toLowerCase(Locale.ROOT);
        List<MapData.Mark> l = new ArrayList<>(towns());
        for (MapData.Layer layer : MapData.layers()) if (!layer.id.equals(TOWNS)) l.addAll(layer.marks);
        l.removeIf(m -> !m.name.toLowerCase(Locale.ROOT).contains(q));
        var me = Minecraft.getInstance().player;
        if (me != null) l.sort(Comparator.comparingDouble(m -> Math.hypot(m.x - me.getX(), m.z - me.getZ())));
        return l;
    }

    MapData.Mark picked() {
        if (picked == null) return null;
        if (picked.startsWith(TOWNS + "/")) for (MapData.Mark m : towns()) if (m.key().equals(picked)) return m;
        return MapData.find(picked);
    }
    void pick(MapData.Mark m) { picked = m == null ? null : m.key(); }

    void draw(GuiGraphics g, Font font, ResourceLocation tex, int mapW, int mapH, int x, int y, ListTag nationList) {
        nations = nationList;
        discover(); MapData.poll(); animate();
        g.fill(x - 1, y - 1, x + viewW + 1, y + viewH + 1, 0xFF000000);
        g.fill(x, y, x + viewW, y + viewH, 0xFF1E293B);
        scissor(g, x, y, x + viewW, y + viewH);
        if (tex != null && mapW > 0) {
            g.pose().pushPose();
            g.pose().translate(sx(x, minX), sz(y, minZ), 0);
            g.pose().scale((float) (spanX() * scale() / mapW), (float) (spanZ() * scale() / mapH), 1);
            g.blit(tex, 0, 0, 0f, 0f, mapW, mapH, mapW, mapH);
            g.pose().popPose();
        }
        net.indcomplex.client.map.MapPen.roads(g, scale(), sx(x, 0), sz(y, 0), x, y, x + viewW, y + viewH);   // maptrue
        List<MapData.Mark> marks = visible();
        MapData.Mark sel = picked();
        String selKey = sel == null ? "" : sel.key();
        double s = scale();
        g.drawManaged(() -> drawMarks(g, x, y, marks, selKey, s));   // one batch: outside it every fill is a draw call of its own
        drawNationBanners(g, font, x, y);
        labels(g, font, x, y, marks, selKey);
        var me = Minecraft.getInstance().player;
        if (me != null) {
            g.pose().pushPose();
            g.pose().translate(sx(x, me.getX()), sz(y, me.getZ()), 0);
            g.pose().mulPose(Axis.ZP.rotationDegrees(me.getYRot() + 180f));
            for (int i = 0; i < 8; i++) g.fill(-i / 2 - 1, -5 + i, i / 2 + 2, -4 + i, 0xFF000000);
            for (int i = 0; i < 6; i++) g.fill(-i / 2, -4 + i, i / 2 + 1, -3 + i, 0xFF4ADE80);
            g.pose().popPose();
        }
        g.disableScissor();
    }
    private void drawMarks(GuiGraphics g, int x, int y, List<MapData.Mark> marks, String selKey, double s) {
        for (MapData.Mark m : marks) {                        // footprints and ways first, symbols over them
            boolean chosen = m.key().equals(selKey);
            if (m.width > 0 && m.width * s >= 6) {
                int x0 = (int) Math.round(sx(x, m.drawX() - m.width / 2.0)), z0 = (int) Math.round(sz(y, m.drawZ() - m.depth / 2.0));
                int w = (int) Math.round(m.width * s), d = Math.max(2, (int) Math.round(m.depth * s));
                g.fill(x0, z0, x0 + w, z0 + d, m.color & 0x00FFFFFF | 0x50000000);
                g.renderOutline(x0, z0, w, d, m.color | 0xFF000000);
            }
            if (m.route != null && (chosen || m.layer.equals(MapLayers.VEHICLES) || moving(m))) {
                for (int i = 0; chosen && i + 3 < m.route.length; i += 2)   // a dark rim under the chosen way
                    line(g, sx(x, m.route[i]), sz(y, m.route[i + 1]), sx(x, m.route[i + 2]), sz(y, m.route[i + 3]), 4, 0xC0000000);
                for (int i = 0; i + 3 < m.route.length; i += 2)
                    line(g, sx(x, m.route[i]), sz(y, m.route[i + 1]), sx(x, m.route[i + 2]), sz(y, m.route[i + 3]), chosen ? 2 : 1, m.color & 0x00FFFFFF | (chosen ? 0xFF000000 : 0xC0000000));
                int n = m.route.length;
                if (n >= 4) { int ex = (int) Math.round(sx(x, m.route[n - 2])), ez = (int) Math.round(sz(y, m.route[n - 1])); g.fill(ex - 2, ez - 2, ex + 2, ez + 2, m.color | 0xFF000000); }
            }
        }
        for (MapData.Mark m : marks) {
            double px = sx(x, m.drawX()), pz = sz(y, m.drawZ());
            if (px < x - 8 || px > x + viewW + 8 || pz < y - 8 || pz > y + viewH + 8) continue;
            g.pose().pushPose();
            g.pose().translate(px, pz, 0);
            boolean minor = !near(s) && !m.key().equals(selKey) && (m.icon == MapLayers.Icon.TOWN && m.layer.equals(TOWNS) || m.icon == MapLayers.Icon.AIRPORT_CLOSED || m.layer.equals("places"));
            if (minor) { g.fill(-2, -2, 2, 2, 0xFF000000); g.fill(-1, -1, 1, 1, m.color | 0xFF000000); }   // small places are dots until zoomed in
            else MapIcons.draw(g, m.icon, m.color);
            if (m.key().equals(selKey)) g.renderOutline(-7, -7, 14, 14, 0xFFFBBF24);
            g.pose().popPose();
        }
    }
    /** The scissor of GuiGraphics ignores the pose, so a fitted (scaled) screen has to be worked out by hand. */
    private static void scissor(GuiGraphics g, int x0, int y0, int x1, int y1) {
        var m = g.pose().last().pose();
        var a = m.transformPosition(new org.joml.Vector3f(x0, y0, 0));
        var b = m.transformPosition(new org.joml.Vector3f(x1, y1, 0));
        g.enableScissor((int) Math.floor(a.x), (int) Math.floor(a.y), (int) Math.ceil(b.x), (int) Math.ceil(b.y));
    }
    private static boolean moving(MapData.Mark m) { return m.icon == MapLayers.Icon.TRUCK && m.route != null && m.layer.equals(MapLayers.VEHICLES); }
    private static void line(GuiGraphics g, double x0, double y0, double x1, double y1, int thick, int color) {
        double len = Math.hypot(x1 - x0, y1 - y0);
        if (len < 0.5 || len > 20000) return;
        g.pose().pushPose();
        g.pose().translate(x0, y0, 0);
        g.pose().mulPose(Axis.ZP.rotation((float) Math.atan2(y1 - y0, x1 - x0)));
        g.fill(0, -thick / 2, (int) Math.ceil(len), thick - thick / 2, color);
        g.pose().popPose();
    }
    /** Bold country-name + alliance bloc banners drawn over each nation's territory so it's immediately clear which country is which. */
    private void drawNationBanners(GuiGraphics g, Font font, int x, int y) {
        if (nations == null || nations.isEmpty()) return;
        // Anchor each country banner at its homeland capital so frontier islands don't drag it onto Spawn
        Map<String, double[]> centers = new HashMap<>();
        if (sites != null) {
            for (Town t : sites) {
                if (t.nation().isEmpty() || !t.kind().equals("capital")) continue;
                centers.put(t.nation(), new double[]{t.x(), t.z(), 1.0});
            }
        }
        for (int i = 0; i < nations.size(); i++) {
            CompoundTag n = nations.getCompound(i);
            String id = n.getString("id");
            if (id.isEmpty() || id.equals("dust_reckoning")) continue;
            double wx, wz;
            double[] acc = centers.get(id);
            if (acc != null && acc[2] > 0) { wx = acc[0] / acc[2]; wz = acc[1] / acc[2]; }
            else if (n.contains("cx")) { wx = n.getInt("cx"); wz = n.getInt("cz"); }
            else continue;
            int px = (int) Math.round(sx(x, wx)), pz = (int) Math.round(sz(y, wz)) - 14;
            if (px < x - 60 || px > x + viewW + 60 || pz < y - 16 || pz > y + viewH + 16) continue;
            String name = n.getString("name").toUpperCase(Locale.ROOT);
            String bloc = blocTag(id);
            int blocCol = blocColor(id);
            int natCol = n.getInt("color") | 0xFF000000;
            String line = name + " [" + bloc + "]";
            int tw = font.width(line);
            int bx0 = px - tw / 2 - 4, by0 = pz - 2, bx1 = px + tw / 2 + 4, by1 = pz + 10;
            g.fill(bx0, by0, bx1, by1, 0xCC0A1018);
            g.fill(bx0, by0, bx0 + 3, by1, natCol);
            g.renderOutline(bx0, by0, bx1 - bx0, by1 - by0, blocCol & 0x00FFFFFF | 0xAA000000);
            int nw = font.width(name + " ");
            g.drawString(font, name + " ", bx0 + 5, by0 + 2, 0xFFF8FAFC, true);
            g.drawString(font, "[" + bloc + "]", bx0 + 5 + nw, by0 + 2, blocCol, true);
        }
    }
    static String blocTag(String id) {
        if ("valemont".equals(id)) return "WEST · US";
        var b = net.indcomplex.factions.FactionDoctrine.of(id);
        return switch (b) { case WESTERN -> "WEST"; case EASTERN -> "EAST"; case MIDDLE -> "MID"; };
    }
    static int blocColor(String id) {
        var b = net.indcomplex.factions.FactionDoctrine.of(id);
        return switch (b) { case WESTERN -> 0xFF38BDF8; case EASTERN -> 0xFFF87171; case MIDDLE -> 0xFFFBBF24; };
    }

    /** Zoomed in enough for every symbol and name: 1,000 blocks are 45 pixels or more. */
    private static boolean near(double scale) { return scale * 1000 >= 45; }
    /** Names where there is room: the picked one first, then capitals and friends, then the rest once zoomed in. */
    private void labels(GuiGraphics g, Font font, int x, int y, List<MapData.Mark> marks, String selKey) {
        boolean close = near(scale());
        List<net.indcomplex.map.MapPaint.Name> names = new ArrayList<>();
        for (MapData.Mark m : marks) {
            boolean chosen = m.key().equals(selKey), first = m.icon == MapLayers.Icon.CAPITAL || m.layer.equals(MapLayers.PLAYERS) || m.name.equals("Spawn");
            if (!chosen && !first && !close) continue;
            names.add(new net.indcomplex.map.MapPaint.Name((int) Math.round(sx(x, m.drawX())), (int) Math.round(sz(y, m.drawZ())), m.name, chosen ? 0 : first ? 1 : 2));
        }
        for (var p : net.indcomplex.map.MapPaint.names(names, font::width, x, y, x + viewW, y + viewH))
            g.drawString(font, p.line(), p.x(), p.y(), p.rank() == 0 ? 0xFFFBBF24 : 0xFFFFFFFF, true);
    }

    /** Picks what is under the mouse; clicking again at the same spot goes on to the next thing lying there. */
    boolean click(double mx, double my, int x, int y) {
        if (!inside(mx, my, x, y)) return false;
        List<MapData.Mark> hit = new ArrayList<>();
        for (MapData.Mark m : visible()) {
            double dx = sx(x, m.drawX()) - mx, dz = sz(y, m.drawZ()) - my;
            boolean in = dx * dx + dz * dz <= 36 || m.width > 0 && Math.abs(dx) <= m.width * scale() / 2 && Math.abs(dz) <= m.depth * scale() / 2;
            if (in) hit.add(m);
        }
        hit.sort(Comparator.comparingDouble(m -> Math.hypot(sx(x, m.drawX()) - mx, sz(y, m.drawZ()) - my)));
        if (hit.isEmpty()) { picked = null; return true; }
        int at = -1;
        for (int i = 0; i < hit.size(); i++) if (hit.get(i).key().equals(picked)) at = i;
        picked = hit.get((at + 1) % hit.size()).key();
        return true;
    }
    boolean inside(double mx, double my, int x, int y) { return mx >= x && my >= y && mx < x + viewW && my < y + viewH; }
    void scroll(double mx, double my, int x, int y, double amt) { zoomAt(amt > 0 ? 1.4 : 1 / 1.4, mx - x - viewW / 2.0, my - y - viewH / 2.0); }
}
