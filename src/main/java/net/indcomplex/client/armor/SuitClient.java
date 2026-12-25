/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.armor;

import com.mojang.blaze3d.platform.InputConstants;
import net.indcomplex.IndComplex;
import net.indcomplex.armor.ArmorEvents;
import net.indcomplex.armor.SuitAbilities;
import net.indcomplex.armor.SuitClientState;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EquipmentSlot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Client keys for the power-armor abilities: charged jump (hold jump on the ground), thruster jump / hover (jump in the air), missiles, blaster, on/off. */
public final class SuitClient {
    private SuitClient() {}

    public static final String CAT = "key.categories.indcomplex_suit";   // "Industrial Complex - Power Armor" in the controls menu
    public static KeyMapping MISSILES, FIRE, CYCLE, TOGGLE;
    private static int charge, airHeld;
    private static boolean prevJump, prevFire;

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        @SubscribeEvent
        public static void keys(RegisterKeyMappingsEvent e) {
            e.register(MISSILES = new KeyMapping("key.indcomplex.suit_missiles", InputConstants.KEY_Z, CAT));
            e.register(FIRE = new KeyMapping("key.indcomplex.suit_fire", InputConstants.KEY_X, CAT));
            e.register(CYCLE = new KeyMapping("key.indcomplex.suit_cycle", InputConstants.KEY_U, CAT));
            e.register(TOGGLE = new KeyMapping("key.indcomplex.suit_toggle", InputConstants.KEY_Y, CAT));
        }
    }

    static boolean suited(Minecraft mc) {
        if (mc.player == null) return false;
        return SuitClientState.active && SuitClientState.on && ArmorEvents.exoPieces(mc.player) == 4;
    }
    static boolean wearingExo(Minecraft mc) { return mc.player != null && ArmorEvents.exoPieces(mc.player) > 0; }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class GameEvents {
        /** While charging a super jump the vanilla jump is held back; the charge is released as one jump when the key goes up. */
        @SubscribeEvent
        public static void input(MovementInputUpdateEvent e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || !suited(mc) || !mc.player.onGround() || mc.player.isInWater() || mc.player.isPassenger()) return;
            if (e.getInput().jumping) e.getInput().jumping = false;
        }

        @SubscribeEvent
        public static void tick(ClientTickEvent.Post e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || MISSILES == null) return;
            if (mc.screen == null) {
                while (TOGGLE.consumeClick()) if (wearingExo(mc)) send(SuitAbilities.Act.TOGGLE, 0);
                while (MISSILES.consumeClick()) if (wearingExo(mc)) send(SuitAbilities.Act.MISSILES, 0);
                while (CYCLE.consumeClick()) if (wearingExo(mc)) send(SuitAbilities.Act.CYCLE, 0);
                while (FIRE.consumeClick()) {}
                boolean fd = FIRE.isDown();
                if (fd && wearingExo(mc)) send(SuitAbilities.Act.FIRE, prevFire ? 0 : 1);   // held key repeats every tick (minigun); arg 1 = fresh press
                prevFire = fd;
            } else { prevFire = false; while (TOGGLE.consumeClick()) {} while (MISSILES.consumeClick()) {} while (CYCLE.consumeClick()) {} while (FIRE.consumeClick()) {} }
            boolean jd = mc.screen == null && mc.options.keyJump.isDown();
            if (!suited(mc)) { charge = 0; airHeld = 0; prevJump = jd; SuitClientState.charge = 0; return; }
            var p = mc.player;
            if (p.onGround() && !p.isInWater() && !p.isPassenger()) {
                airHeld = 0;
                if (jd) charge = Math.min(SuitAbilities.JUMP_FULL_TICKS, charge + 1);
                else if (charge > 0) { send(SuitAbilities.Act.JUMP, charge); charge = 0; }
            } else {
                if (charge > 0 && !jd) charge = 0;   // walked off a ledge while charging: just drop it
                charge = 0;
                if (jd) {
                    airHeld++;
                    if (!prevJump) send(SuitAbilities.Act.DOUBLE, 0);                       // fresh press in the air: thruster burst (server checks)
                    else if (airHeld > 6 && SuitClientState.dblUsed) send(SuitAbilities.Act.HOVER, 0);   // keep holding: hover
                } else airHeld = 0;
            }
            prevJump = jd;
            SuitClientState.charge = charge;
        }
    }

    static void send(SuitAbilities.Act a, int arg) { PacketDistributor.sendToServer(new SuitAbilities.SuitInput(a.ordinal(), arg)); }
}
