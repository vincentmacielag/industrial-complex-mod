/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.site;

import net.indcomplex.space.Big;
import net.indcomplex.space.Kits;
import net.indcomplex.space.SpaceData;
import net.indcomplex.space.Vehicle;
import net.minecraft.core.BlockPos;

public final class CrewDoor {
    private CrewDoor() {}

    /** A purchase through the same hands as the parts. False = nothing was taken. */
    public static boolean charge(Hands h, long amount, String why) { return h.charge(amount, why); }

    /**
     * act: deliver, order (id and stage "kit", "upper", "sat" or "ship"), build, load, service, repair.
     * type: Kits.HERON or Big.ANVIL. Returns the sentence the mount screen would have shown.
     */
    public static String run(Hands h, BlockPos pos, String owner, String type, String act, String id, String stage) {
        SpaceData d = SpaceData.get(h.server);
        if (d.broken()) return "The space records could not be read.";
        if (act.equals("repair")) return MountMenu.repair(h, d, pos, owner);
        if (d.activeFlightAt(pos) != null) return "Not during a countdown or flight.";
        Vehicle v = Assembly.claim(d, pos, owner);
        if (!Big.ANVIL.equals(type)) {
            if (v != null && !Kits.HERON.equals(v.type) && !act.equals("service")) return "Another rocket stands on this mount.";
            return switch (act) {
                case "deliver" -> MountMenu.deliver(h, d, pos, owner, v, type);
                case "order" -> {
                    Vehicle on = v != null ? v : new Vehicle();
                    if (v == null) on.type = Kits.HERON;
                    long total = Assembly.atlasPrice(id) * MountMenu.missing(h, on, id, stage);
                    yield MountMenu.order(h, d, pos, owner, v, type, id, stage, total);
                }
                case "build" -> MountMenu.build(h, d, v);
                case "load" -> MountMenu.load(h, d, pos, v);
                case "service" -> MountMenu.service(h, d, v);
                default -> "";
            };
        }
        Vehicle booster = v;
        if (booster == null) { booster = new Vehicle(); booster.type = Big.ANVIL; booster.owner = owner; booster.mountPos = pos.immutable(); }
        else if (!Big.ANVIL.equals(booster.type)) return "Another rocket stands on this mount.";
        Vehicle ship = Assembly.shipFor(d, pos, owner);
        if (ship == null) { ship = new Vehicle(); ship.type = Big.ARGOSY; ship.owner = owner; ship.mountPos = pos.immutable(); }
        return switch (act) {
            case "deliver" -> MountMenu.bigDeliver(h, d, pos, booster, ship);
            case "order" -> {
                Vehicle into = stage.equals("ship") ? ship : booster;
                long total = Assembly.atlasPrice(id) * MountMenu.missing(h, into, id, "kit");
                yield MountMenu.bigOrder(h, d, pos, into, booster, id, total);
            }
            case "build" -> MountMenu.bigBuild(h, d, booster, ship);
            case "load" -> MountMenu.bigLoad(h, d, booster);
            case "service" -> MountMenu.bigService(h, d, booster, ship);
            default -> "";
        };
    }
}
