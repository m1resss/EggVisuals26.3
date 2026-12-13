package egg.client.render.world;

import com.mojang.renderpearl.api.GpuFormat;

import com.mojang.renderpearl.api.buffers.GpuBuffer;

import net.minecraft.client.renderer.DynamicGpuDataStorageMapped;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.render.shader.FrameBufferPool;
import egg.client.render.shader.FullscreenPass;
import egg.client.render.shader.GlStateSnapshot;
import egg.client.render.shader.Pipelines;
import egg.client.render.shader.ProjectionUtil;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DynamicGpuDataStorage;
import egg.client.render.WorldMeshBuffer;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

public final class HandFrostRenderer {
    private static final float HEAT_RADIUS = 5.2f;
    private static final int ROOF_SCAN_HEIGHT = 18;
    private static final List<ArmDraw> capturedArms = new ArrayList<>(2);
    private static final List<ItemFrame> capturedItems = new ArrayList<>(2);
    private static final Matrix4f IDENTITY = new Matrix4f();
    private static final Matrix4f invHandProj = new Matrix4f();
    private static final Matrix4f workItemMat = new Matrix4f();
    private static final Vector3f sunViewDir = new Vector3f();
    private static final Vector3f workCenter = new Vector3f();
    private static final Quaternionf invCamRot = new Quaternionf();
    private static final BlockPos.MutableBlockPos scanPos = new BlockPos.MutableBlockPos();

    private static TextureTarget handColorCopy;
    private static TextureTarget handDepthCopy;
    private static TextureTarget armMask;
    private static DynamicGpuDataStorage<HandFrostUniform> uniforms;
    private static ByteBufferBuilder quadAllocator;
    private static boolean capturingArms;
    private static float cachedSkyFactor = 0.88f;

    private float frost;
    private float prevFrost;
    private float meltWarmth;
    private float prevMeltWarmth;
    private boolean indoorCached;
    private float campfireHeatCached;
    private int scanCooldown;

    public static boolean isCapturingArms() {
        return capturingArms;
    }

    public static void beginHandCapture() {
        capturedArms.clear();
        capturedItems.clear();
        capturingArms = true;
    }

    public static void endHandCapture() {
        capturingArms = false;
    }

    public static void recordArm(ModelPart arm, PlayerModel model, PoseStack matrices,
                                 RenderType layer, int light, int overlay, UvMapping uvMapping) {
        if (!capturingArms || model == null) return;
        PoseStack copy = new PoseStack();
        PoseStack.Pose src = matrices.last();
        copy.last().pose().set(src.pose());
        copy.last().normal().set(src.normal());
        capturedArms.add(new ArmDraw(
                arm, model, model.leftSleeve.visible, model.rightSleeve.visible,
                copy, layer, light, overlay, uvMapping
        ));
    }

    public static void recordItemMatrix(PoseStack matrices) {
        if (!capturingArms || matrices == null) return;
        workItemMat.set(RenderSystem.getModelViewMatrixCopy()).mul(matrices.last().pose());
        if (Math.abs(workItemMat.determinant()) < 1.0e-6f) return;
        workItemMat.transformPosition(workCenter.set(0.0f, 0.0f, 0.0f));
        for (ItemFrame existing : capturedItems) {
            if (existing.center.distanceSquared(workCenter) < 0.0225f) {
                return;
            }
        }
        if (capturedItems.size() >= 2) return;
        Matrix4f viewToItem = new Matrix4f(workItemMat).invert();
        capturedItems.add(new ItemFrame(viewToItem, new Vector3f(workCenter)));
    }

    public static boolean canApply(Minecraft client, float frostAmount) {
        if (client == null || client.player == null || frostAmount <= 0.005f || !GlStateSnapshot.isOpenGl()) {
            return false;
        }
        if (client.player.getMainHandItem().isEmpty() && client.player.getOffhandItem().isEmpty()) {
            return false;
        }
        RenderTarget frame = client.gameRenderer.mainRenderTarget();
        if (frame == null || frame.getColorTextureView() == null || frame.getDepthTextureView() == null) {
            return false;
        }
        return true;
    }

    public static void applyFrost(Minecraft client, Camera camera, FeatureRenderDispatcher dispatcher,
                                  float handFovDeg,
                                  float frostAmount, float meltWarmth, float clockSec) {
        RenderTarget frame = client.gameRenderer.mainRenderTarget();
        if (frame == null || frame.getColorTextureView() == null || frame.getDepthTextureView() == null) {
            capturedArms.clear();
            capturedItems.clear();
            return;
        }

        handColorCopy = resize(handColorCopy, "Egg hand frost color", frame, false);
        handDepthCopy = resize(handDepthCopy, "Egg hand frost depth", frame, true);
        boolean hasArms = !capturedArms.isEmpty();
        if (hasArms || armMask == null) {
            armMask = resize(armMask, "Egg hand frost arms", frame, true);
        }

        try (var ignored = FullscreenPass.guardState()) {
            var nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            FullscreenPass.blitUnflipped(Pipelines.COLOR_COPY, handColorCopy, frame.getColorTextureView(), nearest, 0);
            handDepthCopy.copyDepthFrom(frame);
            if (hasArms) {
                renderArmMask(client);
            }
            float aspect = frame.width / (float) Math.max(1, frame.height);
            invHandProj.setPerspective(handFovDeg * Mth.DEG_TO_RAD, aspect, 0.05f, 100.0f).invert();
            computeLightVector(client, camera);
            compositeFrost(frame, frostAmount, meltWarmth, clockSec, hasArms, nearest);
        } finally {
            capturedArms.clear();
            capturedItems.clear();
        }
    }

    private static void renderArmMask(Minecraft client) {
        GlStateSnapshot snapshot = GlStateSnapshot.capture();
        RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(
                armMask.getColorTexture(), new org.joml.Vector4f(), armMask.getDepthTexture(), 0.0);
        try {
            var queue = new net.minecraft.client.renderer.SubmitNodeStorage();
            for (ArmDraw draw : capturedArms) {
                boolean prevLeftSleeve = draw.model.leftSleeve.visible;
                boolean prevRightSleeve = draw.model.rightSleeve.visible;
                draw.model.leftSleeve.visible = draw.leftSleeveVisible;
                draw.model.rightSleeve.visible = draw.rightSleeveVisible;
                queue.submitModelPart(draw.arm, draw.matrices, draw.layer, draw.light, draw.overlay, draw.uvMapping);
                draw.model.leftSleeve.visible = prevLeftSleeve;
                draw.model.rightSleeve.visible = prevRightSleeve;
            }
            egg.client.render.shader.FeaturePass.drawModelMask(client, queue, armMask);
        } finally {
            snapshot.restore();
        }
    }

    private static void computeLightVector(Minecraft client, Camera camera) {
        sunViewDir.set(0.38f, 0.84f, 0.39f).normalize();
        if (camera != null) {
            camera.rotation().conjugate(invCamRot);
            sunViewDir.rotate(invCamRot);
        }
        float skyFactor = 0.88f;
        if (client.level != null && client.player != null) {
            int sky = client.level.getBrightness(LightLayer.SKY, client.player.blockPosition());
            int block = client.level.getBrightness(LightLayer.BLOCK, client.player.blockPosition());
            skyFactor = Mth.clamp(0.35f + Math.max(sky, block) / 15.0f * 0.65f, 0.35f, 1.0f);
        }
        cachedSkyFactor = skyFactor;
    }

    private static void compositeFrost(RenderTarget frame, float frostAmount, float meltWarmth,
                                       float clockSec, boolean hasArms, GpuSampler nearest) {
        if (uniforms == null) uniforms = new DynamicGpuDataStorageMapped<>("EggHandFrost", 272, GpuBuffer.USAGE_UNIFORM, 16);
        uniforms.endFrame();
        ItemFrame item0 = capturedItems.isEmpty() ? null : capturedItems.get(0);
        ItemFrame item1 = capturedItems.size() > 1 ? capturedItems.get(1) : null;
        GpuBufferSlice uniformSlice = uniforms.writeData(new HandFrostUniform(
                invHandProj,
                item0 != null ? item0.viewToItem : IDENTITY,
                item1 != null ? item1.viewToItem : IDENTITY,
                item0 != null ? item0.center.x : 0.0f,
                item0 != null ? item0.center.y : 0.0f,
                item0 != null ? item0.center.z : 0.0f,
                item0 != null ? 1.0f : 0.0f,
                item1 != null ? item1.center.x : 0.0f,
                item1 != null ? item1.center.y : 0.0f,
                item1 != null ? item1.center.z : 0.0f,
                item1 != null ? 1.0f : 0.0f,
                frostAmount,
                meltWarmth,
                clockSec,
                ProjectionUtil.isZeroToOneDepth() ? 1.0f : 0.0f,
                sunViewDir.x,
                sunViewDir.y,
                sunViewDir.z,
                cachedSkyFactor,
                hasArms ? 1.0f : 0.0f
        ));

        if (quadAllocator == null) quadAllocator = new ByteBufferBuilder(256);
        try {
            BufferBuilder mesh = new BufferBuilder(quadAllocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            mesh.addVertex(-1, 1, 0).setUv(0, 1).setColor(255, 255, 255, 255);
            mesh.addVertex(-1, -1, 0).setUv(0, 0).setColor(255, 255, 255, 255);
            mesh.addVertex(1, -1, 0).setUv(1, 0).setColor(255, 255, 255, 255);
            mesh.addVertex(1, 1, 0).setUv(1, 1).setColor(255, 255, 255, 255);
            try (var built = mesh.buildOrThrow()) {
                var vertices = FrameBufferPool.createBuffer(() -> "Egg hand frost quad", built.vertexBuffer());
                var indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
                var indexBuffer = indices.getBuffer(built.drawState().indexCount());
                try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                        () -> "Egg hand frost composite",
                        frame.getColorTextureView(),
                        java.util.Optional.empty())) {
                    pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.HAND_FROST));
                    pass.setUniform("Sampler0", handColorCopy.getColorTextureView(), nearest);
                    pass.setUniform("Sampler1", handDepthCopy.getDepthTextureView(), nearest);
                    pass.setUniform("Sampler2", armMask.getDepthTextureView(), nearest);
                    pass.setUniform("HandFrostUniforms", uniformSlice);
                    pass.setVertexBuffer(0, vertices.slice());
                    pass.setIndexBuffer(indexBuffer, indices.type());
                    pass.drawIndexed(built.drawState().indexCount(), 1, 0, 0, 0);
                }
            }
        } finally {
            quadAllocator.discard();
        }
    }

    private static TextureTarget resize(TextureTarget target, String name, RenderTarget source, boolean depth) {
        if (target == null) return new TextureTarget(name, source.width, source.height, GpuFormat.RGBA8_UNORM, depth ? GpuFormat.D32_FLOAT : null);
        if (target.width != source.width || target.height != source.height) {
            target.resize(source.width, source.height);
        }
        return target;
    }

    public static void clearGpu() {
        capturedArms.clear();
        capturedItems.clear();
        capturingArms = false;
        if (handColorCopy != null) {
            handColorCopy.destroyBuffers();
            handColorCopy = null;
        }
        if (handDepthCopy != null) {
            handDepthCopy.destroyBuffers();
            handDepthCopy = null;
        }
        if (armMask != null) {
            armMask.destroyBuffers();
            armMask = null;
        }
        if (uniforms != null) {
            uniforms.close();
            uniforms = null;
        }
        if (quadAllocator != null) {
            quadAllocator.close();
            quadAllocator = null;
        }
    }

    public void reset() {
        frost = 0.0f;
        prevFrost = 0.0f;
        meltWarmth = 0.0f;
        prevMeltWarmth = 0.0f;
        indoorCached = false;
        campfireHeatCached = 0.0f;
        scanCooldown = 0;
    }

    public void tick(Minecraft client, boolean moduleAndFrostEnabled, boolean snowWeather, float snowStrength) {
        prevFrost = frost;
        prevMeltWarmth = meltWarmth;
        if (client == null || client.level == null || client.player == null) {
            reset();
            return;
        }
        if (frost <= 0.0001f && !snowWeather) {
            meltWarmth = 0.0f;
            return;
        }

        if (--scanCooldown <= 0) {
            scanCooldown = 2;
            scanEnvironment(client.level, client.player);
        }

        float dt = 0.05f;
        if (!moduleAndFrostEnabled) {
            frost = Math.max(0.0f, frost - dt * 0.90f);
            meltWarmth = Mth.lerp(0.25f, meltWarmth, 0.0f);
            return;
        }

        if (!snowWeather) {
            float rate = 0.16f + 0.45f * campfireHeatCached;
            frost = Math.max(0.0f, frost - dt * rate);
            meltWarmth = Mth.lerp(0.22f, meltWarmth, campfireHeatCached);
            return;
        }

        Player player = client.player;
        if (campfireHeatCached > 0.05f) {
            float campfireMelt = 0.15f + 0.46f * campfireHeatCached;
            frost = Math.max(0.0f, frost - dt * campfireMelt);
        } else if (player.isOnFire() || player.isInLava()) {
            frost = Math.max(0.0f, frost - dt * 0.72f);
        } else if (player.isUnderWater()) {
            frost = Math.max(0.0f, frost - dt * 0.28f);
        } else if (indoorCached) {
            frost = Math.max(0.0f, frost - dt * 0.062f);
        } else {
            float buildup = 0.088f * Mth.clamp(0.75f + 0.25f * snowStrength, 0.75f, 1.25f);
            frost = Math.min(1.0f, frost + dt * buildup);
        }

        float targetWarmth = frost > 0.01f ? campfireHeatCached : 0.0f;
        meltWarmth = Mth.lerp(0.24f, meltWarmth, targetWarmth);
    }

    public float frost(float tickDelta) {
        return Mth.lerp(tickDelta, prevFrost, frost);
    }

    public float warmth(float tickDelta) {
        return Mth.lerp(tickDelta, prevMeltWarmth, meltWarmth);
    }

    private void scanEnvironment(ClientLevel world, Player player) {
        Vec3 handOrigin = player.getEyePosition().add(0.0, -0.35, 0.0);
        BlockPos center = BlockPos.containing(handOrigin);

        float maxHeat = 0.0f;
        int rH = 5;
        for (int dy = -3; dy <= 3; dy++) {
            for (int dz = -rH; dz <= rH; dz++) {
                for (int dx = -rH; dx <= rH; dx++) {
                    scanPos.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    BlockState state = world.getBlockState(scanPos);
                    if (state.isAir()) continue;
                    float sourceWeight = heatSourceWeight(state);
                    if (sourceWeight <= 0.0f) continue;
                    double dSq = handOrigin.distanceToSqr(
                            scanPos.getX() + 0.5, scanPos.getY() + 0.35, scanPos.getZ() + 0.5);
                    if (dSq > HEAT_RADIUS * HEAT_RADIUS) continue;
                    float dist = (float) Math.sqrt(dSq);
                    float falloff = Mth.clamp(1.0f - (dist - 1.15f) / (HEAT_RADIUS - 1.15f), 0.0f, 1.0f);
                    float shaped = falloff * (0.42f + 0.58f * falloff) * sourceWeight;
                    if (shaped > maxHeat) maxHeat = shaped;
                }
            }
        }
        campfireHeatCached = Mth.clamp(maxHeat, 0.0f, 1.0f);

        BlockPos eyeBlock = BlockPos.containing(player.getEyePosition());
        int roofed = 0;
        boolean centerRoofed = isColumnRoofed(world, eyeBlock.getX(), eyeBlock.getY(), eyeBlock.getZ());
        if (centerRoofed) roofed++;
        if (isColumnRoofed(world, eyeBlock.getX() + 1, eyeBlock.getY(), eyeBlock.getZ())) roofed++;
        if (isColumnRoofed(world, eyeBlock.getX() - 1, eyeBlock.getY(), eyeBlock.getZ())) roofed++;
        if (isColumnRoofed(world, eyeBlock.getX(), eyeBlock.getY(), eyeBlock.getZ() + 1)) roofed++;
        if (isColumnRoofed(world, eyeBlock.getX(), eyeBlock.getY(), eyeBlock.getZ() - 1)) roofed++;
        int skyLight = world.getBrightness(LightLayer.SKY, eyeBlock);
        indoorCached = centerRoofed && (roofed >= 3 || skyLight <= 10);
    }

    private static float heatSourceWeight(BlockState state) {
        if (state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE)) {
            return (!state.hasProperty(CampfireBlock.LIT) || state.getValue(CampfireBlock.LIT)) ? 1.0f : 0.0f;
        }
        if (state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE) || state.is(Blocks.LAVA)) {
            return 0.88f;
        }
        if (state.is(Blocks.FURNACE) || state.is(Blocks.BLAST_FURNACE) || state.is(Blocks.SMOKER)) {
            return state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT) ? 0.55f : 0.0f;
        }
        if (state.is(Blocks.MAGMA_BLOCK)) {
            return 0.40f;
        }
        return 0.0f;
    }

    private static boolean isColumnRoofed(ClientLevel world, int x, int startY, int z) {
        int top = Math.min(world.getMaxY(), startY + ROOF_SCAN_HEIGHT);
        for (int y = startY + 1; y <= top; y++) {
            scanPos.set(x, y, z);
            BlockState state = world.getBlockState(scanPos);
            if (state.isAir() || state.is(BlockTags.LEAVES)) continue;
            if (!state.getCollisionShape(world, scanPos).isEmpty() || state.canOcclude()) {
                return true;
            }
        }
        return false;
    }

    private record ItemFrame(Matrix4f viewToItem, Vector3f center) {}

    private record ArmDraw(ModelPart arm, PlayerModel model, boolean leftSleeveVisible,
                           boolean rightSleeveVisible, PoseStack matrices, RenderType layer,
                           int light, int overlay, UvMapping uvMapping) {}

    private record HandFrostUniform(Matrix4fc invProj, Matrix4fc viewToItem0, Matrix4fc viewToItem1,
                                    float c0x, float c0y, float c0z, float c0Valid,
                                    float c1x, float c1y, float c1z, float c1Valid,
                                    float frostAmount, float meltWarmth, float timeSec, float zeroToOneDepth,
                                    float sunX, float sunY, float sunZ, float skyLight,
                                    float hasArmMask) implements DynamicGpuDataStorage.DynamicGpuData {
        @Override
        public void write(ByteBuffer buffer) {
            putMatrix(buffer, invProj);
            putMatrix(buffer, viewToItem0);
            putMatrix(buffer, viewToItem1);
            buffer.putFloat(c0x).putFloat(c0y).putFloat(c0z).putFloat(c0Valid);
            buffer.putFloat(c1x).putFloat(c1y).putFloat(c1z).putFloat(c1Valid);
            buffer.putFloat(frostAmount).putFloat(meltWarmth).putFloat(timeSec).putFloat(zeroToOneDepth);
            buffer.putFloat(sunX).putFloat(sunY).putFloat(sunZ).putFloat(skyLight);
            buffer.putFloat(hasArmMask).putFloat(0.0f).putFloat(0.0f).putFloat(0.0f);
        }

        private static void putMatrix(ByteBuffer buffer, Matrix4fc matrix) {
            for (float v : matrix.get(new float[16])) {
                buffer.putFloat(v);
            }
        }
    }
}
