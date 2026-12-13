package egg.client.render.shader;

import com.mojang.renderpearl.api.GpuFormat;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.MeshData;
import net.minecraft.client.Minecraft;

public enum ParticleBlurRenderer {
    INSTANCE;

    private TextureTarget captureTarget;
    private final PingPongBlurTarget blur = new PingPongBlurTarget("egg_particle_blur");

    public void renderMesh(RenderPipeline renderPipeline, MeshData builtBuffer, float f, float f2) {
        this.render(f, f2, () -> MeshDrawUtil.drawLabeled(renderPipeline, builtBuffer, "egg particles capture"));
    }

    public void render(float f, float f2, Runnable runnable) {
        RenderTarget framebuffer = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        if (framebuffer != null) {
            this.ensureTargets();
            RenderSystem.getDevice().createCommandEncoder().clearColorTexture(this.captureTarget.getColorTexture(), new org.joml.Vector4f());
            MeshDrawUtil.captureColor(this.captureTarget, runnable);

            GpuSampler gpuSampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);

            try (FullscreenPass.RenderStateGuard renderStateGuard = FullscreenPass.guardState()) {
                this.blur.blurFirstPassAlt(this.captureTarget.getColorTextureView(), f, f / 2.0F, gpuSampler);
            }

            int alpha = (int) (f2 * 255.0F);
            int i = (alpha << 24) | 0x00FFFFFF;
            FullscreenPass.compositeUnflipped(Pipelines.PARTICLE_FLUFF_COMPOSITE, framebuffer.getColorTextureView(), this.blur.getColorView(), gpuSampler, i);
        }
    }

    private void ensureTargets() {
        Window window = Minecraft.getInstance().getWindow();
        int i = Math.max(1, window.getWidth());
        int i2 = Math.max(1, window.getHeight());
        this.captureTarget = ensureTarget(this.captureTarget, "egg_particle_capture", i, i2);
        this.blur.resize(i / 2, i2 / 2);
    }

    private static TextureTarget ensureTarget(TextureTarget simpleFramebuffer, String string, int i, int i2) {
        if (simpleFramebuffer == null) {
            return new TextureTarget(string, i, i2, GpuFormat.RGBA8_UNORM, null);
        }

        if (simpleFramebuffer.width != i || simpleFramebuffer.height != i2) {
            simpleFramebuffer.resize(i, i2);
        }

        return simpleFramebuffer;
    }
}
