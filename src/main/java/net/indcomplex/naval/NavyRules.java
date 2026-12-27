/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.indcomplex.airdef.AirDefData;
import net.indcomplex.business.BizData;
import net.indcomplex.business.Business;
import net.indcomplex.company.CompanyData;
import net.indcomplex.fort.FortData;
import net.indcomplex.group.GroupOps;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.rules.Rules;
import net.indcomplex.war.Threat;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class NavyRules {
    private NavyRules() {}

    /** The same player, one company or group of companies, land member, guest list, air defense friends list or team. Holds both ways round. */
    public static boolean friend(MinecraftServer s, UUID a, UUID b) {
        if (s == null || a == null || b == null) return false;
        if (a.equals(b) || Business.sameBiz(a, b)) return true;
        Set<String> ga = groups(s, a);
        if (!ga.isEmpty() && groups(s, b).stream().anyMatch(ga::contains)) return true;
        String na = plain(s, a), nb = plain(s, b);
        return lists(s, a, b, nb) || lists(s, b, a, na) || team(s, na, nb);
    }

    public static String fair(MinecraftServer s, UUID a, UUID b) {
        if (s == null || a == null || b == null) return "Nobody is left to answer for that shot.";
        if (a.equals(b)) return "That is your own.";
        String who = name(s, b);
        if (friend(s, a, b)) return who + " is a friend.";
        if (!s.isPvpAllowed()) return "Players cannot hurt each other on this server.";
        ServerPlayer p = s.getPlayerList().getPlayer(b);
        if (p == null) return who + " is offline.";
        if (Rules.isSpared(p)) return who + " has only just come back to life.";
        if (Threat.isNew(p)) return who + " is new here. New players are safe for their first " + Threat.minPlayHours() + " hours.";
        return "";
    }

    /** May this player use the wheel, guns, missiles and hold? A ship nobody owns is open to all. */
    public static boolean mayUse(ShipBase ship, Player p) {
        UUID o = ship.owner();
        if (o == null || o.equals(p.getUUID())) return true;
        return Business.isMember(ship.company(), p.getUUID()) || friend(p.getServer(), o, p.getUUID());
    }
    /** mayUse, and tells the player when not. Server side. */
    static boolean allowed(ShipBase ship, Player p) {
        if (mayUse(ship, p)) return true;
        String c = Business.nameOf(ship.company());
        p.displayClientMessage(Component.translatable("msg.indcomplex.navy.stranger", c != null ? c : name(p.getServer(), ship.owner())), true);
        return false;
    }

    public static String name(MinecraftServer s, UUID who) { String n = plain(s, who); return n.isEmpty() ? "Another player" : n; }

    private static String plain(MinecraftServer s, UUID who) {
        ServerPlayer p = s.getPlayerList().getPlayer(who);
        if (p != null) return p.getGameProfile().getName();
        return s.getProfileCache() == null ? "" : s.getProfileCache().get(who).map(com.mojang.authlib.GameProfile::getName).orElse("");
    }

    private static Set<String> groups(MinecraftServer s, UUID who) {
        Set<String> out = new HashSet<>();
        BizData bd = BizData.get(s); CompanyData cd = CompanyData.get(s);
        for (BizData.Biz b : bd.biz.values()) {
            if (b.role(who) < 0) continue;
            BizData.Biz top = b.holding ? b : GroupOps.parentOf(bd, cd, b.id);
            if (top != null) out.add(top.id);
        }
        return out;
    }

    private static boolean lists(MinecraftServer s, UUID a, UUID b, String nameB) {
        for (Map.Entry<String, Set<UUID>> e : AirDefData.get(s).friends.entrySet()) {
            String h = e.getKey();
            if (e.getValue().contains(b) && (h.equals("p:" + a) || h.startsWith("c:") && Business.isMember(h.substring(2), a))) return true;
        }
        Set<String> guests = FortData.get(s.overworld()).guests.get(a);
        if (guests != null && !nameB.isEmpty()) for (String g : guests) if (g.equalsIgnoreCase(nameB)) return true;
        for (Claim c : PropertyData.get(s.overworld()).ownedBy(a)) if (c.isMember(b)) return true;
        return false;
    }

    private static boolean team(MinecraftServer s, String a, String b) {
        if (a.isEmpty() || b.isEmpty()) return false;
        var t = s.getScoreboard().getPlayersTeam(a);
        return t != null && t.isAlliedTo(s.getScoreboard().getPlayersTeam(b));
    }
}
