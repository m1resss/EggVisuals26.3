package egg.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import egg.client.module.ModuleManager;
import egg.client.module.render.SmoothEat;
import egg.client.module.render.SwingAnimation;
import egg.client.module.render.ViewModel;
import egg.client.render.world.HandFrostRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class HeldItemRendererMixin {

    @Shadow
    protected abstract void swingArm(float swingProgress, PoseStack matrices, int armSign, HumanoidArm arm);

    @Unique
    private float egg$currentEquipProgress;

    @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
    private void onRenderFirstPersonItemHead(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState hands, float tickDelta, float pitch, InteractionHand hand, float swingProgress, ItemStack stack, float equipProgress, PoseStack matrices, SubmitNodeCollector renderCommands, int light, CallbackInfo ci) {
        this.egg$currentEquipProgress = equipProgress;
        if (egg.client.cosmetic.watch.WatchAnimator.getInstance().renderWatchInspection((FirstPersonHandsAndItemsRenderer)(Object)this, Minecraft.getInstance().player, hand, matrices, renderCommands, light)) {
            ci.cancel();
        }
    }

    @Redirect(
            method = "submitArmWithItem",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/FirstPersonHandsAndItemsRenderer;swingArm(FLcom/mojang/blaze3d/vertex/PoseStack;ILnet/minecraft/world/entity/HumanoidArm;)V",
                    ordinal = 2
            )
    )
    private void egg$redirectSwingArm(FirstPersonHandsAndItemsRenderer instance, float swingProgress, PoseStack matrices, int armSign, HumanoidArm arm) {
        SwingAnimation swing = SwingAnimation.getInstance();
        Minecraft mc = Minecraft.getInstance();
        if (swing != null && swing.isEnabled() && mc.player != null && (swing.isBothHands() || arm == mc.player.getMainArm())) {
            swing.applySwing(matrices, swingProgress, this.egg$currentEquipProgress, arm);
        } else {
            this.swingArm(swingProgress, matrices, armSign, arm);
        }
    }

    @Inject(method = "submitArmWithItem", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER))
    private void onRenderFirstPersonItem(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState hands, float tickDelta, float pitch, InteractionHand hand, float swingProgress, ItemStack stack, float equipProgress, PoseStack matrices, SubmitNodeCollector renderCommands, int light, CallbackInfo ci) {
        ViewModel vm = ModuleManager.getInstance().getModule(ViewModel.class);
        if (vm != null && vm.isEnabled()) {
            vm.applyTransform(matrices, hand);
        }
    }

    @Inject(method = "submitArmWithItem", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
    private void egg$recordItemFrostTransform(PlayerRenderState player, FirstPersonHandsAndItemsRenderState hands,
                                             float tickDelta, float pitch, InteractionHand hand, float swing,
                                             ItemStack stack, float equip, PoseStack matrices,
                                             SubmitNodeCollector queue, int light, CallbackInfo ci) {
        if (!stack.isEmpty() && HandFrostRenderer.isCapturingArms()) HandFrostRenderer.recordItemMatrix(matrices);
    }

    @Inject(method = "renderMap", at = @At("HEAD"))
    private void egg$recordMapFrostTransform(PoseStack matrices, SubmitNodeCollector queue, int light, ItemStack stack,
                                           boolean mainHand, FirstPersonHandsAndItemsRenderState hands, CallbackInfo ci) {
        if (!stack.isEmpty() && HandFrostRenderer.isCapturingArms()) HandFrostRenderer.recordItemMatrix(matrices);
    }

    @ModifyConstant(method = "applyEatTransform", constant = @Constant(floatValue = 0.1f))
    private float modifyEatShake(float constant) {
        SmoothEat smoothEat = ModuleManager.getInstance().getModule(SmoothEat.class);
        if (smoothEat != null && smoothEat.isEnabled()) {
            return smoothEat.getStrength();
        }
        return constant;
    }
}
