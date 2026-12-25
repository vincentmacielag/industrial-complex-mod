package net.indcomplex.economy;

public final class Money {
    private Money() {}
    public static String fmt(long v) { return (v < 0 ? "-$" : "$") + String.format("%,d", Math.abs(v)); }
}
