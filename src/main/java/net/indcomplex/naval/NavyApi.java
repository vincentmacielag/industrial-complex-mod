/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.indcomplex.airdef.AirTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;

import java.util.List;
import java.util.UUID;

public final class NavyApi {
    private NavyApi() {}
    public static final String NOT_YET = "This is not possible here yet.";

    public interface Hunt {
        default boolean hunted(ServerPlayer player, String nation) { return false; }
        default void freighterHit(ServerPlayer player, NpcShip ship) {}
        default void freighterSunk(ServerPlayer player, NpcShip ship) {}
        default boolean jobTarget(ServerPlayer player, ShipBase ship) { return false; }
    }
    public interface Base {
        default String strikeWhy(ServerLevel level, UUID shooter, String nation, int x, int z) { return NOT_YET; }
        default boolean strikeHit(ServerLevel level, BlockPos pos, UUID shooter, String nation) { return false; }
        default void strikeWarn(ServerLevel level, int x, int z, UUID shooter, String nation, int ticks) {}
        default boolean feud(MinecraftServer server, UUID a, UUID b) { return false; }
        default List<AirTypes.Contact> contacts(WarShip ship) { return List.of(); }
    }
    public interface Rooms {
        default InteractionResult shipUse(WarShip ship, Player player, InteractionHand hand) { return InteractionResult.PASS; }
        default void onSink(WarShip ship) {}
    }
    public static Hunt hunt = new Hunt() {};
    public static Base base = new Base() {};
    public static Rooms rooms = new Rooms() {};

    // ---------------------------------------------------------------- navy-hunt
    /** Does this nation's navy hunt this player right now? */
    public static boolean hunted(ServerPlayer player, String nation) { return hunt.hunted(player, nation); }
    /** A player's weapon hit a container ship. Only NpcShip calls it, once per hit, before the damage. */
    public static void freighterHit(ServerPlayer player, NpcShip ship) { hunt.freighterHit(player, ship); }
    /** A player sank a container ship. Only NpcShip calls it, once per ship. */
    public static void freighterSunk(ServerPlayer player, NpcShip ship) { hunt.freighterSunk(player, ship); }
    public static boolean jobTarget(ServerPlayer player, ShipBase ship) { return hunt.jobTarget(player, ship); }

    // ---------------------------------------------------------------- navy-base
    public static String strikeWhy(ServerLevel level, UUID shooter, String nation, int x, int z) { return base.strikeWhy(level, shooter, nation, x, z); }
    public static boolean strikeHit(ServerLevel level, BlockPos pos, UUID shooter, String nation) { return base.strikeHit(level, pos, shooter, nation); }
    /** A cruise missile is on its way to the claimed land at x / z and lands in this many ticks: warn the people there. Called once, at launch. */
    public static void strikeWarn(ServerLevel level, int x, int z, UUID shooter, String nation, int ticks) { base.strikeWarn(level, x, z, shooter, nation, ticks); }
    /** Does a declared hostility run between these two players now? Same answer both ways round. */
    public static boolean feud(MinecraftServer server, UUID a, UUID b) { return base.feud(server, a, b) || base.feud(server, b, a); }
    /** What this ship sees, own radar and linked shore radars together: a new list, in the form the air defense screen draws. */
    public static List<AirTypes.Contact> contacts(WarShip ship) { return base.contacts(ship); }

    // ---------------------------------------------------------------- navy-rooms
    /** A right-click on an owned frigate or destroyer, both game sides, before loading and boarding, from strangers too. PASS = not used, go on; else the click is used up. */
    public static InteractionResult shipUse(WarShip ship, Player player, InteractionHand hand) { return rooms.shipUse(ship, player, hand); }
    /** An owned warship (gunboats too) starts to sink: called once, before the people aboard leave their seats. */
    public static void onSink(WarShip ship) { rooms.onSink(ship); }
}
