/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.war;

import net.indcomplex.compound.Compounds;
import net.indcomplex.economy.Prices;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.property.PropertyExt;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.*;

public final class Facilities {
    private Facilities() {}

    /** What a site is mainly, for the words in warnings. Not saved by number. */
    public enum Type {
        WORKSHOP("workshop"), HQ("headquarters"), DATA_HALL("data hall"), PORT("port"), WAREHOUSE("warehouse"), LAUNCH_SITE("launch site"), MINE("mine");
        public final String words;
        Type(String words) { this.words = words; }
    }

    public record Facility(String key, Type type, UUID owner, Claim claim, String nation, int x0, int z0, int x1, int z1, long worth, int machines, List<Claim> land) {
        public Facility(String key, Type type, UUID owner, Claim claim, String nation, int x0, int z0, int x1, int z1, long worth, int machines) {
            this(key, type, owner, claim, nation, x0, z0, x1, z1, worth, machines, claim == null ? List.of() : List.of(claim));
        }
        /** Inside one of the claims (the box x0..z1 can hold other people's ground), or inside the box for a site without claims. */
        public boolean contains(int x, int z) {
            if (land.isEmpty()) return x >= x0 && x <= x1 && z >= z0 && z <= z1;
            for (Claim c : land) if (c.contains(x, z)) return true;
            return false;
        }
        /** Owner or partner of any of its claims. */
        public boolean member(UUID u) {
            for (Claim c : land) if (c.isMember(u)) return true;
            return u != null && u.equals(owner);
        }
        public int centreX() { return (x0 + x1) / 2; }
        public int centreZ() { return (z0 + z1) / 2; }
    }

    public interface Source {
        /** Sites that are not land claims of their own (mine plot with its warehouse). Saved data only. */
        default List<Facility> own(MinecraftServer s, UUID player) { return List.of(); }
        default long extraWorth(MinecraftServer s, Facility f) { return 0; }
        default Type typeOf(MinecraftServer s, Facility f) { return null; }
    }

    /**
     * What stands between an attacker and the site. wallKind/wallTier are 0 unless the ring is closed.
     * devices = Compounds rating of sentries and guns (guns without a crew are not counted by their provider), guardPoints = 2/3/5 per guard by tier.
     */
    public record Defence(int devices, int guardPoints, int wallKind, int wallTier, int gates, int towers) {
        public static final Defence NONE = new Defence(0, 0, 0, 0, 0, 0);
        public Defence plus(Defence o) {
            return new Defence(devices + o.devices, guardPoints + o.guardPoints, Math.max(wallKind, o.wallKind), Math.max(wallTier, o.wallTier), gates + o.gates, towers + o.towers);
        }
        /** The number compared with the attack strength. A wall alone stays smaller than guns plus guards. */
        public int value() {
            int ring = wallKind <= 0 || wallTier <= 0 ? 0 : WALL[Math.min(wallKind, 3) - 1][Math.min(wallTier, 3) - 1];
            return devices + guardPoints + ring + (ring == 0 ? 0 : Math.min(gates, 4)) + Math.min(towers, 8);
        }
    }
    /** Closed ring bonus: [wall kind 1..3][tier 1..3]. Kind 1 is the lightest. */
    private static final int[][] WALL = {{3, 5, 8}, {6, 9, 12}, {10, 14, 18}};

    public interface Defences { Defence of(MinecraftServer s, Facility f); }

    private static final List<Source> SOURCES = new ArrayList<>();
    private static final List<Defences> DEFENCES = new ArrayList<>();
    public static void source(Source s) { SOURCES.add(s); }
    public static void defences(Defences d) { DEFENCES.add(d); }

    /** Spared below any of these (play time and Rules.isSpared are the scheduler's job). */
    public static final long MIN_WORTH = 500_000;
    public static final int MIN_MACHINES = 6;
    /** Worth alone is enough for a site a source has typed (a headquarters has few machines). */
    public static boolean attackable(Facility f) { return f.worth() >= MIN_WORTH && (f.machines() >= MIN_MACHINES || f.type() != Type.WORKSHOP); }

    /** Attack strength S by worth, before the config factor 0.5 / 1 / 1.5. */
    public static int strength(long worth) { return worth < 1_000_000 ? 8 : worth < 5_000_000 ? 16 : worth < 20_000_000 ? 32 : 64; }

    public static List<Facility> of(MinecraftServer s, UUID player) {
        List<Facility> out = sites(s, c -> c.owner.equals(player));
        for (Source x : SOURCES) out.addAll(x.own(s, player));
        return out;
    }
    public static List<Facility> shared(MinecraftServer s, UUID player) { return sites(s, c -> !c.owner.equals(player) && c.isMember(player)); }

    private static List<Facility> sites(MinecraftServer s, java.util.function.Predicate<Claim> which) {
        ServerLevel ow = s.overworld();
        PropertyData d = PropertyData.get(ow);
        List<Claim> claims = new ArrayList<>(d.deeds);
        claims.addAll(d.lots.values());
        claims.addAll(d.exts);
        claims.removeIf(c -> c.owner == null || !which.test(c));
        String dim = ow.dimension().location().toString();
        List<Facility> out = new ArrayList<>();
        for (List<Claim> land : merge(claims)) {
            Claim c = land.get(0);
            int x0 = c.x0, z0 = c.z0, x1 = c.x1, z1 = c.z1; long worth = 0;
            for (Claim q : land) { x0 = Math.min(x0, q.x0); z0 = Math.min(z0, q.z0); x1 = Math.max(x1, q.x1); z1 = Math.max(z1, q.z1); worth += q.paid; }
            String key = "claim:" + c.kind.name() + ":" + c.id + (c.kind == Claim.Kind.EXT ? ":" + c.key : "");
            Facility f = new Facility(key, Type.WORKSHOP, c.owner, c, PropertyExt.nationOf(ow, c), x0, z0, x1, z1, worth, 0, land);
            int machines = 0;
            for (ShopRegistry.Rec r : ShopRegistry.get(s).recs.values()) {
                if (!r.dim.equals(dim) || !f.contains(r.pos.getX(), r.pos.getZ())) continue;
                machines++;
                worth += net.indcomplex.machine.ListPaid.worth(r.snap.getString("typeId"), r.snap.getLong("listPaid"), Prices.base(Prices.ind(r.snap.getString("typeId"))));
            }
            Type type = null;
            for (Source x : SOURCES) { worth += x.extraWorth(s, f); if (type == null) type = x.typeOf(s, f); }
            if (machines == 0 && type == null) continue;
            out.add(new Facility(key, type == null ? Type.WORKSHOP : type, c.owner, c, f.nation(), x0, z0, x1, z1, worth, machines, land));
        }
        return out;
    }

    /** Deed claims of one owner (and one company) that touch are one group, its oldest claim first. Everything else stays alone. */
    public static List<List<Claim>> merge(List<Claim> claims) {
        List<Claim> todo = new ArrayList<>(claims);
        todo.sort(Comparator.comparingInt(c -> c.id));
        List<List<Claim>> out = new ArrayList<>();
        while (!todo.isEmpty()) {
            List<Claim> group = new ArrayList<>();
            group.add(todo.remove(0));
            for (int n = 0; n < group.size(); n++) {
                Claim a = group.get(n);
                if (a.kind != Claim.Kind.DEED) continue;
                for (Iterator<Claim> it = todo.iterator(); it.hasNext(); ) {
                    Claim b = it.next();
                    if (b.kind != Claim.Kind.DEED || !a.owner.equals(b.owner) || !a.biz.equals(b.biz)) continue;
                    if (a.x0 > b.x1 + 1 || b.x0 > a.x1 + 1 || a.z0 > b.z1 + 1 || b.z0 > a.z1 + 1) continue;
                    group.add(b); it.remove();
                }
            }
            out.add(group);
        }
        return out;
    }

    /** Working sentries and guns inside the site (loaded ones only: snapshot this while the site is loaded) plus what the providers report. */
    public static Defence defence(MinecraftServer s, Facility f) {
        double sum = 0;
        for (var dev : Compounds.all(s.overworld()))
            if (dev.working() && counts(dev) && f.contains(dev.devicePos().getX(), dev.devicePos().getZ())) sum += dev.defenseValue();
        return new Defence((int) Math.round(sum), 0, 0, 0, 0, 0).plus(recorded(s, f));
    }
    public static Defence recorded(MinecraftServer s, Facility f) {
        Defence out = Defence.NONE;
        for (Defences x : DEFENCES) out = out.plus(x.of(s, f));
        return out;
    }
    /** A gun nobody crews is not a defence (an automatic Spike is). */
    public static boolean counts(net.indcomplex.compound.CompoundDevice d) {
        return !(d instanceof net.indcomplex.fortify.Emplaced e) || e.crew() != null || e.getFirstPassenger() != null
                || e.gun() == net.indcomplex.fortify.Gun.SPIKE && e.auto();
    }
}
