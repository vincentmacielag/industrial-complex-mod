/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.licensing;

import net.indcomplex.core.Hooks;
import net.indcomplex.factions.Nation;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;

/**
 * Which jobs need a license and whether a machine may run them. Rules:
 *  - A gun / gun part / ammo job needs the matching license for the nation the machine stands in.
 *  - A machine's "license holder" is the player who picked the job (or a licensed player within 48 blocks when it was started remotely).
 *  - Machines outside every nation's borders are lawless: no license needed (and none can be bought).
 */
public final class Gate {
    private Gate() {}
    public static final String FIREARMS = "firearms", AMMO = "ammo",
            DEFENSE_WEST = "defense_west", DEFENSE_EAST = "defense_east";
    public static final long DEFENSE_LICENSE_PRICE = 50_000L;
    public static final int DEFENSE_LICENSE_STANDING = 10;

    /** Output item paths that need the Firearms Manufacturing License (guns and the controlled parts of a gun). */
    public static final Set<String> FIREARM_ITEMS = new HashSet<>(List.of(
            "pistol_barrel", "rifle_barrel", "receiver", "pistol_slide", "trigger_group", "hardened_barrel", "rpg_launcher",
            "rifled_barrel", "bolt_carrier", "firing_pin_set", "magazine_body",
            "manpads", "heavy_mg_50cal",
            "manpads_e", "heavy_mg_e"));
    /** Output item paths that need the Ammunition License. */
    public static final Set<String> AMMO_ITEMS = new HashSet<>(List.of(
            "cartridge_case", "pistol_ammo", "rifle_ammo", "shotgun_shells", "rail_slug", "magnum_ammo", "sniper_ammo",
            "primer_cup", "bullet_projectile", "primed_case", "military_ammo_crate",
            "bmg_ammo", "grenade_40mm", "ammo_belt", "ammo_can_50", "manpads_missile",
            "short_missile_e", "tactical_missile", "anti_ship_missile", "anti_ship_missile_e",
            "interceptor_missile", "interceptor_e", "air_missile_e", "tow_missile", "spike_missile", "atgm_missile_e",
            "tank_shell", "ammo_762_box", "ammo_50bmg_can", "ammo_20mm_belt", "ammo_30mm_belt",
            "ammo_50mm_flak_can", "ammo_5in_shell", "ammo_130mm_shell"));
    static {
        for (net.indcomplex.defense.GunType g : net.indcomplex.defense.GunType.values()) FIREARM_ITEMS.add(g.id);
    }

    private static final Map<String, String> CACHE = new HashMap<>();
    /** FIREARMS, AMMO or null (free to make). */
    public static String kindOf(Job j) {
        if (j == null) return null;
        String v = CACHE.get(j.id());
        if (v == null) {
            try {
                String p = BuiltInRegistries.ITEM.getKey(j.output().get()).getPath();
                v = FIREARM_ITEMS.contains(p) ? FIREARMS : AMMO_ITEMS.contains(p) ? AMMO : "";
            } catch (Throwable t) { return null; }
            CACHE.put(j.id(), v);
        }
        return v.isEmpty() ? null : v;
    }
    public static String itemKind(String path) { return FIREARM_ITEMS.contains(path) ? FIREARMS : AMMO_ITEMS.contains(path) ? AMMO : null; }
    public static String licenseName(String kind) {
        return switch (kind) {
            case FIREARMS -> "Firearms Manufacturing License";
            case AMMO -> "Ammunition License";
            case DEFENSE_WEST -> "Western Defense License";
            case DEFENSE_EAST -> "Eastern Defense License";
            default -> kind;
        };
    }
    /** 043 defense_industry: issuing nation of a bloc defense license. */
    public static String defenseNation(String kind) {
        return DEFENSE_WEST.equals(kind) ? "valemont" : DEFENSE_EAST.equals(kind) ? "ostrand" : null;
    }
    public static boolean hasDefenseLicense(net.minecraft.server.MinecraftServer s, UUID who, int bloc) {
        if (bloc == 0) return true;
        String kind = bloc > 0 ? DEFENSE_WEST : DEFENSE_EAST;
        return LicData.get(s).has(who, kind, defenseNation(kind));
    }

    private static String key(ServerLevel lv, BlockPos p) { return lv.dimension().location() + "|" + p.getX() + "," + p.getY() + "," + p.getZ(); }
    public static String nationAt(ServerLevel lv, BlockPos p) { try { return Hooks.nationAt.at(lv, p); } catch (Throwable t) { return null; } }
    public static String nationName(String id) { Nation n = Nation.get(id); return n == null ? id : n.name(); }

    public static String denyText(String kind, String nation) {
        return "Need a " + licenseName(kind) + " for " + nationName(nation) + " - buy it from the " + nationName(nation)
                + " Ministry of Trade on your Tablet (Licenses app) while inside " + nationName(nation) + ".";
    }

    /** Returns a UUID (owner or a co-op company member) holding the required license, or null. */
    private static UUID licensedFor(net.minecraft.server.MinecraftServer server, LicData d, UUID owner, String kind, String nation) {
        if (owner == null) return null;
        if (d.has(owner, kind, nation)) return owner;
        for (var b : net.indcomplex.business.BizData.get(server).biz.values()) {
            if (b.role(owner) < 0) continue;
            for (UUID m : b.members.keySet()) {
                if (d.has(m, kind, nation)) return m;
            }
        }
        return null;
    }

    /** Player picks a job on a machine: true if allowed (records them as the license holder). Else tells them why. */
    public static boolean selectOk(ServerPlayer p, ProductionMachineBlockEntity be, Job job) {
        String kind = kindOf(job);
        if (kind == null || !(be.getLevel() instanceof ServerLevel lv)) return true;
        String nation = nationAt(lv, be.getBlockPos());
        if (nation == null) return true;
        LicData d = LicData.get(p.server);
        UUID ok = licensedFor(p.server, d, p.getUUID(), kind, nation);
        if (ok != null) { d.holders.put(key(lv, be.getBlockPos()), ok); d.setDirty(); return true; }
        p.displayClientMessage(Component.literal(denyText(kind, nation)).withStyle(ChatFormatting.RED), false);
        return false;
    }

    /** Called when a machine is about to start a cycle. */
    public static boolean allowed(ProductionMachineBlockEntity be, Job job) {
        String kind = kindOf(job);
        if (kind == null || !(be.getLevel() instanceof ServerLevel lv)) return true;
        String nation = nationAt(lv, be.getBlockPos());
        if (nation == null) return true;
        var server = lv.getServer();
        LicData d = LicData.get(server);
        String k = key(lv, be.getBlockPos());
        UUID h = d.holders.get(k);
        if (h != null) {
            if (d.has(h, kind, nation)) return true;
            UUID ok = licensedFor(server, d, h, kind, nation);
            if (ok != null) { d.holders.put(k, ok); d.setDirty(); return true; }
        }
        String rKey = lv.dimension().location() + "|" + be.getBlockPos().asLong();
        net.indcomplex.shop.ShopRegistry.Rec rec = net.indcomplex.shop.ShopRegistry.get(server).recs.get(rKey);
        if (rec != null && rec.owner != null) {
            UUID ok = licensedFor(server, d, rec.owner, kind, nation);
            if (ok != null) { d.holders.put(k, ok); d.setDirty(); return true; }
        }
        if (lv.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
            net.indcomplex.property.Claim c = net.indcomplex.property.PropertyData.get(lv).claimAt(be.getBlockPos().getX(), be.getBlockPos().getZ());
            if (c != null) {
                UUID ok = licensedFor(server, d, c.owner, kind, nation);
                if (ok == null) {
                    for (UUID partner : c.partners.keySet()) {
                        ok = licensedFor(server, d, partner, kind, nation);
                        if (ok != null) break;
                    }
                }
                if (ok == null && c.company()) {
                    var b = net.indcomplex.business.BizData.get(server).biz.get(c.biz);
                    if (b != null) {
                        for (UUID m : b.members.keySet()) {
                            if (d.has(m, kind, nation)) { ok = m; break; }
                        }
                    }
                }
                if (ok != null) { d.holders.put(k, ok); d.setDirty(); return true; }
            }
        }
        for (ServerPlayer sp : lv.players()) {
            if (sp.distanceToSqr(be.getBlockPos().getX(), be.getBlockPos().getY(), be.getBlockPos().getZ()) > 48 * 48) continue;
            UUID ok = licensedFor(server, d, sp.getUUID(), kind, nation);
            if (ok != null) { d.holders.put(k, ok); d.setDirty(); return true; }
        }
        return false;
    }

    // ---- prices ----
    private static final Map<String, Long> PRICE = Map.of("red_mesa", 12000L, "saltmarsh", 15000L, "brinehold", 16000L, "verdant", 20000L, "kaldera", 22000L,
            "tarnfell", 25000L, "ostrand", 28000L, "ironhaven", 30000L, "sunreach", 38000L, "valemont", 45000L);
    public static long price(String kind, String nation) {
        if (DEFENSE_WEST.equals(kind) || DEFENSE_EAST.equals(kind)) return DEFENSE_LICENSE_PRICE;
        long base = PRICE.getOrDefault(nation, 30000L);
        return kind.equals(AMMO) ? Math.round(base * 0.4) : base;
    }
}
