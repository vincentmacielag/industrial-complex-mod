/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.guide;

import net.neoforged.neoforge.common.ModConfigSpec;

/** config/indcomplex-guide-client.toml (client only: the clock in the top right). */
public final class GuideConfig {
    private GuideConfig() {}
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue SHOW_CLOCK, SHOW_MAP;
    public static final ModConfigSpec.IntValue MAP_ZOOM;
    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        SHOW_CLOCK = b.comment("Show the game clock and shop closing time in the top right corner (also toggled with a key).").define("showClock", true);
        SHOW_MAP = b.comment("Show the mini map in the top left corner (also toggled with a key).").define("showMiniMap", true);
        MAP_ZOOM = b.comment("Mini map zoom: 0 = near, 1 = middle, 2 = far.").defineInRange("miniMapZoom", 1, 0, 2);
        SPEC = b.build();
    }
    public static boolean showMap() { return !SPEC.isLoaded() || SHOW_MAP.get(); }
    public static int mapZoom() { return SPEC.isLoaded() ? MAP_ZOOM.get() : 1; }
    public static boolean showClock() { return !SPEC.isLoaded() || SHOW_CLOCK.get(); }
}
