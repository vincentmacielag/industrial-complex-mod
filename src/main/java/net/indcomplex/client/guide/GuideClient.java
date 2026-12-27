/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.guide;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import net.indcomplex.IndComplex;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.client.security.ClientWanted;
import net.indcomplex.core.Reg;
import net.indcomplex.guide.GuideConfig;
import net.indcomplex.guide.GuideNet;
import net.indcomplex.routines.Hours;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class GuideClient {
    private GuideClient() {}

    // ---- state from the server
    static final Set<String> DONE = new HashSet<>();
    static final Map<String, int[]> WP = new HashMap<>();
    static volatile boolean first;
    /** the Guide was on screen since joining this world: never redirect to it again */
    static volatile boolean shown;

    public record Step(String id, String title, String why, List<String> how, String where, int reward) {}
    private static List<Step> steps; private static Map<String, String> tips;

    static void onState(CompoundTag t) {
        DONE.clear();
        for (Tag x : t.getList("done", Tag.TAG_STRING)) DONE.add(x.getAsString());
        WP.clear();
        CompoundTag w = t.getCompound("wp");
        for (String k : w.getAllKeys()) { int[] a = w.getIntArray(k); if (a.length == 3) WP.put(k, a); }
        net.indcomplex.client.map.MiniMap.onState(t.getBoolean("nmap"), WP.get("spawn"), t.getIntArray("own"));
        first = t.getBoolean("first") && !shown;
        if (t.contains("open")) GuideScreen.open(t.getString("open"));
    }

    // ---- JSON texts
    private static JsonObject read(String name) {
        try (var in = Minecraft.getInstance().getResourceManager().getResource(Reg.id("guide/" + name)).orElseThrow().open()) {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) { IndComplex.LOG.warn("[guide] cannot read {}: {}", name, e.toString()); return new JsonObject(); }
    }
    private static String s(JsonObject j, String k) { return j.has(k) ? j.get(k).getAsString() : ""; }
    private static List<String> list(JsonObject j, String k) { List<String> l = new ArrayList<>(); if (j.has(k)) for (JsonElement e : j.getAsJsonArray(k)) l.add(e.getAsString()); return l; }

    public static synchronized List<Step> steps() {
        if (steps == null) {
            steps = new ArrayList<>();
            JsonObject o = read("steps.json");
            if (o.has("steps")) for (JsonElement e : o.getAsJsonArray("steps")) {
                JsonObject j = e.getAsJsonObject();
                steps.add(new Step(s(j, "id"), s(j, "title"), s(j, "why"), list(j, "how"), s(j, "where"), j.has("reward") ? j.get("reward").getAsInt() : 0));
            }
        }
        return steps;
    }
    public static synchronized Map<String, String> tips() {
        if (tips == null) {
            tips = new HashMap<>();
            JsonObject o = read("tips.json");
            if (o.has("tips")) for (var e : o.getAsJsonObject("tips").entrySet()) tips.put(e.getKey(), e.getValue().getAsString());
        }
        return tips;
    }
    /** Re-read the texts (used after the resource packs reload). */
    public static synchronized void reset() { steps = null; tips = null; }

    public static void request(String action) {
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new GuideNet.Req(action));
    }

    // ---- mod bus: setup, key, HUD layer
    public static KeyMapping CLOCK_KEY;
    public static KeyMapping ITEM_KEY;
    static String itemKeyName() { return ITEM_KEY == null ? "I" : ITEM_KEY.getTranslatedKeyMessage().getString(); }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModBus {
        @SubscribeEvent public static void setup(FMLClientSetupEvent e) {
            GuideNet.clientState = t -> GuideClient.onState(t);
            net.indcomplex.guide.GuideIndex.keyName = id -> {
                for (KeyMapping k : Minecraft.getInstance().options.keyMappings) if (k.getName().equals(id)) return k.getTranslatedKeyMessage().getString();
                return id;
            };
            e.enqueueWork(() -> TabletApps.add(10, "guide", "Guide", 0xFF2563EB, () -> new ItemStack(Items.BOOK),
                    () -> GuideScreen.open("steps"), () -> nextBadge()));
        }
        @SubscribeEvent public static void keys(RegisterKeyMappingsEvent e) {
            CLOCK_KEY = new KeyMapping("key.indcomplex.clock", InputConstants.KEY_K, "key.categories.indcomplex");
            e.register(CLOCK_KEY);
            ITEM_KEY = new KeyMapping("key.indcomplex.guide_item", InputConstants.KEY_I, "key.categories.indcomplex");
            e.register(ITEM_KEY);
        }
        @SubscribeEvent public static void layers(RegisterGuiLayersEvent e) { e.registerAboveAll(Reg.id("guide_clock"), GuideClient::drawClock); }
    }
    private static int nextBadge() { return 0; }

    // ---- game bus
    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class GameBus {
        @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
            if (CLOCK_KEY == null) return;
            while (CLOCK_KEY.consumeClick()) {
                boolean now = !GuideConfig.showClock();
                if (GuideConfig.SPEC.isLoaded()) { GuideConfig.SHOW_CLOCK.set(now); GuideConfig.SPEC.save(); }
                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null) mc.player.displayClientMessage(Component.literal(now ? "Clock shown" : "Clock hidden"), true);
            }
        }

        @SubscribeEvent public static void left(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut e) { shown = false; first = false; }

        /** The Tablet opens on Next steps the first time. */
        @SubscribeEvent public static void opening(ScreenEvent.Opening e) {
            if (first && e.getNewScreen() != null && e.getNewScreen().getClass() == net.indcomplex.client.news.TabletScreen.class
                    && !(e.getCurrentScreen() instanceof GuideScreen)) {
                e.setNewScreen(GuideScreen.make("steps"));
            }
        }

        // "?" button in the top right of the work screens
        private static final int BW = 14, BH = 14;
        private static String topicFor(net.minecraft.client.gui.screens.Screen s) {
            return switch (s.getClass().getSimpleName()) {
                case "MachineScreen" -> "machines";
                case "EconScreen" -> "selling";
                case "RealtyScreen" -> "property";
                case "TaskScreen" -> "robots";
                case "CasinoScreen" -> "casino";
                case "CncScreen", "EditorScreen", "WizardScreen", "FileScreen" -> "gcode";
                case "BenchScreen" -> "guns";
                case "LawScreen" -> "police";
                default -> null;
            };
        }
        @SubscribeEvent public static void render(ScreenEvent.Render.Post e) {
            String t = topicFor(e.getScreen());
            if (t == null) return;
            int x = e.getScreen().width - BW - 3, y = 3;
            boolean hov = e.getMouseX() >= x && e.getMouseX() < x + BW && e.getMouseY() >= y && e.getMouseY() < y + BH;
            GuiGraphics g = e.getGuiGraphics();
            g.fill(x - 1, y - 1, x + BW + 1, y + BH + 1, 0xFF000000);
            g.fill(x, y, x + BW, y + BH, hov ? 0xFF3D5270 : 0xFF2C3A4E);
            g.drawCenteredString(Minecraft.getInstance().font, "?", x + BW / 2, y + 3, 0xFFFBBF24);
            if (hov) g.renderTooltip(Minecraft.getInstance().font, Component.literal("Help: how this works"), e.getMouseX(), e.getMouseY());
        }
        @SubscribeEvent public static void click(ScreenEvent.MouseButtonPressed.Pre e) {
            String t = topicFor(e.getScreen());
            if (t == null || e.getButton() != 0) return;
            int x = e.getScreen().width - BW - 3, y = 3;
            if (e.getMouseX() >= x && e.getMouseX() < x + BW && e.getMouseY() >= y && e.getMouseY() < y + BH) {
                e.setCanceled(true);
                GuideScreen.open("topic:" + t);
            }
        }

        /** J over an item in any inventory opens its manual page. */
        @SubscribeEvent public static void itemKey(ScreenEvent.KeyPressed.Pre e) {
            if (ITEM_KEY == null || !(e.getScreen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> cs)) return;
            if (!ITEM_KEY.matches(e.getKeyCode(), e.getScanCode()) || e.getScreen().getFocused() instanceof net.minecraft.client.gui.components.EditBox) return;
            var slot = cs.getSlotUnderMouse();
            if (slot == null || !slot.hasItem()) return;
            var key = BuiltInRegistries.ITEM.getKey(slot.getItem().getItem());
            Minecraft mc = Minecraft.getInstance();
            if (!key.getNamespace().equals(IndComplex.MODID) || mc.player == null) return;
            e.setCanceled(true);
            mc.player.closeContainer();
            GuideScreen.open(key.toString());
        }

        // one line of what the item is for
        @SubscribeEvent public static void tooltip(ItemTooltipEvent e) {
            var key = BuiltInRegistries.ITEM.getKey(e.getItemStack().getItem());
            if (!key.getNamespace().equals(IndComplex.MODID)) return;
            String tip = tips().get(key.getPath());
            if (tip == null) return;
            var l = e.getToolTip();
            for (Component c : l) if (c.getString().equals(tip)) return;
            l.add(Math.min(1, l.size()), Component.literal(tip).withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    }

    // ---- the clock
    private static void drawClock(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.options.hideGui || !GuideConfig.showClock()) return;
        var lv = mc.level;
        long tod = Hours.tod(lv);
        String l1 = Hours.clock(tod) + "   Day " + (lv.getDayTime() / 24000L + 1);
        String l2; int col = 0xFFE6EAF0;
        if (lv.dimensionType().hasFixedTime()) l2 = null;
        else if (tod >= Hours.OPEN_TICK && tod < Hours.CLOSE_TICK) {
            long left = Hours.CLOSE_TICK - tod, min = (left + 1199) / 1200;
            l2 = min <= 1 ? "Shops close in under 1 min" : "Shops close in " + min + " min";
            col = left <= 1000 ? 0xFFFBBF24 : 0xFF8FD6A4;
        } else {
            long left = (24000 - tod + Hours.OPEN_TICK + 1199) / 1200;
            l2 = "Shops closed, open " + Hours.opensAt() + " (" + left + " min)";
            col = 0xFFF87171;
        }
        var f = mc.font;
        int w = Math.max(f.width(l1), l2 == null ? 0 : f.width(l2)) + 10, h = l2 == null ? 14 : 24;
        int rows = 0; boolean good = false, bad = false;
        for (MobEffectInstance ei : mc.player.getActiveEffects()) { if (ei.getEffect().value().isBeneficial()) good = true; else bad = true; }
        if (good) rows++; if (bad) rows++;
        int y = 2 + Math.max(rows * 25, ClientWanted.level > 0 ? 30 : 0);
        int x = g.guiWidth() - w - 2;
        g.fill(x, y, x + w, y + h, 0x99000000);
        g.fill(x, y, x + 2, y + h, l2 == null ? 0xFF8794A8 : (col | 0xFF000000));
        g.drawString(f, l1, x + 6, y + 3, 0xFFFFFFFF, true);
        if (l2 != null) g.drawString(f, l2, x + 6, y + 13, col, true);
    }
}
