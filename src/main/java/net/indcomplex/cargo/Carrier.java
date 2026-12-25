package net.indcomplex.cargo;

public enum Carrier {
    LINE("line", "shipping line", Mode.SEA), AIRFIRM("airfirm", "air cargo firm", Mode.AIR), HAULIER("haulier", "haulage firm", Mode.TRUCK);
    public final String id, label;
    public final Mode mode;
    Carrier(String id, String label, Mode mode) { this.id = id; this.label = label; this.mode = mode; }
    public static Carrier of(String id) {
        for (Carrier c : values()) if (c.id.equals(id)) return c;
        return null;
    }
}
