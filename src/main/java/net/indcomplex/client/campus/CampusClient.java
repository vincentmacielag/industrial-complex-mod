package net.indcomplex.client.campus;

import net.indcomplex.IndComplex;
import net.indcomplex.campus.CampusNet;
import net.indcomplex.client.news.TabletApps;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CampusClient {
    private CampusClient() {}

    public static void openSites() { Minecraft.getInstance().setScreen(new SitesScreen(false)); }

    @SubscribeEvent
    static void setup(FMLClientSetupEvent e) {
        CampusNet.clientHandler = (kind, data) -> Minecraft.getInstance().execute(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (!(mc.screen instanceof SitesScreen) && !data.getBoolean("quiet")) mc.setScreen(new SitesScreen(true));
            if (mc.screen instanceof SitesScreen s) s.got(kind, data);
        });
        TabletApps.add(43, "sites", "Sites", 0xFF8A6A3A, () -> new ItemStack(Items.SCAFFOLDING),
                () -> Minecraft.getInstance().setScreen(new SitesScreen(false)), () -> 0);
    }
}
