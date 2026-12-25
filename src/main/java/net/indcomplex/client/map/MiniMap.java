/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.map;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.math.Axis;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Reg;
import net.indcomplex.guide.GuideConfig;
import net.indcomplex.map.NationMap;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Mini map in the top left: the land seen so far from above (north is up), towns, spawn, own property, players and the chosen destination. Client only. */
public final class MiniMap {
    private MiniMap() {}
    /** window size on screen, texture size (a small margin so the picture can slide smoothly), blocks per pixel of each zoom step */
    private static final int WIN = 92, TEX = 100;
    private static final int[] BPP = {1, 2, 4};
    public static KeyMapping SHOW_KEY, ZOOM_KEY;

    // ---- from the server (Guide state)
    private static volatile boolean nations;
    private static volatile int[] spawn, own = new int[0];
    public static void onState(boolean nationsMap, int[] spawnPos, int[] ownPos) { nations = nationsMap; spawn = spawnPos; own = ownPos; }

    // ---- land colours, one int[256] per chunk seen (kept after the chunk unloads)
    private static final Map<Long, int[]> LAND = new HashMap<>();
    private static final Map<Long, Long> SCANNED = new HashMap<>();
    private static ClientLevel level;
    private static int cursor;
    private static final List<int[]> RING = new ArrayList<>();
    static {
        for (int x = -14; x <= 14; x++) for (int z = -14; z <= 14; z++) RING.add(new int[]{x, z});
        RING.sort(Comparator.comparingInt(a -> a[0] * a[0] + a[1] * a[1]));
    }
    private static DynamicTexture tex; private static ResourceLocation texId;
    private static int texX, texZ, texBpp;

    private static int bpp() { return BPP[Mth.clamp(GuideConfig.mapZoom(), 0, BPP.length - 1)]; }

    /** True when the map is on screen (the satellite GPS box moves below it). */
    public static boolean visible() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && mc.player != null && GuideConfig.showMap() && !mc.options.hideGui && !mc.getDebugOverlay().showDebugScreen() && !mc.level.dimensionType().hasCeiling()
                && !net.indcomplex.moon2.Guards.offEarth(mc.player);
    }
    /** First free line below the map. */
    public static int bottom() { return 4 + WIN + 14; }

    private static void scan(LevelChunk c) {
        int[] out = new int[256];
        ChunkPos cp = c.getPos();
        LevelChunk north = level.getChunkSource().getChunk(cp.x, cp.z - 1, ChunkStatus.FULL, false);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int bottom = level.getMinBuildHeight();
        for (int x = 0; x < 16; x++) {
            int prev = north != null ? north.getHeight(Heightmap.Types.WORLD_SURFACE, x, 15) : Integer.MIN_VALUE;
            for (int z = 0; z < 16; z++) {
                int y = c.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), top = y;
                MapColor col = MapColor.NONE;
                for (int i = 0; i < 24 && y > bottom; i++, y--) {      // glass, lamps and the like have no colour of their own: look further down
                    p.set(cp.getMinBlockX() + x, y, cp.getMinBlockZ() + z);
                    BlockState s = c.getBlockState(p);
                    if (s.isAir()) continue;
                    col = s.getMapColor(level, p);
                    if (col != MapColor.NONE) break;
                }
                int d = prev == Integer.MIN_VALUE ? 0 : top - prev;
                prev = top;
                float f = col == MapColor.WATER ? 0.86f : d > 0 ? 1.0f : d < 0 ? 0.72f : 0.87f;
                int r = (int) ((col.col >> 16 & 255) * f), g = (int) ((col.col >> 8 & 255) * f), b = (int) ((col.col & 255) * f);
                out[z * 16 + x] = 0xFF000000 | b << 16 | g << 8 | r;
            }
        }
        LAND.put(cp.toLong(), out);
    }

    private static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level) { level = mc.level; LAND.clear(); SCANNED.clear(); cursor = 0; texBpp = 0; }
        if (level == null || mc.player == null) return;
        while (SHOW_KEY.consumeClick()) {
            boolean now = !GuideConfig.showMap();
            if (GuideConfig.SPEC.isLoaded()) { GuideConfig.SHOW_MAP.set(now); GuideConfig.SPEC.save(); }
            mc.player.displayClientMessage(Component.literal(now ? "Mini map shown" : "Mini map hidden"), true);
        }
        while (ZOOM_KEY.consumeClick()) {
            int z = (GuideConfig.mapZoom() + 1) % BPP.length;
            if (GuideConfig.SPEC.isLoaded()) { GuideConfig.MAP_ZOOM.set(z); GuideConfig.SPEC.save(); }
            mc.player.displayClientMessage(Component.literal("Mini map: " + WIN * BPP[z] + " blocks wide"), true);
        }
        if (!visible()) return;
        int pcx = mc.player.chunkPosition().x, pcz = mc.player.chunkPosition().z;
        int reach = WIN * bpp() / 2 / 16 + 2, limit = (2 * reach + 1) * (2 * reach + 1);
        long gt = level.getGameTime();
        for (int i = 0, done = 0; i < 120 && done < 3; i++) {
            if (cursor >= RING.size() || cursor >= limit) cursor = 0;
            int[] o = RING.get(cursor++);
            long k = ChunkPos.asLong(pcx + o[0], pcz + o[1]);
            Long when = SCANNED.get(k);
            if (when != null && gt - when < 600 && gt >= when) continue;
            LevelChunk c = level.getChunkSource().getChunk(pcx + o[0], pcz + o[1], ChunkStatus.FULL, false);
            if (c != null && !c.isEmpty()) { scan(c); SCANNED.put(k, gt); done++; }
        }
        if (LAND.size() > 6000) { LAND.keySet().removeIf(k -> Math.abs(ChunkPos.getX(k) - pcx) > 32 || Math.abs(ChunkPos.getZ(k) - pcz) > 32); SCANNED.keySet().retainAll(LAND.keySet()); }
        int b = bpp();
        boolean moved = (Math.floorDiv(mc.player.getBlockX(), b) - TEX / 2) * b != texX || (Math.floorDiv(mc.player.getBlockZ(), b) - TEX / 2) * b != texZ;
        if (moved || mc.player.tickCount % 20 == 0 || texBpp != b) paint(mc.player.getBlockX(), mc.player.getBlockZ());
    }

    private static void paint(int px, int pz) {
        if (tex == null) { tex = new DynamicTexture(TEX, TEX, true); texId = Reg.id("minimap"); Minecraft.getInstance().getTextureManager().register(texId, tex); }
        NativeImage img = tex.getPixels();
        if (img == null) return;
        int b = bpp();
        texX = (Math.floorDiv(px, b) - TEX / 2) * b; texZ = (Math.floorDiv(pz, b) - TEX / 2) * b; texBpp = b;
        long lastKey = Long.MIN_VALUE; int[] ch = null;
        for (int j = 0; j < TEX; j++) for (int i = 0; i < TEX; i++) {
            int wx = texX + i * b, wz = texZ + j * b;
            long key = ChunkPos.asLong(wx >> 4, wz >> 4);
            if (key != lastKey) { ch = LAND.get(key); lastKey = key; }
            img.setPixelRGBA(i, j, ch == null ? 0xFF221A14 : ch[(wz & 15) * 16 + (wx & 15)]);
        }
        tex.upload();
    }

    private static void render(GuiGraphics g, DeltaTracker dt) {
        if (!visible() || texBpp == 0 || tex == null) return;
        Minecraft mc = Minecraft.getInstance();
        float pt = dt.getGameTimeDeltaPartialTick(false);
        double px = Mth.lerp(pt, mc.player.xo, mc.player.getX()), pz = Mth.lerp(pt, mc.player.zo, mc.player.getZ());
        int x0 = 4, y0 = 4, cx = x0 + WIN / 2, cy = y0 + WIN / 2;
        g.fill(x0 - 2, y0 - 2, x0 + WIN + 2, y0 + WIN + 13, 0xD0141922);
        g.enableScissor(x0, y0, x0 + WIN, y0 + WIN);
        g.pose().pushPose();
        g.pose().translate(cx - (px - texX) / texBpp, cy - (pz - texZ) / texBpp, 0);
        g.blit(texId, 0, 0, 0f, 0f, TEX, TEX, TEX, TEX);
        g.pose().popPose();

        boolean nat = nations || NationMap.mapMode;
        String place = null; double best = Double.MAX_VALUE;
        if (nat) for (NationMap.Site s : NationMap.get().sites) {
            double dx = s.x() - px, dz = s.z() - pz, dist = Math.hypot(dx, dz);
            if (dist < Math.max(s.w(), s.d()) * 0.6 + 40 && dist < best) { best = dist; place = s.name(); }
            if (Math.abs(dx) / texBpp < WIN / 2f && Math.abs(dz) / texBpp < WIN / 2f) dot(g, cx + dx / texBpp, cy + dz / texBpp, s.kind().equals("capital") ? 2 : 1, 0xFFFFFFFF);
        }
        for (Player o : mc.level.players()) if (o != mc.player && !o.isInvisible() && !o.isSpectator())
            dot(g, cx + clamp((o.getX() - px) / texBpp), cy + clamp((o.getZ() - pz) / texBpp), 1, 0xFF38BDF8);
        TAKEN.clear();
        TAKEN.add(new int[]{cx, y0 + 5});
        int[] sp = spawn, ow = own;
        if (sp != null && sp.length == 3) mark(g, cx, cy, sp[0] - px, sp[2] - pz, "S", 0xFFF59E0B);
        for (int i = 0; i + 1 < ow.length; i += 2) mark(g, cx, cy, ow[i] - px, ow[i + 1] - pz, "H", 0xFF22C55E);
        for (var q : net.indcomplex.client.underworld.UwClient.pins()) mark(g, cx, cy, q.x() - px, q.z() - pz, q.glyph(), q.color());
        int[] to = net.indcomplex.client.diplo.DiploClient.target();
        if (to != null) mark(g, cx, cy, to[0] - px, to[1] - pz, "X", 0xFFEF4444);
        // you: an arrow that turns with your view
        g.pose().pushPose();
        g.pose().translate(cx + 0.5, cy + 0.5, 0);
        g.pose().mulPose(Axis.ZP.rotationDegrees(mc.player.getViewYRot(pt) + 180f));
        g.pose().translate(-0.5, 0, 0);
        for (int i = 0; i < 5; i++) g.fill(-i / 2 - 1, -4 + i, i / 2 + 2, -3 + i, 0xFF000000);
        g.fill(-3, 1, 4, 3, 0xFF000000);
        for (int i = 0; i < 5; i++) g.fill(-i / 2, -3 + i, i / 2 + 1, -2 + i, 0xFFFFFFFF);
        g.pose().popPose();
        g.disableScissor();
        g.drawString(mc.font, "N", cx - 2, y0 + 1, 0xFFFFFFFF, true);

        String pos = mc.player.getBlockX() + ", " + mc.player.getBlockZ(), l = place == null ? pos : place;
        if (place != null && mc.font.width(place + "  " + pos) <= WIN) l = place + "  " + pos;
        else if (place != null && (mc.player.tickCount / 60) % 2 == 0) l = pos;      // too long for one line: take turns
        float fit = Math.min(1f, WIN / (float) Math.max(1, mc.font.width(l)));
        g.pose().pushPose();
        g.pose().translate(x0 + 1, y0 + WIN + 3 + 4 * (1 - fit), 0);
        g.pose().scale(fit, fit, 1f);
        g.drawString(mc.font, l, 0, 0, 0xFFE6EAF0, false);
        g.pose().popPose();
    }
    private static double clamp(double v) { return Mth.clamp(v, -(WIN / 2.0 - 5), WIN / 2.0 - 5); }
    private static void dot(GuiGraphics g, double x, double y, int r, int col) {
        int a = (int) Math.floor(x), b = (int) Math.floor(y);
        g.fill(a - r - 1, b - r - 1, a + r + 2, b + r + 2, 0xFF000000);
        g.fill(a - r, b - r, a + r + 1, b + r + 1, col);
    }
    private static final List<int[]> TAKEN = new ArrayList<>();
    private static boolean taken(int x, int y) {
        for (int[] t : TAKEN) if (Math.abs(t[0] - x) < 10 && Math.abs(t[1] - y) < 10) return true;
        return false;
    }
    /** A lettered marker; when the place is outside the map it sits on the edge in its direction. */
    private static void mark(GuiGraphics g, int cx, int cy, double dx, double dz, String s, int col) {
        double sx = dx / texBpp, sz = dz / texBpp, lim = WIN / 2.0 - 6, big = Math.max(Math.abs(sx), Math.abs(sz));
        if (big > lim) { sx *= lim / big; sz *= lim / big; }
        int x = (int) Math.round(cx + sx), y = (int) Math.round(cy + sz);
        boolean across = Math.abs(sz) >= Math.abs(sx);   // on the top or bottom edge a marker moves sideways, else up or down
        int edge = (int) lim;
        for (int i = 1, x1 = x, y1 = y; i <= 12 && taken(x, y); i++) {
            int step = (i + 1) / 2 * 10 * (i % 2 == 0 ? -1 : 1);
            x = across ? Mth.clamp(x1 + step, cx - edge, cx + edge) : x1;
            y = across ? y1 : Mth.clamp(y1 + step, cy - edge, cy + edge);
        }
        TAKEN.add(new int[]{x, y});
        g.fill(x - 5, y - 5, x + 5, y + 5, 0xFF000000);
        g.fill(x - 4, y - 4, x + 4, y + 4, col);
        g.drawString(Minecraft.getInstance().font, s, x - 2, y - 4, 0xFFFFFFFF, false);
    }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModBus {
        @SubscribeEvent public static void keys(RegisterKeyMappingsEvent e) {
            e.register(SHOW_KEY = new KeyMapping("key.indcomplex.minimap", InputConstants.KEY_M, "key.categories.indcomplex"));
            e.register(ZOOM_KEY = new KeyMapping("key.indcomplex.minimap_zoom", InputConstants.KEY_B, "key.categories.indcomplex"));
        }
        @SubscribeEvent public static void layers(RegisterGuiLayersEvent e) { e.registerBelowAll(Reg.id("minimap"), MiniMap::render); }
    }
    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class GameBus {
        @SubscribeEvent public static void onTick(ClientTickEvent.Post e) { if (SHOW_KEY != null) tick(); }
    }
}
