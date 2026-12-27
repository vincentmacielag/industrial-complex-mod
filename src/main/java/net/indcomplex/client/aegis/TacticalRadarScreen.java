/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.aegis;

import net.indcomplex.aegis.AegisNet;
import net.indcomplex.aegis.BvrRadar;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * Sea-Power / DCS-inspired Tactical Air & Surface Picture (Aegis CEC) Radar Console.
 * Displays sweeping military phosphor PPI scope, selectable range rings (250m / 500m / 800m / 1200m),
 * category filters (ALL | AIR | SEA | MISSILES), distinct military symbology, IFF color coding,
 * CEC sensor source tags, track trails, ETA countdowns, and 1-click BVR Fire / Intercept!
 */
public class TacticalRadarScreen extends Screen {
    private static final int[] RANGES = {250, 500, 800, 1200};
    private static final String[] FILTERS = {"ALL", "AIR", "SEA", "MISSILES"};

    private static final int COL_BG = 0xFF061016;
    private static final int COL_PANEL = 0xFF0B1922;
    private static final int COL_BORDER = 0xFF164E63;
    private static final int COL_RING = 0xFF134E4A;
    private static final int COL_SWEEP = 0xAA22D3EE;
    private static final int COL_FRIEND = 0xFF38BDF8;
    private static final int COL_NEUTRAL = 0xFFF59E0B;
    private static final int COL_HOSTILE = 0xFFEF4444;
    private static final int COL_TEXT = 0xFFE2E8F0;
    private static final int COL_DIM = 0xFF94A3B8;

    private record TrackView(
            int id, BvrRadar.Category cat, BvrRadar.Iff iff, String cls,
            double x, double y, double z, float hdg, float spd, int hull,
            double stealth, String src, float eta, List<double[]> trail
    ) {}

    private CompoundTag snap = new CompoundTag();
    private final List<TrackView> tracks = new ArrayList<>();
    private String screenTitle = "AEGIS CEC TACTICAL SCOPE";
    private double cx, cz;
    private int rangeIdx = 3; // default 1200m BVR
    private int filterIdx = 0; // ALL
    private int selectedTrackId = -1;
    private String statusMsg = "";
    private int tickCount = 0;
    private int scopeX, scopeY, scopeR;

    private Button btnSm6, btnLrasm, btnJassm, btnHarpoon;

    public TacticalRadarScreen(CompoundTag initial) {
        super(Component.literal("Aegis CEC Tactical Radar"));
        applySnapshot(initial);
    }

    public void applySnapshot(CompoundTag d) {
        if (d == null) return;
        this.snap = d;
        if (d.contains("title")) this.screenTitle = d.getString("title");
        this.cx = d.getDouble("cx");
        this.cz = d.getDouble("cz");
        if (d.contains("say") && !d.getString("say").isEmpty()) this.statusMsg = d.getString("say");

        tracks.clear();
        ListTag list = d.getList("tracks", Tag.TAG_COMPOUND);
        for (Tag tag : list) {
            CompoundTag t = (CompoundTag) tag;
            List<double[]> trail = new ArrayList<>();
            for (Tag pt : t.getList("trail", Tag.TAG_COMPOUND)) {
                CompoundTag p = (CompoundTag) pt;
                trail.add(new double[]{p.getDouble("x"), p.getDouble("z")});
            }
            tracks.add(new TrackView(
                    t.getInt("id"),
                    BvrRadar.Category.byOrdinal(t.getInt("cat")),
                    BvrRadar.Iff.byOrdinal(t.getInt("iff")),
                    t.getString("cls"),
                    t.getDouble("x"), t.getDouble("y"), t.getDouble("z"),
                    t.getFloat("hdg"), t.getFloat("spd"), t.getInt("hull"),
                    t.getDouble("stl"), t.getString("src"), t.getFloat("eta"), trail
            ));
        }
        // Keep selection if still present
        if (selectedTrackId != -1 && findSelected() == null) selectedTrackId = -1;
        updateActionButtons();
    }

    @Override
    protected void init() {
        clearWidgets();
        int pad = 10;
        int rightW = 190;
        int availW = width - rightW - pad * 3;
        int availH = height - 66;
        scopeR = Math.max(60, Math.min(availW, availH) / 2 - 4);
        scopeX = pad + availW / 2;
        scopeY = 42 + availH / 2;

        // Top toolbar: Range selector + Category filter
        int bx = pad;
        for (int i = 0; i < RANGES.length; i++) {
            final int idx = i;
            addRenderableWidget(Button.builder(Component.literal(RANGES[i] + "m"), b -> rangeIdx = idx)
                    .bounds(bx, 18, 42, 16).build());
            bx += 44;
        }
        bx += 8;
        for (int i = 0; i < FILTERS.length; i++) {
            final int idx = i;
            int w = i == 3 ? 56 : 36;
            addRenderableWidget(Button.builder(Component.literal(FILTERS[i]), b -> filterIdx = idx)
                    .bounds(bx, 18, w, 16).build());
            bx += w + 2;
        }

        // Right panel 1-click Fire / Intercept buttons
        int rx = width - rightW - pad;
        int by = height - 102;
        btnSm6 = addRenderableWidget(Button.builder(Component.literal("FIRE SM-6 (AIR/MSL)"), b -> fire("sm6"))
                .bounds(rx + 6, by, rightW - 12, 18).build());
        btnLrasm = addRenderableWidget(Button.builder(Component.literal("FIRE LRASM (STEALTH)"), b -> fire("lrasm"))
                .bounds(rx + 6, by + 20, rightW - 12, 18).build());
        btnJassm = addRenderableWidget(Button.builder(Component.literal("FIRE JASSM-ER"), b -> fire("jassm"))
                .bounds(rx + 6, by + 40, (rightW - 16) / 2, 18).build());
        btnHarpoon = addRenderableWidget(Button.builder(Component.literal("HARPOON"), b -> fire("harpoon"))
                .bounds(rx + 10 + (rightW - 16) / 2, by + 40, (rightW - 16) / 2, 18).build());

        addRenderableWidget(Button.builder(Component.literal("CLOSE"), b -> onClose())
                .bounds(rx + 6, height - 26, rightW - 12, 16).build());
        updateActionButtons();
    }

    private void updateActionButtons() {
        TrackView sel = findSelected();
        boolean hostOrNeut = sel != null && sel.iff != BvrRadar.Iff.FRIENDLY;
        if (btnSm6 != null) btnSm6.active = hostOrNeut && (sel.cat == BvrRadar.Category.AIR || sel.cat == BvrRadar.Category.MISSILE);
        if (btnLrasm != null) btnLrasm.active = hostOrNeut && sel.cat == BvrRadar.Category.SEA;
        if (btnJassm != null) btnJassm.active = hostOrNeut && sel.cat == BvrRadar.Category.SEA;
        if (btnHarpoon != null) btnHarpoon.active = hostOrNeut && sel.cat == BvrRadar.Category.SEA;
    }

    private void fire(String weapon) {
        TrackView sel = findSelected();
        if (sel == null) return;
        CompoundTag req = new CompoundTag();
        req.putDouble("cx", cx);
        req.putDouble("cz", cz);
        req.putString("title", screenTitle);
        req.putInt("trackId", sel.id);
        req.putString("weapon", weapon);
        PacketDistributor.sendToServer(new AegisNet.Req("fire", req));
    }

    @Override
    public void tick() {
        super.tick();
        tickCount++;
        if (tickCount % 10 == 0) {
            CompoundTag req = new CompoundTag();
            req.putDouble("cx", cx);
            req.putDouble("cz", cz);
            req.putString("title", screenTitle);
            PacketDistributor.sendToServer(new AegisNet.Req("refresh", req));
        }
    }

    private TrackView findSelected() {
        for (TrackView t : tracks) if (t.id == selectedTrackId) return t;
        return null;
    }

    private boolean passesFilter(TrackView t) {
        return switch (filterIdx) {
            case 1 -> t.cat == BvrRadar.Category.AIR;
            case 2 -> t.cat == BvrRadar.Category.SEA;
            case 3 -> t.cat == BvrRadar.Category.MISSILE;
            default -> true;
        };
    }

    private int iffColor(BvrRadar.Iff iff) {
        return switch (iff) {
            case FRIENDLY -> COL_FRIEND;
            case HOSTILE -> COL_HOSTILE;
            default -> COL_NEUTRAL;
        };
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (button == 0) {
            int maxRange = RANGES[rangeIdx];
            TrackView best = null;
            double bestD = 14.0;
            for (TrackView t : tracks) {
                if (!passesFilter(t)) continue;
                int px = worldToScreenX(t.x, maxRange);
                int py = worldToScreenY(t.z, maxRange);
                double d = Math.hypot(mx - px, my - py);
                if (d < bestD) { bestD = d; best = t; }
            }
            if (best != null) {
                selectedTrackId = best.id;
                updateActionButtons();
                return true;
            }
        }
        return false;
    }

    private int worldToScreenX(double wx, int maxRange) {
        return scopeX + (int) Math.round((wx - cx) / maxRange * scopeR);
    }

    private int worldToScreenY(double wz, int maxRange) {
        return scopeY + (int) Math.round((wz - cz) / maxRange * scopeR);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float partial) {}

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        g.fill(0, 0, width, height, COL_BG);

        // Header bar
        g.fill(0, 0, width, 16, COL_PANEL);
        g.drawString(font, screenTitle + "  |  RANGE: " + RANGES[rangeIdx] + "m  |  FILTER: " + FILTERS[filterIdx], 10, 4, 0xFF67E8F9);

        // Draw PPI Scope
        int maxRange = RANGES[rangeIdx];
        drawCircle(g, scopeX, scopeY, scopeR, COL_BORDER);
        drawCircle(g, scopeX, scopeY, (int) (scopeR * 0.75), COL_RING);
        drawCircle(g, scopeX, scopeY, (int) (scopeR * 0.50), COL_RING);
        drawCircle(g, scopeX, scopeY, (int) (scopeR * 0.25), COL_RING);
        // Crosshairs
        g.fill(scopeX - scopeR, scopeY, scopeX + scopeR + 1, scopeY + 1, COL_RING);
        g.fill(scopeX, scopeY - scopeR, scopeX + 1, scopeY + scopeR + 1, COL_RING);
        // Cardinal bearings + range ring labels
        g.drawString(font, "N", scopeX - 3, scopeY - scopeR - 9, 0xFF67E8F9);
        g.drawString(font, "S", scopeX - 3, scopeY + scopeR + 2, 0xFF67E8F9);
        g.drawString(font, "W", scopeX - scopeR - 9, scopeY - 4, 0xFF67E8F9);
        g.drawString(font, "E", scopeX + scopeR + 3, scopeY - 4, 0xFF67E8F9);
        g.drawString(font, (maxRange / 2) + "m", scopeX + 3, scopeY - scopeR / 2 + 2, 0xFF0E7490);
        g.drawString(font, maxRange + "m", scopeX + 3, scopeY - scopeR + 2, 0xFF0E7490);

        // Sweeping phosphor beam
        double sweepAngle = ((tickCount + partial) * 4.5) * Math.PI / 180.0;
        drawLine(g, scopeX, scopeY,
                scopeX + (int) (Math.sin(sweepAngle) * scopeR),
                scopeY - (int) (Math.cos(sweepAngle) * scopeR), COL_SWEEP);

        // Plot linked CEC sensor nodes as subtle cyan squares
        for (Tag tag : snap.getList("sensors", Tag.TAG_COMPOUND)) {
            CompoundTag s = (CompoundTag) tag;
            int sx = worldToScreenX(s.getDouble("x"), maxRange);
            int sy = worldToScreenY(s.getDouble("z"), maxRange);
            if (Math.hypot(sx - scopeX, sy - scopeY) <= scopeR) {
                g.fill(sx - 2, sy - 2, sx + 3, sy + 3, 0xFF06B6D4);
            }
        }

        // Plot tracks with military symbology
        for (TrackView t : tracks) {
            if (!passesFilter(t)) continue;
            int px = worldToScreenX(t.x, maxRange);
            int py = worldToScreenY(t.z, maxRange);
            if (Math.hypot(px - scopeX, py - scopeY) > scopeR + 4) continue;

            int col = iffColor(t.iff);
            // Draw BVR missile breadcrumb trail
            if (t.cat == BvrRadar.Category.MISSILE && t.trail.size() > 1) {
                for (int i = 1; i < t.trail.size(); i++) {
                    int x0 = worldToScreenX(t.trail.get(i - 1)[0], maxRange);
                    int y0 = worldToScreenY(t.trail.get(i - 1)[1], maxRange);
                    int x1 = worldToScreenX(t.trail.get(i)[0], maxRange);
                    int y1 = worldToScreenY(t.trail.get(i)[1], maxRange);
                    drawLine(g, x0, y0, x1, y1, (col & 0x00FFFFFF) | 0x88000000);
                }
            }

            // Distinct symbology by category
            if (t.cat == BvrRadar.Category.SEA) {
                // Surface ship diamond
                g.fill(px, py - 3, px + 1, py + 4, col);
                g.fill(px - 3, py, px + 4, py + 1, col);
                g.fill(px - 2, py - 1, px + 3, py + 2, col);
            } else if (t.cat == BvrRadar.Category.AIR) {
                // Aircraft inverted-U / chevron
                g.fill(px - 3, py - 3, px + 4, py - 2, col);
                g.fill(px - 3, py - 2, px - 2, py + 3, col);
                g.fill(px + 3, py - 2, px + 4, py + 3, col);
                g.fill(px, py, px + 1, py + 1, col);
            } else {
                // In-flight missile bright caret
                g.fill(px, py - 3, px + 1, py - 1, col);
                g.fill(px - 1, py - 1, px + 2, py + 1, col);
                g.fill(px - 2, py + 1, px + 3, py + 2, col);
            }

            // Heading vector
            double rad = t.hdg * Math.PI / 180.0;
            drawLine(g, px, py, px + (int) Math.round(-Math.sin(rad) * 8), py + (int) Math.round(Math.cos(rad) * 8), col);

            // Selection bracket
            if (t.id == selectedTrackId) {
                g.fill(px - 6, py - 6, px + 7, py - 5, 0xFFFFFFFF);
                g.fill(px - 6, py + 6, px + 7, py + 7, 0xFFFFFFFF);
                g.fill(px - 6, py - 6, px - 5, py + 7, 0xFFFFFFFF);
                g.fill(px + 6, py - 6, px + 7, py + 7, 0xFFFFFFFF);
            }

            // Compact label + ETA for missiles
            String lbl = t.cat == BvrRadar.Category.MISSILE && t.eta > 0
                    ? t.cls + String.format(" %.0fs", t.eta) : t.cls;
            g.drawString(font, lbl, px + 5, py - 4, col);
        }

        // Right Tactical Info Panel
        int pad = 10;
        int rightW = 190;
        int rx = width - rightW - pad;
        g.fill(rx, 18, rx + rightW, height - 8, COL_PANEL);
        g.renderOutline(rx, 18, rightW, height - 26, COL_BORDER);

        int y = 24;
        g.drawString(font, "AEGIS CEC DATALINK", rx + 6, y, 0xFF67E8F9); y += 11;
        g.drawString(font, "Ships: " + snap.getInt("nShips") + "  Ashore: " + snap.getInt("nAshore") + "  Air: " + snap.getInt("nAir"), rx + 6, y, COL_TEXT); y += 10;
        g.drawString(font, "SM-6:" + snap.getInt("sm6Ammo") + " LRASM:" + snap.getInt("lrasmAmmo") + " JASSM:" + snap.getInt("jassmAmmo"), rx + 6, y, COL_DIM); y += 14;
        g.fill(rx + 6, y - 3, rx + rightW - 6, y - 2, COL_BORDER);

        TrackView sel = findSelected();
        if (sel != null) {
            int col = iffColor(sel.iff);
            g.drawString(font, sel.cls, rx + 6, y, col); y += 11;
            g.drawString(font, "IFF: " + sel.iff.label + "  [" + sel.cat.label + "]", rx + 6, y, col); y += 10;
            g.drawString(font, "SRC: " + sel.src, rx + 6, y, 0xFF22D3EE); y += 10;
            int rng = (int) Math.hypot(sel.x - cx, sel.z - cz);
            int brg = (int) ((Math.toDegrees(Math.atan2(sel.x - cx, -(sel.z - cz))) + 360) % 360);
            g.drawString(font, "RNG: " + rng + "m  BRG: " + String.format("%03d", brg) + " deg", rx + 6, y, COL_TEXT); y += 10;
            g.drawString(font, "ALT: Y=" + (int) sel.y + "  HULL: " + sel.hull + "%", rx + 6, y, COL_TEXT); y += 10;
            g.drawString(font, String.format("SPD: %.1f b/t  HDG: %03d", sel.spd, ((int) sel.hdg + 360) % 360), rx + 6, y, COL_DIM); y += 10;
            if (sel.stealth > 0.05) {
                g.drawString(font, "STEALTH RCS: -" + (int) (sel.stealth * 100) + "%", rx + 6, y, 0xFFA78BFA); y += 10;
            }
            if (sel.cat == BvrRadar.Category.MISSILE && sel.eta > 0) {
                g.drawString(font, String.format("ETA TO IMPACT: %.1fs", sel.eta), rx + 6, y, COL_HOSTILE); y += 10;
            }
        } else {
            g.drawString(font, "Click any radar contact", rx + 6, y, COL_DIM); y += 10;
            g.drawString(font, "for IFF, CEC source &", rx + 6, y, COL_DIM); y += 10;
            g.drawString(font, "1-click BVR Fire / SM-6.", rx + 6, y, COL_DIM); y += 12;
            g.drawString(font, "Tracks visible: " + tracks.size(), rx + 6, y, 0xFF67E8F9);
        }

        // Bottom status message
        if (!statusMsg.isEmpty()) {
            g.fill(pad, height - 18, rx - 8, height - 4, 0xCC0F172A);
            g.drawString(font, statusMsg, pad + 4, height - 15, 0xFFFEF08A);
        }

        super.render(g, mx, my, partial);
    }

    private static void drawCircle(GuiGraphics g, int cx, int cy, int r, int col) {
        int steps = Math.max(32, r * 2);
        for (int i = 0; i < steps; i++) {
            double a = (2.0 * Math.PI * i) / steps;
            int x = cx + (int) Math.round(Math.cos(a) * r);
            int y = cy + (int) Math.round(Math.sin(a) * r);
            g.fill(x, y, x + 1, y + 1, col);
        }
    }

    private static void drawLine(GuiGraphics g, int x0, int y0, int x1, int y1, int col) {
        int dx = x1 - x0, dy = y1 - y0;
        int steps = Math.max(1, Math.max(Math.abs(dx), Math.abs(dy)));
        for (int i = 0; i <= steps; i++) {
            int x = x0 + dx * i / steps;
            int y = y0 + dy * i / steps;
            g.fill(x, y, x + 1, y + 1, col);
        }
    }

    @Override public boolean isPauseScreen() { return false; }

    public static void openOrUpdate(CompoundTag d) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TacticalRadarScreen s) {
            s.applySnapshot(d);
        } else if (d.getBoolean("open")) {
            mc.setScreen(new TacticalRadarScreen(d));
        }
    }
}
