/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.mixin;

import net.indcomplex.vehicles.Fighter;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * 043 jets. Vanilla puts a ridden vehicle back when the moves handled within one server tick add up to more than 10 blocks. At burner speed that is
 * three moves, so one slow tick or a little network delay threw the jet back. A military jet may catch up 8 ticks at its own top speed; everything else keeps 10 blocks.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class JetMoveLimitMixin {
    @Shadow public ServerPlayer player;

    @ModifyConstant(method = "handleMoveVehicle", constant = @Constant(doubleValue = 100.0))
    private double indcomplex$jetLimit(double limit) {
        return player.getRootVehicle() instanceof Fighter f ? Math.max(limit, Math.pow(8 * f.maxSpeed(), 2)) : limit;
    }
}
