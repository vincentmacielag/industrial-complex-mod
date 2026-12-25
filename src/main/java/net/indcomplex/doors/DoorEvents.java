/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.doors;

import net.indcomplex.automation.AutomatonEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Hand use of doors, buttons and keypads (ahead of claim protection, which would swallow it), and robots letting themselves in. */
final class DoorEvents {
    private DoorEvents() {}

    static void init() {
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, false, PlayerInteractEvent.RightClickBlock.class, DoorEvents::use);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, false, PlayerInteractEvent.EntityInteract.class, e -> {
            if (e.getItemStack().is(GarageDoors.REMOTE.get())) {   // sitting in a car, the crosshair is often on the car itself
                if (e.getEntity() instanceof ServerPlayer sp) DoorControl.remote(sp);
                e.setCancellationResult(InteractionResult.SUCCESS);
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(DoorEvents::robot);
    }

    private static void use(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getLevel() instanceof ServerLevel lv) || !(e.getEntity() instanceof ServerPlayer p)) return;
        BlockPos pos = e.getPos();
        BlockState s = lv.getBlockState(pos);
        Block b = s.getBlock();
        boolean panel = b instanceof DoorPanelBlock, button = b instanceof DoorButtonBlock, keypad = b instanceof DoorKeypadBlock;
        if (!panel && !button && !keypad) return;
        if (e.getItemStack().is(GarageDoors.REMOTE.get())) return;                       // the remote works from its own use
        if (p.isSecondaryUseActive() && !e.getItemStack().isEmpty()) return;               // sneak + item: build against it
        if (e.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND) { e.setCanceled(true); return; }
        if (panel && e.getItemStack().getItem() instanceof BlockItem bi && bi.getBlock() == b) return;   // adding panels
        e.setCancellationResult(InteractionResult.SUCCESS);
        e.setCanceled(true);
        if (p.isSpectator()) return;
        Door d = panel ? Door.find(lv, pos) : DoorControl.near(lv, pos);
        if (d == null) { say(p, "No garage door within reach of this " + (keypad ? "keypad" : "button") + "."); return; }
        boolean may = DoorControl.mayUse(p, d);
        if (keypad) { keypad(lv, p, pos, d, may); return; }
        boolean opening = !DoorControl.isOpenOrOpening(lv, d);
        // whoever is inside can always get out; the button on the inner wall counts as inside
        boolean egress = opening && (panel ? DoorControl.insideOf(d, p) : d.side(pos.getX() + 0.5, pos.getZ() + 0.5) < -0.05);
        if (!may && !egress) { say(p, "This door is locked: it isn't yours."); return; }
        Component why = DoorControl.move(lv, d, opening);
        if (why != null) p.displayClientMessage(why, true);
    }

    private static void keypad(ServerLevel lv, ServerPlayer p, BlockPos pos, Door d, boolean may) {
        DoorData data = DoorData.get(lv);
        DoorData.Code c = data.codes.get(pos.asLong());
        if (c != null && !DoorControl.mayUse(lv, d, c.by(), false)) c = null;   // the lot changed hands: the old code is gone
        if (may) {
            if (c == null || p.isSecondaryUseActive()) { PacketDistributor.sendToPlayer(p, new DoorNet.Keypad(pos, true, c == null ? "" : c.code())); return; }
            Component why = DoorControl.toggle(lv, d);
            if (why != null) p.displayClientMessage(why, true);
            return;
        }
        if (c == null) { say(p, "The owner hasn't set a code on this keypad."); return; }
        PacketDistributor.sendToPlayer(p, new DoorNet.Keypad(pos, false, ""));
    }

    private static void say(ServerPlayer p, String text) { p.displayClientMessage(Component.literal(text), true); }

    /** An AGV or shop robot that is driving or stuck next to its owner's closed door opens it; it shuts again after 8 s. */
    private static void robot(EntityTickEvent.Post e) {
        if (!(e.getEntity() instanceof AutomatonEntity bot) || bot.tickCount % 10 != 0 || bot.owner == null || !(bot.level() instanceof ServerLevel lv)) return;
        int st = bot.state();
        if (st != AutomatonEntity.S_MOVE && st != AutomatonEntity.S_STUCK) return;
        BlockPos at = bot.blockPosition();
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-2, 0, -2), at.offset(2, 1, 2))) {
            BlockState s = lv.getBlockState(q);
            if (!(s.getBlock() instanceof DoorPanelBlock) || s.getValue(DoorPanelBlock.LIFT) != 0) continue;
            Door d = Door.find(lv, q);
            if (d == null || DoorData.get(lv).moving.containsKey(d.origin().asLong()) || !DoorControl.mayUse(lv, d, bot.owner, false)) continue;   // another door may still be its own
            DoorControl.move(lv, d, true);
            DoorData.Move m = DoorData.get(lv).moving.get(d.origin().asLong());
            if (m != null) m.closeAt = lv.getGameTime() + 24 + 160;
            return;
        }
    }
}
