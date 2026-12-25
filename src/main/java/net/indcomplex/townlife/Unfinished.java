/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.townlife;

import net.indcomplex.IndComplex;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * resume034: what was still being built when the world was saved: district planners ("plans"), searches for a lot ("sites")
 * and buildings half placed ("jobs"). The live lists are written at every world save, in the same pass as TownData, so a
 * finished building is never still listed. Read once, at server start. An older jar leaves the file alone.
 */
public final class Unfinished extends SavedData {
    private CompoundTag loaded = new CompoundTag();
    /** Nothing is written before the file has been read back into the lists: an early save must not empty it. */
    private boolean restored;

    static Unfinished get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Unfinished::new, Unfinished::load, null), "indc_unfinished");
    }

    private static Unfinished load(CompoundTag tag, HolderLookup.Provider reg) {
        Unfinished u = new Unfinished();
        u.loaded = tag;
        return u;
    }

    @Override public boolean isDirty() { return restored; }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag plans = new ListTag(), sites = new ListTag(), jobs = new ListTag();
        TownLife.snapshot(plans, sites);
        Ledger.snapshot(sites);
        net.indcomplex.law.Stations.snapshot(sites);
        Builder.snapshot(jobs);
        tag.put("plans", plans);
        tag.put("sites", sites);
        tag.put("jobs", jobs);
        return tag;
    }

    static void restore(MinecraftServer server) {
        ServerLevel ow = server.overworld();
        Unfinished u = get(server);
        CompoundTag t = u.loaded;
        int plans = 0, sites = 0, jobs = 0;
        // buildings first: they were in hand before anything the planners ask for next
        for (var e : t.getList("jobs", 10)) {
            CompoundTag c = (CompoundTag) e;
            try { resumeJob(ow, c); jobs++; } catch (Exception ex) { IndComplex.LOG.warn("resume: building dropped: {}", c.getString("t"), ex); }
        }
        for (var e : t.getList("plans", 10)) {
            CompoundTag c = (CompoundTag) e;
            try { TownLife.resumePlan(ow, c); plans++; } catch (Exception ex) { IndComplex.LOG.warn("resume: district dropped: {}", c, ex); }
        }
        for (var e : t.getList("sites", 10)) {
            CompoundTag c = (CompoundTag) e;
            try {
                String type = c.getString("t");
                if (type.equals("station") || type.equals("board")) net.indcomplex.law.Stations.resume(ow, c);
                else Ledger.resume(ow, c);
                sites++;
            } catch (Exception ex) { IndComplex.LOG.warn("resume: site search dropped: {}", c, ex); }
        }
        u.restored = true;
        if (plans + sites + jobs > 0) IndComplex.LOG.info("resume: {} district(s), {} site search(es), {} half built building(s) taken up again", plans, sites, jobs);
    }

    private static void resumeJob(ServerLevel ow, CompoundTag c) {
        String type = c.getString("t");
        BoundingBox box = c.contains("box") ? box(c.getIntArray("box")) : null;
        Plot p = switch (type) {
            case "house" -> District.housePlot(ow, c);
            case "living" -> net.indcomplex.living.town.LivingTowns.plot(ow, c);
            case "road" -> Builder.readPlot(ow, c);
            case "front" -> Ledger.frontPlot(ow, c);
            case "hideout" -> Ledger.hideoutPlot(ow, c);
            case "station" -> net.indcomplex.law.Stations.plot(ow, c);
            default -> throw new IllegalStateException("unknown building type " + type);
        };
        Builder.resume(ow, p, box, c);
    }

    static int[] ints(BoundingBox b) { return new int[]{b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ()}; }
    static BoundingBox box(int[] a) { return new BoundingBox(a[0], a[1], a[2], a[3], a[4], a[5]); }
    public static CompoundTag site(String type, BlockPos c, String nation) {
        CompoundTag t = new CompoundTag();
        t.putString("t", type);
        t.putLong("c", c.asLong());
        if (nation != null) t.putString("nation", nation);
        return t;
    }
    public static String nation(CompoundTag t) { return t.contains("nation") ? t.getString("nation") : null; }
}
