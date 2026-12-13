package egg.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import egg.client.render.world.WorldWeatherEffects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class WorldWeatherRendererMixin {
    @Shadow @Final private LevelTargetBundle targets;

    @Inject(method = "render", at = @At("HEAD"))
    private void egg$beginWeather(GraphicsResourceAllocator allocator, boolean outline, CameraRenderState camera,
                                  GpuBufferSlice fog, Vector4f fogColor, boolean sky,
                                  boolean cameraEntityInvisible, CallbackInfo ci) {
        WorldWeatherEffects.begin(camera.projectionMatrix.m11());
    }

    @Inject(method = "addSkyPass", at = @At("RETURN"))
    private void egg$weatherSky(FrameGraphBuilder graph, CameraRenderState camera, GpuBufferSlice fog, CallbackInfo ci) {
        WorldWeatherEffects.appendSky(Minecraft.getInstance(), graph, targets, camera);
    }

    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;execute(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder$Inspector;)V"))
    private void egg$weatherPost(GraphicsResourceAllocator allocator, boolean outline, CameraRenderState camera,
                                 GpuBufferSlice fog, Vector4f fogColor, boolean sky, boolean cameraEntityInvisible,
                                 CallbackInfo ci, @Local FrameGraphBuilder graph) {
        WorldWeatherEffects.appendWorld(Minecraft.getInstance(), graph, targets, camera);
    }

    @Inject(method = "submitEntities", at = @At("HEAD"))
    private void egg$weatherTerrain(PoseStack matrices, LevelRenderState state, SubmitNodeCollector commands, CallbackInfo ci) {
        WorldWeatherEffects.captureTerrain(Minecraft.getInstance());
    }
}
