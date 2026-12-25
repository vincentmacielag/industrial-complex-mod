package net.indcomplex.oil;

import net.indcomplex.world.Canvas;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/** One oil building design: a deterministic painter over a Canvas (local +z = front). Rec collects things placed after all slices. */
public record Plan(String id, String title, int sx, int sz, String kind, BiConsumer<Canvas, Rec> paint) {
    public static final class Rec {
        public record Late(String what, int x, int y, int z, Direction f) {}
        public record Sign(int x, int y, int z, Direction f) {}
        public final List<Late> late = new ArrayList<>();
        public final List<Sign> signs = new ArrayList<>();
        public void late(String what, int x, int y, int z, Direction f) { late.add(new Late(what, x, y, z, f)); }
        public void sign(int x, int y, int z, Direction f) { signs.add(new Sign(x, y, z, f)); }
    }
}
