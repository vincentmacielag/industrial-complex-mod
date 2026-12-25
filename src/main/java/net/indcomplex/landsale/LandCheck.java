/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.landsale;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Bank;
import net.indcomplex.map.NationMap;
import net.indcomplex.property.Claim;
import net.indcomplex.property.LandDeedItem;
import net.indcomplex.property.LotPrice;
import net.indcomplex.property.PropertyData;
import net.indcomplex.world.NoStructures;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class LandCheck {
    private LandCheck() {}

    public static void run(Checks.Report r) {
        ServerLevel ow = r.server.overworld();
        if (!Land.on()) { r.check("land: switched off in the config, nothing to check", true); return; }
        ServerPlayer one = player(ow, "land-one"), two = player(ow, "land-two");
        PropertyData d = PropertyData.get(ow);
        LandData data = LandData.get(r.server);
        int deeds = d.deeds.size(), parcels = data.all().size(), firstId = d.nextDeed;
        long had1 = Hooks.balance.balance(one), had2 = Hooks.balance.balance(two);
        try {
            trade(r, ow, d, one, two);
            refusals(r, ow, d, data, one);
        } finally {
            for (Claim c : new ArrayList<>(d.deeds)) if (c.id >= firstId && (one.getUUID().equals(c.owner) || two.getUUID().equals(c.owner))) { d.deeds.remove(c); data.remove(c.id); }
            d.setDirty();
            NoStructures.changed();
            money(one, had1); money(two, had2);
        }
        r.check("land: check left no claim or parcel behind", d.deeds.size() == deeds && data.all().size() == parcels, d.deeds.size() + "/" + deeds + " " + data.all().size() + "/" + parcels);
        r.check("land: check left no money behind", Hooks.balance.balance(one) == had1 && Hooks.balance.balance(two) == had2);
        prices(r);
        saves(r);
    }

    private static void trade(Checks.Report r, ServerLevel ow, PropertyData d, ServerPlayer one, ServerPlayer two) {
        money(one, 5_000_000); money(two, 5_000_000);
        Area spot = null;
        BlockPos town = Hooks.townCenter.get(ow);
        search:
        for (int[] o : new int[][]{{1500, 1500}, {-1500, 1500}, {1500, -1500}, {-1500, -1500}, {3000, 0}, {0, 3000}, {-3000, 0}, {0, -3000}, {4500, 4500}, {-4500, -4500}})
            for (Area a : Land.findFree(one, LandSize.S, town.offset(o[0], 0, o[1]), true).spots())
                if (Land.quote(ow, one.getUUID(), LandSize.S, a.cx(), a.cz(), one, true).ok()) { spot = a; break search; }
        if (!r.check("land: a free small parcel is found and can be quoted", spot != null)) return;
        BlockPos box = new BlockPos(spot.cx(), ow.getMaxBuildHeight() - 3, spot.cz());
        ow.getChunk(box);
        ow.setBlock(box, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState(), 2);
        Area chested = spot;
        var found = Land.findFree(one, LandSize.S, new BlockPos(spot.cx(), 0, spot.cz()), true);
        r.check("land: find free land leaves out a square with a chest, like the price check", !found.spots().contains(chested)
                && !Land.quote(ow, one.getUUID(), LandSize.S, spot.cx(), spot.cz(), one, true).ok(), found.spots().toString());
        ow.removeBlock(box, false);
        LandQuote q = Land.quote(ow, one.getUUID(), LandSize.S, spot.cx(), spot.cz(), one, true);
        long b1 = Hooks.balance.balance(one), b2 = Hooks.balance.balance(two);
        var first = Land.buy(one, LandSize.S, spot.cx(), spot.cz(), q.price(), true);
        var second = Land.buy(two, LandSize.S, spot.cx(), spot.cz(), q.price(), true);
        r.check("land: the first of two buyers gets it and pays exactly the price", first.ok() && b1 - Hooks.balance.balance(one) == q.price(), first.say());
        r.check("land: the second buyer of the same land is refused and keeps his money", !second.ok() && Hooks.balance.balance(two) == b2, second.say());
        var screen = LandNet.quoted(one, LandSize.S, spot.cx(), spot.cz());
        r.check("land: a quote on his own square keeps the list of his parcels for the screen", !screen.getList("mine", net.minecraft.nbt.Tag.TAG_COMPOUND).isEmpty() && screen.getBoolean("own"), screen.getList("mine", net.minecraft.nbt.Tag.TAG_COMPOUND).size());
        Claim c = null;
        for (Claim x : d.deeds) if (one.getUUID().equals(x.owner) && Area.of(x).equals(spot)) c = x;
        if (!r.check("land: a parcel is one deed claim with its facts", c != null && Land.isParcel(ow, c) && c.paid == q.price())) return;
        r.check("land: selling back gives less than was paid", d.sellBack(c) < c.paid && d.sellBack(c) == q.sellBack(), d.sellBack(c) + " of " + c.paid);
        r.check("land: a normal deed may not be laid on another's parcel", Overlap.deed(ow, c.x0 >> 4, c.z0 >> 4, two.getUUID()) != null);
        r.check("land: the owner may still deed on his own parcel", Overlap.deed(ow, c.x0 >> 4, c.z0 >> 4, one.getUUID()) == null);
        r.check("land: an empty parcel pays power for one chunk only", ParcelPower.fee(c) == ParcelPower.empty(spot) || !net.indcomplex.hq.HqConfig.footprintPower(), ParcelPower.fee(c));
        says(r, "claim", Overlap.rules(ow, LandSize.S, spot, two.getUUID(), false));
        says(r, "own", Overlap.rules(ow, LandSize.S, spot, one.getUUID(), false));
        says(r, "neighbour", Overlap.rules(ow, LandSize.S, new Area(spot.x1() + 9, spot.z0(), spot.x1() + 104, spot.z1()), two.getUUID(), false));
    }

    private static void refusals(Checks.Report r, ServerLevel ow, PropertyData d, LandData data, ServerPlayer p) {
        BlockPos town = Hooks.townCenter.get(ow);
        says(r, "spawn", Overlap.rules(ow, LandSize.S, LandSize.S.at(town.getX(), town.getZ()), p.getUUID(), false));
        says(r, "edge", Overlap.rules(ow, LandSize.S, LandSize.S.at(40_000_000, 0), p.getUUID(), false));
        Area a = LandSize.S.at(9000, 9000);
        Hooks.reservedAreas.add(a.box());
        try { says(r, "planned", Overlap.hard(ow, a, p.getUUID())); }
        finally { Hooks.reservedAreas.remove(a.box()); }

        money(p, 0);
        says(r, "money", Land.quote(ow, p.getUUID(), LandSize.L, 9000, -9000, p, true).refusals());
        for (int i = 0; i < Land.MAX_PARCELS; i++) {
            Claim c = new Claim(Claim.Kind.DEED, d.nextDeed++);
            c.x0 = c.x1 = 20_000_000 + i * 32; c.z0 = c.z1 = 20_000_000; c.owner = p.getUUID(); c.ownerName = "land check"; c.biz = "";
            d.deeds.add(c);
            data.put(new Parcel(c.id, "", LandSize.S, false, 0));
        }
        says(r, "limit", Land.quote(ow, p.getUUID(), LandSize.S, 9000, -9000, p, true).refusals());

        // a chest of somebody else's: put into thin air and taken away again
        BlockPos at = new BlockPos(a.cx(), ow.getMaxBuildHeight() - 3, a.cz());
        if (ow.getBlockState(at).isAir()) {
            ow.setBlock(at, Blocks.CHEST.defaultBlockState(), 2);
            try { r.check("land: a chest on the ground is seen", ChunkLook.forSale(ow, a, q -> false, true).hits().contains(at)); }
            finally { ow.setBlock(at, Blocks.AIR.defaultBlockState(), 2); }
        }

        NationMap map = NationMap.of(ow);
        if (map == null) return;
        for (var s : map.sites) if (s.kind().equals("capital")) { says(r, "town", Overlap.rules(ow, LandSize.S, LandSize.S.at(s.x(), s.z()), p.getUUID(), false)); break; }
        if (!map.roads.isEmpty()) { int[] pt = map.roads.get(0).pts()[0]; says(r, "road", Overlap.rules(ow, LandSize.S, LandSize.S.at(pt[0], pt[1]), p.getUUID(), false)); }
        if (!map.rails.isEmpty()) { int[] pt = map.rails.get(0).pts()[0]; says(r, "rail", Overlap.rules(ow, LandSize.S, LandSize.S.at(pt[0], pt[1]), p.getUUID(), false)); }
        search:
        for (int x = -12000; x < 12000; x += 500) for (int z = -12000; z < 12000; z += 500) {
            Area w = LandSize.S.at(x, z);
            if (Overlap.water(ow, map, w) > 0.9) { says(r, "water", Overlap.rules(ow, LandSize.S, w, p.getUUID(), false)); break search; }
        }
    }

    /** The refusal with this code is there and is one sentence with its coordinates. */
    private static void says(Checks.Report r, String code, List<Refusal> no) {
        String say = null;
        for (Refusal x : no) if (x.code().equals(code)) say = x.say();
        r.check("land: refusal \"" + code + "\" is one sentence with coordinates", say != null && say.endsWith(".") && say.matches(".*-?\\d+.*"), say == null ? no : say);
    }

    private static void prices(Checks.Report r) {
        price(r, "S neutral inland 2000 out", 36, 2000, LandSize.S, "", false, 0, 9000);
        price(r, "M Saltmarsh coast 2000 out", 144, 2000, LandSize.M, "saltmarsh", true, 0, 39000);
        price(r, "M Ostrand coast 800 out", 144, 800, LandSize.M, "ostrand", true, 0, 275500);
        price(r, "L Kaldera 2000 out standing 50", 361, 2000, LandSize.L, "kaldera", false, 50, 77000);
    }
    private static void price(Checks.Report r, String what, int chunks, int far, LandSize size, String nation, boolean coast, int standing, long want) {
        long got = LandNumbers.price(chunks, LandDeedItem.landPrice(far), size.factor, LotPrice.nation(nation), coast, standing);
        r.check("land: price " + what, got == want, got + " wanted " + want);
    }

    private static void saves(Checks.Report r) {
        r.check("land: a save without parcels loads", LandData.load(new CompoundTag(), r.server.registryAccess()).all().isEmpty());
        LandData d = new LandData();
        Parcel p = new Parcel(7, "ostrand", LandSize.M, true, 123);
        d.put(p);
        r.check("land: parcel facts survive save and load", p.equals(LandData.load(d.save(new CompoundTag(), r.server.registryAccess()), r.server.registryAccess()).parcel(7)));
    }

    private static ServerPlayer player(ServerLevel lv, String name) {
        return FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes(("indc-" + name).getBytes()), name));
    }
    /** Sets a stand-in player's money. */
    private static void money(ServerPlayer p, long want) {
        long has = Hooks.balance.balance(p);
        if (has < want) Bank.deposit(p, want - has, "land check");
        else if (has > want) Hooks.charge.charge(p, has - want, "land check");
    }
}
