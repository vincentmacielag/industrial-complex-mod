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
