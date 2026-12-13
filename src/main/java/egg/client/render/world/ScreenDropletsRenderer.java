package egg.client.render.world;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import egg.client.module.render.WorldTweaks;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.render.shader.FrameBufferPool;
import egg.client.render.shader.FullscreenPass;
import egg.client.render.shader.GlStateSnapshot;
import egg.client.render.shader.Pipelines;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DynamicGpuDataStorage;
import net.minecraft.client.renderer.DynamicGpuDataStorageMapped;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;

import java.nio.ByteBuffer;

/**
 * Fullscreen refractive rain & water lens droplets post-process for WorldTweaks.
 * Triggers during both custom WorldTweaks rain and vanilla rain (when exposed to sky),
 * as well as immediately upon surfacing from water.
 */
public final class ScreenDropletsRenderer {
    private static TextureTarget colorCopy;
    private static DynamicGpuDataStorage<DropletsUniform> uniforms;
    private static ByteBufferBuilder quadAllocator;

    private static long lastFrameNanos;
    private static float strength;
    private static float splash;
    private static float windShift;
    private static boolean wasUnderwater;
    private static final long START_NANOS = System.nanoTime();

    private ScreenDropletsRenderer() {}

    public static void reset() {
        strength = 0.0f;
        splash = 0.0f;
        windShift = 0.0f;
        wasUnderwater = false;
        lastFrameNanos = 0L;
    }

    public static void clearGpu() {
        if (colorCopy != null) {
            colorCopy.destroyBuffers();
            colorCopy = null;
        }
    }

    public static void render(Minecraft mc) {
        if (mc == null || mc.level == null || mc.player == null) {
            reset();
            return;
        }
        WorldTweaks tweaks = WorldTweaks.getInstance();
        if (tweaks == null || !tweaks.isScreenDropletsEnabled()) {
            strength = 0.0f;
            splash = 0.0f;
            wasUnderwater = false;
            lastFrameNanos = 0L;
            return;
        }

        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : Mth.clamp((now - lastFrameNanos) * 1.0e-9f, 0.001f, 0.08f);
        lastFrameNanos = now;

        boolean underwater = mc.player.isUnderWater();
        if (underwater) {
            wasUnderwater = true;
            splash = 0.0f;
            strength = Mth.lerp(1.0f - (float) Math.exp(-dt * 12.0f), strength, 0.0f);
            return;
        }
        if (wasUnderwater) {
            wasUnderwater = false;
            splash = 1.0f;
            strength = Math.max(strength, 0.92f);
        }

        // Rain intensity from either WorldTweaks custom weather OR vanilla Minecraft rain
        float customRain = tweaks.hasWeatherEffects() ? tweaks.frame().rain() : 0.0f;
        float vanillaRain = mc.level.getRainLevel(1.0f);
        float rain = Math.max(customRain, vanillaRain);

        BlockPos eyePos = BlockPos.containing(mc.player.getEyePosition());
        boolean underSky = mc.level.canSeeSky(eyePos);
        float pitchNorm = Mth.clamp(-mc.player.getXRot() / 90.0f, -1.0f, 1.0f); // +1 looking up, -1 looking down
        float pitchFactor = Mth.lerp((pitchNorm + 1.0f) * 0.5f, 0.55f, 1.18f);

        float rainTarget = (rain > 0.04f && underSky) ? Mth.clamp(rain * 0.92f * pitchFactor, 0.0f, 1.0f) : 0.0f;
        if (splash > 0.001f) {
            splash = Math.max(0.0f, splash - dt * 0.22f); // dries over ~4.5s
        }

        float targetStrength = Math.max(rainTarget, splash * 0.95f);
        float rate = targetStrength > strength ? 1.85f : 0.34f; // builds up naturally, dries slowly
        strength = Mth.lerp(1.0f - (float) Math.exp(-dt * rate), strength, targetStrength);
        if (strength < 0.004f && targetStrength <= 0.001f) {
            strength = 0.0f;
            return;
        }

        float targetWind = tweaks.hasWeatherEffects() ? tweaks.frame().windX() * 2.5f : 0.15f;
        windShift = Mth.lerp(1.0f - (float) Math.exp(-dt * 2.5f), windShift, targetWind);

        RenderTarget frame = mc.gameRenderer.mainRenderTarget();
        if (frame == null || frame.getColorTextureView() == null || frame.width <= 0 || frame.height <= 0) return;

        DrawBatcher.flushPending();
        colorCopy = resize(colorCopy, "Egg screen droplets color", frame.width, frame.height);

        boolean isGl = GlStateSnapshot.isOpenGl();
        float topV = isGl ? 1.0f : 0.0f;
        float botV = 1.0f - topV;
        float aspect = (float) frame.width / Math.max(1.0f, (float) frame.height);
        float timeSec = (now - START_NANOS) * 1.0e-9f;
        float density = Mth.clamp(0.75f + 0.35f * rain + 0.35f * splash, 0.65f, 1.35f);

        GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        GpuSampler linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);

        try (var ignored = FullscreenPass.guardState()) {
            FullscreenPass.blitUnflipped(Pipelines.COLOR_COPY, colorCopy, frame.getColorTextureView(), nearest, 0.0f);

            if (uniforms == null) {
                uniforms = new DynamicGpuDataStorageMapped<>("ScreenDroplets", 32, GpuBuffer.USAGE_UNIFORM, 8);
            }
            uniforms.endFrame();
            GpuBufferSlice slice = uniforms.writeData(new DropletsUniform(
                    timeSec, strength, aspect, isGl ? 1.0f : 0.0f,
                    windShift, splash, density, 0.0f
            ));

            drawPass(frame.getColorTextureView(), colorCopy.getColorTextureView(), linear, slice, topV, botV);
        }
    }

    private static void drawPass(GpuTextureView target, GpuTextureView src, GpuSampler sampler,
                                 GpuBufferSlice uniformSlice, float topV, float botV) {
        if (quadAllocator == null) quadAllocator = new ByteBufferBuilder(256);
        try {
            BufferBuilder mesh = new BufferBuilder(quadAllocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            mesh.addVertex(-1f, 1f, 0f).setUv(0f, topV).setColor(255, 255, 255, 255);
            mesh.addVertex(-1f, -1f, 0f).setUv(0f, botV).setColor(255, 255, 255, 255);
            mesh.addVertex(1f, -1f, 0f).setUv(1f, botV).setColor(255, 255, 255, 255);
            mesh.addVertex(1f, 1f, 0f).setUv(1f, topV).setColor(255, 255, 255, 255);
            try (var built = mesh.buildOrThrow()) {
                var vertices = FrameBufferPool.createBuffer(() -> "Egg screen droplets vbo", built.vertexBuffer());
                var indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
                var indexBuffer = indices.getBuffer(built.drawState().indexCount());
                try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                        () -> "Egg screen droplets", target, java.util.Optional.empty())) {
                    pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.SCREEN_DROPLETS));
                    pass.setUniform("Sampler0", src, sampler);
                    pass.setUniform("ScreenDropletsUniforms", uniformSlice);
                    pass.setVertexBuffer(0, vertices.slice());
                    pass.setIndexBuffer(indexBuffer, indices.type());
                    pass.drawIndexed(built.drawState().indexCount(), 1, 0, 0, 0);
                }
            }
        } finally {
            quadAllocator.discard();
        }
    }

    private static TextureTarget resize(TextureTarget target, String name, int width, int height) {
        if (target == null) {
            return new TextureTarget(name, width, height, GpuFormat.RGBA8_UNORM, null);
        }
        if (target.width != width || target.height != height) {
            target.resize(width, height);
        }
        return target;
    }

    private record DropletsUniform(
            float timeSec, float strength, float aspect, float isGl,
            float windShift, float splash, float density, float pad
    ) implements DynamicGpuDataStorage.DynamicGpuData {
        @Override
        public void write(ByteBuffer buf) {
            buf.putFloat(timeSec).putFloat(strength).putFloat(aspect).putFloat(isGl);
            buf.putFloat(windShift).putFloat(splash).putFloat(density).putFloat(pad);
        }
    }
}
