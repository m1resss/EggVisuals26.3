package egg.client.ui.screen;

import com.mojang.renderpearl.api.GpuFormat;

import com.mojang.renderpearl.api.pipeline.IndexType;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.render.EggStartupAnimation;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.render.shader.FullscreenPass;
import egg.client.render.shader.GlStateSnapshot;
import egg.client.render.shader.Pipelines;
import org.lwjgl.system.MemoryUtil;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.OptionalInt;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

final class MenuGradientAscii implements DrawBatcher.Batched {
    private static final Identifier ATLAS_ID = Identifier.fromNamespaceAndPath("egg", "menu_gradient_ascii_atlas");
    private static final String CHARACTERS = " =+xX0S8#@";
    private static final int ATLAS_CELL_W = 42;
    private static final int ATLAS_CELL_H = 70;
    private static final float FONT_SCALE = 0.78f;

    private static final int[] PALETTE_RGB = {0x1e3fd8, 0xf6f8ff, 0xa5d8ff, 0x38bdf8};
    private static final int MAX_COLORS = 8;
    private static final int MAX_CLICKS = 4;
    private static final int MAX_TRAIL = 24;
    private static final float CLICK_LIFE = 1.2f;
    private static final float TRAIL_LIFE = 0.7f;
    private static final float TRAIL_STEP = 0.015f;
    private static final float INTRO_SECONDS = 2.4f;

    private static final float CELL_ROWS_REFERENCE = 32.0f;
    private static final float DENSITY = 0.80f;
    private static final float GLYPH_OPACITY = 0.85f;
    private static final float GRADIENT_OPACITY = 0.90f;
    private static final float GLOW = 0.20f;
    private static final float DEPTH_OF_FIELD = 0.0f;
    private static final float FLICKER = 0.20f;
    private static final float SOFTNESS = 0.50f;
    private static final float SHAPE_SCALE = 1.0f;
    private static final float FLOW = 0.50f;
    private static final float SPEED = 1.0f;
    private static final float GRAIN = 0.08f;
    private static final float VARIATION = 0.0f;
    private static final float SCRAMBLE_RADIUS = 0.10f;
    private static final int CLICK_EFFECT_WAVE = 1;

    private static final int FIELD_UBO_BYTES = 176;
    private static final int AUX_UBO_BYTES = 496;
    private static final int HALO_UBO_BYTES = 80;
    private static final int COMPOSITE_UBO_BYTES = 128;
    private static final int BLUR_UBO_BYTES = 16;

    private static final float[] OKLAB_RAMP = buildLabRamp();
    private static boolean atlasRegistered;
    private static int atlasCount = 10;
    private static int atlasCols = 10;
    private static int atlasRows = 1;

    private final Deque<PointerSample> trail = new ArrayDeque<>(MAX_TRAIL);
    private final Deque<ClickSample> clicks = new ArrayDeque<>(MAX_CLICKS);

    private ByteBufferBuilder allocator;
    private GpuBuffer vertexBuffer;
    private GpuBuffer fieldUbo;
    private GpuBuffer auxUbo;
    private GpuBuffer haloUbo;
    private GpuBuffer blurUbo;
    private GpuBuffer compositeUbo;
    private ByteBuffer fieldBuf;
    private ByteBuffer auxBuf;
    private ByteBuffer haloBuf;
    private ByteBuffer blurBuf;
    private ByteBuffer compositeBuf;

    private TextureTarget fieldTarget;
    private TextureTarget auxTarget;
    private TextureTarget haloA;
    private TextureTarget haloB;

    private int indexCount;
    private boolean hasData;
    private float fbW;
    private float fbH;
    private float revealAlpha;
    private float eggCenterU;
    private float eggCenterV;
    private float eggRadiusU;
    private float eggRadiusV;
    private float eggFocusWeight;
    private float titleCenterU;
    private float titleCenterV;
    private float titleRadiusU;
    private float titleRadiusV;

    private float animTime;
    private float glyphTime;
    private float introClock;
    private float grainClock;
    private int frameSeed;
    private boolean hasLastPointer;
    private float lastPointerX;
    private float lastPointerY;

    void resetIntro() {
        introClock = 0.0f;
        trail.clear();
        clicks.clear();
        hasLastPointer = false;
    }

    void onClick(double mouseX, double mouseY, float sw, float sh) {
        if (sw <= 0.0f || sh <= 0.0f) return;
        float xNorm = (float) (mouseX / sw);
        float yNorm = 1.0f - (float) (mouseY / sh);
        if (xNorm < 0.0f || xNorm > 1.0f || yNorm < 0.0f || yNorm > 1.0f) return;
        float aspect = sw / sh;
        float px = (xNorm - 0.5f) * aspect;
        float py = yNorm - 0.5f;
        clicks.addFirst(new ClickSample(px, py, 0.0f));
        while (clicks.size() > MAX_CLICKS) {
            clicks.removeLast();
        }
    }

    void queue(Minecraft client, float sw, float sh, float fbW, float fbH,
               double mouseX, double mouseY, float dt, float alpha,
               float eggCenterU, float eggCenterV, float eggRadiusU, float eggRadiusV, float eggFocusWeight,
               float titleCenterU, float titleCenterV, float titleRadiusU, float titleRadiusV) {
        this.fbW = fbW;
        this.fbH = fbH;
        this.revealAlpha = alpha;
        this.eggCenterU = eggCenterU;
        this.eggCenterV = eggCenterV;
        this.eggRadiusU = eggRadiusU;
        this.eggRadiusV = eggRadiusV;
        this.eggFocusWeight = eggFocusWeight;
        this.titleCenterU = titleCenterU;
        this.titleCenterV = titleCenterV;
        this.titleRadiusU = titleRadiusU;
        this.titleRadiusV = titleRadiusV;
        this.hasData = client != null && alpha > 0.002f && fbW > 0.0f && fbH > 0.0f && GlStateSnapshot.isOpenGl();
        if (!this.hasData) return;

        ensureAtlas(client);

        float safeDt = Mth.clamp(dt, 0.001f, 0.05f);
        animTime += safeDt * SPEED * 0.5f;
        glyphTime += safeDt * Math.max(SPEED, 0.15f);
        if (introClock < 1.0f) {
            introClock = Math.min(1.0f, introClock + safeDt / INTRO_SECONDS);
        }
        grainClock += safeDt;
        if (grainClock > 1.0f / 24.0f) {
            grainClock = 0.0f;
            frameSeed = (frameSeed + 1) % 97;
        }

        updatePointerTrail(sw, sh, mouseX, mouseY, safeDt);
        updateClicks(safeDt);
        DrawBatcher.register(this);
    }

    private void updatePointerTrail(float sw, float sh, double mouseX, double mouseY, float dt) {
        for (PointerSample p : trail) {
            p.age += dt;
        }
        while (!trail.isEmpty() && trail.peekLast().age > TRAIL_LIFE) {
            trail.removeLast();
        }
        if (sw <= 0.0f || sh <= 0.0f || mouseX < 0.0 || mouseY < 0.0 || mouseX > sw || mouseY > sh) {
            hasLastPointer = false;
            return;
        }
        float xNorm = (float) (mouseX / sw);
        float yNorm = 1.0f - (float) (mouseY / sh);
        float aspect = sw / sh;
        float px = (xNorm - 0.5f) * aspect;
        float py = yNorm - 0.5f;

        if (!hasLastPointer) {
            hasLastPointer = true;
            lastPointerX = px;
            lastPointerY = py;
            trail.addFirst(new PointerSample(px, py, 0.0f));
            while (trail.size() > MAX_TRAIL) trail.removeLast();
            return;
        }

        float gap = Mth.length(px - lastPointerX, py - lastPointerY);
        if (gap < TRAIL_STEP) return;

        PointerSample head = trail.peekFirst();
        if (head != null && head.age < 0.1f) {
            int steps = Math.min(6, (int) Math.floor(gap / (TRAIL_STEP * 2.0f)));
            for (int i = 1; i <= steps; i++) {
                float k = i / (float) (steps + 1);
                trail.addFirst(new PointerSample(
                        Mth.lerp(k, head.x, px),
                        Mth.lerp(k, head.y, py),
                        0.0f
                ));
            }
        }
        trail.addFirst(new PointerSample(px, py, 0.0f));
        while (trail.size() > MAX_TRAIL) {
            trail.removeLast();
        }
        lastPointerX = px;
        lastPointerY = py;
    }

    private void updateClicks(float dt) {
        for (ClickSample c : clicks) {
            c.age += dt;
        }
        while (!clicks.isEmpty() && clicks.peekLast().age > CLICK_LIFE) {
            clicks.removeLast();
        }
    }

    @Override
    public int batchLayer() {
        return -3;
    }

    @Override
    public void uploadBatch(CommandEncoder encoder) {
        indexCount = 0;
        if (!hasData) return;

        ensureResources();
        uploadQuad(encoder);
        if (indexCount <= 0 || vertexBuffer == null) return;

        int w = Math.max(1, Math.round(fbW));
        int h = Math.max(1, Math.round(fbH));
        int halfW = Math.max(1, Math.round(w * 0.5f));
        int halfH = Math.max(1, Math.round(h * 0.5f));
        int haloW = Math.max(1, Math.round(w * 0.25f));
        int haloH = Math.max(1, Math.round(h * 0.25f));

        fieldTarget = resize(fieldTarget, "egg:menu_ascii_field", halfW, halfH);
        auxTarget = resize(auxTarget, "egg:menu_ascii_aux", halfW, halfH);
        haloA = resize(haloA, "egg:menu_ascii_halo_a", haloW, haloH);
        haloB = resize(haloB, "egg:menu_ascii_halo_b", haloW, haloH);

        float aspect = w / (float) h;
        float cellH = Math.max(16.0f, h / CELL_ROWS_REFERENCE);
        float cellW = cellH * ((float) ATLAS_CELL_W / (float) ATLAS_CELL_H);
        float offX = (w - (float) Math.ceil(w / cellW) * cellW) * 0.5f;
        float offY = (h - (float) Math.ceil(h / cellH) * cellH) * 0.5f;

        writeFieldUbo(encoder, aspect);
        writeAuxUbo(encoder, aspect);
        writeHaloUbo(encoder, w, h, cellW, cellH, offX, offY, w / (float) haloW);
        writeCompositeUbo(encoder, w, h, cellW, cellH, offX, offY);

        Minecraft client = Minecraft.getInstance();
        if (client == null) return;
        AbstractTexture atlasTex = client.getTextureManager().getTexture(ATLAS_ID);
        if (atlasTex == null) return;

        var linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        var indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        var indexBuffer = indices.getBuffer(indexCount);

        try (var guard = FullscreenPass.guardState()) {
            drawPass(encoder, Pipelines.MENU_ASCII_FIELD, fieldTarget, "egg:menu_ascii_field",
                    "MenuAsciiFieldData", fieldUbo, indexBuffer, indices.type(),
                    null, null, null, linear);

            drawPass(encoder, Pipelines.MENU_ASCII_AUX, auxTarget, "egg:menu_ascii_aux",
                    "MenuAsciiAuxData", auxUbo, indexBuffer, indices.type(),
                    null, null, null, linear);

            if (GLOW > 0.001f) {
                drawPass(encoder, Pipelines.MENU_ASCII_HALO, haloA, "egg:menu_ascii_halo",
                        "MenuAsciiHaloData", haloUbo, indexBuffer, indices.type(),
                        fieldTarget.getColorTextureView(), auxTarget.getColorTextureView(),
                        atlasTex.getTextureView(), linear);

                writeBlurUbo(encoder, 1.0f / haloW, 0.0f);
                drawPass(encoder, Pipelines.MENU_ASCII_BLUR, haloB, "egg:menu_ascii_blur_h",
                        "MenuAsciiBlurData", blurUbo, indexBuffer, indices.type(),
                        haloA.getColorTextureView(), null, null, linear);

                writeBlurUbo(encoder, 0.0f, 1.0f / haloH);
                drawPass(encoder, Pipelines.MENU_ASCII_BLUR, haloA, "egg:menu_ascii_blur_v",
                        "MenuAsciiBlurData", blurUbo, indexBuffer, indices.type(),
                        haloB.getColorTextureView(), null, null, linear);
            }
        }
    }

    private void drawPass(CommandEncoder encoder, RenderPipeline pipeline, TextureTarget target, String label,
                          String uniformName, GpuBuffer ubo, GpuBuffer indexBuffer, IndexType indexType,
                          com.mojang.renderpearl.api.textures.GpuTextureView s0,
                          com.mojang.renderpearl.api.textures.GpuTextureView s1,
                          com.mojang.renderpearl.api.textures.GpuTextureView s2,
                          com.mojang.renderpearl.api.textures.GpuSampler sampler) {
        try (RenderPass pass = encoder.createRenderPass(() -> label, target.getColorTextureView(), java.util.Optional.of(new org.joml.Vector4f()))) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
            if (s0 != null) pass.setUniform("Sampler0", s0, sampler);
            if (s1 != null) pass.setUniform("Sampler1", s1, sampler);
            if (s2 != null) pass.setUniform("Sampler2", s2, sampler);
            pass.setUniform(uniformName, ubo);
            pass.setVertexBuffer(0, vertexBuffer.slice());
            pass.setIndexBuffer(indexBuffer, indexType);
            pass.drawIndexed(indexCount, 1, 0, 0, 0);
        }
    }

    @Override
    public void drawBatch(RenderPass pass) {
        if (!hasData || indexCount <= 0 || vertexBuffer == null || compositeUbo == null
                || fieldTarget == null || auxTarget == null || haloA == null) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (client == null) return;
        AbstractTexture atlasTex = client.getTextureManager().getTexture(ATLAS_ID);
        if (atlasTex == null) return;

        var linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        var indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.MENU_BG));
        pass.setUniform("Sampler0", fieldTarget.getColorTextureView(), linear);
        pass.setUniform("Sampler1", auxTarget.getColorTextureView(), linear);
        pass.setUniform("Sampler2", atlasTex.getTextureView(), linear);
        pass.setUniform("Sampler3", haloA.getColorTextureView(), linear);
        pass.setUniform("MenuBgData", compositeUbo);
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
        if (fieldUbo != null) {
            fieldUbo.close();
            fieldUbo = null;
        }
        if (auxUbo != null) {
            auxUbo.close();
            auxUbo = null;
        }
        if (haloUbo != null) {
            haloUbo.close();
            haloUbo = null;
        }
        if (blurUbo != null) {
            blurUbo.close();
            blurUbo = null;
        }
        if (compositeUbo != null) {
            compositeUbo.close();
            compositeUbo = null;
        }
        freeBuffer(fieldBuf);
        freeBuffer(auxBuf);
        freeBuffer(haloBuf);
        freeBuffer(blurBuf);
        freeBuffer(compositeBuf);
        fieldBuf = auxBuf = haloBuf = blurBuf = compositeBuf = null;
        deleteTarget(fieldTarget);
        deleteTarget(auxTarget);
        deleteTarget(haloA);
        deleteTarget(haloB);
        fieldTarget = auxTarget = haloA = haloB = null;
        if (allocator != null) {
            allocator.close();
            allocator = null;
        }
    }

    private void ensureResources() {
        if (allocator == null) allocator = new ByteBufferBuilder(512);
        if (fieldBuf == null) fieldBuf = MemoryUtil.memAlloc(FIELD_UBO_BYTES);
        if (auxBuf == null) auxBuf = MemoryUtil.memAlloc(AUX_UBO_BYTES);
        if (haloBuf == null) haloBuf = MemoryUtil.memAlloc(HALO_UBO_BYTES);
        if (blurBuf == null) blurBuf = MemoryUtil.memAlloc(BLUR_UBO_BYTES);
        if (compositeBuf == null) compositeBuf = MemoryUtil.memAlloc(COMPOSITE_UBO_BYTES);

        if (fieldUbo == null) fieldUbo = createUbo("egg:menu_ascii_field_ubo", FIELD_UBO_BYTES);
        if (auxUbo == null) auxUbo = createUbo("egg:menu_ascii_aux_ubo", AUX_UBO_BYTES);
        if (haloUbo == null) haloUbo = createUbo("egg:menu_ascii_halo_ubo", HALO_UBO_BYTES);
        if (blurUbo == null) blurUbo = createUbo("egg:menu_ascii_blur_ubo", BLUR_UBO_BYTES);
        if (compositeUbo == null) compositeUbo = createUbo("egg:menu_bg_uniform", COMPOSITE_UBO_BYTES);
    }

    private void uploadQuad(CommandEncoder encoder) {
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
                                () -> "egg:menu_bg_vbo",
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

    private void writeFieldUbo(CommandEncoder encoder, float aspect) {
        fieldBuf.clear();
        fieldBuf.putFloat(aspect).putFloat(animTime).putFloat(SHAPE_SCALE).putFloat(SOFTNESS);
        fieldBuf.putFloat(FLOW).putFloat(VARIATION * 3.17f).putFloat(VARIATION * 1.91f).putFloat(introClock);
        fieldBuf.putFloat(frameSeed).putFloat(0.0f).putFloat(PALETTE_RGB.length).putFloat(0.0f);
        for (int i = 0; i < MAX_COLORS; i++) {
            int base = i * 3;
            fieldBuf.putFloat(OKLAB_RAMP[base]).putFloat(OKLAB_RAMP[base + 1]).putFloat(OKLAB_RAMP[base + 2]).putFloat(0.0f);
        }
        fieldBuf.flip();
        encoder.writeToBuffer(fieldUbo.slice(0, FIELD_UBO_BYTES), fieldBuf);
    }

    private void writeAuxUbo(CommandEncoder encoder, float aspect) {
        auxBuf.clear();
        auxBuf.putFloat(aspect).putFloat(animTime).putFloat(SHAPE_SCALE).putFloat(FLOW);
        auxBuf.putFloat(VARIATION * 3.17f).putFloat(VARIATION * 1.91f).putFloat(introClock).putFloat(SCRAMBLE_RADIUS);
        auxBuf.putFloat(CLICK_EFFECT_WAVE).putFloat(0.0f).putFloat(0.0f).putFloat(0.0f);

        int tIdx = 0;
        for (PointerSample point : trail) {
            if (tIdx >= MAX_TRAIL) break;
            float k = 1.0f - point.age / TRAIL_LIFE;
            auxBuf.putFloat(point.x).putFloat(point.y).putFloat(k * k).putFloat(0.0f);
            tIdx++;
        }
        while (tIdx < MAX_TRAIL) {
            auxBuf.putFloat(0.0f).putFloat(0.0f).putFloat(0.0f).putFloat(0.0f);
            tIdx++;
        }

        int cIdx = 0;
        for (ClickSample click : clicks) {
            if (cIdx >= MAX_CLICKS) break;
            float k = click.age / CLICK_LIFE;
            float envelope = Math.min(1.0f, click.age / 0.08f) * (1.0f - k) * (1.0f - k);
            auxBuf.putFloat(click.x).putFloat(click.y).putFloat(click.age).putFloat(envelope);
            cIdx++;
        }
        while (cIdx < MAX_CLICKS) {
            auxBuf.putFloat(0.0f).putFloat(0.0f).putFloat(0.0f).putFloat(0.0f);
            cIdx++;
        }

        auxBuf.flip();
        encoder.writeToBuffer(auxUbo.slice(0, AUX_UBO_BYTES), auxBuf);
    }

    private void writeHaloUbo(CommandEncoder encoder, float resX, float resY, float cellW, float cellH,
                              float offX, float offY, float downscale) {
        haloBuf.clear();
        haloBuf.putFloat(resX).putFloat(resY).putFloat(cellW).putFloat(cellH);
        haloBuf.putFloat(offX).putFloat(offY).putFloat(atlasCols).putFloat(atlasRows);
        haloBuf.putFloat(atlasCount).putFloat(DENSITY).putFloat(GLYPH_OPACITY).putFloat(FLICKER);
        haloBuf.putFloat(glyphTime).putFloat(VARIATION).putFloat(downscale).putFloat(GRADIENT_OPACITY);
        haloBuf.putFloat(GRAIN).putFloat(frameSeed).putFloat(DEPTH_OF_FIELD).putFloat(revealAlpha);
        haloBuf.flip();
        encoder.writeToBuffer(haloUbo.slice(0, HALO_UBO_BYTES), haloBuf);
    }

    private void writeCompositeUbo(CommandEncoder encoder, float resX, float resY, float cellW, float cellH,
                                   float offX, float offY) {
        compositeBuf.clear();
        compositeBuf.putFloat(resX).putFloat(resY).putFloat(cellW).putFloat(cellH);
        compositeBuf.putFloat(offX).putFloat(offY).putFloat(atlasCols).putFloat(atlasRows);
        compositeBuf.putFloat(atlasCount).putFloat(DENSITY).putFloat(GLYPH_OPACITY).putFloat(FLICKER);
        compositeBuf.putFloat(glyphTime).putFloat(VARIATION).putFloat(GLOW).putFloat(GRADIENT_OPACITY);
        compositeBuf.putFloat(GRAIN).putFloat(frameSeed).putFloat(DEPTH_OF_FIELD).putFloat(revealAlpha);
        compositeBuf.putFloat(eggCenterU).putFloat(eggCenterV).putFloat(eggRadiusU).putFloat(eggRadiusV);
        compositeBuf.putFloat(titleCenterU).putFloat(titleCenterV).putFloat(titleRadiusU).putFloat(titleRadiusV);
        compositeBuf.putFloat(eggFocusWeight).putFloat(1.0f).putFloat(0.0f).putFloat(0.0f);
        compositeBuf.flip();
        encoder.writeToBuffer(compositeUbo.slice(0, COMPOSITE_UBO_BYTES), compositeBuf);
    }

    private void writeBlurUbo(CommandEncoder encoder, float sx, float sy) {
        blurBuf.clear();
        blurBuf.putFloat(sx).putFloat(sy).putFloat(0.0f).putFloat(0.0f);
        blurBuf.flip();
        encoder.writeToBuffer(blurUbo.slice(0, BLUR_UBO_BYTES), blurBuf);
    }

    private static GpuBuffer createUbo(String label, int bytes) {
        return RenderSystem.getDevice().createBuffer(
                () -> label,
                GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST,
                bytes
        );
    }

    private static TextureTarget resize(TextureTarget target, String name, int w, int h) {
        if (target == null) return new TextureTarget(name, w, h, GpuFormat.RGBA8_UNORM, null);
        if (target.width != w || target.height != h) {
            target.resize(w, h);
        }
        return target;
    }

    private static void deleteTarget(TextureTarget target) {
        if (target != null) target.destroyBuffers();
    }

    private static void freeBuffer(ByteBuffer buf) {
        if (buf != null) MemoryUtil.memFree(buf);
    }

    private static void ensureAtlas(Minecraft client) {
        if (atlasRegistered || client == null || client.getTextureManager() == null) return;
        atlasRegistered = true;

        StringBuilder unique = new StringBuilder();
        Set<Character> seen = new HashSet<>();
        for (int i = 0; i < CHARACTERS.length(); i++) {
            char c = CHARACTERS.charAt(i);
            if (c != '\n' && c != '\r' && seen.add(c)) {
                unique.append(c);
            }
        }
        if (unique.isEmpty()) unique.append(' ');

        atlasCount = unique.length();
        atlasCols = Math.min(16, atlasCount);
        atlasRows = (int) Math.ceil(atlasCount / (double) atlasCols);
        int width = ATLAS_CELL_W * atlasCols;
        int height = ATLAS_CELL_H * atlasRows;

        NativeImage image = new NativeImage(width, height, false);
        boolean renderedAwt = false;
        try {
            BufferedImage canvas = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = canvas.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setFont(resolveMonoFont(Math.round(ATLAS_CELL_H * FONT_SCALE)));
            g.setColor(Color.WHITE);
            FontMetrics fm = g.getFontMetrics();
            int baselineOffset = (ATLAS_CELL_H - fm.getHeight()) / 2 + fm.getAscent() + 2;

            for (int i = 0; i < atlasCount; i++) {
                String ch = String.valueOf(unique.charAt(i));
                int col = i % atlasCols;
                int row = i / atlasCols;
                int cw = fm.stringWidth(ch);
                int x = col * ATLAS_CELL_W + (ATLAS_CELL_W - cw) / 2;
                int y = row * ATLAS_CELL_H + baselineOffset;
                g.drawString(ch, x, y);
            }
            g.dispose();

            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int a = (canvas.getRGB(x, y) >>> 24) & 0xFF;
                    image.setPixel(x, y, a == 0 ? 0 : ((a << 24) | 0x00FFFFFF));
                }
            }
            renderedAwt = true;
        } catch (Throwable ignored) {
        }

        if (!renderedAwt) {
            paintBitmapFallback(image, width, height);
        }

        DynamicTexture texture = new DynamicTexture(() -> ATLAS_ID.toString(), image);
        texture.upload();
        client.getTextureManager().register(ATLAS_ID, texture);
    }

    private static Font resolveMonoFont(int sizePx) {
        String[] candidates = {"Cascadia Mono", "Consolas", "JetBrains Mono", "DejaVu Sans Mono", "Menlo", Font.MONOSPACED};
        try {
            Set<String> available = new HashSet<>(Arrays.asList(
                    GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()
            ));
            for (String name : candidates) {
                if (available.contains(name)) {
                    return new Font(name, Font.PLAIN, sizePx);
                }
            }
        } catch (Throwable ignored) {
        }
        return new Font(Font.MONOSPACED, Font.PLAIN, sizePx);
    }

    private static void paintBitmapFallback(NativeImage image, int width, int height) {
        for (int i = 0; i < Math.min(atlasCount, EggStartupAnimation.GLYPH_BITS.length); i++) {
            int bits = EggStartupAnimation.GLYPH_BITS[i];
            int col = i % atlasCols;
            int row = i / atlasCols;
            int ox = col * ATLAS_CELL_W + 6;
            int oy = row * ATLAS_CELL_H + 14;
            int pw = (ATLAS_CELL_W - 12) / 5;
            int ph = (ATLAS_CELL_H - 28) / 5;
            for (int r = 0; r < 5; r++) {
                for (int c = 0; c < 5; c++) {
                    int bitIndex = 24 - (r * 5 + c);
                    if (((bits >> bitIndex) & 1) == 0) continue;
                    for (int py = 0; py < ph; py++) {
                        for (int px = 0; px < pw; px++) {
                            int ix = ox + c * pw + px;
                            int iy = oy + r * ph + py;
                            if (ix < width && iy < height) {
                                image.setPixel(ix, iy, 0xFFFFFFFF);
                            }
                        }
                    }
                }
            }
        }
    }

    private static float[] buildLabRamp() {
        float[] ramp = new float[MAX_COLORS * 3];
        for (int i = 0; i < PALETTE_RGB.length; i++) {
            int rgb = PALETTE_RGB[i];
            double r = toLinear(((rgb >> 16) & 0xFF) / 255.0);
            double g = toLinear(((rgb >> 8) & 0xFF) / 255.0);
            double b = toLinear((rgb & 0xFF) / 255.0);
            double l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
            double m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
            double s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
            ramp[i * 3] = (float) (0.2104542553 * l + 0.793617785 * m - 0.0040720468 * s);
            ramp[i * 3 + 1] = (float) (1.9779984951 * l - 2.428592205 * m + 0.4505937099 * s);
            ramp[i * 3 + 2] = (float) (0.0259040371 * l + 0.7827717662 * m - 0.808675766 * s);
        }
        return ramp;
    }

    private static double toLinear(double v) {
        return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    private static final class PointerSample {
        final float x;
        final float y;
        float age;

        PointerSample(float x, float y, float age) {
            this.x = x;
            this.y = y;
            this.age = age;
        }
    }

    private static final class ClickSample {
        final float x;
        final float y;
        float age;

        ClickSample(float x, float y, float age) {
            this.x = x;
            this.y = y;
            this.age = age;
        }
    }
}
