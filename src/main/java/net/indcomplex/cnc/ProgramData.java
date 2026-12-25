/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cnc;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Program stored on a program card. kind is "LATHE", "MILL" or "" (unknown). */
public record ProgramData(String kind, String name, String text) {
    public static final int MAX_TEXT = 65536;
    public static final Codec<ProgramData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("kind").forGetter(ProgramData::kind),
            Codec.STRING.fieldOf("name").forGetter(ProgramData::name),
            Codec.STRING.fieldOf("text").forGetter(ProgramData::text)).apply(i, ProgramData::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, ProgramData> STREAM = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(16), ProgramData::kind,
            ByteBufCodecs.stringUtf8(128), ProgramData::name,
            ByteBufCodecs.stringUtf8(MAX_TEXT), ProgramData::text,
            ProgramData::new);
}
