package net.indcomplex.defense;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class DefConfig {
    private DefConfig() {}
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue MISSILE_BLOCK_DAMAGE;
    public static final ModConfigSpec.DoubleValue MISSILE_POWER;
    public static final ModConfigSpec.BooleanValue GRENADE_BLOCK_DAMAGE;
    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        MISSILE_BLOCK_DAMAGE = b.comment("Tactical missiles destroy blocks (never inside protected areas such as the spawn town)").define("missileBlockDamage", true);
        MISSILE_POWER = b.comment("Explosion power of a tactical missile (TNT = 4)").defineInRange("missilePower", 6.0, 1.0, 20.0);
        GRENADE_BLOCK_DAMAGE = b.comment("Frag grenades destroy blocks (default off)").define("grenadeBlockDamage", false);
        SPEC = b.build();
    }
}
