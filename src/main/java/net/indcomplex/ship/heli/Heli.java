/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.ship.heli;

import net.indcomplex.business.BizData;
import net.indcomplex.business.BizOps;
import net.indcomplex.business.Business;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.hq.Outcome;
import net.indcomplex.oil.site.OilLand;
import net.indcomplex.oil.site.OilPlots;
import net.indcomplex.oil.site.OilSites;
import net.indcomplex.oil.site.OilStaff;
import net.indcomplex.oil.site.RefinerySite;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.Helipads;
import net.indcomplex.ship.ShipData;
import net.indcomplex.vehicles.Helicopter;
import net.indcomplex.vehicles.Vehicles;
import net.indcomplex.vehicles2.FuelPrice;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.registries.DeferredBlock;

import java.util.*;

public final class Heli {
    private Heli() {}

    public static final long PAD = 12_000, TERMINAL = 20_000, HELICOPTER = 180_000, PILOT = 5_000, RECOVER = 15_000;
    public static final float TANK = 450, HULL = 90;
    static final String REG = "indc_reg", CHARTER = "indc_charter", PILOT_TAG = "indc_pilot", FLEW = "indc_flew";
    public static final String PLACER = "indc_placer";

    public static final DeferredBlock<FlightTerminalBlock> TERMINAL_BLOCK = Reg.BLOCKS.register("flight_terminal",
            () -> new FlightTerminalBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1.0F, 3600000.0F).noLootTable().sound(SoundType.METAL)));

    static boolean testOff;
    public static boolean on() { return !testOff && Lanes.on("heli"); }

    public static void init(IEventBus modBus) {
        modBus.addListener(HeliMenu::register);
        NeoForge.EVENT_BUS.addListener(Heli::onJoin);
        NeoForge.EVENT_BUS.addListener(Heli::onLeave);
        NeoForge.EVENT_BUS.addListener(HeliTrips::onTick);
        NeoForge.EVENT_BUS.addListener(PadJob::onTick);
        NeoForge.EVENT_BUS.addListener(HeliTrips::onMount);
        NeoForge.EVENT_BUS.addListener(HeliTrips::onLogin);
        NeoForge.EVENT_BUS.addListener(HeliTrips::onLogout);
        NeoForge.EVENT_BUS.addListener(HeliTrips::onStarted);
        NeoForge.EVENT_BUS.addListener(HeliTrips::onStopped);
        NeoForge.EVENT_BUS.addListener(HeliMenu::commands);
        net.indcomplex.core.Checks.add("heli", HeliCheck::run);
    }

    // ------------------------------------------------------------------ who may
    /** 042 airdef: the player, or the stand-in a self-check put there with testPlayer */
    public static ServerPlayer player(MinecraftServer sv, UUID u) { return HeliTrips.player(sv, u); }
    public static void testPlayer(UUID u, ServerPlayer p) { if (p == null) HeliTrips.TEST.remove(u); else HeliTrips.TEST.put(u, p); }

    static Claim claimAt(MinecraftServer sv, BlockPos p) { return PropertyData.get(sv.overworld()).claimAt(p.getX(), p.getZ()); }

    /** May buy on this land, and take the terminal away: the owner, a company's partners, a refinery's managers. */
    public static boolean boss(ServerPlayer p, Claim c) {
        if (c == null || c.owner == null) return false;
        for (RefinerySite s : OilSites.get(p.server).sites.values()) {
            var plot = OilPlots.plot(s.plot);
            if (plot != null && OilLand.claim(p.server.overworld(), plot) == c) return OilStaff.manages(p, s);
        }
        BizData.Biz b = c.biz.isEmpty() ? null : BizData.get(p.server).biz.get(c.biz);
        return b != null ? b.role(p.getUUID()) >= BizData.PARTNER : p.getUUID().equals(c.owner);
    }

    /** May land on, charter from and call to this pad. */
    static boolean mayUsePad(ServerPlayer p, BlockPos pad) {
        Claim c = claimAt(p.server, pad);
        if (c != null && c.isMember(p.getUUID())) return true;
        for (ShipData.Pad d : ShipData.get(p.server).pads)
            if (d.pos() == pad.asLong()) return Business.canUse(p.getUUID(), d.owner());
        return false;
    }

    /** May take out, fly, refuel, sell the registration: the owner, or a partner of the company that paid for it. */
    static boolean controls(ServerPlayer p, FlightData.Heli h) {
        BizData.Biz b = h.biz.isEmpty() ? null : BizData.get(p.server).biz.get(h.biz);
        return b != null ? b.role(p.getUUID()) >= BizData.PARTNER : p.getUUID().equals(h.owner);
    }

    static String account(FlightData.Heli h) { return h.biz.isEmpty() ? h.owner.toString() : "b:" + h.biz; }

    // ------------------------------------------------------------------ money
    /** error = null when paid; biz = the company account it came from ("" = the player's own) */
    public record Paid(String error, String biz) {}

    public static Paid pay(ServerPlayer p, String company, long amount, String why) {
        BizData bd = BizData.get(p.server);
        BizData.Biz b = company.isEmpty() ? null : bd.biz.get(company);
        if (b != null) {
            String[] out = {""};
            return BizOps.spend(bd, b, p.getUUID(), amount, why, Bank.day(p.server), out) ? new Paid(null, b.id) : new Paid(out[0], "");
        }
        if (!Hooks.charge.charge(p, amount, why)) return new Paid("You need " + Money.fmt(amount) + ".", "");
        return new Paid(null, Business.takePaid(p));
    }

    public static void giveBack(MinecraftServer sv, UUID payer, String biz, long amount, String why) {
        BizData bd = BizData.get(sv);
        BizData.Biz b = biz.isEmpty() ? null : bd.biz.get(biz);
        if (b != null) BizOps.income(bd, b, payer, amount, why, Bank.day(sv));
        else Bank.pay(sv, payer, amount, why);
    }

    // ------------------------------------------------------------------ pads and terminals
    /** landing spots of every pad on this claim */
    static List<BlockPos> padsOn(MinecraftServer sv, Claim c) {
        List<BlockPos> out = new ArrayList<>();
        ShipData d = ShipData.get(sv);
        if (c.kind == Claim.Kind.LOT && d.lotPads.containsKey(c.id)) out.add(BlockPos.of(d.lotPads.get(c.id)));
        List<Claim> hold = PadBuy.holding(PropertyData.get(sv.overworld()), c);
        for (ShipData.Pad p : d.pads) { BlockPos b = BlockPos.of(p.pos()); if (hold.stream().anyMatch(h -> h.contains(b.getX(), b.getZ())) && !out.contains(b)) out.add(b); }
        return out;
    }

    /** the terminal of a pad, or null */
    static BlockPos terminalOf(MinecraftServer sv, BlockPos pad) {
        for (FlightData.Site s : FlightData.get(sv).sites.values()) if (s.terminal() && BlockPos.of(s.pos()).distSqr(pad) <= 100) return BlockPos.of(s.pos());
        return null;
    }

    /** takes the money and sends the crew; the pad is registered when they are done. shown = the price on the button, 0 = not checked */
    static Outcome buyPad(ServerPlayer p, Claim c, BlockPos base) { return buyPad(p, c, base, 0); }

    static Outcome buyPad(ServerPlayer p, Claim c, BlockPos base, long shown) {
        ServerLevel ow = p.server.overworld();
        if (!on()) return Outcome.no("Helicopters are switched off on this server.");
        if (!boss(p, c)) return Outcome.no("Only the land's owner or a company partner may build here.");
        PadBuy.Quote q = PadBuy.check(ow, c, base.getX(), base.getZ());
        if (q.base() == null || !q.base().equals(base)) return Outcome.no("That spot is not free any more: " + q.why());
        Claim on = claimAt(p.server, base);   // a pad may reach over two touching pieces: it belongs to the one its middle is on
        if (on == null || !boss(p, on)) return Outcome.no("Only the land's owner or a company partner may build here.");
        long price = PAD + q.work();
        if (shown > 0 && shown != price) return Outcome.no("The price is now " + Money.fmt(price) + ". Press again.");
        Paid paid = pay(p, on.biz, price, "Helipad construction");
        if (paid.error != null) return Outcome.no(paid.error);
        FlightData d = FlightData.get(p.server);
        d.builds.put(base.asLong(), new FlightData.Build(base.asLong(), on.kind.name(), on.id, on.owner, on.biz, p.getUUID(), paid.biz, price, q.work() > 0, 0, q.work() > 0 ? PadJob.heights(ow, base) : new int[0]));
        d.setDirty();
        return Outcome.yes("Paid " + Money.fmt(price) + ". The crew is " + (q.work() > 0 ? "levelling the ground and laying" : "laying") + " your helipad at " + base.getX() + ", " + base.getZ() + ".");
    }

    static Outcome buyTerminal(ServerPlayer p, Claim c, BlockPos pad) {
        ServerLevel ow = p.server.overworld();
        if (!on()) return Outcome.no("Helicopters are switched off on this server.");
        if (!boss(p, c)) return Outcome.no("Only the land's owner or a company partner may build here.");
        if (!padsOn(p.server, c).contains(pad)) return Outcome.no("That pad is gone.");
        if (terminalOf(p.server, pad) != null) return Outcome.no("This pad already has a terminal.");
        if (c.kind != Claim.Kind.LOT) { Claim on = claimAt(p.server, pad); if (on == null || !boss(p, on)) return Outcome.no("Only the land's owner or a company partner may build here."); c = on; }
        if (!ChunkGate.hasChunk(ow, pad.getX() >> 4, pad.getZ() >> 4)) return Outcome.no("Stand near the pad.");
        BlockPos at = PadBuy.terminalSpot(ow, c, pad);
        if (at == null) return Outcome.no("There is no free spot beside the pad for a terminal. Clear a block next to it.");
        Paid paid = pay(p, c.biz, TERMINAL, "Flight terminal");
        if (paid.error != null) return Outcome.no(paid.error);
        // the screen looks at the pad
        ow.setBlockAndUpdate(at, TERMINAL_BLOCK.get().defaultBlockState().setValue(FlightTerminalBlock.FACING,
                net.minecraft.core.Direction.getNearest(pad.getX() - at.getX(), 0, pad.getZ() - at.getZ())));
        FlightData d = FlightData.get(p.server);
        d.sites.put(at.asLong(), new FlightData.Site(at.asLong(), c.kind.name(), c.id, c.owner, c.biz, true));
        d.setDirty();
        return Outcome.yes("Flight terminal installed beside the pad for " + Money.fmt(TERMINAL) + ".");
    }

    /** calls the crew off; who paid gets back what is not used up */
    static Outcome cancelPad(ServerPlayer p, Claim c) {
        for (FlightData.Build b : FlightData.get(p.server).builds.values()) {
            if (!c.kind.name().equals(b.kind()) || c.id != b.claim()) continue;
            if (!boss(p, c) && !p.getUUID().equals(b.payer())) return Outcome.no("Only the land's owner or a company partner may call the crew off.");
            PadJob.fail(p.server, b, "you called the crew off", false);
            return Outcome.yes("The crew is called off.");
        }
        return Outcome.no("No crew is working here.");
    }

    /** takes a bought or kit pad off the list, with its terminal: no refund, the deck stays to be dug up */
    static Outcome removePad(ServerPlayer p, Claim c, BlockPos pad) {
        MinecraftServer sv = p.server;
        ServerLevel ow = sv.overworld();
        ShipData sd = ShipData.get(sv);
        Claim on = claimAt(sv, pad);
        if (!boss(p, c) || on == null || !boss(p, on)) return Outcome.no("Only the land's owner or a company partner may remove a pad.");
        if (!padsOn(sv, c).contains(pad) || sd.lotPads.containsValue(pad.asLong())) return Outcome.no("That pad cannot be removed.");
        if (padBusy(sv, pad, -1)) return Outcome.no("A helicopter is on this pad or on its way to it.");
        BlockPos term = terminalOf(sv, pad);
        if (term != null && !ChunkGate.hasChunk(ow, term.getX() >> 4, term.getZ() >> 4)) return Outcome.no("Stand near the pad.");
        FlightData d = FlightData.get(sv);
        if (term != null) {
            d.sites.remove(term.asLong());
            if (ow.getBlockState(term).is(TERMINAL_BLOCK.get())) ow.removeBlock(term, false);
        }
        d.sites.remove(pad.asLong()); d.setDirty();
        if (sd.pads.removeIf(x -> x.pos() == pad.asLong())) sd.setDirty();
        return Outcome.yes("The helipad is removed. The deck stays until you dig it up.");
    }

    static void removeTerminal(ServerPlayer p, BlockPos pos) {
        FlightData d = FlightData.get(p.server);
        Claim c = claimAt(p.server, pos);
        if (c != null && !boss(p, c) && !p.hasPermissions(2)) { say(p, "Only the land's owner may take the terminal away.", ChatFormatting.RED); return; }
        d.sites.remove(pos.asLong()); d.setDirty();
        p.serverLevel().removeBlock(pos, false);
        say(p, "Flight terminal removed. A new one costs " + Money.fmt(TERMINAL) + ".", ChatFormatting.YELLOW);
    }

    /** Land that was sold or changed hands loses the pad record and terminal bought on it. */
    static void sweepSites(MinecraftServer sv) {
        ServerLevel ow = sv.overworld();
        FlightData d = FlightData.get(sv);
        for (FlightData.Site s : new ArrayList<>(d.sites.values())) {
            BlockPos at = BlockPos.of(s.pos());
            Claim c = claimAt(sv, at);
            // judged by the land alone (who paid does not matter): same owner, or still the same company's
            boolean same = c != null && c.id == s.claim() && c.kind.name().equals(s.kind()) && c.owner != null
                    && (s.owner().equals(c.owner) || !s.biz().isEmpty() && s.biz().equals(c.biz));
            // a pad that reaches onto a piece that was sold goes too, not only when the piece under its middle is
            if (same && !s.terminal()) for (int dx = -6; dx <= 6 && same; dx++) for (int dz = -6; dz <= 6 && same; dz++) {
                Claim on = claimAt(sv, at.offset(dx, 0, dz));
                same = on != null && on.owner != null && (s.owner().equals(on.owner) || !s.biz().isEmpty() && s.biz().equals(on.biz));
            }
            if (same) continue;
            if (s.terminal() && !ow.isLoaded(at)) continue;   // the block goes with the record, so wait until it can
            d.sites.remove(s.pos()); d.setDirty();
            if (s.terminal()) { if (ow.getBlockState(at).is(TERMINAL_BLOCK.get())) ow.removeBlock(at, false); }
            else { ShipData sd = ShipData.get(sv); if (sd.pads.removeIf(x -> x.pos() == s.pos())) sd.setDirty(); }
        }
    }

    // ------------------------------------------------------------------ the helicopters
    static Helicopter entity(MinecraftServer sv, FlightData.Heli h) {
        return h.entity != null && sv.overworld().getEntity(h.entity) instanceof Helicopter e && !e.isRemoved() ? e : null;
    }

    /** on fire or shot to nothing: it is about to be a wreck, so nothing may take it away first */
    static boolean doomed(Helicopter e) { return e != null && (e.burning() || e.health() <= 0); }

    static final String ALOFT = "It is in the air with somebody aboard: land it first.";
    static boolean aloft(Helicopter e) {
        return e != null && !e.onGround() && !e.getPassengers().isEmpty() && e.level().noCollision(e, e.getBoundingBox().move(0, -1.5, 0));
    }

    /** someone who may fly it sits in it; strangers do not count and are put off */
    static boolean inUse(Helicopter e, FlightData.Heli h) {
        for (Entity r : e.getPassengers()) if (r instanceof ServerPlayer x && controls(x, h)) return true;
        return false;
    }

    /** why it can not be moved, stored or sent for right now, or null (the same reasons the actions give) */
    static String stays(Helicopter e, FlightData.Heli h) {
        return doomed(e) ? "It is on fire." : aloft(e) ? ALOFT : e != null && inUse(e, h) ? "Someone is sitting in it." : null;
    }

    /** every few ticks: where the parked ones stand now; a stranger left in the pilot seat is put off on the ground */
    static void watchParked(MinecraftServer sv) {
        FlightData d = FlightData.get(sv);
        for (FlightData.Heli h : d.helis.values()) {
            if (!h.state.equals(FlightData.OUT)) continue;
            Helicopter e = entity(sv, h);
            if (e == null) continue;
            if (h.home != e.blockPosition().asLong()) { h.home = e.blockPosition().asLong(); d.setDirty(); }
            if (e.onGround() && e.getFirstPassenger() instanceof ServerPlayer x && !controls(x, h)) x.stopRiding();
        }
    }

    /** copy the entity's state into the record */
    static void read(FlightData.Heli h, Helicopter e) {
        h.health = e.health(); h.fuel = e.fuel(); h.damage = e.dmg();
    }

    static Helicopter create(ServerLevel ow, BlockPos at) {
        Helicopter e = Vehicles.HELI.get().create(ow);
        e.moveTo(at.getX() + .5, at.getY(), at.getZ() + .5, 0, 0);
        e.owned = true;
        return e;
    }

    /** brings an owned helicopter into the world; every older copy is stale from now on */
    static Helicopter spawn(MinecraftServer sv, FlightData d, FlightData.Heli h, BlockPos at, String state) {
        discard(sv, d, h);
        ServerLevel ow = sv.overworld();
        ow.getChunk(at.getX() >> 4, at.getZ() >> 4);
        Helicopter e = create(ow, at);
        mark(e, h);
        e.setHealth(h.health); e.setFuel(h.fuel); e.setDmg(h.damage);
        h.entity = e.getUUID(); h.state = state; d.setDirty();
        ow.addFreshEntity(e);
        return e;
    }

    private static void mark(Entity e, FlightData.Heli h) {
        e.addTag(REG);
        e.getPersistentData().putInt("indc_heli", h.id);
        e.getPersistentData().putInt("indc_gen", h.gen);
    }

    /** takes the entity away (riders step off) and makes any unloaded copy stale */
    static void discard(MinecraftServer sv, FlightData d, FlightData.Heli h) {
        Helicopter e = entity(sv, h);
        h.gen++; h.entity = null; d.setDirty();
        if (e != null) { e.ejectPassengers(); e.discard(); }
    }

    /** another helicopter or flight has the pad */
    static boolean padBusy(MinecraftServer sv, BlockPos pad, int except) {
        for (FlightData.Heli h : FlightData.get(sv).helis.values()) {
            if (h.id == except || !h.state.equals(FlightData.OUT)) continue;
            Helicopter e = entity(sv, h);
            BlockPos at = e != null ? e.blockPosition() : BlockPos.of(h.home);   // unloaded: where it was last seen
            if (Math.abs(at.getX() - pad.getX()) <= 5 && Math.abs(at.getZ() - pad.getZ()) <= 5 && Math.abs(at.getY() - pad.getY()) <= 3) return true;
        }
        if (HeliTrips.headingTo(pad, except)) return true;
        return !sv.overworld().getEntitiesOfClass(Helicopter.class, new AABB(pad).inflate(5, 3, 5),
                e -> e.getPersistentData().getInt("indc_heli") != except || except <= 0).isEmpty();
    }

    static Outcome buy(ServerPlayer p, BlockPos pad) {
        if (!on()) return Outcome.no("Helicopters are switched off on this server.");
        if (padBusy(p.server, pad, -1)) return Outcome.no("The pad is taken. Move or store the helicopter on it first.");
        Claim c = claimAt(p.server, pad);
        Paid paid = pay(p, c == null ? "" : c.biz, HELICOPTER, "Helicopter");
        if (paid.error != null) return Outcome.no(paid.error);
        FlightData d = FlightData.get(p.server);
        FlightData.Heli h = new FlightData.Heli();
        h.id = d.nextHeli++; h.owner = p.getUUID(); h.biz = paid.biz; h.home = pad.asLong(); h.health = HULL; h.fuel = TANK;
        d.helis.put(h.id, h); d.setDirty();
        return Outcome.yes("Helicopter " + h.id + " is yours, fuelled and in the store. Press Take out.");
    }

    static Outcome takeOut(ServerPlayer p, FlightData.Heli h, BlockPos pad) {
        if (!h.state.equals(FlightData.STORED)) return Outcome.no("It is not in the store.");
        if (padBusy(p.server, pad, h.id)) return Outcome.no("The pad is taken.");
        if (!ChunkGate.hasChunk(p.server.overworld(), pad.getX() >> 4, pad.getZ() >> 4)) return Outcome.no("Stand near the pad.");
        h.home = pad.asLong();
        spawn(p.server, FlightData.get(p.server), h, pad, FlightData.OUT);
        return Outcome.yes("Helicopter " + h.id + " is on the pad. Right click it to get in.");
    }

    static Outcome store(ServerPlayer p, FlightData.Heli h, BlockPos pad) {
        Helicopter e = entity(p.server, h);
        if (h.state.equals(FlightData.OUT) && aloft(e)) return Outcome.no(ALOFT);
        if (!h.state.equals(FlightData.OUT) || e == null || e.position().distanceTo(pad.getCenter()) > 12) return Outcome.no("Land it on this pad first.");
        if (doomed(e)) return Outcome.no("It is on fire.");
        if (inUse(e, h)) return Outcome.no("Everyone has to get out first.");
        read(h, e);
        discard(p.server, FlightData.get(p.server), h);
        h.state = FlightData.STORED; h.home = pad.asLong();
        return Outcome.yes("Stored. It comes out at any of your pads.");
    }

    /** bring back one that was left somewhere or lost */
    static Outcome recall(ServerPlayer p, FlightData.Heli h, BlockPos pad) {
        if (h.state.equals(FlightData.FLYING)) return Outcome.no("It is in the air.");
        if (h.state.equals(FlightData.WRECKED)) return Outcome.no("It is wrecked: recover it instead.");
        Helicopter e = entity(p.server, h);
        if (doomed(e)) return Outcome.no("It is on fire.");
        if (aloft(e)) return Outcome.no(ALOFT);
        if (e != null && inUse(e, h)) return Outcome.no("Someone is sitting in it.");
        if (e != null) read(h, e);
        discard(p.server, FlightData.get(p.server), h);
        h.state = FlightData.STORED; h.home = pad.asLong();
        return Outcome.yes("Brought back to the store. It keeps its fuel and damage.");
    }

    /** parked here: in this pad's store, or standing on it */
    static boolean here(MinecraftServer sv, FlightData.Heli h, BlockPos pad) {
        if (h.state.equals(FlightData.STORED)) return true;
        Helicopter e = entity(sv, h);
        return h.state.equals(FlightData.OUT) && e != null && e.position().distanceTo(pad.getCenter()) <= 12;
    }

    static long fuelCost(ServerLevel lv, float fuel) { return (long) Math.ceil(Math.max(0, TANK - fuel) * FuelPrice.price(lv, true)); }

    static float fuelOf(MinecraftServer sv, FlightData.Heli h) { Helicopter e = entity(sv, h); return e != null ? e.fuel() : h.fuel; }

    static Outcome refuel(ServerPlayer p, FlightData.Heli h, BlockPos pad) {
        if (!here(p.server, h, pad)) return Outcome.no("Bring it to this pad first.");
        long cost = fuelCost(p.server.overworld(), fuelOf(p.server, h));
        if (cost <= 0) return Outcome.no("The tank is full.");
        Paid paid = pay(p, h.biz, cost, "Helicopter fuel");
        if (paid.error != null) return Outcome.no(paid.error);
        h.fuel = TANK;
        Helicopter e = entity(p.server, h);
        if (e != null) e.setFuel(TANK);
        FlightData.get(p.server).setDirty();
        return Outcome.yes("Filled up for " + Money.fmt(cost) + ".");
    }

    static Outcome recover(ServerPlayer p, FlightData.Heli h, BlockPos pad) {
        if (!h.state.equals(FlightData.WRECKED)) return Outcome.no("It is not wrecked.");
        Paid paid = pay(p, h.biz, RECOVER, "Helicopter recovery");
        if (paid.error != null) return Outcome.no(paid.error);
        discard(p.server, FlightData.get(p.server), h);
        h.state = FlightData.STORED; h.home = pad.asLong(); h.health = HULL / 4; h.damage = 0;
        h.fuel = Math.max(h.fuel, TANK / 4);
        return Outcome.yes("Recovered for " + Money.fmt(RECOVER) + " with a quarter of its hull. Repair it with steel plates.");
    }

    /** a built helicopter standing on the pad that nobody has registered, or null */
    static Helicopter builtOn(MinecraftServer sv, BlockPos pad) {
        for (Helicopter e : sv.overworld().getEntitiesOfClass(Helicopter.class, new AABB(pad).inflate(6, 3, 6),
                e -> e.getType() == Vehicles.HELI.get() && !e.getTags().contains(REG) && !e.getTags().contains(CHARTER)
                        && !e.getTags().contains("indc_ship") && e.faction().isEmpty() && !doomed(e))) return e;
        return null;
    }

    static Outcome registerBuilt(ServerPlayer p, BlockPos pad) {
        if (!on()) return Outcome.no("Helicopters are switched off on this server.");
        Helicopter e = builtOn(p.server, pad);
        if (e == null) return Outcome.no("Put a helicopter you built on the pad first.");
        if (!e.getPassengers().isEmpty()) return Outcome.no("Everyone has to get out first.");
        // whose it is: who set it down, else (set down before this was recorded) who first sat in the pilot seat
        var tags = e.getPersistentData();
        String key = tags.hasUUID(PLACER) ? PLACER : FLEW;
        if (!tags.hasUUID(key)) return Outcome.no("Get in it once and out again first, so it is known to be yours.");
        if (!Business.canUse(p.getUUID(), tags.getUUID(key))) return Outcome.no("Someone else built or flew that helicopter.");
        FlightData d = FlightData.get(p.server);
        Claim c = claimAt(p.server, pad);
        FlightData.Heli h = new FlightData.Heli();
        h.id = d.nextHeli++; h.owner = p.getUUID(); h.biz = c == null || !boss(p, c) ? "" : c.biz; h.home = pad.asLong();
        h.built = true; h.entity = e.getUUID(); h.state = FlightData.OUT;
        read(h, e);
        d.helis.put(h.id, h); d.setDirty();
        mark(e, h);
        return Outcome.yes("Registered as helicopter " + h.id + ". A hired pilot can fly it now.");
    }

    static Outcome unregister(ServerPlayer p, FlightData.Heli h) {
        if (!h.built) return Outcome.no("A bought helicopter stays registered.");
        Helicopter e = entity(p.server, h);
        if (!h.state.equals(FlightData.OUT) || e == null) return Outcome.no("Take it out first.");
        if (aloft(e)) return Outcome.no(ALOFT);
        if (doomed(e)) return Outcome.no("It is on fire.");
        e.removeTag(REG); e.getPersistentData().remove("indc_heli"); e.getPersistentData().remove("indc_gen");
        FlightData d = FlightData.get(p.server);
        d.helis.remove(h.id); d.setDirty();
        return Outcome.yes("Unregistered. Sneak and right click it to pack it up.");
    }

    // ------------------------------------------------------------------ never doubled
    private static void onJoin(EntityJoinLevelEvent ev) {
        Entity e = ev.getEntity();
        if (!(ev.getLevel() instanceof ServerLevel sl)) return;
        if (e.getTags().contains(CHARTER) || e.getTags().contains(PILOT_TAG)) { if (!HeliTrips.live(e)) ev.setCanceled(true); return; }
        if (!e.getTags().contains(REG)) return;
        FlightData.Heli h = FlightData.get(sl.getServer()).helis.get(e.getPersistentData().getInt("indc_heli"));
        if (h == null || h.gen != e.getPersistentData().getInt("indc_gen") || h.state.equals(FlightData.STORED) || h.state.equals(FlightData.WRECKED)
                || h.state.equals(FlightData.FLYING) && !HeliTrips.live(e)) ev.setCanceled(true);
    }

    private static void onLeave(EntityLeaveLevelEvent ev) {
        Entity e = ev.getEntity();
        if (!(ev.getLevel() instanceof ServerLevel sl) || !(e instanceof Helicopter heli) || !e.getTags().contains(REG)) return;
        FlightData d = FlightData.get(sl.getServer());
        FlightData.Heli h = d.helis.get(e.getPersistentData().getInt("indc_heli"));
        if (h == null || h.gen != e.getPersistentData().getInt("indc_gen")) return;
        read(h, heli);
        if (h.state.equals(FlightData.OUT)) h.home = e.blockPosition().asLong();
        if (e.getRemovalReason() != null && e.getRemovalReason().shouldDestroy()) { h.state = FlightData.WRECKED; h.entity = null; h.health = 0; }
        d.setDirty();
    }

    static void say(ServerPlayer p, String s, ChatFormatting f) { p.sendSystemMessage(Component.literal("[Flights] " + s).withStyle(f)); }
}
