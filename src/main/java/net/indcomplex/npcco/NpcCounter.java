/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.npcco;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Catalog;
import net.indcomplex.economy.Contracts;
import net.indcomplex.economy.EconNet;
import net.indcomplex.economy.Prices;
import net.indcomplex.economy.Saturation;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.*;

final class NpcCounter {
    private NpcCounter() {}

    static final double ASK = 1.15, BATCH = 1.10, PAY = 0.9;
    private static final int MAX_ORDERS = 3, SELL_MOST = 64;

    /** Dearest price of one any shop asks today; 0 = nobody sells it, so neither do we. */
    static long dearest(String id, long day) {
        long top = 0;
        for (String s : Catalog.suppliers()) top = Math.max(top, Catalog.unit(s, id, day, 1));
        return top;
    }
    static long ask(String id, long day) { long d = dearest(id, day); return d <= 0 ? 0 : (long) Math.ceil(d * ASK); }
    static long batch(String id, long day, int qty) { long d = dearest(id, day); return d <= 0 ? 0 : (long) Math.ceil(d * BATCH * qty); }
    /** What we pay for one of this stack: 0.9x the lowest buyer; 0 = not buying. */
    static long pay(String id, long day, ItemStack stack) {
        var bids = Prices.bids(id, day, stack, "");
        if (bids.isEmpty()) return 0;
        return (long) Math.floor(bids.get(bids.size() - 1).exact() * PAY);
    }

    private static String money(long v) { return "$" + String.format(Locale.US, "%,d", v); }

    private static MutableComponent button(String label, String command, ChatFormatting color) {
        return Component.literal("[" + label + "]").withStyle(s -> s.withColor(color).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command)));
    }

    private static void say(ServerPlayer p, String s, ChatFormatting c) { p.sendSystemMessage(Component.literal(s).withStyle(c)); }

    static void open(ServerPlayer p, String company) {
        NpcCompanies.Co c = NpcCompanies.ALL.get(company);
        if (c == null) return;
        if (!NpcCompanies.on()) { say(p, "This is switched off on this server right now.", ChatFormatting.GRAY); return; }
        if (Hooks.isWanted.is(p)) { say(p, c.name() + " refuses to deal with you while you are wanted.", ChatFormatting.RED); return; }
        long day = Bank.day(p.server);
        say(p, "== " + c.name() + " (" + c.trade() + ") ==", ChatFormatting.GOLD);
        for (String g : c.goods()) {
            String id = Prices.ind(g);
            if (!Prices.exists(id)) continue;
            long ask = ask(id, day), pay = pay(id, day, ItemStack.EMPTY);
            if (ask <= 0 && pay <= 0) continue;
            MutableComponent line = Component.literal(Prices.nice(id) + "  ");
            if (ask > 0) line.append(Component.literal("buy " + money(ask) + " ")).append(button("1", "/indcco buy " + c.id() + " " + g + " 1", ChatFormatting.GREEN))
                    .append(button("16", "/indcco buy " + c.id() + " " + g + " 16", ChatFormatting.GREEN));
            if (pay > 0) line.append(Component.literal("  we pay " + money(pay) + " ")).append(button("sell", "/indcco sell " + c.id() + " " + g, ChatFormatting.YELLOW));
            p.sendSystemMessage(line);
        }
        MutableComponent more = button("Our orders", "/indcco orders " + c.id(), ChatFormatting.AQUA);
        NpcCompanies.Hire h = c.hire();
        if (h != null) {
            long cost = batch(Prices.ind(h.item()), day, h.qty());
            if (cost > 0) more.append(Component.literal("  ")).append(button(h.label() + ": " + h.qty() + " x " + Prices.nice(Prices.ind(h.item())) + " for " + money(cost)
                    + ", ready in " + Math.max(1, h.ticks() / 1200) + " min", "/indcco hire " + c.id(), ChatFormatting.LIGHT_PURPLE));
        }
        p.sendSystemMessage(more);
        long now = p.server.overworld().getGameTime();
        for (NpcData.Order o : NpcData.get(p.server).orders) {
            if (!o.who.equals(p.getUUID()) || !o.company.equals(c.id())) continue;
            MutableComponent line = Component.literal("Your batch: " + o.qty + " x " + Prices.nice(o.item) + ", ");
            if (now >= o.readyAt) line.append(button("collect", "/indcco collect " + c.id(), ChatFormatting.GREEN));
            else line.append(Component.literal("ready in " + Math.max(1, (o.readyAt - now + 1199) / 1200) + " min"));
            p.sendSystemMessage(line);
        }
    }

    /** Runs the action only for a player standing at this company's counter. */
    private static int at(CommandSourceStack src, String company, java.util.function.BiConsumer<ServerPlayer, NpcCompanies.Co> what) {
        if (!(src.getEntity() instanceof ServerPlayer p)) return 0;
        NpcCompanies.Co c = NpcCompanies.ALL.get(company);
        if (c == null || !NpcCompanies.on()) return 0;
        if (Hooks.isWanted.is(p)) { say(p, c.name() + " refuses to deal with you while you are wanted.", ChatFormatting.RED); return 0; }
        if (p.isSpectator() || NpcBuildings.counterNear(p, company) == null) { say(p, "Stand at the " + c.name() + " counter for that.", ChatFormatting.GRAY); return 0; }
        what.accept(p, c);
        return 1;
    }

    static void commands(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("indcco")
                .then(Commands.literal("buy").then(Commands.argument("company", StringArgumentType.word()).then(Commands.argument("item", StringArgumentType.word())
                        .then(Commands.argument("qty", IntegerArgumentType.integer(1, 64)).executes(x -> {
                            String item = StringArgumentType.getString(x, "item");
                            int qty = IntegerArgumentType.getInteger(x, "qty");
                            return at(x.getSource(), StringArgumentType.getString(x, "company"), (p, c) -> buy(p, c, item, qty));
                        })))))
                .then(Commands.literal("sell").then(Commands.argument("company", StringArgumentType.word()).then(Commands.argument("item", StringArgumentType.word()).executes(x -> {
                    String item = StringArgumentType.getString(x, "item");
                    return at(x.getSource(), StringArgumentType.getString(x, "company"), (p, c) -> sell(p, c, item));
                }))))
                .then(Commands.literal("orders").then(Commands.argument("company", StringArgumentType.word()).executes(x ->
                        at(x.getSource(), StringArgumentType.getString(x, "company"), (p, c) -> EconNet.open(p, "contracts", c.id(), true)))))
                .then(Commands.literal("hire").then(Commands.argument("company", StringArgumentType.word()).executes(x ->
                        at(x.getSource(), StringArgumentType.getString(x, "company"), NpcCounter::hire))))
                .then(Commands.literal("collect").then(Commands.argument("company", StringArgumentType.word()).executes(x ->
                        at(x.getSource(), StringArgumentType.getString(x, "company"), NpcCounter::collect)))));
    }

    /** How many of this item still fit in the main inventory. */
    private static int room(ServerPlayer p, ItemStack of) {
        int n = 0;
        for (ItemStack s : p.getInventory().items) {
            if (s.isEmpty()) n += of.getMaxStackSize();
            else if (ItemStack.isSameItemSameComponents(s, of)) n += Math.max(0, s.getMaxStackSize() - s.getCount());
        }
        return n;
    }

    private static void give(ServerPlayer p, Item item, int qty) {
        while (qty > 0) {
            ItemStack s = new ItemStack(item, Math.min(qty, new ItemStack(item).getMaxStackSize()));
            qty -= s.getCount();
            if (!p.getInventory().add(s) && !s.isEmpty()) p.drop(s, false);
        }
    }

    private static void buy(ServerPlayer p, NpcCompanies.Co c, String path, int qty) {
        String id = Prices.ind(path);
        if (!c.goods().contains(path) || !Prices.exists(id)) return;
        long day = Bank.day(p.server), ask = ask(id, day);
        if (ask <= 0) { say(p, "Not in stock today.", ChatFormatting.GRAY); return; }
        if (room(p, new ItemStack(Prices.item(id))) < qty) { say(p, "Make room in your inventory first.", ChatFormatting.RED); return; }
        if (!Hooks.charge.charge(p, ask * qty, c.name() + ": " + qty + " x " + Prices.nice(id))) { say(p, "You need " + money(ask * qty) + " in the bank.", ChatFormatting.RED); return; }
        give(p, Prices.item(id), qty);
        say(p, "Bought " + qty + " x " + Prices.nice(id) + " for " + money(ask * qty) + ".", ChatFormatting.GREEN);
    }

    private static void sell(ServerPlayer p, NpcCompanies.Co c, String path) {
        String id = Prices.ind(path);
        if (!c.goods().contains(path) || !Prices.exists(id)) return;
        long day = Bank.day(p.server), total = 0;
        int sold = 0;
        var inv = p.getInventory();
        for (int i = 0; i < inv.items.size() && sold < SELL_MOST; i++) {
            ItemStack s = inv.items.get(i);
            if (!Contracts.matches(s, id, -1)) continue;
            long unit = pay(id, day, s);
            if (unit <= 0) continue;
            int n = Math.min(SELL_MOST - sold, s.getCount());
            s.shrink(n);
            sold += n; total += unit * n;
            Saturation.record(id, day, n);
        }
        if (sold == 0) { say(p, "You have none we would buy.", ChatFormatting.GRAY); return; }
        Hooks.deposit.deposit(p, total, c.name() + ": sold " + sold + " x " + Prices.nice(id));
        say(p, "Sold " + sold + " x " + Prices.nice(id) + " for " + money(total) + ".", ChatFormatting.GREEN);
    }

    private static void hire(ServerPlayer p, NpcCompanies.Co c) {
        NpcCompanies.Hire h = c.hire();
        if (h == null) return;
        String id = Prices.ind(h.item());
        long cost = batch(id, Bank.day(p.server), h.qty());
        if (cost <= 0 || !Prices.exists(id)) { say(p, "We cannot take that order today.", ChatFormatting.GRAY); return; }
        NpcData d = NpcData.get(p.server);
        if (d.orders.stream().filter(o -> o.who.equals(p.getUUID())).count() >= MAX_ORDERS) { say(p, "Collect one of your " + MAX_ORDERS + " open batches first.", ChatFormatting.RED); return; }
        if (!Hooks.charge.charge(p, cost, c.name() + ": " + h.label())) { say(p, "You need " + money(cost) + " in the bank.", ChatFormatting.RED); return; }
        NpcData.Order o = new NpcData.Order();
        o.who = p.getUUID(); o.company = c.id(); o.item = id; o.qty = h.qty();
        o.readyAt = p.server.overworld().getGameTime() + h.ticks();
        d.orders.add(o); d.setDirty();
        say(p, h.label() + " ordered. Collect it at any " + c.name() + " counter in " + Math.max(1, h.ticks() / 1200) + " min.", ChatFormatting.GREEN);
    }

    /** Hands over what fits; the rest stays in the order. */
    private static void collect(ServerPlayer p, NpcCompanies.Co c) {
        MinecraftServer s = p.server;
        NpcData d = NpcData.get(s);
        long now = s.overworld().getGameTime();
        int got = 0, left = 0;
        for (Iterator<NpcData.Order> it = d.orders.iterator(); it.hasNext(); ) {
            NpcData.Order o = it.next();
            if (!o.who.equals(p.getUUID()) || !o.company.equals(c.id()) || now < o.readyAt) continue;
            if (!Prices.exists(o.item)) continue;
            int n = Math.min(o.qty, room(p, new ItemStack(Prices.item(o.item))));
            if (n > 0) { o.qty -= n; d.setDirty(); give(p, Prices.item(o.item), n); got += n; }
            if (o.qty <= 0) it.remove(); else left += o.qty;
        }
        if (got == 0 && left == 0) say(p, "Nothing is ready for you here.", ChatFormatting.GRAY);
        else say(p, "Collected " + got + (left > 0 ? "; " + left + " still waiting, make room and collect again." : "."), ChatFormatting.GREEN);
    }
}
