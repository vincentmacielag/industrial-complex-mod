/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.desert;

import net.indcomplex.core.Hooks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/** How the places feel about each player: easy to anger, slow to calm. Hostile = fighters shoot, stalls refuse. */
final class Temper {
    private Temper() {}
    static final long ANGER = 12000L;   // 10 min
    static final Map<UUID, Long> HOSTILE = new HashMap<>(), PEACE = new HashMap<>(), SEEN_TRADE = new HashMap<>();
    static final Map<UUID, Integer> AIM = new HashMap<>();
    static final Pattern GUN = Pattern.compile("indcomplex:(service_pistol|heavy_revolver|smg|carbine|assault_rifle|battle_rifle|marksman_rifle|bolt_sniper|shotgun|light_machine_gun|rail_rifle|bullpup_rifle|anti_materiel_rifle|grenade_launcher|combat_shotgun|minigun|manpads|heavy_mg_50cal|rpg_launcher|missile_launcher|gun|guard_rifle)");

    static boolean hostile(ServerPlayer p) { Long t = HOSTILE.get(p.getUUID()); return t != null && t > p.server.getTickCount(); }
    static boolean peaceful(ServerPlayer p) { Long t = PEACE.get(p.getUUID()); return t != null && t > p.server.getTickCount(); }

    static void provoke(ServerPlayer p, String why, boolean grave) {
        if (p.isCreative() || p.isSpectator()) return;
        if (!grave && peaceful(p)) return;
        boolean was = hostile(p);
        HOSTILE.put(p.getUUID(), (long) p.server.getTickCount() + ANGER);
        if (grave) PEACE.remove(p.getUUID());
        if (!was) p.sendSystemMessage(Component.literal("The Dust Reckoning has marked you (" + why + "). Fighters will shoot, stalls will not deal.").withStyle(ChatFormatting.RED));
    }
    static void peace(ServerPlayer p, long ticks, String msg) {
        HOSTILE.remove(p.getUUID()); PEACE.put(p.getUUID(), p.server.getTickCount() + ticks);
        p.sendSystemMessage(Component.literal(msg).withStyle(ChatFormatting.GREEN));
    }

    static boolean isResident(Entity e) { return e != null && e.getTags().contains(Ents.T_ALL) && (e.getTags().contains(Ents.T_FIGHT) || e.getTags().contains(Ents.T_TRADER)); }
    static ServerPlayer playerOf(Entity src) {
        if (src instanceof ServerPlayer sp) return sp;
        if (src instanceof Projectile pr && pr.getOwner() instanceof ServerPlayer sp) return sp;
        return null;
    }

    static void init() {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (!(e.getEntity().level() instanceof ServerLevel) || !isResident(e.getEntity())) return;
            ServerPlayer p = playerOf(e.getSource().getEntity());
            if (p != null) provoke(p, "you hurt one of them", true);
        });
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer pl) { HOSTILE.remove(pl.getUUID()); return; }   // dying clears the grudge
            if (!(e.getEntity().level() instanceof ServerLevel lv)) return;
            ServerPlayer p = playerOf(e.getSource().getEntity());
            if (p == null) return;
            if (isResident(e.getEntity())) provoke(p, "you killed one of them", true);
            else if (e.getEntity().getTags().contains(Ents.T_RAID)) Raids.raiderKilled(lv, p, e.getEntity());
        });
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || !(p.level() instanceof ServerLevel lv)) return;
            if (!(lv.getBlockEntity(e.getPos()) instanceof BaseContainerBlockEntity)) return;
            DesertData.Site s = Desert.nearest(DesertData.get(p.server), p, 100);
            if (s == null) return;
            for (Entity r : lv.getEntities((Entity) null, p.getBoundingBox().inflate(14), Temper::isResident)) { provoke(p, "you went through their things", false); return; }
        });
    }

    /** Once a second per player. */
    static void tick(MinecraftServer s, long now) {
        DesertData d = DesertData.get(s);
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            if (!(p.level() instanceof ServerLevel lv) || lv != s.overworld()) continue;
            DesertData.Site site = Desert.nearest(d, p, 110);
            if (site == null) { AIM.remove(p.getUUID()); continue; }
            boolean inside = Math.abs(p.getX() - site.pos.getX()) < site.radius() + 8 && Math.abs(p.getZ() - site.pos.getZ()) < site.radius() + 8;
            // 1. pointing a gun at them
            ItemStack held = p.getMainHandItem();
            boolean gun = GUN.matcher(BuiltInRegistries.ITEM.getKey(held.getItem()).toString()).matches();
            boolean aimed = false;
            if (gun) {
                Vec3 eye = p.getEyePosition(), look = p.getViewVector(1f);
                for (Entity r : lv.getEntities((Entity) null, p.getBoundingBox().inflate(14), Temper::isResident)) {
                    Vec3 to = r.getEyePosition().subtract(eye);
                    if (to.length() < 0.5) continue;
                    if (look.dot(to.normalize()) > 0.97) { aimed = true; break; }
                }
            }
            if (aimed) { int n = AIM.merge(p.getUUID(), 1, Integer::sum); if (n >= 2) provoke(p, "you aimed a gun at them", false); } else AIM.remove(p.getUUID());
            if (inside) {
                // 2. the nation fighting them: its armor, its flag, its vehicle, or a friendly standing with it
                String en = d.warNation;
                boolean marked = false; String why = "";
                for (EquipmentSlot sl : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
                    String id = BuiltInRegistries.ITEM.getKey(p.getItemBySlot(sl).getItem()).getPath();
                    if (id.contains(en) || id.equals("flag_" + en)) { marked = true; why = "you wear the enemy's colours"; }
                }
                if (p.getVehicle() instanceof net.indcomplex.vehicles.VehicleBase vb && en.equals(vb.faction())) { marked = true; why = "you rode in on the enemy's vehicle"; }
                if (!marked) {
                    int st = Hooks.standing.get(p, en);
                    Long seen = SEEN_TRADE.get(p.getUUID());
                    if (st >= 30 && (seen == null || seen < now)) { marked = true; why = "you deal openly with their enemy"; SEEN_TRADE.put(p.getUUID(), now + 6000L); }
                }
                if (marked) provoke(p, why, false);
            }
            // 3. expiry
            Long until = HOSTILE.get(p.getUUID());
            if (until != null && until <= now) { HOSTILE.remove(p.getUUID()); p.sendSystemMessage(Component.literal("The Dust Reckoning has cooled off. Watch yourself.").withStyle(ChatFormatting.YELLOW)); }
            // 4. fighters act on it
            for (Entity f : lv.getEntities((Entity) null, p.getBoundingBox().inflate(48), x -> x.getTags().contains(Ents.T_FIGHT) && x instanceof Mob)) {
                Mob m = (Mob) f;
                if (hostile(p)) { if (m.getTarget() == null || !m.getTarget().isAlive()) m.setTarget(p); }
                else if (m.getTarget() == p) m.setTarget(null);
            }
        }
    }
}
