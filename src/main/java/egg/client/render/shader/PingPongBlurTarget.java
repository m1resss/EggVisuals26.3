package egg.client.render.shader;

import com.mojang.renderpearl.api.GpuFormat;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;

public final class PingPongBlurTarget {
    private final String name;
    private TextureTarget primary;
    private TextureTarget secondary;

    public PingPongBlurTarget(String string) {
        this.name = string;
    }

    public void resize(int i, int i2) {
        int i3 = Math.max(1, i);
        int i4 = Math.max(1, i2);
        this.primary = ensureSize(this.primary, this.name + "_a", i3, i4);
        this.secondary = ensureSize(this.secondary, this.name + "_b", i3, i4);
    }

    TextureTarget getFramebuffer() {
        return this.primary;
    }

    public GpuTextureView getColorView() {
        return this.primary != null ? this.primary.getColorTextureView() : null;
    }

    public void blur(GpuTextureView gpuTextureView, float f, float f2, GpuSampler gpuSampler) {
        FullscreenPass.blit(Pipelines.GLOW_BLUR, this.secondary, gpuTextureView, gpuSampler, f);
        FullscreenPass.blit(Pipelines.GLOW_BLUR, this.primary, this.secondary.getColorTextureView(), gpuSampler, -f2);
    }

    public void blurFirstPassAlt(GpuTextureView gpuTextureView, float f, float f2, GpuSampler gpuSampler) {
        FullscreenPass.blitUnflipped(Pipelines.GLOW_BLUR, this.secondary, gpuTextureView, gpuSampler, f);
        FullscreenPass.blit(Pipelines.GLOW_BLUR, this.primary, this.secondary.getColorTextureView(), gpuSampler, -f2);
    }

    public void close() {
        if (this.primary != null) {
            this.primary.destroyBuffers();
        }

        if (this.secondary != null) {
            this.secondary.destroyBuffers();
        }

        this.primary = null;
        this.secondary = null;
    }

    private static TextureTarget ensureSize(TextureTarget simpleFramebuffer, String string, int i, int i2) {
        if (simpleFramebuffer == null) {
            return new TextureTarget(string, i, i2, GpuFormat.RGBA8_UNORM, null);
        }

        if (simpleFramebuffer.width != i || simpleFramebuffer.height != i2) {
            simpleFramebuffer.resize(i, i2);
        }

        return simpleFramebuffer;
    }
}
