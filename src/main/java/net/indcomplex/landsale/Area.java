/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.landsale;

import net.indcomplex.property.Claim;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

public record Area(int x0, int z0, int x1, int z1) {
    public static Area of(Claim c) { return new Area(c.x0, c.z0, c.x1, c.z1); }
    public int width() { return x1 - x0 + 1; }
    public int depth() { return z1 - z0 + 1; }
    public int cx() { return (x0 + x1) / 2; }
    public int cz() { return (z0 + z1) / 2; }
    public boolean intersects(Area o) { return x0 <= o.x1 && x1 >= o.x0 && z0 <= o.z1 && z1 >= o.z0; }
    public boolean contains(Area o) { return o.x0 >= x0 && o.x1 <= x1 && o.z0 >= z0 && o.z1 <= z1; }
    public Area grow(int m) { return new Area(x0 - m, z0 - m, x1 + m, z1 + m); }
    public BoundingBox box() { return new BoundingBox(x0, -64, z0, x1, 319, z1); }
    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putInt("x0", x0); t.putInt("z0", z0); t.putInt("x1", x1); t.putInt("z1", z1);
        return t;
    }
    public static Area fromTag(CompoundTag t) { return new Area(t.getInt("x0"), t.getInt("z0"), t.getInt("x1"), t.getInt("z1")); }
}
