package net.indcomplex.client.sentry;

import java.io.IOException;
import java.nio.file.*;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.sentry.SentryBE;

/** Writes each model in each of its states to DIR/NAME.STATE.txt; capture.py makes models of them. */
public final class Capture {
    interface Draw { void run(RenderCtx c, SentryBE be, boolean off, boolean far); }
    private static Path dir;

    private static void save(String name, RenderCtx c) throws IOException { Files.writeString(dir.resolve(name + ".txt"), c.out); }

    private static void sentry(String name, Draw d) throws IOException {
        String[] states = {"near", "kicked", "ready", "off", "flash", "far", "far_kicked"};
        for (int i = 0; i < states.length; i++) {
            SentryBE be = new SentryBE();
            be.noAmmo = i != 2;
            be.recoil = i == 1 || i == 6 ? 2 : i == 4 ? 5 : 0;
            RenderCtx c = new RenderCtx();
            d.run(c, be, i == 3, i >= 5);
            save(name + "." + states[i], c);
        }
    }

    public static void main(String[] a) throws IOException {
        java.util.Locale.setDefault(java.util.Locale.ROOT);
        dir = Path.of(a[0]);
        final float yaw = 1000, pitch = 2000;
        sentry("sentry_light", (c, b, o, f) -> SentryModels.light(c, b, yaw, pitch, o, f));
        sentry("sentry_heavy", (c, b, o, f) -> SentryModels.heavy(c, b, yaw, pitch, o, f));
        sentry("sentry_post", (c, b, o, f) -> SentryModels.robot(c, b, yaw, pitch, o, f));
        sentry("sentry_rifle", (c, b, o, f) -> SentryModels.rifle(c, b, yaw, pitch, o, f));
        sentry("sentry_50", (c, b, o, f) -> SentryModels.sniper(c, b, yaw, pitch, o, f));
        sentry("sentry_cram", (c, b, o, f) -> SentryModels.cram(c, b, yaw, pitch, o, f));
        sentry("sentry_bofors", (c, b, o, f) -> SentryModels.bofors(c, b, yaw, pitch, o, f));
        DroneShapes.E e = new DroneShapes.E();
        DroneShapes s = new DroneShapes();
        for (String n : new String[] {"quad", "fpv", "uav"}) {
            RenderCtx c = new RenderCtx();
            c.translate(-8, 0, -8);
            if (n.equals("quad")) s.quad(c, e, 0, 3000, 0, false, 1);
            else if (n.equals("fpv")) s.fpv(c, e, 0, 3000, 0, false, 1);
            else s.uav(c, e, 0, 3000, 0, false, 1);
            save("drone_" + n + ".near", c);
        }
        String[] poses = {"near", "raised", "loaded", "flash"};
        for (int i = 0; i < 4; i++) {
            RenderCtx c = new RenderCtx();
            // The controller stands at the front, in the middle.
            c.translate(-24, 0, -184);
            LauncherShape.E be = new LauncherShape.E();
            be.loaded = i == 2;
            be.phase = i == 0 || i == 2 ? 0 : 1;
            be.flash = i == 3 ? 16 : 0;
            LauncherShape.draw(c, be, i == 0 || i == 2 ? 0 : 90);
            save("missile_truck." + poses[i], c);
        }
        for (int i = 0; i < 2; i++) {
            RenderCtx c = new RenderCtx();
            c.translate(0, 0, -88);
            LauncherShape.drawBig(c, i, 0);
            save("tactical_missile." + (i == 0 ? "near" : "burn"), c);
        }
        for (int i = 0; i < 4; i++) {
            RenderCtx c = new RenderCtx();
            c.translate(-8, 0, -8);
            CameraShape.draw(c, i > 1, i % 2 == 1, 2000);
            save((i > 1 ? "camera_ceiling" : "camera_wall") + (i % 2 == 1 ? ".alert" : ".near"), c);
        }
    }
}
