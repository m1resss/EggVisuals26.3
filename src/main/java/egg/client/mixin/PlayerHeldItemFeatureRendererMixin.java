package egg.client.mixin;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.PlayerItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(PlayerItemInHandLayer.class)
public abstract class PlayerHeldItemFeatureRendererMixin extends RenderLayer<AvatarRenderState, EntityModel<AvatarRenderState>> {

    public PlayerHeldItemFeatureRendererMixin(RenderLayerParent<AvatarRenderState, EntityModel<AvatarRenderState>> context) {
        super(context);
    }
}
