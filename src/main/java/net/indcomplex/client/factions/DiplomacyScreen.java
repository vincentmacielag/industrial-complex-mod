/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.factions;

import net.indcomplex.factions.Diplomacy;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** Quartermaster screen: standing with every nation, contracts, naval work, smuggling, market. */
public class DiplomacyScreen extends Screen {
    private CompoundTag st = new CompoundTag();
    private String tab = "contracts";
    private int px, py;
    private static final int W = 330, H = 262;
    private int cOff = 0;
    private static final int ROWS = 3, RH = 32;   // 043 sides: a third line says who will be angry

    public DiplomacyScreen() { super(Component.literal("Diplomacy")); }

    public void apply(CompoundTag t) { st = t; rebuildWidgets(); }
    @Override protected void init() {
        px = (width - W) / 2; py = (height - H) / 2;
        if (st.isEmpty()) return;
        int bx = px + 12, by = py + 36;
        addTab("Contracts", "contracts", bx, by, 54);
        addTab("Naval", "naval", bx + 56, by, 40);
        addTab(st.getBoolean("smuggleOffer") || st.contains("crateDest") ? "Smuggle" : "Cargo", "smuggle", bx + 98, by, 48);
        addTab("Envoy", "envoy", bx + 148, by, 44);
        addTab("Citizen", "citizen", bx + 194, by, 48);
        addRenderableWidget(Button.builder(Component.literal("Market"), b -> send("market", 0)).bounds(px + W - 66, by, 54, 16).build());
        int y = by + 36;
        if (tab.equals("contracts")) {
            ListTag cs = st.getList("contracts", Tag.TAG_COMPOUND);
            cOff = Math.max(0, Math.min(cOff, Math.max(0, cs.size() - ROWS)));
            for (int i = cOff; i < cs.size() && i < cOff + ROWS; i++) {
                CompoundTag c = cs.getCompound(i);
                final int idx = i;
                boolean ok = !c.getBoolean("done") && c.getInt("have") >= c.getInt("count");
                ok &= c.getString("shut").isEmpty();
                Button b = Button.builder(Component.literal(c.getBoolean("done") ? "Done" : !c.getString("shut").isEmpty() ? "Closed" : ok ? "Deliver" : "Need " + c.getInt("count")), x -> send("deliver", idx)).bounds(px + W - 82, y + (i - cOff) * RH - 3, 70, 16).build();
                net.indcomplex.client.MenuUi.why(b, ok, c.getBoolean("done") ? "Already delivered." : !c.getString("shut").isEmpty() ? c.getString("shut") + " See the Nations app, Sides." : "You have " + c.getInt("have") + " of " + c.getInt("count") + " in your inventory." + (c.getString("warn").isEmpty() ? "" : " " + c.getString("warn") + "."));
                if (ok && !c.getString("warn").isEmpty()) b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(c.getString("warn") + ".")));   // 043 sides: the whole line
                addRenderableWidget(b);
            }
        } else if (tab.equals("naval")) {
            Button b = Button.builder(Component.literal("Take contract"), x -> send("naval", 0)).bounds(px + 12, y + 36, 100, 16).build();
            net.indcomplex.client.MenuUi.why(b, st.getBoolean("navalOffer"), "No naval contract is on offer to you right now."); addRenderableWidget(b);
        } else if (tab.equals("envoy")) {
            boolean hasPart = st.contains("partName"), hasAgr = st.contains("agr");
            Button b0 = Button.builder(Component.literal(st.getBoolean("dealDone") ? "Done" : "Sell"), x -> send("env_deal", 0)).bounds(px + W - 82, y - 3, 70, 16).build();
            net.indcomplex.client.MenuUi.why(b0, !st.getBoolean("dealDone") && st.getInt("dealHave") >= st.getInt("dealCount") && st.contains("dealName"), st.getBoolean("dealDone") ? "Done for today." : !st.contains("dealName") ? "No deal is on offer." : "You have " + st.getInt("dealHave") + " of " + st.getInt("dealCount") + "."); addRenderableWidget(b0);
            Button b1 = Button.builder(Component.literal("Sell held"), x -> send("env_part", 0)).bounds(px + W - 82, y + 21, 70, 16).build();
            net.indcomplex.client.MenuUi.why(b1, hasPart && st.getInt("partLeft") > 0, hasPart ? "They take no more today." : "No part is wanted right now."); addRenderableWidget(b1);
            Button b2 = Button.builder(Component.literal(st.getBoolean("favDone") ? "Done" : "Take"), x -> send("env_favour", 0)).bounds(px + W - 82, y + 45, 70, 16).build();
            net.indcomplex.client.MenuUi.why(b2, !st.getBoolean("favDone") && !st.contains("crateDest"), st.getBoolean("favDone") ? "Done for today." : "Hand over the crate you carry first."); addRenderableWidget(b2);
            if (!hasAgr) { Button b3 = Button.builder(Component.literal("Sign"), x -> send("agr_start", 0)).bounds(px + W - 82, y + 69, 70, 16).build(); net.indcomplex.client.MenuUi.why(b3, st.contains("offName"), "No supply agreement is on offer."); addRenderableWidget(b3); }
            else {
                CompoundTag a = st.getCompound("agr");
                Button b3 = Button.builder(Component.literal("Deliver"), x -> send("agr_deliver", 0)).bounds(px + W - 82, y + 69, 70, 16).build();
                net.indcomplex.client.MenuUi.why(b3, a.getInt("have") > 0 && !a.getBoolean("wait") && a.getInt("cur") < a.getInt("per"), a.getInt("cur") >= a.getInt("per") ? "This delivery is complete." : a.getBoolean("wait") ? "Wait for the next delivery day." : "You carry none of the goods."); addRenderableWidget(b3);
                addRenderableWidget(Button.builder(Component.literal("Cancel"), x -> send("agr_cancel", 0)).bounds(px + W - 82, y + 89, 70, 14).build());
            }
        } else if (tab.equals("citizen")) {
            boolean here = st.getBoolean("citHere");
            Button b = Button.builder(Component.literal(here ? "You are a citizen" : "Buy citizenship $" + st.getInt("citPrice")), x -> send("cit_buy", 0)).bounds(px + 12, y + 80, 130, 16).build();
            net.indcomplex.client.MenuUi.why(b, !here && st.getInt("citSt") >= st.getInt("citNeed"), here ? "" : "Needs standing " + st.getInt("citNeed") + "; yours is " + st.getInt("citSt") + "."); addRenderableWidget(b);
            if (here) addRenderableWidget(Button.builder(Component.literal("Give up papers"), x -> send("cit_renounce", 0)).bounds(px + 150, y + 80, 100, 16).build());
        } else {
            if (st.getBoolean("smuggleOffer")) addRenderableWidget(Button.builder(Component.literal("Take a crate"), x -> send("smuggle", 0)).bounds(px + 12, y + 36, 100, 16).build());
            if (st.contains("crateDest")) {
                Button b = Button.builder(Component.literal("Hand over crate"), x -> send("deliver_crate", 0)).bounds(px + 120, y + 36, 100, 16).build();
                net.indcomplex.client.MenuUi.why(b, st.getBoolean("crateHere"), "Take the crate to its destination first."); addRenderableWidget(b);
            }
        }
        addRenderableWidget(Button.builder(Component.literal("Gift $250"), b -> send("gift", 0)).bounds(px + 12, py + H - 24, 70, 16).build());
        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose()).bounds(px + W - 82, py + H - 24, 70, 16).build());
    }
    private void addTab(String label, String id, int x, int y, int w) {
        Button b = Button.builder(Component.literal(label), t -> { tab = id; rebuildWidgets(); }).bounds(x, y, w, 16).build();
        b.active = !tab.equals(id); addRenderableWidget(b);
    }
    private void send(String a, int arg) { PacketDistributor.sendToServer(new Diplomacy.ActPayload(a, arg)); }
    @Override public void onClose() { send("close", 0); super.onClose(); }
    @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) { if (tab.equals("contracts")) { cOff += dy > 0 ? -1 : 1; rebuildWidgets(); return true; } return super.mouseScrolled(mx, my, dx, dy); }
    @Override public boolean isPauseScreen() { return false; }

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        renderTransparentBackground(g);
        g.fill(px, py, px + W, py + H, 0xE0141820);
        g.fill(px, py, px + W, py + 1, 0xFF6A7A90); g.fill(px, py + H - 1, px + W, py + H, 0xFF6A7A90);
        g.fill(px, py, px + 1, py + H, 0xFF6A7A90); g.fill(px + W - 1, py, px + W, py + H, 0xFF6A7A90);
        if (st.isEmpty()) { for (var wd : renderables) wd.render(g, mx, my, pt); /* not super.render: it blurs what is already drawn */ return; }
        String nation = st.getString("nation");
        ListTag sl = st.getList("standing", Tag.TAG_COMPOUND);
        String name = nation;
        for (int i = 0; i < sl.size(); i++) if (sl.getCompound(i).getString("id").equals(nation)) name = sl.getCompound(i).getString("name");
        g.drawString(font, name + " - Quartermaster", px + 12, py + 10, 0xFFFFFFFF, false);
        g.drawString(font, "$" + st.getLong("balance"), px + W - 12 - font.width("$" + st.getLong("balance")), py + 10, 0xFF7CE08A, false);
        String slb = st.getString("sideLabel");
        int sb = st.getInt("sideBloc"), sx = px + 12;
        if (!slb.isEmpty()) {
            int sc = sb > 0 ? 0xFF3B82F6 : sb < 0 ? 0xFFDC2626 : slb.equals("Middle") ? 0xFFFBBF24 : 0xFF9AA4B0;
            g.fill(sx, py + 22, sx + 3, py + 30, sc);
            g.drawString(font, slb, sx + 6, py + 22, sc, false);
            sx += font.width(slb) + 16;
        }
        if (st.contains("war")) g.drawString(font, "AT WAR: " + st.getString("war"), sx, py + 22, 0xFFFF6A5A, false);
        int y = py + 72;
        if (tab.equals("contracts")) {
            ListTag cs = st.getList("contracts", Tag.TAG_COMPOUND);
            for (int i = cOff; i < cs.size() && i < cOff + ROWS; i++) {
                CompoundTag c = cs.getCompound(i); int ry = y + (i - cOff) * RH;
                String k = c.getString("kind");
                int col = k.equals("war") ? 0xFFFF9A7A : k.equals("citizen") ? 0xFF7CE0D0 : 0xFFE0E0E0;
                g.drawString(font, font.plainSubstrByWidth((k.equals("war") ? "WAR: " : k.equals("citizen") ? "CITIZEN: " : k.equals("ally") ? "PARTNER: " : "") + c.getInt("count") + " x " + c.getString("name") + (c.contains("enemy") ? "  (vs " + c.getString("enemy") + ")" : ""), W - 100), px + 12, ry, col, false);
                g.drawString(font, "pays $" + c.getInt("reward") + "   you have " + c.getInt("have"), px + 12, ry + 10, 0xFF9AA4B0, false);
                String no = c.getString("shut"), warn = no.isEmpty() ? c.getString("warn") : no;
                if (!warn.isEmpty() && !c.getBoolean("done")) g.drawString(font, font.plainSubstrByWidth(warn, W - 106), px + 12, ry + 20, 0xFFFFA07A, false);
            }
            if (cs.size() > ROWS) {   // scroll bar
                int th = ROWS * RH, bh = Math.max(8, th * ROWS / cs.size()), bo = (th - bh) * cOff / Math.max(1, cs.size() - ROWS);
                g.fill(px + W - 90, y - 3, px + W - 87, y - 3 + th, 0xFF303640); g.fill(px + W - 90, y - 3 + bo, px + W - 87, y - 3 + bo + bh, 0xFF8090A0);
                g.drawString(font, (cOff + 1) + "-" + Math.min(cs.size(), cOff + ROWS) + " of " + cs.size() + "  (scroll)", px + 12, y + ROWS * RH - 2, 0xFF6A7A90, false);
            }
        } else if (tab.equals("envoy")) {
            int dim = 0xFF9AA4B0, txt = 0xFFE0E0E0;
            g.drawString(font, "Envoy: earn standing. Left today: " + st.getInt("envLeft") + "/10 pts, gifts " + st.getInt("giftsLeft"), px + 12, y - 12, 0xFFFFD27A, false);
            if (st.contains("dealName")) {
                g.drawString(font, "Special deal: " + st.getInt("dealCount") + " x " + st.getString("dealName"), px + 12, y, txt, false);
                g.drawString(font, "below market $" + st.getInt("dealPay") + ", +3 standing (you have " + st.getInt("dealHave") + ")", px + 12, y + 10, dim, false);
            } else g.drawString(font, "Special deal: they need nothing today.", px + 12, y, dim, false);
            String pw = st.getString("partWarn");   // 043 sides
            g.drawString(font, pw.isEmpty() ? "Parts: sell the part in your hand" : font.plainSubstrByWidth(pw, W - 106), px + 12, y + 24, pw.isEmpty() ? txt : 0xFFFFA07A, false);
            g.drawString(font, st.contains("partName") ? st.getInt("partCount") + " x " + st.getString("partName") + " = $" + st.getLong("partPay") + " (+1..4)" : "hold a machined part first (up to 4 pts/day)", px + 12, y + 34, dim, false);
            g.drawString(font, "Favour: carry sealed papers abroad", px + 12, y + 48, txt, false);
            g.drawString(font, "pays $500-1000, +10 standing, once a day", px + 12, y + 58, dim, false);
            if (st.contains("agr")) {
                CompoundTag a = st.getCompound("agr");
                g.drawString(font, "Agreement: " + a.getInt("per") + " x " + a.getString("name") + " per day", px + 12, y + 72, 0xFF7CE0D0, false);
                g.drawString(font, "day " + Math.min(a.getInt("days"), a.getInt("done") + 1) + "/" + a.getInt("days") + ", today " + a.getInt("cur") + "/" + a.getInt("per") + (a.getInt("miss") > 0 ? ", missed " + a.getInt("miss") + "/2" : "") + (a.getBoolean("wait") ? " (starts tomorrow)" : ""), px + 12, y + 82, dim, false);
            } else if (st.contains("offName")) {
                g.drawString(font, "Supply agreement: " + st.getInt("offPer") + " x " + st.getString("offName") + "/day, " + st.getInt("offDays") + " days", px + 12, y + 72, txt, false);
                g.drawString(font, "$" + st.getString("offPay") + " each, +2/day, +8 at the end, miss 2 = off", px + 12, y + 82, dim, false);
            }
        } else if (tab.equals("citizen")) {
            int dim = 0xFF9AA4B0, txt = 0xFFE0E0E0;
            String who = st.getString("citName");
            boolean here = st.getBoolean("citHere");
            g.drawString(font, here ? "You are a citizen of this nation." : who.isEmpty() ? "You hold no citizenship." : "You are a citizen of " + who + " (buying here voids it).", px + 12, y - 12, here ? 0xFF7CE08A : 0xFFFFD27A, false);
            g.drawString(font, "Needs standing " + st.getInt("citNeed") + "+ (you: " + st.getInt("citSt") + "), costs $" + st.getInt("citPrice") + ". Lost below 0.", px + 12, y, st.getInt("citSt") >= st.getInt("citNeed") ? txt : 0xFFFF9A7A, false);
            ListTag pk = st.getList("citPerks", Tag.TAG_STRING);
            for (int i = 0; i < pk.size(); i++) g.drawString(font, "- " + pk.getString(i), px + 12, y + 14 + i * 10, dim, false);
        } else if (tab.equals("naval")) {
            if (st.contains("navalEnemy")) g.drawString(font, "Their fleet is fighting " + st.getString("navalEnemy") + ".", px + 12, y, 0xFFE0E0E0, false);
            else g.drawString(font, "No naval war involving this nation.", px + 12, y, 0xFF9AA4B0, false);
            if (st.contains("navalActive")) g.drawString(font, st.getString("navalActive"), px + 12, y + 14, 0xFFFFD27A, false);
            g.drawString(font, "Sink enemy warships; shore batteries also count.", px + 12, y + 24, 0xFF9AA4B0, false);
        } else {
            if (st.getBoolean("smuggleOffer")) g.drawString(font, "Cargo bound for " + st.getString("smuggleDest") + ". No questions.", px + 12, y, 0xFFE0E0E0, false);
            if (st.contains("crateDest")) g.drawString(font, "Carrying a crate for " + st.getString("crateDestName") + " - " + st.getLong("crateLeft") + " s left", px + 12, y + 14, 0xFFFFD27A, false);
            else if (!st.getBoolean("smuggleOffer")) g.drawString(font, "They don't run cargo. Try Red Mesa, Brinehold or Saltmarsh.", px + 12, y, 0xFF9AA4B0, false);
        }
        // standing bars (compact 18 px rows so row 3 sits cleanly above the Gift button)
        int by = py + H - 94;
        for (int i = 0; i < sl.size(); i++) {
            CompoundTag c = sl.getCompound(i);
            int col = i % 4, row = i / 4;
            int x = px + 12 + col * 78, yy = by + row * 18;
            g.drawString(font, c.getString("name").split(" ")[0], x, yy, c.getInt("color") | 0xFF000000, false);
            int v = c.getInt("v");
            g.fill(x, yy + 9, x + 70, yy + 13, 0xFF303640);
            g.fill(x + 35, yy + 8, x + 36, yy + 14, 0xFF8090A0);
            int len = (int) (35 * Math.abs(v) / 100.0);
            if (v >= 0) g.fill(x + 35, yy + 9, x + 35 + len, yy + 13, 0xFF5CD070); else g.fill(x + 35 - len, yy + 9, x + 35, yy + 13, 0xFFE05050);
            g.drawString(font, "" + v, x + 52, yy, 0xFFB0B8C4, false);
        }
        String msg = st.getString("msg");
        if (!msg.isEmpty()) { g.fill(px + 6, py + H - 40, px + W - 6, py + H - 25, 0xFF10151C); } if (!msg.isEmpty()) g.drawCenteredString(font, msg, px + W / 2, py + H - 36, 0xFFFFE07A);
        for (var wd : renderables) wd.render(g, mx, my, pt); /* not super.render: it blurs what is already drawn */
    }
}
