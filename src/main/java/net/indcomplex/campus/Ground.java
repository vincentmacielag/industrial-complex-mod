/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.campus;

import net.indcomplex.core.ChunkGate;
import net.indcomplex.factions.PlayerThings;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.*;

public final class Ground {
    private Ground() {}

    /** The blocks the crew itself lays: found at floor height they are its own work, not a player's. */
    static final Set<Block> OURS = Set.of(Blocks.GRAY_CONCRETE, Blocks.LIGHT_GRAY_CONCRETE, Blocks.WHITE_CONCRETE, Blocks.YELLOW_CONCRETE, Blocks.SMOOTH_STONE);
    /** The top layer the dock builder lays (shipyard/DockPlan): on a dock lot only these are taken up for a building's floor. */
    static final Set<Block> DECK = Set.of(Blocks.SMOOTH_STONE, Blocks.GRAY_CONCRETE, Blocks.LIGHT_GRAY_CONCRETE, Blocks.WHITE_CONCRETE, Blocks.YELLOW_CONCRETE, Blocks.BLACK_CONCRETE);
    private static final Set<Block> PLANTS = Set.of(Blocks.CACTUS, Blocks.SUGAR_CANE, Blocks.BAMBOO, Blocks.BAMBOO_SAPLING, Blocks.BROWN_MUSHROOM, Blocks.RED_MUSHROOM,
            Blocks.BROWN_MUSHROOM_BLOCK, Blocks.RED_MUSHROOM_BLOCK, Blocks.MUSHROOM_STEM, Blocks.MOSS_CARPET, Blocks.LILY_PAD, Blocks.KELP, Blocks.KELP_PLANT, Blocks.SWEET_BERRY_BUSH);

    public static boolean wildLeaves(BlockState s) {
        return s.is(BlockTags.LEAVES) && (!s.hasProperty(BlockStateProperties.PERSISTENT) || !s.getValue(BlockStateProperties.PERSISTENT));
    }
    /** Air, water, grass, flowers, snow, wild leaves and wild plants: gone without asking, at any height. */
    public static boolean soft(BlockState s) {
        if (s.hasBlockEntity()) return false;
        return s.isAir() || s.canBeReplaced() || wildLeaves(s) || PLANTS.contains(s.getBlock()) || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS) || s.is(BlockTags.SNOW);
    }
    /** Natural ground (stone, dirt, sand...). Logs are never ground: only the wild trees of the survey go.
     *  Bedrock too: on a superflat world it lies 3 blocks under the grass, inside the depth a survey reads. */
    public static boolean earth(BlockState s) {
        return !s.hasBlockEntity() && (PlayerThings.natural(s) || s.is(Blocks.BEDROCK)) && !s.is(BlockTags.LOGS) && !s.is(BlockTags.LEAVES);
    }

    /**
     * The wild tree a log belongs to, or empty when it is somebody's: joined logs that touch wild leaves and stay narrow (no wider than
     * 9 x 9 and 24 columns, which a wall of logs is not).
     */
    public static Set<BlockPos> tree(ServerLevel lv, BlockPos start) {
        Set<BlockPos> seen = new HashSet<>();
        Set<Long> cols = new HashSet<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        seen.add(start); todo.add(start);
        boolean leaves = false;
        while (!todo.isEmpty()) {
            BlockPos at = todo.poll();
            cols.add(BlockPos.asLong(at.getX(), 0, at.getZ()));
            if (seen.size() > 200 || cols.size() > 24 || Math.abs(at.getX() - start.getX()) > 8 || Math.abs(at.getZ() - start.getZ()) > 8) return Set.of();
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                BlockPos q = at.offset(dx, dy, dz);
                if (seen.contains(q) || !ChunkGate.has(lv, q)) continue;
                BlockState s = lv.getBlockState(q);
                if (wildLeaves(s)) leaves = true;
                else if (s.is(BlockTags.OVERWORLD_NATURAL_LOGS)) { seen.add(q.immutable()); todo.add(q.immutable()); }
            }
        }
        return leaves ? seen : Set.of();
    }

    public static int top(ServerLevel lv, int x, int z) { return lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1; }

    /** The world generator's solid ground at this column (no chunk is read). */
    public static int gen(ServerLevel lv, int x, int z) {
        return ChunkGate.noise(lv, Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;   // 042 airdef: remembered, and stops inside ChunkGate.within
    }

    static boolean wild(Entity e) {
        if (!(e instanceof net.minecraft.world.entity.animal.Animal a) || e.hasCustomName() || a.isLeashed() || a.isPersistenceRequired()) return false;
        if (e instanceof net.minecraft.world.entity.OwnableEntity o && o.getOwnerUUID() != null) return false;
        if (e instanceof net.minecraft.world.entity.animal.horse.AbstractHorse h && (h.isTamed() || h.isSaddled())) return false;
        if (e instanceof net.minecraft.world.entity.Saddleable s && s.isSaddled()) return false;
        if (e.isPassenger() || !e.getPassengers().isEmpty()) return false;
        if (e instanceof net.minecraft.world.entity.animal.Bee) return true;
        BlockPos at = e.blockPosition();
        int roof = e.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
        if (roof > at.getY() + 1 && !(e.level() instanceof ServerLevel lv && ledge(lv, at, roof))) return false;   // in a barn or shed
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-5, -1, -5), at.offset(5, 1, 5))) {
            BlockState s = e.level().getBlockState(q);
            if (s.is(BlockTags.FENCES) || s.is(BlockTags.FENCE_GATES) || s.is(BlockTags.WALLS)
                    || s.getBlock() instanceof net.minecraft.world.level.block.IronBarsBlock) return false;   // penned: fence, wall, bars or glass panes
        }
        return true;
    }

    /** 042 final: the roof over it is the hillside itself (a cave mouth, an overhang), not somebody's barn: only earth, no higher than the generator's ground. */
    private static boolean ledge(ServerLevel lv, BlockPos at, int roof) {
        if (roof > gen(lv, at.getX(), at.getZ()) + 2) return false;
        for (int y = at.getY() + 1; y < roof; y++) { BlockState s = lv.getBlockState(at.atY(y)); if (!soft(s) && !earth(s)) return false; }
        return true;
    }

    /** Sets the animal down on firm ground a few steps away, outside keepOut if there is room. Never hurts or removes it. */
    private static boolean shoo(ServerLevel lv, Entity e, AABB from, AABB keepOut) {
        for (int pass = 0; pass < 2; pass++)
            for (int r = 5; r <= 29; r += 6)
                for (int k = 0; k < 8; k++) {
                    int x = (int) Math.floor(e.getX() + r * Math.cos(k * Math.PI / 4)), z = (int) Math.floor(e.getZ() + r * Math.sin(k * Math.PI / 4));
                    AABB out = pass == 0 ? keepOut : from;
                    if (x + 1 >= out.minX && x <= out.maxX && z + 1 >= out.minZ && z <= out.maxZ || !ChunkGate.hasChunk(lv, x >> 4, z >> 4)) continue;
                    int y = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                    BlockPos under = new BlockPos(x, y - 1, z);
                    BlockState s = lv.getBlockState(under);
                    AABB there = e.getBoundingBox().move(x + 0.5 - e.getX(), y - e.getY(), z + 0.5 - e.getZ());
                    if (Math.abs(y - e.getY()) > 8 && !(e instanceof net.minecraft.world.entity.animal.Bee) || !s.isFaceSturdy(lv, under, net.minecraft.core.Direction.UP) || s.is(Blocks.MAGMA_BLOCK)
                            || lv.getBlockState(under.above()).is(BlockTags.FIRE)
                            || !lv.noCollision(e, there) || lv.containsAnyLiquid(there)) continue;
                    if (e instanceof net.minecraft.world.entity.Mob m) m.getNavigation().stop();
                    e.teleportTo(x + 0.5, y, z + 0.5);
                    e.resetFallDistance();
                    return true;
                }
        return false;
    }

    /** As inTheWay, after wild animals have been moved aside: what is returned is something that must stay. */
    static Entity clearWay(ServerLevel lv, AABB box, boolean players, AABB keepOut) {
        Entity e = inTheWay(lv, box, players);
        for (int i = 0; i < 16 && e != null && wild(e) && shoo(lv, e, box, keepOut); i++) e = inTheWay(lv, box, players);
        return e;
    }

    /** Something the crew must not build over: a vehicle, animal, hung item, person or anything else that stays. */
    static Entity inTheWay(ServerLevel lv, AABB box, boolean players) {
        for (Entity e : lv.getEntities((Entity) null, box, Entity::isAlive)) {
            if (e instanceof ItemEntity || e instanceof ExperienceOrb || e instanceof Projectile || e instanceof Enemy || e instanceof AmbientCreature
                    || e instanceof WaterAnimal || e instanceof FallingBlockEntity || e instanceof net.minecraft.world.entity.Display
                    || e instanceof net.minecraft.world.entity.Marker || e instanceof net.minecraft.world.entity.LightningBolt
                    || e.getPersistentData().contains(Crew.TAG)) continue;
            if (e instanceof Player p && (!players || p.isSpectator())) continue;
            return e;
        }
        return null;
    }
}
