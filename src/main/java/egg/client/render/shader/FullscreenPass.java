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
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import java.util.OptionalInt;
import org.lwjgl.opengl.GL11;

public final class FullscreenPass {
    private static final ByteBufferBuilder QUAD_ALLOCATOR = new ByteBufferBuilder(256) {
        @Override
        public void close() {
            this.discard();
        }
    };

    private FullscreenPass() {
    }

    public static FullscreenPass.RenderStateGuard guardState() {
        return new FullscreenPass.RenderStateGuard();
    }

    private static float getTopV() {
        return GlStateSnapshot.isOpenGl() ? 1.0F : 0.0F;
    }

    private static float getNonGlFlag() {
        return GlStateSnapshot.isOpenGl() ? 0.0F : 1.0F;
    }

    public static void blitUnflipped(RenderPipeline renderPipeline, RenderTarget framebuffer, GpuTextureView gpuTextureView, GpuSampler gpuSampler, float f) {
        blitQuad(renderPipeline, framebuffer, gpuTextureView, gpuSampler, f, 1.0F);
    }

    public static void blit(RenderPipeline renderPipeline, RenderTarget framebuffer, GpuTextureView gpuTextureView, GpuSampler gpuSampler, float f) {
        blitQuad(renderPipeline, framebuffer, gpuTextureView, gpuSampler, f, getTopV());
    }

    private static void blitQuad(RenderPipeline renderPipeline, RenderTarget framebuffer, GpuTextureView gpuTextureView, GpuSampler gpuSampler, float f, float f2) {
        if (renderPipeline != null && framebuffer != null && gpuTextureView != null && gpuSampler != null) {
            try (ByteBufferBuilder bufferAllocator = QUAD_ALLOCATOR) {
                float f3 = 1.0F - f2;
                BufferBuilder bufferBuilder = new BufferBuilder(bufferAllocator, PrimitiveTopology.QUADS, CustomVertexFormats.POSITION_TEX_LINE_WIDTH);
                bufferBuilder.addVertex(-1.0F, 1.0F, 0.0F).setUv(0.0F, f2).setLineWidth(f);
                bufferBuilder.addVertex(-1.0F, -1.0F, 0.0F).setUv(0.0F, f3).setLineWidth(f);
                bufferBuilder.addVertex(1.0F, -1.0F, 0.0F).setUv(1.0F, f3).setLineWidth(f);
                bufferBuilder.addVertex(1.0F, 1.0F, 0.0F).setUv(1.0F, f2).setLineWidth(f);
                MeshData builtBuffer = bufferBuilder.build();
                if (builtBuffer == null) {
                    return;
                }

                drawFullscreenPipeline(renderPipeline, framebuffer, gpuTextureView, gpuSampler, builtBuffer, null);
            }
        }
    }

    public static void compositeUnflipped(RenderPipeline renderPipeline, GpuTextureView gpuTextureView, GpuTextureView gpuTextureView2, GpuSampler gpuSampler, int i) {
        compositeQuad(renderPipeline, gpuTextureView, gpuTextureView2, gpuSampler, i, null, 1.0F);
    }

    public static void composite(RenderPipeline renderPipeline, GpuTextureView gpuTextureView, GpuTextureView gpuTextureView2, GpuSampler gpuSampler, int i) {
        compositeQuad(renderPipeline, gpuTextureView, gpuTextureView2, gpuSampler, i, null, getTopV());
    }

    public static void compositeWithFlame(RenderPipeline renderPipeline, GpuTextureView gpuTextureView, GpuTextureView gpuTextureView2, GpuSampler gpuSampler, int i, GpuBufferSlice flameUniforms) {
        compositeQuad(renderPipeline, gpuTextureView, gpuTextureView2, gpuSampler, i, flameUniforms, getTopV());
    }

    private static void compositeQuad(RenderPipeline renderPipeline, GpuTextureView gpuTextureView, GpuTextureView gpuTextureView2, GpuSampler gpuSampler, int i, GpuBufferSlice flameUniforms, float f) {
        if (renderPipeline != null && gpuTextureView != null && gpuTextureView2 != null && gpuSampler != null) {
            try (ByteBufferBuilder bufferAllocator = QUAD_ALLOCATOR) {
                float f2 = 1.0F - f;
                BufferBuilder bufferBuilder = new BufferBuilder(bufferAllocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                bufferBuilder.addVertex(-1.0F, 1.0F, 0.0F).setUv(0.0F, f).setColor(i);
                bufferBuilder.addVertex(-1.0F, -1.0F, 0.0F).setUv(0.0F, f2).setColor(i);
                bufferBuilder.addVertex(1.0F, -1.0F, 0.0F).setUv(1.0F, f2).setColor(i);
                bufferBuilder.addVertex(1.0F, 1.0F, 0.0F).setUv(1.0F, f).setColor(i);
                MeshData builtBuffer = bufferBuilder.build();
                if (builtBuffer == null) {
                    return;
                }

                GpuBuffer gpuBuffer = FrameBufferPool.createBuffer(() -> "egg composite vbo", builtBuffer.vertexBuffer());
                var shapeIndexBuffer = RenderSystem.getSequentialBuffer(builtBuffer.drawState().primitiveTopology());
                GpuBuffer gpuBuffer2 = shapeIndexBuffer.getBuffer(builtBuffer.drawState().indexCount());
                GlStateSnapshot glStateSnapshot = GlStateSnapshot.capture();

                try {
                    MeshData builtBuffer2 = builtBuffer;

                    try (RenderPass renderPass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "egg composite", gpuTextureView, java.util.Optional.empty())) {
                        renderPass.setPipeline(RenderSystem.getCompiledPipeline(renderPipeline));
                        renderPass.setUniform("Sampler0", gpuTextureView2, gpuSampler);
                        if (flameUniforms != null) {
                            renderPass.setUniform("EggFlame", flameUniforms);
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
                    glStateSnapshot.restore();
                }
            }
        }
    }

    private static MeshData buildFullscreenQuad(ByteBufferBuilder bufferAllocator, float f) {
        BufferBuilder bufferBuilder = new BufferBuilder(bufferAllocator, PrimitiveTopology.QUADS, CustomVertexFormats.POSITION_TEX_LINE_WIDTH);
        bufferBuilder.addVertex(-1.0F, 1.0F, 0.0F).setUv(0.0F, 1.0F).setLineWidth(f);
        bufferBuilder.addVertex(-1.0F, -1.0F, 0.0F).setUv(0.0F, 0.0F).setLineWidth(f);
        bufferBuilder.addVertex(1.0F, -1.0F, 0.0F).setUv(1.0F, 0.0F).setLineWidth(f);
        bufferBuilder.addVertex(1.0F, 1.0F, 0.0F).setUv(1.0F, 1.0F).setLineWidth(f);
        return bufferBuilder.build();
    }

    public static void drawDischargeShell(
        RenderPipeline renderPipeline,
        GpuTextureView gpuTextureView,
        GpuTextureView gpuTextureView2,
        GpuTextureView gpuTextureView3,
        GpuSampler gpuSampler,
        int i,
        float f,
        float f2,
        float f3,
        float f4,
        float f5,
        float f6,
        float f7,
        float f8,
        float f9,
        float f10
    ) {
        if (renderPipeline != null && gpuTextureView != null && gpuTextureView2 != null && gpuTextureView3 != null && gpuSampler != null) {
            GpuBufferSlice gpuBufferSlice = FlameUniformStorage.write(
                new FlameUniforms(f, f2, f3, f4, f5, f6, f7, f8, getNonGlFlag(), f9, f10)
            );
            drawColoredComposite(renderPipeline, gpuTextureView, gpuTextureView2, gpuTextureView3, gpuSampler, i, gpuBufferSlice, "egg discharge shell");
        }
    }

    private static void drawColoredComposite(
        RenderPipeline renderPipeline, GpuTextureView gpuTextureView, GpuTextureView gpuTextureView2, GpuTextureView gpuTextureView3, GpuSampler gpuSampler, int i, GpuBufferSlice gpuBufferSlice, String string
    ) {
        drawColoredCompositeQuad(renderPipeline, gpuTextureView, gpuTextureView2, gpuTextureView3, gpuSampler, i, gpuBufferSlice, string, 1.0F);
    }

    private static void drawColoredCompositeQuad(
        RenderPipeline renderPipeline,
        GpuTextureView gpuTextureView,
        GpuTextureView gpuTextureView2,
        GpuTextureView gpuTextureView3,
        GpuSampler gpuSampler,
        int i,
        GpuBufferSlice gpuBufferSlice,
        String string,
        float f
    ) {
        try (ByteBufferBuilder bufferAllocator = QUAD_ALLOCATOR) {
            float f2 = 1.0F - f;
            BufferBuilder bufferBuilder = new BufferBuilder(bufferAllocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            bufferBuilder.addVertex(-1.0F, 1.0F, 0.0F).setUv(0.0F, f).setColor(i);
            bufferBuilder.addVertex(-1.0F, -1.0F, 0.0F).setUv(0.0F, f2).setColor(i);
            bufferBuilder.addVertex(1.0F, -1.0F, 0.0F).setUv(1.0F, f2).setColor(i);
            bufferBuilder.addVertex(1.0F, 1.0F, 0.0F).setUv(1.0F, f).setColor(i);
            MeshData builtBuffer = bufferBuilder.build();
            if (builtBuffer == null) {
                return;
            }

            GpuBuffer gpuBuffer = FrameBufferPool.createBuffer(() -> string + " vbo", builtBuffer.vertexBuffer());
            var shapeIndexBuffer = RenderSystem.getSequentialBuffer(builtBuffer.drawState().primitiveTopology());
            GpuBuffer gpuBuffer2 = shapeIndexBuffer.getBuffer(builtBuffer.drawState().indexCount());
            GlStateSnapshot glStateSnapshot = GlStateSnapshot.capture();

            try {
                MeshData builtBuffer2 = builtBuffer;

                try (RenderPass renderPass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> string, gpuTextureView, java.util.Optional.empty())) {
                    renderPass.setPipeline(RenderSystem.getCompiledPipeline(renderPipeline));
                    renderPass.setUniform("Sampler0", gpuTextureView2, gpuSampler);
                    renderPass.setUniform("Sampler1", gpuTextureView3, gpuSampler);
                    if (gpuBufferSlice != null) {
                        renderPass.setUniform("EggFlame", gpuBufferSlice);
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
                glStateSnapshot.restore();
            }
        }
    }

    private static void drawFullscreenPipeline(
        RenderPipeline renderPipeline, RenderTarget framebuffer, GpuTextureView gpuTextureView, GpuSampler gpuSampler, MeshData builtBuffer, GpuBufferSlice gpuBufferSlice
    ) {
        GpuBuffer gpuBuffer = FrameBufferPool.createBuffer(() -> "egg fullscreen pipeline vbo", builtBuffer.vertexBuffer());
        var shapeIndexBuffer = RenderSystem.getSequentialBuffer(builtBuffer.drawState().primitiveTopology());
        GpuBuffer gpuBuffer2 = shapeIndexBuffer.getBuffer(builtBuffer.drawState().indexCount());
        MeshData builtBuffer2 = builtBuffer;

        try (RenderPass renderPass = RenderSystem.getDevice()
                .createCommandEncoder()
                .createRenderPass(() -> "egg fullscreen pipeline", framebuffer.getColorTextureView(), java.util.Optional.of(new org.joml.Vector4f()))) {
            renderPass.setPipeline(RenderSystem.getCompiledPipeline(renderPipeline));
            renderPass.setUniform("Sampler0", gpuTextureView, gpuSampler);
            if (gpuBufferSlice != null) {
                renderPass.setUniform("EggBlurRect", gpuBufferSlice);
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
    }

    public static void blitWithUniforms(RenderPipeline renderPipeline, RenderTarget framebuffer, GpuTextureView gpuTextureView, GpuSampler gpuSampler, GpuBufferSlice gpuBufferSlice) {
        blitWithUniformsQuad(renderPipeline, framebuffer, gpuTextureView, gpuSampler, gpuBufferSlice, getTopV());
    }

    private static void blitWithUniformsQuad(RenderPipeline renderPipeline, RenderTarget framebuffer, GpuTextureView gpuTextureView, GpuSampler gpuSampler, GpuBufferSlice gpuBufferSlice, float f) {
        if (renderPipeline != null && framebuffer != null && gpuTextureView != null && gpuSampler != null && gpuBufferSlice != null) {
            try (ByteBufferBuilder bufferAllocator = QUAD_ALLOCATOR) {
                float f2 = 1.0F - f;
                BufferBuilder bufferBuilder = new BufferBuilder(bufferAllocator, PrimitiveTopology.QUADS, CustomVertexFormats.POSITION_TEX_LINE_WIDTH);
                bufferBuilder.addVertex(-1.0F, 1.0F, 0.0F).setUv(0.0F, f).setLineWidth(0.0F);
                bufferBuilder.addVertex(-1.0F, -1.0F, 0.0F).setUv(0.0F, f2).setLineWidth(0.0F);
                bufferBuilder.addVertex(1.0F, -1.0F, 0.0F).setUv(1.0F, f2).setLineWidth(0.0F);
                bufferBuilder.addVertex(1.0F, 1.0F, 0.0F).setUv(1.0F, f).setLineWidth(0.0F);
                MeshData builtBuffer = bufferBuilder.build();
                if (builtBuffer == null) {
                    return;
                }

                drawFullscreenPipeline(renderPipeline, framebuffer, gpuTextureView, gpuSampler, builtBuffer, gpuBufferSlice);
            }
        }
    }

    public static void drawMotionBlur(
        RenderPipeline renderPipeline,
        RenderTarget framebuffer,
        GpuTextureView colorView,
        GpuTextureView depthView,
        GpuSampler gpuSampler,
        GpuSampler gpuSampler2,
        GpuBufferSlice gpuBufferSlice
    ) {
        if (renderPipeline != null && framebuffer != null && colorView != null && depthView != null && gpuBufferSlice != null) {
            try (ByteBufferBuilder bufferAllocator = QUAD_ALLOCATOR) {
                float f = getTopV();
                float f2 = 1.0F - f;
                BufferBuilder bufferBuilder = new BufferBuilder(bufferAllocator, PrimitiveTopology.QUADS, CustomVertexFormats.POSITION_TEX_LINE_WIDTH);
                bufferBuilder.addVertex(-1.0F, 1.0F, 0.0F).setUv(0.0F, f).setLineWidth(0.0F);
                bufferBuilder.addVertex(-1.0F, -1.0F, 0.0F).setUv(0.0F, f2).setLineWidth(0.0F);
                bufferBuilder.addVertex(1.0F, -1.0F, 0.0F).setUv(1.0F, f2).setLineWidth(0.0F);
                bufferBuilder.addVertex(1.0F, 1.0F, 0.0F).setUv(1.0F, f).setLineWidth(0.0F);
                MeshData builtBuffer = bufferBuilder.build();
                if (builtBuffer == null) {
                    return;
                }

                GpuBuffer gpuBuffer = FrameBufferPool.createBuffer(() -> "egg motion blur vbo", builtBuffer.vertexBuffer());
                var shapeIndexBuffer = RenderSystem.getSequentialBuffer(builtBuffer.drawState().primitiveTopology());
                GpuBuffer gpuBuffer2 = shapeIndexBuffer.getBuffer(builtBuffer.drawState().indexCount());
                MeshData builtBuffer2 = builtBuffer;

                try (RenderPass renderPass = RenderSystem.getDevice()
                        .createCommandEncoder()
                        .createRenderPass(() -> "egg motion blur", framebuffer.getColorTextureView(), java.util.Optional.empty())) {
                    renderPass.setPipeline(RenderSystem.getCompiledPipeline(renderPipeline));
                    renderPass.setUniform("Sampler0", colorView, gpuSampler);
                    renderPass.setUniform("Sampler1", depthView, gpuSampler2);
                    renderPass.setUniform("EggMotionBlur", gpuBufferSlice);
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
            }
        }
    }

    public static void drawMotionBlurAccum(
        RenderPipeline renderPipeline,
        RenderTarget framebuffer,
        GpuTextureView currentTex,
        GpuTextureView prevTex,
        GpuSampler gpuSampler,
        GpuBufferSlice gpuBufferSlice
    ) {
        if (renderPipeline != null && framebuffer != null && currentTex != null && prevTex != null && gpuBufferSlice != null) {
            try (ByteBufferBuilder bufferAllocator = QUAD_ALLOCATOR) {
                float f = getTopV();
                float f2 = 1.0F - f;
                BufferBuilder bufferBuilder = new BufferBuilder(bufferAllocator, PrimitiveTopology.QUADS, CustomVertexFormats.POSITION_TEX_LINE_WIDTH);
                bufferBuilder.addVertex(-1.0F, 1.0F, 0.0F).setUv(0.0F, f).setLineWidth(0.0F);
                bufferBuilder.addVertex(-1.0F, -1.0F, 0.0F).setUv(0.0F, f2).setLineWidth(0.0F);
                bufferBuilder.addVertex(1.0F, -1.0F, 0.0F).setUv(1.0F, f2).setLineWidth(0.0F);
                bufferBuilder.addVertex(1.0F, 1.0F, 0.0F).setUv(1.0F, f).setLineWidth(0.0F);
                MeshData builtBuffer = bufferBuilder.build();
                if (builtBuffer == null) {
                    return;
                }

                GpuBuffer gpuBuffer = FrameBufferPool.createBuffer(() -> "egg motion blur accum vbo", builtBuffer.vertexBuffer());
                var shapeIndexBuffer = RenderSystem.getSequentialBuffer(builtBuffer.drawState().primitiveTopology());
                GpuBuffer gpuBuffer2 = shapeIndexBuffer.getBuffer(builtBuffer.drawState().indexCount());
                MeshData builtBuffer2 = builtBuffer;

                try (RenderPass renderPass = RenderSystem.getDevice()
                        .createCommandEncoder()
                        .createRenderPass(() -> "egg motion blur accum", framebuffer.getColorTextureView(), java.util.Optional.empty())) {
                    renderPass.setPipeline(RenderSystem.getCompiledPipeline(renderPipeline));
                    renderPass.setUniform("Sampler0", currentTex, gpuSampler);
                    renderPass.setUniform("Sampler1", prevTex, gpuSampler);
                    renderPass.setUniform("EggAccumBlur", gpuBufferSlice);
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
            }
        }
    }

    public static final class RenderStateGuard implements AutoCloseable {
        private final GlStateSnapshot glState = GlStateSnapshot.capture();
        private final boolean openGl = GlStateSnapshot.isOpenGl();
        private final int[] scissorBox = new int[4];
        private final boolean scissorEnabled;

        RenderStateGuard() {
            if (!this.openGl) {
                this.scissorEnabled = false;
            } else {
                GL11.glGetIntegerv(3088, this.scissorBox);
                this.scissorEnabled = GL11.glIsEnabled(3089);
            }
        }

        @Override
        public void close() {
            this.glState.restore();
            if (this.openGl) {
                GlStateManager._scissorBox(this.scissorBox[0], this.scissorBox[1], this.scissorBox[2], this.scissorBox[3]);
                if (this.scissorEnabled) {
                    GlStateManager._enableScissorTest();
                } else {
                    GlStateManager._disableScissorTest();
                }
            }
        }
    }
}
