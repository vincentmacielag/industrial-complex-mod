/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.ship.heli;

import net.indcomplex.core.Reg;
import net.indcomplex.economy.Money;
import net.indcomplex.hq.Outcome;
import net.indcomplex.landsale.Land;
import net.indcomplex.property.Claim;
import net.indcomplex.ship.ShipData;
import net.indcomplex.vehicles.Helicopter;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.*;
import java.util.function.Consumer;

public final class HeliMenu {
    private HeliMenu() {}

    public static Consumer<CompoundTag> handler = t -> {};

    public record Req(String action, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("heli_req"));
        public static final StreamCodec<FriendlyByteBuf, Req> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.action); b.writeNbt(v.data); }, b -> new Req(b.readUtf(), b.readNbt()));
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record State(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(Reg.id("heli_state"));
        public static final StreamCodec<FriendlyByteBuf, State> CODEC = StreamCodec.of((b, v) -> b.writeNbt(v.tag), b -> new State(b.readNbt()));
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1").optional();
        r.playToClient(State.TYPE, State.CODEC, (p, ctx) -> ctx.enqueueWork(() -> handler.accept(p.tag())));
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> handle(sp, p.action(), p.data() == null ? new CompoundTag() : p.data()));
        });
    }

    static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indc").then(Commands.literal("heli").executes(c -> {
            handle(c.getSource().getPlayerOrException(), "open", new CompoundTag());
            return 1;
        })));
    }

    static void openTerminal(ServerPlayer p, BlockPos pos) {
        CompoundTag t = new CompoundTag();
        t.putLong("term", pos.asLong());
        handle(p, "open", t);
    }

    record Ctx(BlockPos term, Claim claim, BlockPos pad) {}

    static Ctx context(ServerPlayer p, CompoundTag c) {
        ServerLevel ow = p.server.overworld();
        if (c.contains("term")) {
            BlockPos term = BlockPos.of(c.getLong("term"));
            if (p.level() == ow && p.distanceToSqr(term.getCenter()) <= 100 && ow.getBlockState(term).is(Heli.TERMINAL_BLOCK.get())) {
                Claim cl = Heli.claimAt(p.server, term);
                BlockPos pad = cl == null ? null : Heli.padsOn(p.server, cl).stream().filter(b -> b.distSqr(term) <= 100).findFirst().orElse(null);
                return new Ctx(term, cl, pad);
            }
        }
        Claim cl = null;
        if (c.contains("parcel")) for (Claim x : Land.parcelsOf(p)) if (x.id == c.getInt("parcel")) cl = x;
        if (cl == null && c.contains("x")) cl = Heli.claimAt(p.server, new BlockPos(c.getInt("x"), 64, c.getInt("z")));
        if (cl == null && p.level() == ow) cl = Heli.claimAt(p.server, p.blockPosition());
        if (cl != null && !cl.isMember(p.getUUID()) && !Heli.boss(p, cl)) cl = null;
        return new Ctx(null, cl, nearestPad(p));
    }

    static BlockPos nearestPad(ServerPlayer p) {
        ShipData d = ShipData.get(p.server);
        BlockPos best = null;
        List<Long> all = new ArrayList<>(d.lotPads.values());
        for (ShipData.Pad x : d.pads) all.add(x.pos());
        for (long l : all) {
            BlockPos at = BlockPos.of(l);
            if (HeliTrips.dist(at, p.blockPosition()) <= HeliTrips.CALL_RANGE && Heli.mayUsePad(p, at)
                    && (best == null || at.distSqr(p.blockPosition()) < best.distSqr(p.blockPosition()))) best = at;
        }
        return best;
    }

    static void handle(ServerPlayer p, String action, CompoundTag d) {
        CompoundTag where = d.getCompound("ctx").isEmpty() ? d : d.getCompound("ctx");
        Ctx c = context(p, where);
        Outcome o = null;
        if (!action.equals("open")) o = act(p, c, action, d);
        if (action.equals("outline")) { p.displayClientMessage(net.minecraft.network.chat.Component.literal(o.say()), false); return; }
        CompoundTag keep = new CompoundTag();
        if (c.term != null) keep.putLong("term", c.term.asLong());
        else if (c.claim != null) { BlockPos mid = c.claim.center(64); keep.putInt("x", mid.getX()); keep.putInt("z", mid.getZ()); }
        keep.putInt("skip", action.equals("padnext") ? where.getInt("skip") + 1 : where.getInt("skip"));
        CompoundTag t = state(p, c, keep.getInt("skip"));
        t.put("ctx", keep);
        t.putBoolean("quiet", d.getBoolean("quiet"));
        if (o != null) { t.putString("say", o.say()); t.putBoolean("ok", o.ok()); }
        PacketDistributor.sendToPlayer(p, new State(t));
    }

    static Outcome act(ServerPlayer p, Ctx c, String action, CompoundTag d) {
        FlightData data = FlightData.get(p.server);
        FlightData.Heli h = data.helis.get(d.getInt("id"));
        boolean use = c.pad != null && Heli.mayUsePad(p, c.pad);
        if (action.equals("charter")) {
            BlockPos from = origin(p, c);
            if (from == null) return Outcome.no("There is nowhere here for a charter to pick you up.");
            if (!HeliTrips.isStop(p.server, from) && !Heli.mayUsePad(p, from)) return Outcome.no("This is not your helipad.");
            return HeliTrips.charter(p, from, dest(p, from, d.getLong("dest")));
        }
        if (action.equals("friend")) return HeliTrips.invite(p, d.getUUID("who"));
        if (action.equals("cancel")) return HeliTrips.cancel(p);
        switch (action) {
            case "padnext" -> { return null; }
            case "outline" -> { outline(p, BlockPos.of(d.getLong("base"))); return Outcome.yes("The corners and edges are marked in white for a moment."); }
            case "padbuy" -> { SPOTS.clear(); return c.claim == null ? Outcome.no("Stand on your land first.") : Heli.buyPad(p, c.claim, BlockPos.of(d.getLong("base")), d.getLong("price")); }
            case "padcancel" -> { SPOTS.clear(); return c.claim == null ? Outcome.no("Stand on your land first.") : Heli.cancelPad(p, c.claim); }
            case "padremove" -> { SPOTS.clear(); return c.claim == null ? Outcome.no("Stand on your land first.") : Heli.removePad(p, c.claim, BlockPos.of(d.getLong("pad"))); }
            case "termbuy" -> { return c.claim == null ? Outcome.no("Stand on your land first.") : Heli.buyTerminal(p, c.claim, BlockPos.of(d.getLong("pad"))); }
            default -> { }
        }
        if (c.pad == null) return Outcome.no("There is no helipad of yours here.");
        if (!use) return Outcome.no("This is not your helipad.");
        if (action.equals("buy") || action.equals("register")) {
            if (c.term == null) return Outcome.no("Only at a flight terminal.");
            if (!Heli.boss(p, c.claim)) return Outcome.no("Only the land's owner or a company partner may do this here.");
            return action.equals("buy") ? Heli.buy(p, c.pad) : Heli.registerBuilt(p, c.pad);
        }
        if (h == null || !Heli.controls(p, h)) return Outcome.no("That is not your helicopter.");
        switch (action) {
            case "call" -> { return HeliTrips.pilot(p, h, c.pad, null, false); }
            case "drop" -> { return HeliTrips.pilot(p, h, c.pad, null, true); }
            case "mypilot" -> {
                HeliTrips.Trip t = HeliTrips.of(h.id);
                HeliTrips.Dest to = dest(p, c.pad, d.getLong("dest"));
                if (to == null) return Outcome.no("That destination is gone.");   // never turns into a paid call-out
                return HeliTrips.pilot(p, h, t != null ? t.pickup : c.pad, to, false);
            }
            default -> { }
        }
        if (c.term == null) return Outcome.no("Only at a flight terminal.");
        switch (action) {
            case "takeout" -> { return Heli.takeOut(p, h, c.pad); }
            case "store" -> { return Heli.store(p, h, c.pad); }
            case "recall" -> { return Heli.recall(p, h, c.pad); }
            case "refuel" -> { return Heli.refuel(p, h, c.pad); }
            case "recover" -> { return Heli.recover(p, h, c.pad); }
            case "unregister" -> { return Heli.unregister(p, h); }
            case "hire" -> {
                if (!Heli.on()) return Outcome.no("Helicopters are switched off on this server.");
                if (data.pilots.contains(Heli.account(h))) return Outcome.no("You already have a pilot.");
                Heli.Paid paid = Heli.pay(p, h.biz, Heli.PILOT, "Hiring a helicopter pilot");
                if (paid.error() != null) return Outcome.no(paid.error());
                data.pilots.add(Heli.account(h)); data.setDirty();
                return Outcome.yes("Pilot hired. Each flight costs a fee shown before you press.");
            }
            default -> { return Outcome.no("Unknown action."); }
        }
    }

    static BlockPos origin(ServerPlayer p, Ctx c) {
        if (c.pad != null) return c.pad;
        HeliTrips.Dest s = c.term == null ? HeliTrips.stopNear(p) : null;
        return s == null ? null : s.pos();
    }

    private static HeliTrips.Dest dest(ServerPlayer p, BlockPos origin, long key) {
        for (HeliTrips.Dest x : HeliTrips.destinations(p, origin)) if (x.key() == key) return x;
        return null;
    }

    private static void outline(ServerPlayer p, BlockPos base) {
        ServerLevel ow = p.server.overworld();
        for (int i = -6; i <= 6; i++) for (int[] a : new int[][]{{i, -6}, {i, 6}, {-6, i}, {6, i}})
            for (int y = 1; y <= (Math.abs(a[0]) == 6 && Math.abs(a[1]) == 6 ? 8 : 2); y++)
                ow.sendParticles(p, ParticleTypes.END_ROD, true, base.getX() + a[0] + .5, base.getY() + y + .2, base.getZ() + a[1] + .5, 2, 0, 0.1, 0, 0.001);
    }

    // ------------------------------------------------------------------ the screen
    private static CompoundTag row(ListTag rows, String text, String sub) {
        CompoundTag r = new CompoundTag();
        r.putString("t", text); r.putString("s", sub); r.put("b", new ListTag());
        rows.add(r);
        return r;
    }
    private static void head(ListTag rows, String text) { row(rows, text, "").putBoolean("head", true); }

    /** why null = the button works */
    private static CompoundTag button(CompoundTag row, String label, String action, String why, boolean confirm) {
        CompoundTag b = new CompoundTag();
        b.putString("l", label); b.putString("a", action); b.putBoolean("on", why == null); b.putString("why", why == null ? "" : why); b.putBoolean("c", confirm);
        CompoundTag d = new CompoundTag();
        b.put("d", d);
        row.getList("b", net.minecraft.nbt.Tag.TAG_COMPOUND).add(b);
        return d;
    }

    private static String poor(ServerPlayer p, long price) { return net.indcomplex.economy.Bank.balance(p) < price ? "You do not have " + Money.fmt(price) + "." : null; }
    /** the same for a company's account, when the company pays (Heli.pay) */
    private static String poor(ServerPlayer p, String company, long price) {
        var b = company.isEmpty() ? null : net.indcomplex.business.BizData.get(p.server).biz.get(company);
        if (b == null) return poor(p, price);
        return b.balance < price ? b.name + " pays for this and has only " + Money.fmt(b.balance) + "." : null;
    }
    private static String payer(ServerPlayer p, String company) {
        var b = company.isEmpty() ? null : net.indcomplex.business.BizData.get(p.server).biz.get(company);
        return b == null ? "" : " " + b.name + " holds this land and pays, not your own money.";
    }
    private static String first(String... why) { for (String s : why) if (s != null) return s; return null; }

    static CompoundTag state(ServerPlayer p, Ctx c, int skip) {
        ServerLevel ow = p.server.overworld();
        CompoundTag t = new CompoundTag();
        t.putString("title", c.term != null ? "Flight terminal" : "Helipad and flights");
        ListTag rows = new ListTag();
        t.put("rows", rows);
        String off = Heli.on() ? null : "Helicopters are switched off on this server.";
        if (off != null) row(rows, off, "");

        HeliTrips.Trip wait = HeliTrips.waiting(p.getUUID());
        if (wait != null) row(rows, "Your helicopter has landed.", "Pick where to go under Fly somewhere. Get in: it takes off 6 seconds after you are aboard.");

        HeliTrips.Trip mine = HeliTrips.booked(p.getUUID());
        if (mine != null && !mine.air()) {
            var fare = FlightData.get(p.server).fares.get(mine.fare);
            long kept = fare != null && mine.phase == HeliTrips.Phase.BOARD ? Math.min(mine.ferry, fare.amount()) : 0;
            CompoundTag r = row(rows, "You have a flight booked.", fare == null ? "Nothing more is owed or paid back for it." : "Cancel before take-off and " + Money.fmt(fare.amount() - kept) + " goes back."
                    + (kept > 0 ? " The pilot already brought it here: " + Money.fmt(kept) + " for that is kept." : ""));
            button(r, "Cancel the flight", "cancel", null, true);
        }

        if (mine != null) t.putBoolean("busy", true);
        padRows(p, c, skip, t, rows, off);
        heliRows(p, c, rows, off);
        flyRows(p, c, rows, wait);
        return t;
    }

    private static void padRows(ServerPlayer p, Ctx c, int skip, CompoundTag t, ListTag rows, String off) {
        if (c.term != null) return;
        head(rows, "Helipad");
        if (c.claim == null) { row(rows, "Stand on your own land to build a helipad there.", "Pad " + Money.fmt(Heli.PAD) + ", terminal " + Money.fmt(Heli.TERMINAL) + "."); return; }
        String boss = Heli.boss(p, c.claim) ? null : "Only the land's owner or a company partner may build here.";
        List<BlockPos> pads = Heli.padsOn(p.server, c.claim);
        for (BlockPos pad : pads) {
            boolean has = Heli.terminalOf(p.server, pad) != null;
            CompoundTag r = row(rows, "Helipad at " + pad.getX() + ", " + pad.getZ(), has ? "It has a flight terminal: right click it to buy and fly helicopters." : "A flight terminal beside it lets you buy a helicopter and book flights." + payer(p, c.claim.biz));
            if (!has) button(r, "Install terminal - " + Money.fmt(Heli.TERMINAL), "termbuy", first(off, boss, poor(p, c.claim.biz, Heli.TERMINAL)), true).putLong("pad", pad.asLong());
            if (!ShipData.get(p.server).lotPads.containsValue(pad.asLong()))
                button(r, "Remove pad (no refund)", "padremove", first(boss, Heli.padBusy(p.server, pad, -1) ? "A helicopter is on it or on its way." : null), true).putLong("pad", pad.asLong());
        }
        FlightData.Build going = FlightData.get(p.server).builds.values().stream().filter(b -> c.claim.kind.name().equals(b.kind()) && c.claim.id == b.claim()).findFirst().orElse(null);
        if (going != null) {
            String waits = PadJob.waiting(going.base());
            CompoundTag r = row(rows, "The crew is laying a helipad at " + BlockPos.of(going.base()).getX() + ", " + BlockPos.of(going.base()).getZ() + ".", "Paid " + Money.fmt(going.amount()) + ". " + (waits != null ? waits : "It takes a few seconds."));
            t.putBoolean("busy", true);
            button(r, "Cancel - " + Money.fmt(PadJob.refundable(going)) + " back", "padcancel", boss != null && !p.getUUID().equals(going.payer()) ? boss : null, true);
            return;
        }
        // looking for a spot walks the whole plot: keep the answer a few seconds (buying looks again)
        String key = c.claim.kind + ":" + c.claim.id + ":" + skip;
        long now = p.server.overworld().getGameTime();
        Spot kept = SPOTS.get(key);
        // the search is heavy on a hilly plot: kept 30 s (the pad buttons clear it, and buying looks again)
        if (kept == null || now < kept.at || now - kept.at > (String.valueOf(kept.q.why()).contains("stand on the plot") ? 100 : 600)) SPOTS.put(key, kept = new Spot(now, PadBuy.quote(p.server.overworld(), c.claim, p.blockPosition(), skip)));
        PadBuy.Quote q = kept.q;
        if (q.base() == null) { if (pads.isEmpty()) row(rows, "No helipad can be built here yet.", q.why()); return; }
        BlockPos b = q.base();
        long price = Heli.PAD + q.work();
        CompoundTag r = row(rows, (pads.isEmpty() ? "Helipad" : "Another helipad") + ", 13 x 13 with lights - " + Money.fmt(price), "Room found at " + b.getX() + ", " + b.getY() + ", " + b.getZ() + ". Nothing built is in the way."
                + (q.work() > 0 ? " Includes " + Money.fmt(q.work()) + " to level the ground and tidy its edge." : " The ground is flat.") + payer(p, c.claim.biz));
        CompoundTag buy = button(r, "Build pad - " + Money.fmt(price), "padbuy", first(off, boss, poor(p, c.claim.biz, price)), true);
        buy.putLong("base", b.asLong()); buy.putLong("price", price);
        button(r, "Another spot", "padnext", null, false);
        button(r, "Show outline", "outline", null, false).putLong("base", b.asLong());
        CompoundTag m = new CompoundTag();
        List<Claim> pieces = PadBuy.holding(net.indcomplex.property.PropertyData.get(p.server.overworld()), c.claim);
        int[] plots = new int[pieces.size() * 4];
        for (int i = 0; i < pieces.size(); i++) { Claim x = pieces.get(i); plots[i * 4] = x.x0; plots[i * 4 + 1] = x.z0; plots[i * 4 + 2] = x.x1; plots[i * 4 + 3] = x.z1; }
        m.putIntArray("plots", plots);
        m.putIntArray("pads", pads.stream().flatMapToInt(a -> java.util.stream.IntStream.of(a.getX() - 6, a.getZ() - 6)).toArray());
        m.putIntArray("pad", new int[]{b.getX() - 6, b.getZ() - 6, b.getX() + 6, b.getZ() + 6});
        m.putIntArray("you", new int[]{p.getBlockX(), p.getBlockZ()});
        t.put("map", m);
    }

    private record Spot(long at, PadBuy.Quote q) {}
    static final Map<String, Spot> SPOTS = new HashMap<>();

    private static void heliRows(ServerPlayer p, Ctx c, ListTag rows, String off) {
        var sv = p.server;
        FlightData d = FlightData.get(sv);
        head(rows, "My helicopters");
        String term = c.term == null ? "Only at a flight terminal." : c.pad == null ? "No helipad beside this terminal." : null;
        int n = 0;
        for (FlightData.Heli h : d.helis.values()) {
            if (!Heli.controls(p, h)) continue;
            n++;
            Helicopter e = Heli.entity(sv, h);
            float hp = e != null ? e.health() : h.health, fuel = Heli.fuelOf(sv, h);
            BlockPos at = e != null ? e.blockPosition() : BlockPos.of(h.home);
            boolean pilot = d.pilots.contains(Heli.account(h));
            String where = switch (h.state) {
                case FlightData.STORED -> "in the store";
                case FlightData.FLYING -> HeliTrips.landed(h.id) ? "landed at " + at.getX() + ", " + at.getZ() + ", waiting for you" : "on a flight";
                case FlightData.WRECKED -> "wrecked";
                default -> "parked at " + at.getX() + ", " + at.getZ();
            };
            CompoundTag r = row(rows, "Helicopter " + h.id + (h.biz.isEmpty() ? "" : " (company)") + ": " + where,
                    "Hull " + Math.round(hp * 100 / Heli.HULL) + "%, fuel " + (int) fuel + " of " + (int) Heli.TANK + " L. " + (pilot ? "Pilot hired." : "No pilot."));
            String stays = Heli.stays(e, h);
            boolean wrecked = h.state.equals(FlightData.WRECKED), flying = h.state.equals(FlightData.FLYING);
            if (wrecked) button(r, "Recover - " + Money.fmt(Heli.RECOVER), "recover", first(term, poor(p, h.biz, Heli.RECOVER)), true).putInt("id", h.id);
            else if (!flying) {
                boolean here = c.pad != null && Heli.here(sv, h, c.pad);
                long cost = Heli.fuelCost(sv.overworld(), fuel);
                if (h.state.equals(FlightData.STORED)) button(r, "Take out", "takeout", first(term, c.pad != null && Heli.padBusy(sv, c.pad, h.id) ? "The pad is taken." : null), false).putInt("id", h.id);
                else {
                    button(r, "Store", "store", first(term, stays, here ? null : "Land it on this pad first."), false).putInt("id", h.id);
                    button(r, "Recall", "recall", first(term, stays), true).putInt("id", h.id);
                }
                button(r, cost <= 0 ? "Refuel" : "Refuel - " + Money.fmt(cost), "refuel", first(term, here ? null : "Land it on this pad first.", cost <= 0 ? "The tank is full." : null, poor(p, h.biz, cost)), false).putInt("id", h.id);
                if (h.built && h.state.equals(FlightData.OUT)) button(r, "Unregister", "unregister", first(term, Heli.doomed(e) || Heli.aloft(e) ? stays : null), true).putInt("id", h.id);
            }
            if (!pilot) button(r, "Hire pilot - " + Money.fmt(Heli.PILOT), "hire", first(off, term, poor(p, h.biz, Heli.PILOT)), true).putInt("id", h.id);
            else if (!wrecked && !flying && c.pad != null && HeliTrips.of(h.id) == null) {
                long fee = HeliTrips.pilotPrice(HeliTrips.dist(at, c.pad));
                String no = first(off, HeliTrips.cannotFly(p), stays, fuel < HeliTrips.litres(HeliTrips.dist(at, c.pad)) ? "Not enough fuel." : null,
                        Heli.padBusy(sv, c.pad, h.id) ? "The pad is taken." : null, poor(p, h.biz, fee));
                boolean onPad = h.state.equals(FlightData.OUT) && at.distSqr(c.pad) < 36;
                button(r, "Call here - " + Money.fmt(fee), "call", first(no, onPad ? "It is already on this pad." : null), true).putInt("id", h.id);
                button(r, "Drop off - " + Money.fmt(fee), "drop", first(no, onPad ? "It is already on this pad." : null), true).putInt("id", h.id);
            }
        }
        if (n == 0) row(rows, "You do not own a helicopter yet.", "Buy one here, build one on the Aircraft Final Assembly Jig, or just charter a flight below.");
        CompoundTag r = row(rows, "A light civil helicopter - " + Money.fmt(Heli.HELICOPTER), "Comes fuelled. Four seats. It is registered to you and cannot be packed up or sold." + (c.claim == null ? "" : payer(p, c.claim.biz)));
        String boss = c.claim != null && Heli.boss(p, c.claim) ? null : "Only the land's owner or a company partner may buy here.";
        button(r, "Buy helicopter - " + Money.fmt(Heli.HELICOPTER), "buy",
                first(off, term, boss, c.pad != null && HeliTrips.headingTo(c.pad, -1) ? (HeliTrips.sittingOn(c.pad) ? "A helicopter is waiting on this pad." : "A helicopter is on its way to this pad.") : null,
                        c.pad != null && Heli.padBusy(sv, c.pad, -1) ? "The pad is taken: store the helicopter on it first." : null, poor(p, c.claim == null ? "" : c.claim.biz, Heli.HELICOPTER)), true);
        if (c.term != null && c.pad != null && Heli.builtOn(sv, c.pad) != null) button(r, "Register the one I built", "register", first(off, boss), false);
    }

    private static void flyRows(ServerPlayer p, Ctx c, ListTag rows, HeliTrips.Trip wait) {
        head(rows, "Fly somewhere");
        var sv = p.server;
        BlockPos origin = wait != null ? wait.pickup : origin(p, c);
        boolean stop = origin != null && HeliTrips.isStop(sv, origin);
        if (origin == null || !stop && !Heli.mayUsePad(p, origin)) { row(rows, "Stand within " + HeliTrips.CALL_RANGE + " blocks of one of your helipads, an airfield or a harbour to book a flight.", "A charter needs no helicopter of your own."); return; }
        FlightData d = FlightData.get(sv);
        HeliTrips.Trip mineNow = HeliTrips.booked(p.getUUID());
        if (mineNow != null && !mineNow.air()) {
            int shown = 0;
            for (ServerPlayer f : sv.getPlayerList().getPlayers()) {
                if (f == p || f.level() != p.level() || f.distanceTo(p) > HeliTrips.FRIEND || mineNow.guests.contains(f.getUUID()) || ++shown > 3) continue;
                CompoundTag r = row(rows, f.getGameProfile().getName() + " is standing by you.", "A friend rides on your booking at no extra fee.");
                button(r, "Bring " + f.getGameProfile().getName() + " along", "friend", null, false).putUUID("who", f.getUUID());
            }
        }
        String cannot = HeliTrips.cannotFly(p);
        List<HeliTrips.Dest> all = HeliTrips.destinations(p, origin);
        row(rows, stop ? "From this airfield or harbour: it lands on open ground by the counter." : "From the pad at " + origin.getX() + ", " + origin.getZ() + ".", "Charter = a hired helicopter, price for the whole cabin. My pilot = your helicopter and pilot.");
        if (all.isEmpty()) row(rows, "Nowhere to fly yet.", "Build a pad on another of your plots, or find a harbour or an open airfield.");
        for (HeliTrips.Dest x : all) {
            double far = HeliTrips.dist(origin, x.pos());
            CompoundTag r = row(rows, x.name(), String.format("%,d", (int) far) + " blocks, about " + HeliTrips.seconds(far) + " s in the air.");
            String busy = !x.stop() && Heli.padBusy(sv, x.pos(), -1) ? "That pad is taken." : null;
            long price = HeliTrips.charterPrice(far);
            button(r, "Charter - " + Money.fmt(price), "charter",
                    first(cannot, wait != null || HeliTrips.booked(p.getUUID()) != null ? "You already have a flight booked." : null, busy,
                            !stop && Heli.padBusy(sv, origin, -1) ? "The pad here is taken." : null, poor(p, price)), true).putLong("dest", x.key());
            if (stop) continue;   // your own pilot works from your pads
            for (FlightData.Heli h : d.helis.values()) {
                if (!Heli.controls(p, h) || h.state.equals(FlightData.WRECKED) || !d.pilots.contains(Heli.account(h))) continue;
                double leg = HeliTrips.pilotLeg(sv, h, origin, x.pos());
                long fee = HeliTrips.pilotPrice(leg);
                HeliTrips.Trip its = HeliTrips.of(h.id);
                boolean mine = wait != null && its == wait;
                if (its != null && !mine) continue;
                CompoundTag bd = button(r, "Helicopter " + h.id + " - " + Money.fmt(fee), "mypilot",
                        first(cannot, !mine && HeliTrips.booked(p.getUUID()) != null ? "You already have a flight booked." : null, mine ? null : Heli.stays(Heli.entity(sv, h), h), busy,
                                HeliTrips.litres(leg) > Heli.TANK ? "Too far for its tank." : Heli.fuelOf(sv, h) < HeliTrips.litres(leg) ? "Not enough fuel: refuel it." : null, poor(p, h.biz, fee)), true);
                bd.putInt("id", h.id); bd.putLong("dest", x.key());
            }
        }
    }
}
