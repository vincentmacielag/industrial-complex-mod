/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cnc;

import net.indcomplex.gcode.LatheProfile;
import net.indcomplex.gcode.MillHeightfield;
import net.indcomplex.gcode.SimResult;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Locale;

/** A part cut on a desktop machine; keeps its 3D shape. Use on a block to put it on a display stand. */
public class MachinedPartItem extends Item {
    public MachinedPartItem(Properties p) { super(p); }

    @Override
    public Component getName(ItemStack s) {
        PartData d = s.get(Cnc.PART.get());
        if (d == null) return super.getName(s);
        return Component.literal(d.name + " (" + Cnc.materialName(d.material) + ")");
    }

    @Override
    public void appendHoverText(ItemStack s, TooltipContext c, List<Component> t, TooltipFlag f) {
        PartData d = s.get(Cnc.PART.get());
        if (d != null) {
            SimResult r = d.result();
            String dims = "";
            if (r instanceof LatheProfile lp) dims = String.format(Locale.ROOT, "Turned: %.1f mm long, up to \u00D8%.1f mm", lp.pieceLengthMm(), lp.stockDiameterMm);
            else if (r instanceof MillHeightfield h) dims = String.format(Locale.ROOT, "Milled: %.0f x %.0f x %.0f mm", h.sizeXMm, h.sizeYMm, h.sizeZMm);
            if (!dims.isEmpty()) t.add(Component.literal(dims).withStyle(ChatFormatting.GRAY));
            t.add(Component.literal("Right-click a block to put it on a display stand.").withStyle(ChatFormatting.DARK_GRAY));
        }
        t.add(Component.literal(Cnc.BANNER).withStyle(ChatFormatting.DARK_AQUA));
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        ItemStack stack = ctx.getItemInHand();
        if (stack.get(Cnc.PART.get()) == null) return InteractionResult.PASS;
        BlockPos pos = ctx.getClickedPos();
        BlockState clicked = level.getBlockState(pos);
        BlockPos at = clicked.canBeReplaced() ? pos : pos.relative(ctx.getClickedFace());
        if (ctx.getClickedFace() == Direction.DOWN && !clicked.canBeReplaced()) return InteractionResult.PASS;
        if (!level.getBlockState(at).canBeReplaced() || !Cnc.STAND.get().defaultBlockState().canSurvive(level, at)) return InteractionResult.FAIL;
        if (!level.isClientSide) {
            Player p = ctx.getPlayer();
            BlockState st = Cnc.STAND.get().defaultBlockState().setValue(DisplayStandBlock.FACING,
                    p != null ? p.getDirection().getOpposite() : Direction.SOUTH);
            level.setBlock(at, st, 3);
            if (level.getBlockEntity(at) instanceof DisplayStandBlockEntity be) be.setPiece(stack.copyWithCount(1));
            level.playSound(null, at, SoundEvents.METAL_PLACE, SoundSource.BLOCKS, 1f, 1.2f);
            if (p == null || !p.getAbilities().instabuild) stack.shrink(1);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
