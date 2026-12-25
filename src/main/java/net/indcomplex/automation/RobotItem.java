/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.automation;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Supplier;

/** Places an AGV or shop robot where you click. */
public class RobotItem extends Info.InfoItem {
    private final Supplier<? extends EntityType<? extends AutomatonEntity>> type;
    public RobotItem(String id, Supplier<? extends EntityType<? extends AutomatonEntity>> type, Properties p) { super(id, p.stacksTo(1)); this.type = type; }

    @Override public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        if (level.isClientSide) return InteractionResult.SUCCESS;
        BlockPos pos = ctx.getClickedPos();
        BlockState bs = level.getBlockState(pos);
        BlockPos at = bs.getCollisionShape(level, pos).isEmpty() ? pos : pos.relative(ctx.getClickedFace());
        if (!net.indcomplex.core.Hooks.canBuild.can(ctx.getPlayer(), at)) {
            ctx.getPlayer().displayClientMessage(Component.translatable("message.indcomplex.not_yours"), true);
            return InteractionResult.FAIL;
        }
        AutomatonEntity e = type.get().create(level);
        if (e == null) return InteractionResult.FAIL;
        double y = at.getY() + (level.getBlockState(at).getBlock() instanceof ChargingDockBlock ? 0.125 : 0);
        e.moveTo(at.getX() + .5, y, at.getZ() + .5, ctx.getHorizontalDirection().toYRot(), 0);
        e.owner = ctx.getPlayer().getUUID();
        e.ownerName = ctx.getPlayer().getGameProfile().getName();
        e.home = at.immutable();
        boolean fresh = !ctx.getItemInHand().has(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        e.restoreFrom(ctx.getItemInHand(), ctx.getPlayer());
        if (!level.noCollision(e)) {
            ctx.getPlayer().displayClientMessage(Component.literal("There is no room for the robot there."), true);
            return InteractionResult.FAIL;
        }
        e.finalizeSpawn((ServerLevel) level, level.getCurrentDifficultyAt(at), MobSpawnType.SPAWN_EGG, null);
        level.addFreshEntity(e);
        ctx.getItemInHand().shrink(1);
        if (net.indcomplex.shop.Crew.on() && e.maxMachines() > 0 && (fresh || e.autoAt != null) && ctx.getPlayer() instanceof net.minecraft.server.level.ServerPlayer sp)
            sp.displayClientMessage(Component.literal(net.indcomplex.shop.AutoAssign.run(sp, e)), false);
        return InteractionResult.CONSUME;
    }
}
