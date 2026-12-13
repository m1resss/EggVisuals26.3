package egg.client.render.msdf.pipeline;

import egg.client.render.shader.RenderPipelineBuilder;

import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

public class OutlinePipeline extends UniformArrayPipeline {

    private static final Identifier PIPELINE_ID = Identifier.fromNamespaceAndPath("egg", "pipeline/outline");
    private static final Identifier VERTEX_SHADER = Identifier.fromNamespaceAndPath("egg", "core/outline");
    private static final Identifier FRAGMENT_SHADER = Identifier.fromNamespaceAndPath("egg", "core/outline");

    private static final RenderPipeline PIPELINE = RenderPipelines.register(
            RenderPipelineBuilder.builder(RenderPipelineBuilder.MATRICES_PROJECTION)
                    .withLocation(PIPELINE_ID)
                    .withVertexShader(VERTEX_SHADER)
                    .withFragmentShader(FRAGMENT_SHADER)
                    .withVertexFormat(egg.client.render.shader.CustomVertexFormats.EMPTY, PrimitiveTopology.TRIANGLES)
                    .withUniform("OutlineData", UniformType.UNIFORM_BUFFER)
                    .withBlend(BlendFunction.TRANSLUCENT)
                    .withDepthTestFunction(CompareOp.ALWAYS_PASS)
                    .withDepthWrite(false)
                    .withCull(false)
                    .build()
    );

    private static final int MAX_OUTLINES = 64;
    private static final int OUTLINE_SIZE = 13 * 16;
    private static final int UNIFORM_RING = 32;

    public OutlinePipeline() {
        super("outline", PIPELINE, "OutlineData", MAX_OUTLINES, OUTLINE_SIZE, UNIFORM_RING);
    }

    @Override
    public int batchLayer() {
        return 1;
    }

    public void drawOutline(float x, float y, float width, float height,
                            int color, float thickness, float radius, float smoothness) {
        drawOutline(x, y, width, height, color, thickness, radius, radius, radius, radius, smoothness);
    }

    public void drawOutline(float x, float y, float width, float height,
                            int color, float thickness, float r0, float r1, float r2, float r3, float smoothness) {
        Minecraft client = Minecraft.getInstance();
        if (client.gameRenderer.mainRenderTarget() == null) return;

        ByteBuffer dataBuffer = beginItem();

        dataBuffer.putFloat(x);
        dataBuffer.putFloat(y);
        dataBuffer.putFloat(width);
        dataBuffer.putFloat(height);

        dataBuffer.putFloat(r0);
        dataBuffer.putFloat(r1);
        dataBuffer.putFloat(r2);
        dataBuffer.putFloat(r3);

        float a = ((color >>> 24) & 0xFF) / 255.0f;
        float r = ((color >>> 16) & 0xFF) / 255.0f;
        float g = ((color >>> 8) & 0xFF) / 255.0f;
        float b = (color & 0xFF) / 255.0f;

        for (int i = 0; i < 8; i++) {
            dataBuffer.putFloat(r);
            dataBuffer.putFloat(g);
            dataBuffer.putFloat(b);
            dataBuffer.putFloat(a);
        }

        for (int i = 0; i < 8; i++) {
            dataBuffer.putFloat(thickness);
        }

        dataBuffer.putFloat(smoothness);
        dataBuffer.putFloat(0f);
        dataBuffer.putFloat(0f);
        dataBuffer.putFloat(0f);

        endItem();
    }

    public void drawOutline(float x, float y, float width, float height,
                            int[] colors, float[] thicknesses, float[] radii, float smoothness) {
        Minecraft client = Minecraft.getInstance();
        if (client.gameRenderer.mainRenderTarget() == null) return;

        ByteBuffer dataBuffer = beginItem();

        dataBuffer.putFloat(x);
        dataBuffer.putFloat(y);
        dataBuffer.putFloat(width);
        dataBuffer.putFloat(height);

        dataBuffer.putFloat(radii[0]);
        dataBuffer.putFloat(radii[1]);
        dataBuffer.putFloat(radii[2]);
        dataBuffer.putFloat(radii[3]);

        for (int i = 0; i < 8; i++) {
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

        for (int i = 0; i < 8; i++) {
            float t = i < thicknesses.length ? thicknesses[i] : thicknesses[thicknesses.length - 1];
            dataBuffer.putFloat(t);
        }

        dataBuffer.putFloat(smoothness);
        dataBuffer.putFloat(0f);
        dataBuffer.putFloat(0f);
        dataBuffer.putFloat(0f);

        endItem();
    }
}
