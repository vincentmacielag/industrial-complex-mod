/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.vehicles;

import java.util.function.Consumer;

/** Bridges from common vehicle code to client-only code (set by the client setup; defaults do nothing on a server). */
public final class VehicleHooks {
    private VehicleHooks() {}
    /** read the local player's extra keys into the vehicle (client, controlling instance only) */
    public static Consumer<VehicleBase> localInput = v -> {};
    public static Consumer<VehicleBase> startEngine = v -> {};
    public static java.util.function.Predicate<VehicleBase> nearCameraTest = v -> false;
    public static boolean nearCamera(VehicleBase v) { return nearCameraTest.test(v); }
}
