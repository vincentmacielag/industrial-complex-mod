/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.strategic;

import java.util.function.IntConsumer;

/**
 * Client/server-safe bridge allowing StationScreen (and other naval UIs) to open the SLBM Launch Console
 * without creating a direct compile dependency on client strategic classes.
 */
public final class StrategicBridge {
    private StrategicBridge() {}

    /** Replaced on FMLClientSetupEvent by StrategicClient with SlbmLaunchScreen::openForShip. */
    public static IntConsumer openSlbmScreen = shipId -> {};
}
