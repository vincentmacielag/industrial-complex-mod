/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.science;

import net.indcomplex.factions.Nation;
import net.indcomplex.moon2.Moon2;
import net.indcomplex.space.OwnerKey;
import net.indcomplex.space.moon.MoonTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What happens at the places: reading, searching, repairing, stations, rockets, rescue pods and new meteorites. */
final class Explore {
    private Explore() {}

    static final int ROCKET_TICKS = 20 * 60 * 8, DRILL_TICKS = 20 * 60 * 3, METEOR_FIRST = 20 * 60 * 15, METEOR_EVERY = 20 * 60 * 30, STATION_REACH = 40;

    private static final Map<UUID, long[]> ASKED = new HashMap<>();
    static void forget() { ASKED.clear(); }

    static void give(ServerPlayer p, String id, int n) {
        ItemStack st = new ItemStack(Science.item(id), n);
        if (!p.getInventory().add(st)) p.drop(st, false);
    }

    // ------------------------------------------------------------------ the clock

    static void tick(MinecraftServer s) {
        int t = s.getTickCount();
        Suits.tick(s);
        ScienceCheck.showTick(s);
        if (t % 20 != 11 || !Science.on() || !Book.usable(s)) return;
        ServerLevel moon = s.getLevel(MoonTravel.MOON);
        if (moon != null && !moon.players().isEmpty()) {
            boolean any = false;
            for (ServerPlayer p : new ArrayList<>(moon.players())) {
                if (p.isSpectator()) continue;
                any = true;
                Places.visit(p, moon);
                Board.visit(p);
                pods(p, moon);
            }
            if (any) meteors(s, moon);
        }
        if (t % 100 != 11) return;
        Board.slow(s);
        rockets(s, 100);
        Trips.slow(s, 100);
        Book.flush(s);
        if (moon != null) junk(s, moon);
    }

    /** a finished or ended rescue takes its pod away as soon as the ground is loaded */
    private static void junk(MinecraftServer s, ServerLevel moon) {
        if (Book.root(s).getList("junk", Tag.TAG_COMPOUND).isEmpty()) return;
        for (var it = Book.list(Book.root(s), "junk").iterator(); it.hasNext(); ) {
            BlockPos p = BlockPos.of(((CompoundTag) it.next()).getLong("p"));
            if (!moon.hasChunkAt(p) || Suits.boarding(p)) continue;
            if (moon.getBlockState(p).is(Science.relic(RelicBlock.Kind.POD).get())) moon.removeBlock(p, false);
            it.remove();
            Book.dirty(s);
        }
    }
    /** the pod of a rescue contract comes down on untouched ground when somebody of the crew is near */
    static void pods(ServerPlayer p, ServerLevel moon) {
        for (Board.Open o : Board.open(p, Contract.Type.RESCUE)) {
            if (o.c().contains("pod")) {
                BlockPos at = BlockPos.of(o.c().getLong("pod"));
                if (Suits.near(p, at)) Suits.wait(moon, at);
                continue;
            }
            CompoundTag q = o.c().getList("pts", Tag.TAG_COMPOUND).getCompound(0);
            if (Math.hypot(q.getInt("x") - p.getX(), q.getInt("z") - p.getZ()) > 80) continue;
            for (int i = 0; i < 25; i++) {
                int x = q.getInt("x") + (i % 5 - 2) * 9, z = q.getInt("z") + (i / 5 - 2) * 9;
                if (!moon.hasChunksAt(x - 2, z - 2, x + 2, z + 2) || !PlaceBuilder.untouched(moon, x, z, 2, 1)) continue;
                BlockPos at = new BlockPos(x, net.indcomplex.space.moon.terrain.MoonChunkGenerator.height(x, z) + 1, z);
                moon.setBlock(at, Science.relic(RelicBlock.Kind.POD).get().defaultBlockState(), 3);
                o.c().putLong("pod", at.asLong());
                q.putInt("x", x);
                q.putInt("z", z);
                Book.dirty(p.server);
                break;
            }
        }
    }
    private static void meteors(MinecraftServer s, ServerLevel moon) {
        CompoundTag root = Book.root(s);
        CompoundTag f = root.getCompound("fresh");
        if (!f.isEmpty()) for (ServerPlayer p : moon.players()) {
            double d = Math.hypot(f.getInt("x") - p.getX(), f.getInt("z") - p.getZ());
            if (f.getBoolean("built")) { if (d < 9) { root.remove("fresh"); Book.dirty(s); break; } continue; }
            if (d > 100 || !moon.hasChunksAt(f.getInt("x") - 34, f.getInt("z") - 34, f.getInt("x") + 34, f.getInt("z") + 34)) continue;
            boolean ok = false;
            for (int i = 0; i < 9 && !ok; i++) {
                int x = f.getInt("x") + (i % 3 - 1) * 26, z = f.getInt("z") + (i / 3 - 1) * 26;
                if (ok = PlaceBuilder.fresh(moon, x, z)) { f.putInt("x", x); f.putInt("z", z); f.putBoolean("built", true); }
            }
            if (!ok) root.remove("fresh");
            Book.dirty(s);
            break;
        }
        int in = root.contains("meteorIn") ? root.getInt("meteorIn") : METEOR_FIRST;
        root.putInt("meteorIn", in - 20);
        if (in > 0) return;
        ServerPlayer p = moon.players().get(moon.random.nextInt(moon.players().size()));
        for (int i = 0; i < 20; i++) {
            double a = moon.random.nextDouble() * Math.PI * 2, d = 130 + moon.random.nextInt(90);
            int x = p.getBlockX() + (int) (Math.cos(a) * d), z = p.getBlockZ() + (int) (Math.sin(a) * d);
            if (Places.baseGround(x, z) || MoonRegions.fromSite(x, z) > MoonRegions.EDGE) continue;
            CompoundTag n = new CompoundTag();
            n.putInt("x", x);
            n.putInt("z", z);
            root.put("fresh", n);
            root.putInt("meteorIn", METEOR_EVERY);
            for (ServerPlayer q : moon.players()) {
                Book.say(q, "A meteorite came down " + MoonRegions.where(x, z) + ". A Moon Scanner points to it.");
                q.playNotifySound(SoundEvents.GENERIC_EXPLODE.value(), SoundSource.AMBIENT, 0.25f, 0.5f);
            }
            break;
        }
        Book.dirty(s);
    }

    // ------------------------------------------------------------------ right-clicks

    static void touch(ServerPlayer p, BlockPos pos, RelicBlock.Kind kind) {
        MinecraftServer s = p.server;
        if (!Science.on()) { Book.say(p, Science.OFF); return; }
        if (!Book.usable(s)) return;
        if (kind == RelicBlock.Kind.STATION) { station(p, pos); return; }
        if (kind == RelicBlock.Kind.ROCKET) { launch(p, pos); return; }
        if (kind == RelicBlock.Kind.POD) { pod(p, pos); return; }
        CompoundTag c = p.level().dimension() == MoonTravel.MOON ? Places.near(s, pos, 24) : null;
        if (c == null) { Book.say(p, "Old space equipment."); return; }
        if (!Places.known(s, p.getUUID(), c)) Places.found(p, c);
        switch (kind) {
            case PROBE -> {
                boolean any = false;
                for (Board.Open o : Board.open(p, Contract.Type.DATA)) if (o.c().getInt("place") == c.getInt("id")) any |= Board.complete(s, o.owner(), o.c(), p);
                if (!any) Book.say(p, "The memory card: " + Places.note(c));
                find(p, c);
            }
            case CRATE -> {
                long[] more = c.getLongArray("more");
                int k = -1;
                for (int i = 0; i < more.length; i++) if (more[i] == pos.asLong()) k = i;
                if (k < 0) find(p, c); else take(p, c, "taken" + k, STORES);
            }
            case TERMINAL -> terminal(p, c);
            case LOG -> read(p, pos, c);
            case DRILL, MAST -> drill(p, c);
            default -> Book.say(p, Places.name(c) + ". " + Places.note(c));
        }
    }

    /** what lies in the crate of each kind of place */
    static Object[] loot(Places.Kind k) {
        return switch (k) {
            case LANDING -> new Object[] {"minecraft:gold_ingot", 2, "battery_pack", 2, Samples.ROCK_ID, 4};
            case PROBE -> new Object[] {"circuit_board", 4, "solar_cell", 4, "camera_module", 1};
            case TUBE -> new Object[] {"moon_crystal", 2, "minecraft:torch", 16};
            case ICE -> new Object[] {Samples.ICE_ID, 2, "liquid_oxygen", 4};
            case METEOR -> new Object[] {Samples.METEOR_ID, 1};
            case BOULDERS -> new Object[] {Samples.ROCK_ID, 6, "minecraft:bread", 6};
            case OUTPOST -> new Object[] {"liquid_oxygen", 10, "circuit_board", 3, "minecraft:cooked_beef", 8};
            case DRILL -> new Object[] {Samples.BASALT_ID, 3, "steel_plate", 4};
        };
    }
    /** what the store hut of an outpost still holds */
    static final Object[] STORES = {"water_canister", 4, "battery_pack", 1, "minecraft:bread", 8};
    private static void find(ServerPlayer p, CompoundTag c) { take(p, c, "taken", loot(Places.kind(c))); }
    /** once for the whole world: whoever opens it first has it */
    private static void take(ServerPlayer p, CompoundTag c, String key, Object[] l) {
        if (c.contains(key)) { Book.say(p, "Empty. " + c.getString(key) + " was here before you."); return; }
        c.putString(key, p.getGameProfile().getName());
        Book.dirty(p.server);
        StringBuilder b = new StringBuilder("You take ");
        for (int i = 0; i < l.length; i += 2) {
            give(p, (String) l[i], (Integer) l[i + 1]);
            b.append(i == 0 ? "" : ", ").append(l[i + 1]).append(" ").append(Science.words((String) l[i]));
        }
        Book.say(p, b + ".");
        p.playNotifySound(SoundEvents.BARREL_OPEN, SoundSource.BLOCKS, 0.8f, 0.8f);
    }
    /** a log pad: every one tells a piece; who has read all of a place is paid once for it */
    static void read(ServerPlayer p, BlockPos pos, CompoundTag c) {
        long[] logs = c.getLongArray("logs");
        int k = 0;
        for (int i = 0; i < logs.length; i++) if (logs[i] == pos.asLong()) k = i;
        Book.say(p, "Log: " + Logs.text(Places.kind(c), c.getInt("n"), k));
        p.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8f, 1f);
        CompoundTag mine = Places.log(p.server, p.getUUID());
        int id = c.getInt("id");
        mine.putBoolean("l" + id + "_" + k, true);
        Book.dirty(p.server);
        if (mine.contains("a" + id) || Places.read(mine, c) < logs.length) return;
        mine.putBoolean("a" + id, true);
        net.indcomplex.space.contracts.Payouts.award(p.server, "p:" + p.getUUID(), Logs.PAY);
        Book.say(p, "That was the last log of " + Places.name(c) + ". The Atlas archive pays " + net.indcomplex.economy.Money.fmt(Logs.PAY) + " for the copy.");
    }
    private static void terminal(ServerPlayer p, CompoundTag c) {
        String no = "";
        for (Board.Open o : Board.open(p, Contract.Type.DELIVER)) {
            if (o.c().getInt("place") != c.getInt("id")) continue;
            String said = Board.take(p, o.t());
            if (said.isEmpty()) { Board.complete(p.server, o.owner(), o.c(), p); return; }
            no = o.t().title() + ": " + said;
        }
        if (!no.isEmpty()) { Book.say(p, no); return; }
        String n = c.getString("nation");
        Book.say(p, Places.name(c) + (n.isEmpty() ? "" : ", built by " + Nation.shortName(n)) + ". " + Places.note(c));
    }
    /** the old drill has charge for one more run */
    private static void drill(ServerPlayer p, CompoundTag c) {
        long now = p.server.overworld().getGameTime();
        if (c.getBoolean("drilled")) { Book.say(p, "The drill's battery is empty. " + Places.note(c)); return; }
        if (!c.contains("drill")) {
            c.putLong("drill", now + DRILL_TICKS);
            Book.dirty(p.server);
            Book.say(p, "The motor starts. It has charge for one core run: come back in " + DRILL_TICKS / 1200 + " minutes.");
            p.level().playSound(null, p.blockPosition(), SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 1f, 0.5f);
            return;
        }
        long left = c.getLong("drill") - now;
        if (left > 0) { Book.say(p, "Drilling: " + (left + 1199) / 1200 + " min left."); return; }
        c.putBoolean("drilled", true);
        Book.dirty(p.server);
        if (Places.kind(c) == Places.Kind.ICE) { give(p, Samples.ICE_ID, 3); Book.say(p, "3 ice cores come up, clear as glass."); return; }
        give(p, Samples.BASALT_ID, 4);
        give(p, "moon_crystal", 1);
        Book.say(p, "4 basalt cores come up, and a crystal from 200 m down.");
    }
    private static void pod(ServerPlayer p, BlockPos pos) {
        for (Board.Open o : Board.open(p, Contract.Type.RESCUE)) {
            if (!o.c().contains("pod") || o.c().getLong("pod") != pos.asLong()) continue;
            String no = Board.take(p, o.t());
            if (!no.isEmpty()) { Book.say(p, "The crew needs it all at once. " + no); return; }
            ServerLevel lv = p.serverLevel();
            if (!Board.complete(p.server, o.owner(), o.c(), p)) return;
            Suits.board(lv, pos);
            Book.say(p, "'Thank you! We are going home.' The crew climbs into the pod. Step back, it lifts off.");
            return;
        }
        if (Suits.boarding(pos)) { Book.say(p, "They are climbing in. Step back."); return; }
        Book.say(p, "The crew waves you off. Another crew has the contract to help them.");
    }

    // ------------------------------------------------------------------ survey stations

    private static CompoundTag stations(MinecraftServer s) { return Book.map(Book.root(s), "stations"); }

    static void stationSet(ServerPlayer p, BlockPos pos) { if (Science.on() && Book.usable(p.server) && !link(p, pos)) Book.say(p, "The station stands. No contract of yours asks for one here."); }
    static void stationGone(ServerLevel lv, BlockPos pos) {
        if (!Book.usable(lv.getServer()) || !stations(lv.getServer()).contains(Book.at(lv, pos))) return;
        stations(lv.getServer()).remove(Book.at(lv, pos));
        Book.dirty(lv.getServer());
    }
    private static boolean link(ServerPlayer p, BlockPos pos) {
        if (p.level().dimension() != MoonTravel.MOON) return false;
        MinecraftServer s = p.server;
        for (Board.Open o : Board.open(p, Contract.Type.STATION)) {
            CompoundTag q = o.c().getList("pts", Tag.TAG_COMPOUND).getCompound(0);
            if (Math.hypot(q.getInt("x") - pos.getX(), q.getInt("z") - pos.getZ()) > STATION_REACH) continue;
            boolean has = false;
            for (String k : stations(s).getAllKeys()) has |= stations(s).getCompound(k).getInt("mid") == o.c().getInt("id");
            if (has) continue;
            CompoundTag e = new CompoundTag();
            e.putString("owner", o.owner());
            e.putInt("mid", o.c().getInt("id"));
            e.putLong("done", s.overworld().getGameTime() + o.t().n() * 1200L);
            stations(s).put(Book.at(p.level(), pos), e);
            Book.dirty(s);
            Book.say(p, o.t().title() + ": the station is measuring. Come back in " + o.t().n() + " minutes and read it.");
            return true;
        }
        return false;
    }
    private static void station(ServerPlayer p, BlockPos pos) {
        MinecraftServer s = p.server;
        String at = Book.at(p.level(), pos);
        CompoundTag e = stations(s).getCompound(at);
        CompoundTag c = e.isEmpty() ? null : byId(s, e.getInt("mid"));
        if (c == null) {
            if (!e.isEmpty()) { stations(s).remove(at); Book.dirty(s); }
            if (!link(p, pos)) Book.say(p, "Survey Station: ready. Set it down within " + STATION_REACH + " m of the spot a contract names.");
            return;
        }
        String owner = ownerOf(s, e.getInt("mid"));
        if (!OwnerKey.isMember(owner, p.getUUID())) { Book.say(p, "This station works for " + OwnerKey.name(s, owner) + "."); return; }
        long left = e.getLong("done") - s.overworld().getGameTime();
        if (left > 0) { Book.say(p, "Measuring: " + (left + 1199) / 1200 + " min left."); return; }
        stations(s).remove(at);
        Book.dirty(s);
        Board.complete(s, owner, c, p);
        Book.say(p, "The readings are sent. You can pick the station up and use it again.");
    }
    static String stationWords(MinecraftServer s, String owner, int mid) {
        for (String k : stations(s).getAllKeys()) {
            CompoundTag e = stations(s).getCompound(k);
            if (e.getInt("mid") != mid) continue;
            long left = e.getLong("done") - s.overworld().getGameTime();
            return left > 0 ? "Measuring: " + (left + 1199) / 1200 + " min left." : "Finished: go there and right-click the station.";
        }
        return "No station there yet.";
    }

    /** an open contract by number, whoever holds it now */
    static CompoundTag byId(MinecraftServer s, int mid) {
        String o = ownerOf(s, mid);
        return o.isEmpty() ? null : Board.find(Board.active(s, o), mid);
    }
    private static String ownerOf(MinecraftServer s, int mid) {
        CompoundTag all = Book.map(Book.root(s), "owners");
        for (String k : all.getAllKeys()) if (Board.find(all.getCompound(k).getList("active", Tag.TAG_COMPOUND), mid) != null) return k;
        return "";
    }

    // ------------------------------------------------------------------ the sample rocket

    static void launch(ServerPlayer p, BlockPos pos) {
        MinecraftServer s = p.server;
        ServerLevel lv = p.serverLevel();
        if (lv != s.overworld()) { Book.say(p, "A Sample Rocket starts from Earth."); return; }
        if (!lv.canSeeSky(pos.above())) { Book.say(p, "It needs open sky above it."); return; }
        long now = lv.getGameTime();
        long[] asked = ASKED.get(p.getUUID());
        if (asked == null || asked[0] != pos.asLong() || now - asked[1] > 200) {
            ASKED.put(p.getUUID(), new long[] {pos.asLong(), now});
            Book.say(p, "Ready. Right-click it again to launch: it flies to the Moon and back alone in " + ROCKET_TICKS / 1200 + " minutes.");
            return;
        }
        ASKED.remove(p.getUUID());
        ListTag up = Book.list(Book.root(s), "rockets");
        CompoundTag e = new CompoundTag();
        for (Board.Open o : Board.open(p, Contract.Type.ROCKET)) {
            boolean used = false;
            for (Tag t : up) used |= ((CompoundTag) t).getInt("mid") == o.c().getInt("id");
            if (!used) { e.putInt("mid", o.c().getInt("id")); break; }
        }
        e.putUUID("by", p.getUUID());
        e.putInt("left", ROCKET_TICKS);
        up.add(e);
        Book.dirty(s);
        lv.removeBlock(pos, false);
        Book.say(p, e.contains("mid") ? "Launched for your contract. It pays when the capsule is back." : "Launched. The samples come to you when the capsule is back.");
        Suits.launch(lv, pos, "sample_rocket");
    }
    /** flights go on while the one who launched is online */
    static void rockets(MinecraftServer s, int ticks) {
        if (Book.root(s).getList("rockets", Tag.TAG_COMPOUND).isEmpty()) return;
        ListTag up = Book.list(Book.root(s), "rockets");
        for (Tag t : new ArrayList<>(up)) {
            CompoundTag e = (CompoundTag) t;
            ServerPlayer by = s.getPlayerList().getPlayer(e.getUUID("by"));
            String owner = e.contains("mid") ? ownerOf(s, e.getInt("mid")) : "";
            if (by == null && (owner.isEmpty() || OwnerKey.online(s, owner).isEmpty())) continue;
            e.putInt("left", e.getInt("left") - ticks);
            Book.dirty(s);
            if (e.getInt("left") > 0 || !land(s, e, by, owner)) continue;
            up.remove(e);
        }
    }
    static boolean land(MinecraftServer s, CompoundTag e, ServerPlayer by, String owner) {
        if (!owner.isEmpty()) { Board.complete(s, owner, Board.find(Board.active(s, owner), e.getInt("mid")), by); return true; }
        if (by == null) return false;
        give(by, Samples.SOIL_ID, 6);
        give(by, Samples.ROCK_ID, 4);
        give(by, Samples.BASALT_ID, 1);
        Book.say(by, "Your Sample Rocket is back: 6 soil samples, 4 moon rocks and a basalt core.");
        return true;
    }
    /** a climbing rocket the server saved when it stopped is not brought back */
    static void joined(EntityJoinLevelEvent e) {
        if (e.loadedFromDisk() && e.getEntity().getTags().contains(Suits.RISING)) e.setCanceled(true);
    }
}
