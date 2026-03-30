package site.chrithon.agenticbuddy.client.renderer;

import site.chrithon.agenticbuddy.entity.BuddyEntity;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;

public class BuddyRenderer extends MobRenderer<BuddyEntity, PlayerModel<BuddyEntity>> {
    // Default Steve texture
    private static final ResourceLocation TEXTURE = ResourceLocation.withDefaultNamespace("textures/entity/player/wide/steve.png");

    public BuddyRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
        this.addLayer(new ItemInHandLayer<BuddyEntity, PlayerModel<BuddyEntity>>(this, context.getItemInHandRenderer()));
    }

    @Override
    public void render(BuddyEntity entity, float entityYaw, float partialTicks, com.mojang.blaze3d.vertex.PoseStack matrixStack, net.minecraft.client.renderer.MultiBufferSource buffer, int packedLight) {
        this.getModel().crouching = entity.isSneakEnabled();
        super.render(entity, entityYaw, partialTicks, matrixStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(BuddyEntity entity) {
        return TEXTURE;
    }
}
