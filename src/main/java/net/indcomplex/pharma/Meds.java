/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.pharma;

import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.UseAnim;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.*;

/** Medications: legal ones from pharmacies (CityCare), stronger street versions from syndicate dealers (drug labs). */
public final class Meds {
    private Meds() {}
    public static final Map<String, DeferredItem<MedItem>> ITEMS = new LinkedHashMap<>();
    public static final Map<String, Long> PRICE = new LinkedHashMap<>();
    public static final List<String> LEGAL = new ArrayList<>(), STREET = new ArrayList<>();

    static void eff(ServerPlayer p, Holder<net.minecraft.world.effect.MobEffect> e, int sec, int amp) { p.addEffect(new MobEffectInstance(e, sec * 20, amp, false, true)); }
    static void clear(ServerPlayer p, Holder<net.minecraft.world.effect.MobEffect>... es) { for (var e : es) p.removeEffect(e); }

    @SuppressWarnings("unchecked")
    static void init() {
        legal("painkillers", 35, UseAnim.EAT, 24, 600, p -> eff(p, MobEffects.DAMAGE_RESISTANCE, 90, 0), "Resistance I for 90 s.", "Takes the edge off a fight.");
        legal("antidote", 60, UseAnim.DRINK, 28, 400, p -> { clear(p, MobEffects.POISON, MobEffects.WITHER, MobEffects.CONFUSION, MobEffects.HUNGER, MobEffects.WEAKNESS); }, "Clears poison, wither, nausea, hunger and weakness.");
        legal("night_eye_drops", 50, UseAnim.DRINK, 24, 1200, p -> eff(p, MobEffects.NIGHT_VISION, 240, 0), "Night vision for 4 minutes.");
        legal("quick_heal", 90, UseAnim.BOW, 20, 600, p -> { p.heal(10f); eff(p, MobEffects.REGENERATION, 8, 1); }, "Heals 5 hearts at once.", "Regeneration II for 8 s.");
        legal("adrenaline_shot", 140, UseAnim.BOW, 20, 1200, p -> { eff(p, MobEffects.MOVEMENT_SPEED, 45, 1); eff(p, MobEffects.JUMP, 45, 1); }, "Speed II and Jump Boost II for 45 s.");
        legal("stim_shot", 180, UseAnim.BOW, 24, 1800, p -> { eff(p, MobEffects.DIG_SPEED, 60, 1); eff(p, MobEffects.DAMAGE_BOOST, 60, 0); }, "Haste II and Strength I for 60 s.");
        legal("trauma_kit", 450, UseAnim.BRUSH, 64, 2400, p -> {
            p.setHealth(p.getMaxHealth()); eff(p, MobEffects.ABSORPTION, 60, 2); eff(p, MobEffects.REGENERATION, 12, 2);
            clear(p, MobEffects.POISON, MobEffects.WITHER, MobEffects.CONFUSION, MobEffects.WEAKNESS, MobEffects.BLINDNESS, MobEffects.MOVEMENT_SLOWDOWN);
        }, "Full heal, Absorption III, Regeneration III.", "Clears poison, wither and other bad effects.", "Takes 3 seconds to apply.");

        street("street_adrenaline", 310, UseAnim.BOW, 20, 900, p -> {
            eff(p, MobEffects.MOVEMENT_SPEED, 90, 3); eff(p, MobEffects.JUMP, 90, 2); eff(p, MobEffects.DAMAGE_BOOST, 60, 1);
            eff(p, MobEffects.CONFUSION, 8, 0); eff(p, MobEffects.HUNGER, 40, 2); crash(p, "street_adrenaline", 90 * 20);
        }, "Speed IV, Jump III, Strength II for 90 s.", "Nausea and hunger at once.", "Crash 90 s later: slowness and weakness.");
        street("combat_stims", 420, UseAnim.BOW, 20, 1200, p -> {
            eff(p, MobEffects.DAMAGE_BOOST, 90, 2); eff(p, MobEffects.DIG_SPEED, 90, 2); eff(p, MobEffects.DAMAGE_RESISTANCE, 90, 1); eff(p, MobEffects.ABSORPTION, 90, 3);
            eff(p, MobEffects.CONFUSION, 6, 0); eff(p, MobEffects.HUNGER, 60, 3); crash(p, "combat_stims", 90 * 20);
        }, "Strength III, Haste III, Resistance II, Absorption IV for 90 s.", "Nausea and heavy hunger.", "Crash 90 s later: weakness and mining fatigue.");
        street("black_tar", 520, UseAnim.EAT, 30, 1800, p -> {
            p.setHealth(p.getMaxHealth()); eff(p, MobEffects.DAMAGE_RESISTANCE, 120, 3); eff(p, MobEffects.REGENERATION, 20, 3);
            eff(p, MobEffects.CONFUSION, 15, 0); eff(p, MobEffects.MOVEMENT_SLOWDOWN, 15, 1); eff(p, MobEffects.HUNGER, 60, 3); crash(p, "black_tar", 120 * 20);
        }, "Full heal, Resistance IV, Regeneration IV.", "Nausea and slowness while it takes hold.", "Brutal crash 2 minutes later.");
    }

    private static void legal(String id, long price, UseAnim a, int ticks, int cd, java.util.function.Consumer<ServerPlayer> fx, String... lines) {
        reg(id, price, a, ticks, cd, false, fx, lines); LEGAL.add(id);
        Shops.price(Reg.MODID + ":" + id, price, Shops.GEAR);
    }
    private static void street(String id, long price, UseAnim a, int ticks, int cd, java.util.function.Consumer<ServerPlayer> fx, String... lines) {
        reg(id, price, a, ticks, cd, true, fx, lines); STREET.add(id);
        Shops.price(Reg.MODID + ":" + id, price, Shops.GEAR);
    }
    private static void reg(String id, long price, UseAnim a, int ticks, int cd, boolean street, java.util.function.Consumer<ServerPlayer> fx, String[] lines) {
        PRICE.put(id, price);
        ITEMS.put(id, Reg.item(id, p -> new MedItem(p, id, a, ticks, cd, street, fx, lines), new Item.Properties().stacksTo(16), Reg.Tab.GEAR));
    }

    static void crash(ServerPlayer p, String id, int delay) {
        CompoundTag d = p.getPersistentData();
        d.putLong("indc_crash_at", p.level().getGameTime() + delay); d.putString("indc_crash_id", id);
    }
    /** Called every 20 ticks for each player. */
    static void crashTick(ServerPlayer p) {
        CompoundTag d = p.getPersistentData();
        if (!d.contains("indc_crash_at") || p.level().getGameTime() < d.getLong("indc_crash_at")) return;
        String id = d.getString("indc_crash_id");
        d.remove("indc_crash_at"); d.remove("indc_crash_id");
        if (!p.isAlive()) return;
        switch (id) {
            case "street_adrenaline" -> { eff(p, MobEffects.MOVEMENT_SLOWDOWN, 40, 1); eff(p, MobEffects.WEAKNESS, 40, 1); }
            case "combat_stims" -> { eff(p, MobEffects.WEAKNESS, 60, 1); eff(p, MobEffects.DIG_SLOWDOWN, 60, 1); eff(p, MobEffects.MOVEMENT_SLOWDOWN, 20, 0); }
            default -> { eff(p, MobEffects.WEAKNESS, 90, 2); eff(p, MobEffects.DIG_SLOWDOWN, 90, 2); eff(p, MobEffects.MOVEMENT_SLOWDOWN, 60, 2); eff(p, MobEffects.CONFUSION, 12, 0); }
        }
        p.displayClientMessage(net.minecraft.network.chat.Component.literal("The crash hits you.").withStyle(net.minecraft.ChatFormatting.DARK_RED), true);
    }
}
