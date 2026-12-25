/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.plants;

import net.indcomplex.automation.AutomatonEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

public class HumanoidRobotEntity extends AutomatonEntity {
    public HumanoidRobotEntity(EntityType<? extends PathfinderMob> t, Level l) { super(t, l); }
    @Override public int carrySlots() { return 9; }
    @Override public int maxMachines() { return 5; }
    @Override public int batteryMax() { return 4500; }
    @Override protected int workDelay() { return 6; }
    @Override public Item dropItem() { return Plants.HUMANOID_ITEM.get(); }
}
