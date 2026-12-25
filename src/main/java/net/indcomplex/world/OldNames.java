/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.*;

/** Worlds saved before the nation was renamed to Ostrand: fixes the old name in the world's data files, once, before the world loads. Both names have seven letters, so the file layout stays the same. */
public final class OldNames {
    private static final String[][] PAIRS = {{old(false), "ostrand"}, {old(true), "Ostrand"}};
    private OldNames() {}

    /** The former name, put together here so that the rename script leaves it alone. */
    public static String old(boolean capital) { return (capital ? "Ost" : "ost") + "mark"; }
    public static String fix(String id) { return old(false).equals(id) ? "ostrand" : id; }

    public static void init() {
        net.indcomplex.core.Reg.ITEMS.addAlias(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("indcomplex", "flag_" + old(false)), net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("indcomplex", "flag_ostrand"));
        NeoForge.EVENT_BUS.addListener((ServerAboutToStartEvent e) -> run(e.getServer())); }

    private static void run(MinecraftServer server) {
        Path data = server.getWorldPath(LevelResource.ROOT).resolve("data");
        if (!Files.isDirectory(data)) return;
        try (Stream<Path> s = Files.list(data)) {
            List<Path> files = s.filter(p -> p.toString().endsWith(".dat")).toList();
            for (Path p : files) one(p);
        } catch (IOException ex) { LogUtils.getLogger().warn("old names: {}", ex.toString()); }
    }

    private static void one(Path p) {
        try {
            byte[] b;
            try (InputStream in = new GZIPInputStream(new BufferedInputStream(Files.newInputStream(p)))) { b = in.readAllBytes(); }
            int n = 0;
            for (String[] pr : PAIRS) n += swap(b, pr[0].getBytes(StandardCharsets.UTF_8), pr[1].getBytes(StandardCharsets.UTF_8));
            if (n == 0) return;
            Files.copy(p, p.resolveSibling(p.getFileName() + ".before_rename"), StandardCopyOption.REPLACE_EXISTING);
            Path tmp = p.resolveSibling(p.getFileName() + ".tmp");
            try (OutputStream out = new GZIPOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp)))) { out.write(b); }
            Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING);
            LogUtils.getLogger().info("old names: {} places in {}", n, p.getFileName());
        } catch (IOException ex) { LogUtils.getLogger().warn("old names: {}: {}", p.getFileName(), ex.toString()); }
    }

    private static int swap(byte[] b, byte[] from, byte[] to) {
        int n = 0;
        outer:
        for (int i = 0; i + from.length <= b.length; i++) {
            for (int j = 0; j < from.length; j++) if (b[i + j] != from[j]) continue outer;
            System.arraycopy(to, 0, b, i, to.length); n++; i += from.length - 1;
        }
        return n;
    }
}
