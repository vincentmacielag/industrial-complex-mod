package net.indcomplex.vehicles2;

import net.minecraft.world.level.Level;

public final class FuelPrice {
    private FuelPrice() {}
    public static volatile java.util.function.ToDoubleFunction<Level> perLitre = l -> 1.0;
    public static volatile java.util.function.ToDoubleFunction<Level> perLitreAviation = l -> 1.8;
    public static double price(Level l, boolean aviation) { return Math.max(0.1, (aviation ? perLitreAviation : perLitre).applyAsDouble(l)); }
}
