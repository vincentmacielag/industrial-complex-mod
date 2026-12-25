/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.minecraft.util.RandomSource;

public final class Names {
    private Names() {}
    private static final String[] FIRST = {"Dale", "Marcus", "Ellen", "Hank", "Priya", "Tomas", "Rosa", "Walt", "Ingrid", "Carlos", "June", "Boris", "Mei", "Gus", "Nadia",
            "Frank", "Lena", "Otis", "Dana", "Raj", "Kirk", "Beth", "Omar", "Vera", "Sam", "Hugo", "Tess", "Leon", "Ada", "Pete", "Nora", "Clyde", "Iris", "Mack", "Ruth", "Dmitri"};
    private static final String[] LAST = {"Becker", "Okafor", "Lindqvist", "Marsh", "Patel", "Novak", "Reyes", "Kowalski", "Brandt", "Alvarez", "Whitaker", "Tanaka", "Doyle",
            "Hartley", "Sokolov", "Pruitt", "Calloway", "Nguyen", "Ferraro", "Holloway", "Mbeki", "Castellano", "Rourke", "Vance", "Dunmore", "Ostrander", "Quill", "Barlow"};
    public static String random(RandomSource r) { return FIRST[r.nextInt(FIRST.length)] + " " + LAST[r.nextInt(LAST.length)]; }
}
