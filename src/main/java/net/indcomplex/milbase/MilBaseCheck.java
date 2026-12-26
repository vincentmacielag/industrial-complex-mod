/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

import net.indcomplex.construct.Plans;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Prices;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;

final class MilBaseCheck {
    private MilBaseCheck() {}

    static void register() {
        Checks.add(MilBase.LANE, r -> {
            for (String what : new String[]{"watchtower", "bunker", "command_post", "pit_sandbag", "pit_concrete", "ammo_dump", "barracks", "gate"}) for (int tier = 0; tier < 3; tier++) {
                Plans.FortTemplate t = Plans.fortTemplate(SpotTable.template(what, tier), tier);
                if (t == null) { r.check(what + " " + (tier + 1) + " has a template", false); continue; }
                for (SpotTable.Local l : SpotTable.of(what, tier)) {
                    boolean room = clear(t, l.at()) && (l.kind() != SpotKind.GUARD || clear(t, l.at().above()));
                    boolean floor = l.outside() || solid(t, l.at().below());
                    boolean out = !l.outside() || l.at().getZ() >= t.d() || t.blocks().keySet().stream().noneMatch(q -> q.getX() == l.at().getX() && q.getZ() == l.at().getZ() && q.getY() > 0);
                    r.check(what + " " + (tier + 1) + " " + l.id() + ": free with a floor", room && floor && out, "room " + room + ", floor " + floor + ", outside " + out + ", depth " + t.d());
                }
            }
            Map<String, BlockPos> marks = Plans.fortTemplate("watchtower", 0).marks();
            boolean turned = true;
            for (Rotation q : Rotation.values()) {
                Map<String, BlockPos> world = new HashMap<>();
                Frame real = new Frame(new BlockPos(100, 64, -40), q);
                marks.forEach((k, v) -> world.put(k, real.at(v)));
                turned &= real.equals(Frame.solve(marks, world));
            }
            r.check("a building's turn is found from its marks, all four ways", turned);
            for (Weapon w : Weapon.values()) if (w != Weapon.NONE) {
                long item = 0, ammo = 0, bidI = 0, bidA = 0;
                boolean above = true;
                for (long day = 0; day < 30; day++) {   // every day's price against every day's best bid
                    item = item == 0 ? w.price(day) : Math.min(item, w.price(day)); ammo = ammo == 0 ? w.loadPrice(day) : Math.min(ammo, w.loadPrice(day));
                    above &= w.price(day) > Prices.topBid(w.itemId(), day) && w.loadPrice(day) > Prices.topBid(w.ammoId(), day) * w.load;
                    bidI = Math.max(bidI, Math.round(Prices.topBid(w.itemId(), day))); bidA = Math.max(bidA, Math.round(Prices.topBid(w.ammoId(), day) * w.load));
                }
                r.check(w.label + " from $" + item + ", load from $" + ammo + ", above every bid of its day, best bids $" + bidI + " and $" + bidA, item > 0 && ammo > 0 && above);
            }
            r.check("nothing costs nothing", Weapon.NONE.price(0) == 0 && Weapon.NONE.loadPrice(0) == 0);
            r.check("no crew, no automatic fire", !CrewLink.crewOnDuty(r.server.overworld(), BlockPos.ZERO));
            r.done();
        });
    }
    private static boolean clear(Plans.FortTemplate t, BlockPos p) {
        BlockState s = t.blocks().get(p);
        return s == null || s.getCollisionShape(EmptyBlockGetter.INSTANCE, p).isEmpty();
    }
    private static boolean solid(Plans.FortTemplate t, BlockPos p) {
        BlockState s = t.blocks().get(p);
        return s != null && s.isFaceSturdy(EmptyBlockGetter.INSTANCE, p, Direction.UP);
    }

    static void command(com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack> d) {
        d.register(net.minecraft.commands.Commands.literal("indc").requires(s -> s.hasPermission(2)).then(net.minecraft.commands.Commands.literal("baseland")
                .then(net.minecraft.commands.Commands.argument("size", com.mojang.brigadier.arguments.IntegerArgumentType.integer(32, 160)).executes(c -> {
                    var p = c.getSource().getPlayerOrException();
                    var land = net.indcomplex.property.PropertyData.get(p.server.overworld());
                    int n = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "size"), x = p.getBlockX() - n / 2, z = p.getBlockZ() - n / 2;
                    for (int i = 0; i < n; i += 4) for (int k = 0; k < n; k += 4) if (land.claimAt(x + i, z + k) != null) { c.getSource().sendFailure(net.minecraft.network.chat.Component.literal("There is land of somebody here.")); return 0; }
                    var cl = new net.indcomplex.property.Claim(net.indcomplex.property.Claim.Kind.DEED, 900_000 + land.deeds.size());
                    cl.x0 = x; cl.z0 = z; cl.x1 = x + n - 1; cl.z1 = z + n - 1; cl.y0 = p.getBlockY(); cl.owner = p.getUUID(); cl.ownerName = p.getGameProfile().getName(); cl.key = "base_land" + cl.id;
                    land.deeds.add(cl);
                    land.setDirty();
                    c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal("Test land " + cl.x0 + "," + cl.z0 + " to " + cl.x1 + "," + cl.z1), false);
                    return 1;
                }))));
    }
}
