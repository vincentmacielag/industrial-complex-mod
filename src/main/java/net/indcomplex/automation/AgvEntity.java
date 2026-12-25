/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.automation;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** Low autonomous cart: hauls between containers, tends one machine, follows you, recharges at a dock. */
public class AgvEntity extends AutomatonEntity {
    public AgvEntity(EntityType<? extends PathfinderMob> t, Level l) { super(t, l); }
    @Override public int carrySlots() { return 3; }
    @Override public int maxMachines() { return 1; }
    @Override public int batteryMax() { return 1200; }
    @Override public Item dropItem() { return Automation.AGV_ITEM.get(); }
}
