/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.moonbase;

import net.indcomplex.core.CalmTeleport;
import net.indcomplex.core.Reg;
import net.indcomplex.space.OwnerKey;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Living there: low gravity, air, rescue instead of death, and the protection of base and station shells. */
public final class Life {
    private Life() {}

    public static final int AIR_MAX = 12000, NO_SUIT = 300;
    private static final String AIR = "indcMoonAir", BARE = "indcMoonBare";

    static void init() {
        NeoForge.EVENT_BUS.addListener(Life::tick);
        NeoForge.EVENT_BUS.addListener(Life::death);
        NeoForge.EVENT_BUS.addListener(Life::broken);
        NeoForge.EVENT_BUS.addListener(Life::placed);
        NeoForge.EVENT_BUS.addListener(Life::blast);
    }

    private static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.tickCount % 20 != 0) return;
        boolean moon = p.level().dimension() == Moonbase.MOON && Moonbase.on();
        gravity(p, moon);
        CompoundTag data = p.getPersistentData();
        if (!moon || p.isCreative() || p.isSpectator()) {
            if (data.contains(AIR)) { data.remove(AIR); data.remove(BARE); PacketDistributor.sendToPlayer(p, new BaseNet.Air(-1, true)); }
            return;
        }
        int air = data.contains(AIR) ? data.getInt(AIR) : AIR_MAX;
        int bare = data.contains(BARE) ? data.getInt(BARE) : NO_SUIT;
        boolean suit = suited(p);
        if (breathable(p.serverLevel(), p.blockPosition()) || p.getVehicle() instanceof Rover) {
            air = Math.min(AIR_MAX, air + AIR_MAX / 10);
            bare = NO_SUIT;
        } else if (suit) {
            boolean drew = p.tickCount / 20 % 3 != 0 || !net.indcomplex.progress.Effects.of(p.server, p.getUUID(), "l4");
            if (drew) air -= 20;
            bare = NO_SUIT;
            if (drew && (air == 2400 || air == 600)) p.sendSystemMessage(Component.literal("Air: " + air / 20 + " seconds left. Get inside a habitat."));
        } else {
            bare -= 20;
            if (bare == NO_SUIT - 20) p.sendSystemMessage(Component.literal("No pressure suit! " + NO_SUIT / 20 + " seconds."));
        }
        data.putInt(AIR, air);
        data.putInt(BARE, bare);
        PacketDistributor.sendToPlayer(p, new BaseNet.Air(suit ? air : bare, suit));
        if (air <= 0 || bare <= 0) rescue(p, "You blacked out. Your things are safe.");
    }

    public static boolean suited(ServerPlayer p) {
        return p.getItemBySlot(EquipmentSlot.HEAD).is(Moonbase.HELMET.get()) && p.getItemBySlot(EquipmentSlot.CHEST).is(Moonbase.TORSO.get())
                && p.getItemBySlot(EquipmentSlot.LEGS).is(Moonbase.LEGS.get()) && p.getItemBySlot(EquipmentSlot.FEET).is(Moonbase.BOOTS.get());
    }

    /** inside a finished pressurised module of a powered base */
    public static boolean breathable(ServerLevel lv, BlockPos pos) {
        if (lv.dimension() != Moonbase.MOON) return false;
        if (StationItem.inside(lv, pos) || lander(lv, pos) || net.indcomplex.space.science.Places.air(lv, pos)) return true;
        for (String key : Base.owners(lv.getServer())) {
            CompoundTag b = Base.record(lv.getServer(), key);
            if (Base.powered(b) && Tubes.inside(b, pos)) return true;
        }
        CompoundTag all = BaseData.get(lv.getServer()).bases();
        for (String key : all.getAllKeys()) {
            CompoundTag b = all.getCompound(key);
            if (!b.contains("y") || !Base.powered(b)) continue;
            for (Tag x : Base.list(b, "modules")) {
                CompoundTag m = (CompoundTag) x;
                ModulePlans.Type t = ModulePlans.type(m.getString("type"));
                if (t != null && t.air() && Base.done(m) && ModulePlans.air(t, Base.origin(b, t, m.getInt("n"))).isInside(pos)) return true;
            }
        }
        return false;
    }

    private static boolean lander(ServerLevel lv, BlockPos pos) {
        var block = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(Reg.id("lander_descent")).orElse(null);
        if (block == null) return false;
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-4, -3, -4), pos.offset(4, 2, 4))) if (lv.getBlockState(p).is(block)) return true;
        return false;
    }

    private static void gravity(ServerPlayer p, boolean moon) {
        set(p, Attributes.GRAVITY, moon, -0.83, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        set(p, Attributes.SAFE_FALL_DISTANCE, moon, 14.6, AttributeModifier.Operation.ADD_VALUE);
        set(p, Attributes.FALL_DAMAGE_MULTIPLIER, moon, -0.83, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }
    private static void set(ServerPlayer p, Holder<Attribute> a, boolean on, double v, AttributeModifier.Operation op) {
        AttributeInstance i = p.getAttribute(a);
        if (i == null) return;
        if (on && !i.hasModifier(Reg.id("moon_gravity"))) i.addTransientModifier(new AttributeModifier(Reg.id("moon_gravity"), v, op));
        else if (!on && i.hasModifier(Reg.id("moon_gravity"))) i.removeModifier(Reg.id("moon_gravity"));
    }

    private static void death(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.level().dimension() != Moonbase.MOON || !Moonbase.on()) return;
        if (e.getSource().is(DamageTypes.GENERIC_KILL)) return;
        e.setCanceled(true);
        p.setHealth(p.getMaxHealth());
        rescue(p, "Rescued. Your things are safe.");
    }

    /** to your own powered habitat, or home if there is none */
    public static void rescue(ServerPlayer p, String why) {
        p.getPersistentData().remove(AIR);
        p.getPersistentData().remove(BARE);
        p.clearFire();
        p.fallDistance = 0;
        p.stopRiding();
        p.sendSystemMessage(Component.literal(why));
        ServerLevel moon = p.server.getLevel(Moonbase.MOON);
        CompoundTag all = BaseData.get(p.server).bases();
        if (moon != null) for (String key : all.getAllKeys()) {
            CompoundTag b = all.getCompound(key);
            if (!OwnerKey.isMember(key, p.getUUID()) || !b.contains("y") || !Base.powered(b)) continue;
            for (Tag x : Base.list(b, "modules")) {
                CompoundTag m = (CompoundTag) x;
                if (!m.getString("type").equals("hab") || !Base.done(m)) continue;
                BlockPos o = Base.origin(b, ModulePlans.type("hab"), m.getInt("n"));
                moon.getChunk(o);
                BlockPos at = net.indcomplex.space.crew.Places.near(moon, o.above());
                if (at == null) at = o.above();
                CalmTeleport.teleport(p, moon, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
                return;
            }
        }
        home(p);
    }
    static void home(ServerPlayer p) {
        MinecraftServer s = p.server;
        p.stopRiding();
        ServerLevel over = s.overworld();
        BlockPos at = null, bed = p.getRespawnDimension() == over.dimension() ? p.getRespawnPosition() : null;
        // only a bed that is still there (or a set spawn point) with a free spot by it
        if (bed != null) {
            over.getChunk(bed);
            if (p.isRespawnForced() || over.getBlockState(bed).getBlock() instanceof net.minecraft.world.level.block.BedBlock)
                at = net.indcomplex.space.crew.Places.near(over, bed);
        }
        if (at == null) {
            BlockPos spawn = over.getSharedSpawnPos();
            over.getChunk(spawn);
            at = net.indcomplex.space.crew.Places.near(over, spawn);
            if (at == null) at = over.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spawn);
        }
        CalmTeleport.teleport(p, over, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
    }

    // ------------------------------------------------------------------ protection
    private static boolean shell(BlockState s) {
        return s.is(Moonbase.HULL.get()) || s.is(Moonbase.WINDOW.get()) || s.is(Moonbase.LAMP.get()) || s.is(Moonbase.SOLAR.get())
                || s.is(Moonbase.PAD.get()) || s.is(Moonbase.AIRLOCK.get()) || s.is(Moonbase.ROBOT.get())
                || s.is(Moonbase.STATION_CORE.get()) || s.is(Moonbase.SHELL.get()) || s.is(Moonbase.FRAME.get());
    }
    /** a base on the moon belongs to its members, 64 blocks around the site */
    private static boolean foreign(ServerPlayer p, BlockPos pos) {
        if (p.level().dimension() != Moonbase.MOON || p.hasPermissions(2)) return false;
        String owner = Base.ownerNear(p.server, pos);
        if (owner.isEmpty() || OwnerKey.isMember(owner, p.getUUID())) return false;
        BlockPos at = Base.site(BaseData.get(p.server).base(owner));
        return Math.abs(at.getX() - pos.getX()) <= 64 && Math.abs(at.getZ() - pos.getZ()) <= 64;
    }
    private static void broken(BlockEvent.BreakEvent e) {
        if (!(e.getPlayer() instanceof ServerPlayer p)) return;
        // shells have no item, so nobody breaks one in survival (a station is packed up at its core)
        if (shell(e.getState()) && !p.isCreative()) e.setCanceled(true);
        else if (foreign(p, e.getPos())) e.setCanceled(true);
    }
    private static void placed(BlockEvent.EntityPlaceEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && foreign(p, e.getPos())) e.setCanceled(true);
    }
    private static void blast(ExplosionEvent.Detonate e) {
        e.getAffectedBlocks().removeIf(pos -> shell(e.getLevel().getBlockState(pos)) || e.getLevel().getBlockState(pos).is(Moonbase.CONSOLE.get()));
    }
}
