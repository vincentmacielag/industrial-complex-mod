package net.indcomplex.estate;

import java.util.List;

public final class NotHere {
    private NotHere() {}
    public record Entry(String what, String why) {}
    public static final List<Entry> ALL = List.of(
            new Entry("Oil wells and refineries", "They go on the oil plots only. Your shipping company brings the barrels."),
            new Entry("Mines and quarries", "The ore is where it is in the ground. Your shipping company brings it."),
            new Entry("Shipyards and dry docks", "They need deep water."),
            new Entry("Ports", "They need the coast."),
            new Entry("Airports and runways", "Aircraft are kept in a hangar at a major airport."));
}
