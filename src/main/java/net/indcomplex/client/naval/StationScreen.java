/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.naval;

import com.mojang.blaze3d.platform.NativeImage;
import net.indcomplex.core.Reg;
import net.indcomplex.naval.FleetOrders;
import net.indcomplex.naval.FleetShip;
import net.indcomplex.naval.ShipHangar;
import net.indcomplex.naval.ShipOps;
import net.indcomplex.naval.ShipOpsNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** The stations of a big ship as tabs of one screen. Draws what ShipOps sends, sends back what is pressed. */
public final class StationScreen extends Screen {
    static CompoundTag st = new CompoundTag();
    static long stAt;
    private static int zoom = 2, radar = 1600;
    private static final int[] SCALE = {1, 2, 4, 8, 16, 32};
    private static final int GOLD = 0xFFE8B84A, WHITE = 0xFFFFFFFF, GREY = 0xFF8FA3BC, SOFT = 0xFFB8C4D4, RED = 0xFFE0604A, GREEN = 0xFF6BD68A, PANEL = 0xFF111A2A;
    private static final int[] SIDE = {0xFF5AA8FF, 0xFFE8D060, 0xFFFF5A48};
    private static final String[] SIDES = {"Friend", "Neutral", "Hostile"}, KIND = {"ship", "aircraft", "missile", "ground"};
    private static final String[] SHORT_TAB = {"Helm", "Cbt", "Gun", "Def", "Crew", "Sup", "Pat", "DC", "Hgr", "Flt", "Son"};
    private static final String[] FULL_TAB = {"Helm & Navigation", "Combat & Radar", "Main Gun", "Air Defense", "Crew Roster", "Supplies & Ammo", "Patrol Orders", "Damage Control", "Aircraft Hangar", "Fleet Command", "Sonar & ASW"};
    private record Hit(String label, int x, int y, int w, int h, Runnable r) {}
    private final List<Hit> hits = new ArrayList<>();
    private int tab, scroll, age, lx, ly, lw, lh;   // l* = the scrolling list
    private int dcSel = 0, fleetSel = -1, groupCycle = 1;
    private float steer; private boolean mouseSteer;
    private String sure = "";
    private int mx0, my0, mw, mh;   // map

    private StationScreen(int tab) { super(Component.literal("Ship stations")); this.tab = tab; }
    public static void state(CompoundTag t) {
        st = t; stAt = System.currentTimeMillis();
        Minecraft mc = Minecraft.getInstance();
        if (t.getBoolean("show") && mc.player != null && !(mc.screen instanceof StationScreen)) { GunView.stop(); mc.setScreen(new StationScreen(t.getInt("tab"))); }
    }
    static boolean fresh() { return System.currentTimeMillis() - stAt < 3000; }
    static FleetShip ship() { Minecraft mc = Minecraft.getInstance(); return mc.player != null && mc.player.getVehicle() instanceof FleetShip s ? s : null; }
    static void send(int op, int a, int b, double x, double z, float yaw, float pitch) { PacketDistributor.sendToServer(new ShipOpsNet.Op(op, a, b, x, z, yaw, pitch)); }
    static void send(int op, int a) { send(op, a, 0, 0, 0, 0, 0); }
    /** The use key in the seat. */
    static void openSeat() { int m = st.getInt("mine"); send(ShipOpsNet.OPEN, fresh() && m > 0 && m <= ShipOps.DEFENCE ? m : ShipOps.HELM, 1, 0, 0, 0, 0); }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void removed() { if (steer != 0) send(ShipOpsNet.STEER, 0); if (!GunView.on()) send(ShipOpsNet.CLOSE, 0); }
    @Override public void tick() {
        if (ship() == null) { onClose(); return; }
        if (++age % 20 == 0) send(ShipOpsNet.OPEN, tab);
        if (steer != 0 && age % 4 == 0) send(ShipOpsNet.STEER, 0, 0, 0, 0, steer, 0);
        if (tab == ShipOps.HELM) Chart.tick(ship(), SCALE[zoom]);
        if (tab == ShipOps.SONAR && age % 3 == 0) SonarWaterfall.push(st.getCompound("sonar"));
    }
    private void go(int t) { tab = t; scroll = 0; sure = ""; steer = 0; st.putString("note", ""); send(ShipOpsNet.OPEN, t); }
    /** Test runs: presses the first button whose words start with this. */
    public boolean press(String s) {
        String low = s.toLowerCase(java.util.Locale.ROOT);
        for (Hit h : List.copyOf(hits)) if (h.label.toLowerCase(java.util.Locale.ROOT).startsWith(low)) { h.r.run(); return true; }
        for (int i = 0; i < ShipOps.TABS; i++) if (ShipOps.TAB[i].toLowerCase(java.util.Locale.ROOT).startsWith(low)) { go(i); return true; }
        return false;
    }

    @Override public boolean mouseClicked(double mx, double my, int b) {
        for (int i = hits.size() - 1; i >= 0; i--) { Hit h = hits.get(i); if (mx >= h.x && mx < h.x + h.w && my >= h.y && my < h.y + h.h) { h.r.run(); return true; } }
        if (tab == ShipOps.HELM && mx >= mx0 && mx < mx0 + mw && my >= my0 && my < my0 + mh && ship() != null) {
            int s = SCALE[zoom];
            if (b == 1) send(ShipOpsNet.WAY_DEL, 0); else send(ShipOpsNet.WAY, 0, 0, ship().getX() + (mx - mx0 - mw / 2.0) * s, ship().getZ() + (my - my0 - mh / 2.0) * s, 0, 0);
            return true;
        }
        return super.mouseClicked(mx, my, b);
    }
    private void rudder(float v) { if (steer != v) { steer = v; send(ShipOpsNet.STEER, 0, 0, 0, 0, v, 0); } }
    @Override public boolean mouseReleased(double mx, double my, int b) { if (mouseSteer) { mouseSteer = false; rudder(0); } return super.mouseReleased(mx, my, b); }
    @Override public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (tab == ShipOps.HELM && mx >= mx0 && mx < mx0 + mw) zoom = Mth.clamp(zoom - (int) Math.signum(sy), 0, SCALE.length - 1); else scroll = Math.max(0, scroll - (int) Math.signum(sy));
        return true;
    }
    @Override public boolean keyPressed(int k, int sc, int m) {
        var o = minecraft.options;
        if (tab == ShipOps.HELM) {
            if (o.keyLeft.matches(k, sc)) { rudder(1); return true; }
            if (o.keyRight.matches(k, sc)) { rudder(-1); return true; }
            if (o.keyUp.matches(k, sc)) { send(ShipOpsNet.ORDER, Math.min(3, st.getInt("order") + 1)); return true; }
            if (o.keyDown.matches(k, sc)) { send(ShipOpsNet.ORDER, Math.max(-1, st.getInt("order") - 1)); return true; }
        }
        if (o.keyInventory.matches(k, sc)) { onClose(); return true; }
        return super.keyPressed(k, sc, m);
    }
    @Override public boolean keyReleased(int k, int sc, int m) { if (minecraft.options.keyLeft.matches(k, sc) || minecraft.options.keyRight.matches(k, sc)) rudder(0); return super.keyReleased(k, sc, m); }

    // ---------------------------------------------------------------- drawing
    static String money(long v) { return String.format(java.util.Locale.ROOT, "$%,d", v); }
    static int heading(float yaw) { return Math.floorMod(Math.round(yaw + 180), 360); }
    static String compass(int h) { return new String[]{"N", "NE", "E", "SE", "S", "SW", "W", "NW"}[Math.round(h / 45f) % 8]; }
    static String depth() { int d = st.getInt("dep"); return d >= 60 ? "60+" : "" + d; }
    private int text(GuiGraphics g, String s, int x, int y, int w, int max, int colour) {
        for (var line : font.split(Component.literal(s), w)) { if (max-- <= 0) break; g.drawString(font, line, x, y, colour, false); y += 10; }
        return y;
    }
    private String cut(String s, int w) { return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - 6) + ".."; }
    private int mxx, myy;
    private void button(GuiGraphics g, String label, int x, int y, int w, int h, boolean on, boolean lit, Runnable r) {
        boolean hov = on && mxx >= x && mxx < x + w && myy >= y && myy < y + h;
        g.fill(x, y, x + w, y + h, !on ? 0xFF242C38 : lit ? 0xFF2E7D46 : hov ? 0xFF3C5A86 : 0xFF2B4163);
        g.drawCenteredString(font, cut(label, w - 2), x + w / 2, y + (h - 8) / 2, on ? WHITE : 0xFF77808C);
        if (on) hits.add(new Hit(label, x, y, w, h, r));
    }
    private void colorButton(GuiGraphics g, String label, int x, int y, int w, int h, boolean on, int bg, int bgHov, int border, int textCol, Runnable r) {
        boolean hov = on && mxx >= x && mxx < x + w && myy >= y && myy < y + h;
        g.fill(x, y, x + w, y + h, !on ? 0xFF242C38 : hov ? bgHov : bg);
        if (on && border != 0) g.renderOutline(x, y, w, h, border);
        g.drawCenteredString(font, cut(label, w - 4), x + w / 2, y + (h - 8) / 2, on ? textCol : 0xFF77808C);
        if (on) hits.add(new Hit(label, x, y, w, h, r));
    }
    /** Costs money: two clicks. */
    private void pay(GuiGraphics g, String key, String label, int x, int y, int w, boolean on, Runnable r) {
        boolean ask = sure.equals(key);
        button(g, ask ? "Click again to pay" : label, x, y, w, 12, on, ask, () -> { if (!sure.equals(key)) sure = key; else { sure = ""; r.run(); } });
    }
    static void bar(GuiGraphics g, int x, int y, int w, int h, float v) { g.fill(x, y, x + w, y + h, 0xFF2A313C); g.fill(x, y, x + Math.round(w * Mth.clamp(v, 0, 1)), y + h, v > 0.5f ? 0xFF3FA05A : v > 0.25f ? 0xFFD09A30 : 0xFFC8402E); }

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        hits.clear(); mxx = mx; myy = my; lw = 0;
        renderBackground(g, mx, my, pt);
        int pw = Math.min(460, width - 6), ph = Math.min(270, height - 6), x = (width - pw) / 2, y = (height - ph) / 2, end = y + ph - 13;
        g.fillGradient(x, y, x + pw, y + ph, 0xFF16263F, 0xFF0B1220);
        g.fill(x, y, x + pw, y + 14, 0xFF0C1016);
        g.drawString(font, st.getString("name").toUpperCase(java.util.Locale.ROOT), x + 6, y + 3, GOLD, false);
        String h = "Hull " + (int) Math.ceil(st.getFloat("hull")) + " / " + (int) st.getFloat("max") + (st.getInt("fire") > 0 ? "  FIRE" : "");
        int hx = x + pw - 118;
        g.drawString(font, h, hx - font.width(h) - 4, y + 3, st.getInt("fire") > 0 ? RED : SOFT, false);
        bar(g, hx, y + 4, 76, 6, st.getFloat("hull") / Math.max(1, st.getFloat("max")));
        button(g, "Close", x + pw - 36, y + 1, 34, 12, true, false, this::onClose);
        boolean isSub = st.getBoolean("sub"), isSsbn = st.getBoolean("ssbn");
        String tabTip = null;
        for (int i = 0; i < ShipOps.TABS; i++) {
            int t = i;
            int tx0 = x + i * pw / ShipOps.TABS, tx1 = x + (i + 1) * pw / ShipOps.TABS;
            String lbl = (i == ShipOps.GUN && isSub) ? (isSsbn ? "SLBM" : "Strike") : SHORT_TAB[i];
            String full = (i == ShipOps.GUN && isSub) ? (isSsbn ? "SLBM Strategic Launch" : "Cruise Missile Strike") : FULL_TAB[i];
            button(g, lbl, tx0 + 1, y + 16, tx1 - tx0 - 2, 13, true, i == tab, () -> go(t));
            if (mx >= tx0 + 1 && mx < tx1 - 1 && my >= y + 16 && my < y + 29) tabTip = full;
        }
        int top = y + 32;
        FleetShip s = ship();
        if (s == null) return;
        String who = tab <= ShipOps.DEFENCE ? st.getString("st" + tab) : "", me = minecraft.player.getGameProfile().getName();
        switch (tab) {
            case ShipOps.HELM -> helm(g, s, x + 4, top, pw - 8, end);
            case ShipOps.COMBAT -> combat(g, s, x + 4, top, pw - 8, end);
            case ShipOps.GUN -> gun(g, x + 8, top, pw - 16, who, me);
            case ShipOps.DEFENCE -> defence(g, x + 8, top, pw - 16, end);
            case ShipOps.CREW -> crew(g, x + 8, top, pw - 16);
            case ShipOps.SUPPLY -> supply(g, x + 8, top, pw - 16);
            case ShipOps.PATROL -> patrol(g, x + 8, top, pw - 16);
            case ShipOps.DAMAGE -> damageControl(g, x + 8, top, pw - 16, end);
            case ShipOps.HANGAR -> hangar(g, s, x + 8, top, pw - 16, end);
            case ShipOps.FLEET -> fleetTab(g, s, x + 8, top, pw - 16, end);
            default -> sonarTab(g, s, x + 4, top, pw - 8, end);
        }
        boolean fights = tab == ShipOps.COMBAT || tab == ShipOps.GUN || tab == ShipOps.DEFENCE || tab == ShipOps.PATROL;
        if (fights && st.getBoolean("warn")) {
            hits.removeIf(q -> q.y > top);
            g.pose().pushPose(); g.pose().translate(0, 0, 300);
            int w = Math.min(320, pw - 20), bx = x + (pw - w) / 2, by = y + 60;
            g.fill(bx - 1, by - 1, bx + w + 1, by + 97, GOLD); g.fill(bx, by, bx + w, by + 96, 0xFF1A1410);
            g.drawString(font, "BEFORE YOUR FIRST BATTLE", bx + 8, by + 7, GOLD, false);
            text(g, ShipOps.SINKS, bx + 8, by + 21, w - 16, 5, WHITE);
            button(g, "Understood", bx + w / 2 - 50, by + 77, 100, 14, true, true, () -> send(ShipOpsNet.WARN, 0));
            g.pose().popPose();
        }
        String note = st.getString("note");
        if (!who.isEmpty() && !who.equals(me)) note = who + " is at this station. You can look, not steer or aim. " + note;
        g.drawString(font, cut(note, pw - 12), x + 6, end + 2, GOLD, false);
        if (tabTip != null) g.renderTooltip(font, Component.literal(tabTip), mx, my);
    }

    private void helm(GuiGraphics g, FleetShip s, int x, int y, int w, int end) {
        mw = mh = Math.min(end - y - 2, w - 190); mx0 = x; my0 = y;
        int sc = SCALE[zoom], cx = x + mw / 2, cy = y + mh / 2;
        g.enableScissor(x, y, x + mw, y + mh);
        g.fill(x, y, x + mw, y + mh, 0xFF0E1C30);
        Chart.draw(g, s, sc, cx, cy, x, y, mw, mh);
        int px = cx, py = cy;
        int[] way = st.getIntArray("way");
        for (int i = 0; i + 1 < way.length; i += 2) {
            int qx = cx + (int) ((way[i] - s.getX()) / sc), qy = cy + (int) ((way[i + 1] - s.getZ()) / sc);
            line(g, px, py, qx, qy, 0xFFE8B84A);
            g.fill(qx - 2, qy - 2, qx + 3, qy + 3, GOLD); g.drawString(font, "" + (i / 2 + 1), qx + 5, qy - 4, WHITE);
            px = qx; py = qy;
        }
        ship(g, cx, cy, s.getYRot(), Math.max(4, (int) (s.cls().len / sc / 2)), WHITE);
        g.disableScissor();
        g.drawString(font, "N", x + mw / 2 - 2, y + 2, WHITE);
        button(g, "+", x + mw - 26, y + 2, 11, 11, zoom > 0, false, () -> zoom--); button(g, "-", x + mw - 13, y + 2, 11, 11, zoom < SCALE.length - 1, false, () -> zoom++);
        g.drawString(font, mw * sc + " blocks wide", x + 3, y + mh - 10, SOFT);
        int rx = x + mw + 8, rw = w - mw - 8, t = y;
        int hd = heading(s.getYRot()); float v = st.getFloat("spd");
        String[] a = {String.format(java.util.Locale.ROOT, "%.1f", v), hd + " " + compass(hd), depth()}, b = {"blocks a second", "heading", "blocks under keel"};
        for (int i = 0; i < 3; i++) {
            int bw = rw / 3, bx = rx + i * bw;
            g.fill(bx, t, bx + bw - 2, t + 34, PANEL);
            g.drawCenteredString(font, a[i], bx + bw / 2 - 1, t + 5, i == 2 && st.getInt("dep") < 3 ? RED : WHITE);
            int ty = t + 15; for (var l : font.split(Component.literal(b[i]), bw - 3)) { g.drawCenteredString(font, l, bx + bw / 2 - 1, ty, GREY); ty += 9; }
        }
        t += 38;
        int o = st.getInt("order");
        for (int i = 4; i >= 0; i--, t += 14) { int n = i - 1; button(g, ShipOps.ORDER[i], rx, t, rw, 13, true, o == n, () -> send(ShipOpsNet.ORDER, n)); }
        t += 2;
        button(g, "Turn left", rx, t, rw / 2 - 1, 13, true, steer > 0, () -> { mouseSteer = true; rudder(1); });
        button(g, "Turn right", rx + rw / 2 + 1, t, rw / 2 - 1, 13, true, steer < 0, () -> { mouseSteer = true; rudder(-1); });
        t += 18;
        boolean c = st.getBoolean("course"), cap = (st.getInt("crew") & 1) == 1;
        button(g, c ? "Stop the course" : "Captain, sail the course", rx, t, rw, 13, c || cap && way.length > 0, c, () -> send(ShipOpsNet.COURSE, c ? 0 : 1));
        button(g, "Remove last point", rx, t + 15, rw * 3 / 5 - 1, 13, way.length > 0, false, () -> send(ShipOpsNet.WAY_DEL, 0));
        button(g, "Clear", rx + rw * 3 / 5 + 1, t + 15, rw * 2 / 5 - 1, 13, way.length > 0, false, () -> send(ShipOpsNet.WAY_DEL, 1));
        text(g, cap ? "Click the map to set points. Then the captain sails there." : "Hire a captain (Crew) to sail to points by himself. W, A, S, D steer by hand.", rx, t + 31, rw, Math.max(0, (end - t - 31) / 10), GREY);
    }
    private static void line(GuiGraphics g, int x0, int y0, int x1, int y1, int c) {
        int n = Math.min(400, Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0))); if (n == 0) return;
        for (int i = 0; i <= n; i += 2) { int x = x0 + (x1 - x0) * i / n, y = y0 + (y1 - y0) * i / n; g.fill(x, y, x + 1, y + 1, c); }
    }
    private static void ship(GuiGraphics g, int cx, int cy, float yaw, int l, int c) {
        g.pose().pushPose(); g.pose().translate(cx + 0.5, cy + 0.5, 0); g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(yaw + 180));
        int b = Math.max(1, l / 6);
        g.fill(-b, -l * 2 / 3, b, l, c); g.fill(-Math.max(1, b / 2), -l, Math.max(1, b / 2), -l * 2 / 3, c);
        g.pose().popPose();
    }

    private static CompoundTag target() { int t = st.getInt("target"); for (Tag c : st.getList("con", Tag.TAG_COMPOUND)) if (((CompoundTag) c).getInt("id") == t) return (CompoundTag) c; return null; }
    private void combat(GuiGraphics g, FleetShip s, int x, int y, int w, int end) {
        int wy = end - 5 * 13 - 11, r = Math.min((wy - y - 16) / 2, 70), cx = x + r + 1, cy = y + r + 1;
        // radar
        for (int k = -r; k <= r; k++) { int q = (int) Math.sqrt(r * r - k * k); g.fill(cx - q, cy + k, cx + q + 1, cy + k + 1, 0xFF0A2418); }
        for (int k = 1; k <= 2; k++) for (int a = 0; a < 90; a++) { double q = a * Math.PI / 45; int d = r * k / 2; g.fill(cx + (int) (Math.cos(q) * d), cy + (int) (Math.sin(q) * d), cx + (int) (Math.cos(q) * d) + 1, cy + (int) (Math.sin(q) * d) + 1, 0xFF2C6A4A); }
        g.fill(cx - r, cy, cx + r, cy + 1, 0x602C6A4A); g.fill(cx, cy - r, cx + 1, cy + r, 0x602C6A4A);
        double sw = System.currentTimeMillis() % 3000 / 3000.0 * Math.PI * 2; line(g, cx, cy, cx + (int) (Math.cos(sw) * r), cy + (int) (Math.sin(sw) * r), 0xFF3FD07A);
        ship(g, cx, cy, s.getYRot(), 6, WHITE);
        ListTag con = st.getList("con", Tag.TAG_COMPOUND); int tid = st.getInt("target");
        for (Tag q : con) {
            CompoundTag c = (CompoundTag) q; double dx = c.getFloat("x") - s.getX(), dz = c.getFloat("z") - s.getZ();
            if (Math.hypot(dx, dz) > radar) continue;
            int px = cx + (int) (dx / radar * r), py = cy + (int) (dz / radar * r), col = SIDE[c.getByte("s")], k = c.getByte("k"), id = c.getInt("id");
            if (k == 0) g.fill(px - 2, py - 2, px + 3, py + 3, col);
            else if (k == 1) { g.fill(px - 2, py, px + 3, py + 1, col); g.fill(px, py - 2, px + 1, py + 3, col); }
            else if (k == 3) { g.renderOutline(px - 2, py - 2, 5, 5, col); g.fill(px - 1, py - 1, px + 2, py + 2, col); }
            else g.fill(px - 1, py - 1, px + 1, py + 1, col);
            line(g, px, py, px + (int) (c.getFloat("vx") * 12), py + (int) (c.getFloat("vz") * 12), col);
            if (id == tid) g.renderOutline(px - 5, py - 5, 11, 11, WHITE);
            hits.add(new Hit("dot", px - 4, py - 4, 9, 9, () -> send(ShipOpsNet.TARGET, id)));
        }
        if (st.getBoolean("ssbn")) {
            int halfR = (2 * r + 2) / 2;
            button(g, "Radar " + radar, x, y + 2 * r + 3, halfR - 1, 10, true, false, () -> radar = radar == 1600 ? 2400 : radar == 2400 ? 3200 : radar == 3200 ? 400 : radar == 400 ? 800 : 1600);
            colorButton(g, "SLBM Map", x + halfR + 1, y + 2 * r + 3, 2 * r + 2 - halfR - 1, 10, true, 0xFF7C2D12, 0xFF9A3412, 0xFFFB923C, WHITE,
                    () -> net.indcomplex.client.strategic.SlbmLaunchScreen.openForShip(s.getId()));
        } else {
            button(g, "Radar " + radar + " blocks", x, y + 2 * r + 3, 2 * r + 2, 10, true, false, () -> radar = radar == 1600 ? 2400 : radar == 2400 ? 3200 : radar == 3200 ? 400 : radar == 400 ? 800 : 1600);
        }
        // contacts
        int tx = x + 2 * r + 8, tw = x + w - tx, rows = (wy - y - 12) / 11, n = con.size();
        scroll = Mth.clamp(scroll, 0, Math.max(0, n - rows));
        int c1 = tx + tw - 130, c2 = tx + tw - 82, c3 = tx + tw - 40;
        g.drawString(font, "Contact", tx + 2, y, GREY, false); g.drawString(font, "Dist", c1, y, GREY, false); g.drawString(font, "Course", c2, y, GREY, false); g.drawString(font, "Speed", c3, y, GREY, false);
        if (n == 0) g.drawString(font, "Nothing on the radar.", tx + 2, y + 13, SOFT, false);
        for (int i = 0; i < rows && i + scroll < n; i++) {
            CompoundTag c = con.getCompound(i + scroll); int ry = y + 10 + i * 11, id = c.getInt("id"), col = SIDE[c.getByte("s")];
            g.fill(tx, ry, tx + tw, ry + 10, id == tid ? 0xFF35507A : mxx >= tx && myy >= ry && myy < ry + 10 && mxx < tx + tw ? 0xFF22344F : PANEL);
            String nm = c.getString("n") + (c.getBoolean("vh") ? " [H]" : "") + (c.getBoolean("in") ? " - INCOMING" : c.contains("h") && c.getInt("h") < 100 ? " " + c.getInt("h") + "%" : "");
            g.fill(tx + 2, ry + 2, tx + 7, ry + 7, col);
            g.drawString(font, cut(nm, c1 - tx - 14), tx + 10, ry + 1, col, false);
            double vx = c.getFloat("vx"), vz = c.getFloat("vz"), v = Math.hypot(vx, vz) * 20; int cr = heading((float) (Mth.atan2(-vx, vz) * Mth.RAD_TO_DEG));
            g.drawString(font, "" + c.getInt("d"), c1, ry + 1, WHITE, false); g.drawString(font, v < 0.3 ? "-" : cr + " " + compass(cr), c2, ry + 1, SOFT, false); g.drawString(font, v < 0.3 ? "stop" : String.format(java.util.Locale.ROOT, "%.0f/s", v), c3, ry + 1, SOFT, false);
            hits.add(new Hit(c.getString("n"), tx, ry, tw, 10, () -> { sure = ""; send(ShipOpsNet.TARGET, id); }));
        }
        if (n > rows) { int bh = Math.max(6, rows * 11 * rows / n), by = y + 10 + (rows * 11 - bh) * scroll / Math.max(1, n - rows); g.fill(tx + tw - 2, by, tx + tw, by + bh, 0xFF6A7C96); }
        // weapons
        CompoundTag t = target(); ListTag wl = st.getList("wep", Tag.TAG_COMPOUND);
        g.drawString(font, t == null ? "No target. Click a contact." : cut("Target: " + t.getString("n") + ", " + SIDES[t.getByte("s")].toLowerCase(java.util.Locale.ROOT) + " " + KIND[t.getByte("k")] + ", " + t.getInt("d") + " blocks", w - 4), x + 2, wy, t == null ? SOFT : SIDE[t.getByte("s")], false);
        for (int i = 0; i < wl.size(); i++) {
            CompoundTag q = wl.getCompound(i); int ry = wy + 11 + i * 13, wi = i; String why = q.getString("why"); boolean ok = why.isEmpty() && t != null;
            g.fill(x, ry, x + w, ry + 12, PANEL);
            g.drawString(font, cut(weaponLabel(q, i), 124), x + 3, ry + 2, ok ? WHITE : GREY, false);
            g.drawString(font, q.getInt("r") + "/" + q.getInt("m"), x + 130, ry + 2, q.getInt("r") > 0 ? SOFT : RED, false);
            g.drawString(font, "to " + q.getInt("rg"), x + 186, ry + 2, SOFT, false);
            if (t != null && q.getInt("m") > 0) g.drawString(font, String.format(java.util.Locale.ROOT, "%.0f s", Math.max(1, q.getFloat("t"))), x + 228, ry + 2, SOFT, false);
            if (!ok) { g.drawString(font, cut(why, w - 252), x + 250, ry + 2, 0xFFE07A6A, false); continue; }
            boolean friend = t.getByte("s") == 0, neutral = t.getByte("s") == 1, warn = friend || neutral;
            String key = "eng" + i + ":" + tid;
            String lbl = friend ? (sure.equals(key) ? "FRIENDLY! Click again to fire" : "Engage (friend)")
                    : neutral ? (sure.equals(key) ? "NOT hostile! Click again to fire" : "Engage (neutral)")
                    : "Engage";
            button(g, lbl, x + 250, ry + 1, w - 252, 10, true, !warn, () -> { if (warn && !sure.equals(key)) { sure = key; return; } sure = ""; send(ShipOpsNet.ENGAGE, wi, warn ? 1 : 0, 0, 0, 0, 0); });
        }
    }
    private void gun(GuiGraphics g, int x, int y, int w, String who, String me) {
        if (st.getBoolean("sub")) {
            FleetShip s = ship();
            if (st.getBoolean("ssbn") && s != null) {
                g.drawString(font, "STRATEGIC BALLISTIC MISSILE LAUNCH CONTROL", x, y + 4, GOLD, false);
                y = text(g, "Open the interactive Strategic World Map to click anywhere on the planet, assign up to 4 independent MIRV warhead targets, choose Heavy Conventional or Strategic Thermonuclear warheads, and launch Trident II D5LE / Bulava SLBMs.", x, y + 18, w, 5, SOFT) + 10;
                CompoundTag q = st.getList("wep", Tag.TAG_COMPOUND).getCompound(ShipOps.CELLS);
                g.drawString(font, weaponLabel(q, ShipOps.CELLS) + " loaded: " + q.getInt("r") + " / " + q.getInt("m") + "  (Range: " + q.getInt("rg") + " blocks)", x, y, q.getInt("r") > 0 ? GREEN : RED, false);
                colorButton(g, "Open Strategic SLBM Map & Warhead Selector", x, y + 18, Math.min(260, w), 20, true, 0xFF7C2D12, 0xFF9A3412, 0xFFFB923C, WHITE,
                        () -> net.indcomplex.client.strategic.SlbmLaunchScreen.openForShip(s.getId()));
                button(g, "Go to Sonar / Torpedoes", x, y + 46, 160, 16, true, false, () -> go(ShipOps.SONAR));
                button(g, "Go to Combat / Cruise Missiles", x + 168, y + 46, 180, 16, true, false, () -> go(ShipOps.COMBAT));
            } else {
                g.drawString(font, "SUBMARINE STRIKE & TORPEDO SYSTEMS", x, y + 4, GOLD, false);
                y = text(g, "Submarines do not carry a deck gun. Engage surface and land targets with VPM / UKSK cruise missiles on the Combat tab, or launch heavyweight torpedoes on the Sonar tab.", x, y + 18, w, 4, SOFT) + 10;
                button(g, "Open Combat (Cruise Missiles)", x, y + 6, 180, 18, true, true, () -> go(ShipOps.COMBAT));
                button(g, "Open Sonar (Torpedoes & Depth)", x + 188, y + 6, 185, 18, true, false, () -> go(ShipOps.SONAR));
            }
            return;
        }
        y = text(g, "Look through the sight of the front gun and shoot by hand: at ships, aircraft, drones and land. The gun finds the range by itself, you put the cross on the target.", x, y + 4, w, 4, SOFT) + 6;
        CompoundTag q = st.getList("wep", Tag.TAG_COMPOUND).getCompound(ShipOps.BOW);
        g.drawString(font, "Shells: " + q.getInt("r") + " of " + q.getInt("m"), x, y, q.getInt("r") > 0 ? WHITE : RED, false);
        CompoundTag t = target(); g.drawString(font, t == null ? "No target chosen (Combat page). You can shoot without one." : "Target: " + t.getString("n") + ", " + t.getInt("d") + " blocks", x, y + 12, t == null ? SOFT : SIDE[t.getByte("s")], false);
        boolean free = who.isEmpty() || who.equals(me);
        button(g, "Man the gun", x, y + 28, 140, 18, free, true, () -> { GunView.start(); minecraft.setScreen(null); });
        text(g, "Mouse: aim.  Left click: fire.  Right click or wheel: zoom 1x, 4x, 10x.  Sneak or Esc: back here.\nWith a target chosen the sight shows a round lead mark: put the cross on it to hit a moving target.\nThe gun cannot turn through the house: to shoot aft, turn the ship.\nClaims of other players and protected places are not damaged.", x, y + 54, w, 8, GREY);
    }
    private void defence(GuiGraphics g, int x, int y, int w, int end) {
        int m = st.getInt("def"); boolean op = (st.getInt("crew") >> ShipOps.OPERATOR & 1) == 1;
        String[] l = {"Off", "Ask me", "Automatic"}, d = {"Nothing is fired by itself.", "She warns you and waits for your yes.", op ? "Hostile missiles and aircraft are shot down by themselves." : "Needs an air defence operator (Crew page)."};
        for (int i = 0; i < 3; i++) { int n = i; button(g, l[i], x, y + 2 + i * 17, 90, 15, i < 2 || op, m == i, () -> send(ShipOpsNet.MODE, n)); g.drawString(font, d[i], x + 97, y + 6 + i * 17, i == m ? WHITE : GREY, false); }
        y += 58;
        g.drawString(font, "Friends, your company and neutral traffic are never shot at by themselves.", x, y, SOFT, false);
        y += 14;
        ListTag wl = st.getList("wep", Tag.TAG_COMPOUND);
        for (int i : new int[]{ShipOps.CELLS, ShipOps.LAUNCHER, ShipOps.CLOSE}) { CompoundTag q = wl.getCompound(i); g.drawString(font, weaponLabel(q, i) + ": " + q.getInt("r") + " of " + q.getInt("m") + ", up to " + q.getInt("rg") + " blocks", x, y, q.getInt("r") > 0 ? WHITE : RED, false); y += 11; }
        y += 4;
        int inc = st.getInt("inc");
        g.drawString(font, inc == 0 ? "No missile comes in." : inc + (inc == 1 ? " missile comes in, hits in " : " missiles come in, the first hits in ") + st.getInt("eta") + " s", x, y, inc == 0 ? GREEN : RED, false);
        y += 13;
        if (st.contains("ask")) button(g, "Shoot down " + st.getString("ask") + ", " + st.getInt("askd") + " blocks", x, y, Math.min(260, w), 16, true, true, () -> send(ShipOpsNet.SHOOT, 0));
        y += 20;
        ListTag con = st.getList("con", Tag.TAG_COMPOUND);
        for (int i = 0; i < con.size() && y < end - 10; i++) { CompoundTag c = con.getCompound(i); int ck = c.getByte("k"); if (ck == 0 || ck == 3) continue; g.drawString(font, c.getString("n") + ", " + SIDES[c.getByte("s")].toLowerCase(java.util.Locale.ROOT) + ", " + c.getInt("d") + " blocks" + (c.getBoolean("in") ? ", INCOMING" : ""), x, y, SIDE[c.getByte("s")], false); y += 10; }
    }
    private void purse(GuiGraphics g, int x, int y) { g.drawString(font, "Pays: " + st.getString("payer") + ", " + money(st.getLong("bal")), x, y, GREEN, false); }
    private void crew(GuiGraphics g, int x, int y, int w) {
        purse(g, x, y + 1);
        String[] d = {"Sails the points of the sea map by himself, around land and ships.",
                "Fire the front gun at the chosen target when you press Engage.",
                "Runs air defence on Automatic while you do something else.",
                "Puts out fires, pumps flooding and repairs hull & sections faster.",
                "Flies shipboard helicopters on missions & charter flights.",
                "Stationed in Medbay — automatically heals injured players aboard.",
                "Stationed in Hangar — faster flight-deck rollout & servicing."};
        y += 12;
        for (int i = 0; i < ShipOps.ROLE.length; i++, y += 24) {
            int n = i; boolean has = (st.getInt("crew") >> i & 1) == 1; long f = st.getLong("fee" + i);
            g.fill(x, y, x + w, y + 22, PANEL);
            g.drawString(font, ShipOps.ROLE[i], x + 5, y + 2, WHITE, false); text(g, d[i], x + 5, y + 12, w - 134, 1, GREY);
            if (has) g.drawString(font, "Aboard", x + w - 40, y + 7, GREEN, false); else pay(g, "hire" + i, "Hire " + money(f), x + w - 124, y + 5, 120, true, () -> send(ShipOpsNet.HIRE, n, 0, f, 0, 0, 0));
        }
        text(g, "Paid once, for this ship. Friends share stations: Helm " + name(0) + ", Combat " + name(1) + ", Gun " + name(2) + ", Air def " + name(3) + ".", x, y + 2, w, 2, SOFT);
    }
    private static String weaponLabel(CompoundTag q, int i) { String wn = q.getString("wn"); return wn.isEmpty() ? ShipOps.WEAPON[i] : wn; }
    private static String name(int i) { String s = st.getString("st" + i); return s.isEmpty() ? "free" : s; }
    private void supply(GuiGraphics g, int x, int y, int w) {
        purse(g, x, y + 2); y += 14;
        boolean dock = st.getBoolean("dock"); int fire = st.getInt("fire"); long fix = st.getLong("fix");
        g.fill(x, y, x + w, y + 32, PANEL);
        g.drawString(font, "Hull " + (int) Math.ceil(st.getFloat("hull")) + " of " + (int) st.getFloat("max"), x + 5, y + 4, WHITE, false);
        if (fix > 0) pay(g, "fix", "Repair at the dock " + money(fix), x + w - 184, y + 2, 180, dock && fire == 0, () -> send(ShipOpsNet.REPAIR, 0, 0, fix, 0, 0, 0));
        g.drawString(font, fire > 0 ? "Fire aboard, level " + fire + " of 4" : "No fire", x + 5, y + 19, fire > 0 ? RED : GREY, false);
        if (fire > 0) button(g, "Fight the fire", x + w - 184, y + 17, 180, 12, true, false, () -> send(ShipOpsNet.PUTOUT, 0));
        y += 36;
        ListTag wl = st.getList("wep", Tag.TAG_COMPOUND);
        for (int i = 0; i < wl.size(); i++) {
            CompoundTag q = wl.getCompound(i); if (q.getInt("m") == 0) continue;
            int n = i, room = q.getInt("room"); long p = q.getLong("p");
            g.fill(x, y, x + w, y + 22, PANEL);
            g.drawString(font, cut(weaponLabel(q, i), w - 242), x + 5, y + 2, WHITE, false);
            g.drawString(font, q.getInt("r") + " of " + q.getInt("m") + (q.getInt("per") > 1 ? ", " + q.getInt("per") + " in a can" : "") + ", " + money(p) + " each", x + 5, y + 12, SOFT, false);
            int bx = x + w - 232, few = Math.min(room, i == ShipOps.BOW ? 20 : 4);
            button(g, "Load mine", bx, y + 5, 60, 12, room > 0, false, () -> send(ShipOpsNet.LOAD, n));
            pay(g, "few" + i, few > 0 ? "Buy " + few : "Full", bx + 63, y + 5, 62, dock && p > 0 && few > 0, () -> send(ShipOpsNet.BUY, n, few, p, 0, 0, 0));
            pay(g, "all" + i, "Fill " + money(p * room), bx + 128, y + 5, 101, dock && p > 0 && room > 0, () -> send(ShipOpsNet.BUY, n, room, p, 0, 0, 0));
            y += 24;
        }
        text(g, dock ? "The harbor delivers here. Load mine takes them from your own inventory." : "Buying and dock repair work within 150 blocks of a harbor master. Load mine takes them from your own inventory, anywhere.", x, y + 1, w, 2, dock ? GREEN : GREY);
    }
    private void patrol(GuiGraphics g, int x, int y, int w) {
        y = text(g, "Naval missions for friendly ports: hunt raiders, enforce embargoes, or guard convoys. 20 minutes per job. Angers raiders only (neutral traffic stays safe).", x, y + 2, w, 3, SOFT) + 4;
        String[] n = {"Raider patrol boat, light gun", "Raider corvette, gun & missiles", "Raider frigate, heavy", "Embargo inspection (contraband runner)", "Convoy sea lane guard"};
        long[] p = {45000, 120000, 260000, 150000, 220000};
        boolean on = st.getBoolean("onjob"); int wait = st.getInt("wait");
        for (int i = 0; i < n.length; i++, y += 20) {
            int k = i; g.fill(x, y, x + w, y + 18, PANEL);
            g.drawString(font, cut(n[i], w - 175), x + 5, y + 5, WHITE, false);
            g.drawString(font, money(p[i]), x + w - 166, y + 5, GOLD, false);
            button(g, "Take mission " + (i + 1), x + w - 108, y + 2, 104, 13, !on && wait == 0, false, () -> send(ShipOpsNet.TAKE, k));
        }
        CompoundTag t = target();
        text(g, on ? "Active mission: " + st.getInt("left") + " min left. " + (t != null ? t.getString("n") + ", " + t.getInt("d") + " blocks. " : "") + "Go to Combat." : wait > 0 ? "Next mission ready in " + wait + " min." : "Load weapons on Supply page first.", x, y + 4, w, 2, on ? GOLD : GREY);
    }

    private void damageControl(GuiGraphics g, int x, int y, int w, int end) {
        CompoundTag dc = st.getCompound("dc");
        ListTag secs = dc.getList("secs", Tag.TAG_COMPOUND);
        int n = secs.size();
        if (n == 0) { g.drawString(font, "Damage control initializing...", x, y + 8, SOFT, false); return; }
        dcSel = Mth.clamp(dcSel, 0, n - 1);

        // Top summary strip
        g.drawString(font, "Flooding " + dc.getInt("flood") + "%   Engine " + Math.round(dc.getFloat("eng") * 100) + "%   Radar " + Math.round(dc.getFloat("rad") * 100) + "%", x, y + 1, SOFT, false);
        g.drawString(font, "Suppression " + dc.getInt("sup") + "/" + dc.getInt("supMax") + "   Repair kits " + dc.getInt("kits") + "/" + dc.getInt("kitsMax"), x + w - 190, y + 1, GOLD, false);
        y += 13;

        // Side-profile hull compartment schematic (bow right, stern left -> index 0 on right or left; let's put Bow on right, Stern on left!)
        int schH = 44, bw = (w - 4) / n;
        g.fill(x, y, x + w, y + schH, 0xFF0A1422);
        for (int i = 0; i < n; i++) {
            CompoundTag sc = secs.getCompound(i);
            int idx = i;
            int sx = x + 2 + (n - 1 - i) * bw; // Stern (last) on left, Bow (0) on right
            int integ = sc.getInt("i"), breach = sc.getInt("b"), fire = sc.getByte("f");
            boolean sealed = sc.getBoolean("s");
            int fill = fire > 0 ? 0xFFC03824 : breach >= 50 ? 0xFF2858B8 : breach > 10 ? 0xFF3A70A0 : integ < 40 ? 0xFFB87020 : integ < 80 ? 0xFF8A9A30 : 0xFF2B7A48;
            if (sealed) fill = (fill & 0xFFFEFEFE) >> 1 | 0xFF202028;
            g.fill(sx + 1, y + 4, sx + bw - 2, y + schH - 4, fill);
            if (sealed) g.renderOutline(sx + 1, y + 4, bw - 3, schH - 8, 0xFFE080FF);
            if (i == dcSel) g.renderOutline(sx, y + 3, bw - 1, schH - 6, WHITE);
            g.drawCenteredString(font, cut(sc.getString("n"), bw - 6), sx + bw / 2, y + 8, WHITE);
            g.drawCenteredString(font, integ + "%", sx + bw / 2, y + 19, WHITE);
            String tag = (fire > 0 ? "F" + fire + " " : "") + (breach > 0 ? "W" + breach : sealed ? "SEAL" : "OK");
            g.drawCenteredString(font, tag, sx + bw / 2, y + 30, fire > 0 ? 0xFFFFD080 : breach > 0 ? 0xFF90D0FF : 0xFFD0E8D0);
            hits.add(new Hit(sc.getString("n"), sx, y + 3, bw, schH - 6, () -> dcSel = idx));
        }
        g.drawString(font, "STERN", x + 3, y + schH + 2, GREY, false);
        g.drawString(font, "BOW", x + w - 24, y + schH + 2, GREY, false);
        y += schH + 13;

        // Selected compartment detail & actions
        CompoundTag sel = secs.getCompound(dcSel);
        g.fill(x, y, x + w, y + 48, PANEL);
        g.drawString(font, sel.getString("n") + " (" + sel.getString("sys") + ")", x + 6, y + 4, GOLD, false);
        g.drawString(font, "Integrity " + sel.getInt("i") + "%   Flooding " + sel.getInt("b") + "%   Fire " + sel.getByte("f") + "/3   " + (sel.getBoolean("s") ? "BULKHEAD SEALED (system offline)" : sel.getBoolean("ok") ? "Operational" : "System degraded/offline"), x + 6, y + 16, WHITE, false);
        int by = y + 30;
        boolean sealed = sel.getBoolean("s");
        int selIdx = dcSel;
        button(g, sealed ? "Open bulkhead" : "Close bulkhead", x + 6, by, 102, 13, true, sealed, () -> send(ShipOpsNet.DC_SEAL, selIdx));
        button(g, "Fire suppression", x + 112, by, 102, 13, dc.getInt("sup") > 0, sel.getByte("f") > 0, () -> send(ShipOpsNet.DC_SUPPRESS, selIdx));
        boolean repairing = dc.getInt("rt") == dcSel;
        button(g, repairing ? "Repairing..." : "Send repair team", x + 218, by, 106, 13, dc.getInt("kits") > 0 && sel.getByte("f") == 0, repairing, () -> send(ShipOpsNet.DC_REPAIR, selIdx));
        y += 54;

        // Ship-wide DC systems + Abandon Ship
        boolean pumps = dc.getBoolean("pump"), auto = dc.getBoolean("auto");
        button(g, pumps ? "Bilge pumps: ON" : "Bilge pumps: OFF", x, y, 118, 14, true, pumps, () -> send(ShipOpsNet.DC_PUMP, 0));
        button(g, auto ? "Auto DC: ON" : "Auto DC: OFF", x + 124, y, 112, 14, true, auto, () -> send(ShipOpsNet.DC_AUTO, 0));
        int rafts = st.getCompound("hangar").getInt("rafts");
        boolean askAb = sure.equals("abandon");
        button(g, askAb ? "Click again to abandon!" : "Abandon ship (" + rafts + " rafts)", x + w - 146, y, 146, 14, rafts > 0, askAb, () -> {
            if (!sure.equals("abandon")) sure = "abandon";
            else { sure = ""; send(ShipOpsNet.ABANDON, 0); onClose(); }
        });
        text(g, "Close bulkheads to stop flooding & fire spread (systems inside go offline). Field repairs restore up to 60% at sea using repair kits; full 100% repair needs a harbor.", x, y + 20, w, 3, GREY);
    }

    private void hangar(GuiGraphics g, FleetShip s, int x, int y, int w, int end) {
        CompoundTag hg = st.getCompound("hangar");
        boolean hasDoor = hg.getBoolean("hasDoor"), doorOpen = hg.getBoolean("doorOpen"), hOk = hg.getBoolean("hangarOk");
        boolean hasPilot = (st.getInt("crew") >> ShipOps.PILOT & 1) == 1;
        boolean dock = st.getBoolean("dock");

        g.drawString(font, "AIRCRAFT HANGAR" + (hOk ? "" : " (DAMAGED/SEALED)"), x, y + 2, hOk ? GOLD : RED, false);
        if (hasDoor) button(g, doorOpen ? "Close hangar door" : "Open hangar door", x + w - 122, y, 122, 12, true, doorOpen, () -> send(ShipOpsNet.HELI_DOOR, 0));
        y += 14;

        ListTag slots = hg.getList("slots", Tag.TAG_COMPOUND);
        int readySlot = -1;
        if (slots.isEmpty()) { g.drawString(font, "No helicopter hangar on this ship.", x, y + 4, SOFT, false); y += 16; }
        for (int i = 0; i < slots.size(); i++, y += 43) {
            CompoundTag sl = slots.getCompound(i);
            int idx = i, state = sl.getByte("s"), kind = sl.getByte("k");
            if (readySlot < 0 && (state == ShipHangar.ON_DECK || state == ShipHangar.STOWED)) readySlot = i;
            g.fill(x, y, x + w, y + 40, PANEL);
            String title = "Bay " + (i + 1) + ": " + sl.getString("kn") + "  [" + sl.getString("sn") + "]";
            g.drawString(font, title, x + 6, y + 3, WHITE, false);
            String info = "Fuel " + sl.getInt("fuel") + "%  Hull " + sl.getInt("hp") + "%" + (state == ShipHangar.AIRBORNE ? "  " + sl.getString("on") + " (" + sl.getInt("hd") + "m)" : "");
            g.drawString(font, info, x + 6, y + 13, SOFT, false);
            int by = y + 24;
            if (state == ShipHangar.STOWED) {
                button(g, "Roll out", x + 6, by, 76, 13, hOk, false, () -> send(ShipOpsNet.HELI_ROLL, idx));
                button(g, "Fly yourself", x + 86, by, 86, 13, hOk, true, () -> { send(ShipOpsNet.HELI_FLY, idx); onClose(); });
                button(g, "Launch patrol", x + 176, by, 92, 13, hOk && hasPilot, false, () -> send(ShipOpsNet.HELI_LAUNCH, idx, ShipHangar.ORD_PATROL, 0, 0, 0, 0));
                if (dock) button(g, "Swap type", x + w - 76, by, 70, 13, true, false, () -> send(ShipOpsNet.HELI_KIND, idx, (kind + 1) % 3, 0, 0, 0, 0));
            } else if (state == ShipHangar.ON_DECK) {
                button(g, "Fly", x + 6, by, 44, 13, hOk, true, () -> { send(ShipOpsNet.HELI_FLY, idx); onClose(); });
                button(g, "Patrol", x + 54, by, 54, 13, hOk && hasPilot, false, () -> send(ShipOpsNet.HELI_LAUNCH, idx, ShipHangar.ORD_PATROL, 0, 0, 0, 0));
                int sx = s.getBlockX() + (int) (-Math.sin(s.getYRot() * Mth.DEG_TO_RAD) * 320), sz = s.getBlockZ() + (int) (Math.cos(s.getYRot() * Mth.DEG_TO_RAD) * 320);
                button(g, "Scout", x + 112, by, 54, 13, hOk && hasPilot, false, () -> send(ShipOpsNet.HELI_LAUNCH, idx, ShipHangar.ORD_SCOUT, sx, sz, 0, 0));
                button(g, "Escort", x + 170, by, 54, 13, hOk && hasPilot, false, () -> send(ShipOpsNet.HELI_LAUNCH, idx, ShipHangar.ORD_ESCORT, 0, 0, 0, 0));
                button(g, "Attack", x + 228, by, 54, 13, hOk && hasPilot, false, () -> send(ShipOpsNet.HELI_LAUNCH, idx, ShipHangar.ORD_ATTACK, 0, 0, 0, 0));
                button(g, "Stow", x + w - 58, by, 52, 13, true, false, () -> send(ShipOpsNet.HELI_STOW, idx));
            } else if (state == ShipHangar.AIRBORNE) {
                int ord = sl.getByte("o");
                button(g, "Patrol", x + 6, by, 62, 13, true, ord == ShipHangar.ORD_PATROL, () -> send(ShipOpsNet.HELI_ORDER, idx, ShipHangar.ORD_PATROL, 0, 0, 0, 0));
                int sx = s.getBlockX() + (int) (-Math.sin(s.getYRot() * Mth.DEG_TO_RAD) * 350), sz = s.getBlockZ() + (int) (Math.cos(s.getYRot() * Mth.DEG_TO_RAD) * 350);
                button(g, "Scout ahead", x + 72, by, 80, 13, true, ord == ShipHangar.ORD_SCOUT, () -> send(ShipOpsNet.HELI_ORDER, idx, ShipHangar.ORD_SCOUT, sx, sz, 0, 0));
                button(g, "Escort", x + 156, by, 60, 13, true, ord == ShipHangar.ORD_ESCORT, () -> send(ShipOpsNet.HELI_ORDER, idx, ShipHangar.ORD_ESCORT, 0, 0, 0, 0));
                button(g, "Attack", x + 220, by, 60, 13, true, ord == ShipHangar.ORD_ATTACK, () -> send(ShipOpsNet.HELI_ORDER, idx, ShipHangar.ORD_ATTACK, 0, 0, 0, 0));
                button(g, "Return & stow", x + w - 92, by, 86, 13, true, ord == ShipHangar.ORD_RTB, () -> send(ShipOpsNet.HELI_STOW, idx));
            } else {
                g.drawString(font, state == ShipHangar.EMPTY ? "Restore helicopter at a friendly harbor." : "Moving helicopter...", x + 6, by + 2, GREY, false);
            }
        }

        // Boat bay / RHIB davits (trimmed cleanly inside panel border)
        int rhib = hg.getInt("rhib"), rcap = hg.getInt("rhibCap");
        g.fill(x, y, x + w, y + 31, PANEL);
        g.drawString(font, cut("RHIB DAVITS: " + rhib + "/" + rcap + " stowed  (6 seats, bow gun, carries kits)", w - 12), x + 6, y + 3, GOLD, false);
        button(g, "Lower RHIB", x + 6, y + 15, 92, 13, rhib > 0, false, () -> send(ShipOpsNet.RHIB_DEPLOY, 0));
        button(g, "Hoist RHIB aboard", x + 104, y + 15, 114, 13, rhib < rcap, false, () -> send(ShipOpsNet.RHIB_RECOVER, 0));
        button(g, "Load 4 repair kits", x + 224, y + 15, 116, 13, rhib < rcap, false, () -> send(ShipOpsNet.RHIB_LOAD, 0));
        y += 35;

        if (!slots.isEmpty() && y + 26 < end) {
            ListTag dests = hg.getList("dests", Tag.TAG_COMPOUND);
            boolean canCharter = hOk && hasPilot && readySlot >= 0;
            String hdr = "FLY ME TO... (CHARTER)" + (!hasPilot ? "  - Hire Air crew (pilot) on Crew tab" : readySlot < 0 ? "  - Recall a heli first" : "  (" + dests.size() + " friendly pads)");
            g.drawString(font, cut(hdr, w - 4), x, y, canCharter ? GOLD : GREY, false);
            y += 11;
            int rows = Math.max(1, (end - y - 2) / 15);
            int n = dests.size();
            scroll = Mth.clamp(scroll, 0, Math.max(0, n - rows));
            if (n == 0) {
                g.drawString(font, "No friendly airports, military bases, or naval ports discovered yet.", x + 4, y + 3, GREY, false);
            } else {
                int slotToUse = readySlot;
                for (int i = 0; i < rows && i + scroll < n; i++) {
                    int di = i + scroll;
                    CompoundTag dc = dests.getCompound(di);
                    int ry = y + i * 15;
                    g.fill(x, ry, x + w, ry + 14, PANEL);
                    String cat = "[" + dc.getString("c") + "] ";
                    g.drawString(font, cut(cat + dc.getString("n"), w - 132), x + 4, ry + 3, WHITE, false);
                    g.drawString(font, dc.getInt("d") + "m", x + w - 122, ry + 3, SOFT, false);
                    int tx = dc.getInt("x"), tz = dc.getInt("z");
                    button(g, "Fly there", x + w - 68, ry + 1, 64, 12, canCharter, canCharter, () -> {
                        send(ShipOpsNet.HELI_CHARTER, slotToUse, di, tx, tz, 0, 0);
                        onClose();
                    });
                }
            }
        } else if (!hasPilot) {
            g.drawString(font, "Tip: Hire an Air crew (pilot) on the Crew page for autonomous & charter flights.", x, y + 3, GREY, false);
        }
    }

    private void fleetTab(GuiGraphics g, FleetShip s, int x, int y, int w, int end) {
        CompoundTag fl = st.getCompound("fleet");
        ListTag ships = fl.getList("ships", Tag.TAG_COMPOUND);
        g.drawString(font, "FLEET COMMAND   (" + ships.size() + " / " + Math.max(12, fl.getInt("cap")) + " ships)   This ship: Group " + fl.getString("grp") + ", " + FleetOrders.ROE_NAME[Mth.clamp(fl.getByte("roe"), 0, 2)], x, y + 1, GOLD, false);
        y += 13;

        // Ship list
        int listH = Math.min(96, end - y - 78);
        int rows = Math.max(2, listH / 14);
        int n = ships.size();
        scroll = Mth.clamp(scroll, 0, Math.max(0, n - rows));
        button(g, "Target: ALL other ships", x, y, 134, 12, true, fleetSel == -1, () -> fleetSel = -1);
        button(g, "Target: My group (" + fl.getString("grp") + ")", x + 138, y, 148, 12, true, fleetSel == -2, () -> fleetSel = -2);
        button(g, "Group -> next", x + w - 94, y, 94, 12, true, false, () -> { groupCycle = (groupCycle + 1) % 5; send(ShipOpsNet.FLEET_GROUP, fleetSel < 0 ? -1 : fleetSel, groupCycle, 0, 0, 0, 0); });
        y += 15;

        for (int i = 0; i < rows && i + scroll < n; i++) {
            int idx = i + scroll;
            CompoundTag sh = ships.getCompound(idx);
            int ry = y + i * 14;
            boolean sel = fleetSel == idx;
            g.fill(x, ry, x + w, ry + 13, sel ? 0xFF35507A : PANEL);
            String label = sh.getString("n") + (sh.getBoolean("me") ? " (THIS)" : "") + "  [" + sh.getString("g") + "]";
            g.drawString(font, cut(label, 170), x + 4, ry + 2, sh.getBoolean("me") ? GOLD : WHITE, false);
            g.drawString(font, sh.getInt("h") + "%", x + 178, ry + 2, sh.getInt("h") > 50 ? GREEN : RED, false);
            g.drawString(font, sh.getInt("d") + "m", x + 210, ry + 2, SOFT, false);
            g.drawString(font, cut(FleetOrders.ORDER_NAME[Mth.clamp(sh.getByte("o"), 0, FleetOrders.ORDER_NAME.length - 1)], 96), x + 252, ry + 2, WHITE, false);
            g.drawString(font, FleetOrders.ROE_NAME[Mth.clamp(sh.getByte("r"), 0, 2)], x + w - 86, ry + 2, GREY, false);
            hits.add(new Hit(label, x, ry, w, 13, () -> fleetSel = idx));
        }
        y += rows * 14 + 5;

        // Orders row 1
        int tgt = fleetSel;
        int sx = s.getBlockX(), sz = s.getBlockZ();
        int bw = (w - 10) / 3;
        button(g, "Follow in formation", x, y, bw, 14, true, false, () -> send(ShipOpsNet.FLEET_ORDER, tgt, FleetOrders.FOLLOW, sx, sz, 0, 0));
        button(g, "Patrol this area", x + bw + 5, y, bw, 14, true, false, () -> send(ShipOpsNet.FLEET_ORDER, tgt, FleetOrders.PATROL, sx, sz, 0, 0));
        button(g, "Guard this area", x + (bw + 5) * 2, y, bw, 14, true, false, () -> send(ShipOpsNet.FLEET_ORDER, tgt, FleetOrders.GUARD, sx, sz, 0, 0));
        y += 17;
        // Orders row 2
        button(g, "Move to my pos", x, y, bw, 14, true, false, () -> send(ShipOpsNet.FLEET_ORDER, tgt, FleetOrders.MOVE, sx, sz, 0, 0));
        button(g, "Return to port & repair", x + bw + 5, y, bw, 14, true, false, () -> send(ShipOpsNet.FLEET_ORDER, tgt, FleetOrders.PORT_REPAIR, sx, sz, 0, 0));
        button(g, "Hold position", x + (bw + 5) * 2, y, bw, 14, true, false, () -> send(ShipOpsNet.FLEET_ORDER, tgt, FleetOrders.HOLD, sx, sz, 0, 0));
        y += 18;
        // ROE buttons
        g.drawString(font, "Rules of engagement:", x, y + 3, SOFT, false);
        for (int r = 0; r < 3; r++) {
            int roe = r;
            button(g, FleetOrders.ROE_NAME[r], x + 114 + r * 92, y, 88, 13, true, fl.getByte("roe") == r && tgt < 0, () -> send(ShipOpsNet.FLEET_ROE, tgt < 0 ? -1 : tgt, roe, 0, 0, 0, 0));
        }
    }

    private void sonarTab(GuiGraphics g, FleetShip s, int x, int y, int w, int end) {
        CompoundTag sn = st.getCompound("sonar");
        boolean hasAsw = sn.getBoolean("asw") || s.cls().hasAsw();
        if (!hasAsw) {
            g.fill(x, y + 6, x + w, y + 42, PANEL);
            g.drawString(font, "NO ASW SONAR SUITE INSTALLED", x + 8, y + 14, GOLD, false);
            g.drawString(font, "Fast missile boats carry surface radar only. Deploy a submarine, frigate, destroyer, cruiser, or corvette for ASW.", x + 8, y + 26, SOFT, false);
            return;
        }
        boolean isSub = sn.getBoolean("sub") || s.cls().isSub();
        boolean isSsbn = sn.getBoolean("ssbn") || s.cls().isSsbn();
        boolean act = sn.getBoolean("act");
        int maxDep = Math.max(1, sn.getInt("maxDep"));
        float dep = sn.getFloat("dep");
        float tdep = sn.getFloat("tdep");
        float clear = sn.getFloat("clear");
        float noise = sn.getFloat("noise");
        String noiseLbl = sn.getString("noiseLbl");
        if (noiseLbl.isEmpty()) noiseLbl = "QUIET";
        ListTag con = sn.getList("con", Tag.TAG_COMPOUND);
        int tid = sn.getInt("tgt");
        CompoundTag locked = null;
        for (int i = 0; i < con.size(); i++) {
            CompoundTag c = con.getCompound(i);
            if (c.getInt("id") == tid) { locked = c; break; }
        }

        // ---- Left column: Sonar Waterfall + Own Noise & Depth + Sub Ballast / SSBN
        int lw2 = 212;
        int wfY = y + 20, wfH = 78;
        g.fill(x, y, x + lw2, wfY + wfH + 2, 0xFF041410);
        g.renderOutline(x, y, lw2, wfY + wfH + 2 - y, 0xFF1F5A46);
        g.drawString(font, "SONAR WATERFALL", x + 4, y + 2, 0xFF4CF0A8, false);
        String rngTxt = (act ? "ACT " : "PAS ") + sn.getInt("range") + "m";
        g.drawString(font, rngTxt, x + lw2 - font.width(rngTxt) - 4, y + 2, act ? 0xFFFFB040 : 0xFF7AC8A8, false);

        // Bearing scale ruler 0..360
        for (int b = 0; b <= 360; b += 90) {
            int bx = x + 3 + (lw2 - 6) * b / 360;
            g.fill(bx, y + 18, bx + 1, wfY + wfH, 0x3338A070);
            String lbl = String.format(java.util.Locale.ROOT, "%03d", b % 360);
            int lx = Mth.clamp(bx - font.width(lbl) / 2, x + 2, x + lw2 - font.width(lbl) - 2);
            if (b < 360) g.drawString(font, lbl, lx, y + 11, 0xFF5FA88A, false);
        }
        // Own heading caret on bearing axis
        int ownH = heading(s.getYRot());
        int ohx = x + 3 + (lw2 - 6) * ownH / 360;
        g.fill(ohx - 1, wfY - 2, ohx + 2, wfY + 1, GOLD);

        // Render scrolling sonar waterfall rows
        SonarWaterfall.render(g, x + 3, wfY, lw2 - 6, wfH);

        // Current contact bearing ticks & lock brackets on top of waterfall
        for (int i = 0; i < con.size(); i++) {
            CompoundTag c = con.getCompound(i);
            int cid = c.getInt("id"), brg = Mth.clamp(c.getInt("b"), 0, 359);
            int cx = x + 3 + (lw2 - 6) * brg / 360;
            int col = SIDE[Mth.clamp(c.getByte("s"), 0, 2)];
            g.fill(cx - 1, wfY, cx + 2, wfY + 3, col);
            if (cid == tid) {
                g.fill(cx - 4, wfY, cx - 3, wfY + wfH, 0xAAFFFFFF);
                g.fill(cx + 4, wfY, cx + 5, wfY + wfH, 0xAAFFFFFF);
                g.renderOutline(cx - 5, wfY, 11, 10, WHITE);
            }
            hits.add(new Hit("wf_" + cid, cx - 5, wfY, 11, wfH, () -> { sure = ""; send(ShipOpsNet.OP_SONAR_TARGET, cid); }));
        }

        // Own noise signature & Depth/Thermal Layer panel
        int iy = wfY + wfH + 5;
        g.fill(x, iy, x + lw2, iy + 40, PANEL);
        int nCol = noiseLbl.equals("SILENT") ? 0xFF40F0D0 : noiseLbl.equals("QUIET") ? GREEN : noiseLbl.equals("MODERATE") ? GOLD : RED;
        g.drawString(font, "NOISE: " + noiseLbl, x + 4, iy + 3, nCol, false);
        int barX = x + 116, barW = lw2 - 122;
        g.fill(barX, iy + 4, barX + barW, iy + 10, 0xFF1A222C);
        float nFrac = Mth.clamp(noise / 1.5f, 0.04f, 1.0f);
        g.fill(barX, iy + 4, barX + Math.round(barW * nFrac), iy + 10, nCol);

        String depLine = isSub
                ? String.format(java.util.Locale.ROOT, "Depth %.0fm->%.0fm/%dm  Bed %.0fm", dep, tdep, maxDep, clear)
                : String.format(java.util.Locale.ROOT, "Surface Vessel   Seabed %.0fm", clear);
        g.drawString(font, cut(depLine, lw2 - 8), x + 4, iy + 15, clear < 3.0f ? RED : WHITE, false);
        boolean belowLayer = isSub && dep >= 16.0f;
        String layerTxt = "Layer 16m: " + (belowLayer ? "BELOW (STEALTH)" : "ABOVE") + (act ? " | PING!" : "");
        g.drawString(font, cut(layerTxt, lw2 - 8), x + 4, iy + 27, act ? RED : belowLayer ? 0xFF4CF0D8 : SOFT, false);

        // Submarine Ballast Controls & SSBN Strategic SLBM Control
        int cy = iy + 43;
        if (isSub) {
            int bw = (lw2 - 6) / 4;
            button(g, "Surf 0m", x, cy, bw, 13, true, tdep <= 0.5f, () -> send(ShipOpsNet.OP_SUB_DEPTH, 0, 0, 0, 0, 0, 0));
            button(g, "Peri 6m", x + bw + 2, cy, bw, 13, true, tdep > 2.5f && tdep <= 7.5f, () -> send(ShipOpsNet.OP_SUB_DEPTH, 6, 0, 0, 0, 0, 0));
            button(g, "Pat 20m", x + (bw + 2) * 2, cy, bw, 13, maxDep >= 20, Math.abs(tdep - 20f) < 2f, () -> send(ShipOpsNet.OP_SUB_DEPTH, 20, 0, 0, 0, 0, 0));
            button(g, "Deep " + maxDep + "m", x + (bw + 2) * 3, cy, lw2 - (bw + 2) * 3, 13, true, tdep >= maxDep - 1.5f, () -> send(ShipOpsNet.OP_SUB_DEPTH, maxDep, 0, 0, 0, 0, 0));
            cy += 16;
            colorButton(g, "EMERGENCY BLOW — SURFACE NOW", x, cy, lw2, 14, dep > 0.5f, 0xFF7A1C16, 0xFFA42820, 0xFFFF5A48, WHITE,
                    () -> send(ShipOpsNet.OP_SUB_DEPTH, 0, 1, 0, 0, 0, 0));
            cy += 17;
            if (isSsbn) {
                colorButton(g, "STRATEGIC SLBM LAUNCH CONTROL", x, cy, lw2, 16, true, 0xFF6B1410, 0xFF941E18, GOLD, GOLD,
                        () -> net.indcomplex.strategic.StrategicBridge.openSlbmScreen.accept(s.getId()));
            } else {
                g.drawString(font, cut("Walkable dry rooms below! Radar offline >7m.", lw2), x + 2, cy + 3, GREY, false);
            }
        } else {
            g.fill(x, cy, x + lw2, Math.min(end - 2, cy + 44), PANEL);
            text(g, "ASW ESCORT: Active ping pierces the 16m thermal layer. Drop sonobuoys here or press B in a shipboard helicopter to hunt deep subs.", x + 5, cy + 4, lw2 - 10, 4, GREY);
        }

        // ---- Right column: Active Sonar / Sonobuoy / Torpedo + Contacts Table + Detail Card
        int rx = x + lw2 + 6, rw = w - lw2 - 6;
        int halfBtn = (rw - 4) / 2;
        colorButton(g, act ? "Active Ping: ON" : "Active Ping: OFF", rx, y, halfBtn, 14, true,
                act ? 0xFF1F6E5A : 0xFF2B4163, act ? 0xFF2B8C74 : 0xFF3C5A86, act ? 0xFF4CF0D0 : 0, WHITE,
                () -> send(ShipOpsNet.OP_ACTIVE_SONAR, 0));
        int invB = sn.getInt("invBuoys"), actB = sn.getInt("buoys");
        button(g, "Drop Sonobuoy (" + invB + ")", rx + halfBtn + 4, y, rw - halfBtn - 4, 14, !isSub || dep <= 2.5f, false,
                () -> send(ShipOpsNet.OP_SONOBUOY, 0));

        int torpAmmo = sn.getInt("torpAmmo"), torpAlt = sn.getInt("torpAlt"), torpRng = sn.getInt("torpRng"), torpCd = sn.getInt("torpCd");
        String torpShort = s.cls().isUS() ? (isSub ? "Mk 48" : "Mk 54") : s.cls().isEurope() ? "MU90" : "UGST";
        boolean hasAmmo = torpAmmo > 0 || torpAlt > 0;
        boolean canTorp = locked != null && hasAmmo && torpCd <= 0 && locked.getInt("r") <= torpRng && locked.getInt("r") >= 18;
        boolean tWarn = locked != null && (locked.getByte("s") == 0 || locked.getByte("s") == 1);
        String tKey = "torp:" + tid;
        String torpBtnLbl = locked == null ? "Fire " + torpShort + " (" + torpAmmo + ")"
                : tWarn && sure.equals(tKey) ? "CONFIRM FIRE (" + SIDES[locked.getByte("s")] + ")"
                : "Fire " + torpShort + " (" + torpAmmo + ")";
        colorButton(g, torpBtnLbl, rx, y + 16, rw - 66, 14, canTorp,
                tWarn ? 0xFF6A4E1A : 0xFF2B6E3A, tWarn ? 0xFF8C6824 : 0xFF388E4A, canTorp ? (tWarn ? GOLD : GREEN) : 0, WHITE, () -> {
                    if (tWarn && !sure.equals(tKey)) { sure = tKey; return; }
                    sure = "";
                    send(ShipOpsNet.OP_TORPEDO, 0, tWarn ? 1 : 0, 0, 0, 0, 0);
                });
        g.fill(rx + rw - 63, y + 16, rx + rw, y + 30, PANEL);
        int liveT = sn.getInt("liveTorp");
        g.drawCenteredString(font, liveT > 0 ? "TORP:" + liveT : "Buoys:" + actB, rx + rw - 31, y + 19, liveT > 0 ? 0xFF4CF0D0 : SOFT);

        // Sonar Contacts Table
        int ty = y + 34, detailH = 42, tableEnd = end - detailH - 4;
        int cBrg = rx + 2, cNam = rx + 26, cCls = rx + rw - 104, cRng = rx + rw - 72, cDep = rx + rw - 44, cSig = rx + rw - 22;
        g.drawString(font, "Brg", cBrg, ty, GREY, false);
        g.drawString(font, "Contact", cNam, ty, GREY, false);
        g.drawString(font, "Cls", cCls, ty, GREY, false);
        g.drawString(font, "Rng", cRng, ty, GREY, false);
        g.drawString(font, "Dep", cDep, ty, GREY, false);
        g.drawString(font, "Sig", cSig, ty, GREY, false);
        int rows = Math.max(1, (tableEnd - ty - 11) / 11);
        int n = con.size();
        scroll = Mth.clamp(scroll, 0, Math.max(0, n - rows));
        if (n == 0) g.drawString(font, "Sonar clear — no acoustic contacts.", rx + 3, ty + 14, SOFT, false);
        for (int i = 0; i < rows && i + scroll < n; i++) {
            CompoundTag c = con.getCompound(i + scroll);
            int ry = ty + 10 + i * 11, id = c.getInt("id"), col = SIDE[Mth.clamp(c.getByte("s"), 0, 2)];
            g.fill(rx, ry, rx + rw, ry + 10, id == tid ? 0xFF1F4C3C : mxx >= rx && mxx < rx + rw && myy >= ry && myy < ry + 10 ? 0xFF18302A : PANEL);
            g.drawString(font, String.format(java.util.Locale.ROOT, "%03d", c.getInt("b")), cBrg, ry + 1, WHITE, false);
            String nm = (c.getBoolean("buoy") ? "[B] " : "") + c.getString("n");
            g.drawString(font, cut(nm, cCls - cNam - 3), cNam, ry + 1, col, false);
            String cl = c.getString("cls");
            g.drawString(font, cl.equals("SURFACE") ? "SURF" : cl, cCls, ry + 1, cl.equals("SURFACE") ? SOFT : 0xFF5CF0D0, false);
            g.drawString(font, c.getInt("r") + "m", cRng, ry + 1, WHITE, false);
            g.drawString(font, c.getInt("d") + "m", cDep, ry + 1, c.getInt("d") >= 16 ? 0xFF4CF0D8 : SOFT, false);
            g.drawString(font, c.getInt("sig") + "%", cSig, ry + 1, GREEN, false);
            hits.add(new Hit("son_" + id, rx, ry, rw, 10, () -> { sure = ""; send(ShipOpsNet.OP_SONAR_TARGET, id); }));
        }
        if (n > rows) {
            int bh = Math.max(6, rows * 11 * rows / n);
            int by = ty + 10 + (rows * 11 - bh) * scroll / Math.max(1, n - rows);
            g.fill(rx + rw - 2, by, rx + rw, by + bh, 0xFF4CA888);
        }

        // Selected Contact Detail Readout
        int dy = end - detailH - 1;
        g.fill(rx, dy, rx + rw, dy + detailH, 0xFF0A1A16);
        g.renderOutline(rx, dy, rw, detailH, 0xFF1F5A46);
        if (locked == null) {
            g.drawString(font, "NO SONAR LOCK", rx + 5, dy + 5, SOFT, false);
            g.drawString(font, cut("Click a contact row or waterfall streak to lock.", rw - 10), rx + 5, dy + 17, GREY, false);
            g.drawString(font, cut("Torpedo max range: " + torpRng + "m  (uses Cannon Shells)", rw - 10), rx + 5, dy + 28, GREY, false);
        } else {
            int col = SIDE[Mth.clamp(locked.getByte("s"), 0, 2)];
            String hdr = locked.getString("cls") + " | " + locked.getString("n");
            g.drawString(font, cut(hdr, rw - 10), rx + 5, dy + 4, col, false);
            String l2 = String.format(java.util.Locale.ROOT, "Brg %03d°  Rng %dm  Dep %dm  Sig %d%%",
                    locked.getInt("b"), locked.getInt("r"), locked.getInt("d"), locked.getInt("sig"));
            g.drawString(font, cut(l2, rw - 10), rx + 5, dy + 16, WHITE, false);
            String src = locked.getBoolean("buoy") ? "SONOBUOY RELAY" : "HULL/TOWED SONAR";
            String status = torpCd > 0 ? "Reloading " + (torpCd / 20 + 1) + "s"
                    : !hasAmmo ? "NO TORPEDO AMMO"
                    : locked.getInt("r") > torpRng ? "Out of range (" + torpRng + "m)"
                    : "IN RANGE — READY";
            g.drawString(font, cut(src + " | " + status, rw - 10), rx + 5, dy + 28, locked.getInt("r") <= torpRng && hasAmmo ? GREEN : GOLD, false);
        }
    }

    /** Scrolling bearing-vs-time phosphor waterfall buffer for the Sonar tab. */
    private static final class SonarWaterfall {
        private static final int BINS = 72, ROWS = 39;
        private static final float[][] energy = new float[ROWS][BINS];
        private static final byte[][] kind = new byte[ROWS][BINS];
        private static int head, seed = 1337;

        static void push(CompoundTag sn) {
            head = (head + ROWS - 1) % ROWS;
            float[] row = energy[head];
            byte[] krow = kind[head];
            for (int b = 0; b < BINS; b++) {
                seed = seed * 1664525 + 1013904223;
                float n = ((seed >>> 24) & 255) / 255f;
                row[b] = n * 0.14f;
                krow[b] = 0;
            }
            if (sn == null || sn.isEmpty()) return;
            ListTag con = sn.getList("con", Tag.TAG_COMPOUND);
            for (int i = 0; i < con.size(); i++) {
                CompoundTag c = con.getCompound(i);
                int brg = Math.floorMod(c.getInt("b"), 360);
                int bin = (brg * BINS / 360) % BINS;
                float sig = Mth.clamp(c.getInt("sig") / 100f, 0.2f, 1.0f);
                byte k = c.getBoolean("buoy") && c.getByte("s") != 2 ? (byte) 4 : (byte) (c.getByte("s") + 1);
                for (int off = -1; off <= 1; off++) {
                    int idx = (bin + off + BINS) % BINS;
                    float val = off == 0 ? sig : sig * 0.45f;
                    if (val > row[idx]) { row[idx] = val; krow[idx] = k; }
                }
            }
        }

        static void render(GuiGraphics g, int x, int y, int w, int h) {
            int rowH = Math.max(1, h / ROWS);
            for (int r = 0; r < ROWS; r++) {
                int idx = (head + r) % ROWS;
                int ry = y + r * rowH;
                if (ry >= y + h) break;
                float fade = 1.0f - (r / (float) ROWS) * 0.55f;
                for (int b = 0; b < BINS; b++) {
                    float v = energy[idx][b] * fade;
                    if (v < 0.04f) continue;
                    int x0 = x + b * w / BINS, x1 = x + (b + 1) * w / BINS;
                    if (x1 <= x0) x1 = x0 + 1;
                    int col = colorOf(kind[idx][b], v);
                    g.fill(x0, ry, x1, Math.min(y + h, ry + rowH), col);
                }
            }
        }

        private static int colorOf(byte k, float v) {
            int a = Mth.clamp((int) (v * 255), 24, 255);
            return switch (k) {
                case 3 -> (a << 24) | 0xFF5A38;   // Hostile bright orange-red streak
                case 2 -> (a << 24) | 0xE8D858;   // Neutral yellow-green
                case 1 -> (a << 24) | 0x48B8FF;
                case 4 -> (a << 24) | 0x38F8D8;   // Buoy relay cyan
                default -> ((a / 2) << 24) | 0x1E8058; // Ambient ocean floor phosphor green
            };
        }
    }

    /** Sea map around the ship: nations_map.png world chart underlay + live loaded-chunk detail on top. */
    static final class Chart {
        private static final ResourceLocation WORLD_MAP = ResourceLocation.fromNamespaceAndPath("indcomplex", "textures/gui/nations_map.png");
        private static final int PICTURE = 1536, HALF = -net.indcomplex.map.NationMap.ORG;
        private static final int N = 200;
        private static NativeImage img; private static DynamicTexture tex; private static ResourceLocation id;
        private static int row, scale; private static double ox, oz, nx, nz; private static int shown;
        static void tick(FleetShip s, int sc) {
            Minecraft mc = Minecraft.getInstance(); if (mc.level == null || s == null) return;
            if (img == null) { img = new NativeImage(N, N, true); tex = new DynamicTexture(img); id = mc.getTextureManager().register("indcomplex_sea_chart", tex); img.fillRect(0, 0, N, N, 0); }
            if (sc != scale) { scale = sc; row = 0; shown = 0; img.fillRect(0, 0, N, N, 0); }
            if (row == 0) { nx = s.getX(); nz = s.getZ(); }
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int k = 0; k < 20 && row < N; k++, row++) for (int i = 0; i < N; i++) {
                int x = Mth.floor(nx + (i - N / 2) * sc), z = Mth.floor(nz + (row - N / 2) * sc), c = 0;
                if (mc.level.getChunkSource().getChunk(x >> 4, z >> 4, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false) != null) {
                    int y = mc.level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1; var b = mc.level.getBlockState(p.set(x, y, z));
                    if (!b.getFluidState().isEmpty()) { int d = 0; while (d < 12 && !mc.level.getFluidState(p.move(0, -1, 0)).isEmpty()) d++; c = d < 5 ? 0xFFB0905A : d < 9 ? 0xFF9A6A34 : 0xFF6E4220; }   // ABGR
                    else { MapColor m = b.getMapColor(mc.level, p); c = m == MapColor.NONE ? 0xFF406040 : m.calculateRGBColor(MapColor.Brightness.NORMAL); }
                }
                img.setPixelRGBA(i, row, c);
            }
            if (row >= N) { row = 0; ox = nx; oz = nz; shown = sc; tex.upload(); }
        }
        static void draw(GuiGraphics g, FleetShip s, int sc, int cx, int cy, int x, int y, int w, int h) {
            g.enableScissor(x, y, x + w, y + h);
            float px = (float) ((2.0 * HALF / PICTURE) / sc);
            g.pose().pushPose();
            g.pose().translate(cx - (float) ((s.getX() + HALF) / sc), cy - (float) ((s.getZ() + HALF) / sc), 0);
            g.pose().scale(px, px, 1f);
            g.blit(WORLD_MAP, 0, 0, 0, 0, PICTURE, PICTURE, PICTURE, PICTURE);
            g.pose().popPose();
            if (id != null && shown == sc) g.blit(id, cx - N / 2 + (int) ((ox - s.getX()) / sc), cy - N / 2 + (int) ((oz - s.getZ()) / sc), 0, 0, N, N, N, N);
            for (int i = -4; i <= 4; i++) { g.fill(cx + i * 40, y, cx + i * 40 + 1, y + h, 0x22FFFFFF); g.fill(x, cy + i * 40, x + w, cy + i * 40 + 1, 0x22FFFFFF); }
            g.disableScissor();
        }
    }
}
