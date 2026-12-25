/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.energy.parts;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.composites.Composites;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Prices;
import net.indcomplex.energy.PlantLink;
import net.indcomplex.energy.PlantLink.Plant;
import net.indcomplex.energy.PlantType;
import net.indcomplex.machine.*;
import net.indcomplex.material.Materials;
import net.indcomplex.material.Metal;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.*;
import java.util.function.Supplier;

public final class EnergyParts {
    private EnergyParts() {}
    public static final Map<String, DeferredItem<Item>> OWN = new LinkedHashMap<>();
    public static final Map<String, DeferredBlock<ShowpieceBlock>> DISPLAY_BLOCKS = new LinkedHashMap<>();
    public static final Map<String, DeferredItem<ShowpieceItem>> DISPLAY_ITEMS = new LinkedHashMap<>();
    public static DeferredBlock<ShowpieceFillerBlock> FILLER;
    public static DeferredHolder<BlockEntityType<?>, BlockEntityType<ShowpieceBE>> SHOW_BE;
    public static DeferredHolder<BlockEntityType<?>, BlockEntityType<ShowpieceFillerBE>> FILL_BE;
    static final List<Plant> TEST = new ArrayList<>();

    // ---- input references: "ingot:steel", "plate:titanium", "mc:copper_ingot", "part:gear", "bought:circuit_board", "item:prepreg_sheet", "e:<own item>"
    static Supplier<? extends ItemLike> ref(String r) {
        int c = r.indexOf(':'); String k = r.substring(0, c), v = r.substring(c + 1);
        return switch (k) {
            case "ingot" -> () -> Materials.INGOT.get(Metal.valueOf(v.toUpperCase())).get();
            case "plate" -> () -> Materials.PLATE.get(Metal.valueOf(v.toUpperCase())).get();
            case "mc" -> () -> BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(v));
            case "part", "bought" -> () -> { var d = Parts.get(v); return d != null ? d.get() : BuiltInRegistries.ITEM.get(net.indcomplex.core.Reg.id(v)); };
            case "item" -> () -> Composites.ITEMS.get(v).get();
            case "e" -> () -> OWN.get(v).get();
            default -> throw new IllegalArgumentException("input " + r);
        };
    }
    static MachineType.Kind kind(String n) { try { return MachineType.Kind.valueOf(n); } catch (IllegalArgumentException e) { return null; } }
    static Metal metalOf(String material) {
        String m = material.toLowerCase();
        for (Metal x : Metal.values()) if (m.startsWith(x.id)) return x;
        return null;
    }
    static List<Job.Input> inputs(List<PartData.Ref> in) {
        List<Job.Input> l = new ArrayList<>();
        for (PartData.Ref r : in) l.add(Job.in(ref(r.ref()), r.n()));
        return List.copyOf(l);
    }

    private static void registerParts() {
        for (PartData.Family f : PartData.FAMILIES) {
            for (PartData.Size s : f.sizes()) {
                String mat = f.material();
                OWN.put(s.id(), Reg.item(s.id(), p -> new PartItem(mat, p), new Item.Properties(), Reg.Tab.PARTS));
                Parts.ALL.put(s.id(), OWN.get(s.id()));
            }
        }
        for (PartData.Display d : PartData.DISPLAYS) {
            DeferredBlock<ShowpieceBlock> b = Reg.BLOCKS.register(d.id(), () -> new ShowpieceBlock(d, Machines.machineProps().noLootTable()));
            DISPLAY_BLOCKS.put(d.id(), b);
            DeferredItem<ShowpieceItem> it = Reg.item(d.id(), p -> new ShowpieceItem(b.get(), d, p), new Item.Properties(), Reg.Tab.PARTS);
            DISPLAY_ITEMS.put(d.id(), it); Parts.ALL.put(d.id(), (DeferredItem<Item>) (DeferredItem<?>) it);
        }
        FILLER = Reg.BLOCKS.register("display_filler", () -> new ShowpieceFillerBlock(Machines.machineProps().noLootTable()));
        SHOW_BE = Reg.BLOCK_ENTITIES.register("display_model", () -> BlockEntityType.Builder.of(ShowpieceBE::new,
                DISPLAY_BLOCKS.values().stream().map(DeferredBlock::get).toArray(ShowpieceBlock[]::new)).build(null));
        FILL_BE = Reg.BLOCK_ENTITIES.register("display_filler", () -> BlockEntityType.Builder.of(ShowpieceFillerBE::new, FILLER.get()).build(null));
    }

    private static void registerJobs() {
        for (PartData.Family f : PartData.FAMILIES) {
            Metal metal = metalOf(f.material());
            for (PartData.Size s : f.sizes()) {
                MachineType.Kind k = s.newKind() == null ? null : kind(s.newKind());
                MachineType.Kind use = k != null ? k : kind(s.kind()); int tier = k != null ? s.newTier() : s.tier();
                Jobs.register(new Job(s.id(), OWN.get(s.id()), 1, use, tier, inputs(s.inputs()), Math.round((float) s.secs() * 20), metal, true));
            }
        }
        for (String id : PartData.COIL_ALSO) {   // a second route on the Coil Winder; the first job stays the one orders and prices use
            PartData.Size s = PartData.SIZE.get(id);
            Jobs.register(new Job("coil_" + id, OWN.get(id), 1, MachineType.Kind.COIL, 1, inputs(s.inputs()), Math.round((float) s.secs() * 20), metalOf(PartData.FAMILY.get(s.family()).material()), true));
        }
        for (PartData.Display d : PartData.DISPLAYS)
            Jobs.register(new Job(d.id(), DISPLAY_ITEMS.get(d.id()), 1, MachineType.Kind.ASSEMBLY, 1, inputs(d.inputs()), Math.round((float) d.secs() * 20), null, false));
    }

    public static void init(IEventBus modBus) {
        registerParts();
        registerJobs();
        PlantLink.openDesk = EnergyParts::desk;
        NeoForge.EVENT_BUS.addListener(EnergyParts::commands);
        NeoForge.EVENT_BUS.addListener(EnergyParts::tick);
        modBus.addListener(EnergyNet::register);
    }

    private static void tick(ServerTickEvent.Post e) {
        if (e.getServer().getTickCount() % 200 == 0) PlantMarket.get(e.getServer()).tick(e.getServer());
    }

    // ---- the sell desk: hold a plant part and use the reception buyer
    public static void desk(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        Plant plant = nearest(level, p);
        if (plant == null) { p.sendSystemMessage(Component.literal("No power plant here.").withStyle(ChatFormatting.GRAY)); return; }
        ItemStack held = p.getMainHandItem();
        if (!held.isEmpty() && PartData.SIZE.containsKey(Prices.path(Prices.idOf(held.getItem())))) { PlantMarket.sell(p, plant, held); return; }
        long now = Bank.now(p.server); PlantMarket m = PlantMarket.get(p.server);
        int open = 0; for (PlantMarket.Order o : m.orders) if (o.plant.equals(plant.key())) open++;
        List<String> br = PlantLink.broken(level, plant);
        p.sendSystemMessage(Component.literal(PlantMarket.plantName(plant) + (PlantLink.running(level, plant) ? "" : " (shut down)") + ": " + open + " open contract" + (open == 1 ? "" : "s")
                + (br.isEmpty() ? "" : ", urgent: " + String.join(", ", br)) + ". Hold a part and use me to sell. Tablet: Power Plants.").withStyle(ChatFormatting.AQUA));
    }

    static Plant nearest(ServerLevel level, ServerPlayer p) {
        Plant best = PlantLink.near(level, p.blockPosition(), 200);
        if (best != null) return best;
        double bd = 200.0 * 200.0;
        for (Plant t : TEST) { double dx = t.center().getX() - p.getX(), dz = t.center().getZ() - p.getZ(), d = dx * dx + dz * dz; if (d < bd) { bd = d; best = t; } }
        return best;
    }

    static List<Plant> plants(ServerLevel level) { List<Plant> l = PlantLink.all(level); return l.isEmpty() ? List.copyOf(TEST) : l; }

    // ---- commands (op): /indcenergy desk | sellall | contracts | gen | testplants | audit
    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indcenergy").requires(s -> s.hasPermission(2))
                .then(Commands.literal("desk").executes(c -> { desk(c.getSource().getPlayerOrException()); return 1; }))
                .then(Commands.literal("sellall").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException(); Plant pl = nearest(p.serverLevel(), p);
                    if (pl == null) { c.getSource().sendFailure(Component.literal("No plant near")); return 0; }
                    for (ItemStack st : p.getInventory().items) if (!st.isEmpty() && PartData.SIZE.containsKey(Prices.path(Prices.idOf(st.getItem())))) PlantMarket.sell(p, pl, st);
                    return 1; }))
                .then(Commands.literal("contracts").executes(c -> {
                    var s = c.getSource(); PlantMarket m = PlantMarket.get(s.getServer());
                    for (PlantMarket.Order o : m.orders) { StringBuilder sb = new StringBuilder(); for (int i = 0; i < o.item.size(); i++) sb.append(" ").append(o.done.get(i)).append("/").append(o.qty.get(i)).append("x").append(o.item.get(i)); s.sendSuccess(() -> Component.literal("#" + o.id + " " + o.plant + " " + PlantMarket.SCALE_NAME[o.scale] + " " + o.unitsDone() + "/" + o.units() + " $" + o.total() + ":" + sb), false); }
                    return m.orders.size(); }))
                .then(Commands.literal("needs").then(Commands.argument("half", StringArgumentType.word()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException(); Plant pl = nearest(p.serverLevel(), p); if (pl == null) return 0;
                    boolean first = StringArgumentType.getString(c, "half").equals("first"); int n = 0;
                    for (PlantMarket.Order o : PlantMarket.get(p.server).orders) {
                        if (!o.plant.equals(pl.key())) continue;
                        int cut = (o.item.size() + 1) / 2;
                        for (int i = 0; i < o.item.size(); i++) if ((i < cut) == first) { int need = o.qty.get(i) - o.done.get(i); if (need > 0) { Bank.give(p, new ItemStack(OWN.get(o.item.get(i)).get(), need)); n++; } }
                        break;
                    }
                    return n; })))
                .then(Commands.literal("gen").then(Commands.argument("scale", IntegerArgumentType.integer(0, 2)).executes(c -> {
                    var s = c.getSource(); ServerLevel lv = s.getLevel(); PlantMarket m = PlantMarket.get(s.getServer()); int n = 0;
                    for (Plant p : plants(lv)) if (m.make(lv, p, IntegerArgumentType.getInteger(c, "scale"), Bank.now(s.getServer()), new Random()) != null) n++;
                    return n; })))
                .then(Commands.literal("testplants").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException(); TEST.clear(); int i = 0;
                    for (var en : new TreeMap<>(PlantType.BY_NATION).entrySet()) for (PlantType t : en.getValue()) {
                        BlockPos at = p.blockPosition().offset(-1000 + 200 * (i % 10), 0, 300 * (i / 10)); i++;
                        TEST.add(new Plant(t.id + "@" + en.getKey(), en.getKey(), t, at, at));
                    }
                    PlantLink.allImpl = l -> List.copyOf(TEST);
                    c.getSource().sendSuccess(() -> Component.literal(TEST.size() + " test plants (the desk reaches 200 blocks around the first)"), false);
                    return TEST.size(); }))
                .then(Commands.literal("tp").then(Commands.argument("key", StringArgumentType.word()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    for (Plant t : plants(p.serverLevel())) if (t.key().startsWith(StringArgumentType.getString(c, "key"))) { p.teleportTo(t.center().getX() + 0.5, p.getY(), t.center().getZ() + 0.5); return 1; }
                    return 0; })))
                .then(Commands.literal("audit").executes(c -> { EnergyAudit.run(c.getSource()); return 1; })));
    }
}
