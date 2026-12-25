/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.economy;

import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Money;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

final class CustomersView {
    private CustomersView() {}

    private static final int TEXT = 0xFFE6EAF0, DIM = 0xFF8794A8, AMBER = 0xFFFBBF24, GREEN = 0xFF4ADE80, RED = 0xFFF87171, CYAN = 0xFF22D3EE,
            CARD = 0xFF1B222D, SEL = 0xFF263550, BACK = 0xFF10151C, BAR = 0xFF0B0E13, BLUE = 0xFF60A5FA;

    static boolean open;
    private static String sel = "";
    private static int dropCid = -1;   // "Drop" was pressed once for this order

    static List<CompoundTag> customers(CompoundTag st) {
        List<CompoundTag> out = new ArrayList<>();
        for (Tag t : st.getCompound("clients").getList("list", Tag.TAG_COMPOUND)) out.add((CompoundTag) t);
        return out;
    }

    /** The button under the contract list; its text says how many offers wait. */
    static String buttonLabel(CompoundTag st) {
        int n = 0;
        for (CompoundTag c : customers(st)) if (c.contains("offer")) n++;
        return n == 0 ? "Customers: direct orders >" : "Customers: " + n + (n == 1 ? " offer" : " offers") + " >";
    }

    static String time(long ticks) {
        long min = Math.max(0, ticks) / 1200;
        if (min >= 60) return min / 60 + "h " + (min % 60 < 10 ? "0" : "") + min % 60 + "m";
        return min > 0 ? min + "m" : Math.max(0, ticks) / 20 + "s";
    }

    static void draw(EconScreen es, GuiGraphics g, int mx, int my, int x, int y, int w, int h) {
        List<CompoundTag> list = customers(es.st);
        CompoundTag top = es.st.getCompound("clients");
        int lw = 128;
        es.button(g, mx, my, x, y, lw, 14, "< Contracts", false, true, () -> open = false);
        es.txt(g, es.clip("Direct orders " + top.getInt("running") + "/" + top.getInt("limit"), lw), x, y + 17, TEXT);
        es.txt(g, es.clip("Trading as " + top.getString("as"), lw), x, y + 27, DIM);

        CompoundTag c = null;
        for (CompoundTag k : list) if (k.getString("id").equals(sel)) c = k;
        if (c == null) {   // start on a company with an offer
            for (CompoundTag k : list) if (c == null && k.contains("offer")) c = k;
            if (c == null && !list.isEmpty()) c = list.get(0);
            if (c != null) sel = c.getString("id");
        }

        int ly = y + 38, lh = h - 38, rowH = 22, vis = Math.max(1, lh / rowH);
        es.listArea(x, ly, lw, lh, "custl");
        int off = es.scrollOf("custl", list.size(), vis);
        g.fill(x, ly, x + lw, ly + lh, BACK);
        for (int i = 0; i < vis && i + off < list.size(); i++) {
            CompoundTag k = list.get(i + off);
            int ry = ly + i * rowH;
            String id = k.getString("id");
            boolean on = id.equals(sel);
            g.fill(x, ry, x + lw - 4, ry + rowH - 1, on ? SEL : es.in(mx, my, x, ry, lw - 4, rowH) ? 0xFF1D2733 : CARD);
            if (on) g.fill(x, ry, x + 2, ry + rowH - 1, AMBER);
            es.txt(g, es.clip(k.getString("name"), lw - 10), x + 5, ry + 2, TEXT);
            es.txt(g, k.getString("levelName"), x + 5, ry + 12, k.getInt("level") > 0 ? GREEN : DIM);
            bar(g, x + 60, ry + 14, 28, 3, progress(k), BLUE);
            if (k.contains("offer")) {
                g.fill(x + lw - 36, ry + 11, x + lw - 6, ry + 20, AMBER);
                es.txtC(g, "NEW", x + lw - 21, ry + 12, 0xFF0B0E13);
            }
            es.zone(x, ry, lw - 4, rowH, () -> { sel = id; dropCid = -1; es.scrollReset("cust"); });
        }
        es.scrollbar(g, x + lw - 3, ly, lh, list.size(), vis, off);
        if (c == null) return;
        detail(es, g, mx, my, c, top, x + lw + 8, y, w - lw - 8, h);
    }

    /** How far to the next level, 0..1. */
    private static double progress(CompoundTag k) {
        int next = k.getInt("next"), from = k.getInt("from");
        return next <= 0 ? 1 : (k.getInt("trust") - from) / (double) Math.max(1, next - from);
    }

    private static void bar(GuiGraphics g, int x, int y, int w, int h, double part, int color) {
        g.fill(x, y, x + w, y + h, BAR);
        g.fill(x, y, x + (int) (w * Math.max(0, Math.min(1, part))), y + h, color);
    }

    private static int para(EconScreen es, GuiGraphics g, String s, int x, int y, int w, int color) {
        for (String part : es.wrap(s, w, 4)) { es.txt(g, part, x, y, color); y += 10; }
        return y;
    }

    private static void detail(EconScreen es, GuiGraphics g, int mx, int my, CompoundTag c, CompoundTag top, int rx, int y, int rw, int h) {
        int cw = rw - 6, off = es.scroll("cust"), ly = y - off;
        es.listArea(rx, y, rw, h, "cust");
        es.scissorOn(g, rx, y, rw, h);

        String bonus = "+" + c.getInt("bonus") + "% pay";
        es.txt(g, es.clip(c.getString("name"), cw - 60), rx, ly, AMBER);
        if (c.getInt("bonus") > 0) es.txtR(g, bonus, rx + cw, ly, GREEN);
        ly += 10;
        es.txt(g, es.clip("Buys " + c.getString("buys"), cw), rx, ly, DIM);
        ly += 11;
        es.txt(g, "Trust: " + c.getString("levelName"), rx, ly, TEXT);
        es.txtR(g, c.getInt("next") > 0 ? c.getInt("trust") + " / " + c.getInt("next") : "top level", rx + cw, ly, DIM);
        ly += 10;
        bar(g, rx, ly, cw, 4, progress(c), BLUE);
        ly += 8;

        if (c.contains("offer")) ly = offer(es, g, mx, my, c, top, rx, ly, cw);
        else {
            boolean busy = false;
            for (Tag t : top.getList("orders", Tag.TAG_COMPOUND)) {
                CompoundTag r = (CompoundTag) t;
                if (r.getString("customer").equals(c.getString("id")) && r.getBoolean("direct")) busy = true;
            }
            String why = c.getInt("level") == 0 ? "No direct orders yet. They start at Known: two deliveries to this company."
                    : busy ? "One direct order at a time with them. The next comes after it."
                    : c.getLong("offerIn") > 0 ? "Next direct order in " + time(c.getLong("offerIn")) + "." : "No order for you right now.";
            ly = para(es, g, why, rx, ly, cw, DIM) + 2;
        }

        for (Tag t : top.getList("orders", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) t;
            if (r.getString("customer").equals(c.getString("id"))) ly = running(es, g, mx, my, r, rx, ly, cw);
        }

        int board = c.getInt("open");
        if (board > 0) {
            es.txt(g, board + (board == 1 ? " open order" : " open orders") + " to bid on", rx, ly + 3, TEXT);
            es.button(g, mx, my, rx + cw - 50, ly, 50, 14, "Show", false, true, () -> {
                open = false; ContractView.section = "electronics"; ContractView.filter = "open"; ContractView.canOnly = false; es.conChanged();
            });
            ly += 18;
        }
        if (!c.getString("gain").isEmpty()) ly = para(es, g, c.getString("gain"), rx, ly, cw, 0xFF5E6B80);

        g.disableScissor();
        es.scissorOff();
        int total = ly + 2 - (y - off);
        int now = es.scrollOf("cust", total, h);
        es.scrollbar(g, rx + rw - 3, y, h, total, h, now);
    }

    private static int offer(EconScreen es, GuiGraphics g, int mx, int my, CompoundTag c, CompoundTag top, int rx, int ly, int cw) {
        CompoundTag o = c.getCompound("offer");
        String id = o.getString("item"), customer = c.getString("id");
        int rounds = o.getInt("rounds");
        String need = o.getString("need");
        boolean full = top.getInt("running") >= top.getInt("limit");
        long price = o.getLong("price"), own = o.getLong("ownPrice");
        String why = !need.isEmpty() ? need + "." : full ? "You already run " + top.getInt("limit") + " direct orders. Finish one first." : "";
        g.fill(rx, ly, rx + cw, ly + 56, CARD);
        g.fill(rx, ly, rx + 2, ly + 56, AMBER);
        g.renderItem(es.stack(id), rx + 5, ly + 2);
        es.txt(g, es.clip(o.getInt("qty") + "x " + es.name(id), cw - 28), rx + 25, ly + 2, TEXT);
        es.txt(g, es.clip(rounds > 1 ? "Standing deal: " + rounds + " deliveries" : "Direct order, no bidding", cw - 28), rx + 25, ly + 12, rounds > 1 ? CYAN : DIM);
        g.pose().pushPose();
        g.pose().translate(rx + 6, ly + 23, 0);
        g.pose().scale(1.5f, 1.5f, 1f);
        es.txt(g, Money.fmt(price), 0, 0, GREEN);
        g.pose().popPose();
        es.button(g, mx, my, rx + cw - 66, ly + 22, 62, 16, "Accept", true, why.isEmpty(), () -> es.act("client_accept", t -> t.putString("customer", customer)));
        if (own > price) es.txt(g, es.clip("With your own chips " + Money.fmt(own), cw - 10), rx + 6, ly + 36, CYAN);
        es.txt(g, es.clip((rounds > 1 ? "Each: " : "Deliver in ") + time(o.getLong("time")) + ". Offer ends " + time(o.getLong("expiresIn")), cw - 10), rx + 6, ly + 46, DIM);
        ly += 59;
        if (!why.isEmpty()) ly = para(es, g, why, rx, ly, cw, RED) + 2;
        if (rounds > 1) ly = para(es, g, "Same price every time, +" + (rounds >= 8 ? 10 : 6) + "% on all of it after the last.", rx, ly, cw, DIM) + 2;
        return ly;
    }

    private static int running(EconScreen es, GuiGraphics g, int mx, int my, CompoundTag r, int rx, int ly, int cw) {
        int cid = r.getInt("cid"), qty = r.getInt("qty"), have = r.getInt("have"), state = r.getInt("state");
        String id = r.getString("item");
        boolean mine = r.getBoolean("mine"), direct = r.getBoolean("direct"), loaded = state == ContractBoard.S_LOADED;
        g.fill(rx, ly, rx + cw, ly + 50, CARD);
        g.fill(rx, ly, rx + 2, ly + 50, GREEN);
        String money = Money.fmt(r.getLong("pay"));
        es.txt(g, es.clip("#" + cid + " " + qty + "x " + es.name(id), cw - es.width(money) - 14), rx + 6, ly + 3, TEXT);
        es.txtR(g, money, rx + cw - 4, ly + 3, GREEN);
        String round = r.getInt("rounds") > 1 ? "Delivery " + r.getInt("round") + " of " + r.getInt("rounds") + ". " : "";
        es.txt(g, es.clip(round + (loaded ? "On its way." : time(r.getLong("left")) + " left"), cw - 10), rx + 6, ly + 13, AMBER);
        bar(g, rx + 6, ly + 24, cw - 12, 4, loaded ? 1 : have / (double) Math.max(1, qty), have >= qty || loaded ? GREEN : BLUE);
        es.txt(g, loaded ? "Shipped" : "Ready " + Math.min(have, qty) + "/" + qty, rx + 6, ly + 36, DIM);
        es.button(g, mx, my, rx + cw - 46, ly + 32, 42, 14, "View", false, true, () -> {
            open = false; ContractView.section = "all"; ContractView.filter = "mine"; ContractView.canOnly = false; es.conChanged(); es.select(cid);
        });
        if (mine && direct && state == ContractBoard.S_AWARDED) {
            boolean sure = dropCid == cid;
            es.button(g, mx, my, rx + cw - 110, ly + 32, 60, 14, sure ? "Sure? Drop" : "Drop", false, true, () -> {
                if (dropCid != cid) { dropCid = cid; return; }
                dropCid = -1;
                es.act("client_cancel", t -> t.putInt("cid", cid));
            });
        }
        return ly + 53;
    }
}
