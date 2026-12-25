/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.economy;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

public final class ContractSections {
    private ContractSections() {}
    private static final Map<String, String> OF = new HashMap<>();
    static {
        try (var in = ContractSections.class.getResourceAsStream("/indcomplex_contract_sections.txt");
             var r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) {
                int bar = line.indexOf('|');
                if (line.startsWith("#") || bar < 0) continue;
                for (String id : line.substring(bar + 1).trim().split("\\s+")) OF.put(id, line.substring(0, bar));
            }
        } catch (Exception e) { throw new IllegalStateException("indcomplex_contract_sections.txt", e); }
    }
    public static String of(String item) { return OF.getOrDefault(item.substring(item.indexOf(':') + 1), "materials"); }
}
