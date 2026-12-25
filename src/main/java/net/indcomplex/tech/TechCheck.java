package net.indcomplex.tech;

import net.indcomplex.core.Checks;
import net.indcomplex.tech.factory.TechFactory;
import net.indcomplex.tech.office.TechOffice;
import net.indcomplex.tech.products.TechProducts;

/**
 * "/indc check tech": one part per developer. Each part reports with r.check, cleans up behind itself and runs {@code done}
 * exactly once (at once, or from a later r.after step). Never call r.done() in a part.
 */
final class TechCheck {
    private TechCheck() {}

    private interface Part { void run(Checks.Report r, Runnable done) throws Exception; }

    static void run(Checks.Report r) throws Exception {
        if (!Tech.on()) { r.check("tech is switched off on this server: nothing to check", true); r.done(); return; }
        Part[] parts = {TechProducts::check, TechFactory::check, TechOffice::check};
        int[] left = {parts.length};
        for (Part p : parts) p.run(r, () -> { if (--left[0] == 0) r.done(); });
    }
}
