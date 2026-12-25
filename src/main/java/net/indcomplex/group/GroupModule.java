/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.group;

import net.indcomplex.business.BizData;
import net.indcomplex.business.BizOps;
import net.indcomplex.company.CompanyData;
import net.indcomplex.core.Checks;
import net.indcomplex.hq.Hq;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.Provider;
import net.indcomplex.hq.Row;
import net.indcomplex.hq.Tab;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.List;

public final class GroupModule {
    private GroupModule() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(GroupNet::register);
        NeoForge.EVENT_BUS.addListener(GroupNet::commands);
        Hq.register(new Provider() {
            @Override public String id() { return "group"; }
            @Override public Tab tab() { return Tab.GROUP; }
            @Override public List<Row> rows(ServerPlayer p) { return GroupView.rows(p, true); }
            @Override public Outcome act(ServerPlayer p, String action, CompoundTag args) {
                if (action.startsWith("form:")) { GroupNet.open(p); return Outcome.yes(""); }   // forms live on the screen of its own
                return GroupNet.perform(p, action, args);
            }
        });
        Checks.add("group", GroupCheck::run);
        GroupOfficeLink.connect();
        BizOps.ON_CLOSED.add((bd, id) -> {
            var s = ServerLifecycleHooks.getCurrentServer();
            if (s != null && BizData.get(s) == bd) GroupOps.closed(CompanyData.get(s), GroupData.get(s), id);
        });
    }
}
