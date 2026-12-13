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
import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

final class MenuLightRays implements DrawBatcher.Batched {
    private static final int UBO_BYTES = 208;
    private static final int MAX_PULSES = 4;
    private static final float PULSE_LIFE = 2.0f;
    private static final float INTRO_SECONDS = 1.8f;

    private static final float ANCHOR_X = 0.5f;
    private static final float ANCHOR_Y = -0.2f;
    private static final float BASE_DIR_X = 0.0f;
    private static final float BASE_DIR_Y = 1.0f;

    private static final float RAYS_SPEED = 1.0f;
    private static final float LIGHT_SPREAD = 0.5f;
    private static final float RAY_LENGTH = 3.0f;
    private static final float FADE_DISTANCE = 1.0f;
    private static final float SATURATION = 1.0f;
    private static final float PULSATING = 0.0f;
    private static final float NOISE_AMOUNT = 0.0f;
    private static final float DISTORTION = 0.0f;
    private static final float RAY_DENSITY = 1.0f;
    private static final float RAY_SHARPNESS = 0.35f;
    private static final float GLOW = 0.60f;
    private static final float HAZE = 0.25f;
    private static final float ATMOSPHERE = 1.0f;
    private static final float INTENSITY = 1.0f;
    private static final float OPACITY = 1.0f;
    private static final float MOUSE_INFLUENCE = 0.10f;
    private static final float SHADOW_RADIUS = 16.0f;

    private final Deque<PulseSample> pulses = new ArrayDeque<>(MAX_PULSES);

    private ByteBufferBuilder allocator;
    private GpuBuffer vertexBuffer;
    private GpuBuffer ubo;
    private ByteBuffer uboData;
    private int indexCount;
    private boolean hasData;

    private float sw;
    private float sh;
    private float fbW;
    private float fbH;
    private float revealAlpha;

    private float time;
    private float opening;
    private float aimX = 0.5f;
    private float aimY = 0.5f;
    private float shadeX = 0.5f;
    private float shadeY = 0.5f;
    private float shadePresence;
    private boolean pointerInside;
    private boolean pointerSeen;

    void resetIntro() {
        opening = 0.0f;
        pulses.clear();
        shadePresence = 0.0f;
    }

    void onClick() {
        pulses.addLast(new PulseSample(0.0f));
        while (pulses.size() > MAX_PULSES) {
            pulses.removeFirst();
        }
    }

    void queue(Minecraft client, float sw, float sh, float fbW, float fbH,
               double mouseX, double mouseY, float dt, float alpha) {
        this.sw = sw;
        this.sh = sh;
        this.fbW = fbW;
        this.fbH = fbH;
        this.revealAlpha = alpha;
        this.hasData = client != null && alpha > 0.002f && sw > 0.0f && sh > 0.0f
                && fbW > 0.0f && fbH > 0.0f && GlStateSnapshot.isOpenGl();
        if (!this.hasData) return;

        float safeDt = Mth.clamp(dt, 0.001f, 0.05f);
        time += safeDt * RAYS_SPEED;
        if (opening < 1.0f) {
            opening = Math.min(1.0f, opening + safeDt / INTRO_SECONDS);
        }

        boolean inside = mouseX >= 0.0 && mouseX <= sw && mouseY >= 0.0 && mouseY <= sh;
        float px = inside ? (float) (mouseX / sw) : shadeX;
        float py = inside ? (float) (mouseY / sh) : shadeY;
        if (!pointerInside && inside) {
            shadeX = px;
            shadeY = py;
        }
        pointerInside = inside;
        if (inside) {
            pointerSeen = true;
        }

        float steer = 1.0f - (float) Math.exp(-safeDt / 0.2f);
        float targetAimX = pointerSeen ? px : 0.5f;
        float targetAimY = pointerSeen ? py : 0.5f;
        aimX += (targetAimX - aimX) * steer;
        aimY += (targetAimY - aimY) * steer;

        float glide = 1.0f - (float) Math.exp(-safeDt / 0.08f);
        shadeX += (px - shadeX) * glide;
        shadeY += (py - shadeY) * glide;

        float shadeRate = inside ? 0.25f : 0.5f;
        shadePresence += ((inside ? 1.0f : 0.0f) - shadePresence) * (1.0f - (float) Math.exp(-safeDt / shadeRate));

        for (PulseSample pulse : pulses) {
            pulse.age += safeDt;
        }
        while (!pulses.isEmpty() && pulses.peekFirst().age >= PULSE_LIFE) {
            pulses.removeFirst();
        }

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
                    () -> "egg:menu_light_rays_ubo",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST,
                    UBO_BYTES
            );
        }

        float scale = fbW / Math.max(1.0f, sw);
        float sourceX = ANCHOR_X * sw;
        float sourceY = ANCHOR_Y * sh;
        float dirX = BASE_DIR_X;
        float dirY = BASE_DIR_Y;
        if (MOUSE_INFLUENCE > 0.0f) {
            float mx = aimX * sw - sourceX;
            float my = aimY * sh - sourceY;
            float ml = (float) Math.hypot(mx, my);
            if (ml < 1.0e-4f) ml = 1.0f;
            float bx = dirX + (mx / ml - dirX) * MOUSE_INFLUENCE;
            float by = dirY + (my / ml - dirY) * MOUSE_INFLUENCE;
            float bl = (float) Math.hypot(bx, by);
            if (bl < 1.0e-4f) bl = 1.0f;
            dirX = bx / bl;
            dirY = by / bl;
        }

        float invOpen = 1.0f - opening;
        float eased = 1.0f - invOpen * invOpen * invOpen;
        float introX = eased * 2.6f;
        float introY = smoother(opening / 0.5f);
        float reach = Math.max(sw, sh);

        uboData.clear();
        uboData.putFloat(fbW).putFloat(fbH).putFloat(scale).putFloat(time);
        uboData.putFloat(sourceX).putFloat(sourceY).putFloat(dirX).putFloat(dirY);
        uboData.putFloat(1.0f).putFloat(1.0f).putFloat(1.0f).putFloat(reach);
        uboData.putFloat(LIGHT_SPREAD).putFloat(RAY_LENGTH).putFloat(FADE_DISTANCE).putFloat(SATURATION);
        uboData.putFloat(PULSATING).putFloat(NOISE_AMOUNT).putFloat(DISTORTION).putFloat(RAY_DENSITY);
        uboData.putFloat(RAY_SHARPNESS).putFloat(GLOW).putFloat(HAZE).putFloat(ATMOSPHERE);
        uboData.putFloat(INTENSITY).putFloat(OPACITY).putFloat(introX).putFloat(introY);
        uboData.putFloat(shadeX * sw).putFloat(shadeY * sh).putFloat(shadePresence).putFloat(SHADOW_RADIUS);
        uboData.putFloat(revealAlpha).putFloat(0.0f).putFloat(0.0f).putFloat(0.0f);

        int pIdx = 0;
        for (PulseSample pulse : pulses) {
            if (pIdx >= MAX_PULSES) break;
            float t = pulse.age;
            float pPos = 0.05f + t * 1.05f;
            float pWidth = 0.14f + t * 0.14f;
            float pAmp = 0.9f * smoother(t / 0.15f) * (1.0f - smoother(t / PULSE_LIFE));
            uboData.putFloat(pPos).putFloat(pWidth).putFloat(pAmp).putFloat(0.0f);
            pIdx++;
        }
        while (pIdx < MAX_PULSES) {
            uboData.putFloat(0.0f).putFloat(0.0f).putFloat(0.0f).putFloat(0.0f);
            pIdx++;
        }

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
                                () -> "egg:menu_light_rays_vbo",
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
        pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.MENU_LIGHT_RAYS));
        pass.setUniform("MenuLightRaysData", ubo);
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

    private static float smoother(float t) {
        float x = Mth.clamp(t, 0.0f, 1.0f);
        return x * x * x * (x * (x * 6.0f - 15.0f) + 10.0f);
    }

    private static final class PulseSample {
        float age;

        PulseSample(float age) {
            this.age = age;
        }
    }
}
