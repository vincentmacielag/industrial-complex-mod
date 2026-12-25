/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cars;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.indcomplex.townlife.Builder;
import net.indcomplex.townlife.Plot;
import net.indcomplex.vehicles.ParkedCars;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** The car dealer: a buildable lot (kind "car_dealer", 33 x 25) with a glass showroom, six real cars on display, a clerk, and the buying and selling rules. */
public final class CarDealer {
    private CarDealer() {}
    public static final int W = 33, D = 25;
    public static final double RESALE = 0.5;

    public static void init() {
        Hooks.siteSizes.put("car_dealer", W);
        Hooks.siteBuilders.put("car_dealer", (level, centre, rot, nation, name) -> build(level, centre, rot, nation, name));
    }

    // ------------------------------------------------------------------ buying
    public static java.util.List<net.minecraft.core.BlockPos> mapSpots(ServerLevel lv) {
        return DealerData.get(lv).spots.stream().map(net.minecraft.core.BlockPos::of).toList();
    }
    private record Arm(UUID car, long until) {}
    /** handover spots of template dealers built since the game started (world coordinates); a lot without one uses the search in deliverySpot */
    /** saved handover spots (block positions of the template's delivery marks), kept in the world data so they survive a restart */
    static final class DealerData extends net.minecraft.world.level.saveddata.SavedData {
        final java.util.List<Long> spots = new java.util.ArrayList<>();
        final java.util.List<Integer> dirs = new java.util.ArrayList<>();   // facing (2D data value) of each spot, toward the street
        @Override public net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider reg) {
            long[] a = new long[spots.size()]; for (int i = 0; i < a.length; i++) a[i] = spots.get(i);
            tag.putLongArray("delivery", a);
            int[] f = new int[a.length]; for (int i = 0; i < f.length; i++) f[i] = dirs.get(i); tag.putIntArray("facing", f); return tag;
        }
        static DealerData load(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider reg) {
            DealerData d = new DealerData(); long[] a = tag.getLongArray("delivery"); int[] f = tag.getIntArray("facing");
            for (int i = 0; i < a.length; i++) { d.spots.add(a[i]); d.dirs.add(i < f.length ? f[i] : 0); } return d;
        }
        static DealerData get(ServerLevel lv) { return lv.getServer().overworld().getDataStorage().computeIfAbsent(new net.minecraft.world.level.saveddata.SavedData.Factory<>(DealerData::new, DealerData::load, null), "indc_car_dealers"); }
    }
    private static final Map<UUID, Arm> ARMED = new HashMap<>();

    public static InteractionResult clickDisplay(CivilianCar car, Player player) {
        if (car.level().isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        CarKind k = car.kind;
        if (k.price <= 0) { sp.displayClientMessage(Component.literal("Not for sale."), true); return InteractionResult.CONSUME; }
        ServerLevel lv = sp.serverLevel();
        if (sp.isSecondaryUseActive()) {
            car.setColorIndex(car.colorIndex() + 1);
            ARMED.remove(sp.getUUID());
            lv.playSound(null, car.getX(), car.getY(), car.getZ(), net.minecraft.sounds.SoundEvents.BRUSH_GENERIC, SoundSource.NEUTRAL, 1f, 1.2f);
            sp.displayClientMessage(Component.literal(k.label + " paint: " + CarKind.paintName(car.colorIndex()) + "  ($" + k.price + ")"), true);
            return InteractionResult.CONSUME;
        }
        Arm a = ARMED.get(sp.getUUID());
        long now = lv.getGameTime();
        if (a == null || !a.car.equals(car.getUUID()) || a.until < now) {
            ARMED.put(sp.getUUID(), new Arm(car.getUUID(), now + 200));
            sp.displayClientMessage(Component.literal(k.label + ", " + CarKind.paintName(car.colorIndex()) + ": $" + k.price + ". Right-click again to buy. Sneak + click changes the colour."), true);
            return InteractionResult.CONSUME;
        }
        ARMED.remove(sp.getUUID());
        purchase(sp, lv, car);
        return InteractionResult.CONSUME;
    }

    /** The sale itself (same for a double click on a display car and for the salesman's list): pay, hand the car over at the delivery bay. */
    static void purchase(ServerPlayer sp, ServerLevel lv, CivilianCar car) {
        CarKind k = car.kind;
        Vec3 spot = deliverySpot(lv, car);
        if (spot == null) { sp.displayClientMessage(Component.literal("No free place to hand over the car. Clear the front of the showroom."), true); return; }
        if (!Hooks.charge.charge(sp, k.price, "Car: " + k.label)) { sp.displayClientMessage(Component.literal("You can't afford $" + k.price + "."), true); return; }
        CivilianCar mine = Cars.TYPES.get(k).get().create(lv);
        mine.moveTo(spot.x, spot.y, spot.z, car.getYRot(), 0);
        mine.setColorIndex(car.colorIndex());
        mine.setOwner(sp);
        lv.addFreshEntity(mine);
        net.indcomplex.IndComplex.LOG.info("cars: bought {} for {}, owner={} locked={}", k.id, k.price, sp.getName().getString(), mine.locked());
        lv.playSound(null, car.getX(), car.getY(), car.getZ(), ModSounds.CASH_REGISTER.get(), SoundSource.NEUTRAL, 1f, 1f);
        sp.displayClientMessage(Component.literal("Sold! Your " + CarKind.paintName(mine.colorIndex()) + " " + k.label + " is waiting outside. Resale: 50% (/mycar sell near a dealer)."), false);
    }

    /** The car salesman's dialogue: one line on how buying works, and the list of the display models. */
    public static void talk(ServerPlayer p, net.indcomplex.townlife.TownNpc n) {
        var pg = new net.indcomplex.townlife.Talk.Page("Welcome! Pick a model and I'll have it brought round to the delivery bay out front. Or click a car twice yourself (sneak + click changes the paint).");
        pg.add("Buy a car", pl -> net.indcomplex.townlife.Talk.next(pl, carList(pl, n)));
        pg.add("Sell my car", pl -> { net.indcomplex.townlife.Talk.close(pl); sell(pl); });
        pg.add("Goodbye", net.indcomplex.townlife.Talk::close);
        net.indcomplex.townlife.Talk.open(p, n.getId(), n.npcName(), "Car salesman", pg);
    }
    private static net.indcomplex.townlife.Talk.Page carList(ServerPlayer p, net.indcomplex.townlife.TownNpc n) {
        var pg = new net.indcomplex.townlife.Talk.Page("Which one?");
        java.util.List<CivilianCar> cs = new java.util.ArrayList<>(p.serverLevel().getEntitiesOfClass(CivilianCar.class, n.getBoundingBox().inflate(40), CivilianCar::display));
        cs.sort(java.util.Comparator.comparingInt((CivilianCar c) -> c.kind.price).thenComparingInt(c -> c.getId()));
        for (CivilianCar c : cs) {
            if (c.kind.price <= 0) continue;
            UUID id = c.getUUID();
            pg.add(c.kind.label + ", " + CarKind.paintName(c.colorIndex()) + "  $" + c.kind.price, pl -> {
                var lv = pl.serverLevel();
                CivilianCar d = lv.getEntity(id) instanceof CivilianCar cc && cc.display() ? cc : null;
                if (d == null) { net.indcomplex.townlife.Talk.next(pl, new net.indcomplex.townlife.Talk.Page("Sorry, that one just went.").add("OK", net.indcomplex.townlife.Talk::close)); return; }
                net.indcomplex.townlife.Talk.close(pl);
                purchase(pl, lv, d);
            });
        }
        if (cs.isEmpty()) pg = new net.indcomplex.townlife.Talk.Page("No cars on the floor right now. Come back later.");
        pg.add("Never mind", net.indcomplex.townlife.Talk::close);
        return pg;
    }

    /** a free spot in front of the display car, preferring open air (the forecourt) */
    /** dev: the nearest saved dealer to a player: {spot, facing toward the street} or null */
    public static Object[] nearestDealer(ServerLevel lv, BlockPos from) {
        var dd = DealerData.get(lv); Object[] best = null; double bd = Double.MAX_VALUE;
        for (int i = 0; i < dd.spots.size(); i++) { BlockPos bp = BlockPos.of(dd.spots.get(i)); double d = bp.distSqr(from); if (d < bd) { bd = d; best = new Object[]{bp, Direction.from2DDataValue(dd.dirs.get(i))}; } }
        return best;
    }
    private static Vec3 deliverySpot(ServerLevel lv, CivilianCar disp) {
        // the template's own delivery spot (yellow frame in front of the door) first, when this dealer was built this session
        Vec3 best = null; double bd = 45 * 45;
        for (long l : DealerData.get(lv).spots) { BlockPos bp = BlockPos.of(l); Vec3 v = new Vec3(bp.getX() + 0.5, bp.getY(), bp.getZ() + 0.5); double d = v.distanceToSqr(disp.position()); if (d < bd) { bd = d; best = v; } }
        if (best != null) {
            var box = Cars.TYPES.get(disp.kind).get().getDimensions().makeBoundingBox(best.x, best.y, best.z).inflate(0.4, 0, 0.4);
            if (lv.noCollision(box.deflate(0.05))) return best;
        }
        double yr = disp.getYRot() * Mth.DEG_TO_RAD, fx = -Math.sin(yr), fz = Math.cos(yr), rx = Math.cos(yr), rz = Math.sin(yr);
        for (int pass = 0; pass < 2; pass++)
            for (int k = 8; k <= 26; k += 2)
                for (double lat : new double[]{0, 3.5, -3.5, 7, -7, 10.5, -10.5}) {
                    double x = disp.getX() + fx * k + rx * lat, z = disp.getZ() + fz * k + rz * lat;
                    for (int dy = 2; dy >= -2; dy--) {
                        BlockPos below = BlockPos.containing(x, disp.getY() + dy - 1, z), at = below.above();
                        if (lv.getBlockState(below).getCollisionShape(lv, below).isEmpty()) continue;
                        double top = below.getY() + lv.getBlockState(below).getCollisionShape(lv, below).max(Direction.Axis.Y);
                        if (pass == 0 && !lv.canSeeSky(at.above(2))) break;
                        var box = Cars.TYPES.get(disp.kind).get().getDimensions().makeBoundingBox(x, top, z).inflate(0.8, 0, 2.2);
                        if (lv.noCollision(box.deflate(0.05)) && lv.getBlockState(at.above()).getCollisionShape(lv, at.above()).isEmpty()) return new Vec3(x, top, z);
                        break;
                    }
                }
        return null;
    }

    // ------------------------------------------------------------------ selling
    public static boolean sell(ServerPlayer p) {
        CivilianCar c = null;
        if (p.getVehicle() instanceof CivilianCar rc) c = rc;
        else for (CivilianCar x : p.level().getEntitiesOfClass(CivilianCar.class, p.getBoundingBox().inflate(14), q -> q.ownedBy(p) && !q.display()))
            if (c == null || x.distanceToSqr(p) < c.distanceToSqr(p)) c = x;
        if (c == null) { p.sendSystemMessage(Component.literal("Park your car within 14 blocks of the dealer first, then type /mycar sell.")); return false; }
        if (c.isRemoved() || c.display()) return false;
        if (c.ownerId != null && !c.ownedBy(p)) { p.sendSystemMessage(Component.literal("That car isn't yours. Sell your own car with /mycar sell.")); return false; }
        if (c.getPassengers().stream().anyMatch(x -> x instanceof net.minecraft.world.entity.player.Player && x != p)) { p.sendSystemMessage(Component.literal("Someone else is in that car. Ask them to get out, then type /mycar sell.")); return false; }
        if (c.kind.price <= 0) { p.sendSystemMessage(Component.literal("The dealer doesn't take that car.")); return false; }
        if (c.hot) { p.sendSystemMessage(Component.literal("A stolen car? Not here. Try a fence desk.")); return false; }
        boolean dealer = !p.level().getEntitiesOfClass(CivilianCar.class, c.getBoundingBox().inflate(48), CivilianCar::display).isEmpty();
        if (!dealer) { p.sendSystemMessage(Component.literal("No car dealer within 48 blocks.")); return false; }
        long pay = Math.round(c.kind.price * RESALE * Math.max(0.3, c.health() / c.maxHealth()));
        net.minecraft.world.Containers.dropContents(p.level(), c.blockPosition(), c.trunk);
        c.ejectPassengers();
        c.discard();
        Hooks.deposit.deposit(p, pay, "Car resale");
        net.indcomplex.IndComplex.LOG.info("cars: resale {} for {}", c.kind.id, pay);
        p.sendSystemMessage(Component.literal("Sold your " + c.kind.label + " for $" + pay + " (50% of $" + c.kind.price + ", less damage)."));
        return true;
    }

    // ------------------------------------------------------------------ the building
    private static final Map<Character, String[]> FONT = new HashMap<>();
    static {
        FONT.put('A', new String[]{"010", "101", "111", "101", "101"}); FONT.put('C', new String[]{"111", "100", "100", "100", "111"});
        FONT.put('D', new String[]{"110", "101", "101", "101", "110"}); FONT.put('E', new String[]{"111", "100", "110", "100", "111"});
        FONT.put('K', new String[]{"101", "101", "110", "101", "101"}); FONT.put('M', new String[]{"101", "111", "111", "101", "101"});
        FONT.put('O', new String[]{"111", "101", "101", "101", "111"}); FONT.put('R', new String[]{"110", "101", "110", "101", "101"});
        FONT.put('S', new String[]{"111", "100", "111", "001", "111"}); FONT.put('T', new String[]{"111", "010", "010", "010", "010"});
        FONT.put('L', new String[]{"100", "100", "100", "100", "111"}); FONT.put('F', new String[]{"111", "100", "110", "100", "100"});
        FONT.put('N', new String[]{"110", "101", "101", "101", "101"}); FONT.put('W', new String[]{"101", "101", "111", "111", "101"});
        FONT.put('U', new String[]{"101", "101", "101", "101", "111"}); FONT.put('&', new String[]{"010", "101", "010", "101", "011"});
        FONT.put(' ', new String[]{"000", "000", "000", "000", "000"});
    }
    /** letters 3x5 blocks, 1 gap, centred on local x = cx, bottom row at local y, on the plane local z. Local x grows to the viewer's left, so columns run backwards. */
    private static void text(Plot p, String s, int cx, int y, int z, Block b) {
        int w = s.length() * 4 - 1, left = cx + w / 2;
        for (int i = 0; i < s.length(); i++) {
            String[] g = FONT.getOrDefault(s.charAt(i), FONT.get(' '));
            for (int r = 0; r < 5; r++) for (int c = 0; c < 3; c++) if (g[r].charAt(c) == '1') p.set(left - (i * 4 + (2 - c)), y + 4 - r, z, b);
        }
    }
    private static void standSign(Plot p, int x, int y, int z, String... lines) {
        BlockPos wpos = p.wp(x, y, z);
        p.set(x, y, z, Blocks.OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, 0), lvl -> {
            if (lvl.getBlockEntity(wpos) instanceof SignBlockEntity be) {
                var t = be.getFrontText();
                for (int i = 0; i < 4 && i < lines.length; i++) t = t.setMessage(i, Component.literal(lines[i]));
                be.setText(t, true); be.setChanged(); lvl.sendBlockUpdated(wpos, be.getBlockState(), be.getBlockState(), 3);
            }
        });
    }

    static void build(ServerLevel lv, BlockPos centre, Rotation rot, String nation, String name) {
        int ri = switch (rot) { case CLOCKWISE_90 -> 1; case CLOCKWISE_180 -> 2; case COUNTERCLOCKWISE_90 -> 3; default -> 0; };
        int pr = (ri + 2) & 3;        // plot local z = 0 is the street side; with rot NONE the street (front) is to the south
        int oy = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, centre.getX(), centre.getZ()) - 1;
        if (oy < lv.getMinBuildHeight() + 2) oy = centre.getY();
        Plot probe = new Plot(lv, centre.getX(), oy, centre.getZ(), pr, 1);
        int ox = centre.getX() - (probe.wx(W / 2, D / 2) - centre.getX()), oz = centre.getZ() - (probe.wz(W / 2, D / 2) - centre.getZ());
        Plot p = new Plot(lv, ox, oy, oz, pr, centre.getX() * 31L + centre.getZ());
        int ax = p.wx(0, 0), az = p.wz(0, 0), bx = p.wx(W - 1, D - 1), bz = p.wz(W - 1, D - 1);
        BoundingBox lot = new BoundingBox(Math.min(ax, bx), -64, Math.min(az, bz), Math.max(ax, bx), 320, Math.max(az, bz));
        if (net.indcomplex.core.Hooks.claimed.test(lot.inflatedBy(2))) { net.indcomplex.IndComplex.LOG.info("cars: dealer at {} not built, a player's land claim is there", centre.toShortString()); return; }
        if (templateBuild(lv, p, lot, nation, name, centre)) return;
        layout(p);
        float yaw = ri * 90f;
        int[][] spots = {{6, 12}, {11, 12}, {22, 12}, {27, 12}, {6, 20}, {27, 20}};
        CarKind[] kinds = {CarKind.HATCH, CarKind.SEDAN, CarKind.PICKUP, CarKind.VAN, CarKind.SPORTS, CarKind.SEDAN};
        int[] colors = {2, 0, 5, 4, 3, 1};
        p.then(() -> {
            for (int i = 0; i < spots.length; i++) {
                BlockPos w = p.wp(spots[i][0], 1, spots[i][1]);
                ParkedCars.spot(lv, w.getX() + 0.5, w.getY(), w.getZ() + 0.5, yaw, "display:" + kinds[i].id + ":" + colors[i]);
            }
            net.indcomplex.IndComplex.LOG.info("cars: dealer built at {}", centre);
        });
        Builder.submit(lv, p, lot);
    }


    /** Dealer brand per nation (the lettering used to show the country's own name, e.g. "Sunreach Federation"). Unknown nation: the name given. */
    static String dealerName(String nation, String name) {
        return switch (nation == null ? "" : nation) {
            case "ostrand" -> "Ostrand Autohaus"; case "tarnfell" -> "Garage Hohenfirn"; case "valemont" -> "Garage de la Corniche"; case "ironhaven" -> "Harbour Motor Works";
            case "red_mesa" -> "Garage du Sahel"; case "verdant" -> "Autos del Valle"; case "sunreach" -> "Sunreach Motors"; case "kaldera" -> "Kaede Motors";
            case "brinehold" -> "Island Motors"; case "saltmarsh" -> "Auto Sungai"; case "dust_reckoning" -> "Hajji Auto"; default -> name;
        };
    }

    /** Template nation id of a map nation (the map calls Ostmark "ostrand"); unknown or empty falls back to ostmark. */
    static String tplNation(String nation) {
        String n = nation == null ? "" : net.indcomplex.world.NationArt.landmarks(nation);
        return net.indcomplex.world.Arch.landmarkSize(n, "dealer") != null ? n : "ostmark";
    }

    /** The hand-drawn dealership (family dealer, 33 x 25, front = street) with every function put on its marks. False = no template, caller draws the old shell. */
    private static boolean templateBuild(ServerLevel lv, Plot p, BoundingBox lot0, String nation, String name, BlockPos centre) {
        String tn = tplNation(nation);
        int[] sz = net.indcomplex.world.Arch.landmarkSize(tn, "dealer");
        if (sz == null || sz[0] != W || sz[1] != D) return false;
        BlockPos a = p.wp(0, 0, 0), b = p.wp(W - 1, 0, D - 1);
        Direction street = p.wd(Direction.NORTH);                       // plot local z = 0 is the street side
        // seed without mirroring, so the building keeps the orientation of its marks
        long seed = 0; while (seed < 200 && new java.util.Random(seed * 31 + "dealer".hashCode()).nextBoolean()) seed++;
        net.indcomplex.world.Arch.Choice ch = null;
        for (var c : net.indcomplex.world.Arch.choices(tn, "landmark")) if (c.name().equals("dealer")) ch = c;
        if (ch == null) return false;
        net.indcomplex.world.Arch.Placed pl = net.indcomplex.world.Arch.place((x, y, z, s) -> p.ops.add(new Plot.Op(new BlockPos(x, y, z), s, null)), tn, ch,
                Math.min(a.getX(), b.getX()), p.oy, Math.min(a.getZ(), b.getZ()), street, seed, dealerName(nation, name));
        if (pl == null) return false;
        net.indcomplex.world.Blend.queue(lv, new net.indcomplex.world.Blend.Spec("dealer_" + centre.getX() + "_" + centre.getZ(), lot0.minX(), lot0.minZ(), lot0.maxX(), lot0.maxZ(), p.oy).width(4, 24).seed(centre.asLong()));   // grade the land round the lot
        // short paved apron from the street edge to the forecourt (2 rows in front of the lot, door width), ground level
        for (int x = 11; x <= 21; x++) for (int z = -2; z <= -1; z++) p.set(x, 0, z, Blocks.POLISHED_ANDESITE);
        for (int z = -2; z <= -1; z++) { p.set(10, 0, z, Blocks.STONE_BRICK_SLAB); p.set(22, 0, z, Blocks.STONE_BRICK_SLAB); }
        BoundingBox lot = new BoundingBox(lot0.minX() - 1, -64, lot0.minZ() - 1, lot0.maxX() + 1, 320, lot0.maxZ() + 1);
        for (BlockPos q : new BlockPos[]{p.wp(10, 0, -2), p.wp(22, 0, -1)}) lot = new BoundingBox(Math.min(lot.minX(), q.getX() - 1), -64, Math.min(lot.minZ(), q.getZ() - 1), Math.max(lot.maxX(), q.getX() + 1), 320, Math.max(lot.maxZ(), q.getZ() + 1));
        CarKind[] kinds = {CarKind.HATCH, CarKind.SEDAN, CarKind.PICKUP, CarKind.VAN, CarKind.SPORTS, CarKind.SEDAN};
        int[] colors = {2, 0, 5, 4, 3, 1};
        java.util.List<net.indcomplex.world.arch.Tpl.Mark> cars = new java.util.ArrayList<>(), prices = new java.util.ArrayList<>();
        for (var m : pl.marks()) switch (m.kind()) {
            case "salesman" -> p.npcs.add(new Plot.NpcSpec(m.pos(), "car_salesman", null, null, ""));
            case "display_car" -> cars.add(m);
            case "price" -> prices.add(m);
            case "delivery" -> { var dd = DealerData.get(lv); if (!dd.spots.contains(m.pos().asLong())) { dd.spots.add(m.pos().asLong()); dd.dirs.add(m.facing().get2DDataValue()); dd.setDirty(); } }
            default -> { }
        }
        String[] names = {"HATCHBACK", "SEDAN", "PICKUP", "VAN", "SPORTS CAR", "SEDAN"};
        for (int i = 0; i < prices.size() && i < kinds.length; i++) {
            var m = prices.get(i);
            markSign(p, m.pos(), m.facing(), names[i], "$" + kinds[i].price, "Click twice", "to buy");
        }
        // trees (natural or planted) standing in front of the lot hide the building and the delivery bay: clear leaves and logs in a corridor
        // 2 blocks wider than the lot on each side, 18 blocks out from the street edge (only chunks that are already loaded)
        java.util.List<BlockPos> corridor = new java.util.ArrayList<>();
        for (int x = -2; x <= W + 1; x++) for (int z = -18; z <= -1; z++) corridor.add(p.wp(x, 0, z));
        var labels = pl.labels();
        p.then(() -> {
            for (int i = 0; i < cars.size() && i < kinds.length; i++) {
                var m = cars.get(i);
                ParkedCars.spot(lv, m.pos().getX() + 0.5, m.pos().getY(), m.pos().getZ() + 0.5, m.facing().toYRot(), "display:" + kinds[i].id + ":" + colors[i]);
            }
            for (var l : labels) net.indcomplex.world.Sites.label(lv, Math.floor(l.x()) + 0.5 + l.facing().getStepX() * 0.56, l.y(), Math.floor(l.z()) + 0.5 + l.facing().getStepZ() * 0.56, l.facing(), l.scale() * 3.5f, l.text(), l.color());
            int cut = 0;
            for (BlockPos c0 : corridor) {
                if (!lv.hasChunkAt(c0)) continue;
                for (int y = p.oy + 1; y <= p.oy + 24; y++) {
                    BlockPos q = new BlockPos(c0.getX(), y, c0.getZ()); BlockState s = lv.getBlockState(q);
                    if (s.is(net.minecraft.tags.BlockTags.LEAVES) || s.is(net.minecraft.tags.BlockTags.LOGS)) { lv.setBlock(q, Blocks.AIR.defaultBlockState(), 2); cut++; }
                }
            }
            net.indcomplex.IndComplex.LOG.info("cars: dealer (template {}) built at {}, {} tree blocks cleared in front", tn, centre, cut);
        });
        Builder.submit(lv, p, lot);
        return true;
    }

    /** standing sign at a world position facing the given way (readable from that side) */
    private static void markSign(Plot p, BlockPos pos, Direction facing, String... lines) {
        int rot = Math.floorMod(Math.round(facing.toYRot() / 22.5f), 16);
        p.ops.add(new Plot.Op(pos, Blocks.OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, rot), lvl -> {
            if (lvl.getBlockEntity(pos) instanceof SignBlockEntity be) {
                var t = be.getFrontText();
                for (int i = 0; i < 4 && i < lines.length; i++) t = t.setMessage(i, Component.literal(lines[i]));
                be.setText(t, true); be.setChanged(); lvl.sendBlockUpdated(pos, be.getBlockState(), be.getBlockState(), 3);
            }
        }));
    }

    private static void layout(Plot p) {
        Block WHITE = Blocks.BRICKS, NAVY = Blocks.DARK_OAK_PLANKS, GRAY = Blocks.GRAY_CONCRETE, LIGHT = Blocks.LIGHT_GRAY_CONCRETE, BLACK = Blocks.BLACK_CONCRETE;
        // ground: forecourt, bays, showroom floor
        p.fill(0, 0, 0, W - 1, 0, D - 1, GRAY);
        p.fill(0, 0, 0, W - 1, 0, 0, LIGHT);
        for (int x : new int[]{1, 6, 11, 22, 27, 32}) for (int z = 1; z <= 6; z++) if (x < 2 || x > 31 || ((x - 1) % 5 == 0)) p.set(x, 0, z, Blocks.WHITE_CONCRETE);
        p.checker(2, 8, 30, 23, 0, Blocks.POLISHED_DIORITE, Blocks.SMOOTH_QUARTZ);
        int[][] spots = {{6, 12}, {11, 12}, {22, 12}, {27, 12}, {6, 20}, {27, 20}};
        for (int[] s : spots) { p.fill(s[0] - 3, 0, s[1] - 4, s[0] + 3, 0, s[1] + 4, LIGHT); p.fill(s[0] - 3, 0, s[1] - 4, s[0] + 3, 0, s[1] - 4, BLACK); p.fill(s[0] - 3, 0, s[1] + 4, s[0] + 3, 0, s[1] + 4, BLACK); }
        // shell: x 1..31, z 7..24, interior y 1..5, ceiling y 6
        p.fill(1, 0, 7, 31, 0, 24, Blocks.POLISHED_DIORITE);
        p.checker(2, 8, 30, 23, 0, Blocks.POLISHED_DIORITE, Blocks.SMOOTH_QUARTZ);
        for (int[] s : spots) { p.fill(s[0] - 3, 0, s[1] - 4, s[0] + 3, 0, s[1] + 4, LIGHT); p.fill(s[0] - 3, 0, s[1] - 4, s[0] + 3, 0, s[1] - 4, BLACK); p.fill(s[0] - 3, 0, s[1] + 4, s[0] + 3, 0, s[1] + 4, BLACK); }
        p.walls(1, 1, 7, 31, 5, 24, WHITE);
        p.fill(1, 1, 7, 31, 1, 7, NAVY); p.fill(1, 1, 24, 31, 1, 24, NAVY); p.fill(1, 1, 7, 1, 1, 24, NAVY); p.fill(31, 1, 7, 31, 1, 24, NAVY);   // base trim
        p.fill(1, 6, 7, 31, 6, 24, WHITE);                                      // ceiling and roof deck
        p.fill(1, 7, 8, 31, 7, 8, Blocks.SMOOTH_STONE); // parapet strip (front is the sign wall)
        for (int z = 8; z <= 24; z++) { p.set(1, 7, z, Blocks.SMOOTH_STONE); p.set(31, 7, z, Blocks.SMOOTH_STONE); }
        for (int x = 1; x <= 31; x++) p.set(x, 7, 24, Blocks.SMOOTH_STONE);
        // front glass wall (z = 7): glass y 1..5 between pillars, double door in the middle
        for (int x = 2; x <= 30; x++) for (int y = 2; y <= 5; y++) p.set(x, y, 7, Blocks.LIGHT_BLUE_STAINED_GLASS);
        for (int x : new int[]{1, 8, 14, 17, 24, 31}) for (int y = 1; y <= 5; y++) p.set(x, y, 7, Blocks.STONE_BRICKS);
        p.fill(2, 1, 7, 30, 1, 7, NAVY);
        for (int x : new int[]{15, 16}) { for (int y = 1; y <= 5; y++) p.air(x, y, 7); p.door(x, 1, 7, Blocks.OAK_DOOR, Direction.NORTH, false); for (int y = 3; y <= 5; y++) p.set(x, y, 7, Blocks.LIGHT_BLUE_STAINED_GLASS); }
        // side windows
        for (int z : new int[]{10, 11, 12, 13, 17, 18, 19, 20}) for (int y = 2; y <= 4; y++) { p.set(1, y, z, Blocks.LIGHT_BLUE_STAINED_GLASS); p.set(31, y, z, Blocks.LIGHT_BLUE_STAINED_GLASS); }
        // the sign wall (z = 7, y 6..18): navy panel with big lit letters
        p.fill(1, 6, 7, 31, 18, 7, NAVY);
        p.fill(1, 17, 7, 31, 18, 7, Blocks.SMOOTH_STONE); p.fill(1, 6, 7, 31, 6, 7, Blocks.SMOOTH_STONE);
        p.fill(1, 7, 8, 31, 18, 8, WHITE);   // wall thickness behind the panel
        text(p, "TAMARACK", 16, 11, 6, Blocks.SEA_LANTERN);
        text(p, "MOTORS", 16, 7, 6, Blocks.SEA_LANTERN);
        for (int x = 3; x <= 29; x += 2) p.set(x, 15, 6, Blocks.SEA_LANTERN);          // lit underline? above the letters
        p.fill(2, 16, 6, 30, 16, 6, Blocks.AIR);
        for (int x = 2; x <= 30; x++) p.set(x, 16, 6, WHITE);
        // canopy over the door (below the sign wall letters)
        p.fill(13, 6, 4, 18, 6, 6, WHITE);
        for (int x : new int[]{13, 18}) { p.set(x, 1, 4, WHITE); p.set(x, 2, 4, WHITE); p.set(x, 3, 4, WHITE); p.set(x, 4, 4, WHITE); p.set(x, 5, 4, WHITE); }
        // ceiling lamps flush in the ceiling layer
        for (int x = 4; x <= 28; x += 6) for (int z = 10; z <= 22; z += 4) p.set(x, 6, z, Blocks.SEA_LANTERN);
        for (int x : new int[]{15, 16}) p.set(x, 6, 9, Blocks.SEA_LANTERN);
        // roof deck detail: vents, skylight strip, AC boxes
        for (int x = 5; x <= 27; x += 11) { p.fill(x, 7, 16, x + 2, 8, 18, Blocks.GRAY_CONCRETE); p.fill(x, 9, 16, x + 2, 9, 18, Blocks.IRON_BARS); }
        for (int x = 4; x <= 28; x += 4) p.set(x, 7, 12, Blocks.IRON_TRAPDOOR);
        // red carpet runway from the door to the counter, free 2-wide path
        p.fill(15, 1, 8, 16, 1, 20, Blocks.RED_CARPET);
        // counter + clerk at the back, facing the door
        p.fill(13, 1, 21, 19, 1, 21, Blocks.QUARTZ_BLOCK); p.fill(13, 2, 21, 19, 2, 21, Blocks.QUARTZ_SLAB);
        for (int x = 12; x <= 20; x += 8) p.fill(x, 1, 21, x, 1, 22, Blocks.QUARTZ_BLOCK);
        p.fill(13, 1, 23, 19, 1, 23, Blocks.SPRUCE_PLANKS); p.set(15, 2, 23, Blocks.POTTED_FERN);
        p.fill(12, 2, 24, 20, 4, 24, Blocks.BLUE_WOOL);
        p.npc(16, 1, 22, "car_salesman");
        p.wallSign(16, 3, 24, Direction.SOUTH, Blocks.OAK_WALL_SIGN, "SALES", "Right-click a car", "twice to buy it", "Sneak+click: paint");
        p.wallSign(4, 3, 24, Direction.SOUTH, Blocks.OAK_WALL_SIGN, "TRADE-IN", "Park by the shop", "type /mycar sell", "You get 50%");
        // paint chips on the back wall
        for (int i = 0; i < 8; i++) { p.set(24 - i * 1, 2, 24, new Block[]{Blocks.RED_WOOL, Blocks.BLUE_WOOL, Blocks.GREEN_WOOL, Blocks.YELLOW_WOOL, Blocks.WHITE_WOOL, Blocks.GRAY_WOOL, Blocks.LIGHT_GRAY_WOOL, Blocks.ORANGE_WOOL}[i]); }
        for (int i = 0; i < 8; i++) p.set(24 - i, 3, 24, Blocks.SMOOTH_STONE);
        // price boards in front of each car (read from the door side)
        String[] names = {"HATCHBACK", "SEDAN", "PICKUP", "VAN", "SPORTS CAR", "SEDAN"};
        int[] prices = {CarKind.HATCH.price, CarKind.SEDAN.price, CarKind.PICKUP.price, CarKind.VAN.price, CarKind.SPORTS.price, CarKind.SEDAN.price};
        for (int i = 0; i < spots.length; i++) standSign(p, spots[i][0], 1, spots[i][1] - 4, names[i], "$" + prices[i], "Click twice", "to buy");
        // forecourt: lamp posts at the corners (never in front of the sign), planters, pickup bays
        for (int x : new int[]{0, 32}) { p.pillar(x, 1, 5, 1, Blocks.COBBLESTONE_WALL); p.set(x, 6, 1, Blocks.SEA_LANTERN); }
        for (int x : new int[]{4, 28}) { p.set(x, 1, 6, Blocks.POTTED_FERN); }
        for (int x : new int[]{12, 20}) { p.set(x, 1, 6, Blocks.POTTED_FERN); }
        p.wallSign(2, 3, 7, Direction.NORTH, Blocks.OAK_WALL_SIGN, "OPEN", "9 to 9", "", "");
    }
}
