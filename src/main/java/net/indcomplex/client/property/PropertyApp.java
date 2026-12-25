package net.indcomplex.client.property;

import net.indcomplex.IndComplex;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.property.Property;
import net.indcomplex.property.PropertyNet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class PropertyApp {
    private PropertyApp() {}
    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> TabletApps.add(27, "property", "Property", 0xFF0F766E, () -> new ItemStack(Property.REALTY_DESK_ITEM.get()), () -> {
            CompoundTag t = new CompoundTag(); t.putString("op", "open");
            PacketDistributor.sendToServer(new PropertyNet.Act(t));
        }, () -> 0));
    }
}
