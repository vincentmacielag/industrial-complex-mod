/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.campus;

import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.Plans;
import net.minecraft.server.level.ServerLevel;

public final class Builds {
    private Builds() {}
    public static boolean exists(String pieceId) { return Catalogue.piece(pieceId) != null; }
    /** null when the id is not in the catalogue or there is nothing to build. Loads and reads no chunk. */
    public static Plans.Plan piece(ServerLevel lv, String pieceId, int tier, int style, int rot, int cx, int cz, int floorY) {
        Catalogue.Piece p = Catalogue.piece(pieceId);
        return p == null ? null : Plans.piece(lv, p, tier, style, rot, cx, cz, floorY);
    }
}
