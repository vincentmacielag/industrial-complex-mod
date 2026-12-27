/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.space.crew;

import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.client.space.SceneLayers;
import net.indcomplex.client.space.SpaceClient;
import net.indcomplex.client.space.render.big.BigRig;
import net.indcomplex.space.Big;
import net.indcomplex.space.Kits;
import net.indcomplex.space.SiteRec;
import net.indcomplex.space.Vehicle;
import net.indcomplex.space.crew.CrewInit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * The tall part of the crew gantry: a lattice tower above the placed block, up to the crew hatch of the rocket on the
 * nearest Launch Mount, with an access arm across to it. Only a picture: it places no blocks and has no collision, so a
 * gantry that already stands needs nothing done to it. It stops short under any block that is above the gantry.
 */
public final class GantryTower {
    private GantryTower() {}

    /** As Trip.mountFor: a mount further off than this is not this gantry's. */
    private static final int MOUNT_RANGE = 48, ARM_REACH = 20;
    /** The catch tower as drawn: its height, and how near its middle an arm may pass, blocks. */
    private static final double CATCH_TOWER_TALL = 80, CATCH_TOWER_WIDE = 3.4;
    /** Hatch height above the base of the standing rocket: the crew capsule on a Heron; the Argosy ship above its own base. */
    private static final double HERON_HATCH = 36, ARGOSY_HATCH = 18;

    private static final List<BlockPos> FOUND = new ArrayList<>();
    /** How many blocks tall each gantry is drawn, for clicks on its mast and for walking into it. */
    public static final java.util.Map<BlockPos, Integer> TALL = new java.util.HashMap<>();
    private static net.minecraft.client.multiplayer.ClientPacketListener foundIn;   // one join: forgotten after it
    private static int wait;

    /** Twice every two seconds: which gantry blocks are in loaded chunks near the player. */
    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel lv = mc.level;
        if (lv == null || mc.player == null) { FOUND.clear(); TALL.clear(); foundIn = null; return; }
        if (mc.getConnection() != foundIn) { FOUND.clear(); TALL.clear(); foundIn = mc.getConnection(); wait = 0; }
        if (lv.dimension() != Level.OVERWORLD || --wait > 0) return;
        wait = 40;
        FOUND.removeIf(p -> lv.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) != null);
        if (!SpaceClient.PIECES.values().stream().anyMatch(r -> r.piece().equals("launch_mount"))) return;
        int cx = mc.player.blockPosition().getX() >> 4, cz = mc.player.blockPosition().getZ() >> 4;
        for (int x = cx - 8; x <= cx + 8; x++) for (int z = cz - 8; z <= cz + 8; z++) {
            if (lv.getChunkSource().getChunkNow(x, z) == null) continue;
            LevelChunkSection[] sections = lv.getChunk(x, z).getSections();
            for (int s = 0; s < sections.length; s++) {
                // the palette says at once whether a section can hold one
                if (!sections[s].maybeHas(b -> b.is(CrewInit.GANTRY.get()))) continue;
                int base = lv.getSectionYFromSectionIndex(s) << 4;
                for (int i = 0; i < 4096; i++)
                    if (sections[s].getBlockState(i & 15, i >> 8, i >> 4 & 15).is(CrewInit.GANTRY.get()))
                        FOUND.add(new BlockPos((x << 4) + (i & 15), base + (i >> 8), (z << 4) + (i >> 4 & 15)));
            }
        }
    }

    static void draw(SceneLayers.View v) {
        ClientLevel lv = Minecraft.getInstance().level;
        if (lv == null || Minecraft.getInstance().getConnection() != foundIn || lv.dimension() != Level.OVERWORLD || !net.indcomplex.core.Lanes.on("moontrip")) return;
        for (BlockPos pos : FOUND) {
            boolean here = lv.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
            if (Vec3.atCenterOf(pos).distanceTo(v.camera()) > 320 || (here ? !lv.getBlockState(pos).is(CrewInit.GANTRY.get()) : !v.feed())) continue;
            BlockPos mount = null;
            double best = (double) MOUNT_RANGE * MOUNT_RANGE;
            for (SiteRec r : SpaceClient.PIECES.values())
                if (r.piece().equals("launch_mount") && r.pos().distSqr(pos) <= best) { mount = r.pos(); best = r.pos().distSqr(pos); }
            if (mount == null) continue;
            // boarding serves only the gantry owner's mounts and who owns the gantry is not sent here: with two owners' mounts in reach no arm is put out
            boolean mixed = false;
            String first = SpaceClient.PIECES.get(mount).owner();
            for (SiteRec r : SpaceClient.PIECES.values())
                if (r.piece().equals("launch_mount") && r.pos().distSqr(pos) <= (double) MOUNT_RANGE * MOUNT_RANGE && !r.owner().equals(first)) mixed = true;

            Vehicle heron = null, ship = null;
            for (Vehicle x : SpaceClient.VEHICLES.values()) {
                if (!x.mountPos.equals(mount) || x.restPos != null || x.state == Vehicle.State.FLYING || SpaceClient.flying(x.id)
                        || x.state == Vehicle.State.BUILDING && x.readyAt <= 0 && x.flights == 0) continue;
                if (Big.isShip(x)) ship = x;
                else if (Kits.HERON.equals(x.type)) heron = x;
            }
            double hatch = mount.getY() + 5 + (ship != null ? BigRig.shipLift(ship) + ARGOSY_HATCH : HERON_HATCH);
            int want = (int) Math.round(hatch - pos.getY()), height = Math.min(96, want);
            // under a roof or a tree: stop below it
            BlockPos.MutableBlockPos up = new BlockPos.MutableBlockPos();
            for (int y = 2; y <= height + 3; y++)
                if (!lv.getBlockState(up.setWithOffset(pos, 0, y, 0)).isAir()) { height = y - 4; break; }
            if (height < 3) { TALL.remove(pos); continue; }
            TALL.put(pos, height);

            double dx = mount.getX() - pos.getX(), dz = mount.getZ() - pos.getZ();
            double reach = Math.hypot(dx, dz) - (ship != null ? 2.6 : 1.1);
            boolean there = !mixed && (ship != null || heron != null) && height == want && reach >= 1 && reach <= ARM_REACH;
            float yaw = (float) Math.toDegrees(Math.atan2(dx, dz));
            // a catch tower between this one and the rocket: no arm goes through it, it is swung out on the far side
            SiteRec own = SpaceClient.PIECES.get(mount);
            BlockPos steel = own == null ? null : BigRig.towerBase(mount, own.owner());
            float aside = yaw + 90;
            if (there && steel != null && pos.getY() + height < steel.getY() + CATCH_TOWER_TALL) {
                double sx = steel.getX() - pos.getX(), sz = steel.getZ() - pos.getZ(), ux = Math.sin(Math.toRadians(yaw)), uz = Math.cos(Math.toRadians(yaw));
                double along = Math.max(0, Math.min(reach, sx * ux + sz * uz));
                if (Math.hypot(sx - ux * along, sz - uz * along) < CATCH_TOWER_WIDE) {
                    there = false;
                    aside = (float) Math.toDegrees(Math.atan2(-sx, -sz));
                }
            }
            var ps = v.pose();
            ps.pushPose();
            ps.translate(pos.getX() - v.camera().x, pos.getY() - v.camera().y, pos.getZ() - v.camera().z);
            int light = v.feed() ? v.light() : LevelRenderer.getLightColor(lv, pos.above(height));
            // no rocket to board: the arm is short and swung aside
            tower(new RenderCtx(ps, v.buffers(), light), height, there ? (float) reach : 2.5f, there ? yaw : aside);
            ps.popPose();
        }
    }

    /** Origin: the gantry block's lower north-west corner. height: the deck above it, blocks. arm: from the tower's middle, blocks. */
    static void tower(RenderCtx r, int height, float arm, float yaw) {
        float top = height * 16;
        r.noTint().glow(false);
        r.push().translate(8, 0, 8);
        // four legs, a ring every two blocks and one diagonal a face between them, inside the block's own footprint
        r.sprite("indcomplex:block/moontrip/yellow");
        for (int x = -6; x <= 4; x += 10) for (int z = -6; z <= 4; z += 10) r.box(x, 32, z, x + 2, top + 40, z + 2);
        for (float y = 32; y < top + 40; y += 32) {
            float rise = Math.min(32, top + 40 - y);
            float lean = (float) Math.toDegrees(Math.atan2(8, rise)), len = (float) Math.hypot(8, rise);
            for (int side = 0; side < 4; side++) {
                r.push().rotate(1, side * 90, 0, 0, 0);
                r.box(-4, y, 4.5f, 4, y + 1.2f, 6);
                r.translate(-4, y, 5.2f).rotate(2, -lean, 0, 0, 0).box(-0.6f, 0, -0.4f, 0.6f, len, 0.4f);
                r.pop();
            }
        }
        r.sprite("indcomplex:block/moontrip/steel").box(-2.5f, 32, -2.5f, 2.5f, top + 40, 2.5f);        // the lift guide
        r.sprite("indcomplex:block/moontrip/white").box(-4, top + 1, -4, 4, top + 24, 4);               // the lift car, parked at the top
        r.sprite("indcomplex:block/moontrip/dark").box(-12, top - 3, -12, 12, top, 12);                 // deck
        r.box(-9, top + 40, -9, 9, top + 43, 9);                                                        // roof
        r.sprite("indcomplex:block/moontrip/yellow");
        for (int side = 1; side < 4; side++) {
            r.push().rotate(1, side * 90, 0, 0, 0);
            r.box(-12, top + 13, 11, 12, top + 14.5f, 12).box(-12, top, 11, -10.5f, top + 14, 12).box(10.5f, top, 11, 12, top + 14, 12);
            r.pop();
        }
        r.sprite("indcomplex:block/moontrip/dark").box(-0.7f, top + 43, -0.7f, 0.7f, top + 66, 0.7f);    // lightning rod
        r.glow(true).sprite("paint_red").box(-1.5f, top + 66, -1.5f, 1.5f, top + 69, 1.5f);
        r.glow(false);
        // the access arm: a truss walkway with a boarding room at its end
        r.push().rotate(1, yaw, 0, 0, 0);
        float end = arm * 16;
        r.sprite("indcomplex:block/moontrip/dark").box(-7, top - 3, 8, 7, top, end);
        for (int s = -1; s <= 1; s += 2) {
            float x = s * 6.3f;
            r.sprite("indcomplex:block/moontrip/yellow");
            r.box(x - 0.8f, top + 19, 10, x + 0.8f, top + 21, end - 8);
            r.box(x - 0.8f, top - 14, 6, x + 0.8f, top - 12, end - 14);
            for (float z = 10; z < end - 12; z += 16) {
                float next = Math.min(16, end - 8 - z);
                r.box(x - 0.6f, top - 13, z, x + 0.6f, top + 20, z + 1.2f);
                float lean = (float) Math.toDegrees(Math.atan2(next, 32)), len = (float) Math.hypot(next, 32);
                r.push().translate(x, top - 13, z).rotate(0, lean, 0, 0, 0).box(-0.4f, 0, 0, 0.4f, len, 1).pop();
            }
        }
        if (arm > 3) {
            r.sprite("indcomplex:block/moontrip/white").box(-9, top - 3, end - 14, 9, top + 24, end - 2);
            r.sprite("indcomplex:block/moontrip/dark").box(-10, top + 24, end - 15, 10, top + 26, end - 1);
            r.box(-6, top, end - 2, 6, top + 21, end);                                                   // the seal against the hull
            r.glow(true).sprite("indcomplex:block/moontrip/screen");
            r.box(-9.4f, top + 12, end - 11, -9, top + 19, end - 5).box(9, top + 12, end - 11, 9.4f, top + 19, end - 5);
            r.glow(false);
        }
        r.pop().pop();
        r.noTint();
    }

    /** For mod-look: a tower and arm of an ordinary size (the block itself is the bottom two blocks). */
    static void preview(RenderCtx r) { tower(r, 14, 7, 180); }
}
