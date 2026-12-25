package net.indcomplex.hq;

public record Outcome(boolean ok, String say) {
    public static Outcome yes(String say) { return new Outcome(true, say); }
    public static Outcome no(String say) { return new Outcome(false, say); }
}
