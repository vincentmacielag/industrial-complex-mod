/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import net.indcomplex.business.BizData;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Prices;
import net.indcomplex.factions.PlayerThings;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.oil.Oil;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.turnkey.Turnkey;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class OilInstall {
    private OilInstall() {}

    /** kinds 0..5 are {@link UnitKind} by ordinal (TANK is 5), 6 is the pumpjack */
    public static final int KINDS = 7, TANK = UnitKind.TANK.ordinal(), PUMP = 6, MAX_PUMPS = 48, OLD_MAX = 24;
    public static int maxPumps() { return Lanes.on("pumps") ? MAX_PUMPS : OLD_MAX; }
    /** pumpjacks set up in one go */
    private static final int AT_ONCE = 6;
    public static final String[] NAMES = {"Main Refinery Unit", "Gasoline Unit", "Diesel Unit", "Jet Fuel Unit", "Barrel Filler", "Storage tank", "Pumpjack"};
    /** what the screen proposes: one of each unit, a tank for each product, the plan's 14 pumpjacks */
    public static final int[] START = {1, 1, 1, 1, 1, 5, 14};
    private static final int SPACING = 14, MARGIN = 6;

    public static long each(int kind) {
        long list = kind == PUMP ? Prices.base("indcomplex:oil_pumpjack") : UnitKind.values()[kind].price;
        return list + net.indcomplex.turnkey.Spots.fee(list);
    }

    private static int kind(String key) {
        if (key.startsWith("tank#")) return TANK;
        if (key.startsWith("pump#")) return PUMP;
        OilPlots.Spot s = OilUnits.spot(key);
        return s == null ? -1 : s.kind().ordinal();
    }

    private static int pending(RefinerySite s, int kind) {
        int n = 0;
        for (String key : s.due.keySet()) if (kind(key) == kind) n++;
        return n;
    }

    /** Spots of this kind that are empty and not paid for. */
    public static int free(RefinerySite s, int kind) {
        if (kind == PUMP) return Math.max(0, maxPumps() - s.pumpjacks.size() - pending(s, PUMP));
        if (kind == TANK) return Math.max(0, RefinerySite.TANKS - s.tanks.size() - pending(s, TANK));
        int n = 0;
        for (OilPlots.Spot sp : OilPlots.spots())
            if (sp.kind().ordinal() == kind && !s.units.containsKey(sp.id()) && !s.due.containsKey(sp.id())) n++;
        return n;
    }

    /** The empty places the wish takes, with what each costs. */
    private static Map<String, Long> lines(RefinerySite s, int[] want) {
        Map<String, Long> out = new LinkedHashMap<>();
        for (int k = 0; k < Math.min(KINDS, want.length); k++) {
            int n = Math.min(want[k], free(s, k));
            if (k == TANK) {
                for (int i = 0; i < RefinerySite.TANKS && n > 0; i++)
                    if (!s.tanks.containsKey(i) && !s.due.containsKey("tank#" + i)) { out.put("tank#" + i, each(k)); n--; }
            } else if (k == PUMP) {
                for (int i = 0; n > 0; i++) if (!s.due.containsKey("pump#" + i)) { out.put("pump#" + i, each(k)); n--; }
            } else {
                for (OilPlots.Spot sp : OilPlots.spots())
                    if (n > 0 && sp.kind().ordinal() == k && !s.units.containsKey(sp.id()) && !s.due.containsKey(sp.id())) { out.put(sp.id(), each(k)); n--; }
            }
        }
        return out;
    }

    private static long sum(Map<String, Long> m) { return m.values().stream().mapToLong(Long::longValue).sum(); }

    public static long total(RefinerySite s, int[] want) { return sum(lines(s, want)); }

    /** What the paying account has. */
    static long funds(MinecraftServer server, RefinerySite s) {
        if (s.biz.isEmpty()) return EconData.get(server).balance(s.owner);
        BizData.Biz b = BizData.get(server).biz.get(s.biz);
        return b == null ? 0 : b.balance;
    }

    /** Before the building is ordered with equipment: everything that would refuse the equipment. Null = go on. */
    static String blocked(ServerPlayer p, RefinerySite s, long building, long equipment, long shown) {
        if (!Turnkey.on()) return Turnkey.OFF;
        if (!OilStaff.manages(p, s)) return "Only the owner (or a partner of the company) can buy equipment.";
        if (equipment > shown) return "The price changed. Look at the list again.";
        if (funds(p.server, s) < building + equipment) return "Building and equipment cost " + OilLand.money(building + equipment) + " and the account cannot pay it.";
        BizData.Biz b = s.biz.isEmpty() ? null : BizData.get(p.server).biz.get(s.biz);
        return b == null ? null : overLimit(b, p.getUUID(), building, equipment);
    }

    /** A partner's spending limit counts for each of the charges, as BizOps.spend does. */
    static String overLimit(BizData.Biz b, java.util.UUID u, long... amounts) {
        for (long amt : amounts)
            if (b.role(u) == BizData.PARTNER && b.limit.getOrDefault(u, 0L) > 0 && amt > b.limit.get(u))
                return "Your limit is " + OilLand.money(b.limit.get(u)) + " a time; this needs " + OilLand.money(amt) + ". Nothing was charged.";
        return null;
    }

    /** The first tank that neither stands nor is paid for, -1 when there is none. */
    static int freeTank(RefinerySite s) {
        for (int i = 0; i < RefinerySite.TANKS; i++) if (!s.tanks.containsKey(i) && !s.due.containsKey("tank#" + i)) return i;
        return -1;
    }

    /**
     * "" when the next free place of this kind can be set up now (or the building is not up yet: paid places are set up once built),
     * else one plain sentence saying which and why. Looks at one spot (pumpjacks: up to the first clear place), so a screen may ask.
     */
    public static String why(MinecraftServer server, RefinerySite s, int kind) {
        if (kind < 0 || kind >= KINDS) return "";
        int[] want = new int[KINDS];
        want[kind] = 1;
        Map<String, Long> next = lines(s, want);
        if (next.isEmpty()) return NAMES[kind] + ": every place is already filled or paid for.";
        return s.facility ? whyKey(server, s, next.keySet().iterator().next()) : "";
    }

    /** The same for one place (a key of lines()) of a standing building. */
    private static String whyKey(MinecraftServer server, RefinerySite s, String key) {
        OilPlots.Plot plot = OilPlots.plot(s.plot);
        if (plot == null) return "";
        ServerLevel lv = server.overworld();
        int k = kind(key);
        if (k == PUMP) {
            if (Lanes.on("pumps")) return PumpLayout.room(lv, plot, s, 1) > 0 ? "" : "Pumpjack: no clear, flat place is left on the field.";
            if (!slots(lv, plot, 1).isEmpty()) return "";
            return allLoaded(lv, plot.field()) ? "Pumpjack: no clear, flat place is left on the field." : "Pumpjack: the field is too far away. Walk closer.";
        }
        OilPlots.Spot sp = k == TANK ? tankSpot(Integer.parseInt(key.substring(5))) : OilUnits.spot(key);
        if (sp == null) return "";
        String name = NAMES[k] + " " + sp.id().replaceAll("^\\D+", "");
        int floor = floor(server, s, plot);
        if (floor == OilPlantData.NONE || !loaded(lv, plot, sp)) return name + " is too far away. Walk closer.";
        BlockPos q = OilPlant.inTheWay(lv, plot, sp, floor);
        if (q == null) return "";
        String what = lv.getBlockState(q).getBlock().getName().getString().toLowerCase(java.util.Locale.ROOT);
        return name + ": " + ("aeiou".indexOf(what.charAt(0)) >= 0 ? "an " : "a ") + what + " is in the way at " + q.getX() + " " + q.getY() + " " + q.getZ() + ".";
    }

    private static boolean allLoaded(ServerLevel lv, OilPlots.Rect r) {
        for (int cx = r.x0() >> 4; cx <= r.x1() >> 4; cx++)
            for (int cz = r.z0() >> 4; cz <= r.z1() >> 4; cz++) if (!lv.hasChunk(cx, cz)) return false;
        return true;
    }

    /** Why the first of these places that is not in placed cannot be set up. */
    private static String whyNot(MinecraftServer server, RefinerySite s, Map<String, Long> asked, Map<String, Long> placed) {
        for (String key : asked.keySet()) {
            if (placed.containsKey(key)) continue;
            String no = whyKey(server, s, key);
            if (!no.isEmpty()) return no;
        }
        return "There is no clear place for the rest.";
    }

    /** Buys and sets up. shown = the total the player confirmed: never more is taken. Returns the sentence to show. */
    public static String buy(ServerPlayer p, RefinerySite s, int[] want, long shown) {
        if (!Lanes.on("oil")) return "The oil business is switched off on this server.";
        if (!Turnkey.on()) return Turnkey.OFF;
        if (!OilStaff.manages(p, s)) return "Only the owner (or a partner of the company) can buy equipment.";
        if (!s.facility && !Facility.ordered(p.server, s.plot)) return "Order the refinery building first.";
        Map<String, Long> lines = lines(s, want);
        if (lines.isEmpty()) return "Every one of these places is already filled or paid for.";
        String left = "";
        if (s.facility) {   // the building stands: only what can be placed now is charged
            Map<String, Long> asked = lines;
            lines = placeable(p.server, s, asked);
            if (lines.isEmpty()) return whyNot(p.server, s, asked, lines) + " Nothing was charged.";
            if (lines.size() < asked.size()) left = " " + (asked.size() - lines.size()) + " were not charged. " + whyNot(p.server, s, asked, lines);
        }
        long total = sum(lines);
        if (total > shown) return "The price changed. Look at the list again.";
        if (!Facility.charge(p, s, total, "Refinery equipment, installed")) return "This costs " + OilLand.money(total) + " and the account cannot pay it.";
        s.due.putAll(lines);
        OilSites.get(p.server).setDirty();
        if (!s.facility) return "Equipment paid: " + OilLand.money(total) + ", set up once built.";
        install(p.server, s);
        int waiting = 0;
        for (String key : lines.keySet()) if (s.due.containsKey(key)) waiting++;
        return "Equipment bought for " + OilLand.money(total) + ": " + lines.size() + " pieces" + (waiting == 0 ? " set up." : ", " + waiting + " of them are set up in the next moments.") + left;
    }

    private static int floor(MinecraftServer server, RefinerySite s, OilPlots.Plot plot) {
        OilPlantData data = OilPlantData.get(server);
        OilPlantData.Plant pl = data.plant(s.plot);
        if (pl.floor == OilPlantData.NONE) {
            pl.floor = OilPlant.findFloor(server.overworld(), plot);
            if (pl.floor != OilPlantData.NONE) data.setDirty();
        }
        return pl.floor;
    }

    private static boolean loaded(ServerLevel lv, OilPlots.Plot plot, OilPlots.Spot sp) {
        OilPlots.Rect r = plot.rect(sp.u(), sp.v(), sp.w(), sp.d());
        for (int cx = r.x0() >> 4; cx <= r.x1() >> 4; cx++)
            for (int cz = r.z0() >> 4; cz <= r.z1() >> 4; cz++) if (!lv.hasChunk(cx, cz)) return false;
        return true;
    }

    private static OilPlots.Spot tankSpot(int n) { return OilUnits.spot("tank" + (n + 1)); }

    private static Map<String, Long> placeable(MinecraftServer server, RefinerySite s, Map<String, Long> lines) {
        Map<String, Long> out = new LinkedHashMap<>();
        OilPlots.Plot plot = OilPlots.plot(s.plot);
        if (plot == null) return out;
        ServerLevel lv = server.overworld();
        int floor = floor(server, s, plot), pumps = 0;
        for (var e : lines.entrySet()) {
            int k = kind(e.getKey());
            if (k == PUMP) { pumps++; continue; }
            OilPlots.Spot sp = k == TANK ? tankSpot(Integer.parseInt(e.getKey().substring(5))) : OilUnits.spot(e.getKey());
            if (floor != OilPlantData.NONE && sp != null && loaded(lv, plot, sp) && OilPlant.room(lv, plot, sp, floor)) out.put(e.getKey(), e.getValue());
        }
        int room = pumps == 0 ? 0 : Lanes.on("pumps") ? PumpLayout.room(lv, plot, s, pumps) : slots(lv, plot, pumps).size();
        for (var e : lines.entrySet()) if (kind(e.getKey()) == PUMP && room-- > 0) out.put(e.getKey(), e.getValue());
        return out;
    }

    /** Up to n clear places for a pumpjack on the field, in loaded chunks: on natural ground, nothing but air and loose plants in the way. */
    static List<BlockPos> slots(ServerLevel lv, OilPlots.Plot plot, int n) {
        List<BlockPos> out = new ArrayList<>();
        OilPlots.Rect f = plot.field();
        for (int x = f.x0() + MARGIN; x <= f.x1() - MARGIN && out.size() < n; x += SPACING)
            for (int z = f.z0() + MARGIN; z <= f.z1() - MARGIN && out.size() < n; z += SPACING) {
                if (!lv.hasChunk(x >> 4, z >> 4)) continue;
                BlockPos origin = new BlockPos(x, lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
                if (clear(lv, f, origin)) out.add(origin);
            }
        return out;
    }

    private static boolean clear(ServerLevel lv, OilPlots.Rect field, BlockPos origin) {
        AABB box = null;
        for (BlockPos q : Multiblock.cells(origin, Direction.SOUTH, Oil.PUMPJACK.get().type)) {
            if (!field.has(q.getX(), q.getZ()) || !lv.hasChunk(q.getX() >> 4, q.getZ() >> 4)) return false;
            BlockState now = lv.getBlockState(q);
            if (!now.isAir() && !(now.canBeReplaced() && now.getFluidState().isEmpty())) return false;
            if (q.getY() == origin.getY()) {
                BlockState under = lv.getBlockState(q.below());
                if (!under.isFaceSturdy(lv, q.below(), Direction.UP) || !PlayerThings.natural(under)) return false;
            }
            box = box == null ? new AABB(q) : box.minmax(new AABB(q));
        }
        return lv.getEntitiesOfClass(LivingEntity.class, box).isEmpty();
    }

    private static Product nextTank(RefinerySite s) {
        Product[] order = {Product.CRUDE, Product.REFINED, Product.GASOLINE, Product.DIESEL, Product.JET};
        Product best = order[0];
        int fewest = Integer.MAX_VALUE;
        for (Product q : order) {
            int n = (int) s.tanks.values().stream().filter(x -> x == q).count();
            if (n < fewest) { fewest = n; best = q; }
        }
        return best;
    }

    /** Sets up what is paid. Far away = waits; blocked or filled by hand meanwhile = paid back. */
    static void install(MinecraftServer server, RefinerySite s) {
        OilPlots.Plot plot = OilPlots.plot(s.plot);
        if (plot == null || !s.facility || s.due.isEmpty()) return;
        ServerLevel lv = server.overworld();
        int floor = floor(server, s, plot);
        if (floor == OilPlantData.NONE) return;
        OilPlantData.Plant pl = OilPlantData.get(server).plant(s.plot);
        long back = 0;
        int done = 0, pumps = 0;
        for (var it = s.due.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            int k = kind(e.getKey());
            if (k == PUMP) { pumps++; continue; }
            int number = k == TANK ? Integer.parseInt(e.getKey().substring(5)) : -1;
            OilPlots.Spot sp = k == TANK ? tankSpot(number) : OilUnits.spot(e.getKey());
            boolean taken = sp == null || (k == TANK ? s.tanks.containsKey(number) : s.units.containsKey(sp.id()));
            if (!taken && !loaded(lv, plot, sp)) continue;
            if (taken || !OilPlant.room(lv, plot, sp, floor)) back += e.getValue();
            else {
                if (k == TANK) s.tanks.put(number, nextTank(s));
                else { s.units.put(sp.id(), sp.kind()); pl.off.remove(sp.id()); }
                done++;
            }
            it.remove();
        }
        if (pumps > 0 && Lanes.on("pumps")) {
            // the old ones move into the layout first; then each new one takes the next place of it
            if (PumpMove.pending(s, plot).isEmpty()) {
                int ticks = net.indcomplex.oil.PumpjackBlockEntity.ticksPerBarrel(OilLand.RICHNESS), n = 0;
                for (var it = s.due.entrySet().iterator(); it.hasNext() && n < AT_ONCE; ) {
                    var e = it.next();
                    if (kind(e.getKey()) != PUMP) continue;
                    BlockPos q = null;
                    boolean wait = false;
                    if (s.pumpjacks.size() < maxPumps())
                        for (int[] place : PumpLayout.places(plot.field())) {
                            if (PumpLayout.taken(place, s.pumpjacks)) continue;
                            if (!PumpLayout.ready(lv, place[0], place[1])) { wait = true; break; }
                            q = PumpLayout.spot(lv, plot, place, java.util.Set.of(), ticks);
                            if (q != null) break;
                        }
                    if (wait) break;
                    if (q == null) back += e.getValue();
                    else { place(lv, s, q, e.getValue()); done++; n++; }
                    it.remove();
                }
            }
        } else if (pumps > 0) {
            List<BlockPos> at = slots(lv, plot, pumps);
            boolean all = true;
            OilPlots.Rect f = plot.field();
            for (int cx = f.x0() >> 4; cx <= f.x1() >> 4; cx++)
                for (int cz = f.z0() >> 4; cz <= f.z1() >> 4; cz++) all &= lv.hasChunk(cx, cz);
            int i = 0;
            for (var it = s.due.entrySet().iterator(); it.hasNext(); ) {
                var e = it.next();
                if (kind(e.getKey()) != PUMP) continue;
                if (s.pumpjacks.size() < OLD_MAX && i < at.size()) {
                    place(lv, s, at.get(i++), e.getValue());
                    done++;
                } else if (s.pumpjacks.size() >= OLD_MAX || all) back += e.getValue();   // the whole field was seen and there is no place
                else continue;
                it.remove();
            }
        }
        if (done == 0 && back == 0) return;
        OilUnits.refresh(s, pl, lv.getGameTime());
        OilPlantData.get(server).setDirty();
        OilSites.get(server).setDirty();
        OilPlant.sync(lv, s);
        if (back > 0) {
            OilStaff.pay(server, s, back, "Refinery equipment not installed");
            OilStaff.tell(server, s, "Some equipment could not be placed (blocked or already filled): " + OilLand.money(back) + " was paid back.");
        }
    }

    static void place(ServerLevel lv, RefinerySite s, BlockPos q, long paid) {
        var block = Oil.PUMPJACK.get();
        BlockState st = block.defaultBlockState().setValue(net.indcomplex.machine.MultiblockControllerBlock.FACING, Direction.SOUTH);
        lv.setBlock(q, st, 3);
        block.setPlacedBy(lv, q, st, null, new ItemStack(block));
        ShopRegistry.owner(lv, q, s.owner);
        // what was paid for the pumpjack itself, without the installation fee
        if (lv.getBlockEntity(q) instanceof net.indcomplex.machine.MultiblockBlockEntity pj) pj.setListPaid(paid * 10 / 11);
        s.pumpjacks.add(q.asLong());
    }

    /** Pays back everything that is paid and not set up: cancelled order, sold plot. */
    static long refundAll(MinecraftServer server, RefinerySite s) {
        long back = sum(s.due);
        s.due.clear();
        if (back > 0) OilStaff.pay(server, s, back, "Refinery equipment not installed");
        OilSites.get(server).setDirty();
        return back;
    }

    static void tick(ServerTickEvent.Post e) {
        MinecraftServer server = e.getServer();
        if (server.getTickCount() % 20 != 0 || !Lanes.on("oil")) return;
        for (RefinerySite s : OilSites.get(server).sites.values())
            if (s.facility && !s.due.isEmpty() && (server.getTickCount() % 100 == 40 || s.due.keySet().stream().anyMatch(k -> kind(k) == PUMP)) && OilSiteModule.present(server, s.owner, s.biz)) install(server, s);
    }
}
