/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Hooks;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

public final class Sites6 {
    private Sites6() {}
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;
    static final String DEALER = "hartmann_machine_tools";
    static final int GOLD = 0xFFD75E;

    public static void init(IEventBus bus) {
        Hooks.siteBuilders.put("hamlet", (lv, p, rot, nation, name) -> Hamlet6.build(lv, p, rot, nation, name));
        Hooks.siteSizes.put("hamlet", 56);
        Hooks.siteBuilders.put("colony", (lv, p, rot, nation, name) -> Colony6.build(lv, p, rot, nation, name));
        Hooks.siteSizes.put("colony", 128);
        NeoForge.EVENT_BUS.addListener(Sites6::commands);
        net.indcomplex.world.plan.PlanBuilder.init();
    }

    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indcsites").requires(s -> s.hasPermission(2))
                .then(Commands.argument("kind", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.List.of("hamlet", "colony"), b))
                        .then(Commands.argument("nation", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(Nation.ALL.keySet(), b))
                                .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                                    String kind = StringArgumentType.getString(c, "kind"), nation = StringArgumentType.getString(c, "nation");
                                    BlockPos p = BlockPosArgument.getBlockPos(c, "pos");
                                    var b = Hooks.siteBuilders.get(kind);
                                    if (b == null || Nation.get(nation) == null) { c.getSource().sendFailure(Component.literal("unknown kind or nation")); return 0; }
                                    b.build(c.getSource().getLevel(), p, Rotation.NONE, nation, Nation.get(nation).name() + " " + kind);
                                    c.getSource().sendSuccess(() -> Component.literal("Built " + nation + " " + kind), true);
                                    return 1;
                                })))));
    }

    // ------------------------------------------------------------------ pieces
    static K.Style style(String nation) { return Towns.style(nation == null || nation.isEmpty() ? "ostrand" : nation); }
    static String shortName(String nation) { Nation n = Nation.get(nation); return n == null ? "" : n.name().toUpperCase(); }
    static int yawOf(Canvas c, Direction local) { return (int) c.dir(local).toYRot(); }

    /** Street lamp: stone foot, dark fence pole, lantern on top, a second lantern below it so the pool of light is wide. */
    /** True while a hamlet is recorded: only hamlets may keep lantern posts, everything else uses the mod's electric street light (Lamps.street). */
    static volatile boolean lanterns = false;
    static void lamp(Canvas c, int x, int z) {
        if (!lanterns) { net.indcomplex.world.Lamps.street((p, st) -> c.set(p.getX(), p.getY(), p.getZ(), st), new BlockPos(x, 1, z), S); return; }
        c.set(x, 1, z, B.STONE_WALL);
        c.fill(x, 2, z, x, 4, z, B.DARK_FENCE);
        c.set(x, 5, z, B.LANTERN);
    }
    static void lampsX(Canvas c, int x1, int x2, int z, int step) { for (int x = x1; x <= x2; x += step) lamp(c, x, z); }
    static void lampsZ(Canvas c, int x, int z1, int z2, int step) { for (int z = z1; z <= z2; z += step) lamp(c, x, z); }
    static void bench(Canvas c, int x, int z, Direction face) {
        c.stair(x, 1, z, Blocks.SPRUCE_STAIRS, face, false);
        Direction side = face.getClockWise();
        c.stair(x + side.getStepX(), 1, z + side.getStepZ(), Blocks.SPRUCE_STAIRS, face, false);
    }
    static void planter(Canvas c, int x, int z) {
        c.set(x, 1, z, B.SPRUCE_PLANKS);
        c.set(x, 2, z, Cities.b(Blocks.FLOWERING_AZALEA));
    }
    static void tree(Canvas c, String nation, int x, int z) {
        if (nation.equals("red_mesa")) { c.fill(x, 1, z, x, 3, z, Cities.b(Blocks.CACTUS)); return; }
        if (nation.equals("valemont") || nation.equals("brinehold")) K.palm(c, x, z, 6); else K.tree(c, x, z, 5, Blocks.OAK_LOG, Blocks.OAK_LEAVES);
    }
    /** Ceiling lamps in a regular grid, in the top air cell (y) under a ceiling. */
    static void floorLights(Canvas c, int x1, int z1, int x2, int z2, int gx, int gz, int y, net.minecraft.world.level.block.state.BlockState lamp) {
        for (int x = x1; x <= x2; x += gx) for (int z = z1; z <= z2; z += gz) c.set(x, y, z, lamp);
    }

    /** Lit lettering on a wall: text display centred over x1..x2 at height y on the wall row z, facing out. Spawned after the build. */
    static void label(Canvas c, int x1, int x2, double y, int z, Direction out, String text, int color, float scale) {
        Direction wd = c.dir(out);
        c.after.add(() -> {
            if (!(c.lv instanceof ServerLevel lv)) return;
            double wx = (c.wX(x1, z) + c.wX(x2, z)) / 2.0 + 0.5 + wd.getStepX() * 0.56;
            double wz = (c.wZ(x1, z) + c.wZ(x2, z)) / 2.0 + 0.5 + wd.getStepZ() * 0.56;
            net.indcomplex.world.Sites.label(lv, wx, c.wy + y + 0.5, wz, wd, scale, text, color);
        });
    }

    /** Lettering centred on local (lx,lz) (cell coordinates, may be fractional), facing 'out'. */
    public static void labelAt(Canvas c, double lx, double lz, double y, Direction out, String text, int color, float scale) {
        Direction wd = c.dir(out);
        c.after.add(() -> {
            if (!(c.lv instanceof ServerLevel lv)) return;
            int ix = (int) Math.floor(lx), iz = (int) Math.floor(lz);
            double fx = lx - ix, fz = lz - iz;
            double wx = c.wX(ix, iz) + 0.5 + wd.getStepX() * 0.56, wz = c.wZ(ix, iz) + 0.5 + wd.getStepZ() * 0.56;
            wx += c.wX(ix + 1, iz) != c.wX(ix, iz) ? (c.wX(ix + 1, iz) - c.wX(ix, iz)) * fx : (c.wX(ix, iz + 1) - c.wX(ix, iz)) * fz;
            wz += c.wZ(ix, iz + 1) != c.wZ(ix, iz) ? (c.wZ(ix, iz + 1) - c.wZ(ix, iz)) * fz : (c.wZ(ix + 1, iz) - c.wZ(ix, iz)) * fx;
            net.indcomplex.world.Sites.label(lv, wx, c.wy + y + 0.5, wz, wd, scale, text, color);
        });
    }

    /** Queue a production machine on display (placed after the build). Footprint for facing south: x..x+w-1, z-(d-1)..z. */
    static void display(Canvas c, int x, int z, String type) {
        BlockPos p = c.pos(x, 1, z); Direction f = c.dir(S);
        c.after.add(() -> {
            if (!(c.lv instanceof ServerLevel lv)) return;
            try { net.indcomplex.dev.DevCommands.place(lv, p, f, net.indcomplex.machine.MachineType.valueOf(type.toUpperCase())); }
            catch (Exception ex) { IndComplex.LOG.warn("display machine {} failed", type); }
        });
    }
    static void dealer(Canvas c, int x, int z, String company) {
        BlockPos p = c.pos(x, 1, z); float yaw = c.dir(S).toYRot();
        c.after.add(() -> {
            if (!(c.lv instanceof ServerLevel lv)) return;
            try { var e = Hooks.spawnNpc.spawn(lv, p, company, "dealer"); if (e != null) { e.setYRot(yaw); e.setYHeadRot(yaw); } }
            catch (Exception ex) { IndComplex.LOG.warn("dealer spawn failed"); }
        });
    }

    // ------------------------------------------------------------------ houses and shops (front faces local south)
    static void house(Canvas c, String nation, int x, int z, int w, int d, int floors, int salt) { house(c, style(nation), x, z, w, d, floors, salt); }
    static void house(Canvas c, K.Style st, int x, int z, int w, int d, int floors, int salt) {
        K.house(c, st, x, z, w, d, floors, S, salt);
        planter(c, x + 1, z + d);
        if (w > 8) planter(c, x + w - 2, z + d);
    }
    static void houseN(Canvas c, String nation, int x, int z, int w, int d, int floors, int salt) { houseN(c, style(nation), x, z, w, d, floors, salt); }
    static void houseN(Canvas c, K.Style st, int x, int z, int w, int d, int floors, int salt) {   // door on the north side
        K.house(c, st, x, z, w, d, floors, N, salt);
        planter(c, x + 1, z - 1);
        if (w > 8) planter(c, x + w - 2, z - 1);
    }

    /** A real shop: glazed front, double door, lit name board, shelves along the back wall, a counter with the clerk behind it facing the door. */
    static void store(Canvas c, String nation, int x, int z, int w, int d, String title, String key, int salt) { store(c, style(nation), nation, x, z, w, d, title, key, salt); }
    static void store(Canvas c, K.Style st, String nation, int x, int z, int w, int d, String title, String key, int salt) {
        st = K.roofVariant(st, salt);
        int H = 4, fz = z + d - 1, dx = x + w / 2;
        c.fill(x, 0, z, x + w - 1, 0, fz, st.floor());
        c.clear(x + 1, 1, z + 1, x + w - 2, H + 1, fz - 1);
        c.walls(x, 1, z, x + w - 1, H, fz, st.wall());
        c.walls(x, 1, z, x + w - 1, 1, fz, st.base());
        for (int cx : new int[]{x, x + w - 1}) for (int cz : new int[]{z, fz}) c.fill(cx, 1, cz, cx, H, cz, st.post());
        for (int i = x + 1; i <= x + w - 2; i++) if (Math.abs(i - dx) >= 3) c.fill(i, 2, fz, i, 3, fz, st.pane());
        for (int i = x + 4; i < x + w - 3; i += 4) if (Math.abs(i - dx) >= 3) c.fill(i, 1, fz, i, 3, fz, st.post());
        for (int i = z + 3; i < fz - 1; i += 3) { c.fill(x, 2, i, x, 3, i, st.pane()); c.fill(x + w - 1, 2, i, x + w - 1, 3, i, st.pane()); }
        for (int i = x + 2; i <= x + w - 3; i += 3) c.fill(i, 3, z, i, 3, z, st.pane());
        c.fill(dx - 2, 1, fz, dx + 1, H, fz, st.post());
        c.clear(dx - 1, 1, fz, dx, 3, fz);
        c.door(dx - 1, 1, fz, st.door(), S); c.door(dx, 1, fz, st.door(), S);
        c.fill(dx - 3, 0, fz + 1, dx + 2, 0, fz + 2, B.AND_P);
        for (int lx : new int[]{x + 1, x + w - 2}) { c.set(lx, 1, fz + 1, B.OAK_FENCE); c.set(lx, 2, fz + 1, B.LANTERN); }   // pass 3: beside the corners, never next to the door or sign
        c.fill(x + 1, H, fz, x + w - 2, H, fz, B.DARK_PLANKS);
        c.fill(dx - 2, H, fz, dx + 1, H, fz, B.DARK_PLANKS);
        for (int i = x + 1; i <= x + w - 2; i++) if (Math.abs(i - dx) >= 3) c.stair(i, 3, fz + 1, Blocks.DARK_OAK_STAIRS, S, true);
        for (int i = x + 2; i <= x + w - 3; i += 3) if (Math.abs(i - dx) >= 3) planter(c, i, fz + 1);
        float sc = Math.max(1.3f, Math.min(3.0f, (w - 4) * 0.55f * 8f / Math.max(4, title.length())));
        label(c, x + 1, x + w - 2, H, fz, S, title.toUpperCase(), GOLD, sc);
        if (st.roofKind() == 0) K.gable(c, x, z + 1, x + w - 1, fz - 2, H + 1, st.roofStair(), st.ridge(), st.gableWall(), w >= d);
        else { K.flatRoof(c, x, z, x + w - 1, fz, H + 1, st.roofSlab(), st.parapet()); roofDetail(c, x, z, w, fz, H + 2); }
        String tl = title.toLowerCase();
        boolean bakery = tl.contains("bakery"), food = bakery || tl.contains("grocery"), books = tl.contains("general") || tl.contains("pawn");
        for (int i = x + 1; i <= x + w - 2; i++) {
            c.set(i, 1, z + 1, B.DARK_PLANKS);
            if (bakery) {   // ovens at both ends, cakes and bread baskets in between
                if (i == x + 2 || i == x + w - 3) { c.set(i, 1, z + 1, Cities.b(Blocks.SMOKER).setValue(net.minecraft.world.level.block.AbstractFurnaceBlock.FACING, S)); c.set(i, 2, z + 1, B.IRON_BARS); }
                else if ((i & 1) == 0) c.set(i, 2, z + 1, Cities.b(Blocks.CAKE)); else c.set(i, 2, z + 1, Cities.b(Blocks.BARREL).setValue(net.minecraft.world.level.block.BarrelBlock.FACING, Direction.UP));
            } else if (food) {   // crates and produce
                c.set(i, 2, z + 1, (i & 1) == 0 ? Cities.b(Blocks.BARREL).setValue(net.minecraft.world.level.block.BarrelBlock.FACING, Direction.UP) : K.goodsBlock(salt + i));
            } else c.set(i, 2, z + 1, K.goodsBlock(salt + i));
            if (books && (i & 1) == 0) c.set(i, 3, z + 1, B.BOOKSHELF);
        }
        if (food) label(c, x + 3, x + w - 4, 2.7, z + 1, S, bakery ? "FRESH BREAD\nCAKES - PIES" : "FRESH FOOD\nFRUIT - VEG", GOLD, 1.1f);
        for (int i = x + 1; i <= x + w - 4; i++) c.set(i, 1, z + 3, B.DARK_PLANKS);
        c.set(x + 1, 2, z + 3, B.LANTERN); c.set(x + w - 4, 2, z + 3, B.LANTERN);
        c.fill(x + 1, H, z + 1, x + w - 2, H, fz - 1, B.OAK_PLANKS);   // flat ceiling so the lamps have something to hang under
        floorLights(c, x + 2, z + 4, x + w - 3, fz - 2, 5, 5, H - 1, net.indcomplex.world.Lamps.ceiling());
        if (key != null) c.npc(x + w - 3, 1, z + 2, nation + "_" + key, "merchant", "yaw:" + yawOf(c, S));
    }

    /** "<Nation> Machine Works": showroom with machines on display, a counter and the same dealer as the spawn Machine Store. d = lot depth incl. a 3 block forecourt. */
    static void works(Canvas c, String nation, int x, int z, int w, int d) { works(c, style(nation), nation, x, z, w, d); }
    static void works(Canvas c, K.Style st, String nation, int x, int z, int w, int d) {
        int H = 6, bd = d - 3, fz = z + bd - 1, dx = x + w / 2;
        c.fill(x - 1, 0, z - 1, x + w, 0, z + d - 1, B.AND_P);
        c.fill(x, 0, z, x + w - 1, 0, fz, B.CLG);
        for (int i = x + 1; i < x + w - 1; i += 2) for (int j = z + 1; j < fz; j += 2) c.set(i, 0, j, B.SMOOTH);
        c.clear(x + 1, 1, z + 1, x + w - 2, H + 3, fz - 1);
        c.walls(x, 1, z, x + w - 1, H, fz, st.wall());
        c.walls(x, 1, z, x + w - 1, 1, fz, st.base());
        for (int px = x; px <= x + w - 1; px += 6) for (int pz : new int[]{z, fz}) c.fill(px, 1, pz, px, H, pz, st.post());
        for (int pz : new int[]{z, fz}) c.fill(x + w - 1, 1, pz, x + w - 1, H, pz, st.post());
        for (int i = x + 1; i <= x + w - 2; i++) if (Math.abs(i - dx) >= 3 && (i - x) % 6 != 0) c.fill(i, 2, fz, i, 4, fz, B.GLASS_PANE);
        for (int j = z + 3; j < fz - 1; j += 3) { c.fill(x, 2, j, x, 4, j, B.GLASS_PANE); c.fill(x + w - 1, 2, j, x + w - 1, 4, j, B.GLASS_PANE); }
        c.fill(dx - 2, 1, fz, dx + 1, H, fz, st.post());
        c.clear(dx - 1, 1, fz, dx, 3, fz);
        c.door(dx - 1, 1, fz, st.door(), S); c.door(dx, 1, fz, st.door(), S);
        for (int lx : new int[]{x + 1, x + w - 2}) { c.set(lx, 1, fz + 1, B.OAK_FENCE); c.set(lx, 2, fz + 1, B.LANTERN); }
        c.fill(x + 5, 5, fz, x + w - 6, 6, fz, B.DARK_PLANKS);
        label(c, x + 5, x + w - 6, 5.2, fz, S, shortName(nation) + "\nMACHINE WORKS", GOLD, 2.6f);
        c.fill(x, H + 1, z, x + w - 1, H + 1, fz, B.CG);
        c.walls(x, H + 2, z, x + w - 1, H + 2, fz, B.CLG);
        roofDetail(c, x, z, w, fz, H + 2);
        for (int i = x + 2; i <= x + w - 3; i += 3) c.fill(i, 3, z, i, 4, z, B.GLASS_PANE);
        for (int i = x + 1; i <= x + w - 2; i++) if (Math.abs(i - dx) >= 3 && (i - x) % 6 != 0) c.stair(i, 4, fz + 1, Blocks.DARK_OAK_STAIRS, S, true);
        String[] rowA = {"manual_lathe", "cnc_lathe", "manual_mill", "cnc_mill", "laser_cutter"};
        int[] ax = {2, 6, 11, 15, 20}, aw = {2, 3, 2, 3, 4};
        for (int i = 0; i < rowA.length; i++) {
            c.fill(x + ax[i] - 1, 0, z + 1, x + ax[i] + aw[i], 0, z + 5, B.CG);
            c.fill(x + ax[i] - 1, 0, z + 5, x + ax[i] + aw[i], 0, z + 5, B.CY);
            display(c, x + ax[i], z + 4, rowA[i]);
        }
        int counterZ = z + 7, dealerZ = z + 6;
        if (bd >= 18) {
            String[] rowB = {"assembly_bay", "five_axis_mill", "quality_lab"};
            int[] bx = {3, 9, 15}, bw = {3, 3, 2};
            for (int i = 0; i < rowB.length; i++) {
                c.fill(x + bx[i] - 1, 0, z + 6, x + bx[i] + bw[i], 0, z + 9, B.CG);
                c.fill(x + bx[i] - 1, 0, z + 9, x + bx[i] + bw[i], 0, z + 9, B.CY);
                display(c, x + bx[i], z + 8, rowB[i]);
            }
            dealerZ = z + 10; counterZ = z + 11;
        }
        floorLights(c, x + 3, z + 3, x + w - 3, fz - 2, 6, 6, H, net.indcomplex.world.Lamps.highbay());
        for (int i = dx - 5; i <= dx + 4; i++) c.set(i, 1, counterZ, B.DARK_PLANKS);
        c.set(dx - 5, 2, counterZ, B.LANTERN); c.set(dx + 4, 2, counterZ, B.LANTERN);
        c.standingSign(dx - 1, 2, counterZ, 0, Blocks.OAK_SIGN, "MACHINES FOR SALE", "talk to the dealer", "Hartmann Machine Tools", "");
        dealer(c, dx, dealerZ, DEALER);
        lamp(c, x + 1, z + d - 2); lamp(c, x + w - 2, z + d - 2);
        bench(c, x + 6, z + d - 2, S); planter(c, x + 12, z + d - 2); planter(c, x + w - 8, z + d - 2);
    }

    /** Flat-roof dressing: skylights, vents, a water tank and a rim, so a roof is never a bare grey slab. y = first block above the parapet floor. */
    static void roofDetail(Canvas c, int x, int z, int w, int fz, int y) {
        for (int i = x + 3; i < x + w - 6; i += 8) { c.fill(i, y, z + 2, i + 2, y, z + 4, B.GLASS); c.walls(i - 1, y, z + 1, i + 3, y, z + 5, B.CLG); }
        c.fill(x + w - 5, y, z + 2, x + w - 3, y + 1, z + 3, B.IRON); c.set(x + w - 4, y + 2, z + 2, B.IRON_BARS);
        c.cyl(x + 2, fz - 2, 1.5, y, y + 2, B.SPRUCE_PLANKS); c.set(x + 2, y + 3, fz - 2, B.OAK_FENCE);
    }
    /** Hedge, flowers and a few barrels/hay on a bare patch, so no lawn stays empty. */
    static void verge(Canvas c, int x1, int z1, int x2, int z2) {
        for (int x = x1; x <= x2; x++) for (int z = z1; z <= z2; z++) {
            int h = c.hash(x, 7, z) % 11;
            if (h == 0) c.set(x, 1, z, Cities.b(Blocks.POPPY)); else if (h == 1) c.set(x, 1, z, Cities.b(Blocks.DANDELION));
            else if (h == 2) c.set(x, 1, z, Cities.b(Blocks.AZURE_BLUET)); else if (h == 3) c.set(x, 1, z, Cities.b(Blocks.SHORT_GRASS));
            else if (h == 4 && (x + z) % 3 == 0) c.set(x, 1, z, Cities.b(Blocks.AZALEA_LEAVES).setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
        }
    }


    static void bays(Canvas c, int x, int z, int n) {
        net.minecraft.world.level.block.state.BlockState wh = Cities.b(net.minecraft.world.level.block.Blocks.WHITE_CONCRETE);
        c.fill(x, 0, z, x + 3 * n, 0, z + 5, B.CLG);
        for (int i = 0; i <= n; i++) c.fill(x + 3 * i, 0, z, x + 3 * i, 0, z + 5, wh);
        c.fill(x, 0, z + 5, x + 3 * n, 0, z + 5, wh);
        float yaw = yawOf(c, S);
        for (int i = 0; i < n; i++) {
            BlockPos p = c.pos(x + 3 * i + 1, 0, z + 3);
            c.after.add(() -> { try { if (c.lv instanceof ServerLevel lv) net.indcomplex.vehicles.ParkedCars.spot(lv, p.getX() + 0.5, p.getY() + 1, p.getZ() + 0.5, yaw, "any"); } catch (Exception ex) { IndComplex.LOG.warn("parked car spot failed", ex); } });
        }
    }
    /** A 17x17 car park lot: two rows of bays with a 5 wide aisle between, open to the street on the south side. */
    static void carpark(Canvas c, int x, int z, int size, int perRow) {
        c.fill(x, 0, z, x + size - 1, 0, z + size - 1, B.AND_P);
        int n = Math.min(perRow, (size - 2) / 3);
        bays(c, x + 1, z, n);
        bays(c, x + 1, z + size - 6, n);
        lamp(c, x, z + size / 2); lamp(c, x + size - 1, z + size / 2);
    }
    static void plainLot(Canvas c, String nation, int x, int z, int size, String kind, int salt) {
        c.fill(x, 0, z, x + size - 1, 0, z + size - 1, B.AND_P);
        String title = switch (kind) {
            case "shop_bakery" -> "Bakery"; case "shop_grocery" -> "Grocery"; case "shop_guns" -> "Gun Shop"; case "shop_jewelry" -> "Jewelry";
            case "shop_electronics" -> "Electronics"; case "shop_pawn" -> "Pawn Shop"; case "shop_general" -> "General Store"; case "defense_office" -> "Defense Office"; default -> null;
        };
        if (kind.equals("substation")) { c.fill(x, 0, z, x + size - 1, 0, z + size - 1, B.AND_P); return; }
        if (kind.startsWith("carpark")) { carpark(c, x, z, size, kind.equals("carpark_s") ? 3 : 5); return; }
        int d = Math.min(size - 4, 11), w = size - 4;
        if (title != null) store(c, nation, x + 2, z + size - 3 - d, w, d, title, null, salt);
        else house(c, nation, x + 2, z + size - 2 - d, w, d, 2, salt);
    }

    /** Calls the registered builder for a lot kind after the build, else builds an ordinary building. Lot = x..x+size-1, z..z+size-1 in c, front faces local south. */
    static void lot(Canvas c, String nation, String kind, int x, int z, int size, int salt) {
        if (Hooks.siteBuilders.containsKey(kind)) {
            c.fill(x, 0, z, x + size - 1, 0, z + size - 1, B.AND_P);
            BlockPos centre = c.pos(x + size / 2, 0, z + size / 2);
            Direction f = c.dir(S);
            Rotation r = f == Direction.SOUTH ? Rotation.NONE : f == Direction.WEST ? Rotation.CLOCKWISE_90 : f == Direction.NORTH ? Rotation.CLOCKWISE_180 : Rotation.COUNTERCLOCKWISE_90;
            String nm = Nation.get(nation) == null ? kind : Nation.get(nation).name();
            c.after.add(() -> {
                try { if (c.lv instanceof ServerLevel lv) Hooks.siteBuilders.get(kind).build(lv, centre, r, nation, nm); }
                catch (Exception ex) { IndComplex.LOG.warn("lot builder {} failed", kind, ex); }
            });
        } else plainLot(c, nation, x, z, size, kind, salt);
    }
    static void dealerLot(Canvas c, String nation, int x, int z, int w, int d, int salt) {
        if (Hooks.siteBuilders.containsKey("car_dealer")) {
            c.fill(x, 0, z, x + w - 1, 0, z + d - 1, B.AND_P);
            BlockPos centre = c.pos(x + w / 2, 0, z + d / 2);
            Direction f = c.dir(S);
            Rotation r = f == Direction.SOUTH ? Rotation.NONE : f == Direction.WEST ? Rotation.CLOCKWISE_90 : f == Direction.NORTH ? Rotation.CLOCKWISE_180 : Rotation.COUNTERCLOCKWISE_90;
            String nm = Nation.get(nation) == null ? "car_dealer" : Nation.get(nation).name();
            c.after.add(() -> { try { if (c.lv instanceof ServerLevel lv) Hooks.siteBuilders.get("car_dealer").build(lv, centre, r, nation, nm); } catch (Exception ex) { IndComplex.LOG.warn("lot builder car_dealer failed", ex); } });
        } else { c.fill(x, 0, z, x + w - 1, 0, z + d - 1, B.AND_P); bays(c, x + 2, z + d - 7, 5); bays(c, x + 17, z + d - 7, 5); }
    }
    static int lotSize(String kind) { Integer s = Hooks.siteSizes.get(kind); return s != null ? s : kind.equals("substation") ? 11 : (kind.equals("syndicate_house") || kind.equals("defense_office")) ? 21 : 17; }

    // ------------------------------------------------------------------ site entry (hamlet / colony)
    static void spawnNpcs(ServerLevel lv, Canvas c, String nation) {
        Nation nat = Nation.get(nation);
        for (Canvas.NpcSpawn n : c.npcs) {
            Soldier s = Factions.spawn(lv, nation, n.role(), n.pos(), n.pos(), null, -1);
            if (s == null) continue;
            s.setYRot(n.skin() != null && n.skin().startsWith("yaw:") ? Float.parseFloat(n.skin().substring(4)) : (c.hash(n.pos().getX(), 1, n.pos().getZ()) % 4) * 90f);
            if (n.role().equals("merchant") && !n.company().equals(nation) && n.company().length() > nation.length() + 1) {
                s.shop = n.company();
                s.setCustomName(Component.literal(Towns.SHOP_NAMES.getOrDefault(n.company().substring(nation.length() + 1), "Shop")).withStyle(nat.color()));
            }
        }
    }
    public interface Body { void run(Canvas c); }
    public static void buildSite(ServerLevel lv, BlockPos centre, Rotation rot, String nation, String name, int size, String kind, int radius, Body body) {
        if (nation == null || nation.isEmpty() || Nation.get(nation) == null) nation = "ostrand";
        int baseY = centre.getY();
        if (lv.getBlockState(centre).isAir() && !lv.getBlockState(centre.below()).isAir()) baseY--;
        int x0 = centre.getX() - size / 2, z0 = centre.getZ() - size / 2, mg = net.indcomplex.core.Ground.MARGIN;
        for (int a = (x0 - mg) >> 4; a <= (x0 + size + mg) >> 4; a++) for (int b = (z0 - mg) >> 4; b <= (z0 + size + mg) >> 4; b++) lv.getChunk(a, b);
        Hooks.reservedAreas.add(new BoundingBox(x0 - 8, lv.getMinBuildHeight(), z0 - 8, x0 + size + 8, lv.getMaxBuildHeight() - 1, z0 + size + 8));
        BoundingBox clip = new BoundingBox(x0 - 1 - mg, lv.getMinBuildHeight(), z0 - 1 - mg, x0 + size + mg, lv.getMaxBuildHeight() - 1, z0 + size + mg);
        long seed = (long) centre.getX() * 341873128712L + centre.getZ() * 132897987541L + nation.hashCode();
        Canvas c = new Canvas(lv, clip, x0, baseY, z0, size, size, rot, seed).defer();
        final String nat = nation; final int fy = baseY; final Canvas fc = c;
        final java.util.List<net.indcomplex.world.plan.Plan.Gate> mg6 = net.indcomplex.world.plan.PlanBuilder.mapGates(centre.getX(), centre.getZ());
        BuildSlices.record(lv, clip, () -> {
            K.curNation = nat;
        // layout variety: the same plan is turned one of four ways, chosen by the site id (its position)
        Rotation[] turns = {Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90};
        Rotation extra = Rotation.NONE;   // the gate must face the site's own south, where the road from the map arrives (a random turn left the road ending at a blank wall)
        net.indcomplex.world.plan.Plan plan = net.indcomplex.world.plan.PlanBuilder.find(nat, size == 56 && kind.equals("village") ? "hamlet" : size == 128 && kind.equals("town") ? "colony" : kind, size,   // combbuild: the hamlet and colony designs were never found
                seed, net.indcomplex.world.plan.PlanBuilder.mapHarbour(centre.getX(), centre.getZ()));
        if (plan != null) net.indcomplex.world.plan.PlanBuilder.draw(fc, plan, seed, mg6);
        else if (extra == Rotation.NONE) body.run(fc);
        else { Canvas sc = fc.sub(0, 0, size, size, extra); body.run(sc); sc.finish(); sc.merge(); }
            fc.finish();
        }, ok -> { if (!ok) return;
        c.commit(() -> {
            c.runAfter();
            try { net.indcomplex.world.AutoLight.run(lv, x0, z0, x0 + size - 1, z0 + size - 1, fy, false); } catch (Exception ex) { IndComplex.LOG.warn("site lighting failed", ex); }
            spawnNpcs(lv, c, nat);
            BlockPos at = new BlockPos(centre.getX(), fy, centre.getZ());
            for (Hooks.SettlementBuilt l : Hooks.settlementBuilt) { try { l.on(lv, at, nat, kind, radius); } catch (Exception ex) { IndComplex.LOG.warn("settlementBuilt listener failed", ex); } }
        });
        });
    }
}
