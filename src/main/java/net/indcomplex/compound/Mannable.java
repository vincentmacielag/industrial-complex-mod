package net.indcomplex.compound;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** SHARED API: a device a hired NPC can crew (manned guns, consoles). Do NOT edit in your copy. */
public interface Mannable {
    boolean wantsCrew();
    @Nullable Mob crew();
    /** The garrison calls this when a guard takes or leaves the post (null = leave). */
    void setCrew(@Nullable Mob m);
    /** Where the crew stands or sits. */
    Vec3 crewSpot();
}
