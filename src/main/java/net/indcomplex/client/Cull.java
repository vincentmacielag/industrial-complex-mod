/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client;

import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.entity.Entity;

public final class Cull {
    private Cull() {}
    public static boolean visible(Entity e, Frustum f, double camX, double camY, double camZ, double pad, double maxDist) {
        if (e.distanceToSqr(camX, camY, camZ) > maxDist * maxDist) return false;
        return f.isVisible(e.getBoundingBox().inflate(pad));
    }
}
