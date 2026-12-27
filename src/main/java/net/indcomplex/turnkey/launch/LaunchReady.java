/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.launch;

import net.indcomplex.construct.ConstructData;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.space.Big;
import net.indcomplex.space.Kits;
import net.indcomplex.space.OwnerKey;
import net.indcomplex.space.SiteRec;
import net.indcomplex.space.SpaceData;
import net.indcomplex.space.Vehicle;
import net.indcomplex.space.site.Assembly;
import net.indcomplex.space.site.Tower;
import net.indcomplex.turnkey.install.Install;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/** 043: the "Ready to launch?" list of a standing launch site: what is there, what is missing, and the button that gets it. */
final class LaunchReady {
    private LaunchReady() {}

    static List<ConstructData.Site> buildings(ServerLevel ow, Claim c) {
        List<ConstructData.Site> out = new ArrayList<>();
        for (ConstructData.Site s : ConstructData.get(ow).sites.values()) if (s.done && s.what.startsWith("launch_") && c.contains(s.cx, s.cz)) out.add(s);
        return out;
    }
    static List<Claim> sites(ServerPlayer p) {
        List<Claim> out = new ArrayList<>();
        ServerLevel ow = p.server.overworld();
        for (Claim c : PropertyData.get(ow).deeds)
            if (c.isMember(p.getUUID()) && buildings(ow, c).stream().anyMatch(s -> !s.what.equals("launch_ground"))) out.add(c);
        return out;
    }

    private static CompoundTag head(ListTag out, String text) {
        CompoundTag r = new CompoundTag();
        r.putBoolean("head", true); r.putString("text", text);
        out.add(r);
        return r;
    }
    private static CompoundTag row(ListTag out, boolean ok, boolean opt, String text, String note) {
        CompoundTag r = new CompoundTag();
        r.putBoolean("ok", ok); r.putBoolean("opt", opt); r.putString("text", text); r.putString("note", note);
        out.add(r);
        return r;
    }

    static ListTag rows(ServerPlayer p, Claim c) {
        ListTag out = new ListTag();
        ServerLevel ow = p.server.overworld();
        SpaceData d = SpaceData.get(p.server);
        String owner = OwnerKey.of(ow, new BlockPos((c.x0 + c.x1) / 2, 64, (c.z0 + c.z1) / 2));
        boolean pad = false, ground = false;
        List<ConstructData.Site> all = buildings(ow, c);
        all.sort(java.util.Comparator.comparingInt(s -> java.util.List.of(LaunchPick.PIECES).indexOf(s.what)));
        for (ConstructData.Site s : all) {
            boolean anvil = s.what.equals("launch_anvil");
            ground |= s.what.equals("launch_ground");
            if (anvil || s.what.equals("launch_heron")) { pad = true; pad(out, p, d, owner, s, anvil); }
        }
        if (!pad) {
            CompoundTag r = row(out, false, false, "Launch pad", ground ? "Build the Anvil Pad on the free ground." : "No launch pad stands on this land.");
            if (ground) { r.putString("act", "add"); r.putString("label", "Add Anvil Pad"); }
        }
        for (ConstructData.Site s : all) {
            if (!s.what.equals("launch_test") && !s.what.equals("launch_power")) continue;
            head(out, LaunchPick.title(s.what) + " (not needed to launch)");
            for (Install.Group g : Install.groups(p, s.id)) gear(out, s, g, null, true);
        }
        return out;
    }

    private static void gear(ListTag out, ConstructData.Site s, Install.Group g, Assembly.Need need, boolean extra) {
        boolean ok = g.filled() == g.total() || need != null && need.ok();
        String name = (g.total() > 1 ? g.total() + " x " : "") + Install.itemName(g.item());
        String note = ok ? "" : !g.free().isEmpty() ? g.filled() > 0 ? g.filled() + " of " + g.total() + " installed" : "" : g.why().isEmpty() ? "Paid, the crew installs it" : g.why();
        CompoundTag r = row(out, ok, extra || !g.needed(), name, note);
        if (ok) return;
        if (g.free().isEmpty()) {
            if (g.why().isEmpty()) return;
            r.putString("act", "show"); r.putString("label", "Look"); r.putString("key", "s" + s.id);
            return;
        }
        r.putString("act", "fix"); r.putString("label", "Buy"); r.putLong("price", g.price()); r.putInt("site", s.id); r.putString("item", g.item()); r.putBoolean("optional", !g.needed());
    }

    private static BlockPos mount(SpaceData d, String owner, ConstructData.Site s) {
        for (SiteRec r : d.pieces())
            if (r.piece().equals("launch_mount") && r.owner().equals(owner) && r.pos().getX() >= s.x0b && r.pos().getX() <= s.x1b && r.pos().getZ() >= s.z0b && r.pos().getZ() <= s.z1b) return r.pos();
        return null;
    }

    private static void pad(ListTag out, ServerPlayer p, SpaceData d, String owner, ConstructData.Site s, boolean anvil) {
        head(out, LaunchPick.title(s.what));
        BlockPos mount = mount(d, owner, s);
        List<Assembly.Need> needs = mount == null ? List.of() : Assembly.needs(d, mount, owner, anvil ? Big.ANVIL : Kits.HERON);
        List<String> listed = new ArrayList<>();
        for (Install.Group g : Install.groups(p, s.id)) {
            String piece = g.item().substring(g.item().indexOf(':') + 1);
            listed.add(piece);
            gear(out, s, g, needs.stream().filter(n -> n.piece().equals(piece)).findFirst().orElse(null), false);
        }
        for (Assembly.Need n : needs) if (!n.ok() && !listed.contains(n.piece()))
            row(out, false, false, (n.need() > 1 ? n.need() + " x " : "") + n.label(), "Place it " + n.text() + ".");
        if (mount == null) { row(out, false, false, "Rocket", "First the Launch Mount."); return; }
        if (anvil) {
            String tower = Tower.problem(d, mount, owner);
            if (!tower.isEmpty()) row(out, false, false, "Launch tower", tower);
        }
        String no = Assembly.launchProblem(p.server, d, mount, owner);
        Vehicle v = Assembly.find(d, mount, owner);
        CompoundTag r = row(out, no.isEmpty(), false, "Rocket", no.isEmpty() ? "Ready on its mount." : v == null ? "None yet. Right-click the Launch Mount to build one." : no);
        if (!no.isEmpty()) { r.putString("act", "way"); r.putString("label", "Show the way"); r.putInt("x", mount.getX()); r.putInt("z", mount.getZ()); }
    }

    /** For the message after the last piece is in: "" = everything the pads need stands, else what is missing. */
    static String missing(ServerPlayer p, Claim c) {
        ListTag rows = rows(p, c);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < rows.size(); i++) {
            CompoundTag r = rows.getCompound(i);
            if (r.getBoolean("head") || r.getBoolean("ok") || r.getBoolean("opt")) continue;
            String t = r.getString("text").toLowerCase(java.util.Locale.ROOT).equals("rocket") ? "a rocket" : r.getString("text");
            if (b.indexOf(t) < 0) b.append(b.isEmpty() ? "" : ", ").append(t);
        }
        return b.toString();
    }
}
