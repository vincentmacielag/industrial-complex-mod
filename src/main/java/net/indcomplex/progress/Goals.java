/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.progress;

import net.indcomplex.business.BizData;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.licensing.LicData;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.*;
import java.util.function.Predicate;

/** Goals: granted once, kept for good. Each one has a free trophy. */
public final class Goals {
    private Goals() {}

    public static final String[] TIERS = {"Bronze", "Silver", "Gold", "Platinum"};

    record Facts(long parts, long prints, long orders, long cash, long level, boolean madeA, boolean property, boolean licence, boolean company, boolean regular, boolean deal, boolean orbit, boolean certified) {}
    record Goal(String id, String name, int tier, String hint, Predicate<Facts> met) {}

    static final List<Goal> ALL = List.of(
            new Goal("first_part", "First part", 0, "Make one part on a machine", f -> f.parts() >= 1),
            new Goal("first_print", "First desktop job", 0, "Finish a job on a desktop CNC", f -> f.prints() >= 1),
            new Goal("first_contract", "First order", 0, "Deliver one order", f -> f.orders() >= 1),
            new Goal("property", "A place of your own", 0, "Own a lot or a land claim", Facts::property),
            new Goal("cash_10k", "$10k in the bank", 0, "Have $10,000", f -> f.cash() >= 10_000),
            new Goal("parts_100", "100 parts", 1, "Make 100 parts", f -> f.parts() >= 100),
            new Goal("orders_10", "10 orders", 1, "Deliver 10 orders", f -> f.orders() >= 10),
            new Goal("cash_100k", "$100k in the bank", 1, "Have $100,000", f -> f.cash() >= 100_000),
            new Goal("grade_a", "A grade", 1, "Make an A grade part", Facts::madeA),
            new Goal("licence", "Licensed", 1, "Buy a licence", Facts::licence),
            new Goal("company", "In business", 1, "Join or found a company", Facts::company),
            new Goal("workshop", "Workshop", 1, "Reach company level 2", f -> f.level() >= 2),
            new Goal("regular", "Regular supplier", 1, "Become a Regular with a customer", Facts::regular),
            new Goal("quality_order", "Certified", 1, "Deliver a certified order", Facts::certified),
            new Goal("parts_1000", "1,000 parts", 2, "Make 1,000 parts", f -> f.parts() >= 1000),
            new Goal("orders_50", "50 orders", 2, "Deliver 50 orders", f -> f.orders() >= 50),
            new Goal("cash_1m", "A million", 2, "Have $1,000,000", f -> f.cash() >= 1_000_000),
            new Goal("factory", "Factory", 2, "Reach company level 3", f -> f.level() >= 3),
            new Goal("aerospace_maker", "Aerospace Maker", 2, "Reach company level 4", f -> f.level() >= 4),
            new Goal("standing_deal", "Deal kept", 2, "Finish a standing deal with a regular customer", Facts::deal),
            new Goal("first_orbit", "To orbit", 3, "Deliver an order by rocket to orbit", Facts::orbit),
            new Goal("space_company", "Space Company", 3, "Reach company level 5", f -> f.level() >= 5),
            new Goal("orders_200", "200 orders", 3, "Deliver 200 orders", f -> f.orders() >= 200),
            new Goal("cash_10m", "Ten million", 3, "Have $10,000,000", f -> f.cash() >= 10_000_000));

    static Goal get(String id) { for (Goal g : ALL) if (g.id().equals(id)) return g; return null; }

    static void refresh(MinecraftServer s, UUID u, Set<UUID> who, Levels.Shop sh, boolean silent) {
        ProgressData d = ProgressData.get(s);
        CompoundTag got = ProgressData.sub(d.player(u), "goals");
        boolean madeA = false, deal = false, orbit = false, certified = false;
        for (UUID m : who) {
            CompoundTag p = d.player(m);
            madeA |= p.getBoolean("madeA");
            deal |= p.getBoolean("dealDone");
            orbit |= p.getBoolean("orbit");
            certified |= p.getBoolean("certified");
        }
        Facts f = new Facts(d.best(who, "parts"), d.best(who, "prints"), d.best(who, "orders"), EconData.get(s).balance(u), Math.max(1, d.best(who, "level")),
                madeA, sh.property(), !LicData.get(s).of(u).isEmpty(), !BizData.get(s).of(u).isEmpty(), Regulars.hasRegular(s, who), deal, orbit, certified);
        for (Goal g : ALL) {
            if (got.contains(g.id()) || !g.met().test(f)) continue;
            got.putLong(g.id(), Bank.day(s));
            d.setDirty();
            if (silent) continue;
            Progress.tell(s, u, "Goal done: " + g.name() + ". Claim the trophy in the Progress app.");
            ServerPlayer p = s.getPlayerList().getPlayer(u);
            if (g.tier() == 3 && p != null) s.getPlayerList().broadcastSystemMessage(Component.literal("[Progress] " + p.getGameProfile().getName() + " reached: " + g.name() + "."), false);
        }
    }

    static String trophyName(String goal, String player) { return goal + " - " + player; }

    static boolean claimed(MinecraftServer s, UUID u, String id) { return ProgressData.get(s).player(u).getCompound("claimed").contains(id); }

    /** null = given. One trophy per goal and player. */
    static String claim(ServerPlayer p, String id) {
        Goal g = get(id);
        ProgressData d = ProgressData.get(p.server);
        if (g == null || !ProgressData.sub(d.player(p.getUUID()), "goals").contains(id)) return "You have not done that goal yet.";
        if (claimed(p.server, p.getUUID(), id)) return "You already claimed that trophy.";
        ItemStack st = new ItemStack(Trophies.item(g.tier()));
        st.set(DataComponents.CUSTOM_NAME, Component.literal(trophyName(g.name(), p.getGameProfile().getName())));
        if (!p.getInventory().add(st)) return "Your inventory is full.";
        ProgressData.sub(d.player(p.getUUID()), "claimed").putBoolean(id, true);
        d.setDirty();
        return null;
    }
}
