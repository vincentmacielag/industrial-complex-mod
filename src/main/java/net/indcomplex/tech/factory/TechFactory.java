/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.tech.factory;

import net.indcomplex.construct.Halls;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.datacenter.Hosting;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.property.Claim;
import net.indcomplex.tech.Tech;
import net.indcomplex.tech.TechNumbers;
import net.indcomplex.tech.products.TechProducts;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;

public final class TechFactory {
    private TechFactory() {}

    private static BlockBehaviour.Properties metal() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2.0f, 6.0f).sound(SoundType.METAL).noOcclusion();
    }
    /** Coolant distribution unit: liquid cooling for a data center, see {@link #extraKw}. The chiller is data's chiller_plant. */
    public static final DeferredBlock<Block> COOLANT_UNIT = Reg.BLOCKS.register("coolant_unit", () -> new CoolingBlock(metal()));
    /** What a data center room cooler moves by itself (datacenter.Hosting.COOLER_KW; the self-check compares them). */
    static final double ROOM_COOLER_KW = 10;

    public static void init(IEventBus modBus) {
        Reg.item("coolant_unit", p -> new BlockItem(COOLANT_UNIT.get(), p), new Item.Properties(), Reg.Tab.MACHINES);
        Shops.price("indcomplex:computer_line", MachineType.COMPUTER_LINE.price, Prices.MACHINE);
        Shops.price("indcomplex:burn_in_rack", MachineType.BURN_IN_RACK.price, Prices.MACHINE);
    }

    public static ProductionMachineBlockEntity.Status held(MachineType t, String job) { return held(Tech.on(), t, job); }

    static ProductionMachineBlockEntity.Status held(boolean on, MachineType t, String job) {
        if (on) return null;
        boolean ours = t.kind == MachineType.Kind.PCLINE || t.kind == MachineType.Kind.BURNIN
                || TechProducts.ITEMS.containsKey(job) || job.equals("coolant_unit");
        return ours ? ProductionMachineBlockEntity.Status.SWITCHED_OFF : null;
    }

    /**
     * Cooling in kW that liquid cooling adds to a property with {@code coolers} room coolers (called by the data center's
     * hosting, which keeps its own server cap). 0 = runs as before. Never loads a chunk.
     */
    public static double extraKw(ServerLevel level, Claim claim, int coolers) {
        if (!Tech.on() || claim == null) return 0;
        return extra(count(level.getServer().overworld(), claim), coolers);
    }

    /** Coolant units on this property. A recorded one whose loaded block is gone is forgotten. */
    static int count(ServerLevel overworld, Claim claim) {
        int n = 0;
        CoolingData data = CoolingData.get(overworld.getServer());
        if (data.units.isEmpty()) return n;
        PropertyData land = PropertyData.get(overworld);
        for (var it = data.units.iterator(); it.hasNext(); ) {
            BlockPos pos = BlockPos.of(it.next());
            if (land.claimAt(pos.getX(), pos.getZ()) != claim) continue;
            var chunk = overworld.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk != null && !chunk.getBlockState(pos).is(COOLANT_UNIT.get())) {
                it.remove();
                data.setDirty();
                continue;
            }
            n++;
        }
        return n;
    }

    /** A coolant unit lets up to CDU_SERVES room coolers move CDU_COOLER_KW each. Chiller units count as before, on their own. */
    static double extra(int units, int coolers) {
        return Math.min(coolers, units * TechNumbers.CDU_SERVES) * (TechNumbers.CDU_COOLER_KW - ROOM_COOLER_KW);
    }

    /** Self-check "factory" (part of /indc check tech): leaves nothing behind. */
    public static void check(Checks.Report r, Runnable done) {
        for (MachineType t : new MachineType[]{MachineType.COMPUTER_LINE, MachineType.BURN_IN_RACK}) {
            r.check(t.id + " is priced", Prices.priced("indcomplex:" + t.id));
            var jobs = Jobs.forMachine(t);
            r.check(t.id + " has jobs", jobs != null && !jobs.isEmpty());
            r.check(t.id + " stops with the lane off", held(false, t, "") == ProductionMachineBlockEntity.Status.SWITCHED_OFF && held(true, t, "") == null);
        }
        r.check("with the lane off, tech parts wait on the older machines too",
                held(false, MachineType.SMT_LINE, "boxed_cpu") == ProductionMachineBlockEntity.Status.SWITCHED_OFF
                        && held(false, MachineType.SMT_LINE, "coolant_unit") == ProductionMachineBlockEntity.Status.SWITCHED_OFF);
        r.check("with the lane off, other jobs on older machines run", held(false, MachineType.SMT_LINE, "motherboard") == null);
        r.check("cooling parts are priced", Prices.priced("indcomplex:coolant_unit"));

        r.check("no coolant unit adds nothing", extra(0, 8) == 0);
        r.check("one coolant unit serves at most its coolers",
                extra(1, 20) == TechNumbers.CDU_SERVES * (TechNumbers.CDU_COOLER_KW - ROOM_COOLER_KW), extra(1, 20));
        r.check("a room cooler still moves what hosting thinks", Hosting.work(99, 0, 0, 1, 0, true, 99, 0).cooled == (int) ROOM_COOLER_KW);
        var plain = Hosting.work(Hosting.MAX_SERVERS * 2, 0, 0, 2, 0, true, Hosting.MAX_SERVERS, Hosting.MAX_AI);
        var liquid = Hosting.work(Hosting.MAX_SERVERS * 2, 0, 0, 2, 0, true, Hosting.MAX_SERVERS, Hosting.MAX_AI, extra(2, 2));
        r.check("liquid cooling cools more servers", liquid.cooled > plain.cooled, plain.cooled + " and " + liquid.cooled);
        r.check("liquid cooling never passes the server cap", liquid.cooled <= Hosting.MAX_SERVERS, liquid.cooled);

        ServerLevel lv = r.server.overworld();
        BlockPos pos = lv.getSharedSpawnPos().atY(300);
        lv.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
        if (r.check("cooling test space above spawn is empty", lv.getBlockState(pos).isAir())) {
            CoolingData data = CoolingData.get(r.server);
            try {
                lv.setBlock(pos, COOLANT_UNIT.get().defaultBlockState(), 3);
                r.check("a placed coolant unit is recorded", data.units.contains(pos.asLong()));
            } finally {
                lv.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            }
            r.check("a removed cooling block is forgotten", !data.units.contains(pos.asLong()));
        }

        Halls.checkOne(r, lv, "computer_factory");
        done.run();
    }
}
