/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.naval;

import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.naval.WarShip;

public final class VlsModel {
    private VlsModel() {}
    /** Called inside the ship drawing, right after the deck launchers (model pixels, already scaled by the class); deck = deck height in pixels. */
    static void render(WarShip s, RenderCtx r, float deck, float pt) {}
}
