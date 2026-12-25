/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.townlife;

import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** Server-side dialogue sessions: a page with button labels and the action behind each button. */
public final class Talk {
    private Talk() {}
    public record Choice(String label, Consumer<ServerPlayer> act) {}
    public static final class Page {
        public final String text; public final List<Choice> choices = new ArrayList<>(); public int kind = 0;
        public Page(String text) { this.text = text; }
        public Page add(String label, Consumer<ServerPlayer> act) { choices.add(new Choice(label, act)); return this; }
    }
    record Session(int entityId, String name, String role, Page page) {}
    static final Map<UUID, Session> sessions = new HashMap<>();

    public static void open(ServerPlayer p, int entityId, String name, String role, Page page) {
        sessions.put(p.getUUID(), new Session(entityId, name, role, page));
        List<String> labels = new ArrayList<>(); for (Choice c : page.choices) labels.add(c.label());
        TownNet.send(p, new TownNet.PagePayload(entityId, name, role, page.text, labels, page.kind, false));
    }
    /** Show next page of the same conversation. */
    public static void next(ServerPlayer p, Page page) {
        Session s = sessions.get(p.getUUID());
        if (s == null) return;
        open(p, s.entityId, s.name, s.role, page);
    }
    public static void close(ServerPlayer p) {
        Session s = sessions.remove(p.getUUID());
        TownNet.send(p, new TownNet.PagePayload(s == null ? -1 : s.entityId, "", "", "", List.of(), 0, true));
    }
    static void choose(ServerPlayer p, int idx) {
        Session s = sessions.get(p.getUUID());
        if (s == null || idx < 0 || idx >= s.page.choices.size()) return;
        Choice c = s.page.choices.get(idx);
        c.act().accept(p);
        Session after = sessions.get(p.getUUID());
        if (after == s) close(p);   // action didn't open a new page: end the conversation
    }
}
