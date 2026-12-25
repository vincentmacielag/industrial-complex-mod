/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.arsenal;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** Attachments fitted to one gun stack (data component "indcomplex:attach"). Empty string = nothing fitted. */
public record Attach(String optic, String muzzle, String under, boolean extMag, String camo) {
    public static final Attach NONE = new Attach("", "", "", false, "none");
    public static final List<String> OPTICS = List.of("red_dot_sight", "holo_sight", "scope_4x", "scope_8x");
    public static final List<String> MUZZLES = List.of("suppressor", "compensator");
    public static final List<String> UNDERS = List.of("vertical_grip", "laser_module");
    public static final List<String> CAMOS = List.of("none", "black", "tan", "woodland", "desert", "arctic", "carbon");

    public static final Codec<Attach> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("optic", "").forGetter(Attach::optic),
            Codec.STRING.optionalFieldOf("muzzle", "").forGetter(Attach::muzzle),
            Codec.STRING.optionalFieldOf("under", "").forGetter(Attach::under),
            Codec.BOOL.optionalFieldOf("ext_mag", false).forGetter(Attach::extMag),
            Codec.STRING.optionalFieldOf("camo", "none").forGetter(Attach::camo)).apply(i, Attach::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, Attach> STREAM = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, Attach::optic, ByteBufCodecs.STRING_UTF8, Attach::muzzle, ByteBufCodecs.STRING_UTF8, Attach::under,
            ByteBufCodecs.BOOL, Attach::extMag, ByteBufCodecs.STRING_UTF8, Attach::camo, Attach::new);

    public static Attach of(ItemStack s) {
        Attach a = s.get(Arsenal.ATTACH.get());
        return a == null ? NONE : a;
    }
    public boolean suppressed() { return muzzle.equals("suppressor"); }
    public Attach withOptic(String v) { return new Attach(v, muzzle, under, extMag, camo); }
    public Attach withMuzzle(String v) { return new Attach(optic, v, under, extMag, camo); }
    public Attach withUnder(String v) { return new Attach(optic, muzzle, v, extMag, camo); }
    public Attach withExt(boolean v) { return new Attach(optic, muzzle, under, v, camo); }
    public Attach withCamo(String v) { return new Attach(optic, muzzle, under, extMag, v); }
    public String key() { return optic + "|" + muzzle + "|" + under + "|" + extMag + "|" + camo; }
}
