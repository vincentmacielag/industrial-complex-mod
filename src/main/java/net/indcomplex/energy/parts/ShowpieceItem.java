/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.energy.parts;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** Places a whole showpiece (refuses if the footprint is not clear). The long side runs along the direction the player looks. */
public class ShowpieceItem extends BlockItem {
    public final PartData.Display display;
    public ShowpieceItem(Block block, PartData.Display d, Properties p) { super(block, p.stacksTo(1)); this.display = d; }

    @Override public InteractionResult place(BlockPlaceContext ctx) {
        Level level = ctx.getLevel(); BlockPos at = ctx.getClickedPos();
        if (!ctx.canPlace()) return InteractionResult.FAIL;
        boolean alongZ = ctx.getHorizontalDirection().getAxis() == net.minecraft.core.Direction.Axis.Z;
        int fx = ShowpieceBlock.fx(display, alongZ), fz = ShowpieceBlock.fz(display, alongZ);
        for (int x = 0; x < fx; x++) for (int z = 0; z < fz; z++) for (int y = 0; y < display.h(); y++) {
            BlockPos c = at.offset(x, y, z);
            if (y + at.getY() >= level.getMaxBuildHeight() || (!level.getBlockState(c).canBeReplaced() && !(x == 0 && y == 0 && z == 0))) {
                if (ctx.getPlayer() != null && !level.isClientSide) ctx.getPlayer().displayClientMessage(Component.literal("Needs a clear space " + fx + " x " + fz + " blocks and " + display.h() + " high, starting here.").withStyle(ChatFormatting.YELLOW), true);
                return InteractionResult.FAIL;
            }
        }
        InteractionResult r = super.place(ctx);
        if (!r.consumesAction() || level.isClientSide) return r;
        if (level.getBlockEntity(at) instanceof ShowpieceBE be) be.setAlongZ(alongZ);
        BlockState fill = EnergyParts.FILLER.get().defaultBlockState();
        for (int x = 0; x < fx; x++) for (int z = 0; z < fz; z++) for (int y = 0; y < display.h(); y++) {
            if (x == 0 && y == 0 && z == 0) continue;
            BlockPos c = at.offset(x, y, z);
            level.setBlock(c, fill, 3);
            if (level.getBlockEntity(c) instanceof ShowpieceFillerBE f) f.setController(at);
        }
        return r;
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.literal("Real size: " + display.w() + " x " + display.d() + " x " + display.h() + " blocks").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Shows how big the real part is. Heavy: ship it by crate.").withStyle(ChatFormatting.DARK_GRAY));
    }
}
