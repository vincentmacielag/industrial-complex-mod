/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cars;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.indcomplex.security.FenceDeskBlock;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** A stolen car can be sold at a fence desk (the syndicate's back room): pays 40% of the list price. Right-click the desk with the stolen car parked next to it. */
public final class CarFence {
    private CarFence() {}
    public static final double RATE = 0.40;

    public static long value(CivilianCar c) { return Math.max(800, Math.round((c.kind.price > 0 ? c.kind.price : 22000) * RATE * Math.max(0.25, c.health() / c.maxHealth()))); }

    public static void onRightClick(PlayerInteractEvent.RightClickBlock e) {
        if (e.getLevel().isClientSide() || !(e.getEntity() instanceof ServerPlayer sp)) return;
        if (!(e.getLevel().getBlockState(e.getPos()).getBlock() instanceof FenceDeskBlock)) return;
        CivilianCar best = null;
        for (CivilianCar c : e.getLevel().getEntitiesOfClass(CivilianCar.class, new net.minecraft.world.phys.AABB(e.getPos()).inflate(14), x -> x.hot && !x.display()))
            if (best == null || c.distanceToSqr(sp) < best.distanceToSqr(sp)) best = c;
        if (best == null) return;       // normal fence desk behaviour (loot)
        if (!best.getPassengers().isEmpty() && !best.hasPassenger(sp)) return;
        long pay = value(best);
        net.minecraft.world.Containers.dropContents(e.getLevel(), best.blockPosition(), best.trunk);
        best.ejectPassengers();
        best.discard();
        long before = net.indcomplex.economy.Bank.balance(sp);
        Hooks.deposit.deposit(sp, pay, "Fence: stolen car");
        net.indcomplex.IndComplex.LOG.info("cars: fence bought {} for {} (balance {} -> {})", best.kind.id, pay, before, net.indcomplex.economy.Bank.balance(sp));
        e.getLevel().playSound(null, e.getPos(), ModSounds.CASH_REGISTER.get(), SoundSource.BLOCKS, 1f, 1f);
        sp.displayClientMessage(Component.literal("\"No papers, no problem.\" The fence pays $" + pay + " for the " + best.kind.label + "."), false);
        e.setCanceled(true);
    }
}
