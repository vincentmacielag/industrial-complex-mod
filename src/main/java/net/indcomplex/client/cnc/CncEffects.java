/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.cnc;

import net.indcomplex.cnc.DesktopCncBlock;
import net.indcomplex.cnc.DesktopCncBlockEntity;
import net.indcomplex.core.ModSounds;
import net.indcomplex.gcode.ToolState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/** Chips at the cut and the spindle sound while a desktop machine runs. */
final class CncEffects {
    private CncEffects() {}
    private static final Map<BlockPos, Loop> LOOPS = new HashMap<>();

    static void tick(DesktopCncBlockEntity be) {
        Level level = be.getLevel();
        if (level == null) return;
        be.clientAdvance(0f);
        if (be.csim == null) return;
        ToolState t = be.csim.tool();
        float[] tp = DesktopCncRenderer.toolTip(be);
        if (tp != null && t.cutting && t.spindleOn) {
            Vec3 w = toWorld(be, tp[0], tp[1], tp[2]);
            RandomSource rnd = level.random;
            ItemStack chip = net.indcomplex.cnc.Cnc.stockItem(be.material, 1);
            for (int i = 0; i < 2; i++)
                level.addParticle(new ItemParticleOption(ParticleTypes.ITEM, chip), w.x, w.y, w.z,
                        (rnd.nextDouble() - .5) * 0.12, rnd.nextDouble() * 0.10, (rnd.nextDouble() - .5) * 0.12);
            if (rnd.nextInt(4) == 0) level.addParticle(ParticleTypes.ELECTRIC_SPARK, w.x, w.y, w.z, (rnd.nextDouble() - .5) * 0.2, 0.05, (rnd.nextDouble() - .5) * 0.2);
        }
        Loop loop = LOOPS.get(be.getBlockPos());
        var sm = Minecraft.getInstance().getSoundManager();
        if (loop == null || loop.isStopped() || !sm.isActive(loop)) {
            loop = new Loop(be);
            LOOPS.put(be.getBlockPos().immutable(), loop);
            sm.play(loop);
        }
    }

    static Vec3 toWorld(DesktopCncBlockEntity be, float px, float py, float pz) {
        double dx = (px - 8) / 16.0, dz = (pz - 8) / 16.0;
        double th = Math.toRadians(-be.getBlockState().getValue(DesktopCncBlock.FACING).toYRot());
        double x = dx * Math.cos(th) + dz * Math.sin(th), z = -dx * Math.sin(th) + dz * Math.cos(th);
        BlockPos p = be.getBlockPos();
        return new Vec3(p.getX() + 0.5 + x, p.getY() + py / 16.0, p.getZ() + 0.5 + z);
    }

    static final class Loop extends AbstractTickableSoundInstance {
        final DesktopCncBlockEntity be;
        Loop(DesktopCncBlockEntity be) {
            super(ModSounds.SPINDLE_LOOP.get(), SoundSource.BLOCKS, RandomSource.create());
            this.be = be; this.looping = true; this.delay = 0; this.volume = 0.35f;
            Vec3 c = be.getBlockPos().getCenter();
            x = c.x; y = c.y; z = c.z;
        }
        @Override public void tick() {
            if (be.isRemoved() || be.state != DesktopCncBlockEntity.State.RUNNING) { stop(); LOOPS.remove(be.getBlockPos(), this); }
        }
    }
}
