/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.launch;

import net.indcomplex.campus.Campus;
import net.indcomplex.campus.Preset;
import net.indcomplex.campus.Presets;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.Looks;
import net.indcomplex.construct.Plans;
import net.indcomplex.core.Checks;
import net.indcomplex.space.Kits;
import net.indcomplex.space.SpaceData;
import net.indcomplex.space.site.Assembly;
import net.indcomplex.space.site.SiteNumbers;
import net.indcomplex.space.site.Tower;
import net.indcomplex.turnkey.Placed;
import net.indcomplex.turnkey.Spot;
import net.indcomplex.turnkey.Spots;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;

final class LaunchCheck {
    private LaunchCheck() {}

    private static final String[] PIECES = {"launch_control", "launch_test", "launch_heron", "launch_ground", "launch_anvil", "launch_power"};
    private static final String OWNER = "turnkey-check";

    static void init() {
        Checks.add("turnkey_launch", r -> {
            ServerLevel lv = r.server.overworld();
            for (String id : PIECES) {
                Catalogue.Piece p = Catalogue.piece(id);
                if (!r.check(id + " is on the price list", p != null)) continue;
                r.check(id + " has its four looks", Looks.of(id).size() == 4, Looks.of(id).size());
                for (int style : Looks.of(id)) for (int rot = 0; rot < 4; rot++) {
                    Plans.Plan plan = Plans.piece(lv, p, 0, style, rot, 0, 0, 64);
                    if (!r.check(id + " " + Looks.name(style) + " can be planned", plan != null)) continue;
                    int blocked = 0;
                    for (Spot s : Spots.of(id, style)) {
                        if (s.auto()) continue;   // 043: Rooms finds its place
                        Placed at = Spots.place(p, 0, 0, style, rot, 0, 0, 64, s);
                        for (BlockPos q : BlockPos.betweenClosed(at.min(), at.max())) {
                            BlockState b = plan.blocks.get(q);
                            if (b != null && !b.isAir()) blocked++;
                        }
                    }
                    r.check(id + " " + Looks.name(style) + " turn " + rot + " leaves every spot empty", blocked == 0, blocked);
                }
            }
            Preset pre = Presets.get(LaunchOrder.SITE_ANVIL);
            if (r.check("the launch layouts are read", pre != null && Presets.get(LaunchOrder.SITE) != null))
                for (int front = 0; front < 4; front++) rules(r, pre, front);
            r.done();
        });
    }

    /** places every spot of the whole site as the order would and asks the space rules themselves */
    private static void rules(Checks.Report r, Preset pre, int front) {
        Map<String, BlockPos> at = new HashMap<>();
        Map<String, String> item = new HashMap<>();
        int side = pre.parcel().side;
        for (Preset.Part part : pre.pieces()) {
            Catalogue.Piece p = Catalogue.piece(part.piece());
            if (p == null) continue;
            int[] c = Campus.turn(part.x(), part.z(), side, front);
            int style = Looks.of(part.piece()).isEmpty() ? 0 : Looks.of(part.piece()).get(0);
            for (Spot s : Spots.of(part.piece(), style)) {
                if (s.auto()) continue;
                Placed pl = Spots.place(p, 0, 0, style, (part.rot() + front) & 3, c[0], c[1], 64, s);
                at.put(s.id(), pl.min());
                item.put(s.id(), s.item().substring(s.item().indexOf(':') + 1));
            }
        }
        SpaceData d = new SpaceData();
        for (var e : at.entrySet())
            if (e.getKey().startsWith("heron_") || e.getKey().startsWith("anvil_") || e.getKey().startsWith("test_d") || e.getKey().equals("test_tank"))
                d.addPiece(e.getValue(), item.get(e.getKey()), Direction.NORTH, OWNER);
        BlockPos heron = at.get("heron_mount"), anvil = at.get("anvil_mount"), test = at.get("test_deflector_a");
        if (!r.check("front " + front + ": the mounts and deflectors have spots", heron != null && anvil != null && test != null)) return;
        for (Assembly.Need n : Assembly.needs(d, heron, OWNER, Kits.HERON)) r.check("front " + front + ": Heron has " + n.label(), n.ok(), n.have());
        for (Assembly.Need n : Assembly.needs(d, anvil, OWNER, net.indcomplex.space.Big.ANVIL)) r.check("front " + front + ": Anvil has " + n.label(), n.ok(), n.have());
        r.check("front " + front + ": the Anvil tower can launch and catch", Tower.problem(d, anvil, OWNER).isEmpty(), Tower.problem(d, anvil, OWNER));
        BlockPos b = at.get("test_deflector_b"), tank = at.get("test_tank");
        double apart = Math.hypot(test.getX() - b.getX(), test.getZ() - b.getZ());
        r.check("front " + front + ": test deflectors and tank", apart >= SiteNumbers.TEST_MIN && apart <= SiteNumbers.TEST_MAX
                && Math.hypot(tank.getX() - (test.getX() + b.getX()) / 2.0, tank.getZ() - (test.getZ() + b.getZ()) / 2.0) <= SiteNumbers.TEST_TANK, apart);
    }
}
