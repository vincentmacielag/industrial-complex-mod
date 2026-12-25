/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.command;

import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.compound.CompoundDevice;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.power.GeneratorBE;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.entity.EntityTypeTest;

/** The site from above: its land and the owner's own things on it. Nothing else is ever put on it. */
public final class CommandMap {
    private CommandMap() {}

    public static final int CONSOLE = 0, MACHINE = 1, GENERATOR = 2, ROBOT = 3, GUARD = 4, DEFENCE = 5, DOOR = 6, SIREN = 7;
    public static final String[] NAMES = {"Console", "Machine", "Generator", "Robot", "Guard", "Sentry or gun", "Door", "Siren"};
    public static final int[] COLORS = {0xFFFFFFFF, 0xFF60A5FA, 0xFFFFC247, 0xFF4DF09A, 0xFFD8B4FE, 0xFFFF6B5E, 0xFF9CA3AF, 0xFFF472B6};
    private static final int MAX = 250;

    /** {boxes: [x0, z0, x1, z1, ...], points: [x, z, type, ...], x0, z0, x1, z1} */
    static CompoundTag build(Site site) {
        CompoundTag t = new CompoundTag();
        java.util.List<Integer> boxes = new java.util.ArrayList<>(), points = new java.util.ArrayList<>();
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (int[] b : site.boxes) {
            for (int v : b) boxes.add(v);
            x0 = Math.min(x0, b[0]); z0 = Math.min(z0, b[1]); x1 = Math.max(x1, b[2]); z1 = Math.max(z1, b[3]);
        }
        point(points, site.console, CONSOLE);
        for (ProductionMachineBlockEntity m : site.blockEntities(ProductionMachineBlockEntity.class))
            point(points, m.getBlockPos(), MACHINE);
        for (GeneratorBE g : site.blockEntities(GeneratorBE.class)) point(points, g.getBlockPos(), GENERATOR);
        for (AutomatonEntity a : site.level.getEntities(EntityTypeTest.forClass(AutomatonEntity.class),
                a -> a.isAlive() && a.owner != null && site.contains(a.blockPosition()) && site.member(a.owner))) point(points, a.blockPosition(), ROBOT);
        for (BlockPos g : CommandStatus.guardSpots(site)) point(points, g, GUARD);
        for (CompoundDevice d : CommandStatus.devicesOf(site)) point(points, d.devicePos(), DEFENCE);
        CommandData.Post post = CommandData.get(site.level.getServer()).find(site.level, site.console);
        if (post != null) for (CommandData.Link l : post.links) if (site.contains(l.pos)) point(points, l.pos, l.type == CommandData.SIREN ? SIREN : DOOR);
        t.putIntArray("boxes", boxes);
        t.putIntArray("points", points);
        t.putIntArray("bounds", new int[]{x0, z0, x1, z1});
        return t;
    }

    private static void point(java.util.List<Integer> out, BlockPos p, int type) {
        if (out.size() >= MAX * 3) return;
        out.add(p.getX()); out.add(p.getZ()); out.add(type);
    }
}
