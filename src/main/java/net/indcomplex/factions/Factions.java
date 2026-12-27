/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.factions;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Companies;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.*;

/** Nations module: seven nations with capitals + outposts, soldiers, standing, wars (land + naval), gun running. */
public final class Factions {
    private Factions() {}

    public static DeferredHolder<EntityType<?>, EntityType<Soldier>> SOLDIER;
    public static DeferredItem<CrateItem> CRATE;
    public static DeferredBlock<ShoreBattery> BATTERY;
    public static DeferredBlock<ShoreBatteryPart> BATTERY_PART;
    public static DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>, net.minecraft.world.level.block.entity.BlockEntityType<ShoreBatteryBE>> BATTERY_BE;

    record Job(String nation, String kind, int cx, int cz, Integer baseY, String name) {}
    private static final Deque<Job> QUEUE = new ArrayDeque<>();
    private static int gateSince = -1;
    private static final Map<UUID, String> LAST_TERRITORY = new HashMap<>();
    private static final Map<String, Long> PROVOKED = new HashMap<>();
    private static final List<UUID> FLEET = new ArrayList<>();
    private static final Random RNG = new Random();
    private static long squadCooldown, battleAt;
    static FactionData lastData;

    public static void init(IEventBus modBus) {
        Hooks.addStanding = Factions::addStanding;
        Diplo.init(modBus);
        ModLoadingContext.get().getActiveContainer().registerConfig(ModConfig.Type.COMMON, FactionConfig.SPEC, "indcomplex-factions.toml");
        SOLDIER = Reg.ENTITIES.register("faction_soldier", () -> EntityType.Builder.<Soldier>of(Soldier::new, MobCategory.MISC)
                .sized(0.6f, 1.95f).clientTrackingRange(10).build("faction_soldier"));
        CRATE = Reg.item("contraband_crate", CrateItem::new, Reg.Tab.ECONOMY);
        BATTERY = Reg.BLOCKS.register("shore_battery", () -> new ShoreBattery(BlockBehaviour.Properties.of().strength(6f, 20f).noOcclusion()
                .sound(net.minecraft.world.level.block.SoundType.METAL)));
        BATTERY_PART = Reg.BLOCKS.register("shore_battery_part", () -> new ShoreBatteryPart(BlockBehaviour.Properties.of().strength(6f, 20f).noOcclusion()
                .sound(net.minecraft.world.level.block.SoundType.METAL)));
        BATTERY_BE = Reg.BLOCK_ENTITIES.register("shore_battery", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(ShoreBatteryBE::new, BATTERY.get()).build(null));
        Reg.item("shore_battery", p -> new BlockItem(BATTERY.get(), p), Reg.Tab.DEFENSE);

        for (Nation n : Nation.list()) {
            Companies.register(n.id(), n.name(), Companies.Kind.FACTION, n.id().equals("red_mesa") || n.id().equals("brinehold") ? "exec" : "soldier", n.blurb());
            Shops.IN_PERSON_ONLY.add(n.id());
            Shops.SELLERS.put(n.id(), (id, day) -> sellFactor(n.id(), id, day) * Diplo.taxMul(n.id()));
            Shops.BUYERS.put(n.id(), (id, day) -> buyFactor(n.id(), id, day));
        }
        Hooks.standing = new Hooks.Standing() {
            @Override public int get(ServerPlayer p, String f) { return FactionData.get(p.server.overworld()).getStanding(p.getUUID(), f); }
            @Override public void add(ServerPlayer p, String f, int d, String why) { addStanding(p, f, d, why); }
        };
        Hooks.atWar = Factions::atWar;
        Hooks.spawnSoldier = (lv, pos, nat, rank) -> {
            if (Nation.get(nat) == null) return null;
            String role = switch (rank) { case "sergeant" -> "patrol"; case "officer" -> "officer"; case "marine" -> "marine"; default -> "trooper"; };
            return spawn(lv, nat, role, pos, pos, null, -1);
        };
        Hooks.nationAt = (lv, pos) -> lastData == null || net.indcomplex.moon2.Moon2.on() && (lv.dimension().equals(net.indcomplex.space.moon.MoonTravel.MOON) || lv.dimension().equals(net.indcomplex.space.moon.MoonTravel.ORBIT))
                ? null : lastData.territoryAt(pos.getX(), pos.getZ(), Hooks.townCenter.get(lv));
        for (Nation n : Nation.list()) for (var e : Towns.SHOP_NAMES.entrySet()) {
            String cid = n.id() + "_" + e.getKey();
            Companies.register(cid, n.adjective() + " " + e.getValue(), Companies.Kind.FACTION, "soldier", e.getValue());
            Shops.IN_PERSON_ONLY.add(cid);
            Shops.SELLERS.put(cid, (id, day) -> shopFactor(n.id(), e.getKey(), id, day, true) * Diplo.taxMul(n.id()));
            Shops.BUYERS.put(cid, (id, day) -> shopFactor(n.id(), e.getKey(), id, day, false));
        }
        Hooks.factionColor = f -> { Nation n = Nation.get(f); return n == null || n.color().getColor() == null ? 0xFFFFFFFF : 0xFF000000 | n.color().getColor(); };
        Hooks.shipSunk.add(Factions::shipSunk);
        Hooks.rumorSources.add((lv, near, pl) -> {
            List<Hooks.Rumor> out = new ArrayList<>();
            if (lastData == null) return out;
            for (FactionData.Site s : lastData.sites) if (s.capital() && out.size() < 1 && RNG.nextInt(3) == 0)
                out.add(new Hooks.Rumor("The " + Nation.get(s.nation()).name() + " capital lies near " + s.x() + ", " + s.z() + ".", new BlockPos(s.x(), s.y(), s.z()), 200));
            out.add(new Hooks.Rumor("Red Mesa pays top dollar for ammunition, no questions asked.", null, 0));
            for (Nation a : Nation.list()) for (Nation b : Nation.list()) if (a.id().compareTo(b.id()) < 0 && Hooks.atWar.at(a.id(), b.id())) { out.add(new Hooks.Rumor(a.name() + " and " + b.name() + " are at war.", null, 0)); return out; }
            return out;
        });
        Hooks.vehicleStolen.add((lv, veh, fac, type, thief) -> {
            Nation n = Nation.get(fac);
            if (n == null || thief == null || net.indcomplex.underworld.Gang.is(veh)) return;
            int hit = type.equals("stealth_jet") || type.equals("tank") ? -80 : -60;
            addStanding(thief, fac, hit, "Stole a " + type);
            provoke(thief, fac, 12000);
            thief.sendSystemMessage(Component.literal(n.name() + " wants you dead for stealing their " + type.replace('_', ' ')).withStyle(ChatFormatting.RED));
        });
        Hooks.structureFinders.add((lv, from, r) -> {
            List<String> out = new ArrayList<>();
            for (FactionData.Site s : FactionData.get(lv.getServer().overworld()).sites) {
                double d = Math.sqrt(from.distSqr(new BlockPos(s.x(), from.getY(), s.z())));
                if (d <= r) { Nation n = Nation.get(s.nation()); out.add((n == null ? s.nation() : n.name()) + (s.capital() ? " capital" : " outpost") + " @ " + s.x() + " " + s.z() + " (" + (int) d + " m)"); }
            }
            return out;
        });
        Diplomacy.init(modBus);
        modBus.addListener((EntityAttributeCreationEvent e) -> e.put(SOLDIER.get(), Soldier.attributes().build()));
        NeoForge.EVENT_BUS.addListener(Factions::started);
        NeoForge.EVENT_BUS.addListener(Factions::tick);
        NeoForge.EVENT_BUS.addListener(Factions::commands);
        NeoForge.EVENT_BUS.addListener(Factions::broke);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { buildingJob = null; afterPlace = null; });
    }

    // ------------------------------------------------------------------ shop factors (item ids may or may not carry a namespace)
    private static boolean has(String id, String... k) { String p = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id; for (String s : k) if (p.contains(s)) return true; return false; }
    private static double sellFactor(String nation, String id, long day) {
        if (!Sides.allowsItem(nation, id) || !FactionDoctrine.allowsWeapon(nation, id)) return 0;   // 043 sides + doctrine: no lasers/top Western rail tech in Eastern shops
        if (has(id, "coastal_asm_launcher", "heavy_naval_radar")) return 0;   // high-tier coastal defense sold at Ironvale Defense dealer only
        double wob = 1 + 0.06 * Math.sin(day * 1.3 + nation.hashCode());
        return switch (nation) {
            case "ostrand" -> has(id, "steel", "iron", "coal", "brick", "concrete", "rifle", "carbine", "ammo") ? 0.85 * wob : 0;
            case "valemont" -> has(id, "aluminum", "alumin", "quartz", "glass", "prismarine", "pistol", "copper", "boat") ? 0.9 * wob : 0;
            case "red_mesa" -> has(id, "pistol", "rifle", "shotgun", "smg", "rpg", "grenade", "ammo", "shells", "carbine", "launcher", "rocket", "gold", "terracotta") ? 0.65 * wob : 0;
            case "ironhaven" -> has(id, "steel", "plate", "shell", "deepslate", "iron", "dark_oak", "cannon") ? 0.88 * wob : 0;
            case "brinehold" -> has(id, "rum", "gold", "pistol", "shotgun", "grenade", "ammo", "spruce", "jungle", "rope") ? 0.6 * wob : 0;
            case "saltmarsh" -> has(id, "mangrove", "mud", "rifle", "ammo", "pistol", "fish", "kelp", "boat") ? 0.75 * wob : 0;
            case "tarnfell", "kaldera", "sunreach" -> NewNations.sell(nation, id) * wob;
            default -> has(id, "log", "bamboo", "titanium", "nickel", "emerald", "jungle", "vine", "moss", "rifle", "ammo") ? 0.8 * wob : 0;
        };
    }
    public static final double BUY_CAP = 1.15;
    private static double buyFactor(String nation, String id, long day) { return Math.min(BUY_CAP, buyFactorRaw(nation, id, day)); }
    private static double buyFactorRaw(String nation, String id, long day) {
        if (!FactionDoctrine.allowsWeapon(nation, id)) return 0;
        double wob = 1 + 0.05 * Math.cos(day * 0.9 + nation.hashCode());
        Double nb = Hooks.nationBuys.get(id.contains(":") ? id.substring(id.indexOf(':') + 1) : id);
        if (nb != null) { boolean war = false; for (Nation o : Nation.list()) if (!o.id().equals(nation) && Hooks.atWar.at(nation, o.id())) war = true; return nb * wob * (war ? 1.15 : 1.0); }
        return switch (nation) {
            case "ostrand" -> has(id, "steel", "iron", "coal", "ammo", "rifle") ? 1.25 * wob : 0;
            case "valemont" -> has(id, "aluminum", "alumin", "copper", "ship", "titanium") ? 1.25 * wob : 0;
            case "red_mesa" -> has(id, "ammo", "rifle", "pistol", "shotgun", "rpg", "grenade", "gold", "diamond") ? 1.4 * wob : 0;
            case "ironhaven" -> has(id, "steel", "plate", "shell", "ship", "ammo", "inconel", "titanium") ? 1.35 * wob : 0;
            case "brinehold" -> has(id, "gold", "diamond", "emerald", "ammo", "rifle", "pistol", "crate", "cargo", "iron", "steel", "copper") ? 1.5 * wob : 0; // fences stolen cargo
            case "saltmarsh" -> has(id, "ammo", "rifle", "pistol", "gold", "mangrove", "steel", "iron") ? 1.3 * wob : 0;
            case "tarnfell", "kaldera", "sunreach" -> NewNations.buy(nation, id) * wob;
            default -> has(id, "ammo", "rifle", "steel", "iron", "inconel", "nickel") ? 1.2 * wob : 0;
        };
    }

    private static final String[][] SHOP_SELL = {
        {"general", "log,plank,stone,cobble,glass,torch,bread,coal,iron_ingot,string"}, {"food", "bread,apple,carrot,potato,beef,porkchop,cooked,wheat"},
        {"builders", "brick,plank,glass,concrete,stone,log,slab,terracotta,quartz"}, {"ore", "coal,raw_,_ore"}, {"tools", "pickaxe,shovel,_axe,tnt,lantern,rail"},
        {"fish", "cod,salmon,kelp,fishing_rod,boat"}, {"shipping", "crate"}, {"chandler", "boat,string,lantern,plank,barrel,rope,ship"},
        {"machines", "part,machine,motor,bearing,spindle,tool_"}, {"scrap", "scrap,nugget,iron_ingot,copper_ingot"}, {"metals", "ingot,plate,steel,aluminum,titanium,nickel,inconel"},
        {"seeds", "seed,wheat,carrot,potato,beetroot,sapling,bone_meal"}, {"farmstand", "bread,cooked,egg,milk,honey,apple,melon,pumpkin"},
        {"arms", "pistol,rifle,shotgun,smg,ammo,shells,grenade,carbine,rpg,launcher,sniper,lmg"}, {"fence", "crate"}, {"den", "gold_ingot,rum,tnt,ender,crate"}};
    private static final String[][] SHOP_BUY = {
        {"general", "raw_,ingot"}, {"food", "wheat,carrot,potato"}, {"builders", "brick,plank"}, {"ore", "raw_,_ore,coal,ingot,diamond,emerald,redstone,lapis"}, {"tools", "pickaxe"},
        {"fish", "cod,salmon,pufferfish,kelp"}, {"shipping", "crate,cargo,steel,plate,ingot"}, {"chandler", "boat,ship"}, {"machines", "part,machine"}, {"scrap", "scrap,nugget"},
        {"metals", "ingot,plate"}, {"seeds", "seed"}, {"farmstand", "wheat,egg,melon,pumpkin,milk"},
        {"arms", "pistol,rifle,shotgun,smg,ammo,shells,grenade,carbine,rpg,launcher,sniper,lmg"}, {"fence", "gold,diamond,emerald,crate,cargo,ingot,netherite"}, {"den", "gold,diamond"}};
    private static double shopFactor(String nation, String shop, String id, long day, boolean sell) {
        if (sell && !Sides.allowsItem(nation, id)) return 0;   // 043 sides: Eastern shops never sell lasers or Western rail weapons
        if (sell && has(id, "coastal_asm_launcher", "heavy_naval_radar")) return 0;
        String[][] tbl = sell ? SHOP_SELL : SHOP_BUY;
        for (String[] r : tbl) if (r[0].equals(shop)) {
            if (!has(id, r[1].split(","))) return 0;
            double sm, bm;
            switch (nation) { case "ostrand" -> { sm = .92; bm = 1.08; } case "valemont" -> { sm = 1.1; bm = 1.0; } case "red_mesa" -> { sm = .9; bm = .9; }
                case "verdant" -> { sm = .85; bm = 1.12; } case "ironhaven" -> { sm = .95; bm = 1.15; } case "brinehold" -> { sm = 1.0; bm = 1.2; } default -> { double[] nm = NewNations.shopMul(nation); sm = nm != null ? nm[0] : .8; bm = nm != null ? nm[1] : 1.0; } }
            double base = sell ? (shop.equals("scrap") ? 0.6 : 1.0) * sm : (shop.equals("fence") ? 1.6 : shop.equals("arms") ? 1.5 : shop.equals("ore") ? 1.3 : 1.15) * bm;
            double f = base * (1 + 0.05 * Math.sin(day * 1.1 + (nation + shop).hashCode()));
            return sell ? f : Math.min(BUY_CAP, f);
        }
        return 0;
    }
    static void openShop(ServerPlayer p, String nation, String company) {
        FactionData d = data(p.server);
        if (d.getStanding(p.getUUID(), nation) < -60) { p.sendSystemMessage(Component.literal("The shopkeeper won't serve you.").withStyle(ChatFormatting.RED)); return; }
        String sanc = Diplo.sanctioned(p, nation);
        if (sanc != null) { p.sendSystemMessage(Component.literal("Sanctions: " + Nation.get(nation).name() + " won't serve friends of " + Nation.get(sanc).name() + ".").withStyle(ChatFormatting.RED)); return; }
        if (company.endsWith("_arms") && Sides.stage(p, nation) >= Sides.ARMS_SHUT) { p.sendSystemMessage(Component.literal("The arms dealer sells nothing to someone who arms the other side. See Nations, Sides.").withStyle(ChatFormatting.RED)); return; }   // 043 sides
        Hooks.openMarket.open(p, company, true);
    }

    // ------------------------------------------------------------------ API used by Soldier / Diplomacy / ShoreBattery
    static FactionData data(MinecraftServer s) { return FactionData.get(s.overworld()); }
    public static boolean atWar(String a, String b) {
        if (!FactionConfig.WARS_ENABLED.get() || lastData == null || a == null || b == null) return false;
        return lastData.warBetween(a, b);
    }

    static void provoke(ServerPlayer p, String nation, long ticks) { PROVOKED.put(p.getUUID() + ":" + nation, (long) p.server.getTickCount() + Embassy.provokeTicks(p, nation, ticks)); }
    static boolean provoked(ServerPlayer p, String nation) { Long t = PROVOKED.get(p.getUUID() + ":" + nation); return t != null && t > p.server.getTickCount(); }

    static boolean hostileToBattery(ServerPlayer p, String nation) {
        if (net.indcomplex.rules.Rules.isSpared(p)) return false;
        return provoked(p, nation) || data(p.server).getStanding(p.getUUID(), nation) <= FactionConfig.HOSTILE_BELOW.get();
    }

    public static boolean enemy(Soldier s, ServerPlayer p) { return net.indcomplex.war.Director.warWith(p, s.nation()) || hostileTo(s, p); }
    static boolean hostileTo(Soldier s, ServerPlayer p) {
        if (!s.armed() || p.isCreative() || p.isSpectator() || !p.isAlive() || net.indcomplex.rules.Rules.isSpared(p)) return false;
        BlockPos town = Hooks.townCenter.get(p.serverLevel());
        long r = FactionConfig.SAFE_RADIUS.get();
        if (town != null && p.blockPosition().distSqr(new BlockPos(town.getX(), p.getBlockY(), town.getZ())) < r * r) return false;
        if (provoked(p, s.nation())) return true;
        if (p.level().dimension() == net.minecraft.world.level.Level.OVERWORLD) {
            var own = net.indcomplex.property.PropertyData.get(p.server.overworld()).claimAt(p.getBlockX(), p.getBlockZ());
            if (own != null && own.isMember(p.getUUID())) return false;
        }
        if (!FactionConfig.FACTIONS_HOSTILE.get()) return false;
        FactionData d = data(p.server);
        if (d.getStanding(p.getUUID(), s.nation()) >= Diplo.hostileBelow(s.nation())) return false;
        String terr = d.territoryAt(s.getBlockX(), s.getBlockZ(), town);
        return s.nation().equals(terr);
    }

    static void attacked(ServerPlayer p, Soldier s) { provoke(p, s.nation(), Diplo.provokeTicks(s.nation())); addStanding(p, s.nation(), -2, "Attacked a soldier"); }
    static void killed(ServerPlayer p, Soldier s) {
        provoke(p, s.nation(), 6000);
        addStanding(p, s.nation(), s.role().equals("merchant") || s.role().equals("officer") ? -15 : -6, "Killed a " + s.nationInfo().adjective() + " " + (s.role().equals("merchant") ? "trader" : "soldier"));
        for (String en : s.nationInfo().rivals()) if (Nation.get(en) != null && atWar(en, s.nation())) addStanding(p, en, 2, "Killed an enemy of " + Nation.get(en).name());
    }

    static void addStanding(ServerPlayer p, String nation, int delta, String why) {
        Nation n = Nation.get(nation);
        if (n == null && Diplo.isExtra(nation)) { Diplo.extraStanding(p, nation, delta, why); return; }
        if (n == null || delta == 0) return;
        FactionData d = data(p.server);
        int before = d.getStanding(p.getUUID(), nation), after = d.addStanding(p.getUUID(), nation, delta);
        Sides.felt(p, nation, delta, why);   // 043 sides: also when the standing is at its end already
        if (before == after) return;
        Diplo.reason(p, nation, delta, why);
        p.displayClientMessage(Component.literal(n.name() + " standing " + (delta > 0 ? "+" : "") + delta + " -> " + after + (why == null || why.isEmpty() ? "" : "  (" + why + ")"))
                .withStyle(delta > 0 ? ChatFormatting.GREEN : ChatFormatting.RED), true);
    }

    static boolean provokedPublic(ServerPlayer p, String n) { return provoked(p, n); }
    static void openDiplomacy(ServerPlayer p, String nation) { Diplomacy.open(p, nation); }
    static void openMarket(ServerPlayer p, String nation) {
        if (Sides.stage(p, nation) >= Sides.SANCTIONS) { p.sendSystemMessage(Component.literal("Sanctions: " + Nation.get(nation).name() + " does not trade with you. See Nations, Sides for the ways back.").withStyle(ChatFormatting.RED)); return; }   // 043 sides
        FactionData d = data(p.server);
        long day = net.indcomplex.core.Days.of(p.serverLevel());
        Set<String> done = d.done.computeIfAbsent(p.getUUID(), k -> new HashSet<>());
        if (done.add("trade:" + nation + ":" + day)) { d.setDirty(); addStanding(p, nation, 1, "Trade"); }
        Hooks.openMarket.open(p, nation, true);
    }

    private static void shipSunk(ServerLevel lv, String faction, String shipClass, ServerPlayer killer) {
        if (killer == null || faction == null || Nation.get(faction) == null) return;
        FactionData d = data(lv.getServer());
        d.done.computeIfAbsent(killer.getUUID(), k -> new HashSet<>()).add("sunk:" + faction + ":" + UUID.randomUUID());
        d.setDirty();
        addStanding(killer, faction, -4, "Sank a " + shipClass);
        for (String en : Nation.get(faction).rivals()) if (atWar(en, faction)) addStanding(killer, en, 3, "Sank an enemy " + shipClass);
        Diplomacy.sunk(killer, faction);
    }

    // ------------------------------------------------------------------ building
    static boolean isFlat(ServerLevel ow) { return ow.getChunkSource().getGenerator() instanceof net.minecraft.world.level.levelgen.FlatLevelSource; }

    private static void started(ServerStartedEvent e) {
        MinecraftServer s = e.getServer();
        ServerLevel ow = s.overworld();
        lastData = data(s);
        net.indcomplex.map.NationMap.mapMode = false;
        PLAN.clear(); QUEUE.clear(); gateSince = -1;
        if (lastData.built && !lastData.pending.isEmpty()) { restoreQueue(lastData); IndComplex.LOG.info("factions: resuming {} queued sites", QUEUE.size()); }
        if (!FactionConfig.BUILD_NATIONS.get() || lastData.built && !net.indcomplex.map.NationMap.active(ow) || isFlat(ow)) return;
        if (net.indcomplex.map.NationMap.active(ow)) { MapSites.start(s, ow); return; }
        BlockPos town = Hooks.townCenter.get(ow);
        double dist = FactionConfig.CAPITAL_DISTANCE.get();
        Map<String, Double> base = Map.of("ostrand", -90.0, "valemont", 0.0, "red_mesa", 90.0, "verdant", 180.0, "ironhaven", -45.0, "brinehold", 45.0, "saltmarsh", 135.0, "tarnfell", NewNations.bearing("tarnfell"), "kaldera", NewNations.bearing("kaldera"), "sunreach", NewNations.bearing("sunreach"));
        Map<String, String[]> want = Map.of("ostrand", new String[]{"snow", "taiga", "frozen", "grove", "peak", "ice"},
                "valemont", new String[]{"beach", "plains", "savanna"}, "red_mesa", new String[]{"badlands", "desert", "mesa"},
                "verdant", new String[]{"jungle", "bamboo", "forest"}, "ironhaven", new String[]{"stony_shore", "snowy_beach", "frozen", "taiga", "windswept", "stony"},
                "brinehold", new String[]{"beach", "warm", "lukewarm"}, "saltmarsh", new String[]{"mangrove", "swamp", "river"},
                "tarnfell", NewNations.biomes("tarnfell"), "kaldera", NewNations.biomes("kaldera"), "sunreach", NewNations.biomes("sunreach"));
        PLAN.clear();
        List<Spots.P> plan = new ArrayList<>();
        Map<String, BlockPos> caps = new LinkedHashMap<>();
        Map<String, List<Spots.P>> sats = new LinkedHashMap<>();
        for (Nation n : Nation.list()) {
            final Nation fn = n;
            Spots.Picker[] pk = {null}; int[] pass = {0};
            PLAN.add(() -> {
                if (pk[0] == null) pk[0] = new Spots.Picker(ow, plan, town, "capital", Cities.SIZE, fn.coastal(), capitalCands(ow, fn, base.get(fn.id()), want.get(fn.id()), town, dist, pass[0]), 24, 30);
                if (!pk[0].step(planDeadline)) return false;
                int[] r = pk[0].best;
                if (r == null && pass[0] == 0) { pass[0] = 1; pk[0] = null; return false; }
                if (r == null) { IndComplex.LOG.error("factions: NO valid capital spot for {} (every candidate wet or too close to another capital)", fn.name()); return true; }
                IndComplex.LOG.info("factions: {} capital spot {} {} (search pass {}, flat+dry={})", fn.name(), r[0], r[1], pass[0], r[2] == 1);
                BlockPos best = new BlockPos(r[0], 0, r[1]);
                caps.put(fn.id(), best); sats.put(fn.id(), new ArrayList<>());
                plan.add(new Spots.P(r[0], r[1], Cities.SIZE, "capital", fn.id()));
                QUEUE.add(new Job(fn.id(), "capital", r[0], r[1], null, fn.name() + " capital"));
                return true;
            });
        }
        for (Nation n : Nation.list()) {
            final Nation fn = n;
            addPick(ow, plan, town, "estate", Towns.SIZE, false, () -> {
                BlockPos cb = caps.get(fn.id()); if (cb == null) return null;
                int[][] eo = {{125, 0}, {-125, 0}, {0, 125}, {0, -125}, {135, 135}, {-135, 135}, {135, -135}, {-135, -135}, {175, 0}, {-175, 0}, {0, 175}, {0, -175}, {240, 0}, {-240, 0}, {0, 240}, {0, -240}};
                List<int[]> ec = new ArrayList<>(); for (int[] o : eo) ec.add(new int[]{cb.getX() + o[0], cb.getZ() + o[1]});
                return ec;
            }, 6, 22, () -> caps.get(fn.id()), es -> {
                if (!caps.containsKey(fn.id())) return;
                if (es == null) { IndComplex.LOG.warn("factions: no dry flat spot for the {} estate district", fn.name()); return; }
                Spots.P sp = new Spots.P(es[0], es[1], Towns.SIZE, "estate", fn.id()); plan.add(sp); sats.get(fn.id()).add(sp);
                QUEUE.add(new Job(fn.id(), "estate", es[0], es[1], null, fn.name() + " estate district"));
            });
        }
        for (Nation n : Nation.list()) for (int o = 0; o < 3; o++) {
            final Nation fn = n; final int oi = o;
            addPick(ow, plan, town, "outpost", Cities.OUT, false, () -> {
                BlockPos cb = caps.get(fn.id()); if (cb == null) return null;
                List<int[]> oc = new ArrayList<>();
                int a0 = oi * 120 + RNG.nextInt(50);
                for (int tries = 0; tries < 24; tries++) {
                    double ang = Math.toRadians(a0 + tries * 31);
                    int dd = 280 + RNG.nextInt(260);
                    oc.add(new int[]{cb.getX() + (int) Math.round(Math.cos(ang) * dd), cb.getZ() + (int) Math.round(Math.sin(ang) * dd)});
                }
                return oc;
            }, 5, 16, () -> caps.get(fn.id()), os -> {
                if (!caps.containsKey(fn.id())) return;
                if (os == null) { IndComplex.LOG.warn("factions: no spot for {} outpost {}", fn.name(), oi + 1); return; }
                Spots.P sp = new Spots.P(os[0], os[1], Cities.OUT, "outpost", fn.id()); plan.add(sp); sats.get(fn.id()).add(sp);
                QUEUE.add(new Job(fn.id(), "outpost", os[0], os[1], null, fn.name() + " outpost " + (oi + 1)));
            });
        }
        for (Nation n : Nation.list()) {
            final Nation fn = n;
            List<String> vs = new ArrayList<>(List.of("market", "mining", "industrial", "farming", "market"));
            if (n.coastal()) { vs.add("port"); vs.add("port"); }
            if (n.id().equals("red_mesa") || n.id().equals("brinehold") || n.id().equals("saltmarsh")) vs.add("blackmarket");
            Collections.shuffle(vs, RNG);
            int cnt = 3 + RNG.nextInt(4);
            for (int t = 0; t < cnt && t < vs.size(); t++) {
                final String v = vs.get(t); final int ti = t, tc = cnt; final int ra = RNG.nextInt(40);
                addTown(ow, plan, town, caps, sats, fn, v, ti, tc, ra);
            }
        }
        for (Nation n : Nation.list()) {
            final Nation fn = n;
            PLAN.add(() -> {
                BlockPos cb = caps.get(fn.id()); if (cb == null) return true;
                // roads: every site joins the nearest already-connected site of its nation (capital first); the air base joins the capital
                List<Spots.P> todo = new ArrayList<>(sats.get(fn.id()));
                todo.sort(Comparator.comparingDouble(q -> Math.hypot(q.x() - cb.getX(), q.z() - cb.getZ())));
                List<Object[]> linked = new ArrayList<>();   // {kind, x, z}
                linked.add(new Object[]{"cap", cb.getX(), cb.getZ()});
                for (Spots.P q : todo) {
                    Object[] nearest = null; double nd = 1e18;
                    for (Object[] l : linked) { double dd = Math.hypot(q.x() - (int) l[1], q.z() - (int) l[2]); if (dd < nd) { nd = dd; nearest = l; } }
                    String dk = q.kind().equals("estate") ? "estate" : q.kind().equals("outpost") ? "out" : "town";
                    if (nd > 800) { IndComplex.LOG.warn("factions: {} {} too far ({}) to link by road", fn.name(), dk, (int) nd); continue; }
                    ROADS.add(new Job(fn.id(), "road", (int) nearest[1], (int) nearest[2], null, "R|" + nearest[0] + "|" + dk + "|" + q.x() + "|" + q.z() + "|" + fn.name() + " road to " + dk));
                    linked.add(new Object[]{dk, q.x(), q.z()});
                }
                ROADS.add(new Job(fn.id(), "road", cb.getX(), cb.getZ(), null, "R|cap|base|" + cb.getX() + "|" + cb.getZ() + "|" + fn.name() + " road to air base"));
                return true;
            });
        }
        PLAN.add(() -> {
            QUEUE.addAll(ROADS); ROADS.clear();
            lastData.built = true; lastData.setDirty();
            IndComplex.LOG.info("factions: plan complete, queued {} sites and roads", QUEUE.size());
            saveQueue(lastData);
            return true;
        });
    }

    private static final Deque<java.util.function.BooleanSupplier> PLAN = new ArrayDeque<>();
    private static final List<Job> ROADS = new ArrayList<>();
    private static long planDeadline;

    private static List<int[]> capitalCands(ServerLevel ow, Nation n, double baseDeg, String[] want, BlockPos town, double dist, int pass) {
        List<int[]> cands = new ArrayList<>();
        int rings = pass == 0 ? 5 : 8, ks = pass == 0 ? 17 : 37;
        for (int ring = 0; ring < rings; ring++) for (int k = 0; k < ks; k++) {
            double ang = Math.toRadians(baseDeg + (k % 2 == 0 ? 1 : -1) * 7.5 * ((k + 1) / 2));
            double dd = dist + ring * 300;
            int x = town.getX() + (int) Math.round(Math.cos(ang) * dd), z = town.getZ() + (int) Math.round(Math.sin(ang) * dd);
            String bio = ow.getBiome(new BlockPos(x, 70, z)).unwrapKey().map(kk -> kk.location().getPath()).orElse("");
            if (bio.contains("deep")) continue;
            if (pass == 0) {
                boolean match = false;
                for (String w : want) if (bio.contains(w)) match = true;
                if (!match || (bio.contains("ocean") && !n.coastal())) continue;
            } else if (bio.contains("ocean")) continue;
            cands.add(new int[]{x, z});
        }
        return cands;
    }

    private static void addPick(ServerLevel ow, List<Spots.P> plan, BlockPos town, String kind, int size, boolean sea, java.util.function.Supplier<List<int[]>> cands, int maxEval, int range, java.util.function.Consumer<int[]> done) {
        addPick(ow, plan, town, kind, size, sea, cands, maxEval, range, null, done);
    }

    /** Fallback ladder: rung 0 strict; rung 1 about x0.6 spacing, gap>=96, looser range, ring 150..700; rung 2 x0.4 spacing, ring 150..1100, best dry candidate. */
    private static void addPick(ServerLevel ow, List<Spots.P> plan, BlockPos town, String kind, int size, boolean sea, java.util.function.Supplier<List<int[]>> cands, int maxEval, int range, java.util.function.Supplier<BlockPos> centre, java.util.function.Consumer<int[]> done) {
        Spots.Picker[] pk = {null}; int[] rung = {0};
        PLAN.add(() -> {
            if (pk[0] == null) {
                List<int[]> c;
                if (rung[0] == 0) c = cands.get();
                else {
                    BlockPos cb = centre == null ? null : centre.get();
                    if (cb == null) { done.accept(null); return true; }
                    c = new ArrayList<>();
                    int n = rung[0] == 1 ? 40 : 70, dmin = kind.equals("estate") ? 100 : 150, dmax = rung[0] == 1 ? 700 : 1100;
                    for (int i = 0; i < n; i++) {
                        double ang = Math.toRadians(RNG.nextInt(360)); int dd = dmin + RNG.nextInt(dmax - dmin);
                        c.add(new int[]{cb.getX() + (int) Math.round(Math.cos(ang) * dd), cb.getZ() + (int) Math.round(Math.sin(ang) * dd)});
                    }
                }
                if (c == null) { done.accept(null); return true; }
                pk[0] = new Spots.Picker(ow, plan, town, kind, size, sea, c, rung[0] == 0 ? maxEval : maxEval * 2 + 4, rung[0] == 0 ? range : (int) (range * (rung[0] == 1 ? 1.6 : 2.5)));
                if (rung[0] == 1) { pk[0].sf = 0.6; pk[0].minGap = 96; }
                if (rung[0] == 2) { pk[0].sf = 0.4; pk[0].minGap = 96; }
            }
            if (!pk[0].step(planDeadline)) return false;
            int[] b = pk[0].best;
            if (b == null && rung[0] < 2 && centre != null) { rung[0]++; pk[0] = null; return false; }
            if (b != null && rung[0] > 0) IndComplex.LOG.info("factions: {} spot {},{} placed via fallback {}", kind, b[0], b[1], rung[0]);
            done.accept(b);
            return true;
        });
    }

    private static void addTown(ServerLevel ow, List<Spots.P> plan, BlockPos town, Map<String, BlockPos> caps, Map<String, List<Spots.P>> sats, Nation fn, String v, int ti, int tc, int ra) {
        addPick(ow, plan, town, "town", Towns.SIZE, v.equals("port"), () -> {
            BlockPos cb = caps.get(fn.id()); if (cb == null) return null;
            List<int[]> c = new ArrayList<>();
            int a0 = (int) (ti * (360.0 / tc)) + ra;
            for (int tries = 0; tries < 30; tries++) {
                double ang = Math.toRadians(a0 + tries * 17);
                int dd = 300 + RNG.nextInt(280);
                c.add(new int[]{cb.getX() + (int) Math.round(Math.cos(ang) * dd), cb.getZ() + (int) Math.round(Math.sin(ang) * dd)});
            }
            return c;
        }, 6, 22, () -> caps.get(fn.id()), ts -> {
            if (!caps.containsKey(fn.id())) return;
            if (ts == null && v.equals("port")) { addTown(ow, plan, town, caps, sats, fn, "market", ti, tc, ra + 5); return; }
            if (ts == null) { IndComplex.LOG.warn("factions: no spot for {} {} town", fn.name(), v); return; }
            Spots.P sp = new Spots.P(ts[0], ts[1], Towns.SIZE, "town", fn.id()); plan.add(sp); sats.get(fn.id()).add(sp);
            QUEUE.add(new Job(fn.id(), v, ts[0], ts[1], null, fn.name() + " " + v + " town"));
        });
    }

    private static void recordGate(FactionData d, String nation, int x0, int z0, int size, Rotation rot) {
        d.gates.put(nation, gateAt(x0, z0, size, rot)); d.setDirty();
    }
    /** {x, z, direction ordinal} of a capital's road mouth. */
    static int[] gateAt(int x0, int z0, int size, Rotation rot) {
        int lx, lz; Direction ld;
        lx = size / 2; lz = 4; ld = Direction.NORTH;   // drawn capitals: the road mouth on the north edge
        int wx = x0 + switch (rot) { case NONE -> lx; case CLOCKWISE_90 -> size - 1 - lz; case CLOCKWISE_180 -> size - 1 - lx; case COUNTERCLOCKWISE_90 -> lz; };
        int wz = z0 + switch (rot) { case NONE -> lz; case CLOCKWISE_90 -> lx; case CLOCKWISE_180 -> size - 1 - lz; case COUNTERCLOCKWISE_90 -> size - 1 - lx; };
        return new int[]{wx, wz, rot.rotate(ld).ordinal()};
    }

    static int footprint(String kind) { return kind.equals("capital") ? Cities.SIZE : (Towns.isVariant(kind) || kind.equals("estate")) ? Towns.SIZE : Cities.OUT; }
    /** true while the world is still choosing where the nations go */
    public static boolean planning() { return !PLAN.isEmpty(); }
    /** sites and roads still waiting to be built */
    public static int queuedCount() { return QUEUE.size(); }
    /** planned centre {x, z} of the n-th (from 1) queued, not yet built site of a nation: kind "capital", or "outpost" for any other site (roads skipped); null if none */
    public static int[] queued(String nation, String kind, int n) {
        int i = 0;
        if (net.indcomplex.map.NationMap.mapMode) {
            for (var st : net.indcomplex.map.NationMap.get().sites) if (st.kind().equals(kind.equals("capital") ? "capital" : "outpost") && net.indcomplex.map.NationMap.known(st.nation()).equals(nation) && ++i == n) return new int[]{st.x(), st.z()};
            return null;
        }
        for (Job j : QUEUE) {
            if (!j.nation().equals(nation) || j.kind().equals("road")) continue;
            if (kind.equals("capital") != j.kind().equals("capital")) continue;
            if (++i == n) return new int[]{j.cx(), j.cz()};
        }
        return null;
    }

    private static void saveQueue(FactionData d) {
        net.minecraft.nbt.ListTag l = new net.minecraft.nbt.ListTag();
        for (Job j : QUEUE) {
            net.minecraft.nbt.CompoundTag c = new net.minecraft.nbt.CompoundTag();
            c.putString("n", j.nation()); c.putString("k", j.kind()); c.putInt("x", j.cx()); c.putInt("z", j.cz());
            if (j.baseY() != null) c.putInt("y", j.baseY());
            if (j.name() != null) c.putString("name", j.name());
            l.add(c);
        }
        d.pending = l; d.setDirty();
    }
    private static void restoreQueue(FactionData d) {
        for (int i = 0; i < d.pending.size(); i++) {
            net.minecraft.nbt.CompoundTag c = d.pending.getCompound(i);
            QUEUE.add(new Job(c.getString("n"), c.getString("k"), c.getInt("x"), c.getInt("z"), c.contains("y") ? Integer.valueOf(c.getInt("y")) : null,
                    c.contains("name") ? c.getString("name") : null));
        }
    }

    private static boolean landOk(ServerLevel lv, int x, int z) {
        return net.indcomplex.core.ChunkGate.height(lv, Heightmap.Types.OCEAN_FLOOR_WG, x, z) >= net.indcomplex.core.ChunkGate.sea(lv);
    }

    private static final Direction[] DIRS = {Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST};
    private static final Rotation[] ROTS = {Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90};
    /** Rotation that points local +z (the harbor side) at the nearest sea; null when there is no sea nearby. */
    public static int citySize() { return Cities.SIZE; }
    public static int townSize() { return Towns.SIZE; }
    public static Rotation rotOf(int r) { return ROTS[Math.floorMod(r, 4)]; }
    static Rotation seaward(ServerLevel lv, int cx, int cz) {
        int bestN = 0; Rotation best = null;
        for (int i = 0; i < 4; i++) {
            int wet = 0;
            for (int d = 55; d <= 130; d += 15) for (int w = -20; w <= 20; w += 20) {
                int x = cx + DIRS[i].getStepX() * d + DIRS[i].getStepZ() * w, z = cz + DIRS[i].getStepZ() * d + DIRS[i].getStepX() * w;
                if (net.indcomplex.core.ChunkGate.height(lv, Heightmap.Types.OCEAN_FLOOR_WG, x, z) < net.indcomplex.core.ChunkGate.sea(lv) - 2) wet++;
            }
            if (wet > bestN) { bestN = wet; best = ROTS[i]; }
        }
        return bestN >= 4 ? best : null;
    }

    public static BlockPos place(ServerLevel lv, String nation, boolean capital, int cx, int cz, Integer forcedY, String name) {
        return place(lv, nation, capital ? "capital" : "outpost", cx, cz, forcedY, name);
    }

    public static BlockPos place(ServerLevel lv, String nation, String kind, int cx, int cz, Integer forcedY, String name) {
        final long tRec0 = System.nanoTime();
        boolean capital = kind.equals("capital");
        boolean town = Towns.isVariant(kind), estate = kind.equals("estate");
        int size = capital ? Cities.SIZE : (town || estate) ? Towns.SIZE : Cities.OUT;
        int x0 = cx - size / 2, z0 = cz - size / 2;
        for (int a = (x0 - net.indcomplex.core.Ground.MARGIN) >> 4; a <= (x0 + size + net.indcomplex.core.Ground.MARGIN) >> 4; a++) for (int b = (z0 - net.indcomplex.core.Ground.MARGIN) >> 4; b <= (z0 + size + net.indcomplex.core.Ground.MARGIN) >> 4; b++) lv.getChunk(a, b);
        Nation nat = Nation.get(nation);
        Rotation rot = Rotation.NONE;
        net.indcomplex.map.NationMap.Site mapSite = net.indcomplex.map.NationMap.mapMode ? net.indcomplex.map.NationMap.get().siteAt(cx, cz, 2) : null;
        if (mapSite != null) rot = ROTS[Math.floorMod(mapSite.rot(), 4)];
        else if ((capital && nat.coastal() || kind.equals("port")) && forcedY == null) { Rotation r = seaward(lv, cx, cz); if (r != null) rot = r; }
        int baseY;
        if (forcedY != null) baseY = forcedY;
        else {
            int[] h = new int[25]; int i = 0;
            for (int a = 0; a < 5; a++) for (int b = 0; b < 5; b++)
                h[i++] = net.indcomplex.core.ChunkGate.height(lv, Heightmap.Types.OCEAN_FLOOR_WG, x0 + (size - 1) * a / 4, z0 + (size - 1) * b / 4);
            Arrays.sort(h);
            baseY = Math.max(h[nat.coastal() && (capital || kind.equals("port")) ? 16 : 12], net.indcomplex.core.ChunkGate.sea(lv) + 1) - 1;
        }
        if (!estate || true) Hooks.reservedAreas.add(new BoundingBox(x0 - 8, lv.getMinBuildHeight(), z0 - 8, x0 + size + 8, lv.getMaxBuildHeight() - 1, z0 + size + 8));
        BoundingBox clip = new BoundingBox(x0 - 1 - net.indcomplex.core.Ground.MARGIN, lv.getMinBuildHeight(), z0 - 1 - net.indcomplex.core.Ground.MARGIN, x0 + size + net.indcomplex.core.Ground.MARGIN, lv.getMaxBuildHeight() - 1, z0 + size + net.indcomplex.core.Ground.MARGIN);
        long seed = (long) cx * 341873128712L + cz * 132897987541L + nation.hashCode();
        Canvas c = new Canvas(lv, clip, x0, baseY, z0, size, size, rot, seed).defer();
        c.skin = nation;
        final BlockPos centre = new BlockPos(cx, baseY, cz);
        final Rotation fRot = rot;
        final java.util.List<net.indcomplex.world.plan.Plan.Gate> mg6 = net.indcomplex.world.plan.PlanBuilder.mapGates(cx, cz);
        final Runnable ad = afterPlace; afterPlace = null;
        BuildSlices.record(lv, clip, () -> {
            net.indcomplex.world.plan.Plan plan = estate ? null : net.indcomplex.world.plan.PlanBuilder.find(nation, capital ? "capital" : town ? "town" : kind, size, seed, net.indcomplex.world.plan.PlanBuilder.mapHarbour(cx, cz));
            if (plan != null) net.indcomplex.world.plan.PlanBuilder.draw(c, plan, seed, mg6);
            else if (town) Towns.build(c, nation, kind, (int) (seed & 7));
            else if (estate) Towns.estate(c, nation);
            else Cities.build(c, nation, capital);
            c.finish();
            Harbor.prepare(lv, c.recorded(), cx, cz);
        }, ok -> {
        if (!ok) { if (ad != null) ad.run(); return; }
        IndComplex.LOG.info("factions: recorded {} {} in {} ms", kind, name, (System.nanoTime() - tRec0) / 1_000_000);
        c.commit(() -> { try {
            c.runAfter();
            FactionData d = data(lv.getServer());
            lastData = d;
            if (!estate) d.add(new FactionData.Site(nation, capital, cx, baseY, cz, name == null ? nation : name));
            if (!estate) try { net.indcomplex.property.LotSwap.builtNew(lv.getServer().overworld(), nation, cx, cz); }   // drawn new: nothing to swap later
            catch (Exception ex) { IndComplex.LOG.warn("factions: {} could not be marked as built new", name, ex); }
            if (capital) recordGate(d, nation, x0, z0, size, fRot);
            for (Canvas.NpcSpawn n : c.npcs) {
                String role = n.role();
                List<BlockPos> route = role.equals("patrol") ? patrolRoute(d, nation, n.pos(), capital) : null;
                Soldier s = spawn(lv, nation, role, n.pos(), n.pos(), route, -1);
                if (s != null) {
                    s.setYRot(n.skin() != null && n.skin().startsWith("yaw:") ? Float.parseFloat(n.skin().substring(4)) : (c.hash(n.pos().getX(), 1, n.pos().getZ()) % 4) * 90f);
                    if (role.equals("merchant") && !n.company().equals(nation)) { s.shop = n.company(); s.setCustomName(Component.literal(Towns.SHOP_NAMES.getOrDefault(n.company().substring(nation.length() + 1), "Shop")).withStyle(nat.color())); }
                }
            }
            int li = 0;
            for (Canvas.LotSpec l : c.lots) {
                BlockPos a = c.pos(l.x1(), 0, l.z1()), b = c.pos(l.x2(), l.height(), l.z2());
                BlockPos mn = new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
                BlockPos mx = new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
                String id = nation + "_" + cx + "_" + cz + "_" + (li++);
                boolean turned = mx.getX() - mn.getX() != l.x2() - l.x1();
                try {
                    Hooks.registerLot.register(lv, id, mn, mx, l.kind(), l.price(), nation);
                    if (l.bw() > 0) Hooks.lotBuilding.set(lv, id, turned ? l.bd() : l.bw(), turned ? l.bw() : l.bd());
                } catch (Exception ex) { IndComplex.LOG.warn("registerLot failed", ex); }
            }
            if (capital || town) try {
                net.indcomplex.world.plan.Plan pl = net.indcomplex.world.plan.PlanBuilder.find(nation, capital ? "capital" : "town", size, seed, net.indcomplex.world.plan.PlanBuilder.mapHarbour(cx, cz));
                net.indcomplex.property.CityLots.apply(lv, nation, pl, cx, cz, x0, baseY, z0, size, fRot, nation);
            } catch (Exception ex) { IndComplex.LOG.warn("city lots failed", ex); }
            if (!estate && !kind.equals("outpost")) {
                int radius = capital ? 112 : 52;
                String sk = capital ? "capital" : Towns.settlementKind(kind);
                for (Hooks.SettlementBuilt l : Hooks.settlementBuilt) { try { l.on(lv, centre, nation, sk, radius); } catch (Exception ex) { IndComplex.LOG.warn("settlementBuilt listener failed", ex); } }
            }
            } finally { if (ad != null) ad.run(); }
        });
        });
        return centre;
    }

    private static List<BlockPos> patrolRoute(FactionData d, String nation, BlockPos at, boolean capital) {
        List<BlockPos> r = new ArrayList<>();
        r.add(at);
        FactionData.Site best = null; double bd = Double.MAX_VALUE;
        for (FactionData.Site s : d.sites) {
            if (!s.nation().equals(nation)) continue;
            double dd = at.distSqr(new BlockPos(s.x(), at.getY(), s.z()));
            if (dd > 400 && dd < bd) { bd = dd; best = s; }
        }
        if (best != null && !capital) { r.add(new BlockPos(best.x(), best.y() + 1, best.z())); return r; }
        r.add(at.offset(24, 0, 0)); r.add(at.offset(24, 0, 24)); r.add(at.offset(0, 0, 24));
        return r;
    }

    public static Soldier spawn(ServerLevel lv, String nation, String role, BlockPos pos, BlockPos home, List<BlockPos> route, int life) {
        Soldier s = SOLDIER.get().create(lv);
        if (s == null) return null;
        s.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, RNG.nextInt(360), 0);
        s.setYHeadRot(s.getYRot());
        s.setup(nation, role, home, route, life);
        lv.addFreshEntity(s);
        return s;
    }

    public static String stallTrader(ServerLevel lv, ServerPlayer p, BlockPos pos, java.util.function.Supplier<String> check) {
        Soldier s = spawn(lv, "valemont", "merchant", pos, pos, null, -1);
        if (s == null) return "no trader";
        try { return check.get(); } finally { s.discard(); }
    }

    static BlockPos surface(ServerLevel lv, int x, int z) {
        lv.getChunk(x >> 4, z >> 4);
        return new BlockPos(x, lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
    }
    static void squad(ServerLevel lv, String nation, BlockPos centre, int n, int life) {
        boolean sea = Nation.get(nation).coastal();
        for (int i = 0; i < n; i++) {
            BlockPos p = surface(lv, centre.getX() + RNG.nextInt(7) - 3, centre.getZ() + RNG.nextInt(7) - 3);
            spawn(lv, nation, i == 0 ? "patrol" : (sea ? "marine" : "trooper"), p, p, null, life);
        }
    }

    // ------------------------------------------------------------------ tick
    private static Job buildingJob; private static Runnable afterPlace;
    private static void tick(ServerTickEvent.Post e) {
        MinecraftServer s = e.getServer();
        int t = s.getTickCount();
        if (lastData == null) lastData = data(s);
        ServerLevel ow = s.overworld();
        if (net.indcomplex.map.NationMap.mapMode) MapSites.tick(s, t);
        if (!PLAN.isEmpty()) {
            {
                planDeadline = System.nanoTime() + 30_000_000L;
                while (!PLAN.isEmpty() && System.nanoTime() < planDeadline) { try { if (PLAN.peek().getAsBoolean()) PLAN.poll(); } catch (Exception ex) { IndComplex.LOG.error("factions: plan step failed", ex); PLAN.poll(); } }
            }
        } else if (!QUEUE.isEmpty() && QUEUE.peek().kind().equals("road")) {
            if (t % 2 == 0 && t > 100) {
                Job rj = QUEUE.peek(); boolean done;
                try { done = Roads.advance(ow, rj, t); } catch (Exception ex) { IndComplex.LOG.error("factions: road {} failed", rj.name(), ex); done = true; }
                if (done) { QUEUE.poll(); saveQueue(lastData); }
            }
        } else if (!QUEUE.isEmpty() && t % 20 == 0 && t > 100 && !BuildSlices.busy() && buildingJob == null) {
            Job j = QUEUE.peek();
            int size = footprint(j.kind()), x0 = j.cx() - size / 2, z0 = j.cz() - size / 2;
            if (gateSince < 0) gateSince = t;
            if (net.indcomplex.core.ChunkGate.ready(ow, x0 - 16 - net.indcomplex.core.Ground.MARGIN, z0 - 16 - net.indcomplex.core.Ground.MARGIN, x0 + size + 16 + net.indcomplex.core.Ground.MARGIN, z0 + size + 16 + net.indcomplex.core.Ground.MARGIN) || t - gateSince > 2400) {
                gateSince = -1;
                long t0 = System.nanoTime();
                buildingJob = j;
                afterPlace = () -> { QUEUE.remove(j); buildingJob = null; saveQueue(lastData); IndComplex.LOG.info("factions: built {} at {} {} (recorded + placed in {} ms, worst slice {} ms)", j.name(), j.cx(), j.cz(), (System.nanoTime() - t0) / 1_000_000, BuildSlices.worstSliceNs / 1_000_000); };
                try { place(ow, j.nation(), j.kind(), j.cx(), j.cz(), j.baseY(), j.name()); }
                catch (Exception ex) { IndComplex.LOG.error("factions: failed building {}", j.name(), ex); QUEUE.remove(j); buildingJob = null; afterPlace = null; saveQueue(lastData); }
            }
        }
        if (t % 40 == 0) territory(s);
        if (t % 200 == 0) { wars(s); fleetUpkeep(s); }
        if (t % 100 == 0 && FactionConfig.SOLDIERS_SPAWN.get()) skirmishes(s);
        if (t % 400 == 0) navalBattles(s, false);
        launchFleet(s);
    }

    private static void territory(MinecraftServer s) {
        FactionData d = data(s);
        BlockPos town = Hooks.townCenter.get(s.overworld());
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            if (net.indcomplex.moon2.Guards.offEarth(p)) continue;
            String terr = d.territoryAt(p.getBlockX(), p.getBlockZ(), town);
            String last = LAST_TERRITORY.getOrDefault(p.getUUID(), "");
            String now = terr == null ? "" : terr;
            if (now.equals(last)) continue;
            LAST_TERRITORY.put(p.getUUID(), now);
            if (!now.isEmpty()) {
                Nation n = Nation.get(now);
                int st = d.getStanding(p.getUUID(), now);
                boolean hot = st < FactionConfig.HOSTILE_BELOW.get();
                p.displayClientMessage(Component.literal("Entering ").withStyle(ChatFormatting.GRAY).append(n.label())
                        .append(Component.literal("  standing " + st + (hot ? "  - HOSTILE" : "")).withStyle(hot ? ChatFormatting.RED : ChatFormatting.GRAY)), true);
            } else if (!last.isEmpty()) {
                p.displayClientMessage(Component.literal("Leaving " + Nation.get(last).name() + " territory").withStyle(ChatFormatting.GRAY), true);
            }
        }
    }

    static boolean supplyLow(FactionData d, double thr) {
        if (!d.atWar() || Hooks.nationSupply == null) return false;
        return Hooks.nationSupply.applyAsDouble(d.warA) < thr || Hooks.nationSupply.applyAsDouble(d.warB) < thr;
    }

    private static void wars(MinecraftServer s) {
        FactionData d = data(s);
        long day = net.indcomplex.core.Days.of(s.overworld());
        if (!FactionConfig.WARS_ENABLED.get()) { if (d.atWar()) { d.warA = ""; d.warB = ""; d.setDirty(); } return; }
        if (d.atWar() && (day >= d.warEnd || supplyLow(d, 0.001))) {
            Nation a = Nation.get(d.warA), b = Nation.get(d.warB);
            s.getPlayerList().broadcastSystemMessage(Component.literal("[World] The war between ").withStyle(ChatFormatting.GOLD).append(a.label()).append(Component.literal(" and ").withStyle(ChatFormatting.GOLD)).append(b.label()).append(Component.literal(" has ended in a ceasefire.").withStyle(ChatFormatting.GOLD)), false);
            net.indcomplex.news.News.warEnded(s, d.warA, d.warB);
            d.warA = ""; d.warB = ""; d.nextWarCheck = day + 2 + RNG.nextInt(3); d.setDirty();
        } else if (!d.atWar()) {
            if (d.nextWarCheck == 0) { d.nextWarCheck = day + 2; d.setDirty(); }
            if (day >= d.nextWarCheck) startWar(s, null, null);
        }
    }

    /** Pick a war pair from the rivalries; both-coastal pairs have double weight so naval wars come up often. */
    static String[] pickPair() {
        List<String[]> pairs = new ArrayList<>();
        for (Nation n : Nation.list()) for (String r : n.rivals()) {
            Nation o = Nation.get(r);
            if (o == null) continue;
            int ba = Sides.bloc(n.id()), bb = Sides.bloc(r);
            if (ba != 0 && ba == bb) continue;   // 043 sides: allies in the same bloc never go to war with each other
            boolean dup = Arrays.asList(o.rivals()).contains(n.id()) && n.id().compareTo(r) > 0;
            if (dup) continue;
            int w = n.coastal() && o.coastal() ? 2 : 1;
            for (int i = 0; i < w; i++) pairs.add(new String[]{n.id(), r});
        }
        return pairs.get(RNG.nextInt(pairs.size()));
    }

    static void startWar(MinecraftServer s, String a, String b) {
        FactionData d = data(s);
        long day = net.indcomplex.core.Days.of(s.overworld());
        if (a == null || b == null) { String[] p = pickPair(); a = p[0]; b = p[1]; }
        d.warA = a; d.warB = b;
        d.warEnd = day + FactionConfig.WAR_MIN_DAYS.get() + RNG.nextInt(Math.max(1, FactionConfig.WAR_MAX_DAYS.get() - FactionConfig.WAR_MIN_DAYS.get() + 1));
        d.setDirty();
        lastData = d;
        battleAt = 0;
        Nation na = Nation.get(a), nb = Nation.get(b);
        boolean naval = na.coastal() && nb.coastal();
        s.getPlayerList().broadcastSystemMessage(Component.literal(naval ? "[NAVAL WAR] " : "[WAR] ").withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD).append(na.label())
                .append(Component.literal(" has declared war on ").withStyle(ChatFormatting.RED)).append(nb.label())
                .append(Component.literal(". War contracts pay double at their quartermasters" + (naval ? "; expect fleets at sea" : "; expect fighting near the borders") + " (until day " + d.warEnd + ").").withStyle(ChatFormatting.RED)), false);
        net.indcomplex.news.News.warStarted(s, a, b, naval, d.warEnd);
        Diplo.onWarStarted(s, a, b);   // 043 sides: record aggressor and trigger alliance call warning
    }

    private static void skirmishes(MinecraftServer s) {
        FactionData d = data(s);
        ServerLevel ow = s.overworld();
        BlockPos town = Hooks.townCenter.get(ow);
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            if (p.serverLevel() != ow) continue;
            int t = s.getTickCount();
            if (net.indcomplex.moon2.Guards.offEarth(p)) continue;
            String terr = d.territoryAt(p.getBlockX(), p.getBlockZ(), town);
            if (terr == null) continue;
            long near = ow.getEntitiesOfClass(Soldier.class, p.getBoundingBox().inflate(70), x -> x.life > 0).size();
            if (d.atWar() && !supplyLow(d, 0.2) && (terr.equals(d.warA) || terr.equals(d.warB)) && near < 10 && t >= squadCooldown) {
                String foe = terr.equals(d.warA) ? d.warB : d.warA;
                double ang = RNG.nextDouble() * Math.PI * 2; int dd = 36 + RNG.nextInt(14);
                BlockPos c1 = surface(ow, p.getBlockX() + (int) (Math.cos(ang) * dd), p.getBlockZ() + (int) (Math.sin(ang) * dd));
                BlockPos c2 = surface(ow, c1.getX() + (int) (Math.cos(ang) * 26), c1.getZ() + (int) (Math.sin(ang) * 26));
                squad(ow, terr, c1, 3, 4800); squad(ow, foe, c2, 3, 4800);
                squadCooldown = t + 1200;
            }
            var crate = CrateItem.carrying(p);
            if (crate != null && near < 6 && RNG.nextInt(5) == 0) {
                String dest = CrateItem.tag(crate).getString("dest");
                String foe = dest.isEmpty() ? terr : d.enemyOf(dest);
                if (foe.isEmpty() || Nation.get(foe) == null) foe = terr;
                double ang = RNG.nextDouble() * Math.PI * 2;
                BlockPos c1 = surface(ow, p.getBlockX() + (int) (Math.cos(ang) * 30), p.getBlockZ() + (int) (Math.sin(ang) * 30));
                squad(ow, foe, c1, 2, 3600);
                provoke(p, foe, 2400);
                p.displayClientMessage(Component.literal("A " + Nation.get(foe).adjective() + " patrol is closing in on your contraband!").withStyle(ChatFormatting.RED), true);
            }
        }
    }

    // ------------------------------------------------------------------ naval battles
    private static Entity find(MinecraftServer s, UUID u) {
        for (ServerLevel l : s.getAllLevels()) { Entity e = l.getEntity(u); if (e != null) return e; }
        return null;
    }
    private static int liveFleet(MinecraftServer s) {
        int n = 0;
        for (UUID u : FLEET) { Entity e = find(s, u); if (e != null && e.isAlive()) n++; }
        return n;
    }
    private static void fleetUpkeep(MinecraftServer s) {
        FactionData d = data(s);
        Iterator<UUID> it = FLEET.iterator();
        while (it.hasNext()) {
            Entity found = find(s, it.next());
            if (found == null || !found.isAlive()) { it.remove(); continue; }
            boolean near = false;
            for (ServerPlayer p : s.getPlayerList().getPlayers()) if (p.distanceToSqr(found) < 900.0 * 900.0) near = true;
            if (!d.atWar() || !near) { found.discard(); it.remove(); }
        }
    }

    static void navalBattles(MinecraftServer s, boolean force) {
        FactionData d = data(s);
        if (!d.atWar() || !FactionConfig.WARS_ENABLED.get() || FactionConfig.MAX_WARSHIPS.get() == 0 || (!force && supplyLow(d, 0.2))) return;
        Nation a = Nation.get(d.warA), b = Nation.get(d.warB);
        if (!a.coastal() || !b.coastal()) return;
        long now = s.getTickCount();
        if (!force) {
            if (battleAt == 0) battleAt = now + 600;
            if (now < battleAt) return;
            battleAt = now + FactionConfig.BATTLE_MINUTES.get() * 1200L;
            if (s.getPlayerList().getPlayers().isEmpty()) return;
        }
        ServerLevel ow = s.overworld();
        List<ServerPlayer> ps = s.getPlayerList().getPlayers();
        BlockPos at = null;
        for (int attempt = 0; attempt < 10 && at == null; attempt++) {
            BlockPos origin; int lo, hi;
            if (!ps.isEmpty() && attempt < 7) { origin = ps.get(RNG.nextInt(ps.size())).blockPosition(); lo = 300; hi = 600; }
            else { FactionData.Site cap = d.capital(RNG.nextBoolean() ? d.warA : d.warB); if (cap == null) return; origin = new BlockPos(cap.x(), 64, cap.z()); lo = 90; hi = 260; }
            double ang = RNG.nextDouble() * Math.PI * 2; int dd = lo + RNG.nextInt(hi - lo);
            int x = origin.getX() + (int) (Math.cos(ang) * dd), z = origin.getZ() + (int) (Math.sin(ang) * dd);
            if (waterAt(ow, x, z)) at = new BlockPos(x, net.indcomplex.core.ChunkGate.sea(ow), z);
        }
        if (at == null) return;
        if (!spawnFleets(s, at, d.warA, d.warB, 80)) return;
        s.getPlayerList().broadcastSystemMessage(Component.literal("Naval battle off the coast: ").withStyle(ChatFormatting.RED).append(a.label()).append(Component.literal(" vs ").withStyle(ChatFormatting.RED)).append(b.label())
                .append(Component.literal(" (x " + at.getX() + ", z " + at.getZ() + ")").withStyle(ChatFormatting.GRAY)), false);
    }

    static boolean waterAt(ServerLevel lv, int x, int z) {
        for (int dx = -40; dx <= 40; dx += 40) for (int dz = -40; dz <= 40; dz += 40) {
            if (net.indcomplex.core.ChunkGate.height(lv, Heightmap.Types.OCEAN_FLOOR_WG, x + dx, z + dz) > net.indcomplex.core.ChunkGate.sea(lv) - 6) return false;
        }
        return true;
    }

    /** Two fleets of 2-4 ships, `gap` blocks apart. They are only listed here; launchFleet puts them in the water one a tick.
     *  Returns false when there is no room for another warship. */
    static boolean spawnFleets(MinecraftServer s, BlockPos at, String a, String b, int gap) {
        ServerLevel ow = s.overworld();
        String[] classes = {"patrol", "corvette", "frigate", "destroyer"};
        FactionData d = data(s);
        int room = FactionConfig.MAX_WARSHIPS.get() - liveFleet(s) - d.fleet.size();
        boolean any = false;
        for (int side = 0; side < 2; side++) {
            String f = side == 0 ? a : b;
            int n = 2 + RNG.nextInt(3);
            for (int i = 0; i < n && room > 0; i++) {
                BlockPos p = at.offset((side == 0 ? -gap / 2 : gap / 2) + RNG.nextInt(9) - 4, 0, (i - n / 2) * 14 + RNG.nextInt(5));
                String cls = f.equals("ironhaven") ? classes[1 + RNG.nextInt(3)] : classes[RNG.nextInt(3)];
                CompoundTag c = new CompoundTag();
                c.putInt("x", p.getX()); c.putInt("y", p.getY()); c.putInt("z", p.getZ()); c.putString("f", f); c.putString("c", cls);
                d.fleet.add(c); d.setDirty();
                any = true; room--;
            }
        }
        return any;
    }

    private static void launchFleet(MinecraftServer s) {
        FactionData d = data(s);
        if (d.fleet.isEmpty() || s.getPlayerList().getPlayers().isEmpty()) return;
        ServerLevel ow = s.overworld();
        CompoundTag c = d.fleet.getCompound(0);
        if (!d.atWar() || !(c.getString("f").equals(d.warA) || c.getString("f").equals(d.warB))) { d.fleet.remove(0); d.setDirty(); return; }   // war over: its listed ships are dropped
        int x = c.getInt("x"), z = c.getInt("z");
        if (!net.indcomplex.core.ChunkGate.ready(ow, x - 8, z - 8, x + 8, z + 8)) {
            int waited = c.getInt("w") + 1;
            if (waited < 1200) { c.putInt("w", waited); return; }
        } else {
            Entity ship = Hooks.spawnWarship.spawn(ow, new BlockPos(x, c.getInt("y"), z), c.getString("f"), c.getString("c"));
            if (ship != null) FLEET.add(ship.getUUID());
        }
        d.fleet.remove(0); d.setDirty();
    }

    private static void broke(BlockEvent.BreakEvent e) {
        if (!(e.getPlayer() instanceof ServerPlayer p) || !(e.getLevel() instanceof ServerLevel lv)) return;
        BlockState st = e.getState();
        if (!(st.is(net.minecraft.world.level.block.Blocks.CHEST) || st.is(net.minecraft.world.level.block.Blocks.BARREL))) return;
        FactionData d = data(p.server);
        String terr = d.territoryAt(e.getPos().getX(), e.getPos().getZ(), Hooks.townCenter.get(lv));
        if (terr == null) return;
        if (lv.getEntitiesOfClass(Soldier.class, new net.minecraft.world.phys.AABB(e.getPos()).inflate(24), x -> x.nation().equals(terr) && !net.indcomplex.underworld.Gang.is(x)).isEmpty()) return;
        addStanding(p, terr, -6, "Looting their stores");
        provoke(p, terr, 1200);
    }

    // ------------------------------------------------------------------ dev commands
    private static void commands(RegisterCommandsEvent e) {
        com.mojang.brigadier.suggestion.SuggestionProvider<CommandSourceStack> nations = (c, b) -> SharedSuggestionProvider.suggest(Nation.ALL.keySet(), b);
        e.getDispatcher().register(Commands.literal("indcfactions").requires(s -> s.hasPermission(2))
                .then(Commands.literal("place")
                        .then(Commands.argument("kind", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("capital", "outpost", "estate", "market", "mining", "port", "industrial", "farming", "blackmarket"), b))
                                .then(Commands.argument("nation", StringArgumentType.word()).suggests(nations)
                                        .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                                            String nation = StringArgumentType.getString(c, "nation");
                                            if (Nation.get(nation) == null) { c.getSource().sendFailure(Component.literal("unknown nation")); return 0; }
                                            String kind = StringArgumentType.getString(c, "kind");
                                            BlockPos p = BlockPosArgument.getBlockPos(c, "pos");
                                            place(c.getSource().getLevel(), nation, kind, p.getX(), p.getZ(), p.getY(), Nation.get(nation).name() + " " + kind);
                                            if (kind.equals("capital")) place(c.getSource().getLevel(), nation, "estate", p.getX() + 170, p.getZ(), p.getY(), Nation.get(nation).name() + " estate district");
                                            c.getSource().sendSuccess(() -> Component.literal("Built " + nation + " " + kind + " at " + p.toShortString()), true);
                                            return 1;
                                        })))))
                .then(Commands.literal("standing").then(Commands.argument("nation", StringArgumentType.word()).suggests(nations)
                        .then(Commands.argument("value", IntegerArgumentType.integer(-100, 100)).executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            String n = StringArgumentType.getString(c, "nation");
                            data(p.server).setStanding(p.getUUID(), n, IntegerArgumentType.getInteger(c, "value"));
                            c.getSource().sendSuccess(() -> Component.literal(n + " standing = " + IntegerArgumentType.getInteger(c, "value")), false);
                            return 1;
                        }))))
                .then(Commands.literal("war").then(Commands.argument("a", StringArgumentType.word()).suggests(nations)
                        .then(Commands.argument("b", StringArgumentType.word()).suggests(nations).executes(c -> {
                            String a = StringArgumentType.getString(c, "a"), b = StringArgumentType.getString(c, "b");
                            if (Nation.get(a) == null || Nation.get(b) == null || a.equals(b)) { c.getSource().sendFailure(Component.literal("bad nations")); return 0; }
                            lastData = data(c.getSource().getServer());
                            startWar(c.getSource().getServer(), a, b);
                            return 1;
                        }))))
                .then(Commands.literal("navalbattle").then(Commands.argument("a", StringArgumentType.word()).suggests(nations)
                        .then(Commands.argument("b", StringArgumentType.word()).suggests(nations).executes(c -> {
                            String a = StringArgumentType.getString(c, "a"), b = StringArgumentType.getString(c, "b");
                            if (Nation.get(a) == null || Nation.get(b) == null || a.equals(b)) { c.getSource().sendFailure(Component.literal("bad nations")); return 0; }
                            MinecraftServer sv = c.getSource().getServer();
                            lastData = data(sv);
                            startWar(sv, a, b);
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            BlockPos at = p.blockPosition().offset(0, 0, 60);
                            boolean ok = spawnFleets(sv, new BlockPos(at.getX(), net.indcomplex.core.ChunkGate.sea(p.serverLevel()), at.getZ()), a, b, 80);
                            c.getSource().sendSuccess(() -> Component.literal(ok ? "Fleets spawned." : "No warships spawned: no open water near you (or naval is missing). War declared."), false);
                            return 1;
                        }))))
                .then(Commands.literal("peace").executes(c -> { FactionData d = data(c.getSource().getServer()); d.warA = ""; d.warB = ""; d.setDirty(); return 1; }))
                .then(Commands.literal("spawn").then(Commands.argument("nation", StringArgumentType.word()).suggests(nations)
                        .then(Commands.argument("role", StringArgumentType.word()).then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 20)).executes(c -> {
                                    String n = StringArgumentType.getString(c, "nation"), role = StringArgumentType.getString(c, "role");
                                    BlockPos p = BlockPosArgument.getBlockPos(c, "pos");
                                    lastData = data(c.getSource().getServer());
                                    for (int i = 0; i < IntegerArgumentType.getInteger(c, "count"); i++) spawn(c.getSource().getLevel(), n, role, p.offset(i % 4, 0, i / 4), p, null, 6000);
                                    return 1;
                                }))))))
                .then(Commands.literal("crate").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    p.getInventory().add(CrateItem.make("valemont", 0, 0, p.serverLevel().getGameTime() + 24000, 2000, "red_mesa"));
                    return 1;
                }))
                .then(Commands.literal("status").executes(c -> {
                    FactionData d = data(c.getSource().getServer());
                    c.getSource().sendSuccess(() -> Component.literal("sites=" + d.sites.size() + " war=" + (d.atWar() ? d.warA + "/" + d.warB + " until day " + d.warEnd : "none") + " queue=" + QUEUE.size() + " fleet=" + FLEET.size()), false);
                    if (d.atWar() && Hooks.nationSupply != null) c.getSource().sendSuccess(() -> Component.literal("supply " + d.warA + "=" + Math.round(Hooks.nationSupply.applyAsDouble(d.warA) * 100) + "% " + d.warB + "=" + Math.round(Hooks.nationSupply.applyAsDouble(d.warB) * 100) + "%"), false);
                    for (FactionData.Site st : d.sites) c.getSource().sendSuccess(() -> Component.literal(" " + st.name() + " @ " + st.x() + " " + st.y() + " " + st.z()), false);
                    return 1;
                })));
    }
}
