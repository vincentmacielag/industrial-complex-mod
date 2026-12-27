/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.licensing;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.factions.Nation;
import net.indcomplex.machine.*;
import net.indcomplex.machine.brand.PartSize;
import net.indcomplex.machine.brand.Sizing;
import net.indcomplex.material.Metal;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.*;
import java.util.function.Supplier;

import static net.indcomplex.machine.MachineType.Kind.*;

/**
 * Firearms licensing (r6 gun manufacturing): gun parts and gun assembly on machines, ammunition lines, per-nation
 * Firearms Manufacturing and Ammunition licenses bought on the Tablet, and the gate that stops unlicensed jobs.
 */
public final class Licensing {
    private Licensing() {}

    public record StatePayload(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<StatePayload> TYPE = new Type<>(Reg.id("lic_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, StatePayload> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, StatePayload::tag, StatePayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record ActPayload(String action, String arg) implements CustomPacketPayload {
        public static final Type<ActPayload> TYPE = new Type<>(Reg.id("lic_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ActPayload> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, ActPayload::action, ByteBufCodecs.STRING_UTF8, ActPayload::arg, ActPayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static final Map<String, DeferredItem<Item>> ITEMS = new LinkedHashMap<>();

    public static void init(IEventBus modBus) {
        parts();
        assembly();
        modBus.addListener(Licensing::register);
        NeoForge.EVENT_BUS.addListener(Licensing::commands);
        economy();
    }

    // ---------------------------------------------------------------- gun parts and assembly
    private static Supplier<Ingredient> part(String id) { return () -> Ingredient.of(Parts.get(id).get()); }
    private static Supplier<Ingredient> own(String id) { return () -> Ingredient.of(ITEMS.get(id).get()); }
    private static Supplier<Ingredient> petg() { return () -> Ingredient.of(net.indcomplex.printing.Printing.PETG.get()); }

    private static void make(String id, String material, MachineType.Kind kind, int tier, PartSize size, int out, float secs, Metal metal, boolean graded, Object... inputs) {
        DeferredItem<Item> item = Reg.item(id, p -> new PartItem(material, p), new Item.Properties(), Reg.Tab.PARTS);
        Parts.ALL.put(id, item); ITEMS.put(id, item);
        Job.Input[] ins = new Job.Input[inputs.length / 2];
        for (int i = 0; i < inputs.length; i += 2) {
            @SuppressWarnings("unchecked") Supplier<Ingredient> sup = (Supplier<Ingredient>) inputs[i];
            ins[i / 2] = new Job.Input(sup, (Integer) inputs[i + 1]);
        }
        Jobs.register(new Job(id, item, out, kind, tier, List.of(ins), Math.round(secs * 20), metal, graded));
        Sizing.job(id, size);
    }
    private static void parts() {
        Metal ST = Metal.STEEL;
        // barrels: gun-drill + rifle a plain barrel blank (any CNC lathe; the plain barrels already come off any lathe)
        make("rifled_barrel", "Steel", TURNING, 2, PartSize.M, 1, 18, ST, true, part("rifle_barrel"), 1);
        make("firing_pin_set", "Steel", TURNING, 1, PartSize.S, 4, 6, ST, false, Parts.Ingr.ingot(ST), 1);
        make("primer_cup", "Copper", TURNING, 1, PartSize.S, 8, 6, null, false, Parts.Ingr.item(() -> Items.COPPER_INGOT), 1);
        make("bullet_projectile", "Copper", TURNING, 1, PartSize.S, 8, 6, null, false, Parts.Ingr.item(() -> Items.COPPER_INGOT), 1);
        // receivers / frames / bolts: mills (the receiver itself is already a mill job)
        make("bolt_carrier", "Steel", MILLING, 1, PartSize.S, 1, 10, ST, true, Parts.Ingr.ingot(ST), 1);
        make("magazine_body", "Steel", LASER, 1, PartSize.S, 2, 6, ST, false, Parts.Ingr.plate(ST), 1);
        // furniture: router for wood, injection molder for polymer (not controlled: no license)
        make("wood_stock", "Oak", ROUTER, 1, PartSize.M, 1, 8, null, false, Parts.Ingr.item(() -> Items.OAK_PLANKS), 2);
        make("polymer_stock", "PETG", MOLD, 1, PartSize.S, 2, 7, null, false, petg(), 1);
    }

    private static void job(String id, Supplier<? extends Item> out, int n, float secs, boolean graded, Job.Input... in) {
        Jobs.register(new Job(id, out, n, ASSEMBLY, 1, List.of(in), Math.round(secs * 20), null, graded));
    }
    private static Job.Input mine(String id, int n) { return new Job.Input(own(id), n); }
    private static Job.Input base(String id, int n) { return new Job.Input(part(id), n); }
    private static Job.Input van(Supplier<net.minecraft.world.level.ItemLike> s, int n) { return Job.in(s, n); }
    private static Supplier<Item> gun(net.indcomplex.defense.GunType g) { return () -> net.indcomplex.defense.DefItems.GUNS.get(g).get(); }

    private static void assembly() {
        // ammo line: cases + primers -> primed cases; + bullets + powder -> loaded ammo crate (sells to the defense companies and nations)
        DeferredItem<Item> primed = Reg.item("primed_case", Reg.Tab.PARTS);
        DeferredItem<Item> crate = Reg.item("military_ammo_crate", Reg.Tab.DEFENSE);
        ITEMS.put("primed_case", primed); ITEMS.put("military_ammo_crate", crate);
        job("primed_case", primed, 8, 8, false, base("cartridge_case", 8), mine("primer_cup", 8));
        job("military_ammo_crate", crate, 1, 20, false, mine("primed_case", 8), mine("bullet_projectile", 8), van(() -> Items.GUNPOWDER, 8), van(() -> Items.OAK_PLANKS, 2));
        // precision builds: the full gunsmith line, graded, for the better rifles
        job("precision_marksman_rifle", gun(net.indcomplex.defense.GunType.DMR), 1, 22, true,
                mine("rifled_barrel", 1), mine("bolt_carrier", 1), mine("firing_pin_set", 1), mine("magazine_body", 1), base("trigger_group", 1), mine("wood_stock", 1), base("spring_kit", 1));
        job("precision_bolt_sniper", gun(net.indcomplex.defense.GunType.SNIPER), 1, 30, true,
                mine("rifled_barrel", 1), mine("bolt_carrier", 1), mine("firing_pin_set", 1), mine("magazine_body", 1), base("trigger_group", 1), mine("wood_stock", 1), base("spring_kit", 1), base("bushing", 2));
        job("polymer_assault_rifle", gun(net.indcomplex.defense.GunType.ASSAULT), 1, 18, false,
                mine("rifled_barrel", 1), mine("bolt_carrier", 1), mine("magazine_body", 1), base("trigger_group", 1), mine("polymer_stock", 1), base("spring_kit", 1));
        job("polymer_service_pistol", gun(net.indcomplex.defense.GunType.PISTOL), 1, 12, false,
                base("pistol_barrel", 1), base("pistol_slide", 1), mine("firing_pin_set", 1), mine("magazine_body", 1), mine("polymer_stock", 1), base("spring_kit", 1));
    }

    private static void economy() {
        // police / army contracts pay for more gun types and the ammo crate
        net.indcomplex.economy.Contracts.addPool("smg", 1, 3, "northgate_arms", 2, -1);
        net.indcomplex.economy.Contracts.addPool("heavy_revolver", 1, 3, "northgate_arms", 2, -1);
        net.indcomplex.economy.Contracts.addPool("assault_rifle", 1, 3, "fdpa", 2, -1);
        net.indcomplex.economy.Contracts.addPool("marksman_rifle", 1, 2, "fdpa", 3, -1);
        net.indcomplex.economy.Contracts.addPool("bolt_sniper", 1, 2, "fdpa", 3, -1);
        net.indcomplex.economy.Contracts.addPool("light_machine_gun", 1, 2, "fdpa", 3, -1);
        net.indcomplex.economy.Contracts.addPool("military_ammo_crate", 2, 8, "fdpa", 2, -1);
        net.indcomplex.economy.Contracts.addPool("rifled_barrel", 2, 4, "northgate_arms", 2, -1);
        Set<String> goods = new HashSet<>(List.of("military_ammo_crate", "smg", "heavy_revolver", "assault_rifle", "marksman_rifle", "bolt_sniper", "light_machine_gun", "rifled_barrel"));
        for (String co : new String[]{"fdpa", "northgate_arms"})
            Shops.BUYERS.merge(co, (id, d) -> id.startsWith("indcomplex:") && goods.contains(id.substring(11)) ? 1.2 : 0,
                    (a, b) -> (id, d) -> Math.max(a.of(id, d), b.of(id, d)));
        Hooks.nationBuys.put("military_ammo_crate", 1.15);
    }

    // ---------------------------------------------------------------- net + buying
    private static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1");
        r.playToClient(StatePayload.TYPE, StatePayload.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.licensing.LicClient.state(p.tag())));
        r.playToServer(ActPayload.TYPE, ActPayload.CODEC, (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> act(sp, p.action(), p.arg())); });
    }

    static void act(ServerPlayer p, String action, String arg) {
        String m = action.equals("buy") ? buy(p, arg) : "";
        push(p, action.equals("open"), m);
    }

    public static String buy(ServerPlayer p, String arg) {
        String[] a = arg.split(":");
        if (a.length != 2 || Nation.get(a[1]) == null) return "";
        boolean defense = a[0].equals(Gate.DEFENSE_WEST) || a[0].equals(Gate.DEFENSE_EAST);
        if (!defense && !(a[0].equals(Gate.FIREARMS) || a[0].equals(Gate.AMMO))) return "";
        String kind = a[0], nation = Nation.get(a[1]).id(); String nm = Gate.nationName(nation);
        if (defense && !nation.equals(Gate.defenseNation(kind))) return msg(p, Gate.licenseName(kind) + " is only issued by " + Gate.nationName(Gate.defenseNation(kind)) + ".");
        LicData d = LicData.get(p.server);
        if (d.has(p.getUUID(), kind, nation)) { return msg(p, "You already hold the " + Gate.licenseName(kind) + " for " + nm + "."); }
        if (!defense && !nation.equals(Gate.nationAt(p.serverLevel(), p.blockPosition())) && !net.indcomplex.factions.Embassy.isCitizen(p, nation)) { return msg(p, "Apply for a " + nm + " license while you are inside " + nm + " (any town or capital)."); }
        if (Hooks.isWanted.is(p)) { return msg(p, "The Ministry of Trade will not see you while you are wanted."); }
        int st = Hooks.standing.get(p, nation), needSt = defense ? Gate.DEFENSE_LICENSE_STANDING : 0;
        if (st < needSt) { return msg(p, nm + " does not trust you yet (standing " + st + "). Raise your standing to " + needSt + " or better."); }
        long price = defense ? Gate.DEFENSE_LICENSE_PRICE : net.indcomplex.factions.Embassy.licencePrice(p, nation, Gate.price(kind, nation));
        if (!Hooks.charge.charge(p, price, Gate.licenseName(kind) + " - " + nm)) { return msg(p, "You need $" + price + " for the " + Gate.licenseName(kind) + "."); }
        d.give(p.getUUID(), kind, nation);
        return msg(p, defense ? "Issued: " + Gate.licenseName(kind) + " ($" + price + "). You may now build " + (kind.equals(Gate.DEFENSE_WEST) ? "Western" : "Eastern") + " defense systems for country contracts."
                : "Issued: " + Gate.licenseName(kind) + " - " + nm + " ($" + price + "). Gun machines standing in " + nm + " may now run for you.");
    }
    static String msg(ServerPlayer p, String m) { p.sendSystemMessage(Component.literal("[Ministry of Trade] " + m).withStyle(ChatFormatting.GOLD)); return m; }

    static void push(ServerPlayer p, boolean open, String m) {
        LicData d = LicData.get(p.server);
        CompoundTag t = new CompoundTag();
        t.putBoolean("open", open); t.putString("msg", m);
        t.putLong("balance", Hooks.balance.balance(p));
        String here = Gate.nationAt(p.serverLevel(), p.blockPosition());
        t.putString("here", here == null ? "" : here);
        ListTag ns = new ListTag();
        for (Nation n : Nation.list()) {
            CompoundTag c = new CompoundTag();
            c.putString("id", n.id()); c.putString("name", n.name());
            c.putLong("pf", net.indcomplex.factions.Embassy.licencePrice(p, n.id(), Gate.price(Gate.FIREARMS, n.id()))); c.putLong("pa", net.indcomplex.factions.Embassy.licencePrice(p, n.id(), Gate.price(Gate.AMMO, n.id())));
            c.putInt("st", Hooks.standing.get(p, n.id()));
            c.putBoolean("hf", d.has(p.getUUID(), Gate.FIREARMS, n.id())); c.putBoolean("ha", d.has(p.getUUID(), Gate.AMMO, n.id()));
            ns.add(c);
        }
        t.put("nations", ns);
        PacketDistributor.sendToPlayer(p, new StatePayload(t));
    }

    // ---------------------------------------------------------------- op test commands
    private static void commands(RegisterCommandsEvent e) {
        var nationArg = Commands.argument("nation", StringArgumentType.word());
        var kindArg = Commands.argument("kind", StringArgumentType.word());
        var root = Commands.literal("license").requires(s -> s.hasPermission(2));
        root.then(Commands.literal("give").then(nationArg.executes(c -> change(c.getSource(), StringArgumentType.getString(c, "nation"), "both", true))
                .then(kindArg.executes(c -> change(c.getSource(), StringArgumentType.getString(c, "nation"), StringArgumentType.getString(c, "kind"), true)))));
        root.then(Commands.literal("revoke").then(Commands.argument("nation", StringArgumentType.word()).executes(c -> change(c.getSource(), StringArgumentType.getString(c, "nation"), "both", false))
                .then(Commands.argument("kind", StringArgumentType.word()).executes(c -> change(c.getSource(), StringArgumentType.getString(c, "nation"), StringArgumentType.getString(c, "kind"), false)))));
        root.then(Commands.literal("list").executes(c -> {
            var p = c.getSource().getPlayerOrException(); var d = LicData.get(p.server);
            var owned = d.of(p.getUUID());
            c.getSource().sendSuccess(() -> Component.literal("Licenses: " + (owned.isEmpty() ? "none" : String.join(", ", new TreeSet<>(owned)))
                    + " | you are in: " + Optional.ofNullable(Gate.nationAt(p.serverLevel(), p.blockPosition())).orElse("no nation (lawless)")), false);
            return 1; }));
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2)).then(root));
    }
    private static int change(net.minecraft.commands.CommandSourceStack s, String nation, String kind, boolean give) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var p = s.getPlayerOrException(); Nation n = Nation.get(nation);
        if (n == null) { s.sendFailure(Component.literal("unknown nation " + nation + " (" + String.join(", ", Nation.ALL.keySet()) + ")")); return 0; }
        var d = LicData.get(p.server);
        for (String k : kind.equals("both") ? new String[]{Gate.FIREARMS, Gate.AMMO} : new String[]{kind}) {
            if (!k.equals(Gate.FIREARMS) && !k.equals(Gate.AMMO) && !k.equals(Gate.DEFENSE_WEST) && !k.equals(Gate.DEFENSE_EAST)) { s.sendFailure(Component.literal("kind = firearms | ammo | both | defense_west | defense_east")); return 0; }
            if (give) d.give(p.getUUID(), k, n.id()); else d.revoke(p.getUUID(), k, n.id());
        }
        s.sendSuccess(() -> Component.literal((give ? "Gave " : "Revoked ") + kind + " license(s) for " + n.name()), false);
        return 1;
    }
}
