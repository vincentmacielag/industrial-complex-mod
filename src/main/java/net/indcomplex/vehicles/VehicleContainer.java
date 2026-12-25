package net.indcomplex.vehicles;

import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;

/** Storage that closes when the vehicle goes away or you walk off. */
public class VehicleContainer extends SimpleContainer {
    private final VehicleBase owner;
    public VehicleContainer(VehicleBase owner, int size) { super(size); this.owner = owner; }
    @Override public boolean stillValid(Player p) { return !owner.isRemoved() && p.distanceToSqr(owner) < 64; }
    public int usedSlots() { int n = 0; for (int i = 0; i < getContainerSize(); i++) if (!getItem(i).isEmpty()) n++; return n; }
}
