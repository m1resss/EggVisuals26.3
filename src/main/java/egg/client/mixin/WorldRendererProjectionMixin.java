package egg.client.mixin;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import egg.client.render.shader.ProjectionUtil;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class WorldRendererProjectionMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void egg$captureMatrices(
        GraphicsResourceAllocator objectAllocator,
        boolean outline,
        CameraRenderState camera,
        GpuBufferSlice fog,
        Vector4f fogColor,
        boolean sky,
        boolean cameraEntityInvisible,
        CallbackInfo callbackInfo
    ) {
        ProjectionUtil.updateMatrices(camera.viewRotationMatrix, camera.projectionMatrix);
    }
}
