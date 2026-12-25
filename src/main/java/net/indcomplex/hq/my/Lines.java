package net.indcomplex.hq.my;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Lines {
    private Lines() {}
    private static final Map<String, Line> LINES = new LinkedHashMap<>();

    /** The same id replaces. */
    public static void register(Line l) { LINES.put(l.id(), l); }
    public static Line get(String id) { return LINES.get(id); }
    public static List<Line> all() {
        List<Line> out = new ArrayList<>();
        for (Line l : LINES.values()) if (l.on()) out.add(l);
        return out;
    }
}
