/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.core;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Extra market content from modules (regional traders, black-market arms dealers, builders supply, faction quartermasters).
 * The economy reads these: SELLERS add sell offers, BUYERS add buy bids, EXTRA prices items the economy does not price itself.
 * Companies listed in IN_PERSON_ONLY never show in the online/terminal market; you must visit them (better deals, rare goods).
 */
public final class Shops {
    private Shops() {}
    /** Price factor for an item id on a given day; 0 = not traded. Seller: x base price (0.6 = cheap). Buyer: x base price paid to the player. */
    public interface Factor { double of(String itemId, long day); }
    public record Base(long price, String category) {}
    public static final Map<String, Factor> SELLERS = new ConcurrentHashMap<>();
    public static final ThreadLocal<Boolean> FULL_SHELF = ThreadLocal.withInitial(() -> false);
    public static final Map<String, Factor> BUYERS = new ConcurrentHashMap<>();
    public static final Map<String, Base> EXTRA = new ConcurrentHashMap<>();
    public static final Set<String> IN_PERSON_ONLY = ConcurrentHashMap.newKeySet();
    /** Categories for EXTRA items (economy also uses METAL, PART, BOUGHT, TOOLING, MACHINE, SCRAP). */
    public static final String BLOCK = "BLOCK", MATERIAL = "MATERIAL", FOOD = "FOOD", ARMS = "ARMS", GEAR = "GEAR";
    /** Give an item a base price (credits) so markets can trade it. Does not override the economy's own prices. */
    public static void price(String itemId, long price, String category) {
        Base had = EXTRA.putIfAbsent(itemId, new Base(Math.max(1, price), category));
        if (had != null && had.price() != Math.max(1, price) && itemId.startsWith("indcomplex:")) CLASHES.add(itemId + " " + had.price() + "/" + price);
    }
    /** Mod items two modules priced differently (the first one wins). Reported by /indc moneyloop; meant to stay empty. */
    public static final Set<String> CLASHES = ConcurrentHashMap.newKeySet();
}
