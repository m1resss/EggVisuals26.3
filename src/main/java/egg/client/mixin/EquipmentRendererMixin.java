package egg.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import egg.client.module.ModuleManager;
import egg.client.module.combat.HitColor;
import egg.client.module.render.KillEffect;
import egg.client.render.shader.Pipelines;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.renderer.rendertype.LayeringTransform;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.TextureTransform;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.function.Function;

@Mixin(EquipmentLayerRenderer.class)
public class EquipmentRendererMixin {
    @Unique
    private static final String egg$RENDER = "renderLayers(Lnet/minecraft/client/resources/model/EquipmentClientInfo$LayerType;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;II)V";
    @Unique
    private static final Function<Identifier, RenderType> egg$hurtArmor = Util.memoize(texture ->
            RenderType.create("egg_armor_hurt", RenderSetup.builder(Pipelines.ARMOR_HURT)
                    .withTexture("Sampler0", texture).useLightmap().useOverlay()
                    .setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING)
                    .affectsCrumbling().setOutline(RenderSetup.OutlineProperty.AFFECTS_OUTLINE).createRenderSetup()));

    @Unique
    private static final Function<Identifier, RenderType> egg$hurtArmorGlint = Util.memoize(texture ->
            RenderType.create("egg_armor_hurt_glint", RenderSetup.builder(Pipelines.ARMOR_HURT_GLINT)
                    .withTexture("Sampler0", texture)
                    .withTexture("GlintSampler", ItemFeatureRenderer.ENCHANTED_GLINT_ARMOR)
                    .setTextureTransform(TextureTransform.ARMOR_ENTITY_GLINT_TEXTURING)
                    .useLightmap().useOverlay()
                    .setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING)
                    .affectsCrumbling().setOutline(RenderSetup.OutlineProperty.AFFECTS_OUTLINE).createRenderSetup()));

    @Unique
    private static final Function<Identifier, RenderType> egg$iceFractureArmor = Util.memoize(texture ->
            RenderType.create("egg_ice_fracture_armor", RenderSetup.builder(Pipelines.ICE_FRACTURE_MODEL)
                    .withTexture("Sampler0", texture).useLightmap()
                    .setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING).createRenderSetup()));

    @WrapOperation(method = egg$RENDER, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/rendertype/RenderTypes;armorCutoutNoCull(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/rendertype/RenderType;"))
    private RenderType egg$armorLayer(Identifier texture, Operation<RenderType> original, @Local(argsOnly = true) Object state) {
        if (state instanceof LivingEntityRenderState living && KillEffect.isRenderingKillModel(living)) {
            return egg$iceFractureArmor.apply(texture);
        }
        return egg$hasHurtArmor(state) ? egg$hurtArmor.apply(texture) : original.call(texture);
    }

    @WrapOperation(method = egg$RENDER, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/rendertype/RenderTypes;armorCutoutNoCullGlint(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/rendertype/RenderType;"))
    private RenderType egg$armorGlintLayer(Identifier texture, Operation<RenderType> original, @Local(argsOnly = true) Object state) {
        if (state instanceof LivingEntityRenderState living && KillEffect.isRenderingKillModel(living)) {
            return egg$iceFractureArmor.apply(texture);
        }
        return egg$hasHurtArmor(state) ? egg$hurtArmorGlint.apply(texture) : original.call(texture);
    }

    @WrapOperation(method = egg$RENDER, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/rendertype/RenderTypes;armorTrim(Lnet/minecraft/resources/Identifier;Z)Lnet/minecraft/client/renderer/rendertype/RenderType;"))
    private RenderType egg$trimLayer(Identifier texture, boolean decal, Operation<RenderType> original, @Local(argsOnly = true) Object state) {
        if (!egg$hasHurtArmor(state)) return original.call(texture, decal);
        return decal ? egg$hurtTrimDecal.apply(texture) : egg$hurtArmor.apply(texture);
    }

    @ModifyArg(
        method = egg$RENDER,
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/OrderedSubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/UvMapping;I)V"
        ),
        index = 5
    )
    private int modifyArmorOverlay(int overlay, @Local(argsOnly = true) Object state) {
        return egg$hasHurtArmor(state) ? OverlayTexture.pack(0.0f, true) : overlay;
    }

    @Unique
    private static boolean egg$hasHurtArmor(Object state) {
        if (!(state instanceof LivingEntityRenderState livingState) || !livingState.hasRedOverlay) return false;
        HitColor hitColor = ModuleManager.getInstance().getModule(HitColor.class);
        return hitColor != null && hitColor.isEnabled() && hitColor.isColorArmor();
    }

    @Unique
    private static final Function<Identifier, RenderType> egg$hurtTrimDecal = Util.memoize(texture ->
                RenderType.create("egg_armor_hurt_decal",
                RenderSetup.builder(Pipelines.ARMOR_HURT_DECAL)
                        .withTexture("Sampler0", texture)
                        .useLightmap().useOverlay().setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING)
                        .affectsCrumbling().setOutline(RenderSetup.OutlineProperty.AFFECTS_OUTLINE).createRenderSetup()));
}
