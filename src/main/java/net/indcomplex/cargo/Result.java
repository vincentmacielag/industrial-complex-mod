package net.indcomplex.cargo;

/** The answer to an action: ok, and one plain sentence for the player. */
public record Result(boolean ok, String message) {
    public static Result ok(String m) { return new Result(true, m); }
    public static Result no(String m) { return new Result(false, m); }
}
