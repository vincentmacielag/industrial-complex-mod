/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rides;

import com.mojang.authlib.GameProfile;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Bank;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.UUID;

/** The second half of /indc check rides: trains, loops, owners, wheelie crashes, paint, tyres, hire and the push off. */
final class RidesMoreCheck {
    private RidesMoreCheck() {}

    private static ServerPlayer fake(ServerLevel lv, int n) {
        ServerPlayer p = FakePlayerFactory.get(lv, new GameProfile(UUID.fromString("5b1d0000-0000-4000-8000-00000000f20" + n), "indc_rides" + n));
        p.getInventory().clearContent();
        p.setHealth(20);
        return p;
    }

    private static void track(ServerLevel lv, BlockPos from, int n) {
        for (int i = 0; i < n; i++) lv.setBlock(from.offset(0, 0, i), Rides.TRACK.get().defaultBlockState().setValue(net.minecraft.world.level.block.RailBlock.SHAPE, RailShape.NORTH_SOUTH), 2);
    }

    private static void clear(ServerLevel lv, BlockPos base) {
        for (BlockPos q : BlockPos.betweenClosed(base.offset(-6, -1, -3), base.offset(6, 8, 40)))
            lv.setBlock(q, q.getY() == base.getY() - 1 ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
        lv.getEntitiesOfClass(CoasterCar.class, new net.minecraft.world.phys.AABB(base).inflate(60, 20, 60)).forEach(c -> c.discard());
    }

    static void run(Checks.Report r, ServerLevel lv, BlockPos base) {
        ServerPlayer a = fake(lv, 1), b = fake(lv, 2);
        train(r, lv, base, a, b);
        loop(r, lv, base);
        owners(r, lv, base, a, b);
        clear(lv, base);
        bikes(r, lv, base);
        clear(lv, base);
        raceCar(r, lv, base, a, b);
        clear(lv, base);
        jetSki(r, lv, base);
        clear(lv, base);
    }

    private static void train(Checks.Report r, ServerLevel lv, BlockPos base, ServerPlayer a, ServerPlayer b) {
        clear(lv, base);
        track(lv, base, 36);
        CoasterCar lead = Rides.CAR.get().create(lv);
        lead.setPos(base.getX() + 0.5, base.getY() + 0.0625, base.getZ() + 8.5);
        lead.setOwner(a.getUUID());
        lv.addFreshEntity(lead);
        a.setYRot(0); a.setXRot(0); b.setYRot(0); b.setXRot(0);
        ItemStack cars = new ItemStack(Rides.COASTER_CAR.get(), 8);
        String no = lead.couple(b, cars);
        r.check("another player cannot add cars to your train", lead.followers().isEmpty(), no);
        lead.couple(a, cars);
        lead.couple(a, cars);
        var rest = lead.followers();
        r.check("two cars couple behind the first", rest.size() == 2, "" + rest.size());
        lead.setDeltaMovement(0, 0, 0.3);
        for (int i = 0; i < 40; i++) { lead.tickCount++; lead.tick(); for (CoasterCar c : rest) { c.tickCount++; c.tick(); } }
        boolean spaced = rest.size() == 2;
        for (int i = 0; spaced && i < rest.size(); i++) spaced = Math.abs(lead.getZ() - rest.get(i).getZ() - (i + 1) * CoasterCar.SPACING) < 0.15;
        r.check("the cars follow the first one at their spacing", lead.getZ() > base.getZ() + 14 && spaced, "lead " + (lead.getZ() - base.getZ()));
        CompoundTag t = rest.isEmpty() ? new CompoundTag() : rest.get(0).saveWithoutId(new CompoundTag());
        CoasterCar again = Rides.CAR.get().create(lv);
        again.load(t);
        r.check("a linked car stays linked over a save and load", again.following() && again.slot() == 1);
        if (rest.size() == 2) {
            rest.get(0).discard();
            r.check("taking a middle car out closes the train up", rest.get(1).slot() == 1 && rest.get(1).following());
        }
        clear(lv, base);
    }

    private static void loop(Checks.Report r, ServerLevel lv, BlockPos base) {
        BlockPos at = base.offset(0, 0, 10);
        double top = run(lv, base, at, 0.45);
        CoasterCar c = lv.getEntitiesOfClass(CoasterCar.class, new net.minecraft.world.phys.AABB(base).inflate(60, 20, 60)).stream().findFirst().orElse(null);
        r.check("a fast car goes over the top of the loop", top > 4.5, "height " + top);
        r.check("and leaves it on the far side", c != null && !c.looping() && c.getZ() > at.getZ() + 2 && c.getY() < base.getY() + 0.5,
                c == null ? "no car" : "" + (c.getZ() - at.getZ()));
        double low = run(lv, base, at, 0.25);
        CoasterCar s = lv.getEntitiesOfClass(CoasterCar.class, new net.minecraft.world.phys.AABB(base).inflate(60, 20, 60)).stream().findFirst().orElse(null);
        r.check("a slow car rolls back instead", low < 0.5 && s != null && s.getZ() < at.getZ(), "height " + low);
        clear(lv, base);
        lv.setBlock(base.offset(0, 5, 3), Blocks.STONE.defaultBlockState(), 2);
        r.check("a loop needs headroom", CoasterLoopBlock.clear(lv, base.offset(0, 0, 10), Direction.SOUTH)
                && !CoasterLoopBlock.clear(lv, base.offset(0, 0, 3), Direction.SOUTH));
    }

    /** runs a car at the loop and returns the highest it got */
    private static double run(ServerLevel lv, BlockPos base, BlockPos at, double speed) {
        clear(lv, base);
        track(lv, base, 30);
        lv.setBlock(at, Rides.LOOP.get().defaultBlockState().setValue(CoasterLoopBlock.FACING, Direction.SOUTH), 2);
        CoasterCar c = Rides.CAR.get().create(lv);
        c.setPos(base.getX() + 0.5, base.getY() + 0.0625, base.getZ() + 6.5);
        lv.addFreshEntity(c);
        c.setDeltaMovement(0, 0, speed);
        double top = 0;
        for (int i = 0; i < 90; i++) { c.tickCount++; c.tick(); top = Math.max(top, c.getY() - base.getY()); }
        return top;
    }

    private static void owners(Checks.Report r, ServerLevel lv, BlockPos base, ServerPlayer a, ServerPlayer b) {
        clear(lv, base);
        CoasterOwners d = CoasterOwners.get(lv);
        d.claim(base, a.getUUID());
        r.check("only the owner breaks coaster track", d.mayBreak(a, base) && !d.mayBreak(b, base) && d.mayBreak(b, base.offset(1, 0, 0)));
        d.forget(base);
        track(lv, base, 3);
        CoasterCar c = Rides.CAR.get().create(lv);
        c.setPos(base.getX() + 0.5, base.getY() + 0.0625, base.getZ() + 1.5);
        c.setOwner(a.getUUID());
        lv.addFreshEntity(c);
        c.hurt(lv.damageSources().playerAttack(b), 50);
        c.hurt(lv.damageSources().explosion(null, null), 50);
        r.check("nobody else breaks your coaster car", !c.isRemoved());
    }

    private static void bikes(Checks.Report r, ServerLevel lv, BlockPos base) {
        RideBike k = Rides.MOTORCYCLE.get().create(lv);
        k.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 5.5, 0, 0);
        Vec3 south = new Vec3(0, 0, 1);
        boolean open = k.crashed(0.8, 0.05, south);
        for (int y = 0; y < 3; y++) lv.setBlock(base.offset(0, y, 6), Blocks.STONE.defaultBlockState(), 2);
        r.check("a hard hit on a wall is a crash, open road or a slow bump is not",
                !open && k.crashed(0.8, 0.05, south) && !k.crashed(0.3, 0.05, south) && !k.crashed(0.8, 0.7, south));
        k.paint(net.minecraft.world.item.DyeColor.LIME.getId());
        ItemStack st = new ItemStack(Rides.MOTORCYCLE_ITEM.get());
        k.stampHealth(st, 20);
        RideBike again = Rides.MOTORCYCLE.get().create(lv);
        again.load(k.saveWithoutId(new CompoundTag()));
        var cd = st.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        r.check("bike paint is kept in the world and in the item", again.paintDye() == k.paintDye()
                && cd != null && cd.copyTag().getInt("Paint") == k.paintDye());
    }

    private static void raceCar(Checks.Report r, ServerLevel lv, BlockPos base, ServerPlayer a, ServerPlayer b) {
        RaceCar c = Rides.RACE_CAR.get().create(lv);
        c.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 5.5, 0, 0);
        c.setOwner(a.getUUID());
        double fresh = c.maxSpeed();
        c.wearBy(RaceCar.TYRE_LIFE);
        r.check("worn tyres cost speed", c.wear() == 1f && c.maxSpeed() < fresh * 0.8, c.maxSpeed() + " of " + fresh);
        ItemStack tyres = new ItemStack(RaceCar.tyre(), 3);
        c.startPit(b, tyres);
        r.check("three tyres are not a pit stop", c.wear() == 1f && tyres.getCount() == 3);
        tyres.setCount(5);
        c.startPit(b, tyres);
        for (int i = 0; i < RaceCar.PIT_TICKS + 2; i++) { c.tickCount++; c.tick(); }
        r.check("a pit stop takes four tyres and puts new ones on", c.wear() == 0f && tyres.getCount() == 1 && c.maxSpeed() > 1);

        r.check("only the owner sets the hire price", c.nextPrice(b).contains("owner") && c.price() == 0);
        c.nextPrice(a);
        long price = c.price(), own = Bank.balance(a);
        String broke = null;
        if (Bank.balance(b) > 0) Bank.charge(b, Bank.balance(b), "check");
        c.hire(b);
        broke = c.hire(b);
        r.check("no money, no hire", broke != null && Bank.balance(a) == own, broke);
        Bank.deposit(b, price, "check");
        long had = Bank.balance(b);
        c.hire(b);
        String ok = c.hire(b);
        r.check("a hire moves the price from the driver to the owner", ok == null && Bank.balance(b) == had - price && Bank.balance(a) == own + price,
                ok + " " + (had - Bank.balance(b)) + " " + (Bank.balance(a) - own));
        r.check("a second click by the same driver costs nothing", c.hire(b) == null && Bank.balance(b) == had - price);
        c.packUp(b);
        c.hurt(lv.damageSources().playerAttack(b), 100);
        r.check("a hire car cannot be packed up or broken by others", !c.isRemoved() && c.health() > 0);
        c.packUp(a);
        c.hurt(lv.damageSources().playerAttack(a), 100);
        r.check("the owner cannot take a car while its hire is running", !c.isRemoved() && c.health() > 0);
        RaceCar again = Rides.RACE_CAR.get().create(lv);
        again.load(c.saveWithoutId(new CompoundTag()));
        r.check("the hire price is kept over a save and load", again.price() == price && a.getUUID().equals(again.owner()));
    }

    private static void jetSki(Checks.Report r, ServerLevel lv, BlockPos base) {
        JetSki j = Rides.JET_SKI.get().create(lv);
        j.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 5.5, 0, 0);
        r.check("with no water near, a beached jet ski stays", j.beached() && !j.pushOff());
        for (BlockPos q : BlockPos.betweenClosed(base.offset(-3, -1, 7), base.offset(3, -1, 11))) {
            lv.setBlock(q.below(), Blocks.SMOOTH_STONE.defaultBlockState(), 2);
            boolean edge = Math.abs(q.getX() - base.getX()) == 3 || q.getZ() == base.getZ() + 11;
            lv.setBlock(q, edge ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.WATER.defaultBlockState(), 2);
        }
        boolean pushed = j.pushOff();
        r.check("a beached jet ski is pushed back into the water", pushed && !j.beached() && lv.getFluidState(j.blockPosition()).is(net.minecraft.tags.FluidTags.WATER),
                j.position().subtract(Vec3.atLowerCornerOf(base)).toString());
    }
}
