package net.indcomplex.garrison;

import net.minecraft.nbt.CompoundTag;
import java.util.UUID;

/** A hired guard or ammo runner: what the roster, the app and the respawn tickets need. */
public interface Staff {
    UUID ownerId();
    String rosterName();
    /** "guard" or "runner". */
    String kind();
    CompoundTag profile();
    /** One line for the roster. */
    String line();
    int wage();
    void dismiss();
    /** sitesec: the spot that says which site this person belongs to; null while not on the owner's land. */
    net.minecraft.core.BlockPos anchor();
}
