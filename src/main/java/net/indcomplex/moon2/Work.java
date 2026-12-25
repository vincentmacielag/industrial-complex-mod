/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.moon2;

import net.indcomplex.moonbase.Base;
import net.indcomplex.space.Kits;
import net.indcomplex.space.OwnerKey;
import net.indcomplex.space.moon.MoonTravel;
import net.indcomplex.space.moon.terrain.MoonTerrain;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** What the right-click does. */
final class Work {
    private Work() {}

    static final int ICE_PER_OXYGEN = 4, PLANT_TICKS = 600, LAB_TICKS = 6000, ICE_MOST = 256;

    private static void say(ServerPlayer p, String s) { p.displayClientMessage(Component.literal(s), false); }

    private static void give(ServerPlayer p, Item item, int n) {
        while (n > 0) {
            ItemStack s = new ItemStack(item, Math.min(n, new ItemStack(item).getMaxStackSize()));
            n -= s.getCount();
            if (!p.getInventory().add(s)) p.drop(s, false);
        }
    }

    static boolean powered(ServerLevel lv, BlockPos pos) {
        if (lv.dimension() != MoonTravel.MOON) return false;
        String owner = Base.ownerNear(lv.getServer(), pos);
        return !owner.isEmpty() && Base.powered(Base.record(lv.getServer(), owner));
    }

    /** turns loaded ice into oxygen for the game time that has passed; no power = the clock waits */
    static void cook(CompoundTag t, long now, boolean power) {
        long since = t.getLong("since");
        int ice = t.getInt("ice");
        if (!power || ice < ICE_PER_OXYGEN || since == 0) { t.putLong("since", now); return; }
        int n = (int) Math.min(ice / ICE_PER_OXYGEN, (now - since) / PLANT_TICKS);
        if (n <= 0) return;
        t.putInt("ice", ice - n * ICE_PER_OXYGEN);
        t.putInt("oxygen", t.getInt("oxygen") + n);
        t.putLong("since", since + (long) n * PLANT_TICKS);
    }

    static void use(ServerPlayer p, BlockPos pos, SiteBlock.Kind kind) {
        if (!Moon2.on()) { say(p, "This is switched off on this server right now."); return; }
        ServerLevel lv = p.serverLevel();
        // on a base, only its people work the machines (what is in them is theirs)
        if (lv.dimension() == MoonTravel.MOON && (kind == SiteBlock.Kind.PLANT || kind == SiteBlock.Kind.LAB)) {
            String near = Base.ownerNear(p.server, pos);
            if (!near.isEmpty() && !OwnerKey.isMember(near, p.getUUID())) { say(p, "That belongs to " + OwnerKey.name(p.server, near) + "."); return; }
        }
        Moon2Data d = Moon2Data.get(p.server);
        String at = Moon2Data.at(lv, pos);
        long now = p.server.overworld().getGameTime();
        ItemStack held = p.getMainHandItem();
        switch (kind) {
            case PLANT -> {
                CompoundTag all = d.bag("plants"), t = all.getCompound(at);
                all.put(at, t);
                boolean power = powered(lv, pos);
                cook(t, now, power);
                if (held.is(Moon2.ICE.get().asItem())) {
                    int n = Math.min(held.getCount(), ICE_MOST - t.getInt("ice"));
                    t.putInt("ice", t.getInt("ice") + n);
                    held.shrink(n);
                }
                int ox = t.getInt("oxygen");
                if (ox > 0) { give(p, Moon2.item(Kits.OXYGEN), ox); t.putInt("oxygen", 0); }
                say(p, "Oxygen plant: " + (ox > 0 ? "you take " + ox + " liquid oxygen. " : "") + t.getInt("ice") + " lunar ice waiting ("
                        + ICE_PER_OXYGEN + " ice make 1 oxygen every " + PLANT_TICKS / 20 + " s)."
                        + (power ? "" : " It only runs on the Moon near a base with a finished solar array."));
                d.setDirty();
            }
            case LAB -> {
                CompoundTag all = d.bag("labs"), t = all.getCompound(at);
                if (t.contains("done")) {
                    long left = t.getLong("done") - now;
                    if (left > 0) { say(p, "Lab: analysis running, " + (left + 1199) / 1200 + " min left."); return; }
                    all.remove(at);
                    give(p, Moon2.REPORT.get(), 1);
                    say(p, "Lab: here is the Sample Report. Atlas Aerospace buys it.");
                } else if (held.is(Moon2.SAMPLE.get())) {
                    CompoundTag busy = d.bag("labBusy");
                    if (busy.getLong(p.getStringUUID()) > now) { say(p, "You already have an analysis running in a lab."); return; }
                    held.shrink(1);
                    t.putLong("done", now + LAB_TICKS);
                    all.put(at, t);
                    busy.putLong(p.getStringUUID(), now + LAB_TICKS);
                    say(p, "Lab: analysing. Come back in " + LAB_TICKS / 1200 + " minutes.");
                } else say(p, "Lab: hold a Lunar Sample and right-click. Get samples on the Moon with a Sample Kit.");
                d.setDirty();
            }
            case CHARGER -> say(p, "Rover charger: park a Planetary Rover within 8 blocks and its battery fills.");
            case FLAG -> {
                CompoundTag t = d.bag("flags").getCompound(at);
                say(p, t.isEmpty() ? "A company flag." : "The flag of " + t.getString("name") + ".");
            }
            case FOOTPRINT -> {
                CompoundTag t = d.bag("feet").getCompound(at);
                say(p, t.isEmpty() ? "A first footprint." : "First footprint of " + t.getString("name") + ": " + t.getString("who") + " stood here on day " + t.getLong("day") + ".");
            }
        }
    }

    static void planted(ServerPlayer p, BlockPos pos) {
        Moon2Data d = Moon2Data.get(p.server);
        // the flag of the company whose claim or base this is, else of the player who plants it
        String owner = p.level().dimension() == MoonTravel.MOON ? Base.ownerNear(p.server, pos) : OwnerKey.of(p.serverLevel(), pos);
        if (owner.isEmpty() || !OwnerKey.isMember(owner, p.getUUID())) owner = "p:" + p.getUUID();
        CompoundTag t = new CompoundTag();
        t.putString("owner", owner);
        t.putString("name", OwnerKey.name(p.server, owner));
        d.bag("flags").put(Moon2Data.at(p.level(), pos), t);
        d.setDirty();
        say(p, "You planted the flag of " + t.getString("name") + ".");
    }

    static void removed(ServerLevel lv, BlockPos pos, SiteBlock.Kind kind) {
        Moon2Data d = Moon2Data.get(lv.getServer());
        String at = Moon2Data.at(lv, pos);
        d.setDirty();
        if (kind == SiteBlock.Kind.FLAG) d.bag("flags").remove(at);
        if (kind == SiteBlock.Kind.PLANT) {
            CompoundTag t = d.bag("plants").getCompound(at);
            drop(lv, pos, Moon2.ICE.get().asItem(), t.getInt("ice"));
            drop(lv, pos, Moon2.item(Kits.OXYGEN), t.getInt("oxygen"));
            d.bag("plants").remove(at);
        }
        if (kind == SiteBlock.Kind.LAB) {
            CompoundTag t = d.bag("labs").getCompound(at);
            if (t.contains("done")) drop(lv, pos, lv.getServer().overworld().getGameTime() >= t.getLong("done") ? Moon2.REPORT.get() : Moon2.SAMPLE.get(), 1);
            d.bag("labs").remove(at);
        }
    }
    private static void drop(ServerLevel lv, BlockPos pos, Item item, int n) {
        while (n > 0) {
            ItemStack s = new ItemStack(item, Math.min(n, new ItemStack(item).getMaxStackSize()));
            n -= s.getCount();
            Block.popResource(lv, pos, s);
        }
    }

    /** Sample Kit on moon ground: one sample from each chunk, once. */
    static void sample(PlayerInteractEvent.RightClickBlock e) {
        if (!e.getItemStack().is(Moon2.SAMPLE_KIT.get()) || e.getHand() != InteractionHand.MAIN_HAND || !(e.getEntity() instanceof ServerPlayer p)) return;
        ServerLevel lv = p.serverLevel();
        var s = lv.getBlockState(e.getPos());
        if (!Moon2.on() || lv.dimension() != MoonTravel.MOON || !(s.is(MoonTerrain.REGOLITH.get()) || s.is(MoonTerrain.ROCK.get()) || s.is(net.indcomplex.space.science.Science.BASALT.get()))) {
            say(p, "Use the Sample Kit on Moon ground.");
            return;
        }
        Moon2Data d = Moon2Data.get(p.server);
        String chunk = Long.toString(new ChunkPos(e.getPos()).toLong());
        if (d.bag("sampled").contains(chunk)) { say(p, "This patch of ground has already been sampled. Walk on a bit."); return; }
        d.bag("sampled").putBoolean(chunk, true);
        d.setDirty();
        give(p, Moon2.SAMPLE.get(), 1);
        say(p, "You bagged a Lunar Sample. Take it to a Lunar Lab.");
    }
}
