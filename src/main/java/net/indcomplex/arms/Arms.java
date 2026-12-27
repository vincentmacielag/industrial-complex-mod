/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.arms;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Companies;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.Contracts;
import net.indcomplex.factions.FactionData;
import net.indcomplex.factions.Nation;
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
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.*;

public final class Arms {
    private Arms() {}

    public record StatePayload(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<StatePayload> TYPE = new Type<>(Reg.id("arms_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, StatePayload> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, StatePayload::tag, StatePayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record ActPayload(String action, String arg) implements CustomPacketPayload {
        public static final Type<ActPayload> TYPE = new Type<>(Reg.id("arms_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ActPayload> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, ActPayload::action, ByteBufCodecs.STRING_UTF8, ActPayload::arg, ActPayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void init(IEventBus modBus) {
        for (DefCo.Co c : DefCo.ALL.values()) Companies.register(c.id(), c.name(), Companies.Kind.FACTION, "exec", "defense company of " + c.nation());
        // their contracts in the economy's contract board (the effect on standing is applied when you deliver)
        String[][] pool = {{"assault_rifle", "1", "2", "krenz_waffen", "2"}, {"ballistic_vest", "4", "10", "halder_panzer", "1"}, {"flight_controller", "2", "4", "corvi_aero", "2"},
                {"hull_plate", "4", "12", "bellandi_cantieri", "1"}, {"smg", "2", "6", "cordero_arms", "1"}, {"rpg_rocket", "8", "24", "mesa_ordnance", "1"},
                {"marksman_rifle", "1", "2", "okoro_riverworks", "2"}, {"tactical_carrier", "2", "6", "kamau_light", "1"}, {"tank_shell", "8", "24", "kroll_marine", "2"},
                {"jet_engine", "1", "1", "brask_aero", "3"}, {"light_machine_gun", "1", "2", "marrow_chandlery", "2"}, {"heavy_revolver", "1", "3", "blackwell_gunworks", "1"},
                {"titanium_plate", "8", "24", "delacroix_trading", "1"}, {"track_drive_kit", "1", "2", "boudreau_delta", "2"}};
        for (String[] s : pool) Contracts.addPool(s[0], Integer.parseInt(s[1]), Integer.parseInt(s[2]), s[3], Integer.parseInt(s[4]), -1);
        modBus.addListener(Arms::register);
        NeoForge.EVENT_BUS.addListener(Arms::commands);
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e) -> { if (e.getEntity() instanceof ServerPlayer p) Runs.tick(p); });
        // every defense company's page opens from its salesperson; the smuggler contact opens the Underground page
        for (DefCo.Co c : DefCo.ALL.values()) Hooks.services.put(c.id(), p -> {
            if (Hooks.townNight.test(p.serverLevel())) { p.sendSystemMessage(Component.literal("[Defense] " + c.name() + " is closed until dawn.")); return; }
            COUNTER.put(p.getUUID(), new long[]{p.serverLevel().getGameTime(), p.getBlockX(), p.getBlockZ()});
            open(p, c.id(), "buy"); });
        Hooks.services.put("arms_underground", p -> open(p, "", "run"));
        Hooks.siteSizes.put("defense_office", 21);
        Hooks.siteBuilders.put("defense_office", DefenseOffice::build);
    }

    private static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1");
        r.playToClient(StatePayload.TYPE, StatePayload.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.arms.ArmsClient.state(p.tag())));
        r.playToServer(ActPayload.TYPE, ActPayload.CODEC, (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> act(sp, p.action(), p.arg())); });
    }

    /** Economy hook: a contract from a defense company was delivered. Same standing rules as an open sale. */
    public static void contractDelivered(ServerPlayer p, String issuer, long pay) {
        DefCo.Co co = DefCo.get(issuer);
        if (co == null) return;
        ArmsData d = ArmsData.get(p.server);
        ArmsData.P pd = d.of(p.getUUID());
        pd.openSold += pay; pd.soldTo.merge(co.id(), pay, Long::sum); d.setDirty();
        Trade.applyEffects(p, co, pay, "Contract for " + co.name());
    }

    // ------------------------------------------------------------------ pages
    /** Player -> {game time, x, z} of the last visit to a sales officer: selling to a company needs a recent visit and being near it. */
    static final java.util.Map<java.util.UUID, long[]> COUNTER = new java.util.concurrent.ConcurrentHashMap<>();
    static boolean atCounter(ServerPlayer p) {
        long[] c = COUNTER.get(p.getUUID());
        if (c == null) return false;
        long dx = p.getBlockX() - c[1], dz = p.getBlockZ() - c[2];
        return p.serverLevel().getGameTime() - c[0] < 6000 && dx * dx + dz * dz <= 20 * 20;
    }
    public static void open(ServerPlayer p, String company, String tab) {
        CompoundTag t = state(p);
        t.putBoolean("open", true); t.putString("company", company); t.putString("tab", tab);
        PacketDistributor.sendToPlayer(p, new StatePayload(t));
    }
    static void push(ServerPlayer p, String msg) {
        CompoundTag t = state(p);
        t.putBoolean("open", false); t.putString("msg", msg);
        PacketDistributor.sendToPlayer(p, new StatePayload(t));
    }

    private static int placeOffice(net.minecraft.commands.CommandSourceStack s, String nation, int rot) {
        var lv = s.getLevel(); var pos = net.minecraft.core.BlockPos.containing(s.getPosition());
        int y = lv.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) - 1;
        var r = net.minecraft.world.level.block.Rotation.values()[rot];
        DefenseOffice.build(lv, new net.minecraft.core.BlockPos(pos.getX(), y, pos.getZ()), r, nation, "Defense Office");
        s.sendSuccess(() -> Component.literal("Defense office placed at " + pos.getX() + " " + y + " " + pos.getZ() + " rot " + rot), false); return 1;
    }
    static CompoundTag state(ServerPlayer p) {
        ArmsData d = ArmsData.get(p.server);
        ArmsData.P pd = d.of(p.getUUID());
        long now = p.serverLevel().getGameTime(), day = net.indcomplex.core.Days.of(p.serverLevel());
        CompoundTag t = new CompoundTag();
        t.putBoolean("counter", atCounter(p));
        t.putLong("balance", Hooks.balance.balance(p));
        t.putDouble("heat", pd.heat(now));
        t.putLong("openSold", pd.openSold); t.putInt("ok", pd.runsOk); t.putInt("caught", pd.runsCaught); t.putLong("earned", pd.runEarned);
        ListTag ns = new ListTag();
        for (Nation n : Nation.list()) {
            CompoundTag c = new CompoundTag();
            c.putString("id", n.id()); c.putString("name", n.name()); c.putInt("v", Trade.standing(p, n.id())); c.putBoolean("war", Trade.atWar(n.id()));
            c.putString("enemy", String.join(", ", Trade.enemiesOf(n.id()).stream().map(x -> Nation.get(x).name()).toList()));
            ns.add(c);
        }
        t.put("nations", ns);
        ListTag cs = new ListTag();
        for (DefCo.Co co : DefCo.ALL.values()) {
            if (!DefCo.live(co)) continue;
            CompoundTag c = new CompoundTag();
            int st = Trade.standing(p, co.nation());
            c.putString("id", co.id()); c.putString("name", co.name()); c.putString("short", DefCo.shortName(co)); c.putString("nation", co.nation()); c.putInt("color", co.color()); c.putString("note", co.note());
            StringBuilder w = new StringBuilder(); for (var k : co.wants()) { if (w.length() > 0) w.append(", "); w.append(k.label); }
            c.putString("wants", w.toString());
            c.putString("grade", co.minGrade() < 0 ? "Any grade" : co.minGrade() == 0 ? "Grade 0 only" : "Grade " + co.minGrade() + " or better");
            c.putBoolean("war", Trade.atWar(co.nation())); c.putInt("standing", st);
            c.putString("side", net.indcomplex.factions.Sides.stage(p, co.nation()) >= net.indcomplex.factions.Sides.SANCTIONS ? "Sanctions: they buy nothing from you. See Nations, Sides." : "");   // 043 sides
            ListTag os = new ListTag();
            for (Trade.Order o : Trade.orders(p, d, co, day, st)) {
                CompoundTag x = new CompoundTag();
                Trade.Offer of = Trade.offer(p, co, o);
                x.putInt("idx", o.idx()); x.putString("name", o.name()); x.putInt("qty", o.qty()); x.putInt("rem", o.remaining()); x.putLong("unit", o.unit()); x.putBoolean("prem", o.premium());
                x.putInt("have", of.qty()); x.putLong("value", of.value()); x.putString("warn", Trade.warning(p, co, o.item(), of.qty() > 0 ? of.value() : o.unit()));
                os.add(x);
            }
            c.put("orders", os);
            cs.add(c);
        }
        t.put("cos", cs);
        ListTag of = new ListTag();
        for (Runs.Offer o : Runs.offers(p.serverLevel(), day)) {
            CompoundTag x = new CompoundTag();
            x.putString("key", o.key()); x.putString("src", o.source()); x.putString("buyer", Nation.get(o.buyer()).name()); x.putString("goods", Runs.goodsText(o.goods()));
            x.putInt("crate", o.crateReward()); x.putInt("own", o.ownReward()); x.putBoolean("night", o.night()); x.putBoolean("war", Trade.atWar(o.buyer()));
            boolean taken = pd.done.contains(o.key()); for (var a : pd.active) if (a.key.equals(o.key())) taken = true;
            x.putBoolean("taken", taken);
            of.add(x);
        }
        t.put("offers", of);
        ListTag ac = new ListTag();
        for (var r : pd.active) {
            CompoundTag x = new CompoundTag();
            x.putString("key", r.key); x.putString("buyer", Nation.get(r.side).name()); x.putString("mode", r.mode); x.putInt("x", r.x); x.putInt("z", r.z); x.putInt("reward", r.reward);
            x.putInt("secs", (int) Math.max(0, (r.deadline - now) / 20)); x.putBoolean("night", r.night);
            x.putInt("chance", (int) Math.round(Runs.catchChance(p, pd, r, 0, null) * 100));
            ac.add(x);
        }
        t.put("active", ac);
        return t;
    }

    // ------------------------------------------------------------------ actions (screen and command share these)
    static void act(ServerPlayer p, String action, String arg) {
        ArmsData d = ArmsData.get(p.server);
        String msg;
        switch (action) {
            case "sell" -> { if (!atCounter(p)) { msg = "Walk up to a company's sales officer to sell."; break; } String[] a = arg.split(":"); msg = a.length < 2 ? "?" : Trade.sell(p, d, a[0], Integer.parseInt(a[1])); }
            case "run" -> { int i = arg.lastIndexOf(':'); msg = i < 0 ? "?" : Runs.accept(p, d, arg.substring(0, i), arg.substring(i + 1)); }
            case "cancel" -> msg = Runs.cancel(p, d, arg);
            case "refresh" -> msg = "";
            case "open" -> { open(p, "", arg.isEmpty() ? "buy" : arg); return; }
            default -> { return; }
        }
        push(p, msg);
        if (!msg.isEmpty()) p.sendSystemMessage(Component.literal("[Defense] " + msg).withStyle(ChatFormatting.GOLD));
    }

    // ------------------------------------------------------------------ commands
    private static void commands(RegisterCommandsEvent e) {
        var root = Commands.literal("indcarms");
        root.then(Commands.literal("open").executes(c -> { open(c.getSource().getPlayerOrException(), "", "buy"); return 1; }));
        root.then(Commands.literal("sell").then(Commands.argument("co", StringArgumentType.word()).then(Commands.argument("idx", IntegerArgumentType.integer(0, 9)).executes(c -> {
            act(c.getSource().getPlayerOrException(), "sell", StringArgumentType.getString(c, "co") + ":" + IntegerArgumentType.getInteger(c, "idx")); return 1; }))));
        root.then(Commands.literal("run").then(Commands.argument("key", StringArgumentType.word()).then(Commands.argument("mode", StringArgumentType.word()).executes(c -> {
            act(c.getSource().getPlayerOrException(), "run", StringArgumentType.getString(c, "key") + ":" + StringArgumentType.getString(c, "mode")); return 1; }))));
        root.then(Commands.literal("status").executes(c -> { status(c.getSource().getPlayerOrException(), c.getSource()::sendSuccess); return 1; }));
        root.then(Commands.literal("check").requires(s -> s.hasPermission(2)).executes(c -> { ArmsCheck.run(c.getSource().getPlayer() != null ? c.getSource().getPlayer() : net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(c.getSource().getLevel()), c.getSource()); return 1; }));
        root.then(Commands.literal("office").requires(s -> s.hasPermission(2)).then(Commands.argument("nation", StringArgumentType.word()).executes(c -> placeOffice(c.getSource(), StringArgumentType.getString(c, "nation"), 0))
                .then(Commands.argument("rot", IntegerArgumentType.integer(0, 3)).executes(c -> placeOffice(c.getSource(), StringArgumentType.getString(c, "nation"), IntegerArgumentType.getInteger(c, "rot"))))));
        // ten sample offers (today's, then tomorrow's) with distance and pay; works from the console
        root.then(Commands.literal("offers").requires(s -> s.hasPermission(2)).executes(c -> {
            var lv = c.getSource().getServer().overworld(); long day = net.indcomplex.core.Days.of(lv); int n = 0;
            for (long dd = day; dd < day + 2; dd++) for (Runs.Offer o : Runs.offers(lv, dd)) {
                if (n++ >= 10) break;
                String line = o.key() + " " + Nation.get(o.buyer()).name() + (Trade.atWar(o.buyer()) ? " WAR" : "") + ": " + Runs.goodsText(o.goods()) + " | goods $" + o.value()
                        + " | drop " + o.x() + "," + o.z() + " " + Math.round(Runs.dropDistance(lv, o.x(), o.z())) + " blocks | crate $" + o.crateReward() + " own $" + o.ownReward() + (o.night() ? " night" : "");
                c.getSource().sendSuccess(() -> Component.literal(line), false);
            }
            return n;
        }));
        // test helpers (op only)
        root.then(Commands.literal("visit").requires(s -> s.hasPermission(2)).then(Commands.argument("co", StringArgumentType.word()).executes(c -> {
            var p = c.getSource().getPlayerOrException(); COUNTER.put(p.getUUID(), new long[]{p.serverLevel().getGameTime(), p.getBlockX(), p.getBlockZ()}); open(p, StringArgumentType.getString(c, "co"), "buy"); return 1; })));
        root.then(Commands.literal("underground").requires(s -> s.hasPermission(2)).executes(c -> { Hooks.openService(c.getSource().getPlayerOrException(), "arms_underground", true); return 1; }));
        root.then(Commands.literal("force").requires(s -> s.hasPermission(2)).then(Commands.argument("what", StringArgumentType.word()).executes(c -> {
            String w = StringArgumentType.getString(c, "what"); Runs.forceRoll = w.equals("caught") ? Double.valueOf(0.0) : w.equals("safe") ? Double.valueOf(0.999) : null; c.getSource().sendSuccess(() -> Component.literal("forced roll: " + w), false); return 1; })));
        root.then(Commands.literal("runfirst").requires(s -> s.hasPermission(2)).then(Commands.argument("mode", StringArgumentType.word()).executes(c -> {
            var p = c.getSource().getPlayerOrException(); var o = Runs.offers(p.serverLevel(), net.indcomplex.core.Days.of(p.serverLevel()));
            String m = ""; for (var of : o) { m = Runs.accept(p, ArmsData.get(p.server), of.key(), StringArgumentType.getString(c, "mode")); if (!m.startsWith("You already took")) break; } final String mm = m; c.getSource().sendSuccess(() -> Component.literal(mm), false); return 1; })));
        root.then(Commands.literal("stock").requires(s -> s.hasPermission(2)).executes(c -> {
            var p = c.getSource().getPlayerOrException(); var o = Runs.offers(p.serverLevel(), net.indcomplex.core.Days.of(p.serverLevel())).get(0);
            for (String g : o.goods()) { String[] a = g.split("\\|"); var it = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(a[0])); int n = Integer.parseInt(a[1]);
                while (n > 0) { int k = Math.min(n, it.getDefaultMaxStackSize()); p.getInventory().add(new net.minecraft.world.item.ItemStack(it, k)); n -= k; } }
            c.getSource().sendSuccess(() -> Component.literal("stocked: " + Runs.goodsText(o.goods())), false); return 1; }));
        root.then(Commands.literal("goto").requires(s -> s.hasPermission(2)).executes(c -> {
            var p = c.getSource().getPlayerOrException(); var pd = ArmsData.get(p.server).of(p.getUUID());
            if (pd.active.isEmpty()) { c.getSource().sendFailure(Component.literal("no active run")); return 0; }
            var r = pd.active.get(0); var lv = p.serverLevel(); lv.getChunk(r.x >> 4, r.z >> 4);
            int y = lv.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, r.x, r.z);
            p.teleportTo(r.x + 0.5, y, r.z + 0.5); return 1; }));
        root.then(Commands.literal("sim").requires(s -> s.hasPermission(2)).then(Commands.argument("what", StringArgumentType.word()).executes(c -> { ArmsCheck.sim(c.getSource(), StringArgumentType.getString(c, "what")); return 1; })));
        e.getDispatcher().register(root);
    }

    static void status(ServerPlayer p, java.util.function.BiConsumer<java.util.function.Supplier<Component>, Boolean> out) {
        ArmsData d = ArmsData.get(p.server); ArmsData.P pd = d.of(p.getUUID());
        long day = net.indcomplex.core.Days.of(p.serverLevel()), now = p.serverLevel().getGameTime();
        out.accept(() -> Component.literal("Heat " + Math.round(pd.heat(now)) + "/100, open sales $" + pd.openSold + ", runs ok " + pd.runsOk + " caught " + pd.runsCaught), false);
        for (Runs.Offer o : Runs.offers(p.serverLevel(), day)) out.accept(() -> Component.literal(o.key() + " -> " + Nation.get(o.buyer()).name() + ": " + Runs.goodsText(o.goods()) + " crate $" + o.crateReward() + " own $" + o.ownReward() + (o.night() ? " night" : "")), false);
        for (DefCo.Co co : DefCo.ALL.values()) {
            if (!DefCo.live(co)) continue;
            int st = Trade.standing(p, co.nation());
            for (Trade.Order o : Trade.orders(p, d, co, day, st)) {
                Trade.Offer of = Trade.offer(p, co, o);
                out.accept(() -> Component.literal(co.id() + " #" + o.idx() + " " + o.remaining() + "/" + o.qty() + " " + o.name() + " @$" + o.unit() + " have " + of.qty() + (Trade.atWar(co.nation()) ? " WAR " + Trade.warning(p, co, o.item(), Math.max(of.value(), o.unit())) : "")), false);
            }
        }
    }
}
