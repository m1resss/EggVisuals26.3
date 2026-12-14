package egg.client.render.msdf.pipeline;

import egg.client.render.shader.RenderPipelineBuilder;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.render.hud.HudCaptureSurface;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;

public class TexturePipeline implements DrawBatcher.Batched {

    private static final Identifier PIPELINE_ID = Identifier.fromNamespaceAndPath("egg", "pipeline/texture");
    private static final Identifier VERTEX_SHADER = Identifier.fromNamespaceAndPath("egg", "core/texture");
    private static final Identifier FRAGMENT_SHADER = Identifier.fromNamespaceAndPath("egg", "core/texture");

    private static final float FIXED_GUI_SCALE = 2.0f;

    private static final RenderPipeline PIPELINE = RenderPipelines.register(
            RenderPipelineBuilder.builder(RenderPipelineBuilder.MATRICES_PROJECTION)
                    .withLocation(PIPELINE_ID)
                    .withVertexShader(VERTEX_SHADER)
                    .withFragmentShader(FRAGMENT_SHADER)
                    .withVertexFormat(egg.client.render.shader.CustomVertexFormats.EMPTY, PrimitiveTopology.TRIANGLES)
                    .withUniform("TextureData", UniformType.UNIFORM_BUFFER)
                    .withSampler("Sampler0")
                    .withBlend(BlendFunction.TRANSLUCENT)
                    .withDepthTestFunction(CompareOp.ALWAYS_PASS)
                    .withDepthWrite(false)
                    .withCull(false)
                    .build());

    private static final RenderPipeline GLOW_PIPELINE = RenderPipelines.register(
            RenderPipelineBuilder.builder(RenderPipelineBuilder.MATRICES_PROJECTION)
                    .withLocation(Identifier.fromNamespaceAndPath("egg", "pipeline/texture_glow"))
                    .withVertexShader(VERTEX_SHADER)
                    .withFragmentShader(FRAGMENT_SHADER)
                    .withVertexFormat(egg.client.render.shader.CustomVertexFormats.EMPTY, PrimitiveTopology.TRIANGLES)
                    .withUniform("TextureData", UniformType.UNIFORM_BUFFER)
                    .withSampler("Sampler0")
                    .withBlend(BlendFunction.LIGHTNING)
                    .withDepthTestFunction(CompareOp.ALWAYS_PASS)
                    .withDepthWrite(false)
                    .withCull(false)
                    .build());

    private static final RenderPipeline FROST_PIPELINE = RenderPipelines.register(
            RenderPipelineBuilder.builder(RenderPipelineBuilder.MATRICES_PROJECTION)
                    .withLocation(Identifier.fromNamespaceAndPath("egg", "pipeline/gui_frost"))
                    .withVertexShader(VERTEX_SHADER)
                    .withFragmentShader(Identifier.fromNamespaceAndPath("egg", "core/gui_frost"))
                    .withVertexFormat(egg.client.render.shader.CustomVertexFormats.EMPTY, PrimitiveTopology.TRIANGLES)
                    .withUniform("TextureData", UniformType.UNIFORM_BUFFER)
                    .withSampler("Sampler0")
                    .withBlend(BlendFunction.TRANSLUCENT)
                    .withDepthTestFunction(CompareOp.ALWAYS_PASS)
                    .withDepthWrite(false)
                    .withCull(false)
                    .build());

    private static final int BUFFER_SIZE = 256;

    private static final int UNIFORM_RING = 512;

    private record TexDraw(RenderPipeline pipeline, GpuTextureView view, GpuBuffer uniformBuffer, FilterMode filter) {
    }

    private GpuBuffer[] uniformBuffers;
    private int uniformRingIndex = 0;
    private GpuBuffer dummyVertexBuffer;
    private ByteBuffer dataBuffer;
    private boolean initialized = false;

    private final ArrayList<TexDraw> pendingDraws = new ArrayList<>();

    private final int batchLayer;

    private final java.util.Map<GpuTexture, GpuTextureView> textureViewCache = new java.util.HashMap<>();

    public TexturePipeline() {
        this(2);
    }

    public TexturePipeline(int batchLayer) {
        this.batchLayer = batchLayer;
    }

    private void ensureInitialized() {
        if (initialized)
            return;

        this.dataBuffer = MemoryUtil.memAlloc(BUFFER_SIZE);

        ByteBuffer dummyData = MemoryUtil.memAlloc(4);
        dummyData.putInt(0);
        dummyData.flip();
        this.dummyVertexBuffer = RenderSystem.getDevice().createBuffer(
                () -> "minecraft:texture_dummy_vertex",
                GpuBuffer.USAGE_VERTEX,
                dummyData);
        MemoryUtil.memFree(dummyData);

        this.uniformBuffers = new GpuBuffer[UNIFORM_RING];

        initialized = true;
    }

    private GpuBuffer nextUniformBuffer() {
        GpuBuffer buf = uniformBuffers[uniformRingIndex];
        if (buf == null) {
            final int idx = uniformRingIndex;
            buf = RenderSystem.getDevice().createBuffer(
                    () -> "minecraft:texture_uniform_" + idx,
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST,
                    BUFFER_SIZE);
            uniformBuffers[uniformRingIndex] = buf;
        }
        uniformRingIndex = (uniformRingIndex + 1) % UNIFORM_RING;
        return buf;
    }

    public void drawGlowTexture(Identifier textureId, float x, float y, float width, float height,
                               float u0, float v0, float u1, float v1,
                               int[] colors, float[] radii, float smoothness, float rotation) {
        queueDraw(textureId, x, y, width, height, u0, v0, u1, v1, colors, radii, smoothness, rotation, GLOW_PIPELINE);
    }

    public void drawTexture(Identifier textureId, float x, float y, float width, float height,
                            float u0, float v0, float u1, float v1,
                            int color, float radius, float smoothness) {
        drawTexture(textureId, x, y, width, height, u0, v0, u1, v1, color, radius, smoothness, 0f);
    }

    public void drawTexture(Identifier textureId, float x, float y, float width, float height,
                            float u0, float v0, float u1, float v1,
                            int color, float radius, float smoothness, float rotation) {
        queueDraw(textureId, x, y, width, height, u0, v0, u1, v1, color, radius, smoothness, rotation, PIPELINE);
    }

    private void queueDraw(Identifier textureId, float x, float y, float width, float height,
                           float u0, float v0, float u1, float v1,
                           int color, float radius, float smoothness, float rotation,
                           RenderPipeline pipeline) {
        Minecraft client = Minecraft.getInstance();
        if (client.gameRenderer.mainRenderTarget() == null) return;

        AbstractTexture texture = client.getTextureManager().getTexture(textureId);
        if (texture == null) return;

        GpuTexture gpuTexture = texture.getTexture();
        if (gpuTexture == null) return;

        queueDraw(getCachedTextureView(gpuTexture), x, y, width, height, u0, v0, u1, v1,
                color, radius, smoothness, rotation, pipeline);
    }

    public void drawPixelTexture(Identifier id, float x, float y, float size, float u, float v,
                                 float span, int color, float radius) {
        AbstractTexture texture = Minecraft.getInstance().getTextureManager().getTexture(id);
        if (texture == null || texture.getTexture() == null) return;
        queueDraw(getCachedTextureView(texture.getTexture()), x, y, size, size, u, v, u+span, v+span,
                color, radius, .5f, 0f, PIPELINE, FilterMode.NEAREST);
    }

    private void queueDraw(GpuTextureView textureView, float x, float y, float width, float height,
                           float u0, float v0, float u1, float v1,
                           int color, float radius, float smoothness, float rotation,
                           RenderPipeline pipeline) {
        queueDraw(textureView, x, y, width, height, u0, v0, u1, v1, color, radius, smoothness, rotation, pipeline, FilterMode.LINEAR);
    }

    private void queueDraw(GpuTextureView textureView, float x, float y, float width, float height,
                           float u0, float v0, float u1, float v1,
                           int color, float radius, float smoothness, float rotation,
                           RenderPipeline pipeline, FilterMode filter) {
        Minecraft client = Minecraft.getInstance();
        if (client.gameRenderer.mainRenderTarget() == null) return;

        ensureInitialized();

        float guiScale = (float) (client.getWindow() != null ? client.getWindow().getGuiScale() : 2.0);
        float screenWidth = client.getWindow() != null ? (float) HudCaptureSurface.width(client.getWindow().getGuiScaledWidth()) : 960f;
        float screenHeight = client.getWindow() != null ? (float) HudCaptureSurface.height(client.getWindow().getGuiScaledHeight()) : 540f;

        prepareUniformData(x, y, width, height, u0, v0, u1, v1,
                screenWidth, screenHeight, guiScale,
                color, radius, smoothness, rotation);

        GpuBuffer uniformBuffer = nextUniformBuffer();
        RenderSystem.getDevice().createCommandEncoder()
                .writeToBuffer(uniformBuffer.slice(0, dataBuffer.remaining()), dataBuffer);

        pendingDraws.add(new TexDraw(pipeline, textureView, uniformBuffer, filter));

        if (DrawBatcher.isEnabled()) {
            DrawBatcher.register(this);

            if (pendingDraws.size() >= UNIFORM_RING) {
                DrawBatcher.drawImmediate(this);
            }
        } else {
            DrawBatcher.flushPending();
            DrawBatcher.drawImmediate(this);
        }
    }

    public void drawTexture(Identifier textureId, float x, float y, float width, float height,
                            float u0, float v0, float u1, float v1,
                            int[] colors, float[] radii, float smoothness) {
        drawTexture(textureId, x, y, width, height, u0, v0, u1, v1, colors, radii, smoothness, 0f);
    }

    public void drawTexture(Identifier textureId, float x, float y, float width, float height,
                            float u0, float v0, float u1, float v1,
                            int[] colors, float[] radii, float smoothness, float rotation) {
        queueDraw(textureId, x, y, width, height, u0, v0, u1, v1, colors, radii, smoothness, rotation, PIPELINE);
    }

    private void queueDraw(Identifier textureId, float x, float y, float width, float height,
                           float u0, float v0, float u1, float v1,
                           int[] colors, float[] radii, float smoothness, float rotation,
                           RenderPipeline pipeline) {
        Minecraft client = Minecraft.getInstance();
        if (client.gameRenderer.mainRenderTarget() == null) return;

        AbstractTexture texture = client.getTextureManager().getTexture(textureId);
        if (texture == null) return;

        GpuTexture gpuTexture = texture.getTexture();
        if (gpuTexture == null) return;

        queueDraw(getCachedTextureView(gpuTexture), x, y, width, height, u0, v0, u1, v1,
                colors, radii, smoothness, rotation, pipeline);
    }

    private void queueDraw(GpuTextureView textureView, float x, float y, float width, float height,
                           float u0, float v0, float u1, float v1,
                           int[] colors, float[] radii, float smoothness, float rotation,
                           RenderPipeline pipeline) {
        Minecraft client = Minecraft.getInstance();
        if (client.gameRenderer.mainRenderTarget() == null) return;

        ensureInitialized();

        float guiScale = (float) (client.getWindow() != null ? client.getWindow().getGuiScale() : 2.0);
        float screenWidth = client.getWindow() != null ? (float) HudCaptureSurface.width(client.getWindow().getGuiScaledWidth()) : 960f;
        float screenHeight = client.getWindow() != null ? (float) HudCaptureSurface.height(client.getWindow().getGuiScaledHeight()) : 540f;

        prepareUniformData(x, y, width, height, u0, v0, u1, v1,
                screenWidth, screenHeight, guiScale,
                colors, radii, smoothness, rotation);

        GpuBuffer uniformBuffer = nextUniformBuffer();
        RenderSystem.getDevice().createCommandEncoder()
                .writeToBuffer(uniformBuffer.slice(0, dataBuffer.remaining()), dataBuffer);

        pendingDraws.add(new TexDraw(pipeline, textureView, uniformBuffer, FilterMode.LINEAR));

        if (DrawBatcher.isEnabled()) {
            DrawBatcher.register(this);

            if (pendingDraws.size() >= UNIFORM_RING) {
                DrawBatcher.drawImmediate(this);
            }
        } else {

            DrawBatcher.flushPending();
            DrawBatcher.drawImmediate(this);
        }
    }

    public void drawTexture(GpuTextureView view, float x, float y, float width, float height, float radius) {
        queueDraw(view, x, y, width, height, 0.0f, 1.0f, 1.0f, 0.0f, 0xFFFFFFFF, radius, 1.0f, 0.0f, PIPELINE);
    }

    public void drawBlurTexture(GpuTextureView blurView, float x, float y, float width, float height,
                                float[] radii, float alpha) {
        drawBackdrop(blurView, x, y, width, height, radii, alpha, 1.0f, PIPELINE);
    }

    public void drawFrostTexture(GpuTextureView blurView, float x, float y, float width, float height,
                                 float radius, float alpha, float transmission) {
        drawBackdrop(blurView, x, y, width, height, new float[]{radius, radius, radius, radius},
                alpha, transmission, FROST_PIPELINE);
    }

    private void drawBackdrop(GpuTextureView blurView, float x, float y, float width, float height,
                              float[] radii, float alpha, float transmission, RenderPipeline pipeline) {
        Minecraft client = Minecraft.getInstance();
        if (client.gameRenderer.mainRenderTarget() == null || blurView == null || alpha <= 0.0f) return;

        float fbWidth = client.getWindow().getWidth();
        float fbHeight = client.getWindow().getHeight();
        if (fbWidth <= 0 || fbHeight <= 0) return;

        float guiScale = (float) (client.getWindow() != null ? client.getWindow().getGuiScale() : 2.0);
        float minU = x * guiScale / fbWidth;
        float maxU = (x + width) * guiScale / fbWidth;
        float minV = 1.0f - y * guiScale / fbHeight;
        float maxV = 1.0f - (y + height) * guiScale / fbHeight;

        int alphaByte = (int) (Math.min(1.0f, Math.max(0.0f, alpha)) * 255.0f);
        int tone = Math.round(Math.clamp(transmission, 0.0f, 1.0f) * 255.0f);
        int color = alphaByte << 24 | tone * 0x010101;
        queueDraw(blurView, x, y, width, height, minU, minV, maxU, maxV,
                new int[]{color}, radii, 1.0f, 0f, pipeline);
    }

    @Override
    public int batchLayer() {
        return this.batchLayer;
    }

    @Override
    public void uploadBatch(CommandEncoder encoder) {

    }

    @Override
    public void drawBatch(RenderPass pass) {
        if (pendingDraws.isEmpty()) return;

        var samplers = RenderSystem.getSamplerCache();

        RenderPipeline currentPipeline = null;
        for (TexDraw draw : pendingDraws) {
            if (draw.view().isClosed()) continue;
            if (draw.pipeline() != currentPipeline) {
                pass.setPipeline(RenderSystem.getCompiledPipeline(draw.pipeline()));
                pass.setVertexBuffer(0, dummyVertexBuffer.slice());
                currentPipeline = draw.pipeline();
            }
            pass.setUniform("Sampler0", draw.view(), samplers.getClampToEdge(draw.filter()));
            pass.setUniform("TextureData", draw.uniformBuffer());
            pass.draw(6, 1, 0, 0);
        }

        pendingDraws.clear();
    }

    @Override
    public void discardBatch() {
        pendingDraws.clear();
    }

    public void flush() {
        if (pendingDraws.isEmpty()) return;
        DrawBatcher.drawImmediate(this);
    }

    private void prepareUniformData(float x, float y, float w, float h,
                                    float u0, float v0, float u1, float v1,
                                    float screenWidth, float screenHeight, float guiScale,
                                    int color, float radius, float smoothness, float rotation) {
        dataBuffer.clear();

        dataBuffer.putFloat(screenWidth);
        dataBuffer.putFloat(screenHeight);
        dataBuffer.putFloat(smoothness);
        dataBuffer.putFloat(guiScale);

        dataBuffer.putFloat(x);
        dataBuffer.putFloat(y);
        dataBuffer.putFloat(w);
        dataBuffer.putFloat(h);

        dataBuffer.putFloat(u0);
        dataBuffer.putFloat(v0);
        dataBuffer.putFloat(u1);
        dataBuffer.putFloat(v1);

        dataBuffer.putFloat(radius);
        dataBuffer.putFloat(radius);
        dataBuffer.putFloat(radius);
        dataBuffer.putFloat(radius);

        float rotationRadians = (float) Math.toRadians(rotation);
        dataBuffer.putFloat(rotationRadians);
        dataBuffer.putFloat(0f);
        dataBuffer.putFloat(0f);
        dataBuffer.putFloat(0f);

        float a = ((color >>> 24) & 0xFF) / 255.0f;
        float r = ((color >>> 16) & 0xFF) / 255.0f;
        float g = ((color >>> 8) & 0xFF) / 255.0f;
        float b = (color & 0xFF) / 255.0f;

        for (int i = 0; i < 4; i++) {
            dataBuffer.putFloat(r);
            dataBuffer.putFloat(g);
            dataBuffer.putFloat(b);
            dataBuffer.putFloat(a);
        }

        dataBuffer.flip();
    }

    private void prepareUniformData(float x, float y, float w, float h,
                                    float u0, float v0, float u1, float v1,
                                    float screenWidth, float screenHeight, float guiScale,
                                    int[] colors, float[] radii, float smoothness, float rotation) {
        dataBuffer.clear();

        dataBuffer.putFloat(screenWidth);
        dataBuffer.putFloat(screenHeight);
        dataBuffer.putFloat(smoothness);
        dataBuffer.putFloat(guiScale);

        dataBuffer.putFloat(x);
        dataBuffer.putFloat(y);
        dataBuffer.putFloat(w);
        dataBuffer.putFloat(h);

        dataBuffer.putFloat(u0);
        dataBuffer.putFloat(v0);
        dataBuffer.putFloat(u1);
        dataBuffer.putFloat(v1);

        dataBuffer.putFloat(radii[0]);
        dataBuffer.putFloat(radii[1]);
        dataBuffer.putFloat(radii[2]);
        dataBuffer.putFloat(radii[3]);

        float rotationRadians = (float) Math.toRadians(rotation);
        dataBuffer.putFloat(rotationRadians);
        dataBuffer.putFloat(0f);
        dataBuffer.putFloat(0f);
        dataBuffer.putFloat(0f);

        for (int i = 0; i < 4; i++) {
            int color = i < colors.length ? colors[i] : colors[colors.length - 1];
            float a = ((color >> 24) & 0xFF) / 255.0f;
            float r = ((color >> 16) & 0xFF) / 255.0f;
            float g = ((color >> 8) & 0xFF) / 255.0f;
            float b = (color & 0xFF) / 255.0f;

            dataBuffer.putFloat(r);
            dataBuffer.putFloat(g);
            dataBuffer.putFloat(b);
            dataBuffer.putFloat(a);
        }

        dataBuffer.flip();
    }

    private GpuTextureView getCachedTextureView(GpuTexture gpuTexture) {
        GpuTextureView view = textureViewCache.get(gpuTexture);
        if (view == null || view.isClosed()) {
            textureViewCache.entrySet().removeIf(e -> {
                if (e.getKey().isClosed() || e.getValue().isClosed()) {
                    if (!e.getValue().isClosed()) e.getValue().close();
                    return true;
                }
                return false;
            });
            view = RenderSystem.getDevice().createTextureView(gpuTexture);
            textureViewCache.put(gpuTexture, view);
        }
        return view;
    }

    public void close() {
        pendingDraws.clear();
        for (GpuTextureView view : textureViewCache.values()) {
            if (!view.isClosed()) view.close();
        }
        textureViewCache.clear();
        if (uniformBuffers != null) {
            for (GpuBuffer buf : uniformBuffers) {
                if (buf != null) buf.close();
            }
            uniformBuffers = null;
        }
        uniformRingIndex = 0;
        if (dummyVertexBuffer != null) {
            dummyVertexBuffer.close();
            dummyVertexBuffer = null;
        }
        if (dataBuffer != null) {
            MemoryUtil.memFree(dataBuffer);
            dataBuffer = null;
        }
        initialized = false;
    }
}
