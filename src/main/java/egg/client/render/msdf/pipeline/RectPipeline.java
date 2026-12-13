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

public class RectPipeline extends UniformArrayPipeline {

    private static final Identifier PIPELINE_ID = Identifier.fromNamespaceAndPath("egg", "pipeline/rect");
    private static final Identifier VERTEX_SHADER = Identifier.fromNamespaceAndPath("egg", "core/rect");
    private static final Identifier FRAGMENT_SHADER = Identifier.fromNamespaceAndPath("egg", "core/rect");

    private static final RenderPipeline PIPELINE = RenderPipelines.register(
            RenderPipelineBuilder.builder(RenderPipelineBuilder.MATRICES_PROJECTION)
                    .withLocation(PIPELINE_ID)
                    .withVertexShader(VERTEX_SHADER)
                    .withFragmentShader(FRAGMENT_SHADER)
                    .withVertexFormat(egg.client.render.shader.CustomVertexFormats.EMPTY, PrimitiveTopology.TRIANGLES)
                    .withUniform("RectData", UniformType.UNIFORM_BUFFER)
                    .withBlend(BlendFunction.TRANSLUCENT)
                    .withDepthTestFunction(CompareOp.ALWAYS_PASS)
                    .withDepthWrite(false)
                    .withCull(false)
                    .build()
    );

    private static final int MAX_RECTS = 64;
    private static final int RECT_SIZE = 14 * 16;
    private static final int UNIFORM_RING = 32;

    private final int[] colors9 = new int[9];

    public RectPipeline() {
        super("rect", PIPELINE, "RectData", MAX_RECTS, RECT_SIZE, UNIFORM_RING);
    }

    @Override
    public int batchLayer() {
        return 0;
    }

    public void drawRect(float x, float y, float width, float height, int color, float radius) {
        Minecraft client = Minecraft.getInstance();
        if (client.gameRenderer.mainRenderTarget() == null) return;

        for (int i = 0; i < 9; i++) {
            colors9[i] = color;
        }

        appendRect(x, y, width, height,
                x, y, width, height,
                0f, radius, radius, radius, radius, 0f, 0f, 1f, 0);
        endItem();
    }

    public void drawGradient(float x, float y, float width, float height, float radius,
                             int cTL, int cTR, int cBL, int cBR) {
        Minecraft client = Minecraft.getInstance();
        if (client.gameRenderer.mainRenderTarget() == null) return;

        colors9[0] = cTL;
        colors9[1] = blend2(cTL, cTR);
        colors9[2] = cTR;
        colors9[3] = blend2(cTL, cBL);
        colors9[4] = blend4(cTL, cTR, cBR, cBL);
        colors9[5] = blend2(cTR, cBR);
        colors9[6] = cBL;
        colors9[7] = blend2(cBL, cBR);
        colors9[8] = cBR;

        appendRect(x, y, width, height,
                x, y, width, height,
                0f, radius, radius, radius, radius, 0f, 0f, 1f, 0);
        endItem();
    }

    public void drawRect(float x, float y, float width, float height,
                         int[] colors, float[] radii) {
        drawRect(x, y, width, height, colors, radii, 0f);
    }

    public void drawRect(float x, float y, float width, float height,
                         int[] colors, float[] radii, float innerBlur) {
        Minecraft client = Minecraft.getInstance();
        if (client.gameRenderer.mainRenderTarget() == null) return;

        convertTo9Colors(colors);

        appendRect(x, y, width, height,
                x, y, width, height,
                innerBlur, radii[0], radii[1], radii[2], radii[3], 0f, 0f, 1f, 0);
        endItem();
    }

    public void drawGlow(float x, float y, float width, float height,
                         int color, float radius, float glowSize, float strength) {
        drawGlow(x, y, width, height, color, radius, glowSize, strength, 1f);
    }

    public void drawGlow(float x, float y, float width, float height,
                         int color, float radius, float glowSize, float strength, float softness) {
        if (width <= 0 || height <= 0 || glowSize <= 0 || strength <= 0) return;

        Minecraft client = Minecraft.getInstance();
        if (client.gameRenderer.mainRenderTarget() == null) return;

        for (int i = 0; i < 9; i++) {
            colors9[i] = color;
        }
        float padding = Math.max(0.5f, glowSize);

        appendRect(x - padding, y - padding, width + padding * 2f, height + padding * 2f,
                x, y, width, height,
                0f, radius, radius, radius, radius, glowSize, strength, softness, color);
        endItem();
    }

    public void drawGlow(float x, float y, float width, float height,
                         int color, float[] radii, float glowSize, float strength) {
        drawGlow(x, y, width, height, color, radii, glowSize, strength, 1f);
    }

    public void drawGlow(float x, float y, float width, float height,
                         int color, float[] radii, float glowSize, float strength, float softness) {
        if (width <= 0 || height <= 0 || glowSize <= 0 || strength <= 0) return;

        Minecraft client = Minecraft.getInstance();
        if (client.gameRenderer.mainRenderTarget() == null) return;

        for (int i = 0; i < 9; i++) {
            colors9[i] = color;
        }
        float padding = Math.max(0.5f, glowSize);

        appendRect(x - padding, y - padding, width + padding * 2f, height + padding * 2f,
                x, y, width, height,
                0f, radii[0], radii[1], radii[2], radii[3], glowSize, strength, softness, color);
        endItem();
    }

    private static int blend2(int c1, int c2) {
        int a = (((c1 >>> 24)) + ((c2 >>> 24))) >> 1;
        int r = (((c1 >> 16) & 0xFF) + ((c2 >> 16) & 0xFF)) >> 1;
        int g = (((c1 >> 8) & 0xFF) + ((c2 >> 8) & 0xFF)) >> 1;
        int b = ((c1 & 0xFF) + (c2 & 0xFF)) >> 1;
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int blend4(int c1, int c2, int c3, int c4) {
        int a = (((c1 >>> 24)) + ((c2 >>> 24)) + ((c3 >>> 24)) + ((c4 >>> 24))) >> 2;
        int r = (((c1 >> 16) & 0xFF) + ((c2 >> 16) & 0xFF) + ((c3 >> 16) & 0xFF) + ((c4 >> 16) & 0xFF)) >> 2;
        int g = (((c1 >> 8) & 0xFF) + ((c2 >> 8) & 0xFF) + ((c3 >> 8) & 0xFF) + ((c4 >> 8) & 0xFF)) >> 2;
        int b = ((c1 & 0xFF) + (c2 & 0xFF) + (c3 & 0xFF) + (c4 & 0xFF)) >> 2;
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private void convertTo9Colors(int[] colors) {
        if (colors.length == 1) {
            for (int i = 0; i < 9; i++) {
                colors9[i] = colors[0];
            }
        } else if (colors.length == 4) {
            colors9[0] = colors[0];
            colors9[1] = blend2(colors[0], colors[1]);
            colors9[2] = colors[1];
            colors9[3] = blend2(colors[0], colors[3]);
            colors9[4] = blend4(colors[0], colors[1], colors[2], colors[3]);
            colors9[5] = blend2(colors[1], colors[2]);
            colors9[6] = colors[3];
            colors9[7] = blend2(colors[3], colors[2]);
            colors9[8] = colors[2];
        } else if (colors.length >= 9) {
            System.arraycopy(colors, 0, colors9, 0, 9);
        } else {
            for (int i = 0; i < 9; i++) {
                colors9[i] = colors[i % colors.length];
            }
        }
    }

    private void appendRect(float drawX, float drawY, float drawWidth, float drawHeight,
                            float x, float y, float width, float height,
                            float innerBlur, float r0, float r1, float r2, float r3,
                            float glowSize, float glowStrength, float glowSoftness, int glowColor) {
        ByteBuffer dataBuffer = beginItem();

        dataBuffer.putFloat(drawX);
        dataBuffer.putFloat(drawY);
        dataBuffer.putFloat(drawWidth);
        dataBuffer.putFloat(drawHeight);

        dataBuffer.putFloat(r0);
        dataBuffer.putFloat(r1);
        dataBuffer.putFloat(r2);
        dataBuffer.putFloat(r3);

        for (int i = 0; i < 9; i++) {
            int color = colors9[i];
            float a = ((color >>> 24)) / 255.0f;
            float r = ((color >> 16) & 0xFF) / 255.0f;
            float g = ((color >> 8) & 0xFF) / 255.0f;
            float bl = (color & 0xFF) / 255.0f;

            dataBuffer.putFloat(r);
            dataBuffer.putFloat(g);
            dataBuffer.putFloat(bl);
            dataBuffer.putFloat(a);
        }

        dataBuffer.putFloat(x);
        dataBuffer.putFloat(y);
        dataBuffer.putFloat(width);
        dataBuffer.putFloat(height);

        dataBuffer.putFloat(glowSize);
        dataBuffer.putFloat(glowStrength);
        dataBuffer.putFloat(Math.max(0.05f, glowSoftness));
        dataBuffer.putFloat(innerBlur);

        dataBuffer.putFloat(((glowColor >> 16) & 0xFF) / 255.0f);
        dataBuffer.putFloat(((glowColor >> 8) & 0xFF) / 255.0f);
        dataBuffer.putFloat((glowColor & 0xFF) / 255.0f);
        dataBuffer.putFloat(((glowColor >>> 24)) / 255.0f);
    }
}
