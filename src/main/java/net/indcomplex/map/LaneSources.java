/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.map;

import net.indcomplex.cargo.CargoApi;
import net.indcomplex.cargo.Mode;
import net.indcomplex.cargo.VehicleType;
import net.indcomplex.core.Lanes;
import net.indcomplex.haul.Haul;
import net.indcomplex.pharma.PharmaData;
import net.indcomplex.space.Flight;
import net.indcomplex.space.OwnerKey;
import net.indcomplex.space.Pose;
import net.indcomplex.space.Profiles;
import net.indcomplex.space.SiteRec;
import net.indcomplex.space.SpaceData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

import java.util.function.Consumer;

import static net.indcomplex.map.MapLayers.*;

final class LaneSources {
    private LaneSources() {}

    /** Headquarters of the firms that stand in the world. */
    private static final String SITES = "company_sites";

    static void init() {
        add(PORTS, (p, out) -> cargo(p, out, PORTS));
        add(YARDS, (p, out) -> cargo(p, out, YARDS));
        add(VEHICLES, (p, out) -> cargo(p, out, VEHICLES));
        add(YARDS, LaneSources::haulYards);
        add(LAUNCH, LaneSources::launchSites);
        add(VEHICLES, LaneSources::rockets);
        layer(new Layer(SITES, "Company sites", Icon.HQ, 0xFFE879F9, true));
        add(SITES, LaneSources::firmSites);
        layer(new Layer(ATTACKS, "Attack warnings", Icon.WARNING, 0xFFDC2626, true));
        add(ATTACKS, LaneSources::attacks);
    }

    private static void cargo(ServerPlayer p, Consumer<Mark> out, String layer) {
        if (!Lanes.on("cargo")) return;
        for (CargoApi.Spot s : CargoApi.spots(p.server, p.getUUID())) {
            boolean berth = s.layer().equals("berth");
            // country ports and open airports are on the map already (MapSources); own ports of others are not
            String to = berth || s.layer().equals("port") && s.id().startsWith("port:own") ? PORTS
                    : s.layer().equals("yard") ? YARDS : s.layer().equals("vehicle") ? VEHICLES : null;
            if (!layer.equals(to)) continue;
            Mark m = Mark.at("cargo_" + s.id(), s.name(), s.x(), s.z()).text(s.detail());
            if (berth) m.icon(Icon.BERTH);
            if (layer.equals(VEHICLES)) for (VehicleType t : VehicleType.values())   // the name is "<type> <number>"
                if (s.name().startsWith(t.label + " ")) m.icon(t.mode == Mode.AIR ? Icon.PLANE : t.mode == Mode.SEA ? Icon.SHIP : Icon.TRUCK);
            out.accept(m);
        }
    }

    private static void haulYards(ServerPlayer p, Consumer<Mark> out) {
        for (Haul.Place y : Haul.places(p)) out.accept(Mark.at(y.id(), y.name(), y.x(), y.z()).text(y.text()));
    }

    private static void launchSites(ServerPlayer p, Consumer<Mark> out) {
        if (!Lanes.on("space")) return;
        for (SiteRec r : SpaceData.get(p.server).pieces()) {
            if (!r.piece().equals("launch_mount") || !OwnerKey.isMember(r.owner(), p.getUUID())) continue;
            BlockPos at = r.pos();
            out.accept(Mark.at("pad_" + at.asLong(), "Launch mount", at.getX(), at.getZ()).text("Owner: " + OwnerKey.name(p.server, r.owner()) + "."));
        }
    }

    private static void rockets(ServerPlayer p, Consumer<Mark> out) {
        if (!Lanes.on("space")) return;
        for (Flight f : SpaceData.get(p.server).flights.values()) {
            if (!f.active() || !OwnerKey.isMember(f.owner, p.getUUID())) continue;
            var profile = Profiles.get(f.profile);
            if (profile == null) continue;
            Pose at = profile.poseAt(f, 0, f.time(p.server.overworld().getGameTime(), 0));
            out.accept(Mark.at("flight_" + f.id, "Your rocket", (int) Math.round(at.x()), (int) Math.round(at.z())).icon(Icon.ROCKET)
                    .text(f.state == Flight.State.COUNTDOWN ? "Counting down." : "In flight."));
        }
    }

    private static final String ATTACKS = "attack_warnings";

    private static void attacks(ServerPlayer p, Consumer<Mark> out) {
        for (var w : net.indcomplex.war.Warnings.of(p))
            out.accept(Mark.at("warn_" + w.site().key(), "Attack warning", w.site().centreX(), w.site().centreZ()).text(w.words())
                    .area(w.site().x1() - w.site().x0() + 1, w.site().z1() - w.site().z0() + 1));
    }

    private static void firmSites(ServerPlayer p, Consumer<Mark> out) {
        if (Lanes.on("maptrue")) for (MapPlaces.Lot l : MapPlaces.lots()) if (!l.rockets()) // maptrue: rocket firms stand in the launch layer
            out.accept(Mark.at("co_" + l.id(), l.name(), l.x(), l.z()).area(l.w(), l.d()).text("A company's site: " + l.trade() + "."));
        for (PharmaData.Placed q : PharmaData.get(p.server).placed) {
            if (!q.kind.equals("hq")) continue;
            var c = net.indcomplex.core.Companies.get(q.company);
            BlockPos at = q.pos();
            out.accept(Mark.at("firm_" + q.company, (c == null ? q.company : c.name()) + " headquarters", at.getX(), at.getZ()).text("A company's headquarters."));
        }
    }
}
