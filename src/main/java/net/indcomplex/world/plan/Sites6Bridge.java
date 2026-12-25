package net.indcomplex.world.plan;

import net.indcomplex.factions.Canvas;

/** Puts an Arch sign label (cell coordinates, facing) onto a factions.Canvas. */
final class Sites6Bridge {
    private Sites6Bridge() {}
    static void label(Canvas c, net.indcomplex.world.Canvas.Label l) {
        net.indcomplex.world.Canvas.Label q = net.indcomplex.factions.Estate.world(c.rot, c.wx, c.wy, c.wz, c.sx, c.sz, l);
        c.after.add(() -> { if (c.lv instanceof net.minecraft.server.level.ServerLevel lv) net.indcomplex.world.Sites.label(lv, q.x(), q.y(), q.z(), q.facing(), q.scale(), q.text(), q.color()); });
    }
}
