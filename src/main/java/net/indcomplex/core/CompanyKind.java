package net.indcomplex.core;

import java.util.function.Function;

public final class CompanyKind {
    private CompanyKind() {}
    /** Business id to kind. Default: no kinds exist. */
    public static volatile Function<String, String> lookup = id -> "";
    public static String of(String bizId) {
        if (bizId == null || bizId.isEmpty()) return "";
        String k = lookup.apply(bizId);
        return k == null ? "" : k;
    }
    public static boolean is(String bizId, String kind) { return kind.equals(of(bizId)); }
}
