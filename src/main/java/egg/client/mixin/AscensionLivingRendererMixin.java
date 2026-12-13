package egg.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import egg.client.module.render.KillEffect;
import egg.client.render.shader.Pipelines;
import egg.client.render.world.TotemSoulRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Function;

@Mixin(LivingEntityRenderer.class)
public abstract class AscensionLivingRendererMixin {
    @Unique
    private static final Function<Identifier, RenderType> egg$iceFractureModel = Util.memoize(texture ->
            RenderType.create("egg_ice_fracture_model", RenderSetup.builder(Pipelines.ICE_FRACTURE_MODEL)
                    .withTexture("Sampler0", texture).useLightmap().createRenderSetup()));

    @Shadow public abstract Identifier getTextureLocation(LivingEntityRenderState state);

    @WrapOperation(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;getRenderType(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;ZZZ)Lnet/minecraft/client/renderer/rendertype/RenderType;"))
    private RenderType egg$ascensionLayer(LivingEntityRenderer<?, ?, ?> renderer, LivingEntityRenderState state,
                                           boolean visible, boolean translucent, boolean outline, Operation<RenderType> original) {
        if (KillEffect.isRenderingKillModel(state) && visible) return egg$iceFractureModel.apply(getTextureLocation(state));
        if (KillEffect.isRenderingAscension(state)) return RenderTypes.entityTranslucent(getTextureLocation(state));
        return original.call(renderer, state, visible, translucent, outline);
    }

    @ModifyExpressionValue(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ARGB;multiply(II)I"))
    private int egg$ascensionOpacity(int color, @Local(argsOnly = true) LivingEntityRenderState state) {
        if (!KillEffect.isRenderingAscension(state)) return color;
        return (color & 0xFFFFFF) | 0x8C000000;
    }
    @Inject(method = "setupRotations", at = @At("HEAD"), cancellable = true)
    private void egg$keepAscensionUpright(LivingEntityRenderState state, PoseStack matrices,
                                          float bodyYaw, float baseScale, CallbackInfo ci) {
        if (!KillEffect.isRenderingUpright(state) && !TotemSoulRenderer.isRenderingSoul(state)) return;
        matrices.rotate(Axis.YP.rotationDegrees(180.0f - bodyYaw));
        ci.cancel();
    }
}
