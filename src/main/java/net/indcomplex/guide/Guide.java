/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.guide;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.factions.Nation;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.security.Wanted;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class Guide {
    private Guide() {}

    public record Step(String id, String title, int reward, String where, String check) {}
    private static volatile List<Step> steps;
    private static final Map<String, List<Item>> SUB = new HashMap<>();

    public static void init(IEventBus modBus) {
        ModLoadingContext.get().getActiveContainer().registerConfig(ModConfig.Type.CLIENT, GuideConfig.SPEC, "indcomplex-guide-client.toml");
        modBus.addListener(GuideNet::register);
        NeoForge.EVENT_BUS.addListener(Guide::commands);
        NeoForge.EVENT_BUS.addListener(Guide::login);
        NeoForge.EVENT_BUS.addListener(Guide::tick);
    }

    // ------------------------------------------------------------------ steps

    public static List<Step> steps() {
        List<Step> s = steps;
        if (s != null) return s;
        List<Step> out = new ArrayList<>();
        try (var in = Guide.class.getResourceAsStream("/assets/" + IndComplex.MODID + "/guide/steps.json")) {
            if (in != null) {
                JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                JsonArray a = o.getAsJsonArray("steps");
                for (JsonElement e : a) {
                    JsonObject j = e.getAsJsonObject();
                    out.add(new Step(j.get("id").getAsString(), j.get("title").getAsString(), j.has("reward") ? j.get("reward").getAsInt() : 0,
                            j.has("where") ? j.get("where").getAsString() : "none", j.has("check") ? j.get("check").getAsString() : ""));
                }
            }
        } catch (Exception ex) { IndComplex.LOG.warn("[guide] cannot read steps.json: {}", ex.toString()); }
        steps = out;
        return out;
    }

    // ------------------------------------------------------------------ checks (real server state)

    /** A check is a comma separated list of alternatives; any one that holds finishes the step. */
    static boolean holds(ServerPlayer p, GuideData gd, String check) {
        for (String alt : check.split(",")) {
            alt = alt.trim();
            int c = alt.indexOf(':');
            String kind = c < 0 ? alt : alt.substring(0, c), arg = c < 0 ? "" : alt.substring(c + 1);
            boolean ok = switch (kind) {
                case "hist" -> { var h = EconData.get(p.server).hist.get(p.getUUID()); boolean f = false; if (h != null) for (String l : h) if (l.contains(arg)) { f = true; break; } yield f; }
                case "rep" -> EconData.get(p.server).rep(p.getUUID()) >= parse(arg);
                case "bal" -> Bank.balance(p) >= parse(arg);
                case "used" -> used(p, item(arg));
                case "usedx" -> { boolean f = false; for (Item i : matching(arg)) if (used(p, i)) { f = true; break; } yield f; }
                case "has" -> has(p, item(arg));
                case "prop" -> ownsProperty(p);
                case "standing" -> anyStanding(p);
                case "wanted" -> gd.of(p.getUUID()).contains("_wanted");
                default -> false;
            };
            if (ok) return true;
        }
        return false;
    }
    private static int parse(String s) { try { return Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return Integer.MAX_VALUE; } }
    private static Item item(String path) {
        Item i = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(IndComplex.MODID, path.trim()));
        return i == net.minecraft.world.item.Items.AIR ? null : i;
    }
    private static boolean used(ServerPlayer p, Item i) {
        if (i == null) return false;
        var st = p.getStats();
        return st.getValue(Stats.ITEM_USED, i) > 0 || st.getValue(Stats.ITEM_CRAFTED, i) > 0;
    }
    private static boolean has(ServerPlayer p, Item i) {
        if (i == null) return false;
        Inventory inv = p.getInventory();
        for (int k = 0; k < inv.getContainerSize(); k++) { ItemStack s = inv.getItem(k); if (!s.isEmpty() && s.getItem() == i) return true; }
        return false;
    }
    private static synchronized List<Item> matching(String sub) {
        return SUB.computeIfAbsent(sub, k -> {
            List<Item> l = new ArrayList<>();
            for (var e : BuiltInRegistries.ITEM.entrySet())
                if (e.getKey().location().getNamespace().equals(IndComplex.MODID) && e.getKey().location().getPath().contains(k)) l.add(e.getValue());
            return l;
        });
    }
    private static boolean ownsProperty(ServerPlayer p) {
        PropertyData d = PropertyData.get(p.server.overworld());
        java.util.UUID u = p.getUUID();
        for (Claim c : d.lots.values()) if (c.isMember(u)) return true;
        for (Claim c : d.deeds) if (c.isMember(u)) return true;
        for (Claim c : d.exts) if (c.isMember(u)) return true;
        return false;
    }
    private static boolean anyStanding(ServerPlayer p) {
        for (Nation n : Nation.list()) if (Hooks.standing.get(p, n.id()) != n.startStanding()) return true;
        return false;
    }

    // ------------------------------------------------------------------ waypoints (offsets from the spawn town plaza centre)

    private static final Object[][] TOWN = {
            {"market", 0, -34}, {"bank", -40, -3}, {"contracts", 40, -3}, {"realty", -41, 15}, {"machines", -35, 35}, {"hall", 36, 37},
            {"casino", -230, 0}, {"northside", -47, -131}, {"station", 0, 60}, {"spawn", 0, 0}, {"stall", -11, -7}};

    static CompoundTag waypoints(ServerPlayer p) {
        CompoundTag t = new CompoundTag();
        ServerLevel ow = p.server.overworld();
        BlockPos town = Hooks.townCenter.get(ow);
        for (Object[] w : TOWN) t.put((String) w[0], new IntArrayTag(new int[]{town.getX() + (Integer) w[1], town.getY(), town.getZ() + (Integer) w[2]}));
        PropertyData d = PropertyData.get(ow);
        if (d.parkState != PropertyData.STATE_NONE) t.put("park", new IntArrayTag(new int[]{d.ox, d.groundY, d.oz}));
        else t.put("park", new IntArrayTag(new int[]{town.getX() + 150, town.getY(), town.getZ()}));
        manualPlaces(ow, p.blockPosition(), town.getY(), t);
        return t;
    }

    private static final java.util.regex.Pattern FOUND = java.util.regex.Pattern.compile("^(.*?) (?:at|@) (-?\\d+),? (-?\\d+)");

    /** Waypoint keys the manual's pages use: "store:<kind>" (nearest shop), "air" (nearest airport), "find:<name>" (nearest
     *  structure whose name contains it, from every registered structure finder) and "cap:<nation>". */
    private static void manualPlaces(ServerLevel ow, BlockPos from, int y, CompoundTag t) {
        for (var s : net.indcomplex.stores.StoreData.get(ow).stores) {
            BlockPos d = BlockPos.of(s.door);
            nearer(t, "store:" + s.kind, d.getX(), d.getY(), d.getZ(), from);
        }
        var dealer = net.indcomplex.cars.CarDealer.nearestDealer(ow, from);
        if (dealer != null && dealer[0] instanceof BlockPos d) t.put("dealer", new IntArrayTag(new int[]{d.getX(), d.getY(), d.getZ()}));
        if (net.indcomplex.map.NationMap.of(ow) != null) for (var a : net.indcomplex.aviation.Airports.all()) if (!a.isPark()) nearer(t, "air", a.cx(), a.y, a.cz(), from);
        Set<String> keys = GuideIndex.findKeys();
        List<String> found = Hooks.findStructures.nearby(ow, from, 10_000_000);
        for (String line : found) {
            var m = FOUND.matcher(line);
            if (!m.find()) continue;
            String name = m.group(1).toLowerCase(Locale.ROOT);
            for (String key : keys) if (name.contains(key.substring(5).toLowerCase(Locale.ROOT)))
                nearer(t, key, Integer.parseInt(m.group(2)), y, Integer.parseInt(m.group(3)), from);
        }
    }
    private static void nearer(CompoundTag t, String key, int x, int y, int z, BlockPos from) {
        if (t.contains(key)) {
            int[] o = t.getIntArray(key);
            if (dist(o[0], o[2], from) <= dist(x, z, from)) return;
        }
        t.put(key, new IntArrayTag(new int[]{x, y, z}));
    }
    private static double dist(int x, int z, BlockPos from) { double dx = x - from.getX(), dz = z - from.getZ(); return dx * dx + dz * dz; }

    // ------------------------------------------------------------------ state, rewards, messages

    private static final Map<UUID, Integer> SENT_OWN = new HashMap<>();
    /** x, z of every building this player owns or shares. */
    static int[] ownSpots(ServerPlayer p) {
        PropertyData d = PropertyData.get(p.server.overworld());
        List<net.indcomplex.property.Claim> all = new ArrayList<>(d.lots.values()); all.addAll(d.deeds); all.addAll(d.exts);
        List<Integer> out = new ArrayList<>();
        for (var c : all) if (c.owner != null && c.isMember(p.getUUID()) && out.size() < 64) { out.add((c.x0 + c.x1) / 2); out.add((c.z0 + c.z1) / 2); }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    static CompoundTag state(ServerPlayer p, String open) {
        GuideData gd = GuideData.get(p.server);
        CompoundTag t = new CompoundTag();
        ListTag l = new ListTag();
        for (String s : gd.of(p.getUUID())) if (!s.startsWith("_")) l.add(StringTag.valueOf(s));
        t.put("done", l);
        t.put("wp", waypoints(p));
        t.putBoolean("nmap", net.indcomplex.map.NationMap.mapMode);   // mini map: towns of the nations map, own and shared property
        int[] own = ownSpots(p); t.putIntArray("own", own); SENT_OWN.put(p.getUUID(), java.util.Arrays.hashCode(own));
        t.putBoolean("first", !gd.opened.contains(p.getUUID()));
        if (open != null) t.putString("open", open);
        return t;
    }
    static void send(ServerPlayer p, String open) { PacketDistributor.sendToPlayer(p, new GuideNet.State(state(p, open))); }

    static void request(ServerPlayer p, String action) {
        GuideData gd = GuideData.get(p.server);
        if (action.equals("opened")) { if (gd.opened.add(p.getUUID())) gd.setDirty(); return; }
        evaluate(p, gd);
        send(p, null);
    }

    /** Checks every unfinished step, pays rewards once. Returns true when something changed. */
    static boolean evaluate(ServerPlayer p, GuideData gd) {
        Set<String> done = gd.of(p.getUUID());
        boolean changed = false;
        for (Step s : steps()) {
            if (done.contains(s.id()) || s.check().isEmpty()) continue;
            if (!holds(p, gd, s.check())) continue;
            done.add(s.id()); gd.setDirty(); changed = true;
            if (s.reward() > 0) Bank.deposit(p, s.reward(), "Guide: " + s.title());
            p.sendSystemMessage(Component.literal("[Guide] Done: " + s.title() + (s.reward() > 0 ? "  +$" + s.reward() : "")).withStyle(ChatFormatting.GREEN)
                    .append(Component.literal("  [Next step]").withStyle(st -> st.withColor(ChatFormatting.GOLD).withUnderlined(true)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/guide steps"))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Open the guide"))))));
        }
        return changed;
    }

    private static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        int t = p.tickCount;
        if (t % 20 == 7 && Wanted.level(p) > 0) {
            GuideData gd = GuideData.get(p.server);
            if (gd.of(p.getUUID()).add("_wanted")) gd.setDirty();
        }
        if (t % 100 == 43) {
            GuideData gd = GuideData.get(p.server);
            if (evaluate(p, gd) || !Objects.equals(SENT_OWN.get(p.getUUID()), java.util.Arrays.hashCode(ownSpots(p)))) send(p, null);
        }
    }

    private static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        GuideData gd = GuideData.get(p.server);
        if (gd.welcomed.add(p.getUUID())) {
            gd.setDirty();
            MutableComponent m = Component.literal("Welcome! You have $" + String.format("%,d", Bank.balance(p)) + " and a Tablet. ").withStyle(ChatFormatting.GREEN)
                    .append(Component.literal("[Open the guide]").withStyle(st -> st.withColor(ChatFormatting.GOLD).withBold(true).withUnderlined(true)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/guide steps"))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Steps from your first dollar to rockets")))));
            p.sendSystemMessage(m);
        }
        send(p, null);
    }

    private static void commands(RegisterCommandsEvent e) {
        var d = e.getDispatcher();
        d.register(Commands.literal("guide").requires(s -> s.hasPermission(0))
                .executes(c -> { send(c.getSource().getPlayerOrException(), "steps"); return 1; })
                .then(Commands.literal("check").requires(s -> s.hasPermission(2)).executes(c -> {
                    var server = c.getSource().getServer();
                    List<String> bad = GuideIndex.check(server.getRecipeManager(), server.registryAccess());
                    for (String b : bad) IndComplex.LOG.warn("GUIDECHECK FAIL: {}", b);
                    IndComplex.LOG.info("GUIDECHECK {} problem(s)", bad.size());
                    c.getSource().sendSuccess(() -> Component.literal("Guide check: " + bad.size() + " problem(s), see the log"), false);
                    return bad.size();
                }))
                .then(Commands.argument("page", StringArgumentType.greedyString()).executes(c -> {
                    send(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "page")); return 1; })));
    }
}
