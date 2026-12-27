/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.ship;

import net.indcomplex.client.news.TabletApps;
import net.indcomplex.economy.Money;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Shipping: pick a load on the left, pick how it travels on the right (price, time, what you net, greyed-out ones say why), confirm. */
public class ShipScreen extends net.indcomplex.client.news.FitScreen {
    private final net.indcomplex.client.news.Scroll jobList = new net.indcomplex.client.news.Scroll(), optList = new net.indcomplex.client.news.Scroll(), road = new net.indcomplex.client.news.Scroll();
    private static final int TEXT = 0xFFE6EAF0, DIM = 0xFF8794A8, GREEN = 0xFF4ADE80, RED = 0xFFF87171, AMBER = 0xFFFBBF24,
            BTN = 0xFF2C3A4E, BTN_HI = 0xFF3D5270, GO = 0xFF1E7B4C, GO_HI = 0xFF27A064, CARD = 0xFF141B27, CARD_SEL = 0xFF22324A;
    private record Zone(int x, int y, int w, int h, Runnable r) {}

    private final boolean viaTablet;
    private final List<Zone> zones = new ArrayList<>();
    private CompoundTag st = new CompoundTag();
    private String selKey = "", selOpt = "", msg = "";
    private boolean msgOk = true;
    private long recv = System.currentTimeMillis(), msgAt;
    private int live;
    private int px, py, pw, ph;

    public ShipScreen(boolean viaTablet) { super(Component.literal("Shipping")); this.viaTablet = viaTablet; }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    private static CompoundTag bestInsured(CompoundTag job) {
        if (job == null || !job.getBoolean("can")) return null;
        CompoundTag best = null;
        for (Tag t : job.getList("opts", Tag.TAG_COMPOUND)) {
            CompoundTag o = (CompoundTag) t;
            String k = o.getString("k");
            if (!o.getBoolean("ok") || k.equals("self") || k.equals("truck_u")) continue;
            if (best == null || o.getLong("fee") < best.getLong("fee")
                    || o.getLong("fee") == best.getLong("fee") && o.getInt("secs") < best.getInt("secs")) {
                best = o;
            }
        }
        return best;
    }

    private void autoSelect(CompoundTag job) {
        CompoundTag best = bestInsured(job);
        if (best == null && job != null && job.getBoolean("can")) {
            for (Tag t : job.getList("opts", Tag.TAG_COMPOUND)) {
                CompoundTag o = (CompoundTag) t;
                if (!o.getBoolean("ok")) continue;
                if (best == null || o.getLong("fee") < best.getLong("fee")) best = o;
            }
        }
        selOpt = best == null ? "" : best.getString("k");
    }

    public void apply(CompoundTag t) {
        st = t; recv = System.currentTimeMillis();
        if (!t.getString("msg").isEmpty()) { msg = t.getString("msg"); msgOk = t.getBoolean("ok"); msgAt = recv; selOpt = ""; }
        ListTag jobs = t.getList("jobs", Tag.TAG_COMPOUND);
        CompoundTag selJob = null;
        for (Tag x : jobs) {
            CompoundTag j = (CompoundTag) x;
            if (j.getString("key").equals(selKey)) { selJob = j; break; }
        }
        if (selJob == null) {
            selJob = jobs.isEmpty() ? null : jobs.getCompound(0);
            selKey = selJob == null ? "" : selJob.getString("key");
            autoSelect(selJob);
        } else {
            boolean optValid = false;
            if (!selOpt.isEmpty() && selJob.getBoolean("can")) {
                for (Tag x : selJob.getList("opts", Tag.TAG_COMPOUND)) {
                    CompoundTag o = (CompoundTag) x;
                    if (o.getString("k").equals(selOpt) && o.getBoolean("ok")) { optValid = true; break; }
                }
            }
            if (!optValid) autoSelect(selJob);
        }
    }

    @Override public void tick() { if (++live > 100) { live = 0; ShipClient.send("refresh", new CompoundTag()); } }

    @Override public boolean keyPressed(int key, int sc, int mod) {
        if (key == 256 && viaTablet) { TabletApps.home(); return true; }
        return super.keyPressed(key, sc, mod);
    }

    @Override protected boolean click(double mx, double my, int button) {
        for (int i = zones.size() - 1; i >= 0; i--) { Zone z = zones.get(i); if (mx >= z.x && mx < z.x + z.w && my >= z.y && my < z.y + z.h) { z.r.run(); return true; } }
        return super.click(mx, my, button);
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        (my >= py + ph - 80 ? road : mx < px + 170 ? jobList : optList).wheel(dy, 1);
        return true;
    }
    private boolean in(int mx, int my, int x, int y, int w, int h) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    private void txt(GuiGraphics g, String s, int x, int y, int c) { g.drawString(font, s, x, y, c, false); }
    private void txtR(GuiGraphics g, String s, int xr, int y, int c) { g.drawString(font, s, xr - font.width(s), y, c, false); }
    private String clip(String s, int w) { return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - font.width("...")) + "..."; }
    private void button(GuiGraphics g, int mx, int my, int x, int y, int w, int h, String label, boolean go, boolean enabled, Runnable r) {
        boolean hov = enabled && in(mx, my, x, y, w, h);
        int c = !enabled ? 0xFF1B222E : go ? (hov ? GO_HI : GO) : (hov ? BTN_HI : BTN);
        g.fill(x, y, x + w, y + h, c);
        g.fill(x, y, x + w, y + 1, 0x22FFFFFF);
        g.drawString(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2, enabled ? TEXT : 0xFF566176, false);
        if (enabled) zones.add(new Zone(x, y, w, h, r));
    }
    private static String mins(long secs) { return secs >= 90 ? (secs + 30) / 60 + " min" : secs + " s"; }

    @Override
    protected void draw(GuiGraphics g, int mx, int my, float pt) {
        zones.clear();
        fit(400, 232);
        g.fill(0, 0, width, height, 0xAA000000);
        pw = Math.min(width - 14, 480); ph = Math.min(height - 14, 262);
        px = (width - pw) / 2; py = (height - ph) / 2;
        g.fill(px - 5, py - 5, px + pw + 5, py + ph + 5, 0xFF2B3446);
        g.fill(px - 4, py - 4, px + pw + 4, py + ph + 4, 0xFF080A0E);
        g.fill(px, py, px + pw, py + ph, 0xFF0F141D);
        // top bar
        g.fill(px, py, px + pw, py + 14, 0xFF0C1016);
        txt(g, "Shipping", px + 6, py + 3, AMBER);
        txtR(g, "Balance " + Money.fmt(st.getLong("bal")), px + pw - (viaTablet ? 52 : 8), py + 3, TEXT);
        if (viaTablet) button(g, mx, my, px + pw - 46, py + 1, 44, 12, "Home", false, true, TabletApps::home);

        ListTag jobs = st.getList("jobs", Tag.TAG_COMPOUND);
        int lx = px + 6, lw = 160, top = py + 20;
        txt(g, "What to ship", lx, top, DIM);
        CompoundTag sel = null;
        int y = top + 11;
        int split = py + ph - 80, cards = (split - 3 - y) / 29;
        for (Tag x : jobs) if (((CompoundTag) x).getString("key").equals(selKey)) sel = (CompoundTag) x;
        jobList.set(jobs.size(), cards);
        jobList.bar(g, lx + lw + 1, y, cards * 29 - 3);
        String full = "";   // a cut-off reason, shown whole under the mouse
        for (int i = jobList.off; i < jobs.size() && i < jobList.off + cards; i++) {
            CompoundTag j = jobs.getCompound(i);
            boolean isSel = j.getString("key").equals(selKey);
            g.fill(lx, y, lx + lw, y + 26, isSel ? CARD_SEL : CARD);
            g.fill(lx, y, lx + 2, y + 26, j.getInt("kind") == 1 ? AMBER : 0xFF60A5FA);
            txt(g, clip(j.getString("title"), lw - 8), lx + 5, y + 3, TEXT);
            String jSub = j.getString("sub");
            txt(g, clip(jSub, lw - 8), lx + 5, y + 14, j.getBoolean("can") ? DIM : RED);
            if (in(mx, my, lx, y, lw, 26) && font.width(jSub) > lw - 8) full = jSub;
            String k = j.getString("key");
            zones.add(new Zone(lx, y, lw, 26, () -> { selKey = k; autoSelect(j); }));
            y += 29;
        }
        if (jobs.isEmpty()) {
            int hy = top + 12;
            for (String l : new String[]{"Nothing waiting.", "", "Big shop orders (4+ stacks)", "wait here after you pay.", "", "Contracts you won show up", "here once you hold the goods.", "", "Tip: sneak + click a", "Shipping Crate for auto-ship."}) { txt(g, l, lx, hy, DIM); hy += 10; }
        }

        // options
        int rx = px + 172, rw = pw - 178;
        txt(g, "Travel by", rx, top, DIM);
        txt(g, "Fee", rx + rw - 130, top, DIM); txt(g, "Time", rx + rw - 88, top, DIM); txt(g, sel != null && sel.getInt("kind") == 1 ? "You net" : "You pay", rx + rw - 42, top, DIM);
        CompoundTag selO = null;
        if (sel != null) {
            int oy = top + 11;
            String crateInfo = remoteInfo(sel);
            if (!crateInfo.isEmpty()) {
                boolean hasBlocker = !sel.getBoolean("can") || !sel.getString("blocker").isEmpty() || !sel.getString("why").isEmpty();
                int infoCol = hasBlocker ? RED : 0xFF7DD3A0;
                txt(g, clip(crateInfo, rw - 6), rx + 2, oy, infoCol);
                if (in(mx, my, rx, oy, rw, 10) && font.width(crateInfo) > rw - 6) full = crateInfo;
                oy += 11;
            }
            ListTag opts = sel.getList("opts", Tag.TAG_COMPOUND);
            int lines = Math.max(1, (split - 3 - oy) / 21);
            for (Tag x : opts) if (((CompoundTag) x).getString("k").equals(selOpt)) selO = (CompoundTag) x;
            optList.set(opts.size(), lines);
            optList.bar(g, rx + rw + 1, oy, lines * 21 - 1);
            for (int i = optList.off; i < opts.size() && i < optList.off + lines; i++) {
                CompoundTag o = opts.getCompound(i);
                boolean ok = o.getBoolean("ok") && sel.getBoolean("can");
                boolean isSel = o.getString("k").equals(selOpt);
                boolean hov = ok && in(mx, my, rx, oy, rw, 20);
                g.fill(rx, oy, rx + rw, oy + 20, isSel ? 0xFF1E4D36 : hov ? 0xFF1B2638 : CARD);
                txt(g, o.getString("label"), rx + 5, oy + 1, ok ? TEXT : 0xFF566176);
                boolean fine = o.getBoolean("ok");
                String bon = o.getLong("bonusAmt") > 0 ? "  bonus +" + Money.fmt(o.getLong("bonusAmt")) : "";
                String sub = !fine ? o.getString("why") : !sel.getBoolean("can") ? "get the goods first" : o.getString("note") + bon;
                txt(g, clip(sub, fine ? rw - 130 : rw - 10), rx + 5, oy + 10, !fine ? RED : ok ? DIM : 0xFF566176);
                if (in(mx, my, rx, oy, rw, 20) && font.width(sub) > (fine ? rw - 130 : rw - 10)) full = sub;
                if (fine) {
                    boolean contract = sel.getInt("kind") == 1;
                    boolean self = o.getString("k").equals("self");
                    int fc = ok ? TEXT : 0xFF566176;
                    txtR(g, o.getLong("fee") == 0 ? "free" : Money.fmt(o.getLong("fee")), rx + rw - 92, oy + 6, fc);
                    txtR(g, mins(Math.max(1, o.getInt("secs"))), rx + rw - 52, oy + 6, fc);
                    long net = self ? sel.getLong("pay") : o.getLong("net");
                    String t = contract ? Money.fmt(net) : self ? "free" : Money.fmt(-net);
                    txtR(g, t, rx + rw - 3, oy + 6, !ok ? 0xFF566176 : contract ? (net > 0 ? GREEN : RED) : TEXT);
                }
                String k = o.getString("k");
                if (ok) zones.add(new Zone(rx, oy, rw, 20, () -> selOpt = k));
                oy += 21;
            }
        }

        // in transit
        int ty = split + 2;
        g.fill(px + 4, ty - 3, px + pw - 4, ty - 2, 0xFF222B3A);
        txt(g, "In transit", lx, ty, DIM);
        ListTag tr = st.getList("transit", Tag.TAG_COMPOUND);
        long el = (System.currentTimeMillis() - recv) / 1000;
        int room = (py + ph - 46 - ty - 11) / 10;
        road.set(tr.size(), room);
        road.bar(g, px + pw - 4, ty + 11, room * 10 - 2);
        for (int n = 0; n < room && road.off + n < tr.size(); n++) {
            CompoundTag t = tr.getCompound(road.off + n);
            long left = Math.max(0, t.getLong("left") - el);
            String eta = t.getInt("stage") == 2 ? "arrived: " + t.getString("dest") : t.getInt("stage") == 3 ? t.getString("dest") : left > 0 ? "arrives in " + mins(left) + " (" + t.getString("dest") + ")" : "arriving...";
            String rt = t.getString("route");
            txt(g, clip(t.getString("method") + ": " + t.getString("title") + (rt.isEmpty() ? "" : "  (" + rt + ")") + "  |  " + eta, pw - 12), lx, ty + 11 + n * 10, t.getInt("stage") == 2 ? AMBER : TEXT);
        }
        if (tr.isEmpty()) txt(g, "Nothing on the road. Ordering? Pick a method above.", lx, ty + 11, 0xFF566176);

        // footer: the default way, then ship one or all
        int fy = py + ph - 17, dy = py + ph - 33;
        String auto = st.getString("auto");
        String[][] ways = {{"", "Ask me"}, {"truck", "Truck"}, {"train", "Train"}, {"heli", "Heli"}, {"drone", "Drone"}, {"ship", "Ship"}, {"self", "Self"}};
        txt(g, "Big orders:", px + 6, dy + 3, DIM);
        int bx = px + 66;
        String an = auto.equals("truck_u") ? "Truck (uninsured)" : "";
        for (String[] w : ways) {
            boolean current = auto.equals(w[0]) || w[0].equals("truck") && auto.equals("truck_u");
            if (current && an.isEmpty()) an = w[1];
            int width = font.width(w[1]) + 10;
            button(g, mx, my, bx, dy, width, 14, w[1], current, true, () -> {
                CompoundTag a = new CompoundTag(); a.putString("m", w[0]);
                ShipClient.send("auto", a);
            });
            bx += width + 3;
        }
        boolean can = sel != null && selO != null && sel.getBoolean("can");
        final CompoundTag fSel = sel;
        button(g, mx, my, px + pw - 156, fy, 150, 14, can ? "Ship it: " + clip(selO.getString("label"), 100) : "Pick a method", true, can, () -> {
            CompoundTag a = new CompoundTag(); a.putString("key", fSel.getString("key")); a.putString("opt", selOpt);
            ShipClient.send("send", a);
        });
        // what "ship all" would send now, at the fees listed above; the server checks every order again
        int goes = 0;
        long total = 0;
        // two contracts for the same goods may not both have enough: then the count is the most that can go
        java.util.Set<String> items = new java.util.HashSet<>();
        String most = "";
        List<String[]> cheapBatch = new ArrayList<>();
        for (Tag x : jobs) {
            CompoundTag j = (CompoundTag) x;
            if (!j.getBoolean("can") || j.getBoolean("others")) continue;
            if (j.contains("item") && !items.add(j.getString("item"))) most = "up to ";
            if (!auto.isEmpty()) {
                for (Tag y2 : j.getList("opts", Tag.TAG_COMPOUND)) {
                    CompoundTag o = (CompoundTag) y2;
                    if (o.getString("k").equals(auto) && o.getBoolean("ok")) { goes++; total += o.getLong("fee"); }
                }
            } else {
                CompoundTag best = bestInsured(j);
                if (best != null) {
                    goes++;
                    total += best.getLong("fee");
                    cheapBatch.add(new String[]{j.getString("key"), best.getString("k")});
                }
            }
        }
        String all = auto.isEmpty()
                ? (goes == 0 ? "Ship all: nothing ready" : "Ship " + (most.isEmpty() ? "all " : most) + goes + " (cheapest insured), " + (total == 0 ? "free" : most + Money.fmt(total)))
                : (goes == 0 ? "Ship all: none can go by " + an : "Ship " + (most.isEmpty() ? "all " : most) + goes + " by " + an + ", " + (total == 0 ? "free" : most + Money.fmt(total)));
        button(g, mx, my, px + 6, fy, pw - 168, 14, clip(all, pw - 174), false, goes > 0, () -> {
            if (!auto.isEmpty()) {
                ShipClient.send("all", new CompoundTag());
            } else {
                for (String[] pair : cheapBatch) {
                    CompoundTag a = new CompoundTag();
                    a.putString("key", pair[0]);
                    a.putString("opt", pair[1]);
                    ShipClient.send("send", a);
                }
            }
        });
        int my2 = py + ph - 45;
        if (!msg.isEmpty() && System.currentTimeMillis() - msgAt < 9000) txt(g, clip(msg, pw - 12), px + 6, my2, msgOk ? GREEN : RED);
        else if (!st.getBoolean("pad") && jobs.isEmpty()) txt(g, "No helipad yet: get a Helipad Kit, or own a factory.", px + 6, my2, 0xFF566176);
        else if (!auto.isEmpty()) txt(g, clip("Big orders are booked and charged by " + an + " without asking.", pw - 12), px + 6, my2, AMBER);
        if (!full.isEmpty()) g.renderTooltip(font, font.split(net.minecraft.network.chat.Component.literal(full), 200), mx, my);
    }

    /** Formats any remote crate location, status, or blocker info attached to a job snapshot. */
    private static String remoteInfo(CompoundTag sel) {
        List<String> parts = new ArrayList<>();
        String crate = sel.getString("crate");
        if (!crate.isEmpty()) parts.add(crate);
        String loc = sel.getString("loc");
        if (!loc.isEmpty() && !crate.contains(loc)) parts.add(loc);
        String status = sel.getString("status");
        if (!status.isEmpty()) parts.add(status);
        String blocker = sel.getString("blocker");
        if (!blocker.isEmpty()) parts.add(blocker);
        String why = sel.getString("why");
        if (!why.isEmpty() && !why.equals(blocker)) parts.add(why);
        if (!parts.isEmpty()) return String.join("  |  ", parts);
        String sub = sel.getString("sub");
        return sub.contains("|") || sub.toLowerCase(java.util.Locale.ROOT).contains("crate") ? sub : "";
    }
}
