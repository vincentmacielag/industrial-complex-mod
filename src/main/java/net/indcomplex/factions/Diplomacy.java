/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.factions;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Quartermaster diplomacy: standing, daily supply/arms/war contracts, naval war contracts, and gun-running (smuggling). */
public final class Diplomacy {
    private Diplomacy() {}

    public record StatePayload(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<StatePayload> TYPE = new Type<>(Reg.id("fac_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, StatePayload> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, StatePayload::tag, StatePayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record ActPayload(String action, int arg) implements CustomPacketPayload {
        public static final Type<ActPayload> TYPE = new Type<>(Reg.id("fac_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ActPayload> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, ActPayload::action, ByteBufCodecs.VAR_INT, ActPayload::arg, ActPayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private static final Map<UUID, String> CTX = new ConcurrentHashMap<>();
    /** Active naval contract per player: client nation, enemy nation, ships left, reward. */
    private record Naval(String client, String enemy, int left, int reward) {}
    private static final Map<UUID, Naval> NAVAL = new ConcurrentHashMap<>();
    private static final Set<UUID> NAVAL_DONE = ConcurrentHashMap.newKeySet();

    static void init(IEventBus modBus) {
        modBus.addListener(Diplomacy::register);
        Embassy.init(modBus);
        for (Nation n : Nation.list()) Hooks.services.put(n.id(), p -> open(p, n.id()));
    }

    private static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(StatePayload.TYPE, StatePayload.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.factions.FactionsClient.state(p.tag())));
        r.playToServer(ActPayload.TYPE, ActPayload.CODEC, (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> act(sp, p.action(), p.arg())); });
    }

    // ------------------------------------------------------------------ contracts
    record Contract(String kind, String item, int count, int reward, boolean war, String enemy, int standing) {}

    private static boolean exists(String id) { return BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(id)); }
    private static String pick(Random r, String... ids) { List<String> ok = new ArrayList<>(); for (String s : ids) if (exists(s)) ok.add(s); return ok.isEmpty() ? "minecraft:iron_ingot" : ok.get(r.nextInt(ok.size())); }
    private static String pickAllowed(net.minecraft.server.MinecraftServer sv, String nation, Random r, String... ids) {
        List<String> ok = new ArrayList<>();
        for (String s : ids) if (exists(s) && Sides.allowsItem(sv, nation, s)) ok.add(s);
        return ok.isEmpty() ? "minecraft:iron_ingot" : ok.get(r.nextInt(ok.size()));
    }
    public static int unit(String id) {
        String p = id.substring(id.indexOf(':') + 1);
        if (p.contains("ammo") || p.contains("shells")) return 9;
        if (p.contains("rpg") || p.contains("launcher") || p.contains("missile")) return 1800;
        if (p.contains("grenade")) return 140;
        if (p.contains("sniper") || p.contains("lmg") || p.contains("assault") || p.contains("rail")) return 900;
        if (p.contains("rifle") || p.contains("carbine") || p.contains("shotgun") || p.contains("pistol") || p.contains("smg")) return 480;
        if (p.contains("ammo") || p.contains("shells")) return 9;
        if (p.contains("plate")) return 70;
        if (p.contains("steel")) return 30;
        return 14;
    }
    private static final String[] GUNS = {"indcomplex:service_pistol", "indcomplex:carbine", "indcomplex:battle_rifle", "indcomplex:shotgun", "indcomplex:rail_rifle", "indcomplex:rpg_launcher", "indcomplex:frag_grenade", "indcomplex:smg", "indcomplex:assault_rifle", "indcomplex:sniper_rifle", "indcomplex:lmg"};
    private static final String[] AMMO = {"indcomplex:pistol_ammo", "indcomplex:rifle_ammo", "indcomplex:shotgun_shells"};

    static List<Contract> contracts(ServerPlayer p, String nation) {
        long day = net.indcomplex.core.Days.of(p.serverLevel());
        Random r = new Random(day * 7919L + nation.hashCode());
        FactionData d = Factions.data(p.server);
        List<Contract> out = new ArrayList<>();
        String enemy = d.enemyOf(nation);
        boolean war = !enemy.isEmpty();
        String[] supply = switch (nation) {
            case "ostrand" -> new String[]{"indcomplex:steel_ingot", "minecraft:coal", "minecraft:iron_ingot"};
            case "valemont" -> new String[]{"indcomplex:aluminum_ingot", "minecraft:copper_ingot", "minecraft:glass"};
            case "ironhaven" -> new String[]{"indcomplex:steel_plate", "indcomplex:steel_ingot", "minecraft:deepslate"};
            case "brinehold" -> new String[]{"minecraft:gold_ingot", "minecraft:spruce_planks", "minecraft:iron_ingot"};
            case "saltmarsh" -> new String[]{"minecraft:mangrove_planks", "minecraft:iron_ingot", "minecraft:kelp"};
            case "red_mesa" -> new String[]{"minecraft:gold_ingot", "minecraft:terracotta", "minecraft:copper_ingot"};
            case "tarnfell", "kaldera", "sunreach" -> NewNations.supply(nation);
            default -> new String[]{"minecraft:oak_log", "minecraft:bamboo", "indcomplex:nickel_ingot"};
        };
        for (int i = 0; i < 2; i++) {
            String it = pick(r, supply); int n = 16 + r.nextInt(5) * 8;
            out.add(new Contract("supply", it, n, 900 + (int) (n * unit(it) * 1.3), false, "", 3));
        }
        String gun = pickAllowed(p.server, nation, r, GUNS); int gn = gun.contains("grenade") ? 8 : 2 + r.nextInt(3);
        out.add(new Contract("arms", gun, gn, 2500 + (int) (gn * unit(gun) * 1.35), false, "", 4));
        String am = pickAllowed(p.server, nation, r, AMMO); int an = 64 + 32 * r.nextInt(3);
        out.add(new Contract("arms", am, an, 2500 + (int) (an * unit(am) * 1.4), false, "", 3));
        if (Embassy.isCitizen(p, nation)) {
            for (int i = 0; i < 2; i++) { String it = pick(r, supply); int n = 24 + r.nextInt(5) * 8; out.add(new Contract("citizen", it, n, 1500 + (int) (n * unit(it) * 1.6), false, "", 3)); }
        }
        if (war) {
            String wg = pickAllowed(p.server, nation, r, GUNS); int wn = 4 + r.nextInt(4);
            out.add(new Contract("war", wg, wn, 6000 + (int) (wn * unit(wg) * 2.2), true, enemy, 8));
            String wa = pickAllowed(p.server, nation, r, AMMO); int wc = 128 + 64 * r.nextInt(3);
            out.add(new Contract("war", wa, wc, 6000 + (int) (wc * unit(wa) * 2.2), true, enemy, 6));
        }
        if (Sides.friend(p, nation) >= 2 && !nation.equals("sunreach")) {   // 043 sides: one big order a day for a partner of this side, never paying what a shop asks for the goods
            String ag = pickAllowed(p.server, nation, r, GUNS); int an2 = ag.contains("grenade") ? 24 : 8 + r.nextInt(5);
            out.add(new Contract("ally", ag, an2, 2500 + (int) (an2 * Math.min(unit(ag) * 1.35, net.indcomplex.economy.PriceRules.cap(ag, day))), false, "", 5));
        }
        return out;
    }

    // 043 sides: below
    /** The day's mark for a delivered contract. The partner order has its own, because a war may start above it in the list. */
    private static String mark(String nation, long day, Contract c, int i) { return "c:" + nation + ":" + day + ":" + (c.kind().equals("ally") ? "ally" : i); }
    /** What this contract pays this player: the screen and the payment both ask here. */
    static int payOf(ServerPlayer p, String nation, Contract c) {
        double lead = "valemont".equals(nation) && !c.kind().equals("ally") ? 1.08 : 1.0;   // 043 sides: Western leader pays best
        double v = c.reward() * lead * (1 + Factions.data(p.server).getStanding(p.getUUID(), nation) / 200.0) * Embassy.payMul(p, nation) * Sides.pay(p, nation);
        if (c.kind().equals("ally")) v = Math.min(v, 2500 + c.count() * net.indcomplex.economy.PriceRules.cap(c.item(), net.indcomplex.core.Days.of(p.serverLevel())));
        return (int) v;
    }
    private static boolean arms(Contract c) { return c.kind().equals("arms") || c.kind().equals("war") || c.kind().equals("ally"); }

    static int count(ServerPlayer p, String id) {
        Item it = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
        int n = 0; for (ItemStack s : p.getInventory().items) if (s.is(it)) n += s.getCount();
        return n;
    }
    static void take(ServerPlayer p, String id, int n) {
        Item it = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
        for (ItemStack s : p.getInventory().items) { if (n <= 0) break; if (s.is(it)) { int k = Math.min(n, s.getCount()); s.shrink(k); n -= k; } }
    }

    // ------------------------------------------------------------------ smuggling
    private static boolean smuggler(String nation) { return nation.equals("red_mesa") || nation.equals("brinehold") || nation.equals("saltmarsh"); }
    private static String smuggleDest(ServerPlayer p, String from) {
        long day = net.indcomplex.core.Days.of(p.serverLevel());
        Random r = new Random(day * 31L + from.hashCode());
        List<String> c = new ArrayList<>();
        for (Nation n : Nation.list()) if (!n.id().equals(from) && !n.id().equals("red_mesa") || from.equals("saltmarsh") && n.id().equals("red_mesa")) c.add(n.id());
        c.remove(from);
        return c.get(r.nextInt(c.size()));
    }

    // ------------------------------------------------------------------ open / actions
    public static void open(ServerPlayer p, String nation) {
        Nation n = Nation.get(nation);
        if (n == null) return;
        CTX.put(p.getUUID(), nation);
        send(p, nation, true, "");
    }

    static void send(ServerPlayer p, String nation, boolean open, String msg) {
        FactionData d = Factions.data(p.server);
        CompoundTag t = new CompoundTag();
        t.putBoolean("open", open);
        t.putString("nation", nation);
        t.putInt("sideBloc", Sides.bloc(p.server, nation));
        t.putString("sideLabel", Sides.allianceLabel(p.server, nation));
        t.putString("msg", msg);
        t.putLong("balance", Hooks.balance.balance(p));
        ListTag st = new ListTag();
        for (Nation n : Nation.list()) {
            CompoundTag c = new CompoundTag();
            c.putString("id", n.id()); c.putString("name", n.name()); c.putInt("v", d.getStanding(p.getUUID(), n.id())); c.putInt("color", Hooks.factionColor.argb(n.id()));
            st.add(c);
        }
        t.put("standing", st);
        if (d.atWar()) t.putString("war", Nation.get(d.warA).name() + " vs " + Nation.get(d.warB).name());
        ListTag cl = new ListTag();
        int i = 0;
        for (Contract c : contracts(p, nation)) {
            CompoundTag x = new CompoundTag();
            x.putString("kind", c.kind()); x.putString("item", c.item()); x.putInt("count", c.count()); x.putInt("reward", payOf(p, nation, c));
            x.putString("shut", Sides.shut(Sides.stage(p, nation), c.kind(), i)); if (arms(c)) x.putString("warn", Sides.warning(p, nation, payOf(p, nation, c)));   // 043 sides
           
            x.putInt("have", count(p, c.item())); x.putBoolean("done", d.done.getOrDefault(p.getUUID(), Set.of()).contains(mark(nation, net.indcomplex.core.Days.of(p.serverLevel()), c, i)));
            Item it = BuiltInRegistries.ITEM.get(ResourceLocation.parse(c.item()));
            x.putString("name", new ItemStack(it).getHoverName().getString());
            if (!c.enemy().isEmpty()) x.putString("enemy", Nation.get(c.enemy()).name());
            cl.add(x); i++;
        }
        t.put("contracts", cl);
        // naval war contract
        Nation nn = Nation.get(nation);
        String enemy = d.enemyOf(nation);
        boolean navalWar = !enemy.isEmpty() && nn.coastal() && Nation.get(enemy).coastal();
        t.putBoolean("navalOffer", navalWar && Sides.stage(p, nation) < Sides.ARMS_SHUT && !NAVAL.containsKey(p.getUUID()));
        if (navalWar) t.putString("navalEnemy", Nation.get(enemy).name());
        Naval nv = NAVAL.get(p.getUUID());
        if (nv != null) t.putString("navalActive", "Sink " + nv.left() + " " + Nation.get(nv.enemy()).adjective() + " warships for " + Nation.get(nv.client()).name() + " ($" + nv.reward() + ")");
        // smuggling
        t.putBoolean("smuggleOffer", smuggler(nation));
        if (smuggler(nation)) { String dest = smuggleDest(p, nation); t.putString("smuggleDest", Nation.get(dest).name()); }
        ItemStack crate = CrateItem.carrying(p);
        if (crate != null) {
            CompoundTag ct = CrateItem.tag(crate);
            t.putString("crateDest", ct.getString("dest"));
            t.putString("crateDestName", Nation.get(ct.getString("dest")) == null ? "?" : Nation.get(ct.getString("dest")).name());
            t.putBoolean("crateHere", ct.getString("dest").equals(nation));
            t.putLong("crateLeft", Math.max(0, net.indcomplex.manage.AwayClock.crateDeadline(p, ct) - p.serverLevel().getGameTime()) / 20);
        }
        Embassy.state(p, nation, t);
        PacketDistributor.sendToPlayer(p, new StatePayload(t));
    }

    private static void act(ServerPlayer p, String action, int arg) {
        String nation = CTX.get(p.getUUID());
        if (nation == null || Nation.get(nation) == null) return;
        FactionData d = Factions.data(p.server);
        String msg = "";
        long day = net.indcomplex.core.Days.of(p.serverLevel());
        switch (action) {
            case "close" -> { CTX.remove(p.getUUID()); return; }
            case "market" -> { Factions.openMarket(p, nation); return; }
            case "gift" -> {
                if (Sides.noGifts(p, nation)) msg = Sides.NO_GIFTS;   // 043 sides
                else if (Embassy.giftsLeft(p, nation) <= 0) msg = "They have accepted enough gifts today.";
                else if (Hooks.charge.charge(p, 250, "Gift to " + Nation.get(nation).name())) { Embassy.giftUsed(p, nation); Factions.addStanding(p, nation, 5, "Gift"); msg = "The quartermaster accepts your gift."; }
                else msg = "You can't afford a $250 gift.";
            }
            case "deliver" -> {
                List<Contract> cs = contracts(p, nation);
                if (arg < 0 || arg >= cs.size()) return;
                Contract c = cs.get(arg);
                String key = mark(nation, day, c, arg);
                Set<String> done = d.done.computeIfAbsent(p.getUUID(), k -> new HashSet<>());
                if (done.contains(key)) msg = "Already fulfilled today.";
                else if (Factions.provokedPublic(p, nation)) msg = "They won't deal with you.";
                else if (d.getStanding(p.getUUID(), nation) < -40) msg = "Standing too low for contracts.";
                else if (nation.equals("sunreach") && c.kind().equals("war")) msg = "Sunreach does not pay for war.";
                else if (Diplo.sanctioned(p, nation) != null) msg = "Sanctions: they won't sign with friends of " + Nation.get(Diplo.sanctioned(p, nation)).name() + ".";
                else if (!Sides.shut(Sides.stage(p, nation), c.kind(), arg).isEmpty()) msg = Sides.shut(Sides.stage(p, nation), c.kind(), arg);   // 043 sides
                else if (count(p, c.item()) < c.count()) msg = "You need " + c.count() + " of that.";
                else {
                    take(p, c.item(), c.count());
                    int reward = payOf(p, nation, c);
                    Hooks.deposit.deposit(p, reward, "Contract: " + Nation.get(nation).name());
                    done.add(key); d.setDirty();
                    Factions.addStanding(p, nation, c.standing(), "Contract");
                    if (arms(c)) Sides.arms(p, nation, reward, "Arms contract for " + Nation.shortName(nation)); else Sides.civil(p, nation, reward);   // 043 sides
                    msg = "Paid $" + reward + ".";
                }
            }
            case "naval" -> {
                String enemy = d.enemyOf(nation);
                if (enemy.isEmpty() || Sides.stage(p, nation) >= Sides.ARMS_SHUT || NAVAL.containsKey(p.getUUID())) return;
                int n = 3 + new Random(day + nation.hashCode()).nextInt(3);
                NAVAL.put(p.getUUID(), new Naval(nation, enemy, n, n * 2500));
                msg = "Sink " + n + " " + Nation.get(enemy).adjective() + " warships.";
            }
            case "smuggle" -> {
                if (!smuggler(nation)) return;
                if (CrateItem.carrying(p) != null) msg = "You already carry a crate.";
                else if (d.getStanding(p.getUUID(), nation) < -60) msg = "They don't trust you with cargo.";
                else {
                    String dest = smuggleDest(p, nation);
                    FactionData.Site cap = d.capital(dest);
                    long dl = p.serverLevel().getGameTime() + 20L * 60 * 25;
                    int reward = 1200 + new Random(day + dest.hashCode()).nextInt(1800);
                    ItemStack cr = CrateItem.make(dest, cap == null ? 0 : cap.x(), cap == null ? 0 : cap.z(), dl, reward, nation);
                    CompoundTag st = CrateItem.tag(cr); net.indcomplex.manage.AwayClock.stamp(p, st); cr.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(st));
                    if (!p.getInventory().add(cr)) p.drop(cr, false);
                    msg = "Deliver the crate to " + Nation.get(dest).name() + (cap == null ? "" : " (" + cap.x() + ", " + cap.z() + ")") + " within 25 minutes.";
                }
            }
            case "deliver_crate" -> {
                ItemStack cr = CrateItem.carrying(p);
                if (cr == null) { msg = "You have no crate."; break; }
                var t = CrateItem.tag(cr);
                if (!t.getString("dest").equals(nation)) msg = "Wrong buyer.";
                else if (p.serverLevel().getGameTime() > net.indcomplex.manage.AwayClock.crateDeadline(p, t)) { cr.shrink(1); msg = "Too late - they no longer want it."; Factions.addStanding(p, t.getString("from"), -3, "Late delivery"); }
                else {
                    cr.shrink(1);
                    Hooks.deposit.deposit(p, t.getInt("reward"), "Contraband delivery");
                    Factions.addStanding(p, nation, 10, "Took delivery");
                    for (String en : Nation.get(nation).rivals()) Factions.addStanding(p, en, -8, "Armed their enemy");
                    Factions.addStanding(p, t.getString("from"), 4, "Smuggling");
                    if (Sides.on()) {
                        int b = Sides.bloc(p.server, nation);
                        if (b != 0) Sides.move(p.server, Sides.who(p), b * 0.8, "Smuggled arms for " + Nation.shortName(nation));
                        net.indcomplex.war.Campaign.sold(p.server, Sides.who(p), nation);
                    }
                    Embassy.favourDelivered(p, t);
                    msg = "Delivered. Paid $" + t.getInt("reward") + ".";
                }
            }
            default -> { String em = Embassy.act(p, nation, action, arg); if (em == null) return; msg = em; }
        }
        send(p, nation, false, msg);
    }

    /** Called by Factions when a warship of `faction` is sunk by `killer`. */
    static void sunk(ServerPlayer killer, String faction) {
        Naval n = NAVAL.get(killer.getUUID());
        if (n == null || !n.enemy().equals(faction)) return;
        if (n.left() <= 1) {
            NAVAL.remove(killer.getUUID());
            Hooks.deposit.deposit(killer, n.reward(), "Naval contract");
            Factions.addStanding(killer, n.client(), 10, "Naval contract");
            Factions.addStanding(killer, n.enemy(), -6, "Sank their fleet");
            killer.sendSystemMessage(Component.literal("Naval contract complete: $" + n.reward()).withStyle(ChatFormatting.GREEN));
        } else {
            NAVAL.put(killer.getUUID(), new Naval(n.client(), n.enemy(), n.left() - 1, n.reward()));
            killer.displayClientMessage(Component.literal((n.left() - 1) + " enemy ships left for the contract."), true);
        }
    }
}
