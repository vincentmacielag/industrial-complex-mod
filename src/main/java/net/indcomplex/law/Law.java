/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.law;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.security.Wanted;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class Law {
    private Law() {}
    public static final String POLICE_TAG = "indc_police";
    /** Every live police entity (cars, vans, helicopters, officers) in loaded levels. */
    public static final Set<Entity> UNITS = ConcurrentHashMap.newKeySet();
    static final Map<UUID, Long> SEEN = new ConcurrentHashMap<>();

    public static void init(IEventBus modBus) {
        ModLoadingContext.get().getActiveContainer().registerConfig(ModConfig.Type.COMMON, LawConfig.SPEC, "indcomplex-law.toml");
        modBus.addListener(LawConfig::onLoad);
        LawSounds.init();
        LawEntities.OFFICER.getId();
        LawItems.init();
        LawBlocks.init();
        modBus.addListener((EntityAttributeCreationEvent e) -> e.put(LawEntities.OFFICER.get(), PoliceOfficer.attributes().build()));
        modBus.addListener(LawNet::register);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> { PoliceDirector.tick(e.getServer()); Arrest.tick(e.getServer()); Stations.tick(e.getServer()); });
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> LawCommands.register(e.getDispatcher()));
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> PoliceDirector.cleanup(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> PoliceDirector.shutdown(e.getServer()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) Arrest.onLogin(p); });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) Arrest.onRespawn(p); });
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) Arrest.onDeath(p); });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.ExplosionEvent.Detonate e) -> Arrest.onExplosion(e));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> Stations.reset());
        Hooks.settlementBuilt.add(Stations::onSettlement);
        net.indcomplex.core.Shops.price(Reg.MODID + ":lockpick", 220, net.indcomplex.core.Shops.GEAR);
    }

    public static boolean isPolice(Entity e) { return e != null && e.getTags().contains(POLICE_TAG); }
    public static boolean policeSees(ServerPlayer p) {
        Long t = SEEN.get(p.getUUID());
        return t != null && p.level().getGameTime() - t < 100;
    }

    // ------------------------------------------------------------------ taser + damage
    public static boolean isTased(Player p) { return p.getPersistentData().getLong("indc_tased") > p.level().getGameTime(); }
    public static long tasedFor(Player p) { return Math.max(0, p.getPersistentData().getLong("indc_tased") - p.level().getGameTime()); }
    public static void tase(ServerPlayer p, Entity by) {
        long gt = p.level().getGameTime();
        if (gt < p.getPersistentData().getLong("indc_tase_free")) return;
        p.getPersistentData().putLong("indc_tased", gt + 60);
        p.getPersistentData().putLong("indc_tase_free", gt + 60 + 80);
        p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 3, false, false));
        p.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 60, 3, false, false));
        p.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 40, 0, false, false));
        if (p.getVehicle() != null) p.stopRiding();
        ServerLevel l = p.serverLevel();
        l.playSound(null, p.blockPosition(), LawSounds.TASER.get(), SoundSource.HOSTILE, 1.0f, 1.0f);
        l.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.getX(), p.getY() + 1.0, p.getZ(), 24, 0.35, 0.8, 0.35, 0.3);
        p.displayClientMessage(Component.literal("TASED").withStyle(net.minecraft.ChatFormatting.YELLOW, net.minecraft.ChatFormatting.BOLD), true);
    }
    /** Police damage to a player. Never kills below 5 stars (or when lethal is off): it arrests instead. */
    public static void hit(ServerPlayer p, Entity by, float amount, boolean lethal) {
        if (Arrest.isJailed(p) || p.isCreative() || p.isSpectator() || !p.isAlive()) return;
        boolean canKill = lethal && Wanted.level(p) >= 5;
        if (!canKill && p.getHealth() - amount <= 2.5f) { Arrest.bust(p, by); return; }
        var src = by instanceof LivingEntity le ? p.level().damageSources().mobAttack(le) : p.level().damageSources().generic();
        p.hurt(src, amount);
    }

    // ------------------------------------------------------------------ geometry helpers
    public static boolean hasLos(Entity from, Vec3 fromEye, Entity to) {
        Vec3 t = to.getEyePosition();
        return from.level().clip(new ClipContext(fromEye, t, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, from)).getType() == HitResult.Type.MISS;
    }
    /** y of the first solid block at or below start (loaded chunks only); Integer.MIN_VALUE when unloaded / void. */
    public static int groundY(ServerLevel l, int x, int z, int startY) {
        if (!net.indcomplex.core.ChunkGate.hasChunk(l, x >> 4, z >> 4)) return Integer.MIN_VALUE;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, startY, z);
        for (int y = startY; y > l.getMinBuildHeight(); y--) {
            m.setY(y);
            BlockState s = l.getBlockState(m);
            if (!s.getCollisionShape(l, m).isEmpty() || !s.getFluidState().isEmpty()) return y;
        }
        return Integer.MIN_VALUE;
    }
    public static boolean isRoad(BlockState s) {
        var b = s.getBlock();
        return b == Blocks.GRAVEL || b == Blocks.COBBLESTONE || b == Blocks.POLISHED_ANDESITE || b == Blocks.STONE_BRICKS || b == Blocks.MOSSY_COBBLESTONE
                || b == Blocks.COARSE_DIRT || b == Blocks.DIRT_PATH || b == Blocks.SPRUCE_PLANKS || b == Blocks.COBBLESTONE_SLAB || b == Blocks.STONE_BRICK_SLAB
                || b == Blocks.SPRUCE_SLAB || b == Blocks.SMOOTH_SANDSTONE || b == Blocks.CUT_SANDSTONE || b == Blocks.BLACK_CONCRETE || b == Blocks.GRAY_CONCRETE
                || b == Blocks.LIGHT_GRAY_CONCRETE || b == Blocks.STONE || b == Blocks.ANDESITE;
    }
}
