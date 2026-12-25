/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.shop;

import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineItems;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/**
 * Every production machine that has ever ticked: last known state, owner and a job queue.
 * Machines tick this in (touch) about every two seconds; the Tablet's Shop floor app reads it, also for machines in unloaded chunks.
 */
public final class ShopRegistry extends SavedData {
    public static final int QUEUE_MAX = 5;

    public static final class Rec {
        public String dim = "minecraft:overworld";
        public BlockPos pos = BlockPos.ZERO;
        public UUID owner;
        public long seen;
        public boolean paused;
        public CompoundTag snap = new CompoundTag();
        public final List<String> queue = new ArrayList<>();   // "jobId:cycles"
        public String key() { return dim + "|" + pos.asLong(); }
    }

    public final Map<String, Rec> recs = new LinkedHashMap<>();

    public static ShopRegistry get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(ShopRegistry::new, ShopRegistry::load, null), "indc_shop");
    }

    // ------------------------------------------------------------------ ticking side
    public static void touch(ProductionMachineBlockEntity be) { touch(be, false); }
    public static void touchNow(ProductionMachineBlockEntity be) { touch(be, true); }
    private static void touch(ProductionMachineBlockEntity be, boolean force) {
        if (!(be.getLevel() instanceof ServerLevel sl)) return;
        long gt = sl.getGameTime();
        if (!force && Math.floorMod(gt + be.getBlockPos().hashCode(), 40) != 0) return;
        ShopRegistry reg = get(sl.getServer());
        String key = sl.dimension().location() + "|" + be.getBlockPos().asLong();
        Rec r = reg.recs.get(key);
        if (r == null) {
            r = new Rec();
            r.dim = sl.dimension().location().toString(); r.pos = be.getBlockPos().immutable();
            ServerPlayer near = sl.getNearestPlayer(r.pos.getX() + .5, r.pos.getY(), r.pos.getZ() + .5, 14, false) instanceof ServerPlayer sp ? sp : null;
            if (near != null) r.owner = near.getUUID();
            reg.recs.put(key, r);
            reg.setDirty();
        }
        r.seen = gt;
        CompoundTag snap = snapshot(be);
        if (!snap.equals(r.snap)) { r.snap = snap; reg.setDirty(); }
        if (!r.paused && !r.queue.isEmpty() && !be.running() && !be.inProcess()) {
            String[] q = r.queue.get(0).split(":");
            int cycles = q.length > 1 ? parse(q[1]) : 1;
            r.queue.remove(0);
            Job old = Jobs.get(q[0]) != null ? Jobs.get(q[0]) : Jobs.retired(q[0]);
            boolean on = be.remoteRun(q[0], cycles);
            if (on) be.startedByPlayer();
            if (!on && net.indcomplex.machine.SpecialJobs.moved(be.machineType(), old) && r.owner != null)
                net.indcomplex.economy.Bank.tell(sl.getServer(), r.owner, "Shop floor: the " + be.machineType().display + " at " + r.pos.toShortString()
                        + " dropped a queued order. " + net.indcomplex.machine.SpecialJobs.movedText(old), false);
            reg.setDirty();
        }
    }

    /** A machine was broken or picked up: its record goes with it (without this it stayed on the Shop floor app as a machine that no longer exists). */
    public static void removed(net.minecraft.world.level.Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel sl)) return;
        ShopRegistry reg = get(sl.getServer());
        if (reg.recs.remove(sl.dimension().location() + "|" + pos.asLong()) != null) reg.setDirty();
    }

    private static int parse(String s) { try { return Integer.parseInt(s); } catch (NumberFormatException e) { return 1; } }

    /** What the Tablet shows for one machine. */
    public static CompoundTag snapshot(ProductionMachineBlockEntity be) {
        CompoundTag t = new CompoundTag();
        t.putString("type", be.machineType().display);
        t.putString("typeId", be.machineType().id);
        t.putInt("tier", be.machineType().tier);
        if (be.listPaid() > 0) t.putLong("listPaid", be.listPaid());
        Job j = be.job();
        t.putString("jobId", j == null ? "" : j.id());
        t.putString("job", j == null ? "" : jobName(j));
        t.putBoolean("run", be.running());
        t.putBoolean("proc", be.inProcess());
        int total = Math.max(1, be.totalTicks());
        t.putFloat("frac", be.inProcess() ? Math.min(1f, be.progressTicks() / total) : 0f);
        t.putInt("left", be.inProcess() ? Math.max(0, Math.round((total - be.progressTicks()) / 20f)) : 0);
        t.putInt("parts", be.partsMade);
        t.putInt("grade", be.lastGrade);
        t.putInt("cycles", be.cyclesLeft);
        t.putBoolean("upg", be.has(MachineItems.Upgrade.AUTOMATION) || be.machineType().builtInFeed());
        t.putString("problem", problem(be));
        t.putString("status", be.status().text());
        return t;
    }

    public static String jobName(Job j) {
        return j.result().getHoverName().getString();
    }

    /** "" when the machine is fine, else a plain sentence about what is missing. */
    public static String problem(ProductionMachineBlockEntity be) {
        Job j = be.job();
        switch (be.status()) {
            case DAMAGED: return net.indcomplex.war.ThreatHooks.SKIP_DAMAGED;
            case MOVED: return j == null ? "Pick a part to make" : net.indcomplex.machine.SpecialJobs.movedText(j);
            case NO_JOB: return "Pick a part to make";
            case NO_INPUT: return j == null ? "Waiting for stock" : "Waiting for stock: " + missing(be, j);
            case NO_INSERT: return "Needs a cutting insert in the insert slot";
            case INSERT_TOO_WEAK: return "Insert is too weak for this metal";
            case OUTPUT_FULL: return "Output is full: empty it or add an output chest";
            case NOT_CLEAN, SWITCHED_OFF: return be.status().text();
            default: return "";
        }
    }

    public static String missing(ProductionMachineBlockEntity be, Job j) {
        StringBuilder b = new StringBuilder();
        for (Job.Input in : j.inputs()) {
            int have = be.count(in);
            if (have >= in.count()) continue;
            ItemStack[] items = in.ingredient().getItems();
            if (b.length() > 0) b.append(", ");
            b.append(in.count() - have).append(" more ").append(items.length > 0 ? items[0].getHoverName().getString() : "stock");
        }
        return b.length() == 0 ? "stock" : b.toString();
    }

    /** An installed machine belongs to its buyer, not to whoever happens to stand nearest. */
    public static void owner(ServerLevel sl, BlockPos pos, UUID who) {
        ShopRegistry reg = get(sl.getServer());
        String key = sl.dimension().location() + "|" + pos.asLong();
        Rec r = reg.recs.computeIfAbsent(key, k -> new Rec());
        r.dim = sl.dimension().location().toString(); r.pos = pos.immutable(); r.owner = who; r.seen = sl.getGameTime();
        reg.setDirty();
    }

    // ------------------------------------------------------------------ ownership
    /** The claim that covers this machine (overworld only), or null. */
    public static Claim claimAt(MinecraftServer s, Rec r) {
        if (!"minecraft:overworld".equals(r.dim)) return null;
        return PropertyData.get(s.overworld()).claimAt(r.pos.getX(), r.pos.getZ());
    }

    /** THE one ownership check for every Shop floor action (partners/business members come in through Claim.isMember; machines outside a claim belong to whoever placed them). */
    public static boolean mayUse(MinecraftServer s, ServerPlayer p, Rec r) {
        Claim c = claimAt(s, r);
        if (c != null && c.owner != null && c.isMember(p.getUUID())) return true;
        if (c != null && c.owner != null && !p.getUUID().equals(c.owner) && !c.ownerShares(p.getUUID())) return false;
        return net.indcomplex.business.Business.canUse(p, r.owner);
    }

    public List<Rec> mine(MinecraftServer s, ServerPlayer p) {
        List<Rec> out = new ArrayList<>();
        for (Rec r : recs.values()) if (mayUse(s, p, r)) out.add(r);
        out.sort(Comparator.comparingInt((Rec r) -> -r.snap.getInt("tier")).thenComparing(r -> r.snap.getString("type")).thenComparingLong(r -> r.pos.asLong()));
        return out;
    }

    /** Loaded machine for a record, or null (also drops records whose machine is gone). */
    public ProductionMachineBlockEntity loaded(MinecraftServer s, Rec r) {
        ServerLevel lv = null;
        for (ServerLevel l : s.getAllLevels()) if (l.dimension().location().toString().equals(r.dim)) lv = l;
        if (lv == null || !net.indcomplex.core.ChunkGate.has(lv, r.pos)) return null;
        var be = lv.getBlockEntity(r.pos);
        if (be instanceof ProductionMachineBlockEntity m) return m;
        recs.remove(r.key()); setDirty();
        return null;
    }

    /** last known crew entries per owner (so a worker in an unloaded chunk is still listed after a restart) */
    public final java.util.Map<java.util.UUID, java.util.Map<String, CompoundTag>> last = new java.util.HashMap<>();
    public final java.util.Map<String, CompoundTag> crews = new java.util.HashMap<>();

    // ------------------------------------------------------------------ save
    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag l = new ListTag();
        for (Rec r : recs.values()) {
            CompoundTag t = new CompoundTag();
            t.putString("dim", r.dim); t.putLong("pos", r.pos.asLong());
            if (r.owner != null) t.putUUID("owner", r.owner);
            t.putLong("seen", r.seen); t.putBoolean("paused", r.paused);
            t.put("snap", r.snap);
            ListTag q = new ListTag();
            for (String s : r.queue) q.add(StringTag.valueOf(s));
            t.put("queue", q);
            l.add(t);
        }
        tag.put("recs", l);
        ListTag lc = new ListTag();
        for (var e : last.entrySet()) for (CompoundTag c : e.getValue().values()) { CompoundTag t = c.copy(); t.putUUID("own", e.getKey()); lc.add(t); }
        tag.put("last", lc);
        CompoundTag cr = new CompoundTag();
        crews.forEach(cr::put);
        tag.put("crews", cr);
        return tag;
    }

    public static ShopRegistry load(CompoundTag tag, HolderLookup.Provider reg) {
        ShopRegistry d = new ShopRegistry();
        for (Tag x : tag.getList("recs", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            Rec r = new Rec();
            r.dim = t.getString("dim"); r.pos = BlockPos.of(t.getLong("pos"));
            if (t.hasUUID("owner")) r.owner = t.getUUID("owner");
            r.seen = t.getLong("seen"); r.paused = t.getBoolean("paused"); r.snap = t.getCompound("snap");
            for (Tag q : t.getList("queue", Tag.TAG_STRING)) r.queue.add(q.getAsString());
            d.recs.put(r.key(), r);
        }
        CompoundTag cr = tag.getCompound("crews");
        for (String k : cr.getAllKeys()) d.crews.put(k, cr.getCompound(k));
        for (Tag x : tag.getList("last", Tag.TAG_COMPOUND)) {
            CompoundTag t = ((CompoundTag) x).copy();
            if (!t.hasUUID("own")) continue;
            java.util.UUID o = t.getUUID("own"); t.remove("own");
            d.last.computeIfAbsent(o, k -> new java.util.HashMap<>()).put(t.getString("id"), t);
        }
        return d;
    }
}
