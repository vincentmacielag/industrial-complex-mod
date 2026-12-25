package net.indcomplex.client.prog3;

import net.indcomplex.IndComplex;
import net.indcomplex.prog3.Net;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CareerClient {
    private CareerClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> Net.clientHandler = data -> Minecraft.getInstance().execute(() -> {
            var mc = Minecraft.getInstance();
            if (mc.screen instanceof CareerScreen s) s.apply(data);
            else { CareerScreen s = new CareerScreen(); mc.setScreen(s); s.apply(data); }
        }));
    }
}
