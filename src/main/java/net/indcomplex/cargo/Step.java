/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo;

/** POSITION = paid empty leg to the start. RETURN = empty leg home after a one-off trip, or the way back after Turn back.
 *  WAIT = stands still, costs nothing, the job's status sentence says what it waits for. */
public enum Step { POSITION, LOAD, TRAVEL, UNLOAD, SETTLE, RETURN, WAIT, DONE }
