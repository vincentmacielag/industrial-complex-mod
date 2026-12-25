/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.indcomplex.core.Checks;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Files;

/** /indc check fresh, on a test copy only: every player who was left outside the kept zone logs in on a stand-in connection. */
public final class FreshCheck {
    private FreshCheck() {}

    public static void init() {
        Checks.add("fresh", r -> {
            var server = r.server;
            var ow = server.overworld();
            var dir = server.getWorldPath(LevelResource.PLAYER_DATA_DIR);
            int n = 0;
            try (var files = Files.newDirectoryStream(dir, "*.dat")) {
                for (var f : files) {
                    var tag = NbtIo.readCompressed(f, NbtAccounter.unlimitedHeap());
                    if (!tag.getCompound("NeoForgeData").getBoolean(FreshLand.WAKE)) continue;
                    var id = java.util.UUID.fromString(f.getFileName().toString().replace(".dat", ""));
                    var was = tag.getList("Pos", net.minecraft.nbt.Tag.TAG_DOUBLE);
                    // a stand-in player with no connection: its saved data is read as at a login, then the same wake step runs
                    var p = net.neoforged.neoforge.common.util.FakePlayerFactory.get(ow, new com.mojang.authlib.GameProfile(id, "WakeTest"));
                    server.getPlayerList().load(p);
                    n++;
                    FreshLand.wake(p);
                    var at = p.blockPosition();
                    var under = ow.getBlockState(at.below());
                    r.check("woke from " + (int) was.getDouble(0) + " " + (int) was.getDouble(1) + " " + (int) was.getDouble(2) + " to " + at.toShortString() + " on " + under.getBlock().getDescriptionId(),
                            (under.blocksMotion() || !under.getFluidState().isEmpty()) && ow.getBlockState(at).getCollisionShape(ow, at).max(net.minecraft.core.Direction.Axis.Y) <= 0.2
                                    && !ow.getBlockState(at.above()).blocksMotion() && !p.getPersistentData().getBoolean(FreshLand.WAKE));
                }
            } catch (java.io.IOException ex) { r.check("player files read", false, ex.toString()); }
            r.check("players who were outside the zone: " + n, true);
            String at = System.getenv("INDC_FRESHPROOF");   // "x z" of a village on land that was made again
            if (at != null) village(r, ow, Integer.parseInt(at.split(" ")[0]), Integer.parseInt(at.split(" ")[1]));
            r.done();
        });
    }

    /** A village house: generated; a block set down in it and everything inside a claim are not; clearing takes the house only. */
    private static void village(Checks.Report r, net.minecraft.server.level.ServerLevel ow, int x, int z) {
        ow.getChunk(x >> 4, z >> 4);
        var sm = ow.structureManager();
        var pieces = new java.util.ArrayList<net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece>();
        for (var e : sm.getAllStructuresAt(new BlockPos(x, 64, z)).entrySet())
            sm.fillStartsForStructure(e.getKey(), e.getValue(), start -> {
                for (var pc : start.getPieces()) if (pc instanceof net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece j
                        && j.getElement().toString().contains("house")) pieces.add(j);
            });
        if (!r.check("a village with houses is at " + x + " " + z + " on fresh land", !pieces.isEmpty() && FreshLand.isFresh(x, z))) return;
        var box = pieces.get(0).getBoundingBox();
        var house = new java.util.ArrayList<BlockPos>();
        BlockPos free = null;
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            ow.getChunk(p.getX() >> 4, p.getZ() >> 4);
            var s = ow.getBlockState(p);
            if (s.isAir()) { if (free == null && p.getY() > box.minY() + 1) free = p.immutable(); }
            else if (!Natural.natural(s) && Fresh.generated(ow, p, s)) house.add(p.immutable());
        }
        if (!r.check("house blocks known as generated: " + house.size(), house.size() > 20 && free != null)) return;
        ow.setBlock(free, net.minecraft.world.level.block.Blocks.DIAMOND_BLOCK.defaultBlockState(), 2);
        r.check("a block a player sets down in the house is not generated", !Fresh.generated(ow, free, ow.getBlockState(free)));
        var pd = net.indcomplex.property.PropertyData.get(ow);
        var claim = new net.indcomplex.property.Claim(net.indcomplex.property.Claim.Kind.EXT, -999);
        claim.x0 = box.minX(); claim.x1 = box.maxX(); claim.z0 = box.minZ(); claim.z1 = box.maxZ(); claim.owner = java.util.UUID.randomUUID();
        pd.exts.add(claim);
        Fresh.forget();
        Fresh.clear(ow, box.minX(), box.minZ(), box.maxX(), box.maxZ());
        var w = house;
        r.check("inside an owned claim nothing is cleared", w.stream().allMatch(p -> !ow.getBlockState(p).isAir()));
        pd.exts.remove(claim);
        Fresh.forget();
        int gone = Fresh.clear(ow, box.minX(), box.minZ(), box.minX(), box.minZ() + box.getZSpan() - 1);
        gone += Fresh.clear(ow, box.minX(), box.minZ(), box.maxX(), box.maxZ());
        long left = house.stream().filter(p -> !ow.getBlockState(p).isAir() && Fresh.generated(ow, p, ow.getBlockState(p))).count();
        r.check("cleared " + gone + " blocks, house blocks left " + left, gone > 20 && left <= house.size() / 20);
        r.check("the player's block stays", ow.getBlockState(free).is(net.minecraft.world.level.block.Blocks.DIAMOND_BLOCK));
    }
}
