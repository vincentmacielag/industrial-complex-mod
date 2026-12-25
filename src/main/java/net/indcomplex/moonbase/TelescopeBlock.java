/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.moonbase;

import net.indcomplex.space.SpaceData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.network.PacketDistributor;

/** A space telescope on its stand: right-click for what it sees. On the moon there is no weather and no daylight haze. */
public class TelescopeBlock extends Block {
    private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 16, 15);
    private static final String[] PHASES = {"full", "waning gibbous", "last quarter", "waning crescent", "new", "waxing crescent", "first quarter", "waxing gibbous"};

    public TelescopeBlock(Properties p) { super(p); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }

    /** the report, or one line saying why there is nothing to see */
    static java.util.List<String> report(ServerLevel lv, BlockPos pos) {
        boolean moon = lv.dimension() == Moonbase.MOON;
        if (!moon) {
            if (!lv.canSeeSky(pos.above())) return java.util.List.of("It needs open sky above it.");
            if (lv.isRaining()) return java.util.List.of("Cloud. Wait for the weather to clear.");
            if (lv.isDay()) return java.util.List.of("Too bright. Look again after dark.");
        }
        java.util.List<String> out = new java.util.ArrayList<>();
        out.add(moon ? "Home hangs fixed in the black sky." : "The moon is " + PHASES[lv.getMoonPhase()] + ".");
        long flying = SpaceData.get(lv.getServer()).flights.values().stream().filter(f -> f.active()).count();
        out.add(flying == 0 ? "No rockets in flight tonight." : flying + " rocket flight(s) being tracked.");
        int sites = 0;
        CompoundTag bases = BaseData.get(lv.getServer()).bases();
        for (String k : bases.getAllKeys()) if (bases.getCompound(k).contains("y")) sites++;
        out.add(sites == 0 ? "No lights on the moon yet." : sites + " lit base(s) on the moon.");
        String[] sky = {"A ringed planet, the gap in the rings clear.", "A banded giant with four moons in a row.", "A red planet with a white polar cap.",
                "A blue-green disc, very faint and very far.", "A spiral galaxy, two arms resolved.", "A star nursery glowing pink and teal."};
        out.add(sky[(int) Math.floorMod(lv.getDayTime() / 24000 + pos.asLong(), (long) sky.length)]);
        return out;
    }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel lv && player instanceof ServerPlayer p) {
            if (!Moonbase.on()) { p.sendSystemMessage(Component.literal(Moonbase.OFF)); return InteractionResult.CONSUME; }
            ListTag lines = new ListTag();
            for (String t : report(lv, pos)) { CompoundTag c = new CompoundTag(); c.putString("t", t); lines.add(c); }
            CompoundTag v = new CompoundTag();
            v.putString("title", "Space telescope");
            v.put("lines", lines);
            PacketDistributor.sendToPlayer(p, new BaseNet.View(pos, v));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
