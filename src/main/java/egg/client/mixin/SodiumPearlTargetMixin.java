package egg.client.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import egg.client.render.world.PearlCameraRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.terrain.TerrainRenderPass", remap = false)
public abstract class SodiumPearlTargetMixin {
    @Inject(method = "getTarget", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void egg$targetPearlFramebuffer(CallbackInfoReturnable<RenderTarget> callback) {
        RenderTarget target = PearlCameraRenderer.getActiveTarget();
        if (target != null) callback.setReturnValue(target);
    }
}
