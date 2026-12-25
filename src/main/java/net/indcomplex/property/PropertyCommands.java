/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** Dev / admin commands: /indc park, /indc property buy|sell|tp|where|open. */
public final class PropertyCommands {
    private PropertyCommands() {}

    private static Tier tier(String s) { for (Tier t : Tier.values()) if (t.id.equalsIgnoreCase(s) || t.name().equalsIgnoreCase(s)) return t; return null; }

    public static void register(RegisterCommandsEvent e) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("indc").requires(s -> s.hasPermission(2));
        root.then(Commands.literal("park").executes(c -> {
            ServerLevel ow = c.getSource().getServer().overworld();
            BuildQueue.ensurePark(ow);
            BuildQueue.turbo = true;
            c.getSource().sendSuccess(() -> Component.literal("Industrial Park is being built."), false);
            return 1;
        }));
        LiteralArgumentBuilder<CommandSourceStack> prop = Commands.literal("property");
        prop.then(Commands.literal("open").executes(c -> { Property.openRealty(c.getSource().getPlayerOrException()); return 1; })
                .then(Commands.argument("tab", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 2)).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException(); BuildQueue.ensurePark(p.server.overworld());
                    PropertyNet.sendSnapshot(p, "", com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "tab")); return 1; })));
        prop.then(Commands.literal("openlot").then(Commands.argument("key", StringArgumentType.word()).executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            PropertyData d = PropertyData.get(p.server.overworld());
            String k = StringArgumentType.getString(c, "key");
            for (Claim cl : d.exts) if (cl.key.equals(k) && cl.signPlaced) { PropertyNet.openForSign(p, BlockPos.of(cl.signPos)); return 1; }
            return 0;
        }))).then(Commands.literal("buy").then(Commands.argument("tier", StringArgumentType.word()).executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            ServerLevel ow = p.server.overworld();
            BuildQueue.ensurePark(ow);
            PropertyData d = PropertyData.get(ow);
            if (d.parkState == PropertyData.STATE_GROUND) { c.getSource().sendFailure(Component.literal("The park ground is still being laid. Try again in a minute.")); return 0; }
            Tier t = tier(StringArgumentType.getString(c, "tier"));
            if (t == null) { c.getSource().sendFailure(Component.literal("tiers: garage shop workshop factory complex")); return 0; }
            for (Claim cl : d.lots.values()) if (cl.owner == null && ParkLayout.lot(cl.id).tier == t) {
                PropertyNet.assign(ow, d, cl, p, d.priceOf(cl));
                BuildQueue.turbo = true;
                c.getSource().sendSuccess(() -> Component.literal("Bought " + ParkLayout.lot(cl.id).name()), false);
                return 1;
            }
            c.getSource().sendFailure(Component.literal("No free lot of that tier."));
            return 0;
        })));
        prop.then(Commands.literal("district")
                .then(Commands.literal("reset").then(Commands.argument("id", StringArgumentType.word()).executes(c -> {
                    String id = PlotDistricts.reset(c.getSource().getServer().overworld(), StringArgumentType.getString(c, "id"));
                    if (id == null) { c.getSource().sendFailure(Component.literal("No such district.")); return 0; }
                    c.getSource().sendSuccess(() -> Component.literal("District " + id + " will be levelled again."), false); return 1; })))
                .then(Commands.literal("tp").then(Commands.argument("id", StringArgumentType.word()).executes(c -> {
                    int[] en = PlotDistricts.entry(StringArgumentType.getString(c, "id"));
                    if (en == null) { c.getSource().sendFailure(Component.literal("No such district.")); return 0; }
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    p.teleportTo(p.server.overworld(), en[0] + 0.5, en[1], en[2] + 0.5, p.getYRot(), p.getXRot()); return 1; }))));
        // /indc property preview <tier|office|gate> x y z : draw one building there (tests and pictures, no owner, no claim)
        prop.then(Commands.literal("preview").then(Commands.argument("what", StringArgumentType.word())
                .then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos()).executes(c -> {
                    BlockPos at = net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(c, "pos");
                    if (!BuildQueue.preview(c.getSource().getLevel(), StringArgumentType.getString(c, "what"), at)) { c.getSource().sendFailure(Component.literal("what: office gate garage shop workshop factory complex")); return 0; }
                    return 1; }))));
        prop.then(Commands.literal("sell").executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            ServerLevel ow = p.server.overworld();
            PropertyData d = PropertyData.get(ow);
            int n = 0;
            for (Claim cl : new java.util.ArrayList<>(d.lots.values())) if (p.getUUID().equals(cl.owner)) { String said = PropertyNet.sell(p, ow, d, cl); c.getSource().sendSuccess(() -> Component.literal(said), false); n++; }
            BuildQueue.turbo = true;
            int fn = n;
            c.getSource().sendSuccess(() -> Component.literal("Sold " + fn + " lots."), false);
            return n;
        }));
        prop.then(Commands.literal("where").executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            PropertyData d = PropertyData.get(p.server.overworld());
            Claim cl = d.claimAt(p.getBlockX(), p.getBlockZ());
            c.getSource().sendSuccess(() -> Component.literal(cl == null ? (d.inPark(p.getBlockX(), p.getBlockZ()) ? "In the park, no lot" : "Wilderness") : (cl.kind + " " + cl.id + " owner=" + (cl.owner == null ? "for sale" : cl.ownerName))), false);
            return 1;
        }));
        // /indc property tp park|office|gate|<tier> [in|top]  -> stand in front of it looking at it
        prop.then(Commands.literal("tp").then(Commands.argument("what", StringArgumentType.word()).executes(c -> tp(c.getSource(), StringArgumentType.getString(c, "what"), "front"))
                .then(Commands.argument("mode", StringArgumentType.word()).executes(c -> tp(c.getSource(), StringArgumentType.getString(c, "what"), StringArgumentType.getString(c, "mode"))))));
        root.then(prop);
        e.getDispatcher().register(root);
        e.getDispatcher().register(Commands.literal("indcclaim").requires(s -> s.hasPermission(2)).then(Commands.argument("x", com.mojang.brigadier.arguments.IntegerArgumentType.integer())
                .then(Commands.argument("z", com.mojang.brigadier.arguments.IntegerArgumentType.integer()).then(Commands.argument("what", StringArgumentType.word()).executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            ServerLevel ow = p.server.overworld();
            PropertyData d = PropertyData.get(ow);
            Claim cl = d.claimAt(com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "x"), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "z"));
            String what = StringArgumentType.getString(c, "what"), r;
            if (cl == null) r = "no claim there";
            else if (what.equals("mine")) { cl.owner = p.getUUID(); cl.ownerName = p.getGameProfile().getName(); d.setDirty(); r = "owner set"; }
            else if (what.equals("toCompany") || what.equals("toPerson")) r = PropertyNet.move(p, ow, d, cl, what.equals("toCompany"));
            else r = "info";
            if (cl != null) r += " | " + cl.kind + " " + cl.id + " owner=" + cl.ownerName + " biz=" + cl.biz + " label=" + cl.ownerLabel() + " member=" + cl.isMember(p.getUUID()) + " build=" + Protection.allowed(d, p, new BlockPos((cl.x0 + cl.x1) / 2, cl.y0, (cl.z0 + cl.z1) / 2));
            String out = "indcclaim " + p.getGameProfile().getName() + ": " + r;
            net.indcomplex.IndComplex.LOG.info(out);
            c.getSource().sendSuccess(() -> Component.literal(out), false);
            return 1;
        })))));
        // dev: /indcas <name> place|break|use <pos>, or run <command>: the real server paths as an offline test player who is not online
        e.getDispatcher().register(Commands.literal("indcas").requires(s -> s.hasPermission(2)).then(Commands.argument("name", StringArgumentType.word())
                .then(Commands.literal("place").then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos()).executes(c -> as(c, "place"))))
                .then(Commands.literal("break").then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos()).executes(c -> as(c, "break"))))
                .then(Commands.literal("use").then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos()).executes(c -> as(c, "use"))))
                .then(Commands.literal("run").then(Commands.argument("cmd", StringArgumentType.greedyString()).executes(c -> as(c, "run"))))));
        // /indcprop testlots : 3 fake nation lots in 2 regions right next to the player (dev only)
        e.getDispatcher().register(Commands.literal("indcprop").requires(s -> s.hasPermission(2)).then(Commands.literal("buy").then(Commands.argument("key", StringArgumentType.word()).executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            ServerLevel ow = p.server.overworld();
            PropertyData d = PropertyData.get(ow);
            String k = StringArgumentType.getString(c, "key");
            for (Claim cl : d.exts) if (cl.key.equals(k) && cl.owner == null) { String said = PropertyNet.buyExt(p, ow, d, cl); c.getSource().sendSuccess(() -> Component.literal(said), false); return 1; }
            return 0;
        }))).then(Commands.literal("sell").then(Commands.argument("key", StringArgumentType.word()).executes(c -> {   // dev: the app's Sell button on one nation lot
            ServerPlayer p = c.getSource().getPlayerOrException();
            ServerLevel ow = p.server.overworld();
            PropertyData d = PropertyData.get(ow);
            String k = StringArgumentType.getString(c, "key");
            for (Claim cl : d.exts) if (cl.key.equals(k)) { String said = PropertyNet.sell(p, ow, d, cl); c.getSource().sendSuccess(() -> Component.literal(said), false); return 1; }
            return 0;
        }))).then(Commands.literal("look").then(Commands.argument("key", StringArgumentType.word()).then(Commands.argument("far", com.mojang.brigadier.arguments.IntegerArgumentType.integer()).executes(c -> {   // dev: stand before the owner's sign (before it exists: over the lot, to load it); far 0 = from the street
            ServerPlayer p = c.getSource().getPlayerOrException();
            ServerLevel ow = p.server.overworld();
            for (Claim cl : PropertyData.get(ow).exts) if (cl.key.equals(StringArgumentType.getString(c, "key"))) {
                String[] s = cl.nameSpot.substring(cl.nameSpot.indexOf('|') + 1).split(" ");
                p.getAbilities().flying = true; p.onUpdateAbilities();
                if (com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "far") < 0 && cl.signPlaced) {   // far below 0 = that many blocks before the board
                    BlockPos b = BlockPos.of(cl.signPos);
                    var st = ow.getBlockState(b);
                    net.minecraft.core.Direction face = st.hasProperty(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING) ? st.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING) : net.minecraft.core.Direction.NORTH;
                    int d = -com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "far");
                    p.teleportTo(ow, b.getX() + 0.5 + face.getStepX() * d, b.getY() + 0.2, b.getZ() + 0.5 + face.getStepZ() * d, face.getOpposite().toYRot(), 5f);
                    c.getSource().sendSuccess(() -> Component.literal("board " + cl.key + " " + b.toShortString()), false);
                    return 1;
                }
                if (s.length < 6) { p.teleportTo(ow, (cl.x0 + cl.x1) / 2.0, cl.y0 + 22, cl.z0 - 8, 0f, 45f); c.getSource().sendSuccess(() -> Component.literal("loading " + cl.key + " " + cl.nameSpot), false); return 1; }
                double x = Double.parseDouble(s[1]), y = Double.parseDouble(s[2]), z = Double.parseDouble(s[3]);
                net.minecraft.core.Direction out = net.minecraft.core.Direction.byName(s[4]);
                int ask = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "far");
                double far = ask > 0 ? ask : Math.max(12, Double.parseDouble(s[5].split("x")[0]) * 1.4), eye = ask > 0 ? y - 1.3 : cl.y0 + 3;
                p.teleportTo(ow, x + out.getStepX() * far, eye, z + out.getStepZ() * far, out.getOpposite().toYRot(), (float) -Math.toDegrees(Math.atan2(y - eye - 1.0, far)));
                c.getSource().sendSuccess(() -> Component.literal("sign " + cl.key + " " + cl.nameSpot), false);
                return 1;
            }
            return 0;
        })))).then(Commands.literal("signs").then(Commands.argument("who", StringArgumentType.greedyString()).executes(c -> {   // dev: count what a sold lot would show
            ServerLevel ow = c.getSource().getServer().overworld();
            String said = SoldBoard.census(ow, PropertyData.get(ow), StringArgumentType.getString(c, "who"));
            c.getSource().sendSuccess(() -> Component.literal(said), false);
            return 1;
        }))).then(Commands.literal("swaptest").then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos()).executes(c -> {   // dev: a one-block site swap, 5x4x5 from pos
            BlockPos at = net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(c, "pos");
            var box = new net.minecraft.world.level.levelgen.structure.BoundingBox(at.getX(), at.getY(), at.getZ(), at.getX() + 4, at.getY() + 3, at.getZ() + 4);
            net.indcomplex.world.SafeSwap.add(c.getSource().getServer().overworld(), "swaptest_" + at.asLong(), 1, box,
                    net.indcomplex.world.SafeSwap.plan(null, out -> out.set(2, 1, 2, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState())));
            return 1;
        }))).then(Commands.literal("spotcar").then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos()).executes(c -> {   // dev: a car like the ones the mod parks
            BlockPos at = net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(c, "pos");
            ServerLevel ow = c.getSource().getServer().overworld();
            var car = net.indcomplex.cars.Cars.TYPES.get(net.indcomplex.cars.CarKind.SEDAN).get().create(ow);
            car.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0); car.spotKey = at.asLong(); ow.addFreshEntity(car);
            return 1;
        }))).then(Commands.literal("testlots").executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            ServerLevel ow = p.server.overworld();
            int bx = p.getBlockX() + 8, bz = p.getBlockZ() - 6, by = p.getBlockY() - 1;
            Object[][] defs = {{"test_garage", "garage", 12, 12, 2200L, "Dunestan", 0}, {"test_workshop", "workshop", 28, 24, 31000L, "Dunestan", 20}, {"test_factory", "factory", 40, 32, 96000L, "Port Halden", 55}};
            for (Object[] df : defs) {
                int w = (Integer) df[2], dd = (Integer) df[3], off = (Integer) df[6];
                BlockPos min = new BlockPos(bx + off, by, bz), max = min.offset(w - 1, 6, dd - 1);
                net.indcomplex.core.Hooks.registerLot.register(ow, (String) df[0], min, max, (String) df[1], (Long) df[4], (String) df[5]);
                // simple fence ring so the empty plot reads as a plot
                for (int x = min.getX(); x <= max.getX(); x++) for (int z = min.getZ(); z <= max.getZ(); z++)
                    if (x == min.getX() || x == max.getX() || z == min.getZ() || z == max.getZ()) { ow.setBlock(new BlockPos(x, by + 1, z), net.minecraft.world.level.block.Blocks.OAK_FENCE.defaultBlockState(), 3); }
            }
            PropertyExt.tick(ow, PropertyData.get(ow));
            c.getSource().sendSuccess(() -> Component.literal("3 test lots created (Dunestan x2, Port Halden)."), false);
            return 3;
        })));
    }

    private static int as(com.mojang.brigadier.context.CommandContext<CommandSourceStack> c, String what) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerLevel ow = c.getSource().getServer().overworld();
        String n = StringArgumentType.getString(c, "name");
        java.util.UUID id = java.util.UUID.nameUUIDFromBytes(("OfflinePlayer:" + n).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var p = net.neoforged.neoforge.common.util.FakePlayerFactory.get(ow, new com.mojang.authlib.GameProfile(id, n));
        if (what.equals("run")) {
            String cmd = StringArgumentType.getString(c, "cmd");
            net.indcomplex.IndComplex.LOG.info("indcas {} run {}", n, cmd);
            var said = new net.minecraft.commands.CommandSource() {   // a fake player has no chat: put the answers in the log
                @Override public void sendSystemMessage(Component m) { net.indcomplex.IndComplex.LOG.info("indcas {} told: {}", n, m.getString()); }
                @Override public boolean acceptsSuccess() { return true; }
                @Override public boolean acceptsFailure() { return true; }
                @Override public boolean shouldInformAdmins() { return false; }
            };
            ow.getServer().getCommands().performPrefixedCommand(p.createCommandSourceStack().withSource(said).withPermission(2), cmd);
            return 1;
        }
        BlockPos pos = net.minecraft.commands.arguments.coordinates.BlockPosArgument.getLoadedBlockPos(c, "pos");
        var before = ow.getBlockState(pos);
        var door = net.indcomplex.doors.Door.find(ow, pos);
        net.minecraft.core.Direction out = door == null ? net.minecraft.core.Direction.SOUTH : door.facing();
        p.setPos(pos.getX() + 0.5 + out.getStepX() * 2, pos.getY(), pos.getZ() + 0.5 + out.getStepZ() * 2);
        var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
        boolean ok;
        String note;
        if (what.equals("break")) {
            p.gameMode.destroyBlock(pos);
            ok = ow.getBlockState(pos).isAir();
            note = "broke " + before.getBlock().getName().getString();
        } else {
            var stack = what.equals("place") ? new net.minecraft.world.item.ItemStack(net.minecraft.world.level.block.Blocks.STONE) : net.minecraft.world.item.ItemStack.EMPTY;
            p.setItemInHand(hand, stack);
            BlockPos on = what.equals("place") ? pos.below() : pos;
            var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(on).add(0, 0.5, 0), net.minecraft.core.Direction.UP, on, false);
            var r = p.gameMode.useItemOn(p, ow, stack, hand, hit);
            if (what.equals("place")) { ok = !ow.getBlockState(pos).isAir(); note = "placed stone, result " + r; }
            else if (door != null) { ok = net.indcomplex.doors.DoorControl.isOpenOrOpening(ow, door); note = "garage door open=" + ok + ", result " + r; }
            else { ok = r.consumesAction(); note = "used " + before.getBlock().getName().getString() + ", result " + r; }
            p.setItemInHand(hand, net.minecraft.world.item.ItemStack.EMPTY);
        }
        String msg = "indcas " + n + " " + what + " " + pos.toShortString() + ": " + (ok ? "ALLOWED" : "REFUSED") + " (" + note + ")";
        net.indcomplex.IndComplex.LOG.info(msg);
        c.getSource().sendSuccess(() -> Component.literal(msg), false);
        return ok ? 1 : 0;
    }

    private static int tp(CommandSourceStack src, String what, String mode) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        ServerLevel ow = p.server.overworld();
        PropertyData d = PropertyData.get(ow);
        if (d.parkState == PropertyData.STATE_NONE) { src.sendFailure(Component.literal("No park yet. /indc park")); return 0; }
        double x, y, z; float yaw, pitch;
        int gy = d.groundY;
        switch (what.toLowerCase()) {
            case "park" -> { x = d.ox - 25; z = d.oz + 30; y = gy + 55; yaw = -70; pitch = 28; }
            case "office" -> { x = d.ox + ParkLayout.OFF_X0 + 9; z = d.oz + ParkLayout.OFF_Z0 + 26; y = gy + 4; yaw = 180; pitch = 8; if (mode.equals("desk")) { x = d.ox + ParkLayout.OFF_X0 + 8.5; z = d.oz + ParkLayout.OFF_Z0 + 8.2; yaw = 180; pitch = 30; y = gy + 2.4; } else if (mode.equals("in")) { x = d.ox + ParkLayout.OFF_X0 + 8.5; z = d.oz + ParkLayout.OFF_Z0 + 10.5; yaw = 180; pitch = 25; y = gy + 2.6; } }
            case "testlots" -> { x = p.getX() + 8 + 22; z = p.getZ() - 6 - 14; y = p.getY() + 14; yaw = 160; pitch = 28; }
            case "gate" -> { x = d.ox - 48; z = d.oz + 1; y = gy + 5; yaw = -90; pitch = 8; }
            default -> {
                Tier t = tier(what);
                if (t == null) { src.sendFailure(Component.literal("tp what: park office gate garage shop workshop factory complex")); return 0; }
                Claim pick = null;
                if (mode.equals("sale")) {
                    for (Claim cl : d.lots.values()) if (ParkLayout.lot(cl.id).tier == t && cl.owner == null) { pick = cl; break; }
                    ParkLayout.LotSpec ss = ParkLayout.lot(pick.id);
                    BlockPos sp = BuildQueue.forSalePos(d, ss);
                    boolean south = ss.front == net.minecraft.core.Direction.SOUTH;
                    p.teleportTo(ow, sp.getX() + 0.5, gy + 1.8, sp.getZ() + 0.5 + (south ? 3.5 : -3.5), south ? 180 : 0, 5);
                    return 1;
                }
                for (Claim cl : d.lots.values()) if (ParkLayout.lot(cl.id).tier == t && cl.owner != null && cl.built) { pick = cl; break; }
                if (pick == null) for (Claim cl : d.lots.values()) if (ParkLayout.lot(cl.id).tier == t) { pick = cl; break; }
                ParkLayout.LotSpec s = ParkLayout.lot(pick.id);
                BlockPos c0 = ParkLayout.centerOf(s, new BlockPos(d.ox, gy, d.oz));
                int back = Math.max(t.d, t.w) + 6;
                if (mode.equals("top")) { x = c0.getX(); z = c0.getZ() + (s.front == net.minecraft.core.Direction.SOUTH ? 1 : -1) * -12; y = gy + t.wh + t.d / 2 + 22; yaw = s.front == net.minecraft.core.Direction.SOUTH ? 0 : 180; pitch = 60; }
                else if (mode.equals("desk")) { x = d.ox + ParkLayout.OFF_X0 + 8.5; z = d.oz + ParkLayout.OFF_Z0 + 8.2; yaw = 180; pitch = 30; y = gy + 2.4; } else if (mode.equals("in")) { x = c0.getX(); z = c0.getZ() + (s.front == net.minecraft.core.Direction.SOUTH ? -1 : 1) * (t.d / 2 - 2); y = gy + 1.62; yaw = s.front == net.minecraft.core.Direction.SOUTH ? 0 : 180; pitch = 10; }
                else { // in front of the lot, looking at the facade
                    boolean south = s.front == net.minecraft.core.Direction.SOUTH;
                    x = c0.getX() + 4; z = c0.getZ() + (south ? 1 : -1) * (t.d / 2 + back); y = gy + 3; yaw = south ? 180 : 0; pitch = 6; }
            }
        }
        p.teleportTo(ow, x, y, z, yaw, pitch);
        return 1;
    }
}
