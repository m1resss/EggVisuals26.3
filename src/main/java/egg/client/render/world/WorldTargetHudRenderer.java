package egg.client.render.world;

import egg.client.module.render.Interface;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.shader.GlStateSnapshot;
import egg.client.render.shader.RenderPipelineBuilder;

import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.render.hud.HudCaptureSurface;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.util.ColorUtil;
import java.util.function.Consumer;
import net.minecraft.client.Camera;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

public final class WorldTargetHudRenderer {
    private static final float WORLD_PIXEL = 0.0118f;
    public static final int PADDING = 24;

    private static final RenderPipeline PANEL = RenderPipelines.register(
            RenderPipelineBuilder.builder()
                    .withLocation(Identifier.fromNamespaceAndPath("egg", "pipeline/target_hud_panel"))
                    .withVertexShader(Identifier.fromNamespaceAndPath("egg", "core/world/jump_caustic"))
                    .withFragmentShader(Identifier.fromNamespaceAndPath("egg", "core/world/target_hud_panel"))
                    .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
                    .withUniform("Projection", UniformType.UNIFORM_BUFFER)
                    .withSampler("Sampler0")
                    .withBlend(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA)
                    .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
                    .withDepthWrite(false)
                    .withCull(false)
                    .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
                    .build());

    private static final RenderPipeline PANEL_BLUR = RenderPipelines.register(
            RenderPipelineBuilder.builder()
                    .withLocation(Identifier.fromNamespaceAndPath("egg", "pipeline/target_hud_panel_blur"))
                    .withVertexShader(Identifier.fromNamespaceAndPath("egg", "core/world/target_hud_panel"))
                    .withFragmentShader(Identifier.fromNamespaceAndPath("egg", "core/world/target_hud_panel_blur"))
                    .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
                    .withUniform("Projection", UniformType.UNIFORM_BUFFER)
                    .withSampler("Sampler0")
                    .withSampler("Sampler1")
                    .withBlend(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA)
                    .withDepthTestFunction(CompareOp.GREATER_THAN_OR_EQUAL)
                    .withDepthWrite(false)
                    .withCull(false)
                    .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, PrimitiveTopology.QUADS)
                    .build());

    private final HudCaptureSurface surface = new HudCaptureSurface();
    private ByteBufferBuilder allocator;
    private LivingEntity trackedTarget;
    private Vec3 smoothedPos;
    private Vec3 front = new Vec3(0, 0, 1);
    private Vec3 right = new Vec3(1, 0, 0);
    private double smoothedEyeY;
    private float smoothedPitch;
    private long lastFrameNanos;

    public void reset() {
        trackedTarget = null;
        smoothedPos = null;
        front = new Vec3(0, 0, 1);
        right = new Vec3(1, 0, 0);
        smoothedEyeY = 0.0;
        smoothedPitch = 0.0f;
        lastFrameNanos = 0L;
    }

    public void close() {
        reset();
        surface.close();
        if (allocator != null) {
            allocator.close();
            allocator = null;
        }
    }

    public void render(Camera camera, float tickDelta, LivingEntity target, int width, int height,
                       float scale, float alpha, boolean blurEnabled, Consumer<GuiGraphicsExtractor> draw) {
        if (!camera.isInitialized() || alpha < 0.02f) return;

        long now = System.nanoTime();
        double dt = lastFrameNanos == 0L ? 0.016 : Math.clamp((now - lastFrameNanos) * 1.0e-9, 0.001, 0.05);
        lastFrameNanos = now;

        Vec3 rawPos = new Vec3(
                Mth.lerp(tickDelta, target.xOld, target.getX()),
                Mth.lerp(tickDelta, target.yOld, target.getY()) + target.getBbHeight() * 0.84,
                Mth.lerp(tickDelta, target.zOld, target.getZ()));
        Vec3 eye = camera.position();

        boolean snap = trackedTarget != target || smoothedPos == null || smoothedPos.distanceToSqr(rawPos) > 36.0;
        trackedTarget = target;
        if (snap) {
            smoothedPos = rawPos;
            smoothedEyeY = eye.y;
        } else {
            double hAlpha = 1.0 - Math.exp(-dt * 16.0);
            double vAlpha = 1.0 - Math.exp(-dt * 6.0);
            smoothedPos = new Vec3(
                    Mth.lerp(hAlpha, smoothedPos.x, rawPos.x),
                    Mth.lerp(vAlpha, smoothedPos.y, rawPos.y),
                    Mth.lerp(hAlpha, smoothedPos.z, rawPos.z));
            smoothedEyeY = Mth.lerp(1.0 - Math.exp(-dt * 4.5), smoothedEyeY, eye.y);
        }

        Vec3 direction = eye.subtract(smoothedPos).multiply(1, 0, 1);
        if (direction.lengthSqr() >= 1.0e-5) {
            Vec3 desiredFront = direction.normalize();
            if (snap) {
                front = desiredFront;
            } else {
                Vec3 blended = front.lerp(desiredFront, 1.0 - Math.exp(-dt * 9.0));
                front = blended.lengthSqr() >= 1.0e-5 ? blended.normalize() : desiredFront;
            }
            right = new Vec3(front.z, 0, -front.x);
        }

        double dist = Math.max(0.8, eye.distanceTo(smoothedPos));
        float distFactor = Mth.clamp((float) Math.pow(dist / 3.2, 0.52), 0.62f, 1.50f);
        float unit = WORLD_PIXEL * scale * distFactor;

        double jumpFollow = Mth.clamp((eye.y - smoothedEyeY) * 0.34, -0.35, 0.45);
        double separation = target.getBbWidth() * 0.5 + 0.14 + width * unit * 0.5;
        Vec3 worldCenter = smoothedPos.add(0.0, jumpFollow, 0.0).add(right.scale(separation)).add(front.scale(0.08));
        Vec3 center = worldCenter.subtract(eye);
        if (center.dot(front) > -0.04) return;

        Vec3 toCam = eye.subtract(worldCenter);
        double horizDist = Math.max(0.25, Math.hypot(toCam.x, toCam.z));
        float desiredPitch = Mth.clamp((float) Math.atan2(toCam.y, horizDist), -0.44f, 0.44f);
        smoothedPitch = snap ? desiredPitch : (float) Mth.lerp(1.0 - Math.exp(-dt * 10.0), smoothedPitch, desiredPitch);

        float sinP = Mth.sin(smoothedPitch);
        float cosP = Mth.cos(smoothedPitch);
        Vec3 up = new Vec3(-front.x * sinP, cosP, -front.z * sinP);

        int canvasWidth = width + PADDING * 2;
        int canvasHeight = height + PADDING * 2;
        var framebuffer = surface.capture(canvasWidth, canvasHeight, draw);
        if (framebuffer == null || framebuffer.getColorTextureView() == null) return;

        GpuTextureView blurView = null;
        if (blurEnabled) {
            GlStateSnapshot glState = GlStateSnapshot.capture();
            try {
                Draw2DProcessor.INSTANCE.captureBlur(Interface.getHudBlurStrength());
                GpuTextureView view = Draw2DProcessor.INSTANCE.getBlurPipeline().view();
                if (view != null && !view.isClosed()) {
                    blurView = view;
                }
            } finally {
                glState.restore();
            }
        }

        Vec3 across = right.scale(canvasWidth * unit * 0.5);
        Vec3 vertical = up.scale(canvasHeight * unit * 0.5);
        int color = ColorUtil.withAlphaFloat(0xFFFFFFFF, alpha);

        if (allocator == null) allocator = new ByteBufferBuilder(256);
        try {
            BufferBuilder mesh = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            vertex(mesh, center.subtract(across).add(vertical), 0f, 1f, color);
            vertex(mesh, center.subtract(across).subtract(vertical), 0f, 0f, color);
            vertex(mesh, center.add(across).subtract(vertical), 1f, 0f, color);
            vertex(mesh, center.add(across).add(vertical), 1f, 1f, color);
            var linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
            if (blurView != null) {
                MeshDrawUtil.drawWithTwoTextures(PANEL_BLUR, mesh.buildOrThrow(), "Egg world TargetHUD blur",
                        framebuffer.getColorTextureView(), linear, blurView, linear);
            } else {
                MeshDrawUtil.drawWithTexture(PANEL, mesh.buildOrThrow(), framebuffer.getColorTextureView(), linear);
            }
        } finally {
            allocator.discard();
        }
    }

    private static void vertex(BufferBuilder mesh, Vec3 pos, float u, float v, int color) {
        mesh.addVertex((float) pos.x, (float) pos.y, (float) pos.z).setUv(u, v).setColor(color);
    }
}
