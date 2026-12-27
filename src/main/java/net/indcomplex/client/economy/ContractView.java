/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.economy;

import net.indcomplex.economy.ContractBoard;
import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class ContractView {
    private ContractView() {}

    static final String SEC = "sec", NEED = "need", MED = "med", CAN = "can", FAB = "fab";   // section id, what is missing (locked rows only), medicine order

    static final String[][] SECTIONS = {
            {"all", "All sections"}, {"machine", "Machine parts"}, {"aerospace", "Space & rockets"}, {"defense", "Defense"}, {"vehicles", "Vehicles"},
            {"ships", "Ships"}, {"aircraft", "Aircraft"}, {"electronics", "Robots & electronics"}, {"pharma", "Pharma"}, {"materials", "Materials & other"}};
    static final String[] SORTS = {"Default order", "Budget: high first", "Budget: low first", "Rank: low first", "Rank: high first",
            "Deadline: soonest", "Deadline: latest", "Newest first", "Oldest first"};
    static final String[] SORTS_SHORT = {"Sort", "Budget high", "Budget low", "Rank low", "Rank high", "Due soonest", "Due latest", "Newest", "Oldest"};

    static String section = "all", filter = "all";
    static boolean canOnly;
    static int sort;

    /** An older server sends no sections: then there is nothing to pick and the picked one is not applied. */
    static boolean sectioned(List<CompoundTag> all) {
        for (CompoundTag c : all) if (c.contains(SEC)) return true;
        return false;
    }
    static String sectionOf(CompoundTag c) {
        String s = c.getString(SEC);
        for (String[] k : SECTIONS) if (!k[0].equals("all") && k[0].equals(s)) return s;
        return "materials";
    }
    static String sectionLabel(String key) {
        for (String[] k : SECTIONS) if (k[0].equals(key)) return k[1];
        return key;
    }

    /** A running order the player has won: always on top, whatever section or sort is picked. */
    static boolean won(CompoundTag c) {
        int s = c.getInt("state");
        return c.getBoolean("mine") && (s == ContractBoard.S_AWARDED || s == ContractBoard.S_LOADED);
    }
    /** Can still be bid on or taken, but not by this player yet. */
    static boolean locked(CompoundTag c, int myTier) {
        return c.getInt("state") == ContractBoard.S_BIDDING && (!c.getString(NEED).isEmpty() || c.getInt("tier") > myTier);
    }
    static boolean canMake(CompoundTag c, int myTier) {
        return c.getInt("state") == ContractBoard.S_BIDDING && !locked(c, myTier) && (!c.contains(CAN) || c.getBoolean(CAN));   // CAN: a machine of theirs, or their company's, makes it
    }

    private static boolean passes(CompoundTag c) {
        int s = c.getInt("state");
        return switch (filter) {
            case "open" -> s == ContractBoard.S_BIDDING;
            case "mine" -> c.getBoolean("mine") || c.getLong("my") >= 0;
            default -> true;
        };
    }
    private static boolean shown(CompoundTag c, String key, int myTier) {
        if (!passes(c)) return false;
        if (canOnly && !filter.equals("mine")) return (key.equals("all") || sectionOf(c).equals(key)) && canMake(c, myTier);
        return won(c) || (key.equals("all") || sectionOf(c).equals(key)) && (!canOnly || canMake(c, myTier));
    }

    /** Rows a section would show under the other filters; for the counts in the dropdown. */
    static int count(List<CompoundTag> all, String key, int myTier) {
        int n = 0;
        for (CompoundTag c : all) if (shown(c, key, myTier)) n++;
        return n;
    }

    /** Ticks until the date that matters for this row, MAX for finished rows. */
    private static long deadline(CompoundTag c) {
        return switch (c.getInt("state")) {
            case ContractBoard.S_BIDDING -> c.getLong("closeIn");
            case ContractBoard.S_AWARDED -> c.getLong("delIn");
            case ContractBoard.S_LOADED -> c.getLong("shipIn");
            default -> Long.MAX_VALUE;
        };
    }

    static List<CompoundTag> rows(List<CompoundTag> all, int myTier) {
        String key = sectioned(all) ? section : "all";
        List<CompoundTag> out = new ArrayList<>();
        for (CompoundTag c : all) if (shown(c, key, myTier)) out.add(c);
        Comparator<CompoundTag> id = Comparator.comparingInt(c -> c.getInt("cid"));
        Comparator<CompoundTag> by = switch (sort) {
            case 1 -> Comparator.<CompoundTag>comparingLong(c -> c.getLong("budget")).reversed();
            case 2 -> Comparator.comparingLong(c -> c.getLong("budget"));
            case 3 -> Comparator.comparingInt(c -> c.getInt("tier"));
            case 4 -> Comparator.<CompoundTag>comparingInt(c -> c.getInt("tier")).reversed();
            case 5 -> Comparator.comparingLong(ContractView::deadline);
            case 6 -> Comparator.<CompoundTag>comparingLong(c -> deadline(c) == Long.MAX_VALUE ? -1 : deadline(c)).reversed();   // finished rows stay last
            case 7 -> id.reversed();
            case 8 -> id;
            default -> null;   // the server's own order
        };
        if (by != null) out.sort(by.thenComparing(id));
        out.sort(Comparator.comparingInt(c -> won(c) ? 0 : 1));   // stable: keeps the order above inside both groups
        return out;
    }
}
