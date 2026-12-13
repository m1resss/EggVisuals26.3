package egg.client.render.msdf.pipeline;

import egg.client.render.shader.RenderPipelineBuilder;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.OptionalInt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

public final class BlurPipeline {

    private static final int MIP_COUNT = 4;
    private static final int MAX_PASS_OFFSET = 24;
    private static final int UNIFORM_SIZE = 16;

    private static final int UNIFORM_SLOTS = 8;

    private static final RenderPipeline DOWN_PIPELINE = RenderPipelines.register(
            RenderPipelineBuilder.builder(RenderPipelineBuilder.MATRICES_PROJECTION)
                    .withLocation(Identifier.fromNamespaceAndPath("egg", "pipeline/kawase_down"))
                    .withVertexShader(Identifier.fromNamespaceAndPath("egg", "core/kawase_down"))
                    .withFragmentShader(Identifier.fromNamespaceAndPath("egg", "core/kawase_down"))
                    .withVertexFormat(egg.client.render.shader.CustomVertexFormats.EMPTY, PrimitiveTopology.TRIANGLES)
                    .withUniform("KawaseData", UniformType.UNIFORM_BUFFER)
                    .withSampler("Sampler0")
                    .withDepthTestFunction(CompareOp.ALWAYS_PASS)
                    .withDepthWrite(false)
                    .withCull(false)
                    .build());

    private static final RenderPipeline UP_PIPELINE = RenderPipelines.register(
            RenderPipelineBuilder.builder(RenderPipelineBuilder.MATRICES_PROJECTION)
                    .withLocation(Identifier.fromNamespaceAndPath("egg", "pipeline/kawase_up"))
                    .withVertexShader(Identifier.fromNamespaceAndPath("egg", "core/kawase_up"))
                    .withFragmentShader(Identifier.fromNamespaceAndPath("egg", "core/kawase_up"))
                    .withVertexFormat(egg.client.render.shader.CustomVertexFormats.EMPTY, PrimitiveTopology.TRIANGLES)
                    .withUniform("KawaseData", UniformType.UNIFORM_BUFFER)
                    .withSampler("Sampler0")
                    .withDepthTestFunction(CompareOp.ALWAYS_PASS)
                    .withDepthWrite(false)
                    .withCull(false)
                    .build());

    private GpuTexture[] textures;
    private GpuTextureView[] views;
    private GpuBuffer[] uniformBuffers;
    private GpuBuffer dummyVertexBuffer;
    private ByteBuffer uniformDataBuffer;
    private int width;
    private int height;

    public void capture() {
        capture(14.0f);
    }

    public void capture(float strength) {
        capture(strength, 1);
    }

    public void capture(float strength, int downsample) {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.gameRenderer.mainRenderTarget() == null) return;
        int fbWidth = client.getWindow().getWidth();
        int fbHeight = client.getWindow().getHeight();
        if (fbWidth <= 0 || fbHeight <= 0) return;
        ensureSize(Math.max(1, fbWidth / downsample), Math.max(1, fbHeight / downsample));

        GpuTextureView screenView = client.gameRenderer.mainRenderTarget().getColorTextureView();
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();

        float maxOffset = Math.max(1.0f, strength / downsample);
        int slot = 0;
        runPass(encoder, DOWN_PIPELINE, screenView, views[0], slot++, 0.0f);
        for (int i = 0; i < MIP_COUNT - 1; i++) {
            runPass(encoder, DOWN_PIPELINE, views[i], views[i + 1], slot++, maxOffset * (i + 1) / 3.0f);
        }

        for (int i = MIP_COUNT - 1; i > 0; i--) {
            runPass(encoder, UP_PIPELINE, views[i], views[i - 1], slot++, maxOffset * i / 3.0f);
        }
    }

    public GpuTextureView view() {
        return views != null ? views[0] : null;
    }

    private void runPass(CommandEncoder encoder, RenderPipeline pipeline, GpuTextureView source,
                         GpuTextureView destination, int slot, float offset) {
        if (uniformDataBuffer == null) {
            uniformDataBuffer = MemoryUtil.memAlloc(UNIFORM_SIZE);
        }
        uniformDataBuffer.clear();
        uniformDataBuffer.putFloat(width).putFloat(height).putFloat(offset).putFloat(0.0f);
        uniformDataBuffer.flip();
        encoder.writeToBuffer(uniformBuffer(slot).slice(0, UNIFORM_SIZE), uniformDataBuffer);

        try (RenderPass pass = encoder.createRenderPass(
                () -> "egg:kawase_pass",
                destination,
                java.util.Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
            pass.setUniform("Sampler0", source, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("KawaseData", uniformBuffer(slot));
            pass.setVertexBuffer(0, dummyVertexBuffer().slice());
            pass.draw(6, 1, 0, 0);
        }
    }

    private void ensureSize(int newWidth, int newHeight) {
        if (views != null && width == newWidth && height == newHeight) return;
        closeTextures();
        this.width = newWidth;
        this.height = newHeight;
        this.textures = new GpuTexture[MIP_COUNT];
        this.views = new GpuTextureView[MIP_COUNT];
        for (int i = 0; i < MIP_COUNT; i++) {
            final int index = i;
            textures[i] = RenderSystem.getDevice().createTexture(
                    () -> "egg:blur_mip_" + index,
                    GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING,
                    GpuFormat.RGBA8_UNORM, newWidth, newHeight, 1, 1);
            views[i] = RenderSystem.getDevice().createTextureView(textures[i]);
        }
    }

    private GpuBuffer uniformBuffer(int slot) {
        if (uniformBuffers == null) {
            uniformBuffers = new GpuBuffer[UNIFORM_SLOTS];
        }
        if (uniformBuffers[slot] == null) {
            final int index = slot;
            uniformBuffers[slot] = RenderSystem.getDevice().createBuffer(
                    () -> "egg:blur_uniform_" + index,
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST,
                    UNIFORM_SIZE);
        }
        return uniformBuffers[slot];
    }

    private GpuBuffer dummyVertexBuffer() {
        if (dummyVertexBuffer == null) {
            ByteBuffer dummyData = MemoryUtil.memAlloc(4);
            dummyData.putInt(0);
            dummyData.flip();
            dummyVertexBuffer = RenderSystem.getDevice().createBuffer(
                    () -> "egg:blur_dummy_vertex",
                    GpuBuffer.USAGE_VERTEX,
                    dummyData);
            MemoryUtil.memFree(dummyData);
        }
        return dummyVertexBuffer;
    }

    private void closeTextures() {
        if (views != null) {
            for (GpuTextureView view : views) {
                if (view != null && !view.isClosed()) view.close();
            }
            views = null;
        }
        if (textures != null) {
            for (GpuTexture texture : textures) {
                if (texture != null && !texture.isClosed()) texture.close();
            }
            textures = null;
        }
    }

    public void close() {
        closeTextures();
        if (uniformDataBuffer != null) {
            MemoryUtil.memFree(uniformDataBuffer);
            uniformDataBuffer = null;
        }
        if (uniformBuffers != null) {
            for (GpuBuffer buffer : uniformBuffers) {
                if (buffer != null) buffer.close();
            }
            uniformBuffers = null;
        }
        if (dummyVertexBuffer != null) {
            dummyVertexBuffer.close();
            dummyVertexBuffer = null;
        }
        width = 0;
        height = 0;
    }
}
