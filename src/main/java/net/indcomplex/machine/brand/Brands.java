/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine.brand;

import com.mojang.serialization.Codec;
import net.indcomplex.core.Reg;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Machines;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class Brands {
    private Brands() {}

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> BRAND =
            Reg.COMPONENTS.registerComponentType("brand", b -> b.persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8));

    public static void init() { MoreParts.init(); }

    public static Brand of(ItemStack s) {
        String id = s.get(BRAND.get());
        return Brand.of(id);
    }

    /** A machine item stack with a brand (PLAIN = no component, stacks like the old item). */
    public static ItemStack stack(MachineType t, Brand b) {
        var it = Machines.MACHINE_ITEMS.get(t);
        if (it == null) return ItemStack.EMPTY;
        ItemStack s = new ItemStack(it.get());
        if (!b.plain()) s.set(BRAND.get(), b.id);
        return s;
    }

    /** Dealer price including the brand. */
    public static long price(MachineType t, Brand b) { return b.priceOf(t.price); }

    public static Component name(MachineType t, Brand b) {
        return Component.literal(b.plain() ? t.display : b.display + " " + t.display);
    }

    public static MachineType[] withNew(MachineType[] old) {
        java.util.List<MachineType> l = new java.util.ArrayList<>(java.util.Arrays.asList(old));
        boolean on = false;
        for (MachineType t : MachineType.values()) { if (on && t.kind.production()) l.add(t); /* SPECIAL types bring their own block */ if (t == MachineType.METAL_PRINTER) on = true; }
        return l.toArray(new MachineType[0]);
    }
}
