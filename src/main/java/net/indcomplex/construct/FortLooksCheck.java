/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.construct;

import net.indcomplex.construct.ConstructData.Site;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.EconData;
import net.indcomplex.milbase.BaseSpots;
import net.indcomplex.milbase.CrewLink;
import net.indcomplex.milbase.SpotTable;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.*;

/**
 * /indc check fortlooks: every tier of the listed buildings has its own picture and words; the military buildings are ordered, built to the end and
 * upgraded with real money on plain land, on a launch yard's paving, and on open and paved dock land; buildings and jobs from before stay as they were.
 */
final class FortLooksCheck {
    private FortLooksCheck() {}
    private static final int AT = 93_008, W = 320, RICH = 9_000_000;
    private static final UUID ID = new UUID(0x0421L, 77);
    private static final String[] NEW = {"command_post", "barracks", "watchtower", "bunker"};

    static void run(Checks.Report r) {
        pictures(r);
        plans(r);
        ServerLevel lv = r.server.overworld();
        for (int x = AT - 32 >> 4; x <= AT + W + 32 >> 4; x++) for (int z = AT - 32 >> 4; z <= AT + W + 32 >> 4; z++) lv.setChunkForced(x, z, true);
        r.after(100, () -> new Trial(r, lv).start());
    }

    /** Fails when a tier has no picture of its own, or when two tiers with different blocks show the same one. */
    private static void pictures(Checks.Report r) {
        String none = "", same = "", words = "";
        int n = 0;
        for (Catalogue.Piece p : Catalogue.pieces()) {
            if (!Catalogue.offered(p.id()) || p.id().startsWith("estate_") && !p.id().equals(BuildMenu.first(p.id()))) continue;
            Map<String, Map<BlockPos, BlockState>> seen = new HashMap<>();
            String[] lines = BuildMenu.tierLines(p.id());
            if (p.tiers() > 1 && (lines == null || lines.length != p.tiers() || new HashSet<>(List.of(lines)).size() != lines.length)) words += p.id() + " ";
            for (int tier = 0; tier < p.tiers(); tier++) {
                n++;
                String path = "assets/indcomplex/" + Looks.picture(p.id(), tier);
                try (var in = FortLooksCheck.class.getClassLoader().getResourceAsStream(path)) {
                    if (in == null) { none += path.replaceAll(".*/", "") + " "; continue; }
                    Plans.Local l = Plans.local(p, tier, Plans.styleNow(p, 0));
                    var other = seen.putIfAbsent(Base64.getEncoder().encodeToString(in.readAllBytes()), l == null ? Map.of() : l.b);
                    if (other != null && l != null && !other.equals(l.b)) same += p.id() + "/" + (tier + 1) + " ";
                } catch (java.io.IOException e) { none += path + " "; }
            }
        }
        r.check("every tier of every listed building has its own picture (" + n + ")", none.isEmpty(), none);
        r.check("no two tiers with different blocks share a picture", same.isEmpty(), same);
        r.check("every tier says in one line of its own what one gets", words.isEmpty(), words);
    }

    /** The new plans: true size, free marks and places, beds, and the old ones still there. */
    private static void plans(Checks.Report r) {
        String size = "", places = "", old = "";
        for (String id : NEW) for (int tier = 0; tier < 3; tier++) {
            Catalogue.Piece p = Catalogue.piece(id);
            Plans.Local l = Plans.local(p, tier, Plans.FORT2), before = Plans.local(p, tier, 0);
            String name = id + "/" + (tier + 1) + " ";
            int[] shown = ConstructNet.size(p, tier, 0), site = p.sizes()[tier];
            if (l == null || Plans.spots(id, tier, Plans.FORT2) == null) { places += name + "missing "; continue; }
            if (shown[0] != l.w || shown[1] != l.d || site[0] != l.w || site[1] != l.d) size += name;
            if (before == null || before.b.isEmpty() || before.b.equals(l.b)) old += name;
            if (id.equals("command_post") || id.equals("barracks")) {
                BlockPos m = l.marks.get(id);
                if (id.equals("command_post") && !l.marks.containsKey("barracks")) places += name + "barracks ";   // it always came with one
                if (m == null || l.b.containsKey(m) || !l.b.containsKey(m.below())) places += name + "mark ";
            }
            Set<String> ids = new TreeSet<>(), were = new TreeSet<>();
            for (SpotTable.Local s : SpotTable.of(id, tier)) were.add(s.id() + s.kind());
            for (SpotTable.Local s : SpotTable.of(id, tier, Plans.FORT2)) {
                ids.add(s.id() + s.kind());
                BlockState under = l.b.get(s.at().below());
                if (l.b.containsKey(s.at()) || l.b.containsKey(s.at().above()) || under == null || under.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty()) places += name + s.id() + " ";
            }
            if (!ids.containsAll(were)) places += name + "lost " + were + " ";
        }
        r.check("the size on the page and in the ready layouts is the size of the plan", size.isEmpty(), size);
        r.check("marks and places for guards and weapons are free, with a floor, and none is lost", places.isEmpty(), places);
        r.check("the first plans are still there for what stands", old.isEmpty(), old);
    }

    private static final class Trial {
        final Checks.Report r; final ServerLevel lv; final PropertyData pd; final EconData ed; final ConstructData cd; final ServerPlayer p;
        final Claim deed = claim(Claim.Kind.DEED, -4221, 0, 0, W, 200), lot = claim(Claim.Kind.EXT, -4222, 0, 210, 50, 50), dock = claim(Claim.Kind.EXT, -4223, 60, 210, 90, 50), small = claim(Claim.Kind.DEED, -4224, 160, 210, 15, 15);
        final Catalogue.Firm f = Catalogue.firms().stream().filter(Catalogue.Firm::fort).findFirst().orElseThrow();
        final Map<String, Integer> run = new LinkedHashMap<>();   // name -> site id
        int floor, base;
        static final int UP = 10;

        Trial(Checks.Report r, ServerLevel lv) {
            this.r = r; this.lv = lv; pd = PropertyData.get(lv); ed = EconData.get(r.server); cd = ConstructData.get(lv);
            p = FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(ID, "FortLooks"));
        }
        static Claim claim(Claim.Kind k, int id, int u, int v, int w, int d) {
            Claim c = new Claim(k, id);
            c.x0 = AT + u; c.z0 = AT + v; c.x1 = AT + u + w - 1; c.z1 = AT + v + d - 1; c.owner = ID; c.ownerName = "check"; c.key = "fortlooks" + id; if (k == Claim.Kind.EXT) c.lotKind = "warehouse";
            return c;
        }
        void guarded(Runnable x) {
            try { x.run(); } catch (Throwable e) { r.check("ran without an error", false, e + " at " + (e.getStackTrace().length > 0 ? e.getStackTrace()[0] : "")); clean(); }
        }
        long cash() { return ed.balance(ID); }
        List<Claim> list(Claim c) { return c.kind == Claim.Kind.DEED ? pd.deeds : pd.exts; }
        Site site(String name) { return cd.sites.get(run.getOrDefault(name, -1)); }

        Jobs.Result order(String name, String what, int tier, int rot, int u, int v) {
            long had = cash();
            Jobs.Result o = Jobs.order(p, f.id(), what, tier, 0, rot, AT + u, AT + v, false, false);
            long price = Catalogue.price(f, Catalogue.piece(what), tier);
            if (r.check(name + ": ordered for its price", o.error() == null && had - cash() == price, o.error() + " paid " + (had - cash()) + " of " + price)) { o.site().duration = 60; run.put(name, o.site().id); }
            return o;
        }
        /** the way an order was made before the update: same code, first plans, no style */
        Site before(String name, String what, int tier, int u, int v) {
            Site s = new Site();
            s.what = what; s.style = 0; s.rot = 0; s.cx = AT + u; s.cz = AT + v;
            Plans.Plan plan = Plans.piece(lv, Catalogue.piece(what), tier, 0, 0, s.cx, s.cz, null);
            Jobs.Result o = Jobs.start(p, f, s, plan, tier, 1000, null, true, false, "old");
            if (!r.check(name + ": an order from before runs", o.error() == null, o.error())) return null;
            s.duration = 60; run.put(name, s.id);
            return s;
        }

        void start() {
            pd.deeds.add(deed); pd.deeds.add(small); list(lot).add(lot); list(dock).add(dock);
            if (pd.claimAt(dock.x0 + 1, dock.z0 + 1) != dock || pd.claimAt(lot.x0 + 1, lot.z0 + 1) != lot) r.check("the test land is found", false, "lot " + pd.claimAt(lot.x0 + 1, lot.z0 + 1) + " dock " + pd.claimAt(dock.x0 + 1, dock.z0 + 1));
            ed.add(ID, RICH - cash(), "check", 0);
            guarded(this::first);
        }
        void first() {
            base = Plans.ground(lv, AT + 5, AT + 5); floor = base + UP;   // the test world is only four blocks thick: raise the land
            for (int x = AT - 4; x < AT + W + 24; x++) for (int z = AT - 4; z < AT + 270; z++) for (int y = base + 1; y <= floor; y++)
                lv.setBlock(new BlockPos(x, y, z), (y == floor ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), 2 | 16);
            int u = 24;
            for (String id : NEW) { order("plain " + id, id, 0, u == 24 ? 0 : u / 40 & 3, u, 30); u += 40; }
            // a standing facility: the hall with its yard, and flat reserved ground
            var hall = Jobs.order(p, f.facilities() ? f.id() : Catalogue.firms().stream().filter(Catalogue.Firm::facilities).findFirst().orElseThrow().id(), "power_yard", 0, 0, 0, AT + 40, AT + 100, true, true);
            r.check("a power yard stands", hall.error() == null, hall.error());
            var yard = Jobs.order(p, Catalogue.firms().stream().filter(Catalogue.Firm::facilities).findFirst().orElseThrow().id(), "launch_ground", 0, 0, 0, AT + 130, AT + 110, true, true);
            r.check("a launch site's ground lies there", yard.error() == null, yard.error());
            if (hall.error() == null) {
                Site h = hall.site();
                long had = cash();
                var no = Jobs.order(p, f.id(), "bunker", 0, 0, 0, h.cx, h.cz, false, false);
                r.check("not in the middle of a facility's walls or machines, and that takes no money", no.error() != null ? cash() == had : flatThere(h), no.error());
                if (no.error() == null) { run.put("in the yard", no.site().id); no.site().duration = 60; }
                order("beside a facility: command post", "command_post", 1, 1, h.x1b - AT + 1 + 9, h.cz - AT);
            }
            if (yard.error() == null) {
                int was = yard.site().pos.size();
                long had = cash();
                var ask = Jobs.order(p, f.id(), "command_post", 2, 0, 0, AT + 130, AT + 110, false, false);
                r.check("on ground reserved for the pad: asked first, no money taken", ask.error() != null && ask.error().contains("reserved") && cash() == had, ask.error());
                Jobs.sure = true;
                var o = order("on a launch yard: hardened office", "command_post", 2, 0, 130, 110);
                Jobs.sure = false;
                paving = was; launch = yard.site();
                List<BlockPos> under = new ArrayList<>(); List<BlockState> ground = new ArrayList<>();
                Site[] job = {null};
                for (int v = 85; v < 140 && job[0] == null; v += 5) for (int h = 105; h < 160 && job[0] == null; h += 5) {
                    if (Math.abs(h - 130) < 21 && Math.abs(v - 110) < 18) continue;
                    int[] at = {AT + h, AT + v};
                    if (yard.site().pos.stream().filter(q -> Math.abs(q.getX() - at[0]) <= 4 && Math.abs(q.getZ() - at[1]) <= 4 && q.getY() == yard.site().floorY).count() < 81) continue;
                    Jobs.sure = true;
                    job[0] = Jobs.order(p, f.id(), "watchtower", 0, 0, 0, at[0], at[1], false, false).site();
                    Jobs.sure = false;
                }
                if (job[0] == null) r.check("a tower was ordered on the yard to cancel it", false, "no room, yard " + yard.site().x0b + " " + yard.site().z0b + " to " + yard.site().x1b + " " + yard.site().z1b);
                else {
                    for (BlockPos q : yard.site().pos) if (q.getX() >= job[0].x0b && q.getX() <= job[0].x1b && q.getZ() >= job[0].z0b && q.getZ() <= job[0].z1b) { under.add(q); ground.add(lv.getBlockState(q)); }
                    Jobs.apply(lv, job[0], job[0].pos.size());
                    boolean dug = false;
                    for (int i = 0; i < under.size(); i++) dug |= lv.getBlockState(under.get(i)) != ground.get(i);
                    Jobs.cancel(p, job[0].id);
                    int off = 0;
                    for (int i = 0; i < under.size(); i++) if (lv.getBlockState(under.get(i)).getBlock() != ground.get(i).getBlock()) off++;
                    r.check("cancelled on his yard: the paving is back on the ground and in the record", dug && off == 0 && yard.site().pos.size() == was, dug + " " + off + " wrong, " + was + " -> " + yard.site().pos.size());
                }
            }
            order("dock land: office", "command_post", 0, 0, 12, 238);
            order("open dock land: barracks", "barracks", 0, 0, 36, 235);
            // dock land: paving is no obstacle, a wall is
            for (int x = dock.x0; x <= dock.x1; x++) for (int z = dock.z0; z <= dock.z1; z++) for (int y = floor; y > floor - 5; y--) lv.setBlock(new BlockPos(x, y, z), Blocks.SMOOTH_STONE.defaultBlockState(), 2);
            for (int z = dock.z0 + 20; z < dock.z0 + 30; z++) lv.setBlock(new BlockPos(dock.x1 - 14, floor + 1, z), Blocks.BRICKS.defaultBlockState(), 2);
            order("dock land: bunker", "bunker", 1, 0, 80, 235);
            long had = cash();
            var no = Jobs.order(p, f.id(), "bunker", 1, 0, 0, dock.x1 - 14, dock.z0 + 25, false, false);
            r.check("a wall on dock land is never cut: refused with the reason, no money taken", no.error() != null && no.error().contains("Bricks") && cash() == had, no.error());
            no = Jobs.order(p, f.id(), "bunker", 0, 0, 0, AT + W + 8, AT + 20, false, false);
            r.check("not on land that is not his", no.error() != null && cash() == had, no.error());
            // from before the update
            before("old command post", "command_post", 0, 200, 90); before("old barracks", "barracks", 0, 240, 90); before("old bunker", "bunker", 0, 280, 90);
            before("old post on a small plot", "command_post", 0, 167, 217);
            r.after(20, () -> guarded(this::half));
        }
        static boolean flatThere(Site h) { return h.pos.stream().noneMatch(q -> q.getY() > h.floorY && Math.abs(q.getX() - h.cx) < 6 && Math.abs(q.getZ() - h.cz) < 5); }

        void half() {
            Site s = site("old barracks");
            if (s != null && !s.done) {
                ConstructData.Site back = ConstructData.load(cd.save(new CompoundTag(), lv.registryAccess()), lv.registryAccess()).sites.get(s.id);
                r.check("a running job from before is saved and loaded with its own blocks", back != null && back.style == 0 && back.pos.equals(s.pos) && back.state.equals(s.state) && back.next == s.next && back.marks.equals(s.marks));
            }
            await(0, () -> stage(0));
        }
        int paving; Site launch;

        /** Only a hall, only an office, both, neither: arms and guards are sold, guards stand there, raiders go for it. */
        void lead() {
            UUID was = ID;
            List<Site> off = new ArrayList<>();
            for (Site s : List.copyOf(cd.sites.values())) if (s.owner.equals(was) && (s.what.equals("command_post") || s.what.equals("command_center_hall"))) { off.add(s); cd.sites.remove(s.id); }
            var war = net.indcomplex.war.WarData.get(r.server).of(ID);
            Set<Long> posts = new HashSet<>(war.posts);
            Site office = off.stream().filter(s -> s.done && s.style == Plans.FORT2 && s.what.equals("command_post") && deed.contains(s.cx, s.cz)).findFirst().orElse(null);
            r.check("an office on dock land is known to raiders", off.stream().anyMatch(s -> dockOffice(s) && posts.contains(s.marks.get("command_post").asLong())), posts.size() + "");
            war.posts.clear();
            r.check("neither: nothing sold, no place for guards", !net.indcomplex.fort.FortOrders.hasCommandPost(r.server, ID) && net.indcomplex.fort.CommandPlaces.posts(r.server, ID).isEmpty());
            BlockPos none = net.indcomplex.war.WarTargets.raid(r.server, ID);
            var made = Jobs.order(p, Catalogue.firms().stream().filter(Catalogue.Firm::facilities).findFirst().orElseThrow().id(), "command_center_hall", 0, 0, 0, AT + 280, AT + 150, true, true);
            Site hall = made.site();
            if (r.check("a Command Center Hall stands", made.error() == null && hall != null, made.error()) && office != null) {
                var at = net.indcomplex.fort.CommandPlaces.posts(r.server, ID);
                BlockPos goal = net.indcomplex.war.WarTargets.raid(r.server, ID);
                boolean near = !at.isEmpty() && at.get(0).getX() >= hall.x0b - 3 && at.get(0).getX() <= hall.x1b + 3 && at.get(0).getZ() >= hall.z0b - 3 && at.get(0).getZ() <= hall.z1b + 3;
                r.check("only a hall: arms and guards are sold and guards have a place at its door", net.indcomplex.fort.FortOrders.hasCommandPost(r.server, ID) && near, at + "");
                r.check("only a hall: raiders go for it", !at.isEmpty() && at.get(0).equals(goal) && !goal.equals(none), none + " -> " + goal);
                r.check("only a hall: the place at the door can be stood on", !at.isEmpty() && lv.getBlockState(at.get(0)).getCollisionShape(lv, at.get(0)).isEmpty() && !lv.getBlockState(at.get(0).below()).getCollisionShape(lv, at.get(0).below()).isEmpty());
                cd.sites.put(office.id, office); war.posts.addAll(posts);
                BlockPos mark = office.marks.get("command_post");
                r.check("both: sold, guards at the office first, raiders go for an office", net.indcomplex.fort.FortOrders.hasCommandPost(r.server, ID) && mark.equals(net.indcomplex.fort.CommandPlaces.posts(r.server, ID).get(0))
                        && posts.contains(net.indcomplex.war.WarTargets.raid(r.server, ID).asLong()));
                cd.sites.remove(hall.id);
                r.check("only an office from the Builders list: arms and guards are sold", net.indcomplex.fort.FortOrders.hasCommandPost(r.server, ID));
                BlockState had = lv.getBlockState(mark);
                war.posts.clear(); war.posts.add(mark.asLong());
                lv.setBlock(mark, Blocks.AIR.defaultBlockState(), 2);
                r.check("the office's desk block mined away: no longer sold", !net.indcomplex.fort.FortOrders.hasCommandPost(r.server, ID));
                cd.sites.remove(office.id);
                lv.setBlock(mark, had, 2);
                r.check("only the block, placed by hand: arms and guards are sold, guards can stand by there", net.indcomplex.fort.FortOrders.hasCommandPost(r.server, ID) && net.indcomplex.fort.CommandPlaces.posts(r.server, ID).equals(List.of(mark)), net.indcomplex.fort.CommandPlaces.posts(r.server, ID) + "");
                lv.setBlock(mark, Blocks.AIR.defaultBlockState(), 2);
                r.check("that block mined: no longer sold", !net.indcomplex.fort.FortOrders.hasCommandPost(r.server, ID));
                cd.sites.put(office.id, office);
                lv.setBlock(mark, had, 2);
                cd.sites.put(hall.id, hall);
            }
            war.posts.addAll(posts);
            for (Site s : off) cd.sites.put(s.id, s);
        }
        boolean dockOffice(Site s) { return s.done && s.what.equals("command_post") && lot.contains(s.cx, s.cz); }

        /** An upgrade beside a fence, then over a road. */
        void grow(String name) {
            Site s = site(name);
            if (s == null) return;
            BlockPos wall = new BlockPos(s.x1b + 1, s.floorY + 1, s.cz), road = new BlockPos(s.x0b - 1, s.floorY, s.cz);
            BlockState under = lv.getBlockState(road);
            lv.setBlock(wall, Blocks.BRICKS.defaultBlockState(), 2);
            refuse(name, "Bricks");
            r.check(name + ": his wall stands", lv.getBlockState(wall).is(Blocks.BRICKS));
            lv.setBlock(wall, Blocks.AIR.defaultBlockState(), 2);
            lv.setBlock(road, Blocks.SMOOTH_STONE.defaultBlockState(), 2);
            refuse(name, "also takes ground you paved");
            r.check(name + ": his road is still there after the question", lv.getBlockState(road).is(Blocks.SMOOTH_STONE));
            roadSite = s.id;
            BlockPos in = null;
            for (int x = s.x0b + 2; x < s.x1b - 1 && in == null; x++) for (int z = s.z0b + 2; z < s.z1b - 1 && in == null; z++) {
                BlockPos q = new BlockPos(x, s.floorY + 2, z);
                if (lv.getBlockState(q).isAir()) in = q;
            }
            if (!r.check(name + ": there is room inside", in != null, "")) return;
            lv.setBlock(in, Blocks.GOLD_BLOCK.defaultBlockState(), 2);
            refuse(name, "Block of Gold");
            r.check(name + ": what he put inside is still there after the question", lv.getBlockState(in).is(Blocks.GOLD_BLOCK), "");
        }
        int roadSite;

        void await(int tries, Runnable then) {
            boolean busy = run.values().stream().map(cd.sites::get).anyMatch(s -> s != null && (!s.done || s.cleaning != 0));
            if (busy && tries < 150) { r.after(20, () -> guarded(() -> await(tries + 1, then))); return; }
            r.check("the crews finish", !busy, run.entrySet().stream().filter(e -> cd.sites.get(e.getValue()) != null && !cd.sites.get(e.getValue()).done).map(Map.Entry::getKey).toList() + "");
            guarded(then);
        }

        void look(String name) {
            Site s = site(name);
            if (s == null) { r.check(name + " stands", false, "no record"); return; }
            Catalogue.Piece piece = Catalogue.piece(s.what);
            Plans.Plan plan = Plans.piece(lv, piece, s.tier, s.style, s.rot, s.cx, s.cz, s.floorY);
            int wrong = 0, beds = 0; String at = "";
            plan.blocks.keySet().removeAll(s.marks.values());   // the first plans leave air there
            for (var e : plan.blocks.entrySet()) {
                Block b = lv.getBlockState(e.getKey()).getBlock();
                if (b instanceof BedBlock) beds++;
                if (b != e.getValue().getBlock()) { wrong++; if (wrong < 4) at += e.getKey().toShortString() + " " + b + " for " + e.getValue().getBlock() + "; "; }
            }
            r.check(name + " tier " + (s.tier + 1) + ": stands as planned (" + plan.blocks.size() + " blocks)", wrong == 0, wrong + " wrong: " + at);
            for (var m : s.marks.entrySet()) {
                if (!List.of("command_post", "barracks", "ammo_dump").contains(m.getKey())) continue;   // places, not blocks
                String have = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(lv.getBlockState(m.getValue()).getBlock()).getPath();
                int n = 0;
                for (BlockPos q : BlockPos.betweenClosed(s.x0b, s.floorY + 1, s.z0b, s.x1b, s.floorY + 6, s.z1b)) if (lv.getBlockState(q).getBlock() == lv.getBlockState(m.getValue()).getBlock()) n++;
                r.check(name + " tier " + (s.tier + 1) + ": one working " + m.getKey() + " on its mark", have.equals(m.getKey()) && n == 1, have + " x " + n);
                if (m.getKey().equals("command_post")) r.check(name + ": a console in it counts as in a Security Office", CrewLink.rank(lv, m.getValue().above()) <= 1);
                if (s.what.equals("barracks")) r.check(name + ": the barracks is registered, " + beds / 2 + " beds", beds >= 8
                        && net.indcomplex.garrison.GuardSites.at(r.server, ID, m.getValue()) != null, beds + "");
            }
            var spots = BaseSpots.of(r.server, net.indcomplex.garrison.GuardSites.at(r.server, ID, new BlockPos(s.cx, s.floorY, s.cz))).stream().filter(x -> x.key().startsWith("b:" + s.what + "@" + s.cx + "," + s.cz + "/")).toList();
            int need = SpotTable.of(s.what, s.tier, s.style).size();
            boolean free = spots.stream().allMatch(x -> lv.getBlockState(x.at()).getCollisionShape(lv, x.at()).isEmpty() && !lv.getBlockState(x.at().below()).getCollisionShape(lv, x.at().below()).isEmpty());
            r.check(name + " tier " + (s.tier + 1) + ": its " + need + " places for guards and weapons are there and free", spots.size() == need && free, spots.size() + " " + spots);
        }

        void stage(int step) {
            for (String name : run.keySet()) if (step == 0 || site(name) != null && site(name).tier == step) look(name);
            if (step == 0) {
                for (String n : List.of("old command post", "old barracks", "old bunker")) if (site(n) != null) r.check(n + " was finished on the plan it began with", site(n).style == 0);
                if (launch != null) r.check("the launch ground's paving under the office belongs to that now", launch.pos.size() < paving && launch.pos.size() > 1000, paving + " -> " + launch.pos.size());
                lead();
                grow("plain command_post");
                refuse("old post on a small plot", "The whole footprint");
                Site b = site("old bunker");
                if (b != null) {
                    for (BlockPos q : b.pos) if (lv.getBlockEntity(q) instanceof net.minecraft.world.Container c) {
                        c.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND));
                        refuse("old bunker", "In the way");
                        c.clearContent();
                        break;
                    }
                }
            }
            if (step == 2) { clean(); return; }
            for (String name : run.keySet()) {
                Site s = site(name);
                if (s == null || s.tier != step || name.contains("small plot") || name.contains("in the yard") || name.startsWith("dock") || name.startsWith("open dock") || name.startsWith("beside")) continue;
                long had = cash(), price = Jobs.upgradeCost(s);
                Jobs.sure = s.id == roadSite;
                var o = Jobs.upgrade(p, s.id, false);
                Jobs.sure = false;
                if (r.check(name + ": upgrade to tier " + (step + 2) + " taken for its price", o.error() == null && had - cash() == price, o.error() + " paid " + (had - cash()) + " of " + price)) { o.site().duration = 60; run.put(name, o.site().id); }
            }
            r.after(20, () -> guarded(() -> await(0, () -> stage(step + 1))));
        }
        void refuse(String name, String why) {
            Site s = site(name);
            if (s == null) return;
            long had = cash();
            var o = Jobs.upgrade(p, s.id, false);
            r.check(name + ": the upgrade is refused with the reason, no money taken, the building stays", o.error() != null && o.error().contains(why) && cash() == had && cd.sites.get(s.id) == s && s.done, o.error());
        }

        void clean() {
            cd.sites.values().removeIf(s -> s.owner.equals(ID));
            int top = floor + 30;
            for (Claim c : List.of(deed, lot, dock, small)) list(c).remove(c);
            if (base != 0) for (int x = AT - 4; x < AT + W + 24; x++) for (int z = AT - 4; z < AT + 270; z++) for (int y = top; y > base; y--) {
                BlockPos q = new BlockPos(x, y, z);
                if (!lv.getBlockState(q).isAir()) { if (lv.getBlockEntity(q) instanceof net.minecraft.world.Container b) b.clearContent(); lv.setBlock(q, Blocks.AIR.defaultBlockState(), 2 | 16); }
            }
            for (int x = AT - 32 >> 4; x <= AT + W + 32 >> 4; x++) for (int z = AT - 32 >> 4; z <= AT + W + 32 >> 4; z++) lv.setChunkForced(x, z, false);
            r.done();
        }
    }
}
