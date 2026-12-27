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
import net.indcomplex.factions.FactionData;
import net.indcomplex.factions.Factions;
import net.indcomplex.factions.Nation;
import net.indcomplex.factions.Policy;
import net.indcomplex.property.PropertyData;
import net.indcomplex.security.Loot;
import net.indcomplex.security.SecBlocks;
import net.indcomplex.security.SecItems;
import net.indcomplex.security.SecuredCrateBlock;
import net.indcomplex.security.Wanted;
import net.indcomplex.townlife.Builder;
import net.indcomplex.townlife.Talk;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;

/** Black Ledger jobs added by the crime module: jewelry heist (crew bonus), truck hijack, smuggling run to a nation at war, tip-off. State: player persistent data "indc_cjob". */
public final class LedgerJobs {
    private LedgerJobs() {}
    static final String K = "indc_cjob";

    public static void init() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> { MinecraftServer s = e.getServer(); if (s.overworld().getGameTime() % 200 == 77) sweep(s);
            if (s.overworld().getGameTime() % 40 == 21) for (ServerPlayer p : s.getPlayerList().getPlayers()) if (!net.indcomplex.moon2.Guards.offEarth(p)) smuggleCheck(p); });
    }
    /** Hijack/runner set pieces (truck, guards, crate, thief) are removed about 4 min after the job's deadline. Saved with the world: after a restart they are still cleaned up. */
    static final class Sweep { BlockPos at; long due; int tries; final List<java.util.UUID> ids = new ArrayList<>(); }
    static final class SweepData extends net.minecraft.world.level.saveddata.SavedData {
        final List<Sweep> list = new ArrayList<>();
        static SweepData get(MinecraftServer s) {
            return s.overworld().getDataStorage().computeIfAbsent(new net.minecraft.world.level.saveddata.SavedData.Factory<>(SweepData::new, SweepData::load, null), "indcomplex_crime_sweeps");
        }
        static SweepData load(CompoundTag t, net.minecraft.core.HolderLookup.Provider pr) {
            SweepData d = new SweepData();
            for (var e : t.getList("l", 10)) { CompoundTag c = (CompoundTag) e; Sweep w = new Sweep(); w.at = BlockPos.of(c.getLong("at")); w.due = c.getLong("due");
                for (var u : c.getList("ids", 11)) w.ids.add(net.minecraft.nbt.NbtUtils.loadUUID(u)); d.list.add(w); }
            return d;
        }
        @Override public CompoundTag save(CompoundTag t, net.minecraft.core.HolderLookup.Provider pr) {
            var l = new net.minecraft.nbt.ListTag();
            for (Sweep w : list) { CompoundTag c = new CompoundTag(); c.putLong("at", w.at.asLong()); c.putLong("due", w.due);
                var ids = new net.minecraft.nbt.ListTag(); for (var u : w.ids) ids.add(net.minecraft.nbt.NbtUtils.createUUID(u)); c.put("ids", ids); l.add(c); }
            t.put("l", l); return t;
        }
    }
    static void addSweep(MinecraftServer s, Sweep w) { SweepData d = SweepData.get(s); d.list.add(w); d.setDirty(); }
    /** Is this one of the guards or cars of a job that will be cleared by its sweep? */
    public static boolean owns(MinecraftServer s, java.util.UUID id) { for (Sweep w : SweepData.get(s).list) if (w.ids.contains(id)) return true; return false; }
    public static int sweepCount(MinecraftServer s) { return SweepData.get(s).list.size(); }
    public static void sweep(MinecraftServer s) { sweep(s, false); }
    /** force = remove all now (test command). */
    public static void sweep(MinecraftServer s, boolean force) {
        long gt = s.overworld().getGameTime(); SweepData d = SweepData.get(s);
        for (var it = d.list.iterator(); it.hasNext(); ) {
            Sweep w = it.next(); if (!force && gt < w.due) continue;
            var lv = s.overworld();
            lv.getChunk(w.at);   // load the chunk, so a crate or truck left from before a restart is found
            for (var u : w.ids) { var en = lv.getEntity(u); if (en != null) en.discard(); }
            if (lv.getBlockState(w.at).getBlock() == SecBlocks.SECURED_CRATE.get()) lv.setBlock(w.at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            if (++w.tries >= 2) { it.remove(); d.setDirty(); }   // first pass loads the chunk, second pass removes what loaded
        }
    }
    static CompoundTag job(ServerPlayer p) { return p.getPersistentData().contains(K) ? p.getPersistentData().getCompound(K) : null; }
    static long hot(ServerPlayer p) { long t = 0; for (ItemStack s : p.getInventory().items) if (!s.isEmpty() && SecItems.isLoot(s)) t += SecItems.value(s); return t; }

    /** Called from Ledger.jobs() just before the "Clean slate" entry. */
    public static void add(Talk.Page pg, ServerPlayer p, int rep) {
        CompoundTag j = job(p);
        if (j != null) {
            String type = j.getString("type");
            long left = Math.max(0, (net.indcomplex.manage.AwayClock.due(p.server, j) - p.serverLevel().getGameTime()) / 1200);
            if (left <= 0 && !type.isEmpty()) { p.getPersistentData().remove(K); j = null; }
        }
        if (j != null) {
            String type = j.getString("type");
            if (type.equals("heist") || type.equals("hijack") || type.equals("runner")) {
                long need = j.getLong("need");
                pg.add("Hand in the haul (need $" + String.format("%,d", need) + " of stolen goods, you carry $" + String.format("%,d", hot(p)) + ")", LedgerJobs::handIn);
            } else if (type.equals("smuggle")) pg.add("(Smuggling run: take the sealed crate to " + j.getString("place") + ", " + Math.max(0, (net.indcomplex.manage.AwayClock.due(p.server, j) - p.serverLevel().getGameTime()) / 1200) + " min left)", Talk::close);
            pg.add("Drop my crime job", pl -> { pl.getPersistentData().remove(K); Talk.next(pl, new Talk.Page("Fine. Walk away. Don't expect a second favour.").add("OK", Talk::close)); });
            return;
        }
        if (rep < 10) return;
        pg.add("Jewelry heist (crew of 2+ pays more)", pl -> start(pl, "heist"));
        pg.add("Truck hijack", pl -> start(pl, "hijack"));
        pg.add("Hunt down a runaway thief", pl -> start(pl, "runner"));
        pg.add("Smuggling run to a war zone", pl -> start(pl, "smuggle"));
        pg.add("Tip-off: where is the syndicate working? ($300)", LedgerJobs::tip);
    }

    static void start(ServerPlayer p, String type) {
        ServerLevel lv = p.serverLevel(); long gt = lv.getGameTime();
        CompoundTag j = new CompoundTag(); j.putString("type", type);
        String msg;
        if (type.equals("heist")) {
            CrimeData.Shop best = null; double bd = 1e18;
            for (CrimeData.Shop s : CrimeData.get(lv.getServer()).shops) { if (s.type.equals("syndicate")) continue; double d = BlockPos.of(s.front).distSqr(p.blockPosition()); if (d < bd) { bd = d; best = s; } }
            j.putLong("need", 3000); j.putLong("dl", gt + 1200L * 25);
            msg = best == null ? "Hit any jewelry store, smash the cases and bring me $3,000 of goods within 25 minutes." : "Hit the " + best.type + " store at " + BlockPos.of(best.front).getX() + " " + BlockPos.of(best.front).getZ() + ". Smash the cases, bring me $3,000 of goods in 25 minutes. Bring a friend: every extra pair of hands adds 30% to my payment. The alarm will go off.";
        } else if (type.equals("runner")) {
            BlockPos at = Events.spot(lv, p, 80, 140);
            if (at == null) { Talk.next(p, new Talk.Page("Nobody to chase right now. Come back later.").add("OK", Talk::close)); return; }
            int g = net.indcomplex.townlife.Builder.ground(lv, at.getX(), at.getZ()); Insurgent th = CrimeEntities.INSURGENT.get().create(lv);
            if (g == Integer.MIN_VALUE || th == null) { Talk.next(p, new Talk.Page("Nobody to chase right now. Come back later.").add("OK", Talk::close)); return; }
            th.moveTo(at.getX() + 0.5, g + 1, at.getZ() + 0.5, 0, 0); th.setup(Insurgent.SYNDICATE, "thief", new BlockPos(at.getX(), g + 1, at.getZ())); th.addTag("loaded");
            th.finalizeSpawn(lv, lv.getCurrentDifficultyAt(th.blockPosition()), net.minecraft.world.entity.MobSpawnType.EVENT, null); lv.addFreshEntity(th);
            Sweep sw = new Sweep(); sw.at = at; sw.due = gt + 1200L * 29; sw.ids.add(th.getUUID()); addSweep(lv.getServer(), sw);
            j.putLong("need", 2000); j.putLong("dl", gt + 1200L * 25);
            msg = "One of our runners skipped town with a bag of stolen goods. He is around " + at.getX() + " " + at.getZ() + ". Bring me at least $2,000 of the loot within 25 minutes.";
        } else if (type.equals("hijack")) {
            BlockPos at = Events.spot(lv, p, 90, 150);
            if (at == null) { Talk.next(p, new Talk.Page("Nothing worth hitting around here right now. Come back later.").add("OK", Talk::close)); return; }
            lv.setBlock(at, SecBlocks.SECURED_CRATE.get().defaultBlockState().setValue(SecuredCrateBlock.KIND, Loot.CrateKind.CASH).setValue(SecuredCrateBlock.FACING, Direction.SOUTH), 3);
            Sweep sw = new Sweep(); sw.at = at; sw.due = gt + 1200L * 29;
            try { var v = Hooks.spawnVehicle.spawn(lv, at.offset(3, 0, 0), "pickup_truck", "ironclad", false); if (v != null) sw.ids.add(v.getUUID()); } catch (Exception ignored) { }
            for (int i = 0; i < 2; i++) try { var g = net.indcomplex.security.LooseGuards.spawn(lv, at.offset(-2 + i * 4, 0, 3), "hijack"); if (g != null) sw.ids.add(g.getUUID()); } catch (Exception ignored) { }
            addSweep(lv.getServer(), sw);
            j.putLong("need", 1500); j.putLong("dl", gt + 1200L * 25);
            msg = "A cash truck is parked at " + at.getX() + " " + at.getZ() + " with Ironclad guards. Cut the crate open (bolt cutters), grab the money and bring me $1,500 within 25 minutes.";
        } else {
            List<String> ids = new ArrayList<>();
            for (String a : Nation.ALL.keySet()) for (String b : Nation.ALL.keySet()) if (!a.equals(b) && Factions.atWar(a, b) && !ids.contains(a)) ids.add(a);
            if (ids.isEmpty()) ids.addAll(Nation.ALL.keySet());
            FactionData fd = FactionData.get(lv.getServer().overworld()); FactionData.Site best = null; double bd = 1e18;
            for (String id : ids) { FactionData.Site s = fd.capital(id); if (s == null) continue; double d = new BlockPos(s.x(), s.y(), s.z()).distSqr(p.blockPosition()); if (d < bd) { bd = d; best = s; } }
            if (best == null) { Talk.next(p, new Talk.Page("No buyer is ready. Come back later.").add("OK", Talk::close)); return; }
            double dist = Math.sqrt(bd);
            long pay = 1500 + (long) (dist * 1.2);
            j.putLong("dl", gt + (long) ((dist / 3.0 + 240) * 20)); j.putLong("pay", pay); j.putInt("x", best.x()); j.putInt("z", best.z()); net.indcomplex.manage.AwayClock.mark(p.server, p.getUUID(), j); j.putString("nation", best.nation()); j.putString("place", Nation.get(best.nation()).name());
            ItemStack pk = new ItemStack(net.indcomplex.townlife.Ledger.PACKAGE.get());
            pk.set(DataComponents.CUSTOM_NAME, Component.literal("Contraband for " + Nation.get(best.nation()).name()).withStyle(ChatFormatting.RED));
            if (!p.getInventory().add(pk)) p.drop(pk, false);
            msg = Nation.get(best.nation()).name() + " is at war and needs guns. Carry this crate to their capital at " + best.x() + " " + best.z() + " and walk up to the gate. $" + String.format("%,d", pay) + " on arrival (" + Policy.of(best.nation()).smugglingRisk() + "% chance border guards catch you, then you lose the money and get wanted).";
        }
        p.getPersistentData().put(K, j);
        Talk.next(p, new Talk.Page(msg).add("On it", Talk::close));
    }

    static void handIn(ServerPlayer p) {
        CompoundTag j = job(p);
        if (j == null) { Talk.close(p); return; }
        long need = j.getLong("need"), have = hot(p);
        if (have < need) { Talk.next(p, new Talk.Page("That's $" + String.format("%,d", have) + ". I said $" + String.format("%,d", need) + ". Go back.").add("OK", Talk::close)); return; }
        long total = 0;
        for (ItemStack s : p.getInventory().items) if (!s.isEmpty() && SecItems.isLoot(s) && !net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).getPath().equals("cash_bundle")) { total += SecItems.value(s); s.setCount(0); }
        long cash = have - total;
        for (ItemStack s : p.getInventory().items) if (!s.isEmpty() && SecItems.isLoot(s)) { s.setCount(0); }
        int crew = 0;
        for (ServerPlayer o : p.serverLevel().players()) if (o != p && o.distanceToSqr(p) < 40 * 40) crew++;
        crew = Math.min(crew, 2);
        long pay = Math.round((total + cash) * (0.9 + 0.3 * crew));
        Hooks.deposit.deposit(p, pay, "Ledger job");
        net.indcomplex.IndComplex.LOG.info("crime: ledger job {} paid ${}", j.getString("type"), pay);
        if (crew > 0) for (ServerPlayer o : p.serverLevel().players()) if (o != p && o.distanceToSqr(p) < 40 * 40) Hooks.deposit.deposit(o, Math.round(pay * 0.3), "Ledger crew share");
        p.getPersistentData().remove(K);
        Talk.next(p, new Talk.Page("Clean work. $" + String.format("%,d", pay) + (crew > 0 ? " (crew bonus +" + 30 * crew + "%, your crew gets a cut)" : "") + ".").add("Thanks", Talk::close));
    }

    static void tip(ServerPlayer p) {
        if (!Hooks.charge.charge(p, 300, "Ledger tip-off")) { Talk.next(p, new Talk.Page("Information costs $300.").add("OK", Talk::close)); return; }
        CrimeData.Shop h = Shops.unknownNearest(p);
        String m;
        if (h != null) { Shops.learn(p, h); m = "Look for a black door with a red diamond. It's now on your list."; }
        else if (Events.active != null) { BlockPos c = Events.active.centre; m = "Something is going down right now near " + c.getX() + " " + c.getZ() + "."; }
        else { m = "Quiet for now. " + Events.status() + "."; }
        Talk.next(p, new Talk.Page(m).add("Thanks", Talk::close));
    }

    static void smuggleCheck(ServerPlayer p) {
        CompoundTag j = job(p);
        if (j == null || !j.getString("type").equals("smuggle")) return;
        if (p.serverLevel().getGameTime() > net.indcomplex.manage.AwayClock.due(p.server, j)) { p.getPersistentData().remove(K); p.sendSystemMessage(Component.literal("Smuggling run failed: too late.").withStyle(ChatFormatting.RED)); return; }
        if (p.distanceToSqr(j.getInt("x"), p.getY(), j.getInt("z")) > 30 * 30) return;
        boolean has = false;
        for (ItemStack s : p.getInventory().items) if (!s.isEmpty() && s.is(net.indcomplex.townlife.Ledger.PACKAGE.get())) { s.setCount(0); has = true; break; }
        if (!has) { p.getPersistentData().remove(K); return; }
        String nat = j.getString("nation");
        p.getPersistentData().remove(K);
        if (p.getRandom().nextInt(100) < Policy.of(nat).smugglingRisk()) {
            Wanted.raise(p, 2, 1, "you were caught smuggling"); Hooks.addStanding.add(p, nat, -8, "caught smuggling"); net.indcomplex.IndComplex.LOG.info("crime: ledger job smuggle caught at {}", nat);
            p.sendSystemMessage(Component.literal("Border guards found the crate! You lost the pay and you're wanted.").withStyle(ChatFormatting.RED));
        } else {
            long pay = j.getLong("pay"); Hooks.deposit.deposit(p, pay, "Smuggling run"); net.indcomplex.IndComplex.LOG.info("crime: ledger job smuggle paid ${}", pay);
            p.sendSystemMessage(Component.literal("Crate delivered, nobody noticed. $" + String.format("%,d", pay) + ".").withStyle(ChatFormatting.GREEN));
        }
    }
}
