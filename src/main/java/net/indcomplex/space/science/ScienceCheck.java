/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.science;

import com.mojang.authlib.GameProfile;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Prices;
import net.indcomplex.factions.Nation;
import net.indcomplex.space.SpaceData;
import net.indcomplex.space.moon.MoonTravel;
import net.indcomplex.space.moon.terrain.MoonChunkGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.List;
import java.util.Random;
import java.util.UUID;

/** /indc check moonmis. Works on a copy of the science records and puts the old ones back at the end. */
final class ScienceCheck {
    private ScienceCheck() {}

    private static CompoundTag give(MinecraftServer s, String owner, UUID by, String tpl, String nation) {
        CompoundTag c = Board.offer(s, Contract.ALL.get(tpl), nation, new Random(5));
        c.putUUID("by", by);
        c.putInt("left", Contract.ALL.get(tpl).days() * Board.DAY);
        Board.active(s, owner).add(c);
        return c;
    }
    private static long owed(MinecraftServer s, String owner) { return SpaceData.get(s).bag(SpaceData.BAG_OWED).getLong(owner); }

    static void run(Checks.Report r) {
        MinecraftServer s = r.server;
        ServerLevel moon = s.getLevel(MoonTravel.MOON), earth = s.overworld();
        r.check("space records readable", Book.usable(s));
        r.check("moon there", moon != null);
        if (!Book.usable(s) || moon == null) { r.done(); return; }
        CompoundTag before = Book.root(s).copy();
        CompoundTag root = Book.root(s);
        for (String k : new java.util.ArrayList<>(root.getAllKeys())) root.remove(k);
        UUID ua = UUID.fromString("00000000-0000-4000-8000-00000000a041"), ub = UUID.fromString("00000000-0000-4000-8000-00000000b041");
        FakePlayer a = FakePlayerFactory.get(earth, new GameProfile(ua, "[MoonA]")), b = FakePlayerFactory.get(earth, new GameProfile(ub, "[MoonB]"));
        String oa = "p:" + ua, ob = "p:" + ub;
        try {
            for (String id : Samples.IDS) r.check("sample " + id, Samples.item(id) != net.minecraft.world.item.Items.AIR && Prices.base("indcomplex:" + id) > 0, "" + Prices.base("indcomplex:" + id));
            for (String id : Science.MADE) r.check("made " + id, Prices.base("indcomplex:" + id) > 0, "" + Prices.base("indcomplex:" + id));
            for (Contract.T t : Contract.ALL.values()) for (int i = 0; i < t.kinds(); i++) if (!t.good(i).equals("moon_data")) r.check(t.id() + " goods " + t.good(i), Science.item(t.good(i)) != net.minecraft.world.item.Items.AIR);
            r.check("15 or more templates on 4 steps", Contract.ALL.values().stream().filter(t -> !t.once()).count() >= 15 && Contract.ALL.values().stream().mapToInt(Contract.T::tier).distinct().count() == 4, "" + Contract.ALL.size());
            for (Places.Kind k : Places.Kind.values()) for (int i = 0; i < Explore.loot(k).length; i += 2) r.check("find " + Explore.loot(k)[i], Science.item((String) Explore.loot(k)[i]) != net.minecraft.world.item.Items.AIR);

            // places
            ListTag places = Places.all(s);
            r.check("24 places, all kinds, away from base sites", places.size() == 24 && places.stream().map(t -> ((CompoundTag) t).getString("kind")).distinct().count() == 8
                    && places.stream().noneMatch(t -> Places.baseGround(((CompoundTag) t).getInt("x"), ((CompoundTag) t).getInt("z")) || MoonRegions.fromSite(((CompoundTag) t).getInt("x"), ((CompoundTag) t).getInt("z")) > MoonRegions.EDGE));
            r.check("same seed, same places", Places.draw(77, List.of("x")).equals(Places.draw(77, List.of("x"))));
            r.check("every world has ice craters in the north", places.stream().allMatch(t -> !((CompoundTag) t).getString("kind").equals("ICE") || MoonRegions.polar(((CompoundTag) t).getInt("x"), ((CompoundTag) t).getInt("z"))));
            // one of each, built for real, then the ground is refused a second time
            for (Tag t : places) {
                CompoundTag c = (CompoundTag) t;
                if (c.getInt("n") != 0) continue;
                load(moon, c.getInt("x"), c.getInt("z"));
                int did = PlaceBuilder.tryBuild(moon, c);
                int x = c.getInt("x"), z = c.getInt("z"), rad = PlaceBuilder.radius(Places.kind(c));
                r.check("built " + c.getString("kind"), did == PlaceBuilder.BUILT, x + " " + z + " result " + did);
                r.check("not twice " + c.getString("kind"), !PlaceBuilder.untouched(moon, x, z, rad, 6));
                long[] logs = c.getLongArray("logs"), more = c.getLongArray("more");
                boolean pads = logs.length == (c.getString("kind").equals("OUTPOST") ? 3 : c.getString("kind").equals("TUBE") ? 2 : 1);
                for (long l : logs) pads &= moon.getBlockState(BlockPos.of(l)).is(Science.relic(RelicBlock.Kind.LOG).get());
                for (long l : more) pads &= moon.getBlockState(BlockPos.of(l)).is(Science.relic(RelicBlock.Kind.CRATE).get());
                int scenery = 0, inside = 0;
                for (BlockPos q : BlockPos.betweenClosed(x - rad - 2, Places.pos(c).getY() - 24, z - rad - 2, x + rad + 2, Places.pos(c).getY() + 14, z + rad + 2)) {
                    if (!moon.getBlockState(q).is(Science.SCENE.get())) continue;
                    scenery++;
                    if (Math.abs(q.getX() - x) <= rad + 1 && Math.abs(q.getZ() - z) <= rad + 1) inside++;
                }
                r.check("logs, crates and scenery at " + c.getString("kind"), pads && scenery >= 5, logs.length + " logs, " + (1 + more.length) + " crates, " + scenery + " scenery, " + (scenery - inside) + " outside the looked-at square");
                r.check("nothing outside the ground it looked at: " + c.getString("kind"), scenery == inside);
            }
            // a block of a player in the ground: refused
            CompoundTag dug = places.getCompound(places.size() - 1);
            load(moon, dug.getInt("x"), dug.getInt("z"));
            BlockPos put = new BlockPos(dug.getInt("x") + 3, MoonChunkGenerator.height(dug.getInt("x") + 3, dug.getInt("z")) + 1, dug.getInt("z"));
            boolean free = PlaceBuilder.untouched(moon, dug.getInt("x"), dug.getInt("z"), 8, 6);
            moon.setBlockAndUpdate(put, Blocks.OAK_PLANKS.defaultBlockState());
            r.check("one plank stops a place", free && !PlaceBuilder.untouched(moon, dug.getInt("x"), dug.getInt("z"), 8, 6), "free before " + free);
            moon.removeBlock(put, false);
            // finding: first finder is paid once, the crate is empty for the second
            CompoundTag first = places.getCompound(0);
            BlockPos at = Places.pos(first);
            a.setServerLevel(moon); b.setServerLevel(moon);
            a.moveTo(at.getX() + 2, at.getY(), at.getZ()); b.moveTo(at.getX() + 2, at.getY(), at.getZ());
            long m0 = owed(s, oa), n0 = owed(s, ob);
            Places.visit(a, moon); Places.visit(a, moon); Places.visit(b, moon);
            r.check("first finder paid once", owed(s, oa) - m0 == Places.FIRST_PAY, "" + (owed(s, oa) - m0));
            r.check("second finder logs it, no pay", owed(s, ob) == n0 && Places.known(s, ub, first));
            BlockPos crate = null;
            for (BlockPos q : BlockPos.betweenClosed(at.offset(-8, -4, -8), at.offset(8, 4, 8))) if (moon.getBlockState(q).is(Science.relic(RelicBlock.Kind.CRATE).get())) crate = q.immutable();
            r.check("crate stands", crate != null);
            a.getInventory().clearContent(); b.getInventory().clearContent();
            if (crate != null) { Explore.touch(a, crate, RelicBlock.Kind.CRATE); Explore.touch(a, crate, RelicBlock.Kind.CRATE); Explore.touch(b, crate, RelicBlock.Kind.CRATE); }
            r.check("find taken once", Board.has(a, Samples.ROCK_ID) == 4 && b.getInventory().isEmpty(), Board.has(a, Samples.ROCK_ID) + " rocks");

            // logs: every pad of a place once, then paid once; the old outpost holds air in its rooms only
            for (Tag t : places) {
                CompoundTag c = (CompoundTag) t;
                if (!c.getString("kind").equals("OUTPOST") || c.getInt("n") != 0) continue;
                long[] pads = c.getLongArray("logs");
                m0 = owed(s, oa);
                Places.log(s, ua).putLong("" + c.getInt("id"), 1);
                a.moveTo(BlockPos.of(pads[0]).getX(), BlockPos.of(pads[0]).getY(), BlockPos.of(pads[0]).getZ());
                if (!c.contains("by")) c.putString("by", "x");
                Explore.touch(a, BlockPos.of(pads[0]), RelicBlock.Kind.LOG); Explore.touch(a, BlockPos.of(pads[0]), RelicBlock.Kind.LOG); Explore.touch(a, BlockPos.of(pads[1]), RelicBlock.Kind.LOG);
                long two = owed(s, oa);
                Explore.touch(a, BlockPos.of(pads[2]), RelicBlock.Kind.LOG); Explore.touch(a, BlockPos.of(pads[2]), RelicBlock.Kind.LOG);
                r.check("all logs read: paid once", two == m0 && owed(s, oa) - m0 == Logs.PAY, two - m0 + " then " + (owed(s, oa) - m0));
                r.check("discoveries still count places only", Places.places(Places.log(s, ua)) == 2, Places.places(Places.log(s, ua)));
                BlockPos mid = Places.pos(c);
                r.check("air in the rooms, none outside", Places.air(moon, mid.offset(-6, 0, 2)) && Places.air(moon, mid.offset(6, 0, 2)) && Places.air(moon, mid.offset(0, 0, 2)) && !Places.air(moon, mid.offset(0, 0, 9)) && !Places.air(earth, mid.offset(-6, 0, 2)));
                a.getInventory().clearContent();
                BlockPos hut = BlockPos.of(c.getLongArray("more")[0]);
                Explore.touch(a, hut, RelicBlock.Kind.CRATE); Explore.touch(a, hut, RelicBlock.Kind.CRATE);
                r.check("the store crate has its own goods, once", Board.has(a, "water_canister") == 4 && !c.contains("taken"), Board.has(a, "water_canister") + "");
            }
            for (Places.Kind k : Places.Kind.values()) for (int n = 0; n < 3; n++) for (int i = 0; i < 3; i++) r.check("log " + k + n + i, Logs.text(k, n, i).length() > 20);

            // cores: one a patch
            int gx = MoonTravel.SITE.getX() + 100, gz = MoonTravel.SITE.getZ();
            moon.getChunk(gx >> 4, gz >> 4);
            BlockPos soil = new BlockPos(gx, moon.getHeight(Heightmap.Types.WORLD_SURFACE, gx, gz) - 1, gz);
            b.getInventory().clearContent();
            r.check("core drilled once a patch", FieldTools.core(b, moon, soil).isEmpty() && !FieldTools.core(a, moon, soil).isEmpty() && !b.getInventory().isEmpty());

            // offers and taking one
            a.setServerLevel(earth);
            ListTag offers = Board.offers(a, oa);
            r.check("offers for a new player", offers.size() >= 2, "" + offers.size());
            r.check("same list on a second look", offers.copy().equals(Board.offers(a, oa)));
            r.check("nobody else's account", !Board.accept(b, oa, offers.getCompound(0).getInt("id")).isEmpty());
            int id = 0;
            for (Tag t : offers) if (((CompoundTag) t).getString("tpl").equals("first_landing")) id = ((CompoundTag) t).getInt("id");
            r.check("first mission taken", Board.accept(a, oa, id).isEmpty());
            r.check("not a second time", !Board.accept(a, oa, id).isEmpty());
            a.setServerLevel(moon);
            m0 = owed(s, oa);
            Board.visit(a); Board.visit(a);
            r.check("first landing pays once", owed(s, oa) - m0 == 30_000, "" + (owed(s, oa) - m0));
            r.check("it opens the next missions", Board.offers(a, oa).stream().anyMatch(t -> ((CompoundTag) t).getString("tpl").equals("first_ice")) && Board.offers(a, oa).stream().noneMatch(t -> ((CompoundTag) t).getString("tpl").equals("first_landing")));

            String nation = Nation.list().get(0).id();
            // bring: goods, place and pay
            CompoundTag c = give(s, oa, ua, "soil", nation);
            a.getInventory().clearContent();
            a.getInventory().add(new ItemStack(Samples.item(Samples.SOIL_ID), 11));
            r.check("not from the Moon", !Board.handIn(a, oa, c.getInt("id")).isEmpty() && Board.has(a, Samples.SOIL_ID) == 11);
            // restart in between: the file is written and read again
            CompoundTag again = SpaceData.get(s).save(new CompoundTag(), s.registryAccess());
            r.check("records are in the file", again.toString().contains("\"soil\"") || again.toString().contains("tpl:\"soil\""));
            try {
                java.io.File f = java.io.File.createTempFile("moonmis", ".dat");
                net.minecraft.nbt.NbtIo.writeCompressed(again, f.toPath());
                CompoundTag kept = SpaceData.load(net.minecraft.nbt.NbtIo.readCompressed(f.toPath(), net.minecraft.nbt.NbtAccounter.unlimitedHeap()), s.registryAccess()).bag("science");
                f.delete();
                r.check("written, read and loaded: the same", kept.equals(Book.root(s)));
                for (String k : new java.util.ArrayList<>(Book.root(s).getAllKeys())) Book.root(s).remove(k);
                for (String k : kept.getAllKeys()) Book.root(s).put(k, kept.get(k));
            } catch (java.io.IOException x) { r.check("file written and read", false, x); }
            places = Places.all(s);
            c = Board.find(Board.active(s, oa), c.getInt("id"));
            a.setServerLevel(earth);
            r.check("old stock is refused", !Board.handIn(a, oa, c.getInt("id")).isEmpty() && Board.has(a, Samples.SOIL_ID) == 11);
            a.setServerLevel(moon);
            Board.visit(a);
            a.setServerLevel(earth);
            m0 = owed(s, oa);
            r.check("handed in", Board.handIn(a, oa, c.getInt("id")).isEmpty());
            r.check("8 taken, paid once", Board.has(a, Samples.SOIL_ID) == 3 && owed(s, oa) - m0 == c.getLong("pay"));
            r.check("second hand-in refused", !Board.handIn(a, oa, c.getInt("id")).isEmpty() && owed(s, oa) - m0 == c.getLong("pay") && Board.has(a, Samples.SOIL_ID) == 3);
            // survey: over a restart
            c = give(s, oa, ua, "near_survey", nation);
            m0 = owed(s, oa);
            a.setServerLevel(moon);
            for (int i = 0; i < 3; i++) {
                CompoundTag q = Board.find(Board.active(s, oa), c.getInt("id")).getList("pts", Tag.TAG_COMPOUND).getCompound(i);
                a.moveTo(q.getInt("x"), 70, q.getInt("z"));
                Board.visit(a);
                if (i == 1) Book.root(s).put("owners", Book.root(s).getCompound("owners").copy());
            }
            r.check("survey pays once", owed(s, oa) - m0 == c.getLong("pay"));
            // a company: one takes it, the partner does it, the company is paid once
            var biz = new net.indcomplex.business.BizData.Biz();
            biz.id = "moonmis_check"; biz.name = "Moonmis check";
            biz.members.put(ua, 0); biz.members.put(ub, 1);
            var firms = net.indcomplex.business.BizData.get(s);
            firms.biz.put(biz.id, biz);
            String co = "b:" + biz.id;
            try {
                r.check("both can work for the company", Board.owners(a).contains(co) && Board.owners(b).contains(co));
                c = give(s, co, ua, "near_survey", nation);
                m0 = owed(s, oa); n0 = owed(s, ob);
                for (Tag t : new java.util.ArrayList<>(c.getList("pts", Tag.TAG_COMPOUND))) { b.moveTo(((CompoundTag) t).getInt("x"), 70, ((CompoundTag) t).getInt("z")); Board.visit(b); Board.visit(a); }
                r.check("the company is paid once, nobody else", owed(s, co) == c.getLong("pay") && owed(s, oa) == m0 && owed(s, ob) == n0, "" + owed(s, co));
                c = give(s, co, ua, "near_survey", nation);
                r.check("a partner can't throw it away", !Board.drop(b, co, c.getInt("id")).isEmpty());
                firms.biz.remove(biz.id);
                Board.slow(s);
                r.check("company closed: it goes to who took it", Board.find(Board.active(s, oa), c.getInt("id")) != null && !Book.root(s).getCompound("owners").contains(co));
                Board.active(s, oa).clear();
            } finally { firms.biz.remove(biz.id); SpaceData.get(s).bag(SpaceData.BAG_OWED).remove(co); }
            n0 = owed(s, ob);
            // a new meteorite, once on that ground
            int fx = MoonTravel.SITE.getX() + 220, fz = MoonTravel.SITE.getZ() + 760;
            load(moon, fx, fz);
            r.check("meteorite falls on free ground only", PlaceBuilder.fresh(moon, fx, fz) && !PlaceBuilder.fresh(moon, fx, fz));
            // station
            c = give(s, oa, ua, "quake", nation);
            CompoundTag q = c.getList("pts", Tag.TAG_COMPOUND).getCompound(0);
            BlockPos sp = new BlockPos(q.getInt("x"), 90, q.getInt("z"));
            load(moon, sp.getX(), sp.getZ());
            moon.setBlockAndUpdate(sp, Science.relic(RelicBlock.Kind.STATION).get().defaultBlockState());
            Explore.stationSet(a, sp);
            CompoundTag st = Book.root(s).getCompound("stations").getCompound(Book.at(moon, sp));
            m0 = owed(s, oa);
            Explore.touch(a, sp, RelicBlock.Kind.STATION);
            r.check("station measures first", st.getInt("mid") == c.getInt("id") && owed(s, oa) == m0);
            st.putLong("done", 0);
            Explore.touch(b, sp, RelicBlock.Kind.STATION);
            r.check("a stranger can't read it", owed(s, oa) == m0 && owed(s, ob) == n0);
            Explore.touch(a, sp, RelicBlock.Kind.STATION); Explore.touch(a, sp, RelicBlock.Kind.STATION);
            r.check("station pays once", owed(s, oa) - m0 == c.getLong("pay"));
            moon.removeBlock(sp, false);
            // photo and probe
            c = give(s, oa, ua, "photo", nation);
            CompoundTag pl = places.getCompound(0);
            c.putInt("place", pl.getInt("id"));
            a.moveTo(pl.getInt("x") + 20, Places.pos(pl).getY(), pl.getInt("z"));
            m0 = owed(s, oa);
            FieldTools.snap(a, new net.minecraft.world.phys.Vec3(1, 0, 0));
            r.check("wrong way: no photo", owed(s, oa) == m0);
            FieldTools.snap(a, new net.minecraft.world.phys.Vec3(-1, 0, 0)); FieldTools.snap(a, new net.minecraft.world.phys.Vec3(-1, 0, 0));
            r.check("photo pays once", owed(s, oa) - m0 == c.getLong("pay"));
            // rescue: pod comes, goods all at once, pod goes
            c = give(s, oa, ua, "rescue", nation);
            q = c.getList("pts", Tag.TAG_COMPOUND).getCompound(0);
            load(moon, q.getInt("x"), q.getInt("z"));
            a.moveTo(q.getInt("x") + 40, 75, q.getInt("z"));
            Explore.pods(a, moon);
            r.check("pod came down", c.contains("pod") && moon.getBlockState(BlockPos.of(c.getLong("pod"))).is(Science.relic(RelicBlock.Kind.POD).get()));
            BlockPos pod = BlockPos.of(c.getLong("pod"));
            a.getInventory().clearContent();
            a.getInventory().add(new ItemStack(Science.item("liquid_oxygen"), 4));
            m0 = owed(s, oa);
            Explore.touch(a, pod, RelicBlock.Kind.POD);
            r.check("half the goods: nothing taken", owed(s, oa) == m0 && Board.has(a, "liquid_oxygen") == 4);
            a.getInventory().add(new ItemStack(Science.item("battery_pack"), 1));
            Explore.touch(a, pod, RelicBlock.Kind.POD); Explore.touch(a, pod, RelicBlock.Kind.POD);
            r.check("the pod waits for its crew", Suits.boarding(pod) && !moon.getBlockState(pod).isAir());
            Suits.liftOff(moon, pod);
            r.check("it flies", Suits.flying() > 0);
            Suits.clearSky();
            r.check("rescue pays once, pod gone", owed(s, oa) - m0 == c.getLong("pay") && moon.getBlockState(pod).isAir() && a.getInventory().isEmpty());
            // sample rocket
            c = give(s, oa, ua, "robot_return", nation);
            CompoundTag e = new CompoundTag();
            e.putUUID("by", ua); e.putInt("mid", c.getInt("id")); e.putInt("left", 100);
            Book.list(Book.root(s), "rockets").add(e);
            c.putInt("left", 50);
            m0 = owed(s, oa);
            r.check("clock waits for the rocket", !Board.tick(s, oa, c, 100) && !Board.drop(a, oa, c.getInt("id")).isEmpty());
            r.check("rocket lands and pays", Explore.land(s, e, null, oa) && owed(s, oa) - m0 == c.getLong("pay"));
            Book.list(Book.root(s), "rockets").clear();
            ListTag sats = new ListTag();
            UUID f1 = UUID.randomUUID();
            sats.add(sat(f1, "Comms Satellite", "yours"));
            r.check("old satellite does not count", !Board.relayUp(sats, f1.toString()));
            sats.add(sat(UUID.randomUUID(), "Comms Satellite", "Some customer"));
            r.check("a customer's does not count", !Board.relayUp(sats, f1.toString()));
            sats.add(sat(UUID.randomUUID(), "Comms Satellite", "yours"));
            r.check("a new one does", Board.relayUp(sats, f1.toString()));
            // late, given up
            c = give(s, oa, ua, "basalt", nation);
            m0 = owed(s, oa);
            c.putInt("left", 100);
            r.check("late: gone, no pay", Board.tick(s, oa, c, 100) && Board.find(Board.active(s, oa), c.getInt("id")) == null && owed(s, oa) == m0);
            c = give(s, oa, ua, "rocks", nation);
            r.check("only his own to give up", !Board.drop(b, oa, c.getInt("id")).isEmpty());
            r.check("given up: no pay", Board.drop(a, oa, c.getInt("id")).isEmpty() && owed(s, oa) == m0 && Board.active(s, oa).isEmpty());
            // war
            var war = Hooks.atWar;
            try {
                String n1 = Nation.list().get(0).id(), n2 = Nation.list().get(1).id();
                give(s, oa, ua, "soil", n1);
                Hooks.atWar = (x, y) -> x.equals(n1) && y.equals(n2) || x.equals(n2) && y.equals(n1);
                r.check("the enemy of his customer has no offers", !Board.refusal(a, oa, n2).isEmpty() && Board.refusal(a, oa, n1).isEmpty());
            } finally { Hooks.atWar = war; }
            Board.active(s, oa).clear();
            longMissions(r, s, moon, a, b, oa, ob, ua, nation);
            trips(r, s, a, b, oa, ob, ua);
            // the steps, and what one real day can pay
            r.check("steps", Board.step(0) == 1 && Board.step(3) == 2 && Board.step(8) == 3 && Board.step(15) == 4);
            Random rr = new Random(1);
            boolean pts = true;
            for (Contract.T t : Contract.ALL.values()) {
                CompoundTag o = Board.offer(s, t, nation, rr);
                if (Contract.isLong(t)) for (Contract.T x : Contract.STAGES.get(t.id())) {
                    pts &= Board.fill(s, o, x, rr);
                    for (Tag z : o.getList("pts", Tag.TAG_COMPOUND)) pts &= MoonRegions.fromSite(((CompoundTag) z).getInt("x"), ((CompoundTag) z).getInt("z")) < MoonRegions.EDGE;
                }
                for (Tag z : o.getList("pts", Tag.TAG_COMPOUND)) pts &= MoonRegions.fromSite(((CompoundTag) z).getInt("x"), ((CompoundTag) z).getInt("z")) < MoonRegions.EDGE;
            }
            r.check("every point is within reach", pts);
        } catch (RuntimeException ex) {
            net.indcomplex.IndComplex.LOG.error("moonmis check", ex);
            r.check("no error", false, ex.toString());
        } finally {
            for (String k : new java.util.ArrayList<>(root.getAllKeys())) root.remove(k);
            for (String k : before.getAllKeys()) root.put(k, before.get(k));
            for (String o : List.of(oa, ob)) SpaceData.get(s).bag(SpaceData.BAG_OWED).remove(o);
            Book.dirty(s);
            a.getInventory().clearContent(); b.getInventory().clearContent();
            a.setServerLevel(earth); b.setServerLevel(earth);
        }
        r.done();
    }
    private static CompoundTag offered(FakePlayer a, String oa, String id) {
        for (Tag t : Board.offers(a, oa)) if (((CompoundTag) t).getString("tpl").equals(id)) return (CompoundTag) t;
        return null;
    }
    /** every long mission from the first part to the last: each part pays once, also with giving up half way */
    private static void longMissions(Checks.Report r, MinecraftServer s, ServerLevel moon, FakePlayer a, FakePlayer b, String oa, String ob, UUID ua, String nation) {
        CompoundTag me = Book.person(s, oa);
        me.putInt("total", 0);
        r.check("no hard long mission for a beginner", offered(a, oa, "polar_water") == null && offered(a, oa, "origin") == null);
        me.putInt("total", 8);
        Book.map(me, "done").putInt("first_ice", 1);
        Book.map(me, "done").putInt("first_far", 1);
        r.check("6 long missions", Contract.STAGES.size() == 6);
        CompoundTag two = offered(a, oa, Contract.JOINT);
        if (two != null) {
            String no = two.getString("nation2");
            int was = net.indcomplex.core.Hooks.standing.get(a, no);
            net.indcomplex.core.Hooks.standing.add(a, no, -60 - was, "check");
            boolean cold = !Board.refusal(a, oa, no).isEmpty();
            CompoundTag n1 = offered(a, oa, Contract.JOINT), n2 = offered(a, oa, Contract.JOINT);
            r.check("two countries that both deal with him", cold && (n1 == null || n1 == n2 && n1.getInt("id") == n2.getInt("id") && Board.refusal(a, oa, n1.getString("nation")).isEmpty() && Board.refusal(a, oa, n1.getString("nation2")).isEmpty()),
                    no + " out, now " + (n1 == null ? "none" : n1.getString("nation") + "+" + n1.getString("nation2")));
            net.indcomplex.core.Hooks.standing.add(a, no, was - net.indcomplex.core.Hooks.standing.get(a, no), "check");
        }
        for (String id : Contract.STAGES.keySet()) {
            List<Contract.T> all = Contract.STAGES.get(id);
            CompoundTag c = offered(a, oa, id);
            r.check(id + " is offered", c != null);
            if (c == null) continue;
            r.check(id + " taken", Board.accept(a, oa, c.getInt("id")).isEmpty() && offered(a, oa, id) == null);
            if (id.equals(Contract.JOINT)) r.check("two countries", c.contains("nation2") && !c.getString("nation2").equals(c.getString("nation")));
            long m0 = owed(s, oa), want = 0;
            int due = Book.root(s).getList("due", Tag.TAG_COMPOUND).size(), place = -1;
            boolean ok = true;
            for (int i = 0; i < all.size(); i++) {
                want += c.getLong("pay");
                ok &= Board.tpl(c) == all.get(i) && c.getLong("pay") == Board.pay(all.get(i)) && c.getInt("left") < 0 && Board.row(a, oa, c, true).getString("text").startsWith("Part " + (i + 1));
                if (id.equals(Contract.JOINT)) { if (place >= 0) ok &= place == c.getInt("place"); place = c.getInt("place"); }
                ok &= Board.complete(s, oa, c, a);
                ok &= owed(s, oa) - m0 == want;
                if (i != 1) continue;
                // given up after the second part and taken again: it goes on at the third
                Board.drop(a, oa, c.getInt("id"));
                c = offered(a, oa, id);
                ok &= c != null && c.getInt("stage") == 2 && Board.accept(a, oa, c.getInt("id")).isEmpty();
                // a copy that starts at the first part again pays nothing
                CompoundTag old = Board.offer(s, all.get(0), nation, new Random(3));
                old.putUUID("by", ua);
                Board.active(s, oa).add(old);
                Board.complete(s, oa, old, a);
                ok &= owed(s, oa) - m0 == want;
                Board.active(s, oa).remove(old);
            }
            r.check(id + ": every part pays once", ok, "$" + want + " in " + all.size() + " parts");
            r.check(id + ": over, never offered again", Board.active(s, oa).isEmpty() && offered(a, oa, id) == null && !Board.complete(s, oa, c, a) && owed(s, oa) - m0 == want);
        }
        // two at a time, beside the three others
        CompoundTag y = Book.person(s, ob);
        y.putInt("total", 8);
        r.check("two long ones at a time", Board.accept(b, ob, offered(b, ob, "quake_net").getInt("id")).isEmpty() && Board.accept(b, ob, offered(b, ob, "lost_crew").getInt("id")).isEmpty() && !Board.accept(b, ob, offered(b, ob, "origin").getInt("id")).isEmpty());
        Board.active(s, ob).clear();
        // a machine at work counts, a cold one, a stranger's and one too far off do not
        CompoundTag c = give(s, oa, ua, "quake_net", nation);
        CompoundTag q = c.getList("pts", Tag.TAG_COMPOUND).getCompound(0);
        BlockPos at = new BlockPos(q.getInt("x") + 10, 120, q.getInt("z"));
        load(moon, at.getX(), at.getZ());
        var kind = net.indcomplex.space.lab.LabKind.SEISMO;
        var block = net.indcomplex.space.lab.Lab.BLOCKS.get(kind).get();
        moon.setBlockAndUpdate(at, block.defaultBlockState());
        var be = moon.getBlockEntity(at);
        be.onLoad();
        block.setPlacedBy(moon, at, block.defaultBlockState(), a, ItemStack.EMPTY);
        java.util.function.Predicate<String> on = o -> net.indcomplex.space.lab.Lab.working(moon, kind.id, q.getInt("x"), q.getInt("z"), Explore.STATION_REACH, o);
        boolean cold = on.test(oa);
        CompoundTag t = be.saveWithoutMetadata(s.registryAccess());
        t.putInt("left", 9000); t.putInt("total", 9000);
        be.loadWithComponents(t, s.registryAccess());
        moon.setBlock(at, block.defaultBlockState().setValue(net.indcomplex.space.lab.LabBlock.LIT, true), 2);
        r.check("a machine of his at work counts, nothing else", !cold && on.test(oa) && !on.test(ob) && !net.indcomplex.space.lab.Lab.working(moon, kind.id, q.getInt("x") + 60, q.getInt("z"), Explore.STATION_REACH, oa) && !net.indcomplex.space.lab.Lab.working(moon, "survey_telescope", q.getInt("x"), q.getInt("z"), Explore.STATION_REACH, oa));
        moon.removeBlock(at, false);
        r.check("taken away: it counts no more", !on.test(oa));
        Board.active(s, oa).clear();
    }

    /** explorers and the rover: who may send, what it costs, a restart, a full store, a closed company */
    private static void trips(Checks.Report r, MinecraftServer s, FakePlayer a, FakePlayer b, String oa, String ob, UUID ua) {
        r.check("no base, no trip", !Trips.send(a, oa, 0).isEmpty() && Trips.of(s, oa).isEmpty());
        CompoundTag bases;
        try {
            var m = net.indcomplex.moonbase.BaseData.class.getDeclaredMethod("bases");
            m.setAccessible(true);
            bases = (CompoundTag) m.invoke(net.indcomplex.moonbase.BaseData.get(s));
        } catch (ReflectiveOperationException x) { r.check("base records", false, x); return; }
        CompoundTag base = new CompoundTag(), power = new CompoundTag();
        base.putInt("slot", 3);
        power.putString("type", "power");
        power.putInt("ticks", 1 << 20);
        net.indcomplex.moonbase.Base.list(base, "modules").add(power);
        bases.put(oa, base);
        long had = net.indcomplex.economy.Bank.balance(a);
        try {
            r.check("a stranger can't send them", !Trips.send(b, oa, 0).isEmpty());
            if (had > 0) net.indcomplex.economy.Bank.charge(a, had, "check");
            r.check("no money, no team", !Trips.send(a, oa, 2).isEmpty() && Trips.of(s, oa).isEmpty());
            net.indcomplex.economy.Bank.deposit(a, 10_000, "check");
            r.check("team sent and paid once", Trips.send(a, oa, 2).isEmpty() && net.indcomplex.economy.Bank.balance(a) == 10_000 - Trips.FEE[2] && Trips.of(s, oa).size() == 1);
            r.check("one team at a time", !Trips.send(a, oa, 1).isEmpty() && net.indcomplex.economy.Bank.balance(a) == 10_000 - Trips.FEE[2]);
            r.check("no rig, no rover", !Trips.send(a, oa, 11).isEmpty());
            net.indcomplex.moonbase.Base.stash(base, new ItemStack(Science.item(Trips.RIG)), s);
            net.indcomplex.moonbase.Base.stash(base, new ItemStack(Science.item(Trips.BATTERY), 2), s);
            r.check("rover sent, rig and one battery out of the store", Trips.send(a, oa, 11).isEmpty() && net.indcomplex.moonbase.Base.stored(base, Science.item(Trips.RIG)) == 0 && net.indcomplex.moonbase.Base.stored(base, Science.item(Trips.BATTERY)) == 1);
            // restart: written and read again
            CompoundTag kept = Book.root(s).getCompound("trips").copy();
            Book.root(s).put("trips", kept);
            CompoundTag team = Trips.of(s, oa).getCompound(0), rover = Trips.of(s, oa).getCompound(1);
            Trips.slow(s, 100);
            r.check("nobody online: the clock stands", team.getInt("left") == 12 * 1200, team.getInt("left"));
            boolean early = Trips.step(s, oa, team, 12 * 1200 - 1, a, false);
            r.check("home with 4 ice cores in the store", !early && Trips.step(s, oa, team, 1, a, false) && net.indcomplex.moonbase.Base.stored(base, Samples.item(Samples.ICE_ID)) == 4);
            Trips.of(s, oa).remove(team);
            // a full store: they wait, nothing lost, nothing twice
            var store = net.indcomplex.moonbase.Base.list(base, "store");
            ListTag full = store.copy();
            while (store.size() < net.indcomplex.moonbase.Base.STORE_MOST) store.add(new ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD).save(s.registryAccess()));
            boolean waits = !Trips.step(s, oa, rover, 20 * 1200, a, false) && !Trips.step(s, oa, rover, 100, a, false) && rover.getList("goods", Tag.TAG_COMPOUND).size() == 2;
            store.clear();
            store.addAll(full);
            r.check("a full store: they wait, then all of it", waits && Trips.step(s, oa, rover, 100, a, false) && net.indcomplex.moonbase.Base.stored(base, Science.item(Trips.RIG)) == 1 && net.indcomplex.moonbase.Base.stored(base, Samples.item(Samples.BASALT_ID)) == 3);
            Trips.of(s, oa).clear();
            // the base is gone while the rover is out: whoever is there gets it
            CompoundTag lost = rover.copy();
            lost.remove("goods");
            lost.putInt("left", 100);
            a.getInventory().clearContent();
            r.check("company closed: rig and cores in hand", Trips.step(s, oa, lost, 100, a, true) && Board.has(a, Trips.RIG) == 1 && Board.has(a, Samples.BASALT_ID) == 3);
            // what a team brings is worth less at the counter than it costs
            for (int i = 0; i < 4; i++) {
                double sum = 0;
                for (int k = 0; k < 400; k++) for (Tag g : Trips.goods(Trips.TEAM, i, s.overworld().random)) sum += Prices.base("indcomplex:" + ((CompoundTag) g).getString("id")) * ((CompoundTag) g).getInt("n");
                r.check("no profit in just selling: " + Trips.NAME[i], sum / 400 * 0.9 < Trips.FEE[i], Math.round(sum / 400 * 0.9) + " of " + Trips.FEE[i]);
            }
        } finally {
            bases.remove(oa);
            net.indcomplex.moonbase.Base.changed(s);
            long now = net.indcomplex.economy.Bank.balance(a);
            if (now > had) net.indcomplex.economy.Bank.charge(a, now - had, "check"); else if (now < had) net.indcomplex.economy.Bank.deposit(a, had - now, "check");
            Book.root(s).remove("trips");
        }
    }

    // ------------------------------------------------------------------ /indc check moonshow: about 35 seconds of real server time
    private static Checks.Report show;
    private static int since;
    private static BlockPos podAt;
    static void show(Checks.Report r) {
        ServerLevel moon = r.server.getLevel(MoonTravel.MOON);
        int x = MoonTravel.SITE.getX() + 40, z = MoonTravel.SITE.getZ() - 60;
        podAt = new BlockPos(x, moon.getChunk(x >> 4, z >> 4).getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15) + 1, z);
        force(moon, true);
        since = r.server.getTickCount();
        show = r;
    }
    private static void force(ServerLevel moon, boolean on) { for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) moon.setChunkForced((podAt.getX() >> 4) + i, (podAt.getZ() >> 4) + j, on); }
    private static int suits(ServerLevel moon) {
        return moon.getEntitiesOfClass(net.indcomplex.world.IndustrialNpc.class, new net.minecraft.world.phys.AABB(podAt).inflate(16),
                n -> n.role().equals(Suits.ROLE) && n.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).is(net.indcomplex.moonbase.Moonbase.HELMET.get())).size();
    }
    /** three people in suits at a pod; help comes; they walk over and climb in; it lights, climbs and is gone */
    static void showTick(MinecraftServer s) {
        if (show == null) return;
        ServerLevel moon = s.getLevel(MoonTravel.MOON);
        int t = s.getTickCount() - since;
        if (t == 60) {
            moon.setBlockAndUpdate(podAt, Science.relic(RelicBlock.Kind.POD).get().defaultBlockState());
            Suits.wait(moon, podAt); Suits.wait(moon, podAt);
        }
        if (t == 80) {
            show.check("three people in suits at the pod", Suits.people(podAt) == 3 && suits(moon) == 3, suits(moon));
            Suits.board(moon, podAt);
        }
        if (t >= 80 && t < 325 && !Suits.boarding(podAt) && Suits.flying() == 1) { show.check("they walked to the pod and climbed in", true, "after " + (t - 80) + " ticks"); since = s.getTickCount() - 330; t = 330; }
        if (t == 330) {
            show.check("pod off the ground, nobody left behind", suits(moon) == 0 && moon.getBlockState(podAt).isAir() && Suits.flying() == 1, suits(moon) + " left, " + Suits.flying() + " flying");
            show.check("it stands two seconds, then climbs out of sight", Suits.height(45) == 0 && Suits.height(100) > 3 && Suits.height(345) > 150, Math.round(Suits.height(100)) + " m after 5 s, " + Math.round(Suits.height(345)) + " m at the end");
        }
        if (t < 720) return;
        show.check("rocket and flame are gone again", Suits.flying() == 0 && moon.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new net.minecraft.world.phys.AABB(podAt).inflate(20, 600, 20), e -> e.getTags().contains(Suits.RISING)).isEmpty());
        moon.removeBlock(podAt, false);
        force(moon, false);
        show.done();
        show = null;
    }

    private static void load(ServerLevel lv, int x, int z) { for (int i = -3; i <= 3; i++) for (int j = -3; j <= 3; j++) lv.getChunk((x >> 4) + i, (z >> 4) + j); }
    private static CompoundTag sat(UUID f, String type, String name) {
        CompoundTag t = new CompoundTag();
        t.putString("type", type); t.putString("name", name); t.putUUID("flight", f);
        return t;
    }
}
