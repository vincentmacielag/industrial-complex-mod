package net.indcomplex.pharma;

import java.util.HashMap;
import java.util.Map;

/** Pay multiplier on the base price for pharma equipment (contracts + issuer bids). Read by economy/Contracts next to AeroPay. */
public final class PharmaPay {
    private PharmaPay() {}
    static final Map<String, Double> K = new HashMap<>();
    public static double k(String item) {
        if (item == null) return 1;
        int c = item.indexOf(':');
        return K.getOrDefault(c >= 0 ? item.substring(c + 1) : item, 1.0);
    }
}
