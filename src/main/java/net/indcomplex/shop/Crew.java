package net.indcomplex.shop;

import net.indcomplex.core.Lanes;

public final class Crew {
    private Crew() {}

    public static boolean on() { return Lanes.on("crewfix"); }
}
