/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.metrology;

import net.indcomplex.cnc.Cnc;
import net.indcomplex.cnc.DisplayStandBlockEntity;
import net.indcomplex.cnc.PartData;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.economy.Contracts;
import net.indcomplex.gcode.LatheProfile;
import net.indcomplex.gcode.MillHeightfield;
import net.indcomplex.machine.*;
import net.indcomplex.machine.brand.PartSize;
import net.indcomplex.machine.brand.Sizing;
import net.indcomplex.machine.brand.Specs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.*;

public final class Metrology {
    private Metrology() {}

    /** uncertainty and step of the two gauges, micrometres */
    public static final int CAL_U = 20, CAL_STEP = 10, MIC_U = 2, MIC_STEP = 1;

    public static final DeferredItem<GaugeItem> CALIPER = gauge("digital_caliper", CAL_U, CAL_STEP, 150_000, "Digital calipers", "Use with a graded part or a turned piece in the other hand, or on a display stand. 0-150 mm, +-0.02.");
    public static final DeferredItem<GaugeItem> MICROMETER = gauge("micrometer", MIC_U, MIC_STEP, 25_000, "Micrometer", "For small or tight features (ground parts). Use like calipers. 0-25 mm, +-0.002.");
    public static final DeferredItem<Item> INDICATOR = Reg.item("dial_indicator", p -> new Tip(p, "With a magnetic base in your inventory, use on a lathe or mill to true up the setup."), new Item.Properties().stacksTo(16), Reg.Tab.GEAR);
    public static final DeferredItem<Item> BASE = Reg.item("magnetic_base", p -> new Tip(p, "Holds a dial indicator."), new Item.Properties().stacksTo(16), Reg.Tab.GEAR);
    public static final DeferredItem<Item> BEAM = Reg.item("caliper_beam", Reg.Tab.PARTS);
    public static final DeferredItem<Item> FRAME = Reg.item("micrometer_frame", Reg.Tab.PARTS);

    private static DeferredItem<GaugeItem> gauge(String id, int u, int step, int range, String name, String tip) {
        return Reg.item(id, p -> new GaugeItem(p, u, step, range, name, tip), new Item.Properties().stacksTo(16), Reg.Tab.GEAR);
    }

    static class Tip extends Item {
        private final String tip;
        Tip(Properties p, String tip) { super(p); this.tip = tip; }
        @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> t, TooltipFlag f) { t.add(Component.literal(tip).withStyle(net.minecraft.ChatFormatting.GRAY)); }
    }

    public static final class GaugeItem extends Tip {
        public final int u, step, range;
        public final String name;
        GaugeItem(Properties p, int u, int step, int range, String name, String tip) { super(p, tip); this.u = u; this.step = step; this.range = range; this.name = name; }

        /** In the air: reads what is in the other hand. */
        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack me = player.getItemInHand(hand), other = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
            if (!Lanes.on("tools") || !measurable(other)) return InteractionResultHolder.pass(me);
            if (player instanceof ServerPlayer sp) read(sp, this, other);
            return InteractionResultHolder.sidedSuccess(me, level.isClientSide);
        }
    }

    public static void init(IEventBus modBus) {
        jobs();
        modBus.addListener(MetroNet::register);
        // after the protection handlers: on someone else's property nothing happens
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, PlayerInteractEvent.RightClickBlock.class, Metrology::click);
    }

    private static void job(String id, Item out, MachineType.Kind kind, int tier, int secs, Object... in) {
        List<Job.Input> ins = new ArrayList<>();
        for (int i = 0; i < in.length; i += 2) {
            ResourceLocation r = ResourceLocation.parse(((String) in[i]).indexOf(':') < 0 ? "indcomplex:" + in[i] : (String) in[i]);
            ins.add(new Job.Input(() -> Ingredient.of(BuiltInRegistries.ITEM.get(r)), (Integer) in[i + 1]));
        }
        Jobs.register(new Job(id, () -> BuiltInRegistries.ITEM.get(Reg.id(id)), 1, kind, tier, List.copyOf(ins), secs * 20, null, false));
        Sizing.job(id, PartSize.S);
    }

    /** The two intermediate parts first: prices are worked out in job order. */
    private static void jobs() {
        job("caliper_beam", null, MachineType.Kind.GRIND, 1, 14, "steel_plate", 2);
        job("digital_caliper", null, MachineType.Kind.ASSEMBLY, 1, 16, "caliper_beam", 1, "circuit_board", 1, "spring_kit", 1, "minecraft:glass_pane", 1);
        job("dial_indicator", null, MachineType.Kind.ASSEMBLY, 1, 18, "gear", 2, "shaft", 1, "bushing", 2, "spring_kit", 1, "bracket", 1);
        job("magnetic_base", null, MachineType.Kind.ASSEMBLY, 1, 14, "ground_plate", 2, "shaft", 2, "minecraft:iron_ingot", 2);
        job("micrometer_frame", null, MachineType.Kind.MILLING, 1, 16, "steel_ingot", 3);
        job("micrometer", null, MachineType.Kind.ASSEMBLY, 1, 20, "micrometer_frame", 1, "ground_shaft", 1, "bushing", 2, "carbide_insert", 1);
        Sizing.only("caliper_beam", MachineType.SURFACE_GRINDER);
        buyer("meridian_motors", 0.88, "digital_caliper", "dial_indicator", "magnetic_base", "micrometer");
        buyer("atlas_aerospace", 0.9, "micrometer", "dial_indicator");
        Contracts.addPool("digital_caliper", 2, 6, "hartmann_machine_tools", 0, -1);
        Contracts.addPool("dial_indicator", 2, 5, "hartmann_machine_tools", 0, -1);
        Contracts.addPool("magnetic_base", 2, 6, "meridian_motors", 0, -1);
        Contracts.addPool("micrometer", 1, 4, "atlas_aerospace", 1, -1);
    }

    private static void buyer(String company, double f, String... paths) {
        Set<String> s = new HashSet<>();
        for (String p : paths) s.add("indcomplex:" + p);
        Shops.BUYERS.merge(company, (id, d) -> s.contains(id) ? f : 0, (a, b) -> (id, d) -> Math.max(a.of(id, d), b.of(id, d)));
    }

    // ---------------------------------------------------------------- using them
    static boolean measurable(ItemStack s) { return s.get(Cnc.PART.get()) != null || s.get(Machines.GRADE.get()) != null; }

    private static void click(PlayerInteractEvent.RightClickBlock e) {
        Player p = e.getEntity();
        if (e.getHand() != InteractionHand.MAIN_HAND || !Lanes.on("tools")) return;
        ItemStack main = p.getMainHandItem(), off = p.getOffhandItem();
        Level lv = e.getLevel();
        BlockPos pos = e.getPos();
        GaugeItem g = main.getItem() instanceof GaugeItem a ? a : off.getItem() instanceof GaugeItem b ? b : null;
        if (g != null && lv.getBlockEntity(pos) instanceof DisplayStandBlockEntity stand) {
            ItemStack piece = !stand.getPiece().isEmpty() ? stand.getPiece() : main.getItem() == g ? off : main;
            if (!measurable(piece)) return;
            if (p instanceof ServerPlayer sp) read(sp, g, piece);
            done(e);
        } else if (main.is(INDICATOR.get()) || off.is(INDICATOR.get())) {
            BlockPos c = MachinePartBlock.controllerOf(lv, pos) != null ? MachinePartBlock.controllerOf(lv, pos) : pos;
            if (!(lv.getBlockEntity(c) instanceof ProductionMachineBlockEntity be) || !fits(be) || be.indicated() >= 2) return;
            if (p instanceof ServerPlayer sp) {
                if (!carries(sp, BASE.get())) sp.displayClientMessage(Component.literal("Needs a magnetic base."), true);
                else MetroNet.open(sp, be);
            }
            done(e);
        }
    }

    private static void done(PlayerInteractEvent.RightClickBlock e) {
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.sidedSuccess(e.getLevel().isClientSide));
    }

    public static boolean fits(ProductionMachineBlockEntity be) {
        var f = Specs.family(be.machineType());
        return f == Specs.Family.LATHE || f == Specs.Family.MILL || f == Specs.Family.FIVE;
    }

    static boolean carries(Player p, Item item) { return p.getInventory().contains(new ItemStack(item)); }

    /** The reading a player gets; nothing about the piece is changed (only the CMM certifies a grade). */
    static CompoundTag reading(ServerPlayer p, GaugeItem g, ItemStack piece) {
        CompoundTag t = new CompoundTag();
        t.putString("op", "read");
        t.putString("tool", g.name);
        t.putString("item", piece.getHoverName().getString());
        List<String> lines = new ArrayList<>();
        PartData cnc = piece.get(Cnc.PART.get());
        Integer grade = piece.get(Machines.GRADE.get());
        if (cnc != null) {
            if (cnc.result() instanceof LatheProfile l) {
                double max = 0, min = 1e9, bore = 0;
                for (int i = 0; i < LatheProfile.N; i++) {
                    if (!l.hasMaterial(i)) continue;
                    max = Math.max(max, l.outerRadius[i]); min = Math.min(min, l.outerRadius[i]); bore = Math.max(bore, l.innerRadius[i]);
                }
                lines.add(size("Largest diameter", 2 * max, g.range));
                lines.add(size("Smallest diameter", min > 1e8 ? 0 : 2 * min, g.range));
                if (bore > 0) lines.add(size("Bore", 2 * bore, g.range));
                lines.add(size("Length", l.pieceLengthMm(), g.range));
            } else if (cnc.result() instanceof MillHeightfield m) {
                double deep = 0;
                for (float h : m.top) deep = Math.max(deep, m.sizeZMm - h);
                lines.add(size("Stock X", m.sizeXMm, g.range));
                lines.add(size("Stock Y", m.sizeYMm, g.range));
                lines.add(size("Stock Z", m.sizeZMm, g.range));
                lines.add(size("Deepest cut", deep, g.range));
            } else lines.add("Too damaged to measure.");
            lines.add("Your own design: no drawing, so no verdict.");
        } else if (grade != null) {
            var job = Jobs.producing(piece.getItem()).orElse(null);
            String id = BuiltInRegistries.ITEM.getKey(piece.getItem()).toString();
            if (job == null || piece.getItem() instanceof net.indcomplex.pharma.MedItem) lines.add("No drawing for this item.");
            else {
                Drawing.Spec s = Drawing.of(job, id);
                lines.add(s.label() + ": " + mm(s.nominal(), 3) + " +-" + mm(s.tol(), 3) + " mm");
                long seed = p.serverLevel().getSeed() * 31 + id.hashCode() * 131L + grade;
                int size = Drawing.trueSize(s, grade, seed);
                if (s.nominal() > g.range) lines.add("Over its 0-" + g.range / 1000 + " mm range.");
                else {
                    int got = Drawing.reading(size, g.u, g.step, seed * 7 + p.getUUID().hashCode() + g.u);
                    int digits = g.step == 1 ? 3 : 2;
                    t.putString("lcd", mm(got, digits));
                    lines.add("Off nominal: " + (got >= s.nominal() ? "+" : "") + mm(got - s.nominal(), digits) + " mm");
                    int v = Drawing.verdict(s, got, g.u);
                    t.putInt("verdict", v);
                    lines.add(v == Drawing.PASS ? "PASS" : v == Drawing.FAIL ? "FAIL" : v == Drawing.CLOSE ? "CLOSE: check it on the CMM" : "Calipers can't judge this tolerance: use a micrometer");
                }
            }
        } else lines.add("No drawing for this item.");
        var l = new net.minecraft.nbt.ListTag();
        for (String s : lines) l.add(net.minecraft.nbt.StringTag.valueOf(s));
        t.put("lines", l);
        t.putString("u", "+-" + mm(g.u, 3) + " mm");
        return t;
    }

    static String mm(int um, int digits) { return String.format(Locale.ROOT, "%." + digits + "f", um / 1000.0); }

    private static String size(String what, double mm, int range) {
        return what + ": " + (mm * 1000 > range ? "over range" : String.format(Locale.ROOT, "%.1f mm", mm));
    }

    private static void read(ServerPlayer p, GaugeItem g, ItemStack piece) {
        CompoundTag t = reading(p, g, piece);
        PacketDistributor.sendToPlayer(p, new MetroNet.View(t));
        int v = t.getInt("verdict");
        p.playNotifySound(v == Drawing.PASS ? SoundEvents.AMETHYST_BLOCK_CHIME : v == Drawing.FAIL ? SoundEvents.NOTE_BLOCK_BASS.value() : SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.8f, 1f);
    }
}
