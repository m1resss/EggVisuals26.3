package egg.client.render.world;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import egg.client.module.render.HandVapor;
import egg.client.render.shader.FrameBufferPool;
import egg.client.render.shader.FullscreenPass;
import egg.client.render.shader.GlStateSnapshot;
import egg.client.render.shader.Pipelines;
import egg.client.ui.theme.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DynamicGpuDataStorage;
import net.minecraft.client.renderer.DynamicGpuDataStorageMapped;

import java.nio.ByteBuffer;

public final class HandVaporRenderer {
    private static TextureTarget colorCopy;
    private static TextureTarget depthCopy;
    private static TextureTarget maskA;
    private static TextureTarget maskB;
    private static DynamicGpuDataStorage<HandVaporUniform> uniforms;
    private static ByteBufferBuilder quadAllocator;
    private static long lastFrameNanos;
    private static float simTimeSec;

    private HandVaporRenderer() {
    }

    public static void render(Minecraft client) {
        HandVapor mod = HandVapor.getInstance();
        if (mod == null || !mod.isEnabled() || client == null || client.player == null || client.level == null) {
            return;
        }
        if (!client.options.getCameraType().isFirstPerson() || client.gui.hud.isHidden()) {
            return;
        }
        boolean hasItem = !client.player.getMainHandItem().isEmpty() || !client.player.getOffhandItem().isEmpty();
        String source = mod.getSourceMode();
        if (HandVapor.SOURCE_ITEM.equals(source) && !hasItem) return;
        if (HandVapor.SOURCE_HAND.equals(source) && hasItem) return;

        RenderTarget frame = client.gameRenderer.mainRenderTarget();
        if (frame == null || frame.getColorTextureView() == null || frame.getDepthTextureView() == null
                || frame.width <= 0 || frame.height <= 0) {
            return;
        }

        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : Math.clamp((now - lastFrameNanos) * 1.0e-9f, 0.001f, 0.05f);
        lastFrameNanos = now;
        simTimeSec += dt;

        int maskW = Math.max(1, frame.width / 4);
        int maskH = Math.max(1, frame.height / 4);
        colorCopy = resize(colorCopy, "Egg hand vapor color", frame.width, frame.height, false);
        depthCopy = resize(depthCopy, "Egg hand vapor depth", frame.width, frame.height, true);
        maskA = resize(maskA, "Egg hand vapor mask A", maskW, maskH, false);
        maskB = resize(maskB, "Egg hand vapor mask B", maskW, maskH, false);

        int primaryRgb;
        int accentRgb;
        float useSampled = 0.0f;
        String cMode = mod.getColorMode();
        if (HandVapor.COLOR_HAND_ITEM.equals(cMode)) {
            primaryRgb = Theme.getGradient1() & 0x00FFFFFF;
            accentRgb = Theme.getGradient2() & 0x00FFFFFF;
            useSampled = 1.0f;
        } else if (HandVapor.COLOR_CUSTOM.equals(cMode)) {
            primaryRgb = mod.getCustomColor() & 0x00FFFFFF;
            accentRgb = lighten(primaryRgb, 0.35f);
        } else if (HandVapor.COLOR_RAINBOW.equals(cMode)) {
            float hue = (simTimeSec * 0.16f) % 1.0f;
            primaryRgb = java.awt.Color.HSBtoRGB(hue, 0.78f, 1.0f) & 0x00FFFFFF;
            accentRgb = java.awt.Color.HSBtoRGB((hue + 0.14f) % 1.0f, 0.72f, 1.0f) & 0x00FFFFFF;
        } else {
            primaryRgb = Theme.getGradient1() & 0x00FFFFFF;
            accentRgb = Theme.getGradient2() & 0x00FFFFFF;
        }

        boolean isGl = GlStateSnapshot.isOpenGl();
        float topV = isGl ? 1.0f : 0.0f;
        float botV = 1.0f - topV;
        float aspect = frame.width / (float) Math.max(1, frame.height);

        try (var ignored = FullscreenPass.guardState()) {
            var nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            var linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
            FullscreenPass.blitUnflipped(Pipelines.COLOR_COPY, colorCopy, frame.getColorTextureView(), nearest, 0);
            depthCopy.copyDepthFrom(frame);

            // Pass 1: Extract quarter-res hand/item silhouette + color
            runQuadPass(Pipelines.HAND_VAPOR_MASK, maskA.getColorTextureView(), "Egg hand vapor mask",
                    colorCopy.getColorTextureView(), linear, depthCopy.getDepthTextureView(), nearest,
                    null, null, topV, botV, 255, 255, 255, 255);

            // Pass 2 & 3: Wide smooth 9-tap blur passes in quarter-res to eliminate all blocky corners
            int upBias = isGl ? 92 : 164; // slight downward sample bias = upward vapor spread
            runQuadPass(Pipelines.HAND_VAPOR_BLUR, maskB.getColorTextureView(), "Egg hand vapor blur 1",
                    maskA.getColorTextureView(), linear, null, null,
                    null, null, topV, botV, 56, upBias, 255, 255);
            runQuadPass(Pipelines.HAND_VAPOR_BLUR, maskA.getColorTextureView(), "Egg hand vapor blur 2",
                    maskB.getColorTextureView(), linear, null, null,
                    null, null, topV, botV, 112, upBias, 255, 255);

            // Pass 4: Composite organic curled vapor strictly behind the hand & held item
            if (uniforms == null) {
                uniforms = new DynamicGpuDataStorageMapped<>("EggHandVapor", 64, GpuBuffer.USAGE_UNIFORM, 8);
            }
            uniforms.endFrame();
            GpuBufferSlice slice = uniforms.writeData(new HandVaporUniform(
                    simTimeSec, mod.getHeight(), mod.getIntensity(), mod.getSpeed(),
                    mod.getTurbulence(), mod.getGlow(), useSampled, mod.isSurfaceMist() ? 1.0f : 0.0f,
                    ((primaryRgb >> 16) & 0xFF) / 255.0f,
                    ((primaryRgb >> 8) & 0xFF) / 255.0f,
                    (primaryRgb & 0xFF) / 255.0f,
                    isGl ? 1.0f : 0.0f,
                    ((accentRgb >> 16) & 0xFF) / 255.0f,
                    ((accentRgb >> 8) & 0xFF) / 255.0f,
                    (accentRgb & 0xFF) / 255.0f,
                    aspect
            ));

            runQuadPass(Pipelines.HAND_VAPOR, frame.getColorTextureView(), "Egg hand vapor composite",
                    maskA.getColorTextureView(), linear, depthCopy.getDepthTextureView(), nearest,
                    "HandVaporUniforms", slice, topV, botV, 255, 255, 255, 255);
        }
    }

    private static void runQuadPass(RenderPipeline pipeline, GpuTextureView target, String label,
                                    GpuTextureView tex0, GpuSampler sampler0,
                                    GpuTextureView tex1, GpuSampler sampler1,
                                    String uniformName, GpuBufferSlice uniformSlice,
                                    float topV, float botV, int r, int g, int b, int a) {
        if (quadAllocator == null) quadAllocator = new ByteBufferBuilder(256);
        try {
            BufferBuilder mesh = new BufferBuilder(quadAllocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            mesh.addVertex(-1f, 1f, 0f).setUv(0f, topV).setColor(r, g, b, a);
            mesh.addVertex(-1f, -1f, 0f).setUv(0f, botV).setColor(r, g, b, a);
            mesh.addVertex(1f, -1f, 0f).setUv(1f, botV).setColor(r, g, b, a);
            mesh.addVertex(1f, 1f, 0f).setUv(1f, topV).setColor(r, g, b, a);
            try (var built = mesh.buildOrThrow()) {
                var vertices = FrameBufferPool.createBuffer(() -> label + " vbo", built.vertexBuffer());
                var indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
                var indexBuffer = indices.getBuffer(built.drawState().indexCount());
                try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                        () -> label, target, java.util.Optional.empty())) {
                    pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
                    if (tex0 != null && sampler0 != null) pass.setUniform("Sampler0", tex0, sampler0);
                    if (tex1 != null && sampler1 != null) pass.setUniform("Sampler1", tex1, sampler1);
                    if (uniformName != null && uniformSlice != null) pass.setUniform(uniformName, uniformSlice);
                    pass.setVertexBuffer(0, vertices.slice());
                    pass.setIndexBuffer(indexBuffer, indices.type());
                    pass.drawIndexed(built.drawState().indexCount(), 1, 0, 0, 0);
                }
            }
        } finally {
            quadAllocator.discard();
        }
    }

    private static int lighten(int rgb, float amount) {
        int r = Math.min(255, Math.round(((rgb >> 16) & 0xFF) + (255 - ((rgb >> 16) & 0xFF)) * amount));
        int g = Math.min(255, Math.round(((rgb >> 8) & 0xFF) + (255 - ((rgb >> 8) & 0xFF)) * amount));
        int b = Math.min(255, Math.round((rgb & 0xFF) + (255 - (rgb & 0xFF)) * amount));
        return (r << 16) | (g << 8) | b;
    }

    private static TextureTarget resize(TextureTarget target, String name, int width, int height, boolean depth) {
        if (target == null) {
            return new TextureTarget(name, width, height, GpuFormat.RGBA8_UNORM, depth ? GpuFormat.D32_FLOAT : null);
        }
        if (target.width != width || target.height != height) {
            target.resize(width, height);
        }
        return target;
    }

    public static void reset() {
        lastFrameNanos = 0L;
    }

    public static void clearGpu() {
        lastFrameNanos = 0L;
        if (colorCopy != null) { colorCopy.destroyBuffers(); colorCopy = null; }
        if (depthCopy != null) { depthCopy.destroyBuffers(); depthCopy = null; }
        if (maskA != null) { maskA.destroyBuffers(); maskA = null; }
        if (maskB != null) { maskB.destroyBuffers(); maskB = null; }
        if (uniforms != null) { uniforms.close(); uniforms = null; }
        if (quadAllocator != null) { quadAllocator.close(); quadAllocator = null; }
    }

    private record HandVaporUniform(
            float time, float height, float intensity, float speed,
            float turbulence, float glow, float useSampled, float surfaceMist,
            float r1, float g1, float b1, float isGl,
            float r2, float g2, float b2, float aspect
    ) implements DynamicGpuDataStorage.DynamicGpuData {
        @Override
        public void write(ByteBuffer buf) {
            buf.putFloat(time).putFloat(height).putFloat(intensity).putFloat(speed);
            buf.putFloat(turbulence).putFloat(glow).putFloat(useSampled).putFloat(surfaceMist);
            buf.putFloat(r1).putFloat(g1).putFloat(b1).putFloat(isGl);
            buf.putFloat(r2).putFloat(g2).putFloat(b2).putFloat(aspect);
        }
    }
}
