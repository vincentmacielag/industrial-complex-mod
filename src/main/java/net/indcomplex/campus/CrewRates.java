package net.indcomplex.campus;

final class CrewRates {
    private CrewRates() {}
    /** Site works per block of ground, before the firm's factor. */
    static final double GROUND_PER_BLOCK = 3.0;
    /** How the site works price splits over the stages. */
    static final double CLEAR = 0.35, LEVEL = 0.30, ROADS = 0.20, FENCE = 0.15;
    /** Of a building's price: the foundation; the rest is the building. */
    static final double FOUNDATION = 0.10;
    static final double DEPOSIT = 0.20, UNDONE_BACK = 0.90;
    static final int SLOPE = 8, CREWS = 2, RETRY_TICKS = 600, BLOCKS_PER_TICK = 200, COLUMNS_PER_TICK = 64;
    static final long NANOS_PER_TICK = 5_000_000L;
    /** A building goes up over at least this many ticks, a ground job over at least GROUND_TICKS. */
    static final int BUILD_TICKS = 2400, GROUND_TICKS = 600;
    static final int LEFT_LIMIT = 24;
}
