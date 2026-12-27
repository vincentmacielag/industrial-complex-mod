/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.launch;

import net.indcomplex.campus.Campus;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.Looks;
import net.indcomplex.landsale.LandSize;
import net.indcomplex.turnkey.Spot;
import net.indcomplex.turnkey.Spots;
import net.indcomplex.turnkey.Turnkey;
import net.indcomplex.turnkey.install.Install;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class LaunchPick {
    /** the same number as campus/CrewRates.GROUND_PER_BLOCK: for the "about" price before the survey */
    private static final double GROUND_PER_BLOCK = 3.0;
    static final String HERON = "launch_heron", ANVIL = "launch_anvil", GROUND = "launch_ground", CONTROL = "launch_control", TEST = "launch_test", POWER = "launch_power";
    static final String[] PIECES = {HERON, ANVIL, GROUND, CONTROL, TEST, POWER};

    final Catalogue.Firm firm;
    final int look, style, front;
    private final Set<String> flips = new HashSet<>();

    LaunchPick(CompoundTag d) {
        firm = builder();
        List<Integer> looks = Looks.of(CONTROL);
        look = looks.isEmpty() ? 0 : Math.floorMod(d.getInt("look"), looks.size());
        style = looks.isEmpty() ? 0 : looks.get(look);
        front = d.getInt("front") & 3;
        for (Tag t : d.getList("flips", Tag.TAG_STRING)) flips.add(t.getAsString());
    }

    /** The cheapest firm that builds launch sites, of equal ones the fastest: a dearer one would do the same work. */
    static Catalogue.Firm builder() {
        Catalogue.Firm best = null;
        for (Catalogue.Firm f : Campus.firms())
            if (best == null || f.mult() < best.mult() || f.mult() == best.mult() && f.speed() > best.speed()) best = f;
        return best;
    }

    boolean piece(String id) {
        boolean anvil = flips.contains(ANVIL);
        if (id.equals(ANVIL)) return anvil;
        if (id.equals(GROUND)) return !anvil && !flips.contains(GROUND);
        return !flips.contains(id);
    }
    /** a site needs a pad to launch from */
    String problem() {
        if (firm == null || style == 0) return "The launch site cannot be ordered on this server right now.";
        return piece(HERON) || piece(ANVIL) ? "" : "Pick at least one launch pad: the Heron Pad or the Anvil Pad.";
    }
    String preset() { return piece(ANVIL) ? LaunchOrder.SITE_ANVIL : LaunchOrder.SITE; }

    static String title(String piece) {
        return switch (piece) { case HERON -> "Heron Pad"; case ANVIL -> "Anvil Pad"; case GROUND -> "Free ground for an Anvil Pad";
            case CONTROL -> "Control building"; case TEST -> "Engine test area"; case POWER -> "Power Yard"; default -> piece; };
    }
    static String note(String piece) {
        return switch (piece) { case HERON -> "to launch and land the Heron"; case ANVIL -> "with tower, for the big Anvil"; case GROUND -> "add the pad later";
            case CONTROL -> "offices, not needed to launch"; case TEST -> "not needed to launch"; case POWER -> "own electricity"; default -> ""; };
    }

    /** One kind of equipment in one building: ids of its spots, needed ones and optional ones apart. */
    record Gear(String key, String piece, String item, boolean needed, List<String> ids, long price) {}

    static List<Gear> gear(String piece, int style, boolean anvil) {
        Map<String, List<Spot>> kinds = new LinkedHashMap<>();
        for (Spot s : Spots.of(piece, style)) {
            if (Install.price(s) <= 0) continue;
            boolean need = s.needed();
            // one turbine does for the Heron and test areas; the Anvil area takes all three
            if (piece.equals(POWER) && !anvil && !s.id().equals("power_1")) continue;
            kinds.computeIfAbsent(s.item().substring(s.item().indexOf(':') + 1) + (need ? "" : "+"), k -> new ArrayList<>()).add(s);
        }
        List<Gear> out = new ArrayList<>();
        kinds.forEach((k, l) -> out.add(new Gear(piece + "/" + k, piece, l.get(0).item(), l.get(0).needed(),
                l.stream().map(s -> piece + "/" + s.id()).toList(), l.stream().mapToLong(Install::total).sum())));
        out.sort(java.util.Comparator.comparing(g -> !g.needed));
        return out;
    }
    boolean gear(Gear g) { return piece(g.piece) && g.needed != flips.contains(g.key); }

    List<Gear> chosen() {
        List<Gear> out = new ArrayList<>();
        for (String id : PIECES) for (Gear g : gear(id, style, piece(ANVIL))) if (gear(g)) out.add(g);
        return out;
    }
    List<String> ids() { List<String> out = new ArrayList<>(); for (Gear g : chosen()) out.addAll(g.ids); return out; }
    long equipment() {
        long sum = 0;
        for (Gear g : chosen()) sum += Turnkey.installer.quote(g.piece, style, g.ids);
        return sum;
    }
    long price(String piece) { Catalogue.Piece p = Catalogue.piece(piece); return p == null || firm == null ? 0 : Catalogue.price(firm, p, 0); }
    long groundworks() { return Math.round((double) LandSize.M.side * LandSize.M.side * GROUND_PER_BLOCK * firm.mult()); }
    /** with levelling, roads and fence; exact only after the survey */
    long buildings() { long sum = groundworks(); for (String id : PIECES) if (piece(id)) sum += price(id); return sum; }

    /** the tick list */
    ListTag rows() {
        ListTag out = new ListTag();
        for (String id : PIECES) {
            if (id.equals(GROUND) && piece(ANVIL)) continue;
            CompoundTag r = new CompoundTag();
            r.putString("key", id); r.putString("name", title(id)); r.putString("note", note(id)); r.putBoolean("on", piece(id)); r.putLong("price", price(id));
            out.add(r);
            if (!piece(id)) continue;
            for (Gear g : gear(id, style, piece(ANVIL))) {
                CompoundTag e = new CompoundTag();
                e.putString("key", g.key); e.putBoolean("sub", true); e.putBoolean("on", gear(g)); e.putLong("price", g.price);
                e.putString("name", (g.ids.size() > 1 ? g.ids.size() + " x " : "") + Install.itemName(g.item));
                e.putString("note", g.needed ? "" : "optional");
                out.add(e);
            }
        }
        return out;
    }
}
