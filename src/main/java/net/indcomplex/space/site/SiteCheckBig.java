/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.site;

import net.indcomplex.core.Checks;
import net.indcomplex.economy.Prices;
import net.indcomplex.space.*;
import net.indcomplex.space.civil.SpacePlans;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.HashMap;
import java.util.Map;

public final class SiteCheckBig {
    private SiteCheckBig() {}
    private static final String OWNER = "p:check";

    public static void run(Checks.Report r) {
        rules(r);
        ships(r);
        catchTower(r);
        jobs(r);
        assembly(r);
    }

    /** The assembly money: who pays, once, never a hired crew, and what stopping a build gives back. */
    private static void assembly(Checks.Report r) {
        var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        SpaceData d = new SpaceData();
        BlockPos mount = new BlockPos(0, 64, 0);
        Vehicle anvil = vehicle(d, Big.ANVIL, mount), ship = vehicle(d, Big.ARGOSY, mount);
        Big.ANVIL_KIT.forEach(anvil.bought::putInt);
        Big.ARGOSY_KIT.forEach(ship.bought::putInt);
        long both = SpaceConfig.assemblyBooster() + SpaceConfig.assemblyShip(), now = server.overworld().getGameTime();
        var stock = new net.minecraft.world.SimpleContainer(1);
        long[] taken = {0};
        int[] charges = {0};
        java.util.UUID one = java.util.UUID.randomUUID(), two = java.util.UUID.randomUUID();
        java.util.function.BiPredicate<Long, String> pays = (amount, why) -> { taken[0] += amount; charges[0]++; return true; };
        r.check("big: Build would take both assemblies", MountMenu.buildCost(d, anvil, ship) == both, MountMenu.buildCost(d, anvil, ship));
        MountMenu.bigBuild(new Hands(server, stock, pays), d, anvil, ship);
        r.check("big: a hired crew never starts a paid build", charges[0] == 0 && anvil.readyAt == 0 && ship.readyAt == 0);
        String no = MountMenu.bigBuild(new Hands(server, stock, (amount, why) -> false, one, ""), d, anvil, ship);
        r.check("big: without the money nothing starts", no.contains("can't afford") && anvil.readyAt == 0 && ship.readyAt == 0, no);
        MountMenu.bigBuild(new Hands(server, stock, pays, one, ""), d, anvil, ship);
        MountMenu.bigBuild(new Hands(server, stock, pays, two, ""), d, anvil, ship);
        r.check("big: two people pressing Build pay once", charges[0] == 1 && taken[0] == both && anvil.readyAt > now && ship.readyAt > now, charges[0] + "x " + taken[0]);
        Vehicle saved = Vehicle.load(anvil.save());
        long half = saved.readyAt - Big.BUILD_TICKS_ANVIL / 2;
        r.check("big: after a restart nothing is due and half the time gives half back",
                AssemblyCost.due(saved) == 0 && AssemblyCost.unbuilt(saved, half) == SpaceConfig.assemblyBooster() / 2, AssemblyCost.unbuilt(saved, half));
        r.check("big: a build that ran out gives nothing back", AssemblyCost.unbuilt(saved, saved.readyAt) == 0);
        var bank = net.indcomplex.economy.EconData.get(server);
        long before = bank.balance(one), back = AssemblyCost.refund(server, saved, half);
        r.check("big: the unused share goes to the payer, once", back == SpaceConfig.assemblyBooster() / 2 && bank.balance(one) - before == back
                && AssemblyCost.refund(server, saved, half) == 0, back);
        bank.add(one, -back, "check", 0);
        Assembly.finishDue(d, anvil.readyAt);
        r.check("big: a finished rocket is worth no refund and owes nothing", AssemblyCost.unbuilt(anvil, now) == 0 && AssemblyCost.due(anvil) == 0);
        Vehicle old = new Vehicle();
        old.type = Big.ANVIL; old.state = Vehicle.State.READY;
        r.check("big: a rocket from before is not charged", AssemblyCost.due(Vehicle.load(old.save())) == 0);
        stopOne(r, server, pays);
    }

    /** Stopping one build beside a finished rocket, what the second click says, and closing a company mid-build. */
    private static void stopOne(Checks.Report r, net.minecraft.server.MinecraftServer server, java.util.function.BiPredicate<Long, String> pays) {
        long now = server.overworld().getGameTime(), booster = SpaceConfig.assemblyBooster(), ship = SpaceConfig.assemblyShip();
        var stock = new net.minecraft.world.SimpleContainer(1);
        java.util.UUID payer = java.util.UUID.randomUUID();
        for (String done : new String[] {Big.ANVIL, Big.ARGOSY}) {
            SpaceData d = new SpaceData();
            BlockPos mount = new BlockPos(0, 64, 0);
            Vehicle a = vehicle(d, Big.ANVIL, mount), s = vehicle(d, Big.ARGOSY, mount);
            Big.ANVIL_KIT.forEach(a.bought::putInt);
            Big.ARGOSY_KIT.forEach(s.bought::putInt);
            MountMenu.bigBuild(new Hands(server, stock, pays, payer, ""), d, a, s);
            Vehicle finished = done.equals(Big.ANVIL) ? a : s, other = finished == a ? s : a;
            finished.readyAt = 0; finished.state = Vehicle.State.NEEDS_SERVICE;
            var taken = MountMenu.apart(d, a, s);
            r.check("big: with the " + done + " finished, Take apart takes only the one building", taken.size() == 1 && taken.get(0) == other, taken.size());
            r.check("big: and throws none of the finished assembly away", AssemblyCost.lost(taken, now) < (other == a ? booster : ship) / 10, AssemblyCost.lost(taken, now));
            MountMenu.removeApart(d, taken, a, s);
            r.check("big: the finished " + done + " stays on the mount", d.vehicles.containsKey(finished.id)
                    && d.vehicles.values().stream().anyMatch(v -> Big.ANVIL.equals(v.type)), d.vehicles.size());
            r.check("big: taking a finished one apart counts its whole assembly as lost",
                    AssemblyCost.lost(java.util.List.of(finished), now) == (finished == a ? booster : ship));
        }
        String text = AssemblyCost.confirm(0, booster + ship, 88400, "");
        r.check("big: the second click names the assembly and the Atlas parts", text.contains("assembly") && text.contains("Atlas") && text.contains("lost"), text);

        var bd = net.indcomplex.business.BizData.get(server);
        var co = new net.indcomplex.business.BizData.Biz();
        co.id = "check_bigcost"; co.name = "Check Co";
        co.members.put(payer, net.indcomplex.business.BizData.OWNER);
        SpaceData live = SpaceData.get(server);
        Vehicle v = new Vehicle();
        v.type = Big.ANVIL;
        v.owner = OWNER;
        v.mountPos = new BlockPos(0, 64, 0);
        Big.ANVIL_KIT.forEach(v.bought::putInt);
        var was = bd.memberOf.get(payer);
        try {
            bd.biz.put(co.id, co);
            bd.memberOf.put(payer, co.id);
            live.vehicles.put(v.id, v);
            MountMenu.bigBuild(new Hands(server, stock, pays, payer, co.id), live, v, new Vehicle());
            String no = net.indcomplex.business.BizOps.close(net.indcomplex.economy.EconData.get(server), bd, payer, 0);
            r.check("big: a company paying for a running assembly cannot be closed", no != null && no.contains("assembled") && bd.biz.containsKey(co.id), no);
            v.readyAt = 0; v.state = Vehicle.State.READY;
            r.check("big: it can once the rocket is finished", AssemblyCost.closeBlock(server, co.id) == null);
        } finally {
            live.vehicles.remove(v.id);
            live.changed();
            bd.biz.remove(co.id);
            if (was == null) bd.memberOf.remove(payer);
            bd.setDirty();
        }
    }

    private static void rules(Checks.Report r) {
        SpaceData d = new SpaceData();
        BlockPos mount = new BlockPos(0, 64, 0), base = mount.east(8);
        r.check("big: no tower is said in a sentence", Tower.problem(d, mount, OWNER).startsWith("There is no launch tower"));
        for (int i = 0; i < Tower.SECTIONS; i++) d.addPiece(base.above(i), Big.TOWER, Direction.NORTH, OWNER);
        r.check("big: a tower without arms is refused", !Tower.problem(d, mount, OWNER).isEmpty());
        d.addPiece(base.above(7).west(), Big.ARM, Direction.WEST, OWNER);
        d.addPiece(base.above(7).east(), Big.ARM, Direction.EAST, OWNER);
        r.check("big: a finished tower has nothing to complain about", Tower.problem(d, mount, OWNER).isEmpty(), Tower.problem(d, mount, OWNER));
        r.check("big: another owner's tower does not count", !Tower.problem(d, mount, "p:other").isEmpty());

        r.check("big: a hard strike on the arms bends them", TowerDamage.hits(Big.ASCENT, "booster_lost", "hard"));
        r.check("big: falling short does not", !TowerDamage.hits(Big.ASCENT, "booster_lost", "miss"));
        r.check("big: a Heron never does", !TowerDamage.hits("heron", "booster_lost", "hard"));
        r.check("big: the tower takes damage once", TowerDamage.damage(d, base, OWNER) && !TowerDamage.damage(d, base, OWNER));
        r.check("big: a neighbour's tower within reach is not bent", !TowerDamage.damaged(d, base.north(5), "p:other"));
        Tower t = Tower.find(d, mount, OWNER);
        r.check("big: a bent tower is not complete", t != null && t.damaged() && !t.complete(), t);
        r.check("big: rebuilding a few blocks away keeps the damage", TowerDamage.damaged(d, base.north(5), OWNER));
        TowerDamage.clear(d, base, "p:other");
        r.check("big: a neighbour's repair does not clear it", TowerDamage.damaged(d, base, OWNER));
        TowerDamage.clear(d, base, OWNER);
        t = Tower.find(d, mount, OWNER);
        r.check("big: repaired, it is complete again", t != null && t.complete(), t);
        d.removePiece(base.above(7).east());
        r.check("big: a tower taken apart mid-flight is still marked", TowerDamage.damage(d, base, OWNER) && TowerDamage.damaged(d, base, OWNER));
        TowerDamage.rename(d, OWNER, "p:heir");
        r.check("big: the mark follows its owner", TowerDamage.damaged(d, base, "p:heir") && !TowerDamage.damaged(d, base, OWNER));
        for (String id : TowerDamage.REPAIR.keySet()) r.check("big: repair part exists with a price: " + id, Prices.base(id) > 0);
    }

    private static Vehicle vehicle(SpaceData d, String type, BlockPos mount) {
        Vehicle v = new Vehicle();
        v.type = type; v.owner = OWNER; v.mountPos = mount;
        d.vehicles.put(v.id, v);
        return v;
    }

    /** Land sold and a mount reopened: booster and ship come back together and neither is doubled or lost. */
    private static void ships(Checks.Report r) {
        SpaceData d = new SpaceData();
        BlockPos gone = new BlockPos(100, 64, 100), mount = new BlockPos(0, 64, 0);
        Vehicle anvil = vehicle(d, Big.ANVIL, gone), ship = vehicle(d, Big.ARGOSY, gone);
        d.addPiece(mount, "launch_mount", Direction.NORTH, OWNER);
        r.check("big: the stored ship is offered to the mount before it is opened", Assembly.shipFor(d, mount, OWNER) == ship);
        r.check("big: opening a mount brings the Anvil", Assembly.claim(d, mount, OWNER) == anvil);
        r.check("big: and its ship with it", anvil.mountPos.equals(mount) && ship.mountPos.equals(mount) && d.vehicles.size() == 2);
        r.check("big: a mount with a stack on it cannot be broken", Assembly.holds(d, mount, OWNER) && Assembly.shipStands(d, mount, OWNER));
        ship.state = Vehicle.State.FLYING;
        r.check("big: a ship away from the mount is not standing on it", !Assembly.shipStands(d, mount, OWNER));
    }

    /** An orbital site as built by a firm, with the add-on west of it, has every piece a stack asks for. */
    private static void catchTower(Checks.Report r) {
        SpaceData d = new SpaceData();
        Map<String, BlockPos> mounts = new HashMap<>();
        SpacePlans.build("orbit_site", (x, y, z, b) -> place(d, mounts, new BlockPos(x, y, z), b));
        int[] size = SpacePlans.size("catch_tower");
        SpacePlans.build("catch_tower", (x, y, z, b) -> place(d, mounts, new BlockPos(x - size[0], y, z - 2), b));
        BlockPos mount = mounts.get("launch_mount");
        if (!r.check("big: the orbital site has a mount", mount != null)) return;
        for (Assembly.Need n : Assembly.needs(d, mount, OWNER, Big.ANVIL))
            r.check("big: orbital site plus catch tower add-on has enough " + n.label(), n.ok(), n.have() + " of " + n.need());
        r.check("big: the built tower is complete", Tower.problem(d, mount, OWNER).isEmpty(), Tower.problem(d, mount, OWNER));
    }

    private static void place(SpaceData d, Map<String, BlockPos> mounts, BlockPos p, String block) {
        String id = block.startsWith("indcomplex:") ? block.substring("indcomplex:".length()) : block;
        int cut = id.indexOf('[');
        if (cut >= 0) id = id.substring(0, cut);
        if (!PieceReg.BLOCKS.containsKey(id)) return;
        d.addPiece(p, id, Direction.NORTH, OWNER);
        mounts.put(id, p);
    }

    /** The parts of a tower piece cost about half of what Hartmann asks for it, so building pays and Atlas buying back does not mint money. */
    private static void jobs(Checks.Report r) {
        job(r, Big.TOWER, Big.TOWER_PRICE, PieceJobs.TOWER_IN);
        job(r, Big.ARM, Big.ARM_PRICE, PieceJobs.ARM_IN);
    }

    private static void job(Checks.Report r, String id, long price, Object[] in) {
        long parts = 0;
        for (int i = 0; i < in.length; i += 2) parts += Prices.base("indcomplex:" + in[i]) * (Integer) in[i + 1];
        r.check("big: parts of " + id + " cost between 0.4 and 0.6 of its price", parts >= price * 2 / 5 && parts <= price * 3 / 5, parts + " of " + price);
    }
}
