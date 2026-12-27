/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.shipyard;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.UUID;

public final class YardHook {
    private YardHook() {}

    public interface Fleet {
        /** Does the warship class with this id (ffg_w, ddg_w ...) exist, and can a player own one? */
        boolean exists(String id);
        /** Put one into the water for this player. False = nothing was spawned (then nobody pays). */
        boolean deliver(ServerLevel lv, BlockPos at, float yaw, String id, UUID owner);
    }

    public static volatile Fleet fleet;

    public static boolean can(String id) { Fleet f = fleet; return f != null && Warships.is(id) && f.exists(id); }

    /** Maps a shipyard warship or nuclear submarine id to its naval WarClass (null if unknown). */
    public static net.indcomplex.naval.WarClass warClass(String id) {
        if (id == null) return null;
        return switch (id) {
            case "ffg_w" -> net.indcomplex.naval.WarClass.FFG_W;
            case "ddg_w" -> net.indcomplex.naval.WarClass.DDG_W;
            case "cg_w" -> net.indcomplex.naval.WarClass.CG_W;
            case "lcs_w" -> net.indcomplex.naval.WarClass.LCS_W;
            case "fmb_us" -> net.indcomplex.naval.WarClass.FMB_US;
            case "ffg_n" -> net.indcomplex.naval.WarClass.FFG_N;
            case "cor_w" -> net.indcomplex.naval.WarClass.COR_W;
            case "cor_g" -> net.indcomplex.naval.WarClass.COR_G;
            case "fmb_w" -> net.indcomplex.naval.WarClass.FMB_W;
            case "cg_e" -> net.indcomplex.naval.WarClass.CG_E;
            case "ddg_c" -> net.indcomplex.naval.WarClass.DDG_C;
            case "ffg_c" -> net.indcomplex.naval.WarClass.FFG_C;
            case "cor_c" -> net.indcomplex.naval.WarClass.COR_C;
            case "fmb_c" -> net.indcomplex.naval.WarClass.FMB_C;
            case "cor_r" -> net.indcomplex.naval.WarClass.COR_R;
            case "sub_virginia" -> net.indcomplex.naval.WarClass.SUB_VIRGINIA;
            case "sub_seawolf" -> net.indcomplex.naval.WarClass.SUB_SEAWOLF;
            case "sub_columbia" -> net.indcomplex.naval.WarClass.SUB_COLUMBIA;
            case "sub_yasen" -> net.indcomplex.naval.WarClass.SUB_YASEN;
            case "sub_093b" -> net.indcomplex.naval.WarClass.SUB_093B;
            case "sub_borei" -> net.indcomplex.naval.WarClass.SUB_BOREI;
            default -> null;
        };
    }
}
