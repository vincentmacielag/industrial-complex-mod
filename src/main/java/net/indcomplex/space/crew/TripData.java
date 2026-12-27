/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.crew;

import net.indcomplex.IndComplex;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** data/indcomplex_moontrip.dat: what is fitted at each crew gantry and who is away from the ground. */
public final class TripData extends SavedData {
    public enum Phase { ASCENT, ORBIT, TRANSIT, MOON }

    public static final class Gantry {
        /** ItemStack NBT of the fitted capsule and lander; empty = none. */
        public CompoundTag capsule = new CompoundTag(), lander = new CompoundTag();
        public int oxygen, methane;
        public final Set<UUID> seats = new LinkedHashSet<>();
        public final Set<UUID> guests = new LinkedHashSet<>();
        /** Argosy: the fitted crew cabin (Crew Capsules as ItemStack NBT) and the ship's cargo hold. */
        public ListTag deck = new ListTag();
        public final Hold hold = new Hold();

        boolean empty() { return capsule.isEmpty() && lander.isEmpty() && oxygen == 0 && methane == 0 && seats.isEmpty() && guests.isEmpty() && deck.isEmpty() && hold.isEmpty(); }
    }

    public static final class Away {
        public Phase phase = Phase.ORBIT;
        public BlockPos gantry = BlockPos.ZERO, home = BlockPos.ZERO;
        public UUID flight = new UUID(0, 0);
        public UUID ship;
        public BlockPos shipAt;
        public long arriveAt;
        public int oxygen = Trip.MOON_OXYGEN, methane = Trip.MOON_METHANE;
        /** told to go home and waiting for the ground to load */
        public boolean leaving;
        public boolean guest;
        public int job;
    }

    /** One shared container per gantry. {@link #open} says who may still use an open screen of it. */
    public static final class Hold extends SimpleContainer {
        public java.util.function.Predicate<Player> open = p -> false;
        Hold() { super(54); }
        @Override public boolean stillValid(Player p) { return open.test(p); }
    }

    public final Map<BlockPos, Gantry> gantries = new LinkedHashMap<>();
    public final Map<UUID, Away> away = new LinkedHashMap<>();
    private final ListTag bad = new ListTag();
    boolean moved, due;
    int savedAt;

    public static TripData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(TripData::new, TripData::load, null), "indcomplex_moontrip");
    }

    public Gantry gantry(BlockPos p) {
        return gantries.computeIfAbsent(p.immutable(), k -> {
            Gantry g = new Gantry();
            g.hold.addListener(c -> { setDirty(); moved = true; });
            return g;
        });
    }

    public boolean inUse(MinecraftServer s, BlockPos gantry) {
        return away.entrySet().stream().anyMatch(e -> e.getValue().gantry.equals(gantry) && s.getPlayerList().getPlayer(e.getKey()) != null);
    }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        ListTag g = new ListTag(), a = new ListTag();
        gantries.forEach((pos, x) -> {
            if (x.empty()) return;
            CompoundTag e = new CompoundTag();
            e.putLong("p", pos.asLong()); e.put("capsule", x.capsule); e.put("lander", x.lander);
            e.putInt("ox", x.oxygen); e.putInt("ch4", x.methane);
            ListTag s = new ListTag();
            for (UUID u : x.seats) { CompoundTag c = new CompoundTag(); c.putUUID("u", u); s.add(c); }
            e.put("seats", s);
            if (!x.guests.isEmpty()) {
                ListTag q = new ListTag();
                for (UUID u : x.guests) { CompoundTag c = new CompoundTag(); c.putUUID("u", u); q.add(c); }
                e.put("guests", q);
            }
            e.put("deck", x.deck.copy());
            e.put("hold", ContainerHelper.saveAllItems(new CompoundTag(), x.hold.getItems(), reg));
            g.add(e);
        });
        away.forEach((who, x) -> {
            CompoundTag e = new CompoundTag();
            e.putUUID("u", who); e.putString("phase", x.phase.name()); e.putLong("gantry", x.gantry.asLong());
            e.putLong("home", x.home.asLong()); e.putUUID("flight", x.flight); e.putLong("arrive", x.arriveAt); e.putInt("ox", x.oxygen); e.putInt("ch4", x.methane);
            if (x.ship != null) e.putUUID("ship", x.ship);
            if (x.leaving) e.putBoolean("leaving", true);
            if (x.guest) e.putBoolean("guest", true);
            if (x.shipAt != null) e.putLong("shipAt", x.shipAt.asLong());
            a.add(e);
        });
        t.put("gantries", g); t.put("away", a); t.put("bad", bad.copy());
        return t;
    }

    public static TripData load(CompoundTag t, HolderLookup.Provider reg) {
        TripData d = new TripData();
        d.bad.addAll(t.getList("bad", Tag.TAG_COMPOUND));
        for (Tag raw : t.getList("gantries", Tag.TAG_COMPOUND)) {
            try {
                CompoundTag e = (CompoundTag) raw;
                Gantry x = d.gantry(BlockPos.of(e.getLong("p")));
                x.capsule = e.getCompound("capsule"); x.lander = e.getCompound("lander");
                x.oxygen = e.getInt("ox"); x.methane = e.getInt("ch4");
                for (Tag s : e.getList("seats", Tag.TAG_COMPOUND)) x.seats.add(((CompoundTag) s).getUUID("u"));
                for (Tag s : e.getList("guests", Tag.TAG_COMPOUND)) x.guests.add(((CompoundTag) s).getUUID("u"));
                x.deck = e.getList("deck", Tag.TAG_COMPOUND);
                ContainerHelper.loadAllItems(e.getCompound("hold"), x.hold.getItems(), reg);
            } catch (Exception ex) { IndComplex.LOG.error("moontrip: one gantry entry could not be read; kept", ex); d.bad.add(raw.copy()); }
        }
        for (Tag raw : t.getList("away", Tag.TAG_COMPOUND)) {
            try {
                CompoundTag e = (CompoundTag) raw;
                Away x = new Away();
                x.phase = Phase.valueOf(e.getString("phase")); x.gantry = BlockPos.of(e.getLong("gantry"));
                x.home = BlockPos.of(e.getLong("home")); x.flight = e.getUUID("flight"); x.arriveAt = e.getLong("arrive");
                if (e.contains("ox")) { x.oxygen = e.getInt("ox"); x.methane = e.getInt("ch4"); }
                if (e.hasUUID("ship")) x.ship = e.getUUID("ship");
                x.leaving = e.getBoolean("leaving");
                x.guest = e.getBoolean("guest");
                if (e.contains("shipAt")) x.shipAt = BlockPos.of(e.getLong("shipAt"));
                d.away.put(e.getUUID("u"), x);
            } catch (Exception ex) { IndComplex.LOG.error("moontrip: one traveller entry could not be read; kept", ex); d.bad.add(raw.copy()); }
        }
        return d;
    }
}
