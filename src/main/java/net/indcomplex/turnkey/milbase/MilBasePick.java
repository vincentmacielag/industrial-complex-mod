/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.milbase;

import net.indcomplex.campus.Campus;
import net.indcomplex.campus.Preset;
import net.indcomplex.campus.Presets;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.Looks;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * 043 milbases: validated selection state for a customizable Military Base build order.
 * Supports picking any of the 5 layouts, toggling/swapping components per numbered spot,
 * toggling perimeter walls and helipads, choosing architectural look and facing, and live pricing.
 */
public final class MilBasePick {
    private static final double GROUND_PER_BLOCK = 3.0;

    public final String layoutId;
    public final Preset preset;
    public final Catalogue.Firm firm;
    public final int front;
    public final int look;
    public final boolean walls;
    public final boolean pads;
    /** Spot index -> replacement piece id ("" = omit spot). Only valid overrides are kept. */
    public final Map<Integer, String> overrides = new LinkedHashMap<>();

    public MilBasePick(CompoundTag d) {
        String wantLayout = d.getString("layout");
        Preset pre = Presets.get(wantLayout);
        if (pre == null || !pre.military()) {
            pre = Presets.get("military_base");
            if (pre == null) pre = Presets.get(MilBaseLayouts.ALL.get(0).id());
        }
        this.preset = pre;
        this.layoutId = pre == null ? "military_base" : pre.id();
        this.front = d.getInt("front") & 3;
        this.walls = !d.contains("walls") || d.getBoolean("walls");
        this.pads = !d.contains("pads") || d.getBoolean("pads");

        // Parse and validate per-spot overrides against allowed footprint swaps
        CompoundTag ov = d.getCompound("ov");
        if (pre != null) {
            for (String k : ov.getAllKeys()) {
                int idx;
                try { idx = Integer.parseInt(k); } catch (NumberFormatException ignored) { continue; }
                if (idx < 0 || idx >= pre.pieces().size()) continue;
                String val = ov.getString(k);
                Preset.Part part = pre.pieces().get(idx);
                if (val.isEmpty()) overrides.put(idx, "");
                else if (!val.equals(part.piece()) && MilBaseLayouts.allowedFor(part).contains(val)) overrides.put(idx, val);
            }
        }

        this.firm = pickFirm(d.getString("firm"), needsFort());
        List<Integer> looks = availableLooks();
        int defLook = pre == null ? 0 : pre.look();
        int wantLook = d.contains("look") ? d.getInt("look") : defLook;
        this.look = looks.contains(wantLook) ? wantLook : (looks.contains(defLook) ? defLook : 0);
    }

    public boolean needsFort() {
        if (preset == null) return false;
        if (walls && !preset.walls().isEmpty()) return true;
        for (int i = 0; i < preset.pieces().size(); i++) {
            String pid = pieceAt(i);
            if (pid.isEmpty()) continue;
            Catalogue.Piece cp = Catalogue.piece(pid);
            if (cp != null && cp.fort()) return true;
        }
        return false;
    }

    public static Catalogue.Firm pickFirm(String wantId, boolean needFort) {
        Catalogue.Firm want = wantId == null || wantId.isEmpty() ? null : Catalogue.firm(wantId);
        if (want != null && want.facilities() && (!needFort || want.fort())) return want;
        Catalogue.Firm best = null;
        for (Catalogue.Firm f : Campus.firms()) {
            if (needFort && !f.fort()) continue;
            if (best == null || f.mult() < best.mult() || (f.mult() == best.mult() && f.speed() > best.speed())) best = f;
        }
        return best;
    }

    public String pieceAt(int idx) {
        if (preset == null || idx < 0 || idx >= preset.pieces().size()) return "";
        return overrides.getOrDefault(idx, preset.pieces().get(idx).piece());
    }

    public int keptBuildings() {
        if (preset == null) return 0;
        int n = 0;
        for (int i = 0; i < preset.pieces().size(); i++) if (!pieceAt(i).isEmpty()) n++;
        return n;
    }

    public List<Integer> availableLooks() {
        TreeSet<Integer> offered = new TreeSet<>();
        if (preset != null) {
            for (int i = 0; i < preset.pieces().size(); i++) {
                String pid = pieceAt(i);
                if (!pid.isEmpty()) offered.addAll(Looks.of(pid));
            }
        }
        List<Integer> out = new ArrayList<>();
        out.add(0);
        out.addAll(offered);
        return out;
    }

    public String problem() {
        if (preset == null) return "Military base layouts are not loaded on this server.";
        if (firm == null) return "No construction firm capable of building fortifications is available.";
        if (keptBuildings() == 0) return "Keep at least one building in the base layout.";
        return "";
    }

    public long groundPrice() {
        if (preset == null || firm == null) return 0;
        return Math.round((double) preset.w() * preset.d() * GROUND_PER_BLOCK * firm.mult());
    }

    public long wallsPrice() {
        if (preset == null || firm == null || !walls) return 0;
        long sum = 0;
        for (Preset.Wall r : preset.walls()) {
            Catalogue.Wall w = Catalogue.wall(r.wall());
            if (w == null) continue;
            int len = Math.abs(r.x2() - r.x1()) + Math.abs(r.z2() - r.z1()) + 1;
            sum += Catalogue.wallPerCell(firm, w, r.tier()) * len + (r.gate() == null ? 0 : Catalogue.gatePrice(firm, r.tier()));
        }
        return sum;
    }

    public long padsPrice() {
        if (preset == null || !pads || !net.indcomplex.ship.heli.SitePad.on()) return 0;
        return preset.pads().size() * net.indcomplex.ship.heli.Heli.PAD;
    }

    public long spotPrice(int idx) {
        if (preset == null || firm == null || idx < 0 || idx >= preset.pieces().size()) return 0;
        String pid = pieceAt(idx);
        if (pid.isEmpty()) return 0;
        Catalogue.Piece cp = Catalogue.piece(pid);
        if (cp == null) return 0;
        Preset.Part part = preset.pieces().get(idx);
        int tier = Math.max(0, Math.min(pid.equals(part.piece()) ? part.tier() : (cp.fort() && cp.tiers() > 1 ? 1 : part.tier()), cp.tiers() - 1));
        return Catalogue.price(firm, cp, tier);
    }

    public long buildingsPrice() {
        if (preset == null) return 0;
        long sum = 0;
        for (int i = 0; i < preset.pieces().size(); i++) sum += spotPrice(i);
        return sum;
    }

    public long estimatedTotal() { return groundPrice() + wallsPrice() + padsPrice() + buildingsPrice(); }

    public ListTag spotRows() {
        ListTag rows = new ListTag();
        if (preset == null) return rows;
        for (int i = 0; i < preset.pieces().size(); i++) {
            Preset.Part part = preset.pieces().get(i);
            String cur = pieceAt(i);
            boolean on = !cur.isEmpty();
            Catalogue.Piece cp = on ? Catalogue.piece(cur) : Catalogue.piece(part.piece());
            int tier = cp == null ? 0 : Math.max(0, Math.min(cur.equals(part.piece()) ? part.tier() : (cp.fort() && cp.tiers() > 1 ? 1 : part.tier()), cp.tiers() - 1));
            int[] sz = MilBaseLayouts.footprint(on ? cur : part.piece(), tier, part.rot());
            CompoundTag r = new CompoundTag();
            r.putInt("i", i);
            r.putString("def", part.piece());
            r.putString("cur", cur);
            r.putString("name", on ? MilBaseLayouts.labelOf(cur) : "Empty (" + MilBaseLayouts.labelOf(part.piece()) + ")");
            r.putBoolean("on", on);
            r.putBoolean("swapped", on && !cur.equals(part.piece()));
            r.putLong("price", spotPrice(i));
            r.putIntArray("r", new int[]{part.x() - sz[0] / 2, part.z() - sz[1] / 2, part.x() + sz[0] / 2, part.z() + sz[1] / 2});
            ListTag opts = new ListTag();
            for (String opt : MilBaseLayouts.allowedFor(part)) opts.add(net.minecraft.nbt.StringTag.valueOf(opt));
            r.put("opts", opts);
            rows.add(r);
        }
        return rows;
    }
}
