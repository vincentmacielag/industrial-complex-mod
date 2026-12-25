package net.indcomplex.client.vehicles;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.vehicles.JetMissile;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

public class MissileRenderer extends EntityRenderer<JetMissile> {
    public MissileRenderer(EntityRendererProvider.Context c) { super(c); }
    @Override public ResourceLocation getTextureLocation(JetMissile e) { return ResourceLocation.withDefaultNamespace("textures/entity/boat/oak.png"); }
    @Override public boolean shouldRender(JetMissile e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) { return true; }
    @Override public void render(JetMissile e, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light) {
        ps.pushPose();
        ps.translate(0, 0.2, 0);
        float yRot = Mth.rotLerp(pt, e.yRotO, e.getYRot()), xRot = Mth.lerp(pt, e.xRotO, e.getXRot());
        ps.mulPose(Axis.YP.rotationDegrees(-yRot));
        ps.mulPose(Axis.XP.rotationDegrees(xRot));
        AirModels.missile(new RenderCtx(ps, buf, 0xF000F0), true, e.tickCount + pt);
        ps.popPose();
    }
}
