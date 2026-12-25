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

/** Humanoid shop robot: faster, carries more, tends up to three machines. */
public class ShopRobotEntity extends AutomatonEntity {
    public ShopRobotEntity(EntityType<? extends PathfinderMob> t, Level l) { super(t, l); }
    @Override public int carrySlots() { return 6; }
    @Override public int maxMachines() { return 3; }
    @Override public int batteryMax() { return 3000; }
    @Override protected int workDelay() { return 8; }
    @Override public Item dropItem() { return Automation.SHOP_ROBOT_ITEM.get(); }
}
