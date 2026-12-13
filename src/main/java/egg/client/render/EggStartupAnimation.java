package egg.client.render;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix3x2f;

import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

public final class EggStartupAnimation {
    public static final Identifier GLYPHS = Identifier.fromNamespaceAndPath("egg", "startup_glyphs");
    public static final int COLUMNS = 59;
    public static final int ROWS = 45;
    public static final int CELL_WIDTH = 6;
    public static final int CELL_HEIGHT = 8;
    public static final double CELL_DEPTH_Y = 0.057;
    public static final double CELL_DEPTH_X = CELL_DEPTH_Y * CELL_WIDTH / CELL_HEIGHT;
    public static final int[] GLYPH_BITS = {
            0b00000_00000_00000_00000_00100,
            0b00000_00100_00000_00100_00000,
            0b00000_00000_01110_00000_00000,
            0b00000_01110_00000_01110_00000,
            0b00000_00100_01110_00100_00000,
            0b10001_01010_00100_01010_10001,
            0b10101_01110_11111_01110_10101,
            0b11001_11010_00100_01011_10011,
            0b01010_11111_01010_11111_01010,
            0b01110_10001_10111_10101_01110
    };
    public static final ShellPoint[] SHELL = buildShell();
    private static final float[] CELL_SEED = buildSeeds();
    private static final Matrix3x2f IDENTITY = new Matrix3x2f();
    private static boolean sharedAtlasRegistered;

    private final double[] depth = new double[COLUMNS * ROWS];
    private final float[] light = new float[depth.length];
    private final float[] qx1 = new float[depth.length];
    private final float[] qy1 = new float[depth.length];
    private final float[] qx2 = new float[depth.length];
    private final float[] qy2 = new float[depth.length];
    private final float[] qu1 = new float[depth.length];
    private final float[] qu2 = new float[depth.length];
    private final int[] qColor = new int[depth.length];
    private int quadCount;
    private long lastFrame;
    private float progress;

    public static int warmup() {
        return SHELL.length + CELL_SEED.length;
    }

    private static final Identifier CAPTION = Identifier.fromNamespaceAndPath("egg", "startup_caption");
    private static boolean captionRegistered;
    private static final int LIGHT_RAYS_ACCENT = 0xB4C9E2;

    private static void ensureCaption(Minecraft client) {
        if (captionRegistered) return;
        try (var in = EggStartupAnimation.class.getResourceAsStream("/assets/egg/textures/startup_caption.png")) {
            if (in == null) throw new java.io.IOException("Missing startup atlas");
            var texture = new DynamicTexture(() -> CAPTION.toString(), NativeImage.read(in));
            texture.upload();
            client.getTextureManager().register(CAPTION, texture);
            captionRegistered = true;
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("Cannot read startup atlas", ex);
        }
    }

    public void drawCaption(Minecraft client, GuiGraphicsExtractor context, long now,
                          float load, boolean ready, float hint, float opacity) {
        int w = context.guiWidth(), h = context.guiHeight();
        if (w <= 0 || h <= 0 || opacity <= 0) return;
        ensureCaption(client);
        float dt = lastFrame == 0 ? 16 : Math.clamp(now - lastFrame, 0, 100);
        lastFrame = now;
        float target = ready ? 1f : Math.max(progress, Mth.clamp(load, 0, .999f));
        progress = Mth.lerp(1f - (float)Math.exp(-dt / (ready ? 52f : 125f)), progress, target);
        var view = client.getTextureManager().getTexture(CAPTION).getTextureView();
        if (view == null) return;
        var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        context.guiRenderState.addGuiElement(new CaptionState(TextureSetup.singleTexture(view, sampler),
                new ScreenRectangle(0, 0, w, h), w, h, progress, hint, opacity));
    }

    // The caption is available before Minecraft has loaded its fonts.
    private record CaptionState(TextureSetup textureSetup, ScreenRectangle bounds, int w, int h,
                                float progress, float hint, float opacity) implements GuiElementRenderState {
        public RenderPipeline pipeline() { return RenderPipelines.GUI_TEXTURED; }
        public ScreenRectangle scissorArea() { return null; }

        private void sprite(VertexConsumer out, float x, float y, float width, float height,
                            int u, int v, int du, int dv, int rgb, float alpha) {
            if (alpha * opacity < .003f) return;
            int c = color(rgb, alpha * opacity);
            float l = x - width/2, t = y - height/2;
            float u0 = u/1024f, v0 = v/256f, u1 = (u+du)/1024f, v1 = (v+dv)/256f;
            out.addVertexWith2DPose(IDENTITY,l,t).setUv(u0,v0).setColor(c);
            out.addVertexWith2DPose(IDENTITY,l,t+height).setUv(u0,v1).setColor(c);
            out.addVertexWith2DPose(IDENTITY,l+width,t+height).setUv(u1,v1).setColor(c);
            out.addVertexWith2DPose(IDENTITY,l+width,t).setUv(u1,v0).setColor(c);
        }

        public void buildVertices(VertexConsumer out) {
            float unit = Math.min(w * .43f, h * .72f) / 1440f;
            float x = w * .5f, y = h * .721f;
            float a = 1 - hint;
            sprite(out, x - 91*unit, y, 320*unit, 80*unit, 0,0,320,80,0xE0E5EC,a);
            sprite(out, x + 96*unit, y, 24*unit, 80*unit, 336,0,24,80,0x586371,a);
            int pct = Math.min(100, (int)(progress * 100 + .001f));
            String digits = pct + "%";
            for (int i=0; i<digits.length(); i++) {
                int n = i == digits.length()-1 ? 10 : digits.charAt(i)-'0';
                float dx = 192 + (i - (digits.length()-1)*.5f)*35;
                sprite(out, x + dx*unit, y, 56*unit, 80*unit, 384+n*56,0,56,80,0xA6B7CC,a);
            }
            sprite(out,x,y,760*unit,91.2f*unit,0,96,800,96,0xC0C9D5,hint);
        }
    }

    public void draw(Minecraft client, GuiGraphicsExtractor context, long age, float travel, float opacity) {
        if (client == null || opacity < 0.01f) return;
        int width = context.guiWidth();
        int height = context.guiHeight();
        if (width <= 0 || height <= 0) return;

        ensureAtlas(client);
        AbstractTexture texture = client.getTextureManager().getTexture(GLYPHS);
        if (texture == null) return;

        double seconds = age * 0.001;
        float intro = smooth(age / 600f);
        project(seconds, intro);
        float scale = Math.min(height * 0.49f / (ROWS * CELL_HEIGHT), width * 0.61f / (COLUMNS * CELL_WIDTH));
        scale = Mth.lerp(travel, scale, Math.min(height * .78f / (ROWS * CELL_HEIGHT), width * .44f / (COLUMNS * CELL_WIDTH)));
        float originX = width * Mth.lerp(travel, .5f, .31f);
        float originY = height * Mth.lerp(travel, .45f, .49f);
        float atlasW = GLYPH_BITS.length * CELL_WIDTH;
        float v2 = 5.0f / 6.0f;

        // Measure the visible silhouette so the fill reaches the tip even as the egg tilts.
        int first = 0, last = depth.length - 1;
        while (first <= last && depth[first] == Double.NEGATIVE_INFINITY) first++;
        while (last >= first && depth[last] == Double.NEGATIVE_INFINITY) last--;
        if (first > last) return;
        float edge = Mth.lerp(progress, last / COLUMNS + 1f, first / COLUMNS - 1f);
        quadCount = 0;
        for (int row = 0; row < ROWS; row++) {
            float y = row - (ROWS - 1) * 0.5f;
            int rowBase = row * COLUMNS;
            for (int col = 0; col < COLUMNS; col++) {
                int cell = rowBase + col;
                if (depth[cell] == Double.NEGATIVE_INFINITY) continue;

                float x = col - (COLUMNS - 1) * 0.5f;
                float seed = CELL_SEED[cell];
                float order = 0.40f + x * 0.009f + y * 0.006f + seed * 0.30f;
                float gather = 1f - smooth((intro - order + 0.48f) / 0.52f);
                float cellAlpha = (1f - smooth(gather * 1.3f)) * opacity;
                if (cellAlpha < 0.025f) continue;
                float sweep = gather * (0.3f + seed * 0.6f);
                float gx = (x - y * sweep * .76f) * CELL_WIDTH - 2;
                float gy = (y + x * sweep * .56f) * CELL_HEIGHT - 2;
                float brightness = Mth.clamp(light[cell] + (seed - 0.5f) * 0.19f, 0f, 1f);
                int glyph = Math.min(GLYPH_BITS.length - 1, (int) (brightness * GLYPH_BITS.length));
                if (gather > 0.3f) glyph = Math.min(glyph, 4);

                float level = row - edge + (seed - .5f) * .55f;
                float filled = smooth((level + .8f) / 1.6f);
                float lip = Math.max(0, 1 - Math.abs(level) * 1.4f);
                int lit = blendRgb(LIGHT_RAYS_ACCENT, 0xFFFFFF, smooth(brightness * 1.25f + lip));
                int rgb = blendRgb(0x69798D, lit, filled);
                float ink = (.71f + brightness * .29f) * (.44f + .56f * filled) * cellAlpha;

                int idx = quadCount++;
                float x1 = originX + gx * scale;
                float y1 = originY + gy * scale;
                float sizePx = 5.0f * scale;
                qx1[idx] = x1;
                qy1[idx] = y1;
                qx2[idx] = x1 + sizePx;
                qy2[idx] = y1 + sizePx;
                qu1[idx] = (glyph * CELL_WIDTH) / atlasW;
                qu2[idx] = (glyph * CELL_WIDTH + 5.0f) / atlasW;
                qColor[idx] = color(rgb, ink);
            }
        }

        if (quadCount <= 0) return;
        GpuTextureView view = texture.getTextureView();
        if (view == null) return;
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        context.guiRenderState.addGuiElement(new EggGlyphBatchState(
                RenderPipelines.GUI_TEXTURED,
                TextureSetup.singleTexture(view, sampler),
                new ScreenRectangle(0, 0, width, height),
                v2
        ));
    }

    private void project(double seconds, float intro) {
        Arrays.fill(depth, Double.NEGATIVE_INFINITY);
        double yaw = seconds * 0.92;
        double lean = -0.39 + Math.sin(seconds * 1.15) * 0.055;
        double pitch = Math.sin(seconds * 0.94) * 0.15;
        double cosYaw = Math.cos(yaw);
        double sinYaw = Math.sin(yaw);
        double cosLean = Math.cos(lean);
        double sinLean = Math.sin(lean);
        double cosPitch = Math.cos(pitch);
        double sinPitch = Math.sin(pitch);
        double size = 0.49 + 0.51 * intro;
        for (ShellPoint p : SHELL) {
            double spinX = p.x * cosYaw + p.z * sinYaw;
            double spinZ = p.z * cosYaw - p.x * sinYaw;
            double tiltY = p.y * cosPitch - spinZ * sinPitch;
            double z = spinZ * cosPitch + p.y * sinPitch;
            double perspective = size / (1.0 - z * 0.17);
            int col = (int) Math.round((COLUMNS - 1) * 0.5 + (spinX * cosLean - tiltY * sinLean) * perspective / CELL_DEPTH_X);
            int row = (int) Math.round((ROWS - 1) * 0.5 - (tiltY * cosLean + spinX * sinLean) * perspective / CELL_DEPTH_Y);
            if (col < 0 || col >= COLUMNS || row < 0 || row >= ROWS) continue;
            int cell = row * COLUMNS + col;
            if (z <= depth[cell]) continue;
            depth[cell] = z;

            double normalX = p.nx * cosYaw + p.nz * sinYaw;
            double normalZ = p.nz * cosYaw - p.nx * sinYaw;
            double normalY = p.ny * cosPitch - normalZ * sinPitch;
            double nz = normalZ * cosPitch + p.ny * sinPitch;
            double nx = normalX * cosLean - normalY * sinLean;
            double ny = normalY * cosLean + normalX * sinLean;
            double diffuse = Math.max(0.0, -nx * 0.48 + ny * 0.58 + nz * 0.65);
            double gloss = Math.pow(Math.max(0.0, -nx * 0.30 + ny * 0.39 + nz * 0.87), 13);
            double rim = Math.pow(1 - Math.max(0.0, nz), 3) * Math.max(0.0, (ny - nx * 0.5) * 0.55 + 0.18);
            double bounce = Math.max(0.0, nx * 0.62 - ny * 0.38 + nz * 0.18);
            light[cell] = (float) Math.min(1, 0.12 + diffuse * 0.57 + gloss * 0.34 + rim * 0.42 + bounce * 0.23 + p.grain * 0.10);
        }
    }

    public static void ensureAtlas(Minecraft client) {
        if (sharedAtlasRegistered || client == null || client.getTextureManager() == null) return;
        sharedAtlasRegistered = true;
        registerAtlas(client);
    }

    private static void registerAtlas(Minecraft client) {
        NativeImage image = new NativeImage(GLYPH_BITS.length * CELL_WIDTH, 6, true);
        for (int glyph = 0; glyph < GLYPH_BITS.length; glyph++) {
            for (int pixel = 0; pixel < 25; pixel++) {
                if ((GLYPH_BITS[glyph] & (1 << (24 - pixel))) != 0) {
                    image.setPixel(glyph * CELL_WIDTH + pixel % 5, pixel / 5, 0xFFFFFFFF);
                }
            }
        }
        DynamicTexture texture = new DynamicTexture(() -> GLYPHS.toString(), image);
        texture.upload();
        client.getTextureManager().register(GLYPHS, texture);
    }

    private static float[] buildSeeds() {
        float[] seeds = new float[COLUMNS * ROWS];
        for (int i = 0; i < seeds.length; i++) {
            seeds[i] = noise(i);
        }
        return seeds;
    }

    private static ShellPoint[] buildShell() {
        int rings = 76;
        int segments = 128;
        ShellPoint[] shell = new ShellPoint[(rings + 1) * segments];
        for (int ring = 0; ring <= rings; ring++) {
            double angle = ring * Math.PI / rings;
            double sin = Math.sin(angle);
            double cos = Math.cos(angle);
            double radius = sin * (0.74 - cos * 0.16);
            double radialSlope = cos * (0.74 - cos * 0.16) + sin * sin * 0.16;
            double verticalSlope = 1.04 * sin;
            double normalLength = Math.hypot(verticalSlope, radialSlope);
            for (int segment = 0; segment < segments; segment++) {
                double longitude = (segment + (ring % 2) * 0.5) * Math.TAU / segments;
                double u = Math.cos(longitude);
                double v = Math.sin(longitude);
                double x = radius * u;
                double y = cos * 1.04;
                double z = radius * v;
                double grain = Math.sin(x * 29 + Math.sin(y * 18) * 2.1) * Math.sin(z * 24 - y * 14);
                shell[ring * segments + segment] = new ShellPoint(x, y, z,
                        verticalSlope * u / normalLength, radialSlope / normalLength, verticalSlope * v / normalLength, grain);
            }
        }
        return shell;
    }

    private static float noise(int cell) {
        int hash = (cell + 1) * 0x9E3779B9;
        hash = (hash ^ (hash >>> 16)) * 0x85EBCA6B;
        return ((hash ^ (hash >>> 13)) & 0xFFFF) / 65535f;
    }

    private static float smooth(float value) {
        float t = Mth.clamp(value, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private static int color(int rgb, float alpha) {
        return rgb | (Math.round(Mth.clamp(alpha, 0f, 1f) * 255) << 24);
    }

    private static int blendRgb(int from, int to, float amount) {
        int red = Mth.lerpInt(amount, from >> 16, to >> 16);
        int green = Mth.lerpInt(amount, (from >> 8) & 255, (to >> 8) & 255);
        int blue = Mth.lerpInt(amount, from & 255, to & 255);
        return red << 16 | green << 8 | blue;
    }

    private final class EggGlyphBatchState implements GuiElementRenderState {
        private final RenderPipeline pipeline;
        private final TextureSetup textureSetup;
        private final ScreenRectangle bounds;
        private final float v2;

        EggGlyphBatchState(RenderPipeline pipeline, TextureSetup textureSetup, ScreenRectangle bounds, float v2) {
            this.pipeline = pipeline;
            this.textureSetup = textureSetup;
            this.bounds = bounds;
            this.v2 = v2;
        }

        @Override
        public void buildVertices(VertexConsumer consumer) {
            for (int i = 0; i < quadCount; i++) {
                float x1 = qx1[i];
                float y1 = qy1[i];
                float x2 = qx2[i];
                float y2 = qy2[i];
                float u1 = qu1[i];
                float u2 = qu2[i];
                int col = qColor[i];
                consumer.addVertexWith2DPose(IDENTITY, x1, y1).setUv(u1, 0.0f).setColor(col);
                consumer.addVertexWith2DPose(IDENTITY, x1, y2).setUv(u1, v2).setColor(col);
                consumer.addVertexWith2DPose(IDENTITY, x2, y2).setUv(u2, v2).setColor(col);
                consumer.addVertexWith2DPose(IDENTITY, x2, y1).setUv(u2, 0.0f).setColor(col);
            }
        }

        @Override
        public RenderPipeline pipeline() {
            return pipeline;
        }

        @Override
        public TextureSetup textureSetup() {
            return textureSetup;
        }

        @Override
        public ScreenRectangle scissorArea() {
            return null;
        }

        @Override
        public ScreenRectangle bounds() {
            return bounds;
        }
    }

    public record ShellPoint(double x, double y, double z, double nx, double ny, double nz, double grain) {}
}
