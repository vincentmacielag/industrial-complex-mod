/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.armor;

import net.indcomplex.core.DamageTypes;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Damage reduction, power-armor perks (strength, step height, stomp...), energy drain and the night-vision toggle. */
public final class ArmorEvents {
    private ArmorEvents() {}

    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final ResourceLocation M_SPEED = ResourceLocation.fromNamespaceAndPath("indcomplex", "armor_speed");
    private static final ResourceLocation M_STEP = ResourceLocation.fromNamespaceAndPath("indcomplex", "exo_step");
    private static final ResourceLocation M_ATK = ResourceLocation.fromNamespaceAndPath("indcomplex", "exo_strength");
    private static final ResourceLocation M_MINE = ResourceLocation.fromNamespaceAndPath("indcomplex", "exo_mining");
    private static final ResourceLocation M_KB = ResourceLocation.fromNamespaceAndPath("indcomplex", "exo_kb");

    static void register(IEventBus bus) {
        bus.addListener(ArmorEvents::incoming);
        bus.addListener(ArmorEvents::fall);
        bus.addListener(ArmorEvents::playerTick);
    }

    // ---- state helpers
    public static int exoPieces(LivingEntity e) {
        int n = 0;
        for (EquipmentSlot s : SLOTS) if (Armor.tierOf(e.getItemBySlot(s)) == ArmorTier.EXO) n++;
        return n;
    }
    /** Chest piece present and holding charge. */
    public static boolean powered(LivingEntity e) {
        ItemStack c = e.getItemBySlot(EquipmentSlot.CHEST);
        return Armor.tierOf(c) == ArmorTier.EXO && Armor.energy(c) > 0;
    }
    public static boolean fullPowerSet(LivingEntity e) { return exoPieces(e) == 4 && powered(e); }

    /** Ballistic/blast reduction 0..0.95 for this damage source. */
    public static float reduction(LivingEntity e, DamageSource src) {
        boolean bullet = DamageTypes.isBullet(src), blast = src.is(DamageTypeTags.IS_EXPLOSION);
        if (!bullet && !blast) return 0;
        boolean pow = powered(e);
        float total = 0;
        for (EquipmentSlot s : SLOTS) {
            if (!(e.getItemBySlot(s).getItem() instanceof BallisticArmorItem a)) continue;
            total += bullet ? a.bullet() : a.blast();
        }
        if (bullet) {
            int pts = 0;
            for (EquipmentSlot s : SLOTS) if (e.getItemBySlot(s).getItem() instanceof net.minecraft.world.item.ArmorItem ai && !(ai instanceof BallisticArmorItem)) pts += ai.getDefense();
            total = 1 - (1 - total) * (1 - Math.min(0.25f, pts * 0.01f));
        }
        return Math.min(0.95f, total);
    }

    // ---- events
    private static int hitLog;
    private static void incoming(LivingIncomingDamageEvent ev) {
        LivingEntity e = ev.getEntity();
        DamageSource src = ev.getSource();
        if (fullPowerSet(e)) {
            if (src.is(DamageTypeTags.IS_FIRE) || src.is(DamageTypeTags.IS_FALL)) { ev.setCanceled(true); return; }
        }
        float red = reduction(e, src);
        if (red <= 0) return;
        float before = ev.getAmount();
        ev.setAmount(before * (1 - red));
        if (!e.level().isClientSide && DamageTypes.isBullet(src) && hitLog++ < 600)
            net.indcomplex.IndComplex.LOG.info("GEARHIT victim={} by={} hp={} dmg={} reduced={} red={} chestWear={} energy={}", e.getName().getString(),
                    src.getEntity() == null ? "?" : src.getEntity().getType().builtInRegistryHolder().key().location().getPath()
                            + (src.getEntity() instanceof LivingEntity k && !k.getMainHandItem().isEmpty() ? "/" + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(k.getMainHandItem().getItem()).getPath() : ""),
                    e.getHealth(), before, ev.getAmount(), red, e.getItemBySlot(EquipmentSlot.CHEST).getDamageValue(), Armor.energy(Armor.chest(e)));
        if (!e.level().isClientSide && DamageTypes.isBullet(src)) // bullets skip vanilla armor (bypasses_armor tag), so wear the plates here
            for (EquipmentSlot s : SLOTS) { ItemStack it = e.getItemBySlot(s); if (it.getItem() instanceof BallisticArmorItem) it.hurtAndBreak(1, e, s); }
        if (!e.level().isClientSide && powered(e)) { // power armor spends charge soaking hits
            ItemStack chest = Armor.chest(e);
            Armor.setEnergy(chest, Armor.energy(chest) - Math.round((before - ev.getAmount()) * 4f));
        }
    }

    private static void fall(LivingFallEvent ev) {
        LivingEntity e = ev.getEntity();
        if (!fullPowerSet(e)) return;
        ev.setDamageMultiplier(0f);
        if (SuitAbilities.onLand(e, ev.getDistance())) return;
        if (e.level() instanceof ServerLevel sl && ev.getDistance() > 3f) stomp(sl, e, ev.getDistance());
    }

    /** Heavy landing: dust, shock sound, knocks back and hurts nearby mobs a little. */
    private static void stomp(ServerLevel sl, LivingEntity e, float dist) {
        Vec3 p = e.position();
        var below = sl.getBlockState(e.blockPosition().below());
        if (below.isAir()) below = sl.getBlockState(e.blockPosition());
        float power = Math.min(1f, (dist - 3f) / 12f + 0.25f);
        sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, below), p.x, p.y + 0.1, p.z, 40 + (int) (60 * power), 1.2, 0.1, 1.2, 0.25);
        sl.sendParticles(ParticleTypes.POOF, p.x, p.y + 0.15, p.z, 24, 1.6, 0.05, 1.6, 0.06);
        sl.sendParticles(ParticleTypes.EXPLOSION, p.x, p.y + 0.2, p.z, 1, 0, 0, 0, 0);
        sl.playSound(null, e.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 1.0f, 0.55f);
        sl.playSound(null, e.blockPosition(), SoundEvents.IRON_GOLEM_DAMAGE, SoundSource.PLAYERS, 1.0f, 0.5f);
        sl.playSound(null, e.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.5f, 1.6f);
        double r = 2.5 + 3 * power;
        for (LivingEntity t : sl.getEntitiesOfClass(LivingEntity.class, new AABB(p, p).inflate(r, 1.5, r), x -> x != e && x.isAlive())) {
            Vec3 d = t.position().subtract(p);
            t.hurt(sl.damageSources().mobAttack(e), 2f + 8f * power);
            t.knockback(0.9 + power, -d.x, -d.z);
        }
        ItemStack chest = Armor.chest(e);
        Armor.setEnergy(chest, Armor.energy(chest) - 60);
    }

    private static void mod(LivingEntity e, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attr, ResourceLocation id,
                            double amount, AttributeModifier.Operation op) {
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
        boolean pow = powered(p);
        int exo = exoPieces(p);
        boolean full = exo == 4 && pow;
        // weight: EOD and unpowered/powered exo slow you down
        double slow = 0;
        for (EquipmentSlot s : SLOTS) {
            if (!(p.getItemBySlot(s).getItem() instanceof BallisticArmorItem a)) continue;
            if (a.tier == ArmorTier.EXO) slow += pow ? a.tier.slowPerPiece : 0.06;
            else slow += a.tier.slowPerPiece;
        }
        mod(p, Attributes.MOVEMENT_SPEED, M_SPEED, -slow, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        mod(p, Attributes.STEP_HEIGHT, M_STEP, full ? 0.6 : 0, AttributeModifier.Operation.ADD_VALUE);
        mod(p, Attributes.ATTACK_DAMAGE, M_ATK, full ? 5.0 : 0, AttributeModifier.Operation.ADD_VALUE);
        mod(p, Attributes.BLOCK_BREAK_SPEED, M_MINE, full ? 0.8 : 0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        mod(p, Attributes.KNOCKBACK_RESISTANCE, M_KB, full ? 1.0 : 0, AttributeModifier.Operation.ADD_VALUE);
        if (full) {
            if (p.isOnFire()) p.clearFire();
            if (p.tickCount % 20 == 0) p.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 60, 0, true, false, false));
        }
        // power drain: once a second
        if (pow && p.tickCount % 20 == 0) {
            ItemStack chest = Armor.chest(p);
            double v = p.getDeltaMovement().horizontalDistanceSqr();
            int drain = (v > 0.002 ? 5 : 1) + (p.isSprinting() ? 3 : 0) + (Armor.nvgOn(p.getItemBySlot(EquipmentSlot.HEAD)) && exo > 0 ? 1 : 0);
            int e = Armor.energy(chest) - drain * Math.max(1, exo) / 4;
            Armor.setEnergy(chest, e);
            if (e <= 0) p.level().playSound(null, p.blockPosition(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1f, 0.6f);
        }
        if (p.tickCount % 20 == 5 && Armor.tierOf(Armor.chest(p)) == ArmorTier.EXO) autoLoad(p);
        // night vision
        ItemStack head = p.getItemBySlot(EquipmentSlot.HEAD);
        ArmorTier ht = Armor.tierOf(head);
        boolean nvgItem = ht == ArmorTier.TACTICAL || ht == ArmorTier.EXO;
        if (nvgItem && Armor.nvgOn(head)) {
            if (ht == ArmorTier.EXO && !pow) head.set(Armor.NVG.get(), false);
            else {
                if (p.tickCount % 40 == 0) p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 300, 0, true, false, false));
                if (ht == ArmorTier.TACTICAL && p.tickCount % 100 == 0) head.hurtAndBreak(1, p, EquipmentSlot.HEAD);
            }
        } else if (p.tickCount % 20 == 0) {
            MobEffectInstance cur = p.getEffect(MobEffects.NIGHT_VISION);
            if (cur != null && cur.isAmbient() && !cur.isVisible() && cur.getDuration() <= 300 && !nvgItem) p.removeEffect(MobEffects.NIGHT_VISION);
            else if (cur != null && cur.isAmbient() && !cur.isVisible() && cur.getDuration() <= 300 && nvgItem && !Armor.nvgOn(head)) p.removeEffect(MobEffects.NIGHT_VISION);
        }
    }

    /** Load the fullest Power Cell from the inventory into an (almost) empty exo core; otherwise tell the player how to charge. */
    static void autoLoad(ServerPlayer p) {
        ItemStack chest = Armor.chest(p);
        int have = Armor.energy(chest);
        if (have > Armor.MAX_ENERGY / 20) { if (have > Armor.MAX_ENERGY / 4) lastWarn.remove(p.getUUID()); return; }
        ItemStack best = ItemStack.EMPTY;
        var inv = p.getInventory();
        for (var list : java.util.List.of(inv.items, inv.offhand))
            for (ItemStack s : list) if (s.getItem() instanceof PowerCellItem && Armor.energy(s) > Armor.energy(best)) best = s;
        if (!best.isEmpty() && Armor.energy(best) > 0) {
            int add = Math.min(Armor.energy(best), Armor.MAX_ENERGY - have);
            Armor.setEnergy(chest, have + add);
            Armor.setEnergy(best, Armor.energy(best) - add);
            p.level().playSound(null, p.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.8f, 1.6f);
            p.displayClientMessage(Component.literal("Power cell loaded: suit at " + Math.round(100f * (have + add) / Armor.MAX_ENERGY) + "%"), true);
            lastWarn.remove(p.getUUID());
            return;
        }
        long now = p.level().getGameTime();
        Long last = lastWarn.get(p.getUUID());
        if (last == null || now - last > 600) {
            lastWarn.put(p.getUUID(), now);
            p.displayClientMessage(Component.literal(have <= 0 ? "Suit power is out (armor still protects, no servo bonus). Put a charged Power Cell in your inventory, or charge the suit at a Charging Station."
                    : "Suit power is low. Put a charged Power Cell in your inventory, or use a Charging Station."), true);
        }
    }
    private static final java.util.Map<java.util.UUID, Long> lastWarn = new java.util.HashMap<>();

    static void toggleNvg(ServerPlayer p) {
        ItemStack head = p.getItemBySlot(EquipmentSlot.HEAD);
        ArmorTier t = Armor.tierOf(head);
        if (t != ArmorTier.TACTICAL && t != ArmorTier.EXO) return;
        boolean on = !Armor.nvgOn(head);
        if (on && t == ArmorTier.EXO && !powered(p)) { p.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.no_power", "No power"), true); return; }
        head.set(Armor.NVG.get(), on);
        p.level().playSound(null, p.blockPosition(), on ? SoundEvents.UI_BUTTON_CLICK.value() : SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.6f, on ? 1.8f : 1.2f);
        p.displayClientMessage(Component.translatableWithFallback(on ? "msg.indcomplex.nvg_on" : "msg.indcomplex.nvg_off", on ? "Night vision ON" : "Night vision OFF"), true);
        if (!on) { MobEffectInstance cur = p.getEffect(MobEffects.NIGHT_VISION); if (cur != null && cur.isAmbient() && cur.getDuration() <= 300) p.removeEffect(MobEffects.NIGHT_VISION); }
    }
}
