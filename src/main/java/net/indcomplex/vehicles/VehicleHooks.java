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
