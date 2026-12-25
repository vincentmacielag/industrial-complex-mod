package net.indcomplex;

/** Connections between modules that were built separately. Runs last in Modules.init. */
public final class Links {
    private Links() {}
    public static void init() {
        // business partners may drive company cars and handle company shipments
        net.indcomplex.cars.CivilianCar.partnerCheck = (owner, p) -> net.indcomplex.business.Business.canUse(p.getUUID(), owner);
        net.indcomplex.ship.Ship.CAN_USE = net.indcomplex.business.Business::canUse;
        var old = net.indcomplex.ship.Reach.SAME_LAND;
        net.indcomplex.ship.Reach.SAME_LAND = (lv, a, b) -> {
            var m = net.indcomplex.map.NationMap.of(lv);
            if (m == null) return old.test(lv, a, b);
            int x = land(m, a), y = land(m, b);
            return x != 0 && x == y;
        };
        // a country stays lit while at least one of its power plants runs (or while none is built yet)
        net.indcomplex.power.Power.nationHasPower = (lv, nation) -> {
            boolean any = false;
            for (var p : net.indcomplex.energy.PlantLink.all(lv)) if (p.nation().equals(nation)) { any = true; if (net.indcomplex.energy.PlantLink.running(lv, p)) return true; }
            return !any;
        };
    }
    private static int land(net.indcomplex.map.NationMap m, net.minecraft.core.BlockPos p) {
        long best = Long.MAX_VALUE; int id = m.mainLandmass();
        if ((long) p.getX() * p.getX() + (long) p.getZ() * p.getZ() < 1_000_000L) return m.roadGroup(id);   // spawn town
        for (var s : m.sites) { long dx = s.x() - p.getX(), dz = s.z() - p.getZ(), d = dx * dx + dz * dz; if (d < best) { best = d; id = s.landmass(); } }
        return m.roadGroup(id);
    }
}
