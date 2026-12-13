package egg.client.module.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.mixin.ClientPlayerInteractionManagerAccessor;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ColorSetting;
import egg.client.module.setting.ModeSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.render.msdf.Font;
import egg.client.render.msdf.Fonts;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.ParticleBlurRenderer;
import egg.client.render.shader.Pipelines;
import egg.client.ui.theme.Theme;
import egg.client.util.ColorUtil;
import egg.client.util.ProjectUtil;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import egg.client.render.WorldMeshBuffer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix3x2f;
import org.joml.Vector2f;

public class BreakBlock extends Module {
    private static final String STYLE_CIRCLE = "Круг";
    private static final String STYLE_RESONANCE = "Резонанс";

    private static final String STYLE_FRACTURE = "Разлом";
    private Vec3 impact;
    private float previousProgress;
    private final ModeSetting style = new ModeSetting("Стиль", STYLE_CIRCLE, "Вид индикатора разрушения блока", STYLE_CIRCLE, STYLE_RESONANCE, STYLE_FRACTURE);
    private final ModeSetting colorMode = new ModeSetting("Режим цвета", "Тема", "Цветовая схема", "Тема", "Кастом", "Градиент");
    private final ColorSetting customColor = new ColorSetting("Цвет", 0xFF8B5CF6, "Цвет индикатора");
    private final SliderSetting radius = new SliderSetting("Радиус", 0.35, 0.20, 0.46, 0.02, "Размер круга на грани блока");
    private final SliderSetting ringWidth = new SliderSetting("Толщина", 0.045, 0.02, 0.10, 0.005, "Ширина полосы прогресса");
    private final BooleanSetting glow = new BooleanSetting("Свечение", true, "Неоновое свечение прогресса разрушения");
    private final BooleanSetting showPercent = new BooleanSetting("Проценты", true, "Отображать процент разрушения");
    private final BooleanSetting hideVanilla = new BooleanSetting("Скрыть ваниль", true, "Скрыть стандартные пиксельные трещины разрушения");

    private final ByteBufferBuilder allocBloom = createReusableAllocator(32768);
    private final ByteBufferBuilder allocHalo = createReusableAllocator(32768);
    private final ByteBufferBuilder allocCore = createReusableAllocator(32768);

    private float smoothProgress = 0.0f;
    private BlockPos currentBreakingPos = null;
    private Direction currentBreakingSide = Direction.UP;
    private final Vector2f scratchPos = new Vector2f();

    private static ByteBufferBuilder createReusableAllocator(int size) {
        return new ByteBufferBuilder(size) {
            @Override
            public void close() {
                this.discard();
            }
        };
    }

    public BreakBlock() {
        super("Break Block", "Индикатор прогресса разрушения блока", Category.ESP);
        this.customColor.setVisible(() -> this.colorMode.is("Кастом"));
        this.radius.setVisible(() -> this.style.is(STYLE_CIRCLE));
        this.ringWidth.setVisible(() -> this.style.is(STYLE_CIRCLE));
        addSettings(style, colorMode, customColor, radius, ringWidth, glow, showPercent, hideVanilla);
    }

    @Override
    public void onDisable() {
        super.onDisable();
        clearShards();
        this.smoothProgress = 0.0f;
        this.currentBreakingPos = null;
    }

    public boolean shouldHideVanilla() {
        return isEnabled() && this.hideVanilla.get() && this.currentBreakingPos != null && this.smoothProgress > 0.01f;
    }

    public void onTick() {
        if (!isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (!shards.isEmpty() && (mc == null || mc.level != shardLevel.get() || !style.is(STYLE_FRACTURE))) clearShards();
        if (mc == null || mc.player == null || mc.level == null || mc.gameMode == null) {
            this.smoothProgress = 0.0f;
            this.currentBreakingPos = null;
            return;
        }

        ClientPlayerInteractionManagerAccessor accessor = (ClientPlayerInteractionManagerAccessor) mc.gameMode;
        float rawProgress = accessor.getCurrentBreakingProgress();
        BlockPos pos = accessor.getCurrentBreakingPos();
        boolean isBreaking = accessor.isBreakingBlock() && rawProgress > 0.0f && pos != null;

        if (!isBreaking || mc.level.isEmptyBlock(pos)) {
            this.smoothProgress = 0.0f;
            this.currentBreakingPos = null;
            return;
        }

        if (this.currentBreakingPos == null || !this.currentBreakingPos.equals(pos) || rawProgress < this.smoothProgress * 0.4f) {
            impact = null;
            previousProgress = rawProgress;
            this.smoothProgress = rawProgress;
        } else {
            previousProgress = this.smoothProgress;
            this.smoothProgress = style.is(STYLE_FRACTURE) ? rawProgress : Mth.lerp(0.55f, this.smoothProgress, rawProgress);
        }
        this.currentBreakingPos = pos;

        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos)) {
            if (impact == null) impact = hit.getLocation();
            this.currentBreakingSide = hit.getDirection();
        } else if (this.currentBreakingSide == null) {
            this.currentBreakingSide = Direction.UP;
        }
    }

    private int getActiveColor(float progress, int alpha) {
        if (this.colorMode.is("Кастом")) {
            int rgb = this.customColor.get();
            return ColorUtil.rgba((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, alpha);
        } else if (this.colorMode.is("Градиент")) {
            float r, g, b;
            if (progress < 0.5f) {
                float factor = progress / 0.5f;
                r = 1.0f;
                g = 0.35f + factor * 0.65f;
                b = 0.15f;
            } else {
                float factor = (progress - 0.5f) / 0.5f;
                r = 1.0f - factor * 0.85f;
                g = 1.0f;
                b = 0.25f + factor * 0.70f;
            }
            return ColorUtil.rgba((int) (r * 255), (int) (g * 255), (int) (b * 255), alpha);
        } else {
            int themeCol = Theme.getAccent();
            return ColorUtil.rgba((themeCol >> 16) & 0xFF, (themeCol >> 8) & 0xFF, themeCol & 0xFF, alpha);
        }
    }

    private static Vec3 getTangentU(Direction side) {
        return switch (side) {
            case UP, DOWN -> new Vec3(1, 0, 0);
            case NORTH -> new Vec3(-1, 0, 0);
            case SOUTH -> new Vec3(1, 0, 0);
            case WEST -> new Vec3(0, 0, 1);
            case EAST -> new Vec3(0, 0, -1);
        };
    }

    private static Vec3 getTangentV(Direction side) {
        return switch (side) {
            case UP -> new Vec3(0, 0, 1);
            case DOWN -> new Vec3(0, 0, -1);
            case NORTH, SOUTH, WEST, EAST -> new Vec3(0, 1, 0);
        };
    }

    public void renderWorld3D(PoseStack matrices, Camera camera, float tickDelta, WorldMeshBuffer immediate, Vec3 camPos) {
        if (!isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) return;
        if (shardLevel.get() == mc.level && style.is(STYLE_FRACTURE)) renderShards(mc, immediate, camPos, tickDelta);
        if (currentBreakingPos == null || smoothProgress < 0.01f) return;
        if (mc.level.isEmptyBlock(this.currentBreakingPos)) {
            this.smoothProgress = 0.0f;
            this.currentBreakingPos = null;
            return;
        }

        if (style.is(STYLE_FRACTURE)) {
            renderFracture(mc, camPos, tickDelta);
        } else if (this.style.is(STYLE_RESONANCE)) {
            renderResonanceStyle(mc, matrices, immediate, camPos);
        } else {
            renderCircleStyle(immediate, camPos);
        }
    }

    private void renderFracture(Minecraft mc, Vec3 camPos, float tickDelta) {
        BlockPos pos = currentBreakingPos;
        VoxelShape shape = mc.level.getBlockState(pos).getShape(mc.level, pos);
        if (shape.isEmpty()) return;
        AABB box = shape.bounds().move(pos).inflate(0.003);
        Vec3 center = box.getCenter();
        Vec3 half = new Vec3(box.getXsize(), box.getYsize(), box.getZsize()).scale(0.5);
        Vec3 hit = impact == null ? center : impact;
        Vec3 origin = new Vec3(Mth.clamp(hit.x, box.minX, box.maxX),
                Mth.clamp(hit.y, box.minY, box.maxY), Mth.clamp(hit.z, box.minZ, box.maxZ));
        Vec3 delta = center.subtract(origin);
        double reach = half.add(Math.abs(delta.x), Math.abs(delta.y), Math.abs(delta.z)).length();
        float progress = Mth.lerp(Mth.clamp(tickDelta, 0f, 1f), previousProgress, smoothProgress);
        float radius = 0.045f + (float)reach * (float)Math.pow(progress, 0.72) * 1.14f;
        int color = getActiveColor(progress, 255);
        try (ByteBufferBuilder arena = allocCore) {
            BufferBuilder buf = new BufferBuilder(arena, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL);
            for (Direction side : Direction.values()) {
                Vec3 n = Vec3.atLowerCornerOf(side.getUnitVec3i());
                Vec3 face = center.add(n.scale(Math.abs(n.dot(half))));
                if (camPos.subtract(face).dot(n) <= 0) continue;
                Vec3 u = getTangentU(side), v = getTangentV(side);
                u = u.scale(Math.abs(u.dot(half)));
                v = v.scale(Math.abs(v.dot(half)));
                for (int i = 0; i < 4; i++) {
                    Vec3 point = face.add(i == 1 || i == 2 ? u : u.reverse()).add(i >= 2 ? v : v.reverse());
                    Vec3 p = point.subtract(camPos);
                    Vec3 offset = point.subtract(origin).scale(0.5);
                    buf.addVertex((float)p.x, (float)p.y, (float)p.z)
                            .setUv(glow.get() ? 1f : 0f, radius).setColor(color)
                            .setNormal((float)offset.x, (float)offset.y, (float)offset.z);
                }
            }
            MeshData mesh = buf.build();
            if (mesh != null) MeshDrawUtil.drawLabeled(Pipelines.BREAK_FRACTURE, mesh, "egg fracture");
        }
    }

    private record Shard(Vec3 start, Vec3 velocity, double size, double spin, double born, double life, int color) {}
    private final java.util.ArrayDeque<Shard> shards = new java.util.ArrayDeque<>();
    private java.lang.ref.WeakReference<net.minecraft.client.multiplayer.ClientLevel> shardLevel = new java.lang.ref.WeakReference<>(null);

    private void clearShards() {
        shards.clear();
        shardLevel.clear();
    }

    public void onBroken(BlockPos pos) {
        if (!style.is(STYLE_FRACTURE)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (shardLevel.get() != mc.level) {
            shards.clear();
            shardLevel = new java.lang.ref.WeakReference<>(mc.level);
        }
        Vec3 start = new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        Direction side = Direction.UP;
        if (mc.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(pos)) {
            start = hit.getLocation();
            side = hit.getDirection();
        } else if (pos.equals(currentBreakingPos) && impact != null) {
            start = impact;
            side = currentBreakingSide;
        }
        Vec3 n = Vec3.atLowerCornerOf(side.getUnitVec3i());
        var random = java.util.concurrent.ThreadLocalRandom.current();
        int color = getActiveColor(1f, 255);
        for (int i = 0; i < 16; i++) {
            double angle = i * Math.PI / 8.0 + random.nextDouble(0.3);
            double speed = random.nextDouble(0.55, 1.85);
            Vec3 velocity = new Vec3(Math.cos(angle)*speed, random.nextDouble(0.4, 2.45), Math.sin(angle)*speed)
                    .add(n.scale(random.nextDouble(0.2, 0.9)));
            if (shards.size() >= 96) shards.removeFirst();
            shards.addLast(new Shard(start, velocity, random.nextDouble(0.022, 0.065),
                    random.nextDouble(-18, 18), mc.level.getGameTime(), random.nextDouble(0.35, 0.68), color));
        }
    }

    private void renderShards(Minecraft mc, WorldMeshBuffer immediate, Vec3 camPos, float tickDelta) {
        if (shards.isEmpty()) return;
        double now = mc.level.getGameTime() + tickDelta;
        shards.removeIf(s -> now - s.born >= s.life * 20);
        if (shards.isEmpty()) return;
        VertexConsumer buf = immediate.getBuffer(RenderTypes.debugQuads());
        for (Shard s : shards) {
            double t = Math.max(0, now - s.born) / 20;
            double fade = Math.min(1, (1 - t / s.life) * 2.3);
            Vec3 p = s.start.subtract(camPos).add(s.velocity.scale(t)).add(0, -4.9*t*t, 0);
            double angle = s.spin * (t + 1);
            double size = s.size * fade;
            Vec3 axis = new Vec3(Math.cos(angle), Math.sin(angle), 0).scale(size);
            Vec3 across = new Vec3(-Math.sin(angle), Math.cos(angle), 0).scale(size * 0.43);
            Vec3 tip = p.add(axis), tail = p.subtract(axis.scale(0.65));
            Vec3 left = p.add(across), right = p.subtract(across);
            Vec3 ridge = p.add(0, 0, size * 0.55);
            int tint = (s.color & 0xFFFFFF) | ((int)(240*fade) << 24);
            int shine = ((int)(250*fade) << 24) | 0xF5FAFF;
            shardFace(buf, tip, left, ridge, shine);
            shardFace(buf, left, tail, ridge, tint);
            shardFace(buf, tail, right, ridge, tint);
            shardFace(buf, right, tip, ridge, tint);
            shardFace(buf, tip, right, tail, tint);
            shardFace(buf, tail, left, tip, tint);
        }
    }

    private static void shardFace(VertexConsumer buf, Vec3 a, Vec3 b, Vec3 c, int color) {
        buf.addVertex((float)a.x, (float)a.y, (float)a.z).setColor(color);
        buf.addVertex((float)b.x, (float)b.y, (float)b.z).setColor(color);
        buf.addVertex((float)c.x, (float)c.y, (float)c.z).setColor(color);
        buf.addVertex((float)c.x, (float)c.y, (float)c.z).setColor(color);
    }

    private void renderCircleStyle(WorldMeshBuffer immediate, Vec3 camPos) {
        Direction side = this.currentBreakingSide != null ? this.currentBreakingSide : Direction.UP;
        Vec3 blockCenter = new Vec3(
                this.currentBreakingPos.getX() + 0.5,
                this.currentBreakingPos.getY() + 0.5,
                this.currentBreakingPos.getZ() + 0.5
        );
        Vec3 faceNormal = Vec3.atLowerCornerOf(side.getUnitVec3i());

        Vec3 u = getTangentU(side);
        Vec3 v = getTangentV(side);

        float prog = Mth.clamp(this.smoothProgress, 0.0f, 1.0f);
        float baseRad = (float) this.radius.get();
        float w = (float) this.ringWidth.get();
        float rIn = Math.max(0.08f, baseRad - w);
        float rOut = baseRad;

        VertexConsumer quadBuf = immediate.getBuffer(RenderTypes.debugQuads());
        VertexConsumer lightBuf = immediate.getBuffer(RenderTypes.lightning());

        Vec3 trackCenter = blockCenter.add(faceNormal.scale(0.503));
        renderBackgroundTrack(quadBuf, trackCenter, u, v, camPos, rIn, rOut);

        Vec3 arcCenter = blockCenter.add(faceNormal.scale(0.506));
        renderRadialProgress(lightBuf, arcCenter, u, v, camPos, rIn, rOut, prog);
    }

    private void renderResonanceStyle(Minecraft mc, PoseStack matrices, WorldMeshBuffer immediate, Vec3 camPos) {
        BlockPos pos = this.currentBreakingPos;
        BlockState state = mc.level.getBlockState(pos);
        VoxelShape shape = state.getShape(mc.level, pos);
        AABB box = shape.isEmpty() ? new AABB(pos) : shape.bounds().move(pos);

        float prog = Mth.clamp(this.smoothProgress, 0.0f, 1.0f);
        float eased = 1.0f - (1.0f - prog) * (1.0f - prog);
        double timeSec = (System.nanoTime() % 60_000_000_000L) / 1_000_000_000.0;
        float pulse = 0.5f + 0.5f * (float) Math.sin(timeSec * 6.5);

        int col = getActiveColor(prog, 255);
        int r = (col >> 16) & 0xFF;
        int g = (col >> 8) & 0xFF;
        int b = col & 0xFF;

        int coreR = Mth.clamp((int) Mth.lerp(0.65f + 0.20f * prog, r, 255.0f), 0, 255);
        int coreG = Mth.clamp((int) Mth.lerp(0.65f + 0.20f * prog, g, 255.0f), 0, 255);
        int coreB = Mth.clamp((int) Mth.lerp(0.65f + 0.20f * prog, b, 255.0f), 0, 255);

        float cx = (float) ((box.minX + box.maxX) * 0.5 - camPos.x);
        float cy = (float) ((box.minY + box.maxY) * 0.5 - camPos.y);
        float cz = (float) ((box.minZ + box.maxZ) * 0.5 - camPos.z);

        float hx = (float) ((box.maxX - box.minX) * 0.5);
        float hy = (float) ((box.maxY - box.minY) * 0.5);
        float hz = (float) ((box.maxZ - box.minZ) * 0.5);

        float coreScale = Mth.lerp(eased, 0.16f, 0.985f);
        float ix1 = cx - hx * coreScale;
        float iy1 = cy - hy * coreScale;
        float iz1 = cz - hz * coreScale;
        float ix2 = cx + hx * coreScale;
        float iy2 = cy + hy * coreScale;
        float iz2 = cz + hz * coreScale;

        float expand = Mth.lerp(eased, 0.042f, 0.004f);
        float ox1 = cx - hx - expand;
        float oy1 = cy - hy - expand;
        float oz1 = cz - hz - expand;
        float ox2 = cx + hx + expand;
        float oy2 = cy + hy + expand;
        float oz2 = cz + hz + expand;

        VertexConsumer quadBuf = immediate.getBuffer(RenderTypes.debugQuads());
        VertexConsumer lightBuf = immediate.getBuffer(RenderTypes.lightning());

        int innerFillA = Math.round(28 + 64 * prog + 14 * pulse * prog);
        emitTranslucentBox(quadBuf, ix1, iy1, iz1, ix2, iy2, iz2, r, g, b, innerFillA);

        int shellTintA = Math.round(16 + 34 * prog);
        emitTranslucentBox(quadBuf, ox1, oy1, oz1, ox2, oy2, oz2, r, g, b, shellTintA);

        float scanY = Mth.lerp(eased, cy - hy, cy + hy);
        float bandHalf = 0.022f + 0.012f * prog;
        emitScanBand(lightBuf, cx - hx - 0.003f, cz - hz - 0.003f, cx + hx + 0.003f, cz + hz + 0.003f,
                scanY, bandHalf, coreR, coreG, coreB, Math.round(145 + 90 * prog));

        immediate.endBatch();

        PoseStack.Pose entry = matrices.last();
        boolean useGlow = this.glow.get();
        float bracketLen = Math.min(hx, Math.min(hy, hz)) * Mth.lerp(eased, 0.34f, 0.52f);

        if (useGlow) {
            try (ByteBufferBuilder allocB = this.allocBloom) {
                BufferBuilder bufBloom = new BufferBuilder(allocB, PrimitiveTopology.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH);
                int bloomA = Mth.clamp(Math.round(95 + 85 * prog), 0, 255);
                buildBoxLines(bufBloom, entry, ix1, iy1, iz1, ix2, iy2, iz2, r, g, b, bloomA, 4.6f);
                buildCornerBrackets(bufBloom, entry, ox1, oy1, oz1, ox2, oy2, oz2, bracketLen, r, g, b, bloomA, 5.2f);
                MeshData builtBloom = bufBloom.build();
                if (builtBloom != null) {
                    float sigma = Mth.clamp(2.2f + 1.4f * prog, 1.5f, 4.0f);
                    float bloomAlpha = Mth.clamp(0.55f + 0.40f * prog, 0.2f, 1.0f);
                    ParticleBlurRenderer.INSTANCE.render(sigma, bloomAlpha,
                            () -> MeshDrawUtil.drawLabeled(Pipelines.LIGHTNING_DEPTH, builtBloom, "egg breakblock bloom"));
                }
            }
        }

        try (ByteBufferBuilder allocH = this.allocHalo; ByteBufferBuilder allocC = this.allocCore) {
            BufferBuilder bufHalo = new BufferBuilder(allocH, PrimitiveTopology.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH);
            BufferBuilder bufCore = new BufferBuilder(allocC, PrimitiveTopology.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH);

            int haloA = Mth.clamp(Math.round(135 + 100 * prog), 0, 255);
            int coreA = Mth.clamp(Math.round(205 + 50 * prog), 0, 255);

            buildBoxLines(bufHalo, entry, ix1, iy1, iz1, ix2, iy2, iz2, r, g, b, haloA, 2.4f);
            buildBoxLines(bufCore, entry, ix1, iy1, iz1, ix2, iy2, iz2, coreR, coreG, coreB, coreA, 1.25f);

            buildCornerBrackets(bufHalo, entry, ox1, oy1, oz1, ox2, oy2, oz2, bracketLen, r, g, b, haloA, 3.0f);
            buildCornerBrackets(bufCore, entry, ox1, oy1, oz1, ox2, oy2, oz2, bracketLen, coreR, coreG, coreB, coreA, 1.55f);

            MeshData builtHalo = bufHalo.build();
            if (builtHalo != null) {
                MeshDrawUtil.drawLabeled(Pipelines.LIGHTNING_DEPTH, builtHalo, "egg breakblock halo");
            }
            MeshData builtCore = bufCore.build();
            if (builtCore != null) {
                MeshDrawUtil.drawLabeled(Pipelines.LIGHTNING_DEPTH, builtCore, "egg breakblock core");
            }
        }
    }

    private static void emitTranslucentBox(VertexConsumer buf, float x1, float y1, float z1, float x2, float y2, float z2, int r, int g, int b, int a) {
        if (a <= 0) return;
        emitFaceQuad(buf, x1, y1, z1, x2, y1, z1, x2, y1, z2, x1, y1, z2, r, g, b, a);
        emitFaceQuad(buf, x1, y2, z1, x1, y2, z2, x2, y2, z2, x2, y2, z1, r, g, b, a);
        emitFaceQuad(buf, x2, y1, z1, x1, y1, z1, x1, y2, z1, x2, y2, z1, r, g, b, a);
        emitFaceQuad(buf, x1, y1, z2, x2, y1, z2, x2, y2, z2, x1, y2, z2, r, g, b, a);
        emitFaceQuad(buf, x1, y1, z1, x1, y1, z2, x1, y2, z2, x1, y2, z1, r, g, b, a);
        emitFaceQuad(buf, x2, y1, z2, x2, y1, z1, x2, y2, z1, x2, y2, z2, r, g, b, a);
    }

    private static void emitFaceQuad(VertexConsumer buf, float x1, float y1, float z1, float x2, float y2, float z2,
                                     float x3, float y3, float z3, float x4, float y4, float z4, int r, int g, int b, int a) {
        buf.addVertex(x1, y1, z1).setColor(r, g, b, a);
        buf.addVertex(x2, y2, z2).setColor(r, g, b, a);
        buf.addVertex(x3, y3, z3).setColor(r, g, b, a);
        buf.addVertex(x4, y4, z4).setColor(r, g, b, a);
    }

    private static void emitScanBand(VertexConsumer buf, float x1, float z1, float x2, float z2,
                                     float yCenter, float halfH, int r, int g, int b, int peakA) {
        float yTop = yCenter + halfH;
        float yBot = yCenter - halfH;
        float[][] walls = {
                {x1, z1, x2, z1},
                {x2, z1, x2, z2},
                {x2, z2, x1, z2},
                {x1, z2, x1, z1}
        };
        for (float[] wall : walls) {
            buf.addVertex(wall[0], yCenter, wall[1]).setColor(r, g, b, peakA);
            buf.addVertex(wall[2], yCenter, wall[3]).setColor(r, g, b, peakA);
            buf.addVertex(wall[2], yTop, wall[3]).setColor(r, g, b, 0);
            buf.addVertex(wall[0], yTop, wall[1]).setColor(r, g, b, 0);

            buf.addVertex(wall[0], yBot, wall[1]).setColor(r, g, b, 0);
            buf.addVertex(wall[2], yBot, wall[3]).setColor(r, g, b, 0);
            buf.addVertex(wall[2], yCenter, wall[3]).setColor(r, g, b, peakA);
            buf.addVertex(wall[0], yCenter, wall[1]).setColor(r, g, b, peakA);
        }
    }

    private static void buildBoxLines(BufferBuilder builder, PoseStack.Pose entry,
                                      float x1, float y1, float z1, float x2, float y2, float z2,
                                      int r, int g, int b, int a, float width) {
        if (a <= 0) return;
        int col = (a << 24) | (r << 16) | (g << 8) | b;

        emitLine(builder, entry, x1, y1, z1, x2, y1, z1, col, width);
        emitLine(builder, entry, x2, y1, z1, x2, y1, z2, col, width);
        emitLine(builder, entry, x2, y1, z2, x1, y1, z2, col, width);
        emitLine(builder, entry, x1, y1, z2, x1, y1, z1, col, width);

        emitLine(builder, entry, x1, y2, z1, x2, y2, z1, col, width);
        emitLine(builder, entry, x2, y2, z1, x2, y2, z2, col, width);
        emitLine(builder, entry, x2, y2, z2, x1, y2, z2, col, width);
        emitLine(builder, entry, x1, y2, z2, x1, y2, z1, col, width);

        emitLine(builder, entry, x1, y1, z1, x1, y2, z1, col, width);
        emitLine(builder, entry, x2, y1, z1, x2, y2, z1, col, width);
        emitLine(builder, entry, x2, y1, z2, x2, y2, z2, col, width);
        emitLine(builder, entry, x1, y1, z2, x1, y2, z2, col, width);
    }

    private static void buildCornerBrackets(BufferBuilder builder, PoseStack.Pose entry,
                                            float x1, float y1, float z1, float x2, float y2, float z2,
                                            float len, int r, int g, int b, int a, float width) {
        if (a <= 0 || len <= 0.001f) return;
        int col = (a << 24) | (r << 16) | (g << 8) | b;
        float[] xs = {x1, x2};
        float[] ys = {y1, y2};
        float[] zs = {z1, z2};
        for (int xi = 0; xi < 2; xi++) {
            float sx = xi == 0 ? 1.0f : -1.0f;
            for (int yi = 0; yi < 2; yi++) {
                float sy = yi == 0 ? 1.0f : -1.0f;
                for (int zi = 0; zi < 2; zi++) {
                    float sz = zi == 0 ? 1.0f : -1.0f;
                    float vx = xs[xi];
                    float vy = ys[yi];
                    float vz = zs[zi];
                    emitLine(builder, entry, vx, vy, vz, vx + sx * len, vy, vz, col, width);
                    emitLine(builder, entry, vx, vy, vz, vx, vy + sy * len, vz, col, width);
                    emitLine(builder, entry, vx, vy, vz, vx, vy, vz + sz * len, col, width);
                }
            }
        }
    }

    private static void emitLine(BufferBuilder builder, PoseStack.Pose entry,
                                 float x1, float y1, float z1, float x2, float y2, float z2, int col, float width) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float dz = z2 - z1;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1.0E-5F) return;
        float inv = 1.0F / len;
        builder.addVertex(entry, x1, y1, z1).setColor(col).setNormal(entry, dx * inv, dy * inv, dz * inv).setLineWidth(width);
        builder.addVertex(entry, x2, y2, z2).setColor(col).setNormal(entry, dx * inv, dy * inv, dz * inv).setLineWidth(width);
    }

    private void renderBackgroundTrack(VertexConsumer buf, Vec3 center, Vec3 u, Vec3 v, Vec3 camPos, float rIn, float rOut) {
        int steps = 48;
        int trackAlpha = 125;

        for (int i = 0; i < steps; i++) {
            double a0 = (i * 2.0 * Math.PI) / steps;
            double a1 = ((i + 1) * 2.0 * Math.PI) / steps;

            double c0 = Math.cos(a0), s0 = Math.sin(a0);
            double c1 = Math.cos(a1), s1 = Math.sin(a1);

            Vec3 p0_in = center.add(u.scale(c0 * rIn)).add(v.scale(s0 * rIn));
            Vec3 p0_out = center.add(u.scale(c0 * rOut)).add(v.scale(s0 * rOut));
            Vec3 p1_in = center.add(u.scale(c1 * rIn)).add(v.scale(s1 * rIn));
            Vec3 p1_out = center.add(u.scale(c1 * rOut)).add(v.scale(s1 * rOut));

            buf.addVertex((float) (p0_in.x - camPos.x), (float) (p0_in.y - camPos.y), (float) (p0_in.z - camPos.z)).setColor(14, 16, 22, trackAlpha);
            buf.addVertex((float) (p1_in.x - camPos.x), (float) (p1_in.y - camPos.y), (float) (p1_in.z - camPos.z)).setColor(14, 16, 22, trackAlpha);
            buf.addVertex((float) (p1_out.x - camPos.x), (float) (p1_out.y - camPos.y), (float) (p1_out.z - camPos.z)).setColor(14, 16, 22, trackAlpha);
            buf.addVertex((float) (p0_out.x - camPos.x), (float) (p0_out.y - camPos.y), (float) (p0_out.z - camPos.z)).setColor(14, 16, 22, trackAlpha);
        }
    }

    private void renderRadialProgress(VertexConsumer lightBuf, Vec3 center, Vec3 u, Vec3 v, Vec3 camPos,
                                      float rIn, float rOut, float progress) {
        int totalSteps = 48;
        int activeSteps = Math.max(1, (int) Math.ceil(progress * totalSteps));
        double startAngle = Math.PI * 0.5;

        boolean isGlow = this.glow.get();
        float glowOut = rOut + 0.03f;

        for (int i = 0; i < activeSteps; i++) {
            float t0 = (float) i / totalSteps;
            float t1 = Math.min(progress, (float) (i + 1) / totalSteps);

            double a0 = startAngle - t0 * 2.0 * Math.PI;
            double a1 = startAngle - t1 * 2.0 * Math.PI;

            double c0 = Math.cos(a0), s0 = Math.sin(a0);
            double c1 = Math.cos(a1), s1 = Math.sin(a1);

            Vec3 p0_in = center.add(u.scale(c0 * rIn)).add(v.scale(s0 * rIn));
            Vec3 p0_out = center.add(u.scale(c0 * rOut)).add(v.scale(s0 * rOut));
            Vec3 p1_in = center.add(u.scale(c1 * rIn)).add(v.scale(s1 * rIn));
            Vec3 p1_out = center.add(u.scale(c1 * rOut)).add(v.scale(s1 * rOut));

            int col = getActiveColor(t1, 255);
            int cr = (col >> 16) & 0xFF;
            int cg = (col >> 8) & 0xFF;
            int cb = col & 0xFF;

            lightBuf.addVertex((float) (p0_in.x - camPos.x), (float) (p0_in.y - camPos.y), (float) (p0_in.z - camPos.z)).setColor(cr, cg, cb, 240);
            lightBuf.addVertex((float) (p1_in.x - camPos.x), (float) (p1_in.y - camPos.y), (float) (p1_in.z - camPos.z)).setColor(cr, cg, cb, 240);
            lightBuf.addVertex((float) (p1_out.x - camPos.x), (float) (p1_out.y - camPos.y), (float) (p1_out.z - camPos.z)).setColor(cr, cg, cb, 240);
            lightBuf.addVertex((float) (p0_out.x - camPos.x), (float) (p0_out.y - camPos.y), (float) (p0_out.z - camPos.z)).setColor(cr, cg, cb, 240);

            if (isGlow) {
                Vec3 p0_glow = center.add(u.scale(c0 * glowOut)).add(v.scale(s0 * glowOut));
                Vec3 p1_glow = center.add(u.scale(c1 * glowOut)).add(v.scale(s1 * glowOut));

                lightBuf.addVertex((float) (p0_out.x - camPos.x), (float) (p0_out.y - camPos.y), (float) (p0_out.z - camPos.z)).setColor(cr, cg, cb, 110);
                lightBuf.addVertex((float) (p1_out.x - camPos.x), (float) (p1_out.y - camPos.y), (float) (p1_out.z - camPos.z)).setColor(cr, cg, cb, 110);
                lightBuf.addVertex((float) (p1_glow.x - camPos.x), (float) (p1_glow.y - camPos.y), (float) (p1_glow.z - camPos.z)).setColor(cr, cg, cb, 0);
                lightBuf.addVertex((float) (p0_glow.x - camPos.x), (float) (p0_glow.y - camPos.y), (float) (p0_glow.z - camPos.z)).setColor(cr, cg, cb, 0);
            }
        }

        double headAngle = startAngle - progress * 2.0 * Math.PI;
        double hc = Math.cos(headAngle);
        double hs = Math.sin(headAngle);
        float rMid = (rIn + rOut) * 0.5f;
        Vec3 headPos = center.add(u.scale(hc * rMid)).add(v.scale(hs * rMid));
        float sparkR = (rOut - rIn) * 0.55f;

        Vec3 sp0 = headPos.add(u.scale(-sparkR)).add(v.scale(-sparkR));
        Vec3 sp1 = headPos.add(u.scale(sparkR)).add(v.scale(-sparkR));
        Vec3 sp2 = headPos.add(u.scale(sparkR)).add(v.scale(sparkR));
        Vec3 sp3 = headPos.add(u.scale(-sparkR)).add(v.scale(sparkR));

        lightBuf.addVertex((float) (sp0.x - camPos.x), (float) (sp0.y - camPos.y), (float) (sp0.z - camPos.z)).setColor(255, 255, 255, 255);
        lightBuf.addVertex((float) (sp1.x - camPos.x), (float) (sp1.y - camPos.y), (float) (sp1.z - camPos.z)).setColor(255, 255, 255, 255);
        lightBuf.addVertex((float) (sp2.x - camPos.x), (float) (sp2.y - camPos.y), (float) (sp2.z - camPos.z)).setColor(255, 255, 255, 255);
        lightBuf.addVertex((float) (sp3.x - camPos.x), (float) (sp3.y - camPos.y), (float) (sp3.z - camPos.z)).setColor(255, 255, 255, 255);
    }

    public void render(GuiGraphicsExtractor context, DeltaTracker tickCounter) {
        if (!isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) return;
        if (this.currentBreakingPos == null || this.smoothProgress < 0.01f) return;
        if (mc.level.isEmptyBlock(this.currentBreakingPos)) return;
        if (!this.showPercent.get()) return;

        Direction side = this.currentBreakingSide != null ? this.currentBreakingSide : Direction.UP;
        Vec3 center;
        if (!style.is(STYLE_CIRCLE)) {
            BlockState state = mc.level.getBlockState(this.currentBreakingPos);
            VoxelShape shape = state.getShape(mc.level, this.currentBreakingPos);
            AABB box = shape.isEmpty() ? new AABB(this.currentBreakingPos) : shape.bounds().move(this.currentBreakingPos);
            double offsetX = side.getStepX() * (box.getXsize() * 0.5 + 0.015);
            double offsetY = side.getStepY() * (box.getYsize() * 0.5 + 0.015);
            double offsetZ = side.getStepZ() * (box.getZsize() * 0.5 + 0.015);
            center = box.getCenter().add(offsetX, offsetY, offsetZ);
        } else {
            Vec3 blockCenter = new Vec3(
                    this.currentBreakingPos.getX() + 0.5,
                    this.currentBreakingPos.getY() + 0.5,
                    this.currentBreakingPos.getZ() + 0.5
            );
            center = blockCenter.add(Vec3.atLowerCornerOf(side.getUnitVec3i()).scale(0.508));
        }

        float tickDelta = tickCounter != null ? tickCounter.getGameTimeDeltaPartialTick(false) : 1.0f;
        boolean onScreen = ProjectUtil.toScreen(center.x, center.y, center.z, tickDelta, scratchPos);
        if (!onScreen || !ProjectUtil.isOnScreen(scratchPos)) return;

        int percent = Mth.clamp((int) Math.round(this.smoothProgress * 100.0f), 1, 100);
        String text = percent + "%";

        Font font = Fonts.ROCKSTAR_ROUND_BOLD;
        float fontSize = 11.5f;
        float textW = font.a(text, fontSize);
        float textH = font.a(fontSize);

        float sx = scratchPos.x;
        float sy = scratchPos.y;

        int activeColor = getActiveColor(this.smoothProgress, 255);

        Matrix3x2f mat = new Matrix3x2f().translate(sx, sy);
        font.a(mat, text, -textW * 0.5f + 0.8f, -textH * 0.5f + 0.8f, fontSize, 0xCC000000);
        font.a(mat, text, -textW * 0.5f, -textH * 0.5f, fontSize, activeColor);
        DrawBatcher.flushPending();
    }
}
