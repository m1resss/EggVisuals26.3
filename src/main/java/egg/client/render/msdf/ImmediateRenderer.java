package egg.client.render.msdf;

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
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.vertex.VertexFormatElement;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.OptionalInt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

public final class ImmediateRenderer {

    private static final Matrix4f WORLD_PROJECTION = new Matrix4f();

    private static final Map<String, RenderPipeline> PIPELINES = new HashMap<>();

    private static RenderPipeline pipeline(boolean world, boolean textured, PrimitiveTopology mode, boolean additive) {        String key = (world ? "3d" : "2d") + "_" + (textured ? "tex_" : "") + mode.name().toLowerCase(java.util.Locale.ROOT) + (additive ? "_add" : "");
        return PIPELINES.computeIfAbsent(key, k -> {
            Identifier shader = Identifier.fromNamespaceAndPath("egg", textured ? "core/immediate_world_texture" : (world ? "core/immediate_world_color" : "core/immediate_color"));
            RenderPipelineBuilder builder = RenderPipelineBuilder.builder()
                    .withLocation(Identifier.fromNamespaceAndPath("egg", "pipeline/immediate_" + k))
                    .withVertexShader(shader)
                    .withFragmentShader(shader)
                    .withUniform("ImmediateData", UniformType.UNIFORM_BUFFER);

            builder.withBlend(additive ? (world ? BlendFunction.LIGHTNING : BlendFunction.ADDITIVE) : BlendFunction.TRANSLUCENT)
                    .withDepthTestFunction(CompareOp.ALWAYS_PASS)
                    .withDepthWrite(false)
                    .withCull(false);
            if (textured) {
                builder.withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, mode)
                        .withSampler("Sampler0");
            } else {
                builder.withVertexFormat(DefaultVertexFormat.POSITION_COLOR, mode);
            }
            RenderPipeline built = builder.build();
            return RenderPipelines.register(built);
        });
    }

    public static void init() {
        pipeline(false, false, PrimitiveTopology.TRIANGLE_STRIP, false);
        pipeline(false, false, PrimitiveTopology.DEBUG_LINES, false);
        pipeline(false, false, PrimitiveTopology.TRIANGLES, false);
        pipeline(false, false, PrimitiveTopology.LINES, false);
        pipeline(true, false, PrimitiveTopology.TRIANGLES, false);
        pipeline(true, false, PrimitiveTopology.DEBUG_LINES, false);
    }

    static {
        init();
    }

    public static void setWorldProjection(Matrix4f projection) {
        WORLD_PROJECTION.set(projection);
        a_projectionReady = true;
    }

    private static final VertexFormat WORLD_LINE_FORMAT = DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH;
    private static final int LINE_NORMAL_PAD = WORLD_LINE_FORMAT.getElements().stream()
            .filter(element -> element.name().equals(DefaultVertexFormat.NORMAL_SEMANTIC_NAME))
            .findFirst().orElseThrow().format().blockSize() - 3;
    private static final int LINE_VERTEX_SIZE = WORLD_LINE_FORMAT.getVertexSize();

    private static final RenderPipeline WORLD_LINE_PIPELINE = RenderPipelines.register(
            RenderPipelineBuilder.builder()
                    .withLocation(Identifier.fromNamespaceAndPath("egg", "pipeline/world_line"))
                    .withVertexShader(Identifier.fromNamespaceAndPath("egg", "core/world_line"))
                    .withFragmentShader(Identifier.fromNamespaceAndPath("egg", "core/world_line"))
                    .withVertexFormat(WORLD_LINE_FORMAT, PrimitiveTopology.TRIANGLES)
                    .withUniform("LineData", UniformType.UNIFORM_BUFFER)
                    .withBlend(BlendFunction.TRANSLUCENT)
                    .withDepthTestFunction(CompareOp.ALWAYS_PASS)
                    .withDepthWrite(false)
                    .withCull(false)
                    .build());

    public static Matrix4f worldLineProjView(Matrix4f modelView) {
        Matrix4f projView = new Matrix4f(WORLD_PROJECTION);
        Quaternionf cameraRotation = Minecraft.getInstance().gameRenderer.mainCamera().rotation();
        if (cameraRotation != null) {
            projView.mul(new Matrix4f().rotation(cameraRotation.conjugate(new Quaternionf())));
        }
        projView.mul(modelView);
        return projView;
    }

    public static void drawWorldLines(Matrix4f modelView, ByteBuffer data, int lineCount) {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.gameRenderer.mainRenderTarget() == null || lineCount <= 0) return;
        data.position(0);
        if (!data.hasRemaining()) return;

        Matrix4f projView = worldLineProjView(modelView);

        java.nio.FloatBuffer params = java.nio.FloatBuffer.allocate(4);
        params.put(client.getWindow().getWidth());
        params.put(client.getWindow().getHeight());
        params.put(0f);
        params.put(0f);
        params.rewind();

        GpuBuffer uniformBuffer = null;
        GpuBuffer vertexBuffer = null;
        try {
            java.nio.ByteBuffer uboData = MemoryUtil.memAlloc(80);
            projView.get(0, uboData);
            uboData.putFloat(64, params.get(0));
            uboData.putFloat(68, params.get(1));
            uboData.putFloat(72, 0f);
            uboData.putFloat(76, 0f);
            uniformBuffer = RenderSystem.getDevice().createBuffer(
                    () -> "egg:world_line_uniform",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST,
                    uboData);
            MemoryUtil.memFree(uboData);

            data.position(0);
            vertexBuffer = RenderSystem.getDevice().createBuffer(
                    () -> "egg:world_line_vertices",
                    GpuBuffer.USAGE_VERTEX,
                    data);

            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            try (RenderPass pass = encoder.createRenderPass(
                    () -> "egg:world_lines_pass",
                    client.gameRenderer.mainRenderTarget().getColorTextureView(),
                    java.util.Optional.empty())) {
                pass.setPipeline(RenderSystem.getCompiledPipeline(WORLD_LINE_PIPELINE));
                pass.setVertexBuffer(0, vertexBuffer.slice());
                pass.setUniform("LineData", uniformBuffer);
                pass.draw(lineCount * 6, 1, 0, 0);
            }
        } finally {
            if (uniformBuffer != null) uniformBuffer.close();
            if (vertexBuffer != null) vertexBuffer.close();
        }
    }

    public static void putWorldLineVertex(ByteBuffer buffer, float x, float y, float z,
                                          float dirX, float dirY, float dirZ,
                                          int r, int g, int b, int a, float signedWidth) {
        buffer.putFloat(x).putFloat(y).putFloat(z);
        buffer.put((byte) r).put((byte) g).put((byte) b).put((byte) a);
        buffer.put((byte) Math.round(dirX * 127.0f))
              .put((byte) Math.round(dirY * 127.0f))
              .put((byte) Math.round(dirZ * 127.0f));
        for (int i = 0; i < LINE_NORMAL_PAD; i++) {
            buffer.put((byte) 0);
        }
        buffer.putFloat(signedWidth);
    }

    public static int worldLineVertexSize() {
        return LINE_VERTEX_SIZE;
    }

    public static boolean projectionReady() {
        return a_projectionReady;
    }

    private static boolean a_projectionReady = false;

    public static void draw2D(PrimitiveTopology mode, ByteBuffer data, int vertexCount) {
        draw(false, false, mode, null, null, data, vertexCount);
    }

    public static void draw2DAdditive(PrimitiveTopology mode, ByteBuffer data, int vertexCount) {
        draw(false, false, mode, null, null, data, vertexCount, true);
    }

    public static void drawWorld(PrimitiveTopology mode, Matrix4f modelView, ByteBuffer data, int vertexCount) {
        drawWorld(mode, modelView, data, vertexCount, false);
    }

    public static void drawWorld(PrimitiveTopology mode, Matrix4f modelView, ByteBuffer data, int vertexCount, boolean additive) {
        draw(true, false, mode, modelView, null, data, vertexCount, additive);
    }

    public static void drawWorldTextured(GpuTextureView texture, Matrix4f modelView, ByteBuffer data, int vertexCount, boolean additive) {
        draw(true, true, PrimitiveTopology.TRIANGLES, modelView, texture, data, vertexCount, additive);
    }

    private static void draw(boolean world, boolean textured, PrimitiveTopology mode,
                             Matrix4f modelView, GpuTextureView texture, ByteBuffer data, int vertexCount) {
        draw(world, textured, mode, modelView, texture, data, vertexCount, false);
    }

    private static void draw(boolean world, boolean textured, PrimitiveTopology mode,
                             Matrix4f modelView, GpuTextureView texture, ByteBuffer data, int vertexCount, boolean additive) {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.gameRenderer.mainRenderTarget() == null || vertexCount <= 0) return;
        data.position(0);
        if (!data.hasRemaining()) return;
        if (!world && textured) return;

        RenderPipeline pipeline = pipeline(world, textured, mode, additive);
        data.position(0);
        GpuBuffer vertexBuffer = RenderSystem.getDevice().createBuffer(
                () -> "egg:immediate_vertices",
                GpuBuffer.USAGE_VERTEX,
                data);

        GpuBuffer uniformBuffer = null;
        if (world) {
            Matrix4f projView = new Matrix4f(WORLD_PROJECTION);

            Quaternionf cameraRotation = client.gameRenderer.mainCamera().rotation();
            if (cameraRotation != null) {
                projView.mul(new Matrix4f().rotation(cameraRotation.conjugate(new Quaternionf())));
            }
            projView.mul(modelView);
            ByteBuffer uboData = MemoryUtil.memAlloc(64);
            projView.get(uboData);

            uboData.rewind();
            uniformBuffer = RenderSystem.getDevice().createBuffer(
                    () -> "egg:immediate_uniform",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST,
                    uboData);
            MemoryUtil.memFree(uboData);
        } else {
            Matrix4f ortho = new Matrix4f().ortho(0.0f, (float) client.getWindow().getGuiScaledWidth(), (float) client.getWindow().getGuiScaledHeight(), 0.0f, -1000.0f, 1000.0f);
            ByteBuffer uboData = MemoryUtil.memAlloc(64);
            ortho.get(uboData);
            uboData.rewind();
            uniformBuffer = RenderSystem.getDevice().createBuffer(
                    () -> "egg:immediate_uniform_2d",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST,
                    uboData);
            MemoryUtil.memFree(uboData);
        }

        try {
            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            try (RenderPass pass = encoder.createRenderPass(
                    () -> "egg:immediate_pass",
                    client.gameRenderer.mainRenderTarget().getColorTextureView(),
                    java.util.Optional.empty())) {
                pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
                pass.setVertexBuffer(0, vertexBuffer.slice());
                if (uniformBuffer != null) {
                    pass.setUniform("ImmediateData", uniformBuffer);
                }
                if (textured) {
                    pass.setUniform("Sampler0", texture, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                }
                pass.draw(vertexCount, 1, 0, 0);
            }
        } finally {
            vertexBuffer.close();
            if (uniformBuffer != null) {
                uniformBuffer.close();
            }
        }
    }

    private static final org.joml.Vector4f COLOR_MODULATOR = new org.joml.Vector4f(1f, 1f, 1f, 1f);
    private static final org.joml.Vector3f MODEL_OFFSET = new org.joml.Vector3f(0f, 0f, 0f);
    private static final org.joml.Matrix4f TEXTURE_MATRIX = new org.joml.Matrix4f();

    private static com.mojang.renderpearl.api.buffers.GpuBufferSlice writeDynamicTransforms() {
        return RenderSystem.getDynamicUniforms()
                .writeTransform(RenderSystem.getModelViewMatrixCopy(), COLOR_MODULATOR, MODEL_OFFSET, TEXTURE_MATRIX);
    }

    public static void putVertexColor(ByteBuffer buffer, float x, float y, float z, int r, int g, int b, int a) {
        buffer.putFloat(x).putFloat(y).putFloat(z);
        buffer.put((byte) r).put((byte) g).put((byte) b).put((byte) a);
    }

    public static void putVertexTextured(ByteBuffer buffer, float x, float y, float z, float u, float v, int r, int g, int b, int a) {
        buffer.putFloat(x).putFloat(y).putFloat(z);
        buffer.putFloat(u).putFloat(v);
        buffer.put((byte) r).put((byte) g).put((byte) b).put((byte) a);
    }

    private ImmediateRenderer() {
    }
}
