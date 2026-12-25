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
import net.indcomplex.business.BizNet;
import net.indcomplex.business.BizOps;
import net.minecraft.server.level.ServerPlayer;

import java.util.function.BiConsumer;

public final class GroupOfficeLink {
    private GroupOfficeLink() {}

    private static boolean failed;

    public static void open(ServerPlayer p, String biz) {
        if (biz != null && !biz.isEmpty() && BizOps.select(BizData.get(p.server), p.getUUID(), biz) == null) BizNet.openBiz(p);
        else GroupNet.open(p);
    }

    static void connect() {
        try {
            BiConsumer<ServerPlayer, String> screen = GroupOfficeLink::open;
            Class.forName("net.indcomplex.tech.OfficeLinks").getField("open").set(null, screen);
        } catch (ClassNotFoundException e) {
            // no office computers in this build
        } catch (ReflectiveOperationException | RuntimeException e) {
            failed = true;
            net.indcomplex.IndComplex.LOG.error("[group] could not connect to the office computers", e);
        }
    }

    static boolean ok() { return !failed; }
}
