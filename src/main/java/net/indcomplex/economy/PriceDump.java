/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.economy;

import net.indcomplex.IndComplex;
import net.minecraft.commands.Commands;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@EventBusSubscriber(modid = IndComplex.MODID)
public final class PriceDump {
    private PriceDump() {}

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2))
                .then(Commands.literal("prices").then(Commands.literal("dump").executes(c -> {
                    List<String> lines = new ArrayList<>();
                    for (String id : Prices.allIds()) lines.add(id + " " + Prices.base(id));
                    Collections.sort(lines);
                    try {
                        Path f = c.getSource().getServer().getServerDirectory().resolve("price_dump.txt");
                        Files.write(f, lines);
                        IndComplex.LOG.info("price dump: {} items written to {}", lines.size(), f.toAbsolutePath());
                    } catch (Exception x) {
                        IndComplex.LOG.error("price dump failed", x);
                        return 0;
                    }
                    return lines.size();
                }))));
    }
}
