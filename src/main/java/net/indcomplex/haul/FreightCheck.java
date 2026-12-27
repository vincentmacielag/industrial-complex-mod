/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.haul;

import com.mojang.authlib.GameProfile;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.naval.CargoFreighter;
import net.indcomplex.naval.FreightJobs;
import net.indcomplex.naval.Naval;
import net.indcomplex.naval.NavalData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The harbor freight cancel: accept, cancel, repeat must give no free goods. Uses a stand-in player and a freighter
 * high above the world spawn, and removes both, the job, the money record and the port record again.
 */
public final class FreightCheck {
    private FreightCheck() {}

    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-0000000035a3");

    private static final class Bot extends FakePlayer {
        Bot(ServerLevel lv) { super(lv, new GameProfile(ID, "FreightBot")); }
        @Override public void sendSystemMessage(Component c) { IndComplex.LOG.info("[freightbot<-] {}", c.getString()); }
        @Override public void displayClientMessage(Component c, boolean bar) { IndComplex.LOG.info("[freightbot<-] {}", c.getString()); }
    }

    /** then runs afterwards, also when a point failed */
    public static void run(Checks.Report r, Runnable then) {
        MinecraftServer s = r.server;
        ServerLevel lv = s.overworld();
        BlockPos spawn = lv.getSharedSpawnPos();
        BlockPos kiosk = new BlockPos(spawn.getX(), 250, spawn.getZ());
        List<int[]> forced = new ArrayList<>();
        for (int cx = (kiosk.getX() >> 4) - 1; cx <= (kiosk.getX() >> 4) + 1; cx++)
            for (int cz = (kiosk.getZ() >> 4) - 1; cz <= (kiosk.getZ() >> 4) + 1; cz++)
                if (lv.setChunkForced(cx, cz, true)) forced.add(new int[]{cx, cz});
        r.after(60, () -> {
            try { steps(r, lv, kiosk); }
            finally {
                NavalData.get(lv).jobs.remove(ID);
                NavalData.get(lv).setDirty();
                EconData e = EconData.get(s);
                e.bal.remove(ID); e.hist.remove(ID); e.inbox.remove(ID); e.names.remove(ID); e.rep.remove(ID); e.known.remove(ID); e.setDirty();
                for (int[] c : forced) lv.setChunkForced(c[0], c[1], false);
            }
            then.run();
        });
    }

    private static void steps(Checks.Report r, ServerLevel lv, BlockPos kiosk) {
        Bot bot = new Bot(lv);
        bot.setPos(kiosk.getX(), kiosk.getY(), kiosk.getZ());
        NavalData data = NavalData.get(lv);
        data.jobs.remove(ID);
        if (!r.check("no other freighter in the way of the freight check", FreightJobs.nearestFreighter(lv, kiosk) == null)) return;
        boolean newPort = data.nearest(kiosk, 90) == null;
        NavalData.Port home = data.ensurePort(kiosk);
        CargoFreighter ship = Naval.CARGO_FREIGHTER.get().create(lv);
        ship.setPos(kiosk.getX() + 8, kiosk.getY(), kiosk.getZ());
        lv.addFreshEntity(ship);
        try {
            if (!r.check("the test freighter is alongside", FreightJobs.nearestFreighter(lv, kiosk) == ship)) return;
            Item item = Items.COAL;
            String id = BuiltInRegistries.ITEM.getKey(item).toString();
            long day = Bank.day(lv.getServer()), part = FreightJobs.marketCost(id, 100, day), whole = FreightJobs.marketCost(id, 256, day);
            r.check("missing coal costs more than its list price", part > 100 && whole > 256, part);
            FreightJobs.Offer o = new FreightJobs.Offer(item, 256, kiosk.offset(600, 0, 0), "Check Point", 1500, 600);
            boolean clean = true;
            for (int i = 0; i < 3; i++) {
                FreightJobs.accept(bot, lv, kiosk, data, home, o);
                clean &= data.jobs.containsKey(ID) && ship.hold.countItem(item) == 256;
                clean &= FreightJobs.cancel(bot, lv, kiosk, data) && !data.jobs.containsKey(ID) && ship.hold.countItem(item) == 0;
            }
            r.check("accept, cancel, repeat leaves no cargo behind and costs nothing", clean && money(lv) == 0, ship.hold.countItem(item));

            FreightJobs.accept(bot, lv, kiosk, data, home, o);
            ship.hold.removeItem(item, 100);
            FreightJobs.Cancel q = FreightJobs.cancelQuote(bot, lv, kiosk, data.jobs.get(ID));
            r.check("the price of missing cargo is shown first", q.ship() && q.back() == 156 && q.missing() == 100 && q.cost() == part, q);
            r.check("no money, no cancel, nothing taken", !FreightJobs.cancel(bot, lv, kiosk, data) && data.jobs.containsKey(ID) && ship.hold.countItem(item) == 156);
            Bank.pay(lv.getServer(), ID, 100_000, "freight check");
            long before = money(lv);
            r.check("missing cargo is paid once, the rest goes back", FreightJobs.cancel(bot, lv, kiosk, data) && money(lv) == before - part && ship.hold.countItem(item) == 0);
            r.check("a second cancel does nothing", !FreightJobs.cancel(bot, lv, kiosk, data) && money(lv) == before - part);

            otherShip(r, lv, kiosk, data, home, o, bot, ship, whole);
            strangersShip(r, lv, kiosk, data, home, bot, ship);

            FreightJobs.accept(bot, lv, kiosk, data, home, o);
            ship.discard();
            before = money(lv);
            q = FreightJobs.cancelQuote(bot, lv, kiosk, data.jobs.get(ID));
            r.check("a lost ship: the whole load is priced", !q.ship() && q.cost() == whole, q);
            r.check("a lost ship: paying ends the job", FreightJobs.cancel(bot, lv, kiosk, data) && !data.jobs.containsKey(ID) && money(lv) == before - whole);
        } finally {
            if (!ship.isRemoved()) ship.discard();
            if (newPort) { data.ports.remove(home.pos.asLong()); data.setDirty(); }
        }
    }

    /** a second freighter with the same goods, nearer to the kiosk than the loaded one */
    private static void otherShip(Checks.Report r, ServerLevel lv, BlockPos kiosk, NavalData data, NavalData.Port home, FreightJobs.Offer o,
                                  Bot bot, CargoFreighter ship, long whole) {
        Item item = o.item();
        FreightJobs.accept(bot, lv, kiosk, data, home, o);
        CargoFreighter other = Naval.CARGO_FREIGHTER.get().create(lv);
        other.setPos(kiosk.getX() + 3, kiosk.getY(), kiosk.getZ());
        lv.addFreshEntity(other);
        try {
            FreightJobs.Cancel q = FreightJobs.cancelQuote(bot, lv, kiosk, data.jobs.get(ID));
            r.check("an empty nearer freighter does not hide the loaded one", q.ship() && q.back() == 256 && q.cost() == 0, q);
            other.hold.addItem(new net.minecraft.world.item.ItemStack(item, 64));
            r.check("the ship a job was loaded on survives saving",
                    ship.getUUID().equals(NavalData.load(data.save(new net.minecraft.nbt.CompoundTag(), lv.registryAccess()), lv.registryAccess()).jobs.get(ID).ship));
            r.check("cancel takes only from the loaded freighter", FreightJobs.cancel(bot, lv, kiosk, data)
                    && ship.hold.countItem(item) == 0 && other.hold.countItem(item) == 64);
            FreightJobs.accept(bot, lv, kiosk, data, home, o);   // goes onto the nearer one
            NavalData.ActiveJob j = data.jobs.get(ID);
            r.check("the job remembers its ship", other.getUUID().equals(j.ship));
            j.ship = ship.getUUID();
            ship.setPos(kiosk.getX() + 500, kiosk.getY(), kiosk.getZ());
            q = FreightJobs.cancelQuote(bot, lv, kiosk, j);
            r.check("another ship's cargo does not count for a job", !q.ship() && q.back() == 0 && q.cost() == whole, q);
            j.ship = null;
            q = FreightJobs.cancelQuote(bot, lv, kiosk, j);
            r.check("an older job takes its cargo from the freighter at the pier", q.ship() && q.back() == 256 && q.cost() == 0, q);
        } finally {
            data.jobs.remove(ID);
            data.setDirty();
            ship.hold.clearContent();
            ship.setPos(kiosk.getX() + 8, kiosk.getY(), kiosk.getZ());
            other.discard();
        }
    }

    /** a freighter that belongs to somebody else lies nearer to the kiosk, full of the same goods */
    private static void strangersShip(Checks.Report r, ServerLevel lv, BlockPos kiosk, NavalData data, NavalData.Port home, Bot bot, CargoFreighter ship) {
        Item item = Items.COAL;
        FreightJobs.Offer o = new FreightJobs.Offer(item, 256, kiosk, "Check Point", 1500, 600);   // delivered right here
        CargoFreighter other = Naval.CARGO_FREIGHTER.get().create(lv);
        other.setOwner(UUID.nameUUIDFromBytes("freight-check-stranger".getBytes()), "");
        other.setPos(kiosk.getX() + 3, kiosk.getY(), kiosk.getZ());
        for (int i = 0; i < 4; i++) other.hold.addItem(new net.minecraft.world.item.ItemStack(item, 64));   // one slot takes 64
        lv.addFreshEntity(other);
        try {
            FreightJobs.accept(bot, lv, kiosk, data, home, o);
            NavalData.ActiveJob j = data.jobs.get(ID);
            if (!r.check("stranger's freighter: the load goes past her onto the player's ship", j != null && ship.getUUID().equals(j.ship) && ship.hold.countItem(item) == 256 && other.hold.countItem(item) == 256)) return;
            ship.hold.clearContent();
            FreightJobs.deliver(bot, lv, kiosk, data);
            r.check("stranger's freighter: her cargo is not delivered for him", data.jobs.containsKey(ID) && other.hold.countItem(item) == 256);
            j.ship = null;
            FreightJobs.Cancel q = FreightJobs.cancelQuote(bot, lv, kiosk, j);
            r.check("stranger's freighter: an older job takes nothing from her", q.back() == 0 && q.missing() == 256, q);
            ship.setPos(kiosk.getX() + 500, kiosk.getY(), kiosk.getZ());
            FreightJobs.deliver(bot, lv, kiosk, data);
            boolean kept = data.jobs.remove(ID) != null;
            FreightJobs.accept(bot, lv, kiosk, data, home, o);
            r.check("stranger's freighter: alone at the pier she is no ship for him", kept && !data.jobs.containsKey(ID) && other.hold.countItem(item) == 256);
            ship.setPos(kiosk.getX() + 8, kiosk.getY(), kiosk.getZ());
            FreightJobs.accept(bot, lv, kiosk, data, home, o);
            long before = money(lv);
            FreightJobs.deliver(bot, lv, kiosk, data);
            r.check("his own load next to her is delivered and paid", !data.jobs.containsKey(ID) && ship.hold.countItem(item) == 0 && other.hold.countItem(item) == 256 && money(lv) > before, money(lv) - before);
        } finally {
            data.jobs.remove(ID);
            data.setDirty();
            ship.hold.clearContent();
            ship.setPos(kiosk.getX() + 8, kiosk.getY(), kiosk.getZ());
            other.discard();
        }
    }

    private static long money(ServerLevel lv) { return EconData.get(lv.getServer()).balance(ID); }
}
