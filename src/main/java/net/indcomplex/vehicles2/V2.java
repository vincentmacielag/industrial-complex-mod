/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.vehicles2;

import net.indcomplex.tank.TankEntity;
import net.indcomplex.vehicles.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.WeakHashMap;

public final class V2 {
    private V2() {}

    /** component bits in VehicleBase.dmg() */
    public static final int ENG = 1, ENG_DEAD = 2, TRK_L = 4, TRK_R = 8, TAIL = 16, ROTOR = 32;

    // ------------------------------------------------------------------ profile (per vehicle kind)
    /** tank size in litres */
    public static float capacity(VehicleBase v) {
        if (v instanceof net.indcomplex.karts.KartEntity k) return k.tank();
        if (v instanceof net.indcomplex.rides.Ride r) return r.tank();
        if (v instanceof net.indcomplex.bigrides.SubEntity) return 100;
        if (v instanceof Fighter) return v instanceof StealthJet ? 2800 : 2400;
        if (v instanceof Helicopter) return v instanceof HeavyLift ? 1500 : v instanceof AttackHeli ? 600 : v instanceof TransportHeli ? 900 : 450;
        if (v instanceof TankEntity) return 600;
        if (v instanceof Apc) return 300;
        if (v instanceof CashTruck) return 200;
        if (v instanceof Forklift) return 40;
        return 80;
    }
    /** minutes of full-throttle running on a full tank */
    public static float minutes(VehicleBase v) {
        if (v instanceof net.indcomplex.karts.KartEntity k) return k.runMinutes();
        if (v instanceof net.indcomplex.rides.Ride r) return r.runMinutes();
        if (v instanceof net.indcomplex.bigrides.SubEntity) return 30;
        if (v instanceof Fighter) return 8;
        if (v instanceof Helicopter) return 12;
        if (v instanceof TankEntity) return 15;
        if (v instanceof Apc || v instanceof CashTruck) return 20;
        return 25;
    }
    public static boolean aircraft(VehicleBase v) { return v instanceof Fighter || v instanceof Helicopter; }
    /** which components can be hit on this vehicle */
    public static int possible(VehicleBase v) {
        int m = ENG;
        if (v instanceof TankEntity) m |= TRK_L | TRK_R;
        if (v instanceof Helicopter) m |= TAIL | ROTOR;
        return m;
    }
    /** main magazine (rounds): APC autocannon, jet and heli cannon, tank coax MG */
    public static int maxAmmo(VehicleBase v) {
        if (v instanceof Apc) return 300;
        if (v instanceof Fighter) return 400;
        if (v instanceof AttackHeli) return 300;
        if (v instanceof TankEntity) return 600;
        return 0;
    }
    /** secondary magazine: tank shells, attack-heli rockets */
    public static int maxAmmo2(VehicleBase v) {
        if (v instanceof TankEntity) return 20;
        if (v instanceof AttackHeli) return 14;
        return 0;
    }
    public static String ammoLabel(VehicleBase v) { return v instanceof TankEntity ? "COAX MG" : v instanceof Apc ? "AUTOCANNON" : v instanceof Fighter ? "CANNON" : "CHAIN GUN"; }
    public static String ammo2Label(VehicleBase v) { return v instanceof TankEntity ? "MAIN GUN" : "ROCKETS"; }
    /** guided/tactical missiles on the rack, -1 = none */
    public static int missiles(VehicleBase v) { return v instanceof Fighter f ? f.missiles() : v instanceof AttackHeli a ? a.missiles() : -1; }
    public static int maxMissiles(VehicleBase v) { return v instanceof Fighter f ? f.maxMissiles() : v instanceof AttackHeli ? 2 : 0; }
    /** exhaust / engine bay, model space (blocks before the model scale; z forward) */
    public static Vec3 enginePoint(VehicleBase v) {
        if (v instanceof Fighter) return new Vec3(0, 0.3, -2.3);
        if (v instanceof AttackHeli) return new Vec3(0, 0.75, -0.55);
        if (v instanceof Helicopter) return new Vec3(0, 1.45, -0.4);
        if (v instanceof TankEntity) return new Vec3(0, 1.9, -2.3);
        if (v instanceof Apc) return new Vec3(0, 1.5, -2.2);
        if (v instanceof Forklift) return new Vec3(0, 1.0, -0.7);
        return new Vec3(0, 1.1, 1.5);
    }
    public static String partName(int bit) {
        return switch (bit) { case ENG -> "engine"; case ENG_DEAD -> "engine (destroyed)"; case TRK_L -> "left track"; case TRK_R -> "right track";
            case TAIL -> "tail rotor"; case ROTOR -> "main rotor"; default -> "hull"; };
    }

    // ------------------------------------------------------------------ fuel burn (server)
    /** 0..1(+) fraction of full-throttle burn right now */
    static float load(VehicleBase v) {
        double sp = Math.hypot(v.getX() - v.xo, v.getZ() - v.zo);
        if (v instanceof net.indcomplex.karts.KartEntity k) sp = k.serverSpeed();
        if (v instanceof net.indcomplex.rides.Ride r) sp = r.serverSpeed();
        if (v instanceof Fighter j) {
            float t = Mth.clamp(v.inThrottle, 0, 1);
            return (0.10f + 0.90f * t) * 1f + (j.afterburner() ? j.spec().burnerFuel() - 0.1f - 0.9f * t : 0);   // 043 jets: the burner drinks for five
        }
        if (v instanceof Helicopter) return (float) (0.45 + 0.55 * Mth.clamp(sp / Helicopter.MAX, 0, 1));
        return (float) (0.10 + 0.90 * Mth.clamp(sp / Math.max(0.1, v.maxSpeed()), 0, 1));
    }

    public static void tick(VehicleBase v) {
        if (!(v.level() instanceof ServerLevel sl)) return;
        if (v.needsFuel() && !v.burning() && v.flag(VehicleBase.F_ENGINE)) {
            float per = v.fuelCap() / (minutes(v) * 60f * 20f);
            float before = v.fuel();
            v.burnAcc += per * load(v);
            if (v.burnAcc >= 0.05f || v.burnAcc >= before) { v.setFuel(before - v.burnAcc); v.burnAcc = 0; }
            float frac = v.fuel() / v.fuelCap();
            if (frac <= 0.15f && before / v.fuelCap() > 0.15f) warn(v, "LOW FUEL", false);
            if (v.fuel() <= 0.01f && before > 0.01f) warn(v, v.takesFuel() ? "OUT OF FUEL" : "BATTERY EMPTY", true);
        }
        if (v.burning() && v.tickCount % 20 == 0)
            sl.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.FIRE_AMBIENT, SoundSource.NEUTRAL, 1.2f, 0.9f);
        if (REPAIRS.size() > 32 && v.tickCount % 200 == 0) REPAIRS.entrySet().removeIf(e -> e.getKey().isRemoved());
    }
    static void warn(VehicleBase v, String msg, boolean red) {
        for (var p : v.getPassengers()) if (p instanceof ServerPlayer sp) {
            sp.displayClientMessage(Component.literal(msg).withStyle(red ? net.minecraft.ChatFormatting.RED : net.minecraft.ChatFormatting.GOLD, net.minecraft.ChatFormatting.BOLD), true);
            sp.playNotifySound(SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.PLAYERS, 0.8f, red ? 0.6f : 1.4f);
        }
    }

    // ------------------------------------------------------------------ controls (controlling instance, client for players)
    public static void filterControls(VehicleBase v) {
        if (v.isRemoved()) return;
        float p = v.enginePower();
        if (p < 1f) {
            v.curFwd *= p;
            v.inThrottle *= p;
            if (p <= 0f) v.inFlags &= ~VehicleBase.IN_BOOST;
        }
        if (v instanceof TankEntity) {
            boolean l = v.hasDmg(TRK_L), r = v.hasDmg(TRK_R);
            if (l && r) { v.curFwd = 0; v.curSteer = 0; }
            else if (l || r) {
                float mv = v.curFwd;
                v.curFwd *= 0.5f;
                if (Math.abs(mv) < 0.01f) v.curSteer *= 0.25f;   // cannot pivot on one track
                else v.curSteer = Mth.clamp(v.curSteer + (l ? 0.6f : -0.6f) * Math.signum(mv), -1f, 1f);   // pulls to the dead side
            }
        }
    }

    // ------------------------------------------------------------------ damage by hit location
    public static void onHit(VehicleBase v, DamageSource s, float eff) {
        if (!(v.level() instanceof ServerLevel sl) || v.isLocked() && v.getPassengers().isEmpty() && false) return;
        var rnd = v.getRandom();
        float chance = Mth.clamp(eff / (v.maxHealth() * 0.08f), 0.05f, 0.65f);
        if (v.health() < v.maxHealth() * 0.35f) chance = Math.max(chance, 0.35f);
        if (rnd.nextFloat() > chance) return;
        int poss = possible(v);
        Vec3 src = s.getSourcePosition();
        double lx = 0, lz = 0, ry = 0;
        if (src != null) {
            Vec3 rel = src.subtract(v.position());
            double yr = v.getYRot() * Mth.DEG_TO_RAD;
            lx = rel.x * Math.cos(yr) + rel.z * Math.sin(yr);
            lz = -rel.x * Math.sin(yr) + rel.z * Math.cos(yr);
            ry = rel.y;
        } else { lx = rnd.nextBoolean() ? 3 : -3; lz = rnd.nextInt(7) - 3; }
        int hit = ENG;
        if (v instanceof TankEntity) {
            boolean side = Math.abs(lx) > Math.abs(lz) * 0.45 + 1.0;
            if (side) hit = lx > 0 ? TRK_L : TRK_R;
            else if (lz < -1.5) hit = ENG;
            else hit = rnd.nextFloat() < 0.3f ? (rnd.nextBoolean() ? TRK_L : TRK_R) : 0;
        } else if (v instanceof Helicopter) {
            if (ry > 4 || rnd.nextFloat() < 0.22f) hit = ROTOR;
            else if (lz < -1.5) hit = rnd.nextFloat() < 0.7f ? TAIL : ENG;
            else hit = ENG;
        }
        if (hit == 0 || (poss & hit) == 0) return;
        int d = v.dmg();
        if (hit == ENG) {
            if ((d & ENG) != 0 || v.health() < v.maxHealth() * 0.3f) hit = ENG_DEAD;
            d |= ENG;
        }
        if ((d & hit) == hit && hit != ENG_DEAD) return;
        d |= hit;
        v.setDmg(d);
        Vec3 at = enginePointWorld(v);
        sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 14, 0.4, 0.3, 0.4, 0.4);
        sl.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y, at.z, 6, 0.3, 0.2, 0.3, 0.03);
        sl.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_BREAK, SoundSource.NEUTRAL, 0.9f, 0.7f);
        String msg = switch (hit) { case ENG_DEAD -> "ENGINE OUT"; case ENG -> "ENGINE HIT"; case TRK_L -> "LEFT TRACK THROWN"; case TRK_R -> "RIGHT TRACK THROWN";
            case TAIL -> "TAIL ROTOR HIT"; default -> "MAIN ROTOR HIT"; };
        for (var p : v.getPassengers()) if (p instanceof ServerPlayer sp) sp.displayClientMessage(Component.literal(msg).withStyle(net.minecraft.ChatFormatting.RED, net.minecraft.ChatFormatting.BOLD), true);
    }
    public static Vec3 enginePointWorld(VehicleBase v) {
        return v.position().add(enginePoint(v).scale(v.modelScale()).yRot(-v.getYRot() * Mth.DEG_TO_RAD));
    }

    // ------------------------------------------------------------------ interaction (wrench, jerrycan, ammo items)
    private static final class Rep { long last; int progress; int bit; }
    private static final Map<VehicleBase, Rep> REPAIRS = new WeakHashMap<>();
    private static final int[] ORDER = {TRK_L, TRK_R, TAIL, ROTOR, ENG_DEAD, ENG};

    static Item item(String id) { return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("indcomplex", id)).orElse(null); }

    public static InteractionResult interact(VehicleBase v, Player p, InteractionHand hand, ItemStack held) {
        if (held.isEmpty() || v.isLocked() || v.burning()) return null;
        if (held.getItem() instanceof WrenchItem) return wrench(v, p);
        if (held.getItem() instanceof JerrycanItem) return jerrycan(v, p, held);
        Item rifle = item("rifle_ammo"), shell = item("tank_shell");
        if (rifle != null && held.is(rifle) && maxAmmo(v) > 0) {
            if (v.ammo() >= maxAmmo(v)) return null;
            if (!v.level().isClientSide) {
                v.setAmmo(v.ammo() + 24);
                if (v instanceof Fighter f) f.fillFlares();
                if (!p.getAbilities().instabuild) held.shrink(1);
                v.playSound(SoundEvents.IRON_DOOR_CLOSE, 0.8f, 1.5f);
                p.displayClientMessage(Component.literal(ammoLabel(v) + ": " + v.ammo() + "/" + maxAmmo(v)), true);
            }
            return InteractionResult.sidedSuccess(v.level().isClientSide);
        }
        if (shell != null && held.is(shell) && v instanceof TankEntity) {
            if (v.ammo2() >= maxAmmo2(v)) return null;
            if (!v.level().isClientSide) {
                v.setAmmo2(v.ammo2() + 1);
                if (!p.getAbilities().instabuild) held.shrink(1);
                v.playSound(SoundEvents.IRON_DOOR_CLOSE, 0.9f, 0.8f);
                p.displayClientMessage(Component.literal("MAIN GUN: " + v.ammo2() + "/" + maxAmmo2(v)), true);
            }
            return InteractionResult.sidedSuccess(v.level().isClientSide);
        }
        return null;
    }

    /** an empty main magazine takes one rifle ammo item from the shooter's inventory */
    public static boolean takeRifleAmmo(VehicleBase v, Player p, int perItem) {
        Item rifle = item("rifle_ammo");
        if (rifle == null) return true;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++)
            if (p.getInventory().getItem(i).is(rifle)) { p.getInventory().getItem(i).shrink(1); v.setAmmo(Math.max(perItem, 24)); return true; }
        return false;
    }

    private static InteractionResult jerrycan(VehicleBase v, Player p, ItemStack held) {
        int l = JerrycanItem.litres(held);
        if (l <= 0 || v.fuelCap() <= 0 || !v.takesFuel()) return null;
        if (v.fuel() >= v.fuelCap() - 0.5f) { if (!v.level().isClientSide) p.displayClientMessage(Component.literal("Tank is full"), true); return InteractionResult.sidedSuccess(v.level().isClientSide); }
        if (!v.level().isClientSide) {
            int pour = (int) Math.min(l, Math.floor(v.fuelCap() - v.fuel()));
            if (pour <= 0) pour = l;
            v.setFuel(v.fuel() + pour);
            if (!p.getAbilities().instabuild) JerrycanItem.set(held, l - pour);
            v.level().playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.BUCKET_EMPTY, SoundSource.NEUTRAL, 0.8f, 0.7f);
            p.displayClientMessage(Component.literal("+" + pour + " L   (" + (int) v.fuel() + "/" + (int) v.fuelCap() + " L)"), true);
        }
        return InteractionResult.sidedSuccess(v.level().isClientSide);
    }

    private static int nextBroken(VehicleBase v) {
        int d = v.dmg();
        for (int b : ORDER) {
            if (b == ENG && (d & ENG_DEAD) != 0) continue;
            if ((d & b) != 0) return b;
        }
        return 0;
    }
    private static boolean heavy(int bit) { return bit != ENG && bit != 0; }
    private static ItemStack findPlate(Player p) {
        var plate = net.indcomplex.material.Materials.PLATE.get(net.indcomplex.material.Metal.STEEL);
        if (plate == null) return ItemStack.EMPTY;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (p.getInventory().getItem(i).is(plate.get())) return p.getInventory().getItem(i);
        return ItemStack.EMPTY;
    }

    /** hold right click with the wrench: repairs component by component, then the hull */
    private static InteractionResult wrench(VehicleBase v, Player p) {
        int bit = nextBroken(v);
        boolean hull = bit == 0;
        if (hull && v.health() >= v.maxHealth() - 0.5f) return null;
        if (v.level().isClientSide) return InteractionResult.SUCCESS;
        ServerLevel sl = (ServerLevel) v.level();
        boolean creative = p.getAbilities().instabuild;
        boolean needPlate = heavy(bit) || (hull && v.health() < v.maxHealth() * 0.5f);
        Rep st = REPAIRS.computeIfAbsent(v, k -> new Rep());
        long now = sl.getGameTime();
        if (now - st.last > 9 || st.bit != bit) st.progress = 0;
        st.last = now; st.bit = bit;
        if (needPlate && !creative && findPlate(p).isEmpty()) {
            p.displayClientMessage(Component.literal("Needs a steel plate for the " + (hull ? "hull" : partName(bit))).withStyle(net.minecraft.ChatFormatting.RED), true);
            return InteractionResult.CONSUME;
        }
        st.progress += 4;
        int need = hull ? 48 : 64;
        Vec3 at = hull ? v.position().add(0, v.getBbHeight() * 0.6, 0) : enginePointWorld(v);
        if (st.progress % 8 == 0) {
            sl.playSound(null, at.x, at.y, at.z, st.progress % 16 == 0 ? SoundEvents.ANVIL_PLACE : SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.NEUTRAL, 0.5f, 1.3f + v.getRandom().nextFloat() * 0.4f);
            sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 6, 0.25, 0.2, 0.25, 0.25);
            v.level().broadcastEntityEvent(v, (byte) 2);
        }
        int bars = Math.min(10, st.progress * 10 / need);
        p.displayClientMessage(Component.literal("Repairing " + (hull ? "hull" : partName(bit)) + "  [" + "|".repeat(bars) + "-".repeat(10 - bars) + "]"), true);
        if (st.progress >= need) {
            st.progress = 0;
            if (needPlate && !creative) findPlate(p).shrink(1);
            if (hull) {
                v.setHealth(v.health() + v.maxHealth() * 0.15f);
                p.displayClientMessage(Component.literal("Hull repaired: " + (int) v.health() + "/" + (int) v.maxHealth()), true);
            } else {
                int d = v.dmg();
                if (bit == ENG_DEAD) d &= ~ENG_DEAD; else d &= ~bit;
                v.setDmg(d);
                v.setHealth(Math.max(v.health(), v.maxHealth() * 0.15f) + v.maxHealth() * 0.05f);
                p.displayClientMessage(Component.literal(Character.toUpperCase(partName(bit).charAt(0)) + partName(bit).substring(1) + " repaired").withStyle(net.minecraft.ChatFormatting.GREEN), true);
            }
            sl.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_USE, SoundSource.NEUTRAL, 0.8f, 1.1f);
            sl.sendParticles(ParticleTypes.HAPPY_VILLAGER, at.x, at.y, at.z, 6, 0.4, 0.3, 0.4, 0);
        }
        return InteractionResult.CONSUME;
    }

    // ------------------------------------------------------------------ rearm (ammo crate)
    /** price of topping up every magazine */
    public static long rearmCost(VehicleBase v) {
        long c = (long) Math.ceil((maxAmmo(v) - v.ammo()) * 0.4) + (long) (maxAmmo2(v) - v.ammo2()) * (v instanceof TankEntity ? 18 : 9);
        int mm = maxMissiles(v), cur = missiles(v);
        if (mm > 0 && cur >= 0) c += (long) (mm - cur) * 120;
        if (v instanceof Fighter f) c += (long) (f.maxFlares() - f.flares()) * 3;   // 043 jets
        return c;
    }
    public static boolean needsRearm(VehicleBase v) { return rearmCost(v) > 0; }

    // ------------------------------------------------------------------ client effects
    public static void clientFx(VehicleBase v) {
        if (!v.level().isClientSide || v.isRemoved() || !VehicleHooks.nearCamera(v)) return;
        Level lv = v.level();
        var r = v.getRandom();
        boolean tank = v instanceof TankEntity;
        float hp = v.health() / v.maxHealth();
        Vec3 e = enginePointWorld(v);
        int t = v.tickCount;
        if (v.burning()) {
            for (int i = 0; i < 2; i++) lv.addParticle(ParticleTypes.FLAME, e.x + (r.nextDouble() - 0.5) * 1.6, e.y + r.nextDouble() * 0.5, e.z + (r.nextDouble() - 0.5) * 1.6, 0, 0.07, 0);
            lv.addParticle(ParticleTypes.LARGE_SMOKE, e.x + (r.nextDouble() - 0.5), e.y + 0.6, e.z + (r.nextDouble() - 0.5), 0, 0.12, 0);
            if (t % 2 == 0) lv.addParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, e.x, e.y + 0.8, e.z, 0, 0.08, 0);
            if (t % 3 == 0) lv.addParticle(ParticleTypes.LAVA, e.x, e.y + 0.4, e.z, 0, 0, 0);
            if (t % 4 == 0) lv.addParticle(ParticleTypes.ELECTRIC_SPARK, e.x, e.y + 0.5, e.z, (r.nextDouble() - 0.5) * 0.3, 0.25, (r.nextDouble() - 0.5) * 0.3);
            return;
        }
        if (!tank) {
            if (hp <= 0.2f) {
                lv.addParticle(ParticleTypes.FLAME, e.x + (r.nextDouble() - 0.5) * 0.6, e.y + 0.1, e.z + (r.nextDouble() - 0.5) * 0.6, 0, 0.05, 0);
                lv.addParticle(ParticleTypes.LARGE_SMOKE, e.x, e.y + 0.3, e.z, (r.nextDouble() - 0.5) * 0.02, 0.09, (r.nextDouble() - 0.5) * 0.02);
                if (t % 2 == 0) lv.addParticle(ParticleTypes.SMOKE, e.x, e.y + 0.4, e.z, 0, 0.12, 0);
                if (t % 5 == 0) lv.addParticle(ParticleTypes.ELECTRIC_SPARK, e.x, e.y + 0.2, e.z, (r.nextDouble() - 0.5) * 0.4, 0.2, (r.nextDouble() - 0.5) * 0.4);
            } else if (hp <= 0.5f) {
                if (t % 2 == 0) lv.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, e.x, e.y + 0.2, e.z, (r.nextDouble() - 0.5) * 0.01, 0.06, (r.nextDouble() - 0.5) * 0.01);
            }
        }
        if (v.hasDmg(ENG) || v.hasDmg(ENG_DEAD)) {
            if (t % 3 == 0) lv.addParticle(v.hasDmg(ENG_DEAD) ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE, e.x, e.y + 0.3, e.z, 0, 0.07, 0);
            if (v.hasDmg(ENG_DEAD) && t % 6 == 0) lv.addParticle(ParticleTypes.ELECTRIC_SPARK, e.x, e.y + 0.2, e.z, (r.nextDouble() - 0.5) * 0.3, 0.15, (r.nextDouble() - 0.5) * 0.3);
        }
        double yr = -v.getYRot() * Mth.DEG_TO_RAD;
        if (v.hasDmg(TAIL) && v instanceof Helicopter) {
            Vec3 tp = v.position().add(new Vec3(0, 1.6, v instanceof AttackHeli ? -4.4 : -4.0).scale(v.modelScale() / 1.5).yRot((float) yr));
            if (t % 3 == 0) lv.addParticle(ParticleTypes.ELECTRIC_SPARK, tp.x, tp.y, tp.z, (r.nextDouble() - 0.5) * 0.3, 0.1, (r.nextDouble() - 0.5) * 0.3);
            if (t % 4 == 0) lv.addParticle(ParticleTypes.SMOKE, tp.x, tp.y, tp.z, 0, 0.05, 0);
        }
        if (v.hasDmg(ROTOR) && v instanceof Helicopter) {
            Vec3 rp = v.position().add(0, 2.9 * v.modelScale() / 1.5, 0);
            if (t % 3 == 0) lv.addParticle(ParticleTypes.ELECTRIC_SPARK, rp.x, rp.y, rp.z, (r.nextDouble() - 0.5) * 0.3, 0.1, (r.nextDouble() - 0.5) * 0.3);
        }
        if (tank) for (int s = 0; s < 2; s++) {
            if (!v.hasDmg(s == 0 ? TRK_L : TRK_R)) continue;
            Vec3 tp = v.position().add(new Vec3(s == 0 ? 2.1 : -2.1, 0.5, (r.nextDouble() - 0.5) * 6.0).yRot((float) yr));
            if (t % 4 == 0) lv.addParticle(ParticleTypes.ELECTRIC_SPARK, tp.x, tp.y, tp.z, 0, 0.1, 0);
        }
    }
}
