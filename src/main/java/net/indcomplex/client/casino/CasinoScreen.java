/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.casino;

import net.indcomplex.casino.CasinoNet;
import net.indcomplex.casino.Chips;
import net.indcomplex.casino.GameBE;
import net.indcomplex.casino.GameKind;
import net.indcomplex.casino.Games;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class CasinoScreen extends Screen {
    static final int BG = 0xF0120A10, HEAD = 0xFF2A0A12, GOLD = 0xFFFFD24A, TEXT = 0xFFF0E8D8, DIM = 0xFF9A8A78, GREEN = 0xFF2E8B4E, RED = 0xFFC0202E,
            BTN = 0xFF3A1A22, BTN_HI = 0xFF5A2A34, BTN_GO = 0xFF1E7B4C, BTN_GO_HI = 0xFF27A064, BTN_OFF = 0xFF241A1C, LINE = 0xFF6A5020, FELT = 0xFF0E5A2E;
    static final int[] CHIPS = {1, 5, 25, 100, 1000};
    static final int[] CHIP_COL = {0xFFE8E8E8, 0xFFD02828, 0xFF2E9A4E, 0xFF202028, 0xFFB8892A};

    private record Zone(int x, int y, int w, int h, Runnable r) {}
    private final List<Zone> zones = new ArrayList<>();
    private final BlockPos pos;
    private CompoundTag st;
    private final GameKind kind;
    private String msg = "";
    private int chip = 5;
    private final Map<String, Integer> bets = new LinkedHashMap<>();
    private final Deque<String> undo = new ArrayDeque<>();
    private int px, py, pw = 340, ph = 214;

    public CasinoScreen(BlockPos pos, CompoundTag st) {
        super(Component.literal("Casino"));
        this.pos = pos; this.st = st;
        this.kind = GameKind.byName(st.getString("kind"));
        if (kind == GameKind.BLACKJACK) { chip = 25; }
    }

    public void update(CompoundTag t) {
        this.st = t;
        if (!t.getString("msg").isEmpty()) msg = t.getString("msg");
    }
    GameBE be() { return Minecraft.getInstance().level != null && Minecraft.getInstance().level.getBlockEntity(pos) instanceof GameBE b ? b : null; }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { act("leave", new CompoundTag()); super.onClose(); }

    void act(String a, CompoundTag args) { PacketDistributor.sendToServer(new CasinoNet.ActPayload(pos, a, args)); }
    CompoundTag betsTag() {
        CompoundTag t = new CompoundTag();
        ListTag l = new ListTag();
        for (var e : bets.entrySet()) { CompoundTag c = new CompoundTag(); c.putString("k", e.getKey()); c.putInt("a", e.getValue()); l.add(c); }
        t.put("bets", l);
        return t;
    }
    int totalBet() { int s = 0; for (int v : bets.values()) s += v; return s; }
    void addBet(String k) { bets.merge(k, chip, Integer::sum); undo.push(k); }
    void undoBet() { if (undo.isEmpty()) return; String k = undo.pop(); int v = bets.getOrDefault(k, 0) - chip; if (v <= 0) bets.remove(k); else bets.put(k, v); }

    // ------------------------------------------------------------------ drawing helpers
    void txt(GuiGraphics g, String s, int x, int y, int col) { g.drawString(font, s, x, y, col, false); }
    void txtC(GuiGraphics g, String s, int cx, int y, int col) { g.drawString(font, s, cx - font.width(s) / 2, y, col, false); }
    void txtR(GuiGraphics g, String s, int rx, int y, int col) { g.drawString(font, s, rx - font.width(s), y, col, false); }

    void btn(GuiGraphics g, int mx, int my, int x, int y, int w, int h, String label, boolean on, boolean go, Runnable r) {
        boolean hov = on && mx >= x && mx < x + w && my >= y && my < y + h;
        g.fill(x, y, x + w, y + h, !on ? BTN_OFF : go ? (hov ? BTN_GO_HI : BTN_GO) : (hov ? BTN_HI : BTN));
        g.renderOutline(x, y, w, h, hov ? GOLD : LINE);
        txtC(g, label, x + w / 2, y + (h - 8) / 2, on ? TEXT : DIM);
        if (on) zones.add(new Zone(x, y, w, h, r));
    }
    void chipRow(GuiGraphics g, int mx, int my, int x, int y) { chipRow(g, mx, my, x, y, null); }
    void chipRow(GuiGraphics g, int mx, int my, int x, int y, String addKey) {
        txt(g, "CHIP", x, y + 7, DIM);
        for (int i = 0; i < CHIPS.length; i++) {
            int cx = x + 34 + i * 30, v = CHIPS[i];
            boolean sel = chip == v;
            g.fill(cx, y, cx + 26, y + 22, sel ? 0xFF5A4A18 : 0xFF1C1214);
            g.renderOutline(cx, y, 26, 22, sel ? GOLD : LINE);
            int r = 8;
            g.fill(cx + 13 - r, y + 11 - r + 1, cx + 13 + r, y + 11 + r - 1, CHIP_COL[i]);
            g.fill(cx + 13 - r + 3, y + 11 - r + 4, cx + 13 + r - 3, y + 11 + r - 4, 0xFF000000 | (CHIP_COL[i] & 0xFFFFFF) >> 1);
            txtC(g, v >= 1000 ? "1K" : String.valueOf(v), cx + 13, y + 7, v == 1 ? 0xFF101010 : 0xFFFFFFFF);
            zones.add(new Zone(cx, y, 26, 22, () -> { chip = v; if (addKey != null) addBet(addKey); }));
        }
    }
    void card(GuiGraphics g, int x, int y, int c, boolean down, boolean held) {
        int w = 30, h = 42;
        if (held) y -= 6;
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, held ? GOLD : 0xFF000000);
        if (down) { g.fill(x, y, x + w, y + h, 0xFFB01E2E); g.fill(x + 3, y + 3, x + w - 3, y + h - 3, 0xFF7A1220); txtC(g, "?", x + w / 2, y + 17, GOLD); return; }
        g.fill(x, y, x + w, y + h, 0xFFF4EFE4);
        int col = c / 13 == 1 || c / 13 == 2 ? 0xFFC81828 : 0xFF14141C;
        txt(g, Games.RANKS[c % 13], x + 3, y + 3, col);
        txtC(g, Games.SUITS[c / 13], x + w / 2, y + 17, col);
        txtR(g, Games.RANKS[c % 13], x + w - 3, y + h - 11, col);
    }

    // ------------------------------------------------------------------ main render
    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        zones.clear();
        g.fill(0, 0, width, height, 0x90000000);
        px = (width - pw) / 2; py = (height - ph) / 2;
        g.fill(px - 2, py - 2, px + pw + 2, py + ph + 2, LINE);
        g.fill(px, py, px + pw, py + ph, BG);
        g.fill(px, py, px + pw, py + 24, HEAD);
        g.fill(px, py + 24, px + pw, py + 25, GOLD);
        String title = switch (kind) { case CASHIER -> "CASHIER CAGE"; case ROULETTE -> "EUROPEAN ROULETTE"; case BLACKJACK -> "BLACKJACK"; case CRAPS -> "CRAPS"; case POKER -> "VIP DRAW POKER"; default -> "CASINO"; };
        txt(g, "GOLDEN SPINDLE", px + 8, py + 4, GOLD);
        txt(g, title, px + 8, py + 14, TEXT);
        txtR(g, "CHIPS $" + Chips.fmt(st.getLong("chips")), px + pw - 8, py + 4, GOLD);
        txtR(g, "BANK $" + Chips.fmt(st.getLong("bank")), px + pw - 8, py + 14, 0xFF60C080);
        switch (kind) {
            case CASHIER -> cashier(g, mx, my);
            case ROULETTE -> roulette(g, mx, my);
            case BLACKJACK -> blackjack(g, mx, my);
            case CRAPS -> craps(g, mx, my);
            case POKER -> poker(g, mx, my);
            default -> {}
        }
        // footer
        g.fill(px, py + ph - 16, px + pw, py + ph, 0xFF1A0E12);
        long lim = st.getLong("limit");
        String foot = msg.isEmpty() ? "ESC to leave the table" : msg;
        txt(g, foot, px + 8, py + ph - 12, msg.isEmpty() ? DIM : GOLD);
        if (lim > 0) txtR(g, "Loss today $" + Chips.fmt(st.getLong("loss")) + " / $" + Chips.fmt(lim), px + pw - 8, py + ph - 12, DIM);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int b) {
        for (int i = zones.size() - 1; i >= 0; i--) {
            Zone z = zones.get(i);
            if (mx >= z.x && mx < z.x + z.w && my >= z.y && my < z.y + z.h) { z.r.run(); return true; }
        }
        return super.mouseClicked(mx, my, b);
    }

    // ------------------------------------------------------------------ cashier
    void cashier(GuiGraphics g, int mx, int my) {
        int y = py + 34;
        txt(g, "BUY CHIPS  (paid from your bank balance)", px + 12, y, GOLD);
        long[] buy = {100, 500, 1000, 5000, 25000, 100000};
        for (int i = 0; i < buy.length; i++) {
            long v = buy[i];
            btn(g, mx, my, px + 12 + (i % 3) * 106, y + 14 + (i / 3) * 26, 100, 22, "$" + Chips.fmt(v), st.getLong("bank") >= v, true, () -> { CompoundTag t = new CompoundTag(); t.putLong("amount", v); act("buy", t); });
        }
        y += 84;
        txt(g, "CASH OUT  (chips go back to your bank)", px + 12, y, GOLD);
        long[] out = {100, 1000, 10000, -1};
        for (int i = 0; i < out.length; i++) {
            long v = out[i];
            btn(g, mx, my, px + 12 + i * 80, y + 14, 74, 22, v < 0 ? "ALL" : "$" + Chips.fmt(v), st.getLong("chips") > 0, false, () -> { CompoundTag t = new CompoundTag(); t.putLong("amount", v); act("cashout", t); });
        }
        long wag = st.getLong("wag"), vip = st.getLong("vip");
        y += 46;
        txt(g, "Lifetime wagered: $" + Chips.fmt(wag), px + 12, y, TEXT);
        int bw = pw - 24;
        g.fill(px + 12, y + 12, px + 12 + bw, y + 20, 0xFF241A1C);
        g.fill(px + 12, y + 12, px + 12 + (int) (bw * Math.min(1.0, wag / (double) Math.max(1, vip))), y + 20, wag >= vip ? 0xFF2EAE5E : 0xFFB8892A);
        txt(g, wag >= vip ? "VIP lounge unlocked" : "VIP lounge unlocks at $" + Chips.fmt(vip) + " wagered", px + 12, y + 24, wag >= vip ? 0xFF60C080 : DIM);
    }

    // ------------------------------------------------------------------ roulette
    void roulette(GuiGraphics g, int mx, int my) {
        int gx = px + 12, gy = py + 34, cw = 24, ch = 18;
        GameBE be = be();
        boolean busy = be != null && be.busy();
        // zero
        cell(g, mx, my, gx, gy, cw, ch * 3, "0", 0xFF1E7A3E, "n0");
        for (int col = 0; col < 12; col++) for (int row = 0; row < 3; row++) {
            int n = col * 3 + (3 - row);
            cell(g, mx, my, gx + cw + col * cw, gy + row * ch, cw, ch, String.valueOf(n), Games.isRed(n) ? 0xFFB01E2C : 0xFF1A1A22, "n" + n);
        }
        int oy = gy + ch * 3 + 3;
        String[] d = {"1st 12", "2nd 12", "3rd 12"};
        for (int i = 0; i < 3; i++) cell(g, mx, my, gx + cw + i * 4 * cw, oy, 4 * cw, ch, d[i], 0xFF0E5A2E, "d" + (i + 1));
        String[] o = {"1-18", "EVEN", "RED", "BLACK", "ODD", "19-36"};
        String[] ok = {"low", "even", "red", "black", "odd", "high"};
        int[] oc = {0xFF0E5A2E, 0xFF0E5A2E, 0xFFB01E2C, 0xFF1A1A22, 0xFF0E5A2E, 0xFF0E5A2E};
        for (int i = 0; i < 6; i++) cell(g, mx, my, gx + cw + i * 2 * cw, oy + ch + 2, 2 * cw, ch, o[i], oc[i], ok[i]);
        // columns bets (2:1) on the right side
        for (int i = 0; i < 3; i++) cell(g, mx, my, gx + cw + 12 * cw, gy + (2 - i) * ch, cw, ch, "2:1", 0xFF0E5A2E, "c" + (i + 1));
        int by = oy + ch * 2 + 12;
        chipRow(g, mx, my, px + 12, by);
        int bx = px + 12 + 34 + 5 * 30 + 6;
        btn(g, mx, my, bx, by, 44, 22, "UNDO", !undo.isEmpty(), false, this::undoBet);
        btn(g, mx, my, bx + 48, by, 44, 22, "CLEAR", !bets.isEmpty(), false, () -> { bets.clear(); undo.clear(); });
        btn(g, mx, my, bx + 96, by, 62, 22, "SPIN", !bets.isEmpty() && !busy, true, () -> { act("spin", betsTag()); msg = ""; bets.clear(); undo.clear(); });
        txt(g, "Total bet: $" + Chips.fmt(totalBet()), px + 12, by + 28, GOLD);
        if (be != null && be.hist.length > 0) {
            StringBuilder h = new StringBuilder("Last: ");
            for (int i = Math.max(0, be.hist.length - 8); i < be.hist.length; i++) h.append(be.hist[i]).append("  ");
            txtR(g, h.toString(), px + pw - 12, by + 28, DIM);
        }
    }
    void cell(GuiGraphics g, int mx, int my, int x, int y, int w, int h, String label, int col, String key) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        g.fill(x, y, x + w, y + h, col);
        g.renderOutline(x, y, w, h, hov ? GOLD : 0xFF8A7A50);
        txtC(g, label, x + w / 2, y + h / 2 - 4, 0xFFFFFFFF);
        int amt = bets.getOrDefault(key, 0);
        if (amt > 0) {
            g.fill(x + w - 14, y + h - 10, x + w - 1, y + h - 1, 0xFFFFD24A);
            String s = amt >= 1000 ? (amt / 1000) + "k" : String.valueOf(amt);
            g.drawString(font, s, x + w - 13 + (12 - font.width(s)) / 2, y + h - 9, 0xFF201000, false);
        }
        zones.add(new Zone(x, y, w, h, () -> addBet(key)));
    }

    // ------------------------------------------------------------------ blackjack
    void blackjack(GuiGraphics g, int mx, int my) {
        GameBE be = be();
        g.fill(px + 8, py + 30, px + pw - 8, py + 128, FELT);
        g.renderOutline(px + 8, py + 30, pw - 16, 98, LINE);
        if (be != null) {
            txt(g, "DEALER" + (be.dc.length > 0 ? "  " + (be.hole ? Games.bjTotal(new int[]{be.dc[0]}) + " + ?" : String.valueOf(Games.bjTotal(be.dc))) : ""), px + 16, py + 34, 0xFFE8E0B0);
            for (int i = 0; i < be.dc.length; i++) card(g, px + 16 + i * 34, py + 46, be.dc[i], be.hole && i == 1, false);
            txt(g, "YOU" + (be.pc.length > 0 ? "  " + Games.bjTotal(be.pc) : ""), px + 190, py + 34, 0xFFE8E0B0);
            for (int i = 0; i < be.pc.length; i++) card(g, px + 190 + i * 34 - (be.pc.length > 3 ? (be.pc.length - 3) * 14 : 0), py + 46 + (i % 2) * 2, be.pc[i], false, false);
            if (be.phase > 0 || be.pc.length > 0) txt(g, "Bet $" + Chips.fmt(be.phase > 0 ? be.bet : be.bet), px + 16, py + 112, GOLD);
        }
        int y = py + 136;
        if (be != null && be.phase == 1) {
            btn(g, mx, my, px + 12, y + 10, 90, 28, "HIT", true, true, () -> act("hit", new CompoundTag()));
            btn(g, mx, my, px + 108, y + 10, 90, 28, "STAND", true, false, () -> act("stand", new CompoundTag()));
            btn(g, mx, my, px + 204, y + 10, 110, 28, "DOUBLE DOWN", be.pc.length == 2, false, () -> act("double", new CompoundTag()));
        } else {
            chipRow(g, mx, my, px + 12, y, "bj");
            int bx = px + 12 + 34 + 5 * 30 + 6;
            btn(g, mx, my, bx, y, 44, 22, "UNDO", !undo.isEmpty(), false, () -> { if (!undo.isEmpty()) { String k = undo.pop(); } });
            btn(g, mx, my, bx + 48, y, 44, 22, "CLEAR", !bets.isEmpty(), false, () -> { bets.clear(); undo.clear(); });
            boolean busy = be != null && be.busy();
            btn(g, mx, my, bx + 96, y, 62, 22, "DEAL", totalBet() > 0 && !busy, true, () -> { CompoundTag t = new CompoundTag(); t.putInt("bet", totalBet()); act("deal", t); msg = ""; bets.clear(); undo.clear(); });
            // clickable felt circle shows the bet being built
            txt(g, "Bet: $" + Chips.fmt(totalBet()) + "    (click chips to build your bet, max $10,000)", px + 12, y + 28, GOLD);
        }
    }

    // ------------------------------------------------------------------ craps
    void craps(GuiGraphics g, int mx, int my) {
        GameBE be = be();
        g.fill(px + 8, py + 30, px + pw - 8, py + 88, FELT);
        g.renderOutline(px + 8, py + 30, pw - 16, 58, LINE);
        if (be != null) {
            for (int d = 0; d < 2; d++) die(g, px + 28 + d * 52, py + 40, be.v[d]);
            txt(g, be.v[0] > 0 ? "Total " + (be.v[0] + be.v[1]) : "Place your bets", px + 140, py + 42, TEXT);
            txt(g, be.v[2] > 0 ? "POINT is " + be.v[2] + "  (pass line is riding)" : "Come-out roll: 7 or 11 wins, 2 3 12 lose", px + 140, py + 56, be.v[2] > 0 ? GOLD : DIM);
        }
        int y = py + 96;
        String[] k = {"pass", "field", "seven"};
        String[] n = {"PASS LINE (1:1)", "FIELD (1:1, 2 pays 2:1, 12 pays 3:1)", "ANY SEVEN (4:1)"};
        for (int i = 0; i < 3; i++) {
            final String key = k[i];
            boolean off = key.equals("pass") && be != null && be.v[2] != 0;
            int amt = bets.getOrDefault(key, 0);
            int bx = px + 12, by = y + i * 24;
            btn(g, mx, my, bx, by, 236, 20, n[i], !off, false, () -> addBet(key));
            txtR(g, amt > 0 ? "$" + Chips.fmt(amt) : off ? "on point" : "", bx + 232, by + 6, GOLD);
        }
        btn(g, mx, my, px + 254, y, 74, 20, "CLEAR", !bets.isEmpty(), false, () -> { bets.clear(); undo.clear(); });
        boolean busy = be != null && be.busy();
        btn(g, mx, my, px + 254, y + 24, 74, 44, "ROLL", (totalBet() > 0 || (be != null && be.v[2] != 0)) && !busy, true, () -> { act("roll", betsTag()); msg = ""; bets.clear(); undo.clear(); });
        chipRow(g, mx, my, px + 12, y + 72);
    }
    void die(GuiGraphics g, int x, int y, int v) {
        g.fill(x, y, x + 40, y + 40, 0xFFF4EFE4);
        g.renderOutline(x, y, 40, 40, 0xFF000000);
        if (v < 1 || v > 6) return;
        int[][] P = {{}, {4}, {0, 8}, {0, 4, 8}, {0, 2, 6, 8}, {0, 2, 4, 6, 8}, {0, 2, 3, 5, 6, 8}};
        for (int p : P[v]) { int cx = x + 8 + (p % 3) * 12, cy = y + 8 + (p / 3) * 12; g.fill(cx - 3, cy - 3, cx + 4, cy + 4, 0xFF14141C); }
    }

    // ------------------------------------------------------------------ poker
    void poker(GuiGraphics g, int mx, int my) {
        GameBE be = be();
        g.fill(px + 8, py + 30, px + 232, py + 128, 0xFF5A1018);
        g.renderOutline(px + 8, py + 30, 224, 98, LINE);
        if (be != null && be.pc.length == 5) {
            for (int i = 0; i < 5; i++) {
                int x = px + 14 + i * 43, y = py + 54;
                boolean held = (be.holdMask & (1 << i)) != 0;
                card(g, x, y, be.pc[i], false, held && be.phase == 1);
                if (be.phase == 1) {
                    final int bit = 1 << i;
                    zones.add(new Zone(x, y - 6, 30, 48, () -> { CompoundTag t = new CompoundTag(); t.putInt("mask", be.holdMask ^ bit); act("hold", t); be.holdMask ^= bit; }));
                    txtC(g, held ? "HELD" : "hold", x + 15, y + 48, held ? GOLD : DIM);
                }
            }
            if (be.phase == 0) { int r = Games.pokerRank(be.pc); txtC(g, r > 0 ? Games.pokerNames()[r] : "No hand", px + 120, py + 36, r > 0 ? GOLD : DIM); }
            else txtC(g, "Click cards to HOLD, then DRAW", px + 120, py + 36, TEXT);
        } else txtC(g, "Choose a bet and press DEAL", px + 120, py + 70, TEXT);
        // paytable
        int tx = px + 240;
        txt(g, "PAYS", tx, py + 32, GOLD);
        String[] nm = Games.pokerNames(); int[] pay = Games.pokerPays();
        for (int i = 9; i >= 1; i--) {
            boolean cur = be != null && be.phase == 0 && be.pc.length == 5 && Games.pokerRank(be.pc) == i;
            txt(g, nm[i].replace("Three of a Kind", "Trips").replace("Four of a Kind", "Quads").replace("Straight Flush", "Str. Flush"), tx, py + 44 + (9 - i) * 9, cur ? GOLD : DIM);
            txtR(g, pay[i] + "x", px + pw - 8, py + 44 + (9 - i) * 9, cur ? GOLD : TEXT);
        }
        int y = py + 136;
        if (be != null && be.phase == 1) {
            btn(g, mx, my, px + 12, y + 8, 120, 28, "DRAW", true, true, () -> { CompoundTag t = new CompoundTag(); t.putInt("mask", be.holdMask); act("draw", t); msg = ""; });
            txt(g, "Bet $" + Chips.fmt(be.bet), px + 144, y + 18, GOLD);
        } else {
            chipRow(g, mx, my, px + 12, y, "pk");
            int bx = px + 12 + 34 + 5 * 30 + 6;
            btn(g, mx, my, bx, y, 44, 22, "CLEAR", !bets.isEmpty(), false, () -> { bets.clear(); undo.clear(); });
            btn(g, mx, my, bx + 48, y, 62, 22, "DEAL", totalBet() > 0 && !(be != null && be.busy()), true, () -> { CompoundTag t = new CompoundTag(); t.putInt("bet", totalBet()); act("deal", t); msg = ""; bets.clear(); undo.clear(); });
            txt(g, "Bet: $" + Chips.fmt(totalBet()) + "   (click chips to add)", px + 12, y + 30, GOLD);
        }
    }
}
