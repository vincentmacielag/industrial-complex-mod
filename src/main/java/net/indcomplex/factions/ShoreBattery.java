/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import net.indcomplex.core.DamageTypes;
import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import com.mojang.serialization.MapCodec;

import java.util.Comparator;
import java.util.List;

/** Heavy coastal gun. Turns toward and shells enemy warships (Hooks.shipFaction) and players hostile to its owner. */
public class ShoreBattery extends HorizontalDirectionalBlock {
    public static final MapCodec<ShoreBattery> CODEC = simpleCodec(ShoreBattery::new);
    public ShoreBattery(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)); }
    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }

    @Override protected void onPlace(BlockState st, Level lv, BlockPos pos, BlockState old, boolean moving) {
        if (!lv.isClientSide) lv.scheduleTick(pos, this, 40);
    }

    @Override protected void tick(BlockState st, ServerLevel lv, BlockPos pos, RandomSource rnd) {
        int next = 40;
        try {
            FactionData d = FactionData.get(lv.getServer().overworld());
            String owner = null; double bd = 1e18;
            for (FactionData.Site s : d.sites) { double dd = pos.distSqr(new BlockPos(s.x(), pos.getY(), s.z())); if (dd < bd) { bd = dd; owner = s.nation(); } }
            if (owner != null) {
                int range = FactionConfig.BATTERY_RANGE.get();
                Vec3 c = Vec3.atCenterOf(pos);
                final String own = owner;
                List<Entity> ts = lv.getEntities((Entity) null, new AABB(pos).inflate(range), e -> {
                    if (e instanceof ServerPlayer p) return !p.isCreative() && !p.isSpectator() && Factions.hostileToBattery(p, own);
                    String f = Hooks.shipFaction.of(e);
                    return f != null && !f.equals(own) && Factions.atWar(own, f);
                });
                Entity t = ts.stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(c))).orElse(null);
                if (t != null && t.distanceToSqr(c) <= (double) range * range) {
                    Vec3 dir = t.position().subtract(c);
                    Direction f = Direction.getNearest(dir.x, 0, dir.z);
                    if (f.getAxis().isHorizontal() && f != st.getValue(FACING)) lv.setBlock(pos, st.setValue(FACING, f), 3);
                    Vec3 muzzle = c.add(dir.normalize().scale(1.4)).add(0, 0.3, 0);
                    lv.sendParticles(ParticleTypes.EXPLOSION, muzzle.x, muzzle.y, muzzle.z, 1, 0, 0, 0, 0);
                    lv.sendParticles(ParticleTypes.LARGE_SMOKE, muzzle.x, muzzle.y, muzzle.z, 8, 0.3, 0.3, 0.3, 0.02);
                    lv.playSound(null, pos, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 4f, 0.7f);
                    Vec3 hit = t.position().add(0, t.getBbHeight() * 0.5, 0).add((rnd.nextDouble() - .5) * 3, (rnd.nextDouble() - .5), (rnd.nextDouble() - .5) * 3);
                    lv.sendParticles(ParticleTypes.EXPLOSION_EMITTER, hit.x, hit.y, hit.z, 1, 0, 0, 0, 0);
                    lv.playSound(null, BlockPos.containing(hit), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 3f, 1f);
                    if (t instanceof LivingEntity le) le.hurt(lv.damageSources().explosion(null, null), t instanceof ServerPlayer ? 8f : 14f);
                    else t.hurt(lv.damageSources().explosion(null, null), 14f);
                    if (t instanceof ServerPlayer p) Factions.provoke(p, owner, 1200);
                    next = 70;
                }
            }
        } catch (Exception ex) { /* keep ticking */ }
        lv.scheduleTick(pos, this, next);
    }
}
