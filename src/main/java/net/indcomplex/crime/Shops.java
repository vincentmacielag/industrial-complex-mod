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
import net.indcomplex.world.Lamps;
import net.indcomplex.security.SecBlocks;
import net.indcomplex.townlife.Builder;
import net.indcomplex.townlife.Plot;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.List;

/** Jewelry store, electronics store, pawn shop (17 x 17 lots) and the syndicate house (21 x 21 lot). Registered in Hooks.siteBuilders; the city builder calls them. */
public final class Shops {
    private Shops() {}
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;

    public static void init() {
        for (String k : new String[]{"shop_jewelry", "shop_electronics", "shop_pawn"}) {
            Hooks.siteSizes.put(k, 17);
            final String type = k.substring(5);
            Hooks.siteBuilders.put(k, (lv, c, rot, nation, name) -> shop(lv, c, type, nation, name));
        }
        Hooks.siteSizes.put("syndicate_house", 21);
        Hooks.siteBuilders.put("syndicate_house", (lv, c, rot, nation, name) -> house(lv, c, nation));
    }

    static net.minecraft.world.level.block.state.BlockState cs(CaseBlock.Kind k) { return Crime.CASE.get().defaultBlockState().setValue(CaseBlock.KIND, k); }

    // ------------------------------------------------------------------ shops
    public static void shop(ServerLevel lv, BlockPos c, String type, String nation, String name) {
        CrimeData d = CrimeData.get(lv.getServer());
        for (CrimeData.Shop s : d.shops) if (BlockPos.of(s.front).distSqr(c) < 100) return;   // already built here
        boolean jew = type.equals("jewelry"), el = type.equals("electronics");
        Block wall = jew ? Blocks.QUARTZ_BRICKS : el ? Blocks.LIGHT_GRAY_CONCRETE : Blocks.BRICKS;
        Block trim = jew ? Blocks.DARK_OAK_PLANKS : el ? Blocks.BLUE_CONCRETE : Blocks.DARK_OAK_PLANKS;
        Block floor = jew ? Blocks.SMOOTH_QUARTZ : el ? Blocks.GRAY_CONCRETE : Blocks.SPRUCE_PLANKS;
        String[] sign = jew ? new String[]{"GOLDEN CARAT", "Fine Jewelers", "rings - watches"} : el ? new String[]{"VOLT & BIT", "Electronics", "phones - laptops"} : new String[]{"HONEST ABE'S", "PAWN SHOP", "we buy anything"};
        String title = jew ? "Golden Carat Jewelers" : el ? "Volt & Bit Electronics" : "Honest Abe's Pawn";
        CaseBlock.Kind[] kinds = jew ? new CaseBlock.Kind[]{CaseBlock.Kind.RING, CaseBlock.Kind.NECKLACE, CaseBlock.Kind.WATCH, CaseBlock.Kind.GEM, CaseBlock.Kind.RING, CaseBlock.Kind.WATCH}
                : el ? new CaseBlock.Kind[]{CaseBlock.Kind.PHONE, CaseBlock.Kind.LAPTOP, CaseBlock.Kind.PHONE, CaseBlock.Kind.LAPTOP, CaseBlock.Kind.PHONE, CaseBlock.Kind.LAPTOP}
                : new CaseBlock.Kind[]{CaseBlock.Kind.WATCH, CaseBlock.Kind.RING, CaseBlock.Kind.LAPTOP, CaseBlock.Kind.PHONE, CaseBlock.Kind.GEM, CaseBlock.Kind.NECKLACE};
        BoundingBox box = new BoundingBox(c.getX() - 8, c.getY() - 3, c.getZ() - 8, c.getX() + 8, c.getY() + 12, c.getZ() + 8);
        Plot p = new Plot(lv, c.getX() - 8, c.getY(), c.getZ() - 8, 0, c.asLong());
        p.fill(0, 0, 0, 16, 0, 16, Blocks.STONE_BRICKS);                         // lot paving
        p.fill(2, 0, 3, 14, 0, 13, floor);
        if (!jew && !el) p.checker(3, 4, 13, 12, 0, Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_PLANKS);
        p.walls(2, 1, 3, 14, 5, 13, wall);
        p.fill(2, 6, 3, 14, 6, 13, jew ? Blocks.SMOOTH_QUARTZ : Blocks.DARK_OAK_PLANKS);
        p.fill(2, 7, 3, 14, 7, 3, Blocks.STONE_BRICK_WALL); p.fill(2, 7, 13, 14, 7, 13, Blocks.STONE_BRICK_WALL);
        p.fill(2, 7, 3, 2, 7, 13, Blocks.STONE_BRICK_WALL); p.fill(14, 7, 3, 14, 7, 13, Blocks.STONE_BRICK_WALL);
        p.fill(2, 4, 13, 14, 5, 13, trim);                                       // sign band
        // facade: shop windows (glass over the display cases), door in the middle
        for (int x : new int[]{3, 4, 5, 6, 10, 11, 12, 13}) { p.set(x, 2, 13, Blocks.GLASS); p.set(x, 3, 13, Blocks.GLASS); }
        for (int x : new int[]{2, 7, 10, 14}) p.fill(x, 1, 13, x, 4, 13, trim);
        for (int x : new int[]{8, 9}) { p.air(x, 1, 13); p.air(x, 2, 13); p.air(x, 3, 13); p.door(x, 1, 13, Blocks.DARK_OAK_DOOR, S, false); p.set(x, 3, 13, Blocks.GLASS); }   // 2-wide double door
        for (int x : new int[]{3, 4, 6, 10, 12, 13}) p.stair(x, 4, 14, jew ? Blocks.RED_SANDSTONE_STAIRS : el ? Blocks.STONE_BRICK_STAIRS : Blocks.SPRUCE_STAIRS, S, false);   // awnings over the windows
        for (int z : new int[]{10, 12}) for (int x : new int[]{2, 14}) { p.set(x, 2, z, Blocks.GLASS); p.set(x, 3, z, Blocks.GLASS); }   // side windows
        for (int z : new int[]{4, 8, 12}) { p.set(1, 1, z, Blocks.OAK_LEAVES); p.set(15, 1, z, Blocks.OAK_LEAVES); }  // hedges along the side walls
        p.set(3, 5, 14, Lamps.wall(S)); p.set(13, 5, 14, Lamps.wall(S));
        p.set(5, 10, 13, Lamps.flood(S)); p.set(11, 10, 13, Lamps.flood(S));   // two floods light the name board
        Block ws = Blocks.DARK_OAK_WALL_SIGN;
        board(p, 3, 13, 7, 9, 13, Blocks.BLACK_CONCRETE, jew ? Blocks.GOLD_BLOCK : el ? Blocks.LAPIS_BLOCK : Blocks.COPPER_BLOCK);
        big(p, 8, 8, 8, 13, 5.0f, jew ? "JEWELRY" : el ? "ELECTRONICS" : "PAWN SHOP", jew ? 0xFFD24A : el ? 0x5FE0FF : 0xFFB347);
        for (int x : new int[]{4, 5, 6, 11, 12}) p.wallSign(x, 5, 14, S, ws, "", sign[0], sign[1], "");
        p.wallSign(5, 4, 14, S, ws, sign[2], "", "", ""); p.wallSign(11, 4, 14, S, ws, "OPEN", "", "", "");
        if (type.equals("pawn")) { p.set(7, 8, 13, Blocks.GOLD_BLOCK); p.set(8, 8, 13, Blocks.GOLD_BLOCK); p.set(9, 8, 13, Blocks.GOLD_BLOCK); }
        for (int x : new int[]{1, 15}) { p.set(x, 1, 14, Blocks.OAK_FENCE); p.set(x, 2, 14, Blocks.OAK_FENCE); p.set(x, 3, 14, Blocks.OAK_FENCE); p.set(x, 4, 14, Lamps.wall(S)); }   // posts with an electric lamp at the lot corners
        p.set(6, 1, 15, Blocks.FLOWERING_AZALEA); p.set(11, 1, 15, Blocks.FLOWERING_AZALEA);
        // counter: display cases + the buyer's counter in the middle
        p.set(4, 1, 10, cs(kinds[0])); p.set(5, 1, 10, cs(kinds[1])); p.set(6, 1, 10, cs(kinds[2]));
        p.set(7, 1, 10, wall); p.set(10, 1, 10, wall);
        for (int x : new int[]{8, 9}) p.set(x, 1, 10, Crime.COUNTER.get().defaultBlockState().setValue(CounterBlock.FACING, S));
        p.set(11, 1, 10, cs(kinds[3])); p.set(12, 1, 10, cs(kinds[4])); p.set(13, 1, 10, cs(kinds[5]));
        p.set(3, 1, 5, cs(kinds[1])); p.set(3, 1, 6, cs(kinds[2])); p.set(13, 1, 5, cs(kinds[0])); p.set(13, 1, 6, cs(kinds[3]));
        // roof detail: tiled top, skylights, vents and a rooftop unit
        p.checker(3, 4, 13, 12, 6, jew ? Blocks.SMOOTH_QUARTZ : Blocks.DARK_OAK_PLANKS, jew ? Blocks.POLISHED_DIORITE : Blocks.SPRUCE_PLANKS);
        p.fill(5, 6, 6, 6, 6, 7, Blocks.GLASS); p.fill(10, 6, 6, 11, 6, 7, Blocks.GLASS);
        p.set(12, 7, 11, Blocks.IRON_BLOCK); p.set(12, 8, 11, Blocks.IRON_BARS); p.set(4, 7, 5, Blocks.CAULDRON); p.set(4, 8, 5, Blocks.IRON_BARS);
        // back room: wall with a door, a cash safe, a chest
        p.fill(3, 1, 8, 13, 5, 8, wall);
        p.air(12, 1, 8); p.air(12, 2, 8); p.door(12, 1, 8, Blocks.DARK_OAK_DOOR, S, false);
        p.fill(3, 1, 4, 13, 5, 4, wall);
        p.set(4, 1, 5, SecBlocks.SECURED_CRATE.get().defaultBlockState().setValue(net.indcomplex.security.SecuredCrateBlock.KIND, net.indcomplex.security.Loot.CrateKind.CASH).setValue(net.indcomplex.security.SecuredCrateBlock.FACING, E));
        p.chest(8, 1, 5, S);
        p.set(11, 1, 5, Blocks.BARREL);
        for (int x : new int[]{5, 11}) for (int z : new int[]{6, 11}) p.set(x, 5, z, Lamps.ceiling());   // flush panels, one per 6x5 cells
        p.carpet(4, 11, 13, 12, 1, jew ? Blocks.RED_CARPET : el ? Blocks.BLUE_CARPET : Blocks.BROWN_CARPET);
        p.npcs.add(new Plot.NpcSpec(p.wp(8, 1, 9), "resident", null, jew ? "Clerk" : "Shopkeeper", "shop"));   // pinned behind the counter
        final BlockPos guardAt = p.wp(5, 1, 11), frontPos = p.wp(8, 1, 15);
        p.then(() -> {
            CrimeData.Shop sh = new CrimeData.Shop(); sh.front = frontPos.asLong(); sh.type = type; sh.nation = nation == null ? "" : nation; d.shops.add(sh); d.setDirty();
            try { Hooks.spawnGuard.spawn(lv, guardAt, null, "shop"); } catch (Exception ignored) { }
        });
        Hooks.reservedAreas.add(box);
        Builder.submit(lv, p, box);
        net.indcomplex.IndComplex.LOG.info("crime: {} shop at {}", type, c.toShortString());
    }

    static void iron(Plot p, int x, int y, int z, Direction f) {
        var lo = Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, f);
        p.set(x, y, z, lo); p.set(x, y + 1, z, lo.setValue(DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
    }

    // ------------------------------------------------------------------ syndicate house
    /** Big lettering on a board (r6 picture rules): centre of local blocks x0..x1 at height y, just in front of local wall z (facing local +z). Lit, readable from 25 blocks. */
    static void big(Plot p, int x0, int x1, int y, int z, float scale, String text, int color) {
        BlockPos a = p.wp(x0, y, z), b = p.wp(x1, y, z), f = p.wp(x0, y, z + 1);
        double cx = (a.getX() + b.getX()) / 2.0 + 0.5, cz = (a.getZ() + b.getZ()) / 2.0 + 0.5;
        int fx = f.getX() - a.getX(), fz = f.getZ() - a.getZ();
        net.minecraft.core.Direction dir = net.minecraft.core.Direction.fromDelta(fx, 0, fz);
        if (dir == null) return;
        double lx = cx + fx * 0.56, lz = cz + fz * 0.56, ly = a.getY() + 0.5;
        ServerLevel lvl = p.lv;
        p.then(() -> net.indcomplex.world.Sites.label(lvl, lx, ly, lz, dir, scale, text, color));
    }
    /** Dark board with a trim frame behind lettering. */
    static void board(Plot p, int x0, int x1, int y0, int y1, int z, Block back, Block frame) {
        p.fill(x0, y0, z, x1, y1, z, back);
        p.fill(x0, y0, z, x1, y0, z, frame); p.fill(x0, y1, z, x1, y1, z, frame); p.fill(x0, y0, z, x0, y1, z, frame); p.fill(x1, y0, z, x1, y1, z, frame);
    }
    public static void house(ServerLevel lv, BlockPos c, String nation) {
        CrimeData d = CrimeData.get(lv.getServer());
        for (CrimeData.Shop s : d.shops) if (BlockPos.of(s.front).distSqr(c) < 144) return;
        BoundingBox box = new BoundingBox(c.getX() - 10, c.getY() - 3, c.getZ() - 10, c.getX() + 10, c.getY() + 16, c.getZ() + 10);
        if (net.indcomplex.underworld.KeepOut.near(lv, box)) return;
        Plot p = syndicate(lv, c, nation);
        Hooks.reservedAreas.add(box);
        Builder.submit(lv, p, box);
        net.indcomplex.IndComplex.LOG.info("crime: syndicate house at {}", c.toShortString());
    }

    /** The syndicate house drawn around {@code c}; its record is made when the builder finishes it. */
    public static Plot syndicate(ServerLevel lv, BlockPos c, String nation) {
        CrimeData d = CrimeData.get(lv.getServer());
        Plot p = new Plot(lv, c.getX() - 10, c.getY(), c.getZ() - 10, 0, c.asLong());
        Block blk = Blocks.BLACK_CONCRETE, red = Blocks.RED_CONCRETE, neon = Blocks.SHROOMLIGHT, base = Blocks.POLISHED_BLACKSTONE_BRICKS;
        p.fill(0, 0, 0, 20, 0, 20, Blocks.POLISHED_BLACKSTONE);                  // dark pavement, alley on the west
        p.fill(3, 0, 4, 17, 0, 16, Blocks.BLACKSTONE);
        p.walls(3, 1, 4, 17, 8, 16, blk);
        p.fill(3, 1, 16, 17, 1, 16, base); p.fill(3, 1, 4, 3, 1, 16, base); p.fill(17, 1, 4, 17, 1, 16, base); p.fill(3, 1, 4, 17, 1, 4, base);
        p.fill(3, 9, 4, 17, 9, 16, Blocks.POLISHED_BLACKSTONE_SLAB);
        p.fill(3, 10, 4, 17, 10, 4, Blocks.POLISHED_BLACKSTONE_BRICK_WALL); p.fill(3, 10, 16, 17, 10, 16, Blocks.POLISHED_BLACKSTONE_BRICK_WALL);
        p.fill(3, 10, 4, 3, 10, 16, Blocks.POLISHED_BLACKSTONE_BRICK_WALL); p.fill(17, 10, 4, 17, 10, 16, Blocks.POLISHED_BLACKSTONE_BRICK_WALL);
        // red stripes and neon along the facade
        p.fill(3, 8, 16, 17, 8, 16, red);
        p.fill(3, 2, 16, 3, 7, 16, red); p.fill(17, 2, 16, 17, 7, 16, red);
        for (int x = 4; x <= 16; x++) { p.set(x, 8, 17, Blocks.AIR); }
        for (int x : new int[]{5, 6, 14, 15}) for (int y = 3; y <= 4; y++) p.set(x, y, 16, Blocks.BLACK_STAINED_GLASS);   // blacked-out windows
        for (int x : new int[]{5, 6, 14, 15}) { p.set(x, 2, 16, neon); p.set(x, 5, 16, neon); }
        // emblem: red diamond with a black eye and a neon outline, centred above the door
        int ex = 10, ey = 6;
        for (int dx = -3; dx <= 3; dx++) for (int dy = -3; dy <= 3; dy++) {
            int a = Math.abs(dx) + Math.abs(dy);
            if (ey + dy < 4 || ey + dy > 8) continue;
            if (a == 3) p.set(ex + dx, ey + dy, 16, neon); else if (a == 0) p.set(ex + dx, ey + dy, 16, Blocks.BLACK_CONCRETE); else if (a <= 2) p.set(ex + dx, ey + dy, 16, red);
        }
        board(p, 5, 15, 10, 12, 16, Blocks.BLACK_CONCRETE, Blocks.RED_CONCRETE);
        big(p, 10, 10, 11, 16, 3.6f, "BLACK LEDGER", 0xFF4040);
        // steel door with a peephole
        iron(p, 10, 1, 16, S);
        p.set(10, 3, 16, Blocks.IRON_BARS);
        p.set(9, 3, 16, blk); p.set(11, 3, 16, blk);
        p.set(8, 4, 17, Blocks.AIR);
        p.set(8, 1, 17, Blocks.POLISHED_BLACKSTONE_BRICK_WALL); p.set(8, 2, 17, Blocks.POLISHED_BLACKSTONE_BRICK_WALL); p.set(8, 3, 17, Lamps.wall(S));
        p.set(12, 1, 17, Blocks.POLISHED_BLACKSTONE_BRICK_WALL); p.set(12, 2, 17, Blocks.POLISHED_BLACKSTONE_BRICK_WALL); p.set(12, 3, 17, Lamps.wall(S));
        // interior: bar room (z 9..15), back room (z 5..7), alley exit on the west wall
        p.fill(4, 0, 5, 16, 0, 15, Blocks.DEEPSLATE_TILES);
        p.checker(4, 9, 16, 15, 0, Blocks.DEEPSLATE_TILES, Blocks.RED_NETHER_BRICKS);
        p.fill(4, 1, 8, 16, 8, 8, blk); p.fill(4, 1, 8, 16, 1, 8, base);
        iron(p, 10, 1, 8, S);
        iron(p, 3, 1, 11, W);
        for (int x = 6; x <= 14; x++) { p.set(x, 1, 12, Blocks.BLACKSTONE_SLAB.defaultBlockState()); p.set(x, 1, 12, Blocks.POLISHED_BLACKSTONE); }
        for (int x = 6; x <= 14; x += 2) { p.barrel(x, 1, 11, N); p.set(x, 2, 11, Blocks.RED_STAINED_GLASS); }
        for (int x = 6; x <= 14; x += 2) p.stair(x, 1, 13, Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS, S, false);
        p.table(5, 1, 14, Blocks.DARK_OAK_FENCE, Blocks.DARK_OAK_PRESSURE_PLATE); p.table(15, 1, 14, Blocks.DARK_OAK_FENCE, Blocks.DARK_OAK_PRESSURE_PLATE);
        p.fill(4, 1, 5, 16, 1, 7, Blocks.AIR);
        p.carpet(4, 5, 16, 7, 1, Blocks.RED_CARPET);
        p.set(14, 1, 6, SecBlocks.FENCE_DESK.get().defaultBlockState().setValue(net.indcomplex.security.FenceDeskBlock.FACING, S));
        p.set(6, 1, 6, Crime.DEALER.get().defaultBlockState().setValue(DealerBlock.FACING, S));
        p.set(16, 1, 5, SecBlocks.SECURED_CRATE.get().defaultBlockState().setValue(net.indcomplex.security.SecuredCrateBlock.KIND, net.indcomplex.security.Loot.CrateKind.CASH).setValue(net.indcomplex.security.SecuredCrateBlock.FACING, W));
        p.chest(4, 1, 5, E);
        for (int x : new int[]{6, 14}) for (int z : new int[]{6, 11, 14}) p.set(x, 8, z, Lamps.ceiling());
        p.fill(4, 9, 5, 16, 9, 15, Blocks.POLISHED_BLACKSTONE_SLAB);
        p.checker(4, 5, 16, 15, 9, Blocks.POLISHED_BLACKSTONE_SLAB, Blocks.BLACKSTONE_SLAB);
        p.set(6, 10, 8, Blocks.IRON_BLOCK); p.set(6, 11, 8, Blocks.IRON_BARS); p.set(14, 10, 12, Blocks.IRON_BLOCK); p.set(14, 11, 12, Blocks.IRON_BARS); p.set(10, 10, 10, Blocks.LIGHTNING_ROD);
        p.fill(8, 10, 15, 12, 10, 15, Blocks.RED_CONCRETE);
        for (int z : new int[]{6, 10, 14}) { p.set(3, 3, z, Blocks.BLACK_STAINED_GLASS); p.set(17, 3, z, Blocks.BLACK_STAINED_GLASS); p.set(3, 6, z, Lamps.neon(Direction.WEST, false)); p.set(17, 6, z, Lamps.neon(Direction.EAST, false)); }
        // alley side: dumpsters (barrels), a red light, graffiti: red concrete tags
        p.barrel(1, 1, 12, E); p.barrel(1, 1, 13, E); p.set(1, 2, 12, Blocks.RED_CARPET); p.set(1, 2, 11, Lamps.wall(Direction.EAST)); p.set(1, 1, 11, Blocks.POLISHED_BLACKSTONE_BRICK_WALL);
        p.set(2, 1, 11, Blocks.AIR);
        // people: lookouts out front, a fence in the back room, enforcers in the bar, a bartender
        p.npc(7, 1, 18, "lookout"); p.npc(13, 1, 18, "lookout");
        p.npc(10, 1, 6, "fence", null, "The Broker");
        p.npc(8, 1, 14, "enforcer"); p.npc(12, 1, 14, "enforcer");
        p.npcs.add(new Plot.NpcSpec(p.wp(10, 1, 10), "resident", null, "Bartender", "shop"));
        final BlockPos frontPos = p.wp(10, 1, 18), carAt = p.wp(17, 1, 18);
        p.then(() -> {
            CrimeData.Shop sh = new CrimeData.Shop(); sh.front = frontPos.asLong(); sh.type = "syndicate"; sh.nation = nation == null ? "" : nation; d.shops.add(sh); d.setDirty();
            try { Hooks.spawnVehicle.spawn(lv, carAt, "pickup_truck", "syndicate", false); } catch (Exception ignored) { }
        });
        return p;
    }

    // ------------------------------------------------------------------ discovery: you learn a hideout by walking up to it, or from an informant
    static final String KEY = "indc_syn_known";
    public static boolean knows(ServerPlayer p, long front) { for (long l : p.getPersistentData().getLongArray(KEY)) if (l == front) return true; return false; }
    public static void learn(ServerPlayer p, CrimeData.Shop s) {
        if (knows(p, s.front)) return;
        long[] old = p.getPersistentData().getLongArray(KEY); long[] n = java.util.Arrays.copyOf(old, old.length + 1); n[old.length] = s.front;
        p.getPersistentData().putLongArray(KEY, n);
        BlockPos f = BlockPos.of(s.front);
        p.sendSystemMessage(Component.literal("You learned of a syndicate hideout at " + f.getX() + " " + f.getZ() + ". They buy stolen goods and sell guns. Type /hideouts to list them.").withStyle(ChatFormatting.RED));
    }
    static void discover(MinecraftServer s) {
        CrimeData d = CrimeData.get(s);
        if (d.shops.isEmpty()) return;
        for (ServerPlayer p : s.getPlayerList().getPlayers()) for (CrimeData.Shop sh : d.shops)
            if (sh.type.equals("syndicate") && BlockPos.of(sh.front).distSqr(p.blockPosition()) < 16 * 16) learn(p, sh);
    }
    /** nearest hideout this player does not know yet, or null */
    public record Pin(String name, BlockPos pos) {}
    public static java.util.List<Pin> knownPins(net.minecraft.server.MinecraftServer srv, ServerPlayer p) {
        java.util.List<Pin> out = new java.util.ArrayList<>(); int i = 1;
        for (CrimeData.Shop sh : CrimeData.get(srv).shops) if (sh.type.equals("syndicate") && knows(p, sh.front)) out.add(new Pin("Syndicate hideout " + (i++), BlockPos.of(sh.front)));
        return out;
    }
    public static CrimeData.Shop unknownNearest(ServerPlayer p) {
        CrimeData d = CrimeData.get(p.getServer()); CrimeData.Shop best = null; double bd = 1e18;
        for (CrimeData.Shop sh : d.shops) if (sh.type.equals("syndicate") && !knows(p, sh.front)) { double dd = BlockPos.of(sh.front).distSqr(p.blockPosition()); if (dd < bd) { bd = dd; best = sh; } }
        return best;
    }
}
