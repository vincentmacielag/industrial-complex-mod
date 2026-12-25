package net.indcomplex.client.space.screen;

import net.indcomplex.client.space.scene.WallRenderer;
import net.indcomplex.space.Flight;
import net.indcomplex.space.SpaceNet;
import net.indcomplex.space.console.WallBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** FEED client start: console and video packets, the console tabs and the wall panel. */
@EventBusSubscriber(modid = "indcomplex", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class FeedClient {
    private FeedClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        Views.register();
        SpaceNet.onConsole = (pos, t) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen instanceof ConsoleScreen c && c.pos.equals(pos)) c.apply(t);
            else if (t.getBoolean("open")) {
                ConsoleScreen c = new ConsoleScreen(pos);
                mc.setScreen(c);
                c.apply(t);
            }
        };
        SpaceNet.onFeed = t -> {
            Minecraft mc = Minecraft.getInstance();
            Flight f = Flight.fromPublic(t);
            if (mc.screen instanceof FeedScreen open && open.update(f)) return;
            Screen back = mc.screen instanceof ConsoleScreen ? mc.screen : null;
            mc.setScreen(new FeedScreen(f, t.getString("ownerName"), back));
        };
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(WallBlock.BE.get(), WallRenderer::new);
    }
}
