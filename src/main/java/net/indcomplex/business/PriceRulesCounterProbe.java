/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.business;

import java.util.UUID;

public final class PriceRulesCounterProbe {
    private PriceRulesCounterProbe() {}

    public static boolean run() {
        CounterLimit c = new CounterLimit();
        UUID boss = new UUID(35, 1), hand = new UUID(35, 2);
        BizData.Biz b = new BizData.Biz();
        b.members.put(hand, BizData.EMPLOYEE);
        b.members.put(boss, BizData.OWNER);
        boolean ok = boss.equals(CounterLimit.ownerOf(b, hand)) && hand.equals(CounterLimit.ownerOf((BizData.Biz) null, hand));
        for (int i = 0; i < CounterLimit.PER_DAY; i++) { ok &= !c.usedUp(boss, 7); c.count(boss, 7); }
        return ok && CounterLimit.PER_DAY == 24 && c.usedUp(boss, 7) && !c.usedUp(boss, 8) && !c.usedUp(hand, 7);
    }
}
