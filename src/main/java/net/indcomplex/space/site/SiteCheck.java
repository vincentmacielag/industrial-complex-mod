/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.site;

import net.indcomplex.construct.Catalogue;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Prices;
import net.indcomplex.space.Kits;
import net.indcomplex.space.SpaceData;
import net.indcomplex.space.Vehicle;
import net.indcomplex.space.civil.SiteRefund;
import net.indcomplex.space.civil.SpacePlans;
import net.indcomplex.space.civil.SpaceStates;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** "/indc check space", the SITE points. Uses throw-away records only: the world and the save are not touched. */
public final class SiteCheck {
    private SiteCheck() {}

    private static final String[] PIECES = {"launch_mount", "landing_pad", "flight_console", "tracking_dish", "propellant_tank", "flame_deflector", "tower_section", "catch_arm"};
    private static final String[] SITES = {"hop_site", "orbit_site", "test_site", "mission_control", "catch_tower"};

    public static void run(Checks.Report r) {
        for (String id : PIECES) r.check("site: list price of " + id, Prices.base("indcomplex:" + id) > 0);
        for (String id : SiteNumbers.ATLAS) r.check("site: Atlas can price " + id, Assembly.atlasPrice(id) > 0);
        for (String id : SITES) plan(r, id);
        landSold(r);
    }

    private static boolean piece(BlockState s) { return s.getBlock() instanceof PieceBlock; }

    /** One finished site: its blocks, its price, the flying rules in four rotations, and break-then-cancel. */
    private static void plan(Checks.Report r, String id) {
        Map<BlockPos, String> spec = new java.util.LinkedHashMap<>();
        SpacePlans.build(id, (x, y, z, b) -> spec.put(new BlockPos(x, y, z), b));
        List<BlockPos> pos = new ArrayList<>(spec.keySet());
        List<BlockState> state = new ArrayList<>();
        List<String> unread = new ArrayList<>();
        long inside = 0;
        for (BlockPos p : pos) {
            BlockState s = SpaceStates.of(spec.get(p));
            state.add(s);
            if (s.isAir() && !spec.get(p).equals("air")) unread.add(spec.get(p));
            if (piece(s)) inside += Prices.base(BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString());
        }
        r.check("site: every block of " + id + " exists", unread.isEmpty(), unread);

        Catalogue.Piece c = Catalogue.piece("space_" + id);
        if (!r.check("site: " + id + " is in the construction planner", c != null && c.tpl().equals("space:" + id))) return;
        for (Catalogue.Firm f : Catalogue.firms())
            if (f.facilities()) r.check("site: " + f.id() + " does not sell " + id + " for less than the pieces in it",
                    Catalogue.price(f, c, 0) >= inside, Catalogue.price(f, c, 0) + " < " + inside);

        Map<BlockPos, BlockState> world = new HashMap<>();
        for (int i = 0; i < pos.size(); i++) world.put(pos.get(i), state.get(i));
        java.util.function.Function<BlockPos, BlockState> look = p -> world.getOrDefault(p, Blocks.AIR.defaultBlockState());
        r.check("site: " + id + " cancelled untouched loses nothing", SiteRefund.gone(look, pos, state, pos.size()) == 0);
        for (BlockPos p : pos) if (piece(look.apply(p))) world.remove(p);
        r.check("site: " + id + " cancelled after its pieces were carried off takes their price off",
                SiteRefund.gone(look, pos, state, pos.size()) >= inside);
        r.check("site: " + id + " cancelled before anything was placed takes nothing off", SiteRefund.gone(look, pos, state, 0) == 0);

        if (id.equals("hop_site") || id.equals("orbit_site")) {
            String type = id.equals("hop_site") ? Kits.CRICKET : Kits.HERON, owner = "p:check";
            for (int rot = 0; rot < 4; rot++) {
                SpaceData d = new SpaceData();
                BlockPos mount = null;
                for (int i = 0; i < pos.size(); i++) {
                    if (!(state.get(i).getBlock() instanceof PieceBlock b)) continue;
                    BlockPos p = pos.get(i);
                    BlockPos q = switch (rot) {
                        case 1 -> new BlockPos(-p.getZ(), p.getY(), p.getX());
                        case 2 -> new BlockPos(-p.getX(), p.getY(), -p.getZ());
                        case 3 -> new BlockPos(p.getZ(), p.getY(), -p.getX());
                        default -> p;
                    };
                    d.addPiece(q, b.piece, Direction.NORTH, owner);
                    if (b.piece.equals("launch_mount")) mount = q;
                }
                boolean ok = mount != null;
                if (ok) for (Assembly.Need n : Assembly.needs(d, mount, owner, type)) ok &= n.ok();
                r.check("site: " + id + " turned " + rot * 90 + " degrees has all its launch pieces in range", ok);
            }
        }
    }

    /** Land sold, mount broken and company closed: the rocket record stays with its owner and nothing in it changes. */
    private static void landSold(Checks.Report r) {
        SpaceData d = new SpaceData();
        String seller = "b:check-seller", buyer = "p:check-buyer";
        BlockPos first = new BlockPos(0, 70, 0), second = new BlockPos(400, 70, 0);
        d.addPiece(first, "launch_mount", Direction.NORTH, seller);
        Vehicle v = new Vehicle();
        v.owner = seller;
        v.mountPos = first;
        v.bought.putInt(Kits.ENGINE, 1);
        v.oxygen = 2;
        d.vehicles.put(v.id, v);
        CompoundTag before = v.save().copy();
        before.remove("mount");

        r.check("site: a mount holding your rocket is protected", Assembly.holds(d, first, seller));
        d.setPieceOwner(first, buyer);
        r.check("site: the new owner of the land does not get the rocket", Assembly.claim(d, first, buyer) == null);
        r.check("site: the rocket of the seller is stored away", v.mountPos.equals(BlockPos.ZERO) && v.owner.equals(seller));
        r.check("site: the new owner can take the mount down", !Assembly.holds(d, first, buyer));
        d.addPiece(second, "launch_mount", Direction.NORTH, seller);
        r.check("site: the stored rocket comes back on the seller's next mount", Assembly.claim(d, second, seller) == v && v.mountPos.equals(second));
        d.removePiece(second);
        d.addPiece(first, "launch_mount", Direction.NORTH, seller);
        r.check("site: a rocket whose mount is gone moves to another mount of its owner", Assembly.claim(d, first, seller) == v);

        // a closed company: foundation moves its records to the last owner
        String heir = "p:check-heir";
        v.owner = heir;
        d.setPieceOwner(first, heir);
        r.check("site: after the company closes its last owner has the rocket", Assembly.claim(d, first, heir) == v);
        CompoundTag after = v.save().copy();
        after.remove("mount");
        after.putString("owner", seller);
        r.check("site: parts, orders and propellant are unchanged by all of that", after.equals(before), after + " / " + before);
    }
}
