package net.indcomplex.machine.brand;

/** Part size classes: S fits in a hand, M a forearm, L a car part, XL a hull or rotor shaft. */
public enum PartSize {
    S("S", "small"), M("M", "medium"), L("L", "large"), XL("XL", "extra large");
    public final String tag, word;
    PartSize(String tag, String word) { this.tag = tag; this.word = word; }
}
