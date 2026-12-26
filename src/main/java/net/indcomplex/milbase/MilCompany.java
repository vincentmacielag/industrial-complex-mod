/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

import net.indcomplex.business.BizData;
import net.indcomplex.business.BizOps;
import net.indcomplex.business.Business;
import net.indcomplex.core.Hooks;
import net.indcomplex.garrison.GarrisonData;
import net.indcomplex.garrison.GuardSites;
import net.indcomplex.garrison.Tier;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.my.Lines;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.util.List;
import java.util.UUID;

/** The security company: its page in My Company and its contracts. Owned by SCREENS (DESIGN_BASE.md 7). */
public final class MilCompany {
    private MilCompany() {}
    /** id in CompanyTypes */
    public static final String TYPE = "security";
    private static MinecraftServer server;

    static void init() {
        Lines.register(new BaseLine());
        FirmCheck.register();
        BizOps.ON_CLOSED.add((bd, id) -> { if (server != null) Contracts.closed(BaseData.get(server), id); });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> server = e.getServer());
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> server = null);
    }

    static Outcome act(ServerPlayer p, GuardSites.Site site, String action, CompoundTag data) {
        return switch (action) {
            case "firm.accept" -> Contracts.accept(p, data.getString("firm"), data.getString("contract"));
            case "firm.drop" -> Contracts.drop(p, data.getString("firm"), data.getString("contract"));
            case "firm.patrol" -> {
                CompoundTag run = Contracts.patrol(p.server, p.getUUID());
                if (run.isEmpty()) yield Outcome.no("You are not on a patrol. Accept one on the Contracts page.");
                BlockPos q = BlockPos.of(run.getLongArray("pts")[run.getInt("next")]);
                yield Outcome.yes("Next place: " + q.getX() + ", " + q.getZ() + ".");
            }
            default -> null;
        };
    }

    /** Every 10 s: day change and running patrols. */
    static void tick(MinecraftServer s) { Contracts.tick(s); }

    static int[] payroll(MinecraftServer s, UUID who, GuardSites.Site site) {
        int n = 0, wages = 0;
        for (CompoundTag t : GarrisonData.get(s.overworld()).roster.values())
            if (who.equals(t.getUUID("o")) && t.contains("s") && site.contains(BlockPos.of(t.getLong("s")))) { n++; wages += t.getInt("w"); }
        return new int[]{n, wages};
    }

    /**
     * Adds "firm" {id, name, earned, more, contracts[]} (empty without a security company) and what the overview needs:
     * money, payer, people, cap, mine, max, wages, land[x0,z0,x1,z1,...], quotes[{tier, name, posts, own, hired, hire, wage, noRoom}].
     */
    static void view(ServerPlayer p, GuardSites.Site site, CompoundTag t) {
        MinecraftServer s = p.server;
        t.putLong("money", Hooks.balance.balance(p));
        t.putString("payer", Business.payerName(p));
        t.putInt("people", GuardSites.count(s, site));
        t.putInt("cap", GuardSites.cap(s, site));
        t.putInt("mine", GarrisonData.get(s.overworld()).staffCount(p.getUUID()));
        t.putInt("max", GuardSites.PLAYER_MAX);
        t.putBoolean("barracks", GuardSites.barracks(s, site));
        t.putInt("wages", payroll(s, p.getUUID(), site)[1]);
        t.putIntArray("land", site.land().stream().flatMapToInt(c -> java.util.stream.IntStream.of(c.x0, c.z0, c.x1, c.z1)).toArray());
        ListTag quotes = new ListTag();
        for (Tier tier : Tier.values()) {
            Posts.Quote q = Posts.quote(s, p.getUUID(), site, tier.ordinal());
            CompoundTag c = new CompoundTag();
            c.putInt("tier", tier.ordinal()); c.putString("name", tier.title); c.putInt("posts", q.posts()); c.putInt("own", q.own()); c.putInt("hired", q.hired());
            c.putLong("hire", q.hire()); c.putInt("wage", q.wage()); c.putInt("noRoom", q.noRoom());
            quotes.add(c);
        }
        t.put("quotes", quotes);
        List<BizData.Biz> firms = Contracts.firms(s, p.getUUID());
        CompoundTag f = new CompoundTag();
        if (!firms.isEmpty()) {
            BizData.Biz b = firms.get(0);
            for (BizData.Biz x : firms) if (x.id.equals(BizData.get(s).memberOf.get(p.getUUID()))) b = x;   // several: the one picked in the Companies app
            f.putString("id", b.id); f.putString("name", b.name); f.putLong("earned", Contracts.earned(s, b.id)); f.putInt("more", firms.size() - 1);
            ListTag l = new ListTag();
            for (Contracts.Card c : Contracts.cards(p, b.id)) l.add(c.tag());
            f.put("contracts", l);
        }
        t.put("firm", f);
    }
}
