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
        Checks.add("buildlist_pictures", r -> {
            try {
                Path dir = Path.of("indc_pieces");
                Files.createDirectories(dir);
                int n = 0;
                String none = "";
                for (Catalogue.Piece p : Catalogue.pieces()) {
                    if (!Catalogue.offered(p.id())) continue;
                    Plans.Local l = Plans.local(p, 0, 0);
                    if (l == null || l.b.isEmpty()) none += p.id() + " "; else { write(dir.resolve(p.id() + ".json"), l.b); n++; }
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

    private static void write(Path to, Map<BlockPos, BlockState> blocks) throws java.io.IOException {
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
