/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.security;

public final class ClientWanted {
    private ClientWanted() {}
    public static volatile int level, fadeSecs, alarmSecs;
    public static volatile long receivedAt;
    public static void set(int l, int fade, int alarm) { level = l; fadeSecs = fade; alarmSecs = alarm; receivedAt = System.currentTimeMillis(); }
}
