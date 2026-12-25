/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

import java.util.List;
import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Lots registered by other modules (nation towns and capitals): FOR SALE signs, standing checks, SOLD boards. */
public final class PropertyExt {
    private PropertyExt() {}

    public static String label(String kind) {
        return switch (kind) {
            case "garage" -> "Garage"; case "shop" -> "Small Shop"; case "workshop" -> "Workshop";
            case "factory" -> "Factory"; case "warehouse" -> "Warehouse"; case "complex" -> "Industrial Complex";
            case "hangar" -> "Aircraft Hangar"; case "aerospace" -> "Aerospace Plant"; case "test_site" -> "Engine Test Site";
            case "drydock" -> "Shipyard";
            case "mine_claim" -> "Mine Claim"; case "quarry_claim" -> "Quarry Claim";
            default -> Character.toUpperCase(kind.charAt(0)) + kind.substring(1);
        };
    }
    /** Index into Tier for the filter chips and plan preview (warehouse counts as a workshop-sized building). */
    public static int tierIdx(String kind) {
        return switch (kind) { case "garage" -> 0; case "shop", "office" -> 1; case "factory" -> 3; case "complex", "hangar", "aerospace", "test_site", "drydock" -> 4; case "workshop" -> 2;
            default -> 5; };   // warehouses, houses, claims: no chip of the released app, so its Workshop filter shows workshops only
    }
    /** The app's filter chips; every kind sits under exactly one (a kind not listed here is a workshop-like one). */
    public static final String[] FILTERS = {"House", "Garage", "Shop", "Warehouse", "Workshop", "Factory", "Complex", "Aviation", "Shipyard", "Mine"};
    public static int filter(String kind) {
        return switch (kind) {
            case "house", "town house" -> 0; case "garage" -> 1; case "shop", "office" -> 2; case "warehouse" -> 3; case "factory" -> 5; case "complex" -> 6;
            case "hangar", "aerospace", "test_site" -> 7; case "drydock" -> 8; case "mine_claim", "quarry_claim" -> 9; default -> 4;
        };
    }
    /** {width, depth} of the finished city building standing on this lot, else null (NationFactory). */
    static int[] factorySize(Claim c) { return NationFactory.size(c); }
    /** Nothing is built on it: sold as bare land, or a claim on the ground. */
    public static boolean bare(Claim c) { return factorySize(c) == null && (c.lotKind.endsWith("_claim") || land(c)); }
    /** "Factory land" / "Factory" / "Finished factory": land never goes by the building's name alone. */
    public static String title(Claim c) { return factorySize(c) != null ? "Finished " + label(c.lotKind).toLowerCase(java.util.Locale.ROOT) : label(c.lotKind) + (bare(c) ? " land" : ""); }
    /** "44x44 land" for land, "31x28 building" for a finished building, "42x38 building, 44x44 lot" for a factory on its lot. */
    public static String size(Claim c) {
        int[] f = factorySize(c);
        if (f == null && !bare(c) && c.bw > 0) f = new int[]{c.bw, c.bd};
        String box = (c.x1 - c.x0 + 1) + "x" + (c.z1 - c.z0 + 1);
        return f != null ? f[0] + "x" + f[1] + " building, " + box + " lot" : box + (bare(c) ? " land" : " building");
    }
    public static final String WAITING = "Being rebuilt. Go there once and it will be ready.";
    public static int wallHeight(String kind) { return switch (kind) { case "garage" -> 5; case "shop", "office" -> 6; case "factory", "complex" -> 11; case "hangar", "aerospace", "drydock" -> 24; case "test_site" -> 12; default -> 9; }; }

    /** Size rank of a building kind: 0 garage, 1 shop, 2 workshop/warehouse, 3 factory, 4 complex, 5 test site, 6 hangar, 7 aerospace plant / drydock. */
    public static int rank(String kind) {
        if (kind == null) return -1;
        return switch (kind) { case "garage" -> 0; case "shop", "office" -> 1; case "factory" -> 3; case "complex" -> 4; case "test_site" -> 5; case "hangar" -> 6; case "aerospace", "drydock" -> 7; default -> 2; };
    }

    public static String kindAt(ServerLevel lv, BlockPos p) {
        PropertyData d = PropertyData.get(lv.getServer().overworld());
        for (Claim c : d.exts) if (c.contains(p.getX(), p.getZ())) return c.lotKind;
        for (Claim c : d.lots.values()) if (c.contains(p.getX(), p.getZ())) { try { return ParkLayout.lot(c.id).tier.id; } catch (Exception e) { return "workshop"; } }
        return null;
    }

    /** Hooks.registerLot target. Re-registering the same id keeps the owner and refreshes the price. */
    public static void register(ServerLevel level, String id, BlockPos min, BlockPos max, String kind, long price, String region) {
        PropertyData d = PropertyData.get(level.getServer().overworld());
        for (Claim c : d.exts) if (c.key.equals(id)) {   // an owned lot keeps everything, its price included
            if (c.owner == null && c.price != price) { c.price = price; c.land = isLandPrice(c, price); d.setDirty(); }
            return;
        }
        Claim c = new Claim(Claim.Kind.EXT, d.nextDeed++);
        c.key = id; c.region = region == null ? "" : region; c.lotKind = kind.toLowerCase(); c.price = price;
        c.x0 = Math.min(min.getX(), max.getX()); c.x1 = Math.max(min.getX(), max.getX());
        c.z0 = Math.min(min.getZ(), max.getZ()); c.z1 = Math.max(min.getZ(), max.getZ());
        c.y0 = Math.min(min.getY(), max.getY()); c.y1 = Math.max(min.getY(), max.getY());
        c.land = isLandPrice(c, price);
        d.exts.add(c); d.setDirty();
    }

    /** Nation the player must be in good standing with to buy here. */
    public static String nationOf(ServerLevel ow, Claim c) {
        // a lot's own nation wins over the map's land border, which can run past it (the Valemont airport reads as Red Mesa)
        if (net.indcomplex.factions.Nation.get(c.region) != null) return c.region;
        String n = Hooks.nationAt.at(ow, new BlockPos((c.x0 + c.x1) / 2, c.y0, (c.z0 + c.z1) / 2));
        return n != null ? n : c.region;
    }
    /** null = may buy, else the reason. */
    public static final String MINE_SHUT = "This mine is not open yet.";
    public static String blocked(ServerLevel ow, ServerPlayer p, Claim c) {
        var airport = net.indcomplex.aviation.Airports.ofLot(c);
        if (airport != null && !net.indcomplex.aviation.Airports.ready(ow.getServer(), airport)) return "This airport is not open yet. The lot is not for sale for now.";
        if (NationFactory.waiting(c)) return "A " + c.lotKind + " is being built on this lot. It is for sale once it stands.";
        if (net.indcomplex.mining.MineBuilder.shut(ow, c)) return net.indcomplex.mining.MineSale.shutReason(ow, p, c);
        if (waiting(ow, c)) return WAITING;
        String n = nationOf(ow, c);
        if (n == null || n.isEmpty()) return null;
        if ("mine_claim".equals(c.lotKind) || "quarry_claim".equals(c.lotKind)) return net.indcomplex.mining.OreWork.warBlock(p, n);
        String why = standingShort(p, n);
        return why == null ? null : why + "\nRaise it: tablet > Nations > Send a gift ($400)";
    }

    /** The standing line of a refusal, or null when this player meets the nation's standing. */
    public static String standingShort(ServerPlayer p, String n) {
        int st = Hooks.standing.get(p, n);
        return st < 0 ? "Needs standing 0 with " + net.indcomplex.factions.Nation.shortName(n) + " (you: " + st + ")" : null;
    }

    /** An unsold lot of an airport or park that has not passed its check (closed, held or being looked over): its board and tablet entry say so. */
    public static boolean shut(ServerLevel ow, Claim c) {
        if (c.owner != null) return false;
        if (net.indcomplex.mining.MineBuilder.shut(ow, c)) return true;
        var airport = net.indcomplex.aviation.Airports.ofLot(c);
        return airport != null && !net.indcomplex.aviation.Airports.ready(ow.getServer(), airport);
    }

    public static BlockPos signAt(ServerLevel ow, Claim c) {
        if (c.presetSign && c.signPos != 0L) return BlockPos.of(c.signPos);
        int x = (c.x0 + c.x1) / 2, z = c.z0 + 1;
        int y = ow.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        return new BlockPos(x, y, z);
    }
    /** A lot with no building on it: priced as bare land. */
    public static boolean land(Claim c) { return c.land; }

    /** An unsold lot whose building is still to be rebuilt (SafeSwap): it must not be sold in its old state. */
    public static boolean waiting(ServerLevel lv, Claim c) {
        if (c.owner == null && NationFactory.waiting(c)) return true;
        return c.owner == null && c.kind == Claim.Kind.EXT
                && net.indcomplex.world.SafeSwap.waitingOn(lv.getServer().overworld(), c.x0, c.z0, c.x1, c.z1) != null;
    }

    private static boolean isLandPrice(Claim c, long price) {
        return LotPrice.priced(c.lotKind) && c.bw == 0 && LotPrice.landOnly(c.region, c.lotKind, area(c), price);
    }
    public static long listPrice(Claim c) { estateBuilding(c); return LotPrice.list(c.region, c.lotKind, c.land, area(c), c.bw, c.bd); }
    private static void estateBuilding(Claim c) {
        if (c.owner != null || c.kind != Claim.Kind.EXT || c.bw > 0 || !c.lotKind.equals("workshop")
                || !c.key.matches(java.util.regex.Pattern.quote(c.region) + "_-?\\d+_-?\\d+_1")) return;
        int w = c.x1 - c.x0 + 1, d = c.z1 - c.z0 + 1;
        int lw = net.indcomplex.factions.Estate.LOT_X1 - net.indcomplex.factions.Estate.LOT_X0 + 1, ld = net.indcomplex.factions.Estate.LOT_Z1 - net.indcomplex.factions.Estate.LOT_Z0 + 1;
        boolean turned = w == ld && d == lw;
        if (!turned && !(w == lw && d == ld)) return;
        int[] s = net.indcomplex.world.Arch.landmarkSize("workshops", net.indcomplex.world.NationArt.landmarks(c.region));
        if (s != null) building(c, turned ? s[1] : s[0], turned ? s[0] : s[1]);
    }
    /** The finished building on an unsold lot is w x d (world x, z), whatever the lot measures; the price is set by the caller. */
    public static void building(ServerLevel level, String id, int w, int d) {
        PropertyData pd = PropertyData.get(level.getServer().overworld());
        for (Claim c : pd.exts) if (c.key.equals(id) && c.owner == null) { building(c, w, d); pd.setDirty(); }
    }
    static void building(Claim c, int w, int d) {
        boolean whole = w * d == area(c);
        c.bw = whole ? 0 : w; c.bd = whole ? 0 : d;
        if (!whole) c.land = false;
    }
    private static int area(Claim c) { return (c.x1 - c.x0 + 1) * (c.z1 - c.z0 + 1); }

    /** Once per world, at server start: every UNSOLD lot gets the price of LotPrice.of. Owned lots are not looked at again. */
    public static void reprice(net.minecraft.server.MinecraftServer server) {
        ServerLevel ow = server.overworld();
        if (net.indcomplex.world.SafeSwap.version(ow, "lotprices") >= 1) return;
        PropertyData d = PropertyData.get(ow);
        int changed = 0, unsold = 0, sold = 0;
        for (Claim c : d.exts) {
            if (!LotPrice.priced(c.lotKind)) continue;
            if (c.owner != null) { sold++; continue; }
            unsold++;
            long now = listPrice(c);
            if (now != c.price) { c.price = now; changed++; }
        }
        d.setDirty();
        net.indcomplex.world.SafeSwap.done(ow, "lotprices", 1);
        net.indcomplex.IndComplex.LOG.info("lot prices: {} of {} unsold lots repriced, {} owned lots left alone", changed, unsold, sold);
    }

    public static String[] lines(Claim c) {
        if (c.owner != null) return new String[]{"SOLD", c.ownerLabel(), title(c), c.region};
        if (NationFactory.waiting(c)) return new String[]{label(c.lotKind), c.region, "being built", "not for sale yet"};
        int[] f = NationFactory.size(c);
        if (f != null) return new String[]{"FINISHED " + label(c.lotKind).toUpperCase(java.util.Locale.ROOT), c.region, f[0] + " x " + f[1] + (c.lotKind.equals("workshop") ? " building" : " hall"), String.format("$%,d", c.price)};
        if (land(c) && bare(c)) return new String[]{"LAND FOR SALE", title(c), size(c), String.format("$%,d", c.price)};
        return new String[]{title(c), c.region, size(c), String.format("$%,d", c.price)};
    }
    /** Place / refresh the board of every ext lot whose chunk is loaded. Cheap; called every second. */
    public static void tick(ServerLevel ow, PropertyData d) {
        for (Claim c : d.exts) {
            SoldBoard.tick(ow, d, c);
            nameBoard(ow, c);
            OwnerSign.tick(ow, c);
            if (!c.signPlaced && !(c.presetSign && c.signPos != 0L) && !net.indcomplex.core.ChunkGate.hasBlock(ow, (c.x0 + c.x1) / 2, c.z0 + 1)) continue;
            BlockPos p = c.signPlaced ? BlockPos.of(c.signPos) : signAt(ow, c);
            if (!c.signPlaced && !c.presetSign) {   // a board the lot's own drawing stood on the ground wins over "highest block" (that was the roof)
                BlockPos own = drawnBoard(ow, c);
                if (own != null) p = own;
            }
            if (!net.indcomplex.core.ChunkGate.has(ow, p)) continue;
            if (!c.signPlaced && !net.indcomplex.core.ChunkGate.around(ow, p)) continue;   // placing a board: comes by again every second
            boolean has = ow.getBlockState(p).is(Property.FOR_SALE_SIGN.get());
            if (!has && c.signPlaced && c.owner != null) continue;   // owner removed their SOLD board: leave it
            if (!has) {
                Direction face = Direction.NORTH;
                BlockPos planned = p;
                if (c.owner != null || freeForBoard(ow, p) && (c.presetSign || !BoardSpot.onRoof(ow, c, p))) p = boardSpot(ow, c, p);   // anything with an owner: as before
                else {
                    Long again = RETRY.get(c.key);   // nothing fitted: the wide search is not repeated every second
                    if (again != null && ow.getGameTime() < again) continue;
                    boolean[] loaded = {false};
                    BoardSpot.Spot spot = BoardSpot.anywhere(ow, d, c, planned, BoardSpot.street(c, planned), loaded);
                    if (!loaded[0]) continue;
                    if (spot == null) { RETRY.put(c.key, ow.getGameTime() + 1200); sayNoBoard(ow, c, planned); continue; }
                    p = spot.at(); face = spot.face();
                    if (!net.indcomplex.core.ChunkGate.around(ow, p)) continue;
                    BlockState over = ow.getBlockState(p.above());
                    if (BoardSpot.wild(over) || BoardSpot.hedge(over)) ow.removeBlock(p.above(), false);
                    net.indcomplex.IndComplex.LOG.info("property: board for {} moved to {} facing {} ({} is taken by {} or on a roof)", c.key, p.toShortString(), face, planned.toShortString(), ow.getBlockState(planned).getBlock().getName().getString());
                }
                if (p == null || !net.indcomplex.core.ChunkGate.around(ow, p)) continue;
                ow.setBlock(p, Property.FOR_SALE_SIGN.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, face), 3);
                c.signPos = p.asLong(); c.signPlaced = true; d.setDirty();
            }
            if (has && !c.signPlaced) { c.signPos = p.asLong(); c.signPlaced = true; d.setDirty(); }
            unroof(ow, d, c);
            refresh(ow, c);
            BoardSpot.turn(ow, d, c);
        }
    }
    /** An unsold lot's board that already stands on a roof comes down to the entrance. Only our own board block is taken away. */
    private static void unroof(ServerLevel ow, PropertyData d, Claim c) {
        if (c.owner != null || c.presetSign || !c.signPlaced) return;   // a layout's own spot stands as drawn, over a drop too
        BlockPos old = BlockPos.of(c.signPos);
        if (!ow.getBlockState(old).is(Property.FOR_SALE_SIGN.get()) || !OwnerSign.loaded(ow, c) || !BoardSpot.onRoof(ow, c, old)) return;
        Long again = RETRY.get(c.key);
        if (again != null && ow.getGameTime() < again) return;
        OwnerSign.Front f = OwnerSign.front(ow, c, false);
        Direction out = f != null ? f.out() : BoardSpot.street(c, old);
        BlockPos from = BoardSpot.outside(c, f != null ? f.at() : new BlockPos((c.x0 + c.x1) / 2, c.y0 + 1, (c.z0 + c.z1) / 2), out);
        boolean[] loaded = {false};
        BoardSpot.Spot spot = BoardSpot.anywhere(ow, d, c, from, out, loaded);
        if (!loaded[0]) return;
        if (spot == null) {
            RETRY.put(c.key, ow.getGameTime() + 1200);
            net.indcomplex.IndComplex.LOG.info("property: no board for {}: none off the roof, stays at {}", c.key, old.toShortString());
            return;
        }
        ow.setBlock(old, Blocks.AIR.defaultBlockState(), 3);
        BlockState over = ow.getBlockState(spot.at().above());
        if (BoardSpot.wild(over) || BoardSpot.hedge(over)) ow.removeBlock(spot.at().above(), false);
        ow.setBlock(spot.at(), Property.FOR_SALE_SIGN.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, spot.face()), 3);
        c.signPos = spot.at().asLong(); c.turned = true; d.setDirty();
        net.indcomplex.IndComplex.LOG.info("property: board for {} brought down from the roof at {} to {} facing {}", c.key, old.toShortString(), spot.at().toShortString(), spot.face().getName());
    }
    /** A board may go into air, a plant, snow or one of our own boards: never over anything a player put there. */
    static boolean freeForBoard(ServerLevel ow, BlockPos p) {
        BlockState s = ow.getBlockState(p);
        return s.is(Property.FOR_SALE_SIGN.get()) || s.canBeReplaced() && s.getFluidState().isEmpty() && !s.hasBlockEntity();
    }
    private static final java.util.Set<String> NO_BOARD = new java.util.HashSet<>();
    private static final java.util.Map<String, Long> RETRY = new java.util.HashMap<>();
    private static BlockPos boardSpot(ServerLevel ow, Claim c, BlockPos p) {
        if (freeForBoard(ow, p)) return p;
        Direction side = p.getX() >= c.x0 && p.getX() <= c.x1 ? Direction.EAST : Direction.SOUTH;
        for (int i : new int[]{1, -1, 2, -2}) {
            BlockPos q = p.relative(side, i);
            if (net.indcomplex.core.ChunkGate.has(ow, q) && freeForBoard(ow, q) && !ow.getBlockState(q.below()).getCollisionShape(ow, q.below()).isEmpty()) return q;
        }
        sayNoBoard(ow, c, p);
        return null;
    }
    private static void sayNoBoard(ServerLevel ow, Claim c, BlockPos p) {
        if (NO_BOARD.add(c.key)) net.indcomplex.IndComplex.LOG.info("property: no board for {}: {} is taken by {}", c.key, p.toShortString(), ow.getBlockState(p).getBlock().getName().getString());
    }
    /** A nation workshop's wide front board: the unsold word, or the buyer's (player or company) name, sized like a park board. */
    private static void nameBoard(ServerLevel ow, Claim c) {
        if (!"workshop".equals(c.lotKind) || c.signs.size() != 2) return;
        List<BlockPos> cells = List.of(BlockPos.of(c.signs.get(0)), BlockPos.of(c.signs.get(1)));
        if (!NameBoard.is(cells) || !net.indcomplex.core.ChunkGate.has(ow, cells.get(0))) return;
        var l = net.indcomplex.factions.Estate.unsold(c.region);
        if (l == null) return;
        for (Direction out : Direction.Plane.HORIZONTAL) {   // the front: across the board, with the wall behind it
            if (out.getAxis() == (cells.get(0).getX() == cells.get(1).getX() ? Direction.Axis.Z : Direction.Axis.X)) continue;
            if (ow.getBlockState(cells.get(0).relative(out.getOpposite())).isAir()) continue;
            String own = NationFactory.sign(ow, c);   // a city's second workshop stands under another name
            NameBoard.write(ow, cells, out, c.owner != null ? BuildQueue.boardName(c) : own != null ? own : l.text(), "ext" + c.id, l.color());
            return;
        }
    }
    private static BlockPos drawnBoard(ServerLevel ow, Claim c) {
        for (BlockPos q : BlockPos.betweenClosed(c.x0, c.y0 + 1, c.z0, c.x1, c.y0 + 1, c.z1))
            if (net.indcomplex.core.ChunkGate.has(ow, q) && ow.getBlockState(q).is(Property.FOR_SALE_SIGN.get())) return q.immutable();
        return null;
    }
    public static void refresh(ServerLevel ow, Claim c) {
        BlockPos p = BlockPos.of(c.signPos);
        if (!c.signPlaced || !net.indcomplex.core.ChunkGate.has(ow, p)) return;
        BlockState s = ow.getBlockState(p);
        if (!s.is(Property.FOR_SALE_SIGN.get())) return;
        boolean sold = c.owner != null;
        if (s.getValue(ForSaleSignBlock.SOLD) != sold) ow.setBlock(p, s.setValue(ForSaleSignBlock.SOLD, sold), 3);
        if (ow.getBlockEntity(p) instanceof ForSaleSignBE be) {
            String[] l = lines(c);
            if (!sold && waiting(ow, c)) l[3] = "waiting for rebuild";
            if (shut(ow, c)) l[3] = "Not open yet";   // no price until the airport or park is open
            if (!java.util.Arrays.equals(be.lines, l)) be.setLines(l);
        }
    }
}
