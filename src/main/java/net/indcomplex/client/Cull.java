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
