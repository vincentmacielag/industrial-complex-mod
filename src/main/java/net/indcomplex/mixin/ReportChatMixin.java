/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.mixin;

import net.indcomplex.report.ChatLog;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Every system and action bar line to a player goes through this method; /bug keeps the last ones the mod sent. Changes nothing. */
@Mixin(ServerPlayer.class)
public abstract class ReportChatMixin {
    @Inject(method = "sendSystemMessage(Lnet/minecraft/network/chat/Component;Z)V", at = @At("HEAD"))
    private void indcomplex$keepForBugReport(Component message, boolean overlay, CallbackInfo ci) {
        ChatLog.record((ServerPlayer) (Object) this, message, overlay);
    }
}
