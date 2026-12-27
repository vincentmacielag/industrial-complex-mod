/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.aegis;

import net.indcomplex.aircombat.JetSpec;
import net.indcomplex.vehicles.Fighter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.List;

/**
 * Air-launched Anti-Ship & Standoff Strike Missiles (US Stealth LRASM / JASSM-ER + Eastern ASM)
 * with strict real-life aircraft compatibility rules!
 *
 * - US LRASM / JASSM-ER allowed ONLY on: F-15E (fighter_jet), F-16C (jet_light_w), F-35 (jet_strike_w),
 *   B-1B (bomber_fast_w / bomber_supersonic_w), B-2 (bomber_stealth_w), B-52 (bomber_heavy_w).
 * - F-22 Raptor (stealth_jet): strictly air-superiority — rejects LRASM/JASSM with a clear message!
 * - Eastern jets/bombers (Su-27, MiG-29, J-20, Tu-160, Tu-95): can fire Eastern ASM (anti_ship_missile_e),
 *   shorter BVR range (650-750m) & non-stealth.
 */
public final class AirStandoff {
    private AirStandoff() {}

    public static final String TAG_TYPE = "indc_standoff_type";
    public static final String TAG_COUNT = "indc_standoff_count";
    public static final String TAG_CD = "indc_standoff_cd";

    /** Right-click a jet with LRASM, JASSM-ER, or Eastern ASM to load standoff ordnance (with strict compatibility check!). */
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract ev) {
        if (!(ev.getTarget() instanceof Fighter f) || f.display()) return;
        ItemStack held = ev.getItemStack();
        if (held.isEmpty()) return;
        String itemPath = BuiltInRegistries.ITEM.getKey(held.getItem()).getPath();
        BvrMissile.Type missileType = switch (itemPath) {
            case "lrasm_missile" -> BvrMissile.Type.LRASM;
            case "jassm_missile" -> BvrMissile.Type.JASSM_ER;
            case "anti_ship_missile_e" -> BvrMissile.Type.ASM_E;
            default -> null;
        };
        if (missileType == null) return;

        ev.setCanceled(true);
        ev.setCancellationResult(InteractionResult.sidedSuccess(ev.getLevel().isClientSide));
        if (ev.getLevel().isClientSide) return;

        String jetId = BvrRadar.entityPath(f);
        String reject = compatibilityError(jetId, missileType);
        if (!reject.isEmpty()) {
            ev.getEntity().displayClientMessage(Component.literal(reject), true);
            return;
        }
        int cap = JetSpec.standoffCapacity(jetId);
        CompoundTag pd = f.getPersistentData();
        String curType = pd.getString(TAG_TYPE);
        int curCount = pd.getInt(TAG_COUNT);
        if (!curType.isEmpty() && !curType.equals(missileType.name()) && curCount > 0) {
            ev.getEntity().displayClientMessage(Component.literal("Already loaded with " + curCount + "x " + BvrMissile.Type.valueOf(curType).label + ". Fire or unload first."), true);
            return;
        }
        if (curCount >= cap) {
            ev.getEntity().displayClientMessage(Component.literal("Standoff bays full (" + curCount + "/" + cap + ")."), true);
            return;
        }
        pd.putString(TAG_TYPE, missileType.name());
        pd.putInt(TAG_COUNT, curCount + 1);
        if (!ev.getEntity().getAbilities().instabuild) held.shrink(1);
        f.playSound(SoundEvents.IRON_DOOR_CLOSE, 0.9f, 1.3f);
        ev.getEntity().displayClientMessage(Component.literal("Loaded " + missileType.label + " (" + (curCount + 1) + "/" + cap + ") on " + BvrRadar.classifyJetId(jetId)), true);
    }

    /** Returns "" if compatible, or a clear real-life explanation why this airframe cannot mount that standoff missile. */
    public static String compatibilityError(String jetId, BvrMissile.Type missileType) {
        if (missileType == BvrMissile.Type.LRASM || missileType == BvrMissile.Type.JASSM_ER) {
            if (JetSpec.canCarryLrasm(jetId)) return "";
            if ("stealth_jet".equals(jetId)) {
                return "F-22 Raptor is strictly an air-superiority fighter and cannot mount LRASM / JASSM-ER standoff missiles.";
            }
            if (JetSpec.canCarryEastAsm(jetId)) {
                return BvrRadar.classifyJetId(jetId) + " uses Eastern ordnance (anti_ship_missile_e), not US LRASM/JASSM-ER.";
            }
            return BvrRadar.classifyJetId(jetId) + " is not rated for US LRASM / JASSM-ER standoff missiles.";
        }
        if (missileType == BvrMissile.Type.ASM_E) {
            if (JetSpec.canCarryEastAsm(jetId)) return "";
            return BvrRadar.classifyJetId(jetId) + " cannot mount Eastern anti-ship missiles (anti_ship_missile_e).";
        }
        return "Unsupported air-launched standoff missile.";
    }

    /** Load standoff rounds programmatically (used by checks / commands). */
    public static String loadJet(Fighter f, BvrMissile.Type missileType, int count) {
        String jetId = BvrRadar.entityPath(f);
        String err = compatibilityError(jetId, missileType);
        if (!err.isEmpty()) return err;
        int cap = JetSpec.standoffCapacity(jetId);
        int set = Math.min(cap, Math.max(1, count));
        f.getPersistentData().putString(TAG_TYPE, missileType.name());
        f.getPersistentData().putInt(TAG_COUNT, set);
        return "";
    }

    /** Fire a BVR standoff missile (LRASM / JASSM-ER / Eastern ASM) from the player's current aircraft at a CEC track (900-1,200m!). */
    public static String fireFromJet(ServerLevel lv, ServerPlayer sp, int requestedTrackId) {
        if (!(sp.getVehicle() instanceof Fighter f) || f.getControllingPassenger() != sp) {
            return "Fly a compatible strike jet or bomber to launch air-to-surface BVR missiles.";
        }
        String jetId = BvrRadar.entityPath(f);
        CompoundTag pd = f.getPersistentData();
        int count = pd.getInt(TAG_COUNT);
        BvrMissile.Type loadedType = null;
        if (count > 0 && !pd.getString(TAG_TYPE).isEmpty()) {
            try { loadedType = BvrMissile.Type.valueOf(pd.getString(TAG_TYPE)); } catch (Exception ignored) {}
        }
        // In creative mode, default to the airframe's authentic standoff missile if compatible!
        if (loadedType == null && sp.getAbilities().instabuild) {
            if (JetSpec.canCarryLrasm(jetId)) loadedType = BvrMissile.Type.LRASM;
            else if (JetSpec.canCarryEastAsm(jetId)) loadedType = BvrMissile.Type.ASM_E;
        }
        if (loadedType == null) {
            String f22Err = compatibilityError(jetId, BvrMissile.Type.LRASM);
            if ("stealth_jet".equals(jetId)) return f22Err;
            return "No LRASM / JASSM-ER / Eastern ASM loaded. Right-click this aircraft on the ground with a standoff missile.";
        }
        String err = compatibilityError(jetId, loadedType);
        if (!err.isEmpty()) return err;

        long now = lv.getGameTime();
        if (pd.getLong(TAG_CD) > now) return "Standoff weapon bay cycling — wait a moment.";

        List<AegisNetwork.Track> pic = AegisNetwork.fusedPicture(lv, sp.getUUID(), null, f.getX(), f.getZ());
        AegisNetwork.Track target = null;
        double best = Double.MAX_VALUE;
        for (AegisNetwork.Track t : pic) {
            if (t.iff == BvrRadar.Iff.FRIENDLY || !loadedType.canTarget(t.category)) continue;
            double d = Math.hypot(t.x - f.getX(), t.z - f.getZ());
            if (d > loadedType.maxRange) continue;
            if (requestedTrackId > 0) {
                if (t.trackId == requestedTrackId) { target = t; best = d; break; }
            } else {
                double score = d + (t.iff == BvrRadar.Iff.HOSTILE ? 0 : 3000);
                if (score < best) { best = score; target = t; }
            }
        }
        if (target == null) {
            return "No valid surface target on CEC radar within " + loadedType.maxRange + "m (" + loadedType.label + ").";
        }
        double dist = Math.hypot(target.x - f.getX(), target.z - f.getZ());
        Vec3 launchPos = f.position().add(0, -1.0, 0).add(f.nose().scale(4.0));
        BvrMissile.Flight fl = BvrMissile.launch(lv, loadedType, sp.getUUID(), "p:" + sp.getUUID(), "player",
                BvrRadar.classifyJetId(jetId), launchPos, target.trackId, target.entityUuid, 0,
                target.category, new Vec3(target.x, target.y, target.z));
        if (fl == null) return "Could not release standoff missile.";

        pd.putLong(TAG_CD, now + 40);
        if (!sp.getAbilities().instabuild && count > 0) pd.putInt(TAG_COUNT, count - 1);
        lv.playSound(null, f.getX(), f.getY(), f.getZ(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 2.5f, 0.7f);
        String msg = String.format("%s RELEASED from %s -> %s (%dm, ETA %.1fs, %d left)",
                loadedType.label, BvrRadar.classifyJetId(jetId), target.classLabel, (int) dist, fl.etaSeconds(), pd.getInt(TAG_COUNT));
        sp.displayClientMessage(Component.literal(msg), true);
        return msg;
    }

    /** AI Valemont strike flights (F-15E, F-35, B-1B, B-2, B-52) autonomously launch LRASM from 900-1,200m at hostile naval tracks! */
    public static void tickValemontFlights(MinecraftServer server) {
        if (server.getTickCount() % 80 != 0) return;
        ServerLevel lv = server.overworld();
        if (lv == null) return;
        long now = lv.getGameTime();
        for (Entity e : lv.getAllEntities()) {
            if (!(e instanceof Fighter f) || f.display() || f.isRemoved() || f.getControllingPassenger() != null) continue;
            if (!"valemont".equalsIgnoreCase(f.faction())) continue;
            String jetId = BvrRadar.entityPath(f);
            if (!JetSpec.canCarryLrasm(jetId)) continue;
            CompoundTag pd = f.getPersistentData();
            if (pd.getLong(TAG_CD) > now) continue;
            List<AegisNetwork.Track> pic = AegisNetwork.fusedPicture(lv, null, "valemont", f.getX(), f.getZ());
            for (AegisNetwork.Track t : pic) {
                if (t.iff != BvrRadar.Iff.HOSTILE || t.category != BvrRadar.Category.SEA) continue;
                double d = Math.hypot(t.x - f.getX(), t.z - f.getZ());
                if (d >= 180.0 && d <= BvrMissile.Type.LRASM.maxRange) {
                    BvrMissile.launch(lv, BvrMissile.Type.LRASM, null, "nation:valemont", "valemont",
                            "Valemont " + BvrRadar.classifyJetId(jetId),
                            f.position().add(0, -1.0, 0), t.trackId, t.entityUuid, 0,
                            BvrRadar.Category.SEA, new Vec3(t.x, t.y, t.z));
                    pd.putLong(TAG_CD, now + 600);
                    break;
                }
            }
        }
    }

    /** Returns an item stack for loaded standoff ordnance (e.g. if unloading). */
    public static ItemStack unload(Fighter f) {
        CompoundTag pd = f.getPersistentData();
        int n = pd.getInt(TAG_COUNT);
        String ts = pd.getString(TAG_TYPE);
        if (n <= 0 || ts.isEmpty()) return ItemStack.EMPTY;
        pd.putInt(TAG_COUNT, 0);
        pd.putString(TAG_TYPE, "");
        try {
            BvrMissile.Type t = BvrMissile.Type.valueOf(ts);
            Item it = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("indcomplex", t.itemPath)).orElse(null);
            if (it != null) return new ItemStack(it, n);
        } catch (Exception ignored) {}
        return ItemStack.EMPTY;
    }
}
