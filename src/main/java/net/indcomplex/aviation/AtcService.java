/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.aviation;

import net.indcomplex.core.Hooks;
import net.indcomplex.military.Gear;
import net.indcomplex.military.Mil;
import net.indcomplex.military.MilData;
import net.indcomplex.naval.NavalBases;
import net.indcomplex.naval.NavalHeli;
import net.indcomplex.naval.NavalWar;
import net.indcomplex.vehicles.Fighter;
import net.indcomplex.vehicles.Helicopter;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

public final class AtcService {
    private AtcService() {}

    public enum Kind { AIRPORT, MILBASE, NAVALBASE }
    public enum Phase { TAKEOFF, LANDING, RESTRICTED }

    public record Facility(String id, String name, String nation, BlockPos pos, Kind kind, String runway, String helipad, int radius) {}
    public record Clearance(String facilityId, String facilityName, String nation, String assignment, int squawk, Phase phase, boolean priority, long issuedTick, long expiresTick) {
        public boolean active(long now) { return now <= expiresTick; }
    }
    public record ClearanceResult(boolean cleared, boolean hostileWarning, String message, Clearance clearance) {}

    private static final class FlightState {
        boolean airborne;
        String lastFacility = "";
        long lastRadioTick = Long.MIN_VALUE;
    }

    private static final Map<UUID, FlightState> TRACK = new HashMap<>();
    private static final Map<UUID, Clearance> ACTIVE = new HashMap<>();

    public static void init() {
        NeoForge.EVENT_BUS.addListener(AtcService::onTick);
        NeoForge.EVENT_BUS.addListener(AtcService::commands);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> { TRACK.clear(); ACTIVE.clear(); });
    }

    /** True if the entity is any flyable player aircraft (jet, stealth jet, civil plane, helicopter, shipboard heli). */
    public static boolean isAircraft(Entity e) {
        if (e == null) return false;
        return e instanceof Fighter || e instanceof CivilPlane || e instanceof Helicopter || e instanceof NavalHeli || Gear.isAircraft(e);
    }

    /** True if the aircraft uses helipads rather than fixed-wing runways. */
    public static boolean isRotorcraft(Entity e) {
        if (e == null) return false;
        if (e instanceof Helicopter || e instanceof NavalHeli) return true;
        String path = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
        return path.contains("heli");
    }

    /** Active ATC clearance for a player, or null if expired / none. */
    public static Clearance activeClearance(ServerPlayer player) {
        Clearance c = ACTIVE.get(player.getUUID());
        if (c == null) return null;
        if (!c.active(player.serverLevel().getGameTime())) { ACTIVE.remove(player.getUUID()); return null; }
        return c;
    }

    /** True if the player currently holds runway or helipad priority at the given facility. */
    public static boolean hasPriority(ServerPlayer player, String facilityId) {
        Clearance c = activeClearance(player);
        return c != null && c.priority() && (facilityId == null || facilityId.equals(c.facilityId()));
    }

    /** Collects all known ATC-controlled facilities (airports, military airbases, naval bases). */
    public static List<Facility> allFacilities(ServerLevel ow) {
        List<Facility> out = new ArrayList<>();
        // 1) Civilian airports & airstrips
        for (Ap a : Airports.all()) {
            if (a.isPark()) continue;
            String rwy = (a.o == 0 || a.o == 2) ? "Runway 09" : "Runway 18";
            out.add(new Facility("air:" + a.id, a.name, a.nation, new BlockPos(a.cx(), a.g(), a.cz()), Kind.AIRPORT, rwy, "Helipad 1", a.intl() ? 320 : 240));
        }
        // 2) Country military airbases
        for (MilData.Site s : MilData.get(ow).sites) {
            if (!"base".equals(s.kind)) continue;
            out.add(new Facility("mil:" + s.id, titleNation(s.nation) + " Air Base", s.nation, s.center, Kind.MILBASE, "Runway 09", "Helipad 1", 340));
        }
        // 3) Faction naval bases & patrol stations
        for (NavalBases.Site nb : NavalBases.allSites(ow)) {
            out.add(new Facility("nav:" + nb.id(), nb.name(), nb.nation(), nb.origin(), Kind.NAVALBASE, "Helipad 1", "Helipad 1", nb.tier() == NavalBases.Tier.LARGE ? 280 : 210));
        }
        return out;
    }

    /** Nearest ATC facility within maxRange blocks of pos, or null. */
    public static Facility nearestFacility(ServerLevel ow, BlockPos pos, int maxRange) {
        Facility best = null;
        double bd = (double) maxRange * maxRange;
        for (Facility f : allFacilities(ow)) {
            double dx = f.pos().getX() - pos.getX(), dz = f.pos().getZ() - pos.getZ();
            double d2 = dx * dx + dz * dz;
            if (d2 <= bd) { bd = d2; best = f; }
        }
        return best;
    }

    /** Whether airspace at this facility is hostile or restricted for this player. */
    public static boolean isAirspaceHostile(ServerPlayer player, Facility f) {
        if (f == null || f.nation() == null || f.nation().isEmpty()) return false;
        if (Mil.hostile(player, f.nation())) return true;
        if (NavalWar.hostileTo(player, f.nation(), player.serverLevel().getGameTime())) return true;
        if (f.kind() == Kind.MILBASE || f.kind() == Kind.NAVALBASE) {
            return Hooks.standing.get(player, f.nation()) <= -20;
        }
        return false;
    }

    /**
     * Issues a live ATC radio clearance or hostile airspace warning for {@code player}.
     * {@code forcedPhase} may be {@code "TAKEOFF"}, {@code "LANDING"}, or {@code null} (auto-detected from altitude/motion).
     */
    public static ClearanceResult requestClearance(ServerPlayer player, String forcedPhase) {
        return requestClearanceAt(player, null, forcedPhase);
    }

    public static ClearanceResult requestClearanceAt(ServerPlayer player, Facility explicit, String forcedPhase) {
        ServerLevel ow = player.server.overworld();
        Facility f = explicit != null ? explicit : nearestFacility(ow, player.blockPosition(), 650);
        if (f == null) {
            String msg = "[ATC - Center] No controlled airfield, military airbase, or naval base within 650 blocks. Maintain VFR.";
            player.sendSystemMessage(Component.literal(msg).withStyle(ChatFormatting.GRAY));
            return new ClearanceResult(false, false, msg, null);
        }
        long now = ow.getGameTime();
        Entity craft = player.getVehicle();
        boolean heli = f.kind() == Kind.NAVALBASE || isRotorcraft(craft);
        String assign = heli ? f.helipad() : f.runway();
        int squawk = squawkFor(player, f, now);

        if (isAirspaceHostile(player, f)) {
            String msg = "[ATC - " + f.name() + "] WARNING: Restricted hostile airspace! Clearance DENIED. Squawk 7700 and exit immediately or air defenses will engage!";
            Clearance c = new Clearance(f.id(), f.name(), f.nation(), assign, 7700, Phase.RESTRICTED, false, now, now + 600);
            ACTIVE.put(player.getUUID(), c);
            player.sendSystemMessage(Component.literal(msg).withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
            player.displayClientMessage(Component.literal("ATC WARNING: Hostile airspace at " + f.name() + " - turn away!").withStyle(ChatFormatting.RED), true);
            player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.PLAYERS, 0.9f, 0.55f);
            return new ClearanceResult(false, true, msg, c);
        }

        boolean takeoff;
        if ("TAKEOFF".equalsIgnoreCase(forcedPhase)) {
            takeoff = true;
        } else if ("LANDING".equalsIgnoreCase(forcedPhase)) {
            takeoff = false;
        } else {
            takeoff = isGrounded(ow, craft != null ? craft : player);
        }

        String wind = windReport(ow);
        String msg;
        Phase phase;
        if (takeoff) {
            phase = Phase.TAKEOFF;
            msg = "[ATC - " + f.name() + "] Cleared for takeoff " + assign + ", " + wind + ", squawk " + squawk + ". Priority granted.";
        } else {
            phase = Phase.LANDING;
            msg = "[ATC - " + f.name() + "] Cleared to land " + assign + ", follow approach lights, " + wind + ", squawk " + squawk + ". Priority granted.";
        }
        Clearance c = new Clearance(f.id(), f.name(), f.nation(), assign, squawk, phase, true, now, now + 2400);
        ACTIVE.put(player.getUUID(), c);
        player.sendSystemMessage(Component.literal(msg).withStyle(ChatFormatting.AQUA));
        player.displayClientMessage(Component.literal("ATC: " + (takeoff ? "Cleared takeoff " : "Cleared to land ") + assign + " | Squawk " + squawk).withStyle(ChatFormatting.GREEN), true);
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS, 0.7f, 1.35f);
        return new ClearanceResult(true, false, msg, c);
    }

    private static void onTick(ServerTickEvent.Post ev) {
        MinecraftServer sv = ev.getServer();
        if (sv.getTickCount() % 10 != 4) return;
        ServerLevel ow = sv.overworld();
        long now = ow.getGameTime();
        for (ServerPlayer p : sv.getPlayerList().getPlayers()) {
            if (p.level().dimension() != Level.OVERWORLD) continue;
            Entity v = p.getVehicle();
            if (!isAircraft(v)) {
                TRACK.remove(p.getUUID());
                continue;
            }
            FlightState st = TRACK.computeIfAbsent(p.getUUID(), k -> new FlightState());
            boolean air = !isGrounded(ow, v);
            Facility near = nearestFacility(ow, p.blockPosition(), 340);

            if (near != null) {
                double dist = Math.hypot(near.pos().getX() - p.getX(), near.pos().getZ() - p.getZ());
                boolean cooldownOk = now - st.lastRadioTick >= 240;
                // 1) Takeoff detection: was on ground and just lifted off (or rolling at speed on runway/pad)
                boolean liftingOff = !st.airborne && air && dist <= near.radius();
                // 2) Landing approach detection: airborne entering a new facility's traffic pattern
                boolean approaching = air && dist <= near.radius() && !near.id().equals(st.lastFacility);
                // 3) Hostile airspace warning on entry even before takeoff/landing
                boolean hostileEntry = isAirspaceHostile(p, near) && (!near.id().equals(st.lastFacility) || now - st.lastRadioTick >= 400);

                if (hostileEntry) {
                    st.lastFacility = near.id();
                    st.lastRadioTick = now;
                    requestClearanceAt(p, near, "LANDING");
                } else if (liftingOff && cooldownOk) {
                    st.lastFacility = near.id();
                    st.lastRadioTick = now;
                    requestClearanceAt(p, near, "TAKEOFF");
                } else if (approaching && cooldownOk) {
                    st.lastFacility = near.id();
                    st.lastRadioTick = now;
                    requestClearanceAt(p, near, "LANDING");
                }
            } else if (!st.lastFacility.isEmpty()) {
                st.lastFacility = "";
            }
            st.airborne = air;
        }
    }

    private static boolean isGrounded(ServerLevel lv, Entity e) {
        if (e.onGround()) return true;
        int g = lv.getHeight(Heightmap.Types.MOTION_BLOCKING, e.getBlockX(), e.getBlockZ());
        return e.getY() - g < 3.5;
    }

    private static String windReport(ServerLevel lv) {
        if (lv.isThundering()) return "wind 240 at 22 kt gusts";
        if (lv.isRaining()) return "wind 210 at 12 kt";
        return "wind calm";
    }

    private static int squawkFor(ServerPlayer p, Facility f, long now) {
        int h = Math.abs((p.getUUID().hashCode() * 31) ^ f.id().hashCode() ^ (int) (now / 600));
        int d1 = 4 + (h % 3);          // 4..6 (avoids 7500/7600/7700 emergency codes)
        int d2 = (h / 7) % 8;
        int d3 = (h / 59) % 8;
        int d4 = (h / 467) % 8;
        return d1 * 1000 + d2 * 100 + d3 * 10 + d4;
    }

    private static String titleNation(String n) {
        if (n == null || n.isEmpty()) return "Regional";
        String[] parts = n.split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ /atc commands
    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("atc")
                .then(Commands.literal("request").executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    requestClearance(sp, null);
                    return 1;
                }))
                .then(Commands.literal("takeoff").executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    requestClearance(sp, "TAKEOFF");
                    return 1;
                }))
                .then(Commands.literal("land").executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    requestClearance(sp, "LANDING");
                    return 1;
                }))
                .then(Commands.literal("status").executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    Clearance cl = activeClearance(sp);
                    if (cl != null) {
                        sp.sendSystemMessage(Component.literal("[ATC Status] " + cl.facilityName() + " | " + cl.phase()
                                + " | " + cl.assignment() + " | Squawk " + cl.squawk()
                                + (cl.priority() ? " | PRIORITY" : " | DENIED")).withStyle(cl.priority() ? ChatFormatting.GREEN : ChatFormatting.RED));
                    } else {
                        Facility f = nearestFacility(sp.server.overworld(), sp.blockPosition(), 900);
                        sp.sendSystemMessage(Component.literal("[ATC Status] No active clearance. Nearest ATC: "
                                + (f == null ? "none within 900 blocks" : f.name() + " (" + Math.round(Math.hypot(f.pos().getX() - sp.getX(), f.pos().getZ() - sp.getZ())) + "m)")
                                + ". Use /atc request.").withStyle(ChatFormatting.YELLOW));
                    }
                    return 1;
                }))
        );
    }
}
