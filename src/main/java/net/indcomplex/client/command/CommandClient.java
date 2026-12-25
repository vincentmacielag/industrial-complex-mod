package net.indcomplex.client.command;

import net.indcomplex.IndComplex;
import net.indcomplex.command.CommandNet;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CommandClient {
    private CommandClient() {}

    @SubscribeEvent
    public static void renderers(net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(net.indcomplex.command.Command.WALL_BE.get(), VideoWallRenderer::new);
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> CommandNet.clientHandler = (pos, data) -> Minecraft.getInstance().execute(() -> {
            var mc = Minecraft.getInstance();
            if (mc.screen instanceof CommandScreen s && s.at(pos)) s.apply(data);
            else if (data.getBoolean("open")) { CommandScreen s = new CommandScreen(pos); mc.setScreen(s); s.apply(data); }
        }));
    }
}
