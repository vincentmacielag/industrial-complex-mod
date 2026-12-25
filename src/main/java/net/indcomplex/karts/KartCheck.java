/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.karts;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Shops;
import net.indcomplex.economy.Catalog;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Jobs;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import java.util.*;
import java.util.function.Consumer;

/** /indc check karts: no player needed. Builds a small track high above spawn and removes it again. */
final class KartCheck {
    private KartCheck() {}

    static void run(Checks.Report r) {
        ServerLevel level = r.server.overworld();
        long day = net.indcomplex.core.Days.of(level);

        if (!Karts.on()) {
            r.check("karts are switched off on this server, nothing to check", true);
            r.done();
            return;
        }

        BlockPos spawn = level.getSharedSpawnPos();
        BlockPos base = new BlockPos(spawn.getX(), level.getMaxBuildHeight() - 12, spawn.getZ());
        level.getChunkAt(base);
        level.getChunkAt(base.offset(12, 0, 4));
        Map<BlockPos, BlockState> before = new LinkedHashMap<>();
        for (BlockPos q : BlockPos.betweenClosed(base.offset(-2, -1, -2), base.offset(14, 2, 4))) before.put(q.immutable(), level.getBlockState(q));
        TrackData data = TrackData.get(r.server);
        String key = TrackData.key(level, base.offset(0, 0, 3));
        List<KartEntity> made = new ArrayList<>();
        try {
            for (BlockPos q : before.keySet()) level.setBlock(q, q.getY() == base.getY() - 1 ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
            // item loss and doubling first
            pickUp(r, level, base, made, false);
            pickUp(r, level, base, made, true);
            restart(r, level, base, made, false);
            restart(r, level, base, made, true);
            place(r, level, base, made, false);
            place(r, level, base, made, true);
            prices(r, day);
            BlockPos slab = base.offset(12, 0, -2);
            level.setBlock(slab, Blocks.SMOOTH_STONE_SLAB.defaultBlockState(), 2);
            r.check("a timing strip cannot go on a bottom slab", !Karts.STRIP.get().defaultBlockState().canSurvive(level, slab.above()));
            charge(r, level, base.offset(12, 0, 2), made);
            laps(r, level, base, data, key);
        } finally {
            for (KartEntity k : made) k.discard();
            data.forget(key);
            for (var e : before.entrySet()) level.setBlock(e.getKey(), e.getValue(), 2);
            for (ItemEntity it : level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(16, 4, 8),
                    i -> Karts.ITEM_IDS.stream().anyMatch(id -> i.getItem().is(Karts.item(id))))) it.discard();
        }
        r.done();
    }

    private static void prices(Checks.Report r, long day) {
        for (String id : Karts.ITEM_IDS) {
            String full = "indcomplex:" + id;
            r.check(id + " is registered", Karts.item(id) != net.minecraft.world.item.Items.AIR);
            r.check(id + " has a machine job", Jobs.all().stream().anyMatch(j -> j.id().equals(id)));
            r.check(id + " has a price", Prices.base(full) > 0);
            r.check(id + " is sold by the dealer", Catalog.unit(Karts.DEALER, full, day, 1) > 0);
        }
        for (var j : Jobs.all()) {
            if (!Karts.ITEM_IDS.contains(j.id())) continue;
            for (var in : j.inputs()) {
                boolean ok = in.ingredient().getItems().length > 0 && !in.ingredient().getItems()[0].is(net.minecraft.world.item.Items.AIR);
                r.check("every input of " + j.id() + " exists", ok);
            }
        }
        for (String id : List.of("go_kart", "electric_kart")) {
            String full = "indcomplex:" + id;
            // the raw numbers: Catalog.unit already lifts the ask above every bid, so it could never fail
            double list = Prices.base(full), bid = Prices.topBid(full, day);
            r.check("a bought " + id + " cannot be sold back at a profit", bid < list * Karts.DEALER_MARKUP, "list " + list + " bid " + bid);
            r.check("the dealer marks " + id + " up by a quarter", Catalog.markup(Karts.DEALER, full, day) == Karts.DEALER_MARKUP);
            var maker = Shops.BUYERS.get(Karts.MAKER);
            r.check("Meridian pays 0.88 for " + id, maker != null && maker.of(full, day) == Karts.MAKER_PAYS);
        }
    }

    /** a parked kart is saved with the world and loaded again with the same health, fuel and damage */
    private static void restart(Checks.Report r, ServerLevel level, BlockPos base, List<KartEntity> made, boolean electric) {
        String name = electric ? "electric kart" : "gas kart";
        KartEntity k = spawn(level, Vec3.atBottomCenterOf(base), electric, made);
        k.setHealth(13);
        k.setFuel(k.tank() * 0.625f);
        k.setDmg(1);
        CompoundTag saved = k.saveWithoutId(new CompoundTag());
        k.discard();
        KartEntity again = (electric ? Karts.ELECTRIC.get() : Karts.GAS.get()).create(level);
        again.load(saved);
        r.check(name + " keeps health, fuel and damage over a save and load",
                again.health() == 13 && Math.abs(again.fuel() - k.tank() * 0.625f) < 0.01f && again.dmg() == 1,
                again.health() + " " + again.fuel() + " " + again.dmg());
    }

    /** the real right click with the item: one kart appears and the item is used up */
    private static void place(Checks.Report r, ServerLevel level, BlockPos base, List<KartEntity> made, boolean electric) {
        String name = electric ? "electric kart" : "gas kart";
        KartItem item = (electric ? Karts.ELECTRIC_ITEM : Karts.GAS_ITEM).get();
        ItemStack st = new ItemStack(item);
        KartEntity source = (electric ? Karts.ELECTRIC.get() : Karts.GAS.get()).create(level);
        source.setFuel(source.tank() * 0.25f);
        source.stampHealth(st, 11);
        ServerPlayer p = FakePlayerFactory.getMinecraft(level);
        boolean creative = p.getAbilities().instabuild;
        p.getAbilities().instabuild = false;
        p.getInventory().clearContent();
        p.moveTo(base.getX() + 4.5, base.getY(), base.getZ() + 0.5, 0, 90);   // looking straight down
        p.setItemInHand(InteractionHand.MAIN_HAND, st);
        List<KartEntity> joined = new ArrayList<>();
        Consumer<EntityJoinLevelEvent> seen = e -> { if (e.getEntity() instanceof KartEntity k) joined.add(k); };
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, seen);
        try {
            item.use(level, p, InteractionHand.MAIN_HAND);
        } finally {
            NeoForge.EVENT_BUS.unregister(seen);
            made.addAll(joined);
        }
        int left = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++)
            if (p.getInventory().getItem(i).is(item)) left += p.getInventory().getItem(i).getCount();
        r.check(name + " placing makes one kart and uses up the item", joined.size() == 1 && left == 0, joined.size() + " karts " + left + " items");
        r.check(name + " is placed with the health and fuel of the item", joined.size() == 1 && joined.get(0).health() == 11
                && Math.abs(joined.get(0).fuel() - source.tank() * 0.25f) < 0.01f);
        for (KartEntity k : joined) k.discard();
        p.getInventory().clearContent();
        p.getAbilities().instabuild = creative;
    }

    private static KartEntity spawn(ServerLevel level, Vec3 at, boolean electric, List<KartEntity> made) {
        KartEntity k = (electric ? Karts.ELECTRIC.get() : Karts.GAS.get()).create(level);
        k.moveTo(at.x, at.y, at.z, 0, 0);
        level.addFreshEntity(k);
        made.add(k);
        return k;
    }

    /** fuel and damage go into the item on pick up and come back on placing */
    private static void pickUp(Checks.Report r, ServerLevel level, BlockPos base, List<KartEntity> made, boolean electric) {
        String name = electric ? "electric kart" : "gas kart";
        KartEntity k = spawn(level, Vec3.atBottomCenterOf(base), electric, made);
        r.check(name + " has a full tank when new", k.fuel() == k.tank(), k.fuel());
        r.check(name + (electric ? " takes no fuel" : " takes fuel"), k.takesFuel() != electric);
        k.setFuel(k.tank() * 0.375f);
        k.setHealth(17);
        ServerPlayer p = FakePlayerFactory.getMinecraft(level);
        p.getInventory().clearContent();
        k.pickUp(p);
        ItemStack got = ItemStack.EMPTY;
        int count = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.is(k.vehicleItem())) { got = s; count += s.getCount(); }
        }
        r.check(name + " packs up into exactly one item", count == 1 && k.isRemoved(), count);
        KartEntity again = (electric ? Karts.ELECTRIC.get() : Karts.GAS.get()).create(level);
        p.getInventory().clearContent();
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, got);
        again.onPlaced(p);
        r.check(name + " keeps its fuel through pick up and place", Math.abs(again.fuel() - k.tank() * 0.375f) < 0.01f, again.fuel());
        r.check(name + " keeps its hull health", net.indcomplex.vehicles.VehicleItem.storedHealth(got) == 17);
        p.getInventory().clearContent();
    }

    private static void charge(Checks.Report r, ServerLevel level, BlockPos at, List<KartEntity> made) {
        KartEntity k = spawn(level, Vec3.atBottomCenterOf(at), true, made);
        k.setFuel(10);
        r.check("no charge without a charging station", !k.chargeStep() && k.fuel() == 10, k.fuel());
        level.setBlock(at.offset(1, 0, 0), net.indcomplex.armor.Armor.STATION.get().defaultBlockState(), 2);
        r.check("a charging station charges the electric kart", k.chargeStep() && k.fuel() > 10, k.fuel());
        level.setBlock(at.offset(1, 0, 0), Blocks.AIR.defaultBlockState(), 2);
    }

    /** three gates in a row along x, driven by feeding the timer positions and made-up times */
    private static void laps(Checks.Report r, ServerLevel level, BlockPos base, TrackData data, String key) {
        BlockPos board = base.offset(0, 0, 3);
        TrackData.Track t = data.make(level, board);
        BlockState strip = Karts.STRIP.get().defaultBlockState();
        int[] xs = {2, 6, 10};
        for (int x : xs) for (int z = -1; z <= 1; z++) level.setBlock(base.offset(x, 0, z), strip, 2);
        for (int x : xs) r.check("a line of strips becomes a gate", TimingWrenchItem.addGate(level, data, t, base.offset(x, 0, 0)) == null);
        r.check("a gate takes the whole line", t.gates.size() == 3 && t.gates.get(0).length == 3);
        r.check("the same line cannot be two gates", TimingWrenchItem.addGate(level, data, t, base.offset(2, 0, 1)) != null);

        LapTimer.Run run = new LapTimer.Run();
        long[] clock = {1_000_000};
        long game0 = level.getGameTime();
        drive(data, level, run, base, clock, game0, 0, 3, 1500);      // over the start line
        drive(data, level, run, base, clock, game0, 3, 11, 2000);     // both checkpoints
        drive(data, level, run, base, clock, game0, 11, 0, 4000);     // back round to the start line
        r.check("a full lap is counted", run.rules != null && run.rules.laps == 1 && t.bestOf("test") > 0, t.bestOf("test"));
        long best = t.bestOf("test");

        // drive round the middle gate: leave sideways, come back past it
        drive(data, level, run, base, clock, game0, 0, 3, 1000);
        to(data, level, run, Vec3.atBottomCenterOf(base.offset(4, 0, 0)), clock[0] += 100, game0);
        to(data, level, run, Vec3.atBottomCenterOf(base.offset(4, 0, 4)), clock[0] += 500, game0);
        to(data, level, run, Vec3.atBottomCenterOf(base.offset(8, 0, 4)), clock[0] += 500, game0);
        to(data, level, run, Vec3.atBottomCenterOf(base.offset(8, 0, 0)), clock[0] += 500, game0);
        drive(data, level, run, base, clock, game0, 8, 11, 600);
        drive(data, level, run, base, clock, game0, 11, 0, 4000);
        r.check("a lap that skips a checkpoint is not counted", run.rules.laps == 1 && t.bestOf("test") == best, run.rules.laps);

        drive(data, level, run, base, clock, game0, 0, 3, 1500);
        t.rev++;                                                       // the track is changed in the middle of a lap
        drive(data, level, run, base, clock, game0, 3, 11, 2000);
        drive(data, level, run, base, clock, game0, 11, 0, 4000);
        r.check("a lap running while the track changes is not counted", t.bestOf("test") == best && run.rules != null && run.rules.laps == 0);

        LapRules quick = new LapRules(3, 5000);
        quick.cross(0, 0); quick.cross(1, 100); quick.cross(2, 200);
        r.check("an impossibly fast lap is not counted", quick.cross(0, 300) == LapRules.Event.TOO_FAST && quick.laps == 0);

        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        t.record("list", a, "A", 30000);
        t.record("list", a, "A", 29000);
        t.record("list", b, "B", 28000);
        for (int i = 0; i < 15; i++) t.record("list", UUID.randomUUID(), "C" + i, 40000 + i);
        r.check("the board keeps ten drivers, one best each, fastest first",
                t.best.get("list").size() == 10 && t.best.get("list").get(0).driver().equals(b) && t.best.get("list").get(1).millis() == 29000);
        TrackData copy = TrackData.load(data.save(new net.minecraft.nbt.CompoundTag(), level.registryAccess()), level.registryAccess());
        r.check("tracks and records survive a save and load", copy.track(key) != null && copy.track(key).gates.size() == 3
                && copy.track(key).bestOf("list") == 28000);
        r.check("lap times read well", LapRules.time(62350).equals("1:02.35"), LapRules.time(62350));
        t.best.remove("list");
        t.best.remove("test");
    }

    private static void to(TrackData data, ServerLevel level, LapTimer.Run run, Vec3 at, long wall, long game) {
        LapTimer.step(data, level, run, at, wall, game, null, "test");
    }

    /** straight along the row of gates from x0 to x1 (blocks from base) in the given time */
    private static void drive(TrackData data, ServerLevel level, LapTimer.Run run, BlockPos base, long[] clock, long game, int x0, int x1, int millis) {
        int steps = Math.abs(x1 - x0) * 2;
        Vec3 origin = Vec3.atBottomCenterOf(base);
        for (int i = 0; i <= steps; i++)
            to(data, level, run, origin.add(x0 + (x1 - x0) * (i / (double) steps), 0, 0), clock[0] += millis / (steps + 1), game);
    }
}
