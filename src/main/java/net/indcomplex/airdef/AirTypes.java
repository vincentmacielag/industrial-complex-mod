/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.List;

public final class AirTypes {
    private AirTypes() {}

    public enum Unit { DISH, ARRAY, SAM, BATTERY, STATION, STOLB_RADAR, STOLB;
        public boolean radar() { return this == DISH || this == ARRAY || this == STATION || this == STOLB_RADAR; }
        public boolean arrayLike() { return this == ARRAY || this == STOLB_RADAR; }
        public boolean longRange() { return this == BATTERY || this == STOLB; }
        public boolean eastern() { return this == STOLB_RADAR || this == STOLB; }
    }
    public enum Mode { HOLD, ASK, AUTO }
    public enum Side { FRIEND, CIVIL, OTHER, ENEMY, MISSILE }
    /** ASLEEP = its chunk is not running: everything else about it is the last known state. */
    public enum State { READY, NO_POWER, NO_RADAR, EMPTY, RELOADING, COOLING, OFF, ASLEEP, NO_CREW }

    /** One thing on the scope. seen = game time it was last really seen; older than LOST_TICKS it is dropped. */
    public record Contact(int entity, String name, Side side, double x, double y, double z, float heading, float speed, long seen) {
        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("e", entity); t.putString("n", name); t.putInt("s", side.ordinal());
            t.putDouble("x", x); t.putDouble("y", y); t.putDouble("z", z); t.putFloat("h", heading); t.putFloat("v", speed); t.putLong("t", seen);
            return t;
        }
        public static Contact load(CompoundTag t) {
            return new Contact(t.getInt("e"), t.getString("n"), at(Side.values(), t.getInt("s")), t.getDouble("x"), t.getDouble("y"), t.getDouble("z"),
                    t.getFloat("h"), t.getFloat("v"), t.getLong("t"));
        }
    }

    /** A radar or launcher as the screens see it. radar = pos of the radar it is linked to (0 = none). facing = where an array looks, degrees. */
    public record View(long pos, Unit unit, State state, Mode mode, int rounds, int max, int queued, long radar, float facing, long checked) {
        public float half() { return AirTypes.half(unit, max); }
        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putLong("p", pos); t.putInt("u", unit.ordinal()); t.putInt("s", state.ordinal()); t.putInt("m", mode.ordinal());
            t.putInt("r", rounds); t.putInt("x", max); t.putInt("q", queued); t.putLong("l", radar); t.putFloat("f", facing); t.putLong("c", checked);
            return t;
        }
        public static View load(CompoundTag t) {
            return new View(t.getLong("p"), at(Unit.values(), t.getInt("u")), at(State.values(), t.getInt("s")), at(Mode.values(), t.getInt("m")),
                    t.getInt("r"), t.getInt("x"), t.getInt("q"), t.getLong("l"), t.getFloat("f"), t.getLong("c"));
        }
    }

    public static float half(Unit u, int max) { return u == Unit.ARRAY ? AirDef.ARRAY_HALF_SECTOR : u == Unit.STOLB_RADAR ? AirDef.STOLB_HALF_SECTOR : u == Unit.STATION ? max : Float.NaN; }

    /** A block bigger than one cell. The origin is always the lowest x/y/z corner, whichever way it faces. */
    public interface ManyCells {
        /** width across the front, height, depth */
        int w(); int h(); int d();
        default List<BlockPos> cells(BlockPos origin, Direction facing) {
            boolean ns = facing.getAxis() == Direction.Axis.Z;
            List<BlockPos> out = new ArrayList<>();
            for (int y = 0; y < h(); y++) for (int x = 0; x < (ns ? w() : d()); x++) for (int z = 0; z < (ns ? d() : w()); z++) out.add(origin.offset(x, y, z));
            return out;
        }
    }

    public static <T> T at(T[] all, int i) { return all[Math.floorMod(i, all.length)]; }
}
