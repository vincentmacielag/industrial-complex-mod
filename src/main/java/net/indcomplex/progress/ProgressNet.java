/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.progress;

import net.indcomplex.clients.ClientData;
import net.indcomplex.clients.ClientOrders;
import net.indcomplex.clients.Clients;
import net.indcomplex.clients.Customers;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/** The Progress app: one snapshot on open and after each button. */
public final class ProgressNet {
    private ProgressNet() {}

    public static Consumer<CompoundTag> clientHandler = d -> {};

    public record Act(String action, int id, String goal) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(Reg.id("progress_act"));
        public static final StreamCodec<FriendlyByteBuf, Act> CODEC = StreamCodec.of(
                (b, p) -> { b.writeUtf(p.action, 32); b.writeVarInt(p.id); b.writeUtf(p.goal, 64); },
                b -> new Act(b.readUtf(32), b.readVarInt(), b.readUtf(64)));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Snap(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Snap> TYPE = new Type<>(Reg.id("progress_snap"));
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
        if (!Progress.on()) { p.sendSystemMessage(net.minecraft.network.chat.Component.literal("Progress is switched off.")); return; }
        String note = switch (a.action()) {
            case "claim" -> Goals.claim(p, a.goal());
            case "apply" -> Marks.apply(p, a.goal());
            case "audit" -> Marks.startAudit(p, a.goal());
            case "drawers" -> { Cabinets.open(p); yield "-"; }
            case "rstart" -> Research.start(p, a.goal());
            case "rgive" -> Research.give(p, a.goal());
            case "rcancel" -> Research.cancel(p, a.goal());
            case "accept" -> Regulars.take(p, a.id(), true);
            case "decline" -> Regulars.take(p, a.id(), false);
            case "cancel" -> Regulars.cancel(p, a.id());
            default -> null;
        };
        if ("-".equals(note)) return;   // the drawers are open: no new Progress screen over them
        Levels.refresh(p.server, p.getUUID(), false);
        CompoundTag t = snapshot(p);
        if (note != null) t.putString("note", note);
        PacketDistributor.sendToPlayer(p, new Snap(t));
    }

    static void open(ServerPlayer p, String tab) {
        Levels.refresh(p.server, p.getUUID(), false);
        CompoundTag t = snapshot(p);
        t.putString("tab", tab);
        PacketDistributor.sendToPlayer(p, new Snap(t));
    }

    static CompoundTag snapshot(ServerPlayer p) {
        var s = p.server;
        ProgressData d = ProgressData.get(s);
        Set<UUID> who = ProgressData.members(s, p.getUUID());
        CompoundTag t = new CompoundTag();
        int level = (int) Math.max(1, d.best(who, "level"));
        t.putInt("level", level);
        t.putString("levelName", Levels.NAMES[level]);
        t.putString("totals", Money.fmt(d.best(who, "money")) + " delivered, " + d.best(who, "orders") + " orders, " + d.best(who, "parts") + " parts");
        ListTag needs = new ListTag();
        if (level < 5) {
            t.putString("next", Levels.NAMES[level + 1]);
            for (var n : Levels.needs(level + 1, d.best(who, "money"), Levels.shop(s, who))) {
                CompoundTag x = new CompoundTag(); x.putString("text", n.text()); x.putBoolean("ok", n.ok()); needs.add(x);
            }
        }
        t.put("needs", needs);

        CompoundTag got = d.player(p.getUUID()).getCompound("goals");
        ListTag goals = new ListTag();
        for (var g : Goals.ALL) {
            CompoundTag x = new CompoundTag();
            x.putString("id", g.id()); x.putString("name", g.name()); x.putString("hint", g.hint()); x.putInt("tier", g.tier()); x.putBoolean("got", got.contains(g.id()));
            x.putBoolean("claimed", Goals.claimed(s, p.getUUID(), g.id()));
            goals.add(x);
        }
        t.put("goals", goals);

        String seller = ClientOrders.seller(p);
        ListTag offers = new ListTag();
        for (var tag : Regulars.shop(d, seller).getList("offers", 10)) {
            CompoundTag o = (CompoundTag) tag, x = new CompoundTag();
            int rounds = o.getInt("rounds");
            x.putInt("id", o.getInt("id"));
            x.putString("title", Regulars.name(o.getString("issuer")) + ": " + o.getInt("qty") + "x " + Prices.nice(o.getString("item")));
            x.putString("terms", rounds == 1 ? Money.fmt(o.getLong("price")) + ", deliver within 1 hour online"
                    : Money.fmt(o.getLong("price")) + " x " + rounds + ", grade B or better, +" + (rounds >= 8 ? 10 : 6) + "% at the end");
            offers.add(x);
        }
        t.put("offers", offers);
        t.putBoolean("commit", Regulars.mayCommit(p, seller));

        ListTag deals = new ListTag();
        CompoundTag all = d.root.getCompound("deals");
        ContractBoard b = ContractBoard.get(s);
        for (String k : all.getAllKeys()) {
            CompoundTag deal = all.getCompound(k);
            var c = b.find(Integer.parseInt(k));
            if (c == null || c.state != ContractBoard.S_AWARDED || !deal.getString("seller").equals(seller)) continue;
            CompoundTag x = new CompoundTag();
            x.putInt("id", c.id);
            x.putString("title", "#" + c.id + " " + Regulars.name(c.issuer) + ": " + c.qty + "x " + Prices.nice(c.item));
            x.putString("terms", Money.fmt(c.winBid) + (deal.getInt("rounds") > 1 ? ", delivery " + deal.getInt("round") + " of " + deal.getInt("rounds") : "")
                    + ", " + Math.max(0, (c.deliverBy - net.indcomplex.economy.Bank.now(s)) / 1200) + " min left, hand in on the Contracts tab");
            deals.add(x);
        }
        t.put("deals", deals);

        ListTag cust = new ListTag();
        for (String issuer : Regulars.ISSUERS) {
            int trust = Regulars.trust(d, who, issuer), l = Regulars.level(trust);
            cust.add(row(Regulars.name(issuer), Regulars.LEVELS[l], trust, l < 4 ? Regulars.NEED[l + 1] : 0, Regulars.BONUS[l]));
        }
        if (Clients.on()) {   // the electronics customers, from their own records
            ClientData cd = ClientData.get(s);
            for (var c : Customers.ALL.values()) {
                int trust = ClientOrders.trust(cd, seller, c.id());
                if (trust <= 0) continue;
                int l = ClientOrders.level(trust);
                cust.add(row(c.name() + " (electronics)", ClientOrders.LEVELS[l], trust, 0, 0));
            }
        }
        t.put("customers", cust);
        t.put("marks", marks(p, who));
        t.put("research", research(p, who));
        return t;
    }

    private static CompoundTag line(String title, String sub, int color) {
        CompoundTag x = new CompoundTag();
        x.putString("title", title); x.putString("sub", sub); x.putInt("color", color);
        return x;
    }

    private static CompoundTag button(CompoundTag x, String label, String action, String arg) {
        String n = x.contains("b") ? "2" : "";
        x.putString("b" + n, label); x.putString("a" + n, action); x.putString("g" + n, arg);
        return x;
    }

    private static ListTag marks(ServerPlayer p, Set<UUID> who) {
        var s = p.server;
        ListTag out = new ListTag();
        var cab = Cabinets.near(p);
        CompoundTag head = line(cab == null ? "No Records Cabinet here" : "Your Records Cabinet", cab == null ? "Place one and right-click it (sold by Hartmann Machine Tools)." : "Tools and samples go in its drawers.", 0xFFFFFFFF);
        if (cab != null) button(head, "Drawers", "drawers", "");
        out.add(head);
        for (var m : Marks.ALL) {
            boolean has = Marks.has(s, p.getUUID(), m.id());
            CompoundTag a = Marks.application(s, who, m.id());
            CompoundTag h = line(m.name() + (has ? " - held" : a != null ? " - applied" : ""), has ? "Certified orders are open to you on the Contracts tab." : "Audit fee " + Money.fmt(m.fee()) + ". Opens " + m.name() + " orders.", has ? 0xFF86EFAC : 0xFFFCD34D);
            if (!has && cab != null) button(h, a == null ? "Apply" : "Audit", a == null ? "apply" : "audit", m.id());
            out.add(h);
            if (has) continue;
            if (a == null) for (var n : Marks.needs(s, who, m, cab)) out.add(line((n.ok() ? "[x] " : "[ ] ") + n.text(), "", n.ok() ? 0xFF86EFAC : 0xFFD1D5DB));
            else {
                int[] n = cab == null ? new int[2] : Marks.samples(cab, a.getString("key"));
                out.add(line("Samples in the cabinet: " + n[0] + " of " + m.samples(), "Needed: " + Marks.sampleText(m), 0xFFD1D5DB));
                if (a.contains("ends")) out.add(line("The auditor is looking...", "About a minute.", 0xFF93C5FD));
                else if (a.contains("fail")) out.add(line("Last audit failed", a.getString("fail"), 0xFFFCA5A5));
            }
        }
        return out;
    }

    private static ListTag research(ServerPlayer p, Set<UUID> who) {
        var s = p.server;
        ListTag out = new ListTag();
        out.add(line("Research", "Start at a Research Desk, then use a part on a test block. At least one test goes on the block of the branch: Materials Tester, Cutting Rig, Propulsion Cell, Plasma Cell or Vacuum Chamber.", 0xFFFFFFFF));
        long now = System.currentTimeMillis();
        for (var n : Research.ALL) {
            if (!Research.shown(n) && Research.project(s, who, n.id()) == null) continue;
            String title = Research.BRANCHES[n.branch()] + ": " + n.name();
            String key = Research.key(s, who, n.id());
            CompoundTag t = Research.project(s, who, n.id()), row;
            StringBuilder parts = new StringBuilder();
            for (var part : n.parts()) parts.append(parts.isEmpty() ? "" : ", ").append(t == null ? "" : t.getCompound("parts").getInt(part.item()) + "/").append(part.count()).append(' ').append(Prices.nice(part.item()));
            if (Research.has(s, p.getUUID(), n.id())) row = line(title + " - done", n.gives(), 0xFF86EFAC);
            else if (t != null) {
                int[] c = Research.tests(t, n, now);
                row = line(title + (t.contains("ends") ? " - " + Math.max(1, (t.getLong("ends") - now + 59_999) / 60_000) + " min left" : " - tests " + c[0] + "/" + Research.TESTS[n.tier()]),
                        parts.toString(), 0xFF93C5FD);
                if (key.startsWith(p.getUUID().toString())) {
                    if (!t.contains("ends")) button(row, "Give", "rgive", n.id());
                    button(row, "Stop", "rcancel", n.id());
                }
            } else {
                String why = Research.locked(s, who, n);
                row = line(title, (why == null ? "" : "Locked: " + why + ". ") + Money.fmt(Research.CASH[n.tier()]) + ", " + parts + ", " + Research.TESTS[n.tier()] + " tests, "
                        + Research.MINUTES[n.tier()] + " min. " + n.gives() + ".", why == null ? 0xFFFCD34D : 0xFF9CA3AF);
                if (why == null) button(row, "Start", "rstart", n.id());
            }
            out.add(row);
        }
        return out;
    }

    private static CompoundTag row(String name, String level, int trust, int next, int bonus) {
        CompoundTag x = new CompoundTag();
        x.putString("name", name); x.putString("level", level); x.putInt("trust", trust); x.putInt("next", next); x.putInt("bonus", bonus);
        return x;
    }
}
