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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.IOUtilities;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * The movers' own file, data/indc_movers.nbt. Not a SavedData: that only queues the write and forgets a failure. This one is written on the
 * server thread, atomically, read back, and throws. It changes only inside a transaction, so it can never drift from the world.
 */
final class Store {
    private static MinecraftServer of;
    private static CompoundTag root;

    private Store() {}

    static void forget() { of = null; root = null; }

    private static Path file(MinecraftServer s) { return s.getWorldPath(LevelResource.ROOT).resolve("data").resolve("indc_movers.nbt"); }

    static CompoundTag root(MinecraftServer s) {
        if (root != null && of == s) return root;
        Path f = file(s);
        CompoundTag r = new CompoundTag();
        if (Files.exists(f)) {
            try { r = NbtIo.readCompressed(f, NbtAccounter.unlimitedHeap()); }
            catch (IOException e) {
                // never start over an unreadable file: the loads on the truck would be gone for good
                throw new IllegalStateException("Industrial Complex: cannot read " + f + ". Restore it from a backup.", e);
            }
        }
        if (!r.contains("state")) r.put("state", new CompoundTag());
        of = s; root = r;
        return r;
    }

    static CompoundTag state(MinecraftServer s) { return root(s).getCompound("state"); }

    static void write(MinecraftServer s, CompoundTag next) throws IOException {
        Path f = file(s);
        Files.createDirectories(f.getParent());
        IOUtilities.writeNbtCompressed(next, f);
        if (!next.equals(NbtIo.readCompressed(f, NbtAccounter.unlimitedHeap()))) throw new IOException("read back differs: " + f);
        of = s; root = next;
    }

    static ListTag list(CompoundTag state, String key) {
        if (!state.contains(key)) state.put(key, new ListTag());
        return (ListTag) state.get(key);
    }

    static ListTag jobs(CompoundTag state) { return list(state, "jobs"); }
    static ListTag truck(CompoundTag state) { return list(state, "truck"); }

    static CompoundTag sub(CompoundTag state, String key) {
        if (!state.contains(key)) state.put(key, new CompoundTag());
        return state.getCompound(key);
    }

    static int gen(MinecraftServer s, UUID id) { return state(s).getCompound("gens").getInt(id.toString()); }
}
