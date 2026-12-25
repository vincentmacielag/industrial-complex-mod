/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.minegear;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.indcomplex.mining.MiningZones;
import net.indcomplex.mining.MineRegrow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;

import java.util.LinkedHashMap;
import java.util.Map;

/** The mining blast: clears loose rock, dirt, sand and gravel in a ball but NEVER touches ore (it stays standing, exposed). */
public final class MineBlast {
    private MineBlast() {}

    /** Ore (any block tagged c:ores, or whose id ends in _ore, or a raw-ore block) is never removed by a blast. */
    public static boolean isOre(BlockState s) {
        if (s.is(Tags.Blocks.ORES)) return true;
        String p = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
        return p.endsWith("_ore") || (p.startsWith("raw_") && p.endsWith("_block")) || p.equals("ancient_debris");
    }

    /** What a blast may remove: natural loose rock and soil only (stone family, dirt, sand, gravel, clay, mud). Never buildings. */
    public static boolean breakable(BlockState s) {
        if (s.isAir() || isOre(s) || s.hasBlockEntity() || !s.getFluidState().isEmpty()) return false;
        return s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.DIRT) || s.is(BlockTags.SAND)
                || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY) || s.is(Blocks.MUD) || s.is(Blocks.CALCITE) || s.is(Blocks.DRIPSTONE_BLOCK)
                || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE) || s.is(BlockTags.TERRACOTTA);
    }

    public static boolean allowed(ServerLevel l, BlockPos c) {
        return !Hooks.protectedArea.is(l, c) || MiningZones.allowsBlast(l, c);
    }

    /** Returns false (and only puffs smoke) when blasting is not allowed here. */
    public static boolean blast(ServerLevel l, Vec3 at, double radius, Entity owner) {
        BlockPos c = BlockPos.containing(at);
        if (!allowed(l, c)) {
            l.sendParticles(ParticleTypes.SMOKE, at.x, at.y + 0.3, at.z, 10, 0.2, 0.2, 0.2, 0.01);
            return false;
        }
        int r = (int) Math.ceil(radius);
        Map<net.minecraft.world.item.Item, Integer> drops = new LinkedHashMap<>();
        ItemStack tool = new ItemStack(net.minecraft.world.item.Items.IRON_PICKAXE);
        var rnd = l.getRandom();
        int removed = 0;
        for (int dx = -r; dx <= r; dx++) for (int dy = -r; dy <= r; dy++) for (int dz = -r; dz <= r; dz++) {
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d > radius - rnd.nextFloat() * 0.7) continue;
            BlockPos p = c.offset(dx, dy, dz);
            if (Hooks.protectedArea.is(l, p) && !MiningZones.allowsBlast(l, p)) continue;
            BlockState s = l.getBlockState(p);
            if (!breakable(s)) continue;
            for (ItemStack st : Block.getDrops(s, l, p, null, owner, tool)) drops.merge(st.getItem(), st.getCount(), Integer::sum);
            MineRegrow.record(l, p, s);   // ore and rock of a public mine come back
            l.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
            removed++;
        }
        for (var e : drops.entrySet()) {
            int n = e.getValue();
            while (n > 0) { int k = Math.min(n, e.getKey().getDefaultMaxStackSize()); Block.popResource(l, c, new ItemStack(e.getKey(), k)); n -= k; }
        }
        // light blast damage to whoever stands close (the blast is meant for rock, not people)
        DamageSource src = l.damageSources().explosion(null, owner instanceof LivingEntity le ? le : null);
        for (LivingEntity le : l.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius + 1.5))) {
            double d = le.position().distanceTo(at);
            float dmg = (float) Mth.clamp(10.0 * (1.0 - d / (radius + 1.5)), 0, 10);
            if (dmg > 0.5f) le.hurt(src, dmg);
        }
        l.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y + 0.2, at.z, 1, 0, 0, 0, 0);
        l.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 0.6, at.z, 25, radius * 0.4, radius * 0.3, radius * 0.4, 0.03);
        l.playSound(null, at.x, at.y, at.z, ModSounds.EXPLOSION_BIG.get(), SoundSource.BLOCKS, 2.2f, radius > 4 ? 0.7f : 1.0f);
        return removed >= 0;
    }
}
