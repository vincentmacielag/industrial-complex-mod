/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.power;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Control panel of a town substation. Right-click: status. Sneak + right-click: sabotage (about 4 seconds next to it, counts as a crime). */
public class SubstationPanelBlock extends Block {
    public SubstationPanelBlock(Properties p) { super(p); }
    private static final Map<UUID, long[]> SAB = new HashMap<>();   // player -> {start tick, panel pos}
    private static final int NEEDED = 80;

    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player pl, BlockHitResult h) {
        if (!(l instanceof ServerLevel sl) || !(pl instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        long mins = TownGrid.minutesLeft(sl, p);
        if (!sp.isShiftKeyDown()) {
            sp.displayClientMessage(Component.literal(mins > 0 ? "Town power is OUT. Repair crew arrives in about " + mins + " min."
                    : "Town power: ON. (Hold sneak + right-click here for 4 seconds to cut it. That is a crime.)"), true);
            return InteractionResult.CONSUME;
        }
        if (mins > 0) { sp.displayClientMessage(Component.literal("The power is already out."), true); return InteractionResult.CONSUME; }
        SAB.put(sp.getUUID(), new long[]{sl.getGameTime(), p.asLong()});
        sp.displayClientMessage(Component.literal("Sabotaging the substation... stay at the panel."), true);
        sl.scheduleTick(p, this, 10);
        return InteractionResult.CONSUME;
    }

    @Override protected void tick(BlockState s, ServerLevel l, BlockPos p, RandomSource r) {
        boolean again = false;
        for (var it = SAB.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (e.getValue()[1] != p.asLong()) continue;
            ServerPlayer pl = l.getServer().getPlayerList().getPlayer(e.getKey());
            long t = l.getGameTime() - e.getValue()[0];
            if (pl == null || !pl.isAlive() || pl.level() != l || pl.blockPosition().distSqr(p) > 16) { it.remove(); if (pl != null) pl.displayClientMessage(Component.literal("Sabotage interrupted."), true); continue; }
            if (t >= NEEDED) {
                it.remove();
                TownGrid.blackout(l, p, "the substation was sabotaged");
                try { net.indcomplex.security.Wanted.raise(pl, 2, 1); net.indcomplex.security.Alarms.raise(l, p, pl, 40); } catch (Throwable ex) { /* security module absent */ }
                try { net.indcomplex.core.Hooks.postNews.post(l, "crime", Component.literal("Substation sabotaged: blackout"), p); } catch (Throwable ex) { }
            } else {
                pl.displayClientMessage(Component.literal("Sabotaging... " + (t * 100 / NEEDED) + "%"), true);
                again = true;
            }
        }
        if (again) l.scheduleTick(p, this, 10);
    }

    @Override protected void onRemove(BlockState s, Level l, BlockPos p, BlockState n, boolean moved) {
        if (l instanceof ServerLevel sl && !n.is(this) && TownGrid.get(sl).at(p) != null) {
            TownGrid.blackout(sl, p, "the control panel was destroyed");
        }
        super.onRemove(s, l, p, n, moved);
    }
}
