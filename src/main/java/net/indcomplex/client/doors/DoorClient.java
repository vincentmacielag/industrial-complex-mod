/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.doors;

import net.indcomplex.IndComplex;
import net.indcomplex.doors.Door;
import net.indcomplex.doors.DoorNet;
import net.indcomplex.doors.DoorPanelBlock;
import net.indcomplex.doors.GarageDoors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.resources.model.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Client side of the garage doors: the curtain model, the smooth roll while a door moves, the keypad and the remote in a car. */
public final class DoorClient {
    private DoorClient() {}

    /** One door in motion (0 closed, 1 open). Lives until the blocks have caught up. */
    static final class Run {
        final float from, to; final long start, nanos; final BlockPos origin, far; final int lift;
        Run(DoorNet.Anim a, BlockPos far) {
            from = a.from(); to = a.to(); start = System.nanoTime(); nanos = Math.max(1, a.ticks()) * 50_000_000L;
            origin = a.origin(); this.far = far; lift = Math.round(a.to() * 4);
        }
        float t() { return Math.min(1f, (System.nanoTime() - start) / (float) nanos); }
        float value() { return from + (to - from) * t(); }
        boolean overdue() { return System.nanoTime() - start > nanos * 3 + 1_000_000_000L; }
    }
    static final Map<BlockPos, Run> RUNS = new ConcurrentHashMap<>();   // every cell of a moving door

    private static void start(DoorNet.Anim a) {
        Direction r = Door.right(Direction.from2DDataValue(a.facing()));
        Run run = new Run(a, a.origin().relative(r, a.w() - 1).above(a.h() - 1));
        for (int c = 0; c < a.w(); c++) for (int y = 0; y < a.h(); y++) RUNS.put(a.origin().relative(r, c).above(y), run);
    }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Mod {
        @SubscribeEvent public static void setup(FMLClientSetupEvent e) {
            DoorNet.clientAnim = DoorClient::start;
            DoorNet.clientKeypad = k -> Minecraft.getInstance().setScreen(new KeypadScreen(k));
        }

        @SubscribeEvent public static void bake(ModelEvent.ModifyBakingResult e) {
            for (var entry : GarageDoors.PANELS.entrySet()) {
                String style = entry.getKey();
                java.util.function.Function<String, net.minecraft.client.renderer.texture.TextureAtlasSprite> tex =
                        n -> e.getTextureGetter().apply(new Material(InventoryMenu.BLOCK_ATLAS, net.indcomplex.core.Reg.id("block/garage_door_" + n)));
                var sprites = new DoorModel.Sprites(tex.apply(style), tex.apply(style + "_back"), tex.apply(style + "_roll"),
                        tex.apply("track"), tex.apply("seal"), style.equals("glass") ? tex.apply("glass_kick") : tex.apply(style));
                for (BlockState s : entry.getValue().get().getStateDefinition().getPossibleStates()) {
                    var key = BlockModelShaper.stateToModelLocation(s);
                    var old = e.getModels().get(key);
                    if (old != null) e.getModels().put(key, new DoorModel(old, sprites));
                }
            }
        }
    }

    @EventBusSubscriber(modid = IndComplex.MODID, value = Dist.CLIENT)
    public static final class Game {
        @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
            Minecraft mc = Minecraft.getInstance();
            if (RUNS.isEmpty()) return;
            if (mc.level == null) { RUNS.clear(); return; }
            var done = new java.util.HashSet<Run>();
            var seen = new java.util.HashSet<Run>();
            for (Run r : RUNS.values()) {
                if (!seen.add(r)) continue;
                BlockState s = mc.level.getBlockState(r.origin);
                boolean caughtUp = !(s.getBlock() instanceof DoorPanelBlock) || s.getValue(DoorPanelBlock.LIFT) == r.lift;
                if (r.t() >= 1f && caughtUp || r.overdue()) done.add(r);
                mc.levelRenderer.setBlocksDirty(Math.min(r.origin.getX(), r.far.getX()), r.origin.getY(), Math.min(r.origin.getZ(), r.far.getZ()),
                        Math.max(r.origin.getX(), r.far.getX()), r.far.getY(), Math.max(r.origin.getZ(), r.far.getZ()));
            }
            if (!done.isEmpty()) RUNS.values().removeIf(done::contains);
        }

        /** In a car the use key belongs to the vehicle: send the remote press ourselves. */
        @SubscribeEvent(priority = EventPriority.HIGH) public static void use(InputEvent.InteractionKeyMappingTriggered e) {
            Minecraft mc = Minecraft.getInstance();
            if (!e.isUseItem() || mc.player == null || !mc.player.isPassenger()) return;
            if (!mc.player.getMainHandItem().is(GarageDoors.REMOTE.get()) && !mc.player.getOffhandItem().is(GarageDoors.REMOTE.get())) return;
            PacketDistributor.sendToServer(new DoorNet.Remote());
            e.setCanceled(true);
            e.setSwingHand(false);
        }
    }
}
