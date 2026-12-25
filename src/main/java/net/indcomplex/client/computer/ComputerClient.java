package net.indcomplex.client.computer;

import net.indcomplex.IndComplex;
import net.indcomplex.computer.ComputerNet;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ComputerClient {
    private ComputerClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> ComputerNet.clientHandler = (pos, data) -> Minecraft.getInstance().execute(() -> {
            var mc = Minecraft.getInstance();
            if (mc.screen instanceof ComputerScreen s && s.at(pos)) s.apply(data);
            else if (data.getBoolean("open")) { ComputerScreen s = new ComputerScreen(pos); mc.setScreen(s); s.apply(data); }
        }));
    }
}
