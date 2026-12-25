/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo;

import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** What other parts ask the shipping company (headquarters, map). Account = player UUID as text, or "biz:&lt;id&gt;". */
public final class CargoApi {
    private CargoApi() {}

    public record Summary(int vehicles, int crew, int jobs, long earnedThisHour, long capPerHour, List<String> lines, List<String> attention) {}

    /** A point for the map. layer = "port", "berth", "yard", "airport" (open ones), "vehicle" (own, under way). */
    public record Spot(String layer, String id, String name, int x, int z, String detail) {}

    public static Summary summary(MinecraftServer s, String account) {
        CargoEngine g = Cargo.engine(s);
        List<String> lines = new ArrayList<>(), attention = new ArrayList<>();
        int vehicles = 0, crew = 0, jobs = 0;
        for (CargoData.Vehicle v : g.data.vehicles.values()) {
            if (!v.account.equals(account)) continue;
            vehicles++;
            CargoData.Job j = g.jobOf(v.id);
            lines.add(v.type.label + " " + v.id + ": " + (j != null ? g.sentence(j) : "at " + Places.name(v.place) + ", " + v.condition + "% condition."));
            if (j == null && v.status.startsWith("Waiting")) attention.add(v.type.label + " " + v.id + " - " + v.status);
            if (v.condition < 50) attention.add(v.type.label + " " + v.id + " is worn (" + v.condition + "%): repair it.");
        }
        for (CargoData.Crew c : g.data.crew.values()) if (c.account.equals(account)) crew++;
        for (CargoData.Job j : g.data.jobs.values()) {
            if (!j.account.equals(account)) continue;
            jobs++;
            if (j.vehicle == 0) lines.add("Goods with the " + (Carrier.of(j.carrier) == null ? "carrier" : Carrier.of(j.carrier).label) + ": " + g.sentence(j));
            if (j.step == Step.WAIT) attention.add(g.sentence(j));
        }
        UUID boss = g.env.person(account, null);
        return new Summary(vehicles, crew, jobs, boss == null ? 0 : g.used(boss), boss == null ? CargoPrices.CAP_BASE : g.capFor(boss), lines, attention);
    }

    public static List<Spot> spots(MinecraftServer s, UUID viewer) {
        CargoEngine g = Cargo.engine(s);
        List<Spot> out = new ArrayList<>();
        List<String> accounts = DeskServer.accounts(g, viewer, false);
        for (Place p : Places.of(Place.Type.PORT)) {
            boolean own = accounts.stream().anyMatch(a -> g.owns(a, p.id()));
            out.add(new Spot(own ? "berth" : "port", p.id(), p.name(), p.x(), p.z(), own ? "Your berth" : "Port"));
        }
        for (Place p : Places.of(Place.Type.YARD)) out.add(new Spot("yard", p.id(), p.name(), p.x(), p.z(), "Loads from " + p.issuer()));
        for (Place p : Places.of(Place.Type.AIRPORT)) if (g.env.airOpen(p.id())) out.add(new Spot("airport", p.id(), p.name(), p.x(), p.z(), "Cargo airport"));
        for (CargoData.Vehicle v : g.data.vehicles.values()) {
            if (!accounts.contains(v.account)) continue;
            CargoData.Job j = g.jobOf(v.id);
            if (j == null || j.step != Step.TRAVEL) continue;
            double f = (g.env.now() - j.stepStart) / (double) Math.max(1, j.stepEnd - j.stepStart);
            double[] at = SeaLanes.point(SeaLanes.path(j.from, j.to), f);
            out.add(new Spot("vehicle", "cargo:" + v.id, v.type.label + " " + v.id, (int) at[0], (int) at[1], g.sentence(j)));
        }
        return out;
    }
}
