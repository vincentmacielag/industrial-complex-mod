/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.security;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

public final class HeistCommands {
    private HeistCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("indc").requires(s -> s.hasPermission(2))
                .then(Commands.literal("heist")
                        .then(Commands.literal("test")
                                .executes(c -> test(c.getSource(), BlockPos.containing(c.getSource().getPosition()).offset(0, 0, -24), true))
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .executes(c -> test(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"), true))
                                        .then(Commands.argument("guards", BoolArgumentType.bool())
                                                .executes(c -> test(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"), BoolArgumentType.getBool(c, "guards"))))))
                        .then(Commands.literal("open").executes(c -> open(c.getSource())))
                        .then(Commands.literal("drill").executes(c -> drill(c.getSource())))
                        .then(Commands.literal("provoke").executes(c -> provoke(c.getSource())))
                        .then(Commands.literal("clear").executes(c -> clear(c.getSource())))
                        .then(Commands.literal("go").then(Commands.argument("what", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c -> {
                            String r = HeistUpgrade.go(c.getSource().getPlayerOrException(), com.mojang.brigadier.arguments.StringArgumentType.getString(c, "what"));
                            c.getSource().sendSuccess(() -> Component.literal(r), false); return 1; })))
                        .then(Commands.literal("breachwall").executes(c -> HeistUpgrade.wall() == null ? 0 : (Breach.plant(c.getSource().getPlayerOrException(), HeistUpgrade.wall(), net.minecraft.core.Direction.SOUTH) ? 1 : 0)))
                        .then(Commands.literal("breach").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c ->
                                Breach.plant(c.getSource().getPlayerOrException(), BlockPosArgument.getLoadedBlockPos(c, "pos"), net.minecraft.core.Direction.SOUTH) ? 1 : 0)))
                        .then(Commands.literal("till").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException(); BlockPos q = BlockPosArgument.getLoadedBlockPos(c, "pos");
                            boolean robbed = net.indcomplex.casino.CasinoCrime.tryRobTill(p, q, p.level().getBlockState(q));
                            c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal("till: " + (robbed ? "robbery path" : "normal cashier (not behind)")), false);
                            return 1; }))))
                .then(Commands.literal("heist")
                        .then(Commands.literal("tunnel").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> up(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"), HeistUpgrade.TUNNEL))))
                        .then(Commands.literal("restock").executes(c -> restock(c.getSource(), BlockPos.containing(c.getSource().getPosition()), false))
                                .then(Commands.literal("due").executes(c -> restock(c.getSource(), BlockPos.containing(c.getSource().getPosition()), true)))
                                .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> restock(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"), false))))
                        .then(Commands.literal("vault").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> up(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"), HeistUpgrade.VAULT))))
                        .then(Commands.literal("upgrade").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> up(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"), HeistUpgrade.ALL))))
                        .then(Commands.literal("banktill").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> bankTill(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"))))))
                .then(Commands.literal("wanted").then(Commands.argument("level", IntegerArgumentType.integer(0, 5)).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    int l = IntegerArgumentType.getInteger(c, "level");
                    if (l == 0) Wanted.clear(p); else Wanted.raise(p, l, 0);
                    return 1;
                }))));
    }

    /** /indc heist restock [pos]: forces every emptied shelf / rack / crate within 40 blocks back to stocked; "restock due" only pulls the timers forward (the sweep restocks within 5 s if no player is within 16). */
    static int restock(CommandSourceStack s, BlockPos at, boolean dueOnly) {
        int n = dueOnly ? Restock.dueNow(s.getLevel(), at, 40) : Restock.force(s.getLevel(), at, 40);
        s.sendSuccess(() -> Component.literal(dueOnly ? n + " pending restocks set due now" : n + " shelves/racks/crates restocked"), false);
        return n;
    }

    /** /indc heist tunnel|upgrade <pos>: runs the retrofit at the nearest vault door (within 40 blocks of pos). */
    static int up(CommandSourceStack s, BlockPos at, int mask) {
        String r = HeistUpgrade.force(s.getLevel(), at, mask);
        s.sendSuccess(() -> Component.literal(r), false);
        return 1;
    }

    /** /indc heist banktill <pos>: on a bank_till it tries the robbery as you (behind the counter = robbery); on anything else it places a till facing you. */
    static int bankTill(CommandSourceStack s, BlockPos at) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = s.getPlayerOrException();
        ServerLevel l = s.getLevel();
        BlockState st = l.getBlockState(at);
        if (st.getBlock() instanceof BankTillBlock) {
            boolean robbed = BankTillBlock.rob(p, l, at, st);
            s.sendSuccess(() -> Component.literal("bank till: " + (robbed ? "robbery path" : "teller window (you are on the customer side)")), false);
        } else {
            l.setBlock(at, SecBlocks.BANK_TILL.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, p.getDirection()), 3);
            s.sendSuccess(() -> Component.literal("bank till placed at " + at.toShortString() + " facing " + p.getDirection().getName() + " (stand behind it and right-click to rob)"), false);
        }
        return 1;
    }

    static VaultDoorBlockEntity nearestDoor(ServerLevel l, BlockPos at) {
        VaultDoorBlockEntity best = null; double bd = 60 * 60;
        for (int x = -60; x <= 60; x += 1) for (int z = -60; z <= 60; z += 1) {
            // scan a thin plane near the player's height range
        }
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-40, -6, -40), at.offset(40, 8, 40))) {
            if (l.getBlockState(p).getBlock() instanceof VaultDoorBlock && l.getBlockEntity(p) instanceof VaultDoorBlockEntity be) {
                double dd = p.distSqr(at);
                if (dd < bd) { bd = dd; best = be; }
            }
        }
        return best;
    }

    static int open(CommandSourceStack s) {
        VaultDoorBlockEntity be = nearestDoor(s.getLevel(), BlockPos.containing(s.getPosition()));
        if (be == null) { s.sendFailure(Component.literal("No vault door nearby")); return 0; }
        be.openDoor(null, true);
        return 1;
    }

    static int drill(CommandSourceStack s) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        VaultDoorBlockEntity be = nearestDoor(s.getLevel(), BlockPos.containing(s.getPosition()));
        if (be == null) { s.sendFailure(Component.literal("No vault door nearby")); return 0; }
        be.attachDrill(s.getPlayerOrException(), new ItemStack(SecItems.THERMAL_DRILL.get()));
        return 1;
    }

    static int provoke(CommandSourceStack s) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = s.getPlayerOrException();
        Alarms.raise(s.getLevel(), p.blockPosition(), p, 70, true, 2);
        return 1;
    }

    static int clear(CommandSourceStack s) {
        ServerLevel l = s.getLevel();
        for (SecurityGuard g : l.getEntitiesOfClass(SecurityGuard.class, new AABB(BlockPos.containing(s.getPosition())).inflate(100))) g.discard();
        return 1;
    }

    // ------------------------------------------------------------------ the test bank
    private static BlockState st(Block b) { return b.defaultBlockState(); }
    private static Block steel() { return net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.indcomplex.core.Reg.id("steel_block")); }

    /**
     * Mini bank. Origin o = (0,0,0) is the NW corner at floor level; +z is south (the entrance side).
     * Vault at the back (z 0..9), lobby in front (z 10..21).
     */
    static int test(CommandSourceStack s, BlockPos o, boolean guards) {
        ServerLevel l = s.getLevel();
        Block stone = Blocks.STONE_BRICKS, floor = Blocks.POLISHED_ANDESITE, steel = steel(), glow = Blocks.GLOWSTONE;
        // clear volume + floor
        for (int x = -2; x <= 27; x++) for (int z = -2; z <= 30; z++) {
            for (int y = 0; y <= 7; y++) l.setBlock(o.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
            l.setBlock(o.offset(x, -1, z), st(x >= 0 && x <= 20 && z >= 0 && z <= 21 ? floor : Blocks.GRASS_BLOCK), 2);
        }
        // outer shell
        for (int x = -1; x <= 21; x++) for (int z = -1; z <= 22; z++) {
            boolean edge = x == -1 || x == 21 || z == -1 || z == 22;
            l.setBlock(o.offset(x, -1, z), st(floor), 2);
            for (int y = 0; y <= 4; y++) if (edge) l.setBlock(o.offset(x, y, z), st(y == 0 ? Blocks.POLISHED_ANDESITE : stone), 2);
            l.setBlock(o.offset(x, 5, z), st(Blocks.SMOOTH_STONE), 2);
        }
        // entrance gap + windows
        for (int x = 9; x <= 11; x++) for (int y = 0; y <= 2; y++) l.setBlock(o.offset(x, y, 22), Blocks.AIR.defaultBlockState(), 2);
        for (int x : new int[]{3, 4, 5, 15, 16, 17}) for (int y = 1; y <= 3; y++) l.setBlock(o.offset(x, y, 22), st(Blocks.GLASS_PANE), 2);
        for (int z : new int[]{13, 14, 17, 18}) for (int y = 1; y <= 3; y++) { l.setBlock(o.offset(-1, y, z), st(Blocks.GLASS_PANE), 2); l.setBlock(o.offset(21, y, z), st(Blocks.GLASS_PANE), 2); }
        // vault shell: x 4..16, z 0..9, y 0..5 (steel)
        for (int x = 4; x <= 16; x++) for (int z = 0; z <= 9; z++) for (int y = 0; y <= 5; y++) {
            boolean shell = x == 4 || x == 16 || z == 0 || z == 9 || y == 5;
            l.setBlock(o.offset(x, y, z), shell ? st(steel) : Blocks.AIR.defaultBlockState(), 2);
        }
        for (int x : new int[]{7, 13}) for (int z : new int[]{3, 7}) l.setBlock(o.offset(x, 4, z), st(glow), 2);
        for (int x : new int[]{4, 16}) for (int z = 0; z <= 9; z++) l.setBlock(o.offset(x, 3, z), st(steel), 2);
        // door: controller bottom-centre of the opening at x=10, wall plane z=9, front faces south
        for (int x = 9; x <= 11; x++) for (int y = 0; y <= 2; y++) l.setBlock(o.offset(x, y, 9), Blocks.AIR.defaultBlockState(), 2);
        l.setBlock(o.offset(10, 0, 9), st(SecBlocks.VAULT_DOOR.get()).setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH), 3);
        // shelves inside
        shelf(l, o.offset(6, 0, 1), Direction.SOUTH, Loot.ShelfKind.CASH); shelf(l, o.offset(7, 0, 1), Direction.SOUTH, Loot.ShelfKind.CASH);
        shelf(l, o.offset(8, 0, 1), Direction.SOUTH, Loot.ShelfKind.GOLD); shelf(l, o.offset(12, 0, 1), Direction.SOUTH, Loot.ShelfKind.GOLD);
        shelf(l, o.offset(13, 0, 1), Direction.SOUTH, Loot.ShelfKind.BONDS); shelf(l, o.offset(14, 0, 1), Direction.SOUTH, Loot.ShelfKind.CASH);
        shelf(l, o.offset(5, 0, 4), Direction.EAST, Loot.ShelfKind.BONDS); shelf(l, o.offset(5, 0, 6), Direction.EAST, Loot.ShelfKind.GOLD);
        shelf(l, o.offset(15, 0, 4), Direction.WEST, Loot.ShelfKind.GOLD); shelf(l, o.offset(15, 0, 6), Direction.WEST, Loot.ShelfKind.CASH);
        shelf(l, o.offset(11, 0, 1), Direction.SOUTH, Loot.ShelfKind.JEWELS); shelf(l, o.offset(5, 0, 2), Direction.EAST, Loot.ShelfKind.JEWELS); shelf(l, o.offset(15, 0, 2), Direction.WEST, Loot.ShelfKind.JEWELS);
        // lobby: teller counters, crates, cameras, sirens
        for (int x = 2; x <= 8; x++) { l.setBlock(o.offset(x, 0, 16), st(Blocks.QUARTZ_BLOCK), 2); l.setBlock(o.offset(x, 1, 16), st(Blocks.QUARTZ_SLAB), 2); }
        for (int x = 12; x <= 18; x++) { l.setBlock(o.offset(x, 0, 16), st(Blocks.QUARTZ_BLOCK), 2); l.setBlock(o.offset(x, 1, 16), st(Blocks.QUARTZ_SLAB), 2); }
        for (int x = 2; x <= 18; x += 4) l.setBlock(o.offset(x, 5, 12), st(glow), 2);
        for (int x = 3; x <= 17; x += 7) l.setBlock(o.offset(x, 4, 19), st(glow), 2);
        crate(l, o.offset(1, 0, 20), Direction.EAST, Loot.CrateKind.CASH);
        crate(l, o.offset(19, 0, 20), Direction.WEST, Loot.CrateKind.CARGO);
        crate(l, o.offset(19, 0, 11), Direction.WEST, Loot.CrateKind.CARGO);
        l.setBlock(o.offset(1, 0, 11), st(SecBlocks.SECURED_CRATE.get()).setValue(HorizontalDirectionalBlock.FACING, Direction.EAST), 3);
        l.setBlock(o.offset(2, 4, 10), st(SecBlocks.SECURITY_CAMERA.get()).setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH), 3);
        l.setBlock(o.offset(18, 4, 10), st(SecBlocks.SECURITY_CAMERA.get()).setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH), 3);
        l.setBlock(o.offset(10, 4, 21), st(SecBlocks.SECURITY_CAMERA.get()).setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH), 3);
        l.setBlock(o.offset(2, 2, 16), st(SecBlocks.ALARM_SIREN.get()), 3);
        l.setBlock(o.offset(18, 2, 16), st(SecBlocks.ALARM_SIREN.get()), 3);
        l.setBlock(o.offset(9, 5, 10), st(SecBlocks.ALARM_SIREN.get()), 3);
        // fence desk round the back-alley (east side outside)
        l.setBlock(o.offset(25, 0, 12), st(SecBlocks.FENCE_DESK.get()).setValue(HorizontalDirectionalBlock.FACING, Direction.WEST), 3);
        if (guards) {
            int[][] g = {{6, 0, 18}, {14, 0, 18}, {7, 0, 12}, {13, 0, 12}, {8, 0, 25}, {12, 0, 25}};
            for (int[] p : g) SecurityGuard.create(l, o.offset(p[0], p[1], p[2]), null, "bank");
        }
        String up;
        try {
            up = HeistUpgrade.apply(l, o.offset(10, 0, 9), Direction.SOUTH, false, HeistUpgrade.ALL);
            net.indcomplex.heists.HeistData hd = net.indcomplex.heists.HeistData.get(l.getServer());
            hd.keys.add("up12:d:" + o.offset(10, 0, 9).asLong()); hd.keys.add("up13:d:" + o.offset(10, 0, 9).asLong()); hd.setDirty();
        } catch (Exception ex) { up = "upgrade failed: " + ex; }
        String upf = up == null ? "upgrade waiting for chunks (run /indc heist upgrade)" : up;
        s.sendSuccess(() -> Component.literal("  upgrade: " + upf), false);
        s.sendSuccess(() -> Component.literal("Test bank built at " + o.toShortString() + " (vault door at " + o.offset(10, 0, 9).toShortString() + ")"), false);
        return 1;
    }

    private static void shelf(ServerLevel l, BlockPos p, Direction f, Loot.ShelfKind k) {
        l.setBlock(p, st(SecBlocks.VAULT_SHELF.get()).setValue(HorizontalDirectionalBlock.FACING, f).setValue(VaultShelfBlock.KIND, k), 3);
    }
    private static void crate(ServerLevel l, BlockPos p, Direction f, Loot.CrateKind k) {
        l.setBlock(p, st(SecBlocks.SECURED_CRATE.get()).setValue(HorizontalDirectionalBlock.FACING, f).setValue(SecuredCrateBlock.KIND, k), 3);
    }
}
