/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.tech;

import net.minecraft.server.level.ServerPlayer;

import java.util.function.BiConsumer;

public final class OfficeLinks {
    private OfficeLinks() {}
    public static volatile BiConsumer<ServerPlayer, String> open;

    public static boolean atComputer(ServerPlayer p) { return net.indcomplex.tech.office.OfficeNet.atSignedInComputer(p); }
}
