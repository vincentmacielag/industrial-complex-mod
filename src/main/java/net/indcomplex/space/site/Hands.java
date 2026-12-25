/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.site;

import net.indcomplex.economy.Bank;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;

import java.util.function.BiConsumer;
import java.util.function.BiPredicate;

public final class Hands {
    public final MinecraftServer server;
    private final Container items;
    private final BiPredicate<Long, String> pay;

    final java.util.UUID payer;
    final String company;

    public Hands(MinecraftServer server, Container items, BiPredicate<Long, String> pay) { this(server, items, pay, null, ""); }
    Hands(MinecraftServer server, Container items, BiPredicate<Long, String> pay, java.util.UUID payer, String company) {
        this.payer = payer;
        this.company = company;
        this.server = server;
        this.items = items;
        this.pay = pay;
    }
    static Hands of(ServerPlayer p) { return new Hands(p.server, p.getInventory(), (amount, why) -> Bank.charge(p, amount, why), p.getUUID(), net.indcomplex.business.Business.payerOf(p)); }

    Container getInventory() { return items; }
    boolean charge(long amount, String why) { return pay.test(amount, why); }

    /** Set by the staff module: the player took something back at this mount. */
    public static volatile BiConsumer<MinecraftServer, BlockPos> stopped = (s, pos) -> {};
}
