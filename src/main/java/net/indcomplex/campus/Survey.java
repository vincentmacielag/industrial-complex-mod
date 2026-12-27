/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.campus;

import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.property.Claim;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

final class Survey {
    private Survey() {}

    static void forget() {}

    static int columns(Order o) { return (o.x1 - o.x0 + 1) * (o.z1 - o.z0 + 1); }

    static int percent(Order o) {
        int cols = columns(o), chunks = chunks(o);
        return Math.min(99, o.cursor < cols ? o.cursor * 50 / cols : 50 + (o.cursor - cols) * 50 / chunks);
    }
    private static int chunks(Order o) { return ((o.x1 >> 4) - (o.x0 >> 4) + 1) * ((o.z1 >> 4) - (o.z0 >> 4) + 1); }

    static void step(Stepper.Run run, Order o) {
        if (o.flat() && !Flat.prepare(run.lv, o)) return;
        int cols = columns(o), w = o.x1 - o.x0 + 1;
        if (o.cursor < cols) {
            if (o.gen.length != cols) { o.gen = new int[cols]; o.cursor = 0; }
            while (o.cursor < cols && !run.spent()) {
                o.gen[o.cursor] = o.flat() ? net.indcomplex.construct.GroundWork.gen(run.lv, o.x0 + o.cursor % w, o.z0 + o.cursor / w) : Ground.gen(run.lv, o.x0 + o.cursor % w, o.z0 + o.cursor / w);
                o.cursor++;
            }
            if (o.cursor >= cols) floor(run, o);
            return;
        }
        if (o.flat() && o.look == null) { o.look = new Flat.Look(cols); o.cursor = cols; }   // also after a restart in the middle
        int cx0 = o.x0 >> 4, cz0 = o.z0 >> 4, across = (o.x1 >> 4) - cx0 + 1;
        while (o.cursor - cols < chunks(o) && !run.spent()) {
            int i = o.cursor - cols, cx = cx0 + i % across, cz = cz0 + i / across;
            if (!run.ready((cx << 4) - 16, (cz << 4) - 16, (cx << 4) + 31, (cz << 4) + 31)) return;
            if (o.claimKind == Claim.Kind.EXT && i == 0) {
                // a dock: the floor is the dock's deck layer (sea + 2, as the dock builder lays it), not whatever stands on it
                setFloor(run, o, ChunkGate.sea(run.lv) + 2);
            }
            chunk(run, o, cx, cz);
            o.cursor++;
        }
        if (o.cursor - cols >= chunks(o)) done(run, o);
    }

    /** One floor height for the whole site: the middle of the generator's ground, never under the sea. */
    private static void floor(Stepper.Run run, Order o) {
        if (o.flat()) { setFloor(run, o, Flat.floor(run.lv, o)); return; }
        int[] sorted = o.gen.clone();
        Arrays.sort(sorted);
        ConstructData.Site g = o.over > 0 ? ConstructData.get(run.lv).sites.get(o.over) : null;
        if (g != null) { setFloor(run, o, g.floorY); return; }
        setFloor(run, o, Math.max(sorted[sorted.length / 2], ChunkGate.sea(run.lv)));
    }
    static void setFloor(Stepper.Run run, Order o, int y) {
        o.floorY = y;
        for (Slot s : o.slots) {
            if (o.works()) { Works.floor(o, s); continue; }
            s.floorY = y;
            if (s.kind.equals("building") || s.kind.equals("foundation")) {
                var plan = Stepper.plan(run.lv, s);
                s.templateVersion = plan == null ? 0 : Work.version(plan);
            }
        }
    }

    private static void chunk(Stepper.Run run, Order o, int cx, int cz) {
        var lv = run.lv;
        Set<Long> logs = new HashSet<>();
        for (long l : o.logs) logs.add(l);
        boolean water = !o.preset.isEmpty() && Presets.get(o.preset) != null && Presets.get(o.preset).water();
        List<ConstructData.Site> built = new ArrayList<>();
        for (ConstructData.Site s : ConstructData.get(lv).sites.values())
            if (s.x1b >= o.x0 && s.x0b <= o.x1 && s.z1b >= o.z0 && s.z0b <= o.z1) built.add(s);
        ConstructData.Site over = o.over > 0 ? ConstructData.get(lv).sites.get(o.over) : null;
        Map<Long, net.minecraft.world.level.block.Block> ours = new HashMap<>();
        if (over != null) {
            built.remove(over);
            for (int k = 0; k < over.pos.size(); k++) ours.put(over.pos.get(k).asLong(), over.state.get(k).getBlock());
        }
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int x = Math.max(o.x0, cx << 4); x <= Math.min(o.x1, (cx << 4) + 15); x++)
            for (int z = Math.max(o.z0, cz << 4); z <= Math.min(o.z1, (cz << 4) + 15); z++) {
                int i = Work.index(o, x, z), g = o.gen[i];
                boolean hard = o.flat() && Flat.look(lv, o, x, z), tall = false;
                for (ConstructData.Site s : built) if (x >= s.x0b && x <= s.x1b && z >= s.z0b && z <= s.z1b) hard = true;
                if (water && g < ChunkGate.sea(lv) - 2) hard = true;
                Map<String, Integer> here = new HashMap<>(), high = new HashMap<>();
                int floor = o.works() ? Works.cutTo(o, x, z) : o.floorY;
                int bottom = Math.max(lv.getMinBuildHeight(), Math.min(g, floor == Integer.MAX_VALUE ? g : floor) - (o.flat() ? 12 : 4));
                for (int y = Ground.top(lv, x, z); y >= bottom; y--) {
                    BlockState s = lv.getBlockState(q.set(x, y, z));
                    if (s.isAir() || ours.get(q.asLong()) == s.getBlock()) continue;
                    if (o.works() && !o.water() && y >= Math.min(g, floor == Integer.MAX_VALUE ? g : floor) - 2 && s.getFluidState().is(net.minecraft.tags.FluidTags.WATER)) { hard = true; continue; }
                    String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
                    if (o.works() && Works.planted(lv, q, s)) { hard = true; continue; }
                    if (Ground.soft(s)) { if (y > g && s.getFluidState().isEmpty()) here.merge(id, 1, Integer::sum); continue; }
                    if (s.hasBlockEntity()) { hard = true; continue; }
                    if (s.is(BlockTags.LOGS)) {
                        if (!logs.contains(q.asLong())) {
                            if (s.is(BlockTags.OVERWORLD_NATURAL_LOGS)) for (BlockPos p : Ground.tree(lv, q.immutable())) logs.add(p.asLong());
                            q.set(x, y, z);
                        }
                        if (logs.contains(q.asLong())) here.merge(id, 1, Integer::sum); else hard = true;
                        continue;
                    }
                    if (Ground.earth(s)) {
                        if (y > g) { tall = true; high.merge(id, 1, Integer::sum); }
                        else if (y > floor) here.merge(id, 1, Integer::sum);
                    } else hard = true;
                }
                if (hard) { o.hard.set(i); continue; }
                if (tall) {
                    o.tall.set(i);
                    high.forEach((k, v) -> o.removals.merge("tall:" + k, v, Integer::sum));
                } else here.forEach((k, v) -> o.removals.merge(k, v, Integer::sum));
            }
        o.logs = logs.stream().mapToLong(Long::longValue).toArray();
    }

    static String wayIn(net.minecraft.server.level.ServerLevel lv, Order o) {
        if (o.works() || o.water()) return "";
        int sea = ChunkGate.sea(lv);
        String[] sides = {"south", "west", "north", "east"};
        for (Slot s : o.slots) {
            if (!s.kind.equals("road")) continue;
            int f = o.front & 3, x = (s.x0 + s.x1) / 2, z = (s.z0 + s.z1) / 2;
            if (f == 0 && s.z1 >= o.z1) z = o.z1; else if (f == 1 && s.x0 <= o.x0) x = o.x0; else if (f == 2 && s.z0 <= o.z0) z = o.z0; else if (f == 3 && s.x1 >= o.x1) x = o.x1; else continue;
            int g = o.gen[Work.index(o, x, z)], off = o.floorY - g;
            if (g < sea - 1) return "The road out on the " + sides[f] + " side ends at water. Turn the front to drive in and out.";
            if (Math.abs(off) > CrewRates.SLOPE) return "The road out on the " + sides[f] + " side ends " + Math.abs(off) + " blocks " + (off > 0 ? "above" : "below") + " the ground, too steep to drive. Turn the front.";
        }
        return "";
    }

    private static void done(Stepper.Run run, Order o) {
        if (o.flat()) { Flat.start(run.lv.getServer(), o); return; }
        o.state = Order.State.REVIEW;
        o.cursor = 0;
        o.waiting = "Waiting: look at what gets removed and the price, then press Confirm.";
        String left = Stepper.leftAlone(o);
        if (!left.isEmpty()) o.note = (o.note + " " + left).trim();
        String out = wayIn(run.lv, o);
        if (!out.isEmpty()) o.note = (o.note + " " + out).trim();
        if (net.indcomplex.land.DriveMove.find(run.lv, o.account.player(), Campus.boxes(o)) != null) o.note = (o.note + " A drive lies here: it is moved round the building, free.").trim();
        ServerPlayer p = run.lv.getServer().getPlayerList().getPlayer(o.account.player());
        if (p != null) p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Builders] The survey is finished. Open " + (net.indcomplex.turnkey.launch.LaunchOrder.launch(o) ? "Launch Site" : "Sites") + " on your tablet to see the price and confirm."));
    }
}
