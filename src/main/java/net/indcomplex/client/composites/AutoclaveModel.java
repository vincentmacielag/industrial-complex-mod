/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.composites;

import net.indcomplex.client.machine.MachineModel;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDebug;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.MultiblockBlockEntity;

import static net.indcomplex.client.composites.CompositeModels.*;

/**
 * Composite autoclave: horizontal pressure vessel (axis z, 48 x 48 x 80 px) on saddles, hinged domed door with a rotating breech-lock ring,
 * pressure gauge + cure-curve cabinet, vacuum pump skid with cycling piston and pipes, steam stacks, rail cart + mold tool inside.
 * Idle: door open, cart rolled out. Running: cart rolls in, door swings shut, ring locks, pressure climbs, hold, vent, unlock, open, cart out.
 */
final class AutoclaveModel implements MachineModel {
    static final float CX = 24, CY = 28, R = 18.5f;
    static final int SHELL = 0xFFB9C7D6;

    @Override public int effect() { return 2; }
    @Override public net.minecraft.sounds.SoundEvent loopSound() { return net.minecraft.sounds.SoundEvents.FURNACE_FIRE_CRACKLE; }

    @Override
    public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
        boolean act = be.animActive();
        float p = act ? be.animProgress(pt) : 0f;
        float time = be.animTime(pt);
        // ---- timeline
        float cartOut, doorOpen, lock, press, vent, temp;
        if (act) {
            cartOut = p < .04f ? 1 - sm(0, .04f, p) : p > .95f ? sm(.95f, 1f, p) : 0;
            doorOpen = p < .03f ? 1 : p < .09f ? 1 - sm(.03f, .09f, p) : p < .90f ? 0 : sm(.90f, .96f, p);
            lock = p < .09f ? 0 : p < .14f ? sm(.09f, .14f, p) : p < .86f ? 1 : 1 - sm(.86f, .91f, p);
            press = p < .14f ? 0 : p < .32f ? sm(.14f, .32f, p) : p < .78f ? 1 : 1 - sm(.78f, .88f, p);
            vent = p > .78f && p < .90f ? 1 : 0;
            temp = tempCurve(p);
        } else { cartOut = 0; doorOpen = 0; lock = 1; press = 0; vent = 0; temp = 0; }        // parked shut: an open door stood 3 blocks out of the machine
        float wob = act && press > 0.05f ? (float) Math.sin(time * 9) * 0.012f * press : 0;
        float pressure = clamp(press + wob);

        long start = System.nanoTime();
        Mesh mesh = MeshDraw.pick("autoclave");
        if (MeshDebug.demo) {   // the test picture: mid cure, door shut, cart in
            act = true; p = 0.6f; time = 12.34f; cartOut = 0; doorOpen = 0; lock = 1; press = 1; vent = 0; temp = 1; pressure = 1;
        }
        if (mesh != null) {
            drawFromMesh(r, mesh, MeshDraw.far(be.getBlockPos()), p, time, act, cartOut, doorOpen, lock, temp);
            cabinetLive(r, pressure, p, act, press);
            pumpLight(r, act);
            steam(r, time, act, vent, press);
            MeshDebug.drawn(start);
            return;
        }
        vessel(r);
        saddles(r);
        flangeAndLock(r, lock);
        interior(r, time, act, temp, cartOut, p);
        door(r, doorOpen, lock);
        cabinet(r, pressure, p, act, press);
        pumpSkid(r, time, act, press);
        stacks(r, time, act, vent, press);
        MeshDebug.drawn(start);
    }

    /** The mesh (tools/mesh/autoclave.py), moved and coloured the same way as the box drawing below. */
    private static void drawFromMesh(RenderCtx r, Mesh m, boolean far, float p, float time, boolean act, float cartOut, float doorOpen, float lock, float temp) {
        MeshDraw.part(r, m, far, "body");
        MeshDraw.part(r, m, far, "door_frame");
        r.push().rotate(2, lock * 20f, CX, CY, 0);
        MeshDraw.part(r, m, far, "lock");
        r.pop().push().rotate(2, act ? time * 520f : 0, CX, CY, 0);
        MeshDraw.part(r, m, far, "fan");
        r.pop();
        boolean hot = temp > 0.15f;
        MeshDraw.part(r, m, far, "coils", hot ? lerpColor(0xFFA05020, 0xFFFF7A22, temp) : 0xFF7A4A33, hot);
        float cure = act ? clamp((p - .14f) / .62f) : 0f;
        r.push().translate(0, 0, lerp(46f, 92f, cartOut) - 46f);
        MeshDraw.part(r, m, far, "cart");
        MeshDraw.part(r, m, far, "layup", lerpColor(0xFFC9A472, 0xFF2A2B31, cure), false);
        if (act && p > .12f) {
            MeshDraw.part(r, m, far, "bag_clamps");
            float rad = 6.6f - 0.5f * clamp((p - .14f) / .18f);
            r.push().translate(24, 21, 46);
            r.pose.scale(rad, rad, 1);
            MeshDraw.part(r, m, far, "bag", 0x6090C8F0, false);
            r.pop();
        }
        r.pop();
        r.push().rotate(1, -doorOpen * 100f, 2, 0, 81f);
        MeshDraw.part(r, m, far, "door");
        r.rotate(2, lock * 90f, CX, CY, 0);
        MeshDraw.part(r, m, far, "wheel");
        r.pop();
        r.push().rotate(0, act ? time * 300f : 0, -11f, 7f, 23);
        MeshDraw.part(r, m, far, "flywheel");
        r.pop();
        float stroke = act ? (float) (Math.sin(time * 8) * .5 + .5) : 0.3f;
        r.push().translate(0, stroke * 4.5f, 0);
        MeshDraw.part(r, m, far, "piston");
        r.pop().push().translate(0, stroke * 2.2f, 0);
        MeshDraw.part(r, m, far, "rod");
        r.pop();
        MeshDraw.part(r, m, far, "glass_cyl", 0x70B0D8F0, false);
    }

    static float tempCurve(float p) {
        if (p < .10f) return 0; if (p < .45f) return sm(.10f, .45f, p); if (p < .78f) return 1; if (p < .90f) return 1 - .9f * sm(.78f, .90f, p); return .1f;
    }

    // ============================================================ vessel
    private void vessel(RenderCtx r) {
        r.sprite("paint_light").tint(SHELL);
        for (int i = 0; i < 5; i++) {
            float len = 13.4f, zc = 10 + len * (i + .5f);
            r.cone(2, CX, CY, zc, R, R, len, 24);
        }
        // insulated jacket band (steel lagging) + warning stripes near the front
        r.sprite("steel_bare").tint(0xFFE6EAF0);
        r.cone(2, CX, CY, 33, R + .7f, R + .7f, 12, 24);
        r.cone(2, CX, CY, 45, R + .7f, R + .7f, 12, 24);
        r.sprite("warning_stripes").noTint();
        r.cone(2, CX, CY, 70.5f, R + .5f, R + .5f, 5, 24);
        // reinforcing rings
        r.sprite("paint_dark").noTint();
        for (float z : new float[]{14, 26, 38.5f, 51, 63}) { ring(r, CX, CY, R - .5f, R + 2.0f, z - 1.2f, z + 1.2f, 20); }
        // rear dished head
        r.sprite("paint_light").tint(SHELL);
        r.cone(2, CX, CY, 8.5f, 14f, R, 3f, 24);
        r.cone(2, CX, CY, 5.5f, 7f, 14f, 3f, 24);
        r.cylinder(2, CX, CY, 3.8f, 7f, 1.4f, 24);
        r.sprite("chrome").noTint();
        r.cylinder(2, CX, CY, 3.0f, 2.4f, 1.6f, 12);   // rear port boss
        ring(r, CX, CY, 6.5f, 8.2f, 4.6f, 5.4f, 14);
        // nameplate + data
        r.sprite("steel_bare").noTint().box(CX - 6, CY + 9, R + 8 + 0, CX + 6, CY + 9.2f, R + 8.2f, 0);
        r.noTint();
        // pressure relief valve on top + service nozzles
        r.sprite("red_button").box(CX - 1, CY + R + 1.0f, 20, CX + 1, CY + R + 5, 22);
        r.sprite("chrome").box(CX - 2, CY + R + .2f, 19, CX + 2, CY + R + 1.4f, 23);
        // liner (the inside of the vessel; visible when the door is open)
        r.sprite("paint_dark").noTint();
        ring(r, CX, CY, 16.5f, 17.7f, 13, 46, 28);
        ring(r, CX, CY, 16.5f, 17.7f, 46, 78, 28);
        // back wall
        r.sprite("steel_bare").tint(0xFF70757F); disc(r, CX, CY, 13.2f, 17f, 1, 24);
        r.noTint();
    }

    private void saddles(RenderCtx r) {
        for (float z : new float[]{18, 44, 66}) {
            r.sprite("paint_dark").noTint();
            r.box(9, 0, z - 3, 39, 2.5f, z + 3);
            r.box(17, 2.5f, z - 2.4f, 31, 9.8f, z + 2.4f);
            r.box(10.5f, 2.5f, z - 2.4f, 14.5f, 15.5f, z + 2.4f);
            r.box(33.5f, 2.5f, z - 2.4f, 37.5f, 15.5f, z + 2.4f);
            ring(r, CX, CY, R - .2f, R + 1.6f, z - 2.4f, z + 2.4f, 14, 200, 340);
            r.sprite("chrome");
            r.box(11, 2.5f, z - 3, 14, 3.5f, z + 3); r.box(34, 2.5f, z - 3, 37, 3.5f, z + 3);
        }
        r.noTint();
    }

    private void flangeAndLock(RenderCtx r, float lock) {
        r.sprite("paint_dark").noTint();
        ring(r, CX, CY, R - .6f, R + 3.2f, 73.5f, 77.5f, 22);
        // bolt heads
        r.sprite("chrome");
        for (int i = 0; i < 18; i++) {
            float a = (float) Math.toRadians(i * 20f + 5);
            float bx = CX + (float) Math.cos(a) * (R + 1.6f), by = CY + (float) Math.sin(a) * (R + 1.6f);
            r.box(bx - .7f, by - .7f, 77.4f, bx + .7f, by + .7f, 78.2f);
        }
        // rotating breech-lock ring with lugs (alternating yellow)
        float rot = lock * 20f;
        r.push().rotate(2, rot, CX, CY, 0);
        for (int i = 0; i < 18; i++) {
            float ang = i * 20f;
            boolean big = i % 2 == 0;
            r.sprite(big ? "paint_yellow" : "paint_dark").noTint();
            r.push().rotate(2, ang, CX, CY, 0);
            r.box(CX + R - .8f, CY - 2.2f, 77.5f, CX + R + (big ? 4.8f : 3.2f), CY + 2.2f, 81f);
            r.pop();
        }
        r.sprite("paint_dark");
        ring(r, CX, CY, R - .8f, R + 1.2f, 77.5f, 81f, 22);
        r.pop();
        r.noTint();
    }

    // ============================================================ interior
    private void interior(RenderCtx r, float time, boolean act, float temp, float cartOut, float p) {
        // circulation fan at the back wall
        float fan = act ? time * 520f : 0;
        r.sprite("chrome").noTint();
        r.cylinder(2, CX, CY, 13.8f, 2.2f, 2f, 10);
        for (int i = 0; i < 4; i++) {
            r.push().rotate(2, fan + i * 90f, CX, CY, 0).box(CX - 1.1f, CY + 1.5f, 13.2f, CX + 1.1f, CY + 11.5f, 14.0f).pop();
        }
        // heater coils glow with temperature
        r.sprite("copper_coil");
        if (temp > 0.15f) r.glow(true).tint(lerpColor(0xFFA05020, 0xFFFF7A22, temp)); else r.tint(0xFF7A4A33);
        for (float side : new float[]{0, 1}) {
            float x0 = side == 0 ? 8.2f : 37.8f;
            for (int k = 0; k < 6; k++) { float z = 19 + k * 9; r.box(x0, 19, z, x0 + 2f, 37, z + 4f); }
        }
        r.glow(false).noTint();
        // floor + rails + stand that continue out of the door
        r.sprite("steel_bare").tint(0xFF8A909C);
        r.box(16.5f, 10.2f, 14, 31.5f, 11.4f, 77);
        r.sprite("chrome").noTint();
        for (float x : new float[]{19, 29}) r.box(x - .9f, 11.4f, 14, x + .9f, 13.0f, 106);
        r.sprite("paint_dark");
        for (float z = 18; z < 104; z += 7) r.box(16, 10.4f, z, 32, 11.4f, z + 2f);
        for (float z : new float[]{86, 102}) { r.box(16, 2, z, 18, 11, z + 2); r.box(30, 2, z, 32, 11, z + 2); r.box(16, 2, z, 32, 3.5f, z + 2); }
        // cart + mold tool
        float cz = lerp(46f, 92f, cartOut);
        r.push().translate(0, 0, cz - 46f);
        cart(r, p, act);
        r.pop();
    }

    private void cart(RenderCtx r, float p, boolean act) {
        float cure = act ? clamp((p - .14f) / .62f) : 0f;
        r.sprite("paint_yellow").noTint();
        r.box(17, 16.0f, 35, 31, 17.8f, 57);
        r.sprite("paint_dark");
        r.box(17, 17.8f, 35, 31, 18.6f, 36); r.box(17, 17.8f, 56, 31, 18.6f, 57);
        r.sprite("chrome");
        for (float z : new float[]{38, 54}) for (float x : new float[]{19, 29}) r.cylinder(0, x, 14.6f, z, 1.6f, 2.0f, 8);
        r.sprite("steel_bare").noTint();
        r.box(18.5f, 13.0f, 36.5f, 20f, 16, 38); r.box(28f, 13.0f, 36.5f, 29.5f, 16, 38);
        r.box(18.5f, 13.0f, 53f, 20f, 16, 54.5f); r.box(28f, 13.0f, 53f, 29.5f, 16, 54.5f);
        // mold tool: base block + curved layup + vacuum bag
        r.sprite("steel_bare").tint(0xFF565C68);
        r.box(18.5f, 17.8f, 37, 29.5f, 21, 55);
        r.sprite("carbon").tint(lerpColor(0xFFC9A472, 0xFF2A2B31, cure));
        r.cylinder(2, 24, 21f, 46, 5.6f, 17.4f, 14);
        r.sprite("carbon").tint(lerpColor(0xFFD8B484, 0xFF34353C, cure));
        for (float z : new float[]{40, 46, 52}) r.cylinder(2, 24, 21f, z, 5.9f, 1.0f, 14);
        if (act && p > .12f) {   // vacuum bag shrinks onto the part as pressure builds
            r.sprite("glass").tint(0x6090C8F0);
            r.cylinder(2, 24, 21f, 46, 6.6f - 0.5f * clamp((p - .14f) / .18f), 19f, 14);
            r.sprite("paint_yellow").noTint();
            r.box(17.6f, 17.8f, 36, 18.8f, 18.8f, 56); r.box(29.2f, 17.8f, 36, 30.4f, 18.8f, 56);
        }
        r.noTint();
    }

    // ============================================================ door
    private void door(RenderCtx r, float doorOpen, float lock) {
        float open = doorOpen * 100f;
        // hinge pillar (static)
        r.sprite("paint_dark").noTint();
        r.box(-3.5f, 8, 76, 1.5f, 48, 80.5f);
        r.sprite("chrome");
        r.cylinder(1, 2, 16, 81f, 2.2f, 7, 10); r.cylinder(1, 2, 40, 81f, 2.2f, 7, 10);
        r.push().rotate(1, -open, 2, 0, 81f);
        r.sprite("paint_dark").noTint();
        r.box(1.2f, 12, 81f, 9, 20, 85); r.box(1.2f, 36, 81f, 9, 44, 85);                // hinge arms
        r.sprite("steel_bare").tint(0xFFB5BDC9);
        r.cone(2, CX, CY, 83.2f, 21f, 21f, 4f, 28);                                       // door rim
        disc(r, CX, CY, 81.2f, 21f, -1, 28);                                              // inner face
        r.cone(2, CX, CY, 87.0f, 21f, 12f, 4f, 28);                                       // dome
        r.cone(2, CX, CY, 90.0f, 12f, 8f, 2f, 28);
        r.cylinder(2, CX, CY, 91.2f, 8f, 0.6f, 20);
        r.sprite("paint_dark").noTint();
        ring(r, CX, CY, 17.0f, 19.5f, 80.2f, 81.2f, 24);                                  // gasket seat
        r.sprite("rubber_black");
        ring(r, CX, CY, 17.4f, 19.2f, 79.8f, 80.8f, 24);                                  // rubber gasket
        // rib ring on the dome + handwheel
        r.sprite("paint_yellow");
        ring(r, CX, CY, 12f, 14f, 85.2f, 86.4f, 20);
        r.sprite("chrome");
        r.cylinder(2, CX, CY, 92.5f, 2.6f, 2.5f, 10);
        float hw = lock * 90f;
        r.push().rotate(2, hw, CX, CY, 0);
        for (int i = 0; i < 3; i++) r.push().rotate(2, i * 60f, CX, CY, 0).box(CX - 7.5f, CY - .9f, 93.0f, CX + 7.5f, CY + .9f, 94.2f).pop();
        r.sprite("red_button"); r.cylinder(2, CX + 7.4f, CY, 93.8f, 1.4f, 2.4f, 8); r.cylinder(2, CX - 7.4f, CY, 93.8f, 1.4f, 2.4f, 8);
        r.pop();
        r.noTint();
        r.pop();
    }

    // ============================================================ cabinet / gauge / screen
    private void cabinet(RenderCtx r, float pressure, float p, boolean act, float press) {
        float x0 = 49, x1 = 64, z0 = 57, z1 = 77;
        r.sprite("paint_navy").noTint();
        r.box(x0, 0, z0, x1, 40, z1);
        r.sprite("paint_dark");
        r.box(x0 - .4f, 0, z0 - .4f, x1 + .4f, 2, z1 + .4f);
        r.box(x0 - .4f, 38.5f, z0 - .4f, x1 + .4f, 40.4f, z1 + .4f);
        // vents on the side
        r.sprite("vent_grille").box(x1, 6, 62, x1 + .3f, 22, 72);
        // screen
        float sx0 = 51, sx1 = 62, sy0 = 24, sy1 = 36, sz = z1;
        r.sprite("paint_dark").box(sx0 - 1, sy0 - 1, sz, sx1 + 1, sy1 + 1, sz + .5f);
        r.sprite("control_screen").glow(true).box(sx0, sy0, sz + .5f, sx1, sy1, sz + .8f);
        cabinetLive(r, pressure, p, act, press);
        // pressure gauge
        float gx = 56, gy = 15.5f, gz = sz;
        r.sprite("chrome").cylinder(2, gx, gy, gz + .4f, 6.3f, .8f, 20);
        r.sprite("paint_white").noTint().cylinder(2, gx, gy, gz + 1.0f, 5.5f, .6f, 20);
        r.sprite("paint_dark");
        for (int i = 0; i <= 9; i++) {
            float ang = 135f - 270f * i / 9f;
            r.push().rotate(2, ang, gx, gy, 0).box(gx - .3f, gy + 3.7f, gz + 1.25f, gx + .3f, gy + 5.2f, gz + 1.45f).pop();
        }
        r.sprite("paint_red").box(gx - 3.8f, gy - 4.6f, gz + 1.25f, gx - 2.6f, gy - 4.2f, gz + 1.45f);
        r.sprite("paint_dark").noTint().box(61, 40.4f, 69, 63, 42, 71);
        r.sprite("paint_yellow").cylinder(2, 60.5f, 7, sz + .1f, 2.6f, .4f, 10);
    }

    /** What moves or lights up on the cabinet: cure curve, gauge needle, buttons and tower lamps (also drawn over the mesh). */
    private void cabinetLive(RenderCtx r, float pressure, float p, boolean act, float press) {
        float sx0 = 51, sx1 = 62, sy0 = 24, sy1 = 36, sz = 77, gx = 56, gy = 15.5f, gz = sz;
        // axes
        r.sprite("paint_white").glow(true).tint(0xFF9AA5B5);
        r.box(sx0 + 1, sy0 + 1.2f, sz + .8f, sx1 - .5f, sy0 + 1.6f, sz + 1.0f);
        r.box(sx0 + 1, sy0 + 1.2f, sz + .8f, sx0 + 1.4f, sy1 - 1, sz + 1.0f);
        int cols = 18;
        float pw = (sx1 - sx0 - 2.6f) / cols;
        for (int i = 0; i < cols; i++) {
            float q = (i + .5f) / cols;
            float t = tempCurve(q), pr = pressCurve(q);
            boolean past = act && q <= p;
            float xx = sx0 + 1.6f + i * pw;
            float ty = sy0 + 2.0f + t * 8f, py = sy0 + 2.0f + pr * 8f;
            r.sprite("paint_red").glow(true).tint(past ? 0xFFFF6A3A : 0xFF5A2A20).box(xx, ty, sz + .85f, xx + pw, ty + .9f, sz + 1.15f);
            r.sprite("paint_green").glow(true).tint(past ? 0xFF55FF77 : 0xFF22502C).box(xx, py, sz + .85f, xx + pw, py + .9f, sz + 1.2f);
        }
        if (act) {
            float cx = sx0 + 1.6f + p * (cols * pw);
            r.sprite("paint_white").glow(true).tint(0xFFFFFFFF).box(cx, sy0 + 1.4f, sz + .9f, cx + .45f, sy1 - 1, sz + 1.3f);
        }
        r.glow(false).noTint();
        float na = 135f - 270f * pressure;
        r.push().rotate(2, na, gx, gy, 0);
        r.sprite("red_button").box(gx - .35f, gy - 1.2f, gz + 1.5f, gx + .35f, gy + 4.6f, gz + 1.8f);
        r.pop();
        r.sprite("chrome").cylinder(2, gx, gy, gz + 1.9f, .9f, .6f, 8);
        // buttons + lights + e-stop
        r.sprite("paint_green").glow(act).tint(act ? 0xFF55FF55 : 0xFF2F5530).box(51.5f, 5.5f, sz, 54, 8, sz + .9f);
        r.sprite("paint_yellow").glow(false).tint(0xFFC09A00).box(55f, 5.5f, sz, 57.5f, 8, sz + .9f);
        r.sprite("red_button").glow(false).noTint().cylinder(2, 60.5f, 7, sz + .5f, 1.9f, 1.4f, 10);   // e-stop
        // tower light
        r.sprite("paint_green").glow(act && press < .05f).tint(act && press < .05f ? 0xFF55FF55 : 0xFF2F5530).box(61.2f, 42, 69.2f, 62.8f, 44, 70.8f);
        r.sprite("paint_yellow").glow(act && press > .05f).tint(act && press > .05f ? 0xFFFFD040 : 0xFF6A5A10).box(61.2f, 44, 69.2f, 62.8f, 46, 70.8f);
        r.sprite("paint_red").glow(false).tint(0xFF5A1818).box(61.2f, 46, 69.2f, 62.8f, 47.5f, 70.8f);
        r.glow(false).noTint();
    }

    static float pressCurve(float q) {
        if (q < .14f) return 0; if (q < .32f) return sm(.14f, .32f, q); if (q < .78f) return 1; if (q < .88f) return 1 - sm(.78f, .88f, q); return 0;
    }

    // ============================================================ vacuum pump skid + pipes
    private void pumpSkid(RenderCtx r, float time, boolean act, float press) {
        r.sprite("paint_dark").noTint();
        r.box(-12, 0, 14, 3, 2, 46);
        // motor (blue) with fins + fan cover
        r.sprite("paint_blue");
        r.cylinder(2, -7, 7, 38, 4.6f, 14, 14);
        r.sprite("paint_dark");
        for (float z : new float[]{33, 36, 39, 42}) r.cylinder(2, -7, 7, z, 4.9f, .8f, 14);
        r.box(-12.5f, 2, 44, -1.5f, 12, 46.5f);
        r.sprite("vent_grille").box(-11.5f, 3, 46.5f, -2.5f, 11, 46.8f);
        // crankcase
        r.sprite("paint_dark").box(-9.5f, 2, 17, -1, 11, 29);
        r.sprite("chrome").box(-9.5f, 10.6f, 17, -1, 11.4f, 29);
        float ang = act ? time * 300f : 0;
        // flywheel on the side
        r.sprite("cast_iron").noTint();
        r.push().rotate(0, ang, -11f, 7f, 23);
        r.cylinder(0, -11f, 7f, 23, 4.6f, 1.6f, 14);
        r.sprite("paint_yellow").box(-12.2f, 6.3f, 18.8f, -10.2f, 7.7f, 27.2f);
        r.pop();
        // glass cylinder with a visible piston
        float stroke = act ? (float) (Math.sin(time * 8) * .5 + .5) : 0.3f;
        r.sprite("glass").tint(0x70B0D8F0).cylinder(1, -5, 17, 23, 3.4f, 12, 12);
        r.sprite("chrome").noTint();
        r.cylinder(1, -5, 13.5f + stroke * 4.5f, 23, 3.0f, 2.2f, 12);
        r.cylinder(1, -5, 9.5f + stroke * 2.2f, 23, .9f, 5.6f, 8);
        r.sprite("paint_dark");
        r.cylinder(1, -5, 10.6f, 23, 3.9f, 1.0f, 12);
        r.cylinder(1, -5, 23.4f, 23, 3.9f, 1.2f, 12);
        // pipes: up from the cylinder head, back along z, across to the rear port of the vessel
        r.sprite("chrome").noTint();
        r.cylinder(1, -5, 28.5f, 23, 1.2f, 10, 8);
        r.cylinder(2, -5, 33.5f, 12.5f, 1.2f, 21, 8);
        r.box(-6.2f, 32.3f, 22f, -3.8f, 34.7f, 24f);
        r.cylinder(1, -5, 33.5f, 2.0f, 1.2f, 0.1f, 8);
        r.box(-6.2f, 32.3f, 1.0f, -3.8f, 34.7f, 3.0f);
        r.cylinder(0, 10, 33.5f, 2.0f, 1.2f, 30, 8);
        r.box(22.8f, 32.3f, 1.0f, 25.2f, 34.7f, 3.0f);
        r.cylinder(2, CX, 33.5f, 2.6f, 1.2f, 5, 8);
        r.cylinder(1, CX, 31f, 2.0f, 1.2f, 5, 8);
        r.cylinder(2, CX, 28.5f, 3.2f, 1.2f, 3, 8);
        // flanges + red valve wheels
        r.sprite("paint_dark");
        for (float z : new float[]{18, 6}) r.cylinder(2, -5, 33.5f, z, 2.0f, 1.0f, 10);
        for (float x : new float[]{4, 16}) r.cylinder(0, x, 33.5f, 2.0f, 2.0f, 1.0f, 10);
        r.sprite("paint_dark").box(-6.5f, 25.5f, 21.5f, -3.5f, 29.5f, 24.5f);
        r.sprite("red_button").noTint();
        r.cylinder(1, -5, 30.6f, 23, 2.4f, .8f, 8);
        r.sprite("chrome").box(-5.2f, 29.5f, 22.8f, -4.8f, 30.6f, 23.2f);
        r.sprite("paint_dark").box(3.5f, 31.5f, 0.5f, 6.5f, 35.5f, 3.5f);
        r.sprite("red_button").cylinder(1, 5, 36.2f, 2.0f, 2.4f, .8f, 8);
        pumpLight(r, act);
    }

    private void pumpLight(RenderCtx r, boolean act) {
        // pump pulse indicator light
        r.sprite("paint_green").glow(act).tint(act ? 0xFF55FF55 : 0xFF2F5530).box(-2.5f, 11.4f, 18, -1.5f, 12.4f, 19);
        r.glow(false).noTint();
    }

    // ============================================================ stacks + steam
    private void stacks(RenderCtx r, float time, boolean act, float vent, float press) {
        r.sprite("chrome").noTint();
        for (float z : new float[]{27, 35}) {
            r.cylinder(1, CX, 48.8f, z, 1.5f, 6, 8);
            r.sprite("paint_dark").cylinder(1, CX, 52f, z, 2.1f, 1f, 8);
            r.sprite("chrome");
        }
        steam(r, time, act, vent, press);
    }

    private void steam(RenderCtx r, float time, boolean act, float vent, float press) {
        float intensity = !act ? 0f : vent > 0 ? 1f : press > .05f ? .5f : 0.12f;
        if (intensity <= 0f) return;
        r.sprite("glass");
        for (int s = 0; s < 2; s++) {
            float z = s == 0 ? 27 : 35;
            for (int k = 0; k < 5; k++) {
                float ph = (time * .7f + k / 5f + s * .37f) % 1f;
                float y = 53f + ph * 15f, sz = 2f + ph * 3.4f;
                int a = (int) ((1 - ph) * 0.55f * intensity * 255);
                if (a < 6) continue;
                float dx = (float) Math.sin(time * 2 + k * 1.7 + s) * ph * 2.2f;
                r.tint(a << 24 | 0xF0F4FA);
                r.box(CX + dx - sz / 2, y, z - sz / 2, CX + dx + sz / 2, y + sz, z + sz / 2);
            }
        }
        r.noTint();
    }
}
