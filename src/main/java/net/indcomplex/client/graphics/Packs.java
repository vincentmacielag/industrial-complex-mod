/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.graphics;

import net.indcomplex.IndComplex;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.util.ObfuscationReflectionHelper;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.stream.Stream;

/** The recommended shader packs: which one runs, which are in the shaderpacks folder, and switching between them. Works without Iris too: then nothing is ever active. */
public final class Packs {
    private Packs() {}

    /** file = how the pack's file name starts, small letters and digits only. */
    public enum Pack {
        REALISTIC("photon", "Realistic", "Photon", "https://modrinth.com/shader/photon-shader"),
        BALANCED("complementaryunbound", "Balanced", "Complementary Unbound", "https://www.complementary.dev/shaders/"),
        LIGHT("makeup", "Light", "MakeUp Ultra Fast", "https://modrinth.com/shader/makeup-ultra-fast-shaders");
        final String file, card, title, page;
        Pack(String file, String card, String title, String page) { this.file = file; this.card = card; this.title = title; this.page = page; }
        boolean is(String name) { return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "").startsWith(file); }
    }
    static final String LOADER_PAGE = "https://modrinth.com/mod/iris", ENGINE_PAGE = "https://modrinth.com/mod/sodium";

    private static final boolean LOADER = ModList.get() != null && ModList.get().isLoaded("iris");

    static boolean loader() { return LOADER && IrisLink.OK; }
    /** A shader pack is drawing the world right now. */
    public static boolean active() { return LOADER && IrisLink.inUse(); }

    static boolean shadowPass() { return LOADER && IrisLink.shadowPass(); }

    private static Path folder() { return FMLPaths.GAMEDIR.get().resolve("shaderpacks"); }
    private static Path config() { return FMLPaths.CONFIGDIR.get().resolve("iris.properties"); }

    private static Properties read() {
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(config())) { p.load(in); } catch (Exception e) { /* first start: Iris has not written it yet */ }
        return p;
    }

    /** File name of the pack that runs, or "" when shaders are off. */
    static String running() { return active() ? read().getProperty("shaderPack", "").trim() : ""; }

    /** File name of the newest copy of this pack in the shaderpacks folder, or null. */
    static String installed(Pack k) {
        try (Stream<Path> s = Files.list(folder())) {
            List<String> l = s.filter(f -> Files.isDirectory(f) || f.toString().toLowerCase(Locale.ROOT).endsWith(".zip")).map(f -> f.getFileName().toString()).filter(k::is).sorted().toList();
            return l.isEmpty() ? null : l.get(l.size() - 1);
        } catch (Exception e) { return null; }
    }

    /** Switches to an installed pack; returns what to tell the player. */
    static String use(Pack k) {
        if (!loader()) return "Shader loader is not installed.";
        String name = installed(k);
        if (name == null) return "This pack is not installed.";
        String byHand = "Open Options > Video Settings > Shader Packs, click \"" + name + "\" and then Apply.";
        try {
            settings(k, name);
            Properties p = read();
            p.setProperty("shaderPack", name);
            p.setProperty("enableShaders", "true");
            Files.createDirectories(config().getParent());
            try (OutputStream o = Files.newOutputStream(config())) { p.store(o, "This file stores configuration options for Iris, such as the currently active shaderpack"); }
            return reload() ? "" : "Chosen for the next start of the game. To see it now: " + byHand;
        } catch (Exception e) {
            IndComplex.LOG.warn("Graphics: could not switch to {}: {}", name, e.toString());
            return byHand;
        }
    }

    static String off() {
        if (!loader()) return "Shader loader is not installed.";
        return IrisLink.enable(false) ? "" : "Open Options > Video Settings > Shader Packs and turn shaders off there.";
    }

    /** Our settings go beside the pack, only when it has none yet: nobody's own settings are ever replaced. */
    private static void settings(Pack k, String name) throws java.io.IOException {
        Path to = folder().resolve(name + ".txt");
        if (Files.exists(to)) return;
        try (InputStream in = Packs.class.getResourceAsStream("/assets/indcomplex/graphics/" + k.file + ".txt")) { if (in != null) Files.copy(in, to); }
    }

    /** Iris reads its settings file again when its own "Reload Shaders" key is used: press that key once, without touching any other mod's key. */
    private static boolean reload() {
        for (KeyMapping key : Minecraft.getInstance().options.keyMappings)
            if (key.getName().equals("iris.keybind.reload")) try {
                ObfuscationReflectionHelper.setPrivateValue(KeyMapping.class, key, 1, "clickCount");
                return true;
            } catch (RuntimeException e) { return false; }
        return false;
    }

    /** Test scripts: "pack photon", "pack none". */
    public static String test(String s) {
        if (s.equals("none")) return off();
        for (Pack k : Pack.values()) if (k.file.startsWith(s)) return use(k);
        return "no such pack";
    }
}
