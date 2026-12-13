package egg.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import egg.client.module.render.KillEffect;
import egg.client.render.BedrockRunState;
import egg.client.render.WalkAnimationHelper;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
public class BipedEntityModelMixin {
    @ModifyExpressionValue(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V",
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;walkAnimationSpeed:F", ordinal = 0))
    private float egg$shortenRunningStride(float amplitude, HumanoidRenderState state) {
        return amplitude * BedrockRunState.strideScale(state);
    }

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("HEAD"))
    private void egg$clearWalkBends(HumanoidRenderState state, CallbackInfo ci) {
        WalkAnimationHelper.clearBends((HumanoidModel<?>) (Object) this);
    }

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("RETURN"))
    private void egg$applyShahedWalkPose(HumanoidRenderState state, CallbackInfo ci) {
        WalkAnimationHelper.applyBiped(state, (HumanoidModel<?>) (Object) this);
        KillEffect.applyShahedPose(state, (HumanoidModel<?>) (Object) this);
        KillEffect.applyCrystalPose(state, (HumanoidModel<?>) (Object) this);
        KillEffect.applyFortnitePose(state, (HumanoidModel<?>) (Object) this);
        KillEffect.applyLotusPose(state, (HumanoidModel<?>) (Object) this);
    }
}
