package egg.client.render.world;

import com.mojang.renderpearl.api.GpuFormat;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.render.shader.EntityMaskRenderer;
import egg.client.render.shader.FrameBufferPool;
import egg.client.render.shader.FullscreenPass;
import egg.client.render.shader.GlStateSnapshot;
import egg.client.render.shader.Pipelines;
import egg.client.render.shader.ProjectionUtil;
import egg.client.util.EntityUtil;
import java.util.List;
import java.util.OptionalInt;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;

public final class FocusTargetRenderer {
    private static final long ENTER_TIME = 220_000_000L;
    private static final long EXIT_TIME = 170_000_000L;
    private LivingEntity current;
    private TextureTarget sceneCopy;
    private TextureTarget targetMask;
    private long entered;
    private long seen;

    public void render(LivingEntity target, PoseStack matrices, Camera camera, float tickDelta) {
        Minecraft client = Minecraft.getInstance();
        if (!GlStateSnapshot.isOpenGl() || client.player == null) return;
        long now = System.nanoTime();
        if (target != null && target != current) {
            current = target;
            entered = now;
            seen = now;
        }
        if (current == null) return;
        if (!current.isAlive() || current.isRemoved() || current.level() != client.level
                || EntityUtil.isNakedInvisible(current)) {
            clear();
            return;
        }

        boolean visible = ProjectionUtil.isVisible(current.getBoundingBox()) && client.player.hasLineOfSight(current);
        if (target == current && visible) {
            if (now - seen >= EXIT_TIME) entered = now;
            seen = now;
        }
        if (now - seen >= EXIT_TIME) {
            if (target == null) clear();
            return;
        }
        float alpha = smooth((now - entered) / (float) ENTER_TIME) * (1f - smooth((now - seen) / (float) EXIT_TIME));
        if (alpha < 0.008f) return;

        RenderTarget frame = client.gameRenderer.mainRenderTarget();
        if (frame.getDepthTextureView() == null || frame.getColorTextureView() == null) return;

        sceneCopy = resize(sceneCopy, "Egg focus scene", frame, false);
        targetMask = resize(targetMask, "Egg focus target", frame, true);
        try (var ignored = FullscreenPass.guardState()) {
            var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            FullscreenPass.blitUnflipped(Pipelines.COLOR_COPY, sceneCopy, frame.getColorTextureView(), sampler, 0);
            EntityMaskRenderer.renderEntities(targetMask, matrices, camera, tickDelta, List.of(current));
            compose(frame, Math.round(255f * alpha));
        }
    }

    private void compose(RenderTarget frame, int alpha) {
        try (var allocator = new ByteBufferBuilder(128)) {
            var mesh = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            int color = alpha << 24 | 0xFFFFFF;
            mesh.addVertex(-1, 1, 0).setUv(0, 1).setColor(color);
            mesh.addVertex(-1, -1, 0).setUv(0, 0).setColor(color);
            mesh.addVertex(1, -1, 0).setUv(1, 0).setColor(color);
            mesh.addVertex(1, 1, 0).setUv(1, 1).setColor(color);
            try (var built = mesh.buildOrThrow()) {
                var vertices = FrameBufferPool.createBuffer(() -> "Egg focus vertices", built.vertexBuffer());
                var indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
                var indexBuffer = indices.getBuffer(built.drawState().indexCount());
                var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
                try (var pass = RenderSystem.getDevice().createCommandEncoder()
                        .createRenderPass(() -> "Egg focus composite", frame.getColorTextureView(), java.util.Optional.empty())) {
                    pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.TARGET_FOCUS));
                    pass.setUniform("Sampler0", sceneCopy.getColorTextureView(), sampler);
                    pass.setUniform("Sampler1", frame.getDepthTextureView(), sampler);
                    pass.setUniform("Sampler2", targetMask.getColorTextureView(), sampler);
                    pass.setUniform("Sampler3", targetMask.getDepthTextureView(), sampler);
                    pass.setVertexBuffer(0, vertices.slice());
                    pass.setIndexBuffer(indexBuffer, indices.type());
                    pass.drawIndexed(built.drawState().indexCount(), 1, 0, 0, 0);
                }
            }
        }
    }

    private static TextureTarget resize(TextureTarget target, String name, RenderTarget source, boolean depth) {
        if (target == null) return new TextureTarget(name, source.width, source.height, GpuFormat.RGBA8_UNORM, depth ? GpuFormat.D32_FLOAT : null);
        if (target.width != source.width || target.height != source.height) {
            target.resize(source.width, source.height);
        }
        return target;
    }

    public void clear() {
        current = null;
        if (sceneCopy != null) {
            sceneCopy.destroyBuffers();
            sceneCopy = null;
        }
        if (targetMask != null) {
            targetMask.destroyBuffers();
            targetMask = null;
        }
    }

    private static float smooth(float value) {
        float t = Math.clamp(value, 0f, 1f);
        return t * t * (3f - 2f * t);
    }
}
