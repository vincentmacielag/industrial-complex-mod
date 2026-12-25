/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.minegear;

import net.indcomplex.armor.Armor;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Gear that runs on the same Power Cell as the exo suit: it takes charge from a cell in the player's inventory. */
public final class PowerUse {
    private PowerUse() {}

    /** Total charge in the player's cells. */
    public static int available(Player p) {
        int t = 0;
        for (ItemStack s : p.getInventory().items) if (s.is(Armor.POWER_CELL.get())) t += Armor.energy(s);
        return t;
    }

    /** Takes n charge from the fullest-first cells; false (nothing taken) if the player has less than n. */
    public static boolean drain(Player p, int n) {
        if (available(p) < n) return false;
        for (ItemStack s : p.getInventory().items) {
            if (n <= 0) break;
            if (!s.is(Armor.POWER_CELL.get())) continue;
            int e = Armor.energy(s), take = Math.min(e, n);
            if (take > 0) { Armor.setEnergy(s, e - take); n -= take; }
        }
        return true;
    }
}
