/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.stores;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Companies;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Shops;
import net.indcomplex.factions.Policy;
import net.indcomplex.routines.Hours;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Set;

public final class Stores {
    private Stores() {}
    public static final long LICENCE_FEE = 250;
    public static final long ROB_COOLDOWN = 12000L;     // 10 minutes
    static final int HATED = -60;   // below every nation's starting standing (red_mesa starts at -50)

    // legal stock only: no SMG / assault / battle rifle / sniper / LMG / rail / suppressor / launchers
    static final String GUN_STOCK = "indcomplex:(service_pistol|heavy_revolver|shotgun|carbine|marksman_rifle|pistol_ammo|rifle_ammo|shotgun_shells|magnum_ammo|red_dot_sight|holo_sight|scope_4x|scope_8x|extended_mag|vertical_grip|compensator|ballistic_vest|ballistic_helmet|ballistic_pants|ballistic_boots|tactical_carrier)";
    static final String HUNT_STOCK = "minecraft:(bow|crossbow|arrow|spectral_arrow|shield|leather_helmet|leather_chestplate|leather_leggings|leather_boots|spyglass|compass|bundle)|indcomplex:(red_dot_sight|scope_4x|scope_8x|ballistic_vest|ballistic_helmet|ballistic_pants|ballistic_boots)";
    static final String BAKERY_SELL = "indcomplex:(baguette|bagel|croissant|donut|apple_pie|cinnamon_roll|muffin|pretzel|coffee)|minecraft:(bread|cookie|cake|pumpkin_pie|sugar|wheat|egg|milk_bucket|cocoa_beans|honey_bottle)";
    static final String GROCERY_SELL = "indcomplex:(pizza_slice|sandwich|coffee|soda_can|canned_beans|potato_chips|pretzel|bagel)|minecraft:(apple|carrot|potato|baked_potato|beetroot|melon_slice|sweet_berries|bread|milk_bucket|egg|cooked_beef|cooked_porkchop|cooked_chicken|cooked_mutton|cooked_cod|cooked_salmon|mushroom_stew|honey_bottle|dried_kelp|sugar|wheat_seeds|pumpkin_pie)";
    // what the shops buy from players (crops, meat, bread, eggs, milk): always below what the same goods cost to buy
    static final String BAKERY_BUY = "minecraft:(wheat|sugar|egg|milk_bucket|cocoa_beans|bread|cake|cookie|pumpkin_pie|apple|honey_bottle|sweet_berries)";
    static final String GROCERY_BUY = "minecraft:(apple|carrot|potato|beetroot|melon_slice|melon|pumpkin|sweet_berries|sugar_cane|brown_mushroom|red_mushroom|egg|milk_bucket|beef|porkchop|chicken|mutton|cod|salmon|wheat|bread|honey_bottle|kelp|dried_kelp)";

    public static void init(IEventBus modBus) {
        StoreFoods.init();
        Companies.register("stores_bakery", "Local Bakery", Companies.Kind.TRADER, "town_04", "bread, pastries, coffee; buys wheat, eggs, milk, sugar");
        Companies.register("stores_grocery", "Local Grocery", Companies.Kind.TRADER, "town_11", "fresh food, drinks, canned goods; buys crops, meat, eggs, milk");
        Companies.register("stores_guns", "Gun Shop", Companies.Kind.TRADER, "trader_arms", "legal guns, ammo, optics, vests (licence rules by nation)");
        Companies.register("stores_hunt", "Hunting Outfitter", Companies.Kind.TRADER, "trader_arms", "hunting bows, optics, vests (guns are banned here)");
        Shops.IN_PERSON_ONLY.add("stores_bakery"); Shops.IN_PERSON_ONLY.add("stores_grocery");
        Shops.IN_PERSON_ONLY.add("stores_guns"); Shops.IN_PERSON_ONLY.add("stores_hunt");
        // fallback prices for items the economy does not price itself (putIfAbsent: never overrides the economy)
        for (var e : StoreFoods.FOODS.entrySet()) Shops.price("indcomplex:" + e.getKey(), e.getValue()[2], Shops.FOOD);
        long[] gp = {450, 700, 600, 900, 1500};
        String[] gi = {"service_pistol", "heavy_revolver", "shotgun", "carbine", "marksman_rifle"};
        for (int i = 0; i < gi.length; i++) Shops.price("indcomplex:" + gi[i], gp[i], Shops.ARMS);
        Shops.price("indcomplex:pistol_ammo", 20, Shops.ARMS); Shops.price("indcomplex:rifle_ammo", 30, Shops.ARMS);
        Shops.price("indcomplex:shotgun_shells", 25, Shops.ARMS); Shops.price("indcomplex:magnum_ammo", 35, Shops.ARMS);
        Shops.price("indcomplex:red_dot_sight", 220, Shops.GEAR); Shops.price("indcomplex:holo_sight", 320, Shops.GEAR);
        Shops.price("indcomplex:scope_4x", 450, Shops.GEAR); Shops.price("indcomplex:scope_8x", 700, Shops.GEAR);
        Shops.price("indcomplex:extended_mag", 150, Shops.GEAR); Shops.price("indcomplex:vertical_grip", 120, Shops.GEAR); Shops.price("indcomplex:compensator", 140, Shops.GEAR);
        Shops.price("indcomplex:ballistic_vest", 600, Shops.GEAR); Shops.price("indcomplex:ballistic_helmet", 350, Shops.GEAR);
        Shops.price("indcomplex:ballistic_pants", 450, Shops.GEAR); Shops.price("indcomplex:ballistic_boots", 300, Shops.GEAR);
        Shops.price("indcomplex:tactical_carrier", 800, Shops.GEAR);
        Shops.price("minecraft:bow", 90, Shops.GEAR); Shops.price("minecraft:crossbow", 140, Shops.GEAR); Shops.price("minecraft:arrow", 3, Shops.GEAR);
        // sellers (guns at list price; food a little above)
        Shops.SELLERS.put("stores_bakery", (id, d) -> id.matches(BAKERY_SELL) ? 1.15 : 0);
        Shops.SELLERS.put("stores_grocery", (id, d) -> id.matches(GROCERY_SELL) ? 1.15 : 0);
        Shops.SELLERS.put("stores_guns", (id, d) -> id.matches(GUN_STOCK) ? 1.0 : 0);
        Shops.SELLERS.put("stores_hunt", (id, d) -> id.matches(HUNT_STOCK) ? 1.0 : 0);
        Shops.BUYERS.put("stores_bakery", (id, d) -> id.matches(BAKERY_BUY) ? 0.6 : 0);
        Shops.BUYERS.put("stores_grocery", (id, d) -> id.matches(GROCERY_BUY) ? 0.55 : 0);
        // gun shop opens through the legal checks
        Hooks.services.put("stores_guns", Stores::gunService);
        Hooks.services.put("stores_hunt", Stores::gunService);
        // lots for cities / towns / spawn
        for (String kind : new String[]{"shop_bakery", "shop_grocery", "shop_guns"}) {
            Hooks.siteSizes.put(kind, StoreBuilder.SIZE);
            Hooks.siteBuilders.put(kind, (lv, c, rot, nation, name) -> StoreBuilder.build(lv, c, rot, nation, name, kind, -1));
        }
        NeoForge.EVENT_BUS.addListener(Stores::onTick);
        NeoForge.EVENT_BUS.addListener(Stores::onCommands);
        NeoForge.EVENT_BUS.addListener(Stores::onRightClick);
    }

    // ------------------------------------------------------------------ gun shop rules
    /** Nation of a spot: "" in the spawn area (treated as open law). */
    static long cooldown = ROB_COOLDOWN;
    static String forced = null;   // dev: /indc stores law <nation>
    static String nationHere(ServerPlayer p) {
        if (forced != null) return forced.equals("none") ? "" : forced;
        String n = null;
        try { n = Hooks.nationAt.at(p.serverLevel(), p.blockPosition()); } catch (Exception ignored) { }
        return n == null ? "" : n;
    }
    static Policy.GunLaw lawOf(String nation) { return nation.isEmpty() ? Policy.GunLaw.OPEN : Policy.of(nation).guns(); }
    static String nice(String n) { return n.isEmpty() ? "Spawn Town" : Character.toUpperCase(n.charAt(0)) + n.substring(1).replace('_', ' '); }

    static void gunService(ServerPlayer p) {
        if (!Hours.companyOpen(p.level(), "stores_guns")) { Hours.sayClosed(p, "Gun shop"); return; }
        String nation = nationHere(p);
        if (Hooks.isWanted.is(p)) { refuse(p, "I don't sell to anyone the police are looking for. Come back when you are clean."); return; }
        if (!nation.isEmpty() && Hooks.standing.get(p, nation) <= HATED) { refuse(p, nice(nation) + " doesn't trust you any more. Not selling you anything."); return; }
        if (net.indcomplex.factions.Sides.stage(p, nation) >= net.indcomplex.factions.Sides.ARMS_SHUT) { refuse(p, "We sell no weapons to people who arm the other side."); return; }   // 043 sides
        Policy.GunLaw law = lawOf(nation);
        switch (law) {
            case BANNED -> {
                p.sendSystemMessage(Component.literal("Clerk: Firearms are illegal in " + nice(nation) + ". I can sell hunting gear, optics and vests."));
                Hooks.openMarket.open(p, "stores_hunt", true);
            }
            case LICENSED -> {
                if (StoreData.get(p.serverLevel()).hasLicence(p.getUUID(), nation)) Hooks.openMarket.open(p, "stores_guns", true);
                else {
                    Component btn = Component.literal("[Buy a " + nice(nation) + " gun licence for $" + LICENCE_FEE + "]")
                            .setStyle(Style.EMPTY.withColor(0x55FF55).withBold(true).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/indcstore licence")));
                    p.sendSystemMessage(Component.literal("Clerk: Guns need a licence in " + nice(nation) + " (one-time fee, clean record). ").append(btn));
                    p.displayClientMessage(Component.literal("Gun licence needed - see chat"), true);
                }
            }
            default -> Hooks.openMarket.open(p, "stores_guns", true);
        }
    }
    static void refuse(ServerPlayer p, String why) {
        p.sendSystemMessage(Component.literal("Clerk: " + why));
        p.displayClientMessage(Component.literal("The clerk refuses to serve you"), true);
    }

    static int buyLicence(ServerPlayer p) {
        ServerLevel lv = p.serverLevel();
        StoreData d = StoreData.get(lv);
        boolean near = false;
        for (StoreData.Store s : d.stores) if (s.kind.equals("shop_guns") && BlockPos.of(s.door).distSqr(p.blockPosition()) < 26 * 26) { near = true; break; }
        if (!near) { p.sendSystemMessage(Component.literal("You must be at a gun shop to buy a licence.")); return 0; }
        String nation = nationHere(p);
        if (lawOf(nation) != Policy.GunLaw.LICENSED) { p.sendSystemMessage(Component.literal("No licence is needed here.")); return 0; }
        if (Hooks.isWanted.is(p) || (!nation.isEmpty() && Hooks.standing.get(p, nation) <= HATED)) { refuse(p, "No licence for you."); return 0; }
        if (d.hasLicence(p.getUUID(), nation)) { p.sendSystemMessage(Component.literal("You already hold a " + nice(nation) + " gun licence.")); return 1; }
        if (!Hooks.charge.charge(p, LICENCE_FEE, nice(nation) + " gun licence")) { p.sendSystemMessage(Component.literal("The licence costs $" + LICENCE_FEE + " - you can't pay that.")); return 0; }
        d.addLicence(p.getUUID(), nation);
        p.sendSystemMessage(Component.literal("Clerk: Licence issued (" + nice(nation) + "). Talk to me again to browse the guns."));
        return 1;
    }

    static int tickN = 0;
    /** Keeps every shop clerk on its cell (after a push, a restart, an old save without NoAI). */
    static void pin(ServerLevel lv) {
        StoreData d = StoreData.get(lv);
        for (StoreData.Store s : d.stores) {
            BlockPos t = BlockPos.of(s.till);
            if (!net.indcomplex.core.ChunkGate.has(lv, t)) continue;
            for (var n : lv.getEntitiesOfClass(net.indcomplex.world.IndustrialNpc.class, new net.minecraft.world.phys.AABB(t).inflate(10, 5, 10))) {
                var pd = n.getPersistentData();
                if (!pd.contains("indc_pin")) continue;
                BlockPos c = BlockPos.of(pd.getLong("indc_pin"));
                if (!n.isNoAi()) n.setNoAi(true);
                if (n.distanceToSqr(c.getX() + 0.5, c.getY(), c.getZ() + 0.5) > 0.09) { n.teleportTo(c.getX() + 0.5, c.getY(), c.getZ() + 0.5); n.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO); }
            }
        }
    }
    static void onTick(ServerTickEvent.Post e) {
        ++tickN;
        if (tickN % 20 == 7) pin(e.getServer().overworld());
        if (tickN % 100 != 0) return;
        ServerLevel lv = e.getServer().overworld();
        StoreData d = StoreData.get(lv);
        if (d.stores.isEmpty()) return;
        boolean night = !Hours.isOpen(lv, "shop");
        for (StoreData.Store s : d.stores) {
            if (s.closed == night) continue;
            BlockPos lo = BlockPos.of(s.door);
            if (!net.indcomplex.core.ChunkGate.has(lv, lo)) continue;
            BlockState cur = lv.getBlockState(lo);
            try {
                if (night) {
                    if (!(cur.getBlock() instanceof DoorBlock) || cur.is(Blocks.IRON_DOOR)) { s.closed = true; d.setDirty(); continue; }
                    s.lower = NbtUtils.writeBlockState(cur); s.upper = NbtUtils.writeBlockState(lv.getBlockState(lo.above()));
                    BlockState iron = Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, cur.getValue(DoorBlock.FACING)).setValue(DoorBlock.HINGE, cur.getValue(DoorBlock.HINGE));
                    lv.setBlock(lo, iron.setValue(DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER), 2);
                    lv.setBlock(lo.above(), iron.setValue(DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 2);
                } else if (s.lower != null && s.upper != null) {
                    var lk = lv.holderLookup(Registries.BLOCK);
                    lv.setBlock(lo, NbtUtils.readBlockState(lk, s.lower), 2);
                    lv.setBlock(lo.above(), NbtUtils.readBlockState(lk, s.upper), 2);
                }
                s.closed = night; d.setDirty();
            } catch (Exception ex) { IndComplex.LOG.warn("stores: door swap failed at {}: {}", lo, ex.toString()); s.closed = night; d.setDirty(); }
        }
    }

    // ------------------------------------------------------------------ the till
    static Item item(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)); }
    /** A lectern up to 0.2.x, the cash register since. */
    static boolean isTill(net.minecraft.world.level.block.state.BlockState s) { return s.is(Blocks.LECTERN) || BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().equals("cash_register"); }
    static void onRightClick(PlayerInteractEvent.RightClickBlock e) {
        if (e.getLevel().isClientSide() || e.getHand() != InteractionHand.MAIN_HAND) return;
        if (!(e.getEntity() instanceof ServerPlayer sp) || !(e.getLevel() instanceof ServerLevel lv)) return;
        if (!isTill(lv.getBlockState(e.getPos()))) return;
        StoreData d = StoreData.get(lv);
        StoreData.Store s = d.tillAt(e.getPos());
        if (s == null) return;
        e.setCanceled(true);
        rob(sp, lv, e.getPos(), s, d);
    }
    static int rob(ServerPlayer sp, ServerLevel lv, BlockPos pos, StoreData.Store s, StoreData d) {
        ItemStack held = sp.getMainHandItem();
        boolean tool = held.getItem() == item("indcomplex:bolt_cutters") || held.getItem() == item("indcomplex:lockpick");
        if (!tool) { sp.displayClientMessage(Component.literal("The register is locked."), true); sp.sendSystemMessage(Component.literal("The register is locked (use bolt cutters or a lockpick).")); return 0; }
        long now = lv.getGameTime();
        if (now - s.robbedAt < cooldown) { sp.displayClientMessage(Component.literal("The register is empty."), true); sp.sendSystemMessage(Component.literal("The register is empty.")); return 0; }
        s.robbedAt = now; d.setDirty();
        long cash = 60 + lv.random.nextInt(121);
        ItemStack loot = net.indcomplex.security.SecItems.cash(cash);
        if (!sp.getInventory().add(loot)) sp.drop(loot, false);
        net.indcomplex.security.Wanted.raise(sp, 1, 1, "you robbed a store");
        Hooks.alarm.raise(lv, pos, sp, 24);
        String what = s.kind.equals("shop_bakery") ? "bakery" : s.kind.equals("shop_guns") ? "gun shop" : "grocery";
        Hooks.postNews.post(lv, "crime", Component.literal("Robbery at a " + what + ": the till was emptied"), pos);
        sp.displayClientMessage(Component.literal("You grab the cash. Run!"), true);
        sp.sendSystemMessage(Component.literal("Robbed the till: cash bundle worth " + cash + ", wanted raised."));
        return 1;
    }

    // ------------------------------------------------------------------ commands
    static void onCommands(RegisterCommandsEvent e) {
        var d = e.getDispatcher();
        d.register(Commands.literal("indcstore").then(Commands.literal("licence").executes(c -> buyLicence(c.getSource().getPlayerOrException()))));
        var build = Commands.literal("build")
                .then(Commands.argument("kind", StringArgumentType.word())
                        .executes(c -> dev(c.getSource(), StringArgumentType.getString(c, "kind"), -1, "", 0))
                        .then(Commands.argument("look", IntegerArgumentType.integer(-1, 3))
                                .executes(c -> dev(c.getSource(), StringArgumentType.getString(c, "kind"), IntegerArgumentType.getInteger(c, "look"), "", 0))
                                .then(Commands.argument("nation", StringArgumentType.word())
                                        .executes(c -> dev(c.getSource(), StringArgumentType.getString(c, "kind"), IntegerArgumentType.getInteger(c, "look"), nat(StringArgumentType.getString(c, "nation")), 0))
                                        .then(Commands.argument("rot", IntegerArgumentType.integer(0, 3))
                                                .executes(c -> dev(c.getSource(), StringArgumentType.getString(c, "kind"), IntegerArgumentType.getInteger(c, "look"), nat(StringArgumentType.getString(c, "nation")), IntegerArgumentType.getInteger(c, "rot")))))));
        var law = Commands.literal("law").then(Commands.argument("nation", StringArgumentType.word()).executes(c -> { String n = StringArgumentType.getString(c, "nation"); forced = n.equals("off") ? null : n; return 1; }));
        var cd = Commands.literal("cooldown").then(Commands.argument("ticks", IntegerArgumentType.integer(1)).executes(c -> { cooldown = IntegerArgumentType.getInteger(c, "ticks"); return 1; }));
        var lst = Commands.literal("list").executes(c -> { StoreData sd = StoreData.get(c.getSource().getLevel()); int n = 0; for (var e2 : sd.licences.values()) n += e2.size();
            int fn = sd.stores.size(), fc = n; c.getSource().sendSuccess(() -> Component.literal("stores saved: " + fn + ", licences: " + fc), false); return 1; });
        var light = Commands.literal("light").executes(c -> lightCheck(c.getSource()));
        var svc = Commands.literal("service").executes(c -> { gunService(c.getSource().getPlayerOrException()); return 1; });
        var wanted = Commands.literal("wanted").executes(c -> {
            StringBuilder b = new StringBuilder("WANTED");
            for (ServerPlayer q : c.getSource().getServer().getPlayerList().getPlayers()) b.append(' ').append(q.getGameProfile().getName()).append('=').append(net.indcomplex.security.Wanted.level(q));
            String m = b.toString(); IndComplex.LOG.info("stores: {}", m); c.getSource().sendSuccess(() -> Component.literal(m), false); return 1; });
        var clerks = Commands.literal("clerks").executes(c -> {   // works from the console too: execute positioned X Y Z run indc stores clerks
            ServerLevel lvl = c.getSource().getLevel(); var box = new net.minecraft.world.phys.AABB(c.getSource().getPosition(), c.getSource().getPosition()).inflate(14, 6, 14);
            StringBuilder b = new StringBuilder("CLERKS"); int nc = 0;
            for (var n : lvl.getEntitiesOfClass(net.indcomplex.world.IndustrialNpc.class, box)) {
                if (!n.getPersistentData().contains("indc_pin")) continue;
                var pin = BlockPos.of(n.getPersistentData().getLong("indc_pin")); nc++;
                b.append(String.format(" [%s %s noai=%b at %.2f,%.2f,%.2f pin %s]", n.company(), n.npcName(), n.isNoAi(), n.getX(), n.getY(), n.getZ(), pin.toShortString()));
            }
            b.append(" n=").append(nc).append(" guards=").append(lvl.getEntitiesOfClass(net.indcomplex.security.SecurityGuard.class, box).size());
            String m = b.toString(); IndComplex.LOG.info("stores: {}", m); c.getSource().sendSuccess(() -> Component.literal(m), false); return 1; });
        var shove = Commands.literal("shove").executes(c -> {   // test: push every nearby shop clerk 2.5 blocks away, to see Stores.pin bring it back
            ServerLevel lvl = c.getSource().getLevel(); var box = new net.minecraft.world.phys.AABB(c.getSource().getPosition(), c.getSource().getPosition()).inflate(14, 6, 14); int k = 0;
            for (var n : lvl.getEntitiesOfClass(net.indcomplex.world.IndustrialNpc.class, box)) if (n.getPersistentData().contains("indc_pin")) { n.teleportTo(n.getX() + 2.5, n.getY() + 1, n.getZ() - 1); k++; }
            final int fk = k; c.getSource().sendSuccess(() -> Component.literal("shoved " + fk), false); return k; });
        var tills = Commands.literal("tills").executes(c -> {   // console-safe: every saved store with its robbery state
            StoreData sd = StoreData.get(c.getSource().getLevel()); long now = c.getSource().getLevel().getGameTime(); StringBuilder b = new StringBuilder("TILLS");
            for (var s : sd.stores) b.append(String.format(" [%s door %s till %s robbedAgo=%d closed=%b]", s.kind, BlockPos.of(s.door).toShortString(), s.till == Long.MIN_VALUE ? "none" : BlockPos.of(s.till).toShortString(), s.robbedAt < -900000 ? -1 : now - s.robbedAt, s.closed));
            String m = b.toString(); IndComplex.LOG.info("stores: {}", m); c.getSource().sendSuccess(() -> Component.literal(m), false); return 1; });
        var robc = Commands.literal("rob").executes(c -> {
            ServerPlayer sp = c.getSource().getPlayerOrException(); ServerLevel lv = sp.serverLevel(); StoreData sd = StoreData.get(lv);
            StoreData.Store best = null; double bd = 1e9;
            for (StoreData.Store s : sd.stores) { if (s.till == Long.MIN_VALUE) continue; double q = BlockPos.of(s.till).distSqr(sp.blockPosition()); if (q < bd) { bd = q; best = s; } }
            if (best == null || bd > 30 * 30) { sp.sendSystemMessage(Component.literal("no till near")); return 0; }
            return rob(sp, lv, BlockPos.of(best.till), best, sd);
        });
        d.register(Commands.literal("indc").requires(c -> c.hasPermission(2)).then(Commands.literal("stores").then(Commands.literal("stalltest").executes(c -> stallTest(c.getSource().getLevel())))));
        d.register(Commands.literal("indc").requires(c -> c.hasPermission(2)).then(Commands.literal("stores").then(build).then(law).then(cd).then(lst).then(light).then(svc).then(robc).then(wanted).then(clerks).then(shove).then(tills)));
    }
    private static int stallTest(ServerLevel lv) {
        var p = net.neoforged.neoforge.common.util.FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes("stalltest".getBytes()), "StallTester"));
        String[] goods = {"food", "boxes", "outdoor", "tools", "steel", "clothing", null};
        for (int i = 0; i < goods.length; i++) {
            BlockPos at = new BlockPos(-120 + i * 12, 200, -130);   // inside the area the test force-loads: entities are live there
            if (goods[i] != null) net.indcomplex.world.NationStall.draw((x, y, z, st) -> lv.setBlock(new BlockPos(x, y, z), st, 2), "valemont", at.getX(), at.getY(), at.getZ(), net.minecraft.core.Direction.SOUTH, i);
            p.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);   // the buyer stands at the stall, as a player would
            String out = net.indcomplex.factions.Factions.stallTrader(lv, p, at.south(2), () -> net.indcomplex.economy.EconNet.stallTest(p, "valemont") + " | soldiers near " + lv.getEntitiesOfClass(net.indcomplex.factions.Soldier.class, new net.minecraft.world.phys.AABB(at).inflate(8)).stream().map(t -> t.nation() + "/" + t.role() + " trader=" + t.stallTrader("valemont")).toList());
            net.indcomplex.IndComplex.LOG.info("stalltest: {} -> {}", goods[i], out);
        }
        // the north district shop names: each one once, on the awning edge (z ends .06 two blocks further out than the wall)
        var found = lv.getEntitiesOfClass(net.minecraft.world.entity.Display.TextDisplay.class, new net.minecraft.world.phys.AABB(-160, 70, -220, 60, 82, -75));
        for (String n : new String[]{"Northgate Pharmacy", "Public Library", "Ironworks Gym", "Suds Laundromat", "Post Office", "Town Hall Annex", "Hardware & Tools", "Anchor Diner", "Northside Clinic", "CIVIC OFFICES", "NORTHSIDE GARAGE", "FORGE & TOOL"}) {
            StringBuilder at = new StringBuilder(); int count = 0;
            for (var t : found) if (t.saveWithoutId(new net.minecraft.nbt.CompoundTag()).getString("text").contains("\"" + n.toUpperCase() + "\"")) { count++; at.append(String.format(" (%.1f %.2f %.2f)", t.getX(), t.getY(), t.getZ())); }
            net.indcomplex.IndComplex.LOG.info("stalltest: name {} x{}{}", n, count, at);
        }
        return 1;
    }

    /** Min block light on every walkable floor cell inside the shop around you (cells with a roof 4+ above, air above, solid below). */
    static int lightCheck(net.minecraft.commands.CommandSourceStack src) {
        ServerLevel lv = src.getLevel(); BlockPos c = BlockPos.containing(src.getPosition());
        int min = 99, n = 0, y0 = c.getY(); BlockPos worst = null; int[] hist = new int[16];
        for (int dx = -9; dx <= 9; dx++) for (int dz = -9; dz <= 9; dz++) for (int dy = -1; dy <= 1; dy++) {
            BlockPos p = c.offset(dx, dy, dz);
            if (!lv.getBlockState(p).isAir() || !lv.getBlockState(p.above()).isAir() || !lv.getBlockState(p.below()).isSolid() || lv.getBlockState(p.below()).is(Blocks.GRASS_BLOCK)) continue;
            if (lv.canSeeSky(p)) continue;
            boolean roofed = false; for (int k = 2; k <= 6; k++) if (lv.getBlockState(p.above(k)).isSolid()) roofed = true;
            if (!roofed) continue;
            int l = lv.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, p); n++; hist[l]++;
            if (l < min) { min = l; worst = p; }
        }
        final int fmin = min, fn = n; final BlockPos fw = worst;
        src.sendSuccess(() -> Component.literal("LIGHT cells=" + fn + " min=" + fmin + " worst=" + (fw == null ? "-" : fw.toShortString()) + " hist=" + java.util.Arrays.toString(hist)), false);
        IndComplex.LOG.info("stores: LIGHT cells={} min={} worst={} hist={}", fn, fmin, fw, java.util.Arrays.toString(hist));
        return 1;
    }
    static String nat(String s) { return s.equals("spawn") || s.equals("none") ? "" : s; }
    static final Set<String> KINDS = Set.of("bakery", "grocery", "guns");
    /** /indc stores build bakery|grocery|guns [look 0-3] [nation|spawn] [rot 0-3]: builds a lot centred on you (ground = the block you stand on) */
    static int dev(net.minecraft.commands.CommandSourceStack src, String kind, int look, String nation, int rot) {
        if (!KINDS.contains(kind)) { src.sendFailure(Component.literal("kind = bakery | grocery | guns")); return 0; }
        BlockPos at = BlockPos.containing(src.getPosition()).below();
        Rotation r = Rotation.values()[rot & 3];
        StoreBuilder.build(src.getLevel(), at, r, nation, "", "shop_" + kind, look);
        src.sendSuccess(() -> Component.literal("Building shop_" + kind + " look " + look + " (" + (nation.isEmpty() ? "spawn" : nation) + ") at " + at.toShortString()), true);
        return 1;
    }
}
