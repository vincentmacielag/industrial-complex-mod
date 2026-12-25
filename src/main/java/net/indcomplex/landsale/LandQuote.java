package net.indcomplex.landsale;

import java.util.List;

public record LandQuote(Area area, LandSize size, String nation, boolean coast, long price, long sellBack, long powerFee, List<Refusal> refusals) {
    public boolean ok() { return refusals.isEmpty(); }
}
