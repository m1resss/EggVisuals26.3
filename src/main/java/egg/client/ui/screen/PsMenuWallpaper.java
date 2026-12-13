package egg.client.ui.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.render.shader.FrameBufferPool;
import egg.client.render.shader.FullscreenPass;
import egg.client.render.shader.GlStateSnapshot;
import egg.client.render.shader.Pipelines;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DynamicGpuDataStorage;
import net.minecraft.client.renderer.DynamicGpuDataStorageMapped;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.io.IOException;

public final class PsMenuWallpaper {
    public static final int DEFAULT_GLOW_COLOR = 0xFFFFC978;
    public static final int MODE_CUSTOM = 3;
    public static final String[] NAMES = {"Сумерки", "Орбита", "Сияние", "Свои обои"};
    public static final String[] SUBTITLES = {
        "Сиреневые волны под звёздным небом",
        "Ледяной свет над тёмной стороной планеты",
        "Светящаяся пыль в лучах мягкого света",
        "Картинка, GIF или обои из Wallpaper Engine"
    };

    private static DynamicGpuDataStorage<WallpaperUniform> uniforms;
    private static ByteBufferBuilder quadAllocator;
    private final Properties settings = new Properties();
    private Path config;
    private int activeMode, previousMode, visible;
    private int glowColor = DEFAULT_GLOW_COLOR;
    private float transition = 1;

    public void loadSaved(Minecraft mc) {
        if (config != null) return;
        config = mc.gameDirectory.toPath().resolve("config/egg_live_wallpapers.properties");
        if (Files.isRegularFile(config)) {
            try (var in = Files.newInputStream(config)) {
                settings.load(in);
            } catch (IOException | IllegalArgumentException e) {
                settings.clear();
            }
        }
        activeMode = visible = previousMode = lookup("default",0);
        glowColor = parseColor(settings.getProperty("glow.color"), DEFAULT_GLOW_COLOR);
        String savedCustom = settings.getProperty("custom.path", "").trim();
        String savedTitle = settings.getProperty("custom.title", "").trim();
        if (!savedCustom.isEmpty()) {
            try {
                Path p = Path.of(savedCustom);
                if (Files.exists(p)) {
                    PsCustomWallpaper.loadAsync(p, savedTitle);
                }
            } catch (Throwable ignored) {}
        }
        PsCustomWallpaper.scanWorkshopAsync();
    }

    private static int parseColor(String raw, int fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        String clean = raw.trim();
        if (clean.startsWith("#")) clean = clean.substring(1);
        try {
            return 0xFF000000 | (Integer.parseUnsignedInt(clean, 16) & 0x00FFFFFF);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private int lookup(String key,int fallback) {
        try {
            int value = Integer.parseInt(settings.getProperty(key,"-1"));
            return value >= 0 && value < NAMES.length ? value : fallback;
        } catch (NumberFormatException ignored) { return fallback; }
    }

    private void save() {
        try {
            Files.createDirectories(config.getParent());
            try (var out = Files.newOutputStream(config)) {
                settings.store(out,"Egg Visuals");
            }
        } catch (IOException e) {
            org.slf4j.LoggerFactory.getLogger(PsMenuWallpaper.class).warn("Cannot save wallpapers", e);
        }
    }

    public int getActiveMode() { return activeMode; }

    public int getGlowColor() { return glowColor; }

    public void setGlowColor(int argb, boolean persist) {
        glowColor = 0xFF000000 | (argb & 0x00FFFFFF);
        if (persist && config != null) {
            settings.setProperty("glow.color", String.format("%06X", glowColor & 0x00FFFFFF));
            save();
        }
    }

    public void setCustomWallpaper(Path path, String title) {
        if (path == null) return;
        PsCustomWallpaper.loadAsync(path, title);
        activeMode = MODE_CUSTOM;
        settings.setProperty("default", Integer.toString(MODE_CUSTOM));
        settings.setProperty("custom.path", path.toAbsolutePath().toString());
        if (title != null && !title.isBlank()) {
            settings.setProperty("custom.title", title);
        } else {
            settings.remove("custom.title");
        }
        save();
    }

    public String getCustomSubtitle() {
        if (PsCustomWallpaper.isLoading()) return "Загрузка обоев…";
        String t = PsCustomWallpaper.activeTitle();
        if (t != null && !t.isBlank()) return t;
        return SUBTITLES[MODE_CUSTOM];
    }

    public void setMode(int mode) {
        activeMode = mode;
        settings.setProperty("default", Integer.toString(mode));
        save();
    }

    public void setServer(String key, int mode) {
        if (mode < 0) settings.remove("server."+key);
        else settings.setProperty("server."+key,Integer.toString(mode));
        save();
    }

    public int override(String key) { return lookup("server."+key,-1); }

    public void update(String key, float dt) {
        int next = key.isEmpty() ? activeMode : lookup("server."+key,activeMode);
        if (next != visible) {
            previousMode = transition < .5f ? previousMode : visible;
            visible = next;
            transition = dt >= 1 ? 1 : 0;
        }
        transition = Math.min(1,transition + dt*2);
    }

    public void render(Minecraft mc, float sw, float sh, float timeSec, float tiltX, float tiltY, float alpha) {
        if (mc == null || alpha <= .002f) return;
        float t = transition*transition*(3-2*transition);
        if (t < 1 && previousMode != visible) {
            renderSingle(mc,previousMode,sw,sh,timeSec,tiltX,tiltY,alpha);
            alpha *= t;
        }
        renderSingle(mc,visible,sw,sh,timeSec,tiltX,tiltY,alpha);
    }

    private void renderSingle(Minecraft mc, int shaderMode, float sw, float sh, float timeSec, float tiltX, float tiltY, float alpha) {
        if (shaderMode == MODE_CUSTOM) {
            if (PsCustomWallpaper.render(mc, sw, sh, tiltX, tiltY, alpha)) {
                return;
            }
            shaderMode = 0;
        }
        DrawBatcher.flushPending();
        var frame = mc.gameRenderer.mainRenderTarget();
        if (frame == null || frame.getColorTextureView() == null) return;

        boolean isGl = GlStateSnapshot.isOpenGl();
        float topV = isGl ? 1.0f : 0.0f;
        float botV = 1.0f - topV;
        float aspect = sw / Math.max(1.0f, sh);

        try (var ignored = FullscreenPass.guardState()) {
            if (uniforms == null) {
                uniforms = new DynamicGpuDataStorageMapped<>("PsWallpaper", 48, GpuBuffer.USAGE_UNIFORM, 8);
            }
            uniforms.endFrame();
            float ar = ((glowColor >>> 16) & 0xFF) / 255.0f;
            float ag = ((glowColor >>> 8) & 0xFF) / 255.0f;
            float ab = (glowColor & 0xFF) / 255.0f;
            GpuBufferSlice slice = uniforms.writeData(new WallpaperUniform(
                    timeSec, shaderMode, alpha, aspect,
                    tiltX, tiltY, isGl ? 1.0f : 0.0f, 0.0f,
                    ar, ag, ab, 1.0f
            ));

            if (quadAllocator == null) quadAllocator = new ByteBufferBuilder(256);
            try {
                BufferBuilder mesh = new BufferBuilder(quadAllocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                mesh.addVertex(-1f, 1f, 0f).setUv(0f, topV).setColor(255, 255, 255, 255);
                mesh.addVertex(-1f, -1f, 0f).setUv(0f, botV).setColor(255, 255, 255, 255);
                mesh.addVertex(1f, -1f, 0f).setUv(1f, botV).setColor(255, 255, 255, 255);
                mesh.addVertex(1f, 1f, 0f).setUv(1f, topV).setColor(255, 255, 255, 255);
                try (var built = mesh.buildOrThrow()) {
                    var vertices = FrameBufferPool.createBuffer(() -> "Egg ps wallpaper vbo", built.vertexBuffer());
                    var indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
                    var indexBuffer = indices.getBuffer(built.drawState().indexCount());
                    try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                            () -> "Egg ps wallpaper", frame.getColorTextureView(), java.util.Optional.empty())) {
                        pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.PS_WALLPAPER));
                        pass.setUniform("PsWallpaperUniforms", slice);
                        pass.setVertexBuffer(0, vertices.slice());
                        pass.setIndexBuffer(indexBuffer, indices.type());
                        pass.drawIndexed(built.drawState().indexCount(), 1, 0, 0, 0);
                    }
                }
            } finally {
                quadAllocator.discard();
            }
        }
    }

    private record WallpaperUniform(
            float time, float mode, float alpha, float aspect,
            float mouseX, float mouseY, float isGl, float pad,
            float accentR, float accentG, float accentB, float accentA
    ) implements DynamicGpuDataStorage.DynamicGpuData {
        @Override
        public void write(ByteBuffer buf) {
            buf.putFloat(time).putFloat(mode).putFloat(alpha).putFloat(aspect);
            buf.putFloat(mouseX).putFloat(mouseY).putFloat(isGl).putFloat(pad);
            buf.putFloat(accentR).putFloat(accentG).putFloat(accentB).putFloat(accentA);
        }
    }
}
