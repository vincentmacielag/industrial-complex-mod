package net.indcomplex.client.townlife;

import net.indcomplex.IndComplex;
import net.indcomplex.townlife.TownNpc;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.resources.ResourceLocation;

public class TownNpcRenderer extends MobRenderer<TownNpc, PlayerModel<TownNpc>> {
    public TownNpcRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
        addLayer(new ItemInHandLayer<>(this, ctx.getItemInHandRenderer()));
    }
    @Override public ResourceLocation getTextureLocation(TownNpc n) { return net.indcomplex.client.people.PeopleClient.tex(n); }
    @Override protected boolean shouldShowName(TownNpc n) { return !TownClient.portrait && n.isCustomNameVisible() && entityRenderDispatcher.distanceToSqr(n) < 9 * 9 && net.minecraft.client.Minecraft.getInstance().player != null && net.minecraft.client.Minecraft.getInstance().player.hasLineOfSight(n); }
}
