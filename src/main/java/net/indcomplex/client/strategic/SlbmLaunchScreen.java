/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.strategic;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import net.indcomplex.factions.FactionDoctrine;
import net.indcomplex.map.NationMap;
import net.indcomplex.strategic.SlbmEntity;
import net.indcomplex.strategic.SlbmNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Interactive Strategic MIRV Target Selection & SLBM Launch Control Console.
 * Features:
 * - Pan & zoom strategic world map with real nation borders/capitals and submarine range ring
 * - Independent per-warhead MIRV targeting (1..4 Trident II D5LE, 1..3 RSM-56 Bulava) via map click OR manual X/Z entry
 * - Color-coded crosshairs + curved ballistic trajectory arc previews
 * - Payload mode switch (Heavy Conventional MIRV vs Strategic Nuclear) with 2-step PAL Nuclear Arming Safety Switch
 */
public final class SlbmLaunchScreen extends Screen {
    private static final ResourceLocation MAP_TEX = ResourceLocation.fromNamespaceAndPath("indcomplex", "textures/gui/nations_map.png");
    private static int mapTexW = -2, mapTexH = 0;

    private static final int[] SLOT_COLORS = {0xFF38BDF8, 0xFF4ADE80, 0xFFF472B6, 0xFFFB923C};
    private static final int BG_DARK = 0xFA090E17;
    private static final int PANEL_BG = 0xFF101928;
    private static final int BORDER = 0xFF263852;
    private static final int TEXT = 0xFFE8EEF5;
    private static final int DIM = 0xFF8A9BB3;
    private static final int GOLD = 0xFFFBBF24;
    private static final int RED = 0xFFEF4444;
    private static final int GREEN = 0xFF22C55E;

    private record MapSite(String name, String nation, String kind, int x, int z) {}
    private static List<MapSite> mapSites;
    private static int minX = NationMap.ORG, minZ = NationMap.ORG, maxX = -NationMap.ORG, maxZ = -NationMap.ORG;

    private record Hit(int x, int y, int w, int h, Runnable action) {}
    private final List<Hit> hits = new ArrayList<>();

    private int requestedShipId;
    private CompoundTag state = new CompoundTag();
    private boolean initializedCenter;

    // Map pan & zoom state
    private double cx, cz, zoom = 1.2, wantZoom = 1.2;
    private int mapX, mapY, mapW, mapH;
    private int sideX, sideW;
    private boolean draggingMap;
    private double downX, downY;

    // MIRV Targeting state (up to 4 slots)
    private final boolean[] slotSet = new boolean[4];
    private final int[] slotX = new int[4];
    private final int[] slotZ = new int[4];
    private int selectedSlot = 0;

    // Payload & 2-step PAL nuclear safety switches
    private boolean nuclearMode = false;
    private boolean palKey1 = false;
    private boolean palKey2 = false;

    private EditBox inputX, inputZ;
    private String localNote = "";
    private int mouseXNow, mouseYNow;

    private SlbmLaunchScreen(int shipId) {
        super(Component.literal("SLBM Strategic Launch Control"));
        this.requestedShipId = shipId;
        loadMapMeta();
    }

    /** Called via StrategicBridge.openSlbmScreen from StationScreen or commands. */
    public static void openForShip(int shipId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        SlbmLaunchScreen scr = new SlbmLaunchScreen(shipId);
        mc.setScreen(scr);
        PacketDistributor.sendToServer(new SlbmNet.OpenReq(shipId));
    }

    /** Called from SlbmNet.Sync on the client thread. */
    public static void onSync(CompoundTag data) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (mc.screen instanceof SlbmLaunchScreen scr) {
            scr.applySync(data);
        } else if (data.getBoolean("open")) {
            SlbmLaunchScreen scr = new SlbmLaunchScreen(data.getInt("shipId"));
            mc.setScreen(scr);
            scr.applySync(data);
        }
    }

    private void applySync(CompoundTag data) {
        this.state = data;
        if (data.contains("shipId")) this.requestedShipId = data.getInt("shipId");
        int maxMirv = maxMirv();
        if (selectedSlot >= maxMirv) selectedSlot = 0;
        for (int i = maxMirv; i < 4; i++) slotSet[i] = false;
        String srvNote = data.getString("note");
        if (!srvNote.isEmpty()) localNote = srvNote;
        if (!initializedCenter) {
            cx = subX();
            cz = subZ();
            zoom = wantZoom = 1.6;
            clampMap();
            initializedCenter = true;
        }
    }

    private static void loadMapMeta() {
        if (mapSites != null) return;
        mapSites = new ArrayList<>();
        try (var in = SlbmLaunchScreen.class.getResourceAsStream("/data/indcomplex/nations_map/map.json")) {
            if (in == null) return;
            JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            if (o.has("org") && o.has("n") && o.has("cell")) {
                minX = minZ = o.get("org").getAsInt();
                maxX = maxZ = minX + o.get("n").getAsInt() * o.get("cell").getAsInt();
            }
            if (o.has("sites")) {
                for (JsonElement e : o.getAsJsonArray("sites")) {
                    JsonObject s = e.getAsJsonObject();
                    String kind = s.has("kind") ? s.get("kind").getAsString() : "";
                    String name = s.has("name") ? s.get("name").getAsString() : "";
                    if (name.isEmpty()) continue;
                    if (kind.equals("capital") || kind.equals("town") || kind.equals("city")) {
                        mapSites.add(new MapSite(name, s.has("nation") ? s.get("nation").getAsString() : "", kind,
                                s.get("x").getAsInt(), s.get("z").getAsInt()));
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    private static boolean hasMapTex() {
        if (mapTexW == -2) {
            mapTexW = -1;
            try {
                var res = Minecraft.getInstance().getResourceManager().getResource(MAP_TEX);
                if (res.isPresent()) {
                    try (var in = res.get().open(); var img = NativeImage.read(in)) {
                        mapTexW = img.getWidth();
                        mapTexH = img.getHeight();
                    }
                }
            } catch (Exception ignored) {}
        }
        return mapTexW > 0;
    }

    private int maxMirv() { return Math.max(1, Math.min(4, state.contains("maxMirv") ? state.getInt("maxMirv") : 4)); }
    private int maxRange() { return state.contains("maxRange") ? state.getInt("maxRange") : SlbmNet.RANGE_TRIDENT; }
    private int cep() { return state.contains("cep") ? state.getInt("cep") : 4; }
    private int variant() { return state.getInt("variant"); }
    private double subX() {
        if (state.contains("subX")) return state.getDouble("subX");
        var p = Minecraft.getInstance().player;
        return p != null ? p.getX() : 0.0;
    }
    private double subZ() {
        if (state.contains("subZ")) return state.getDouble("subZ");
        var p = Minecraft.getInstance().player;
        return p != null ? p.getZ() : 0.0;
    }

    @Override
    protected void init() {
        sideW = Mth.clamp((int) (width * 0.39), 178, 232);
        mapX = 6;
        mapY = 20;
        sideX = width - sideW - 6;
        mapW = Math.max(90, sideX - mapX - 6);
        mapH = Math.max(80, height - mapY - 18);
        clampMap();

        int boxW = (sideW - 38) / 2;
        int inputY = mapY + 36 + maxMirv() * 17 + 12;
        inputX = new EditBox(font, sideX + 2, inputY, boxW, 13, Component.literal("X"));
        inputX.setMaxLength(8);
        inputX.setHint(Component.literal("Target X"));
        inputZ = new EditBox(font, sideX + 4 + boxW, inputY, boxW, 13, Component.literal("Z"));
        inputZ.setMaxLength(8);
        inputZ.setHint(Component.literal("Target Z"));
        addRenderableWidget(inputX);
        addRenderableWidget(inputZ);
        syncBoxesFromSelectedSlot();
    }

    private void syncBoxesFromSelectedSlot() {
        if (inputX == null || inputZ == null) return;
        if (slotSet[selectedSlot]) {
            inputX.setValue(Integer.toString(slotX[selectedSlot]));
            inputZ.setValue(Integer.toString(slotZ[selectedSlot]));
        } else {
            inputX.setValue("");
            inputZ.setValue("");
        }
    }

    // ------------------------------------------------------------------ Map math
    private int spanX() { return Math.max(1, maxX - minX); }
    private int spanZ() { return Math.max(1, maxZ - minZ); }
    private double scale() { return Math.min(mapW / (double) spanX(), mapH / (double) spanZ()) * zoom; }
    private double maxZoom() { return Math.max(8.0, Math.max(spanX(), spanZ()) / 350.0); }

    private void clampMap() {
        zoom = Mth.clamp(zoom, 1.0, maxZoom());
        wantZoom = Mth.clamp(wantZoom, 1.0, maxZoom());
        double s = scale();
        double hx = mapW / (2.0 * s), hz = mapH / (2.0 * s);
        cx = hx * 2 >= spanX() ? (minX + maxX) / 2.0 : Mth.clamp(cx, minX + hx, maxX - hx);
        cz = hz * 2 >= spanZ() ? (minZ + maxZ) / 2.0 : Mth.clamp(cz, minZ + hz, maxZ - hz);
    }

    private double toScreenX(double wx) { return mapX + mapW / 2.0 + (wx - cx) * scale(); }
    private double toScreenY(double wz) { return mapY + mapH / 2.0 + (wz - cz) * scale(); }
    private double toWorldX(double sx) { return cx + (sx - (mapX + mapW / 2.0)) / scale(); }
    private double toWorldZ(double sy) { return cz + (sy - (mapY + mapH / 2.0)) / scale(); }
    private boolean onMap(double mx, double my) { return mx >= mapX && mx < mapX + mapW && my >= mapY && my < mapY + mapH; }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {}

    // ------------------------------------------------------------------ Rendering
    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        hits.clear();
        mouseXNow = mx;
        mouseYNow = my;
        if (Math.abs(wantZoom - zoom) > zoom * 0.002) {
            zoom += (wantZoom - zoom) * 0.25;
            clampMap();
        } else {
            zoom = wantZoom;
        }

        // Full dark naval command backdrop
        g.fill(0, 0, width, height, BG_DARK);

        // Top header bar
        g.fill(0, 0, width, 17, 0xFF0C1524);
        g.fill(0, 17, width, 18, BORDER);
        String title = state.contains("label") ? state.getString("label") : "SLBM STRATEGIC LAUNCH CONTROL";
        g.drawString(font, title, 8, 5, GOLD, false);
        if (state.getBoolean("defcon1")) {
            String d1 = "DEFCON 1";
            g.drawString(font, d1, width - 58 - font.width(d1), 5, RED, false);
        }
        btn(g, "Close", width - 48, 2, 42, 13, true, false, false, this::onClose);

        // Left: Interactive Strategic Map
        renderMap(g, mx, my);

        // Right: MIRV Targeting & PAL Launch Panel
        renderSidePanel(g);

        // Bottom status bar
        int barY = height - 14;
        g.fill(0, barY - 1, width, height, 0xFF0B1220);
        g.fill(0, barY - 1, width, barY, BORDER);
        String err = state.getString("err");
        String footer = !err.isEmpty() ? err
                : !localNote.isEmpty() ? localNote
                : "Click map to assign Warhead #" + (selectedSlot + 1) + "  |  Drag to pan, scroll to zoom, right-click to clear slot.";
        g.drawString(font, cut(footer, width - 16), 8, barY + 3, !err.isEmpty() ? RED : GOLD, false);

        super.render(g, mx, my, pt);
    }

    private void renderMap(GuiGraphics g, int mx, int my) {
        g.fill(mapX - 1, mapY - 1, mapX + mapW + 1, mapY + mapH + 1, BORDER);
        g.fill(mapX, mapY, mapX + mapW, mapY + mapH, 0xFF0C1A2B);

        g.enableScissor(mapX, mapY, mapX + mapW, mapY + mapH);
        double s = scale();

        // Draw real nations map texture
        if (hasMapTex()) {
            g.pose().pushPose();
            g.pose().translate(toScreenX(minX), toScreenY(minZ), 0);
            g.pose().scale((float) (spanX() * s / mapTexW), (float) (spanZ() * s / mapTexH), 1);
            g.blit(MAP_TEX, 0, 0, 0f, 0f, mapTexW, mapTexH, mapTexW, mapTexH);
            g.pose().popPose();
        }

        // Subtle tactical radar coordinate grid (every 4,000 blocks)
        int step = zoom > 4.0 ? 1000 : zoom > 2.0 ? 2000 : 4000;
        for (int gx = (minX / step) * step; gx <= maxX; gx += step) {
            int px = (int) Math.round(toScreenX(gx));
            if (px >= mapX && px <= mapX + mapW) g.fill(px, mapY, px + 1, mapY + mapH, 0x2268A8D8);
        }
        for (int gz = (minZ / step) * step; gz <= maxZ; gz += step) {
            int py = (int) Math.round(toScreenY(gz));
            if (py >= mapY && py <= mapY + mapH) g.fill(mapX, py, mapX + mapW, py + 1, 0x2268A8D8);
        }

        // Draw submarine max-range ring
        double sxWorld = subX(), szWorld = subZ();
        double subPx = toScreenX(sxWorld), subPy = toScreenY(szWorld);
        double rangePx = maxRange() * s;
        drawCircle(g, subPx, subPy, rangePx, 0x6638BDF8, 72);

        // Draw country borders/capitals & labels
        drawNationsOnMap(g);

        // Draw ballistic arc previews & color-coded MIRV crosshairs
        int maxM = maxMirv();
        for (int i = 0; i < maxM; i++) {
            if (!slotSet[i]) continue;
            double tx = toScreenX(slotX[i]);
            double ty = toScreenY(slotZ[i]);
            double dist = Math.hypot(slotX[i] - sxWorld, slotZ[i] - szWorld);
            boolean outRange = dist > maxRange() || dist < 40.0;
            int col = outRange ? RED : SLOT_COLORS[i];

            // Curved ballistic trajectory arc from sub to warhead target
            drawBallisticArc(g, subPx, subPy, tx, ty, col & 0x00FFFFFF | 0xCC000000);

            // Crosshair + slot badge
            int ix = (int) Math.round(tx), iy = (int) Math.round(ty);
            int rad = (i == selectedSlot) ? 7 : 5;
            g.fill(ix - rad - 2, iy, ix + rad + 3, iy + 1, col);
            g.fill(ix, iy - rad - 2, ix + 1, iy + rad + 3, col);
            g.renderOutline(ix - rad, iy - rad, rad * 2 + 1, rad * 2 + 1, i == selectedSlot ? 0xFFFFFFFF : col);

            String tag = "W" + (i + 1);
            int tw = font.width(tag);
            g.fill(ix + 6, iy - 10, ix + 9 + tw, iy, 0xCC090E17);
            g.drawString(font, tag, ix + 7, iy - 9, col, false);
        }

        // Draw submarine marker
        int isx = (int) Math.round(subPx), isy = (int) Math.round(subPy);
        g.fill(isx - 4, isy - 4, isx + 5, isy + 5, 0xFF0A1422);
        g.fill(isx - 3, isy - 3, isx + 4, isy + 4, 0xFF00E5FF);
        g.renderOutline(isx - 5, isy - 5, 11, 11, 0xFFFFFFFF);
        g.fill(isx + 7, isy - 5, isx + 30, isy + 5, 0xCC090E17);
        g.drawString(font, "SSBN", isx + 8, isy - 4, 0xFF00E5FF, false);

        g.disableScissor();

        // Map HUD overlay controls
        btn(g, "+", mapX + mapW - 56, mapY + 3, 12, 12, zoom < maxZoom() - 0.01, false, false, () -> { wantZoom = Math.min(maxZoom(), wantZoom * 1.6); });
        btn(g, "-", mapX + mapW - 42, mapY + 3, 12, 12, zoom > 1.01, false, false, () -> { wantZoom = Math.max(1.0, wantZoom / 1.6); });
        btn(g, "Sub", mapX + mapW - 28, mapY + 3, 25, 12, true, false, false, () -> { cx = subX(); cz = subZ(); wantZoom = 2.2; clampMap(); });
        btn(g, "All", mapX + mapW - 28, mapY + 17, 25, 12, true, false, false, () -> { cx = (minX + maxX) / 2.0; cz = (minZ + maxZ) / 2.0; wantZoom = 1.0; clampMap(); });

        // Live cursor coordinates overlay
        if (onMap(mx, my)) {
            int wx = (int) Math.round(toWorldX(mx));
            int wz = (int) Math.round(toWorldZ(my));
            int dSub = (int) Math.round(Math.hypot(wx - sxWorld, wz - szWorld));
            String hud = String.format(Locale.ROOT, "X:%d  Z:%d  (%dm)", wx, wz, dSub);
            g.fill(mapX + 3, mapY + mapH - 13, mapX + 9 + font.width(hud), mapY + mapH - 2, 0xCC090E17);
            g.drawString(font, hud, mapX + 6, mapY + mapH - 11, dSub > maxRange() ? RED : TEXT, false);
        } else {
            String hud = String.format(Locale.ROOT, "Zoom x%.1f  |  Range %d m", zoom, maxRange());
            g.fill(mapX + 3, mapY + mapH - 13, mapX + 9 + font.width(hud), mapY + mapH - 2, 0xCC090E17);
            g.drawString(font, hud, mapX + 6, mapY + mapH - 11, DIM, false);
        }
    }

    private void drawNationsOnMap(GuiGraphics g) {
        ListTag nations = state.getList("nations", Tag.TAG_COMPOUND);
        Map<String, int[]> capCoords = new HashMap<>();
        if (mapSites != null) {
            for (MapSite ms : mapSites) {
                if ("capital".equals(ms.kind()) && !ms.nation().isEmpty()) {
                    capCoords.put(ms.nation(), new int[]{ms.x(), ms.z()});
                }
            }
        }
        for (int i = 0; i < nations.size(); i++) {
            CompoundTag n = nations.getCompound(i);
            String id = n.getString("id");
            int[] pos = capCoords.get(id);
            int wx, wz;
            if (pos != null) { wx = pos[0]; wz = pos[1]; }
            else if (n.contains("cx")) { wx = n.getInt("cx"); wz = n.getInt("cz"); }
            else continue;

            int px = (int) Math.round(toScreenX(wx));
            int py = (int) Math.round(toScreenY(wz));
            if (px < mapX - 50 || px > mapX + mapW + 50 || py < mapY - 14 || py > mapY + mapH + 14) continue;

            int natCol = n.getInt("color") | 0xFF000000;
            g.fill(px - 2, py - 2, px + 3, py + 3, 0xFF000000);
            g.fill(px - 1, py - 1, px + 2, py + 2, natCol);

            String label = n.getString("name").toUpperCase(Locale.ROOT);
            int lw = font.width(label);
            int bx0 = px - lw / 2 - 3, by0 = py - 14;
            g.fill(bx0, by0, bx0 + lw + 6, by0 + 10, 0xB8090E17);
            g.fill(bx0, by0, bx0 + 2, by0 + 10, natCol);
            g.drawString(font, label, bx0 + 4, by0 + 1, blocColor(id), false);
        }
    }

    private static int blocColor(String id) {
        FactionDoctrine.Bloc b = FactionDoctrine.of(id);
        return switch (b) {
            case WESTERN -> 0xFF7DD3FC;
            case EASTERN -> 0xFFFCA5A5;
            case MIDDLE -> 0xFFFDE68A;
        };
    }

    private void renderSidePanel(GuiGraphics g) {
        int x = sideX;
        int y = mapY;
        int w = sideW;
        int maxM = maxMirv();
        boolean creative = state.getBoolean("creative");
        boolean trident = variant() == SlbmEntity.VARIANT_TRIDENT;

        // Spec + Stock summary box
        g.fill(x, y, x + w, y + 32, PANEL_BG);
        g.renderOutline(x, y, w, 32, BORDER);
        String spec = (trident ? "Trident II D5LE" : "RSM-56 Bulava") + "  |  CEP " + cep() + "m  |  " + (maxRange() / 1000) + "km";
        g.drawString(font, cut(spec, w - 8), x + 4, y + 4, TEXT, false);

        int slbmCnt = trident ? state.getInt("cTrident") : state.getInt("cBulava");
        int convCnt = state.getInt("cConv");
        int nukeCnt = state.getInt("cNuke");
        String stock = creative
                ? "CREATIVE MODE (unlimited ammo)"
                : String.format(Locale.ROOT, "SLBM:%d  ConvRV:%d  Nuke:%d", slbmCnt, convCnt, nukeCnt);
        g.drawString(font, cut(stock, w - 8), x + 4, y + 17, creative ? GREEN : (slbmCnt > 0 ? GOLD : RED), false);
        y += 36;

        // MIRV Warhead Slots (1..4 or 1..3)
        for (int i = 0; i < maxM; i++) {
            final int slot = i;
            boolean sel = (i == selectedSlot);
            int col = SLOT_COLORS[i];
            g.fill(x, y, x + w - 16, y + 15, sel ? 0xFF1D2E47 : PANEL_BG);
            g.renderOutline(x, y, w - 16, 15, sel ? col : BORDER);
            g.fill(x + 1, y + 1, x + 4, y + 14, col);

            String info;
            if (slotSet[i]) {
                int dist = (int) Math.round(Math.hypot(slotX[i] - subX(), slotZ[i] - subZ()));
                info = String.format(Locale.ROOT, "W%d: %d, %d (%dm)", i + 1, slotX[i], slotZ[i], dist);
            } else {
                info = "W" + (i + 1) + ": [Click map or type X/Z]";
            }
            g.drawString(font, cut(info, w - 26), x + 7, y + 4, slotSet[i] ? TEXT : DIM, false);
            hits.add(new Hit(x, y, w - 16, 15, () -> {
                selectedSlot = slot;
                syncBoxesFromSelectedSlot();
            }));

            btn(g, "X", x + w - 14, y, 14, 15, slotSet[i], false, false, () -> {
                slotSet[slot] = false;
                if (selectedSlot == slot) syncBoxesFromSelectedSlot();
            });
            y += 17;
        }

        // Manual coordinate entry row (positioned cleanly with EditBoxes)
        g.drawString(font, "Manual X / Z for W" + (selectedSlot + 1) + ":", x + 2, y + 1, DIM, false);
        y += 12;
        if (inputX != null && inputZ != null) {
            int boxW = (w - 38) / 2;
            inputX.setPosition(x + 2, y);
            inputX.setWidth(boxW);
            inputZ.setPosition(x + 4 + boxW, y);
            inputZ.setWidth(boxW);
        }
        btn(g, "Set", x + w - 30, y, 30, 13, true, false, false, this::applyManualCoords);
        y += 18;

        // Payload Mode Selector
        g.drawString(font, "WARHEAD PAYLOAD:", x + 2, y, DIM, false);
        y += 11;
        int half = (w - 3) / 2;
        btn(g, "CONVENTIONAL", x, y, half, 15, true, !nuclearMode, false, () -> {
            nuclearMode = false;
            palKey1 = false;
            palKey2 = false;
        });
        btn(g, "NUCLEAR", x + half + 3, y, w - half - 3, 15, true, nuclearMode, true, () -> {
            nuclearMode = true;
        });
        y += 19;

        // Nuclear Warning + 2-Step PAL Arming Safety Switch
        if (nuclearMode) {
            int warnH = 38;
            g.fill(x, y, x + w, y + warnH, 0xFF2B0B0E);
            g.renderOutline(x, y, w, warnH, RED);
            int ty = y + 3;
            for (var line : font.split(Component.literal("WARNING: Nuclear strike will ruin diplomatic reputation worldwide and risks full-scale nuclear war!"), w - 8)) {
                if (ty + 8 > y + warnH) break;
                g.drawString(font, line, x + 4, ty, 0xFFFFB4B4, false);
                ty += 9;
            }
            y += warnH + 4;

            // PAL Step 1 & Step 2 safety switches
            btn(g, palKey1 ? "PAL 1: ARMED" : "PAL 1: SAFE", x, y, half, 15, true, palKey1, true, () -> {
                palKey1 = !palKey1;
                if (!palKey1) palKey2 = false;
            });
            btn(g, palKey2 ? "PAL 2: AUTHORIZED" : "PAL 2: LOCKED", x + half + 3, y, w - half - 3, 15, palKey1, palKey2, true, () -> {
                if (palKey1) palKey2 = !palKey2;
            });
            y += 19;
        } else {
            g.fill(x, y, x + w, y + 26, PANEL_BG);
            g.renderOutline(x, y, w, 26, BORDER);
            int ty = y + 4;
            for (var line : font.split(Component.literal("Heavy tungsten/HE bunker-buster MIRV. Zero fallout or global pariah penalty."), w - 8)) {
                g.drawString(font, line, x + 4, ty, 0xFFA7F3D0, false);
                ty += 9;
            }
            y += 30;
        }

        // Launch button
        int assigned = countAssigned();
        boolean hasSub = state.getBoolean("canLaunch");
        boolean hasAmmo = creative || (slbmCnt >= 1 && (nuclearMode ? nukeCnt >= assigned : convCnt >= assigned));
        boolean palReady = !nuclearMode || (palKey1 && palKey2);
        boolean canFire = hasSub && assigned > 0 && hasAmmo && palReady && allTargetsInRange();

        String launchLbl;
        if (!hasSub) launchLbl = "NO SSBN AUTHORITY";
        else if (assigned == 0) launchLbl = "ASSIGN TARGET(S) FIRST";
        else if (!allTargetsInRange()) launchLbl = "TARGET OUT OF RANGE";
        else if (!hasAmmo) launchLbl = "INSUFFICIENT MUNITIONS";
        else if (!palReady) launchLbl = "ARM BOTH PAL SWITCHES";
        else launchLbl = (nuclearMode ? "LAUNCH NUCLEAR (" : "LAUNCH SLBM (") + assigned + " MIRV)";

        int launchY = Math.min(height - 36, Math.max(y + 2, mapY + mapH - 22));
        btn(g, launchLbl, x, launchY, w, 20, canFire, canFire, nuclearMode, this::fireSlbm);
    }

    private void applyManualCoords() {
        try {
            int tx = Integer.parseInt(inputX.getValue().trim());
            int tz = Integer.parseInt(inputZ.getValue().trim());
            slotX[selectedSlot] = tx;
            slotZ[selectedSlot] = tz;
            slotSet[selectedSlot] = true;
            localNote = "Warhead #" + (selectedSlot + 1) + " assigned to (" + tx + ", " + tz + ").";
        } catch (NumberFormatException ex) {
            localNote = "Enter valid integer X and Z coordinates.";
        }
    }

    private int countAssigned() {
        int c = 0;
        for (int i = 0; i < maxMirv(); i++) if (slotSet[i]) c++;
        return c;
    }

    private boolean allTargetsInRange() {
        double sx = subX(), sz = subZ();
        int maxR = maxRange();
        for (int i = 0; i < maxMirv(); i++) {
            if (!slotSet[i]) continue;
            double d = Math.hypot(slotX[i] - sx, slotZ[i] - sz);
            if (d > maxR || d < 40.0) return false;
        }
        return true;
    }

    private void fireSlbm() {
        int n = countAssigned();
        if (n <= 0) return;
        int[] xs = new int[n];
        int[] zs = new int[n];
        int k = 0;
        for (int i = 0; i < maxMirv(); i++) {
            if (slotSet[i]) {
                xs[k] = slotX[i];
                zs[k] = slotZ[i];
                k++;
            }
        }
        PacketDistributor.sendToServer(new SlbmNet.Launch(requestedShipId, nuclearMode, xs, zs));
        // Reset PAL safety keys immediately after launch
        palKey1 = false;
        palKey2 = false;
        localNote = "Launch authorization transmitted to silo...";
    }

    // ------------------------------------------------------------------ Input handling
    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (mx >= h.x && mx < h.x + h.w && my >= h.y && my < h.y + h.h) {
                h.action.run();
                return true;
            }
        }
        if (onMap(mx, my)) {
            setFocused(null);
            if (button == 0) {
                draggingMap = true;
                downX = mx;
                downY = my;
                return true;
            } else if (button == 1) {
                slotSet[selectedSlot] = false;
                syncBoxesFromSelectedSlot();
                localNote = "Cleared Warhead #" + (selectedSlot + 1) + ".";
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (button == 0 && draggingMap) {
            cx -= dx / scale();
            cz -= dy / scale();
            clampMap();
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (button == 0 && draggingMap) {
            draggingMap = false;
            if (Math.abs(mx - downX) + Math.abs(my - downY) < 4.5 && onMap(mx, my)) {
                int wx = (int) Math.round(toWorldX(mx));
                int wz = (int) Math.round(toWorldZ(my));
                slotX[selectedSlot] = wx;
                slotZ[selectedSlot] = wz;
                slotSet[selectedSlot] = true;
                syncBoxesFromSelectedSlot();
                localNote = "Assigned Warhead #" + (selectedSlot + 1) + " -> (" + wx + ", " + wz + ").";
                // Auto-advance to next empty warhead slot for effortless multi-MIRV plotting!
                int maxM = maxMirv();
                for (int step = 1; step < maxM; step++) {
                    int next = (selectedSlot + step) % maxM;
                    if (!slotSet[next]) {
                        selectedSlot = next;
                        syncBoxesFromSelectedSlot();
                        break;
                    }
                }
            }
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (onMap(mx, my)) {
            double beforeWx = toWorldX(mx);
            double beforeWz = toWorldZ(my);
            double factor = sy > 0 ? 1.4 : (1.0 / 1.4);
            wantZoom = Mth.clamp(wantZoom * factor, 1.0, maxZoom());
            zoom = Mth.clamp(zoom * factor, 1.0, maxZoom());
            double afterWx = toWorldX(mx);
            double afterWz = toWorldZ(my);
            cx += (beforeWx - afterWx);
            cz += (beforeWz - afterWz);
            clampMap();
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    // ------------------------------------------------------------------ Drawing helpers
    private void btn(GuiGraphics g, String label, int x, int y, int w, int h, boolean enabled, boolean active, boolean danger, Runnable r) {
        boolean hov = enabled && mouseXNow >= x && mouseXNow < x + w && mouseYNow >= y && mouseYNow < y + h;
        int bg;
        if (!enabled) bg = 0xFF1A212D;
        else if (active) bg = danger ? 0xFFB91C1C : 0xFF15803D;
        else if (hov) bg = danger ? 0xFF7F1D1D : 0xFF284870;
        else bg = danger ? 0xFF451217 : 0xFF1B2E48;

        g.fill(x, y, x + w, y + h, bg);
        g.renderOutline(x, y, w, h, active ? 0xFFFFFFFF : (danger && enabled ? RED : BORDER));
        g.drawCenteredString(font, cut(label, w - 4), x + w / 2, y + (h - 8) / 2, enabled ? TEXT : 0xFF5D6A7D);
        if (enabled) hits.add(new Hit(x, y, w, h, r));
    }

    private String cut(String s, int w) {
        return font.width(s) <= w ? s : font.plainSubstrByWidth(s, Math.max(4, w - 6)) + "..";
    }

    private static void drawCircle(GuiGraphics g, double cx, double cy, double r, int col, int steps) {
        if (r < 3.0 || r > 4000.0) return;
        for (int i = 0; i < steps; i++) {
            double a = (Math.PI * 2.0 * i) / steps;
            int px = (int) Math.round(cx + Math.cos(a) * r);
            int py = (int) Math.round(cy + Math.sin(a) * r);
            g.fill(px, py, px + 2, py + 2, col);
        }
    }

    private static void drawBallisticArc(GuiGraphics g, double x0, double y0, double x1, double y1, int col) {
        double dist = Math.hypot(x1 - x0, y1 - y0);
        if (dist < 2.0) return;
        double mx = (x0 + x1) * 0.5;
        double my = (y0 + y1) * 0.5 - Math.min(48.0, dist * 0.28);
        int segs = Mth.clamp((int) (dist / 3.0), 12, 90);
        for (int i = 0; i <= segs; i++) {
            double t = i / (double) segs;
            double u = 1.0 - t;
            double px = u * u * x0 + 2 * u * t * mx + t * t * x1;
            double py = u * u * y0 + 2 * u * t * my + t * t * y1;
            int ix = (int) Math.round(px), iy = (int) Math.round(py);
            g.fill(ix, iy, ix + 2, iy + 2, col);
        }
    }
}
