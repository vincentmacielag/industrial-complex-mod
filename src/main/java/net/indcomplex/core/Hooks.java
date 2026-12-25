/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.core;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Cross-module calls. A module that provides a feature replaces the default at mod construction time;
 * other modules call through here so they compile and run even when the provider isn't present.
 */
public final class Hooks {
    private Hooks() {}

    public interface MarketOpener { void open(ServerPlayer player, String companyId, boolean inPerson); }
    public interface Money { boolean charge(ServerPlayer player, long amount, String reason); }
    public interface Deposit { void deposit(ServerPlayer player, long amount, String reason); }
    public interface Balance { long balance(ServerPlayer player); }
    public interface PayloadOrbited { void onOrbit(ServerPlayer player, ItemStack payload); }
    public interface HasPerk { boolean has(ServerPlayer player, String perk); }
    public interface Protected { boolean is(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos); }
    public interface NpcSpawner { net.minecraft.world.entity.Entity spawn(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos, String companyId, String role); }
    public interface CanBuild { boolean can(net.minecraft.world.entity.player.Player player, net.minecraft.core.BlockPos pos); }
    public interface Alarm { void raise(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos, net.minecraft.world.entity.LivingEntity culprit, int radius); }
    public interface GuardSpawner { net.minecraft.world.entity.Entity spawn(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos, java.util.UUID owner, String post); }
    public interface Wanted { boolean is(net.minecraft.world.entity.player.Player player); }
    public interface Deliver { void deliver(ServerPlayer player, java.util.List<ItemStack> stacks, String from); }
    public interface ShipDeparted { void departed(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos dock); }
    public interface TownCenter { net.minecraft.core.BlockPos get(net.minecraft.server.level.ServerLevel level); }
    public interface Standing { int get(ServerPlayer player, String faction); void add(ServerPlayer player, String faction, int delta, String reason); }
    public interface WarshipSpawner { net.minecraft.world.entity.Entity spawn(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos, String faction, String shipClass); }
    public interface SoldierSpawner { net.minecraft.world.entity.Entity spawn(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos, String nation, String rank); }
    public interface VehicleSpawner { net.minecraft.world.entity.Entity spawn(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos, String type, String faction, boolean npcPatrol); }
    public interface LotRegistrar { void register(net.minecraft.server.level.ServerLevel level, String id, net.minecraft.core.BlockPos min, net.minecraft.core.BlockPos max, String kind, long price, String region); }
    public interface NationAt { String at(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos); }
    public interface VehicleStolen { void on(net.minecraft.server.level.ServerLevel level, net.minecraft.world.entity.Entity vehicle, String faction, String type, ServerPlayer thief); }
    public interface ShipFaction { String of(net.minecraft.world.entity.Entity e); }
    public interface ShipSunk { void on(net.minecraft.server.level.ServerLevel level, String faction, String shipClass, net.minecraft.server.level.ServerPlayer killer); }
    public interface AtWar { boolean at(String factionA, String factionB); }
    public interface FactionColor { int argb(String faction); }
    public interface StructureFinder { java.util.List<String> nearby(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos from, int radiusBlocks); }

    /** Economy: open a company's market screen. inPerson = talking to its NPC (no shipping fee). */
    public static MarketOpener openMarket = (p, c, i) -> p.sendSystemMessage(Component.literal("The market is offline."));
    /** Economy: take money; returns false (and charges nothing) if the player can't afford it. */
    public static Money charge = (p, a, r) -> false;
    /** Economy: give money. */
    public static Deposit deposit = (p, a, r) -> {};
    /** Economy: current balance. */
    public static Balance balance = p -> 0;
    /** Economy: a launched rocket put this payload (satellite item) in orbit for this player. */
    public static PayloadOrbited payloadOrbited = (p, s) -> {};
    /** Aerospace: does the player own a working satellite perk? ("recon", "comms", "gps"). */
    public static HasPerk hasPerk = (p, k) -> false;
    /** World: true inside the spawn town (explosions must not break blocks there; config can turn this off). */
    public static Protected protectedArea = (l, p) -> false;
    /** World: spawn a company NPC standing at pos (role: "clerk", "worker", "guard", "harbormaster"...). Returns null if NPCs aren't present. */
    public static NpcSpawner spawnNpc = (l, p, c, r) -> null;
    /** Property: may this player build/break/open containers here? false inside someone else's property (or the protected town). */
    public static CanBuild canBuild = (p, pos) -> true;
    /** World: raise an alarm: guards within radius turn hostile to the culprit (bank vault, ports, cargo ships, cash trucks). */
    public static Alarm alarm = (l, p, c, r) -> {};
    /** Security (heist module): spawn an armed security guard. owner = player who hired it (null = Ironclad/town guard);
     *  post = "bank", "port", "ship", "truck", "property". Neutral until provoked. Returns null if absent. */
    public static GuardSpawner spawnGuard = (l, p, o, post) -> null;
    public static Wanted isWanted = p -> false;
    /** Purchase delivery: default puts items in the inventory (drops the rest). Automation swaps in drone delivery to a drone pad. */
    public static Deliver deliver = (p, stacks, from) -> { for (ItemStack s : stacks) if (!p.getInventory().add(s.copy())) p.drop(s.copy(), false); };
    /** Naval: an NPC cargo ship just left the port whose dock is at this position (economy pays out export docks near it). */
    public static final java.util.List<ShipDeparted> shipDeparted = new java.util.concurrent.CopyOnWriteArrayList<>();
    /** World: centre of the spawn town (Industrial Exchange); default = world spawn. */
    public static TownCenter townCenter = l -> l.getSharedSpawnPos();
    /** Service NPCs/blocks by company id (realty, security, robotics...). Providers put an opener here; openService falls back to the market. */
    public static final java.util.Map<String, java.util.function.Consumer<ServerPlayer>> services = new java.util.concurrent.ConcurrentHashMap<>();
    public static void openService(ServerPlayer player, String companyId, boolean inPerson) {
        var s = services.get(companyId);
        if (s != null) s.accept(player); else openMarket.open(player, companyId, inPerson);
    }
    /** World: names + coordinates of mod structures near a point (recon satellite / tablet map). */
    public static StructureFinder findStructures = (l, p, r) -> java.util.List.of();
    /** All registered structure finders (world, regions, factions...). Add yours with structureFinders.add(...); call findStructures to query all. */
    public static final java.util.List<StructureFinder> structureFinders = new java.util.concurrent.CopyOnWriteArrayList<>();
    static {
        findStructures = (l, p, r) -> { java.util.List<String> out = new java.util.ArrayList<>(); for (StructureFinder f : structureFinders) out.addAll(f.nearby(l, p, r)); return out; };
    }
    /** Factions: a player's standing with a nation (-100..100). Trading/contracts raise it, crimes against it or arming its enemies lower it. */
    public static Standing standing = new Standing() {
        public int get(ServerPlayer player, String faction) { return 0; }
        public void add(ServerPlayer player, String faction, int delta, String reason) {}
    };
    /** Naval: spawn an NPC warship of a nation (shipClass: patrol, corvette, frigate, destroyer). Provided by naval; null if not loaded. */
    public static WarshipSpawner spawnWarship = (l, p, f, c) -> null;
    /** Factions: are two nations at war right now? Provided by factions. */
    public static AtWar atWar = (a, b) -> false;
    /** Factions: a nation's flag/uniform color (ARGB). */
    public static FactionColor factionColor = f -> 0xFFFFFFFF;
    /** Naval: which nation a ship entity sails for (null = not a ship / no faction; "player" = player-owned). */
    public static ShipFaction shipFaction = e -> null;
    /** Naval fires these when a ship sinks (killer may be null). Factions listens for war contracts + standing. */
    public static final java.util.List<ShipSunk> shipSunk = new java.util.concurrent.CopyOnWriteArrayList<>();
    /** Factions: spawn a nation soldier (rank: private, sergeant, officer, marine, pilot). Null if factions is not loaded. */
    public static SoldierSpawner spawnSoldier = (l, p, n, r) -> null;
    /** Vehicles: spawn a vehicle by id (pickup_truck, apc, armored_truck, fighter_jet, stealth_jet, helicopter, attack_helicopter,
     *  transport_helicopter, heavy_lift_helicopter, forklift, tank) in a faction's markings; npcPatrol = NPC-driven patrol loop around pos, else parked. */
    public static VehicleSpawner spawnVehicle = (l, p, t, f, patrol) -> { VehicleSpawner v = Hooks.vehicleTypes.get(t); return v == null ? null : v.spawn(l, p, t, f, patrol); };
    /** Vehicle modules register each vehicle id here (vehicles: pickup_truck, apc, ...; tank module: tank). spawnVehicle looks them up. */
    public static final java.util.Map<String, VehicleSpawner> vehicleTypes = new java.util.concurrent.ConcurrentHashMap<>();
    public interface SettlementBuilt { void on(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos center, String nation, String kind, int radius); }
    /** Factions fires these after it builds a nation settlement. kind: capital, town, port, village. Military answers with a base + airfield
     *  (capital), a mini outpost sized to the town (town/port: tier 2-3, village: tier 1 checkpoint). */
    public static final java.util.List<SettlementBuilt> settlementBuilt = new java.util.concurrent.CopyOnWriteArrayList<>();
    /** Property: offer a lot for sale (kind: garage, shop, workshop, factory, complex; region = nation id or town name). */
    public static LotRegistrar registerLot = (l, id, a, b, k, price, r) -> {};
    public interface LotBuilding { void set(net.minecraft.server.level.ServerLevel level, String id, int w, int d); }
    /** Property: the building on a registered lot is smaller than the lot, w x d in world x and z. */
    public static LotBuilding lotBuilding = (l, id, w, d) -> {};
    /** Factions: which nation's territory a position is in (null = none / neutral). */
    public static NationAt nationAt = (l, p) -> null;
    public static final java.util.List<VehicleStolen> vehicleStolen = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** Town life: rumor sources. Townlife NPCs (gossips, informants, bartenders) pick from every source. target = place for a waypoint (may be null);
     *  price = what an informant charges (0 = free gossip). Regions, factions, naval, security etc. can add their own. */
    public record Rumor(String text, net.minecraft.core.BlockPos target, int price) {}
    public interface RumorSource { java.util.List<Rumor> rumors(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos near, net.minecraft.server.level.ServerPlayer player); }
    public static final java.util.List<RumorSource> rumorSources = new java.util.concurrent.CopyOnWriteArrayList<>();
    public static java.util.function.Consumer<net.minecraft.server.level.ServerPlayer> clearWanted = pl -> {};
    /** Printing (and any module): item ids every nation's procurement buyers take (drones, robots, printed rocket parts...).
     *  Value = buy factor (x base price from Shops.EXTRA; 1.0 = list price). Factions reads this in its nation buyers. */
    public static final java.util.Map<String, Double> nationBuys = new java.util.concurrent.ConcurrentHashMap<>();
    public static final java.util.List<net.minecraft.world.level.levelgen.structure.BoundingBox> reservedAreas = new java.util.concurrent.CopyOnWriteArrayList<>();
    /** Property fills it in: the box (x and z) touches land a player owns through a land deed. Overworld, server thread. */
    public static java.util.function.Predicate<net.minecraft.world.level.levelgen.structure.BoundingBox> claimed = b -> false;
    /** No new building here: planned ground, or a player's land claim. */
    public static boolean reserved(net.minecraft.world.level.levelgen.structure.BoundingBox box) {
        return planned(box) || claimed.test(box);
    }
    /** Planned ground only (for what is not a new building: town road cells, shipyards with their own rule). */
    public static boolean planned(net.minecraft.world.level.levelgen.structure.BoundingBox box) {
        for (var r : reservedAreas) if (r.intersects(box)) return true;
        return net.indcomplex.aviation.Airports.onPlanned(box);   // airports and hangar parks may open later: nothing new goes on their land
    }

    public interface NewsPoster { void post(net.minecraft.server.level.ServerLevel level, String kind, Component headline, net.minecraft.core.BlockPos pos); }
    public static NewsPoster postNews = (l, k, h, p) -> {};
    public interface RoadAhead { net.minecraft.core.BlockPos find(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos, float yawDeg, int dist); }
    public static RoadAhead roadAhead = (l, p, y, d) -> null;
    public static java.util.function.ToDoubleFunction<String> nationSupply = n -> 1.0;
    public static java.util.function.Predicate<net.minecraft.world.level.Level> townNight = l -> { long t = l.getDayTime() % 24000L; return t >= 13000L && t < 23000L; };

    public interface SiteBuilder { void build(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos centre, net.minecraft.world.level.block.Rotation rot, String nation, String name); }
    public static final java.util.Map<String, SiteBuilder> siteBuilders = new java.util.concurrent.ConcurrentHashMap<>();
    /** Side length in blocks of each registered site kind. */
    public static final java.util.Map<String, Integer> siteSizes = new java.util.concurrent.ConcurrentHashMap<>();
    /** Changes a player's standing with a nation and tells them why. */
    public interface AddStanding { void add(net.minecraft.server.level.ServerPlayer player, String nation, int delta, String why); }
    public static AddStanding addStanding = (p, n, d, w) -> {};
    public static java.util.function.Function<net.minecraft.server.level.ServerPlayer, String> payerName = p -> "you";
}
