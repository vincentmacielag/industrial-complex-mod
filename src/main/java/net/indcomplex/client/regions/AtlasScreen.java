/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.regions;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Trade Atlas: discovered places on the left, top-down mini map on the right. */
public class AtlasScreen extends Screen {
    record P(String id, String name, String biome, String sells, String kind, int x, int z) {}
    private final List<P> places = new ArrayList<>();
    private final int[] map; private final int n, mx, mz, tx, tz;

    AtlasScreen(CompoundTag t) {
        super(Component.translatable("screen.indcomplex.atlas"));
        ListTag l = t.getList("places", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) { CompoundTag c = l.getCompound(i); places.add(new P(c.getString("id"), c.getString("name"), c.getString("biome"), c.getString("sells"), c.getString("kind"), c.getInt("x"), c.getInt("z"))); }
        map = t.getIntArray("map"); n = t.getInt("mapn"); mx = t.getInt("mx"); mz = t.getInt("mz"); tx = t.getInt("tx"); tz = t.getInt("tz");
    }
    @Override public boolean isPauseScreen() { return false; }

    static String compass(double dx, double dz) {
        String[] names = {"E", "SE", "S", "SW", "W", "NW", "N", "NE"};
        return names[Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(dz, dx)) / 45.0), 8)];
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        renderBackground(g, mouseX, mouseY, pt);
        var mc = Minecraft.getInstance();
        int pw = Math.min(width - 20, 440), ph = Math.min(height - 20, 240);
        int x0 = (width - pw) / 2, y0 = (height - ph) / 2;
        g.fill(x0 - 2, y0 - 2, x0 + pw + 2, y0 + ph + 2, 0xFF3B2A17);
        g.fill(x0, y0, x0 + pw, y0 + ph, 0xFFE6D5A8);
        g.drawString(font, "TRADE ATLAS", x0 + 8, y0 + 6, 0xFF4A2E10, false);
        g.drawString(font, places.size() + " discovered", x0 + 8, y0 + 16, 0xFF7A5A30, false);
        double px = mc.player == null ? 0 : mc.player.getX(), pz = mc.player == null ? 0 : mc.player.getZ();
        // list
        int ly = y0 + 30, lw = pw - 200;
        if (places.isEmpty()) {
            g.drawString(font, "Nothing yet. Sneak + right-click", x0 + 8, ly, 0xFF5A4020, false);
            g.drawString(font, "a trader or worker for rumors,", x0 + 8, ly + 11, 0xFF5A4020, false);
            g.drawString(font, "or ping with a GPS Unit.", x0 + 8, ly + 22, 0xFF5A4020, false);
        }
        for (P p : places) {
            if (ly > y0 + ph - 30) break;
            double dx = p.x - px, dz = p.z - pz; long dist = Math.round(Math.sqrt(dx * dx + dz * dz));
            boolean ind = p.kind.equals("industry");
            g.fill(x0 + 6, ly - 1, x0 + 10, ly + 28, ind ? 0xFF555555 : 0xFFB8401C);
            g.drawString(font, p.name, x0 + 14, ly, 0xFF2A1808, false);
            g.drawString(font, p.biome + "  -  " + dist + " m " + compass(dx, dz), x0 + 14, ly + 10, 0xFF5A4020, false);
            String sells = font.plainSubstrByWidth(p.sells, lw - 10);
            g.drawString(font, sells, x0 + 14, ly + 19, 0xFF7A5A30, false);
            ly += 33;
        }
        // map
        int cell = Math.max(2, Math.min((ph - 40) / n, 3)), msz = cell * n;
        int mx0 = x0 + pw - msz - 10, my0 = y0 + 20;
        g.fill(mx0 - 2, my0 - 2, mx0 + msz + 2, my0 + msz + 2, 0xFF3B2A17);
        g.fill(mx0, my0, mx0 + msz, my0 + msz, 0xFF9C8A5C);
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) {
            int c = map.length > j * n + i ? map[j * n + i] : 0;
            if (c != 0) g.fill(mx0 + i * cell, my0 + j * cell, mx0 + (i + 1) * cell, my0 + (j + 1) * cell, c);
        }
        // grid
        for (int k = 0; k <= 4; k++) { int o = k * msz / 4; g.fill(mx0 + o, my0, mx0 + o + 1, my0 + msz, 0x30000000); g.fill(mx0, my0 + o, mx0 + msz, my0 + o + 1, 0x30000000); }
        double cellBlocks = 16.0;
        double ox = (mx - n / 2) * 16.0, oz = (mz - n / 2) * 16.0;
        // town + places
        marker(g, mx0, my0, msz, cell, (tx - ox) / cellBlocks, (tz - oz) / cellBlocks, 0xFF2266DD, "Town", true);
        for (P p : places) marker(g, mx0, my0, msz, cell, (p.x - ox) / cellBlocks, (p.z - oz) / cellBlocks, p.kind.equals("industry") ? 0xFF222222 : 0xFFDD2200, p.name.split(" ")[0], false);
        marker(g, mx0, my0, msz, cell, (px - ox) / cellBlocks, (pz - oz) / cellBlocks, 0xFF22DD44, "You", true);
        g.drawString(font, "N", mx0 + msz / 2 - 2, my0 - 11, 0xFF4A2E10, false);
        g.drawString(font, "1 cell = 16 blocks", mx0, my0 + msz + 4, 0xFF5A4020, false);
        for (var wd : renderables) wd.render(g, mouseX, mouseY, pt); /* not super.render: it blurs what is already drawn */
    }

    private void marker(GuiGraphics g, int mx0, int my0, int msz, int cell, double cx, double cz, int col, String label, boolean small) {
        int sx = (int) (cx * cell), sy = (int) (cz * cell);
        boolean off = sx < 2 || sy < 2 || sx > msz - 3 || sy > msz - 3;
        sx = Math.max(2, Math.min(msz - 3, sx)); sy = Math.max(2, Math.min(msz - 3, sy));
        int r = small ? 2 : 3;
        g.fill(mx0 + sx - r - 1, my0 + sy - r - 1, mx0 + sx + r + 2, my0 + sy + r + 2, 0xFFFFFFFF);
        g.fill(mx0 + sx - r, my0 + sy - r, mx0 + sx + r + 1, my0 + sy + r + 1, off ? (col & 0x00FFFFFF) | 0xAA000000 : col);
        if (!off || !small) {
            int lx = mx0 + sx + r + 3; if (lx + font.width(label) > mx0 + msz) lx = mx0 + sx - r - 3 - font.width(label);
            g.drawString(font, label, lx, my0 + sy - 4, 0xFF1A1008, false);
        }
    }
}
