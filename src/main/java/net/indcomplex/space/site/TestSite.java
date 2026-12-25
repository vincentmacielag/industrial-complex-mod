/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.site;

import net.indcomplex.space.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * The engine test site: two flame deflectors 4 to 16 blocks apart and a propellant tank. The spot between the deflectors is
 * where a rocket's engines are test fired; it clears the same penalty as the button on the mount.
 * Also the static fire stand exception: a stand near an own deflector on an own deed may run there.
 */
public final class TestSite {
    private TestSite() {}

    private static double flat(BlockPos a, BlockPos b) { return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ()); }

    /** The second deflector of the site this one belongs to, or null. */
    public static BlockPos partner(SpaceData d, BlockPos deflector, String owner) {
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (SiteRec r : d.pieces()) {
            if (!r.piece().equals("flame_deflector") || !r.owner().equals(owner) || r.pos().equals(deflector)) continue;
            double x = flat(r.pos(), deflector);
            if (x >= SiteNumbers.TEST_MIN && x <= SiteNumbers.TEST_MAX && Math.abs(r.pos().getY() - deflector.getY()) <= 3 && x < bd) { bd = x; best = r.pos(); }
        }
        return best;
    }
    public static BlockPos spot(BlockPos a, BlockPos b) { return new BlockPos(Math.floorDiv(a.getX() + b.getX(), 2), Math.min(a.getY(), b.getY()), Math.floorDiv(a.getZ() + b.getZ(), 2)); }
    private static boolean tank(SpaceData d, BlockPos spot, String owner) {
        for (SiteRec r : d.pieces())
            if (r.piece().equals("propellant_tank") && r.owner().equals(owner) && flat(r.pos(), spot) <= SiteNumbers.TEST_TANK) return true;
        return false;
    }

    /** "" when the site around this deflector is complete, else what is missing. */
    public static String problem(SpaceData d, BlockPos deflector, String owner) {
        if (!Assembly.on()) return Assembly.OFF;
        BlockPos other = partner(d, deflector, owner);
        if (other == null) return "A test site needs a second Flame Deflector " + SiteNumbers.TEST_MIN + " to " + SiteNumbers.TEST_MAX + " blocks from this one (Hartmann Machine Tools).";
        if (!tank(d, spot(deflector, other), owner)) return "A test site needs a Propellant Tank within " + SiteNumbers.TEST_TANK + " blocks (Hartmann Machine Tools).";
        return "";
    }

    static void handle(ServerPlayer p, SpaceData d, BlockPos pos, String owner, String act, CompoundTag data) {
        String msg = "";
        if (act.equals("testfire")) {
            msg = problem(d, pos, owner);
            Vehicle v = data.hasUUID("v") ? d.vehicles.get(data.getUUID("v")) : null;
            if (msg.isEmpty() && (v == null || Big.isShip(v) || !v.owner.equals(owner) || !Assembly.built(v) || v.state == Vehicle.State.FLYING))
                msg = "That rocket cannot be test fired: it must be built, on the ground and yours.";
            if (msg.isEmpty()) {
                msg = SpaceApi.launch.testFire(p, v.id, spot(pos, partner(d, pos, owner)));
                if (msg.isEmpty()) msg = "Test firing: stand back and watch.";
            }
        }
        CompoundTag t = new CompoundTag();
        t.putString("mode", "test");
        t.putBoolean("refresh", act.equals("refresh"));
        t.putString("msg", msg);
        t.putString("owner", OwnerKey.name(p.server, owner));
        t.putString("problem", problem(d, pos, owner));
        ListTag l = new ListTag();
        for (Vehicle v : d.vehiclesOf(owner)) {
            if (!Assembly.built(v) || v.state == Vehicle.State.FLYING || Big.isShip(v)) continue;
            CompoundTag c = new CompoundTag();
            c.putUUID("v", v.id);
            c.putString("name", (v.name.isEmpty() ? Assembly.typeName(v.type) : v.name) + ", " + v.flights + " flights");
            c.putBoolean("fired", v.staticFired);
            l.add(c);
        }
        t.put("vehicles", l);
        SpaceNet.send(p, new SpaceNet.MountState(pos, t));
    }

    /** True for a static fire stand near an own flame deflector on a deed (AeroGate lets it run there). */
    public static boolean standAllowed(ServerLevel lv, BlockPos stand) {
        if (lv != lv.getServer().overworld()) return false;
        var claim = net.indcomplex.property.PropertyData.get(lv).claimAt(stand.getX(), stand.getZ());
        if (claim == null || claim.kind != net.indcomplex.property.Claim.Kind.DEED) return false;
        String owner = OwnerKey.of(lv, stand);
        if (owner.isEmpty()) return false;
        for (SiteRec r : SpaceData.get(lv.getServer()).pieces())
            if (r.piece().equals("flame_deflector") && r.owner().equals(owner) && r.pos().distSqr(stand) <= SiteNumbers.STAND_EXCEPTION * SiteNumbers.STAND_EXCEPTION) return true;
        return false;
    }
}
