/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

import net.indcomplex.command.Command;
import net.indcomplex.command.CommandData;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.construct.Jobs;
import net.indcomplex.construct.Looks;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Hooks;
import net.indcomplex.fort.FortData;
import net.indcomplex.fort.FortGrid;
import net.indcomplex.fort.FortPieces;
import net.indcomplex.fortify.Fortify;
import net.indcomplex.garrison.GarrisonData;
import net.indcomplex.garrison.GuardSites;
import net.indcomplex.garrison.HiredGuard;
import net.indcomplex.garrison.Payroll;
import net.indcomplex.garrison.Respawns;
import net.indcomplex.garrison.Staff;
import net.indcomplex.garrison.Tier;
import net.indcomplex.hq.Outcome;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** "indc check milposts": a base is built on test land, staffed, attacked, unloaded and torn down. Leaves nothing behind. */
final class PostsCheck {
    private static final UUID ID = new UUID(0x90575L, 7);
    private static final int BASE = 12000, Y = -61, ORDER = -9601;

    static void register() { Checks.add("milposts", r -> new PostsCheck(r).run()); }

    private final Checks.Report r;
    private final ServerLevel ow;
    private final ServerPlayer p;
    private final GarrisonData g;
    private final BaseData d;
    private final List<long[]> forced = new ArrayList<>();
    private final List<BlockPos> put = new ArrayList<>();
    private final List<Entity> made = new ArrayList<>();
    private final CrewLink.Seats seatsWas = CrewLink.seats;
    private GuardSites.Site site;
    private Claim deed;
    private long had;
    private String towerKey = "", doorKey = "";
    private UUID towerMan, doorMan;

    private PostsCheck(Checks.Report r) {
        this.r = r;
        ow = r.server.overworld();
        p = FakePlayerFactory.get(ow, new com.mojang.authlib.GameProfile(ID, "PostsCheck"));
        g = GarrisonData.get(ow);
        d = BaseData.get(r.server);
    }

    private void run() {
        r.limit(20 * 60 * 12);
        looks();
        oldSaves();
        if (!r.check("both lanes are on", MilBase.on() && GuardSites.on())) { r.done(); return; }
        had = Hooks.balance.balance(p);
        Hooks.deposit.deposit(p, 5_000_000, "check");
        deed = new Claim(Claim.Kind.DEED, -9601);
        deed.x0 = BASE; deed.z0 = BASE; deed.x1 = BASE + 95; deed.z1 = BASE + 95; deed.y0 = Y + 1; deed.y1 = Y + 9;
        deed.owner = ID; deed.ownerName = "PostsCheck"; deed.key = "milposts";
        PropertyData.get(ow).deeds.add(deed);
        PropertyData.get(ow).setDirty();
        site = GuardSites.at(r.server, ID, new BlockPos(BASE + 5, Y + 1, BASE + 5));
        r.check("an empty site has no spots and an empty screen", BaseSpots.of(r.server, site).isEmpty() && Posts.quote(r.server, ID, site, 0).posts() == 0);
        for (int x = (BASE - 32) >> 4; x <= (BASE + 127) >> 4; x++) for (int z = (BASE - 32) >> 4; z <= (BASE + 127) >> 4; z++) if (ow.setChunkForced(x, z, true)) forced.add(new long[]{x, z});
        then(200, this::build);
    }
    /** One step; whatever it throws, the land is cleaned up. */
    private void then(int ticks, Runnable step) {
        r.after(ticks, () -> { try { step.run(); } catch (Throwable t) { StackTraceElement[] st = t.getStackTrace(); r.check("a step threw", false, t + " at " + (st.length > 0 ? st[0] : "") + (st.length > 1 ? " / " + st[1] : "")); clean(); } });
    }

    // ------------------------------------------------------------------ without a world
    private void looks() {
        for (String what : new String[]{"command_center_hall", "gatehouse"}) {
            Catalogue.Piece piece = Catalogue.piece(what);
            Set<Integer> styles = new HashSet<>(Looks.of(what));
            for (int i = 0; i < 4; i++) styles.add(i);
            String bad = "";
            int sentries = 0, n = 0;
            for (int style : styles) for (int tier = 0; tier < 3; tier++) {
                Map<BlockPos, BlockState> b = HallSpots.blocks(piece, tier, style);
                if (b.isEmpty()) continue;
                n++;
                List<SpotTable.Local> l = HallSpots.of(piece, tier, style);
                int s = 0, roof = 0, doors = 0;
                for (SpotTable.Local x : l) {
                    BlockPos q = x.at();
                    if (HallSpots.solid(b.get(q), q) || x.kind() == SpotKind.GUARD && HallSpots.solid(b.get(q.above()), q.above()) || !x.outside() && !HallSpots.sturdy(b.get(q.below()), q.below())) bad += " " + style + "/" + tier + " " + x.id() + " " + q.toShortString();
                    if (x.kind() == SpotKind.SENTRY) s++; else if (x.raised()) roof++; else if (x.outside() || x.id().startsWith("door")) doors++;
                }
                if (what.equals("gatehouse") ? s < 1 || doors < 1 : s < 4 || roof < 2 || doors < 2) bad += " " + style + "/" + tier + ": " + s + " sentries, " + roof + " roof, " + doors + " doors";
                sentries += s;
            }
            r.check(what + ": every look has its doors and roof places, free and with a floor", bad.isEmpty() && n > 0 && sentries > 0, n + " looks;" + bad);
        }
    }
    private void oldSaves() {
        BaseData none = BaseData.load(new CompoundTag(), ow.registryAccess());
        r.check("a world from before opens with nobody posted", none.posts.isEmpty() && none.mounts.isEmpty());
        HiredGuard h = net.indcomplex.garrison.Garrison.GUARD.get().create(ow);
        CompoundTag t = h.profile();
        boolean clean = !t.contains("pface") && !t.contains("praised");
        h.loadProfile(t);
        r.check("a guard from before keeps his order and has no post", clean && !h.posted() && h.order == HiredGuard.O_GUARD);
    }

    // ------------------------------------------------------------------ the base
    private void order(String firm, String what, int style, int x, int z) {
        var res = Jobs.order(p, firm, what, style >= Looks.BASE ? 0 : style, style >= Looks.BASE ? style : 0, 0, BASE + x, BASE + z, true, true);
        r.check("built: " + what, res.error() == null, res.error());
    }
    private void build() {
        order("bastion_works", "watchtower", 1, 20, 24);
        order("ironbridge_construction", "gatehouse", Looks.of("gatehouse").get(0), 44, 24);
        order("ironbridge_construction", "command_center_hall", 0, 60, 60);
        var w = Jobs.orderWall(p, "bastion_works", "hesco", 2, BASE + 8, BASE + 90, BASE + 40, BASE + 90, new BlockPos(BASE + 24, Y, BASE + 90), true, true);
        r.check("built: earth wall with a gate", w.error() == null, w.error());
        w = Jobs.orderWall(p, "bastion_works", "twall", 1, BASE + 6, BASE + 40, BASE + 6, BASE + 70, new BlockPos(BASE + 6, Y, BASE + 55), true, true);
        r.check("built: concrete wall with a gate", w.error() == null, w.error());
        ring();
        ConstructData.Site hall = ConstructData.get(ow).sites.values().stream().filter(s -> ID.equals(s.owner) && s.what.equals("command_center_hall")).findFirst().orElse(null);
        BlockPos desk = null;
        if (hall != null) for (int i = 0; i < 12 && desk == null; i++) for (int k = 0; k < 12 && desk == null; k++) {
            BlockPos q = new BlockPos(hall.cx + i - 6, hall.floorY + 1, hall.cz + k - 6);
            boolean open = true;
            for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) { BlockPos o = q.offset(a, 0, b); open &= BaseSpots.free(ow, o) && BaseSpots.free(ow, o.above()) && ow.getBlockState(o.below()).isFaceSturdy(ow, o.below(), Direction.UP); }
            if (open) desk = q;
        }
        if (r.check("room for a console in the hall", desk != null)) { ow.setBlock(desk, Command.CONSOLE.get().defaultBlockState(), 3); put.add(desk); }
        CrewLink.forget();
        r.check("the site's console is found", desk != null && desk.equals(CrewLink.center(ow, site)), CrewLink.center(ow, site));

        List<BaseSpot> spots = BaseSpots.of(r.server, site);
        StringBuilder bad = new StringBuilder(), all = new StringBuilder();
        for (BaseSpot x : spots) {
            all.append(' ').append(x.key());
            String why = BaseSpots.why(ow, x);
            if (!why.isEmpty()) bad.append(' ').append(x.key()).append(" at ").append(x.at().toShortString()).append(": ").append(why).append(';');
            if (!site.contains(x.at())) bad.append(' ').append(x.key()).append(" off the land;");
            if (!BaseSpots.now(r.server, x.key(), ID).state().equals(BaseSpots.State.HERE)) bad.append(' ').append(x.key()).append(" not found by its key;");
        }
        for (String need : new String[]{"b:watchtower@/guard", "b:watchtower@/gun", "b:watchtower@/roof", "b:gatehouse@/inside", "b:gatehouse@/door1", "b:gatehouse@/roof1", "b:command_center_hall@/door1", "b:command_center_hall@/roof4", "b:command_center_hall@/watch2",
                "b:hesco@/top", "b:hesco@/walk", "b:hesco@/post1", "b:hesco@/post2", "b:hesco@/guard1", "b:hesco@/guard2", "b:twall@/top", "b:twall@/post1", "b:twall@/guard1", "f:/top", "f:/walk", "f:/post1", "f:/guard1"}) {
            int i = need.indexOf('/');
            String a = need.substring(0, i), b = need.substring(i);
            if (spots.stream().noneMatch(x -> x.key().startsWith(a) && x.key().substring(x.key().lastIndexOf('/')).startsWith(b))) bad.append(" missing ").append(need).append(';');
        }
        r.check(spots.size() + " spots on towers, hall, gatehouse, walls and gates, all free with a floor and found again by key", bad.isEmpty(), bad + " ALL" + all);
        r.check("no spot twice", spots.stream().map(BaseSpot::at).distinct().count() == spots.size() && spots.stream().map(BaseSpot::key).distinct().count() == spots.size());

        // the tower gun, the player's own
        BaseSpot gun = spots.stream().filter(x -> x.key().startsWith("b:watchtower") && x.kind() == SpotKind.MOUNT).findFirst().orElse(null);
        BaseSpot tower = spots.stream().filter(x -> x.key().startsWith("b:watchtower") && x.kind() == SpotKind.GUARD).findFirst().orElse(null);
        BaseSpot door = spots.stream().filter(x -> x.key().startsWith("b:command_center_hall") && x.key().endsWith("/door1")).findFirst().orElse(null);
        if (!r.check("tower and hall door to staff", gun != null && tower != null && door != null)) { clean(); return; }
        towerKey = tower.key(); doorKey = door.key();
        var e = Fortify.MG30.get().create(ow);
        e.moveTo(gun.at().getX() + .5, gun.at().getY(), gun.at().getZ() + .5, gun.facing().toYRot(), 0);
        e.place(ID, 100);
        ow.addFreshEntity(e);
        made.add(e);

        // control center crew
        long m = money();
        for (CrewRole role : CrewRole.values()) { Outcome o = crew("crew.hire", role.id, null); r.check("hired: " + role.label, o.ok(), o.say()); }
        r.check("crew costs its hire price once", m - money() == 2500 + 3000 + 5000 + 2000, m - money());
        m = money();
        Outcome o = crew("crew.hire", "crew_officer", null);
        r.check("a second watch officer is refused and costs nothing", !o.ok() && m == money(), o.say());
        // two free guards first, the rest hired
        GuardSites.hire(p, site, "guard", 0);
        GuardSites.hire(p, site, "guard", 0);
        GuardSites.hire(p, site, "runner", 0);
        then(40, this::fill);
    }
    /** Two spots of a Defenses ring, planned like an order does it. */
    private void ring() {
        FortData.Order o = new FortData.Order();
        o.id = ORDER; o.owner = ID; o.firm = "bastion_works"; o.state = FortData.State.values()[FortData.State.values().length - 1]; o.free = true;
        for (FortData.State s : FortData.State.values()) if (s.name().equals("DONE")) o.state = s;
        int n = 0;
        for (FortGrid.Choice c : new FortGrid.Choice[]{FortGrid.Choice.WALL, FortGrid.Choice.VEHICLE_GATE}) {
            FortData.Item it = new FortData.Item();
            it.number = ++n; it.cellX = BASE / 8 + 8 + n; it.cellZ = BASE / 8 + 1; it.from = 3; it.to = 1; it.floorY = Y; it.tier = 2; it.choice = c; it.wall = "hesco"; it.built = true;
            o.items.add(it);
            var plan = FortPieces.plan(List.of(List.of(new FortPieces.RingSpot(new FortGrid.Spot(it.number, 0, new FortGrid.Cell(it.cellX, it.cellZ), it.from, it.to), c, it.wall, it.tier, Y))), List.of(), (x, z) -> Y).get(0);
            plan.blocks.forEach((q, s) -> {
                try { ow.setBlock(q, BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), s, false).blockState(), 18); put.add(q); }
                catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { r.check("ring block " + s, false); }
            });
        }
        FortData.get(ow).orders.put(ORDER, o);
    }
    private long money() { return Hooks.balance.balance(p); }
    private Outcome crew(String action, String role, UUID staff) {
        CompoundTag t = new CompoundTag();
        t.putString("role", role); if (staff != null) t.putUUID("staff", staff);
        return Crew.act(p, site, action, t);
    }
    private Outcome post(String action, String spot, UUID staff, int tier, long price) {
        CompoundTag t = new CompoundTag();
        t.putString("spot", spot); t.putInt("tier", tier); t.putLong("price", price); if (staff != null) t.putUUID("staff", staff);
        return Posts.act(p, site, action, t);
    }

    private void fill() {
        Respawns.deliver(r.server);
        Posts.Quote q = Posts.quote(r.server, ID, site, 0);
        int cap = GuardSites.cap(r.server, site), have = GuardSites.count(r.server, site);
        r.check("the quote uses two own guards first and stops at the staff limit", q.own() == 2 && q.hired() == Math.min(cap - have, q.posts() - 2) && q.hire() == (long) q.hired() * Tier.ROOKIE.hire && q.wage() == q.hired() * Tier.ROOKIE.wage
                && q.noRoom() == q.posts() - 2 - q.hired(), q + ", " + have + " of " + cap);
        long m = money();
        Outcome o = post("post.fill", "", null, 0, q.hire() + 1);
        r.check("another price than shown: nothing charged, nobody posted", !o.ok() && m == money() && d.posts.isEmpty(), o.say());
        CompoundTag view = new CompoundTag();
        Posts.view(p, site, BaseSpots.of(r.server, site), view);
        r.check("the new price goes to the screen", view.getCompound("quote").getLong("hire") == q.hire() && view.getCompound("quote").getInt("own") == 2);
        o = post("post.fill", "", null, 0, q.hire());
        r.check("filled for exactly the price shown", o.ok() && m - money() == q.hire() && d.posts.size() == q.own() + q.hired(), o.say() + " " + d.posts.size());
        r.check("the site limit holds", GuardSites.count(r.server, site) <= cap, GuardSites.count(r.server, site) + " of " + cap);
        m = money();
        o = post("post.fill", "", null, 0, q.hire());
        r.check("a second click buys nothing", !o.ok() && m == money(), o.say());
        int free = Posts.quote(r.server, ID, site, 0).own(), marked = 0;
        for (BaseData.Post x : d.posts.values()) if (g.roster.get(x.staff) != null) { g.roster.get(x.staff).putBoolean("idle", true); marked++; }
        r.check("nobody with a post is offered for a second one", marked > 0 && Posts.quote(r.server, ID, site, 0).own() == free && d.posts.values().stream().map(x -> x.staff).distinct().count() == d.posts.size(), marked + " " + free);
        BaseData back = BaseData.load(d.save(new CompoundTag(), ow.registryAccess()), ow.registryAccess());
        r.check("posts survive a restart", back.posts.keySet().equals(d.posts.keySet()) && back.posts.entrySet().stream().allMatch(e -> e.getValue().staff.equals(d.posts.get(e.getKey()).staff) && e.getValue().at.equals(d.posts.get(e.getKey()).at)));
        then(1200, this::arrived);
    }

    private String missing() {
        StringBuilder out = new StringBuilder();
        d.posts.forEach((k, x) -> {
            if (!ID.equals(x.owner) || Posts.atPost(r.server, x.staff)) return;
            Entity e = ow.getEntity(x.staff);
            out.append(' ').append(k).append(" at ").append(x.at.toShortString()).append(": ").append(e == null ? "not here" : e.blockPosition().toShortString() + " " + ((Staff) e).line()).append(';');
        });
        return out.toString();
    }
    private void arrived() {
        String miss = missing();
        r.check("all " + d.posts.size() + " stand at their posts within a minute", miss.isEmpty(), miss);
        BaseData.Post t = d.posts.get(towerKey), h = d.posts.get(doorKey);
        if (!r.check("tower platform and hall door are staffed", t != null && h != null)) { clean(); return; }
        towerMan = t.staff; doorMan = h.staff;
        StringBuilder turned = new StringBuilder();
        for (BaseData.Post x : d.posts.values()) if (x.kind == SpotKind.GUARD && ow.getEntity(x.staff) instanceof HiredGuard e && Math.abs(net.minecraft.util.Mth.wrapDegrees(e.getYHeadRot() - x.facing.toYRot())) > 80) turned.append(' ').append(x.at.toShortString());
        r.check("they look outward", turned.isEmpty(), turned);
        r.check("the tower gun has its gunner", d.posts.values().stream().anyMatch(x -> x.kind == SpotKind.MOUNT && ow.getEntity(x.staff) instanceof HiredGuard e && e.crewingAt() != null));
        BlockPos c = CrewLink.center(ow, site);
        String crew = CrewMember.LOADED.stream().filter(x -> ID.equals(x.ownerId())).map(CrewMember::line).toList().toString();
        r.check("without stations the crew works beside the console", CrewLink.onDuty(ow, c, CrewRole.RADAR) == 1 && CrewLink.onDuty(ow, c, CrewRole.BATTERY) == 1 && CrewLink.onDuty(ow, c, CrewRole.OFFICER) == 1 && CrewLink.crewOnDuty(ow, c), crew);
        r.check("two operators and an officer react in 75 ticks", CrewLink.reactionTicks(ow, c) == 75, CrewLink.reactionTicks(ow, c));
        r.check("the officer keeps a warning for his absent owner, once", CrewLink.tell(ow, c, "x", "Unknown track.") && !CrewLink.tell(ow, c, "x", "Unknown track.")
                && CrewMember.LOADED.stream().anyMatch(x -> ID.equals(x.ownerId()) && x.heldLines() == 1));
        switched(c);
        for (CrewMember x : CrewMember.LOADED) if (ID.equals(x.ownerId()) && x.role() == CrewRole.RADAR) unpaid(x, x.payroll, c);
        // stations: two seats, one for the radar only, one for anybody
        List<CrewLink.Seat> two = List.of(new CrewLink.Seat(c.offset(1, 0, 0), Direction.WEST, CrewRole.RADAR), new CrewLink.Seat(c.offset(-1, 0, 0), Direction.EAST, null));
        CrewLink.seats = (lv, at) -> at.equals(c) ? two : List.of();

        // a fight below the tower, with people about
        BlockPos f = t.at;
        LivingEntity raider = spawn(EntityType.ZOMBIE, new BlockPos(f.getX() + 2, Y + 1, f.getZ() + 12), true), other = spawn(EntityType.VILLAGER, new BlockPos(f.getX() + 6, Y + 1, f.getZ() + 10), false);
        LivingEntity atDoor = spawn(EntityType.ZOMBIE, h.at.relative(h.facing, 13), true), victim = spawn(EntityType.VILLAGER, h.at.relative(h.facing, 13).relative(h.facing.getClockWise()), false);
        spawnNote = other.getHealth();
        rounds(raider);
        Runnable[] watch = new Runnable[1];
        int[] ticks = {0};
        boolean[] left = {false}, shot = {false};
        double[] far = {0};
        watch[0] = () -> {
            if (ow.getEntity(towerMan) instanceof HiredGuard e && !e.atPost()) left[0] = true;
            if (ow.getEntity(towerMan) instanceof HiredGuard e && e.isAiming() && e.getTarget() == raider) shot[0] = true;
            if (ow.getEntity(doorMan) instanceof HiredGuard e) far[0] = Math.max(far[0], Math.sqrt(e.blockPosition().distSqr(h.at)));
            if (++ticks[0] < 160 && (ticks[0] < 60 || raider.isAlive() || atDoor.isAlive())) {   // rookies miss: up to 40 s
                then(5, watch[0]); return; }
            r.check("raiders below the tower and at the door are shot", !raider.isAlive() && !atDoor.isAlive(), ticks[0] * 5 + " ticks, " + raider.getHealth() + " / " + atDoor.getHealth() + aim(towerMan) + aim(doorMan));
            r.check("the tower guard shot from his post and never left it", shot[0] && !left[0], shot[0] + " " + left[0]);
            r.check("a guard on the ground stays near his post", far[0] <= GuardSites.roam(ow, h.at) + 8, far[0]);
            r.check("the villager beside the raider at the door did not stop the shot and is not hurt", !atDoor.isAlive() && victim.isAlive() && victim.getHealth() == victim.getMaxHealth(), victim.getHealth());
            r.check("a bystander is not hurt", other.isAlive() && other.getHealth() == spawnNote, other.getHealth());
            r.check("nobody of the base is hurt or aimed at", g.roster.keySet().stream().allMatch(id -> !(ow.getEntity(id) instanceof LivingEntity e) || !ID.equals(((Staff) e).ownerId()) || e.getHealth() == e.getMaxHealth())
                    && g.roster.keySet().stream().allMatch(id -> !(ow.getEntity(id) instanceof HiredGuard e) || e.getTarget() == null || e.getTarget() instanceof net.minecraft.world.entity.monster.Enemy));
            then(300, this::afterFight);
        };
        then(5, watch[0]);
    }
    private void rounds(LivingEntity raider) {
        Vec3 was = raider.position();
        List<String> bad = new ArrayList<>();
        int places = 0, guards = 0, hits = 0, tower = 0, fight = 0;
        for (BaseData.Post x : d.posts.values()) {
            if (!ID.equals(x.owner) || x.kind != SpotKind.GUARD || !x.raised || !(ow.getEntity(x.staff) instanceof HiredGuard e) || !e.atPost()) continue;
            Vec3 stood = e.position();
            float yaw = e.getYRot(), pitch = e.getXRot(), head = e.getYHeadRot();
            guards++;
            for (int a = 0; a < 16; a++) for (int far = 8; far <= 16; far += 4) {
                if (a == 0 && far == 8 && x.staff.equals(towerMan)) raider.setPos(was);   // the attacker of the fight below
                else raider.setPos(x.at.getX() + .5 + Math.cos(a * Math.PI / 8) * far, Y + 1, x.at.getZ() + .5 + Math.sin(a * Math.PI / 8) * far);
                if (!ow.noCollision(raider)) continue;
                int fine = raider.position().equals(was) ? 6 : 1;
                for (int i = -fine; i <= fine; i++) for (int k = -fine; k <= fine; k++) {
                    e.setPos(x.at.getX() + .5 + i * .37 / fine, stood.y, x.at.getZ() + .5 + k * .37 / fine);
                    if (!ow.noCollision(e) || !e.hasLineOfSight(raider)) continue;
                    Vec3 aim = raider.position().add(0, raider.getBbHeight() * .62, 0);
                    if (!ow.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(e.getEyePosition(), aim).inflate(2), y -> y != e && y != raider && HiredGuard.bystander(y) && HiredGuard.inLine(y, e.getEyePosition(), aim, 1.5)).isEmpty()) continue;
                    int hit = 0;
                    for (int n = 0; n < 20; n++) {
                        raider.setHealth(raider.getMaxHealth()); raider.setDeltaMovement(Vec3.ZERO);
                        e.setYRot(n * 18);
                        e.shoot(raider);
                        if (raider.getHealth() < raider.getMaxHealth()) hit++;
                    }
                    places++; hits += hit;
                    if (hit < 4) { bad.add(hit + " hits: " + x.at.toShortString() + " stands " + i + "," + k + " raider " + raider.blockPosition().toShortString()); if (x.staff.equals(towerMan)) { tower++; if (raider.position().equals(was)) fight++; } }
                }
            }
            e.setPos(stood); e.setYRot(yaw); e.setXRot(pitch); e.setYHeadRot(head);
        }
        raider.setPos(was); raider.setHealth(raider.getMaxHealth()); raider.setDeltaMovement(Vec3.ZERO);
        r.check("whom a raised guard sees he also hits, wherever he stands on his spot (" + guards + " guards, " + places + " lines, " + (places == 0 ? 0 : hits * 5 / places) + " % hits)", guards > 0 && places > 600 && bad.size() <= places / 200, bad.size() + " lines with less than 4 hits of 20, " + tower + " of them from the tower, " + fight + " at the attacker of the fight: " + bad.stream().limit(6).toList());
    }
    private String aim(UUID id) {
        return !(ow.getEntity(id) instanceof HiredGuard e) ? " not here" : " | " + e.blockPosition().toShortString() + " " + e.line() + ", target " + e.getTarget() + ", aiming " + e.isAiming() + ", hand " + e.getMainHandItem() + ", sees " + (e.getTarget() != null && e.hasLineOfSight(e.getTarget()));
    }
    private float spawnNote;
    private LivingEntity spawn(EntityType<? extends Mob> t, BlockPos at, boolean raider) {
        Mob m = t.create(ow);
        m.moveTo(at.getX() + .5, at.getY(), at.getZ() + .5, 0, 0);
        m.setNoAi(true); m.setPersistenceRequired();
        if (raider) m.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_HELMET));   // no daylight fire. No raider tag: War.onJoin turns away tagged mobs that belong to no running raid
        r.check(raider ? "an attacker appears" : "a bystander appears", ow.addFreshEntity(m));
        made.add(m);
        return m;
    }
    /** The off switch, as the server owner's list does it. */
    private void switched(BlockPos c) {
        try {
            var off = net.indcomplex.core.Lanes.class.getDeclaredMethod("remote", List.class);
            off.setAccessible(true);
            off.invoke(null, List.of(MilBase.LANE));
            r.check("switched off: no crew counts, so no automatic fire", !MilBase.on() && !CrewLink.crewOnDuty(ow, c));
            CrewMember one = CrewMember.LOADED.stream().filter(x -> ID.equals(x.ownerId())).findFirst().orElse(null);
            long m = money(), day = net.indcomplex.core.Days.of(ow);
            if (one != null) { one.payroll.lastDay = day - 1; one.payroll.owed = 0; }   // a midnight during this check left a real day open
            r.check("switched off: a new day costs no crew wage", one != null && !one.wages(ow) && one.payroll.owed == 0 && one.payroll.lastDay == day && m == money());
        } catch (ReflectiveOperationException e) { r.check("the switch can be turned", false, e); }
        finally { net.indcomplex.core.Lanes.forget(); }
    }
    private void unpaid(CrewMember who, Payroll pay, BlockPos c) {
        Staff dear = new Staff() {   // the same man at a wage nobody can pay
            @Override public UUID ownerId() { return ID; }
            @Override public String rosterName() { return who.rosterName(); }
            @Override public String kind() { return who.kind(); }
            @Override public CompoundTag profile() { return new CompoundTag(); }
            @Override public String line() { return ""; }
            @Override public int wage() { return Integer.MAX_VALUE; }
            @Override public void dismiss() {}
            @Override public BlockPos anchor() { return null; }
        };
        pay.owed = 1;
        boolean first = pay.pay(p, dear);
        r.check("not paid: he warns, stays and does not work", !first && pay.unpaid() && !who.onDuty() && !CrewLink.crewOnDuty(ow, c));
        pay.owed = 2;
        r.check("a second unpaid day and he goes", pay.pay(p, dear));
        long m = money();
        r.check("paid up, he works again", !pay.pay(p, who) && !pay.unpaid() && who.onDuty() && m - money() == 2L * who.wage());
    }

    private void afterFight() {
        r.check("after the fight all are back at their posts", missing().isEmpty(), missing());
        String crew = CrewMember.LOADED.stream().filter(x -> ID.equals(x.ownerId())).map(x -> x.line() + " sitting " + x.sitting()).toList().toString();
        long sit = CrewMember.LOADED.stream().filter(x -> ID.equals(x.ownerId()) && x.sitting() && x.onDuty()).count();
        r.check("two sit at the two stations, the radar operator at his own", sit == 2 && CrewMember.LOADED.stream().anyMatch(x -> ID.equals(x.ownerId()) && x.role() == CrewRole.RADAR && x.sitting()), crew);
        // death: the replacement keeps the post
        HiredGuard t = (HiredGuard) ow.getEntity(towerMan);
        CrewMember radar = CrewMember.LOADED.stream().filter(x -> ID.equals(x.ownerId()) && x.role() == CrewRole.RADAR).findFirst().orElse(null);
        if (!r.check("two to kill", t != null && radar != null)) { clean(); return; }
        UUID radarId = radar.getUUID();
        t.hurt(ow.damageSources().genericKill(), Float.MAX_VALUE);
        radar.hurt(ow.damageSources().genericKill(), Float.MAX_VALUE);
        Posts.tick(r.server);
        for (int i = 0; i < 6; i++) Posts.tick(r.server);
        r.check("killed: the post waits for his replacement", d.posts.containsKey(towerKey) && Posts.ticket(g, towerMan) != null && Posts.ticket(g, radarId) != null && !CrewLink.crewOnDuty(ow, CrewLink.center(ow, site)));
        long m = money();
        for (UUID id : new UUID[]{towerMan, radarId}) { GarrisonData.Ticket k = Posts.ticket(g, id); if (k != null && Respawns.report(ow, g, k, p)) g.tickets.remove(k); }
        r.check("both replacements come for 30 % of the hire price, same names in the list", m - money() == Math.round(Tier.ROOKIE.hire * .3) + 750 && ow.getEntity(towerMan) instanceof HiredGuard a && a.isAlive() && ow.getEntity(radarId) instanceof CrewMember b && b.isAlive(), m - money());

        // unloaded and back
        HiredGuard h = (HiredGuard) ow.getEntity(doorMan);
        CompoundTag saved = new CompoundTag();
        saved.putString("id", EntityType.getKey(h.getType()).toString());
        h.saveWithoutId(saved);
        h.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        for (int i = 0; i < 6; i++) Posts.tick(r.server);
        r.check("unloaded: the post stays his", ow.getEntity(doorMan) == null && d.posts.containsKey(doorKey) && doorMan.equals(d.posts.get(doorKey).staff));
        then(20, () -> {
            EntityType.loadEntityRecursive(saved, ow, e -> { ow.addFreshEntity(e); return e; });
            then(1100, this::orders);
        });
    }

    private void orders() {
        r.check("replacement and returned guard stand at their posts", Posts.atPost(r.server, towerMan) && Posts.atPost(r.server, doorMan), missing());
        BlockPos c = CrewLink.center(ow, site);
        r.check("the new radar operator works", CrewLink.crewOnDuty(ow, c));
        HiredGuard h = (HiredGuard) ow.getEntity(doorMan);
        CommandData cd = CommandData.get(r.server);
        CommandData.Post lock = cd.post(ow, new BlockPos(BASE + 1, Y + 1, BASE + 1));
        lock.guards.put(doorMan, new CompoundTag());
        BlockPos yard = GuardSites.spot(ow, site);
        h.orderGuard(yard);
        for (int i = 0; i < 6; i++) Posts.tick(r.server);
        r.check("under lockdown nobody is called back to his post", !h.posted() && d.posts.containsKey(doorKey));
        cd.posts.values().remove(lock);
        for (int i = 0; i < 6; i++) Posts.tick(r.server);
        r.check("after the lockdown he is sent back", h.posted());
        // taken off, blocked, damaged
        Outcome o = post("post.clear", towerKey, null, 0, 0);
        HiredGuard t = (HiredGuard) ow.getEntity(towerMan);
        r.check("taken off: the post is free and he stands in the yard", o.ok() && !d.posts.containsKey(towerKey) && !t.posted() && t.getY() < Y + 5, o.say() + " " + t.blockPosition().toShortString());
        BaseSpot x = BaseSpots.find(r.server, site, towerKey);
        BlockState was = ow.getBlockState(x.at());
        ow.setBlock(x.at(), Blocks.STONE.defaultBlockState(), 18);
        o = post("post.assign", towerKey, towerMan, 0, 0);
        r.check("a spot under a player's block is refused with the reason", !o.ok() && o.say().startsWith(BaseSpots.BLOCKED), o.say());
        ow.setBlock(x.at(), was, 18);
        Map<BlockPos, BlockState> holes = new java.util.HashMap<>();
        for (BlockPos q : BlockPos.betweenClosed(x.at().offset(-3, -4, -3), x.at().offset(3, 1, 3))) if (!ow.getBlockState(q).isAir()) holes.put(q.immutable(), ow.getBlockState(q));
        holes.keySet().forEach(q -> ow.setBlock(q, Blocks.AIR.defaultBlockState(), 18));
        o = post("post.assign", towerKey, towerMan, 0, 0);
        r.check("a shot-up platform is refused with the reason", !o.ok() && o.say().startsWith(BaseSpots.DAMAGED), o.say());
        holes.forEach((q, s) -> ow.setBlock(q, s, 18));
        o = post("post.assign", towerKey, towerMan, 0, 0);
        r.check("repaired: he takes the post again", o.ok() && t.posted() && d.posts.containsKey(towerKey), o.say());
        o = post("post.assign", towerKey, UUID.randomUUID(), 0, 0);
        r.check("somebody else's guard is refused", !o.ok(), o.say());
        // an order by radio frees the post
        h.orderFollow();
        Posts.release(r.server, doorMan);
        for (int i = 0; i < 6; i++) Posts.tick(r.server);
        r.check("a radio order frees the post", !d.posts.containsKey(doorKey) && h.order == HiredGuard.O_FOLLOW && !h.posted());
        h.orderGuard(yard);
        // the whole message to a screen, and the time of one round
        BaseNet.send(p, site, null, false);
        long n0 = System.nanoTime();
        for (int i = 0; i < 200; i++) Posts.tick(r.server);
        double us = (System.nanoTime() - n0) / 200_000.0;
        r.check("one round of the posts takes under 2 ms", us < 2000, us + " us");
        org.slf4j.LoggerFactory.getLogger("milposts").info("[milposts] {} posts, one round {} us", d.posts.size(), Math.round(us));
        // the tower is torn down
        ConstructData.get(ow).sites.values().removeIf(s -> { if (!ID.equals(s.owner) || !s.what.equals("watchtower")) return false; s.pos.forEach(q -> { if (q.getY() > Y) ow.setBlock(q, Blocks.AIR.defaultBlockState(), 18); }); return true; });
        for (int i = 0; i < 6; i++) Posts.tick(r.server);
        r.check("tower gone: its posts are free and the guard is a normal guard", d.posts.keySet().stream().noneMatch(k -> k.startsWith("b:watchtower")) && !t.posted() && g.roster.containsKey(towerMan));
        // quitting and dismissal free everything
        String key = d.posts.keySet().stream().findFirst().orElse("");
        UUID last = key.isEmpty() ? null : d.posts.get(key).staff;
        if (last != null && ow.getEntity(last) instanceof HiredGuard q) { q.quit("check"); r.check("one who quits leaves his post empty", !d.posts.containsKey(key) && !g.roster.containsKey(last)); }
        UUID officer = CrewMember.LOADED.stream().filter(y -> ID.equals(y.ownerId()) && y.role() == CrewRole.OFFICER).map(Entity::getUUID).findFirst().orElse(null);
        o = crew("crew.dismiss", "", officer);
        r.check("a crew member can be let go", o.ok() && !g.roster.containsKey(officer) && CrewLink.onDuty(ow, c, CrewRole.OFFICER) == 0, o.say());
        // sold land: a waiting one's money comes back, the posts go
        deed.owner = UUID.randomUUID();
        for (int i = 0; i < 12; i++) Posts.tick(r.server);
        r.check("land sold: nobody of the seller holds a post there", d.posts.values().stream().noneMatch(y -> ID.equals(y.owner)));
        deed.owner = ID;
        clean();
    }

    private void clean() {
        CrewLink.seats = seatsWas;
        CrewLink.forget();
        for (var e : new ArrayList<>(g.roster.entrySet())) if (ID.equals(e.getValue().getUUID("o"))) { if (ow.getEntity(e.getKey()) instanceof Staff s) s.dismiss(); else g.forget(e.getKey()); }
        g.tickets.removeIf(k -> ID.equals(k.owner));
        g.setDirty();
        d.posts.values().removeIf(x -> ID.equals(x.owner));
        d.setDirty();
        made.forEach(Entity::discard);
        ConstructData cd = ConstructData.get(ow);
        for (var s : new ArrayList<>(cd.sites.values())) if (ID.equals(s.owner)) { for (BlockPos q : s.pos) if (q.getY() > Y) ow.setBlock(q, Blocks.AIR.defaultBlockState(), 18); cd.sites.remove(s.id); cd.setDirty(); }
        for (BlockPos q : put) if (q.getY() > Y) ow.setBlock(q, Blocks.AIR.defaultBlockState(), 18);
        FortData.get(ow).orders.remove(ORDER);
        if (deed != null) { PropertyData.get(ow).deeds.remove(deed); PropertyData.get(ow).setDirty(); }
        for (long[] c : forced) ow.setChunkForced((int) c[0], (int) c[1], false);
        long extra = money() - had;
        if (extra > 0) Hooks.charge.charge(p, extra, "check");
        r.done();
    }
}
