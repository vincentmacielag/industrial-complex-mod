/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.construct;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class Looks {
    private Looks() {}

    public static final int BASE = 100;
    /** saved by place in this list: only ever add at the end (tools/looks/kit.py has the same list) */
    private static final String[] IDS = {"mill", "tiltup", "timber", "highbay", "campus", "shed",
            "tidewater", "cape", "mesa", "vintage"};
    private static final String[] NAMES = {"Brick Mill", "Concrete Tilt-Up", "Timber and Black Steel", "White High-Bay",
            "Glass Campus", "Corrugated Steel Works",
            "Tidewater Yard", "Cape White", "Mesa Range", "Classic Space Age"};

    private static final Map<String, List<Integer>> OF = new ConcurrentHashMap<>();

    /** the style numbers of the looks this piece has; empty for most pieces. A look whose file does not load (a block of
     *  it is not in this build) is not offered, so nobody pays for a look and gets the standard building. */
    public static List<Integer> of(String piece) {
        return OF.computeIfAbsent(piece, k -> {
            List<Integer> out = new ArrayList<>();
            for (int i = 0; i < IDS.length; i++)
                if (Halls.local(k + "__" + IDS[i]) != null) out.add(BASE + i);
            return List.copyOf(out);
        });
    }

    /** 042 milsite: the style number of a look's id, 0 = standard */
    public static int number(String id) {
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return BASE + i;
        return 0;
    }

    public static boolean has(String piece, int style) { return of(piece).contains(style); }

    public static String name(int style) {
        int i = style - BASE;
        return i >= 0 && i < NAMES.length ? NAMES[i] : "Standard";
    }

    /** texture path of the small picture of this piece in this look; 1 and 2 = the second and third tier of a piece with tiers */
    public static String picture(String piece, int style) {
        int i = style - BASE;
        return "textures/gui/looks/" + piece + "__" + (i >= 0 && i < IDS.length ? IDS[i] : style > 0 && style < 10 ? "t" + (style + 1) : "standard") + ".png";
    }

    /** the blocks of the look, or null when the standard building is to be used */
    static Plans.Local local(String piece, int style) {
        return has(piece, style) ? Halls.local(piece + "__" + IDS[style - BASE]) : null;
    }
}
