package net.indcomplex.company;

import net.indcomplex.business.BizData;
import net.indcomplex.business.BizOps;
import net.indcomplex.core.Checks;
import net.indcomplex.core.CompanyKind;
import net.indcomplex.core.Lanes;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

public final class CompanyModule {
    private CompanyModule() {}

    public static final String OFF = "Company features are switched off on this server. Your companies, money and property are safe.";
    /** False when the server's config list features.lanesOff names "company". */
    public static boolean on() { return Lanes.on("company"); }

    /** Switched off: nobody founds or signs up for a second company. null = go ahead. */
    public static String refuseExtra(BizData bd, java.util.UUID u) {
        return !on() && !bd.of(u).isEmpty() ? OFF : null;
    }

    public static void init(IEventBus modBus) {
        modBus.addListener(CompanyNet::register);
        NeoForge.EVENT_BUS.addListener(CompanyNet::commands);
        CompanyKind.lookup = id -> {
            var s = ServerLifecycleHooks.getCurrentServer();
            return s == null ? "" : CompanyData.get(s).type(id);
        };
        BizOps.ON_CLOSED.add((bd, id) -> {
            var s = ServerLifecycleHooks.getCurrentServer();
            if (s != null && BizData.get(s) == bd) CompanyData.get(s).forget(id);   // not for the self-check's scratch companies
        });
        Checks.add("company", CompanyCheck::run);
    }
}
