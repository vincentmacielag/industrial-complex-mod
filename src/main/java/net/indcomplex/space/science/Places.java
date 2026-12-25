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
import net.indcomplex.moonbase.Base;
import net.indcomplex.space.moon.MoonTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** The places to find: 24 spots drawn once from the world's seed and saved, built when somebody first comes near. */
public final class Places {
    private Places() {}

    public enum Kind {
        LANDING("Old Landing Site"), PROBE("Crashed Probe"), TUBE("Lava Tube"), ICE("Ice Crater"),
        METEOR("Meteorite Crater"), BOULDERS("Boulder Field"), OUTPOST("Abandoned Outpost"), DRILL("Deep Drill Site");
        public final String words;
        Kind(String words) { this.words = words; }
    }
    static final int EACH = 3, BUILD_RANGE = 110, SEE_RANGE = 22, BASE_ROOM = 150;
    static final long FIRST_PAY = 4_000, ALL_KINDS_PAY = 25_000;

    /** what you read there: three of each kind, %s = the country */
    private static final String[][] NOTES = {
        {"The plaque reads: 'Two of us stood here for 21 hours. %s remembers.' Their boot prints are still sharp.",
         "A checklist is taped to the leg. The last line, 'leave the flag', is ticked twice.",
         "Somebody from %s scratched a chess board into the foil. White was winning."},
        {"The probe came in 40 m/s too fast: one unit of measure was wrong in its program. %s never said so in public.",
         "Its last picture was the ground, very close. The memory card is still in the slot.",
         "The solar panel still turns to the sun. Nobody at %s has answered it for years."},
        {"Lava ran here once and left a pipe behind. The crystals grew in the dark for three billion years.",
         "A note on the wall: 'Steady 17 below zero down here. Best place on the Moon to build a home.'",
         "The crystals ring when you walk. The floor is smooth enough to drive on."},
        {"No sunlight has touched this floor in two billion years. The ice is older than the seas.",
         "A %s beacon counts the cold: 170 below zero, every hour, for eleven years.",
         "Drill here and you drink water that came on a comet."},
        {"The rock is black, heavy and still warm in the middle. It is iron from the heart of a broken world.",
         "It hit at 20 km a second. The crater took less time to make than you needed to read this.",
         "The ground is glass all around it. The metal inside has never been on a planet."},
        {"The biggest stone rolled 300 m down a hill nobody can find any more. Its track is gone.",
         "Somebody from %s stacked a cairn here so the next crew would not get lost. It works.",
         "One of the boulders is hollow."},
        {"The log ends: 'Relief ship delayed again. We take the last lander home. Lights left on for whoever comes.'",
         "%s kept four people here for a year. The dinner table is still set.",
         "The terminal still works. It asks for your name and says: 'Welcome back.'"},
        {"The drill stopped at 212 m when the money at %s ran out. The motor still has charge.",
         "The drill log says: basalt, basalt, basalt, then one word: 'hollow'.",
         "The cores were packed for the trip home and never sent. The crate is still here."}};
    private static final String[][] NAMES = {
        {"Quiet Plain", "Long Shadow", "First Step"}, {"Hard Stop", "Lost Signal", "Broken Wing"}, {"Glass Hall", "Deep Echo", "Blue Vein"},
        {"Cold Cup", "Old Water", "Night Pool"}, {"Black Heart", "Iron Seed", "Hammer Fall"}, {"Giant's Marbles", "The Cairn", "Hollow Stone"},
        {"Station Dawn", "Station Ember", "Station Far Light"}, {"Drill Hole One", "Basalt Deep", "Last Metre"}};

    static CompoundTag make(int id, Kind k, int n, int x, int z, String nation) {
        CompoundTag t = new CompoundTag();
        t.putInt("id", id); t.putString("kind", k.name()); t.putInt("n", n); t.putInt("x", x); t.putInt("z", z); t.putString("nation", nation);
        return t;
    }
    /** the sites where bases may stand, whether taken yet or not */
    static boolean baseGround(int x, int z) {
        for (int[] o : new int[][] {{0, 0}, {300, 0}, {-300, 0}, {0, 300}, {0, -300}})
            if (Math.abs(x - Base.CENTRE - o[0]) < BASE_ROOM && Math.abs(z - Base.CENTRE - o[1]) < BASE_ROOM) return true;
        return false;
    }
    /** 24 places for this seed: each kind once near, once further out and once far off. */
    static ListTag draw(long seed, List<String> nations) {
        Random r = new Random(seed * 31 + 40_041);
        ListTag out = new ListTag();
        int[][] ring = {{230, 520}, {480, 900}, {850, 1300}};
        for (int n = 0; n < EACH; n++) for (Kind k : Kind.values()) {
            for (int turn = 0; ; turn++) {
                double a = r.nextDouble() * Math.PI * 2, d = ring[n][0] + r.nextDouble() * (ring[n][1] - ring[n][0]);
                if (k == Kind.ICE) { a = -Math.PI / 2 + (r.nextDouble() - 0.5) * 1.6; d = 800 + r.nextDouble() * 520; }
                int x = MoonTravel.SITE.getX() + (int) (Math.cos(a) * d), z = MoonTravel.SITE.getZ() + (int) (Math.sin(a) * d);
                boolean bad = baseGround(x, z) || k == Kind.ICE && !MoonRegions.polar(x, z) || k == Kind.DRILL && turn < 600 && !MoonRegions.maria(x, z);
                for (Tag t : out) bad |= Math.hypot(((CompoundTag) t).getInt("x") - x, ((CompoundTag) t).getInt("z") - z) < (turn < 2000 ? 150 : 70);
                if (bad && turn < 5000) continue;
                out.add(make(out.size(), k, n, x, z, nations.isEmpty() ? "" : nations.get(r.nextInt(nations.size()))));
                break;
            }
        }
        return out;
    }
    static ListTag all(MinecraftServer s) {
        CompoundTag root = Book.root(s);
        if (root.getList("places", Tag.TAG_COMPOUND).isEmpty()) {
            root.put("places", draw(s.overworld().getSeed(), Nation.list().stream().map(Nation::id).toList()));
            Book.dirty(s);
        }
        return root.getList("places", Tag.TAG_COMPOUND);
    }
    static CompoundTag get(MinecraftServer s, int id) {
        for (Tag t : all(s)) if (((CompoundTag) t).getInt("id") == id) return (CompoundTag) t;
        return null;
    }
    static Kind kind(CompoundTag t) { return Kind.valueOf(t.getString("kind")); }
    static String name(CompoundTag t) { return NAMES[kind(t).ordinal()][t.getInt("n") % EACH]; }
    static String note(CompoundTag t) {
        String n = t.getString("nation");
        return NOTES[kind(t).ordinal()][t.getInt("n") % EACH].replace("%s", n.isEmpty() ? "Nobody" : Nation.shortName(n));
    }
    static BlockPos pos(CompoundTag t) { return new BlockPos(t.getInt("x"), t.contains("y") ? t.getInt("y") : MoonTravel.GROUND, t.getInt("z")); }
    static double dist(CompoundTag t, double x, double z) { return Math.hypot(t.getInt("x") + 0.5 - x, t.getInt("z") + 0.5 - z); }

    /** the place a block belongs to */
    static CompoundTag near(MinecraftServer s, BlockPos p, int within) {
        CompoundTag best = null;
        for (Tag t : all(s)) {
            CompoundTag c = (CompoundTag) t;
            if (c.getBoolean("built") && dist(c, p.getX(), p.getZ()) <= within && (best == null || dist(c, p.getX(), p.getZ()) < dist(best, p.getX(), p.getZ()))) best = c;
        }
        return best;
    }
    static CompoundTag log(MinecraftServer s, java.util.UUID who) { return Book.map(Book.map(Book.root(s), "log"), who.toString()); }
    static boolean known(MinecraftServer s, java.util.UUID who, CompoundTag place) { return log(s, who).contains("" + place.getInt("id")); }

    /** log pads of a place this person has read */
    static int read(CompoundTag log, CompoundTag c) {
        int n = 0;
        for (int i = 0; i < c.getLongArray("logs").length; i++) if (log.contains("l" + c.getInt("id") + "_" + i)) n++;
        return n;
    }
    static String logWords(CompoundTag log, CompoundTag c) {
        int all = c.getLongArray("logs").length;
        return all == 0 ? "" : " Logs read: " + read(log, c) + " of " + all + ".";
    }
    /** the rooms of an old outpost still hold air */
    public static boolean air(net.minecraft.world.level.Level lv, BlockPos p) {
        if (!(lv instanceof ServerLevel moon) || lv.dimension() != MoonTravel.MOON || !Book.usable(moon.getServer())) return false;
        CompoundTag c = near(moon.getServer(), p, 24);
        if (c == null || !c.contains("air")) return false;
        int[] a = c.getIntArray("air");
        for (int i = 0; i + 5 < a.length; i += 6)
            if (p.getX() >= a[i] && p.getY() >= a[i + 1] && p.getZ() >= a[i + 2] && p.getX() <= a[i + 3] && p.getY() <= a[i + 4] && p.getZ() <= a[i + 5]) return true;
        return false;
    }

    private static final Map<Integer, Long> LATER = new HashMap<>();
    static void forget() { LATER.clear(); }

    /** once a second for a player on the Moon */
    static void visit(ServerPlayer p, ServerLevel moon) {
        MinecraftServer s = p.server;
        for (Tag t : all(s)) {
            CompoundTag c = (CompoundTag) t;
            double d = dist(c, p.getX(), p.getZ());
            if (d > BUILD_RANGE) continue;
            if (!c.getBoolean("built")) {
                int id = c.getInt("id");
                if (LATER.getOrDefault(id, 0L) > moon.getGameTime()) continue;
                int did = PlaceBuilder.tryBuild(moon, c);
                if (did == PlaceBuilder.NO_ROOM) LATER.put(id, moon.getGameTime() + 1200);     // somebody built here: look again in a minute
                if (did == PlaceBuilder.BUILT) Book.dirty(s);
            } else if (d <= SEE_RANGE && !known(s, p.getUUID(), c)) found(p, c);
        }
    }

    static void found(ServerPlayer p, CompoundTag c) {
        MinecraftServer s = p.server;
        CompoundTag log = log(s, p.getUUID());
        log.putLong("" + c.getInt("id"), Book.day(s));
        Book.say(p, "You found " + name(c) + ", " + article(kind(c).words) + ". " + note(c));
        Book.say(p, "Discoveries: " + places(log) + " of " + all(s).size() + " (Tablet, Moon). Look around: there is something to use or take here.");
        p.playNotifySound(net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, net.minecraft.sounds.SoundSource.PLAYERS, 0.6f, 1.2f);
        String own = "p:" + p.getUUID();
        if (!c.contains("by")) {
            c.putString("by", p.getGameProfile().getName());
            net.indcomplex.space.contracts.Payouts.award(s, own, FIRST_PAY);
            Book.say(p, "First to find it: " + net.indcomplex.economy.Money.fmt(FIRST_PAY) + " from the Atlas map office.");
        }
        java.util.Set<Kind> kinds = new java.util.HashSet<>();
        for (Tag t : all(s)) if (known(s, p.getUUID(), (CompoundTag) t)) kinds.add(kind((CompoundTag) t));
        if (kinds.size() == Kind.values().length && !log.getBoolean("allKinds")) {
            log.putBoolean("allKinds", true);
            net.indcomplex.space.contracts.Payouts.award(s, own, ALL_KINDS_PAY);
            Book.say(p, "You have seen every kind of place on the Moon: " + net.indcomplex.economy.Money.fmt(ALL_KINDS_PAY) + ".");
        }
        Book.dirty(s);
    }
    static int places(CompoundTag log) { return (int) log.getAllKeys().stream().filter(k -> Character.isDigit(k.charAt(0))).count(); }
    private static String article(String w) { return ("AEIOU".indexOf(w.charAt(0)) >= 0 ? "an " : "a ") + w; }

    static CompoundTag unknown(ServerPlayer p) {
        CompoundTag best = null;
        for (Tag t : all(p.server)) {
            CompoundTag c = (CompoundTag) t;
            if (known(p.server, p.getUUID(), c)) continue;
            if (best == null || dist(c, p.getX(), p.getZ()) < dist(best, p.getX(), p.getZ())) best = c;
        }
        return best;
    }
    static List<CompoundTag> of(MinecraftServer s, java.util.function.Predicate<CompoundTag> want) {
        List<CompoundTag> out = new ArrayList<>();
        for (Tag t : all(s)) if (want.test((CompoundTag) t)) out.add((CompoundTag) t);
        return out;
    }
}
