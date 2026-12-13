package egg.client.ui.screen;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.render.shader.GlStateSnapshot;
import egg.client.render.shader.Pipelines;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

final class MenuSideRays implements DrawBatcher.Batched {
    private static final int UBO_BYTES = 112;
    private static final float TAU = (float) (Math.PI * 2.0);

    private static final float RAY_A_R = 1.0f;
    private static final float RAY_A_G = 0xC4 / 255.0f;
    private static final float RAY_A_B = 0x6B / 255.0f;

    private static final float RAY_B_R = 0x96 / 255.0f;
    private static final float RAY_B_G = 0xC8 / 255.0f;
    private static final float RAY_B_B = 1.0f;

    private static final float BLEND = 0.60f;
    private static final float SPEED = 2.5f * 0.4f;
    private static final float INTENSITY = 2.0f * 0.75f;
    private static final float SPREAD = 2.0f * 0.225f;
    private static final float DENSITY = 5.0f;
    private static final float SHARPNESS = 0.50f;
    private static final float FALLOFF = 1.60f;
    private static final float GLOW = 1.0f * 1.2f;
    private static final float SATURATION = 1.0f;
    private static final float DUST = 0.0f;
    private static final float OPACITY = 1.0f;
    private static final float MOUSE_INFLUENCE = 0.50f;
    private static final float INTRO_SECONDS = 1.6f;

    private ByteBufferBuilder allocator;
    private GpuBuffer vertexBuffer;
    private GpuBuffer ubo;
    private ByteBuffer uboData;
    private int indexCount;
    private boolean hasData;

    private float fbW;
    private float fbH;
    private float revealAlpha;

    private float time = (float) (Math.random() * 100.0);
    private float reveal;
    private float aimValue;
    private float aimVelocity;
    private float focusAngle;
    private float focusStrength;

    void resetIntro() {
        reveal = 0.0f;
        aimValue = 0.0f;
        aimVelocity = 0.0f;
        focusAngle = 0.0f;
        focusStrength = 0.0f;
    }

    void queue(Minecraft client, float sw, float sh, float fbW, float fbH,
               double mouseX, double mouseY, float dt, float alpha) {
        this.fbW = fbW;
        this.fbH = fbH;
        this.revealAlpha = alpha;
        this.hasData = client != null && alpha > 0.002f && fbW > 0.0f && fbH > 0.0f && GlStateSnapshot.isOpenGl();
        if (!this.hasData) return;

        float safeDt = Mth.clamp(dt, 0.001f, 0.05f);
        time += safeDt * SPEED;
        if (reveal < 1.0f) {
            reveal = Math.min(1.0f, reveal + safeDt / INTRO_SECONDS);
        }

        boolean tracking = sw > 0.0f && sh > 0.0f
                && mouseX >= 0.0 && mouseX <= sw
                && mouseY >= 0.0 && mouseY <= sh;
        float pointed = 0.0f;
        if (tracking) {
            float aspect = sw / sh;
            float x = (float) (mouseX - sw * 0.5f) / sh;
            float y = (float) (sh * 0.5f - mouseY) / sh;
            float sourceX = aspect * 0.5f + 0.1f;
            float sourceY = 0.62f;
            float heading = -2.48f;
            pointed = wrapAngle((float) Math.atan2(y - sourceY, x - sourceX) - heading);
        }

        float target = tracking ? Mth.clamp(pointed, -SPREAD, SPREAD) * MOUSE_INFLUENCE : 0.0f;
        float focusTarget = tracking ? MOUSE_INFLUENCE : 0.0f;
        float ease = 1.0f - (float) Math.exp(-safeDt * 6.0f);
        if (tracking) {
            float clampedFocus = Mth.clamp(pointed - aimValue, -SPREAD * 1.5f, SPREAD * 1.5f);
            focusAngle += (clampedFocus - focusAngle) * ease;
        }
        focusStrength += (focusTarget - focusStrength) * ease;

        float stiffness = 18.0f;
        float damping = 2.0f * (float) Math.sqrt(stiffness);
        aimVelocity += ((target - aimValue) * stiffness - aimVelocity * damping) * safeDt;
        aimValue += aimVelocity * safeDt;

        DrawBatcher.register(this);
    }

    @Override
    public int batchLayer() {
        return -3;
    }

    @Override
    public void uploadBatch(CommandEncoder encoder) {
        indexCount = 0;
        if (!hasData) return;

        if (allocator == null) allocator = new ByteBufferBuilder(256);
        if (uboData == null) uboData = MemoryUtil.memAlloc(UBO_BYTES);
        if (ubo == null) {
            ubo = RenderSystem.getDevice().createBuffer(
                    () -> "egg:menu_side_rays_ubo",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST,
                    UBO_BYTES
            );
        }

        float invReveal = 1.0f - reveal;
        float easedReveal = 1.0f - invReveal * invReveal * invReveal;

        uboData.clear();
        uboData.putFloat(fbW).putFloat(fbH).putFloat(time).putFloat(BLEND);
        uboData.putFloat(RAY_A_R).putFloat(RAY_A_G).putFloat(RAY_A_B).putFloat(INTENSITY);
        uboData.putFloat(RAY_B_R).putFloat(RAY_B_G).putFloat(RAY_B_B).putFloat(SPREAD);
        uboData.putFloat(DENSITY).putFloat(SHARPNESS).putFloat(FALLOFF).putFloat(GLOW);
        uboData.putFloat(SATURATION).putFloat(DUST).putFloat(OPACITY).putFloat(easedReveal);
        uboData.putFloat(0.0f).putFloat(0.0f).putFloat(0.0f).putFloat(aimValue);
        uboData.putFloat(focusAngle).putFloat(Math.max(0.06f, SPREAD * 0.25f)).putFloat(focusStrength * 1.4f).putFloat(revealAlpha);
        uboData.flip();
        encoder.writeToBuffer(ubo.slice(0, UBO_BYTES), uboData);

        int aByte = Mth.clamp(Math.round(revealAlpha * 255.0f), 0, 255);
        try {
            BufferBuilder mesh = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            mesh.addVertex(-1.0f, 1.0f, 0.0f).setUv(0.0f, 1.0f).setColor(255, 255, 255, aByte);
            mesh.addVertex(-1.0f, -1.0f, 0.0f).setUv(0.0f, 0.0f).setColor(255, 255, 255, aByte);
            mesh.addVertex(1.0f, -1.0f, 0.0f).setUv(1.0f, 0.0f).setColor(255, 255, 255, aByte);
            mesh.addVertex(1.0f, 1.0f, 0.0f).setUv(1.0f, 1.0f).setColor(255, 255, 255, aByte);
            MeshData built = mesh.build();
            if (built != null) {
                try {
                    ByteBuffer raw = built.vertexBuffer();
                    int bytes = raw.remaining();
                    if (vertexBuffer == null || vertexBuffer.size() < bytes) {
                        if (vertexBuffer != null) vertexBuffer.close();
                        vertexBuffer = RenderSystem.getDevice().createBuffer(
                                () -> "egg:menu_side_rays_vbo",
                                GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST,
                                Math.max(bytes, 256)
                        );
                    }
                    encoder.writeToBuffer(vertexBuffer.slice(0, bytes), raw);
                    indexCount = built.drawState().indexCount();
                } finally {
                    built.close();
                }
            }
        } finally {
            allocator.discard();
        }
    }

    @Override
    public void drawBatch(RenderPass pass) {
        if (!hasData || indexCount <= 0 || vertexBuffer == null || ubo == null) return;
        var indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.MENU_SIDE_RAYS));
        pass.setUniform("MenuSideRaysData", ubo);
        pass.setVertexBuffer(0, vertexBuffer.slice());
        pass.setIndexBuffer(indices.getBuffer(indexCount), indices.type());
        pass.drawIndexed(indexCount, 1, 0, 0, 0);
    }

    @Override
    public void discardBatch() {
        hasData = false;
        indexCount = 0;
    }

    void close() {
        discardBatch();
        if (vertexBuffer != null) {
            vertexBuffer.close();
            vertexBuffer = null;
        }
        if (ubo != null) {
            ubo.close();
            ubo = null;
        }
        if (uboData != null) {
            MemoryUtil.memFree(uboData);
            uboData = null;
        }
        if (allocator != null) {
            allocator.close();
            allocator = null;
        }
    }

    private static float wrapAngle(float angle) {
        float wrapped = (angle + (float) Math.PI) % TAU;
        if (wrapped < 0.0f) wrapped += TAU;
        return wrapped - (float) Math.PI;
    }
}
