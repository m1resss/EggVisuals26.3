package egg.client.mixin;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.blaze3d.vertex.PoseStack;
import egg.client.EggClient;
import egg.client.module.ModuleManager;
import egg.client.module.render.KillEffect;
import egg.client.module.render.TotemPop;
import egg.client.render.NaturalMotionBlurRenderer;
import egg.client.module.render.PearlPredict;
import egg.client.render.world.SodiumPearlTerrain;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.At.Shift;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;

@Mixin(LevelRenderer.class)
public abstract class WorldRendererMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void egg$naturalMotionBlurHead(
            GraphicsResourceAllocator objectAllocator,
            boolean renderOutline,
            CameraRenderState state,
            GpuBufferSlice fogBuffer,
            Vector4f fogColor,
            boolean renderSky,
            boolean cameraEntityInvisible,
            CallbackInfo ci
    ) {
        Camera camera = Minecraft.getInstance().gameRenderer.mainCamera();
        NaturalMotionBlurRenderer.INSTANCE.onWorldRenderHead(objectAllocator, camera, state.viewRotationMatrix, state.projectionMatrix);
    }

    @Inject(method = "submitEntities", at = @At("HEAD"))
    private void egg$naturalMotionBlurBeforeEntities(
            PoseStack matrices,
            LevelRenderState state,
            SubmitNodeCollector queue,
            CallbackInfo ci
    ) {
        NaturalMotionBlurRenderer.INSTANCE.onBeforeEntities();
    }

    @Inject(method = "submitEntities", at = @At("RETURN"))
    private void egg$queueKillEffectModels(PoseStack matrices, LevelRenderState state,
                                           SubmitNodeCollector queue, CallbackInfo ci) {
        KillEffect effect = ModuleManager.getInstance().getModule(KillEffect.class);
        if (effect != null) effect.queueModels(matrices, queue, state.cameraRenderState);
    }


    @Inject(method = "render", at = @At("TAIL"))
    private void egg$naturalMotionBlurTail(
            GraphicsResourceAllocator objectAllocator,
            boolean renderOutline,
            CameraRenderState state,
            GpuBufferSlice fogBuffer,
            Vector4f fogColor,
            boolean renderSky,
            boolean cameraEntityInvisible,
            CallbackInfo ci
    ) {
        NaturalMotionBlurRenderer.INSTANCE.onWorldRenderTail();
        if (SodiumPearlTerrain.LOADED) {
            PearlPredict effect = ModuleManager.getInstance().getModule(PearlPredict.class);
            if (effect != null && effect.isEnabled()) {
                effect.capture(Minecraft.getInstance().getDeltaTracker(), fogBuffer, fogColor, SodiumPearlTerrain::render);
            }
        }
    }

    @Inject(
            method = "submitBlockDestroyAnimation",
            at = @At("HEAD"),
            cancellable = true
    )
    private void onRenderBlockDamage(
            PoseStack matrices,
            SubmitNodeCollector immediate,
            LevelRenderState state,
            CallbackInfo ci
    ) {
        egg.client.module.render.BreakBlock bb = egg.client.module.ModuleManager.getInstance().getModule(egg.client.module.render.BreakBlock.class);
        if (bb != null && bb.isEnabled() && bb.shouldHideVanilla()) {
            ci.cancel();
        }
    }

    @Inject(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;execute(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder$Inspector;)V",
                    shift = Shift.AFTER
            )
    )
    private void onWorldRenderPostClouds(
            GraphicsResourceAllocator objectAllocator,
            boolean flag,
            CameraRenderState state,
            GpuBufferSlice gpuBufferSlice,
            Vector4f vector4f,
            boolean flag2,
            boolean cameraEntityInvisible,
            CallbackInfo callbackInfo
    ) {
        Minecraft client = Minecraft.getInstance();
        Camera camera = client.gameRenderer.mainCamera();
        TotemPop totemPop = ModuleManager.getInstance().getModule(TotemPop.class);
        if (totemPop != null) totemPop.renderSouls(camera, gpuBufferSlice);
        PearlPredict pearlPredict = ModuleManager.getInstance().getModule(PearlPredict.class);
        if (pearlPredict != null) pearlPredict.renderEchoes(camera, gpuBufferSlice);
        EggClient.renderWorld3DPostClouds(client.getDeltaTracker(), camera);
    }
}
