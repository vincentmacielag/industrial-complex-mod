/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rides;

import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** What the bikes, the race car and the jet ski share. Fuel, health and damage stay with the item. */
public interface Ride {
    /** litres in a full tank */
    float tank();
    /** minutes of running on a full tank */
    float runMinutes();
    /** blocks per tick as the server sees it, smoothed: a driven ride moves by packets between ticks */
    double serverSpeed();
    /** the fastest it can ever go, whatever it is standing on */
    double topSpeed();

    static void stamp(VehicleBase v, ItemStack st, float hp) {
        CompoundTag t = new CompoundTag();
        t.putFloat("Health", hp);
        t.putFloat("Fuel", v.fuel());
        t.putInt("Dmg", v.dmg());
        st.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
    }

    /** the item still holds the stack at this point, so its fuel and damage go back into the vehicle */
    static void restore(VehicleBase v, Player p) {
        ItemStack st = p.getMainHandItem().is(v.vehicleItem()) ? p.getMainHandItem() : p.getOffhandItem();
        if (!st.is(v.vehicleItem())) return;
        CustomData cd = st.get(DataComponents.CUSTOM_DATA);
        if (cd == null) return;
        CompoundTag t = cd.copyTag();
        if (t.contains("Fuel")) v.setFuel(t.getFloat("Fuel"));
        if (t.contains("Dmg")) v.setDmg(t.getInt("Dmg"));
    }
}
