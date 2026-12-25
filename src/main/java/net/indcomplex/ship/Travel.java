/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.ship;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.*;

public final class Travel {
    private Travel() {}

    public static final DeferredBlock<TicketCounterBlock> COUNTER = Reg.BLOCKS.register("ticket_counter",
            () -> new TicketCounterBlock(BlockBehaviour.Properties.of().strength(2.5f, 8f).noOcclusion().sound(SoundType.WOOD)));
    public static final DeferredItem<Item> COUNTER_ITEM = Reg.item("ticket_counter", p -> new BlockItem(COUNTER.get(), p), Reg.Tab.ECONOMY);

    public static final int PARTY_RADIUS = 6, FERRY_MIN = 50, FERRY_MAX = 150, FLIGHT_MIN = 300, FLIGHT_MAX = 600;

    public static void init(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(Travel::onTick);
        NeoForge.EVENT_BUS.addListener(Travel::commands);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) cancelFlight(p.server, p.getUUID(), "you left during the flight", false); });
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, (net.neoforged.neoforge.event.entity.living.LivingDeathEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) cancelFlight(p.server, p.getUUID(), "you died during the flight", true); });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent e) -> cancelAllFlights(e.getServer()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> cancelAllFlights(e.getServer()));   // the server went down without stopping
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) fareNote(p); });
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> TRIPS.clear());
        modBus.addListener(TravelNet::register);
    }

    // ------------------------------------------------------------------ stops (for the map and the cities)
    /**
     * Register a place people can travel to or from. kind = "harbour" (ferry, cargo ship), "airfield" (charter flight) or "market" (where purchases ship from).
     * Safe to call again with the same place (it is then only renamed). The counter is built later, once a player is near.
     */
    public static ShipData.Stop addStop(ServerLevel level, BlockPos pos, String name, String nation, String kind) {
        ShipData d = ShipData.get(level.getServer());
        for (ShipData.Stop s : d.stops) if (s.kind.equals(kind) && Reach.dist(s.at(), pos) < 40) {
            if (!s.name.equals(name)) { s.name = name; s.nation = nation == null ? "" : nation; d.setDirty(); }
            return s;
        }
        ShipData.Stop st = new ShipData.Stop(pos.asLong(), name, nation == null ? "" : nation, kind);
        d.stops.add(st); d.setDirty();
        return st;
    }

    static List<ShipData.Stop> stops(MinecraftServer sv, String kind) {
        List<ShipData.Stop> l = new ArrayList<>();
        for (ShipData.Stop s : ShipData.get(sv).stops) if (s.kind.equals(kind)) l.add(s);
        return l;
    }

    /** the stop a counter belongs to: the nearest stop of the right kind within 60 blocks, else any stop within 60 */
    static ShipData.Stop stopOf(MinecraftServer sv, BlockPos counter) {
        ShipData.Stop best = null; double bd = 60;
        for (ShipData.Stop s : ShipData.get(sv).stops) {
            if (s.kind.equals("market")) continue;
            if (s.counter != Long.MIN_VALUE && s.counter == counter.asLong()) return s;
            double d = Reach.dist(s.at(), counter);
            if (d < bd) { bd = d; best = s; }
        }
        return best;
    }

    // ------------------------------------------------------------------ counter structure
    private static final BlockState FLOOR = Blocks.POLISHED_ANDESITE.defaultBlockState(), WALL = Blocks.DARK_OAK_PLANKS.defaultBlockState(),
            BACK = Blocks.SPRUCE_PLANKS.defaultBlockState(), POST = Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState(),
            ROOF = Blocks.STONE_BRICK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP), FASCIA = Blocks.DARK_OAK_PLANKS.defaultBlockState(),
            LAMP = Blocks.SEA_LANTERN.defaultBlockState(), AIR = Blocks.AIR.defaultBlockState(), GLASS = Blocks.GLASS_PANE.defaultBlockState();

    /** Builds a ticket booth at the stop (once) near the stop's position and puts the clerk behind the counter. Returns the counter block position, or null when the area is not loaded. */
    public static BlockPos ensureCounter(ServerLevel lv, ShipData.Stop st) {
        BlockPos at = st.at();
        if (!net.indcomplex.core.ChunkGate.has(lv, at)) return null;
        if (st.counter != Long.MIN_VALUE && lv.getBlockState(BlockPos.of(st.counter)).is(COUNTER.get())) return BlockPos.of(st.counter);
        BlockPos c = findSpot(lv, at);
        if (c == null) return null;
        build(lv, c, st);
        st.counter = c.asLong();
        net.indcomplex.IndComplex.LOG.info("[ship] counter for {} ({}) built at {}", st.name, st.kind, c.toShortString());
        ShipData.get(lv.getServer()).setDirty();
        return c;
    }

    /** a flat free 7 x 5 patch near pos, centre returned (the block the counter will occupy) */
    private static BlockPos findSpot(ServerLevel lv, BlockPos want) {
        for (int r = 4; r <= 28; r += 3) {
            for (int dx = -r; dx <= r; dx += 3) for (int dz = -r; dz <= r; dz += 3) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r && r > 4) continue;
                int x = want.getX() + dx, z = want.getZ() + dz;
                if (!net.indcomplex.core.ChunkGate.has(lv, new BlockPos(x, 64, z))) continue;
                int y = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                if (flat(lv, x, y, z)) return new BlockPos(x, y, z);
            }
        }
        BlockPos g = DropSpots.groundNear(lv, want, 12);
        return flat(lv, g.getX(), g.getY(), g.getZ()) ? g : g;   // best effort: the booth is levelled on the spot below
    }
    private static boolean flat(ServerLevel lv, int x, int y, int z) {
        for (int dx = -3; dx <= 3; dx++) for (int dz = -2; dz <= 3; dz++) {
            int h = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + dx, z + dz);
            if (Math.abs(h - y) > 1) return false;
            BlockState g = lv.getBlockState(new BlockPos(x + dx, h - 1, z + dz));
            if (!g.isSolid() || !lv.getFluidState(new BlockPos(x + dx, h, z + dz)).isEmpty()) return false;
        }
        return true;
    }

    private static void build(ServerLevel lv, BlockPos c, ShipData.Stop st) {
        int y0 = c.getY();   // the counter row and the floor of the booth are at y0 (the walking level)
        // clear and level a 9 x 7 yard (x -4..4, z -2..4) so nothing blocks the way to the counter
        for (int dx = -4; dx <= 4; dx++) for (int dz = -2; dz <= 4; dz++) {
            int x = c.getX() + dx, z = c.getZ() + dz;
            for (int k = 0; k <= 6; k++) lv.setBlock(new BlockPos(x, y0 + k, z), AIR, 2);
            for (int k = 1; k <= 6; k++) { BlockPos b = new BlockPos(x, y0 - k, z); if (lv.getBlockState(b).isSolid()) break; lv.setBlock(b, Blocks.STONE.defaultBlockState(), 2); }
            boolean booth = Math.abs(dx) <= 2 && dz <= 1;
            lv.setBlock(new BlockPos(x, y0 - 1, z), booth ? FLOOR : Blocks.STONE_BRICKS.defaultBlockState(), 2);
        }
        // paved forecourt in front, lamp posts at the corners
        for (int dx = -4; dx <= 4; dx++) for (int dz = 2; dz <= 4; dz++) lv.setBlock(new BlockPos(c.getX() + dx, y0 - 1, c.getZ() + dz), Blocks.SMOOTH_STONE.defaultBlockState(), 2);
        for (int sx : new int[]{-4, 4}) net.indcomplex.world.Lamps.street((bp, st2) -> lv.setBlock(bp, st2, 2), new BlockPos(c.getX() + sx, y0, c.getZ() + 4), sx < 0 ? Direction.EAST : Direction.WEST);
        // booth: side walls, back wall with a window, roof, fascia
        for (int dz = -2; dz <= 1; dz++) for (int k = 0; k <= 2; k++) for (int sx : new int[]{-2, 2}) lv.setBlock(new BlockPos(c.getX() + sx, y0 + k, c.getZ() + dz), k == 1 && dz == -1 ? GLASS : WALL, 2);
        for (int dx = -1; dx <= 1; dx++) for (int k = 0; k <= 2; k++) lv.setBlock(new BlockPos(c.getX() + dx, y0 + k, c.getZ() - 2), k == 1 && dx == 0 ? GLASS : BACK, 2);
        for (int sx : new int[]{-2, 2}) for (int k = 0; k <= 2; k++) lv.setBlock(new BlockPos(c.getX() + sx, y0 + k, c.getZ() + 1), POST, 2);
        for (int dx = -3; dx <= 3; dx++) for (int dz = -2; dz <= 2; dz++) lv.setBlock(new BlockPos(c.getX() + dx, y0 + 3, c.getZ() + dz), Math.abs(dx) == 3 || dz == 2 || dz == -2 ? FASCIA : ROOF, 2);
        lv.setBlock(new BlockPos(c.getX(), y0 + 2, c.getZ() - 1), net.indcomplex.world.Lamps.ceiling(), 2);   // over the clerk
        lv.setBlock(new BlockPos(c.getX(), y0 + 2, c.getZ()), net.indcomplex.world.Lamps.ceiling(), 2);   // lights the booth and the queue
        lv.setBlock(new BlockPos(c.getX() - 1, y0 + 2, c.getZ() + 2), net.indcomplex.world.Lamps.ceiling(), 2);
        lv.setBlock(new BlockPos(c.getX() + 1, y0 + 2, c.getZ() + 2), net.indcomplex.world.Lamps.ceiling(), 2);
        // the counter: ticket block in the middle, plain counter either side, facing the customer (south)
        BlockState counterFace = Blocks.DARK_OAK_PLANKS.defaultBlockState();
        lv.setBlock(c.offset(-1, 0, 0), counterFace, 2);
        lv.setBlock(c, COUNTER.get().defaultBlockState().setValue(TicketCounterBlock.FACING, Direction.SOUTH), 2);
        lv.setBlock(c.offset(1, 0, 0), counterFace, 2);
        // inside the booth: a desk and a stool-like barrel behind, nothing in front of the window
        lv.setBlock(c.offset(-1, 0, -1), Blocks.BARREL.defaultBlockState(), 2);
        lv.setBlock(c.offset(1, 0, -1), Blocks.BOOKSHELF.defaultBlockState(), 2);
        lv.setBlock(c.offset(-1, 1, -1), Blocks.AIR.defaultBlockState(), 2); lv.setBlock(c.offset(1, 1, -1), Blocks.AIR.defaultBlockState(), 2);
        // sign above the opening, on the fascia
        String top = st.kind.equals("airfield") ? "CHARTER FLIGHTS" : "FERRY";
        BlockPos sp = c.offset(0, 3, 3);
        lv.setBlock(c.offset(0, 3, 2), FASCIA, 2);
        lv.setBlock(sp, Blocks.DARK_OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.SOUTH), 2);
        if (lv.getBlockEntity(sp) instanceof SignBlockEntity sb) {
            Component[] m = {Component.literal(top), Component.literal("Tickets"), Component.literal(clip(st.name, 14)), Component.literal("")};
            sb.setText(new SignText(m, m, DyeColor.WHITE, true), true);
            sb.setWaxed(true); sb.setChanged();
        }
        // the clerk behind the counter, facing the street
        try {
            Entity e = Hooks.spawnNpc.spawn(lv, c.offset(0, 0, -1), "port_authority", "clerk");
            if (e != null) {
                e.moveTo(c.getX() + .5, c.getY(), c.getZ() - 0.5, 0f, 0f); e.setYHeadRot(0f); e.setYBodyRot(0f);
                if (e instanceof net.minecraft.world.entity.Mob mob) { mob.setNoAi(true); mob.setPersistenceRequired(); }
                e.addTag("indc_clerk");
            }
        } catch (Exception ignored) { }
    }
    private static String clip(String s, int n) { return s.length() <= n ? s : s.substring(0, n); }

    /** every 5 s: stops that a player is close to get their counter (one per scan, so nothing hitches) */
    private static void scan(MinecraftServer sv) {
        ShipData d = ShipData.get(sv);
        if (d.stops.isEmpty()) return;
        ServerLevel ow = sv.overworld();
        for (ShipData.Stop st : d.stops) {
            if (st.kind.equals("market")) continue;
            if (net.indcomplex.aviation.Airports.managed(st)) continue;   // 023 air: airports build their own terminal and counter
            boolean has = st.counter != Long.MIN_VALUE && net.indcomplex.core.ChunkGate.has(ow, BlockPos.of(st.counter)) && ow.getBlockState(BlockPos.of(st.counter)).is(COUNTER.get());
            if (has) continue;
            if (st.counter != Long.MIN_VALUE && !net.indcomplex.core.ChunkGate.has(ow, BlockPos.of(st.counter))) continue;
            boolean near = false;
            for (ServerPlayer p : ow.players()) if (Reach.dist(p.blockPosition(), st.at()) < 70) { near = true; break; }
            if (!near || !net.indcomplex.core.ChunkGate.has(ow, st.at())) continue;
            try { ensureCounter(ow, st); } catch (Exception ex) { net.indcomplex.IndComplex.LOG.error("[ship] counter at {} failed", st.name, ex); }
            return;
        }
    }

    /** every harbour of the naval module is a ferry stop too */
    private static void syncPorts(MinecraftServer sv) {
        try {
            for (var p : net.indcomplex.naval.NavalData.get(sv.overworld()).ports.values())
                if (p.hasLayout() && !net.indcomplex.naval.CapitalPort.NAME.equals(p.name)) addStop(sv.overworld(), p.dockBlock().above(0), p.name, "", "harbour");
        } catch (Throwable ignored) { }
    }

    // ------------------------------------------------------------------ prices and the menu
    static int price(String kind, double dist) {
        boolean air = kind.equals("airfield");
        if (air) return net.indcomplex.aviation.Flights.price(dist);   // 023 air: airline tickets by distance
        double v = air ? FLIGHT_MIN + dist * 0.02 : FERRY_MIN + dist * 0.01;
        return (int) (Math.round(Math.min(air ? FLIGHT_MAX : FERRY_MAX, Math.max(air ? FLIGHT_MIN : FERRY_MIN, v)) / 5.0) * 5);
    }

    /** the people who travel with the buyer: everybody within PARTY_RADIUS of the counter, plus everybody sitting in the buyer's vehicle */
    static List<ServerPlayer> party(ServerPlayer buyer, BlockPos counter) {
        LinkedHashSet<ServerPlayer> set = new LinkedHashSet<>();
        set.add(buyer);
        for (ServerPlayer o : buyer.serverLevel().players())
            if (!o.isSpectator() && o.isAlive() && o.distanceToSqr(counter.getX() + .5, counter.getY(), counter.getZ() + .5) <= PARTY_RADIUS * PARTY_RADIUS) set.add(o);
        Entity v = buyer.getVehicle();
        if (v != null) for (Entity e : v.getRootVehicle().getIndirectPassengers()) if (e instanceof ServerPlayer sp) set.add(sp);
        return new ArrayList<>(set);
    }

    static Entity vehicleOf(ServerPlayer buyer) { Entity v = buyer.getVehicle(); return v == null ? null : v.getRootVehicle(); }

    public static boolean inFight(ServerPlayer p) {
        return p.getLastHurtByMob() != null && p.tickCount - p.getLastHurtByMobTimestamp() < 400
                || p.getLastHurtMob() != null && p.tickCount - p.getLastHurtMobTimestamp() < 400;
    }

    /** the menu for the counter at pos: destinations with price, the party and the vehicle note */
    static CompoundTag menu(ServerPlayer p, BlockPos counter) {
        MinecraftServer sv = p.server;
        CompoundTag t = new CompoundTag();
        ShipData.Stop here = stopOf(sv, counter);
        t.putLong("pos", counter.asLong());
        t.putLong("bal", Hooks.balance.balance(p));
        if (here == null) { t.putString("name", "this counter"); t.putString("kind", "harbour"); t.put("dests", new ListTag()); t.putString("note", "This counter is not connected to a harbour yet."); return t; }
        t.putString("name", here.name); t.putString("kind", here.kind);
        ListTag l = new ListTag();
        List<ShipData.Stop> all = new ArrayList<>(stops(sv, here.kind));
        all.removeIf(s -> s == here || Reach.dist(s.at(), here.at()) < 40);
        all.sort(Comparator.comparingDouble(s -> Reach.dist(s.at(), here.at())));
        List<ServerPlayer> party = party(p, counter);
        Entity veh = vehicleOf(p);
        boolean air = here.kind.equals("airfield");
        boolean shut = air && !net.indcomplex.aviation.Airports.flies(sv, here);
        if (shut) all.clear();
        else if (air) all.removeIf(s -> !net.indcomplex.aviation.Airports.flies(sv, s));
        for (int i = 0; i < all.size() && i < 60; i++) {
            ShipData.Stop s = all.get(i);
            double dist = Reach.dist(s.at(), here.at());
            CompoundTag c = new CompoundTag();
            c.putLong("id", s.pos); c.putString("n", s.name); c.putString("na", s.nation); c.putInt("dist", (int) dist);
            c.putInt("price", price(here.kind, dist)); l.add(c);
        }
        t.put("dests", l);
        t.putInt("party", party.size());
        StringBuilder names = new StringBuilder();
        for (ServerPlayer o : party) if (o != p) names.append(names.length() > 0 ? ", " : "").append(o.getGameProfile().getName());
        t.putString("with", names.toString());
        if (veh != null) t.putString("note", air ? "Get out of the vehicle: charter flights cannot take it." : "Your vehicle sails with you.");
        else t.putString("note", air ? "Airline ticket: everybody at the counter flies together (about a minute is enough for a long flight)." : "Everybody standing at the counter sails with you.");
        if (shut) t.putString("note", net.indcomplex.aviation.Airports.building(sv, here) ? "This airport is still being built. Tickets sell when it is finished." : "This airport is not open yet.");
        else if (air && all.isEmpty()) t.putString("note", "No other airport is open yet.");
        t.putBoolean("veh", veh != null); t.putBoolean("air", air);
        return t;
    }

    // ------------------------------------------------------------------ the trip
    private static final class Trip {
        final List<UUID> people = new ArrayList<>(); final Map<UUID, Integer> seat = new HashMap<>();
        UUID vehicle; BlockPos dest, from; String name, via; int t, dur = 34; boolean blind, done;
    }
    private static final List<Trip> TRIPS = new ArrayList<>();
    public static boolean travelling(UUID who) { return TRIPS.stream().anyMatch(t -> t.people.contains(who)); }

    /** @return null when the trip started, else the reason */
    static String go(ServerPlayer buyer, BlockPos counter, long destId) {
        MinecraftServer sv = buyer.server;
        ServerLevel lv = sv.overworld();
        if (buyer.level() != lv) return "tickets are only sold in the overworld";
        if (buyer.distanceToSqr(counter.getX() + .5, counter.getY(), counter.getZ() + .5) > 100) return "stay at the counter";
        ShipData.Stop here = stopOf(sv, counter);
        if (here == null) return "this counter is not connected to a harbour or airfield";
        ShipData.Stop to = null;
        for (ShipData.Stop s : stops(sv, here.kind)) if (s.pos == destId) to = s;
        if (to == null || to == here) return "that destination is gone";
        boolean air = here.kind.equals("airfield");
        List<ServerPlayer> party = party(buyer, counter);
        Entity veh = vehicleOf(buyer);
        if (air && !(net.indcomplex.aviation.Airports.flies(sv, here) && net.indcomplex.aviation.Airports.flies(sv, to))) return net.indcomplex.aviation.Airports.building(sv, here) || net.indcomplex.aviation.Airports.building(sv, to) ? net.indcomplex.aviation.Airports.BUILDING : net.indcomplex.aviation.Airports.NOT_OPEN;
        if (air && veh != null) return "get out of the vehicle first: charter flights cannot take it";
        for (ServerPlayer o : party) {
            String who = o == buyer ? "you are" : o.getGameProfile().getName() + " is";
            if (Hooks.isWanted.is(o)) return who + " wanted: no tickets while the police are after you";
            if (inFight(o)) return who + " in a fight: wait until it is over";
            if (TRIPS.stream().anyMatch(tr -> tr.people.contains(o.getUUID()))) return who + " already travelling";
        }
        double dist = Reach.dist(here.at(), to.at());
        int unit = price(here.kind, dist), total = unit * party.size();
        if (!Hooks.charge.charge(buyer, total, (air ? "Flight to " : "Ferry to ") + to.name)) return "you need " + net.indcomplex.economy.Money.fmt(total) + " for " + party.size() + (party.size() == 1 ? " ticket" : " tickets");
        Trip tr = new Trip();
        tr.dest = to.at(); tr.name = to.name; tr.via = air ? "flight" : "ferry";
        if (air) tr.dur = net.indcomplex.aviation.Flights.duration(dist);
        for (ServerPlayer o : party) tr.people.add(o.getUUID());
        if (veh != null) {
            tr.vehicle = veh.getUUID();
            int i = 0; for (Entity e : veh.getPassengers()) { tr.seat.put(e.getUUID(), i++); }
            for (Entity e : veh.getIndirectPassengers()) tr.seat.putIfAbsent(e.getUUID(), i++);
        }
        if (air) {   // remember who paid, so a flight that does not land gives the fare back
            String biz = net.indcomplex.business.Business.takePaid(buyer);
            ShipData sd = ShipData.get(sv);
            for (ServerPlayer o : party) sd.fares.add(new ShipData.Fare(o.getUUID(), buyer.getUUID(), biz, unit, to.name));
            sd.setDirty();
            tr.from = here.at();
        }
        TRIPS.add(tr);
        for (ServerPlayer o : party) {
            o.sendSystemMessage(Component.literal("[Travel] " + (air ? "Boarding your flight to " : "Boarding the ferry to ") + to.name + (party.size() > 1 ? " (" + party.size() + " travellers)" : "") + ".").withStyle(ChatFormatting.AQUA));
        }
        return null;
    }

    private static void onTick(ServerTickEvent.Post e) {
        MinecraftServer sv = e.getServer();
        int tc = sv.getTickCount();
        if (tc % 100 == 11) { syncPorts(sv); scan(sv); }
        if (TRIPS.isEmpty()) return;
        for (Iterator<Trip> it = TRIPS.iterator(); it.hasNext(); ) {
            Trip tr = it.next();
            tr.t++;
            List<ServerPlayer> ps = new ArrayList<>();
            for (UUID id : new ArrayList<>(tr.people)) { ServerPlayer p = sv.getPlayerList().getPlayer(id); if (p != null && p.isAlive()) ps.add(p); else if (tr.via.equals("flight")) cancelFlight(sv, id, "you left the flight", false); }
            if (ps.isEmpty()) { it.remove(); continue; }
            if (tr.via.equals("flight")) {   // 023 air: boarding, take-off, cruise, landing
                if (net.indcomplex.aviation.Flights.tick(sv, tr.dest, tr.t, tr.dur, ps)) {
                    if (!flightOpen(sv, tr)) { for (ServerPlayer p : ps) { p.removeEffect(MobEffects.BLINDNESS); p.removeEffect(MobEffects.MOVEMENT_SLOWDOWN); cancelFlight(sv, p.getUUID(), "the airport is closed", true); } }
                    else { arrive(sv, tr, ps); landed(sv, ps); }
                    it.remove();
                }
                continue;
            }
            if (!tr.blind && tr.t >= 10) {
                tr.blind = true;
                for (ServerPlayer p : ps) {
                    p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 70, 0, false, false, false));
                    p.displayClientMessage(Component.literal((tr.via.equals("ferry") ? "Sailing to " : "Flying to ") + tr.name + "...").withStyle(ChatFormatting.AQUA), true);
                }
            }
            if (tr.t >= 34) { arrive(sv, tr, ps); it.remove(); }
        }
    }

    // ------------------------------------------------------------------ fares of flights in the air
    private static boolean flightOpen(MinecraftServer sv, Trip tr) {
        ShipData.Stop a = null, b = null;
        for (ShipData.Stop s : stops(sv, "airfield")) { if (s.at().equals(tr.from)) a = s; if (s.at().equals(tr.dest)) b = s; }
        return a != null && b != null && net.indcomplex.aviation.Airports.flies(sv, a) && net.indcomplex.aviation.Airports.flies(sv, b);
    }

    /** the travellers stand at the destination: their fares are used up */
    private static void landed(MinecraftServer sv, List<ServerPlayer> ps) {
        ShipData sd = ShipData.get(sv);
        for (ServerPlayer p : ps) if (sd.fares.removeIf(f -> f.who().equals(p.getUUID()))) sd.setDirty();
    }

    private static void cancelAllFlights(MinecraftServer sv) {
        for (ShipData.Fare f : new ArrayList<>(ShipData.get(sv).fares)) cancelFlight(sv, f.who(), "the server stopped", false);
    }

    /** takes a traveller off their flight and pays the fare back; the fare record goes first, so it can only happen once.
     *  now = the traveller is still connected and reads the line at once */
    private static void cancelFlight(MinecraftServer sv, UUID who, String why, boolean now) {
        ShipData sd = ShipData.get(sv);
        for (ShipData.Fare f : new ArrayList<>(sd.fares)) {
            if (!f.who().equals(who) || !sd.fares.remove(f)) continue;
            sd.setDirty();
            for (Trip tr : TRIPS) if (tr.via.equals("flight")) tr.people.remove(who);
            String reason = "Refund: flight to " + f.to();
            var bd = net.indcomplex.business.BizData.get(sv);
            var biz = f.biz().isEmpty() ? null : bd.biz.get(f.biz());
            if (biz != null) net.indcomplex.business.BizOps.income(bd, biz, f.payer(), f.amount(), reason, net.indcomplex.economy.Bank.day(sv));
            else net.indcomplex.economy.Bank.pay(sv, f.payer(), f.amount(), reason);
            String line = "[Travel] Your flight to " + f.to() + " was cancelled (" + why + "): " + net.indcomplex.economy.Money.fmt(f.amount()) + " went back to " + (biz != null ? biz.name : "your account") + ".";
            ServerPlayer payer = sv.getPlayerList().getPlayer(f.payer());
            if (payer != null && (now || !f.payer().equals(who))) payer.sendSystemMessage(Component.literal(f.payer().equals(who) ? line
                    : "[Travel] A passenger's flight to " + f.to() + " was cancelled: " + net.indcomplex.economy.Money.fmt(f.amount()) + " went back to " + (biz != null ? biz.name : "your account") + ".").withStyle(ChatFormatting.YELLOW));
            else sd.fareNotes.merge(f.payer(), line, (a, b) -> a + "\n" + b);
            net.indcomplex.IndComplex.LOG.info("[ship] fare {} for the flight to {} refunded to {} ({})", f.amount(), f.to(), biz != null ? biz.name : f.payer().toString(), why);
        }
    }

    private static void fareNote(ServerPlayer p) {
        ShipData sd = ShipData.get(p.server);
        String s = sd.fareNotes.remove(p.getUUID());
        if (s == null) return;
        sd.setDirty();
        for (String line : s.split("\n")) p.sendSystemMessage(Component.literal(line).withStyle(ChatFormatting.YELLOW));
    }

    private static void arrive(MinecraftServer sv, Trip tr, List<ServerPlayer> ps) {
        ServerLevel lv = sv.overworld();
        lv.getChunk(tr.dest.getX() >> 4, tr.dest.getZ() >> 4);
        Entity veh = null;
        for (ServerLevel l : sv.getAllLevels()) { Entity f = tr.vehicle == null ? null : l.getEntity(tr.vehicle); if (f != null) { veh = f; break; } }
        Map<UUID, Entity> riders = new LinkedHashMap<>();
        if (veh != null) {
            for (Entity r : veh.getIndirectPassengers()) riders.put(r.getUUID(), r);
            for (Entity r : new ArrayList<>(riders.values())) r.stopRiding();
            BlockPos vs = DropSpots.groundNear(lv, tr.dest.offset(6, 0, 0), 14);
            veh.moveTo(vs.getX() + .5, vs.getY(), vs.getZ() + .5, veh.getYRot(), 0);
            veh.setDeltaMovement(Vec3.ZERO);
        }
        int i = 0;
        for (ServerPlayer p : ps) {
            BlockPos at = DropSpots.groundNear(lv, tr.dest.offset((i % 3) - 1, 0, 2 + i / 3), 12);
            lv.getChunk(at.getX() >> 4, at.getZ() >> 4);
            if (p.isPassenger()) p.stopRiding();
            if (veh == null) net.indcomplex.core.CalmTeleport.teleport(p, lv, at.getX() + .5, at.getY(), at.getZ() + .5, p.getYRot(), 0f);
            else p.teleportTo(lv, at.getX() + .5, at.getY(), at.getZ() + .5, p.getYRot(), 0f);   // riders are remounted at once
            p.resetFallDistance();
            p.sendSystemMessage(Component.literal("[Travel] Welcome to " + tr.name + ".").withStyle(ChatFormatting.GREEN));
            i++;
        }
        if (veh != null) {
            Entity v = veh;
            List<ServerPlayer> seated = new ArrayList<>(ps);
            seated.removeIf(p -> !tr.seat.containsKey(p.getUUID()));
            seated.sort(Comparator.comparingInt(p -> tr.seat.get(p.getUUID())));
            for (ServerPlayer p : seated) p.startRiding(v, true);
        }
    }

    // ------------------------------------------------------------------ dev commands: /indcship stop <harbour|airfield|market> <name...>, /indcship counters
    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indcship").requires(s -> s.hasPermission(2))
                .then(Commands.literal("stop").then(Commands.argument("kind", StringArgumentType.word()).then(Commands.argument("name", StringArgumentType.greedyString()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    String kind = StringArgumentType.getString(c, "kind"), name = StringArgumentType.getString(c, "name");
                    ShipData.Stop st = addStop(p.serverLevel(), p.blockPosition(), name, "", kind);
                    if (!kind.equals("market")) ensureCounter(p.serverLevel(), st);
                    c.getSource().sendSuccess(() -> Component.literal("stop '" + name + "' (" + kind + ") at " + p.blockPosition().toShortString()), false);
                    return 1; }))))
                .then(Commands.literal("tpcounter").then(Commands.argument("i", IntegerArgumentType.integer(0, 99)).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    List<ShipData.Stop> l = new ArrayList<>();
                    for (ShipData.Stop s : ShipData.get(p.server).stops) if (s.counter != Long.MIN_VALUE) l.add(s);
                    int i = IntegerArgumentType.getInteger(c, "i");
                    if (i >= l.size()) { c.getSource().sendFailure(Component.literal("only " + l.size() + " counters")); return 0; }
                    BlockPos b = BlockPos.of(l.get(i).counter);
                    net.indcomplex.core.CalmTeleport.teleport(p, p.serverLevel(), b.getX() + .5, b.getY(), b.getZ() + 2.5, 180f, 24f);
                    c.getSource().sendSuccess(() -> Component.literal("at the counter of " + l.get(i).name + " " + b.toShortString()), false);
                    return 1; })))
                .then(Commands.literal("stops").executes(c -> {
                    for (ShipData.Stop s : ShipData.get(c.getSource().getServer()).stops) c.getSource().sendSuccess(() -> Component.literal(s.kind + " " + s.name + " " + s.at().toShortString() + (s.counter == Long.MIN_VALUE ? " (no counter)" : " counter " + BlockPos.of(s.counter).toShortString())), false);
                    return 1; }))
                .then(Commands.literal("trip").then(Commands.argument("i", IntegerArgumentType.integer(0, 99)).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    BlockPos counter = null; double bd = 1e9;
                    for (ShipData.Stop s : ShipData.get(p.server).stops) if (s.counter != Long.MIN_VALUE && Reach.dist(BlockPos.of(s.counter), p.blockPosition()) < bd) { bd = Reach.dist(BlockPos.of(s.counter), p.blockPosition()); counter = BlockPos.of(s.counter); }
                    if (counter == null) { c.getSource().sendFailure(Component.literal("no counter")); return 0; }
                    CompoundTag m = menu(p, counter); ListTag l = m.getList("dests", 10);
                    int i = IntegerArgumentType.getInteger(c, "i");
                    if (i >= l.size()) { c.getSource().sendFailure(Component.literal("no such destination")); return 0; }
                    String err = go(p, counter, l.getCompound(i).getLong("id"));
                    if (err != null) { p.sendSystemMessage(Component.literal("[Travel] " + err + ".").withStyle(ChatFormatting.RED)); return 0; }
                    return 1; }))));
    }
}
