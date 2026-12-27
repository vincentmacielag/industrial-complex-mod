/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import net.indcomplex.airdef.AirDefData.Rec;
import net.indcomplex.airdef.AirTypes.Mode;
import net.indcomplex.airdef.AirTypes.State;
import net.indcomplex.airdef.AirTypes.Unit;
import net.indcomplex.command.Site;
import net.indcomplex.compound.CompoundDevice;
import net.indcomplex.garrison.GuardSites;
import net.indcomplex.ship.heli.Heli;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

import java.util.ArrayList;
import java.util.List;

public final class AirSupply {
    private AirSupply() {}

    /** A launcher somebody stands at to load it, one missile after the other. */
    public interface Launcher extends CompoundDevice {
        /** every cell it stands on */
        List<BlockPos> cells();
        boolean battery();
        default int ticksPerRound() { return battery() ? 240 : 160; }
        /** missiles on one cart */
        default int perTrip() { return battery() ? 2 : 4; }
        /** One missile goes into its tube now. False = no room, nothing happened. */
        boolean insert();
        /** Somebody works at it at this moment. */
        void loading(net.minecraft.world.phys.Vec3 from);
        /** Where the open end of the tubes is while it is loaded: the best places to stand, on the ground. */
        List<net.minecraft.world.phys.Vec3> spots();
        /** An empty tube that nobody else works at, as the models count them. */
        int tube(java.util.Set<Integer> busy);
    }

    public record Row(long pos, boolean battery, String name, int rounds, int max, int bought, boolean asleep, boolean auto) {}

    private static boolean here(GuardSites.Site site, Rec r) { return site.contains(BlockPos.of(r.pos)); }

    public static List<Row> launchers(ServerLevel lv, GuardSites.Site site) {
        List<Row> out = new ArrayList<>();
        AirDefData d = AirDefData.get(lv.getServer());
        BlockPos center = net.indcomplex.milbase.CrewLink.center(lv, site);
        if (AirDef.on()) for (Rec r : d.units.values()) if (!r.unit.radar() && here(site, r))
            out.add(new Row(r.pos, r.unit == Unit.BATTERY, AirDefServer.label(d, r), r.rounds, AirDefServer.max(r.unit), r.queued, !AirDefServer.awake(lv, r), r.mode == Mode.AUTO && (center != null && r.center == center.asLong() || AirCrew.onDuty(lv, r))));   // set to Automatic under a center that is gone it only asks
        return out;
    }
    /** "" = a radar works for every launcher here, else what is wrong. */
    public static String radar(ServerLevel lv, GuardSites.Site site) {
        AirDefData d = AirDefData.get(lv.getServer());
        int all = 0, work = 0, dark = 0, asleep = 0;
        boolean blind = false;
        for (Rec r : d.units.values()) {
            if (r.unit.radar() && here(site, r)) { all++; if (r.state == State.READY) work++; else if (r.state == State.NO_POWER) dark++; else if (r.state == State.ASLEEP) asleep++; }
            if (r.unit == Unit.BATTERY && here(site, r)) { Rec o = d.units.get(r.radar); if (o == null || o.state != State.READY) blind = true; else if (!here(site, o)) work++; }
            if (r.unit == Unit.SAM && here(site, r)) { Rec o = d.units.get(r.radar); if (o != null && o.state == State.READY && !here(site, o)) work++; }
        }
        if (work > 0 && !blind) return "";
        if (work > 0) return "The big battery needs a working array radar within " + AirDef.BATTERY_LINK + " blocks";
        return all == 0 ? "No radar here" : dark > 0 ? "The radar has no power" : asleep > 0 ? "The radar is asleep: nobody is near" : "The radar is switched off";
    }

    /** What the station's spots page asks for one now. */
    public static String offer(String item) { return AirSpots.name(item) + " " + net.indcomplex.economy.Money.fmt(AirSpots.price(item)); }

    public static Item missile(boolean battery) { return AirDefServer.round(battery ? Unit.BATTERY : Unit.SAM); }
    /** What one costs ready made, the same as Reload at the station; 0 = nobody sells it. */
    public static long price(boolean battery) { return AirDefServer.reloadEach(battery ? Unit.BATTERY : Unit.SAM); }
    public static boolean isMissile(Item it) { return it == missile(false) || it == missile(true); }

    public static String automatic(ServerPlayer p, GuardSites.Site site, BlockPos center) {
        ServerLevel lv = p.server.overworld();
        AirDefData d = AirDefData.get(p.server);
        if (!AirDef.on()) return AirDef.OFF_TEXT;
        int n = 0, no = 0;
        for (Rec r : d.units.values()) {
            if (r.unit.radar() || !here(site, r) || r.mode == Mode.AUTO && r.center == center.asLong()) continue;
            BlockPos at = BlockPos.of(r.pos);
            if (!Heli.boss(p, Site.claimAt(lv, at.getX(), at.getZ()))) return "Only the owner or a partner of the company can choose Automatic.";
            if (!AirCrew.onDuty(lv, r.holder, center)) { no++; continue; }
            r.mode = Mode.AUTO;
            r.center = center.asLong();
            n++;
        }
        d.setDirty();
        return n > 0 ? n + (n == 1 ? " launcher is" : " launchers are") + " on Automatic now." : no > 0 ? AirCrew.missing(lv, center) : "Nothing to change.";
    }
}
