/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.armor;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.indcomplex.IndComplex;
import net.indcomplex.core.DamageTypes;
import net.indcomplex.core.Dmg;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.defense.DefConfig;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import com.mojang.serialization.Codec;
import net.indcomplex.core.ModSounds;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Parts;
import net.indcomplex.material.Materials;
import net.indcomplex.material.Metal;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import java.util.function.Supplier;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class SuitAbilities {
    private SuitAbilities() {}

    // ---- tuning (a full Power Cell = Armor.MAX_ENERGY = 12000 units)
    public static final int JUMP_COST_MIN = 150, JUMP_COST_MAX = 600, JUMP_CD = 30, JUMP_FULL_TICKS = 24;
    public static final double JUMP_VY_MIN = 0.5, JUMP_VY_MAX = 1.5;   // 1.5 blocks/tick launch is about 12 blocks of height
    public static final int DOUBLE_COST = 200, DOUBLE_CD = 10;
    public static final int HOVER_COST = 8;                            // per tick while holding
    public static final int SLAM_COST = 250, SLAM_CD = 60;
    public static final int MISSILE_COST = 700, MISSILE_CD = 160;
    public static final int BLASTER_COST = 150, BLASTER_CD = 24;
    public static final int SPRINT_DRAIN_PER_SEC = 6;
    private static final double SPRINT_BONUS = 0.75, EXTRA_STEP = 1.4;   // base step 0.6 + exo 0.6 + 1.4 = 2.6 (clears 2 blocks)
    private static final float MISSILE_POWER = 2.0f, BLASTER_DAMAGE = 14f;
    private static final ResourceLocation M_SPRINT = Reg.id("exo_sprint"), M_STEP2 = Reg.id("exo_step2");

    public static final int MG_SPIN_TICKS = 15, MG_COST = 6;
    public static final float MG_DAMAGE = 4.0f;
    public static final int GL_COST = 100, GL_CD = 20;
    private static final float GRENADE_POWER = 2.4f;
    public static final int MOD_MINIGUN = 1, MOD_LAUNCHER = 2;
    public static final String[] WEAPONS = {"Arm Blaster", "Missile Salvo", "Arm Minigun", "Grenade Launcher"};

    public enum Act { JUMP, DOUBLE, HOVER, MISSILES, BLASTER, TOGGLE, FIRE, CYCLE }

    // ---- attachments (installed on the exo chestplate by right-clicking the module item while wearing it)
    public static DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> MODS;
    public static DeferredItem<Item> EXO_MINIGUN, EXO_LAUNCHER;
    public static final Supplier<Item> GRENADE_40MM = () -> net.indcomplex.defense.DefItems.ITEMS.get("grenade_40mm").get();   // one 40 mm grenade for the hand launcher and the suit
    public static int mods(ItemStack chest) { return MODS == null ? 0 : chest.getOrDefault(MODS.get(), 0); }
    public static boolean hasMod(ServerPlayer p, int bit) { return (mods(Armor.chest(p)) & bit) != 0; }

    public static final class SuitModItem extends Item {
        private final int bit;
        SuitModItem(Properties pr, int bit) { super(pr.stacksTo(1)); this.bit = bit; }
        @Override public net.minecraft.world.InteractionResultHolder<ItemStack> use(Level lv, net.minecraft.world.entity.player.Player pl, net.minecraft.world.InteractionHand h) {
            ItemStack me = pl.getItemInHand(h);
            ItemStack chest = Armor.chest(pl);
            if (Armor.tierOf(chest) != ArmorTier.EXO) {
                if (!lv.isClientSide) pl.displayClientMessage(Component.literal("Wear the exo chestplate (power armor), then right-click to install."), true);
                return net.minecraft.world.InteractionResultHolder.fail(me);
            }
            if (!lv.isClientSide) {
                if ((mods(chest) & bit) != 0) { pl.displayClientMessage(Component.literal("Already installed."), true); return net.minecraft.world.InteractionResultHolder.fail(me); }
                chest.set(MODS.get(), mods(chest) | bit);
                if (!pl.getAbilities().instabuild) me.shrink(1);
                lv.playSound(null, pl.blockPosition(), SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.8f, 1.4f);
                pl.displayClientMessage(Component.literal((bit == MOD_MINIGUN ? "Arm minigun" : "Grenade launcher") + " installed on the exo chestplate. Cycle weapons with the suit weapon key."), true);
            }
            return net.minecraft.world.InteractionResultHolder.sidedSuccess(me, lv.isClientSide);
        }
    }

    private static void regItems() {
        MODS = Reg.COMPONENTS.registerComponentType("suit_mods", b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));
        EXO_MINIGUN = Reg.item("exo_minigun", pr -> new SuitModItem(pr, MOD_MINIGUN), Reg.Tab.GEAR);
        EXO_LAUNCHER = Reg.item("exo_grenade_launcher", pr -> new SuitModItem(pr, MOD_LAUNCHER), Reg.Tab.GEAR);
        Supplier<Item> iplate = () -> Materials.PLATE.get(Metal.INCONEL).get();
        Supplier<Item> splate = () -> Materials.PLATE.get(Metal.STEEL).get();
        Supplier<Item> gear = () -> Parts.get("gear").get();
        // makeable on the assembly bench; the price comes from the job (inputs + machining), so it sells like every other machined part
        Jobs.register(new Job("exo_minigun", () -> EXO_MINIGUN.get(), 1, MachineType.Kind.ASSEMBLY, 2, List.of(Job.in(iplate, 8), Job.in(gear, 6), Job.in(Parts.BATTERY_PACK, 1),
                Job.in(Parts.CIRCUIT_BOARD, 1), Job.in(Parts.SPRING_KIT, 2), Job.in(Parts.WIRING_HARNESS, 1)), 60 * 20, null, false));
        Jobs.register(new Job("exo_grenade_launcher", () -> EXO_LAUNCHER.get(), 1, MachineType.Kind.ASSEMBLY, 2, List.of(Job.in(iplate, 6), Job.in(gear, 2), Job.in(Parts.SPRING_KIT, 2),
                Job.in(Parts.CIRCUIT_BOARD, 1), Job.in(Parts.WIRING_HARNESS, 1)), 45 * 20, null, false));
    }

    // ---- per-player state
    static final class St {
        boolean on = true, dblUsed, slamming, autoSlam, trackJump, wasActive;
        long jumpCd, dblCd, slamCd, missCd, blastCd, lastHover, lastSync;
        int airTicks, sel, spin;
        long mgHeld, glCd;
        double peakY, slamPeak, jumpStartY, jumpMaxY;
        String trackTag = "";
    }
    private static final Map<UUID, St> STATE = new ConcurrentHashMap<>();
    private static St st(ServerPlayer p) { return STATE.computeIfAbsent(p.getUUID(), k -> new St()); }

    public static boolean active(ServerPlayer p) { return ArmorEvents.fullPowerSet(p) && st(p).on; }

    // ================================================================ registration
    public static void init(IEventBus modBus) {
        regItems();
        modBus.addListener(SuitAbilities::registerPayloads);
        NeoForge.EVENT_BUS.addListener(SuitAbilities::playerTick);
        NeoForge.EVENT_BUS.addListener(SuitAbilities::serverTick);
        NeoForge.EVENT_BUS.addListener(SuitAbilities::commands);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> { STATE.clear(); MISSILES.clear(); });
    }

    // ---- packets
    public record SuitInput(int act, int arg) implements CustomPacketPayload {
        public static final Type<SuitInput> TYPE = new Type<>(Reg.id("suit_input"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SuitInput> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, SuitInput::act, ByteBufCodecs.VAR_INT, SuitInput::arg, SuitInput::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** Server to client: flags (1 = set+power, 2 = abilities on, 4 = double jump used, bits 3-4 = selected weapon) and cooldown end times in game ticks. */
    public record SuitSync(int flags, long jump, long dbl, long slam, long missile, long blaster, long grenade) implements CustomPacketPayload {
        public static final Type<SuitSync> TYPE = new Type<>(Reg.id("suit_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SuitSync> CODEC = StreamCodec.of(
                (b, p) -> { b.writeVarInt(p.flags); b.writeVarLong(p.jump); b.writeVarLong(p.dbl); b.writeVarLong(p.slam); b.writeVarLong(p.missile); b.writeVarLong(p.blaster); b.writeVarLong(p.grenade); },
                b -> new SuitSync(b.readVarInt(), b.readVarLong(), b.readVarLong(), b.readVarLong(), b.readVarLong(), b.readVarLong(), b.readVarLong()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    private static void registerPayloads(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1").optional();
        r.playToServer(SuitInput.TYPE, SuitInput.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> input(sp, p.act(), p.arg()));
        });
        r.playToClient(SuitSync.TYPE, SuitSync.CODEC, (p, ctx) -> ctx.enqueueWork(() -> SuitClientState.apply(p)));
    }

    static void input(ServerPlayer p, int act, int arg) {
        if (act < 0 || act >= Act.values().length) return;
        switch (Act.values()[act]) {
            case TOGGLE -> toggle(p);
            case JUMP -> jump(p, arg);
            case DOUBLE -> doubleJump(p);
            case HOVER -> hover(p);
            case MISSILES -> missiles(p);
            case BLASTER -> blaster(p);
            case FIRE -> { quiet = arg == 0; try { fire(p); } finally { quiet = false; } }
            case CYCLE -> cycle(p);
        }
    }

    // ================================================================ helpers
    private static boolean quiet;   // true while handling held-key repeats, so action-bar messages don't spam
    private static boolean ready(ServerPlayer p, boolean msg) {
        msg &= !quiet;
        if (!ArmorEvents.fullPowerSet(p)) {
            if (msg && Armor.tierOf(Armor.chest(p)) == ArmorTier.EXO)
                p.displayClientMessage(Component.literal(ArmorEvents.exoPieces(p) < 4 ? "Power armor abilities need the full exo set (helmet, chestplate, leggings, boots)." : "Suit power is out."), true);
            return false;
        }
        if (!st(p).on) { if (msg) p.displayClientMessage(Component.literal("Suit abilities are switched off."), true); return false; }
        return true;
    }
    private static boolean spend(ServerPlayer p, int cost, boolean msg) {
        msg &= !quiet;
        ItemStack c = Armor.chest(p);
        int e = Armor.energy(c);
        if (e < cost) { if (msg) p.displayClientMessage(Component.literal("Not enough suit power (" + cost + " needed)."), true); return false; }
        Armor.setEnergy(c, e - cost);
        return true;
    }
    private static long now(ServerPlayer p) { return p.level().getGameTime(); }
    private static boolean cool(ServerPlayer p, long readyAt, boolean msg) {
        msg &= !quiet;
        if (now(p) >= readyAt) return true;
        if (msg) p.displayClientMessage(Component.literal("Recharging... " + String.format("%.1f", (readyAt - now(p)) / 20.0) + " s"), true);
        return false;
    }
    private static boolean grounded(ServerPlayer p, St s) { return p.onGround() || s.airTicks <= 3; }

    public static void refill(ServerPlayer p) {
        Armor.setEnergy(Armor.chest(p), Armor.MAX_ENERGY);
        St s = st(p); s.jumpCd = s.dblCd = s.slamCd = s.missCd = s.blastCd = 0; s.dblUsed = false;
        sync(p, true);
    }

    // ================================================================ abilities
    static void toggle(ServerPlayer p) {
        if (Armor.tierOf(Armor.chest(p)) != ArmorTier.EXO) return;
        St s = st(p);
        s.on = !s.on;
        p.level().playSound(null, p.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.6f, s.on ? 1.8f : 1.1f);
        p.displayClientMessage(Component.literal(s.on ? "Suit abilities ON" : "Suit abilities OFF"), true);
        sync(p, true);
    }

    /** Charged super jump. arg = ticks the jump key was held (0..24). */
    static void jump(ServerPlayer p, int arg) {
        if (!ready(p, true)) return;
        St s = st(p);
        if (!grounded(p, s) || p.isInWater() || p.isPassenger() || !cool(p, s.jumpCd, true)) return;
        double f = Mth.clamp(arg / (double) JUMP_FULL_TICKS, 0, 1);
        int cost = (int) Math.round(JUMP_COST_MIN + (JUMP_COST_MAX - JUMP_COST_MIN) * f);
        if (!spend(p, cost, true)) return;
        s.jumpCd = now(p) + JUMP_CD;
        double vy = JUMP_VY_MIN + (JUMP_VY_MAX - JUMP_VY_MIN) * f;
        Vec3 dm = p.getDeltaMovement(), look = p.getLookAngle();
        double fwd = p.isSprinting() ? 0.15 + 0.45 * f : 0;
        Vec3 lh = new Vec3(look.x, 0, look.z);
        if (lh.lengthSqr() > 1e-4) lh = lh.normalize();
        p.setDeltaMovement(dm.x + lh.x * fwd, vy, dm.z + lh.z * fwd);
        p.hurtMarked = true; p.fallDistance = 0; s.airTicks = 4; s.dblUsed = false;
        s.trackJump = true; s.trackTag = "super jump charge=" + arg + " vy=" + String.format("%.2f", vy) + " cost=" + cost; s.jumpStartY = p.getY(); s.jumpMaxY = p.getY();
        if (p.level() instanceof ServerLevel sl) {
            var below = sl.getBlockState(p.blockPosition().below());
            if (below.isAir()) below = sl.getBlockState(p.blockPosition());
            sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, below), p.getX(), p.getY() + 0.1, p.getZ(), 30 + (int) (40 * f), 0.6, 0.1, 0.6, 0.2);
            sl.sendParticles(ParticleTypes.POOF, p.getX(), p.getY() + 0.1, p.getZ(), 12, 0.5, 0.05, 0.5, 0.05);
            sl.playSound(null, p.blockPosition(), SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 1.0f, 0.7f + 0.3f * (float) f);
            sl.playSound(null, p.blockPosition(), SoundEvents.IRON_GOLEM_STEP, SoundSource.PLAYERS, 1.0f, 0.6f);
        }
        sync(p, true);
    }

    /** Mid-air thruster burst, once per air time. */
    static void doubleJump(ServerPlayer p) {
        if (!ready(p, false)) return;
        St s = st(p);
        if (p.onGround() || s.airTicks < 3 || s.dblUsed || p.isInWater() || p.isPassenger() || p.getAbilities().flying || !cool(p, s.dblCd, false)) return;
        if (!spend(p, DOUBLE_COST, true)) return;
        s.dblUsed = true; s.dblCd = now(p) + DOUBLE_CD;
        Vec3 dm = p.getDeltaMovement(), look = p.getLookAngle();
        Vec3 lh = new Vec3(look.x, 0, look.z);
        if (lh.lengthSqr() > 1e-4) lh = lh.normalize();
        double fwd = p.isSprinting() || p.zza > 0 ? 0.4 : 0;
        p.setDeltaMovement(dm.x + lh.x * fwd, 0.85, dm.z + lh.z * fwd);
        p.hurtMarked = true; p.fallDistance = 0;
        s.trackJump = true; s.trackTag = "thruster jump"; s.jumpStartY = p.getY(); s.jumpMaxY = p.getY();
        thrusterFx(p, 24);
        p.level().playSound(null, p.blockPosition(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1.0f, 0.7f);
        sync(p, true);
    }
    private static void thrusterFx(ServerPlayer p, int n) {
        if (p.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.FLAME, p.getX(), p.getY() + 0.1, p.getZ(), n, 0.25, 0.05, 0.25, 0.04);
            sl.sendParticles(ParticleTypes.LARGE_SMOKE, p.getX(), p.getY() + 0.1, p.getZ(), n / 3, 0.25, 0.05, 0.25, 0.02);
        }
    }

    /** Jetpack hover while the jump key is held in mid-air after the thruster burst. Drains fast. */
    static void hover(ServerPlayer p) {
        if (!ready(p, false)) return;
        St s = st(p);
        if (p.onGround() || !s.dblUsed || p.isInWater() || p.isPassenger() || s.lastHover == now(p)) return;
        s.lastHover = now(p);
        if (!spend(p, HOVER_COST, false)) return;
        Vec3 dm = p.getDeltaMovement();
        p.setDeltaMovement(dm.x, Math.min(0.32, dm.y + 0.17), dm.z);
        p.hurtMarked = true; p.fallDistance = 0;
        if (p.tickCount % 10 == 0) IndComplex.LOG.info("SUIT hover y={} vy={}", String.format("%.2f", p.getY()), String.format("%.2f", p.getDeltaMovement().y));
        if (p.tickCount % 2 == 0) thrusterFx(p, 6);
        if (p.tickCount % 6 == 0) p.level().playSound(null, p.blockPosition(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.35f, 1.4f);
    }

    // ---- ground pound
    private static boolean gapBelow(ServerPlayer p, double d) {
        Vec3 a = p.position(), b = a.add(0, -d, 0);
        return p.level().clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS;
    }
    private static void startSlam(ServerPlayer p, St s) {
        if (!spend(p, SLAM_COST, true)) return;
        s.slamming = true; s.autoSlam = false;
        s.slamPeak = Math.max(s.peakY, p.getY());
        p.level().playSound(null, p.blockPosition(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1.0f, 0.5f);
        sync(p, true);
    }
    /** Called when the suit lands. Returns true when it was a ground pound (so the normal stomp is skipped). */
    public static boolean onLand(LivingEntity e, float dist) {
        if (!(e instanceof ServerPlayer p)) return false;
        St s = STATE.get(p.getUUID());
        if (s == null || !s.slamming) return false;
        slam(p, s, Math.max(dist, s.slamPeak - p.getY()));
        return true;
    }
    private static void slam(ServerPlayer p, St s, double height) {
        s.slamming = false; s.autoSlam = false; s.slamCd = now(p) + SLAM_CD; s.dblUsed = false; s.trackJump = false;
        if (!(p.level() instanceof ServerLevel sl)) return;
        double power = Mth.clamp((height - 2.0) / 18.0, 0, 1);
        float dmg = (float) (6 + 26 * power);
        double r = 3.5 + 4.5 * power;
        Vec3 c = p.position();
        int hit = 0;
        DamageSource src = sl.damageSources().playerAttack(p);
        for (LivingEntity t : sl.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(r, 2.5, r), x -> x != p && x.isAlive() && !(x instanceof ArmorStand) && x.getVehicle() != p)) {
            Vec3 d = t.position().subtract(c);
            double dist = Math.sqrt(d.x * d.x + d.z * d.z);
            if (dist > r) continue;
            float k = (float) (1 - 0.6 * dist / r);
            t.invulnerableTime = 0;
            t.hurt(src, dmg * k);
            t.knockback(0.8 + 2.2 * power * k, -d.x, -d.z);
            t.push(0, 0.25 + 0.45 * power, 0); t.hurtMarked = true;
            hit++;
        }
        var below = sl.getBlockState(p.blockPosition().below());
        if (below.isAir()) below = sl.getBlockState(p.blockPosition());
        sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, below), c.x, c.y + 0.1, c.z, 60 + (int) (120 * power), r * 0.35, 0.1, r * 0.35, 0.3);
        for (int ring = 1; ring <= 3; ring++)
            for (int i = 0; i < 28; i++) {
                double a = i * Math.PI * 2 / 28;
                sl.sendParticles(ParticleTypes.CLOUD, c.x + Math.cos(a) * ring * r / 4, c.y + 0.15, c.z + Math.sin(a) * ring * r / 4, 0, Math.cos(a), 0.05, Math.sin(a), 0.35 + 0.15 * ring);
            }
        sl.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y + 0.2, c.z, 1 + (int) (3 * power), r * 0.3, 0.05, r * 0.3, 0);
        sl.sendParticles(ParticleTypes.POOF, c.x, c.y + 0.15, c.z, 30, r * 0.4, 0.05, r * 0.4, 0.08);
        sl.playSound(null, p.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 1.2f, 0.45f);
        sl.playSound(null, p.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.9f, 1.0f);
        sl.playSound(null, p.blockPosition(), SoundEvents.IRON_GOLEM_DAMAGE, SoundSource.PLAYERS, 1.0f, 0.5f);
        IndComplex.LOG.info("SUIT slam height={} power={} dmg={} radius={} hit={}", String.format("%.1f", height), String.format("%.2f", power), String.format("%.1f", dmg), String.format("%.1f", r), hit);
        sync(p, true);
    }

    // ---- shoulder missiles
    private static final class Msl {
        ServerLevel lv; UUID owner; UUID target; Vec3 pos = Vec3.ZERO, vel = Vec3.ZERO; int delay, age, side; boolean live, arc;
    }
    private static final List<Msl> MISSILES = new ArrayList<>();
    private static final Random RND = new Random();

    static void missiles(ServerPlayer p) {
        if (!ready(p, true)) return;
        St s = st(p);
        if (!cool(p, s.missCd, true) || !(p.level() instanceof ServerLevel sl)) return;
        if (!spend(p, MISSILE_COST, true)) return;
        s.missCd = now(p) + MISSILE_CD;
        UUID tgt = pickTarget(p, sl);
        for (int i = 0; i < 4; i++) {
            Msl m = new Msl();
            m.lv = sl; m.owner = p.getUUID(); m.target = tgt; m.delay = i * 3; m.side = i % 2 == 0 ? 1 : -1;
            MISSILES.add(m);
        }
        p.displayClientMessage(Component.literal(tgt != null ? "Missile salvo: locked on" : "Missile salvo away"), true);
        sync(p, true);
    }
    /** Living target nearest to the crosshair (within about 14 degrees, 48 blocks, line of sight). */
    private static UUID pickTarget(ServerPlayer p, ServerLevel sl) {
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        Entity best = null; double bestDot = Math.cos(Math.toRadians(14));
        for (LivingEntity t : sl.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(48), x -> x != p && x.isAlive() && !x.isSpectator() && !(x instanceof ArmorStand) && x.getVehicle() != p)) {
            Vec3 to = t.position().add(0, t.getBbHeight() * 0.5, 0).subtract(eye);
            double len = to.length();
            if (len < 3 || len > 48) continue;
            double dot = to.normalize().dot(look);
            if (dot < bestDot) continue;
            if (sl.clip(new ClipContext(eye, eye.add(to), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS) continue;
            bestDot = dot; best = t;
        }
        return best == null ? null : best.getUUID();
    }
    private static void serverTick(ServerTickEvent.Post ev) {
        if (MISSILES.isEmpty()) return;
        for (Iterator<Msl> it = MISSILES.iterator(); it.hasNext(); ) {
            Msl m = it.next();
            try { if (!tickMissile(m)) it.remove(); }
            catch (RuntimeException ex) { IndComplex.LOG.warn("suit missile failed: {}", ex.toString()); it.remove(); }
        }
    }
    /** false when this missile is finished. */
    private static boolean tickMissile(Msl m) {
        ServerLevel lv = m.lv;
        ServerPlayer owner = lv.getServer().getPlayerList().getPlayer(m.owner);
        if (owner == null || !owner.isAlive() || owner.level() != lv) return false;
        if (!m.live) {
            if (m.delay-- > 0) return true;
            Vec3 eye = owner.getEyePosition(), look = owner.getLookAngle();
            Vec3 right = look.cross(new Vec3(0, 1, 0));
            right = right.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : right.normalize();
            m.pos = eye.add(look.scale(0.9)).add(right.scale(0.55 * m.side)).add(0, 0.12, 0);
            Vec3 dir = look.add((RND.nextDouble() - 0.5) * 0.10, (RND.nextDouble() - 0.5) * 0.06 + 0.04, (RND.nextDouble() - 0.5) * 0.10).normalize();
            m.vel = m.arc ? look.scale(1.5).add(0, 0.12, 0) : dir.scale(1.7); m.live = true;
            lv.playSound(null, m.pos.x, m.pos.y, m.pos.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 1.2f, 0.85f + 0.1f * RND.nextFloat());
            lv.sendParticles(ParticleTypes.POOF, m.pos.x, m.pos.y, m.pos.z, 5, 0.1, 0.1, 0.1, 0.02);
            return true;
        }
        m.age++;
        Vec3 old = m.pos;
        if (m.arc) m.vel = m.vel.add(0, -0.045, 0);
        if (!m.arc && m.target != null && m.age > 4) {
            Entity t = lv.getEntity(m.target);
            if (t instanceof LivingEntity le && le.isAlive()) {
                Vec3 want = le.position().add(0, le.getBbHeight() * 0.5, 0).subtract(old).normalize();
                m.vel = m.vel.normalize().scale(0.80).add(want.scale(0.20)).normalize().scale(1.7);
            }
        }
        Vec3 next = old.add(m.vel);
        BlockHitResult hit = lv.clip(new ClipContext(old, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
        Vec3 end = hit.getType() == HitResult.Type.MISS ? next : hit.getLocation();
        for (Entity e : lv.getEntities((Entity) owner, new AABB(old, end).inflate(0.45), x -> x.isAlive() && x.isPickable() && !x.isSpectator() && !x.getUUID().equals(m.owner) && x != owner.getVehicle())) {
            detonate(m, e.position().add(0, e.getBbHeight() / 2, 0), owner);
            return false;
        }
        if (hit.getType() != HitResult.Type.MISS) { detonate(m, Dmg.off(hit, 0.4), owner); return false; }
        if (m.age > (m.arc ? 70 : 90) || next.y < lv.getMinBuildHeight()) { detonate(m, next, owner); return false; }
        m.pos = next;
        Vec3 d = m.vel.normalize();
        if (!m.arc) lv.sendParticles(ParticleTypes.FLAME, old.x - d.x * 0.5, old.y - d.y * 0.5, old.z - d.z * 0.5, 2, 0.04, 0.04, 0.04, 0.01);
        lv.sendParticles(ParticleTypes.SMOKE, old.x - d.x * 1.0, old.y - d.y * 1.0, old.z - d.z * 1.0, 2, 0.05, 0.05, 0.05, 0.005);
        return true;
    }
    private static void detonate(Msl m, Vec3 at, ServerPlayer owner) {
        ServerLevel lv = m.lv;
        boolean blocks = DefConfig.MISSILE_BLOCK_DAMAGE.get() && !Hooks.protectedArea.is(lv, BlockPos.containing(at));   // same block rule as the RPG rocket
        ExplosionDamageCalculator inner = Dmg.calc((Entity) null, (Entity) owner);
        ExplosionDamageCalculator calc = new ExplosionDamageCalculator() {
            @Override public boolean shouldDamageEntity(Explosion ex, Entity e) { return e != owner && inner.shouldDamageEntity(ex, e); }
            @Override public float getEntityDamageAmount(Explosion ex, Entity e) { return inner.getEntityDamageAmount(ex, e); }
        };
        lv.explode(owner, null, calc, at.x, at.y, at.z, m.arc ? GRENADE_POWER : MISSILE_POWER, false, blocks ? Level.ExplosionInteraction.BLOCK : Level.ExplosionInteraction.NONE);
        lv.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        lv.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 0.3, at.z, 8, 0.5, 0.4, 0.5, 0.03);
        IndComplex.LOG.info("SUIT missile detonated at {} {} {} age={} blocks={}", String.format("%.1f", at.x), String.format("%.1f", at.y), String.format("%.1f", at.z), m.age, blocks);
    }

    // ---- weapon select / fire / minigun / grenade launcher
    static boolean available(ServerPlayer p, int w) { return w < 2 || hasMod(p, w == 2 ? MOD_MINIGUN : MOD_LAUNCHER); }
    static void cycle(ServerPlayer p) {
        if (Armor.tierOf(Armor.chest(p)) != ArmorTier.EXO) return;
        St s = st(p);
        int n = s.sel;
        for (int i = 0; i < 4; i++) { n = (n + 1) % 4; if (available(p, n)) break; }
        s.sel = n; s.spin = 0;
        p.level().playSound(null, p.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.6f, 1.5f);
        p.displayClientMessage(Component.literal("Suit weapon: " + WEAPONS[n]), true);
        sync(p, true);
    }
    /** Fire the selected suit weapon (the client repeats this every tick while the fire key is held). */
    static void fire(ServerPlayer p) {
        if (net.indcomplex.moon2.Guards.refuse(p)) return;
        St s = st(p);
        if (!available(p, s.sel)) s.sel = 0;
        switch (s.sel) {
            case 0 -> blaster(p);
            case 1 -> missiles(p);
            case 2 -> minigun(p);
            default -> grenade(p);
        }
    }
    static void minigun(ServerPlayer p) {
        if (!hasMod(p, MOD_MINIGUN) || !ready(p, true) || !(p.level() instanceof ServerLevel sl)) return;
        St s = st(p);
        s.mgHeld = now(p);
        if (s.spin < MG_SPIN_TICKS) {
            s.spin++;
            if (s.spin % 4 == 1) sl.playSound(null, p.blockPosition(), SoundEvents.PISTON_CONTRACT, SoundSource.PLAYERS, 0.5f, 0.6f + 0.9f * s.spin / MG_SPIN_TICKS);
            return;
        }
        if (!spend(p, MG_COST, true)) return;
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        right = right.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 dir = look.add(RND.nextGaussian() * 0.022, RND.nextGaussian() * 0.022, RND.nextGaussian() * 0.022).normalize();
        Vec3 muzzle = eye.add(look.scale(0.9)).add(right.scale(0.4)).add(0, -0.3, 0);
        Vec3 end = eye.add(dir.scale(56));
        BlockHitResult bh = sl.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 stop = bh.getType() == HitResult.Type.MISS ? end : bh.getLocation();
        Entity target = null; Vec3 tp = null; double bd = Double.MAX_VALUE;
        for (Entity e : sl.getEntities(p, new AABB(eye, stop).inflate(1.0), x -> !x.isSpectator() && x.isPickable() && x.isAlive() && x != p.getVehicle())) {
            var c = e.getBoundingBox().inflate(Math.max(0.1, e.getPickRadius()) + 0.05).clip(eye, stop);
            if (c.isPresent()) { double d = eye.distanceToSqr(c.get()); if (d < bd) { bd = d; target = e; tp = c.get(); } }
        }
        Vec3 impact = tp != null ? tp : stop;
        if (target != null) {
            target.invulnerableTime = 0;
            target.hurt(DamageTypes.bullet(sl, p, p), MG_DAMAGE);
            sl.sendParticles(ParticleTypes.CRIT, impact.x, impact.y, impact.z, 2, 0.1, 0.1, 0.1, 0.15);
        } else if (bh.getType() != HitResult.Type.MISS) sl.sendParticles(ParticleTypes.SMOKE, impact.x, impact.y, impact.z, 1, 0.05, 0.05, 0.05, 0.01);
        double len = muzzle.distanceTo(impact);
        Vec3 d2 = impact.subtract(muzzle).normalize();
        for (double t = 1.5; t < len; t += 3.0) { Vec3 q = muzzle.add(d2.scale(t)); sl.sendParticles(ParticleTypes.END_ROD, q.x, q.y, q.z, 1, 0, 0, 0, 0); }
        sl.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 1, 0.03, 0.03, 0.03, 0.01);
        if (p.tickCount % 2 == 0) sl.playSound(null, p.blockPosition(), ModSounds.GUN_RIFLE.get(), SoundSource.PLAYERS, 0.45f, 1.35f);
        if (p.tickCount % 10 == 0) IndComplex.LOG.info("SUIT minigun firing, target={} energy={}", target == null ? "none" : target.getName().getString(), Armor.energy(Armor.chest(p)));
        if (p.tickCount % 10 == 0) sync(p, true);
    }
    static void grenade(ServerPlayer p) {
        if (!hasMod(p, MOD_LAUNCHER) || !ready(p, true) || !(p.level() instanceof ServerLevel sl)) return;
        St s = st(p);
        if (!cool(p, s.glCd, true)) return;
        ItemStack ammo = ItemStack.EMPTY;
        var inv = p.getInventory();
        for (ItemStack it : inv.items) if (it.is(GRENADE_40MM.get())) { ammo = it; break; }
        if (ammo.isEmpty()) { if (!quiet) p.displayClientMessage(Component.literal("No 40mm grenades in your inventory."), true); return; }
        if (!spend(p, GL_COST, true)) return;
        if (!p.getAbilities().instabuild) ammo.shrink(1);
        s.glCd = now(p) + GL_CD;
        Msl m = new Msl();
        m.lv = sl; m.owner = p.getUUID(); m.delay = 0; m.side = -1; m.arc = true;
        MISSILES.add(m);
        sl.playSound(null, p.blockPosition(), SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS, 1.0f, 0.6f);
        sl.playSound(null, p.blockPosition(), SoundEvents.DISPENSER_LAUNCH, SoundSource.PLAYERS, 1.0f, 0.5f);
        sync(p, true);
    }

    // ---- arm blaster
    static void blaster(ServerPlayer p) {
        if (!ready(p, true)) return;
        St s = st(p);
        if (!cool(p, s.blastCd, true) || !(p.level() instanceof ServerLevel sl)) return;
        if (!spend(p, BLASTER_COST, true)) return;
        s.blastCd = now(p) + BLASTER_CD;
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        right = right.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 muzzle = eye.add(look.scale(0.7)).add(right.scale(0.35)).add(0, -0.22, 0);
        Vec3 end = eye.add(look.scale(64));
        BlockHitResult bh = sl.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 stop = bh.getType() == HitResult.Type.MISS ? end : bh.getLocation();
        Entity target = null; Vec3 tp = null; double bd = Double.MAX_VALUE;
        for (Entity e : sl.getEntities(p, new AABB(eye, stop).inflate(1.0), x -> !x.isSpectator() && x.isPickable() && x.isAlive() && x != p.getVehicle())) {
            AABB bb = e.getBoundingBox().inflate(Math.max(0.1, e.getPickRadius()) + 0.1);
            var c = bb.clip(eye, stop);
            if (c.isPresent()) { double d = eye.distanceToSqr(c.get()); if (d < bd) { bd = d; target = e; tp = c.get(); } }
        }
        Vec3 impact = tp != null ? tp : stop;
        if (target != null) {
            target.invulnerableTime = 0;
            target.hurt(DamageTypes.bullet(sl, p, p), BLASTER_DAMAGE);   // same damage type as the guns, so police / civilians / PvP rules see the player's own shot
            sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, impact.x, impact.y, impact.z, 14, 0.2, 0.2, 0.2, 0.25);
        } else if (bh.getType() != HitResult.Type.MISS) {
            sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, impact.x, impact.y, impact.z, 10, 0.15, 0.15, 0.15, 0.2);
            sl.sendParticles(ParticleTypes.SMOKE, impact.x, impact.y, impact.z, 4, 0.1, 0.1, 0.1, 0.01);
        }
        double len = muzzle.distanceTo(impact);
        Vec3 dir = impact.subtract(muzzle).normalize();
        for (double t = 0; t < len; t += 0.45) {
            Vec3 q = muzzle.add(dir.scale(t));
            sl.sendParticles(ParticleTypes.END_ROD, q.x, q.y, q.z, 1, 0, 0, 0, 0);
            if (((int) (t / 0.45)) % 3 == 0) sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, q.x, q.y, q.z, 1, 0.03, 0.03, 0.03, 0);
        }
        sl.sendParticles(ParticleTypes.FLASH, muzzle.x, muzzle.y, muzzle.z, 1, 0, 0, 0, 0);
        sl.playSound(null, p.blockPosition(), SoundEvents.ENDER_DRAGON_SHOOT, SoundSource.PLAYERS, 0.5f, 1.8f);
        sl.playSound(null, p.blockPosition(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.6f, 1.6f);
        IndComplex.LOG.info("SUIT blaster {} dist={}", target == null ? "miss" : "hit " + target.getName().getString(), String.format("%.1f", len));
        sync(p, true);
    }

    // ================================================================ per-tick
    private static void mod(LivingEntity e, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attr, ResourceLocation id, double amount, AttributeModifier.Operation op) {
        AttributeInstance ai = e.getAttribute(attr);
        if (ai == null) return;
        AttributeModifier cur = ai.getModifier(id);
        if (amount == 0) { if (cur != null) ai.removeModifier(id); return; }
        if (cur != null && cur.amount() == amount) return;
        ai.removeModifier(id);
        ai.addTransientModifier(new AttributeModifier(id, amount, op));
    }

    private static void playerTick(PlayerTickEvent.Post ev) {
        if (!(ev.getEntity() instanceof ServerPlayer p)) return;
        St s = ArmorEvents.exoPieces(p) > 0 ? st(p) : STATE.get(p.getUUID());
        if (s == null) return;
        boolean act = ArmorEvents.fullPowerSet(p) && s.on;
        if (s.slamming) s.slamPeak = Math.max(s.slamPeak, p.getY());
        // air tracking
        if (p.onGround() || p.isInWater() || p.isPassenger()) { s.airTicks = 0; s.dblUsed = false; s.peakY = p.getY(); }
        else { s.airTicks++; s.peakY = Math.max(s.peakY, p.getY()); }
        // sprint servos + 2-block step
        mod(p, Attributes.MOVEMENT_SPEED, M_SPRINT, act && p.isSprinting() ? SPRINT_BONUS : 0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        mod(p, Attributes.STEP_HEIGHT, M_STEP2, act ? EXTRA_STEP : 0, AttributeModifier.Operation.ADD_VALUE);
        if (act && p.isSprinting() && p.tickCount % 20 == 0) spend(p, SPRINT_DRAIN_PER_SEC, false);
        // jump height log (test aid)
        if (s.trackJump) {
            s.jumpMaxY = Math.max(s.jumpMaxY, p.getY());
            if (p.onGround() && s.airTicks == 0) {
                IndComplex.LOG.info("SUIT {} peak={} blocks", s.trackTag, String.format("%.2f", s.jumpMaxY - s.jumpStartY));
                s.trackJump = false;
            }
        }
        if (!act) {
            if (s.slamming) { s.slamming = false; s.autoSlam = false; }
        } else {
            // ground pound: sneak in mid-air, high enough up
            if (!s.slamming && !p.onGround() && p.isShiftKeyDown() && s.airTicks >= 6 && !p.isInWater() && !p.getAbilities().flying
                    && now(p) >= s.slamCd && gapBelow(p, 3.0)) startSlam(p, s);
            else if (!s.slamming && s.autoSlam && !p.onGround() && p.getDeltaMovement().y < -0.1 && now(p) >= s.slamCd) startSlam(p, s);
            if (s.slamming) {
                if (p.onGround() && s.airTicks == 0) slam(p, s, s.slamPeak - p.getY());
                else {
                    Vec3 dm = p.getDeltaMovement();
                    p.setDeltaMovement(dm.x * 0.3, -2.0, dm.z * 0.3);
                    p.hurtMarked = true; p.fallDistance = Math.max(p.fallDistance, (float) (s.slamPeak - p.getY()));
                    if (p.level() instanceof ServerLevel sl && p.tickCount % 2 == 0) sl.sendParticles(ParticleTypes.FLAME, p.getX(), p.getY() + 1.9, p.getZ(), 4, 0.25, 0.1, 0.25, 0.02);
                }
            }
        }
        if (s.spin > 0 && now(p) - s.mgHeld > 1) s.spin = Math.max(0, s.spin - 2);
        // client HUD sync: on change plus a heartbeat
        if (ArmorEvents.exoPieces(p) > 0 || s.wasActive) { if (now(p) - s.lastSync >= 40) sync(p, true); }
        if (act != s.wasActive) { s.wasActive = act; sync(p, true); }
    }

    static void sync(ServerPlayer p, boolean force) {
        St s = st(p);
        s.lastSync = now(p);
        int flags = (ArmorEvents.fullPowerSet(p) ? 1 : 0) | (s.on ? 2 : 0) | (s.dblUsed ? 4 : 0) | (s.sel << 3);
        PacketDistributor.sendToPlayer(p, new SuitSync(flags, s.jumpCd, s.dblCd, s.slamCd, s.missCd, s.blastCd, s.glCd));
    }

    // ================================================================ /indc suit ...
    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2)).then(Commands.literal("suit")
                .then(Commands.literal("give").executes(c -> give(c.getSource())))
                .then(Commands.literal("refill").executes(c -> run(c.getSource(), "refill", p -> refill(p))))
                .then(Commands.literal("jump").executes(c -> run(c.getSource(), "jump", p -> jump(p, JUMP_FULL_TICKS)))
                        .then(Commands.argument("charge", IntegerArgumentType.integer(0, JUMP_FULL_TICKS)).executes(c -> {
                            int ch = IntegerArgumentType.getInteger(c, "charge");
                            return run(c.getSource(), "jump", p -> jump(p, ch));
                        })))
                .then(Commands.literal("double").executes(c -> run(c.getSource(), "double", SuitAbilities::doubleJump)))
                .then(Commands.literal("hover").executes(c -> run(c.getSource(), "hover", SuitAbilities::hover)))
                .then(Commands.literal("pound").executes(c -> run(c.getSource(), "pound", p -> {
                    if (!ready(p, true)) return;
                    St s = st(p);
                    s.autoSlam = true; s.slamCd = 0;
                    if (p.onGround()) { p.setDeltaMovement(p.getDeltaMovement().x, 1.2, p.getDeltaMovement().z); p.hurtMarked = true; }
                })))
                .then(Commands.literal("missiles").executes(c -> run(c.getSource(), "missiles", SuitAbilities::missiles)))
                .then(Commands.literal("blaster").executes(c -> run(c.getSource(), "blaster", SuitAbilities::blaster)))
                .then(Commands.literal("select").then(Commands.argument("weapon", IntegerArgumentType.integer(0, 3)).executes(c -> {
                    int w = IntegerArgumentType.getInteger(c, "weapon");
                    return run(c.getSource(), "select", p -> { st(p).sel = w; p.displayClientMessage(Component.literal("Suit weapon: " + WEAPONS[w]), true); sync(p, true); });
                })))
                .then(Commands.literal("fire").executes(c -> run(c.getSource(), "fire", p -> { quiet = false; fire(p); })))
                .then(Commands.literal("toggle").executes(c -> run(c.getSource(), "toggle", SuitAbilities::toggle)))
                .then(Commands.literal("status").executes(c -> run(c.getSource(), "status", p -> {
                    St s = st(p);
                    p.sendSystemMessage(Component.literal("Suit: pieces " + ArmorEvents.exoPieces(p) + "/4, energy " + Armor.energy(Armor.chest(p)) + "/" + Armor.MAX_ENERGY + ", abilities " + (s.on ? "on" : "off")
                            + ", cooldown ticks: jump " + Math.max(0, s.jumpCd - now(p)) + " slam " + Math.max(0, s.slamCd - now(p)) + " missiles " + Math.max(0, s.missCd - now(p)) + " blaster " + Math.max(0, s.blastCd - now(p))));
                })))));
    }
    private static int run(CommandSourceStack src, String what, java.util.function.Consumer<ServerPlayer> f) {
        if (!(src.getEntity() instanceof ServerPlayer p)) return 0;
        f.accept(p);
        return 1;
    }
    private static int give(CommandSourceStack src) {
        if (!(src.getEntity() instanceof ServerPlayer p)) return 0;
        ArmorItem.Type[] types = {ArmorItem.Type.HELMET, ArmorItem.Type.CHESTPLATE, ArmorItem.Type.LEGGINGS, ArmorItem.Type.BOOTS};
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int i = 0; i < 4; i++) p.setItemSlot(slots[i], new ItemStack(Armor.SETS.get(ArmorTier.EXO).get(types[i]).get()));
        Armor.chest(p).set(MODS.get(), MOD_MINIGUN | MOD_LAUNCHER);   // test set comes with both attachments installed
        p.getInventory().add(new ItemStack(GRENADE_40MM.get(), 16));
        refill(p);
        src.sendSuccess(() -> Component.literal("Full power armor set equipped with minigun + grenade launcher, 16 grenades, cell full, abilities ready."), true);
        return 1;
    }
}
