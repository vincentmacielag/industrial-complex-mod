/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.company;

import net.indcomplex.business.BizData;
import net.indcomplex.business.BizData.Biz;
import net.indcomplex.business.BizOps;
import net.indcomplex.business.Business;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Money;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.UUID;

/** Packets and the /companies command for the Companies app. The server sends a snapshot; the app sends small actions. */
public final class CompanyNet {
    private CompanyNet() {}

    public record State(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(Reg.id("company_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, State::tag, State::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Act(String action, CompoundTag args) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(Reg.id("company_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Act::action, ByteBufCodecs.COMPOUND_TAG, Act::args, Act::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1");
        r.playToClient(State.TYPE, State.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.business.BizClient.companies(p.tag())));
        r.playToServer(Act.TYPE, Act.CODEC, (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> act(sp, p.action(), p.args())); });
    }

    static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("companies").executes(c -> { send(c.getSource().getPlayerOrException(), "", true); return 1; }));
    }

    static void act(ServerPlayer p, String a, CompoundTag g) {
        String msg;
        try { msg = run(p, a, g); }
        catch (Exception ex) { msg = "Something went wrong: " + ex.getMessage(); }
        send(p, msg, false);
    }

    private static String run(ServerPlayer p, String a, CompoundTag g) {
        BizData bd = BizData.get(p.server); EconData ed = EconData.get(p.server); CompanyData cd = CompanyData.get(p.server);
        UUID me = p.getUUID(); long day = Bank.day(p.server); String pn = p.getGameProfile().getName(), id = g.getString("id");
        if (!CompanyModule.on() && !a.equals("select") && !a.equals("unoffer")) return CompanyModule.OFF;   // looking, choosing and withdrawing an offer still work
        String r;
        switch (a) {
            case "select" -> {
                r = BizOps.select(bd, me, id);
                return r != null ? r : "Now showing " + bd.biz.get(id).name + ". Who pays has not changed.";
            }
            case "register" -> {
                r = CompanyOps.register(ed, bd, cd, me, pn, g.getString("name"), g.getInt("color"), g.getString("type"), day);
                if (r != null) return r;
                Biz b = bd.biz.get(BizOps.lastOpenedId);
                Bank.give(p, Business.certificate(b.name));
                return b.name + " is open. " + Money.fmt(BizOps.FEE) + " fee paid. Your wall certificate is in your inventory.";
            }
            case "type" -> {
                r = CompanyOps.setType(ed, bd, cd, me, id, g.getString("type"), day);
                return r != null ? r : "Kind saved.";
            }
            case "logo" -> {
                r = CompanyOps.setLogo(bd, cd, me, id, g.getInt("color"), g.getInt("color2"), g.getString("icon"));
                return r != null ? r : "Logo saved. Frames already on a wall keep the old one.";
            }
            case "cert" -> {
                r = CompanyOps.buyCertificate(ed, bd, me, id, day);
                if (r != null) return r;
                Bank.give(p, Business.certificate(bd.biz.get(id).name));
                return "New certificate in your inventory. " + Money.fmt(CompanyOps.CERTIFICATE_FEE) + " paid.";
            }
            case "putin" -> {   // 042: own money into this company
                r = BizOps.deposit(ed, bd, me, id, g.getLong("n"), day);
                return r != null ? r : Money.fmt(g.getLong("n")) + " of your own money is now in " + bd.biz.get(id).name + ".";
            }
            case "takeout" -> {
                r = BizOps.withdraw(ed, bd, me, id, g.getLong("n"), day);
                return r != null ? r : Money.fmt(g.getLong("n")) + " taken from " + bd.biz.get(id).name + " to your own account.";
            }
            case "move" -> {
                r = net.indcomplex.group.GroupMoney.blockOneSided(bd, cd, me, id, g.getString("to"));
                if (r == null) r = CompanyMove.money(bd, me, id, g.getString("to"), g.getLong("n"), day);
                return r != null ? r : Money.fmt(g.getLong("n")) + " moved to " + bd.biz.get(g.getString("to")).name + ". Partners of that company now share it.";
            }
            case "land" -> {
                Claim.Kind kind = Claim.Kind.values()[Math.floorMod(g.getInt("kind"), Claim.Kind.values().length)];
                r = CompanyMove.property(p.server.overworld(), bd, me, kind, g.getInt("cid"), g.getString("to"), day);
                return r != null ? r : "Moved to " + bd.biz.get(g.getString("to")).name + ". No money changed hands.";
            }
            case "fill" -> {
                r = CompanyOrders.handIn(bd, cd, p, id, g.getLong("day"), g.getInt("n"), day);
                return r != null ? r : "Order filled. The money is in " + bd.biz.get(id).name + ".";
            }
            case "offer" -> {
                ServerPlayer t = p.server.getPlayerList().getPlayerByName(g.getString("name").trim());
                if (t == null) return "That player is not online.";
                long n = g.getLong("n");
                r = CompanySales.offer(bd, cd, PropertyData.get(p.server.overworld()), me, id, t.getUUID(), n, day);
                if (r != null) return r;
                t.sendSystemMessage(Component.literal("[Companies] " + pn + " offers to sell you " + bd.biz.get(id).name + " for " + Money.fmt(n) + ". Open Tablet > Companies to look."));
                return "Offer sent to " + t.getGameProfile().getName() + ". It stays open " + CompanySales.DAYS_OPEN + " game days.";
            }
            case "unoffer" -> {
                r = CompanySales.cancel(bd, cd, me, id);
                return r != null ? r : "Offer withdrawn.";
            }
            case "buy" -> {
                CompanySales.Sale s = cd.sales.get(id);
                UUID seller = s == null ? null : s.seller;
                r = CompanySales.buy(ed, bd, cd, PropertyData.get(p.server.overworld()), me, pn, id, g.getLong("n"), g.getLong("bal"), day);
                if (r != null) return r;
                Bank.tell(p.server, seller, "[Companies] " + pn + " bought " + bd.biz.get(id).name + ". " + Money.fmt(g.getLong("n")) + " is in your own account.", true);
                return bd.biz.get(id).name + " is yours now.";
            }
            default -> { return ""; }
        }
    }

    static CompoundTag snapshot(ServerPlayer p, String msg) {
        BizData bd = BizData.get(p.server); EconData ed = EconData.get(p.server); CompanyData cd = CompanyData.get(p.server);
        UUID me = p.getUUID();
        CompoundTag t = new CompoundTag();
        boolean on = CompanyModule.on();
        t.putBoolean("off", !on);
        t.putString("msg", msg.isEmpty() && !on ? CompanyModule.OFF : msg); t.putLong("own", ed.balance(me)); t.putInt("max", BizData.MAX_PER_PLAYER);
        Biz pay = Business.active(p);
        t.putString("paying", pay == null ? "your own money" : pay.name);
        ListTag l = new ListTag();
        for (Biz b : bd.of(me)) {
            if (b.holding) continue;
            CompoundTag c = new CompoundTag(); CompanyData.Info i = cd.look(b.id);
            c.putString("id", b.id); c.putString("name", b.name); c.putLong("bal", b.balance); c.putInt("role", b.role(me));
            c.putInt("color", b.color); c.putInt("color2", i.color2); c.putString("icon", i.icon); c.putString("type", i.type);
            c.putBoolean("typeSet", i.typeSet); c.putBoolean("sel", b.id.equals(bd.memberOf.get(me)));
            CompoundTag week = new CompoundTag(), all = new CompoundTag();
            for (String line : BizData.BOOK_LINES) {
                week.putLong(line, b.books.getOrDefault(Bank.day(p.server) / 7 + "|" + line, 0L));
                all.putLong(line, b.books.getOrDefault("all|" + line, 0L));
            }
            c.put("week", week); c.put("all", all);
            ListTag orders = new ListTag();
            if (on) for (var o : CompanyOrders.offers(cd, p.server.overworld().getSeed(), b.id, Bank.day(p.server))) {
                if (o.done) continue;
                CompoundTag x = new CompoundTag();
                x.putLong("day", o.day); x.putInt("n", o.n); x.putString("text", CompanyOrders.line(o)); x.putInt("have", CompanyOrders.have(p, o.item)); x.putInt("qty", o.qty);
                x.putLong("left", o.day + CompanyOrders.DAYS_OPEN - Bank.day(p.server));
                orders.add(x);
            }
            c.put("orders", orders);
            CompanySales.Sale sale = cd.sales.get(b.id);
            if (CompanySales.open(sale, Bank.day(p.server))) c.putString("sale", "Offered to " + ed.names.getOrDefault(sale.buyer, "a player") + " for " + Money.fmt(sale.price));
            l.add(c);
        }
        t.put("list", l);
        ListTag offers = new ListTag();
        for (var e : cd.sales.entrySet()) {
            Biz b = bd.biz.get(e.getKey()); CompanySales.Sale s = e.getValue();
            if (b == null || !me.equals(s.buyer) || !CompanySales.open(s, Bank.day(p.server))) continue;
            CompoundTag c = new CompoundTag();
            c.putString("id", b.id); c.putString("name", b.name); c.putLong("price", s.price); c.putLong("bal", b.balance); c.putString("seller", b.nameOf(s.seller));
            offers.add(c);
        }
        t.put("offers", offers);
        t.putInt("fills", Math.max(0, CompanyOrders.DONE_PER_PLAYER_PER_DAY - CompanyOrders.doneToday(cd, me, Bank.day(p.server))));
        ListTag land = new ListTag();
        for (Claim x : CompanyMove.land(PropertyData.get(p.server.overworld()), bd.of(me))) {
            CompoundTag c = new CompoundTag();
            c.putString("biz", x.biz); c.putInt("kind", x.kind.ordinal()); c.putInt("cid", x.id); c.putString("title", CompanyMove.title(x)); c.putBoolean("stuck", !x.heirs.isEmpty());
            land.add(c);
        }
        t.put("land", land);
        return t;
    }

    static void send(ServerPlayer p, String msg, boolean open) {
        CompoundTag t = snapshot(p, msg);
        t.putBoolean("open", open);
        PacketDistributor.sendToPlayer(p, new State(t));
    }
}
