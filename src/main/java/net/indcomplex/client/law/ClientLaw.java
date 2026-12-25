/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.law;

import net.indcomplex.core.Reg;
import net.indcomplex.law.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

import java.util.*;

/** Client state for the law module: BUSTED overlay, jail HUD, posters, and the loop sounds of police cars / helicopters. */
public final class ClientLaw {
    private ClientLaw() {}
    public static List<LawNet.Poster> posters = List.of();
    static int bustedTicks, bustedStars, bustedBail; static String bustedStation = "";
    static int jailSecs = -1, jailBail; static long jailAt;

    public static void busted(int stars, int secs, int bail, String station) {
        bustedTicks = 140; bustedStars = stars; bustedBail = bail; bustedStation = station; jailSecs = secs; jailBail = bail; jailAt = System.currentTimeMillis();
    }
    public static void jail(int secs, int bail) { jailSecs = secs; jailBail = bail; jailAt = System.currentTimeMillis(); }
    public static void posters(List<LawNet.Poster> l) { posters = l; }
    public static void openMenu(LawNet.OpenMenu m) { Minecraft.getInstance().setScreen(new LawScreen(m)); }
    public static void openPick(BlockPos door) { Minecraft.getInstance().setScreen(new LockpickScreen(door)); }

    // ------------------------------------------------------------------ HUD
    static void hud(GuiGraphics g, net.minecraft.client.DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        int w = g.guiWidth(), h = g.guiHeight();
        if (bustedTicks > 0) {
            float a = Math.min(1f, bustedTicks / 30f);
            int al = (int) (a * 200);
            g.fill(0, 0, w, h, (al << 24) | 0x100008);
            g.fill(0, h / 2 - 34, w, h / 2 + 34, ((int) (a * 230) << 24) | 0x701018);
            g.fill(0, h / 2 - 36, w, h / 2 - 34, ((int) (a * 255) << 24) | 0xE02030);
            g.fill(0, h / 2 + 34, w, h / 2 + 36, ((int) (a * 255) << 24) | 0x2060F0);
            g.pose().pushPose();
            g.pose().translate(w / 2f, h / 2f - 22, 0); g.pose().scale(4f, 4f, 1f);
            g.drawCenteredString(mc.font, "BUSTED", 0, 0, 0xFFFFFF | ((int) (a * 255) << 24));
            g.pose().popPose();
            g.drawCenteredString(mc.font, "Wanted level " + bustedStars + " - loot and stolen goods confiscated", w / 2, h / 2 + 12, 0xFFE0E0);
            g.drawCenteredString(mc.font, "Held at " + bustedStation, w / 2, h / 2 + 24, 0xC0C8FF);
        }
        if (jailSecs >= 0) {
            int left = Math.max(0, jailSecs - (int) ((System.currentTimeMillis() - jailAt) / 1000));
            String t = String.format("IN CUSTODY  %d:%02d", left / 60, left % 60);
            int tw = mc.font.width(t);
            g.fill(w / 2 - tw / 2 - 8, 6, w / 2 + tw / 2 + 8, 40, 0xA0000000);
            g.fill(w / 2 - tw / 2 - 8, 6, w / 2 + tw / 2 + 8, 8, 0xFFE03040);
            g.drawCenteredString(mc.font, t, w / 2, 12, 0xFFFFFF);
            g.drawCenteredString(mc.font, "Bail $" + jailBail + " at the cell intercom - or find another way out", w / 2, 25, 0xFFD060);
        }
    }

    // ------------------------------------------------------------------ loop sounds
    private static final Map<Integer, SoundInstance> LOOPS = new HashMap<>();
    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (bustedTicks > 0) bustedTicks--;
        if (mc.level == null || mc.player == null) { LOOPS.clear(); jailSecs = -1; return; }
        if (mc.level.getGameTime() % 10 != 0) return;
        LOOPS.values().removeIf(s -> !mc.getSoundManager().isActive(s));
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e.distanceToSqr(mc.player) > 120 * 120) continue;
            if (e instanceof PoliceCar c && c.mode() != PoliceCar.PARKED) {
                start(c.getId() * 4, c, LawSounds.ENGINE.get(), 1.2f, 0.7f, 0);
                if (c.siren()) start(c.getId() * 4 + 1, c, LawSounds.SIREN.get(), 3.2f, 1f, 1);
            } else if (e instanceof PoliceHeli h && h.flying()) {
                start(h.getId() * 4 + 2, h, LawSounds.HELI.get(), 3.5f, 1f, 2);
            }
        }
    }
    private static void start(int key, Entity e, SoundEvent ev, float vol, float pitch, int kind) {
        if (LOOPS.containsKey(key)) return;
        LoopSound s = new LoopSound(e, ev, vol, pitch, kind);
        LOOPS.put(key, s);
        Minecraft.getInstance().getSoundManager().play(s);
    }
    static final class LoopSound extends AbstractTickableSoundInstance {
        final Entity e; final float base; final int kind;
        LoopSound(Entity e, SoundEvent ev, float vol, float pitch, int kind) {
            super(ev, SoundSource.NEUTRAL, RandomSource.create());
            this.e = e; this.base = vol; this.kind = kind; this.looping = true; this.delay = 0; this.volume = vol; this.pitch = pitch; this.relative = false;
            this.x = e.getX(); this.y = e.getY(); this.z = e.getZ();
        }
        @Override public void tick() {
            boolean dead = e.isRemoved();
            if (!dead && kind == 1 && !((PoliceCar) e).siren()) dead = true;
            if (!dead && kind == 0 && ((PoliceCar) e).mode() == PoliceCar.PARKED) dead = true;
            if (!dead && kind == 2 && !((PoliceHeli) e).flying()) dead = true;
            if (dead) { stop(); return; }
            this.x = e.getX(); this.y = e.getY(); this.z = e.getZ();
            if (kind == 0) { float f = Mth.clamp(((PoliceCar) e).speed() / 0.9f, 0, 1.2f); this.pitch = 0.6f + f * 0.8f; this.volume = base * (0.5f + f * 0.7f); }
            if (kind == 2) { this.pitch = 0.9f + Mth.clamp(((PoliceHeli) e).rotorSpool / 40f, 0, 1) * 0.15f; }
        }
    }

    // ------------------------------------------------------------------ registration
    @EventBusSubscriber(modid = Reg.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        @SubscribeEvent public static void layers(RegisterGuiLayersEvent e) { e.registerAboveAll(Reg.id("law_hud"), ClientLaw::hud); }
        @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
            e.registerEntityRenderer(LawEntities.OFFICER.get(), OfficerRenderer::new);
            e.registerEntityRenderer(LawEntities.CAR.get(), CarRenderer::new);
            e.registerEntityRenderer(LawEntities.HELI.get(), HeliRenderer::new);
            e.registerBlockEntityRenderer(LawBlocks.BOARD_BE.get(), BoardRenderer::new);
        }
    }
    @EventBusSubscriber(modid = Reg.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class GameEvents {
        @SubscribeEvent public static void tick(ClientTickEvent.Post e) { ClientLaw.tick(); }
    }
}
