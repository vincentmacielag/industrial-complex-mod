/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rail;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Client copy of the track data (filled by the LineSync payload) and client hooks; harmless on the server. */
public final class RailSide {
    private RailSide() {}
    public static final Map<Integer, Track> LINES = new ConcurrentHashMap<>();
    public static final Map<Integer, Integer> BUILT = new ConcurrentHashMap<>();
    public static volatile int version;
    public static Consumer<TrainEntity> startSound = e -> {};
    public static Track track(int id) { return LINES.get(id); }
}
