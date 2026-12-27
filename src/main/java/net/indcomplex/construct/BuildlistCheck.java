/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.construct;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.indcomplex.campus.Preset;
import net.indcomplex.campus.Presets;
import net.indcomplex.core.Checks;
import net.indcomplex.estate.Facility;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class BuildlistCheck {
    private BuildlistCheck() {}

    private static final String OLD = "estate_chip_factory";
    private static final int Y = 250;

    static void init() {
        Checks.add("buildpayer", PayerCheck::run);
        Checks.add("reserve", ReserveCheck::run);
        Checks.add("buildmenu", BuildlistCheck::menu);
        Checks.add("ground", GroundCheck::run);
        Checks.add("buildlist", r -> {
            ServerLevel lv = r.server.overworld();
            var nobody = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(lv);
            List<String> listed = new ArrayList<>();
            for (Tag t : ConstructNet.state(nobody, "").getList("pieces", Tag.TAG_COMPOUND)) listed.add(((CompoundTag) t).getString("id"));
            r.check("the chip factory is not on the builders list, the chip fab is", !listed.contains(OLD) && listed.contains("chip_fab_shell") && !Catalogue.offered(OLD));
            r.check("the looks of the site buildings can still be ordered", listed.contains("estate_warehouse_d") && listed.contains("estate_jet_b") && listed.contains("estate_aircraft_c"));
            Catalogue.Piece p = Catalogue.piece(OLD);
            r.check("the old building keeps its id, price and facility", p != null && p.base()[0] == 140_000 && Facility.ofPiece(OLD) == Facility.CHIP_FACTORY);
            String bad = "";
            for (Preset pre : Presets.all()) for (var part : pre.pieces()) if (!Catalogue.offered(part.piece())) bad += pre.id() + ":" + part.piece() + " ";
            r.check("no ready layout names a building that is not listed", bad.isEmpty(), bad);
            String said = "";
            for (int side = 56; side <= 448; side += 8)
                said += net.indcomplex.estate.LandGrow.kinds(List.of(new net.indcomplex.landsale.Area(0, 0, side - 1, side - 1)), List.of()) + " ";
            r.check("the land office lists kinds and never the chip factory", said.contains("Kinds that fit: ") && !said.contains("chip factory"));
            if (p != null) oldOrder(r, lv, p);
            r.done();
        });
        Checks.add("fortlooks", FortLooksCheck::run);
        Checks.add("buildlist_pictures", r -> {
            try {
                Path dir = Path.of("indc_pieces");
                Files.createDirectories(dir);
                int n = 0;
                String none = "";
                for (Catalogue.Piece p : Catalogue.pieces()) {
                    if (!Catalogue.offered(p.id())) continue;
                    Plans.Local l = Plans.local(p, 0, Plans.styleNow(p, 0));
                    if (l == null || l.b.isEmpty()) none += p.id() + " "; else { write(dir.resolve(p.id() + ".json"), l.b); n++; }
                    for (int tier = 1; tier < p.tiers(); tier++) {
                        Plans.Local up = Plans.local(p, tier, Plans.styleNow(p, 0));
                        if (up == null || up.b.isEmpty()) none += p.id() + "/" + (tier + 1) + " "; else { write(dir.resolve(p.id() + "__t" + (tier + 1) + ".json"), up.b); n++; }
                    }
                }
                for (Catalogue.Wall w : Catalogue.walls()) {
                    Plans.Plan plan = Plans.wall(r.server.overworld(), w, 0, 0, 0, 24, 0, null, null);
                    write(dir.resolve(w.id() + ".json"), plan.blocks);
                    n++;
                }
                r.check("every listed row has a block plan for its picture (" + n + ")", none.isEmpty(), none);
            } catch (Exception e) { r.check("the block plans are written", false, e.toString()); }
            r.done();
        });
    }

    private static void menu(Checks.Report r) {
        List<String> listed = new ArrayList<>();
        java.util.Map<String, CompoundTag> sent = new java.util.HashMap<>();
        for (Tag t : ConstructNet.state(net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(r.server.overworld()), "").getList("pieces", Tag.TAG_COMPOUND)) {
            listed.add(((CompoundTag) t).getString("id")); sent.put(listed.getLast(), (CompoundTag) t);
        }
        List<BuildMenu.Kind> kinds = BuildMenu.kinds(listed);
        String lost = "", unfound = "", price = "", words = "", names = "";
        for (String id : listed) {
            int n = 0;
            for (BuildMenu.Kind k : kinds) for (BuildMenu.Choice c : k.choices()) if (c.piece().equals(BuildMenu.first(id))) {
                n++;
                for (String typed : new String[]{k.name(), k.name() + " " + c.name(), k.group()})
                    if (BuildMenu.search(kinds, typed).stream().filter(x -> x.id().equals(k.id())).count() != 1) unfound += id + "/" + typed + " ";
            }
            if (n != 1) lost += id + "=" + n + " ";
            if (BuildMenu.title(id) == null) words += id + " ";
            Catalogue.Piece p = Catalogue.piece(id), one = Catalogue.piece(BuildMenu.first(id));
            if (!java.util.Arrays.equals(p.base(), sent.get(id).getLongArray("base")) || p.base()[0] != one.base()[0]) price += id + " ";
        }
        for (BuildMenu.Kind k : kinds) {
            if (!BuildMenu.GROUPS.contains(k.group()) || (k.name() + k.choices()).contains("(ready)")) names += k.id() + " ";
            for (BuildMenu.Choice c : k.choices()) if (!c.piece().equals(BuildMenu.LAUNCH_APP) && !listed.contains(c.piece())) names += c.piece() + " ";
        }
        for (String g : BuildMenu.GROUPS) if (kinds.stream().noneMatch(k -> k.group().equals(g))) names += g + " ";
        r.check("all " + listed.size() + " buildings are in the list exactly once (" + kinds.size() + " rows)", lost.isEmpty(), lost);
        r.check("the search finds each by name, size and group", unfound.isEmpty(), unfound);
        r.check("the screen gets the price list's own prices, and all looks of a building cost the same", price.isEmpty(), price);
        r.check("every building has its words", words.isEmpty() && BuildMenu.faults().isEmpty(), words + BuildMenu.faults());
        r.check("groups and names are in order", names.isEmpty(), names);
        List<String> more = new ArrayList<>(listed);
        more.add("new_building");
        r.check("a building without words still gets a row", BuildMenu.kinds(more).size() == kinds.size() + 1);
        BuildMenu.Kind heron = kinds.stream().filter(k -> k.id().equals("heron")).findFirst().orElse(null);
        r.check("the Heron Pad is one row: compact with everything, full size empty or equipped", heron != null && heron.choices().size() == 2 && heron.choices().get(0).equipped()
                && sent.get("space_orbit_site").getList("eq", Tag.TAG_COMPOUND).isEmpty() && !heron.choices().get(1).equipped() && sent.get("launch_heron").getList("eq", Tag.TAG_COMPOUND).size() == 1);
        String none = "";
        for (String typed : ("hq,air defense,trucks,tanks,guns,rockets,planes,jets,generators,radars,missiles,machines,servers,ships,spaceport,weapons,labs,wafers,factories,offices,catch tower add-on").split(","))
            if (BuildMenu.search(kinds, typed).isEmpty()) none += typed + ", ";
        r.check("the search finds plain words and plurals", none.isEmpty(), none);
        r.check("generators finds the power station, air defense the command center, nonsense nothing", finds(kinds, "generators", "powerplant") && finds(kinds, "electricity", "powerplant")
                && finds(kinds, "air defense", "center") && BuildMenu.search(kinds, "qqqs").isEmpty());
        var nobody = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(r.server.overworld());
        ConstructData data = ConstructData.get(r.server.overworld());
        List<Integer> mine = new ArrayList<>();
        String fit = "";
        try {
            for (String id : listed) {
                ConstructData.Site s = new ConstructData.Site();
                s.id = data.nextId++; s.owner = nobody.getUUID(); s.what = id; s.done = true; s.cx = s.x0b = s.x1b = s.cz = s.z0b = s.z1b = 20_000_000;
                data.sites.put(s.id, s); mine.add(s.id);
            }
            for (Tag t : ConstructNet.state(nobody, "").getList("jobs", Tag.TAG_COMPOUND)) {
                CompoundTag j = (CompoundTag) t;
                if (!mine.contains(j.getInt("id"))) continue;
                String what = data.sites.get(j.getInt("id")).what;
                boolean opens = net.indcomplex.turnkey.install.InstallNet.page(nobody, "s" + j.getInt("id"), true).getString("key").equals("s" + j.getInt("id"));
                if (j.getBoolean("fit") != opens || what.startsWith("estate_") && opens || what.equals("hangar") && !opens) fit += what + " ";
            }
        } finally { mine.forEach(data.sites::remove); }
        var gone = net.indcomplex.turnkey.install.InstallNet.page(nobody, "s999999", true);
        r.check("an unknown building opens no other one, the equipment page says why", !gone.contains("key") && gone.getString("why").contains("not there any more"), gone + "");
        r.check("equipment lines come from the builders", net.indcomplex.economy.Bank.from("Equipment installed: 2").startsWith("[Builders] "), "");
        StringBuilder other = new StringBuilder();
        for (Catalogue.Piece x : Catalogue.pieces()) if (BuildMenu.title(x.id()) != null && !BuildMenu.title(x.id()).equals(x.label())) other.append(x.id()).append(' ');
        r.check("one name per building: list, chat and records", other.isEmpty() && "Security Office".equals(Catalogue.piece("command_post").label()), other + "");
        r.check("Fit out is open only where the equipment page shows that same building", fit.isEmpty() && mine.size() == listed.size(), fit);
        r.done();
    }
    private static boolean finds(List<BuildMenu.Kind> kinds, String typed, String id) { return BuildMenu.search(kinds, typed).stream().anyMatch(k -> k.id().equals(id)); }

    /** A saved, half built order and a saved finished site of the old building, high above the spawn point. */
    private static void oldOrder(Checks.Report r, ServerLevel lv, Catalogue.Piece p) {
        BlockPos c = lv.getSharedSpawnPos();
        Plans.Plan plan = Plans.piece(lv, p, 0, 0, 0, c.getX(), c.getZ(), Y);
        if (!r.check("the old building still has its block plan", plan != null && plan.blocks.size() > 4000)) return;
        for (int x = plan.x0 >> 4; x <= plan.x1 >> 4; x++) for (int z = plan.z0 >> 4; z <= plan.z1 >> 4; z++) lv.getChunk(x, z);
        for (BlockPos q : plan.blocks.keySet()) if (!lv.getBlockState(q).isAir()) { r.check("old order test space above spawn is empty", false, q.toShortString()); return; }
        ConstructData data = new ConstructData();
        ConstructData.Site s = new ConstructData.Site();
        s.id = data.nextId++; s.owner = java.util.UUID.randomUUID(); s.what = OLD; s.cx = c.getX(); s.cz = c.getZ(); s.floorY = plan.floorY; s.paid = p.base()[0];
        s.x0b = plan.x0; s.x1b = plan.x1; s.z0b = plan.z0; s.z1b = plan.z1;
        plan.blocks.entrySet().stream().sorted(java.util.Comparator.comparingInt(e -> e.getKey().getY()))
                .forEach(e -> { s.pos.add(e.getKey()); s.state.add(e.getValue()); });
        data.sites.put(s.id, s);
        List<BlockPos> built = new ArrayList<>(s.pos);
        try {
            Jobs.apply(lv, s, s.pos.size() / 2);
            ConstructData.Site back = reload(lv, data).sites.get(s.id);
            if (!r.check("a running order of the old building loads", back != null && back.what.equals(OLD) && !back.done && back.paid == s.paid
                    && back.next == s.next && back.pos.size() == s.pos.size())) return;
            Jobs.apply(lv, back, back.pos.size());
            Jobs.finish(lv, back);
            int wrong = 0;
            for (var e : plan.blocks.entrySet()) if (lv.getBlockState(e.getKey()).getBlock() != e.getValue().getBlock()) wrong++;
            r.check("the running order finishes and the building stands", back.done && wrong == 0, wrong + " wrong");
            data.sites.put(back.id, back);
            ConstructData.Site old = reload(lv, data).sites.get(back.id);
            r.check("the finished old site loads", old != null && old.done && old.what.equals(OLD) && old.pos.size() == back.pos.size());
        } finally {
            for (int i = built.size() - 1; i >= 0; i--) lv.setBlock(built.get(i), Blocks.AIR.defaultBlockState(), 2 | 16);
            for (BlockPos at : built) for (BlockPos q = at.above(); lv.getBlockState(q).getBlock() instanceof net.indcomplex.power.StreetLightBlock; q = q.above())
                lv.setBlock(q, Blocks.AIR.defaultBlockState(), 2 | 16);   // a lamp base grows its own pole and head
        }
    }

    private static ConstructData reload(ServerLevel lv, ConstructData d) {
        return ConstructData.load(d.save(new CompoundTag(), lv.registryAccess()), lv.registryAccess());
    }

    static void write(Path to, Map<BlockPos, BlockState> blocks) throws java.io.IOException {
        int x0 = Integer.MAX_VALUE, y0 = x0, z0 = x0, x1 = Integer.MIN_VALUE, z1 = x1;
        for (var e : blocks.entrySet()) if (!e.getValue().isAir()) {
            BlockPos q = e.getKey();
            x0 = Math.min(x0, q.getX()); y0 = Math.min(y0, q.getY()); z0 = Math.min(z0, q.getZ()); x1 = Math.max(x1, q.getX()); z1 = Math.max(z1, q.getZ());
        }
        List<String> palette = new ArrayList<>();
        JsonArray b = new JsonArray();
        for (var e : blocks.entrySet()) {
            if (e.getValue().isAir()) continue;
            String state = BlockStateParser.serialize(e.getValue());
            int i = palette.indexOf(state);
            if (i < 0) { i = palette.size(); palette.add(state); }
            b.add(e.getKey().getX() - x0); b.add(e.getKey().getY() - y0); b.add(e.getKey().getZ() - z0); b.add(i);
        }
        JsonObject o = new JsonObject();
        o.addProperty("w", x1 - x0 + 1); o.addProperty("d", z1 - z0 + 1);
        JsonArray pal = new JsonArray();
        palette.forEach(pal::add);
        o.add("palette", pal); o.add("blocks", b); o.add("free", new JsonArray());
        Files.writeString(to, o.toString());
    }
}
