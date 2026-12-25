/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo;

/** HAUL: company cargo by truck, yard to the line's ship (port) or the air firm's plane (airport). BRING: own goods by truck
 *  between the Loading Bay and a warehouse. SEA / AIR: company cargo with own ship or plane. TRANSFER: own goods between
 *  warehouses with own ship or plane. CARRIED: own goods with an NPC shipping line or air cargo firm (no vehicle, no crew). */
public enum JobKind { HAUL, BRING, SEA, AIR, TRANSFER, CARRIED }
