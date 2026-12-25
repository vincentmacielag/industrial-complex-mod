/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.heavy;

import net.indcomplex.arsenal.ArsNet;
import net.indcomplex.core.Reg;
import net.indcomplex.defense.GunItem;
import net.indcomplex.defense.GunType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class Heavy {
    private Heavy() {}

    public static final DeferredHolder<EntityType<?>, EntityType<SamMissileEntity>> SAM_MISSILE =
            Reg.ENTITIES.register("manpads_missile", () -> EntityType.Builder.<SamMissileEntity>of(SamMissileEntity::new, MobCategory.MISC)
                    .sized(0.4f, 0.4f).clientTrackingRange(24).updateInterval(1).fireImmune().noSave().build("manpads_missile"));
    public static final DeferredHolder<EntityType<?>, EntityType<HeavyMgEntity>> MG =
            Reg.ENTITIES.register("heavy_mg", () -> EntityType.Builder.<HeavyMgEntity>of(HeavyMgEntity::new, MobCategory.MISC)
                    .sized(0.9f, 1.0f).clientTrackingRange(16).updateInterval(2).fireImmune().build("heavy_mg"));
    public static final DeferredHolder<EntityType<?>, EntityType<Grenade40Entity>> GRENADE40 =
            Reg.ENTITIES.register("grenade_40mm", () -> EntityType.Builder.<Grenade40Entity>of(Grenade40Entity::new, MobCategory.MISC)
                    .sized(0.2f, 0.2f).clientTrackingRange(8).updateInterval(2).noSave().build("grenade_40mm"));

    public static void init(IEventBus modBus) {
        modBus.addListener(HeavyNet::register);
        NeoForge.EVENT_BUS.register(Heavy.class);
        HeavyEconomy.init();
    }

    /** Gunplay hook: the 40 mm launcher lobs a grenade instead of a hitscan. */
    public static boolean launch40(ServerPlayer p, GunItem gi, boolean ads) {
        Grenade40Entity g = new Grenade40Entity(p.level(), p);
        g.shootFromRotation(p, p.getXRot(), p.getYRot(), 0f, 2.3f, ads ? 0.2f : 0.9f);
        p.level().addFreshEntity(g);
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), gi.gun.sound(), SoundSource.PLAYERS, 1.1f, gi.gun.soundPitch());
        p.getCooldowns().addCooldown(gi, gi.gun.delay);
        PacketDistributor.sendToPlayer(p, new net.indcomplex.defense.DefNet.Kick(gi.gun.kick * 0.55f, 0f));
        PacketDistributor.sendToPlayer(p, new ArsNet.Shot(gi.gun.ordinal(), gi.gun.kick, 0f, false));
        return true;
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post e) {
        for (ServerPlayer p : e.getServer().getPlayerList().getPlayers()) {
            Sam.tick(p);
            if (p.getMainHandItem().getItem() instanceof GunItem gi && gi.gun == GunType.MINIGUN) {
                int spin = Minigun.spin(p.getUUID());
                p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 6, spin > 0 ? 2 : 1, false, false, false));
            }
        }
        Minigun.tick(e.getServer());
    }
}
