/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.arsenal;

import net.indcomplex.core.Reg;
import net.indcomplex.defense.DefItems;
import net.indcomplex.defense.GunType;
import net.indcomplex.defense.Gunplay;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Parts;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Arsenal module: the whole gun mod layer. Guns themselves are the defense module's GunItem/GunType (extended to 11 guns);
 * this package adds attachments, camo, the Gunsmith Bench, the gun rack, ammo, networking and dev commands.
 */
public final class Arsenal {
    private Arsenal() {}

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Attach>> ATTACH =
            Reg.COMPONENTS.registerComponentType("attach", b -> b.persistent(Attach.CODEC).networkSynchronized(Attach.STREAM));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<GunRackBlockEntity>> RACK_BE =
            Reg.BLOCK_ENTITIES.register("gun_rack", () -> BlockEntityType.Builder.of(GunRackBlockEntity::new, ArsItems.RACK.get()).build(null));

    public static void init(IEventBus modBus) {
        ArsItems.AMMO.size();    // class load = registration
        registerJobs();
        modBus.addListener(ArsNet::register);
        NeoForge.EVENT_BUS.addListener(ArsCommands::register);
        NeoForge.EVENT_BUS.register(Arsenal.class);
    }

    // ---- scripted bursts (used by /ars burst and the autotest) ----
    static final Map<UUID, int[]> BURSTS = new HashMap<>();

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post e) {
        if (BURSTS.isEmpty()) return;
        var it = BURSTS.entrySet().iterator();
        while (it.hasNext()) {
            var en = it.next();
            ServerPlayer p = e.getServer().getPlayerList().getPlayer(en.getKey());
            int[] b = en.getValue();
            if (p == null || b[0] <= 0) { it.remove(); continue; }
            b[0]--;
            var st = p.getMainHandItem();
            if (st.getItem() instanceof net.indcomplex.defense.GunItem) Gunplay.fire(p, st, b[1] == 1);
            else if (st.getItem() instanceof net.indcomplex.defense.RpgLauncherItem r) r.fire(p, st);
        }
    }

    // ---- assembly bay jobs ----
    private static Job.Input part(String id, int n) { return new Job.Input(() -> net.minecraft.world.item.crafting.Ingredient.of(Parts.get(id).get()), n); }
    private static Job.Input mine(String id, int n) { return new Job.Input(() -> net.minecraft.world.item.crafting.Ingredient.of(ArsItems.ATTACH.containsKey(id) ? ArsItems.ATTACH.get(id).get() : ArsItems.AMMO.get(id).get()), n); }
    private static Job.Input van(Supplier<net.minecraft.world.level.ItemLike> s, int n) { return Job.in(s, n); }
    private static void job(String id, Supplier<? extends Item> out, int outCount, float seconds, boolean graded, Job.Input... in) {
        Jobs.register(new Job(id, out, outCount, MachineType.Kind.ASSEMBLY, 1, List.of(in), Math.round(seconds * 20), null, graded));
    }
    private static Supplier<Item> gun(GunType g) { return () -> DefItems.GUNS.get(g).get(); }
    private static Supplier<Item> att(String id) { return () -> ArsItems.ATTACH.get(id).get(); }

    static void registerJobs() {
        job("heavy_revolver", gun(GunType.REVOLVER), 1, 12, false, part("pistol_barrel", 1), part("receiver", 1), part("trigger_group", 1), part("spring_kit", 1), part("gear", 1));
        job("smg", gun(GunType.SMG), 1, 10, false, part("pistol_barrel", 1), part("receiver", 1), part("trigger_group", 1), part("bracket", 1), part("spring_kit", 1));
        job("assault_rifle", gun(GunType.ASSAULT), 1, 14, false, part("rifle_barrel", 1), part("receiver", 1), part("trigger_group", 1), part("bracket", 1), part("spring_kit", 1), part("gear", 1));
        job("marksman_rifle", gun(GunType.DMR), 1, 16, true, part("rifle_barrel", 1), part("receiver", 1), part("trigger_group", 1), part("bracket", 1), part("spring_kit", 1), part("gear", 2));
        job("bolt_sniper", gun(GunType.SNIPER), 1, 20, true, part("rifle_barrel", 1), part("receiver", 1), part("trigger_group", 1), part("bracket", 2), part("spring_kit", 1), part("gear", 2), part("shaft", 1));
        job("light_machine_gun", gun(GunType.LMG), 1, 20, false, part("rifle_barrel", 1), part("receiver", 2), part("trigger_group", 1), part("bracket", 2), part("spring_kit", 2), part("gear", 2));
        job("magnum_ammo", () -> ArsItems.AMMO.get("magnum_ammo").get(), 10, 7, false, part("cartridge_case", 2), van(() -> Items.GUNPOWDER, 2), van(() -> Items.COPPER_INGOT, 1));
        job("sniper_ammo", () -> ArsItems.AMMO.get("sniper_ammo").get(), 6, 8, false, part("cartridge_case", 2), van(() -> Items.GUNPOWDER, 3), van(() -> Items.IRON_NUGGET, 4));
        job("red_dot_sight", att("red_dot_sight"), 1, 8, false, part("body_panel", 1), part("circuit_board", 1), van(() -> Items.GLASS_PANE, 1));
        job("holo_sight", att("holo_sight"), 1, 10, false, part("body_panel", 1), part("circuit_board", 1), part("battery_pack", 1), van(() -> Items.GLASS_PANE, 2));
        job("scope_4x", att("scope_4x"), 1, 12, false, part("bushing", 2), part("bracket", 1), van(() -> Items.GLASS_PANE, 2), van(() -> Items.IRON_INGOT, 2));
        job("scope_8x", att("scope_8x"), 1, 16, true, part("bushing", 2), part("bracket", 2), part("gear", 1), van(() -> Items.GLASS_PANE, 3), van(() -> Items.IRON_INGOT, 3));
        job("suppressor", att("suppressor"), 1, 10, false, part("motor_casing", 1), part("bushing", 1), van(() -> Items.IRON_NUGGET, 6));
        job("compensator", att("compensator"), 1, 8, false, part("bushing", 1), part("nozzle", 1));
        job("vertical_grip", att("vertical_grip"), 1, 6, false, part("bracket", 1), van(() -> Items.LEATHER, 1));
        job("laser_module", att("laser_module"), 1, 8, false, part("bracket", 1), part("circuit_board", 1), van(() -> Items.REDSTONE, 2));
        job("extended_mag", att("extended_mag"), 1, 8, false, part("body_panel", 1), part("spring_kit", 1));
    }
}
