package egg.client.module.render;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ColorSetting;
import egg.client.module.setting.ModeSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.ParticleBlurRenderer;
import egg.client.render.shader.Pipelines;
import egg.client.ui.theme.Theme;
import egg.client.util.ColorUtil;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import egg.client.render.WorldMeshBuffer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

public class BlockOverlay extends Module {
    private static BlockOverlay instance;

    public static BlockOverlay getInstance() {
        return instance;
    }

    private static final Identifier WHITE_TEXTURE = Identifier.fromNamespaceAndPath("egg", "textures/misc/white.png");
    private static final float VIEW_SHRINK = 0.9962f;

    private final ModeSetting mode = new ModeSetting("Режим", "Неон", "Стиль подсветки блока", "Неон", "Только грани", "Заливка", "Уголки", "Призма", "Новый год");
    private final ModeSetting colorMode = new ModeSetting("Режим цвета", "Кастом", "Цветовая схема", "Кастом", "Тема", "Градиент");
    private final ColorSetting color = new ColorSetting("Цвет", 0xFF00E5FF, "Основной цвет подсветки");
    private final ColorSetting color2 = new ColorSetting("Второй цвет", 0xFF3B82F6, "Второй цвет для градиента");
    private final SliderSetting alpha = new SliderSetting("Прозрачность", 1.0, 0.1, 1.0, 0.05, "Общая прозрачность эффекта");
    private final SliderSetting lineWidth = new SliderSetting("Толщина линий", 2.2, 0.5, 6.0, 0.1, "Толщина светящихся линий");
    private final SliderSetting smoothSpeed = new SliderSetting("Скорость перехода", 18.0, 5.0, 40.0, 1.0, "Плавность перехода между блоками");
    private final BooleanSetting throughWalls = new BooleanSetting("Через стены", false, "Отображение блока сквозь препятствия");

    private double curMinX, curMinY, curMinZ;
    private double curMaxX, curMaxY, curMaxZ;
    private float curAlpha = 0.0f;
    private boolean hasBox = false;
    private Direction lastHitSide = Direction.UP;
    private long lastTimeNanos = 0L;

    private final ByteBufferBuilder allocQuads = createReusableAllocator(32768);
    private final ByteBufferBuilder allocBloom = createReusableAllocator(32768);
    private final ByteBufferBuilder allocHalo = createReusableAllocator(32768);
    private final ByteBufferBuilder allocCore = createReusableAllocator(32768);

    private static ByteBufferBuilder createReusableAllocator(int size) {
        return new ByteBufferBuilder(size) {
            @Override
            public void close() {
                this.discard();
            }
        };
    }

    public BlockOverlay() {
        super("Block Overlay", "Плавная шейдерная подсветка выбранного блока", Category.ESP);
        instance = this;
        addSettings(mode, colorMode, color, color2, alpha, lineWidth, smoothSpeed, throughWalls);
    }

    @Override
    public void onDisable() {
        super.onDisable();
        this.curAlpha = 0.0f;
        this.hasBox = false;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gameRenderer != null) {
            mc.gameRenderer.setRenderBlockOutline(true);
        }
    }

    public void renderWorld3D(PoseStack matrices, Camera camera, float tickDelta, WorldMeshBuffer immediate, Vec3 camPos) {
        if (!isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) return;

        long now = System.nanoTime();
        if (lastTimeNanos == 0L) {
            lastTimeNanos = now;
        }
        float dt = (now - lastTimeNanos) / 1_000_000_000.0f;
        lastTimeNanos = now;
        dt = Mth.clamp(dt, 0.001f, 0.08f);

        BlockHitResult bhr = null;
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos pos = hit.getBlockPos();
            if (!mc.level.isEmptyBlock(pos)) {
                BlockState state = mc.level.getBlockState(pos);
                VoxelShape shape = state.getShape(mc.level, pos);
                if (!shape.isEmpty()) {
                    bhr = hit;
                }
            }
        }

        float speed = (float) smoothSpeed.get();
        float factor = 1.0f - (float) Math.exp(-speed * dt);

        if (bhr != null) {
            BlockPos pos = bhr.getBlockPos();
            lastHitSide = bhr.getDirection();
            BlockState state = mc.level.getBlockState(pos);
            VoxelShape shape = state.getShape(mc.level, pos);
            AABB targetBox = shape.bounds().move(pos).inflate(0.001);

            if (!hasBox) {
                curMinX = targetBox.minX;
                curMinY = targetBox.minY;
                curMinZ = targetBox.minZ;
                curMaxX = targetBox.maxX;
                curMaxY = targetBox.maxY;
                curMaxZ = targetBox.maxZ;
                hasBox = true;
            } else {
                curMinX += (targetBox.minX - curMinX) * factor;
                curMinY += (targetBox.minY - curMinY) * factor;
                curMinZ += (targetBox.minZ - curMinZ) * factor;
                curMaxX += (targetBox.maxX - curMaxX) * factor;
                curMaxY += (targetBox.maxY - curMaxY) * factor;
                curMaxZ += (targetBox.maxZ - curMaxZ) * factor;
            }
            curAlpha += (1.0f - curAlpha) * factor;
        } else {
            curAlpha += (0.0f - curAlpha) * factor;
            if (curAlpha < 0.001f) {
                curAlpha = 0.0f;
                hasBox = false;
                return;
            }
        }

        float totalAlpha = curAlpha * (float) alpha.get();
        if (totalAlpha <= 0.002f) return;

        int baseColor = resolveColor(0.0f);
        int r = (baseColor >> 16) & 0xFF;
        int g = (baseColor >> 8) & 0xFF;
        int b = baseColor & 0xFF;

        float x1 = (float) (curMinX - camPos.x);
        float y1 = (float) (curMinY - camPos.y);
        float z1 = (float) (curMinZ - camPos.z);
        float x2 = (float) (curMaxX - camPos.x);
        float y2 = (float) (curMaxY - camPos.y);
        float z2 = (float) (curMaxZ - camPos.z);

        if (x1 > x2) { float tmp = x1; x1 = x2; x2 = tmp; }
        if (y1 > y2) { float tmp = y1; y1 = y2; y2 = tmp; }
        if (z1 > z2) { float tmp = z1; z1 = z2; z2 = tmp; }

        String curMode = mode.get();
        if (curMode.equals("Уголки") || curMode.equals("Призма") || curMode.equals("Новый год")) {
            BlockPos targetPos = bhr != null ? bhr.getBlockPos() : null;
            renderSurfaceOverlay(matrices, targetPos, x1, y1, z1, x2, y2, z2, r, g, b, totalAlpha);
            return;
        }

        boolean doFill = curMode.equals("Неон") || curMode.equals("Заливка");
        boolean doNeon = curMode.equals("Неон") || curMode.equals("Только грани");

        if (doFill) {
            RenderPipeline facePipeline = throughWalls.get() ? Pipelines.AURA_TEXTURE : Pipelines.AURA_TEXTURE_DEPTH;
            try (ByteBufferBuilder allocQuads = this.allocQuads) {
                BufferBuilder bufQuads = new BufferBuilder(allocQuads, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                BlockPos targetPos = bhr != null ? bhr.getBlockPos() : null;
                renderFaceGlow(bufQuads, targetPos, x1, y1, z1, x2, y2, z2, r, g, b, totalAlpha, curMode.equals("Неон"));
                MeshData builtQuads = bufQuads.build();
                if (builtQuads != null) {
                    MeshDrawUtil.drawLabeledTextured(facePipeline, builtQuads, "egg block overlay face", WHITE_TEXTURE);
                }
            }
        }

        if (doNeon) {
            renderNeonOutline(matrices, camPos, x1, y1, z1, x2, y2, z2, r, g, b, totalAlpha);
        }
    }

    private boolean isOccludedFace(Minecraft mc, BlockPos pos, Direction dir) {
        if (pos == null || mc.level == null) return false;
        BlockPos neighborPos = pos.relative(dir);
        BlockState state = mc.level.getBlockState(neighborPos);
        return state.isSolidRender();
    }

    private void renderFaceGlow(BufferBuilder buf, BlockPos pos, float x1, float y1, float z1, float x2, float y2, float z2, int r, int g, int b, float alphaMult, boolean vignette) {
        Minecraft mc = Minecraft.getInstance();
        boolean passWalls = throughWalls.get();

        boolean showBottom = (y1 > -0.01f) && (passWalls || !isOccludedFace(mc, pos, Direction.DOWN));
        boolean showTop    = (y2 < 0.01f)  && (passWalls || !isOccludedFace(mc, pos, Direction.UP));
        boolean showNorth  = (z1 > -0.01f) && (passWalls || !isOccludedFace(mc, pos, Direction.NORTH));
        boolean showSouth  = (z2 < 0.01f)  && (passWalls || !isOccludedFace(mc, pos, Direction.SOUTH));
        boolean showWest   = (x1 > -0.01f) && (passWalls || !isOccludedFace(mc, pos, Direction.WEST));
        boolean showEast   = (x2 < 0.01f)  && (passWalls || !isOccludedFace(mc, pos, Direction.EAST));

        if (!vignette) {
            int fillA = Mth.clamp((int) (40.0f * alphaMult), 0, 255);
            if (showBottom) emitFlatFace(buf, x1, y1, z1, x2, y1, z2, Direction.DOWN, r, g, b, fillA);
            if (showTop)    emitFlatFace(buf, x1, y2, z1, x2, y2, z2, Direction.UP, r, g, b, fillA);
            if (showNorth)  emitFlatFace(buf, x1, y1, z1, x2, y2, z1, Direction.NORTH, r, g, b, fillA);
            if (showSouth)  emitFlatFace(buf, x1, y1, z2, x2, y2, z2, Direction.SOUTH, r, g, b, fillA);
            if (showWest)   emitFlatFace(buf, x1, y1, z1, x1, y2, z2, Direction.WEST, r, g, b, fillA);
            if (showEast)   emitFlatFace(buf, x2, y1, z1, x2, y2, z2, Direction.EAST, r, g, b, fillA);
            return;
        }

        int centerA = Mth.clamp((int) (20.0f * alphaMult), 0, 255);
        int edgeA = Mth.clamp((int) (85.0f * alphaMult), 0, 255);

        if (showBottom) renderVignetteBottom(buf, x1, y1, z1, x2, z2, r, g, b, edgeA, centerA);
        if (showTop)    renderVignetteTop(buf, x1, y2, z1, x2, z2, r, g, b, edgeA, centerA);
        if (showNorth)  renderVignetteNorth(buf, x1, y1, z1, x2, y2, r, g, b, edgeA, centerA);
        if (showSouth)  renderVignetteSouth(buf, x1, y1, z2, x2, y2, r, g, b, edgeA, centerA);
        if (showWest)   renderVignetteWest(buf, x1, y1, z1, y2, z2, r, g, b, edgeA, centerA);
        if (showEast)   renderVignetteEast(buf, x2, y1, z1, y2, z2, r, g, b, edgeA, centerA);
    }

    private void emitFlatFace(BufferBuilder buf, float x1, float y1, float z1, float x2, float y2, float z2, Direction dir, int r, int g, int b, int a) {
        switch (dir) {
            case DOWN -> emitQuad(buf, x1, y1, z1, a, x2, y1, z1, a, x2, y1, z2, a, x1, y1, z2, a, r, g, b);
            case UP -> emitQuad(buf, x1, y2, z1, a, x1, y2, z2, a, x2, y2, z2, a, x2, y2, z1, a, r, g, b);
            case NORTH -> emitQuad(buf, x2, y1, z1, a, x1, y1, z1, a, x1, y2, z1, a, x2, y2, z1, a, r, g, b);
            case SOUTH -> emitQuad(buf, x1, y1, z2, a, x2, y1, z2, a, x2, y2, z2, a, x1, y2, z2, a, r, g, b);
            case WEST -> emitQuad(buf, x1, y1, z1, a, x1, y1, z2, a, x1, y2, z2, a, x1, y2, z1, a, r, g, b);
            case EAST -> emitQuad(buf, x2, y1, z2, a, x2, y1, z1, a, x2, y2, z1, a, x2, y2, z2, a, r, g, b);
        }
    }

    private void renderVignetteBottom(BufferBuilder buf, float x1, float y, float z1, float x2, float z2, int r, int g, int b, int edgeA, int centerA) {
        float insetX = (x2 - x1) * 0.22f;
        float insetZ = (z2 - z1) * 0.22f;
        float ix1 = x1 + insetX, ix2 = x2 - insetX;
        float iz1 = z1 + insetZ, iz2 = z2 - insetZ;

        emitQuad(buf, ix1, y, iz1, centerA, ix2, y, iz1, centerA, ix2, y, iz2, centerA, ix1, y, iz2, centerA, r, g, b);
        emitQuad(buf, x1, y, z1, edgeA, x2, y, z1, edgeA, ix2, y, iz1, centerA, ix1, y, iz1, centerA, r, g, b);
        emitQuad(buf, ix1, y, iz2, centerA, ix2, y, iz2, centerA, x2, y, z2, edgeA, x1, y, z2, edgeA, r, g, b);
        emitQuad(buf, x1, y, z1, edgeA, ix1, y, iz1, centerA, ix1, y, iz2, centerA, x1, y, z2, edgeA, r, g, b);
        emitQuad(buf, ix2, y, iz1, centerA, x2, y, z1, edgeA, x2, y, z2, edgeA, ix2, y, iz2, centerA, r, g, b);
    }

    private void renderVignetteTop(BufferBuilder buf, float x1, float y, float z1, float x2, float z2, int r, int g, int b, int edgeA, int centerA) {
        float insetX = (x2 - x1) * 0.22f;
        float insetZ = (z2 - z1) * 0.22f;
        float ix1 = x1 + insetX, ix2 = x2 - insetX;
        float iz1 = z1 + insetZ, iz2 = z2 - insetZ;

        emitQuad(buf, ix1, y, iz1, centerA, ix1, y, iz2, centerA, ix2, y, iz2, centerA, ix2, y, iz1, centerA, r, g, b);
        emitQuad(buf, x1, y, z1, edgeA, ix1, y, iz1, centerA, ix2, y, iz1, centerA, x2, y, z1, edgeA, r, g, b);
        emitQuad(buf, ix1, y, iz2, centerA, x1, y, z2, edgeA, x2, y, z2, edgeA, ix2, y, iz2, centerA, r, g, b);
        emitQuad(buf, x1, y, z1, edgeA, x1, y, z2, edgeA, ix1, y, iz2, centerA, ix1, y, iz1, centerA, r, g, b);
        emitQuad(buf, ix2, y, iz1, centerA, ix2, y, iz2, centerA, x2, y, z2, edgeA, x2, y, z1, edgeA, r, g, b);
    }

    private void renderVignetteNorth(BufferBuilder buf, float x1, float y1, float z, float x2, float y2, int r, int g, int b, int edgeA, int centerA) {
        float insetX = (x2 - x1) * 0.22f;
        float insetY = (y2 - y1) * 0.22f;
        float ix1 = x1 + insetX, ix2 = x2 - insetX;
        float iy1 = y1 + insetY, iy2 = y2 - insetY;

        emitQuad(buf, ix2, iy1, z, centerA, ix1, iy1, z, centerA, ix1, iy2, z, centerA, ix2, iy2, z, centerA, r, g, b);
        emitQuad(buf, x2, y1, z, edgeA, x1, y1, z, edgeA, ix1, iy1, z, centerA, ix2, iy1, z, centerA, r, g, b);
        emitQuad(buf, ix2, iy2, z, centerA, ix1, iy2, z, centerA, x1, y2, z, edgeA, x2, y2, z, edgeA, r, g, b);
        emitQuad(buf, ix1, iy1, z, centerA, x1, y1, z, edgeA, x1, y2, z, edgeA, ix1, iy2, z, centerA, r, g, b);
        emitQuad(buf, x2, y1, z, edgeA, ix2, iy1, z, centerA, ix2, iy2, z, centerA, x2, y2, z, edgeA, r, g, b);
    }

    private void renderVignetteSouth(BufferBuilder buf, float x1, float y1, float z, float x2, float y2, int r, int g, int b, int edgeA, int centerA) {
        float insetX = (x2 - x1) * 0.22f;
        float insetY = (y2 - y1) * 0.22f;
        float ix1 = x1 + insetX, ix2 = x2 - insetX;
        float iy1 = y1 + insetY, iy2 = y2 - insetY;

        emitQuad(buf, ix1, iy1, z, centerA, ix2, iy1, z, centerA, ix2, iy2, z, centerA, ix1, iy2, z, centerA, r, g, b);
        emitQuad(buf, x1, y1, z, edgeA, x2, y1, z, edgeA, ix2, iy1, z, centerA, ix1, iy1, z, centerA, r, g, b);
        emitQuad(buf, ix1, iy2, z, centerA, ix2, iy2, z, centerA, x2, y2, z, edgeA, x1, y2, z, edgeA, r, g, b);
        emitQuad(buf, x1, y1, z, edgeA, ix1, iy1, z, centerA, ix1, iy2, z, centerA, x1, y2, z, edgeA, r, g, b);
        emitQuad(buf, ix2, iy1, z, centerA, x2, y1, z, edgeA, x2, y2, z, edgeA, ix2, iy2, z, centerA, r, g, b);
    }

    private void renderVignetteWest(BufferBuilder buf, float x, float y1, float z1, float y2, float z2, int r, int g, int b, int edgeA, int centerA) {
        float insetZ = (z2 - z1) * 0.22f;
        float insetY = (y2 - y1) * 0.22f;
        float iz1 = z1 + insetZ, iz2 = z2 - insetZ;
        float iy1 = y1 + insetY, iy2 = y2 - insetY;

        emitQuad(buf, x, iy1, iz1, centerA, x, iy1, iz2, centerA, x, iy2, iz2, centerA, x, iy2, iz1, centerA, r, g, b);
        emitQuad(buf, x, y1, z1, edgeA, x, y1, z2, edgeA, x, iy1, iz2, centerA, x, iy1, iz1, centerA, r, g, b);
        emitQuad(buf, x, iy2, iz1, centerA, x, iy2, iz2, centerA, x, y2, z2, edgeA, x, y2, z1, edgeA, r, g, b);
        emitQuad(buf, x, y1, z1, edgeA, x, iy1, iz1, centerA, x, iy2, iz1, centerA, x, y2, z1, edgeA, r, g, b);
        emitQuad(buf, x, iy1, iz2, centerA, x, y1, z2, edgeA, x, y2, z2, edgeA, x, iy2, iz2, centerA, r, g, b);
    }

    private void renderVignetteEast(BufferBuilder buf, float x, float y1, float z1, float y2, float z2, int r, int g, int b, int edgeA, int centerA) {
        float insetZ = (z2 - z1) * 0.22f;
        float insetY = (y2 - y1) * 0.22f;
        float iz1 = z1 + insetZ, iz2 = z2 - insetZ;
        float iy1 = y1 + insetY, iy2 = y2 - insetY;

        emitQuad(buf, x, iy1, iz2, centerA, x, iy1, iz1, centerA, x, iy2, iz1, centerA, x, iy2, iz2, centerA, r, g, b);
        emitQuad(buf, x, y1, z2, edgeA, x, y1, z1, edgeA, x, iy1, iz1, centerA, x, iy1, iz2, centerA, r, g, b);
        emitQuad(buf, x, iy2, iz2, centerA, x, iy2, iz1, centerA, x, y2, z1, edgeA, x, y2, z2, edgeA, r, g, b);
        emitQuad(buf, x, iy1, iz1, centerA, x, y1, z1, edgeA, x, y2, z1, edgeA, x, iy2, iz1, centerA, r, g, b);
        emitQuad(buf, x, y1, z2, edgeA, x, iy1, iz2, centerA, x, iy2, iz2, centerA, x, y2, z2, edgeA, r, g, b);
    }

    private void emitQuad(BufferBuilder buf,
                          float x1, float y1, float z1, int a1,
                          float x2, float y2, float z2, int a2,
                          float x3, float y3, float z3, int a3,
                          float x4, float y4, float z4, int a4,
                          int r, int g, int b) {
        emitVertex(buf, x1, y1, z1, r, g, b, a1);
        emitVertex(buf, x2, y2, z2, r, g, b, a2);
        emitVertex(buf, x3, y3, z3, r, g, b, a3);
        emitVertex(buf, x4, y4, z4, r, g, b, a4);
    }

    private float surfacePhase;

    private void renderSurfaceOverlay(PoseStack matrices, BlockPos pos, float x1, float y1, float z1,
                                      float x2, float y2, float z2, int r, int g, int b, float alphaMult) {
        boolean prism = mode.is("Призма");
        boolean newYear = mode.is("Новый год");
        surfacePhase = (System.nanoTime() % 3_600_000_000L) / 3_600_000_000f;
        RenderPipeline facePipeline = newYear
                ? (throughWalls.get() ? Pipelines.BLOCK_NEWYEAR : Pipelines.BLOCK_NEWYEAR_DEPTH)
                : prism
                ? (throughWalls.get() ? Pipelines.BLOCK_PRISM : Pipelines.BLOCK_PRISM_DEPTH)
                : (throughWalls.get() ? Pipelines.BLOCK_OVERLAY_FACE : Pipelines.BLOCK_OVERLAY_FACE_DEPTH);
        try (ByteBufferBuilder allocQuads = this.allocQuads) {
            BufferBuilder bufQuads = new BufferBuilder(allocQuads, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            Minecraft mc = Minecraft.getInstance();
            boolean passWalls = throughWalls.get();
            int faceA = Mth.clamp(Math.round(235.0f * alphaMult), 0, 255);

            boolean showBottom = (y1 > -0.01f) && (passWalls || !isOccludedFace(mc, pos, Direction.DOWN));
            boolean showTop = (y2 < 0.01f) && (passWalls || !isOccludedFace(mc, pos, Direction.UP));
            boolean showNorth = (z1 > -0.01f) && (passWalls || !isOccludedFace(mc, pos, Direction.NORTH));
            boolean showSouth = (z2 < 0.01f) && (passWalls || !isOccludedFace(mc, pos, Direction.SOUTH));
            boolean showWest = (x1 > -0.01f) && (passWalls || !isOccludedFace(mc, pos, Direction.WEST));
            boolean showEast = (x2 < 0.01f) && (passWalls || !isOccludedFace(mc, pos, Direction.EAST));

            if (showBottom) emitShaderFace(bufQuads, x1, y1, z1, x2, y1, z2, Direction.DOWN, lastHitSide == Direction.DOWN, r, g, b, faceA);
            if (showTop) emitShaderFace(bufQuads, x1, y2, z1, x2, y2, z2, Direction.UP, lastHitSide == Direction.UP, r, g, b, faceA);
            if (showNorth) emitShaderFace(bufQuads, x1, y1, z1, x2, y2, z1, Direction.NORTH, lastHitSide == Direction.NORTH, r, g, b, faceA);
            if (showSouth) emitShaderFace(bufQuads, x1, y1, z2, x2, y2, z2, Direction.SOUTH, lastHitSide == Direction.SOUTH, r, g, b, faceA);
            if (showWest) emitShaderFace(bufQuads, x1, y1, z1, x1, y2, z2, Direction.WEST, lastHitSide == Direction.WEST, r, g, b, faceA);
            if (showEast) emitShaderFace(bufQuads, x2, y1, z1, x2, y2, z2, Direction.EAST, lastHitSide == Direction.EAST, r, g, b, faceA);

            MeshData builtQuads = bufQuads.build();
            if (builtQuads != null) {
                MeshDrawUtil.drawLabeled(facePipeline, builtQuads, "egg block overlay surface");
            }
        }

        if (prism || newYear) return;
        PoseStack.Pose entry = matrices.last();
        RenderPipeline linePipeline = throughWalls.get() ? Pipelines.LIGHTNING : Pipelines.LIGHTNING_DEPTH;
        float baseWidth = (float) lineWidth.get();
        float bloomWidth = baseWidth * 3.8f;
        float haloWidth = baseWidth * 1.95f;
        float coreWidth = Math.max(1.25f, baseWidth * 0.90f);

        int coreR = Mth.clamp((int) Mth.lerp(0.75f, r, 255.0f), 0, 255);
        int coreG = Mth.clamp((int) Mth.lerp(0.75f, g, 255.0f), 0, 255);
        int coreB = Mth.clamp((int) Mth.lerp(0.75f, b, 255.0f), 0, 255);

        float pad = 0.0018f;
        float bx1 = x1 - pad;
        float by1 = y1 - pad;
        float bz1 = z1 - pad;
        float bx2 = x2 + pad;
        float by2 = y2 + pad;
        float bz2 = z2 + pad;

        try (ByteBufferBuilder allocBloom = this.allocBloom) {
            BufferBuilder bufBloom = new BufferBuilder(allocBloom, PrimitiveTopology.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH);
            buildCornerBracketLines(bufBloom, entry, bx1, by1, bz1, bx2, by2, bz2, r, g, b, Math.round(135.0f * alphaMult), bloomWidth);
            MeshData builtBloom = bufBloom.build();
            if (builtBloom != null) {
                float blurSigma = Mth.clamp(2.6f * alphaMult, 1.2f, 4.8f);
                float bloomA = Mth.clamp(0.85f * alphaMult, 0.1f, 1.0f);
                ParticleBlurRenderer.INSTANCE.render(blurSigma, bloomA, () -> MeshDrawUtil.drawLabeled(linePipeline, builtBloom, "egg block overlay corners bloom"));
            }
        }

        try (
                ByteBufferBuilder allocHalo = this.allocHalo;
                ByteBufferBuilder allocCore = this.allocCore
        ) {
            BufferBuilder bufHalo = new BufferBuilder(allocHalo, PrimitiveTopology.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH);
            BufferBuilder bufCore = new BufferBuilder(allocCore, PrimitiveTopology.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH);

            buildCornerBracketLines(bufHalo, entry, bx1, by1, bz1, bx2, by2, bz2, r, g, b, Math.round(185.0f * alphaMult), haloWidth);
            buildCornerBracketLines(bufCore, entry, bx1, by1, bz1, bx2, by2, bz2, coreR, coreG, coreB, Math.round(255.0f * alphaMult), coreWidth);

            MeshData builtHalo = bufHalo.build();
            if (builtHalo != null) {
                MeshDrawUtil.drawLabeled(linePipeline, builtHalo, "egg block overlay corners halo");
            }
            MeshData builtCore = bufCore.build();
            if (builtCore != null) {
                MeshDrawUtil.drawLabeled(linePipeline, builtCore, "egg block overlay corners core");
            }
        }
    }

    private void emitShaderFace(BufferBuilder buf, float x1, float y1, float z1, float x2, float y2, float z2,
                                Direction dir, boolean aimed, int r, int g, int b, int a) {
        if (a <= 0) return;
        float uOff = aimed ? 0.0f : 4.0f;
        float u0 = uOff - 1.0f;
        float u1 = uOff + 1.0f;
        float v0 = -1.0f;
        float v1 = 1.0f;
        if (mode.is("Призма") || mode.is("Новый год")) {
            u1 = 1f + (float) lineWidth.get() + (aimed ? 8f : 0f);
            u0 = -u1;
            v1 = 1f + surfacePhase;
            v0 = -v1;
        }
        switch (dir) {
            case DOWN -> {
                emitUvVertex(buf, x1, y1, z1, u0, v0, r, g, b, a);
                emitUvVertex(buf, x2, y1, z1, u1, v0, r, g, b, a);
                emitUvVertex(buf, x2, y1, z2, u1, v1, r, g, b, a);
                emitUvVertex(buf, x1, y1, z2, u0, v1, r, g, b, a);
            }
            case UP -> {
                emitUvVertex(buf, x1, y2, z1, u0, v0, r, g, b, a);
                emitUvVertex(buf, x1, y2, z2, u0, v1, r, g, b, a);
                emitUvVertex(buf, x2, y2, z2, u1, v1, r, g, b, a);
                emitUvVertex(buf, x2, y2, z1, u1, v0, r, g, b, a);
            }
            case NORTH -> {
                emitUvVertex(buf, x2, y1, z1, u0, v0, r, g, b, a);
                emitUvVertex(buf, x1, y1, z1, u1, v0, r, g, b, a);
                emitUvVertex(buf, x1, y2, z1, u1, v1, r, g, b, a);
                emitUvVertex(buf, x2, y2, z1, u0, v1, r, g, b, a);
            }
            case SOUTH -> {
                emitUvVertex(buf, x1, y1, z2, u0, v0, r, g, b, a);
                emitUvVertex(buf, x2, y1, z2, u1, v0, r, g, b, a);
                emitUvVertex(buf, x2, y2, z2, u1, v1, r, g, b, a);
                emitUvVertex(buf, x1, y2, z2, u0, v1, r, g, b, a);
            }
            case WEST -> {
                emitUvVertex(buf, x1, y1, z1, u0, v0, r, g, b, a);
                emitUvVertex(buf, x1, y1, z2, u1, v0, r, g, b, a);
                emitUvVertex(buf, x1, y2, z2, u1, v1, r, g, b, a);
                emitUvVertex(buf, x1, y2, z1, u0, v1, r, g, b, a);
            }
            case EAST -> {
                emitUvVertex(buf, x2, y1, z2, u0, v0, r, g, b, a);
                emitUvVertex(buf, x2, y1, z1, u1, v0, r, g, b, a);
                emitUvVertex(buf, x2, y2, z1, u1, v1, r, g, b, a);
                emitUvVertex(buf, x2, y2, z2, u0, v1, r, g, b, a);
            }
        }
    }

    private void emitUvVertex(BufferBuilder buf, float x, float y, float z, float u, float v, int r, int g, int b, int a) {
        buf.addVertex(x * VIEW_SHRINK, y * VIEW_SHRINK, z * VIEW_SHRINK).setUv(u, v).setColor(r, g, b, a);
    }

    private void buildCornerBracketLines(BufferBuilder builder, PoseStack.Pose entry,
                                         float x1, float y1, float z1, float x2, float y2, float z2,
                                         int r, int g, int b, int a, float width) {
        if (a <= 0) return;
        int col = (a << 24) | (r << 16) | (g << 8) | b;
        float lx = (x2 - x1) * 0.28f;
        float ly = (y2 - y1) * 0.28f;
        float lz = (z2 - z1) * 0.28f;

        for (int ix = 0; ix <= 1; ix++) {
            float cx = ix == 0 ? x1 : x2;
            float sx = ix == 0 ? lx : -lx;
            for (int iy = 0; iy <= 1; iy++) {
                float cy = iy == 0 ? y1 : y2;
                float sy = iy == 0 ? ly : -ly;
                for (int iz = 0; iz <= 1; iz++) {
                    float cz = iz == 0 ? z1 : z2;
                    float sz = iz == 0 ? lz : -lz;
                    emitLine(builder, entry, cx, cy, cz, cx + sx, cy, cz, col, width);
                    emitLine(builder, entry, cx, cy, cz, cx, cy + sy, cz, col, width);
                    emitLine(builder, entry, cx, cy, cz, cx, cy, cz + sz, col, width);
                }
            }
        }
    }

    private void emitVertex(BufferBuilder buf, float x, float y, float z, int r, int g, int b, int a) {
        buf.addVertex(x * VIEW_SHRINK, y * VIEW_SHRINK, z * VIEW_SHRINK).setUv(0.5f, 0.5f).setColor(r, g, b, a);
    }

    private void renderNeonOutline(PoseStack matrices, Vec3 camPos, float x1, float y1, float z1, float x2, float y2, float z2, int r, int g, int b, float alphaMult) {
        PoseStack.Pose entry = matrices.last();
        RenderPipeline pipeline = throughWalls.get() ? Pipelines.LIGHTNING : Pipelines.LIGHTNING_DEPTH;

        float baseWidth = (float) lineWidth.get();
        float bloomWidth = baseWidth * 4.2f;
        float haloWidth = baseWidth * 2.1f;
        float coreWidth = Math.max(1.2f, baseWidth * 0.85f);

        int coreR = Mth.clamp((int) Mth.lerp(0.80f, r, 255.0f), 0, 255);
        int coreG = Mth.clamp((int) Mth.lerp(0.80f, g, 255.0f), 0, 255);
        int coreB = Mth.clamp((int) Mth.lerp(0.80f, b, 255.0f), 0, 255);

        try (ByteBufferBuilder allocBloom = this.allocBloom) {
            BufferBuilder bufBloom = new BufferBuilder(allocBloom, PrimitiveTopology.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH);
            buildBoxLines(bufBloom, entry, x1, y1, z1, x2, y2, z2, r, g, b, (int) (140 * alphaMult), bloomWidth);
            MeshData builtBloom = bufBloom.build();
            if (builtBloom != null) {
                float blurSigma = Mth.clamp(2.8f * alphaMult, 1.2f, 5.0f);
                float bloomA = Mth.clamp(0.90f * alphaMult, 0.1f, 1.0f);
                ParticleBlurRenderer.INSTANCE.render(blurSigma, bloomA, () -> MeshDrawUtil.drawLabeled(pipeline, builtBloom, "egg block overlay bloom"));
            }
        }

        try (
                ByteBufferBuilder allocHalo = this.allocHalo;
                ByteBufferBuilder allocCore = this.allocCore
        ) {
            BufferBuilder bufHalo = new BufferBuilder(allocHalo, PrimitiveTopology.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH);
            BufferBuilder bufCore = new BufferBuilder(allocCore, PrimitiveTopology.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH);

            buildBoxLines(bufHalo, entry, x1, y1, z1, x2, y2, z2, r, g, b, (int) (190 * alphaMult), haloWidth);
            buildBoxLines(bufCore, entry, x1, y1, z1, x2, y2, z2, coreR, coreG, coreB, (int) (255 * alphaMult), coreWidth);

            MeshData builtHalo = bufHalo.build();
            if (builtHalo != null) {
                MeshDrawUtil.drawLabeled(pipeline, builtHalo, "egg block overlay halo");
            }
            MeshData builtCore = bufCore.build();
            if (builtCore != null) {
                MeshDrawUtil.drawLabeled(pipeline, builtCore, "egg block overlay core");
            }
        }
    }

    private void buildBoxLines(BufferBuilder builder, PoseStack.Pose entry, float x1, float y1, float z1, float x2, float y2, float z2, int r, int g, int b, int a, float width) {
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

    private void emitLine(BufferBuilder builder, PoseStack.Pose entry, float x1, float y1, float z1, float x2, float y2, float z2, int col, float width) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float dz = z2 - z1;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1.0E-5F) return;
        float inv = 1.0F / len;
        float nx = dx * inv;
        float ny = dy * inv;
        float nz = dz * inv;
        builder.addVertex(entry, x1, y1, z1).setColor(col).setNormal(entry, nx, ny, nz).setLineWidth(width);
        builder.addVertex(entry, x2, y2, z2).setColor(col).setNormal(entry, nx, ny, nz).setLineWidth(width);
    }

    private int resolveColor(float offset) {
        String cm = colorMode.get();
        if (cm.equals("Тема")) {
            return Theme.getAccent();
        } else if (cm.equals("Градиент")) {
            float phase = ((System.currentTimeMillis() % 4000L) / 4000.0f + offset) % 1.0f;
            float ratio = (float) (Math.sin(phase * Math.PI * 2.0) + 1.0) * 0.5f;
            return ColorUtil.interpolate(color.get(), color2.get(), ratio);
        }
        return color.get();
    }
}
