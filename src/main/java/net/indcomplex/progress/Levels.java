/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.progress;

import net.indcomplex.aero.AeroGate;
import net.indcomplex.business.Business;
import net.indcomplex.economy.Money;
import net.indcomplex.machine.MachineType;
import net.indcomplex.property.Claim;
import net.indcomplex.property.ParkLayout;
import net.indcomplex.property.PropertyData;
import net.indcomplex.property.PropertyExt;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.space.SpaceData;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;

/** Company levels. A level never drops and opens nothing that exists today. */
public final class Levels {
    private Levels() {}

    public static final String[] NAMES = {"", "Home Shop", "Workshop", "Factory", "Aerospace Maker", "Space Company"};
    /** Delivered dollars needed, by level. */
    public static final long[] MONEY = {0, 0, 20_000, 200_000, 1_000_000, 3_000_000};

    /** What saved state shows about one shop. */
    public record Shop(int machines, int tier2, int lotRank, boolean aerospace, boolean pad, boolean property, boolean flight) {}

    static Shop shop(MinecraftServer s, Set<UUID> who) {
        int machines = 0, tier2 = 0, rank = -1;
        boolean aero = false, pad = false, property = false;
        for (ShopRegistry.Rec r : ShopRegistry.get(s).recs.values()) {
            if (r.owner == null || !who.contains(r.owner)) continue;
            machines++;
            if (r.snap.getInt("tier") >= 2) tier2++;
            String id = r.snap.getString("typeId");
            for (MachineType t : MachineType.values()) if (t.id.equals(id) && AeroGate.needRank(t) > 0) aero = true;
        }
        PropertyData pd = PropertyData.get(s.overworld());
        List<Claim> all = new ArrayList<>(pd.lots.values());
        all.addAll(pd.deeds); all.addAll(pd.exts);
        for (Claim c : all) {
            if (c.owner == null || !who.contains(c.owner)) continue;
            property = true;
            String kind = c.lotKind;
            if (kind.isEmpty() && c.kind == Claim.Kind.LOT) kind = ParkLayout.lot(c.id).tier.name().toLowerCase(Locale.ROOT);
            if (!kind.isEmpty()) rank = Math.max(rank, PropertyExt.rank(kind));
        }
        for (var piece : SpaceData.get(s).pieces()) {
            if (!piece.piece().equals("launch_mount")) continue;
            for (UUID u : who) if (piece.owner().equals("p:" + u)) pad = true;
            if (piece.owner().startsWith("b:")) for (UUID u : who) if (Business.isMember(piece.owner().substring(2), u)) pad = true;
        }
        boolean flight = false;
        for (UUID u : who) flight |= ProgressData.get(s).player(u).getCompound("marks").contains("flight");
        return new Shop(machines, tier2, rank, aero, pad, property, flight);
    }

    record Need(String text, boolean ok) {}

    /** The checklist for one level (2 to 5). */
    static List<Need> needs(int level, long money, Shop sh) {
        List<Need> out = new ArrayList<>();
        out.add(new Need(Money.fmt(Math.min(money, MONEY[level])) + " of " + Money.fmt(MONEY[level]) + " delivered on orders", money >= MONEY[level]));
        if (level == 2) out.add(new Need("A machine of tier 2 or higher (CNC)", sh.tier2() >= 1));
        if (level == 3) {
            out.add(new Need(Math.min(sh.machines(), 8) + " of 8 machines", sh.machines() >= 8));
            out.add(new Need("A workshop lot or bigger", sh.lotRank() >= 2));
        }
        if (level == 4) out.add(new Need("An Industrial Complex lot or bigger", sh.lotRank() >= 4));
        if (level == 4) out.add(new Need("The Flight Mark", sh.flight()));
        if (level == 5) out.add(new Need("Your own launch mount", sh.pad()));
        return out;
    }

    static int met(long money, Shop sh) {
        int l = 1;
        while (l < 5 && needs(l + 1, money, sh).stream().allMatch(Need::ok)) l++;
        return l;
    }

    public static int level(MinecraftServer s, UUID u) {
        return (int) Math.max(1, ProgressData.get(s).best(ProgressData.members(s, u), "level"));
    }

    /** Raises the level if the shop has earned it, then looks at the goals. */
    static void refresh(MinecraftServer s, UUID u, boolean silent) {
        if (!Progress.on()) return;
        ProgressData d = ProgressData.get(s);
        Set<UUID> who = ProgressData.members(s, u);
        Shop sh = shop(s, who);
        int have = (int) Math.max(1, d.best(who, "level"));
        int now = Math.max(have, met(d.best(who, "money"), sh));
        boolean up = now > have;
        for (UUID m : who) if (d.player(m).getInt("level") < now) { d.player(m).putLong("level", now); d.setDirty(); }
        if (up && !silent) {
            ServerPlayer p = s.getPlayerList().getPlayer(u);
            String name = p != null ? p.getGameProfile().getName() : net.indcomplex.economy.EconData.get(s).names.getOrDefault(u, "A player");
            s.getPlayerList().broadcastSystemMessage(Component.literal("[Progress] " + name + "'s shop is now a " + NAMES[now] + " (company level " + now + ")."), false);
        }
        Goals.refresh(s, u, who, sh, silent);
    }
}
