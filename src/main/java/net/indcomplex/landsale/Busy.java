package net.indcomplex.landsale;

import net.indcomplex.property.Claim;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

public final class Busy {
    private Busy() {}
    private static final List<Function<Claim, String>> HOLDERS = new CopyOnWriteArrayList<>();
    /** holder: null = free, else one sentence saying what to do first. */
    public static void add(Function<Claim, String> holder) { HOLDERS.add(holder); }
    public static String why(Claim c) {
        for (var h : HOLDERS) { String s = h.apply(c); if (s != null) return s; }
        return null;
    }
}
