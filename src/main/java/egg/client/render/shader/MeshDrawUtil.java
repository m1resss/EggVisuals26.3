package egg.client.render.shader;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.backend.opengl.GlStateManager;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;

import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.MeshData;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;

public final class MeshDrawUtil {
    private static final Vector4f WHITE = new Vector4f(1.0F, 1.0F, 1.0F, 1.0F);
    private static final Vector3f ZERO_OFFSET = new Vector3f();
    private static final Matrix4f IDENTITY = new Matrix4f();
    private static final int[] VIEWPORT = new int[4];
    private static final int[] SCISSOR = new int[4];
    private static RenderTarget captureTarget;

    private MeshDrawUtil() {
    }

    static void captureColor(RenderTarget target, Runnable draw) {
        RenderTarget previous = captureTarget;
        captureTarget = target;
        try {
            draw.run();
        } finally {
            captureTarget = previous;
        }
    }

    public static void draw(RenderPipeline renderPipeline, MeshData builtBuffer) {
        drawInternal(renderPipeline, builtBuffer, null, null, null);
    }

    public static void drawTextured(RenderPipeline renderPipeline, MeshData builtBuffer, Identifier identifier) {
        AbstractTexture abstractTexture = Minecraft.getInstance().getTextureManager().getTexture(identifier);
        drawInternal(renderPipeline, builtBuffer, null, abstractTexture.getTextureView(), abstractTexture.getSampler());
    }

    public static void drawWithTexture(RenderPipeline renderPipeline, MeshData builtBuffer, GpuTextureView gpuTextureView, GpuSampler gpuSampler) {
        drawInternal(renderPipeline, builtBuffer, null, gpuTextureView, gpuSampler);
    }

    public static void drawWithTwoTextures(RenderPipeline renderPipeline, MeshData builtBuffer, String label,
                                           GpuTextureView tex0, GpuSampler sampler0,
                                           GpuTextureView tex1, GpuSampler sampler1) {
        drawFull(renderPipeline, builtBuffer, label, tex0, sampler0, tex1, sampler1, null, null);
    }

    public static void drawWithTextureAndUniform(RenderPipeline pipeline, MeshData mesh, String label, GpuTextureView texture,
                                                 GpuSampler sampler, String uniformName, GpuBufferSlice uniform) {
        drawFull(pipeline, mesh, label, texture, sampler, uniformName, uniform);
    }

    public static void drawLabeled(RenderPipeline renderPipeline, MeshData builtBuffer, String string) {
        drawInternal(renderPipeline, builtBuffer, string, null, null);
    }

    public static void drawLabeledTextured(RenderPipeline renderPipeline, MeshData builtBuffer, String string, Identifier identifier) {
        AbstractTexture abstractTexture = Minecraft.getInstance().getTextureManager().getTexture(identifier);
        drawInternal(renderPipeline, builtBuffer, string, abstractTexture.getTextureView(), abstractTexture.getSampler());
    }

    public static void drawWithUniform(RenderPipeline renderPipeline, MeshData builtBuffer, String string, String string2, GpuBufferSlice gpuBufferSlice) {
        drawFull(renderPipeline, builtBuffer, string, null, null, string2, gpuBufferSlice);
    }

    private static void drawInternal(RenderPipeline renderPipeline, MeshData builtBuffer, String string, GpuTextureView gpuTextureView, GpuSampler gpuSampler) {
        drawFull(renderPipeline, builtBuffer, string, gpuTextureView, gpuSampler, null, null);
    }

    private static void drawFull(RenderPipeline renderPipeline, MeshData builtBuffer, String string, GpuTextureView gpuTextureView, GpuSampler gpuSampler, String string2, GpuBufferSlice gpuBufferSlice) {
        drawFull(renderPipeline, builtBuffer, string, gpuTextureView, gpuSampler, null, null, string2, gpuBufferSlice);
    }

    private static void drawFull(RenderPipeline renderPipeline, MeshData builtBuffer, String string, GpuTextureView gpuTextureView, GpuSampler gpuSampler, GpuTextureView gpuTextureViewExtra, GpuSampler gpuSamplerExtra, String string2, GpuBufferSlice gpuBufferSlice) {
        Minecraft minecraftClient = Minecraft.getInstance();
        RenderTarget framebuffer = minecraftClient.gameRenderer.mainRenderTarget();
        GpuBuffer gpuBuffer = FrameBufferPool.createBuffer(() -> "egg pipeline vbo", builtBuffer.vertexBuffer());
        var shapeIndexBuffer = RenderSystem.getSequentialBuffer(builtBuffer.drawState().primitiveTopology());
        GpuBuffer gpuBuffer2 = shapeIndexBuffer.getBuffer(builtBuffer.drawState().indexCount());
        GpuBufferSlice gpuBufferSlice2 = RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy(), WHITE, ZERO_OFFSET, IDENTITY);
        String string3 = string != null ? string : "Egg pipeline draw";
        boolean flag = GlStateSnapshot.isOpenGl();
        int i = flag ? GlStateManager.getFrameBuffer(36009) : 0;
        int i2 = flag ? GlStateManager.getFrameBuffer(36008) : 0;
        boolean flag2 = false;
        if (flag) {
            GL11.glGetIntegerv(2978, VIEWPORT);
            GL11.glGetIntegerv(3088, SCISSOR);
            flag2 = GL11.glIsEnabled(3089);
        }

        GpuTextureView gpuTextureView2 = captureTarget == null ? framebuffer.getColorTextureView() : captureTarget.getColorTextureView();
        GpuTextureView gpuTextureView3 = framebuffer.getDepthTextureView();

        try {
            MeshData builtBuffer2 = builtBuffer;

            try (RenderPass renderPass = RenderSystem.getDevice()
                    .createCommandEncoder()
                    .createRenderPass(() -> string3, gpuTextureView2, java.util.Optional.empty(), gpuTextureView3, OptionalDouble.empty())) {
                renderPass.setPipeline(RenderSystem.getCompiledPipeline(renderPipeline));
                RenderSystem.bindDefaultUniforms(renderPass);
                renderPass.setUniform("DynamicTransforms", gpuBufferSlice2);
                if (string2 != null && gpuBufferSlice != null) {
                    renderPass.setUniform(string2, gpuBufferSlice);
                }

                if (gpuTextureView != null && gpuSampler != null) {
                    renderPass.setUniform("Sampler0", gpuTextureView, gpuSampler);
                }

                if (gpuTextureViewExtra != null && gpuSamplerExtra != null) {
                    renderPass.setUniform("Sampler1", gpuTextureViewExtra, gpuSamplerExtra);
                }

                renderPass.setVertexBuffer(0, gpuBuffer.slice());
                renderPass.setIndexBuffer(gpuBuffer2, shapeIndexBuffer.type());
                renderPass.drawIndexed(builtBuffer.drawState().indexCount(), 1, 0, 0, 0);
            } catch (Throwable throwable) {
                if (builtBuffer2 != null) {
                    try {
                        builtBuffer2.close();
                    } catch (Throwable throwable2) {
                        throwable.addSuppressed(throwable2);
                    }
                }

                throw throwable;
            }

            if (builtBuffer != null) {
                builtBuffer.close();
            }
        } finally {
            if (flag) {
                GlStateManager._glBindFramebuffer(36009, i);
                GlStateManager._glBindFramebuffer(36008, i2);
                GlStateManager._viewport(VIEWPORT[0], VIEWPORT[1], VIEWPORT[2], VIEWPORT[3]);
                GlStateManager._scissorBox(SCISSOR[0], SCISSOR[1], SCISSOR[2], SCISSOR[3]);
                if (flag2) {
                    GlStateManager._enableScissorTest();
                } else {
                    GlStateManager._disableScissorTest();
                }
            }
        }
    }
}
