/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.crew;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Shops;
import net.indcomplex.machine.Jobs;
import net.indcomplex.space.Flight;
import net.indcomplex.space.Profiles;
import net.indcomplex.space.moon.MoonTravel;
import net.indcomplex.space.moon.terrain.MoonChunkGenerator;
import net.indcomplex.space.moon.terrain.MoonTerrain;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

import java.util.UUID;

/** /indc check moontrip. No player is on a test server: boarding, flying to the Moon, coming home, death and logout are not proved here. */
final class TripCheck {
    private TripCheck() {}

    static void run(Checks.Report r) {
        var s = r.server;
        ServerLevel moon = s.getLevel(MoonTravel.MOON), orbit = s.getLevel(MoonTravel.ORBIT);
        if (!r.check("the moon and orbit dimensions loaded", moon != null && orbit != null)) { r.done(); return; }
        for (String id : new String[] {"crew_capsule", "moon_lander"}) {
            var job = Jobs.get(id);
            if (!r.check(id + " has a machine job", job != null)) continue;
            for (var in : job.inputs()) {
                ItemStack[] is = in.ingredient().getItems();
                r.check(id + " input exists", is.length > 0 && !is[0].is(net.minecraft.world.item.Items.BARRIER) && !is[0].isEmpty(), is.length == 0 ? "none" : is[0]);
            }
            r.check(id + " has a price", net.indcomplex.economy.Prices.base("indcomplex:" + id) > 0, net.indcomplex.economy.Prices.base("indcomplex:" + id));
            r.check(id + " has a buyer", Shops.BUYERS.get("atlas_aerospace").of("indcomplex:" + id, 100) > 0);
        }
        // terrain
        int x = MoonTravel.SITE.getX(), z = MoonTravel.SITE.getZ(), low = 999, high = 0;
        boolean flat = true;
        for (int i = -MoonTravel.FLAT + 2; i < MoonTravel.FLAT - 2; i += 3) flat &= MoonChunkGenerator.height(x + i, z) == MoonTravel.GROUND;
        for (int i = -900; i < 900; i += 3) { int h = MoonChunkGenerator.height(x + i, z + i / 2); low = Math.min(low, h); high = Math.max(high, h); }
        r.check("the landing plain is flat", flat);
        r.check("there are craters and hills", high - low >= 8 && low > 8 && high < 120, low + " to " + high);
        BlockPos at = Places.landingSite(moon);
        r.check("the landing plain is moon ground", moon.getBlockState(MoonTravel.SITE.below()).is(MoonTerrain.REGOLITH.get()), moon.getBlockState(MoonTravel.SITE.below()));
        r.check("the lander stands on it", moon.getBlockState(MoonTravel.LANDER).is(CrewInit.DESCENT.get()));
        Places.landingSite(moon);
        r.check("arriving twice makes one lander", !moon.getBlockState(MoonTravel.LANDER.above()).is(CrewInit.DESCENT.get()));
        r.check("there is room to stand", moon.getBlockState(at).isAir() && moon.getBlockState(at.above()).isAir(), at);
        Places.cabin(orbit);
        r.check("the cabin has a floor, a panel and air", !orbit.getBlockState(Trip.CABIN).isAir()
                && orbit.getBlockState(Trip.CABIN.offset(3, 1, 0)).is(CrewInit.PANEL.get()) && orbit.getBlockState(Trip.CABIN.above()).isAir());
        r.check("outside the cabin is empty", orbit.getBlockState(Trip.CABIN.offset(20, -20, 0)).is(Blocks.AIR));
        // records survive a save, and a Moon trip that never landed gives its propellant back
        TripData d = TripData.get(s);
        UUID who = UUID.randomUUID();
        BlockPos g = new BlockPos(0, -60, 0);
        boolean had = d.gantries.containsKey(g);
        TripData.Gantry gan = d.gantry(g);
        gan.capsule = (CompoundTag) new ItemStack(CrewInit.CAPSULE.get()).save(s.registryAccess());
        gan.oxygen = 7;
        TripData.Away a = new TripData.Away();
        a.phase = TripData.Phase.TRANSIT; a.gantry = g; a.home = new BlockPos(1, 2, 3); a.arriveAt = 99;
        d.away.put(who, a);
        TripData copy = TripData.load(d.save(new CompoundTag(), s.registryAccess()), s.registryAccess());
        r.check("trip records survive a save", copy.away.containsKey(who) && copy.away.get(who).phase == TripData.Phase.TRANSIT
                && copy.away.get(who).home.equals(new BlockPos(1, 2, 3)) && copy.gantries.get(g).oxygen == 7);
        r.check("a gantry hands back what it holds", Trip.contents(s, copy.gantries.get(g)).size() == 2);
        Trip.end(s, who);
        r.check("a Moon trip cut short gives the propellant back", gan.oxygen == 7 + Trip.MOON_OXYGEN && gan.methane == Trip.MOON_METHANE && !d.away.containsKey(who));
        Flight f = new Flight();
        f.profile = Profiles.ORBIT;
        Trip.event(s, f, "liftoff");
        r.check("an empty launch takes nobody", d.away.values().stream().noneMatch(v -> v.flight.equals(f.id)));
        // the Argosy: cabin and hold survive a save and come back, the trip keeps its ship, leaving cleans the pad
        UUID shipId = UUID.randomUUID(), rider = UUID.randomUUID();
        BlockPos g2 = new BlockPos(4, -60, 0), spot = MoonTravel.SITE.offset(4, 0, -22);
        TripData.Gantry big = d.gantry(g2);
        for (int i = 0; i < Trip.ARGOSY_CAPSULES; i++) big.deck.add((CompoundTag) new ItemStack(CrewInit.CAPSULE.get()).save(s.registryAccess()));
        big.hold.setItem(53, new ItemStack(net.minecraft.world.item.Items.BREAD, 64));
        TripData.Away b = new TripData.Away();
        b.phase = TripData.Phase.TRANSIT; b.gantry = g2; b.ship = shipId; b.shipAt = spot;
        b.oxygen = Trip.MOON_OXYGEN * Trip.ARGOSY_FUEL; b.methane = Trip.MOON_METHANE * Trip.ARGOSY_FUEL;
        d.away.put(rider, b);
        TripData two = TripData.load(d.save(new CompoundTag(), s.registryAccess()), s.registryAccess());
        r.check("Argosy cabin, hold and ship survive a save", Trip.fitted(two.gantries.get(g2)) && two.gantries.get(g2).hold.getItem(53).getCount() == 64
                && shipId.equals(two.away.get(rider).ship) && spot.equals(two.away.get(rider).shipAt));
        r.check("the gantry hands back the cabin and the cargo", Trip.contents(s, two.gantries.get(g2)).size() == Trip.ARGOSY_CAPSULES + 1);
        r.check("a crewed Argosy is marked as crewed", Trip.crewAboard(s, shipId));
        r.check("more seats than a Heron", Trip.ARGOSY_SEATS > Trip.SEATS && big.hold.getContainerSize() == 54);
        moon.getChunk(spot);
        moon.setBlock(spot, CrewInit.DESCENT.get().defaultBlockState(), 3);
        net.indcomplex.moon2.Visuals.shellCheck(moon, spot.offset(3, 0, 0), 31);
        Trip.end(s, rider);
        r.check("the last one out takes the ship's hatch and hull away", moon.getBlockState(spot).isAir() && moon.getBlockState(spot.offset(3, 2, 0)).isAir(), moon.getBlockState(spot));
        r.check("a cut Argosy trip gives twice the propellant back", big.oxygen == Trip.MOON_OXYGEN * Trip.ARGOSY_FUEL && big.methane == Trip.MOON_METHANE * Trip.ARGOSY_FUEL
                && !Trip.crewAboard(s, shipId), big.oxygen + " " + big.methane);
        long capsule = net.indcomplex.economy.Prices.base("indcomplex:crew_capsule");
        r.check("Argosy Moon trip price: " + Trip.ARGOSY_CAPSULES + " capsules $" + Trip.ARGOSY_CAPSULES * capsule + ", trip propellant $"
                + (big.oxygen * net.indcomplex.space.Space.OXYGEN_PRICE + big.methane * net.indcomplex.space.Big.METHANE_PRICE)
                + "; Heron capsule $" + capsule + " + lander $" + net.indcomplex.economy.Prices.base("indcomplex:moon_lander"), capsule > 0);
        d.gantries.remove(g2);
        Flight stack = new Flight();
        stack.profile = net.indcomplex.space.Big.ASCENT;
        Trip.event(s, stack, "liftoff");
        r.check("an empty stack launch takes nobody", d.away.values().stream().noneMatch(v -> v.flight.equals(stack.id)));
        var fake = net.neoforged.neoforge.common.util.FakePlayerFactory.get(s.overworld(),
                new com.mojang.authlib.GameProfile(UUID.randomUUID(), "TripTest"));
        r.check("a gantry on unowned land is refused", !Trip.gantry(fake, g, "fit_capsule").isEmpty());
        if (!had) d.gantries.remove(g);
        d.setDirty();
        r.done();
    }
}
