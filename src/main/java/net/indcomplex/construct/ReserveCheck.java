/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.construct;

import net.indcomplex.construct.ConstructData.Site;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.EconData;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class ReserveCheck {
    private ReserveCheck() {}
    private static final int AT = 62_016, W = 112;
    private static final UUID ID = UUID.fromString("00000000-0000-4000-8000-000000000423");

    static void run(Checks.Report r) {
        ServerLevel lv = r.server.overworld();
        for (int x = AT >> 4; x < AT + W >> 4; x++) for (int z = AT >> 4; z < AT + W >> 4; z++) lv.setChunkForced(x, z, true);
        r.after(60, () -> {
            var p = FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(ID, "ReserveCheck"));
            Claim c = new Claim(Claim.Kind.DEED, -4030);
            c.x0 = AT; c.z0 = AT; c.x1 = AT + W - 1; c.z1 = AT + W - 1; c.owner = ID; c.ownerName = "ReserveCheck";
            PropertyData.get(lv).deeds.add(c);
            ConstructData live = ConstructData.get(lv);
            EconData ed = EconData.get(r.server);
            Map<BlockPos, BlockState> was = new HashMap<>();
            int g0 = Plans.ground(lv, AT + 56, AT + 56);
            for (int x = AT; x < AT + W; x++) for (int z = AT; z < AT + W; z++) for (int y = g0 - 20; y < g0 + 100; y++) { BlockPos q = new BlockPos(x, y, z); BlockState b = lv.getBlockState(q); if (!b.isAir()) was.put(q, b); }
            try {
                ed.add(ID, 1_000_000 - ed.balance(ID), "check", 0);
                String firm = GroundCheck.Trial.firm();
                Catalogue.Firm f = Catalogue.firm(firm);
                var res = Jobs.order(p, firm, "launch_ground", 0, 0, 1, AT + 56, AT + 56, true, true);
                if (!r.check("a reserve is built", res.error() == null, res.error())) return;
                Site g = res.site();
                for (String what : new String[]{"launch_heron", "launch_anvil"}) {
                    Catalogue.Piece piece = Catalogue.piece(what);
                    Site s = new Site();
                    s.what = what; s.rot = g.rot; s.cx = g.cx; s.cz = g.cz;
                    var before = Jobs.start(p, f, s, Plans.piece(lv, piece, 0, 0, g.rot, g.cx, g.cz, g.floorY), 0, 1, null, true, false, "");
                    r.check("the fault is reproduced: the reserve's own paving stopped a " + what, before.error() != null, before.error());
                }
                BlockPos on = new BlockPos(g.cx + 5, g.floorY + 1, g.cz + 5);
                for (Block b : new Block[]{Blocks.CHEST, Blocks.OAK_PLANKS}) {
                    lv.setBlock(on, b.defaultBlockState(), 18);
                    res = Jobs.order(p, firm, "launch_heron", 0, 0, 0, g.cx + 7, g.cz - 9, false, false);
                    r.check("his " + b.getName().getString() + " on the reserve still stops it, and it says what to do", res.error() != null && res.error().contains("1 x " + b.getName().getString()) && res.error().contains("press Order again") && lv.getBlockState(on).is(b), res.error());
                    lv.setBlock(on, Blocks.AIR.defaultBlockState(), 18);
                }
                long list = Catalogue.price(f, Catalogue.piece("launch_heron"), 0);
                long[] price = new long[2];
                String no = net.indcomplex.campus.CampusCheck.reserve(p, c.id, "launch_heron", firm, g.cx + 7, g.cz - 9, price);
                r.check("the site builders take it too, on the reserve", no.isEmpty() && price[1] == g.id && price[0] > 0 && price[0] <= list - Jobs.RESERVE, no + " " + price[0] + " list " + list);
                // stopped halfway, then ordered again
                res = Jobs.order(p, firm, "launch_heron", 0, 0, 0, g.cx + 7, g.cz - 9, false, false);
                if (!r.check("a pad is taken on the reserve", res.error() == null, res.error())) return;
                r.check("it snaps onto it, in its direction", res.site().cx == g.cx && res.site().cz == g.cz && res.site().rot == g.rot && res.site().x0b == g.x0b && res.site().z1b == g.z1b);
                r.check("$5,000 comes off", res.price() == list - 5_000 && ed.balance(ID) == 1_000_000 - res.price(), res.price() + " of " + list);
                Jobs.apply(lv, res.site(), res.site().pos.size() / 2);
                Jobs.cancel(p, res.site().id);
                r.check("stopped: the reserve is on the books again", live.sites.get(g.id) == g && g.done);
                ed.add(ID, 1_000_000 - ed.balance(ID), "check", 0);
                res = Jobs.order(p, firm, "launch_anvil", 0, 0, 3, g.cx - 20, g.cz + 20, false, false);
                if (!r.check("the other pad can be ordered there after that", res.error() == null, res.error())) return;
                // the server restarts
                ConstructData back = ConstructData.load(live.save(new net.minecraft.nbt.CompoundTag(), lv.registryAccess()), lv.registryAccess());
                Site s = back.sites.get(res.site().id);
                Jobs.cleanup(lv, res.site());
                live.sites.put(s.id, s);
                Jobs.apply(lv, s, s.pos.size());
                Jobs.finish(lv, s);
                Plans.Plan plan = Plans.piece(lv, Catalogue.piece("launch_anvil"), 0, 0, g.rot, g.cx, g.cz, g.floorY);
                int bad = 0;
                String first = "";
                for (var e : plan.blocks.entrySet()) if (!e.getValue().isAir() && lv.getBlockState(e.getKey()).getBlock() != e.getValue().getBlock() && bad++ == 0) first = e.getKey().toShortString() + " " + lv.getBlockState(e.getKey()) + " for " + e.getValue();
                r.check("the pad stands whole after a restart", bad == 0 && s.done, bad + " " + first);
                r.check("the reserve is used up", !live.sites.containsKey(g.id));
            } finally {
                for (Site s : new ArrayList<>(live.sites.values())) if (ID.equals(s.owner)) { Jobs.cleanup(lv, s); live.sites.remove(s.id); }
                live.setDirty();
                PropertyData.get(lv).deeds.remove(c);
                for (int x = AT; x < AT + W; x++) for (int z = AT; z < AT + W; z++) for (int y = g0 + 99; y >= g0 - 20; y--) { BlockPos q = new BlockPos(x, y, z); BlockState b = was.getOrDefault(q, Blocks.AIR.defaultBlockState()); if (lv.getBlockState(q) != b) lv.setBlock(q, b, 18); }
                for (int x = AT >> 4; x < AT + W >> 4; x++) for (int z = AT >> 4; z < AT + W >> 4; z++) lv.setChunkForced(x, z, false);
                r.done();
            }
        });
    }
}
