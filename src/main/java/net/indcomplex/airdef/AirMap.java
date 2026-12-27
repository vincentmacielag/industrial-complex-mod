/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import net.indcomplex.map.MapLayers;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.function.Consumer;

public final class AirMap {
    private AirMap() {}
    private static final int[] COLOR = {0x4ADE80, 0xE5E7EB, 0xFACC15, 0xF87171, 0xEF4444};

    static void init() {
        MapLayers.layer(new MapLayers.Layer("airdef", "Air defense", MapLayers.Icon.DOT, 0xFF38BDF8, true));
        MapLayers.add("airdef", AirMap::marks);
    }

    private static void marks(ServerPlayer p, Consumer<MapLayers.Mark> out) {
        if (!AirDef.on()) return;
        for (String holder : AirDefServer.holders(p)) {
            List<AirTypes.View> units = AirDefServer.units(p.server, holder);
            for (AirTypes.View v : units) {
                BlockPos at = BlockPos.of(v.pos());
                int reach = reach(v);
                out.accept(MapLayers.Mark.at("u" + v.pos(), AirSpots.label(units, v), at.getX(), at.getZ()).color(v.unit().radar() ? 0x38BDF8 : 0xFB923C)
                        .text(word(v.state()) + (v.unit().radar() ? "" : ", " + v.rounds() + " of " + v.max() + " rounds, " + mode(v.mode())) + ".\n" + (v.unit().radar() ? "Sees " : "Fires up to ") + reach + " blocks. Work it from a control station.")
                        .route(ring(at.getX(), at.getZ(), reach, v.facing(), v.half())));
            }
            long now = p.server.overworld().getGameTime();
            for (AirTypes.Contact c : AirDefServer.contacts(p.server, holder)) {
                boolean old = now - c.seen() > 2 * AirDef.SWEEP_TICKS;
                out.accept(MapLayers.Mark.at("c" + c.entity(), c.name(), (int) c.x(), (int) c.z()).color(COLOR[c.side().ordinal()])
                        .icon(c.side() == AirTypes.Side.MISSILE ? MapLayers.Icon.WARNING : MapLayers.Icon.PLANE)
                        .text(side(c.side()) + ", height " + (int) c.y() + (old ? ". Last seen here, not on the radar now." : ". Seen by your radar.")));
            }
        }
    }

    public static int reach(AirTypes.View v) {
        return switch (v.unit()) {
            case DISH -> AirDef.DISH_RANGE; case ARRAY -> AirDef.ARRAY_RANGE; case STATION -> RadarStation.RANGE;
            case BATTERY -> AirDef.BATTERY_RANGE; case STOLB_RADAR -> AirDef.STOLB_RADAR_RANGE; case STOLB -> AirDef.STOLB_RANGE;
            case SAM -> v.radar() != 0 ? AirDef.SAM_LINKED_RANGE : AirDef.SAM_RANGE;
        };
    }
    /** A circle, or for a radar that looks one way its slice. yaw as the game counts it: 0 = south, 90 = west. */
    public static int[] ring(int x, int z, int r, float yaw) { return ring(x, z, r, yaw, Float.isNaN(yaw) ? Float.NaN : AirDef.ARRAY_HALF_SECTOR); }
    public static int[] ring(int x, int z, int r, float yaw, float half) {
        boolean all = Float.isNaN(half) || Float.isNaN(yaw);
        int n = 32, k = 0;
        int[] out = new int[all ? (n + 1) * 2 : (n + 3) * 2];
        if (!all) { out[k++] = x; out[k++] = z; }
        for (int i = 0; i <= n; i++) {
            double a = Math.toRadians(all ? i * 360.0 / n : yaw - half + i * 2.0 * half / n);
            out[k++] = x + (int) Math.round(-Math.sin(a) * r); out[k++] = z + (int) Math.round(Math.cos(a) * r);
        }
        if (!all) { out[k++] = x; out[k] = z; }
        return out;
    }
    public static String word(AirTypes.State s) {
        return switch (s) { case READY -> "Ready"; case NO_POWER -> "No power"; case NO_RADAR -> "No radar"; case EMPTY -> "Empty"; case RELOADING -> "Reloading"; case COOLING -> "Next round in a moment"; case OFF -> "Switched off"; case ASLEEP -> "Asleep (nobody near it)"; case NO_CREW -> "No radar operator"; };
    }
    public static String mode(AirTypes.Mode m) { return switch (m) { case HOLD -> "on Hold"; case ASK -> "asks first"; case AUTO -> "Automatic"; }; }
    public static String side(AirTypes.Side s) { return switch (s) { case FRIEND -> "Friend"; case CIVIL -> "Civil"; case OTHER -> "Not known"; case ENEMY -> "Enemy"; case MISSILE -> "Missile coming in"; }; }
}
