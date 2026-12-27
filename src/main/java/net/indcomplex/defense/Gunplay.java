/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.defense;

import net.indcomplex.arsenal.ArsNet;
import net.indcomplex.arsenal.Attach;
import net.indcomplex.core.DamageTypes;
import net.indcomplex.core.ModSounds;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3f;

import java.util.*;

/** Server side hitscan shooting + reloading. Bullets use the shared indcomplex:bullet damage type. No block damage. */
public final class Gunplay {
    private Gunplay() {}

    public static final float HEADSHOT = 1.6f;

    /** Legacy hold-fire path (DefNet.HoldFire / old commands): intentionally inert, firing is the LEFT click Fire packet. */
    public static boolean tryFire(ServerPlayer p, ItemStack st) { return false; }

    // ---------------------------------------------------------------- firing
    public static boolean fire(ServerPlayer p, ItemStack st, boolean ads) {
        if (!(st.getItem() instanceof GunItem gi)) return false;
        if (net.indcomplex.moon2.Guards.refuse(p)) return false;
        GunType g = gi.gun;
        Attach at = Attach.of(st);
        if (p.getCooldowns().isOnCooldown(gi)) return false;
        if (reloading.containsKey(p.getUUID())) return false;
        if (g == GunType.MINIGUN && !net.indcomplex.heavy.Minigun.spun(p, ads)) return false;
        int mag = GunItem.mag(st);
        if (mag <= 0) {
            p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.6f, 1.6f);
            p.getCooldowns().addCooldown(gi, 8);
            PacketDistributor.sendToPlayer(p, new ArsNet.Shot(g.ordinal(), 0f, 0f, true));   // dry-fire click (flag = empty)
            return false;
        }
        st.set(Defense.MAG.get(), mag - 1);
        if (g == GunType.GRENADE) return net.indcomplex.heavy.Heavy.launch40(p, gi, ads);
        ServerLevel level = p.serverLevel();
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getLookAngle();
        Vec3 right = look.cross(new Vec3(0, 1, 0)).normalize();
        Vec3 muzzle = eye.add(look.scale(1.0)).add(right.scale(ads ? 0.0 : 0.26)).add(0, ads ? -0.08 : -0.2, 0);
        boolean supp = at.suppressed();

        float spreadMul = ads ? 0.22f : 1f;
        if (!ads && at.under().equals("laser_module")) spreadMul *= 0.6f;
        float spread = g.spread * spreadMul;
        if (!ads && (g == GunType.SNIPER || g == GunType.AMR)) spread = 0.05f;        // unscoped sniper is a lottery
        if (!ads && g == GunType.DMR) spread += 0.012f;
        float dmgMul = supp ? 0.95f : 1f;
        boolean[] marks = new boolean[2];                          // head, kill
        boolean[] any = new boolean[1];
        for (int i = 0; i < g.pellets; i++) shootRay(p, level, eye, muzzle, look, g, spread, dmgMul, i == 0, supp, marks, any);

        if (!supp) {
            // the shooter's own client draws smoke at the real muzzle; this cloud would sit on the crosshair while aiming
            for (net.minecraft.server.level.ServerPlayer o : level.players())
                if (o != p) level.sendParticles(o, ParticleTypes.SMOKE, false, muzzle.x, muzzle.y, muzzle.z, 2, 0.04, 0.04, 0.04, 0.006);
            if (g == GunType.RAIL) level.sendParticles(ParticleTypes.ELECTRIC_SPARK, muzzle.x + look.x * 0.3, muzzle.y + look.y * 0.3, muzzle.z + look.z * 0.3, 4, 0.06, 0.06, 0.06, 0.12);
        }
        float vol = supp ? 0.22f : 1.0f;
        float pitch = g.soundPitch() * (supp ? 1.25f : 1f) + p.getRandom().nextFloat() * 0.08f;
        level.playSound(null, p.getX(), p.getY(), p.getZ(), g.sound(), SoundSource.PLAYERS, vol, pitch);
        p.getCooldowns().addCooldown(gi, g.delay);

        float kickMul = 1f;
        if (at.muzzle().equals("compensator")) kickMul *= 0.75f;
        if (at.under().equals("vertical_grip")) kickMul *= 0.7f;
        if (ads) kickMul *= 0.8f;
        float kick = g.kick * kickMul;
        float yawKick = (p.getRandom().nextFloat() - 0.5f) * kick * 0.5f;
        PacketDistributor.sendToPlayer(p, new DefNet.Kick(kick * 0.55f, yawKick));
        PacketDistributor.sendToPlayer(p, new ArsNet.Shot(g.ordinal(), kick, yawKick, supp));
        if (any[0]) PacketDistributor.sendToPlayer(p, new ArsNet.HitMark(marks[0], marks[1]));
        return true;
    }

    private static boolean ownRide(ServerPlayer p, Entity x) {
        Entity root = p.getRootVehicle();
        if (root == p) return false;
        Entity xr = x instanceof net.neoforged.neoforge.entity.PartEntity<?> pe ? pe.getParent().getRootVehicle() : x.getRootVehicle();
        return xr == root;
    }
    private static void shootRay(ServerPlayer p, ServerLevel level, Vec3 eye, Vec3 muzzle, Vec3 look, GunType g, float spread, float dmgMul,
                                 boolean first, boolean supp, boolean[] marks, boolean[] any) {
        Random rnd = new Random(p.getRandom().nextLong());
        Vec3 dir = look;
        if (spread > 0) dir = look.add(rnd.nextGaussian() * spread, rnd.nextGaussian() * spread, rnd.nextGaussian() * spread).normalize();
        Vec3 end = eye.add(dir.scale(g.range));
        BlockHitResult bh = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 stop = bh.getType() == HitResult.Type.MISS ? end : bh.getLocation();
        AABB box = new AABB(eye, stop).inflate(1.0);
        List<Map.Entry<Double, Entity>> hits = new ArrayList<>();
        Map<Entity, Vec3> points = new HashMap<>();
        for (Entity e : level.getEntities(p, box, x -> !x.isSpectator() && x.isPickable() && !ownRide(p, x))) {
            AABB bb = e.getBoundingBox().inflate(Math.max(0.1, e.getPickRadius()) + 0.05);
            Optional<Vec3> c = bb.clip(eye, stop);
            if (c.isPresent()) { hits.add(Map.entry(eye.distanceToSqr(c.get()), e)); points.put(e, c.get()); }
        }
        hits.sort(Map.Entry.comparingByKey());
        int n = 0;
        Vec3 tracerEnd = stop;
        for (var h : hits) {
            Entity e = h.getValue();
            Vec3 pt = points.get(e);
            double dist = Math.sqrt(h.getKey());
            // distance falloff: full damage to 45% of range, then down to 55% at max range
            double t = Mth.clamp((dist - g.range * 0.45) / (g.range * 0.55), 0, 1);
            float falloff = g == GunType.RAIL || g == GunType.SNIPER || g == GunType.AMR ? (float) (1 - 0.2 * t) : (float) (1 - 0.45 * t);
            boolean head = e instanceof LivingEntity le && pt.y >= e.getY() + le.getEyeHeight() - 0.28 && !(e instanceof net.minecraft.world.entity.animal.Animal && false);
            float dmg = g.damage * dmgMul * falloff * (head ? HEADSHOT : 1f) * (g == GunType.AMR && net.indcomplex.core.Dmg.isVehicle(e) ? 3.0f : 1f);
            e.invulnerableTime = 0;
            e.hurt(DamageTypes.bullet(level, p, p), dmg);
            any[0] = true;
            marks[0] |= head;
            if (e instanceof LivingEntity le && !le.isAlive()) marks[1] = true;
            level.sendParticles(head ? ParticleTypes.CRIT : ParticleTypes.DAMAGE_INDICATOR, pt.x, pt.y, pt.z, head ? 6 : 2, 0.12, 0.12, 0.12, 0.15);
            n++;
            if (n >= g.pierce) { tracerEnd = eye.add(dir.scale(dist)); break; }
        }
        // tracer: sparse dust streak (rail gets a bright beam)
        Vec3 from = muzzle.add(dir.scale(1.2));
        double len = from.distanceTo(tracerEnd);
        boolean rail = g == GunType.RAIL;
        Vector3f col = rail ? new Vector3f(0.35f, 0.85f, 1f) : new Vector3f(1f, 0.92f, 0.55f);
        DustParticleOptions dust = new DustParticleOptions(col, rail ? 1.2f : 0.4f);
        double step = rail ? 0.6 : (g.pellets > 1 ? 3.5 : supp ? 3.0 : 1.8);
        if (!supp || rail)
            if (first || g.pellets == 1 || rnd.nextInt(3) == 0)
                for (double d = 0; d < len; d += step) {
                    Vec3 q = from.add(dir.scale(d));
                    level.sendParticles(dust, q.x, q.y, q.z, 1, 0, 0, 0, 0);
                    if (rail && d % 1.8 < step) level.sendParticles(ParticleTypes.END_ROD, q.x, q.y, q.z, 1, 0.02, 0.02, 0.02, 0.0);
                }
        if (bh.getType() == HitResult.Type.BLOCK && n == 0) {
            Vec3 l = bh.getLocation();
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(bh.getBlockPos())), l.x, l.y, l.z, 7, 0.1, 0.1, 0.1, 0.06);
            level.sendParticles(ParticleTypes.SMOKE, l.x, l.y, l.z, 1, 0.02, 0.02, 0.02, 0.0);
            level.sendParticles(ParticleTypes.CRIT, l.x, l.y, l.z, 2, 0.05, 0.05, 0.05, 0.1);
        }
    }

    // ---------------------------------------------------------------- reload
    private record Reload(int slot, long end, GunItem gun) {}
    private static final Map<UUID, Reload> reloading = new HashMap<>();
    public static boolean isReloading(UUID id) { return reloading.containsKey(id); }

    public static int countAmmo(Player p, GunType g) {
        int n = 0;
        net.minecraft.world.item.Item ammo = g.ammo();
        for (ItemStack s : p.getInventory().items) if (s.is(ammo)) n += s.getCount();
        for (ItemStack s : p.getInventory().offhand) if (s.is(ammo)) n += s.getCount();
        return n;
    }

    public static void startReload(ServerPlayer p) {
        ItemStack st = p.getMainHandItem();
        if (!(st.getItem() instanceof GunItem gi) || reloading.containsKey(p.getUUID())) return;
        GunType g = gi.gun;
        int mag = GunItem.mag(st);
        int cap = GunItem.capacity(st);
        if (mag >= cap) { p.displayClientMessage(Component.literal("Magazine full"), true); return; }
        if (!p.getAbilities().instabuild && countAmmo(p, g) == 0) {
            p.displayClientMessage(Component.literal("No " + g.ammo().getDescription().getString() + " in inventory"), true);
            return;
        }
        int ticks = g.reload + (Attach.of(st).extMag() ? 6 : 0);
        reloading.put(p.getUUID(), new Reload(p.getInventory().selected, p.level().getGameTime() + ticks, gi));
        p.getCooldowns().addCooldown(gi, ticks);
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), ModSounds.RELOAD.get(), SoundSource.PLAYERS, 0.9f, 1f);
        PacketDistributor.sendToPlayer(p, new ArsNet.ReloadFx(ticks));
    }

    public static void serverTick(MinecraftServer server) {
        if (reloading.isEmpty()) return;
        Iterator<Map.Entry<UUID, Reload>> it = reloading.entrySet().iterator();
        while (it.hasNext()) {
            var en = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(en.getKey());
            Reload r = en.getValue();
            if (p == null) { it.remove(); continue; }
            ItemStack st = p.getMainHandItem();
            if (p.getInventory().selected != r.slot || st.getItem() != r.gun) {   // switched away: cancel
                p.getCooldowns().removeCooldown(r.gun);
                it.remove();
                PacketDistributor.sendToPlayer(p, new ArsNet.ReloadFx(0));
                continue;
            }
            if (p.level().getGameTime() < r.end) continue;
            GunType g = r.gun.gun;
            int need = GunItem.capacity(st) - GunItem.mag(st), took = 0;
            if (p.getAbilities().instabuild) took = need;
            else {
                net.minecraft.world.item.Item ammo = g.ammo();
                List<ItemStack> all = new ArrayList<>(p.getInventory().items);
                all.addAll(p.getInventory().offhand);
                for (ItemStack s : all) {
                    if (took >= need) break;
                    if (!s.is(ammo)) continue;
                    int t = Math.min(need - took, s.getCount());
                    s.shrink(t); took += t;
                }
            }
            st.set(Defense.MAG.get(), GunItem.mag(st) + took);
            it.remove();
        }
    }
}
