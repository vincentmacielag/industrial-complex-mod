/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.datacenter;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.business.Business;
import net.indcomplex.core.Lanes;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Service contracts: a bonus on top of the hosting pay for keeping so many servers up. Days only count while the owner or a company
 * member is online. A day below the promised uptime pays half; three such days end the contract. Never a fine.
 */
public final class Deals {
    private Deals() {}
    public static final int MAX_DEALS = 3, MAX_MISSES = 3;

    /** What is on offer: servers needed, game days, promised uptime in percent, bonus in percent of those servers' pay. */
    public record Offer(String id, int compute, int storage, int ai, int days, int uptime, int bonus, boolean ups) {
        double perHour() { return (compute * Hosting.COMPUTE_PAY + storage * Hosting.STORAGE_PAY + ai * Hosting.AI_PAY) * bonus / 100.0; }
    }
    public static final List<Offer> OFFERS = List.of(
            new Offer("web", 4, 0, 0, 5, 95, 15, false),
            new Offer("backup", 0, 6, 0, 7, 95, 15, false),
            new Offer("bank", 8, 4, 0, 7, 99, 25, true),
            new Offer("training", 0, 0, 4, 5, 90, 20, false));

    /** One running contract. */
    public static final class Deal {
        public final Offer offer;
        public int days, today, met, misses;
        public double pot;
        public Deal(Offer offer) { this.offer = offer; days = offer.days(); }

        /** So many ticks passed, up or not. Returns the money for a day that ended just now, else 0. */
        public double work(int ticks, boolean up, double bonusPerHour, int ticksPerHour) {
            today += ticks;
            if (up) { met += ticks; pot += bonusPerHour * ticks / ticksPerHour; }
            if (today < Wear.DAY) return 0;
            boolean good = met * 100L >= (long) today * offer.uptime();
            double pay = good ? pot : pot / 2;
            if (!good) misses++;
            days--;
            today = met = 0;
            pot = 0;
            return pay;
        }
        public boolean over() { return days <= 0 || misses >= MAX_MISSES; }
    }

    private static Offer offer(String id) {
        for (Offer o : OFFERS) if (o.id().equals(id) && (o.ai() == 0 || DataCenter.CHIPS)) return o;
        return null;
    }

    /**
     * Advances an owner's contracts over one step. Each contract in the order taken claims its servers from what is up, so one server
     * never serves two. {@code room} = what may still be paid per hour under the cap. Returns the money for days that ended.
     */
    static double step(List<Deal> deals, List<Hosting.Site> sites, int ticks, double room, int ticksPerHour) {
        int c = 0, s = 0, a = 0;
        boolean ups = false;
        for (Hosting.Site site : sites) {
            if (!site.power) continue;
            int rest = site.cooled - site.cooledAi, comp = Math.min(site.compute, rest);
            a += site.cooledAi; c += comp; s += rest - comp;
            ups |= site.upsKw > 0 && site.upsKw >= site.load;
        }
        double pay = 0;
        for (Deal deal : deals) {
            Offer o = deal.offer;
            boolean up = c >= o.compute() && s >= o.storage() && a >= o.ai() && (!o.ups() || ups);
            if (up) { c -= o.compute(); s -= o.storage(); a -= o.ai(); }
            double rate = Math.min(o.perHour(), Math.max(0, room));
            if (up) room -= rate;
            pay += deal.work(ticks, up, rate, ticksPerHour);
        }
        deals.removeIf(Deal::over);
        return pay;
    }

    static ListTag save(Map<UUID, List<Deal>> all) {
        ListTag out = new ListTag();
        all.forEach((owner, list) -> {
            for (Deal d : list) {
                CompoundTag t = new CompoundTag();
                t.putUUID("o", owner); t.putString("id", d.offer.id()); t.putInt("days", d.days); t.putInt("today", d.today);
                t.putInt("met", d.met); t.putInt("miss", d.misses); t.putDouble("pot", d.pot);
                out.add(t);
            }
        });
        return out;
    }

    static void load(ListTag list, Map<UUID, List<Deal>> into) {
        for (Tag raw : list) {
            CompoundTag t = (CompoundTag) raw;
            for (Offer o : OFFERS) {
                if (!o.id().equals(t.getString("id"))) continue;
                Deal d = new Deal(o);
                d.days = t.getInt("days"); d.today = t.getInt("today"); d.met = t.getInt("met"); d.misses = t.getInt("miss"); d.pot = t.getDouble("pot");
                into.computeIfAbsent(t.getUUID("o"), k -> new ArrayList<>()).add(d);
            }
        }
    }

    private static Component name(Offer o) { return Component.translatable("dc.indcomplex.deal." + o.id()); }

    private static MutableComponent button(String key, String command) {
        return Component.translatable("dc.indcomplex." + key).withStyle(s -> s.withColor(0x55ff55).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command)));
    }

    private static UUID ownerFor(ServerPlayer p) {
        Claim c = p.serverLevel() == p.server.overworld() ? PropertyData.get(p.serverLevel()).claimAt(p.getBlockX(), p.getBlockZ()) : null;
        if (c == null || c.owner == null) return p.getUUID();
        if (c.company()) return Business.isMember(c.biz, p.getUUID()) ? Hosting.key(c) : p.getUUID();   // the company's contracts
        return Business.canUse(p.getUUID(), c.owner) ? c.owner : p.getUUID();
    }

    static void list(ServerPlayer p) {
        List<Deal> mine = DcData.get(p.server).deals.getOrDefault(ownerFor(p), List.of());
        for (Deal d : mine)
            p.sendSystemMessage(Component.translatable("dc.indcomplex.deal_running", name(d.offer), d.days, d.misses, MAX_MISSES, Math.round(d.pot))
                    .append(" ").append(button("deal_cancel", "/datacenter cancel " + d.offer.id())));
        for (Offer o : OFFERS) {
            if (offer(o.id()) == null || mine.stream().anyMatch(d -> d.offer == o)) continue;
            p.sendSystemMessage(Component.translatable("dc.indcomplex.deal_offer", name(o), o.compute(), o.storage(), o.ai(), o.days(), o.uptime(), Math.round(o.perHour()),
                            o.ups() ? Component.translatable("dc.indcomplex.deal_ups") : Component.empty())
                    .append(" ").append(button("deal_take", "/datacenter accept " + o.id())));
        }
    }

    private static void change(ServerPlayer p, String id, boolean take) {
        DcData data = DcData.get(p.server);
        UUID owner = ownerFor(p);
        List<Deal> mine = data.deals.computeIfAbsent(owner, k -> new ArrayList<>());
        Offer o = offer(id);
        boolean has = o != null && mine.stream().anyMatch(d -> d.offer == o);
        String say;
        if (o == null || has == take) say = take ? "deal_no" : "deal_none";
        else if (take && mine.size() >= MAX_DEALS) say = "deal_full";
        else {
            if (take) mine.add(new Deal(o)); else mine.removeIf(d -> d.offer == o);
            data.setDirty();
            say = take ? "deal_taken" : "deal_cancelled";
        }
        p.sendSystemMessage(Component.translatable("dc.indcomplex." + say, o == null ? Component.literal(id) : name(o), MAX_DEALS));
    }

    private static int run(CommandSourceStack src, String id, Boolean take) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        if (!Lanes.on("data")) p.sendSystemMessage(Component.translatable("dc.indcomplex.off"));
        else if (take == null) list(p);
        else change(p, id, take);
        return 1;
    }

    static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("datacenter")
                .then(Commands.literal("contracts").executes(c -> run(c.getSource(), "", null)))
                .then(Commands.literal("accept").then(Commands.argument("name", StringArgumentType.word())
                        .executes(c -> run(c.getSource(), StringArgumentType.getString(c, "name"), true))))
                .then(Commands.literal("cancel").then(Commands.argument("name", StringArgumentType.word())
                        .executes(c -> run(c.getSource(), StringArgumentType.getString(c, "name"), false)))));
    }
}
