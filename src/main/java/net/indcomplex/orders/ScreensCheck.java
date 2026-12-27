/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.orders;

import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.automation.Automation;
import net.indcomplex.core.Checks;
import net.indcomplex.core.VersionGate;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public final class ScreensCheck {
    private ScreensCheck() {}

    public static void init() {
        Checks.add("share", ShareCheck::run);   // 043 share
        Checks.add("vinny_e2e", net.indcomplex.hq.my.VinnyE2eCheck::run);   // 043 end-to-end multi-facility proof
        Checks.add("screens", r -> {
            var s = r.server;
            var lv = s.overworld();
            RobotList d = new RobotList(), real = RobotList.get(s);   // the number logic runs on a list that is never saved
            UUID one = UUID.randomUUID(), two = UUID.randomUUID(), moved = UUID.randomUUID();
            int a = d.number(s, one, 0), b = d.number(s, two, 0);
            r.check("every robot gets its own number and keeps it", a > 0 && b == a + 1 && d.number(s, one, 0) == a && d.number(s, one, a) == a);
            r.check("a robot picked up and placed again keeps its number", d.number(s, moved, a) == a);
            RobotList again = RobotList.load(d.save(new CompoundTag(), s.registryAccess()), s.registryAccess());
            r.check("numbers survive a save and load", again.number(s, two, 0) == b && again.number(s, UUID.randomUUID(), 0) > b);
            UUID far = UUID.randomUUID();
            int f = d.number(s, far, 0);
            d.listFar(far);
            r.check("a copy of a listed robot that is far away gets another number", d.number(s, UUID.randomUUID(), f) != f && d.number(s, far, f) == f);
            int last = real.lastNumber();
            BlockPos at = lv.getSharedSpawnPos().above(3);
            AutomatonEntity bot = Automation.SHOP_ROBOT.get().create(lv), copy = Automation.SHOP_ROBOT.get().create(lv);
            bot.moveTo(at, 0, 0);
            lv.addFreshEntity(bot);
            int n = bot.number();
            r.check("a placed robot shows its number in its name (" + bot.label() + ")", n > 0 && bot.label().endsWith(" #" + n));
            CompoundTag saved = bot.saveWithoutId(new CompoundTag());
            copy.load(saved);
            copy.setUUID(UUID.randomUUID());
            copy.moveTo(at.east(2), 0, 0);
            lv.addFreshEntity(copy);
            r.check("a second robot made from the same save gets another number", copy.number() > 0 && copy.number() != n);
            bot.discard();
            copy.discard();
            real.unnumber(last, bot.getUUID(), copy.getUUID());

            r.check("a game with this version is let in", VersionGate.refusal(List.of(marker(VersionGate.version()))) == null);
            var old = VersionGate.refusal(List.of(marker("0.0.1"), ResourceLocation.fromNamespaceAndPath("indcomplex", "x")));
            r.check("another version is told both versions", old != null && old.getString().contains("version " + VersionGate.version()) && old.getString().contains("version 0.0.1"));
            var older = VersionGate.refusal(List.of(ResourceLocation.fromNamespaceAndPath("indcomplex", "x")));
            r.check("a mod file from before the marker is told it is older", older != null && older.getString().contains("older version"));
            r.check("the version message is hooked in before NeoForge's own", Arrays.stream(NetworkRegistry.class.getDeclaredMethods()).anyMatch(m -> m.getName().contains("sayTheVersion")));
            r.done();
        });
    }

    private static ResourceLocation marker(String v) { return ResourceLocation.fromNamespaceAndPath("indcomplex", "version/" + v); }
}
