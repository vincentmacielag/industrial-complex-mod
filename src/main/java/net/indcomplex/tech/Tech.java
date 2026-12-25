package net.indcomplex.tech;

import net.indcomplex.core.Checks;
import net.indcomplex.tech.factory.TechFactory;
import net.indcomplex.tech.office.TechOffice;
import net.indcomplex.tech.products.TechProducts;
import net.neoforged.bus.api.IEventBus;

public final class Tech {
    private Tech() {}
    public static final String LANE = "tech";

    public static boolean on() { return net.indcomplex.core.Lanes.on(LANE); }

    public static void init(IEventBus modBus) {
        TechProducts.init(modBus);
        TechFactory.init(modBus);
        TechOffice.init(modBus);
        Checks.add(LANE, TechCheck::run);
    }
}
