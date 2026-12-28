/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.install;

import net.indcomplex.IndComplex;
import net.indcomplex.aero.AeroGate;
import net.indcomplex.campus.Campus;
import net.indcomplex.campus.CampusData;
import net.indcomplex.campus.Order;
import net.indcomplex.campus.Preset;
import net.indcomplex.campus.Presets;
import net.indcomplex.campus.Slot;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.construct.Looks;
import net.indcomplex.construct.Plans;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.machine.MachinePartBlockEntity;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.MultiblockControllerBlock;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.pharmalab.CleanZone;
import net.indcomplex.power.GeneratorBE;
import net.indcomplex.power.PowerGrid;
import net.indcomplex.power.TownPower;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.space.Big;
import net.indcomplex.space.Kits;
import net.indcomplex.space.SpaceData;
import net.indcomplex.space.site.Assembly;
import net.indcomplex.space.site.PieceBlock;
import net.indcomplex.space.site.SiteNumbers;
import net.indcomplex.space.site.TestSite;
import net.indcomplex.space.site.Tower;
import net.indcomplex.turnkey.Placed;
import net.indcomplex.turnkey.Spot;
import net.indcomplex.turnkey.Spots;
import net.indcomplex.turnkey.Turnkey;
import net.indcomplex.turnkey.power.SiteData;
import net.indcomplex.turnkey.power.SitePower;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

final class TurnkeyCheck {
    private TurnkeyCheck() {}

    private static final String[] PIECES = {"chip_fab_shell", "computer_factory", "med_works", "warehouse", "data_hall", "power_yard",
            "factory", "complex", "aerospace_works", "hangar", "test_site"};
    private static final int FLOOR = 180, FLAGS = 2 | 16, GONE = 2 | 16 | 32, CLAIM = -3503;
    private static final long GIVEN = 2_000_000_000L;
    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-00000035b003");

    static void init() {
        Checks.add("turnkey", r -> {
            if (!r.check("turnkey is switched on", Turnkey.on())) { r.done(); return; }
            new Run(r, PIECES, true).start();
        });
        // 042 airdef: the control center alone, in every look: whole room and small room
        Checks.add("turnkey_ops", r -> {
            if (!r.check("turnkey is switched on", Turnkey.on())) { r.done(); return; }
            new Run(r, new String[]{net.indcomplex.airdef.AirDef.CENTER}, false).start();
        });
    }

    private static final class Run {
        final Checks.Report r;
        final MinecraftServer server;
        final ServerLevel lv;
        final ServerPlayer p;
        final BlockPos spawn;
        final long had;
        final Deque<Runnable> steps = new ArrayDeque<>();
        final List<BlockPos> put = new ArrayList<>();
        /** what was in the deed's air before anything was built: everything else there is the check's own and is taken away */
        private final java.util.Set<Long> kept = new java.util.HashSet<>();
        final List<ConstructData.Site> sites = new ArrayList<>();
        final List<long[]> forced = new ArrayList<>();
        final Set<String> notes = new LinkedHashSet<>();
        Claim deed;
        int gap = 1;

        final String[] pieces;
        final boolean launch;

        Run(Checks.Report r, String[] pieces, boolean launch) {
            this.r = r; this.pieces = pieces; this.launch = launch;
            server = r.server;
            lv = server.overworld();
            p = net.neoforged.neoforge.common.util.FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(ID, "TurnkeyBuyer"));
            spawn = lv.getSharedSpawnPos();
            had = Bank.balance(p);
        }

        void start() {
            Bank.pay(server, ID, GIVEN, "Self check");
            Install.standIn = p;
            for (String id : pieces) {
                Catalogue.Piece piece = Catalogue.piece(id);
                if (!r.check(id + " is on the price list", piece != null)) continue;
                List<Integer> looks = Looks.of(id).isEmpty() ? List.of(0) : Looks.of(id);
                steps.add(() -> cancels(piece, looks.get(0)));
                if (id.equals(net.indcomplex.airdef.AirDef.CENTER)) for (int style : looks) steps.add(() -> chest(piece, style));
                for (int style : looks) {
                    String look = id + " " + (style == 0 ? "plain" : Looks.name(style));
                    List<Spot> spots = Rooms.spots(lv, id, 0, style);
                    r.check(look + ": every needed spot has a place", spots.stream().noneMatch(t -> t.needed() && t.auto()));
                    for (String set : Install.sets(spots)) facility(piece, style, set, look + (set.isEmpty() ? "" : " " + set));
                }
            }
            if (launch) for (int style : Looks.of("launch_control")) steps.add(() -> launch(style));
            steps.add(() -> {
                for (String n : notes) IndComplex.LOG.info("CHECK turnkey NOTE {}", n);
                end();
                r.done();
            });
            next();
        }

        private void next() {
            Runnable s = steps.poll();
            if (s == null) return;
            r.after(gap, () -> {
                gap = 1;
                try {
                    s.run();
                } catch (Throwable e) {
                    IndComplex.LOG.error("[turnkey] self check", e);
                    r.check("no error", false, e.toString());
                    clear();
                    end();
                    r.done();
                    return;
                }
                next();
            });
        }

        private void end() {
            Install.standIn = null;
            for (long[] c : forced) lv.setChunkForced((int) c[0], (int) c[1], false);
            forced.clear();
            long extra = Bank.balance(p) - had;
            if (extra > 0) EconData.get(server).add(ID, -extra, "Self check", Bank.day(server));
        }

        // -------------------------------------------------------------- ground
        private void claim(int x0, int z0, int x1, int z1) {
            deed = new Claim(Claim.Kind.DEED, CLAIM);
            deed.owner = ID; deed.x0 = x0; deed.z0 = z0; deed.x1 = x1; deed.z1 = z1;
            PropertyData.get(lv).deeds.add(deed);
            for (int x = x0 >> 4; x <= x1 >> 4; x++) for (int z = z0 >> 4; z <= z1 >> 4; z++) {
                lv.getChunk(x, z);
                if (lv.setChunkForced(x, z, true)) forced.add(new long[]{x, z});
            }
            kept.clear();
            for (BlockPos q : air()) if (!lv.getBlockState(q).isAir()) kept.add(q.asLong());
        }

        private Plans.Plan plan(Catalogue.Piece piece, int style, int rot, int cx, int cz) {
            return Plans.piece(lv, piece, 0, style, rot, cx, cz, FLOOR);
        }

        /** Lays the plan on a slab and registers the finished building. Null when there is no plan or the air is taken. */
        private ConstructData.Site build(Catalogue.Piece piece, int style, int rot, int cx, int cz, Plans.Plan plan) {
            for (int x = plan.x0; x <= plan.x1; x++) for (int z = plan.z0; z <= plan.z1; z++) {
                BlockPos q = new BlockPos(x, FLOOR, z);
                if (lv.getBlockState(q).isAir()) { lv.setBlock(q, Blocks.STONE.defaultBlockState(), FLAGS); put.add(q); }
            }
            for (var e : plan.blocks.entrySet()) if (!e.getValue().isAir()) {
                lv.setBlock(e.getKey(), e.getValue(), FLAGS);
                put.add(e.getKey().immutable());
            }
            ConstructData cd = ConstructData.get(lv);
            ConstructData.Site c = new ConstructData.Site();
            c.id = cd.nextId++;
            c.owner = ID; c.what = piece.id(); c.style = style; c.rot = rot; c.cx = cx; c.cz = cz; c.floorY = FLOOR; c.done = true;
            c.x0b = plan.x0; c.z0b = plan.z0; c.x1b = plan.x1; c.z1b = plan.z1;
            cd.sites.put(c.id, c);
            cd.setDirty();
            sites.add(c);
            return c;
        }

        /** One building alone on its own deed at spawn. */
        private ConstructData.Site alone(Catalogue.Piece piece, int style, String name) {
            Plans.Plan plan = plan(piece, style, 0, spawn.getX(), spawn.getZ());
            if (!r.check(name + ": can be planned", plan != null)) return null;
            for (BlockPos q : plan.blocks.keySet())
                if (!lv.getBlockState(q).isAir()) { r.check(name + ": room in the air at spawn", false, q.toShortString() + " " + lv.getBlockState(q)); return null; }
            claim(plan.x0 - 4, plan.z0 - 4, plan.x1 + 4, plan.z1 + 4);
            return build(piece, style, 0, spawn.getX(), spawn.getZ(), plan);
        }

        private Iterable<BlockPos> air() { return BlockPos.betweenClosed(deed.x0, FLOOR - 8, deed.z0, deed.x1, FLOOR + 80, deed.z1); }

        private void clear() {
            for (int pass = 0; pass < 2; pass++)
                for (int i = put.size() - 1; i >= 0; i--)
                    if (!lv.getBlockState(put.get(i)).isAir()) lv.setBlock(put.get(i), Blocks.AIR.defaultBlockState(), GONE);
            // blocks that came with a placement (lamp heads, flowing water) are on no list
            if (deed != null)
                for (BlockPos q : air()) if (!lv.getBlockState(q).isAir() && !kept.contains(q.asLong())) lv.setBlock(q, Blocks.AIR.defaultBlockState(), GONE);
            if (deed != null)
                for (ItemEntity e : lv.getEntitiesOfClass(ItemEntity.class, new AABB(deed.x0, FLOOR - 8, deed.z0, deed.x1 + 1, FLOOR + 140, deed.z1 + 1))) e.discard();
            InstallData d = InstallData.get(server);
            d.lines.values().removeIf(l -> l.account.player().equals(ID));
            d.setDirty();
            CampusData.get(server).orders.values().removeIf(o -> o.claimId == CLAIM);
            CampusData.get(server).setDirty();
            for (ConstructData.Site c : sites) ConstructData.get(lv).sites.remove(c.id);
            ConstructData.get(lv).setDirty();
            if (deed != null) {
                SiteData.get(lv).loads.remove(TownPower.key(deed));
                PropertyData.get(lv).deeds.remove(deed);
            }
            put.clear();
            sites.clear();
            deed = null;
        }

        // -------------------------------------------------------------- buying and installing
        private List<Spot> spots(ConstructData.Site c) { return Rooms.spots(lv, c.what, c.tier, c.style); }

        private static List<String> ids(ConstructData.Site c, List<Spot> list) {
            return list.stream().map(t -> c.what + "/" + t.id()).toList();
        }

        /** Buys through the same seam the screens use: charged once, and a second press takes nothing. */
        private boolean buy(int id, boolean order, List<String> ids, long price, String name) {
            long before = Bank.balance(p);
            String no = Turnkey.installer.buy(p, id, order, ids);
            boolean ok = r.check(name + ": bought for list price plus fee, once", no.isEmpty() && before - Bank.balance(p) == price,
                    no + " took " + (before - Bank.balance(p)) + " of " + price);
            long after = Bank.balance(p);
            String again = Turnkey.installer.buy(p, id, order, ids);
            r.check(name + ": pressing again takes nothing", !again.isEmpty() && Bank.balance(p) == after, again);
            return ok;
        }

        private static long price(List<Spot> list) { return list.stream().mapToLong(Install::total).sum(); }

        private long waiting(int site) { return InstallData.get(server).lines.values().stream().filter(l -> l.site == site).count(); }

        /** Runs the installer until the lines of this site are placed, or only `keep` of them are left. */
        private void place(int site, long keep) {
            long n = waiting(site);
            int buys = InstallData.get(server).batches.size();   // the crew also works on the other buildings of the check
            // 042: an operations room bought as a whole has its own one line and no count
            boolean room = InstallData.get(server).lines.values().stream().anyMatch(l -> l.site == site && l.room);
            Install.heard = new ArrayList<>();
            for (long i = 4 * waiting(site) + 8; i > 0 && waiting(site) > keep; i--) Install.placeOne(server);
            if (keep == 0 && n > 3 && waiting(site) == 0 && room) r.check(n + " items of an operations room: one line in the chat", Install.heard.equals(List.of("The operations room is installed.")), String.join(" | ", Install.heard));
            else if (keep == 0 && n > 3 && waiting(site) == 0) r.check(n + " items: one line in the chat, with the count", Install.heard.size() == buys - InstallData.get(server).batches.size() && Install.heard.stream().anyMatch(h -> h.contains(" of ")), String.join(" | ", Install.heard));
            Install.heard = null;
        }

        /** What a restart does to the paid list: written out and read back. */
        private boolean restart() {
            InstallData d = InstallData.get(server);
            CompoundTag saved = d.save(new CompoundTag(), lv.registryAccess());
            InstallData back = InstallData.load(saved, lv.registryAccess());
            boolean same = back.nextId == d.nextId && back.lines.size() == d.lines.size()
                    && back.save(new CompoundTag(), lv.registryAccess()).equals(saved);
            d.lines.clear();
            d.lines.putAll(back.lines);
            d.setDirty();
            return same;
        }

        private BlockPos origin(Placed at) {
            MachineType type = Rooms.type(at.spot().item());
            return type != null && lv.getBlockState(at.min()).getBlock() instanceof MultiblockControllerBlock ? at.min()
                    : type != null ? Install.origin(at.min(), at.facing(), type) : at.min();
        }

        /** Every item stands whole, belongs to the buyer and nothing about the room stops it working. */
        private void stands(ConstructData.Site c, List<Spot> list, String name) {
            String gone = "", notHis = "", broken = "";
            for (Spot t : list) {
                Placed at = Install.at(server, c, t);
                for (BlockPos q : BlockPos.betweenClosed(at.min(), at.max())) put.add(q.immutable());
                if (!Spots.filled(lv, at)) {
                    String why = InstallData.get(server).lines.values().stream().filter(l -> l.site == c.id && l.spot.equals(t.id())).map(l -> l.why).findFirst().orElse("");
                    gone += t.id() + " " + why + " ";
                    continue;
                }
                MachineType type = Rooms.type(t.item());
                BlockPos o = at.min();
                if (type != null) {
                    o = Install.origin(at.min(), at.facing(), type);
                    for (BlockPos q : Multiblock.cells(o, at.facing(), type))
                        if (!q.equals(o) && !(lv.getBlockEntity(q) instanceof MachinePartBlockEntity part && o.equals(part.controller()))) { broken += t.id() + " "; break; }
                    if (lv.getBlockEntity(o) instanceof ProductionMachineBlockEntity) {
                        var rec = ShopRegistry.get(server).recs.get(lv.dimension().location() + "|" + o.asLong());
                        if (rec == null || !ID.equals(rec.owner)) notHis += t.id() + " ";
                    }
                }
                BlockState state = lv.getBlockState(o);
                if (state.getBlock() instanceof PieceBlock) {
                    var rec = SpaceData.get(server).piece(o);
                    if (rec == null || !rec.owner().equals("p:" + ID)) notHis += t.id() + " ";
                }
                Claim on = PropertyData.get(lv).claimAt(o.getX(), o.getZ());
                if (on == null || !ID.equals(on.owner)) notHis += t.id() + " ";
                BlockEntity be = lv.getBlockEntity(o);
                if (type != null && be == null) broken += t.id() + " ";
                if (be instanceof ProductionMachineBlockEntity pm) {
                    if (CleanZone.blocked(pm)) broken += t.id() + " (not a clean zone) ";
                    if (AeroGate.needRank(pm.machineType()) > 0)
                        notes.add(c.what + ": the " + Install.itemName(t.item()) + " only runs on an industrial lot that is big enough, not on a plain deed.");
                }
                if (t.item().endsWith(":server_rack")) notes.add(c.what + ": the racks are installed empty; servers and switches are bought separately.");
            }
            r.check(name + ": every item stands in its spot", gone.isEmpty(), gone);
            r.check(name + ": every item is the buyer's", notHis.isEmpty(), notHis);
            r.check(name + ": every machine is whole and ready", broken.isEmpty(), broken);
        }

        private void fuel(ConstructData.Site c, List<Spot> list) {
            for (Spot t : list) if (t.generator()) {
                Placed at = Install.at(server, c, t);
                if (lv.getBlockEntity(origin(at)) instanceof GeneratorBE be) { be.fuel = 100_000; be.water = 100_000; be.setChanged(); }
            }
        }

        private void powered(ConstructData.Site c, List<Spot> list, String name) {
            for (Spot t : list) if (t.generator()) {
                if (lv.getBlockEntity(origin(Install.at(server, c, t))) instanceof GeneratorBE be) SitePower.seen(lv, be);
            }
            SitePower.recount(lv, deed);
            boolean all = SitePower.covered(lv, deed);
            String dark = "";
            for (Spot t : list) if (!PowerGrid.powered(lv, origin(Install.at(server, c, t)))) dark += t.id() + " ";
            r.check(name + ": fuelled, its own generators carry the whole site", all && dark.isEmpty(), SitePower.line(server, deed) + " " + dark);
        }

        private void facility(Catalogue.Piece piece, int style, String set, String name) {
            ConstructData.Site[] c = new ConstructData.Site[1];
            List<Spot> pack = new ArrayList<>();
            steps.add(() -> {
                c[0] = alone(piece, style, name);
                if (c[0] == null) { clear(); return; }
                pack.addAll(Install.pack(spots(c[0]), set, true).stream().filter(t -> !t.auto()).toList());
                if (!pack.isEmpty() && buy(c[0].id, false, ids(c[0], pack), price(pack), name)) {
                    place(c[0].id, pack.size() / 2);
                    r.check(name + ": the paid list is the same after a restart halfway", restart());
                    place(c[0].id, 0);
                    r.check(name + ": the rest goes in after the restart", waiting(c[0].id) == 0, waiting(c[0].id));
                    fuel(c[0], pack);
                    gap = 10;
                }
            });
            steps.add(() -> {
                if (c[0] == null) return;
                if (!pack.isEmpty()) {
                    stands(c[0], pack, name);
                    if (pack.stream().anyMatch(Spot::generator)) powered(c[0], pack, name);
                    else notes.add(piece.id() + ": no own generator comes with it; it runs on town power.");
                }
                List<Spot> extra = spots(c[0]).stream().filter(t -> !t.needed() && !t.auto() && (t.set().isEmpty() || t.set().equals(set))
                        && Install.price(t) > 0).toList();
                if (!extra.isEmpty() && buy(c[0].id, false, ids(c[0], extra), price(extra), name + " extras")) {
                    place(c[0].id, 0);
                    stands(c[0], extra, name + " extras");
                }
                clear();
            });
        }

        /** 042 airdef: a chest in the second cell of a paid station: the station waits, the chest and what is in it stay, Refund pays it back. */
        private void chest(Catalogue.Piece piece, int style) {
            String name = piece.id() + " chest, look " + style;
            ConstructData.Site c = alone(piece, style, name);
            if (c == null) { clear(); return; }
            Spot t = spots(c).stream().filter(s -> s.item().endsWith(":" + net.indcomplex.airdef.AirDef.STATION)).findFirst().orElse(null);
            if (r.check(name + ": there is a place for a station", t != null) && buy(c.id, false, ids(c, List.of(t)), price(List.of(t)), name)) {
                Placed at = Install.at(server, c, t);
                BlockPos q = at.max();
                put.add(q);
                lv.setBlock(q, Blocks.CHEST.defaultBlockState(), FLAGS);
                if (lv.getBlockEntity(q) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity box) box.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 7));
                place(c.id, 0);
                boolean kept = lv.getBlockEntity(q) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity box && box.getItem(0).getCount() == 7;
                InstallData.Line l = InstallData.get(server).lines.values().stream().filter(x -> x.site == c.id).findFirst().orElse(null);
                r.check(name + ": the chest stays and the station waits with a reason", kept && l != null && l.why.contains("Blocked by") && lv.getBlockState(at.min()).isAir(), l == null ? "no line" : l.why);
                long before = Bank.balance(p), paid = l == null ? -1 : l.paid;
                String no = l == null ? "" : Install.refund(p, l.id);
                r.check(name + ": Refund pays it back", no.isEmpty() && Bank.balance(p) - before == paid, no);
                if (lv.getBlockEntity(q) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity box) box.clearContent();
            }
            // 042: a ceiling lamp where the wall display goes: one of a player stays, the hall's own comes down with its chain
            Spot w = spots(c).stream().filter(s -> s.item().endsWith(":" + net.indcomplex.airdef.AirDef.WALL)).findFirst().orElse(null);
            if (r.check(name + ": there is a place for the wall display", w != null)) {
                Placed at = Install.at(server, c, w);
                List<BlockPos> hung = new ArrayList<>();
                for (BlockPos q = at.min().above(); q.getY() <= at.max().getY() + 1; q = q.above()) if (lv.getBlockState(q).isAir()) hung.add(q);
                for (BlockPos q : hung) { put.add(q); lv.setBlock(q, (q == hung.get(0) ? Blocks.LANTERN : Blocks.CHAIN).defaultBlockState(), FLAGS); }
                r.check(name + ": a player's lamp blocks the display", hung.size() > 4 && !Install.blocked(server, Install.target(server, c), w).isEmpty());
                for (BlockPos q : hung) { c.pos.add(q); c.state.add(lv.getBlockState(q)); }
                int own = c.pos.size();
                r.check(name + ": the hall's own lamp does not", Install.blocked(server, Install.target(server, c), w).isEmpty());
                if (buy(c.id, false, ids(c, List.of(w)), price(List.of(w)), name)) {
                    place(c.id, 0);
                    r.check(name + ": the display hangs, the lamp, its chain and their record are gone", waiting(c.id) == 0 && Spots.filled(lv, at) && hung.stream().noneMatch(q -> lv.getBlockState(q).is(Blocks.CHAIN) || lv.getBlockState(q).is(Blocks.LANTERN) || c.pos.contains(q))
                            && c.pos.size() == own - hung.size() && c.state.size() == c.pos.size(), hung.size() + " hung");
                }
            }
            clear();
        }

        /** Money back: one item by the button, the rest when the building is cancelled halfway. */
        /** 040 leadfix: "Buy all" counts and charges only machines that have room. */
        private void packs(ConstructData.Site c, List<Spot> spots, String set, Spot one, String name) {
            Install.Target t = Install.target(server, c);
            CompoundTag open = pack(t, spots, set);
            List<Spot> want = Install.pack(spots, set, true).stream().filter(s -> !s.auto() && Install.price(s) > 0).toList();
            r.check(name + ": the package counts the free spots", open.getInt("n") == want.size() && open.getLong("list") + open.getLong("fee") == price(want), open);
            Placed at = Install.at(server, c, one);
            List<BlockPos> stones = new ArrayList<>();
            for (BlockPos q : BlockPos.betweenClosed(at.min(), at.max())) if (lv.getBlockState(q).isAir()) { stones.add(q.immutable()); lv.setBlock(q, Blocks.STONE.defaultBlockState(), FLAGS); }
            boolean in = want.contains(one);
            CompoundTag shut = pack(t, spots, set);
            r.check(name + ": a spot something stands in is not counted and not priced", shut.getInt("n") == open.getInt("n") - (in ? 1 : 0) && shut.getInt("left") == open.getInt("left") + (in ? 1 : 0)
                    && shut.getLong("list") + shut.getLong("fee") == price(want) - (in ? price(List.of(one)) : 0), shut);
            long before = Bank.balance(p);
            String no = Install.buy(p, List.of(t), ids(c, List.of(one)));
            r.check(name + ": and not sold", !no.isEmpty() && Bank.balance(p) == before && waiting(c.id) == 0, no);
            for (BlockPos q : stones) lv.setBlock(q, Blocks.AIR.defaultBlockState(), FLAGS);
        }

        private CompoundTag pack(Install.Target t, List<Spot> spots, String set) {
            return InstallNet.packs(server, t, spots, true).stream().map(x -> (CompoundTag) x).filter(x -> x.getString("set").equals(set)).findFirst().orElseGet(CompoundTag::new);
        }

        private void cancels(Catalogue.Piece piece, int style) {
            String name = piece.id() + " cancel";
            ConstructData.Site c = alone(piece, style, name);
            if (c == null) { clear(); return; }
            List<Spot> spots = spots(c);
            String set = Install.sets(spots).get(0);
            List<Spot> all = spots.stream().filter(t -> !t.auto() && (t.set().isEmpty() || t.set().equals(set)) && Install.price(t) > 0).toList();
            long start = Bank.balance(p);
            if (!all.isEmpty()) packs(c, spots, set, all.get(0), name);
            if (!all.isEmpty() && buy(c.id, false, ids(c, all), price(all), name)) {
                InstallData d = InstallData.get(server);
                if (all.size() > 1) place(c.id, all.size() - 1);
                InstallData.Line one = d.lines.values().stream().filter(l -> l.site == c.id).findFirst().orElse(null);
                if (one != null) {
                    long before = Bank.balance(p), paid = one.paid;
                    String no = Install.refund(p, one.id);
                    r.check(name + ": Refund pays that item back", no.isEmpty() && Bank.balance(p) - before == paid, no);
                    Install.refund(p, one.id);
                    r.check(name + ": and only once", Bank.balance(p) - before == paid);
                }
                long left = d.lines.values().stream().filter(l -> l.site == c.id).mapToLong(l -> l.paid).sum();
                long before = Bank.balance(p);
                ConstructData.get(lv).sites.remove(c.id);
                Install.sweep(server);
                r.check(name + ": a cancelled building pays back what was not installed", waiting(c.id) == 0 && Bank.balance(p) - before == left,
                        (Bank.balance(p) - before) + " of " + left);
                r.check(name + ": never more back than was paid", Bank.balance(p) <= start);
                for (Spot t : all) {
                    Placed at = Install.at(server, c, t);
                    for (BlockPos q : BlockPos.betweenClosed(at.min(), at.max())) put.add(q.immutable());
                }
            }
            clear();
        }

        // -------------------------------------------------------------- the launch site
        private void launch(int style) {
            String name = "launch site " + Looks.name(style);
            Preset pre = Presets.get("launch_site");
            if (!r.check(name + ": the layout is read", pre != null)) return;
            int side = pre.parcel().side, x0 = spawn.getX() - side / 2, z0 = spawn.getZ() - side / 2;
            claim(x0, z0, x0 + side - 1, z0 + side - 1);
            ConstructData.Site heron = null, test = null, yard = null, ground = null;
            for (Preset.Part part : pre.pieces()) {
                Catalogue.Piece piece = Catalogue.piece(part.piece());
                int[] at = Campus.turn(part.x(), part.z(), side, 0);
                Plans.Plan plan = piece == null ? null : plan(piece, style, part.rot(), x0 + at[0], z0 + at[1]);
                if (!r.check(name + ": " + part.piece() + " can be planned", plan != null)) { clear(); return; }
                ConstructData.Site c = build(piece, style, part.rot(), x0 + at[0], z0 + at[1], plan);
                switch (part.piece()) {
                    case "launch_heron" -> heron = c;
                    case "launch_test" -> test = c;
                    case "launch_power" -> yard = c;
                    case "launch_ground" -> ground = c;
                    default -> { }
                }
            }
            if (!r.check(name + ": the layout has its pieces", heron != null && test != null && yard != null && ground != null)) { clear(); return; }
            List<Spot> h = spots(heron).stream().filter(Spot::needed).toList(), t = spots(test).stream().filter(Spot::needed).toList();
            List<Spot> g1 = spots(yard).stream().filter(s -> s.id().equals("power_1")).toList();
            buy(heron.id, false, ids(heron, h), price(h), name + " Heron equipment");
            buy(test.id, false, ids(test, t), price(t), name + " test equipment");
            buy(yard.id, false, ids(yard, g1), price(g1), name + " turbine");
            place(heron.id, 0);
            r.check(name + ": the paid list is the same after a restart halfway", restart());
            place(test.id, 0);
            place(yard.id, 0);
            fuel(yard, g1);
            ConstructData.Site fh = heron, ft = test, fy = yard, fg = ground;
            gap = 10;
            steps.addFirst(() -> addOn(style, name, fh, ft, fy, fg, h, t, g1));
        }

        private Order addOnOrder(ConstructData.Site ground, int style, String name) {
            var out = Campus.addon(p, CLAIM, ground.id, "launch_anvil", Campus.firms().get(0).id(), style);
            Order o = Campus.orderOn(server, Claim.Kind.DEED, CLAIM);
            r.check(name + ": the Anvil area can be ordered later on the reserved ground", out.ok() && o != null, out.say());
            return o;
        }

        private void addOn(int style, String name, ConstructData.Site heron, ConstructData.Site test, ConstructData.Site yard,
                           ConstructData.Site ground, List<Spot> h, List<Spot> t, List<Spot> g1) {
            stands(heron, h, name + " Heron");
            stands(test, t, name + " test");
            stands(yard, g1, name + " power");
            powered(yard, g1, name);
            Catalogue.Piece piece = Catalogue.piece("launch_anvil");
            List<Spot> a = Rooms.spots(lv, "launch_anvil", 0, style).stream().filter(Spot::needed).toList();
            List<String> aIds = a.stream().map(s -> "launch_anvil/" + s.id()).toList();

            Order o = addOnOrder(ground, style, name);
            if (o == null) { clear(); return; }
            long before = Bank.balance(p);
            buy(o.id, true, aIds, price(a), name + " Anvil equipment");
            var out = Campus.cancel(p, o.id);
            Install.sweep(server);
            r.check(name + ": cancelling the add-on gives its equipment money back", out.ok() && Bank.balance(p) == before, out.say() + " " + (before - Bank.balance(p)));

            o = addOnOrder(ground, style, name);
            if (o == null) { clear(); return; }
            buy(o.id, true, aIds, price(a), name + " Anvil equipment");
            Slot slot = o.slots.stream().filter(s -> s.kind.equals("building")).findFirst().orElse(null);
            if (!r.check(name + ": the add-on stands where the ground was reserved", slot != null && slot.cx == ground.cx && slot.cz == ground.cz)) { clear(); return; }
            // the crew's part, done at once: our fence on the reserved ground goes, the area is laid and registered
            for (int x = ground.x0b; x <= ground.x1b; x++) for (int z = ground.z0b; z <= ground.z1b; z++)
                for (int y = FLOOR + 1; y < FLOOR + 40; y++) {
                    BlockPos q = new BlockPos(x, y, z);
                    if (!lv.getBlockState(q).isAir()) lv.setBlock(q, Blocks.AIR.defaultBlockState(), GONE);
                }
            ConstructData.Site anvil = build(piece, style, slot.rot, slot.cx, slot.cz, plan(piece, style, slot.rot, slot.cx, slot.cz));
            slot.siteId = anvil.id;
            slot.state = Slot.State.DONE;
            ConstructData.get(lv).sites.remove(ground.id);
            Install.sweep(server);
            place(anvil.id, a.size() / 2);
            r.check(name + ": the Anvil list is the same after a restart halfway", restart());
            place(anvil.id, 0);
            List<Spot> g23 = spots(yard).stream().filter(s -> s.id().equals("power_2") || s.id().equals("power_3")).toList();
            buy(yard.id, false, ids(yard, g23), price(g23), name + " two more turbines");
            place(yard.id, 0);
            fuel(yard, g23);
            stands(anvil, a, name + " Anvil");
            stands(yard, g23, name + " power");
            requirements(name, heron, test, anvil, h, t, a);
            gap = 10;
            List<Spot> gens = new ArrayList<>(g1);
            gens.addAll(g23);
            steps.addFirst(() -> {
                fuel(yard, gens);
                powered(yard, gens, name + " with the Anvil area");
                clear();
            });
        }

        /** Everything a launch and an engine test ask of the site. The rockets, their propellant and the static fire are not site equipment. */
        private void requirements(String name, ConstructData.Site heron, ConstructData.Site test, ConstructData.Site anvil,
                                  List<Spot> h, List<Spot> t, List<Spot> a) {
            SpaceData d = SpaceData.get(server);
            String owner = "p:" + ID;
            BlockPos hm = first(heron, h, "heron_mount"), am = first(anvil, a, "anvil_mount"), td = first(test, t, "test_deflector_a");
            if (!r.check(name + ": mounts and deflector stand", hm != null && am != null && td != null)) return;
            r.check(name + ": the mounts are low enough to launch from on this ground", Math.max(hm.getY(), am.getY()) <= SiteNumbers.MOUNT_MAX_Y);
            for (Assembly.Need n : Assembly.needs(d, hm, owner, Kits.HERON)) r.check(name + ": Heron has " + n.label(), n.ok(), n.have());
            for (Assembly.Need n : Assembly.needs(d, am, owner, Big.ANVIL)) r.check(name + ": Anvil has " + n.label(), n.ok(), n.have());
            String tower = Tower.problem(d, am, owner);
            r.check(name + ": the tower can launch and catch", tower.isEmpty(), tower);
            String site = TestSite.problem(d, td, owner);
            r.check(name + ": the engine test site is complete", site.isEmpty(), site);
        }

        private BlockPos first(ConstructData.Site c, List<Spot> list, String id) {
            for (Spot s : list) if (s.id().equals(id)) return Install.at(server, c, s).min();
            return null;
        }
    }
}
