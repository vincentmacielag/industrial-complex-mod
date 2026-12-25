package net.indcomplex.client.group;

import net.indcomplex.IndComplex;
import net.indcomplex.group.GroupNet;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class GroupClient {
    private GroupClient() {}

    @SubscribeEvent
    static void setup(FMLClientSetupEvent e) {
        GroupNet.clientHandler = (kind, data) -> Minecraft.getInstance().execute(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (kind.equals("open")) mc.setScreen(new GroupScreen(data));
            else if (mc.screen instanceof GroupScreen s) { if (kind.equals("found")) s.found(data); else s.update(data); }
        });
    }
}
