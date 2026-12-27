/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.arsenal;

import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;

final class GunSize {
    private GunSize() {}

    /** wide = width and height, len = length along the barrel; fp = first person, tp = third person and on the ground.
     *  hip = {x, y, z, yaw} of the grip in first person (null = the common hold). low = carried at the hip, also while aiming (aim = same four values). */
    record Size(float fpWide, float fpLen, float tpWide, float tpLen, float[] hip, boolean low, float[] aim) {}

    static final Size NORMAL = new Size(1, 1, 1, 1, null, false, null);
    static final Map<String, Size> SIZE = new HashMap<>();
    static {
        SIZE.put("minigun", new Size(2.10f, 1.30f, 1.70f, 1.40f, new float[]{0.24f, -0.36f, -0.55f, 13f}, true, new float[]{0.15f, -0.34f, -0.57f, 7f}));
        SIZE.put("light_machine_gun", new Size(1.18f, 1.15f, 1.18f, 1.15f, null, false, null));
        SIZE.put("anti_materiel_rifle", new Size(1.15f, 1.12f, 1.15f, 1.12f, null, false, null));
        SIZE.put("grenade_launcher", new Size(1.35f, 1.12f, 1.35f, 1.12f, null, false, null));
        SIZE.put("manpads", new Size(1.10f, 1.35f, 1.15f, 1.35f, new float[]{0.22f, -0.28f, -0.60f, 6f}, false, null));
    }

    static Size of(String id) { return SIZE.getOrDefault(id, NORMAL); }
    static boolean low(ItemStack s) { GunGeo.Geo g = GunClient.geoOf(s); return g != null && of(g.id()).low(); }

    /** Third person hold of a low gun (radians): grip arm down, grip arm in, body turned, other arm down, other arm in. The gun is turned back by the first
     *  two in {@link GunModels}, so it points where the player looks. */
    static final float[] LOW = {-0.60f, -0.30f, 0.50f, -1.00f, 0.78f};
}
