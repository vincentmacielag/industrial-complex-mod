/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.machine;

import net.indcomplex.core.ModSounds;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.indcomplex.material.Materials;
import net.indcomplex.material.Metal;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/** Client-only: chips/sparks at the cutting point and a looping machine sound. */
public final class MachineEffects {
    private MachineEffects() {}
    private static final Map<BlockPos, Loop> LOOPS = new HashMap<>();

    public static void clientTick(MultiblockBlockEntity be) {
        Level level = be.getLevel();
        MachineModel model = MachineModels.MODELS.get(be.machineType());
        if (level == null || model == null) return;
        RandomSource rnd = level.random;
        float[] p = model.cutPoint(be, 0);
        if (p != null && model.effect() != 2) {
            Vec3 w = MachineModels.toWorld(be.getBlockPos(), be.facing(), be.machineType(), p[0], p[1], p[2]);
            if (model.effect() == 0) {
                if (be.clientTicks % 2 == 0) {
                    Metal m = be.animMetal();
                    ItemStack chip = m == null ? new ItemStack(Items.COPPER_INGOT) : new ItemStack(Materials.NUGGET.containsKey(m) ? Materials.NUGGET.get(m).get() : Materials.INGOT.get(m).get());
                    for (int i = 0; i < 2; i++)
                        level.addParticle(new ItemParticleOption(ParticleTypes.ITEM, chip), w.x, w.y, w.z,
                                (rnd.nextDouble() - .5) * 0.15, rnd.nextDouble() * 0.12, (rnd.nextDouble() - .5) * 0.15);
                }
                // (no smoke for chips: it read as black squares)
            } else {
                for (int i = 0; i < 2; i++)
                    level.addParticle(ParticleTypes.ELECTRIC_SPARK, w.x, w.y + 0.02, w.z,
                            (rnd.nextDouble() - .5) * 0.2, rnd.nextDouble() * 0.15, (rnd.nextDouble() - .5) * 0.2);
                if (rnd.nextInt(10) == 0) level.addParticle(ParticleTypes.WHITE_SMOKE, w.x, w.y + 0.05, w.z, 0, 0.03, 0);
            }
        }
        Loop loop = LOOPS.get(be.getBlockPos());
        var sm = Minecraft.getInstance().getSoundManager();
        if (loop == null || loop.isStopped() || !sm.isActive(loop)) {
            SoundEvent ev = model.loopSound() != null ? model.loopSound()
                    : model.effect() == 1 && be.machineType() == net.indcomplex.machine.MachineType.LASER_CUTTER
                    ? ModSounds.LASER_LOOP.get() : ModSounds.SPINDLE_LOOP.get();
            loop = new Loop(be, ev);
            LOOPS.put(be.getBlockPos().immutable(), loop);
            sm.play(loop);
        }
    }

    static final class Loop extends AbstractTickableSoundInstance {
        final MultiblockBlockEntity be;
        Loop(MultiblockBlockEntity be, SoundEvent ev) {
            super(ev, SoundSource.BLOCKS, RandomSource.create());
            this.be = be; this.looping = true; this.delay = 0; this.volume = 0.5f;
            Vec3 c = be.getBlockPos().getCenter();
            x = c.x; y = c.y; z = c.z;
        }
        @Override public void tick() {
            if (be.isRemoved() || !be.animActive()) { stop(); LOOPS.remove(be.getBlockPos(), this); }
        }
    }
}
