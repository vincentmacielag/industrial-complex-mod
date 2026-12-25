/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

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
