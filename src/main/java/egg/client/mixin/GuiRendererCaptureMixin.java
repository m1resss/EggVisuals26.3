package egg.client.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import egg.client.render.hud.HudCaptureSurface;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.WindowRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(GuiRenderer.class)
public class GuiRendererCaptureMixin {
    @Redirect(method = "draw", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;mainRenderTarget()Lcom/mojang/blaze3d/pipeline/RenderTarget;"))
    private RenderTarget egg$hudFramebuffer(GameRenderer renderer) {
        return HudCaptureSurface.framebuffer(renderer.mainRenderTarget());
    }

    @Redirect(method = "draw", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/state/WindowRenderState;width:I"))
    private int egg$hudWidth(WindowRenderState window) {
        return HudCaptureSurface.isActive() ? HudCaptureSurface.width(0) * window.guiScale : window.width;
    }

    @Redirect(method = "draw", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/state/WindowRenderState;height:I"))
    private int egg$hudHeight(WindowRenderState window) {
        return HudCaptureSurface.isActive() ? HudCaptureSurface.height(0) * window.guiScale : window.height;
    }
}
