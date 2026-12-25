/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Companies;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class OilPlant {
    private OilPlant() {}

    public static final String SHOP = "cardell_process";

    private static BlockBehaviour.Properties hidden() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1f, 3_600_000f).sound(SoundType.METAL).noOcclusion()
                .noLootTable().pushReaction(PushReaction.BLOCK).isViewBlocking((s, l, p) -> false).isSuffocating((s, l, p) -> false);
    }

    private static BlockBehaviour.Properties plantLine() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1f, 3_600_000f).sound(SoundType.METAL).noOcclusion()
                .noLootTable().pushReaction(PushReaction.BLOCK);
    }

    /** The builders put these on the pad (one lamp post per spot, one intake). Not breakable, no recipe. */
    public static final DeferredBlock<OilPlantBlocks.Lamp> LAMP = Reg.BLOCKS.register("oil_spot_lamp",
            () -> new OilPlantBlocks.Lamp(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1f, 3_600_000f).sound(SoundType.METAL)
                    .noOcclusion().noLootTable().pushReaction(PushReaction.BLOCK).lightLevel(s -> s.getValue(OilPlantBlocks.Lamp.LAMP) == 0 ? 0 : 9)));
    public static final DeferredBlock<OilPlantBlocks.Intake> INTAKE = Reg.BLOCKS.register("oil_crude_intake",
            () -> new OilPlantBlocks.Intake(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1f, 3_600_000f).sound(SoundType.METAL)
                    .noOcclusion().noLootTable().pushReaction(PushReaction.BLOCK)));
    public static final DeferredBlock<OilPlantBlocks.Pipe> PIPE = Reg.BLOCKS.register("oil_pipe", () -> new OilPlantBlocks.Pipe(plantLine()));
    public static final DeferredBlock<OilPlantBlocks.Joint> JOINT = Reg.BLOCKS.register("oil_pipe_joint", () -> new OilPlantBlocks.Joint(plantLine()));
    public static final DeferredBlock<OilPlantBlocks.Core> CORE = Reg.BLOCKS.register("oil_unit_core", () -> new OilPlantBlocks.Core(hidden()));
    public static final DeferredBlock<OilPlantBlocks.Part> PART = Reg.BLOCKS.register("oil_unit_part", () -> new OilPlantBlocks.Part(hidden()));
    public static final DeferredBlock<OilPlantBlocks.DepotDrum> DRUM = Reg.BLOCKS.register("oil_depot_drum",
            () -> new OilPlantBlocks.DepotDrum(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1f, 3_600_000f).sound(SoundType.METAL)
                    .noOcclusion().noLootTable().pushReaction(PushReaction.BLOCK)));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<OilPlantBlocks.CoreBE>> CORE_BE = Reg.BLOCK_ENTITIES.register("oil_unit_core",
            () -> BlockEntityType.Builder.of(OilPlantBlocks.CoreBE::new, CORE.get()).build(null));

    public static final Map<UnitKind, DeferredItem<Item>> ITEMS = new java.util.EnumMap<>(UnitKind.class);
    static {
        for (UnitKind k : UnitKind.values())
            if (k.item != null) ITEMS.put(k, Reg.item(k.item, p -> new UnitItem(k, p), new Item.Properties().stacksTo(1), Reg.Tab.MACHINES));
    }

    /** A unit in the hand: use it on the floor of its marked spot. */
    public static final class UnitItem extends Item {
        public final UnitKind kind;
        UnitItem(UnitKind kind, Properties p) { super(p); this.kind = kind; }

        @Override public InteractionResult useOn(UseOnContext c) {
            if (c.getPlayer() instanceof ServerPlayer sp) {
                String why = OilUnits.place(sp, kind, c.getClickedPos());
                if (why == null) c.getItemInHand().shrink(1);
                say(sp, why == null ? "The " + kind.title + " stands on its spot." : why);
            }
            return InteractionResult.sidedSuccess(c.getLevel().isClientSide);
        }

        @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> t, TooltipFlag f) {
            t.add(Component.literal(kind.in == null ? "Fills barrels from the tanks, " + kind.perHour + " an hour"
                    : OilStaff.name(kind.in) + " -> " + OilStaff.name(kind.out) + ", " + kind.perHour + " barrels an hour").withStyle(ChatFormatting.GRAY));
            t.add(Component.literal("Use it on a " + OilUnits.colour(kind) + " spot of an oil plot").withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    static void say(Player p, String msg) { p.displayClientMessage(Component.literal(msg), false); }

    @SubscribeEvent
    static void payloads(RegisterPayloadHandlersEvent e) { OilPlantNet.register(e); }

    /** Shop: the five units, list price, no recipe, nobody buys them new. Called once from Oil.init. */
    public static void init() {
        Companies.register(SHOP, "Cardell Process Works", Companies.Kind.SUPPLIER, "salesperson", "refinery units for oil plots");
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (UnitKind k : UnitKind.values()) {
            if (k.item == null) continue;
            ids.add("indcomplex:" + k.item);
            Shops.price("indcomplex:" + k.item, k.price, Shops.GEAR);
        }
        Shops.SELLERS.put(SHOP, (id, day) -> ids.contains(id) ? 1.0 : 0);
    }

    // ------------------------------------------------------------------ the world

    /** The floor height of the pad: two below any spot lamp the builders put up. NONE while no lamp is loaded or built. */
    static int findFloor(ServerLevel lv, OilPlots.Plot plot) {
        for (OilPlots.Spot s : OilPlots.spots()) {
            if (s.kind() == UnitKind.TANK) continue;
            BlockPos at = plot.at(s.u() - 1, s.v() + s.d(), 0);
            if (!lv.hasChunkAt(at)) continue;
            for (int y = lv.getMaxBuildHeight() - 1; y > lv.getMinBuildHeight(); y--)
                if (lv.getBlockState(at.atY(y)).is(LAMP.get())) return y - 2;
        }
        return OilPlantData.NONE;
    }

    /** The anchor of a spot: its front left floor cell, one above the floor. */
    public static BlockPos anchor(OilPlots.Plot plot, OilPlots.Spot s, int floor) { return plot.at(s.u(), s.v() + s.d() - 1, floor + 1); }

    /** True when nothing solid of somebody stands where the unit's body goes. */
    static boolean room(ServerLevel lv, OilPlots.Plot plot, OilPlots.Spot s, int floor) { return inTheWay(lv, plot, s, floor) == null; }

    /** The first block of somebody's in the unit's body, or null. */
    static BlockPos inTheWay(ServerLevel lv, OilPlots.Plot plot, OilPlots.Spot s, int floor) {
        for (BlockPos p : cells(plot, s, floor)) {
            BlockState st = lv.getBlockState(p);
            if (!st.canBeReplaced() && !st.is(PART.get()) && !st.is(CORE.get())) return p;
        }
        return null;
    }

    /** Every cell the solid body of the unit or tank takes. */
    static List<BlockPos> cells(OilPlots.Plot plot, OilPlots.Spot s, int floor) {
        List<BlockPos> l = new ArrayList<>();
        for (int[] c : OilShapes.cells(s.kind())) l.add(plot.at(s.u() + c[0], s.v() + c[2], floor + 1 + c[1]));
        return l;
    }

    /** Makes the world at every spot of this site follow the record. Loaded chunks only; never replaces anybody's block. */
    public static void sync(ServerLevel lv, RefinerySite s) {
        OilPlots.Plot plot = OilPlots.plot(s.plot);
        if (plot == null || !s.facility) return;
        OilPlantData data = OilPlantData.get(lv.getServer());
        OilPlantData.Plant pl = data.plant(s.plot);
        if (pl.floor == OilPlantData.NONE) {
            pl.floor = findFloor(lv, plot);
            if (pl.floor == OilPlantData.NONE) return;
            data.setDirty();
        }
        drums(lv, plot, pl.floor, s.depot);
        boolean dark = !net.indcomplex.core.Lanes.on("oil") || !OilSiteModule.online(lv.getServer(), s);
        for (OilPlots.Spot spot : OilPlots.spots()) {
            BlockPos at = anchor(plot, spot, pl.floor);
            Product holds = spot.kind() == UnitKind.TANK ? s.tanks.get(Integer.parseInt(spot.id().substring(4)) - 1) : null;
            boolean want = spot.kind() == UnitKind.TANK ? holds != null : s.units.containsKey(spot.id());
            OilUnits.State state = OilUnits.State.of(pl.state.getOrDefault(spot.id(), 0));
            if (spot.kind() != UnitKind.TANK) {
                BlockPos lamp = plot.at(spot.u() - 1, spot.v() + spot.d(), pl.floor + 2);
                if (lv.isLoaded(lamp)) {
                    BlockState ls = lv.getBlockState(lamp);
                    int c = want && !dark ? state.lamp() : 0;
                    if (ls.is(LAMP.get()) && ls.getValue(OilPlantBlocks.Lamp.LAMP) != c) lv.setBlock(lamp, ls.setValue(OilPlantBlocks.Lamp.LAMP, c), 2);
                }
            }
            if (!lv.isLoaded(at) || !lv.isLoaded(plot.at(spot.u() + spot.w() - 1, spot.v(), pl.floor))) continue;
            boolean there = lv.getBlockState(at).is(CORE.get());
            if (!want) {
                if (there) clear(lv, plot, spot, pl.floor);
                continue;
            }
            if (!there) {
                if (!lv.getBlockState(at).canBeReplaced() && !lv.getBlockState(at).is(PART.get())) continue;
                lv.setBlock(at, CORE.get().defaultBlockState(), 2);
                for (BlockPos p : cells(plot, spot, pl.floor))
                    if (!p.equals(at) && lv.getBlockState(p).canBeReplaced()) lv.setBlock(p, PART.get().defaultBlockState(), 2);
            }
            if (lv.getBlockEntity(at) instanceof OilPlantBlocks.CoreBE be) {
                float level = holds == null ? 0 : fillOf(s, holds);
                be.show(s.plot, spot, plot.rot(), holds, level, state, dark ? -1 : lv.getGameTime(), s.look);
            }
        }
    }

    /** plan columns of the two drum blocks of the depot floor, and their rows */
    private static final int[] DRUM_U = {70, 71, 72, 79, 80, 81};
    private static final int DRUM_V0 = 163, DRUM_V1 = 182;

    /** One drum for every 16 barrels in the depot, in its product's colour, best paying first. Only into air; loaded chunks only. */
    static void drums(ServerLevel lv, OilPlots.Plot plot, int floor, int[] depot) {
        List<Integer> stacks = new ArrayList<>();
        for (int i = depot.length - 1; i >= 0; i--)
            for (int left = depot[i]; left > 0; left -= 16) stacks.add(i);
        int n = 0;
        for (int v = DRUM_V0; v <= DRUM_V1; v++)
            for (int u : DRUM_U) {
                int product = n < stacks.size() ? stacks.get(n) : -1;
                n++;
                BlockPos at = plot.at(u, v, floor + 1);
                if (!lv.isLoaded(at)) continue;
                BlockState was = lv.getBlockState(at);
                if (product < 0) {
                    if (was.is(DRUM.get())) lv.setBlock(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
                } else if (was.isAir() || was.is(DRUM.get())) {
                    BlockState want = DRUM.get().defaultBlockState().setValue(OilPlantBlocks.DepotDrum.PRODUCT, product);
                    if (was != want) lv.setBlock(at, want, 2);
                }
            }
    }

    /** How full the tanks of a product are, 0..1 (the buffer is counted with them). */
    static float fillOf(RefinerySite s, Product p) { return (float) (s.amount(p) / (double) Math.max(1, s.capacity(p))); }

    static void clear(ServerLevel lv, OilPlots.Plot plot, OilPlots.Spot spot, int floor) {
        for (BlockPos p : cells(plot, spot, floor))
            if (lv.getBlockState(p).is(PART.get())) lv.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        BlockPos at = anchor(plot, spot, floor);
        if (lv.getBlockState(at).is(CORE.get())) lv.setBlock(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
    }

    /** What a click on a unit, its body or its lamp does. */
    static void click(ServerPlayer p, BlockPos pos) {
        OilPlots.Plot plot = OilPlots.at(pos.getX(), pos.getZ());
        OilPlots.Spot spot = plot == null ? null : OilUnits.spotAt(plot, pos.getX(), pos.getZ());
        if (spot == null) return;
        RefinerySite s = OilSites.get(p.server).sites.get(plot.id());
        if (s == null) { say(p, "Nobody has bought this oil plot yet."); return; }
        if (!OilStaff.member(p, s)) { say(p, "That is not your refinery."); return; }
        if (spot.kind() == UnitKind.TANK) {
            Product holds = s.tanks.get(Integer.parseInt(spot.id().substring(4)) - 1);
            if (holds != null) say(p, "Storage Tank, " + OilStaff.name(holds) + ": " + s.amount(holds) / RefinerySite.MB + " of "
                    + s.capacity(holds) / RefinerySite.MB + " barrels in all tanks of this product.");
        } else if (p.isShiftKeyDown() && s.units.containsKey(spot.id())) {
            String why = OilUnits.remove(p, s, spot.id());
            say(p, why == null ? "You took the unit back." : why);
        } else if (s.units.containsKey(spot.id()) && OilUnits.State.of(OilPlantData.get(p.server).plant(s.plot).state.getOrDefault(spot.id(), 0)) != OilUnits.State.NO_OPERATOR
                && s.staff.contains(spot.kind() == UnitKind.FILLER ? Role.BARREL_FILLER : Role.REFINERY_OPERATOR)) {
            OilPlantServer.send(p, s.plot, "", true);
        } else {
            say(p, OilUnits.use(p, s, spot.id()));
        }
    }
}
