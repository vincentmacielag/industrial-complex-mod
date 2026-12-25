/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.report;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The last {@value #KEEP} lines the mod sent each player, for /bug. Fed by {@code mixin.ReportChatMixin}.
 * "Sent by the mod" = a net.indcomplex class is on the call stack. Server side only: text a client prints by itself is not seen.
 */
public final class ChatLog {
    private ChatLog() {}
    public static final int KEEP = 30;
    private static final DateTimeFormatter AT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private static final class Line {
        String text, at;
        int times = 1;
    }

    private static final Map<UUID, ArrayDeque<Line>> LINES = new HashMap<>();

    public static void record(ServerPlayer p, Component msg, boolean overlay) {
        try {
            if (p == null || msg == null || !p.server.isSameThread() || !fromMod()) return;
            String text = Reports.oneLine((overlay ? "(action bar) " : "") + msg.getString(), 400);
            ArrayDeque<Line> q = LINES.computeIfAbsent(p.getUUID(), u -> new ArrayDeque<>());
            // a line that repeats (a held key, a timer) counts up and does not push the others out
            Line last = null;
            int back = 0;
            for (var it = q.descendingIterator(); it.hasNext() && back < 3; back++) {
                Line l = it.next();
                if (l.text.equals(text)) { last = l; break; }
            }
            if (last != null) {
                q.remove(last);
                last.times++;
            } else {
                last = new Line();
                last.text = text;
            }
            last.at = LocalTime.now().format(AT);
            q.addLast(last);
            while (q.size() > KEEP) q.removeFirst();
        } catch (Throwable ignored) {
            // recording must never break the message itself
        }
    }

    private static boolean fromMod() {
        String self = ChatLog.class.getName();
        return StackWalker.getInstance().walk(s -> s.anyMatch(f -> f.getClassName().startsWith("net.indcomplex.") && !f.getClassName().startsWith(self)));
    }

    /** Oldest first. */
    static List<String> of(UUID player) {
        List<String> out = new ArrayList<>();
        ArrayDeque<Line> q = LINES.get(player);
        if (q != null) for (Line l : q) out.add(l.at + "  " + l.text + (l.times > 1 ? "  (x" + l.times + ")" : ""));
        return out;
    }

    static void forget(UUID player) { LINES.remove(player); }
    static void clear() { LINES.clear(); }
}
