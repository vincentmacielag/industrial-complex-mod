package net.indcomplex.oil.site;

public enum Role {
    REFINERY_OPERATOR("Refinery Operator", 600, "titanium_tech"),
    BARREL_FILLER("Barrel Filler", 350, "smelter_worker"),
    DEPOT_LOADER("Depot Loader", 350, "steelworker"),
    DRIVER("Shipping Driver", 600, "salesperson"),
    MANAGER("Site Manager", 2000, "exec");

    public final String title;
    public final int wage;
    /** texture name under textures/entity/npc */
    public final String skin;

    Role(String title, int wage, String skin) { this.title = title; this.wage = wage; this.skin = skin; }
}
