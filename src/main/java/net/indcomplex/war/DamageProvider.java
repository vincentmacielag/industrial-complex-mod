/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.war;

import net.indcomplex.economy.Money;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.Provider;
import net.indcomplex.hq.Row;
import net.indcomplex.hq.Tab;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.UUID;

final class DamageProvider implements Provider {
    @Override public String id() { return "damage"; }
    @Override public Tab tab() { return Tab.DAMAGE; }

    @Override public List<Row> rows(ServerPlayer p) {
        if (!Repair.on()) return List.of();
        UUID id = p.getUUID();
        DamageData.Owner o = DamageData.get(p.server).owners.get(id);
        if (o == null || o.items.isEmpty()) return List.of();
        long queued = o.items.stream().filter(i -> i.status == DamageData.Status.QUEUED).count();
        long waiting = o.items.size() - queued;
        long cost = Repair.cost(p.server, o.items);
        String detail = waiting > 0 ? waiting + " broken blocks, " + Money.fmt(cost) + " to repair" + (queued > 0 ? "; " + queued + " being built" : "") : "Paid, " + queued + " blocks left to build";
        String alert = waiting > 0 ? waiting + " broken blocks from a fight are waiting for repair." : "";
        return List.of(new Row("", "walls", "War damage", detail, alert, List.of(Action.of("open", "Open list"))));
    }

    @Override public Outcome act(ServerPlayer p, String action, CompoundTag args) {
        if (!Repair.on()) return Outcome.no("War damage is turned off on this server.");
        if (!action.equals("open")) return Outcome.no("That button does nothing here.");
        Repair.sync(p, true, "");
        return Outcome.yes("");   // empty: the headquarters screen leaves the damage list in front
    }
}
