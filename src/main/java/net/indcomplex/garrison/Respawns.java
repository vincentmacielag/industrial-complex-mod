/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.garrison;

import net.indcomplex.core.Hooks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Iterator;
import java.util.UUID;

/** Dead guards and runners come back at a Barracks block on the owner's land 5 minutes later, for a fee. Timers use game time, so they run across restarts. */
public final class Respawns {
    private Respawns() {}

    static long fee(String kind, CompoundTag profile) {
        net.indcomplex.milbase.CrewRole role = net.indcomplex.milbase.CrewRole.of(kind);
        int base = role != null ? role.hire : kind.equals("runner") ? Tier.RUNNER_HIRE : Tier.of(profile.getInt("tier")).hire;
        return Math.round(base * Tier.RESPAWN_FEE);
    }

    public static <T extends net.minecraft.world.entity.Entity & Staff> void queue(ServerLevel sl, T s) { add(sl, s.getUUID(), s.ownerId(), s.kind(), s.rosterName(), s.profile(), s.blockPosition()); }

    /** milbase: a person of this kind enters the world. */
    private static net.minecraft.world.entity.Entity make(ServerLevel ow, BlockPos at, GarrisonData.Ticket t) {
        net.minecraft.world.entity.Entity dead = ow.getEntity(t.id);
        if (dead != null && !dead.isAlive()) dead.discard();
        t.profile.putUUID("uid", t.id);
        net.indcomplex.milbase.CrewRole role = net.indcomplex.milbase.CrewRole.of(t.kind);
        if (role == net.indcomplex.milbase.CrewRole.LOADER) return AmmoRunner.create(ow, at, t.owner, t.profile, t.kind);
        if (role != null) return net.indcomplex.milbase.CrewMember.create(ow, at, t.owner, role, t.profile);
        if (t.kind.equals("runner")) return AmmoRunner.create(ow, at, t.owner, t.profile);
        return HiredGuard.create(ow, at, t.owner, t.profile.getInt("tier"), t.profile);
    }
    private static String called(String kind, CompoundTag profile) { return GuardSites.title(kind, profile.getInt("tier")); }

    private static void add(ServerLevel sl, UUID id, UUID owner, String kind, String name, CompoundTag profile, BlockPos at) {
        GarrisonData d = GarrisonData.get(sl);
        ServerPlayer p = sl.getServer().getPlayerList().getPlayer(owner);
        // sitesec: below
        BlockPos anchor = profile.contains("site") ? BlockPos.of(profile.getLong("site")) : at;
        GuardSites.Site site = GuardSites.on() ? GuardSites.at(sl.getServer(), owner, anchor) : null;
        if (site != null) {
            boolean quick = GuardSites.barracks(sl.getServer(), site);
            GarrisonData.Ticket k = new GarrisonData.Ticket();
            k.id = id; k.owner = owner; k.kind = kind; k.name = name; k.profile = profile; k.profile.putLong("site", anchor.asLong());
            k.readyAt = sl.getGameTime() + (quick ? Tier.RESPAWN_TICKS / 2 : Tier.RESPAWN_TICKS);
            d.tickets.add(k); d.setDirty();
            if (p != null) p.sendSystemMessage(Component.literal("[Garrison] " + name + " (" + called(kind, profile) + ") was killed. A replacement reports to " + site.name() + " in "
                    + (quick ? "2 and a half minutes" : "5 minutes") + " for $" + String.format("%,d", fee(kind, profile)) + ".").withStyle(ChatFormatting.GOLD));
            return;
        }
        profile.remove("site");
        if (d.barracksCount(owner) == 0) {
            if (p != null) p.sendSystemMessage(Component.literal("[Garrison] " + name + " (" + called(kind, profile) + ") was killed. You have no Barracks, so nobody replaces them.").withStyle(ChatFormatting.RED));
            return;
        }
        GarrisonData.Ticket t = new GarrisonData.Ticket();
        t.id = id; t.owner = owner; t.kind = kind; t.name = name; t.profile = profile; t.profile.putLong("deathAt", at.asLong());
        t.readyAt = sl.getGameTime() + Tier.RESPAWN_TICKS;
        d.tickets.add(t); d.setDirty();
        if (p != null) p.sendSystemMessage(Component.literal("[Garrison] " + name + " (" + called(kind, profile) + ") was killed. A replacement reports to your Barracks in 5 minutes for $" + String.format("%,d", fee(kind, profile)) + ".").withStyle(ChatFormatting.GOLD));
    }

    public static void tick(MinecraftServer s) {
        if (s.getTickCount() % 20 != 5) return;
        deliver(s);
    }

    /** Everybody who is due and whose site is loaded reports now. */
    public static void deliver(MinecraftServer s) {
        ServerLevel ow = s.overworld();
        GarrisonData d = GarrisonData.get(ow);
        if (d.tickets.isEmpty()) return;
        long now = ow.getGameTime();
        for (Iterator<GarrisonData.Ticket> it = d.tickets.iterator(); it.hasNext(); ) {
            GarrisonData.Ticket t = it.next();
            if (now < t.readyAt) continue;
            ServerPlayer p = s.getPlayerList().getPlayer(t.owner);
            // sitesec: below
            if (t.paid > 0 || GuardSites.on() && t.profile.contains("site")) {
                if (report(ow, d, t, p)) { it.remove(); d.setDirty(); }
                continue;
            }
            if (p == null) continue;                                   // the owner pays when they are online
            BlockPos near = BlockPos.of(t.profile.getLong(t.profile.contains("home") ? "home" : "deathAt"));
            BlockPos b = d.barracksFor(ow, t.owner, near);
            if (b == null) {
                if (d.barracksCount(t.owner) == 0) { it.remove(); d.setDirty(); p.sendSystemMessage(Component.literal("[Garrison] " + t.name + " cannot report: your Barracks is gone.").withStyle(ChatFormatting.RED)); }
                continue;                                              // barracks chunk not loaded yet
            }
            long fee = fee(t.kind, t.profile);
            if (!Hooks.charge.charge(p, fee, "Garrison replacement: " + t.name)) {
                if (now % 1200 < 20) p.sendSystemMessage(Component.literal("[Garrison] " + t.name + " is ready at the Barracks but the $" + String.format("%,d", fee) + " fee is not covered.").withStyle(ChatFormatting.RED));
                continue;
            }
            BlockPos at = Garrison.freeSpot(ow, b.above());
            t.profile.putLong("home", b.asLong());
            t.profile.putInt("owed", 0); t.profile.remove("warned");
            make(ow, at, t);
            it.remove(); d.setDirty();
            p.sendSystemMessage(Component.literal("[Garrison] " + t.name + " reported to the Barracks ($" + String.format("%,d", fee) + ").").withStyle(ChatFormatting.GREEN));
        }
    }

    // sitesec: below
    private static void tell(ServerPlayer p, ChatFormatting c, String s) { if (p != null) p.sendSystemMessage(Component.literal("[Garrison] " + s).withStyle(c)); }

    /** The hire price goes back to who paid it, whatever pays for this player now. */
    public static boolean cancel(ServerPlayer p, java.util.UUID id) {
        ServerLevel ow = p.server.overworld();
        GarrisonData d = GarrisonData.get(ow);
        for (var it = d.tickets.iterator(); it.hasNext(); ) {
            GarrisonData.Ticket t = it.next();
            if (!t.id.equals(id) || !p.getUUID().equals(t.owner) || d.roster.containsKey(id)) continue;
            it.remove();
            net.indcomplex.milbase.Posts.release(p.server, id);   // milbase
            d.setDirty();
            if (t.paid > 0) refund(ow, t, p.getUUID(), "Hire cancelled");
            p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Garrison] " + t.name + " is let go." + (t.paid > 0 ? " $" + t.paid + " paid back." : "")));
            return true;
        }
        return false;
    }

    private static void refund(ServerLevel ow, GarrisonData.Ticket t, java.util.UUID owner, String why) {
        var bd = net.indcomplex.business.BizData.get(ow.getServer());
        var biz = bd.biz.get(t.profile.getString("payer"));
        long day = net.indcomplex.economy.Bank.day(ow.getServer());
        if (biz != null) net.indcomplex.business.BizOps.income(bd, biz, owner, t.paid, why, day);
        else net.indcomplex.economy.Bank.pay(ow.getServer(), owner, t.paid, why);
    }

    /** One ticket for a site; true when it is used up. A first report is already paid; a replacement is paid here, by the owner online. */
    public static boolean report(ServerLevel ow, GarrisonData d, GarrisonData.Ticket t, ServerPlayer p) {
        if (d.roster.containsKey(t.id)) return true;   // already here
        boolean ownerOnSite = p != null && p.level() == ow;
        // a paid hire waiting for an unloaded site is left alone without a walk over every claim — unless the owner is online and may be standing elsewhere on the same large site
        if (t.paid > 0 && !ow.isPositionEntityTicking(t.anchor()) && !ownerOnSite && GuardSites.owns(ow, t.anchor(), t.owner)) return false;
        GuardSites.Site site = GuardSites.at(ow.getServer(), t.owner, t.anchor());
        if (site == null) {
            if (p == null) return false;
            if (t.paid > 0) refund(ow, t, p.getUUID(), "Hire refund: land gone");
            tell(p, ChatFormatting.RED, t.name + " cannot report: that land is no longer yours." + (t.paid > 0 ? " The hire price is paid back." : ""));
            return true;
        }
        boolean playerHere = ownerOnSite && site.contains(p.blockPosition());
        BlockPos home = t.paid > 0 ? null : GuardSites.barracksPos(ow, site);
        BlockPos look = home != null ? home : playerHere ? p.blockPosition() : GuardSites.entrance(site);
        if (!ow.isPositionEntityTicking(look)) return false;   // waits for the site to load
        if (t.paid == 0 && p == null) return false;            // the owner pays when online
        // outdoors also for a replacement: guards cannot open doors, so one put inside the Barracks would stay there
        BlockPos at = playerHere ? Garrison.freeSpot(ow, p.blockPosition()) : GuardSites.spot(ow, site);
        if (at == null || !site.contains(at)) at = GuardSites.spot(ow, site);
        if (at == null && home != null) at = Garrison.freeSpot(ow, home.above());
        if (at == null || !ow.isPositionEntityTicking(at)) return false;
        long fee = t.paid > 0 ? 0 : fee(t.kind, t.profile);
        if (fee > 0 && !Hooks.charge.charge(p, fee, "Garrison replacement: " + t.name)) {
            if (ow.getGameTime() % 1200 < 20) tell(p, ChatFormatting.RED, t.name + " is ready at " + site.name() + " but the $" + String.format("%,d", fee) + " fee is not covered.");
            return false;
        }
        t.profile.putLong("home", (home != null ? home : at).asLong());
        BlockPos post = t.profile.contains("post") ? BlockPos.of(t.profile.getLong("post")) : null;
        if (post == null || !site.contains(post)) { t.profile.remove("post"); t.profile.remove("pface"); }
        t.profile.putLong("site", (site.contains(post) ? post : at).asLong());
        t.profile.putInt("owed", 0); t.profile.remove("warned");
        if (t.profile.getInt("order") == HiredGuard.O_FOLLOW || t.profile.getInt("order") == HiredGuard.O_PATROL && t.profile.getLongArray("route").length < 2) t.profile.putInt("order", HiredGuard.O_GUARD);
        net.minecraft.world.entity.Entity made = make(ow, at, t);
        if (made == null || !made.isAddedToLevel()) {
            if (fee > 0) Hooks.deposit.deposit(p, fee, "Garrison replacement refund");
            return false;
        }
        d.note(made.getUUID(), (Staff) made);
        if (fee > 0) tell(p, ChatFormatting.GREEN, t.name + " reported to " + site.name() + " ($" + String.format("%,d", fee) + ").");
        else tell(p, ChatFormatting.GREEN, t.name + " reported for duty at " + site.name() + ".");
        return true;
    }
}
