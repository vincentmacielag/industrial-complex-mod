/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.report;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Checks;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * "/bug &lt;text&gt;" for every player: one text file in &lt;world&gt;/indc_reports/ and one [INDC-BUG] line in the server log.
 * "/bug list" for ops. Nothing in the world changes and nothing leaves the server.
 */
public final class Reports {
    private Reports() {}
    public static final int MAX_FILES = 200, PER_HOUR = 20;
    static final String DIR = "indc_reports";
    private static final Pattern NAME = Pattern.compile("report-(\\d+)\\.txt");
    private static final Map<UUID, ArrayDeque<Long>> SENT = new HashMap<>();

    public static void init() {
        NeoForge.EVENT_BUS.addListener(Reports::commands);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> ChatLog.forget(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> { ChatLog.clear(); SENT.clear(); });
        Checks.add("bug", ReportCheck::run);
    }

    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("bug")
                .executes(c -> {
                    c.getSource().sendFailure(Component.translatableWithFallback("chat.indcomplex.bug.usage", "Type what went wrong after /bug, for example: /bug the lathe stopped"));
                    return 0;
                })
                // "list" is a literal, so it has to file "/bug list is empty" itself: brigadier will not fall back to the text argument
                .then(Commands.literal("list")
                        .executes(c -> c.getSource().hasPermission(2) ? list(c.getSource()) : file(c.getSource().getPlayerOrException(), "list"))
                        .then(Commands.argument("rest", StringArgumentType.greedyString()).executes(c ->
                                file(c.getSource().getPlayerOrException(), "list " + StringArgumentType.getString(c, "rest")))))
                .then(Commands.argument("text", StringArgumentType.greedyString()).executes(c ->
                        file(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "text")))));
    }

    private static Path folder(net.minecraft.server.MinecraftServer s) { return s.getWorldPath(LevelResource.ROOT).resolve(DIR); }

    private static int file(ServerPlayer p, String raw) {
        if (!allowed(p.getUUID(), System.currentTimeMillis())) {
            p.sendSystemMessage(Component.translatableWithFallback("chat.indcomplex.bug.limit", "That is %s reports in an hour. Please try again later.", PER_HOUR));
            return 0;
        }
        String text = oneLine(raw, 500);
        try {
            Path dir = folder(p.server);
            Files.createDirectories(dir);
            int n = save(dir, p, text);
            IndComplex.LOG.info("[INDC-BUG] report {} by {} at {} : {}", n, p.getGameProfile().getName(), Snapshot.where(p), text);
            p.sendSystemMessage(Component.translatableWithFallback("chat.indcomplex.bug.saved", "Saved as report %s. Thanks!", n));
            return n;
        } catch (IOException | RuntimeException x) {
            IndComplex.LOG.error("[INDC-BUG] not saved, by {} : {}", p.getGameProfile().getName(), text, x);
            p.sendSystemMessage(Component.translatableWithFallback("chat.indcomplex.bug.failed", "The report file could not be saved. Your text is in the server log."));
            return 0;
        }
    }

    /** Counts the report when it is allowed. */
    static boolean allowed(UUID player, long now) {
        ArrayDeque<Long> q = SENT.computeIfAbsent(player, u -> new ArrayDeque<>());
        while (!q.isEmpty() && now - q.peekFirst() >= 3_600_000L) q.removeFirst();
        if (q.size() >= PER_HOUR) return false;
        q.addLast(now);
        return true;
    }

    static void forgetLimit(UUID player) { SENT.remove(player); }

    /** Report number to file, lowest first. */
    static TreeMap<Integer, Path> files(Path dir) throws IOException {
        TreeMap<Integer, Path> out = new TreeMap<>();
        if (!Files.isDirectory(dir)) return out;
        try (Stream<Path> s = Files.list(dir)) {
            s.forEach(f -> {
                Matcher m = NAME.matcher(f.getFileName().toString());
                if (m.matches()) out.put(Integer.parseInt(m.group(1)), f);
            });
        }
        return out;
    }

    /** Writes the next numbered report; past {@link #MAX_FILES} the oldest go. */
    static int save(Path dir, ServerPlayer p, String text) throws IOException {
        TreeMap<Integer, Path> have = files(dir);
        int n = have.isEmpty() ? 1 : have.lastKey() + 1;
        Files.writeString(dir.resolve("report-" + n + ".txt"), Snapshot.full(p, n, text), StandardCharsets.UTF_8);
        while (have.size() >= MAX_FILES) Files.deleteIfExists(have.pollFirstEntry().getValue());
        return n;
    }

    private static int list(CommandSourceStack src) {
        try {
            var have = files(folder(src.getServer()));
            if (have.isEmpty()) {
                src.sendSuccess(() -> Component.translatableWithFallback("chat.indcomplex.bug.none", "No reports yet."), false);
                return 0;
            }
            src.sendSuccess(() -> Component.translatableWithFallback("chat.indcomplex.bug.list", "%s reports in the world folder %s. Newest first:", have.size(), DIR), false);
            int shown = 0;
            for (var e : have.descendingMap().entrySet()) {
                if (shown++ == 10) break;
                String time = "?", who = "?", text = "?";
                try {
                    List<String> lines = Files.readAllLines(e.getValue(), StandardCharsets.UTF_8);
                    for (String l : lines) {
                        if (l.isEmpty()) break;
                        if (l.startsWith("time: ")) time = l.length() >= 22 ? l.substring(11, 22) : l;
                        else if (l.startsWith("player: ")) who = l.substring(8).split(" ")[0];
                        else if (l.startsWith("text: ")) text = l.substring(6);
                    }
                } catch (IOException x) {
                    text = "(could not be read)";
                }
                String row = "#" + e.getKey() + " " + time.trim() + " " + who + ": " + oneLine(text, 90);
                src.sendSuccess(() -> Component.literal(row), false);
            }
            return have.size();
        } catch (IOException x) {
            src.sendFailure(Component.translatableWithFallback("chat.indcomplex.bug.unreadable", "The report folder could not be read: %s", x.toString()));
            return 0;
        }
    }

    /** No line breaks, control or colour codes, at most max characters. */
    static String oneLine(String s, int max) {
        String t = s.replaceAll("\u00a7.", "").replaceAll("[\\p{Cntrl}\u2028\u2029]+", " ").trim();
        return t.length() <= max ? t : t.substring(0, max) + "...";
    }
}
