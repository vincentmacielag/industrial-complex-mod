package net.indcomplex.cargo;

/** A fixed place: a sea port, a pickup yard or an airport. Ids are "port:nation", "yard:siteId", "air:airportId".
 *  A Loading Bay is "bay:x,y,z" (not in the fixed table, see {@link Places#bay}). */
public record Place(String id, Type type, String name, String nation, int x, int z, int landmass, String issuer) {
    public enum Type { PORT, YARD, AIRPORT, BAY, MINE }
}
