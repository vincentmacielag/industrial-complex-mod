/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.crime;

import net.indcomplex.core.Hooks;
import net.indcomplex.factions.Policy;
import net.indcomplex.factions.Nation;
import net.indcomplex.security.SecItems;
import net.indcomplex.security.Wanted;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class Frisk {
    private Frisk() {}
    public static final String TAG = "indc_black";
    static final Map<UUID, Long> NEXT = new HashMap<>();

    public static ItemStack mark(ItemStack s) {
        var t = new net.minecraft.nbt.CompoundTag(); t.putBoolean(TAG, true);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(t)); return s;
    }
    public static boolean isBlack(ItemStack s) {
        if (s.isEmpty()) return false;
        if (Jewelry.isStolen(s) || net.indcomplex.underworld.Hot.is(s)) return true;
        CustomData cd = s.get(DataComponents.CUSTOM_DATA);
        return cd != null && cd.copyTag().getBoolean(TAG);
    }
    static boolean police(Entity e) {
        if (e.getTags().contains("indc_police")) return true;
        String path = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
        return path.contains("police") || path.contains("soldier");
    }
    /** Chance 0..1 that an officer next to this player finds the goods. */
    public static double chance(ServerPlayer p, String nation) {
        Policy pol = Policy.of(nation);
        double c = 0.05 + pol.smugglingRisk() / 100.0 * 0.6 + pol.police() / 100.0 * 0.15;
        if (Hooks.townNight.test(p.serverLevel())) c -= 0.08;
        int esc = 0; for (Player o : p.serverLevel().players()) if (o != p && o.distanceToSqr(p) < 24 * 24) esc++;
        c -= Math.min(2, esc) * 0.04;
        if (p.getVehicle() != null) c -= 0.04;
        return Math.max(0.05, Math.min(0.8, c));
    }
    public static void tick(MinecraftServer s) {
        long gt = s.overworld().getGameTime();
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            if (p.isCreative() || p.isSpectator() || NEXT.getOrDefault(p.getUUID(), 0L) > gt) continue;
            long value = 0; int n = 0;
            for (ItemStack st : p.getInventory().items) if (isBlack(st)) { n += st.getCount(); value += Math.max(100, SecItems.value(st)); }
            if (n == 0) continue;
            boolean near = false;
            for (Entity e : p.serverLevel().getEntities((Entity) null, p.getBoundingBox().inflate(7), x -> x != p && !(x instanceof Player) && police(x))) { if (p.hasLineOfSight(e)) { near = true; break; } }
            if (!near) continue;
            NEXT.put(p.getUUID(), gt + 3600);
            String nat = Hooks.nationAt.at(p.serverLevel(), p.blockPosition());
            if (nat == null) continue;
            if (p.getRandom().nextDouble() >= chance(p, nat)) continue;
            seize(p, nat, value);
        }
    }
    public static void seize(ServerPlayer p, String nat, long value) {
        for (int i = 0; i < p.getInventory().items.size(); i++) if (isBlack(p.getInventory().items.get(i))) p.getInventory().items.set(i, ItemStack.EMPTY);
        long fine = Math.max(200, value / 10); Hooks.charge.charge(p, fine, "Police fine");
        Wanted.raise(p, 1, 0, "police found stolen goods on you");
        Hooks.addStanding.add(p, nat, -4, "caught carrying contraband");
        Nation nn = Nation.get(nat);
        p.sendSystemMessage(Component.literal("An officer searches your bag and finds contraband. Goods seized, fine $" + String.format("%,d", fine) + ".").withStyle(ChatFormatting.RED));
        Hooks.postNews.post(p.serverLevel(), "crime", Component.literal((nn == null ? "Police" : nn.name() + " police") + " caught " + p.getName().getString() + " with stolen or smuggled goods"), p.blockPosition());
    }
}
