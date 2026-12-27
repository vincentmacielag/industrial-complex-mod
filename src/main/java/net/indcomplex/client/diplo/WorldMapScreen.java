/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.diplo;

import net.indcomplex.client.map.MapData;
import net.indcomplex.client.map.MapIcons;
import net.indcomplex.factions.Diplo;
import net.indcomplex.map.MapLayers;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * Full screen map of the whole world (key J). Left: the map (wheel zooms, drag moves, click picks). Right: search, then the layers
 * (click to switch on and off, they are the legend too), the search results, or the details of the picked place.
 */
public class WorldMapScreen extends Screen {
    private final NationsMapView mv = new NationsMapView();
    private CompoundTag st = new CompoundTag();
    private EditBox search;
    private String query = "", shownFor = "";
    private int mapX, mapY, sideX, sideW, listY, listH, scroll, seen = -1;
    private final List<Row> rows = new ArrayList<>();
    private Button waypoint, clear, act, back;

    /** One line of the side panel: its height, how it looks and what a click does. */
    private record Row(int h, Draw draw, Runnable click) {}
    private interface Draw { void at(GuiGraphics g, int x, int y); }

    public WorldMapScreen() { super(Component.literal("World map")); mv.showAll = true; }

    static void open() {
        net.minecraft.client.Minecraft.getInstance().setScreen(new WorldMapScreen());
        try { PacketDistributor.sendToServer(new Diplo.ReqPayload("open", "", "")); } catch (Throwable ignored) {}
    }
    /** A shipyard was given up: the map on screen asks again. */
    public static void yardGone(String id) { MapData.refresh(); }
    void apply(CompoundTag t) { st = t; seen = -1; }
    private ListTag nations() { return st.getList("nations", Tag.TAG_COMPOUND); }

    @Override protected void init() {
        sideW = Math.max(108, Math.min(180, width * 3 / 10));
        mapX = 5; mapY = 18;
        sideX = width - sideW - 4;
        mv.viewW = Math.max(60, sideX - mapX - 5); mv.viewH = Math.max(60, height - mapY - 5);
        mv.clamp();
        search = new EditBox(font, sideX, mapY, sideW, 14, Component.literal("Search by name"));
        search.setMaxLength(40);
        search.setHint(Component.literal("Search by name"));
        search.setValue(query);
        search.setResponder(s -> { query = s; scroll = 0; seen = -1; MapData.search(!s.isBlank()); if (!s.isBlank()) mv.pick(null); });
        addRenderableWidget(search);
        int bw = (sideW - 6) / 4, by = mapY + 17;
        addRenderableWidget(Button.builder(Component.literal("+"), b -> mv.zoomBy(1.6)).bounds(sideX, by, bw, 14).build());
        addRenderableWidget(Button.builder(Component.literal("-"), b -> mv.zoomBy(1 / 1.6)).bounds(sideX + bw + 2, by, bw, 14).build());
        addRenderableWidget(Button.builder(Component.literal("Me"), b -> mv.centreOnMe()).bounds(sideX + (bw + 2) * 2, by, bw, 14).build());
        addRenderableWidget(Button.builder(Component.literal("All"), b -> mv.zoomAll()).bounds(sideX + (bw + 2) * 3, by, sideW - (bw + 2) * 3, 14).build());
        listY = by + 18;
        int half = (sideW - 2) / 2, y3 = height - 19, y2 = y3 - 16, y1 = y2 - 16;
        waypoint = addRenderableWidget(Button.builder(Component.literal("Set waypoint"), b -> { var m = mv.picked(); if (m != null) DiploClient.setTarget(m.name, m.x, m.z); seen = -1; }).bounds(sideX, y1, sideW, 14).build());
        act = addRenderableWidget(Button.builder(Component.literal("-"), b -> { var m = mv.picked(); if (m != null) MapData.press(m); }).bounds(sideX, y2, sideW, 14).build());
        back = addRenderableWidget(Button.builder(Component.literal("Back"), b -> { mv.pick(null); scroll = 0; seen = -1; }).bounds(sideX, y3, half, 14).build());
        clear = addRenderableWidget(Button.builder(Component.literal("No waypoint"), b -> { DiploClient.clearTarget(); seen = -1; }).bounds(sideX + half + 2, y3, sideW - half - 2, 14).build());
        seen = -1;
    }

    /** Rebuilds the side panel and the buttons under it. */
    private void refresh() {
        MapData.Mark p = mv.picked();
        waypoint.visible = back.visible = p != null;
        act.visible = p != null && !p.button.isEmpty();
        if (act.visible) act.setMessage(Component.literal(font.width(p.button) <= sideW - 6 ? p.button : font.plainSubstrByWidth(p.button, sideW - 12) + ".."));
        clear.visible = DiploClient.hasTarget();
        int bottom = height - 4;
        if (p != null) bottom = height - 53;
        else if (clear.visible) bottom = height - 21;
        listH = Math.max(12, bottom - listY);
        rows.clear();
        int tw = sideW - 4;
        if (p != null) {
            for (MapDetails.Line l : MapDetails.of(font, p, tw)) text(l, null);
        } else if (!query.isBlank()) {
            List<MapData.Mark> found = mv.find(query);
            if (found.isEmpty()) note("Nothing with that name.", NationsScreen.DIM);
            for (MapData.Mark m : found.subList(0, Math.min(60, found.size()))) {
                List<MapDetails.Line> ls = new ArrayList<>();
                MapDetails.wrap(font, ls, m.name, tw - 12, NationsScreen.TEXT);
                rows.add(new Row(ls.size() * 10 + 2, (g, x, y) -> {
                    MapIcons.draw(g, m.icon, m.color, x + 4, y + 4);
                    for (int i = 0; i < ls.size(); i++) g.drawString(font, ls.get(i).text(), x + 12, y + i * 10, NationsScreen.TEXT, false);
                }, () -> { mv.pick(m); mv.centreOn(m.x, m.z, 6); scroll = 0; seen = -1; }));
            }
            if (found.size() > 60) note((found.size() - 60) + " more: type more of the name.", NationsScreen.DIM);
        } else {
            layerRow(MapLayers.TOWNS, "Towns", MapLayers.Icon.TOWN, 0xFF9CA3AF, MapData.isOn(MapLayers.TOWNS), mv.towns().size());
            for (MapData.Layer l : MapData.layers()) if (!l.id.equals(MapLayers.TOWNS)) layerRow(l.id, l.name, l.icon, l.color, l.on(), l.on() ? l.marks.size() : -1);
            note("Click a row to show or hide it. Click a place on the map for details.", NationsScreen.DIM);
            ListTag ns = nations();
            if (!ns.isEmpty()) note("Nations (click to jump)", NationsScreen.TEXT);
            for (int i = 0; i < ns.size(); i++) {
                CompoundTag n = ns.getCompound(i); String id = n.getString("id");
                int col = id.equals("dust_reckoning") ? 0xFF7F1D1D : n.getInt("color") | 0xFF000000;
                String baseName = id.equals("dust_reckoning") ? "Insurgents" : n.getString("name");
                String tag = id.equals("dust_reckoning") ? "" : " [" + NationsMapView.blocTag(id) + "]";
                int tagCol = id.equals("dust_reckoning") ? NationsScreen.DIM : NationsMapView.blocColor(id);
                int cx = n.contains("cx") ? n.getInt("cx") : 0, cz = n.contains("cz") ? n.getInt("cz") : 0;
                boolean hasPos = n.contains("cx");
                List<MapDetails.Line> ls = new ArrayList<>();
                MapDetails.wrap(font, ls, baseName + tag, tw - 12, NationsScreen.TEXT);
                rows.add(new Row(ls.size() * 10 + 1, (g, x, y) -> {
                    g.fill(x + 1, y + 1, x + 8, y + 8, col);
                    if (ls.size() == 1 && !tag.isEmpty()) {
                        g.drawString(font, baseName, x + 12, y, NationsScreen.TEXT, false);
                        g.drawString(font, tag, x + 12 + font.width(baseName), y, tagCol, false);
                    } else {
                        for (int k = 0; k < ls.size(); k++) g.drawString(font, ls.get(k).text(), x + 12, y + k * 10, NationsScreen.TEXT, false);
                    }
                }, hasPos ? () -> { mv.centreOn(cx, cz, 3.0); } : null));
            }
        }
        scroll = Math.max(0, Math.min(scroll, total() - listH));
    }
    private void text(MapDetails.Line l, Runnable click) { rows.add(new Row(10, (g, x, y) -> g.drawString(font, l.text(), x, y, l.color(), false), click)); }
    private void note(String s, int color) {
        List<MapDetails.Line> ls = new ArrayList<>();
        MapDetails.wrap(font, ls, s, sideW - 4, color);
        rows.add(new Row(3, (g, x, y) -> {}, null));
        for (MapDetails.Line l : ls) text(l, null);
    }
    private void layerRow(String id, String name, MapLayers.Icon icon, int color, boolean on, int count) {
        List<MapDetails.Line> ls = new ArrayList<>();
        MapDetails.wrap(font, ls, count >= 0 ? name + " (" + count + ")" : name, sideW - 4 - 24, on ? NationsScreen.TEXT : NationsScreen.DIM);
        rows.add(new Row(ls.size() * 10 + 2, (g, x, y) -> {
            g.renderOutline(x, y, 9, 9, on ? NationsScreen.TEXT : NationsScreen.DIM);
            if (on) g.fill(x + 2, y + 2, x + 7, y + 7, 0xFF4ADE80);
            MapIcons.draw(g, icon, on ? color : 0xFF4B5563, x + 16, y + 4);
            for (int i = 0; i < ls.size(); i++) g.drawString(font, ls.get(i).text(), x + 24, y + i * 10, ls.get(i).color(), false);
        }, () -> { MapData.toggle(id); seen = -1; }));
    }
    private int total() { int h = 0; for (Row r : rows) h += r.h(); return h; }

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, 0xFA101418);
        g.drawString(font, "World map", mapX, 6, 0xFFFFFFFF, false);
        String zoom = "Zoom x" + (Math.round(mv.zoom * 10) / 10.0);
        g.drawString(font, zoom, mapX + mv.viewW - font.width(zoom), 6, NationsScreen.DIM, false);
        mv.draw(g, font, NationsScreen.hasMap() ? NationsScreen.MAP : null, NationsScreen.mapW, NationsScreen.mapH, mapX, mapY, nations());
        String said = MapData.said();
        if (!said.isEmpty()) {
            List<MapDetails.Line> ls = new ArrayList<>();
            MapDetails.wrap(font, ls, said, mv.viewW - 10, NationsScreen.AMBER);
            int y = mapY + mv.viewH - ls.size() * 10 - 4;
            g.fill(mapX, y - 3, mapX + mv.viewW, mapY + mv.viewH, 0xE0101418);
            for (MapDetails.Line l : ls) { g.drawString(font, l.text(), mapX + 5, y, l.color(), false); y += 10; }
        }
        String state = MapData.version() + "|" + (mv.picked() == null ? "" : mv.picked().key()) + "|" + query;
        long tick = System.currentTimeMillis() / 500;
        if (seen < 0 || !state.equals(shownFor) || tick != lastTick) { refresh(); shownFor = state; lastTick = tick; seen = 0; }
        g.enableScissor(sideX, listY, sideX + sideW, listY + listH);
        int y = listY - scroll;
        for (Row r : rows) { if (y + r.h() > listY && y < listY + listH) r.draw().at(g, sideX, y + 1); y += r.h(); }
        g.disableScissor();
        int all = total();
        if (all > listH) {
            int bar = Math.max(8, listH * listH / all), top = listY + (listH - bar) * scroll / Math.max(1, all - listH);
            g.fill(sideX + sideW + 1, top, sideX + sideW + 3, top + bar, 0xFF6B7280);
        }
        super.render(g, mx, my, pt);
    }
    private long lastTick;
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) {}
    @Override public boolean isPauseScreen() { return false; }
    @Override public void removed() { MapData.search(false); super.removed(); }

    @Override public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (mv.inside(mx, my, mapX, mapY)) { mv.scroll(mx, my, mapX, mapY, sy); return true; }
        if (mx >= sideX && my >= listY && my < listY + listH) { scroll = Math.max(0, Math.min(Math.max(0, total() - listH), scroll - (int) Math.round(sy * 20))); return true; }
        return super.mouseScrolled(mx, my, sx, sy);
    }
    private boolean onMap;
    @Override public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (button == 0 && onMap) { mv.drag(dx, dy); return true; }
        return super.mouseDragged(mx, my, button, dx, dy);
    }
    private double downX, downY;
    @Override public boolean mouseReleased(double mx, double my, int button) {
        if (button == 0 && onMap) {
            onMap = false;
            if (Math.abs(mx - downX) + Math.abs(my - downY) < 4) { mv.click(mx, my, mapX, mapY); scroll = 0; seen = -1; }   // a click, not a drag
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }
    @Override public boolean mouseClicked(double mx, double my, int button) {
        onMap = false;
        if (mv.inside(mx, my, mapX, mapY)) {
            if (button == 0) { onMap = true; downX = mx; downY = my; setFocused(null); }
            return true;
        }
        if (super.mouseClicked(mx, my, button)) return true;
        if (mx >= sideX && mx < sideX + sideW && my >= listY && my < listY + listH) {
            double y = listY - scroll;
            for (Row r : rows) { if (my >= y && my < y + r.h()) { if (r.click() != null) r.click().run(); return true; } y += r.h(); }
            return true;
        }
        return false;
    }
    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (!(search != null && search.isFocused()) && DiploClient.MAP_KEY != null && DiploClient.MAP_KEY.matches(key, scan)) { onClose(); return true; }
        return super.keyPressed(key, scan, mods);
    }
}
