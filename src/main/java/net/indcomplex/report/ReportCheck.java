/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.report;

import net.indcomplex.core.Checks;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.UUID;
import java.util.stream.Stream;

/** "/indc check bug": runs the real writer into a temporary folder; the world's report folder is not touched. */
final class ReportCheck {
    private ReportCheck() {}

    static void run(Checks.Report r) throws Exception {
        ServerPlayer p = FakePlayerFactory.getMinecraft(r.server.overworld());
        Path dir = Files.createTempDirectory("indc_bug_check");
        try {
            ChatLog.forget(p.getUUID());
            p.sendSystemMessage(Component.literal("bug check chat line"));
            r.check("a chat line the mod sends is remembered", ChatLog.of(p.getUUID()).stream().anyMatch(s -> s.contains("bug check chat line")), "ReportChatMixin did not run");
            for (int i = 0; i < ChatLog.KEEP + 5; i++) p.sendSystemMessage(Component.literal("line " + i));
            r.check("only the last " + ChatLog.KEEP + " lines are kept", ChatLog.of(p.getUUID()).size() == ChatLog.KEEP, ChatLog.of(p.getUUID()).size());

            int n = Reports.save(dir, p, "check text");
            String file = Files.readString(Reports.files(dir).get(n), StandardCharsets.UTF_8);
            for (String key : new String[]{"time: ", "mod: ", "player: ", "text: check text", "where: ", "server tick: ", "held: ", "company: ", "block: ", "entity: ", "[orders]", "[chat"})
                r.check("the report has " + key.trim(), file.contains("\n" + key));
            r.check("no part of the report failed", !file.contains("could not tell ("), file);

            for (int i = 0; i < Reports.MAX_FILES; i++) n = Reports.save(dir, p, "fill");
            var have = Reports.files(dir);
            r.check("at most " + Reports.MAX_FILES + " files", have.size() == Reports.MAX_FILES, have.size());
            r.check("the newest is kept and the oldest dropped", have.lastKey() == n && have.firstKey() == n - Reports.MAX_FILES + 1);

            UUID who = UUID.randomUUID();
            boolean all = true;
            for (int i = 0; i < Reports.PER_HOUR; i++) all &= Reports.allowed(who, 1000);
            r.check(Reports.PER_HOUR + " reports an hour are taken", all);
            r.check("one more is refused", !Reports.allowed(who, 2000));
            r.check("an hour later it works again", Reports.allowed(who, 3_700_000));
            Reports.forgetLimit(who);
        } finally {
            ChatLog.forget(p.getUUID());
            delete(dir);
        }
        r.done();
    }

    private static void delete(Path dir) throws IOException {
        try (Stream<Path> s = Files.walk(dir)) {
            for (Path f : s.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(f);
        }
    }
}
