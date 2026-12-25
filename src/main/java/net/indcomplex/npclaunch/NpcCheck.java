/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.npclaunch;

import net.indcomplex.core.Checks;
import net.indcomplex.space.MissionProfile;
import net.indcomplex.space.Pose;
import net.indcomplex.space.Profiles;
import net.indcomplex.space.SpaceData;
import net.indcomplex.world.Canvas;
import net.indcomplex.world.Sites;
import net.indcomplex.world.WorldData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** /indc check npclaunch (a test world only: it builds three sites far out, and writes before/after block dumps). */
final class NpcCheck {
    private NpcCheck() {}

    static void run(Checks.Report r) throws Exception {
        var server = r.server;
        ServerLevel lv = server.overworld();
        int spaceBefore = SpaceData.get(server).pieces().size();

        // ---- the launch site, with a player's block where the block rocket stood and one where a tank would go
        Site a = build(lv, "launch_facility", 3000, 3000, Rotation.NONE);
        Canvas c = Equip.canvas(lv, a.site, a.lie);
        BlockPos mine = c.pos(16, 6, 67), spot = c.pos(73, 1, 75), vine = c.pos(31, 3, 20);
        lv.setBlock(mine, Blocks.STONE.defaultBlockState(), 3);
        lv.setBlock(spot, Blocks.COBBLESTONE.defaultBlockState(), 3);
        dump(lv, c, a, "npclaunch_before.json");
        lv.setBlock(vine, Blocks.VINE.defaultBlockState().setValue(net.minecraft.world.level.block.VineBlock.WEST, true), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        r.check("the standing site is found by its sign", a.found != null && a.found.equals(a.lie), a.found + " / " + a.lie);
        Equip.Done done = upgrade(server, a);
        r.check("mount and landing pad placed", done.mount != null && done.pad != null);
        r.check("8 pieces placed, the spot with a player's block left alone", done.at.size() == 8 && done.skipped == 1, done.at.size() + " skipped " + done.skipped);
        r.check("player's blocks kept", lv.getBlockState(mine).is(Blocks.STONE) && lv.getBlockState(spot).is(Blocks.COBBLESTONE));
        r.check("block rocket gone", lv.getBlockState(c.pos(18, 10, 63)).isAir(), lv.getBlockState(c.pos(18, 10, 63)));
        Canvas again = Equip.draw(lv, a.site, a.lie);
        a.site.build().accept(again);
        var twice = new Equip.Swap(lv, Equip.PLANS.get("launch_facility"), again);
        int steps = 1;
        long first = System.nanoTime();
        while (!twice.step(200_000L) && steps < 100_000) steps++;
        r.check("the swap runs in small steps, and again does nothing", steps > 1 && twice.out.cleared == 0 && twice.out.at.isEmpty(),
                steps + " steps, " + (System.nanoTime() - first) / 1_000_000 + " ms, cleared " + twice.out.cleared + " placed " + twice.out.at.size());
        dump(lv, c, a, "npclaunch_after.json");
        r.check("company pieces are not in the space records", SpaceData.get(server).pieces().size() == spaceBefore);

        var fake = FakePlayerFactory.getMinecraft(lv);
        BlockState m = lv.getBlockState(done.mount);
        r.check("mount is company owned", Company.at(lv, done.mount));
        var br = new BlockEvent.BreakEvent(lv, done.mount, m, fake);
        NeoForge.EVENT_BUS.post(br);
        r.check("breaking it is refused", br.isCanceled());
        r.check("it yields nothing", Block.getDrops(m, lv, done.mount, lv.getBlockEntity(done.mount)).isEmpty());
        r.check("it cannot be dug", m.getDestroyProgress(fake, lv, done.mount) == 0);

        ListTag pieces = new ListTag(), vehicles = new ListTag();
        NpcSites.addSites(server, pieces, vehicles);
        r.check("clients are sent the pieces and the rocket", pieces.size() >= 8 && vehicles.size() == 1, pieces.size() + " " + vehicles.size());
        {
            var dd = NpcSites.Data.get(server);
            CompoundTag copy = dd.sites.get(a.key).copy();
            BlockState was = lv.getBlockState(done.mount);
            lv.setBlock(done.mount, Blocks.AIR.defaultBlockState(), 3);
            NpcSites.prune(server, dd, copy);
            r.check("a mount taken away is forgotten", !copy.contains("mount") && copy.getList("pieces", 10).size() == done.at.size() - 1);
            lv.setBlock(done.mount, was, 3);
        }

        // ---- a launch, with the clock pushed by hand
        var d = NpcSites.Data.get(server);
        CompoundTag t = d.sites.get(a.key);
        Equip.Plan plan = Equip.PLANS.get("launch_facility");
        long now = lv.getGameTime();
        NpcSites.launches(server, d, a.key, t, plan, now);
        r.check("nobody near: nothing is scheduled", !t.contains("next") && NpcSites.RUNS.isEmpty());
        NpcSites.assumeNear = true;
        try {
            NpcSites.launches(server, d, a.key, t, plan, now);
            long next = t.getLong("next");
            r.check("first launch 2.5 to 7.5 minutes out", next - now >= 3000 && next - now <= 9000, next - now);
            WorldData.Entry entry = new WorldData.Entry("launch_facility", "Launch Facility", a.cx, a.cz);
            WorldData.get(lv).structures.add(entry);
            var list = NpcSites.launchSites(server);
            WorldData.get(lv).structures.remove(entry);
            r.check("map list names the site with its time", list.stream().anyMatch(x -> x.pos().equals(done.mount) && x.nextLaunchGameTime() == next && x.company().equals("Orbital Launch Services")));
            NpcSites.launches(server, d, a.key, t, plan, next - 2400);
            r.check("no flight before the countdown", NpcSites.RUNS.isEmpty());
            NpcSites.launches(server, d, a.key, t, plan, next - 200);
            var run = NpcSites.RUNS.get(a.key);
            r.check("countdown starts", run != null && run.flight != null && run.flight.startTick == next);
            long gap = t.getLong("next") - next;
            r.check("the next one 20 to 30 minutes later", gap >= 24000 && gap <= 36000, gap);
            ListTag flights = new ListTag();
            NpcSites.addFlights(flights);
            r.check("clients are sent the flight", flights.size() == 1);
            MissionProfile p = Profiles.get(run.flight.profile);
            var ev = p.events(run.flight);
            int touch = ev.stream().filter(e -> e.name().equals("booster_down")).mapToInt(MissionProfile.Event::tick).findFirst().orElse(-1);
            Pose up = p.poseAt(run.flight, 0, 600), down = p.poseAt(run.flight, 1, touch);
            r.check("it climbs", up.y() > done.mount.getY() + 50, up.y());
            r.check("the booster lands on the company pad", Math.hypot(down.x() - done.pad.getX() - 0.5, down.z() - done.pad.getZ() - 0.5) < 2 && Math.abs(down.y() - done.pad.getY()) < 3, down.x() + " " + down.y() + " " + down.z());
            long end = run.flight.startTick + ev.get(ev.size() - 1).tick();
            NpcSites.step(server, a.key, run, done.mount, end);
            r.check("then the booster rests on the pad", run.flight == null && done.pad.equals(run.vehicle.restPos));
            NpcSites.step(server, a.key, run, done.mount, end + 2000);
            r.check("then it is taken away", run.vehicle == null);
            NpcSites.step(server, a.key, run, done.mount, end + 9000);
            r.check("then a new rocket stands on the mount", NpcSites.RUNS.isEmpty());
        } finally {
            NpcSites.assumeNear = false;
            NpcSites.RUNS.clear();
        }
        r.check("no player's flight or piece was touched", SpaceData.get(server).pieces().size() == spaceBefore && SpaceData.get(server).flights.values().stream().noneMatch(f -> f.owner.startsWith("npc:")));
        var sweep = new Equip.Weeds(lv, a.site, c, a.lie);
        long worst = 0; boolean over = false;
        for (int i = 0; i < 4000 && !over; i++) { long t0 = System.nanoTime(); over = sweep.step(2_000_000L); worst = Math.max(worst, System.nanoTime() - t0); }
        r.check("wild vine swept off the walls", over && lv.getBlockState(vine).isAir(), sweep.removed + " removed, worst step " + worst / 1_000_000 + " ms");

        // ---- the mills, turned
        for (String[] want : new String[][] {{"steel_mill", "7"}, {"aluminum_smelter", "10"}}) {
            boolean steel = want[0].equals("steel_mill");
            Site b = build(lv, want[0], steel ? 3400 : 3800, 3000, steel ? Rotation.CLOCKWISE_90 : Rotation.CLOCKWISE_180);
            r.check(want[0] + " found by its sign, turned", b.found != null && b.found.equals(b.lie), b.found + " / " + b.lie);
            Equip.Done e = upgrade(server, b);
            r.check(want[0] + " machines placed", e.machines == Integer.parseInt(want[1]) && e.skipped == 0, e.machines + " skipped " + e.skipped);
            Canvas cb = Equip.canvas(lv, b.site, b.lie);
            BlockPos at = null;
            for (BlockPos p : BlockPos.betweenClosed(b.lie.x0(), b.lie.baseY() + 1, b.lie.z0(), b.lie.x0() + cb.ww(), b.lie.baseY() + 1, b.lie.z0() + cb.wd()))
                if (Company.owned(lv.getBlockState(p))) { at = p.immutable(); break; }
            BlockPos part = null;
            for (BlockPos p : BlockPos.betweenClosed(b.lie.x0(), b.lie.baseY() + 1, b.lie.z0(), b.lie.x0() + cb.ww(), b.lie.baseY() + 2, b.lie.z0() + cb.wd()))
                if (lv.getBlockState(p).getBlock() instanceof net.indcomplex.machine.MachinePartBlock && Company.at(lv, p)) { part = p.immutable(); break; }
            r.check(want[0] + " machine: its filler cells are company property too", part != null, part);
            r.check(want[0] + " machine: automation links ignore it", at != null && !net.indcomplex.automation.Links.isMachine(lv, at), at);
            boolean shut = at != null && lv.getCapability(Capabilities.ItemHandler.BLOCK, at, null) == null
                    && lv.getBlockEntity(at) instanceof net.indcomplex.machine.MultiblockBlockEntity mb && mb.animActive()
                    && Block.getDrops(lv.getBlockState(at), lv, at, mb).isEmpty();
            r.check(want[0] + " machine: looks busy, no automation, no yield", shut, at);
            d.sites.remove(b.key);
        }
        d.sites.remove(a.key);
        d.setDirty();
        r.done();
    }

    private record Site(String key, Sites.Site site, Equip.Lie lie, Equip.Lie found, int cx, int cz) {}

    private static Site build(ServerLevel lv, String id, int x, int z, Rotation rot) {
        Sites.Site s = Sites.get(id);
        BlockPos at = Sites.placeLive(lv, s, x, z, rot, 77L, null);
        boolean side = rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90;
        Equip.Lie lie = new Equip.Lie(x - (side ? s.sz() : s.sx()) / 2, at.getY(), z - (side ? s.sx() : s.sz()) / 2, rot);
        return new Site(id + "@" + x + "," + z, s, lie, Equip.find(lv, s, Equip.PLANS.get(id), x, z), x, z);
    }

    private static Equip.Done upgrade(net.minecraft.server.MinecraftServer server, Site a) {
        ServerLevel lv = server.overworld();
        Canvas c = Equip.draw(lv, a.site, a.lie);
        long t0 = System.nanoTime();
        a.site.build().accept(c);
        long t1 = System.nanoTime();
        Equip.Done done = NpcSites.finish(server, a.key, a.site, Equip.PLANS.get(a.site.id()), a.lie, c);
        net.indcomplex.IndComplex.LOG.info("npclaunch {}: drawing {} ms (sliced in play), swap {} ms", a.site.id(), (t1 - t0) / 1_000_000, (System.nanoTime() - t1) / 1_000_000);
        return done;
    }

    private static void dump(ServerLevel lv, Canvas c, Site a, String file) throws Exception {
        Map<String, Integer> pal = new LinkedHashMap<>();
        List<Integer> out = new ArrayList<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = 0; x < c.ww(); x++) for (int z = 0; z < c.wd(); z++) for (int y = -1; y <= 64; y++) {
            BlockState s = lv.getBlockState(p.set(a.lie.x0() + x, a.lie.baseY() + y, a.lie.z0() + z));
            if (s.isAir()) continue;
            String txt = net.minecraft.commands.arguments.blocks.BlockStateParser.serialize(s);
            out.add(x); out.add(y + 1); out.add(z); out.add(pal.computeIfAbsent(txt, k -> pal.size()));
        }
        StringBuilder b = new StringBuilder("{\"palette\":[");
        for (String k : pal.keySet()) b.append('"').append(k).append("\",");
        b.setCharAt(b.length() - 1, ']');
        b.append(",\"blocks\":").append(out.toString().replace(" ", "")).append('}');
        Files.writeString(Path.of(file), b);
    }
}
