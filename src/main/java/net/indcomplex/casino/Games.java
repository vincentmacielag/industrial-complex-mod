/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.casino;

import net.indcomplex.core.Hooks;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/** Server-side rules and fair RNG for every game. Chips are taken when a bet is placed; winnings are paid when the animation ends. */
public final class Games {
    private Games() {}

    public static long day(Level l) { return l.getGameTime() / 24000L; }

    // ------------------------------------------------------------------ shared helpers
    static void say(ServerPlayer p, String m, ChatFormatting c) { p.displayClientMessage(Component.literal(m).withStyle(c), true); }

    /** Round to an integer without changing the expected value. */
    static long rr(double x, RandomSource r) { long f = (long) Math.floor(x); return f + (r.nextDouble() < x - f ? 1 : 0); }

    /** Can this player place a bet of `amount` chips right now? Tells them why not. */
    static boolean canWager(ServerPlayer p, long amount) {
        if (!CasinoConfig.enabled()) { say(p, "The casino is closed.", ChatFormatting.RED); return false; }
        if (amount <= 0) { say(p, "Place a bet first.", ChatFormatting.RED); return false; }
        long lim = CasinoConfig.dailyLoss();
        if (lim > 0 && CasinoData.get(p.server).lossToday(p.getUUID(), day(p.level())) >= lim) {
            say(p, "Daily loss limit reached ($" + Chips.fmt(lim) + "). The house says: come back tomorrow.", ChatFormatting.RED);
            return false;
        }
        if (Chips.total(p) < amount) { say(p, "Not enough chips. Visit the cashier cage.", ChatFormatting.RED); return false; }
        return true;
    }
    /** Take the stake and record it. */
    static void stake(ServerPlayer p, long amount) {
        Chips.take(p, amount);
        CasinoData d = CasinoData.get(p.server);
        d.addWager(p.getUUID(), amount);
        d.addNet(p.getUUID(), day(p.level()), -amount);
    }

    // ------------------------------------------------------------------ slots
    public static final String[] SYM = {"cherry", "lemon", "bell", "bar", "seven", "diamond"};
    static final int[] REEL_W = {20, 16, 12, 8, 5, 3};
    static final int[] TRIPLE = {5, 10, 20, 40, 100, 0};
    static final double BASE_RTP = 0.9693;     // analytic return of the paytable above (no jackpot)
    static final double JACKPOT_RATE = 0.015;  // share of every bet that feeds the progressive

    static int reel(RandomSource r) {
        int n = r.nextInt(64);
        for (int i = 0; i < REEL_W.length; i++) { if (n < REEL_W[i]) return i; n -= REEL_W[i]; }
        return 0;
    }

    public static void slotSpin(GameBE be, ServerPlayer p) {
        if (be.busy()) { say(p, "The reels are still turning...", ChatFormatting.GRAY); return; }
        if (!canWager(p, be.bet)) return;
        RandomSource r = be.getLevel().random;
        stake(p, be.bet);
        CasinoData data = CasinoData.get(p.server);
        int a = reel(r), b = reel(r), c = reel(r);
        double scale = (1.0 - CasinoConfig.edge() - JACKPOT_RATE) / BASE_RTP;
        long pay = 0;
        boolean jp = false;
        if (a == b && b == c) {
            if (a == 5) {
                jp = true;
                if (be.bet >= 5) { pay = data.jackpot; data.jackpot = CasinoData.JACKPOT_BASE; }
                else pay = 100L * be.bet;
            } else pay = rr(TRIPLE[a] * be.bet * scale, r);
        } else {
            int cherries = (a == 0 ? 1 : 0) + (b == 0 ? 1 : 0) + (c == 0 ? 1 : 0);
            if (cherries == 2) pay = rr(2.0 * be.bet * scale, r);
        }
        data.jackpot += rr(be.bet * JACKPOT_RATE, r);
        data.setDirty();
        be.v[0] = a; be.v[1] = b; be.v[2] = c; be.v[3] = jp ? 2 : pay > 0 ? 1 : 0;
        be.t0 = be.getLevel().getGameTime();
        be.win = false;
        be.userName = p.getGameProfile().getName();
        String msg = jp ? "JACKPOT!!! $" + Chips.fmt(pay) : pay > 0 ? "Winner! +$" + Chips.fmt(pay) : "No luck this time.";
        be.schedule(p, pay, GameBE.SLOT_DUR, msg, pay > 0);
        be.sync();
        be.getLevel().playSound(null, be.getBlockPos(), SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.7f, 1.6f);
        if (jp && be.getLevel() instanceof net.minecraft.server.level.ServerLevel jl) net.indcomplex.news.News.jackpot(jl, p, pay, be.getBlockPos());
        if (jp) p.server.getPlayerList().broadcastSystemMessage(Component.literal("[Casino] " + p.getGameProfile().getName() + " hit the $" + Chips.fmt(pay) + " JACKPOT at the Golden Spindle!").withStyle(ChatFormatting.GOLD), false);
    }

    /** Demo spin with no chips (dev command / tests). */
    public static void demo(GameBE be) {
        RandomSource r = be.getLevel().random;
        long now = be.getLevel().getGameTime();
        switch (be.kind()) {
            case SLOT -> { be.v[0] = reel(r); be.v[1] = reel(r); be.v[2] = reel(r); be.v[3] = 1; be.t0 = now; }
            case ROULETTE -> { be.v[0] = r.nextInt(37); be.v[1] = r.nextInt(1000); be.t0 = now; be.hist = new int[]{be.v[0]}; }
            case CRAPS -> { be.v[0] = r.nextInt(6) + 1; be.v[1] = r.nextInt(6) + 1; be.v[3] = r.nextInt(1000); be.t0 = now; }
            case BLACKJACK -> {
                be.pc = new int[]{r.nextInt(52), r.nextInt(52), r.nextInt(52)}; be.pct = new long[]{now, now + 12, now + 40};
                be.dc = new int[]{r.nextInt(52), r.nextInt(52)}; be.dct = new long[]{now + 6, now + 18}; be.hole = true; be.bet = 25; be.phase = 1;
            }
            case POKER -> {
                be.pc = new int[]{r.nextInt(52), r.nextInt(52), r.nextInt(52), r.nextInt(52), r.nextInt(52)};
                be.pct = new long[]{now, now + 5, now + 10, now + 15, now + 20}; be.holdMask = 0b01010; be.phase = 1; be.bet = 10;
            }
            default -> {}
        }
        be.sync();
    }

    // ------------------------------------------------------------------ roulette
    static final int[] WHEEL = {0, 32, 15, 19, 4, 21, 2, 25, 17, 34, 6, 27, 13, 36, 11, 30, 8, 23, 10, 5, 24, 16, 33, 1, 20, 14, 31, 9, 22, 18, 29, 7, 28, 12, 35, 3, 26};
    static final java.util.Set<Integer> RED = java.util.Set.of(1, 3, 5, 7, 9, 12, 14, 16, 18, 19, 21, 23, 25, 27, 30, 32, 34, 36);
    public static boolean isRed(int n) { return RED.contains(n); }

    /** Total return multiple (stake included) of a bet on a spun number n. 0 = lost; -1 = invalid key. */
    static int roulMult(String k, int n) {
        if (k.length() > 1 && k.charAt(0) == 'n') {
            try { int x = Integer.parseInt(k.substring(1)); return x < 0 || x > 36 ? -1 : (x == n ? 36 : 0); } catch (NumberFormatException e) { return -1; }
        }
        return switch (k) {
            case "red" -> n != 0 && isRed(n) ? 2 : 0;
            case "black" -> n != 0 && !isRed(n) ? 2 : 0;
            case "odd" -> n != 0 && n % 2 == 1 ? 2 : 0;
            case "even" -> n != 0 && n % 2 == 0 ? 2 : 0;
            case "low" -> n >= 1 && n <= 18 ? 2 : 0;
            case "high" -> n >= 19 ? 2 : 0;
            case "d1" -> n >= 1 && n <= 12 ? 3 : 0;
            case "d2" -> n >= 13 && n <= 24 ? 3 : 0;
            case "d3" -> n >= 25 ? 3 : 0;
            case "c1" -> n != 0 && n % 3 == 1 ? 3 : 0;
            case "c2" -> n != 0 && n % 3 == 2 ? 3 : 0;
            case "c3" -> n != 0 && n % 3 == 0 ? 3 : 0;
            default -> -1;
        };
    }

    static Map<String, Integer> parseBets(CompoundTag args) {
        Map<String, Integer> m = new LinkedHashMap<>();
        ListTag l = args.getList("bets", Tag.TAG_COMPOUND);
        for (Tag t : l) {
            CompoundTag c = (CompoundTag) t;
            int a = c.getInt("a");
            if (a > 0 && a <= 100000) m.merge(c.getString("k"), a, Integer::sum);
        }
        return m;
    }

    static void roulette(GameBE be, ServerPlayer p, CompoundTag args) {
        if (be.busy()) { say(p, "No more bets, the wheel is spinning.", ChatFormatting.GRAY); return; }
        Map<String, Integer> bets = parseBets(args);
        long total = 0;
        for (var e : bets.entrySet()) { if (roulMult(e.getKey(), 0) < 0) return; total += e.getValue(); }
        if (bets.isEmpty() || total > 20000) { say(p, bets.isEmpty() ? "Place a bet first." : "Table limit is $20,000 per spin.", ChatFormatting.RED); return; }
        if (!canWager(p, total)) return;
        RandomSource r = be.getLevel().random;
        stake(p, total);
        int n = r.nextInt(37);
        double f = (1.0 - CasinoConfig.edge()) / (36.0 / 37.0);
        long gross = 0;
        for (var e : bets.entrySet()) {
            int m = roulMult(e.getKey(), n);
            if (m > 0) { double stake = e.getValue(); gross += rr(stake + stake * (m - 1) * Math.min(1.0, f), r); }
        }
        be.v[0] = n; be.v[1] = r.nextInt(1000);
        be.t0 = be.getLevel().getGameTime();
        be.win = false;
        int[] h = Arrays.copyOf(be.hist, Math.min(be.hist.length + 1, 12));
        if (be.hist.length >= 12) { h = new int[12]; System.arraycopy(be.hist, 1, h, 0, 11); h[11] = n; }
        else h[h.length - 1] = n;
        be.hist = h;
        String col = n == 0 ? "green" : isRed(n) ? "red" : "black";
        String msg = (gross > total ? "Ball lands on " + n + " " + col + ". Win +$" + Chips.fmt(gross - total) : gross > 0 ? "Ball lands on " + n + " " + col + ". Break even." : "Ball lands on " + n + " " + col + ". No win.");
        be.schedule(p, gross, GameBE.ROUL_DUR, msg, gross > total);
        be.sync();
        be.getLevel().playSound(null, be.getBlockPos(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.8f, 0.7f);
    }

    // ------------------------------------------------------------------ cards
    public static final String[] RANKS = {"A", "2", "3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K"};
    public static final String[] SUITS = {"\u2660", "\u2665", "\u2666", "\u2663"};
    public static String cardName(int c) { return RANKS[c % 13] + SUITS[c / 13]; }

    static int[] newShoe(int decks, RandomSource r) {
        int[] s = new int[52 * decks];
        for (int i = 0; i < s.length; i++) s[i] = i % 52;
        for (int i = s.length - 1; i > 0; i--) { int j = r.nextInt(i + 1); int t = s[i]; s[i] = s[j]; s[j] = t; }
        return s;
    }
    static int draw(GameBE be, int decks, RandomSource r) {
        if (be.shoe.length < 20 + (decks == 1 ? 0 : 40)) be.shoe = newShoe(decks, r);
        int c = be.shoe[be.shoe.length - 1];
        be.shoe = Arrays.copyOf(be.shoe, be.shoe.length - 1);
        return c;
    }
    static int[] add(int[] a, int v) { int[] n = Arrays.copyOf(a, a.length + 1); n[a.length] = v; return n; }
    static long[] add(long[] a, long v) { long[] n = Arrays.copyOf(a, a.length + 1); n[a.length] = v; return n; }

    // ------------------------------------------------------------------ blackjack
    public static int bjTotal(int[] cards) {
        int t = 0, aces = 0;
        for (int c : cards) { int r = c % 13; if (r == 0) { aces++; t += 11; } else t += r >= 9 ? 10 : r + 1; }
        while (t > 21 && aces > 0) { t -= 10; aces--; }
        return t;
    }

    static void blackjack(GameBE be, ServerPlayer p, String action, CompoundTag args) {
        RandomSource r = be.getLevel().random;
        long now = be.getLevel().getGameTime();
        switch (action) {
            case "deal" -> {
                if (be.phase != 0 || be.busy()) { say(p, "Wait for the hand to finish.", ChatFormatting.GRAY); return; }
                int bet = args.getInt("bet");
                if (bet < 1 || bet > 10000) { say(p, bet < 1 ? "Place a bet first." : "Table limit is $10,000.", ChatFormatting.RED); return; }
                if (!canWager(p, bet)) return;
                stake(p, bet);
                be.bet = bet; be.win = false;
                be.pc = new int[]{draw(be, 6, r), 0}; be.dc = new int[]{draw(be, 6, r), 0};
                be.pc[1] = draw(be, 6, r); be.dc[1] = draw(be, 6, r);
                be.pct = new long[]{now + 2, now + 14}; be.dct = new long[]{now + 8, now + 20};
                be.phase = 1; be.hole = true;
                be.getLevel().playSound(null, be.getBlockPos(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.7f, 1.8f);
                boolean pbj = bjTotal(be.pc) == 21, dbj = bjTotal(be.dc) == 21;
                if (dbj) { be.hole = false; be.phase = 0; be.busyUntil = now + 40; be.schedule(p, pbj ? bet : 0, 38, pbj ? "Both have blackjack. Push." : "Dealer has blackjack. You lose.", false); }
                else if (pbj) { be.hole = false; be.phase = 0; be.busyUntil = now + 40; long pay = bet + rr(bet * 1.2, r); be.schedule(p, pay, 38, "BLACKJACK! +$" + Chips.fmt(pay - bet), true); }
            }
            case "hit" -> {
                if (be.phase != 1) return;
                be.pc = add(be.pc, draw(be, 6, r)); be.pct = add(be.pct, now);
                int t = bjTotal(be.pc);
                if (t > 21) { be.hole = false; be.phase = 0; be.busyUntil = now + 36; be.schedule(p, 0, 34, "Bust with " + t + ". You lose $" + Chips.fmt(be.bet) + ".", false); }
                else if (t == 21) dealerPlay(be, p, now + 10, r);
            }
            case "stand" -> { if (be.phase == 1) dealerPlay(be, p, now, r); }
            case "double" -> {
                if (be.phase != 1 || be.pc.length != 2) return;
                if (!canWager(p, be.bet)) return;
                stake(p, be.bet);
                be.bet *= 2;
                be.pc = add(be.pc, draw(be, 6, r)); be.pct = add(be.pct, now);
                int t = bjTotal(be.pc);
                if (t > 21) { be.hole = false; be.phase = 0; be.busyUntil = now + 36; be.schedule(p, 0, 34, "Doubled and bust. You lose $" + Chips.fmt(be.bet) + ".", false); }
                else dealerPlay(be, p, now + 10, r);
            }
            default -> {}
        }
        be.userAt = now;
        be.sync();
    }

    static void dealerPlay(GameBE be, ServerPlayer p, long start, RandomSource r) {
        long now = be.getLevel().getGameTime();
        be.hole = false;
        long t = start + 10;
        while (bjTotal(be.dc) < 17) { be.dc = add(be.dc, draw(be, 6, r)); be.dct = add(be.dct, t); t += 14; }
        int pt = bjTotal(be.pc), dt = bjTotal(be.dc);
        long ret; String msg; boolean w = false;
        if (dt > 21) { ret = 2L * be.bet; msg = "Dealer busts with " + dt + ". You win +$" + Chips.fmt(be.bet) + "!"; w = true; }
        else if (pt > dt) { ret = 2L * be.bet; msg = pt + " beats " + dt + ". You win +$" + Chips.fmt(be.bet) + "!"; w = true; }
        else if (pt == dt) { ret = be.bet; msg = "Push at " + pt + ". Bet returned."; }
        else { ret = 0; msg = "Dealer " + dt + " beats " + pt + ". You lose $" + Chips.fmt(be.bet) + "."; }
        be.phase = 0; be.busyUntil = t + 6;
        be.schedule(p, ret, (int) (t + 6 - now), msg, w);
    }

    // ------------------------------------------------------------------ craps
    static void craps(GameBE be, ServerPlayer p, CompoundTag args) {
        if (be.busy()) { say(p, "Dice are in the air...", ChatFormatting.GRAY); return; }
        Map<String, Integer> bets = parseBets(args);
        long total = 0;
        for (var e : bets.entrySet()) {
            if (!e.getKey().equals("pass") && !e.getKey().equals("field") && !e.getKey().equals("seven")) return;
            total += e.getValue();
        }
        int newPass = bets.getOrDefault("pass", 0);
        if (be.v[2] != 0 && newPass > 0) { say(p, "The pass line bet is already riding on point " + be.v[2] + ".", ChatFormatting.RED); bets.remove("pass"); total -= newPass; newPass = 0; }
        if (total == 0 && be.v[2] == 0) { say(p, "Place a bet first.", ChatFormatting.RED); return; }
        if (total > 20000) { say(p, "Table limit is $20,000 per roll.", ChatFormatting.RED); return; }
        if (total > 0 && !canWager(p, total)) return;
        RandomSource r = be.getLevel().random;
        if (total > 0) stake(p, total);
        int d1 = r.nextInt(6) + 1, d2 = r.nextInt(6) + 1, s = d1 + d2;
        long gross = 0, risked = total;
        StringBuilder sb = new StringBuilder("Rolled " + s + ". ");
        int field = bets.getOrDefault("field", 0), seven = bets.getOrDefault("seven", 0);
        if (field > 0) {
            if (s == 2) gross += 3L * field; else if (s == 12) gross += 4L * field;
            else if (s == 3 || s == 4 || s == 9 || s == 10 || s == 11) gross += 2L * field;
        }
        if (seven > 0 && s == 7) gross += 5L * seven;
        boolean w = gross > 0;
        if (be.v[2] == 0) {
            if (newPass > 0) {
                if (s == 7 || s == 11) { gross += 2L * newPass; w = true; sb.append("Pass line wins! "); }
                else if (s == 2 || s == 3 || s == 12) sb.append("Craps, pass line loses. ");
                else { be.v[2] = s; be.passAmt = newPass; sb.append("Point is ").append(s).append(". Roll it again. "); }
            }
        } else {
            if (s == be.v[2]) { gross += 2L * be.passAmt; w = true; sb.append("Point made! Pass line pays. "); be.v[2] = 0; be.passAmt = 0; }
            else if (s == 7) { sb.append("Seven out. Pass line loses. "); be.v[2] = 0; be.passAmt = 0; }
            else sb.append("Point ").append(be.v[2]).append(" still on. ");
        }
        if (gross > 0) sb.append("Collect $").append(Chips.fmt(gross)).append(".");
        else if (risked > 0 && be.v[2] == 0) sb.append("No win.");
        be.v[0] = d1; be.v[1] = d2; be.v[3] = r.nextInt(1000);
        be.t0 = be.getLevel().getGameTime(); be.win = false; be.userAt = be.t0;
        be.schedule(p, gross, GameBE.CRAPS_DUR, sb.toString().trim(), w);
        be.sync();
        be.getLevel().playSound(null, be.getBlockPos(), SoundEvents.BONE_BLOCK_HIT, SoundSource.BLOCKS, 0.9f, 1.2f);
    }

    // ------------------------------------------------------------------ draw poker (jacks or better vs the house)
    static final int[] POKER_PAY = {0, 1, 2, 3, 4, 6, 9, 25, 50, 250};
    static final String[] POKER_NAMES = {"Nothing", "Jacks or Better", "Two Pair", "Three of a Kind", "Straight", "Flush", "Full House", "Four of a Kind", "Straight Flush", "ROYAL FLUSH"};
    public static String[] pokerNames() { return POKER_NAMES; }
    public static int[] pokerPays() { return POKER_PAY; }

    public static int pokerRank(int[] h) {
        int[] cnt = new int[13];
        boolean flush = true;
        for (int c : h) { cnt[c % 13]++; if (c / 13 != h[0] / 13) flush = false; }
        int pairs = 0, trips = 0, quads = 0, jPair = 0;
        for (int i = 0; i < 13; i++) {
            if (cnt[i] == 2) { pairs++; if (i == 0 || i >= 10) jPair = 1; }
            if (cnt[i] == 3) trips++;
            if (cnt[i] == 4) quads++;
        }
        boolean straight = false, royal = false;
        for (int lo = 0; lo <= 9; lo++) {
            boolean ok = true;
            for (int k = 0; k < 5; k++) if (cnt[(lo + k) % 13] != 1) ok = false;
            if (ok && lo <= 8) straight = true;
        }
        if (cnt[0] == 1 && cnt[9] == 1 && cnt[10] == 1 && cnt[11] == 1 && cnt[12] == 1) { straight = true; royal = true; }
        if (straight && flush) return royal ? 9 : 8;
        if (quads == 1) return 7;
        if (trips == 1 && pairs == 1) return 6;
        if (flush) return 5;
        if (straight) return 4;
        if (trips == 1) return 3;
        if (pairs == 2) return 2;
        if (pairs == 1 && jPair == 1) return 1;
        return 0;
    }

    static void poker(GameBE be, ServerPlayer p, String action, CompoundTag args) {
        RandomSource r = be.getLevel().random;
        long now = be.getLevel().getGameTime();
        switch (action) {
            case "deal" -> {
                if (be.phase != 0 || be.busy()) return;
                int bet = args.getInt("bet");
                if (bet < 1 || bet > 5000) { say(p, bet < 1 ? "Place a bet first." : "Table limit is $5,000.", ChatFormatting.RED); return; }
                if (!canWager(p, bet)) return;
                stake(p, bet);
                be.bet = bet; be.shoe = newShoe(1, r); be.win = false; be.holdMask = 0; be.phase = 1; be.v[0] = 0;
                be.pc = new int[5]; be.pct = new long[5];
                for (int i = 0; i < 5; i++) { be.pc[i] = draw(be, 1, r); be.pct[i] = now + 2 + i * 4; }
                be.dc = new int[0]; be.dct = new long[0];
            }
            case "hold" -> { if (be.phase == 1) be.holdMask = args.getInt("mask") & 31; }
            case "draw" -> {
                if (be.phase != 1) return;
                be.holdMask = args.getInt("mask") & 31;
                for (int i = 0; i < 5; i++) if ((be.holdMask & (1 << i)) == 0) { be.pc[i] = draw(be, 1, r); be.pct[i] = now + 2 + i * 3; }
                int rank = pokerRank(be.pc);
                double scale = (1.0 - CasinoConfig.edge()) / 0.975;
                long ret = rank == 0 ? 0 : rr(POKER_PAY[rank] * be.bet * scale, r);
                be.v[0] = rank; be.phase = 0; be.busyUntil = now + 28;
                String msg = rank == 0 ? "No hand. You lose $" + Chips.fmt(be.bet) + "." : POKER_NAMES[rank] + "! Pays $" + Chips.fmt(ret) + (ret > be.bet ? " (+$" + Chips.fmt(ret - be.bet) + ")" : ".");
                be.schedule(p, ret, 26, msg, ret > be.bet);
            }
            default -> {}
        }
        be.userAt = now;
        be.sync();
    }

    // ------------------------------------------------------------------ cashier
    static void cashier(GameBE be, ServerPlayer p, String action, CompoundTag args) {
        long amt = args.getLong("amount");
        if (!CasinoConfig.enabled()) { say(p, "The casino is closed.", ChatFormatting.RED); return; }
        switch (action) {
            case "buy" -> {
                if (amt <= 0 || amt > 1_000_000) return;
                if (!Hooks.charge.charge(p, amt, "Casino chips")) { say(p, "Your bank balance is too low for $" + Chips.fmt(amt) + ".", ChatFormatting.RED); return; }
                Chips.give(p, amt);
                say(p, "Bought $" + Chips.fmt(amt) + " in chips.", ChatFormatting.GOLD);
                be.getLevel().playSound(null, be.getBlockPos(), net.indcomplex.core.ModSounds.CASH_REGISTER.get(), SoundSource.BLOCKS, 0.8f, 1f);
            }
            case "cashout" -> {
                if (Hooks.isWanted.is(p)) { say(p, "Security is watching you. The cage will not cash chips while you are wanted.", ChatFormatting.RED); return; } // heists:
                long have = Chips.total(p);
                long n = amt < 0 ? have : Math.min(amt, have);
                if (n <= 0) { say(p, "You have no chips to cash out.", ChatFormatting.RED); return; }
                if (!Chips.take(p, n)) return;
                Hooks.deposit.deposit(p, n, "Casino cash-out");
                say(p, "Cashed out $" + Chips.fmt(n) + " to your bank account.", ChatFormatting.GOLD);
                be.getLevel().playSound(null, be.getBlockPos(), net.indcomplex.core.ModSounds.CASH_REGISTER.get(), SoundSource.BLOCKS, 0.8f, 1.3f);
            }
            default -> {}
        }
    }

    // ------------------------------------------------------------------ dispatch
    public static void act(GameBE be, ServerPlayer p, String action, CompoundTag args) {
        if (!CasinoConfig.enabled()) { say(p, "The casino is closed.", ChatFormatting.RED); return; }
        if (action.equals("leave")) { if (p.getUUID().equals(be.user)) be.user = null; return; }
        if (be.kind() != GameKind.CASHIER && be.taken(p)) return;
        be.user = p.getUUID(); be.userName = p.getGameProfile().getName();
        switch (be.kind()) {
            case CASHIER -> cashier(be, p, action, args);
            case ROULETTE -> { if (action.equals("spin")) roulette(be, p, args); }
            case BLACKJACK -> blackjack(be, p, action, args);
            case CRAPS -> { if (action.equals("roll")) craps(be, p, args); }
            case POKER -> poker(be, p, action, args);
            default -> {}
        }
        CasinoNet.refresh(p, be);
    }
}
