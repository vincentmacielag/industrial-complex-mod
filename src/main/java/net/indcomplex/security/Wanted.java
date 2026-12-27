/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.security;

import io.netty.buffer.ByteBuf;
import net.indcomplex.core.Reg;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;

public final class Wanted {
    private Wanted() {}
    static final String TAG = "indc_wanted";

    public record Sync(int level, int fadeSecs, int alarmSecs) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(Reg.id("wanted_sync"));
        public static final StreamCodec<ByteBuf, Sync> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Sync::level, ByteBufCodecs.VAR_INT, Sync::fadeSecs, ByteBufCodecs.VAR_INT, Sync::alarmSecs, Sync::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private static CompoundTag tag(Player p) {
        CompoundTag root = p.getPersistentData();
        if (!root.contains(TAG)) root.put(TAG, new CompoundTag());
        return root.getCompound(TAG);
    }
    public static int level(Player p) { return tag(p).getInt("l"); }

    private static UUID whyWho;
    private static int whyTick;
    private static String why = "";
    public static void because(ServerPlayer p, String what) { whyWho = p.getUUID(); whyTick = p.server.getTickCount(); why = what; }
    static String reason(ServerPlayer p) { return p.getUUID().equals(whyWho) && whyTick == p.server.getTickCount() ? why : ""; }
    public static void raise(ServerPlayer p, int min, int add, String what) { because(p, what); raise(p, min, add); }

    public static void raise(ServerPlayer p, int min, int add) {
        CompoundTag t = tag(p);
        int l = Math.min(5, Math.max(Math.max(min, 0), t.getInt("l") + add));
        if (l < 1) return;
        boolean up = l > t.getInt("l");
        t.putInt("l", l);
        t.putInt("t", fadeTicks(t.getInt("l")));
        if (up) {
            p.displayClientMessage(Component.literal("WANTED " + "\u2605".repeat(l)).withStyle(net.minecraft.ChatFormatting.RED, net.minecraft.ChatFormatting.BOLD), true);
            if (!reason(p).isEmpty()) p.sendSystemMessage(Component.literal("Wanted: " + reason(p) + ".").withStyle(net.minecraft.ChatFormatting.RED));
        }
        sync(p);
    }

    public static void clear(ServerPlayer p) {
        CompoundTag t = tag(p);
        if (t.getInt("l") == 0) return;
        t.putInt("l", 0); t.putInt("t", 0);
        sync(p);
    }

    public static void sync(ServerPlayer p) {
        CompoundTag t = tag(p);
        long gt = p.level().getGameTime();
        long al = Alarms.alertUntil(p) - gt;
        PacketDistributor.sendToPlayer(p, new Sync(t.getInt("l"), t.getInt("t") / 20, (int) Math.max(0, al / 20)));
    }

    static int fadeTicks(int level) { return 20 * (15 + 3 * Math.max(1, Math.min(5, level))); }

    /** Runs every tick for every player; works once a second. */
    public static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.tickCount % 20 != 7) return;
        CompoundTag t = tag(p);
        int l = t.getInt("l");
        if (l <= 0) { if (p.tickCount % 200 == 7) sync(p); return; }
        boolean seen = false;
        for (SecurityGuard g : p.level().getEntitiesOfClass(SecurityGuard.class, p.getBoundingBox().inflate(40)))
            if (g.isHostileTo(p) && !net.indcomplex.underworld.Gang.is(g) && g.hasLineOfSight(p)) { seen = true; break; }
        if (!seen && net.indcomplex.law.Law.policeSees(p)) seen = true;
        int timer = t.getInt("t");
        if (seen) timer = fadeTicks(t.getInt("l"));
        else timer -= 20;
        if (timer <= 0) {
            l--;
            timer = fadeTicks(t.getInt("l"));
            t.putInt("l", l);
            p.displayClientMessage(Component.literal(l > 0 ? "Heat is dropping... " + "\u2605".repeat(l) : "You've lost them. Wanted level cleared."), true);
        }
        t.putInt("t", timer);
        if (p.tickCount % 40 == 7 || timer == fadeTicks(t.getInt("l"))) sync(p);
    }

    /** Dying clears the heat and loses every piece of hot loot you were carrying. */
    public static void onDeath(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (SecItems.isLoot(s)) inv.setItem(i, ItemStack.EMPTY);
        }
        clear(p);
        Alarms.forget(p);
    }

    public static void onLogin(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) sync(p);
    }
}
