/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.indcomplex.IndComplex;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class PlayerThings {
    private final LongOpenHashSet cells = new LongOpenHashSet();
    private final List<Claim> claims = new ArrayList<>();
    private final List<String> found = new ArrayList<>();
    private final List<BlockPos> holds = new ArrayList<>();
    private boolean hung;

    /** Is there a lot or deed somebody owns in the box this was made for? */
    public boolean land() { return !claims.isEmpty(); }

    /** Is there a container, machine, frame or painting of a player in the box? */
    public boolean things() { return !cells.isEmpty(); }

    /** As {@link #things}, but containers that stand where {@code ours} has one of its own do not count. */
    public boolean thingsBut(java.util.Set<BlockPos> ours) { return hung || !ours.containsAll(holds); }

    /** The job's own plot may be worked on (land/PlotRoads lays the entrance on it). City lots number on their own and stay kept. */
    public void allow(int claimId) { claims.removeIf(c -> c.kind != Claim.Kind.LOT && c.id == claimId); }

    public boolean keeps(BlockPos p) {
        if (cells.contains(p.asLong())) return true;
        for (Claim c : claims) if (c.contains(p.getX(), p.getZ())) return true;
        return false;
    }

    public static boolean natural(BlockState s) {
        if (s.isAir() || s.canBeReplaced()) return true;   // water, lava, grass, ferns, vines, snow layers
        if (s.is(BlockTags.LEAVES)) return !s.hasProperty(BlockStateProperties.PERSISTENT) || !s.getValue(BlockStateProperties.PERSISTENT);
        if (s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.OVERWORLD_NATURAL_LOGS)
                || s.is(BlockTags.SNOW) || s.is(BlockTags.ICE) || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS)
                || s.is(Tags.Blocks.ORES) || s.is(Tags.Blocks.GRAVELS)) return true;
        return NATURAL.contains(s.getBlock());
    }
    private static final Set<Block> NATURAL = Set.of(Blocks.SANDSTONE, Blocks.RED_SANDSTONE, Blocks.CLAY, Blocks.CALCITE, Blocks.DRIPSTONE_BLOCK,
            Blocks.POINTED_DRIPSTONE, Blocks.SMOOTH_BASALT, Blocks.OBSIDIAN, Blocks.TERRACOTTA, Blocks.WHITE_TERRACOTTA, Blocks.ORANGE_TERRACOTTA,
            Blocks.YELLOW_TERRACOTTA, Blocks.BROWN_TERRACOTTA, Blocks.RED_TERRACOTTA, Blocks.LIGHT_GRAY_TERRACOTTA, Blocks.CACTUS, Blocks.SUGAR_CANE,
            Blocks.BAMBOO, Blocks.BAMBOO_SAPLING, Blocks.BROWN_MUSHROOM, Blocks.RED_MUSHROOM, Blocks.BROWN_MUSHROOM_BLOCK, Blocks.RED_MUSHROOM_BLOCK,
            Blocks.MUSHROOM_STEM, Blocks.MOSS_CARPET, Blocks.LILY_PAD, Blocks.KELP, Blocks.KELP_PLANT, Blocks.PUMPKIN, Blocks.MELON, Blocks.BEE_NEST,
            Blocks.COBWEB, Blocks.SWEET_BERRY_BUSH);

    public static PlayerThings find(ServerLevel lv, BoundingBox box) {
        PlayerThings k = new PlayerThings();
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++)
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
                var ch = lv.getChunkSource().getChunkNow(cx, cz);
                if (ch == null) continue;
                for (BlockEntity be : List.copyOf(ch.getBlockEntities().values())) {
                    BlockPos p = be.getBlockPos();
                    if (!box.isInside(p) || !players(lv, be)) continue;
                    k.cells.add(p.asLong()); k.cells.add(p.above().asLong()); k.cells.add(p.below().asLong());
                k.holds.add(p.immutable());
                    k.found.add(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()) + " at " + p.toShortString());
                }
            }
        for (HangingEntity h : lv.getEntitiesOfClass(HangingEntity.class, AABB.of(box))) {
            Direction back = h.getDirection().getOpposite();
            for (BlockPos p : BlockPos.betweenClosedStream(h.getBoundingBox().deflate(0.02)).map(BlockPos::immutable).toList()) { k.cells.add(p.asLong()); k.cells.add(p.relative(back).asLong()); }
            k.found.add(h.getType().toShortString() + " at " + h.blockPosition().toShortString());
            k.hung = true;
        }
        PropertyData d = PropertyData.get(lv.getServer().overworld());
        if (lv.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
            List<Claim> all = new ArrayList<>(d.lots.values()); all.addAll(d.deeds); all.addAll(d.exts);
            for (Claim c : all) if (c.owner != null && c.x1 >= box.minX() && c.x0 <= box.maxX() && c.z1 >= box.minZ() && c.z0 <= box.maxZ()) {
                k.claims.add(c);
                k.found.add("the land of " + c.ownerLabel() + " (" + c.x0 + " " + c.z0 + " to " + c.x1 + " " + c.z1 + ")");
            }
        }
        return k;
    }

    private static boolean players(ServerLevel lv, BlockEntity be) {
        if (be instanceof RandomizableContainerBlockEntity r && r.getLootTable() != null) return false;   // our own unopened loot
        if (be instanceof Container c && !c.isEmpty()) return true;
        IItemHandler h = lv.getCapability(Capabilities.ItemHandler.BLOCK, be.getBlockPos(), be.getBlockState(), be, null);
        if (h != null) for (int i = 0; i < h.getSlots(); i++) if (!h.getStackInSlot(i).isEmpty()) return true;
        CompoundTag t = be.saveWithoutMetadata(lv.registryAccess());
        return t.hasUUID("owner") || t.hasUUID("Owner");
    }

    void report() {
        for (int i = 0; i < Math.min(40, found.size()); i++) IndComplex.LOG.info("site build: kept {}", found.get(i));
        if (!found.isEmpty()) IndComplex.LOG.info("site build: {} player things kept in place", found.size());
    }
}
