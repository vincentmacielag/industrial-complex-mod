package net.indcomplex.client.trains;

import net.indcomplex.IndComplex;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.rail.Boards;
import net.indcomplex.rail.TrainsNet;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class TrainsClient {
    private TrainsClient() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(Boards.BE.get(), BoardRenderer::new);
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            TrainsNet.clientSink = t -> { if (Minecraft.getInstance().screen instanceof TrainsScreen s) s.apply(t); };
            TabletApps.add(35, "trains", "Trains", 0xFFB45309, () -> new ItemStack(Items.MINECART), () -> {
                TrainsScreen s = new TrainsScreen();
                Minecraft.getInstance().setScreen(s);
                PacketDistributor.sendToServer(new TrainsNet.Act("open", new CompoundTag()));
            }, () -> 0);
        });
    }
}
