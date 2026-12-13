package egg.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import egg.client.module.ModuleManager;
import egg.client.module.render.ItemESP;
import egg.client.module.render.ItemPhysic;
import egg.client.render.world.ItemGroundPose;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.state.ItemClusterRenderState;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntityRenderer.class)
public class ItemEntityRendererMixin {

    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("HEAD"))
    private void egg$renderFootprint(ItemEntityRenderState state, PoseStack matrices, SubmitNodeCollector queue,
                                     CameraRenderState camera, CallbackInfo ci) {
        ItemESP itemESP = ModuleManager.getInstance().getModule(ItemESP.class);
        if (itemESP != null) itemESP.renderFootprint(state, matrices, queue, camera);
    }

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;F)V", at = @At("TAIL"))
    private void egg$updateGroundPose(ItemEntity entity, ItemEntityRenderState state, float tickProgress, CallbackInfo ci) {
        ItemPhysic itemPhysic = ModuleManager.getInstance().getModule(ItemPhysic.class);
        ItemESP itemESP = ModuleManager.getInstance().getModule(ItemESP.class);
        boolean animate = itemPhysic != null && (itemPhysic.isEnabled() || itemESP != null && itemESP.isExhibit());
        ItemGroundPose pose = animate && !state.item.isEmpty() ? itemPhysic.poseFor(entity, state) : null;
        ItemGroundPose.Carrier carrier = (ItemGroundPose.Carrier) state;
        carrier.egg$setPose(pose);
        int rareColor = itemESP != null && itemESP.isEnabled() ? itemESP.resolveRareColor(entity.getItem()) : 0;
        carrier.egg$setRareColor(rareColor);
    }

    @WrapOperation(
            method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/ItemEntityRenderer;submitMultipleFromCount(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/ItemClusterRenderState;Lnet/minecraft/util/RandomSource;Lnet/minecraft/world/phys/AABB;)V")
    )
    private void wrapRenderStack(PoseStack matrices, SubmitNodeCollector queue, int light, ItemClusterRenderState itemStackState, RandomSource random, AABB box, Operation<Void> original, ItemEntityRenderState state, PoseStack ms, SubmitNodeCollector q, CameraRenderState camera) {
        ItemESP itemESP = ModuleManager.getInstance().getModule(ItemESP.class);
        ItemGroundPose pose = ((ItemGroundPose.Carrier) state).egg$getPose();
        if (pose == null) {
            if (itemESP == null || !itemESP.renderItem(state, matrices, queue, camera, light)) {
                original.call(matrices, queue, light, itemStackState, random, box);
            }
            return;
        }
        ItemPhysic itemPhysic = ModuleManager.getInstance().getModule(ItemPhysic.class);
        float scale = itemPhysic != null && itemPhysic.isEnabled() && itemPhysic.isSmall() ? 0.5f : 1f;
        float vanillaBob = Mth.sin((double) (state.ageInTicks / 10f + state.bobOffset)) * 0.1f + 0.1f;
        matrices.pushPose();
        matrices.rotate(Axis.YP.rotation(-ItemEntity.getSpin(state.ageInTicks, state.bobOffset)));
        matrices.translate(0f, -(vanillaBob - (float) box.minY + 0.0625f), 0f);
        pose.place(matrices, box, scale);
        if (itemESP == null || !itemESP.renderItem(state, matrices, queue, camera, light)) {
            ItemGroundPose.renderStack(state, matrices, queue, light, box, random);
            if (itemESP != null) itemESP.renderExhibit(state, matrices, queue, camera, box, pose);
        }
        matrices.popPose();
    }
}
