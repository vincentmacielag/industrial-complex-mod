/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.movers;

import net.indcomplex.IndComplex;
import net.indcomplex.automation.PadRegistry;
import net.indcomplex.business.BizData;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.licensing.LicData;
import net.indcomplex.machine.MachinePartBlock;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * One move step as a list of final values ("this cell is air", "this account holds $X"). Applying it twice gives the same result, so a step cut
 * short by a kill is applied again at server start, before the first tick.
 */
final class Tx {
    static final String GEN = "indc_move_gen";
    /** set on an entity while the movers take it: it must not hand back what it carries, that travels with it */
    static final String MOVING = "indc_moving";
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    private Tx() {}

    /** Self-check only: 1 = stop after the file says "pending", 2 = stop before it is closed. As a kill there would. */
    static int testStop;

    // ---------------------------------------------------------------- ops
    static CompoundTag cell(BlockPos p, BlockState st, CompoundTag be) {
        CompoundTag o = op("cell");
        o.putLong("p", p.asLong());
        o.put("state", NbtUtils.writeBlockState(st));
        if (be != null) o.put("be", be);
        return o;
    }

    static CompoundTag air(BlockPos p) { return cell(p, Blocks.AIR.defaultBlockState(), null); }

    static CompoundTag entityGone(UUID id, int gen) { CompoundTag o = op("egone"); o.putUUID("id", id); o.putInt("gen", gen); return o; }

    static CompoundTag entityPut(UUID id, int gen, CompoundTag nbt) { CompoundTag o = op("eput"); o.putUUID("id", id); o.putInt("gen", gen); o.put("nbt", nbt); return o; }

    static CompoundTag shop(String key, CompoundTag rec) { CompoundTag o = op("shop"); o.putString("key", key); if (rec != null) o.put("rec", rec); return o; }

    static CompoundTag licence(String key, UUID holder) { CompoundTag o = op("lic"); o.putString("key", key); if (holder != null) o.putUUID("holder", holder); return o; }

    static CompoundTag pad(UUID owner, BlockPos p, boolean present) { CompoundTag o = op("pad"); o.putUUID("owner", owner); o.putLong("p", p.asLong()); o.putBoolean("present", present); return o; }

    static CompoundTag money(String account, long balance, String line) { CompoundTag o = op("money"); o.putString("account", account); o.putLong("balance", balance); o.putString("line", line); return o; }

    private static CompoundTag op(String t) { CompoundTag o = new CompoundTag(); o.putString("t", t); return o; }

    // ---------------------------------------------------------------- money
    static long balance(MinecraftServer s, String account) {
        String id = account.substring(account.indexOf(':') + 1);
        if (account.startsWith("biz:")) { BizData.Biz b = BizData.get(s).biz.get(id); return b == null ? 0 : b.balance; }
        return EconData.get(s).balance(UUID.fromString(id));
    }

    // ---------------------------------------------------------------- run
    /** What stops a step right now, or null. */
    static String blocked(MinecraftServer s) {
        if (s.overworld().noSave) return "Waiting for the server to finish saving.";
        File root = s.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toFile();
        if (root.getUsableSpace() < (2L << 30)) return "Not enough free disk space on the server (2 GB needed).";
        return null;
    }

    /** Test switch: -Dindc.movers.haltAt=T3|T4|T5|T6 kills the process there. */
    private static void halt(String at) {
        if (at.equals(System.getProperty("indc.movers.haltAt"))) {
            IndComplex.LOG.warn("movers: halting at {}", at);
            Runtime.getRuntime().halt(9);
        }
    }

    private static boolean save(MinecraftServer s, String when) {
        long t = System.nanoTime();
        boolean ok = s.saveEverything(true, true, false);
        IndComplex.LOG.info("movers: save {} the step took {} ms", when, (System.nanoTime() - t) / 1_000_000);
        return ok;
    }

    /** True when the step is done. False: nothing changed. Once the file says "pending", a failure stops the server: start-up finishes the step. */
    static boolean run(MinecraftServer s, List<CompoundTag> ops, CompoundTag after) {
        if (blocked(s) != null) return false;
        for (ServerPlayer p : s.getPlayerList().getPlayers()) if (p.containerMenu != p.inventoryMenu) p.closeContainer();
        if (!save(s, "before")) return false;
        CompoundTag pending = new CompoundTag();
        ListTag l = new ListTag();
        l.addAll(ops);
        pending.put("ops", l);
        pending.put("after", after);
        CompoundTag next = Store.root(s).copy();
        next.put("pending", pending);
        try { Store.write(s, next); }
        catch (Exception e) { IndComplex.LOG.error("movers: cannot write the movers file, nothing moved", e); return false; }
        halt("T3");
        if (testStop == 1) return true;
        finish(s);
        return true;
    }

    /** Applies what is pending and closes it. Also the whole of start-up recovery. */
    static void finish(MinecraftServer s) {
        CompoundTag pending = Store.root(s).getCompound("pending");
        if (!pending.contains("ops")) return;
        try {
            apply(s, pending.getList("ops", Tag.TAG_COMPOUND), pending.getInt("attempt"));
            halt("T4");
            if (!save(s, "after")) throw new IllegalStateException("the world would not save");
            halt("T5");
            if (testStop == 2) return;
            CompoundTag next = new CompoundTag();
            next.put("state", pending.getCompound("after"));
            Store.write(s, next);
            halt("T6");
        } catch (Exception e) {
            throw new IllegalStateException("Industrial Complex movers: a move step failed half way. Restart the server to finish it "
                    + "(last resort, only with a restored backup: -Dindc.movers.dropPending=true).", e);
        }
    }

    static void recover(MinecraftServer s) {
        CompoundTag root = Store.root(s);
        if (!root.contains("pending")) return;
        CompoundTag next = root.copy();
        if (Boolean.getBoolean("indc.movers.dropPending")) next.remove("pending");
        else next.getCompound("pending").putInt("attempt", next.getCompound("pending").getInt("attempt") + 1);
        try { Store.write(s, next); }
        catch (Exception e) { throw new IllegalStateException("movers: cannot write the movers file", e); }
        IndComplex.LOG.warn("movers: finishing a move step that was cut short");
        finish(s);
    }

    private static void apply(MinecraftServer s, ListTag ops, int attempt) {
        ServerLevel lv = s.overworld();
        var blocks = lv.holderLookup(Registries.BLOCK);
        List<CompoundTag> cells = new ArrayList<>();
        for (Tag t : ops) if (((CompoundTag) t).getString("t").equals("cell")) cells.add((CompoundTag) t);
        // block entities first: a block that goes without one drops nothing
        for (CompoundTag o : cells) { BlockPos p = BlockPos.of(o.getLong("p")); lv.getChunkAt(p); lv.removeBlockEntity(p); }
        // machine parts that go: lose their link before the controller looks for them
        for (CompoundTag o : cells) lv.setBlock(BlockPos.of(o.getLong("p")), NbtUtils.readBlockState(blocks, o.getCompound("state")), FLAGS);
        for (CompoundTag o : cells) {
            BlockPos p = BlockPos.of(o.getLong("p"));
            BlockState st = lv.getBlockState(p);
            if (o.contains("be")) {
                BlockEntity be = BlockEntity.loadStatic(p, st, o.getCompound("be"), lv.registryAccess());
                if (be == null) throw new IllegalStateException("cannot rebuild the block entity at " + p);
                lv.setBlockEntity(be);
                be.setChanged();
            }
            lv.getChunkAt(p).setUnsaved(true);
            lv.sendBlockUpdated(p, st, st, Block.UPDATE_CLIENTS);
            lv.invalidateCapabilities(p);
        }
        for (Tag t : ops) {
            CompoundTag o = (CompoundTag) t;
            switch (o.getString("t")) {
                case "egone" -> {
                    UUID id = o.getUUID("id");
                    generation(s, id, o.getInt("gen") + attempt);
                    drop(lv, id);
                }
                case "eput" -> {
                    UUID id = o.getUUID("id");
                    int gen = o.getInt("gen") + attempt;
                    generation(s, id, gen);
                    drop(lv, id);
                    CompoundTag nbt = o.getCompound("nbt").copy();
                    Store.sub(nbt, "NeoForgeData").putInt(GEN, gen);
                    Entity e = EntityType.create(nbt, lv).orElseThrow(() -> new IllegalStateException("cannot rebuild a worker or robot"));
                    lv.getChunkAt(e.blockPosition());
                    if (!lv.addFreshEntity(e)) throw new IllegalStateException("a worker or robot could not be put down");
                }
                case "shop" -> {
                    ShopRegistry reg = ShopRegistry.get(s);
                    String key = o.getString("key");
                    if (!o.contains("rec")) reg.recs.remove(key);
                    else {
                        CompoundTag r = o.getCompound("rec");
                        ShopRegistry.Rec rec = new ShopRegistry.Rec();
                        rec.dim = r.getString("dim");
                        rec.pos = BlockPos.of(r.getLong("pos"));
                        if (r.hasUUID("owner")) rec.owner = r.getUUID("owner");
                        rec.seen = r.getLong("seen");
                        rec.paused = r.getBoolean("paused");
                        rec.snap = r.getCompound("snap").copy();
                        for (Tag q : r.getList("queue", Tag.TAG_STRING)) rec.queue.add(q.getAsString());
                        reg.recs.put(key, rec);
                    }
                    reg.setDirty();
                }
                case "lic" -> {
                    LicData d = LicData.get(s);
                    if (o.hasUUID("holder")) d.holders.put(o.getString("key"), o.getUUID("holder"));
                    else d.holders.remove(o.getString("key"));
                    d.setDirty();
                }
                case "pad" -> {
                    PadRegistry r = PadRegistry.get(lv);
                    if (o.getBoolean("present")) r.add(o.getUUID("owner"), BlockPos.of(o.getLong("p")));
                    else r.remove(BlockPos.of(o.getLong("p")));
                    r.setDirty();
                }
                case "money" -> {
                    String account = o.getString("account"), id = account.substring(account.indexOf(':') + 1);
                    long delta = o.getLong("balance") - balance(s, account);
                    if (delta == 0) break;
                    if (account.startsWith("biz:")) {
                        BizData bd = BizData.get(s);
                        BizData.Biz b = bd.biz.get(id);
                        if (b == null) break;
                        b.balance += delta;
                        b.book(Bank.day(s), "spending", delta);
                        b.note("D" + Bank.day(s) + "  " + (delta < 0 ? "-" : "+") + "$" + String.format("%,d", Math.abs(delta)) + "  " + o.getString("line"));
                        bd.setDirty();
                    } else EconData.get(s).add(UUID.fromString(id), delta, o.getString("line"), Bank.day(s));
                }
                default -> { }
            }
        }
    }

    /** The number a copy must carry to be let in: kept live for the join check and in the state the step ends with. */
    private static void generation(MinecraftServer s, UUID id, int gen) {
        Store.sub(Store.state(s), "gens").putInt(id.toString(), gen);
        CompoundTag after = Store.root(s).getCompound("pending").getCompound("after");
        Store.sub(after, "gens").putInt(id.toString(), gen);
    }

    private static void drop(ServerLevel lv, UUID id) {
        Entity e = lv.getEntity(id);
        if (e == null) return;
        e.getPersistentData().putBoolean(MOVING, true);
        e.discard();
    }
}
