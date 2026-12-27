/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.business.Business;
import net.indcomplex.campus.Account;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

public final class FleetSale {
    private FleetSale() {}
    public static final String LANE = "fleet";
    static final int RANGE = 144;
    static final int GRID = 4, SIDE = RANGE + 72;

    public record Offer(WarClass cls, long price, String name, String text) {}
    public static final List<Offer> OFFERS = List.of(
            // US Navy (Valemont) — FFG_W and DDG_W kept first for save/UI compatibility
            new Offer(WarClass.FFG_W,  9_000_000, "Warden Frigate", "US Navy: Aegis SPY-6 radar, 57 mm Mk 110, 16 NSM/Harpoon, 32 SM-2/ESSM VLS, RAM Block 2, hangar."),
            new Offer(WarClass.DDG_W, 14_000_000, "Alessandri Destroyer", "US Navy: Aegis SPY-6, 5-inch Mk 45, 16 LRASM/Harpoon, 96 SM-6 VLS, Phalanx CIWS, twin hangar."),
            new Offer(WarClass.CG_W,  22_000_000, "Zumwalt Stealth Cruiser", "US Navy flagship: stealth hull, twin 155 mm AGS LRLAP, 20 LRASM/Tomahawk, 80 SM-6 VLS, laser CIWS, twin hangar."),
            new Offer(WarClass.LCS_W,  6_500_000, "Freedom Littoral Combat Ship", "US Navy high-speed littoral craft: 57 mm Mk 110, 12 NSM anti-ship missiles, RAM Block 2, 30 mm guns, hangar."),
            new Offer(WarClass.FMB_US, 4_200_000, "Viper Stealth Patrol Boat", "US Navy coastal stealth missile boat: shallow waterjet draft, pop-up 57 mm stealth gun, 8 flush LRASM missiles, SeaRAM, twin 25 mm RWS."),
            // European (Verdant / Sunreach)
            new Offer(WarClass.FFG_N,  8_200_000, "FREMM Frigate", "European multipurpose frigate: twin 76 mm OTO Melara, 12 Exocet/NSM, 64 Aster VLS, 35 mm Millennium CIWS, hangar."),
            new Offer(WarClass.COR_W,  5_400_000, "Visby Stealth Corvette", "European stealth corvette: low-RCS hull, retractable 57 mm Bofors, 8 RBS-15/NSM anti-ship missiles, waterjets."),
            new Offer(WarClass.COR_G,  5_000_000, "K130 Braunschweig Corvette", "European patrol corvette: 76 mm OTO Melara, 4 RBS-15/NSM, twin RAM launchers, 27 mm guns, twin RHIBs."),
            new Offer(WarClass.FMB_W,  3_400_000, "Skjold Fast Missile Boat", "European surface-effect stealth missile boat: 76 mm stealth gun, 8 NSM missiles, blistering top speed."),
            // Eastern (Ironhaven / Ostrand)
            new Offer(WarClass.CG_E,  18_500_000, "Type 055 Renhai Cruiser", "Eastern heavy cruiser: 130 mm H/PJ-45, 16 YJ-18, 112 HHQ-9B VLS, Type 1130 CIWS, HHQ-10, twin hangar."),
            new Offer(WarClass.DDG_C, 12_000_000, "Type 052D Destroyer", "Eastern guided-missile destroyer: 130 mm H/PJ-45, 12 YJ-18, 64 HHQ-9B VLS, Type 730 CIWS, HHQ-10, hangar."),
            new Offer(WarClass.FFG_C,  7_200_000, "Type 054A Frigate", "Eastern general-purpose frigate: 76 mm H/PJ-26, 8 YJ-83, 40 HQ-16 VLS, twin Type 1130 CIWS, hangar."),
            new Offer(WarClass.COR_C,  4_000_000, "Type 056A Corvette", "Eastern coastal corvette: 76 mm H/PJ-26, 4 YJ-83, HHQ-10 8-round launcher, twin 30 mm deck guns."),
            new Offer(WarClass.FMB_C,  2_600_000, "Type 022 Houbei Catamaran", "Eastern wave-piercing missile catamaran: 8 YJ-83 anti-ship missiles, 30 mm AK-630, high speed."),
            new Offer(WarClass.COR_R,  4_400_000, "Karakurt Corvette", "Eastern missile corvette: 76 mm AK-176MA, 8 Kalibr/Onyx missiles, 8 UKSK VLS, Pantsir-M air defense."),
            // Western (US/NATO) Nuclear Submarines
            new Offer(WarClass.SUB_VIRGINIA, 32_000_000, "Virginia-Class Block V SSN", "US Navy nuclear attack submarine: Virginia Payload Module, 40 Tomahawk/anti-ship VLS, heavy torpedoes, shrouded pump-jet, spherical bow sonar."),
            new Offer(WarClass.SUB_SEAWOLF,  38_000_000, "Seawolf-Class SSN", "US Navy deep-diving hunter-killer SSN: HY-100 pressure hull, 8 torpedo tubes, extreme acoustic stealth, ultra-quiet pump-jet propulsor."),
            new Offer(WarClass.SUB_COLUMBIA, 58_000_000, "Columbia-Class SSBN", "US Navy strategic ballistic missile submarine: 16 Trident II D5 SLBM launch tubes, life-of-ship nuclear core, electric-drive pump-jet."),
            // Eastern (Russia/PLAN) Nuclear Submarines
            new Offer(WarClass.SUB_YASEN, 28_000_000, "Yasen-M (Project 885M) SSN", "Eastern nuclear cruise missile submarine: 32 Kalibr/Onyx/Zircon VLS cells, 10 torpedo tubes, low-noise titanium-steel hull."),
            new Offer(WarClass.SUB_093B,  25_000_000, "Type 093B Shang SSN", "Eastern nuclear attack submarine: VLS cruise missile module, shrouded pump-jet propulsor, anechoic acoustic cladding, bow sonar sphere."),
            new Offer(WarClass.SUB_BOREI, 48_000_000, "Borei-A (Project 955A) SSBN", "Eastern strategic ballistic missile submarine: 16 Bulava SLBM launch tubes, shrouded pump-jet, reinforced Arctic pressure hull."));
    static Offer offer(String id) { for (Offer o : OFFERS) if (o.cls.id.equals(id)) return o; return null; }

    // ---------------------------------------------------------------- network
    public record StatePayload(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<StatePayload> TYPE = new Type<>(Reg.id("fleet_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, StatePayload> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, StatePayload::tag, StatePayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record BuyPayload(String ship, long price) implements CustomPacketPayload {
        public static final Type<BuyPayload> TYPE = new Type<>(Reg.id("fleet_buy"));
        public static final StreamCodec<RegistryFriendlyByteBuf, BuyPayload> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, BuyPayload::ship, ByteBufCodecs.VAR_LONG, BuyPayload::price, BuyPayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    static void init(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent e) -> {
            var r = e.registrar("1").optional();
            r.playToClient(StatePayload.TYPE, StatePayload.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.naval.FleetScreen.state(p.tag())));
            r.playToServer(BuyPayload.TYPE, BuyPayload.CODEC, (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> click(sp, p.ship(), p.price())); });
        });
        NeoForge.EVENT_BUS.addListener(FleetSale::commands);
        Checks.add("fleet", FleetCheck::run);
        if (net.indcomplex.shipyard.YardHook.fleet == null) {
            net.indcomplex.shipyard.YardHook.fleet = new net.indcomplex.shipyard.YardHook.Fleet() {
                @Override public boolean exists(String id) { return net.indcomplex.shipyard.YardHook.warClass(id) != null; }
                @Override public boolean deliver(ServerLevel lv, BlockPos at, float yaw, String id, UUID owner) {
                    WarClass wc = net.indcomplex.shipyard.YardHook.warClass(id);
                    return wc != null && deliverAt(lv, at, yaw, wc, owner, "") != null;
                }
            };
        }
    }

    // ---------------------------------------------------------------- the desk
    private static final Map<ServerPlayer, BlockPos> AT = new WeakHashMap<>();   // whose harbor master each player opened last
    private static final Map<ServerPlayer, Long> CLICK_AT = new WeakHashMap<>();   // rate limit for fleet_buy packets
    private record SpotKey(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim, BlockPos from, WarClass cls) {}
    private record SpotHit(long at, Spot spot) {}
    private static final Map<SpotKey, SpotHit> SPOT_CACHE = new java.util.HashMap<>();

    public static void open(ServerPlayer p, BlockPos kiosk, String msg) {
        AT.put(p, kiosk.immutable());
        CompoundTag t = new CompoundTag();
        t.putString("payer", Business.payerName(p)); t.putLong("balance", Hooks.balance.balance(p)); t.putString("msg", msg);
        ListTag l = new ListTag();
        for (Offer o : OFFERS) {
            CompoundTag c = new CompoundTag();
            c.putString("id", o.cls.id); c.putString("name", o.name); c.putString("text", o.text); c.putLong("price", o.price); c.putString("why", why(p, kiosk, o));
            c.putString("bloc", o.cls.doctrine.name()); c.putString("nation", o.cls.nation);
            c.putInt("radar", o.cls.radarRange()); c.putBoolean("stealth", o.cls.rcs < 0.75f);
            c.putString("size", Math.round(o.cls.len) + " x " + Math.round(o.cls.half * 2) + ", hull " + (int) o.cls.hp + ", " + Math.round(o.cls.speed * 20) + " blocks/s");
            l.add(c);
        }
        t.put("ships", l);
        ListTag m = new ListTag();
        FleetData.get(p.server).ships.values().forEach(r -> {
            if (!r.owner().equals(p.getUUID()) && !Business.isMember(r.company(), p.getUUID())) return;
            Offer o = offer(r.cls());
            boolean here = r.dim().equals(p.level().dimension().location().toString());
            CompoundTag c = new CompoundTag();
            c.putString("s", (o == null ? "Ship" : o.name) + " at " + r.x() + ", " + r.z() + (here ? " (" + (int) Math.hypot(r.x() - p.getX(), r.z() - p.getZ()) + " blocks away)" : " in another world") + ", hull " + r.hull() + "%");
            m.add(c);
        });
        t.put("mine", m);
        PacketDistributor.sendToPlayer(p, new StatePayload(t));
    }

    static String why(ServerPlayer p, BlockPos kiosk, Offer o) {
        if (!Lanes.on(LANE)) return "Ship sales are closed on this server.";
        if (!p.level().getBlockState(kiosk).is(Naval.HARBOR_MASTER.get()) || p.distanceToSqr(Vec3.atCenterOf(kiosk)) > 12 * 12) return "Stand at the harbor master to buy a ship.";
        if (FleetOrders.ownedCount(p.server, p.getUUID()) >= FleetOrders.MAX_SHIPS_PER_PLAYER) return "Fleet limit reached (" + FleetOrders.MAX_SHIPS_PER_PLAYER + " ships).";
        Spot s = spot(p.serverLevel(), kiosk, o.cls);
        if (!s.why.isEmpty()) return s.why;
        long have = Hooks.balance.balance(p);
        return have < o.price ? "You need " + FreightJobs.money(o.price - have) + " more (" + Business.payerName(p) + ")." : "";
    }

    private static void click(ServerPlayer p, String id, long price) {
        long now = p.serverLevel().getGameTime();
        Long last = CLICK_AT.get(p);
        if (last != null && now >= last && now - last < 10) return;   // at most twice a second per player
        CLICK_AT.put(p, now);
        BlockPos k = AT.get(p);
        Offer o = offer(id);
        if (k == null || o == null) return;
        String m = price != o.price ? "The price has changed. Look again." : buy(p, k, o);
        open(p, k, m.isEmpty() ? "The " + o.name + " is yours. She lies " + where(p, o) + "." : m);
    }
    private static String where(ServerPlayer p, Offer o) {
        FleetShip s = LAST.get(p);
        if (s == null) return "in the harbor";
        double dx = s.getX() - p.getX(), dz = s.getZ() - p.getZ();
        return (int) Math.hypot(dx, dz) + " blocks to the " + net.minecraft.core.Direction.getNearest(dx, 0, dz).getName();
    }
    private static final Map<ServerPlayer, FleetShip> LAST = new WeakHashMap<>();

    /** Pays and delivers. "" = done, else the reason; without a ship nothing stays paid. */
    static String buy(ServerPlayer p, BlockPos kiosk, Offer o) {
        String no = why(p, kiosk, o);
        if (!no.isEmpty()) return no;
        Spot s = spot(p.serverLevel(), kiosk, o.cls);
        Account a = Account.charge(p, o.price, o.name);
        if (a == null) return "The payment did not go through.";
        FleetShip ship = deliver(p.serverLevel(), s, o.cls, p.getUUID(), a.bizId());
        if (ship == null) { a.refund(p.server, o.price, o.name + " not delivered"); return "She could not be delivered. You have your money back."; }
        LAST.put(p, ship);
        return "";
    }
    static FleetShip deliverAt(ServerLevel l, BlockPos at, float yaw, WarClass c, UUID owner, String company) {
        return deliver(l, new Spot(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, ""), c, owner, company);
    }
    static FleetShip deliver(ServerLevel l, Spot s, WarClass c, UUID owner, String company) {
        if (!(WarShip.forPlayer(l, c, owner, company) instanceof FleetShip ship)) return null;
        ship.moveTo(s.x, s.y - c.draft, s.z, s.yaw, 0);
        if (!l.addFreshEntity(ship)) return null;
        SPOT_CACHE.clear();
        ship.ops.firstLoad();
        FleetData.get(l.getServer()).seen(ship);
        return ship;
    }

    /** Middle of the ship on the water, or why there is none. */
    record Spot(double x, double y, double z, float yaw, String why) {}

    static Spot spot(ServerLevel l, BlockPos from, WarClass c) {
        long now = l.getGameTime();
        SpotKey key = new SpotKey(l.dimension(), from.immutable(), c);
        SpotHit hit = SPOT_CACHE.get(key);
        if (hit != null && now >= hit.at && now - hit.at < 20) return hit.spot;
        int n = SIDE * 2 / GRID + 1;
        float[] top = new float[n * n];   // water level where it is deep enough and nothing stands in or over it, else NaN
        LevelChunk ch = null;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int i = 0; i < n; i++) for (int k = 0; k < n; k++) {
            int x = from.getX() - SIDE + i * GRID, z = from.getZ() - SIDE + k * GRID;
            top[i * n + k] = Float.NaN;
            if (ch == null || ch.getPos().x != x >> 4 || ch.getPos().z != z >> 4) ch = l.getChunkSource().getChunkNow(x >> 4, z >> 4);
            if (ch == null) continue;
            int y = ch.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15), floor = ch.getHeight(Heightmap.Types.OCEAN_FLOOR, x & 15, z & 15);
            if (y - floor < c.draft + 1 || !ch.getFluidState(m.set(x, y, z)).is(FluidTags.WATER)) continue;
            top[i * n + k] = y + ch.getFluidState(m).getHeight(l, m);
        }
        List<ShipBase> ships = l.getEntitiesOfClass(ShipBase.class, new AABB(from).inflate(SIDE, 60, SIDE), s -> !s.isRemoved());
        double hl = c.len / 2 + 5, hb = c.half + 4, best = 1e9;
        Spot found = null;
        boolean taken = false;
        for (int dx = -RANGE; dx <= RANGE; dx += GRID) for (int dz = -RANGE; dz <= RANGE; dz += GRID) {
            double d = Math.hypot(dx, dz);
            if (d > RANGE || d >= best) continue;
            float t = at(top, n, dx, dz);
            if (Float.isNaN(t)) continue;
            for (int q = 0; q < 8 && d < best; q++) {
                double a = q * Math.PI / 8, s = Math.sin(a), co = Math.cos(a);
                boolean ok = true;
                for (double u = -hl; ok && u <= hl; u += GRID) for (double v = -hb; ok && v <= hb; v += hb / 3) ok = at(top, n, dx - s * u + co * v, dz + co * u + s * v) == t;
                if (!ok) continue;
                Spot p = new Spot(from.getX() + dx + 0.5, t, from.getZ() + dz + 0.5, q * 22.5f, "");
                if (ships.stream().anyMatch(o -> meets(p, c, o))) { taken = true; continue; }
                best = d; found = p;
            }
        }
        Spot res = found != null ? found : new Spot(0, 0, 0, 0, taken ? "Another ship lies where she would be delivered. Move it away first."
                : "No room for her here: she needs open water " + Math.round(hl * 2) + " x " + Math.round(hb * 2) + " blocks and " + (int) Math.ceil(c.draft + 1) + " deep within " + RANGE + " blocks of the harbor master.");
        if (SPOT_CACHE.size() > 64) SPOT_CACHE.clear();
        SPOT_CACHE.put(key, new SpotHit(now, res));
        return res;
    }
    private static float at(float[] top, int n, double dx, double dz) {
        int i = (int) Math.round((dx + SIDE) / GRID), k = (int) Math.round((dz + SIDE) / GRID);
        return i < 0 || k < 0 || i >= n || k >= n ? Float.NaN : top[i * n + k];
    }
    /** Does the new ship touch this one (4 blocks to spare)? */
    private static boolean meets(Spot p, WarClass c, ShipBase o) {
        double a = p.yaw * Math.PI / 180, s = Math.sin(a), co = Math.cos(a);
        ShipGeo g = o.geo();
        double r = g == null ? 8 : 0;
        for (double u = -c.len / 2; u <= c.len / 2; u += 3) for (int k = -1; k <= 1; k++) {
            double v = k * c.half, x = p.x - s * u + co * v, z = p.z + co * u + s * v;
            Vec3 l = DeckPhysics.local(o, new Vec3(x, 0, z));
            if (g == null ? Math.hypot(l.x, l.z) < r : g.distToFootprint(l.x, l.z) < 4) return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- /indc ship
    private static void commands(RegisterCommandsEvent e) {
        var ship = Commands.literal("ship");
        ship.then(Commands.literal("give").then(Commands.argument("type", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(OFFERS.stream().map(o -> o.cls.id), b)).executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            Offer o = offer(StringArgumentType.getString(c, "type"));
            if (o == null) return fail(c.getSource(), "Ships: " + String.join(", ", OFFERS.stream().map(q -> q.cls.id).toList()));
            Spot s = spot(p.serverLevel(), p.blockPosition(), o.cls);
            if (!s.why.isEmpty()) return fail(c.getSource(), s.why.replace("the harbor master", "you"));
            FleetShip n = deliver(p.serverLevel(), s, o.cls, p.getUUID(), "");
            if (n == null) return fail(c.getSource(), "She could not be placed.");
            c.getSource().sendSuccess(() -> Component.literal(o.name + " at " + n.getBlockX() + " " + n.getBlockY() + " " + n.getBlockZ()), true);
            return 1;
        })));
        ship.then(Commands.literal("aim").then(Commands.argument("yaw", FloatArgumentType.floatArg()).then(Commands.argument("pitch", FloatArgumentType.floatArg(-90, 90)).executes(c -> {
            FleetShip s = nearest(c.getSource());
            if (s == null) return fail(c.getSource(), "No big ship here.");
            s.trial(true, s.getYRot() + FloatArgumentType.getFloat(c, "yaw"), FloatArgumentType.getFloat(c, "pitch"));
            return 1;
        }))));
        ship.then(Commands.literal("doors").then(Commands.argument("steps", IntegerArgumentType.integer(0, 15)).executes(c -> {
            FleetShip s = nearest(c.getSource());
            if (s == null) return fail(c.getSource(), "No big ship here.");
            int v = IntegerArgumentType.getInteger(c, "steps");
            for (int i = 0; i < s.fleet().doors.size(); i++) s.setDoor(i, v);
            s.setLids(v == 0 ? 0 : -1L);
            return 1;
        })));
        ship.then(Commands.literal("board").executes(c -> {
            FleetShip s = nearest(c.getSource());
            return s != null && c.getSource().getPlayerOrException().startRiding(s) ? 1 : fail(c.getSource(), "No big ship here, or she is full.");
        }));
        ship.then(Commands.literal("hostile").then(Commands.argument("type", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(OFFERS.stream().map(o -> o.cls.id), b))
                .executes(c -> spawnHostile(c.getSource(), StringArgumentType.getString(c, "type"), 0))
                .then(Commands.argument("distance", IntegerArgumentType.integer(40, 1200))
                        .executes(c -> spawnHostile(c.getSource(), StringArgumentType.getString(c, "type"), IntegerArgumentType.getInteger(c, "distance"))))));
        // 043 stations: something to shoot at (supports all 15 modern warships up to 1200 blocks)
        for (boolean fights : new boolean[]{true, false}) ship.then(Commands.literal(fights ? "target" : "hulk").then(Commands.argument("distance", IntegerArgumentType.integer(40, 1200)).executes(c -> target(c.getSource(), IntegerArgumentType.getInteger(c, "distance"), "cor_c", fights))
                .then(Commands.argument("class", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(OFFERS.stream().map(o -> o.cls.id), b)).executes(c -> target(c.getSource(), IntegerArgumentType.getInteger(c, "distance"), StringArgumentType.getString(c, "class"), fights)))));
        ship.then(Commands.literal("drone").then(Commands.argument("distance", IntegerArgumentType.integer(30, 300)).executes(c -> {
            FleetShip s = nearest(c.getSource());
            if (s == null) return fail(c.getSource(), "No big ship here.");
            TargetDrone d = Naval.TARGET_DRONE.get().create(s.level());
            double a = (s.getYRot() + 50) * Math.PI / 180, r = IntegerArgumentType.getInteger(c, "distance");
            d.at(s); d.moveTo(s.getX() - Math.sin(a) * r, s.getY() + 45, s.getZ() + Math.cos(a) * r);
            return s.level().addFreshEntity(d) ? 1 : fail(c.getSource(), "No room.");
        })));
        ship.then(Commands.literal("missile").then(Commands.argument("distance", IntegerArgumentType.integer(40, 300)).executes(c -> {
            FleetShip s = nearest(c.getSource());
            if (s == null) return fail(c.getSource(), "No big ship here.");
            double a = (s.getYRot() - 60) * Math.PI / 180, r = IntegerArgumentType.getInteger(c, "distance");
            Vec3 at = new Vec3(s.getX() - Math.sin(a) * r, s.getY() + 14, s.getZ() + Math.cos(a) * r);
            return ShipMissiles.fire(s.level() instanceof ServerLevel l ? l : null, at, s.position().subtract(at).normalize(), ShipOps.RAIDER, null, null, s) != null ? 1 : fail(c.getSource(), "Too far: the world does not run there. Try a shorter distance.");
        })));
        ship.then(Commands.literal("supply").executes(c -> {
            FleetShip s = nearest(c.getSource());
            if (s == null) return fail(c.getSource(), "No big ship here.");
            s.ops.supply();
            c.getSource().sendSuccess(() -> Component.literal("Full crew, full magazines, hull repaired."), true);
            return 1;
        }));
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2)).then(ship));
    }
    private static int spawnHostile(CommandSourceStack src, String type, int dist) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        Offer o = offer(type);
        if (o == null) return fail(src, "Ships: " + String.join(", ", OFFERS.stream().map(q -> q.cls.id).toList()));
        ServerLevel lv = p.serverLevel();
        if (dist > 0) {
            FleetShip ref = nearest(src);
            if (ref != null) {
                WarShip t = ref.ops.place(o.cls, ShipOps.RAIDER, dist, Math.max(40, dist - 80));
                if (t == null) return fail(src, "No open water at that distance, or the world does not run there.");
                if (t instanceof FleetShip fs) fs.ops.supply();
                src.sendSuccess(() -> Component.literal("Hostile " + o.name + " at " + t.getBlockX() + " " + t.getBlockY() + " " + t.getBlockZ() + " (" + (int) t.distanceTo(ref) + " blocks away)."), true);
                return 1;
            }
        }
        Spot s = spot(lv, p.blockPosition(), o.cls);
        if (!s.why.isEmpty()) return fail(src, s.why.replace("the harbor master", "you"));
        WarShip ship = o.cls.fleet != null ? Naval.FLEET_SHIP.get().create(lv) : Naval.WARSHIP.get().create(lv);
        if (ship == null) return fail(src, "She could not be placed.");
        ship.init(o.cls, ShipOps.RAIDER);
        ship.setMissiles(Math.max(4, ShipMissiles.tubes(o.cls)));
        ship.moveTo(s.x, s.y - o.cls.draft, s.z, s.yaw, 0);
        ship.setHome(ship.position(), s.yaw);
        if (!lv.addFreshEntity(ship)) return fail(src, "She could not be placed.");
        if (ship instanceof FleetShip fs) fs.ops.supply();
        src.sendSuccess(() -> Component.literal("Hostile " + o.name + " spawned at " + ship.getBlockX() + " " + ship.getBlockY() + " " + ship.getBlockZ()), true);
        return 1;
    }
    private static int target(CommandSourceStack c, int dist, String cls, boolean fights) {
        FleetShip s = nearest(c);
        if (s == null) return fail(c, "No big ship here.");
        Offer o = offer(cls);
        WarClass w = o != null ? o.cls : WarClass.byId(cls);
        if (w.player()) w = WarClass.COR_C;
        WarShip t = s.ops.place(w, fights ? ShipOps.RAIDER : ShipOps.TARGET, dist, Math.max(30, dist - 80));
        if (t == null) return fail(c, "No open water at that distance, or the world does not run there. Try a shorter distance.");
        if (fights && t instanceof FleetShip fs) fs.ops.supply();
        c.sendSuccess(() -> Component.literal((fights ? "Hostile " : "Harmless ") + t.cls().id + " " + (int) t.distanceTo(s) + " blocks away."), true);
        return 1;
    }
    private static int fail(CommandSourceStack s, String m) { s.sendFailure(Component.literal(m)); return 0; }
    private static FleetShip nearest(CommandSourceStack s) {
        List<FleetShip> l = new ArrayList<>(s.getLevel().getEntitiesOfClass(FleetShip.class, new AABB(BlockPos.containing(s.getPosition())).inflate(300)));
        l.sort(java.util.Comparator.comparingDouble(x -> x.distanceToSqr(s.getPosition())));
        return l.isEmpty() ? null : l.get(0);
    }
}
