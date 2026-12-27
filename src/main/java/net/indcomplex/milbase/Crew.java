/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

import net.indcomplex.core.Reg;
import net.indcomplex.garrison.GarrisonData;
import net.indcomplex.garrison.GuardSites;
import net.indcomplex.garrison.Respawns;
import net.indcomplex.garrison.Staff;
import net.indcomplex.hq.Outcome;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.UUID;

/** Hired control center people: hiring, letting go and the list on the screen. They are staff like guards: same roster, wages, limits and replacement. Owned by POSTS. */
public final class Crew {
    private Crew() {}
    public static final DeferredHolder<EntityType<?>, EntityType<CrewMember>> MEMBER = Reg.ENTITIES.register("crew_member",
            () -> EntityType.Builder.<CrewMember>of(CrewMember::new, MobCategory.MISC).sized(0.6f, 1.95f).clientTrackingRange(10).build("crew_member"));

    static void init(IEventBus modBus) {
        modBus.addListener((EntityAttributeCreationEvent e) -> e.put(MEMBER.get(), CrewMember.attributes().build()));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { CrewMember.LOADED.clear(); CrewLink.forget(); });
        PostsCheck.register();
    }

    /** crew.hire {role}, crew.dismiss {staff}. */
    static Outcome act(ServerPlayer p, GuardSites.Site site, String action, CompoundTag data) {
        return switch (action) {
            case "crew.hire" -> hire(p, site, CrewRole.of(data.getString("role")));
            case "crew.dismiss" -> dismiss(p, Posts.id(data, "staff"));
            default -> Outcome.no("Unknown order.");
        };
    }
    /** People of this role on the site, the ones on their way included. */
    static int have(MinecraftServer s, GuardSites.Site site, CrewRole role) {
        GarrisonData g = GarrisonData.get(s.overworld());
        int n = 0;
        for (CompoundTag r : g.roster.values()) if (is(r.getString("k"), role) && r.contains("s") && site.contains(BlockPos.of(r.getLong("s"))) && GuardSites.shares(site, r.getUUID("o"))) n++;
        for (GarrisonData.Ticket k : g.tickets) if (is(k.kind, role) && site.contains(k.anchor()) && GuardSites.shares(site, k.owner)) n++;
        return n;
    }
    /** Ammo runners of the site do the loaders' work, so they count as such. */
    private static boolean is(String kind, CrewRole role) { return role == of(kind); }
    private static CrewRole of(String kind) { return kind.equals("runner") ? CrewRole.LOADER : CrewRole.of(kind); }
    private static Outcome hire(ServerPlayer p, GuardSites.Site site, CrewRole role) {
        if (role == null) return Outcome.no("Pick a job first.");
        if (!GuardSites.on()) return Outcome.no("Nobody can be hired for a site on this server now.");
        if (role != CrewRole.LOADER && CrewLink.center(p.server.overworld(), site) == null) return Outcome.no("No control center found on this site. Put an air defense station or a command console in it and stay near it.");
        int have = have(p.server, site, role);
        if (have >= role.max) return Outcome.no("This site has " + have + " of " + role.max + " for that job already.");
        GarrisonData g = GarrisonData.get(p.server.overworld());
        int before = g.staffCount(p.getUUID());
        String say = GuardSites.hire(p, site, role.id, 0);
        return g.staffCount(p.getUUID()) > before ? Outcome.yes(say) : Outcome.no(say);
    }
    private static Outcome dismiss(ServerPlayer p, UUID id) {
        ServerLevel ow = p.server.overworld();
        GarrisonData g = GarrisonData.get(ow);
        GarrisonData.Ticket k = Posts.ticket(g, id);
        if (k != null && of(k.kind) != null && k.owner.equals(p.getUUID())) {
            long back = k.paid;
            if (Respawns.cancel(p, id)) return Outcome.yes(k.name + " is let go." + (back > 0 ? " " + Posts.money(back) + " paid back." : ""));
        }
        CompoundTag r = id == null ? null : g.roster.get(id);
        if (r == null || !r.getUUID("o").equals(p.getUUID()) || of(r.getString("k")) == null) return Outcome.no("Pick one of your own crew.");
        if (ow.getEntity(id) instanceof Staff s) s.dismiss();
        else { g.dismissed.add(id); g.forget(id); g.setDirty(); }
        return Outcome.yes(r.getString("n") + " is let go.");
    }

    /** Adds "crew" {center ("" = no console found), seats, roles[{id,label,does,hire,wage,have,max,onDuty}], people[{id,name,role,state,own}], automatic, reaction}. */
    static void view(ServerPlayer p, GuardSites.Site site, CompoundTag t) {
        ServerLevel ow = p.server.overworld();
        BlockPos center = CrewLink.center(ow, site);
        CompoundTag c = new CompoundTag();
        c.putString("center", center == null ? "" : center.toShortString());
        c.putBoolean("dark", center != null && !net.indcomplex.power.PowerGrid.powered(ow, center));   // 042 final
        c.putInt("seats", center == null ? 0 : CrewLink.seats.of(ow, center).size());
        c.putBoolean("automatic", center != null && CrewLink.crewOnDuty(ow, center));
        c.putInt("reaction", center == null ? 100 : CrewLink.reactionTicks(ow, center));
        ListTag roles = new ListTag();
        for (CrewRole r : CrewRole.values()) {
            CompoundTag x = new CompoundTag();
            x.putString("id", r.id); x.putString("label", r.label); x.putString("does", r.does); x.putInt("hire", r.hire); x.putInt("wage", r.wage);
            x.putInt("have", have(p.server, site, r)); x.putInt("max", r.max); x.putInt("onDuty", r == CrewRole.LOADER ? net.indcomplex.garrison.AmmoRunner.working(ow, site) : center == null ? 0 : CrewLink.onDuty(ow, center, r));
            roles.add(x);
        }
        c.put("roles", roles);
        ListTag people = new ListTag();
        GarrisonData g = GarrisonData.get(ow);
        g.roster.forEach((id, r) -> {
            CrewRole role = of(r.getString("k"));
            if (role == null || !r.contains("s") || !site.contains(BlockPos.of(r.getLong("s"))) || !GuardSites.shares(site, r.getUUID("o"))) return;
            people.add(person(id, r.getString("n"), role, ow.getEntity(id) instanceof CrewMember m ? m.state() : ow.getEntity(id) instanceof net.indcomplex.garrison.AmmoRunner a ? a.state() : "Away: not loaded", p.getUUID().equals(r.getUUID("o"))));
        });
        for (GarrisonData.Ticket k : g.tickets) {
            CrewRole role = of(k.kind);
            if (role != null && site.contains(k.anchor()) && GuardSites.shares(site, k.owner)) people.add(person(k.id, k.name, role, k.paid > 0 ? "Hired, on the way" : "Killed: a replacement is coming", p.getUUID().equals(k.owner)));
        }
        c.put("people", people);
        t.put("crew", c);
    }
    private static CompoundTag person(UUID id, String name, CrewRole role, String state, boolean own) {
        CompoundTag x = new CompoundTag();
        x.putUUID("id", id); x.putString("name", name); x.putString("role", role.id); x.putString("state", state); x.putBoolean("own", own);
        return x;
    }
}
