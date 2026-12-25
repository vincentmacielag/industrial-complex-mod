/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.arsenal;

import net.indcomplex.defense.GunItem;
import net.indcomplex.defense.Defense;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Server side of the Gunsmith Bench: validates and applies an attachment change to the held gun. */
public final class Bench {
    private Bench() {}

    /** Returns the attachment item for an id, or null. */
    static Item item(String id) { var d = ArsItems.ATTACH.get(id); return d == null ? null : d.get(); }

    public static void apply(ServerPlayer p, int cat, String value) {
        ItemStack st = p.getMainHandItem();
        if (!(st.getItem() instanceof GunItem gi)) { p.displayClientMessage(Component.literal("Hold a gun to use the bench."), true); return; }
        Attach a = Attach.of(st);
        boolean free = p.getAbilities().instabuild;
        switch (cat) {
            case 0 -> {  // optic
                if (!net.indcomplex.client.arsenal.GunGeo.GEO.get(gi.gun.id).opticOk()) { p.displayClientMessage(Component.literal("This gun cannot take an optic."), true); return; }
                a = swap(p, a.optic(), value, Attach.OPTICS, free) ? a.withOptic(value) : a;
            }
            case 1 -> a = swap(p, a.muzzle(), value, Attach.MUZZLES, free) ? a.withMuzzle(value) : a;
            case 2 -> {
                if (!net.indcomplex.client.arsenal.GunGeo.GEO.get(gi.gun.id).underOk()) { p.displayClientMessage(Component.literal("No underbarrel rail on this gun."), true); return; }
                a = swap(p, a.under(), value, Attach.UNDERS, free) ? a.withUnder(value) : a;
            }
            case 3 -> {
                boolean want = value.equals("1");
                if (want == a.extMag()) return;
                if (want) {
                    if (!take(p, "extended_mag", free)) { p.displayClientMessage(Component.literal("Need an Extended Magazine item."), true); return; }
                } else give(p, "extended_mag", free);
                a = a.withExt(want);
                int cap = GunItem.capacity(st.copy());
                if (!want && GunItem.mag(st) > gi.gun.mag) st.set(Defense.MAG.get(), gi.gun.mag);
            }
            case 4 -> { if (Attach.CAMOS.contains(value)) a = a.withCamo(value); }
            default -> { return; }
        }
        st.set(Arsenal.ATTACH.get(), a);
        p.getInventory().setChanged();
    }

    private static boolean swap(ServerPlayer p, String old, String neu, java.util.List<String> allowed, boolean free) {
        if (old.equals(neu)) return false;
        if (!neu.isEmpty() && !allowed.contains(neu)) return false;
        if (!neu.isEmpty() && !take(p, neu, free)) { p.displayClientMessage(Component.literal("You need that attachment item in your inventory."), true); return false; }
        if (!old.isEmpty()) give(p, old, free);
        return true;
    }
    private static boolean take(ServerPlayer p, String id, boolean free) {
        if (free) return true;
        Item it = item(id);
        if (it == null) return false;
        for (ItemStack s : p.getInventory().items) if (s.is(it)) { s.shrink(1); return true; }
        return false;
    }
    private static void give(ServerPlayer p, String id, boolean free) {
        if (free) return;
        Item it = item(id);
        if (it != null) p.getInventory().placeItemBackInInventory(new ItemStack(it));
    }
}
