package net.indcomplex.landsale;

public enum LandSize {
    S(96, 1.0), M(192, 0.85), L(304, 0.7),
    XL(448, 0.6), XXL(608, 0.5);
    public final int side;
    public final double factor;
    LandSize(int side, double factor) { this.side = side; this.factor = factor; }
    /** The parcel of this size around (x, z), snapped to chunk edges. */
    public Area at(int x, int z) {
        int x0 = (x - side / 2 + 8) >> 4 << 4, z0 = (z - side / 2 + 8) >> 4 << 4;
        return new Area(x0, z0, x0 + side - 1, z0 + side - 1);
    }
}
