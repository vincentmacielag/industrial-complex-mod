/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.doors;

import net.indcomplex.property.Protection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/** A whole door in one item. Placed facing the player, centred on the clicked spot; checks the room first. */
public class DoorItem extends Item {
    public final String style;
    public final int w, h;
    public DoorItem(String style, int w, int h, Properties p) { super(p); this.style = style; this.w = w; this.h = h; }

    /** The cells a door would take: bottom middle at {@code base}. */
    public static List<BlockPos> cells(BlockPos base, Direction facing, int w, int h) {
        Direction r = Door.right(facing);
        List<BlockPos> out = new ArrayList<>(w * h);
        for (int row = 0; row < h; row++) for (int c = 0; c < w; c++) out.add(base.relative(r, c - (w - 1) / 2).above(row));
        return out;
    }

    /** null = it fits and was placed; otherwise why not. */
    public static Component place(ServerLevel lv, BlockPos base, Direction facing, String style, int w, int h, Player p) {
        BlockState s = GarageDoors.state(style, facing);
        List<BlockPos> cells = cells(base, facing, w, h);
        for (BlockPos c : cells) {
            if (!lv.isInWorldBounds(c) || !lv.getBlockState(c).canBeReplaced()) return Component.literal("Not enough room: this door needs a free space " + w + " wide and " + h + " high.");
            if (p != null && (!Protection.canBuild(p, c) || !lv.mayInteract(p, c))) return Component.literal("You can't build there.");
        }
        Direction r = Door.right(facing);
        for (BlockPos c : cells) for (Direction d : new Direction[]{r, r.getOpposite(), Direction.UP, Direction.DOWN}) {
            BlockPos n = c.relative(d);
            if (!cells.contains(n) && Door.same(s, lv.getBlockState(n))) return Component.literal("Too close to another door of this kind: leave a frame block between them.");
        }
        DoorData data = DoorData.get(lv);
        for (BlockPos c : cells) {
            lv.setBlock(c, s, 3);
            if (p != null) data.setOwner(c, p.getUUID());
        }
        lv.playSound(null, base, SoundEvents.METAL_PLACE, SoundSource.BLOCKS, 1f, 0.7f);
        return null;
    }

    @Override public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        Player p = ctx.getPlayer();
        if (p == null) return InteractionResult.PASS;
        BlockPlaceContext pc = new BlockPlaceContext(ctx);
        BlockPos base = pc.getClickedPos();
        if (!(level instanceof ServerLevel lv)) return InteractionResult.SUCCESS;
        Component why = place(lv, base, ctx.getHorizontalDirection().getOpposite(), style, w, h, p);
        if (why != null) { p.displayClientMessage(why, true); return InteractionResult.FAIL; }
        if (!p.isCreative()) ctx.getItemInHand().shrink(1);
        return InteractionResult.CONSUME;
    }
}
