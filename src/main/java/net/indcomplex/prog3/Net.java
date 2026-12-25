/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.prog3;

import net.indcomplex.core.Reg;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.UUID;
import java.util.function.Consumer;

/** The Skills, Crew, Rivals, Loan and Projects tabs. The server writes every row, so the price shown is the price charged. */
public final class Net {
    private Net() {}

    public static final String[] TABS = {"skills", "crew", "rivals", "loan", "projects"};
    public static Consumer<CompoundTag> clientHandler = d -> {};

    public record Act(String tab, String action, String arg) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(Reg.id("careers_act"));
        public static final StreamCodec<FriendlyByteBuf, Act> CODEC = StreamCodec.of(
                (b, p) -> { b.writeUtf(p.tab, 16); b.writeUtf(p.action, 16); b.writeUtf(p.arg, 64); },
                b -> new Act(b.readUtf(16), b.readUtf(16), b.readUtf(64)));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Snap(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Snap> TYPE = new Type<>(Reg.id("careers_snap"));
        public static final StreamCodec<FriendlyByteBuf, Snap> CODEC = StreamCodec.of((b, p) -> b.writeNbt(p.data), b -> {
            CompoundTag t = b.readNbt();
            return new Snap(t == null ? new CompoundTag() : t);
        });
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1").optional();
        r.playToClient(Snap.TYPE, Snap.CODEC, (p, ctx) -> clientHandler.accept(p.data()));
        r.playToServer(Act.TYPE, Act.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) handle(sp, p);
        });
    }

    private static void handle(ServerPlayer p, Act a) {
        if (!Careers.on()) { p.sendSystemMessage(Component.literal("This part of Progress is switched off.")); return; }
        open(p, a.tab(), run(p, a.action(), a.arg()));
    }

    static String run(ServerPlayer p, String action, String arg) {
        return switch (action) {
            case "course" -> Workers.course(p, arg);
            case "foreman" -> Workers.promote(p, arg);
            case "buy" -> Rivals.buy(p, arg);
            case "borrow" -> Loans.ask(p, num(arg));
            case "confirm" -> Loans.confirm(p);
            case "repay" -> Loans.repay(p, num(arg));
            case "giveback" -> Loans.giveBack(p);
            case "start" -> Projects.start(p, (int) num(arg));
            case "deliver" -> Projects.deliver(p, (int) num(arg));
            case "cancel" -> Projects.cancel(p, (int) num(arg));
            case "helper" -> { String[] a = arg.split(" ", 2); yield a.length < 2 ? null : Projects.addHelper(p, (int) num(a[0]), a[1]); }
            case "trophy" -> trophy(p, arg);
            default -> null;
        };
    }

    private static long num(String s) { try { return Long.parseLong(s); } catch (NumberFormatException e) { return -1; } }

    private static String trophy(ServerPlayer p, String what) {
        var s = p.server;
        UUID u = p.getUUID();
        for (int i = 0; i < Skills.IDS.length; i++)
            if (what.equals("skill" + i) && Skills.level(s, u, i) >= 10) return Careers.trophy(p, 2, "Master of " + Skills.NAMES[i]);
        for (int t = 0; t < 3; t++) {
            CompoundTag pr = Projects.of(s, u, t);
            if (what.equals("project" + t) && pr != null && Projects.done(pr)) return Careers.trophy(p, t == 0 ? 2 : 3, Projects.NAMES[t]);
        }
        if (what.equals("rival") && !Rivals.owned(s, u).isEmpty()) return Careers.trophy(p, 2, "Rival bought");
        if (what.equals("loan") && Loans.rec(s, u).getInt("repaid") > 0) return Careers.trophy(p, 2, "Loan paid off");
        return "Not earned yet.";
    }

    static void open(ServerPlayer p, String tab, String note) {
        CompoundTag t = snapshot(p, tab);
        if (note != null) t.putString("note", note);
        PacketDistributor.sendToPlayer(p, new Snap(t));
    }

    private static CompoundTag row(ListTag rows, String title, String sub, int color) {
        CompoundTag r = new CompoundTag();
        r.putString("title", title); r.putString("sub", sub); r.putInt("color", color); r.putInt("bar", -1);
        rows.add(r);
        return r;
    }

    private static void button(CompoundTag r, String label, String action, String arg) {
        String n = r.contains("b1") ? "2" : "1";
        r.putString("b" + n, label); r.putString("a" + n, action); r.putString("g" + n, arg);
    }

    private static final int WHITE = 0xFFE5E7EB, GOLD = 0xFFFCD34D, GREEN = 0xFF86EFAC, GREY = 0xFF9CA3AF, BLUE = 0xFF93C5FD;

    static CompoundTag snapshot(ServerPlayer p, String tab) {
        CompoundTag t = new CompoundTag();
        ListTag rows = new ListTag();
        t.putString("tab", tab);
        t.put("rows", rows);
        var s = p.server;
        UUID u = p.getUUID();
        switch (tab) {
            case "crew" -> crew(p, rows);
            case "rivals" -> {
                String no = Rivals.why(s, u);
                row(rows, "Rival shops", no == null ? "You may buy one out. It then pays you while you play." : "To buy one out: " + no, GOLD);
                for (int i = 0; i < Rivals.IDS.length; i++) {
                    String id = Rivals.IDS[i];
                    CompoundTag r = row(rows, Rivals.name(s, id, id) + "  (size " + Rivals.size(s, id) + " of 5)", "Strong in " + Rivals.goodAt(i) + ". Beat players "
                            + Rivals.rec(s, id).getInt("beat") + " times, lost " + Rivals.rec(s, id).getInt("lost") + ". Price " + Money.fmt(Rivals.price(s, id))
                            + ", pays " + Money.fmt(Math.round(Rivals.price(s, id) * 0.005)) + " per 20 min.", WHITE);
                    if (no == null) button(r, "Buy", "buy", id);
                }
                for (CompoundTag o : Rivals.owned(s, u)) row(rows, "Yours: " + o.getString("name"), "Pays " + Money.fmt(Rivals.incomePer(o)) + " per 20 minutes of play.", GREEN);
                if (!Rivals.owned(s, u).isEmpty()) button(row(rows, "Trophy: Rival bought", "", GOLD), "Trophy", "trophy", "rival");
            }
            case "loan" -> loan(p, rows);
            case "projects" -> projects(p, rows);
            default -> {
                for (int i = 0; i < Skills.IDS.length; i++) {
                    int l = Skills.level(s, u, i);
                    long xp = Skills.xp(s, u, i), from = 100L * l * l, to = 100L * (l + 1) * (l + 1);
                    CompoundTag r = row(rows, Skills.NAMES[i] + ": level " + l + (l >= 10 ? " (master)" : "  " + xp + " / " + to + " XP"), Skills.nextPerk(i, l), l > 0 ? GREEN : WHITE);
                    r.putInt("bar", l >= 10 ? 100 : (int) ((xp - from) * 100 / (to - from)));
                    if (l >= 10) button(r, "Trophy", "trophy", "skill" + i);
                }
                row(rows, "How to gain", "Make parts (new jobs count most) and deliver orders. Speed from skill and crew is at most +50%.", GREY);
            }
        }
        return t;
    }

    private static void crew(ServerPlayer p, ListTag rows) {
        var list = Workers.mine(p);
        row(rows, "Your crew (" + list.size() + " nearby)", "Workers learn by working. A course raises one grade in 20 minutes. Firing loses it.", GOLD);
        if (list.isEmpty()) row(rows, "No hired worker is loaded.", "Hire at the Machinists Hall, or come closer to your shop.", GREY);
        long now = p.server.overworld().getGameTime();
        for (IndustrialNpc n : list) {
            int g = Workers.grade(n);
            double units = Workers.tag(n).getDouble("units");
            long end = Workers.tag(n).getLong("courseEnd");
            String effect = switch (n.role()) {
                case "machinist", "welder", "aircraft_tech" -> "machine +" + 3 * g + "% speed";
                case "loader" -> "carries " + (16 + 8 * g) + " a trip";
                case "hauler" -> "walks +" + 5 * g + "%";
                default -> "sells " + (64 + 16 * g) + " a round";
            };
            String sub = effect + (g < 4 ? ". " + (int) units + " / " + Workers.UNITS[g + 1] + " to " + Workers.GRADES[g + 1] : ". Fully trained")
                    + (end > now ? ". On a course, " + (end - now) / 1200 + " min left" : "");
            CompoundTag r = row(rows, n.npcName() + " (" + n.role().replace('_', ' ') + "): " + Workers.GRADES[g] + (Workers.foreman(n) ? ", Foreman" : ""), sub, Workers.foreman(n) ? BLUE : WHITE);
            r.putInt("bar", g < 4 ? (int) Math.min(100, (units - Workers.UNITS[g]) * 100 / (Workers.UNITS[g + 1] - Workers.UNITS[g])) : 100);
            if (g < 4 && end <= now) button(r, Money.fmt(Workers.COURSE[g + 1]), "course", n.getStringUUID());
            if (Workers.foreman(n)) button(r, "Demote", "foreman", n.getStringUUID());
            else if (g >= 2) button(r, "Lead $5k", "foreman", n.getStringUUID());
        }
        row(rows, "Buttons", "The $ button buys the next course. Lead $5k makes a Skilled worker foreman: 2x wage, leads 6 within 24 blocks.", GREY);
        row(rows, "Foreman", "His section learns 1.5x as fast, works one grade higher, and he fills empty insert slots from a chest by the machine.", GREY);
    }

    private static void loan(ServerPlayer p, ListTag rows) {
        var s = p.server;
        UUID u = p.getUUID();
        long owed = Loans.owed(s, u), credit = Loans.credit(s, u), own = EconData.get(s).balance(u);
        int score = Loans.scoreOf(s, u), pct = Loans.fee(score);
        row(rows, "First Industrial Bank. Your score: " + score, "300 to 850: up with reputation, deliveries and paid loans; down with failed orders.", GOLD);
        row(rows, "The terms", "Store credit, not cash. One fee. No interest, no due date, nothing is seized.", WHITE);
        row(rows, "Paying back", "20% of your pay and sales, and all dividends and property or construction refunds, go to the loan.", WHITE);
        row(rows, "Credit pays for", "Supplies, property, land and construction you buy yourself. Not exchange, shares, casino or transfers.", WHITE);
        if (owed > 0) {
            row(rows, "You owe " + Money.fmt(owed), "Unused credit: " + Money.fmt(credit) + ". Your money: " + Money.fmt(own), BLUE);
            if (own >= 1) {
                button(row(rows, "Pay " + Money.fmt(Math.min(owed, 1000)), "From your own account.", WHITE), "Pay", "repay", "1000");
                button(row(rows, "Pay all you can: " + Money.fmt(Math.min(owed, own)), "From your own account.", WHITE), "Pay", "repay", Long.toString(owed));
            }
            if (credit > 0) button(row(rows, "Return unused credit " + Money.fmt(credit), "Comes off what you owe. The fee stays.", WHITE), "Return", "giveback", "");
        } else if (!Loans.open(s, u)) row(rows, "Not open yet", "The bank lends after 3 delivered orders or 12 reputation.", GREY);
        else if (pct < 0) row(rows, "Refused", "Your score must be 450 or more.", GREY);
        else {
            long max = Loans.limit(EconData.get(s).tier(u), score);
            if (Loans.asked(u) > 0) button(row(rows, "Confirm: borrow " + Money.fmt(Loans.asked(u)), "You repay " + Money.fmt(Loans.asked(u) + Math.round(Loans.asked(u) * pct / 100.0)) + ".", GOLD), "Confirm", "confirm", "");
            for (long amount : new long[] {max, max / 2, max / 4})
                if (amount > 0) button(row(rows, "Borrow " + Money.fmt(amount), "Fee " + pct + "% = " + Money.fmt(Math.round(amount * pct / 100.0)) + ". You repay " + Money.fmt(amount + Math.round(amount * pct / 100.0)) + ".", GREEN), "Borrow", "borrow", Long.toString(amount));
        }
        if (Loans.rec(s, u).getInt("repaid") > 0) button(row(rows, "Trophy: Loan paid off", "", GOLD), "Trophy", "trophy", "loan");
    }

    private static void projects(ServerPlayer p, ListTag rows) {
        var s = p.server;
        UUID u = p.getUUID();
        for (int type = 0; type < 3; type++) {
            CompoundTag pr = Projects.of(s, u, type);
            String id = pr == null ? "" : Integer.toString(pr.getInt("id"));
            if (pr == null) {
                String no = Projects.gate(s, u, type);
                int[] size = Designs.SIZE[type];
                CompoundTag r = row(rows, Projects.NAMES[type] + ": permit " + Money.fmt(Projects.PERMIT[type]), no != null ? no
                        : "Stand on open wild ground, face the " + size[0] + "x" + size[1] + " area you want, press Start.", no == null ? GOLD : GREY);
                if (no == null) button(r, "Start", "start", Integer.toString(type));
                continue;
            }
            BlockPos board = BlockPos.of(pr.getLong("board"));
            int stage = pr.getInt("stage");
            if (Projects.done(pr)) {
                CompoundTag r = row(rows, Projects.NAMES[type] + ": finished", "Earns " + Money.fmt(Projects.income(pr)) + " per 20 minutes of play, shared by what each delivered. Board at " + board.toShortString(), GREEN);
                button(r, "Trophy", "trophy", "project" + type);
                continue;
            }
            CompoundTag head = row(rows, Projects.NAMES[type] + " stage " + (stage + 1) + " of 4: " + Projects.STAGE_NAMES[type][stage], "Board at " + board.toShortString() + ". Then it earns " + Money.fmt(Projects.income(pr)) + " per 20 min.", GOLD);
            head.putInt("bar", stage * 25);
            if (Projects.EVENTS[type] > 0 && stage == 3) row(rows, (type == 1 ? "Satellite launches " : "Moon cargo landings at your base ") + pr.getInt("events") + " of " + Projects.EVENTS[type], "Counts from the start of this stage.", WHITE);
            else {
                button(head, "Hand in", "deliver", id);
                for (var n : Projects.needs(type, stage)) {
                    int have = pr.getCompound("have").getInt(n.key());
                    CompoundTag r = row(rows, "  " + Prices.nice(BuiltInRegistries.ITEM.getKey(n.item()).toString()) + "  " + have + " / " + n.count(), "", have >= n.count() ? GREEN : WHITE);
                    r.putInt("bar", have * 100 / n.count());
                }
            }
            if (pr.getUUID("owner").equals(u)) {
                for (ServerPlayer other : s.getPlayerList().getPlayers())
                    if (other != p && !Projects.member(s, pr, other.getUUID())) button(row(rows, "Add " + other.getGameProfile().getName() + " as a helper", "They can deliver and get their share.", BLUE), "Add", "helper", id + " " + other.getGameProfile().getName());
                if (stage == 0 && pr.getCompound("contrib").isEmpty()) button(row(rows, "Cancel " + Projects.NAMES[type], "Permit paid back. Only before anything is delivered.", GREY), "Cancel", "cancel", id);
            }
        }
    }
}
